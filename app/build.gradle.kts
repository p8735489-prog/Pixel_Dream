plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.inkrealm.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.inkrealm.app"
        minSdk = 31          // Build.SOC_MODEL 从 Android 12 开始提供
        targetSdk = 35
        versionCode = 39
        versionName = "0.25.0"
        ndk { abiFilters += "arm64-v8a" }
    }
    // 签名：密钥库绝不进仓库，只从环境变量（CI 里来自 GitHub Secrets）读取。
    // 没配置密钥时退回 debug 签名，保证本地也能编；但换了签名的包无法覆盖安装旧版，
    // 所以一旦用正式密钥发布过，就不要再换。
    val ksPath = System.getenv("PD_KEYSTORE")
    val hasKey = !ksPath.isNullOrEmpty() && file(ksPath).isFile
    signingConfigs {
        if (hasKey) create("pixelDream") {
            storeFile = file(ksPath!!)
            storePassword = System.getenv("PD_STORE_PASSWORD")
            keyAlias = System.getenv("PD_KEY_ALIAS") ?: "Pixel_Dream_Shirakawa"
            keyPassword = System.getenv("PD_KEY_PASSWORD") ?: System.getenv("PD_STORE_PASSWORD")
        }
    }
    buildTypes {
        // 现在 CI 出的是 debug 包，所以 debug 和 release 都用同一把正式密钥
        getByName("debug") { if (hasKey) signingConfig = signingConfigs.getByName("pixelDream") }
        getByName("release") { if (hasKey) signingConfig = signingConfigs.getByName("pixelDream") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
        // M3 Expressive 的 API（MotionScheme、波浪进度条等）目前都标记为实验性，统一在这里声明使用
        freeCompilerArgs += listOf("-opt-in=androidx.compose.material3.ExperimentalMaterial3ExpressiveApi")
    }
    buildFeatures { compose = true; aidl = true }
    // 引擎是伪装成 .so 的可执行文件，必须解压到 nativeLibraryDir 才能运行
    packaging { jniLibs { useLegacyPackaging = true } }
    // 核心测试跑在 JVM 上：android.jar 里的方法（org.json 等）直接调用会抛"not mocked"
    testOptions { unitTests.isReturnDefaultValues = true }
    // Lint 在 release 上会因自身 bug 崩溃（NonNullableMutableLiveDataDetector），不影响打包，关掉 release 的 lintVital
    lint { checkReleaseBuilds = false; abortOnError = false }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.10.00"))
    implementation("androidx.compose.ui:ui")
    // 与 TagAI 相同：material3 覆盖到 1.5.0-alpha10，波浪进度条（Expressive API）在这个版本里是公开的；
    // 不能用 alpha20，它要求 compileSdk 37 + AGP 9.1
    implementation("androidx.compose.material3:material3:1.5.0-alpha10")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
    implementation("com.materialkolor:material-kolor:4.0.4")   // 从种子色生成 M3 配色
    implementation("io.github.kyant0:backdrop:1.0.0")   // 液态玻璃
    implementation("io.github.kyant0:capsule:2.1.1")
    implementation("dev.rikka.shizuku:api:13.1.5")      // ADB 权限（读取其他应用模型、后台常驻、游戏模式）
    implementation("dev.rikka.shizuku:provider:13.1.5")
    testImplementation("org.json:json:20240303")   // 单测里 android.jar 的 org.json 只是空壳
}

// 仅本分支使用：在 JVM 上用真实的 Compose 界面代码截图
android { testOptions { unitTests.isIncludeAndroidResources = true } }
dependencies {
    testImplementation(platform("androidx.compose:compose-bom:2025.10.00"))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    testImplementation("org.robolectric:robolectric:4.15.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi:1.46.1")
    testImplementation("io.github.takahirom.roborazzi:roborazzi-compose:1.46.1")
}
