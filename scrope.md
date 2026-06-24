# Bookmark Feature — Project Scope & Architecture Analysis

This document describes what is already implemented for the **Enhanced Bookmark Management** assessment (notes + multi-select), how **offline** and **online** behavior works, what data is stored locally, and which network URLs are used.

---

## 1. Assessment Requirements (README)

The task asks to enhance the **Saved / Bookmarks** screen with:

| Requirement | Status | Notes |
|-------------|--------|-------|
| Optional note (max 280 chars) when bookmarking from any screen | ✅ Done | Dialog on For You, Search, Topic |
| Skip note — bookmark without note is valid | ✅ Done | **Skip** dismisses dialog; bookmark already saved |
| Show note on Bookmarks screen below article title | ✅ Done | Shown below the news card when note is non-blank |
| Edit or delete note by tapping it | ⚠️ Partial | Edit/delete only when a note **already exists**; tapping does nothing if user skipped note earlier |
| Notes persist across app restarts | ✅ Done | Stored in Proto DataStore |
| Unbookmark deletes associated note | ✅ Done | `setNewsResourceBookmarked(false)` removes note |
| Enter selection mode (long-press or Edit) | ✅ Done | Long-press + **Bookmark edit** button |
| Checkboxes, toggle select, Select all, counter, Remove | ✅ Done | `SelectionHeader` + per-item checkbox |
| Single undo snackbar restores all bulk-removed items + notes | ✅ Done | `lastRemoved` list + `undoBookmarkRemoval()` |
| Exit selection (Cancel / back) | ✅ Done | `BackHandler` + Cancel button |
| Auto-exit selection after bulk remove | ✅ Done | `exitSelectionMode()` in `removeSelected()` |
| Bulk remove cleans notes; undo restores both | ✅ Done | Notes removed via unbookmark; undo re-saves notes |
| In selection mode: tap toggles checkbox, not note edit | ✅ Done | Note row only clickable when `!isSelectionMode` |
| Single-item unbookmark outside selection unchanged | ✅ Done | Bookmark icon still removes one item + undo |
| Plain text only; no notes on other screens; multi-select only on Bookmarks | ✅ Done | Per spec |

---

## 2. Features Already Developed

### 2.1 Original bookmark behavior (baseline NIA)

- Bookmark / unbookmark any news article from **For You**, **Search**, **Topic**, and **Saved** screens.
- Bookmark state is a **set of news resource IDs** in user preferences.
- **Saved** tab lists bookmarked articles from local Room DB, joined with user bookmark IDs.
- Single-item remove shows **“Bookmark removed”** snackbar with **UNDO**.
- Undo restores the bookmark (original behavior; extended to restore notes).

### 2.2 Bookmark notes (assessment enhancement)

| Layer | Implementation |
|-------|----------------|
| **Proto** | `bookmarked_news_resource_notes` map in `user_preferences.proto` |
| **Model** | `UserData.bookmarkedNewsResourceNotes: Map<String, String>` |
| **DataStore** | `NiaPreferencesDataSource.setNewsResourceBookmarkNote()` — trim, blank clears |
| **Repository** | `UserDataRepository.setNewsResourceBookmarkNote()`, bulk `setNewsResourcesBookmarked()` |
| **UI — add note** | `BookmarkNoteDialog` in `core/ui`; shown from For You / Search / Topic after bookmark |
| **UI — Saved** | Note text under card; tap opens dialog to edit/delete |
| **ViewModel** | `BookmarksViewModel.setBookmarkNote()`, feed combines bookmarks + notes |

### 2.3 Multi-select on Saved screen (assessment enhancement)

| Feature | Implementation |
|---------|----------------|
| Enter mode | **Bookmark edit** button or long-press on item (pre-selects that item) |
| Selection UI | Checkboxes, **Cancel**, **Select all**, **Remove**, `N selected` counter |
| Bulk remove | `removeSelected()` — unbookmarks all selected, one undo batch |
| Undo | Restores bookmark IDs + non-blank notes together |
| Back press | Exits selection mode (`BackHandler`) |
| Lifecycle | `ON_STOP` clears undo state (existing pattern) |

