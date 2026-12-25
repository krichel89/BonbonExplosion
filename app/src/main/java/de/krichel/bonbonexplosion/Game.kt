package de.krichel.bonbonexplosion

import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

/** Feldgröße des laufenden Spiels: normal 9×9, in jedem 5. Level und im Freien Spiel 9×10. Setzt [Game] beim Start. */
var ROWS = 11
var COLS = 9
/** Nummer des Freien Spiels (keine Zugbegrenzung, größeres Feld) – kein Level der Reihe. */
const val FREE_LEVEL = 0
const val BIG_ROWS = 12
const val BIG_COLS = 9
const val BASE_ROWS = 11
const val BASE_COLS = 9
const val FREE_ROWS = 12
const val FREE_COLS = 9

/**
 * Ein Level. Jedes Level hat ein Thema aus diesen Bausteinen:
 *  S = Punkte-Ziel, I = Eis, C = Käfig-Bonbons, B = Blöcke (daneben räumen).
 * Dazu kommt eine Spielfeld-Form (Spalten verschieden hoch).
 */
class LevelConfig(
    val level: Int,
    val moves: Int,
    val target: Int,
    val colors: Int,
    val ice: Array<IntArray>,
    val cages: Int,
    val blocks: Int = 0,
    val blockHp: Int = 1,
    val shape: Int = 0,
    val top: IntArray = IntArray(COLS),
    val rows: Int = BASE_ROWS,
    val cols: Int = BASE_COLS,
    /** Entspannungs-Level: keine Zugbegrenzung, größeres Feld. */
    val unlimited: Boolean = false,
    /** Form mit Löchern: je Zeile ein Text, '.' = Loch. */
    val mask: Array<String>? = null,
    val link: IntArray = IntArray(cols) { -1 }
) {
    fun playable(r: Int, c: Int): Boolean = r >= top[c] && mask?.get(r)?.get(c) != '.'

    val iceTotal: Int get() = ice.sumOf { it.sum() }
    val hasIce: Boolean get() = iceTotal > 0
    val hasObstacles: Boolean get() = blocks > 0
    /** Ziele außer Punkten (Eis, Blöcke) vorhanden? */
    val hasTasks: Boolean get() = hasIce || hasObstacles

    /** Kurzbeschreibung des Ziels, z. B. "Eis + Blöcke". */
    fun goalText(): String {
        val parts = ArrayList<String>()
        if (hasIce) parts.add("Eis")
        if (blocks > 0) parts.add("Blöcke")
        if (target > 0) parts.add("Ziel ${"%,d".format(target).replace(',', '.')}")
        return parts.joinToString(" + ")
    }

    companion object {
        /** Kantenlänge normaler Level. Nur die Tests mit festen Brettmustern stellen 8 ein. */
        var standardSize = BASE_ROWS
        var standardCols = BASE_COLS

        /** Schwierigkeit -10 (sehr leicht) .. 0 (normal) .. +10 (sehr schwer). */
        var difficulty = 0
        const val MAX_DIFFICULTY = 10

        /** Züge je Level, per Simulation mit einem Greedy-Bot kalibriert (siehe Tests/Sim). */
        private val MOVES = intArrayOf(
            0, 22, 22, 22, 22, 22, 22, 23, 22, 22, 22, 23, 22, 22, 23, 33, 45, 22, 28, 45, 23,
            22, 28, 22, 26, 30, 36, 22, 28, 45, 23, 26, 36, 22, 22, 38, 33, 22, 23, 45, 23
        )

        /** Ab Level 41 wiederholt sich der Rhythmus der Themen (Periode 10). */
        fun movesFor(l: Int): Int = min(48, EASE_MOVES + if (l < MOVES.size) MOVES[l] else MOVES[MOVES.size - 10 + (l - MOVES.size) % 10])

        /** Zusatzzüge gegenüber der Bot-Kalibrierung: das Spiel soll insgesamt leichter sein. */
        private const val EASE_MOVES = 3

        fun isFree(l: Int): Boolean = l == FREE_LEVEL

        /** Jedes 5. Level (ab 5) hat ein größeres Feld (9×10) und etwas mehr Züge. */
        fun isBig(l: Int): Boolean = l >= 5 && l % 5 == 0

        private val INTRO = arrayOf("S", "I", "B", "S", "SC", "B", "I", "SC", "IB", "BC", "IB", "SB")
        private val CYCLE = arrayOf("SC", "B", "I", "IB", "SC", "BC", "I", "BC", "SB", "IB")

        /** Thema des Levels als Buchstaben (S, I, C, B, O). */
        fun theme(l: Int): String = if (l <= INTRO.size) INTRO[l - 1] else CYCLE[(l - INTRO.size - 1) % CYCLE.size]

        fun isScoreLevel(l: Int): Boolean = 'S' in theme(l)

        private val SHAPES = arrayOf(
            intArrayOf(0, 0, 0, 0, 0, 0, 0, 0, 0),   // volles Feld
            intArrayOf(3, 2, 1, 0, 0, 0, 1, 2, 3),   // Pyramide
            intArrayOf(0, 0, 0, 2, 2, 2, 0, 0, 0),   // Burg
            intArrayOf(0, 1, 2, 3, 3, 3, 2, 1, 0),   // Tal
            intArrayOf(2, 1, 0, 0, 0, 0, 0, 1, 2),   // abgerundete Ecken
            intArrayOf(0, 0, 0, 3, 3, 3, 0, 0, 0)    // zwei Türme
        )
        const val SHAPE_COUNT = 10
        const val SHAPE_TRANSPORT = 9

        private const val FULL = "#########"
        private const val GAP = "........."
        private const val SPLIT = "####.####"

        /** Formen 6..9 (11x9, '.' = Loch). */
        private val MASKS = arrayOf<Array<String>?>(
            // zwei Etagen
            arrayOf(FULL, FULL, FULL, FULL, FULL, GAP, FULL, FULL, FULL, FULL, FULL),
            // vier Inseln
            arrayOf(SPLIT, SPLIT, SPLIT, SPLIT, SPLIT, GAP, SPLIT, SPLIT, SPLIT, SPLIT, SPLIT),
            null,   // 8: gestrichen
            // Transporter: links unten geht es rechts oben weiter
            Array(11) { SPLIT }
        )

        fun maskOf(shape: Int): Array<String>? = MASKS.getOrNull(shape - 6)

        /** Form des Spielfelds: die ersten Level voll, danach abwechselnd. */
        fun shapeOf(l: Int): Int {
            val s = if (l <= 3) 0 else (l * 7 + l / 3) % SHAPE_COUNT
            return if (s == 8) 0 else s   // Form 8 (Löcher in der Mitte) ist gestrichen
        }

        fun of(level: Int): LevelConfig {
            val free = isFree(level)
            val l = if (free) 20 else level.coerceAtLeast(1)   // das Freie Spiel nimmt die Zutaten von Level 20
            val th = if (free) "" else theme(l)   // Freies Spiel: endlos, ohne Ziel, ohne Hindernisse
            val score = 'S' in th
            val big = !free && isBig(l)
            val rows = if (free) FREE_ROWS else if (big) BIG_ROWS else standardSize
            val cols = if (free) FREE_COLS else if (big) BIG_COLS else standardCols
            val baseMoves = if (free) 0 else movesFor(l) + (if (big) 4 else 0)
            // neben Blöcken, im engen Tal und auf geteilten Feldern gibt es weniger Punkte je Zug
            val factor = if (!big && shapeOf(l) >= 6) 7 else if ('B' in th || shapeOf(l) == 3) 8 else 10
            val baseTarget = if (!score) 0 else (baseMoves * min(200, 100 + 6 * l) * factor / 600) * 50
            val hard = difficulty.coerceIn(-MAX_DIFFICULTY, MAX_DIFFICULTY)
            // je Stufe 5 % weniger Züge und 4 % mehr Punkteziel (oder umgekehrt)
            val moves = if (free) 0 else max(6, (baseMoves * (100 - 5 * hard) + 50) / 100)
            val target = baseTarget * (100 + 4 * hard) / 100 / 50 * 50
            val cages = if ('C' in th) max(2, min(6, (l - 3) / 2)) + (if (free) 2 else if (big) 1 else 0) else 0
            val shape = if (free || big) 0 else shapeOf(l)
            val top = if (free || big) IntArray(cols) else SHAPES.getOrNull(shape)?.copyOf(cols) ?: IntArray(cols)
            val mask = maskOf(shape)?.takeIf { it.size == rows && it[0].length == cols }
            val link = IntArray(cols) { -1 }
            if (mask != null && shape == SHAPE_TRANSPORT) for (i in 0 until 4) link[5 + i] = i
            val ice = if ('I' in th) iceLayout(l, rows, cols, top, mask) else emptyIce(rows, cols)
            val blocks = if (free) 0 else (if (big) 2 else 0) + when (th) {
                "B" -> min(16, 6 + l / 2)
                "BC" -> min(10, 4 + l / 3)
                else -> if ('B' in th) min(6, 2 + l / 4) else 0
            }.let { if (mask != null) it * 2 / 3 else it }
            return LevelConfig(
                if (free) FREE_LEVEL else l, moves, target, if (l <= 3 || (mask != null && shape == 7)) 5 else 6, ice, cages,   // vier schmale Inseln: eine Farbe weniger
                blocks, 1, shape, top, rows, cols, free, mask, link
            )
        }

        private fun emptyIce(rows: Int, cols: Int) = Array(rows) { IntArray(cols) }

        /**
         * Eisfeld des Levels. Festgefrorene Bonbons lassen sich nur durch Reihen von außen räumen,
         * darum liegt Eis verstreut: kein Eisfeld hat mehr als ein Eis-Nachbarfeld, der Rand bleibt frei.
         * Höchstens 2 Schichten (ab Level 7, innen).
         */
        fun iceLayout(level: Int, rows: Int = BASE_ROWS, cols: Int = BASE_COLS, top: IntArray = IntArray(cols), mask: Array<String>? = null): Array<IntArray> {
            val ice = emptyIce(rows, cols)
            val rnd = Random(level * 31L + 7)
            val pattern = (level * 5 + level / 4) % 4
            fun preferred(p: Pos): Boolean = when (pattern) {
                0 -> p.r >= rows / 2                                  // untere Hälfte
                1 -> Math.abs(2 * p.r - (rows - 1)) + Math.abs(2 * p.c - (cols - 1)) <= rows - 1   // Raute
                2 -> min(min(p.r, p.c), min(rows - 1 - p.r, cols - 1 - p.c)) == 1   // Rahmen
                else -> (p.r + p.c) % 2 == 0                          // Schachbrett
            }
            val cells = ArrayList<Pos>()
            for (r in 1 until rows - 1) for (c in 1 until cols - 1) if (r >= top[c] && mask?.get(r)?.get(c) != '.') cells.add(Pos(r, c))
            cells.shuffle(rnd)
            cells.sortBy { if (preferred(it)) 0 else 1 }
            fun neighbours(p: Pos) = listOf(Pos(p.r - 1, p.c), Pos(p.r + 1, p.c), Pos(p.r, p.c - 1), Pos(p.r, p.c + 1))
                .filter { ice[it.r][it.c] > 0 }
            var count = min(18, 6 + level / 3) + (if (isBig(level)) 2 else 0) - (if ('B' in theme(level)) 4 else 0) - (if (mask != null) 4 else 0)
            var total = 0
            for (p in cells) {
                if (count == 0 || total >= iceBudget(level)) break
                val near = neighbours(p)
                if (near.size > 1 || near.any { neighbours(it).isNotEmpty() }) continue
                val inner = min(min(p.r, p.c), min(rows - 1 - p.r, cols - 1 - p.c)) >= 2
                val layers = if (level >= 7 && inner && total + 2 <= iceBudget(level) && rnd.nextBoolean()) 2 else 1
                ice[p.r][p.c] = layers
                total += layers
                count--
            }
            return ice
        }

        /** Obergrenze der Eisschichten je Level. */
        fun iceBudget(level: Int): Int = min(28, 8 + level)
    }
}

