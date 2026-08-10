package com.barota.app.feature.favorites

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.favoritesDataStore by preferencesDataStore(name = "favorites")
private val FAVORITES_KEY = stringSetPreferencesKey("favorite_queries")

/**
 * 즐겨찾기(정류장+노선+방향)를 로컬에 저장한다 — DEVELOPMENT_PLAN.md 로드맵 1단계(MVP) 기능.
 * DataStore 자체는 안드로이드 프레임워크 의존이라 JVM 단위테스트 대상이 아니다 — [FavoriteQuery]의
 * encode/decode 로직만 순수 함수라 테스트 가능하다.
 */
class FavoritesStore(private val context: Context) {

  val favorites: Flow<List<FavoriteQuery>> =
      context.favoritesDataStore.data.map { prefs ->
        prefs[FAVORITES_KEY].orEmpty().mapNotNull { FavoriteQuery.decode(it) }
      }

  suspend fun add(query: FavoriteQuery) {
    context.favoritesDataStore.edit { prefs ->
      val current = prefs[FAVORITES_KEY].orEmpty()
      prefs[FAVORITES_KEY] = current + query.encode()
    }
  }

  suspend fun remove(query: FavoriteQuery) {
    context.favoritesDataStore.edit { prefs ->
      val current = prefs[FAVORITES_KEY].orEmpty()
      prefs[FAVORITES_KEY] = current - query.encode()
    }
  }
}
