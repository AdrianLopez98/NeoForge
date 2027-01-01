package forge.neo.android.ui

import forge.neo.ui.DamageRules

/**
 * LAS REGLAS DEL REPARTO DE DANYO DE COMBATE, las del escritorio.
 *
 * No hay ni una regla escrita aqui: todo es `forge.neo.ui.DamageRules`, del jar
 * del escritorio (regla 2.2). Esto solo la adapta a como piensa el dialogo de
 * Compose, que guarda las cantidades en su propia lista observable: cada
 * pregunta carga esa lista entera en las reglas y cada cambio devuelve la
 * lista entera, porque quitar un punto puede borrar OTRAS filas.
 *
 * Existe por un informe del 25-09-2026 (itch.io, en el PC, con Ghalta): con
 * arrollar se podia mandar todo el danyo al jugador sin darle el letal a los
 * bloqueadores. Aqui pasaba igual: `enOrden = !overrideOrder` era una sola
 * regla para toda la fila, asi que con `overrideOrder` - que es lo que manda
 * Forge con las reglas de ahora - el jugador quedaba libre. Y el motor no
 * vuelve a comprobar el reparto: lo aplica tal cual.
 *
 * @param letales el letal de cada fila, en su orden
 * @param defensor que fila es el defensor (la casilla de arrollar)
 * @param sinOrden el motor mando `overrideOrder`: sin orden ENTRE BLOQUEADORES
 */
class ReglasReparto(
    total: Int,
    letales: List<Int>,
    defensor: List<Boolean>,
    sinOrden: Boolean,
) {
    private val reglas = DamageRules.combat(
        total, letales.toIntArray(), defensor.toBooleanArray(), sinOrden,
    )

    /** Esta fila espera su turno: tiene orden y alguna de delante aun no tiene el letal. */
    fun esperando(cantidades: List<Int>, fila: Int): Boolean {
        reglas.load(cantidades.toIntArray())
        return reglas.waiting(fila)
    }

    /**
     * Suma o resta un punto. Devuelve el reparto ENTERO que queda, o null si el
     * cambio no es legal (y entonces no se toca nada).
     */
    fun sumar(cantidades: List<Int>, fila: Int, cuanto: Int): List<Int>? {
        reglas.load(cantidades.toIntArray())
        var cambio = false
        repeat(kotlin.math.abs(cuanto)) {
            if (reglas.add(fila, if (cuanto > 0) 1 else -1)) cambio = true
        }
        return if (cambio) reglas.amounts().toList() else null
    }
}
