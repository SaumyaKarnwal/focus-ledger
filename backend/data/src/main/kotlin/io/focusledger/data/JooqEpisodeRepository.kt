package io.focusledger.data

import io.focusledger.core.EpisodeId
import io.focusledger.core.RequestId
import io.focusledger.core.ServiceError
import io.focusledger.core.ServiceResult
import io.focusledger.core.UserId
import io.focusledger.core.episode.CreateEpisode
import io.focusledger.core.episode.Emotion
import io.focusledger.core.episode.Episode
import io.focusledger.core.episode.EpisodeField
import io.focusledger.core.episode.EpisodeRepository
import io.focusledger.core.episode.EpisodeTrigger
import io.focusledger.core.episode.EpisodeUpdate
import io.focusledger.core.ledger.IdempotentInsert
import io.focusledger.core.ledger.Period
import io.focusledger.data.jooq.account.Tables.EPISODE
import io.focusledger.data.jooq.account.tables.records.EpisodeRecord
import java.time.Instant
import org.jooq.Field

class JooqEpisodeRepository(private val database: LedgerDatabase) : EpisodeRepository {

    override fun insert(
        userId: UserId,
        requestId: RequestId,
        request: CreateEpisode,
        startedAt: Instant,
    ): ServiceResult<IdempotentInsert<Episode>> = PostgresErrors.mapped {
        val dsl = database.dsl()
        val created =
            dsl.insertInto(EPISODE)
                .set(EPISODE.USER_ID, userId.value)
                .set(EPISODE.REQUEST_ID, requestId.value)
                .set(EPISODE.EMOTION, request.emotion.toDb())
                .set(EPISODE.STARTED_AT, startedAt)
                .set(EPISODE.ENDED_AT, request.endedAt)
                .set(EPISODE.INTENSITY, request.intensity?.toShort())
                .set(EPISODE.TRIGGER, request.trigger?.toDb())
                .set(EPISODE.HELPED, request.helped)
                .set(EPISODE.NOTE, request.note)
                .onConflict(EPISODE.USER_ID, EPISODE.REQUEST_ID)
                .doNothing()
                .returning()
                .fetchOne()
        val inserted =
            created?.let { IdempotentInsert.Created(it.toCore()) }
                ?: IdempotentInsert.Existing(
                    dsl.selectFrom(EPISODE)
                        .where(
                            EPISODE.USER_ID.eq(userId.value),
                            EPISODE.REQUEST_ID.eq(requestId.value),
                        )
                        .fetchSingle()
                        .toCore()
                )
        ServiceResult.Success(inserted)
    }

    override fun find(userId: UserId, episodeId: EpisodeId): Episode? =
        database
            .dsl()
            .selectFrom(EPISODE)
            .where(
                EPISODE.USER_ID.eq(userId.value),
                EPISODE.ID.eq(episodeId.value),
                EPISODE.DELETED_AT.isNull,
            )
            .fetchOne()
            ?.toCore()

    override fun findOpen(userId: UserId): Episode? =
        database
            .dsl()
            .selectFrom(EPISODE)
            .where(
                EPISODE.USER_ID.eq(userId.value),
                EPISODE.ENDED_AT.isNull,
                EPISODE.DELETED_AT.isNull,
            )
            .fetchOne()
            ?.toCore()

    override fun update(
        userId: UserId,
        episodeId: EpisodeId,
        update: EpisodeUpdate,
    ): ServiceResult<Episode> = PostgresErrors.mapped {
        val changes =
            update.mask.associate<EpisodeField, Field<*>, Any?> { episodeField ->
                when (episodeField) {
                    EpisodeField.EMOTION -> EPISODE.EMOTION to update.emotion?.toDb()
                    EpisodeField.STARTED_AT -> EPISODE.STARTED_AT to update.startedAt
                    EpisodeField.ENDED_AT -> EPISODE.ENDED_AT to update.endedAt
                    EpisodeField.INTENSITY -> EPISODE.INTENSITY to update.intensity?.toShort()
                    EpisodeField.TRIGGER -> EPISODE.TRIGGER to update.trigger?.toDb()
                    EpisodeField.HELPED -> EPISODE.HELPED to update.helped
                    EpisodeField.NOTE -> EPISODE.NOTE to update.note
                }
            }
        database
            .dsl()
            .update(EPISODE)
            .set(changes)
            .where(
                EPISODE.USER_ID.eq(userId.value),
                EPISODE.ID.eq(episodeId.value),
                EPISODE.DELETED_AT.isNull,
            )
            .returning()
            .fetchOne()
            ?.let { ServiceResult.Success(it.toCore()) }
            ?: ServiceResult.Failure(
                ServiceError.NotFound(ServiceError.Resource.EPISODE, "episode_id")
            )
    }

    override fun list(userId: UserId, period: Period?): List<Episode> {
        val inPeriod = period?.let {
            EPISODE.STARTED_AT.ge(it.start).and(EPISODE.STARTED_AT.lt(it.end))
        }
        return database
            .dsl()
            .selectFrom(EPISODE)
            .where(EPISODE.USER_ID.eq(userId.value), EPISODE.DELETED_AT.isNull)
            .and(inPeriod?.or(EPISODE.ENDED_AT.isNull) ?: org.jooq.impl.DSL.noCondition())
            .orderBy(EPISODE.STARTED_AT.desc(), EPISODE.ID)
            .fetch()
            .map { it.toCore() }
    }

    override fun delete(userId: UserId, episodeId: EpisodeId): Boolean =
        database
            .dsl()
            .update(EPISODE)
            .set(EPISODE.DELETED_AT, org.jooq.impl.DSL.currentInstant())
            .where(
                EPISODE.USER_ID.eq(userId.value),
                EPISODE.ID.eq(episodeId.value),
                EPISODE.DELETED_AT.isNull,
            )
            .execute() == 1
}

private fun Emotion.toDb(): String = name.lowercase()

private fun EpisodeTrigger.toDb(): String = name.lowercase()

private fun EpisodeRecord.toCore(): Episode =
    Episode(
        id = EpisodeId(id),
        emotion = Emotion.valueOf(emotion.uppercase()),
        startedAt = startedAt,
        endedAt = endedAt,
        intensity = intensity?.toInt(),
        trigger = trigger?.let { EpisodeTrigger.valueOf(it.uppercase()) },
        helped = helped,
        note = note,
        createdAt = createdAt,
    )
