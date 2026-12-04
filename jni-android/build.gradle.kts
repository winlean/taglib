plugins {
    id("com.android.library")
    `maven-publish`
}

group = rootProject.group
version = rootProject.version

android {
    namespace = "com.zxhhyj.taglib.nativebridge"
    compileSdk = libs.versions.androidCompileSdk.get().toInt()
    buildToolsVersion = libs.versions.androidBuildTools.get()
    ndkVersion = libs.versions.androidNdk.get()
    defaultConfig {
        minSdk = libs.versions.androidMinSdk.get().toInt()
        consumerProguardFiles("consumer-rules.pro")
        ndk { abiFilters.addAll(listOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")) }
        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=c++_shared")
                targets += "taglib_bridge_jni"
            }
        }
    }
    externalNativeBuild {
        cmake {
            path = file("../src/androidMain/jni/CMakeLists.txt")
            version = libs.versions.androidCmake.get()
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    publishing {
        singleVariant("release") { withSourcesJar() }
    }
}

publishing {
    publications {
        register<MavenPublication>("release") {
            artifactId = "taglib-jni-android"
            afterEvaluate { from(components["release"]) }
        }
    }
}
