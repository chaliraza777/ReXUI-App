plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val vc = (System.getenv("RX_VC") ?: "1").toInt()

android {
    namespace = "com.rexui.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.rexui.app"
        minSdk = 26
        targetSdk = 34
        versionCode = vc
        versionName = "1.1.$vc"
    }
    signingConfigs {
        create("rx") {
            val ks = System.getenv("RX_KS")
            if (ks != null) {
                storeFile = file(ks)
                storePassword = System.getenv("RX_PW")
                keyAlias = "rexui"
                keyPassword = System.getenv("RX_PW")
            }
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = if (System.getenv("RX_KS") != null) signingConfigs.getByName("rx") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint {
        checkReleaseBuilds = false
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.work:work-runtime:2.9.1")
    implementation("com.google.zxing:core:3.5.3")
}
