package com.parlor.app.shell.game

import com.parlor.designsystem.icons.ParlorArtwork
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.parlor.app.shell.content.ContentPackChoice
import com.parlor.app.shell.content.ContentPackSelector
import com.parlor.app.shell.content.tryRecord
import com.parlor.core.ids.CaseId
import com.parlor.core.ids.PlayerId
import com.parlor.engine.session.SessionConfig
import com.parlor.engine.state.Player
import com.parlor.games.wordimpostor.WordImpostorDefinition
import com.parlor.games.wordimpostor.WordImpostorIds
import com.parlor.games.wordimpostor.content.WordImpostorPacks
import com.parlor.games.wordimpostor.domain.WordTopic
import com.parlor.games.wordimpostor.domain.WordImpostorAction
import com.parlor.games.wordimpostor.domain.WordImpostorAuthority
import com.parlor.games.wordimpostor.domain.WordImpostorChanged
import com.parlor.games.wordimpostor.domain.WordImpostorPhase
import com.parlor.games.wordimpostor.domain.WordImpostorRoster
import com.parlor.games.wordimpostor.domain.WordImpostorSettings
import com.parlor.games.wordimpostor.domain.WordImpostorState
import com.parlor.games.wordimpostor.protocol.WordImpostorCodec
import com.parlor.games.wordimpostor.resources.Res
import com.parlor.games.wordimpostor.resources.wi_open
import com.parlor.games.wordimpostor.resources.wi_open_description
import com.parlor.games.wordimpostor.resources.wi_subtitle
import com.parlor.games.wordimpostor.resources.wi_tagline
import com.parlor.games.wordimpostor.resources.wi_title
import com.parlor.games.wordimpostor.ui.WordImpostorSettingsContent
import com.parlor.games.wordimpostor.ui.WordImpostorTable
import com.parlor.games.wordimpostor.ui.wordPackTitle
import com.parlor.storage.content.ContentHistoryStore
import com.parlor.storage.content.InMemoryContentHistoryStore
import com.parlor.session.multidevice.PlayerSnapshotPayload
import com.parlor.app.resources.Res as AppRes
import com.parlor.app.resources.catalog_genre_word_impostor
import org.jetbrains.compose.resources.stringResource

/** Composition-root binding; the room, rejoin and authority machinery remains game-neutral. */
internal class WordImpostorGameShellBinding(
    override val definition: WordImpostorDefinition,
    private val history: ContentHistoryStore = InMemoryContentHistoryStore(),
) :
    MultiplayerOnlyGameShellBinding<WordImpostorState, WordImpostorAction, WordImpostorChanged>() {
    override val version = WordImpostorIds.VERSION
    override val modeId = WordImpostorIds.Standard
    override val defaultCaseId = WordImpostorSettings().caseId
    override val abortAction = WordImpostorAction.Abort

    override fun acceptsSettings(caseId: String, players: Int): Boolean {
        val settings = WordImpostorSettings.fromCaseId(caseId) ?: return false
        return settings.supports(players) && WordImpostorPacks.resolve(settings.topic) != null
    }

    override fun initialHostState(config: SessionConfig): WordImpostorState {
        val settings = requireNotNull(WordImpostorSettings.fromCaseId(config.caseId.raw))
        val pack = requireNotNull(WordImpostorPacks.resolve(settings.topic))
        return definition.createHostState(config, history.used(pack))
    }

    override suspend fun recordHostDeal(previous: WordImpostorState?, next: WordImpostorState): Boolean {
        if (previous?.public?.token == next.public.token) return true
        val wordId = checkNotNull(next.hostOnly.wordId)
        val pack = requireNotNull(WordImpostorPacks.resolve(next.public.settings.topic))
        return history.tryRecord(pack, WordImpostorPacks.canonicalWordId(wordId))
    }
    override fun validRoster(players: List<Player>) = WordImpostorRoster.isValidRoster(players)
    override fun isPlayerAction(action: WordImpostorAction) = WordImpostorAuthority.isPlayerAction(action)
    override fun isAllowed(action: WordImpostorAction, actor: PlayerId, host: PlayerId, state: WordImpostorState) =
        WordImpostorAuthority.allowed(action, actor, host, state)
    override fun disconnected(state: WordImpostorState) = state.public.disconnected
    override fun isAborted(state: WordImpostorState) = state.phase == WordImpostorPhase.Aborted
    override fun isCompleted(state: WordImpostorState) = state.phase == WordImpostorPhase.MatchResult
    override fun partyMatchWinners(state: WordImpostorState) = state.matchWinners()
    override fun isRematch(action: WordImpostorAction) = action is WordImpostorAction.Rematch
    override fun disconnectedAction(id: PlayerId) = WordImpostorAction.Disconnected(id)
    override fun reconnectedAction(id: PlayerId) = WordImpostorAction.Reconnected(id)
    override fun encodeAction(action: WordImpostorAction) = WordImpostorCodec.encodeAction(action)
    override fun decodeAction(bytes: ByteArray) = WordImpostorCodec.decodeAction(bytes)
    override fun snapshotFor(state: WordImpostorState, id: PlayerId) =
        PlayerSnapshotPayload(WordImpostorCodec.encodePublic(state), WordImpostorCodec.encodePrivate(state, id))
    override fun decodePublic(bytes: ByteArray) = WordImpostorCodec.decodePublic(bytes)
    override fun decodePlayer(public: WordImpostorState, bytes: ByteArray, id: PlayerId) =
        WordImpostorCodec.decodePlayer(public, bytes, id)

    @Composable
    override fun catalogPresentation() = GameCatalogPresentation(
        title = stringResource(Res.string.wi_title), subtitle = stringResource(Res.string.wi_subtitle),
        tagline = stringResource(Res.string.wi_tagline), openLabel = stringResource(Res.string.wi_open),
        openContentDescription = stringResource(Res.string.wi_open_description),
        genre = stringResource(AppRes.string.catalog_genre_word_impostor),
        artwork = ParlorArtwork.Conversation,
    )

    @Composable
    override fun PartyRules(playerCount: Int) {
        WordImpostorSettingsContent(defaultCaseId, playerCount, enabled = false, onChange = {})
    }

    @Composable
    override fun Settings(caseId: CaseId, playerCount: Int, enabled: Boolean, onChange: (CaseId) -> Unit) {
        val settings = requireNotNull(WordImpostorSettings.fromCaseId(caseId.raw))
        WordImpostorSettingsContent(caseId, playerCount, enabled, onChange) {
            val choices = WordImpostorPacks.catalog.compatible(definition.id, version).map { pack ->
                val topic = WordTopic.entries.first { WordImpostorPacks.idFor(it) == pack.metadata.id }
                ContentPackChoice(pack, stringResource(wordPackTitle(topic)))
            }
            ContentPackSelector(choices, WordImpostorPacks.idFor(settings.topic), history, enabled) { pack ->
                val topic = WordTopic.entries.first { WordImpostorPacks.idFor(it) == pack.metadata.id }
                onChange(settings.copy(topic = topic).caseId)
            }
        }
    }

    @Composable
    override fun Table(
        state: WordImpostorState, self: PlayerId, isHost: Boolean, enabled: Boolean, privacyEpoch: Long,
        onAction: (WordImpostorAction) -> Unit, onLeave: () -> Unit, modifier: Modifier,
    ) {
        WordImpostorTable(state, self, isHost, enabled, privacyEpoch, onAction, onLeave, modifier)
    }
}
