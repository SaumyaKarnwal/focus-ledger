package io.focusledger.core.shortcut

import io.focusledger.core.RequestId
import io.focusledger.core.ServiceError
import io.focusledger.core.ServiceResult
import io.focusledger.core.ShortcutTokenId
import io.focusledger.core.UserId
import io.focusledger.core.account.Feature
import io.focusledger.core.account.FeatureRepository
import io.focusledger.core.account.requireFeature
import io.focusledger.core.ledger.IdempotentInsert
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID

/** A token is `<user id>.<token id>.<secret>`. The IDs find the row; only the secret is secret. */
class CoreShortcutTokenService(
    private val tokens: ShortcutTokenRepository,
    private val features: FeatureRepository,
    private val random: SecureRandom = SecureRandom(),
) : ShortcutTokenService {

    override fun createToken(
        userId: UserId,
        requestId: RequestId,
    ): ServiceResult<IssuedShortcutToken> {
        gate(userId)?.let {
            return it
        }
        val secret = ByteArray(SECRET_BYTES).also(random::nextBytes).let(ENCODER::encodeToString)
        return ServiceResult.Success(
            when (val issued = tokens.issue(userId, requestId, sha256(secret))) {
                is IdempotentInsert.Created ->
                    IssuedShortcutToken(
                        issued.row,
                        "${userId.value}.${issued.row.id.value}.$secret",
                    )
                is IdempotentInsert.Existing -> IssuedShortcutToken(issued.row, null)
            }
        )
    }

    override fun getToken(userId: UserId): ServiceResult<ShortcutToken?> =
        gate(userId) ?: ServiceResult.Success(tokens.findActive(userId))

    override fun revokeToken(userId: UserId): ServiceResult<Unit> =
        gate(userId) ?: ServiceResult.Success(tokens.revokeActive(userId))

    override fun authenticate(token: String): ServiceResult<UserId> {
        val parts = token.trim().split('.')
        if (parts.size != 3) return UNAUTHENTICATED
        val userId = uuidOrNull(parts[0])?.let(::UserId) ?: return UNAUTHENTICATED
        val tokenId = uuidOrNull(parts[1])?.let(::ShortcutTokenId) ?: return UNAUTHENTICATED
        val stored = tokens.activeHash(userId, tokenId) ?: return UNAUTHENTICATED
        if (!MessageDigest.isEqual(stored, sha256(parts[2]))) return UNAUTHENTICATED
        return gate(userId) ?: ServiceResult.Success(userId)
    }

    private fun gate(userId: UserId) = features.requireFeature(userId, Feature.SHORTCUT_TOKEN)

    private fun uuidOrNull(text: String): UUID? = runCatching {
        UUID.fromString(text)
    }
        .getOrNull()
        ?.takeIf { it.toString() == text }

    private fun sha256(secret: String): ByteArray =
        MessageDigest.getInstance("SHA-256").digest(secret.toByteArray())

    private companion object {
        const val SECRET_BYTES = 32
        val ENCODER: Base64.Encoder = Base64.getUrlEncoder().withoutPadding()
        val UNAUTHENTICATED = ServiceResult.Failure(ServiceError.Unauthenticated)
    }
}
