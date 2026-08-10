package com.barota.app.feature.place

import com.barota.app.core.model.GeoPoint
import com.barota.app.network.KakaoLocalApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class KakaoPlaceSearchRepository(private val api: KakaoLocalApi) : PlaceSearchRepository {
  override suspend fun findPlace(query: String): GeoPoint? =
      withContext(Dispatchers.IO) {
        runCatching {
          val place = api.searchPlace(query) ?: return@runCatching null
          val x = place.x?.toDoubleOrNull() ?: return@runCatching null
          val y = place.y?.toDoubleOrNull() ?: return@runCatching null
          GeoPoint(latitude = y, longitude = x)
        }.getOrNull()
      }
}
