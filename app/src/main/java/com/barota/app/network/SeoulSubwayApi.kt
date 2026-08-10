package com.barota.app.network

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 서울시 지하철 실시간 도착정보 API(TOPIS) 클라이언트.
 * 요청주소 패턴: http://swopenapi.seoul.go.kr/api/subway/{인증키}/json/realtimeStationArrival/0/5/{역명}
 * 역명은 "역" 접미사 없이 순수 이름만 넣는다(예: "보문", "강남"이 아니라 "보문역"이 아님).
 *
 * 인증키로 공식 문서가 제공하는 테스트용 "sample" 키를 기본값으로 쓴다 — 실제로 승인 대기 없이
 * 바로 실데이터를 반환하는 걸 확인함(2026-08-06). 실사용/대량 호출 시에는 data.go.kr에서 별도
 * 인증키를 발급받아 local.properties(seoul_subway_api_key)로 교체할 것 — NOTES.md 참고.
 */
class SeoulSubwayApi(private val apiKey: String = "sample") {

  private val client =
      OkHttpClient.Builder()
          .connectTimeout(8, TimeUnit.SECONDS)
          .readTimeout(8, TimeUnit.SECONDS)
          .writeTimeout(8, TimeUnit.SECONDS)
          .retryOnConnectionFailure(true)
          .build()
  private val json = Json { ignoreUnknownKeys = true }

  /**
   * 역명으로 검색해 그 역을 지나는 노선/방향의 실시간 도착정보를 반환한다.
   * 0~5건 범위 고정 — "sample" 테스트키가 한 번에 최대 5건까지만 허용한다(초과 시 에러 응답).
   * 환승역이라도 방향별로 나뉘어 나오므로 5건이면 충분하다.
   */
  fun getRealtimeArrival(stationName: String): List<SubwayArrivalInfo> {
    val url =
        "http://swopenapi.seoul.go.kr/api/subway/$apiKey/json/realtimeStationArrival/0/5"
            .toHttpUrl()
            .newBuilder()
            .addPathSegment(stationName)
            .build()
    val body = get(url.toString()) ?: return emptyList()
    val response = runCatching { json.decodeFromString(SubwayArrivalResponse.serializer(), body) }.getOrNull()
    return response?.realtimeArrivalList.orEmpty()
  }

  private fun get(url: String): String? {
    val request = Request.Builder().url(url).build()
    return try {
      executeOnce(request)
    } catch (_: IOException) {
      try {
        executeOnce(request)
      } catch (_: IOException) {
        null
      }
    }
  }

  private fun executeOnce(request: Request): String? {
    client.newCall(request).execute().use { resp ->
      if (!resp.isSuccessful) return null
      return resp.body?.string()
    }
  }
}

/**
 * 실시간 도착정보 한 건(특정 노선의 특정 방향으로 오는 다음 열차 하나).
 * arvlCd(도착코드): 0=진입, 1=도착, 2=출발, 3=전역출발, 4=전역진입, 5=전역도착, 99=운행중(먼 거리).
 */
@Serializable data class SubwayArrivalInfo(
    @SerialName("statnNm") val stationName: String? = null,
    @SerialName("updnLine") val upDownLine: String? = null,
    @SerialName("trainLineNm") val trainLineName: String? = null,
    @SerialName("bstatnNm") val destinationStationName: String? = null,
    @SerialName("barvlDt") val etaSeconds: String? = null,
    @SerialName("arvlMsg2") val arrivalMessage: String? = null,
    @SerialName("arvlMsg3") val previousStationName: String? = null,
    @SerialName("arvlCd") val arrivalCode: String? = null,
    @SerialName("lstcarAt") val isLastTrain: String? = null,
)

@Serializable private data class SubwayArrivalResponse(val realtimeArrivalList: List<SubwayArrivalInfo>? = null)
