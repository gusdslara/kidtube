plugins {
    alias(libs.plugins.kidtube.android.feature)
}

dependencies {
    implementation(projects.core.player)
    implementation(projects.core.network)
}
