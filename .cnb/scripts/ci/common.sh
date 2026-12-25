#!/usr/bin/env bash
set -euo pipefail

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/../../.."
root=$PWD

as_root() {
    if [[ "$(id -u)" -eq 0 ]]; then
        "$@"
    else
        sudo "$@"
    fi
}

version() {
    local value
    value=$(awk -F '"' -v key="$1" '$0 ~ "^" key "[[:space:]]*=" { print $2 }' gradle/libs.versions.toml)
    [[ "$value" =~ ^[0-9]+(\.[0-9]+)*$ ]] || { printf 'Invalid version: %s\n' "$1" >&2; return 1; }
    printf '%s\n' "$value"
}

download() {
    curl --fail --show-error --progress-bar --retry 3 --retry-delay 2 \
        --connect-timeout 30 --max-time 600 --proto '=https' --output "$2" "$1"
}

download_github_release() {
    local url=$1 output=$2 redirect
    redirect=$(curl --fail --silent --show-error --retry 2 --connect-timeout 30 \
        --max-time 60 --proto '=https' --head --output /dev/null --write-out '%{redirect_url}' "$url") || return 1
    case "$redirect" in
        https://release-assets.githubusercontent.com/*|https://objects.githubusercontent.com/*)
            download "$redirect" "$output" ;;
        '') download "$url" "$output" ;;
        *) printf 'Unexpected GitHub release asset redirect\n' >&2; return 1 ;;
    esac
}

gradle() {
    "${CI_GRADLE:-$root/gradlew}" --no-daemon --console=plain --stacktrace --max-workers="${GRADLE_MAX_WORKERS:-2}" -Pkotlin.user.home="$root/build/kotlin-tooling" "$@"
}

provision_native_toolchain() {
    local target=$1 kotlin_version compiler_name compiler_sha256 archive
    kotlin_version=$(version kotlin)
    compiler_name="kotlin-native-prebuilt-linux-x86_64-$kotlin_version"
    if [[ -n "${KOTLIN_NATIVE_HOME:-}" ]]; then
        compiler_home=$(realpath -- "$KOTLIN_NATIVE_HOME")
        export KONAN_DATA_DIR="${KONAN_DATA_DIR:-$HOME/.konan}"
    elif [[ -n "${CI_NATIVE_DATA_DIR:-}" ]]; then
        compiler_home=$(realpath -- "$CI_NATIVE_DATA_DIR/$compiler_name")
        KONAN_DATA_DIR=$(realpath -- "$CI_NATIVE_DATA_DIR")
        export KONAN_DATA_DIR
    else
        case "$kotlin_version" in
            2.4.21) compiler_sha256=4935d8c8da90a2d2a8ff51da7d2c264c0d6026e1d35a8f169e218d9209965678 ;;
            *) printf 'No verified Kotlin/Native distribution checksum for %s\n' "$kotlin_version" >&2; return 1 ;;
        esac
        archive="$scratch/$compiler_name.tar.gz"
        compiler_home="$scratch/$compiler_name"
        export KONAN_DATA_DIR="${KONAN_DATA_DIR:-${GRADLE_USER_HOME:-$HOME/.gradle}/caches/taglib/konan}"
        mkdir -p "$KONAN_DATA_DIR"
        local cache_dir="${GRADLE_USER_HOME:-$HOME/.gradle}/caches/taglib/native-distributions"
        local cached_archive="$cache_dir/$compiler_name-$compiler_sha256.tar.gz"
        if [[ -f "$cached_archive" ]] && printf '%s  %s\n' "$compiler_sha256" "$cached_archive" | sha256sum --check --status; then
            printf '\n==> Reuse verified Kotlin/Native %s archive\n' "$kotlin_version"
            archive="$cached_archive"
        else
            printf '\n==> Download Kotlin/Native %s official GitHub release\n' "$kotlin_version"
            if ! download_github_release "https://github.com/JetBrains/kotlin/releases/download/v$kotlin_version/$compiler_name.tar.gz" "$archive" || \
                ! printf '%s  %s\n' "$compiler_sha256" "$archive" | sha256sum --check --strict --status; then
                printf '\n==> GitHub transfer or checksum failed; retry from Maven Central mirror\n'
                local maven_path="org/jetbrains/kotlin/kotlin-native-prebuilt/$kotlin_version/kotlin-native-prebuilt-$kotlin_version-linux-x86_64.tar.gz"
                if ! download "https://maven-central.storage-download.googleapis.com/maven2/$maven_path" "$archive" || \
                    ! printf '%s  %s\n' "$compiler_sha256" "$archive" | sha256sum --check --strict --status; then
                    printf '\n==> Google Maven Central mirror failed; retry from Maven Central\n'
                    download "https://repo1.maven.org/maven2/$maven_path" "$archive"
                fi
            fi
            printf '%s  %s\n' "$compiler_sha256" "$archive" | sha256sum --check --strict
            local cache_temp=''
            if mkdir -p "$cache_dir" && cache_temp=$(mktemp "$cache_dir/.archive.XXXXXXXX") && \
                cp -- "$archive" "$cache_temp" && mv -- "$cache_temp" "$cached_archive"; then
                printf 'Cached verified compiler archive\n'
            else
                printf 'Compiler archive cache unavailable; using verified temporary archive\n' >&2
                if [[ -n "$cache_temp" && -f "$cache_temp" ]]; then rm -f -- "$cache_temp"; fi
            fi
        fi
        gzip -t "$archive"
        tar -xzf "$archive" --no-same-owner -C "$scratch"
    fi
    test -x "$compiler_home/bin/cinterop"
    printf '\n==> Provision Kotlin/Native target dependencies for %s\n' "$target"
    native_args=(-PtaglibAndroid=false -PtaglibNative=true "-PtaglibNativeTarget=$target" "-Pkotlin.native.home=$compiler_home")
    gradle "${native_args[@]}" :downloadKotlinNativeDistribution
}
