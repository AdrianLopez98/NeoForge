package forge.neo.android.engine

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.vector.PathParser
import forge.neo.android.ui.IconosDeMana
import forge.neo.card.ManaSymbols
import forge.neo.card.TypeIcons
import forge.neo.custom.CardFrame
import forge.neo.custom.CustomCard

/**
 * LOS OTROS MARCOS DE UNA CARTA CREADA (decision 948; hugorocha8618, Discord, 31-12-2026).
 * Donde va cada cosa y como se parte el texto es del jar (`CardFrame`), el mismo dibujo que
 * en el PC; aqui solo el pincel.  Sale un mapa de bits de la carta entera, que a partir de
 * ahi es como el escaneo de cualquier otra.  Se puede llamar desde cualquier hilo.
 */
object PintorDeMarco {

    /** Si esa carta va con uno de estos marcos (y no con el dibujo de siempre, ni es una foto de la carta entera). */
    fun lleva(c: CustomCard, hayFoto: Boolean, hayMarco: Boolean): Boolean =
        !(c.wholePicture && hayFoto) && !CardFrame.isStandard(CardFrame.drawable(c, hayMarco))

    fun pixeles(marco: Bitmap): CardFrame.Pixels {
        val todos = IntArray(marco.width * marco.height)
        marco.getPixels(todos, 0, marco.width, 0, 0, marco.width, marco.height)
        return CardFrame.Pixels { x, y -> todos[y.coerceIn(0, marco.height - 1) * marco.width + x.coerceIn(0, marco.width - 1)] }
    }

    /** Un marco elegido, al tamanyo de la carta: uno a 4K por carta llenaria la memoria. */
    fun aMedida(b: Bitmap): Bitmap = Bitmap.createScaledBitmap(b, CardFrame.W, CardFrame.H, true).let {
        if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false)
    }

    fun pintar(c: CustomCard, foto: Bitmap?, marco: Bitmap?, config: Bitmap.Config): Bitmap {
        val salida = Bitmap.createBitmap(CardFrame.W, CardFrame.H, config)
        CardFrame.paint(CardFrame.drawable(c, marco != null), Pincel(Canvas(salida), foto, marco))
        return salida
    }

    private class Pincel(val lienzo: Canvas, val foto: Bitmap?, val marco: Bitmap?) : CardFrame.Brush {
        private val relleno = Paint(Paint.ANTI_ALIAS_FLAG or Paint.DITHER_FLAG)
        private val trazo = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val letra = Paint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG)
        private val imagen = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        private val puntos by lazy { marco?.let { pixeles(it) } }

        private fun caja(x: Double, y: Double, w: Double, h: Double) =
            RectF(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat())

        override fun clip(x: Double, y: Double, w: Double, h: Double, radius: Double) {
            lienzo.clipPath(Path().apply { addRoundRect(caja(x, y, w, h), radius.toFloat(), radius.toFloat(), Path.Direction.CW) })
        }

        override fun fill(x: Double, y: Double, w: Double, h: Double, radius: Double, from: Int, to: Int, sideways: Boolean) {
            relleno.color = from
            relleno.shader = if (from == to) null else LinearGradient(x.toFloat(), y.toFloat(),
                (if (sideways) x + w else x).toFloat(), (if (sideways) y else y + h).toFloat(), from, to, Shader.TileMode.CLAMP)
            if (relleno.shader != null) relleno.alpha = 255
            if (radius == 0.0) lienzo.drawRect(caja(x, y, w, h), relleno)
            else lienzo.drawRoundRect(caja(x, y, w, h), radius.toFloat(), radius.toFloat(), relleno)
        }

        override fun outline(x: Double, y: Double, w: Double, h: Double, radius: Double, thick: Double, argb: Int) {
            trazo.color = argb
            trazo.strokeWidth = thick.toFloat()
            lienzo.drawRoundRect(caja(x, y, w, h), radius.toFloat(), radius.toFloat(), trazo)
        }

        private fun con(size: Double, bold: Boolean): Paint {
            letra.textSize = size.toFloat()
            letra.typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            return letra
        }

        override fun width(text: String, size: Double, bold: Boolean): Double = con(size, bold).measureText(text).toDouble()

        override fun text(text: String, x: Double, baseline: Double, size: Double, bold: Boolean, argb: Int) {
            con(size, bold).color = argb
            lienzo.drawText(text, x.toFloat(), baseline.toFloat(), letra)
        }

        override fun symbol(cell: ManaSymbols.Cell, x: Double, y: Double, size: Double) {
            val b = IconosDeMana.de(cell)?.asAndroidBitmap() ?: return
            lienzo.drawBitmap(b, null, caja(x, y, size, size), imagen)
        }

        override fun icon(svg: String, cx: Double, cy: Double, size: Double, argb: Int) {
            val camino = runCatching { PathParser().parsePathString(svg).toPath().asAndroidPath() }.getOrNull() ?: return
            relleno.shader = null
            relleno.color = argb
            val k = (size / TypeIcons.BOX).toFloat()
            lienzo.save()
            lienzo.translate((cx - size / 2).toFloat(), (cy - size / 2).toFloat())
            lienzo.scale(k, k)
            lienzo.drawPath(camino, relleno)
            lienzo.restore()
        }

        override fun picture(): DoubleArray? = foto?.let { doubleArrayOf(it.width.toDouble(), it.height.toDouble()) }

        override fun picture(from: DoubleArray, to: DoubleArray) {
            val f = foto ?: return
            val x = from[0].toInt().coerceIn(0, f.width - 1)
            val y = from[1].toInt().coerceIn(0, f.height - 1)
            val trozo = Rect(x, y, x + Math.round(from[2]).toInt().coerceIn(1, f.width - x), y + Math.round(from[3]).toInt().coerceIn(1, f.height - y))
            lienzo.drawBitmap(f, trozo, caja(to[0], to[1], to[2], to[3]), imagen)
        }

        override fun frame() {
            marco?.let { lienzo.drawBitmap(it, null, caja(0.0, 0.0, CardFrame.W.toDouble(), CardFrame.H.toDouble()), imagen) }
        }

        override fun pixels(): CardFrame.Pixels? = puntos
    }
}
