package com.barota.app.feature.assistant

import com.barota.app.core.model.AssistantIntent

/**
 * DEVELOPMENT_PLAN.md 5단계의 1차 지원 문장들을 정규식으로 처리하는 규칙 기반 파서.
 * LLM 없이도(장애 시 폴백으로도) 동작해야 한다는 원칙에 따라 이 구현이 기본값이다.
 *
 * 지원 예시 (버스):
 * - "성북구청 정류장 142번 언제 와?"          -> stopName=성북구청, routeNumber=142
 * - "성북구청에서 강남 방향 버스 찾아줘."       -> stopName=성북구청, direction=강남
 * - "강남역 가는 버스 언제 와?"               -> destination=강남역
 *
 * 지원 예시 (지하철, "열차"/"지하철" 키워드로 버스와 구분):
 * - "보문역 창신 방향으로 가는 열차 언제 와?"  -> stationName=보문, direction=창신
 * - "보문역에서 신림역 갈거야"                -> originStationName=보문, destinationStationName=신림 (경로탐색)
 *   ("OO역" 언급이 2개 이상이면 정확한 조사/어미와 무관하게 경로탐색으로 본다 — 실제 발화는
 *   "~에서 ~갈거야/가는 길/까지/어떻게 가" 등으로 표현이 다양해서, 특정 어미 문구로 고정해 매칭하면
 *   조금만 다르게 말해도 못 잡아서 매번 "방향을 말해달라"고 잘못 되묻는 문제가 있었다.)
 * - "청량리역 가고싶어" / "청량리 갈거야"  -> destinationName=청량리역 (GPS 현재위치 -> 목적지 경로탐색)
 *   (역이 하나만 언급되고 이동 의도 표현이 있으면, 출발지를 되묻지 않고 GPS로 대신한다.)
 */
class RuleBasedIntentParser : IntentParser {

  override suspend fun parse(utterance: String): AssistantIntent {
    // "카메라로 지금 보이는 거 설명해줘"류는 정류장/역 이름과 겹칠 일이 없어 가장 먼저 검사한다.
    if (describeSurroundingsRegex.containsMatchIn(utterance)) {
      return AssistantIntent.DescribeSurroundings
    }
    // 역명("OO역")이 서로 다르게 2개 이상 언급되면, 정확한 연결어("갈거야"/"까지" 등)와 무관하게
    // 출발역->도착역 경로탐색 의도로 본다. 첫 번째 언급=출발역, 마지막 언급=도착역.
    val stationMentions = subwayStationRegex.findAll(utterance).map { it.groupValues[1] }.distinct().toList()
    if (stationMentions.size >= 2) {
      return AssistantIntent.SubwayRoute(
          originStationName = stationMentions.first(),
          destinationStationName = stationMentions.last(),
      )
    }
    // "청량리 가고싶어"처럼 목적지 하나 + 이동 의도 표현이면 출발지는 GPS로 대신한다.
    destinationMovementRegex.find(utterance)?.let { match ->
      return AssistantIntent.DestinationRoute(destinationName = match.groupValues[1])
    }
    if (subwayKeywordRegex.containsMatchIn(utterance)) {
      return parseSubway(utterance)
    }
    return parseBus(utterance)
  }

  private fun parseSubway(utterance: String): AssistantIntent {
    val stationName = subwayStationRegex.find(utterance)?.groupValues?.get(1)
    val direction = directionRegex.find(utterance)?.groupValues?.get(1)

    return when {
      stationName != null && direction != null ->
          AssistantIntent.SubwayArrival(stationName = stationName, direction = direction)
      stationName != null -> AssistantIntent.NeedsClarification("어느 방향으로 가는 열차인지 말씀해 주세요.")
      else -> AssistantIntent.Unrecognized
    }
  }

  private fun parseBus(utterance: String): AssistantIntent {
    val destination = destinationRegex.find(utterance)?.groupValues?.get(1)
    if (destination != null) {
      return AssistantIntent.BusArrival(destination = destination)
    }

    val stopName = stopNameRegex.find(utterance)?.groupValues?.get(1)
    val routeNumber = routeNumberRegex.find(utterance)?.groupValues?.get(1)
    val direction = directionRegex.find(utterance)?.groupValues?.get(1)

    return when {
      stopName != null && (routeNumber != null || direction != null) ->
          AssistantIntent.BusArrival(stopName = stopName, routeNumber = routeNumber, direction = direction)
      stopName != null ->
          AssistantIntent.NeedsClarification("몇 번 버스인지, 어느 방향인지 말씀해 주세요.")
      else -> AssistantIntent.Unrecognized
    }
  }

  private companion object {
    val routeNumberRegex = Regex("""(\d+)번""")
    val directionRegex = Regex("""(\S+?)\s*방향""")
    val destinationRegex = Regex("""(\S+?)\s*가는\s*버스""")
    val stopNameRegex = Regex("""(\S+?)(?:역)?\s*(?:정류장|정류소|에서)""")
    val subwayKeywordRegex = Regex("""열차|지하철""")
    val describeSurroundingsRegex =
        Regex("""(카메라|보이는\s*거|보이는|주변|앞에)[^,.!?]{0,10}(설명해|뭐야|뭐가\s*있|알려줘|찍어)""")
    val subwayStationRegex = Regex("""(\S+?)역""")
    // "가는 중"은 뺐다 — "OO번출구로 가는 중인데 OO 방향 열차 언제 와" 처럼 부가 설명으로도 흔히
    // 쓰여서, 실제 목적지 의도가 아닌 곳에서도 오탐하는 경우가 있었다(RuleBasedIntentParserTest 참고).
    val destinationMovementRegex =
        Regex("""(\S+?)(?:으로|로)?\s*(?:가고\s*싶|갈래|갈거야|가야\s*돼|가야돼|가려고)""")
  }
}
