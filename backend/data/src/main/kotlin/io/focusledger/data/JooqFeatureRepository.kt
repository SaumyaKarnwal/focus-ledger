package io.focusledger.data

import io.focusledger.core.UserId
import io.focusledger.core.account.Feature
import io.focusledger.core.account.FeatureRepository
import io.focusledger.data.jooq.account.Tables.USER_FEATURE

class JooqFeatureRepository(private val database: LedgerDatabase) : FeatureRepository {

    /** Ignores a flag name that this build does not know, so a newer row never fails a read. */
    override fun features(userId: UserId): Set<Feature> =
        database
            .dsl()
            .select(USER_FEATURE.FEATURE)
            .from(USER_FEATURE)
            .where(USER_FEATURE.USER_ID.eq(userId.value))
            .fetch(USER_FEATURE.FEATURE)
            .mapNotNull { name -> Feature.entries.firstOrNull { it.name.lowercase() == name } }
            .toSet()
}
