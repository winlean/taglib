pluginManagement {
    repositories {
        val isGitHubActions = providers.environmentVariable("GITHUB_ACTIONS").orNull == "true"
        maven("https://maven.eazytec-cloud.com/nexus/repository/maven-public/") {
            content {
                includeVersionByRegex("org\\.jetbrains\\.kotlin(\\..+)?", ".*", ".+-\\d+\\.\\d+\\.\\d+-\\d+")
            }
        }
        if (!isGitHubActions) {
            maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        }
        if (isGitHubActions) {
            maven("https://maven-central.storage-download.googleapis.com/maven2")
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        val isGitHubActions = providers.environmentVariable("GITHUB_ACTIONS").orNull == "true"
        maven("https://maven.eazytec-cloud.com/nexus/repository/maven-public/") {
            content {
                includeVersionByRegex("org\\.jetbrains\\.kotlin", ".*", ".+-\\d+\\.\\d+\\.\\d+-\\d+")
                includeVersionByRegex("org\\.jetbrains\\.kotlinx", ".*", ".+-\\d+\\.\\d+\\.\\d+-\\d+")
            }
        }
        maven("https://maven.eazytec-cloud.com/nexus/repository/maven-inner/") {
            content {
                includeVersionByRegex("org\\.jetbrains\\.kotlin", ".*", ".+-\\d+\\.\\d+\\.\\d+-\\d+")
                includeVersionByRegex("org\\.jetbrains\\.kotlinx", ".*", ".+-\\d+\\.\\d+\\.\\d+-\\d+")
            }
        }
        if (!isGitHubActions) {
            maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        }
        if (isGitHubActions) {
            maven("https://maven-central.storage-download.googleapis.com/maven2")
        }
        mavenCentral()
    }
}

rootProject.name = "taglib-ohos"
