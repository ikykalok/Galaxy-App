#!/usr/bin/env bash

# Some pinned third-party sources declare cmake_minimum_required below 3.5, which CMake 4
# refuses to configure. Passing the policy floor keeps them building on both CMake 3.x
# (where the variable is ignored) and 4.x system toolchains.
NATIVE_CMAKE_POLICY_MIN="-DCMAKE_POLICY_VERSION_MINIMUM=3.5"

native_sha256() {
    # GNU coreutils prefixes the output with a backslash when the file name itself contains
    # one (Windows paths passed in through the environment), so drop that escape marker.
    if command -v sha256sum >/dev/null 2>&1; then
        sha256sum "$1" | awk '{print $1}' | sed 's/^\\//'
    else
        shasum -a 256 "$1" | awk '{print $1}'
    fi
}

native_normalize_archives() {
    local strip_bin
    strip_bin="$(ls -d "$NDK_DIR"/toolchains/llvm/prebuilt/*/bin/llvm-strip 2>/dev/null | head -n1)"
    if [ -z "$strip_bin" ] || [ ! -x "$strip_bin" ]; then
        echo "ERROR: NDK llvm-strip not found under $NDK_DIR" >&2
        exit 1
    fi
    "$strip_bin" -S "$@"
}

# Downloads a URL cleanly with retries, User-Agent, and strictly host-scoped GitHub Auth
# so GITHUB_TOKEN is never leaked to third-party hosts or cross-host CDN redirects.
native_download() {
    local url="$1"
    local dest_file="$2"
    local host token
    host="${url#http://}"
    host="${host#https://}"
    host="${host%%/*}"
    host="${host%%:*}"

    token="${GITHUB_TOKEN:-${GH_TOKEN:-}}"

    local -a curl_args=(
        -fsSL
        --retry 5
        --retry-delay 5
        --retry-max-time 300
        --retry-all-errors
        --connect-timeout 30
        --max-time 300
        -A "Galaxy-CI-Builder/1.0 (+https://github.com/ikykalok/Galaxy-App)"
    )

    case "$host" in
        github.com|api.github.com|codeload.github.com|objects.githubusercontent.com)
            if [ -n "$token" ]; then
                if curl "${curl_args[@]}" -H "Authorization: Bearer ${token}" "$url" -o "$dest_file"; then
                    return 0
                fi
                echo "WARNING: Authenticated curl failed for $url; retrying without auth header..." >&2
            fi
            ;;
    esac

    curl "${curl_args[@]}" "$url" -o "$dest_file"
}

native_extract_tar() {
    local archive="$1"
    local destination="$2"
    shift 2
    local -a tar_extra=("$@")
    # GNU tar reads a Windows drive path ("D:/...") as a remote host spec; keep it local.
    # bsdtar (macOS) neither needs nor accepts --force-local.
    if tar --version 2>/dev/null | grep -q "GNU tar"; then
        tar --force-local ${tar_extra[@]+"${tar_extra[@]}"} -xzf "$archive" --strip-components=1 -C "$destination"
    else
        tar ${tar_extra[@]+"${tar_extra[@]}"} -xzf "$archive" --strip-components=1 -C "$destination"
    fi
}

