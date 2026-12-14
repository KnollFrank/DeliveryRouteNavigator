plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "de.deliveryroutenavigator"
    compileSdk {
        version = release(37)
    }
    buildFeatures {
        buildConfig = true
        viewBinding = true
        resValues = true
    }
    defaultConfig {
        applicationId = "de.deliveryroutenavigator"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }
    androidResources {
        noCompress += listOf("png", "mwm", "ttf", "packed_polygons.bin")
    }
}

dependencies {
    implementation(libs.organicmaps.sdk)
    implementation(libs.organicmaps.world)
    implementation(libs.play.services.location)
    implementation(libs.activity.ktx)
    implementation(libs.appcompat)
    implementation(libs.constraintlayout)
    implementation(libs.material)
    // FK-TODO: remove okhttp dependency
    implementation(libs.okhttp)

    testImplementation(libs.junit)

    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)

    coreLibraryDesugaring(libs.desugar.jdk.libs)
}