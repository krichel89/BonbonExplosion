package de.krichel.bonbonexplosion

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.CornerPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import kotlin.math.cos
import kotlin.math.sin

/**
 * Vorgerenderte Bonbon-Bilder. Jede Farbe hat eine eigene Form (auch ohne Farbsehen unterscheidbar):
 * 0 Herz, 1 Kugel, 2 Stern, 3 Würfel, 4 Tropfen, 5 Wickelbonbon.
 */
class Sprites(private val size: Int) {

    companion object {
        val BASE = intArrayOf(
            0xFFE8344E.toInt(), 0xFFFF8A1F.toInt(), 0xFFFFD21F.toInt(),
            0xFF33C94B.toInt(), 0xFF2E86FF.toInt(), 0xFFA24DF0.toInt()
        )
        val LIGHT = intArrayOf(
            0xFFFF9AA8.toInt(), 0xFFFFD08A.toInt(), 0xFFFFF4A0.toInt(),
            0xFFA6F5B0.toInt(), 0xFFA8D2FF.toInt(), 0xFFE2BAFF.toInt()
        )
        val DARK = intArrayOf(
            0xFF9E1230.toInt(), 0xFFB85600.toInt(), 0xFFC79A00.toInt(),
            0xFF17802A.toInt(), 0xFF1245B8.toInt(), 0xFF5E1AA8.toInt()
        )
        const val NUM_COLORS = 6
    }

    private val candies = Array(NUM_COLORS) { arrayOfNulls<Bitmap>(5) }
    val cake: Bitmap = renderCake()
    val aura: Bitmap = renderAura()
    private val blockWeak: Bitmap by lazy { renderBlock(false) }
    private val blockStrong: Bitmap by lazy { renderBlock(true) }
    private val sauce: Bitmap by lazy { renderSauce() }

    /** Hindernis-Sprite: Block (schwach/stark) oder Soße. */
    fun obstacle(cd: Candy): Bitmap = when {
        cd.kind == Kind.SAUCE -> sauce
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

    private fun renderSauce(): Bitmap {
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val R = size * 0.42f
        cv.translate(size / 2f, size / 2f)
        val blob = Path()
        blob.moveTo(-0.85f * R, 0.1f * R)
        blob.cubicTo(-1.0f * R, -0.55f * R, -0.45f * R, -0.95f * R, 0.05f * R, -0.85f * R)
        blob.cubicTo(0.7f * R, -0.95f * R, 1.05f * R, -0.4f * R, 0.9f * R, 0.15f * R)
        blob.cubicTo(1.0f * R, 0.55f * R, 0.55f * R, 0.75f * R, 0.45f * R, 0.8f * R)
        blob.cubicTo(0.4f * R, 1.05f * R, 0.2f * R, 1.1f * R, 0.15f * R, 0.8f * R)   // Tropfen
        blob.cubicTo(-0.1f * R, 0.95f * R, -0.5f * R, 0.9f * R, -0.55f * R, 0.65f * R)
        blob.cubicTo(-0.95f * R, 0.6f * R, -0.8f * R, 0.3f * R, -0.85f * R, 0.1f * R)
        blob.close()
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.color = 0x66000000; p.maskFilter = BlurMaskFilter(R * 0.14f, BlurMaskFilter.Blur.NORMAL)
        cv.save(); cv.translate(0f, R * 0.12f); cv.drawPath(blob, p); cv.restore()
        p.maskFilter = null
        p.shader = RadialGradient(-R * 0.3f, -R * 0.4f, R * 1.7f, intArrayOf(0xFFB9784A.toInt(), 0xFF6D4228.toInt(), 0xFF2F1B10.toInt()), floatArrayOf(0f, 0.55f, 1f), Shader.TileMode.CLAMP)
        cv.drawPath(blob, p)
        p.shader = null
        p.style = Paint.Style.STROKE
        p.strokeWidth = R * 0.06f
        p.color = 0xFF241309.toInt()
        cv.drawPath(blob, p)
        p.style = Paint.Style.FILL
        p.color = 0x88FFFFFF.toInt()
        cv.drawOval(RectF(-R * 0.62f, -R * 0.62f, -R * 0.12f, -R * 0.3f), p)
        p.color = 0x55FFFFFF
        cv.drawCircle(R * 0.35f, -R * 0.45f, R * 0.07f, p)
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
        val shape = path(color, R)
        val round = CornerPathEffect(R * 0.2f)

        val shadow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = 0x66000000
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
        cv.drawPath(shape, fill)

        val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = R * 0.07f
            this.color = DARK[color]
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
        white.alpha = 175
        cv.save()
        cv.rotate(-35f, -R * 0.38f, -R * 0.42f)
        cv.drawOval(RectF(-R * 0.68f, -R * 0.58f, -R * 0.08f, -R * 0.26f), white)
        cv.restore()
        white.alpha = 120
        cv.drawCircle(-R * 0.05f, -R * 0.62f, R * 0.06f, white)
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