enum class SwapResult { NOT_ADJACENT, NO_MATCH, LOCKED, OK }
enum class Outcome { CONTINUE, SHUFFLED, WON, LOST }

class ClearedCandy(val candy: Candy, val pos: Pos, val mergeTo: Pos?)
class Created(val candy: Candy, val pos: Pos)

class StepResult(
    val cleared: List<ClearedCandy>,
    val created: List<Created>,
    val effects: List<Effect>,
    val points: Int,
    val cascade: Int,
    val combo: Boolean,
    val iceHits: List<Pos> = emptyList(),      // Felder, auf denen eine Eisschicht abgetragen wurde
    val iceBroken: List<Pos> = emptyList(),    // davon: Eis jetzt ganz weg
    val cagesBroken: List<Pos> = emptyList(),  // geöffnete Käfige
    val obstacleHits: List<Pos> = emptyList()  // Blöcke, die getroffen, aber noch nicht weg sind
)

const val UNLIMITED_MOVES = 99
const val JOKER_SHUFFLE = 0
const val JOKER_HAMMER = 1
const val JOKER_BOOM = 2

private val NEIGHBOURS = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)

private class Combo(val cells: Set<Pos>, val noTrigger: Set<Pos>, val effects: List<Effect>)

class Game private constructor(val level: Int, seed: Long, empty: Boolean) {
    constructor(level: Int, seed: Long = System.nanoTime()) : this(level, seed, false)

