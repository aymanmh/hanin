# Slice 2: Embedder, model engine and quality gate

**Prerequisites:** slices 0–1 and 1a. **Next:** slice 3.

## Read first
- `code-contracts.md` §0 (all), §1.3, §1.4, §1.5a (`ModelFiles`), §2
- `spec.md` §3, §5.2
- `runtime-behaviour.md` §5.1, §6.2 (`uses-native-library`), §6.4 (keep rule)
- `test-plan.md` U-ENG, U-DESC, U-PRE, E-1
- The benchmark app's `LiteRtRuntime.kt` (the human provides it): **port this; do not re-derive the LiteRT-LM API**

## Goal
The app can load EmbeddingGemma 2 on GPU and CPU, embed text and images through the real preprocessor, and prove on the phone that quality and speed match the spike. This is the go/no-go for LiteRT-LM 0.19.1 and 1024 px JPEG input.

## Build

**`:embedding-litert`**
- `ModelArtifact` (contracts §2.1, all values filled in).
- `LiteRtEmbedder` (contracts §2.2):
  - `EmbeddingEngineConfig` and `EmbeddingOptions` exactly as the spike;
  - `cacheDir` per backend;
  - blocking calls on `Dispatchers.IO`; `initialize()` never on main;
  - `embedText` adds the query prefix;
  - one `l2Normalize` guard via `Embedding.of`.
- `LiteRtEmbedderFactory : EmbedderFactory`, including `descriptorFor(visionTokens)`, which returns exactly the descriptor `create(_, visionTokens)` puts on the embedder (U-DESC). Descriptor values:
  - model id `ModelArtifact.MODEL_ID`;
  - runtime `litert-lm`;
  - runtime version from a `BuildConfig` field set from the catalog version;
  - quantization `artifactTag(ModelArtifact.SHA256)` (`"bundle-"` + the first 12 hex chars of the SHA-256; changes whenever the model file changes);
  - dims 768;
  - prefix `task: search result | query: `.

**`:data`**
- `ModelFilesImpl : ModelFiles` (domain interface, contracts §1.5a): location of the installed model (`filesDir/models/<FILE>`), `status()` returning `READY`/`MISSING` by size, and `verify()` (full SHA-256; stores `model_file_sha256` on success).
- `ImagePreprocessor`: `ImageDecoder` from a `Uri` or a `File`, target size by the pure helper (long side 1024, never upscale), `setTargetSize` at decode, EXIF applied by the decoder, compress JPEG q90 → `EncodedImage`. Software allocator (`ALLOCATOR_SOFTWARE`) so the bitmap can be compressed. Decoder and compress failures are wrapped in `ImageDecodeException` by a small pure error-mapping helper (U-PRE 2); open/read failures stay `IOException`.
- `ModelEngineImpl : ModelEngine` (contracts §1.4):
  - shared lease for `use`, exclusive for `switchTo`, `unload` and unloading on release (e.g. a read-write lock built from coroutine primitives);
  - user tracking;
  - `StateFlow<EngineState>`;
  - every load reads `visionTokens` from `SettingsRepository` at load time and calls `factory.create(backend, visionTokens)`.

  `SettingsRepository` gets its real implementation in slice 3. Until then, bind a minimal in-memory implementation in `:data` that returns `AppSettings()`, and mark it `// replaced in slice 3`.
- Hilt module binding `EmbedderFactory`, `ModelEngine`, `ModelFiles`.

**`:app`**
- Manifest: the two `<uses-native-library>` entries.
- `proguard-rules.pro`: the LiteRT-LM keep rule.

**Dev tools (`app/src/devtools/`)**
- **Model panel:** shows `ModelFiles.status()`. "Install from external files":
  - copies `Android/data/io.github.aymanmh.semanticphotosearch/files/models/<FILE>` into `filesDir/models/` via a `.part` file. The human pushes it there with `adb push`. For the benchmark build the folder is `io.github.aymanmh.semanticphotosearch.benchmark`, so always use `context.getExternalFilesDir`, never a hard-coded path;
  - verifies size and SHA-256, then renames;
  - shows the result.
- **Engine panel:**
  - load GPU / load CPU / unload, with load time;
  - a text field that embeds and shows the first 5 values, the norm and ms;
  - "embed sample image" from the eval folder, with ms.
- **Eval panel (E-1):** reads `Android/data/io.github.aymanmh.semanticphotosearch/files/eval/` (`images/` + `queries.json`, format in `test-plan.md`). For a chosen backend:
  - preprocess and embed every image (progress shown), and embed every query;
  - rank by cosine; compute recall@10 and MRR, median and p95 ms/photo;
  - show the results on screen and write `files/eval/results-<backend>-<timestamp>.json` (with the descriptor and device model).

  No file names in Timber logs.

## Not in this slice
- Room, MediaStore, indexing, search UI, the real model download.

## Tests
U-ENG (1–8), U-DESC, U-PRE.

## Done when
- [ ] `./gradlew check` passes; benchmark variant builds.
- [ ] D-1 (human): model installed through the dev tools, hash OK.
- [ ] D-2 / E-1 (human, benchmark build): GPU and CPU eval results recorded and within the gate. If the gate fails, stop: the human decides on the preprocessing size/format before slice 3.
- [ ] Report lists the exact LiteRT-LM API calls used and any difference from the spike port.
