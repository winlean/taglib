pluginManagement {
    repositories {
        maven("https://maven.aliyun.com/repository/gradle-plugin")
        maven("https://maven.aliyun.com/repository/public")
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
        maven("https://maven.aliyun.com/repository/public")
        mavenCentral()
    }
}

rootProject.name = "taglib-consumer-verification"
