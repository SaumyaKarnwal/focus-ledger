package io.focusledger.mcp

import io.focusledger.core.EpisodeId
import io.focusledger.core.UserId
import io.focusledger.core.episode.CreateEpisode
import io.focusledger.core.episode.Emotion
import io.focusledger.core.episode.Episode
import io.focusledger.core.episode.EpisodeField
import io.focusledger.core.episode.EpisodeService
import io.focusledger.core.episode.EpisodeTrigger
import io.focusledger.core.episode.EpisodeUpdate
import io.focusledger.core.ledger.Period
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.util.UUID

/** The episode tools (flag "episodes"). Notes are the user's text, returned as data. */
internal class EpisodeTools(
    private val episodes: EpisodeService,
    private val clock: Clock,
    private val newRequestId: () -> UUID,
) {
    fun logEpisode(userId: UserId, arguments: ToolArguments): String {
        val zone = arguments.timeZone()
        val emotion = arguments.emotion()
        val startedAt = arguments.instant("start", zone)
        val endedAt = arguments.instant("end", zone)
        if (endedAt != null && startedAt == null) {
            throw ToolInputException("Give start with end, or leave both out to start now.")
        }
        val request =
            CreateEpisode(
                requestId = arguments.requestId(LOG_EPISODE, newRequestId),
                emotion = emotion,
                startedAt = startedAt,
                endedAt = endedAt,
                intensity = arguments.int("intensity"),
                trigger = arguments.trigger(),
                helped = arguments.string("helped"),
                note = arguments.string("note"),
            )
        val episode = episodes.createEpisode(userId, request).orFail()
        return (if (episode.endedAt == null) "Started " else "Logged ") +
            describe(episode, zone) +
            " episode_id ${episode.id.value}."
    }

    fun endEpisode(userId: UserId, arguments: ToolArguments): String {
        val zone = arguments.timeZone()
        val open =
            episodes.getOpenEpisode(userId).orFail()
                ?: throw ToolInputException(
                    "No episode is open. Use log_episode with start and end."
                )
        val endedAt = arguments.instant("end", zone) ?: clock.instant()
        val intensity = arguments.int("intensity")
        val trigger = arguments.trigger()
        val helped = arguments.string("helped")
        val note = arguments.string("note")
        val update =
            EpisodeUpdate(
                mask =
                    setOfNotNull(
                        EpisodeField.ENDED_AT,
                        EpisodeField.INTENSITY.takeIf { intensity != null },
                        EpisodeField.TRIGGER.takeIf { trigger != null },
                        EpisodeField.HELPED.takeIf { helped != null },
                        EpisodeField.NOTE.takeIf { note != null },
                    ),
                endedAt = endedAt,
                intensity = intensity,
                trigger = trigger,
                helped = helped,
                note = note?.let { added -> open.note?.let { "$it\n\n$added" } ?: added },
            )
        val ended = episodes.updateEpisode(userId, open.id, update).orFail()
        return "Ended " + describe(ended, zone) + " episode_id ${ended.id.value}."
    }

    fun deleteEpisode(userId: UserId, arguments: ToolArguments): String {
        val text = arguments.requiredString("episode_id")
        val episodeId =
            runCatching { EpisodeId(UUID.fromString(text)) }.getOrNull()
                ?: throw ToolInputException(
                    "No episode with episode_id ${quoted(text)}. Call list_episodes to see the IDs."
                )
        episodes.deleteEpisode(userId, episodeId).orFail()
        return "Deleted the episode. It no longer shows in any list."
    }

    fun listEpisodes(userId: UserId, period: Period, label: String, zone: ZoneId): String {
        val now = clock.instant()
        val listed =
            episodes
                .listEpisodes(userId, period)
                .orFail()
                .filter { it.startedAt in period }
                .sortedBy { it.startedAt }
        val phrase = periodPhrase(label)
        if (listed.isEmpty()) return "No episodes for $phrase. Times are in $zone."
        val lines = listed.map { episode ->
            "- " + describe(episode, zone, now) + " episode_id ${episode.id.value}"
        }
        val total = listed.sumOf { minutes(it, now) }
        val summary =
            listOf(
                "${listed.size} episodes, ${formatDuration(total.toInt())} in all.",
                "By emotion: " + counts(listed.map { it.emotion.label }),
                "By trigger: " + counts(listed.map { it.trigger?.label ?: "none given" }),
                "By part of day: " + counts(listed.map { partOfDay(it.startedAt, zone) }),
            )
        return (listOf("Episodes for $phrase (times in $zone):") + lines + summary).joinToString(
            "\n"
        )
    }

    private fun describe(episode: Episode, zone: ZoneId, now: Instant = clock.instant()): String =
        buildString {
            append(episode.emotion.label)
            append(", ${formatLocal(episode.startedAt, zone)}")
            append(episode.endedAt?.let { " to ${formatLocal(it, zone)}" } ?: " (open)")
            append(", ${formatDuration(minutes(episode, now).toInt())}")
            episode.intensity?.let { append(", intensity $it of 5") }
            episode.trigger?.let { append(", trigger ${it.label}") }
            episode.helped?.let { append(", helped: ${quoted(it)}") }
            episode.note?.let { append(", note: ${quoted(it)}") }
            append(".")
        }

    private fun minutes(episode: Episode, now: Instant): Long =
        Duration.between(episode.startedAt, episode.endedAt ?: now).toMinutes().coerceAtLeast(0)

    private fun counts(values: List<String>): String =
        values.groupingBy { it }.eachCount().entries.joinToString(", ") { "${it.key} ${it.value}" }

    private fun partOfDay(instant: Instant, zone: ZoneId): String =
        when (instant.atZone(zone).hour) {
            in 0 until 6 -> "night"
            in 6 until 12 -> "morning"
            in 12 until 18 -> "afternoon"
            else -> "evening"
        }

    private fun ToolArguments.emotion(): Emotion {
        val text = requiredString("emotion").lowercase()
        return Emotion.entries.firstOrNull { it.label == text }
            ?: throw ToolInputException(
                "Unknown emotion ${quoted(text)}. Use ${Emotion.entries.joinToString { it.label }}."
            )
    }

    private fun ToolArguments.trigger(): EpisodeTrigger? {
        val text = string("trigger")?.lowercase() ?: return null
        return EpisodeTrigger.entries.firstOrNull { it.label == text }
            ?: throw ToolInputException(
                "Unknown trigger ${quoted(text)}. Use " +
                    "${EpisodeTrigger.entries.joinToString { it.label }}."
            )
    }
}

internal val Emotion.label: String
    get() = name.lowercase()

internal val EpisodeTrigger.label: String
    get() = name.lowercase()

/** "this week" for the week label, so a line reads "for this week". */
internal fun periodPhrase(label: String): String =
    when (label) {
        "week" -> "this week"
        "period" -> "the period"
        else -> label
    }

/** Minutes as text, with "under 1m" in place of a bare 0. */
internal fun formatDuration(minutes: Int): String =
    if (minutes == 0) "under 1m" else formatMinutes(minutes)
