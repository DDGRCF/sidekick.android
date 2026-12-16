import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Formal APK replaces the original OMS installation. Keep Lab as the default.
val official = providers.gradleProperty("omsOfficial").map { it.toBooleanStrict() }.orElse(false).get()
val callbackScheme = if (official) "sidekick" else "oms-rust-lab"

android {
    namespace = "dev.ddgrcf.sidekick"
    compileSdk {
        version = release(37) {
            minorApiLevel = 1
        }
    }

    defaultConfig {
        applicationId = if (official) "dev.ddgrcf.sidekick" else "dev.ddgrcf.sidekick.rustlab"
        manifestPlaceholders["authScheme"] = callbackScheme
        buildConfigField("String", "AUTH_SCHEME", "\"$callbackScheme\"")
        val handoff = if (official) providers.environmentVariable("OMS_HANDOFF_SHA256").orNull.orEmpty() else ""
        require(handoff.isEmpty() || handoff.matches(Regex("[a-f0-9]{64}")))
        buildConfigField("String", "HANDOFF_SHA256", "\"$handoff\"")
        buildConfigField("boolean", "OFFICIAL", official.toString())
        if (!official) versionNameSuffix = "-rust-v3"
        minSdk = 26
        targetSdk = 37
        versionCode = providers.gradleProperty("versionCode").orNull?.toIntOrNull() ?: (if (official) 12 else 10)
        versionName = providers.gradleProperty("versionName").orNull ?: (if (official) "0.3.1" else "0.2.8")
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    sourceSets.getByName("main").res.srcDir(if (official) "src/official/res" else "src/lab/res")

    signingConfigs {
        if (official) {
            create("officialRelease") {
                val credentials = File(System.getProperty("user.home"), ".config/sidekick-android/signing.properties")
                val props = Properties().apply { credentials.inputStream().use { load(it) } }
                fun required(name: String) = requireNotNull(props.getProperty(name)?.takeIf { it.isNotBlank() }) {
                    "Missing OMS release signing property $name"
                }
                storeFile = rootProject.file(required("storeFile"))
                storePassword = required("storePassword")
                keyAlias = required("keyAlias")
                keyPassword = required("keyPassword")
                enableV2Signing = true
                enableV3Signing = true
            }
        }
        create("rustRelease") {
            val credentials = rootProject.file("signing.properties")
            val properties = Properties()
            if (credentials.isFile) credentials.inputStream().use { properties.load(it) }
            storeFile = rootProject.file("oms-rust-release.keystore")
            storePassword = properties.getProperty("storePassword")
            keyAlias = "oms-rust"
            keyPassword = storePassword
            enableV2Signing = true
            enableV3Signing = true
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            manifestPlaceholders["authScheme"] = "$callbackScheme-debug"
            buildConfigField("String", "AUTH_SCHEME", "\"$callbackScheme-debug\"")
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            ndk {
                abiFilters += listOf("arm64-v8a")
            }
            signingConfig = signingConfigs.getByName(if (official) "officialRelease" else "rustRelease")
        }
    }

    androidResources {
        localeFilters += listOf("zh", "en")
    }

    packaging {
        resources {
            excludes += setOf(
                "META-INF/AL2.0",
                "META-INF/LGPL2.1",
                "META-INF/*.version",
                "DebugProbesKt.bin",
                "kotlin-tooling-metadata.json",
                "org/bouncycastle/pqc/**",
                "META-INF/versions/9/OSGI-INF/**",
            )
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(project(":core:protocol"))
    implementation(project(":core:noise"))
    implementation(project(":core:ansi"))
    implementation(project(":core:store"))
    implementation(project(":core:relay"))
    implementation(project(":core:llm"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)

    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.lifecycle.viewmodel.compose)

    implementation(libs.browser)
    implementation(libs.documentfile)
    implementation(libs.work.runtime.ktx)
    implementation(libs.camerax.core)
    implementation(libs.camerax.camera2)
    implementation(libs.camerax.lifecycle)
    implementation(libs.camerax.view)
    implementation(libs.mlkit.barcode)
    implementation(libs.zxing.core)
    implementation(libs.markdown)
    implementation(libs.highlights)
    implementation(libs.termlib)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.compose.ui.test.junit4)
}
