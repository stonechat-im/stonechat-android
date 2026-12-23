/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.inbox.impl.datasource

import app.cash.turbine.ReceiveTurbine
import app.cash.turbine.test
import ca.gureet.stonechat.features.inbox.impl.FakeDateTimeObserver
import ca.gureet.stonechat.features.networks.api.NetworkBadge
import ca.gureet.stonechat.features.networks.test.FakeBridgeRegistry
import ca.gureet.stonechat.features.networks.test.FakeRoomOrigins
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.androidutils.system.DateTimeObserver
import io.element.android.libraries.dateformatter.test.FakeDateFormatter
import io.element.android.libraries.eventformatter.test.FakeRoomLatestEventFormatter
import io.element.android.libraries.matrix.api.core.RoomId
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.notificationsettings.NotificationSettingsService
import io.element.android.libraries.matrix.api.room.CurrentUserMembership
import io.element.android.libraries.matrix.api.roomlist.RoomListFilter
import io.element.android.libraries.matrix.api.roomlist.RoomListService
import io.element.android.libraries.matrix.api.roomlist.RoomSummary
import io.element.android.libraries.matrix.api.user.MatrixUser
import io.element.android.libraries.matrix.test.notificationsettings.FakeNotificationSettingsService
import io.element.android.libraries.matrix.test.room.aRoomMember
import io.element.android.libraries.matrix.test.room.aRoomSummary
import io.element.android.libraries.matrix.test.roomlist.FakeDynamicRoomList
import io.element.android.libraries.matrix.test.roomlist.FakeRoomListService
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.time.Duration.Companion.milliseconds

/** M8a: the Requests and favourites lists (InboxRequestsDataSource, InboxFavouritesDataSource on InboxSmallList). */
@OptIn(ExperimentalCoroutinesApi::class)
class InboxSmallListsTest {
    private val bot = UserId("@whatsappbot:example.org")
    private val friend = UserId("@friend:example.org")

    private fun roomId(n: Int) = RoomId("!room$n:example.org")

    private fun invite(n: Int, from: UserId = friend, isDirect: Boolean = false, heroes: List<UserId> = emptyList(), name: String? = "Invite $n") =
        aRoomSummary(
            roomId = roomId(n),
            name = name,
            rawName = name,
            isDirect = isDirect,
            currentUserMembership = CurrentUserMembership.INVITED,
            inviter = aRoomMember(userId = from),
            heroes = heroes.map { MatrixUser(it) },
        )

    private fun joined(n: Int, isFavorite: Boolean = false) = aRoomSummary(roomId = roomId(n), name = "Chat $n", isFavorite = isFavorite)

    @Test
    fun `requests - the list asks for invites only, with a page size of 20`() = runTest {
        var pageSize = 0
        val roomList = FakeDynamicRoomList()
        val roomListService = FakeRoomListService(createRoomListLambda = { size ->
            pageSize = size
            roomList
        })
        val dataSource = createRequests(roomListService)
        dataSource.launchIn(backgroundScope)
        runCurrent()
        assertThat(pageSize).isEqualTo(20)
        assertThat(roomList.currentFilter.value).isEqualTo(RoomListFilter.Invite)
    }

