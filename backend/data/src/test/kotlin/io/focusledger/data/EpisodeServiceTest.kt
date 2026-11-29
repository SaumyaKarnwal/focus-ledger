package io.focusledger.data

import io.focusledger.core.EpisodeId
import io.focusledger.core.RequestId
import io.focusledger.core.ServiceError
import io.focusledger.core.ServiceError.Rule
import io.focusledger.core.account.Feature
import io.focusledger.core.episode.CreateEpisode
import io.focusledger.core.episode.Emotion
import io.focusledger.core.episode.EpisodeField
import io.focusledger.core.episode.EpisodeTrigger
import io.focusledger.core.episode.EpisodeUpdate
import io.focusledger.core.ledger.Period
import io.focusledger.data.TestDatabase.CHECK_VIOLATION
import io.focusledger.data.TestDatabase.MIGRATE
import io.focusledger.data.TestDatabase.connectAs
import java.time.Duration
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The episode rules on the real database, as focusledger_app. */
class EpisodeServiceTest {
    private val services = TestServices()
    private val episodes = services.episodes
    private val userId = services.newUser().also { services.enable(it, Feature.EPISODES) }

    @Test
    fun create_withoutTheFlag_isPermissionDenied() {
        val other = services.newUser()

        assertFailure(
            ServiceError.PermissionDenied(Feature.EPISODES),
            episodes.createEpisode(other, start(Emotion.SAD)),
        )
        assertFailure(
            ServiceError.PermissionDenied(Feature.EPISODES),
            episodes.listEpisodes(other, null),
        )
    }

    @Test
    fun create_startsNowAndKeepsTheDetails() {
        val episode =
            episodes
                .createEpisode(
                    userId,
                    start(Emotion.ANXIOUS)
                        .copy(intensity = 4, trigger = EpisodeTrigger.CRITICISM, note = "  why  "),
                )
                .value()

        assertEquals(services.clock.now, episode.startedAt)
        assertNull(episode.endedAt)
        assertEquals(4, episode.intensity)
        assertEquals(EpisodeTrigger.CRITICISM, episode.trigger)
        assertEquals("why", episode.note)
    }

    @Test
    fun create_repeatWithTheSameKey_returnsTheSameEpisode() {
        val request = start(Emotion.HURT)

        val first = episodes.createEpisode(userId, request).value()

        assertEquals(first, episodes.createEpisode(userId, request).value())
        assertFailure(
            ServiceError.InvalidArgument("request_id", "was used for a different request"),
            episodes.createEpisode(userId, request.copy(emotion = Emotion.SAD)),
        )
    }

    @Test
    fun create_secondOpenEpisode_isRejected() {
        episodes.createEpisode(userId, start(Emotion.SAD)).value()

        assertFailure(
            ServiceError.FailedPrecondition(Rule.SECOND_OPEN_EPISODE),
            episodes.createEpisode(userId, start(Emotion.ANGRY)),
        )
    }

    @Test
    fun create_pastEpisodeWithAnEnd_isAcceptedNextToAnOpenOne() {
        episodes.createEpisode(userId, start(Emotion.SAD)).value()
        val past =
            start(Emotion.UPSET)
                .copy(
                    startedAt = services.clock.now.minus(Duration.ofHours(3)),
                    endedAt = services.clock.now.minus(Duration.ofHours(2)),
                )

        assertEquals(Emotion.UPSET, episodes.createEpisode(userId, past).value().emotion)
    }

    @Test
    fun create_endBeforeStart_isInvalid() {
        val request =
            start(Emotion.SAD)
                .copy(
                    startedAt = services.clock.now.minus(Duration.ofHours(1)),
                    endedAt = services.clock.now.minus(Duration.ofHours(2)),
                )

        assertFailure(
            ServiceError.InvalidArgument("ended_at", "must not be before started_at"),
            episodes.createEpisode(userId, request),
        )
    }

    @Test
    fun update_endsOnceAndChangesDetails() {
        val episode = episodes.createEpisode(userId, start(Emotion.OVERWHELMED)).value()
        services.clock.now = services.clock.now.plus(Duration.ofMinutes(40))

        val ended =
            episodes
                .updateEpisode(
                    userId,
                    episode.id,
                    EpisodeUpdate(
                        setOf(EpisodeField.ENDED_AT, EpisodeField.HELPED),
                        endedAt = services.clock.now,
                        helped = "a walk",
                    ),
                )
                .value()

        assertEquals(services.clock.now, ended.endedAt)
        assertEquals("a walk", ended.helped)
        val laterEnd = services.clock.now.plusSeconds(60)
        services.clock.now = laterEnd
        assertEquals(
            laterEnd,
            episodes
                .updateEpisode(
                    userId,
                    episode.id,
                    EpisodeUpdate(setOf(EpisodeField.ENDED_AT), endedAt = laterEnd),
                )
                .value()
                .endedAt,
        )
        val noted =
            episodes
                .updateEpisode(
                    userId,
                    episode.id,
                    EpisodeUpdate(setOf(EpisodeField.NOTE, EpisodeField.HELPED), note = "later"),
                )
                .value()
        assertEquals("later", noted.note)
        assertNull(noted.helped)
    }