### 2.4 Tests added

| File | Coverage |
|------|----------|
| `BookmarksViewModelTest` | Notes in feed, set note, undo with notes, selection state, bulk remove/undo, clear undo |
| `NiaPreferencesDataSourceTest` | Note trim, blank clear, note removed on unbookmark |
| `OfflineFirstUserDataRepositoryTest` | Note API delegates to DataStore |
| `BookmarksScreenTest` | Loading, feed, note display, selection header, remove callback, empty state, lifecycle undo clear |

---

## 3. Architecture Overview

```
┌─────────────────────────────────────────────────────────────────┐
│  UI (Compose)                                                    │
│  ForYou / Search / Topic / BookmarksScreen                       │
└───────────────────────────┬─────────────────────────────────────┘
                            │
┌───────────────────────────▼─────────────────────────────────────┐
│  ViewModels                                                      │
│  BookmarksViewModel, ForYouViewModel, SearchViewModel, TopicVM   │
└───────────────────────────┬─────────────────────────────────────┘
                            │
        ┌───────────────────┴───────────────────┐
        │                                       │
┌───────▼──────────────┐              ┌─────────▼──────────────────┐
│ UserDataRepository   │              │ UserNewsResourceRepository    │
│ (bookmarks + notes)  │              │ (Composite — join news+user)  │
└───────┬──────────────┘              └─────────┬────────────────────┘
        │                                       │
┌───────▼──────────────┐              ┌─────────▼──────────────────┐
│ NiaPreferences       │              │ NewsRepository                │
│ DataStore (Proto)    │              │ OfflineFirstNewsRepository    │
│ user_preferences.pb  │              │ → Room news_resources table     │
└──────────────────────┘              └─────────┬────────────────────┘
                                                │
                                      ┌─────────▼──────────────────┐
                                      │ NiaNetworkDataSource          │
                                      │ demo: assets JSON             │
                                      │ prod: Retrofit HTTP API       │
                                      └──────────────────────────────┘
```

**Important:** Bookmarks and notes are **never sent to the backend**. They exist only on the device in DataStore.

---

## 4. Offline vs Online

### 4.1 Build flavors

| Flavor | Data source | Use case |
|--------|-------------|----------|
| **demo** | `DemoNiaNetworkDataSource` reads bundled `news.json` / `topics.json` | Local development (recommended) |
| **prod** | `RetrofitNiaNetwork` calls real HTTP API | Backend must be configured in `local.properties` |

From project README:

> The `demo` flavor uses static local data. The `prod` flavor makes real network calls to a backend server that is **not publicly available**.

### 4.2 What works offline

After initial sync (or demo asset load), the app is **offline-first** for reading news:

| Data | Storage | Offline? | Synced to server? |
|------|---------|----------|-------------------|
| News articles (title, content, url, image, date, type) | Room `news_resources` | ✅ Yes | Fetched from network/demo |
| Topics | Room `topics` | ✅ Yes | Fetched from network/demo |
| Bookmarked article IDs | DataStore `bookmarked_news_resource_ids` | ✅ Yes | ❌ Local only |
| Bookmark notes | DataStore `bookmarked_news_resource_notes` | ✅ Yes | ❌ Local only |
| Viewed article IDs | DataStore `viewed_news_resource_ids` | ✅ Yes | ❌ Local only |
| Followed topics | DataStore `followed_topic_ids` | ✅ Yes | ❌ Local only |
| Theme / onboarding prefs | DataStore | ✅ Yes | ❌ Local only |
| Recent search queries | Room | ✅ Yes | ❌ Local only |

**Bookmarks screen offline flow:**

1. Read bookmark IDs + notes from **DataStore** (`userData` Flow).
2. Query **Room** for news rows matching those IDs (`observeAllBookmarked()` → `NewsResourceQuery(filterNewsIds = …)`).
3. Merge into `BookmarkedNewsResource(userNewsResource, note)`.
4. All bookmark/note writes go to **DataStore only** — no network call.

If a bookmarked article was never synced to Room (e.g. ID invalid), it will not appear in the feed even if the ID is bookmarked.

### 4.3 Online behavior (prod flavor)

