/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl

import android.os.Build
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import ca.gureet.stonechat.features.push.api.GatewayKind
import ca.gureet.stonechat.features.push.api.PushBanner
import ca.gureet.stonechat.features.push.api.PushProblem
import ca.gureet.stonechat.features.push.api.PushStatus
import ca.gureet.stonechat.pushproviders.unifiedpush.NoOwnGatewayException
import ca.gureet.stonechat.pushproviders.unifiedpush.StonechatEarlierPusherRemover
import ca.gureet.stonechat.pushproviders.unifiedpush.StonechatOwnGatewayGuard
import com.google.common.truth.Truth.assertThat
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.core.UserId
import io.element.android.libraries.matrix.api.exception.ClientException
import io.element.android.libraries.matrix.api.sync.SyncState
import io.element.android.libraries.matrix.api.verification.SessionVerifiedStatus
import io.element.android.libraries.matrix.test.FakeMatrixClient
import io.element.android.libraries.matrix.test.sync.FakeSyncService
import io.element.android.libraries.matrix.test.verification.FakeSessionVerificationService
import io.element.android.libraries.permissions.test.FakePermissionStateProvider
import io.element.android.libraries.preferences.api.store.PreferenceDataStoreFactory
import io.element.android.libraries.push.api.PushService
import io.element.android.libraries.push.api.PusherRegistrationFailure
import io.element.android.libraries.push.test.FakePushService
import io.element.android.libraries.pushproviders.api.Config
import io.element.android.libraries.pushproviders.api.Distributor
import io.element.android.libraries.pushproviders.test.FakePushProvider
import io.element.android.libraries.pushproviders.unifiedpush.DefaultPushGatewayHttpUrlProvider
import io.element.android.libraries.pushproviders.unifiedpush.UnifiedPushStore
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStore
import io.element.android.libraries.pushstore.test.userpushstore.FakeUserPushStoreFactory
import io.element.android.libraries.pushstore.test.userpushstore.clientsecret.FakePushClientSecret
import io.element.android.services.appnavstate.test.FakeAppForegroundStateService
import io.element.android.services.toolbox.test.sdk.FakeBuildVersionSdkIntProvider
import io.element.android.tests.testutils.testCoroutineDispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.File
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import androidx.datastore.preferences.core.PreferenceDataStoreFactory as AndroidPreferenceDataStoreFactory

private const val SECRET = "aSecret"
private const val PUBLIC_GATEWAY = "https://matrix.gateway.unifiedpush.org/_matrix/push/v1/notify"
private const val OWN_GATEWAY = "https://ntfy.example.org/_matrix/push/v1/notify"
private val ntfyApp = Distributor(value = "io.heckel.ntfy", name = "ntfy")
private val refusal = PusherRegistrationFailure.RegistrationFailure(ClientException.Generic("M_UNKNOWN", details = null), isRegisteringAgain = false)

class PushStatusSessionTest {
    // What the phone and Element's stores hold, changed by the tests.
    private var installed = listOf(ntfyApp)
    private var storedDistributor: String? = ntfyApp.value
    private var config: Config? = Config(url = OWN_GATEWAY, pushKey = "aKey")
    private var registrations = 0
    private var registrationTakes = Duration.ZERO

    // Registering fails with this, when set.
    private var registrationFailure: Throwable? = null
    private val removedFor = mutableListOf<String>()
    private val unifiedPushStore = object : UnifiedPushStore {
        var endpoint: String? = "https://ntfy.example.org/aTopic"
        var gateway: String? = OWN_GATEWAY
        override fun getEndpoint(clientSecret: String) = endpoint
        override fun storeUpEndpoint(clientSecret: String, endpoint: String?) {
            this.endpoint = endpoint
        }
        override fun getPushGateway(clientSecret: String) = gateway
        override fun storePushGateway(clientSecret: String, gateway: String?) {
            this.gateway = gateway
        }
        override fun getDistributorValue(userId: UserId): String? = null
        override fun setDistributorValue(userId: UserId, value: String) = Unit
    }

    // As the real remover: the pusher goes, and the stored endpoint and gateway with it.
    private val remover = StonechatEarlierPusherRemover { clientSecret ->
        removedFor += clientSecret
        config = null
        unifiedPushStore.endpoint = null
        unifiedPushStore.gateway = null
        Result.success(Unit)
    }
    private val verification = FakeSessionVerificationService(initialSessionVerifiedStatus = SessionVerifiedStatus.Verified)
    private val foreground = FakeAppForegroundStateService(initialForegroundValue = true)
    private val syncService = FakeSyncService(initialSyncState = SyncState.Running)
    private val userPushStore = FakeUserPushStore()
    private val defaultGateway = object : DefaultPushGatewayHttpUrlProvider {
        override fun provide() = PUBLIC_GATEWAY
    }

