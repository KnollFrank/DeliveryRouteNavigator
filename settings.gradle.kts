import java.util.Properties

pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}
plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

val localProperties = Properties().apply {
    val file = File(settingsDir, "local.properties")
    if (file.isFile) {
        file.inputStream().use { load(it) }
    }
}

val sdkRepository: String? =
    providers.gradleProperty("sdkRepository").orNull?.takeIf { it.isNotBlank() }
        ?: localProperties.getProperty("sdkRepository")?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable("SDK_REPOSITORY").orNull?.takeIf { it.isNotBlank() }

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        if (sdkRepository != null) {
            exclusiveContent {
                forRepository {
                    maven {
                        url = if (sdkRepository.contains("://")) {
                            uri(sdkRepository)
                        } else {
                            file(sdkRepository).toURI()
                        }
                    }
                }
                filter { includeGroup("app.organicmaps.sdk") }
            }
        }
        google()
        mavenCentral()
        // If sdkRepository is not configured (via -PsdkRepository, local.properties, or SDK_REPOSITORY),
        // fall back to mavenLocal(). The local publication must match organicmapsSdkVersion in libs.versions.toml.
        if (sdkRepository == null) mavenLocal()
    }
}

rootProject.name = "DeliveryRouteNavigator"
include(":app")