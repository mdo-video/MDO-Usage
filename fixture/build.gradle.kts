plugins { id("com.android.application") }
android {
    namespace = "mdotest.usagefixture"
    compileSdk = 35
    defaultConfig {
        applicationId = "mdotest.usagefixture"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.0-test-only"
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
}
