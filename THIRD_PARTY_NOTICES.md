<!--
Maintainers: this file is copied into the APK by the copy<Variant>Notices Gradle tasks and shown on the
Licences screen. Regenerate the lists after any dependency change:
./gradlew :app:dependencies --configuration releaseRuntimeClasspath
-->
# Third-party notices

Fridge to Recipe's own code is licensed under the Apache License 2.0. This file covers the third-party
software in the release build of the app. Versions are those of the release runtime classpath.

AI models are not part of the app or of its source code. You download or import them yourself, under
their own terms: Gemma 3 under the Gemma Terms of Use (https://ai.google.dev/gemma/terms) and its
Prohibited Use Policy (https://ai.google.dev/gemma/prohibited_use_policy); Gemma 4 E2B under its own
licence (https://ai.google.dev/gemma/docs/gemma_4_license), listed by its repository as Apache-2.0.

## Components that are not open source

The LiteRT library pulls in the Google Play libraries below. They are not covered by the Apache License
and not by this project's licence.

Play Core Software Development Kit Terms of Service (https://developer.android.com/guide/playcore/license).
These terms allow Google's redistributable code to be copied and distributed solely as part of an app,
and do not allow modifying it or creating derivative works.

- com.google.android.play 0.1.1-alpha01: ai-delivery
- com.google.android.play 2.0.4: core-common
- com.google.android.play 2.3.0: asset-delivery

Android Software Development Kit License Agreement (https://developer.android.com/studio/terms).

- com.google.android.gms 18.2.0: play-services-tasks
- com.google.android.gms 18.4.0: play-services-basement

The open source software inside these Google libraries is listed in the third_party_licenses.txt file of
each artifact on Google's Maven repository (https://maven.google.com).

## On-device inference (native libraries)

The Apache License 2.0 is declared by the POM of each artifact, and each artifact carries LICENSE and
THIRD_PARTY_NOTICE.txt files. The LICENSE files also reproduce licences of code derived from other
projects. The full third-party copyright and licence texts are in the artifacts linked below; they are
not repeated here.

- LiteRT-LM 0.20.1 (com.google.ai.edge.litertlm:litertlm-android), https://github.com/google-ai-edge/LiteRT-LM.
  Artifact: https://dl.google.com/android/maven2/com/google/ai/edge/litertlm/litertlm-android/0.20.1/litertlm-android-0.20.1.aar
- LiteRT 2.4.1 (com.google.ai.edge.litert: litert, litert-api, litert-gpu), https://github.com/google-ai-edge/LiteRT.
  Artifacts: https://dl.google.com/android/maven2/com/google/ai/edge/litert/litert/2.4.1/litert-2.4.1.aar , https://dl.google.com/android/maven2/com/google/ai/edge/litert/litert-api/2.4.1/litert-api-2.4.1.aar and
  https://dl.google.com/android/maven2/com/google/ai/edge/litert/litert-gpu/2.4.1/litert-gpu-2.4.1.aar
- LiteRT NPU runtime for Google Tensor 2.4.1 (com.google.ai.edge.litert:litert-npu-runtime-google-tensor).
  Artifact: https://dl.google.com/android/maven2/com/google/ai/edge/litert/litert-npu-runtime-google-tensor/2.4.1/litert-npu-runtime-google-tensor-2.4.1.aar

### Components named in the LiteRT-LM third-party notice

Abseil, ahash, aho-corasick, allocator-api2, AndroidX libraries, android_system_properties, Animal Sniffer, antlr4rust, anyhow, arbitrary, atomic, base64, bazel_features_mock, bazelbuild/bazel_skylib, better_any, bit-set, bit-vec, blobby, block-buffer, block-padding, BoringSSL, bytemuck, bytemuck_derive, byteorder, castaway, cfg-if, chacha20, chrono, cipher, cmov, compact_str, const-oid, cpu_feature, cpufeatures, cpuinfo, crossbeam-deque, crossbeam-epoch, crossbeam-utils, crubit, crypto-common, ctutils, cxx, cxxbridge-macro, daachorse, Darts-clone, dary_heap, derive_arbitrary, derive_builder, derive_builder_macro, derivre, digest, Eigen 3, either, equivalent, Error Prone, esaxx-rs, fancy-regex, FlatBuffers, foldhash, FP16, FXdiv, gemmlowp, generic-array, getrandom, gloop, Gson, Guava JDK5, Guava JDK7, hashbrown, highway, HighwayHash, hybrid-array, iana-time-zone, ICU4C, indexmap, inout, itertools, itoa, java_annotations, json, JSpecify, Khronos OpenGL headers, Kiss FFT, KleidiAI, Kotlin coroutines, kotlinc, kotlinx_atomicfu, lazy_static, libc, libm, llguidance, lock_api, log, macro_rules_attribute, macro_rules_attribute-proc_macro, md-5, MediaPipe, minijinja, minimal-lexical, minizip, ml_drift, monostate, monostate-impl, murmur3, nom, num-traits, odml, once_cell, Ooura FFT, opencl_headers, openfst, parking_lot, parking_lot_core, paste, pastey, perfetto, ppv-lite86, program_image_remapper, Protocol Buffers, pthreadpool, rand, rand_chacha, rand_core, rayon, rayon-cond, rayon-core, RE2, regex, regex-automata, regex-syntax, rules_android, rules_rust, Rust libz bindings (Google patch), rustversion, ruy, ryu, SafeInt, scopeguard, SentencePiece, serde, serde_core, serde_derive, serde_json, sha1, smallvec, spm_precompiled, static_assertions, stb, strum, strum_macros, subtle, TCMalloc, TensorFlow, thiserror, thiserror-impl, tinyvec, tinyvec_macros, tokenizers, tokenizers_cpp, toktrie, typed-arena, typenum, tz database, unicode-normalization, unicode-segmentation, unicode_categories, UTF, utf8_range, uuid, vulkan_headers, XNNPACK, zerocopy, zerocopy-derive, zeroize, zeroize_derive, zlib, zmij, Zstandard.

### Components named in the LiteRT third-party notice

Abseil, AndroidX libraries, BoringSSL, Brotli, Checker Framework Annotations, Crunchy Crypt, Dagger, Darts-clone, DirectX_Headers, From PyTorch, Eigen 3, Envoy, Error Prone, FP16, FXdiv, FlatBuffers, Google Auto, Google Runtime Environment, Guava JDK5, Guava JDK7, HighwayHash, ICU4C, J2ObjC, JSR 250, JSR 305, JSR 330, JSpecify, Jakarta Inject, Khronos OpenGL headers, KleidiAI, Kotlin, Kotlin coroutines, LLVM, Mosys, Ooura FFT, OpenCensus, OpenCensus Proto, Protocol Buffers, Protocol Buffers for Go v2, Protocol Buffers for Java, RE2, Riegeli, Rust libbzip2 bindings, Rust libc, Rust libz bindings, Rust libz bindings (Google patch), SafeParcelable library, TCMalloc, TensorFlow, UDPA, UTF, X.Org, XCB library, XNNPACK, Zippy, Zstandard, address_sorting, angle, archive_patcher, bzip2, c-ares, cfg_if crate, cpuinfo, dawn, dxc, gRPC, gRPC Protos, gemmlowp, glslang, gsfclient, highway, hwloc, iif, java_annotations, json, kotlinx_atomicfu, liburing, ml_drift, ml_dtypes, neon2sse, opencl_headers, p2putils, program_image_remapper, pthreadpool, quipper, ruy, sha3, spirv_headers, splitfile, tz database, utf8_range, validate, vulkan_headers, vulkan_loader, vulkan_memory_allocator, vulkan_utility_libraries, vulkan_volk, xprof, xxhash, zlib.

### Components named in the Google Tensor NPU runtime third-party notice

Abseil, FlatBuffers, Google Runtime Environment, ICU4C, Protocol Buffers, RE2, TCMalloc, TensorFlow, Zstandard, opencl_headers, program_image_remapper, splitfile, tz database, utf8_range, zlib.

The notices of LiteRT and of the Tensor NPU runtime contain an entry called "Google Runtime Environment"
that reproduces GNU GPL version 2 and GNU LGPL texts without saying which files they apply to. Some
other entries in these notices also mention copyleft licences among the terms of their sources, for
example Eigen, which is mainly under the Mozilla Public License 2.0
(source: https://gitlab.com/libeigen/eigen).

## Other libraries under the Apache License 2.0

- androidx.activity 1.13.0: activity, activity-compose, activity-ktx
- androidx.annotation 1.10.0: annotation, annotation-jvm
- androidx.annotation 1.5.0: annotation-experimental
- androidx.appcompat 1.8.0: appcompat, appcompat-resources
- androidx.arch.core 2.2.0: core-common, core-runtime
- androidx.autofill 1.0.0: autofill
- androidx.collection 1.6.0: collection, collection-jvm, collection-ktx
- androidx.compose.animation 1.13.1: animation, animation-android, animation-core, animation-core-android
- androidx.compose.foundation 1.13.1: foundation, foundation-android, foundation-layout, foundation-layout-android
- androidx.compose.material 1.13.1: material-ripple, material-ripple-android
- androidx.compose.material 1.7.8: material-icons-core, material-icons-core-android
- androidx.compose.material3 1.5.0: material3-android, material3-ripple, material3-ripple-android
- androidx.compose.runtime 1.13.1: runtime, runtime-android, runtime-annotation, runtime-annotation-android, runtime-retain, runtime-retain-android, runtime-saveable, runtime-saveable-android
- androidx.compose.ui 1.13.1: ui, ui-android, ui-geometry, ui-geometry-android, ui-graphics, ui-graphics-android, ui-text, ui-text-android, ui-tooling-preview-android, ui-unit, ui-unit-android, ui-util, ui-util-android
- androidx.concurrent 1.1.0: concurrent-futures, concurrent-futures-ktx
- androidx.core 1.0.0: core-viewtree
- androidx.core 1.19.1: core, core-ktx
- androidx.cursoradapter 1.0.0: cursoradapter
- androidx.customview 1.0.0: customview, customview-poolingcontainer
- androidx.datastore 1.3.0: datastore, datastore-android, datastore-core, datastore-core-android, datastore-core-okio, datastore-core-okio-jvm, datastore-preferences, datastore-preferences-android, datastore-preferences-core, datastore-preferences-core-android, datastore-preferences-proto
- androidx.drawerlayout 1.0.0: drawerlayout
- androidx.emoji2 1.7.0: emoji2, emoji2-views-helper
- androidx.fragment 1.5.4: fragment
- androidx.graphics 1.0.1: graphics-shapes, graphics-shapes-android
- androidx.graphics 1.1.0: graphics-path
- androidx.interpolator 1.0.0: interpolator
- androidx.lifecycle 2.11.1: lifecycle-common, lifecycle-common-java8, lifecycle-common-jvm, lifecycle-livedata, lifecycle-livedata-core, lifecycle-livedata-core-ktx, lifecycle-process, lifecycle-runtime, lifecycle-runtime-android, lifecycle-runtime-compose, lifecycle-runtime-compose-android, lifecycle-runtime-ktx, lifecycle-runtime-ktx-android, lifecycle-service, lifecycle-viewmodel, lifecycle-viewmodel-android, lifecycle-viewmodel-compose, lifecycle-viewmodel-compose-android, lifecycle-viewmodel-ktx, lifecycle-viewmodel-navigation3, lifecycle-viewmodel-navigation3-android, lifecycle-viewmodel-savedstate, lifecycle-viewmodel-savedstate-android
- androidx.loader 1.0.0: loader
- androidx.navigation3 1.2.2: navigation3-runtime, navigation3-runtime-android, navigation3-ui, navigation3-ui-android
- androidx.navigationevent 1.1.1: navigationevent, navigationevent-android, navigationevent-compose, navigationevent-compose-android
- androidx.profileinstaller 1.4.0: profileinstaller
- androidx.resourceinspection 1.0.1: resourceinspection-annotation
- androidx.room 2.7.0: room-common, room-common-jvm, room-runtime, room-runtime-android
- androidx.room3 3.0.3: room3-common, room3-common-jvm, room3-runtime, room3-runtime-android
- androidx.savedstate 1.5.0: savedstate, savedstate-android, savedstate-compose, savedstate-compose-android, savedstate-ktx
- androidx.sqlite 2.7.1: sqlite, sqlite-android, sqlite-async, sqlite-async-android, sqlite-bundled, sqlite-bundled-android, sqlite-framework, sqlite-framework-android
- androidx.startup 1.2.0: startup-runtime
- androidx.tracing 2.0.1: tracing, tracing-android, tracing-ktx
- androidx.vectordrawable 1.1.0: vectordrawable, vectordrawable-animated
- androidx.versionedparcelable 1.1.1: versionedparcelable
- androidx.viewpager 1.0.0: viewpager
- androidx.window 1.5.0: window, window-core, window-core-android
- androidx.work 2.12.0: work-runtime, work-runtime-ktx
- com.google.code.gson 2.14.0: gson
- com.google.errorprone 2.48.0: error_prone_annotations
- com.google.guava 1.0.3: failureaccess
- com.google.guava 33.5.0-android: guava
- com.google.guava 9999.0-empty-to-avoid-conflict-with-guava: listenablefuture
- com.google.j2objc 3.1: j2objc-annotations
- com.squareup.okhttp3 5.5.1: okhttp, okhttp-android
- com.squareup.okio 3.18.1: okio, okio-jvm
- org.jetbrains 23.0.0: annotations
- org.jetbrains.kotlin 2.4.0: kotlin-reflect
- org.jetbrains.kotlin 2.5.0: kotlin-stdlib, kotlin-stdlib-common
- org.jetbrains.kotlinx 0.28.0: atomicfu, atomicfu-jvm
- org.jetbrains.kotlinx 1.11.0: kotlinx-coroutines-android, kotlinx-coroutines-core, kotlinx-coroutines-core-jvm, kotlinx-coroutines-guava
- org.jetbrains.kotlinx 1.13.0: kotlinx-serialization-core, kotlinx-serialization-core-jvm, kotlinx-serialization-json, kotlinx-serialization-json-jvm
- org.jspecify 1.0.0: jspecify

OkHttp includes a copy of the Public Suffix List (https://publicsuffix.org/list/), which is under the
Mozilla Public License 2.0 (https://www.mozilla.org/MPL/2.0/).

The AndroidX bundled SQLite driver contains SQLite, which is in the public domain
(https://sqlite.org/copyright.html).

## Libraries under the BSD 3-Clause licence

- androidx.datastore 1.3.0: datastore-preferences-external-protobuf

This is the Protocol Buffers runtime repackaged by AndroidX DataStore. Its licence:

```
Redistribution and use in source and binary forms, with or without
modification, are permitted provided that the following conditions are
met:

    * Redistributions of source code must retain the above copyright
notice, this list of conditions and the following disclaimer.
    * Redistributions in binary form must reproduce the above
copyright notice, this list of conditions and the following disclaimer
in the documentation and/or other materials provided with the
distribution.
    * Neither the name of the copyright holder nor the names of its
contributors may be used to endorse or promote products derived from
this software without specific prior written permission.

THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS
"AS IS" AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT
LIMITED TO, THE IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR
A PARTICULAR PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT
HOLDER OR CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL,
SPECIAL, EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT
LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE,
DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY
THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT
(INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
```

## Apache License 2.0

```
                              Apache License
                        Version 2.0, January 2004
                     http://www.apache.org/licenses/

TERMS AND CONDITIONS FOR USE, REPRODUCTION, AND DISTRIBUTION

1. Definitions.

   "License" shall mean the terms and conditions for use, reproduction,
   and distribution as defined by Sections 1 through 9 of this document.

   "Licensor" shall mean the copyright owner or entity authorized by
   the copyright owner that is granting the License.

   "Legal Entity" shall mean the union of the acting entity and all
   other entities that control, are controlled by, or are under common
   control with that entity. For the purposes of this definition,
   "control" means (i) the power, direct or indirect, to cause the
   direction or management of such entity, whether by contract or
   otherwise, or (ii) ownership of fifty percent (50%) or more of the
   outstanding shares, or (iii) beneficial ownership of such entity.

   "You" (or "Your") shall mean an individual or Legal Entity
   exercising permissions granted by this License.

   "Source" form shall mean the preferred form for making modifications,
   including but not limited to software source code, documentation
   source, and configuration files.

   "Object" form shall mean any form resulting from mechanical
   transformation or translation of a Source form, including but
   not limited to compiled object code, generated documentation,
   and conversions to other media types.

   "Work" shall mean the work of authorship, whether in Source or
   Object form, made available under the License, as indicated by a
   copyright notice that is included in or attached to the work
   (an example is provided in the Appendix below).

   "Derivative Works" shall mean any work, whether in Source or Object
   form, that is based on (or derived from) the Work and for which the
   editorial revisions, annotations, elaborations, or other modifications
   represent, as a whole, an original work of authorship. For the purposes
   of this License, Derivative Works shall not include works that remain
   separable from, or merely link (or bind by name) to the interfaces of,
   the Work and Derivative Works thereof.

   "Contribution" shall mean any work of authorship, including
   the original version of the Work and any modifications or additions
   to that Work or Derivative Works thereof, that is intentionally
   submitted to Licensor for inclusion in the Work by the copyright owner
   or by an individual or Legal Entity authorized to submit on behalf of
   the copyright owner. For the purposes of this definition, "submitted"
   means any form of electronic, verbal, or written communication sent
   to the Licensor or its representatives, including but not limited to
   communication on electronic mailing lists, source code control systems,
   and issue tracking systems that are managed by, or on behalf of, the
   Licensor for the purpose of discussing and improving the Work, but
   excluding communication that is conspicuously marked or otherwise
   designated in writing by the copyright owner as "Not a Contribution."

   "Contributor" shall mean Licensor and any individual or Legal Entity
   on behalf of whom a Contribution has been received by Licensor and
   subsequently incorporated within the Work.

2. Grant of Copyright License. Subject to the terms and conditions of
   this License, each Contributor hereby grants to You a perpetual,
   worldwide, non-exclusive, no-charge, royalty-free, irrevocable
   copyright license to reproduce, prepare Derivative Works of,
   publicly display, publicly perform, sublicense, and distribute the
   Work and such Derivative Works in Source or Object form.

3. Grant of Patent License. Subject to the terms and conditions of
   this License, each Contributor hereby grants to You a perpetual,
   worldwide, non-exclusive, no-charge, royalty-free, irrevocable
   (except as stated in this section) patent license to make, have made,
   use, offer to sell, sell, import, and otherwise transfer the Work,
   where such license applies only to those patent claims licensable
   by such Contributor that are necessarily infringed by their
   Contribution(s) alone or by combination of their Contribution(s)
   with the Work to which such Contribution(s) was submitted. If You
   institute patent litigation against any entity (including a
   cross-claim or counterclaim in a lawsuit) alleging that the Work
   or a Contribution incorporated within the Work constitutes direct
   or contributory patent infringement, then any patent licenses
   granted to You under this License for that Work shall terminate
   as of the date such litigation is filed.

4. Redistribution. You may reproduce and distribute copies of the
   Work or Derivative Works thereof in any medium, with or without
   modifications, and in Source or Object form, provided that You
   meet the following conditions:

   (a) You must give any other recipients of the Work or
       Derivative Works a copy of this License; and

   (b) You must cause any modified files to carry prominent notices
       stating that You changed the files; and

   (c) You must retain, in the Source form of any Derivative Works
       that You distribute, all copyright, patent, trademark, and
       attribution notices from the Source form of the Work,
       excluding those notices that do not pertain to any part of
       the Derivative Works; and

   (d) If the Work includes a "NOTICE" text file as part of its
       distribution, then any Derivative Works that You distribute must
       include a readable copy of the attribution notices contained
       within such NOTICE file, excluding those notices that do not
       pertain to any part of the Derivative Works, in at least one
       of the following places: within a NOTICE text file distributed
       as part of the Derivative Works; within the Source form or
       documentation, if provided along with the Derivative Works; or,
       within a display generated by the Derivative Works, if and
       wherever such third-party notices normally appear. The contents
       of the NOTICE file are for informational purposes only and
       do not modify the License. You may add Your own attribution
       notices within Derivative Works that You distribute, alongside
       or as an addendum to the NOTICE text from the Work, provided
       that such additional attribution notices cannot be construed
       as modifying the License.

   You may add Your own copyright statement to Your modifications and
   may provide additional or different license terms and conditions
   for use, reproduction, or distribution of Your modifications, or
   for any such Derivative Works as a whole, provided Your use,
   reproduction, and distribution of the Work otherwise complies with
   the conditions stated in this License.

5. Submission of Contributions. Unless You explicitly state otherwise,
   any Contribution intentionally submitted for inclusion in the Work
   by You to the Licensor shall be under the terms and conditions of
   this License, without any additional terms or conditions.
   Notwithstanding the above, nothing herein shall supersede or modify
   the terms of any separate license agreement you may have executed
   with Licensor regarding such Contributions.

6. Trademarks. This License does not grant permission to use the trade
   names, trademarks, service marks, or product names of the Licensor,
   except as required for reasonable and customary use in describing the
   origin of the Work and reproducing the content of the NOTICE file.

7. Disclaimer of Warranty. Unless required by applicable law or
   agreed to in writing, Licensor provides the Work (and each
   Contributor provides its Contributions) on an "AS IS" BASIS,
   WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or
   implied, including, without limitation, any warranties or conditions
   of TITLE, NON-INFRINGEMENT, MERCHANTABILITY, or FITNESS FOR A
   PARTICULAR PURPOSE. You are solely responsible for determining the
   appropriateness of using or redistributing the Work and assume any
   risks associated with Your exercise of permissions under this License.

8. Limitation of Liability. In no event and under no legal theory,
   whether in tort (including negligence), contract, or otherwise,
   unless required by applicable law (such as deliberate and grossly
   negligent acts) or agreed to in writing, shall any Contributor be
   liable to You for damages, including any direct, indirect, special,
   incidental, or consequential damages of any character arising as a
   result of this License or out of the use or inability to use the
   Work (including but not limited to damages for loss of goodwill,
   work stoppage, computer failure or malfunction, or any and all
   other commercial damages or losses), even if such Contributor
   has been advised of the possibility of such damages.

9. Accepting Warranty or Additional Liability. While redistributing
   the Work or Derivative Works thereof, You may choose to offer,
   and charge a fee for, acceptance of support, warranty, indemnity,
   or other liability obligations and/or rights consistent with this
   License. However, in accepting such obligations, You may act only
   on Your own behalf and on Your sole responsibility, not on behalf
   of any other Contributor, and only if You agree to indemnify,
   defend, and hold each Contributor harmless for any liability
   incurred by, or claims asserted against, such Contributor by reason
   of your accepting any such warranty or additional liability.

END OF TERMS AND CONDITIONS

APPENDIX: How to apply the Apache License to your work.

   To apply the Apache License to your work, attach the following
   boilerplate notice, with the fields enclosed by brackets "[]"
   replaced with your own identifying information. (Don't include
   the brackets!)  The text should be enclosed in the appropriate
   comment syntax for the file format. We also recommend that a
   file or class name and description of purpose be included on the
   same "printed page" as the copyright notice for easier
   identification within third-party archives.

Copyright [yyyy] [name of copyright owner]

Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at

    http://www.apache.org/licenses/LICENSE-2.0

Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
```