    val config: LevelConfig = LevelConfig.of(level).also { ROWS = it.rows; COLS = it.cols }
    val rng: Random = Random(seed)
    val board = Board(ROWS, COLS, config.colors, rng)

    var score = 0
        private set
    var movesLeft = if (config.unlimited) UNLIMITED_MOVES else config.moves
        internal set
    var cascade = 0
        private set
    var lastSwap: Pair<Pos, Pos>? = null
        private set

    private var forced: Combo? = null

    init {
        if (!empty) {
            for (c in 0 until COLS) board.top[c] = config.top[c]
            config.link.copyInto(board.link)
            for (r in 0 until ROWS) for (c in 0 until COLS) board.hole[r][c] = config.mask?.get(r)?.get(c) == '.'
            for (r in 0 until ROWS) for (c in 0 until COLS) board.ice[r][c] = config.ice[r][c]
            do {
                for (r in 0 until ROWS) for (c in 0 until COLS) board.grid[r][c] = null
                board.fillRandom()
                placeCages()
                placeObstacles(Kind.BLOCK, config.blocks, config.blockHp - 1)
            } while (!board.hasMove())
        }
    }

    private fun placeCages() {
        var left = config.cages
        var guard = 0
        while (left > 0 && guard++ < 500) {
            val cd = board.grid[rng.nextInt(ROWS)][rng.nextInt(COLS)] ?: continue
            if (cd.locked == 0) { cd.locked = 1; left-- }
        }
    }

