plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.avrvstudios.sunstrip"
    compileSdk = 37

    defaultConfig {
        // Google Play never allows this name to change after the first upload.
        applicationId = "com.avrvstudios.sunstrip"
        minSdk = 26
        targetSdk = 36
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "SERVER", "\"https://sunstrip-server.ragzvamz.workers.dev\"")
    }

    signingConfigs {
        // Public on purpose: it signs test builds only, so that each installs over the last.
        // The Google Play build uses a separate, secret key.
        create("test") {
            storeFile = file("test-key.jks"); storePassword = "sunstrip-test"
            keyAlias = "test"; keyPassword = "sunstrip-test"
        }
        // The real upload key. Only the "Google Play build" workflow has it, from GitHub's secrets.
        System.getenv("UPLOAD_KEY_FILE")?.let { path ->
            create("upload") {
                storeFile = file(path); storePassword = System.getenv("UPLOAD_PASSWORD")
                keyAlias = "upload"; keyPassword = System.getenv("UPLOAD_PASSWORD")
            }
        }
    }

    buildTypes {
        release { signingConfig = signingConfigs.findByName("upload") }
        create("beta") {
            applicationIdSuffix = ".test" // sits beside the Google Play app, never replaces it
            versionNameSuffix = "-test"
            signingConfig = signingConfigs.getByName("test")
        }
    }

    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    testOptions { unitTests { isIncludeAndroidResources = true; all { it.maxHeapSize = "3g" } } }
    androidResources { localeFilters += listOf("en", "hi", "te", "kn", "ta", "ml") }
    lint { abortOnError = true; warningsAsErrors = false }
}

dependencies {
    implementation("com.google.android.gms:play-services-location:21.3.0")
    implementation(platform("androidx.compose:compose-bom:2026.09.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.12.0")
    implementation("androidx.core:core-ktx:1.17.0")
    implementation("androidx.glance:glance-appwidget:1.2.0")
    implementation("androidx.work:work-runtime-ktx:2.11.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
    testImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
}
