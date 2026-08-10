package com.barota.app.feature.route

import com.barota.app.core.model.BusArrivalResult
import com.barota.app.core.model.DestinationRouteResult
import com.barota.app.core.model.GeoPoint
import com.barota.app.core.model.SubwayArrivalResult
import com.barota.app.core.model.SubwayRouteResult
import com.barota.app.feature.bus.BusRepository
import com.barota.app.feature.place.PlaceSearchRepository
import com.barota.app.feature.subway.SubwayRepository
import com.barota.app.network.OdsayPath
import com.barota.app.network.OdsayRouteApi
import com.barota.app.network.OdsaySubPath
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * ODsay Lab 대중교통 길찾기 API를 감싸는 실제 구현.
 * 역명 -> 좌표 변환(searchStation) 후 좌표 기반 경로탐색(searchPubTransPathT)을 호출한다.
 * 지하철만 우선 탐색하도록 SearchPathType=1로 요청하지만, 응답에 도보 구간(trafficType=3)이
 * 섞여 있을 수 있어 지하철 구간(trafficType=1)만 걸러서 첫 구간의 노선/방향을 뽑는다.
 *
 * [placeSearchRepository]는 GPS 목적지 안내(findRouteFromLocation)에서만 쓰는 선택 의존성이다.
 * ODsay의 searchStation은 지하철/버스역 이름만 찾을 수 있어서, 그걸로 못 찾은 목적지(카페 등
 * 일반 장소명)는 이걸로 한 번 더 시도한다. null이면 역/정류장 이름만 인식한다.
 *
 * [busRepository]/[subwayRepository]도 GPS 목적지 안내에서만 쓰는 선택 의존성이다. ODsay의
 * `info.totalTime`은 자체 추정한 평균 배차 대기시간을 이미 포함한 값이라, "실제로 지금 이
 * 정류장에 버스가 언제 오는지"는 반영하지 못한다("지하철이 이동은 5분 빠른데 10분 뒤에 와서,
 * 2분 뒤 오는 버스가 실제로 더 빠르다" 같은 판단을 못 함) — 버스/지하철 각각 최선 후보를 뽑은
 * 뒤 실시간 도착정보로 대기시간을 다시 계산해서 비교한다. 둘 중 하나라도 없으면(선택 의존성
 * 미주입, 실시간 조회 실패 등) ODsay의 추정 totalTime으로 조용히 폴백한다.
 */
