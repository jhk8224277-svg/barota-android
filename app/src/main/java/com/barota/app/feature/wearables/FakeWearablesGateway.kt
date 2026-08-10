package com.barota.app.feature.wearables

import com.barota.app.core.model.WearablesConnectionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** 실기기 없이 UI/오케스트레이터를 개발·테스트하기 위한 가짜 연결. 항상 즉시 연결 성공한다. */
class FakeWearablesGateway : WearablesGateway {
  private val _connectionState =
      MutableStateFlow<WearablesConnectionState>(WearablesConnectionState.Disconnected)
  override val connectionState: StateFlow<WearablesConnectionState> = _connectionState

  override suspend fun connect() {
    _connectionState.value = WearablesConnectionState.Connecting
    _connectionState.value = WearablesConnectionState.Connected(deviceName = "Fake Ray-Ban Meta")
  }

  override suspend fun disconnect() {
    _connectionState.value = WearablesConnectionState.Disconnected
  }
}
