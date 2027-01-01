package forge.neo.android.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

/**
 * LA FLECHA DEL BLOQUEO NO PASA POR ENCIMA DE OTRAS CARTAS (decision 214).
 *
 * Reportado en itch.io el 03-10-2026: la flecha azul de una Sea Serpent
 * parecia ir a un Dragon Whelp (que vuela) porque entraba de lado y recorria
 * la fila de atacantes por encima.
 */
class ParteVisibleTest {

    @Test
    fun suelta_se_queda_entera() {
        val r = Rect(0f, 0f, 100f, 140f)
        assertSame(r, parteVisible(r, listOf(r, Rect(200f, 0f, 300f, 140f))))
    }

    @Test
    fun la_de_la_derecha_la_tapa() {
        // Una ficha 1/1 y el dragon encima, a 30 px: solo se ven 30.
        val ficha = Rect(0f, 0f, 100f, 140f)
        val dragon = Rect(30f, 0f, 130f, 140f)
        assertEquals(Rect(0f, 0f, 30f, 140f), parteVisible(ficha, listOf(ficha, dragon)))
        // Y la de encima no la tapa la de debajo.
        assertSame(dragon, parteVisible(dragon, listOf(ficha, dragon)))
    }

    @Test
    fun manda_la_mas_cercana_y_otra_fila_no_cuenta() {
        val r = Rect(0f, 200f, 100f, 340f)
        val vecinas = listOf(
            r,
            Rect(60f, 200f, 160f, 340f),
            Rect(25f, 200f, 125f, 340f),
            // La serpiente, en la fila del rival: misma columna, otra altura.
            Rect(10f, 0f, 110f, 140f),
        )
        assertEquals(Rect(0f, 200f, 25f, 340f), parteVisible(r, vecinas))
    }

    @Test
    fun el_bloqueador_va_por_el_hueco_y_entra_de_frente() {
        // La captura: atacante arriba a la izquierda, serpiente abajo a la
        // derecha.  Antes la punta caia en el canto derecho de la atacante y
        // la linea recorria la fila.  Ahora todo el tramo va por el hueco.
        val goblin = Rect(320f, 290f, 430f, 440f)
        val serpiente = Rect(1000f, 460f, 1230f, 660f)
        val c = codo(serpiente, goblin)!!
        assertEquals(Offset(1115f, 460f), c[0])
        // La punta, en el centro de la atacante (decision 725) y no en su canto.
        assertEquals(Offset(375f, 365f), c[3])
        // Los dos puntos de control, en mitad del hueco: la curva no sale de el.
        assertEquals(450f, c[1].y, 0.01f)
        assertEquals(450f, c[2].y, 0.01f)
        assertEquals(375f, c[2].x, 0.01f)
        // Y al reves, el rival bloqueando desde arriba: igual, por el hueco.
        val r = codo(Rect(1000f, 0f, 1230f, 200f), Rect(320f, 260f, 430f, 400f))!!
        assertEquals(230f, r[1].y, 0.01f)
        assertEquals(Offset(375f, 330f), r[3])
        // Sin hueco no hay S.
        assertEquals(null, codo(Rect(0f, 0f, 10f, 10f), Rect(20f, 0f, 30f, 10f)))
    }

    @Test
    fun nunca_menos_de_una_franja() {
        val r = Rect(0f, 0f, 100f, 140f)
        assertEquals(6f, parteVisible(r, listOf(r, Rect(2f, 0f, 102f, 140f))).width, 0.01f)
    }
}
