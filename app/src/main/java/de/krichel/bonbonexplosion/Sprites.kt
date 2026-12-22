package de.krichel.bonbonexplosion

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

/**
 * Vorgerenderte Bonbon-Bilder. Jede Farbe hat eine eigene Form (auch ohne Farbsehen unterscheidbar):
 * 0 Herz, 1 Kugel, 2 Stern, 3 Würfel, 4 Tropfen, 5 Wickelbonbon.
 * Mit [gems] als Juwelen: 0 Herzschliff, 1 Brillant, 2 Dreieck, 3 Smaragdschliff, 4 Tropfen, 5 Sechseck.
 */
class Sprites(private val size: Int, private val gems: Boolean = false) {

    companion object {
        val BASE = intArrayOf(
            0xFFFF4D66.toInt(), 0xFFFF9C36.toInt(), 0xFFFFE03A.toInt(),
            0xFF45DE60.toInt(), 0xFF4A9BFF.toInt(), 0xFFB766FF.toInt()
        )
        val LIGHT = intArrayOf(
            0xFFFF9AA8.toInt(), 0xFFFFD08A.toInt(), 0xFFFFF4A0.toInt(),
            0xFFA6F5B0.toInt(), 0xFFA8D2FF.toInt(), 0xFFE2BAFF.toInt()
        )
        val DARK = intArrayOf(
            0xFFC41F40.toInt(), 0xFFDB7000.toInt(), 0xFFE0B000.toInt(),
            0xFF22A038.toInt(), 0xFF2262DC.toInt(), 0xFF7B2FD0.toInt()
        )
        const val NUM_COLORS = 6
    }

    private val candies = Array(NUM_COLORS) { arrayOfNulls<Bitmap>(5) }
    val cake: Bitmap = if (gems) renderDiamond() else renderCake()
    val aura: Bitmap = renderAura()
    private val blockWeak: Bitmap by lazy { renderBlock(false) }
    private val blockStrong: Bitmap by lazy { renderBlock(true) }

    /** Hindernis-Sprite: Block (schwach/stark). */
    fun obstacle(cd: Candy): Bitmap = when {
        cd.locked > 0 -> blockStrong
        else -> blockWeak
    }

