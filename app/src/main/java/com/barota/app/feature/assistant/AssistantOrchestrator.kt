package com.barota.app.feature.assistant

import com.barota.app.core.model.AssistantIntent
import com.barota.app.core.model.AssistantState
import com.barota.app.core.model.BusArrivalResult
import com.barota.app.core.model.DestinationRouteResult
import com.barota.app.core.model.GeoPoint
import com.barota.app.core.model.SubwayArrivalResult
import com.barota.app.core.model.SubwayRouteResult
import com.barota.app.core.model.WearablesConnectionState
import com.barota.app.feature.bus.BusRepository
import com.barota.app.feature.glasscamera.GlassesCameraController
import com.barota.app.feature.glasscamera.VisionClient
import com.barota.app.feature.location.LocationProvider
import com.barota.app.feature.route.RouteRepository
import com.barota.app.feature.subway.SubwayRepository
import com.barota.app.feature.voice.SpeechOutput
import com.barota.app.feature.voice.SpeechRecognizerGateway
import com.barota.app.feature.walking.WalkingGuideRepository
import com.barota.app.feature.wearables.WearablesGateway
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * DEVELOPMENT_PLAN.md 6단계 상태머신을 실행한다:
 * IDLE -> LISTENING -> TRANSCRIBING -> UNDERSTANDING -> FETCHING -> SPEAKING -> IDLE
 *
 * 안경/폰 여부와 무관하게 동작하도록 모든 의존성을 인터페이스로 주입받는다 (7단계에서
 * WearablesGateway 기반 구현으로 교체해도 이 클래스는 바뀌지 않는다).
 *
 * [wearablesGateway]는 선택 의존성이다. null이면(또는 아직 폰 전용 모드면) 안경 관련
 * 안내를 건너뛴다 — 값이 있고 연결이 끊겨 있으면 안내 문구만 말하고 폰 입출력으로 계속
 * 진행한다 (DEVELOPMENT_PLAN.md 7단계 완료조건: "연결이 끊기면 휴대폰 입출력으로 전환").
 */
