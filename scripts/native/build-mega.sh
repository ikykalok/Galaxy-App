#!/usr/bin/env bash
# Builds MEGA official C++ SDK (meganz/sdk) + SWIG Java bindings for Android.
# Outputs:
#   - app/cloud/mega/src/main/jniLibs/<ABI>/libmega.so
#   - app/cloud/mega/src/swigGenerated/java/nz/mega/sdk/*.java
#   - app/cloud/mega/src/main/jniLibs/<ABI>/.prebuilt-hash
set -euo pipefail

MEGA_SDK_VERSION="v10.24.0"
MEGA_SDK_SHA256=""
ANDROID_API=29
CMAKE_VERSION="3.31.6"

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
REPO_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
source "$SCRIPT_DIR/native-common.sh"

JNILIBS_ROOT="${REPO_ROOT}/app/cloud/mega/src/main/jniLibs"
SWIG_JAVA_OUT="${REPO_ROOT}/app/cloud/mega/src/swigGenerated/java/nz/mega/sdk"

SDK="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}"
if [ -z "$SDK" ]; then
    SDK="$(native_read_property "$REPO_ROOT/local.properties" sdk.dir || true)"
fi
if [ -z "$SDK" ] || [ ! -d "$SDK" ]; then
    echo "ERROR: Android SDK not found. Set ANDROID_HOME or sdk.dir in local.properties." >&2
    exit 1
fi

NDK_VERSION="$(sed -n 's/^refra\.ndkVersion=//p' "$REPO_ROOT/gradle.properties" | head -n1)"
NDK_DIR="$SDK/ndk/$NDK_VERSION"
TOOLCHAIN="$NDK_DIR/build/cmake/android.toolchain.cmake"
if [ -z "$NDK_VERSION" ] || [ ! -f "$TOOLCHAIN" ]; then
    echo "ERROR: Pinned NDK $NDK_VERSION not found. Install ndk;$NDK_VERSION." >&2
    exit 1
fi

CMAKE_BIN="$SDK/cmake/$CMAKE_VERSION/bin/cmake"
NINJA_BIN="$SDK/cmake/$CMAKE_VERSION/bin/ninja"
if [ ! -x "$CMAKE_BIN" ]; then
    CMAKE_BIN="$(command -v cmake || true)"
fi
if [ ! -x "$NINJA_BIN" ]; then
    NINJA_BIN="$(command -v ninja || true)"
fi
if [ -z "$CMAKE_BIN" ]; then
    echo "ERROR: cmake not found." >&2
    exit 1
fi
if ! command -v swig >/dev/null 2>&1; then
    echo "ERROR: swig 4.0+ not found in PATH." >&2
    exit 1
fi

STRIP_TOOL="$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64/bin/llvm-strip"
[ -x "$STRIP_TOOL" ] || STRIP_TOOL="$(command -v strip || true)"

WORK="${REPO_ROOT}/build/native-downloads/mega-work"
DOWNLOADS="${REPO_ROOT}/build/native-downloads"
mkdir -p "$WORK" "$DOWNLOADS"

MEGA_TAR="$DOWNLOADS/meganz-sdk-${MEGA_SDK_VERSION}.tar.gz"
MEGA_SRC="$WORK/sdk-${MEGA_SDK_VERSION#v}"
VCPKG_DIR="${VCPKG_ROOT:-$DOWNLOADS/vcpkg}"

if [ ! -d "$MEGA_SRC" ]; then
    native_download \
        "https://github.com/meganz/sdk/archive/refs/tags/${MEGA_SDK_VERSION}.tar.gz" \
        "$MEGA_TAR"
    rm -rf "$MEGA_SRC"
    tar -xzf "$MEGA_TAR" -C "$WORK"
fi

if [ ! -f "$VCPKG_DIR/bootstrap-vcpkg.sh" ]; then
    rm -rf "$VCPKG_DIR"
    git clone https://github.com/microsoft/vcpkg.git "$VCPKG_DIR"
    "$VCPKG_DIR/bootstrap-vcpkg.sh" -disableMetrics
elif [ ! -x "$VCPKG_DIR/vcpkg" ]; then
    "$VCPKG_DIR/bootstrap-vcpkg.sh" -disableMetrics
fi

export ANDROID_NDK_HOME="$NDK_DIR"
export VCPKG_ROOT="$VCPKG_DIR"
export VCPKG_FORCE_SYSTEM_BINARIES=1
export VCPKG_DEFAULT_BINARY_CACHE="${VCPKG_DEFAULT_BINARY_CACHE:-$HOME/.cache/vcpkg/archives}"
mkdir -p "$VCPKG_DEFAULT_BINARY_CACHE"