    // The store runs on the test's scheduler, so runCurrent() is enough to let a value through.
    private fun TestScope.dataStoreFactory() = object : PreferenceDataStoreFactory {
        override fun create(name: String): DataStore<Preferences> =
            AndroidPreferenceDataStoreFactory.create(scope = backgroundScope) { File.createTempFile("test", ".preferences_pb") }
    }

    private fun TestScope.createSession(onlyOwnGateway: Boolean = false): PushStatusSession {
        val fakePushService = FakePushService(
            currentPushProvider = {
                FakePushProvider(
                    distributors = installed,
                    currentDistributorValue = { storedDistributor },
                    currentDistributor = { installed.firstOrNull { it.value == storedDistributor } },
                    config = config,
                )
            },
            ensurePusherIsRegisteredResult = {
                registrations++
                registrationFailure?.let { Result.failure(it) } ?: run {
                    config = Config(url = OWN_GATEWAY, pushKey = "aKey")
                    unifiedPushStore.endpoint = "https://ntfy.example.org/aTopic"
                    unifiedPushStore.gateway = OWN_GATEWAY
                    Result.success(Unit)
                }
            },
        )
        val pushService = object : PushService by fakePushService {
            override suspend fun ensurePusherIsRegistered(matrixClient: MatrixClient): Result<Unit> {
                delay(registrationTakes)
                return fakePushService.ensurePusherIsRegistered(matrixClient)
            }
        }
        return PushStatusSession(
            matrixClient = FakeMatrixClient(sessionVerificationService = verification, syncService = syncService),
            pushService = pushService,
            permissionStateProvider = FakePermissionStateProvider(permissionGranted = true),
            sdkIntProvider = FakeBuildVersionSdkIntProvider(Build.VERSION_CODES.TIRAMISU),
            appForegroundStateService = foreground,
            pushSetupStore = PushSetupStore(dataStoreFactory()),
            defaultPushGatewayHttpUrlProvider = defaultGateway,
            userPushStoreFactory = FakeUserPushStoreFactory { userPushStore },
            pushClientSecret = FakePushClientSecret(getSecretForUserResult = { SECRET }),
            earlierPusherRemover = remover,
            ownGatewayGuard = StonechatOwnGatewayGuard(
                policy = { onlyOwnGateway },
                unifiedPushStore = unifiedPushStore,
                defaultPushGatewayHttpUrlProvider = defaultGateway,
                earlierPusherRemover = remover,
            ),
            coroutineDispatchers = testCoroutineDispatchers(),
            sessionCoroutineScope = backgroundScope,
        )
    }

    private fun TestScope.letTimePass(duration: Duration) {
        advanceTimeBy(duration)
        runCurrent()
    }

    @Test
    fun `a registration that worked is active, through the gateway that is stored`() = runTest {
        val session = createSession()
        runCurrent()
        // Until the first registration of the run has answered, the status says "Setting up…".
        assertThat(session.status.value).isEqualTo(PushStatus.Registering)
        session.record(Result.success(Unit))
        runCurrent()
        assertThat(session.status.value).isEqualTo(PushStatus.Active("ntfy", GatewayKind.Own("ntfy.example.org")))
    }

    @Test
    fun `notifications turned off for the device are shown, and nothing is registered while they are off`() = runTest {
        // Neon audit M14-2.
        val session = createSession()
        session.record(Result.success(Unit))
        runCurrent()
        userPushStore.setNotificationEnabledForDevice(false)
        runCurrent()
        assertThat(session.status.value).isEqualTo(PushStatus.Problem(PushProblem.NotificationsPaused))
        session.checkAgain()
        runCurrent()
        assertThat(registrations).isEqualTo(0)
        assertThat(session.status.value).isEqualTo(PushStatus.Problem(PushProblem.NotificationsPaused))
    }

    @Test
    fun `notifications turned on again register again and are active`() = runTest {
        val session = createSession()
        session.record(Result.success(Unit))
        runCurrent()
        userPushStore.setNotificationEnabledForDevice(false)
        runCurrent()
        userPushStore.setNotificationEnabledForDevice(true)
        runCurrent()
        assertThat(registrations).isEqualTo(1)
        assertThat(session.status.value).isEqualTo(PushStatus.Active("ntfy", GatewayKind.Own("ntfy.example.org")))
    }

