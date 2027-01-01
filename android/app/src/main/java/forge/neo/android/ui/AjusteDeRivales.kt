package forge.neo.android.ui

/**
 * CONTRA QUIEN SE JUEGA LA PROXIMA PARTIDA.
 *
 * Un retrato inmutable, igual que todo lo que cruza la costura de este proyecto
 * (ver `TableModels`): la pantalla lo lee y devuelve uno nuevo, y quien monta la
 * partida lo traduce a mazos y asientos.
 *
 * **Se guarda entre sesiones** en el mismo fichero que el escritorio
 * (`NeoSettings`, claves `opponents` y `aiProfile`), y eso no es un detalle de
 * implementacion: quien juega siempre a cuatro no tiene que volver a decirlo
 * cada vez que abre la aplicacion. Los mazos elegidos a mano **no** se guardan
 * a proposito - son de esa partida, y un mazo fijado hace tres dias que ya no
 * recuerdas es justo lo que hace que una partida salga rara sin saber por que.
 */
data class AjusteDeRivales(
    /** Cuantas IAs se sientan. Entre 1 y [MAXIMO]. */
    val cuantos: Int = 1,
    val perfil: PerfilDeIA = PerfilDeIA.NORMAL,
    /**
     * El mazo de cada rival, por su clave. **null = aleatorio**, que es el
     * valor por defecto y el que se usa casi siempre.
     *
     * La lista puede ser mas corta o mas larga que [cuantos]: lo que manda es
     * [cuantos], y esto se lee con `getOrNull`. Asi bajar de tres rivales a uno
     * y volver a subir no pierde lo que habias elegido.
     */
    val mazos: List<String?> = emptyList(),
) {
    fun conCuantos(n: Int): AjusteDeRivales = copy(cuantos = n.coerceIn(1, MAXIMO))

    /**
     * EL MISMO AJUSTE, CON LOS RIVALES DE ESTE FORMATO (decision 331).
     *
     * **Cuantos rivales se recuerda POR FORMATO, como en el escritorio**
     * (`NeoSettings.opponents(formato)`, la clave `opponents.<FORMATO>`): quien
     * juega Commander a cuatro no se encuentra luego un Estandar a cuatro, y
     * quien juega Estandar a cuatro tampoco tiene que volver a decirlo.  De
     * salida, lo de cada formato (`NeoFormat.getDefaultOpponents()`: Commander
     * 3, Estandar 1...), pero en todos se puede jugar de 1 a [MAXIMO].
     *
     * Hasta la decision 331 ese numero de salida era el TOPE: todo lo que no era
     * Commander se jugaba solo a duelo, y en Discord preguntaron, con razon, por
     * que (*"It seems like an intentional decision rather than a technical
     * limitation"*).  No lo era: el motor juega cualquier formato a cuatro, y el
     * escritorio ya dejaba.
     */
    fun paraFormato(formato: forge.neo.match.NeoFormat?): AjusteDeRivales {
        if (formato == null) return this
        val n = runCatching { forge.neo.NeoSettings.opponents(formato) }.getOrDefault(cuantos)
        // Y CON QUE MAZO JUEGA CADA UNO, tambien guardado y por formato
        // (decision 400, Discord: "It keeps resetting back to all decks when I
        // want it to random from particular Collections").  Vivia solo en
        // memoria y se perdia al volver de Ajustes o al reabrir.  Una clave que
        // ya no existe (coleccion borrada) la sortea `mazosRivales` como "al azar".
        val guardados = runCatching {
            (0 until MAXIMO).map { i -> forge.neo.NeoSettings.rivalDeck(formato, i).ifBlank { null } }
        }.getOrDefault(mazos)
        return copy(cuantos = n.coerceIn(1, MAXIMO), mazos = guardados)
    }

    fun conPerfil(p: PerfilDeIA): AjusteDeRivales = copy(perfil = p)

    fun conMazo(indice: Int, clave: String?): AjusteDeRivales {
        val nuevos = ArrayList(mazos)
        while (nuevos.size <= indice) nuevos.add(null)
        nuevos[indice] = clave
        return copy(mazos = nuevos)
    }

    /** Los [cuantos] primeros, rellenando con "aleatorio" lo que falte. */
    fun mazosPedidos(): List<String?> = (0 until cuantos).map { mazos.getOrNull(it) }

    /** Lo que se lee en el boton que abre el dialogo, sin tener que abrirlo. */
    val resumen: String
        get() {
            val quienes = if (cuantos == 1) tr("1 rival") else tr("{0} rivales", cuantos)
            return quienes + "  -  " + tr("IA {0}", perfil.enFrase)
        }

    companion object {
        /**
         * Cuatro jugadores en total, que es como se juega Commander.
         *
         * El tope no es de la interfaz - las pestanyas aguantan mas - sino del
         * hierro: cada IA de mas es un turno de mas que pensar entre los tuyos,
         * y en una tablet eso se nota mucho antes que en un PC.
         */
        const val MAXIMO = 3
    }
}

