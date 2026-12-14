/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.login.web

import timber.log.Timber

private const val TAG = "StonechatWebLogin"

/**
 * M15: the web view data a sign-in can leave behind, and how to remove it (brief, decision 5 and Part 6). The Android
 * version is [AndroidWebSessionStore]; tests use a fake. Main thread only.
 */
internal interface WebSessionStore {
    /** The names of every web view profile the app has, loaded or not. */
    fun profileNames(): List<String>

    /**
     * Deletes the profile [name] and everything it holds. False when it could not: Chromium refuses to delete a profile
     * that this process has loaded (M15 audit, Neon 2), or one a web view still uses. Never throws.
     */
    fun deleteProfile(name: String): Boolean

    /** Makes the profile [name], or loads it if it exists. */
    fun createProfile(name: String)

    /**
     * Wipes what web pages stored in the profile [profileName] (null: the default profile, which every other web view of
     * the app shares): cookies, web storage, service workers, Cache Storage and the network cache, and geolocation
     * permissions; for the default profile also saved HTTP auth and form data. Calls [done] on the main thread once
     * the cookies are gone and written to disk, with false when the wipe failed. Always calls it, once: a wipe that
     * does not answer in time counts as failed (M15 audit S4). Never throws.
     */
    fun wipeProfile(profileName: String?, done: (Boolean) -> Unit)
}

/**
 * M15 audit S4 and Neon 6: the wipes of the shared web view data that have not finished, shared by every [WebSessionScope]
 * of the process. Opening wipes and closing wipes both count.
 *
 * When one web step is followed directly by another, Compose makes the new step's web view (which calls [WebSessionScope.open])
 * before it disposes the old one (which calls [WebSessionScope.close]). Both wipe the same profile, and a wipe is a chain
 * (browsing data, then cookies), so the old step's last link could run after the new step had set its initial cookies and
 * started to load. So:
 * - a step's profile calls and its own wipe wait until no wipe is in flight ([whenIdle], Neon 6): they are one after the
 *   other, never side by side;
 * - a step's page waits until no wipe is in flight once its own wipe has finished (S4), which covers a closing wipe that is
 *   asked for after the new step opened.
 *
 * Main thread only.
 */
internal class ClosingWipes {
    private var inFlight = 0
    private val waiting = mutableListOf<() -> Unit>()

    /** A wipe (opening or closing) has been asked for. */
    fun started() {
        inFlight++
    }

    /** A wipe has answered (done or failed). Runs the waiting actions once the last one has. */
    fun finished() {
        if (inFlight > 0) inFlight--
        if (inFlight > 0) return
        val ready = waiting.toList()
        waiting.clear()
        ready.forEach { it() }
    }

    /** Runs [action] now when no wipe is in flight, otherwise when the last one has answered. */
    fun whenIdle(action: () -> Unit) {
        if (inFlight == 0) action() else waiting += action
    }

    companion object {
        /** The one every sign-in of the app uses. */
        val shared = ClosingWipes()
    }
}

/**
 * M15: one sign-in's web view data, from before the page loads until the screen has gone (brief, Part 6).
 *
 * - With profiles ([useProfile], the web view's `MULTI_PROFILE`), M15 audit (Neon 2): every sign-in uses the one
 *   profile [PROFILE_NAME]. Chromium will not delete a profile this process has loaded, so after the first sign-in of a
 *   process the profile is wiped, not deleted: [open] wipes it and waits for the wipe before the page may load, and
 *   [close] wipes it again. M15 audit S5: before it makes the profile, [open] tries to delete it, which works while this
 *   process has not loaded it, so the first sign-in after each app start begins with a new profile (and with no service
 *   workers or Cache Storage that a killed run left, which the wipe cannot remove on web views before 133).
 *   [open] also deletes the randomly named profiles (`stonechat-login-…`) that earlier builds made; one that cannot be
 *   deleted is wiped instead.
 * - Without: [open] wipes the default profile and waits for the wipe (so a run the app never closed, because Android
 *   stopped it, is wiped here); [close] wipes it again. No web view API removes service workers or Cache Storage there.
 *
 * A wipe that fails before the page loads stops the page from loading ([open]'s `onFailed`). The page also waits for
 * the closing wipes of earlier steps ([ClosingWipes], M15 audit S4). [close] is called on every way out (done, stopped,
 * failed, a new step); only the first call does anything. A close before [open] is ready stops the page from ever
 * loading. Main thread only.
 */