class OdsayRouteRepository(
    private val api: OdsayRouteApi,
    private val placeSearchRepository: PlaceSearchRepository? = null,
    private val busRepository: BusRepository? = null,
    private val subwayRepository: SubwayRepository? = null,
) : RouteRepository {

  override suspend fun findSubwayRoute(originStationName: String, destinationStationName: String): SubwayRouteResult =
      withContext(Dispatchers.IO) {
        runCatching { findRouteBlocking(originStationName, destinationStationName) }
            .getOrElse { e -> SubwayRouteResult.Failure.ApiError(e.message ?: "알 수 없는 오류") }
      }

  private fun findRouteBlocking(originStationName: String, destinationStationName: String): SubwayRouteResult {
    val origin = api.searchStation(originStationName).firstOrNull()
        ?: return SubwayRouteResult.Failure.OriginNotFound
    val destination = api.searchStation(destinationStationName).firstOrNull()
        ?: return SubwayRouteResult.Failure.DestinationNotFound

    val originX = origin.x ?: return SubwayRouteResult.Failure.OriginNotFound
    val originY = origin.y ?: return SubwayRouteResult.Failure.OriginNotFound
    val destinationX = destination.x ?: return SubwayRouteResult.Failure.DestinationNotFound
    val destinationY = destination.y ?: return SubwayRouteResult.Failure.DestinationNotFound

    val paths = api.searchPath(originX, originY, destinationX, destinationY)?.path.orEmpty()
    val bestPath = paths.minByOrNull { it.info?.totalTime ?: Int.MAX_VALUE }
        ?: return SubwayRouteResult.Failure.NoRouteFound

    return toRouteResult(bestPath)
  }

  private fun toRouteResult(path: OdsayPath): SubwayRouteResult {
    val subwayLegs = path.subPath.orEmpty().filter { it.trafficType == 1 }
    val firstLeg = subwayLegs.firstOrNull() ?: return SubwayRouteResult.Failure.NoRouteFound
    val direction = firstLeg.way ?: return SubwayRouteResult.Failure.NoRouteFound
    val lineName = firstLeg.laneName() ?: "지하철"
    val transferCount = (subwayLegs.size - 1).coerceAtLeast(0)
    val totalMinutes = path.info?.totalTime
    val carHint = firstLeg.doorLabel()

    val transferPhrase = if (transferCount == 0) "환승 없이 한 번에 가요." else "환승은 ${transferCount}번 하시면 돼요."
    val timePhrase = totalMinutes?.let { "약 ${it}분 걸려요. " } ?: ""
    val carHintPhrase = carHint?.let { "환승하려면 ${it}에서 타세요. " } ?: ""

    return SubwayRouteResult.Found(
        firstLegLine = lineName,
        firstLegDirection = direction,
        transferCount = transferCount,
        totalMinutes = totalMinutes,
        firstLegBoardingCarHint = carHint,
        spokenMessage = "${direction} 방향 ${lineName}을 타세요. ${timePhrase}${carHintPhrase}${transferPhrase}",
    )
  }

  override suspend fun findRouteFromLocation(origin: GeoPoint, destinationName: String): DestinationRouteResult =
      withContext(Dispatchers.IO) {
        runCatching { findRouteFromLocationBlocking(origin, destinationName) }
            .getOrElse { e -> DestinationRouteResult.Failure.ApiError(e.message ?: "알 수 없는 오류") }
      }

  /**
   * 역명 검색(searchStation)으로 먼저 목적지 좌표를 찾고, 못 찾으면(지하철/버스역이 아닌
   * "메가커피" 같은 일반 장소명) [placeSearchRepository](카카오 로컬 검색)로 한 번 더 찾는다.
   * SearchPathType=0(전체)으로 검색해서 버스 시작/지하철 시작 후보를 각각 뽑고, 실시간
   * 대기시간까지 반영해 진짜 더 빠른 쪽을 고른다(클래스 주석 참고).
   */
  private suspend fun findRouteFromLocationBlocking(origin: GeoPoint, destinationName: String): DestinationRouteResult {
    val station = api.searchStation(destinationName).firstOrNull()
    val destinationPoint =
        if (station?.x != null && station.y != null) {
          GeoPoint(latitude = station.y, longitude = station.x)
        } else {
          placeSearchRepository?.findPlace(destinationName)
        } ?: return DestinationRouteResult.Failure.DestinationNotFound
    val destinationX = destinationPoint.longitude
    val destinationY = destinationPoint.latitude

    val paths =
        api.searchPath(origin.longitude, origin.latitude, destinationX, destinationY, searchPathType = 0)
            ?.path
            .orEmpty()
    if (paths.isEmpty()) return DestinationRouteResult.Failure.NoRouteFound

    val bestSubway = paths.filter { it.firstTransitLeg()?.trafficType == 1 }.minByOrNull { it.estimatedMinutes() }
    val bestBus = paths.filter { it.firstTransitLeg()?.trafficType == 2 }.minByOrNull { it.estimatedMinutes() }

    val subwayRealMinutes = bestSubway?.let { realAdjustedMinutes(it) }
    val busRealMinutes = bestBus?.let { realAdjustedMinutes(it) }

    // 실시간 대기시간을 못 구했으면(선택 의존성 없음, API 실패 등) ODsay 자체 추정치로 폴백.
    val subwayScore = subwayRealMinutes ?: bestSubway?.estimatedMinutes()
    val busScore = busRealMinutes ?: bestBus?.estimatedMinutes()

    val chosen =
        when {
          bestSubway != null && bestBus != null ->
              if ((subwayScore ?: Int.MAX_VALUE) <= (busScore ?: Int.MAX_VALUE)) bestSubway else bestBus
          bestSubway != null -> bestSubway
          bestBus != null -> bestBus
          else -> null
        } ?: return DestinationRouteResult.Failure.NoRouteFound

    return toDestinationResult(chosen)
  }

  /** trafficType 1(지하철)/2(버스) 첫 구간 — 앞에 도보 구간이 섞여 있어도 걸러서 찾는다. */
  private fun OdsayPath.firstTransitLeg(): OdsaySubPath? =
      subPath.orEmpty().firstOrNull { it.trafficType == 1 || it.trafficType == 2 }

  private fun OdsayPath.estimatedMinutes(): Int = info?.totalTime ?: Int.MAX_VALUE

  /**
   * ODsay의 totalTime 대신, 첫 승차 구간까지는 실시간 도착정보로 다시 계산한 값을 쓴다:
   * (정류장까지 도보 시간) + (실시간 대기시간) + (첫 구간부터 끝까지 각 구간의 순수 이동시간 합).
   * 이후 환승 구간의 대기시간은 여전히 ODsay 추정치를 쓴다(추가 실시간 조회 없이 첫 구간만
   * 보정) — 실시간 조회가 실패하면 null을 반환해 호출부가 ODsay 추정치로 폴백하게 한다.
   */
  private suspend fun realAdjustedMinutes(path: OdsayPath): Int? {
    val subPaths = path.subPath.orEmpty()
    val firstLegIndex = subPaths.indexOfFirst { it.trafficType == 1 || it.trafficType == 2 }
    if (firstLegIndex < 0) return null
    val firstLeg = subPaths[firstLegIndex]
    val stopName = firstLeg.startName ?: return null

    val waitMinutes =
        when (firstLeg.trafficType) {
          1 -> {
            val subway = subwayRepository ?: return null
            val direction = firstLeg.way ?: return null
            (subway.findArrival(stopName, direction) as? SubwayArrivalResult.Found)?.etaMinutes ?: return null
          }
          2 -> {
            val bus = busRepository ?: return null
            val routeNumber = firstLeg.busNo() ?: return null
            (bus.findArrival(stopName, routeNumber, null) as? BusArrivalResult.Found)?.etaMinutes ?: return null
          }
          else -> return null
        }

    val walkToStopMinutes = subPaths.getOrNull(firstLegIndex - 1)?.takeIf { it.trafficType == 3 }?.sectionTime ?: 0
    val rideMinutes = subPaths.drop(firstLegIndex).sumOf { it.sectionTime ?: 0 }
    return walkToStopMinutes + waitMinutes + rideMinutes
  }

  private fun toDestinationResult(path: OdsayPath): DestinationRouteResult {
    val subPaths = path.subPath.orEmpty()
    val firstLegIndex = subPaths.indexOfFirst { it.trafficType == 1 || it.trafficType == 2 }
    if (firstLegIndex < 0) return DestinationRouteResult.Failure.NoRouteFound
    val firstLeg = subPaths[firstLegIndex]

    val mode = if (firstLeg.trafficType == 1) DestinationRouteResult.LegMode.SUBWAY else DestinationRouteResult.LegMode.BUS
    val lineOrRouteName =
        when (mode) {
          DestinationRouteResult.LegMode.SUBWAY -> firstLeg.laneName() ?: "지하철"
          DestinationRouteResult.LegMode.BUS -> firstLeg.busNo()?.let { "${it}번" } ?: "버스"
        }
    val boardingStopName = firstLeg.startName ?: return DestinationRouteResult.Failure.NoRouteFound
    val boardingStopLocation =
        firstLeg.startX?.let { x -> firstLeg.startY?.let { y -> GeoPoint(latitude = y, longitude = x) } }
    // 첫 승차 구간 바로 앞의 도보(trafficType=3) 구간 거리 = 정류장까지 걸어야 하는 거리.
    val walkDistanceMeters =
        subPaths.getOrNull(firstLegIndex - 1)?.takeIf { it.trafficType == 3 }?.distance
    val transitLegs = subPaths.filter { it.trafficType == 1 || it.trafficType == 2 }
    val transferCount = (transitLegs.size - 1).coerceAtLeast(0)
    val totalMinutes = path.info?.totalTime
    val direction = if (mode == DestinationRouteResult.LegMode.SUBWAY) firstLeg.way else null

    val walkPhrase = walkDistanceMeters?.let { "${boardingStopName} 정류장(약 ${it}m)" } ?: boardingStopName
    val directionPhrase = direction?.let { "${it} 방향 " } ?: ""
    val timePhrase = totalMinutes?.let { "약 ${it}분 걸려요. " } ?: ""
    val transferPhrase = if (transferCount == 0) "환승 없이 한 번에 가요." else "환승은 ${transferCount}번 하시면 돼요."

    return DestinationRouteResult.Found(
        mode = mode,
        lineOrRouteName = lineOrRouteName,
        direction = direction,
        boardingStopName = boardingStopName,
        boardingStopLocation = boardingStopLocation,
        walkDistanceMeters = walkDistanceMeters,
        totalMinutes = totalMinutes,
        transferCount = transferCount,
        spokenMessage = "${walkPhrase}에서 ${directionPhrase}${lineOrRouteName}을 타세요. ${timePhrase}${transferPhrase}",
    )
  }
}