    private fun placeObstacles(kind: Kind, count: Int, extraHp: Int) {
        var left = count
        var guard = 0
        while (left > 0 && guard++ < 800) {
            val r = rng.nextInt(ROWS)
            val c = rng.nextInt(COLS)
            val cd = board.grid[r][c] ?: continue
            if (cd.locked > 0 || cd.isObstacle || board.frozen(r, c)) continue
            board.grid[r][c] = board.create(-1, kind).also { it.locked = extraHp }
            left--
        }
    }

    /** Unabhängige Kopie (für Bots/Simulationen). */
    fun copy(seed: Long): Game {
        val g = Game(level, seed, true)
        g.board.copyFrom(board)
        g.score = score
        g.movesLeft = movesLeft
        g.cascade = cascade
        g.lastSwap = lastSwap
        g.forced = forced
        return g
    }

    val target: Int get() = config.target

    /** Übrige Züge für Zugbonus und Finale; im Entspannungs-Level pauschal 5. */
    val spareMoves: Int get() = if (config.unlimited) 5 else movesLeft

    /** Alle Ziele des Levels erreicht (Punkte und Eis)? Dann ist das Level geschafft. */
    val goalsMet: Boolean get() = !config.unlimited && score >= config.target && board.iceLeft() == 0 && board.obstacleCount() == 0
    val targetReached: Boolean get() = goalsMet

    /** Sterne nach übrig gebliebenen Zügen: 1 = geschafft, 2 = ≥15 %, 3 = ≥40 % der Züge übrig. */
    fun stars(): Int {
        if (!goalsMet) return 0
        if (config.unlimited) return 3
        val ratio = movesLeft.toFloat() / config.moves
        return when {
            ratio >= 0.4f -> 3
            ratio >= 0.15f -> 2
            else -> 1
        }
    }

