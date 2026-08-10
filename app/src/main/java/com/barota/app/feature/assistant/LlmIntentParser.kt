package com.barota.app.feature.assistant

import com.barota.app.core.model.AssistantIntent
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * LLM(Claude)로 자유발화를 파싱한다. DEVELOPMENT_PLAN.md 5단계 원칙("LLM 출력은 JSON Schema로
 * 제한", "LLM 장애 시 기본 정류소·노선 검색은 유지")에 따라, 네트워크 오류나 형식이 깨진 응답은
 * 전부 [fallback]([RuleBasedIntentParser] 등)으로 넘긴다 — 이 클래스가 예외를 던지는 일은 없다.
 */
class LlmIntentParser(
    private val llmClient: LlmClient,
    private val fallback: IntentParser,
) : IntentParser {

  override suspend fun parse(utterance: String): AssistantIntent {
    val raw = llmClient.complete(SYSTEM_PROMPT, utterance).getOrNull() ?: return fallback.parse(utterance)
    val parsed = runCatching { json.decodeFromString(LlmIntentResponse.serializer(), sanitize(raw)) }.getOrNull()
        ?: return fallback.parse(utterance)

    return when (parsed.intent) {
      "BUS_ARRIVAL" ->
          AssistantIntent.BusArrival(
              stopName = parsed.stopName,
              routeNumber = parsed.routeNumber,
              direction = parsed.direction,
              destination = parsed.destination,
          )
      "SUBWAY_ARRIVAL" ->
          AssistantIntent.SubwayArrival(stationName = parsed.stationName, direction = parsed.direction)
      "SUBWAY_ROUTE" ->
          AssistantIntent.SubwayRoute(
              originStationName = parsed.originStationName,
              destinationStationName = parsed.destinationStationName,
          )
      "DESTINATION_ROUTE" -> AssistantIntent.DestinationRoute(destinationName = parsed.destinationName)
      "DESCRIBE_SURROUNDINGS" -> AssistantIntent.DescribeSurroundings
      "NEEDS_CLARIFICATION" -> AssistantIntent.NeedsClarification(parsed.question ?: "다시 말씀해 주세요.")
      "UNRECOGNIZED" -> AssistantIntent.Unrecognized
      else -> fallback.parse(utterance)
    }
  }

  /** 모델이 마크다운 코드펜스로 감싸서 응답하는 경우를 대비한 최소한의 정리. */
  private fun sanitize(text: String): String =
      text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()

  @Serializable
  private data class LlmIntentResponse(
      val intent: String? = null,
      val stopName: String? = null,
      val routeNumber: String? = null,
      val direction: String? = null,
      val destination: String? = null,
      val stationName: String? = null,
      val originStationName: String? = null,
      val destinationStationName: String? = null,
      val destinationName: String? = null,
      val question: String? = null,
  )

  private companion object {
    val json = Json { ignoreUnknownKeys = true }

    val SYSTEM_PROMPT =
        """
        너는 버스·지하철 도착 정보 음성 비서의 발화 분석기다. 사용자의 한국어 발화를 분석해서 아래 JSON 스키마로만 응답하라.
        설명, 인사말, 마크다운 등 JSON 이외의 텍스트는 절대 포함하지 마라.

        스키마 (일곱 중 하나):
        {"intent": "BUS_ARRIVAL", "stopName": string|null, "routeNumber": string|null, "direction": string|null, "destination": string|null}
        {"intent": "SUBWAY_ARRIVAL", "stationName": string|null, "direction": string|null}
        {"intent": "SUBWAY_ROUTE", "originStationName": string|null, "destinationStationName": string|null}
        {"intent": "DESTINATION_ROUTE", "destinationName": string|null}
        {"intent": "DESCRIBE_SURROUNDINGS"}
        {"intent": "NEEDS_CLARIFICATION", "question": string}
        {"intent": "UNRECOGNIZED"}

        규칙:
        - 역 이름 두 개(출발역+도착역)를 말하면서 "가는 길", "갈거야", "갈래", "가려면"처럼 이동 의도를
          말하고 방향은 안 말했다면 SUBWAY_ROUTE로 분류한다 (예: "보문역에서 신림역 갈거야"
          -> originStationName=보문, destinationStationName=신림). 역 이름은 "역" 접미사를 뺀 순수 이름으로 넣는다.
          이 경우는 방향을 되묻지 않는다 — 경로탐색이 알아서 방향을 찾아준다.
        - 목적지(역이든 장소든) 하나만 말하면서 "가고싶어", "갈거야", "가야돼", "가려고" 등 이동 의도를
          말하고 출발지는 말하지 않았다면 DESTINATION_ROUTE로 분류한다 (예: "집에서 나왔어 청량리역으로
          가고 싶어" -> destinationName=청량리역). 출발지는 GPS 현재 위치로 대신하므로 절대 되묻지 않는다.
          "언제 와"처럼 도착 시간을 묻는 게 아니라 "거기로 가고 싶다/가야 한다"는 이동 의도일 때만 이걸로 분류한다.
        - "열차", "지하철", "호선" 같은 단어가 있거나 "OO역"처럼 역 이름이 명확한데, 그 역에 오는 열차
          "언제 오는지" 도착시간을 묻는 거라면(이동 의도가 아니라면) SUBWAY_ARRIVAL로 분류한다.
          역 이름은 "역" 접미사를 뺀 순수 이름으로 stationName에 넣는다 (예: "보문역" -> "보문").
          방향(행선지 방면)이 있으면 direction에 넣는다 (예: "창신 방향" -> "창신"). 출구 번호 등은 무시한다.
        - "카메라로 지금 보이는 거 설명해줘", "이거 뭐야", "주변에 뭐 있어", "앞에 뭐 있어"처럼 안경
          카메라로 눈앞의 장면을 찍어서 설명해달라는 요청이면 DESCRIBE_SURROUNDINGS로 분류한다.
          도착시간이나 경로를 묻는 게 아니라 "지금 보이는 것"을 물을 때만 해당한다.
        - 그 외 버스 관련 발화는 BUS_ARRIVAL로 분류한다.
          정류장 이름이 있으면 stopName에 넣는다 (예: "성북구청").
          버스 번호가 있으면 routeNumber에 숫자만 넣는다 (예: "142").
          방향이 있으면 direction에 넣는다 (예: "강남").
          "OO 가는 버스"처럼 목적지만 말하고 정류장을 말하지 않으면 destination에 넣고 stopName은 null로 둔다.
        - 정류장/역/목적지가 전혀 없으면 UNRECOGNIZED.
        - 정류장 또는 역은 있는데 그 외 방향 등 구분 정보가 전혀 없으면 NEEDS_CLARIFICATION과 함께 자연스러운 한국어로 재질문 문장을 question에 써라.
        """
            .trimIndent()
  }
}
