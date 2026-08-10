package com.barota.app.feature.assistant

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

/**
 * Google Gemini API(무료 티어)를 직접 호출하는 [LlmClient] 구현.
 * Google AI Studio(aistudio.google.com/apikey)에서 카드 등록 없이 발급받은 키를 사용한다 —
 * local.properties(gemini_api_key) 참고. 무료 티어라 입력이 모델 개선에 쓰일 수 있으니
 * 민감 정보(사용자 발화)는 정류장/노선 질의 수준이라는 걸 감안해 채택.
 */
class GeminiApiClient(
    private val apiKey: String,
    // gemini-2.5-flash/-lite는 신규 프로젝트에 더 이상 제공되지 않음(404) — 2.0-flash 계열 사용.
    private val model: String = "gemini-2.0-flash",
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
                  GenerateContentRequest.serializer(),
                  GenerateContentRequest(
                      systemInstruction = SystemInstruction(parts = listOf(Part(text = systemPrompt))),
                      contents = listOf(Content(role = "user", parts = listOf(Part(text = userMessage)))),
                      generationConfig = GenerationConfig(maxOutputTokens = 300),
                  ),
              )

          val url =
              "https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent"
                  .toHttpUrl()
                  .newBuilder()
                  .addQueryParameter("key", apiKey)
                  .build()

          val request =
              Request.Builder()
                  .url(url)
                  .post(requestBody.toRequestBody("application/json".toMediaType()))
                  .build()

          client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) error("Gemini API HTTP ${resp.code}: ${resp.body?.string()}")
            val body = resp.body?.string() ?: error("빈 응답")
            val parsed = json.decodeFromString(GenerateContentResponse.serializer(), body)
            parsed.candidates.firstOrNull()?.content?.parts?.firstOrNull()?.text ?: error("응답에 텍스트 없음")
          }
        }
      }

  @Serializable
  private data class GenerateContentRequest(
      val systemInstruction: SystemInstruction,
      val contents: List<Content>,
      val generationConfig: GenerationConfig,
  )

  @Serializable private data class SystemInstruction(val parts: List<Part>)

  @Serializable private data class Content(val role: String, val parts: List<Part>)

  @Serializable private data class Part(val text: String)

  @Serializable private data class GenerationConfig(val maxOutputTokens: Int)

  @Serializable private data class GenerateContentResponse(val candidates: List<Candidate> = emptyList())

  @Serializable private data class Candidate(val content: ContentResponse? = null)

  @Serializable private data class ContentResponse(val parts: List<Part> = emptyList())
}
