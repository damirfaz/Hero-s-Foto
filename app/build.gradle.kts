plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "app.herosfoto"
    compileSdk = 34
    defaultConfig { applicationId = "app.herosfoto"; minSdk = 29; targetSdk = 34; versionCode = 1; versionName = "1.0" }
    signingConfigs.getByName("debug") { storeFile = file("debug.p12"); storePassword = "android"; keyAlias = "hero"; keyPassword = "android"; storeType = "pkcs12" }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.activity:activity-ktx:1.9.1")
    listOf("camera2", "lifecycle", "view").forEach { implementation("androidx.camera:camera-$it:1.3.4") }
}
