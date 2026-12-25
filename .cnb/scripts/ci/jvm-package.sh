#!/usr/bin/env bash
set -euo pipefail
export LC_ALL=C

source "$(dirname -- "${BASH_SOURCE[0]}")/common.sh"

if [[ "${1:-}" != linuxX64 ]]; then
    printf 'Usage: %s linuxX64\n' "$0" >&2
    exit 2
fi

scratch=$(mktemp -d /tmp/taglib-jvm.XXXXXXXX)
trap 'rm -rf -- "${scratch:?}"' EXIT
if [[ -n "${KOTLIN_NATIVE_HOME:-}" && -n "${KONAN_DATA_DIR:-}" ]]; then
    compiler_home=$(realpath -- "$KOTLIN_NATIVE_HOME")
else
    provision_native_toolchain linuxX64
fi

toolchain=$(awk -F '= ' '$1 == "toolchainDependency.linux_x64 " { print $2 }' "$compiler_home/konan/konan.properties")
[[ "$toolchain" =~ ^x86_64-unknown-linux-gnu-gcc-[0-9.]+-glibc-[0-9.]+-kernel-[0-9.]+-[0-9]+$ ]] || {
    printf 'Unexpected Linux toolchain: %s\n' "$toolchain" >&2
    exit 1
}
gcc_home="$KONAN_DATA_DIR/dependencies/$toolchain"
sysroot="$gcc_home/x86_64-unknown-linux-gnu/sysroot"
cross="$gcc_home/bin/x86_64-unknown-linux-gnu"
test -x "$cross-gcc"
test -x "$cross-g++"
test -x "$cross-readelf"

cmake_args=(
    -G 'Unix Makefiles' -DCMAKE_BUILD_TYPE=Release
    -DCMAKE_SYSTEM_NAME=Linux -DCMAKE_SYSTEM_PROCESSOR=x86_64
    "-DCMAKE_C_COMPILER=$cross-gcc" "-DCMAKE_SYSROOT=$sysroot"
    -DCMAKE_FIND_ROOT_PATH_MODE_PROGRAM=NEVER
    -DCMAKE_FIND_ROOT_PATH_MODE_LIBRARY=ONLY -DCMAKE_FIND_ROOT_PATH_MODE_INCLUDE=ONLY
    -DCMAKE_FIND_ROOT_PATH_MODE_PACKAGE=ONLY
)

# The Kotlin/Native sysroot's libz.a is not PIC and cannot be linked into JNI.
printf '\n==> Build position-independent static zlib with the Kotlin/Native Linux toolchain\n'
zlib_version=1.3.2
zlib_sha256=bb329a0a2cd0274d05519d61c667c062e06990d72e125ee2dfa8de64f0119d16
archive="$scratch/zlib-$zlib_version.tar.gz"
if ! download_github_release "https://github.com/madler/zlib/releases/download/v$zlib_version/zlib-$zlib_version.tar.gz" "$archive"; then
    download "https://zlib.net/fossils/zlib-$zlib_version.tar.gz" "$archive"
fi
printf '%s  %s\n' "$zlib_sha256" "$archive" | sha256sum --check --strict
tar -xzf "$archive" --no-same-owner -C "$scratch"
zlib_prefix="$scratch/zlib-install"
cmake -S "$scratch/zlib-$zlib_version" -B "$scratch/zlib-build" "${cmake_args[@]}" \
    -DCMAKE_POSITION_INDEPENDENT_CODE=ON -DZLIB_BUILD_TESTING=OFF \
    -DZLIB_BUILD_SHARED=OFF -DZLIB_BUILD_STATIC=ON \
    "-DCMAKE_INSTALL_PREFIX=$zlib_prefix" -DCMAKE_INSTALL_LIBDIR=lib
cmake --build "$scratch/zlib-build" --target zlibstatic --parallel 4
cmake --install "$scratch/zlib-build"

