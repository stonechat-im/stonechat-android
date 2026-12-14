/*
 * Copyright (c) 2025 Element Creations Ltd.
 * Copyright 2022-2025 New Vector Ltd.
 *
 * SPDX-License-Identifier: AGPL-3.0-only OR LicenseRef-Element-Commercial.
 * Please see LICENSE files in the repository root for full details.
 */

package io.element.android.x

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import ca.gureet.stonechat.features.privacy.impl.PrivacyBindings
import ca.gureet.stonechat.features.privacy.impl.StonechatLockGuard
import ca.gureet.stonechat.features.privacy.impl.installStonechatPrivacy
import com.bumble.appyx.core.integrationpoint.NodeActivity
import com.bumble.appyx.core.plugin.NodeReadyObserver
import io.element.android.compound.colors.SemanticColorsLightDark
import io.element.android.compound.theme.ElementTheme
import io.element.android.features.lockscreen.api.LockScreenEntryPoint
import io.element.android.features.lockscreen.api.LockScreenLockState
import io.element.android.features.lockscreen.api.LockScreenService
import io.element.android.libraries.architecture.appyx.DebugNavStateNodeHost
import io.element.android.libraries.architecture.bindings
import io.element.android.libraries.core.log.logger.LoggerTag
import io.element.android.libraries.designsystem.theme.ElementThemeApp
import io.element.android.libraries.designsystem.utils.snackbar.LocalSnackbarDispatcher
import io.element.android.services.analytics.compose.LocalAnalyticsService
import io.element.android.x.di.AppBindings
import io.element.android.x.intent.SafeUriHandler
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import timber.log.Timber

private val loggerTag = LoggerTag("MainActivity")

class MainActivity : NodeActivity() {
    private lateinit var mainNode: MainNode
    private lateinit var appBindings: AppBindings

    override fun onCreate(savedInstanceState: Bundle?) {
        Timber.tag(loggerTag.value).d("onCreate, with savedInstanceState: ${savedInstanceState != null}")
        // STONECHAT (M13b): the splash screen stays up until the start-up lock is decided (installStonechatPrivacy below).
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        appBindings = bindings()
        val stonechatPrivacyGate = installStonechatPrivacy()
        splashScreen.setKeepOnScreenCondition(stonechatPrivacyGate::keepSplashOnScreen)
        setupLockManagement(appBindings.lockScreenService(), appBindings.lockScreenEntryPoint())
        enableEdgeToEdge()
        setContent {
            MainContent(appBindings)
        }

        val activity = this
        appBindings.appStartupHooks().forEach {
            lifecycleScope.launch {
                it.onAppStartup(activity)
            }
        }
    }

    @Composable
    private fun MainContent(appBindings: AppBindings) {
        val migrationState = appBindings.migrationEntryPoint().present()
        val colors by remember {
            appBindings.enterpriseService().semanticColorsFlow(sessionId = null)
        }.collectAsState(SemanticColorsLightDark.default)
        ElementThemeApp(
            appPreferencesStore = appBindings.preferencesStore(),
            featureFlagService = appBindings.featureFlagService(),
            compoundLight = colors.light,
            compoundDark = colors.dark,
            buildMeta = appBindings.buildMeta()
        ) {
            CompositionLocalProvider(
                LocalSnackbarDispatcher provides appBindings.snackbarDispatcher(),
                LocalUriHandler provides SafeUriHandler(this),
                LocalAnalyticsService provides appBindings.analyticsService(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ElementTheme.colors.bgCanvasDefault),
                ) {
                    // STONECHAT (M13b audit S1, Neon audit M13-2 and M13-4): while locked, and until the start-up lock check has decided, an
                    // opaque cover hides the app and takes its touches; the app under it has no semantics and no focus.
                    StonechatLockGuard(appBindings.lockScreenService()) {
                        if (migrationState.migrationAction.isSuccess()) {
                            MainNodeHost()
                        } else {
                            appBindings.migrationEntryPoint().Render(
                                state = migrationState,
                                modifier = Modifier,
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun MainNodeHost() {
        // TODO this is a temporary helper to capture the nav state in a more readable format for crash reports
        // Revert to `NodeHost` once this is fixed
        DebugNavStateNodeHost(integrationPoint = appyxV1IntegrationPoint) {
            MainNode(
                it,
                plugins = listOf(
                    object : NodeReadyObserver<MainNode> {
                        override fun init(node: MainNode) {
                            Timber.tag(loggerTag.value).d("onMainNodeInit")
                            mainNode = node
                            // STONECHAT (M13b Neon audit M13-5): not before the app is unlocked.
                            deliverIntent(intent)
                        }
                    },
                ),
                context = applicationContext
            )
        }
    }

    private fun setupLockManagement(
        lockScreenService: LockScreenService,
        lockScreenEntryPoint: LockScreenEntryPoint
    ) {
        // STONECHAT (M13b): Element's handleSecureFlag is replaced by the "Hide content in recent apps" switch (installStonechatPrivacy in onCreate).
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                launch {
                    lockScreenService.lockState.collect { state ->
                        if (state == LockScreenLockState.Locked) {
                            startActivity(lockScreenEntryPoint.pinUnlockIntent(this@MainActivity))
                        }
                    }
                }
                // STONECHAT (M13b Neon audit M13-5): an intent that came while the app was locked is handled once it is unlocked.
                launch {
                    lockScreenService.lockState
                        .combine(bindings<PrivacyBindings>().stonechatAutoLock().isStartupLockDecided) { state, decided ->
                            state != LockScreenLockState.Locked && decided
                        }
                        .collect { open ->
                            if (open && ::mainNode.isInitialized) {
                                pendingIntent?.let {
                                    pendingIntent = null
                                    mainNode.handleIntent(it)
                                }
                            }
                        }
                }
            }
        }
    }

    /**
     * Called when:
     * - the launcher icon is clicked (if the app is already running);
     * - a notification is clicked.
     * - a deep link have been clicked
     * - the app is going to background (<- this is strange)
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        Timber.tag(loggerTag.value).d("onNewIntent")
        // If the mainNode is not init yet, keep the intent for later.
        // It can happen when the activity is killed by the system. The methods are called in this order :
        // onCreate(savedInstanceState=true) -> onNewIntent -> onResume -> onMainNodeInit
        if (::mainNode.isInitialized) {
            // STONECHAT (M13b Neon audit M13-5): not before the app is unlocked.
            deliverIntent(intent)
        } else {
            setIntent(intent)
        }
    }

    // STONECHAT (M13b Neon audit M13-5): the latest intent that came while the app was locked (a notification tap, a link, a share).
    // Handling it switches account and opens the room, so it waits for the PIN.
    private var pendingIntent: Intent? = null

    private fun isLockedOrUndecided(): Boolean =
        appBindings.lockScreenService().lockState.value == LockScreenLockState.Locked ||
            !bindings<PrivacyBindings>().stonechatAutoLock().isStartupLockDecided.value

    private fun deliverIntent(intent: Intent) {
        if (isLockedOrUndecided()) {
            Timber.tag(loggerTag.value).d("An intent waits for the unlock")
            pendingIntent = intent
        } else {
            mainNode.handleIntent(intent)
        }
    }

    override fun onPause() {
        super.onPause()
        Timber.tag(loggerTag.value).d("onPause")
    }

    override fun onResume() {
        super.onResume()
        Timber.tag(loggerTag.value).d("onResume")
    }

    override fun onDestroy() {
        super.onDestroy()
        Timber.tag(loggerTag.value).d("onDestroy")
    }
}
