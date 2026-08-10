package com.barota.app.network

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * ODsay Lab 대중교통 길찾기 API(lab.odsay.com) 클라이언트.
 * TOPIS(버스)와 달리 무료(Basic) 서비스는 애플리케이션 등록 즉시 사용 가능(승인 대기 없음) —
 * 2026-08-07 실키로 검증 완료(보문->신림 경로탐색 성공). 필드명은 실통신으로 재검증했다.
 */
class OdsayRouteApi(private val apiKey: String) {

  private val client =
      OkHttpClient.Builder()
          .connectTimeout(8, TimeUnit.SECONDS)
          .readTimeout(8, TimeUnit.SECONDS)
          .writeTimeout(8, TimeUnit.SECONDS)
          .retryOnConnectionFailure(true)
          .build()
  private val json = Json { ignoreUnknownKeys = true }

  /** 역명으로 검색해 후보 지하철역(좌표 포함) 목록을 반환한다. 서울(CID=1000) 고정. */
  fun searchStation(stationName: String): List<OdsayStation> {
    val url =
        "https://api.odsay.com/v1/api/searchStation".toHttpUrl()
            .newBuilder()
            .addQueryParameter("apiKey", apiKey)
            .addQueryParameter("stationName", stationName)
            .addQueryParameter("CID", "1000")
            .addQueryParameter("stationClass", "2") // 2 = 지하철
            .addQueryParameter("displayCnt", "5")
            .addQueryParameter("output", "json")
            .build()
    val body = get(url.toString()) ?: return emptyList()
    val response = runCatching { json.decodeFromString(OdsayStationSearchResponse.serializer(), body) }.getOrNull()
    return response?.result?.station.orEmpty()
  }

  /**
   * 좌표(WGS84 경도/위도) 간 대중교통 경로를 조회한다.
   * [searchPathType]: 0=버스+지하철(전체), 1=지하철 우선. 역-대-역 지하철 전용 질의는 1을,
   * GPS 현재위치처럼 어떤 수단이 될지 모르는 목적지 질의는 0을 쓴다.
   */
  fun searchPath(
      startX: Double,
      startY: Double,
      endX: Double,
      endY: Double,
      searchPathType: Int = 1,
  ): OdsayPathResult? {
    val url =
        "https://api.odsay.com/v1/api/searchPubTransPathT".toHttpUrl()
            .newBuilder()
            .addQueryParameter("apiKey", apiKey)
            .addQueryParameter("SX", startX.toString())
            .addQueryParameter("SY", startY.toString())
            .addQueryParameter("EX", endX.toString())
            .addQueryParameter("EY", endY.toString())
            .addQueryParameter("SearchPathType", searchPathType.toString())
            .addQueryParameter("output", "json")
            .build()
    val body = get(url.toString()) ?: return null
    val response = runCatching { json.decodeFromString(OdsayPathSearchResponse.serializer(), body) }.getOrNull()
    return response?.result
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

@Serializable data class OdsayStation(
    @SerialName("stationID") val stationId: Int? = null,
    @SerialName("stationName") val stationName: String? = null,
    @SerialName("x") val x: Double? = null,
    @SerialName("y") val y: Double? = null,
)

@Serializable private data class OdsayStationSearchResponse(val result: OdsayStationSearchResult? = null)
@Serializable private data class OdsayStationSearchResult(val station: List<OdsayStation>? = null)

@Serializable data class OdsayPathResult(val path: List<OdsayPath>? = null)

@Serializable data class OdsayPath(
    val pathType: Int? = null,
    val info: OdsayPathInfo? = null,
    val subPath: List<OdsaySubPath>? = null,
)

@Serializable data class OdsayPathInfo(
    val totalTime: Int? = null,
    val subwayTransitCount: Int? = null,
    val busTransitCount: Int? = null,
)

/**
 * trafficType: 1=지하철, 2=버스, 3=도보.
 * lane은 지하철 구간에서 `[{"name":"수도권 6호선",...}]`, 버스 구간에서 `[{"busNo":"272",...}]`
 * 형태로 온다(둘 다 실키로 확인, 2026-08-07) — [JsonElement]로 받아 [laneName]/[busNo]에서
 * 필요한 값만 뽑는다.
 * door: "8-4"(차량번호-출입문번호) 형식으로, 이 구간이 끝나는 역(환승역)에서 가장 빠르게
 * 환승/하차할 수 있는 칸·문 정보. 값이 없거나 문자열 "null"로 오는 경우가 있어 [doorLabel]에서
 * 둘 다 걸러낸다 — 실키로 확인함(2026-08-07).
 * distance: 구간 거리(m). 도보(trafficType=3) 구간에서는 정류장까지 걸어야 하는 거리로 쓴다.
 */
@Serializable data class OdsaySubPath(
    val trafficType: Int? = null,
    val distance: Int? = null,
    val sectionTime: Int? = null,
    val startName: String? = null,
    val startX: Double? = null,
    val startY: Double? = null,
    val endName: String? = null,
    /** 도착지 방면(행선지) 이름 — SubwayRepository.findArrival의 direction과 매칭시킬 값. 버스 구간엔 없음. */
    val way: String? = null,
    val lane: JsonElement? = null,
    val door: String? = null,
) {
  /** lane이 객체([{"name":...}])든 배열([{"name":...}, ...])이든 첫 노선명(지하철)을 뽑아낸다. */
  fun laneName(): String? = firstLaneField("name")

  /** 버스 구간의 첫 번째 버스 번호를 뽑아낸다. */
  fun busNo(): String? = firstLaneField("busNo")

  private fun firstLaneField(key: String): String? =
      runCatching {
        when {
          lane == null -> null
          lane is JsonArray -> lane.jsonArray.firstOrNull()?.jsonObject?.get(key)?.jsonPrimitive?.content
          else -> lane.jsonObject[key]?.jsonPrimitive?.content
        }
      }.getOrNull()

  /** "8-4" -> "8-4번 칸"처럼 사람이 알아듣기 쉬운 형태로. 정보가 없으면 null. */
  fun doorLabel(): String? {
    if (door.isNullOrBlank() || door == "null") return null
    return "${door}번 칸"
  }
}

@Serializable private data class OdsayPathSearchResponse(val result: OdsayPathResult? = null)
