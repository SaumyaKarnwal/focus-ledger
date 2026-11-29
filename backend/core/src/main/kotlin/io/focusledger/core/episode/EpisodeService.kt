package io.focusledger.core.episode

import io.focusledger.core.EpisodeId
import io.focusledger.core.RequestId
import io.focusledger.core.ServiceResult
import io.focusledger.core.UserId
import io.focusledger.core.ledger.IdempotentInsert
import io.focusledger.core.ledger.Period
import java.time.Instant

/** The emotion episode log. Every function needs the `episodes` flag. */
interface EpisodeService {
    /** A repeat with the same request ID returns the existing episode. */
    fun createEpisode(userId: UserId, request: CreateEpisode): ServiceResult<Episode>

    fun updateEpisode(
        userId: UserId,
        episodeId: EpisodeId,
        update: EpisodeUpdate,
    ): ServiceResult<Episode>

    /** The episodes that started in [period] (null: all time), newest first, and the open one. */
    fun listEpisodes(userId: UserId, period: Period?): ServiceResult<List<Episode>>

    /** The open episode, or null. */
    fun getOpenEpisode(userId: UserId): ServiceResult<Episode?>
}

/**
 * The episode rows of one user. Every function filters by [UserId]. A second open episode gives
 * `FailedPrecondition(SECOND_OPEN_EPISODE)`, and a second end gives
 * `FailedPrecondition(EPISODE_ALREADY_ENDED)`.
 */
interface EpisodeRepository {
    fun insert(
        userId: UserId,
        requestId: RequestId,
        request: CreateEpisode,
        startedAt: Instant,
    ): ServiceResult<IdempotentInsert<Episode>>

    fun find(userId: UserId, episodeId: EpisodeId): Episode?

    fun findOpen(userId: UserId): Episode?

    /** A missing episode gives `NotFound(EPISODE, "episode_id")`. */
    fun update(userId: UserId, episodeId: EpisodeId, update: EpisodeUpdate): ServiceResult<Episode>

    fun list(userId: UserId, period: Period?): List<Episode>
}
