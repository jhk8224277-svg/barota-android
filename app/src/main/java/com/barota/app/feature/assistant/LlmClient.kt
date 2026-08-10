package com.barota.app.feature.assistant

/** 시스템 프롬프트 + 사용자 발화를 LLM에 보내고 텍스트 응답을 받는다. */
interface LlmClient {
  suspend fun complete(systemPrompt: String, userMessage: String): Result<String>
}
