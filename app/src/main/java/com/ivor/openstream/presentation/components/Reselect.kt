package com.ivor.openstream.presentation.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/**
 * Runs [action] when the open tab is tapped again. [trigger] is the time of the tap, and it outlives
 * the visit, so the last one handled is remembered: coming back from another page must not repeat it.
 */
@Composable
fun OnReselect(trigger: Long, action: suspend () -> Unit) {
    var handled by rememberSaveable { mutableLongStateOf(0L) }
    LaunchedEffect(trigger) {
        if (trigger <= handled) return@LaunchedEffect
        handled = trigger
        action()
    }
}
