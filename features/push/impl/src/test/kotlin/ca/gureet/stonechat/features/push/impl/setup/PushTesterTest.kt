/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl.setup

import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.core.SessionId
import io.element.android.libraries.push.impl.troubleshoot.DiagnosticPushHandler
import io.element.android.libraries.push.test.FakePushService
import io.element.android.services.toolbox.test.systemclock.FakeSystemClock
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test

class PushTesterTest {
    private val diagnosticPushHandler = DiagnosticPushHandler()

    private fun tester(testPush: suspend (SessionId) -> Boolean) = PushTester(
        sessionId = SessionId("@user:example.org"),
        pushService = FakePushService(testPushBlock = testPush),
        diagnosticPushHandler = diagnosticPushHandler,
        clock = FakeSystemClock(),
    )

    @Test
    fun `a push that arrives is the result`() = runTest {
        val result = async { tester { true }.run() }
        runCurrent()
        launch { diagnosticPushHandler.handlePush() }
        assertThat(result.await()).isInstanceOf(PushTestResult.Arrived::class.java)
    }

    @Test
    fun `a push that does not arrive within ten seconds is nothing arrived`() = runTest {
        val result = async { tester { true }.run() }
        advanceTimeBy(11_000)
        assertThat(result.await()).isEqualTo(PushTestResult.NothingArrived)
    }

    @Test
    fun `a gateway that does not answer within ten seconds ends the test, and it did not send`() = runTest {
        // Neon audit M14-8: the timeout covers asking the gateway too.
        val result = async { tester { awaitCancellation() }.run() }
        advanceTimeBy(11_000)
        assertThat(result.await()).isEqualTo(PushTestResult.Failed)
    }

    @Test
    fun `a gateway that refuses is a failure`() = runTest {
        assertThat(tester { false }.run()).isEqualTo(PushTestResult.Failed)
    }

    @Test
    fun `a gateway that throws is a failure`() = runTest {
        assertThat(tester { throw IllegalStateException("the message may hold a URL") }.run()).isEqualTo(PushTestResult.Failed)
    }
}