    @Test
    fun update_episodeOfAnotherUser_isNotFound() {
        val episode = episodes.createEpisode(userId, start(Emotion.SAD)).value()
        val other = services.newUser().also { services.enable(it, Feature.EPISODES) }

        assertFailure(
            ServiceError.NotFound(ServiceError.Resource.EPISODE, "episode_id"),
            episodes.updateEpisode(other, episode.id, EpisodeUpdate(setOf(EpisodeField.NOTE))),
        )
        assertFailure(
            ServiceError.NotFound(ServiceError.Resource.EPISODE, "episode_id"),
            episodes.updateEpisode(
                userId,
                EpisodeId(UUID.randomUUID()),
                EpisodeUpdate(setOf(EpisodeField.NOTE)),
            ),
        )
        assertEquals(emptyList<Any>(), episodes.listEpisodes(other, null).value())
    }

    @Test
    fun list_returnsThePeriodNewestFirstAndTheOpenEpisode() {
        val now = services.clock.now
        val old =
            episodes
                .createEpisode(
                    userId,
                    start(Emotion.SAD)
                        .copy(
                            startedAt = now.minus(Duration.ofDays(10)),
                            endedAt = now.minus(Duration.ofDays(10)).plusSeconds(600),
                        ),
                )
                .value()
        val recent =
            episodes
                .createEpisode(
                    userId,
                    start(Emotion.ANGRY)
                        .copy(
                            startedAt = now.minus(Duration.ofHours(5)),
                            endedAt = now.minus(Duration.ofHours(4)),
                        ),
                )
                .value()
        val open = episodes.createEpisode(userId, start(Emotion.HURT)).value()

        val week = Period(now.minus(Duration.ofDays(7)), now.minus(Duration.ofHours(1)))

        assertEquals(listOf(open, recent), episodes.listEpisodes(userId, week).value())
        assertEquals(listOf(open, recent, old), episodes.listEpisodes(userId, null).value())
    }

    @Test
    fun update_changesEmotionAndStart_butNotPastTheEnd() {
        val now = services.clock.now
        val episode =
            episodes
                .createEpisode(
                    userId,
                    start(Emotion.SAD)
                        .copy(
                            startedAt = now.minus(Duration.ofHours(2)),
                            endedAt = now.minus(Duration.ofHours(1)),
                        ),
                )
                .value()

        val edited =
            episodes
                .updateEpisode(
                    userId,
                    episode.id,
                    EpisodeUpdate(
                        setOf(EpisodeField.EMOTION, EpisodeField.STARTED_AT),
                        emotion = Emotion.HURT,
                        startedAt = now.minus(Duration.ofMinutes(150)),
                    ),
                )
                .value()

        assertEquals(Emotion.HURT, edited.emotion)
        assertEquals(now.minus(Duration.ofMinutes(150)), edited.startedAt)
        assertFailure(
            ServiceError.InvalidArgument("ended_at", "must not be before started_at"),
            episodes.updateEpisode(
                userId,
                episode.id,
                EpisodeUpdate(
                    setOf(EpisodeField.STARTED_AT),
                    startedAt = now.minus(Duration.ofMinutes(30)),
                ),
            ),
        )
    }

    @Test
    fun delete_hidesTheEpisodeAndFreesTheOpenSlot() {
        val open = episodes.createEpisode(userId, start(Emotion.SAD)).value()

        episodes.deleteEpisode(userId, open.id).value()

        assertEquals(emptyList<Any>(), episodes.listEpisodes(userId, null).value())
        assertNull(episodes.getOpenEpisode(userId).value())
        assertEquals(
            Emotion.ANGRY,
            episodes.createEpisode(userId, start(Emotion.ANGRY)).value().emotion,
        )
        assertFailure(
            ServiceError.NotFound(ServiceError.Resource.EPISODE, "episode_id"),
            episodes.deleteEpisode(userId, open.id),
        )
        assertFailure(
            ServiceError.NotFound(ServiceError.Resource.EPISODE, "episode_id"),
            episodes.updateEpisode(
                userId,
                open.id,
                EpisodeUpdate(setOf(EpisodeField.NOTE), note = "x"),
            ),
        )
    }

    @Test
    fun delete_episodeOfAnotherUser_isNotFoundAndKeepsIt() {
        val episode = episodes.createEpisode(userId, start(Emotion.SAD)).value()
        val other = services.newUser().also { services.enable(it, Feature.EPISODES) }

        assertFailure(
            ServiceError.NotFound(ServiceError.Resource.EPISODE, "episode_id"),
            episodes.deleteEpisode(other, episode.id),
        )
        assertEquals(listOf(episode), episodes.listEpisodes(userId, null).value())
    }

    @Test
    fun database_rejectsRowDeleteAndClearingTheEnd() {
        val now = services.clock.now
        val episode =
            episodes
                .createEpisode(
                    userId,
                    start(Emotion.SAD).copy(startedAt = now.minusSeconds(600), endedAt = now),
                )
                .value()

        connectAs(MIGRATE).use { owner ->
            owner.assertFails(
                CHECK_VIOLATION,
                "UPDATE account.episode SET ended_at = NULL WHERE user_id = ? AND id = ?",
                userId.value,
                episode.id.value,
            )
            owner.assertFails(
                CHECK_VIOLATION,
                "DELETE FROM account.episode WHERE user_id = ? AND id = ?",
                userId.value,
                episode.id.value,
            )
        }
    }

    private fun start(emotion: Emotion) = CreateEpisode(RequestId(UUID.randomUUID()), emotion)
}
