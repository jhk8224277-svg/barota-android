package com.barota.app.feature.assistant

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Anthropic Messages API를 직접 호출하는 [LlmClient] 구현.
 * 공식 Java/Kotlin SDK 없이 OkHttp로 직접 호출한다 (이미 프로젝트 의존성에 있어 추가 라이브러리 불필요).
 * 실행 검증은 CLAUDE_API_KEY가 유효해야 가능하다 — local.properties(claude_api_key) 참고.
 */
class ClaudeApiClient(
    private val apiKey: String,
    private val model: String = "claude-3-5-haiku-20241022",
) : LlmClient {

  private val client =
      OkHttpClient.Builder()
          .connectTimeout(10, TimeUnit.SECONDS)
          .readTimeout(15, TimeUnit.SECONDS)
          .build()
  private val json = Json { ignoreUnknownKeys = true }

  override suspend fun complete(systemPrompt: String, userMessage: String): Result<String> =
      withContext(Dispatchers.IO) {
        runCatching {
          val requestBody =
              json.encodeToString(
                  MessagesRequest.serializer(),
                  MessagesRequest(
                      model = model,
                      maxTokens = 300,
                      system = systemPrompt,
                      messages = listOf(Message(role = "user", content = userMessage)),
                  ),
              )

          val request =
              Request.Builder()
                  .url("https://api.anthropic.com/v1/messages")
                  .addHeader("x-api-key", apiKey)
                  .addHeader("anthropic-version", "2023-06-01")
                  .addHeader("content-type", "application/json")
                  .post(requestBody.toRequestBody("application/json".toMediaType()))
                  .build()

          client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) error("Claude API HTTP ${resp.code}")
            val body = resp.body?.string() ?: error("빈 응답")
            val parsed = json.decodeFromString(MessagesResponse.serializer(), body)
            parsed.content.firstOrNull()?.text ?: error("응답에 텍스트 없음")
          }
        }
      }

  @Serializable
  private data class MessagesRequest(
      val model: String,
      @SerialName("max_tokens") val maxTokens: Int,
      val system: String,
      val messages: List<Message>,
  )

  @Serializable private data class Message(val role: String, val content: String)

  @Serializable private data class MessagesResponse(val content: List<ContentBlock> = emptyList())

  @Serializable private data class ContentBlock(val text: String? = null)
}
