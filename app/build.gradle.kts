import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
}

val localProperties = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) {
        file.inputStream().use { load(it) }
    }
}

fun signingProp(localPropKey: String, envKey: String): String? =
    providers.gradleProperty(localPropKey).orNull?.takeIf { it.isNotBlank() }
        ?: localProperties.getProperty(localPropKey)?.takeIf { it.isNotBlank() }
        ?: System.getenv(envKey)?.takeIf { it.isNotBlank() }

val releaseStoreFilePath = signingProp("release.storeFile", "RELEASE_STORE_FILE")
val releaseStorePassword = signingProp("release.storePassword", "RELEASE_STORE_PASSWORD")
val releaseKeyAlias = signingProp("release.keyAlias", "RELEASE_KEY_ALIAS")
val releaseKeyPassword = signingProp("release.keyPassword", "RELEASE_KEY_PASSWORD")

val appUpdateMetadataUrl = providers.gradleProperty("appUpdateMetadataUrl")
    .orElse("https://github.com/KnollFrank/DeliveryRouteNavigator-Releases/releases/latest/download/update.json")
    .get()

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
        versionName = "1.0.0"

        buildConfigField(
            "String",
            "APP_UPDATE_METADATA_URL",
            "\"${appUpdateMetadataUrl.replace("\\", "\\\\").replace("\"", "\\\"")}\""
        )

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        javaCompileOptions {
            annotationProcessorOptions {
                arguments += mapOf("room.schemaLocation" to "$projectDir/schemas")
            }
        }
    }
    signingConfigs {
        if (releaseStoreFilePath != null
            && releaseStorePassword != null
            && releaseKeyAlias != null
            && releaseKeyPassword != null
        ) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFilePath)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }
    buildTypes {
        release {
            ndk {
                abiFilters += "arm64-v8a"
            }
            signingConfigs.findByName("release")?.let {
                signingConfig = it
            }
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
    implementation(libs.viewpager2)
    implementation(libs.material)
    implementation(libs.guava)
    implementation(libs.jsprit.core)
    implementation(libs.room.runtime)
    implementation(libs.camera.core)
    implementation(libs.camera.camera2)
    implementation(libs.camera.lifecycle)
    implementation(libs.camera.view)
    implementation(libs.camera.mlkit.vision)
    implementation(libs.concurrent.futures)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.mlkit.entity.extraction)

    annotationProcessor(libs.room.compiler)

    testImplementation(libs.junit)

    androidTestImplementation(libs.espresso.core)
    androidTestImplementation(libs.ext.junit)
    androidTestImplementation(libs.room.testing)

    coreLibraryDesugaring(libs.desugar.jdk.libs)
}