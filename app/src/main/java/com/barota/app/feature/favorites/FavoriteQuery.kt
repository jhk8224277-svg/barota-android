package com.barota.app.feature.favorites

/** 저장된 즐겨찾기 한 건 — 버스 또는 지하철. */
sealed interface FavoriteQuery {

  /** 사람이 읽을 수 있는 요약 — 즐겨찾기 목록 UI에 그대로 쓴다. */
  fun label(): String

  /** 즐겨찾기를 눌렀을 때 발화 텍스트 입력란에 채워 넣을 문장. */
  fun toUtterance(): String

  fun encode(): String

  /** 방향은 없을 수도 있다(노선번호만으로 특정 가능한 경우). */
  data class Bus(val stopName: String, val routeNumber: String, val direction: String?) : FavoriteQuery {
    override fun label(): String =
        if (direction != null) "$stopName · ${routeNumber}번 · $direction 방향" else "$stopName · ${routeNumber}번"

    override fun toUtterance(): String =
        if (direction != null) "${stopName}에서 $direction 방향 ${routeNumber}번 언제 와?"
        else "$stopName 정류장 ${routeNumber}번 언제 와?"

    override fun encode(): String = listOf("BUS", stopName, routeNumber, direction ?: "").joinToString("|")
  }

  data class Subway(val stationName: String, val direction: String) : FavoriteQuery {
    override fun label(): String = "${stationName}역 · $direction 방향 (지하철)"

    override fun toUtterance(): String = "${stationName}역 $direction 방향으로 가는 열차 언제 와?"

    override fun encode(): String = listOf("SUBWAY", stationName, direction).joinToString("|")
  }

  companion object {
    fun decode(raw: String): FavoriteQuery? {
      val parts = raw.split("|")
      return when (parts.firstOrNull()) {
        "BUS" -> {
          if (parts.size != 4) return null
          val (_, stopName, routeNumber, direction) = parts
          if (stopName.isBlank() || routeNumber.isBlank()) return null
          Bus(stopName, routeNumber, direction.ifBlank { null })
        }
        "SUBWAY" -> {
          if (parts.size != 3) return null
          val (_, stationName, direction) = parts
          if (stationName.isBlank() || direction.isBlank()) return null
          Subway(stationName, direction)
        }
        else -> null
      }
    }
  }
}