Sync runs via **WorkManager** (`SyncWorker` on app startup). Repositories implement `syncWith()` using change lists:

1. `GET changelists/newsresources?after={version}` — what changed since last sync  
2. `GET newsresources?id={ids}` — fetch updated article payloads (batched, 40 per request)  
3. Upsert into Room; update change-list version in DataStore  

Same pattern for topics:

1. `GET changelists/topics?after={version}`  
2. `GET topics?id={ids}`  
3. Upsert into Room  

**No bookmark-related endpoints exist.** Bookmarking does not trigger sync.

### 4.4 Online behavior (demo flavor)

- `DemoNiaNetworkDataSource` loads JSON from app assets (same shape as API).
- Behaves like sync but data is static and local.
- Typical run: `./gradlew installDemoDebug`

---

## 5. Offline Data Storage (Detail)

### 5.1 Proto DataStore — user preferences

**File on device:** `user_preferences.pb` (via `context.dataStoreFile("user_preferences.pb")`)

**Schema:** `core/datastore-proto/.../user_preferences.proto`

Bookmark-related fields:

```protobuf
map<string, bool> bookmarked_news_resource_ids = 15;   // key = newsResourceId
map<string, string> bookmarked_news_resource_notes = 21; // key = newsResourceId, value = note text
```

**Write rules:**

- `setNewsResourceBookmarked(id, true)` → add ID to map  
- `setNewsResourceBookmarked(id, false)` → remove ID **and** remove note for that ID  
- `setNewsResourceBookmarkNote(id, note)` → trim; empty/blank removes note entry  
- Bulk unbookmark loops single unbookmark (each note cleaned up)

### 5.2 Room database — article content

**Database:** `NiaDatabase` (version 14)

**Relevant table:** `news_resources`

| Column | Purpose |
|--------|---------|
| `id` | Matches bookmark map key |
| `title` | Shown on cards |
| `content` | Article body (search, etc.) |
| `url` | Opened in Chrome Custom Tab |
| `header_image_url` | Card image |
| `publish_date` | Display date |
| `type` | e.g. Video, Codelab |

Bookmarks do **not** duplicate article fields in DataStore — only ID + optional note.

---

## 6. Network URLs (prod flavor only)

**Base URL:** `BuildConfig.BACKEND_URL`  
**Configured in:** `local.properties` → `BACKEND_URL=...`  
**Default if missing:** `http://example.com` (`core/network/build.gradle.kts`)

| Method | Endpoint | Purpose |
|--------|----------|---------|
| `GET` | `{BASE_URL}topics?id={ids}` | Fetch topic metadata |
| `GET` | `{BASE_URL}newsresources?id={ids}` | Fetch news article payloads |
| `GET` | `{BASE_URL}changelists/topics?after={version}` | Topic sync delta |
| `GET` | `{BASE_URL}changelists/newsresources?after={version}` | News sync delta |

**Response wrapper (topics & newsresources):** JSON `{ "data": [ ... ] }`

**Not used for bookmarks:** There is no `POST/PUT` bookmark API, no note upload, and no server-side saved list.

### 6.1 Demo flavor “network”

| Asset | Content |
|-------|---------|
| `news.json` | Full news catalog |
| `topics.json` | Topic catalog |

Loaded by `DemoNiaNetworkDataSource` — no HTTP.

### 6.2 External URLs (user-facing)

When user opens an article, the app opens the article’s **`url`** field (e.g. `https://developer.android.com/...`) in a **Chrome Custom Tab**. That is the article publisher’s site, not the NIA backend.

---

## 7. Key Source Files

