/*
 * Copyright 2022 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.samples.apps.nowinandroid.feature.bookmarks.impl

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.google.samples.apps.nowinandroid.core.data.repository.UserDataRepository
import com.google.samples.apps.nowinandroid.core.data.repository.UserNewsResourceRepository
import com.google.samples.apps.nowinandroid.core.model.data.UserData
import com.google.samples.apps.nowinandroid.core.model.data.UserNewsResource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class BookmarkedNewsResource(
    val userNewsResource: UserNewsResource,
    val note: String?,
)

data class RemovedBookmark(
    val newsResourceId: String,
    val note: String?,
)

sealed interface BookmarksFeedUiState {
    data object Loading : BookmarksFeedUiState
    data class Success(val feed: List<BookmarkedNewsResource>) : BookmarksFeedUiState
}

@HiltViewModel
class BookmarksViewModel @Inject constructor(
    private val userDataRepository: UserDataRepository,
    userNewsResourceRepository: UserNewsResourceRepository,
) : ViewModel() {

    var isSelectionMode by mutableStateOf(false)
        private set

    var selectedIds by mutableStateOf<Set<String>>(emptySet())
        private set

    var shouldDisplayUndoBookmark by mutableStateOf(false)
        private set

    private var lastRemoved: List<RemovedBookmark> = emptyList()

    val feedUiState: StateFlow<BookmarksFeedUiState> =
        userNewsResourceRepository.observeAllBookmarked()
            .combine(userDataRepository.userData.map { it.bookmarkedNewsResourceNotes }) { bookmarked, notes ->
                bookmarked.map { userNews ->
                    BookmarkedNewsResource(
                        userNewsResource = userNews,
                        note = notes[userNews.id],
                    )
                }
            }
            .map<List<BookmarkedNewsResource>, BookmarksFeedUiState>(BookmarksFeedUiState::Success)
            .onStart { emit(BookmarksFeedUiState.Loading) }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = BookmarksFeedUiState.Loading,
            )

    fun enterSelectionMode(initialSelectedId: String? = null) {
        isSelectionMode = true
        selectedIds = initialSelectedId?.let { setOf(it) } ?: emptySet()
    }

    fun exitSelectionMode() {
        isSelectionMode = false
        selectedIds = emptySet()
    }

    fun toggleSelected(newsResourceId: String) {
        selectedIds = if (newsResourceId in selectedIds) {
            selectedIds - newsResourceId
        } else {
            selectedIds + newsResourceId
        }
    }

    fun selectAll(ids: Set<String>) {
        selectedIds = ids
    }

    fun removeFromBookmarks(newsResourceId: String, note: String?) {
        viewModelScope.launch {
            shouldDisplayUndoBookmark = true
            lastRemoved = listOf(RemovedBookmark(newsResourceId = newsResourceId, note = note))
            userDataRepository.setNewsResourceBookmarked(newsResourceId, false)
        }
    }

    fun removeSelected(feed: List<BookmarkedNewsResource>) {
        viewModelScope.launch {
            val toRemove = feed.filter { it.userNewsResource.id in selectedIds }
            if (toRemove.isEmpty()) return@launch

            shouldDisplayUndoBookmark = true
            lastRemoved = toRemove.map {
                RemovedBookmark(
                    newsResourceId = it.userNewsResource.id,
                    note = it.note,
                )
            }
            userDataRepository.setNewsResourcesBookmarked(
                newsResourceIds = toRemove.map { it.userNewsResource.id }.toSet(),
                bookmarked = false,
            )
            exitSelectionMode()
        }
    }

    fun setNewsResourceViewed(newsResourceId: String, viewed: Boolean) {
        viewModelScope.launch {
            userDataRepository.setNewsResourceViewed(newsResourceId, viewed)
        }
    }

    fun undoBookmarkRemoval() {
        viewModelScope.launch {
            val removed = lastRemoved
            if (removed.isEmpty()) return@launch

            userDataRepository.setNewsResourcesBookmarked(
                newsResourceIds = removed.map { it.newsResourceId }.toSet(),
                bookmarked = true,
            )
            removed.forEach { item ->
                if (!item.note.isNullOrBlank()) {
                    userDataRepository.setNewsResourceBookmarkNote(
                        newsResourceId = item.newsResourceId,
                        note = item.note,
                    )
                }
            }
        }
        clearUndoState()
    }

    fun clearUndoState() {
        shouldDisplayUndoBookmark = false
        lastRemoved = emptyList()
    }

    fun setBookmarkNote(newsResourceId: String, note: String?) {
        viewModelScope.launch {
            userDataRepository.setNewsResourceBookmarkNote(newsResourceId, note)
        }
    }
}
