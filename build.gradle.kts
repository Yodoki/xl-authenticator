plugins {
    alias(libs.plugins.android.application) apply false
    // Declaring a Kotlin plugin here also aligns AGP's built-in Kotlin to this KGP version.
    alias(libs.plugins.kotlin.compose) apply false
}
