package com.example.collabdraw.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.collabdraw.data.repository.SessionState
import com.example.collabdraw.ui.auth.AuthScreen
import com.example.collabdraw.ui.board.BoardScreen
import com.example.collabdraw.ui.boards.BoardListScreen

@Composable
fun CollabDrawApp(
    viewModel: AppViewModel = hiltViewModel()
) {
    val sessionState by viewModel.sessionState.collectAsStateWithLifecycle()

    when (sessionState) {
        SessionState.Loading -> LoadingScreen()
        SessionState.Unauthenticated -> AuthScreen()
        is SessionState.Authenticated -> AuthenticatedNavHost()
    }
}

@Composable
private fun AuthenticatedNavHost() {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = "boards"
    ) {
        composable("boards") {
            BoardListScreen(
                onOpenBoard = { boardId ->
                    navController.navigate("board/$boardId")
                }
            )
        }

        composable(
            route = "board/{boardId}",
            arguments = listOf(
                navArgument("boardId") {
                    type = NavType.StringType
                }
            )
        ) {
            BoardScreen(
                onBack = { navController.popBackStack() }
            )
        }
    }
}

@Composable
private fun LoadingScreen() {
    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(
                space = 12.dp,
                alignment = Alignment.CenterVertically
            )
        ) {
            CircularProgressIndicator(modifier = Modifier.size(36.dp))
            Text(
                text = "Загружаем CollabDraw…",
                modifier = Modifier,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}
