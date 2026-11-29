package io.focusledger.data

import io.focusledger.core.RequestId
import io.focusledger.core.ShortcutTokenId
import io.focusledger.core.UserId
import io.focusledger.core.ledger.IdempotentInsert
import io.focusledger.core.shortcut.ShortcutToken
import io.focusledger.core.shortcut.ShortcutTokenRepository
import io.focusledger.data.jooq.account.Tables.SHORTCUT_TOKEN
import io.focusledger.data.jooq.account.tables.records.ShortcutTokenRecord
import org.jooq.impl.DSL

class JooqShortcutTokenRepository(private val database: LedgerDatabase) : ShortcutTokenRepository {

    override fun issue(
        userId: UserId,
        requestId: RequestId,
        secretHash: ByteArray,
    ): IdempotentInsert<ShortcutToken> = database.transaction { dsl ->
        val known =
            dsl.selectFrom(SHORTCUT_TOKEN)
                .where(
                    SHORTCUT_TOKEN.USER_ID.eq(userId.value),
                    SHORTCUT_TOKEN.REQUEST_ID.eq(requestId.value),
                )
                .fetchOne()
        if (known != null) {
            IdempotentInsert.Existing(known.toCore())
        } else {
            dsl.update(SHORTCUT_TOKEN)
                .set(SHORTCUT_TOKEN.REVOKED_AT, DSL.currentInstant())
                .where(SHORTCUT_TOKEN.USER_ID.eq(userId.value), SHORTCUT_TOKEN.REVOKED_AT.isNull)
                .execute()
            IdempotentInsert.Created(
                dsl.insertInto(SHORTCUT_TOKEN)
                    .set(SHORTCUT_TOKEN.USER_ID, userId.value)
                    .set(SHORTCUT_TOKEN.REQUEST_ID, requestId.value)
                    .set(SHORTCUT_TOKEN.TOKEN_HASH, secretHash)
                    .returning()
                    .fetchSingle()
                    .toCore()
            )
        }
    }

    override fun findActive(userId: UserId): ShortcutToken? =
        database
            .dsl()
            .selectFrom(SHORTCUT_TOKEN)
            .where(SHORTCUT_TOKEN.USER_ID.eq(userId.value), SHORTCUT_TOKEN.REVOKED_AT.isNull)
            .fetchOne()
            ?.toCore()

    override fun activeHash(userId: UserId, tokenId: ShortcutTokenId): ByteArray? =
        database
            .dsl()
            .select(SHORTCUT_TOKEN.TOKEN_HASH)
            .from(SHORTCUT_TOKEN)
            .where(
                SHORTCUT_TOKEN.USER_ID.eq(userId.value),
                SHORTCUT_TOKEN.ID.eq(tokenId.value),
                SHORTCUT_TOKEN.REVOKED_AT.isNull,
            )
            .fetchOne(SHORTCUT_TOKEN.TOKEN_HASH)

    override fun revokeActive(userId: UserId) {
        database
            .dsl()
            .update(SHORTCUT_TOKEN)
            .set(SHORTCUT_TOKEN.REVOKED_AT, DSL.currentInstant())
            .where(SHORTCUT_TOKEN.USER_ID.eq(userId.value), SHORTCUT_TOKEN.REVOKED_AT.isNull)
            .execute()
    }
}

private fun ShortcutTokenRecord.toCore(): ShortcutToken =
    ShortcutToken(ShortcutTokenId(id), createdAt)
