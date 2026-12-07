import java.io.InputStreamReader
import java.time.LocalDate
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val buildDate: String = LocalDate.now().let { d -> "${d.dayOfMonth}.${d.monthValue}.${d.year}" }
val appVersion = (project.findProperty("appVersion") as String? ?: "1").trim().toInt()

val bundle = Properties().apply {
    val f = rootProject.file("bundle.properties")
    if (f.exists()) f.inputStream().use { load(InputStreamReader(it, Charsets.UTF_8)) }
}
val appLabel: String = bundle.getProperty("appName") ?: "Map"

android {
    namespace = "com.mantra.kmap"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.mantra.kmap"
        minSdk = 29
        targetSdk = 35
        versionCode = appVersion
        versionName = appVersion.toString()
        resValue("string", "app_name", appLabel)
        buildConfigField("String", "BUILD_DATE", "\"" + buildDate + "\"")
        buildConfigField("String", "APP_LABEL", "\"" + appLabel.replace("\"", "") + "\"")
    }

    System.getenv("DEBUG_KEYSTORE")?.let { ks ->
        signingConfigs.getByName("debug") {
            storeFile = file(ks)
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }
    }

    lint {
        abortOnError = false
        checkReleaseBuilds = false
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "META-INF/DEPENDENCIES")
        resources.pickFirsts += setOf("assets/symbols/**", "assets/patterns/**")
    }
    androidResources {
        noCompress += listOf("jpg", "png")
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-service:2.8.7")
    implementation("androidx.fragment:fragment-ktx:1.8.5")

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")

    implementation("org.mapsforge:vtm:0.25.0")
    implementation("org.mapsforge:vtm-android:0.25.0")
    implementation("org.mapsforge:vtm-themes:0.25.0")
    implementation("org.mapsforge:vtm-http:0.25.0")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    runtimeOnly("org.mapsforge:vtm-android:0.25.0:natives-arm64-v8a")
    runtimeOnly("org.mapsforge:vtm-android:0.25.0:natives-armeabi-v7a")
    runtimeOnly("org.mapsforge:vtm-android:0.25.0:natives-x86_64")

    implementation("com.google.android.gms:play-services-location:21.3.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
}