/**
 * COMO JUEGA LA IA.
 *
 * **No son niveles de dificultad nuestros: son los perfiles que Forge ya trae**
 * en `forge-gui/res/ai/`, uno por fichero. Inventar una escala propia habria
 * sido decidir por nuestra cuenta como juega la IA, que es justo lo que la
 * seccion 1 del las notas de diseño deja fuera del proyecto.
 *
 * Los nombres que se leen SI son nuestros, porque "Reckless" no le dice nada a
 * nadie: lo que el jugador quiere saber es si el rival va a ir a por el.
 */
class PerfilDeIA private constructor(
    /** El nombre del fichero de `res/ai/` (o del perfil tuyo). Lo que espera `createAiPlayer`. */
    val clave: String,
    val etiqueta: String,
    val explicacion: String,
) {
    /** Tuyo, importado de un `.ai` (decision 778), y no de los que trae Forge. */
    val propio: Boolean get() = runCatching { forge.neo.look.AiProfiles.isCustom(clave) }.getOrDefault(false)

    /** Para "IA {0}": los de fabrica en minuscula ("IA cauta"); uno tuyo, como lo llamaste. */
    val enFrase: String get() = if (propio) etiqueta else etiqueta.lowercase()

    // Iguales por la clave: lo que se guarda y lo que entiende el motor.
    override fun equals(other: Any?): Boolean = other is PerfilDeIA && other.clave == clave
    override fun hashCode(): Int = clave.hashCode()
    override fun toString(): String = clave

    /**
     * Hasta la decision 778 era un `enum` con los cuatro de Forge y "Al azar".
     * Ahora caben tambien LOS TUYOS (Discord, 07-12-2026: *"custom AI profiles
     * for opponents in the android version?"*): los `.ai` que importas en
     * Rivales.  Los carga y los guarda `forge.neo.look.AiProfiles`, del jar, lo
     * mismo que el escritorio; aqui solo se ensenyan.
     */
    companion object {
        val CAUTA = PerfilDeIA(
            "Cautious",
            tr("Cauta"),
            tr("Ataca poco y bloquea mucho. La más fácil de las cuatro."),
        )
        val NORMAL = PerfilDeIA(
            "Default",
            tr("Normal"),
            tr("El comportamiento de siempre de Forge."),
        )
        val AGRESIVA = PerfilDeIA(
            "Reckless",
            tr("Agresiva"),
            tr("Se lanza al ataque aunque le cueste criaturas. Castiga ir despacio."),
        )
        val EXPERIMENTAL = PerfilDeIA(
            "Experimental",
            tr("Experimental"),
            tr("El perfil con el que Forge prueba su IA nueva. Puede hacer cosas raras."),
        )

        /**
         * Uno de los de arriba, sorteado en cada partida entre los que marques
         * (decision 197).  No es un fichero de `res/ai/`: lo deshace
         * `RivalSetup.resolve` al sentar a cada rival, y por eso cada rival puede
         * salir con uno distinto.
         */
        val AL_AZAR = PerfilDeIA(
            forge.neo.look.RivalSetup.RANDOM,
            tr("Al azar"),
            tr("En cada partida, cada rival saca una de las que marques abajo."),
        )

        private val DE_FABRICA get() = listOf(CAUTA, NORMAL, AGRESIVA, EXPERIMENTAL)

        /** Uno tuyo: se llama como el fichero, que es como lo llamas tu. */
        private fun propio(nombre: String) = PerfilDeIA(
            nombre,
            nombre,
            tr("Un perfil tuyo, importado de un fichero .ai."),
        )

        /** Los tuyos cargados, en su orden.  Se leen cada vez: importar o quitar uno los cambia. */
        private fun propios(): List<PerfilDeIA> =
            runCatching { forge.neo.look.AiProfiles.custom().map { propio(it) } }.getOrDefault(emptyList())

        /** Todos, en el orden del menu: los de Forge, los tuyos y "Al azar" (como el escritorio). */
        val entries: List<PerfilDeIA> get() = DE_FABRICA + propios() + AL_AZAR

        /** Por su clave, con NORMAL de respaldo (un perfil tuyo que ya no esta, tambien). */
        fun deClave(clave: String?): PerfilDeIA =
            entries.firstOrNull { it.clave.equals(clave, ignoreCase = true) } ?: NORMAL

        /** Los de verdad, sin "Al azar": lo que puede sacar el sorteo (los tuyos tambien). */
        val DE_FORGE: List<PerfilDeIA> get() = entries.filter { it != AL_AZAR }
    }
}
