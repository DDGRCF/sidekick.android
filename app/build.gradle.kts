import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

// Formal APK replaces the original OMS installation. Lab requires -PomsOfficial=false.
val official = providers.gradleProperty("omsOfficial").map { it.toBooleanStrict() }.orElse(true).get()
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
        versionCode = providers.gradleProperty("versionCode").orNull?.toIntOrNull() ?: 81
        versionName = providers.gradleProperty("versionName").orNull ?: "0.3.65"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    sourceSets.getByName("main").res.srcDir(if (official) "src/official/res" else "src/lab/res")

    signingConfigs {
        if (official) {
            create("officialRelease") {
                // Only use a complete source. Never mix a CI key with local passwords.
                val env = mapOf(
                    "storeFile" to "SIDEKICK_KEYSTORE_PATH",
                    "storePassword" to "SIDEKICK_KEYSTORE_PASSWORD",
                    "keyAlias" to "SIDEKICK_KEY_ALIAS",
                    "keyPassword" to "SIDEKICK_KEY_PASSWORD",
                ).mapValues { providers.environmentVariable(it.value).orNull }
                val credentials = providers.environmentVariable("SIDEKICK_SIGNING_PROPS").orNull
                    ?.takeIf { it.isNotBlank() }?.let { rootProject.file(it) }
                    ?: rootProject.file("keystore.properties").takeIf { it.isFile }
                    ?: File(System.getProperty("user.home"), ".config/sidekick-android/signing.properties")
                val props = Properties()
                if (env.values.any { !it.isNullOrBlank() }) {
                    env.forEach { (key, value) ->
                        props.setProperty(key, requireNotNull(value?.takeIf { it.isNotBlank() }) {
                            "Incomplete OMS signing environment, missing $key"
                        })
                    }
                } else if (credentials.isFile) {
                    credentials.inputStream().use { props.load(it) }
                }
                // Debug and test tasks do not require a production keystore.
                if (props.isNotEmpty()) {
                    fun required(name: String) = requireNotNull(props.getProperty(name)?.takeIf { it.isNotBlank() }) {
                        "Missing OMS release signing property $name"
                    }
                    storeFile = rootProject.file(required("storeFile"))
                    storePassword = required("storePassword")
                    keyAlias = required("keyAlias")
                    keyPassword = required("keyPassword")
                }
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
    implementation("io.github.webrtc-sdk:android:150.7871.10")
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

// Only the production build uses an optional native split. Local debug builds stay self-contained.
if (official) {
    val engineAssets = layout.buildDirectory.dir("generated/engineAssets")
    val engineApk = layout.buildDirectory.file("outputs/engine/sidekick-engine.apk")
    val videoApk = layout.buildDirectory.file("outputs/engine/sidekick-video.apk")
    val sdk = androidComponents.sdkComponents.sdkDirectory
    val signing = android.signingConfigs.getByName("officialRelease")
    val code = android.defaultConfig.versionCode!!
    val packageId = android.defaultConfig.applicationId!!
    val buildTools = android.buildToolsVersion
    val generator = rootProject.file("scripts/engine-pack.py")
    android.sourceSets.getByName("release").assets.srcDir(engineAssets.get().asFile)
    androidComponents.onVariants(androidComponents.selector().withBuildType("release")) { variant ->
        variant.packaging.jniLibs.excludes.addAll(listOf("**/libLiteRt*.so", "**/liblitert*.so", "**/libjingle_peerconnection_so.so"))
        val aars = variant.runtimeConfiguration.incoming.artifactView {
            attributes.attribute(Attribute.of("artifactType", String::class.java), "aar")
            componentFilter { it is org.gradle.api.artifacts.component.ModuleComponentIdentifier &&
                it.group in setOf("com.google.ai.edge.litert", "com.google.ai.edge.litertlm", "io.github.webrtc-sdk") }
        }.files
        val pack = tasks.register("packageEngine") {
            inputs.files(aars, generator)
            inputs.property("versionCode", code)
            inputs.property("package", packageId)
            inputs.property("tools", buildTools)
            signing.storeFile?.let { inputs.file(it) }
            inputs.property("keyAlias", signing.keyAlias.orEmpty())
            outputs.dir(engineAssets)
            outputs.file(engineApk)
            outputs.file(videoApk)
            doLast {
                val root = sdk.get().asFile
                fun buildSplit(output: File) {
                    val process = ProcessBuilder(listOf("python3", generator.absolutePath,
                        root.resolve("build-tools/$buildTools").path, root.resolve("platforms/android-37.1/android.jar").path,
                        output.path, engineAssets.get().asFile.path, packageId, code.toString()) +
                        aars.files.map { it.absolutePath })
                    process.environment()["ENGINE_STORE"] = requireNotNull(signing.storeFile).absolutePath
                    process.environment()["ENGINE_ALIAS"] = requireNotNull(signing.keyAlias)
                    val child = process.redirectOutput(ProcessBuilder.Redirect.INHERIT)
                        .redirectError(ProcessBuilder.Redirect.INHERIT).start()
                    child.outputStream.bufferedWriter().use {
                        it.appendLine(requireNotNull(signing.storePassword))
                        it.appendLine(requireNotNull(signing.keyPassword))
                    }
                    check(child.waitFor() == 0) { "引擎分包生成失败 ${output.name}" }
                }
                buildSplit(engineApk.get().asFile)
                buildSplit(videoApk.get().asFile)
            }
        }
        tasks.matching { it.name == "preReleaseBuild" }.configureEach { dependsOn(pack) }
    }
}
