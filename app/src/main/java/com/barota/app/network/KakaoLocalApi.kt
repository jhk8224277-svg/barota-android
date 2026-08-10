package com.barota.app.network

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

/**
 * 카카오 로컬(키워드 장소 검색) API 클라이언트. ODsay의 searchStation은 지하철/버스역 이름만
 * 찾을 수 있어서, "메가커피"처럼 역이 아닌 일반 장소를 목적지로 말했을 때 좌표를 찾는 용도로 쓴다
 * (OdsayRouteRepository의 폴백). REST API 키만 있으면 되고, 앱에서 "카카오맵" 제품을 활성화해야
 * 호출된다 — 실키로 확인함(2026-08-07).
 */
class KakaoLocalApi(private val restApiKey: String) {

  private val client =
      OkHttpClient.Builder()
          .connectTimeout(8, TimeUnit.SECONDS)
          .readTimeout(8, TimeUnit.SECONDS)
          .writeTimeout(8, TimeUnit.SECONDS)
          .retryOnConnectionFailure(true)
          .build()
  private val json = Json { ignoreUnknownKeys = true }

  /** 키워드로 검색해 가장 관련도 높은 장소 하나를 반환한다. 못 찾으면 null. */
  fun searchPlace(query: String): KakaoPlace? {
    val url =
        "https://dapi.kakao.com/v2/local/search/keyword.json".toHttpUrl()
            .newBuilder()
            .addQueryParameter("query", query)
            .addQueryParameter("size", "1")
            .build()
    val request = Request.Builder().url(url).addHeader("Authorization", "KakaoAK $restApiKey").build()
    val body = get(request) ?: return null
    val response = runCatching { json.decodeFromString(KakaoLocalSearchResponse.serializer(), body) }.getOrNull()
    return response?.documents?.firstOrNull()
  }

  /**
   * 좌표 주변 반경 안에서 카페/편의점처럼 눈에 잘 띄는 장소를 하나 찾는다 — 도보 안내 중
   * T map 자체 POI(nearPoiName)가 비어있는 구간을 보완하는 용도. 카테고리 순서대로 찾다가
   * 처음 나오는 걸 반환하고, 반경 안에 아무것도 없으면 null(랜드마크 없이 거리 안내만 유지).
   */
  fun searchNearbyLandmark(longitude: Double, latitude: Double, radiusMeters: Int = 50): String? {
    for (categoryCode in NEARBY_LANDMARK_CATEGORY_CODES) {
      val url =
          "https://dapi.kakao.com/v2/local/search/category.json".toHttpUrl()
              .newBuilder()
              .addQueryParameter("category_group_code", categoryCode)
              .addQueryParameter("x", longitude.toString())
              .addQueryParameter("y", latitude.toString())
              .addQueryParameter("radius", radiusMeters.toString())
              .addQueryParameter("sort", "distance")
              .build()
      val request = Request.Builder().url(url).addHeader("Authorization", "KakaoAK $restApiKey").build()
      val body = get(request) ?: continue
      val response = runCatching { json.decodeFromString(KakaoLocalSearchResponse.serializer(), body) }.getOrNull()
      val placeName = response?.documents?.firstOrNull()?.place_name
      if (!placeName.isNullOrBlank()) return placeName
    }
    return null
  }

  private companion object {
    // CE7=카페, CS2=편의점 — 어디서나 흔히 보이고 이름이 안정적으로 알려진 카테고리부터 찾는다.
    val NEARBY_LANDMARK_CATEGORY_CODES = listOf("CE7", "CS2")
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

@Serializable data class KakaoPlace(
    val place_name: String? = null,
    val x: String? = null,
    val y: String? = null,
)

@Serializable private data class KakaoLocalSearchResponse(val documents: List<KakaoPlace>? = null)
