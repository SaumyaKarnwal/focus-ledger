package io.focusledger.core.account

import io.focusledger.core.ServiceError
import io.focusledger.core.ServiceResult
import io.focusledger.core.UserId

/** A feature that is on only for the users who have its flag (docs/personal-features.md). */
enum class Feature {
    STOPWATCH,
    EPISODES,
    MOBILE,
    SHORTCUT_TOKEN,
}

/** The text that every adapter returns for a gated call without its flag. */
const val FEATURE_NOT_ENABLED = "This feature is not enabled for this account."

/** The flags of one user. The app can only read them; the owner adds them with SQL. */
fun interface FeatureRepository {
    fun features(userId: UserId): Set<Feature>
}

/** A [ServiceError.PermissionDenied] failure when [userId] lacks [feature], or null. */
fun FeatureRepository.requireFeature(userId: UserId, feature: Feature): ServiceResult.Failure? =
    if (feature in features(userId)) null
    else ServiceResult.Failure(ServiceError.PermissionDenied(feature))
