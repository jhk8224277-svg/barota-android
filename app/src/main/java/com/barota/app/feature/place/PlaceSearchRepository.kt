package com.barota.app.feature.place

import com.barota.app.core.model.GeoPoint

/** 역/정류장이 아닌 일반 장소명(카페, 상호명 등)으로 좌표를 찾는다. */
interface PlaceSearchRepository {
  suspend fun findPlace(query: String): GeoPoint?
}
