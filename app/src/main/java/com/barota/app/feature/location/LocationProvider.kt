package com.barota.app.feature.location

import com.barota.app.core.model.GeoPoint

/** 사용자의 현재 위치를 제공한다. Real 구현은 FusedLocationProviderClient 등을 사용. */
interface LocationProvider {
  suspend fun getCurrentLocation(): Result<GeoPoint>
}
