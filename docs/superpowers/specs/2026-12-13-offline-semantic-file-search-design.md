# Offline Semantic File Search Design

## Intent and Why

Users store receipts, PDF manuals, screenshots, and notes across phone folders with generic names such as `IMG_20261201.png` or `document(3).pdf`. Standard file managers search only file names. Offline semantic file search lets users find local files by meaning (for example, `"airport parking receipt"` or `"laptop warranty"`) with zero cloud upload and zero API fees.

This feature adds a sixth tool (`Tool.SEARCH`) to the app. It fills the empty slot in the two-column grid on `HomeScreen` and matches the offline privacy promise of the app.

## Goals, Non-Goals, and Anti-Goals

### Goals
- Index user-selected folders (via SAF `OpenDocumentTree`) and manually picked files (via SAF `OpenDocument` / `OpenMultipleDocuments`).
- Extract searchable text from PDFs (`pdfbox-android`), images and screenshots (`mlkit-text-recognition`), and plain text or Markdown (`text/*`), plus file names for all indexed files.
- Generate on-device vector embeddings with `com.google.mlkit:genai-embedding:1.0.0-alpha2` (`EmbeddingGemma` on Google AICore) when available.
- Store document chunks and `EmbeddingVector` entries locally in `androidx.appsearch:appsearch-local-storage:1.2.0-alpha02`.
- Rank search results by semantic vector similarity when embeddings are available, and fall back to local `AppSearch` full-text keyword search when AICore is unavailable.
- Support both immediate user-triggered sync (`Index now`) and background sync via `WorkManager` with charging and device-idle constraints.
- Open matched files via Android `ACTION_VIEW` and offer a quick `Share` action on each result card.

### Non-Goals
- Cloud sync, remote vector databases, or cloud LLM calls.
- Indexing audio or video transcript content in this phase.
- Global storage permissions such as `MANAGE_EXTERNAL_STORAGE`.
- Full in-app PDF or image viewer replacement (system `ACTION_VIEW` opens results).

### Anti-Goals
- Do not break search on devices without Google AICore. Keyword fallback must work cleanly on every `minSdk = 26+` phone.
- Do not leak `EmbeddingModel` bindings or spin-retry AICore battery quota errors.
- Do not mix vectors from different `modelSignature` or `outputDimension` values in the same search index.
- Do not add feature-to-feature Gradle dependencies between `:feature:search`, `:feature:pdf`, and `:feature:ocr`.

## Constraints

- **Platform and toolchain**: `minSdk = 26`, `targetSdk = 36`, `compileSdk = 37`, `Kotlin 2.4.21`, Hilt (`ksp`), Jetpack Compose Material 3, `ktlint`, and `detekt`.
- **No `kapt`**: Use `AppSearch` `GenericDocument` and `AppSearchSchema` APIs directly so `appsearch-compiler` (`kapt`) is not required.
- **Dependencies**:
  - `com.google.mlkit:genai-embedding:1.0.0-alpha2`
  - `androidx.appsearch:appsearch:1.2.0-alpha02`
  - `androidx.appsearch:appsearch-local-storage:1.2.0-alpha02`
  - `androidx.concurrent:concurrent-futures-ktx:1.3.0`
  - Reuse `libs.pdfbox.android`, `libs.mlkit.text.recognition`, `libs.androidx.work.runtime.ktx`, `libs.androidx.hilt.work`, `libs.androidx.datastore.preferences`, and `libs.kotlinx.serialization.json`.
- **ML Kit GenAI Embeddings rules**:
  - Call `close()` immediately on every unselected `EmbeddingModel` from `EmbeddingGeneration.getEmbeddingModels()`, and call `close()` on the active handle when done or in `ViewModel.onCleared()`.
  - Check `FeatureStatus` (`AVAILABLE`, `DOWNLOADABLE`, `DOWNLOADING`, `UNAVAILABLE`) and call `warmup()` on the active handle.
  - Use `TaskConfig.RetrievalDocument(title = fileName)` for file chunks and `TaskConfig.RetrievalQuery()` for queries. Never prepend manual prompt prefixes.
  - Check `model.getMetadata()?.supportedOutputDimensions` before calling `setOutputDimension()`. Request `256` only when `supportedOutputDimensions.size > 1` and `256 in supportedOutputDimensions`; otherwise pass `null`.
  - Persist `modelSignature` and `outputDimension` in index state. Wipe and rebuild the `AppSearch` store whenever `model.getModelSignature()`, `outputDimension`, or `model.isDeprecated()` changes.
  - Guard token limits with `model.getTokenLimit()`, `model.countTokens()`, UTF-16 surrogate-safe truncation, and `REQUEST_TOO_LARGE` (`12`) backoff.
  - On multimodal devices (`Modality.IMAGE`), decode bounded bitmaps (max `1024px`) on `Dispatchers.IO`, wrap `ImagePart(bitmap)` in `.use { ... }`, and reserve `140` tokens for the image.
  - Rethrow `CancellationException` first. Obey `retryDelay` on `ErrorCode.BUSY` (exponential backoff up to 3 retries if `Duration.ZERO`) and pause batch work on `ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED` (use `retryDelay` or 1 hour if `Duration.ZERO`).
