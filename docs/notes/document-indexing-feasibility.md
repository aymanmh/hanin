# Document indexing feasibility (PDF first)

**Slice 14.3 — check only. No code was written for this note.**

Question: could documents (PDF first) use the current index model — one item with N pages, the way a
video is one item with N frames — and what would have to change? The short answer is that the
page-as-frame idea fits the *shape* of the model, but documents are not a drop-in: access, the
catalog contract, the vector tables and the Viewer all change, and the image-embedding model alone
is not good enough for text-heavy pages. The verdict is at the end.

## 1. Model fit: pages as frames

A video is one `MediaItem`/`IndexedVideo` with N `IndexedFrame(timeMs, …)` rows. A PDF can be one
`MediaItem`/`IndexedDocument` with N `IndexedPage(pageIndex, …)` rows. The diff, the one-run plan,
the work-unit ETA, the best-frame collapse and the "open at the best moment" rule all have a direct
page analogue: best page, open at that page, find similar from that page's vector.

What would change:

| Area | Current | Needed for documents |
|---|---|---|
| `MediaKind` | `PHOTO, VIDEO` | Add `DOCUMENT`. Every exhaustive `when` over the kind must handle it: catalog filters, type chips, result tiles, skipped rows, placeholders, Viewer, find similar. The compiler finds them; this is mechanical but touches most UI surfaces |
| `MediaItem` | `durationMs` is 0 for photos and the video length for videos; no page count | A document needs a page count before the plan and the ETA (or the frame source must open every document during diffing). Adding a field is a **contract change**; reusing `durationMs` as a page count would be wrong |
| `MediaCatalog` | One Files query over images and videos; `allMedia(includeVideos)` | PDFs are not in the image/video MediaStore collections. Either a second catalog (SAF tree) or a new `includeDocuments`/`documents()` API. `Folder.photoCount`/`videoCount`, `EligibleCounts` (`photos`, `videos`) and the DataStore keys gain a documents count |
| `IndexDiff` | Kind-agnostic over `MediaItem`; ordering is photos first, then videos | It can accept documents once the catalog supplies them, but the ordering and the work-unit count need a document/page rule. One document is N work units, like a video's N frames |
| Room / `VectorIndex` | `photo_vector`, `video_item`, `video_frame`, `index_failure` | New `document_item` + `document_page` tables (or a generalized media/page schema) and `upsertDocument`, `getDocument`, `page`, `deleteAllDocuments`. Either way this is a schema migration and new `VectorIndex` methods — a **contract change** |
| Failure rows | `index_failure` is per item, with `kind`; a video failure is per video, not per frame | A rule is needed for a bad page: fail the whole document, or keep the readable pages and record the bad page? The video precedent is whole-item failure, which is simplest |
| Search | `ScoredItem.frameMs` is the best frame; `topK` collapses frames to the best one; `SearchInput.Similar(source, frameMs)` | `pageIndex` replaces `frameMs`, `topK` collapses pages per document, `Similar` carries a page. `SearchResult`/`ScoredItem` are domain contracts; the app's `ResultItem`/`ViewerItem` follow |
| Viewer | Photo image or Media3 video; `ViewerItem.frameMs`; "Opened at" + backend rows | A PDF page renderer (`PdfRenderer`) and page navigation. `ViewerItem` needs `pageIndex`; Info needs page count/current page. Share/Open with of the PDF itself stays |
| Find similar | Disabled without a frame; a name-match video uses its earliest frame | The same rule with pages: disabled without indexed pages; a name-match document uses its earliest page. The enablement helper is kind-aware and changes |
| Name search / "X% indexed" / pending | Counts are items (photos + videos) and work units | Pending and the fraction must count documents/pages consistently. `EligibleCounts.pending` and `SearchableCount` are affected |

**Public contracts:** yes. `MediaKind`, `MediaItem` (page count), `MediaCatalog`, `VectorIndex`,
`SearchInput.Similar`, `ScoredItem`, `EligibleCounts` and the Room schema all change. So do
`code-contracts.md` and the DataStore keys. The app-internal `ViewerItem` and result rows change
with them. This is not a new trigger or a separate run; documents would join the one plan, after
photos and videos.

## 2. Access

`READ_MEDIA_IMAGES` and `READ_MEDIA_VIDEO` do **not** cover PDFs. They grant access to MediaStore's
image and video collections only; a PDF in `Download/`, `Documents/` or a cloud provider is not
visible to them. There is no `READ_MEDIA_DOCUMENTS` permission on Android 13–16.

The realistic choices are:

- **Storage Access Framework (recommended).** `ACTION_OPEN_DOCUMENT_TREE` (one folder pick) or
  `ACTION_OPEN_DOCUMENT` (one or more files) with
  `takePersistableUriPermission`. The user picks which folders Hanin may read. This works on a
  sideloaded build, needs no broad permission, and fits the app's "only what it can see" rule.
  Limits: the user must pick at least one folder, nested/cloud providers behave differently, there
  is no "all documents on the device" promise, and a revoked grant looks like a missing item.
