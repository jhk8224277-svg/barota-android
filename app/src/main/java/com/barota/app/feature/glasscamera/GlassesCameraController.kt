package com.barota.app.feature.glasscamera

import android.app.Activity
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.meta.wearable.dat.camera.Camera
import com.meta.wearable.dat.camera.addCamera
import com.meta.wearable.dat.camera.types.PhotoData
import com.meta.wearable.dat.camera.types.StreamConfiguration
import com.meta.wearable.dat.camera.types.VideoQuality
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.selectors.AutoDeviceSelector
import com.meta.wearable.dat.core.session.DeviceSession
import com.meta.wearable.dat.core.session.DeviceSessionState
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.PermissionStatus
import com.meta.wearable.dat.core.types.RegistrationState
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Meta Wearables DAT SDK의 등록/세션/스트림 생명주기를 프로세스 전체에서 하나만 공유한다.
 * 화면(GlassesCameraSection)의 수동 버튼 테스트와 웨이크워드로 트리거되는 백그라운드 촬영이 각자
 * 독립적으로 세션을 만들면 SDK 쪽 상태가 충돌하므로, AndroidBluetoothWearablesGateway와 같은
 * 싱글턴+참조공유 패턴을 그대로 따른다.
 *
 * 등록(안경 앱으로의 딥링크 UI)과 카메라 권한의 "최초 승인"(Meta AI 앱 팝업)은 Activity가 있어야만
 * 가능해서 [startRegistration]은 화면에서 한 번 호출해줘야 한다. 하지만 그 승인은 Meta AI 앱 쪽에
 * 영구 저장되므로, 이후에는 [capturePhoto]가 Activity 없이(백그라운드 서비스에서도) 그대로 동작한다.
 */
class GlassesCameraController private constructor(context: Context) {

  init {
    Wearables.initialize(context)
  }

  val registrationState: StateFlow<RegistrationState> get() = Wearables.registrationState

  private val mutex = Mutex()
  private var session: DeviceSession? = null
  private var camera: Camera? = null

  fun startRegistration(activity: Activity) {
    Wearables.startRegistration(activity)
  }

  /** 사진 한 장을 찍어 정규화된 JPEG 바이트로 돌려준다. 세션/스트림이 없으면 먼저 만든다. */
  suspend fun capturePhoto(): Result<ByteArray> =
      mutex.withLock {
        runCatching {
              if (Wearables.registrationState.value != RegistrationState.REGISTERED) {
                error("안경 카메라가 아직 등록되지 않았어요. 앱을 열어서 먼저 등록해주세요.")
              }
              ensureStreamingLocked()
              val stream = camera?.stream ?: error("카메라 스트림을 시작하지 못했어요.")
              val photoData = stream.capturePhoto().getOrThrow()
              photoData.toJpegBytes() ?: error("사진을 디코딩하지 못했어요.")
            }
            .also { if (it.isFailure) resetIfBroken() }
      }

  /** [mutex] 안에서만 호출한다 — session/camera 필드를 잠금 없이 건드린다. */
  private suspend fun ensureStreamingLocked() {
    val activeSession =
        session
            ?: Wearables.createSession(AutoDeviceSelector()).getOrThrow().also { created ->
              created.start()
              // start()는 비동기로 기기와의 연결을 시작만 시킨다 — 연결이 실제로 맺어지기 전에
              // addCamera/stream.start()를 부르면 "Session has already been stopped"처럼 앞뒤가
              // 안 맞는 에러가 난다(수동 UI 테스트 때는 버튼을 따로 눌러서 그 사이에 자연스럽게
              // 시간이 걸렸던 것뿐, 실제로는 이 대기가 필요했다). STARTED가 될 때까지 최대 5초 대기.
              withTimeoutOrNull(5_000) { created.state.first { it == DeviceSessionState.STARTED } }
              session = created
            }

    val permission = Wearables.checkPermissionStatus(Permission.CAMERA).getOrThrow()
    if (permission != PermissionStatus.Granted) {
      error("카메라 권한이 아직 없어요. 앱을 열어서 먼저 한 번 허용해주세요.")
    }

    if (camera == null) {
      val config = StreamConfiguration(videoQuality = VideoQuality.LOW, frameRate = 2)
      val createdCamera = activeSession.addCamera(config).getOrThrow()
      createdCamera.stream.start().getOrThrow()
      camera = createdCamera
    }
  }

  /**
   * 세션이 죽었는데 계속 재사용하며 실패만 반복하는 걸 막기 위해, 실패하면 다음 호출 때 새로
   * 만들게 한다. 로컬 참조만 지우고 실제 DAT 세션을 stop()하지 않으면, 기기 쪽엔 세션이 계속
   * "존재"해서 다음 createSession() 호출이 "A session already exists for this device"로
   * 실패하는 버그가 있었다 — 반드시 stop()부터 하고 참조를 지운다.
   */
  private fun resetIfBroken() {
    runCatching { camera?.stop() }
    runCatching { session?.stop() }
    session = null
    camera = null
  }

  companion object {
    @Volatile private var instance: GlassesCameraController? = null

    fun getInstance(context: Context): GlassesCameraController =
        instance
            ?: synchronized(this) {
              instance ?: GlassesCameraController(context.applicationContext).also { instance = it }
            }
  }
}

/**
 * DAT SDK가 준 Bitmap을 그대로 compress()하면 서버 쪽 이미지 검증기(예: Groq)가 "invalid image
 * data"로 거부하는 손상된 JPEG가 나온다 — HARDWARE 등 특수 Config의 Bitmap을 ARGB_8888로 한 번
 * 복사해 픽셀 버퍼를 정규화하면 해결된다.
 */
internal fun PhotoData.toJpegBytes(): ByteArray? {
  val bitmap: Bitmap? =
      when (this) {
        is PhotoData.Bitmap -> bitmap
        is PhotoData.HEIC -> {
          val buffer = data.duplicate().apply { rewind() }
          val bytes = ByteArray(buffer.remaining())
          buffer.get(bytes)
          BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }
      }
  bitmap ?: return null
  val safeBitmap = bitmap.copy(Bitmap.Config.ARGB_8888, false) ?: bitmap
  val output = ByteArrayOutputStream()
  safeBitmap.compress(Bitmap.CompressFormat.JPEG, 90, output)
  return output.toByteArray()
}
