plugins {
    alias(libs.plugins.kidtube.android.library)
    alias(libs.plugins.kidtube.hilt)
    alias(libs.plugins.kidtube.room)
}

dependencies {
    api(projects.core.model)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
