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
        versionCode = (System.getenv("PIGGY_VERSION_CODE") ?: "1").toInt()
        versionName = System.getenv("PIGGY_VERSION") ?: "0.8.23"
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
