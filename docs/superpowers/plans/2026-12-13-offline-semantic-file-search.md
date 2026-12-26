# Offline Semantic File Search Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add an offline semantic file search tool (`:feature:search`) powered by `ML Kit GenAI Embeddings` (`EmbeddingGemma`) and `AndroidX AppSearch` with automatic local keyword fallback.

**Architecture:** A dedicated `:feature:search` library module scans SAF folders and manually picked files, extracts PDF/OCR/text content, chunks and embeds text on-device via AICore, and stores chunks plus `EmbeddingVector` entries in local `AppSearch` (`GenericDocument`, no `kapt`). A `WorkManager` worker (`SearchIndexWorker`) runs immediate and 24-hour idle-charging background sync while `SearchToolViewModel` executes hybrid semantic-and-keyword queries.

**Tech Stack:** Kotlin 2.4.21, Jetpack Compose Material 3, Hilt + KSP, `com.google.mlkit:genai-embedding:1.0.0-alpha2`, `androidx.appsearch:appsearch:1.2.0-alpha02`, `androidx.appsearch:appsearch-local-storage:1.2.0-alpha02`, `androidx.concurrent:concurrent-futures-ktx:1.3.0`, `pdfbox-android`, `mlkit-text-recognition`, `WorkManager`, `DataStore`, `JUnit4`, `kotlinx-coroutines-test`, `Turbine`.

**Spec:** `docs/superpowers/specs/2026-12-13-offline-semantic-file-search-design.md`

## Global Constraints

- `minSdk = 26`, `targetSdk = 36`, `compileSdk = 37`, `Kotlin 2.4.21`, Hilt with KSP, no `kapt`.
- No feature-to-feature Gradle dependencies between `:feature:search`, `:feature:pdf`, and `:feature:ocr`.
- Call `close()` immediately on every unselected `EmbeddingModel` from `EmbeddingGeneration.getEmbeddingModels()`, call `warmup()` on the active handle, and call `close()` in `ViewModel.onCleared()`.
- Use `TaskConfig.RetrievalDocument(title)` and `TaskConfig.RetrievalQuery()` with raw text only (never prepend manual prefixes).
- Check `supportedOutputDimensions` before calling `setOutputDimension()`; request `256` only when `supportedOutputDimensions.size > 1 && 256 in supportedOutputDimensions`, otherwise pass `null`.
- Persist `modelSignature` and `outputDimension`; wipe and rebuild the vector store whenever `modelSignature`, `outputDimension`, or `model.isDeprecated()` changes.
- Guard token budgets with `getTokenLimit()`, `countTokens()` (`NOT_SUPPORTED` safe), UTF-16 surrogate-safe slicing, and `REQUEST_TOO_LARGE` (`12`) backoff; decode `Bitmap` on `Dispatchers.IO` (max `1024px`) and wrap `ImagePart(bitmap)` in `.use { ... }` with a `140`-token image budget.
- Rethrow `CancellationException` first; obey `retryDelay` on `ErrorCode.BUSY` (up to 3 retries) and stop batch indexing immediately on `ErrorCode.PER_APP_BATTERY_USE_QUOTA_EXCEEDED` (pause for `retryDelay` or 1 hour if `Duration.ZERO`).
- Keep all file content, file names, queries, and snippets strictly on-device (never send to Sentry or PostHog).
- Pass `ktlintCheck`, `detekt`, unit tests, visual lint on Light and Dark previews, and debug plus release R8 builds.

## Review Focus

1. **Emoji or UTF-16 surrogate pair at truncation boundary**: `truncateSurrogateSafe` must never split a high-low surrogate pair into invalid UTF-16. Tested in Task 1.
2. **Single-dimension or empty `supportedOutputDimensions` on older AICore**: MRL selector must return `null` (never pass `256` when unsupported) so AICore does not throw `ErrorCode.NOT_SUPPORTED`. Tested in Task 1.
3. **Mid-batch `PER_APP_BATTERY_USE_QUOTA_EXCEEDED`**: Orchestrator must stop the batch immediately, save `quotaPausedUntilMs`, keep skipped files out of the fingerprint map, and schedule a delayed background retry. Tested in Task 4.
4. **Vector space drift (`modelSignature`, `outputDimension`, or `isDeprecated`)**: Diff planner and orchestrator must wipe the store and re-index all files instead of mixing incompatible vectors. Tested in Tasks 2 and 4.
5. **Filename-only unsupported files in Semantic AI mode**: Orchestrator must skip AICore embeddings for unsupported binary/media files, and hybrid merge must still surface exact filename keyword hits below semantic hits without a score pill. Tested in Tasks 2 and 4.

