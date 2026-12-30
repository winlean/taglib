# taglib

基于 Kotlin Multiplatform 的官方 TagLib 封装（`TagLib.CORE_VERSION`）：读写音频标签与音频属性，覆盖 Android、JVM、Linux x86_64、Windows x86_64 与 OpenHarmony arm64（Wasm 保留相同 API 契约并报告后端缺失）。所有读写直接走官方 TagLib，不降级到自写解析器。

## 示例

公开 API 位于 `com.zxhhyj.taglib`，统一通过 `TagLibInput` 传入 `path` 或内存 `bytes`（见 [TagLib.kt](src/commonMain/kotlin/com/zxhhyj/taglib/TagLib.kt)）：

```kotlin
import com.zxhhyj.taglib.TagLib
import com.zxhhyj.taglib.TagLibInput
import com.zxhhyj.taglib.TagLibPatch
import com.zxhhyj.taglib.TagLibWriteResult

suspend fun inspectAndUpdate(bytes: ByteArray) {
    if (!TagLib.available) return

    val metadata = TagLib.read(TagLibInput(fileName = "song.flac", bytes = bytes)) ?: return
    println("${metadata.title} - ${metadata.artist} (${metadata.durationMs} ms, ${metadata.sampleRateHz} Hz)")

    // null 表示保持不变，"" 或纯空白表示清除该字段；coverBytes 可替换内嵌封面
    when (val result = TagLib.write(
        input = TagLibInput(fileName = "song.flac", bytes = bytes),
        patch = TagLibPatch(title = "New Title", genre = "")
    )) {
        is TagLibWriteResult.Success -> println("saved: ${result.metadata.title}") // 内存输入返回 result.bytes
        is TagLibWriteResult.UnsupportedFormat -> println("unsupported: ${result.reason}")
        TagLibWriteResult.Unavailable -> println("backend unavailable")
        is TagLibWriteResult.Failure -> println("failed: ${result.message}")
    }
}
```

JVM 与 Android 端也可使用 `TagLibFile.open(path)` / `TagLibFile.open(bytes, "song.flac")` 按需读取 `audioProperties` 与单个标签属性。

## 接入

快照版本从 https://winlean.github.io/maven-repo 获取，正式版本见 [Releases](https://github.com/winlean/taglib/releases)：

```kotlin
// settings.gradle.kts
dependencyResolutionManagement {
    repositories {
        maven("https://winlean.github.io/maven-repo")
        mavenCentral()
    }
}
```

```kotlin
// build.gradle.kts
kotlin {
    sourceSets {
        commonMain.dependencies {
            implementation("com.zxhhyj:taglib:0.1.0-SNAPSHOT")
        }
    }
}
```

Android 会自动传递引入含四架构 `.so` 的 JNI AAR，JVM jar 内置 Linux 与 Windows JNI 库；OpenHarmony `ohosArm64` 改用 `com.zxhhyj:taglib-ohos`。

## 许可证

基于 [MIT License](LICENSE) 开源。
