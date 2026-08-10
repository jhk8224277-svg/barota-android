package com.barota.app

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DirectionsBus
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Train
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.barota.app.ui.theme.BarotaActiveGreen
import com.barota.app.ui.theme.BarotaAmber
import com.barota.app.ui.theme.BarotaMuted
import com.barota.app.ui.theme.BarotaNavy
import com.barota.app.core.model.AssistantIntent
import com.barota.app.core.model.WearablesConnectionState
import com.barota.app.feature.assistant.AssistantOrchestrator
import com.barota.app.feature.assistant.GroqApiClient
import com.barota.app.feature.assistant.LlmIntentParser
import com.barota.app.feature.assistant.RuleBasedIntentParser
import com.barota.app.feature.bus.RealBusRepository
import com.barota.app.feature.favorites.FavoriteQuery
import com.barota.app.feature.favorites.FavoritesStore
import com.barota.app.feature.location.AndroidLocationProvider
import com.barota.app.feature.permissions.RequiredPermissions
import com.barota.app.feature.place.KakaoPlaceSearchRepository
import com.barota.app.feature.route.OdsayRouteRepository
import com.barota.app.feature.subway.RealSubwayRepository
import com.barota.app.feature.voice.AndroidSpeechRecognizerGateway
import com.barota.app.feature.voice.AndroidTextToSpeechOutput
import com.barota.app.feature.voice.FakeSpeechOutput
import com.barota.app.feature.voice.FakeSpeechRecognizerGateway
import com.barota.app.feature.voice.SpeechRecognizerGateway
import com.barota.app.feature.walking.TmapWalkingGuideRepository
import com.barota.app.feature.wearables.AndroidBluetoothWearablesGateway
import com.barota.app.network.KakaoLocalApi
import com.barota.app.network.OdsayRouteApi
import com.barota.app.network.SeoulBusApi
import com.barota.app.network.SeoulSubwayApi
import com.barota.app.network.TmapPedestrianApi
import com.barota.app.feature.glasscamera.GlassesCameraController
import com.barota.app.feature.glasscamera.GlassesCameraSection
import com.barota.app.feature.glasscamera.GroqVisionClient
import com.barota.app.feature.wakeword.WakeWordService
import com.barota.app.ui.theme.BarotaTheme
import java.io.File
import kotlinx.coroutines.launch

/**
 * DEVELOPMENT_PLAN.md 6/8단계(휴대폰 수직 통합 + 디버그 화면) 검증용 화면.
 * 실제 마이크/스피커(안경 또는 폰) 대신 텍스트 입력으로 발화를 흉내내
 * STT/TTS 없이도 IntentParser -> BusRepository -> 상태머신 전체 파이프라인을 확인할 수 있다.
 * 연결상태·인식문장·파싱결과·오류로그를 화면에 남겨 데모/디버깅에 쓴다 (8단계 요구사항).
 * WearablesGateway/실제 SpeechRecognizerGateway 연결은 3, 7단계에서 이 화면 대신 실제 구현으로 교체한다.
 */
class MainActivity : ComponentActivity() {
  // 기본 비서 앱으로 등록된 상태에서 전원 버튼을 길게 누르면 ACTION_ASSIST로 이 액티비티가
  // (재)실행된다. singleTask라서 이미 떠 있으면 onNewIntent로 들어오므로, 값 변경으로
  // Compose 쪽 LaunchedEffect를 다시 트리거하기 위해 매번 다른 값(현재시각)을 담는다.
  private val assistTrigger = mutableLongStateOf(0L)

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    handleIntent(intent)
    setContent {
      BarotaTheme {
        Surface(modifier = Modifier.fillMaxSize()) { BarotaScreen(assistTrigger = assistTrigger) }
      }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    handleIntent(intent)
  }

  private fun handleIntent(intent: Intent?) {
    if (intent?.action == Intent.ACTION_ASSIST) {
      assistTrigger.longValue = System.currentTimeMillis()
    }
  }
}

private data class LogEntry(val label: String, val detail: String)