- **Terms of Service**: The ML Kit GenAI API Additional Terms of Service apply to `genai-embedding`.
- **Code quality and privacy**: Keep all file content on-device. Do not send file names, queries, or snippets to Sentry or PostHog. Pass `ktlintCheck`, `detekt`, unit tests, and release R8 builds (`fullRelease` and `playRelease`).

## Approaches Considered

### Approach A: `AppSearch` Local Storage + `ML Kit GenAI Embeddings` (Selected)
- Store document chunks and `EmbeddingVector` entries in `androidx.appsearch:appsearch-local-storage:1.2.0-alpha02` using `GenericDocument` and `AppSearchSchema`.
- Store watched SAF folder URIs, manually added file URIs, indexed file fingerprints (`uri`, `lastModified`, `size`), `modelSignature`, `outputDimension`, and quota pause timestamp in a feature-scoped `DataStore`.
- Run a dedicated `SearchIndexWorker` via `WorkManager` with charging and idle constraints for background sync, plus an immediate run when the user taps `Index now`.
- **Why selected**: Native indexed vector search and full-text keyword fallback live in one local store, with no Room schema migrations and no slow linear Kotlin cosine scans.

### Approach B: Room (`OmniDatabase`) + Kotlin Cosine Search + `ML Kit GenAI Embeddings` (Rejected)
- Store chunk text, `FTS4` table, and raw `FloatArray` blobs in `OmniDatabase` (v2) and compute cosine similarity in Kotlin.
- **Why rejected**: Linear vector scans degrade on large folders, and adding search tables couples feature storage to `OmniDatabase` migrations.

## Decisions and Architecture

### User Decisions
- **File sources**: SAF folder picker (`OpenDocumentTree` with persistent read permission) plus manual file picker (`OpenMultipleDocuments` with persistent read permission).
- **Storage and search engine**: Approach A (`AppSearch` local storage + `ML Kit GenAI Embeddings`).

### Builder Proposals Included in This Design
- **Module boundary**: Create a new `:feature:search` library module (`namespace = "dev.omnikit.feature.search"`). Depend on `:core:designsystem`, `:core:detect`, `:core:data`, and `:core:telemetry`, plus `libs.pdfbox.android` and `libs.mlkit.text.recognition` directly (no feature-to-feature dependencies).
- **Navigation and Home wiring**:
  - Add `SEARCH` to `Tool` enum in `core/detect/src/main/kotlin/dev/omnikit/core/detect/ToolDetector.kt`.
  - Add `"File search"` tile (`Icons.Outlined.ManageSearch`) to `HomeTools` in `feature/home/src/main/kotlin/dev/omnikit/feature/home/HomeScreen.kt`.
  - Add `SearchToolRoute` in `app/src/main/kotlin/dev/omnikit/app/MainActivity.kt` and route `Tool.SEARCH` to `SearchToolScreen`.
- **SAF folder traversal**:
  - Use `DocumentsContract.buildChildDocumentsUriUsingTree` with a single cursor projection (`COLUMN_DOCUMENT_ID`, `COLUMN_DISPLAY_NAME`, `COLUMN_MIME_TYPE`, `COLUMN_LAST_MODIFIED`, `COLUMN_SIZE`).
  - Walk subfolders recursively up to depth `6` and skip hidden directories (names that start with `.`).
  - Persist URI read permissions via `contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)` inside `runCatching`.
  - Allow users to remove a watched folder or clear the entire index; removal deletes the matching `AppSearch` documents and releases URI permissions when safe.
- **Content extraction and chunking**:
  - `application/pdf`: extract text per page with `PDFTextStripper` (`pdfbox-android`), capped at the first `50` pages per PDF to protect memory and battery.
  - `image/*`: extract text with `TextRecognition` (`mlkit-text-recognition`), plus optional `ImagePart` embedding when `Modality.IMAGE` is supported.
  - `text/*` (and `.md`, `.txt`, `.json`, `.csv`, `.log` by extension): read UTF-8 text capped at `256 KB` per file.
  - Other files in watched folders: index file name and MIME type for keyword search only (do not spend AICore embedding quota on unsupported binary or media files).
  - Chunk extracted text on word/sentence boundaries with overlap (`targetChars = 700`, `overlapChars = 100`, max `24` chunks per file) so chunks stay well within `256` tokens and keep context across boundaries.
