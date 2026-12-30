plugins {
  id("com.android.application") version "9.5.0"
  id("org.jetbrains.kotlin.plugin.compose") version "2.4.10"
}
android {
  namespace = "app.peak"; compileSdk = 37
  defaultConfig { applicationId = "app.peak"; minSdk = 29; targetSdk = 37; versionCode = 5; versionName = "0.5" }
  signingConfigs { getByName("debug") {
    storeFile = file("../peak.p12"); storeType = "pkcs12"
    storePassword = "peakpeak"; keyAlias = "peak"; keyPassword = "peakpeak" } }
  buildFeatures { compose = true }
  compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
dependencies {
  testImplementation("junit:junit:4.13.2")
  implementation("androidx.core:core-location-altitude:1.0.0-alpha03")
  implementation(platform("androidx.compose:compose-bom:2026.09.00"))
  implementation("androidx.compose.material3:material3")
  implementation("androidx.compose.material:material-icons-core:1.7.8")
  implementation("androidx.activity:activity-compose:1.11.0")
  implementation("androidx.core:core-ktx:1.17.0")
  implementation("org.maplibre.gl:android-sdk:11.13.0")
}
