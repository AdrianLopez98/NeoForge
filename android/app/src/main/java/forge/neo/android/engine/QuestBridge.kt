package forge.neo.android.engine

import forge.card.CardEdition
import forge.deck.Deck
import forge.gamemodes.quest.QuestEvent
import forge.gamemodes.quest.QuestEventChallenge
import forge.gamemodes.quest.QuestEventDuel
import forge.gamemodes.quest.QuestWorld
import forge.gamemodes.quest.bazaar.IQuestBazaarItem
import forge.item.BoosterPack
import forge.item.PaperCard
import forge.item.PreconDeck
import forge.item.SealedProduct
import forge.neo.android.ui.CardBrief
import forge.neo.android.ui.tr
import forge.neo.quest.DuelFace
import forge.neo.quest.NeoQuest
import forge.neo.quest.NeoQuestBazaar
import forge.neo.quest.NeoQuestSell
import forge.neo.quest.NeoQuestShop
import forge.neo.quest.PackContents
import forge.neo.quest.NeoQuestWorlds
import forge.neo.quest.QuestDeckContext
import forge.neo.quest.SecretLairDrops

/**
 * LA AVENTURA (QUEST), VISTA DESDE COMPOSE.  Ver DECISIONES 30.
 *
 * Ni una regla del modo vive aqui.  La aventura entera - creditos, coleccion,
 * duelos por dificultad, desafios, subidas de nivel, tienda, bazar, mundos y el
 * guardado - ya esta escrita y probada en `forge.neo.quest` del escritorio, que
 * es **cero JavaFX a proposito** (su propio comentario lo dice: asi el bucle se
 * puede probar sin abrir una ventana).  Se referencia tal cual, regla 2.2.
 *
 * Lo unico que anyade este fichero es lo que Android necesita y el escritorio
 * no: **el cruce de hilos**.  Cada operacion corre en el hilo del MOTOR - leer
 * la coleccion abre ficheros, generar un duelo baraja mazos - y devuelve un
 * retrato **inmutable** que Compose puede pintar sin sincronizar nada.  Es el
 * mismo patron de `DeckEditorBridge` y la decision 12.
 *
 * ## La identidad cruza como un numero, no como un objeto
 *
 * Un `QuestEventDuel` o un `BoosterPack` no pueden viajar a Compose: son
 * objetos vivos del motor.  Lo que viaja es su **indice** en la ultima lista
 * publicada, y el indice se resuelve de vuelta en el hilo del motor.  Es lo
 * mismo que hace el dialogo de elegir (decision 15) y por el mismo motivo: dos
 * sobres de la misma expansion son dos opciones distintas.
 */
object QuestBridge {

    private const val TAG = "NeoQuest"

    // ==================================================================
    //  Retratos
    // ==================================================================

    /** Una aventura guardada, leida del disco SIN abrirla. */
    data class Guardada(
        val nombre: String,
        val commander: Boolean,
        val victorias: Int,
        val derrotas: Int,
        val creditos: Long,
        val nivel: Int,
        /** Un fichero roto SALE IGUAL, marcado: es el que se va a querer borrar. */
        val legible: Boolean,
    )

    /**
     * Un rival: un duelo de hoy o un desafio abierto.
     *
     * @param cara con que carta se presenta.  En un duelo sorpresa va a null a
     *   proposito: su mazo es el de otro rival prestado, asi que ensenyar una
     *   carta suya seria decir algo falso (ver `DuelFace`).
     */
    data class Rival(
        val indice: Int,
        val titulo: String,
        val descripcion: String,
        /** La dificultad ya traducida ("FACIL"...), o "SORPRESA" si no se ensenya. */
        val dificultad: String,
        /**
         * 0 facil, 1 medio, 2 dificil, 3 experto, 4 salvaje: decide el COLOR,
         * como en el escritorio (verde, ambar, rojo, morado).  El estado se
         * ve, no se lee.
         */
        val nivel: Int,
        val cara: CardBrief?,
        val esDesafio: Boolean,
        /** Un desafio no repetible se juega UNA vez en toda la aventura. */
        val unaSolaVez: Boolean,
        val recompensa: String,
    )

    /** Un mazo de la aventura. */
    data class MazoBrief(
        val nombre: String,
        val cartas: Int,
        val cara: CardBrief?,
        val colores: Int,
        val elegido: Boolean,
        /** Que le pasa para no poder jugarse, o null si esta bien. */
        val problema: String?,
    )

    /** El cuartel general entero, de una sola pasada por el motor. */
    data class Cuartel(
        val nombre: String,
        val commander: Boolean,
        val mundo: String,
        /** false en una Quest limitada a unas expansiones (decision 209): no viaja. */
        val puedeViajar: Boolean = true,
        val creditos: Long,
        val nivel: Int,
        val rango: String,
        val victorias: Int,
        val derrotas: Int,
        val vidas: Int,
        val cartasTotales: Int,
        val cartasDistintas: Int,
        /**
         * Lo que llevas del mundo en que estas (decision 255): su nombre, cuantas
         * tienes, de cuantas.  Null en el mundo principal (juega con todas).
         */
        val progresoMundo: forge.neo.quest.NeoQuestCollection.Progress? = null,
        val mazoActual: String?,
        val problemaMazo: String?,
        /** "Facil", "Media", "Dificil", "Experta": contra que clase de rival juegas. */
        val nivelRival: String,
        val victoriasParaSubirRival: Int,
        val duelos: List<Rival>,
        val desafios: List<Rival>,
        val victoriasParaDesafio: Int,
        val victoriasPorDesafio: Int,
        /** Desbloquear expansiones (decision 481): la linea, o null si esta Quest no desbloquea. */
        val desbloqueo: String? = null,
        val desbloqueos: Int = 0,
        /** Retirar expansiones (decision 930): la linea, o null si esta Quest no tiene rotacion. */
        val rotacion: String? = null,
        val mazos: List<MazoBrief>,
        /**
         * El sobre del dia (decision 353): de que expansion es el de hoy, o
         * null si ya esta abierto (o la Quest no tiene expansiones con sobre).
         * Abierto, el cuartel no lo ensenya: no se acumulan.
         */
        val sobreDelDia: String? = null,
        /**
         * Cuantas cartas distintas de las que te faltan en tus mazos estan hoy
         * en la tienda (decision 377): el boton de la tienda lo dice.
         */
        val paraTusMazos: Int = 0,
    )

    /** Lo que ha salido de comprar algo: el sobre abierto. */
    data class Abierto(
        val que: String,
        val pagado: Int,
        val cartas: List<CardBrief>,
        /** Cuales de esas no tenias.  Por posicion, en el mismo orden. */
        val nuevas: List<Boolean>,
        val creditosRestantes: Long,
        /** Cuantos sobres eran (decision 279): 1 salvo en la compra de varios. */
        val cantidad: Int = 1,
        /**
         * Lo que cuesta "otro igual" (los mismos sobres de la misma expansion),
         * o 0 si esta compra no se repite asi: solo los sobres normales.
         */
        val otraVez: Int = 0,
        val puedoOtraVez: Boolean = false,
        /** El titulo, si no es el de la compra (el sobre del dia, decision 353). */
        val titulo: String? = null,
        /**
         * A que mazos les faltaba cada carta ANTES de abrir (decision 455), por
         * posicion: "Te faltaba en: X", o "" si a ninguno.  Ya traducido.
         */
        val faltaEn: List<String> = emptyList(),
        /** "Te faltaba en tus mazos: Sol Ring (X) · ...", o null si nada. */
        val avisoMazos: String? = null,
        /**
         * Lo que te dan en la tienda por cada carta, por posicion (decision
         * 473, itch.io 23-10-2026: "always shows the value of a card").
         */
        val valores: List<Int> = emptyList(),
        /** En vez de "Premio · Saldo": los sobres con los que empieza una Quest (decision 872). */
        val nota: String? = null,
    ) {
        val cuantasNuevas: Int get() = nuevas.count { it }
    }

    /**
     * Lo de "te faltaba en un mazo" de un sobre (decision 455): por carta y la
     * linea de resumen, con los textos del jar (`opening.wanted.*`), los mismos
     * que el escritorio.  SOLO desde el hilo del motor.
     */
    private fun faltas(abierto: NeoQuestShop.Opened, cartas: List<forge.item.PaperCard>): Pair<List<String>, String?> {
        val porCarta = cartas.map { c ->
            val mazos = abierto.wantedIn(c)
            if (mazos.isEmpty()) "" else forge.neo.NeoText.get("opening.wanted.tip", mazos.joinToString(", "))
        }
        val vistos = LinkedHashMap<String, List<String>>()
        for (c in cartas) {
            val mazos = abierto.wantedIn(c)
            if (mazos.isNotEmpty()) vistos.putIfAbsent(forge.neo.card.CardText.nameOf(c), mazos)
        }
        if (vistos.isEmpty()) return porCarta to null
        val partes = vistos.entries.take(4).map { it.key + " (" + it.value.joinToString(", ") + ")" }.toMutableList()
        if (vistos.size > 4) partes += forge.neo.NeoText.get("opening.wanted.more", vistos.size - 4)
        return porCarta to forge.neo.NeoText.get("opening.wanted.note", partes.joinToString(" \u00b7 "))
    }

    // ==================================================================
    //  Empezar, cargar, borrar
    // ==================================================================