    @Test
    fun `a push app that is uninstalled has its pusher removed, and registers again when it is installed again`() = runTest {
        // Neon audit M14-4.
        val session = createSession()
        session.record(Result.success(Unit))
        runCurrent()
        installed = emptyList()
        foreground.givenIsInForeground(false)
        runCurrent()
        foreground.givenIsInForeground(true)
        runCurrent()
        assertThat(removedFor).containsExactly(SECRET)
        assertThat(session.status.value).isEqualTo(PushStatus.Problem(PushProblem.DistributorRemoved))
        assertThat(registrations).isEqualTo(0)

        installed = listOf(ntfyApp)
        foreground.givenIsInForeground(false)
        runCurrent()
        foreground.givenIsInForeground(true)
        runCurrent()
        assertThat(registrations).isEqualTo(1)
        assertThat(session.status.value).isEqualTo(PushStatus.Active("ntfy", GatewayKind.Own("ntfy.example.org")))
    }

    @Test
    fun `a network error while registering again keeps the failure that is known, and a first one is not a refusal`() = runTest {
        // Neon audit M14-7.
        val session = createSession()
        runCurrent()
        val offline = ClientException.Generic("error sending request for url (https://example.org/)", details = null)
        session.record(Result.failure(PusherRegistrationFailure.RegistrationFailure(offline, isRegisteringAgain = false)))
        runCurrent()
        assertThat(session.status.value).isEqualTo(PushStatus.Problem(PushProblem.Unknown))

        session.record(Result.failure(NoOwnGatewayException()))
        runCurrent()
        assertThat(session.status.value).isEqualTo(PushStatus.Problem(PushProblem.NoOwnGateway))
        session.record(Result.failure(PusherRegistrationFailure.RegistrationFailure(offline, isRegisteringAgain = true)))
        runCurrent()
        assertThat(session.status.value).isEqualTo(PushStatus.Problem(PushProblem.NoOwnGateway))
    }

    @Test
    fun `a failed registration is tried again by itself, and the status shows the problem until it works`() = runTest {
        registrationFailure = refusal
        registrationTakes = 5.seconds
        val session = createSession()
        session.record(Result.failure(refusal))
        runCurrent()
        val statuses = mutableListOf<PushStatus>()
        backgroundScope.launch { session.status.collect { statuses += it } }

        letTimePass(2.seconds + 5.seconds)
        assertThat(registrations).isEqualTo(1)
        registrationFailure = null
        letTimePass(15.seconds + 5.seconds)
        assertThat(registrations).isEqualTo(2)
        assertThat(statuses).containsExactly(
            PushStatus.Problem(PushProblem.HomeserverRejected),
            PushStatus.Active("ntfy", GatewayKind.Own("ntfy.example.org")),
        ).inOrder()
        // It worked, so that was the last try.
        letTimePass(1.hours)
        assertThat(registrations).isEqualTo(2)
    }

    @Test
    fun `the pauses between the tries grow to five minutes, and the banner comes with the second failure`() = runTest {
        registrationFailure = refusal
        val session = createSession()
        val banners = mutableListOf<PushBanner?>()
        backgroundScope.launch { session.banner.collect { banners += it } }
        session.record(Result.failure(refusal))
        runCurrent()
        assertThat(banners).isEqualTo(listOf(null))

        listOf(2.seconds, 15.seconds, 1.minutes, 5.minutes, 5.minutes).forEachIndexed { index, pause ->
            letTimePass(pause - 1.milliseconds)
            assertThat(registrations).isEqualTo(index)
            letTimePass(1.milliseconds)
            assertThat(registrations).isEqualTo(index + 1)
            assertThat(banners).isEqualTo(listOf(null, PushBanner.Failed))
        }
        registrationFailure = null
        letTimePass(5.minutes)
        assertThat(banners).isEqualTo(listOf(null, PushBanner.Failed, null))
    }

    @Test
    fun `a failed registration is tried again only while the app is open and online`() = runTest {
        foreground.givenIsInForeground(false)
        val session = createSession()
        session.record(Result.failure(refusal))
        letTimePass(1.hours)
        assertThat(registrations).isEqualTo(0)

        syncService.emitSyncState(SyncState.Offline)
        foreground.givenIsInForeground(true)
        letTimePass(1.hours)
        assertThat(registrations).isEqualTo(0)

        syncService.emitSyncState(SyncState.Running)
        letTimePass(2.seconds)
        assertThat(registrations).isEqualTo(1)
        assertThat(session.status.value).isEqualTo(PushStatus.Active("ntfy", GatewayKind.Own("ntfy.example.org")))
    }

