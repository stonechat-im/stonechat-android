/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import com.google.common.truth.Truth.assertThat
import org.junit.Test

/**
 * Records what the scope asks of the web view's data, in order. A wipe finishes only when [finishWipe] is called.
 * [undeletable] profiles behave as Chromium does with a profile this process has loaded: the delete is refused.
 */
private class FakeWebSessionStore(
    private val names: List<String> = emptyList(),
    private val undeletable: Set<String> = emptySet(),
    /** Making a profile throws, as `ProfileStore` can. */
    private val createFails: Boolean = false,
) : WebSessionStore {
    val calls = mutableListOf<String>()
    private val pendingWipes = mutableListOf<(Boolean) -> Unit>()

    override fun profileNames(): List<String> = names.also { calls += "list" }

    override fun deleteProfile(name: String): Boolean {
        calls += "delete $name"
        return name !in undeletable
    }

    override fun createProfile(name: String) {
        calls += "create $name"
        if (createFails) throw IllegalStateException("no profile")
    }

    override fun wipeProfile(profileName: String?, done: (Boolean) -> Unit) {
        calls += "wipe ${profileName ?: "default"}"
        pendingWipes += done
    }

    fun finishWipe(ok: Boolean = true) {
        val waiting = pendingWipes.toList()
        pendingWipes.clear()
        waiting.forEach { it(ok) }
    }

    /** Finishes only the wipe at [index] among those still waiting (0 is the oldest): the wipes of two sign-ins finish apart. */
    fun finishWipeAt(index: Int, ok: Boolean = true) {
        pendingWipes.removeAt(index)(ok)
    }
}

class WebSessionScopeTest {
    private val fixed = WebSessionScope.PROFILE_NAME
    private val old = "${WebSessionScope.OLD_PROFILE_PREFIX}1b2c"

    /** A scope with a tracker of its own, so no test is held up by another's closing wipe. The app shares one. */
    private fun aScope(store: WebSessionStore, useProfile: Boolean, closing: ClosingWipes = ClosingWipes()) =
        WebSessionScope(store, useProfile, closing)

    @Test
    fun `without profiles, the page waits for the wipe before it loads, and close wipes again`() {
        val store = FakeWebSessionStore()
        val scope = aScope(store, useProfile = false)
        val ready = mutableListOf<String?>()
        scope.open(onReady = { ready += it })
        assertThat(store.calls).containsExactly("wipe default")
        assertThat(ready).isEmpty()
        store.finishWipe()
        assertThat(ready).containsExactly(null)
        scope.close()
        assertThat(store.calls).containsExactly("wipe default", "wipe default").inOrder()
    }

    @Test
    fun `with profiles, every sign-in uses the one profile, wiped before the page loads and again on close (Neon 2, S5)`() {
        val store = FakeWebSessionStore(names = listOf("Default", fixed, "other-app-profile"))
        val scope = aScope(store, useProfile = true)
        val ready = mutableListOf<String?>()
        scope.open(onReady = { ready += it })
        // S5: the delete is tried first (it works while this process has not loaded the profile), then the profile is made
        // and wiped; nothing else is deleted.
        assertThat(store.calls).containsExactly("list", "delete $fixed", "create $fixed", "wipe $fixed").inOrder()
        assertThat(ready).isEmpty()
        store.finishWipe()
        assertThat(ready).containsExactly(fixed)
        assertThat(scope.profileName).isEqualTo(fixed)
        scope.close()
        assertThat(store.calls.last()).isEqualTo("wipe $fixed")
        assertThat(scope.profileName).isNull()
        assertThat(store.calls.filter { it.startsWith("delete") }).containsExactly("delete $fixed")
        assertThat(store.calls).doesNotContain("wipe default")
    }

    @Test
    fun `a profile Chromium will not delete (loaded in this process) is simply wiped, and the page still loads (S5)`() {
        val store = FakeWebSessionStore(names = listOf(fixed), undeletable = setOf(fixed))
        val scope = aScope(store, useProfile = true)
        var ready = false
        scope.open(onReady = { ready = true })
        // The refused delete changes nothing: the profile is made (loaded) and wiped as before.
        assertThat(store.calls).containsExactly("list", "delete $fixed", "create $fixed", "wipe $fixed").inOrder()
        store.finishWipe()
        assertThat(ready).isTrue()
    }

    @Test
    fun `without profiles nothing is deleted (S5 has no web view API for the default profile)`() {
        val store = FakeWebSessionStore()
        aScope(store, useProfile = false).open(onReady = {})
        assertThat(store.calls).containsExactly("wipe default")
    }

