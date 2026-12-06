plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.inkrealm.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.inkrealm.app"
        minSdk = 31          // Build.SOC_MODEL 从 Android 12 开始提供
        targetSdk = 35
        versionCode = 7
        versionName = "0.4.3"
        ndk { abiFilters += "arm64-v8a" }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    // 引擎是伪装成 .so 的可执行文件，必须解压到 nativeLibraryDir 才能运行
    packaging { jniLibs { useLegacyPackaging = true } }
    // 核心测试跑在 JVM 上：android.jar 里的方法（org.json 等）直接调用会抛"not mocked"
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
}
