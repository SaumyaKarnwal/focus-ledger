package io.focusledger.grpc

import focusledger.v1.LedgerServiceOuterClass.GetAccountRequest
import focusledger.v1.LedgerServiceOuterClass.UpdateCycleRequest
import focusledger.v1.Model
import io.focusledger.core.UserId
import io.focusledger.core.account.FEATURE_NOT_ENABLED
import io.focusledger.core.account.Feature
import io.focusledger.grpc.RpcTest.Companion.mask
import io.grpc.Status
import io.grpc.StatusRuntimeException
import java.util.UUID
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/**
 * The per-user flags (docs/personal-features.md) and the stopwatch Start that one of them gates.
 */
class FeatureFlagsTest {
    private val server = GrpcTestServer()

    @AfterEach
    fun stop() {
        server.stop()
    }

    @Test
    fun getAccount_withNoFlags_listsNoFeatures() {
        val browser = server.signedIn()

        assertEquals(emptyList<Model.Feature>(), features(browser))
    }

    @Test
    fun getAccount_listsOnlyTheUsersOwnFlags() {
        val userA = server.signedIn()
        val userB = server.signedIn()
        server.services.enable(userIdOf(userA), Feature.STOPWATCH, Feature.EPISODES)

        assertEquals(
            listOf(Model.Feature.FEATURE_STOPWATCH, Model.Feature.FEATURE_EPISODES),
            features(userA),
        )
        assertEquals(emptyList<Model.Feature>(), features(userB))
    }

    @Test
    fun stopwatchStart_withoutTheFlag_isPermissionDenied() {
        val browser = server.signedIn()

        val error =
            assertThrows<StatusRuntimeException> { browser.stub.createCycle(stopwatchStart()) }

        assertEquals(Status.Code.PERMISSION_DENIED, error.status.code)
        assertEquals(FEATURE_NOT_ENABLED, error.status.description)
    }

    @Test
    fun stopwatch_withTheFlag_startsWithPlannedZeroAndStops() {
        val browser = server.signedIn()
        server.services.enable(userIdOf(browser), Feature.STOPWATCH)

        val started = browser.stub.createCycle(stopwatchStart()).cycle
        val stopped =
            browser.stub
                .updateCycle(
                    UpdateCycleRequest.newBuilder()
                        .setCycleId(started.id)
                        .setMinutes(130)
                        .setUpdateMask(mask("minutes"))
                        .build()
                )
                .cycle

        assertEquals(0, started.plannedMinutes)
        assertEquals(false, started.hasMinutes())
        assertEquals(0, stopped.plannedMinutes)
        assertEquals(130, stopped.minutes)
    }

    private fun features(browser: Browser): List<Model.Feature> =
        browser.stub.getAccount(GetAccountRequest.getDefaultInstance()).featuresList

    private fun userIdOf(browser: Browser) =
        UserId(
            UUID.fromString(
                browser.stub.getAccount(GetAccountRequest.getDefaultInstance()).account.id
            )
        )

    private fun stopwatchStart() = RpcTest.start().toBuilder().setPlannedMinutes(0).build()
}
