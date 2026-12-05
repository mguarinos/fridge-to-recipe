# Architecture

One Gradle module (`:app`), manual dependency injection and one-way data flow: a ViewModel exposes a
`StateFlow` of UI state and the UI sends events back. Versions are pinned in
[`gradle/libs.versions.toml`](../gradle/libs.versions.toml).

## Packages

Under `app/src/main/kotlin/com/mguarinos/fridgetorecipe/`:

| Package | Contents |
|---|---|
| `domain/` | Pure Kotlin: ingredient cleaning and matching, prompt, parser, validator, language detector, the recipe use case |
| `llm/` | LiteRT-LM engine, engine manager, device capabilities, NPU self-test |
| `model/` | Model catalog, download, import, verification, token storage |
| `data/` | Room 3 database (saved recipes, run statistics) and DataStore settings |
| `ui/` | Compose screens: setup, input, results, assistant, race, saved, settings, licences, diagnostics and statistics; Navigation 3 |

`AppContainer` builds everything lazily through one factory per package (`DataModule`, `LlmModule`,
`ModelModule`, `DomainModule`). Interfaces shared between packages live in the `*Contracts.kt` files and
`RecipeGenerator.kt`.

## Flow of a request

1. `MainActivity` shows `AppNavigation`. It starts on Setup unless the safety notice is accepted and the
   active model is installed.
2. The input screen builds a `RecipeRequest`; the results screen collects `RecipeGenerator.generate`.
3. `GenerateRecipesUseCase` asks the `EngineManager` for a loaded engine, builds the prompt, streams the
   answer, parses it, validates the recipes and records `GenerationStats` for each model call.

The assistant (`ChatViewModel`) opens a new conversation for every question, seeded with the recent
exchanges as separate turns. The race (`RaceViewModel`) runs the NPU and CPU models one after the
other, because only one is loaded at a time, and replays both from their recorded timings.

## Domain rules

- `IngredientParser` splits on commas, semicolons and new lines, removes control characters, quotes and
  brackets, deduplicates ignoring case and accents, and keeps at most 30 chips of 40 characters.
- `PromptBuilder` puts the rules in the system prompt and the ingredients, treated as data, in the user
  prompt. `PROMPT_VERSION` is bumped on every change of text.
- Strategies: `BATCH_OF_THREE` (one call for three recipes) or `ONE_PER_CALL`. A request has one extra
  call to spend when a call yields nothing that can be shown. `defaultStrategyFor` currently returns
  `BATCH_OF_THREE` for all three models, pending evaluation.
- `RecipeValidator` rejects incomplete recipes, recipes over the time limit and recipes mentioning a
  food to avoid (words, synonyms and the `FoodGroups` lists, **not an allergen guarantee**), removes duplicates, keeps at
  most three and flags `used` items that were not given.

## Engine and NPU

- `LiteRtLmEngine` holds at most one native model. One mutex serialises loading, unloading and
  generation, each call opens a new conversation, and cancelling the collector cancels the native call.
- `DefaultEngineManager` loads the active model on first use, checks free memory first (half the file
  size plus 384 MiB, a heuristic still to be tuned), and releases an idle engine when Android asks for
  memory or moves the app to the background.
- The NPU model is listed only when the chip is Google Tensor G5. It is loaded only after
  `NpuSelfTest` passed for the current key (model file, app version code, `Build.FINGERPRINT`). A marker
  written before the test turns a native crash into a recorded failure.
- When the NPU model cannot run, an installed CPU model serves the request (Gemma 4 E2B CPU, then Gemma
  3 1B). So read the model actually used from `GenerationStats.modelId`.
- On CPU each call gets a random sampler seed. On NPU no sampler settings are passed.
- Native libraries are extracted at install (`useLegacyPackaging`) because the NPU dispatch library is
  loaded by path from the app's native library directory.

## Models

- `ModelCatalog` pins repository, revision, file name, size and SHA-256. Gemma 3's SHA-256 is empty
  there: `ExpectedHashResolver` reads it with the user's token from the tree API and caches it.
- Downloads and imports run as WorkManager foreground workers into a `.part` file under
  `filesDir/models/`, verify size and SHA-256, then rename atomically. Downloads resume with `Range`.
- `HfHttp` follows redirects itself, over HTTPS only, and sends the token only to `huggingface.co`.
- `TokenStore` keeps the token as AES-GCM ciphertext with an Android Keystore key.
- The adb import folder and HTTP header logging (credentials redacted) exist in debug builds only; the
  release source set replaces both with no-ops.

## Data

- Room 3 database `fridge-to-recipe.db` with the bundled SQLite driver: saved recipes and run
  statistics (never ingredients or model output in statistics; at most 500 runs). The schema is exported
  to `app/schemas/`.
- DataStore files hold settings, the encrypted token and NPU test results.
- Both backup rule files exclude the database, the token and the model folders.

## Statistics

Every model call produces `GenerationStats`: load and initialisation times, token counts and rates from
the runtime's benchmark information, time to first token, memory, thermal status and battery
temperature. A value the runtime or device does not report stays null and is shown as unavailable.

## Testing

- `./gradlew testDebugUnitTest`: JUnit, coroutines test, Turbine, MockWebServer and Robolectric (SDK 35,
  because newer SDKs need Java 21), including Compose UI tests. `FakeLlmEngine` lives in `src/test`.
- `litertlm-android` ships Java 25 class files, so JDK 17 unit tests cannot load its classes; code that
  touches it is covered by instrumented tests only.
- The bundled SQLite driver is not exercised on the JVM.
- Instrumented tests and the evaluation need a phone: see [SETUP.md](SETUP.md#7-device-tests-developers)
  and [EVALUATION.md](EVALUATION.md).

## Build and release

- compileSdk 37.2, targetSdk 37, minSdk 31, arm64-v8a only, JDK 17, Gradle 9.9.3.
- Release builds use R8 and resource shrinking. [`app/proguard-rules.pro`](../app/proguard-rules.pro)
  keeps LiteRT-LM (its native code calls Kotlin members by name) and the names of navigation keys.
- `copy<Variant>Notices` copies `THIRD_PARTY_NOTICES.md` into the APK as the asset
  `third_party_notices.md`, which the Licences screen shows.

## CI

[`.github/workflows/ci.yml`](../.github/workflows/ci.yml) runs on pushes and pull requests:
`scripts/check_forbidden_files.sh` (no model files, keystores, local configuration, files over 20 MB,
Hugging Face tokens or private keys among tracked files; history is not scanned), the Gradle checks and
both builds, and `scripts/check_16kb.sh` on the APKs (16 KB zip and ELF alignment, arm64-v8a only). It
uploads the reports, but no APK.

## Licensing notes

The project's code is Apache-2.0. [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md) lists what the APK
contains, including Google Play libraries that LiteRT pulls in and that are not open source. Resolve that
and check the native libraries' notices before distributing a binary.
