import com.android.build.gradle.AppExtension

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.sentry)
}

// The Data Layer requires identical application IDs and signing certificates.
evaluationDependsOn(":app")
val phoneAndroid = project(":app").extensions.getByType<AppExtension>()

android {
    namespace = "com.lastwave.wear"
    compileSdk = 37

    defaultConfig {
        applicationId = phoneAndroid.defaultConfig.applicationId
        minSdk = 30
        targetSdk = 35
        versionCode = phoneAndroid.defaultConfig.versionCode
        versionName = phoneAndroid.defaultConfig.versionName
        val sentryDsn = System.getenv("SENTRY_WEAR_DSN")?.takeIf { it.isNotBlank() }
            ?: "https://4ea69f5c547a9da7a00367a3b130f037@o4512566880501760.ingest.de.sentry.io/4512572920299600"
        buildConfigField("String", "SENTRY_DSN", "\"$sentryDsn\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        release {
            signingConfig = phoneAndroid.signingConfigs.getByName("release_config")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        create("rawRelease") {
            initWith(getByName("release"))
            isMinifyEnabled = false
            isShrinkResources = false
        }
        debug {
            isDebuggable = true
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

    lint {
        checkReleaseBuilds = false
        abortOnError = false
        ignoreWarnings = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.media3:media3-exoplayer:1.2.1")
    implementation("androidx.media3:media3-session:1.2.1")
    implementation("androidx.media3:media3-datasource:1.2.1")
    implementation(libs.okhttp.core)
    implementation(libs.sentry.android)
    implementation(project(":core"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.wear.compose.foundation)
    implementation(libs.androidx.wear.compose.material3)
    implementation(libs.androidx.wear.compose.navigation)
    implementation(libs.androidx.wear.compose.ui.tooling)
    implementation(libs.androidx.ui.tooling.preview)
    debugImplementation(libs.androidx.ui.tooling)
    implementation(libs.androidx.material.icons.extended)

    implementation(libs.androidx.wear.tiles)
    implementation(libs.androidx.wear.tiles.material)
    implementation("com.google.guava:guava:33.4.8-android")
    implementation(libs.androidx.wear.watchface.complications.data.source)

    implementation(libs.play.services.wearable)

    implementation(libs.coil.compose)
    implementation(libs.androidx.palette)

    implementation("androidx.wear:wear:1.3.0")
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.coroutines.play.services)
    implementation(libs.kotlinx.serialization.json)

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.8.1")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test:core-ktx:1.6.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

// Sentry: with SENTRY_AUTH_TOKEN (CI secret) each release build uploads its R8 mapping,
// source context and native symbols so crashes read as real code. Without it nothing uploads.
sentry {
    val sentryToken = System.getenv("SENTRY_AUTH_TOKEN")?.takeIf { it.isNotBlank() }
    org.set("clash-projects")
    projectName.set("lastwave-wear")
    authToken.set(sentryToken)
    autoUploadProguardMapping.set(sentryToken != null)
    includeSourceContext.set(sentryToken != null)
    autoInstallation { enabled.set(false) }
    tracingInstrumentation {
        enabled.set(true)
        // No FILE_IO: one span per file read would eat the span quota at 50K users.
        features.set(
            setOf(
                io.sentry.android.gradle.extensions.InstrumentationFeature.DATABASE,
                io.sentry.android.gradle.extensions.InstrumentationFeature.OKHTTP,
                io.sentry.android.gradle.extensions.InstrumentationFeature.COMPOSE,
            ),
        )
        // Errors only: the app logs warnings constantly, which would fill the 5GB log quota.
        logcat {
            enabled.set(true)
            minLevel.set(io.sentry.android.gradle.instrumentation.logcat.LogcatLevel.ERROR)
        }
    }
}
