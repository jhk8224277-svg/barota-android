package com.barota.app.feature.route

import com.barota.app.core.model.DestinationRouteResult
import com.barota.app.core.model.GeoPoint
import com.barota.app.core.model.SubwayRouteResult

interface RouteRepository {
  /** 출발역명 + 도착역명으로 지하철 경로(노선/방향/환승 횟수/소요시간)를 조회한다. */
  suspend fun findSubwayRoute(originStationName: String, destinationStationName: String): SubwayRouteResult

  /** 현재 GPS 좌표 -> 목적지(역/장소명)로 가는 최적 대중교통(버스 또는 지하철) 첫 구간을 조회한다. */
  suspend fun findRouteFromLocation(origin: GeoPoint, destinationName: String): DestinationRouteResult
}
