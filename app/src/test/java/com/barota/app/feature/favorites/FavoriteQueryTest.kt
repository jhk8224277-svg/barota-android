package com.barota.app.feature.favorites

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FavoriteQueryTest {

  @Test
  fun `bus encode then decode round-trips with direction`() {
    val original = FavoriteQuery.Bus(stopName = "성북구청", routeNumber = "142", direction = "강남")
    val decoded = FavoriteQuery.decode(original.encode())
    assertEquals(original, decoded)
  }

  @Test
  fun `bus encode then decode round-trips without direction`() {
    val original = FavoriteQuery.Bus(stopName = "성북구청", routeNumber = "142", direction = null)
    val decoded = FavoriteQuery.decode(original.encode())
    assertEquals(original, decoded)
  }

  @Test
  fun `subway encode then decode round-trips`() {
    val original = FavoriteQuery.Subway(stationName = "보문", direction = "창신")
    val decoded = FavoriteQuery.decode(original.encode())
    assertEquals(original, decoded)
  }

  @Test
  fun `decode rejects malformed input`() {
    assertNull(FavoriteQuery.decode("not|enough"))
    assertNull(FavoriteQuery.decode(""))
    assertNull(FavoriteQuery.decode("UNKNOWN|foo|bar"))
  }

  @Test
  fun `bus toUtterance includes direction when present`() {
    val query = FavoriteQuery.Bus("성북구청", "142", "강남")
    assertEquals("성북구청에서 강남 방향 142번 언제 와?", query.toUtterance())
  }

  @Test
  fun `bus toUtterance omits direction when absent`() {
    val query = FavoriteQuery.Bus("성북구청", "142", null)
    assertEquals("성북구청 정류장 142번 언제 와?", query.toUtterance())
  }

  @Test
  fun `subway toUtterance includes station and direction`() {
    val query = FavoriteQuery.Subway("보문", "창신")
    assertEquals("보문역 창신 방향으로 가는 열차 언제 와?", query.toUtterance())
  }
}
