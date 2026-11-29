plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.wire) apply false
}

subprojects {
    tasks.withType<JavaCompile>().configureEach {
        javaCompiler.set(
            project.extensions.getByType(JavaToolchainService::class.java).compilerFor {
                languageVersion.set(JavaLanguageVersion.of(21))
            },
        )
    }
}
