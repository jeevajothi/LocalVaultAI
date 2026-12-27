# LocalVault AI — Advanced File Manager with Local LLM (Android)

**LocalVault AI** is an offline-first, privacy-focused Android file manager built with **Kotlin**, **Jetpack Compose (Material 3)**, **SQLite FTS4 full-text indexing**, and **Google AI Edge LiteRT-LM** (`com.google.ai.edge.litertlm:litertlm-android:0.20.0`).

---

## Features

### 1. Advanced File Manager (`Files`)
- **Browse full device storage** (`MANAGE_EXTERNAL_STORAGE` on Android 11+, legacy storage fallback on Android 10) or launch immediately in the built-in seeded **VaultWorkspace** sandbox.
- **Breadcrumb navigation**, quick-access storage strip (`Internal`, `Downloads`, `Documents`, `Pictures`, `DCIM`, `Movies`, `Music`, `Vault`, `Models`), and persistent **Bookmarks**.
- **List & Grid layouts**, sorting by Name / Modified / Size / Type (ascending/descending), hidden-file toggle, and category filter chips.
- **Full CRUD & batch operations**: Create folders/files, rename, copy/cut/paste with conflict policies (`Keep Both`, `Replace`, `Skip`), multi-select action bar, Share & Open With via `FileProvider`.
- **Archive tools**: Inspect ZIP contents, compress selected items to `.zip`, and extract with **Zip-Slip path traversal protection**.
- **Built-in Viewer / Editor** (`FileDetailDialog`):
  - Editable monospace text/code viewer with line/word counts and save-back.
  - Downsampled image preview viewer.
  - Properties sheet with MIME type, permissions, and **SHA-256 checksum** (one-tap copy).
  - One-tap AI actions: *Summarize*, *Auto-Tag*, *Suggest Rename*, *Explain / Action Items*.

### 2. On-Device AI Assistant (`AI`)
- **LiteRT-LM Generative Streaming**: Runs `.litertlm` models directly on-device on CPU or GPU (OpenCL) with a dedicated single-thread executor lifecycle, `cacheDir` warm-loading, `cancelProcess()` draining, and safe close-once resource handling.
- **Instant Local RAG Mode (Out of the Box)**: Even before downloading a `.litertlm` model, the assistant performs real local SQLite FTS4 search, extractive summarization, duplicate scans, storage analysis, and folder organization.
- **Safe Confirmation Cards**: AI-proposed file actions (`CREATE_FOLDER`, `RENAME`, `MOVE`, `TRASH`, `TAG`, `ORGANIZE_BY_TYPE`) always render as interactive **Confirm & Apply / Dismiss** cards — files are never silently modified.
- **File Context Attachments**: Attach up to 5 files directly from the current folder to any prompt.

### 3. Storage & AI Tools (`Tools`)
- **Storage Analyzer**: Capacity stats (`StatFs`), stacked multi-color category breakdown bar, largest files, and stale-file candidates (> 90 days).
- **3-Phase Duplicate Finder**: Exact size grouping → 64 KB partial SHA-256 → full SHA-256 verification. Safely keeps the newest copy and trashes duplicates.
- **Recycle Bin (Trash)**: Safe delete with restore-to-original-path, permanent delete, and Empty Trash.
- **SQLite FTS4 Search Index**: Incremental offline text extraction across `.md`, `.txt`, `.csv`, source code, `.docx`, `.odt`, `.epub`, and uncompressed `.pdf` text streams.

### 4. Local Model Manager & Settings (`Settings`)
- Curated **LiteRT-LM** catalog:
  - `Qwen3-0.6B.litertlm` (~640 MB, fast on mid-range devices)
  - `gemma-4-E2B-it.litertlm` (~2.6 GB, high-quality local reasoning)
- Resumable HTTP downloader with progress bar & cancel, plus **Import local `.litertlm` / `.task`** via Storage Access Framework.
- **CPU / GPU (OpenCL)** backend toggle, generation tuning sliders (`Temperature`, `Top-P`, `Top-K`, `RAG Context Budget`), theme override (System / Dark / Light), hidden files toggle, and bookmark management.

---

## Build & Install

```bash
# Build debug APK & run unit tests
./gradlew assembleDebug testDebugUnitTest

# Output APK
# app/build/outputs/apk/debug/app-debug.apk

# Install to a connected Android device/emulator
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

### Loading a `.litertlm` Model via `adb` (Optional)
You can download a model right inside **Settings**, import it from device storage, or push it via `adb`:

```bash
adb push /path/to/Qwen3-0.6B.litertlm /sdcard/Android/data/com.localvault.ai/files/models/
```

---

## Architecture

```
app/src/main/java/com/localvault/ai/
├── LocalVaultApp.kt                 # Shared storage, FTS4 index, prefs, LiteRT-LM holder
├── MainActivity.kt                  # Edge-to-edge Compose host, permissions, SAF importer
├── data/
│   ├── model/Models.kt              # Immutable domain models & formatters
│   ├── storage/
│   │   ├── FileClassifier.kt        # Category/MIME mapping, Zip-Slip guard, conflict resolver
│   │   ├── TextAndHashUtils.kt      # SHA-256, DOCX/EPUB/ODT/PDF extraction, extractive summary
│   │   └── FileRepository.kt        # CRUD, Trash, ZIP, duplicate finder, storage analyzer, seeder
│   ├── index/FileSearchDatabase.kt  # SQLite FTS4 index, bookmarks, chat history persistence
│   ├── preferences/PreferencesStore.kt
│   └── llm/
│       ├── ActionParser.kt          # Parses ```localvault_action JSON confirmation cards
│       ├── ModelCatalog.kt          # Curated LiteRT-LM models & local directory scanner
│       ├── OfflineAssistantRouter.kt# Instant offline RAG + intent action router
│       └── LocalLlmManager.kt       # LiteRT-LM Engine/Conversation lifecycle & resumable downloader
└── ui/
    ├── MainViewModel.kt             # Unified reactive state across all 4 tabs
    ├── theme/Theme.kt               # Obsidian dark & alabaster light Material 3 themes
    ├── components/UiComponents.kt   # Badges, markdown-lite renderer, storage stacked bar
    └── screens/
        ├── FilesScreen.kt
        ├── FileDetailDialog.kt
        ├── AssistantScreen.kt
        ├── ToolsScreen.kt
        └── ModelsSettingsScreen.kt
```

## Notes
- Minimum SDK: **Android 8.0 (API 26)** · Compile/Target SDK: **API 36**
- AGP **8.13.2** · Kotlin **2.4.0** · Gradle **8.13**
- ProGuard rules for LiteRT-LM native interop are included in `app/proguard-rules.pro`.
