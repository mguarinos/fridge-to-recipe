#!/usr/bin/env bash
# Copies the evaluation reports from the phone into eval/results/raw/ (ignored by git).
# Usage: scripts/eval_pull.sh [destination]. Set ANDROID_SERIAL when several devices are attached.
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
destination=${1:-$root/eval/results/raw}
adb=${ADB:-adb}
remote=/sdcard/Android/data/com.mguarinos.fridgetorecipe/files/eval

"$adb" get-state >/dev/null

if ! listing=$("$adb" shell "ls $remote" </dev/null); then
    echo "No reports on the device ($remote)." >&2
    exit 1
fi

mkdir -p "$destination"
count=0
for name in $(printf '%s\n' "$listing" | tr -d '\r'); do
    case $name in
        results-*.json)
            "$adb" pull "$remote/$name" "$destination/$name" </dev/null >/dev/null
            echo "$destination/$name"
            count=$((count + 1))
            ;;
    esac
done

if [ "$count" -eq 0 ]; then
    echo "No reports on the device ($remote)." >&2
    exit 1
fi
echo "Pulled $count report(s). Next: python3 scripts/eval_summarize.py"