class AssistantOrchestrator(
    private val speechRecognizer: SpeechRecognizerGateway,
    private val intentParser: IntentParser,
    private val busRepository: BusRepository,
    private val subwayRepository: SubwayRepository,
    private val speechOutput: SpeechOutput,
    private val wearablesGateway: WearablesGateway? = null,
    private val locationProvider: LocationProvider? = null,
    private val routeRepository: RouteRepository? = null,
    private val walkingGuideRepository: WalkingGuideRepository? = null,
    private val visionClient: VisionClient? = null,
    private val cameraController: GlassesCameraController? = null,
) {
  private val _state = MutableStateFlow<AssistantState>(AssistantState.Idle)
  val state: StateFlow<AssistantState> = _state

  /** 처리 중 버튼 연타/중복 질의를 막기 위한 가드. */
  val isBusy: Boolean
    get() = _state.value != AssistantState.Idle

  /**
   * 가장 최근 [handleQuery] 실행에서 파싱된 의도. 디버그 화면에서 보여주기 위한 값으로,
   * 이걸 위해 intentParser.parse를 별도로 다시 호출하지 않는다 (LLM 파서는 호출마다 과금되므로
   * 중복 호출을 피한다).
   */
  var lastIntent: AssistantIntent? = null
    private set

  /**
   * [detailedGuide]는 "초행길" 버튼에서만 true로 넘어온다 — DestinationRoute 의도일 때만 의미가
   * 있고(T map 상세 도보 안내를 붙일지), 다른 의도에서는 무시된다.
   */
  suspend fun handleQuery(detailedGuide: Boolean = false) {
    if (isBusy) return

    // 블루투스 SCO는 유휴 상태가 길어지면 안경을 벗지 않아도 저절로 끊기곤 한다(전력 절약 목적).
    // 그래서 매 질의 시작 시 재연결을 먼저 시도하고, 잠깐 결과를 기다린 뒤 상태를 확인한다 —
    // 안경을 다시 썼다면(=블루투스 사거리 안이라면) 이 시점에 다시 붙어야 폰 스피커로
    // 새 나가는 일이 없다.
    wearablesGateway?.let {
      it.connect()
      delay(300)
      if (it.connectionState.value is WearablesConnectionState.Disconnected) {
        speechOutput.speak("안경 연결이 끊어졌어요. 휴대폰으로 계속할게요.")
      }
    }

    _state.value = AssistantState.Listening
    speechOutput.speak("듣고 있어요.")
    val transcript =
        speechRecognizer.listenOnce().getOrElse {
          return finishWithError("듣고 있어요라고 말씀드렸는데 인식하지 못했어요. 다시 말씀해 주세요.")
        }

    _state.value = AssistantState.Transcribing
    _state.value = AssistantState.Understanding
    val parsedIntent = intentParser.parse(transcript)
    lastIntent = parsedIntent
    val message =
        when (parsedIntent) {
          is AssistantIntent.BusArrival -> fetchBusArrivalMessage(parsedIntent)
          is AssistantIntent.SubwayArrival -> fetchSubwayArrivalMessage(parsedIntent)
          is AssistantIntent.SubwayRoute -> fetchSubwayRouteMessage(parsedIntent)
          is AssistantIntent.DestinationRoute -> fetchDestinationRouteMessage(parsedIntent, detailedGuide)
          AssistantIntent.DescribeSurroundings -> fetchSurroundingsDescription()
          is AssistantIntent.NeedsClarification -> parsedIntent.question
          AssistantIntent.Unrecognized -> "무슨 말씀인지 이해하지 못했어요."
        }

    _state.value = AssistantState.Speaking(message)
    speechOutput.speak(message)
    _state.value = AssistantState.Idle
  }

  private suspend fun fetchBusArrivalMessage(intent: AssistantIntent.BusArrival): String {
    val stopName = intent.stopName
    val destination = intent.destination

    _state.value = AssistantState.Fetching
    val result =
        when {
          stopName != null -> busRepository.findArrival(stopName, intent.routeNumber, intent.direction)
          destination != null -> {
            val provider = locationProvider ?: return "위치 정보를 사용할 수 없어요. 정류장 이름으로 다시 물어봐 주세요."
            val location =
                provider.getCurrentLocation().getOrElse {
                  return "위치를 확인하지 못했어요. 정류장 이름으로 다시 물어봐 주세요."
                }
            busRepository.findArrivalByDestination(location, destination)
          }
          else -> return "정류장을 찾지 못했어요."
        }

    return when (result) {
      is BusArrivalResult.Found -> result.spokenMessage
      BusArrivalResult.Failure.StopNotFound -> "정류장을 찾지 못했어요."
      is BusArrivalResult.Failure.AmbiguousStop -> "정류장을 여러 개 찾았어요. 좀 더 자세히 말씀해 주세요."
      BusArrivalResult.Failure.RouteNotServingStop -> "그 노선은 이 정류장을 지나지 않아요."
      BusArrivalResult.Failure.DirectionUnknown -> "방향을 말씀해 주세요."
      BusArrivalResult.Failure.NoArrivalInfo -> "지금은 도착 예정 정보가 없어요."
      BusArrivalResult.Failure.NoNearbyStop -> "근처에서 정류장을 찾지 못했어요."
      BusArrivalResult.Failure.DestinationNotReachable -> "근처에서 그곳으로 가는 버스를 찾지 못했어요."
      is BusArrivalResult.Failure.ApiError -> "버스 정보를 불러오지 못했어요."
    }
  }

  private suspend fun fetchSubwayArrivalMessage(intent: AssistantIntent.SubwayArrival): String {
    val stationName = intent.stationName ?: return "역 이름을 찾지 못했어요."

    _state.value = AssistantState.Fetching
    return when (val result = subwayRepository.findArrival(stationName, intent.direction)) {
      is SubwayArrivalResult.Found -> result.spokenMessage
      SubwayArrivalResult.Failure.StationNotFound -> "역을 찾지 못했어요."
      SubwayArrivalResult.Failure.DirectionNotFound -> "그 방향으로 가는 열차를 찾지 못했어요."
      SubwayArrivalResult.Failure.NoArrivalInfo -> "지금은 도착 예정 정보가 없어요."
      is SubwayArrivalResult.Failure.ApiError -> "지하철 정보를 불러오지 못했어요."
    }
  }

  /**
   * 경로탐색 결과에 더해, 첫 구간을 어차피 우리 실시간 도착정보 API로도 조회할 수 있으니
   * "그 방향 열차가 몇 분 후 온다"까지 이어 붙여서 "지금 바로 오는 열차를 탈 수 있는지" 예측에
   * 가깝게 만든다. 실시간 조회가 실패해도 경로 안내 자체는 실패로 취급하지 않는다(부가 정보이므로).
   */
  private suspend fun fetchSubwayRouteMessage(intent: AssistantIntent.SubwayRoute): String {
    val origin = intent.originStationName ?: return "출발역 이름을 찾지 못했어요."
    val destination = intent.destinationStationName ?: return "도착역 이름을 찾지 못했어요."
    val repository = routeRepository ?: return "경로탐색 기능을 아직 쓸 수 없어요."

    _state.value = AssistantState.Fetching
    val result = repository.findSubwayRoute(origin, destination)
    val routeMessage =
        when (result) {
          is SubwayRouteResult.Found -> result.spokenMessage
          SubwayRouteResult.Failure.OriginNotFound -> "출발역을 찾지 못했어요."
          SubwayRouteResult.Failure.DestinationNotFound -> "도착역을 찾지 못했어요."
          SubwayRouteResult.Failure.NoRouteFound -> "그 경로를 찾지 못했어요."
          is SubwayRouteResult.Failure.ApiError -> "경로 정보를 불러오지 못했어요."
        }
    if (result !is SubwayRouteResult.Found) return routeMessage

    val arrivalPhrase =
        subwayRepository.findArrival(origin, result.firstLegDirection).let { arrival ->
          (arrival as? SubwayArrivalResult.Found)?.let { " 지금 타는 역엔 ${it.etaMinutes}분 후 열차가 와요." } ?: ""
        }
    return routeMessage + arrivalPhrase
  }

  /**
   * GPS 현재 위치 -> 목적지 경로 안내. [detailedGuide]가 true면("초행길" 버튼) 정류장까지
   * T map 상세 도보 안내(거리+방향+도로명)를 앞에 붙인다. false면("익숙한 길" 버튼) 노선/시간만
   * 간단히 말한다. 첫 구간의 실시간 도착정보도 붙이되, 조회 실패해도 경로 안내 자체는 살린다.
   */
  private suspend fun fetchDestinationRouteMessage(intent: AssistantIntent.DestinationRoute, detailedGuide: Boolean): String {
    val destination = intent.destinationName ?: return "목적지를 찾지 못했어요."
    val repository = routeRepository ?: return "경로탐색 기능을 아직 쓸 수 없어요."
    val provider = locationProvider ?: return "위치 정보를 사용할 수 없어요."

    _state.value = AssistantState.Fetching
    val currentLocation = provider.getCurrentLocation().getOrElse { return "현재 위치를 확인하지 못했어요." }

    val result = repository.findRouteFromLocation(currentLocation, destination)
    val routeMessage =
        when (result) {
          is DestinationRouteResult.Found -> result.spokenMessage
          DestinationRouteResult.Failure.CurrentLocationUnavailable -> "현재 위치를 확인하지 못했어요."
          DestinationRouteResult.Failure.DestinationNotFound -> "목적지를 찾지 못했어요."
          DestinationRouteResult.Failure.NoRouteFound -> "그 경로를 찾지 못했어요."
          is DestinationRouteResult.Failure.ApiError -> "경로 정보를 불러오지 못했어요."
        }
    if (result !is DestinationRouteResult.Found) return routeMessage

    val walkingGuidePhrase = fetchWalkingGuidePhrase(detailedGuide, currentLocation, result)
    val arrivalPhrase = fetchArrivalPhrase(result)
    return walkingGuidePhrase + routeMessage + arrivalPhrase
  }

  private suspend fun fetchWalkingGuidePhrase(
      detailedGuide: Boolean,
      currentLocation: GeoPoint,
      result: DestinationRouteResult.Found,
  ): String {
    if (!detailedGuide) return ""
    val guideRepository = walkingGuideRepository ?: return ""
    val stopLocation = result.boardingStopLocation ?: return ""
    val steps =
        runCatching { guideRepository.getWalkingGuideSteps(currentLocation, stopLocation) }.getOrElse { emptyList() }
    if (steps.isEmpty()) return ""
    return steps.joinToString(" ") + " "
  }

  private suspend fun fetchArrivalPhrase(result: DestinationRouteResult.Found): String =
      runCatching {
        when (result.mode) {
          DestinationRouteResult.LegMode.SUBWAY ->
              subwayRepository.findArrival(result.boardingStopName, result.direction).let { arrival ->
                (arrival as? SubwayArrivalResult.Found)?.let { " 지금 ${it.etaMinutes}분 후 열차가 와요." } ?: ""
              }
          DestinationRouteResult.LegMode.BUS ->
              busRepository.findArrival(result.boardingStopName, result.lineOrRouteName.removeSuffix("번"), null)
                  .let { arrival ->
                    (arrival as? BusArrivalResult.Found)?.let { " 지금 ${it.etaMinutes}분 후 버스가 와요." } ?: ""
                  }
        }
      }.getOrElse { "" }

  /**
   * 안경 카메라로 사진 한 장을 찍어 비전 API에 설명을 물어본다. 등록/권한이 아직 없으면(최초
   * 1회는 화면에서 승인해야 함) 안내 문구로 대체 — 화면 밖(웨이크워드)에서도 실패가 조용히
   * 묻히지 않도록 컨트롤러의 실패 메시지를 그대로 사용자에게 들려준다.
   */
  private suspend fun fetchSurroundingsDescription(): String {
    val vision = visionClient ?: return "카메라 기능을 아직 쓸 수 없어요."
    val controller = cameraController ?: return "카메라 기능을 아직 쓸 수 없어요."

    _state.value = AssistantState.Fetching
    val jpegBytes = controller.capturePhoto().getOrElse { return it.message ?: "사진을 찍지 못했어요." }
    return vision.describeImage(jpegBytes, SURROUNDINGS_PROMPT).getOrElse { "설명을 가져오지 못했어요." }
  }

  private suspend fun finishWithError(message: String): Unit {
    _state.value = AssistantState.Error(message)
    speechOutput.speak(message)
    _state.value = AssistantState.Idle
  }

  private companion object {
    const val SURROUNDINGS_PROMPT =
        "당신은 시각장애인을 위한 보행 안내 보조원입니다. 이 사진은 사용자의 안경에 달린 카메라로 " +
            "방금 찍은 것입니다. 사진에 보이는 주요 사물, 간판, 건물, 방향 단서를 한국어로 2~3문장 " +
            "이내로 간결하게 설명하세요. 실제 거리(미터)는 사진만으로 알 수 없으니 추측한 숫자를 " +
            "말하지 말고, 대신 '오른쪽에', '바로 앞에' 같은 상대적 위치로 안내하세요."
  }
}
