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

import com.google.samples.apps.nowinandroid.core.data.repository.CompositeUserNewsResourceRepository
import com.google.samples.apps.nowinandroid.core.testing.data.newsResourcesTestData
import com.google.samples.apps.nowinandroid.core.testing.repository.TestNewsRepository
import com.google.samples.apps.nowinandroid.core.testing.repository.TestUserDataRepository
import com.google.samples.apps.nowinandroid.core.testing.util.MainDispatcherRule
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * To learn more about how this test handles Flows created with stateIn, see
 * https://developer.android.com/kotlin/flow/test#statein
 */
class BookmarksViewModelTest {
    @get:Rule
    val dispatcherRule = MainDispatcherRule()

    private val userDataRepository = TestUserDataRepository()
    private val newsRepository = TestNewsRepository()
    private val userNewsResourceRepository = CompositeUserNewsResourceRepository(
        newsRepository = newsRepository,
        userDataRepository = userDataRepository,
    )
    private lateinit var viewModel: BookmarksViewModel

    @Before
    fun setup() {
        viewModel = BookmarksViewModel(
            userDataRepository = userDataRepository,
            userNewsResourceRepository = userNewsResourceRepository,
        )
    }

    @Test
    fun stateIsInitiallyLoading() = runTest {
        assertEquals(BookmarksFeedUiState.Loading, viewModel.feedUiState.value)
    }

