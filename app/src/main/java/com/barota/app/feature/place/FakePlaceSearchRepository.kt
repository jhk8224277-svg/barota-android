package com.barota.app.feature.place

import com.barota.app.core.model.GeoPoint

class FakePlaceSearchRepository(private val pointToReturn: GeoPoint? = null) : PlaceSearchRepository {
  override suspend fun findPlace(query: String): GeoPoint? = pointToReturn
}
