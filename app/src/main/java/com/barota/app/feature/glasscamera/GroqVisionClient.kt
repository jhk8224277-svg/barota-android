package com.barota.app.feature.glasscamera

import android.util.Base64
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
 * Groq의 비전 지원 모델(Llama 4 Scout)로 사진을 설명받는다. [com.barota.app.feature.assistant.GroqApiClient]와
 * 같은 OpenAI 호환 Chat Completions 엔드포인트를 쓰되, content가 텍스트+이미지 배열이라는 점만 다르다.
 */
class GroqVisionClient(
    private val apiKey: String,
    private val model: String = "qwen/qwen3.6-27b",
) : VisionClient {

  private val client =
      OkHttpClient.Builder()
          .connectTimeout(10, TimeUnit.SECONDS)
          .readTimeout(20, TimeUnit.SECONDS)
          .build()
  private val json = Json { ignoreUnknownKeys = true }

  override suspend fun describeImage(jpegBytes: ByteArray, instruction: String): Result<String> =
      withContext(Dispatchers.IO) {
        runCatching {
          val base64Image = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
          val requestBody =
              json.encodeToString(
                  ChatCompletionRequest.serializer(),
                  ChatCompletionRequest(
                      model = model,
                      maxTokens = 300,
                      reasoningEffort = "none",
                      messages =
                          listOf(
                              ChatMessage(
                                  role = "user",
                                  content =
                                      listOf(
                                          ContentPart(type = "text", text = instruction),
                                          ContentPart(
                                              type = "image_url",
                                              imageUrl = ImageUrl(url = "data:image/jpeg;base64,$base64Image"),
                                          ),
                                      ),
                              ),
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
            if (!resp.isSuccessful) error("Groq Vision API HTTP ${resp.code}: ${resp.body?.string()}")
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
      // qwen3.6은 추론 모델이라 기본으로 <think> 사고 과정을 길게 뱉는다 — 음성 안내에는
      // 바로 답만 필요하므로 꺼둔다.
      @SerialName("reasoning_effort") val reasoningEffort: String,
      val messages: List<ChatMessage>,
  )

  @Serializable private data class ChatMessage(val role: String, val content: List<ContentPart>)

  @Serializable
  private data class ContentPart(
      val type: String,
      val text: String? = null,
      @SerialName("image_url") val imageUrl: ImageUrl? = null,
  )

  @Serializable private data class ImageUrl(val url: String)

  @Serializable private data class ChatCompletionResponse(val choices: List<Choice> = emptyList())

  @Serializable private data class Choice(val message: ResponseMessage? = null)

  @Serializable private data class ResponseMessage(val content: String? = null)
}
