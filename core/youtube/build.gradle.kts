plugins {
    alias(libs.plugins.kidtube.android.library)
    alias(libs.plugins.kidtube.hilt)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(projects.core.model)
    implementation(projects.core.common)
    api(libs.okhttp)
    implementation(libs.newpipe.extractor)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.okhttp.mockwebserver)
}