    /**
     * Versucht einen Tausch. Bei OK ist das Brett bereits getauscht und ein Zug verbraucht;
     * die Auflösung läuft danach über [resolveStep] / [applyGravity].
     */
    fun trySwap(a: Pos, b: Pos): SwapResult {
        if (!a.isAdjacent(b)) return SwapResult.NOT_ADJACENT
        if (!board.inside(a.r, a.c) || !board.inside(b.r, b.c)) return SwapResult.NOT_ADJACENT
        val ca0 = board[a]
        val cb0 = board[b]
        if (ca0 == null || cb0 == null) return SwapResult.NOT_ADJACENT
        if (movesLeft <= 0) return SwapResult.NOT_ADJACENT
        if (ca0.locked > 0 || cb0.locked > 0 || ca0.isObstacle || cb0.isObstacle) return SwapResult.LOCKED
        if (board.frozen(a.r, a.c) || board.frozen(b.r, b.c)) return SwapResult.LOCKED

        board.swap(a, b)
        val combo = buildCombo(a, b)
        if (combo != null) {
            forced = combo
        } else if (!board.hasRuns()) {
            board.swap(a, b)
            return SwapResult.NO_MATCH
        }
        if (!config.unlimited) movesLeft--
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
                if (cd.locked == 0 && !board.frozen(r, c)) when (other.kind) {   // Käfig-Bonbons öffnen sich nur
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
        if (ca.kind == Kind.FISH || cb.kind == Kind.FISH) {   // Fisch + Spezial: beide lösen aus
            cells.add(a); cells.add(b)
            return Combo(cells, emptySet(), effects)
        }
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
            var cr = planCreation(g, prefer) ?: continue
            if (board.ice[cr.pos.r][cr.pos.c] > 1) {   // dort bleibt das Bonbon eingefroren: woanders ablegen
                val free = g.cells.firstOrNull { board.ice[it.r][it.c] <= 1 } ?: continue
                cr = Creation(free, cr.kind, cr.color)
            }
            creations.add(cr)
            for (p in g.cells) if (p != cr.pos) merge[p] = cr.pos
        }

        val exp = board.expand(initial, noTrigger)
        val cleared = ArrayList<ClearedCandy>()
        val iceHits = ArrayList<Pos>()
        val iceBroken = ArrayList<Pos>()
        val cagesBroken = ArrayList<Pos>()
        val creationPos = creations.map { it.pos }.toSet()
        // Hindernisse neben geräumten Bonbons werden mitgetroffen
        val all = LinkedHashSet<Pos>(exp.cells)
        val obstacleHits = ArrayList<Pos>()
        for (p in exp.cells) {
            val cd = board[p] ?: continue
            if (cd.isObstacle) continue
            for ((dr, dc) in NEIGHBOURS) {
                val q = Pos(p.r + dr, p.c + dc)
                if (board.inside(q.r, q.c) && board[q]?.isObstacle == true) all.add(q)
            }
        }
        for (p in all) {
            val cd = board[p] ?: continue
            if (cd.isObstacle) {
                if (cd.locked > 0) { cd.locked--; obstacleHits.add(p); continue }
            } else if (cd.locked > 0 && p !in creationPos) {   // Käfig öffnen, Bonbon bleibt liegen
                cd.locked--
                cagesBroken.add(p)
                continue
            }
            if (board.ice[p.r][p.c] > 0) {
                board.ice[p.r][p.c]--
                iceHits.add(p)
                if (board.ice[p.r][p.c] > 0) continue   // noch eine Schicht: Bonbon bleibt festgefroren
                iceBroken.add(p)
            }
            cleared.add(ClearedCandy(cd, p, merge[p]))
            board[p] = null
        }
        val created = ArrayList<Created>()
        for (cr in creations) {
            val cd = board.create(cr.color, cr.kind)
            board[cr.pos] = cd
            created.add(Created(cd, cr.pos))
        }

        val points = cleared.size * 20 * cascade + exp.triggered * 50
        score += points
        return StepResult(cleared, created, extra + exp.effects, points, cascade, f != null, iceHits, iceBroken, cagesBroken, obstacleHits)
    }

