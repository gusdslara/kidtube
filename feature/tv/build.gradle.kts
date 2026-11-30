plugins {
    alias(libs.plugins.kidtube.android.feature)
}

dependencies {
    implementation(projects.core.ui)
    implementation(projects.core.player)
    implementation(projects.core.network)
    implementation(projects.feature.home)
    implementation(projects.feature.parents)
    implementation(projects.feature.remote)
    implementation(libs.coil.compose)
}
