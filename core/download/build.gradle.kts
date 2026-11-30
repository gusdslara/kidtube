plugins {
    alias(libs.plugins.kidtube.android.library)
    alias(libs.plugins.kidtube.hilt)
}

dependencies {
    implementation(projects.core.data)
    implementation(libs.androidx.core.ktx)
    api(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    testImplementation(libs.androidx.work.testing)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
}
