/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.firstrun

import ca.gureet.stonechat.features.networks.impl.persist.SmallJsonFile
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class FirstRunStoreTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    private val file get() = File(temporaryFolder.root, FIRST_RUN_FILE_NAME)

    private fun TestScope.aStore() = FirstRunStore(
        SmallJsonFile(file, FirstRunFileDto.serializer(), StandardTestDispatcher(testScheduler), maxBytes = 1024)
    )

    @Test
    fun `a new session has not shown the grid`() = runTest {
        assertThat(aStore().hasShown()).isFalse()
    }

    @Test
    fun `once marked, the grid stays shown across restarts`() = runTest {
        aStore().markShown()
        assertThat(aStore().hasShown()).isTrue()
    }

    @Test
    fun `a broken file reads as not shown, and marking mends it`() = runTest {
        file.writeText("{ not json")
        assertThat(aStore().hasShown()).isFalse()
        aStore().markShown()
        assertThat(aStore().hasShown()).isTrue()
    }

    @Test
    fun `A01-11 - a mark that cannot be written still holds in this process, not after a restart`() = runTest {
        // A file cannot have a file as its folder: every write fails and is swallowed.
        val blocker = temporaryFolder.newFile("blocker")
        fun TestScope.storeAt(path: File) = FirstRunStore(
            SmallJsonFile(path, FirstRunFileDto.serializer(), StandardTestDispatcher(testScheduler), maxBytes = 1024)
        )
        val unwritable = File(blocker, FIRST_RUN_FILE_NAME)
        val store = storeAt(unwritable)
        store.markShown()
        assertThat(store.hasShown()).isTrue()
        assertThat(storeAt(unwritable).hasShown()).isFalse()
    }

    @Test
    fun `a file that says not shown reads as not shown`() = runTest {
        file.writeText("""{"shown":false}""")
        assertThat(aStore().hasShown()).isFalse()
    }
}
