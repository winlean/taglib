#!/usr/bin/env bash
set -euo pipefail
export LC_ALL=C

source "$(dirname -- "${BASH_SOURCE[0]}")/common.sh"

scratch=$(mktemp -d /tmp/taglib-windows.XXXXXXXX)
trap 'rm -rf -- "${scratch:?}"' EXIT
provision_native_toolchain mingwX64

konan_property() {
    awk -F '=' -v key="$1" '{gsub(/[[:space:]]/, "", $1); if ($1 == key) {gsub(/[[:space:]]/, "", $2); print $2}}' \
        "$compiler_home/konan/konan.properties"
}

mingw=$(konan_property toolchainDependency.mingw_x64)
llvm=$(konan_property llvm.linux_x64.user)
[[ "$mingw" =~ ^msys2-mingw-w64-x86_64-[0-9]+$ && "$llvm" =~ ^llvm-[0-9]+-x86_64-linux-essentials-[0-9]+$ ]] || {
    printf 'Unexpected Kotlin/Native MinGW or LLVM toolchain: %s / %s\n' "$mingw" "$llvm" >&2
    exit 1
}
mingw_home="$KONAN_DATA_DIR/dependencies/$mingw"
llvm_home="$KONAN_DATA_DIR/dependencies/$llvm"
test -x "$llvm_home/bin/clang++"
test -x "$llvm_home/bin/ld.lld"
test -s "$mingw_home/lib/libz.a"

printf '\n==> Prepare official OpenJDK Windows JNI headers\n'
java_home=${JAVA_HOME:-$(dirname -- "$(dirname -- "$(readlink -f "$(command -v javac)")")")}
win_jni="${CI_WINDOWS_JNI_DIR:-$scratch/jni/win32}"
if [[ -z "${CI_WINDOWS_JNI_DIR:-}" ]]; then
    mkdir -p "$win_jni"
    download 'https://raw.githubusercontent.com/openjdk/jdk21u/jdk-21.0.1%2B12/src/java.base/windows/native/include/jni_md.h' "$win_jni/jni_md.h"
fi
printf '%s  %s\n' dbf96659c4c840b15ef40237db0c65657eca7a70904225fc984deb38999df515 "$win_jni/jni_md.h" | sha256sum --check --strict
test -s "$java_home/include/jni.h"

printf '\n==> Cross-compile Windows x64 JNI DLL and static TagLib archives\n'
build_dir="$scratch/cmake"
jvm_dir="$root/build/native/jvm/mingwX64"
native_dir="$root/build/native/mingwX64/lib"
cmake -S src/androidMain/jni -B "$build_dir" -G 'Unix Makefiles' \
    -DCMAKE_BUILD_TYPE=Release -DTAGLIB_BUILD_JNI=ON -DWITH_ZLIB=ON \
    -DCMAKE_TOOLCHAIN_FILE="$root/.cnb/scripts/ci/mingwX64.cmake" \
    -DKONAN_LLVM_HOME="$llvm_home" -DKONAN_MINGW_HOME="$mingw_home" \
    -DTAGLIB_JAVA_INCLUDE_DIR="$java_home/include" -DTAGLIB_JAVA_WIN32_INCLUDE_DIR="$win_jni"
cmake --build "$build_dir" --target taglib_bridge_jni --parallel 4
mkdir -p "$jvm_dir" "$native_dir"
cp -- "$build_dir/taglib_bridge_jni.dll" "$jvm_dir/"
cp -- "$build_dir/lib/libtaglib_bridge_core.a" "$build_dir/lib/libtag.a" "$mingw_home/lib/libz.a" "$native_dir/"

printf '\n==> Verify PE x86-64, JNI exports and static runtime linkage\n'
dll="$jvm_dir/taglib_bridge_jni.dll"
test -s "$dll"
objdump -f "$dll" | grep -F 'file format pei-x86-64'
pe=$(objdump -p "$dll")
symbols=$(grep -oE 'Java_com_zxhhyj_taglib_NativeTagLibBindings_[[:alnum:]_]+' src/androidMain/jni/jni.cpp | sort -u)
while IFS= read -r symbol; do
    grep -E "[[:space:]]${symbol}$" <<< "$pe"
done <<< "$symbols"
imports=$(grep -F 'DLL Name:' <<< "$pe")
printf '%s\n' "$imports"
if grep -Eiq 'DLL Name: (lib[^[:space:]]+|zlib[^[:space:]]*)\.dll' <<< "$imports"; then
    printf 'Windows JNI DLL unexpectedly depends on a dynamic runtime or zlib\n' >&2
    exit 1
fi
for library in libtaglib_bridge_core.a libtag.a libz.a; do
    test -s "$native_dir/$library"
    formats=$(objdump -f "$native_dir/$library" | awk '/file format/ {print $NF}' | sort -u)
    [[ "$formats" == pe-x86-64 ]] || { printf 'Unexpected archive format: %s: %s\n' "$library" "$formats" >&2; exit 1; }
    printf '%s: %s\n' "$library" "$formats"
done

printf '\n==> Generate cinterop and link the Windows Kotlin/Native test executable\n'
gradle "${native_args[@]}" :linkDebugTestMingwX64
exe="$root/build/bin/mingwX64/debugTest/test.exe"
test -s "$exe"
objdump -f "$exe" | grep -F 'file format pei-x86-64'
imports=$(objdump -p "$exe" | grep -F 'DLL Name:')
printf '%s\n' "$imports"
if grep -Eiq 'DLL Name: (lib[^[:space:]]+|zlib[^[:space:]]*)\.dll' <<< "$imports"; then
    printf 'Windows Native executable unexpectedly depends on a dynamic runtime or zlib\n' >&2
    exit 1
fi
printf 'Verified Windows x64 cross-build; Windows runtime tests were not executed on Linux.\n'
