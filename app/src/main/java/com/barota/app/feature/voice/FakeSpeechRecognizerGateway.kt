package com.barota.app.feature.voice

/** 실제 마이크 대신 미리 정해둔 문장을 반환한다 (텍스트 입력 UI로 대체 가능). */
class FakeSpeechRecognizerGateway(private val fixedUtterance: String) : SpeechRecognizerGateway {
  override suspend fun listenOnce(): Result<String> = Result.success(fixedUtterance)
}
