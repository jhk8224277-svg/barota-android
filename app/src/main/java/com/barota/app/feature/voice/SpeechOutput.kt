package com.barota.app.feature.voice

/** 텍스트를 음성으로 출력한다(폰 스피커 또는 안경 스피커). Real 구현은 Android TextToSpeech. */
interface SpeechOutput {
  suspend fun speak(text: String)
}
