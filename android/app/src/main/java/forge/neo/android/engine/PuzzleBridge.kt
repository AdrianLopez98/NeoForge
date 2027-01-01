package forge.neo.android.engine

import forge.neo.android.ui.marca
import forge.neo.android.ui.tr
import android.util.Log
import forge.gamemodes.puzzle.Puzzle
import forge.gamemodes.puzzle.PuzzleIO
import forge.localinstance.properties.ForgeConstants
import forge.util.FileSection
import forge.util.FileUtil
import java.io.File

/**
 * LOS PUZZLES.  El unico puente al modo.
 *
 * Misma regla que `QuestBridge`, `AscentBridge` y `LimitedBridge` (decisiones
 * 30, 31 y 59): **por aqui solo cruzan retratos inmutables**, nunca objetos
 * vivos del motor.  Un `Puzzle` es un `GameState` entero - cartas, zonas,
 * contadores - y dejarlo llegar a Compose seria publicar el estado del motor en
 * el hilo de interfaz, que es justo lo que la decision 12 prohibe.
 *
 * **Y aqui no hay ni una regla de puzzle escrita.**  Montar la posicion, poner
 * la carta de objetivo en la zona de mando con su disparo de "pierdes al final
 * del turno N" y apuntar el resuelto lo hace entero `forge.gamemodes.puzzle`,
 * que es del motor.  Lo que falta en Android son las pantallas.
 *
 * ## Por que la cabecera se lee aqui y no se le pide al `Puzzle`
 *
 * Porque `Puzzle` **no la publica**: `name` tiene getter, pero `goal`,
 * `difficulty`, `turns`, `description` y `humanControl` son campos de paquete
 * sin ninguno.  Lo unico que sale es `getGoalDescription()`, que es un parrafo
 * ya compuesto en ingles y pensado para leerse entero, no para ordenar 372
 * filas por dificultad.  Anyadirle getters seria tocar Forge, que es la regla
 * 2.1 y no se negocia.
 *
 * Asi que la cabecera se lee **con el mismo parser del motor**
 * ([FileSection.parse] con el separador de dos puntos, que es literalmente lo
 * que hace `Puzzle.loadMetaData`) y **solo para ensenyarla**.  La partida sigue
 * saliendo de un `Puzzle` de verdad, construido con su constructor publico:
 * nada de lo que se juega depende de esta lectura.
 *
 * ## Y se carga UNO, no los 372
 *
 * `PuzzleIO.loadPuzzles` monta los 372 `GameState` de golpe para poder
 * ensenyar una lista de nombres.  Aqui la lista sale de las cabeceras - cuatro
 * lineas por fichero - y el `GameState` solo se monta del que se va a jugar.
 */
object PuzzleBridge {

    private const val TAG = "NeoPuzzle"

    /**
     * CUANTOS PUZZLES HAY, para la casilla del menu (decision 813).  Era un
     * "372" escrito a mano, y Forge va anyadiendo: con 383 la casilla decia 372
     * y la lista 383 (Discord, 18-12-2026).  Se cuentan los ficheros, como la
     * lista; 0 mientras no se sepa, y entonces el menu no pone numero.
     *
     * Lo rellena [contar] cuando el motor ya esta listo: antes, tocar
     * `ForgeConstants` desde la composicion revienta la app entera.
     */
    val total = androidx.compose.runtime.mutableIntStateOf(0)

    /** Cuenta los puzzles instalados.  **Con el motor listo** (lo llama `EngineBoot`). */
    fun contar() {
        val n = runCatching {
            File(ForgeConstants.PUZZLE_DIR)
                .listFiles { f: File -> f.name.endsWith(PuzzleIO.SUFFIX_DATA) }?.size ?: 0
        }.getOrDefault(0)
        NeoThreads.runLater { total.intValue = n }
    }

    /**
     * Un puzzle, tal y como se ensenya.
     *
     * @param fichero el nombre del `.pzl` SIN extension.  Es la identidad: el
     *   nombre puede repetirse entre series y el indice de la lista cambia con
     *   los filtros.  Es ademas lo que el motor usa para apuntar el resuelto
     *   (`Puzzle.savePuzzleSolve`), asi que las dos mitades hablan de lo mismo.
     * @param objetivo ya traducido; [objetivoCrudo] es el del fichero, que es
     *   el que decide el disparo que pone el motor.
     * @param turnos el limite.  Los hay de 9999, que es "sin limite".
     * @param controlasAlRival los puzzles marcados `HumanControl`: no hay IA,
     *   decides tambien por el rival.  Son dos de 372 y **hay que avisarlo**:
     *   sin saberlo parece que la partida se ha vuelto loca.
     */
    data class Retrato(
        val fichero: String,
        val nombre: String,
        val serie: String,
        val objetivo: String,
        val objetivoCrudo: String,
        val dificultad: String,
        val turnos: Int,
        val descripcion: String,
        val controlasAlRival: Boolean,
        val resuelto: Boolean,
    )

