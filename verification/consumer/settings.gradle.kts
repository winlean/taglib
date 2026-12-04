pluginManagement {
    repositories {
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") { from(files("../../gradle/libs.versions.toml")) }
    }
    val verificationRepo = providers.gradleProperty("verificationRepo").getOrElse("https://maven.cnb.cool/zxhhyj.com/maven/-/packages/")
    repositories {
        exclusiveContent {
            forRepository { maven { url = uri(verificationRepo) } }
            filter { includeGroup("com.zxhhyj") }
        }
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        mavenCentral()
    }
}

rootProject.name = "taglib-consumer-verification"
