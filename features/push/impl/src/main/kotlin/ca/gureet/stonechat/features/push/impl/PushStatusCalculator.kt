/*
 * Copyright (c) 2026 gureet
 *
 * SPDX-License-Identifier: AGPL-3.0-only
 * Please see LICENSE files in the repository root for full details.
 */

package ca.gureet.stonechat.features.push.impl

import ca.gureet.stonechat.features.push.api.GatewayKind
import ca.gureet.stonechat.features.push.api.PushBanner
import ca.gureet.stonechat.features.push.api.PushProblem
import ca.gureet.stonechat.features.push.api.PushStatus
import io.element.android.libraries.pushproviders.api.Distributor

/** M14: why the last registration failed, reduced to what the status shows. No message, no URL. */
enum class RegistrationFailureKind {
    NoDistributors,
    NotVerified,
    HomeserverRejected,
    GatewayUnreachable,
    NoOwnGateway,
    Unknown,

    /** Several distributors are installed and none is chosen: the user chooses on the setup screen. */
    DistributorChoiceNeeded,

    /** A registration was refused, and the pusher registered earlier could not be removed. */
    EarlierPusherNotRemoved,
    ;

    /**
     * Whether trying again by itself can help: a server or the connection was the problem. The others wait for the user, who has
     * to verify the session, or install or choose a push app.
     */
    val isWorthRetrying: Boolean
        get() = when (this) {
            HomeserverRejected,
            GatewayUnreachable,
            NoOwnGateway,
            Unknown,
            EarlierPusherNotRemoved -> true
            NoDistributors,
            NotVerified,
            DistributorChoiceNeeded -> false
        }
}

/** M14: what is read from the phone and from Element's push stores. */
data class PushReadings(
    /** Always true below Android 13, where there is no runtime permission. */
    val permissionGranted: Boolean,
    val installedDistributors: List<Distributor>,
    /** The distributor this session last registered with (Element stores it only after a successful registration). */
    val storedDistributorValue: String?,
    /** An endpoint and a gateway are stored for this session. */
    val hasEndpoint: Boolean,
    val gateway: GatewayKind?,
    /**
     * Audit D2: the installed distributors to choose from, when there are several and none is this session's current one.
     * Empty otherwise. Nothing is registered while it is not empty.
     */
    val distributorChoices: List<Distributor> = emptyList(),
) {
    companion object {
        val Empty = PushReadings(
            permissionGranted = true,
            installedDistributors = emptyList(),
            storedDistributorValue = null,
            hasEndpoint = false,
            gateway = null,
        )
    }
}

/** M14: every input of the status. */
data class PushStatusInputs(
    /** Null while the verification state is not known yet. */
    val verified: Boolean?,
    val registering: Boolean,
    val readings: PushReadings,
    val lastRegistrationFailure: RegistrationFailureKind?,
    val onlyOwnGateway: Boolean,
    /** Element's "Enable notifications for this device" (Neon audit M14-2). While it is off every push is dropped. */
    val deviceNotificationsEnabled: Boolean = true,
)

/**
 * M14: the push status, from its inputs. All the logic of the status lives here; the service around it only gathers the inputs.
 *
 * Order: not verified (Element registers nothing before), a registration running, notifications turned off for the device, the
 * stored distributor gone, the last registration's failure, not registered at all, the public gateway while the user refuses it,
 * the permission, and then Active.
 */
object PushStatusCalculator {
    fun calculate(inputs: PushStatusInputs): PushStatus {
        val readings = inputs.readings
        when (inputs.verified) {
            null -> return PushStatus.Registering
            false -> return PushStatus.Problem(PushProblem.NotVerified)
            true -> Unit
        }
        if (inputs.registering) return PushStatus.Registering
        if (!inputs.deviceNotificationsEnabled) return PushStatus.Problem(PushProblem.NotificationsPaused)
        val stored = readings.storedDistributorValue
        val storedDistributor = readings.installedDistributors.firstOrNull { it.value == stored }
        if (stored != null && storedDistributor == null) return PushStatus.Problem(PushProblem.DistributorRemoved)
        when (inputs.lastRegistrationFailure) {
            null -> Unit
            RegistrationFailureKind.NoDistributors -> return PushStatus.NotSetUp
            // The session is verified here, so this failure is stale (Neon audit M14-7): it was recorded before the user verified,
            // and the registration that follows verifying is on its way and replaces it.
            RegistrationFailureKind.NotVerified -> return PushStatus.Registering
            RegistrationFailureKind.HomeserverRejected -> return PushStatus.Problem(PushProblem.HomeserverRejected)
            RegistrationFailureKind.GatewayUnreachable -> return PushStatus.Problem(PushProblem.GatewayUnreachable)
            RegistrationFailureKind.NoOwnGateway -> return PushStatus.Problem(PushProblem.NoOwnGateway)
            RegistrationFailureKind.Unknown -> return PushStatus.Problem(PushProblem.Unknown)
            RegistrationFailureKind.DistributorChoiceNeeded -> return PushStatus.NotSetUp
            RegistrationFailureKind.EarlierPusherNotRemoved -> return PushStatus.Problem(PushProblem.EarlierPusherNotRemoved)
        }
        if (storedDistributor == null || !readings.hasEndpoint) return PushStatus.NotSetUp
        if (inputs.onlyOwnGateway && readings.gateway is GatewayKind.Public) return PushStatus.Problem(PushProblem.NoOwnGateway)
        if (!readings.permissionGranted) return PushStatus.Problem(PushProblem.PermissionDenied)
        return PushStatus.Active(distributorName = storedDistributor.name, gateway = readings.gateway)
    }

    /**
     * The inbox banner, for every status without notifications that is not the user's own choice, once the session is verified and
     * unless the user chose "Not now" on the setup screen. A registration that fails is tried again within seconds, so its banner
     * waits until it [failedAgain]. An earlier pusher that could not be removed shows in Settings only: notifications still arrive.
     */
    fun banner(status: PushStatus, verified: Boolean?, notNow: Boolean, failedAgain: Boolean = false): PushBanner? {
        if (verified != true || notNow) return null
        return when (status) {
            PushStatus.NotSetUp -> PushBanner.NotSetUp
            is PushStatus.Problem -> when (status.reason) {
                PushProblem.PermissionDenied -> PushBanner.NotificationsOff
                PushProblem.DistributorRemoved -> PushBanner.DistributorGone
                PushProblem.HomeserverRejected,
                PushProblem.GatewayUnreachable,
                PushProblem.NoOwnGateway,
                PushProblem.Unknown -> PushBanner.Failed.takeIf { failedAgain }
                PushProblem.NotVerified,
                PushProblem.EarlierPusherNotRemoved,
                PushProblem.NotificationsPaused -> null
            }
            is PushStatus.Active,
            PushStatus.Registering -> null
        }
    }

    /** "Own" when the gateway's host is not the default (public) gateway's host. */
    fun gatewayKind(gatewayHost: String, defaultGatewayHost: String): GatewayKind =
        if (gatewayHost.equals(defaultGatewayHost, ignoreCase = true)) GatewayKind.Public(gatewayHost) else GatewayKind.Own(gatewayHost)

    /** True when [readings] hold a stored distributor that is not installed any more. */
    fun distributorRemoved(readings: PushReadings): Boolean {
        val stored = readings.storedDistributorValue ?: return false
        return readings.installedDistributors.none { it.value == stored }
    }
}
