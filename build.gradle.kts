import com.android.build.api.dsl.KotlinMultiplatformAndroidLibraryTarget
import org.gradle.api.publish.PublishingExtension
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    `maven-publish`
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.kmp.library) apply false
}

group = "com.zxhhyj"
version = providers.gradleProperty("taglibVersion").getOrElse("1.0.0-alpha01")

val jvmNativeResources = layout.buildDirectory.dir("generated/jvmNativeResources")
val jvmNativeFiles = mapOf(
    "linux-x86_64/libtaglib_bridge_jni.so" to layout.buildDirectory.file("native/jvm/linuxX64/libtaglib_bridge_jni.so"),
    "windows-x86_64/taglib_bridge_jni.dll" to layout.buildDirectory.file("native/jvm/mingwX64/taglib_bridge_jni.dll"),
)
val prepareJvmNativeResources = tasks.register<Sync>("prepareJvmNativeResources") {
    into(jvmNativeResources)
    jvmNativeFiles.forEach { (resource, binary) ->
        from(binary) { into("natives/${resource.substringBeforeLast('/')}") }
    }
}
val verifyJvmNativeResources = tasks.register("verifyJvmNativeResources") {
    dependsOn(prepareJvmNativeResources)
    inputs.dir(jvmNativeResources)
    doLast {
        jvmNativeFiles.keys.forEach { resource ->
            check(jvmNativeResources.get().file("natives/$resource").asFile.length() > 0) {
                "Missing packaged JVM native library: $resource"
            }
        }
    }
}

val withAndroid = providers.gradleProperty("taglibAndroid").map(String::toBooleanStrict).getOrElse(true)
val withNative = providers.gradleProperty("taglibNative").map(String::toBooleanStrict).getOrElse(true)
val nativeTarget = providers.gradleProperty("taglibNativeTarget").getOrElse("all")
require(nativeTarget in setOf("all", "linuxX64", "mingwX64")) { "Unsupported TagLib native target: $nativeTarget" }

if (withAndroid) {
    apply(plugin = "com.android.kotlin.multiplatform.library")
}

@OptIn(ExperimentalWasmDsl::class)
kotlin {
    explicitApi()

    if (withAndroid) {
        extensions.configure<KotlinMultiplatformAndroidLibraryTarget>("android") {
            namespace = "com.zxhhyj.taglib"
            compileSdk = libs.versions.android.compile.sdk.get().toInt()
            minSdk = libs.versions.android.min.sdk.get().toInt()
            compilerOptions { jvmTarget.set(JvmTarget.JVM_17) }
            withHostTest {}
        }
    }

    jvm()

    wasmJs { browser() }

    val nativeTargets = if (withNative) {
        listOfNotNull(
            if (nativeTarget == "all" || nativeTarget == "linuxX64") linuxX64() else null,
            if (nativeTarget == "all" || nativeTarget == "mingwX64") mingwX64() else null,
        )
    } else emptyList()

    nativeTargets.forEach { target ->
        target.compilations.getByName("main").cinterops.create("taglibbridge") {
            definitionFile.set(project.file("src/nativeInterop/cinterop/taglib_bridge.def"))
            includeDirs(project.file("src/nativeInterop/cpp"))
            extraOpts("-libraryPath", layout.buildDirectory.dir("native/${target.name}/lib").get().asFile.absolutePath)
        }
    }

    applyDefaultHierarchyTemplate()
    sourceSets {
        commonMain.dependencies {
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
        }
        commonTest.dependencies { implementation(libs.kotlin.test) }
        jvmMain { resources.srcDir(prepareJvmNativeResources) }
        if (withAndroid) {
            getByName("androidMain").dependencies { implementation(projects.jniAndroid) }
        }
    }
}

mapOf("LinuxX64" to "linuxX64", "MingwX64" to "mingwX64").forEach { (taskSuffix, target) ->
    tasks.matching { it.name == "cinteropTaglibbridge$taskSuffix" }.configureEach {
        inputs.files(layout.buildDirectory.dir("native/$target/lib").map {
            listOf(it.file("libtaglib_bridge_core.a"), it.file("libtag.a"), it.file("libz.a"))
        })
    }
}

tasks.matching { it.name.startsWith("publishJvmPublicationTo") }.configureEach {
    dependsOn(verifyJvmNativeResources)
}

tasks.withType<Test>().configureEach {
    providers.gradleProperty("taglibNativeDir").orNull?.let {
        systemProperty("taglibNativeDir", it)
        inputs.files(fileTree(it) {
            include("libtaglib_bridge_jni.so", "taglib_bridge_jni.dll", "libtaglib_bridge_jni.dylib")
        })
    }
}

allprojects {
    tasks.withType<org.gradle.jvm.tasks.Jar>().configureEach {
        if (name.endsWith("SourcesJar", ignoreCase = true) || name == "sourceReleaseJar") {
            from(rootProject.file("src/commonMain/resources/META-INF")) { into("META-INF") }
            if (name == "jvmSourcesJar") {
                from(rootProject.file("src/jvmMain/resources/META-INF")) { into("META-INF") }
            }
        }
    }
    plugins.withId("maven-publish") {
        extensions.configure<PublishingExtension> {
            repositories {
                maven {
                    name = "staging"
                    url = uri(providers.gradleProperty("stagingRepoUrl").getOrElse(
                        rootProject.layout.buildDirectory.dir("maven-staging").get().asFile.toURI().toString(),
                    ))
                }
                maven {
                    name = "cnb"
                    url = uri(providers.gradleProperty("publishRepoUrl").getOrElse("https://maven.cnb.cool/zxhhyj.com/maven/-/packages/"))
                    credentials {
                        username = "cnb"
                        password = providers.environmentVariable("CNB_TOKEN").orNull
                    }
                }
            }
        }
    }
}
