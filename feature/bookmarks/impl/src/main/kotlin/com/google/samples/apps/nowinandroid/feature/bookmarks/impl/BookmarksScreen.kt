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

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.Image
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridItemSpan
import androidx.compose.foundation.lazy.staggeredgrid.items
import androidx.compose.foundation.lazy.staggeredgrid.rememberLazyStaggeredGridState
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.tooling.preview.PreviewParameter
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.samples.apps.nowinandroid.core.analytics.LocalAnalyticsHelper
import com.google.samples.apps.nowinandroid.core.designsystem.component.NiaLoadingWheel
import com.google.samples.apps.nowinandroid.core.designsystem.component.scrollbar.DraggableScrollbar
import com.google.samples.apps.nowinandroid.core.designsystem.component.scrollbar.rememberDraggableScroller
import com.google.samples.apps.nowinandroid.core.designsystem.component.scrollbar.scrollbarState
import com.google.samples.apps.nowinandroid.core.designsystem.icon.NiaIcons
import com.google.samples.apps.nowinandroid.core.designsystem.theme.LocalTintTheme
import com.google.samples.apps.nowinandroid.core.designsystem.theme.NiaTheme
import com.google.samples.apps.nowinandroid.core.ui.BookmarkNoteDialog
import com.google.samples.apps.nowinandroid.core.ui.NewsResourceCardExpanded
import com.google.samples.apps.nowinandroid.core.ui.launchCustomChromeTab
import com.google.samples.apps.nowinandroid.core.ui.logNewsResourceOpened
import com.google.samples.apps.nowinandroid.core.model.data.UserNewsResource
import com.google.samples.apps.nowinandroid.core.ui.TrackScreenViewEvent
import com.google.samples.apps.nowinandroid.core.ui.TrackScrollJank
import com.google.samples.apps.nowinandroid.core.ui.UserNewsResourcePreviewParameterProvider
import com.google.samples.apps.nowinandroid.feature.bookmarks.api.R

@Composable
internal fun BookmarksScreen(
    onTopicClick: (String) -> Unit,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    modifier: Modifier = Modifier,
    viewModel: BookmarksViewModel = hiltViewModel(),
) {
    val feedState by viewModel.feedUiState.collectAsStateWithLifecycle()
    BookmarksScreen(
        feedState = feedState,
        onShowSnackbar = onShowSnackbar,
        removeFromBookmarks = viewModel::removeFromBookmarks,
        removeSelected = viewModel::removeSelected,
        onNewsResourceViewed = { viewModel.setNewsResourceViewed(it, true) },
        onTopicClick = onTopicClick,
        modifier = modifier,
        shouldDisplayUndoBookmark = viewModel.shouldDisplayUndoBookmark,
        undoBookmarkRemoval = viewModel::undoBookmarkRemoval,
        clearUndoState = viewModel::clearUndoState,
        isSelectionMode = viewModel.isSelectionMode,
        selectedIds = viewModel.selectedIds,
        enterSelectionMode = { viewModel.enterSelectionMode(it) },
        exitSelectionMode = viewModel::exitSelectionMode,
        toggleSelected = viewModel::toggleSelected,
        selectAll = viewModel::selectAll,
        setBookmarkNote = viewModel::setBookmarkNote,
    )
}

/**
 * Displays the user's bookmarked articles. Includes support for loading and empty states.
 */
@VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
@Composable
internal fun BookmarksScreen(
    feedState: BookmarksFeedUiState,
    onShowSnackbar: suspend (String, String?) -> Boolean,
    removeFromBookmarks: (String, String?) -> Unit,
    removeSelected: (List<BookmarkedNewsResource>) -> Unit,
    onNewsResourceViewed: (String) -> Unit,
    onTopicClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    shouldDisplayUndoBookmark: Boolean = false,
    undoBookmarkRemoval: () -> Unit = {},
    clearUndoState: () -> Unit = {},
    isSelectionMode: Boolean = false,
    selectedIds: Set<String> = emptySet(),
    enterSelectionMode: (String?) -> Unit = {},
    exitSelectionMode: () -> Unit = {},
    toggleSelected: (String) -> Unit = {},
    selectAll: (Set<String>) -> Unit = {},
    setBookmarkNote: (String, String?) -> Unit = { _, _ -> },
) {
    val bookmarkRemovedMessage = stringResource(id = R.string.feature_bookmarks_api_removed)
    val undoText = stringResource(id = R.string.feature_bookmarks_api_undo)

    BackHandler(enabled = isSelectionMode) {
        exitSelectionMode()
    }

    LaunchedEffect(shouldDisplayUndoBookmark) {
        if (shouldDisplayUndoBookmark) {
            val snackBarResult = onShowSnackbar(bookmarkRemovedMessage, undoText)
            if (snackBarResult) {
                undoBookmarkRemoval()
            } else {
                clearUndoState()
            }
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        clearUndoState()
    }

    var noteEditorState by remember { mutableStateOf<NoteEditorState?>(null) }

    noteEditorState?.let { editor ->
        BookmarkNoteDialog(
            title = editor.title,
            initialValue = editor.initialValue,
            onDismiss = { noteEditorState = null },
            onSave = { newValue ->
                setBookmarkNote(editor.newsResourceId, newValue)
                noteEditorState = null
            },
            onDelete = if (editor.initialValue.isNotBlank()) {
                {
                    setBookmarkNote(editor.newsResourceId, null)
                    noteEditorState = null
                }
            } else {
                null
            },
        )
    }

    when (feedState) {
        BookmarksFeedUiState.Loading -> LoadingState(modifier)
        is BookmarksFeedUiState.Success -> if (feedState.feed.isNotEmpty()) {
            BookmarksGrid(
                feed = feedState.feed,
                removeFromBookmarks = removeFromBookmarks,
                removeSelected = removeSelected,
                onNewsResourceViewed = onNewsResourceViewed,
                onTopicClick = onTopicClick,
                modifier = modifier,
                isSelectionMode = isSelectionMode,
                selectedIds = selectedIds,
                enterSelectionMode = enterSelectionMode,
                exitSelectionMode = exitSelectionMode,
                toggleSelected = toggleSelected,
                selectAll = selectAll,
                onEditNote = { id, title, note ->
                    noteEditorState = NoteEditorState(
                        newsResourceId = id,
                        title = title,
                        initialValue = note.orEmpty(),
                    )
                },
            )
        } else {
            EmptyState(modifier)
        }
    }

    TrackScreenViewEvent(screenName = "Saved")
}

@Composable
private fun LoadingState(modifier: Modifier = Modifier) {
    NiaLoadingWheel(
        modifier = modifier
            .fillMaxWidth()
            .wrapContentSize()
            .testTag("forYou:loading"),
        contentDesc = stringResource(id = R.string.feature_bookmarks_api_loading),
    )
}

@Composable
private fun BookmarksGrid(
    feed: List<BookmarkedNewsResource>,
    removeFromBookmarks: (String, String?) -> Unit,
    removeSelected: (List<BookmarkedNewsResource>) -> Unit,
    onNewsResourceViewed: (String) -> Unit,
    onTopicClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    isSelectionMode: Boolean,
    selectedIds: Set<String>,
    enterSelectionMode: (String?) -> Unit,
    exitSelectionMode: () -> Unit,
    toggleSelected: (String) -> Unit,
    selectAll: (Set<String>) -> Unit,
    onEditNote: (String, String, String?) -> Unit,
) {
    val scrollableState = rememberLazyStaggeredGridState()
    TrackScrollJank(scrollableState = scrollableState, stateName = "bookmarks:grid")
    Box(
        modifier = modifier
            .fillMaxSize(),
    ) {
        Column {
            SelectionHeader(
                isSelectionMode = isSelectionMode,
                selectedCount = selectedIds.size,
                totalCount = feed.size,
                onEnterSelectionMode = { enterSelectionMode(null) },
                onSelectAll = { selectAll(feed.map { it.userNewsResource.id }.toSet()) },
                onRemove = { removeSelected(feed) },
                onCancel = exitSelectionMode,
            )

            LazyVerticalStaggeredGrid(
                columns = StaggeredGridCells.Adaptive(300.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalItemSpacing = 24.dp,
                state = scrollableState,
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("bookmarks:feed"),
            ) {
                items(
                    items = feed,
                    key = { it.userNewsResource.id },
                    contentType = { "bookmarkItem" },
                ) { item ->
                    val id = item.userNewsResource.id
                    val isSelected = id in selectedIds

                    BookmarksGridItem(
                        item = item,
                        isSelectionMode = isSelectionMode,
                        isSelected = isSelected,
                        onClick = {
                            if (isSelectionMode) {
                                toggleSelected(id)
                            }
                        },
                        onLongClick = {
                            if (!isSelectionMode) {
                                enterSelectionMode(id)
                            }
                        },
                        onToggleBookmark = {
                            removeFromBookmarks(id, item.note)
                        },
                        onViewed = onNewsResourceViewed,
                        onTopicClick = onTopicClick,
                        onEditNote = {
                            if (!isSelectionMode && !item.note.isNullOrBlank()) {
                                onEditNote(id, item.userNewsResource.title, item.note)
                            }
                        },
                    )
                }
                item(span = StaggeredGridItemSpan.FullLine) {
                    Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.safeDrawing))
                }
            }
        }
        val itemsAvailable = feed.size
        val scrollbarState = scrollableState.scrollbarState(
            itemsAvailable = itemsAvailable,
        )
        scrollableState.DraggableScrollbar(
            modifier = Modifier
                .fillMaxHeight()
                .windowInsetsPadding(WindowInsets.systemBars)
                .padding(horizontal = 2.dp)
                .align(Alignment.CenterEnd),
            state = scrollbarState,
            orientation = Orientation.Vertical,
            onThumbMoved = scrollableState.rememberDraggableScroller(
                itemsAvailable = itemsAvailable,
            ),
        )
    }
}