printf '\n==> Build portable Linux x64 TagLib JNI\n'
java_home=${JAVA_HOME:-$(dirname -- "$(dirname -- "$(readlink -f "$(command -v javac)")")")}
build_dir="$scratch/cmake"
cmake -S src/androidMain/jni -B "$build_dir" "${cmake_args[@]}" \
    "-DCMAKE_CXX_COMPILER=$cross-g++" -DTAGLIB_BUILD_JNI=ON -DWITH_ZLIB=ON \
    -DZLIB_USE_STATIC_LIBS=ON "-DZLIB_INCLUDE_DIR=$zlib_prefix/include" \
    "-DZLIB_LIBRARY=$zlib_prefix/lib/libz.a" "-DZLIB_LIBRARY_RELEASE=$zlib_prefix/lib/libz.a" \
    '-DCMAKE_SHARED_LINKER_FLAGS=-static-libgcc -static-libstdc++ -Wl,--exclude-libs,ALL' \
    "-DTAGLIB_JAVA_INCLUDE_DIR=$java_home/include" "-DTAGLIB_JAVA_LINUX_INCLUDE_DIR=$java_home/include/linux"
cmake --build "$build_dir" --target taglib_bridge_jni --parallel 4
lib="$build_dir/libtaglib_bridge_jni.so"
test -s "$lib"

printf '\n==> Verify ELF x86-64, JNI exports, static C++/zlib and glibc baseline\n'
header=$("$cross-readelf" -hW "$lib")
grep -E 'Class:[[:space:]]+ELF64' <<< "$header"
grep -E 'Type:[[:space:]]+DYN' <<< "$header"
grep -E 'Machine:[[:space:]]+Advanced Micro Devices X86-64' <<< "$header"
exports=$("$cross-readelf" --dyn-syms -W "$lib")
symbols=$(grep -oE 'Java_com_zxhhyj_taglib_NativeTagLibBindings_[[:alnum:]_]+' src/androidMain/jni/jni.cpp | sort -u)
while IFS= read -r symbol; do
    grep -E "[[:space:]]GLOBAL[[:space:]]+DEFAULT[[:space:]]+[0-9]+[[:space:]]+${symbol}$" <<< "$exports"
done <<< "$symbols"

dynamic=$("$cross-readelf" -dW "$lib")
if grep -Eq '\((RPATH|RUNPATH|TEXTREL)\)' <<< "$dynamic"; then
    printf 'Linux JNI contains a runtime search path or text relocation\n' >&2
    exit 1
fi
needed=$(awk '$2 == "(NEEDED)" {gsub(/[\[\]]/, "", $NF); print $NF}' <<< "$dynamic")
printf '%s\n' "$needed"
grep -Fxq libc.so.6 <<< "$needed"
while IFS= read -r dependency; do
    case "$dependency" in
        libc.so.6|libm.so.6|libpthread.so.0|libdl.so.2|librt.so.1|ld-linux-x86-64.so.2) ;;
        *) printf 'Unexpected Linux JNI dependency: %s\n' "$dependency" >&2; exit 1 ;;
    esac
done <<< "$needed"
versions=$("$cross-readelf" -VW "$lib")
glibc_versions=$(grep -oE 'GLIBC_[[:alnum:]_.]+' <<< "$versions" | sort -Vu)
printf '%s\n' "$glibc_versions"
while IFS= read -r required; do
    if [[ ! "$required" =~ ^GLIBC_[0-9]+\.[0-9]+(\.[0-9]+)?$ || $(printf '%s\n' "$required" GLIBC_2.19 | sort -V | tail -n 1) != GLIBC_2.19 ]]; then
        printf 'Linux JNI requires an unsupported glibc version: %s\n' "$required" >&2
        exit 1
    fi
done <<< "$glibc_versions"

jvm_dir="$root/build/native/jvm/linuxX64"
mkdir -p "$jvm_dir"
cp -- "$lib" "$jvm_dir/"
printf 'Verified portable Linux JNI: %s/libtaglib_bridge_jni.so\n' "$jvm_dir"
