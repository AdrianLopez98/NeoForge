package forge.neo.android.ui

import android.content.res.AssetManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import forge.neo.fx.Relief

/**
 * EL ICONO DE CADA TIPO DE NODO del mapa de Ascenso (decision 844).
 *
 * Es el mismo dibujo del escritorio (`forge.neo.fx.MapNodes`), que llega hecho en
 * `assets/nodes/<tipo>.webp` (`tools/dibujos-android.py`): asi los dos mapas son
 * el mismo sitio y no hay dos juegos de iconos que se separen con el tiempo.
 * Antes eran figuras planas de una tinta, repetidas aqui a mano.
 *
 * Que hay en el nodo lo dice la SILUETA (son distintas en negro); si puedes ir, el
 * color: el que esta a tu alcance lleva los suyos, el que aun no, apagados, y el
 * que ya pasaste, del color del papel.
 */
internal object IconosDeNodo {

    enum class Estado { ABIERTO, LEJOS, HECHO }

    private val hechos = mutableStateMapOf<String, Bitmap>()
    private val pedidos = HashSet<String>()
    internal val pincel = Paint(Paint.FILTER_BITMAP_FLAG)
    internal val caja = RectF()

    /** Null mientras se lee: al llegar, el mapa se vuelve a pintar solo. */
    fun de(assets: AssetManager, tipo: String, estado: Estado): Bitmap? {
        val clave = tipo + estado
        hechos[clave]?.let { return it }
        if (pedidos.add(clave)) Piezas.aparte({ leer(assets, tipo.lowercase(java.util.Locale.ROOT), estado) }) { b ->
            if (b != null) hechos[clave] = b
        }
        return null
    }

    private fun leer(assets: AssetManager, tipo: String, estado: Estado): Bitmap {
        val dibujo = runCatching { assets.open("nodes/$tipo.webp") }.getOrElse { assets.open("nodes/event.webp") }
            .use { BitmapFactory.decodeStream(it) }
        if (estado == Estado.ABIERTO) return dibujo.also { it.setHasMipMap(true) }
        val w = dibujo.width
        val h = dibujo.height
        val px = IntArray(w * h)
        dibujo.getPixels(px, 0, w, 0, 0, w, h)
        // Los mismos dos lavados que `AscentIcon` en el escritorio.
        val lavado = Relief.Baked(w, h, px).let {
            if (estado == Estado.HECHO) it.wash(0xFFB9A884.toInt(), 0.85) else it.wash(0xFFCDBFA2.toInt(), 0.45)
        }
        return Bitmap.createBitmap(lavado.argb, w, h, Bitmap.Config.ARGB_8888).also { it.setHasMipMap(true) }
    }
}

/** El icono de ese nodo, dentro de un cuadrado de `lado` x `lado` centrado en `centro`. */
internal fun DrawScope.dibujarIconoDeNodo(
    assets: AssetManager,
    tipo: String,
    centro: Offset,
    lado: Float,
    estado: IconosDeNodo.Estado,
) {
    val dibujo = IconosDeNodo.de(assets, tipo, estado) ?: return
    IconosDeNodo.caja.set(centro.x - lado / 2, centro.y - lado / 2, centro.x + lado / 2, centro.y + lado / 2)
    drawIntoCanvas { it.nativeCanvas.drawBitmap(dibujo, null, IconosDeNodo.caja, IconosDeNodo.pincel) }
}
