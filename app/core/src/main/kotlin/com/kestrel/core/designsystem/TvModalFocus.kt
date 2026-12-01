// SPDX-License-Identifier: GPL-3.0-or-later
package com.kestrel.core.designsystem

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import kotlinx.coroutines.delay

/**
 * Wraps a TV modal overlay (profile picker, profile editor, server/stream drawer, dialogs)
 * inside an isolated Compose [Dialog] window so D-Pad focus can NEVER stay stuck on or escape
 * to the background screen, and immediately requests focus inside the overlay.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TvModalFocusScope(
    modifier: Modifier = Modifier,
    initialFocus: FocusRequester? = null,
    contentAlignment: Alignment = Alignment.TopStart,
    onDismissRequest: (() -> Unit)? = null,
    useDialogWindow: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val contentBlock: @Composable () -> Unit = {
        val groupRequester = remember { FocusRequester() }

        LaunchedEffect(initialFocus) {
            var attempt = 0
            while (attempt < 14) {
                delay(if (attempt == 0) 24L else 60L)
                val target = if (initialFocus != null && attempt < 8) initialFocus else groupRequester
                val ok = runCatching {
                    target.requestFocus()
                    true
                }.getOrDefault(false)
                if (ok) return@LaunchedEffect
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

    if (useDialogWindow) {
        Dialog(
            onDismissRequest = onDismissRequest ?: {},
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
                dismissOnBackPress = onDismissRequest != null,
                dismissOnClickOutside = false
            )
        ) {
            val view = LocalView.current
            SideEffect {
                (view.parent as? DialogWindowProvider)?.window?.setDimAmount(0f)
            }
            contentBlock()
        }
    } else {
        contentBlock()
    }
}

/**
 * Blocks focus from entering the background tree while [blocked] is true and forcefully clears
 * any descendant focus as soon as [blocked] becomes true.
 */
@OptIn(ExperimentalComposeUiApi::class)
fun Modifier.tvBlockFocus(blocked: Boolean): Modifier = composed {
    val focusManager = LocalFocusManager.current
    LaunchedEffect(blocked) {
        if (blocked) {
            focusManager.clearFocus(force = true)
        }
    }
    if (blocked) {
        this
            .focusProperties {
                canFocus = false
                enter = { FocusRequester.Cancel }
            }
            .focusGroup()
    } else {
        this
    }
}
