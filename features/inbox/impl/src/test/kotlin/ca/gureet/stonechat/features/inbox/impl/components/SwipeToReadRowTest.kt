/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package ca.gureet.stonechat.features.inbox.impl.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.layout.SubcomposeLayoutState
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import ca.gureet.stonechat.features.inbox.impl.R
import ca.gureet.stonechat.features.inbox.impl.previewRowsCommon
import com.google.common.truth.Truth.assertThat
import io.element.android.tests.testutils.robolectric.RobolectricTest
import io.element.android.tests.testutils.setSafeContent
import org.junit.Test

private const val ROW_CONTENT = "row-content"

class SwipeToReadRowTest : RobolectricTest() {
    @Test
    fun `a row at rest builds no swipe background`() = runAndroidComposeUiTest<ComponentActivity> {
        setSwipeRow()
        onNodeWithText(activity!!.getString(R.string.stonechat_inbox_swipe_read)).assertDoesNotExist()
    }

    @Test
    fun `a row held part of the way out shows what letting go will do`() = runAndroidComposeUiTest<ComponentActivity> {
        setSwipeRow()
        onNodeWithTag(ROW_CONTENT).performTouchInput {
            down(centerLeft)
            moveBy(Offset(x = width / 3f, y = 0f))
        }
        onNodeWithText(activity!!.getString(R.string.stonechat_inbox_swipe_read)).assertExists()
    }

    @Test
    fun `a full swipe acts once and the background goes away`() = runAndroidComposeUiTest<ComponentActivity> {
        var swipes = 0
        setSwipeRow(onSwipe = { swipes++ })
        onNodeWithTag(ROW_CONTENT).performTouchInput { swipeRight() }
        waitForIdle()
        assertThat(swipes).isEqualTo(1)
        onNodeWithText(activity!!.getString(R.string.stonechat_inbox_swipe_read)).assertDoesNotExist()
    }

    // A lazy list composes rows ahead of time, and stops part way through a row when the frame is short of time.
    @Test
    fun `a row can be composed ahead in pausable steps`() = runAndroidComposeUiTest<ComponentActivity> {
        val layoutState = SubcomposeLayoutState()
        setSafeContent {
            SubcomposeLayout(layoutState) { layout(0, 0) {} }
        }
        runOnIdle {
            val precomposition = layoutState.createPausedPrecomposition(Unit) { SwipeRow() }
            // Asks to pause at every chance.
            while (!precomposition.isComplete) {
                precomposition.resume { true }
            }
            precomposition.apply()
        }
    }
}

/** A row with something to mark as read, so its background says "Read". */
private fun AndroidComposeUiTest<ComponentActivity>.setSwipeRow(onSwipe: () -> Unit = {}) {
    setSafeContent {
        SwipeRow(onSwipe = onSwipe)
    }
}

@Composable
private fun SwipeRow(onSwipe: () -> Unit = {}) {
    val row = previewRowsCommon().first().copy(hasNewContent = true)
    SwipeToReadRow(row = row, onSwipe = onSwipe) {
        Box(
            modifier = Modifier
                .testTag(ROW_CONTENT)
                .fillMaxWidth()
                .height(INBOX_ROW_HEIGHT),
        )
    }
}
