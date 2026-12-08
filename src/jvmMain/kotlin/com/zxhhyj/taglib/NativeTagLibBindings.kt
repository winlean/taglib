package com.zxhhyj.taglib

import java.nio.file.Files
import java.nio.file.Paths

/**
 * 桌面 JVM 的 JNI 绑定：加载随平台分发的 taglib_bridge_jni。
 *
 * 与 Android 共用同一份 jni.cpp，因此签名完全一致；区别只在库从哪里加载。
 * Desktop JVM binding loading taglib_bridge_jni; it shares jni.cpp with Android so the signatures match exactly.
 */
public object NativeTagLibBindings {

    // 必须在对象初始化时就加载：external 方法一被调用就需要库已就位，
    // 懒加载会让「第一次调用」和「加载」之间产生竞态。
    // Load eagerly: any external call needs the library already mapped, and lazy loading races that first call.
    public val loadFailure: Throwable? = try {
        loadNativeLibrary()
        null
    } catch (error: LinkageError) {
        error
    } catch (error: Exception) {
        error
    }

    @JvmStatic
    public external fun versionNative(): String

    @JvmStatic
    public external fun readNative(path: String?, fileName: String, bytes: ByteArray?): ByteArray?

    @JvmStatic
    public external fun writePathNative(path: String, patchJson: String): ByteArray?

    @JvmStatic
    public external fun writeMemoryNative(fileName: String, bytes: ByteArray, patchJson: String): ByteArray?

    // ---- 句柄式 API：jlong 就是官方 TagLib 的 FileRef ----

    @JvmStatic
    public external fun openPathHandleNative(path: String): Long

    @JvmStatic
    public external fun openMemoryHandleNative(fileName: String, bytes: ByteArray): Long

    @JvmStatic
    public external fun tagTextNative(handle: Long, field: Int): String?

    @JvmStatic
    public external fun tagIntNative(handle: Long, field: Int): Int

    @JvmStatic
    public external fun audioIntNative(handle: Long, field: Int): Int

    @JvmStatic
    public external fun propertiesTextNative(handle: Long, key: String): String?

    @JvmStatic
    public external fun coverNative(handle: Long): ByteArray?

    @JvmStatic
    public external fun coverMimeNative(handle: Long): String?

    @JvmStatic
    public external fun closeHandleNative(handle: Long)
}

private fun loadNativeLibrary() {
    val resourcePath = jniResourcePath(System.getProperty("os.name", ""), System.getProperty("os.arch", ""))
    val fileName = resourcePath.substringAfterLast('/')
    val resource = NativeTagLibBindings::class.java.getResource(resourcePath)
    if (resource != null) {
        val directory = Files.createTempDirectory("taglib-")
        directory.toFile().deleteOnExit()
        val library = directory.resolve(fileName)
        library.toFile().deleteOnExit()
        resource.openStream().use { Files.copy(it, library) }
        System.load(library.toAbsolutePath().toString())
        return
    }

    val developmentDirectory = System.getProperty("taglibNativeDir")?.takeIf { it.isNotBlank() }
        ?: throw UnsatisfiedLinkError("Missing bundled TagLib JNI library $resourcePath")
    val library = Paths.get(developmentDirectory).resolve(fileName).toAbsolutePath()
    System.load(library.toString())
}

internal fun jniResourcePath(osName: String, osArch: String): String {
    if (osArch.equals("amd64", ignoreCase = true) || osArch.equals("x86_64", ignoreCase = true)) {
        if (osName.equals("Linux", ignoreCase = true)) {
            return "/natives/linux-x86_64/libtaglib_bridge_jni.so"
        }
        if (osName.startsWith("Windows", ignoreCase = true)) {
            return "/natives/windows-x86_64/taglib_bridge_jni.dll"
        }
    }
    throw UnsatisfiedLinkError("Unsupported TagLib JVM platform: $osName ($osArch). Supported platforms: Linux x86_64, Windows x86_64")
}
