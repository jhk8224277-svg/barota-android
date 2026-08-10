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
 * Groq(console.groq.com) 무료 API를 호출하는 [LlmClient] 구현.
 * Gemini는 계정 quota가 0으로 막혀있고 Claude API는 크레딧이 없어서(2026-08-07), 카드 등록
 * 없이 즉시 무료로 쓸 수 있는 Groq(오픈소스 Llama 모델 호스팅)로 전환했다.
 * OpenAI 호환 Chat Completions 형식을 그대로 쓴다.
 */
class GroqApiClient(
    private val apiKey: String,
    private val model: String = "llama-3.3-70b-versatile",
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
                  ChatCompletionRequest.serializer(),
                  ChatCompletionRequest(
                      model = model,
                      maxTokens = 300,
                      messages =
                          listOf(
                              ChatMessage(role = "system", content = systemPrompt),
                              ChatMessage(role = "user", content = userMessage),
                          ),
                  ),
              )

          val request =
              Request.Builder()
                  .url("https://api.groq.com/openai/v1/chat/completions")
                  .addHeader("Authorization", "Bearer $apiKey")
                  .addHeader("content-type", "application/json")
                  .post(requestBody.toRequestBody("application/json".toMediaType()))
                  .build()

          client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) error("Groq API HTTP ${resp.code}: ${resp.body?.string()}")
            val body = resp.body?.string() ?: error("빈 응답")
            val parsed = json.decodeFromString(ChatCompletionResponse.serializer(), body)
            parsed.choices.firstOrNull()?.message?.content ?: error("응답에 텍스트 없음")
          }
        }
      }

  @Serializable
  private data class ChatCompletionRequest(
      val model: String,
      @SerialName("max_tokens") val maxTokens: Int,
      val messages: List<ChatMessage>,
  )

  @Serializable private data class ChatMessage(val role: String, val content: String)

  @Serializable private data class ChatCompletionResponse(val choices: List<Choice> = emptyList())

  @Serializable private data class Choice(val message: ChatMessage? = null)
}
