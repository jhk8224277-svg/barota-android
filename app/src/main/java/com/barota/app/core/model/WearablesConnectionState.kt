package com.barota.app.core.model

/** [com.barota.app.feature.wearables.WearablesGateway]의 연결 상태. */
sealed interface WearablesConnectionState {
  data object Disconnected : WearablesConnectionState
  data object Connecting : WearablesConnectionState
  data class Connected(val deviceName: String) : WearablesConnectionState
  data class Error(val message: String) : WearablesConnectionState
}

/** DEVELOPMENT_PLAN.md 6단계 상태 머신. [com.barota.app.feature.assistant.AssistantOrchestrator]가 관리한다. */
sealed interface AssistantState {
  data object Idle : AssistantState
  data object Listening : AssistantState
  data object Transcribing : AssistantState
  data object Understanding : AssistantState
  data object Fetching : AssistantState
  data class Speaking(val message: String) : AssistantState
  data class Error(val message: String) : AssistantState
}
