package com.barota.app.feature.assistant

/** 실제 API 호출 없이 고정 응답(또는 실패)을 주는 테스트용 구현. */
class FakeLlmClient(private val response: Result<String>) : LlmClient {
  override suspend fun complete(systemPrompt: String, userMessage: String): Result<String> = response
}
