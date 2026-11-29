// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.delay

/**
 * Wraps a full-screen overlay (profile picker, profile editor, server/stream drawer, dialogs)
 * so the TV remote (D-Pad) can actually reach it.
 *
 * Why this exists: Kestrel draws its overlays inside the same Compose tree, ON TOP of the
 * screen below. Without this, keyboard/D-Pad focus stays on the screen *behind* the overlay,
 * so none of the overlay buttons can be selected.
 *
 * What it does:
 *  1. Moves D-Pad focus into the overlay as soon as it appears
 *     (to [initialFocus] when given, otherwise to the first focusable child).
 *  2. Traps focus inside the overlay - D-Pad can no longer escape to the screen behind it.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvModalFocusScope(
    modifier: Modifier = Modifier,
    initialFocus: FocusRequester? = null,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    val groupRequester = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        var attempt = 0
        while (attempt < 12) {
            // Wait for the overlay to be laid out/attached before requesting focus.
            delay(if (attempt == 0) 16L else 60L)
            val target = if (initialFocus != null && attempt < 6) initialFocus else groupRequester
            val result: Any? = runCatching { target.requestFocus() }.getOrNull()
            if (result != null && result != false) return@LaunchedEffect
            attempt++
        }
    }

    Box(
        modifier = modifier
            .focusRequester(groupRequester)
            .focusProperties { exit = { FocusRequester.Cancel } }
            .focusGroup(),
        contentAlignment = contentAlignment,
        content = content
    )
}

/**
 * Makes everything below this modifier non-focusable while [blocked] is true.
 * Use it on the screen that sits BEHIND an overlay as a second safety net.
 */
fun Modifier.tvBlockFocus(blocked: Boolean): Modifier =
    if (blocked) this.focusProperties { canFocus = false } else this
