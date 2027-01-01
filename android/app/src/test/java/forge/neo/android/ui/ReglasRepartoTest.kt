package forge.neo.android.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ARROLLAR NO LLEGA AL JUGADOR SIN EL LETAL A LOS BLOQUEADORES.
 *
 * El caso del informe del 25-09-2026, tal cual: Ghalta (13) bloqueado por un
 * 1/1 y un 5/6, con el jugador a 20 y `overrideOrder` (sin orden entre
 * bloqueadores), que es lo que manda Forge con las reglas de ahora. Las reglas
 * son las del escritorio (`DamageRules`, del jar); esto comprueba que
 * [ReglasReparto] las aplica como piensa el dialogo: listas enteras de ida y
 * vuelta.
 */
class ReglasRepartoTest {

    private val letales = listOf(1, 6, 20)
    private val defensor = listOf(false, false, true)

    private fun ghalta() = ReglasReparto(13, letales, defensor, sinOrden = true)

    @Test
    fun elJugadorEsperaALosBloqueadores() {
        val r = ghalta()
        assertTrue(r.esperando(listOf(0, 0, 0), 2))
        assertNull("no se puede pasar dano al jugador sin el letal", r.sumar(listOf(0, 0, 0), 2, 1))
        // Con uno solo de los dos letal, sigue cerrado.
        assertNull(r.sumar(listOf(0, 6, 0), 2, 1))
    }

    @Test
    fun sinOrdenEntreBloqueadores() {
        val r = ghalta()
        assertFalse(r.esperando(listOf(0, 0, 0), 1))
        assertEquals(listOf(0, 1, 0), r.sumar(listOf(0, 0, 0), 1, 1))
    }

    @Test
    fun conLosDosLetalesElJugadorAcepta() {
        val r = ghalta()
        assertFalse(r.esperando(listOf(1, 6, 0), 2))
        assertEquals(listOf(1, 6, 1), r.sumar(listOf(1, 6, 0), 2, 1))
    }

    @Test
    fun quitarElLetalBorraLoDelJugador() {
        val r = ghalta()
        assertEquals(listOf(1, 5, 0), r.sumar(listOf(1, 6, 6), 1, -1))
    }

    @Test
    fun conOrdenElSegundoEsperaAlPrimero() {
        val r = ReglasReparto(13, letales, defensor, sinOrden = false)
        assertTrue(r.esperando(listOf(0, 0, 0), 1))
        assertNull(r.sumar(listOf(0, 0, 0), 1, 1))
        assertEquals(listOf(1, 1, 0), r.sumar(listOf(1, 0, 0), 1, 1))
    }
}
