package com.barota.app.feature.location

import com.barota.app.core.model.GeoPoint

/** 실기기 GPS 없이 개발/테스트하기 위한 고정 위치. 기본값은 성북구청 인근. */
class FakeLocationProvider(
    private val fixedLocation: GeoPoint = GeoPoint(latitude = 37.6065, longitude = 127.0175),
) : LocationProvider {
  override suspend fun getCurrentLocation(): Result<GeoPoint> = Result.success(fixedLocation)
}
