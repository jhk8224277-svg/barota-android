package com.barota.app.feature.wearables

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.barota.app.core.model.WearablesConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * DAT SDK 대신 표준 Android Bluetooth SCO 오디오 라우팅으로 안경(또는 다른 블루투스 헤드셋)에
 * 연결한다 — 근거는 `docs/DAT_LIMITATIONS.md`.
 *
 * API 31+에서는 `AudioManager.communicationDevice` API(기기 목록에서 골라 연결)를 쓰고,
 * 그 아래(예: 갤럭시 A50/Android 11)에서는 더 오래된 `startBluetoothSco()` +
 * `ACTION_SCO_AUDIO_STATE_UPDATED` 브로드캐스트 방식으로 폴백한다 — 실기기(SM-A505N, API 30)에서
 * minSdk 31 요구사항 때문에 앱 설치 자체가 안 되는 걸 확인하고 추가했다.
 *
 * MainActivity(화면)와 WakeWordService(백그라운드 상시 대기)가 둘 다 이 게이트웨이를 쓰는데,
 * 각자 따로 인스턴스를 만들면 서로 다른 BroadcastReceiver 2개가 같은 SCO 세션을 동시에
 * 잡았다 놨다 하면서 "연결이 오락가락"하는 원인이 됐다 — [getInstance]로 프로세스 전체에
 * 하나의 인스턴스만 쓰게 하고, [acquire]/[releaseReceivers]로 참조 카운트를 세어 두 쪽 중
 * 하나라도 아직 쓰고 있으면 리시버를 살려둔다(둘 다 놓았을 때만 실제로 해제).
 */
class AndroidBluetoothWearablesGateway private constructor(private val context: Context) : WearablesGateway {

  private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

  private val _connectionState =
      MutableStateFlow<WearablesConnectionState>(WearablesConnectionState.Disconnected)
  override val connectionState: StateFlow<WearablesConnectionState> = _connectionState

  private var receiverRegistered = false
  private var aclReceiverRegistered = false
  private var refCount = 0
  private val mainHandler = Handler(Looper.getMainLooper())
  private var scoRetryCount = 0
  private val markDisconnectedRunnable = Runnable { _connectionState.value = WearablesConnectionState.Disconnected }

  /** MainActivity/WakeWordService가 이 게이트웨이를 쓰기 시작할 때 호출 — [releaseReceivers] 참조 카운트 짝. */
  fun acquire() {
    refCount++
  }

