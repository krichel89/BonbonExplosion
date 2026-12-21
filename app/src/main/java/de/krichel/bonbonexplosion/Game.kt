package de.krichel.bonbonexplosion

import kotlin.math.min
import kotlin.random.Random

const val ROWS = 8
const val COLS = 8

data class LevelConfig(val level: Int, val moves: Int, val target: Int, val colors: Int) {
    companion object {
        fun of(level: Int): LevelConfig {
            val l = level.coerceAtLeast(1)
            // Zielwerte per Simulation kalibriert (Zufallsspieler: ~7500 Punkte bei 5 Farben, ~5000 bei 6 Farben)
            val target = if (l <= 3) 2500 + 800 * (l - 1) else 4400 + 600 * (l - 4) + 15 * (l - 4) * (l - 4)
            return LevelConfig(
                level = l,
                moves = min(30, 24 + l / 2),
                target = target,
                colors = if (l <= 3) 5 else 6
            )
        }
    }
}

enum class SwapResult { NOT_ADJACENT, NO_MATCH, OK }
enum class Outcome { CONTINUE, SHUFFLED, WON, LOST }

class ClearedCandy(val candy: Candy, val pos: Pos, val mergeTo: Pos?)
class Created(val candy: Candy, val pos: Pos)

class StepResult(
    val cleared: List<ClearedCandy>,
    val created: List<Created>,
    val effects: List<Effect>,
    val points: Int,
    val cascade: Int,
    val combo: Boolean
)

private class Combo(val cells: Set<Pos>, val noTrigger: Set<Pos>, val effects: List<Effect>)

class Game(val level: Int, seed: Long = System.nanoTime()) {
    val config: LevelConfig = LevelConfig.of(level)
    val rng: Random = Random(seed)
    val board = Board(ROWS, COLS, config.colors, rng)

    var score = 0
        private set
    var movesLeft = config.moves
        private set
    var cascade = 0
        private set
    var lastSwap: Pair<Pos, Pos>? = null
        private set

    private var forced: Combo? = null

    init {
        do { board.fillRandom() } while (!board.hasMove())
    }

    val target: Int get() = config.target
    val targetReached: Boolean get() = score >= config.target

    fun stars(): Int = when {
        score >= config.target * 2 -> 3
        score * 2 >= config.target * 3 -> 2
        score >= config.target -> 1
        else -> 0
    }

    /**
     * Versucht einen Tausch. Bei OK ist das Brett bereits getauscht und ein Zug verbraucht;
     * die Auflösung läuft danach über [resolveStep] / [applyGravity].
     */
    fun trySwap(a: Pos, b: Pos): SwapResult {
        if (!a.isAdjacent(b)) return SwapResult.NOT_ADJACENT
        if (!board.inside(a.r, a.c) || !board.inside(b.r, b.c)) return SwapResult.NOT_ADJACENT
        if (board[a] == null || board[b] == null) return SwapResult.NOT_ADJACENT
        if (movesLeft <= 0) return SwapResult.NOT_ADJACENT

        board.swap(a, b)
        val combo = buildCombo(a, b)
        if (combo != null) {
            forced = combo
        } else if (!board.hasRuns()) {
            board.swap(a, b)
            return SwapResult.NO_MATCH
        }
        movesLeft--
        cascade = 0
        lastSwap = a to b
        return SwapResult.OK
    }

    /** Kombination zweier Spezial-Bonbons (nach dem Tausch; a und b sind die beiden Felder). */
    private fun buildCombo(a: Pos, b: Pos): Combo? {
        val ca = board[a] ?: return null
        val cb = board[b] ?: return null
        val rows = board.rows
        val cols = board.cols
        val cells = LinkedHashSet<Pos>()
        val effects = ArrayList<Effect>()

        val cakeA = ca.kind == Kind.CAKE
        val cakeB = cb.kind == Kind.CAKE
        if (cakeA || cakeB) {
            effects.add(Effect(EffectType.COMBO, b))
            if (cakeA && cakeB) {
                for (r in 0 until rows) for (c in 0 until cols) cells.add(Pos(r, c))
                return Combo(cells, setOf(a, b), effects)
            }
            val cakePos = if (cakeA) a else b
            val other = if (cakeA) cb else ca
            val color = other.color
            effects.add(Effect(EffectType.CAKE_ZAP, cakePos, color))
            cells.add(a); cells.add(b)
            for (r in 0 until rows) for (c in 0 until cols) {
                val cd = board.grid[r][c] ?: continue
                if (cd.color != color) continue
                // Torte + Streifen/Bombe: ALLE Bonbons der Farbe werden zu dieser Spezialart
                when (other.kind) {
                    Kind.STRIPE_H, Kind.STRIPE_V ->
                        if (cd !== other) cd.kind = if (board.rng.nextBoolean()) Kind.STRIPE_H else Kind.STRIPE_V
                    Kind.BOMB -> cd.kind = Kind.BOMB
                    else -> {}
                }
                cells.add(Pos(r, c))
            }
            return Combo(cells, setOf(cakePos), effects)
        }

        if (!ca.isSpecial || !cb.isSpecial) return null
        effects.add(Effect(EffectType.COMBO, b))
        val bothStripes = ca.kind != Kind.BOMB && cb.kind != Kind.BOMB
        val bothBombs = ca.kind == Kind.BOMB && cb.kind == Kind.BOMB
        val half = when {
            bothStripes -> 0
            bothBombs -> 3
            else -> 1  // Streifen + Bombe: dreifach breites Kreuz
        }
        if (bothBombs) {
            for (r in b.r - half..b.r + half) for (c in b.c - half..b.c + half)
                if (board.inside(r, c)) cells.add(Pos(r, c))
        } else {
            for (r in 0 until rows) for (c in b.c - half..b.c + half) if (board.inside(r, c)) cells.add(Pos(r, c))
            for (c in 0 until cols) for (r in b.r - half..b.r + half) if (board.inside(r, c)) cells.add(Pos(r, c))
        }
        return Combo(cells, setOf(a, b), effects)
    }

