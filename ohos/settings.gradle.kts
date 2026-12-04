pluginManagement {
    repositories {
        maven("https://maven.eazytec-cloud.com/nexus/repository/maven-public/") {
            content {
                includeVersionByRegex("org\\.jetbrains\\.kotlin(\\..+)?", ".*", ".+-\\d+\\.\\d+\\.\\d+-\\d+")
            }
        }
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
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
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        mavenCentral()
    }
}

rootProject.name = "taglib-ohos"