---

### Task 1: Gradle Module Setup and Pure Text/MRL Utilities

**Files:**
- Modify: `gradle/libs.versions.toml`
- Modify: `settings.gradle.kts`
- Create: `feature/search/build.gradle.kts`
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/engine/SearchTextChunker.kt`
- Test: `feature/search/src/test/kotlin/dev/omnikit/feature/search/engine/SearchTextChunkerTest.kt`

**Interfaces:**
- Consumes: Kotlin stdlib only.
- Produces:
  - `object SearchTextChunker`:
    - `fun chunk(text: String, targetChars: Int = 700, overlapChars: Int = 100, maxChunks: Int = 24): List<String>`
    - `fun truncateSurrogateSafe(text: String, maxChars: Int): String`
    - `fun selectMrlDimension(supportedDimensions: List<Int>, targetDimension: Int = 256): Int?`

- [ ] **Step 1: Add dependencies and scaffold `:feature:search`**

Update `gradle/libs.versions.toml` with:
- `mlkitGenaiEmbedding = "1.0.0-alpha2"` -> `mlkit-genai-embedding = { group = "com.google.mlkit", name = "genai-embedding", version.ref = "mlkitGenaiEmbedding" }`
- `appsearch = "1.2.0-alpha02"` -> `androidx-appsearch` and `androidx-appsearch-local-storage`
- `concurrentFutures = "1.3.0"` -> `androidx-concurrent-futures-ktx`

Include `include(":feature:search")` in `settings.gradle.kts` and create `feature/search/build.gradle.kts` with `omnikit.android.library`, `omnikit.android.compose`, `omnikit.android.hilt`, `kotlin.serialization`, and required dependencies (`:core:designsystem`, `:core:detect`, `:core:data`, `:core:telemetry`, `pdfbox-android`, `mlkit-text-recognition`, `mlkit-genai-embedding`, `androidx-appsearch`, `androidx-appsearch-local-storage`, `androidx-concurrent-futures-ktx`, `androidx-work-runtime-ktx`, `androidx-hilt-work`, `ksp(libs.androidx.hilt.compiler)`, `androidx-datastore-preferences`, `junit4`, `kotlinx-coroutines-test`, `turbine`).

- [ ] **Step 2: Write failing unit tests in `SearchTextChunkerTest.kt`**

```kotlin
class SearchTextChunkerTest {
    @Test fun `chunk splits long text with overlap and caps at maxChunks`() { /* assert size <= 24, overlap preserved */ }
    @Test fun `chunk returns empty list for blank input`() { /* assert empty */ }
    @Test fun `chunk splits long single word without spaces safely`() { /* assert progress, no infinite loop */ }
    @Test fun `truncateSurrogateSafe avoids splitting emoji surrogate pair`() { /* assert no trailing high surrogate */ }
    @Test fun `selectMrlDimension returns target only when multiple dimensions supported`() { /* assert 256 vs null */ }
}
```

- [ ] **Step 3: Run test to verify it fails**

Run: `:feature:search:testDebugUnitTest --tests dev.omnikit.feature.search.engine.SearchTextChunkerTest`
Expected: FAIL because `SearchTextChunker` does not exist.

- [ ] **Step 4: Implement `SearchTextChunker` in `SearchTextChunker.kt`**

Implement `chunk`, `truncateSurrogateSafe`, and `selectMrlDimension` with clean boundary checks and UTF-16 `Character.isHighSurrogate` protection.

- [ ] **Step 5: Run tests and static checks**

Run: `:feature:search:testDebugUnitTest :feature:search:ktlintCheck :feature:search:detekt`
Expected: PASS.

---

### Task 2: Index Metadata Store, Diff Planner, and Hybrid Result Merger

**Files:**
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/data/SearchModels.kt`
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/data/SearchIndexPreferences.kt`
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/engine/SearchIndexDiffPlanner.kt`
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/engine/SearchResultMerger.kt`
- Test: `feature/search/src/test/kotlin/dev/omnikit/feature/search/engine/SearchIndexDiffPlannerTest.kt`
- Test: `feature/search/src/test/kotlin/dev/omnikit/feature/search/engine/SearchResultMergerTest.kt`

**Interfaces:**
- Consumes: `SearchTextChunker` (Task 1), `DataStore`, `kotlinx.serialization`.
- Produces:
  - `data class WatchedFolder(val treeUri: String, val displayName: String)`
  - `data class ManualFileSource(val fileUri: String, val displayName: String, val mimeType: String, val lastModified: Long, val size: Long)`
  - `data class IndexedFileFingerprint(val fileUri: String, val sourceId: String, val lastModified: Long, val size: Long, val hasEmbeddings: Boolean)`
  - `data class SearchIndexMetadata(val watchedFolders: List<WatchedFolder>, val manualFiles: List<ManualFileSource>, val fingerprints: Map<String, IndexedFileFingerprint>, val modelSignature: String?, val outputDimension: Int?, val quotaPausedUntilMs: Long)`
  - `data class SearchHit(val fileUri: String, val sourceId: String, val fileName: String, val mimeType: String, val snippet: String, val semanticScore: Double?)`
  - `data class SearchResultItem(val fileUri: String, val fileName: String, val mimeType: String, val snippet: String, val matchPercent: Int?)`
  - `object SearchIndexDiffPlanner`: `fun plan(current: SearchIndexMetadata, discovered: List<DiscoveredFile>, activeSignature: String?, activeDimension: Int?, modelDeprecated: Boolean): IndexPlan`
  - `object SearchResultMerger`: `fun merge(semanticHits: List<SearchHit>, keywordHits: List<SearchHit>, limit: Int = 30): List<SearchResultItem>`
  - `interface SearchIndexMetadataStore` + `class DataStoreSearchIndexMetadataStore`

- [ ] **Step 1: Write failing unit tests for `SearchIndexDiffPlanner` and `SearchResultMerger`**

Test cases:
- `SearchIndexDiffPlannerTest`:
  - skips unchanged files with matching `(lastModified, size)`
  - queues new and modified files
  - flags removed files for deletion
  - triggers full rebuild (`requiresFullRebuild = true`) when `modelSignature`, `outputDimension`, or `modelDeprecated` changes
  - triggers full rebuild when transitioning from keyword-only (`modelSignature == null`) to semantic (`activeSignature != null`)
- `SearchResultMergerTest`:
  - deduplicates chunks by `fileUri` keeping top score
  - ranks semantic hits first with clamped `0..100` `matchPercent`
  - appends unmatched keyword hits (including filename-only files) with `matchPercent = null`

- [ ] **Step 2: Run tests to verify they fail**

Run: `:feature:search:testDebugUnitTest`
Expected: FAIL because classes do not exist.

- [ ] **Step 3: Implement `SearchModels.kt`, `SearchIndexDiffPlanner.kt`, `SearchResultMerger.kt`, and `SearchIndexPreferences.kt`**

Keep `SearchIndexMetadataStore` as a clean interface backed by JSON-serialized `Preferences` DataStore so unit tests can use an in-memory fake.

- [ ] **Step 4: Run tests and static checks**

Run: `:feature:search:testDebugUnitTest :feature:search:ktlintCheck :feature:search:detekt`
Expected: PASS.

---

### Task 3: On-Device Embedding Gateway (`EmbeddingGemma`), SAF Scanner, and Content Extractor

**Files:**
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/engine/EmbeddingGateway.kt`
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/engine/MlKitEmbeddingGateway.kt`
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/engine/EmbeddingRetryPolicy.kt`
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/engine/SafFileScanner.kt`
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/engine/FileContentExtractor.kt`
- Test: `feature/search/src/test/kotlin/dev/omnikit/feature/search/engine/EmbeddingRetryPolicyTest.kt`
- Test: `feature/search/src/test/kotlin/dev/omnikit/feature/search/engine/FileContentExtractorTest.kt`

