package com.barota.app.core.model

/** [com.barota.app.feature.bus.BusRepository]의 조회 결과. DEVELOPMENT_PLAN.md 4단계 예외 목록에 대응한다. */
sealed interface BusArrivalResult {

  data class Found(
      val routeName: String,
      val etaMinutes: Int,
      /** 사용자에게 그대로 읽어줄 문장. 예: "142번 버스가 약 4분 후 도착합니다." */
      val spokenMessage: String,
  ) : BusArrivalResult

  sealed interface Failure : BusArrivalResult {
    /** 이름으로 정류소를 찾지 못함. */
    data object StopNotFound : Failure

    /** 동일 이름의 정류소가 여러 개라 방향/노선 정보 없이는 특정할 수 없음. */
    data class AmbiguousStop(val candidateCount: Int) : Failure

    /** 해당 정류소를 이 노선이 경유하지 않음. */
    data object RouteNotServingStop : Failure

    /** 방향을 특정할 수 없음 (같은 노선이 여러 정류소를 후보로 가짐). */
    data object DirectionUnknown : Failure

    /** 노선/정류소는 찾았지만 도착 예정 정보가 없음(운행종료 등). */
    data object NoArrivalInfo : Failure

    /** 목적지 기반 검색: 현재 위치 근처에 정류장 자체가 없음. */
    data object NoNearbyStop : Failure

    /** 목적지 기반 검색: 근처 정류장에서 출발하는 노선 중 그 목적지로 가는 노선을 못 찾음. */
    data object DestinationNotReachable : Failure

    /** 네트워크/서버 오류, 타임아웃, 일일 호출 한도 초과 등. */
    data class ApiError(val message: String) : Failure
  }
}
