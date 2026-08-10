package com.barota.app.feature.subway

import com.barota.app.core.model.SubwayArrivalResult
import com.barota.app.network.SeoulSubwayApi
import com.barota.app.network.SubwayArrivalInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 서울 지하철 실시간 도착정보 API를 감싸는 실제 구현.
 *
 * 처리 순서:
 * 1. 역명으로 그 역을 지나는 모든 노선/방향의 도착정보를 조회
 * 2. [SubwayArrivalInfo.trainLineName](예: "응암순환(상선)행 - 창신방면")에 방향 키워드가
 *    포함된 항목만 남긴다 — 환승역이라 노선이 여러 개여도 방향 문자열 하나로 자연히 좁혀진다.
 * 3. 방향 힌트가 없으면(사용자가 방향을 안 말한 경우) 가장 먼저 도착하는 열차를 고른다.
 * 4. 도착까지 남은 시간(초)을 분으로 변환하고, arvlCd(도착상태코드)+arvlMsg3(기준역)를 조합해
 *    "지금 열차가 실시간으로 어디 있는지"를 말해준다 — "직전 정류장은 OO입니다"처럼 노선상의
 *    고정된 사실이 아니라, 그 열차가 지금 그 역을 막 지났다/출발했다는 실시간 위치 설명이다.
 */
class RealSubwayRepository(private val api: SeoulSubwayApi) : SubwayRepository {

  override suspend fun findArrival(stationName: String, direction: String?): SubwayArrivalResult =
      withContext(Dispatchers.IO) {
        runCatching { findArrivalBlocking(stationName, direction) }
            .getOrElse { e -> SubwayArrivalResult.Failure.ApiError(e.message ?: "알 수 없는 오류") }
      }

  private fun findArrivalBlocking(stationName: String, direction: String?): SubwayArrivalResult {
    val arrivals = api.getRealtimeArrival(stationName)
    if (arrivals.isEmpty()) return SubwayArrivalResult.Failure.StationNotFound

    val candidates =
        if (direction != null) {
          arrivals.filter { it.trainLineName?.contains(direction) == true }
        } else {
          arrivals
        }
    if (candidates.isEmpty()) return SubwayArrivalResult.Failure.DirectionNotFound

    val soonest = candidates.minByOrNull { it.etaSeconds?.toIntOrNull() ?: Int.MAX_VALUE }
    val etaSeconds = soonest?.etaSeconds?.toIntOrNull() ?: return SubwayArrivalResult.Failure.NoArrivalInfo

    val etaMinutes = etaSeconds / 60
    val resolvedDirection = direction ?: extractDirectionLabel(soonest.trainLineName) ?: "해당"
    val referenceStation = soonest.previousStationName

    val etaPhrase = if (etaMinutes < 1) "곧 도착합니다" else "약 ${etaMinutes}분 후 도착합니다"
    val positionPhrase = currentPositionPhrase(soonest.arrivalCode, referenceStation)

    return SubwayArrivalResult.Found(
        direction = resolvedDirection,
        etaMinutes = etaMinutes,
        previousStation = referenceStation,
        spokenMessage = "${resolvedDirection} 방향 열차가 ${etaPhrase}.${positionPhrase}",
    )
  }

  /**
   * arvlCd(0=진입, 1=도착, 2=출발, 3=전역출발, 4=전역진입, 5=전역도착, 99=운행중)로
   * 열차의 실시간 위치를 자연스러운 문장으로 만든다. referenceStation은 arvlMsg3 값으로,
   * 코드가 3/4/5일 때는 "그 역을 막 지났다"는 뜻이라 실시간 위치로 쓸 수 있다.
   */
  private fun currentPositionPhrase(arrivalCode: String?, referenceStation: String?): String {
    if (referenceStation == null) return ""
    return when (arrivalCode) {
      "3" -> " 지금 ${referenceStation}역을 막 출발했어요."
      "4" -> " 지금 ${referenceStation}역에 진입하고 있어요."
      "5" -> " 지금 ${referenceStation}역에 있어요."
      else -> "" // 0/1/2(임박)나 99(운행중, 너무 멀어서 특정 역 언급이 부정확)는 위치 설명 생략
    }
  }

  /** 방향을 안 말했을 때, "OO행 - OO방면" 형식에서 방면 이름만 뽑아 되읽어주기용으로 쓴다. */
  private fun extractDirectionLabel(trainLineName: String?): String? =
      trainLineName?.substringAfter("- ", missingDelimiterValue = "")?.removeSuffix("방면")?.ifBlank { null }
}
