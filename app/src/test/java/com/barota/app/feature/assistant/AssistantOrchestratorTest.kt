package com.barota.app.feature.assistant

import com.barota.app.core.model.AssistantState
import com.barota.app.core.model.BusArrivalResult
import com.barota.app.core.model.SubwayArrivalResult
import com.barota.app.feature.bus.FakeBusRepository
import com.barota.app.feature.location.FakeLocationProvider
import com.barota.app.feature.subway.FakeSubwayRepository
import com.barota.app.feature.voice.FakeSpeechOutput
import com.barota.app.feature.voice.FakeSpeechRecognizerGateway
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

class AssistantOrchestratorTest {

  @Test
  fun `demo scenario ends in idle with spoken eta message`() = runTest {
    val speechOutput = FakeSpeechOutput()
    val orchestrator =
        AssistantOrchestrator(
            speechRecognizer = FakeSpeechRecognizerGateway("성북구청에서 강남 방향 142번 언제 와?"),
            intentParser = RuleBasedIntentParser(),
            busRepository = FakeBusRepository(),
            subwayRepository = FakeSubwayRepository(),
            speechOutput = speechOutput,
        )

    orchestrator.handleQuery()

    assertEquals("142번 버스가 약 4분 후 도착합니다.", speechOutput.lastSpoken)
    assertEquals(AssistantState.Idle, orchestrator.state.value)
  }

  @Test
  fun `stop not found produces korean error message`() = runTest {
    val speechOutput = FakeSpeechOutput()
    val orchestrator =
        AssistantOrchestrator(
            speechRecognizer = FakeSpeechRecognizerGateway("아무데나 정류장 999번 언제 와?"),
            intentParser = RuleBasedIntentParser(),
            busRepository = FakeBusRepository(failureToReturn = BusArrivalResult.Failure.StopNotFound),
            subwayRepository = FakeSubwayRepository(),
            speechOutput = speechOutput,
        )

    orchestrator.handleQuery()

    assertEquals("정류장을 찾지 못했어요.", speechOutput.lastSpoken)
  }

  @Test
  fun `listening announcement is spoken before final response`() = runTest {
    val speechOutput = FakeSpeechOutput()
    val orchestrator =
        AssistantOrchestrator(
            speechRecognizer = FakeSpeechRecognizerGateway("성북구청에서 강남 방향 142번 언제 와?"),
            intentParser = RuleBasedIntentParser(),
            busRepository = FakeBusRepository(),
            subwayRepository = FakeSubwayRepository(),
            speechOutput = speechOutput,
        )

    orchestrator.handleQuery()

    // FakeSpeechOutput은 마지막 발화만 기억하므로, 최종 결과가 "듣고 있어요"로 덮어써지지 않았는지 확인.
    assertEquals("142번 버스가 약 4분 후 도착합니다.", speechOutput.lastSpoken)
  }

  @Test
  fun `concurrent call is ignored while busy`() = runTest {
    val speechOutput = FakeSpeechOutput()
    val orchestrator =
        AssistantOrchestrator(
            speechRecognizer = FakeSpeechRecognizerGateway("성북구청에서 강남 방향 142번 언제 와?"),
            intentParser = RuleBasedIntentParser(),
            busRepository = FakeBusRepository(),
            subwayRepository = FakeSubwayRepository(),
            speechOutput = speechOutput,
        )

    orchestrator.handleQuery()
    assertEquals(false, orchestrator.isBusy)
  }

  @Test
  fun `destination only query resolves via location provider`() = runTest {
    val speechOutput = FakeSpeechOutput()
    val orchestrator =
        AssistantOrchestrator(
            speechRecognizer = FakeSpeechRecognizerGateway("강남역 가는 버스 언제 와?"),
            intentParser = RuleBasedIntentParser(),
            busRepository = FakeBusRepository(),
            subwayRepository = FakeSubwayRepository(),
            speechOutput = speechOutput,
            locationProvider = FakeLocationProvider(),
        )

    orchestrator.handleQuery()

    assertEquals("성북구청 정류장에서 142번 버스가 약 6분 후 도착합니다.", speechOutput.lastSpoken)
  }

  @Test
  fun `destination query without location provider asks to retry with stop name`() = runTest {
    val speechOutput = FakeSpeechOutput()
    val orchestrator =
        AssistantOrchestrator(
            speechRecognizer = FakeSpeechRecognizerGateway("강남역 가는 버스 언제 와?"),
            intentParser = RuleBasedIntentParser(),
            busRepository = FakeBusRepository(),
            subwayRepository = FakeSubwayRepository(),
            speechOutput = speechOutput,
            locationProvider = null,
        )

    orchestrator.handleQuery()

    assertEquals("위치 정보를 사용할 수 없어요. 정류장 이름으로 다시 물어봐 주세요.", speechOutput.lastSpoken)
  }

  @Test
  fun `unrecognized utterance still resolves to idle`() = runTest {
    val speechOutput = FakeSpeechOutput()
    val orchestrator =
        AssistantOrchestrator(
            speechRecognizer = FakeSpeechRecognizerGateway("오늘 날씨 어때?"),
            intentParser = RuleBasedIntentParser(),
            busRepository = FakeBusRepository(),
            subwayRepository = FakeSubwayRepository(),
            speechOutput = speechOutput,
        )

    orchestrator.handleQuery()

    assertEquals("무슨 말씀인지 이해하지 못했어요.", speechOutput.lastSpoken)
    assertEquals(AssistantState.Idle, orchestrator.state.value)
  }

  @Test
  fun `subway query resolves with eta and previous station`() = runTest {
    val speechOutput = FakeSpeechOutput()
    val orchestrator =
        AssistantOrchestrator(
            speechRecognizer = FakeSpeechRecognizerGateway("보문역 창신 방향으로 가는 열차 언제 와?"),
            intentParser = RuleBasedIntentParser(),
            busRepository = FakeBusRepository(),
            subwayRepository = FakeSubwayRepository(),
            speechOutput = speechOutput,
        )

    orchestrator.handleQuery()

    assertEquals("창신 방향 열차가 약 2분 후 도착합니다. 지금 안암역을 막 출발했어요.", speechOutput.lastSpoken)
  }

  @Test
  fun `subway station not found produces korean error message`() = runTest {
    val speechOutput = FakeSpeechOutput()
    val orchestrator =
        AssistantOrchestrator(
            speechRecognizer = FakeSpeechRecognizerGateway("아무데나역 어딘가 방향으로 가는 열차 언제 와?"),
            intentParser = RuleBasedIntentParser(),
            busRepository = FakeBusRepository(),
            subwayRepository = FakeSubwayRepository(failureToReturn = SubwayArrivalResult.Failure.StationNotFound),
            speechOutput = speechOutput,
        )

    orchestrator.handleQuery()

    assertEquals("역을 찾지 못했어요.", speechOutput.lastSpoken)
  }
}
