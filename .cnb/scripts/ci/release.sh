#!/usr/bin/env bash
source "$(dirname -- "${BASH_SOURCE[0]}")/build.sh"

mode=${1:-}
registry=${MAVEN_REPO_URL-https://maven.cnb.cool/zxhhyj.com/maven/-/packages/}
case "$mode" in
    stage)
        release_version=${2:?stage requires a version}
        stage_out=${3:-}
        ;;
    publish)
        [[ "$registry" == 'https://maven.cnb.cool/zxhhyj.com/maven/-/packages/' ]] || {
            printf 'Unexpected Maven release repository\n' >&2
            exit 1
        }
        [[ "${CNB_EVENT:-}" == tag_push && "${CNB_IS_TAG:-}" == true && "${CNB_REPO_SLUG:-}" == zxhhyj.com/taglib ]] || {
            printf 'Publication is restricted to tag pushes in zxhhyj.com/taglib\n' >&2
            exit 1
        }
        test -n "${CNB_TOKEN:-}"
        [[ "${CNB_BRANCH:-}" == v* && "$(git rev-parse HEAD)" == "$CNB_COMMIT" ]] || exit 1
        release_version=${CNB_BRANCH#v}
        ;;
    *) printf 'Usage: %s stage [version] [out_dir] | publish\n' "$0" >&2; exit 2 ;;
esac
[[ "$release_version" =~ ^[0-9]+\.[0-9]+\.[0-9]+(-(alpha|beta|rc)[0-9]+|-SNAPSHOT)?$ ]] || {
    printf 'Invalid release version: %s\n' "$release_version" >&2
    exit 1
}

scratch=$(mktemp -d /tmp/taglib-release.XXXXXXXX)
trap 'rm -rf -- "${scratch:?}"' EXIT
staging="$scratch/maven-staging"
staging_url="file://$staging"
mkdir -p "$staging"
artifacts=(taglib taglib-jvm taglib-android taglib-jni-android taglib-linuxx64 taglib-mingwx64 taglib-wasm-js taglib-ohos taglib-ohos-ohosarm64)

check_version_available() {
    local artifact status
    for artifact in "${artifacts[@]}"; do
        status=$(curl --silent --show-error --max-time 30 --proto '=https' --head --output /dev/null --write-out '%{http_code}' \
            "$registry""com/zxhhyj/$artifact/$release_version/$artifact-$release_version.pom")
        if [[ "$status" != 404 ]]; then
            printf 'Cannot publish %s:%s: expected an unused version (HTTP %s)\n' "$artifact" "$release_version" "$status" >&2
            return 1
        fi
    done
}

verify_consumers() {
    local repository=$1
    shift
    local -a common_args=("-PverificationRepo=$repository" "-PtaglibVersion=$release_version" "$@")
    printf '\n==> Verify Maven JVM/Linux/Windows/Wasm consumer\n'
    gradle -p .cnb/verification/consumer "${common_args[@]}" "-Pkotlin.user.home=$scratch/consumer-tooling" \
        "-Pkotlin.native.home=$KOTLIN_NATIVE_HOME" :jvmTest :linuxX64Test :linkDebugTestMingwX64 :compileKotlinWasmJs
    printf '\n==> Verify Maven Android consumer and packaged ABIs\n'
    gradle -p .cnb/verification/android "${common_args[@]}" verifyNativePackaging
    printf '\n==> Verify Maven OHOS consumer and link test executable\n'
    (export KONAN_DATA_DIR="$ohos_data"; gradle -p .cnb/verification/ohos "${common_args[@]}" \
        "-Pkotlin.user.home=$scratch/ohos-consumer-tooling" "-Pkotlin.native.home=$ohos_home" :linkDebugTestOhosArm64)
}

if [[ "$mode" == publish ]]; then check_version_available; fi

printf '\n==> Build all official Kotlin target native libraries\n'
provision_native_toolchain all
export KOTLIN_NATIVE_HOME="$compiler_home"
verify_linux
bash .cnb/scripts/ci/jvm-package.sh linuxX64
bash .cnb/scripts/ci/windows.sh
install_android_sdk

printf '\n==> Stage all official Kotlin Maven publications\n'
root_args=(-PtaglibAndroid=true -PtaglibNative=true -PtaglibNativeTarget=all "-Pkotlin.native.home=$KOTLIN_NATIVE_HOME" \
    "-PtaglibVersion=$release_version" "-PstagingRepoUrl=$staging_url")
gradle "${root_args[@]}" :verifyJvmNativeResources :jvmTest :linuxX64Test :linkDebugTestMingwX64 \
    :jni-android:publishReleasePublicationToStagingRepository :publishAllPublicationsToStagingRepository

printf '\n==> Stage OHOS forked Kotlin Maven publications\n'
ohos_data="${CI_OHOS_DATA_DIR:-${GRADLE_USER_HOME:-$HOME/.gradle}/caches/taglib/konan-ohos}"
(env -u KOTLIN_NATIVE_HOME KONAN_DATA_DIR="$ohos_data" bash .cnb/scripts/ci/ohos.sh \
    "-PtaglibVersion=$release_version" "-PstagingRepoUrl=$staging_url" :publishAllPublicationsToStagingRepository)
ohos_home="$ohos_data/kotlin-native-prebuilt-linux-x86_64-$(awk -F '"' '/^kotlin[[:space:]]*=/{print $2}' ohos/gradle/libs.versions.toml)"
test -x "$ohos_home/bin/cinterop"

for artifact in "${artifacts[@]}"; do
    for extension in pom module; do
        if ! compgen -G "$staging/com/zxhhyj/$artifact/$release_version/$artifact-*.$extension" >/dev/null; then
            printf 'Missing staged %s for %s:%s\n' "$extension" "$artifact" "$release_version" >&2
            exit 1
        fi
    done
done
verify_consumers "$staging_url" --rerun-tasks
printf '\n==> All staged Maven variants are consumable\n'

if [[ "$mode" == stage ]]; then
    if [[ -n "${stage_out:-}" ]]; then
        rm -rf "$stage_out"
        mkdir -p "$stage_out"
        cp -a "$staging"/. "$stage_out"/
    fi
    exit 0
fi

printf '\n==> Publish validated version %s to CNB Maven\n' "$release_version"
check_version_available
gradle "${root_args[@]}" "-PpublishRepoUrl=$registry" \
    :jni-android:publishReleasePublicationToCnbRepository :publishAndroidPublicationToCnbRepository \
    :publishJvmPublicationToCnbRepository :publishLinuxX64PublicationToCnbRepository \
    :publishMingwX64PublicationToCnbRepository :publishWasmJsPublicationToCnbRepository
(export KONAN_DATA_DIR="$ohos_data"; gradle -p ohos "-Pkotlin.native.home=$ohos_home" \
    "-Pkotlin.user.home=$scratch/ohos-publish-tooling" "-PtaglibVersion=$release_version" "-PpublishRepoUrl=$registry" \
    :publishOhosArm64PublicationToCnbRepository :publishKotlinMultiplatformPublicationToCnbRepository)
gradle "${root_args[@]}" "-PpublishRepoUrl=$registry" :publishKotlinMultiplatformPublicationToCnbRepository

printf '\n==> Re-resolve publicly published artifacts, without using staging repository\n'
verify_consumers "$registry" --rerun-tasks --refresh-dependencies
printf '\n==> Verified public TagLib release %s\n' "$release_version"