    @Test
    fun `requests - invites in the SDK's order, joined rooms left out, the bot's invite to its own room hidden`() = runTest {
        val summaries = MutableStateFlow<List<RoomSummary>>(emptyList())
        val roomList = FakeDynamicRoomList(summaries = summaries)
        val registry = FakeBridgeRegistry(botUserIds = setOf(bot))
        val dataSource = createRequests(FakeRoomListService(createRoomListLambda = { roomList }), bridgeRegistry = registry)
        dataSource.launchIn(backgroundScope)
        dataSource.rows.test {
            // A first page before the filter is set can hold joined rooms: they are not requests.
            summaries.value = listOf(
                invite(1),
                joined(2),
                invite(3, from = bot, isDirect = true, heroes = listOf(bot), name = null),
                invite(4, from = bot),
            )
            val rows = firstRows(this)
            assertThat(rows.map { it.roomId }).containsExactly(roomId(1), roomId(4)).inOrder()
            assertThat(rows.all { it.inviteData != null }).isTrue()
            // Invites get no badge.
            assertThat(rows.all { it.network == null }).isTrue()
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `requests - a full page asks for the next, a partly filled one does not`() = runTest {
        var loadMore = 0
        val summaries = MutableStateFlow<List<RoomSummary>>(emptyList())
        val roomList = FakeDynamicRoomList(summaries = summaries, loadMoreLambda = { loadMore++ })
        val dataSource = createRequests(FakeRoomListService(createRoomListLambda = { roomList }))
        dataSource.launchIn(backgroundScope)
        runCurrent()
        summaries.value = (1..20).map { invite(it) }
        runCurrent()
        assertThat(loadMore).isEqualTo(1)
        summaries.value = (1..27).map { invite(it) }
        runCurrent()
        assertThat(loadMore).isEqualTo(1)
    }

    @Test
    fun `A01-3 - a list that stays at whole pages asks for the next page once, and again only when it grows`() = runTest {
        var loadMore = 0
        val summaries = MutableStateFlow<List<RoomSummary>>(emptyList())
        val roomList = FakeDynamicRoomList(summaries = summaries, loadMoreLambda = { loadMore++ })
        val dataSource = createRequests(FakeRoomListService(createRoomListLambda = { roomList }))
        dataSource.launchIn(backgroundScope)
        runCurrent()
        // Forty invites, all there are: every sync sends the same forty (here, a different room's name each time).
        repeat(5) { round ->
            summaries.value = (1..40).map { invite(it, name = "Invite $it round $round") }
            runCurrent()
        }
        assertThat(loadMore).isEqualTo(1)
        // The SDK answered the request with more rooms: a full page again asks once more, a partly filled one stops.
        summaries.value = (1..60).map { invite(it) }
        runCurrent()
        assertThat(loadMore).isEqualTo(2)
        summaries.value = (1..63).map { invite(it) }
        runCurrent()
        assertThat(loadMore).isEqualTo(2)
    }

    @Test
    fun `A01-3 - a new filter starts asking again from the first page`() = runTest {
        var loadMore = 0
        val summaries = MutableStateFlow<List<RoomSummary>>(emptyList())
        val roomList = FakeDynamicRoomList(summaries = summaries, loadMoreLambda = { loadMore++ })
        val list = createList(FakeRoomListService(createRoomListLambda = { roomList }))
        list.launchIn(backgroundScope, initialFilter = RoomListFilter.Invite)
        runCurrent()
        summaries.value = (1..20).map { invite(it) }
        runCurrent()
        assertThat(loadMore).isEqualTo(1)
        list.updateFilter(RoomListFilter.None)
        summaries.value = (1..20).map { invite(it, name = "Other $it") }
        runCurrent()
        assertThat(loadMore).isEqualTo(2)
    }

    @Test
    fun `shouldLoadMore asks only for a new whole page below the limit`() {
        assertThat(shouldLoadMore(size = 0, askedAt = 0, pageSize = 20, maxRows = 200)).isFalse()
        assertThat(shouldLoadMore(size = 20, askedAt = 0, pageSize = 20, maxRows = 200)).isTrue()
        assertThat(shouldLoadMore(size = 20, askedAt = 20, pageSize = 20, maxRows = 200)).isFalse()
        assertThat(shouldLoadMore(size = 27, askedAt = 20, pageSize = 20, maxRows = 200)).isFalse()
        assertThat(shouldLoadMore(size = 40, askedAt = 20, pageSize = 20, maxRows = 200)).isTrue()
        assertThat(shouldLoadMore(size = 200, askedAt = 180, pageSize = 20, maxRows = 200)).isFalse()
    }

    @Test
    fun `A01-4 - a change of notification settings rebuilds the favourites, once it has settled`() = runTest {
        var rebuilds = 0
        val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
        val service = object : NotificationSettingsService by FakeNotificationSettingsService() {
            override val notificationSettingsChangeFlow: SharedFlow<Unit> = changes
        }
        val roomList = FakeDynamicRoomList(rebuildSummariesLambda = { rebuilds++ })
        val dataSource = createFavourites(FakeRoomListService(createRoomListLambda = { roomList }), notificationSettingsService = service)
        dataSource.launchIn(backgroundScope)
        runCurrent()
        changes.tryEmit(Unit)
        changes.tryEmit(Unit)
        runCurrent()
        advanceTimeBy(100.milliseconds)
        assertThat(rebuilds).isEqualTo(0)
        advanceTimeBy(600.milliseconds)
        assertThat(rebuilds).isEqualTo(1)
    }

    @Test
    fun `A01-4 - a change of date or time zone builds the rows again`() = runTest {
        val summaries = MutableStateFlow(listOf(joined(1, isFavorite = true)))
        val roomList = FakeDynamicRoomList(summaries = summaries)
        val dateTime = FakeDateTimeObserver()
        val dataSource = createFavourites(FakeRoomListService(createRoomListLambda = { roomList }), dateTimeObserver = dateTime)
        dataSource.launchIn(backgroundScope)
        dataSource.rows.test {
            assertThat(firstRows(this).map { it.roomId }).containsExactly(roomId(1))
            dateTime.given(DateTimeObserver.Event.TimeZoneChanged)
            assertThat(awaitItem().map { it.roomId }).containsExactly(roomId(1))
            cancelAndIgnoreRemainingEvents()
        }
    }

    @Test
    fun `favourites - joined favourites only, in the SDK's order, at most sixteen, with badges`() = runTest {
        var pageSize = 0
        val summaries = MutableStateFlow<List<RoomSummary>>(emptyList())
        val roomList = FakeDynamicRoomList(summaries = summaries)
        val origins = FakeRoomOrigins(badges = mapOf(roomId(3) to WHATSAPP))
        val roomListService = FakeRoomListService(createRoomListLambda = { size ->
            pageSize = size
            roomList
        })
        val dataSource = createFavourites(roomListService, roomOrigins = origins)
        dataSource.launchIn(backgroundScope)
        dataSource.rows.test {
            summaries.value = listOf(joined(1, isFavorite = false), invite(2)) + (3..20).map { joined(it, isFavorite = true) }
            val rows = firstRows(this)
            assertThat(rows.map { it.roomId }).containsExactlyElementsIn((3..18).map(::roomId)).inOrder()
            assertThat(rows.first().network?.name).isEqualTo("WhatsApp")
            cancelAndIgnoreRemainingEvents()
        }
        assertThat(pageSize).isEqualTo(16)
    }

    @Test
    fun `favourites - never pages, and the presenter's filter goes to the list`() = runTest {
        var loadMore = 0
        val summaries = MutableStateFlow<List<RoomSummary>>(emptyList())
        val roomList = FakeDynamicRoomList(summaries = summaries, loadMoreLambda = { loadMore++ })
        val dataSource = createFavourites(FakeRoomListService(createRoomListLambda = { roomList }))
        dataSource.launchIn(backgroundScope)
        runCurrent()
        // No filter of its own: the presenter sets it from the chips.
        assertThat(roomList.currentFilter.value).isEqualTo(RoomListFilter.None)
        summaries.value = (1..8).map { joined(it, isFavorite = true) }
        runCurrent()
        assertThat(loadMore).isEqualTo(0)
        val filter = RoomListFilter.all(RoomListFilter.Joined, RoomListFilter.Favorite, RoomListFilter.Unread)
        dataSource.updateFilter(filter)
        assertThat(roomList.currentFilter.value).isEqualTo(filter)
    }

    @Test
    fun `favourites - a hidden bridge room is not in the grid`() = runTest {
        val summaries = MutableStateFlow(listOf(joined(1, isFavorite = true), joined(2, isFavorite = true)))
        val roomList = FakeDynamicRoomList(summaries = summaries)
        val registry = FakeBridgeRegistry(hiddenRoomIds = setOf(roomId(1)))
        val dataSource = createFavourites(FakeRoomListService(createRoomListLambda = { roomList }), bridgeRegistry = registry)
        dataSource.launchIn(backgroundScope)
        dataSource.rows.test {
            assertThat(firstRows(this).map { it.roomId }).containsExactly(roomId(2))
            cancelAndIgnoreRemainingEvents()
        }
    }

    // Rows are built off the test's main dispatcher, after a first empty list: wait for the first list with rows.
    private suspend fun <T : List<*>> firstRows(turbine: ReceiveTurbine<T>): T {
        var item = turbine.awaitItem()
        while (item.isEmpty()) item = turbine.awaitItem()
        return item
    }

    private fun TestScope.createRequests(
        roomListService: RoomListService,
        roomOrigins: FakeRoomOrigins = FakeRoomOrigins(),
        bridgeRegistry: FakeBridgeRegistry = FakeBridgeRegistry(),
        notificationSettingsService: NotificationSettingsService = FakeNotificationSettingsService(),
        dateTimeObserver: FakeDateTimeObserver = FakeDateTimeObserver(),
    ) = InboxRequestsDataSource(
        roomListService = roomListService,
        rowFactory = InboxRowFactory(dateFormatter = FakeDateFormatter(), roomLatestEventFormatter = FakeRoomLatestEventFormatter()),
        dispatchers = testCoroutineDispatchers(),
        sessionCoroutineScope = backgroundScope,
        roomOrigins = roomOrigins,
        bridgeRegistry = bridgeRegistry,
        notificationSettingsService = notificationSettingsService,
        dateTimeObserver = dateTimeObserver,
    )

    private fun TestScope.createList(roomListService: RoomListService) = InboxSmallList(
        roomListService = roomListService,
        pageSize = 20,
        maxRows = 200,
        pageAll = true,
        keep = { true },
        rowFactory = InboxRowFactory(dateFormatter = FakeDateFormatter(), roomLatestEventFormatter = FakeRoomLatestEventFormatter()),
        dispatchers = testCoroutineDispatchers(),
        sessionCoroutineScope = backgroundScope,
        roomOrigins = FakeRoomOrigins(),
        bridgeRegistry = FakeBridgeRegistry(),
        notificationSettingsService = FakeNotificationSettingsService(),
        dateTimeObserver = FakeDateTimeObserver(),
    )

    private fun TestScope.createFavourites(
        roomListService: RoomListService,
        roomOrigins: FakeRoomOrigins = FakeRoomOrigins(),
        bridgeRegistry: FakeBridgeRegistry = FakeBridgeRegistry(),
        notificationSettingsService: NotificationSettingsService = FakeNotificationSettingsService(),
        dateTimeObserver: FakeDateTimeObserver = FakeDateTimeObserver(),
    ) = InboxFavouritesDataSource(
        roomListService = roomListService,
        rowFactory = InboxRowFactory(dateFormatter = FakeDateFormatter(), roomLatestEventFormatter = FakeRoomLatestEventFormatter()),
        dispatchers = testCoroutineDispatchers(),
        sessionCoroutineScope = backgroundScope,
        roomOrigins = roomOrigins,
        bridgeRegistry = bridgeRegistry,
        notificationSettingsService = notificationSettingsService,
        dateTimeObserver = dateTimeObserver,
    )
}

private val WHATSAPP = NetworkBadge(networkId = "whatsapp", name = "WhatsApp", iconMxcUrl = null)
