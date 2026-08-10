package com.barota.app.feature.assistant

import com.barota.app.core.model.AssistantIntent

/** 발화 텍스트를 구조화된 [AssistantIntent]로 변환한다. */
interface IntentParser {
  suspend fun parse(utterance: String): AssistantIntent
}
