package com.tinhcd.myesalessfa.core.ui

import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalView
import androidx.metrics.performance.PerformanceMetricsState

/*
 * Labels for JankStats. A janky frame on its own says only that a frame was
 * late; with these, the log line says where: which screen, which tab, which
 * list was being flung. The states live on the window, so they cost nothing
 * when no JankStats is tracking it (release builds): the holder is empty and
 * every call below does nothing.
 */

/** Tags every frame drawn while this is in the composition with [key]=[value]. */
@Composable
fun TrackJankState(key: String, value: String?) {
    val holder = rememberMetricsHolder()
    DisposableEffect(holder, key, value) {
        val state = holder.state
        if (value != null) state?.putState(key, value) else state?.removeState(key)
        onDispose { holder.state?.removeState(key) }
    }
}

/** Tags the frames drawn while [scrollableState] is moving, so scroll jank names its list. */
@Composable
fun TrackScrollJank(scrollableState: ScrollableState, key: String) {
    val holder = rememberMetricsHolder()
    LaunchedEffect(holder, scrollableState, key) {
        snapshotFlow { scrollableState.isScrollInProgress }.collect { scrolling ->
            val state = holder.state ?: return@collect
            if (scrolling) state.putState(key, "scrolling") else state.removeState(key)
        }
    }
    DisposableEffect(holder, key) {
        onDispose { holder.state?.removeState(key) }
    }
}

@Composable
private fun rememberMetricsHolder(): PerformanceMetricsState.Holder {
    val view = LocalView.current
    return remember(view) { PerformanceMetricsState.getHolderForHierarchy(view) }
}
