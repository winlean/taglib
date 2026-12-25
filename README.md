# taglib

基于 Kotlin Multiplatform 的 TagLib 封装：只通过官方 TagLib 原生库读写音频标签与音频属性，覆盖 Android、JVM、Linux x86_64、Windows x86_64 与 OpenHarmony arm64；Wasm 目标保留同一套 API 契约并明确报告后端缺失。

- **唯一的解析后端**：读取与写入都走官方 TagLib（`TagLib.CORE_VERSION`），不降级到自写解析器。后端缺失时 `TagLib.available` 为 `false`，读取抛出 `TagLibBackendUnavailableException`，写入返回 `TagLibWriteResult.Unavailable`。
- **统一输入**：`TagLibInput` 同时支持路径（`path`）与内存字节（`bytes` 加 `fileName`），原生端优先使用路径。
- **标准化的读取结果**：`TagLibMetadata` 提供标题、艺术家、专辑、流派、歌词、编码器、时长、码率、采样率、声道数、位深，以及内嵌封面的原始字节与 MIME。
- **可区分的写入结果**：`TagLibWriteResult` 把成功、格式或能力不支持、后端不可用与失败分开，失败不会被报告成成功。
- **明确的补丁语义**：`TagLibPatch` 中 `null` 表示不修改，空字符串表示清除该字段；文本字段按读取端相同规则先去首尾空白，因此纯空白同样表示清除。
- **封面写入**：`coverBytes` 非空时用这一张 Front Cover 替换全部内嵌图片，并强制要求 `image/*` 的 `coverMimeType`；`coverBytes` 为 `null` 时不动内嵌图片。
- **严格的输入校验**：拒绝含 NUL 的文件名与字段值；内存输入遇到底层返回的非法封面 Base64 时整个结果判为无效，而不是返回半成品。

## 平台支持

| 平台 | 状态 |
| --- | --- |
| Android | 支持 |
| JVM | 支持 |
| Linux x86_64 | 支持 |
| Windows x86_64 | 部分支持 |
| OpenHarmony arm64 | 支持 |
| WebAssembly | 部分支持 |

## 导入

group 为 `com.zxhhyj`，仓库为 CNB Maven。先声明仓库：

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        maven("https://winlean.github.io/maven-repo")
        mavenCentral()
    }
}
```

模块与坐标：

| 模块 | artifactId | 用途 |
| --- | --- | --- |
| 根 KMP 模块 | `taglib` | 根元数据，KMP 项目通常只声明它 |
| JVM 变体 | `taglib-jvm` | JVM 实现，含 Linux 与 Windows 的 JNI 库资源 |
| Android 变体 | `taglib-android` | Android 实现 |
| Android JNI | `taglib-jni-android` | JNI 绑定的 AAR，被 `taglib-android` 传递依赖 |
| Linux x86_64 变体 | `taglib-linuxx64` | Linux 原生静态链接 |
| Windows x86_64 变体 | `taglib-mingwx64` | Windows 原生静态链接 |
| Wasm 变体 | `taglib-wasm-js` | 仅保留 API 契约，无原生后端 |
| OpenHarmony 根模块 | `taglib-ohos` | `ohos/` 子构建的根元数据 |
| OpenHarmony arm64 变体 | `taglib-ohos-ohosarm64` | OpenHarmony 原生静态链接 |

Kotlin Multiplatform 项目只需声明根坐标：

```kotlin
// build.gradle.kts
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("com.zxhhyj:taglib:<version>")
        }
    }
}
```

Android 端同样只需要这一个坐标，`taglib-jni-android` 会随 `taglib-android` 自动带入。

发布版本取自 `v*` tag（开发快照为 `0.1.0-SNAPSHOT`），本地构建回退 `0.0.0`，也可用 `-PtaglibVersion=<version>` 覆盖；可用版本见 [winlean/maven-repo](https://winlean.github.io/maven-repo) 与 [releases 页面](https://github.com/winlean/taglib/releases)。

## 快速开始

公开 API 都在 `com.zxhhyj.taglib` 包下，读取与写入都是 `suspend` 函数，需在协程中调用。

```kotlin
import com.zxhhyj.taglib.TagLib
import com.zxhhyj.taglib.TagLibInput

suspend fun printMetadata(path: String) {
    if (!TagLib.available) {
        println("TagLib ${TagLib.CORE_VERSION} backend is unavailable")
        return
    }
    val metadata = TagLib.read(TagLibInput(fileName = "song.flac", path = path)) ?: return
    println("${metadata.title} - ${metadata.artist}")
    println("${metadata.durationMs} ms, ${metadata.bitrateKbps} kbps, ${metadata.sampleRateHz} Hz")
    metadata.coverBytes?.let { println("cover: ${it.size} bytes, ${metadata.coverMimeType}") }
}
```

只有字节时把内容交给 `bytes`，`fileName` 用于让 TagLib 判断格式：

```kotlin
val metadata = TagLib.read(TagLibInput(fileName = "song.mp3", bytes = bytes))
```

写入标签：

```kotlin
import com.zxhhyj.taglib.TagLibPatch
import com.zxhhyj.taglib.TagLibWriteResult

