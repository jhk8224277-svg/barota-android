package com.barota.app.feature.route

import com.barota.app.core.model.DestinationRouteResult
import com.barota.app.core.model.GeoPoint
import com.barota.app.core.model.SubwayRouteResult

/** 데모/개발용 고정 응답. "보문" -> "신림", "청량리" 조합에는 항상 성공 응답을 준다. */
class FakeRouteRepository(
    private val failureToReturn: SubwayRouteResult.Failure? = null,
    private val destinationFailureToReturn: DestinationRouteResult.Failure? = null,
) : RouteRepository {

  override suspend fun findSubwayRoute(originStationName: String, destinationStationName: String): SubwayRouteResult {
    failureToReturn?.let { return it }

    if (originStationName.contains("보문") && destinationStationName.contains("신림")) {
      return SubwayRouteResult.Found(
          firstLegLine = "수도권 6호선",
          firstLegDirection = "약수",
          transferCount = 2,
          totalMinutes = 47,
          firstLegBoardingCarHint = "8-4번 칸",
          spokenMessage = "약수 방향 수도권 6호선을 타세요. 약 47분 걸려요. 환승하려면 8-4번 칸에서 타세요. 환승은 2번 하시면 돼요.",
      )
    }
    return SubwayRouteResult.Failure.NoRouteFound
  }

  override suspend fun findRouteFromLocation(origin: GeoPoint, destinationName: String): DestinationRouteResult {
    destinationFailureToReturn?.let { return it }

    if (destinationName.contains("청량리")) {
      return DestinationRouteResult.Found(
          mode = DestinationRouteResult.LegMode.BUS,
          lineOrRouteName = "272번",
          direction = null,
          boardingStopName = "보문역2번출구",
          boardingStopLocation = GeoPoint(latitude = 37.585883, longitude = 127.018925),
          walkDistanceMeters = 98,
          totalMinutes = 17,
          transferCount = 0,
          spokenMessage = "보문역2번출구 정류장(98m)에서 272번 버스를 타세요. 약 17분 걸려요.",
      )
    }
    return DestinationRouteResult.Failure.NoRouteFound
  }
}
