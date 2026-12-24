package com.parlor.games.ghamza.di

import com.parlor.games.ghamza.GhamzaDefinition
import com.parlor.games.ghamza.GhamzaGamePlugin
import org.koin.dsl.module

val ghamzaModule = module {
    single { GhamzaDefinition() }
    single { GhamzaGamePlugin(get()) }
}
