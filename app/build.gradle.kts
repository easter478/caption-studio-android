plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing uses signing/captionstudio.keystore, which is not in the repository. Its passwords come from
// the CS_STORE_PASSWORD / CS_KEY_PASSWORD environment variables, or from a password helper command set as
// captionstudio.passwordCommand in ~/.gradle/gradle.properties (the account name, storePassword or keyPassword,
// is added at the end). Without the keystore, builds are signed with the standard debug key, so anyone can build.
fun signingPassword(account: String): String? {
    System.getenv(if (account == "storePassword") "CS_STORE_PASSWORD" else "CS_KEY_PASSWORD")?.let { return it }
    val cmd = providers.gradleProperty("captionstudio.passwordCommand").orNull ?: return null
    val run = providers.exec { commandLine(cmd.trim().split(Regex("\\s+")) + account); isIgnoreExitValue = true }
    return if (run.result.get().exitValue == 0) run.standardOutput.asText.get().trim() else null
}
val csKeystore = rootProject.file("signing/captionstudio.keystore")
val csStorePassword = if (csKeystore.exists()) signingPassword("storePassword") else null
val csKeyPassword = if (csKeystore.exists()) signingPassword("keyPassword") else null
val csSigning = csStorePassword != null && csKeyPassword != null

android {
    namespace = "com.captionstudio.app"
    compileSdk = 37
    ndkVersion = "29.0.14206865"

    defaultConfig {
        applicationId = "com.captionstudio.app"
        minSdk = 29
        targetSdk = 37
        versionCode = 2
        versionName = "1.1.0"
        ndk { abiFilters += listOf("arm64-v8a") }
        externalNativeBuild {
            cmake { arguments += listOf("-DCMAKE_BUILD_TYPE=Release") }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    signingConfigs {
        if (csSigning) create("captionstudio") {
            storeFile = csKeystore
            storePassword = csStorePassword
            keyAlias = "captionstudio"
            keyPassword = csKeyPassword
        }
    }
    val signing = signingConfigs.getByName(if (csSigning) "captionstudio" else "debug")

    buildTypes {
        debug { signingConfig = signing }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signing
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }
    packaging { jniLibs { useLegacyPackaging = false } }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.09.00")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended:1.7.8")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.19.0")

    val media3 = "1.11.1"
    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("androidx.media3:media3-transformer:$media3")
    implementation("androidx.media3:media3-effect:$media3")
    implementation("androidx.media3:media3-common:$media3")

    implementation("com.google.mlkit:translate:17.0.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.2")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
}
