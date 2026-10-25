# Patch 5.4: Index key follows the model file

**Prerequisites:** slices 0–5, patches 5.1–5.2. **Next:** slice 6.

## Read first
- `AGENTS.md` (hard rules)
- `code-contracts.md` §1.3 (`EmbedderDescriptor`, `indexKey`), §2.1 (`ModelArtifact`)
- `spec.md` §5.3 (index metadata), §10 rules 3 and 4
- `runtime-behaviour.md` §2 (DIFFING: metadata initialisation, INDEX_MISMATCH)
- `test-plan.md` U-DESC, U-GUARD 8–9

## Goal
Make the index key change whenever the model file changes, so vectors from two different files can never mix in one index. Today the descriptor's `quantization` is the constant `"bundle"`, so a new file under the same model ID keeps the same `indexKey`, and neither the indexing run nor search notices.

Also remove repeated literals: the model ID and file name are defined once, in `ModelArtifact`.

This patch changes **values only**. No signature, Room schema or DataStore key changes, and no migration.

## Build

**`:embedding-litert`**
- `ModelArtifact`: add `const val MODEL_ID = "embeddinggemma-2-text-vision-440m"`. All other constants stay as they are.
- Add an internal pure helper (name is up to you, e.g. `artifactTag(sha256: String): String`) that:
  - requires exactly 64 lowercase hex characters and throws `IllegalArgumentException` otherwise;
  - returns `"bundle-" + sha256.take(12)`.
- `LiteRtEmbedderFactory` / `descriptorFor`:
  - `modelId = ModelArtifact.MODEL_ID`;
  - `quantization = artifactTag(ModelArtifact.SHA256)`, giving `"bundle-92dcbea10889"` for the current file.
  - Everything else is unchanged. `indexKey` keeps its formula.

**Whole repository**
- Replace every other literal copy of the model ID, the file name, the SHA-256 or the old `"bundle"` quantization string with a reference to `ModelArtifact`. Check at least the dev tools (model panel, eval results JSON), `ModelFiles` and any test fixtures.
- Allowed places for the literals: `ModelArtifact` itself, and test assertions that pin the exact expected tag.

**Docs (`docs/`)**
- `code-contracts.md`:
  - §1.3: change the `quantization` comment to `// "bundle-" + first 12 hex chars of ModelArtifact.SHA256; changes whenever the model file changes`.
  - §2.1: add `MODEL_ID`.
  - Add a rev note at the top: "Rev. 2.2 (patch 5.4): quantization is derived from the model file's SHA-256, so a new file gives a new index key."
- `slices/02-embedder.md`: in the descriptor values, replace quantization `"bundle"` with the derived tag, and model ID with `ModelArtifact.MODEL_ID`.
- `test-plan.md`: add U-DESC 2–4 (below) and a rev note.
- `spec.md`:
  - §5.3: after "Its key must match…", add "The key includes a tag from the model file's SHA-256, so replacing the file invalidates the index."
  - Appendix B: add a row: Index key | Constant quantization string | Tag from the model file's SHA-256 | A new file under the same model ID must not mix vectors with the old one (patch 5.4).

## Not in this patch
- Turning `ModelArtifact` into an injected data class, a properties file or BuildConfig generation (considered and rejected: the values change rarely and every change needs E-1 anyway).
- Any "Rebuild index" UI (slices 6 and 9).
- Any automatic handling of the old `"bundle"` key. An existing index with that key is a mismatch, by design.

## Tests
- U-DESC 1 and all U-GUARD and U-RUN cases still pass.
- **U-DESC 2:** `descriptorFor(70).quantization == "bundle-" + ModelArtifact.SHA256.take(12)` and `descriptorFor(70).modelId == ModelArtifact.MODEL_ID`. Also assert the literal `"bundle-92dcbea10889"` once, so an accidental SHA edit is visible in review.
- **U-DESC 3:** two SHA-256 values that differ only after the first 12 characters give the same tag. Two that differ within the first 12 give different tags, and descriptors built from them have different `indexKey`s.
- **U-DESC 4:** `artifactTag` rejects a short string, uppercase hex and non-hex characters.

## Expected effect on the dev phone
The S22's existing index has metadata key `…|bundle|…`. After installing this build:
- the next indexing run ends `ABORTED(INDEX_MISMATCH)` with no writes (U-GUARD 9 behaviour);
- recovery: dev tools "clear" (`PhotoIndexMaintenance`), then start a first index. Clear must remove the metadata row as well as the vectors, so the next run initialises it from the new descriptor. **If clear leaves the metadata row in place, report it as a blocking deviation; do not work around it.**

## Done when
- [ ] `./gradlew check` passes (run on its own; the `assemble*` tasks in a separate invocation).
- [ ] `./gradlew :app:assembleBenchmark` succeeds.
- [ ] The report includes a grep showing that the model ID, file name, SHA-256 and `"bundle"` appear only in `ModelArtifact`, the docs and the U-DESC assertions.
- [ ] The doc edits above are made, and any other doc that mentions the `"bundle"` quantization is listed in the report.
- [ ] Device check (human, S22, benchmark build): the next run aborts with `INDEX_MISMATCH`; after dev-tools clear, a first index starts and the dev tools show metadata quantization `bundle-92dcbea10889`.
