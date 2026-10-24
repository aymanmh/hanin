# Slice 7: Viewer

**Prerequisites:** slices 0–6. **Next:** slice 8.

## Read first
- `spec.md` §4.5
- `code-contracts.md` §1.5 (`VectorIndex.get`, `IndexMetadata`)
- `test-plan.md` D-10

## Goal
Open a result full-screen, swipe through the result list, zoom, share, open with, and find similar, with missing files handled gracefully.

## Build (`:app`)
- Viewer route keyed by the result list (passed as ids held by a shared `ResultsHolder` scoped to the search, not serialized into the nav key) and a start index.
- `HorizontalPager` over the result ids; Telephoto `ZoomableAsyncImage` (Coil 3) with subsampling for large photos.
- Top bar:
  - Share (`ACTION_SEND`);
  - Open with (`ACTION_VIEW`, chooser);
  - Find similar (back to the search screen, which then shows results, with the photo as the query chip; Home and Results are one destination since slice 6), disabled when `VectorIndex.get(id) == null`;
  - Info.
- Info bottom sheet:
  - date taken, size, dimensions;
  - path, from MediaStore `RELATIVE_PATH` + name. It is shown to the user and **never logged**;
  - index details: the backend of this vector from `VectorIndex.get(id)`, and model, token budget and runtime version from the index metadata row and the loaded descriptor. "Not indexed yet" when `get` returns null.
- Missing files:
  - a placeholder page with "This photo is no longer available";
  - swiping skips it automatically if it is detected before display;
  - the grid shows the same placeholder.

## Not in this slice
- Editing, deleting, favourites, slideshow, video.

## Tests
- Unit-test the "next valid index" helper that skips missing ids.

## Done when
- [ ] `./gradlew check` passes.
- [ ] D-10 (human): 50+ results swipe and zoom smoothly; deleting a photo in the gallery app while viewing results shows the placeholder and swipe skips it.
