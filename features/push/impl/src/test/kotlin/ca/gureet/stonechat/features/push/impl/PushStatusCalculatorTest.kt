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
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import io.element.android.libraries.pushproviders.api.Distributor
import org.junit.Test

private val ntfy = Distributor(value = "io.heckel.ntfy", name = "ntfy")
private val other = Distributor(value = "org.example.sunup", name = "Sunup")
private val own = GatewayKind.Own("ntfy.example.org")
private val public = GatewayKind.Public("matrix.gateway.unifiedpush.org")

private fun readings(
    permissionGranted: Boolean = true,
    installed: List<Distributor> = listOf(ntfy),
    stored: String? = ntfy.value,
    hasEndpoint: Boolean = true,
    gateway: GatewayKind? = own,
) = PushReadings(
    permissionGranted = permissionGranted,
    installedDistributors = installed,
    storedDistributorValue = stored,
    hasEndpoint = hasEndpoint,
    gateway = gateway,
)

private fun status(
    verified: Boolean? = true,
    registering: Boolean = false,
    readings: PushReadings = readings(),
    failure: RegistrationFailureKind? = null,
    onlyOwnGateway: Boolean = false,
    deviceNotificationsEnabled: Boolean = true,
) = PushStatusCalculator.calculate(
    PushStatusInputs(
        verified = verified,
        registering = registering,
        readings = readings,
        lastRegistrationFailure = failure,
        onlyOwnGateway = onlyOwnGateway,
        deviceNotificationsEnabled = deviceNotificationsEnabled,
    )
)

class PushStatusCalculatorTest {
    @Test
    fun `several distributors and none chosen is not set up, with the banner`() {
        val choosing = readings(installed = listOf(ntfy, other), stored = null, hasEndpoint = false, gateway = null)
        val status = status(readings = choosing, failure = RegistrationFailureKind.DistributorChoiceNeeded)
        assertThat(status).isEqualTo(PushStatus.NotSetUp)
        assertThat(PushStatusCalculator.banner(status, verified = true, notNow = false)).isEqualTo(PushBanner.NotSetUp)
    }

    @Test
    fun `an earlier pusher that could not be removed is a problem of its own`() {
        assertThat(status(readings = readings(gateway = public), failure = RegistrationFailureKind.EarlierPusherNotRemoved, onlyOwnGateway = true))
            .isEqualTo(PushStatus.Problem(PushProblem.EarlierPusherNotRemoved))
    }

    @Test
    fun `no distributor installed is not set up`() {
        assertThat(
            status(
                readings = readings(installed = emptyList(), stored = null, hasEndpoint = false, gateway = null),
                failure = RegistrationFailureKind.NoDistributors
            )
        )
            .isEqualTo(PushStatus.NotSetUp)
        assertThat(status(readings = readings(installed = emptyList(), stored = null, hasEndpoint = false, gateway = null)))
            .isEqualTo(PushStatus.NotSetUp)
    }

    @Test
    fun `a distributor but no endpoint yet is not set up`() {
        assertThat(status(readings = readings(stored = null, hasEndpoint = false, gateway = null))).isEqualTo(PushStatus.NotSetUp)
        assertThat(status(readings = readings(hasEndpoint = false, gateway = null))).isEqualTo(PushStatus.NotSetUp)
    }

    @Test
    fun `registered through the endpoint's own gateway`() {
        assertThat(status()).isEqualTo(PushStatus.Active("ntfy", own))
    }

    @Test
    fun `registered through the public gateway`() {
        assertThat(status(readings = readings(gateway = public))).isEqualTo(PushStatus.Active("ntfy", public))
    }

    @Test
    fun `another distributor is named by its own label`() {
        assertThat(status(readings = readings(installed = listOf(other), stored = other.value)))
            .isEqualTo(PushStatus.Active("Sunup", own))
    }

    @Test
    fun `the distributor uninstalled after registering`() {
        assertThat(status(readings = readings(installed = emptyList()))).isEqualTo(PushStatus.Problem(PushProblem.DistributorRemoved))
        assertThat(status(readings = readings(installed = listOf(other)))).isEqualTo(PushStatus.Problem(PushProblem.DistributorRemoved))
        // Even when the next registration then finds no distributor.
        assertThat(status(readings = readings(installed = emptyList()), failure = RegistrationFailureKind.NoDistributors))
            .isEqualTo(PushStatus.Problem(PushProblem.DistributorRemoved))
    }

