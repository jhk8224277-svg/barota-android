package com.barota.app.core.model

/** 출발역 -> 도착역 지하철 경로 탐색 결과. */
sealed interface SubwayRouteResult {

  /**
   * @param firstLegLine 첫 구간에서 타야 할 노선명(예: "수도권 2호선").
   * @param firstLegDirection 첫 구간의 진행 방향(행선지 방면 이름) — 실시간 도착정보 조회 시
   *   [com.barota.app.feature.subway.SubwayRepository.findArrival]의 direction 인자로 그대로 재사용한다.
   */
  data class Found(
      val firstLegLine: String,
      val firstLegDirection: String,
      val transferCount: Int,
      val totalMinutes: Int?,
      /** "8-4번 칸"처럼, 첫 구간에서 환승이 가장 빠른 칸을 알려주는 문구. 정보가 없으면 null. */
      val firstLegBoardingCarHint: String?,
      val spokenMessage: String,
  ) : SubwayRouteResult

  sealed interface Failure : SubwayRouteResult {
    data object OriginNotFound : Failure
    data object DestinationNotFound : Failure
    data object NoRouteFound : Failure
    data class ApiError(val message: String) : Failure
  }
}
