# Now in Android — Complete Learning Guide

> **Purpose:** Help any developer understand **what** this project does, **why** it is built this way, and **where** to find each piece of code — with special focus on the **Bookmark** enhancement (notes + multi-select).
>
> **Companion doc:** [`scrope.md`](scrope.md) — bookmark feature scope, offline/online storage, and API URLs.

---

## Table of Contents

1. [What Is This Project?](#1-what-is-this-project)
2. [How to Read This Codebase](#2-how-to-read-this-codebase)
3. [Project Structure (Modules)](#3-project-structure-modules)
4. [Architecture in Three Layers](#4-architecture-in-three-layers)
5. [Core Pattern: Unidirectional Data Flow](#5-core-pattern-unidirectional-data-flow)
6. [Dependency Injection (Hilt)](#6-dependency-injection-hilt)
7. [Data Layer — Deep Dive](#7-data-layer--deep-dive)
8. [Offline-First Sync Workflow](#8-offline-first-sync-workflow)
9. [Demo vs Prod Flavors](#9-demo-vs-prod-flavors)
10. [UI Layer — Compose + ViewModel](#10-ui-layer--compose--viewmodel)
11. [Navigation](#11-navigation)
12. [App Startup Flow](#12-app-startup-flow)
13. [Bookmark Feature — Complete Walkthrough](#13-bookmark-feature--complete-walkthrough)
14. [Testing Strategy](#14-testing-strategy)
15. [Glossary](#15-glossary)
16. [Learning Path (Suggested Order)](#16-learning-path-suggested-order)

---

## 1. What Is This Project?

**Now in Android (NIA)** is Google's reference Android app for modern best practices. It is a **single-activity** news reader about Android development.

| Concept | Meaning in NIA |
|---------|----------------|
| **News resource** | One article/video/codelab (title, content, URL, topics) |
| **Topic** | Category user can follow (e.g. Compose, Performance) |
| **Bookmark / Saved** | User marks an article to read later (local only) |
| **User data** | Bookmarks, notes, viewed state, followed topics, theme prefs |

This repository is a **fork used for a technical assessment**. The assessment adds:

- **Bookmark notes** (optional text, max 280 chars)
- **Multi-select** on the Saved screen (bulk remove + undo with notes)

Everything else is the standard NIA architecture that Google ships and documents publicly.

---

## 2. How to Read This Codebase

### 2.1 Mental model

Think in **layers**, not in “screens first”:

```
User taps UI  →  ViewModel  →  Repository  →  DataStore / Room / Network
                     ↑              │
                     └──── Flow ────┘  (data streams back up)
```

### 2.2 Where to start (recommended)

| Order | File / area | Why |
|-------|-------------|-----|
| 1 | `README.md` | Assessment requirements |
| 2 | `docs/ArchitectureLearningJourney.md` | Official Google architecture explanation |
| 3 | `app/.../MainActivity.kt` | App entry point |
| 4 | `app/.../NiaApp.kt` | Shell: nav, bottom bar, theme |
| 5 | `core/data/di/DataModule.kt` | Which repositories exist |
| 6 | `core/datastore/.../NiaPreferencesDataSource.kt` | User prefs (bookmarks live here) |
| 7 | `feature/bookmarks/impl/BookmarksViewModel.kt` | Your feature logic |
| 8 | `feature/bookmarks/impl/BookmarksScreen.kt` | Your feature UI |

### 2.3 Search tricks in Android Studio

- **Shift + Shift** → search class/symbol by name
- Search `"setNewsResourceBookmarked"` → all bookmark write paths
- Search `"observeAllBookmarked"` → how Saved tab loads data
- Search `"@HiltViewModel"` → all ViewModels

---

## 3. Project Structure (Modules)

NIA uses **multi-module Gradle**. Each module has a **dependency graph in its README**.

### 3.1 Module types

```mermaid
graph TB
  app[app<br/>Application shell]
  
  subgraph feature [feature/]
    fapi[feature:X:api<br/>Navigation keys only]
    fimpl[feature:X:impl<br/>UI + ViewModel]
  end
  
  subgraph core [core/]
    data[data<br/>Repositories]
    database[database<br/>Room]
    datastore[datastore<br/>Proto DataStore]
    network[network<br/>Retrofit / Demo JSON]
    model[model<br/>Pure Kotlin models]
    ui[ui<br/>Shared Compose widgets]
    designsystem[designsystem<br/>Theme, components]
  end
  
  app --> fimpl
  fimpl --> fapi
  fimpl --> data
  fimpl --> ui
  data --> database
  data --> datastore
  data --> network
  database --> model
  datastore --> model
  network --> model
```

### 3.2 Why `api` + `impl` for features?

| Submodule | Contains | Why separate |
|-----------|----------|--------------|
| **`api`** | `BookmarksNavKey`, strings | Other features can navigate to Saved **without** depending on Saved implementation |
| **`impl`** | `BookmarksScreen`, `BookmarksViewModel` | Full feature code; depends on `core` modules |

**Rule:** Feature A's `impl` may depend on Feature B's `api`, never on B's `impl`.

### 3.3 Important modules for bookmarks

| Module | Role |
|--------|------|
| `feature/bookmarks/api` | Nav key, string resources (`Bookmark edit`, `Remove`, etc.) |
| `feature/bookmarks/impl` | Saved screen + ViewModel + tests |
| `core/ui` | `BookmarkNoteDialog`, `NewsResourceCard` |
| `core/data` | `UserDataRepository`, `CompositeUserNewsResourceRepository` |
| `core/datastore` | Read/write `user_preferences.pb` |
| `core/datastore-proto` | `.proto` schema for preferences |
| `core/database` | Room tables for article **content** |
| `core/network` | Sync news from server or demo JSON |

---

## 4. Architecture in Three Layers

Official Android guidance (not “Clean Architecture” copy-paste):

```mermaid
graph TB
  subgraph ui [UI Layer]
    Screen[Composable Screens]
    VM[ViewModels]
  end
  
  subgraph domain [Domain Layer - optional]
    UC[Use Cases e.g. GetFollowableTopicsUseCase]
  end
  
  subgraph data [Data Layer]
    Repo[Repositories]
    Local[Room + DataStore]
    Remote[Network]
  end
  
  Screen --> VM
  VM --> UC
  VM --> Repo
  UC --> Repo
  Repo --> Local
  Repo --> Remote
```

### 4.1 UI layer — **what user sees**

- **Jetpack Compose** screens
- **ViewModels** hold UI state as `StateFlow`
- UI **observes** state, **sends events** to ViewModel

### 4.2 Domain layer — **optional business rules**

- Small number of **Use Cases** (e.g. `GetFollowableTopicsUseCase`)
- Bookmarks **do not** have a separate use case — ViewModel talks to repository directly (common in NIA for simple features)

### 4.3 Data layer — **single source of truth**

- **Repositories** expose `Flow` of data
- **Offline-first:** UI reads from local storage; sync updates local storage in background
- Interfaces (`UserDataRepository`) + implementations (`OfflineFirstUserDataRepository`) for testability

---

## 5. Core Pattern: Unidirectional Data Flow (UDF)

```mermaid
sequenceDiagram
  participant UI as Compose UI
  participant VM as ViewModel
  participant Repo as Repository
  participant Store as DataStore/Room

  UI->>VM: User event (e.g. bookmark tap)
  VM->>Repo: suspend fun call
  Repo->>Store: persist change
  Store-->>Repo: Flow emits new data
  Repo-->>VM: Flow emits new data
  VM-->>UI: StateFlow updates
  UI->>UI: Recomposition
```

### 5.1 Rules

| Direction | What flows |
|-----------|------------|
| **Events ↓** | Clicks, long-press, dialog Save → ViewModel function |
| **Data ↑** | `Flow` / `StateFlow` from repositories → UI |
| **State** | ViewModel exposes **one UI state type** per screen area (e.g. `BookmarksFeedUiState`) |

### 5.2 Why Kotlin `Flow`?

- Database and DataStore are **reactive** — when bookmark set changes, all observers update automatically
- `combine()` merges news stream + user prefs stream (used heavily for bookmarks)

### 5.3 `stateIn` pattern (important for tests)

ViewModels use:

```kotlin
repository.observeSomething()
    .map { ... }
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), initialValue)
```

**Why `WhileSubscribed(5_000)`?** Stops upstream collection 5 seconds after last UI observer leaves — saves battery.

**Test impact:** Unit tests must **collect** the `StateFlow` in a background scope or it may stay `Loading`. See `BookmarksViewModelTest` comments.

---

## 6. Dependency Injection (Hilt)

**Hilt** wires implementations at compile time. You rarely construct classes manually.

### 6.1 Key annotations

| Annotation | Used on | Meaning |
|------------|---------|---------|
| `@HiltAndroidApp` | `NiaApplication` | App-wide DI container |
| `@AndroidEntryPoint` | `MainActivity` | Activity can inject |
| `@HiltViewModel` | ViewModels | ViewModel gets constructor deps |
| `@Inject constructor(...)` | Repositories, etc. | Hilt provides dependencies |
| `@Module` + `@Binds` | `DataModule` | Interface → implementation binding |

### 6.2 Example: bookmark dependencies

```
BookmarksViewModel @Inject
  ├── UserDataRepository          ← OfflineFirstUserDataRepository
  └── UserNewsResourceRepository  ← CompositeUserNewsResourceRepository
        ├── NewsRepository        ← OfflineFirstNewsRepository → Room
        └── UserDataRepository    ← same as above → DataStore
```

**Binding location:** `core/data/di/DataModule.kt`

### 6.3 Why this matters for tests

Production uses Hilt. Tests **bypass Hilt** and pass `TestUserDataRepository` + `TestNewsRepository` directly into ViewModel constructor — same interfaces, fake implementations.

---

## 7. Data Layer — Deep Dive

### 7.1 Two kinds of user-related data

NIA splits data intentionally:

| Data type | Example | Storage | Synced online? |
|-----------|---------|---------|----------------|
| **Content** | Article title, body, URL | Room (`news_resources`) | Yes (via sync) |
| **User preference** | Bookmarked IDs, notes, theme | Proto DataStore | **No — device only** |

**Why split?** Article content is large, shared across users, changes on server. Bookmarks are personal and should work offline instantly.

### 7.2 Proto DataStore — user preferences

**File:** `dataStoreFile("user_preferences.pb")` on device  
**Schema:** `core/datastore-proto/.../user_preferences.proto`  
**Access:** `NiaPreferencesDataSource` → `OfflineFirstUserDataRepository` → `UserDataRepository`

**Bookmark-related proto fields:**

```protobuf
map<string, bool> bookmarked_news_resource_ids = 15;
map<string, string> bookmarked_news_resource_notes = 21;
```

**Why maps?** Proto3 has no `Set`. Keys are news resource IDs.

**Kotlin model:** `core/model/.../UserData.kt`

```kotlin
data class UserData(
    val bookmarkedNewsResources: Set<String>,
    val bookmarkedNewsResourceNotes: Map<String, String>,
    // ... viewed, topics, theme, etc.
)
```

### 7.3 Room — article catalog

**Database:** `NiaDatabase` (version 14)  
**Main table:** `news_resources` (id, title, content, url, header_image_url, publish_date, type)

**Why Room for articles?** Fast queries, FTS for search, works offline, relational links to topics.

**Bookmarks do NOT add a Room table.** Only the ID is in DataStore; content comes from existing `news_resources` row.

### 7.4 Repository responsibilities

| Repository | Interface | Reads from | Writes to |
|------------|-----------|------------|-----------|
| `NewsRepository` | `getNewsResources(query)` Flow | Room | Sync from network |
| `UserDataRepository` | `userData` Flow, bookmark APIs | DataStore | DataStore |
| `UserNewsResourceRepository` | `observeAllBookmarked()` etc. | **Combines** News + UserData | — (read-only join) |

### 7.5 CompositeUserNewsResourceRepository — the “join”

**Location:** `core/data/.../CompositeUserNewsResourceRepository.kt`

This is critical for understanding Saved tab:

```kotlin
// Simplified logic
override fun observeAllBookmarked(): Flow<List<UserNewsResource>> =
    userDataRepository.userData
        .map { it.bookmarkedNewsResources }
        .flatMapLatest { ids ->
            if (ids.isEmpty()) flowOf(emptyList())
            else observeAll(NewsResourceQuery(filterNewsIds = ids))
        }
```

**Step by step:**

1. Watch bookmark ID set from DataStore
2. When IDs change, query Room for those IDs only
3. Merge each `NewsResource` with `UserData` → `UserNewsResource` (adds `isSaved`, `hasBeenViewed`)

**Assessment extension:** `BookmarksViewModel` adds a **second combine** for notes map → `BookmarkedNewsResource`.

### 7.6 UserNewsResource — UI model

**Location:** `core/model/.../UserNewsResource.kt`

```kotlin
data class UserNewsResource(
    val id: String,
    val title: String,
    // ... content fields from NewsResource
    val isSaved: Boolean,      // id in bookmarkedNewsResources
    val hasBeenViewed: Boolean,
)
```

Notes are **not** on `UserNewsResource` — they live in a parallel map and are wrapped in `BookmarkedNewsResource` for the Saved screen only (per requirement: notes only on Bookmarks screen).

---

## 8. Offline-First Sync Workflow

```mermaid
sequenceDiagram
  participant App
  participant WM as WorkManager SyncWorker
  participant NewsRepo as OfflineFirstNewsRepository
  participant Net as Network (Retrofit or Demo)
  participant Room as Room DB
  participant DS as DataStore

  App->>WM: Enqueue sync on startup
  WM->>NewsRepo: sync()
  NewsRepo->>DS: Read change list version
  NewsRepo->>Net: GET changelists/newsresources?after=version
  Net-->>NewsRepo: List of changed IDs
  NewsRepo->>Net: GET newsresources?id=...
  Net-->>NewsRepo: Article payloads
  NewsRepo->>Room: upsert news_resources
  NewsRepo->>DS: Update change list version
  
  Note over App,Room: UI always reads Room — never waits on network
```

### 8.1 Change list pattern

Instead of downloading all news every time:

1. Server returns **what changed** since version N (like git fetch)
2. App downloads **only changed** articles
3. Version stored in DataStore (`topicChangeListVersion`, `newsResourceChangeListVersion`)

**Code:** `core/data/SyncUtilities.kt` → `changeListSync()`

### 8.2 SyncWorker

**Location:** `sync/work/.../SyncWorker.kt`

On `doWork()`:

- Syncs topics and news **in parallel**
- Implements `Synchronizer` interface for version read/write
- Does **not** sync bookmarks (there is nothing to sync)

### 8.3 What happens without network?

- Cached articles in Room → still visible
- Bookmarks/notes in DataStore → still work
- New articles won't appear until sync succeeds

---

## 9. Demo vs Prod Flavors

| | **demoDebug** (use this) | **prodDebug** |
|---|--------------------------|---------------|
| Network | `DemoNiaNetworkDataSource` reads `news.json` / `topics.json` from assets | `RetrofitNiaNetwork` HTTP calls |
| Backend needed? | No | Yes — set `BACKEND_URL` in `local.properties` |
| Assessment dev | ✅ Recommended | ❌ Server not public |

**Demo implementation:** `core/network/.../demo/DemoNiaNetworkDataSource.kt`  
**Prod implementation:** `core/network/.../retrofit/RetrofitNiaNetwork.kt`

**Prod endpoints (relative to BASE_URL):**

| Endpoint | Purpose |
|----------|---------|
| `GET topics?id=` | Topic metadata |
| `GET newsresources?id=` | Article bodies |
| `GET changelists/topics?after=` | Topic sync delta |
| `GET changelists/newsresources?after=` | News sync delta |

**Default BASE_URL:** `http://example.com` if `local.properties` missing.

---

## 10. UI Layer — Compose + ViewModel

### 10.1 Screen structure pattern

Every feature follows the same shape:

```kotlin
@Composable
fun FeatureScreen(viewModel: FeatureViewModel = hiltViewModel()) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    FeatureScreen(state = state, onEvent = viewModel::handleEvent)
}

@VisibleForTesting
@Composable
internal fun FeatureScreen(state: ..., onEvent: ...) {
    // Pure UI — testable without Hilt
}
```

**Why two functions?**

- Outer: Hilt + lifecycle collection (production)
- Inner: stateless UI (previews + instrumented tests)

### 10.2 UI state as sealed types

```kotlin
sealed interface BookmarksFeedUiState {
    data object Loading : BookmarksFeedUiState
    data class Success(val feed: List<BookmarkedNewsResource>) : BookmarksFeedUiState
}
```

**Why sealed?** Compiler forces `when` to handle all cases — no invalid state.

### 10.3 Shared components

| Component | Module | Used for |
|-----------|--------|----------|
| `NewsResourceCardExpanded` | `core/ui` | Article card on Saved |
| `BookmarkNoteDialog` | `core/ui` | Add/edit note |
| `NiaLoadingWheel` | `core/designsystem` | Loading state |
| `NiaTheme` | `core/designsystem` | Material 3 theming |

---

## 11. Navigation

NIA uses **Navigation 3** with type-safe keys.

### 11.1 Flow

```mermaid
graph LR
  NiaApp --> NavHost
  NavHost --> forYouEntry
  NavHost --> bookmarksEntry
  NavHost --> searchEntry
  bookmarksEntry --> BookmarksScreen
```

### 11.2 Bookmark navigation

| File | Purpose |
|------|---------|
| `feature/bookmarks/api/.../BookmarksNavKey.kt` | Serializable nav destination |
| `feature/bookmarks/impl/.../BookmarksEntryProvider.kt` | Registers screen in nav graph |
| `app/.../NiaApp.kt` | Wires `bookmarksEntry(navigator)` |

**Saved tab** is a **top-level destination** (bottom navigation), same level as For You and Bookmarks.

### 11.3 Cross-feature navigation

To open a topic from Saved:

```kotlin
onTopicClick = navigator::navigateToTopic  // defined in bookmarksEntry
```

Topic feature exposes navigation via its **api** module — bookmarks `impl` depends on `topic:api`, not `topic:impl`.

---

## 12. App Startup Flow

```mermaid
sequenceDiagram
  participant User
  participant MainActivity
  participant NiaApp
  participant Sync
  participant ForYouVM

  User->>MainActivity: Launch app
  MainActivity->>MainActivity: SplashScreen, Hilt inject
  MainActivity->>NiaApp: setContent { NiaApp() }
  MainActivity->>Sync: WorkManager enqueue (background)
  NiaApp->>ForYouVM: Default tab loads
  ForYouVM->>ForYouVM: Collect feed Flow (Loading first)
  Sync->>Sync: Fetch news → Room
  ForYouVM->>ForYouVM: Flow emits Success with articles
```

**MainActivity** also:

- Applies theme from user preferences (dark/light, dynamic color)
- Provides `LocalAnalyticsHelper`, `LocalTimeZone`

---

## 13. Bookmark Feature — Complete Walkthrough

This section traces **every path** for the assessment feature.

### 13.1 Data model for assessment

```kotlin
// BookmarksViewModel.kt
data class BookmarkedNewsResource(
    val userNewsResource: UserNewsResource,
    val note: String?,
)

data class RemovedBookmark(
    val newsResourceId: String,
    val note: String?,
)
```

**Why `RemovedBookmark`?** Undo must restore notes after unbookmark deleted them from DataStore. ViewModel keeps in-memory snapshot until undo dismissed.

### 13.2 Flow A — Bookmark with optional note (For You)

```mermaid
sequenceDiagram
  participant User
  participant Card as NewsResourceCard
  participant Screen as ForYouScreen
  participant VM as ForYouViewModel
  participant Repo as UserDataRepository
  participant DS as DataStore

  User->>Card: Tap bookmark icon
  Card->>Screen: onNewsResourcesCheckedChanged(id, true)
  Screen->>VM: updateNewsResourceSaved(id, true)
  VM->>Repo: setNewsResourceBookmarked(id, true)
  Repo->>DS: Add ID to map
  VM->>VM: bookmarkNoteRequests.emit(id)
  Screen->>Screen: Show BookmarkNoteDialog
  alt User saves note
    User->>Screen: Save
    Screen->>VM: setBookmarkNote(id, note)
    VM->>Repo: setNewsResourceBookmarkNote(id, note)
    Repo->>DS: Put in notes map
  else User skips
    User->>Screen: Skip
    Note over DS: Bookmark exists, no note
  end
```

**Same pattern on:** `SearchScreen` + `SearchViewModel`, `TopicScreen` + `TopicViewModel`.

**Key design choice:** Bookmark is saved **before** dialog. Skip = bookmark without note. Requirement satisfied.

**Files:**

- `ForYouViewModel.updateNewsResourceSaved()` — emits note request
- `ForYouScreen` — `LaunchedEffect` collects `bookmarkNoteRequests`
- `core/ui/BookmarkNoteDialog.kt` — 280 char limit UI

### 13.3 Flow B — Display Saved tab

```mermaid
flowchart TD
  A[BookmarksViewModel.feedUiState] --> B[observeAllBookmarked]
  A --> C[userData.bookmarkedNewsResourceNotes]
  B --> D[Room: articles for bookmark IDs]
  C --> E[Notes map from DataStore]
  D --> F[Combine → BookmarkedNewsResource list]
  E --> F
  F --> G[BookmarksScreen grid]
```

**Code:**

```kotlin
userNewsResourceRepository.observeAllBookmarked()
    .combine(userDataRepository.userData.map { it.bookmarkedNewsResourceNotes }) { bookmarked, notes ->
        bookmarked.map { BookmarkedNewsResource(it, notes[it.id]) }
    }
```

### 13.4 Flow C — Edit / delete note on Saved

**When:** User taps note text (only if note non-blank, not in selection mode)

1. `BookmarksScreen` sets `noteEditorState`
2. Shows `BookmarkNoteDialog` with Save / Delete / Skip
3. Save → `setBookmarkNote(id, text)`
4. Delete → `setBookmarkNote(id, null)` → DataStore removes entry

### 13.5 Flow D — Single unbookmark + undo

1. User taps unbookmark on card
2. `removeFromBookmarks(id, note)` 
3. ViewModel stores `lastRemoved = [RemovedBookmark(id, note)]`
4. `setNewsResourceBookmarked(id, false)` → **also deletes note in DataStore**
5. Snackbar shown via `LaunchedEffect(shouldDisplayUndoBookmark)`
6. User taps UNDO → `undoBookmarkRemoval()` re-bookmarks + re-writes notes

### 13.6 Flow E — Multi-select bulk remove

| Step | Action | Code |
|------|--------|------|
| Enter | Tap **Bookmark edit** or long-press item | `enterSelectionMode()` |
| Select | Tap items / Select all | `toggleSelected()`, `selectAll()` |
| Remove | Tap Remove | `removeSelected(feed)` |
| Cleanup | Unbookmark all selected + exit mode | `setNewsResourcesBookmarked(ids, false)` |
| Undo | One snackbar restores all | `lastRemoved` list + `undoBookmarkRemoval()` |
| Exit without action | Cancel or back | `exitSelectionMode()`, `BackHandler` |

**Selection header strings:** `feature/bookmarks/api/.../strings.xml`

### 13.7 Write API summary (all bookmark mutations)

| API | What it does |
|-----|--------------|
| `setNewsResourceBookmarked(id, true/false)` | Add/remove bookmark; **false removes note** |
| `setNewsResourceBookmarkNote(id, note?)` | Set/trim/clear note |
| `setNewsResourcesBookmarked(ids, false)` | Bulk unbookmark (loops single API) |

**Implementation chain:**  
ViewModel → `OfflineFirstUserDataRepository` → `NiaPreferencesDataSource` → `user_preferences.pb`

### 13.8 What is NOT implemented (by design)

- Notes on For You / Search / Topic list (requirement: Saved only)
- Server sync of bookmarks
- Rich text notes
- Multi-select on other screens
- Adding first note from Saved if user skipped at bookmark time (minor gap)

---

## 14. Testing Strategy

NIA tests **without Mockito** — fake repositories implement same interfaces.

### 14.1 Unit tests (JVM, fast)

| Test class | What it proves |
|------------|----------------|
| `BookmarksViewModelTest` | Feed, notes, selection, bulk undo |
| `NiaPreferencesDataSourceTest` | Note persistence rules |
| `OfflineFirstUserDataRepositoryTest` | Repository delegates to DataStore |

**Pattern:**

```kotlin
@get:Rule
val dispatcherRule = MainDispatcherRule()  // UnconfinedTestDispatcher

private val userDataRepository = TestUserDataRepository()
// Inject into ViewModel directly — no Hilt
```

### 14.2 Android instrumented tests (device/emulator)

| Test class | What it proves |
|------------|----------------|
| `BookmarksScreenTest` | Compose UI: loading, feed, note visible, selection header |

Uses `@VisibleForTesting` inner `BookmarksScreen(feedState, ...)` — no ViewModel needed.

### 14.3 Commands

```bash
./gradlew :feature:bookmarks:impl:testDemoDebugUnitTest
./gradlew :feature:bookmarks:impl:connectedDemoDebugAndroidTest
```

---

## 15. Glossary

| Term | Definition |
|------|------------|
| **UDF** | Unidirectional Data Flow — events down, state up |
| **Flow** | Cold/hot async stream; Room & DataStore expose Flow |
| **StateFlow** | Flow with current value; exposed by ViewModels |
| **Repository** | Abstraction over data sources; UI never touches Room directly |
| **Offline-first** | Read local DB; sync updates local in background |
| **Change list** | Versioned list of created/updated/deleted IDs from server |
| **Proto DataStore** | Typed key-value storage using Protocol Buffers |
| **Hilt** | DI framework built on Dagger |
| **NavKey** | Type-safe navigation destination (Navigation 3) |
| **UserNewsResource** | News + user flags (saved, viewed) |
| **BookmarkedNewsResource** | UserNewsResource + optional note (Saved screen only) |

---

## 16. Learning Path (Suggested Order)

### Week 1 — Foundation

- [ ] Read `docs/ArchitectureLearningJourney.md` (official)
- [ ] Run `installDemoDebug`, click through all tabs
- [ ] Trace `MainActivity` → `NiaApp` → one feature entry
- [ ] Read `UserData.kt` and `user_preferences.proto`

### Week 2 — Data layer

- [ ] Read `NiaPreferencesDataSource` all methods
- [ ] Read `OfflineFirstNewsRepository.syncWith`
- [ ] Run sync mentally: `SyncWorker` → change list → Room
- [ ] Read `CompositeUserNewsResourceRepository`

### Week 3 — Bookmark feature

- [ ] Read `BookmarksViewModel` end-to-end
- [ ] Read `BookmarksScreen` + `SelectionHeader`
- [ ] Trace bookmark from `ForYouViewModel` through dialog
- [ ] Read `scrope.md` for offline/online summary
- [ ] Run `BookmarksViewModelTest` and read each test

### Week 4 — Practice

- [ ] Add a unit test for a new edge case
- [ ] Use Layout Inspector + Logcat while toggling bookmarks
- [ ] Inspect `user_preferences.pb` with Device File Explorer (advanced)
- [ ] Read `docs/ModularizationLearningJourney.md`

---

## Quick Reference — Bookmark Files

```
feature/bookmarks/
├── api/
│   ├── navigation/BookmarksNavKey.kt
│   └── res/values/strings.xml          ← "Bookmark edit", "Remove", etc.
└── impl/
    ├── BookmarksViewModel.kt           ← Business logic
    ├── BookmarksScreen.kt              ← UI + selection mode
    ├── navigation/BookmarksEntryProvider.kt
    └── src/test/.../BookmarksViewModelTest.kt

core/
├── ui/BookmarkNoteDialog.kt
├── model/UserData.kt
├── datastore/NiaPreferencesDataSource.kt
├── datastore-proto/user_preferences.proto
└── data/
    ├── repository/UserDataRepository.kt
    ├── repository/CompositeUserNewsResourceRepository.kt
    └── di/DataModule.kt

feature/foryou|search|topic/impl/
├── *ViewModel.kt                       ← bookmark + note request emit
└── *Screen.kt                          ← BookmarkNoteDialog host
```

---

## Final Summary

| Question | Answer |
|----------|--------|
| Where do bookmarks live? | Proto DataStore — `bookmarked_news_resource_ids` |
| Where do notes live? | Same file — `bookmarked_news_resource_notes` |
| Where does article text live? | Room — `news_resources` |
| Does bookmark hit the network? | **Never** |
| How does Saved tab get data? | DataStore IDs → Room query → combine with notes |
| What pattern connects UI to data? | ViewModel + Flow + UDF |
| Why so many modules? | Build speed, boundaries, testability, team scale |
| What did the assessment add? | Notes dialog + Saved multi-select + undo with notes |

This is a **production-grade reference architecture**. Understanding NIA means understanding **reactive offline-first Android** — the bookmark feature is a focused example of local user state combined with synced content catalogs.

---

*Document version: aligned with assessment fork including bookmark notes + multi-select. For API URLs and storage tables, see [`scrope.md`](scrope.md).*
