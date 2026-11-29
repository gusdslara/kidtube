plugins {
    `kotlin-dsl`
}

group = "com.kidstv.buildlogic"

java {
    toolchain { languageVersion = JavaLanguageVersion.of(17) }
}

dependencies {
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.compose.gradlePlugin)
    compileOnly(libs.ksp.gradlePlugin)
    compileOnly(libs.hilt.gradlePlugin)
    compileOnly(libs.room.gradlePlugin)
}

gradlePlugin {
    plugins {
        register("androidApplication") {
            id = "kidtube.android.application"
            implementationClass = "com.kidstv.buildlogic.AndroidApplicationConventionPlugin"
        }
        register("androidLibrary") {
            id = "kidtube.android.library"
            implementationClass = "com.kidstv.buildlogic.AndroidLibraryConventionPlugin"
        }
        register("androidCompose") {
            id = "kidtube.android.compose"
            implementationClass = "com.kidstv.buildlogic.AndroidComposeConventionPlugin"
        }
        register("androidFeature") {
            id = "kidtube.android.feature"
            implementationClass = "com.kidstv.buildlogic.AndroidFeatureConventionPlugin"
        }
        register("hilt") {
            id = "kidtube.hilt"
            implementationClass = "com.kidstv.buildlogic.HiltConventionPlugin"
        }
        register("room") {
            id = "kidtube.room"
            implementationClass = "com.kidstv.buildlogic.RoomConventionPlugin"
        }
        register("jvmLibrary") {
            id = "kidtube.jvm.library"
            implementationClass = "com.kidstv.buildlogic.JvmLibraryConventionPlugin"
        }
    }
}