    @Test
    fun `the permission off`() {
        assertThat(status(readings = readings(permissionGranted = false))).isEqualTo(PushStatus.Problem(PushProblem.PermissionDenied))
    }

    @Test
    fun `not set up comes before the permission`() {
        assertThat(status(readings = readings(permissionGranted = false, installed = emptyList(), stored = null, hasEndpoint = false, gateway = null)))
            .isEqualTo(PushStatus.NotSetUp)
    }

    @Test
    fun `not verified`() {
        assertThat(status(verified = false)).isEqualTo(PushStatus.Problem(PushProblem.NotVerified))
        assertThat(status(verified = false, registering = true)).isEqualTo(PushStatus.Problem(PushProblem.NotVerified))
    }

    @Test
    fun `the verification state not known yet, or a registration running, is setting up`() {
        assertThat(status(verified = null)).isEqualTo(PushStatus.Registering)
        assertThat(status(registering = true)).isEqualTo(PushStatus.Registering)
        assertThat(status(registering = true, failure = RegistrationFailureKind.HomeserverRejected)).isEqualTo(PushStatus.Registering)
    }

    @Test
    fun `the switch on with no own gateway`() {
        assertThat(status(failure = RegistrationFailureKind.NoOwnGateway, onlyOwnGateway = true, readings = readings(hasEndpoint = false, gateway = null)))
            .isEqualTo(PushStatus.Problem(PushProblem.NoOwnGateway))
        // Registered through the public gateway before the switch was turned on.
        assertThat(status(onlyOwnGateway = true, readings = readings(gateway = public))).isEqualTo(PushStatus.Problem(PushProblem.NoOwnGateway))
        // The own gateway is fine with the switch on.
        assertThat(status(onlyOwnGateway = true)).isEqualTo(PushStatus.Active("ntfy", own))
    }

    @Test
    fun `the push server unreachable with the switch on`() {
        assertThat(status(failure = RegistrationFailureKind.GatewayUnreachable, onlyOwnGateway = true))
            .isEqualTo(PushStatus.Problem(PushProblem.GatewayUnreachable))
    }

    @Test
    fun `the homeserver refused, and an unknown failure`() {
        assertThat(status(failure = RegistrationFailureKind.HomeserverRejected)).isEqualTo(PushStatus.Problem(PushProblem.HomeserverRejected))
        assertThat(status(failure = RegistrationFailureKind.Unknown)).isEqualTo(PushStatus.Problem(PushProblem.Unknown))
    }

    @Test
    fun `a failure recorded then a later success clears it`() {
        assertThat(status(failure = RegistrationFailureKind.HomeserverRejected)).isEqualTo(PushStatus.Problem(PushProblem.HomeserverRejected))
        assertThat(status(failure = null)).isEqualTo(PushStatus.Active("ntfy", own))
    }

    @Test
    fun `no status carries a URL`() {
        val statuses = listOf(
            status(),
            status(readings = readings(gateway = public)),
            status(failure = RegistrationFailureKind.NoOwnGateway),
            status(readings = readings(installed = emptyList())),
        )
        statuses.forEach { assertThat(it.toString()).doesNotContain("://") }
    }

    @Test
    fun `the gateway kind is own unless its host is the default gateway's`() {
        assertThat(PushStatusCalculator.gatewayKind("ntfy.example.org", "matrix.gateway.unifiedpush.org")).isEqualTo(own)
        assertThat(PushStatusCalculator.gatewayKind("matrix.gateway.unifiedpush.org", "matrix.gateway.unifiedpush.org")).isEqualTo(public)
        assertThat(PushStatusCalculator.gatewayKind("Matrix.Gateway.UnifiedPush.org", "matrix.gateway.unifiedpush.org"))
            .isInstanceOf(GatewayKind.Public::class.java)
    }

