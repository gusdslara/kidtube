import java.util.Properties

plugins {
    alias(libs.plugins.kidtube.android.application)
    alias(libs.plugins.kidtube.android.compose)
    alias(libs.plugins.kidtube.hilt)
}

// Release signing: keystore.properties in the project root (storeFile, storePassword, keyAlias,
// keyPassword), never committed. Without it the release build falls back to the debug key.
val keystoreFile = rootProject.file("keystore.properties")
val keystore = Properties().apply { if (keystoreFile.exists()) keystoreFile.inputStream().use { load(it) } }

android {
    namespace = "com.kidstv.app"

    defaultConfig {
        applicationId = "com.kidstv.app"
        versionCode = 10
        versionName = "2.2.0"
    }

    signingConfigs {
        if (keystoreFile.exists()) {
            create("release") {
                storeFile = file(keystore.getProperty("storeFile"))
                storePassword = keystore.getProperty("storePassword")
                keyAlias = keystore.getProperty("keyAlias")
                keyPassword = keystore.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            // Installs next to the real app, so testing never touches a family's catalog.
            applicationIdSuffix = ".debug"
            resValue("string", "app_name", "KidTube Debug")
        }
        release {
            signingConfig = signingConfigs.getByName(if (keystoreFile.exists()) "release" else "debug")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // Release code (R8) with the debug key and its own id: checks the shrunk app on a device
        // without touching an installed KidTube.
        create("staging") {
            initWith(getByName("release"))
            applicationIdSuffix = ".staging"
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
            resValue("string", "app_name", "KidTube Staging")
        }
    }

    buildFeatures {
        buildConfig = true
        resValues = true
    }

    packaging {
        resources { excludes += setOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/versions/9/OSGI-INF/MANIFEST.MF") }
    }
}

dependencies {
    implementation(projects.core.common)
    implementation(projects.core.data)
    implementation(projects.core.designsystem)
    implementation(projects.core.player)
    implementation(projects.core.download)
    implementation(projects.core.network)
    implementation(projects.feature.home)
    implementation(projects.feature.parents)
    implementation(projects.feature.remote)
    implementation(projects.feature.phone)
    implementation(projects.feature.tv)
    implementation(projects.glUpdater)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.hilt.work)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.profileinstaller)
    ksp(libs.androidx.hilt.compiler)
}