    fun listarGuardadas(onListo: (List<Guardada>) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching {
                NeoQuest.saveInfos().map {
                    Guardada(
                        nombre = it.name,
                        commander = it.isCommander,
                        victorias = it.wins,
                        derrotas = it.losses,
                        creditos = it.credits,
                        nivel = it.level,
                        legible = it.isReadable,
                    )
                }
            }.getOrElse {
                android.util.Log.e(TAG, "no se han podido listar las aventuras", it)
                emptyList()
            }
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /**
     * La coleccion en texto, una linea por impresion, para importarla en
     * Moxfield, Archidekt o ManaBox (decision 450, `NeoQuestCollection.exportText`).
     */
    fun exportarColeccion(onListo: (String) -> Unit) {
        NeoThreads.onEngine {
            val texto = runCatching { forge.neo.quest.NeoQuestCollection.exportText() }.getOrDefault("")
            NeoThreads.runLater { onListo(texto) }
        }
    }

    fun cargar(nombre: String, onListo: (Boolean) -> Unit) {
        NeoThreads.onEngine {
            val ok = runCatching { NeoQuest.load(nombre) }.getOrDefault(false)
            NeoThreads.runLater { onListo(ok) }
        }
    }

    /**
     * Cambiarle el nombre (decision 475, Discord: "rename a campaign").  Todo lo
     * hace el jar (`NeoQuest.rename`): no deja el de otra campanya (ni con otras
     * mayusculas), mueve sus ficheros y la marca de la que esta en curso.
     *
     * @param onListo null si se ha cambiado, o el motivo ya traducido
     */
    fun renombrar(viejo: String, nuevo: String, onListo: (String?) -> Unit) {
        NeoThreads.onEngine {
            val motivo = runCatching { NeoQuest.rename(viejo, nuevo) }
                .getOrElse { "questPick.rename.failed" }
            NeoThreads.runLater { onListo(motivo?.let { forge.neo.NeoText.get(it) }) }
        }
    }

    fun borrar(nombre: String, onListo: () -> Unit) {
        NeoThreads.onEngine {
            runCatching { NeoQuest.delete(nombre) }
                .onFailure { android.util.Log.e(TAG, "no se ha podido borrar " + nombre, it) }
            NeoThreads.runLater { onListo() }
        }
    }

    /** Los preconstruidos con los que se puede empezar, ya retratados. */
    private var mazosDeSalida: List<Deck> = emptyList()

    fun cargarMazosDeSalida(commander: Boolean, onListo: (List<MazoBrief>) -> Unit) {
        NeoThreads.onEngine {
            val modalidad = if (commander) NeoQuest.Modalidad.COMMANDER else NeoQuest.Modalidad.ESTANDAR
            mazosDeSalida = runCatching { NeoQuest.starterDecks(modalidad) }.getOrDefault(emptyList())
            val fuera = mazosDeSalida.mapIndexed { i, d -> retratarMazo(d, false, sinProblema = true) }
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /** Los mundos, para elegir en que se empieza (o a cual se viaja). */
    data class MundoBrief(
        val nombre: String,
        val expansiones: String,
        val cartas: Int,
        val actual: Boolean,
        /** El mundo principal: todas las cartas y los 238 rivales de siempre. */
        val principal: Boolean,
    )

    private var mundos: List<QuestWorld> = emptyList()

    /**
     * Los 93 mundos, **con el principal el primero**.
     *
     * ⚠️ El orden importa y no es cosmetico.  `FModel.getWorlds()` los da por
     * nombre, asi que el primero seria *"Adventures in the Forgotten Realms"* -
     * y como la pantalla empieza con el primero elegido, una aventura creada
     * sin tocar nada saldria en un bloque al azar: solo esos sobres en la
     * tienda, solo esos rivales.  Y peor todavia, cualquier valor que no sea el
     * principal cambia de que carpeta salen los duelos.
     *
     * El principal es el que hay que ofrecer por defecto porque es el unico que
     * no restringe nada: todas las cartas y los 238 rivales de
     * `res/quest/duels`.  Elegir un bloque tiene que ser una decision, no lo
     * que te toca por no mirar.
     */
    fun cargarMundos(onListo: (List<MundoBrief>) -> Unit) {
        NeoThreads.onEngine {
            val todos = runCatching { NeoQuestWorlds.all() }.getOrDefault(emptyList())
            // El principal delante; el resto, en el orden del motor.
            mundos = todos.sortedByDescending { it.name == QuestWorld.MAINWORLDNAME }
            val actual = runCatching { NeoQuestWorlds.current()?.name }.getOrNull()
            val fuera = mundos.map {
                MundoBrief(
                    nombre = it.name.orEmpty(),
                    expansiones = runCatching { NeoQuestWorlds.describe(it) }.getOrDefault(""),
                    cartas = runCatching { NeoQuestWorlds.cardCount(it) }.getOrDefault(0),
                    actual = it.name == actual,
                    principal = it.name == QuestWorld.MAINWORLDNAME,
                )
            }
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    fun viajar(indiceMundo: Int, onListo: (Boolean) -> Unit) {
        NeoThreads.onEngine {
            val mundo = mundos.getOrNull(indiceMundo)
            val ok = mundo != null && runCatching { NeoQuestWorlds.travelTo(mundo) }.getOrDefault(false)
            NeoThreads.runLater { onListo(ok) }
        }
    }

    /**
     * CON QUE EXPANSIONES SE JUEGA LA QUEST NUEVA (decision 209).
     *
     * Pedido en Discord el 03-10-2026: *"something similar for Quest
     * (choosing sets by year)"*.  El mismo pozo que Ascenso
     * (`forge.neo.ascent.AscentPool`) y todo lo de verdad en el escritorio por
     * el jar (`NeoQuest.start(..., pool)`): el formato de la Quest, la tienda,
     * el sobre de premio, Secret Lair y el mazo de salida convertido.  Aqui
     * solo se recuerda lo elegido.  De fabrica, todas.
     */
    @Volatile
    var pozo: forge.neo.ascent.AscentPool = forge.neo.ascent.AscentPool.ALL
        private set

    /**
     * Empezar con menos vida (decision 427): lo marca la pantalla de la Quest
     * nueva y se guarda junto a ella al crearla (`QuestLowLife`, del jar).
     */
    @Volatile
    var vidaBaja: Boolean = false

    /** Los rivales con las expansiones de la Quest (decision 612): `QuestRivalSets`, del jar. */
    @Volatile
    var rivalesConPozo: Boolean = false

    /** Rivales clasicos de Forge, mazos al azar (decision 748): `QuestClassicRivals`, del jar. */
    @Volatile
    var rivalesClasicos: Boolean = false

    /** Lo que dice la pantalla debajo de las expansiones, y si deja empezar. */
    data class InfoPozo(val texto: String, val problema: Boolean)

    /**
     * Pone el pozo ("" = todas, "range:LEA:4ED", "set:ZEN,WWK") y dice que
     * deja.  null = todas.  Los textos vienen del escritorio: los mismos
     * motivos y la misma cuenta que su pantalla de Quest nueva.
     */
    fun ponerPozo(spec: String, commander: Boolean, onListo: (InfoPozo?) -> Unit) {
        NeoThreads.onEngine {
            val p = forge.neo.ascent.AscentPool.parse(spec)
            pozo = p
            val info = if (p.isAll) null else runCatching {
                val modo = if (commander) forge.neo.ascent.AscentRun.Mode.COMMANDER
                    else forge.neo.ascent.AscentRun.Mode.STANDARD
                val problema = p.problem(modo)
                when {
                    problema != null -> InfoPozo(forge.neo.NeoText.get(problema, forge.neo.ascent.AscentPool.MIN_CARDS), true)
                    !NeoQuest.hasPacks(p) -> InfoPozo(forge.neo.NeoText.get("questNew.cards.noPacks"), true)
                    else -> {
                        val cuenta = String.format(java.util.Locale.getDefault(), "%,d", p.spellCount())
                        InfoPozo(
                            if (commander) forge.neo.NeoText.get("questNew.cards.countCommander", cuenta, p.commanderCount())
                            else forge.neo.NeoText.get("questNew.cards.count", cuenta),
                            false,
                        )
                    }
                }
            }.getOrNull()
            NeoThreads.runLater { onListo(info) }
        }
    }

    /**
     * Empieza una aventura.
     *
     * @param indiceMazoSalida el preconstruido de [cargarMazosDeSalida], o -1
     *   para empezar con un pozo de cartas sueltas en vez de con un mazo.
     */
    fun empezar(
        nombre: String,
        commander: Boolean,
        dificultad: Int,
        indiceMazoSalida: Int,
        indiceMundo: Int,
        onListo: (String?) -> Unit,
    ) {
        NeoThreads.onEngine {
            val fallo = runCatching {
                val modalidad = if (commander) NeoQuest.Modalidad.COMMANDER else NeoQuest.Modalidad.ESTANDAR
                val nivel = NeoQuest.Dificultad.entries.getOrElse(dificultad) { NeoQuest.Dificultad.NORMAL }
                val mazo = mazosDeSalida.getOrNull(indiceMazoSalida)
                // En Commander, siempre el principal: ahi el mundo no cambia los
                // rivales y la pantalla ya no lo ofrece (igual que el escritorio).
                // Con un pozo, tambien: los dos dicen con que expansiones se juega.
                val mundo = if (commander || !pozo.isAll) QuestWorld.MAINWORLDNAME
                else mundos.getOrNull(indiceMundo)?.name ?: QuestWorld.MAINWORLDNAME
                NeoQuest.start(nombre, modalidad, nivel, mazo, mundo, pozo)
                forge.neo.quest.QuestLowLife.set(nombre, vidaBaja)
                forge.neo.quest.QuestRivalSets.set(nombre, rivalesConPozo)
                forge.neo.quest.QuestClassicRivals.set(nombre, rivalesClasicos)
                null
            }.getOrElse { t ->
                android.util.Log.e(TAG, "la aventura no se pudo empezar", t)
                t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje")
            }
            NeoThreads.runLater { onListo(fallo) }
        }
    }

    /**
     * Empieza una Quest de Commander **eligiendo solo el comandante**: el mazo
     * de salida se monta a su alrededor, flojo a proposito (casi todo comunes,
     * alguna infrecuente y rara).  Lo monta el escritorio,
     * `NeoCommanderDuels.starter`, regla 2.2: aqui no hay ni una carta elegida.
     *
     * Siempre en el mundo principal: en Commander el mundo no cambia los
     * rivales (el gestor de duelos de Commander de Forge no lo mira), asi que
     * la pantalla ni lo ofrece.
     *
     * @param indiceComandante de `AscentBridge.buscarComandantes`, o -1 para
     *   que salga uno al azar
     * @param onListo null si ha ido bien, o el fallo para ensenyar
     */
    fun empezarConComandante(
        nombre: String,
        dificultad: Int,
        indiceComandante: Int,
        onListo: (String?) -> Unit,
    ) {
        NeoThreads.onEngine {
            val fallo = runCatching {
                // Sin elegir: de los que dejan los filtros de color, si hay
                // (decision 670); si no, de todo el pozo como siempre.
                val cmd = AscentBridge.comandanteEn(indiceComandante)
                    ?: AscentBridge.comandanteDeColorAlAzar()
                    ?: forge.neo.ascent.AscentSeedDeck.randomCommander(pozo)
                val mazo = cmd?.let { forge.neo.quest.NeoCommanderDuels.starter(it) }
                if (mazo == null) {
                    // Mejor decirlo y quedarse en la pantalla que empezar con
                    // cartas sueltas y sin el comandante que se eligio.
                    forge.neo.android.ui.tr("No se ha podido montar el mazo de {0}. Prueba con otro comandante.", cmd?.name ?: "?")
                } else {
                    val nivel = NeoQuest.Dificultad.entries.getOrElse(dificultad) { NeoQuest.Dificultad.NORMAL }
                    NeoQuest.start(nombre, NeoQuest.Modalidad.COMMANDER, nivel, mazo, QuestWorld.MAINWORLDNAME, pozo)
                    forge.neo.quest.QuestLowLife.set(nombre, vidaBaja)
                    forge.neo.quest.QuestRivalSets.set(nombre, rivalesConPozo)
                    forge.neo.quest.QuestClassicRivals.set(nombre, rivalesClasicos)
                    null
                }
            }.getOrElse { t ->
                android.util.Log.e(TAG, "la aventura no se pudo empezar", t)
                t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje")
            }
            NeoThreads.runLater { onListo(fallo) }
        }
    }

    /**
     * Empieza una Quest **eligiendo solo los colores**, como en Ascenso
     * (decision 339, Discord: *"only choose the starting color just like
     * ascension ... too many option is not freeing"*).  Todo del escritorio,
     * regla 2.2: en Estandar el mazo flojo de 60 cartas
     * (`NeoQuest.colourStarter`), en Commander un comandante al azar de
     * exactamente esos colores (`NeoQuest.commanderOfColours`) con su mazo de
     * salida (`NeoCommanderDuels.starter`).
     *
     * @param mascara colores de `MagicColor`, 0 para que salgan al azar
     * @param indiceMundo como en [empezar]: solo en Estandar y sin pozo
     */
    fun empezarConColores(
        nombre: String,
        commander: Boolean,
        dificultad: Int,
        mascara: Int,
        indiceMundo: Int,
        onListo: (String?) -> Unit,
    ) {
        NeoThreads.onEngine {
            val fallo = runCatching {
                val nivel = NeoQuest.Dificultad.entries.getOrElse(dificultad) { NeoQuest.Dificultad.NORMAL }
                if (commander) {
                    val cmd = NeoQuest.commanderOfColours(mascara.toByte(), pozo)
                    val mazo = cmd?.let { forge.neo.quest.NeoCommanderDuels.starter(it) }
                    if (cmd == null) {
                        forge.neo.android.ui.tr("No hay ning\u00fan comandante de esos colores con estas expansiones. Prueba con otros.")
                    } else if (mazo == null) {
                        forge.neo.android.ui.tr("No se ha podido montar el mazo de {0}. Prueba con otro comandante.", cmd.name)
                    } else {
                        NeoQuest.start(nombre, NeoQuest.Modalidad.COMMANDER, nivel, mazo, QuestWorld.MAINWORLDNAME, pozo)
                        forge.neo.quest.QuestLowLife.set(nombre, vidaBaja)
                        forge.neo.quest.QuestRivalSets.set(nombre, rivalesConPozo)
                        forge.neo.quest.QuestClassicRivals.set(nombre, rivalesClasicos)
                        null
                    }
                } else {
                    val mundo = if (!pozo.isAll) QuestWorld.MAINWORLDNAME
                    else mundos.getOrNull(indiceMundo)?.name ?: QuestWorld.MAINWORLDNAME
                    // Con un mundo, el mazo sale de SUS expansiones y no de todas
                    // (decision 428, Discord 18-10-2026: Shandalar).
                    val mazo = NeoQuest.colourStarter(forge.neo.android.ui.tr("Mazo inicial"), mascara.toByte(),
                        forge.neo.quest.NeoQuestWorlds.starterPool(mundo, pozo))
                    if (mazo == null) {
                        forge.neo.android.ui.tr("No se ha podido montar un mazo con esos colores. Prueba con otros.")
                    } else {
                        NeoQuest.start(nombre, NeoQuest.Modalidad.ESTANDAR, nivel, mazo, mundo, pozo)
                        forge.neo.quest.QuestLowLife.set(nombre, vidaBaja)
                        forge.neo.quest.QuestRivalSets.set(nombre, rivalesConPozo)
                        forge.neo.quest.QuestClassicRivals.set(nombre, rivalesClasicos)
                        null
                    }
                }
            }.getOrElse { t ->
                android.util.Log.e(TAG, "la aventura no se pudo empezar", t)
                t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje")
            }
            NeoThreads.runLater { onListo(fallo) }
        }
    }

    /** De donde saldrian los sobres con lo elegido ahora (decision 872): el texto, del escritorio. */
    fun textoDeSobres(indiceMundo: Int, onListo: (String) -> Unit) {
        NeoThreads.onEngine {
            val texto = runCatching { forge.neo.quest.QuestSealedStart.describe(mundoDe(indiceMundo), pozo) }.getOrDefault("")
            NeoThreads.runLater { onListo(texto) }
        }
    }

    /** SOLO desde el hilo del motor.  Con un pozo, el principal: los dos dicen con que expansiones se juega. */
    private fun mundoDe(indice: Int): String =
        if (!pozo.isAll) QuestWorld.MAINWORLDNAME else mundos.getOrNull(indice)?.name ?: QuestWorld.MAINWORLDNAME

    /**
     * Empieza una Quest de Estandar **abriendo sobres**, como un sellado
     * (decision 872, Discord 24-12-2026).  Todo del escritorio
     * (`QuestSealedStart`): los seis sobres, el mazo de 40 y que lo abierto
     * entre en la coleccion.  Cuando esto contesta ya esta guardado: ensenyar
     * los sobres es solo ensenyarlos.
     */
    fun empezarConSobres(nombre: String, dificultad: Int, indiceMundo: Int, onListo: (Abierto?, String?) -> Unit) {
        NeoThreads.onEngine {
            var fallo: String? = null
            val abierto = runCatching {
                val mundo = mundoDe(indiceMundo)
                val s = forge.neo.quest.QuestSealedStart.open(mundo, pozo)
                if (s == null) {
                    fallo = forge.neo.NeoText.get("questNew.packs.failed")
                    return@runCatching null
                }
                val nivel = NeoQuest.Dificultad.entries.getOrElse(dificultad) { NeoQuest.Dificultad.NORMAL }
                NeoQuest.startSealed(nombre, nivel, s, mundo, pozo)
                forge.neo.quest.QuestLowLife.set(nombre, vidaBaja)
                forge.neo.quest.QuestRivalSets.set(nombre, rivalesConPozo)
                val cartas = s.cards.mapNotNull { runCatching { DeckLoader.retratarCarta(it) to it }.getOrNull() }
                Abierto(
                    que = "SOBRE",
                    pagado = 0,
                    cartas = cartas.map { it.first },
                    nuevas = cartas.map { true },
                    creditosRestantes = NeoQuest.credits(),
                    cantidad = forge.neo.quest.QuestSealedStart.PACKS,
                    titulo = s.openedTitle(),
                    valores = cartas.map { NeoQuestSell.priceOf(it.second) },
                    nota = s.openedDetail(),
                )
            }.getOrElse { t ->
                android.util.Log.e(TAG, "la aventura no se pudo empezar con sobres", t)
                fallo = t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje")
                null
            }
            NeoThreads.runLater { onListo(abierto, fallo) }
        }
    }

    // ==================================================================
    //  El cuartel general
    // ==================================================================

    private var duelosActuales: List<QuestEventDuel> = emptyList()
    private var desafiosActuales: List<QuestEventChallenge> = emptyList()
    private var mazosActuales: List<Deck> = emptyList()

    /**
     * TODO el cuartel general de una vez.
     *
     * Una sola pasada y no un metodo por dato: cada uno de estos numeros toca
     * el motor, y con seis llamadas sueltas la pantalla se pintaria seis veces
     * con datos de momentos distintos.  Es ademas lo que hace el escritorio
     * (`QuestScreen` se reconstruye entero al volver a el) y por lo mismo.
     */
    fun cuartel(onListo: (Cuartel?) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching { construirCuartel() }.getOrElse {
                android.util.Log.e(TAG, "no se ha podido leer el cuartel general", it)
                null
            }
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /** SOLO desde el hilo del motor. */
    private fun construirCuartel(): Cuartel? {
        if (!NeoQuest.isActive()) return null

        duelosActuales = runCatching { NeoQuest.duels() }.getOrDefault(emptyList())
        desafiosActuales = runCatching { NeoQuest.challenges() }.getOrDefault(emptyList())
        mazosActuales = runCatching { NeoQuest.decks() }.getOrDefault(emptyList())

        val elegido = runCatching { NeoQuest.currentDeck() }.getOrNull()

        return Cuartel(
            nombre = NeoQuest.name().orEmpty(),
            commander = NeoQuest.modalidad() == NeoQuest.Modalidad.COMMANDER,
            mundo = runCatching { NeoQuest.worldLabel(NeoQuestWorlds.current()) }.getOrDefault(""),
            puedeViajar = runCatching { NeoQuest.chosenSets() == null }.getOrDefault(true),
            creditos = NeoQuest.credits(),
            nivel = NeoQuest.level(),
            rango = runCatching { NeoQuest.rankLabel() }.getOrDefault(""),
            victorias = NeoQuest.wins(),
            derrotas = NeoQuest.losses(),
            vidas = runCatching { NeoQuest.life() }.getOrDefault(20),
            cartasTotales = runCatching { NeoQuest.collectionSize() }.getOrDefault(0),
            cartasDistintas = runCatching { NeoQuest.collection()?.countDistinct() ?: 0 }.getOrDefault(0),
            progresoMundo = runCatching { forge.neo.quest.NeoQuestCollection.worldProgress() }.getOrNull(),
            mazoActual = elegido?.name,
            problemaMazo = runCatching { NeoQuest.problemWith(elegido) }.getOrNull(),
            nivelRival = runCatching { NeoQuest.tierLabel() }.getOrDefault(""),
            victoriasParaSubirRival = runCatching { NeoQuest.winsToNextTier() }.getOrDefault(0),
            duelos = duelosActuales.mapIndexed { i, d -> retratarRival(i, d, false) },
            desafios = desafiosActuales.mapIndexed { i, c -> retratarRival(i, c, true) },
            victoriasParaDesafio = runCatching { NeoQuest.winsToNextChallenge() }.getOrDefault(0),
            victoriasPorDesafio = runCatching { NeoQuest.winsPerChallenge() }.getOrDefault(0),
            desbloqueo = QuestUnlockBridge.lineaDelCuartel(),
            rotacion = RotacionBridge.lineaDelCuartel(),
            desbloqueos = runCatching { forge.neo.quest.NeoQuestUnlock.tokens() }.getOrDefault(0),
            mazos = mazosActuales.map { retratarMazo(it, it.name == elegido?.name) },
            sobreDelDia = runCatching {
                if (forge.neo.quest.NeoDailyPack.available()) forge.neo.quest.NeoDailyPack.todaysEdition()?.name else null
            }.getOrNull(),
            paraTusMazos = runCatching { NeoQuestShop.wantedInShop() }.getOrDefault(0),
        )
    }

    /**
     * Abre el sobre del dia (decision 353): la logica es la del jar
     * (`NeoDailyPack`, la misma que el escritorio), y lo que sale se ensenya
     * como un sobre de la tienda.  Null si ya no habia (un segundo toque).
     */
    /**
     * Por que no salio el ultimo sobre del dia, en una linea tecnica, o null.
     * Va debajo del aviso: en Android no hay registro que mandar (Discord,
     * 21-10-2026), y con una captura de esto se sabe que ha pasado.
     */
    @Volatile var falloSobreDelDia: String? = null
        private set

    /**
     * El ultimo `abrirSobreDelDia` no dio nada porque el de hoy YA estaba abierto
     * (decision 550): un toque que llego con la fila todavia puesta.  No es un
     * fallo, y avisar de uno tapaba el sobre recien abierto.
     */
    @Volatile var yaAbiertoHoy = false
        private set

    fun abrirSobreDelDia(onListo: (Abierto?) -> Unit) {
        NeoThreads.onEngine {
            falloSobreDelDia = null
            val abierto = runCatching {
                val c = forge.neo.quest.NeoDailyPack.claim() ?: return@runCatching null
                val cartas = c.opened.cards.orEmpty()
                val buenas = ArrayList<forge.item.PaperCard>()
                val retratadas = cartas.mapNotNull { carta ->
                    runCatching { DeckLoader.retratarCarta(carta) to c.opened.isNew(carta) }
                        .onSuccess { buenas += carta }.getOrNull()
                }
                val (faltaEn, aviso) = faltas(c.opened, buenas)
                Abierto(
                    faltaEn = faltaEn,
                    avisoMazos = aviso,
                    valores = buenas.map { NeoQuestSell.priceOf(it) },
                    que = "SOBRE",
                    pagado = 0,
                    cartas = retratadas.map { it.first },
                    nuevas = retratadas.map { it.second },
                    creditosRestantes = NeoQuest.credits(),
                    titulo = forge.neo.NeoText.get("daily.openedTitle", c.edition.name),
                )
            }.getOrElse {
                android.util.Log.e(TAG, "el sobre del dia no se ha podido abrir", it)
                falloSobreDelDia = forge.neo.quest.NeoDailyPack.lastFailure() ?: it.toString()
                null
            }
            if (abierto == null && falloSobreDelDia == null) {
                falloSobreDelDia = forge.neo.quest.NeoDailyPack.lastFailure()
            }
            yaAbiertoHoy = abierto == null && !forge.neo.quest.NeoDailyPack.available()
            NeoThreads.runLater { onListo(abierto) }
        }
    }

    /** SOLO desde el hilo del motor. */
    private fun retratarRival(indice: Int, evento: QuestEvent, esDesafio: Boolean): Rival {
        val desafio = evento as? QuestEventChallenge
        // ⚠️ AL DUELO SORPRESA NO SE LE PREGUNTA LA CARA, y no es un detalle:
        // su mazo **es el de otro rival prestado** (`getRandomOpponent` copia
        // el `eventDeck` del que le toque al barajar), asi que ensenyar una
        // carta suya seria decir algo falso - te presentaria un mazo verde y
        // jugarias contra otra cosa.  Lo dice el javadoc de `DuelFace` y hay
        // que respetarlo.
        //
        // Se reconoce por el TITULO porque es como lo marca el motor:
        // `QuestEventDuel.getRandomOpponent` hace `setTitle("Random Opponent")`
        // literal, en los cuatro gestores de duelos que existen.
        val esSorpresa = !esDesafio && runCatching { NeoQuest.isSurprise(evento) }.getOrDefault(false)
        return Rival(
            indice = indice,
            // Traducidos donde el texto es NUESTRO o de codigo de Forge (el
            // sorpresa, los mazos de Commander generados); los de los ficheros
            // de duelo son ambientacion y se quedan.  Ver NeoQuest.titleOf.
            titulo = runCatching { NeoQuest.titleOf(evento) }.getOrDefault(evento.title.orEmpty()),
            descripcion = runCatching { NeoQuest.descriptionOf(evento) }.getOrDefault(evento.description.orEmpty()),
            // Traducida con las MISMAS claves que el escritorio (NeoText,
            // del jar): antes salia el `title` del motor, "easy" en ingles
            // tambien con la interfaz en castellano.  Y el sorpresa dice
            // SORPRESA, no su nivel: el motor no lo ensenya (showDifficulty).
            dificultad = runCatching {
                if (esSorpresa || (evento as? QuestEventDuel)?.showDifficulty() == false) {
                    forge.neo.NeoText.get("quest.surprise")
                } else {
                    forge.neo.NeoText.get(when (evento.difficulty) {
                        forge.gamemodes.quest.QuestEventDifficulty.MEDIUM -> "quest.diff.medium"
                        forge.gamemodes.quest.QuestEventDifficulty.HARD -> "quest.diff.hard"
                        forge.gamemodes.quest.QuestEventDifficulty.EXPERT -> "quest.diff.expert"
                        forge.gamemodes.quest.QuestEventDifficulty.WILD -> "quest.diff.wild"
                        else -> "quest.diff.easy"
                    })
                }
            }.getOrDefault(""),
            nivel = when (evento.difficulty) {
                forge.gamemodes.quest.QuestEventDifficulty.MEDIUM -> 1
                forge.gamemodes.quest.QuestEventDifficulty.HARD -> 2
                forge.gamemodes.quest.QuestEventDifficulty.EXPERT -> 3
                forge.gamemodes.quest.QuestEventDifficulty.WILD -> 4
                else -> 0
            },
            cara = if (esSorpresa) null else runCatching {
                DuelFace.of(evento)?.let { DeckLoader.retratarCarta(it) }
            }.getOrNull(),
            esDesafio = esDesafio,
            unaSolaVez = desafio != null && !desafio.isRepeatable,
            recompensa = if (desafio != null) {
                tr("{0} cr\u00e9ditos", desafio.creditsReward)
            } else {
                // Lo que da ganar el duelo (decision 435, `NeoQuest.duelCredits`
                // del jar, la cuenta del motor): mas dificil, mas creditos.  Al
                // sorpresa no se le pone cifra (diria su nivel), solo que paga
                // el doble.  Mismos textos que el escritorio.
                runCatching {
                    val cr = NeoQuest.duelCredits(evento as QuestEventDuel)
                    when {
                        cr <= 0 -> ""
                        esSorpresa -> forge.neo.NeoText.get("quest.duelReward.surprise")
                        else -> forge.neo.NeoText.get("quest.duelReward", cr)
                    }
                }.getOrDefault("")
            },
        )
    }

    /** SOLO desde el hilo del motor. */
    private fun retratarMazo(deck: Deck, elegido: Boolean, sinProblema: Boolean = false): MazoBrief {
        val comandantes = runCatching { deck.commanders }.getOrDefault(emptyList())
        val cara: PaperCard? = comandantes.firstOrNull() ?: runCatching { forge.neo.deck.DeckCover.of(deck) }.getOrNull()
        var mascara = 0
        for (c in comandantes) mascara = mascara or c.rules.colorIdentity.color.toInt()
        if (comandantes.isEmpty() && cara != null) {
            mascara = runCatching { cara.rules.colorIdentity.color.toInt() }.getOrDefault(0)
        }
        return MazoBrief(
            nombre = deck.name.orEmpty(),
            cartas = runCatching { deck.main.countAll() }.getOrDefault(0),
            cara = cara?.let { runCatching { DeckLoader.retratarCarta(it) }.getOrNull() },
            colores = mascara,
            elegido = elegido,
            problema = if (sinProblema) null else runCatching { NeoQuest.problemWith(deck) }.getOrNull(),
        )
    }

    // ==================================================================
    //  Los mazos de la aventura
    // ==================================================================

    fun elegirMazo(nombre: String, onListo: () -> Unit) {
        NeoThreads.onEngine {
            runCatching { NeoQuest.setCurrentDeck(nombre) }
            NeoThreads.runLater { onListo() }
        }
    }

    /**
     * TUS SOBRES JUMPSTART, por separado (decision 518, Discord: *"Could there
     * be a way to be able to choose each jumpstart deck (by theme?) ... and
     * combine them for a new deck"*).  `NeoQuestJumpstart` del jar.
     */
    data class SobreJumpstart(val tema: String, val cartas: Int)

    private var sobresJumpstartLeidos: List<forge.neo.quest.NeoQuestJumpstart.Pack> = emptyList()

    fun sobresJumpstart(onListo: (List<SobreJumpstart>) -> Unit) {
        NeoThreads.onEngine {
            val p = runCatching { forge.neo.quest.NeoQuestJumpstart.packs() }.getOrDefault(emptyList())
            sobresJumpstartLeidos = p
            NeoThreads.runLater { onListo(p.map { SobreJumpstart(it.theme(), it.cards().size) }) }
        }
    }

    /** Monta el mazo con los sobres [a] y [b] y lo deja elegido.  Su nombre, o null. */
    fun montarJumpstart(a: Int, b: Int, onListo: (String?) -> Unit) {
        NeoThreads.onEngine {
            val p = sobresJumpstartLeidos
            val nombre = if (a in p.indices && b in p.indices) {
                runCatching { forge.neo.quest.NeoQuestJumpstart.buildDeck(p[a], p[b]) }.getOrNull()
            } else null
            NeoThreads.runLater { onListo(nombre) }
        }
    }

    /** Una copia del mazo con un nombre libre (decision 381).  Null si no se ha podido. */
    fun duplicarMazo(nombre: String, onListo: (String?) -> Unit) {
        NeoThreads.onEngine {
            val copia = runCatching { NeoQuest.duplicateDeck(nombre) }.getOrNull()
            NeoThreads.runLater { onListo(copia) }
        }
    }

    /**
     * COMO ESTA CADA CARTA DEL BOTIN en tu coleccion (decision 387; Discord:
     * *"check if you already own these card ... and the option to sell them"*):
     * cuantas tienes (por nombre) y si se puede vender una ahi mismo.  Lo que
     * usa un mazo no se vende.  Es `NeoQuestHaul` del jar, el mismo del
     * escritorio.
     */
    data class EnBotin(val tienes: Int, val vendible: Boolean, val enMazo: Boolean, val precio: Int)

    private var botinAbierto: forge.neo.quest.NeoQuestHaul? = null

    fun estadoDelBotin(cartas: List<PaperCard>, nuevo: Boolean, onListo: (List<EnBotin>) -> Unit) {
        NeoThreads.onEngine {
            val estado = runCatching {
                val h = botinAbierto.takeIf { !nuevo } ?: forge.neo.quest.NeoQuestHaul().also { botinAbierto = it }
                cartas.map { EnBotin(h.ownedByName(it), h.canSell(it), h.keptForDecks(it), h.price(it)) }
            }.getOrDefault(emptyList())
            NeoThreads.runLater { onListo(estado) }
        }
    }

    /** Vende UNA copia desde el botin.  Devuelve lo cobrado, la linea de lo vendido y los creditos. */
    fun venderDelBotin(carta: PaperCard, onListo: (cobrado: Int, linea: String?, creditos: Long) -> Unit) {
        NeoThreads.onEngine {
            val h = botinAbierto
            val cobrado = runCatching { h?.sell(carta) ?: 0 }.getOrDefault(0)
            val linea = h?.takeIf { it.sold() > 0 }?.let {
                forge.neo.NeoText.get("haul.sold", it.sold(), it.earned(), it.credits())
            }
            val creditos = runCatching { NeoQuest.credits() }.getOrDefault(0L)
            NeoThreads.runLater { onListo(cobrado, linea, creditos) }
        }
    }

    fun borrarMazo(nombre: String, onListo: (Boolean) -> Unit) {
        NeoThreads.onEngine {
            val ok = runCatching { NeoQuest.deleteDeck(nombre) }.getOrDefault(false)
            NeoThreads.runLater { onListo(ok) }
        }
    }

    /**
     * Monta un mazo con lo que tengas y lo deja elegido.
     *
     * Sin esto la aventura no arranca cuando se empieza con un pozo suelto:
     * trescientas cartas y ningun mazo, y sin mazo no hay duelo.  Lo monta el
     * motor con TU coleccion (`SealedDeckBuilder` o el de Commander); aqui no
     * se elige ni una carta.
     */
    /**
     * Montar uno con lo que tengo (decision 474).  [indice] es uno de
     * [candidatosComandante], o null para uno al azar; una carta por nombre y
     * hasta 99 con basicas, lo hace el jar (`NeoQuest.buildStarterDeck`).
     */
    fun montarMazoAutomatico(nombre: String, indice: Int? = null, onListo: (String?) -> Unit) {
        NeoThreads.onEngine {
            val elegido = indice?.let { candidatosActuales.getOrNull(it) }
            val hecho = runCatching { NeoQuest.buildStarterDeck(nombre, elegido) }
                .onFailure { android.util.Log.e(TAG, "montar con lo que tengo", it) }.getOrNull()
            NeoThreads.runLater { onListo(hecho?.name) }
        }
    }

    private var candidatosActuales: List<PaperCard> = emptyList()

    /** Los comandantes legales de tu coleccion, uno por nombre (decision 474). */
    fun candidatosComandante(onListo: (List<forge.neo.android.ui.CardBrief>) -> Unit) {
        NeoThreads.onEngine {
            val buenas = ArrayList<PaperCard>()
            val retratos = runCatching { NeoQuest.commanderCandidates() }.getOrDefault(emptyList())
                .mapNotNull { c -> runCatching { DeckLoader.retratarCarta(c) }.onSuccess { buenas += c }.getOrNull() }
            candidatosActuales = buenas
            NeoThreads.runLater { onListo(retratos) }
        }
    }

    /** El `DeckContext` de la aventura: catalogo = tu coleccion, cajon = sus mazos. */
    fun contextoDeMazos(onListo: (QuestDeckContext?, Int) -> Unit) {
        NeoThreads.onEngine {
            val ctx = runCatching { QuestDeckContext() }.getOrNull()
            val cuantas = ctx?.uniqueCount() ?: 0
            NeoThreads.runLater { onListo(ctx, cuantas) }
        }
    }

    /** Un nombre libre para un mazo nuevo, igual que hace el escritorio. */
    fun nombreLibreDeMazo(onListo: (String) -> Unit) {
        // En el idioma del jugador (decision 304): era "Mi mazo" a pelo, y en
        // ingles salia "Mi mazo 2" entre todo lo demas traducido.
        val base = tr("Mi mazo")
        NeoThreads.onEngine {
            val almacen = runCatching { NeoQuest.engine().myDecks }.getOrNull()
            var nombre = base
            if (almacen != null && almacen.contains(base)) {
                for (i in 2 until 500) {
                    if (!almacen.contains(base + " " + i)) {
                        nombre = base + " " + i
                        break
                    }
                }
            }
            NeoThreads.runLater { onListo(nombre) }
        }
    }

    // ==================================================================
    //  La coleccion
    // ==================================================================

    /** Una entrada de la coleccion: la carta, cuantas tienes y a cuanto se vende. */
    data class EnColeccion(
        val indice: Int,
        val carta: CardBrief,
        val copias: Int,
        val sobran: Int,
        val precioVenta: Int,
        /** La carta en papel, para ordenar por color con el criterio del jar (decision 889). */
        val papel: PaperCard,
        /**
         * Las copias que no usa NINGUN mazo tuyo: lo que se puede vender sin
         * romper uno (decision 306).  Se cuenta por impresion y con el mayor de
         * tus mazos, como el escritorio (`NeoQuestSell.notInDecks`).
         */
        val libres: Int = 0,
        val rareza: forge.card.CardRarity? = null,
        /**
         * Quien es esta carta aunque cambie la lista: [indice] se rehace en
         * cada lectura y, vendida la ultima copia de una, las de detras se
         * corren.  Lo elegido y el monton para vender se recuerdan por esto.
         */
        val clave: String = "",
        /** Las basicas no cambian de arte por aqui (decision 307): ver `NeoQuestArt.canChange`. */
        val basica: Boolean = false,
        /**
         * Donde se busca (decision 397): nombre, tipo y texto, en ingles y
         * traducidos, en minusculas.  Cada palabra tiene que estar, en el
         * orden que sea (`forge.neo.deck.SearchTerms`).
         */
        val busqueda: String = "",
        /** Para los filtros de tipo y coste, como el constructor (decision 397). */
        val tipos: Set<forge.card.CardType.CoreType> = emptySet(),
        val cmc: Int = 0,
        /** Si es del mundo en que estas, por nombre (decision 791). */
        val delMundo: Boolean = false,
    )

    /**
     * Cuantas copias de una impresion se guardan antes de que "sobren" (4, o 1
     * en Commander): lo dice la coleccion cuando no sobra ninguna (decision 791).
     */
    @Volatile
    var copiasQueSeGuardan = 4
        private set

    private var coleccionActual: List<PaperCard> = emptyList()

    /** Nombre, tipo y texto de reglas, en ingles y traducidos, en minusculas (decision 397). */
    private fun textoDeBusqueda(carta: PaperCard): String = runCatching {
        val r = carta.rules
        listOf(
            carta.name,
            forge.neo.card.CardText.nameOf(carta),
            r?.type?.toString(),
            forge.neo.card.CardText.typeOf(carta),
            r?.oracleText,
            runCatching { forge.util.CardTranslation.getTranslatedOracle(carta.name) }.getOrNull(),
        ).filterNotNull().joinToString(" ").lowercase()
    }.getOrDefault(carta.name.lowercase())

    /** Lo que se pinta y se filtra de una carta, sin lo que es tuyo (copias, venta). */
    private fun retratarEntrada(carta: PaperCard, indice: Int) = EnColeccion(
        indice = indice,
        carta = DeckLoader.retratarCarta(carta),
        copias = 0,
        sobran = 0,
        precioVenta = 0,
        papel = carta,
        rareza = carta.rarity,
        clave = carta.name + "|" + carta.edition + "|" + carta.collectorNumber + (if (carta.isFoil) "|foil" else ""),
        basica = carta.isVeryBasicLand,
        busqueda = textoDeBusqueda(carta),
        tipos = runCatching { carta.rules.type.coreTypes.toSet() }.getOrDefault(emptySet()),
        cmc = runCatching { carta.rules.manaCost.cmc }.getOrDefault(0),
    )

    /**
     * Las que te FALTAN del mundo (decision 791), solo para mirarlas.
     *
     * Con indice -1 y 0 copias a proposito: todo lo que vende o cambia el arte
     * busca por indice en lo tuyo con `getOrNull`, asi que aunque una pantalla
     * se equivocara no venderia otra carta.
     */
    fun faltanDelMundo(onListo: (List<EnColeccion>) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching {
                forge.neo.quest.NeoQuestCollection.missingFromWorld().map { retratarEntrada(it, -1) }
            }.onFailure { android.util.Log.e(TAG, "no se ha podido leer lo que falta del mundo", it) }
                .getOrDefault(emptyList())
            val ordenada = fuera.sortedBy { it.carta.nombre.lowercase() }
            NeoThreads.runLater { onListo(ordenada) }
        }
    }

    fun coleccion(onListo: (List<EnColeccion>) -> Unit) {
        NeoThreads.onEngine {
            val fuera = ArrayList<EnColeccion>()
            val cartas = ArrayList<PaperCard>()
            runCatching {
                // Una vez por lectura, no una por carta (decision 306).
                val usadas = runCatching { NeoQuestSell.usedByDecks() }.getOrDefault(emptyMap())
                val delMundo = runCatching { forge.neo.quest.NeoQuestCollection.worldNames() }.getOrDefault(emptySet())
                copiasQueSeGuardan = runCatching { NeoQuestSell.regularKeep() }.getOrDefault(4)
                for (e in NeoQuest.collection()) {
                    val carta = e.key ?: continue
                    cartas.add(carta)
                    fuera.add(
                        retratarEntrada(carta, cartas.size - 1).copy(
                            copias = e.value,
                            sobran = NeoQuestSell.spareCopies(carta),
                            precioVenta = NeoQuestSell.priceOf(carta),
                            libres = NeoQuestSell.notInDecks(carta, usadas),
                            delMundo = carta.name in delMundo,
                        )
                    )
                }
            }.onFailure { android.util.Log.e(TAG, "no se ha podido leer la coleccion", it) }
            coleccionActual = cartas
            val ordenada = fuera.sortedBy { it.carta.nombre.lowercase() }
            NeoThreads.runLater { onListo(ordenada) }
        }
    }

    /** Vende N copias de una carta de la coleccion. @return lo cobrado */
    fun venderCarta(indice: Int, cuantas: Int, onListo: (Int, Long) -> Unit) {
        NeoThreads.onEngine {
            val carta = coleccionActual.getOrNull(indice)
            val cobrado = if (carta == null) 0 else runCatching {
                NeoQuestSell.sellOne(carta, cuantas)
            }.getOrDefault(0)
            val quedan = runCatching { NeoQuest.credits() }.getOrDefault(0L)
            NeoThreads.runLater { onListo(cobrado, quedan) }
        }
    }

    /** Que sobraria y cuanto darian, SIN vender nada. */
    fun previoDeRepetidas(onListo: (copias: Int, creditos: Int) -> Unit) {
        NeoThreads.onEngine {
            val previo = runCatching { NeoQuestSell.preview() }.getOrNull()
            val copias = previo?.copies ?: 0
            val creditos = previo?.credits ?: 0
            NeoThreads.runLater { onListo(copias, creditos) }
        }
    }

    // ==================================================================
    //  Cambiar el arte, pagando (decision 307)
    // ==================================================================

    /**
     * Las impresiones de una carta de tu coleccion para cambiarle el arte: la
     * tuya la primera (id 0) y luego las demas, con lo que cuesta cada copia.
     * Cuales y cuanto lo decide `NeoQuestArt`, del escritorio.
     */
    data class ArtesDeCarta(
        val nombre: String,
        /** Cuantas copias tienes de la impresion de partida. */
        val copias: Int,
        val impresiones: List<DeckEditorBridge.Impresion>,
        /** Lo que cuesta una copia de cada una, por id (0 para la tuya). */
        val precios: List<Int>,
    )

    /** La carta a la que se le cambia el arte y sus impresiones: por CARTA, no por indice. */
    private var arteDe: PaperCard? = null
    private var artesActuales: List<PaperCard> = emptyList()

    fun artesDe(indice: Int, onListo: (ArtesDeCarta?) -> Unit) {
        NeoThreads.onEngine {
            val carta = coleccionActual.getOrNull(indice)
            val res = carta?.let { c ->
                runCatching {
                    val todas = listOf(c) + forge.neo.quest.NeoQuestArt.printingsOf(c)
                    arteDe = c
                    artesActuales = todas
                    val precios = todas.map { if (it == c) 0 else forge.neo.quest.NeoQuestArt.priceOf(it) }
                    ArtesDeCarta(
                        nombre = c.name,
                        copias = NeoQuestSell.owned(c),
                        impresiones = todas.mapIndexed { i, p ->
                            DeckEditorBridge.Impresion(
                                i, DeckLoader.retratarCarta(p),
                                (if (i == 0) tr("Tu arte") else tr("{0} cr. por copia", precios[i])) +
                                    "\n" + rotuloDeEdicion(p),
                                i == 0,
                                fullArt = runCatching { forge.neo.deck.FullArt.`is`(p) }.getOrDefault(false),
                            )
                        },
                        precios = precios,
                    )
                }.onFailure { android.util.Log.e(TAG, "no se pueden leer los artes", it) }.getOrNull()
            }
            NeoThreads.runLater { onListo(res) }
        }
    }

    /** "FRA - Reality Fracture - 267". */
    private fun rotuloDeEdicion(c: PaperCard): String {
        val nombre = runCatching { forge.model.FModel.getMagicDb().editions.get(c.edition)?.name }.getOrNull()
        return listOfNotNull(c.edition, nombre?.takeIf { it != c.edition }, c.collectorNumber.takeIf { !it.isNullOrEmpty() })
            .joinToString(" \u00b7 ")
    }

    /**
     * Cambia [copias] copias al arte [id] de lo ultimo pedido con [artesDe].
     * Cobra y toca los mazos `NeoQuestArt.change`.  @return lo cobrado, o -1.
     */
    fun cambiarArte(id: Int, copias: Int, onListo: (cobrado: Int, quedan: Long) -> Unit) {
        NeoThreads.onEngine {
            val de = arteDe
            val a = artesActuales.getOrNull(id)
            val cobrado = if (de == null || a == null || a == de) -1
            else runCatching { forge.neo.quest.NeoQuestArt.change(de, a, copias) }.getOrDefault(-1)
            val quedan = runCatching { NeoQuest.credits() }.getOrDefault(0L)
            NeoThreads.runLater { onListo(cobrado, quedan) }
        }
    }

    /**
     * Vende un LOTE: por cada carta (su [EnColeccion.indice]), cuantas copias.
     * Decision 306.  Cobra el motor en una sola pasada y guarda una vez
     * (`NeoQuestSell.sell`), igual que el escritorio.
     */
    fun venderLote(plan: Map<Int, Int>, onListo: (copias: Int, creditos: Int, quedan: Long) -> Unit) {
        NeoThreads.onEngine {
            val porCarta = LinkedHashMap<PaperCard, Int>()
            for ((indice, cuantas) in plan) {
                val carta = coleccionActual.getOrNull(indice) ?: continue
                if (cuantas > 0) porCarta[carta] = cuantas
            }
            val vendido = runCatching { NeoQuestSell.sell(porCarta) }.getOrNull()
            val quedan = runCatching { NeoQuest.credits() }.getOrDefault(0L)
            val copias = vendido?.copies ?: 0
            val creditos = vendido?.credits ?: 0
            NeoThreads.runLater { onListo(copias, creditos, quedan) }
        }
    }

    fun venderRepetidas(onListo: (copias: Int, creditos: Int, quedan: Long) -> Unit) {
        NeoThreads.onEngine {
            val vendido = runCatching { NeoQuestSell.sell() }.getOrNull()
            val quedan = runCatching { NeoQuest.credits() }.getOrDefault(0L)
            val copias = vendido?.copies ?: 0
            val creditos = vendido?.credits ?: 0
            NeoThreads.runLater { onListo(copias, creditos, quedan) }
        }
    }

    // ==================================================================
    //  La tienda
    // ==================================================================

    /** Una expansion de la que se puede abrir sobre. */
    data class EdicionBrief(
        val indice: Int,
        val codigo: String,
        val nombre: String,
        val anyo: String,
        val precio: Int,
        val puedoPagar: Boolean,
        /** Si ademas tiene sobre de colector, y lo que cuesta. */
        val colector: Boolean,
        val precioColector: Int,
        val puedoPagarColector: Boolean,
        val hojasDeArte: String,
    )

    /** Una carta suelta del mostrador. */
    data class EnVenta(
        val indice: Int,
        val carta: CardBrief,
        val precio: Int,
        val puedoPagar: Boolean,
        /** No tienes ninguna con este nombre (decision 255): lleva "Nueva". */
        val nueva: Boolean = false,
        /** Cuantas tienes ya, por nombre (decision 372): "Tienes 3". */
        val tienes: Int = 0,
        /**
         * Te falta en alguno de tus mazos (decision 377): "Para tu mazo", y sale
         * la primera.  Por CARTA, no por arte: la del mazo puede ser otra.
         */
        val paraTuMazo: Boolean = false,
        /** Para ordenar las sueltas (decision 477): rareza (5 mitica .. 1 comun) y coste de mana. */
        val rareza: Int = 0,
        val cmc: Int = 0,
    )

    /** Un mazo preconstruido o una caja del mostrador. */
    data class LoteEnVenta(
        val indice: Int,
        val nombre: String,
        val detalle: String,
        val precio: Int,
        val puedoPagar: Boolean,
        val cara: CardBrief?,
        // Solo los mazos de Commander (decision 287): su comandante (en tu
        // idioma, y por el se busca), de que set son, cuantas cartas traen y
        // cuantas de ellas aun no tienes.
        val comandante: String = "",
        val codigo: String = "",
        val cartas: Int = 0,
        val nuevas: Int = 0,
        // Cuantas veces lo has comprado ya en esta Quest (decision 552).  Desde
        // la 1.0.37: lo de antes no lo apuntaba nadie.
        val compradas: Int = 0,
    )

    /** Un drop de Secret Lair, con su nombre y sus cartas a la vista. */
    data class DropBrief(
        val indice: Int,
        val nombre: String,
        val precio: Int,
        val puedoPagar: Boolean,
        val cartas: List<CardBrief>,
    )

    data class Tienda(
        val creditos: Long,
        val ediciones: List<EdicionBrief>,
        val sueltas: List<EnVenta>,
        val precons: List<LoteEnVenta>,
        // Los mazos de Commander NO van aqui: se piden al abrir su pestanya
        // (mazosCommander), porque ponerles precio cuesta unos segundos.
        /** En una Quest de Estandar el comandante entra en el mazo: se avisa antes de comprar. */
        val comandanteAlMazo: Boolean = false,
        val cajas: List<LoteEnVenta>,
        val drops: List<DropBrief>,
        val precioSecretLair: Int,
        /** false en una Quest limitada a unas expansiones sin Secret Lair (decision 209). */
        val hayLair: Boolean = true,
        val puedoPagarSecretLair: Boolean,
        /** Los sobres Jumpstart (decision 446): un tema al azar por sobre. */
        val jumpstarts: List<LoteEnVenta> = emptyList(),
    )

    // ==================================================================
    //  Que puede salir en un sobre, y en que sobre sale una carta
    //  (decision 286, Discord: "preview the possible pulls from a pack, with
    //  a search function ... knowing where to pull for the cards I want").
    //  Todo sale de `forge.neo.quest.PackContents` del escritorio, por el jar.
    // ==================================================================

    /** Una carta que puede salir: su rareza (`PackContents.rarityRank`), cada cuanto y cuantas tienes. */
    data class Posible(
        val carta: CardBrief,
        val rareza: Int,
        val unaDeCada: Int,
        val tengo: Int,
        /** Nombre, nombre traducido y tipo, en minusculas: lo que mira el buscador. */
        val buscable: String,
        // Para los filtros de la enciclopedia (decision 310).  La identidad es
        // la de [carta] (`CardBrief.colores`).
        /** El color de la carta, como mascara de `Mana`. */
        val color: Int = 0,
        val tipos: Set<forge.card.CardType.CoreType> = emptySet(),
        val cmc: Int = 0,
        val rarezaReal: forge.card.CardRarity? = null,
        /** En un mazo ([Contenido.mazo]): cuantas copias trae. */
        val copias: Int = 0,
    )

    /** Lo que puede salir en un sobre de una expansion (o en su colector). */
    data class Contenido(
        val indice: Int,
        val nombre: String,
        val colector: Boolean,
        val hayColector: Boolean,
        val porSobre: Int,
        val cartas: List<Posible>,
        /** Cuantas trae un sobre de cada rareza: la suma de sus probabilidades. */
        val porRareza: Map<Int, Double>,
        /**
         * Las cartas de un MAZO preconstruido, no un sobre (decision 531,
         * Discord 27-10-2026: *"add the ability to see what cards come in a
         * deck/precon"*): copias en vez de probabilidades.
         */
        val mazo: Boolean = false,
    )

    /** Un sobre de la tienda donde sale la carta buscada. */
    data class Origen(val indice: Int, val unaDeCada: Int, val costePorCopia: Long)

    /** Donde sale una carta: los sobres (del mas barato para conseguirla al mas caro) y lo demas. */
    data class Donde(
        val nombre: String,
        val traducido: String,
        val cara: CardBrief?,
        val origenes: List<Origen>,
        val colectores: List<String>,
        /** Lo que cuesta en el mostrador de sueltas, si esta. */
        val precioSuelta: Int?,
        /** Una Quest que solo vende unas expansiones (lo dice el aviso cuando no sale). */
        val limitada: Boolean,
    )

    /** Las cartas que salen en algun sobre de la tienda (ingles, traducido), una vez por tienda. */
    @Volatile
    private var nombresEnSobres: List<Pair<String, String>>? = null

    fun queSale(indice: Int, colector: Boolean, onListo: (Contenido?) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching { contenido(indice, colector) }.getOrElse {
                android.util.Log.e(TAG, "no se ha podido leer lo que sale en el sobre", it)
                null
            }
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /**
     * Lo que puede salir en el sobre de una expansion POR SU CODIGO, fuera de la
     * tienda: el elegidor del sobre de premio (decision 459).  Sin colector.
     */
    fun queSaleDe(codigo: String, onListo: (Contenido?) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching {
                val e = forge.model.FModel.getMagicDb().editions.get(codigo)
                e?.let { contenidoDe(it, -1, false)?.copy(hayColector = false) }
            }.getOrElse {
                android.util.Log.e(TAG, "no se ha podido leer lo que sale en el sobre de " + codigo, it)
                null
            }
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /**
     * Las cartas que trae un mazo de la tienda (preconstruido o de Commander),
     * en el mismo visor que lo de un sobre.  `PackContents.ofDeck`, del jar.
     */
    fun cartasDelMazo(que: Compra, indice: Int, onListo: (Contenido?) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching {
                val p = (if (que == Compra.COMMANDER) mazosCommanderActuales else preconsActuales).getOrNull(indice)
                p?.deck?.let { contenidoDeMazo(NeoQuestShop.cleanDeckName(p.name), it, indice) }
            }.getOrElse {
                android.util.Log.e(TAG, "no se han podido leer las cartas del mazo", it)
                null
            }
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /** SOLO desde el hilo del motor. */
    private fun contenidoDeMazo(nombre: String, mazo: forge.deck.Deck, indice: Int): Contenido {
        val tengo = cuantasTengo()
        val pulls = PackContents.ofDeck(mazo)
        val porRareza = HashMap<Int, Double>()
        for (p in pulls) porRareza.merge(PackContents.rarityRank(p.card.rarity), p.perPack) { a, b -> a + b }
        val cartas = pulls.sortedWith(compareBy<PackContents.Pull>(
            { PackContents.rarityRank(it.card.rarity) }, { -it.perPack }, { it.card.name },
        )).map { p ->
            val traducido = runCatching { forge.util.CardTranslation.getTranslatedName(p.card.name) }.getOrDefault(p.card.name)
            Posible(
                carta = DeckLoader.retratarCarta(p.card),
                rareza = PackContents.rarityRank(p.card.rarity),
                unaDeCada = 1,
                tengo = tengo[p.card.name] ?: 0,
                buscable = (p.card.name + " " + traducido + " " +
                    (runCatching { p.card.rules.type.toString() }.getOrDefault(""))).lowercase(),
                color = runCatching { p.card.rules.color.color.toInt() }.getOrDefault(0),
                tipos = runCatching { p.card.rules.type.coreTypes.toSet() }.getOrDefault(emptySet()),
                cmc = runCatching { p.card.rules.manaCost.cmc }.getOrDefault(0),
                rarezaReal = p.card.rarity,
                copias = Math.round(p.perPack).toInt(),
            )
        }
        return Contenido(
            indice = indice,
            nombre = nombre,
            colector = false,
            hayColector = false,
            porSobre = cartas.sumOf { it.copias },
            cartas = cartas,
            porRareza = porRareza,
            mazo = true,
        )
    }

    /** SOLO desde el hilo del motor. */
    private fun contenido(indice: Int, colector: Boolean): Contenido? {
        val e = edicionesActuales.getOrNull(indice) ?: return null
        return contenidoDe(e, indice, colector)
    }

    /** SOLO desde el hilo del motor. */
    internal fun contenidoDe(e: forge.card.CardEdition, indice: Int, colector: Boolean,
                             coleccion: Map<String, Int>? = null): Contenido? {
        val pulls = if (colector) PackContents.ofCollector(e) else PackContents.of(e)
        // Sin decir otra cosa, lo que tienes en la Quest; la Liga trae la suya (decision 921).
        val tengo = coleccion ?: cuantasTengo()
        val porRareza = HashMap<Int, Double>()
        for (p in pulls) {
            porRareza.merge(PackContents.rarityRank(p.card.rarity), p.perPack) { a, b -> a + b }
        }
        val cartas = pulls.sortedWith(compareBy<PackContents.Pull>(
            { PackContents.rarityRank(it.card.rarity) }, { -it.perPack }, { it.card.name },
        )).map { p ->
            val traducido = runCatching {
                forge.util.CardTranslation.getTranslatedName(p.card.name)
            }.getOrDefault(p.card.name)
            Posible(
                carta = DeckLoader.retratarCarta(p.card),
                rareza = PackContents.rarityRank(p.card.rarity),
                unaDeCada = p.oneIn,
                tengo = tengo[p.card.name] ?: 0,
                buscable = (p.card.name + " " + traducido + " " +
                    (runCatching { p.card.rules.type.toString() }.getOrDefault(""))).lowercase(),
                color = runCatching { p.card.rules.color.color.toInt() }.getOrDefault(0),
                tipos = runCatching { p.card.rules.type.coreTypes.toSet() }.getOrDefault(emptySet()),
                cmc = runCatching { p.card.rules.manaCost.cmc }.getOrDefault(0),
                rarezaReal = p.card.rarity,
            )
        }
        val muestra = if (colector) NeoQuestShop.collectorBooster(e) else NeoQuestShop.boosterOf(e)
        return Contenido(
            indice = indice,
            nombre = e.name.orEmpty(),
            colector = colector,
            hayColector = runCatching { NeoQuestShop.artSheetsOf(e).isNotEmpty() }.getOrDefault(false),
            porSobre = muestra?.totalCards ?: 0,
            cartas = cartas,
            porRareza = porRareza,
        )
    }

    /** Cuantas tienes de cada carta, por nombre (como cuenta la tienda lo que es nuevo). */
    private fun cuantasTengo(): Map<String, Int> {
        val fuera = HashMap<String, Int>()
        runCatching {
            for (e in NeoQuest.collection()) {
                fuera.merge(e.key.name, e.value) { a, b -> a + b }
            }
        }
        return fuera
    }

    /** Las cartas que salen en algun sobre de la tienda, para sugerir mientras se escribe. */
    fun nombresEnSobres(onListo: (List<Pair<String, String>>) -> Unit) {
        nombresEnSobres?.let { onListo(it); return }
        NeoThreads.onEngine {
            val lista = runCatching {
                PackContents.namesIn(edicionesActuales, NeoQuestShop.collectorEditions()).map { n ->
                    n to runCatching { forge.util.CardTranslation.getTranslatedName(n) }.getOrDefault(n)
                }
            }.getOrDefault(emptyList())
            nombresEnSobres = lista
            NeoThreads.runLater { onListo(lista) }
        }
    }

    fun dondeSale(nombre: String, onListo: (Donde?) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching { donde(nombre) }.getOrElse {
                android.util.Log.e(TAG, "no se ha podido buscar donde sale $nombre", it)
                null
            }
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /** SOLO desde el hilo del motor. */
    private fun donde(nombre: String): Donde {
        val fuentes = PackContents.whereIs(nombre, edicionesActuales, NeoQuestShop.collectorEditions())
        val origenes = ArrayList<Origen>()
        val colectores = ArrayList<String>()
        var cara: PaperCard? = null
        var mejor = Double.MAX_VALUE
        for (s in fuentes) {
            if (s.isCollector) {
                colectores.add(s.edition.name.orEmpty())
                continue
            }
            val i = edicionesActuales.indexOf(s.edition)
            if (i < 0 || s.pull.perPack <= 0) continue
            // Lo que cuesta de media UNA COPIA: el precio del sobre entre
            // cuantas trae.  El mas probable era Alpha, a 75.000 el sobre.
            val coste = NeoQuestShop.priceOf(NeoQuestShop.boosterOf(s.edition)) / s.pull.perPack
            origenes.add(Origen(i, s.pull.oneIn, Math.round(coste)))
            if (coste < mejor) {
                mejor = coste
                cara = s.pull.card
            }
        }
        origenes.sortBy { it.costePorCopia }
        val suelta = sueltasActuales.firstOrNull { it.name == nombre }
        val carta = cara ?: runCatching {
            forge.model.FModel.getMagicDb().commonCards.getCard(nombre)
        }.getOrNull()
        return Donde(
            nombre = nombre,
            traducido = runCatching { forge.util.CardTranslation.getTranslatedName(nombre) }.getOrDefault(nombre),
            cara = carta?.let { DeckLoader.retratarCarta(it) },
            origenes = origenes,
            colectores = colectores,
            precioSuelta = suelta?.let { NeoQuestShop.priceOfCard(it) },
            limitada = NeoQuest.chosenSets() != null || NeoQuest.worldSets() != null,
        )
    }

    private var edicionesActuales: List<CardEdition> = emptyList()
    private var sueltasActuales: List<PaperCard> = emptyList()
    private var preconsActuales: List<PreconDeck> = emptyList()
    /** Los sobres Jumpstart (decision 446), en el orden en que se ensenyan. */
    private var jumpstartsActuales: List<forge.neo.quest.NeoJumpstart.Product> = emptyList()
    private var mazosCommanderActuales: List<PreconDeck> = emptyList()
    private var cajasActuales: List<SealedProduct> = emptyList()
    private var dropsActuales: List<SecretLairDrops.Drop> = emptyList()

    fun tienda(onListo: (Tienda?) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching { construirTienda() }.getOrElse {
                android.util.Log.e(TAG, "no se ha podido montar la tienda", it)
                null
            }
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /**
     * Los mazos de Commander (decision 287, Discord: "where are the commander
     * sets in quest?"): los 179 de Forge, enteros, con el precio de sus cartas
     * sueltas rebajado.  Todo lo decide `NeoQuestShop`, por el jar.
     *
     * **Aparte de [tienda], y solo al abrir su pestanya**: ponerles precio
     * recorre ~18.000 cartas y en el emulador eran 4 s mas de "Montando el
     * mostrador" para todo el que entra a comprar un sobre.  Es lo que hace el
     * escritorio, que monta cada pestanya al abrirla.
     */
    fun mazosCommander(onListo: (List<LoteEnVenta>) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching { construirMazosCommander() }.getOrElse {
                android.util.Log.e(TAG, "no se han podido montar los mazos de Commander", it)
                emptyList()
            }
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /** SOLO desde el hilo del motor. */
    private fun construirMazosCommander(): List<LoteEnVenta> {
        if (!NeoQuest.isActive()) return emptyList()
        val t0 = System.nanoTime()
        val creditos = NeoQuest.credits()
        val tengo = runCatching { forge.neo.quest.NeoQuestCollection.ownedNames() }.getOrDefault(emptySet())
        mazosCommanderActuales = runCatching { NeoQuestShop.commanderDecks() }.getOrDefault(emptyList())
        val fuera = mazosCommanderActuales.mapIndexed { i, p ->
            val precio = NeoQuestShop.commanderDeckPrice(p)
            val pool = p.deck?.allCardsInASinglePool
            LoteEnVenta(
                indice = i,
                nombre = NeoQuestShop.cleanDeckName(p.name),
                detalle = "",
                precio = precio,
                puedoPagar = creditos >= precio,
                cara = runCatching { NeoQuestShop.faceOf(p)?.let { DeckLoader.retratarCarta(it) } }.getOrNull(),
                comandante = runCatching {
                    p.deck.commanders.joinToString(" + ") { forge.neo.card.CardText.nameOf(it) }
                }.getOrDefault(""),
                codigo = p.edition.orEmpty(),
                cartas = pool?.countAll() ?: 0,
                nuevas = pool?.map { it.key.name }?.toSet()?.count { it !in tengo } ?: 0,
                compradas = forge.neo.quest.QuestPurchases.count(p),
            )
        }
        android.util.Log.i(TAG, "[tienda] mazos de Commander: " + fuera.size + " en " +
            (System.nanoTime() - t0) / 1_000_000 + " ms")
        return fuera
    }

    /** SOLO desde el hilo del motor. */
    private fun construirTienda(): Tienda? {
        if (!NeoQuest.isActive()) return null
        // Gancho de prueba (decision 287): solo con un adb explicito.
        Pruebas.tomarCreditosQuest().let { if (it > 0) NeoQuest.engine().assets.addCredits(it.toLong()) }
        val creditos = NeoQuest.credits()

        edicionesActuales = NeoQuestShop.editions()
        // Las sugerencias del buscador van con las expansiones de ESTA tienda.
        nombresEnSobres = null
        val ediciones = edicionesActuales.mapIndexed { i, e ->
            val sobre = NeoQuestShop.boosterOf(e)
            val precio = NeoQuestShop.priceOf(sobre)
            val hojas = runCatching { NeoQuestShop.artSheetsOf(e) }.getOrDefault(emptyList())
            val precioCol = if (hojas.isEmpty()) 0 else runCatching {
                NeoQuestShop.collectorPrice(e)
            }.getOrDefault(0)
            EdicionBrief(
                indice = i,
                codigo = e.code.orEmpty(),
                nombre = e.name.orEmpty(),
                // ⚠️ El anyo NO sale de `date.toString().take(4)`: `getDate()`
                // devuelve un `java.util.Date`, cuyo `toString()` empieza por
                // el DIA DE LA SEMANA ("Fri Oct 04 ..."), asi que eso pintaba
                // "Fri" en las 680 expansiones.  Se lee del calendario.
                anyo = runCatching {
                    val cal = java.util.Calendar.getInstance()
                    cal.time = e.date
                    cal.get(java.util.Calendar.YEAR).toString()
                }.getOrDefault(""),
                precio = precio,
                puedoPagar = sobre != null && creditos >= precio,
                colector = hojas.isNotEmpty(),
                precioColector = precioCol,
                puedoPagarColector = hojas.isNotEmpty() && creditos >= precioCol,
                hojasDeArte = hojas.joinToString(", "),
            )
        }

        sueltasActuales = runCatching { NeoQuestShop.singles() }.getOrDefault(emptyList())
        // Lo que ya tienes, por nombre: lo que no, lleva "Nueva" (decision 255).
        val tengo = runCatching { forge.neo.quest.NeoQuestCollection.ownedNames() }.getOrDefault(emptySet())
        // Y cuantas, por nombre (decision 372; Discord, 15-10-2026: *"a little
        // indication of how many copies of the cards we already own"*).
        val cuantas = HashMap<String, Int>()
        runCatching {
            for (e in NeoQuest.collection()) cuantas.merge(e.key.name, e.value, Int::plus)
        }
        // Lo que te falta en tus mazos, por nombre (decision 377; Discord,
        // 15-10-2026: "ping the user whenever a card that is not owned, but it
        // is inside one of the decks, is available in the shop").
        val faltan = runCatching { NeoQuest.wantedByName() }.getOrDefault(emptyMap())
        val artesQueFaltan = runCatching { NeoQuest.wantedArts() }.getOrDefault(emptySet())
        val sueltas = sueltasActuales.mapIndexed { i, c ->
            val precio = NeoQuestShop.priceOfCard(c)
            EnVenta(i, DeckLoader.retratarCarta(c), precio, creditos >= precio,
                nueva = forge.neo.quest.NeoQuestCollection.isNew(c, tengo),
                tienes = cuantas[c.name] ?: 0,
                paraTuMazo = NeoQuestShop.isWanted(c, faltan, artesQueFaltan),
                rareza = when (c.rarity) { forge.card.CardRarity.MythicRare -> 5; forge.card.CardRarity.Rare -> 4; forge.card.CardRarity.Special -> 3; forge.card.CardRarity.Uncommon -> 2; forge.card.CardRarity.Common -> 1; else -> 0 },
                cmc = runCatching { c.rules.manaCost.cmc }.getOrDefault(0))
        }.sortedWith(compareBy({ !it.paraTuMazo }, { it.precio }))

        preconsActuales = runCatching {
            NeoQuestShop.onSale(PreconDeck::class.java)
        }.getOrDefault(emptyList())
        val precons = preconsActuales.mapIndexed { i, p ->
            val precio = NeoQuestShop.priceOfItem(p)
            LoteEnVenta(
                indice = i,
                nombre = p.name.orEmpty(),
                detalle = runCatching { tr("{0} cartas", p.deck?.main?.countAll() ?: 0) }.getOrDefault(""),
                precio = precio,
                puedoPagar = creditos >= precio,
                cara = runCatching { NeoQuestShop.faceOf(p)?.let { DeckLoader.retratarCarta(it) } }.getOrNull(),
                compradas = forge.neo.quest.QuestPurchases.count(p),
            )
        }

        jumpstartsActuales = runCatching { forge.neo.quest.NeoJumpstart.products() }.getOrDefault(emptyList())
        val jumpstarts = jumpstartsActuales.mapIndexed { i, p ->
            val precio = NeoQuestShop.jumpstartPrice(p)
            LoteEnVenta(
                indice = i,
                nombre = p.name,
                detalle = runCatching { forge.neo.NeoText.get("shop.jumpstart.themes", p.themes.size) }.getOrDefault(""),
                precio = precio,
                puedoPagar = creditos >= precio,
                cara = runCatching { p.face()?.let { DeckLoader.retratarCarta(it) } }.getOrNull(),
                codigo = p.setCode,
                compradas = forge.neo.quest.QuestPurchases.count(p),
            )
        }

        cajasActuales = runCatching { NeoQuestShop.boxes() }.getOrDefault(emptyList())
        val cajas = cajasActuales.mapIndexed { i, b ->
            val precio = NeoQuestShop.priceOfItem(b)
            // Los sobres de tierras basicas (decision 314) van delante, con su
            // nombre, su tipo y la tierra que traen.
            val tierra = NeoQuestShop.faceOfProduct(b)
            LoteEnVenta(
                indice = i,
                nombre = NeoQuestShop.productName(b),
                detalle = if (tierra != null) b.itemType.orEmpty() else b.javaClass.simpleName,
                precio = precio,
                puedoPagar = creditos >= precio,
                cara = tierra?.let { runCatching { DeckLoader.retratarCarta(it) }.getOrNull() },
                compradas = forge.neo.quest.QuestPurchases.count(b),
            )
        }

        dropsActuales = runCatching { NeoQuestShop.drops() }.getOrDefault(emptyList())
        val drops = dropsActuales.mapIndexed { i, d ->
            DropBrief(
                indice = i,
                nombre = d.name.orEmpty(),
                precio = d.price,
                puedoPagar = creditos >= d.price,
                cartas = runCatching { d.cards.map { DeckLoader.retratarCarta(it) } }.getOrDefault(emptyList()),
            )
        }

        return Tienda(
            creditos = creditos,
            ediciones = ediciones,
            sueltas = sueltas,
            precons = precons,
            comandanteAlMazo = NeoQuest.modalidad() != NeoQuest.Modalidad.COMMANDER,
            cajas = cajas,
            drops = drops,
            precioSecretLair = NeoQuestShop.SECRET_LAIR_PRICE,
            hayLair = runCatching { NeoQuestShop.secretLairAllowed() }.getOrDefault(true),
            puedoPagarSecretLair = runCatching { NeoQuestShop.canAffordSecretLair() }.getOrDefault(false),
            jumpstarts = jumpstarts,
        )
    }

    /**
     * Compra lo que sea del mostrador y devuelve lo que ha salido.
     *
     * Un solo camino para las seis cosas que se pueden comprar: el sobre, el
     * colector, la carta suelta, el preconstruido, la caja y el Secret Lair.
     * Cada uno tiene su llamada en `NeoQuestShop` y **ninguna es logica
     * nuestra** - todas cobran y meten las cartas con el motor.
     */
    enum class Compra { SOBRE, COLECTOR, SUELTA, PRECON, COMMANDER, CAJA, SECRET_LAIR, DROP, JUMPSTART }

    fun comprar(que: Compra, indice: Int, cantidad: Int = 1, onListo: (Abierto?) -> Unit) {
        NeoThreads.onEngine {
            val abierto = runCatching { comprarAhora(que, indice, cantidad) }.getOrElse {
                android.util.Log.e(TAG, "la compra ha fallado: " + que, it)
                null
            }
            NeoThreads.runLater { onListo(abierto) }
        }
    }

    /** SOLO desde el hilo del motor. */
    private fun comprarAhora(que: Compra, indice: Int, cantidad: Int): Abierto? {
        val resultado: NeoQuestShop.Opened? = when (que) {
            // Varios de una vez (decision 279): cada sobre se monta nuevo y se
            // cobra por el motor, y se guarda una vez (NeoQuestShop).
            Compra.SOBRE -> edicionesActuales.getOrNull(indice)
                ?.let { NeoQuestShop.buyAndOpen(it, maxOf(1, cantidad)) }

            // Un sobre de colector hay que MONTARLO cada vez: reutilizar el
            // mismo devolveria las mismas cartas.  Y varios de una vez, como
            // los normales (decision 305): los monta NeoQuestShop.
            Compra.COLECTOR -> edicionesActuales.getOrNull(indice)
                ?.let { NeoQuestShop.buyCollector(it, maxOf(1, cantidad)) }

            Compra.SUELTA -> sueltasActuales.getOrNull(indice)
                ?.let { NeoQuestShop.buySingle(it) }

            Compra.PRECON -> preconsActuales.getOrNull(indice)
                ?.let { NeoQuestShop.buyPrecon(it) }

            // Entra en tus mazos con nombre propio ("X (2)" si ya lo tenias) y,
            // en una Quest de Estandar, con el comandante dentro del mazo.
            Compra.COMMANDER -> mazosCommanderActuales.getOrNull(indice)
                ?.let { NeoQuestShop.buyCommanderDeck(it) }

            Compra.CAJA -> cajasActuales.getOrNull(indice)
                ?.let { NeoQuestShop.buyBox(it) }

            // El sorpresa se baraja cada vez, por lo mismo que el colector.
            Compra.SECRET_LAIR -> NeoQuestShop.buySecretLair(NeoQuestShop.secretLairPack())

            Compra.DROP -> dropsActuales.getOrNull(indice)
                ?.let { NeoQuestShop.buyDrop(it) }

            // Un tema al azar de los suyos, como el sobre de verdad (decision 446).
            Compra.JUMPSTART -> jumpstartsActuales.getOrNull(indice)
                ?.let { NeoQuestShop.buyJumpstart(it) }
        }
        resultado ?: return null

        val cartas = resultado.cards.orEmpty()
        // Lo que costaria repetirla, para el boton de "otro sobre".  Normales
        // y de colector (decision 305); lo demas no se repite asi.
        val varios = que == Compra.SOBRE || que == Compra.COLECTOR
        val otraVez = if (!varios) 0 else edicionesActuales.getOrNull(indice)?.let {
            val uno = if (que == Compra.COLECTOR) NeoQuestShop.collectorPrice(it)
            else NeoQuestShop.priceOf(NeoQuestShop.boosterOf(it))
            uno * maxOf(1, cantidad)
        } ?: 0
        // Aqui ya se ha cobrado y las cartas estan en tu coleccion: una que no
        // se deje retratar se salta, en vez de reventar el resultado entero y
        // que salga "no se ha podido comprar" (y se vuelva a comprar).  Con los
        // 100 de un mazo de Commander (decision 287) hay mas papeletas.
        val buenas = ArrayList<forge.item.PaperCard>()
        val retratadas = cartas.mapNotNull { c ->
            runCatching { DeckLoader.retratarCarta(c) to resultado.isNew(c) }
                .onFailure { android.util.Log.w(TAG, "no se puede retratar " + c.name, it) }
                .onSuccess { buenas += c }
                .getOrNull()
        }
        // Lo que te faltaba en tus mazos (decision 455), por posicion con las retratadas.
        val (faltaEn, aviso) = faltas(resultado, buenas)
        return Abierto(
            faltaEn = faltaEn,
            avisoMazos = aviso,
            valores = buenas.map { NeoQuestSell.priceOf(it) },
            que = que.name,
            pagado = resultado.paid,
            cartas = retratadas.map { it.first },
            nuevas = retratadas.map { it.second },
            creditosRestantes = NeoQuest.credits(),
            cantidad = if (varios) maxOf(1, cantidad) else 1,
            otraVez = otraVez,
            puedoOtraVez = otraVez > 0 && NeoQuest.credits() >= otraVez,
        )
    }

    // ==================================================================
    //  El bazar
    // ==================================================================

    /** Una mejora o una mascota del bazar. */
    data class Articulo(
        val indice: Int,
        val nombre: String,
        val descripcion: String,
        val precio: Int,
        val puedoPagar: Boolean,
        /**
         * Lo que te PAGA ademas de cobrarte `precio` (decision 295).  Solo Pound
         * of Flesh: precio 0, te da creditos y te quita una vida de partida.
         * Sin esto salia "0 cr.", como si fuera gratis.
         */
        val ganancia: Int = 0,
        /**
         * Si es una mascota: su carta del nivel que vas a COMPRAR (decision
         * 352).  El arte cambia al subir, y asi se ve antes de pagar.
         */
        val carta: CardBrief? = null,
    )

    data class Puesto(
        val nombre: String,
        val ambientacion: String,
        val articulos: List<Articulo>,
        /**
         * Mascotas cuyo nivel siguiente espera a tu rango (decision 376,
         * Discord: "it got sold out so I was not sure when the store gives
         * better ones").  Solo se ensenyan: no se compran.
         */
        val bloqueadas: List<MascotaBloqueada> = emptyList(),
    )

    /** Una mascota que aun no se vende: su nivel siguiente y lo que falta. */
    data class MascotaBloqueada(
        val nombre: String,
        val nivel: Int,
        val rango: Int,
        val victorias: Int,
        val carta: CardBrief? = null,
    )

    /** Una mascota comprada, que se puede llevar puesta. */
    data class Mascota(
        val hueco: Int,
        val nombre: String,
        val puesta: Boolean,
        /** Su carta del nivel que tiene (decision 352). */
        val carta: CardBrief? = null,
    )

    data class Bazar(
        val creditos: Long,
        /** Las vidas de cada duelo: el Elixir las sube y Pound of Flesh las baja. */
        val vidas: Int,
        val puestos: List<Puesto>,
        val huecos: Int,
        /** Por hueco: las que tienes compradas.  Vacio = ese hueco no tiene nada. */
        val mascotas: List<List<Mascota>>,
        /** Las mejoras que ya tienes, para enseñarlas (decision 508). */
        val mejoras: List<Mejora> = emptyList(),
    )

    /**
     * Una mejora comprada (decision 508, Discord: *"I bought a zeppelin, I'd
     * like to show it off"*): `NeoQuestBazaar.ownedUpgrades`, del jar, con el
     * icono de Forge ya recortado de su lamina.
     */
    data class Mejora(
        val nombre: String,
        val nivel: Int,
        val maximo: Int,
        val descripcion: String,
        val icono: android.graphics.Bitmap?,
        /** Lo comprado (decision 515): `nivel` es el ACTIVO, y 0 = apagada. */
        val comprado: Int = nivel,
        /** Si se puede apagar o bajar (todas menos el zepelin y el carne del banco). */
        val ajustable: Boolean = false,
        /** Para pedir el cambio: `NeoQuestBazaar.OwnedUpgrade.type`. */
        val tipo: forge.gamemodes.quest.bazaar.QuestItemType? = null,
    )

    /**
     * Las laminas de iconos, leidas una vez cada una.  Por fichero: la de Forge
     * y el zepelin, que va en su propio fichero (el de Forge es una calavera).
     * Hilo del motor.
     */
    private val laminasDeIconos = HashMap<String, android.graphics.Bitmap>()

    /**
     * La vitrina de la Quest (decision 509): `NeoQuestTrophies`, del jar, como
     * el escritorio, con los trofeos de Forge ya recortados.
     */
    data class Vitrina(
        val desafios: List<forge.neo.quest.NeoQuestTrophies.Challenge>,
        val podios: List<Int>,
        /** El torneo y el Coliseo, 1.º a 4.º (decision 583). */
        val podiosTorneo: List<Int>,
        val podiosColiseo: List<Int>,
        val racha: Int,
        val victorias: Int,
        val derrotas: Int,
        val mejoras: List<Mejora>,
        val trofeos: Map<forge.neo.quest.NeoQuestTrophies.Cup, android.graphics.Bitmap?>,
    )

    /** La lamina de trofeos de Forge, leida una vez.  Hilo del motor. */
    private var laminaDeTrofeos: android.graphics.Bitmap? = null

    fun vitrina(onListo: (Vitrina?) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching {
                if (!NeoQuest.isActive()) return@runCatching null
                val lamina = laminaDeTrofeos
                    ?: android.graphics.BitmapFactory.decodeFile(forge.neo.quest.NeoQuestTrophies.spriteFile())
                        ?.also { laminaDeTrofeos = it }
                val trofeos = forge.neo.quest.NeoQuestTrophies.Cup.values().associateWith { c ->
                    val r = c.rect()
                    if (lamina == null || r == null || r[0] + r[2] > lamina.width || r[1] + r[3] > lamina.height) null
                    else android.graphics.Bitmap.createBitmap(lamina, r[0], r[1], r[2], r[3])
                }
                Vitrina(
                    desafios = forge.neo.quest.NeoQuestTrophies.challenges(),
                    podios = forge.neo.quest.NeoQuestTrophies.championshipPlaces().toList(),
                    podiosTorneo = forge.neo.quest.NeoQuestTrophies.cupPlaces().toList(),
                    podiosColiseo = forge.neo.quest.NeoQuestTrophies.colosseumPlaces().toList(),
                    racha = forge.neo.quest.NeoQuestTrophies.bestStreak(),
                    victorias = forge.neo.quest.NeoQuestTrophies.wins(),
                    derrotas = forge.neo.quest.NeoQuestTrophies.losses(),
                    mejoras = runCatching { NeoQuestBazaar.ownedUpgrades() }.getOrDefault(emptyList()).map { u ->
                        Mejora(u.name().orEmpty(), u.level(), u.maxLevel(), u.description().orEmpty(),
                            iconoDe(u.iconFile(), u.iconRect()), u.owned(), u.adjustable(), u.type())
                    },
                    trofeos = trofeos,
                )
            }.getOrElse {
                android.util.Log.e(TAG, "no se ha podido leer la vitrina", it)
                null
            }
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    private fun iconoDe(fichero: String?, r: IntArray?): android.graphics.Bitmap? = runCatching {
        if (fichero == null || r == null || r.size < 4) return@runCatching null
        val lamina = laminasDeIconos[fichero] ?: android.graphics.BitmapFactory.decodeFile(fichero)?.also { laminasDeIconos[fichero] = it }
            ?: return@runCatching null
        if (r[0] + r[2] > lamina.width || r[1] + r[3] > lamina.height) return@runCatching null
        android.graphics.Bitmap.createBitmap(lamina, r[0], r[1], r[2], r[3])
    }.getOrNull()

    /** Los articulos, aplanados: el indice de [Articulo] es su posicion aqui. */
    private var articulosActuales: List<IQuestBazaarItem> = emptyList()

    fun bazar(onListo: (Bazar?) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching { construirBazar() }.getOrElse {
                android.util.Log.e(TAG, "no se ha podido leer el bazar", it)
                null
            }
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /** SOLO desde el hilo del motor. */
    private fun construirBazar(): Bazar? {
        if (!NeoQuest.isActive()) return null
        val planos = ArrayList<IQuestBazaarItem>()
        val puestos = NeoQuestBazaar.stalls().map { stall ->
            Puesto(
                nombre = stall.title.orEmpty().ifBlank { stall.name.orEmpty() },
                ambientacion = stall.fluff.orEmpty(),
                articulos = stall.items.map { item ->
                    planos.add(item)
                    Articulo(
                        indice = planos.size - 1,
                        nombre = runCatching { item.purchaseName.orEmpty() }.getOrDefault(""),
                        descripcion = NeoQuestBazaar.descriptionOf(item),
                        precio = NeoQuestBazaar.priceOf(item),
                        puedoPagar = NeoQuestBazaar.canAfford(item),
                        ganancia = runCatching { NeoQuestBazaar.gainOf(item) }.getOrDefault(0),
                        carta = (item as? forge.gamemodes.quest.bazaar.QuestPetController)?.let { pet ->
                            val nivel = runCatching { NeoQuest.engine().assets.getPetLevel(pet.saveFileKey) }
                                .getOrDefault(0)
                            cartaDeMascota(pet.saveFileKey, minOf(nivel + 1, pet.maxLevel))
                        },
                    )
                },
                bloqueadas = runCatching { stall.locked }.getOrDefault(emptyList()).map { l ->
                    MascotaBloqueada(
                        nombre = runCatching { l.pet().name.orEmpty() }.getOrDefault(""),
                        nivel = l.nextLevel(),
                        rango = l.rank(),
                        victorias = l.winsLeft(),
                        carta = cartaDeMascota(l.pet().saveFileKey, l.nextLevel()),
                    )
                },
            )
        }
        articulosActuales = planos

        val huecos = runCatching { NeoQuestBazaar.petSlots() }.getOrDefault(0)
        val mascotas = (0 until huecos).map { hueco ->
            val puesta = runCatching { NeoQuestBazaar.selectedPet(hueco) }.getOrNull()
            runCatching { NeoQuestBazaar.ownedPets(hueco) }.getOrDefault(emptyList()).map { pet ->
                val nombre = runCatching { pet.name.orEmpty() }.getOrDefault("")
                val nivel = runCatching { NeoQuest.engine().assets.getPetLevel(pet.saveFileKey) }.getOrDefault(1)
                Mascota(hueco, nombre, nombre == puesta, cartaDeMascota(pet.saveFileKey, maxOf(1, nivel)))
            }
        }

        val mejoras = runCatching { NeoQuestBazaar.ownedUpgrades() }.getOrDefault(emptyList()).map { u ->
            Mejora(u.name().orEmpty(), u.level(), u.maxLevel(), u.description().orEmpty(), iconoDe(u.iconFile(), u.iconRect()),
                u.owned(), u.adjustable(), u.type())
        }

        return Bazar(
            NeoQuest.credits(), runCatching { NeoQuest.life() }.getOrDefault(0), puestos, huecos, mascotas, mejoras,
        )
    }

    /** La carta de una mascota en un nivel (la de Forge), o null.  Hilo del motor. */
    private fun cartaDeMascota(clave: String?, nivel: Int): CardBrief? = runCatching {
        forge.neo.card.PetArt.levelCard(clave, nivel)?.let { DeckLoader.retratarFicha(it) }
    }.getOrNull()

    fun comprarEnBazar(indice: Int, onListo: (Boolean) -> Unit) {
        NeoThreads.onEngine {
            val item = articulosActuales.getOrNull(indice)
            val ok = item != null && runCatching { NeoQuestBazaar.buy(item) }.getOrDefault(false)
            NeoThreads.runLater { onListo(ok) }
        }
    }

    /**
     * APAGAR O BAJAR UNA MEJORA COMPRADA (decision 515), como quitar una
     * mascota: `QuestUpgradeLevels`, del jar.  Entre 0 y lo comprado; subir no
     * cobra.
     */
    fun nivelDeMejora(tipo: forge.gamemodes.quest.bazaar.QuestItemType?, nivel: Int, onListo: () -> Unit) {
        NeoThreads.onEngine {
            if (tipo != null) runCatching { forge.neo.quest.QuestUpgradeLevels.setActive(tipo, nivel) }
            NeoThreads.runLater { onListo() }
        }
    }

    /** @param nombre null quita la mascota de ese hueco. */
    fun elegirMascota(hueco: Int, nombre: String?, onListo: () -> Unit) {
        NeoThreads.onEngine {
            runCatching { NeoQuestBazaar.selectPet(hueco, nombre) }
            NeoThreads.runLater { onListo() }
        }
    }

    // ==================================================================
    //  Jugar
    // ==================================================================

    /**
     * El evento que se va a jugar, resuelto en el hilo del motor.
     *
     * @param desafio si sale de la lista de desafios o de la de duelos
     */
    internal fun eventoDe(indice: Int, desafio: Boolean): QuestEvent? =
        if (desafio) desafiosActuales.getOrNull(indice) else duelosActuales.getOrNull(indice)
}
