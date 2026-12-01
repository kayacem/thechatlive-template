import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val template = Properties().apply {
    rootProject.file("template.properties").reader(Charsets.UTF_8).use { load(it) }
}
fun cfg(key: String): String = template.getProperty(key)?.trim()
    ?: error("template.properties is missing \"$key\"")
fun argb(key: String): String {
    val hex = cfg(key).removePrefix("#")
    val full = if (hex.length == 6) "FF$hex" else hex
    require(full.length == 8 && full.all { it.isLetterOrDigit() }) { "$key must be #RRGGBB or #AARRGGBB" }
    return full.uppercase()
}
fun quoted(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "app.vibo"
    compileSdk = 36

    defaultConfig {
        applicationId = cfg("app.applicationId")
        minSdk = 26
        targetSdk = 36
        versionCode = (findProperty("versionCode") as String?)?.toIntOrNull() ?: cfg("app.versionCode").toInt()
        versionName = (findProperty("versionName") as String?) ?: cfg("app.versionName")

        resValue("string", "app_name", cfg("app.name"))
        resValue("color", "ic_bg", "#" + argb("color.launcherBackground"))
        resValue("color", "vibo_bg", "#" + argb("color.background"))

        buildConfigField("String", "APP_NAME", quoted(cfg("app.name")))
        buildConfigField("String", "APP_DISPLAY_NAME", quoted(cfg("app.displayName")))
        buildConfigField("String", "BASE_URL", quoted(cfg("server.baseUrl").trimEnd('/')))
        buildConfigField("String", "WS_URL", quoted(cfg("server.wsUrl")))
        listOf(
            "COLOR_BACKGROUND" to "color.background",
            "COLOR_CARD" to "color.card",
            "COLOR_CARD_ALT" to "color.cardAlt",
            "COLOR_PRIMARY" to "color.primary",
            "COLOR_ACCENT" to "color.accent",
            "COLOR_GRADIENT_MID" to "color.gradientMid",
            "COLOR_GRADIENT_MID_ALT" to "color.gradientMidAlt",
        ).forEach { (field, key) -> buildConfigField("long", field, "0x${argb(key)}L") }

        manifestPlaceholders["admobAppId"] = cfg("admob.appId")
        buildConfigField("boolean", "ADS_ENABLED", cfg("ads.enabled").toBoolean().toString())
        buildConfigField("String", "ADMOB_BANNER_ID", quoted(cfg("admob.bannerId")))
        buildConfigField("String", "ADMOB_INTERSTITIAL_ID", quoted(cfg("admob.interstitialId")))
        buildConfigField("int", "ADS_INTERSTITIAL_EVERY_N_CALLS", cfg("ads.interstitialEveryNCalls").toInt().toString())
        buildConfigField("boolean", "ADS_HIDE_FOR_VIP", cfg("ads.hideForVip").toBoolean().toString())
    }

    val keystorePropertiesFile = rootProject.file("keystore.properties")
    val keystoreProperties = Properties()
    if (keystorePropertiesFile.exists()) {
        keystorePropertiesFile.inputStream().use { keystoreProperties.load(it) }
    }
    val cmKeystore = System.getenv("CM_KEYSTORE_PATH")

    signingConfigs {
        create("release") {
            if (!cmKeystore.isNullOrBlank()) {
                storeFile = file(cmKeystore)
                storePassword = System.getenv("CM_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("CM_KEY_ALIAS")
                keyPassword = System.getenv("CM_KEY_PASSWORD")
            } else if (keystorePropertiesFile.exists()) {
                storeFile = file(keystoreProperties.getProperty("storeFile"))
                storePassword = keystoreProperties.getProperty("storePassword")
                keyAlias = keystoreProperties.getProperty("keyAlias")
                keyPassword = keystoreProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Signed only when a keystore is configured (keystore.properties or CM_KEYSTORE_PATH);
            // otherwise the release build still succeeds and produces an unsigned artifact.
            if (signingConfigs.getByName("release").storeFile != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2026.02.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.activity:activity-ktx:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-process:2.10.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.camera:camera-camera2:1.4.2")
    implementation("androidx.camera:camera-lifecycle:1.4.2")
    implementation("androidx.camera:camera-view:1.4.2")
    implementation("io.github.webrtc-sdk:android:125.6422.07")
    implementation("com.google.android.gms:play-services-ads:24.4.0")
    implementation("com.google.android.ump:user-messaging-platform:3.2.0")
    // CameraX exposes ListenableFuture; the Ads SDK otherwise pulls in an empty stand-in for it.
    implementation("com.google.guava:guava:33.4.8-android")
}
