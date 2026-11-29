package io.focusledger.mcp

import io.focusledger.core.RequestId
import io.focusledger.core.ShortcutTokenId
import io.focusledger.core.UserId
import io.focusledger.core.ledger.IdempotentInsert
import io.focusledger.core.shortcut.ShortcutToken
import io.focusledger.core.shortcut.ShortcutTokenRepository
import java.time.Clock
import java.util.UUID

/** Shortcut token rows in memory, with the one-active rule. */
class InMemoryShortcutTokens(private val clock: Clock) : ShortcutTokenRepository {
    private data class Row(
        val userId: UserId,
        val requestId: RequestId,
        val token: ShortcutToken,
        val hash: ByteArray,
        var revoked: Boolean = false,
    )

    private val rows = mutableListOf<Row>()

    override fun issue(
        userId: UserId,
        requestId: RequestId,
        secretHash: ByteArray,
    ): IdempotentInsert<ShortcutToken> {
        rows
            .firstOrNull { it.userId == userId && it.requestId == requestId }
            ?.let {
                return IdempotentInsert.Existing(it.token)
            }
        revokeActive(userId)
        val token = ShortcutToken(ShortcutTokenId(UUID.randomUUID()), clock.instant())
        rows += Row(userId, requestId, token, secretHash)
        return IdempotentInsert.Created(token)
    }

    override fun findActive(userId: UserId): ShortcutToken? =
        rows.firstOrNull { it.userId == userId && !it.revoked }?.token

    override fun activeHash(userId: UserId, tokenId: ShortcutTokenId): ByteArray? =
        rows.firstOrNull { it.userId == userId && it.token.id == tokenId && !it.revoked }?.hash

    override fun revokeActive(userId: UserId) {
        rows.filter { it.userId == userId }.forEach { it.revoked = true }
    }
}
