package de.krichel.bonbonexplosion

import kotlin.math.abs
import kotlin.random.Random

/** Art eines Bonbons. Alles außer NORMAL ist ein Spezial-Bonbon. */
enum class Kind { NORMAL, STRIPE_H, STRIPE_V, BOMB, CAKE, FISH, BLOCK }

/** locked > 0: Bonbon steckt im Käfig (nicht tauschbar; ein Treffer öffnet ihn). */
class Candy(val id: Int, var color: Int, var kind: Kind = Kind.NORMAL, var locked: Int = 0) {
    /** Hindernis: Block. Fällt mit, matcht nie, ist nicht tauschbar; locked = Trefferpunkte - 1. */
    val isObstacle: Boolean get() = kind == Kind.BLOCK
    val isSpecial: Boolean get() = kind != Kind.NORMAL && !isObstacle
}

data class Pos(val r: Int, val c: Int) {
    fun isAdjacent(o: Pos): Boolean = abs(r - o.r) + abs(c - o.c) == 1
}

enum class EffectType { BEAM_H, BEAM_V, BLAST, CAKE_ZAP, COMBO, FISH }

/** Visueller Effekt, den die Ansicht abspielen soll. */
data class Effect(val type: EffectType, val pos: Pos, val color: Int = -1, val targets: List<Pos> = emptyList())

/** Eine Reihe von mindestens 3 gleichfarbigen Bonbons. */
class Run(val cells: List<Pos>, val horizontal: Boolean, val color: Int, val square: Boolean = false)

/** Zusammenhängende (sich überschneidende) Reihen = ein Treffer. */
class Group(val runs: List<Run>) {
    val cells: Set<Pos> = runs.flatMapTo(LinkedHashSet()) { it.cells }
    val color: Int get() = runs[0].color
}

data class Creation(val pos: Pos, val kind: Kind, val color: Int)

class Expansion(val cells: LinkedHashSet<Pos>, val effects: List<Effect>, val triggered: Int)

class Board(val rows: Int, val cols: Int, val numColors: Int, val rng: Random) {
    val grid: Array<Array<Candy?>> = Array(rows) { arrayOfNulls<Candy>(cols) }
    internal var nextId = 1

    /** Erste bespielbare Zeile je Spalte; darüber ist das Feld ausgespart (Spielfeld-Form). */
    val top: IntArray = IntArray(cols)
    /** Löcher mitten im Feld; Bonbons fallen durch sie hindurch. */
    val hole: Array<BooleanArray> = Array(rows) { BooleanArray(cols) }
    /** Transporter: link[c] = Spalte, aus deren unterem Ende Spalte c von oben gespeist wird (-1 = keine). */
    val link: IntArray = IntArray(cols) { -1 }
    fun playable(r: Int, c: Int): Boolean = r >= top[c] && !hole[r][c]

    /** Anzahl Hindernisse (Blöcke). */
    fun obstacleCount(kind: Kind? = null): Int {
        var n = 0
        for (r in 0 until rows) for (c in 0 until cols) {
            val cd = grid[r][c] ?: continue
            if (cd.isObstacle && (kind == null || cd.kind == kind)) n++
        }
        return n
    }

    /** Eis unter den Feldern: Anzahl der Schichten je Feld. Bleibt liegen, wenn Bonbons fallen. */
    val ice: Array<IntArray> = Array(rows) { IntArray(cols) }
    fun iceLeft(): Int = ice.sumOf { it.sum() }
    /** Unter Eis festgefroren: nicht tauschbar, fällt nicht und wird nicht gemischt. */
    fun frozen(r: Int, c: Int): Boolean = ice[r][c] > 0

    fun copyFrom(o: Board) {
        for (r in 0 until rows) for (c in 0 until cols) {
            grid[r][c] = o.grid[r][c]?.let { Candy(it.id, it.color, it.kind, it.locked) }
            ice[r][c] = o.ice[r][c]
            hole[r][c] = o.hole[r][c]
        }
        o.link.copyInto(link)
        nextId = o.nextId
        for (c in 0 until cols) top[c] = o.top[c]
    }

    fun create(color: Int, kind: Kind = Kind.NORMAL): Candy = Candy(nextId++, color, kind)
    fun inside(r: Int, c: Int): Boolean = r in 0 until rows && c in 0 until cols
    operator fun get(p: Pos): Candy? = grid[p.r][p.c]
    operator fun set(p: Pos, v: Candy?) { grid[p.r][p.c] = v }

    /** Farbe an der Stelle; -2 = leer, -1 = Torte (matcht nie). */
    private fun colorAt(r: Int, c: Int): Int = grid[r][c]?.color ?: -2

    fun swap(a: Pos, b: Pos) {
        val t = grid[a.r][a.c]
        grid[a.r][a.c] = grid[b.r][b.c]
        grid[b.r][b.c] = t
    }