  // 안경을 벗었다 다시 쓰면(SCO는 끊겨도 블루투스 자체는 재연결되는 경우가 많음) 앱 재시작 없이
  // 자동으로 SCO를 다시 붙이기 위한 리시버. ACL_CONNECTED가 오면 connect()를 다시 시도한다.
  private val aclStateReceiver =
      object : BroadcastReceiver() {
        override fun onReceive(receivedContext: Context?, intent: Intent?) {
          when (intent?.action) {
            BluetoothDevice.ACTION_ACL_CONNECTED -> {
              Log.d("Barota", "aclStateReceiver ACL_CONNECTED — SCO 재연결 시도")
              mainHandler.removeCallbacks(markDisconnectedRunnable)
              doConnect()
            }
            BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
              Log.d("Barota", "aclStateReceiver ACL_DISCONNECTED")
              // 실기기에서 ACL이 아주 잠깐(1초 이내) 끊겼다 바로 재연결되는 경우가 흔해서, 바로
              // Disconnected로 UI를 내리지 않고 유예시간을 두고 그때까지도 재연결이 없으면 반영한다.
              mainHandler.removeCallbacks(markDisconnectedRunnable)
              mainHandler.postDelayed(markDisconnectedRunnable, ACL_DISCONNECT_GRACE_MS)
            }
          }
        }
      }

  // ---- API 31+ 경로 ----
  private val deviceCallback =
      object : AudioDeviceCallback() {
        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
          if (_connectionState.value is WearablesConnectionState.Connected) return
          findBluetoothScoDevice()?.let(::attemptConnectModern)
        }

        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
          if (removedDevices.any { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }) {
            _connectionState.value = WearablesConnectionState.Disconnected
          }
        }
      }

  // ---- API 30 이하 경로 ----
  private val scoStateReceiver =
      object : BroadcastReceiver() {
        override fun onReceive(receivedContext: Context?, intent: Intent?) {
          val state = intent?.getIntExtra(AudioManager.EXTRA_SCO_AUDIO_STATE, AudioManager.SCO_AUDIO_STATE_ERROR)
          Log.d("Barota", "scoStateReceiver onReceive state=$state, retryCount=$scoRetryCount")
          // state=2(SCO_AUDIO_STATE_CONNECTING)는 실제 연결 전 중간 신호일 뿐인데 이걸 else 브랜치로
          // 떨어뜨려 "연결 실패"로 잘못 표시하던 버그가 있었다 — 0(끊김)→2(연결 중)→1(연결됨) 순으로
          // 오는 게 정상 시퀀스인데 중간의 2를 에러로 오인해 화면이 잠깐 잘못된 상태로 깜빡였다.
          //
          // 그런데 이것과 별개로, OS 블루투스(ACL/HFP)는 이미 붙었는데 SCO 오디오 협상 자체가
          // 종종 진짜로 실패하는 경우(2→0으로 끝남)가 실기기에서 확인됐다 — 안경은 연결음까지
          // 울렸는데 앱엔 "연결 안 됨"으로 뜨는 원인. 몇 번 짧게 재시도해서 넘어가게 한다.
          if (state == AudioManager.SCO_AUDIO_STATE_DISCONNECTED && scoRetryCount < MAX_SCO_RETRIES) {
            scoRetryCount++
            Log.d("Barota", "SCO 연결 실패 — ${SCO_RETRY_DELAY_MS}ms 후 재시도 ($scoRetryCount/$MAX_SCO_RETRIES)")
            _connectionState.value = WearablesConnectionState.Connecting
            mainHandler.postDelayed({ connectLegacy() }, SCO_RETRY_DELAY_MS)
            return
          }
          if (state == AudioManager.SCO_AUDIO_STATE_CONNECTED) {
            scoRetryCount = 0
            mainHandler.removeCallbacks(markDisconnectedRunnable)
          }
          _connectionState.value =
              when (state) {
                AudioManager.SCO_AUDIO_STATE_CONNECTED -> WearablesConnectionState.Connected(deviceName = "블루투스 기기")
                AudioManager.SCO_AUDIO_STATE_CONNECTING -> WearablesConnectionState.Connecting
                AudioManager.SCO_AUDIO_STATE_DISCONNECTED -> WearablesConnectionState.Disconnected
                else -> WearablesConnectionState.Error("오디오 라우팅에 실패했어요.")
              }
        }
      }

  override suspend fun connect() = doConnect()

  private fun doConnect() {
    Log.d("Barota", "connect() called, SDK_INT=${Build.VERSION.SDK_INT}, isBluetoothScoAvailableOffCall=${audioManager.isBluetoothScoAvailableOffCall}")
    scoRetryCount = 0
    ensureAclReceiverRegistered()
    try {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        connectModern()
      } else {
        connectLegacy()
      }
    } catch (e: SecurityException) {
      Log.d("Barota", "connect() SecurityException: ${e.message}")
      // 블루투스 권한이 아직 허용되지 않은 상태에서 호출된 경우.
      _connectionState.value = WearablesConnectionState.Error("블루투스 권한이 필요해요.")
    }
  }

  override suspend fun disconnect() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
      audioManager.clearCommunicationDevice()
      audioManager.unregisterAudioDeviceCallback(deviceCallback)
    } else {
      audioManager.stopBluetoothSco()
      @Suppress("DEPRECATION") audioManager.isBluetoothScoOn = false
      if (receiverRegistered) {
        context.unregisterReceiver(scoStateReceiver)
        receiverRegistered = false
      }
    }
    if (aclReceiverRegistered) {
      context.unregisterReceiver(aclStateReceiver)
      aclReceiverRegistered = false
    }
    _connectionState.value = WearablesConnectionState.Disconnected
  }

  /**
   * 액티비티/서비스 종료 시 호출 — [acquire]와 짝을 맞춘 참조 카운트라서, 아직 다른 쪽(화면 또는
   * 백그라운드 서비스)이 쓰고 있으면 실제로는 리시버를 해제하지 않는다. 마지막 사용자가 놓을 때만 해제.
   */
  fun releaseReceivers() {
    if (refCount > 0) refCount--
    if (refCount > 0) return
    mainHandler.removeCallbacksAndMessages(null)
    if (receiverRegistered) {
      context.unregisterReceiver(scoStateReceiver)
      receiverRegistered = false
    }
    if (aclReceiverRegistered) {
      context.unregisterReceiver(aclStateReceiver)
      aclReceiverRegistered = false
    }
  }

  private fun ensureAclReceiverRegistered() {
    if (aclReceiverRegistered) return
    val filter =
        IntentFilter().apply {
          addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
          addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
    context.registerReceiver(aclStateReceiver, filter)
    aclReceiverRegistered = true
    Log.d("Barota", "aclStateReceiver registered")
  }

  private fun connectModern() {
    audioManager.registerAudioDeviceCallback(deviceCallback, null)
    val device = findBluetoothScoDevice()
    if (device == null) {
      _connectionState.value =
          WearablesConnectionState.Error("블루투스 오디오 기기를 찾지 못했어요. 안경이 페어링돼 있는지 확인해 주세요.")
      return
    }
    attemptConnectModern(device)
  }

  private fun connectLegacy() {
    if (!receiverRegistered) {
      context.registerReceiver(scoStateReceiver, IntentFilter(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED))
      receiverRegistered = true
      Log.d("Barota", "scoStateReceiver registered")
    }
    // 실기기에서 확인된 케이스: 우리 앱이 손대기도 전에 이미 SCO가 켜져 있는 경우가 있다
    // (다른 프로세스가 이미 잡고 있던 세션 — dumpsys에서 HeadsetStateMachine state=AudioOn으로
    // 확인됨). 이 상태에서 stopBluetoothSco()로 강제로 껐다 startBluetoothSco()로 다시 켜려고
    //하면 즉시(수 ms 안에) 실패가 반복됐다 — 이미 켜져 있으면 건드리지 않고 그대로 연결됨으로 인정한다.
    if (audioManager.isBluetoothScoOn) {
      Log.d("Barota", "이미 SCO가 켜져 있어 그대로 연결됨으로 인정")
      scoRetryCount = 0
      _connectionState.value = WearablesConnectionState.Connected(deviceName = "블루투스 기기")
      return
    }
    _connectionState.value = WearablesConnectionState.Connecting
    // 이전 세션 잔여 상태가 안 지워진 채로 startBluetoothSco()를 다시 부르면 즉시(수 ms 안에)
    // 실패하는 경우가 실기기에서 확인됐다(연속 재시도 시 매번 2→0으로 순간 끝남) — 새로 시작하기
    // 전에 명시적으로 한 번 정리한다.
    audioManager.stopBluetoothSco()
    audioManager.startBluetoothSco()
    @Suppress("DEPRECATION") audioManager.isBluetoothScoOn = true
    Log.d("Barota", "startBluetoothSco() + isBluetoothScoOn=true called")
    // 이후 상태는 scoStateReceiver가 ACTION_SCO_AUDIO_STATE_UPDATED 브로드캐스트로 갱신한다.
  }

  private fun findBluetoothScoDevice(): AudioDeviceInfo? =
      audioManager.availableCommunicationDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO }

  private fun attemptConnectModern(device: AudioDeviceInfo) {
    _connectionState.value = WearablesConnectionState.Connecting
    val success = audioManager.setCommunicationDevice(device)
    _connectionState.value =
        if (success) {
          WearablesConnectionState.Connected(deviceName = device.productName?.toString() ?: "블루투스 기기")
        } else {
          WearablesConnectionState.Error("오디오 라우팅에 실패했어요.")
        }
  }

  companion object {
    private const val MAX_SCO_RETRIES = 3
    private const val SCO_RETRY_DELAY_MS = 1200L
    private const val ACL_DISCONNECT_GRACE_MS = 800L

    @Volatile private var instance: AndroidBluetoothWearablesGateway? = null

    /** 화면/서비스 어느 쪽에서 부르든 항상 같은 인스턴스를 돌려준다 — applicationContext로 고정해 Activity 누수도 방지. */
    fun getInstance(context: Context): AndroidBluetoothWearablesGateway =
        instance
            ?: synchronized(this) {
              instance ?: AndroidBluetoothWearablesGateway(context.applicationContext).also { instance = it }
            }
  }
}