@Composable
private fun SelectionHeader(
    isSelectionMode: Boolean,
    selectedCount: Int,
    totalCount: Int,
    onEnterSelectionMode: () -> Unit,
    onSelectAll: () -> Unit,
    onRemove: () -> Unit,
    onCancel: () -> Unit,
) {
    val editLabel = stringResource(R.string.feature_bookmarks_api_edit)
    val cancelLabel = stringResource(R.string.feature_bookmarks_api_cancel)
    val selectAllLabel = stringResource(R.string.feature_bookmarks_api_select_all)
    val removeLabel = stringResource(R.string.feature_bookmarks_api_remove)
    val selectedCountLabel = stringResource(R.string.feature_bookmarks_api_selected_count, selectedCount)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        if (!isSelectionMode) {
            TextButton(onClick = onEnterSelectionMode) {
                Text(text = editLabel)
            }
            Spacer(modifier = Modifier.weight(1f))
        } else {
            TextButton(onClick = onCancel) { Text(text = cancelLabel) }
            Text(
                text = selectedCountLabel,
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(modifier = Modifier.weight(1f))
            TextButton(onClick = onSelectAll, enabled = totalCount > 0 && selectedCount != totalCount) {
                Text(text = selectAllLabel)
            }
            TextButton(onClick = onRemove, enabled = selectedCount > 0) {
                Text(text = removeLabel)
            }
        }
    }
}

@Composable
private fun BookmarksGridItem(
    item: BookmarkedNewsResource,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onViewed: (String) -> Unit,
    onTopicClick: (String) -> Unit,
    onEditNote: () -> Unit,
) {
    val context = LocalContext.current
    val analyticsHelper = LocalAnalyticsHelper.current
    val backgroundColor = MaterialTheme.colorScheme.background.toArgb()
    Column(
        modifier = Modifier.combinedClickable(
            onClick = {
                if (isSelectionMode) {
                    onClick()
                }
            },
            onLongClick = onLongClick,
        ),
    ) {
        if (isSelectionMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = { onClick() },
                )
                Spacer(modifier = Modifier.weight(1f))
            }
        }

        NewsResourceCardExpanded(
            userNewsResource = item.userNewsResource,
            isBookmarked = true,
            hasBeenViewed = item.userNewsResource.hasBeenViewed,
            onToggleBookmark = onToggleBookmark,
            onClick = {
                if (!isSelectionMode) {
                    analyticsHelper.logNewsResourceOpened(
                        newsResourceId = item.userNewsResource.id,
                    )
                    launchCustomChromeTab(
                        context = context,
                        uri = Uri.parse(item.userNewsResource.url),
                        toolbarColor = backgroundColor,
                    )
                    onViewed(item.userNewsResource.id)
                }
            },
            onTopicClick = onTopicClick,
        )

        if (!item.note.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
                    .combinedClickable(onClick = onEditNote, onLongClick = {}),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    imageVector = NiaIcons.ShortText,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(modifier = Modifier.padding(horizontal = 4.dp))
                Text(
                    text = item.note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private data class NoteEditorState(
    val newsResourceId: String,
    val title: String,
    val initialValue: String,
)
@Composable
private fun EmptyState(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .padding(16.dp)
            .fillMaxSize()
            .testTag("bookmarks:empty"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        val iconTint = LocalTintTheme.current.iconTint
        Image(
            modifier = Modifier.fillMaxWidth(),
            painter = painterResource(id = R.drawable.feature_bookmarks_api_mg_empty_bookmarks),
            colorFilter = if (iconTint != Color.Unspecified) ColorFilter.tint(iconTint) else null,
            contentDescription = null,
        )

        Spacer(modifier = Modifier.height(48.dp))

        Text(
            text = stringResource(id = R.string.feature_bookmarks_api_empty_error),
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = stringResource(id = R.string.feature_bookmarks_api_empty_description),
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Preview
@Composable
private fun LoadingStatePreview() {
    NiaTheme {
        LoadingState()
    }
}

@Preview
@Composable
private fun BookmarksGridPreview(
    @PreviewParameter(UserNewsResourcePreviewParameterProvider::class)
    userNewsResources: List<UserNewsResource>,
) {
    NiaTheme {
        BookmarksGrid(
            feed = userNewsResources.map { BookmarkedNewsResource(it, note = null) },
            removeFromBookmarks = { _, _ -> },
            removeSelected = {},
            onNewsResourceViewed = {},
            onTopicClick = {},
            isSelectionMode = false,
            selectedIds = emptySet(),
            enterSelectionMode = {},
            exitSelectionMode = {},
            toggleSelected = {},
            selectAll = {},
            onEditNote = { _, _, _ -> },
        )
    }
}

@Preview
@Composable
private fun EmptyStatePreview() {
    NiaTheme {
        EmptyState()
    }
}