    /** Füllt das ganze Feld neu, ohne dass schon Dreierreihen entstehen. */
    fun fillRandom() {
        for (r in 0 until rows) for (c in 0 until cols) {
            if (!playable(r, c)) { grid[r][c] = null; continue }
            if (grid[r][c]?.isObstacle == true) continue
            var color: Int
            do {
                color = rng.nextInt(numColors)
            } while (wouldMatch(r, c, color))
            grid[r][c] = create(color)
        }
    }

    private fun wouldMatch(r: Int, c: Int, color: Int): Boolean {
        if (c >= 2 && colorAt(r, c - 1) == color && colorAt(r, c - 2) == color) return true
        if (r >= 2 && colorAt(r - 1, c) == color && colorAt(r - 2, c) == color) return true
        if (r >= 1 && c >= 1 && colorAt(r - 1, c) == color && colorAt(r, c - 1) == color && colorAt(r - 1, c - 1) == color) return true
        return false
    }

    fun findRuns(): List<Run> {
        val runs = ArrayList<Run>()
        for (r in 0 until rows) {
            var c = 0
            while (c < cols) {
                val col = colorAt(r, c)
                var e = c
                if (col >= 0) while (e + 1 < cols && colorAt(r, e + 1) == col) e++
                if (col >= 0 && e - c + 1 >= 3) runs.add(Run((c..e).map { Pos(r, it) }, true, col))
                c = e + 1
            }
        }
        for (c in 0 until cols) {
            var r = 0
            while (r < rows) {
                val col = colorAt(r, c)
                var e = r
                if (col >= 0) while (e + 1 < rows && colorAt(e + 1, c) == col) e++
                if (col >= 0 && e - r + 1 >= 3) runs.add(Run((r..e).map { Pos(it, c) }, false, col))
                r = e + 1
            }
        }
        // 2x2-Blöcke gleicher Farbe (ergeben ein Fisch-Bonbon)
        for (r in 0 until rows - 1) for (c in 0 until cols - 1) {
            val col = colorAt(r, c)
            if (col >= 0 && colorAt(r, c + 1) == col && colorAt(r + 1, c) == col && colorAt(r + 1, c + 1) == col)
                runs.add(Run(listOf(Pos(r, c), Pos(r, c + 1), Pos(r + 1, c), Pos(r + 1, c + 1)), true, col, true))
        }
        return runs
    }

    /** Position des Bonbons mit dieser Id (oder null). */
    fun posOf(id: Int): Pos? {
        for (r in 0 until rows) for (c in 0 until cols) if (grid[r][c]?.id == id) return Pos(r, c)
        return null
    }

    fun groupRuns(runs: List<Run>): List<Group> {
        val groups = ArrayList<MutableList<Run>>()
        for (run in runs) {
            val touching = groups.filter { g -> g.any { o -> o.cells.any { it in run.cells } } }
            val merged = ArrayList<Run>()
            for (t in touching) { merged.addAll(t); groups.remove(t) }
            merged.add(run)
            groups.add(merged)
        }
        return groups.map { Group(it) }
    }

    fun hasRuns(): Boolean = findRuns().isNotEmpty()

    /** Ist dieser Tausch erlaubt? (ohne etwas zu verändern) */
    fun swapIsValid(a: Pos, b: Pos): Boolean {
        val ca = this[a] ?: return false
        val cb = this[b] ?: return false
        if (ca.locked > 0 || cb.locked > 0 || ca.isObstacle || cb.isObstacle) return false
        if (frozen(a.r, a.c) || frozen(b.r, b.c)) return false
        if (ca.kind == Kind.CAKE || cb.kind == Kind.CAKE) return true
        if (ca.isSpecial && cb.isSpecial) return true
        swap(a, b)
        val ok = hasRuns()
        swap(a, b)
        return ok
    }

    /** Alle erlaubten Züge (je Nachbar rechts/unten). */
    fun allMoves(): List<Pair<Pos, Pos>> {
        val moves = ArrayList<Pair<Pos, Pos>>()
        for (r in 0 until rows) for (c in 0 until cols) {
            val a = Pos(r, c)
            if (c + 1 < cols && swapIsValid(a, Pos(r, c + 1))) moves.add(a to Pos(r, c + 1))
            if (r + 1 < rows && swapIsValid(a, Pos(r + 1, c))) moves.add(a to Pos(r + 1, c))
        }
        return moves
    }

    fun hasMove(): Boolean {
        for (r in 0 until rows) for (c in 0 until cols) {
            val a = Pos(r, c)
            if (c + 1 < cols && swapIsValid(a, Pos(r, c + 1))) return true
            if (r + 1 < rows && swapIsValid(a, Pos(r + 1, c))) return true
        }
        return false
    }

