package com.barota.app.feature.assistant

import com.barota.app.core.model.AssistantIntent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class LlmIntentParserTest {

  private val fallback = RuleBasedIntentParser()

  @Test
  fun `parses well-formed JSON response`() = runTest {
    val client =
        FakeLlmClient(
            Result.success(
                """{"intent":"BUS_ARRIVAL","stopName":"성북구청","routeNumber":"142","direction":"강남","destination":null}""",
            ),
        )
    val parser = LlmIntentParser(client, fallback)

    val intent = parser.parse("아무 발화나")

    assertEquals(
        AssistantIntent.BusArrival(stopName = "성북구청", routeNumber = "142", direction = "강남"),
        intent,
    )
  }

  @Test
  fun `strips markdown code fence before parsing`() = runTest {
    val client =
        FakeLlmClient(Result.success("```json\n{\"intent\":\"UNRECOGNIZED\"}\n```"))
    val parser = LlmIntentParser(client, fallback)

    val intent = parser.parse("아무 발화나")

    assertEquals(AssistantIntent.Unrecognized, intent)
  }

  @Test
  fun `falls back to rule-based parser when the network call fails`() = runTest {
    val client = FakeLlmClient(Result.failure(IllegalStateException("network down")))
    val parser = LlmIntentParser(client, fallback)

    val intent = parser.parse("성북구청 정류장 142번 언제 와?")

    assertEquals(
        AssistantIntent.BusArrival(stopName = "성북구청", routeNumber = "142", direction = null),
        intent,
    )
  }

  @Test
  fun `parses subway JSON response`() = runTest {
    val client =
        FakeLlmClient(
            Result.success("""{"intent":"SUBWAY_ARRIVAL","stationName":"보문","direction":"창신"}"""),
        )
    val parser = LlmIntentParser(client, fallback)

    val intent = parser.parse("보문역 6번출구로 가는 중인데 창신 방향으로 가는 열차 언제 와?")

    assertEquals(AssistantIntent.SubwayArrival(stationName = "보문", direction = "창신"), intent)
  }

  @Test
  fun `falls back to rule-based parser when the response is not valid JSON`() = runTest {
    val client = FakeLlmClient(Result.success("죄송해요, 다시 말씀해 주시겠어요?"))
    val parser = LlmIntentParser(client, fallback)

    val intent = parser.parse("강남역 가는 버스 언제 와?")

    assertEquals(AssistantIntent.BusArrival(destination = "강남역"), intent)
  }
}
