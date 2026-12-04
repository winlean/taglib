package com.zxhhyj.taglib

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class NativeTagLibBindingsTest {
    @Test
    fun resolvesLinuxAndWindowsX64Resources() {
        assertEquals("/natives/linux-x86_64/libtaglib_bridge_jni.so", jniResourcePath("Linux", "amd64"))
        assertEquals("/natives/linux-x86_64/libtaglib_bridge_jni.so", jniResourcePath("linux", "x86_64"))
        assertEquals("/natives/windows-x86_64/taglib_bridge_jni.dll", jniResourcePath("Windows 11", "amd64"))
        assertEquals("/natives/windows-x86_64/taglib_bridge_jni.dll", jniResourcePath("WINDOWS 10", "X86_64"))
    }

    @Test
    fun rejectsUnsupportedPlatforms() {
        for ((os, arch) in listOf("Linux" to "aarch64", "Windows 11" to "x86", "Mac OS X" to "x86_64", "Darwin" to "amd64")) {
            val error = assertFailsWith<UnsatisfiedLinkError> { jniResourcePath(os, arch) }
            assertTrue(error.message.orEmpty().contains("$os ($arch)"))
        }
    }
}
