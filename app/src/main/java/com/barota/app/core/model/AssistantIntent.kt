package com.barota.app.core.model

/** [com.barota.app.feature.assistant.IntentParser]가 발화 텍스트를 변환한 결과. */
sealed interface AssistantIntent {

  /** 정류소/노선/방향/목적지 슬롯이 파싱된 버스 도착 조회 의도. */
  data class BusArrival(
      val stopName: String? = null,
      val routeNumber: String? = null,
      val direction: String? = null,
      val destination: String? = null,
  ) : AssistantIntent

  /** 역명/방향 슬롯이 파싱된 지하철 도착 조회 의도. */
  data class SubwayArrival(
      val stationName: String? = null,
      val direction: String? = null,
  ) : AssistantIntent

  /**
   * 출발역 -> 도착역 지하철 경로 탐색 의도. 방향을 몰라도(명시적으로 말 안 해도) 되는 게 핵심 —
   * 방향은 경로 탐색 결과에서 자동으로 구해온다. "역A에서 역B 갈거야" 같은 발화가 여기 해당.
   */
  data class SubwayRoute(
      val originStationName: String? = null,
      val destinationStationName: String? = null,
  ) : AssistantIntent

  /**
   * 현재 GPS 위치 -> 목적지(역/장소명 하나)로 가는 대중교통(버스 또는 지하철) 경로 안내 의도.
   * 출발지를 말하지 않고 "OO 가고싶어/갈거야/가야돼"처럼 목적지 하나만 말하는 경우가 해당—
   * 출발지는 GPS로 대신한다. 역이 두 개 언급되면 [SubwayRoute]로 우선 분류된다.
   */
  data class DestinationRoute(val destinationName: String? = null) : AssistantIntent

  /**
   * 안경 카메라로 지금 보이는 걸 찍어서 설명해달라는 의도. "카메라 켜줘"처럼 별도 슬롯이 없는
   * 명령형이라 파싱할 필드가 없다 — 존재 자체가 신호다.
   */
  data object DescribeSurroundings : AssistantIntent

  /** 필수 슬롯이 비어 사용자에게 되물어야 하는 상태. */
  data class NeedsClarification(val question: String) : AssistantIntent

  /** 지원 문장 패턴에 매칭되지 않음. */
  data object Unrecognized : AssistantIntent
}