- **`MANAGE_EXTERNAL_STORAGE` (all files access).** Technically available on a sideloaded APK via
  the system Settings screen (it is not granted by a runtime dialog), but it is a broad,
  policy-sensitive permission, it is not appropriate for a normal user flow, and Play would reject
  it. For Obtainium-only distribution it is possible, not recommended.
- **MediaStore Downloads/Documents.** A scoped MediaStore query can see some files in `Downloads`
  on Android 10+, but not arbitrary documents, not every provider, and not a user-chosen folder.
  It is not a substitute for SAF.

Sideloading does not remove the Play policy, it just avoids Play review. SAF is the only option that
does not ask the user to hand over the whole storage. It also means "documents" cannot be an
automatic, invisible extension of the existing gallery scan: the app needs an explicit folder/file
picker and a persisted-grant state. That is new UI and new state, not only indexing code.

## 3. Rendering with PdfRenderer

`android.graphics.pdf.PdfRenderer` is platform API, available since API 21, and works with a
seekable `ParcelFileDescriptor` from a SAF URI. For each page it renders a `Bitmap`; the page can
then go through the existing `ImagePreprocessor` (1024 px long side, JPEG q90) and the image
embedder. No new library is needed for rendering.

Cost: a PDF page render is roughly the same order as a photo decode, not a video frame decode. The
current measured path is read + preprocess ≈ 60–190 ms and embed ≈ 285–845 ms per image on the S22
(Appendix A.7 of `spec.md`). A page render adds bitmap allocation and PDF rasterisation; a realistic
planning number is **≈ 0.15–0.4 s per page on top of the embedding cost**, i.e. roughly a photo per
page, with a few seconds for a 10-page contract on the GPU. This is an estimate, not a measurement;
it should be measured before promising an ETA.

The ETA extends naturally if a document's page count is known during the diff: work units are pages,
like video frames, and the existing 0.9 s/unit estimate with its 2× range covers the embed; the page
render is the document analogue of frame extraction, so the estimate needs a per-page extraction
term or a measured range. If the page count is not known until the document is opened, the plan
cannot size the document up front and the ETA becomes less accurate.

`PdfRenderer` only renders; it does not extract text. It also fails on encrypted or corrupt PDFs,
which becomes a normal failure row (the video precedent).

## 4. Quality: image embeddings versus text-heavy pages

The current model is an image/text *vision* embedding model. A page render of a contract is a
picture of text: the vector is dominated by layout, margins and large blocks, not by the words. It
can answer "a scanned page with a table", but typing a clause or a party name is unlikely to rank
the right page. For a useful text search, a text path is needed:

- **Text extraction + text embeddings.** Extract the PDF's text layer (a PDF library), or OCR the
  rendered page (e.g. ML Kit text recognition) when there is no text layer, then embed the text.
  The existing `Embedder.embedText` can embed text, but its query prefix and the scoring calibration
  are designed for queries against image vectors. Mixing document-text vectors into the same
  `photo_vector` table with the same index key is technically possible (same dims/model), but it
  changes the meaning of that table and its thresholds; a separate document-text index/key is
  cleaner. Text extraction also needs a new dependency (PDF text library or OCR) — neither is in
  `libs.versions.toml` today — and the model must not become a network dependency.
- **Hybrid.** Image embed every page (layout, scans, photos in the PDF) and text-embed extracted
  text; merge the two scores. That is the most useful result, but it is two pipelines, two failure
  modes and a second index.
- **File name only.** The existing `FileNameMatcher` already works on a PDF name, but that is not
  "search the document".

The current vector index could hold text vectors (same dimensions), but only if the text path is
deliberately calibrated and kept separable from image vectors (a kind/index-key split). Without
text extraction, document support would be "find a page that looks like this", not "find the
clause".

## 5. Verdict

**Needs a separate design.** The page-as-frame shape fits, and `PdfRenderer` is enough to render
pages, so an image-only document index is *feasible with the changes above*: `MediaKind`,
`MediaItem` page count, a SAF document catalog, new Room/`VectorIndex` tables, page-aware search,
Viewer and find similar, and a migration. That is already a multi-slice change touching public
contracts.

It is not a good v1 feature on its own: without text extraction, text-heavy pages search poorly,
and text extraction brings a new dependency, a second embedding path and a second index or a
carefully separated one. The honest product decision is a separate design that chooses SAF access,
page rendering for scans and a text layer/OCR path, rather than extending the photo/video plan
as-is. If the requirement is only "find a PDF by its appearance", the image-only version fits with
the listed changes; if the requirement is "find words in a contract", it needs the text path and a
separate design.
