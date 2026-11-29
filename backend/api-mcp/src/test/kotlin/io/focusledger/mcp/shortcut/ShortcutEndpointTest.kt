package io.focusledger.mcp.shortcut

import io.focusledger.core.RequestId
import io.focusledger.core.ServiceResult
import io.focusledger.core.UserId
import io.focusledger.core.account.Feature
import io.focusledger.core.account.FeatureRepository
import io.focusledger.core.episode.Emotion
import io.focusledger.core.shortcut.CoreShortcutTokenService
import io.focusledger.mcp.FakeAccounts
import io.focusledger.mcp.FakeEpisodes
import io.focusledger.mcp.InMemoryShortcutTokens
import io.focusledger.mcp.TestClock
import java.time.Duration
import java.time.Instant
import java.util.UUID
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class ShortcutEndpointTest {
    private val clock = TestClock(Instant.parse("2026-11-29T08:00:00Z"))
    private val accounts = FakeAccounts()
    private val episodes = FakeEpisodes(clock, accounts)
    private val tokens =
        CoreShortcutTokenService(
            InMemoryShortcutTokens(clock),
            FeatureRepository { accounts.features[it].orEmpty() },
        )
    private val endpoint = ShortcutEndpoint(tokens, episodes, clock)
    private val owner = UserId(UUID.randomUUID())

    private fun tokenFor(userId: UserId, vararg flags: Feature): String {
        accounts.features[userId] = flags.toSet()
        val issued = tokens.createToken(userId, RequestId(UUID.randomUUID()))
        return "Bearer " + (issued as ServiceResult.Success).value.secret
    }

    @Test
    fun startThenEnd_logsOneEpisodeWithTheNotes() {
        val auth = tokenFor(owner, Feature.SHORTCUT_TOKEN, Feature.EPISODES)

        val started = endpoint.start(auth, """{"emotion": "Anxious", "note": "the review"}""")
        clock.now = clock.now.plus(Duration.ofMinutes(25))
        val ended = endpoint.end(auth, """{"note": "a walk helped", "intensity": 3}""")

        assertEquals(ShortcutEndpoint.Reply(200, "Started: anxious."), started)
        assertEquals(ShortcutEndpoint.Reply(200, "Ended: anxious after 25 min."), ended)
        val episode = episodes.episodesOf(owner).single()
        assertEquals(Emotion.ANXIOUS, episode.emotion)
        assertEquals("the review\n\na walk helped", episode.note)
        assertEquals(3, episode.intensity)
        assertEquals(clock.now, episode.endedAt)
    }

    @Test
    fun secondStart_whileOpen_isConflict() {
        val auth = tokenFor(owner, Feature.SHORTCUT_TOKEN, Feature.EPISODES)
        endpoint.start(auth, """{"emotion": "sad"}""")

        assertEquals(409, endpoint.start(auth, """{"emotion": "hurt"}""").status)
    }

    @Test
    fun end_withNothingOpen_isConflict() {
        val auth = tokenFor(owner, Feature.SHORTCUT_TOKEN, Feature.EPISODES)

        assertEquals(ShortcutEndpoint.Reply(409, "No episode is open."), endpoint.end(auth, ""))
    }

    @Test
    fun badTokens_areUnauthorized() {
        val auth = tokenFor(owner, Feature.SHORTCUT_TOKEN, Feature.EPISODES)
        val tampered = auth.dropLast(2) + "xx"

        assertEquals(401, endpoint.start(null, """{"emotion": "sad"}""").status)
        assertEquals(401, endpoint.start("Bearer nonsense", """{"emotion": "sad"}""").status)
        assertEquals(401, endpoint.start(tampered, """{"emotion": "sad"}""").status)
        assertEquals(emptyList<Any>(), episodes.episodesOf(owner))
    }

    @Test
    fun revokedOrReplacedToken_isUnauthorized() {
        val first = tokenFor(owner, Feature.SHORTCUT_TOKEN, Feature.EPISODES)
        val second = tokenFor(owner, Feature.SHORTCUT_TOKEN, Feature.EPISODES)

        assertEquals(401, endpoint.start(first, """{"emotion": "sad"}""").status)
        tokens.revokeToken(owner)
        assertEquals(401, endpoint.start(second, """{"emotion": "sad"}""").status)
    }

    @Test
    fun withoutTheEpisodesFlag_isForbidden() {
        val auth = tokenFor(owner, Feature.SHORTCUT_TOKEN)

        assertEquals(403, endpoint.start(auth, """{"emotion": "sad"}""").status)
    }

    @Test
    fun tokenFlagTurnedOff_isForbidden() {
        val auth = tokenFor(owner, Feature.SHORTCUT_TOKEN, Feature.EPISODES)
        accounts.features[owner] = setOf(Feature.EPISODES)

        assertEquals(403, endpoint.start(auth, """{"emotion": "sad"}""").status)
    }

    @Test
    fun unknownEmotionOrBadJson_isBadRequest() {
        val auth = tokenFor(owner, Feature.SHORTCUT_TOKEN, Feature.EPISODES)

        assertEquals(400, endpoint.start(auth, """{"emotion": "bored"}""").status)
        assertEquals(400, endpoint.start(auth, "not json").status)
    }

    @Test
    fun moreThanSixtyCallsInAnHour_areLimited() {
        val auth = tokenFor(owner, Feature.SHORTCUT_TOKEN, Feature.EPISODES)
        repeat(60) { endpoint.end(auth, "") }

        assertEquals(429, endpoint.end(auth, "").status)
        clock.now = clock.now.plus(Duration.ofMinutes(61))
        assertEquals(409, endpoint.end(auth, "").status)
    }

    @Test
    fun tokenOfOneUser_neverReachesAnother() {
        val other = UserId(UUID.randomUUID())
        val auth = tokenFor(owner, Feature.SHORTCUT_TOKEN, Feature.EPISODES)
        accounts.features[other] = setOf(Feature.SHORTCUT_TOKEN, Feature.EPISODES)

        endpoint.start(auth, """{"emotion": "sad"}""")

        assertEquals(emptyList<Any>(), episodes.episodesOf(other))
        assertNull(tokens.getToken(other).let { (it as ServiceResult.Success).value })
    }
}
