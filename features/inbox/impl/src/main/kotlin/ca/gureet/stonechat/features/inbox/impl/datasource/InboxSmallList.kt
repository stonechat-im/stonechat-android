/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.datasource

import ca.gureet.stonechat.features.inbox.impl.model.InboxRow
import ca.gureet.stonechat.features.networks.api.BridgeRegistry
import ca.gureet.stonechat.features.networks.api.RoomOrigins
import io.element.android.libraries.androidutils.system.DateTimeObserver
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.matrix.api.notificationsettings.NotificationSettingsService
import io.element.android.libraries.matrix.api.roomlist.DynamicRoomList
import io.element.android.libraries.matrix.api.roomlist.RoomList
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

// The same pause as the main list's (InboxDataSource): a change of notification settings rebuilds the rows once it has settled.
private val NOTIFICATION_SETTINGS_DEBOUNCE = 500.milliseconds

/**
 * Audit A01-3: whether a list of [size] rooms, which filled whole pages, should ask for the next page. [askedAt] is the size
 * at which the last page was asked for (0 before the first). The SDK adds pages of its own on every filter change, and a list
 * of exactly one, two or more whole pages stays that size after every sync: without [askedAt] each update asked again.
 */
internal fun shouldLoadMore(size: Int, askedAt: Int, pageSize: Int, maxRows: Int): Boolean =
    size > askedAt && size > 0 && size % pageSize == 0 && size < maxRows

/**
 * M8a: a small room list of its own beside the main one (the favourites grid, the Requests screen). Its rows are built
 * by the same [InboxRowFactory] and pass the same [InboxHideRules] (hidden bridge rooms, badges) as the main list's.
 *
 * Rows are built again on every change: these lists hold a few rows, so the main list's row cache is not worth copying.
 * [keep] checks each row again on the device, because the SDK can send a first page before the list's filter is set
 * (the filter is applied when the list's controller is created, see `RustDynamicRoomList.onControllerCreated`).
 *
 * Audit A01-4: like the main list, the rows are built again when notification settings change (a muted chat's icon and
 * unread dot) and when the date or time zone changes (the time texts), for as long as [launchIn]'s scope is active.
 *
 * @param pageAll load page after page until the list stops filling them, up to [maxRows] (the Requests screen shows every
 *   invite and its row shows their count). Off for a list that shows its first page only.
 */
internal class InboxSmallList(
    roomListService: RoomListService,
    private val pageSize: Int,
    private val maxRows: Int,
    private val pageAll: Boolean,
    private val keep: (InboxRow) -> Boolean,
    private val rowFactory: InboxRowFactory,
    private val dispatchers: CoroutineDispatchers,
    sessionCoroutineScope: CoroutineScope,
    private val roomOrigins: RoomOrigins,
    private val bridgeRegistry: BridgeRegistry,
    private val notificationSettingsService: NotificationSettingsService,
    private val dateTimeObserver: DateTimeObserver,
) {
    private val roomList: DynamicRoomList = roomListService.createRoomList(
        pageSize = pageSize,
        source = RoomList.Source.All,
        coroutineScope = sessionCoroutineScope,
    )
    private val rowsFlow = MutableSharedFlow<ImmutableList<InboxRow>>(replay = 1)

    /** The rows to show, in the SDK's order (most recent activity first). Replays the latest list. */
    val rows: Flow<ImmutableList<InboxRow>> = rowsFlow

    // The size at which the next page was last asked for (audit A01-3). Reset with the filter, which starts the list again.
    @Volatile
    private var loadMoreAskedAt = 0

    /** Builds the rows while [coroutineScope] is active, after setting [initialFilter] when there is one. */
    @OptIn(FlowPreview::class)
    fun launchIn(coroutineScope: CoroutineScope, initialFilter: RoomListFilter?): Job = coroutineScope.launch {
        initialFilter?.let { updateFilter(it) }
        // Audit A01-4: the SDK does not send the summaries again when a notification mode changes.
        notificationSettingsService.notificationSettingsChangeFlow
            .debounce(NOTIFICATION_SETTINGS_DEBOUNCE)
            .onEach { roomList.rebuildSummaries() }
            .launchIn(this)
        // The date or time zone changed: the latest summaries once more, so every row's time text is made again.
        val summariesAndDateChanges = merge(
            roomList.summaries,
            dateTimeObserver.changes.mapNotNull { roomList.summaries.replayCache.lastOrNull() },
        )
        val built = summariesAndDateChanges
            .onEach { summaries -> if (pageAll) loadMoreIfFull(summaries) }
            .map { summaries -> summaries.distinctBy { it.roomId }.map(rowFactory::create) }
            .flowOn(dispatchers.computation)
        combine(built, roomOrigins.badges, bridgeRegistry.hiddenRoomIds, bridgeRegistry.botUserIds) { rows, badges, hidden, bots ->
            InboxHideRules.apply(rows, badges, hidden, bots).filter(keep).take(maxRows).toImmutableList()
        }
            .flowOn(dispatchers.computation)
            .collect { rowsFlow.emit(it) }
    }

    suspend fun updateFilter(filter: RoomListFilter) {
        loadMoreAskedAt = 0
        roomList.updateFilter(filter)
    }

    // A list that filled whole pages may have more: ask for the next, once for that size. A partly filled page is the end.
    private suspend fun loadMoreIfFull(summaries: List<RoomSummary>) {
        val size = summaries.size
        if (shouldLoadMore(size = size, askedAt = loadMoreAskedAt, pageSize = pageSize, maxRows = maxRows)) {
            loadMoreAskedAt = size
            roomList.loadMore()
        }
    }
}
