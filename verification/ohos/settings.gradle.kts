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
    versionCatalogs {
        create("libs") { from(files("../../ohos/gradle/libs.versions.toml")) }
    }
    val verificationRepo = providers.gradleProperty("verificationRepo").getOrElse("https://maven.cnb.cool/zxhhyj.com/maven/-/packages/")
    repositories {
        exclusiveContent {
            forRepository { maven { url = uri(verificationRepo) } }
            filter { includeGroup("com.zxhhyj") }
        }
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

rootProject.name = "taglib-ohos-consumer-verification"
