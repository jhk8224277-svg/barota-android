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
 * 서울 버스 Open API(TOPIS, data.go.kr 경유) 클라이언트.
 * 인증키: data.go.kr "서울특별시_버스도착정보조회 서비스" 활용신청으로 발급받은 값을
 * 디코딩된 원문 그대로 local.properties(seoul_bus_api_key)에 저장할 것.
 * 쿼리 파라미터는 [HttpUrl.Builder]가 자동으로 퍼센트 인코딩하므로 여기서 별도 인코딩하지 않는다.
 *
 * 엔드포인트 경로는 data.go.kr 활용신청 페이지("요청주소") 및 api.bus.go.kr 레퍼런스 문서로
 * 확인한 값이다. 단, getBusRouteList/getRouteByStation의 정확한 응답 필드명은 실제 키가
 * 활성화된 뒤(키 전파 지연 중) 1회 실통신으로 재검증할 것 — NOTES.md 참고.
 *
 * 안경/이동 중 사용을 고려해 타임아웃을 짧게 잡고(무한정 기다리지 않도록), 일시적 네트워크
 * 실패(전환 중 끊김 등)에 한해 1회 재시도한다. 4xx/5xx 같은 HTTP 오류는 재시도하지 않는다
 * (서버가 실제로 거부한 요청을 반복해봐야 소용없으므로).
 */
class SeoulBusApi(private val apiKey: String) {

  private val client =
      OkHttpClient.Builder()
          .connectTimeout(8, TimeUnit.SECONDS)
          .readTimeout(8, TimeUnit.SECONDS)
          .writeTimeout(8, TimeUnit.SECONDS)
          .retryOnConnectionFailure(true)
          .build()
  private val json = Json { ignoreUnknownKeys = true }

  /** 정류소명으로 검색해 정류소 후보 목록을 반환한다. */
  fun searchStations(stationName: String): List<BusStation> {
    val url =
        "http://ws.bus.go.kr/api/rest/stationinfo/getStationByName".toHttpUrl()
            .newBuilder()
            .addQueryParameter("serviceKey", apiKey)
            .addQueryParameter("stSrch", stationName)
            .addQueryParameter("resultType", "json")
            .build()
    val body = get(url.toString()) ?: return emptyList()
    val response = json.decodeFromString<StationSearchResponse>(body)
    return response.msgBody?.itemList.orEmpty()
  }

  /**
   * 좌표 근처의 정류소 목록을 반환한다 (목적지 기반 검색: 현재 위치 -> 가까운 정류장).
   * 파라미터명은 tmX/tmY(TM 좌표계 유래)지만, api.bus.go.kr 공식 예제가 실제로는 WGS84
   * 경도/위도 값(예: tmX=126.98..., tmY=37.57...)을 그대로 사용하므로 별도 좌표변환 없이 호출한다.
   * 응답 순서가 실제로 거리순인지는 실키 활성화 후 재검증할 것 — NOTES.md 참고.
   */
  fun searchStationsNearby(latitude: Double, longitude: Double, radiusMeters: Int = 500): List<BusStation> {
    val url =
        "http://ws.bus.go.kr/api/rest/stationinfo/getStationByPos".toHttpUrl()
            .newBuilder()
            .addQueryParameter("serviceKey", apiKey)
            .addQueryParameter("tmX", longitude.toString())
            .addQueryParameter("tmY", latitude.toString())
            .addQueryParameter("radius", radiusMeters.toString())
            .addQueryParameter("resultType", "json")
            .build()
    val body = get(url.toString()) ?: return emptyList()
    val response = json.decodeFromString<StationSearchResponse>(body)
    return response.msgBody?.itemList.orEmpty()
  }

  /** 정류소(arsId)를 경유하는 노선 목록을 반환한다. 정류소+노선번호 -> 물리적 정류소(방향) 특정에 사용. */
  fun getRoutesForStation(arsId: String): List<RouteAtStation> {
    val url =
        "http://ws.bus.go.kr/api/rest/stationinfo/getRouteByStation".toHttpUrl()
            .newBuilder()
            .addQueryParameter("serviceKey", apiKey)
            .addQueryParameter("arsId", arsId)
            .addQueryParameter("resultType", "json")
            .build()
    val body = get(url.toString()) ?: return emptyList()
    val response = json.decodeFromString<RouteAtStationResponse>(body)
    return response.msgBody?.itemList.orEmpty()
  }

  /** 노선번호(예: "142")로 검색해 노선ID 등 후보 목록을 반환한다. */
  fun searchRoutes(routeNumber: String): List<BusRoute> {
    val url =
        "http://ws.bus.go.kr/api/rest/busRouteInfo/getBusRouteList".toHttpUrl()
            .newBuilder()
            .addQueryParameter("serviceKey", apiKey)
            .addQueryParameter("strSrch", routeNumber)
            .addQueryParameter("resultType", "json")
            .build()
    val body = get(url.toString()) ?: return emptyList()
    val response = json.decodeFromString<RouteSearchResponse>(body)
    return response.msgBody?.itemList.orEmpty()
  }

