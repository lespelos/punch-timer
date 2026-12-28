import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.detekt)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.gradle.play.publisher)
}

android {
    namespace = "io.github.lespelos.punchtimer"
    compileSdk = 37

    defaultConfig {
        applicationId = "io.github.lespelos.punchtimer"
        minSdk = 26
        targetSdk = 36
        versionCode = (findProperty("releaseVersionCode") as String?)?.toInt() ?: 1
        versionName = (findProperty("releaseVersionName") as String?) ?: "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        // Committed on purpose: one stable key lets any debug APK (every PR, every machine) install
        // over the previous one. It never signs a release.
        getByName("debug") {
            storeFile = rootProject.file("config/debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
        create("release") {
            val storeFilePath = findProperty("releaseStoreFile") as String?
            if (storeFilePath != null) {
                storeFile = file(storeFilePath)
                storePassword = findProperty("releaseStorePassword") as String?
                keyAlias = findProperty("releaseKeyAlias") as String?
                keyPassword = findProperty("releaseKeyPassword") as String?
            }
        }
    }

    buildTypes {
        debug {
            // Installs next to the Play version instead of conflicting with it.
            applicationIdSuffix = ".debug"
        }
        release {
            // Only sign when CI passes a keystore (release.yml); otherwise `./gradlew build`
            // (local clones, CodeQL autobuild) produces an unsigned release instead of failing.
            if (findProperty("releaseStoreFile") != null) {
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
    }
}

play {
    serviceAccountCredentials.set(
        file(findProperty("playServiceAccountFile") as? String ?: "play-service-account.json"),
    )
    track.set("internal")
    defaultToAppBundles.set(true)
}

// Kotlin is applied via AGP 9's built-in Kotlin support -- do not re-add org.jetbrains.kotlin.android, it collides with AGP's own "kotlin" extension.
kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.datastore.preferences)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.navigation.compose)

    // Hilt 2.60.1 still depends on kotlin-metadata-jvm 2.3.21, which cannot read the metadata
    // emitted by Kotlin 2.5. Force the Kotlin version onto the KSP processor classpath.
    // Remove once Hilt ships a kotlin-metadata-jvm that supports current Kotlin metadata:
    // https://github.com/google/dagger/issues/5415
    constraints {
        ksp(libs.kotlin.metadata.jvm) {
            because("Hilt bundles a kotlin-metadata-jvm too old for Kotlin 2.5 metadata (google/dagger#5415)")
        }
    }

    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    // Instrumented (device/emulator) tests: ./gradlew connectedDebugAndroidTest
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    kspAndroidTest(libs.hilt.compiler)
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
}

// detekt 1.23.x defaults jvmTarget to the running JDK, which fails on JDK 25+.
tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
    jvmTarget = "17"
}
tasks.withType<io.gitlab.arturbosch.detekt.DetektCreateBaselineTask>().configureEach {
    jvmTarget = "17"
}
