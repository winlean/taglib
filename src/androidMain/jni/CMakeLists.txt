# TagLib 绑定库的 Android/JVM JNI 构建：上游源码来自 git submodule（upstream/taglib），
# 我们的 C 桥在 src/nativeInterop/cpp，二者一起静态链接进同一个 JNI 动态库。
cmake_minimum_required(VERSION 3.22)
project(taglib_bridge LANGUAGES C CXX)

set(CMAKE_CXX_STANDARD 17)
set(CMAKE_CXX_STANDARD_REQUIRED ON)
set(CMAKE_POSITION_INDEPENDENT_CODE ON)

option(WITH_ZLIB "Enable compressed TagLib metadata" ON)
option(TAGLIB_BUILD_JNI "Build the JNI shared library" ON)
set(BUILD_SHARED_LIBS OFF CACHE BOOL "" FORCE)
set(BUILD_TESTING OFF CACHE BOOL "" FORCE)
set(BUILD_EXAMPLES OFF CACHE BOOL "" FORCE)
set(BUILD_BINDINGS OFF CACHE BOOL "" FORCE)
set(VISIBILITY_HIDDEN ON CACHE BOOL "" FORCE)
foreach(feature APE ASF DSF MATROSKA MOD MP4 RIFF SHORTEN TRUEAUDIO VORBIS)
    set(WITH_${feature} ON CACHE BOOL "" FORCE)
endforeach()

if(WITH_ZLIB)
    find_package(ZLIB REQUIRED)
endif()

set(root "${CMAKE_CURRENT_SOURCE_DIR}/../../..")
add_subdirectory("${root}/upstream/taglib" taglib)

add_library(taglib_bridge_core STATIC "${root}/src/nativeInterop/cpp/taglib_bridge.cpp")
target_include_directories(taglib_bridge_core PUBLIC "${root}/src/nativeInterop/cpp")
target_include_directories(taglib_bridge_core PRIVATE
    "${root}/upstream/taglib/taglib"
    "${root}/upstream/taglib/taglib/toolkit"
    "${root}/upstream/taglib/taglib/mpeg/id3v2"
    "${root}/upstream/taglib/taglib/riff"
    "${CMAKE_CURRENT_BINARY_DIR}/taglib"
)
if(WITH_ZLIB)
    target_link_libraries(taglib_bridge_core PUBLIC tag ZLIB::ZLIB)
else()
    target_link_libraries(taglib_bridge_core PUBLIC tag)
endif()

# 固定静态库输出目录，cinterop 的 libraryPaths 依赖这个约定。
set_target_properties(taglib_bridge_core tag PROPERTIES
    ARCHIVE_OUTPUT_DIRECTORY "${CMAKE_BINARY_DIR}/lib")

if(TAGLIB_BUILD_JNI)
    add_library(taglib_bridge_jni SHARED jni.cpp)
    target_link_libraries(taglib_bridge_jni PRIVATE taglib_bridge_core)
    if(ANDROID)
        target_link_options(taglib_bridge_jni PRIVATE "-Wl,-z,max-page-size=16384")
    elseif(WIN32 AND CMAKE_CROSSCOMPILING)
        if(NOT EXISTS "${TAGLIB_JAVA_INCLUDE_DIR}/jni.h" OR NOT EXISTS "${TAGLIB_JAVA_WIN32_INCLUDE_DIR}/jni_md.h")
            message(FATAL_ERROR "Windows JNI cross-build requires TAGLIB_JAVA_INCLUDE_DIR and TAGLIB_JAVA_WIN32_INCLUDE_DIR")
        endif()
        target_include_directories(taglib_bridge_jni PRIVATE "${TAGLIB_JAVA_INCLUDE_DIR}" "${TAGLIB_JAVA_WIN32_INCLUDE_DIR}")
    elseif(CMAKE_SYSTEM_NAME STREQUAL "Linux" AND CMAKE_CROSSCOMPILING)
        if(NOT EXISTS "${TAGLIB_JAVA_INCLUDE_DIR}/jni.h" OR NOT EXISTS "${TAGLIB_JAVA_LINUX_INCLUDE_DIR}/jni_md.h")
            message(FATAL_ERROR "Linux JNI cross-build requires TAGLIB_JAVA_INCLUDE_DIR and TAGLIB_JAVA_LINUX_INCLUDE_DIR")
        endif()
        target_include_directories(taglib_bridge_jni PRIVATE "${TAGLIB_JAVA_INCLUDE_DIR}" "${TAGLIB_JAVA_LINUX_INCLUDE_DIR}")
    else()
        find_package(JNI REQUIRED)
        target_include_directories(taglib_bridge_jni PRIVATE ${JNI_INCLUDE_DIRS})
    endif()
    if(WIN32)
        set_target_properties(taglib_bridge_jni PROPERTIES PREFIX "")
    endif()
    set_target_properties(taglib_bridge_jni PROPERTIES CXX_VISIBILITY_PRESET hidden VISIBILITY_INLINES_HIDDEN YES)
endif()
