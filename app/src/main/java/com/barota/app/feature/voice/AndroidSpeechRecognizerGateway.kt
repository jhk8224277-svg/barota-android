package com.barota.app.feature.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * Android 기본 [SpeechRecognizer]를 사용하는 실제 구현.
 *
 * 주의:
 * - [SpeechRecognizer]는 메인 스레드에서 생성/호출해야 한다 — [context]는 Activity의 메인 스레드에서 주입할 것.
 * - `RECORD_AUDIO` 권한이 먼저 허용돼 있어야 한다 (AndroidManifest에는 선언돼 있으나 런타임 권한 요청은 UI 쪽에서 처리 필요).
 * - 안경 마이크로 캡처하려면 3단계(Bluetooth SCO 라우팅)가 먼저 붙어야 안경 오디오가 입력으로 잡힌다 —
 *   이 클래스 자체는 라우팅과 무관하게 "현재 활성 입력 장치"의 오디오를 사용한다.
 * - 실행 검증은 실기기가 있어야 가능하다 (JVM 단위테스트 불가) — NOTES.md 참고.
 *
 * 웨이크워드 루프처럼 [listenOnce]를 짧은 간격으로 계속 호출하면 시스템이 세션마다 "띠링" 알림음을
 * 울려서 상시 대기 중엔 거슬린다. 공식으로 끄는 옵션이 없어서, 그 알림음이 나가는 시스템 스트림을
 * 듣는 동안만 음소거했다가 끝나면 원래 상태로 되돌리는 방식으로 없앤다.
 */
class AndroidSpeechRecognizerGateway(private val context: Context) : SpeechRecognizerGateway {

  private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

  override suspend fun listenOnce(): Result<String> =
      suspendCancellableCoroutine { continuation ->
        Log.d("Barota", "listenOnce() start, isRecognitionAvailable=${SpeechRecognizer.isRecognitionAvailable(context)}")
        val recognizer = SpeechRecognizer.createSpeechRecognizer(context)
        Log.d("Barota", "recognizer created: $recognizer")
        val intent =
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
              putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
              putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
              putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
              // 기본 침묵 판정이 너무 짧아서 "바로타야 [요청]"을 한 문장으로 말해도 중간 숨쉬는
              // 타이밍에 끊겨 두 세션으로 쪼개지는 문제가 있었다(웨이크워드만 인식되고 뒤 요청은
              // 별도 세션이라 버려짐). 침묵 허용 시간을 늘려서 한 세션에 온전히 담기게 한다.
              putExtra("android.speech.extra.SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS", 2500)
              putExtra("android.speech.extra.SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS", 2500)
              putExtra("android.speech.extra.SPEECH_INPUT_MINIMUM_LENGTH_MILLIS", 15000)
            }

        // MODE_IN_COMMUNICATION으로 바꿔서 민감도를 올려보려 했으나, 안경 Bluetooth SCO
        // 라우팅(WearablesGateway)과 오디오 모드를 동시에 건드리면서 오히려 인식이 잘 안 되고
        // "삐삐"거림도 안 없어지는 부작용이 있어 되돌렸다 — 알림음 음소거만 남긴다.
        val muteRestore = muteSystemSounds()

        fun finish(result: Result<String>) {
          muteRestore()
          if (continuation.isActive) continuation.resume(result) { _, _, _ -> }
          recognizer.destroy()
        }

        recognizer.setRecognitionListener(
            object : RecognitionListener {
              override fun onResults(results: Bundle) {
                val text = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                Log.d("Barota", "onResults: $text")
                finish(if (text != null) Result.success(text) else Result.failure(IllegalStateException("인식 결과 없음")))
              }

              override fun onError(error: Int) {
                Log.d("Barota", "onError: $error")
                finish(Result.failure(IllegalStateException("SpeechRecognizer error code=$error")))
              }

              override fun onReadyForSpeech(params: Bundle?) {
                Log.d("Barota", "onReadyForSpeech")
              }
              override fun onBeginningOfSpeech() {
                Log.d("Barota", "onBeginningOfSpeech")
              }
              override fun onRmsChanged(rmsdB: Float) {}
              override fun onBufferReceived(buffer: ByteArray?) {}
              override fun onEndOfSpeech() {
                Log.d("Barota", "onEndOfSpeech")
              }
              override fun onPartialResults(partialResults: Bundle?) {}
              override fun onEvent(eventType: Int, params: Bundle?) {}
            },
        )

        continuation.invokeOnCancellation {
          muteRestore()
          recognizer.destroy()
        }
        recognizer.startListening(intent)
        Log.d("Barota", "startListening() called")
      }

  /** 인식 시작/종료 알림음이 나가는 스트림들을 음소거하고, 되돌리는 함수를 반환한다. */
  private fun muteSystemSounds(): () -> Unit {
    // SYSTEM/NOTIFICATION만 음소거해선 안 없어졌다 — 안경에 Bluetooth SCO로 연결된 상태에서는
    // 인식 시작/종료 알림음이 STREAM_MUSIC으로 나가는 경우가 있어서 추가한다.
    val streams = intArrayOf(AudioManager.STREAM_SYSTEM, AudioManager.STREAM_NOTIFICATION, AudioManager.STREAM_MUSIC)
    val wasMuted = streams.map { runCatching { audioManager.isStreamMute(it) }.getOrDefault(false) }
    streams.forEach { runCatching { audioManager.adjustStreamVolume(it, AudioManager.ADJUST_MUTE, 0) } }
    return {
      streams.forEachIndexed { index, stream ->
        if (!wasMuted[index]) {
          runCatching { audioManager.adjustStreamVolume(stream, AudioManager.ADJUST_UNMUTE, 0) }
        }
      }
    }
  }
}
