package com.akagames.app.games.spades

import com.akagames.app.FakeRecordStore
import com.akagames.app.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import kotlin.random.Random

@OptIn(ExperimentalCoroutinesApi::class)
class SpadesViewModelTest {
    @get:Rule val main = MainDispatcherRule()

    private fun started(records: FakeRecordStore = FakeRecordStore(), seed: Int = 1, stats: SpadesStatsSink? = null) =
        SpadesViewModel(records, Random(seed), stats = stats).also { it.start(SpadesPlayers.deal(Random(seed))) }

    @Test fun `the game waits in the lobby until you press play`() = runTest(main.dispatcher) {
        val vm = SpadesViewModel(FakeRecordStore(), Random(1))
        advanceUntilIdle()
        assertTrue(vm.state.value.inLobby)
        assertFalse(vm.isBusy)
        assertTrue(vm.state.value.game.bids.all { it == null })
        val players = SpadesPlayers.table("Ana", "hank", "priya", "otis")
        vm.start(players, 200, SpadesHouseRules(nilBonus = 50))
        advanceUntilIdle()
        assertFalse(vm.state.value.inLobby)
        assertEquals(players, vm.state.value.players)
        assertEquals(200, vm.state.value.game.target)
        assertEquals(50, vm.state.value.game.house.nilBonus)
        assertEquals("Ana", vm.state.value.name(0))
        vm.toLobby()
        assertTrue(vm.state.value.inLobby)
    }

    @Test fun `computer seats act until it is your turn`() = runTest(main.dispatcher) {
        val vm = started()
        advanceUntilIdle()
        val s = vm.state.value.game
        assertFalse(vm.isBusy)
        assertEquals(SpadesPhase.Bidding, s.phase)
        assertEquals(SpadesRules.YOU, s.turn)
        // Everyone before you has bid.
        var seat = SpadesRules.next(s.dealer)
        while (seat != SpadesRules.YOU) { assertTrue(s.bids[seat] != null); seat = SpadesRules.next(seat) }
        // Illegal input is ignored.
        vm.play(s.hands[0].first())
        assertEquals(s, vm.state.value.game)
    }

    @Test fun `a whole game can be played through the view model`() = runTest(main.dispatcher) {
        val records = FakeRecordStore()
        var won = false
        val results = mutableListOf<Boolean>()
        for (seed in 1..6) {
            val vm = started(records, seed, SpadesStatsSink { _, youWon -> results += youWon })
            var guard = 0
            while (vm.state.value.game.phase != SpadesPhase.GameOver) {
                check(guard++ < 2_000)
                advanceUntilIdle()
                val g = vm.state.value.game
                when {
                    g.phase == SpadesPhase.HandOver -> vm.nextHand()
                    g.phase == SpadesPhase.Bidding && g.turn == SpadesRules.YOU -> vm.bid(SpadesAi.bid(g, SpadesRules.YOU))
                    g.phase == SpadesPhase.Playing && g.turn == SpadesRules.YOU -> vm.play(SpadesAi.choose(g, SpadesRules.YOU))
                }
            }
            advanceUntilIdle()
            if (vm.state.value.game.winner == 0) {
                won = true
                assertTrue(vm.state.value.wins != null)
            }
        }
        assertTrue("you won at least one of six games", won)
        assertEquals("every finished game is added to the stats", 6, results.size)
        assertTrue((records.bests["spades"] ?: 0) >= 1)
        assertEquals("spades", records.lastPlayed)
    }

    @Test fun `restart deals a new game at the same table`() = runTest(main.dispatcher) {
        val vm = started(seed = 3)
        advanceUntilIdle()
        val table = vm.state.value.players
        val deal = vm.state.value.deal
        vm.restart(500)
        advanceUntilIdle()
        assertEquals(500, vm.state.value.game.target)
        assertEquals(1, vm.state.value.game.handNumber)
        assertEquals(deal + 1, vm.state.value.deal)
        assertEquals(table, vm.state.value.players)
    }

    @Test fun `undo takes back your bid and your card`() = runTest(main.dispatcher) {
        val vm = started(seed = 4)
        advanceUntilIdle()
        val beforeBid = vm.state.value.game
        assertFalse(vm.state.value.canUndo)
        vm.bid(4)
        advanceUntilIdle()
        assertTrue(vm.state.value.canUndo)
        vm.undo()
        advanceUntilIdle()
        assertEquals(beforeBid, vm.state.value.game)
        assertFalse(vm.state.value.canUndo)
        // Bid again and play a card; undo puts it back in your hand.
        vm.bid(3)
        var guard = 0
        while (vm.state.value.game.turn != SpadesRules.YOU || vm.state.value.game.phase != SpadesPhase.Playing) {
            check(guard++ < 50)
            advanceUntilIdle()
        }
        val beforeCard = vm.state.value.game
        val card = SpadesRules.legalCards(beforeCard, SpadesRules.YOU).first()
        vm.play(card)
        advanceUntilIdle()
        assertFalse(card in vm.state.value.game.hands[SpadesRules.YOU])
        vm.undo()
        advanceUntilIdle()
        assertEquals(beforeCard, vm.state.value.game)
        assertTrue(card in vm.state.value.game.hands[SpadesRules.YOU])
    }

