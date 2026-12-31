plugins {
 id("com.android.application") version "8.9.1"
 id("org.jetbrains.kotlin.android") version "2.1.20"
 id("org.jetbrains.kotlin.plugin.compose") version "2.1.20"
 id("org.jetbrains.kotlin.plugin.serialization") version "2.1.20"
 id("com.google.devtools.ksp") version "2.1.20-1.0.32"
}
android {
 compileOptions { sourceCompatibility=JavaVersion.VERSION_17; targetCompatibility=JavaVersion.VERSION_17 }
 namespace="flow.ekart"
 compileSdk=35
 defaultConfig { applicationId="flow.ekart"; minSdk=26; targetSdk=35; versionCode=3; versionName="1.2" }
 buildFeatures { compose=true; buildConfig=true }
 buildTypes { getByName("release") { signingConfig=signingConfigs.getByName("debug") } }
}
dependencies {
 implementation(platform("androidx.compose:compose-bom:2025.04.01"))
 implementation("androidx.compose.material3:material3")
 implementation("androidx.activity:activity-compose:1.10.1")
 implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.8.7")
 implementation("androidx.room:room-runtime:2.7.1")
 implementation("androidx.room:room-ktx:2.7.1")
 ksp("androidx.room:room-compiler:2.7.1")
 implementation("androidx.datastore:datastore-preferences:1.1.4")
 implementation("androidx.work:work-runtime-ktx:2.10.0")
 implementation("com.squareup.okhttp3:okhttp:4.12.0")
 implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.0")
 testImplementation("junit:junit:4.13.2")
}