    private fun planCreation(g: Group, prefer: List<Pos>): Creation? {
        val lines = g.runs.filter { !it.square }
        if (lines.isEmpty()) {   // nur ein 2x2-Block: Fisch-Bonbon
            val cells = g.runs.flatMap { it.cells }
            val pos = prefer.firstOrNull { it in cells } ?: cells.first()
            return Creation(pos, Kind.FISH, g.color)
        }
        val longest = lines.maxByOrNull { it.cells.size } ?: return null
        val n = longest.cells.size
        val hasH = lines.any { it.horizontal }
        val hasV = lines.any { !it.horizontal }
        if (n >= 5) {
            val pos = prefer.firstOrNull { it in longest.cells } ?: longest.cells[n / 2]
            return Creation(pos, Kind.CAKE, -1)
        }
        if (hasH && hasV) {
            val h = lines.filter { it.horizontal }.flatMap { it.cells }.toSet()
            val v = lines.filter { !it.horizontal }.flatMap { it.cells }.toSet()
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
        // 2x2-Block mit angehängter Dreierreihe: trotzdem ein Fisch-Bonbon
        val square = g.runs.firstOrNull { it.square } ?: return null
        val pos = prefer.firstOrNull { it in square.cells } ?: square.cells.first()
        return Creation(pos, Kind.FISH, g.color)
    }

    fun applyGravity(): List<Board.Spawn> = board.applyGravity()

    /** Nach Ende aller Kaskaden aufrufen. */
    fun endTurn(): Outcome {
        cascade = 0
        forced = null
        if (goalsMet) return Outcome.WON
        if (movesLeft <= 0) return Outcome.LOST
        if (!board.hasMove()) {
            board.shuffle()
            return Outcome.SHUFFLED
        }
        return Outcome.CONTINUE
    }

    /** Finale: lässt bis zu [n] Joker (Spezial-Bonbons) auf zufällige freie Felder fallen. Liefert (alte Id, neues Bonbon). */
    fun dropJokers(n: Int): List<Pair<Int, Created>> {
        val cells = ArrayList<Pos>()
        for (r in 0 until ROWS) for (c in 0 until COLS) {
            val cd = board.grid[r][c] ?: continue
            if (cd.kind == Kind.NORMAL && cd.locked == 0 && !board.frozen(r, c)) cells.add(Pos(r, c))
        }
        cells.shuffle(rng)
        val kinds = listOf(Kind.STRIPE_H, Kind.STRIPE_V, Kind.BOMB, Kind.FISH)
        val out = ArrayList<Pair<Int, Created>>()
        for ((i, p) in cells.take(n).withIndex()) {
            val old = board[p] ?: continue
            val nw = board.create(old.color, kinds[(i + rng.nextInt(kinds.size)) % kinds.size])
            board[p] = nw
            out.add(old.id to Created(nw, p))
        }
        return out
    }

    /** Finale: löst das Spezial-Bonbon an dieser Stelle aus (danach [resolveStep] aufrufen). */
    fun triggerAt(pos: Pos): Boolean {
        val cd = board[pos] ?: return false
        if (!cd.isSpecial) return false
        forced = Combo(setOf(pos), emptySet(), emptyList())
        cascade = 0
        lastSwap = null
        return true
    }

    /** Joker pro Level: Mischen, Hammer, Bumm. */
    val jokers = intArrayOf(2, 2, 1)

    /** Joker "Mischen": kostet keinen Zug. */
    fun useShuffle(): Boolean {
        if (jokers[JOKER_SHUFFLE] <= 0) return false
        if (!config.unlimited) jokers[JOKER_SHUFFLE]--   // im Freien Spiel unbegrenzt mischen
        board.shuffle()
        return true
    }

    /** Joker "Hammer" (ein Feld) oder "Bumm" (3x3 um das Feld): kostet keinen Zug. Danach [resolveStep] aufrufen. */
    fun useJoker(which: Int, pos: Pos): Boolean {
        if (which != JOKER_HAMMER && which != JOKER_BOOM) return false
        if (jokers[which] <= 0 || board[pos] == null) return false
        jokers[which]--
        val cells = LinkedHashSet<Pos>()
        val effects = ArrayList<Effect>()
        if (which == JOKER_HAMMER) cells.add(pos) else {
            for (r in pos.r - 1..pos.r + 1) for (c in pos.c - 1..pos.c + 1)
                if (board.inside(r, c) && board.grid[r][c] != null) cells.add(Pos(r, c))
            effects.add(Effect(EffectType.BLAST, pos))
        }
        forced = Combo(cells, emptySet(), effects)
        cascade = 0
        lastSwap = null
        return true
    }

    /** Zusatzpunkte (Finale). */
    fun addBonus(points: Int) { score += points }

    /** Ein möglicher Zug als Tipp. */
    fun findHint(): Pair<Pos, Pos>? {
        val moves = board.allMoves()
        if (moves.isEmpty()) return null
        return moves[Random.Default.nextInt(moves.size)]
    }
}
