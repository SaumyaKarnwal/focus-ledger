package io.focusledger.mcp

import io.focusledger.core.EpisodeId
import io.focusledger.core.ServiceError
import io.focusledger.core.ServiceResult
import io.focusledger.core.UserId
import io.focusledger.core.account.Feature
import io.focusledger.core.episode.CreateEpisode
import io.focusledger.core.episode.Episode
import io.focusledger.core.episode.EpisodeField
import io.focusledger.core.episode.EpisodeService
import io.focusledger.core.episode.EpisodeUpdate
import io.focusledger.core.ledger.Period
import java.time.Clock
import java.util.UUID

/** Episodes in memory, with the core's flag check and one-open rule. */
class FakeEpisodes(private val clock: Clock, private val accounts: FakeAccounts) : EpisodeService {
    private val episodes = mutableMapOf<UserId, MutableList<Episode>>()

    fun episodesOf(userId: UserId): List<Episode> = episodes[userId].orEmpty()

    override fun createEpisode(userId: UserId, request: CreateEpisode): ServiceResult<Episode> {
        gate(userId)?.let {
            return it
        }
        val own = episodes.getOrPut(userId) { mutableListOf() }
        if (request.endedAt == null && own.any { it.endedAt == null }) {
            return ServiceResult.Failure(
                ServiceError.FailedPrecondition(ServiceError.Rule.SECOND_OPEN_EPISODE)
            )
        }
        val episode =
            Episode(
                EpisodeId(UUID.randomUUID()),
                request.emotion,
                request.startedAt ?: clock.instant(),
                request.endedAt,
                request.intensity,
                request.trigger,
                request.helped?.trim()?.ifEmpty { null },
                request.note?.trim()?.ifEmpty { null },
                clock.instant(),
            )
        own += episode
        return ServiceResult.Success(episode)
    }

    override fun updateEpisode(
        userId: UserId,
        episodeId: EpisodeId,
        update: EpisodeUpdate,
    ): ServiceResult<Episode> {
        gate(userId)?.let {
            return it
        }
        val own = episodes[userId].orEmpty().toMutableList()
        val index = own.indexOfFirst { it.id == episodeId }
        if (index < 0) {
            return ServiceResult.Failure(
                ServiceError.NotFound(ServiceError.Resource.EPISODE, "episode_id")
            )
        }
        val stored = own[index]
        val changed =
            stored.copy(
                emotion =
                    if (EpisodeField.EMOTION in update.mask) update.emotion!! else stored.emotion,
                startedAt =
                    if (EpisodeField.STARTED_AT in update.mask) update.startedAt!!
                    else stored.startedAt,
                endedAt =
                    if (EpisodeField.ENDED_AT in update.mask) update.endedAt else stored.endedAt,
                intensity =
                    if (EpisodeField.INTENSITY in update.mask) update.intensity
                    else stored.intensity,
                trigger =
                    if (EpisodeField.TRIGGER in update.mask) update.trigger else stored.trigger,
                helped = if (EpisodeField.HELPED in update.mask) update.helped else stored.helped,
                note = if (EpisodeField.NOTE in update.mask) update.note else stored.note,
            )
        own[index] = changed
        episodes[userId] = own
        return ServiceResult.Success(changed)
    }

    override fun deleteEpisode(userId: UserId, episodeId: EpisodeId): ServiceResult<Unit> {
        gate(userId)?.let {
            return it
        }
        val own = episodes[userId] ?: return notFoundEpisode()
        return if (own.removeIf { it.id == episodeId }) ServiceResult.Success(Unit)
        else notFoundEpisode()
    }

    private fun notFoundEpisode(): ServiceResult.Failure =
        ServiceResult.Failure(ServiceError.NotFound(ServiceError.Resource.EPISODE, "episode_id"))

    override fun listEpisodes(userId: UserId, period: Period?): ServiceResult<List<Episode>> =
        gate(userId)
            ?: ServiceResult.Success(
                episodesOf(userId)
                    .filter { episode ->
                        period == null ||
                            episode.endedAt == null ||
                            (!episode.startedAt.isBefore(period.start) &&
                                episode.startedAt.isBefore(period.end))
                    }
                    .sortedByDescending { it.startedAt }
            )

    override fun getOpenEpisode(userId: UserId): ServiceResult<Episode?> =
        gate(userId) ?: ServiceResult.Success(episodesOf(userId).firstOrNull { it.endedAt == null })

    private fun gate(userId: UserId): ServiceResult.Failure? =
        if (Feature.EPISODES in accounts.features[userId].orEmpty()) null
        else ServiceResult.Failure(ServiceError.PermissionDenied(Feature.EPISODES))
}
