plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
}

android {
    namespace = "com.example.healthme"
    compileSdk = 34
    buildToolsVersion = "34.0.0"

    defaultConfig {
        applicationId = "com.example.healthme"
        minSdk = 24
        targetSdk = 34
        versionCode = 4
        versionName = "1.3"
        vectorDrawables { useSupportLibrary = true }
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("release") {
            // 签名密码仅从环境变量读取，不落构建脚本；
            // 未配置时 release 签名阶段自然失败（fail-fast），debug 构建不受影响
            val ksPass = System.getenv("KEYSTORE_PASSWORD")
            val keyPass = System.getenv("KEY_PASSWORD")
            if (ksPass != null && keyPass != null) {
                storeFile = file("healthme-release.jks")
                storePassword = ksPass
                keyAlias = "healthme"
                keyPassword = keyPass
            }
        }
    }

    buildTypes {
        debug {
            isDebuggable = true
            buildConfigField("Boolean", "DEBUG_MODE", "true")
            // 开发环境默认后端：模拟器回环占位地址；真机调试用环境变量 HEALTHME_SERVER_URL 注入局域网地址，
            // 或安装后在 App 设置页覆盖（不硬编码个人局域网 IP，避免公开仓库泄露内网地址）
            val debugServerUrl = System.getenv("HEALTHME_SERVER_URL") ?: "http://10.0.2.2:9090"
            buildConfigField("String", "SERVER_URL", "\"$debugServerUrl\"")
        }
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("release")
            buildConfigField("Boolean", "DEBUG_MODE", "false")
            // 正式域名由环境变量 HEALTHME_SERVER_URL 注入（需 HTTPS，WebSocket 自动转 wss://）；
            // 未设置时保留占位域名，release 运行时 ServerConfig 会 fail-fast 报错
            val releaseServerUrl = System.getenv("HEALTHME_SERVER_URL") ?: "https://your-domain.com"
            buildConfigField("String", "SERVER_URL", "\"$releaseServerUrl\"")
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }

    kotlinOptions {
        jvmTarget = "1.8"
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.foundation.ExperimentalFoundationApi",
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api"
        )
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.1" }

    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

android {
    dynamicFeatures += setOf(":chess", ":features")
}

dependencies {
    // Play Core - 动态功能模块支持
    implementation("com.google.android.play:core:1.10.3")
    implementation("com.google.android.play:core-ktx:1.8.1")

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.navigation.compose)
    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    implementation(libs.mpandroidchart)
    implementation(libs.socketio.client)
    implementation(libs.gson)
    implementation(libs.okhttp)
    implementation(libs.coil.compose)
    implementation("androidx.security:security-crypto:1.0.0")
    ksp(libs.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.robolectric)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}
