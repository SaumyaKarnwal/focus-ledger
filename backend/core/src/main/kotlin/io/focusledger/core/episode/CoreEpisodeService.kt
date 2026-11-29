package io.focusledger.core.episode

import io.focusledger.core.EpisodeId
import io.focusledger.core.Limits
import io.focusledger.core.ServiceError.Resource
import io.focusledger.core.ServiceResult
import io.focusledger.core.UserId
import io.focusledger.core.account.Feature
import io.focusledger.core.account.FeatureRepository
import io.focusledger.core.account.requireFeature
import io.focusledger.core.checkRange
import io.focusledger.core.firstFailure
import io.focusledger.core.flatMap
import io.focusledger.core.invalid
import io.focusledger.core.ledger.IdempotentInsert
import io.focusledger.core.ledger.Period
import io.focusledger.core.notFound
import java.time.Clock
import java.time.Duration
import java.time.Instant

class CoreEpisodeService(
    private val episodes: EpisodeRepository,
    private val features: FeatureRepository,
    private val clock: Clock,
) : EpisodeService {

    override fun createEpisode(userId: UserId, request: CreateEpisode): ServiceResult<Episode> {
        gate(userId)?.let {
            return it
        }
        val now = clock.instant()
        val startedAt = request.startedAt ?: now
        val cleaned = request.copy(helped = clean(request.helped), note = clean(request.note))
        firstFailure(
                { checkNotFuture("started_at", startedAt, now) },
                { request.endedAt?.let { checkEnd(it, startedAt, now) } },
                { checkDetails(cleaned.intensity, cleaned.helped, cleaned.note) },
            )
            ?.let {
                return it
            }
        return episodes.insert(userId, request.requestId, cleaned, startedAt).flatMap { inserted ->
            when (inserted) {
                is IdempotentInsert.Created -> ServiceResult.Success(inserted.row)
                is IdempotentInsert.Existing -> sameAction(request, inserted.row)
            }
        }
    }

    override fun updateEpisode(
        userId: UserId,
        episodeId: EpisodeId,
        update: EpisodeUpdate,
    ): ServiceResult<Episode> {
        gate(userId)?.let {
            return it
        }
        if (update.mask.isEmpty()) return invalid("update_mask", "must name at least one field")
        val stored =
            episodes.find(userId, episodeId) ?: return notFound(Resource.EPISODE, "episode_id")
        val cleaned = update.copy(helped = clean(update.helped), note = clean(update.note))
        firstFailure(
                {
                    if (EpisodeField.EMOTION in update.mask && update.emotion == null) {
                        invalid("emotion", "is required")
                    } else {
                        null
                    }
                },
                { checkTimes(stored, update) },
                {
                    checkDetails(
                        cleaned.intensity.takeIf { EpisodeField.INTENSITY in update.mask },
                        cleaned.helped.takeIf { EpisodeField.HELPED in update.mask },
                        cleaned.note.takeIf { EpisodeField.NOTE in update.mask },
                    )
                },
            )
            ?.let {
                return it
            }
        return episodes.update(userId, episodeId, cleaned)
    }

    override fun deleteEpisode(userId: UserId, episodeId: EpisodeId): ServiceResult<Unit> =
        gate(userId)
            ?: if (episodes.delete(userId, episodeId)) ServiceResult.Success(Unit)
            else notFound(Resource.EPISODE, "episode_id")

    /** The start and the end after the update: both known, the end not before the start. */
    private fun checkTimes(stored: Episode, update: EpisodeUpdate): ServiceResult.Failure? {
        val now = clock.instant()
        val startedAt =
            if (EpisodeField.STARTED_AT in update.mask) {
                update.startedAt ?: return invalid("started_at", "is required")
            } else {
                stored.startedAt
            }
        val endedAt =
            if (EpisodeField.ENDED_AT in update.mask) {
                update.endedAt ?: return invalid("ended_at", "is required to end an episode")
            } else {
                stored.endedAt
            }
        return firstFailure(
            { checkNotFuture("started_at", startedAt, now) },
            { endedAt?.let { checkEnd(it, startedAt, now) } },
        )
    }

    override fun listEpisodes(userId: UserId, period: Period?): ServiceResult<List<Episode>> {
        gate(userId)?.let {
            return it
        }
        if (period != null && !period.start.isBefore(period.end)) {
            return invalid("period", "start must be before end")
        }
        return ServiceResult.Success(episodes.list(userId, period))
    }

    override fun getOpenEpisode(userId: UserId): ServiceResult<Episode?> =
        gate(userId) ?: ServiceResult.Success(episodes.findOpen(userId))

    private fun gate(userId: UserId) = features.requireFeature(userId, Feature.EPISODES)

    /** A repeat compares the fields that never change: the emotion, and a start that was sent. */
    private fun sameAction(request: CreateEpisode, stored: Episode): ServiceResult<Episode> {
        val same =
            stored.emotion == request.emotion &&
                (request.startedAt == null || request.startedAt == stored.startedAt)
        return if (same) ServiceResult.Success(stored)
        else invalid("request_id", "was used for a different request")
    }

    private fun checkNotFuture(field: String, instant: Instant, now: Instant) =
        if (instant.isAfter(now.plus(CLOCK_SKEW))) invalid(field, "must not be in the future")
        else null

    private fun checkEnd(endedAt: Instant, startedAt: Instant, now: Instant) =
        if (endedAt.isBefore(startedAt)) invalid("ended_at", "must not be before started_at")
        else checkNotFuture("ended_at", endedAt, now)

    private fun checkDetails(intensity: Int?, helped: String?, note: String?) =
        firstFailure(
            { intensity?.let { checkRange("intensity", it, Limits.INTENSITY) } },
            { checkLength("helped", helped, Limits.HELPED_LENGTH) },
            { checkLength("note", note, Limits.NOTE_LENGTH) },
        )

    private fun checkLength(field: String, text: String?, max: Int) =
        if (text != null && text.length > max) invalid(field, "must be at most $max characters")
        else null

    /** Blank text means no text. */
    private fun clean(text: String?): String? = text?.trim()?.takeIf { it.isNotEmpty() }

    private companion object {
        /** A phone clock can run a little ahead of the server's. */
        val CLOCK_SKEW: Duration = Duration.ofMinutes(5)
    }
}
