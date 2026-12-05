plugins {
    id("com.android.application")
}
android {
    namespace = "com.liftlog.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.liftlog.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 7
        versionName = "1.2.4"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
android.testOptions.unitTests.isIncludeAndroidResources = true
dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
}
android.testOptions.unitTests.all { it.systemProperty("robolectric.dependency.repo.url", "https://repo.maven.apache.org/maven2") }
