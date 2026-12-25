#!/usr/bin/env bash
source "$(dirname -- "${BASH_SOURCE[0]}")/common.sh"

prepare() {
    local -a packages=(ca-certificates git curl tar gzip)
    case "${1:-}" in
        jvm) packages+=(cmake make libstdc++6 zlib1g) ;;
        linuxX64) packages+=(cmake make libstdc++6 libcrypt1 zlib1g) ;;
        mingwX64) packages+=(cmake make binutils libstdc++6 zlib1g) ;;
        ohosArm64) packages+=(cmake ninja-build binutils libstdc++6 libatomic1 zlib1g) ;;
        android) packages+=(unzip) ;;
        release) packages+=(cmake make ninja-build binutils unzip libstdc++6 libatomic1 libcrypt1 zlib1g) ;;
        *) printf 'Unknown build target: %s\n' "${1:-}" >&2; return 2 ;;
    esac
    as_root apt-get update -qq
    as_root env DEBIAN_FRONTEND=noninteractive apt-get install -y --no-install-recommends "${packages[@]}"
    git --version
    java -version
    git submodule sync --recursive
    git submodule update --init --recursive --depth=1
    local status
    status=$(git submodule status --recursive)
    printf '%s\n' "$status"
    if grep -Eq '^[+U-]' <<< "$status"; then
        printf 'Submodule checkout does not match the recorded commits\n' >&2
        return 1
    fi
}

verify_jvm() {
    bash .cnb/scripts/ci/jvm-package.sh linuxX64
    gradle -PtaglibAndroid=false -PtaglibNative=false :jvmTest :compileKotlinWasmJs
}

verify_linux() {
    local gcc_home sysroot build_dir native_dir
    provision_native_toolchain linuxX64

    # Build with the same glibc and C++ standard library as the Kotlin/Native linker.
    local toolchain
    toolchain=$(awk -F '= ' '$1 == "toolchainDependency.linux_x64 " { print $2 }' "$compiler_home/konan/konan.properties")
    [[ "$toolchain" =~ ^x86_64-unknown-linux-gnu-gcc-[0-9.]+-glibc-[0-9.]+-kernel-[0-9.]+-[0-9]+$ ]] || {
        printf 'Unexpected Linux toolchain: %s\n' "$toolchain" >&2
        return 1
    }
    gcc_home="$KONAN_DATA_DIR/dependencies/$toolchain"
    sysroot="$gcc_home/x86_64-unknown-linux-gnu/sysroot"
    build_dir="$scratch/cmake"
    native_dir="$root/build/native/linuxX64/lib"
    test -x "$gcc_home/bin/x86_64-unknown-linux-gnu-g++"
    test -f "$sysroot/usr/lib/libz.a"

    printf '\n==> Build TagLib with the Kotlin/Native Linux toolchain\n'
    cmake -S src/androidMain/jni -B "$build_dir" -G 'Unix Makefiles' \
        -DCMAKE_BUILD_TYPE=Release -DTAGLIB_BUILD_JNI=OFF -DWITH_ZLIB=ON \
        -DCMAKE_SYSTEM_NAME=Linux -DCMAKE_SYSTEM_PROCESSOR=x86_64 \
        -DCMAKE_C_COMPILER="$gcc_home/bin/x86_64-unknown-linux-gnu-gcc" \
        -DCMAKE_CXX_COMPILER="$gcc_home/bin/x86_64-unknown-linux-gnu-g++" \
        -DCMAKE_SYSROOT="$sysroot" -DCMAKE_FIND_ROOT_PATH_MODE_PROGRAM=NEVER \
        -DCMAKE_FIND_ROOT_PATH_MODE_LIBRARY=ONLY -DCMAKE_FIND_ROOT_PATH_MODE_INCLUDE=ONLY \
        -DCMAKE_FIND_ROOT_PATH_MODE_PACKAGE=ONLY -DZLIB_USE_STATIC_LIBS=ON
    cmake --build "$build_dir" --target taglib_bridge_core --parallel 4
    mkdir -p "$native_dir"
    cp -- "$build_dir/lib/libtaglib_bridge_core.a" "$build_dir/lib/libtag.a" "$sysroot/usr/lib/libz.a" "$native_dir/"
    for library in libtaglib_bridge_core.a libtag.a libz.a; do
        test -s "$native_dir/$library"
    done

    printf '\n==> Generate cinterop, link and run Linux Native tests\n'
    gradle "${native_args[@]}" :linuxX64Test
}

