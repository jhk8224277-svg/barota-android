package com.barota.app.feature.glasscamera

/** 사진 한 장을 받아 자연어 설명을 돌려준다. */
interface VisionClient {
  suspend fun describeImage(jpegBytes: ByteArray, instruction: String): Result<String>
}
