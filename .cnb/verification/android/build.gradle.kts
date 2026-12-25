import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.android.application)
    // Match the producer metadata version while retaining AGP's built-in Kotlin support.
    alias(libs.plugins.kotlin.multiplatform) apply false
}

android {
    namespace = "com.zxhhyj.taglib.verification"
    compileSdk = libs.versions.android.compile.sdk.get().toInt()
    buildToolsVersion = libs.versions.android.build.tools.get()
    defaultConfig {
        applicationId = "com.zxhhyj.taglib.verification"
        minSdk = libs.versions.android.min.sdk.get().toInt()
        targetSdk = libs.versions.android.compile.sdk.get().toInt()
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }
}

dependencies {
    implementation("com.zxhhyj:taglib:${providers.gradleProperty("taglibVersion").getOrElse("1.0.0-alpha01")}")
}

tasks.register("verifyNativePackaging") {
    group = "verification"
    description = "Verifies ABI and JNI binding entries in debug and minified release APKs."
    dependsOn("assembleDebug", "assembleRelease")
    val apkDirectory = layout.buildDirectory.dir("outputs/apk")
    inputs.dir(apkDirectory)
    doLast {
        val abis = setOf("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
        for (variant in listOf("debug", "release")) {
            val apk = apkDirectory.get().dir(variant).asFile.listFiles { file -> file.extension == "apk" }!!.single()
            ZipFile(apk).use { archive ->
                for (library in listOf("libtaglib_bridge_jni.so", "libc++_shared.so")) {
                    val actual = archive.entries().asSequence()
                        .map { it.name }
                        .filter { it.startsWith("lib/") && it.endsWith("/$library") }
                        .map { it.split('/')[1] }
                        .toSet()
                    check(actual == abis) { "$apk: expected $library for $abis, found $actual" }
                }
                check(archive.entries().asSequence()
                    .filter { it.name.matches(Regex("classes[0-9]*\\.dex")) }
                    .any { archive.getInputStream(it).use { input -> input.readBytes().toString(Charsets.ISO_8859_1) }
                        .contains("Lcom/zxhhyj/taglib/NativeTagLibBindings;") }) {
                    "$apk: JNI Kotlin binding missing or obfuscated"
                }
            }
            logger.lifecycle("Verified $apk: all four ABIs and JNI binding")
        }
    }
}
