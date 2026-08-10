package com.barota.app.feature.bus

import com.barota.app.core.model.BusArrivalResult
import com.barota.app.core.model.GeoPoint

/**
 * 데모/개발용 고정 응답. DEMO_SCENARIO.md의 대표 시나리오("성북구청" + "142" + "강남")에는
 * 항상 성공 응답을 주고, 그 외에는 시나리오 검증용으로 실패 케이스를 흉내낼 수 있게
 * [failureToReturn]을 주입받는다.
 */
class FakeBusRepository(private val failureToReturn: BusArrivalResult.Failure? = null) : BusRepository {

  override suspend fun findArrival(
      stopName: String,
      routeNumber: String?,
      direction: String?,
  ): BusArrivalResult {
    failureToReturn?.let { return it }

    if (stopName.contains("성북구청") && routeNumber == "142") {
      return BusArrivalResult.Found(
          routeName = "142",
          etaMinutes = 4,
          spokenMessage = "142번 버스가 약 4분 후 도착합니다.",
      )
    }
    return BusArrivalResult.Failure.StopNotFound
  }

  override suspend fun findArrivalByDestination(
      currentLocation: GeoPoint,
      destination: String,
  ): BusArrivalResult {
    failureToReturn?.let { return it }

    if (destination.contains("강남")) {
      return BusArrivalResult.Found(
          routeName = "142",
          etaMinutes = 6,
          spokenMessage = "성북구청 정류장에서 142번 버스가 약 6분 후 도착합니다.",
      )
    }
    return BusArrivalResult.Failure.DestinationNotReachable
  }
}
