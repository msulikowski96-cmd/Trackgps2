package com.example.androidauto

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.util.LruCache
import androidx.car.app.model.CarColor
import androidx.car.app.model.CarIcon
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.drawable.IconCompat
import com.example.R
import com.example.ui.theme.AppColors
import com.example.ui.theme.DarkAppColors
import com.example.ui.theme.Navy750
import com.example.ui.theme.LightAppColors
import com.example.ui.theme.Mist

/**
 * Wygląd aplikacji w samochodzie: te same kolory, kroje pisma i ikony co na telefonie.
 *
 * Układ list, kafelków i przycisków narzuca Android Auto. Sami decydujemy o mapie i pulpicie
 * (rysowanych na powierzchni ekranu), obrazkach w wierszach oraz kolorach przycisków.
 */
object AutoDesign {

    fun colors(dark: Boolean): AppColors = if (dark) DarkAppColors else LightAppColors

    /** Kolor karty prowadzenia – ten sam granat co na ekranie głównym telefonu. */
    val panelColor: CarColor = LightAppColors.hero.toArgb().let { CarColor.createCustom(it, DarkAppColors.hero.toArgb()) }

    // --- Kroje pisma (jak w telefonie: Red Hat Display do liczb, Red Hat Text do tekstu) ---

    private var numbersFont: Typeface? = null
    private var textFont: Typeface? = null

    fun numbers(context: Context): Typeface =
        numbersFont ?: loadFont(context, R.font.redhat_display_bold).also { numbersFont = it }

    fun text(context: Context): Typeface =
        textFont ?: loadFont(context, R.font.redhat_text_semibold).also { textFont = it }

    private fun loadFont(context: Context, res: Int): Typeface = try {
        ResourcesCompat.getFont(context, res)
    } catch (_: Exception) {
        null
    } ?: Typeface.DEFAULT_BOLD

    // --- Ikony ---

    /** Ścieżka ikony Material w jej własnym układzie współrzędnych (zwykle 24×24). */
    private fun iconPath(icon: ImageVector): Path {
        val result = Path()
        fun collect(group: VectorGroup) {
            for (node in group) {
                when (node) {
                    is VectorPath -> result.addPath(PathParser().addPathNodes(node.pathData).toPath().asAndroidPath())
                    is VectorGroup -> collect(node)
                }
            }
        }
        collect(icon.root)
        return result
    }

    private val paths = HashMap<String, Path>()

    /** Rysuje ikonę wyśrodkowaną w punkcie ([cx], [cy]) o boku [size]. */
    fun drawIcon(canvas: Canvas, icon: ImageVector, cx: Float, cy: Float, size: Float, paint: Paint, rotation: Float = 0f) {
        val path = paths.getOrPut(icon.name) { iconPath(icon) }
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(rotation)
        val k = size / icon.viewportWidth
        canvas.scale(k, k)
        canvas.translate(-icon.viewportWidth / 2f, -icon.viewportHeight / 2f)
        canvas.drawPath(path, paint)
        canvas.restore()
    }

    private val iconCache = LruCache<String, CarIcon>(160)

    private fun cached(key: String, size: Int, draw: (Canvas, Paint) -> Unit): CarIcon {
        iconCache.get(key)?.let { return it }
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        draw(Canvas(bitmap), Paint(Paint.ANTI_ALIAS_FLAG))
        return CarIcon.Builder(IconCompat.createWithBitmap(bitmap)).build().also { iconCache.put(key, it) }
    }

    /** Biała ikona do paska akcji. */
    fun actionIcon(icon: ImageVector): CarIcon = cached("a:${icon.name}", ACTION_PX) { c, p ->
        p.color = android.graphics.Color.WHITE
        drawIcon(c, icon, ACTION_PX / 2f, ACTION_PX / 2f, ACTION_PX.toFloat(), p)
    }

    /** Ikona na zaokrąglonym kwadracie, jak `IconBadge` na telefonie. */
    fun badge(icon: ImageVector, tint: Color = Mist, background: Color = Navy750, size: Int = ROW_PX): CarIcon =
        cached("b:${icon.name}:${tint.toArgb()}:${background.toArgb()}:$size", size) { c, p ->
            p.color = background.toArgb()
            c.drawRoundRect(0f, 0f, size.toFloat(), size.toFloat(), size * 0.24f, size * 0.24f, p)
            p.color = tint.toArgb()
            drawIcon(c, icon, size / 2f, size / 2f, size * 0.56f, p)
        }

    /** Kółko punktu trasy z numerem albo ikoną (✓ / ✕), jak na liście punktów w telefonie. */
    fun stopBadge(context: Context, color: Color, number: Int? = null, icon: ImageVector? = null): CarIcon =
        cached("s:${color.toArgb()}:$number:${icon?.name}", ROW_PX) { c, p ->
            val mid = ROW_PX / 2f
            p.color = color.toArgb()
            c.drawCircle(mid, mid, mid * 0.92f, p)
            p.color = android.graphics.Color.WHITE
            if (icon != null) {
                drawIcon(c, icon, mid, mid, ROW_PX * 0.6f, p)
            } else if (number != null) {
                p.typeface = numbers(context)
                p.textAlign = Paint.Align.CENTER
                p.textSize = ROW_PX * if (number > 99) 0.38f else 0.5f
                c.drawText(number.toString(), mid, mid - (p.ascent() + p.descent()) / 2f, p)
            }
        }

    /** Strzałka kierunku do celu względem kierunku jazdy (co 15°, żeby nie tworzyć setek obrazków). */
    fun directionIcon(icon: ImageVector, relativeBearing: Float): CarIcon {
        val step = (Math.round((((relativeBearing % 360f) + 360f) % 360f) / 15f) * 15) % 360
        return cached("d:${icon.name}:$step", MANEUVER_PX) { c, p ->
            p.color = DarkAppColors.heroAccent.toArgb()
            drawIcon(c, icon, MANEUVER_PX / 2f, MANEUVER_PX / 2f, MANEUVER_PX * 0.86f, p, step.toFloat())
        }
    }

    // Małe bitmapy: host dostaje je przez IPC razem z całym szablonem.
    private const val ACTION_PX = 72
    private const val ROW_PX = 88
    const val TILE_PX = 128
    private const val MANEUVER_PX = 112
}
