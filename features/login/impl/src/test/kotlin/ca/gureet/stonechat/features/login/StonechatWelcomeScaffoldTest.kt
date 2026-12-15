/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

@file:OptIn(ExperimentalTestApi::class)

package ca.gureet.stonechat.features.login

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.AndroidComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.v2.runAndroidComposeUiTest
import io.element.android.features.login.impl.R
import io.element.android.features.login.impl.login.aLoginModeState
import io.element.android.features.login.impl.screens.onboarding.OnBoardingEvent
import io.element.android.features.login.impl.screens.onboarding.OnBoardingState
import io.element.android.features.login.impl.screens.onboarding.anOnBoardingState
import io.element.android.libraries.architecture.AsyncData
import io.element.android.libraries.matrix.api.accountprovider.AccountProvider
import io.element.android.libraries.ui.strings.CommonStrings
import io.element.android.tests.testutils.EnsureNeverCalled
import io.element.android.tests.testutils.EnsureNeverCalledWithParam
import io.element.android.tests.testutils.EventsRecorder
import io.element.android.tests.testutils.clickOn
import io.element.android.tests.testutils.ensureCalledOnce
import io.element.android.tests.testutils.ensureCalledOnceWithParam
import io.element.android.tests.testutils.robolectric.RobolectricTestParameter
import org.junit.Test
import ca.gureet.stonechat.libraries.stonechatui.R as StonechatUiR

/**
 * Audit A01-13: M9's welcome screen replaced Element's page for the first account, and Element's own onboarding tests
 * only cover the page that is kept for adding an account. These cover the welcome screen: what it shows, what it leaves
 * out, and what each control does.
 */
class StonechatWelcomeScaffoldTest : RobolectricTestParameter() {
    @Test
    fun `the welcome names the app, and offers no QR sign-in whatever the server allows`() = runAndroidComposeUiTest {
        setScaffold(state = anOnBoardingState(canLoginWithQrCode = true))
        onNodeWithText(string(StonechatUiR.string.stonechat_welcome_title)).assertExists()
        onNodeWithText(string(StonechatUiR.string.stonechat_welcome_tagline)).assertExists()
        onNodeWithText(string(R.string.screen_onboarding_sign_in_with_qr_code)).assertDoesNotExist()
        onNodeWithText(string(CommonStrings.action_continue)).assertExists()
    }

    @Test
    fun `without a default provider, Continue starts the sign-in and hands on whether the provider must be chosen`() = runAndroidComposeUiTest {
        ensureCalledOnceWithParam(true) { callback ->
            setScaffold(state = anOnBoardingState(mustChooseAccountProvider = true), onSignIn = callback)
            clickOn(CommonStrings.action_continue)
        }
    }

    @Test
    fun `with a default provider, the button names it and signs in to it`() = runAndroidComposeUiTest {
        val eventSink = EventsRecorder<OnBoardingEvent>()
        setScaffold(
            state = anOnBoardingState(defaultAccountProvider = AccountProvider.Generic("element.io"), eventSink = eventSink),
        )
        onNodeWithText(string(R.string.screen_onboarding_sign_in_to, "element.io")).performClick()
        eventSink.assertSingle(OnBoardingEvent.OnSignIn(AccountProvider.Generic("element.io")))
    }

    @Test
    fun `with a default provider, the button shows a spinner instead of its text while the sign-in starts`() = runAndroidComposeUiTest {
        setScaffold(
            state = anOnBoardingState(
                defaultAccountProvider = AccountProvider.Generic("element.io"),
                loginModeState = aLoginModeState(loginMode = AsyncData.Loading()),
            ),
        )
        onNodeWithText(string(R.string.screen_onboarding_sign_in_to, "element.io")).assertDoesNotExist()
    }

    @Test
    fun `create account is there when the server allows it, and calls its callback`() = runAndroidComposeUiTest {
        ensureCalledOnce { callback ->
            setScaffold(state = anOnBoardingState(canCreateAccount = true), onCreateAccount = callback)
            clickOn(R.string.screen_onboarding_sign_up)
        }
    }

    @Test
    fun `create account is not there when the server does not allow it`() = runAndroidComposeUiTest {
        setScaffold(state = anOnBoardingState(canCreateAccount = false))
        onNodeWithText(string(R.string.screen_onboarding_sign_up)).assertDoesNotExist()
    }

    @Test
    fun `the version line is the version, and tapping it emits the version click`() = runAndroidComposeUiTest {
        val eventSink = EventsRecorder<OnBoardingEvent>()
        setScaffold(state = anOnBoardingState(canReportBug = false, version = "1.2.3", eventSink = eventSink))
        onNodeWithText(string(R.string.screen_onboarding_app_version, "1.2.3")).performClick()
        eventSink.assertSingle(OnBoardingEvent.OnVersionClick)
    }

    @Test
    fun `when problems can be reported, the line says so and opens the report screen`() = runAndroidComposeUiTest {
        ensureCalledOnce { callback ->
            setScaffold(state = anOnBoardingState(canReportBug = true), onReportProblem = callback)
            clickOn(CommonStrings.common_report_a_problem)
        }
    }

    @Test
    fun `the developer settings and the close button are there only when asked for`() = runAndroidComposeUiTest {
        setScaffold(state = anOnBoardingState(showDeveloperSettings = false, showBackButton = false))
        onNodeWithContentDescription(string(CommonStrings.common_developer_options)).assertDoesNotExist()
        onNodeWithContentDescription(string(CommonStrings.action_cancel)).assertDoesNotExist()
    }

    @Test
    fun `the developer settings button calls its callback`() = runAndroidComposeUiTest {
        ensureCalledOnce { callback ->
            setScaffold(state = anOnBoardingState(showDeveloperSettings = true), onDeveloperSettingsClick = callback)
            onNodeWithContentDescription(string(CommonStrings.common_developer_options)).performClick()
        }
    }

    @Test
    fun `the close button calls its callback`() = runAndroidComposeUiTest {
        ensureCalledOnce { callback ->
            setScaffold(state = anOnBoardingState(showBackButton = true), onBackClick = callback)
            onNodeWithContentDescription(string(CommonStrings.action_cancel)).performClick()
        }
    }

    // One use of `activity!!` per function: a second one in the same test lambda does not compile (the member is not found).
    private fun AndroidComposeUiTest<ComponentActivity>.string(id: Int, vararg args: Any): String = activity!!.getString(id, *args)

    private fun AndroidComposeUiTest<ComponentActivity>.setScaffold(
        state: OnBoardingState,
        onBackClick: () -> Unit = EnsureNeverCalled(),
        onDeveloperSettingsClick: () -> Unit = EnsureNeverCalled(),
        onSignIn: (Boolean) -> Unit = EnsureNeverCalledWithParam(),
        onCreateAccount: () -> Unit = EnsureNeverCalled(),
        onReportProblem: () -> Unit = EnsureNeverCalled(),
    ) {
        setContent {
            StonechatWelcomeScaffold(
                state = state,
                loginView = {},
                onBackClick = onBackClick,
                onDeveloperSettingsClick = onDeveloperSettingsClick,
                onSignIn = onSignIn,
                onCreateAccount = onCreateAccount,
                onReportProblem = onReportProblem,
            )
        }
    }
}
