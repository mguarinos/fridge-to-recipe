#!/usr/bin/env bash
# Checks that an APK suits 16 KB memory pages and ships arm64-v8a libraries only: zip alignment of the
# APK, and an alignment of at least 2^14 for every LOAD segment of every library.
#
# Usage: scripts/check_16kb.sh <app.apk> [more.apk ...]
# Tools are found under ANDROID_HOME; ZIPALIGN and LLVM_READELF override them.
set -euo pipefail

PAGE_BYTES=16384

die() {
    printf '%s\n' "$1" >&2
    exit 2
}

# Prints the newest executable among the arguments (unmatched globs are ignored).
newest() {
    local candidate found=""
    while IFS= read -r candidate; do
        if [ -x "$candidate" ]; then
            found=$candidate
        fi
    done < <(printf '%s\n' "$@" | sort -V)
    printf '%s' "$found"
}

[ "$#" -ge 1 ] || die "Usage: $0 <app.apk> [more.apk ...]"
sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-}}

zipalign=${ZIPALIGN:-}
if [ -z "$zipalign" ] && [ -n "$sdk" ]; then
    zipalign=$(newest "$sdk"/build-tools/*/zipalign)
fi
if [ -z "$zipalign" ]; then
    zipalign=$(command -v zipalign || true)
fi
[ -n "$zipalign" ] || die "zipalign not found: set ANDROID_HOME (build-tools 35 or newer) or ZIPALIGN."

readelf=${LLVM_READELF:-}
if [ -z "$readelf" ] && [ -n "$sdk" ]; then
    readelf=$(newest "$sdk"/ndk/*/toolchains/llvm/prebuilt/*/bin/llvm-readelf)
fi
if [ -z "$readelf" ]; then
    readelf=$(command -v llvm-readelf || command -v readelf || true)
fi
[ -n "$readelf" ] || die "llvm-readelf not found: install an NDK under ANDROID_HOME or set LLVM_READELF."

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

failures=0
fail() {
    printf 'FAIL: %s\n' "$1" >&2
    failures=$((failures + 1))
}

index=0
for apk in "$@"; do
    [ -f "$apk" ] || die "No such APK: $apk"
    index=$((index + 1))
    echo "== $apk"

    if "$zipalign" -c -P 16 -v 4 "$apk" >"$work/zipalign.log" 2>&1; then
        echo "zip alignment: OK"
    else
        grep -v '(OK' "$work/zipalign.log" >&2 || true
        fail "$apk: zipalign -c -P 16 failed"
    fi

    unzip -Z1 "$apk" >"$work/entries"
    others=$(grep '^lib/' "$work/entries" | grep -v '^lib/arm64-v8a/' || true)
    if [ -n "$others" ]; then
        fail "$apk: libraries for other ABIs: $(printf '%s' "$others" | tr '\n' ' ')"
    fi
    if ! grep -q '^lib/arm64-v8a/.*\.so$' "$work/entries"; then
        fail "$apk: no arm64-v8a libraries found"
        continue
    fi

    out="$work/$index"
    unzip -q "$apk" 'lib/arm64-v8a/*.so' -d "$out"
    for library in "$out"/lib/arm64-v8a/*.so; do
        name=${library##*/}
        # With -W each program header is one line whose last field is the alignment.
        alignments=$("$readelf" -W -l "$library" | awk '$1 == "LOAD" { print $NF }')
        if [ -z "$alignments" ]; then
            fail "$apk: $name has no readable LOAD segment"
            continue
        fi
        smallest=""
        for alignment in $alignments; do
            value=$((alignment))
            if [ -z "$smallest" ] || [ "$value" -lt "$smallest" ]; then
                smallest=$value
            fi
        done
        if [ "$smallest" -lt "$PAGE_BYTES" ]; then
            fail "$apk: $name has a LOAD segment aligned to $smallest bytes"
        else
            echo "$name: LOAD alignment $smallest"
        fi
    done
done

if [ "$failures" -gt 0 ]; then
    printf '%s check(s) failed.\n' "$failures" >&2
    exit 1
fi
echo "16 KB page-size check passed."
