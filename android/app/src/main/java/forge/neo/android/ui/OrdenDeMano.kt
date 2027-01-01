package forge.neo.android.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * TU ORDEN DE LA MANO (decision 536, Discord 27-10-2026: *"It'd be super useful
 * if you could drop your cards in another spot in your hand after dragging it
 * up"*).
 *
 * Subes una carta de la mano y, si la sueltas otra vez sobre la mano, se queda
 * donde la sueltas en vez de volver a su sitio.  **El motor no se entera**: el
 * orden de la mano no lo usa ninguna regla, asi que esto es solo como la ves.
 * Se guarda aqui, en la interfaz, por id de carta.
 *
 * Las que llegan nuevas (robar, devolver a la mano) se colocan detras de la que
 * tienen delante en el orden de siempre — el del motor, o el de «Ordenar la
 * mano por coste y color» si esta puesto —, asi que ese orden sigue mandando
 * para lo que no has movido tu.  Una partida nueva (ninguna carta conocida)
 * empieza de cero.
 */
internal object OrdenDeMano {

    /** Los ids en el orden que ha elegido el jugador; vacio = el de siempre. */
    private var ids by mutableStateOf<List<Int>>(emptyList())

    /** La mano [base] (el orden de siempre) en el orden del jugador. */
    fun aplicar(base: List<CardOnTable>): List<CardOnTable> {
        val propio = ids
        if (propio.isEmpty() || base.size < 2) return base
        val porId = base.associateBy { it.id }
        val fuera = ArrayList<CardOnTable>(base.size)
        propio.forEach { id -> porId[id]?.let { fuera += it } }
        if (fuera.isEmpty()) return base
        val puestas = fuera.mapTo(HashSet()) { it.id }
        // Las nuevas, detras de la que tienen delante en el orden de siempre.
        base.forEachIndexed { i, c ->
            if (c.id in puestas) return@forEachIndexed
            val delante = (i - 1 downTo 0).firstOrNull { base[it].id in puestas }
            val donde = if (delante == null) 0 else fuera.indexOfFirst { it.id == base[delante].id } + 1
            fuera.add(donde, c)
            puestas += c.id
        }
        return fuera
    }

    // ------------------------------------------------------------------
    //  LAS RECIEN LLEGADAS (decision 541)
    // ------------------------------------------------------------------

    /**
     * La mano que se vio la ultima vez.  Vive aqui y no en la pantalla: la
     * mano se rehace cuando cambia, y con un `remember` se olvidaba justo lo
     * que hace falta para saber que carta acaba de entrar.
     */
    private var vistas: Set<Int>? = null

    /** Cuando entro cada carta recien llegada (ms). */
    private val llegadas = HashMap<Int, Long>()

    /**
     * Apunta la mano de ahora.  Las cartas que no estaban son las recien
     * llegadas, salvo que entren mas de tres de golpe (la mano inicial, un
     * mulligan) o que no se parezca en nada a la de antes (otra partida).
     * Se puede llamar tantas veces como se quiera con la misma mano.
     */
    fun registrar(ids: Set<Int>) {
        val antes = vistas
        if (antes != null && ids != antes) {
            val nuevas = ids - antes
            val sigue = ids.any { it in antes }
            if (nuevas.isNotEmpty() && nuevas.size <= 3 && sigue) {
                val ahora = System.currentTimeMillis()
                nuevas.forEach { llegadas[it] = ahora }
            }
        }
        vistas = ids
        llegadas.keys.retainAll(ids)
    }

    /** Hace cuantos ms llego esa carta, o null si no es de las recien llegadas. */
    fun hace(id: Int): Long? = llegadas[id]?.let { System.currentTimeMillis() - it }

    /** Pone la carta [id] en la posicion [destino] de la mano [vista] (la que se ve). */
    fun mover(vista: List<CardOnTable>, id: Int, destino: Int) {
        val lista = vista.map { it.id }.toMutableList()
        val desde = lista.indexOf(id)
        if (desde < 0) return
        lista.removeAt(desde)
        lista.add(destino.coerceIn(0, lista.size), id)
        ids = lista
    }
}
