/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.preferences

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.core.meta.BuildMeta
import io.element.android.libraries.core.meta.BuildType
import io.element.android.libraries.preferences.api.store.NotificationSound
import io.element.android.libraries.preferences.impl.store.DefaultAppPreferencesStore
import io.element.android.libraries.preferences.test.FakePreferenceDataStoreFactory
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertThrows
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException
import kotlin.time.Duration.Companion.seconds

/** The two changes that meet right after the first sign-in, on one thread that stands for the main thread. */
class EditInBackgroundTest {
    private val mainThread = Executors.newSingleThreadExecutor()

    @After
    fun tearDown() {
        mainThread.shutdownNow()
    }

    /** Asks for [first] on the main thread, then blocks that thread until [second] is done. Fails when either takes longer than [seconds]. */
    private fun changeThenBlockOnAnother(seconds: Long, first: suspend () -> Unit, second: suspend () -> Unit) {
        // Both are in the thread's queue before it starts on them, so nothing can come in between.
        val bothAreQueued = CountDownLatch(1)
        mainThread.execute { bothAreQueued.await() }
        val change = CoroutineScope(mainThread.asCoroutineDispatcher()).async { first() }
        val blocking = mainThread.submit { runBlocking { second() } }
        bothAreQueued.countDown()
        blocking.get(seconds, TimeUnit.SECONDS)
        runBlocking { withTimeout(seconds.seconds) { change.await() } }
    }

    @Test
    fun `the server's name is saved while the notification channels block the main thread`() {
        val store = DefaultAppPreferencesStore(aBuildMeta(), FakePreferenceDataStoreFactory())
        changeThenBlockOnAnother(
            seconds = 30,
            first = { store.addHomeserverToHistory("https://example.org") },
            second = { store.setMessageSoundAndIncrementVersion(NotificationSound.ElementDefault, title = null) },
        )
        runBlocking {
            assertThat(store.getHomeserverHistoryFlow().first()).containsExactly("https://example.org")
            assertThat(store.getNotificationSoundChannelConfig().messageSoundVersion).isEqualTo(1)
        }
    }

    /** When this fails, DataStore has changed and [editInBackground] can go. */
    @Test
    fun `with DataStore's own edit the two wait for each other for ever`() {
        val store = FakePreferenceDataStoreFactory().create("test")
        val key = stringPreferencesKey("key")
        assertThrows(TimeoutException::class.java) {
            changeThenBlockOnAnother(
                seconds = 3,
                first = { store.edit { it[key] = "first" } },
                second = { store.edit { it[key] = "second" } },
            )
        }
    }
}

private fun aBuildMeta() = BuildMeta(
    buildType = BuildType.DEBUG,
    isDebuggable = true,
    applicationName = "Stonechat",
    productionApplicationName = "Stonechat",
    desktopApplicationName = "Stonechat",
    applicationId = "ca.gureet.stonechat",
    isEnterpriseBuild = false,
    lowPrivacyLoggingEnabled = false,
    versionName = "1.0.0",
    versionCode = 1,
    gitRevision = "test",
    gitBranchName = "test",
    flavorDescription = "test",
    flavorShortDescription = "test",
)
