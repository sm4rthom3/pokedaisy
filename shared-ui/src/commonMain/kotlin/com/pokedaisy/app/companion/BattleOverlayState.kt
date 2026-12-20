package com.pokedaisy.app.companion

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import com.pokedaisy.app.companion.data.BATTLE_INPUT_NONE
import com.pokedaisy.app.companion.data.BATTLE_POS_OPPONENT_LEFT
import com.pokedaisy.app.companion.data.BATTLE_POS_OPPONENT_RIGHT
import com.pokedaisy.app.companion.data.BATTLE_POS_PLAYER_LEFT
import com.pokedaisy.app.companion.data.BATTLE_POS_PLAYER_RIGHT
import com.pokedaisy.app.companion.data.MonView
import com.pokedaisy.app.companion.data.SnapshotView
import com.pokedaisy.app.companion.data.hasData
import com.pokedaisy.app.companion.data.isHgss
import com.pokedaisy.app.companion.data.originHeartGold

/** Keep the battle overlay available between command reads, but never carry readiness into a new battle. */
class BattleOverlayState {
    var read by mutableStateOf(false)
        private set

    fun observe(inBattle: Boolean, inputState: Int) {
        read = inBattle && (read || inputState != BATTLE_INPUT_NONE)
    }
}

fun battleButtonsWanted(enabled: Boolean, singleScreen: Boolean, portrait: Boolean, snapshot: SnapshotView) =
    enabled && singleScreen && !portrait && snapshot.hasData && !snapshot.unsupported && snapshot.blocked == null &&
        snapshot.inBattle && !snapshot.isDoubleBattle

/**
 * Whether the BATTLE tab's buttons can play [snapshot]'s battle: a single one, or a double on HeartGold / SoulSilver, whose
 * panels take the same taps for either Pokemon ([askingMon]), its target and party screens too ([targetPanels], [takenMons]).
 * The bag is the touch screen's there (DsBottomBattle). Not Origin HeartGold: its battles are its own engine's.
 */
fun companionControlsFit(snapshot: SnapshotView): Boolean =
    !snapshot.isDoubleBattle || (snapshot.game.isHgss && !originHeartGold)

/** The player's Pokemon the game is asking: in a double battle the second once the first has picked ([SnapshotView.battlePlayer]
 * is left, right; one alone if the other fainted). */
val SnapshotView.askingMon: MonView?
    get() = battlePlayer.getOrNull(if (battleActiveBattler == BATTLE_POS_PLAYER_RIGHT) 1 else 0) ?: battlePlayer.getOrNull(0)

/** RUN's place is the way back to the first Pokemon's pick, for the second of two (the game writes BACK there). */
val SnapshotView.runGoesBack: Boolean
    get() = isDoubleBattle && battlePlayer.size > 1 && battleActiveBattler == BATTLE_POS_PLAYER_RIGHT

/** A Pokemon that can be picked on a double's target screen, at its position (BATTLE_POS_*). */
class TargetPanel(val battler: Int, val mon: MonView)

/** A double's target screen, its four panels left to right, then down, where the game has them: the foes on top (the second one
 * left, as they stand across the field), yours under them; null = a panel not lit ([SnapshotView.battleTargets]). */
val SnapshotView.targetPanels: List<TargetPanel?>
    get() = listOf(BATTLE_POS_OPPONENT_RIGHT, BATTLE_POS_OPPONENT_LEFT, BATTLE_POS_PLAYER_LEFT, BATTLE_POS_PLAYER_RIGHT).map { pos ->
        if (battleTargets and (1 shl pos) == 0) return@map null
        val side = if (pos == BATTLE_POS_OPPONENT_LEFT || pos == BATTLE_POS_OPPONENT_RIGHT) battleOpponent else battlePlayer
        // One alone on its side is the list's only one, whichever place it stands in.
        side.getOrNull(if (side.size > 1) pos / 2 else 0)?.let { TargetPanel(pos, it) }
    }

/** The player's Pokemon a switch can't bring in: those out, and the one the first of two makes way for this turn. */
val SnapshotView.takenMons: List<MonView>
    get() = battlePlayer + listOfNotNull(party.getOrNull(battleSwitchPick))

/** Rightmost lane in the supplied vertical band that leaves touch controls reachable. */
fun battleButtonsLane(box: Rect, width: Float, avoid: List<Rect>): Rect? {
    val obstacles = avoid.filter { it.bottom > box.top && it.top < box.bottom && it.right > box.left && it.left < box.right }
    for (right in (listOf(box.right) + obstacles.map { it.left }).distinct().sortedDescending()) {
        val left = right - width
        if (left >= box.left && obstacles.none { it.right > left && it.left < right })
            return Rect(left, box.top, right, box.bottom)
    }
    return null
}

/** UNDO TURN's key under the battle buttons: it shows only where it ends above [bottomLimit] and covers none of [avoid]
 *  (the touch controls). Stage pixels. */
fun undoKeyClear(key: Rect, bottomLimit: Float, avoid: List<Rect>): Boolean =
    key.bottom <= bottomLimit && avoid.none { it.overlaps(key) }

/** The first clear band for a compact row anchored to the right edge. All dimensions are in stage pixels. */
fun battleButtonsRow(box: Rect, width: Float, height: Float, avoid: List<Rect>): Rect? {
    val left = box.right - width
    if (left < box.left || height > box.height) return null
    val obstacles = avoid.filter { it.left < box.right && it.right > left && it.top < box.bottom && it.bottom > box.top }
    val tops = (listOf(box.top) + obstacles.map { it.bottom }).sorted()
    for (top in tops) {
        val bottom = top + height
        if (bottom <= box.bottom && obstacles.none { it.top < bottom && it.bottom > top }) {
            return Rect(left, top, box.right, bottom)
        }
    }
    return null
}
