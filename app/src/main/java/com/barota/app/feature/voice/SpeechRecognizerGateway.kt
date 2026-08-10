package com.barota.app.feature.voice

/** 오디오(안경 또는 폰 마이크)를 텍스트로 변환한다. Real 구현은 Android SpeechRecognizer 등을 사용. */
interface SpeechRecognizerGateway {
  suspend fun listenOnce(): Result<String>
}