    @Test
    fun `the banner`() {
        val notSetUp = PushStatus.NotSetUp
        assertThat(PushStatusCalculator.banner(notSetUp, verified = true, notNow = false)).isEqualTo(PushBanner.NotSetUp)
        assertThat(PushStatusCalculator.banner(notSetUp, verified = true, notNow = true)).isNull()
        assertThat(PushStatusCalculator.banner(notSetUp, verified = false, notNow = false)).isNull()
        assertThat(PushStatusCalculator.banner(notSetUp, verified = null, notNow = false)).isNull()
        assertThat(PushStatusCalculator.banner(PushStatus.Problem(PushProblem.PermissionDenied), verified = true, notNow = false))
            .isEqualTo(PushBanner.NotificationsOff)
        assertThat(PushStatusCalculator.banner(PushStatus.Problem(PushProblem.DistributorRemoved), verified = true, notNow = false))
            .isEqualTo(PushBanner.DistributorGone)
        assertThat(PushStatusCalculator.banner(PushStatus.Problem(PushProblem.NoOwnGateway), verified = true, notNow = false)).isNull()
        assertThat(PushStatusCalculator.banner(PushStatus.Problem(PushProblem.HomeserverRejected), verified = true, notNow = false)).isNull()
        assertThat(PushStatusCalculator.banner(PushStatus.Active("ntfy", own), verified = true, notNow = false)).isNull()
        assertThat(PushStatusCalculator.banner(PushStatus.Registering, verified = true, notNow = false)).isNull()
    }

    @Test
    fun `a registration that failed again has a banner when no notifications arrive because of it`() {
        val failing = setOf(PushProblem.HomeserverRejected, PushProblem.GatewayUnreachable, PushProblem.NoOwnGateway, PushProblem.Unknown)
        PushProblem.entries.forEach { problem ->
            val status = PushStatus.Problem(problem)
            val once = PushStatusCalculator.banner(status, verified = true, notNow = false, failedAgain = false)
            val again = PushStatusCalculator.banner(status, verified = true, notNow = false, failedAgain = true)
            if (problem in failing) {
                assertWithMessage(problem.name).that(once).isNull()
                assertWithMessage(problem.name).that(again).isEqualTo(PushBanner.Failed)
            } else {
                assertWithMessage(problem.name).that(again).isEqualTo(once)
            }
            assertWithMessage(problem.name).that(PushStatusCalculator.banner(status, verified = true, notNow = true, failedAgain = true)).isNull()
        }
    }

    // Neon audit M14-2.
    @Test
    fun `notifications turned off for the device are a problem, never active, and have no banner`() {
        val paused = status(deviceNotificationsEnabled = false)
        assertThat(paused).isEqualTo(PushStatus.Problem(PushProblem.NotificationsPaused))
        assertThat(PushStatusCalculator.banner(paused, verified = true, notNow = false)).isNull()
        // Element removed the pusher, so nothing is stored either; the status is the same, not "not set up".
        assertThat(
            status(readings = readings(stored = null, hasEndpoint = false, gateway = null), deviceNotificationsEnabled = false)
        ).isEqualTo(PushStatus.Problem(PushProblem.NotificationsPaused))
    }

    @Test
    fun `a registration running, or a session not verified, comes before the paused notifications`() {
        assertThat(status(registering = true, deviceNotificationsEnabled = false)).isEqualTo(PushStatus.Registering)
        assertThat(status(verified = false, deviceNotificationsEnabled = false)).isEqualTo(PushStatus.Problem(PushProblem.NotVerified))
    }

    // Neon audit M14-7.
    @Test
    fun `a not verified failure recorded before the session was verified is not shown once it is`() {
        assertThat(status(verified = true, failure = RegistrationFailureKind.NotVerified, readings = readings(hasEndpoint = false, gateway = null)))
            .isEqualTo(PushStatus.Registering)
    }

    // Neon audit M14-4.
    @Test
    fun `a stored distributor that is not installed is removed, one that is installed or none is not`() {
        assertThat(PushStatusCalculator.distributorRemoved(readings(installed = emptyList()))).isTrue()
        assertThat(PushStatusCalculator.distributorRemoved(readings(installed = listOf(other)))).isTrue()
        assertThat(PushStatusCalculator.distributorRemoved(readings())).isFalse()
        assertThat(PushStatusCalculator.distributorRemoved(readings(stored = null, hasEndpoint = false, gateway = null))).isFalse()
    }
}
