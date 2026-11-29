package io.focusledger.grpc

import focusledger.v1.LedgerServiceOuterClass.CreateEpisodeRequest
import focusledger.v1.LedgerServiceOuterClass.UpdateEpisodeRequest
import focusledger.v1.Model
import io.focusledger.core.EpisodeId
import io.focusledger.core.episode.CreateEpisode
import io.focusledger.core.episode.Emotion
import io.focusledger.core.episode.Episode
import io.focusledger.core.episode.EpisodeField
import io.focusledger.core.episode.EpisodeTrigger
import io.focusledger.core.episode.EpisodeUpdate
import io.focusledger.core.shortcut.ShortcutToken

internal fun episodeId(value: String): EpisodeId = EpisodeId(uuid("episode_id", value))

internal fun Model.Emotion.toCore(): Emotion =
    when (this) {
        Model.Emotion.EMOTION_OVERWHELMED -> Emotion.OVERWHELMED
        Model.Emotion.EMOTION_ANGRY -> Emotion.ANGRY
        Model.Emotion.EMOTION_SAD -> Emotion.SAD
        Model.Emotion.EMOTION_UPSET -> Emotion.UPSET
        Model.Emotion.EMOTION_HURT -> Emotion.HURT
        Model.Emotion.EMOTION_ANXIOUS -> Emotion.ANXIOUS
        Model.Emotion.EMOTION_UNSPECIFIED,
        Model.Emotion.UNRECOGNIZED -> badRequest("emotion", "must be a known emotion")
    }

internal fun Emotion.toProto(): Model.Emotion =
    when (this) {
        Emotion.OVERWHELMED -> Model.Emotion.EMOTION_OVERWHELMED
        Emotion.ANGRY -> Model.Emotion.EMOTION_ANGRY
        Emotion.SAD -> Model.Emotion.EMOTION_SAD
        Emotion.UPSET -> Model.Emotion.EMOTION_UPSET
        Emotion.HURT -> Model.Emotion.EMOTION_HURT
        Emotion.ANXIOUS -> Model.Emotion.EMOTION_ANXIOUS
    }

/** Unspecified means no trigger. */
internal fun Model.EpisodeTrigger.toCore(): EpisodeTrigger? =
    when (this) {
        Model.EpisodeTrigger.EPISODE_TRIGGER_EXCLUSION -> EpisodeTrigger.EXCLUSION
        Model.EpisodeTrigger.EPISODE_TRIGGER_CRITICISM -> EpisodeTrigger.CRITICISM
        Model.EpisodeTrigger.EPISODE_TRIGGER_APPROVAL -> EpisodeTrigger.APPROVAL
        Model.EpisodeTrigger.EPISODE_TRIGGER_WORK_PRESSURE -> EpisodeTrigger.WORK_PRESSURE
        Model.EpisodeTrigger.EPISODE_TRIGGER_OTHER -> EpisodeTrigger.OTHER
        Model.EpisodeTrigger.EPISODE_TRIGGER_UNSPECIFIED -> null
        Model.EpisodeTrigger.UNRECOGNIZED -> badRequest("trigger", "must be a known trigger")
    }

internal fun EpisodeTrigger?.toProto(): Model.EpisodeTrigger =
    when (this) {
        EpisodeTrigger.EXCLUSION -> Model.EpisodeTrigger.EPISODE_TRIGGER_EXCLUSION
        EpisodeTrigger.CRITICISM -> Model.EpisodeTrigger.EPISODE_TRIGGER_CRITICISM
        EpisodeTrigger.APPROVAL -> Model.EpisodeTrigger.EPISODE_TRIGGER_APPROVAL
        EpisodeTrigger.WORK_PRESSURE -> Model.EpisodeTrigger.EPISODE_TRIGGER_WORK_PRESSURE
        EpisodeTrigger.OTHER -> Model.EpisodeTrigger.EPISODE_TRIGGER_OTHER
        null -> Model.EpisodeTrigger.EPISODE_TRIGGER_UNSPECIFIED
    }

internal fun Episode.toProto(): Model.EpisodePb =
    Model.EpisodePb.newBuilder()
        .setId(id.value.toString())
        .setEmotion(emotion.toProto())
        .setStartedAt(startedAt.toProto())
        .setTrigger(trigger.toProto())
        .setHelped(helped.orEmpty())
        .setNote(note.orEmpty())
        .setCreatedAt(createdAt.toProto())
        .also { builder -> endedAt?.let { builder.setEndedAt(it.toProto()) } }
        .also { builder -> intensity?.let { builder.setIntensity(it) } }
        .build()

internal fun CreateEpisodeRequest.toCore(): CreateEpisode =
    CreateEpisode(
        requestId = requestId(requestId),
        emotion = emotion.toCore(),
        startedAt = if (hasStartedAt()) startedAt.toInstant() else null,
        endedAt = if (hasEndedAt()) endedAt.toInstant() else null,
        intensity = if (hasIntensity()) intensity else null,
        trigger = trigger.toCore(),
        helped = helped,
        note = note,
    )

internal fun UpdateEpisodeRequest.toCore(): EpisodeUpdate =
    EpisodeUpdate(
        mask = maskFields(updateMask.pathsList, EPISODE_PATHS),
        emotion = if (emotion == Model.Emotion.EMOTION_UNSPECIFIED) null else emotion.toCore(),
        startedAt = if (hasStartedAt()) startedAt.toInstant() else null,
        endedAt = if (hasEndedAt()) endedAt.toInstant() else null,
        intensity = if (hasIntensity()) intensity else null,
        trigger = trigger.toCore(),
        helped = helped,
        note = note,
    )

private val EPISODE_PATHS =
    mapOf(
        "emotion" to EpisodeField.EMOTION,
        "started_at" to EpisodeField.STARTED_AT,
        "ended_at" to EpisodeField.ENDED_AT,
        "intensity" to EpisodeField.INTENSITY,
        "trigger" to EpisodeField.TRIGGER,
        "helped" to EpisodeField.HELPED,
        "note" to EpisodeField.NOTE,
    )

internal fun ShortcutToken.toProto(): Model.ShortcutTokenPb =
    Model.ShortcutTokenPb.newBuilder()
        .setId(id.value.toString())
        .setCreatedAt(createdAt.toProto())
        .build()