| Area | Path |
|------|------|
| Assessment spec | `README.md` |
| Bookmarks UI | `feature/bookmarks/impl/.../BookmarksScreen.kt` |
| Bookmarks logic | `feature/bookmarks/impl/.../BookmarksViewModel.kt` |
| Note dialog | `core/ui/.../BookmarkNoteDialog.kt` |
| Bookmark from For You | `feature/foryou/impl/.../ForYouViewModel.kt`, `ForYouScreen.kt` |
| Bookmark from Search | `feature/search/impl/.../SearchViewModel.kt`, `SearchScreen.kt` |
| Bookmark from Topic | `feature/topic/impl/.../TopicViewModel.kt`, `TopicScreen.kt` |
| User data API | `core/data/.../UserDataRepository.kt` |
| DataStore impl | `core/datastore/.../NiaPreferencesDataSource.kt` |
| Proto schema | `core/datastore-proto/.../user_preferences.proto` |
| Join bookmarks + news | `core/data/.../CompositeUserNewsResourceRepository.kt` |
| News offline repo | `core/data/.../OfflineFirstNewsRepository.kt` |
| Retrofit API | `core/network/.../retrofit/RetrofitNiaNetwork.kt` |
| Demo data source | `core/network/.../demo/DemoNiaNetworkDataSource.kt` |
| ViewModel tests | `feature/bookmarks/impl/.../BookmarksViewModelTest.kt` |
| UI strings | `feature/bookmarks/api/.../strings.xml` |

---

## 8. User Flows (End-to-End)

### 8.1 Bookmark with note (For You example)

1. User taps bookmark icon → `setNewsResourceBookmarked(id, true)` (DataStore).  
2. ViewModel emits `bookmarkNoteRequests` → screen shows `BookmarkNoteDialog`.  
3. User saves → `setNewsResourceBookmarkNote(id, note)` (DataStore).  
4. User skips → dialog closes; bookmark remains without note.

### 8.2 View Saved tab

1. `observeAllBookmarked()` watches bookmark ID set.  
2. Room returns matching `NewsResource` rows.  
3. ViewModel combines with `bookmarkedNewsResourceNotes` map.  
4. UI renders grid with optional note under each card.

### 8.3 Multi-select bulk remove + undo

1. User taps **Bookmark edit** or long-presses item.  
2. Selects items → **Remove** → `removeSelected()` unbookmarks all (notes cleared in DataStore).  
3. Snackbar **UNDO** → `undoBookmarkRemoval()` re-bookmarks IDs and re-writes notes from in-memory `lastRemoved`.  
4. Selection mode exits automatically after remove.

### 8.4 Edit note on Saved screen

1. User taps existing note text (only if non-blank, not in selection mode).  
2. `BookmarkNoteDialog` with Save / Delete / Skip.  
3. Save or Delete → `setBookmarkNote()` → DataStore.

---

## 9. Known Gaps / Polish (optional)

- Cannot add a first note from Saved if user skipped the dialog when bookmarking (edit only when note exists).  
- Note is rendered below the full card, not strictly inside the title row.  
- `BookmarkNoteDialog` strings are hardcoded in Kotlin (not in `strings.xml`).  
- One ViewModel unit test (`undoBookmarkRemoval_withoutPriorRemoval`) needed a fix to seed `emptyUserData` before `userData.first()` — may be uncommitted if not pushed after test review.

---

## 10. Quick Commands

```bash
# Build & run (demo — no real backend)
./gradlew installDemoDebug

# Unit tests (bookmarks + data layer)
./gradlew :feature:bookmarks:impl:testDemoDebugUnitTest
./gradlew :core:datastore:testDemoDebugUnitTest
./gradlew :core:data:testDemoDebugUnitTest

# Instrumented UI tests (device/emulator)
./gradlew :feature:bookmarks:impl:connectedDemoDebugAndroidTest
```

---

## 11. Summary

| Question | Answer |
|----------|--------|
| Is bookmark “edit” (multi-select) implemented? | Yes — **Bookmark edit** button + long-press on Saved screen |
| Are bookmark notes implemented? | Yes — optional on bookmark, show/edit on Saved, persisted in DataStore |
| Where are bookmarks stored? | **Proto DataStore** (`bookmarked_news_resource_ids` + `bookmarked_news_resource_notes`) |
| Where is article content stored? | **Room** (`news_resources`), synced from network or demo JSON |
| Do bookmarks sync online? | **No** — 100% local user preference |
| What URLs does the app call? | **prod:** `topics`, `newsresources`, `changelists/*` on `BACKEND_URL`; **demo:** local JSON assets only |
| Does it work offline? | **Yes** for bookmarks/notes and cached articles; new articles need sync (or demo bundle) |
