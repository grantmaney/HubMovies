import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Read secrets from local.properties (git-ignored, never committed).
// trim() guards against stray spaces at the end of the pasted token.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
val tmdbReadToken: String = localProps.getProperty("TMDB_READ_TOKEN", "").trim()
// The stream site Play finds each title's video on (its home page). Never printed or committed.
val streamSiteUrl: String = localProps.getProperty("STREAM_FEED_URL", "").trim().trimEnd('/')
// Where the app looks for a newer version: hubmovies_update.json in the release gist that
// scripts/publish_update.py made (its id + owner in scripts/release_gist.txt, git-ignored).
// No file yet = in-app updates off.
val updateInfoUrl: String = rootProject.file("scripts/release_gist.txt").takeIf { it.exists() }
    ?.readText()?.trim()?.split(Regex("\\s+"))?.takeIf { it.size == 2 }
    ?.let { (id, owner) -> "https://gist.githubusercontent.com/$owner/$id/raw/hubmovies_update.json" } ?: ""

android {
    namespace = "com.grant.freestreaminghub"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        // Its own identity, so it installs alongside Hub Sports (com.grant.freestreaminghub).
        applicationId = "com.grant.hubmovies"
        minSdk = 28
        targetSdk = 37
        // Raise versionCode for every build that goes on a TV: in-app updates compare it, and
        // Google TV's home screen caches an app's name and banner per versionCode.
        versionCode = 7
        versionName = "1.3.3"

        // Generates BuildConfig.TMDB_READ_TOKEN at build time.
        // The generated file lives under app/build/, which is git-ignored.
        buildConfigField("String", "TMDB_READ_TOKEN", "\"$tmdbReadToken\"")
        buildConfigField("String", "STREAM_SITE_URL", "\"$streamSiteUrl\"")
        buildConfigField("String", "UPDATE_INFO_URL", "\"$updateInfoUrl\"")
    }

    // The app's permanent signing key (2026-12-10, for sharing with Downloader): a copy of this
    // PC's debug key (so the TV already running it updates in place) with its own random
    // password, in C:\Dev\keys (outside the repo; password in the .pass file, never printed).
    // Every update must be signed with it or TVs refuse it: back that folder up. Machines without
    // it sign release builds with the debug key.
    val releaseKey = file("C:/Dev/keys/hubmovies-release.jks")
    val releasePass = file("C:/Dev/keys/hubmovies-release.pass")
    signingConfigs {
        if (releaseKey.exists() && releasePass.exists()) {
            create("release") {
                storeFile = releaseKey
                storePassword = releasePass.readText().trim()
                keyAlias = "androiddebugkey"
                keyPassword = releasePass.readText().trim()
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
            proguardFiles("proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true   // Off by default in new projects; needed for BuildConfig fields
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.tv.material)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.ui)
    implementation(libs.androidx.media3.exoplayer.hls)   // HLS (.m3u8) streams
    implementation(libs.androidx.media3.exoplayer.dash)  // DASH (.mpd) streams: some episodes come this way
    implementation(libs.androidx.webkit)                 // hidden browser that finds a title's stream
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}