package io.focusledger.core.episode

import io.focusledger.core.EpisodeId
import io.focusledger.core.RequestId
import java.time.Instant

enum class Emotion {
    OVERWHELMED,
    ANGRY,
    SAD,
    UPSET,
    HURT,
    ANXIOUS,
}

enum class EpisodeTrigger {
    EXCLUSION,
    CRITICISM,
    APPROVAL,
    WORK_PRESSURE,
    OTHER,
}

/** One emotional episode. The text fields are null when the user gave none. */
data class Episode(
    val id: EpisodeId,
    val emotion: Emotion,
    val startedAt: Instant,
    /** Null means the episode is open. */
    val endedAt: Instant?,
    val intensity: Int?,
    val trigger: EpisodeTrigger?,
    val helped: String?,
    val note: String?,
    val createdAt: Instant,
)

data class CreateEpisode(
    val requestId: RequestId,
    val emotion: Emotion,
    /** Null means now, by the server clock. */
    val startedAt: Instant? = null,
    val endedAt: Instant? = null,
    val intensity: Int? = null,
    val trigger: EpisodeTrigger? = null,
    val helped: String? = null,
    val note: String? = null,
)

/** The episode fields that can change. The emotion and the start never change. */
enum class EpisodeField {
    ENDED_AT,
    INTENSITY,
    TRIGGER,
    HELPED,
    NOTE,
}

/**
 * One episode update: the fields in [mask] change to the values here. A null value clears the
 * field, except [endedAt], which is set once and never cleared.
 */
data class EpisodeUpdate(
    val mask: Set<EpisodeField>,
    val endedAt: Instant? = null,
    val intensity: Int? = null,
    val trigger: EpisodeTrigger? = null,
    val helped: String? = null,
    val note: String? = null,
)
