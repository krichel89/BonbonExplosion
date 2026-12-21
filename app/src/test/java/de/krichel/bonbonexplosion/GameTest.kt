package de.krichel.bonbonexplosion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GameTest {

    /** Brett aus Zeichen laden: 0-5 = Farbe, '.' = leer, 'T' = Torte, 'h'/'v' = Streifen (Farbe 0), 'B' = Bombe (Farbe 0). */
    private fun load(game: Game, vararg rows: String) {
        val b = game.board
        for (r in 0 until b.rows) for (c in 0 until b.cols) {
            val ch = rows[r][c]
            b.grid[r][c] = when (ch) {
                '.' -> null
                'T' -> b.create(-1, Kind.CAKE)
                'h' -> b.create(0, Kind.STRIPE_H)
                'v' -> b.create(0, Kind.STRIPE_V)
                'B' -> b.create(0, Kind.BOMB)
                else -> b.create(ch - '0')
            }
        }
    }

    /** Muster ohne jeden Treffer und ohne Farben 3-5 (die Tests setzen diese gezielt). */
    private fun emptyRows(): Array<String> = Array(ROWS) { r -> String(CharArray(COLS) { c -> "012"[(c + r * 2) % 3] }) }

    @Test
    fun startBoardHasNoMatchesButMoves() {
        repeat(200) { seed ->
            val g = Game(1 + seed % 12, seed.toLong())
            assertFalse(g.board.hasRuns())
            assertTrue(g.board.hasMove())
            for (r in 0 until ROWS) for (c in 0 until COLS) assertNotNull(g.board.grid[r][c])
        }
    }

    @Test
    fun levelsGetHarder() {
        assertTrue(LevelConfig.of(2).target > LevelConfig.of(1).target)
        assertTrue(LevelConfig.of(10).target > LevelConfig.of(9).target)
        assertEquals(5, LevelConfig.of(1).colors)
        assertEquals(6, LevelConfig.of(5).colors)
    }

    @Test
    fun threeInARowIsFoundAndCleared() {
        val g = Game(1, 1)
        val rows = emptyRows()
        rows[7] = "33300000"
        load(g, *rows)
        val runs = g.board.findRuns()
        assertTrue(runs.any { it.horizontal && it.cells.size == 3 && it.color == 3 })
    }

    @Test
    fun invalidSwapIsRevertedAndFree() {
        val g = Game(1, 2)
        load(g, *emptyRows())
        val before = g.board[Pos(0, 0)]
        val m = g.movesLeft
        val res = g.trySwap(Pos(0, 0), Pos(0, 1))
        assertEquals(SwapResult.NO_MATCH, res)
        assertEquals(m, g.movesLeft)
        assertTrue(before === g.board[Pos(0, 0)])
    }

    @Test
    fun notAdjacentIsRejected() {
        val g = Game(1, 3)
        assertEquals(SwapResult.NOT_ADJACENT, g.trySwap(Pos(0, 0), Pos(2, 2)))
        assertEquals(SwapResult.NOT_ADJACENT, g.trySwap(Pos(0, 0), Pos(1, 1)))
    }

    @Test
    fun fourInARowMakesStripe() {
        val g = Game(1, 4)
        load(g, *emptyRows())
        // Zeile 7: 3 3 0 3 ..., darüber (6,2) = 3 -> nach unten tauschen ergibt 3 3 3 3
        g.board.grid[7][0] = g.board.create(3)
        g.board.grid[7][1] = g.board.create(3)
        g.board.grid[7][2] = g.board.create(0)
        g.board.grid[7][3] = g.board.create(3)
        g.board.grid[6][2] = g.board.create(3)
        // (6,2)=3 runter -> 3 3 3 3 in Zeile 7
        val res = g.trySwap(Pos(6, 2), Pos(7, 2))
        assertEquals(SwapResult.OK, res)
        val step = g.resolveStep()
        assertNotNull(step)
        assertEquals(1, step!!.created.size)
        val cr = step.created[0]
        assertEquals(Kind.STRIPE_V, cr.candy.kind)   // waagerecht 4 -> senkrechter Streifen
        assertEquals(3, cr.candy.color)
        assertEquals(Pos(7, 2), cr.pos)              // am getauschten Feld
        assertTrue(g.score > 0)
    }

    @Test
    fun fiveInARowMakesCake() {
        val g = Game(1, 5)
        load(g, *emptyRows())
        val b = g.board
        for (c in intArrayOf(0, 1, 3, 4)) b.grid[7][c] = b.create(4)
        b.grid[7][2] = b.create(0)
        b.grid[6][2] = b.create(4)
        assertEquals(SwapResult.OK, g.trySwap(Pos(6, 2), Pos(7, 2)))
        val step = g.resolveStep()!!
        assertEquals(1, step.created.size)
        assertEquals(Kind.CAKE, step.created[0].candy.kind)
        assertEquals(-1, step.created[0].candy.color)
    }

    @Test
    fun lShapeMakesBomb() {
        val g = Game(1, 6)
        load(g, *emptyRows())
        val b = g.board
        // waagerecht 3 in Zeile 7 (Spalten 0..2), senkrecht 3 in Spalte 0 (Zeilen 5..7)
        b.grid[7][0] = b.create(4); b.grid[7][1] = b.create(4); b.grid[7][2] = b.create(0); b.grid[7][3] = b.create(4)
        b.grid[6][0] = b.create(4); b.grid[5][0] = b.create(4)
        b.grid[6][2] = b.create(5)
        // (7,3) -> (7,2) tauschen
        assertEquals(SwapResult.OK, g.trySwap(Pos(7, 2), Pos(7, 3)))
        val step = g.resolveStep()!!
        assertEquals(1, step.created.size)
        assertEquals(Kind.BOMB, step.created[0].candy.kind)
        assertEquals(Pos(7, 0), step.created[0].pos)   // am Knick
    }

    @Test
    fun stripeClearsWholeRow() {
        val g = Game(1, 7)
        load(g, *emptyRows())
        val b = g.board
        b.grid[3][3] = b.create(2, Kind.STRIPE_H)
        val exp = b.expand(listOf(Pos(3, 3)))
        assertEquals(COLS, exp.cells.size)
        assertTrue(exp.cells.all { it.r == 3 })
        assertEquals(1, exp.triggered)
    }

    @Test
    fun bombClearsBlobAndChains() {
        val g = Game(1, 8)
        load(g, *emptyRows())
        val b = g.board
        b.grid[3][3] = b.create(2, Kind.BOMB)
        val exp = b.expand(listOf(Pos(3, 3)))
        assertEquals(21, exp.cells.size)
        // Streifen im Radius löst sich mit aus
        b.grid[3][4] = b.create(2, Kind.STRIPE_V)
        val exp2 = b.expand(listOf(Pos(3, 3)))
        assertTrue(exp2.cells.size > 21)
        assertEquals(2, exp2.triggered)
    }

    @Test
    fun cakeWithNormalClearsThatColor() {
        val g = Game(1, 9)
        load(g, *emptyRows())
        val b = g.board
        b.grid[0][0] = b.create(-1, Kind.CAKE)
        val color = b.grid[0][1]!!.color
        val expected = (0 until ROWS).sumOf { r -> (0 until COLS).count { c -> b.grid[r][c]?.color == color } } + 1
        assertEquals(SwapResult.OK, g.trySwap(Pos(0, 0), Pos(0, 1)))
        val step = g.resolveStep()!!
        assertEquals(expected, step.cleared.size)
        assertTrue(step.cleared.filter { it.candy.color >= 0 }.all { it.candy.color == color })
    }

    @Test
    fun cakeCakeClearsEverything() {
        val g = Game(1, 10)
        load(g, *emptyRows())
        val b = g.board
        b.grid[0][0] = b.create(-1, Kind.CAKE)
        b.grid[0][1] = b.create(-1, Kind.CAKE)
        assertEquals(SwapResult.OK, g.trySwap(Pos(0, 0), Pos(0, 1)))
        val step = g.resolveStep()!!
        assertEquals(ROWS * COLS, step.cleared.size)
    }

    @Test
    fun stripePlusStripeMakesCross() {
        val g = Game(1, 11)
        load(g, *emptyRows())
        val b = g.board
        b.grid[3][3] = b.create(1, Kind.STRIPE_H)
        b.grid[3][4] = b.create(2, Kind.STRIPE_V)
        assertEquals(SwapResult.OK, g.trySwap(Pos(3, 3), Pos(3, 4)))
        val step = g.resolveStep()!!
        assertEquals(ROWS + COLS - 1, step.cleared.size)
        assertTrue(step.combo)
    }

    @Test
    fun bombPlusBombIsHuge() {
        val g = Game(1, 12)
        load(g, *emptyRows())
        val b = g.board
        b.grid[3][3] = b.create(1, Kind.BOMB)
        b.grid[3][4] = b.create(2, Kind.BOMB)
        assertEquals(SwapResult.OK, g.trySwap(Pos(3, 3), Pos(3, 4)))
        val step = g.resolveStep()!!
        assertEquals(49, step.cleared.size)   // 7x7 um (3,4): Spalten 1..7 -> alle 7x7 passen ins 8x8-Feld
    }

    @Test
    fun gravityRefillsEverythingAndSpawnsAbove() {
        val g = Game(1, 13)
        val b = g.board
        for (c in 0 until COLS) { b.grid[7][c] = null; b.grid[6][c] = null }
        b.grid[0][0] = null
        val spawns = b.applyGravity()
        for (r in 0 until ROWS) for (c in 0 until COLS) assertNotNull(b.grid[r][c])
        assertTrue(spawns.isNotEmpty())
        assertTrue(spawns.all { it.startRow < 0 && it.startRow < it.row })
        val ids = HashSet<Int>()
        for (r in 0 until ROWS) for (c in 0 until COLS) assertTrue(ids.add(b.grid[r][c]!!.id))
    }

    @Test
    fun shuffleLeavesPlayableBoard() {
        repeat(50) { seed ->
            val g = Game(3, 100L + seed)
            g.board.shuffle()
            assertFalse(g.board.hasRuns())
            assertTrue(g.board.hasMove())
        }
    }

    @Test
    fun noMovesBoardGetsShuffledAtTurnEnd() {
        val g = Game(1, 14)
        // Bretter ohne Zug: Muster mit Periode (2x2-Blöcke aus 4 Farben, versetzt) — notfalls prüft der Test nur das Ergebnis
        val b = g.board
        for (r in 0 until ROWS) for (c in 0 until COLS) {
            val col = ((r / 1 % 2) * 2 + (c % 2)) // 4 Farben in 2x2-Kachel: nie 3 in Reihe, nie ein Zug
            b.grid[r][c] = b.create(col)
        }
        if (!b.hasMove()) {
            assertEquals(Outcome.SHUFFLED, g.endTurn())
        }
        assertTrue(b.hasMove())
        assertFalse(b.hasRuns())
    }

    @Test
    fun randomPlaythroughNeverBreaks() {
        for (seed in 0 until 40) {
            val g = Game(1 + seed % 8, 1000L + seed)
            val pick = Random(seed)
            var lastScore = 0
            var turns = 0
            while (g.movesLeft > 0 && turns < 200) {
                val moves = g.board.allMoves()
                assertTrue("Zug muss existieren", moves.isNotEmpty())
                val (a, b) = moves[pick.nextInt(moves.size)]
                val res = g.trySwap(a, b)
                assertEquals(SwapResult.OK, res)
                var guard = 0
                while (true) {
                    val step = g.resolveStep() ?: break
                    assertTrue(step.cleared.isNotEmpty())
                    g.applyGravity()
                    for (r in 0 until ROWS) for (c in 0 until COLS) assertNotNull(g.board.grid[r][c])
                    assertTrue(++guard < 100)
                }
                assertFalse(g.board.hasRuns())
                assertTrue(g.score >= lastScore)
                lastScore = g.score
                val out = g.endTurn()
                if (out == Outcome.WON || out == Outcome.LOST) break
                assertTrue(g.board.hasMove())
                turns++
            }
            assertEquals(g.movesLeft <= 0, g.endTurn().let { it == Outcome.WON || it == Outcome.LOST })
        }
    }

    @Test
    fun freshGameHasNoStarsAndFullMoves() {
        val g = Game(4, 15)
        assertEquals(0, g.stars())
        assertEquals(g.config.moves, g.movesLeft)
        assertFalse(g.targetReached)
    }
}