native_fallback_github_source() {
    local url="$1"
    local destination="$2"
    local sentinel="$3"
    shift 3
    local -a tar_extra=("$@")

    # Match https://github.com/<owner>/<repo>/releases/download/<tag>/<file>
    if [[ "$url" =~ ^https://github\.com/([^/]+/[^/]+)/releases/download/([^/]+)/ ]]; then
        local repo_slug="${BASH_REMATCH[1]}"
        local tag="${BASH_REMATCH[2]}"
        local archive_url="https://github.com/${repo_slug}/archive/refs/tags/${tag}.tar.gz"
        local tmp_tar
        tmp_tar="$(mktemp "${WORK:-/tmp}/.fallback-archive.XXXXXX.tar.gz")"
        echo "==> Release asset blocked/unavailable; trying GitHub tag archive: $archive_url" >&2
        if native_download "$archive_url" "$tmp_tar"; then
            rm -rf "$destination"
            mkdir -p "$destination"
            if native_extract_tar "$tmp_tar" "$destination" ${tar_extra[@]+"${tar_extra[@]}"} && [ -e "$destination/$sentinel" ]; then
                rm -f "$tmp_tar"
                return 0
            fi
        fi
        rm -f "$tmp_tar"

        if command -v git >/dev/null 2>&1; then
            echo "==> Tag archive failed; trying shallow git clone fallback for $repo_slug ($tag)" >&2
            rm -rf "$destination"
            if git clone --depth 1 --branch "$tag" "https://github.com/${repo_slug}.git" "$destination" >/dev/null 2>&1; then
                rm -rf "$destination/.git"
                if [ -e "$destination/$sentinel" ]; then
                    return 0
                fi
            fi
        fi
    fi

    return 1
}

native_acquire_lock() {
    local lock_file="$1"
    if command -v flock >/dev/null 2>&1; then
        exec 200>"$lock_file"
        flock -x 200
    else
        local dir_lock="${lock_file}.dir"
        local waited=0
        while ! mkdir "$dir_lock" 2>/dev/null; do
            sleep 1
            waited=$((waited + 1))
            if [ "$waited" -ge 300 ]; then
                echo "WARNING: Stale native download lock detected, stealing $dir_lock" >&2
                rm -rf "$dir_lock"
            fi
        done
    fi
}

native_release_lock() {
    local lock_file="$1"
    if command -v flock >/dev/null 2>&1; then
        flock -u 200 || true
        exec 200>&- || true
    else
        rmdir "${lock_file}.dir" 2>/dev/null || true
    fi
}

native_prepare_source() {
    local env_name="$1"
    local key="$2"
    local destination="$3"
    local url="$4"
    local expected_sha="$5"
    local sentinel="$6"
    # Optional tar --exclude patterns. zxing-cpp ships writer-only symlinks that Windows tar
    # cannot create; a reader-only build never needs them.
    shift 6
    local -a tar_extra=()
    local exclude
    for exclude in "$@"; do
        if [ -n "$exclude" ]; then
            tar_extra+=(--exclude="$exclude")
        fi
    done
    local source_dir
    source_dir="$(printenv "$env_name" 2>/dev/null || true)"
    if [ -z "$source_dir" ] && [ -n "${NATIVE_SOURCES_DIR:-}" ] && [ -d "$NATIVE_SOURCES_DIR/$key" ]; then
        source_dir="$NATIVE_SOURCES_DIR/$key"
    fi

    rm -rf "$destination"
    mkdir -p "$destination"
    if [ -n "$source_dir" ]; then
        if [ ! -d "$source_dir" ]; then
            echo "ERROR: $env_name does not point to a directory: $source_dir" >&2
            exit 1
        fi
        cp -R "$source_dir"/. "$destination"/
        rm -rf "$destination/.git"
    else
        local archive download_dir download actual_sha lock_file used_fallback=0
        if [ -n "${NATIVE_SOURCE_ARCHIVES_DIR:-}" ]; then
            archive="$NATIVE_SOURCE_ARCHIVES_DIR/${url##*/}"
        else
            download_dir="${NATIVE_DOWNLOAD_CACHE:-$WORK/downloads}"
            archive="$download_dir/$key-$expected_sha.tar.gz"
            mkdir -p "$download_dir"
        fi
        lock_file="${archive}.lock"
        native_acquire_lock "$lock_file"
        if [ ! -f "$archive" ] || [ "$(native_sha256 "$archive")" != "$expected_sha" ]; then
            case "${NATIVE_OFFLINE:-0}" in
                1|true|TRUE|yes|YES)
                    native_release_lock "$lock_file"
                    echo "ERROR: Missing or invalid offline source archive for $key: $archive" >&2
                    exit 1
                    ;;
            esac
            if [ -n "${NATIVE_SOURCE_ARCHIVES_DIR:-}" ]; then
                native_release_lock "$lock_file"
                echo "ERROR: Invalid vendored source archive for $key: $archive" >&2
                exit 1
            fi
            download="${archive}.tmp.$$"
            rm -f "$download"
            echo "==> Downloading $key"
            if native_download "$url" "$download"; then
                actual_sha="$(native_sha256 "$download")"
                if [ "$actual_sha" != "$expected_sha" ]; then
                    rm -f "$download"
                    native_release_lock "$lock_file"
                    echo "ERROR: SHA-256 mismatch for $key: expected $expected_sha, got $actual_sha" >&2
                    exit 1
                fi
                mv -f "$download" "$archive"
            else
                rm -f "$download"
                if native_fallback_github_source "$url" "$destination" "$sentinel" ${tar_extra[@]+"${tar_extra[@]}"}; then
                    used_fallback=1
                else
                    native_release_lock "$lock_file"
                    exit 1
                fi
            fi
        fi
        if [ "$used_fallback" -eq 0 ]; then
            actual_sha="$(native_sha256 "$archive")"
            if [ "$actual_sha" != "$expected_sha" ]; then
                native_release_lock "$lock_file"
                echo "ERROR: SHA-256 mismatch for $key: expected $expected_sha, got $actual_sha" >&2
                exit 1
            fi
            native_extract_tar "$archive" "$destination" ${tar_extra[@]+"${tar_extra[@]}"}
        fi
        native_release_lock "$lock_file"
    fi

    if [ ! -e "$destination/$sentinel" ]; then
        echo "ERROR: Invalid $key source; missing $sentinel in $destination" >&2
        exit 1
    fi
}

# Checks whether prebuilt native artifacts for all requested ABIs match GALAXY_CI_PREBUILT_HASH
# and contain every required static library / header file.
native_all_prebuilts_valid() {
    local out_root="$1"
    local expected_hash="${GALAXY_CI_PREBUILT_HASH:-}"
    [ -n "$expected_hash" ] || return 1
    shift
    local -a req_files=()
    local -a abis=()
    local parsing_abis=0 item
    for item in "$@"; do
        if [ "$item" = "--" ]; then
            parsing_abis=1
            continue
        fi
        if [ "$parsing_abis" -eq 0 ]; then
            req_files+=("$item")
        else
            abis+=("$item")
        fi
    done
    [ "${#abis[@]}" -gt 0 ] || return 1
    local abi req
    for abi in "${abis[@]}"; do
        local out="$out_root/$abi"
        [ -f "$out/.prebuilt-hash" ] || return 1
        [ "$(tr -d '[:space:]' < "$out/.prebuilt-hash")" = "$expected_hash" ] || return 1
        for req in "${req_files[@]}"; do
            [ -s "$out/$req" ] || return 1
        done
    done
    return 0
}

native_mark_prebuilt_valid() {
    local out="$1"
    if [ -n "${GALAXY_CI_PREBUILT_HASH:-}" ]; then
        printf '%s\n' "$GALAXY_CI_PREBUILT_HASH" > "$out/.prebuilt-hash"
    fi
}

# Reads a local.properties entry and prints it in a shell-friendly form.
# Android Studio writes java.util.Properties escapes into that file (for example
# "sdk.dir=D\:\\Android"), so backslash escapes are removed and Windows separators are
# normalised to '/' for the bash tooling.
native_read_property() {
    local file="$1"
    local key="$2"
    local line value out="" char i=0
    [ -f "$file" ] || return 1
    line="$(grep -E "^${key//./\\.}[[:space:]]*=" "$file" | head -n1)" || return 1
    [ -n "$line" ] || return 1
    value="${line#*=}"
    while [ "$i" -lt "${#value}" ]; do
        char="${value:$i:1}"
        if [ "$char" = '\' ] && [ "$((i + 1))" -lt "${#value}" ]; then
            i=$((i + 1))
            char="${value:$i:1}"
        fi
        out="$out$char"
        i=$((i + 1))
    done
    printf '%s' "$out" | tr '\\' '/'
}

native_set_reproducible_env() {
    export LC_ALL=C
    export TZ=UTC
    umask 022
    if [ -z "${SOURCE_DATE_EPOCH:-}" ]; then
        SOURCE_DATE_EPOCH="$(git -C "$REPO_ROOT" log -1 --format=%ct 2>/dev/null || printf '1')"
        export SOURCE_DATE_EPOCH
    fi
    local work_real ndk_real native_path_root
    work_real="$(cd "$WORK" && pwd -P)"
    ndk_real="$(cd "$NDK_DIR" && pwd -P)"
    NATIVE_REPRO_FLAGS="-ffile-prefix-map=$WORK=/usr/src/refra-native -ffile-prefix-map=$work_real=/usr/src/refra-native -ffile-prefix-map=$NDK_DIR=/opt/android-ndk -ffile-prefix-map=$ndk_real=/opt/android-ndk"
    # Windows drive paths (C:/...) contain a ':' that the NDK launcher reads as a path-list
    # separator, corrupting -ffile-prefix-map. Reproducible remapping is a Unix-only guarantee,
    # so drop the flags rather than passing values the compiler cannot parse.
    for native_path_root in "$WORK" "$NDK_DIR"; do
        case "$native_path_root" in
            [A-Za-z]:*) NATIVE_REPRO_FLAGS="" ;;
        esac
    done
    export NATIVE_REPRO_FLAGS
}
