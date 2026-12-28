package com.bhnotes.app.ui.screens.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.bhnotes.app.model.NoteFilter
import com.bhnotes.app.model.ThemeMode
import com.bhnotes.app.ui.components.CategoryChipRow
import com.bhnotes.app.ui.components.ConfirmDeleteDialog
import com.bhnotes.app.ui.components.EmptyStateView
import com.bhnotes.app.ui.components.NoteCard
import com.bhnotes.app.ui.components.SearchInputBar
import com.bhnotes.app.ui.components.ThemePickerDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NotesListScreen(
    viewModel: HomeViewModel,
    onCreateNote: () -> Unit,
    onOpenNote: (Long) -> Unit,
    onManageCategories: () -> Unit,
    externalMessage: String? = null,
    onExternalMessageShown: () -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { message ->
            snackbarHostState.showSnackbar(message)
        }
    }

    LaunchedEffect(externalMessage) {
        if (!externalMessage.isNullOrBlank()) {
            snackbarHostState.showSnackbar(externalMessage)
            onExternalMessageShown()
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "BH Notes",
                        style = MaterialTheme.typography.headlineSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                actions = {
                    IconButton(onClick = onManageCategories) {
                        Icon(
                            imageVector = Icons.Rounded.Folder,
                            contentDescription = "Manage categories",
                        )
                    }
                    IconButton(onClick = viewModel::onOpenThemeDialog) {
                        Icon(
                            imageVector = if (uiState.themeMode == ThemeMode.DARK) {
                                Icons.Rounded.LightMode
                            } else {
                                Icons.Rounded.DarkMode
                            },
                            contentDescription = "Change theme",
                        )
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onCreateNote,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Create note",
                )
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            SearchInputBar(
                query = uiState.searchQuery,
                onQueryChange = viewModel::onSearchQueryChange,
                onClear = viewModel::onClearSearch,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )

            Spacer(modifier = Modifier.height(10.dp))

            CategoryChipRow(
                categories = uiState.categories,
                selectedFilter = uiState.selectedFilter,
                onSelectFilter = viewModel::onSelectFilter,
                onManageCategories = onManageCategories,
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(modifier = Modifier.height(8.dp))

            when {
                uiState.isLoading -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                }

                uiState.totalNoteCount == 0 -> {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        when {
                            uiState.searchQuery.isNotBlank() -> {
                                EmptyStateView(
                                    icon = Icons.Outlined.SearchOff,
                                    title = "No matching notes",
                                    subtitle = "Try a different keyword or clear your search.",
                                    actionLabel = "Clear search",
                                    onActionClick = viewModel::onClearSearch,
                                )
                            }

                            uiState.selectedFilter !is NoteFilter.All -> {
                                EmptyStateView(
                                    icon = Icons.Outlined.FolderOpen,
                                    title = "No notes in this category",
                                    subtitle = "Create a new note or switch to All notes.",
                                    actionLabel = "Show all notes",
                                    onActionClick = { viewModel.onSelectFilter(NoteFilter.All) },
                                )
                            }

                            else -> {
                                EmptyStateView(
                                    icon = Icons.Outlined.Description,
                                    title = "Your notes start here",
                                    subtitle = "Tap + to capture ideas, checklists, and reminders offline.",
                                    actionLabel = "Create note",
                                    onActionClick = onCreateNote,
                                )
                            }
                        }
                    }
                }

                else -> {
                    val categoryNames = uiState.categoryNamesById
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 6.dp,
                            bottom = 96.dp,
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (uiState.pinnedNotes.isNotEmpty()) {
                            item(key = "header_pinned") {
                                SectionHeader(title = "Pinned")
                            }
                            items(
                                items = uiState.pinnedNotes,
                                key = { "pin_${it.id}" },
                            ) { note ->
                                NoteCard(
                                    note = note,
                                    categoryName = note.categoryId?.let { categoryNames[it] },
                                    onClick = { onOpenNote(note.id) },
                                    onTogglePin = { viewModel.onTogglePin(note) },
                                    onDeleteClick = { viewModel.onRequestDelete(note) },
                                )
                            }
                        }

                        if (uiState.otherNotes.isNotEmpty()) {
                            item(key = "header_others") {
                                SectionHeader(
                                    title = if (uiState.pinnedNotes.isNotEmpty()) "Others" else "Notes",
                                    modifier = Modifier.padding(
                                        top = if (uiState.pinnedNotes.isNotEmpty()) 8.dp else 0.dp,
                                    ),
                                )
                            }
                            items(
                                items = uiState.otherNotes,
                                key = { "note_${it.id}" },
                            ) { note ->
                                NoteCard(
                                    note = note,
                                    categoryName = note.categoryId?.let { categoryNames[it] },
                                    onClick = { onOpenNote(note.id) },
                                    onTogglePin = { viewModel.onTogglePin(note) },
                                    onDeleteClick = { viewModel.onRequestDelete(note) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    uiState.pendingDeleteNote?.let { noteToDelete ->
        val displayName = noteToDelete.title.ifBlank { "this untitled note" }
        ConfirmDeleteDialog(
            title = "Delete note?",
            message = "Are you sure you want to delete \"$displayName\"? This cannot be undone.",
            onConfirm = viewModel::onConfirmDelete,
            onDismiss = viewModel::onDismissDelete,
        )
    }

    if (uiState.showThemeDialog) {
        ThemePickerDialog(
            currentMode = uiState.themeMode,
            onSelectMode = viewModel::onSelectThemeMode,
            onDismiss = viewModel::onDismissThemeDialog,
        )
    }
}

@Composable
private fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title.uppercase(),
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 4.dp, top = 4.dp, bottom = 2.dp),
    )
}