**Interfaces:**
- Consumes: `SearchTextChunker` (Task 1), `SearchModels` (Task 2), `mlkit-genai-embedding`, `pdfbox-android`, `mlkit-text-recognition`.
- Produces:
  - `enum class EmbeddingAvailability { AVAILABLE, DOWNLOADABLE, DOWNLOADING, UNAVAILABLE }`
  - `data class EmbeddingModelInfo(val availability: EmbeddingAvailability, val modelSignature: String?, val outputDimension: Int?, val supportsImage: Boolean, val isDeprecated: Boolean)`
  - `data class EmbeddedVector(val values: FloatArray, val modelSignature: String, val outputDimension: Int)`
  - `class EmbeddingQuotaExceededException(val retryDelayMs: Long, cause: Throwable? = null) : Exception`
  - `interface EmbeddingGateway`:
    - `suspend fun inspectAvailability(): EmbeddingModelInfo`
    - `suspend fun downloadModel(onProgress: (Long) -> Unit = {}): EmbeddingModelInfo`
    - `suspend fun embedDocument(text: String, title: String?, imageUri: String? = null): EmbeddedVector?`
    - `suspend fun embedQuery(query: String): EmbeddedVector?`
    - `fun close()`
  - `interface FileSourceScanner`: `suspend fun scan(watchedFolders: List<WatchedFolder>, manualFiles: List<ManualFileSource>): List<DiscoveredFile>`
  - `data class ExtractedContent(val text: String, val isEmbeddable: Boolean, val imageUriForMultimodal: String? = null)`
  - `interface ContentExtractor`: `suspend fun extract(file: DiscoveredFile): ExtractedContent`