    /** Alle Felder, die durch die Auslösung der Spezial-Bonbons mit aufgeräumt werden. */
    fun expand(initial: Collection<Pos>, noTrigger: Set<Pos> = emptySet()): Expansion {
        val cleared = LinkedHashSet<Pos>()
        val queue = ArrayDeque<Pos>()
        val effects = ArrayList<Effect>()
        var triggered = 0

        fun add(r: Int, c: Int) {
            if (!inside(r, c) || grid[r][c] == null) return
            val p = Pos(r, c)
            if (cleared.add(p)) queue.addLast(p)
        }

        for (p in initial) add(p.r, p.c)
        while (queue.isNotEmpty()) {
            val p = queue.removeFirst()
            val cd = grid[p.r][p.c] ?: continue
            if (p in noTrigger) continue
            when (cd.kind) {
                Kind.NORMAL, Kind.BLOCK -> {}
                Kind.STRIPE_H -> {
                    triggered++
                    effects.add(Effect(EffectType.BEAM_H, p, cd.color))
                    for (c in 0 until cols) add(p.r, c)
                }
                Kind.STRIPE_V -> {
                    triggered++
                    effects.add(Effect(EffectType.BEAM_V, p, cd.color))
                    for (r in 0 until rows) add(r, p.c)
                }
                Kind.BOMB -> {
                    triggered++
                    effects.add(Effect(EffectType.BLAST, p, cd.color))
                    for (dr in -2..2) for (dc in -2..2) if (abs(dr) + abs(dc) <= 3) add(p.r + dr, p.c + dc)
                }
                Kind.FISH -> {
                    triggered++
                    // Fisch: die vier Nachbarfelder plus drei zufällige andere Bonbons
                    for ((dr, dc) in listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)) add(p.r + dr, p.c + dc)
                    val pool = ArrayList<Pos>()
                    for (r in 0 until rows) for (c in 0 until cols) {
                        val q = Pos(r, c)
                        if (grid[r][c] != null && q !in cleared) pool.add(q)
                    }
                    pool.shuffle(rng)
                    val hit = pool.take(3)
                    for (q in hit) add(q.r, q.c)
                    effects.add(Effect(EffectType.FISH, p, cd.color, hit))
                }
                Kind.CAKE -> {
                    triggered++
                    val target = randomColorOnBoard(cleared)
                    effects.add(Effect(EffectType.CAKE_ZAP, p, target))
                    if (target >= 0) for (r in 0 until rows) for (c in 0 until cols) {
                        if (grid[r][c]?.color == target) add(r, c)
                    }
                }
            }
        }
        return Expansion(cleared, effects, triggered)
    }

    private fun randomColorOnBoard(exclude: Set<Pos>): Int {
        val present = ArrayList<Int>()
        for (r in 0 until rows) for (c in 0 until cols) {
            val cd = grid[r][c] ?: continue
            if (cd.color >= 0 && Pos(r, c) !in exclude && cd.color !in present) present.add(cd.color)
        }
        return if (present.isEmpty()) -1 else present[rng.nextInt(present.size)]
    }

    class Spawn(val candy: Candy, val col: Int, val row: Int, val startRow: Int)

    /** Schwerkraft + Nachfüllen. Liefert die neu erschienenen Bonbons. */
    fun applyGravity(): List<Spawn> {
        val spawns = ArrayList<Spawn>()
        for (c in 0 until cols) {
            if (c in link) continue   // wird zusammen mit ihrer Zielspalte behandelt
            // Eine Bahn von unten nach oben: eigene Spalte, dann (über den Transporter) die Quellspalte.
            // Festgefrorene Felder und Löcher werden übersprungen.
            val path = ArrayList<Pos>()
            var col = c
            while (col >= 0) {
                for (r in rows - 1 downTo 0) if (playable(r, col) && !frozen(r, col)) path.add(Pos(r, col))
                col = link[col]
            }
            var write = 0
            for (p in path) {
                val cd = this[p] ?: continue
                val to = path[write++]
                if (p != to) { this[to] = cd; this[p] = null }
            }
            val free = path.drop(write).reversed()
            for (p in free) {
                val n = free.filter { it.c == p.c }.maxOf { it.r } + 1
                val cd = create(rng.nextInt(numColors))
                this[p] = cd
                spawns.add(Spawn(cd, p.c, p.r, p.r - n))
            }
        }
        return spawns
    }

    /** Mischt die nicht eingesperrten Bonbons, bis es keine Treffer gibt, aber einen Zug. */
    fun shuffle() {
        val cells = ArrayList<Pos>()
        val candies = ArrayList<Candy>()
        for (r in 0 until rows) for (c in 0 until cols) {
            val cd = grid[r][c]
            if (cd != null && cd.locked == 0 && !cd.isObstacle && !frozen(r, c)) { cells.add(Pos(r, c)); candies.add(cd) }
        }
        repeat(200) {
            candies.shuffle(rng)
            for (i in cells.indices) this[cells[i]] = candies[i]
            if (!hasRuns() && hasMove()) return
        }
        // Notlösung: Käfige öffnen und komplett neu befüllen
        for (r in 0 until rows) for (c in 0 until cols) grid[r][c]?.locked = 0
        var tries = 0
        do {
            if (++tries > 50) for (row in ice) row.fill(0)   // Sicherung: lieber auftauen als hängen
            fillRandom()
        } while (!hasMove())
    }
}
