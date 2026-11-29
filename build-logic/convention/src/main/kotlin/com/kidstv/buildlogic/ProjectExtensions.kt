package com.kidstv.buildlogic

import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.artifacts.MinimalExternalModuleDependency
import org.gradle.api.artifacts.VersionCatalog
import org.gradle.api.artifacts.VersionCatalogsExtension
import org.gradle.api.provider.Provider
import org.gradle.kotlin.dsl.dependencies
import org.gradle.kotlin.dsl.getByType
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptions
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

internal val Project.libs: VersionCatalog
    get() = extensions.getByType<VersionCatalogsExtension>().named("libs")

internal fun VersionCatalog.lib(alias: String): Provider<MinimalExternalModuleDependency> =
    findLibrary(alias).orElseThrow { IllegalArgumentException("No library '$alias' in libs.versions.toml") }

internal fun VersionCatalog.int(alias: String): Int =
    findVersion(alias).get().requiredVersion.toInt()

/** Settings shared by every Android module (app and libraries). */
internal fun Project.configureAndroidCommon(android: CommonExtension) {
    android.apply {
        compileSdk { version = release(libs.int("compileSdk")) { minorApiLevel = libs.int("compileSdkMinor") } }
        defaultConfig.minSdk = libs.int("minSdk")
        compileOptions.apply {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
            // NewPipeExtractor uses java.nio/java.time APIs that need desugaring below API 33.
            isCoreLibraryDesugaringEnabled = true
        }
        testOptions.unitTests.apply {
            isIncludeAndroidResources = true
            isReturnDefaultValues = true
        }
        lint.apply {
            warningsAsErrors = false
            abortOnError = true
            checkDependencies = false
            disable += setOf("GradleDependency", "NewerVersionAvailable", "AndroidGradlePluginVersion", "OldTargetApi")
        }
    }
    dependencies {
        add("coreLibraryDesugaring", libs.lib("desugar-jdk-libs-nio"))
    }
    configureKotlin()
}

internal fun Project.configureKotlin() {
    tasks.withType<KotlinCompilationTask<*>>().configureEach {
        compilerOptions {
            (this as? KotlinJvmCompilerOptions)?.jvmTarget?.set(JvmTarget.JVM_17)
            optIn.addAll(
                "kotlinx.coroutines.ExperimentalCoroutinesApi",
                "kotlinx.coroutines.FlowPreview"
            )
            freeCompilerArgs.addAll("-Xconsistent-data-class-copy-visibility", "-Xannotation-default-target=param-property")
        }
    }
}

internal fun Project.addUnitTestDependencies() {
    // Small UI modules may have no JVM tests yet; that is not a misconfiguration.
    tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach { failOnNoDiscoveredTests.set(false) }
    dependencies {
        add("testImplementation", libs.lib("junit"))
        add("testImplementation", libs.lib("kotlinx-coroutines-test"))
        add("testImplementation", libs.lib("turbine"))
        add("testImplementation", libs.lib("mockk"))
    }
}
