package de.krichel.bonbonexplosion

import android.content.Context
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import java.text.NumberFormat
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.random.Random

/** Speichert Fortschritt (freigeschaltete Level, Sterne). */
class Store(context: Context) {
    private val sp = context.getSharedPreferences("bonbon", Context.MODE_PRIVATE)
    var unlocked: Int
        get() = sp.getInt("unlocked", 1).coerceAtLeast(1)
        set(v) { sp.edit().putInt("unlocked", v).apply() }
    /** Darstellung als Juwelen statt Bonbons und Torten. */
    var gems: Boolean
        get() = sp.getBoolean("gems", false)
        set(v) { sp.edit().putBoolean("gems", v).apply() }

    var difficulty: Int
        get() = sp.getInt("difficulty", 0)
        set(v) { sp.edit().putInt("difficulty", v).apply() }

    fun stars(level: Int): Int = sp.getInt("stars_$level", 0)
    fun best(level: Int): Int = sp.getInt("best_$level", 0)
    fun record(level: Int, stars: Int, score: Int) {
        val e = sp.edit()
        if (stars > stars(level)) e.putInt("stars_$level", stars)
        if (score > best(level)) e.putInt("best_$level", score)
        e.apply()
    }
}

/**
 * Das ganze Spiel in einer View: Menü, Spielfeld, Overlays. Alles wird mit Canvas gezeichnet;
 * die Spiellogik steckt in [Game] und ist von Android unabhängig.
 */
class GameView(context: Context, private val store: Store, private val versionName: String) : View(context) {

    private enum class Screen { MENU, PLAY, PAUSE, WON, LOST }

    private class Vis(val candy: Candy, var x: Float, var y: Float) {
        var tx = x
        var ty = y
        var vy = 0f
        var squash = 0f
        var pop = 1f              // Sekunden seit Erscheinen; negativ = noch unsichtbar (Verzögerung)
        var ovr: Pos? = null      // Ziel-Überschreibung (für den Wackel-Tausch bei ungültigem Zug)
    }

    private class Dying(val candy: Candy, val x: Float, val y: Float, val mergeTo: Pos?) { var t = 0f }
    private class Particle(var x: Float, var y: Float, var vx: Float, var vy: Float, val maxLife: Float, val color: Int, val size: Float, val star: Boolean) { var life = maxLife }
    private class Popup(val text: String, val x: Float, var y: Float, val size: Float) { var t = 0f }
    private class Fx(val type: EffectType, val r: Int, val c: Int, val color: Int, val targets: List<Pos>) { var t = 0f }
    private class Btn(val rect: RectF, val action: () -> Unit)
    private class Timer(var left: Float, val action: () -> Unit)
    private class Bubble(var x: Float, var y: Float, val r: Float, val speed: Float, val phase: Float)

    // ---------- Zustand ----------
    private val d = resources.displayMetrics.density
    private val vr = Random(System.nanoTime())
    private var screen = Screen.MENU
    private var game: Game? = null
    private var menuLevel = store.unlocked
    private var turnActive = false
    private var gravityPhase = false
    private var ended = false
    private var finaleOn = false
    private var jokerMode = -1   // aktivierter Joker (Hammer/Bumm), wartet auf Tipp aufs Feld
    private val finaleQueue = ArrayList<Int>()
    private var wonFrom = 0
    private var pending: (() -> Unit)? = null

    private val vis = HashMap<Int, Vis>()
    private val dying = ArrayList<Dying>()
    private val particles = ArrayList<Particle>()
    private val popups = ArrayList<Popup>()
    private val fxs = ArrayList<Fx>()
    private val timers = ArrayList<Timer>()
    private val bubbles = ArrayList<Bubble>()

    private var time = 0f
    private var shake = 0f
    private var flash = 0f
    private var displayScore = 0f
    private var overlayT = 0f
    private var banner: String? = null
    private var bannerT = 0f
    private var selected: Pos? = null
    private var selectedId = -1
    private var lastNanos = 0L

    // Eingabe
    private var dragFrom: Pos? = null
    private var downX = 0f
    private var downY = 0f
    private var pressedIdx = -1
    private val buttons = ArrayList<Btn>()

    // Layout
    private var topInset = 24f * d
    private var cell = 0f
    private var boardX = 0f
    private var boardY = 0f
    private val JOKER_BAR_H = 66f
    /** Größe der Steine im Verhältnis zum Feld (dichter gepackt). */
    private val STONE_SCALE = 1.08f
    private var boardW = 0f
    private var boardH = 0f
    private var sprites: Sprites? = null
    private var bgShader: Shader? = null

