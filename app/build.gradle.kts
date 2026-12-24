import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// 릴리스 서명: CI에서는 환경 변수, 각 PC에서는 keystore.properties(저장소에 올리지 않음)
val signing = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
fun secret(name: String): String? = System.getenv(name) ?: signing.getProperty(name)

android {
    namespace = "com.piggyemul.n3ds"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.piggyemul.n3ds"
        minSdk = 30
        targetSdk = 34
        versionName = System.getenv("PIGGY_VERSION") ?: "1.0.10"
        // 버전 번호에서 만든다(1.2.3 → 10203). 업데이트는 번호가 커야 설치되므로 손으로 정하지 않는다
        versionCode = System.getenv("PIGGY_VERSION_CODE")?.toInt()
            ?: versionName!!.split('.', '-').take(3).map { it.toIntOrNull() ?: 0 }.let { v -> v.getOrElse(0) { 0 } * 10000 + v.getOrElse(1) { 0 } * 100 + v.getOrElse(2) { 0 } }
        ndk { abiFilters += "arm64-v8a" }
    }

    signingConfigs {
        create("release") {
            val store = secret("PIGGY_KEYSTORE")
            if (store != null) {
                storeFile = file(store)
                storePassword = secret("PIGGY_KEYSTORE_PASS")
                keyAlias = secret("PIGGY_KEY_ALIAS") ?: "piggy"
                keyPassword = secret("PIGGY_KEY_PASS") ?: secret("PIGGY_KEYSTORE_PASS")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (secret("PIGGY_KEYSTORE") != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    // libpocketnative.so: scripts/build-native.sh가 엔진(포켓네이티브)을 빌드해 여기에 둔다
    sourceSets["main"].jniLibs.srcDirs("build/native")
    sourceSets["main"].assets.srcDirs("build/native-assets")

    packaging { jniLibs.useLegacyPackaging = true } // adrenotools 훅 .so가 파일로 있어야 함

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