JOBS="$(nproc 2>/dev/null || echo 4)"

dump_mega_logs_on_error() {
    local BUILD_DIR="$1"
    echo "=== Tail of vcpkg / CMake failure logs ===" >&2
    for logf in "$BUILD_DIR"/vcpkg-manifest-install*.log "$BUILD_DIR"/vcpkg_installed/vcpkg/issue_body.md; do
        if [ -f "$logf" ]; then
            echo "--- $logf ---" >&2
            tail -n 60 "$logf" >&2 || true
        fi
    done
    while IFS= read -r -d '' errlog; do
        echo "--- $errlog ---" >&2
        tail -n 60 "$errlog" >&2 || true
    done < <(find "$VCPKG_DIR/buildtrees" -maxdepth 3 -name "*err.log" -print0 2>/dev/null || true)
}

build_abi() {
    local ABI="$1"
    local BUILD_DIR="$WORK/build-${ABI}"
    local LIB_OUT="${JNILIBS_ROOT}/${ABI}"

    mkdir -p "$LIB_OUT" "$SWIG_JAVA_OUT"

    echo "==> Configuring MEGA SDK ${MEGA_SDK_VERSION} for ${ABI}"
    if ! "$CMAKE_BIN" -S "$MEGA_SRC" --preset mega-android \
        -B "$BUILD_DIR" \
        -G "Unix Makefiles" \
        -DVCPKG_ROOT="$VCPKG_DIR" \
        -DVCPKG_CHAINLOAD_TOOLCHAIN_FILE="$TOOLCHAIN" \
        -DCMAKE_BUILD_TYPE=RelWithDebInfo \
        -DANDROID_PLATFORM="$ANDROID_API" \
        -DANDROID_ABI="$ABI" \
        -DCMAKE_SHARED_LINKER_FLAGS="-Wl,-z,max-page-size=16384" \
        -DENABLE_MEDIA_FILE_METADATA=OFF \
        -DUSE_LIBUV=OFF \
        -DENABLE_SDKLIB_EXAMPLES=OFF \
        -DENABLE_SDKLIB_TESTS=OFF \
        -DUSE_POLL=ON; then
        dump_mega_logs_on_error "$BUILD_DIR"
        exit 1
    fi

    echo "==> Building libmega.so + SWIG Java bindings (${ABI}, -j${JOBS})"
    "$CMAKE_BIN" --build "$BUILD_DIR" --target SDKJavaBindings -j "$JOBS"

    local BUILT_SO
    BUILT_SO="$(find "$BUILD_DIR" -name 'libmega.so' -type f | head -n1)"
    if [ -z "$BUILT_SO" ] || [ ! -f "$BUILT_SO" ]; then
        echo "ERROR: libmega.so not produced for ${ABI}" >&2
        exit 1
    fi

    cp -f "$BUILT_SO" "$LIB_OUT/libmega.so"
    if [ -n "$STRIP_TOOL" ] && [ -x "$STRIP_TOOL" ]; then
        "$STRIP_TOOL" --strip-unneeded "$LIB_OUT/libmega.so" || true
    fi

    # Copy SWIG-generated Java classes (excluding handwritten files already in src/sdkHandwritten)
    rm -f "$SWIG_JAVA_OUT"/*.java
    for f in "$BUILD_DIR"/bindings/java/nz/mega/sdk/*.java; do
        [ -f "$f" ] || continue
        local base
        base="$(basename "$f")"
        if [ ! -f "${REPO_ROOT}/app/cloud/mega/src/sdkHandwritten/java/nz/mega/sdk/${base}" ]; then
            cp -f "$f" "$SWIG_JAVA_OUT/$base"
        fi
    done

    native_mark_prebuilt_valid "$LIB_OUT"
    ls -lh "$LIB_OUT/libmega.so"
}

declare -a ABIS=()
if [ "$#" -eq 0 ]; then
    ABIS=("arm64-v8a")
else
    for ARG in "$@"; do
        case "$ARG" in
            arm64-v8a|armeabi-v7a|x86_64|x86) ABIS+=("$ARG") ;;
        esac
    done
fi
[ "${#ABIS[@]}" -gt 0 ] || ABIS=("arm64-v8a")

for ABI in "${ABIS[@]}"; do
    build_abi "$ABI"
done
