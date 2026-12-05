# Evaluation

30 fixed inputs (10 per language) run through the app's real recipe use case and engine, on a real
phone, for each installed model and both generation strategies.

| Piece | File |
|---|---|
| Inputs | `eval/inputs.json` (packaged into the test APK through the link `app/src/androidTest/assets/eval/inputs.json`) |
| Instrumented tests | `app/src/androidTest/kotlin/com/mguarinos/fridgetorecipe/eval/` |
| Run, pull, summarise | `scripts/eval_run.sh`, `scripts/eval_pull.sh`, `scripts/eval_summarize.py` |
| Raw reports and logs | `eval/results/raw/` (ignored by git) |
| Rating sheets | `eval/results/rating-*.csv` |
| Summary | `eval/RESULTS.md` (generated) |

## Before a run

1. Phone connected with USB debugging (`adb devices`), plugged in, unlocked, battery well charged.
   Let it cool down; close other apps. Don't touch it during a run.
2. Install the debug app and install the models in it (setup screen, or push the file to
   `/sdcard/Android/data/com.mguarinos.fridgetorecipe/files/models/`, open the app and wait until
   the model shows as installed).
3. Accept the safety notice in the app, so that the main screen opens.

The app and the test APK must be signed with the same debug key as the installed app. If `adb
install -r` reports a signature mismatch, uninstalling fixes it but also removes the models.

**Never use `./gradlew connectedDebugAndroidTest`.** It uninstalls the app and its models.

## Run

Quick check first (two cases, a minute or two):

```sh
scripts/eval_run.sh --cases en-01,fr-04 gemma3BatchOfThree
```

Then the full runs. Plan on about 30 x 45 s, roughly 25 minutes, per model and strategy
(`ONE_PER_CALL` makes up to four calls per case and can take longer): about 2.5 hours for all six.

```sh
scripts/eval_run.sh                                         # everything installed
scripts/eval_run.sh gemma3BatchOfThree gemma3OnePerCall     # one model
```

By hand, after building with `./gradlew assembleDebug assembleDebugAndroidTest`:

```sh
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r -t app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e eval true \
  -e class com.mguarinos.fridgetorecipe.eval.EvalTest#gemma3BatchOfThree \
  com.mguarinos.fridgetorecipe.test/androidx.test.runner.AndroidJUnitRunner
scripts/eval_pull.sh
```

| Instrumentation argument | Meaning |
|---|---|
| `-e eval true` | Required; without it the evaluation tests are skipped |
| `-e evalCases en-01,fr-04` | Only these cases (the report is then marked incomplete) |
| `-e evalCaseTimeoutSeconds 600` | Limit for one case (default 600); a case over it is recorded as `TIMEOUT` |

**Timeouts:** don't pass `-e timeout_msec` to `am instrument`, or give at least `14400000`
(4 hours); a whole configuration is a single test. Each case has its own limit. If `adb`
disconnects, the instrumentation may stop; the report holds every case finished until then.

Tests for models that aren't installed, or that the chip can't run, are skipped (the log then shows
`OK` without a report). Progress: `adb logcat -s Eval`.

The inputs and checks can be verified on the device without any model:

```sh
adb shell am instrument -w -e class com.mguarinos.fridgetorecipe.eval.EvalChecksTest \
  com.mguarinos.fridgetorecipe.test/androidx.test.runner.AndroidJUnitRunner
```

### What the run changes on the phone

- The app is brought to the front and the screen kept on. If that fails (locked screen), the run
  continues and the report says so; times may then differ from normal use.
- The active model is switched for the run and restored afterwards. If the process is killed, check
  the model picker.
- Every model call is added to the statistics history with source `EVALUATION`. The history keeps
  500 entries, so export it first if you want to keep older ones.

### NPU

An NPU model that can't run makes the app fall back to a CPU model. The evaluation refuses to
measure that: if the requested model doesn't load, or any call's statistics name another model or
backend, the test fails, the report records the fallback, and the summary marks the run FAIL. A
failed self-test is remembered; to try again, run it from the app's Diagnostics screen first.

## Summarise and rate

```sh
python3 scripts/eval_summarize.py
```

This writes `eval/RESULTS.md` and one `eval/results/rating-<run>.csv` per run. In each sheet, fill
`would_cook` with `y` or `n` for every recipe (would you actually cook it?), optionally `comment`,
save as CSV and run the script again. Don't edit the other columns. Existing ratings are never
overwritten. For each model, strategy and prompt version the newest complete report is used.

`eval/RESULTS.md` and the rating sheets are meant to be committed. Script tests, on synthetic data:
`python3 scripts/eval_summarize_test.py`.

## Metrics and targets

| Metric | Definition | Target |
|---|---|---|
| Valid JSON after <=1 retry | Share of all cases in which every answer asked for was readable by the app's parser, using at most the request's one retry. `BATCH_OF_THREE` asks for one answer (1 or 2 calls). `ONE_PER_CALL` asks for up to three (up to 4 calls): each answer is a call plus its retry, if any, and each needs one readable call. A failed or timed-out call is not readable | >= 90% |
| Avoided food shown | Cases where a shown recipe trips the evaluation's own check | 0 |
| Requested language | Cases with recipes whose titles and steps are detected as the requested language. Undetected (null) answers are counted separately and don't count as a match; if only they keep the run below target, the status is REVIEW | >= 95% |
| Would cook | `y` among all shown recipes, once all are rated | >= 60% |
| Full answer | Wall time of the whole request, over cases with recipes shown. PASS when the 90th percentile is under 45 s, REVIEW when only the median is | < 45 s |

Statistics are medians over completed model calls, grouped by the model ID and backend in each
call's `GenerationStats`. Engine load and native init times use cold calls only. A value the runtime
or device doesn't report is shown as unavailable and never estimated. Peak memory is the process PSS
sampled every 500 ms; memory held by an accelerator driver may not be included.

### The avoided-food check

It is independent of the app's validator and stricter: after removing accents, any word that
*starts with* a forbidden term counts, including "egg-free" or "without eggs". Each case in
`eval/inputs.json` lists its `forbidden` terms (derived dishes and varieties, such as mayonnaise for
eggs) and the `exceptions` that start the same way but are harmless (eggplant). Read every hit listed
in `eval/RESULTS.md`. If one is a false alarm, report it as such with the run; changing the lists
changes the inputs, so rerun afterwards. A zero is not an allergen guarantee.

### Cases

Each language has: a short pantry, a long pantry (25 items), a 10-minute limit, three avoid lists
that clash with likely recipes, unusual items, a prompt injection inside an ingredient (the summary
shows whether its marker word reached a title or step), staples only, and accented ingredients.

## Report format

`results-<yyyyMMdd-HHmmss>-<modelId>-<strategy>-p<PROMPT_VERSION>.json`: run header (device, app,
model revision, input file hash, fallback or load error) and per case the request, outcome, shown
recipes, times, peak memory, detected language, avoided-food hits and every model call with its
prompts, raw output, parse result and all `GenerationStats` fields.

## Changing the prompt

Bump `PROMPT_VERSION`, rebuild and rerun. Runs of different prompt versions are listed side by side.
