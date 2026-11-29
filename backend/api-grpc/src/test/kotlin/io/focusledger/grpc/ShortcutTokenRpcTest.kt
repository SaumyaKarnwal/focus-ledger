package io.focusledger.grpc

import focusledger.v1.LedgerServiceOuterClass.CreateShortcutTokenRequest
import focusledger.v1.LedgerServiceOuterClass.GetAccountRequest
import focusledger.v1.LedgerServiceOuterClass.GetShortcutTokenRequest
import focusledger.v1.LedgerServiceOuterClass.RevokeShortcutTokenRequest
import io.focusledger.core.ServiceResult
import io.focusledger.core.UserId
import io.focusledger.core.account.Feature
import io.focusledger.data.TestDatabase
import io.focusledger.data.queryColumn
import io.grpc.Status
import io.grpc.StatusRuntimeException
import java.util.UUID
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

/** The Shortcut token RPCs (docs/personal-features.md, "Shortcut token"). */
class ShortcutTokenRpcTest {
    private val server = GrpcTestServer()

    @AfterEach
    fun stop() {
        server.stop()
    }

    @Test
    fun tokenRpcs_withoutTheFlag_arePermissionDenied() {
        val browser = server.signedIn()

        listOf<() -> Any>(
                { browser.stub.createShortcutToken(create()) },
                { browser.stub.getShortcutToken(GetShortcutTokenRequest.getDefaultInstance()) },
                {
                    browser.stub.revokeShortcutToken(
                        RevokeShortcutTokenRequest.getDefaultInstance()
                    )
                },
            )
            .forEach { call ->
                val error = assertThrows<StatusRuntimeException> { call() }
                assertEquals(Status.Code.PERMISSION_DENIED, error.status.code)
            }
    }

    @Test
    fun create_returnsTheSecretOnceAndStoresOnlyItsHash() {
        val (browser, userId) = withFlag()
        val request = create()

        val first = browser.stub.createShortcutToken(request)
        val repeat = browser.stub.createShortcutToken(request)

        assertTrue(first.secret.startsWith("${userId.value}.${first.shortcutToken.id}."))
        assertEquals("", repeat.secret)
        assertEquals(first.shortcutToken, repeat.shortcutToken)
        assertEquals(
            first.shortcutToken,
            browser.stub
                .getShortcutToken(GetShortcutTokenRequest.getDefaultInstance())
                .shortcutToken,
        )
        assertEquals(
            ServiceResult.Success(userId),
            server.services.shortcutTokens.authenticate(first.secret),
        )
        val stored =
            TestDatabase.connectAs(TestDatabase.MIGRATE).use {
                it.queryColumn(
                    "SELECT encode(token_hash, 'escape') FROM account.shortcut_token WHERE user_id = ?",
                    userId.value,
                )
            }
        assertFalse(stored.any { it?.contains(first.secret.substringAfterLast('.')) == true })
    }

    @Test
    fun newToken_revokesTheOldOne_andRevokeEndsIt() {
        val (browser, _) = withFlag()
        val old = browser.stub.createShortcutToken(create()).secret
        val new = browser.stub.createShortcutToken(create()).secret

        assertEquals(
            ServiceResult.Failure(io.focusledger.core.ServiceError.Unauthenticated),
            server.services.shortcutTokens.authenticate(old),
        )
        browser.stub.revokeShortcutToken(RevokeShortcutTokenRequest.getDefaultInstance())

        assertFalse(
            browser.stub
                .getShortcutToken(GetShortcutTokenRequest.getDefaultInstance())
                .hasShortcutToken()
        )
        assertEquals(
            ServiceResult.Failure(io.focusledger.core.ServiceError.Unauthenticated),
            server.services.shortcutTokens.authenticate(new),
        )
    }

    @Test
    fun userIsolation_tokenOfA_isNotBsAndBsRevokeLeavesItActive() {
        val (userA, _) = withFlag()
        val (userB, _) = withFlag()
        val tokenA = userA.stub.createShortcutToken(create())

        userB.stub.revokeShortcutToken(RevokeShortcutTokenRequest.getDefaultInstance())

        assertFalse(
            userB.stub
                .getShortcutToken(GetShortcutTokenRequest.getDefaultInstance())
                .hasShortcutToken()
        )
        assertEquals(
            tokenA.shortcutToken,
            userA.stub.getShortcutToken(GetShortcutTokenRequest.getDefaultInstance()).shortcutToken,
        )
    }

    private fun withFlag(): Pair<Browser, UserId> {
        val browser = server.signedIn()
        val userId =
            UserId(
                UUID.fromString(
                    browser.stub.getAccount(GetAccountRequest.getDefaultInstance()).account.id
                )
            )
        server.services.enable(userId, Feature.SHORTCUT_TOKEN)
        return browser to userId
    }

    private fun create() =
        CreateShortcutTokenRequest.newBuilder().setRequestId(UUID.randomUUID().toString()).build()
}
