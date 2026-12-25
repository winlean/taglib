pluginManagement {
    repositories {
        val isGitHubActions = providers.environmentVariable("GITHUB_ACTIONS").orNull == "true"
        if (!isGitHubActions) {
            maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        }
        google()
        if (isGitHubActions) {
            maven("https://maven-central.storage-download.googleapis.com/maven2")
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") { from(files("../../../gradle/libs.versions.toml")) }
    }
    repositories {
        val isGitHubActions = providers.environmentVariable("GITHUB_ACTIONS").orNull == "true"
        exclusiveContent {
            forRepository {
                maven {
                    url = uri(providers.gradleProperty("verificationRepo").getOrElse(
                        "https://winlean.github.io/maven-repo",
                    ))
                }
            }
            filter { includeGroup("com.zxhhyj") }
        }
        if (!isGitHubActions) {
            maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        }
        google()
        if (isGitHubActions) {
            maven("https://maven-central.storage-download.googleapis.com/maven2")
        }
        mavenCentral()
    }
}

rootProject.name = "taglib-android-consumer"
