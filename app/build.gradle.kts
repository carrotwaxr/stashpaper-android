import java.util.Properties

plugins { id("com.android.application") }

// The signing key lives outside the repo; scripts/build.sh mounts it at /keys
val keyFile = file("/keys/keystore.properties")

android {
    namespace = "com.stashpaper.android"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.stashpaper.android"
        minSdk = 33
        // 37 adds the local network runtime permission, which this app doesn't ask for yet
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }
    if (keyFile.exists()) {
        val p = Properties().apply { keyFile.inputStream().use { load(it) } }
        signingConfigs.create("release") {
            storeFile = file("/keys/release.jks")
            storePassword = p.getProperty("password")
            keyAlias = "stashpaper"
            keyPassword = p.getProperty("password")
        }
        buildTypes.getByName("release").signingConfig = signingConfigs.getByName("release")
    }
    lint {
        warningsAsErrors = true
        // Dependabot and deliberate bumps cover these; a new release shouldn't turn CI red
        disable += setOf("AndroidGradlePluginVersion", "GradleDependency", "NewerVersionAvailable", "OldTargetApi")
        // The settings screen is English only
        disable += "SetTextI18n"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    // android.jar only has stubs of org.json, so unit tests need a real one
    testImplementation("org.json:json:20250517")
}
