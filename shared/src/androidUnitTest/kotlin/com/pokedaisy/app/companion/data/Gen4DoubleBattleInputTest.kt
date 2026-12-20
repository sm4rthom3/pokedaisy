package com.pokedaisy.app.companion.data

import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * The battler [readGen4BattleInputAt] says the game is asking: BattleContext.curCommandState is a byte a battler, and in a
 * double battle the player's second (battler 2) stays at INIT until the first is END (pokeplatinum's
 * BattleControllerPlayer_CommandSelectionInput). BATTLE BUTTONS' strip showed the first Pokemon's moves for the second.
 */
class Gen4DoubleBattleInputTest {
    private val battle = Gen4Battle(fieldSystemPtr = 0x02100000L, battleTemplate = 0x02200000L, offBattleInput = 0x200)

    /** A battle in main RAM: field system -> process manager -> the battle's app -> BattleSystem -> BattleContext. */
    private fun memory(states: IntArray, command: Int = 5, panelShown: Boolean = true): MemoryReader {
        val mem = HashMap<Long, Byte>()
        fun word(at: Long, v: Long) { for (i in 0 until 4) mem[at + i] = (v shr (8 * i)).toByte() }
        val fs = 0x02110000L; val pm = 0x02120000L; val child = 0x02130000L; val bs = 0x02140000L
        val ctx = 0x02150000L; val input = 0x02160000L
        word(battle.fieldSystemPtr, fs)
        word(fs, pm)
        word(pm + battle.offChild, child)
        word(battle.battleTemplate, 0x02012345L)
        word(child, 0x02012345L)
        word(child + battle.offAppData, bs)
        word(bs + battle.offBattleCtx, ctx)
        word(bs + battle.offBattleInput, input)
        word(input + battle.offPanelShown, if (panelShown) 0x02170000L else 0L)
        states.forEachIndexed { i, s -> mem[ctx + i] = s.toByte() }
        word(ctx + battle.offCommand, command.toLong())
        return object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int) = ByteArray(size) { mem[addr + it] ?: 0 }
        }
    }

    @Test fun `a single battle asks battler 0`() {
        assertEquals(BATTLE_POS_PLAYER_LEFT to BATTLE_INPUT_MOVE_SELECT,
            readGen4BattleInputAt(memory(intArrayOf(4, 13, 0, 0)), battle))
    }

    @Test fun `a double battle asks the first, then the second once the first is done`() {
        // The first choosing its move; the second waiting at INIT.
        assertEquals(BATTLE_POS_PLAYER_LEFT to BATTLE_INPUT_MOVE_SELECT,
            readGen4BattleInputAt(memory(intArrayOf(4, 13, 0, 13)), battle))
        // The first END, the second on its commands, then its moves.
        assertEquals(BATTLE_POS_PLAYER_RIGHT to BATTLE_INPUT_ACTION_SELECT,
            readGen4BattleInputAt(memory(intArrayOf(14, 13, 1, 13)), battle))
        assertEquals(BATTLE_POS_PLAYER_RIGHT to BATTLE_INPUT_MOVE_SELECT,
            readGen4BattleInputAt(memory(intArrayOf(14, 13, 4, 13)), battle))
        // Its party screen too.
        assertEquals(BATTLE_POS_PLAYER_RIGHT to BATTLE_INPUT_PARTY_OPEN,
            readGen4BattleInputAt(memory(intArrayOf(14, 13, 10, 13)), battle))
    }

    @Test fun `the first picking its target stays the one asked`() {
        assertEquals(BATTLE_POS_PLAYER_LEFT to BATTLE_INPUT_BUSY,
            readGen4BattleInputAt(memory(intArrayOf(6, 13, 0, 13)), battle))
    }

    private val mapped = battle.copy(offSwitchPick = 0x21A0, offActionMove = 0x21B0, offMoveTable = 0x3DE)

    /** Battler [asked] at its target step with move 89 in slot 1, whose range is [range]; [hp] a battler. */
    private fun target(range: Int, asked: Int = 0, hp: List<Int> = listOf(84, 44, 97, 47), type: Int = 3, step: Int = 6, pound: Int = 40): MemoryReader {
        val states = if (asked == 0) intArrayOf(step, 14, 0, 14) else intArrayOf(14, 14, step, 14)
        val under = memory(states, panelShown = false)
        val ctx = 0x02150000L
        val mem = HashMap<Long, Byte>()
        fun half(at: Long, v: Int) { mem[at] = v.toByte(); mem[at + 1] = (v shr 8).toByte() }
        half(0x02140000L + mapped.offBattleType, type)
        mem[ctx + mapped.offActionMove + asked * 16] = 1
        for (i in 0..3) {
            half(ctx + mapped.offBattleMons + i * mapped.battleMonSize + 0x0C, 89)
            half(ctx + mapped.offBattleMons + i * mapped.battleMonSize + 0x4C, hp[i])
        }
        mem[ctx + mapped.offMoveTable + 16 + 3] = pound.toByte()
        mem[ctx + mapped.offMoveTable + 16 + 6] = 35
        half(ctx + mapped.offMoveTable + 89 * 16 + 8, range)
        return object : MemoryReader {
            override fun readCoreMemory(addr: Long, size: Int) =
                under.readCoreMemory(addr, size).also { b -> for (i in b.indices) mem[addr + i]?.let { b[i] = it } }
        }
    }

    private fun lit(r: MemoryReader, asked: Int = 0) = (0..3).filter { gen4Targets(r, mapped, asked) and (1 shl it) != 0 }

    // Which panels German HeartGold lit for a move of each range (the first Pokemon asked; a device's screens).
    @Test fun `the target screen's panels follow the move's range`() {
        for ((range, panels) in mapOf(
            0x0 to listOf(1, 2, 3), 0x2 to listOf(0), 0x4 to listOf(1, 3), 0x8 to listOf(1, 2, 3), 0x10 to listOf(0),
            0x20 to listOf(0, 2), 0x40 to listOf(0, 1, 2, 3), 0x80 to listOf(1, 3), 0x100 to listOf(2), 0x200 to listOf(0, 2),
        )) assertEquals(panels, lit(target(range)), "range $range")
        // The second Pokemon's: its ally is the first.
        assertEquals(listOf(0, 1, 3), lit(target(0, asked = 2), asked = 2))
        assertEquals(listOf(2), lit(target(0x10, asked = 2), asked = 2))
    }

    @Test fun `a fainted one has no panel`() {
        assertEquals(listOf(1, 2), lit(target(0, hp = listOf(84, 44, 97, 0))))
        assertEquals(listOf(1, 3), lit(target(0, hp = listOf(84, 44, 0, 47))))
    }

    @Test fun `the target step is read where its panels are known`() {
        assertEquals(BATTLE_POS_PLAYER_LEFT to BATTLE_INPUT_TARGET_SELECT, readGen4BattleInputAt(target(0), mapped))
        assertEquals(BATTLE_POS_PLAYER_RIGHT to BATTLE_INPUT_TARGET_SELECT, readGen4BattleInputAt(target(4, asked = 2), mapped))
        // Sliding in (5), a range not seen yet, a partner's battle, a move table that isn't one, a single battle: the game's own.
        for (r in listOf(target(0, step = 5), target(0x400), target(0, type = 0x4B), target(0, pound = 1), target(0, type = 1)))
            assertEquals(BATTLE_POS_PLAYER_LEFT to BATTLE_INPUT_BUSY, readGen4BattleInputAt(r, mapped))
    }

    @Test fun `no panel drawn or the turn playing is busy`() {
        assertEquals(BATTLE_INPUT_BUSY, readGen4BattleInput(memory(intArrayOf(14, 13, 1, 13), panelShown = false), battle))
        assertEquals(BATTLE_INPUT_BUSY, readGen4BattleInput(memory(intArrayOf(1, 13, 0, 13), command = 6), battle))
    }
}
