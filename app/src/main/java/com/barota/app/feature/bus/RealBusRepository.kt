package com.barota.app.feature.bus

import com.barota.app.core.model.BusArrivalResult
import com.barota.app.core.model.GeoPoint
import com.barota.app.network.BusRoute
import com.barota.app.network.SeoulBusApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 서울 버스 Open API(TOPIS)를 감싸는 실제 구현.
 *
 * 처리 순서 (DEVELOPMENT_PLAN.md 4단계):
 * 1. 정류소명 검색 -> 후보 정류소들
 * 2. 노선번호 검색 -> 후보 노선(busRouteId)들
 * 3. 각 후보 정류소가 실제로 그 노선을 경유하는지 교차검증 -> (정류소, 노선) 후보 쌍
 * 4. 후보가 여러 개면 방향 힌트(기점/종점명)로 좁힘
 * 5. 하나로 좁혀지면 해당 노선의 전체 도착정보에서 그 정류소(arsId) 항목을 찾아 응답 생성
 *
 * 네트워크 호출은 blocking(OkHttp synchronous)이라 Dispatchers.IO로 옮겨서 실행한다.
 */
class RealBusRepository(private val api: SeoulBusApi) : BusRepository {

  override suspend fun findArrival(
      stopName: String,
      routeNumber: String?,
      direction: String?,
  ): BusArrivalResult =
      withContext(Dispatchers.IO) {
        runCatching { findArrivalBlocking(stopName, routeNumber, direction) }
            .getOrElse { e -> BusArrivalResult.Failure.ApiError(e.message ?: "알 수 없는 오류") }
      }

  private fun findArrivalBlocking(
      stopName: String,
      routeNumber: String?,
      direction: String?,
  ): BusArrivalResult {
    val stations = api.searchStations(stopName)
    if (stations.isEmpty()) return BusArrivalResult.Failure.StopNotFound

    if (routeNumber == null) {
      // 노선 없이 정류소만으로는 도착정보를 특정할 수 없음 (지원 문장은 항상 노선 또는 목적지를 포함).
      return BusArrivalResult.Failure.DirectionUnknown
    }

    val routeCandidates = api.searchRoutes(routeNumber).filter { it.routeNumber == routeNumber }
    if (routeCandidates.isEmpty()) return BusArrivalResult.Failure.RouteNotServingStop

    // (정류소, 노선) 중 실제로 그 정류소를 경유하는 조합만 남긴다.
    data class Candidate(val arsId: String, val route: BusRoute)
    val candidates =
        stations.mapNotNull { it.arsId }.distinct().flatMap { arsId ->
          val servedRouteIds = api.getRoutesForStation(arsId).mapNotNull { it.busRouteId }.toSet()
          routeCandidates
              .filter { it.busRouteId in servedRouteIds }
              .map { route -> Candidate(arsId, route) }
        }

    if (candidates.isEmpty()) return BusArrivalResult.Failure.RouteNotServingStop

    val narrowed =
        if (candidates.size > 1 && direction != null) {
          candidates.filter { it.route.endStationName?.contains(direction) == true }
        } else {
          candidates
        }

    val chosen =
        when {
          narrowed.size == 1 -> narrowed.first()
          narrowed.isEmpty() -> return BusArrivalResult.Failure.DirectionUnknown
          else -> return BusArrivalResult.Failure.DirectionUnknown // 여전히 여러 개면 재질문
        }

    val busRouteId = chosen.route.busRouteId ?: return BusArrivalResult.Failure.ApiError("busRouteId 없음")
    val arrivals = api.getArrivalInfoForRoute(busRouteId)
    val arrival = arrivals.firstOrNull { it.arsId == chosen.arsId } ?: return BusArrivalResult.Failure.NoArrivalInfo

    val etaSeconds = arrival.etaSeconds1 ?: return BusArrivalResult.Failure.NoArrivalInfo
    val etaMinutes = (etaSeconds / 60).coerceAtLeast(0)
    val displayName = arrival.routeName ?: routeNumber
    val congestionSuffix = arrival.congestionDescription()?.let { " 지금 $it." } ?: ""

    return BusArrivalResult.Found(
        routeName = displayName,
        etaMinutes = etaMinutes,
        spokenMessage = "${displayName}번 버스가 약 ${etaMinutes}분 후 도착합니다.$congestionSuffix",
    )
  }

  override suspend fun findArrivalByDestination(
      currentLocation: GeoPoint,
      destination: String,
  ): BusArrivalResult =
      withContext(Dispatchers.IO) {
        runCatching { findArrivalByDestinationBlocking(currentLocation, destination) }
            .getOrElse { e -> BusArrivalResult.Failure.ApiError(e.message ?: "알 수 없는 오류") }
      }

  /**
   * 현재 위치 근처 정류장들을 순서대로(가까운 순으로 가정 — NOTES.md 참고) 훑으면서,
   * 그 정류장을 지나는 노선 중 종점 또는 기점명에 목적지 키워드가 포함된 첫 번째 매치를 채택한다.
   * 실제 목적지 매칭 알고리즘이라기보다는 "정류장 이름 자체가 목적지인 경우"(예: "강남역")를
   * 우선 커버하는 1차 구현이다.
   */
  private fun findArrivalByDestinationBlocking(
      currentLocation: GeoPoint,
      destination: String,
  ): BusArrivalResult {
    val nearbyStops = api.searchStationsNearby(currentLocation.latitude, currentLocation.longitude)
    if (nearbyStops.isEmpty()) return BusArrivalResult.Failure.NoNearbyStop

    for (stop in nearbyStops) {
      val arsId = stop.arsId ?: continue
      val routesAtStop = api.getRoutesForStation(arsId)
      for (routeAtStop in routesAtStop) {
        val busRouteId = routeAtStop.busRouteId ?: continue
        val routeInfo = api.getRouteInfo(busRouteId) ?: continue
        val matchesDestination =
            routeInfo.endStationName?.contains(destination) == true ||
                routeInfo.startStationName?.contains(destination) == true
        if (!matchesDestination) continue

        val arrivals = api.getArrivalInfoForRoute(busRouteId)
        val arrival = arrivals.firstOrNull { it.arsId == arsId } ?: continue
        val etaSeconds = arrival.etaSeconds1 ?: continue
        val etaMinutes = (etaSeconds / 60).coerceAtLeast(0)
        val displayName = arrival.routeName ?: routeInfo.routeNumber ?: "?"
        val congestionSuffix = arrival.congestionDescription()?.let { " 지금 $it." } ?: ""
        return BusArrivalResult.Found(
            routeName = displayName,
            etaMinutes = etaMinutes,
            spokenMessage =
                "${stop.stationName ?: "근처 정류장"}에서 ${displayName}번 버스가 약 ${etaMinutes}분 후 도착합니다.$congestionSuffix",
        )
      }
    }
    return BusArrivalResult.Failure.DestinationNotReachable
  }
}
