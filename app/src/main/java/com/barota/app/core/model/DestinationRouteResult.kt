package com.barota.app.core.model

/** 현재 GPS 위치 -> 목적지(역/장소명)로 가는 대중교통(버스 또는 지하철) 경로 탐색 결과. */
sealed interface DestinationRouteResult {

  enum class LegMode { BUS, SUBWAY }

  /**
   * @param lineOrRouteName 버스면 "272번", 지하철이면 "수도권 2호선".
   * @param direction 진행 방향(행선지). 지하철만 값이 있고 버스는 null.
   * @param boardingStopName 타야 하는 정류장/역 이름 — SubwayRepository/BusRepository 실시간
   *   조회에 그대로 재사용한다.
   * @param boardingStopLocation 그 정류장 좌표 — "초행길" 모드에서 현재 위치부터 이 좌표까지의
   *   T map 상세 도보 안내를 조회할 때 목적지로 쓴다. 좌표를 못 구하면 null(상세 안내 생략).
   * @param walkDistanceMeters 현재 위치에서 그 정류장까지 걸어야 하는 거리(m).
   * @param walkingGuideSteps "초행길" 모드에서만 채워지는 T map 기반 상세 도보 안내 문장들.
   *   "익숙한 길" 모드거나 T map 호출이 실패하면 빈 리스트 — [AssistantOrchestrator]가 채운다.
   */
  data class Found(
      val mode: LegMode,
      val lineOrRouteName: String,
      val direction: String?,
      val boardingStopName: String,
      val boardingStopLocation: GeoPoint?,
      val walkDistanceMeters: Int?,
      val totalMinutes: Int?,
      val transferCount: Int,
      val walkingGuideSteps: List<String> = emptyList(),
      val spokenMessage: String,
  ) : DestinationRouteResult

  sealed interface Failure : DestinationRouteResult {
    data object CurrentLocationUnavailable : Failure
    data object DestinationNotFound : Failure
    data object NoRouteFound : Failure
    data class ApiError(val message: String) : Failure
  }
}
