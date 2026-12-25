package com.parlor.games.dominoes.di

import com.parlor.games.dominoes.DominoDefinition
import com.parlor.games.dominoes.DominoGamePlugin
import org.koin.dsl.module

val dominoModule = module {
    single { DominoDefinition() }
    single { DominoGamePlugin(get()) }
}
