/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl

import android.Manifest
import android.os.Build
import ca.gureet.stonechat.features.push.api.PushBanner
import ca.gureet.stonechat.features.push.api.PushStatus
import ca.gureet.stonechat.features.push.api.PushStatusRecorder
import ca.gureet.stonechat.features.push.api.PushStatusService
import ca.gureet.stonechat.pushproviders.unifiedpush.EarlierPusherNotRemovedException
import ca.gureet.stonechat.pushproviders.unifiedpush.NoOwnGatewayException
import ca.gureet.stonechat.pushproviders.unifiedpush.OwnGatewayUnreachableException
import ca.gureet.stonechat.pushproviders.unifiedpush.StonechatEarlierPusherRemover
import ca.gureet.stonechat.pushproviders.unifiedpush.StonechatEndpointHost
import ca.gureet.stonechat.pushproviders.unifiedpush.StonechatOwnGatewayGuard
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.element.android.libraries.core.coroutine.CoroutineDispatchers
import io.element.android.libraries.di.SessionScope
import io.element.android.libraries.di.annotations.SessionCoroutineScope
import io.element.android.libraries.matrix.api.MatrixClient
import io.element.android.libraries.matrix.api.exception.isNetworkError
import io.element.android.libraries.matrix.api.verification.SessionVerifiedStatus
import io.element.android.libraries.permissions.api.PermissionStateProvider
import io.element.android.libraries.push.api.PushService
import io.element.android.libraries.push.api.PusherRegistrationFailure
import io.element.android.libraries.pushproviders.api.PushProvider
import io.element.android.libraries.pushproviders.api.RegistrationFailure
import io.element.android.libraries.pushproviders.unifiedpush.DefaultPushGatewayHttpUrlProvider
import io.element.android.libraries.pushstore.api.UserPushStoreFactory
import io.element.android.libraries.pushstore.api.clientsecret.PushClientSecret
import io.element.android.services.appnavstate.api.AppForegroundStateService
import io.element.android.services.toolbox.api.sdk.BuildVersionSdkIntProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import timber.log.Timber
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** The pauses before each new try of a failed registration, while the app is open and online. The last one repeats. */
private val RETRY_PAUSES = listOf(2.seconds, 15.seconds, 1.minutes, 5.minutes)

/** The inbox says that notifications are not working from this many failures in a row: one is often gone seconds later. */
private const val FAILURES_BEFORE_BANNER = 2

/**
 * M14: the push status of one session. It gathers the inputs of [PushStatusCalculator] and runs it again when one changes:
 * the verification state, the app coming to the foreground, a registration result, "Never use the public gateway", or a
 * [refresh] (the screens call it when they resume, which covers the permission).
 *
 * Coming to the foreground after a registration that found no distributor, with one installed now, registers again by
 * itself: a user who installs ntfy and comes back should not have to find "Check again".
 *
 * A registration that failed on a server or on the connection is tried again too, while the app is open and online: Element
 * tries once, when the app starts, and there are no notifications until a try works.
 */
