package com.parlor.app

/** Global shell response; each game binding owns back policy inside its flow. */
internal enum class AppBackAction {
    AllowPlatformExit,
    NavigateGames,
    DelegateToFlow,
    HandledByNavDisplay,
}

internal fun appBackAction(
    route: AppRoute,
    guardedParty: Boolean = false,
    busyRecovery: Boolean = false,
): AppBackAction = when (route) {
    AppRoute.Home -> AppBackAction.AllowPlatformExit
    AppRoute.Profile, AppRoute.Settings -> AppBackAction.NavigateGames
    AppRoute.Party -> if (guardedParty) AppBackAction.DelegateToFlow else AppBackAction.NavigateGames
    is AppRoute.LocalResumeFailure ->
        if (busyRecovery) AppBackAction.DelegateToFlow else AppBackAction.HandledByNavDisplay
    is AppRoute.Game -> AppBackAction.DelegateToFlow
}


/** Prevents guarded game flows from exposing the catalog during predictive Back. */
internal fun <T> visibleEntriesForBack(
    route: AppRoute,
    entries: List<T>,
    guardedParty: Boolean = false,
    busyRecovery: Boolean = false,
): List<T> = if (
    entries.size > 1 && (
        route is AppRoute.Game ||
            (route == AppRoute.Party && guardedParty) ||
            (route is AppRoute.LocalResumeFailure && busyRecovery)
        )
) {
    entries.takeLast(1)
} else {
    entries
}