    /**
     * Ein Auflösungsschritt: räumt alle aktuellen Treffer ab (bzw. die erzwungene Kombination).
     * Null, wenn nichts mehr zu tun ist. Danach [applyGravity] aufrufen.
     */
    fun resolveStep(): StepResult? {
        val groups: List<Group>
        val initial: Collection<Pos>
        var noTrigger: Set<Pos> = emptySet()
        val extra = ArrayList<Effect>()
        val f = forced
        val prefer: List<Pos> = if (cascade == 0) lastSwap?.toList().orEmpty() else emptyList()

        if (f != null) {
            forced = null
            initial = f.cells
            noTrigger = f.noTrigger
            extra.addAll(f.effects)
            groups = emptyList()
        } else {
            val runs = board.findRuns()
            if (runs.isEmpty()) return null
            groups = board.groupRuns(runs)
            initial = groups.flatMap { it.cells }
        }
        cascade++

        val creations = ArrayList<Creation>()
        val merge = HashMap<Pos, Pos>()
        for (g in groups) {
            val cr = planCreation(g, prefer) ?: continue
            creations.add(cr)
            for (p in g.cells) if (p != cr.pos) merge[p] = cr.pos
        }

        val exp = board.expand(initial, noTrigger)
        val cleared = ArrayList<ClearedCandy>()
        for (p in exp.cells) {
            val cd = board[p] ?: continue
            cleared.add(ClearedCandy(cd, p, merge[p]))
            board[p] = null
        }
        val created = ArrayList<Created>()
        for (cr in creations) {
            val cd = board.create(cr.color, cr.kind)
            board[cr.pos] = cd
            created.add(Created(cd, cr.pos))
        }

        val points = exp.cells.size * 20 * cascade + exp.triggered * 50
        score += points
        return StepResult(cleared, created, extra + exp.effects, points, cascade, f != null)
    }

    private fun planCreation(g: Group, prefer: List<Pos>): Creation? {
        val longest = g.runs.maxByOrNull { it.cells.size } ?: return null
        val n = longest.cells.size
        val hasH = g.runs.any { it.horizontal }
        val hasV = g.runs.any { !it.horizontal }
        if (n >= 5) {
            val pos = prefer.firstOrNull { it in longest.cells } ?: longest.cells[n / 2]
            return Creation(pos, Kind.CAKE, -1)
        }
        if (hasH && hasV) {
            val h = g.runs.filter { it.horizontal }.flatMap { it.cells }.toSet()
            val v = g.runs.filter { !it.horizontal }.flatMap { it.cells }.toSet()
            val junction = h.intersect(v)
            if (junction.isNotEmpty()) {
                val pos = prefer.firstOrNull { it in junction } ?: junction.first()
                return Creation(pos, Kind.BOMB, g.color)
            }
        }
        if (n == 4) {
            val pos = prefer.firstOrNull { it in longest.cells } ?: longest.cells[1]
            // waagerechte 4er-Reihe -> senkrechter Streifen und umgekehrt
            val kind = if (longest.horizontal) Kind.STRIPE_V else Kind.STRIPE_H
            return Creation(pos, kind, g.color)
        }
        return null
    }

    fun applyGravity(): List<Board.Spawn> = board.applyGravity()

    /** Nach Ende aller Kaskaden aufrufen. */
    fun endTurn(): Outcome {
        cascade = 0
        forced = null
        if (movesLeft <= 0) return if (score >= config.target) Outcome.WON else Outcome.LOST
        if (!board.hasMove()) {
            board.shuffle()
            return Outcome.SHUFFLED
        }
        return Outcome.CONTINUE
    }

    /** Ein möglicher Zug als Tipp. */
    fun findHint(): Pair<Pos, Pos>? {
        val moves = board.allMoves()
        if (moves.isEmpty()) return null
        return moves[Random.Default.nextInt(moves.size)]
    }
}
