# Slice 5.2: Diagnostics patch (per-stage timing and pause logging)

**Prerequisites:** slice 5 and patch 5.1 (device checks D-6, D-7, D-7b, D-8 passed). **Next:** slice 6 (can start in parallel; nothing in slice 6 depends on this patch).

## Read first
- `spec.md` §6.5, §7, §11 items 6–8, Appendix A.5 and A.6
- `runtime-behaviour.md` §2 (INDEXING), §3
- `test-plan.md` U-DIAG, D-6b, D-6c

## Goal
Find out where the time goes. E-1 embeds at 404 ms/photo median, but the first index in the app started at about 650 ms/photo with thermal status 0, and the log shows no pauses. This patch adds the missing measurements. **It changes no behaviour of indexing, search or the index contents.**

## Build

**Diagnostics line (`IndexDiagnostics`, `:data`)**
Keep the existing per-minute line (phase, backend, done/total, skipped, msPerPhoto, thermal, headroom) and append, for the same minute:
- `readMs`: median ms per photo for read + preprocess (`PhotoCatalog.readImage`, which includes the `ImageDecoder` decode, resize and JPEG encode).
- `embedMs`: median ms per photo for `Embedder.embedImage`.
- `upsertMs`: batch `upsert` time divided by the photos in the batch, median over the minute.
- `n`: photos measured in the minute.

Example: `… msPerPhoto=651.0 readMs=240.0 embedMs=402.0 upsertMs=4.0 n=103 thermal=0 headroom=0.83`.
With no samples in a minute every stage shows `-`.

**Stage timing**
- `RunIndexing` (or the `IndexingRunner` port it uses) records the three durations per photo with the injected clock; nothing is measured inside the embedder. Timing must not change the order or concurrency of the calls.
- The accumulator is a small pure class in `:domain` or `:data` (agent's choice, but pure and unit-tested), reset each minute.

**Pause and resume lines**
- When the active `PauseReason` set changes, write one line: `t=… phase=PAUSED|INDEXING reasons=<comma list> done=<n>/<total>`. No line when the set did not change. The `PauseReason` names are enums, so they are safe to log.
- The first line after process restart includes `restart=true` so a restart is visible without comparing counts.

**Privacy**
- Same rules as before: counts, stage times, thermal values and reasons only. No media IDs, names or paths.

## Not in this slice
- Any change to preprocessing size, batch size, backends, thresholds or UI.
- Fixing any slowdown the measurements reveal: report the numbers and stop.

## Tests
U-DIAG 1–4 (pure parts). `./gradlew check` and the existing U-RUN, U-COORD, U-PAUSE must still pass.

## Done when
- [ ] `./gradlew check` passes.
- [ ] **D-6b (human):** 10-minute GPU first-index run, screen off, log exported. The three stage medians are present each minute.
- [ ] **D-6c (human):** 10-minute CPU run (backend CPU via the dev-tools selector added in patch 6.1; Advanced comes in slice 9), numbers recorded.
- [ ] The report lists, for D-6b, the median of each stage at thermal 0 and thermal 1, and says which stage the ~250 ms/photo difference to E-1 comes from (or that it is the embed call itself).

## Decision rules after D-6b (for the human, not the agent)
- `readMs` ≳ 150 ms: decoding real photos dominates. Try a 768 px or 512 px long side (change the pure sizing helper only), re-run E-1 and compare against `spec.md` A.5. Adopt the smaller size only if recall@10 and MRR stay within ~1 point.
- `embedMs` ≈ 650 ms at thermal 0 while E-1 shows 404 ms: the difference is in the service context (wake lock, process priority, concurrent cache rebuilds) or in 0.19.1 under sustained load. Check cache rebuilds first (rebuild interval is ~20 s in bulk mode), then the foreground-service run state.
- `upsertMs` more than ~10 ms: look at the batch transaction and the cache rebuild trigger.
- Record the outcome in `spec.md` §11.6 and the decision log.
