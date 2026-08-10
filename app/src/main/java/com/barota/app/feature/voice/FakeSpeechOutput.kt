package com.barota.app.feature.voice

/** 실제로 소리를 내지 않고 마지막으로 말한 텍스트만 기록한다 (테스트/디버그 화면용). */
class FakeSpeechOutput : SpeechOutput {
  var lastSpoken: String? = null
    private set

  override suspend fun speak(text: String) {
    lastSpoken = text
  }
}
