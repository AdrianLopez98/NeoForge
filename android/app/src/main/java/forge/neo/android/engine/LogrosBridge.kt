package forge.neo.android.engine

import forge.game.GameType
import forge.neo.NeoAchievements
import forge.neo.android.ui.CardBrief
import forge.neo.android.ui.tr

/**
 * LOS LOGROS QUE YA TIENES (27-09-2026).
 *
 * No se anyade ni un logro: el motor los apunta solo al acabar CADA partida
 * (`PlayerControllerHuman.updateAchievements`) y aqui lo hacia desde la
 * decision 33 - lo que faltaba era una pantalla que los leyera.  Quien decide
 * si esta conseguido y en que grado es `forge.neo.NeoAchievements`, del
 * escritorio, que llega por el jar (regla 2.2).
 *
 * La unica diferencia con el PC es la LISTA DE MODOS: aqui se juegan tambien
 * el Sellado y la Aventura de Forge (el mapa del mundo), asi que sus logros se
 * pueden ganar y tienen su pestanya.  Para eso se anyadio al escritorio
 * `NeoAchievements.all(GameType...)`: la lista es lo unico que cambia.
 */
object LogrosBridge {

    enum class Grado { NINGUNO, COMUN, INFRECUENTE, RARO, MITICO, ESPECIAL }

    data class Logro(
        val nombre: String,
        val descripcion: String,
        /** "Mejor: 38 partidas (26/8/26)", o vacio si no se ha empezado. */
        val progreso: String,
        val grado: Grado,
        /** El grado dicho por el motor, ya traducido. */
        val rotuloGrado: String,
        /** La carta del logro, si es de carta. */
        val carta: CardBrief?,
    )

    data class Grupo(val nombre: String, val logros: List<Logro>, val ganados: Int)

    /**
     * Los modos, en el orden en el que se juegan, con NUESTRO nombre.
     *
     * El nombre no se le pide al motor porque en castellano Forge llama
     * "Aventura" tambien al modo Quest, y salian dos pestanyas "Aventura"
     * (visto en el emulador el 27-09-2026).  Es el mismo choque por el que el
     * menu renombro la campanya a "Quest" (las notas de diseño 9.5): aqui se usan los
     * mismos nombres que en sus casillas.
     */
    private val MODOS: List<Pair<GameType, () -> String>> = listOf(
        GameType.Constructed to { tr("Construido") },
        GameType.Draft to { tr("Draft") },
        GameType.Sealed to { tr("Sellado") },
        GameType.Quest to { tr("Quest") },
        GameType.Adventure to { tr("Aventura") },
        GameType.Puzzle to { tr("Puzzles") },
    )

    /**
     * Se relee del disco cada vez (lo hace `NeoAchievements`): son ficheros
     * pequenyos y asi lo que acabas de ganar sale sin reiniciar.
     */
    fun cargar(onListo: (List<Grupo>) -> Unit) {
        NeoThreads.onEngine {
            val grupos = runCatching {
                // Con la lista vacia salen solo los temas transversales
                // (victorias alternativas, planeswalkers...).  Y un modo cada
                // vez, para saber cual es cual: `all(tipo)` da ese modo delante
                // de los temas, o solo los temas si el modo no tiene coleccion.
                val temas = NeoAchievements.all(*emptyArray<GameType>())
                val modos = MODOS.mapNotNull { (tipo, nombre) ->
                    val con = NeoAchievements.all(tipo)
                    if (con.size > temas.size) nombre() to con[0] else null
                }
                val todos = modos + temas.map { it.label to it }
                todos.map { (nombre, g) ->
                    Grupo(
                        nombre,
                        g.items.map { i ->
                            Logro(
                                nombre = i.name,
                                descripcion = i.description.orEmpty(),
                                progreso = i.progress.orEmpty(),
                                grado = when (i.tier) {
                                    NeoAchievements.Tier.COMMON -> Grado.COMUN
                                    NeoAchievements.Tier.UNCOMMON -> Grado.INFRECUENTE
                                    NeoAchievements.Tier.RARE -> Grado.RARO
                                    NeoAchievements.Tier.MYTHIC -> Grado.MITICO
                                    NeoAchievements.Tier.SPECIAL -> Grado.ESPECIAL
                                    else -> Grado.NINGUNO
                                },
                                rotuloGrado = runCatching { i.tier.label() }.getOrDefault(""),
                                carta = i.card?.let { DeckLoader.retratarCarta(it) },
                            )
                        },
                        g.earned,
                    )
                }
            }.getOrElse { e ->
                android.util.Log.e("NeoLogros", "no se han podido leer los logros", e)
                emptyList()
            }
            NeoThreads.runLater { onListo(grupos) }
        }
    }
}