    @Test fun `game speed sets how long the other seats think`() = runTest(main.dispatcher) {
        val vm = started()
        vm.setSpeed(SpadesSpeed.Quick.thinkMillis, SpadesSpeed.Quick.trickMillis)
        assertEquals(SpadesSpeed.Quick.thinkMillis, vm.thinkMillis)
        assertEquals(SpadesSpeed.Quick.trickMillis, vm.trickMillis)
        advanceUntilIdle()
        assertEquals(SpadesRules.YOU, vm.state.value.game.turn)
    }

    @Test fun `sounds follow the table`() {
        val g = SpadesRules.newGame(Random(2))
        val ui = SpadesUiState(g, inLobby = false)
        // A new deal only shuffles.
        assertEquals(listOf(com.akagames.app.sound.Sfx.Deal), spadesSounds(ui, ui.copy(deal = 1)))
        // A bid; then your turn comes round.
        val bid = SpadesRules.bid(g, g.turn, 3)
        val sounds = spadesSounds(ui, ui.copy(game = bid))
        assertTrue(com.akagames.app.sound.Sfx.Bid in sounds)
        assertEquals(bid.turn == SpadesRules.YOU, com.akagames.app.sound.Sfx.YourTurn in sounds)
    }

    @Test fun `settings fall back to defaults`() {
        assertEquals(SpadesSettings(), SpadesSettings.from(emptyMap()))
        val s = SpadesSettings.from(mapOf("speed" to "Quick", "target" to "500", "bidhint" to "off"))
        assertEquals(SpadesSpeed.Quick, s.speed)
        assertEquals(500, s.target)
        assertEquals(false, s.bidHint)
        assertEquals(SpadesRules.DEFAULT_TARGET, SpadesSettings.from(mapOf("target" to "250")).target)
        val full = SpadesSettings.from(
            mapOf(
                "background" to "Wood", "cardstyle" to "BigIndex", "cardback" to "Red", "winner" to "off", "chatter" to "off",
                "pro" to "on", "aggression" to "5", "nil" to "1", "bags" to "off", "overtricks" to "off", "nilbonus" to "200",
                "breaking" to "off", "name" to "Sam", "north" to "edith", "west" to "victor", "east" to "priya",
            ),
        )
        assertEquals(TableBackground.Wood, full.background)
        assertEquals(CardStyle.BigIndex, full.cardStyle)
        assertEquals(CardBackColor.Red, full.cardBack)
        assertFalse(full.showWinner)
        assertFalse(full.chatter)
        assertEquals(CpuStyle(aggression = 5, nil = 1, pro = true), full.cpu)
        assertEquals(SpadesHouseRules(bagPenalty = false, overtricks = false, nilBonus = 200, breakSpades = false), full.house)
        assertEquals(listOf("Sam", "Victor", "Edith", "Priya"), full.players.map { it.name })
        // Out-of-range values fall back.
        assertEquals(CpuStyle(), SpadesSettings.from(mapOf("aggression" to "9", "nil" to "x")).cpu)
        assertEquals(100, SpadesSettings.from(mapOf("nilbonus" to "75")).house.nilBonus)
    }

    @Test fun `stats are saved as text and count each finished game`() {
        val players = SpadesPlayers.table("You", "dev", "rosa", "lena")
        var stats = SpadesStats.record(emptyMap(), players, youWon = true)
        stats = SpadesStats.record(stats, players, youWon = false)
        assertEquals(HeadToHead(wonWithYou = 1, lostWithYou = 1), stats["dev"])
        assertEquals(HeadToHead(beatYou = 1, lostToYou = 1), stats["rosa"])
        assertEquals(HeadToHead(beatYou = 1, lostToYou = 1), stats["lena"])
        assertEquals(stats, SpadesStats.parse(SpadesStats.format(stats)))
        assertEquals(emptyMap<String, HeadToHead>(), SpadesStats.parse("garbage;x:1,2"))
        assertEquals(mapOf("dev" to HeadToHead(1, 2, 3, 4)), SpadesStats.parse("dev:1,2,3,4;bad:1,-1,0,0"))
    }

    @Test fun `computer players talk about their bids`() {
        var g = SpadesRules.newGame(Random(8))
        while (g.turn == SpadesRules.YOU) g = SpadesRules.bid(g, SpadesRules.YOU, 3)
        val ui = SpadesUiState(g, inLobby = false)
        val after = SpadesRules.bid(g, g.turn, 0)
        assertTrue(SpadesChatter.lines(ui, ui.copy(game = after))[g.turn]!!.contains("Nil"))
        // Nothing is said in the lobby or on a new deal.
        assertTrue(SpadesChatter.lines(ui, ui.copy(game = after, deal = 1)).isEmpty())
        assertTrue(SpadesChatter.lines(ui, ui.copy(game = after, inLobby = true)).isEmpty())
        // Your Nil gets a word from your partner.
        var h = SpadesRules.newGame(Random(8))
        while (h.turn != SpadesRules.YOU) h = SpadesRules.bid(h, h.turn, 3)
        val mine = SpadesUiState(h, inLobby = false)
        assertEquals("Nil? I'll cover you!", SpadesChatter.lines(mine, mine.copy(game = SpadesRules.bid(h, SpadesRules.YOU, 0)))[2])
    }
}
