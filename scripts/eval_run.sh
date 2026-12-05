#!/usr/bin/env bash
# Builds, installs and runs the evaluation on the connected phone, then pulls the reports.
#
# Usage: scripts/eval_run.sh [--no-install] [--cases en-01,fr-04] [test ...]
#   test: gemma3BatchOfThree gemma3OnePerCall gemma4NpuBatchOfThree gemma4NpuOnePerCall
#         gemma4CpuBatchOfThree gemma4CpuOnePerCall (default: all; models that are not installed
#         are skipped)
#
# Never use ./gradlew connectedDebugAndroidTest: it uninstalls the app together with its models.
set -euo pipefail

root=$(cd "$(dirname "$0")/.." && pwd)
adb=${ADB:-adb}
package=com.mguarinos.fridgetorecipe
runner=$package.test/androidx.test.runner.AndroidJUnitRunner

install=1
cases=
tests=()
while [ $# -gt 0 ]; do
    case $1 in
        --no-install) install=0 ;;
        --cases)
            cases=${2:?--cases needs a comma-separated list of case ids}
            shift
            ;;
        -h | --help)
            sed -n '2,9p' "$0"
            exit 0
            ;;
        -*)
            echo "Unknown option $1" >&2
            exit 2
            ;;
        *) tests+=("$1") ;;
    esac
    shift
done
if [ ${#tests[@]} -eq 0 ]; then
    tests=(gemma3BatchOfThree gemma3OnePerCall gemma4NpuBatchOfThree gemma4NpuOnePerCall
        gemma4CpuBatchOfThree gemma4CpuOnePerCall)
fi
if [ -n "$cases" ] && ! [[ $cases =~ ^[a-z0-9,-]+$ ]]; then
    echo "Invalid case list: $cases" >&2
    exit 2
fi

"$adb" get-state >/dev/null

if [ "$install" -eq 1 ]; then
    (cd "$root" && ./gradlew assembleDebug assembleDebugAndroidTest)
    # -r keeps the app's data, and with it the installed models.
    "$adb" install -r "$root/app/build/outputs/apk/debug/app-debug.apk"
    "$adb" install -r -t "$root/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk"
fi

# Keep the screen on while plugged in, and put the previous setting back afterwards.
stay_on=$("$adb" shell settings get global stay_on_while_plugged_in </dev/null | tr -d '\r')
restore() {
    if [[ $stay_on =~ ^[0-9]+$ ]]; then
        "$adb" shell settings put global stay_on_while_plugged_in "$stay_on" </dev/null || true
    fi
}
trap restore EXIT
"$adb" shell svc power stayon true </dev/null
"$adb" shell input keyevent KEYCODE_WAKEUP </dev/null
"$adb" shell wm dismiss-keyguard </dev/null || true

mkdir -p "$root/eval/results/raw"
failed=()
for test in "${tests[@]}"; do
    if ! [[ $test =~ ^[A-Za-z0-9]+$ ]]; then
        echo "Invalid test name: $test" >&2
        exit 2
    fi
    log="$root/eval/results/raw/instrument-$(date +%Y%m%d-%H%M%S)-$test.log"
    arguments=(-w -e eval true -e class "$package.eval.EvalTest#$test")
    if [ -n "$cases" ]; then
        arguments+=(-e evalCases "$cases")
    fi
    echo "== $test"
    "$adb" shell am instrument "${arguments[@]}" "$runner" </dev/null | tee "$log" || true
    # am instrument exits with 0 even when tests fail, so the output decides.
    if grep -qE 'FAILURES!!!|INSTRUMENTATION_FAILED|Process crashed|shortMsg=' "$log" ||
        ! grep -qE '^OK \(' "$log"; then
        failed+=("$test")
    fi
done

"$root/scripts/eval_pull.sh" || true

if [ ${#failed[@]} -gt 0 ]; then
    echo "Failed: ${failed[*]} (see the logs in eval/results/raw/ and docs/EVALUATION.md)" >&2
    exit 1
fi
