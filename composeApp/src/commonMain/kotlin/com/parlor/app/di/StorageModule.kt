package com.parlor.app.di

import com.parlor.app.shell.profile.ProfileCompletionRecorder
import com.parlor.session.profile.MatchCompletionObserver
import com.parlor.storage.profile.PersistentProfileStatsStore
import com.parlor.storage.profile.ProfileStatsStore
import com.parlor.storage.snapshot.FileBackedSnapshotStore
import com.parlor.storage.snapshot.SnapshotStore
import kotlinx.serialization.json.Json
import org.koin.core.module.Module
import org.koin.dsl.module

/**
 * Shared snapshot-store binding.
 *
 * The platform module supplies the protected file-system implementation and
 * [coreModule] supplies the strict [Json] instance. Game-owned snapshot codecs
 * and writers validate and persist through this common [SnapshotStore].
 */
val storageModule: Module = module {
    single<ProfileStatsStore> { PersistentProfileStatsStore(get()) }
    single<MatchCompletionObserver> { ProfileCompletionRecorder(get()) }
    single<SnapshotStore> {
        FileBackedSnapshotStore(
            fileSystem = get(),
            json = get<Json>(),
        )
    }
}
