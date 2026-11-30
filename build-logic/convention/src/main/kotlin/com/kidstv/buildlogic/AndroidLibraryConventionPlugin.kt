package com.kidstv.buildlogic

import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.library")
        extensions.configure<LibraryExtension> {
            configureAndroidCommon(this)
            defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
            defaultConfig.consumerProguardFiles("consumer-rules.pro")
            // Namespace from the module path: :core:player -> com.kidstv.core.player
            if (namespace == null) {
                namespace = "com.kidstv." + path.removePrefix(":").replace(':', '.').replace('-', '.')
            }
        }
        addUnitTestDependencies()
    }
}