    @Test
    fun oneBookmark_showsInFeed() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher()) { viewModel.feedUiState.collect() }

        newsRepository.sendNewsResources(newsResourcesTestData)
        userDataRepository.setNewsResourceBookmarked(newsResourcesTestData[0].id, true)
        val item = viewModel.feedUiState.value
        assertIs<BookmarksFeedUiState.Success>(item)
        assertEquals(item.feed.size, 1)
    }

    @Test
    fun oneBookmark_whenRemoving_removesFromFeed() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher()) { viewModel.feedUiState.collect() }
        // Set the news resources to be used by this test
        newsRepository.sendNewsResources(newsResourcesTestData)
        // Start with the resource saved
        userDataRepository.setNewsResourceBookmarked(newsResourcesTestData[0].id, true)
        // Use viewModel to remove saved resource
        viewModel.removeFromBookmarks(newsResourcesTestData[0].id, note = null)
        // Verify list of saved resources is now empty
        val item = viewModel.feedUiState.value
        assertIs<BookmarksFeedUiState.Success>(item)
        assertEquals(item.feed.size, 0)
        assertTrue(viewModel.shouldDisplayUndoBookmark)
    }

    @Test
    fun feedUiState_resourceIsViewed_setResourcesViewed() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher()) { viewModel.feedUiState.collect() }

        // Given
        newsRepository.sendNewsResources(newsResourcesTestData)
        userDataRepository.setNewsResourceBookmarked(newsResourcesTestData[0].id, true)
        val itemBeforeViewed = viewModel.feedUiState.value
        assertIs<BookmarksFeedUiState.Success>(itemBeforeViewed)
        assertFalse(itemBeforeViewed.feed.first().userNewsResource.hasBeenViewed)

        // When
        viewModel.setNewsResourceViewed(newsResourcesTestData[0].id, true)

        // Then
        val item = viewModel.feedUiState.value
        assertIs<BookmarksFeedUiState.Success>(item)
        assertTrue(item.feed.first().userNewsResource.hasBeenViewed)
    }

    @Test
    fun feedUiState_undoneBookmarkRemoval_bookmarkIsRestored() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher()) { viewModel.feedUiState.collect() }

        // Given
        newsRepository.sendNewsResources(newsResourcesTestData)
        userDataRepository.setNewsResourceBookmarked(newsResourcesTestData[0].id, true)
        viewModel.removeFromBookmarks(newsResourcesTestData[0].id, note = null)
        assertTrue(viewModel.shouldDisplayUndoBookmark)
        val itemBeforeUndo = viewModel.feedUiState.value
        assertIs<BookmarksFeedUiState.Success>(itemBeforeUndo)
        assertEquals(0, itemBeforeUndo.feed.size)

        // When
        viewModel.undoBookmarkRemoval()

        // Then
        assertFalse(viewModel.shouldDisplayUndoBookmark)
        val item = viewModel.feedUiState.value
        assertIs<BookmarksFeedUiState.Success>(item)
        assertEquals(1, item.feed.size)
    }

    @Test
    fun feedUiState_includesBookmarkNoteFromUserData() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher()) { viewModel.feedUiState.collect() }

        newsRepository.sendNewsResources(newsResourcesTestData)
        val id = newsResourcesTestData[0].id
        userDataRepository.setNewsResourceBookmarked(id, true)
        userDataRepository.setNewsResourceBookmarkNote(id, "Read later")

        val item = viewModel.feedUiState.value
        assertIs<BookmarksFeedUiState.Success>(item)
        assertEquals("Read later", item.feed.single().note)
    }

    @Test
    fun setBookmarkNote_updatesFeedNote() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher()) { viewModel.feedUiState.collect() }

        newsRepository.sendNewsResources(newsResourcesTestData)
        val id = newsResourcesTestData[0].id
        userDataRepository.setNewsResourceBookmarked(id, true)

        viewModel.setBookmarkNote(id, "Updated note")

        val item = viewModel.feedUiState.value
        assertIs<BookmarksFeedUiState.Success>(item)
        assertEquals("Updated note", item.feed.single().note)
    }

    @Test
    fun removeFromBookmarks_withNote_undoRestoresBookmarkAndNote() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher()) { viewModel.feedUiState.collect() }

        newsRepository.sendNewsResources(newsResourcesTestData)
        val id = newsResourcesTestData[0].id
        userDataRepository.setNewsResourceBookmarked(id, true)
        userDataRepository.setNewsResourceBookmarkNote(id, "Keep this")

        viewModel.removeFromBookmarks(id, note = "Keep this")
        viewModel.undoBookmarkRemoval()

        val userData = userDataRepository.userData.first()
        assertTrue(id in userData.bookmarkedNewsResources)
        assertEquals("Keep this", userData.bookmarkedNewsResourceNotes[id])
        assertFalse(viewModel.shouldDisplayUndoBookmark)
    }

    @Test
    fun enterSelectionMode_withInitialId_selectsItem() = runTest {
        viewModel.enterSelectionMode(newsResourcesTestData[0].id)

        assertTrue(viewModel.isSelectionMode)
        assertEquals(setOf(newsResourcesTestData[0].id), viewModel.selectedIds)
    }

    @Test
    fun exitSelectionMode_clearsSelectionState() = runTest {
        viewModel.enterSelectionMode(newsResourcesTestData[0].id)

        viewModel.exitSelectionMode()

        assertFalse(viewModel.isSelectionMode)
        assertTrue(viewModel.selectedIds.isEmpty())
    }

    @Test
    fun toggleSelected_addsAndRemovesId() = runTest {
        val id = newsResourcesTestData[0].id

        viewModel.toggleSelected(id)
        assertEquals(setOf(id), viewModel.selectedIds)

        viewModel.toggleSelected(id)
        assertTrue(viewModel.selectedIds.isEmpty())
    }

    @Test
    fun selectAll_setsAllProvidedIds() = runTest {
        val ids = setOf("1", "2")

        viewModel.selectAll(ids)

        assertEquals(ids, viewModel.selectedIds)
    }

    @Test
    fun removeSelected_bulkRemove_exitsSelectionAndShowsUndo() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher()) { viewModel.feedUiState.collect() }

        newsRepository.sendNewsResources(newsResourcesTestData)
        userDataRepository.setNewsResourceBookmarked(newsResourcesTestData[0].id, true)
        userDataRepository.setNewsResourceBookmarked(newsResourcesTestData[1].id, true)
        userDataRepository.setNewsResourceBookmarkNote(newsResourcesTestData[0].id, "Note A")

        val feed = (viewModel.feedUiState.value as BookmarksFeedUiState.Success).feed
        viewModel.enterSelectionMode(newsResourcesTestData[0].id)
        viewModel.toggleSelected(newsResourcesTestData[1].id)

        viewModel.removeSelected(feed)

        assertFalse(viewModel.isSelectionMode)
        assertTrue(viewModel.selectedIds.isEmpty())
        assertTrue(viewModel.shouldDisplayUndoBookmark)
        val item = viewModel.feedUiState.value
        assertIs<BookmarksFeedUiState.Success>(item)
        assertEquals(0, item.feed.size)
    }

    @Test
    fun removeSelected_undoRestoresAllBookmarksAndNotes() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher()) { viewModel.feedUiState.collect() }

        newsRepository.sendNewsResources(newsResourcesTestData)
        val id0 = newsResourcesTestData[0].id
        val id1 = newsResourcesTestData[1].id
        userDataRepository.setNewsResourceBookmarked(id0, true)
        userDataRepository.setNewsResourceBookmarked(id1, true)
        userDataRepository.setNewsResourceBookmarkNote(id0, "Note A")
        userDataRepository.setNewsResourceBookmarkNote(id1, "Note B")

        val feed = (viewModel.feedUiState.value as BookmarksFeedUiState.Success).feed
        viewModel.selectAll(setOf(id0, id1))
        viewModel.removeSelected(feed)
        viewModel.undoBookmarkRemoval()

        val userData = userDataRepository.userData.first()
        assertEquals(setOf(id0, id1), userData.bookmarkedNewsResources)
        assertEquals("Note A", userData.bookmarkedNewsResourceNotes[id0])
        assertEquals("Note B", userData.bookmarkedNewsResourceNotes[id1])
    }

    @Test
    fun clearUndoState_hidesUndoAndPreventsRestore() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher()) { viewModel.feedUiState.collect() }

        newsRepository.sendNewsResources(newsResourcesTestData)
        val id = newsResourcesTestData[0].id
        userDataRepository.setNewsResourceBookmarked(id, true)

        viewModel.removeFromBookmarks(id, note = null)
        viewModel.clearUndoState()
        viewModel.undoBookmarkRemoval()

        val item = viewModel.feedUiState.value
        assertIs<BookmarksFeedUiState.Success>(item)
        assertEquals(0, item.feed.size)
        assertFalse(viewModel.shouldDisplayUndoBookmark)
    }

    @Test
    fun undoBookmarkRemoval_withoutPriorRemoval_doesNotBookmark() = runTest {
        backgroundScope.launch(UnconfinedTestDispatcher()) { viewModel.feedUiState.collect() }

        newsRepository.sendNewsResources(newsResourcesTestData)

        viewModel.undoBookmarkRemoval()

        val userData = userDataRepository.userData.first()
        assertTrue(userData.bookmarkedNewsResources.isEmpty())
        assertNull(userData.bookmarkedNewsResourceNotes[newsResourcesTestData[0].id])
    }
}
