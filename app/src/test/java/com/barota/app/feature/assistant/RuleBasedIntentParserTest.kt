package com.barota.app.feature.assistant

import com.barota.app.core.model.AssistantIntent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class RuleBasedIntentParserTest {

  private val parser = RuleBasedIntentParser()

  @Test
  fun `stop plus route number`() = runTest {
    val intent = parser.parse("성북구청 정류장 142번 언제 와?")
    assertEquals(
        AssistantIntent.BusArrival(stopName = "성북구청", routeNumber = "142", direction = null),
        intent,
    )
  }

  @Test
  fun `stop plus direction`() = runTest {
    val intent = parser.parse("성북구청에서 강남 방향 버스 찾아줘.")
    assertEquals(
        AssistantIntent.BusArrival(stopName = "성북구청", routeNumber = null, direction = "강남"),
        intent,
    )
  }

  @Test
  fun `destination only`() = runTest {
    val intent = parser.parse("강남역 가는 버스 언제 와?")
    assertEquals(AssistantIntent.BusArrival(destination = "강남역"), intent)
  }

  @Test
  fun `stop name without route or direction needs clarification`() = runTest {
    val intent = parser.parse("성북구청 정류장 버스 언제 와?")
    assert(intent is AssistantIntent.NeedsClarification)
  }

  @Test
  fun `unrelated sentence is unrecognized`() = runTest {
    val intent = parser.parse("오늘 날씨 어때?")
    assertEquals(AssistantIntent.Unrecognized, intent)
  }

  @Test
  fun `subway station plus direction with unrelated exit number noise`() = runTest {
    val intent = parser.parse("보문역 6번출구로 가는 중인데 창신 방향으로 가는 열차 언제 와?")
    assertEquals(AssistantIntent.SubwayArrival(stationName = "보문", direction = "창신"), intent)
  }

  @Test
  fun `subway station without direction needs clarification`() = runTest {
    val intent = parser.parse("보문역 지하철 언제 와?")
    assert(intent is AssistantIntent.NeedsClarification)
  }

  @Test
  fun `two stations mentioned is a route query even without direction`() = runTest {
    val intent = parser.parse("보문역에서 신림역 갈거야")
    assertEquals(
        AssistantIntent.SubwayRoute(originStationName = "보문", destinationStationName = "신림"),
        intent,
    )
  }

  @Test
  fun `single destination with movement intent uses GPS instead of asking for origin`() = runTest {
    val intent = parser.parse("집에서 나왔어 그리고 청량리역으로 가고 싶어")
    assertEquals(AssistantIntent.DestinationRoute(destinationName = "청량리역"), intent)
  }

  @Test
  fun `two stations with different wording is still a route query`() = runTest {
    // 정확한 어미("갈거야" 등)가 아니라 "역"이 서로 다르게 2번 언급되기만 하면 매칭돼야 한다 —
    // 실제 발화는 표현이 다양해서 특정 문구로 고정하면 놓치는 경우가 많았다.
    val intent = parser.parse("보문역에서 신림역까지 어떻게 가?")
    assertEquals(
        AssistantIntent.SubwayRoute(originStationName = "보문", destinationStationName = "신림"),
        intent,
    )
  }
}
