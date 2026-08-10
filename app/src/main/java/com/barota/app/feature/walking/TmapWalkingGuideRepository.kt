package com.barota.app.feature.walking

import com.barota.app.core.model.GeoPoint
import com.barota.app.network.KakaoLocalApi
import com.barota.app.network.TmapPedestrianApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * T map 도보 안내에 카카오 로컬 검색으로 랜드마크를 보완한다. T map 자체 POI(nearPoiName)가
 * 있으면 그대로 쓰고("바우골에서 좌회전 후 70m 이동"), 비어있는 지점만 좌표 기준으로 카카오에서
 * 근처 카페/편의점을 찾아 앞에 붙인다("메가커피 지나서 44m 이동"). 지점마다 API를 부르면 느려질
 * 수 있어 보완 시도 개수를 [MAX_LANDMARK_LOOKUPS]로 제한한다.
 */
class TmapWalkingGuideRepository(
    private val api: TmapPedestrianApi,
    private val kakaoLocalApi: KakaoLocalApi,
) : WalkingGuideRepository {
  override suspend fun getWalkingGuideSteps(from: GeoPoint, to: GeoPoint): List<String> =
      withContext(Dispatchers.IO) {
        runCatching { buildSteps(from, to) }.getOrElse { emptyList() }
      }

  private fun buildSteps(from: GeoPoint, to: GeoPoint): List<String> {
    val steps = api.getWalkingGuideSteps(from.longitude, from.latitude, to.longitude, to.latitude)
    var lookupsLeft = MAX_LANDMARK_LOOKUPS
    return steps.map { step ->
      when {
        step.nearPoiName != null -> step.description
        lookupsLeft > 0 && step.longitude != null && step.latitude != null -> {
          lookupsLeft--
          val landmark =
              runCatching { kakaoLocalApi.searchNearbyLandmark(step.longitude, step.latitude) }.getOrNull()
          if (landmark != null) "$landmark 지나서 ${step.description}" else step.description
        }
        else -> step.description
      }
    }
  }

  private companion object {
    const val MAX_LANDMARK_LOOKUPS = 6
  }
}
