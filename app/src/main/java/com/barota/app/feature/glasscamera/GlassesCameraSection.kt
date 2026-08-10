package com.barota.app.feature.glasscamera

import android.app.Activity
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.meta.wearable.dat.core.Wearables
import com.meta.wearable.dat.core.types.Permission
import com.meta.wearable.dat.core.types.PermissionStatus
import com.meta.wearable.dat.core.types.RegistrationState
import kotlin.coroutines.resume
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 안경 카메라(DAT SDK) 파이프라인을 눈으로 확인하기 위한 수동 테스트 섹션. 등록·세션·스트림·촬영
 * 로직 자체는 [GlassesCameraController](프로세스 전체 싱글턴)에 있고, 이 화면은 그 컨트롤러를
 * 그대로 호출한다 — 웨이크워드로 트리거되는 백그라운드 촬영과 세션/카메라 인스턴스를 공유해야
 * SDK 쪽 상태가 꼬이지 않는다.
 */
@Composable
fun GlassesCameraSection(onPhotoCaptured: suspend (ByteArray) -> Unit) {
  val context = LocalContext.current
  val activity = context as? Activity
  val scope = rememberCoroutineScope()
  val controller = remember { GlassesCameraController.getInstance(context) }

  var statusText by remember { mutableStateOf("초기화 안 됨") }
  var isBusy by remember { mutableStateOf(false) }
  val registrationState by controller.registrationState.collectAsState()

  var permissionContinuation by remember {
    mutableStateOf<CancellableContinuation<PermissionStatus>?>(null)
  }
  val permissionMutex = remember { Mutex() }
  val permissionLauncher =
      rememberLauncherForActivityResult(Wearables.RequestPermissionContract()) { result ->
        permissionContinuation?.resume(result.getOrDefault(PermissionStatus.Denied))
        permissionContinuation = null
      }

  suspend fun requestCameraPermission(): PermissionStatus =
      permissionMutex.withLock {
        suspendCancellableCoroutine { continuation ->
          permissionContinuation = continuation
          continuation.invokeOnCancellation { permissionContinuation = null }
          permissionLauncher.launch(Permission.CAMERA)
        }
      }

  LaunchedEffect(registrationState) { statusText = "등록 상태: $registrationState" }

  Column(modifier = Modifier.fillMaxWidth().padding(top = 16.dp)) {
    Text("카메라 인식 실험 (DAT SDK)", style = MaterialTheme.typography.titleMedium)
    Text(statusText, style = MaterialTheme.typography.bodySmall)

    Row(modifier = Modifier.padding(top = 8.dp)) {
      OutlinedButton(onClick = { activity?.let(controller::startRegistration) }) { Text("안경 앱 등록") }
      Spacer(modifier = Modifier.width(8.dp))
      OutlinedButton(
          enabled = !isBusy && registrationState == RegistrationState.REGISTERED,
          onClick = {
            isBusy = true
            scope.launch {
              // 최초 1회 카메라 권한 승인은 Activity의 다이얼로그가 있어야만 가능하다 — 컨트롤러의
              // capturePhoto()는 이미 승인된 이후에만 Activity 없이 재사용 가능.
              val permission =
                  Wearables.checkPermissionStatus(Permission.CAMERA).getOrNull()
                      ?: PermissionStatus.Denied
              val granted =
                  if (permission == PermissionStatus.Granted) true
                  else requestCameraPermission() == PermissionStatus.Granted
              statusText =
                  if (!granted) "카메라 권한이 필요해요."
                  else "촬영 중..."
              if (granted) {
                controller
                    .capturePhoto()
                    .onSuccess { jpegBytes ->
                      statusText = "촬영 완료(${jpegBytes.size} bytes), 분석 요청 중..."
                      runCatching { onPhotoCaptured(jpegBytes) }
                          .onFailure { e -> statusText = "분석 실패: ${e.message}" }
                      statusText = "완료"
                    }
                    .onFailure { e ->
                      Log.e("Barota", "촬영 실패: ${e.message}")
                      statusText = "촬영 실패: ${e.message}"
                    }
              }
              isBusy = false
            }
          },
      ) {
        Text(if (isBusy) "처리 중..." else "지금 보이는 거 설명해줘")
      }
    }
  }
}
