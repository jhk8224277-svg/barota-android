package com.barota.app.feature.permissions

import android.Manifest
import android.os.Build

/** 앱이 실제로 쓰기 위해 런타임에 동의받아야 하는 권한 목록. */
object RequiredPermissions {
  val all: Array<String> =
      buildList {
            add(Manifest.permission.RECORD_AUDIO)
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
              add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            // 웨이크워드 상시 대기 포그라운드 서비스 알림 표시용(API 33+에선 없으면 알림이 조용히 안 뜸).
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
              add(Manifest.permission.POST_NOTIFICATIONS)
            }
          }
          .toTypedArray()
}
