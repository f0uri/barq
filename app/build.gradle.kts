plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.roborazzi)
}

import java.util.Properties

// Release signing: environment variables from CI secrets first, then an untracked
// keystore.properties at the repo root for a local release build.
val signingProperties = Properties().apply {
    val propertiesFile = rootProject.file("keystore.properties")
    if (propertiesFile.exists()) propertiesFile.inputStream().use { load(it) }
}

fun signingValue(envName: String, propertyName: String): String? =
    System.getenv(envName) ?: signingProperties.getProperty(propertyName)

val releaseKeystorePath: String? = signingValue("RELEASE_KEYSTORE_PATH", "storeFile")
val releaseStorePassword: String? = signingValue("RELEASE_STORE_PASSWORD", "storePassword")
val releaseKeyAlias: String? = signingValue("RELEASE_KEY_ALIAS", "keyAlias")
val releaseKeyPassword: String? = signingValue("RELEASE_KEY_PASSWORD", "keyPassword")
val hasReleaseSigning: Boolean = releaseKeystorePath != null && releaseStorePassword != null &&
    releaseKeyAlias != null && releaseKeyPassword != null

android {
    namespace = "com.youssef.barq"
    compileSdk {
        version = release(libs.versions.compileSdk.major.get().toInt()) {
            minorApiLevel = libs.versions.compileSdk.minor.get().toInt()
        }
    }

    defaultConfig {
        applicationId = "com.youssef.barq"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = libs.versions.targetSdk.get().toInt()
        versionCode = 13
        versionName = "1.1.5"
        resourceConfigurations += listOf("ar", "en")
    }

    signingConfigs {
        create("release") {
            val path = releaseKeystorePath
            val storePw = releaseStorePassword
            val alias = releaseKeyAlias
            val keyPw = releaseKeyPassword
            if (path != null && storePw != null && alias != null && keyPw != null) {
                storeFile = file(path)
                storePassword = storePw
                keyAlias = alias
                keyPassword = keyPw
            }
        }
    }

    buildTypes {
        release {
            // The resolver's logic is readable in the shipped APK otherwise: one decompiler and
            // Extract.kt's key scan is in the open. R8 with the mapping kept, so a crash can
            // still be read back to a line.
            isMinifyEnabled = true
            isShrinkResources = true
            signingConfig = if (hasReleaseSigning) signingConfigs.getByName("release") else null
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        debug {
            applicationIdSuffix = ".debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources.excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/DEPENDENCIES")
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                it.maxHeapSize = "2g"
                it.jvmArgs("-XX:MaxMetaspaceSize=1g")
            }
        }
    }

    lint {
        abortOnError = true
        checkReleaseBuilds = false
        warningsAsErrors = false
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion", "OldTargetApi")
    }
}

dependencies {
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.ktx)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)

    implementation(platform(libs.compose.bom))
    implementation(libs.ui)
    implementation(libs.ui.graphics)
    implementation(libs.ui.tooling.preview)
    implementation(libs.material3)
    implementation(libs.backdrop)
    debugImplementation(libs.ui.tooling)
    debugImplementation(libs.ui.test.manifest)

    implementation(libs.okhttp)
    implementation(libs.coroutines.core)
    implementation(libs.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.exoplayer.dash)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.ui)

    testImplementation(libs.junit)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.ui.test.junit4)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.coroutines.core)
}

// Without this the capture call returns silently and writes nothing.
tasks.withType<Test>().configureEach {
    systemProperty("roborazzi.test.record", "true")
}