internal class WebSessionScope(
    private val store: WebSessionStore,
    private val useProfile: Boolean,
    private val closing: ClosingWipes,
) {
    private enum class Phase { NEW, OPENING, OPEN, CLOSED }

    private var phase = Phase.NEW

    /** True once this scope has touched the web view data (made the profile, or asked for its wipe). */
    private var begun = false

    /** The profile in use, while there is one. */
    var profileName: String? = null
        private set

    val isClosed: Boolean get() = phase == Phase.CLOSED

    /**
     * Gets the data ready. [onReady] gets the profile's name (null: the default profile) once the wipe has finished and no
     * other wipe is still running, or [onFailed] is called when it failed (or the profile could not be made). Neither is
     * called once [close] has come.
     *
     * M15 audit (Neon 6): the profile calls and the wipe wait until no wipe of an earlier step is in flight, so two
     * steps' wipes of the one profile never overlap. [onFailed] also stands for an exception the profile calls throw
     * when they run later, from another step's wipe answering; when they run now, they throw to the caller as before.
     */
    fun open(onReady: (profileName: String?) -> Unit, onFailed: () -> Unit = {}) {
        if (phase != Phase.NEW) return
        phase = Phase.OPENING
        var runNow = true
        closing.whenIdle {
            if (phase != Phase.OPENING) return@whenIdle
            if (runNow) {
                begin(onReady, onFailed)
            } else {
                try {
                    begin(onReady, onFailed)
                } catch (@Suppress("TooGenericExceptionCaught") e: RuntimeException) {
                    Timber.tag(TAG).w("web session could not be opened: ${e.javaClass.simpleName}")
                    onFailed()
                }
            }
        }
        runNow = false
    }

    private fun begin(onReady: (profileName: String?) -> Unit, onFailed: () -> Unit) {
        begun = true
        val name = if (useProfile) {
            store.profileNames().filter { it.startsWith(OLD_PROFILE_PREFIX) }.forEach { old ->
                if (!store.deleteProfile(old)) store.wipeProfile(old) {}
            }
            // M15 audit S5: works while this process has not loaded the profile (the first sign-in after each start);
            // later ones are refused, and the wipe below clears the profile as before.
            store.deleteProfile(PROFILE_NAME)
            store.createProfile(PROFILE_NAME)
            PROFILE_NAME
        } else {
            null
        }
        profileName = name
        closing.started()
        store.wipeProfile(name) { ok ->
            closing.finished()
            if (phase != Phase.OPENING) return@wipeProfile
            if (ok) {
                // M15 audit S4: an earlier step's closing wipe may still be running on the same data.
                closing.whenIdle {
                    if (phase == Phase.OPENING) {
                        phase = Phase.OPEN
                        onReady(name)
                    }
                }
            } else {
                onFailed()
            }
        }
    }

    /** Removes everything the sign-in left. Call after the web view is destroyed. */
    fun close() {
        if (phase == Phase.CLOSED) return
        phase = Phase.CLOSED
        // Never began (never opened, or still waiting for an earlier wipe): it touched nothing, so there is nothing to wipe.
        if (!begun) return
        val name = profileName
        profileName = null
        // M15 audit (Neon 2): with profiles, no name means the profile was never made (making it threw). The default profile
        // is every other web view's: it is never wiped then.
        if (useProfile && name == null) return
        closing.started()
        store.wipeProfile(name) { closing.finished() }
    }

    companion object {
        /** M15 audit (Neon 2): the one profile every sign-in uses when the web view has profiles. */
        const val PROFILE_NAME = "stonechat-login"

        /** Earlier builds made a profile per sign-in, named with this prefix and a random part. They are deleted. */
        const val OLD_PROFILE_PREFIX = "stonechat-login-"
    }
}
