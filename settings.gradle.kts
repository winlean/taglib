pluginManagement {
    repositories {
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        maven("https://mirrors.cloud.tencent.com/nexus/repository/maven-public/")
        google()
        mavenCentral()
    }
}

if (providers.gradleProperty("taglibAndroid").map(String::toBooleanStrict).getOrElse(true)) {
    include(":jni-android")
}

rootProject.name = "taglib"
