package com.barota.app.feature.bus

import com.barota.app.core.model.BusArrivalResult
import com.barota.app.core.model.GeoPoint

/**
 * 정류소명 + (선택)노선번호 + (선택)방향으로, 또는 현재 위치 + 목적지명으로 실시간 도착정보를 조회한다.
 * Real 구현은 [com.barota.app.network.SeoulBusApi]를 감싸고, Fake 구현은 고정 응답을 준다
 * (DEVELOPMENT_PLAN.md 2단계: API 키/네트워크 없이도 나머지 파이프라인을 개발/테스트하기 위함).
 */
interface BusRepository {
  suspend fun findArrival(stopName: String, routeNumber: String?, direction: String?): BusArrivalResult

  /** "목적지 가는 버스" 시나리오: 현재 위치 근처에서 목적지 방향 노선을 찾는다. */
  suspend fun findArrivalByDestination(currentLocation: GeoPoint, destination: String): BusArrivalResult
}
