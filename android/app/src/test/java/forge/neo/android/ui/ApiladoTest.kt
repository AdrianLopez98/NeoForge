package forge.neo.android.ui

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * APILAR NO PUEDE ESCONDER UN OBJETIVO.
 *
 * El apilado de repetidas (decision 73) es lo que hace que diez Islas sean una
 * baldosa, y su contrato es exactamente uno: **dos cartas se juntan solo si el
 * jugador no las distingue**.  En cuanto una pila junta dos cartas que hay que
 * poder elegir por separado, tocar la pila manda siempre la de delante y la
 * segunda se vuelve inalcanzable **sin dar ningun error** - se ve como una
 * mesa que no responde.
 *
 * Reportado en el escritorio el 20-09-2026 con Clever Concealment (convocar con
 * dos fichas iguales); aqui pasaba lo mismo.
 */
class ApiladoTest {

    private fun ficha(id: Int, elegida: Boolean = false, girada: Boolean = false) =
        CardOnTable(
            id, CardBrief("Soldier"), esCriatura = true,
            fuerza = 1, resistencia = 1, elegida = elegida, girada = girada,
        )

    @Test fun dosFichasIgualesSonUnaSolaBaldosa() {
        val pilas = apilarIguales(listOf(ficha(1), ficha(2)), true)
        assertEquals(1, pilas.size)
        assertEquals(2, pilas[0].cuantas)
    }

    @Test fun elegirUnaPartLaPilaParaPoderElegirLaOtra() {
        // Convocar con dos fichas iguales: entra la primera (el motor la marca
        // con setHighlighted) y la segunda TIENE que quedar suelta, o no hay
        // forma de tocarla.
        val pilas = apilarIguales(listOf(ficha(1, elegida = true), ficha(2)), true)
        assertEquals(2, pilas.size)
        assertEquals(listOf(1, 2), pilas.map { it.cara.id })
        assertEquals(listOf(1, 1), pilas.map { it.cuantas })
    }

    @Test fun laApuntadaPorLaPilaSaleDeLaPila() {
        // Decision 576: Erode a una de dos Soldados y Pyromancer Ascension lo
        // copia.  Al elegir objetivo para la copia, las dos son elegibles; la
        // que ya lleva el original tiene que ir aparte para tocar la otra.
        val cartas = listOf(
            ficha(1).copy(seleccionable = true, apuntada = true),
            ficha(2).copy(seleccionable = true),
        )
        val pilas = apilarIguales(cartas, true)
        assertEquals(listOf(1, 2), pilas.map { it.cara.id })
    }

    @Test fun lasYaElegidasSiSeApilanEntreEllas() {
        // Tres gemelas, dos ya elegidas: la mesa no tiene por que ensenyar tres
        // baldosas: las dos elegidas son indistinguibles entre si.
        val pilas = apilarIguales(
            listOf(ficha(1, elegida = true), ficha(2, elegida = true), ficha(3)), true,
        )
        assertEquals(2, pilas.size)
        assertEquals(2, pilas[0].cuantas)
        assertEquals(3, pilas[1].cara.id)
    }

    @Test fun loSeleccionableSeApilaAparte() {
        // Decision 464: elegir ya no despliega la fila (con trescientas fichas
        // se cerraba).  La pila se queda, partida en elegibles y no elegibles.
        val elegibles = listOf(
            ficha(1).copy(seleccionable = true),
            ficha(2).copy(seleccionable = true),
        )
        assertEquals(1, apilarIguales(elegibles, true).size)
        assertEquals(2, apilarIguales(elegibles + ficha(3), true).size)
    }

    @Test fun apagarElAjusteDejaCadaCartaEnSuBaldosa() {
        assertEquals(2, apilarIguales(listOf(ficha(1), ficha(2)), false).size)
    }
}