    /**
     * Los puzzles que hay en `res/puzzle`, ordenados por nombre.
     *
     * Por nombre y no por el `compareTo` del motor - que manda los resueltos al
     * final - a proposito: los nombres empiezan por la serie
     * (*"Possibility Storm - Eldraine #03"*), asi que ordenarlos por nombre los
     * deja agrupados por serie y por expansion, que es como se busca uno.  Que
     * esten resueltos ya se ve en su marca.
     *
     * @param onListo la lista y, si algo fue mal, el motivo.  **Una carpeta que
     *   no existe no es una lista vacia**: es que faltan los recursos, y eso
     *   tiene que decirse (deuda apuntada en SIGUIENTES-PASOS).
     */
    fun lista(onListo: (List<Retrato>, String?) -> Unit) {
        NeoThreads.onEngine {
            val carpeta = File(ForgeConstants.PUZZLE_DIR)
            if (!carpeta.isDirectory) {
                Log.w(TAG, "no hay carpeta de puzzles: " + carpeta.absolutePath)
                NeoThreads.runLater {
                    onListo(
                        emptyList(),
                        tr("No hay puzzles instalados: falta res/puzzle en el dispositivo."),
                    )
                }
                return@onEngine
            }

            val ficheros = carpeta.listFiles { f: File -> f.name.endsWith(PuzzleIO.SUFFIX_DATA) }
                .orEmpty().sortedBy { it.name }
            val fuera = ArrayList<String>()
            val retratos = ficheros.mapNotNull { f ->
                val r = runCatching { leerCabecera(f) }.getOrNull()
                if (r == null) fuera.add(f.name)
                r
            }.sortedBy { it.nombre.lowercase() }

            // Un fichero ilegible no se esconde: es un puzzle que el jugador no
            // va a encontrar nunca y sin esto no habria forma de saber por que.
            if (fuera.isNotEmpty()) {
                Log.w(TAG, "puzzles ilegibles: " + fuera.joinToString(", "))
            }
            Log.i(TAG, "puzzles leidos: " + retratos.size + " de " + ficheros.size)
            NeoThreads.runLater { onListo(retratos, null) }
        }
    }

    /**
     * El `Puzzle` de verdad, listo para jugarse.  **Solo en el hilo del motor.**
     *
     * Se monta con el constructor publico y con los mismos dos datos que le
     * pasa `PuzzleIO`: el nombre del fichero sin extension - que es de donde
     * sale el `.complete` al resolverlo - y si ya estaba resuelto.
     */
    /**
     * Cuantos jugadores describe la posicion: 2, o mas si usa `p2`/`p3`
     * (decision 153).  El motor no lo publica, asi que se mira el fichero.
     */
    internal fun jugadores(fichero: String): Int = runCatching {
        val f = File(ForgeConstants.PUZZLE_DIR, fichero + PuzzleIO.SUFFIX_DATA)
        val maximo = FileUtil.readFile(f)
            .mapNotNull { Regex("""^p(\d)[a-z]""", RegexOption.IGNORE_CASE).find(it.trim())?.groupValues?.get(1)?.toInt() }
            .maxOrNull() ?: 1
        maxOf(2, maximo + 1)
    }.getOrDefault(2)

    internal fun cargar(fichero: String): Puzzle {
        val f = File(ForgeConstants.PUZZLE_DIR, fichero + PuzzleIO.SUFFIX_DATA)
        val secciones = FileSection.parseSections(FileUtil.readFile(f))
        return Puzzle(secciones, fichero, estaResuelto(fichero))
    }

    /**
     * Si ya se resolvio.
     *
     * La marca es un fichero vacio en la carpeta del jugador, exactamente donde
     * la deja `Puzzle.savePuzzleSolve` y donde la busca `PuzzleIO`.  Se
     * comprueba igual que alli para que las dos mitades no puedan
     * desincronizarse.
     */
    private fun estaResuelto(fichero: String): Boolean =
        File(ForgeConstants.USER_PUZZLE_DIR, fichero + PuzzleIO.SUFFIX_COMPLETE).exists()