  /** 노선 기본정보(기점/종점명)를 조회한다. "강남 방향" 같은 방향 힌트 판별에 사용. */
  fun getRouteInfo(busRouteId: String): BusRoute? {
    val url =
        "http://ws.bus.go.kr/api/rest/busRouteInfo/getRouteInfoItem".toHttpUrl()
            .newBuilder()
            .addQueryParameter("serviceKey", apiKey)
            .addQueryParameter("busRouteId", busRouteId)
            .addQueryParameter("resultType", "json")
            .build()
    val body = get(url.toString()) ?: return null
    val response = json.decodeFromString<RouteSearchResponse>(body)
    return response.msgBody?.itemList?.firstOrNull()
  }

  /** 노선이 경유하는 전체 정류소의 도착예정정보를 조회한다. 호출측에서 arsId로 필터링한다. */
  fun getArrivalInfoForRoute(busRouteId: String): List<ArrivalInfo> {
    val url =
        "http://ws.bus.go.kr/api/rest/arrive/getArrInfoByRouteAll".toHttpUrl()
            .newBuilder()
            .addQueryParameter("serviceKey", apiKey)
            .addQueryParameter("busRouteId", busRouteId)
            .addQueryParameter("resultType", "json")
            .build()
    val body = get(url.toString()) ?: return emptyList()
    val response = json.decodeFromString<ArrivalResponse>(body)
    return response.msgBody?.itemList.orEmpty()
  }

  private fun get(url: String): String? {
    val request = Request.Builder().url(url).build()
    return try {
      executeOnce(request)
    } catch (_: IOException) {
      // 네트워크 전환/일시 끊김 등을 대비해 딱 한 번만 재시도한다.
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

@Serializable data class BusStation(
    @SerialName("stId") val stationId: String? = null,
    @SerialName("stNm") val stationName: String? = null,
    @SerialName("arsId") val arsId: String? = null,
)

@Serializable data class RouteAtStation(
    @SerialName("busRouteId") val busRouteId: String? = null,
    @SerialName("busRouteAbrv") val routeName: String? = null,
)

@Serializable data class BusRoute(
    @SerialName("busRouteId") val busRouteId: String? = null,
    @SerialName("busRouteNm") val routeNumber: String? = null,
    @SerialName("stStationNm") val startStationName: String? = null,
    @SerialName("edStationNm") val endStationName: String? = null,
)

/**
 * getArrInfoByRouteAll 응답 항목. data.go.kr 공식 문서로 필드명을 확인했다.
 * 도착예정시간(초)은 여러 예측 알고리즘 값(exps1=지수평활/kals1,neus1=기타보정)으로 제공되는데,
 * 그중 지수평활(exps1)을 대표값으로 쓴다. 혼잡도는 brerde_Div1이 4일 때만 brdrde_Num1이
 * 혼잡도 코드(3:여유, 4:보통, 5:혼잡)를 의미한다 — [congestionDescription] 참고.
 */
@Serializable data class ArrivalInfo(
    @SerialName("arsId") val arsId: String? = null,
    @SerialName("arrmsg1") val message1: String? = null,
    @SerialName("arrmsg2") val message2: String? = null,
    @SerialName("exps1") val etaSeconds1: Int? = null,
    @SerialName("busRouteAbrv") val routeName: String? = null,
    @SerialName("full1") val isFull1: String? = null,
    @SerialName("brdrde_Num1") val crowdingRawValue1: Int? = null,
    @SerialName("brerde_Div1") val crowdingDivisor1: Int? = null,
) {
  /** 사람이 읽을 수 있는 혼잡도 설명. 정보가 없으면 null. */
  fun congestionDescription(): String? =
      when {
        isFull1 == "1" -> "만차"
        crowdingDivisor1 == 4 ->
            when (crowdingRawValue1) {
              3 -> "여유"
              4 -> "보통"
              5 -> "혼잡"
              else -> null
            }
        else -> null
      }
}

@Serializable private data class StationSearchResponse(val msgBody: StationSearchBody? = null)
@Serializable private data class StationSearchBody(val itemList: List<BusStation>? = null)

@Serializable private data class RouteAtStationResponse(val msgBody: RouteAtStationBody? = null)
@Serializable private data class RouteAtStationBody(val itemList: List<RouteAtStation>? = null)

@Serializable private data class RouteSearchResponse(val msgBody: RouteSearchBody? = null)
@Serializable private data class RouteSearchBody(val itemList: List<BusRoute>? = null)

@Serializable private data class ArrivalResponse(val msgBody: ArrivalBody? = null)
@Serializable private data class ArrivalBody(val itemList: List<ArrivalInfo>? = null)
