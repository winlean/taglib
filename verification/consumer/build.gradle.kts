import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl

plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

val taglibVersion = providers.gradleProperty("taglibVersion").getOrElse("1.0.0-alpha01")

@OptIn(ExperimentalWasmDsl::class)
kotlin {
    jvm()
    linuxX64()
    mingwX64()
    wasmJs { browser() }
    applyDefaultHierarchyTemplate()
    sourceSets {
        commonMain.dependencies {
            implementation("com.zxhhyj:taglib:$taglibVersion")
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.core)
        }
    }
}
