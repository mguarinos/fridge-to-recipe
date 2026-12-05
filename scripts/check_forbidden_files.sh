#!/usr/bin/env bash
# Fails when the Git index holds files that must never be published: model files, keystores, local
# configuration, files over 20 MB, Hugging Face tokens or private keys.
#
# Usage: scripts/check_forbidden_files.sh [repository-directory]
# Only tracked (or staged) content is checked, not the history. Matching secrets are never printed.
set -euo pipefail

MAX_BYTES=$((20 * 1024 * 1024))
TOKEN_PATTERN='hf_[A-Za-z0-9]{30,}'
KEY_PATTERN='-----BEGIN ([A-Z0-9]+ )*PRIVATE KEY( BLOCK)?-----'

cd "${1:-.}"
cd "$(git rev-parse --show-toplevel)"

work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

failures=0
fail() {
    printf 'FORBIDDEN: %s\n' "$1" >&2
    failures=$((failures + 1))
}

# Written to a file first, so that a failing Git command stops the script.
git ls-files -z >"$work/names"
while IFS= read -r -d '' path; do
    name=$(printf '%s' "${path##*/}" | tr '[:upper:]' '[:lower:]')
    case "$name" in
        *.litertlm | *.task | *.tflite) fail "$path (model file)" ;;
        *.jks | *.keystore) fail "$path (keystore)" ;;
        local.properties | keystore.properties) fail "$path (local configuration)" ;;
    esac
done <"$work/names"

# Sizes come from the index, so that the check matches what would be committed.
git ls-files -s -z >"$work/entries"
while IFS= read -r -d '' entry; do
    meta=${entry%%$'\t'*}
    path=${entry#*$'\t'}
    read -r mode object _ <<<"$meta"
    # Submodule entries have no blob here.
    [ "$mode" = "160000" ] && continue
    size=$(git cat-file -s "$object")
    if [ "$size" -gt "$MAX_BYTES" ]; then
        fail "$path (larger than 20 MB: $size bytes)"
    fi
done <"$work/entries"

# Reports the files whose indexed content matches; binary files are searched too.
search() {
    local pattern=$1 reason=$2 status=0 path
    git grep --cached -a -l -z -E -e "$pattern" >"$work/matches" || status=$?
    # 1 means no match; anything above is an error that must not pass silently.
    if [ "$status" -gt 1 ]; then
        printf 'git grep failed with status %s\n' "$status" >&2
        exit "$status"
    fi
    while IFS= read -r -d '' path; do
        fail "$path ($reason)"
    done <"$work/matches"
}

search "$TOKEN_PATTERN" "contains a Hugging Face token"
search "$KEY_PATTERN" "contains a private key"

if [ "$failures" -gt 0 ]; then
    printf '%s forbidden item(s) found.\n' "$failures" >&2
    exit 1
fi
echo "No forbidden files."
