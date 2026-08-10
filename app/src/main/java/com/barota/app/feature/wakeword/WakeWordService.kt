package com.barota.app.feature.wakeword

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import com.barota.app.BuildConfig
import com.barota.app.MainActivity
import com.barota.app.R
import com.barota.app.feature.assistant.AssistantOrchestrator
import com.barota.app.feature.assistant.GroqApiClient
import com.barota.app.feature.assistant.LlmIntentParser
import com.barota.app.feature.assistant.RuleBasedIntentParser
import com.barota.app.feature.bus.RealBusRepository
import com.barota.app.feature.glasscamera.GlassesCameraController
import com.barota.app.feature.glasscamera.GroqVisionClient
import com.barota.app.feature.location.AndroidLocationProvider
import com.barota.app.feature.place.KakaoPlaceSearchRepository
import com.barota.app.feature.route.OdsayRouteRepository
import com.barota.app.feature.subway.RealSubwayRepository
import com.barota.app.feature.voice.AndroidSpeechRecognizerGateway
import com.barota.app.feature.voice.AndroidTextToSpeechOutput
import com.barota.app.feature.voice.FakeSpeechRecognizerGateway
import com.barota.app.feature.walking.TmapWalkingGuideRepository
import com.barota.app.feature.wearables.AndroidBluetoothWearablesGateway
import com.barota.app.network.KakaoLocalApi
import com.barota.app.network.OdsayRouteApi
import com.barota.app.network.SeoulBusApi
import com.barota.app.network.SeoulSubwayApi
import com.barota.app.network.TmapPedestrianApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * "바로타" 웨이크워드를 앱을 안 열어도(백그라운드에서도) 상시 대기하는 포그라운드 서비스.
 * MainActivity의 Compose 쪽에도 같은 루프가 있었지만, 그건 앱이 열려있을 때만 동작해서
 * "안경만 쓰고 앱은 안 켜고 바로 말한다"는 요구를 못 채웠다 — 이 서비스로 옮겨서 해결한다.
 * MainActivity와 동시에 마이크를 잡지 않도록, MainActivity 쪽 웨이크워드 루프는 제거했다
 * (그쪽은 이제 이 서비스의 시작/중지만 담당).
 *
 * Repository/Orchestrator 의존성은 MainActivity와 공유하지 못하므로(별도 컴포넌트) 여기서
 * 똑같이 새로 만든다 — 전부 OkHttp/Context 기반 경량 래퍼라 중복 생성 비용은 낮다.
 */
class WakeWordService : Service() {

  // SpeechRecognizer는 메인 스레드에서만 생성/호출 가능 — 기본 디스패처(백그라운드 스레드풀)로
  // 두면 "SpeechRecognizer should be used only from the application's main thread" 예외로 죽는다.
  private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
  private var loopJob: Job? = null
  private var isProcessing = false

