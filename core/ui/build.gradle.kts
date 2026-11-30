plugins {
    alias(libs.plugins.kidtube.android.library)
    alias(libs.plugins.kidtube.android.compose)
}

dependencies {
    api(projects.core.model)
    api(projects.core.common)
    api(projects.core.designsystem)
    api(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.video)
}
