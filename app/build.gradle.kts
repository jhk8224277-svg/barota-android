import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

val localProperties = Properties().apply {
  val localPropertiesFile = rootProject.file("local.properties")
  if (localPropertiesFile.exists()) {
    load(localPropertiesFile.inputStream())
  }
}

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.jetbrains.kotlin.android)
  alias(libs.plugins.compose.compiler)
  alias(libs.plugins.kotlin.serialization)
}

android {
  namespace = "com.barota.app"
  // DAT(카메라) SDK 샘플이 요구하는 최소 버전(36)으로 상향 — AGP 8.6.1이 컴파일은 지원하되
  // 공식 인지 최신판은 아니라는 경고가 뜰 수 있음(빌드 실패는 아님).
  compileSdk = 36

  defaultConfig {
    applicationId = "com.barota.app"
    // DAT(카메라) SDK가 minSdk 29+ 요구 — Bluetooth SCO는 버전별로 다른 API 사용
    // (AndroidBluetoothWearablesGateway 참고). 실기기(Galaxy A50, API 30)는 문제 없음.
    minSdk = 29
    targetSdk = 35
    versionCode = 1
    versionName = "0.1"

    // local.properties의 키들을 BuildConfig로 노출 (키는 저장소에 커밋되지 않음)
    val seoulBusApiKey = localProperties.getProperty("seoul_bus_api_key", "")
    buildConfigField("String", "SEOUL_BUS_API_KEY", "\"$seoulBusApiKey\"")
    val claudeApiKey = localProperties.getProperty("claude_api_key", "")
    buildConfigField("String", "CLAUDE_API_KEY", "\"$claudeApiKey\"")
    val geminiApiKey = localProperties.getProperty("gemini_api_key", "")
    buildConfigField("String", "GEMINI_API_KEY", "\"$geminiApiKey\"")
    val odsayApiKey = localProperties.getProperty("odsay_api_key", "")
    buildConfigField("String", "ODSAY_API_KEY", "\"$odsayApiKey\"")
    val groqApiKey = localProperties.getProperty("groq_api_key", "")
    buildConfigField("String", "GROQ_API_KEY", "\"$groqApiKey\"")
    val tmapAppKey = localProperties.getProperty("tmap_app_key", "")
    buildConfigField("String", "TMAP_APP_KEY", "\"$tmapAppKey\"")
    val kakaoRestApiKey = localProperties.getProperty("kakao_rest_api_key", "")
    buildConfigField("String", "KAKAO_REST_API_KEY", "\"$kakaoRestApiKey\"")
  }

  buildFeatures {
    compose = true
    buildConfig = true
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
}

kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_17 } }

dependencies {
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.activity.compose)
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.ui)
  implementation(libs.androidx.ui.graphics)
  implementation(libs.androidx.ui.tooling.preview)
  implementation(libs.androidx.material3)
  implementation(libs.androidx.material.icons.extended)
  implementation(libs.okhttp)
  implementation(libs.kotlinx.serialization.json)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.play.services.location)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.mwdat.core)
  implementation(libs.mwdat.camera)
  implementation(libs.mwdat.mockdevice)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
}