  private val busRepository by lazy { RealBusRepository(SeoulBusApi(BuildConfig.SEOUL_BUS_API_KEY)) }
  private val subwayRepository by lazy { RealSubwayRepository(SeoulSubwayApi()) }
  private val kakaoLocalApi by lazy { KakaoLocalApi(BuildConfig.KAKAO_REST_API_KEY) }
  private val placeSearchRepository by lazy { KakaoPlaceSearchRepository(kakaoLocalApi) }
  private val routeRepository by lazy {
    OdsayRouteRepository(OdsayRouteApi(BuildConfig.ODSAY_API_KEY), placeSearchRepository, busRepository, subwayRepository)
  }
  private val walkingGuideRepository by lazy {
    TmapWalkingGuideRepository(TmapPedestrianApi(BuildConfig.TMAP_APP_KEY), kakaoLocalApi)
  }
  private val intentParser by lazy {
    LlmIntentParser(GroqApiClient(BuildConfig.GROQ_API_KEY), RuleBasedIntentParser())
  }
  private val speechRecognizer by lazy { AndroidSpeechRecognizerGateway(this) }
  private val speechOutput by lazy { AndroidTextToSpeechOutput(this) }
  // MainActivity와 프로세스 전체에서 같은 인스턴스를 공유한다 — 자세한 이유는
  // AndroidBluetoothWearablesGateway의 클래스 주석 참고(리시버 중복 등록으로 인한 연결 불안정 방지).
  private val wearablesGateway by lazy { AndroidBluetoothWearablesGateway.getInstance(this) }
  private val locationProvider by lazy { AndroidLocationProvider(this) }
  private val visionClient by lazy { GroqVisionClient(BuildConfig.GROQ_API_KEY) }
  // MainActivity와 프로세스 전체에서 같은 인스턴스를 공유한다 — 화면에서 등록/권한을 승인해두면
  // 그 뒤로는 이 백그라운드 서비스에서도 Activity 없이 바로 촬영할 수 있다.
  private val cameraController by lazy { GlassesCameraController.getInstance(this) }

  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    startForegroundWithNotification()
    if (loopJob?.isActive != true) {
      wearablesGateway.acquire()
      scope.launch { wearablesGateway.connect() }
      loopJob = scope.launch { listenLoop() }
    }
    return START_STICKY
  }

  private suspend fun listenLoop() {
    while (true) {
      if (!isProcessing) {
        val transcript = speechRecognizer.listenOnce().getOrNull()
        // STT가 "바로타야"를 "바로 타요"처럼 띄어쓰기·어미를 다르게 받아적는 경우가 실기기에서
        // 흔히 확인됐다 — 공백 없는 "바로타" 완전일치만 보던 기존 로직은 이런 변형을 다 놓쳤다.
        val match = transcript?.let { WAKE_WORD_REGEX.find(it) }
        if (match != null) {
          Log.d("Barota", "[WakeWordService] 웨이크워드 감지: $transcript")
          val remainder = transcript.substring(match.range.last + 1).trimStart(' ', ',', '.', '!', '?')
          handleQuery(remainder.ifBlank { null })
        }
      }
      delay(300)
    }
  }

  private suspend fun handleQuery(presetText: String?) {
    isProcessing = true
    val recognizer = presetText?.let { FakeSpeechRecognizerGateway(it) } ?: speechRecognizer
    val orchestrator =
        AssistantOrchestrator(
            speechRecognizer = recognizer,
            intentParser = intentParser,
            busRepository = busRepository,
            subwayRepository = subwayRepository,
            speechOutput = speechOutput,
            wearablesGateway = wearablesGateway,
            locationProvider = locationProvider,
            routeRepository = routeRepository,
            walkingGuideRepository = walkingGuideRepository,
            visionClient = visionClient,
            cameraController = cameraController,
        )
    runCatching { orchestrator.handleQuery() }
        .onFailure { e -> Log.d("Barota", "[WakeWordService] handleQuery 실패: ${e.message}") }
    isProcessing = false
  }

  override fun onDestroy() {
    loopJob?.cancel()
    speechOutput.shutdown()
    wearablesGateway.releaseReceivers()
    scope.cancel()
    super.onDestroy()
  }

  private fun startForegroundWithNotification() {
    val channelId = "wake_word_channel"
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      val channel =
          NotificationChannel(channelId, "바로타 웨이크워드 대기", NotificationManager.IMPORTANCE_LOW)
      getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
    val openAppIntent =
        PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE,
        )
    val notification =
        Notification.Builder(this, channelId)
            .setContentTitle("바로타가 \"바로타\"를 듣고 있어요")
            .setContentText("앱을 안 열어도 안경에 대고 \"바로타\"라고 부르면 돼요")
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentIntent(openAppIntent)
            .setOngoing(true)
            .build()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
      startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
    } else {
      startForeground(NOTIFICATION_ID, notification)
    }
  }

  companion object {
    private const val NOTIFICATION_ID = 4201
    // "바로" + (공백 있어도 됨) + "타" + 흔한 어미(야/요, 없어도 됨) — STT가 "바로타야"를
    // "바로 타요"/"바로타" 등으로 다르게 받아적는 실기기 케이스를 폭넓게 잡는다.
    private val WAKE_WORD_REGEX = Regex("바로\\s?타[야요]?")
  }
}