- [ ] **Step 1: Write failing unit tests for `EmbeddingRetryPolicy` and `FileContentExtractor` rules**

Test cases:
- `EmbeddingRetryPolicyTest`:
  - rethrows `CancellationException` immediately
  - retries `BUSY` up to 3 times using positive `retryDelay` or exponential backoff
  - throws `EmbeddingQuotaExceededException` with positive `retryDelay` or 1-hour fallback (`3_600_000L`) when `Duration.ZERO`
  - backs off text length on `REQUEST_TOO_LARGE` when token budget was not confirmed
- `FileContentExtractorTest`:
  - classifies `.pdf`, `image/*`, `text/*`, `.md/.json/.csv/.log` as embeddable
  - classifies `.zip`, `.mp4`, `.apk`, unknown binary MIME as filename-only (`isEmbeddable = false`)
  - caps plain text reads at `256 KB`

- [ ] **Step 2: Run tests to verify they fail**

Run: `:feature:search:testDebugUnitTest`
Expected: FAIL.

- [ ] **Step 3: Implement `EmbeddingGateway`, `EmbeddingRetryPolicy`, `MlKitEmbeddingGateway`, `SafFileScanner`, and `FileContentExtractor`**

Follow every `ml-kit-genai-embedding` constraint:
- Close unselected `EmbeddingModel` instances immediately.
- Use `TaskConfig.RetrievalDocument(title)` and `TaskConfig.RetrievalQuery()`.
- Check `supportedOutputDimensions` via `SearchTextChunker.selectMrlDimension`.
- Decode bounded `Bitmap` (`maxDimensionPx = 1024`) on `Dispatchers.IO`, wrap `ImagePart(bitmap)` in `.use { ... }`, reserve `140` tokens.
- Use `DocumentsContract.buildChildDocumentsUriUsingTree` up to depth `6`, skipping hidden `.` folders.
- Cap PDF extraction at `50` pages via `PDFTextStripper`, and initialize `PDFBoxResourceLoader.init(context)`.

- [ ] **Step 4: Run tests and static checks**

Run: `:feature:search:testDebugUnitTest :feature:search:ktlintCheck :feature:search:detekt`
Expected: PASS.

---

### Task 4: `AppSearch` Store, `SearchIndexOrchestrator`, `SearchIndexWorker`, and Hilt DI

