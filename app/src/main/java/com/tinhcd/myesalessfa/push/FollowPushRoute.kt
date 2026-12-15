package com.tinhcd.myesalessfa.push

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState

/**
 * Opens the screen a tapped notification named, once the signed-in shell is on
 * the stack: tapped while signed out, it waits through the login. A screen this
 * build does not know ([destination] returns null) just leaves the app open.
 */
@Composable
fun FollowPushRoute(navController: NavHostController, shell: Any, destination: (String) -> Any?) {
    val pending by PushRoute.pending.collectAsStateWithLifecycle()
    val entry by navController.currentBackStackEntryAsState()
    // The latest mapping, without restarting the effect when the caller passes a new lambda.
    val destinationOf by rememberUpdatedState(destination)
    LaunchedEffect(pending, entry) {
        val screen = pending ?: return@LaunchedEffect
        val signedIn = runCatching { navController.getBackStackEntry(shell) }.isSuccess
        if (!signedIn) return@LaunchedEffect
        PushRoute.consume()
        destinationOf(screen)?.let { navController.navigate(it) { launchSingleTop = true } }
    }
}
