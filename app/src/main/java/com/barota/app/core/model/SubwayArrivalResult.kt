package com.barota.app.core.model

/** [com.barota.app.feature.subway.SubwayRepository]의 조회 결과. */
sealed interface SubwayArrivalResult {

  data class Found(
      val direction: String,
      val etaMinutes: Int,
      val previousStation: String?,
      /** 사용자에게 그대로 읽어줄 문장. 예: "창신 방향 열차가 약 2분 후 도착합니다. 직전 정류장은 안암입니다." */
      val spokenMessage: String,
  ) : SubwayArrivalResult

  sealed interface Failure : SubwayArrivalResult {
    /** 이름으로 역을 찾지 못함. */
    data object StationNotFound : Failure

    /** 역은 찾았지만 그 방향으로 가는 열차 정보가 없음(방향 이름이 틀렸거나 그 역에 없는 방면). */
    data object DirectionNotFound : Failure

    /** 역/방향은 찾았지만 도착 예정 정보가 없음(운행종료 등). */
    data object NoArrivalInfo : Failure

    /** 네트워크/서버 오류, 타임아웃 등. */
    data class ApiError(val message: String) : Failure
  }
}
