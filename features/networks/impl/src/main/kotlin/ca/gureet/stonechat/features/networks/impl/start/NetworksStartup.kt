/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.networks.impl.start

import ca.gureet.stonechat.features.networks.api.BridgeRegistry
import ca.gureet.stonechat.features.networks.api.RefreshResult
import ca.gureet.stonechat.features.networks.impl.registry.LeftRoomMemory
import io.element.android.libraries.matrix.api.core.RoomId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import timber.log.Timber
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.EmptyCoroutineContext

private const val TAG = "StonechatBridges"

internal data class StartupConfig(
    /** Pauses before each retry while a refresh says another one may help. The list's length caps the retries. */
    val retryDelaysMs: List<Long> = listOf(2_000, 4_000, 8_000, 15_000, 30_000, 60_000),
    /** New bridge chats are looked at once the bridges' rooms have been quiet for this long. */
    val newChatsDebounceMs: Long = 3_000,
    /** While the app is in the foreground, the bridges are asked again when the last time is this long ago. */
    val askAgainAfterMs: Long = 5 * 60_000,
)

/**
 * What [ca.gureet.stonechat.features.networks.api.NetworksSessionStarter] does, without DI so it can be tested.
 *
 * - Records every room the user leaves or declines in this app ([leftRoomEvents]) in [leftRooms], first, so that the
 *   registry never joins it again.
 * - Refreshes the registry at once, then again with growing pauses while the result says it may help.
 * - When the rooms of the bridges' spaces change (a bridge made a new chat and invited the user), runs a
 *   membership-only pass, with the same retries.
 * - While the app is in the foreground, asks the bridges again now and then: a network may have signed the user out, or a
 *   bridge that was down may be back (audit A02, findings 1 and 3).
 * - [requestRefresh] runs a full refresh with retries.
 *
 * Nothing here throws: a failing registry call is logged and the loop carries on.
 */
@OptIn(FlowPreview::class)
internal class NetworksStartup(
    private val registry: BridgeRegistry,
    private val leftRooms: LeftRoomMemory,
    private val leftRoomEvents: Flow<RoomId>,
    private val isInForeground: Flow<Boolean>,
    private val scope: CoroutineScope,
    /** A clock that also runs while the phone sleeps. */
    private val nowMs: () -> Long,
    private val workContext: CoroutineContext = EmptyCoroutineContext,
    private val config: StartupConfig = StartupConfig(),
) {
    private val started = AtomicBoolean(false)
    private val refreshRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** When the bridges were last asked, by [nowMs]. */
    @Volatile
    private var lastAskedAtMs = 0L

    /** The last result whose retries ran out: what is left then does not clear by asking again soon. */
    @Volatile
    private var leftForLater: RefreshResult? = null

    fun start() {
        if (!started.compareAndSet(false, true)) return
        lastAskedAtMs = nowMs()
        scope.launch(workContext) {
            leftRoomEvents.collect { roomId ->
                try {
                    leftRooms.rememberLeft(listOf(roomId))
                } catch (e: CancellationException) {
                    throw e
                } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
                    Timber.tag(TAG).e("could not remember a left room: ${e.javaClass.simpleName}")
                }
            }
        }
        scope.launch(workContext) {
            // Subscribed before the first refresh, so a request made while it runs is not lost. A request cancels the
            // retries in progress and starts again.
            refreshRequests
                .onSubscription { emit(Unit) }
                .collectLatest { refreshWithRetries(full = true) }
        }
        scope.launch(workContext) {
            registry.bridgeRoomIds
                .drop(1)
                .debounce(config.newChatsDebounceMs)
                .collectLatest { refreshWithRetries(full = false) }
        }
        scope.launch(workContext) {
            isInForeground.collectLatest { inForeground ->
                while (inForeground) {
                    val wait = lastAskedAtMs + config.askAgainAfterMs - nowMs()
                    if (wait > 0) delay(wait) else refreshWithRetries(full = true, unlessStill = leftForLater)
                }
            }
        }
    }

    fun requestRefresh() {
        if (!started.get()) {
            start()
        } else {
            refreshRequests.tryEmit(Unit)
        }
    }

    // Loops may overlap (a request while new chats arrive). The registry runs one call at a time, and a membership pass
    // with nothing to do is cheap, so that is harmless.
    // [unlessStill]: no retries when the first answer is this one, because they ran out on it before.
    private suspend fun refreshWithRetries(full: Boolean, unlessStill: RefreshResult? = null) {
        var result = callRegistry(full) ?: return
        if (result == unlessStill) return
        for (pause in config.retryDelaysMs) {
            if (!result.needsAnotherRefresh || result.cancelled) return
            delay(pause)
            result = callRegistry(full = result.needsFullRefresh) ?: return
        }
        if (result.needsAnotherRefresh) {
            Timber.tag(TAG).i("bridge work left for later: ${result.summary()}")
            leftForLater = result
        }
    }

    private suspend fun callRegistry(full: Boolean): RefreshResult? = try {
        if (full) lastAskedAtMs = nowMs()
        (if (full) registry.refresh() else registry.refreshMemberships()).also {
            Timber.tag(TAG).d("${if (full) "refresh" else "membership pass"}: ${it.summary()}")
        }
    } catch (e: CancellationException) {
        throw e
    } catch (@Suppress("TooGenericExceptionCaught") e: Exception) {
        Timber.tag(TAG).e("refresh failed: ${e.javaClass.simpleName}")
        null
    }
}

/** Counts only: no names, IDs or URLs. */
private fun RefreshResult.summary() = "discovery=$discovery bridges=$reachableBridgeCount/$bridgeCount spacesJoined=$spacesJoined " +
    "spacesPending=$spacesPending accepted=$invitesAccepted remaining=$invitesRemaining loginsWithoutSpace=$loginsWithoutSpace " +
    "chatsWaitingForInvite=$chatsWaitingForInvite bridgesNotAnswered=$bridgesNotAnswered"
