# Setup

How to build the app, install a model and fix errors.

## 1. Build and install the app

1. Install JDK 17 and the Android SDK, including `platforms;android-37.2`:

   ```sh
   sdkmanager "platforms;android-37.2" "build-tools;37.0.0" "platform-tools"
   ```

2. Build and install on a phone with USB debugging enabled:

   ```sh
   export ANDROID_HOME=/path/to/android/sdk
   ./gradlew assembleDebug
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

## 2. First start

The app opens on **Model setup** until the safety notice is accepted and the selected model is
installed. Only models your phone can run are listed (see the [README](../README.md#requirements)).

Free storage needed before a download or an import is the model size plus 512 MB, and at least 1 GiB:
about 1.1 GB for Gemma 3 1B, 3.7 GB for Gemma 4 E2B NPU and 3.1 GB for Gemma 4 E2B CPU. An import copies
the file, so the original also keeps using space until you delete it.

## 3. Gemma 3 1B (gated: account and token needed)

1. Sign in to [Hugging Face](https://huggingface.co/) and open
   [litert-community/Gemma3-1B-IT](https://huggingface.co/litert-community/Gemma3-1B-IT). Accept the
   Gemma licence there (**Accept on Hugging Face** in the app opens the page).
2. Create a token of type **Read**
   ([new token](https://huggingface.co/settings/tokens/new?tokenType=read)). A fine-grained token must
   also allow reading gated repositories.
3. Paste the token into the app and tap **Save token**. It is only entered in the app.
4. Tap **Download**, or import the file (section 5).

The checksum of this file is visible only to accounts that accepted the licence, so the app reads it
with your token before the first download **or import**. Both need a connection that first time.

## 4. Gemma 4 E2B (no account needed)

Select the NPU or CPU variant and tap **Download**, or import the file.

The NPU variant is listed only on Tensor G5 phones and is experimental. After installation the app runs
an NPU test that generates a few tokens, with a 60 second limit. The result is kept until the app
version, the model file or the Android build changes. If the test fails, the app switches to an installed
CPU model (Gemma 4 E2B CPU first, then Gemma 3 1B) or offers one. Each CPU model is a separate download.
The test passes on a Pixel 10 Pro.

## 5. Download or import

**Download.** Runs in the background with a progress notification (allow notifications to see it).
**Download on Wi-Fi only** is on by default and means an unmetered network. An interrupted download keeps
its partial file and resumes. The file is checked by size and SHA-256 before it is installed.

**Import.** Get the exact `.litertlm` file listed under [Sources](#sources), for example with a browser
on the phone, then tap **Import file** and pick it. The app recognises the model by size and checksum;
the file name does not matter.

You can switch, delete and add models later under **Settings**, and delete the token there.

### Developer import over adb (debug builds only)

Start the app once, then push the file into the app's external folder:

```sh
adb push gemma-4-E2B-it.litertlm /sdcard/Android/data/com.mguarinos.fridgetorecipe/files/models/
```

Restart the app, or tap **Debug: import from adb folder** in Model setup. Files whose size matches a
model are verified, moved into private storage and removed from the folder. Gemma 3 still needs a saved
token and a connection for its checksum. Release builds do not read this folder.

`adb uninstall` (and `./gradlew connectedDebugAndroidTest`, which uninstalls afterwards) deletes the
app together with its models. Use `adb install -r` to update.

## 6. Errors and fixes

### Download and import

| Message starts with | Cause | Fix |
|---|---|---|
| "Access refused." | The licence of the gated model is not accepted by the token's account, or a fine-grained token cannot read gated repositories | Accept the licence on the model page with the same account, check the token's permissions, retry |
| "Hugging Face rejected the token." | The token is wrong, revoked or expired | Create a new read token, save it, retry |
| "No token is saved." | Gemma 3 without a token | Save a read token while online, then download or import again |
| "That doesn’t look like a token." | Spaces or other unexpected characters in the pasted text | Copy the token again |
| "The token could not be saved." | Storing it on the phone failed | Retry; restart the app |
| "Not enough free storage." | Less free space than listed in section 2 | Free space and retry |
| "The file is damaged (checksum mismatch)" | The data differs from the published file; the bad copy is removed | Download again, or import a fresh copy |
| "The file size is wrong" | Incomplete or different file | Download again, or import a complete copy |
| "Couldn’t reach Hugging Face." | No connection, or the server failed after the automatic retries | Check the connection and retry; the partial download is kept |
| "This file doesn’t match any supported model" | Wrong or truncated file chosen for import | Pick the exact file listed under Sources |
| "This is a known model file, but this phone can’t run it" | NPU file on another chip, or too little memory | Choose a model listed in setup |
| "Something went wrong." | Any other failure, including an import source that cannot be read | Retry; copy the file to local storage before importing; restart the app |
| The download does not progress | Waiting for an unmetered network (Wi-Fi only) or for free storage | Connect to Wi-Fi or turn **Download on Wi-Fi only** off; free space |

### NPU and generation

| Message starts with | Cause | Fix |
|---|---|---|
| "NPU unavailable on this phone or system build." | The NPU test failed, timed out, produced nothing, or the app stopped during it | Use a CPU model. You can run the test again from Settings, setup or Diagnostics, for example after a system update |
| "The model’s answer couldn’t be read." | The model did not return usable data, even after the automatic retry | Try again |
| "No idea respected your limits." | Every recipe was over the time limit, used a food to avoid or was incomplete | Allow more time or change ingredients or avoided foods |
| "The model isn’t ready." | The selected model is not installed | Open model setup |
| "The model stopped with an error." | The inference runtime failed | Retry; open Diagnostics to see the error; try another model |
| "Not enough free memory." | Not enough free RAM to load the model | Close other apps, or choose Gemma 3 1B |

## 7. Device tests (developers)

Instrumented tests need a connected arm64 phone with the models already installed; tests for missing
models are skipped.

```sh
./gradlew assembleDebug assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -e class com.mguarinos.fridgetorecipe.llm.LiteRtLmSmokeTest \
  com.mguarinos.fridgetorecipe.test/androidx.test.runner.AndroidJUnitRunner
