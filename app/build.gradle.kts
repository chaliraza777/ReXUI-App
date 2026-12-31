plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// The version is in the file VERSION: "1.1.48-beta1" (test version) or "1.1.48" (public). A beta uses no public number,
// and its code is lower than the one of its public version: 1.1.48-beta1 -> 48001, 1.1.48 -> 48999.
val rxVersion = rootProject.file("VERSION").readText().trim()
val rxCode = Regex("1\\.([1-9])\\.(\\d{1,3})(?:-beta(\\d+))?").matchEntire(rxVersion)?.let { m ->
    val beta = m.groupValues[3]
    ((m.groupValues[1].toInt() - 1) * 1000 + m.groupValues[2].toInt()) * 1000 + (if (beta.isEmpty()) 999 else beta.toInt().also { require(it in 1..998) })
} ?: error("VERSION must look like 1.1.48 or 1.1.48-beta1")

android {
    namespace = "com.rexui.app"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.rexui.app"
        minSdk = 26
        targetSdk = 34
        versionCode = rxCode
        versionName = rxVersion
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