install_android_sdk() {
    local sdkmanager archive compile_sdk build_tools ndk cmake
    compile_sdk=$(version android-compile-sdk)
    build_tools=$(version android-build-tools)
    ndk=$(version android-ndk)
    cmake=$(version android-cmake)
    if [[ -n "${ANDROID_HOME:-}" && \
        -s "$ANDROID_HOME/platforms/android-$compile_sdk.0/android.jar" && \
        -x "$ANDROID_HOME/build-tools/$build_tools/aapt2" && \
        -x "$ANDROID_HOME/ndk/$ndk/toolchains/llvm/prebuilt/linux-x86_64/bin/clang" && \
        -x "$ANDROID_HOME/cmake/$cmake/bin/cmake" ]]; then
        export ANDROID_SDK_ROOT="$ANDROID_HOME"
        printf 'Reusing Android SDK at %s\n' "$ANDROID_HOME"
        return
    fi
    if [[ -n "${CNB_EVENT:-}" ]]; then
        printf 'Prepared Android SDK is incomplete at %s; run the shared Android preparation stage\n' "${ANDROID_HOME:-<unset>}" >&2
        return 1
    fi
    export ANDROID_HOME="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/taglib/android-sdk"
    export ANDROID_SDK_ROOT="$ANDROID_HOME"
    mkdir -p "$ANDROID_HOME"
    sdkmanager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
    if [[ ! -x "$sdkmanager" ]]; then
        archive="$scratch/android-command-line-tools.zip"
        printf '\n==> Install Android SDK command-line tools\n'
        download 'https://dl.google.com/android/repository/commandlinetools-linux-17093898_latest.zip' "$archive"
        printf '%s  %s\n' 004febf4fc1c08a429c3a8bb9811ce5b48c69652 "$archive" | sha1sum --check --strict
        mkdir -p "$ANDROID_HOME/cmdline-tools"
        unzip -q "$archive" -d "$ANDROID_HOME/cmdline-tools"
        mv -- "$ANDROID_HOME/cmdline-tools/cmdline-tools" "$ANDROID_HOME/cmdline-tools/latest"
    fi
    (set +o pipefail; yes | "$sdkmanager" --sdk_root="$ANDROID_HOME" --licenses >/dev/null || true)
    "$sdkmanager" --sdk_root="$ANDROID_HOME" --install \
        "platforms;android-$compile_sdk.0" \
        "build-tools;$build_tools" \
        "ndk;$ndk" "cmake;$cmake"
}

verify_android() {
    install_android_sdk
    printf '\n==> Build Android KMP library and four JNI ABIs\n'
    gradle -PtaglibAndroid=true -PtaglibNative=false :assembleAndroidMain :jni-android:assembleRelease

    local aar="$root/jni-android/build/outputs/aar/jni-android-release.aar" entries abi
    test -s "$root/build/outputs/aar/taglib.aar"
    entries=$(unzip -Z1 "$aar")
    for abi in armeabi-v7a arm64-v8a x86 x86_64; do
        grep -Fxq "jni/$abi/libtaglib_bridge_jni.so" <<< "$entries"
        grep -Fxq "jni/$abi/libc++_shared.so" <<< "$entries"
    done
    printf 'Verified Android AARs and all four JNI ABIs\n'
}

if [[ "${BASH_SOURCE[0]}" == "$0" ]]; then
    case "${1:-}" in
        prepare) prepare "${2:-}" ;;
        jvm) verify_jvm ;;
        linuxX64|android)
            scratch=$(mktemp -d /tmp/taglib-ci.XXXXXXXX)
            trap 'rm -rf -- "${scratch:?}"' EXIT
            if [[ "$1" == linuxX64 ]]; then verify_linux; else verify_android; fi
            ;;
        *) printf 'Usage: %s prepare {jvm|linuxX64|mingwX64|ohosArm64|android|release} | {jvm|linuxX64|android}\n' "$0" >&2; exit 2 ;;
    esac
fi
