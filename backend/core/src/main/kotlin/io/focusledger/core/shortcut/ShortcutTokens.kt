package io.focusledger.core.shortcut

import io.focusledger.core.RequestId
import io.focusledger.core.ServiceResult
import io.focusledger.core.ShortcutTokenId
import io.focusledger.core.UserId
import io.focusledger.core.ledger.IdempotentInsert
import java.time.Instant

/** The public part of a Shortcut token. */
data class ShortcutToken(val id: ShortcutTokenId, val createdAt: Instant)

/** A token as the create call returns it. [secret] is the whole token, null on a repeat. */
data class IssuedShortcutToken(val token: ShortcutToken, val secret: String?)

/**
 * The narrow token of the iOS Shortcut (docs/personal-features.md). It can only start and end
 * episodes, through the Shortcut endpoint. The token RPCs need the `shortcut_token` flag.
 */
interface ShortcutTokenService {
    /** Revokes the active token and makes a new one. */
    fun createToken(userId: UserId, requestId: RequestId): ServiceResult<IssuedShortcutToken>

    /** The active token, or null. */
    fun getToken(userId: UserId): ServiceResult<ShortcutToken?>

    /** Revokes the active token. With none, it does nothing. */
    fun revokeToken(userId: UserId): ServiceResult<Unit>

    /**
     * The user of an active token. `Unauthenticated` for a bad or revoked token, and
     * `PermissionDenied` when the user lacks the `shortcut_token` flag.
     */
    fun authenticate(token: String): ServiceResult<UserId>
}

/** The token rows of one user. Every function filters by [UserId]. */
interface ShortcutTokenRepository {
    /**
     * In one transaction: a known [requestId] returns its row as `Existing`; otherwise the active
     * token is revoked and a new row with [secretHash] is inserted.
     */
    fun issue(
        userId: UserId,
        requestId: RequestId,
        secretHash: ByteArray,
    ): IdempotentInsert<ShortcutToken>

    fun findActive(userId: UserId): ShortcutToken?

    /** The hash of the token with [tokenId] when it is active, or null. */
    fun activeHash(userId: UserId, tokenId: ShortcutTokenId): ByteArray?

    fun revokeActive(userId: UserId)
}
