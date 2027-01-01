package forge.neo.android.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/** Decision 536: tu orden de la mano, y las que llegan nuevas detras de su vecina. */
class OrdenDeManoTest {

    private fun mano(vararg ids: Int) = ids.map { CardOnTable(it, CardBrief("C$it")) }
    private fun ids(l: List<CardOnTable>) = l.map { it.id }

    @Test fun moverYRobar() {
        val base = mano(1, 2, 3, 4)
        OrdenDeMano.mover(OrdenDeMano.aplicar(base), 4, 0)
        assertEquals(listOf(4, 1, 2, 3), ids(OrdenDeMano.aplicar(base)))
        OrdenDeMano.mover(OrdenDeMano.aplicar(base), 4, 3)
        assertEquals(listOf(1, 2, 3, 4), ids(OrdenDeMano.aplicar(base)))
        OrdenDeMano.mover(OrdenDeMano.aplicar(base), 1, 2)
        assertEquals(listOf(2, 3, 1, 4), ids(OrdenDeMano.aplicar(base)))
        // Se juega la 3 y se roba la 5: la 5 va detras de la 4, que era su vecina.
        assertEquals(listOf(2, 1, 4, 5), ids(OrdenDeMano.aplicar(mano(1, 2, 4, 5))))
        // Partida nueva (ninguna conocida): el orden de siempre.
        assertEquals(listOf(10, 11, 12), ids(OrdenDeMano.aplicar(mano(10, 11, 12))))
    }
}