suspend fun rewrite(bytes: ByteArray): ByteArray? {
    val input = TagLibInput(fileName = "song.flac", bytes = bytes)
    val result = TagLib.write(input, TagLibPatch(title = "New Title", album = "New Album", genre = ""))
    return when (result) {
        is TagLibWriteResult.Success -> result.bytes
        is TagLibWriteResult.UnsupportedFormat -> null.also { println("unsupported: ${result.reason}") }
        TagLibWriteResult.Unavailable -> null.also { println("backend unavailable") }
        is TagLibWriteResult.Failure -> null.also { println("failed: ${result.message}") }
    }
}
```

内存输入时 `TagLibWriteResult.Success.bytes` 是官方 TagLib 写出的完整文件字节，需要调用方自己保存；传入 `path` 时则原地保存，`bytes` 为 `null`，两种情况下的 `Success.metadata` 都是保存后由官方 TagLib 回读的元信息。

JVM 与 Android 还可以使用上游对象模型，`TagLibFile` 对应官方 `FileRef`，适合按需读取单个字段：

```kotlin
import com.zxhhyj.taglib.TagLibFile

fun printAudioProperties(bytes: ByteArray) {
    TagLibFile.open(bytes, "song.flac").use { file ->
        val audio = file.audioProperties ?: return@use
        println("${audio.lengthMs} ms, ${audio.bitrateKbps} kbps, ${audio.sampleRateHz} Hz")
        println("${audio.channels} ch, ${audio.bitDepth} bit")
        println(file.tag?.title)
        println(file.property("ALBUM"))
        println(file.coverMimeType())
    }
}
```

也可以直接从路径打开：`TagLibFile.open(path)`。`TagLibTag` 提供标题、艺术家、专辑、流派、注释、年份与音轨，`TagLibAudioProperties` 提供时长、码率、采样率、声道数与位深。

## 构建与测试

需要 JDK 17 或更高版本，仓库自带 Gradle wrapper；构建 Android 目标还需要 Android SDK、NDK 与 CMake。

CI 把常见流程按目标封装，命令与 `.cnb.yml` 中的步骤一致：

```sh
bash .cnb/scripts/ci/build.sh jvm        # :jvmTest 与 :compileKotlinWasmJs
bash .cnb/scripts/ci/build.sh linuxX64   # 构建 TagLib 静态库后运行 :linuxX64Test
bash .cnb/scripts/ci/build.sh android    # :assembleAndroidMain 与 JNI AAR，并校验四个 ABI
bash .cnb/scripts/ci/windows.sh          # 链接 Windows JNI 与原生测试程序
bash .cnb/scripts/ci/ohos.sh             # 构建 OpenHarmony 原生库并链接测试
bash .cnb/scripts/ci/release.sh stage <version>    # 把全部变体暂存到本地 Maven 仓库
```

直接调用 Gradle 的常用任务：

- `:jvmTest`：运行 JVM 测试。
- `:compileKotlinWasmJs`：编译 Wasm 目标，验证 API 契约保持可用。
- `:linuxX64Test`：生成 cinterop 绑定、链接并运行 Linux 原生测试。
- `:linkDebugTestMingwX64`：在 Linux 上链接 Windows 测试程序，只链接不运行。
- `:assembleAndroidMain`：打包 KMP 的 Android 产物 `build/outputs/aar/taglib.aar`。
- `:jni-android:assembleRelease`：打包 Android JNI 的 AAR `jni-android/build/outputs/aar/jni-android-release.aar`。
- `:verifyJvmNativeResources`：校验 JVM 资源内两个平台的 JNI 库都已就位。
- `:publishAllPublicationsToStagingRepository`：把全部发布变体发布到本地暂存仓库。

`:linuxX64Test` 与 `:linkDebugTestMingwX64` 依赖 `build/native/<target>/lib` 下的静态库，需要先用 CMake 构建；`.cnb/scripts/ci/build.sh linuxX64` 与 `.cnb/scripts/ci/windows.sh` 已经封装了这一步。

构建开关：

- `-PtaglibVersion=`：覆盖发布版本，未设置时用构建脚本内的默认值。
- `-PtaglibAndroid=`：是否启用 Android 目标，默认 `true`。
- `-PtaglibNative=`：是否启用 `linuxX64` 与 `mingwX64`，默认 `true`。
- `-PtaglibNativeTarget=`：只构建单个原生目标，取值为 `all`、`linuxX64`、`mingwX64`，默认 `all`。
- `-PtaglibNativeDir=`：测试时改用外部目录的 JNI 库，而不是 jar 内资源。
- `-PstagingRepoUrl=`：覆盖暂存仓库地址，默认 `build/maven-staging`。
- `-PpublishRepoUrl=`：覆盖发布仓库地址（默认静态仓库见 `winlean/maven-repo`）。

`.cnb/verification/` 下是三个独立的消费方构建，用来验证已发布的 Maven 制品本身（而不是源码树）可以正常使用，通过 `-PverificationRepo=<仓库地址>` 与 `-PtaglibVersion=<版本>` 指向待验证的仓库：

- `.cnb/verification/consumer`：Kotlin Multiplatform 消费方，覆盖 JVM、Linux x86_64、Windows x86_64 与 Wasm，任务为 `:jvmTest`、`:linuxX64Test`、`:linkDebugTestMingwX64`、`:compileKotlinWasmJs`，并断言 JVM 侧在没有额外 `taglibNativeDir` 的前提下就能加载随 jar 分发的原生库。
- `.cnb/verification/android`：Android 应用消费方，`verifyNativePackaging` 在 debug 与开启 minify 的 release 两个 APK 上检查四个 ABI 的 `libtaglib_bridge_jni.so` 与 `libc++_shared.so` 都已打包，并确认经 R8 混淆后 JNI 绑定类 `NativeTagLibBindings` 仍然保留。
- `.cnb/verification/ohos`：OpenHarmony 消费方，用 `:linkDebugTestOhosArm64` 确认 `taglib-ohos` 变体可以链接。

## 许可证

本项目基于 [MIT 许可证](<LICENSE>)。
