package io.focusledger.mcp.shortcut

import io.focusledger.core.RequestId
import io.focusledger.core.ServiceError
import io.focusledger.core.ServiceResult
import io.focusledger.core.UserId
import io.focusledger.core.account.FEATURE_NOT_ENABLED
import io.focusledger.core.episode.CreateEpisode
import io.focusledger.core.episode.Emotion
import io.focusledger.core.episode.Episode
import io.focusledger.core.episode.EpisodeField
import io.focusledger.core.episode.EpisodeService
import io.focusledger.core.episode.EpisodeUpdate
import io.focusledger.core.shortcut.ShortcutTokenService
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject

/**
 * The two calls of the iOS Shortcut (docs/personal-features.md, "The Shortcut endpoint"). Each
 * reply is short plain text that the Shortcut can show. It never echoes the token or the note.
 */
class ShortcutEndpoint(
    private val tokens: ShortcutTokenService,
    private val episodes: EpisodeService,
    private val clock: Clock,
) {
    data class Reply(val status: Int, val text: String)

    private val calls = ConcurrentHashMap<UserId, List<Instant>>()

    /** Starts an episode now. Body: `{"emotion": "anxious", "note": "…", "request_id": "…"}`. */
    fun start(authorization: String?, body: String): Reply =
        withUser(authorization) { userId ->
            val json = parse(body) ?: return@withUser BAD_JSON
            val emotion =
                json.text("emotion")?.lowercase()?.let { name ->
                    Emotion.entries.firstOrNull { it.name.lowercase() == name }
                }
                    ?: return@withUser Reply(
                        400,
                        "Send an emotion: ${Emotion.entries.joinToString { it.name.lowercase() }}.",
                    )
            val requestId =
                json.text("request_id")?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                    ?: UUID.randomUUID()
            val request = CreateEpisode(RequestId(requestId), emotion, note = json.text("note"))
            when (val result = episodes.createEpisode(userId, request)) {
                is ServiceResult.Success -> Reply(200, "Started: ${name(result.value)}.")
                is ServiceResult.Failure -> failure(result.error)
            }
        }

    /** Ends the open episode. Body (optional): `{"note": "…", "intensity": 3}`. */
    fun end(authorization: String?, body: String): Reply =
        withUser(authorization) { userId ->
            val json = if (body.isBlank()) JsonObject(emptyMap()) else parse(body)
            if (json == null) return@withUser BAD_JSON
            val open =
                when (val result = episodes.getOpenEpisode(userId)) {
                    is ServiceResult.Failure -> return@withUser failure(result.error)
                    is ServiceResult.Success ->
                        result.value ?: return@withUser Reply(409, "No episode is open.")
                }
            val note = json.text("note")?.trim()?.takeIf { it.isNotEmpty() }
            val intensity = (json["intensity"] as? JsonPrimitive)?.intOrNull
            val update =
                EpisodeUpdate(
                    mask =
                        setOfNotNull(
                            EpisodeField.ENDED_AT,
                            EpisodeField.NOTE.takeIf { note != null },
                            EpisodeField.INTENSITY.takeIf { intensity != null },
                        ),
                    endedAt = clock.instant(),
                    intensity = intensity,
                    note = note?.let { added -> open.note?.let { "$it\n\n$added" } ?: added },
                )
            when (val result = episodes.updateEpisode(userId, open.id, update)) {
                is ServiceResult.Success -> {
                    val minutes = Duration.between(open.startedAt, clock.instant()).toMinutes()
                    Reply(200, "Ended: ${name(open)} after $minutes min.")
                }
                is ServiceResult.Failure -> failure(result.error)
            }
        }

    private inline fun withUser(authorization: String?, block: (UserId) -> Reply): Reply {
        val token =
            authorization
                ?.takeIf { it.startsWith(BEARER, ignoreCase = true) }
                ?.substring(BEARER.length)
                ?.trim() ?: return Reply(401, "Send the token in the Authorization header.")
        val userId =
            when (val result = tokens.authenticate(token)) {
                is ServiceResult.Success -> result.value
                is ServiceResult.Failure -> return failure(result.error)
            }
        if (!allowCall(userId)) return Reply(429, "Too many calls. Try again later.")
        return block(userId)
    }

    /** At most [CALLS_PER_HOUR] calls per user in any hour. */
    private fun allowCall(userId: UserId): Boolean {
        val now = clock.instant()
        var allowed = false
        calls.compute(userId) { _, previous ->
            val recent = previous.orEmpty().filter { it.isAfter(now.minus(Duration.ofHours(1))) }
            allowed = recent.size < CALLS_PER_HOUR
            if (allowed) recent + now else recent
        }
        return allowed
    }

    private fun failure(error: ServiceError): Reply =
        when (error) {
            ServiceError.Unauthenticated -> Reply(401, "The token is not valid. Make a new one.")
            is ServiceError.PermissionDenied -> Reply(403, FEATURE_NOT_ENABLED)
            is ServiceError.InvalidArgument ->
                Reply(400, "Invalid ${error.field}: ${error.reason}.")
            is ServiceError.FailedPrecondition ->
                when (error.rule) {
                    ServiceError.Rule.SECOND_OPEN_EPISODE ->
                        Reply(409, "An episode is already open. End it first.")
                    ServiceError.Rule.EPISODE_ALREADY_ENDED ->
                        Reply(409, "The episode has already ended.")
                    else -> Reply(409, "The request breaks a rule.")
                }
            is ServiceError.NotFound -> Reply(409, "No episode is open.")
        }

    private fun parse(body: String): JsonObject? = runCatching {
        Json.parseToJsonElement(body).jsonObject
    }
        .getOrNull()

    private fun JsonObject.text(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull

    private fun name(episode: Episode) = episode.emotion.name.lowercase()

    private companion object {
        const val BEARER = "Bearer "
        const val CALLS_PER_HOUR = 60
        val BAD_JSON = Reply(400, "The body must be a JSON object.")
    }
}
