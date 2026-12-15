/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.privacy.impl

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.semantics.testTagsAsResourceId
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.lockscreen.api.LockScreenLockState
import io.element.android.features.lockscreen.api.LockScreenService
import io.element.android.libraries.architecture.bindings

/** Seen by UI Automator and Maestro as a resource ID. */
const val STONECHAT_LOCK_COVER_TEST_TAG = "stonechat-lock-cover"

/**
 * M13b audit S1: drawn by `MainActivity` over all of its content (one marked edit). While the app is locked, Element's
 * unlock screen is a second activity that `MainActivity` starts once it is resumed; until it shows, and whenever a
 * notification tap or a link brings `MainActivity` forward over it, the last screen would be visible and take touches.
 * This cover hides it and takes every touch for as long as the state is [LockScreenLockState.Locked].
 */
@Composable
fun StonechatLockCover(
    lockScreenService: LockScreenService,
    modifier: Modifier = Modifier,
) {
    val lockState by lockScreenService.lockState.collectAsState()
    StonechatLockCoverBox(isLocked = lockState == LockScreenLockState.Locked, modifier = modifier)
}

/**
 * Neon audit M13-2 and M13-4: [content] (the app) with the cover over it, and under the cover nothing is reachable: the
 * content has no semantics (a screen reader, UI Automator or `SemanticsActions.OnClick` find nothing) and no focus (a text
 * field no longer takes the keyboard). The cover shows while the app is locked and also until the start-up lock check has
 * decided, so the app is not drawn when the splash screen's wait has run out before the check has answered.
 */
@Composable
fun StonechatLockGuard(
    lockScreenService: LockScreenService,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val autoLock = remember(context) { context.bindings<PrivacyBindings>().stonechatAutoLock() }
    val lockState by lockScreenService.lockState.collectAsState()
    val startupDecided by autoLock.isStartupLockDecided.collectAsState()
    StonechatLockGuardBox(covered = lockState == LockScreenLockState.Locked || !startupDecided, modifier = modifier, content = content)
}

@Composable
internal fun StonechatLockGuardBox(
    covered: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    LaunchedEffect(covered) {
        if (covered) focusManager.clearFocus(force = true)
    }
    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (covered) Modifier.clearAndSetSemantics { } else Modifier)
        ) {
            content()
        }
        StonechatLockCoverBox(isLocked = covered)
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun StonechatLockCoverBox(
    isLocked: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!isLocked) return
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(ElementTheme.colors.bgCanvasDefault)
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial).changes.forEach { it.consume() }
                    }
                }
            }
            // Nothing under the cover is read out either.
            .clearAndSetSemantics {
                testTag = STONECHAT_LOCK_COVER_TEST_TAG
                testTagsAsResourceId = true
            },
    )
}
