package com.bhnotes.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.bhnotes.app.di.AppContainer
import com.bhnotes.app.ui.screens.categories.CategoryManageScreen
import com.bhnotes.app.ui.screens.categories.CategoryViewModel
import com.bhnotes.app.ui.screens.editor.NoteEditorScreen
import com.bhnotes.app.ui.screens.editor.NoteEditorUiState
import com.bhnotes.app.ui.screens.editor.NoteEditorViewModel
import com.bhnotes.app.ui.screens.home.HomeViewModel
import com.bhnotes.app.ui.screens.home.NotesListScreen

object BhNotesRoutes {
    const val HOME = "home"
    const val EDITOR = "editor"
    const val EDITOR_PATTERN = "$EDITOR?${NoteEditorViewModel.ARG_NOTE_ID}={${NoteEditorViewModel.ARG_NOTE_ID}}"
    const val CATEGORIES = "categories"
    const val KEY_HOME_MESSAGE = "home_snackbar_message"

    fun editorRoute(noteId: Long = NoteEditorUiState.NEW_NOTE_ID): String =
        "$EDITOR?${NoteEditorViewModel.ARG_NOTE_ID}=$noteId"
}

@Composable
fun BhNotesNavHost(
    container: AppContainer,
    navController: NavHostController = rememberNavController(),
) {
    NavHost(
        navController = navController,
        startDestination = BhNotesRoutes.HOME,
    ) {
        composable(route = BhNotesRoutes.HOME) { backStackEntry ->
            val viewModel: HomeViewModel = viewModel(
                factory = HomeViewModel.factory(
                    notesRepository = container.notesRepository,
                    categoryRepository = container.categoryRepository,
                    themeRepository = container.themeRepository,
                ),
            )
            val externalMessage by backStackEntry.savedStateHandle
                .getStateFlow<String?>(BhNotesRoutes.KEY_HOME_MESSAGE, null)
                .collectAsStateWithLifecycle()

            NotesListScreen(
                viewModel = viewModel,
                onCreateNote = {
                    navController.navigate(BhNotesRoutes.editorRoute())
                },
                onOpenNote = { noteId ->
                    navController.navigate(BhNotesRoutes.editorRoute(noteId))
                },
                onManageCategories = {
                    navController.navigate(BhNotesRoutes.CATEGORIES)
                },
                externalMessage = externalMessage,
                onExternalMessageShown = {
                    backStackEntry.savedStateHandle[BhNotesRoutes.KEY_HOME_MESSAGE] = null
                },
            )
        }

        composable(
            route = BhNotesRoutes.EDITOR_PATTERN,
            arguments = listOf(
                navArgument(NoteEditorViewModel.ARG_NOTE_ID) {
                    type = NavType.LongType
                    defaultValue = NoteEditorUiState.NEW_NOTE_ID
                },
            ),
        ) { backStackEntry ->
            val viewModel: NoteEditorViewModel = viewModel(
                factory = NoteEditorViewModel.factory(
                    notesRepository = container.notesRepository,
                    categoryRepository = container.categoryRepository,
                ),
            )
            NoteEditorScreen(
                viewModel = viewModel,
                onNavigateBack = {
                    if (backStackEntry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                        navController.popBackStack()
                    }
                },
                onNoteDeleted = { message ->
                    if (backStackEntry.lifecycle.currentState == Lifecycle.State.RESUMED) {
                        navController.previousBackStackEntry
                            ?.savedStateHandle
                            ?.set(BhNotesRoutes.KEY_HOME_MESSAGE, message)
                        navController.popBackStack()
                    }
                },
            )
        }

        composable(route = BhNotesRoutes.CATEGORIES) {
            val viewModel: CategoryViewModel = viewModel(
                factory = CategoryViewModel.factory(
                    categoryRepository = container.categoryRepository,
                ),
            )
            CategoryManageScreen(
                viewModel = viewModel,
                onNavigateBack = {
                    navController.popBackStack()
                },
            )
        }
    }
}
