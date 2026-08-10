package com.barota.app.feature.subway

import com.barota.app.core.model.SubwayArrivalResult

/** 역명 + 방향으로 실시간 지하철 도착정보를 조회한다. */
interface SubwayRepository {
  suspend fun findArrival(stationName: String, direction: String?): SubwayArrivalResult
}
