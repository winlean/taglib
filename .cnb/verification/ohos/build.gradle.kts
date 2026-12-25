plugins {
    alias(libs.plugins.kotlin.multiplatform)
}

val taglibVersion = providers.gradleProperty("taglibVersion").getOrElse("1.0.0-alpha01")
val consumerSources = file("../consumer/src")
kotlin {
    ohosArm64()
    sourceSets {
        commonMain {
            kotlin.srcDir(consumerSources.resolve("commonMain/kotlin"))
            dependencies { implementation("com.zxhhyj:taglib-ohos:$taglibVersion") }
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.core)
        }
        getByName("ohosArm64Test").kotlin.srcDir(consumerSources.resolve("nativeTest/kotlin"))
    }
}
