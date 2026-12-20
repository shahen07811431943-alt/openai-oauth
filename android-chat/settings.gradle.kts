pluginManagement {
    repositories {
        google()
        // Google-hosted mirror reduces reliance on Maven Central during rate limiting.
        maven {
            url = uri("https://maven-central.storage-download.googleapis.com/maven2")
        }
        gradlePluginPortal()
        mavenCentral()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        // Fallback mirror for Maven Central artifacts (including Kotlin dependencies).
        maven {
            url = uri("https://maven-central.storage-download.googleapis.com/maven2")
        }
        mavenCentral()
    }
}
rootProject.name = "OpenAIChatAndroid"
include(":app")
