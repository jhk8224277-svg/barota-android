package com.barota.app.feature.location

import android.annotation.SuppressLint
import android.content.Context
import com.barota.app.core.model.GeoPoint
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * FusedLocationProviderClient를 사용하는 실제 구현.
 *
 * 주의:
 * - `ACCESS_FINE_LOCATION` 런타임 권한이 먼저 허용돼 있어야 한다 (AndroidManifest에는
 *   선언돼 있으나 실제 요청은 UI 쪽에서 처리 — feature.permissions 참고).
 * - 마지막으로 알려진 위치(getCurrentLocation)가 없으면 실패로 처리한다 — 안경 사용 시나리오는
 *   보통 실외이고 최근 위치가 있을 가능성이 높아 우선 이 방식으로 구현했다.
 * - 실행 검증은 실기기가 있어야 가능하다 (JVM 단위테스트 불가) — NOTES.md 참고.
 */
class AndroidLocationProvider(private val context: Context) : LocationProvider {

  private val client = LocationServices.getFusedLocationProviderClient(context)

  @SuppressLint("MissingPermission") // 호출측(UI)에서 권한 허용을 보장한 뒤에만 사용
  override suspend fun getCurrentLocation(): Result<GeoPoint> =
      suspendCancellableCoroutine { continuation ->
        val cancellationSignal = com.google.android.gms.tasks.CancellationTokenSource()
        client
            .getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, cancellationSignal.token)
            .addOnSuccessListener { location ->
              val result =
                  if (location != null) {
                    Result.success(GeoPoint(latitude = location.latitude, longitude = location.longitude))
                  } else {
                    Result.failure(IllegalStateException("위치를 가져오지 못했습니다"))
                  }
              if (continuation.isActive) continuation.resume(result) { _, _, _ -> }
            }
            .addOnFailureListener { e ->
              if (continuation.isActive) continuation.resume(Result.failure(e)) { _, _, _ -> }
            }
        continuation.invokeOnCancellation { cancellationSignal.cancel() }
      }
}