    private fun renderBlock(strong: Boolean): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val R = size * 0.42f
        cv.translate(size / 2f, size / 2f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0x66000000; p.maskFilter = BlurMaskFilter(R * 0.14f, BlurMaskFilter.Blur.NORMAL)
        cv.drawRoundRect(RectF(-R * 0.9f, -R * 0.78f, R * 0.9f, R * 1.0f), R * 0.22f, R * 0.22f, p)
        p.maskFilter = null
        val body = RectF(-R * 0.92f, -R * 0.92f, R * 0.92f, R * 0.92f)
        val c0 = if (strong) 0xFFB08D57.toInt() else 0xFFCFD8DC.toInt()
        val c1 = if (strong) 0xFF7A5A2E.toInt() else 0xFF78909C.toInt()
        val c2 = if (strong) 0xFF3E2A12.toInt() else 0xFF37474F.toInt()
        p.shader = RadialGradient(-R * 0.35f, -R * 0.4f, R * 1.9f, intArrayOf(c0, c1, c2), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        cv.drawRoundRect(body, R * 0.22f, R * 0.22f, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = R * 0.08f
        p.color = c2
        cv.drawRoundRect(body, R * 0.22f, R * 0.22f, p)
        // Ziegelfugen
        p.strokeWidth = R * 0.06f
        p.color = (c2 and 0x00FFFFFF) or 0x99000000.toInt()
        cv.drawLine(-R * 0.9f, 0f, R * 0.9f, 0f, p)
        cv.drawLine(-R * 0.25f, -R * 0.9f, -R * 0.25f, 0f, p)
        cv.drawLine(R * 0.3f, 0f, R * 0.3f, R * 0.9f, p)
        if (strong) {
            // goldener Rahmen und Nieten
            p.strokeWidth = R * 0.1f
            p.color = 0xFFFFD54F.toInt()
            cv.drawRoundRect(RectF(-R * 0.8f, -R * 0.8f, R * 0.8f, R * 0.8f), R * 0.16f, R * 0.16f, p)
            p.style = Paint.Style.FILL
            for (sx in floatArrayOf(-0.62f, 0.62f)) for (sy in floatArrayOf(-0.62f, 0.62f)) cv.drawCircle(sx * R, sy * R, R * 0.07f, p)
        } else {
            // Riss
            p.strokeWidth = R * 0.07f
            p.color = 0xCC263238.toInt()
            p.strokeCap = Paint.Cap.ROUND
            val crack = Path()
            crack.moveTo(R * 0.1f, -R * 0.88f); crack.lineTo(-R * 0.05f, -R * 0.5f); crack.lineTo(R * 0.15f, -R * 0.3f); crack.lineTo(R * 0.0f, R * 0.0f)
            cv.drawPath(crack, p)
        }
        p.style = Paint.Style.FILL
        p.color = 0x55FFFFFF
        cv.drawRoundRect(RectF(-R * 0.8f, -R * 0.8f, R * 0.1f, -R * 0.62f), R * 0.1f, R * 0.1f, p)
        return bmp
    }


    fun get(color: Int, kind: Kind): Bitmap {
        if (kind == Kind.CAKE || color < 0) return cake
        val k = when (kind) {
            Kind.NORMAL -> 0
            Kind.STRIPE_H -> 1
            Kind.STRIPE_V -> 2
            Kind.FISH -> 4
            else -> 3
        }
        val col = color.coerceIn(0, NUM_COLORS - 1)
        return candies[col][k] ?: renderCandy(col, kind).also { candies[col][k] = it }
    }

    private fun path(shape: Int, R: Float): Path {
        val p = Path()
        fun cub(x1: Float, y1: Float, x2: Float, y2: Float, x3: Float, y3: Float) =
            p.cubicTo(x1 * R, y1 * R, x2 * R, y2 * R, x3 * R, y3 * R)
        when (shape) {
            0 -> { // Herz
                p.moveTo(0f, 0.95f * R)
                cub(-0.35f, 0.65f, -1.05f, 0.25f, -1.0f, -0.25f)
                cub(-0.97f, -0.7f, -0.35f, -1.0f, 0f, -0.4f)
                cub(0.35f, -1.0f, 0.97f, -0.7f, 1.0f, -0.25f)
                cub(1.05f, 0.25f, 0.35f, 0.65f, 0f, 0.95f)
                p.close()
            }
            1 -> p.addCircle(0f, 0f, 0.93f * R, Path.Direction.CW) // Kugel
            2 -> { // Stern
                val outer = 1.05f * R
                val inner = 0.52f * R
                for (i in 0 until 10) {
                    val a = Math.toRadians((-90 + i * 36).toDouble())
                    val rad = if (i % 2 == 0) outer else inner
                    val x = (cos(a) * rad).toFloat()
                    val y = (sin(a) * rad).toFloat() + 0.06f * R
                    if (i == 0) p.moveTo(x, y) else p.lineTo(x, y)
                }
                p.close()
            }
            3 -> p.addRoundRect(RectF(-0.82f * R, -0.82f * R, 0.82f * R, 0.82f * R), 0.3f * R, 0.3f * R, Path.Direction.CW) // Würfel
            4 -> { // Tropfen
                p.moveTo(0f, -1.0f * R)
                cub(0.3f, -0.55f, 0.9f, -0.1f, 0.9f, 0.3f)
                cub(0.9f, 0.8f, 0.45f, 1.0f, 0f, 1.0f)
                cub(-0.45f, 1.0f, -0.9f, 0.8f, -0.9f, 0.3f)
                cub(-0.9f, -0.1f, -0.3f, -0.55f, 0f, -1.0f)
                p.close()
            }
            else -> { // Wickelbonbon
                p.addCircle(0f, 0f, 0.6f * R, Path.Direction.CW)
                p.moveTo(-0.5f * R, 0f); p.lineTo(-1.05f * R, -0.55f * R); p.lineTo(-1.05f * R, 0.55f * R); p.close()
                p.moveTo(0.5f * R, 0f); p.lineTo(1.05f * R, -0.55f * R); p.lineTo(1.05f * R, 0.55f * R); p.close()
            }
        }
        return p
    }

    private fun renderCandy(color: Int, kind: Kind): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val R = size * 0.42f
        cv.translate(size / 2f, size / 2f)
        val cut = if (gems) gemOutline(color, R) else null
        val shape = if (cut != null) polygon(cut) else path(color, R)
        val round = CornerPathEffect(if (gems) R * 0.04f else R * 0.2f)

        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = if (gems) (BASE[color] and 0x00FFFFFF) or 0x55000000 else 0x66000000
            pathEffect = round
            maskFilter = BlurMaskFilter(R * 0.14f, BlurMaskFilter.Blur.NORMAL)
        }
        cv.save(); cv.translate(0f, R * 0.12f); cv.drawPath(shape, shadow); cv.restore()

        val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            pathEffect = round
            shader = RadialGradient(
                -R * 0.35f, -R * 0.4f, R * 1.7f,
                intArrayOf(LIGHT[color], BASE[color], DARK[color]),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
            )
        }
        if (cut == null) cv.drawPath(shape, fill)
        if (cut != null) {
            // schwacher Grund: die Steine bleiben durchscheinend, der dunkle Hintergrund schimmert durch
            val under = Paint(Paint.ANTI_ALIAS_FLAG)
            under.color = withAlpha(mix(gemBase(color), LIGHT[color], 0.3f), 0x1C)
            cv.drawPath(shape, under)
            drawGem(cv, color, cut, R)
        }

        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = R * 0.07f
            this.color = if (gems) withAlpha(mix(gemBase(color), LIGHT[color], 0.35f), 0xB0) else DARK[color]
            if (gems) strokeWidth = R * 0.035f
            pathEffect = round
        }
        cv.drawPath(shape, stroke)

        val outline = Path()
        fill.getFillPath(shape, outline)
        cv.save()
        cv.clipPath(outline)

        val white = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = 0xFFFFFFFF.toInt() }
        when (kind) {
            Kind.STRIPE_H -> {
                white.alpha = 175
                for (y in floatArrayOf(-0.5f, -0.08f, 0.34f)) cv.drawRect(-R * 1.2f, (y - 0.075f) * R, R * 1.2f, (y + 0.075f) * R, white)
            }
            Kind.STRIPE_V -> {
                white.alpha = 175
                for (x in floatArrayOf(-0.5f, -0.08f, 0.34f)) cv.drawRect((x - 0.075f) * R, -R * 1.2f, (x + 0.075f) * R, R * 1.2f, white)
            }
            else -> {}
        }
        // Glanzlicht
        if (gems) {
            drawSheen(cv, R)
            // Glanzpunkt je nach Form an anderer Stelle
            val gx = floatArrayOf(-0.5f, -0.34f, -0.12f, -0.3f, -0.22f, 0.22f)[color]
            val gy = floatArrayOf(-0.5f, -0.36f, -0.45f, -0.55f, -0.2f, -0.38f)[color]
            drawGlint(cv, gx * R, gy * R, R * 0.3f)
            drawGlint(cv, R * 0.28f, R * 0.38f, R * 0.11f)
        } else {
            white.alpha = 175
            cv.save()
            cv.rotate(-35f, -R * 0.38f, -R * 0.42f)
            cv.drawOval(RectF(-R * 0.68f, -R * 0.58f, -R * 0.08f, -R * 0.26f), white)
            cv.restore()
            white.alpha = 120
            cv.drawCircle(-R * 0.05f, -R * 0.62f, R * 0.06f, white)
        }
        cv.restore()

        if (kind == Kind.FISH) {
            // 2x2-Block als Erkennungszeichen: weißer Rahmen und vier Punkte
            val w = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE; strokeWidth = R * 0.1f; this.color = 0xFFFFFFFF.toInt(); strokeCap = Paint.Cap.ROUND
            }
            cv.drawRoundRect(RectF(-R * 0.5f, -R * 0.5f, R * 0.5f, R * 0.5f), R * 0.14f, R * 0.14f, w)
            w.style = Paint.Style.FILL
            for (sx in floatArrayOf(-0.25f, 0.25f)) for (sy in floatArrayOf(-0.25f, 0.25f)) cv.drawCircle(sx * R, sy * R, R * 0.12f, w)
        }
        if (kind == Kind.BOMB) {
            val gold = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = R * 0.13f
                this.color = 0xFFFFE066.toInt()
                pathEffect = round
            }
            cv.drawPath(shape, gold)
            // Funkelstern in der Mitte
            val star = Path()
            val o = R * 0.5f
            val i = R * 0.13f
            for (k in 0 until 8) {
                val a = Math.toRadians((-90 + k * 45).toDouble())
                val rad = if (k % 2 == 0) o else i
                val x = (cos(a) * rad).toFloat()
                val y = (sin(a) * rad).toFloat()
                if (k == 0) star.moveTo(x, y) else star.lineTo(x, y)
            }
            star.close()
            white.alpha = 245
            cv.drawPath(star, white)
        }
        return bmp
    }

    /** Umriss des Schliffs als Punktfolge – im Uhrzeigersinn. */
    private fun gemOutline(color: Int, R: Float): List<Pair<Float, Float>> {
        fun pts(vararg v: Float) = (v.indices step 2).map { v[it] * R to v[it + 1] * R }
        return when (color) {
            0 -> pts(0f, -0.48f, 0.28f, -0.82f, 0.62f, -0.92f, 0.92f, -0.7f, 1.04f, -0.3f, 0.9f, 0.14f, 0.5f, 0.56f, 0f, 1.02f, -0.5f, 0.56f, -0.9f, 0.14f, -1.04f, -0.3f, -0.92f, -0.7f, -0.62f, -0.92f, -0.28f, -0.82f)   // Herz
            1 -> (0 until 16).map { val a = Math.toRadians(-90 + it * 22.5); (cos(a) * 0.94 * R).toFloat() to (sin(a) * 0.94 * R).toFloat() }   // Brillant
            2 -> pts(0f, -1.04f, 0.3f, -0.62f, 1.08f, 0.7f, 0.8f, 0.88f, -0.8f, 0.88f, -1.08f, 0.7f, -0.3f, -0.62f)   // Dreieck
            3 -> pts(-0.38f, -1.0f, 0.38f, -1.0f, 0.68f, -0.72f, 0.68f, 0.72f, 0.38f, 1.0f, -0.38f, 1.0f, -0.68f, 0.72f, -0.68f, -0.72f)   // schmaler Smaragd
            4 -> pts(0f, -1.1f, 0.34f, -0.6f, 0.68f, -0.1f, 0.78f, 0.38f, 0.62f, 0.76f, 0.3f, 0.98f, 0f, 1.04f, -0.3f, 0.98f, -0.62f, 0.76f, -0.78f, 0.38f, -0.68f, -0.1f, -0.34f, -0.6f)   // Tropfen
            else -> {   // Marquise, schräg
                val c = 0.70710677f
                pts(0f, -1.22f, 0.38f, -0.86f, 0.62f, -0.42f, 0.72f, 0f, 0.62f, 0.42f, 0.38f, 0.86f, 0f, 1.22f, -0.38f, 0.86f, -0.62f, 0.42f, -0.72f, 0f, -0.62f, -0.42f, -0.38f, -0.86f).map { (x, y) -> (x - y) * c to (x + y) * c }
            }
        }
    }

    private fun gemBase(c: Int) = if (c == 2) 0xFFFFE83A.toInt() else BASE[c]
    private fun gemDark(c: Int) = if (c == 2) 0xFFF0B400.toInt() else DARK[c]

    /** Jede Farbe hat ihren eigenen, durchscheinenden Facettenschliff. */
    private val GEM_OPACITY = 0.72f

    private fun drawGem(cv: Canvas, c: Int, P: List<Pair<Float, Float>>, R: Float) {
        val n = P.size
        val base = gemBase(c)
        val dark = gemDark(c)
        val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = size * 0.006f; color = 0x2AFFFFFF }
        fun lit(q: List<Pair<Float, Float>>): Float {
            var mx = 0f; var my = 0f
            for ((x, y) in q) { mx += x / q.size; my += y / q.size }
            val len = kotlin.math.sqrt(mx * mx + my * my).coerceAtLeast(1f)
            return -(mx * 0.6f + my * 0.8f) / len
        }
        fun facet(q: List<Pair<Float, Float>>, shade: Float, alpha: Int) {
            val sh = shade.coerceIn(-1f, 1f)
            val rgb = if (sh >= 0f) mix(base, LIGHT[c], sh) else mix(base, dark, -sh)
            // Deckkraft aller Facetten: kleiner = durchsichtiger
            fill.color = withAlpha(rgb, ((if (c == 2) min(255, alpha + 0x30) else alpha) * GEM_OPACITY).toInt())
            val path = polygon(q)
            cv.drawPath(path, fill)
            cv.drawPath(path, edge)
        }
        fun scaled(q: Pair<Float, Float>, k: Float, ox: Float = 0f, oy: Float = 0f) =
            ox + (q.first - ox) * k to oy + (q.second - oy) * k
        fun table(q: List<Pair<Float, Float>>, mid: Int = 0x60, end: Int = 0xC8) {
            val path = polygon(q)
            val g = Paint(Paint.ANTI_ALIAS_FLAG)
            g.shader = LinearGradient(
                -R * 0.4f, -R * 0.4f, R * 0.45f, R * 0.45f,
                intArrayOf(withAlpha(mix(base, dark, 0.45f), (0xA0 * GEM_OPACITY).toInt()), withAlpha(base, (mid * GEM_OPACITY).toInt()), withAlpha(LIGHT[c], (end * GEM_OPACITY).toInt())),
                floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP
            )
            cv.drawPath(path, g)
            edge.color = 0x38FFFFFF
            cv.drawPath(path, edge)
            edge.color = 0x2AFFFFFF
        }
        val mid = 0f to 0f
        when (c) {
            3 -> {   // Treppenschliff
                val rings = floatArrayOf(1f, 0.76f, 0.54f, 0.32f)
                for (r in 0 until 3) for (i in 0 until n) {
                    val j = (i + 1) % n
                    val q = listOf(scaled(P[i], rings[r]), scaled(P[j], rings[r]), scaled(P[j], rings[r + 1]), scaled(P[i], rings[r + 1]))
                    val sh = lit(q) * (if (r % 2 == 0) 1f else -0.8f) + (if (r == 1) 0.15f else -0.1f)
                    facet(q, sh, intArrayOf(0xB0, 0x80, 0x98)[r])
                }
                table(P.map { scaled(it, rings[3]) }, 0x50, 0xE0)
            }
            1 -> {   // Brillant: Sternfacetten
                val T = (0 until n step 2).map { scaled(P[it], 0.55f) }
                val m = T.size
                for (j in 0 until m) {
                    val a = P[2 * j]; val b = P[2 * j + 1]; val d = P[(2 * j + 2) % n]
                    val t0 = T[j]; val t1 = T[(j + 1) % m]
                    listOf(t0, a, b).let { facet(it, lit(it) + 0.55f, 0xB8) }
                    listOf(t0, b, t1).let { facet(it, lit(it) - 0.45f, 0x78) }
                    listOf(t1, b, d).let { facet(it, lit(it) + 0.15f, 0xA0) }
                }
                table(T)
                for (j in 0 until m) facet(listOf(mid, T[j], T[(j + 1) % m]), if (j % 2 == 0) 0.7f else -0.5f, 0x50)
            }
            0, 2, 4 -> {   // Fächerschliff
                val oy = when (c) { 0 -> -0.08f * R; 2 -> 0.2f * R; else -> 0.3f * R }
                val T = P.map { scaled(it, 0.42f, 0f, oy) }
                for (i in 0 until n) {
                    val j = (i + 1) % n
                    val even = i % 2 == 0
                    listOf(P[i], P[j], T[i]).let { facet(it, lit(it) + (if (even) 0.5f else -0.4f), if (even) 0xB0 else 0x80) }
                    listOf(P[j], T[j], T[i]).let { facet(it, lit(it) - (if (even) 0.3f else -0.45f), if (even) 0x78 else 0xA8) }
                }
                table(T)
                for (i in 0 until n step 2) facet(listOf(0f to oy, T[i], T[(i + 1) % n]), 0.6f, 0x50)
            }
            else -> {   // Marquise mit Mittelgrat
                val T = P.map { scaled(it, 0.5f) }
                for (i in 0 until n) {
                    val j = (i + 1) % n
                    val q = listOf(P[i], P[j], T[j], T[i])
                    facet(q, lit(q) + (if (i % 2 == 0) 0.5f else -0.45f), if (i % 2 == 0) 0xA8 else 0x80)
                }
                for (i in 0 until n) {
                    val sh = (if (i < 6) -0.35f else 0.65f) + (if (i % 3 == 0) 0.25f else -0.15f)
                    facet(listOf(mid, T[i], T[(i + 1) % n]), sh, 0x90)
                }
                edge.color = 0x8CFFFFFF.toInt(); edge.strokeWidth = size * 0.012f
                cv.drawLine(T[0].first, T[0].second, T[6].first, T[6].second, edge)
            }
        }
    }

    private fun polygon(pts: List<Pair<Float, Float>>): Path {
        val p = Path()
        pts.forEachIndexed { i, (x, y) -> if (i == 0) p.moveTo(x, y) else p.lineTo(x, y) }
        p.close()
        return p
    }

    /** Facetten: je Kante ein Trapez zur inneren Tafel, hell oben links, dunkel unten rechts. */
    private fun drawFacets(cv: Canvas, pts: List<Pair<Float, Float>>, base: IntArray, light: IntArray, dark: IntArray) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        val k = 0.52f
        val n = pts.size
        val edge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = size * 0.012f; color = 0x40FFFFFF }
        for (i in 0 until n) {
            val (x0, y0) = pts[i]
            val (x1, y1) = pts[(i + 1) % n]
            val mx = (x0 + x1) / 2f
            val my = (y0 + y1) / 2f
            val len = kotlin.math.sqrt(mx * mx + my * my).coerceAtLeast(1f)
            val lit = -(mx * 0.6f + my * 0.8f) / len   // -1 (abgewandt) … 1 (zum Licht)
            // abwechselnd heller/dunkler: so wirkt der Stein gläsern statt wie Plastik
            val shade = (lit + if (i % 2 == 0) 0.45f else -0.45f).coerceIn(-1f, 1f)
            val rgb = if (shade >= 0f) mix(base[i], light[i], shade) else mix(base[i], dark[i], -shade)
            p.color = withAlpha(rgb, if (shade > 0.5f) 0xE6 else 0xB8)   // durchscheinend
            val facet = polygon(listOf(x0 to y0, x1 to y1, x1 * k to y1 * k, x0 * k to y0 * k))
            cv.drawPath(facet, p)
            cv.drawPath(facet, edge)
        }
        val table = polygon(pts.map { it.first * k to it.second * k })
        p.color = 0xFFFFFFFF.toInt()
        // Tafel: oben dunkel-klar, unten hell – das durchfallende Licht sammelt sich gegenüber
        p.shader = LinearGradient(-size * 0.18f, -size * 0.18f, size * 0.18f, size * 0.18f, withAlpha(mix(base[0], dark[0], 0.35f), 0xB0), withAlpha(light[0], 0xD8), Shader.TileMode.CLAMP)
        cv.drawPath(table, p)
        cv.drawPath(table, edge)
    }

    private fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a shl 24)

    /** Schräger Lichtreflex über der oberen Hälfte. */
    private fun drawSheen(cv: Canvas, R: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(-R, -R, R * 0.2f, R * 0.2f, 0x66FFFFFF, 0x00FFFFFF, Shader.TileMode.CLAMP)
        cv.drawPath(polygon(listOf(-1.2f * R to -1.2f * R, 0.9f * R to -1.2f * R, -1.2f * R to 0.9f * R)), p)
    }

    private fun mix(a: Int, b: Int, t: Float): Int {
        fun ch(shift: Int) = ((a shr shift and 0xFF) + ((b shr shift and 0xFF) - (a shr shift and 0xFF)) * t).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ch(16) shl 16) or (ch(8) shl 8) or ch(0)
    }

    private fun drawGlint(cv: Canvas, x: Float, y: Float, r: Float) {
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xEEFFFFFF.toInt() }
        val s = r * 0.14f
        cv.drawPath(polygon(listOf(x to y - r, x + s to y - s, x + r to y, x + s to y + s, x to y + r, x - s to y + s, x - r to y, x - s to y - s)), p)
    }

    /** Juwelen-Ersatz für die Torte: ein Diamant, der in allen Farben funkelt. */
    private fun renderDiamond(): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val R = size * 0.45f
        cv.translate(size / 2f, size / 2f)
        val cut = (0 until 12).map { val a = Math.toRadians((-90 + it * 30).toDouble()); (cos(a) * R).toFloat() to (sin(a) * R).toFloat() }
        val white = 0xFFF4FBFF.toInt()
        val tint = IntArray(12) { mix(white, BASE[it % NUM_COLORS], 0.55f) }
        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x66000000; maskFilter = BlurMaskFilter(R * 0.14f, BlurMaskFilter.Blur.NORMAL) }
        cv.drawCircle(0f, R * 0.1f, R * 0.96f, shadow)
        drawFacets(cv, cut, tint, IntArray(12) { white }, IntArray(12) { BASE[it % NUM_COLORS] })
        drawGlint(cv, -R * 0.25f, -R * 0.25f, R * 0.5f)
        drawGlint(cv, R * 0.45f, R * 0.35f, R * 0.22f)
        return bmp
    }

    private fun renderCake(): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val R = size * 0.44f
        cv.translate(size / 2f, size / 2f)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Schatten + Teller
        p.color = 0x66000000; p.maskFilter = BlurMaskFilter(R * 0.14f, BlurMaskFilter.Blur.NORMAL)
        cv.drawOval(RectF(-R * 0.95f, R * 0.5f, R * 0.95f, R * 0.88f), p)
        p.maskFilter = null
        p.color = 0xFFEDE7F6.toInt()
        cv.drawOval(RectF(-R * 0.98f, R * 0.46f, R * 0.98f, R * 0.8f), p)

        // unterer Boden (Schokolade)
        p.shader = RadialGradient(-R * 0.3f, 0f, R * 1.5f, intArrayOf(0xFFA0522D.toInt(), 0xFF6B3A1E.toInt()), null, Shader.TileMode.CLAMP)
        cv.drawRoundRect(RectF(-R * 0.82f, R * 0.02f, R * 0.82f, R * 0.64f), R * 0.16f, R * 0.16f, p)
        // obere Schicht (rosa)
        p.shader = RadialGradient(-R * 0.3f, -R * 0.4f, R * 1.4f, intArrayOf(0xFFFFB3D0.toInt(), 0xFFFF5C95.toInt()), null, Shader.TileMode.CLAMP)
        cv.drawRoundRect(RectF(-R * 0.64f, -R * 0.4f, R * 0.64f, R * 0.12f), R * 0.14f, R * 0.14f, p)
        p.shader = null
        // Cremestreifen dazwischen
        p.color = 0xFFFFF8E1.toInt()
        cv.drawRoundRect(RectF(-R * 0.82f, -R * 0.0f, R * 0.82f, R * 0.12f), R * 0.06f, R * 0.06f, p)
        // Zuckerguss oben mit Tropfen
        p.color = 0xFFFFFFFF.toInt()
        cv.drawRoundRect(RectF(-R * 0.68f, -R * 0.5f, R * 0.68f, -R * 0.26f), R * 0.12f, R * 0.12f, p)
        for (x in floatArrayOf(-0.5f, -0.18f, 0.2f, 0.52f)) cv.drawOval(RectF((x - 0.1f) * R, -R * 0.42f, (x + 0.1f) * R, -R * 0.14f), p)
        // Streusel
        val sprinkle = intArrayOf(0xFFFFD21F.toInt(), 0xFF2E86FF.toInt(), 0xFF33C94B.toInt(), 0xFFA24DF0.toInt())
        p.strokeWidth = R * 0.07f; p.strokeCap = Paint.Cap.ROUND; p.style = Paint.Style.STROKE
        var n = 0
        for (x in floatArrayOf(-0.5f, -0.25f, 0.0f, 0.25f, 0.5f)) {
            p.color = sprinkle[n++ % sprinkle.size]
            cv.drawLine(x * R, -R * 0.06f, (x + 0.07f) * R, -R * 0.02f, p)
        }
        p.style = Paint.Style.FILL
        // Kirsche
        p.color = 0xFF9E1230.toInt(); p.strokeWidth = R * 0.05f; p.style = Paint.Style.STROKE
        cv.drawLine(0f, -R * 0.78f, R * 0.14f, -R * 0.98f, p)
        p.style = Paint.Style.FILL
        p.shader = RadialGradient(-R * 0.06f, -R * 0.74f, R * 0.3f, intArrayOf(0xFFFF8A9A.toInt(), 0xFFE8344E.toInt(), 0xFF9E1230.toInt()), floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        cv.drawCircle(0f, -R * 0.64f, R * 0.22f, p)
        p.shader = null
        p.color = 0xCCFFFFFF.toInt()
        cv.drawCircle(-R * 0.08f, -R * 0.72f, R * 0.06f, p)
        return bmp
    }

    private fun renderAura(): Bitmap {
        val s = size * 2
        val bmp = Bitmap.createBitmap(s, s, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = RadialGradient(
            s / 2f, s / 2f, s / 2f,
            intArrayOf(0xCCFFF3B0.toInt(), 0x66FFD54F.toInt(), 0x00FFD54F),
            floatArrayOf(0.3f, 0.65f, 1f), Shader.TileMode.CLAMP
        )
        cv.drawCircle(s / 2f, s / 2f, s / 2f, p)
        return bmp
    }
}
