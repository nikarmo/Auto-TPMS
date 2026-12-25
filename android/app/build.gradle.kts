import java.util.Base64
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

// Optional release signing: create android/keystore.properties (git-ignored).
val keystore = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

// One debug key for every build, local or CI, so that a new APK installs over the old one.
// The key is public on purpose; never use it for a store release.
val debugKeystore = rootProject.file(".gradle/autotpms-debug.keystore").apply {
    val key = Base64.getMimeDecoder().decode(file("debug-keystore.b64").readText())
    if (!exists() || !readBytes().contentEquals(key)) {
        parentFile.mkdirs()
        writeBytes(key)
    }
}

android {
    namespace = "io.github.nikarmo.autotpms"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.nikarmo.autotpms"
        minSdk = 31
        targetSdk = 36
        // Set by GitHub Actions; local builds stay below every CI build.
        versionCode = System.getenv("APP_VERSION_CODE")?.toInt() ?: 1
        versionName = System.getenv("APP_VERSION_NAME") ?: rootProject.file("version.txt").readText().trim()
    }
    signingConfigs {
        getByName("debug") {
            storeFile = debugKeystore
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        if (keystore.isNotEmpty()) create("release") {
            storeFile = rootProject.file(keystore.getProperty("storeFile"))
            storePassword = keystore.getProperty("storePassword")
            keyAlias = keystore.getProperty("keyAlias")
            keyPassword = keystore.getProperty("keyPassword")
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = signingConfigs.findByName("release")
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
    androidResources {
        @Suppress("UnstableApiUsage")
        generateLocaleConfig = true
    }
    testOptions.unitTests {
        isIncludeAndroidResources = true
        // Robolectric downloads its Android runtime itself, bypassing the repositories in settings.gradle.kts.
        all {
            it.systemProperty("robolectric.dependency.repo.id", "maven-central-mirror")
            it.systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2")
        }
    }
}

kotlin.compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.compose)
    implementation(libs.core.ktx)
    implementation(libs.car.app)
    implementation(libs.car.app.projected)

    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.car.app.testing)
    testImplementation(libs.compose.ui.test)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    debugImplementation(libs.compose.ui.test.manifest)
}