**Files:**
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/data/SearchChunkStore.kt`
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/data/AppSearchChunkStore.kt`
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/engine/SearchIndexOrchestrator.kt`
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/worker/SearchIndexWorker.kt`
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/worker/SearchWorkScheduler.kt`
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/di/SearchModule.kt`
- Test: `feature/search/src/test/kotlin/dev/omnikit/feature/search/engine/SearchIndexOrchestratorTest.kt`

**Interfaces:**
- Consumes: `SearchTextChunker`, `SearchIndexMetadataStore`, `SearchIndexDiffPlanner`, `EmbeddingGateway`, `FileSourceScanner`, `ContentExtractor`.
- Produces:
  - `interface SearchChunkStore`:
    - `suspend fun upsertFileChunks(fileUri: String, chunks: List<SearchChunkRecord>)`
    - `suspend fun deleteByFileUris(fileUris: Collection<String>)`
    - `suspend fun deleteBySourceId(sourceId: String)`
    - `suspend fun clearAll()`
    - `suspend fun searchSemantic(queryVector: FloatArray, modelSignature: String, limit: Int = 30): List<SearchHit>`
    - `suspend fun searchKeyword(query: String, limit: Int = 30): List<SearchHit>`
  - `data class IndexingProgress(val isRunning: Boolean, val processedFiles: Int, val totalFiles: Int, val lastError: String? = null)`
  - `class SearchIndexOrchestrator`:
    - `val progress: StateFlow<IndexingProgress>`
    - `suspend fun syncAll(nowMs: Long = System.currentTimeMillis()): SyncOutcome`
  - `class SearchWorkScheduler`:
    - `fun scheduleImmediateSync()`
    - `fun syncPeriodicSchedule(hasWatchedFolders: Boolean)`
    - `fun scheduleDelayedRetry(delayMs: Long)`

- [ ] **Step 1: Write failing unit tests in `SearchIndexOrchestratorTest.kt`**

Test cases with in-memory fakes:
- indexes PDF/image/text chunks with embeddings when AICore is available
- indexes filename-only unsupported files with `embedding = null` (does not call `embedDocument`)
- skips unchanged files on second run and deletes stale chunks for removed files
- wipes store and re-indexes all files when `modelSignature` or `outputDimension` changes
- stops immediately on `EmbeddingQuotaExceededException`, records `quotaPausedUntilMs`, keeps skipped files out of fingerprints, and returns `SyncOutcome.QuotaPaused(retryDelayMs)`
- stores keyword-only chunks when `EmbeddingAvailability.UNAVAILABLE`

- [ ] **Step 2: Run tests to verify they fail**

Run: `:feature:search:testDebugUnitTest`
Expected: FAIL.

- [ ] **Step 3: Implement `SearchChunkStore`, `AppSearchChunkStore`, `SearchIndexOrchestrator`, `SearchIndexWorker`, `SearchWorkScheduler`, and `SearchModule`**

Use `LocalStorage.createSearchSessionAsync` + `.await()` (from `concurrent-futures-ktx`), `GenericDocument`, `AppSearchSchema`, `EmbeddingPropertyConfig.INDEXING_TYPE_SIMILARITY`, and `SearchSpec.Builder().addEmbeddingParameters(EmbeddingVector(queryVector, modelSignature)).setRankingStrategy("sum(this.matchedSemanticScores(getEmbeddingParameter(0)))")` with `semanticSearch(getEmbeddingParameter(0), 0.2)`.

- [ ] **Step 4: Run tests and static checks**

Run: `:feature:search:testDebugUnitTest :feature:search:ktlintCheck :feature:search:detekt`
Expected: PASS.

---

### Task 5: `SearchToolViewModel` and `SearchToolScreen` (Compose Material 3)