    @Test
    fun `profiles earlier builds left are deleted, or wiped when Chromium refuses, and nothing else is touched`() {
        val gone = "${WebSessionScope.OLD_PROFILE_PREFIX}gone"
        val store = FakeWebSessionStore(names = listOf("Default", old, gone, "stonechat-other", fixed), undeletable = setOf(old))
        aScope(store, useProfile = true).open(onReady = {})
        assertThat(store.calls).containsExactly(
            "list",
            "delete $old",
            "wipe $old",
            "delete $gone",
            "delete $fixed",
            "create $fixed",
            "wipe $fixed",
        ).inOrder()
    }

    @Test
    fun `a wipe that fails before the page loads stops the page from loading`() {
        for (useProfile in listOf(true, false)) {
            val store = FakeWebSessionStore()
            val scope = aScope(store, useProfile = useProfile)
            var loaded = false
            var failed = false
            scope.open(onReady = { loaded = true }, onFailed = { failed = true })
            store.finishWipe(ok = false)
            assertThat(loaded).isFalse()
            assertThat(failed).isTrue()
            // Closing still wipes.
            scope.close()
            assertThat(store.calls.last()).startsWith("wipe")
        }
    }

    @Test
    fun `every exit path closes once, whatever closes it first`() {
        for (useProfile in listOf(true, false)) {
            val store = FakeWebSessionStore()
            val scope = aScope(store, useProfile = useProfile)
            scope.open(onReady = {})
            store.finishWipe()
            // Success, then the screen leaving, then the step's clean-up: only the first does anything.
            scope.close()
            scope.close()
            scope.close()
            assertThat(scope.isClosed).isTrue()
            assertThat(store.calls.count { it.startsWith("wipe") }).isEqualTo(2)
        }
    }

    @Test
    fun `a close before the wipe has finished stops the page from loading, and still wipes`() {
        val store = FakeWebSessionStore()
        val scope = aScope(store, useProfile = false)
        var loaded = false
        var failed = false
        scope.open(onReady = { loaded = true }, onFailed = { failed = true })
        scope.close()
        store.finishWipe()
        assertThat(loaded).isFalse()
        assertThat(failed).isFalse()
        assertThat(store.calls).containsExactly("wipe default", "wipe default")
    }

    @Test
    fun `a scope never opened touches nothing on close, and cannot be opened twice`() {
        val store = FakeWebSessionStore()
        aScope(store, useProfile = false).close()
        assertThat(store.calls).isEmpty()

        val scope = aScope(store, useProfile = true)
        var readyCount = 0
        scope.open(onReady = { readyCount++ })
        scope.open(onReady = { readyCount++ })
        store.finishWipe()
        assertThat(readyCount).isEqualTo(1)
        assertThat(store.calls.count { it.startsWith("create") }).isEqualTo(1)
    }

    @Test
    fun `a second step's page waits for the first step's closing wipe, which Compose asks for after the new step opens (S4)`() {
        val store = FakeWebSessionStore()
        val closing = ClosingWipes()
        val first = aScope(store, useProfile = false, closing = closing)
        first.open(onReady = {})
        store.finishWipe()

        // Compose makes the second step's web view (open) before it disposes the first's (close).
        val second = aScope(store, useProfile = false, closing = closing)
        var secondReady = 0
        second.open(onReady = { secondReady++ })
        first.close()
        assertThat(store.calls.count { it.startsWith("wipe") }).isEqualTo(3)

        // The second step's own wipe finishes first: its page must still wait for the first step's closing wipe.
        store.finishWipeAt(0)
        assertThat(secondReady).isEqualTo(0)
        store.finishWipeAt(0)
        assertThat(secondReady).isEqualTo(1)
    }

    @Test
    fun `a step that opens while a closing wipe runs does nothing to the data until it has finished (S4, Neon 6)`() {
        val store = FakeWebSessionStore()
        val closing = ClosingWipes()
        val first = aScope(store, useProfile = true, closing = closing)
        first.open(onReady = {})
        store.finishWipe()
        first.close()
        val callsBefore = store.calls.size

        val second = aScope(store, useProfile = true, closing = closing)
        var secondReady = 0
        second.open(onReady = { secondReady++ })
        // Neon 6: not even a delete, a create or a wipe is made while the first step's wipe is in flight.
        assertThat(store.calls).hasSize(callsBefore)
        // The closing wipe answers: now the second step makes its profile and wipes it, and only then is the page ready.
        store.finishWipe()
        assertThat(store.calls.drop(callsBefore)).containsExactly("list", "delete $fixed", "create $fixed", "wipe $fixed").inOrder()
        assertThat(secondReady).isEqualTo(0)
        store.finishWipe()
        assertThat(secondReady).isEqualTo(1)
    }