- **`AppSearch` schema (`SearchChunkDocument`)**:
  - Namespace: `"files"`, schema type: `"SearchChunk"`.
  - Properties:
    - `fileUri` (String, no indexing)
    - `sourceId` (String, exact token indexing for fast deletion by watched folder or manual file)
    - `fileName` (String, prefix full-text indexing)
    - `mimeType` (String, exact token indexing)
    - `snippet` (String, prefix full-text indexing — stores chunk text)
    - `chunkIndex` (Long)
    - `lastModified` (Long)
    - `embedding` (`EmbeddingPropertyConfig`, `INDEXING_TYPE_SIMILARITY`)
- **Query ranking and deduplication** *(builder call)*:
  - In Semantic AI mode (when `EmbeddingGemma` is ready and `AppSearch` holds vectors for the current `modelSignature` and `outputDimension`), always run a hybrid search: execute both `semanticSearch(getEmbeddingParameter(0), 0.2)` (ranked by `sum(this.matchedSemanticScores(getEmbeddingParameter(0)))`) and `AppSearch` full-text keyword search over `fileName` and `snippet`.
  - Deduplicate results by `fileUri`. Rank semantic hits first with a normalized match percentage pill, then append unmatched keyword hits (including filename-only matches) without a score pill.
  - In keyword fallback mode (AICore unavailable or model not yet downloaded), run `AppSearch` full-text search across `fileName` and `snippet`.
- **Indexing lifecycle, quota handling, and `WorkManager`** *(builder call)*:
  - `SearchIndexWorker` (`@HiltWorker`, `CoroutineWorker`) supports two explicit modes via input data:
    - `MODE_IMMEDIATE` (`OneTimeWorkRequest`, `ExistingWorkPolicy.REPLACE`): runs when the user adds a folder or files, taps `Index now`, or finishes `Download AI model`.
    - `MODE_BACKGROUND` (`PeriodicWorkRequest` every `24` hours, `ExistingPeriodicWorkPolicy.KEEP`, constraints `setRequiresCharging(true)` and `setRequiresDeviceIdle(true)`): scheduled when the first watched folder is added and cancelled when the last watched folder is removed.
  - Skip unchanged files by comparing `(fileUri, lastModified, size)` against persisted index metadata unless a full rebuild is required (`modelSignature`, `outputDimension`, or `isDeprecated()` changed).
  - Delete stale `AppSearch` chunks for files that disappear from watched folders.
  - If `PER_APP_BATTERY_USE_QUOTA_EXCEEDED` occurs mid-batch, stop the batch immediately (do not store text-only chunks for remaining files), save `quotaPausedUntilMs` in `DataStore`, leave skipped files absent from the fingerprint map so the next run picks them up, and schedule a delayed `OneTimeWorkRequest` (`setRequiresCharging(true)`, `setRequiresDeviceIdle(true)`) after the pause window.
- **Source removal and index reset** *(builder call)*:
  - Show one chip per watched folder (`sourceId = "folder:<treeUri>"`) with a remove `X` icon.
  - Show all manually added files as one grouped chip `"Manual files (N)"` (`sourceId = "manual"`) with a remove `X` icon that deletes all manual chunks and releases their persistable read permissions.
  - `Clear index` wipes all `AppSearch` chunks, removes all watched folders and manual file sources from `DataStore`, releases persistable read permissions, cancels background sync, and returns to the no-source empty state.
- **UI and states (`SearchToolScreen`)**:
  - Top bar with back button, `"File search"` title, and mode pill (`"Semantic AI"`, `"Model downloadable"`, or `"Keyword only"`).
  - Search input (`OutlinedTextField`) with debounced (`250 ms`) query execution, clear button, and preview-safe focus handling (`LocalInspectionMode`).
  - Action row: `Add folder`, `Add files`, and `Index now` (plus a `Download AI model` button when `FeatureStatus.DOWNLOADABLE`, and a `Clear index` text action when sources exist).
  - Source chips (watched folders plus grouped `"Manual files (N)"` chip) and index status bar (file count, folder count, progress bar when syncing, or quota pause notice).
  - Result list (`LazyColumn`): file name, type badge, match score pill (for semantic hits), matching snippet preview, tap card to open via `ACTION_VIEW`, and `Share` icon button.
  - Empty states for no indexed sources, zero search hits, and clean `@OmniPreviews` Light and Dark previews that pass visual lint.

## What Is Left to the Builder

- Exact class and package layout inside `:feature:search` (`engine/`, `data/`, `worker/`, `ui/`, `di/`).
- Exact coroutine dispatchers and Flow state wiring in `SearchToolViewModel`.
- ProGuard / R8 keep rules in `app/proguard-rules.pro` if `appsearch` or `genai-embedding` triggers missing-class warnings in release builds.
- Unit tests (TDD) for text chunking, surrogate-safe truncation, MRL dimension selection, index diffing / rebuild triggers, result deduplication, and `SearchToolViewModel` states.