**Files:**
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/ui/SearchToolViewModel.kt`
- Create: `feature/search/src/main/kotlin/dev/omnikit/feature/search/ui/SearchToolScreen.kt`
- Test: `feature/search/src/test/kotlin/dev/omnikit/feature/search/ui/SearchToolViewModelTest.kt`

**Interfaces:**
- Consumes: `SearchIndexMetadataStore`, `SearchChunkStore`, `EmbeddingGateway`, `SearchIndexOrchestrator`, `SearchWorkScheduler`, `SearchResultMerger`, `:core:designsystem`.
- Produces:
  - `@HiltViewModel class SearchToolViewModel`
  - `@Composable fun SearchToolScreen(onBack: () -> Unit, viewModel: SearchToolViewModel = hiltViewModel())`

- [ ] **Step 1: Write failing unit tests in `SearchToolViewModelTest.kt`**

Test cases:
- debounces query changes and merges semantic plus keyword hits in Semantic AI mode
- uses keyword-only search when AICore is unavailable
- adds watched folder, schedules immediate sync and periodic sync
- removes watched folder, deletes folder chunks, and cancels periodic sync when last folder removed
- removes grouped manual files and clears entire index cleanly
- downloads AI model and triggers immediate sync on completion
- calls `embeddingGateway.close()` in `onCleared()`

- [ ] **Step 2: Run tests to verify they fail**

Run: `:feature:search:testDebugUnitTest`
Expected: FAIL.

- [ ] **Step 3: Implement `SearchToolViewModel.kt` and `SearchToolScreen.kt`**

Include:
- `OmniCard`, `OmniMetricPill`, `SectionLabel`, centered `widthIn(max = 540.dp)` adaptive width.
- Preview-safe `OutlinedTextField` (`LocalInspectionMode` hides keyboard and disables focus).
- SAF `OpenDocumentTree` and `OpenMultipleDocuments` launchers with `takePersistableUriPermission`.
- Tap result card to launch `ACTION_VIEW` with `FLAG_GRANT_READ_URI_PERMISSION`, plus `Share` icon button (`ACTION_SEND`).
- `@OmniPreviews` Light and Dark previews with `Modifier.safeDrawingPadding()`.

- [ ] **Step 4: Run tests, static checks, and preview visual lint**

Run: `:feature:search:testDebugUnitTest :feature:search:ktlintCheck :feature:search:detekt` and `studio_visual_lint_service_tool` on Light and Dark previews.
Expected: PASS with zero issues.

---

### Task 6: App Wiring, R8 Rules, and End-to-End Verification

**Files:**
- Modify: `core/detect/src/main/kotlin/dev/omnikit/core/detect/ToolDetector.kt`
- Modify: `core/detect/src/test/kotlin/dev/omnikit/core/detect/ToolDetectorTest.kt`
- Modify: `feature/home/src/main/kotlin/dev/omnikit/feature/home/HomeScreen.kt`
- Modify: `app/build.gradle.kts`
- Modify: `app/src/main/kotlin/dev/omnikit/app/MainActivity.kt`
- Modify: `app/proguard-rules.pro` (only if R8 reports missing optional classes)

**Interfaces:**
- Consumes: `SearchToolScreen` (Task 5).
- Produces: `Tool.SEARCH`, `"File search"` tile on `HomeScreen`, `SearchToolRoute` in `MainActivity`.

- [ ] **Step 1: Add failing test for `Tool.SEARCH` in `ToolDetectorTest.kt`**

Verify `Tool.SEARCH` exists in `Tool.entries`.

- [ ] **Step 2: Wire `Tool.SEARCH`, `HomeScreen.kt`, `app/build.gradle.kts`, and `MainActivity.kt`**

- Add `SEARCH` to `enum class Tool`.
- Add `HomeToolItem(Tool.SEARCH, "File search", Icons.Outlined.ManageSearch)` to `HomeTools`.
- Add `implementation(project(":feature:search"))` to `app/build.gradle.kts`.
- Add `@Serializable private data object SearchToolRoute`, route `Tool.SEARCH -> navController.navigate(SearchToolRoute)`, add `composable<SearchToolRoute> { SearchToolScreen(onBack = { navController.popBackStack() }) }`, and remove the redundant `else -> Unit` warning in `MainActivity.kt`.

- [ ] **Step 3: Verify full test suite, linters, visual lint, debug builds, and release R8 builds**

Run:
- `testDebugUnitTest testFullDebugUnitTest testPlayDebugUnitTest`
- `ktlintCheck detekt`
- `:app:assembleFullDebug :app:assemblePlayDebug`
- `:app:assembleFullRelease :app:assemblePlayRelease`
- `studio_visual_lint_service_tool` on `HomeScreenPreview` and `SearchToolScreenPreview` (Light and Dark)
Expected: All PASS with zero errors.
