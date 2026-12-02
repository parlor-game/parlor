package com.parlor.app.di

import com.parlor.storage.content.ContentHistoryStore
import com.parlor.storage.content.InMemoryContentHistoryStore
import org.koin.dsl.module

internal val inMemoryContentHistoryModule = module {
    single<ContentHistoryStore> { InMemoryContentHistoryStore() }
}
