import java.util.Properties

plugins {
    `maven-publish`
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

group = "com.zxhhyj"
version = providers.gradleProperty("taglibVersion").getOrElse("1.0.0-alpha01")

val shared = project.file("..")
val nativeSource = shared.resolve("src/androidMain/jni")
val bridgeHeaders = shared.resolve("src/nativeInterop/cpp")
val nativeOutput = layout.buildDirectory.dir("native/ohosArm64")
val toolchain = project.file("cmake/ohos-toolchain.cmake")
val konanLocation = layout.buildDirectory.file("konan.txt")
val konanData = providers.gradleProperty("konan.data.dir")
    .orElse(providers.environmentVariable("KONAN_DATA_DIR"))
    .map { project.file(it) }.getOrElse(File(System.getProperty("user.home"), ".konan"))
val hostOs = System.getProperty("os.name").lowercase()
val hostArch = System.getProperty("os.arch").lowercase()
val hostKey = when {
    hostOs.startsWith("linux") && hostArch in listOf("amd64", "x86_64") -> "linux_x64"
    hostOs.startsWith("windows") && hostArch in listOf("amd64", "x86_64") -> "mingw_x64"
    hostOs.startsWith("mac") && hostArch in listOf("amd64", "x86_64") -> "macos_x64"
    hostOs.startsWith("mac") && hostArch in listOf("aarch64", "arm64") -> "macos_arm64"
    else -> error("Unsupported OHOS Kotlin/Native host: $hostOs $hostArch")
}
val cmake = providers.gradleProperty("taglib.cmake").getOrElse("cmake")
val ninja = providers.gradleProperty("taglib.ninja").getOrElse("ninja")
val nativeInputs = files(
    nativeSource.resolve("CMakeLists.txt"),
    toolchain,
    fileTree(bridgeHeaders),
    fileTree(shared.resolve("upstream/taglib")) { exclude(".git", "**/.git") },
)
val nativeLibraries = nativeOutput.map { listOf(it.file("lib/libtaglib_bridge_core.a"), it.file("lib/libtag.a")) }

val configureTagLibOhos = tasks.register<Exec>("configureTagLibOhos") {
    dependsOn("downloadKotlinNativeDistribution")
    inputs.files(nativeInputs, konanLocation)
    inputs.property("konanData", konanData.absolutePath)
    inputs.property("cmake", cmake)
    inputs.property("ninja", ninja)
    outputs.files(nativeOutput.map { listOf(it.file("CMakeCache.txt"), it.file("build.ninja")) })
    doFirst {
        val konanHome = File(konanLocation.get().asFile.readText().trim())
        val propertiesFile = konanHome.resolve("konan/konan.properties")
        val properties = Properties().apply { propertiesFile.inputStream().use { load(it) } }
        fun dependency(key: String): File {
            val value = checkNotNull(properties.getProperty(key)) { "Missing $key in $propertiesFile" }
            val directory = File(value).let { if (it.isAbsolute) it else konanData.resolve("dependencies/$value") }
            check(directory.isDirectory) { "Missing Kotlin/Native OHOS dependency: $directory" }
            return directory
        }
        val llvm = dependency("llvmOhos.$hostKey")
        val sysroot = dependency("targetSysRoot.ohos_arm64")
        commandLine(
            cmake, "-S", nativeSource.absolutePath, "-B", nativeOutput.get().asFile.absolutePath,
            "-G", "Ninja", "-DCMAKE_MAKE_PROGRAM=$ninja",
            "-DCMAKE_TOOLCHAIN_FILE=${toolchain.invariantSeparatorsPath}",
            "-DTAGLIB_OHOS_LLVM=${llvm.invariantSeparatorsPath}", "-DTAGLIB_OHOS_SYSROOT=${sysroot.invariantSeparatorsPath}",
            "-DTAGLIB_BUILD_JNI=OFF", "-DWITH_ZLIB=ON", "-DCMAKE_BUILD_TYPE=Release",
        )
    }
}

val buildTagLibOhos = tasks.register<Exec>("buildTagLibOhos") {
    dependsOn(configureTagLibOhos)
    inputs.files(nativeInputs, configureTagLibOhos)
    outputs.files(nativeLibraries)
    commandLine(cmake, "--build", nativeOutput.get().asFile.absolutePath,
        "--target", "taglib_bridge_core", "--parallel", "4")
}

kotlin {
    explicitApi()

    ohosArm64 {
        compilations.getByName("main").cinterops.create("taglibbridge") {
            definitionFile.set(project.file("src/nativeInterop/cinterop/taglib_bridge.def"))
            includeDirs(bridgeHeaders)
            extraOpts("-libraryPath", nativeOutput.get().dir("lib").asFile.absolutePath)
        }
    }
    sourceSets {
        commonMain {
            kotlin.srcDir(shared.resolve("src/commonMain/kotlin"))
            resources.srcDir(shared.resolve("src/commonMain/resources"))
            dependencies {
                implementation(libs.kotlinx.coroutines.core)
                implementation(libs.kotlinx.serialization.json)
            }
        }
        commonTest {
            kotlin.srcDir(shared.resolve("src/commonTest/kotlin"))
            dependencies { implementation(libs.kotlin.test) }
        }
        getByName("ohosArm64Main").kotlin.srcDir(shared.resolve("src/nativeMain/kotlin"))
        getByName("ohosArm64Test").kotlin.srcDir(shared.resolve("src/nativeTest/kotlin"))
    }
}

tasks.matching { it.name == "cinteropTaglibbridgeOhosArm64" }.configureEach {
    dependsOn(buildTagLibOhos)
    inputs.files(nativeLibraries)
}

tasks.withType<org.gradle.jvm.tasks.Jar>().configureEach {
    if (name.endsWith("SourcesJar", ignoreCase = true)) {
        from(shared.resolve("src/commonMain/resources/META-INF")) { into("META-INF") }
    }
}

publishing {
    repositories {
        maven {
            name = "staging"
            url = uri(providers.gradleProperty("stagingRepoUrl").getOrElse(
                shared.resolve("build/maven-staging").toURI().toString(),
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