    @Test
    fun `what only the user can solve is not tried again`() = runTest {
        val session = createSession()
        listOf(
            PusherRegistrationFailure.NoDistributorsAvailable(),
            PusherRegistrationFailure.AccountNotVerified(),
            DistributorChoiceNeededException(),
        ).forEach {
            session.record(Result.failure(it))
            letTimePass(1.hours)
        }
        assertThat(registrations).isEqualTo(0)

        // The push app is gone, so there is nothing to register with until it is installed again.
        installed = emptyList()
        session.record(Result.failure(refusal))
        letTimePass(1.hours)
        assertThat(registrations).isEqualTo(0)
    }

    @Test
    fun `leaving the app does not cut a registration short, and coming back does not repeat one that worked`() = runTest {
        registrationTakes = 10.seconds
        val session = createSession()
        session.record(Result.failure(refusal))
        // The try starts after two seconds.
        letTimePass(3.seconds)
        foreground.givenIsInForeground(false)
        letTimePass(1.seconds)
        foreground.givenIsInForeground(true)
        letTimePass(8.seconds)
        assertThat(registrations).isEqualTo(1)
        assertThat(session.status.value).isEqualTo(PushStatus.Active("ntfy", GatewayKind.Own("ntfy.example.org")))
        letTimePass(1.hours)
        assertThat(registrations).isEqualTo(1)
    }

    @Test
    fun `failures while offline do not count for the banner`() = runTest {
        val offline = PusherRegistrationFailure.RegistrationFailure(
            ClientException.Generic("error sending request for url (https://example.org/)", details = null),
            isRegisteringAgain = false,
        )
        registrationFailure = offline
        syncService.emitSyncState(SyncState.Offline)
        val session = createSession()
        val banners = mutableListOf<PushBanner?>()
        backgroundScope.launch { session.banner.collect { banners += it } }
        repeat(3) {
            session.record(Result.failure(offline))
            runCurrent()
        }
        syncService.emitSyncState(SyncState.Running)
        letTimePass(2.seconds)
        assertThat(registrations).isEqualTo(1)
        assertThat(banners).isEqualTo(listOf(null))
        letTimePass(15.seconds)
        assertThat(registrations).isEqualTo(2)
        assertThat(banners).isEqualTo(listOf(null, PushBanner.Failed))
    }

    @Test
    fun `the not verified problem is gone once the session is verified`() = runTest {
        // Neon audit M14-7.
        verification.emitVerifiedStatus(SessionVerifiedStatus.NotVerified)
        val session = createSession()
        runCurrent()
        session.record(Result.failure(PusherRegistrationFailure.AccountNotVerified()))
        runCurrent()
        assertThat(session.status.value).isEqualTo(PushStatus.Problem(PushProblem.NotVerified))
        verification.emitVerifiedStatus(SessionVerifiedStatus.Verified)
        runCurrent()
        assertThat(session.status.value).isEqualTo(PushStatus.Registering)
    }

    @Test
    fun `choosing a push app that was uninstalled meanwhile registers nothing and reads again`() = runTest {
        val session = createSession()
        session.record(Result.success(Unit))
        runCurrent()
        installed = emptyList()
        session.chooseDistributor("io.heckel.ntfy")
        runCurrent()
        assertThat(registrations).isEqualTo(0)
        assertThat(session.currentReadings().value.installedDistributors).isEmpty()
    }

    @Test
    fun `refusing the public gateway removes a pusher that goes through it at once`() = runTest {
        // Neon audit M14-3: the push app may be asleep or gone, so no new endpoint is waiting for the guard.
        unifiedPushStore.gateway = PUBLIC_GATEWAY
        val session = createSession(onlyOwnGateway = true)
        session.record(Result.success(Unit))
        runCurrent()
        session.setOnlyOwnGateway(true)
        runCurrent()
        assertThat(removedFor).containsExactly(SECRET)
    }

    @Test
    fun `refusing the public gateway leaves a pusher through an own server alone`() = runTest {
        val session = createSession(onlyOwnGateway = true)
        session.record(Result.success(Unit))
        runCurrent()
        session.setOnlyOwnGateway(true)
        runCurrent()
        assertThat(removedFor).isEmpty()
    }
}