    /** Lee la cabecera `[metadata]` de un `.pzl`.  Null si no la tiene. */
    private fun leerCabecera(f: File): Retrato? {
        val secciones = FileSection.parseSections(FileUtil.readFile(f))
        val cabecera = secciones["metadata"] ?: return null
        val meta = FileSection.parse(cabecera, FileSection.COLON_KV_SEPARATOR)

        val fichero = f.name.removeSuffix(PuzzleIO.SUFFIX_DATA)
        val nombre = meta.get("Name", "").orEmpty().ifBlank { fichero }
        val crudo = meta.get("Goal", "").orEmpty()
        return Retrato(
            fichero = fichero,
            nombre = nombre,
            serie = serieDe(nombre),
            objetivo = objetivoEnCastellano(crudo),
            objetivoCrudo = crudo,
            dificultad = dificultadEnCastellano(meta.get("Difficulty", "").orEmpty()),
            turnos = meta.getInt("Turns", 1),
            // El fichero lleva los saltos de linea escritos como \n literal,
            // igual que los lee el motor antes de ensenyarlos.
            descripcion = meta.get("Description", "").orEmpty().replace("\\n", "\n").trim(),
            controlasAlRival = meta.getBoolean("HumanControl", false),
            resuelto = estaResuelto(fichero),
        )
    }

    /**
     * De que serie es, sacado del nombre.
     *
     * Los 372 vienen de siete sitios distintos (*Possibility Storm*,
     * *Pauper Puzzles*, *Perplexing Chimera*...) y el nombre lo dice siempre,
     * antes del guion o de la almohadilla.  Con 279 de una sola serie, poder
     * quedarse con una es la diferencia entre elegir y desplazar.
     *
     * Se le quita el parentesis y la fecha porque la MISMA serie aparece de dos
     * formas - *"Perplexing Chimera #13"* y
     * *"Perplexing Chimera (GatheringMagic.com) 012616"* - y sin quitarlos
     * saldrian **cuarenta y cinco** filtros para dos series.
     */
    private fun serieDe(nombre: String): String {
        val cortes = listOf(nombre.indexOf(" - "), nombre.indexOf(" #")).filter { it >= 0 }
        val bruto = if (cortes.isEmpty()) nombre else nombre.substring(0, cortes.min())
        return bruto
            .replace(Regex("""\s*\([^)]*\)"""), "")
            .replace(Regex("""\s+\d+\s*$"""), "")
            .trim()
            .ifBlank { "Otros" }
    }

    /**
     * El objetivo, en castellano.
     *
     * Son los siete que entiende `Puzzle.addGoalEnforcement`, que es un `switch`
     * cerrado: cualquier otra cosa el motor la trata como "gana la partida".
     * **Lo que no se reconozca se devuelve en ingles tal cual**, que es la misma
     * regla de la decision 72: media frase traducida es peor que ninguna.
     */
    private fun objetivoEnCastellano(crudo: String): String = when (crudo.lowercase()) {
        "win" -> tr("Gana la partida")
        "survive" -> tr("Sobrevive")
        "win before opponent's next turn" -> tr("Gana antes del turno del rival")
        "destroy specified permanents" -> tr("Destruye los permanentes indicados")
        "destroy specified creatures", "kill specified creatures" ->
            tr("Destruye las criaturas indicadas")
        "remove specified permanents from the battlefield" ->
            tr("Saca del campo los permanentes indicados")
        "put the specified permanent on the battlefield", "play the specified permanent" ->
            tr("Pon en juego el permanente indicado")
        "gain control of specified permanents" ->
            tr("Hazte con el control de los permanentes indicados")
        else -> crudo
    }

    /**
     * La dificultad, en castellano.
     *
     * Los ficheros la escriben con los nombres de rareza de Magic (*Common*,
     * *Uncommon*, *Rare*, *Mythic*, *Special*), asi que se traduce como una
     * rareza y se pinta con **sus colores de siempre**: un jugador de Magic lee
     * "mitica" como "la mas dura" sin que nadie se lo explique.
     */
    private fun dificultadEnCastellano(crudo: String): String = when (crudo.lowercase()) {
        "common" -> marca("Común")
        "uncommon" -> marca("Infrecuente")
        "rare" -> marca("Rara")
        "mythic", "mythic rare" -> marca("Mítica")
        "special" -> marca("Especial")
        else -> crudo.ifBlank { marca("Sin dificultad") }
    }
}
