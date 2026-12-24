package com.parlor.games.wordimpostor.di

import com.parlor.games.wordimpostor.WordImpostorDefinition
import com.parlor.games.wordimpostor.WordImpostorGamePlugin
import org.koin.dsl.module

val wordImpostorModule = module {
    single { WordImpostorDefinition() }
    single { WordImpostorGamePlugin(get()) }
}
