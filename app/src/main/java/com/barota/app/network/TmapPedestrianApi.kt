package com.barota.app.network

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/** 도보 안내 한 지점 — 문장 + (있으면) T map 자체 POI 이름 + 좌표. */
data class TmapWalkStep(
    val description: String,
    val nearPoiName: String?,
    val longitude: Double?,
    val latitude: Double?,
)

/**
 * T map(openapi.sk.com) 보행자 경로 안내 API 클라이언트. "초행길" 모드에서 정류장까지의
 * 상세 도보 안내(거리+방향+도로명)에 쓴다. 서비스 지역은 서울 등 주요 도시로 제한돼 있음
 * (openapi.sk.com/products/detail?linkMenuSeq=45 참고) — 우리 서비스 범위(서울)와는 맞는다.
 */
class TmapPedestrianApi(private val appKey: String) {

  private val client =
      OkHttpClient.Builder()
          .connectTimeout(8, TimeUnit.SECONDS)
          .readTimeout(8, TimeUnit.SECONDS)
          .writeTimeout(8, TimeUnit.SECONDS)
          .retryOnConnectionFailure(true)
          .build()
  private val json = Json { ignoreUnknownKeys = true }

  /**
   * 출발지 -> 목적지 도보 경로의 안내 지점(Point) 목록을 순서대로 반환한다.
   * 각 안내 지점의 `description` 필드가 이미 "OO로를 따라 OO 방면으로 310m 이동" 같은
   * 자연스러운 한국어 문장이라 그대로 이어 붙이면 된다 — 실키로 확인함(2026-08-07).
   * `nearPoiName`이 채워져 있으면 T map 자체 POI DB로 이미 랜드마크 문구가 description에
   * 녹아있는 것("바우골에서 좌회전 후 70m 이동")이고, 비어 있으면 호출부(TmapWalkingGuideRepository)가
   * 좌표로 카카오 로컬 검색을 붙여 보완한다.
   */
  fun getWalkingGuideSteps(startX: Double, startY: Double, endX: Double, endY: Double): List<TmapWalkStep> {
    val requestBody =
        """{"startX":$startX,"startY":$startY,"endX":$endX,"endY":$endY,"startName":"%EC%B6%9C%EB%B0%9C","endName":"%EB%8F%84%EC%B0%A9","reqCoordType":"WGS84GEO","resCoordType":"WGS84GEO"}"""
    val request =
        Request.Builder()
            .url("https://apis.openapi.sk.com/tmap/routes/pedestrian?version=1")
            .addHeader("Accept", "application/json")
            .addHeader("appKey", appKey)
            .post(requestBody.toRequestBody("application/json".toMediaType()))
            .build()
    val body = get(request) ?: return emptyList()
    val response = runCatching { json.decodeFromString(TmapFeatureCollection.serializer(), body) }.getOrNull()
    return response?.features
        .orEmpty()
        .mapNotNull { feature ->
          val description = feature.properties?.description?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
          val point = feature.geometry?.firstPoint()
          TmapWalkStep(
              description = description,
              nearPoiName = feature.properties.nearPoiName?.takeIf { it.isNotBlank() },
              longitude = point?.first,
              latitude = point?.second,
          )
        }
  }

  private fun get(request: Request): String? {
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

@Serializable private data class TmapFeatureCollection(val features: List<TmapFeature>? = null)
@Serializable private data class TmapFeature(val properties: TmapFeatureProperties? = null, val geometry: TmapGeometry? = null)
@Serializable private data class TmapFeatureProperties(val description: String? = null, val nearPoiName: String? = null)
@Serializable private data class TmapGeometry(val type: String? = null, val coordinates: JsonElement? = null)

/** Point는 [lng,lat] 평면 배열, LineString은 [[lng,lat], ...] 중첩 배열이라 형태를 보고 첫 좌표를 꺼낸다. */
private fun TmapGeometry.firstPoint(): Pair<Double, Double>? {
  val outer = coordinates as? JsonArray ?: return null
  val first = outer.firstOrNull() ?: return null
  val pair = if (first is JsonArray) first else outer
  val lng = pair.getOrNull(0)?.jsonPrimitive?.doubleOrNull
  val lat = pair.getOrNull(1)?.jsonPrimitive?.doubleOrNull
  return if (lng != null && lat != null) lng to lat else null
}
