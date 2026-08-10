package com.barota.app.feature.wearables

import com.barota.app.core.model.WearablesConnectionState
import kotlinx.coroutines.flow.StateFlow

/**
 * 안경(Ray-Ban Meta) 연결 상태와 오디오 라우팅을 관리하는 게이트웨이.
 * Real 구현(3단계 스파이크 대상)은 표준 Android Bluetooth SCO를 사용한다 —
 * DAT_LIMITATIONS.md 참고, 카메라 등 DAT 전용 기능은 이 인터페이스 범위 밖.
 */
interface WearablesGateway {
  val connectionState: StateFlow<WearablesConnectionState>

  suspend fun connect()
  suspend fun disconnect()
}