@Composable
fun BarotaScreen(assistTrigger: State<Long> = remember { mutableLongStateOf(0L) }) {
  val context = LocalContext.current
  // onClick 람다는 컴포저블 컨텍스트 밖이라 stringResource()를 직접 못 부르므로 미리 값으로 뽑아둔다.
  val labelLogUtterance = stringResource(R.string.log_label_utterance)
  val labelLogParsedIntent = stringResource(R.string.log_label_parsed_intent)
  val labelLogResponse = stringResource(R.string.log_label_response)
  val labelLogError = stringResource(R.string.log_label_error)
  val labelLogNone = stringResource(R.string.log_value_none)
  val labelLogUnknownError = stringResource(R.string.log_value_unknown_error)
  val labelFavoriteAddSuccess = stringResource(R.string.favorite_add_success_label)
  val labelFavoriteAddFailure = stringResource(R.string.favorite_add_failure_label)
  val labelFavoriteAddFailureDetail = stringResource(R.string.favorite_add_failure_detail)
  var utterance by remember { mutableStateOf("성북구청에서 강남 방향 142번 언제 와?") }
  var isProcessing by remember { mutableStateOf(false) }
  // 기본값 false로 시작한다 — 안드로이드는 "백그라운드에서 자동 시작된" 포그라운드 서비스에
  // 마이크(microphone) 타입 접근을 막는다(스파이앱 방지 보안정책). 버튼을 직접 눌러서 켜야
  // "포그라운드에서 시작"으로 인정되어 정상 동작한다 — 한 번 켜두면 그 뒤로는 앱을 꺼도 유지된다.
  var wakeWordActive by remember { mutableStateOf(false) }
  var deniedPermissions by remember { mutableStateOf<List<String>>(emptyList()) }
  var logExpanded by remember { mutableStateOf(false) }
  val logEntries = remember { mutableStateListOf<LogEntry>() }
  val scope = rememberCoroutineScope()

  val busRepository = remember { RealBusRepository(SeoulBusApi(BuildConfig.SEOUL_BUS_API_KEY)) }
  val subwayRepository = remember { RealSubwayRepository(SeoulSubwayApi()) }
  val kakaoLocalApi = remember { KakaoLocalApi(BuildConfig.KAKAO_REST_API_KEY) }
  val placeSearchRepository = remember { KakaoPlaceSearchRepository(kakaoLocalApi) }
  val routeRepository =
      remember {
        OdsayRouteRepository(
            OdsayRouteApi(BuildConfig.ODSAY_API_KEY),
            placeSearchRepository,
            busRepository,
            subwayRepository,
        )
      }
  val walkingGuideRepository =
      remember { TmapWalkingGuideRepository(TmapPedestrianApi(BuildConfig.TMAP_APP_KEY), kakaoLocalApi) }
  // Groq API 키가 비어있거나 호출이 실패하면 LlmIntentParser가 자동으로 규칙기반으로 폴백한다.
  val intentParser =
      remember {
        LlmIntentParser(
            llmClient = GroqApiClient(BuildConfig.GROQ_API_KEY),
            fallback = RuleBasedIntentParser(),
        )
      }
  val speechOutput = remember { FakeSpeechOutput() }
  // 실제 마이크/스피커 경로. 폰에서 "마이크로 말하기" 버튼을 누르면 이쪽을 쓴다.
  val realSpeechRecognizer = remember { AndroidSpeechRecognizerGateway(context) }
  val realSpeechOutput = remember { AndroidTextToSpeechOutput(context) }
  val visionClient = remember { GroqVisionClient(BuildConfig.GROQ_API_KEY) }
  val cameraController = remember { GlassesCameraController.getInstance(context) }
  // WakeWordService와 프로세스 전체에서 같은 인스턴스를 공유한다 — 각자 따로 만들면 두 개의
  // BroadcastReceiver가 같은 SCO 세션을 동시에 잡았다 놨다 하면서 연결이 오락가락하던 버그가 있었다.
  val wearablesGateway = remember { AndroidBluetoothWearablesGateway.getInstance(context).also { it.acquire() } }
  DisposableEffect(Unit) {
    onDispose {
      realSpeechOutput.shutdown()
      wearablesGateway.releaseReceivers()
    }
  }
  val locationProvider = remember { AndroidLocationProvider(context) }
  val favoritesStore = remember { FavoritesStore(context) }
  val connectionState by wearablesGateway.connectionState.collectAsState()
  val favorites by favoritesStore.favorites.collectAsState(initial = emptyList())

  // 안드로이드는 포그라운드 위치권한(ACCESS_FINE_LOCATION)과 백그라운드("항상 허용") 권한을
  // 한 다이얼로그에서 같이 못 받게 막아놨다 — 포그라운드가 먼저 승인된 뒤에 백그라운드를
  // 별도로 요청해야 한다. 웨이크워드 서비스가 화면이 꺼진 상태에서도 목적지 위치를 가져오려면
  // 이게 필요하다.
  val backgroundLocationLauncher =
      rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }

  val permissionLauncher =
      rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        deniedPermissions = results.filterValues { granted -> !granted }.keys.toList()
        if (results[android.Manifest.permission.ACCESS_FINE_LOCATION] == true &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        ) {
          backgroundLocationLauncher.launch(android.Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        }
      }

  LaunchedEffect(Unit) {
    wearablesGateway.connect()
    permissionLauncher.launch(RequiredPermissions.all)
  }

  // 실제 마이크 버튼, ACTION_ASSIST(전원버튼 길게 누르기), 웨이크워드 전부 이 함수를 쓴다.
  // detailedGuide=true는 "초행길" 버튼 전용 — GPS 목적지 경로안내일 때 T map 상세 도보 안내를 붙인다.
  // recognizer를 바꿔 끼울 수 있게 한 건, 웨이크워드가 "바로타야 청량리역 가고 싶어"처럼 명령까지
  // 한 번에 들었을 때 다시 듣지 않고 그 문장을 바로 흘려보내기 위함(FakeSpeechRecognizerGateway 사용).
  suspend fun startVoiceQuery(
      detailedGuide: Boolean = false,
      recognizer: SpeechRecognizerGateway = realSpeechRecognizer,
  ) {
    if (isProcessing) return
    isProcessing = true
    val orchestrator =
        AssistantOrchestrator(
            speechRecognizer = recognizer,
            intentParser = intentParser,
            busRepository = busRepository,
            subwayRepository = subwayRepository,
            speechOutput = realSpeechOutput,
            wearablesGateway = wearablesGateway,
            locationProvider = locationProvider,
            routeRepository = routeRepository,
            walkingGuideRepository = walkingGuideRepository,
            visionClient = visionClient,
            cameraController = cameraController,
        )
    runCatching { orchestrator.handleQuery(detailedGuide) }
        .onSuccess {
          logEntries.add(
              0,
              LogEntry(labelLogParsedIntent, orchestrator.lastIntent?.let(::describeIntent) ?: labelLogNone),
          )
        }
        .onFailure { e -> logEntries.add(0, LogEntry(labelLogError, e.message ?: labelLogUnknownError)) }
    isProcessing = false
  }

  // 텍스트 입력창/즐겨찾기 카드 탭처럼 "이미 완성된 문장"이 있을 때 쓰는 경로 — 마이크로 다시
  // 듣지 않고 FakeSpeechRecognizerGateway로 바로 흘려보낸다. 질문하기 버튼과 즐겨찾기 탭이 공유한다.
  suspend fun runTypedQuery(text: String) {
    if (isProcessing || text.isBlank()) return
    isProcessing = true
    val orchestrator =
        AssistantOrchestrator(
            speechRecognizer = FakeSpeechRecognizerGateway(text),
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
        .onSuccess {
          logEntries.add(0, LogEntry(labelLogUtterance, text))
          logEntries.add(
              0,
              LogEntry(labelLogParsedIntent, orchestrator.lastIntent?.let(::describeIntent) ?: labelLogNone),
          )
          logEntries.add(0, LogEntry(labelLogResponse, speechOutput.lastSpoken ?: labelLogNone))
        }
        .onFailure { e -> logEntries.add(0, LogEntry(labelLogError, e.message ?: labelLogUnknownError)) }
    isProcessing = false
  }

  LaunchedEffect(assistTrigger.value) {
    if (assistTrigger.value != 0L) startVoiceQuery()
  }

  // 웨이크워드("바로타") 상시 대기는 WakeWordService(포그라운드 서비스)가 전담한다 — 앱을 안
  // 열어도(백그라운드에서도) 계속 듣게 하려면 Compose 쪽 루프로는 안 되고 서비스가 필요하다.
  // 여기서는 그 서비스를 시작/중지만 한다(마이크 세션이 겹치지 않도록 이 화면 자체는 안 듣는다).
  LaunchedEffect(wakeWordActive) {
    val serviceIntent = Intent(context, WakeWordService::class.java)
    if (wakeWordActive) {
      context.startForegroundService(serviceIntent)
    } else {
      context.stopService(serviceIntent)
    }
  }

  val glassesConnected = connectionState is WearablesConnectionState.Connected
  val glassesStatusText =
      when (val s = connectionState) {
        is WearablesConnectionState.Connected -> stringResource(R.string.glasses_chip_connected)
        WearablesConnectionState.Connecting -> stringResource(R.string.wearables_status_connecting)
        WearablesConnectionState.Disconnected -> stringResource(R.string.glasses_chip_disconnected)
        is WearablesConnectionState.Error -> stringResource(R.string.wearables_status_error, s.message)
      }

  Column(
      modifier =
          Modifier.fillMaxSize()
              .verticalScroll(rememberScrollState())
              .padding(horizontal = 20.dp, vertical = 20.dp),
  ) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
      Text(
          text = stringResource(R.string.app_name),
          style = MaterialTheme.typography.headlineMedium,
          fontWeight = FontWeight.Bold,
          color = BarotaNavy,
          modifier = Modifier.weight(1f),
      )
      StatusPill(icon = Icons.Filled.Bluetooth, text = glassesStatusText, active = glassesConnected)
      Spacer(modifier = Modifier.width(4.dp))
      IconButton(onClick = { context.startActivity(Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)) }) {
        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.assist_settings_button), tint = BarotaMuted)
      }
    }
    if (deniedPermissions.isNotEmpty()) {
      Text(
          text =
              stringResource(
                  R.string.permissions_denied,
                  deniedPermissions.joinToString(", ") { it.substringAfterLast('.') },
              ),
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.error,
          modifier = Modifier.padding(top = 4.dp),
      )
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
    ) {
      Column(modifier = Modifier.padding(22.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Box(
              modifier =
                  Modifier.size(72.dp)
                      .clip(CircleShape)
                      .background(if (wakeWordActive) BarotaAmber.copy(alpha = 0.18f) else Color.White),
              contentAlignment = Alignment.Center,
          ) {
            Icon(
                Icons.Filled.Mic,
                contentDescription = null,
                tint = if (wakeWordActive) BarotaAmber else BarotaNavy,
                modifier = Modifier.size(34.dp),
            )
          }
          Spacer(modifier = Modifier.width(16.dp))
          Column {
            Text(
                text =
                    if (wakeWordActive) stringResource(R.string.wake_status_title_active)
                    else stringResource(R.string.wake_status_title_inactive),
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text =
                    if (wakeWordActive) stringResource(R.string.wake_status_subtitle_active)
                    else stringResource(R.string.wake_status_subtitle_inactive),
                style = MaterialTheme.typography.bodyMedium,
                color = BarotaMuted,
            )
          }
        }
        Row(modifier = Modifier.padding(top = 16.dp)) {
          StatusPill(icon = Icons.Filled.Bluetooth, text = glassesStatusText, active = glassesConnected)
          Spacer(modifier = Modifier.width(8.dp))
          StatusPill(
              icon = Icons.Filled.Mic,
              text = if (wakeWordActive) stringResource(R.string.wake_chip_on) else stringResource(R.string.wake_chip_off),
              active = wakeWordActive,
              onClick = { wakeWordActive = !wakeWordActive },
          )
        }
      }
    }

    Text(
        text = stringResource(R.string.favorites_title),
        style = MaterialTheme.typography.titleLarge,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(top = 28.dp, bottom = 12.dp),
    )
    if (favorites.isNotEmpty()) {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        favorites.forEach { favorite ->
          FavoriteRow(favorite = favorite, onClick = { scope.launch { runTypedQuery(favorite.toUtterance()) } })
        }
      }
    } else {
      Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
          modifier = Modifier.fillMaxWidth(),
      ) {
        Text(
            text = stringResource(R.string.favorites_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = BarotaMuted,
            modifier = Modifier.padding(20.dp),
        )
      }
    }

    OutlinedTextField(
        value = utterance,
        onValueChange = { utterance = it },
        placeholder = { Text(stringResource(R.string.utterance_input_label)) },
        singleLine = true,
        textStyle = MaterialTheme.typography.bodyLarge,
        shape = RoundedCornerShape(16.dp),
        trailingIcon = {
          IconButton(enabled = !isProcessing, onClick = { scope.launch { startVoiceQuery() } }) {
            Icon(Icons.Filled.Mic, contentDescription = stringResource(R.string.mic_button), tint = BarotaNavy)
          }
        },
        modifier = Modifier.fillMaxWidth().padding(top = 28.dp),
    )

    Row(modifier = Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      Button(
          enabled = !isProcessing,
          shape = RoundedCornerShape(14.dp),
          contentPadding = PaddingValues(vertical = 16.dp),
          colors = ButtonDefaults.buttonColors(containerColor = BarotaNavy, contentColor = Color.White),
          onClick = { scope.launch { runTypedQuery(utterance) } },
          modifier = Modifier.weight(1f),
      ) {
        Icon(Icons.Filled.Mic, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(if (isProcessing) stringResource(R.string.ask_button_processing) else stringResource(R.string.ask_button))
      }

      OutlinedButton(
          shape = RoundedCornerShape(14.dp),
          contentPadding = PaddingValues(vertical = 16.dp),
          onClick = {
            val currentUtterance = utterance
            scope.launch {
              val intent = intentParser.parse(currentUtterance)
              val favorite =
                  when (intent) {
                    is AssistantIntent.BusArrival -> {
                      val stopName = intent.stopName
                      val routeNumber = intent.routeNumber
                      if (stopName != null && routeNumber != null) {
                        FavoriteQuery.Bus(stopName, routeNumber, intent.direction)
                      } else {
                        null
                      }
                    }
                    is AssistantIntent.SubwayArrival -> {
                      val stationName = intent.stationName
                      val direction = intent.direction
                      if (stationName != null && direction != null) {
                        FavoriteQuery.Subway(stationName, direction)
                      } else {
                        null
                      }
                    }
                    else -> null
                  }
              if (favorite != null) {
                favoritesStore.add(favorite)
                logEntries.add(0, LogEntry(labelFavoriteAddSuccess, favorite.label()))
              } else {
                logEntries.add(0, LogEntry(labelFavoriteAddFailure, labelFavoriteAddFailureDetail))
              }
            }
          },
          modifier = Modifier.weight(1f),
      ) {
        Icon(Icons.Filled.Star, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.favorite_add_button))
      }
    }

    // GPS 목적지 경로안내 전용 버튼 2개. 익숙한 길=버스/지하철 번호+시간만, 초행길=정류장까지
    // T map 상세 도보 안내(거리+방향+도로명)까지 붙여서 말한다.
    Row(modifier = Modifier.fillMaxWidth().padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
      OutlinedButton(
          enabled = !isProcessing,
          shape = RoundedCornerShape(14.dp),
          contentPadding = PaddingValues(vertical = 16.dp),
          border = BorderStroke(1.5.dp, BarotaAmber),
          onClick = { scope.launch { startVoiceQuery(detailedGuide = false) } },
          modifier = Modifier.weight(1f),
      ) {
        Icon(Icons.Filled.Route, contentDescription = null, tint = BarotaAmber, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.familiar_route_button), color = BarotaAmber)
      }
      OutlinedButton(
          enabled = !isProcessing,
          shape = RoundedCornerShape(14.dp),
          contentPadding = PaddingValues(vertical = 16.dp),
          onClick = { scope.launch { startVoiceQuery(detailedGuide = true) } },
          modifier = Modifier.weight(1f),
      ) {
        Icon(Icons.Filled.Place, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(stringResource(R.string.unfamiliar_route_button))
      }
    }

    // 마이크 물리 버튼 — 실기기에서만 의미 있다(에뮬레이터/일부 기기는 음성인식 서비스가 없어 실패할 수 있음).
    // 별도 버튼 UI 없이도 위 입력창 마이크 아이콘/질문하기 버튼으로 같은 경로를 탈 수 있어 여기선 숨겨둔다.

    HorizontalDivider(modifier = Modifier.padding(top = 32.dp))
    Row(
        modifier = Modifier.fillMaxWidth().clickable { logExpanded = !logExpanded }.padding(vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(text = stringResource(R.string.log_section_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(
            text = logEntries.firstOrNull()?.let { "${it.label}: ${it.detail}" } ?: stringResource(R.string.log_empty),
            style = MaterialTheme.typography.bodyMedium,
            color = BarotaMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
      }
      Icon(
          if (logExpanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
          contentDescription = null,
          tint = BarotaMuted,
      )
    }
    if (logExpanded) {
      Column(modifier = Modifier.padding(bottom = 16.dp)) {
        if (logEntries.isEmpty()) {
          Text(stringResource(R.string.log_empty), style = MaterialTheme.typography.bodySmall, color = BarotaMuted)
        }
        logEntries.forEach { entry ->
          Text(
              text = "${entry.label}: ${entry.detail}",
              style = MaterialTheme.typography.bodySmall,
              modifier = Modifier.padding(vertical = 4.dp),
          )
        }
      }
    }
    // 안경 카메라(DAT SDK)로 찍은 사진을 Groq 비전 모델에 보내 설명을 받고 TTS로 읽어준다.
    GlassesCameraSection(
        onPhotoCaptured = { jpegBytes ->
          val file = File(context.filesDir, "glasses_capture_${System.currentTimeMillis()}.jpg")
          file.writeBytes(jpegBytes)
          logEntries.add(0, LogEntry("카메라 캡처", "${file.name} (${jpegBytes.size} bytes) 저장됨"))
          visionClient
              .describeImage(
                  jpegBytes,
                  "당신은 시각장애인을 위한 보행 안내 보조원입니다. 이 사진은 사용자의 안경에 달린 " +
                      "카메라로 방금 찍은 것입니다. 사진에 보이는 주요 사물, 간판, 건물, 방향 단서를 " +
                      "한국어로 2~3문장 이내로 간결하게 설명하세요. 실제 거리(미터)는 사진만으로 알 수 " +
                      "없으니 추측한 숫자를 말하지 말고, 대신 '오른쪽에', '바로 앞에' 같은 상대적 " +
                      "위치로 안내하세요.",
              )
              .onSuccess { description ->
                logEntries.add(0, LogEntry("카메라 설명", description))
                realSpeechOutput.speak(description)
              }
              .onFailure { e -> logEntries.add(0, LogEntry("카메라 설명 실패", e.message ?: "알 수 없는 오류")) }
        },
    )
    Spacer(modifier = Modifier.height(24.dp))
  }
}

@Composable
private fun StatusPill(icon: ImageVector, text: String, active: Boolean, onClick: (() -> Unit)? = null) {
  Surface(
      shape = RoundedCornerShape(50),
      color = if (active) BarotaActiveGreen else MaterialTheme.colorScheme.surface,
      border = if (active) null else BorderStroke(1.dp, BarotaMuted.copy(alpha = 0.35f)),
      modifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier,
  ) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
      Icon(
          icon,
          contentDescription = null,
          tint = if (active) Color.White else BarotaMuted,
          modifier = Modifier.size(16.dp),
      )
      Spacer(modifier = Modifier.width(5.dp))
      Text(text, style = MaterialTheme.typography.bodyMedium, color = if (active) Color.White else BarotaMuted)
    }
  }
}