@SingleIn(SessionScope::class)
@Inject
class PushStatusSession(
    private val matrixClient: MatrixClient,
    private val pushService: PushService,
    private val permissionStateProvider: PermissionStateProvider,
    private val sdkIntProvider: BuildVersionSdkIntProvider,
    private val appForegroundStateService: AppForegroundStateService,
    private val pushSetupStore: PushSetupStore,
    private val defaultPushGatewayHttpUrlProvider: DefaultPushGatewayHttpUrlProvider,
    private val userPushStoreFactory: UserPushStoreFactory,
    private val pushClientSecret: PushClientSecret,
    private val earlierPusherRemover: StonechatEarlierPusherRemover,
    private val ownGatewayGuard: StonechatOwnGatewayGuard,
    private val coroutineDispatchers: CoroutineDispatchers,
    @SessionCoroutineScope private val sessionCoroutineScope: CoroutineScope,
) : PushStatusService, PushStatusRecorder {
    private val sessionId = matrixClient.sessionId
    private val readings = MutableStateFlow(PushReadings.Empty)
    private val lastFailure = MutableStateFlow<RegistrationFailureKind?>(null)
    private val registering = MutableStateFlow(false)

    // Failures while online that can pass by themselves, since the last registration that worked.
    private val failuresInARow = MutableStateFlow(0)

    // Element's "Enable notifications for this device" (Neon audit M14-2). True until the store has answered.
    private val deviceNotificationsEnabled = MutableStateFlow(true)

    // Until LoggedInPresenter's first registration of this run has answered, the status says "Setting up…", so the inbox
    // does not flash "not set up" while ntfy is still answering.
    private val firstResultSeen = MutableStateFlow(false)
    private val registrationMutex = Mutex()
    private val statusFlow = MutableStateFlow<PushStatus>(PushStatus.Registering)

    private val verified: Flow<Boolean?> = matrixClient.sessionVerificationService.sessionVerifiedStatus.map { it.toVerified() }

    override val status: StateFlow<PushStatus> = statusFlow

    override val banner: Flow<PushBanner?> = combine(
        statusFlow,
        verified,
        pushSetupStore.notNow(sessionId),
        failuresInARow,
    ) { status, verified, notNow, failures ->
        PushStatusCalculator.banner(status, verified, notNow, failedAgain = failures >= FAILURES_BEFORE_BANNER)
    }.distinctUntilChanged()

    init {
        combine(
            verified,
            combine(registering, firstResultSeen) { registering, seen -> registering || !seen },
            readings,
            lastFailure,
            combine(pushSetupStore.onlyOwnGateway(sessionId), deviceNotificationsEnabled) { onlyOwn, enabled -> onlyOwn to enabled },
        ) { verified, registering, readings, lastFailure, (onlyOwnGateway, deviceNotifications) ->
            PushStatusCalculator.calculate(
                PushStatusInputs(
                    verified = verified,
                    registering = registering,
                    readings = readings,
                    lastRegistrationFailure = lastFailure,
                    onlyOwnGateway = onlyOwnGateway,
                    deviceNotificationsEnabled = deviceNotifications,
                )
            )
        }
            .onEach { statusFlow.value = it }
            .launchIn(sessionCoroutineScope)
        // "Not now" removes the banner for a status that needs setting up. Once the status is Active it has done its job, and a
        // later problem (the app removed, notifications off) shows its banner again (Neon audit M14-13).
        statusFlow
            .map { it is PushStatus.Active }
            .distinctUntilChanged()
            .filter { it }
            .onEach { pushSetupStore.setNotNow(sessionId, false) }
            .launchIn(sessionCoroutineScope)
        // Element's "Enable notifications for this device" is part of the status. Turned on again, Element registers by itself;
        // it is registered here too so the result is recorded (and a choice of distributors is asked for): registering is
        // idempotent.
        userPushStoreFactory.getOrCreate(sessionId).getNotificationEnabledForDevice()
            .onEach { deviceNotificationsEnabled.value = it }
            .drop(1)
            .filter { it }
            .onEach { checkAgain() }
            .launchIn(sessionCoroutineScope)
        // Each time the app comes to the foreground (the first value included): read again, and register again if the last
        // attempt found no distributor (or several) and there is one now, or if the distributor this session registered with
        // was gone and is installed again (Neon audit M14-4: a reinstalled app has no subscription of ours).
        appForegroundStateService.isInForeground
            .filter { it }
            .onEach {
                val wasRemoved = PushStatusCalculator.distributorRemoved(readings.value)
                val newReadings = read()
                val removed = PushStatusCalculator.distributorRemoved(newReadings)
                val waitingForADistributor = lastFailure.value == RegistrationFailureKind.NoDistributors ||
                    lastFailure.value == RegistrationFailureKind.DistributorChoiceNeeded
                val distributorCameBack = wasRemoved && !removed
                if ((waitingForADistributor || distributorCameBack) &&
                    newReadings.installedDistributors.isNotEmpty() &&
                    newReadings.distributorChoices.isEmpty() &&
                    matrixClient.sessionVerificationService.sessionVerifiedStatus.value == SessionVerifiedStatus.Verified
                ) {
                    checkAgain()
                } else if (removed && newReadings.hasEndpoint) {
                    unsetPusherOfRemovedDistributor()
                }
            }
            .launchIn(sessionCoroutineScope)
        // Coming back to the app or online starts over with the short pause.
        sessionCoroutineScope.launch {
            combine(
                appForegroundStateService.isInForeground,
                matrixClient.syncService.isOnline,
                lastFailure,
                deviceNotificationsEnabled,
                readings,
            ) { inForeground, online, failure, enabled, readings ->
                inForeground && online && enabled && failure?.isWorthRetrying == true && !PushStatusCalculator.distributorRemoved(readings)
            }
                .distinctUntilChanged()
                .collectLatest { worthRetrying -> if (worthRetrying) keepTrying() }
        }
        // The verification state changes what the status says at once; read again too, as Element registers on Verified.
        matrixClient.sessionVerificationService.sessionVerifiedStatus
            .drop(1)
            .onEach { read() }
            .launchIn(sessionCoroutineScope)
    }

    override fun refresh() {
        sessionCoroutineScope.launch { read() }
    }

    override suspend fun checkAgain() {
        registrationMutex.withLock {
            if (!canRegister()) return
            registering.value = true
            try {
                recordAndRead(pushService.ensurePusherIsRegistered(matrixClient))
            } finally {
                registering.value = false
            }
        }
    }

    /** Reads the phone again, and says whether there is anything to register now. */
    private suspend fun canRegister(): Boolean {
        // With the device's notifications off, Element drops every push, and registering again would only put a pusher back
        // that Element removed. The status says so (Neon audit M14-2).
        if (!deviceNotificationsEnabled.value) {
            read()
            return false
        }
        return !holdForDistributorChoice()
    }

    private suspend fun keepTrying() {
        var tries = 0
        while (true) {
            delay(RETRY_PAUSES[tries.coerceAtMost(RETRY_PAUSES.lastIndex)])
            tries++
            // In the session's scope: leaving the app, or the success itself, must not cut a registration short.
            sessionCoroutineScope.launch { tryAgain() }.join()
        }
    }

    /**
     * As [checkAgain], but the status keeps showing the problem until a try works, so the banner and the Delivery card do not
     * come and go with every try.
     */
    private suspend fun tryAgain() {
        registrationMutex.withLock {
            // A registration that ran while this one waited for its turn may have worked.
            if (lastFailure.value?.isWorthRetrying != true || !canRegister()) return
            recordAndRead(pushService.ensurePusherIsRegistered(matrixClient))
        }
    }

    override suspend fun holdForDistributorChoice(): Boolean {
        if (read().distributorChoices.isEmpty()) return false
        recordAndRead(Result.failure(DistributorChoiceNeededException()))
        return true
    }

    /** Audit D2: the user chose a distributor on the setup screen. Registers with it, in the session's scope. */
    fun chooseDistributor(value: String) {
        sessionCoroutineScope.launch {
            registrationMutex.withLock {
                val provider = currentProvider()
                val distributor = provider?.getDistributors()?.firstOrNull { it.value == value }
                if (provider == null || distributor == null) {
                    // The app was uninstalled since the list was drawn (Neon audit M14-7): the list is read again.
                    read()
                    return@withLock
                }
                registering.value = true
                try {
                    recordAndRead(pushService.registerWith(matrixClient, provider, distributor))
                } finally {
                    registering.value = false
                }
            }
        }
    }

    override fun record(result: Result<Unit>) {
        sessionCoroutineScope.launch { recordAndRead(result) }
    }

    /**
     * Reads the phone again, then records the result: the status never combines the new result with the readings from before
     * the registration, which showed "Not set up" for a moment after a registration that had worked (Neon audit M14-7).
     */
    private suspend fun recordAndRead(result: Result<Unit>) {
        read()
        val failure = result.exceptionOrNull()
        if (failure == null) {
            lastFailure.value = null
            failuresInARow.value = 0
        } else {
            // The kind only: Element's messages can hold a URL.
            val kind = failure.toFailureKind()
            // No kind: a network error while registering again. What is known stays, and is not wiped by a registration that
            // could not even try (Neon audit M14-7).
            if (kind != null) {
                lastFailure.value = kind
                // Offline, every registration fails, which says nothing about the setup.
                if (!kind.isWorthRetrying) {
                    failuresInARow.value = 0
                } else if (matrixClient.syncService.isOnline.value) {
                    failuresInARow.update { it + 1 }
                }
            }
            Timber.w("Push registration failed: ${kind ?: "offline"}")
        }
        firstResultSeen.value = true
    }

    /**
     * Neon audit M14-4: the distributor this session registered with was uninstalled. Its pusher stays on the homeserver, sending
     * to a topic nobody listens to any more, so it is removed (the stored endpoint and gateway with it). The status stays "the
     * app is gone"; installing the app again registers anew.
     */
    private suspend fun unsetPusherOfRemovedDistributor() {
        registrationMutex.withLock {
            val secret = pushClientSecret.getSecretForUser(sessionId)
            earlierPusherRemover.remove(secret)
                .onFailure { Timber.w("The pusher of a removed push app could not be removed") }
            read()
        }
    }

    /**
     * "Never use the public gateway": stored, then registered again so the homeserver gets the gateway the switch allows.
     * In the session's scope, so leaving the screen does not cut it short.
     *
     * Turned on while the pusher registered earlier goes through the public gateway, that pusher is removed first (Neon audit
     * M14-3): registering again only reaches the guard when the push app answers, and an app that is asleep, offline or gone
     * never does. If the pusher cannot be removed, that is the status, and nothing else is tried.
     */
    fun setOnlyOwnGateway(value: Boolean) {
        sessionCoroutineScope.launch {
            pushSetupStore.setOnlyOwnGateway(sessionId, value)
            if (value) {
                val refusal = registrationMutex.withLock {
                    ownGatewayGuard.refuseStoredPublicGateway(pushClientSecret.getSecretForUser(sessionId)).also { read() }
                }
                if (refusal is EarlierPusherNotRemovedException) {
                    recordAndRead(Result.failure(refusal))
                    return@launch
                }
            }
            checkAgain()
        }
    }

    /** "Not now" on the setup screen. In the session's scope: the screen closes at once. */
    fun setNotNow() {
        sessionCoroutineScope.launch { pushSetupStore.setNotNow(sessionId, true) }
    }

    /** "Check again", in the session's scope. */
    fun launchCheckAgain() {
        sessionCoroutineScope.launch { checkAgain() }
    }

    fun onlyOwnGateway(): Flow<Boolean> = pushSetupStore.onlyOwnGateway(sessionId)

    /** The installed distributors and the stored one, for the setup screen. */
    fun currentReadings(): StateFlow<PushReadings> = readings

    private suspend fun currentProvider(): PushProvider? =
        pushService.getCurrentPushProvider(sessionId) ?: pushService.getAvailablePushProviders().firstOrNull()

    /** The package manager, the stores and the permission are read off the main thread (Neon audit M14-9). */
    private suspend fun read(): PushReadings {
        val newReadings = withContext(coroutineDispatchers.io) {
            val provider = currentProvider()
            val installed = provider?.getDistributors().orEmpty()
            val config = provider?.getPushConfig(sessionId)
            val defaultHost = StonechatEndpointHost.of(defaultPushGatewayHttpUrlProvider.provide())
            val permissionGranted = if (sdkIntProvider.isAtLeast(Build.VERSION_CODES.TIRAMISU)) {
                permissionStateProvider.isPermissionGranted(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                true
            }
            PushReadings(
                permissionGranted = permissionGranted,
                installedDistributors = installed,
                storedDistributorValue = provider?.getCurrentDistributorValue(sessionId),
                hasEndpoint = config != null,
                gateway = config?.url?.let { PushStatusCalculator.gatewayKind(StonechatEndpointHost.of(it), defaultHost) },
                distributorChoices = if (installed.size > 1 && provider?.getCurrentDistributor(sessionId) == null) installed else emptyList(),
            )
        }
        readings.value = newReadings
        return newReadings
    }
}

private fun SessionVerifiedStatus.toVerified(): Boolean? = when (this) {
    SessionVerifiedStatus.Unknown -> null
    SessionVerifiedStatus.NotVerified -> false
    SessionVerifiedStatus.Verified -> true
}

/**
 * M14: Element's failures, reduced to a kind. A network error while registering again gives null, and the caller ignores it, as
 * Element's dialog did. A network error on a first registration is "could not be set up", not a refusal by the homeserver (Neon
 * audit M14-7).
 */
internal fun Throwable.toFailureKind(): RegistrationFailureKind? = when (this) {
    is PusherRegistrationFailure.AccountNotVerified -> RegistrationFailureKind.NotVerified
    is PusherRegistrationFailure.NoDistributorsAvailable,
    is PusherRegistrationFailure.NoProvidersAvailable -> RegistrationFailureKind.NoDistributors
    is PusherRegistrationFailure.RegistrationFailure -> clientException.toRegistrationKind(isRegisteringAgain)
    is RegistrationFailure -> clientException.toRegistrationKind(isRegisteringAgain)
    is NoOwnGatewayException -> RegistrationFailureKind.NoOwnGateway
    is OwnGatewayUnreachableException -> RegistrationFailureKind.GatewayUnreachable
    is EarlierPusherNotRemovedException -> RegistrationFailureKind.EarlierPusherNotRemoved
    is DistributorChoiceNeededException -> RegistrationFailureKind.DistributorChoiceNeeded
    else -> RegistrationFailureKind.Unknown
}

private fun Throwable.toRegistrationKind(isRegisteringAgain: Boolean): RegistrationFailureKind? = when {
    !isNetworkError() -> RegistrationFailureKind.HomeserverRejected
    isRegisteringAgain -> null
    else -> RegistrationFailureKind.Unknown
}

/** Audit D2: several distributors are installed and none is chosen; nothing was registered. */
internal class DistributorChoiceNeededException : Exception("Several distributors are installed and none is chosen")

/** M14: the status service of the session. */
@ContributesBinding(SessionScope::class)
class SessionPushStatusService(
    session: PushStatusSession,
) : PushStatusService by session

/** M14: the sink `LoggedInPresenter` calls. */
@ContributesBinding(SessionScope::class)
class SessionPushStatusRecorder(
    session: PushStatusSession,
) : PushStatusRecorder by session
