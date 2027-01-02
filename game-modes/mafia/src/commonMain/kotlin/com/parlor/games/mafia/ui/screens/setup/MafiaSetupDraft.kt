package com.parlor.games.mafia.ui.screens.setup

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import com.parlor.games.mafia.domain.settings.MafiaKillTie
import com.parlor.games.mafia.domain.settings.MafiaRoleCounts
import com.parlor.games.mafia.domain.settings.MafiaSettings
import com.parlor.games.mafia.domain.settings.TieBehavior

/** Every rule the shipping setup surface permits the host to configure. */
@Immutable
internal data class MafiaSetupDraft(
    val roleCounts: MafiaRoleCounts,
    val revealRoleOnDeath: Boolean,
    val doctorCanSelfHeal: Boolean,
    val doctorCanProtectSamePlayerConsecutively: Boolean,
    val detectiveCanInspectSelf: Boolean,
    val allowSelfVote: Boolean,
    val mafiaCanTargetMafia: Boolean,
    val voteTieBehavior: TieBehavior,
    val maxRevotes: Int,
    val mafiaKillTieBehavior: MafiaKillTie,
) {
    /**
     * Applies the editable fields while preserving compatibility-only fields
     * that are not enabled by this release (currently the three timers).
     */
    fun applyTo(base: MafiaSettings): MafiaSettings = base.copy(
        roleCounts = roleCounts,
        revealRoleOnDeath = revealRoleOnDeath,
        doctorCanSelfHeal = doctorCanSelfHeal,
        doctorCanProtectSamePlayerConsecutively = doctorCanProtectSamePlayerConsecutively,
        detectiveCanInspectSelf = detectiveCanInspectSelf,
        allowSelfVote = allowSelfVote,
        mafiaCanTargetMafia = mafiaCanTargetMafia,
        voteTieBehavior = voteTieBehavior,
        maxRevotes = maxRevotes,
        mafiaKillTieBehavior = mafiaKillTieBehavior,
    )

    companion object {
        fun from(settings: MafiaSettings): MafiaSetupDraft = MafiaSetupDraft(
            roleCounts = settings.roleCounts,
            revealRoleOnDeath = settings.revealRoleOnDeath,
            doctorCanSelfHeal = settings.doctorCanSelfHeal,
            doctorCanProtectSamePlayerConsecutively =
                settings.doctorCanProtectSamePlayerConsecutively,
            detectiveCanInspectSelf = settings.detectiveCanInspectSelf,
            allowSelfVote = settings.allowSelfVote,
            mafiaCanTargetMafia = settings.mafiaCanTargetMafia,
            voteTieBehavior = settings.voteTieBehavior,
            maxRevotes = settings.maxRevotes,
            mafiaKillTieBehavior = settings.mafiaKillTieBehavior,
        )

        val Saver: Saver<MafiaSetupDraft, Any> = listSaver<MafiaSetupDraft, Any>(
            save = { draft ->
                listOf(
                    draft.roleCounts.mafia,
                    draft.roleCounts.detective,
                    draft.roleCounts.doctor,
                    draft.revealRoleOnDeath,
                    draft.doctorCanSelfHeal,
                    draft.doctorCanProtectSamePlayerConsecutively,
                    draft.detectiveCanInspectSelf,
                    draft.allowSelfVote,
                    draft.mafiaCanTargetMafia,
                    draft.voteTieBehavior.name,
                    draft.maxRevotes,
                    draft.mafiaKillTieBehavior.name,
                )
            },
            restore = { saved ->
                val iter = saved.iterator()
                MafiaSetupDraft(
                    roleCounts = MafiaRoleCounts(
                        mafia = iter.next() as Int,
                        detective = iter.next() as Int,
                        doctor = iter.next() as Int,
                    ),
                    revealRoleOnDeath = iter.next() as Boolean,
                    doctorCanSelfHeal = iter.next() as Boolean,
                    doctorCanProtectSamePlayerConsecutively = iter.next() as Boolean,
                    detectiveCanInspectSelf = iter.next() as Boolean,
                    allowSelfVote = iter.next() as Boolean,
                    mafiaCanTargetMafia = iter.next() as Boolean,
                    voteTieBehavior = TieBehavior.valueOf(iter.next() as String),
                    maxRevotes = iter.next() as Int,
                    mafiaKillTieBehavior = MafiaKillTie.valueOf(iter.next() as String),
                )
            },
        )
    }
}

/** Explicit lists make adding a serialized enum value a setup-contract decision. */
internal val mafiaSetupVoteTieOptions: List<TieBehavior> = listOf(
    TieBehavior.REVOTE_TIED_ONLY,
    TieBehavior.REVOTE_ALL,
    TieBehavior.SKIP_ELIMINATION,
)

internal val mafiaSetupKillTieOptions: List<MafiaKillTie> = listOf(
    MafiaKillTie.REVOTE,
    MafiaKillTie.RANDOM_TIED,
    MafiaKillTie.NO_KILL,
)
