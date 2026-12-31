plugins { id("com.android.application") }
val buildNumber = (System.getenv("VERSION_CODE") ?: "1").toInt()
android {
    namespace = "it.mdovideo.usage"
    compileSdk = 35
    defaultConfig {
        applicationId = "it.mdovideo.usage"
        minSdk = 26
        targetSdk = 35
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    buildFeatures { buildConfig = true }
    buildTypes { release { isMinifyEnabled = false } }
}