@Composable
private fun FavoriteRow(favorite: FavoriteQuery, onClick: () -> Unit) {
  Card(
      shape = RoundedCornerShape(16.dp),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
      modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
  ) {
    Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
      Box(
          modifier = Modifier.size(48.dp).clip(CircleShape).background(MaterialTheme.colorScheme.background),
          contentAlignment = Alignment.Center,
      ) {
        Icon(
            imageVector = if (favorite is FavoriteQuery.Bus) Icons.Filled.DirectionsBus else Icons.Filled.Train,
            contentDescription = null,
            tint = BarotaNavy,
            modifier = Modifier.size(22.dp),
        )
      }
      Spacer(modifier = Modifier.width(14.dp))
      Column(modifier = Modifier.weight(1f)) {
        Text(text = favoriteTitle(favorite), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Text(text = stringResource(R.string.favorite_subtitle), style = MaterialTheme.typography.bodyMedium, color = BarotaMuted)
      }
      Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = BarotaMuted)
    }
  }
}

private fun favoriteTitle(favorite: FavoriteQuery): String =
    when (favorite) {
      is FavoriteQuery.Bus -> "${favorite.stopName} · ${favorite.routeNumber}번"
      is FavoriteQuery.Subway -> "${favorite.stationName}역"
    }

private fun describeIntent(intent: AssistantIntent): String =
    when (intent) {
      is AssistantIntent.BusArrival ->
          "stopName=${intent.stopName}, routeNumber=${intent.routeNumber}, " +
              "direction=${intent.direction}, destination=${intent.destination}"
      is AssistantIntent.SubwayArrival ->
          "stationName=${intent.stationName}, direction=${intent.direction}"
      is AssistantIntent.SubwayRoute ->
          "originStationName=${intent.originStationName}, destinationStationName=${intent.destinationStationName}"
      is AssistantIntent.DestinationRoute -> "destinationName=${intent.destinationName}"
      AssistantIntent.DescribeSurroundings -> "안경 카메라로 주변 설명"
      is AssistantIntent.NeedsClarification -> "재질문 필요: ${intent.question}"
      AssistantIntent.Unrecognized -> "인식 불가"
    }
