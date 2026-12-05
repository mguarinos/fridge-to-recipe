# Fridge to Recipe

A proof of concept for local AI on Android: type what is in your fridge and a language model running
on the phone suggests up to three recipes. Nothing you type leaves the device.

It runs Gemma 3 and Gemma 4 through [LiteRT-LM](https://developers.google.com/edge/litert-lm/overview),
on the CPU or, on a Tensor G5 phone, on the NPU.

<p>
  <img src="docs/images/home.png" width="240" alt="Ingredient input">
  <img src="docs/images/generate.gif" width="240" alt="Recipes being generated on the NPU">
  <img src="docs/images/race-replay.gif" width="240" alt="The same prompt on NPU and CPU">
</p>
<p>
  <img src="docs/images/results.png" width="240" alt="Three recipe ideas, collapsed">
  <img src="docs/images/recipe.png" width="240" alt="An expanded recipe">
  <img src="docs/images/assistant.png" width="240" alt="The cooking assistant">
</p>

## Features

- Recipes within a time limit, for a number of servings, using your ingredients and staples, listed
  collapsed and opened one at a time.
- Foods to avoid: recipes that mention them are hidden, and assistant answers get a warning.
- A cooking assistant to ask follow-up questions about a recipe.
- An NPU vs CPU race with the same model and prompt.
- Saved recipes, per-call performance statistics and a diagnostics screen.
- English, French and Spanish. Works offline once a model is installed.

## Models

| Model | Download | Runs on | Hugging Face account |
|---|---|---|---|
| Gemma 3 1B (default) | 584 MB | CPU | Needed (gated, [Gemma Terms](https://ai.google.dev/gemma/terms)) |
| Gemma 4 E2B | 2.59 GB | CPU | Not needed ([Gemma 4 licence](https://ai.google.dev/gemma/docs/gemma_4_license)) |
| Gemma 4 E2B, NPU (experimental) | 3.21 GB | Tensor G5 | Not needed |

Models are downloaded or imported in the app and are not part of this repository.

## Requirements

Android 12 or newer on arm64. The app offers Gemma 3 from 3 GiB of RAM and Gemma 4 from 7 GiB.
So far it has only been tried on a Pixel 10 Pro.

## Build

JDK 17 and the Android SDK with `platforms;android-37.2`.

```sh
export ANDROID_HOME=/path/to/android/sdk
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Model installation and troubleshooting are in [docs/SETUP.md](docs/SETUP.md).

## Results

Pixel 10 Pro (Tensor G5), Android 17.

<!-- BENCHMARKS: replace every TBD with figures from eval/RESULTS.md -->

| | Gemma 3 1B CPU | Gemma 4 E2B CPU | Gemma 4 E2B NPU |
|---|---|---|---|
| Engine load, cold | TBD | TBD | TBD |
| Time to first token | TBD | TBD | TBD |
| Prefill, tokens/s | TBD | TBD | TBD |
| Decode, tokens/s | TBD | TBD | TBD |
| Full answer, median | TBD | TBD | TBD |
| Peak process memory | TBD | TBD | TBD |
| Readable JSON after at most one retry | TBD | TBD | TBD |

How these are measured: [docs/EVALUATION.md](docs/EVALUATION.md).

## Limitations

- "Foods to avoid" matches words, a few synonyms and short lists for groups such as nuts or dairy.
  It cannot see ingredients hidden inside products. **It is not an allergen guarantee.**
- AI suggestions can be wrong. Check cooking times, allergens and food safety yourself.
- The NPU path depends on a chip-specific model file. It is only used after a self-test passes, with a
  CPU model as fallback.
- The release (R8) build has not been tried on a phone.

## Privacy

Generation happens on the phone and the app has no accounts, analytics or server. It uses the network
to download models and checksums from Hugging Face. The token is stored encrypted with an Android
Keystore key, only sent to `huggingface.co`, and excluded from backups together with saved recipes,
statistics and models. Third-party libraries in the APK have not been audited for network use.

## Licence

The code is under the [Apache License 2.0](LICENSE). Models have their own terms. The built app includes
third-party software listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md), including Google Play
libraries pulled in by LiteRT that are not open source, so check those before distributing an APK.
