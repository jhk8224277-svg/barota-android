package com.barota.app.feature.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Android 기본 [TextToSpeech]를 사용하는 실제 구현.
 *
 * 안경 스피커로 출력하려면 3단계(Bluetooth SCO/A2DP 라우팅)가 먼저 붙어야 한다 — 이 클래스는
 * "현재 활성 출력 장치"로 재생할 뿐 라우팅 자체는 담당하지 않는다.
 * 실행 검증은 실기기가 있어야 가능하다 (JVM 단위테스트 불가) — NOTES.md 참고.
 */
class AndroidTextToSpeechOutput(context: Context) : SpeechOutput {

  private val readyDeferred = CompletableDeferred<Unit>()

  // TextToSpeech의 초기화 콜백은 생성자가 반환된 뒤(비동기)에만 호출되므로, 콜백 안에서
  // tts를 참조해도 그 시점엔 이미 아래 대입이 끝나 있다 — 표준적인 안전한 패턴이다.
  private val tts: TextToSpeech =
      TextToSpeech(context) { status ->
        Log.d("Barota", "TTS onInit status=$status")
        if (status == TextToSpeech.SUCCESS) {
          val langResult = tts.setLanguage(Locale.KOREAN)
          Log.d("Barota", "TTS setLanguage(KOREAN) result=$langResult")
        }
        readyDeferred.complete(Unit)
      }

  override suspend fun speak(text: String) {
    Log.d("Barota", "speak() called, waiting for TTS ready: $text")
    readyDeferred.await()
    Log.d("Barota", "TTS ready, calling tts.speak()")
    suspendCancellableCoroutine { continuation ->
      val utteranceId = UUID.randomUUID().toString()
      tts.setOnUtteranceProgressListener(
          object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
              Log.d("Barota", "TTS onStart $utteranceId")
            }

            override fun onDone(utteranceId: String?) {
              Log.d("Barota", "TTS onDone $utteranceId")
              if (continuation.isActive) continuation.resume(Unit) { _, _, _ -> }
            }

            @Deprecated("Deprecated in Java, still the only pre-API21 callback")
            override fun onError(utteranceId: String?) {
              Log.d("Barota", "TTS onError $utteranceId")
              if (continuation.isActive) continuation.resume(Unit) { _, _, _ -> }
            }
          },
      )
      val speakResult = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
      Log.d("Barota", "tts.speak() returned=$speakResult utteranceId=$utteranceId")
      continuation.invokeOnCancellation { tts.stop() }
    }
  }

  fun shutdown() {
    tts.shutdown()
  }
}
