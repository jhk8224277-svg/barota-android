package com.barota.app.feature.subway

import com.barota.app.core.model.SubwayArrivalResult

/** 데모/개발용 고정 응답. "보문" + "창신" 조합에는 항상 성공 응답을 준다. */
class FakeSubwayRepository(private val failureToReturn: SubwayArrivalResult.Failure? = null) : SubwayRepository {

  override suspend fun findArrival(stationName: String, direction: String?): SubwayArrivalResult {
    failureToReturn?.let { return it }

    if (stationName.contains("보문") && direction?.contains("창신") == true) {
      return SubwayArrivalResult.Found(
          direction = "창신",
          etaMinutes = 2,
          previousStation = "안암",
          spokenMessage = "창신 방향 열차가 약 2분 후 도착합니다. 지금 안암역을 막 출발했어요.",
      )
    }
    return SubwayArrivalResult.Failure.StationNotFound
  }
}
