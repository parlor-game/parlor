package com.parlor.app

import java.io.File
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertFalse

/**
 * Complements session-layer race tests by guarding the unified SDK host lobby
 * against returning to ignored operation results or duplicate taps across all
 * shipping games.
 */
class HostLobbyOperationFeedbackContractTest {
    private val root: File by lazy(::findProjectRoot)

    @Test
    fun unifiedHostLobbyObservesFailuresAndGuardsOperationsInFlight() {
        val lobbyUi = read(
            "composeApp/src/commonMain/kotlin/com/parlor/app/shell/game/multiplayer/" +
                "RoomGameLobbyUi.kt",
        )
        val checkpoints = read(
            "composeApp/src/commonMain/kotlin/com/parlor/app/shell/game/multiplayer/" +
                "GameCheckpoints.kt",
        )
        val hostedLobby = read(
            "composeApp/src/commonMain/kotlin/com/parlor/app/shell/game/multiplayer/" +
                "HostedGameLobby.kt",
        )

        assertContains(lobbyUi, "var admitting by remember(room) { mutableStateOf(emptySet<PlayerId>()) }")
        assertContains(lobbyUi, "val enabled = !operationInFlight && !state.starting && !state.frozen && foregroundReady")
        assertContains(lobbyUi, "val admissionInProgress = admitting.isNotEmpty() || pending.isNotEmpty()")
        assertContains(lobbyUi, "val canStart = enabled && !admissionInProgress && settingsAccepted")
        assertContains(lobbyUi, "if (enabled && playerId !in admitting)")
        assertContains(lobbyUi, "admitting = admitting + playerId")
        assertContains(lobbyUi, "if (result is Result.Failure) toast.show(failed, ParlorToastSeverity.Warning)")
        assertContains(lobbyUi, "finally { admitting = admitting - playerId }")
        assertContains(lobbyUi, "val available = enabled && request.playerId !in admitting")
        assertFalse(lobbyUi.contains("scope.launch { room.approveAdmission"))
        assertFalse(lobbyUi.contains("scope.launch { room.rejectAdmission"))

        assertContains(checkpoints, "val updated = current.copy(starting = true, error = null)")
        assertContains(checkpoints, "if (current.starting || current.frozen || !_state.compareAndSet(current, updated)) return")
        assertContains(checkpoints, "when (val result = session.freezeAdmissions())")
        assertContains(checkpoints, "is Result.Failure -> _state.update { it.copy(starting = false, error = result.error) }")

        assertContains(hostedLobby, "HostRoomControls(")
        assertContains(hostedLobby, "model.setup.freeze(model.session)")
        assertContains(hostedLobby, "if (!busy)")
        assertContains(hostedLobby, "busy = true")
    }

    private fun read(path: String): String = root.resolve(path).readText()

    private fun findProjectRoot(): File {
        var directory = File(System.getProperty("user.dir") ?: ".").absoluteFile
        repeat(8) {
            if (File(directory, "settings.gradle.kts").isFile) return directory
            directory = directory.parentFile ?: return@repeat
        }
        error("Could not locate project root")
    }
}
