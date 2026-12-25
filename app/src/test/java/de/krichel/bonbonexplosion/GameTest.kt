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
                'F' -> b.create(0, Kind.FISH)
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
            for (r in 0 until ROWS) for (c in 0 until COLS) if (g.board.playable(r, c)) assertNotNull(g.board.grid[r][c])
        }
    }

    @Test
    fun levelsGetHarder() {
        assertEquals(0, LevelConfig.of(1).iceTotal)
        assertTrue(LevelConfig.of(1).target > 0)
        assertTrue(LevelConfig.of(8).target > LevelConfig.of(4).target)
        assertTrue(LevelConfig.of(17).target > LevelConfig.of(8).target)
        assertEquals(5, LevelConfig.of(1).colors)
        assertEquals(6, LevelConfig.of(5).colors)
        assertTrue(LevelConfig.of(30).cages > LevelConfig.of(5).cages)
        assertTrue(LevelConfig.of(19).iceTotal > LevelConfig.of(3).iceTotal)
        for (l in 1..80) {
            val c = LevelConfig.of(l)
            assertTrue(if (c.unlimited) c.moves == 0 else c.moves in 22..52)
            assertTrue(c.iceTotal <= LevelConfig.iceBudget(l))
            // Eis nie am äußersten Rand, Ziel immer vorhanden (Punkte oder Eis)
            for (r in 0 until c.rows) for (col in 0 until c.cols)
                if (r == 0 || col == 0 || r == c.rows - 1 || col == c.cols - 1) assertEquals(0, c.ice[r][col])
            assertTrue(c.target > 0 || c.hasTasks)
            for (r in 0 until c.rows) for (col in 0 until c.cols) if (r < c.top[col]) assertEquals(0, c.ice[r][col])
            assertTrue(c.top.all { it <= 3 })
        }
        // ab Level 7 gibt es zweilagiges, ab Level 13 dreilagiges Eis
        assertTrue(LevelConfig.of(11).ice.any { row -> row.any { it >= 2 } })
        for (l in 1..80) { val c = LevelConfig.of(l); assertTrue(c.ice.all { row -> row.all { it <= 2 } }); assertFalse(c.hasIce && c.cages > 0) }
    }

    @Test
    fun threeInARowIsFoundAndCleared() {
        val g = classic(1, 1)
        val rows = emptyRows()
        rows[7] = "33300000"
        load(g, *rows)
        val runs = g.board.findRuns()
        assertTrue(runs.any { it.horizontal && it.cells.size == 3 && it.color == 3 })
    }

    @Test
    fun invalidSwapIsRevertedAndFree() {
        val g = classic(1, 2)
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
        val g = classic(1, 3)
        assertEquals(SwapResult.NOT_ADJACENT, g.trySwap(Pos(0, 0), Pos(2, 2)))
        assertEquals(SwapResult.NOT_ADJACENT, g.trySwap(Pos(0, 0), Pos(1, 1)))
    }

    @Test
    fun fourInARowMakesStripe() {
        val g = classic(1, 4)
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
        val g = classic(1, 5)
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
        val g = classic(1, 6)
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
        val g = classic(1, 7)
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
        val g = classic(1, 8)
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
        val g = classic(1, 9)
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
        val g = classic(1, 10)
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
        val g = classic(1, 11)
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
        val g = classic(1, 12)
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
        val g = classic(1, 13)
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
        val g = classic(1, 14)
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
                    for (r in 0 until ROWS) for (c in 0 until COLS) if (g.board.playable(r, c)) assertNotNull(g.board.grid[r][c])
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
            assertTrue(g.goalsMet || g.movesLeft <= 0 || turns >= 200)
        }
    }

    @Test
    fun freshGameHasNoStarsAndFullMoves() {
        val g = classic(4, 15)
        assertEquals(0, g.stars())
        assertEquals(g.config.moves, g.movesLeft)
        assertFalse(g.targetReached)
    }

    @Test
    fun clearingCandiesBreaksIceLayerByLayer() {
        val g = classic(2, 20)
        load(g, *emptyRows())
        val b = g.board
        for (r in 0 until ROWS) for (c in 0 until COLS) b.ice[r][c] = 0
        b.ice[7][0] = 2; b.ice[7][1] = 1
        b.grid[7][0] = b.create(4); b.grid[7][1] = b.create(4); b.grid[7][2] = b.create(0); b.grid[7][3] = b.create(4)
        b.grid[6][2] = b.create(4)
        assertEquals(SwapResult.OK, g.trySwap(Pos(6, 2), Pos(7, 2)))
        val step = g.resolveStep()!!
        assertEquals(2, step.iceHits.size)
        assertEquals(1, b.ice[7][0])       // 2 Schichten -> 1 übrig
        assertEquals(0, b.ice[7][1])
        assertTrue(step.iceBroken.contains(Pos(7, 1)))
        assertFalse(step.iceBroken.contains(Pos(7, 0)))
    }

    @Test
    fun cagedCandyCannotBeSwappedButOpensOnMatch() {
        val g = classic(1, 21)
        load(g, *emptyRows())
        val b = g.board
        b.grid[7][0] = b.create(4); b.grid[7][1] = b.create(4); b.grid[7][2] = b.create(0); b.grid[7][3] = b.create(4)
        b.grid[6][2] = b.create(4)
        b.grid[7][1]!!.locked = 1
        // Käfig-Bonbon darf nicht getauscht werden
        assertEquals(SwapResult.LOCKED, g.trySwap(Pos(7, 1), Pos(7, 2)))
        assertFalse(b.swapIsValid(Pos(7, 1), Pos(6, 1)))
        // Match über den Käfig: Käfig geht auf, Bonbon bleibt, der Rest verschwindet
        val caged = b.grid[7][1]!!
        assertEquals(SwapResult.OK, g.trySwap(Pos(6, 2), Pos(7, 2)))
        val step = g.resolveStep()!!
        assertEquals(listOf(Pos(7, 1)), step.cagesBroken)
        assertTrue(caged === b.grid[7][1])
        assertEquals(0, caged.locked)
        assertEquals(3, step.cleared.size)   // 4er-Reihe minus das Käfig-Bonbon
    }

    @Test
    fun levelEndsAsSoonAsGoalIsMet() {
        // Eis-Level: nach dem Räumen des letzten Eises ist das Level geschafft, auch mit vielen Zügen übrig
        val g = classic(2, 22)
        for (r in 0 until ROWS) for (c in 0 until COLS) g.board.ice[r][c] = 0
        assertTrue(g.goalsMet)
        assertTrue(g.movesLeft > 10)
        assertEquals(Outcome.WON, g.endTurn())
        assertEquals(3, g.stars())
        // solange Eis liegt, nicht
        val h = classic(2, 23)
        assertFalse(h.goalsMet)
        assertEquals(0, h.stars())
    }

    @Test
    fun starsDependOnRemainingMoves() {
        val g = classic(2, 24)
        for (r in 0 until ROWS) for (c in 0 until COLS) g.board.ice[r][c] = 0
        g.movesLeft = (g.config.moves * 0.5f).toInt(); assertEquals(3, g.stars())
        g.movesLeft = (g.config.moves * 0.2f).toInt(); assertEquals(2, g.stars())
        g.movesLeft = 1; assertEquals(1, g.stars())
    }

    @Test
    fun shuffleKeepsCagedCandiesInPlace() {
        val g = classic(1, 25)
        val b = g.board
        b.grid[2][2]!!.locked = 1
        val id = b.grid[2][2]!!.id
        repeat(20) { b.shuffle() }
        assertEquals(id, b.grid[2][2]!!.id)
        assertEquals(1, b.grid[2][2]!!.locked)
    }

    /** Ein einfacher Greedy-Spieler: wählt den Zug mit dem größten Fortschritt. */
    private fun greedyWins(level: Int, seed: Long): Boolean {
        val g = Game(level, seed)
        val rnd = Random(seed)
        var guard = 0
        while (!g.goalsMet && g.movesLeft > 0 && guard++ < 400) {
            val moves = g.board.allMoves()
            if (moves.isEmpty()) { g.board.shuffle(); continue }
            var best = moves[0]
            var bestV = -1e18
            for ((a, b) in moves) {
                val g2 = g.copy(rnd.nextLong())
                val ice0 = g2.board.iceLeft()
                val s0 = g2.score
                val ob0 = obstacleHp(g2)
                g2.trySwap(a, b)
                var cages = 0
                while (true) { val st = g2.resolveStep() ?: break; cages += st.cagesBroken.size; g2.applyGravity() }
                val v = (ice0 - g2.board.iceLeft()) * 100.0 + (ob0 - obstacleHp(g2)) * 120.0 + cages * 40.0 + (g2.score - s0) * (if (g.config.target == 0) 0.01 else 1.0) + rnd.nextDouble()
                if (v > bestV) { bestV = v; best = a to b }
            }
            g.trySwap(best.first, best.second)
            while (g.resolveStep() != null) g.applyGravity()
            if (!g.goalsMet && !g.board.hasMove()) g.board.shuffle()
        }
        return g.goalsMet
    }

    private fun obstacleHp(g: Game): Int {
        var n = 0
        for (r in 0 until ROWS) for (c in 0 until COLS) g.board.grid[r][c]?.let { if (it.isObstacle) n += 1 + it.locked }
        return n
    }

    @Test
    fun levelsAreWinnableForAGreedyPlayer() {
        for (level in intArrayOf(1, 2, 3, 5, 6, 7, 8, 9, 10, 11, 14, 15, 19, 20, 25, 30, 35, 40)) {
            var wins = 0
            for (seed in 0 until 8) if (greedyWins(level, 700L + seed)) wins++
            assertTrue("Level $level: nur $wins von 8 geschafft", wins >= 5)
        }
    }

    @Test
    fun squareMakesFish() {
        val g = Game(1, 5L)
        val rows = emptyRows()
        rows[3] = rows[3].replaceRange(2, 4, "33")
        rows[4] = rows[4].replaceRange(2, 4, "33")
        load(g, *rows)
        assertTrue(g.board.hasRuns())
        val st = g.resolveStep()!!
        assertEquals(4, st.cleared.size)
        assertEquals(1, st.created.size)
        assertEquals(Kind.FISH, st.created[0].candy.kind)
    }

    @Test
    fun fishClearsNeighboursAndThreeMore() {
        val g = Game(1, 6L)
        val rows = emptyRows()
        rows[4] = rows[4].replaceRange(4, 5, "F")
        load(g, *rows)
        val e = g.board.expand(listOf(Pos(4, 4)))
        assertEquals(1 + 4 + 3, e.cells.size)
        assertEquals(1, e.triggered)
        assertEquals(3, e.effects[0].targets.size)
    }

    @Test
    fun startBoardsHaveNoSquares() {
        repeat(100) { seed ->
            val g = Game(3, seed.toLong())
            assertTrue(g.board.findRuns().none { it.square })
        }
    }

    @Test
    fun finaleDropsJokersAndTerminates() {
        repeat(30) { seed ->
            val g = Game(2, seed.toLong())
            val drops = g.dropJokers(6)
            assertEquals(6, drops.size)
            assertTrue(drops.all { it.second.candy.isSpecial })
            val before = g.score
            for ((_, cr) in drops) {
                val pos = g.board.posOf(cr.candy.id) ?: continue
                if (!g.triggerAt(pos)) continue
                var guard = 0
                while (g.resolveStep() != null) { g.applyGravity(); assertTrue(guard++ < 400) }
            }
            assertTrue(g.score > before)
            assertFalse(g.board.hasRuns())
        }
    }

    @Test
    fun blocksTakeDamageFromNeighbourMatchesAndFall() {
        val g = Game(1, 9L)
        val rows = emptyRows()
        rows[4] = rows[4].replaceRange(2, 5, "333")
        load(g, *rows)
        g.board.grid[3][3] = g.board.create(-1, Kind.BLOCK)   // über der Dreierreihe
        g.board.grid[5][3] = g.board.create(-1, Kind.BLOCK).also { it.locked = 1 }   // darunter, 2 Treffer
        val st = g.resolveStep()!!
        assertEquals(1, st.obstacleHits.size)
        assertTrue(g.board.grid[5][3] != null && g.board.grid[5][3]!!.locked == 0)
        assertTrue(g.board.grid[3][3] == null)   // einfacher Block ist weg
        assertEquals(1, g.board.obstacleCount())
    }

    @Test
    fun obstaclesAreNotSwappableAndNeverMatch() {
        val g = Game(1, 10L)
        load(g, *emptyRows())
        g.board.grid[0][0] = g.board.create(-1, Kind.BLOCK)
        g.board.grid[0][1] = g.board.create(-1, Kind.BLOCK)
        g.board.grid[0][2] = g.board.create(-1, Kind.BLOCK)
        assertFalse(g.board.hasRuns())
        assertEquals(SwapResult.LOCKED, g.trySwap(Pos(0, 0), Pos(1, 0)))
        assertFalse(g.board.swapIsValid(Pos(0, 0), Pos(1, 0)))
    }

    @Test
    fun goalNeedsObstaclesGone() {
        val g = Game(3, 12L)   // Blöcke-Level, kein Punkteziel
        assertTrue(g.config.blocks > 0)
        assertFalse(g.goalsMet)
        for (r in 0 until ROWS) for (c in 0 until COLS) if (g.board.grid[r][c]?.isObstacle == true) g.board.grid[r][c] = g.board.create(0)
        assertTrue(g.goalsMet)
    }

    @Test
    fun shapedBoardsFillAndFallWithinPlayableArea() {
        for (lv in 1..60) {
            val g = Game(lv, lv.toLong())
            for (r in 0 until ROWS) for (c in 0 until COLS) {
                if (!g.board.playable(r, c)) assertTrue(g.board.grid[r][c] == null)
                else assertNotNull(g.board.grid[r][c])
            }
            // alles räumen und neu füllen: Löcher bleiben leer
            for (r in 0 until ROWS) for (c in 0 until COLS) { g.board.grid[r][c] = null; g.board.ice[r][c] = 0 }
            g.board.applyGravity()
            for (r in 0 until ROWS) for (c in 0 until COLS) assertEquals(g.board.playable(r, c), g.board.grid[r][c] != null)
        }
    }

    @Test
    fun cakeComboOpensCagesOfThatColor() {
        val g = Game(1, 21L)
        val rows = emptyRows()
        load(g, *rows)
        val col = g.board.grid[0][0]!!.color
        g.board.grid[5][5] = g.board.create(col).also { it.locked = 1 }
        g.board.grid[4][4] = g.board.create(-1, Kind.CAKE)
        g.board.grid[4][5] = g.board.create(col)
        val combo = g.trySwap(Pos(4, 4), Pos(4, 5))
        assertEquals(SwapResult.OK, combo)
        val st = g.resolveStep()!!
        assertTrue(st.cagesBroken.contains(Pos(5, 5)))
        assertTrue(g.board.grid[5][5] != null && g.board.grid[5][5]!!.locked == 0)
    }

    @Test
    fun jokersWorkWithoutMoves() {
        val g = Game(1, 22L)
        val moves = g.movesLeft
        assertTrue(g.useShuffle())
        assertFalse(g.board.hasRuns())
        assertTrue(g.board.hasMove())
        assertTrue(g.useJoker(JOKER_HAMMER, Pos(3, 3)))
        val one = g.resolveStep()!!
        assertEquals(1, one.cleared.size)
        g.applyGravity()
        while (g.resolveStep() != null) g.applyGravity()
        assertTrue(g.useJoker(JOKER_BOOM, Pos(4, 4)))
        val nine = g.resolveStep()!!
        assertTrue(nine.cleared.size >= 9)
        assertEquals(moves, g.movesLeft)
        assertEquals(1, g.jokers[JOKER_HAMMER])
        assertEquals(0, g.jokers[JOKER_BOOM])
        assertFalse(g.useJoker(JOKER_BOOM, Pos(2, 2)))
        g.useShuffle(); assertFalse(g.useShuffle())
    }

    @Test fun freeGameIsEndlessWithoutGoalAndFinale() {
        val c = LevelConfig.of(FREE_LEVEL)
        assertTrue(c.unlimited && c.rows == 12 && c.cols == 9)
        assertTrue(!c.hasIce && c.blocks == 0 && c.cages == 0 && c.target == 0)
        assertFalse(LevelConfig.of(10).unlimited)
        val g = Game(FREE_LEVEL, 5L)
        assertEquals(12, ROWS); assertEquals(9, COLS)
        assertFalse(g.goalsMet)
        var swaps = 0
        for (i in 0 until 300) {
            val m = g.board.allMoves().firstOrNull() ?: break
            if (g.trySwap(m.first, m.second) != SwapResult.OK) continue
            swaps++
            while (g.resolveStep() != null) g.applyGravity()
            val o = g.endTurn()
            assertTrue(o == Outcome.CONTINUE || o == Outcome.SHUFFLED)
        }
        assertTrue(swaps > 100)
        assertEquals(UNLIMITED_MOVES, g.movesLeft)
        repeat(5) { assertTrue(g.useShuffle()) }
        Game(1, 1L); assertEquals(11, ROWS); assertEquals(9, COLS)
    }

    @Test fun frozenCandyStaysPutAndCannotBeSwapped() {
        val g = classic(1, 3L)
        val b = g.board
        b.ice[4][3] = 1; b.ice[7][2] = 2
        val a = b.grid[4][3]!!; val low = b.grid[7][2]!!
        assertEquals(SwapResult.LOCKED, g.trySwap(Pos(4, 3), Pos(4, 4)))
        assertFalse(b.swapIsValid(Pos(7, 2), Pos(7, 3)))
        for (r in 0 until ROWS) for (c in intArrayOf(2, 3)) if (b.ice[r][c] == 0) b.grid[r][c] = null
        b.applyGravity()
        assertTrue(a === b.grid[4][3] && low === b.grid[7][2])
        for (r in 0 until ROWS) for (c in 0 until COLS) assertNotNull(b.grid[r][c])
        repeat(5) { b.shuffle() }
        assertTrue(a === b.grid[4][3] && low === b.grid[7][2])
    }

    /** Level mit 8×8-Feld, für die Tests mit fest vorgegebenen Brettmustern. */
    private fun classic(level: Int, seed: Long): Game {
        LevelConfig.standardSize = 8; LevelConfig.standardCols = 8
        try { return Game(level, seed) } finally { LevelConfig.standardSize = BASE_ROWS; LevelConfig.standardCols = BASE_COLS }
    }

    @Test fun levelsUseBiggerFields() {
        assertEquals(11, LevelConfig.of(1).rows); assertEquals(9, LevelConfig.of(1).cols)
        assertEquals(12, LevelConfig.of(5).rows); assertEquals(9, LevelConfig.of(5).cols)
    }

    @Test fun squareWithAttachedLineStillMakesFish() {
        val g = classic(1, 40L)
        val b = g.board
        // Grundmuster ohne Treffer, darin ein 2x2 (Farbe 0), an dem eine Dreierreihe hängt
        for (r in 0 until ROWS) for (c in 0 until COLS) b.grid[r][c] = b.create(1 + (c + 2 * r) % 4)
        for ((r, c) in listOf(6 to 0, 6 to 1, 6 to 2, 7 to 0, 7 to 2)) b.grid[r][c] = b.create(0)
        b.grid[7][1] = b.create(5)
        assertEquals(SwapResult.OK, g.trySwap(Pos(7, 1), Pos(7, 2)))
        val step = g.resolveStep()!!
        assertTrue(step.created.any { it.candy.kind == Kind.FISH })
    }

    private fun levelWithShape(shape: Int): Int = (4..400).first { LevelConfig.shapeOf(it) == shape && !LevelConfig.isBig(it) }

    @Test fun maskedShapesKeepHolesEmptyAndFillTheRest() {
        for (shape in listOf(6, 7, LevelConfig.SHAPE_TRANSPORT)) {
            val g = Game(levelWithShape(shape), 3L)
            val b = g.board
            repeat(8) {
                val m = b.allMoves().firstOrNull() ?: return@repeat
                g.trySwap(m.first, m.second)
                while (true) { g.resolveStep() ?: break; b.applyGravity() }
                for (r in 0 until ROWS) for (c in 0 until COLS) assertEquals(!b.playable(r, c), b.grid[r][c] == null)
                g.endTurn()
            }
        }
    }

    @Test fun transporterFeedsRightColumnFromLeft() {
        val g = Game(levelWithShape(LevelConfig.SHAPE_TRANSPORT), 4L)
        val b = g.board
        for (row in b.ice) row.fill(0)
        assertEquals(0, b.link[5])
        val lowestLeft = b.grid[ROWS - 1][0]
        b.grid[ROWS - 1][5] = null
        b.applyGravity()
        assertTrue(b.grid[0][5] === lowestLeft)
    }

    @Test fun difficultyChangesMovesAndTarget() {
        val normal = LevelConfig.of(1)
        LevelConfig.difficulty = 10
        val hard = LevelConfig.of(1)
        LevelConfig.difficulty = -10
        val easy = LevelConfig.of(1)
        LevelConfig.difficulty = 0
        assertTrue(hard.moves < normal.moves && normal.moves < easy.moves)
        assertTrue(hard.target > normal.target && normal.target > easy.target)
        assertTrue(LevelConfig.of(1).moves == normal.moves)
    }
}