    // Farben/Stifte
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create("sans-serif-black", Typeface.NORMAL) }
    private val rect = RectF()
    private val tmpPath = Path()
    private val numberFormat = NumberFormat.getIntegerInstance()

    init {
        isFocusable = true
        LevelConfig.difficulty = store.difficulty
        repeat(16) { bubbles.add(Bubble(vr.nextFloat(), vr.nextFloat(), (14 + vr.nextInt(40)) * d, 0.02f + vr.nextFloat() * 0.04f, vr.nextFloat() * 6.28f)) }
    }

    // ---------- Layout ----------
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        layoutAll()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        requestApplyInsets()
    }

    override fun onApplyWindowInsets(insets: WindowInsets): WindowInsets {
        var t = 0
        if (Build.VERSION.SDK_INT >= 28) t = insets.displayCutout?.safeInsetTop ?: 0
        val newTop = max(t.toFloat(), 24f * d)
        if (newTop != topInset) { topInset = newTop; layoutAll() }
        return super.onApplyWindowInsets(insets)
    }

    private fun layoutAll() {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val margin = 6f * d
        val hudBottom = topInset + 122f * d
        val availW = w - 2 * margin
        val availH = h - hudBottom - 20f * d - JOKER_BAR_H * d
        cell = max(16f, min(availW / COLS, availH / ROWS))
        boardW = cell * COLS
        boardH = cell * ROWS
        boardX = (w - boardW) / 2f
        boardY = hudBottom + max(0f, (availH - boardH) / 2f)
        if (sprites == null || spriteSize != cell.toInt()) {
            spriteSize = cell.toInt()
            sprites = Sprites(spriteSize, store.gems)
        }
        bgShader = LinearGradient(
            0f, 0f, 0f, h,
            intArrayOf(0xFF1B1C20.toInt(), 0xFF121316.toInt(), 0xFF2A2B31.toInt()),
            floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
        )
    }

    private var spriteSize = 0
    private fun cx(col: Float) = boardX + (col + 0.5f) * cell
    private fun cy(row: Float) = boardY + (row + 0.5f) * cell

    // ---------- Spielablauf ----------
    private fun later(ms: Int, action: () -> Unit) { timers.add(Timer(ms / 1000f, action)) }
    private fun waitSettled(action: () -> Unit) { pending = action }

    /** Rekord des Freien Spiels sichern (das Spiel endet ja nie von selbst). */
    private fun saveFreeBest() {
        val g = game ?: return
        if (g.level == FREE_LEVEL && g.score > 0) store.record(FREE_LEVEL, 0, g.score)
    }

    private fun startLevel(level: Int) {
        saveFreeBest()
        val g = Game(level)
        game = g
        layoutAll()
        if (level != FREE_LEVEL) menuLevel = level
        screen = Screen.PLAY
        ended = false
        finaleOn = false
        jokerMode = -1
        finaleQueue.clear()
        displayScore = 0f
        selected = null
        vis.clear(); dying.clear(); particles.clear(); popups.clear(); fxs.clear(); timers.clear()
        pending = null
        // Bonbons fallen von oben herein
        for (r in 0 until ROWS) for (c in 0 until COLS) {
            val cd = g.board.grid[r][c] ?: continue
            val v = Vis(cd, c.toFloat(), r - ROWS - 1f - c * 0.3f)
            vis[cd.id] = v
        }
        gravityPhase = true
        turnActive = true
        waitSettled { gravityPhase = false; turnActive = false }
        showBanner(
            when {
                level == 2 -> "Neu: Eis! Festgefrorenes freiräumen!"
                level == 5 -> "Neu: Käfig-Bonbons!"
                level == 7 -> "Neu: Dickes Eis!"
                LevelConfig.isFree(level) -> "Freies Spiel: endlos, ohne Zugbegrenzung!"
                level == 3 -> "Neu: Blöcke! Räume daneben ab."
                level == 4 -> "Neu: Transporter! Links raus, rechts rein."
                else -> "Level $level: ${g.config.goalText()}"
            }
        )
    }

    private fun startTurn(a: Pos, b: Pos) {
        val g = game ?: return
        if (turnActive || ended) return
        val ca = g.board[a]
        val cb = g.board[b]
        when (g.trySwap(a, b)) {
            SwapResult.NOT_ADJACENT -> return
            SwapResult.NO_MATCH, SwapResult.LOCKED -> {
                // Wackel-Tausch: hin und wieder zurück
                val va = ca?.let { vis[it.id] }
                val vb = cb?.let { vis[it.id] }
                if (va == null || vb == null) return
                turnActive = true
                selected = null
                va.ovr = b; vb.ovr = a
                waitSettled {
                    va.ovr = null; vb.ovr = null
                    waitSettled { turnActive = false }
                }
            }
            SwapResult.OK -> {
                turnActive = true
                selected = null
                haptic(HapticFeedbackConstants.VIRTUAL_KEY)
                waitSettled { resolveLoop() }
            }
        }
    }

    private fun resolveLoop() {
        val g = game ?: return
        gravityPhase = false
        val res = g.resolveStep()
        if (res == null) { endTurn(); return }
        showClear(res)
        later(260) {
            val spawns = g.applyGravity()
            for (s in spawns) vis[s.candy.id] = Vis(s.candy, s.col.toFloat(), s.startRow.toFloat())
            gravityPhase = true
            waitSettled { resolveLoop() }
        }
    }

    private fun endTurn() {
        val g = game ?: return
        gravityPhase = false
        syncVisuals(false)
        val out = g.endTurn()
        if (finaleOn) { nextFinale(); return }
        when (out) {
            Outcome.WON -> startFinale()
            Outcome.LOST -> finishLevel(false)
            Outcome.SHUFFLED -> {
                showBanner("Neu gemischt!")
                syncVisuals(true)
                waitSettled { finishTurn() }
            }
            Outcome.CONTINUE -> finishTurn()
        }
    }

    private fun useJokerAt(pos: Pos) {
        val g = game ?: return
        val which = jokerMode
        jokerMode = -1
        if (!g.useJoker(which, pos)) return
        turnActive = true
        selected = null
        haptic(HapticFeedbackConstants.LONG_PRESS)
        shake = max(shake, if (which == JOKER_BOOM) 10f * d else 4f * d)
        resolveLoop()
    }

    private fun onJoker(which: Int) {
        val g = game ?: return
        if (!canInput || g.jokers[which] <= 0) return
        haptic(HapticFeedbackConstants.VIRTUAL_KEY)
        when (which) {
            JOKER_SHUFFLE -> {
                if (!g.useShuffle()) return
                jokerMode = -1
                turnActive = true
                selected = null
                showBanner("Gemischt!")
                syncVisuals(true)
                waitSettled { finishTurn() }
            }
            else -> {
                if (jokerMode == which) { jokerMode = -1; return }
                jokerMode = which
                showBanner(if (which == JOKER_HAMMER) "Hammer: Tippe ein Bonbon!" else "Bumm: Tippe die Mitte!")
            }
        }
    }

    private fun drawJokerBar(c: Canvas, g: Game) {
        val w = width.toFloat()
        val gap = 10f * d
        val bw = (w - 2 * 14f * d - 2 * gap) / 3f
        val bh = 44f * d
        val top = min(boardY + boardH + 14f * d, height - bh - 10f * d)
        val names = arrayOf("Mischen", "Hammer", "Bumm")
        for (i in 0 until 3) {
            val left = 14f * d + i * (bw + gap)
            rect.set(left, top, left + bw, top + bh)
            val n = g.jokers[i]
            val armed = jokerMode == i
            val on = n > 0 && canInput
            val (c1, c2) = when {
                armed -> 0xFFFFD54F.toInt() to 0xFFFF9800.toInt()
                n <= 0 -> 0xFF8A7F96.toInt() to 0xFF5E5469.toInt()
                else -> when (i) {
                    0 -> 0xFF5CC8FF.toInt() to 0xFF2B7BD6.toInt()
                    1 -> 0xFFFF8A65.toInt() to 0xFFD84315.toInt()
                    else -> 0xFFC77DFF.toInt() to 0xFF7B2CBF.toInt()
                }
            }
            val idx = i
            button(c, RectF(rect), "${names[i]}  ${if (i == JOKER_SHUFFLE && g.config.unlimited) "∞" else n.toString()}", c1, c2, 15f * d) { if (on || armed) onJoker(idx) }
        }
    }

    private fun finishTurn() {
        turnActive = false
    }

    /** Finale: Joker fallen herein und werden nacheinander ausgelöst, danach platzt der Rest. */
    private fun startFinale() {
        val g = game ?: return
        finaleOn = true
        ended = true
        turnActive = true
        haptic(HapticFeedbackConstants.LONG_PRESS)
        val drops = g.dropJokers(min(8, max(3, g.spareMoves)))
        finaleQueue.clear()
        for ((i, pr) in drops.withIndex()) {
            val (oldId, cr) = pr
            vis.remove(oldId)?.let { burst(cx(it.x), cy(it.y), cr.candy.color, 8) }
            vis[cr.candy.id] = Vis(cr.candy, cr.pos.c.toFloat(), -2f - i * 1.1f)
            finaleQueue.add(cr.candy.id)
        }
        gravityPhase = true
        waitSettled { gravityPhase = false; later(350) { nextFinale() } }
    }

    private fun nextFinale() {
        val g = game ?: return
        while (finaleQueue.isNotEmpty()) {
            val id = finaleQueue.removeAt(0)
            val pos = g.board.posOf(id) ?: continue
            if (!g.triggerAt(pos)) continue
            gravityPhase = false
            later(180) { resolveLoop() }
            return
        }
        megaPop()
    }

    /** Alles, was übrig ist, platzt Reihe für Reihe; Zugbonus zählt die Punkte hoch. */
    private fun megaPop() {
        val g = game ?: return
        gravityPhase = false
        wonFrom = g.score
        var t = 0
        for (r in ROWS - 1 downTo 0) {
            val row = r
            later(t) {
                var n = 0
                for (c in 0 until COLS) {
                    val cd = g.board.grid[row][c] ?: continue
                    val v = vis.remove(cd.id)
                    val x = v?.x ?: c.toFloat()
                    val y = v?.y ?: row.toFloat()
                    dying.add(Dying(cd, x, y, null))
                    burst(cx(x), cy(y), cd.color, 10, true)
                    n++
                }
                if (n > 0) {
                    g.addBonus(n * 40)
                    popups.add(Popup("+${n * 40}", boardX + boardW / 2f, cy(row.toFloat()), 22f * d))
                    shake = max(shake, 6f * d)
                    haptic(HapticFeedbackConstants.CLOCK_TICK)
                }
            }
            t += 150
        }
        later(t + 150) {
            val bonus = g.spareMoves * 150
            if (bonus > 0) {
                g.addBonus(bonus)
                showBanner("Zugbonus +${fmt(bonus)}")
            }
            flash = 0.6f
            shake = max(shake, 16f * d)
            confetti()
            finishLevel(true)
        }
    }

    private fun finishLevel(won: Boolean) {
        val g = game ?: return
        ended = true
        turnActive = true
        if (!won) showBanner("Keine Züge mehr!")
        if (g.level == FREE_LEVEL) {
            // Freies Spiel: zählt nicht für die Level-Reihe
        } else if (won) {
            store.record(g.level, g.stars(), g.score)
            if (g.level >= store.unlocked) store.unlocked = g.level + 1
            menuLevel = min(g.level + 1, store.unlocked)
        } else {
            store.record(g.level, 0, g.score)
        }
        later(if (won) 1700 else 700) {
            screen = if (won) Screen.WON else Screen.LOST
            overlayT = 0f
            if (won) confetti()
            haptic(if (won) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CLOCK_TICK)
        }
    }

    /** Stellt sicher, dass es zu jedem Bonbon im Modell eine Darstellung gibt (und umgekehrt). */
    private fun syncVisuals(popNew: Boolean) {
        val g = game ?: return
        val present = HashSet<Int>()
        for (r in 0 until ROWS) for (c in 0 until COLS) {
            val cd = g.board.grid[r][c] ?: continue
            present.add(cd.id)
            if (vis[cd.id] == null) {
                val v = Vis(cd, c.toFloat(), r.toFloat())
                if (popNew) v.pop = 0f
                vis[cd.id] = v
            }
        }
        val it = vis.entries.iterator()
        while (it.hasNext()) if (it.next().key !in present) it.remove()
    }

    private fun showClear(res: StepResult) {
        var sx = 0f
        var sy = 0f
        var n = 0
        for (cc in res.cleared) {
            val v = vis.remove(cc.candy.id)
            val x = v?.x ?: cc.pos.c.toFloat()
            val y = v?.y ?: cc.pos.r.toFloat()
            dying.add(Dying(cc.candy, x, y, cc.mergeTo))
            burst(cx(x), cy(y), cc.candy.color, if (cc.candy.isSpecial) 14 else 6)
            sx += x; sy += y; n++
        }
        for (cr in res.created) {
            val v = Vis(cr.candy, cr.pos.c.toFloat(), cr.pos.r.toFloat())
            v.pop = -0.14f
            vis[cr.candy.id] = v
            later(140) { burst(cx(cr.pos.c.toFloat()), cy(cr.pos.r.toFloat()), cr.candy.color, 16, true) }
            val fw = when (cr.candy.kind) {
                Kind.CAKE -> 4
                Kind.BOMB, Kind.FISH -> 3
                Kind.STRIPE_H, Kind.STRIPE_V -> 1
                else -> 0
            }
            if (fw > 0) later(200) { firework(cx(cr.pos.c.toFloat()), cy(cr.pos.r.toFloat()), fw) }
        }
        val g = game
        for (pos in res.iceHits) {
            val broken = pos in res.iceBroken
            burstRaw(cx(pos.c.toFloat()), cy(pos.r.toFloat()), 0xFF9AD7FF.toInt(), 0xFFFFFFFF.toInt(), if (broken) 14 else 7, true)
        }
        if (res.iceBroken.isNotEmpty()) {
            shake = max(shake, 5f * d)
            haptic(HapticFeedbackConstants.CLOCK_TICK)
        }
        for (pos in res.obstacleHits) {
            burstRaw(cx(pos.c.toFloat()), cy(pos.r.toFloat()), 0xFFB08D57.toInt(), 0xFFFFE082.toInt(), 8, false)
            g?.board?.get(pos)?.let { cd -> vis[cd.id]?.squash = 0.9f }
        }
        for (cc in res.cleared) {
            if (cc.candy.kind == Kind.BLOCK) burstRaw(cx(cc.pos.c.toFloat()), cy(cc.pos.r.toFloat()), 0xFF90A4AE.toInt(), 0xFFECEFF1.toInt(), 12, false)
        }
        for (pos in res.cagesBroken) {
            burstRaw(cx(pos.c.toFloat()), cy(pos.r.toFloat()), 0xFFB0BEC5.toInt(), 0xFFECEFF1.toInt(), 12, false)
            g?.board?.get(pos)?.let { cd -> vis[cd.id]?.squash = 0.9f }
        }
        for (e in res.effects) {
            when (e.type) {
                EffectType.BEAM_H, EffectType.BEAM_V -> {
                    fxs.add(Fx(e.type, e.pos.r, e.pos.c, e.color, emptyList()))
                    shake = max(shake, 7f * d)
                }
                EffectType.BLAST -> {
                    fxs.add(Fx(e.type, e.pos.r, e.pos.c, e.color, emptyList()))
                    shake = max(shake, 13f * d)
                    haptic(HapticFeedbackConstants.LONG_PRESS)
                }
                EffectType.CAKE_ZAP -> {
                    val targets = res.cleared.filter { it.candy.color == e.color && it.pos != e.pos }.map { it.pos }
                    fxs.add(Fx(e.type, e.pos.r, e.pos.c, e.color, targets))
                    shake = max(shake, 9f * d)
                }
                EffectType.FISH -> {
                    fxs.add(Fx(EffectType.CAKE_ZAP, e.pos.r, e.pos.c, e.color, e.targets))
                    shake = max(shake, 8f * d)
                }
                EffectType.COMBO -> {
                    flash = 0.45f
                    shake = max(shake, 20f * d)
                    haptic(HapticFeedbackConstants.LONG_PRESS)
                }
            }
        }
        if (n > 0) popups.add(Popup("+${res.points}", cx(sx / n), cy(sy / n), (18f + min(res.cascade, 5) * 4f) * d))
        if (res.cascade >= 2 && n > 0) {
            // statt Lob-Texten: ein Feuerwerk, das mit der Kette wächst
            val fx0 = cx(sx / n); val fy0 = cy(sy / n)
            val size = res.cascade
            later(120) { firework(fx0, fy0, size) }
        }
        if (res.cascade == 1 && res.effects.isEmpty()) haptic(HapticFeedbackConstants.CLOCK_TICK)
    }

    /** Feuerwerk: size 1 = ganz klein, wächst bis 6 (mehr Ringe, mehr Funken, größere Reichweite). */
    private fun firework(x: Float, y: Float, size: Int) {
        val s = size.coerceIn(1, 6)
        val rings = if (s <= 2) 1 else if (s <= 4) 2 else 3
        val cols = Sprites.BASE
        for (i in 0 until rings) {
            later(i * 150) {
                val ox = if (i == 0) 0f else (vr.nextFloat() - 0.5f) * cell * 1.6f
                val oy = if (i == 0) 0f else (vr.nextFloat() - 0.5f) * cell * 1.2f
                val c1 = cols[vr.nextInt(cols.size)]
                val c2 = cols[vr.nextInt(cols.size)]
                val n = 8 + 5 * s
                val speed = (70f + 22f * s) * d
                for (k in 0 until n) {
                    val a = 6.2832f * k / n + vr.nextFloat() * 0.2f
                    val sp = speed * (0.85f + vr.nextFloat() * 0.3f)
                    particles.add(
                        Particle(
                            x + ox, y + oy, cos(a) * sp, sin(a) * sp,
                            0.5f + 0.06f * s + vr.nextFloat() * 0.3f,
                            if (k % 2 == 0) c1 else c2,
                            (2f + 0.5f * s + vr.nextFloat() * 1.5f) * d,
                            true
                        )
                    )
                }
                particles.add(Particle(x + ox, y + oy, 0f, 0f, 0.18f, 0xFFFFFFFF.toInt(), (6f + 2f * s) * d, true))
            }
        }
        if (s >= 5) { flash = max(flash, 0.2f); haptic(HapticFeedbackConstants.LONG_PRESS) }
    }

    private fun showBanner(text: String) { banner = text; bannerT = 0f }

    private fun burst(x: Float, y: Float, color: Int, count: Int, sparkle: Boolean = false) {
        val base = if (color in 0 until Sprites.NUM_COLORS) Sprites.BASE[color] else 0xFFFFE066.toInt()
        val light = if (color in 0 until Sprites.NUM_COLORS) Sprites.LIGHT[color] else 0xFFFFFFFF.toInt()
        burstRaw(x, y, base, light, count, sparkle)
    }

    private fun burstRaw(x: Float, y: Float, base: Int, light: Int, count: Int, sparkle: Boolean) {
        repeat(count) {
            val a = vr.nextFloat() * 6.2832f
            val sp = (60f + vr.nextFloat() * 220f) * d
            particles.add(
                Particle(
                    x, y, cos(a) * sp, sin(a) * sp - 40f * d,
                    0.45f + vr.nextFloat() * 0.4f,
                    if (vr.nextBoolean()) base else light,
                    (2.5f + vr.nextFloat() * 4f) * d,
                    sparkle || vr.nextInt(4) == 0
                )
            )
        }
    }

    private fun confetti() {
        val w = width.toFloat()
        val cols = Sprites.BASE
        repeat(90) {
            val x = vr.nextFloat() * w
            particles.add(
                Particle(
                    x, -10f * d, (vr.nextFloat() - 0.5f) * 160f * d, (60f + vr.nextFloat() * 220f) * d,
                    1.8f + vr.nextFloat() * 1.4f, cols[vr.nextInt(cols.size)], (3f + vr.nextFloat() * 5f) * d, vr.nextInt(3) == 0
                )
            )
        }
    }

    private fun haptic(kind: Int) {
        try { performHapticFeedback(kind) } catch (_: Exception) { }
    }

    private fun fmt(v: Int): String = numberFormat.format(v.toLong())

    // ---------- Update ----------
    private fun update(dt: Float) {
        time += dt
        for (b in bubbles) { b.y -= b.speed * dt; if (b.y < -0.1f) { b.y = 1.1f; b.x = vr.nextFloat() } }
        overlayT += dt
        if (bannerT < 3f) bannerT += dt
        if (shake > 0f) shake = max(0f, shake - 40f * d * dt)
        if (flash > 0f) flash = max(0f, flash - dt * 1.6f)

        val g = game
        var moving = false
        if (g != null) {
            if (finaleOn) {
                val diff = g.score - displayScore
                displayScore += sign(diff) * min(abs(diff), max(500f, abs(diff) * 1.1f) * dt)
            } else {
                displayScore += (g.score - displayScore) * (1f - exp(-8f * dt))
                if (abs(g.score - displayScore) < 0.6f) displayScore = g.score.toFloat()
            }
            val kx = 1f - exp(-22f * dt)
            for (r in 0 until ROWS) for (c in 0 until COLS) {
                val cd = g.board.grid[r][c] ?: continue
                val v = vis[cd.id] ?: continue
                val o = v.ovr
                v.tx = (o?.c ?: c).toFloat()
                v.ty = (o?.r ?: r).toFloat()
                if (gravityPhase && abs(v.tx - v.x) > 1.5f) { v.x = v.tx; v.y = v.ty - ROWS; v.vy = 0f }
                v.x += (v.tx - v.x) * kx
                if (abs(v.tx - v.x) < 0.01f) v.x = v.tx
                if (gravityPhase && v.y < v.ty - 0.0005f) {
                    v.vy += 46f * dt
                    v.y += v.vy * dt
                    if (v.y >= v.ty) {
                        v.y = v.ty
                        if (v.vy > 6f) v.squash = min(1f, v.vy / 18f)
                        v.vy = 0f
                    }
                } else {
                    v.vy = 0f
                    v.y += (v.ty - v.y) * kx
                    if (abs(v.ty - v.y) < 0.01f) v.y = v.ty
                }
                if (v.squash > 0f) v.squash = max(0f, v.squash - dt * 5f)
                if (v.pop < 1f) v.pop += dt
                if (v.x != v.tx || v.y != v.ty) moving = true
            }
        }
        run {
            val it = dying.iterator()
            while (it.hasNext()) { val x = it.next(); x.t += dt; if (x.t >= 0.3f) it.remove() }
        }
        run {
            val it = particles.iterator()
            while (it.hasNext()) {
                val q = it.next()
                q.life -= dt
                if (q.life <= 0f) { it.remove(); continue }
                q.vy += 520f * d * dt
                q.x += q.vx * dt
                q.y += q.vy * dt
            }
        }
        run {
            val it = popups.iterator()
            while (it.hasNext()) { val q = it.next(); q.t += dt; q.y -= 38f * d * dt; if (q.t > 1.0f) it.remove() }
        }
        run {
            val it = fxs.iterator()
            while (it.hasNext()) { val f = it.next(); f.t += dt; if (f.t > 0.55f) it.remove() }
        }

        var i = 0
        while (i < timers.size) {
            val t = timers[i]
            t.left -= dt
            if (t.left <= 0f) { timers.removeAt(i); t.action() } else i++
        }
        val pa = pending
        if (pa != null && !moving && dying.isEmpty() && timers.isEmpty()) {
            pending = null
            pa()
        }
    }

    // ---------- Zeichnen ----------
    override fun onDraw(canvas: Canvas) {
        val now = System.nanoTime()
        var dt = if (lastNanos == 0L) 0.016f else (now - lastNanos) / 1e9f
        lastNanos = now
        dt = min(dt, 0.05f)
        if (screen != Screen.PAUSE) update(dt) else overlayT += dt
        buttons.clear()

        drawBackground(canvas)
        when (screen) {
            Screen.MENU -> drawMenu(canvas)
            else -> {
                val g = game
                if (g != null) {
                    drawHud(canvas, g)
                    drawBoard(canvas, g)
                    drawJokerBar(canvas, g)
                    drawBanner(canvas)
                }
                when (screen) {
                    Screen.PAUSE -> drawPause(canvas)
                    Screen.WON -> drawWon(canvas)
                    Screen.LOST -> drawLost(canvas)
                    else -> {}
                }
            }
        }
        drawParticles(canvas)
        if (flash > 0f) {
            p.shader = null
            p.color = ((flash * 255).toInt().coerceIn(0, 255) shl 24) or 0x00FFFFFF
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        }
        postInvalidateOnAnimation()
    }

    private fun drawBackground(c: Canvas) {
        p.shader = bgShader
        p.color = 0xFF4A1A7A.toInt()
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        p.shader = null
        for (b in bubbles) {
            p.color = 0x18FFFFFF
            c.drawCircle(b.x * width + sin(time * 0.6f + b.phase) * 14f * d, b.y * height, b.r, p)
        }
    }

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, align: Paint.Align = Paint.Align.CENTER, outline: Boolean = true) {
        tp.textSize = size
        tp.textAlign = align
        if (outline) {
            tp.style = Paint.Style.STROKE
            tp.strokeWidth = size * 0.16f
            tp.strokeJoin = Paint.Join.ROUND
            tp.color = 0xAA2A0A4A.toInt()
            c.drawText(s, x, y, tp)
        }
        tp.style = Paint.Style.FILL
        tp.color = color
        c.drawText(s, x, y, tp)
    }

    private fun starPath(cx: Float, cy: Float, R: Float): Path {
        tmpPath.reset()
        for (i in 0 until 10) {
            val a = Math.toRadians((-90 + i * 36).toDouble())
            val rad = if (i % 2 == 0) R else R * 0.5f
            val x = cx + (cos(a) * rad).toFloat()
            val y = cy + (sin(a) * rad).toFloat() + R * 0.06f
            if (i == 0) tmpPath.moveTo(x, y) else tmpPath.lineTo(x, y)
        }
        tmpPath.close()
        return tmpPath
    }

    private fun drawStar(c: Canvas, cx: Float, cy: Float, R: Float, lit: Boolean, scale: Float = 1f) {
        if (scale <= 0f) return
        c.save()
        c.translate(cx, cy); c.scale(scale, scale); c.translate(-cx, -cy)
        p.style = Paint.Style.FILL
        p.color = if (lit) 0xFFFFD21F.toInt() else 0x55FFFFFF
        c.drawPath(starPath(cx, cy, R), p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = R * 0.14f
        p.strokeJoin = Paint.Join.ROUND
        p.color = if (lit) 0xFFC79A00.toInt() else 0x33000000
        c.drawPath(starPath(cx, cy, R), p)
        p.style = Paint.Style.FILL
        c.restore()
    }

    private fun glass(c: Canvas, r: RectF, radius: Float, alpha: Int = 0x55) {
        p.shader = null
        p.color = (alpha shl 24) or 0x000C0D10
        c.drawRoundRect(r, radius, radius, p)
        p.style = Paint.Style.STROKE
        p.strokeWidth = 1.5f * d
        p.color = 0x44FFFFFF
        c.drawRoundRect(r, radius, radius, p)
        p.style = Paint.Style.FILL
    }

    /** Knopf zeichnen und für Berührungen registrieren. */
    private fun button(c: Canvas, r: RectF, label: String, top: Int, bottom: Int, size: Float, action: () -> Unit) {
        val idx = buttons.size
        buttons.add(Btn(RectF(r), action))
        val pressed = idx == pressedIdx
        c.save()
        if (pressed) c.scale(0.96f, 0.96f, r.centerX(), r.centerY())
        p.color = 0x55000000
        rect.set(r.left, r.top + 4f * d, r.right, r.bottom + 4f * d)
        c.drawRoundRect(rect, r.height() / 2f, r.height() / 2f, p)
        p.shader = LinearGradient(0f, r.top, 0f, r.bottom, top, bottom, Shader.TileMode.CLAMP)
        c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, p)
        p.shader = null
        p.color = 0x44FFFFFF
        rect.set(r.left + r.height() * 0.3f, r.top + 3f * d, r.right - r.height() * 0.3f, r.top + r.height() * 0.42f)
        c.drawRoundRect(rect, r.height() * 0.2f, r.height() * 0.2f, p)
        text(c, label, r.centerX(), r.centerY() + size * 0.35f, size, 0xFFFFFFFF.toInt())
        c.restore()
    }

    private fun smallButton(c: Canvas, r: RectF, action: () -> Unit, icon: (Canvas, RectF) -> Unit) {
        val idx = buttons.size
        buttons.add(Btn(RectF(r), action))
        c.save()
        if (idx == pressedIdx) c.scale(0.94f, 0.94f, r.centerX(), r.centerY())
        glass(c, r, 12f * d, 0x77)
        icon(c, r)
        c.restore()
    }

    // ---------- HUD ----------
    private fun drawHud(c: Canvas, g: Game) {
        val w = width.toFloat()
        val top = topInset + 6f * d
        val pb = RectF(12f * d, top, 12f * d + 44f * d, top + 44f * d)
        smallButton(c, pb, { pauseGame() }) { cv, r ->
            p.color = 0xFFFFFFFF.toInt()
            val bw = 5f * d
            cv.drawRoundRect(r.centerX() - 9f * d, r.centerY() - 10f * d, r.centerX() - 9f * d + bw, r.centerY() + 10f * d, 2f * d, 2f * d, p)
            cv.drawRoundRect(r.centerX() + 4f * d, r.centerY() - 10f * d, r.centerX() + 4f * d + bw, r.centerY() + 10f * d, 2f * d, 2f * d, p)
        }
        text(c, if (g.level == FREE_LEVEL) "Freies Spiel" else "Level ${g.level}", w / 2f, top + 31f * d, 25f * d, 0xFFFFFFFF.toInt())

        val mb = RectF(w - 12f * d - 84f * d, top - 2f * d, w - 12f * d, top + 48f * d)
        glass(c, mb, 14f * d, 0x77)
        text(c, "Züge", mb.centerX(), mb.top + 15f * d, 12f * d, 0xCCFFFFFF.toInt(), outline = false)
        val low = !g.config.unlimited && g.movesLeft <= 5
        val pulse = if (low) 1f + 0.08f * sin(time * 9f) else 1f
        text(c, if (g.config.unlimited) "∞" else g.movesLeft.toString(), mb.centerX(), mb.top + 41f * d, 27f * d * pulse, if (low) 0xFFFF8A80.toInt() else 0xFFFFFFFF.toInt())

        val y2 = top + 84f * d
        text(c, fmt(displayScore.toInt()), 16f * d, y2, 32f * d, 0xFFFFFFFF.toInt(), Paint.Align.LEFT)
        val cfg = g.config
        val hasTasks = cfg.hasTasks
        val iceLeft = g.board.iceLeft()
        val blocksLeft = g.board.obstacleCount(Kind.BLOCK)
        val parts = ArrayList<String>()
        if (cfg.hasIce) parts.add("Eis $iceLeft")
        if (cfg.blocks > 0) parts.add("Blöcke $blocksLeft")
        if (g.target > 0) parts.add("Ziel ${fmt(g.target)}")
        if (cfg.unlimited) parts.add("Endlos  ·  Rekord ${fmt(max(store.best(FREE_LEVEL), g.score))}")
        text(c, parts.joinToString("  ·  "), w - 16f * d, y2 - 4f * d, 15f * d, if (hasTasks) 0xFFB8E6FF.toInt() else 0xFFFFE9A8.toInt(), Paint.Align.RIGHT)

        // Fortschrittsbalken: Eis-Level = abgetragenes Eis, Punkte-Level = Punkte bis zum Ziel
        val bx = 16f * d
        val bw = w - 32f * d
        val by = y2 + 14f * d
        val bh = 14f * d
        rect.set(bx, by, bx + bw, by + bh)
        p.color = 0x55000000
        c.drawRoundRect(rect, bh / 2f, bh / 2f, p)
        val taskTotal = cfg.iceTotal + cfg.blocks * cfg.blockHp
        val taskFrac = 1f - (iceLeft + g.board.obstacleCount()).toFloat() / max(1, taskTotal)
        val scoreFrac = displayScore / max(1, g.target)
        val frac = when {
            hasTasks && g.target > 0 -> (taskFrac + scoreFrac) / 2f
            hasTasks -> taskFrac
            else -> scoreFrac
        }
        val f = if (cfg.unlimited) 0f else frac.coerceIn(0f, 1f)
        if (f > 0.005f) {
            rect.set(bx, by, bx + max(bh, bw * f), by + bh)
            p.shader = if (hasTasks) LinearGradient(bx, 0f, bx + bw, 0f, 0xFF7FD6FF.toInt(), 0xFFFFFFFF.toInt(), Shader.TileMode.CLAMP)
            else LinearGradient(bx, 0f, bx + bw, 0f, 0xFFFFE066.toInt(), 0xFFFF6FB5.toInt(), Shader.TileMode.CLAMP)
            c.drawRoundRect(rect, bh / 2f, bh / 2f, p)
            p.shader = null
        }
    }

    // ---------- Spielfeld ----------
    private fun drawBoard(c: Canvas, g: Game) {
        val sp = sprites ?: return
        c.save()
        if (shake > 0.5f) c.translate((vr.nextFloat() - 0.5f) * 2f * shake, (vr.nextFloat() - 0.5f) * 2f * shake)

        // Platte (bei Formfeldern spaltenweise, damit die Aussparungen sichtbar bleiben)
        // Eine zusammenhängende Grundplatte entlang der Säulen (einzelne Platten würden sich überlappen)
        if (g.config.mask == null) {
            val plate = platePath(g.board.top, 5f * d)
            p.pathEffect = CornerPathEffect(14f * d)
            p.color = 0x66000000
            c.drawPath(plate, p)
            p.style = Paint.Style.STROKE
            p.strokeWidth = 2f * d
            p.color = 0x55FFFFFF
            c.drawPath(plate, p)
            p.style = Paint.Style.FILL
            p.pathEffect = null
        } else drawMaskFrame(c, g)
        for (r in 0 until ROWS) for (col in 0 until COLS) {
            if (!g.board.playable(r, col)) continue
            p.color = if ((r + col) % 2 == 0) 0x22FFFFFF else 0x0FFFFFFF
            rect.set(boardX + col * cell + 0.5f * d, boardY + r * cell + 0.5f * d, boardX + (col + 1) * cell - 0.5f * d, boardY + (r + 1) * cell - 0.5f * d)
            c.drawRoundRect(rect, 8f * d, 8f * d, p)
        }

        // Auswahl-Hervorhebung
        val sel = selected
        if (sel != null && screen == Screen.PLAY) {
            val a = (0.55f + 0.35f * sin(time * 8f))
            p.style = Paint.Style.STROKE
            p.strokeWidth = 3f * d
            p.color = ((a * 255).toInt() shl 24) or 0x00FFFFFF
            rect.set(boardX + sel.c * cell + 2f * d, boardY + sel.r * cell + 2f * d, boardX + (sel.c + 1) * cell - 2f * d, boardY + (sel.r + 1) * cell - 2f * d)
            c.drawRoundRect(rect, 9f * d, 9f * d, p)
            p.style = Paint.Style.FILL
        }

        c.save()
        clipPlayfield(c, g)
        for (v in vis.values) {
            val appear = if (v.pop < 0f) 0f else if (v.pop >= 0.3f) 1f else easeOutBack(v.pop / 0.3f)
            if (appear <= 0f) continue
            var s = appear
            if (v.candy.id == selectedId && sel != null) s *= 1.08f
            drawCandy(c, sp, v.candy, cx(v.x), cy(v.y), s, 1f + 0.16f * v.squash, 1f - 0.16f * v.squash, 255)
        }
        drawIce(c, g)
        for (dy in dying) {
            val u = dy.t / 0.3f
            var x = dy.x
            var y = dy.y
            val s: Float
            val alpha: Int
            val m = dy.mergeTo
            if (m != null) {
                val k = u * u * u
                x += (m.c - dy.x) * k
                y += (m.r - dy.y) * k
                s = 1f - 0.45f * u
                alpha = (255 * (1f - 0.35f * u)).toInt()
            } else {
                s = if (u < 0.25f) 1f + 0.35f * (u / 0.25f) else 1.35f * (1f - (u - 0.25f) / 0.75f)
                alpha = (255 * (1f - max(0f, (u - 0.4f) / 0.6f))).toInt()
            }
            drawCandy(c, sp, dy.candy, cx(x), cy(y), max(0f, s), 1f, 1f, alpha.coerceIn(0, 255))
        }
        c.restore()
        drawPortals(c, g)

        for (f in fxs) drawFx(c, f)
        for (pp in popups) {
            val a = (1f - pp.t).coerceIn(0f, 1f)
            val sc = 1f + 0.25f * (1f - a)
            text(c, pp.text, pp.x, pp.y, pp.size * sc, ((a * 255).toInt() shl 24) or 0x00FFF3B0, outline = true)
        }
        c.restore()
    }

    /** Umriss des Spielfelds: unten gerade, oben den Säulenhöhen folgend, rundum um [pad] größer. */
    private fun platePath(top: IntArray, pad: Float): Path {
        val bottom = boardY + boardH + pad
        fun y(col: Int) = boardY + top[col] * cell - pad
        val path = Path()
        path.moveTo(boardX - pad, bottom)
        path.lineTo(boardX - pad, y(0))
        for (col in 1 until COLS) {
            if (top[col] == top[col - 1]) continue
            // die Stufe liegt jeweils auf der Seite der niedrigeren Säule
            val x = boardX + col * cell + (if (top[col] < top[col - 1]) -pad else pad)
            path.lineTo(x, y(col - 1))
            path.lineTo(x, y(col))
        }
        path.lineTo(boardX + boardW + pad, y(COLS - 1))
        path.lineTo(boardX + boardW + pad, bottom)
        path.close()
        return path
    }

    /** Zeichenbereich der Bonbons: nur die bespielbaren Felder (Spalten unterschiedlich hoch). */
    private fun clipPlayfield(c: Canvas, g: Game) {
        if (g.board.top.all { it == 0 } && g.config.mask == null) {
            c.clipRect(boardX, boardY, boardX + boardW, boardY + boardH)
            return
        }
        tmpPath.reset()
        for (col in 0 until COLS) for (r in 0 until ROWS) {
            if (!g.board.playable(r, col)) continue
            tmpPath.addRect(boardX + col * cell, boardY + r * cell, boardX + (col + 1) * cell, boardY + (r + 1) * cell, Path.Direction.CW)
        }
        c.clipPath(tmpPath)
    }

    /** Grundplatte und Umriss für Felder mit Löchern: eine Linie überall, wo ein Spielfeld endet. */
    private fun drawMaskFrame(c: Canvas, g: Game) {
        val b = g.board
        fun open(r: Int, col: Int) = b.inside(r, col) && b.playable(r, col)
        p.color = 0x66000000
        for (r in 0 until ROWS) for (col in 0 until COLS) if (open(r, col))
            c.drawRect(boardX + col * cell, boardY + r * cell, boardX + (col + 1) * cell, boardY + (r + 1) * cell, p)
        p.strokeWidth = 2f * d
        p.color = 0x88FFFFFF.toInt()
        for (r in 0 until ROWS) for (col in 0 until COLS) {
            if (!open(r, col)) continue
            val l = boardX + col * cell
            val t = boardY + r * cell
            if (!open(r - 1, col)) c.drawLine(l, t, l + cell, t, p)
            if (!open(r + 1, col)) c.drawLine(l, t + cell, l + cell, t + cell, p)
            if (!open(r, col - 1)) c.drawLine(l, t, l, t + cell, p)
            if (!open(r, col + 1)) c.drawLine(l + cell, t, l + cell, t + cell, p)
        }
    }

    /** Transporter: gleiche Farbe = verbunden. Pfeil unten am Ausgang, oben am Eingang. */
    private fun drawPortals(c: Canvas, g: Game) {
        val colors = intArrayOf(0xFF00E5FF.toInt(), 0xFFFFD740.toInt(), 0xFFFF80AB.toInt(), 0xFFB2FF59.toInt())
        var k = 0
        for (to in 0 until COLS) {
            val from = g.board.link[to]
            if (from < 0) continue
            p.color = colors[k++ % colors.size]
            for ((col, y) in listOf(from to boardY + ROWS * cell, to to boardY)) {
                val x = boardX + (col + 0.5f) * cell
                rect.set(x - cell * 0.42f, y - 2.5f * d, x + cell * 0.42f, y + 2.5f * d)
                c.drawRoundRect(rect, 2.5f * d, 2.5f * d, p)
                tmpPath.reset()
                tmpPath.moveTo(x - cell * 0.18f, y + 3f * d)
                tmpPath.lineTo(x + cell * 0.18f, y + 3f * d)
                tmpPath.lineTo(x, y + 3f * d + cell * 0.2f)
                tmpPath.close()
                c.drawPath(tmpPath, p)
            }
        }
    }

    /** Eis als klare Glasplatte über dem festgefrorenen Stein; die zweite Schicht hat einen zweiten Rahmen. */
    private fun drawIce(c: Canvas, g: Game) {
        for (r in 0 until ROWS) for (col in 0 until COLS) {
            val layers = g.board.ice[r][col]
            if (layers <= 0) continue
            val l = boardX + col * cell
            val t = boardY + r * cell
            val ins = 1.5f * d
            p.style = Paint.Style.FILL
            p.color = if (layers == 1) 0x309AD7FF else 0x66B4DCFF
            rect.set(l + ins, t + ins, l + cell - ins, t + cell - ins)
            c.drawRoundRect(rect, 8f * d, 8f * d, p)
            // Glanzfläche oben links
            p.color = 0x38FFFFFF
            tmpPath.reset()
            tmpPath.moveTo(l + ins + 4f * d, t + ins + 4f * d)
            tmpPath.lineTo(l + cell * 0.55f, t + ins + 4f * d)
            tmpPath.lineTo(l + ins + 4f * d, t + cell * 0.55f)
            tmpPath.close()
            c.drawPath(tmpPath, p)
            // Rahmen je Schicht
            p.style = Paint.Style.STROKE
            p.strokeJoin = Paint.Join.ROUND
            // eine Schicht: dünner Rahmen; zwei Schichten: dicker weißer Rahmen und Eisstern
            p.strokeWidth = (if (layers == 1) 1.4f else 2.4f) * d
            p.color = if (layers == 1) 0x90FFFFFF.toInt() else 0xD0FFFFFF.toInt()
            rect.set(l + ins, t + ins, l + cell - ins, t + cell - ins)
            c.drawRoundRect(rect, 8f * d, 8f * d, p)
            if (layers >= 2) {
                p.strokeWidth = 1.1f * d
                p.color = 0x99FFFFFF.toInt()
                // Eisstern oben rechts
                val sx = l + cell * 0.73f
                val sy = t + cell * 0.27f
                val a = cell * 0.15f
                c.drawLine(sx - a, sy, sx + a, sy, p)
                c.drawLine(sx - a * 0.5f, sy - a * 0.87f, sx + a * 0.5f, sy + a * 0.87f, p)
                c.drawLine(sx + a * 0.5f, sy - a * 0.87f, sx - a * 0.5f, sy + a * 0.87f, p)
            }
            p.style = Paint.Style.FILL
        }
    }

    /** Käfig über einem Bonbon. */
    private fun drawCage(c: Canvas, x: Float, y: Float, scale: Float, alpha: Int) {
        val h = cell * 0.46f * scale
        p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        for (pass in 0 until 2) {
            p.strokeWidth = (if (pass == 0) 2.6f else 1.2f) * d
            p.color = if (pass == 0) ((alpha * 0.45f).toInt() shl 24) or 0x00263238 else ((alpha * 0.8f).toInt() shl 24) or 0x00DDE6EA
            rect.set(x - h, y - h, x + h, y + h)
            c.drawRoundRect(rect, 7f * d, 7f * d, p)
            for (k in -1..1) c.drawLine(x + k * h * 0.5f, y - h, x + k * h * 0.5f, y + h, p)
            c.drawLine(x - h, y, x + h, y, p)
        }
        p.style = Paint.Style.FILL
        p.strokeCap = Paint.Cap.BUTT
    }

    private fun drawCandy(c: Canvas, sp: Sprites, cd: Candy, x: Float, y: Float, scale: Float, sx: Float, sy: Float, alpha: Int) {
        if (scale <= 0f) return
        val bmp = if (cd.isObstacle) sp.obstacle(cd) else sp.get(cd.color, cd.kind)
        if (cd.kind == Kind.BOMB) {
            // ruhiger Schein, ohne Blinken
            p.alpha = (alpha * 0.8f).toInt()
            val a = sp.aura
            val k = scale * cell * 1.4f / a.width
            c.save(); c.translate(x, y); c.scale(k, k)
            c.drawBitmap(a, -a.width / 2f, -a.height / 2f, p)
            c.restore()
        }
        p.alpha = alpha
        val k = scale * STONE_SCALE
        c.save()
        c.translate(x, y)
        c.scale(k * sx, k * sy)
        c.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, p)
        c.restore()
        p.alpha = 255
        if (cd.locked > 0 && !cd.isObstacle && alpha > 128) drawCage(c, x, y, scale, alpha)
        if (cd.kind == Kind.CAKE && alpha > 128) {
            // funkelnde Regenbogen-Sterne um die Torte
            for (i in 0 until 3) {
                val a = time * 2.2f + i * 2.094f
                val gx = x + cos(a) * cell * 0.38f * scale
                val gy = y + sin(a) * cell * 0.34f * scale - cell * 0.04f
                val hue = ((time * 140f + i * 120f) % 360f)
                p.color = hsv(hue)
                c.drawPath(starPath(gx, gy, cell * (0.07f + 0.03f * sin(time * 8f + i))), p)
            }
        }
    }

    private fun hsv(h: Float): Int = android.graphics.Color.HSVToColor(floatArrayOf(h, 0.55f, 1f))

    private fun drawFx(c: Canvas, f: Fx) {
        val u = (f.t / 0.5f).coerceIn(0f, 1f)
        val base = if (f.color in 0 until Sprites.NUM_COLORS) Sprites.BASE[f.color] else 0xFFFFE066.toInt()
        val a = ((1f - u) * 255).toInt().coerceIn(0, 255)
        when (f.type) {
            EffectType.BEAM_H -> {
                val h = cell * (0.25f + 0.75f * (1f - u))
                val y = cy(f.r.toFloat())
                p.color = (a shl 24) or (base and 0x00FFFFFF)
                c.drawRect(boardX, y - h / 2f, boardX + boardW, y + h / 2f, p)
                p.color = (a shl 24) or 0x00FFFFFF
                c.drawRect(boardX, y - h / 5f, boardX + boardW, y + h / 5f, p)
            }
            EffectType.BEAM_V -> {
                val w = cell * (0.25f + 0.75f * (1f - u))
                val x = cx(f.c.toFloat())
                p.color = (a shl 24) or (base and 0x00FFFFFF)
                c.drawRect(x - w / 2f, boardY, x + w / 2f, boardY + boardH, p)
                p.color = (a shl 24) or 0x00FFFFFF
                c.drawRect(x - w / 5f, boardY, x + w / 5f, boardY + boardH, p)
            }
            EffectType.BLAST -> {
                val e = 1f - (1f - u) * (1f - u)
                val x = cx(f.c.toFloat())
                val y = cy(f.r.toFloat())
                p.color = ((a * 0.4f).toInt() shl 24) or 0x00FFE066
                c.drawCircle(x, y, cell * (0.6f + 2.4f * e), p)
                p.style = Paint.Style.STROKE
                p.strokeWidth = cell * 0.3f * (1f - u) + d
                p.color = (a shl 24) or 0x00FFFFFF
                c.drawCircle(x, y, cell * (0.5f + 2.7f * e), p)
                p.style = Paint.Style.FILL
            }
            EffectType.CAKE_ZAP -> {
                val x = cx(f.c.toFloat())
                val y = cy(f.r.toFloat())
                p.style = Paint.Style.STROKE
                p.strokeWidth = 3f * d
                p.strokeCap = Paint.Cap.ROUND
                for (t in f.targets) {
                    p.color = (a shl 24) or 0x00FFFFFF
                    c.drawLine(x, y, cx(t.c.toFloat()), cy(t.r.toFloat()), p)
                }
                p.style = Paint.Style.FILL
                for (t in f.targets) {
                    p.color = (a shl 24) or (base and 0x00FFFFFF)
                    c.drawCircle(cx(t.c.toFloat()), cy(t.r.toFloat()), cell * 0.3f * (1f - u * 0.5f), p)
                }
            }
            EffectType.COMBO, EffectType.FISH -> {}
        }
    }

    private fun drawParticles(c: Canvas) {
        for (q in particles) {
            val a = (q.life / q.maxLife).coerceIn(0f, 1f)
            p.color = ((a * 255).toInt() shl 24) or (q.color and 0x00FFFFFF)
            if (q.star) c.drawPath(starPath(q.x, q.y, q.size * 1.6f), p) else c.drawCircle(q.x, q.y, q.size * (0.4f + 0.6f * a), p)
        }
    }

    private fun drawBanner(c: Canvas) {
        val b = banner ?: return
        if (bannerT > 1.6f) return
        val u = bannerT / 1.6f
        val appear = easeOutBack(min(1f, bannerT / 0.25f))
        val a = if (u > 0.7f) ((1f - u) / 0.3f).coerceIn(0f, 1f) else 1f
        val size = 34f * d * appear
        if (size <= 0f) return
        val col = ((a * 255).toInt() shl 24) or 0x00FFFFFF
        c.save()
        c.rotate(-4f, width / 2f, boardY + boardH * 0.4f)
        tp.textSize = size
        val tw = tp.measureText(b)
        val maxW = width * 0.92f
        text(c, b, width / 2f, boardY + boardH * 0.4f, if (tw > maxW) size * maxW / tw else size, col)
        c.restore()
    }

    // ---------- Menü ----------
    private fun drawMenu(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val sp = sprites

        // Titel: jeder Buchstabe in anderer Farbe, wippend
        fun title(s: String, y: Float, maxWidth: Float, seed: Int) {
            tp.textSize = 100f
            val total = tp.measureText(s)
            val size = min(100f * maxWidth / total, 72f * d)
            tp.textSize = size
            var x = (w - tp.measureText(s)) / 2f
            for ((i, ch) in s.withIndex()) {
                val str = ch.toString()
                val adv = tp.measureText(str)
                val bob = sin(time * 3f + i * 0.7f + seed) * 5f * d
                val rot = sin(time * 2f + i + seed) * 4f
                c.save()
                c.rotate(rot, x + adv / 2f, y)
                text(c, str, x + adv / 2f, y + bob, size, Sprites.LIGHT[(i + seed) % Sprites.NUM_COLORS])
                c.restore()
                x += adv
            }
        }
        title("Bonbon", h * 0.17f, w * 0.80f, 0)
        title("Explosion", h * 0.17f + 70f * d, w * 0.90f, 3)

        // Bonbon-Parade
        if (sp != null) {
            val rowY = h * 0.38f
            val spacing = min(w / 6.4f, 74f * d)
            for (i in 0 until Sprites.NUM_COLORS) {
                val x = w / 2f + (i - 2.5f) * spacing
                val y = rowY + sin(time * 3.2f + i * 0.9f) * 9f * d
                val s = spacing / sp.get(i, Kind.NORMAL).width * 0.95f
                val kind = if (i == 3) Kind.STRIPE_H else if (i == 4) Kind.BOMB else Kind.NORMAL
                val bmp = sp.get(i, kind)
                if (kind == Kind.BOMB) {
                    val a = sp.aura
                    val k = s * 1.5f
                    p.alpha = 200
                    c.save(); c.translate(x, y); c.scale(k * bmp.width / a.width * 1f, k * bmp.width / a.width * 1f)
                    c.drawBitmap(a, -a.width / 2f, -a.height / 2f, p)
                    c.restore()
                    p.alpha = 255
                }
                c.save(); c.translate(x, y); c.rotate(sin(time * 2f + i) * 8f); c.scale(s, s)
                c.drawBitmap(bmp, -bmp.width / 2f, -bmp.height / 2f, p)
                c.restore()
            }
            // Torte in der Mitte darunter
            val cakeBmp = sp.cake
            val cs = (spacing * 1.7f) / cakeBmp.width
            c.save(); c.translate(w / 2f, h * 0.49f + sin(time * 2.4f) * 6f * d); c.scale(cs, cs)
            c.drawBitmap(cakeBmp, -cakeBmp.width / 2f, -cakeBmp.height / 2f, p)
            c.restore()
        }

        // Levelwahl
        val unlocked = store.unlocked
        if (menuLevel > unlocked) menuLevel = unlocked
        val ly = h * 0.625f
        val cfg = LevelConfig.of(menuLevel)
        text(c, "Level $menuLevel", w / 2f, ly, 30f * d, 0xFFFFFFFF.toInt())
        val st = store.stars(menuLevel)
        for (i in 0 until 3) drawStar(c, w / 2f + (i - 1) * 30f * d, ly + 26f * d, 11f * d, st > i)
        val extra = if (cfg.cages > 0) "  ·  Käfige" else ""
        text(c, "${cfg.goalText()}$extra  ·  ${if (cfg.unlimited) "ohne Zugbegrenzung" else "${cfg.moves} Züge"}", w / 2f, ly + 58f * d, 14f * d, 0xFFFFE9A8.toInt(), outline = false)

        val ab = 46f * d
        val prev = RectF(w / 2f - 130f * d - ab / 2f, ly - 30f * d, w / 2f - 130f * d + ab / 2f, ly - 30f * d + ab)
        val next = RectF(w / 2f + 130f * d - ab / 2f, ly - 30f * d, w / 2f + 130f * d + ab / 2f, ly - 30f * d + ab)
        smallButton(c, prev, { if (menuLevel > 1) menuLevel-- }) { cv, r -> arrow(cv, r, -1, menuLevel > 1) }
        smallButton(c, next, { if (menuLevel < store.unlocked) menuLevel++ }) { cv, r -> arrow(cv, r, 1, menuLevel < unlocked) }

        // Schwierigkeit in feinen Stufen
        val dy = ly + 92f * d
        val hard = store.difficulty
        val label = when {
            hard == 0 -> "Schwierigkeit: normal"
            hard > 0 -> "Schwierigkeit: +$hard"
            else -> "Schwierigkeit: −${-hard}"
        }
        text(c, label, w / 2f, dy + 6f * d, 16f * d, 0xFFFFFFFF.toInt())
        fun step(by: Int) {
            store.difficulty = (store.difficulty + by).coerceIn(-LevelConfig.MAX_DIFFICULTY, LevelConfig.MAX_DIFFICULTY)
            LevelConfig.difficulty = store.difficulty
        }
        val sb = 40f * d
        val minus = RectF(w / 2f - 130f * d - sb / 2f, dy - sb / 2f, w / 2f - 130f * d + sb / 2f, dy + sb / 2f)
        val plus = RectF(w / 2f + 130f * d - sb / 2f, dy - sb / 2f, w / 2f + 130f * d + sb / 2f, dy + sb / 2f)
        smallButton(c, minus, { step(-1) }) { cv, r -> text(cv, "−", r.centerX(), r.centerY() + 9f * d, 26f * d, 0xFFFFFFFF.toInt()) }
        smallButton(c, plus, { step(1) }) { cv, r -> text(cv, "+", r.centerX(), r.centerY() + 9f * d, 26f * d, 0xFFFFFFFF.toInt()) }

        val pw = min(w * 0.7f, 300f * d)
        val playTop = max(h * 0.76f, dy + 30f * d)
        val play = RectF((w - pw) / 2f, playTop, (w + pw) / 2f, playTop + 64f * d)
        val pulse = 1f + 0.03f * sin(time * 4f)
        c.save(); c.scale(pulse, pulse, play.centerX(), play.centerY())
        button(c, play, "Spielen", 0xFF7BE06A.toInt(), 0xFF22A745.toInt(), 30f * d) { startLevel(menuLevel) }
        c.restore()
        val fb = RectF(play.left + 20f * d, play.bottom + 12f * d, play.right - 20f * d, play.bottom + 12f * d + 46f * d)
        button(c, fb, if (store.best(FREE_LEVEL) > 0) "Freies Spiel · Rekord ${fmt(store.best(FREE_LEVEL))}" else "Freies Spiel (endlos)", 0xFF9AA5FF.toInt(), 0xFF4A5BD6.toInt(), 16f * d) { startLevel(FREE_LEVEL) }

        val lw = 190f * d
        val look = RectF(w - 14f * d - lw, topInset + 10f * d, w - 14f * d, topInset + 50f * d)
        button(c, look, if (store.gems) "Look: Juwelen" else "Look: Bonbons", 0xFFC77DFF.toInt(), 0xFF7B2CBF.toInt(), 15f * d) {
            store.gems = !store.gems
            sprites = null
            layoutAll()
        }

        text(c, "Version $versionName", w / 2f, h - 18f * d, 12f * d, 0x99FFFFFF.toInt(), outline = false)
    }

    private fun arrow(c: Canvas, r: RectF, dir: Int, enabled: Boolean) {
        tmpPath.reset()
        val x = r.centerX()
        val y = r.centerY()
        val s = 9f * d
        tmpPath.moveTo(x - dir * s * 0.5f, y - s)
        tmpPath.lineTo(x + dir * s * 0.7f, y)
        tmpPath.lineTo(x - dir * s * 0.5f, y + s)
        tmpPath.close()
        p.color = if (enabled) 0xFFFFFFFF.toInt() else 0x44FFFFFF
        c.drawPath(tmpPath, p)
    }

    // ---------- Overlays ----------
    private fun dim(c: Canvas) {
        p.color = 0x99140628.toInt()
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
    }

    private fun panel(c: Canvas, h: Float): RectF {
        val w = width.toFloat()
        val pw = min(w * 0.86f, 360f * d)
        val r = RectF((w - pw) / 2f, (height - h) / 2f, (w + pw) / 2f, (height + h) / 2f)
        val e = easeOutBack(min(1f, overlayT / 0.3f))
        c.save()
        c.scale(e, e, w / 2f, height / 2f)
        p.shader = LinearGradient(0f, r.top, 0f, r.bottom, 0xFF6A2FB0.toInt(), 0xFF3B1470.toInt(), Shader.TileMode.CLAMP)
        c.drawRoundRect(r, 28f * d, 28f * d, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = 3f * d
        p.color = 0x88FFFFFF.toInt()
        c.drawRoundRect(r, 28f * d, 28f * d, p)
        p.style = Paint.Style.FILL
        return r
    }

    private fun drawPause(c: Canvas) {
        dim(c)
        val h = 330f * d
        val r = panel(c, h)
        text(c, "Pause", r.centerX(), r.top + 56f * d, 36f * d, 0xFFFFFFFF.toInt())
        val bw = r.width() - 60f * d
        val bh = 52f * d
        var y = r.top + 84f * d
        button(c, RectF(r.left + 30f * d, y, r.left + 30f * d + bw, y + bh), "Weiter", 0xFF7BE06A.toInt(), 0xFF22A745.toInt(), 24f * d) { screen = Screen.PLAY }
        y += bh + 14f * d
        button(c, RectF(r.left + 30f * d, y, r.left + 30f * d + bw, y + bh), "Neustart", 0xFFFFC857.toInt(), 0xFFE08A00.toInt(), 22f * d) { game?.let { startLevel(it.level) } }
        y += bh + 14f * d
        button(c, RectF(r.left + 30f * d, y, r.left + 30f * d + bw, y + bh), "Hauptmenü", 0xFF9AA5FF.toInt(), 0xFF4A5BD6.toInt(), 22f * d) { screen = Screen.MENU }
        c.restore()
    }

    private fun drawWon(c: Canvas) {
        val g = game ?: return
        dim(c)
        val h = 400f * d
        val r = panel(c, h)
        text(c, "Geschafft!", r.centerX(), r.top + 58f * d, 38f * d, 0xFFFFE066.toInt())
        val stars = g.stars()
        for (i in 0 until 3) {
            val t = overlayT - 0.35f - i * 0.3f
            val s = if (t < 0f) 0f else easeOutBack(min(1f, t / 0.3f))
            drawStar(c, r.centerX() + (i - 1) * 62f * d, r.top + 120f * d - (if (i == 1) 10f * d else 0f), 27f * d, stars > i, s)
        }
        val shown = if (overlayT < 1.3f) wonFrom + ((g.score - wonFrom) * easeOutCubic(overlayT / 1.3f)).toInt() else g.score
        text(c, fmt(shown), r.centerX(), r.top + 196f * d, 36f * d, 0xFFFFFFFF.toInt())
        text(c, if (g.config.unlimited) "Ziel erreicht! Ganz ohne Zugbegrenzung" else "Ziel erreicht! ${g.movesLeft} Züge übrig", r.centerX(), r.top + 222f * d, 15f * d, 0xFFFFE9A8.toInt(), outline = false)
        val bw = r.width() - 60f * d
        val bh = 52f * d
        var y = r.top + 246f * d
        button(c, RectF(r.left + 30f * d, y, r.left + 30f * d + bw, y + bh), if (g.level == FREE_LEVEL) "Neues Spiel" else "Nächstes Level", 0xFF7BE06A.toInt(), 0xFF22A745.toInt(), 22f * d) { startLevel(if (g.level == FREE_LEVEL) FREE_LEVEL else g.level + 1) }
        y += bh + 12f * d
        val half = (bw - 12f * d) / 2f
        button(c, RectF(r.left + 30f * d, y, r.left + 30f * d + half, y + 46f * d), "Nochmal", 0xFFFFC857.toInt(), 0xFFE08A00.toInt(), 18f * d) { startLevel(g.level) }
        button(c, RectF(r.left + 42f * d + half, y, r.left + 42f * d + 2 * half, y + 46f * d), "Menü", 0xFF9AA5FF.toInt(), 0xFF4A5BD6.toInt(), 18f * d) { screen = Screen.MENU }
        c.restore()
    }

    private fun drawLost(c: Canvas) {
        val g = game ?: return
        dim(c)
        val h = 330f * d
        val r = panel(c, h)
        text(c, "Knapp daneben!", r.centerX(), r.top + 56f * d, 32f * d, 0xFFFF9AA8.toInt())
        text(c, fmt(g.score), r.centerX(), r.top + 112f * d, 36f * d, 0xFFFFFFFF.toInt())
        val missing = ArrayList<String>()
        if (g.board.iceLeft() > 0) missing.add("${g.board.iceLeft()} Eisschichten")
        if (g.score < g.target) missing.add("${fmt(g.target - g.score)} Punkte")
        text(c, "Es fehlen noch " + missing.joinToString(" und "), r.centerX(), r.top + 142f * d, 16f * d, 0xFFFFE9A8.toInt(), outline = false)
        val bw = r.width() - 60f * d
        val bh = 52f * d
        var y = r.top + 170f * d
        button(c, RectF(r.left + 30f * d, y, r.left + 30f * d + bw, y + bh), "Nochmal", 0xFF7BE06A.toInt(), 0xFF22A745.toInt(), 24f * d) { startLevel(g.level) }
        y += bh + 14f * d
        button(c, RectF(r.left + 30f * d, y, r.left + 30f * d + bw, y + bh), "Hauptmenü", 0xFF9AA5FF.toInt(), 0xFF4A5BD6.toInt(), 22f * d) { screen = Screen.MENU }
        c.restore()
    }

    // ---------- Eingabe ----------
    private fun cellAt(x: Float, y: Float): Pos? {
        if (cell <= 0f) return null
        val c = floor((x - boardX) / cell).toInt()
        val r = floor((y - boardY) / cell).toInt()
        return if (r in 0 until ROWS && c in 0 until COLS && game?.board?.playable(r, c) != false) Pos(r, c) else null
    }

    private fun buttonAt(x: Float, y: Float): Int {
        for (i in buttons.indices.reversed()) if (buttons[i].rect.contains(x, y)) return i
        return -1
    }

    private val canInput: Boolean get() = screen == Screen.PLAY && !turnActive && !ended && pending == null

    private fun select(pos: Pos) {
        val g = game ?: return
        selected = pos
        selectedId = g.board[pos]?.id ?: -1
        haptic(HapticFeedbackConstants.CLOCK_TICK)
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y
                pressedIdx = buttonAt(e.x, e.y)
                dragFrom = null
                if (pressedIdx < 0 && canInput) {
                    dragFrom = cellAt(e.x, e.y)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                val from = dragFrom
                if (from != null && canInput && jokerMode < 0) {
                    val dx = e.x - cx(from.c.toFloat())
                    val dy = e.y - cy(from.r.toFloat())
                    if (max(abs(dx), abs(dy)) > cell * 0.35f) {
                        val to = if (abs(dx) > abs(dy)) Pos(from.r, from.c + if (dx > 0) 1 else -1) else Pos(from.r + if (dy > 0) 1 else -1, from.c)
                        dragFrom = null
                        selected = null
                        if (to.r in 0 until ROWS && to.c in 0 until COLS && game?.board?.playable(to.r, to.c) == true) startTurn(from, to)
                    }
                }
            }
            MotionEvent.ACTION_UP -> {
                val idx = pressedIdx
                pressedIdx = -1
                if (idx >= 0) {
                    if (buttonAt(e.x, e.y) == idx && idx < buttons.size) buttons[idx].action()
                } else {
                    val from = dragFrom
                    dragFrom = null
                    if (from != null && canInput && jokerMode >= 0) {
                        useJokerAt(from)
                    } else if (from != null && canInput) {
                        val s = selected
                        if (s == null) select(from)
                        else if (s == from) selected = null
                        else if (s.isAdjacent(from)) startTurn(s, from)
                        else select(from)
                    }
                }
            }
            MotionEvent.ACTION_CANCEL -> { pressedIdx = -1; dragFrom = null }
        }
        return true
    }

    /** Zurück-Taste. True, wenn verbraucht. */
    fun onBack(): Boolean {
        return when (screen) {
            Screen.PLAY -> { pauseGame(); true }
            Screen.PAUSE -> { screen = Screen.PLAY; true }
            Screen.WON, Screen.LOST -> { screen = Screen.MENU; true }
            Screen.MENU -> false
        }
    }

    /** Beim Verlassen der App automatisch pausieren. */
    fun onPauseGame() {
        pauseGame()
        lastNanos = 0L
    }

    private fun pauseGame() {
        saveFreeBest()
        if (screen != Screen.PLAY) return
        screen = Screen.PAUSE
        jokerMode = -1
        overlayT = 0f
        pressedIdx = -1
        dragFrom = null
    }

    private fun easeOutCubic(t: Float): Float { val u = 1f - t.coerceIn(0f, 1f); return 1f - u * u * u }

    private fun easeOutBack(t: Float): Float {
        val c1 = 1.70158f
        val c3 = c1 + 1f
        val u = t.coerceIn(0f, 1f) - 1f
        return 1f + c3 * u * u * u + c1 * u * u
    }
}
