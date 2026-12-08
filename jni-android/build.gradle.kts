import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.publish.PublishingExtension

if (providers.gradleProperty("taglibAndroid").map(String::toBooleanStrict).getOrElse(true)) {
    apply(plugin = "com.android.library")
    apply(plugin = "maven-publish")

    group = rootProject.group
    version = rootProject.version

    extensions.configure<LibraryExtension> {
        namespace = "com.zxhhyj.taglib.nativebridge"
        compileSdk = libs.versions.android.compile.sdk.get().toInt()
        buildToolsVersion = libs.versions.android.build.tools.get()
        ndkVersion = libs.versions.android.ndk.get()
        defaultConfig {
            minSdk = libs.versions.android.min.sdk.get().toInt()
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
                version = libs.versions.android.cmake.get()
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

    extensions.configure<PublishingExtension> {
        publications {
            register<MavenPublication>("release") {
                artifactId = "taglib-jni-android"
                afterEvaluate { from(components["release"]) }
            }
        }
    }
}
