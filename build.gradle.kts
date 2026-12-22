buildscript {
    repositories { google() }
    // AGP 8.10's bundled D8/R8 does not read Kotlin 2.3 metadata.
    dependencies { classpath("com.android.tools:r8:8.13.23") }
}
plugins {
    id("com.android.application") version "8.10.1" apply false
    id("com.android.test") version "8.10.1" apply false
    id("androidx.baselineprofile") version "1.5.0" apply false
    id("org.jetbrains.kotlin.android") version "2.3.20" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.20" apply false
    id("org.jetbrains.kotlin.plugin.serialization") version "2.3.20" apply false
}

val ktlint: Configuration by configurations.creating

dependencies {
    ktlint("io.github.ktlint.core:ktlint-cli:2.0.0") {
        attributes { attribute(Bundling.BUNDLING_ATTRIBUTE, objects.named(Bundling.SHADOWED)) }
    }
}

val kotlinFiles = listOf("**/src/**/*.kt", "**/*.kts", "!**/build/**")

tasks.register<JavaExec>("ktlintCheck") {
    group = "verification"
    description = "Checks the Kotlin code style set in .editorconfig."
    classpath = ktlint
    mainClass = "io.github.ktlint.core.Main"
    args(kotlinFiles)
}

tasks.register<JavaExec>("ktlintFormat") {
    group = "formatting"
    description = "Fixes the Kotlin code style where it can."
    classpath = ktlint
    mainClass = "io.github.ktlint.core.Main"
    jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED")
    args(listOf("-F") + kotlinFiles)
}
