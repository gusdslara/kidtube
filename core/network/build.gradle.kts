plugins {
    alias(libs.plugins.kidtube.android.library)
    alias(libs.plugins.kidtube.hilt)
}

dependencies {
    api(projects.core.data)
    api(libs.nanohttpd)
    implementation(libs.zxing.core)
    implementation(libs.okhttp)
}
