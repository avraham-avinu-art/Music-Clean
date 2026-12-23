# Music Clean — corrected implementation plan (2026-12-23)

## Purpose and non-negotiable source parity
Music Clean is a diagnostic harness for the duplicate engines shipped with Music-Updater, **not** an independent duplicate detector. Source results must be generated with the upstream predicates, candidate selection and decision rules. Content hashing and acoustic matching performed solely for diagnostics must never be silently merged into device or catalog groups.

## Engine contract
- **Device** (mode 0): run the upstream DuplicateDetector. Its metadata, existing file signatures and conditional acoustic candidates are retained. The optional audio-content audit switch must not disable upstream acoustic matching.
- **Catalog** (mode 1): run upstream CatalogDuplicateMatch/RecordingGroups through Partitions; no extra content or acoustic group.
- **Combined** (mode 2): show device and catalog results as independently labeled groups. Do not add unrelated content-group evidence.
- **Comparison** (mode 3): same two source engines, independently inspectable; comparisons must not mutate either source.
- **Content audit** (mode 4): independent exact-byte/full-hash and optional MP3 payload-hash groups; never presented as upstream decisions.
- **Library refresh** (mode 5): only refresh collection.

## Experimental workbench
Keep Trials separate from source groups. Support saved named experiments and changes to name normalization, word order, artist alias dictionary, recording version, duration tolerance, size tolerance and evidence thresholds, but only enable controls backed by a verified implementation. Compare against a frozen baseline on the same file set; report added/lost pair memberships and reviewed false positives/negatives. Do not imply a custom rule was used by upstream.

## Performance without changed answers
Retain safe reuse of verified unchanged file revisions, per-provider read scheduling, bounded metadata/acoustic caches and SQLite batching. For a full-file-only audit with optional payload matching off, known-size isolated files may be excluded only if no unknown-size peer exists in the same scope. Never apply that filter to source engine modes. Measure bytes read, cache hits, per-stage elapsed time and memory; distinguish first scan and repeated scan.

## Required verification
1. Host compilation and upstream matching unit tests.
2. Device Android API 30 and 35, with audio-content audit on and off.
3. Exact source parity (group membership, not just counts) against baseline upstream implementations for device and catalog.
4. Diagnostic isolation: source modes contain no 'קובץ'/'שמע' groups and no independent descriptor evidence.
5. Existing history, decisions, selection scopes, pause/resume and export remain intact.
6. A complete installable APK from successful CI, with artifact hash and test run links.

## Delivery
Keep work on feature/staged-scan-prefilter and PR #2 until all checks pass. Do not merge or publish without separate approval. Report any missing acceptance test as unfinished rather than claiming full parity.

## Weighted laboratory implementation status
The experiment editor now stores independent 0–100 weights for artist/credits, title, filename, album, duration, file modification date and file size, plus a 0–100 decision threshold. Score = 100 * matched known-evidence weight / total known-evidence weight. A missing field is neutral. Duration and size tolerances are separately configurable. This is an **experimental scoring model**, not a modification of the Music-Updater source detector.

**Known limits requiring follow-up before full sign-off:**
- The current candidate retrieval blocks on matching title, artist or filename within the same scope; pairs without any of these matching keys are not evaluated, even if their other evidence would score highly.
- The date field currently uses file modification time, not verified publication time.
- Filename/artist/album comparisons currently use normalized equality and optional upstream artist alias handling; independent fuzzy-similarity curves are not yet implemented.
- Full source parity on large real-world libraries and comparative speed measurements remain outstanding.
- Never claim all evidence dimensions or all pair combinations have been exhaustively evaluated until those limits are resolved.

## Pair diagnostics and source-versus-experiment UI
The trial editor exposes an independent 0–100 textual similarity threshold (bounded Levenshtein edit-distance) and separate weights for artist, title, filename, album, duration, modification date and file size. Each changed pair has a detailed breakdown of available/missing evidence, field weights, similarity percentages and weighted score. The source-versus-experiment screen explicitly states that the upstream device/catalog detectors have no equivalent configurable global 0–100 scoring threshold.

Candidate retrieval now additionally considers corroborating duration and equal file size. This still does not enumerate all possible pairs and must not be described as exhaustive. Exact upstream parameter values remain implemented in the upstream source; the explanatory screen is a qualitative map, not a machine-generated dump of every threshold. A complete field-by-field source rule inspector and robust candidate recall benchmark remain acceptance gaps.
