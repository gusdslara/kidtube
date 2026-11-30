plugins {
    alias(libs.plugins.kidtube.android.feature)
}

dependencies {
    implementation(projects.core.ui)
    implementation(projects.core.player)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.coil.compose)
}
