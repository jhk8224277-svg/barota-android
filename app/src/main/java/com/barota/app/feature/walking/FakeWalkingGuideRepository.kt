package com.barota.app.feature.walking

import com.barota.app.core.model.GeoPoint

class FakeWalkingGuideRepository(private val stepsToReturn: List<String> = emptyList()) : WalkingGuideRepository {
  override suspend fun getWalkingGuideSteps(from: GeoPoint, to: GeoPoint): List<String> = stepsToReturn
}
