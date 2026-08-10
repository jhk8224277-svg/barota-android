package com.barota.app.feature.walking

import com.barota.app.core.model.GeoPoint

/** 좌표 간 상세 도보 안내 문장 목록을 조회한다("초행길" 모드 전용). */
interface WalkingGuideRepository {
  suspend fun getWalkingGuideSteps(from: GeoPoint, to: GeoPoint): List<String>
}
