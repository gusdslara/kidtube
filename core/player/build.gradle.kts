plugins {
    alias(libs.plugins.kidtube.android.library)
    alias(libs.plugins.kidtube.android.compose)
    alias(libs.plugins.kidtube.hilt)
}

dependencies {
    api(projects.core.data)
    implementation(projects.core.designsystem)
    implementation(projects.core.ui)
    api(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.exoplayer.hls)
    implementation(libs.androidx.media3.datasource.okhttp)
    implementation(libs.androidx.media3.session)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.webkit)
}

dependencies {
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
}

dependencies {
    testImplementation(libs.robolectric)
}