    @Test
    fun `a closing wipe that failed still lets the next page load (S4)`() {
        val store = FakeWebSessionStore()
        val closing = ClosingWipes()
        val first = aScope(store, useProfile = false, closing = closing)
        first.open(onReady = {})
        store.finishWipe()
        first.close()

        val second = aScope(store, useProfile = false, closing = closing)
        var secondReady = 0
        second.open(onReady = { secondReady++ })
        store.finishWipe(ok = false)
        assertThat(secondReady).isEqualTo(0)
        store.finishWipe()
        assertThat(secondReady).isEqualTo(1)
    }

    @Test
    fun `a step closed while it waits for a wipe touches nothing and never loads (S4)`() {
        val store = FakeWebSessionStore()
        val closing = ClosingWipes()
        val first = aScope(store, useProfile = false, closing = closing)
        first.open(onReady = {})
        store.finishWipe()
        first.close()

        val second = aScope(store, useProfile = false, closing = closing)
        var secondReady = 0
        second.open(onReady = { secondReady++ })
        // The person leaves: the second step closes too, before it began. It has nothing to wipe.
        second.close()
        store.finishWipe()
        assertThat(secondReady).isEqualTo(0)
        assertThat(second.isClosed).isTrue()
        // The first step's open and close, nothing from the second.
        assertThat(store.calls.count { it.startsWith("wipe") }).isEqualTo(2)
    }

    @Test
    fun `an opening wipe that is still running holds back the next step, even after its own step closed (Neon 6)`() {
        val store = FakeWebSessionStore()
        val closing = ClosingWipes()
        val first = aScope(store, useProfile = true, closing = closing)
        first.open(onReady = {})
        // The first step closes while its opening wipe has not answered: that wipe and the closing one are both running.
        first.close()
        val second = aScope(store, useProfile = true, closing = closing)
        var secondReady = 0
        second.open(onReady = { secondReady++ })
        assertThat(store.calls.count { it.startsWith("wipe") }).isEqualTo(2)

        // The opening wipe answers; the closing one has not: the second step still waits.
        store.finishWipeAt(0)
        assertThat(store.calls.count { it.startsWith("wipe") }).isEqualTo(2)
        // The closing wipe answers: the second step begins its own wipe, and its page is ready only after it.
        store.finishWipeAt(0)
        assertThat(store.calls.count { it.startsWith("wipe") }).isEqualTo(3)
        assertThat(secondReady).isEqualTo(0)
        store.finishWipe()
        assertThat(secondReady).isEqualTo(1)
    }

    @Test
    fun `if the profile cannot be made, close never wipes the default profile (Neon 2)`() {
        val store = FakeWebSessionStore(createFails = true)
        val scope = aScope(store, useProfile = true)
        val thrown = runCatching { scope.open(onReady = {}) }.exceptionOrNull()
        assertThat(thrown).isInstanceOf(IllegalStateException::class.java)
        scope.close()
        assertThat(store.calls.filter { it.startsWith("wipe") }).isEmpty()
        assertThat(scope.isClosed).isTrue()
    }

    @Test
    fun `a profile that cannot be made when a step's turn comes fails that step without throwing (Neon 6)`() {
        val broken = FakeWebSessionStore(createFails = true)
        val closing = ClosingWipes()
        val first = aScope(broken, useProfile = false, closing = closing)
        first.open(onReady = {})
        broken.finishWipe()
        first.close()

        val second = aScope(broken, useProfile = true, closing = closing)
        var failed = 0
        second.open(onReady = {}, onFailed = { failed++ })
        // The first step's closing wipe answers, the second step's turn comes, and making its profile throws.
        broken.finishWipe()
        assertThat(failed).isEqualTo(1)
        second.close()
        assertThat(broken.calls.count { it.startsWith("wipe") }).isEqualTo(2)
    }

    @Test
    fun `with no closing wipe in flight the page loads as soon as its own wipe has finished`() {
        val store = FakeWebSessionStore()
        val closing = ClosingWipes()
        var ready = 0
        aScope(store, useProfile = false, closing = closing).open(onReady = { ready++ })
        store.finishWipe()
        assertThat(ready).isEqualTo(1)
    }
}
