pluginManagement {
    repositories {
        maven("https://maven.eazytec-cloud.com/nexus/repository/maven-public/")
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        maven("https://maven.aliyun.com/repository/public")
        gradlePluginPortal()
        mavenCentral()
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
        maven("https://maven.eazytec-cloud.com/nexus/repository/maven-public/")
        maven("https://maven.eazytec-cloud.com/nexus/repository/maven-inner/")
        maven("https://maven.aliyun.com/repository/public")
        mavenCentral()
    }
}

rootProject.name = "taglib-ohos-consumer-verification"