```

The evaluation of recipe quality and speed is described in [EVALUATION.md](EVALUATION.md).

## Sources

The model facts the app pins, from
[`ModelCatalog.kt`](../app/src/main/kotlin/com/mguarinos/fridgetorecipe/model/ModelCatalog.kt), read from
the Hugging Face API (`/api/models/<repo>` and `/api/models/<repo>/tree/<revision>`).

| Model (ID) | Repository | Revision | File | Bytes | SHA-256 | Gated | Licence |
|---|---|---|---|---|---|---|---|
| Gemma 3 1B (`gemma3-1b-cpu`) | [litert-community/Gemma3-1B-IT](https://huggingface.co/litert-community/Gemma3-1B-IT/tree/a9bd85643f05cdb1e5cd5af7ba4e74b0e8210ca0) | `a9bd85643f05cdb1e5cd5af7ba4e74b0e8210ca0` | `Gemma3-1B-IT_multi-prefill-seq_q4_ekv4096.litertlm` | 584417280 | hidden by the gated repository; read with your token at this revision | Yes | [Gemma Terms of Use](https://ai.google.dev/gemma/terms) |
| Gemma 4 E2B NPU (`gemma4-e2b-npu-g5`) | [litert-community/gemma-4-E2B-it-litert-lm](https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/tree/2e12bfd869b2962984f97a1f2a26807316d534cc) | `2e12bfd869b2962984f97a1f2a26807316d534cc` | `gemma-4-E2B-it_Google_Tensor_G5.litertlm` | 3206299658 | `72d056066f34362adcecf6b76995de67ad899f6f33dfe9079593c1acd2984191` | No | Apache-2.0 ([Gemma 4 licence](https://ai.google.dev/gemma/docs/gemma_4_license)) |
| Gemma 4 E2B CPU (`gemma4-e2b-cpu`) | same repository | `2e12bfd869b2962984f97a1f2a26807316d534cc` | `gemma-4-E2B-it.litertlm` | 2588147712 | `181938105e0eefd105961417e8da75903eacda102c4fce9ce90f50b97139a63c` | No | Apache-2.0 ([Gemma 4 licence](https://ai.google.dev/gemma/docs/gemma_4_license)) |

A file's download address is
`https://huggingface.co/<repository>/resolve/<revision>/<file>`.

The Gemma 4 repository also publishes a Tensor G6 build. This version does not use it.
