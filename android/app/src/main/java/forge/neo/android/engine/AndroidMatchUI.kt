package forge.neo.android.engine

import android.util.Log
import forge.LobbyPlayer
import forge.card.MagicColor
import forge.deck.CardPool
import forge.game.GameEntityView
import forge.game.card.CardView
import forge.game.combat.CombatView
import forge.game.phase.PhaseType
import forge.game.player.DelayedReveal
import forge.game.player.IHasIcon
import forge.game.player.PlayerView
import forge.game.spellability.SpellAbilityView
import forge.game.zone.ZoneType
import forge.gamemodes.match.AbstractGuiGame
import forge.gui.interfaces.IGuiGame
import forge.item.PaperCard
import forge.localinstance.skin.FSkinProp
import forge.neo.android.ui.CardBrief
import forge.neo.android.ui.GrupoDeBanquillo
import forge.neo.android.ui.TipoDeBanquillo
import forge.neo.android.ui.tr
import forge.neo.android.ui.Palabra
import forge.neo.android.ui.CardOnTable
import forge.localinstance.properties.ForgePreferences
import forge.model.FModel
import forge.neo.android.ui.Botones
import forge.neo.android.ui.Contador
import forge.neo.android.ui.Enfrentamiento
import forge.neo.android.ui.LineaDeRegistro
import forge.neo.android.ui.TrozoDeRegistro
import forge.neo.android.ui.ManaFlotante
import forge.neo.android.ui.Fase
import forge.neo.android.ui.Opcion
import forge.neo.android.ui.PlayerSnapshot
import forge.neo.android.ui.Pregunta
import forge.neo.android.ui.Reparto
import forge.neo.android.ui.Respuesta
import forge.neo.android.ui.StackSnapshot
import forge.neo.android.ui.TableSnapshot
import forge.neo.android.ui.PestanyaDeZona
import forge.neo.android.ui.RecordarDePila
import forge.neo.android.ui.ZonaAbierta
import forge.player.PlayerZoneUpdate
import forge.player.PlayerZoneUpdates
import forge.trackable.TrackableCollection
import forge.util.FSerializableFunction
import forge.util.Localizer
import forge.util.ITriggerEvent
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * LA INTERFAZ DE PARTIDA PARA ANDROID.
 *
 * `AbstractGuiGame` ya resuelve 50 de los 84 metodos de `IGuiGame`; aqui van
 * los 37 que quedan mas `updateCurrentPlayer`.  El motor llama a todos ellos
 * DESDE SU HILO y esperando respuesta: nada de lo que hay aqui puede tocar
 * Compose directamente ni bloquearse esperando al hilo de interfaz.
 *
 * ---------------------------------------------------------------------------
 * ESTADO: mira la partida (paso 3) y ya sabe PREGUNTAR (pasos 4 y 4b).
 * ---------------------------------------------------------------------------
 *
 * Los metodos que preguntan algo al jugador levantan un dialogo y **bloquean
 * el hilo del motor** hasta que se conteste, que es exactamente lo que el
 * motor espera.  Son dos dialogos y solo dos:
 *
 * - **"Elige N de esta lista"** ([Pregunta.Elegir]), del que cuelgan
 *   `getChoices`, `chooseSingleEntityForEffect`, `chooseEntitiesForEffect`,
 *   `order`, `confirm`, `showOptionDialog`, `showInputDialog` y el menu de
 *   habilidades - o sea la inmensa mayoria de las interacciones raras de las
 *   33.239 cartas.
 * - **"Reparte N entre estos"** ([Pregunta.Repartir]), que cubre
 *   `assignCombatDamage` y `assignGenericAmount`.  Es otra pieza y no una
 *   variante: alli se contesta *cuales*, aqui *cuanto a cada uno*.
 *
 * Dos cosas que hay que entender antes de tocar esto:
 *
 * 1. **Solo se pregunta si hay a quien preguntar** ([interactivo]).  En una
 *    partida de IA contra IA somos un espectador: un dialogo ahi pararia una
 *    partida en la que el jugador no participa, con el hilo del motor colgado
 *    esperando a alguien que no tiene nada que decidir.
 *
 * 2. **Lo que no se pregunta no lanza: se cuenta** ([pendiente], DECISIONES 13).
 *    Una excepcion en el hilo del motor no da un mensaje bonito, mata la
 *    partida a medias.  Se devuelve la respuesta segura y el numero sube a la
 *    cabecera de la mesa ([TableSnapshot.sinImplementar]), donde se ve sin
 *    abrir el registro.
 */
// NetworkGuiGame y no AbstractGuiGame (27-09-2026, partida en red): ES un
// AbstractGuiGame con una sola cosa mas, `applyDelta`.  En red el servidor no
// manda el GameView entero en cada cambio sino SOLO lo que se ha movido; con la
// clase de antes esos paquetes se recibian y se tiraban en silencio, y la mesa
// del invitado no se movia nunca.  Fuera de red no cambia nada: ese metodo solo
// lo llama el cable.  Es la misma linea que el escritorio (`NeoMatchUI`).
class AndroidMatchUI : forge.gamemodes.net.NetworkGuiGame(), forge.neo.match.OverlookedSink {

    /**
     * "Ya esta abierta": lo usa la partida en red, que LLEGA por el cable sin
     * que nadie de aqui la lance - en el invitado no hay codigo nuestro
     * arrancando nada.  Lo llama [openView], que es por donde pasan todas.
     */
    @Volatile
    var alAbrir: (() -> Unit)? = null

    /**
     * Una REPETICION que se ha cerrado sola (decision 594): el "Cerrar" del
     * final, que `ReplayPlayer` atiende llamando a [afterGameEnd].  Salir con
     * Atras no pasa por aqui: lo hace quien la abrio.
     */
    @Volatile
    var alCerrarRepeticion: (() -> Unit)? = null

    private val sinImplementar = AtomicInteger(0)

    @Volatile
    private var mensaje: String = ""

    /**
     * [mensaje] sin el "Elegidas 1 de 2" del final ([sufijoElegidas]).  Es el
     * titulo de la pregunta de antes de cerrar una eleccion: alli la carta que
     * acabas de tocar aun no ha ido al motor, y el contador va una por detras
     * (decision 807).
     */
    @Volatile
    private var mensajeSinContador: String = ""

    /** La partida a cuyo bus ya estamos enganchados.  Ver [engancharAlBus]. */
    @Volatile
    private var suscritoA: Any? = null

    private val sucio = AtomicBoolean(false)

    /**
     * QUE ZONA SE ESTA MIRANDO: el id del jugador y el nombre de la zona del
     * motor, o null.
     *
     * Lo pone la pantalla y lo lee el hilo del motor al construir el retrato,
     * de ahi el `@Volatile`.  Es lo unico que la interfaz le PIDE al retrato en
     * vez de recibirlo, y esta asi por lo que cuesta lo contrario: llenar todas
     * las zonas de todos los jugadores en cada repintado es construir cientos
     * de cartas para no ensenyar ninguna.
     */
    @Volatile
    private var zonaPedida: Pair<Int, ZoneType>? = null

    internal fun abrirZona(jugador: Int, zona: ZoneType) {
        // VOLVER A UNA ELECCION QUE SE HABIA CERRADO (decision 337).  Reddit,
        // 1.0.20: Terror of Towashi pide "target creature card in your
        // graveyard", el jugador pulsa "Cerrar" en el visor y lo reabre desde
        // el contador... y le salia el cementerio de MIRAR: tocar ampliaba, no
        // elegia, y Cancelar gris porque el objetivo es obligatorio.  Partida
        // muerta.  Si esa zona es de la eleccion que sigue pendiente, se
        // reabre como la del motor.
        val par = jugador to zona
        if (zonaDeLaEleccion && par in zonasDelMotor) {
            zonaDelMotor = par
            marcarSucio()
            return
        }
        zonaPedida = par
        porVer = null
        marcarSucio()
    }

    internal fun cerrarZona() {
        zonaPedida = null
        reveladas = null
        porVer = null
        marcarSucio()
    }

    /**
     * LAS CARTAS QUE QUEDAN EN TU MAZO (decision 950), ya retratadas: es una
     * foto de cuando se abre, sin orden (`forge.neo.match.RemainingCards`, del
     * jar).  Son cartas de papel y NO las de la biblioteca: van con numeros
     * propios y negativos, porque las iguales comparten el suyo y la rejilla
     * no admite dos veces la misma llave.
     */
    @Volatile
    private var porVer: List<CardOnTable>? = null

    private fun yoAhora(): PlayerView? = (delante() ?: localPlayers?.firstOrNull())?.let { vivoDe(it) }

    /** Si el menu lleva el boton: el ajuste encendido y jugando tu, en cualquier modo. */
    internal fun puedeVerLoQueQueda(): Boolean = interactivo() && runCatching {
        forge.neo.match.RemainingCards.available(gameView, yoAhora())
    }.getOrDefault(false)

    internal fun verLoQueQueda() {
        val yo = yoAhora() ?: return
        // Fuera del hilo de interfaz: son hasta 90 cartas de papel por montar.
        Thread({ prepararLoQueQueda(yo) }, "neo-deck-left").apply { isDaemon = true }.start()
    }

    private fun prepararLoQueQueda(yo: PlayerView) {
        porVer = runCatching {
            forge.neo.match.RemainingCards.of(yo).mapIndexed { i, c ->
                val antes = cartasPorId[c.id]
                val r = retratar(c, null)
                // Que tocarla no llegue nunca al motor en lugar de una de verdad.
                if (antes != null) cartasPorId[c.id] = antes else cartasPorId.remove(c.id)
                r.copy(id = -100_000 - i, jugable = false, seleccionable = false)
            }
        }.onFailure { Log.e(TAG, "lo que queda en el mazo", it) }.getOrNull()
        zonaPedida = null
        marcarSucio()
    }

    /** Lo que ya has visto de la mano de los rivales (decision 932). Null de invitado y en repeticiones. */
    @Volatile
    private var manoConocida: forge.neo.match.KnownHand? = null

    private fun anotarVistas(cartas: Iterable<CardView>?) {
        if (!hotSeat()) runCatching { manoConocida?.note(cartas) }
    }

    /**
     * LO QUE EL MOTOR ENSENYA SIN DIALOGO (decision 173): la mano de otro,
     * con la pregunta de "ya lo has visto" en los botones.  Forge lo hace asi
     * cuando revela la mano de otro jugador y `UI_SELECT_FROM_CARD_DISPLAYS`
     * esta encendido (`PlayerControllerHuman.reveal`), y en red manda la
     * preferencia del ANFITRION: con un anfitrion de Forge salia el OK y
     * ninguna carta (itch.io, 29-09-2026).  Se ensenya en el visor de zonas,
     * que es de mirar; lo que contesta es el OK de siempre.
     */
    @Volatile
    private var reveladas: Pair<PlayerView?, List<CardView>>? = null

    /**
     * Cada revelacion.  Desde Forge #12503 (30-10-2026) llega aqui en TODAS, y
     * es por donde van al registro (decision 448, `forge.neo.match.RevealLog`;
     * antes por `updateRevealedCards`, que ya no existe).  En la mesa se
     * ensenyan para la pregunta en curso; si detras viene el dialogo de
     * siempre ([reveal]), las quita el, o saldrian dos veces.
     */
    override fun showRevealedCards(cards: MutableIterable<CardView>?) {
        val lista = cards?.filterNotNull().orEmpty()
        if (lista.isEmpty()) return
        runCatching {
            val gv = gameView
            if (gv != null) forge.neo.match.RevealLog.note(gv.gameLog, lista)
        }
        anotarVistas(lista)
        reveladas = runCatching { lista.first().owner }.getOrNull() to lista
        marcarSucio()
    }

    override fun <T> reveal(message: String?, items: MutableList<T>?) {
        hideRevealedCards()
        // Si lo que se resuelve es tuyo y lo has puesto en automatico
        // («Resolver todo», o pasar sola esa habilidad), sin «Entendido»: lo
        // revelado ya esta en el registro (Discord, 26-11-2026, decision 738;
        // `forge.neo.match.AutoReveal`, la misma regla que en PC).
        val saltar = interactivo() && !items.isNullOrEmpty() && runCatching {
            val yo = delante() ?: localPlayers?.firstOrNull()
            forge.neo.match.AutoReveal.skipDialog(gameController, gameView, yo)
        }.getOrDefault(false)
        if (saltar) {
            Log.i(TAG, "revelado sin dialogo (en automatico): $message")
            return
        }
        super.reveal(message, items)
    }

    override fun hideRevealedCards() {
        if (reveladas != null) {
            reveladas = null
            marcarSucio()
        }
    }

    /**
     * QUE ZONA HA PEDIDO ABRIR EL MOTOR, para poder apuntar a una carta que
     * vive en una zona oculta - Regrowth, Eternal Witness, Unearth...  Ver
     * decision 28.
     *
     * Distinta de [zonaPedida]: aquella es el jugador mirando por curiosidad y
     * esta la abre una eleccion del motor (`setSelectables`) con un hilo del motor
     * esperando detras, asi que tiene PRIORIDAD - `zonaAbierta()` la mira
     * primero.
     */
    @Volatile
    private var zonaDelMotor: Pair<Int, ZoneType>? = null

    /**
     * TODAS las zonas que ha abierto el motor, y no solo la que se ensenya.
     *
     * Reportado desde el movil (27-09-2026): *"con The Scarab God o Cemetery
     * Reaper solo puedo apuntar a MI cementerio"*.  "Target creature card in a
     * graveyard" abre los cementerios de todos, y aqui se ensenyaba el primero
     * con cartas - casi siempre el tuyo - sin forma de pasar al del rival.  No
     * daba ningun error: simplemente la carta del rival no estaba en pantalla.
     * Ahora el visor lleva una pestanya por zona ([verZonaDelMotor]).
     */
    @Volatile
    private var zonasDelMotor: List<Pair<Int, ZoneType>> = emptyList()

    /**
     * El escape a mano para el caso raro: una zona que el motor abre SIN
     * pareja de cierre (un card foretold o plotted, `FControlGameEventHandler`
     * del motor, que llama a `openZones` y no tiene pareja de cierre).  Solo borra el ESTADO VISUAL, no
     * contesta nada por el jugador: si de verdad habia una pregunta pendiente,
     * sigue pendiente y el boton "Cancelar" de la barra sigue siendo el camino
     * de verdad para salir de ella.
     */
    internal fun cerrarZonaDelMotor() {
        zonaDelMotor = null
        // Con una eleccion pendiente se esconde, pero NO se olvida: es lo que
        // deja reabrirla desde el contador de la zona ([abrirZona]).  La
        // olvida `clearSelectables` cuando el motor tiene su respuesta.
        if (!zonaDeLaEleccion) zonasDelMotor = emptyList()
        marcarSucio()
    }

    // ------------------------------------------------------------------
    // "NO ME VUELVAS A PREGUNTAR POR ESTO" (decision 152).
    //
    // Pedido desde itch.io (27-09-2026): *"is the option to automate triggers
    // still selectable somewhere? E.g. always yes when X triggers"*.  En el PC
    // esta en el menu de click derecho de la pila (`NeoMatchUI.showStackMenu`);
    // aqui no estaba en ningun sitio, y en Commander un disparo opcional salta
    // ocho veces por turno.
    //
    // **No lo programamos nosotros**: Forge guarda las respuestas en
    // `AutoYieldStore` y las recuerda ENTRE PARTIDAS.  La llave de cada cosa
    // (`StackItemView.getKey`) y el alcance (habilidad o carta entera,
    // `YieldController.isAbilityScope`) los da el motor.  Mismas reglas que el
    // PC: "siempre si / siempre no" solo para un disparo opcional TUYO (el
    // motor no te pregunta por los del rival), y "no pararme" para cualquier
    // habilidad.
    // ------------------------------------------------------------------

    private fun recordarDe(s: forge.game.spellability.StackItemView): RecordarDePila? = runCatching {
        val gc = gameController ?: return@runCatching null
        val llave = s.key
        if (llave.isNullOrEmpty() || !s.isAbility) return@runCatching null
        val mio = s.isOptionalTrigger && esMio(s.activatingPlayer)
        RecordarDePila(
            llave = llave,
            cediendo = gc.shouldAutoYield(llave),
            disparoMio = mio,
            decision = if (mio) gc.getTriggerDecision(llave)?.name ?: "ASK" else "ASK",
        )
    }.getOrNull()

    private fun hayRecordado(): Boolean = runCatching {
        if (!siATodoEfecto.isEmpty) return@runCatching true
        val yc = gameController?.yieldController ?: return@runCatching false
        yc.autoYields.iterator().hasNext() || yc.autoTriggers.iterator().hasNext()
    }.getOrDefault(false)

    /**
     * Lo que se ha tocado en el cajon de la pila.  [que] es "ceder",
     * "siempreSi", "siempreNo" u "olvidar".  Va por el hilo de ENTRADA como
     * cualquier gesto (regla 2 de la seccion 6): en una partida en red,
     * `setTriggerDecision` viaja por el cable.
     */
    internal fun recordarDePila(llave: String, que: String) {
        NeoThreads.onInput {
            val gc = gameController ?: return@onInput
            val yc = gc.yieldController
            val alcance = yc != null && yc.isAbilityScope
            // Tambien el "si a todo" de un "puedes" de dentro de un disparo (decision 783).
            if (que == "olvidar") siATodoEfecto.clear()
            runCatching {
                when (que) {
                    "ceder" -> gc.setShouldAutoYield(llave, !gc.shouldAutoYield(llave), alcance)
                    "siempreSi" -> gc.setTriggerDecision(
                        llave,
                        if (gc.getTriggerDecision(llave) == forge.player.AutoYieldStore.TriggerDecision.ACCEPT)
                            forge.player.AutoYieldStore.TriggerDecision.ASK
                        else forge.player.AutoYieldStore.TriggerDecision.ACCEPT,
                        alcance,
                    )
                    "siempreNo" -> gc.setTriggerDecision(
                        llave,
                        if (gc.getTriggerDecision(llave) == forge.player.AutoYieldStore.TriggerDecision.DECLINE)
                            forge.player.AutoYieldStore.TriggerDecision.ASK
                        else forge.player.AutoYieldStore.TriggerDecision.DECLINE,
                        alcance,
                    )
                    "olvidar" -> if (yc != null) {
                        yc.clearAutoYields()
                        yc.setDisableAutoTriggers(false)
                        // Copia de las llaves antes de tocarlas: se recorre lo
                        // mismo que se modifica.
                        val llaves = yc.autoTriggers.map { it.key }
                        llaves.forEach {
                            gc.setTriggerDecision(it, forge.player.AutoYieldStore.TriggerDecision.ASK, alcance)
                        }
                    }
                }
            }.onFailure { Log.w(TAG, "recordar de la pila ($que)", it) }
            marcarSucio()
        }
    }

    /** El motor avisa de que lo recordado ha cambiado (tambien desde el otro lado en red). */
    override fun refreshYieldUi(player: PlayerView?) {
        marcarSucio()
    }

    /** Cambiar de pestanya en el visor que abrio el motor.  Solo cambia lo que se ve. */
    internal fun verZonaDelMotor(indice: Int) {
        val z = zonasDelMotor.getOrNull(indice) ?: return
        zonaDelMotor = z
        marcarSucio()
    }

    /** Lo ultimo que dijo `updateButtons`.  Ver [Botones]. */
    @Volatile
    private var botones: Botones = Botones()

    /**
     * De id a `CardView`, para poder devolverle al motor la carta que se ha
     * tocado.
     *
     * Lo que viaja a Compose es un retrato inmutable (decision 12) y de ahi
     * solo vuelve un numero; el motor, en cambio, quiere SU objeto.  Este mapa
     * es la unica costura entre las dos cosas, y por eso vive aqui y no en la
     * pantalla.
     */
    private val cartasPorId = ConcurrentHashMap<Int, CardView>()

    // ------------------------------------------------------------------
    // El retrato de la mesa
    // ------------------------------------------------------------------

    /**
     * Pide un retrato nuevo, como mucho uno cada [MatchHub.MS_ENTRE_RETRATOS].
     *
     * Coalescer NO es una optimizacion prematura: el motor dispara decenas de
     * eventos por turno (cada carta que se mueve, cada disparo, cada contador),
     * y en el momento de resolver el combate llegan a rafagas.  Un retrato por
     * evento serian cientos de recomposiciones de una mesa que solo cambia una
     * vez.  Con la marca de sucio, N eventos seguidos cuestan un retrato.
     */
    /**
     * EN RED, EL INVITADO REPINTA CON CADA PAQUETE DE CAMBIOS (decision 501,
     * como el escritorio): Forge llama a este enganche tras aplicar cada delta, y
     * sin el la mesa se quedaba con el combate o las fichas de antes hasta la
     * siguiente llamada.  `marcarSucio` agrupa, asi que no cuesta.
     */
    override fun afterDeltaApplied() {
        marcarSucio()
    }

    private fun marcarSucio() {
        if (sucio.compareAndSet(false, true)) {
            MatchHub.programarRetrato {
                sucio.set(false)
                publicar()
            }
        }
    }

    private fun publicar() {
        // Iterar una zona mientras el motor la esta modificando puede reventar,
        // y aqui somos un lector de fuera: la partida corre en el hilo del
        // motor y nadie nos espera.  Si pasa, se salta ESTE retrato y el
        // siguiente evento vuelve a pedir otro - o sea que el peor caso es un
        // fotograma viejo, no una mesa rota.
        val retrato = runCatching { construir() }.getOrElse { t ->
            Log.d(TAG, "retrato saltado: " + t.javaClass.simpleName)
            return
        }
        MatchHub.publicar(this, retrato)
    }

    /** Lo pone [construir] antes de retratar las cartas: ver `elegida` en [retratar]. */
    private var declarandoCombate = false

    private fun construir(): TableSnapshot {
        val gv = gameView ?: return TableSnapshot(sinImplementar = sinImplementar.get())
        // MIRANDO A DOS IAS, el mando de Forge avisa una vez por turno, al empezarlo:
        // el cartel decia "Mantenimiento" en pleno combate (decision 909).
        if (ultimoRutinario && !isReplay && !hasLocalPlayers()) {
            mensaje = forge.neo.EngineText.prompt(promptRutinario()).trim()
        }
        // Quien es "tu" para los objetivos de la pila (StackTargets).
        val yoEnLaPila: PlayerView? = runCatching { delante() ?: localPlayers?.firstOrNull() }.getOrNull()
        val combate: CombatView? = gv.combat
        // MIENTRAS SE DECLARA, el resaltado del combate dice otra cosa (el
        // atacante al que pones bloqueadores): solo entonces no cuenta como
        // "elegida".  Fuera de ahi una atacante SI se elige (decision 834).
        declarandoCombate = declarandoAtacantes() || declarandoBloqueadores()
        val deTurno = gv.playerTurn
        // TWO-HEADED GIANT (decision 687): el turno es del EQUIPO, y el motor
        // publica como "del turno" solo a uno (`PhaseHandler.teamLead`).  Si tu
        // vas en ese equipo, la mesa te dice a ti que es tu turno; y todo el
        // equipo lleva la marca.  Sin 2HG el equipo es solo el del turno.
        val equipoDeTurno: List<PlayerView> = runCatching {
            if (deTurno == null) emptyList() else gv.players.orEmpty().filter { it.sharesTeamWith(deTurno) }
        }.getOrDefault(emptyList())
        val deTurnoMostrado = equipoDeTurno.firstOrNull { esMio(it) } ?: deTurno
        // Se mira en las vistas (tambien vale en red): alguien comparte equipo con otro.
        val dosCabezas = runCatching {
            gv.players.orEmpty().any { p -> gv.players.orEmpty().any { q -> q.id != p.id && p.sharesTeamWith(q) } }
        }.getOrDefault(false)
        // Antes de retratar nada: de aqui sale si una carta del cementerio se
        // puede lanzar, y `retratar` lo pregunta por cada carta de la mesa.
        releerJugablesFuera()
        // Y de aqui sale si un equipo se pinta bajo su criatura o en su propio
        // hueco.  Se mira contra la MESA ENTERA, los dos lados: un aura del
        // rival sobre una criatura mia se pinta sobre ella, no suelta en la
        // fila del rival.  Es la misma leccion que `PlayerField.setCards` del
        // escritorio, y alli costo que la mitad de las auras que importan - las
        // de robarte una criatura - parecieran no estar encantando nada.
        idsEnLaMesa = runCatching {
            gv.players.orEmpty().flatMap { it.battlefield.orEmpty() }
                .mapNotNull { it?.id }.toHashSet()
        }.getOrDefault(HashSet())
        anotarBloqueos(combate)
        // A que cartas apunta algo de la pila (decision 576): parte las pilas
        // de fichas, ver `CardOnTable.apuntada`.
        idsApuntadas = runCatching {
            gv.stack?.flatMap { s -> s.targetCards?.mapNotNull { it?.id }.orEmpty() }.orEmpty().toHashSet()
        }.getOrDefault(HashSet())

        return TableSnapshot(
            idPartida = gv.id,
            repeticion = isReplay,
            turno = gv.turn,
            ronda = rondaMostrada(gv),
            esDeNoche = when (dayTime) { "Day" -> false; "Night" -> true; else -> null },
            fase = Fase.deNombre(gv.phase?.name),
            deTurno = deTurnoMostrado?.id ?: -1,
            equipoDeTurno = if (dosCabezas) equipoDeTurno.map { it.id }.toSet() else emptySet(),
            equipoDe = if (dosCabezas) runCatching {
                gv.players.orEmpty().associate { p ->
                    p.id to gv.players.orEmpty().indexOfFirst { it.sharesTeamWith(p) }
                }
            }.getOrDefault(emptyMap()) else emptyMap(),
            planos = planosActivos(gv),
            // Los comandantes de TODA la mesa, que hacen falta para el danyo
            // de comandante: cada jugador lleva la cuenta de lo que le ha
            // pegado cada comandante ajeno, y sin la lista no hay a quien
            // preguntarle.
            jugadores = gv.players.let { todos ->
                val comandantes = todos.flatMap { it.commanders.orEmpty() }
                val visto = elegirRivalVisto(todos, deTurno)
                // Quien va abajo: tu asiento, o el primero si solo miras.  Con
                // varias personas (hot seat), la que tiene la mesa delante.
                val abajo = abajoDe(todos)
                // Con todos los rivales a la vista (decisiones 489-490) no hay
                // pestanya que valga: todos van enteros.
                val todosALaVista = forge.neo.android.ui.Ajustes.leerBool(
                    forge.neo.android.ui.Ajustes.MESAS_RIVALES, false)
                todos.map { p ->
                    // Retrato COMPLETO solo del de abajo y del rival a la
                    // vista.  De los demas basta la pestanya, y construirles el
                    // campo entero seria trabajo tirado (ver PlayerSnapshot.ligero).
                    val ligero = !todosALaVista && p != abajo && p.id != visto
                    val r = retratar(p, combate, comandantes, ligero)
                    // Su equipo (decision 773): del jar, como el escritorio.
                    val equipo = runCatching { forge.neo.match.NeoTeams.teamSlot(gv, abajo, p) }.getOrDefault(-1)
                    if (equipo < 0) r else r.copy(
                        equipo = equipo,
                        aliado = runCatching { forge.neo.match.NeoTeams.isAlly(abajo, p) }.getOrDefault(false),
                    )
                }
            },
            // Las iguales seguidas, en una fila con su "×6" (decision 274): lo
            // decide el escritorio (`StackGroups`), con el mismo ajuste.
            pila = forge.neo.match.StackAmounts.of(gv.game).let { cantidades -> (if (juntarPila) {
                runCatching {
                    forge.neo.match.StackGroups.runs(gv.stack, cantidades).map { it.first() to it.count() }
                }.getOrNull()
            } else {
                null
            } ?: gv.stack?.map { it to 1 }.orEmpty()).map { (s, veces) ->
                StackSnapshot(
                    // Sin el numero interno que el motor pone detras de cada
                    // carta ("Lightning Bolt (5) - ... Grizzly Bears (4)"): no
                    // le dice nada al jugador.  Igual que el escritorio
                    // (TableScreen.effectText, 01-10-2026).  Y juntando varias,
                    // sin el "[Zone Changer: ...]" del final, que habla de una.
                    // Y sin el "gains hidden cardname" de una palabra clave oculta
                    // (Edifice of Authority, decision 628): forge.neo.match.EngineText.
                    texto = forge.neo.match.EngineText.stackText(
                        (if (veces > 1) forge.neo.match.StackGroups.withoutCause(s.text) else s.text).orEmpty(),
                    ).orEmpty().replace(NUMERO_DE_CARTA, ""),
                    veces = veces,
                    // La tuya boca abajo, con lo que es (Magar of the Magic Strings, decision 527).
                    fuente = s.sourceCard?.name.orEmpty() +
                        (forge.neo.card.FaceDownName.of(s.sourceCard) { mayFlip(it) }?.let { " ($it)" } ?: ""),
                    quien = s.activatingPlayer?.name.orEmpty(),
                    colores = s.sourceCard?.currentState?.colors?.color?.toInt() ?: 0,
                    // Todo lo de aqui abajo lo publica el motor y se estaba
                    // tirando: la pila solo decia el nombre de la carta.
                    // Y cuanto vale la X (decision 457, Discord: "display what X
                    // equals when an ai casts a potential board wipe").  La vista
                    // no la lleva: StackX la busca en la pila de la partida.
                    valorX = forge.neo.match.StackX.of(gv.game, s),
                    // Y de cuanto es un disparo (decision 937, Hurska Sweet-Tooth).
                    cantidad = cantidades[s.id]?.let { forge.neo.match.StackAmounts.label(s.text, it) },
                    costesOpcionales = listOfNotNull(
                        forge.neo.match.StackX.of(gv.game, s)?.let { "X = $it" }
                            ?: cantidades[s.id]?.let { forge.neo.match.StackAmounts.label(s.text, it) },
                        runCatching { s.optionalCostString.orEmpty() }.getOrDefault("").trim().takeIf { it.isNotEmpty() },
                    ).joinToString("  ·  "),
                    // Agrupados por quien los controla (decision 443, Discord:
                    // "grouped by their controller/owner"), como el escritorio.
                    objetivos = runCatching {
                        val texto = forge.neo.match.StackTargets.byController(s, yoEnLaPila,
                            { c -> c.currentState?.let { st -> st.translatedName?.takeIf { it.isNotBlank() } ?: st.name } },
                            { p -> p.name })
                        if (texto.isBlank()) emptyList() else listOf(texto)
                    }.getOrDefault(emptyList()),
                    idsCartasObjetivo = runCatching {
                        s.targetCards?.mapNotNull { it?.id }.orEmpty()
                    }.getOrDefault(emptyList()),
                    idsJugadoresObjetivo = runCatching {
                        s.targetPlayers?.mapNotNull { it?.id }.orEmpty()
                    }.getOrDefault(emptyList()),
                    esDisparo = runCatching { s.isTrigger }.getOrDefault(false),
                    disparoOpcional = runCatching { s.isOptionalTrigger }.getOrDefault(false),
                    esHabilidad = runCatching { s.isAbility }.getOrDefault(false),
                    recordar = recordarDe(s),
                    carta = s.sourceCard?.let { runCatching { breve(it) }.getOrNull() },
                ).let { fila ->
                    val permanente = !fila.esDisparo && !fila.esHabilidad &&
                        runCatching { s.sourceCard?.currentState?.type?.isPermanent == true }.getOrDefault(false)
                    if (permanente) fila.copy(reglas = fila.carta?.texto.orEmpty()) else fila
                }
            } },
            mensaje = mensaje,
            accionElegir = runCatching {
                // Y al elegir OBJETIVO, lo que dice la habilidad si dice una
                // sola cosa (decision 656: Swords to Plowshares).
                if (isSelecting && forge.neo.android.ui.Ajustes.leerBool(forge.neo.match.ChoiceAction.SETTING, true))
                    forge.neo.match.ChoiceAction.forPrompt(
                    ultimoMensaje,
                    preguntaActual() is forge.gamemodes.match.input.InputSelectTargets,
                ) else null
            }.getOrNull(),
            terminada = gv.isGameOver,
            // Por equipos gana un EQUIPO (decision 605): "Equipo 2", con la
            // palabra de Forge, como el escritorio.
            ganador = if (!gv.isGameOver) null else runCatching {
                val equipo = forge.neo.match.NeoTeams.winningTeam(gv)
                if (equipo >= 0) forge.util.Localizer.getInstance().getMessage("lblTeam") + " " + (equipo + 1)
                else gv.winningPlayerName
            }.getOrDefault(gv.winningPlayerName),
            ganaMiLado = gv.isGameOver && ganaMiLado(gv),
            // Con mas de una partida en el partido y este sin decidir: lo que
            // toca es la siguiente (decision 313).  En red se juegan partidas
            // sueltas (una por partido), asi que una copia atrasada del
            // invitado no puede ofrecer una siguiente que no existe.
            partidoSigue = gv.isGameOver && runCatching { !gv.isMatchOver && gv.numGamesInMatch > 1 }
                .getOrDefault(false),
            // NumPlayedGamesInMatch se congela al construir esta vista (antes de
            // empezar ESTA partida): +1 es la que se acaba de jugar.
            partidaNumero = runCatching { gv.numPlayedGamesInMatch + 1 }.getOrDefault(0),
            partidasDelPartido = runCatching { gv.numGamesInMatch }.getOrDefault(0),
            // Como va el partido al mejor de 3 (decision 431): lo escribe el jar.
            marcador = if (gv.isGameOver) runCatching { forge.neo.match.BestOf.score(gv) }.getOrNull() else null,
            // Y debajo, los logros que se acaban de ganar (decision 841).
            motivoFin = if (gv.isGameOver) listOfNotNull(
                runCatching { forge.neo.match.EndReason.text(gv.game) }.getOrNull()?.takeIf { it.isNotBlank() },
                logrosFin,
            ).joinToString("\n").ifBlank { null } else null,
            sinImplementar = sinImplementar.get(),
            botones = botones,
            mantenerParaParar = !isReplay &&
                runCatching { forge.neo.match.HoldPriority.waiting(gameController) }.getOrDefault(false),
            hayJugadorLocal = hasLocalPlayers(),
            // HOT SEAT: la cortina al pasar el aparato (decision 221).
            cortina = if (hotSeat() && !gv.isGameOver) cortinaDe else null,
            zonaAbierta = zonaAbierta(gv.players, combate),
            hayRecordado = hayRecordado(),
            combate = emparejar(combate),
            // Una copia, no el conjunto vivo: el retrato es inmutable y lo lee
            // el hilo de interfaz mientras el del motor puede estar
            // preguntandole a `isUiSetToSkipPhase` (DECISIONES 12).
            paradas = synchronized(paradas) { paradas.map { it.name }.toSet() },
            paradasRival = synchronized(paradasRival) { paradasRival.map { it.name }.toSet() },
            faseMotor = gv.phase?.name.orEmpty(),
            pagoAtascado = pagoAtascado,
            pagoAMano = pagoAMano,
            pagando = pagando,
            cartaDelPrompt = cartaDelPrompt,
            registro = if (registroAbierto) leerRegistro(gv) else null,
            registroParaCopiar = if (registroAbierto) textoDetallado() else null,
            porQueNo = porQueNo,
            rivalVisto = rivalVisto,
            eligiendoJugador = esperandoUnJugador(),
            jugadoresElegibles = jugadoresQueValen(),
            declarandoAtacantes = declarandoAtacantes(),
            declarandoBloqueadores = declarandoBloqueadores(),
            decisionDeCombate = decisionDeCombate(),
            apilarFichas = apilarFichas,
            soloArte = soloArte,
            sinNombres = sinNombres,
            nombreEncima = nombreEncima,
            marcoDeColor = marcoDeColor,
            nombresEnMano = nombresEnMano,
            manoEnAbanico = manoEnAbanico,
            costeDepende = costeDepende,
            confirmarCombate = confirmarCombate,
            tocarMesaActua = tocarMesaActua,
            elegidas = runCatching { if (isSelecting) elegidasAhora() else 0 }
                .getOrDefault(0),
            necesarias = runCatching {
                if (!isSelecting) 0
                else if (getSelectionMin() > 0) getSelectionMin() else getSelectionMax()
            }.getOrDefault(0),
            maximoElegir = runCatching { if (isSelecting) getSelectionMax() else 0 }.getOrDefault(0),
        )
    }

    /**
     * SE ESTA MIRANDO EL REGISTRO.
     *
     * Un booleano y no una copia de las lineas: asi el registro se rehace en
     * cada retrato mientras esta abierto y **se ve llegar lo que pasa**, que en
     * el turno de la IA es justo cuando sirve.
     */
    @Volatile
    private var registroAbierto: Boolean = false

    /**
     * EL REGISTRO DETALLADO de esta partida, o null si el ajuste esta apagado
     * (decision 342).  Lo escribe el escritorio (`forge.neo.match.DetailLog`,
     * por el jar), en memoria: fases y si te paras, prioridad, la pila entera
     * con objetivos y costes, el combate, cada aviso y sus botones, tus toques
     * y cada eleccion con lo que contestaste.  Se queda puesto al acabar, para
     * poder leerlo en la pantalla del final.
     */
    @Volatile
    internal var detalle: forge.neo.match.DetailLog? = null
        private set

    /**
     * LA RONDA al lado del turno (decision 348, Discord: *"Turn 23 (Round 12)"*).
     * El motor no la lleva; la cuenta el escritorio (`RoundCounter`, por el
     * jar).  Una por partida, rehecha en `openView`, y alimentada siempre: asi
     * encender el ajuste a media partida dice la buena.
     */
    @Volatile
    private var rondas = forge.neo.match.RoundCounter()

    /** La ronda que se ensenya: 0 con el ajuste apagado. */
    private fun rondaMostrada(gv: forge.game.GameView?): Int {
        val r = if (gv == null) 0 else runCatching { rondas.round(gv) }.getOrDefault(0)
        return if (forge.neo.android.ui.Ajustes.leerBool(MOSTRAR_RONDA, false)) r else 0
    }

    /** Todo el registro detallado como texto, para copiarlo; null si esta apagado. */
    internal fun textoDetallado(): String? = runCatching { detalle?.text() }.getOrNull()

    internal fun alternarRegistro() {
        registroAbierto = !registroAbierto
        marcarSucio()
    }

    /**
     * EL REGISTRO DE LA PARTIDA, agrupado por turnos y con el mas reciente
     * arriba.
     *
     * **El motor ya lo estaba anotando todo** (`GameView.getGameLog()`); lo
     * estabamos tirando.  Es el mismo patron que se repite en todo el proyecto:
     * la informacion ya esta, solo hay que ensenyarla.
     *
     * Las fases y el mana se quedan FUERA a proposito: cambian varias veces por
     * turno, no explican nada y ahogarian lo unico que importa aqui, que es
     * *"por que se ha muerto mi criatura"*.  Es la misma lista que
     * `GameLogView.INTERESTING` del escritorio.
     */
    private fun leerRegistro(gv: forge.game.GameView): List<LineaDeRegistro> = runCatching {
        detalle?.let { return leerRegistroDetallado(it) }
        val log = gv.gameLog ?: return emptyList()
        // ⚠️ `getAllEntries()` devuelve ORDEN DE INSERCION, o sea lo mas VIEJO
        // primero.  El que da lo reciente primero es `getLogEntries`, que es
        // otro metodo - y darle la vuelta a este, que es lo que se hacia aqui,
        // rompia dos cosas a la vez sin dar ningun error: las lineas de dentro
        // de un turno se leian al reves, y la cabecera "Turn N" caia DETRAS de
        // sus lineas, asi que cada grupo juntaba un turno con las jugadas del
        // turno anterior.  Se agrupa en orden y se da la vuelta a los GRUPOS
        // (abajo), que es lo unico que hay que invertir.  Misma trampa que el
        // escritorio (las trampas conocidas del PC, 21-09-2026).
        // Con lo que se ha revelado en su sitio (decision 448, `RevealLog`).
        val todas = forge.neo.match.RevealLog.merged(log)
        val yo: PlayerView? = delante() ?: runCatching { localPlayers?.firstOrNull() }.getOrNull()
        // El nombre DE PARTIDA, no el del perfil: las lineas las escribe el
        // motor con `Player.toString()`, que es el desempatado.  Con dos
        // jugadores llamados igual, buscar el del perfil resaltaria tambien lo
        // que hace el otro.
        val miNombre = yo?.name?.lowercase()

        // Las cartas de cada linea (decision 399): por su numero de partida, el
        // mismo buscador que el escritorio.
        val buscar = forge.neo.match.LogCardLinks.lookupIn(gv)

        val turnos = ArrayList<MutableList<LineaDeRegistro>>()
        var actual: MutableList<LineaDeRegistro>? = null
        for (e in todas) {
            if (e == null || e.type() !in TIPOS_DE_REGISTRO) continue
            val texto = e.message().orEmpty().trim()
            if (texto.isEmpty()) continue
            if (e.type() == forge.game.GameLogEntryType.TURN) {
                actual = ArrayList()
                turnos.add(actual)
                actual.add(LineaDeRegistro(texto, cabeceraDeTurno = true))
            } else {
                if (actual == null) {
                    actual = ArrayList()
                    turnos.add(actual)
                }
                val fuente = runCatching { e.sourceCard() }.getOrNull()
                val trozos = runCatching {
                    forge.neo.match.LogCardLinks.split(texto, fuente, buscar).map { p ->
                        TrozoDeRegistro(p.text(), p.card()?.let { visibleBreve(it) })
                    }
                }.getOrDefault(emptyList())
                actual.add(
                    LineaDeRegistro(
                        texto, mia = esMia(e, yo, miNombre),
                        carta = fuente?.let { visibleBreve(it) },
                        trozos = if (trozos.any { it.carta != null }) trozos else emptyList(),
                    )
                )
            }
        }
        // Los turnos, del mas reciente al mas viejo; dentro de cada uno, en
        // orden.  En una partida de Commander de cuarenta turnos, abrir el
        // registro y tener que bajar hasta el final para ver lo ultimo es justo
        // lo que esto evita.
        turnos.reversed().flatten()
    }.getOrDefault(emptyList())

    /**
     * EL REGISTRO DETALLADO, en el mismo panel (decision 342): agrupado por
     * turnos y con el mas reciente arriba, como el normal.  Lo tuyo (toques,
     * OK, respuestas) en color.  Cada linea lleva su fase delante, y a las del
     * registro de siempre se les quita el "LOG TIPO:" - al copiarlo se queda.
     */
    private fun leerRegistroDetallado(d: forge.neo.match.DetailLog): List<LineaDeRegistro> {
        val turnos = ArrayList<MutableList<LineaDeRegistro>>()
        var actual: MutableList<LineaDeRegistro> = ArrayList<LineaDeRegistro>().also { turnos.add(it) }
        for (e in d.entries()) {
            when (e.kind()) {
                forge.neo.match.DetailLog.Kind.TURN -> {
                    actual = ArrayList<LineaDeRegistro>().also { turnos.add(it) }
                    actual.add(LineaDeRegistro(e.text().trim('=', ' '), cabeceraDeTurno = true))
                }
                else -> {
                    val texto = e.text().replace(LOG_TIPO, "")
                    val fase = e.phase()
                    actual.add(
                        LineaDeRegistro(
                            if (fase.isEmpty()) texto else "$fase · $texto",
                            mia = e.kind() == forge.neo.match.DetailLog.Kind.ACTION,
                        )
                    )
                }
            }
        }
        return turnos.filter { it.isNotEmpty() }.reversed().flatten()
    }

    /**
     * Si esta linea te toca a ti.
     *
     * Se mira primero la carta que el motor adjunta a la entrada - que es lo
     * fiable - y solo si no hay carta se recurre a buscar tu nombre en el
     * texto.
     */
    private fun esMia(
        e: forge.game.GameLogEntry,
        yo: PlayerView?,
        miNombre: String?,
    ): Boolean {
        if (yo == null) return false
        val carta = runCatching { e.sourceCard() }.getOrNull()
        if (carta != null) {
            if (yo == carta.controller || yo == carta.owner) return true
        }
        return miNombre != null && e.message().orEmpty().lowercase().contains(miNombre)
    }

    /**
     * LAS CARTAS QUE HAY AHORA MISMO EN EL CAMPO DE BATALLA, de los dos lados.
     *
     * Solo para una cosa: decidir si una carta enganchada se pinta bajo su
     * anfitriona o en su propio hueco.  Si la anfitriona no esta en ninguna
     * parte - se ha ido a otra zona entre dos retratos - la carta se queda con
     * su sitio en vez de desaparecer de la mesa.
     *
     * Se calcula UNA vez por retrato, por lo mismo que [idsJugablesFuera]:
     * `retratar` se llama por cada carta y buscar en una lista por cada una
     * seria cuadratico.
     */
    private var idsEnLaMesa: Set<Int> = emptySet()

    /** A que cartas apunta algo de la pila: ver `CardOnTable.apuntada`. */
    private var idsApuntadas: Set<Int> = emptySet()

    // ------------------------------------------------------------------
    //  EL RIVAL A LA VISTA (partidas de mas de dos)
    // ------------------------------------------------------------------

    /**
     * EL MOTOR ESPERA QUE SE TOQUE UN JUGADOR, no una carta.
     *
     * ⚠️ **Se mira `getSelectionMax()` y no `isSelecting()`**, que es la trampa
     * de siempre: `isSelecting()` pregunta si hay CARTAS elegibles, y aqui lo
     * que se elige es un jugador - el motor no marca ni una carta.  Es la misma
     * comprobacion que `NeoMatchUI.isWaitingForPlayerPick` del escritorio.
     *
     * En Android esto no es un adorno: con tres rivales solo se pinta la franja
     * de uno, asi que sin esto la pregunta de "quien empieza" seria
     * **imposible de contestar** para dos de los cuatro jugadores.
     */
    /**
     * QUIENES se pueden elegir (decision 265): los `getValidChoices()` del
     * input vivo, leidos por `forge.neo.match.PlayerPick` del escritorio.
     * Vacio si no es una eleccion de jugador o no se sabe.
     */
    private fun jugadoresQueValen(): Set<Int> = runCatching {
        forge.neo.match.PlayerPick.pending(gameController).map { it.player().id }.toSet()
    }.getOrDefault(emptySet())

    private fun esperandoUnJugador(): Boolean = runCatching {
        selectionMax > 0 && countPickedSelectables() < selectionMin && !isSelecting
    }.getOrDefault(false)

    /** El rival que se esta pintando arriba, por su id.  -1 = ninguno. */
    @Volatile
    internal var rivalVisto: Int = -1
        private set

    /**
     * Es un nodo de Ascenso: el mulligan, London siempre, se tenga el ajuste que
     * se tenga (decision 236; `FriendlyMulligan.ASCENT_RULE`).  Lo pone
     * `AscentMatch` antes de abrir la partida.
     */
    internal var ascenso: Boolean = false

    /**
     * Si caes en una mesa de cuatro, se acaba (decision 582): el Coliseo y el
     * campeonato de Commander de la Quest, donde caer ya es perder.  Aparte de
     * [ascenso], que ademas pone el mulligan London.
     */
    internal var cerrarAlCaer: Boolean = false

    /**
     * La vida de la Horda es su biblioteca (decision 819).  Se la reconoce por
     * su carta de reglas en la zona de mando (HordeFace.isHorde, del jar), no
     * por el nombre: asi vale tambien en red (decision 838), donde la Horda la
     * sienta el anfitrion y esta mesa no sabe como se llama.  Sus aliados
     * (decision 837) ensenyan la suya.
     */
    private fun esHorda(p: PlayerView): Boolean = forge.neo.horde.HordeFace.isHorde(p)

    /** De quien era el turno la ultima vez, para detectar que ha cambiado. */
    private var ultimoDeTurno: Int = -2

    private val ataqueSincronizado = java.util.concurrent.atomic.AtomicReference<Any?>(null)

    private fun sincronizarDefensorInicial() {
        val control = gameController as? forge.player.PlayerControllerHuman ?: return
        val entrada = control.inputQueue?.input as? forge.gamemodes.match.input.InputAttack ?: return
        if (ataqueSincronizado.getAndSet(entrada) === entrada) return
        // Esperar al final del refresco inicial: InputAttack acaba de elegir su primer defensor.
        android.os.Handler(android.os.Looper.getMainLooper()).post {
            NeoThreads.onInput {
                if (control.inputQueue.input === entrada && declarandoAtacantes()) {
                    val rival = gameView?.players?.firstOrNull { it.id == rivalVisto }
                    if (rival != null && !isHighlighted(rival)) {
                        control.selectPlayer(rival, null)
                        Log.i(TAG, "defensor inicial sincronizado con mesa visible: " + rival.name)
                    }
                }
            }
        }
    }

    /**
     * Lo pide el jugador tocando una pestanya.
     *
     * **Y LA PESTANYA ELIGE TAMBIEN A QUIEN ATACAS.**  Esto no es un extra: es
     * un fallo que el escritorio ya se comio y documento, y aqui estaba
     * recien plantado.
     *
     * `InputAttack` guarda un *defensor actual* y **todo lo que toques ataca a
     * ese**, mires a quien mires.  Cambiar de pestanya es cosa nuestra y el
     * motor no se entera: mirabas a Nissa, tocabas una criatura, y atacaba a
     * Liliana.  Y es de los peores fallos posibles - el ataque se declara
     * perfectamente, solo que contra quien no era, y no hay forma de darse
     * cuenta hasta que pega.
     *
     * Aqui no hay ninguna regla nuestra: es el MISMO `selectPlayer` que manda
     * tocar su barra.  Solo se traduce el gesto.
     */
    internal fun verRival(id: Int) {
        rivalVisto = id
        if (declarandoAtacantes()) {
            val p = gameView?.players.orEmpty().firstOrNull { it.id == id }
            // Si ya es el defensor, no se manda nada: `selectPlayer` sobre el
            // que ya esta elegido no hace danyo, pero encola trabajo en el
            // motor por cada toque de pestanya.
            if (p != null && !runCatching { isHighlighted(p) }.getOrDefault(false)) {
                Log.i(TAG, "pestanya " + p.name + " -> nuevo defensor")
                tocarJugador(id)
            }
        }
        marcarSucio()
    }

    /**
     * SI EL MOTOR ESTA ESPERANDO AHORA MISMO QUE DECLARES ATACANTES.
     *
     * Se comprueba porque **`selectPlayer` NO es inofensivo en cualquier
     * momento**: durante un lanzamiento significa *"te elijo a ti de
     * objetivo"*, y mirar a un rival no puede convertirse en apuntarle.
     *
     * ⚠️ La clave es `isSelecting()`: los dos inputs que dan sentido a elegir
     * un jugador (`InputSelectTargets` y `InputSelectEntitiesFromList`)
     * publican sus candidatos con `setSelectables`, e `InputAttack` **no**.
     * Con eso, mas la fase y el turno, no queda ningun caso ambiguo.  Es la
     * misma comprobacion que `NeoMatchUI.isDeclaringAttackers`.
     */
    private fun declarandoAtacantes(): Boolean = runCatching {
        val gv = gameView ?: return false
        if (gv.isGameOver) return false
        if (gv.phase?.name != "COMBAT_DECLARE_ATTACKERS") return false
        hasLocalPlayers() && !pagandoMana && !isSelecting && turnoDeMiEquipo(gv)
    }.getOrDefault(false)

    /**
     * SI EL MOTOR ESTA ESPERANDO QUE DECLARES BLOQUEADORES.
     *
     * Lo mismo que [declarandoAtacantes] pero del otro lado, y con el turno al
     * reves: bloqueas en el turno de OTRO.  Y con la misma guardia de
     * `isSelecting`, por lo mismo - durante un lanzamiento, tocar una carta
     * significa apuntarle.
     */
    private fun declarandoBloqueadores(): Boolean = runCatching {
        val gv = gameView ?: return false
        if (gv.isGameOver) return false
        if (gv.phase?.name != "COMBAT_DECLARE_BLOCKERS") return false
        if (gv.playerTurn == null) return false
        hasLocalPlayers() && !pagandoMana && !isSelecting && !turnoDeMiEquipo(gv)
    }.getOrDefault(false)

    /**
     * EL MOTOR ESTA ESPERANDO LA DECLARACION MISMA, no solo la fase.
     *
     * ⚠️ **Es distinto de [declarandoAtacantes], y la diferencia se vio
     * jugando**: aquellos miran la FASE, que es lo correcto para lo que hacen
     * (invertir el orden de un arrastre: `InputAttack` guarda un defensor
     * actual durante todo el paso).  Pero la fase **no acaba al declarar**: en
     * cuanto has declarado sigues en `COMBAT_DECLARE_ATTACKERS`, ahora con
     * prioridad para lanzar trucos, y el boton ya no confirma nada - pasa
     * prioridad.
     *
     * Con la fase sola, el boton seguia diciendo *"Confirmar ataque"* despues
     * de haber atacado, o sea **mentia sobre lo que iba a hacer**: es el fallo
     * que el escritorio lleva documentado (*"doy a OK para cerrar el cartel y
     * lo que hago es pasar turno"*).
     *
     * Esto pregunta por el `Input` de verdad, que es lo unico que sabe si
     * queda algo que declarar.  Se usa para DOS cosas y las dos son de
     * presentacion: como se llama el boton y si hace falta confirmar
     * (`AccionesContextuales`).  Ninguna toca las reglas.
     */
    private fun decisionDeCombate(): Boolean = runCatching {
        val control = gameController as? forge.player.PlayerControllerHuman ?: return false
        when (control.inputQueue?.input) {
            is forge.gamemodes.match.input.InputAttack,
            is forge.gamemodes.match.input.InputBlock -> true
            else -> false
        }
    }.getOrDefault(false)

    /**
     * Se esta pagando mana ahora mismo.
     *
     * Durante un pago, tocar un jugador puede significar *"pago vidas con
     * mana phyrexiano"*, asi que la pestanya no puede mandar `selectPlayer`
     * aunque la fase sea la de declarar atacantes - se puede lanzar un truco
     * en mitad de la declaracion.
     */
    @Volatile
    private var pagandoMana: Boolean = false

    /** Si el rastreo de cartas accionables esta encendido ahora mismo. */
    private val rastreoEncendido = AtomicBoolean(true)

    /**
     * EL RASTREO DE CARTAS ACCIONABLES, ENCENDIDO O APAGADO.
     *
     * ⚠️ **Esto no es una optimizacion: evita que la partida reviente.**  Es
     * una trampa que el escritorio ya se comio y midio, y aqui estaba entera
     * (`NeoMatchUI.setActionableScans`).
     *
     * El `Tracker` del motor dice en su javadoc *"Not thread-safe - game thread
     * only"*, y durante un pago de mana hay **dos** hilos dentro: el del pago
     * (`ComputerUtilMana.payManaCost`, que corre en un hilo de partida) y el de
     * interfaz, porque el refresco del mensaje del pago **no es solo pintar**:
     * `InputPayMana.updateMessage` llama a `pushActionableCards`, que recorre
     * tus zonas preguntandole a cada carta por sus habilidades, y eso congela y
     * descongela el `Tracker`.
     *
     * Los dos a la vez dan `ConcurrentModificationException` **a mitad de
     * `Tracker.unfreeze`** - el bucle que aplica los cambios pendientes a las
     * vistas -, asi que los que quedaban detras ni se aplican ni se limpian.
     * El sintoma que se ve jugando: *"pagas 6 de mana y solo se giran 2
     * tierras"*, o una carta con el estado viejo, o la partida muerta.
     *
     * **Nos toca a nosotros y no a la interfaz vieja de Forge porque pulsamos
     * "Auto" al instante**: un humano tarda medio segundo y para entonces el
     * refresco ya termino.  Es la regla de siempre - el motor da por hecho
     * reflejos humanos.
     *
     * No se puede tocar el motor, pero ese recorrido **tiene interruptor**:
     * `UI_SHOW_ACTIONABLE_HIGHLIGHTS`, que Forge consulta antes de mirar una
     * sola carta.  Se apaga mientras el "Auto" paga y se enciende en cuanto el
     * pago acaba - o en cuanto queda claro que va a pagar el jugador a mano,
     * que es justo cuando los resaltados hacen falta.
     */
    private fun escaneos(on: Boolean) {
        if (rastreoEncendido.get() == on) return
        rastreoEncendido.set(on)
        runCatching {
            FModel.getPreferences().setPref(
                ForgePreferences.FPref.UI_SHOW_ACTIONABLE_HIGHLIGHTS, on,
            )
        }.onFailure { rastreoEncendido.set(true) }
        if (!on) {
            // Lo que hubiera resaltado deja de tener sentido: durante el pago
            // automatico no se toca nada a mano.
            runCatching { setSelection(getSelection().withActionable(emptyList())) }
        } else {
            volverAPedirJugables()
        }
    }

    /**
     * AL VOLVER A ENCENDER EL RASTREO, LO JUGABLE OTRA VEZ (decision 302).
     * Discord, 11-10-2026: *"During main phase 1 ... castable cards that
     * normally have the blue indicator lose said indicator"*.  El motor publica
     * lo jugable (`InputPassPriority.showNormalPrompt` -> `pushActionableCards`)
     * ANTES de `updateButtons`, que es donde vemos que el pago automatico ha
     * acabado y encendemos el rastreo: tarde, ya habia preguntado con el
     * rastreo apagado y habia borrado los resaltados.  Se le pide otra vez,
     * solo con la prioridad normal delante (estamos dentro de su propio
     * `showNormalPrompt`, en su hilo).  El escritorio igual:
     * `NeoMatchUI.republishActionables`.
     */
    private fun volverAPedirJugables() {
        val pch = gameController as? forge.player.PlayerControllerHuman ?: return
        runCatching {
            if (pch.inputQueue.input is forge.gamemodes.match.input.InputPassPriority) {
                // Desde Forge #12414 lo resaltado viaja en la seleccion.
                setSelection(getSelection().withActionable(pch.getActionableCards(false, null)))
            }
        }.onFailure { Log.w(TAG, "no se han podido volver a pedir los resaltados", it) }
    }

    /**
     * QUE RIVAL SE VE ARRIBA.  Tres reglas, en este orden de prioridad.
     *
     * 1. **Si el motor espera que elijas algo que esta en la mesa de otro
     *    rival, se pasa a esa mesa.**  Y esto no es comodidad: con tres rivales
     *    y una mesa a la vista, una pregunta de "elige una criatura" sobre una
     *    carta que no se esta pintando es una pregunta **imposible de
     *    contestar** - la partida se queda ahi para siempre y sin ninguna
     *    pista.  Va primero porque es lo unico que puede bloquear la partida.
     * 2. **Al empezar el turno de un rival, se pasa a su vista.**  En una
     *    partida a cuatro es dificil seguir quien esta jugando si la mesa se
     *    queda mirando a otro; asi el turno de Chandra se ve en el turno de
     *    Chandra.  Es la regla del escritorio (`TableBinder`).
     * 3. Y si el elegido ya no vale - se ha muerto, o nunca hubo -, el primero.
     *
     * El jugador puede cambiarlo a mano en cualquier momento tocando la ficha
     * de un rival; lo unico que le pisa esa decision es la regla 1, que es la
     * que evita el bloqueo.
     *
     * ⚠️ **Y la regla 1 solo pisa cuando de verdad hace falta** (21-09-2026).
     * Estaba escrita como *"si CUALQUIER rival tiene algo elegible, vete al
     * primero que lo tenga"*, y eso convertia el cambio a mano en imposible:
     * el jugador tocaba la ficha de Nissa para apuntar a una criatura suya, y
     * **60 ms despues el siguiente retrato lo devolvia a Chandra** porque
     * Chandra tambien tenia objetivos validos y estaba antes en la lista.
     * Reportado jugando: *"estaba tocando a Nissa para apuntar a una criatura
     * suya y no podia, no se por que"* - y no se ve como un fallo, se ve como
     * que la ficha no responde.
     *
     * Ahora la regla es *"si lo que estas viendo no tiene nada que elegir y
     * otro si, vete alli"*. Sigue evitando el bloqueo - que es lo unico para
     * lo que existe - y deja de discutirle al jugador a donde mira.
     */
    private fun elegirRivalVisto(todos: Iterable<PlayerView>, deTurno: PlayerView?): Int {
        // MIRANDO UNA PARTIDA DE SOLO IAS no hay asiento propio, asi que el
        // primero hace de "abajo" y los demas son los rivales.  Es la misma
        // regla de respaldo que el escritorio (`TableBinder`: si no se
        // encuentra el asiento local, `bottom = players.get(0)`).
        //
        // Sin esto, en modo observador TODOS eran rivales, la pantalla se
        // quedaba con uno solo arriba y nadie abajo: una partida de dos IAs se
        // veia a medias.
        val abajo = abajoDe(todos)
        val rivales = todos.filter { it != abajo }
        if (rivales.isEmpty()) {
            rivalVisto = -1
            return -1
        }

        // 1. Lo que el motor espera que elijas manda sobre todo lo demas,
        //    PERO solo cuando lo que se esta viendo no sirve para contestar.
        if (runCatching { isSelecting }.getOrDefault(false)) {
            val vistoAhora = rivales.firstOrNull { it.id == rivalVisto }
            // Tu propia mesa esta SIEMPRE a la vista: si el objetivo valido
            // esta ahi, no hay nada que desbloquear y mover la vista del rival
            // seria quitarle al jugador la mesa que estaba mirando por nada.
            val sirveLoQueSeVe = (vistoAhora != null && tieneElegible(vistoAhora)) ||
                (abajo != null && tieneElegible(abajo))
            if (!sirveLoQueSeVe) {
                val conElegible = rivales.firstOrNull { p -> tieneElegible(p) }
                if (conElegible != null && conElegible.id != rivalVisto) {
                    Log.i(TAG, "cambio de rival a la vista: hay algo que elegir en " + conElegible.name)
                    rivalVisto = conElegible.id
                    return rivalVisto
                }
            }
        }

        // 2. El turno de un rival se ve en la mesa de ese rival.
        val idDeTurno = deTurno?.id ?: -1
        if (idDeTurno != ultimoDeTurno) {
            ultimoDeTurno = idDeTurno
            if (rivales.any { it.id == idDeTurno }) rivalVisto = idDeTurno
        }

        // 3. Y si el elegido ya no esta en la mesa, el primero.
        if (rivales.none { it.id == rivalVisto }) rivalVisto = rivales.first().id
        return rivalVisto
    }

    /**
     * Si este jugador tiene ahora mismo algo que el motor deja elegir.
     *
     * Se pregunta sobre los `CardView` y no sobre el retrato a proposito: el
     * retrato de un rival que no se esta viendo **no trae su campo**, que es
     * justo donde estaria la carta que hay que encontrar.
     */
    private fun tieneElegible(p: PlayerView): Boolean = runCatching {
        val zonas = sequenceOf(p.battlefield, p.command, p.graveyard, p.exile)
        zonas.any { zona -> zona.orEmpty().any { it != null && isSelectable(it) } }
    }.getOrDefault(false)

    /**
     * EL COMBATE, EMPAREJADO: quien ataca a quien y quien le sale al paso.
     *
     * Lo empareja `CombatView` entero y nosotros no deducimos nada: el motor es
     * el unico que sabe de bandas de ataque, de bloqueos multiples y de
     * defensores que no son jugadores (un planeswalker, una batalla).
     *
     * Existe porque el combate era lo menos legible de la mesa - reportado
     * jugando: *"no me preguntaba claramente por bloqueadores, funcionaba
     * raro"*.  Las atacantes se adelantaban un poco y ya esta; cual bloqueaba a
     * cual no habia forma de saberlo, que es justo lo que hay que decidir en esa
     * fase.
     */
    /**
     * Las atacantes que YA han sido bloqueadas en este combate (decision 187).
     *
     * Una atacante bloqueada **sigue bloqueada aunque su bloqueador muera**
     * (regla 509.1h): no pega al jugador.  Pero `CombatView` solo publica los
     * bloqueadores que siguen vivos, asi que en cuanto morian las fichas que
     * paraban a dos Grizzly Bears la mesa decia "4 sin bloquear" y volvia a
     * pintar las flechas gordas hacia ti - con la vida intacta, porque el
     * motor no se equivoca.  Se apunta mientras dura el combate y se olvida
     * al acabar.  Solo los bloqueos CONFIRMADOS (`getBlockers`): uno planeado
     * se puede quitar todavia.
     */
    @Volatile
    private var bloqueadasEsteCombate: Set<Int> = emptySet()

    private fun anotarBloqueos(combate: CombatView?) {
        if (combate == null) {
            bloqueadasEsteCombate = emptySet()
            return
        }
        runCatching {
            val atacantes = combate.attackers?.filterNotNull().orEmpty()
            val vivas = atacantes.map { it.id }.toHashSet()
            val ahora = atacantes.filter { combate.getBlockers(it)?.isEmpty() == false }.map { it.id }
            bloqueadasEsteCombate = (bloqueadasEsteCombate.filter { it in vivas } + ahora).toSet()
        }
    }

    private fun emparejar(combate: CombatView?): List<Enfrentamiento> {
        if (combate == null) return emptyList()
        return runCatching {
            combate.attackers?.toList().orEmpty().mapNotNull { atacante ->
                if (atacante == null) return@mapNotNull null
                val contra = combate.getDefender(atacante)
                Enfrentamiento(
                    atacante = retratar(atacante, combate),
                    defensor = nombreDe(contra),
                    // QUIEN ES, no solo como se llama.  Es lo que deja dibujar
                    // la flecha hasta el (decision 80): con el nombre solo se
                    // puede escribir, y escribirlo era justo lo que se leia
                    // mal.
                    defensorJugador = (contra as? PlayerView)?.id ?: -1,
                    defensorCarta = (contra as? CardView)?.id ?: -1,
                    // Los planeados cuentan: mientras el motor te esta pidiendo
                    // bloqueadores, los que ya has puesto todavia no son
                    // "bloqueadores" de verdad, y son exactamente los que hay
                    // que ver para decidir el siguiente.
                    bloqueadores = (
                        combate.getBlockers(atacante)?.toList().orEmpty().ifEmpty {
                            combate.getPlannedBlockers(atacante)?.toList().orEmpty()
                        }
                        ).filterNotNull().map { retratar(it, combate) },
                    yaBloqueada = atacante.id in bloqueadasEsteCombate,
                )
            }
        }.getOrDefault(emptyList())
    }

    /**
     * La zona que se esta mirando, si hay alguna.
     *
     * **Quien decide que se ve NO somos nosotros**: cada carta pasa por
     * `retratar`, que a su vez pregunta a `mayView()`.  Una carta exiliada boca
     * abajo del rival sale boca abajo, y eso es correcto - lo que aqui se abre
     * es la zona, no la informacion.
     */
    private fun zonaAbierta(jugadores: Iterable<PlayerView>, combate: CombatView?): ZonaAbierta? {
        // Lo revelado sin dialogo va primero: el motor esta esperando a que
        // digas que lo has visto, y esto es lo que hay que ver.
        reveladas?.let { (duenyo, cartas) ->
            return ZonaAbierta(
                pestanyas = emptyList(),
                jugador = duenyo?.name.orEmpty(),
                zona = ZoneType.Hand.name,
                cartas = cartas.map { retratar(it, combate) },
                puedesElegir = false,
                delMotor = false,
            )
        }
        // El motor manda sobre el jugador: si un hechizo esta esperando un
        // objetivo en una zona oculta, eso gana a lo que se estuviera mirando
        // por curiosidad.
        val idJugador: Int
        val zona: ZoneType
        val esDelMotor: Boolean
        val pedidaPorElMotor = zonaDelMotor
        if (pedidaPorElMotor == null) porVer?.let { quedan ->
            return ZonaAbierta(
                jugador = "",
                zona = "",
                titulo = forge.neo.NeoText.get("deckLeft.title", quedan.size),
                cartas = quedan,
            )
        }
        if (pedidaPorElMotor != null) {
            idJugador = pedidaPorElMotor.first; zona = pedidaPorElMotor.second; esDelMotor = true
        } else {
            val pedida = zonaPedida ?: return null
            idJugador = pedida.first; zona = pedida.second; esDelMotor = false
        }
        val p = jugadores.firstOrNull { it.id == idJugador } ?: return null
        // Tu biblioteca al acabar: entera (decision 590), y si perdiste a
        // varios y el motor te la quito, la de antes de perder (decision 657).
        val bibliotecaAlAcabar = zona == ZoneType.Library && !esDelMotor && partidaAcabadaYMia(p)
        val cartas = runCatching {
            val zonaCartas: Iterable<CardView>? =
                if (zona == ZoneType.Library) bibliotecaQueSeEnsenya(p) else p.getCards(zona)
            zonaCartas?.toList() ?: emptyList()
        }.getOrDefault(emptyList())
            // LA BIBLIOTECA ES INFORMACION OCULTA, Y AQUI SE ABRE IGUAL.
            //
            // No es una contradiccion con la decision 24: lo que se ensenya es
            // **solo lo que el motor ya ha dicho que puedes jugar desde ahi**
            // (`getFlashback`, ver `releerJugablesFuera`), que con Bolas's
            // Citadel, Future Sight u Oracle of Mul Daya es la carta de arriba
            // y nada mas.  Sin esto esa carta se podia jugar en el escritorio y
            // aqui no: el contador BIB no se tocaba, asi que no habia por donde
            // llegar a ella - y no daba ningun error, simplemente no se podia
            // jugar la carta.
            //
            // El filtro NO se aplica cuando abre el MOTOR: ahi la zona se abre
            // para buscar o para apuntar, y ensenyar media biblioteca en una
            // busqueda seria romper la jugada.
            .filter {
                esDelMotor || zona != ZoneType.Library || bibliotecaAlAcabar ||
                    (it != null && idsJugablesFuera.contains(it.id))
            }
        // Y en cuanto se lanza esa carta, el visor se va solo: una biblioteca
        // abierta y vacia diria que no te queda mazo.
        if (cartas.isEmpty() && !esDelMotor && zona == ZoneType.Library) return null
        val manoAjena = zona == ZoneType.Hand && !isLocalPlayer(p)
        // En la mano de un rival, las vistas delante: el orden de las tapadas
        // diria cual ha robado la ultima (decision 933).
        val retratos = cartas.map { retratar(it, combate) }
            .let { l -> if (manoAjena) l.sortedBy { it.bocaAbajo } else l }
        // Las pestanyas, solo si el motor abrio mas de una zona (ver
        // [zonasDelMotor]).  Cada una dice si dentro hay algo que se puede
        // elegir: con dos cementerios abiertos, saber en cual esta el objetivo
        // sin abrirlos uno a uno es la mitad de que sirvan.
        val pestanyas = if (esDelMotor && zonasDelMotor.size > 1) {
            zonasDelMotor.mapNotNull { (id, zt) ->
                val due = jugadores.firstOrNull { it.id == id } ?: return@mapNotNull null
                val dentro = runCatching { due.getCards(zt).orEmpty().toList() }.getOrDefault(emptyList())
                PestanyaDeZona(
                    jugador = due.name.orEmpty(),
                    zona = zt.name,
                    cartas = dentro.size,
                    conElegibles = dentro.any { it != null && runCatching { isSelectable(it) }.getOrDefault(false) },
                    abierta = id == idJugador && zt == zona,
                )
            }
        } else {
            emptyList()
        }
        return ZonaAbierta(
            pestanyas = pestanyas,
            jugador = p.name.orEmpty(),
            zona = zona.name,
            cartas = retratos,
            // Se puede tocar por DOS motivos distintos, y los dos valen: porque
            // el motor esta esperando que elijas, o porque tienes ahi dentro
            // algo que puedes lanzar ahora mismo.  Lo segundo es lo que hace
            // que Gravecrawler se pueda jugar desde el cementerio.
            puedesElegir = esDelMotor || retratos.any { it.jugable },
            delMotor = esDelMotor,
            manoAjena = manoAjena,
            funda = runCatching { p.sleeveIndex }.getOrDefault(-1),
            fundaId = if (p.isAI) Rivales.fundaDe(p.name.orEmpty()) else null,
        )
    }

    /**
     * LAS CARTAS QUE PUEDES LANZAR DESDE DONDE ESTAN (DECISIONES 32): cementerio, exilio,
     * mando, biblioteca o banda.
     *
     * **Lo contesta el motor entero, sin una sola deduccion nuestra.**
     * `ZoneType.Flashback` es una zona de mentira que Forge calcula en
     * `Player.getCardsActivatableInExternalZones` y publica en
     * `PlayerView.getFlashback()`.  Ahi caen Gravecrawler, el flashback, la
     * evasion, alterar, perturbar, empezar de nuevo, la aventura exiliada, lo
     * presagiado... y **todo lo que Card-Forge anyada despues**.  Enumerar aqui
     * esa lista seria firmar que se queda corta en la proxima actualizacion.
     *
     * Sin esto, la carta se ve en el visor de la zona y no hay forma de
     * jugarla: el motor no pide nada ni marca nada, simplemente espera un toque
     * sobre ella igual que sobre una de la mano
     * (`InputPassPriority.onCardSelected` llama a `getAllPossibleAbilities`,
     * que ya sabe de esas zonas).
     *
     * Se calcula UNA vez por retrato y se guarda aqui: `retratar` se llama por
     * cada carta de la mesa, y recorrer la lista por cada una seria cuadratico.
     */
    private var idsJugablesFuera: Set<Int> = emptySet()

    /**
     * Y en que zonas estan, **de cada jugador**, para que el contador de esa
     * zona lo diga.
     *
     * Por jugador y no en un monton comun porque en un puzzle de los que se
     * juegan por los dos lados (`HumanControl`) los dos asientos son locales:
     * con una sola lista, el contador de la biblioteca del rival se encendia
     * porque el Bolas's Citadel lo tenias TU.
     */
    private var zonasJugablesFuera: Map<Int, Set<String>> = emptyMap()

    /** SOLO desde el hilo del motor, al principio de cada retrato. */
    /** Lo que se llevo esta carta y lo que vuelve cuando se vaya, si sigue en el exilio (decision 572). */
    // Solo lo ENLAZADO (decision 585): lo que vuelve, y lo exiliado con ella si
    // su texto lo vuelve a usar; no el cementerio que exilio Bojuka Bog.
    // `LinkedExile`, del jar, el mismo del escritorio.
    private fun exiliadasPor(c: CardView): List<CardView> = runCatching {
        forge.neo.card.LinkedExile.of(c)
    }.getOrDefault(emptyList())

    /**
     * Ver `PlayerSnapshot.cartasDeFuera`: primero el cementerio, luego el
     * exilio y al final la primera de una biblioteca que te dejen jugar: la
     * de un rival (decision 634; Discord, 06-11-2026, con Xanathar, Guild
     * Kingpin: *"the card doesn't show in any place"*) y desde la 1.0.59 la
     * tuya (decision 696; Discord, 18-11-2026: *"it shows there cards that
     * are revealed from the opponent's library but not the cards that are
     * revealed to (and most important, playable by) me"*).  La tuya ya salia
     * encima de tu mazo, pero el mazo esta en la mesa y lo que se puede lanzar
     * se busca en la mano.  Solo la que el motor da por lanzable: la
     * biblioteca sigue oculta (decision 24).
     */
    private fun cartasDeFueraDe(p: PlayerView, combate: CombatView?): List<CardOnTable> = runCatching {
        val zonas = listOf(forge.game.zone.ZoneType.Graveyard, forge.game.zone.ZoneType.Exile,
            forge.game.zone.ZoneType.Library)
        // La lista del motor (puede ser de otro: un exilio del rival que te
        // deja jugarla) y tus zonas, por lo que esa lista se deja.
        val vistas = LinkedHashMap<Int, CardView>()
        for (c in p.flashback.orEmpty()) {
            if (c == null || c.zone !in zonas) continue
            vistas.putIfAbsent(c.id, c)
        }
        for (z in zonas) {
            if (z == forge.game.zone.ZoneType.Library) continue
            for (c in p.getCards(z).orEmpty()) {
            if (c != null && c.id in idsJugablesFuera) vistas.putIfAbsent(c.id, c)
            }
        }
        zonas.flatMap { zona ->
            vistas.values.filter { it.zone == zona && it.id in idsJugablesFuera }.map { retratar(it, combate) }
        }
    }.getOrDefault(emptyList())

    private fun releerJugablesFuera() {
        if (!hasLocalPlayers()) {
            idsJugablesFuera = emptySet()
            zonasJugablesFuera = emptyMap()
            return
        }
        val ids = HashSet<Int>()
        val zonas = HashMap<Int, MutableSet<String>>()
        val sinMana = HashSet<Int>()
        // CON QUE PAGARLA (decision 608; Discord, 01-11-2026: *"flashback cards
        // are always highlighted, even when you don't have the mana
        // available"*).  La lista del motor dice "desde aqui se puede lanzar",
        // sin mirar el mana.  Con la prioridad, lo dice lo resaltado del motor
        // (`isActionable`, que ya mira el mana y recorre esta misma zona) y lo
        // que se paga girando (`idsPorGirar`); lo demas se queda como se vio
        // la ultima vez.  Tocarla sigue dejando intentarlo: solo deja de brillar.
        //
        // ⚠️ NUNCA PREGUNTARLE AL MOTOR DESDE AQUI (decision 617): esto corre en
        // el reloj de `MatchHub`, no en el hilo de la partida.  Hasta la 1.0.43
        // se llamaba a `getAllPossibleAbilities`, que acaba en
        // `checkStaticAbilities` y reescribe el mapa de estaticas; si justo
        // entonces la partida seguia (acabas de lanzar algo), los dos hilos se
        // cruzaban: `ConcurrentModificationException` en
        // `StaticEffects.clearStaticEffects` y la partida muerta (Discord,
        // 03-11-2026, con Feed the Swarm).
        val enPrioridad = runCatching {
            (gameController as? forge.player.PlayerControllerHuman)?.inputQueue?.input is
                forge.gamemodes.match.input.InputPassPriority
        }.getOrDefault(false)
        runCatching {
            for (p in gameView?.players.orEmpty()) {
                if (!esMio(p)) continue
                for (c in p.flashback.orEmpty()) {
                    if (c == null) continue
                    // Las tierras que el motor da por jugables sin permiso
                    // (Grenzo, Crooked Jailer, con las del cementerio rival;
                    // Discord, 08-11-2026): ni se cuentan.  Ver
                    // `forge.neo.match.PhantomLandPlay`, que tambien las quita
                    // del toque y de lo resaltado.
                    if (tierraSinPermiso(c, p)) continue
                    ids.add(c.id)
                    val paga = if (enPrioridad) {
                        (runCatching { isActionable(c) }.getOrDefault(true) || c.id in idsPorGirar)
                            .also { idsConManaVisto[c.id] = it }
                    } else {
                        idsConManaVisto[c.id] ?: true
                    }
                    if (!paga) {
                        sinMana.add(c.id)
                        continue
                    }
                    // En la zona de SU DUENYO (decision 260): con Sen
                    // Triplets lo que puedes lanzar esta en la mano del rival, y
                    // es su monton el que tiene que encenderse, no el tuyo.
                    val duenyo = runCatching { c.owner?.id ?: c.controller?.id }.getOrNull() ?: p.id
                    c.zone?.name?.let {
                        zonas.getOrPut(duenyo) { HashSet() }.add(it)
                    }
                }
                // Y lo que esa lista del motor se deja - lo planeado y el caos:
                // ver [olvidadasPorElMotor].
                for ((id, zona) in olvidadasPorElMotor(p)) {
                    // La aventura del cementerio (Hildibrand, decision 894) solo
                    // brilla si se puede lanzar ya: lo dice `idsPorGirar`.
                    if (ids.add(id) && enPrioridad && id !in idsPorGirar) sinMana.add(id)
                    zonas.getOrPut(p.id) { HashSet() }.add(zona.name)
                }
            }
        }
        idsJugablesFuera = ids
        idsFueraSinMana = sinMana
        zonasJugablesFuera = zonas
    }

    /** Una tierra de fuera que solo sale jugable por un permiso que no deja jugarla desde ahi. */
    private fun tierraSinPermiso(c: CardView, p: PlayerView): Boolean = runCatching {
        val game = gameView?.game ?: return@runCatching false
        forge.neo.match.PhantomLandPlay.phantom(game.findById(c.id), game.getPlayer(p))
    }.getOrDefault(false)

    /** Lo de [idsJugablesFuera] que ahora no se puede pagar: no brilla (decision 608). */
    private var idsFueraSinMana: Set<Int> = emptySet()

    /** Lo ultimo que se vio de cada una, para fuera de la prioridad. */
    private val idsConManaVisto = HashMap<Int, Boolean>()


    /**
     * Lo que el motor sabe LANZAR desde fuera de la mano pero no publica en
     * `getFlashback()`: **lo planeado** (Plot, en el exilio) y **el caos**
     * (Mayhem, en el cementerio).  `PlayerZone.OwnCardsActivationFilter`
     * conoce flashback, escape, el presagio, la aventura... y se deja esos dos,
     * asi que la carta se veia y no habia forma de jugarla (itch.io, 27 y
     * 28-09-2026, en el PC).
     *
     * Las condiciones NO se copian: son `forge.neo.match.OutsideCasts`, del
     * escritorio, que llega por el jar (regla 2.2) y que vigilan `plotcheck` y
     * `mayhemcheck` en su bateria.  Preguntan a la carta del motor - que se
     * descarto o que esta planeada no lo publica el `CardView` - y se puede
     * porque solo LEEN (palabras clave, zona, si llego este turno): ojo, que
     * [releerJugablesFuera] NO corre en el hilo del motor sino en el reloj de
     * `MatchHub` (decision 617).  En red el
     * invitado no tiene `Game`: ahi no se marca.  Decision 167.
     */
    private fun olvidadasPorElMotor(p: PlayerView): List<Pair<Int, ZoneType>> = runCatching {
        val jugador = gameView?.game?.getPlayer(p) ?: return@runCatching emptyList()
        forge.neo.match.OutsideCasts.missedBy(jugador).mapNotNull { c ->
            val zona = c.zone?.zoneType ?: return@mapNotNull null
            c.id to zona
        }
    }.getOrDefault(emptyList())

    /**
     * @param ligero de un rival que no se esta viendo solo hace falta su
     *   pestanya.  Ver [PlayerSnapshot.ligero].
     */
    private fun retratar(
        p: PlayerView,
        combate: CombatView?,
        comandantesDeLaMesa: List<CardView> = emptyList(),
        ligero: Boolean = false,
    ): PlayerSnapshot {
        val comandantes = p.commanders.orEmpty()
        var colores = 0
        for (c in comandantes) {
            colores = colores or (c.currentState?.colors?.color?.toInt() ?: 0)
        }
        return PlayerSnapshot(
            id = p.id,
            nombre = p.name.orEmpty(),
            vida = if (esHorda(p)) p.getZoneSize(forge.game.zone.ZoneType.Library) else p.life,
            esIA = p.isAI,
            haPerdido = p.hasLost,
            // El veneno se busca recorriendo los contadores en vez de
            // pedirlo por su tipo: CounterType no tiene un  get(CounterEnumType)
            // publico, y el  is()  del propio tipo es lo que usa el escritorio
            // (PlayerBar) para lo mismo.
            veneno = p.counters?.entrySet()
                ?.firstOrNull { it.element.`is`(forge.game.card.CounterEnumType.POISON) }
                ?.count ?: 0,
            mano = p.getZoneSize(ZoneType.Hand),
            // La mano del rival que el motor te deja ver (decision 260).  Es
            // `RevealedHand` del escritorio.
            manoVisible = if (esMio(p)) 0 else runCatching {
                forge.neo.match.RevealedHand.visible(p) { c -> mayView(c) }
            }.getOrDefault(0),
            biblioteca = if (esMio(p)) {
                anotarBiblioteca(p)
                tamanyoBibliotecaQueSeEnsenya(p)
            } else p.getZoneSize(ZoneType.Library),
            cementerio = p.getZoneSize(ZoneType.Graveyard),
            exilio = p.getZoneSize(ZoneType.Exile),
            banquillo = if (esMio(p)) forge.neo.match.OwnSideboard.count(p) { c -> mayView(c) } else 0,
            // LA DE ARRIBA DE LA BIBLIOTECA, solo si el motor te deja mirarla
            // (Bolas's Citadel, Future Sight...).  Igual que el PC
            // (`TableBinder.topOfLibrary` + `mayView`): la primera de la lista
            // es la de arriba, y quien decide si se ve es `mayView`, no
            // nosotros.  Cementerio y exilio ya NO destapan la suya: van boca
            // abajo como en el PC y se miran tocando el monton.
            // Sin parpadeo (decision 764, `TopCardHold` del jar): el motor la
            // tapa y la destapa en cada repaso de sus estaticas, y un retrato
            // que caia en medio la sacaba boca abajo.
            cimaBiblioteca = if (ligero || !esMio(p)) null else runCatching {
                val arriba = bibliotecaQueSeEnsenya(p)?.firstOrNull()
                val ve = arriba != null && mayView(arriba)
                if (arriba != null && cimaFija.show(arriba.id, ve, System.currentTimeMillis())) {
                    if (cimaFija.held()) volverAMirarLaCima()
                    retratar(arriba, combate, p)
                } else {
                    if (arriba == null) cimaFija.show(-1, false, 0L)
                    null
                }
            }.getOrNull(),
            funda = runCatching { p.sleeveIndex }.getOrDefault(-1),
            fundaId = if (p.isAI) Rivales.fundaDe(p.name.orEmpty()) else null,
            // La cara que le elegiste a ese rival (decision 197); solo las IAs
            // que sento `Rivales`, nunca un jugador de verdad en red.  Y la tuya,
            // la de Personalizar (decision 303).
            cara = if (p.isAI) Rivales.caraDe(p.name.orEmpty())
            else if (esMio(p)) forge.neo.android.ui.Personalizacion.miCara().ifEmpty { null }
            else null,
            enJuego = p.getZoneSize(ZoneType.Battlefield),
            colores = colores,
            // LO QUE LE PASA AL JUGADOR, no a sus cartas.  Lo publica el motor
            // y lo leen las dos interfaces oficiales; aqui no se leia, y la
            // carta que da el efecto puede estar en la mesa del rival, ser un
            // emblema, o haberse ido ya.
            palabras = runCatching {
                p.keywords?.mapNotNull { it?.toString()?.trim() }
                    ?.filter { it.isNotBlank() }
                    ?.distinct()
                    .orEmpty()
            }.getOrDefault(emptyList()),
            // Los comandantes ESTEN DONDE ESTEN, con su impuesto: es lo que
            // contesta "donde esta el mio y cuanto cuesta volver a sacarlo",
            // que en Commander se pregunta cada turno.
            // Los comandantes SIEMPRE, aunque el retrato sea ligero: son una o
            // dos cartas y de ellos sale la identidad de color, que es lo que
            // tinye la pestanya.
            //
            // Y **por su copia viva**, no por la que trae `getCommanders()`.
            // Ver [vivo]: aquella se queda pegada a la zona en la que estaba.
            comandantes = comandantes.map { retratar(vivo(p, it), combate, p) },
            ligero = ligero,
            // Se cuenta sobre los CardView, no sobre `campo`: el retrato ligero
            // no lo trae (decision 836).  Solo se lee la vista.
            criaturasSinGirar = runCatching {
                p.battlefield.orEmpty().count { c ->
                    !c.isTapped && !c.isPhasedOut && c.currentState?.type?.isCreature == true
                }
            }.getOrDefault(0),
            // Se pregunta sobre los `CardView` y no sobre el retrato: el de un
            // rival que no se esta viendo NO trae su campo, que es justo donde
            // estaria la carta que hay que encontrar.
            tieneElegible = runCatching { isSelecting }.getOrDefault(false) && tieneElegible(p),
            // Y la zona de mando de verdad, que ademas de los comandantes que
            // esten dentro trae emblemas y efectos sueltos - estado de la
            // partida que si no se pinta aqui no se ve en ningun sitio.
            mando = if (ligero) emptyList() else p.command.orEmpty().map { retratar(it, combate, p) },
            // A 21 de un mismo comandante se pierde.  Se guarda el mayor
            // porque es el unico numero que decide algo; la suma no significa
            // nada en esta regla.
            danoComandante = comandantesDeLaMesa
                .maxOfOrNull { runCatching { p.getCommanderDamage(it) }.getOrDefault(0) } ?: 0,
            // EL CAMPO, SIN LO QUE VIAJA PEGADO A OTRA CARTA.
            //
            // Un equipo o un aura no ocupa hueco propio: se pinta debajo de su
            // anfitriona (ver [CardOnTable.enganchadas]).  Si su anfitriona no
            // esta en la mesa, se queda con su sitio en vez de desaparecer.
            campo = if (ligero) emptyList() else p.battlefield.orEmpty()
                .filterNot { c ->
                    val anfitriona = runCatching { c.attachedTo }.getOrNull()
                    anfitriona != null && anfitriona.id in idsEnLaMesa
                }
                .map { retratar(it, combate) },
            // Solo del asiento propio: de las zonas del rival no se puede
            // lanzar nada, y pintar su contador como si se pudiera seria decir
            // algo que no es.
            zonasConJugable = zonasJugablesFuera[p.id].orEmpty(),
            esLocal = esMio(p),
            tienePrioridad = p.hasPriority,
            // El defensor actual de `InputAttack`.  Lo marca el propio motor
            // con `setHighlighted` cada vez que cambia.
            esDefensorActual = runCatching { isHighlighted(p) }.getOrDefault(false),
            // La mano SOLO del asiento propio.  Y aun asi cada carta pasa por
            // mayView(): jugando a ciegas (efectos que te tapan la mano) el
            // motor puede decir que no, y quien decide eso es el, no nosotros.
            cartasEnMano = if (esMio(p)) {
                // Ordenada por coste y color si esta el ajuste: el mismo orden
                // que el escritorio (decision 171).
                val mano = p.hand.orEmpty().toList()
                (if (forge.neo.android.ui.Ajustes.leerBool(forge.neo.NeoSettings.ORDER_HAND, false))
                    forge.neo.card.HandOrder.sorted(mano) else mano)
                    .map { retratar(it, combate) }
            } else {
                emptyList()
            },
            // LO QUE SE PUEDE LANZAR DESDE FUERA, AL FINAL DE LA MANO (decision
            // 571, Discord, del Forge de movil: *"cards in the exile zone or
            // graveyard that can potentially be cast ... a faded informational
            // copy displayed in the hand area"*).  Lo mismo que enciende sus
            // montones ([idsJugablesFuera]), solo del cementerio y el exilio: el
            // mando ya se ve y la primera de la biblioteca sale en el mazo.
            cartasDeFuera = if (esMio(p) &&
                forge.neo.android.ui.Ajustes.leerBool(forge.neo.NeoSettings.HAND_OUTSIDE, true)
            ) {
                cartasDeFueraDe(p, combate)
            } else {
                emptyList()
            },
            mana = manaDe(p),
            // Para el detalle de la chapa (decision 461): lo que escribe el
            // motor, y la tormenta del jar (SpellsThisTurn, la del escritorio).
            detalles = if (esHorda(p)) {
                forge.neo.match.PlayerDetails.of(p, p.getZoneSize(forge.game.zone.ZoneType.Library))
            } else {
                forge.neo.match.PlayerDetails.of(p)
            },
            hechizos = hechizosDe(p).mine(),
            hechizosTodos = hechizosDe(p).all(),
            // El monarca y la iniciativa DELANTE: la chapa solo pinta los tres
            // primeros, y "quien es el monarca" es lo que se busca de un vistazo.
            // Y detras, las maldiciones que le encantan y las batallas que
            // protege: estan en la mesa de quien las controla (decision 213).
            contadores = titulosDe(p) + enlazadosDe(p) + contadoresDe(p) + robadasDe(p),
            // Quien te esta jugando el turno.  El motor lo publica y se estaba
            // tirando: sin cartel, lo que se ve es una partida que se mueve
            // sola.
            // ⚠️ Y SOLO SI ES OTRO (decision 696): el motor publica el que
            // controla el turno aunque seas tu mismo, y la chapa decia "played
            // by Pally" en la de Pally.  El escritorio ya lo filtraba
            // (TableBinder.controllerOf).
            controladoPor = runCatching {
                p.mindSlaveMaster?.takeIf { it.id != p.id }?.name.orEmpty()
            }.getOrDefault(""),
        )
    }

    /**
     * LA RESERVA DE MANA FLOTANTE, en orden WUBRG e incoloro.
     *
     * ⚠️ OJO CON LA CODIFICACION, que hay DOS y no coinciden.  El motor guarda
     * la reserva con las de `ManaAtom` (`PlayerView.updateMana` recorre
     * `ManaAtom.MANATYPES`), y ahi el incoloro es 1<<5.  En `MagicColor` el
     * incoloro es 0, "la ausencia de color".  Los cinco colores valen lo mismo
     * en las dos, asi que usar la de MagicColor parece funcionar... salvo para
     * el incoloro, que devuelve siempre 0.  El escritorio ya se comio este
     * fallo (ver `TableBinder.setMana`).
     *
     * Lo que sale de aqui son las mascaras de **nuestro** [Mana], que son las de
     * MagicColor: la pantalla no sabe de ManaAtom y no tiene por que.
     */
    /** Los hechizos de este turno (decision 461); UNKNOWN fuera de una partida local. */
    private fun hechizosDe(p: PlayerView): forge.neo.match.SpellsThisTurn.Count =
        runCatching { forge.neo.match.SpellsThisTurn.of(this, p) }
            .getOrDefault(forge.neo.match.SpellsThisTurn.UNKNOWN)

    private fun manaDe(p: PlayerView): List<ManaFlotante> {
        val fuera = ArrayList<ManaFlotante>(6)
        val pares = listOf(
            forge.card.mana.ManaAtom.WHITE to MagicColor.WHITE.toInt(),
            forge.card.mana.ManaAtom.BLUE to MagicColor.BLUE.toInt(),
            forge.card.mana.ManaAtom.BLACK to MagicColor.BLACK.toInt(),
            forge.card.mana.ManaAtom.RED to MagicColor.RED.toInt(),
            forge.card.mana.ManaAtom.GREEN to MagicColor.GREEN.toInt(),
            forge.card.mana.ManaAtom.COLORLESS to 0,
        )
        for ((atomo, mascara) in pares) {
            val n = runCatching { p.getMana(atomo.toByte()) }.getOrDefault(0)
            if (n > 0) fuera += ManaFlotante(mascara, n)
        }
        if (fuera.isEmpty()) return fuera
        // EL MANA QUE SOLO VALE PARA ALGO (decision 782; GitHub, 09-12-2026:
        // Shang-Chi, Karolina Dean).  La lectura es la del escritorio, del jar:
        // una copia de la reserva y nada que tome una SpellAbility.  Vacio en
        // red y en las repeticiones, donde no hay partida que leer.
        val restringido = runCatching { forge.neo.match.RestrictedMana.of(this, p) }.getOrNull()
        if (restringido.isNullOrEmpty()) return fuera
        return fuera.map { m ->
            val atomo = pares.first { it.second == m.mascara }.first.toByte()
            val ayuda = runCatching {
                forge.neo.match.RestrictedMana.describe(restringido, atomo, m.cuantos)
            }.getOrDefault("")
            if (ayuda.isEmpty()) m else m.copy(
                restringido = forge.neo.match.RestrictedMana.restricted(restringido, atomo, m.cuantos),
                ayuda = ayuda,
            )
        }
    }

    /**
     * Los contadores del JUGADOR: energia, experiencia, radiacion, entradas...
     *
     * Se pintan los que tiene, ni uno mas.  El veneno se deja fuera porque va
     * por su cuenta en la barra, con su propio aviso: es el unico de estos que
     * hace perder la partida.
     *
     * ⚠️ **El nombre se coge abreviado, y no es un capricho de sitio.**  Es el
     * mismo que el motor usa en las pastillas de carta
     * (`getCounterOnCardDisplayName`: `ENRGY`, `EXP`, `RAD`, `TICKET`), asi
     * que la energia se lee igual venga del jugador o de un permanente.  Con
     * `getName()` salia *"3 Experience"*, que en la chapa del jugador - 138 dp
     * contando la vida - no cabe, y lo que no cabe **Compose lo recorta sin
     * decir nada**.
     */
    /**
     * EL MONARCA Y LA INICIATIVA, como una pastilla dorada mas.
     *
     * El motor los publica como una carta de efecto en la zona de mando del
     * que lo es, y del rival la zona de mando no se ve: si el monarca era el
     * rival, no habia forma de saberlo (reportado en el PC el 25-09-2026). El
     * texto, ya traducido, lo da `forge.neo.match.PlayerTitles` del jar del
     * escritorio (regla 2.2): aqui no se decide nada.
     */
    private fun titulosDe(p: PlayerView): List<Contador> = runCatching {
        forge.neo.match.PlayerTitles.of(p).map { Contador(it, 0xD9B44A, destacado = true) }
    }.getOrDefault(emptyList())

    /**
     * LO QUE VA CON ESTE JUGADOR DESDE LA MESA DE OTRO (decision 213): las
     * maldiciones que le encantan (morado) y las batallas que protege (rojo).
     * Pedido en Discord: *"there's no way to actually tell who is actually
     * cursed without simply remembering or checking the log"*.  Quien es quien
     * lo dice el escritorio (`forge.neo.match.AttachedToPlayer`, por el jar).
     */
    private fun enlazadosDe(p: PlayerView): List<Contador> = runCatching {
        val gv = gameView
        forge.neo.match.AttachedToPlayer.enchanting(gv, p).map {
            Contador(forge.neo.match.AttachedToPlayer.nameOf(it), 0xA77BD6, destacado = true)
        } + forge.neo.match.AttachedToPlayer.protecting(gv, p).map {
            Contador(forge.neo.match.AttachedToPlayer.nameOf(it), 0xD06A5A, destacado = true)
        }
    }.getOrDefault(emptyList())

    /**
     * CUANTAS HA ROBADO ESTE TURNO, si son mas de una (decision 365; Discord,
     * 14-10-2026, con Orcish Bowmasters: cada disparo pide su objetivo al
     * ponerse en la pila, de uno en uno, y mientras eliges el primero los demas
     * no se ven; lo que si se sabe es lo que ha robado).  Con una - la del paso
     * de robar - no sale.  Como el escritorio (`PlayerBar.setDrawnThisTurn`).
     */
    private fun robadasDe(p: PlayerView): List<Contador> = runCatching {
        val n = p.numDrawnThisTurn
        if (n > 1) listOf(Contador(n.toString() + " " + tr("robadas"), 0x8D9AAB, destacado = true)) else emptyList()
    }.getOrDefault(emptyList())

    private fun contadoresDe(p: PlayerView): List<Contador> = runCatching {
        p.counters?.entrySet().orEmpty()
            .filterNot { it.element.`is`(forge.game.card.CounterEnumType.POISON) }
            .filter { it.count > 0 }
            .map {
                Contador(
                    it.count.toString() + " " + it.element.counterOnCardDisplayName,
                    colorDe(it.element),
                    destacado = true,
                )
            }
    }.getOrDefault(emptyList())

    /**
     * LA COPIA VIVA DE UNA CARTA, buscada por las zonas del jugador.
     *
     * ⚠️ **Esto arregla un rotulo que mentia**, y encontrado jugando: despues
     * de lanzar tu comandante, la zona de mando se quedaba diciendo *"EN LA
     * PILA"* para siempre, con el comandante ya en el campo delante.  Pasaba
     * con los cuatro jugadores a la vez, asi que no era una carta rara.
     *
     * El motivo: `PlayerView.getCommanders()` publica los `CardView` de tus
     * comandantes, pero **cuando un hechizo resuelve, Forge crea un objeto
     * nuevo** (regla de "nuevo objeto" al cambiar de zona).  El que queda en
     * esa lista es el de la pila, y su `getZone()` no vuelve a cambiar nunca.
     *
     * Asi que en vez de creerle la zona se busca la carta **en las zonas de
     * verdad**, primero por id y despues por nombre - el id es lo fiable
     * mientras el objeto sea el mismo, y el nombre es lo que sobrevive a que
     * no lo sea.  Si no aparece en ninguna, se devuelve la que habia: mejor un
     * rotulo viejo que ninguna carta.
     *
     * El orden de busqueda es el de "donde importa encontrarlo": el mando
     * primero (es de donde se lanza), y el campo despues (es donde esta
     * jugando).
     */
    private fun vivo(p: PlayerView, cv: CardView): CardView = runCatching {
        val nombre = cv.currentState?.name.orEmpty()
        val zonas = listOf(p.command, p.battlefield, p.graveyard, p.exile, p.hand)
        for (zona in zonas) {
            for (c in zona.orEmpty()) {
                if (c != null && c.id == cv.id) return c
            }
        }
        if (nombre.isNotBlank()) {
            for (zona in zonas) {
                for (c in zona.orEmpty()) {
                    if (c != null && c.currentState?.name == nombre) return c
                }
            }
        }
        cv
    }.getOrDefault(cv)

    /**
     * @param duenyo solo para los comandantes, y solo para una cosa: el
     *   impuesto lo lleva la cuenta el JUGADOR (`getCommanderCast`), no la
     *   carta, asi que sin el no se puede saber.
     */
    /**
     * @param profundidad corta la recursion de lo enganchado.  Un aura sobre un
     *   equipo sobre una criatura existe (raro, pero existe), y un ciclo de
     *   `attachedTo` por un fallo del motor colgaria la interfaz entera sin
     *   dejar rastro.  Dos niveles cubren todo lo que se juega.
     */
    private fun retratar(
        c: CardView,
        combate: CombatView?,
        duenyo: PlayerView? = null,
        profundidad: Int = 0,
    ): CardOnTable {
        val st = c.currentState
        // Boca abajo es boca abajo TAMBIEN para nosotros si no podemos verla.
        // mayView() es del propio AbstractGuiGame y ya sabe si somos
        // espectadores (que lo ven todo) o un jugador (que no).
        val visible = mayView(c)
        val tipo = st?.type
        val esCriatura = tipo?.isCreature == true

        // La unica forma de volver del retrato a la carta del motor cuando el
        // jugador la toque.  Ver [cartasPorId].
        cartasPorId[c.id] = c

        // UNA CARTA BOCA ABAJO FUERA DE LA MESA QUE PUEDES MIRAR (lo que exilia
        // Gonti, Night Minister: "puedes jugarla mientras siga exiliada") se
        // ensenya por su cara: el dorso no tiene arte y salia como una carta
        // en blanco (Discord, 14-10-2026; el escritorio, `CardNode.shownState`).
        // En la mesa no: un morfo es un 2/2 sin nombre aunque sepas lo que es.
        // Quien puede mirarla lo dice el motor: `mayFlip`, que ya sabe de hot
        // seat.
        val cara = if (visible && c.isFaceDown && c.zone != ZoneType.Battlefield &&
            runCatching { mayFlip(c) }.getOrDefault(false)
        ) {
            runCatching { c.alternateState }.getOrNull()?.takeIf { !it.imageKey.isNullOrEmpty() }
        } else null

        return CardOnTable(
            id = c.id,
            carta = if (visible) breve(c, cara) else CardBrief(nombre = "", tipo = ""),
            girada = c.isTapped,
            enfermo = c.isSick,
            atacando = combate?.isAttacking(c) == true,
            // TAMBIEN los que se estan declarando (decision 185): mientras eliges,
            // el motor los pone solo en "planned" y isBlocking es falso.  Sin
            // esto la ficha asignada seguia en su pila y el siguiente toque la
            // quitaba del bloqueo (11 Goblins, no habia forma de bloquear con dos).
            bloqueando = combate?.isBlocking(c) == true ||
                combate?.attackers?.any { a -> combate?.getPlannedBlockers(a)?.contains(c) == true } == true,
            dano = c.damage,
            bocaAbajo = !visible || (c.isFaceDown && cara == null),
            comandante = c.isCommander,
            ficha = c.isToken,
            provocada = c.zone == ZoneType.Battlefield &&
                runCatching { forge.neo.card.AffectedBy.isGoaded(c.id) }.getOrDefault(false),
            fuerza = st?.power ?: 0,
            resistencia = st?.toughness ?: 0,
            fuerzaImpresa = if (esCriatura && visible && !c.isFaceDown) impresas(st)?.get(0) else null,
            resistenciaImpresa = if (esCriatura && visible && !c.isFaceDown) impresas(st)?.get(1) else null,
            esCriatura = esCriatura,
            esTierra = tipo?.isLand == true,
            ordenTierra = if (tipo?.isLand == true && visible) {
                runCatching { forge.neo.card.LandOrder.keyOf(c) }.getOrDefault("")
            } else "",
            // Decision 762: las tierras por el mana que dan, con el ajuste.
            // Las mismas excepciones que el escritorio (BattlefieldPane.landsByMana).
            pilaPorMana = if (tierrasPorMana && tipo?.isLand == true && visible && !c.isToken &&
                !c.isFaceDown && !c.isCommander && !c.isCloned &&
                runCatching { !c.isPhasedOut }.getOrDefault(false)
            ) {
                runCatching { forge.neo.card.LandOrder.manaStackKey(c) }.getOrNull()
            } else null,
            fueraDeFase = runCatching { c.isPhasedOut }.getOrDefault(false),
            // Lo que lleva encima: equipos, auras, fortificaciones.  Solo un
            // nivel hacia abajo (ver `profundidad`), y solo de las que estan en
            // la mesa: un aura que ya se fue al cementerio no se pinta pegada a
            // nada.
            enganchadas = if (profundidad >= 2) {
                emptyList()
            } else {
                runCatching { c.attachedCards.orEmpty() }.getOrDefault(emptyList())
                    .filterNotNull()
                    .map { retratar(it, combate, null, profundidad + 1) } +
                    // Y LO QUE TIENE EXILIADO (decision 572, Discord, del Forge
                    // de movil): Banishing Light, Oblivion Ring... asomando
                    // igual, desvaido ([Enganchada] lo mira por la zona).  Solo
                    // desde la mesa y solo lo que sigue en el exilio.
                    if (profundidad == 0 && c.zone == ZoneType.Battlefield &&
                        forge.neo.android.ui.Ajustes.leerBool(forge.neo.NeoSettings.LINKED_EXILE, true)
                    ) {
                        exiliadasPor(c).map { retratar(it, combate, null, profundidad + 1) }
                    } else {
                        emptyList()
                    }
            },
            mutadas = if (profundidad > 0) emptyList() else {
                runCatching { forge.neo.card.MutatePile.under(c) }.getOrDefault(emptyList())
                    .map { retratar(it, combate, null, 2) }
            },
            contadores = contadoresDe(c),
            // SOLO DE LAS CRIATURAS, y no por ahorrar: en una tierra o en un
            // encantamiento no hay ninguna decision de combate que tomar, y
            // llenar la mesa de simbolos que no significan nada es justo lo que
            // la seccion 7.1 manda no hacer.  De paso, esto acota el trabajo a
            // las cartas donde importa en vez de a las sesenta del campo.
            combate = if (!esCriatura || !visible) {
                emptyList()
            } else {
                runCatching { forge.neo.card.CardKeywords.combat(c).orEmpty() }
                    .getOrDefault(emptyList())
            },
            iconosCombate = if (!esCriatura || !visible) {
                emptyMap()
            } else {
                runCatching { forge.neo.card.CardKeywords.combatIcons(c).orEmpty() }
                    .getOrDefault(emptyMap())
            },
            // Lo que el motor publica de una carta y no se pintaba en ningun
            // sitio.  Todo esto sale en la ampliacion, que es donde hay sitio.
            seLlevoExiliado = runCatching {
                c.untilLeavesBattlefield.orEmpty().mapNotNull { it?.currentState?.name }
            }.getOrDefault(emptyList()),
            atadas = runCatching {
                (c.exiledCards.orEmpty() + c.untilLeavesBattlefield.orEmpty() +
                    c.imprintedCards.orEmpty() + c.encodedCards.orEmpty())
                    .mapNotNull { it?.id }.toSortedSet().joinToString(",")
            }.getOrDefault(""),
            // ⚠️ `getExiledWith` se mira desde el EXILIO, asi que no puede
            // colgarse de una condicion que exija estar en el campo: ahi no se
            // veria nunca.  Es la trampa que el escritorio dejo escrita.
            exiliadaPor = runCatching {
                c.exiledWith?.currentState?.name.orEmpty()
            }.getOrDefault(""),
            emparejadaCon = runCatching {
                c.pairedWith?.currentState?.name.orEmpty()
            }.getOrDefault(""),
            copiaDe = runCatching {
                c.cloneOrigin?.currentState?.name.orEmpty()
            }.getOrDefault(""),
            // LOS MARCADORES.  El motor los compone el solo y los publica en
            // una lista de textos; aqui solo se traducen los prefijos que
            // manda crudos ("CL:" nivel de Clase, "RL:" nivel del Anillo,
            // "In Room:" y su habitacion en el elemento siguiente).
            marcadores = runCatching { marcadoresDe(c) }.getOrDefault(emptyList()),
            // Lo elegido (decision 335): la etiqueta va con los marcadores; las
            // lineas con rotulo, a la carta ampliada.
            elegido = runCatching { forge.neo.card.ChosenValues.badge(c) }.getOrNull().orEmpty(),
            elegidoLineas = runCatching { elegidoDe(c) }.getOrDefault(emptyList()),
            // El emparejamiento del combate, carta a carta.  Lo contesta
            // `CombatView` entero: bandas de ataque, bloqueos multiples y
            // defensores que no son jugadores.  Nosotros no deducimos nada.
            bloqueadaPor = if (combate?.isAttacking(c) == true) {
                runCatching { combate.getBlockers(c)?.count() ?: 0 }.getOrDefault(0)
            } else {
                0
            },
            yaBloqueada = combate?.isAttacking(c) == true && c.id in bloqueadasEsteCombate,
            ataca = if (combate?.isAttacking(c) == true) {
                runCatching { nombreDe(combate.getDefender(c)) }.getOrDefault("")
            } else {
                ""
            },
            bloqueaA = if (combate?.isBlocking(c) == true) {
                runCatching {
                    combate.attackers?.toList().orEmpty()
                        .firstOrNull { a ->
                            combate.getBlockers(a)?.toList().orEmpty().any { it?.id == c.id }
                        }
                        ?.let { nombreDeCarta(it) }
                        .orEmpty()
                }.getOrDefault("")
            } else {
                ""
            },
            seleccionable = runCatching { isSelectable(c) || vaAlFondo(c) }.getOrDefault(false),
            // LO QUE YA SE HA ELEGIDO.  `setHighlighted` es como el motor lleva
            // la cuenta de lo que llevas picado en una eleccion de varias, y es
            // lo mismo que lee el escritorio.
            //
            // ⚠️ **Sin la guardia de `isSelecting`**, y no es un descuido: de
            // todos los inputs del motor **solo `InputSelectEntitiesFromList` e
            // `InputSelectTargets` publican `setSelectables`**, asi que
            // `isSelecting()` es false mientras convocas
            // (`InputSelectCardsForConvokeOrImprovise`) o quitas contadores
            // para pagar - y ahi el motor SI marca lo elegido.  Con la guardia,
            // esas elecciones no se veian, y ademas dos fichas gemelas se
            // quedaban apiladas (ver `claveDePila`), o sea que la segunda no
            // habia forma de tocarla.
            //
            // Lo que se deja fuera es el combate: ahi `setHighlighted` dice
            // otra cosa - el atacante sobre el que estas repartiendo bloqueos -
            // y esa carta ya lleva su marco rojo y su flecha.
            apuntada = c.id in idsApuntadas,
            elegida = runCatching {
                // DESPUES DE DECLARAR, UNA ATACANTE TAMBIEN SE ELIGE (decision
                // 834, Discord 20-12-2026: *"the yellow box around the selected
                // cards seems to not appear sometimes on cards that are tapped"*).
                // Se dejaba fuera todo lo que atacaba o bloqueaba, en cualquier
                // momento del combate: en el paso de danyo, exiliar tus
                // atacantes (giradas) las elegia sin marco.
                isHighlighted(c) && !(declarandoCombate &&
                    (combate?.isAttacking(c) == true || combate?.isBlocking(c) == true))
            }.getOrDefault(false),
            // Y lo que `elegida` deja fuera: el atacante sobre el que estas
            // repartiendo bloqueos (decision 728).  Lo mismo que el escritorio
            // pinta con `:highlighted`.
            atacanteActual = runCatching {
                combate?.isAttacking(c) == true && isHighlighted(c) &&
                    gameView?.phase == PhaseType.COMBAT_DECLARE_BLOCKERS
            }.getOrDefault(false),
            // Las parejas del bloqueo mientras lo declaras (decision 732): solo
            // si el motor esta preguntando (hay un atacante resaltado, que es
            // lo que hace InputBlock), para que fuera de ahi la mesa no cambie.
            emparejada = runCatching {
                // Los PLANEADOS cuentan (como en `emparejar`): mientras declaras,
                // lo que has puesto todavia no es "bloqueador" para el motor.
                fun suyos(a: CardView): List<CardView> =
                    (combate?.getBlockers(a)?.toList().orEmpty() + combate?.getPlannedBlockers(a)?.toList().orEmpty())
                        .filterNotNull()
                combate != null && gameView?.phase == PhaseType.COMBAT_DECLARE_BLOCKERS &&
                    combate.attackers?.any { isHighlighted(it) } == true &&
                    (if (combate.isAttacking(c)) suyos(c).isNotEmpty()
                    else combate.attackers?.filterNotNull().orEmpty().any { a -> suyos(a).any { it.id == c.id } })
            }.getOrDefault(false),
            // "Podrias jugar esta ahora mismo".  Dos fuentes, y hacen falta las
            // dos: lo que el motor marca en la mano y el campo
            // (`setWeaklySelectable`) y lo que se puede lanzar desde FUERA -
            // cementerio, exilio, mando (ver `releerJugablesFuera`).  Esto
            // ultimo el motor no lo marca: lo publica y hay que ir a buscarlo.
            jugable = runCatching { isActionable(c) }.getOrDefault(false) ||
                (c.id in idsJugablesFuera && c.id !in idsFueraSinMana) || c.id in idsPorGirar,
            porPagar = c.id in idsPorPagar,
            // Una tierra fuera del campo que entraria girada si la juegas ahora
            // (decision 707): la misma cuenta que el escritorio, del jar.  Solo
            // las tierras: lo demas no entra "girado" por si mismo.
            entraGirada = runCatching {
                c.zone != forge.game.zone.ZoneType.Battlefield && c.currentState?.isLand == true &&
                    forge.neo.card.EntersTapped.ofId(c.id)
            }.getOrDefault(false),
            zona = runCatching { c.zone?.name.orEmpty() }.getOrDefault(""),
            // Dos genericos por cada vez que se ha lanzado antes.  Es la regla
            // 903.8, y el motor ya lleva la cuenta.
            impuesto = if (duenyo != null && c.isCommander) {
                // Menos lo que le rebaje una reliquia de Ascenso (decision 859).
                runCatching { forge.neo.ascent.CommanderDiscount.extraCost(duenyo, c) }.getOrDefault(0)
            } else {
                0
            },
        )
    }

    /**
     * LOS CONTADORES DE UNA CARTA, abreviados y con el color que da el motor.
     *
     * El texto se acorta a proposito: en una carta de mesa que mide 90 dp no
     * cabe "3 +1/+1", y el simbolo ya lo dice.  El detalle completo esta en la
     * ampliacion, que es donde hay sitio para leerlo.  Es lo mismo que hace
     * `CardNode.counterText` en el escritorio.
     *
     * **El color no lo elegimos nosotros**: sale de `CounterType.getRed/Green/
     * Blue()`.  Una lista escrita a mano se quedaria corta en la proxima carta
     * rara, y hay contadores de palabra clave y contadores a medida.
     */
    private fun contadoresDe(c: CardView): List<Contador> = runCatching {
        val todos = c.counters ?: return emptyList()
        todos.elementSet()
            .mapNotNull { t ->
                val n = todos.count(t)
                if (n <= 0) return@mapNotNull null
                val lealtad = t.`is`(forge.game.card.CounterEnumType.LOYALTY) ||
                    t.`is`(forge.game.card.CounterEnumType.DEFENSE)
                val texto = when {
                    t.`is`(forge.game.card.CounterEnumType.P1P1) -> "+" + n
                    t.`is`(forge.game.card.CounterEnumType.M1M1) -> "-" + n
                    lealtad -> "" + n
                    // El nivel, "L3" (decision 641; Discord: "1 LEVEL" se comia
                    // media carta).  Como `CardNode.counterText` del escritorio.
                    t.`is`(forge.game.card.CounterEnumType.LEVEL) -> "L" + n
                    else -> "" + n + " " + t.counterOnCardDisplayName
                }
                // La lealtad primero: es el unico contador que ademas es un
                // recurso que se gasta, y el numero que decide si un
                // planeswalker aguanta el turno.
                Triple(if (lealtad) 0 else 1, texto, t to n)
            }
            .sortedBy { it.first }
            .map { (orden, texto, tn) ->
                val (t, n) = tn
                Contador(
                    texto, colorDe(t), destacado = orden == 0,
                    nombre = runCatching { forge.neo.card.CounterHelp.label(t, n) }.getOrDefault(""),
                    ayuda = runCatching { forge.neo.card.CounterHelp.help(t) }.getOrDefault(""),
                )
            }
    }.getOrDefault(emptyList())

    /** El color de un contador, empaquetado en 0xRRGGBB.  Lo pone el motor. */
    private fun colorDe(t: forge.game.card.CounterType): Int =
        (t.red and 0xFF shl 16) or (t.green and 0xFF shl 8) or (t.blue and 0xFF)

    /**
     * CardView -> CardBrief.  La identidad de una carta y nada mas.
     *
     * Esta separado de [retratar] porque lo usan los dos lados del proyecto: la
     * mesa (donde la carta va acompanyada de lo que le esta pasando) y el
     * dialogo de elegir (donde va sola).  Dos conversiones serian dos cartas
     * con distinto aspecto en la misma pantalla, que es exactamente lo que ya
     * evita `DeckLoader.retratarCarta` del otro lado.
     */
    /**
     * LA FUERZA Y RESISTENCIA IMPRESAS, sacadas de la carta en papel.
     *
     * El motor publica la actual y no la impresa, asi que se hace lo mismo que
     * el escritorio (`CardNode.printedPt`): la carta en papel por su clave de
     * imagen, que es el camino que ya se usa para el arte.  No se llama a
     * aquel directamente porque vive en una clase de JavaFX, que aqui no se
     * puede cargar; la cuenta es la misma llamada a Forge.
     *
     * Cacheado por clave: se pide en cada retrato de cada criatura, y el
     * retrato se rehace varias veces por segundo.  Una ficha no tiene carta
     * en papel y se queda sin color, que es lo correcto: no hay con que
     * comparar.
     */
    private fun impresas(st: forge.game.card.CardView.CardStateView?): IntArray? {
        val clave = st?.imageKey
        if (clave.isNullOrEmpty()) return null
        val guardada = IMPRESAS[clave]
        if (guardada != null) return if (guardada.isEmpty()) null else guardada
        val valor = runCatching {
            val pc = forge.util.ImageUtil.getPaperCardFromImageKey(clave)
            val reglas = pc?.rules
            if (reglas?.power != null) intArrayOf(reglas.intPower, reglas.intToughness) else null
        }.getOrNull()
        IMPRESAS[clave] = valor ?: IntArray(0)
        return valor
    }

    /**
     * EL PLANO ACTIVO (decision 264, Planechase): los planos y fenomenos de la
     * zona de mando de cualquiera, que es donde los pone el motor.  Esta en la
     * de quien lo controla - el del turno - y la de un rival no se ve en la
     * mesa: sin esto, en su turno no se sabia en que plano se estaba.
     */
    private fun planosActivos(gv: forge.game.GameView): List<CardBrief> =
        gv.players.orEmpty().flatMap { p ->
            p.getCards(ZoneType.Command).orEmpty().filter { c ->
                val t = c?.currentState?.type
                t != null && (t.isPlane || t.isPhenomenon)
            }.map { breve(it) }
        }

    /** La carta de una linea del registro, o null si esta boca abajo (no se ensenya lo que no se ve). */
    private fun visibleBreve(c: CardView): CardBrief? =
        runCatching { breve(c) }.getOrNull()?.takeIf { it.nombre.isNotBlank() }

    /**
     * El color del marco (decision 574): el de la carta; una tierra incolora,
     * el del mana que produce, que el motor ya publica para el fondo de las
     * tierras (`origProduceMana`).  Las de cualquier color, oro.
     */
    private fun coloresDelMarco(st: CardView.CardStateView?): Int {
        val propios = st?.colors?.color?.toInt() ?: 0
        if (propios != 0 || st?.type?.isLand != true) return propios
        return runCatching {
            if (st.origProduceAnyMana()) MagicColor.ALL_COLORS.toInt()
            else st.origProduceMana()?.color?.toInt() ?: 0
        }.getOrDefault(0)
    }

    private fun breve(c: CardView, cara: CardView.CardStateView? = null): CardBrief {
        val st = cara ?: c.currentState
        val tipo = st?.type
        val esCriatura = tipo?.isCreature == true
        // UNA CARTA BOCA ABAJO: su "otra cara" (`getAlternateState`) es la carta
        // de verdad, y el motor la manda SIN mirar quien pregunta.  Si es tuya
        // (o el motor te deja mirarla) se ensenya al ampliarla, foto incluida,
        // como en el escritorio (`CardZoom.otherFace`); si no, nada, ni el
        // nombre (decision 739, Discord 27-11-2026: un manifestado propio no
        // habia forma de saber que era).  Quien puede mirarla lo dice
        // `mayFlip`, que es `canFaceDownBeShownToAny` y ya sabe de hot seat.
        val bocaAbajo = runCatching { c.isFaceDown }.getOrDefault(false)
        val ocultaBocaAbajo = bocaAbajo && !runCatching { mayFlip(c) }.getOrDefault(false)
        return CardBrief(
            // Nombre y tipo en el idioma del juego, como el texto (decision 438):
            // `CardText`, del escritorio, con el ingles si falta la traduccion.
            nombre = runCatching { forge.neo.card.CardText.nameOf(st) }.getOrDefault(st?.name.orEmpty()),
            coste = st?.manaCost?.toString().orEmpty(),
            tipo = runCatching { forge.neo.card.CardText.typeOf(st) }.getOrDefault(tipo?.toString().orEmpty()),
            colores = st?.colors?.color?.toInt() ?: 0,
            coloresMarco = coloresDelMarco(st),
            // Fuerza y resistencia como texto porque asi las quiere CardFace,
            // y solo si es criatura: un recuadro "0/0" en un encantamiento es
            // el tipo de adorno que la seccion 7.1 manda quitar.
            poder = if (esCriatura) st.power.toString() else "",
            resistencia = if (esCriatura) st.toughness.toString() else "",
            legendaria = tipo?.isLegendary == true,
            // Planos, batallas, habitaciones y partidas (decision 587): la del escritorio.
            apaisada = forge.neo.card.Sideways.reads(c, tipo),
            // La mitad girada de una flip de Kamigawa, del derecho (decision 692).
            giradaFlip = runCatching { forge.neo.card.Sideways.upsideDown(c, st) }.getOrDefault(false),
            // El texto de reglas de la cara que este arriba, el MISMO que el
            // escritorio (`CardText.rulesOf`): el Oracle, traducido si hay
            // traduccion.  Antes era getText(), el que compone el motor, que
            // pone los disparos delante de lo estatico: en un plano el "Whenever
            // chaos ensues" salia ENCIMA de la regla del plano (itch.io,
            // 12-10-2026).  Si la carta no tiene Oracle (fichas, efectos), el
            // del motor.  Se pide aqui y no al ampliar la carta porque al
            // ampliar ya no hay CardView: lo que viaja a Compose es el retrato.
            texto = runCatching {
                forge.neo.card.CardText.rulesOf(st).ifBlank { c.text.orEmpty() }
            }.getOrDefault(""),
            // LAS PALABRAS CLAVE DE VERDAD, las del motor.
            //
            // No se leen del texto: `CardKeywords` (del escritorio, sacada de
            // su `CardZoom` para poder usarla aqui) las pide al estado vivo de
            // la carta, asi que salen tambien las que le haya DADO un aura o un
            // equipo - que son justo las que la imagen de Scryfall no puede
            // ensenyar.
            palabras = runCatching {
                forge.neo.card.CardKeywords.of(c).mapNotNull { k ->
                    // Con el nombre de la carta en vez de CARDNAME (Discord,
                    // 11-11-2026: «Ward—Pay life equal to CARDNAME's power»).
                    val t = forge.neo.card.CardKeywords.title(k, c).orEmpty()
                    val e = forge.neo.card.CardKeywords.text(k, c).orEmpty()
                    if (t.isBlank()) null else Palabra(t, e)
                }
            }.getOrDefault(emptyList()),
            // La clave de la foto.  Se saca del ESTADO y no de la carta: una
            // carta con dos caras tiene una imagen por cara, y la que hay que
            // ensenyar es la que esta boca arriba ahora mismo.
            // La de una ficha tuya, con el arte que le hayas puesto en el mazo (decision 854).
            imageKey = runCatching { forge.neo.card.TokenArt.keyFor(c, st?.imageKey.orEmpty()).orEmpty() }.getOrDefault(""),
            // FOIL (decision 252): getFoilIndex() se rellena al montar la
            // biblioteca y cubre las foil del mazo; hasPaperFoil(), fuera.
            foil = runCatching { (st?.foilIndex ?: 0) > 0 || c.hasPaperFoil() }.getOrDefault(false),
            // EL TEXTO DE AHORA MISMO.  Ver [CardBrief.textoActual]: no se
            // afirma que haya cambiado, se deja leer.
            textoActual = runCatching { st?.abilityText.orEmpty().trim() }.getOrDefault(""),
            // LA OTRA CARA.  Para decidir si lanzar una carta modal de dos
            // caras por su cara de tierra hay que VER la cara de tierra.
            //
            // ⚠️ Con la carta boca abajo esto ensenyaria el morfo del rival:
            // `getAlternateState` devuelve la cara de verdad **sin mirar quien
            // pregunta**, a proposito - para que TU morfo se pueda leer.  El
            // guardia es `mayView`, que ya se comprobo antes de llamar aqui:
            // `breve()` solo se llama con cartas visibles.  Cualquier lectura
            // nueva de `getAlternateState` necesita ese mismo guardia; no es
            // automatico.
            // Y su foto, para darle la vuelta al ampliarla (decision 216).
            // De una carta boca abajo, solo si puedes mirarla (`ocultaBocaAbajo`,
            // decision 739): su "otra cara" es la de verdad, y eso es justo lo
            // que el juego esconde a los demas.
            imageKeyOtraCara = runCatching {
                val alt = c.alternateState
                if (ocultaBocaAbajo || (c.isSplitCard && !bocaAbajo) || alt == null ||
                    alt.name.orEmpty() == st?.name.orEmpty()
                ) "" else forge.neo.card.TokenArt.keyFor(c, alt.imageKey.orEmpty()).orEmpty()
            }.getOrDefault(""),
            otraCara = runCatching {
                val alt = c.alternateState
                val izq = c.leftSplitState
                val der = c.rightSplitState
                when {
                    ocultaBocaAbajo -> ""
                    bocaAbajo -> alt?.let { forge.neo.card.CardText.nameOf(it) }.orEmpty()
                        .takeIf { it != st?.name.orEmpty() }.orEmpty()
                    izq != null && der != null ->
                        izq.name.orEmpty() + "  //  " + der.name.orEmpty()
                    alt != null && alt.name.orEmpty() != st?.name.orEmpty() -> alt.name.orEmpty()
                    else -> ""
                }
            }.getOrDefault(""),
            // Y su texto (decision 488), con el mismo guardia que su foto.
            textoOtraCara = runCatching {
                val alt = c.alternateState
                if (ocultaBocaAbajo || (c.isSplitCard && !bocaAbajo) || alt == null ||
                    alt.name.orEmpty() == st?.name.orEmpty()
                ) "" else buildString {
                    append(forge.neo.card.CardText.typeOf(alt))
                    val reglas = forge.neo.card.CardText.rulesOf(alt).replace("\\n", "\n")
                    if (reglas.isNotBlank()) append("\n").append(reglas)
                    if (alt.isCreature) append("\n").append(alt.power).append("/").append(alt.toughness)
                }.trim()
            }.getOrDefault(""),
        )
    }

    /**
     * LOS MARCADORES DE UNA CARTA, con los prefijos del motor traducidos.
     *
     * `CardView.getMarkerText()` manda una lista de textos, y algunos llegan
     * con una clave cruda por delante que el motor no traduce: `CL:` es el
     * nivel de Clase, `RL:` el del Anillo, y `In Room:` viene **partido en
     * dos** - la etiqueta en un elemento y el nombre de la habitacion en el
     * siguiente.
     *
     * Es lo mismo que hace `CardNode.markerLines` en el escritorio.
     */
    private fun marcadoresDe(c: CardView): List<String> {
        val crudos = c.markerText.orEmpty().filterNotNull().filter { it.isNotBlank() }
        val fuera = ArrayList<String>(crudos.size)
        // El PORTADOR DEL ANILLO (decision 532, Discord 27-10-2026): el motor lo
        // sabe y no lo pintaba nadie.  El texto, del jar, como el escritorio.
        if (runCatching { c.isRingBearer }.getOrDefault(false)) fuera += forge.neo.NeoText.get("marker.ringBearer")
        // UNA COPIA, y de que carta de verdad (decision 674, Discord 13-11-2026:
        // Sculpting Steel, True Polymorph): se ve igual que la copiada.  Va en
        // la carta de la mesa y en la ampliada.  `CopyOf`, del jar.
        runCatching { forge.neo.card.CopyOf.originalName(c) }.getOrNull()?.let {
            fuera.add(0, forge.neo.NeoText.get("marker.copy", it))
        }
        var i = 0
        while (i < crudos.size) {
            val t = crudos[i]
            when {
                t == "In Room:" -> {
                    fuera += tr("Habitaci\u00f3n: {0}", crudos.getOrNull(i + 1).orEmpty())
                    i++
                }
                t.startsWith("CL:") -> fuera += tr("Clase nivel {0}", t.substring(3))
                t.startsWith("RL:") -> fuera += tr("Anillo nivel {0}", t.substring(3))
                else -> fuera += t
            }
            i++
        }
        // A quien va, si no es a quien la controla (decision 213): una
        // maldicion encanta a un jugador y una batalla la protege otro.
        forge.neo.match.AttachedToPlayer.enchantedPlayer(c)?.let {
            fuera += tr("Encanta a {0}", it.name)
        }
        forge.neo.match.AttachedToPlayer.protector(c)?.let {
            fuera += tr("La protege {0}", it.name)
        }
        // LO ELEGIDO (decision 335): el tipo de Herald's Horn, el color, la
        // carta de Pithing Needle...  Discord: "Any way to indicate what someone
        // chooses?".  En la mesa, el valor solo.
        forge.neo.card.ChosenValues.badge(c)?.let { fuera += it }
        return fuera
    }

    /** Lo elegido con su rotulo, para la carta ampliada.  Ver [marcadoresDe]. */
    private fun elegidoDe(c: CardView): List<String> =
        forge.neo.card.ChosenValues.of(c).map { e ->
            when (e.kind) {
                forge.neo.card.ChosenValues.Kind.TYPE -> tr("Tipo de criatura: {0}", e.value)
                forge.neo.card.ChosenValues.Kind.NOTED -> tr("Tipos apuntados: {0}", e.value)
                forge.neo.card.ChosenValues.Kind.COLOR -> tr("Color elegido: {0}", e.value)
                forge.neo.card.ChosenValues.Kind.CARD -> tr("Carta nombrada: {0}", e.value)
                forge.neo.card.ChosenValues.Kind.PLAYER -> tr("Jugador elegido: {0}", e.value)
                forge.neo.card.ChosenValues.Kind.NUMBER -> tr("N\u00famero elegido: {0}", e.value)
                forge.neo.card.ChosenValues.Kind.DIRECTION -> tr("Direcci\u00f3n: {0}", e.value)
                forge.neo.card.ChosenValues.Kind.PARITY -> tr("Par o impar: {0}", e.value)
                else -> e.value
            }
        }

    // ------------------------------------------------------------------
    // LOS GESTOS: de un dedo al motor
    // ------------------------------------------------------------------
    //
    // Todo esto se llama desde el hilo de ENTRADA y NUNCA desde el de interfaz
    // (regla 2 de la seccion 6).  El motivo no es purismo: Forge llama HACIA
    // ATRAS en el mismo hilo.  Tocas una carta con dos habilidades, eso acaba
    // en selectCard, y el motor reentra pidiendo cual quieres SIN cambiar de
    // hilo - o sea que quien atendio el gesto tiene que poder bloquearse ahi.
    // En el hilo principal Android mataria la aplicacion; en el de entrada no
    // le quita un fotograma a nadie.
    //
    // Y se traga las excepciones a proposito: entre que se toca y que llega, el
    // motor puede haber avanzado (la IA resolvio algo, cambio la fase) y la
    // accion ya no valer.  Eso no es un fallo, es un gesto tarde.

    /** Las frases de las estadisticas de esta partida (decision 402), o vacio. */
    internal fun estadisticas(): List<String> = runCatching {
        forge.neo.match.GameStats.of(gameView?.game)?.summary(localPlayers?.firstOrNull())
    }.getOrNull().orEmpty()

    internal fun pulsarOk() {
        hecho("pressed OK")
        // Repitiendo un combo, el motor lo convierte en pausa o en el siguiente paso (decision 851).
        if (repitiendo()) {
            enElMotor("pausar la repeticion") { it.selectButtonOk() }
            return
        }
        // EL "Auto" DEL JUGADOR, CON LAS MISMAS PRECAUCIONES QUE EL NUESTRO
        // (decision 520, Discord 26-10-2026): *"Auto"* que gira dos Montanyas,
        // deja su mana en la reserva y aun pide {1}; al volver a pulsar se paga
        // y sobra una {R}.  Sale sobre todo "jugando una tierra y lanzando
        // justo despues", y "la velocidad parece que influye".  El automatico
        // se protegia y el del jugador no:
        //
        // 1. DOS "Auto" SOBRE EL MISMO PAGO.  Visto en el emulador: dos toques
        //    justo al soltar la carta llegan con el boton aun en "Pasar", se
        //    encolan DETRAS del lanzamiento y se ejecutan con el pago ya
        //    delante: cuatro tierras giradas por un hechizo de tres y su mana
        //    sobrando.  Por eso se decide AL EJECUTAR, mirando la pregunta que
        //    el motor tiene puesta entonces, y no al tocar.  Ver
        //    [puedePulsarAuto], compartido con el automatico.
        // 2. EL RASTREO.  El pago y el rastreo de cartas jugables a la vez
        //    descuadran el `Tracker` - el sintoma de [escaneos].  El rastreo lo
        //    hace el motor en el hilo de interfaz, y uno empezado no se para al
        //    apagar el interruptor: se apaga EN ese hilo y esperando a que lo
        //    haga, asi que el que estuviera corriendo ya ha terminado.  Lo
        //    vuelve a encender `updateButtons` al acabar el pago.
        //
        // Y al final de la cola del hilo de interfaz, detras de lo que el motor
        // tenga a medias en el.  Ver [NeoThreads.alFinalDeLaCola].
        NeoThreads.alFinalDeLaCola {
            enElMotor("ok") {
                val entrada = entradaDePago()
                if (entrada is forge.gamemodes.match.input.InputPayMana) {
                    if (!puedePulsarAuto(entrada)) {
                        Log.i(TAG, "auto-pago: pulsacion del jugador descartada, ya se esta pagando")
                        return@enElMotor
                    }
                    NeoThreads.runAndWait { escaneos(false) }
                    // En el pago de un efecto, sin girar las que luego no se
                    // enderezan si sin ellas llega (decision 816, `PaySource`).
                    if (forge.neo.match.PaySource.payGently(entrada)) return@enElMotor
                }
                it.selectButtonOk()
            }
        }
    }

    /** El pago sobre el que se pulso "Auto" por ultima vez, y cuando.  Ver [puedePulsarAuto]. */
    private var ultimoAutoSobre: Any? = null
    private var ultimoAutoEn = 0L

    /**
     * Si se puede pulsar "Auto" sobre este pago, y si si, lo apunta.  Solo en el
     * hilo de ENTRADA (por el salen las dos pulsaciones, la nuestra y la del
     * jugador, asi que no hace falta cerrojo).  Sobre el mismo pago, la segunda
     * espera [HUECO_ENTRE_AUTOS]: lo que tarda el primero en terminar.  Pasado
     * eso vale, porque entonces es el jugador terminando un pago que de verdad
     * se ha quedado a medias.
     */
    private fun puedePulsarAuto(entrada: Any?): Boolean {
        if (entrada == null) return true
        val ahora = android.os.SystemClock.uptimeMillis()
        if (entrada === ultimoAutoSobre && ahora - ultimoAutoEn < HUECO_ENTRE_AUTOS) return false
        ultimoAutoSobre = entrada
        ultimoAutoEn = ahora
        // Y si ha sido el jugador, el automatico ya no pulsa sobre este pago.
        autoPulsadoSobre.set(entrada)
        return true
    }

    /** El pago en el que el pago automatico se paro porque sacrificaria algo (decision 500). */
    @Volatile private var pausaPorSacrificio: Any? = null

    /**
     * Si el "Auto" de este pago sacrificaria otra carta tuya, el nombre de la
     * fuente (Phyrexian Tower); si no, null.  Lo pregunta `MatchHub.pulsarOk`.
     */
    internal fun sacrificioDelAuto(): String? = runCatching {
        forge.neo.match.AutoPaySacrifice.culprit(entradaDePago())?.let { forge.neo.card.CardText.nameOf(it.view) }
    }.getOrNull()

    /** Lo que ha hecho el jugador, al registro detallado si esta puesto (decision 342). */
    private fun hecho(que: String) {
        detalle?.let { d -> runCatching { d.did(que) } }
    }

    /**
     * Si este OK dejaria pasar el combate sin bloquear con nada pudiendo, y el
     * ajuste esta puesto (decision 211).  Lo decide el escritorio:
     * `BlockGuard`, con el motor parado esperando los bloqueadores.
     */
    /** El modo de "Preguntar antes de dejar tu fase principal" (decision 512).  Apagado de fabrica en Android. */
    private fun modoFase(): Int = runCatching {
        forge.neo.NeoSettings.getInt(forge.neo.NeoSettings.CONFIRM_PHASE, 0)
    }.getOrDefault(0)

    /** La pregunta si este OK te sacaria de tu fase principal; null si no hay que preguntar. */
    internal fun preguntaAlDejarLaPrincipal(): MatchHub.PreguntaDeFase? = runCatching {
        if (!interactivo()) return@runCatching null
        when (forge.neo.match.PhaseGuard.leavingMain(gameController, modoFase())) {
            forge.neo.match.PhaseGuard.Ask.TO_COMBAT -> MatchHub.PreguntaDeFase(
                forge.neo.NeoText.get("phase.ask.combatTitle"), forge.neo.NeoText.get("phase.ask.combatDetail"),
                forge.neo.NeoText.get("phase.ask.combatGo"), false,
            )
            forge.neo.match.PhaseGuard.Ask.END_MAIN -> MatchHub.PreguntaDeFase(
                forge.neo.NeoText.get("phase.ask.endTitle"), forge.neo.NeoText.get("phase.ask.endDetail"),
                forge.neo.NeoText.get("phase.ask.endGo"), false,
            )
            else -> null
        }
    }.getOrNull()

    /** La pregunta si "Fin de turno" se saltaria parte de tu turno; null si no hay que preguntar. */
    internal fun preguntaAlTerminarElTurno(): MatchHub.PreguntaDeFase? = runCatching {
        if (!interactivo() || !botones.finDeTurno) return@runCatching null
        val gc = gameController
        if (!forge.neo.match.PhaseGuard.endingTurn(gc, modoFase())) return@runCatching null
        val siguiente = forge.neo.match.PhaseGuard.nextTurn(gc)
        val yo = (gc as? forge.player.PlayerControllerHuman)?.player
        val detalle = when {
            siguiente == null -> forge.neo.NeoText.get("phase.ask.endTurnDetailNoName")
            siguiente == yo -> forge.neo.NeoText.get("phase.ask.endTurnDetailYou")
            else -> forge.neo.NeoText.get("phase.ask.endTurnDetail", siguiente.name)
        }
        MatchHub.PreguntaDeFase(
            forge.neo.NeoText.get("phase.ask.endTurnTitle"), detalle, forge.neo.NeoText.get("phase.ask.endGo"), true,
        )
    }.getOrNull()

    internal fun debeAvisarSinBloquear(): Boolean =
        interactivo() && runCatching { forge.neo.match.BlockGuard.shouldAsk(gameController) }.getOrDefault(false)

    /** Lo mismo al atacar (decision 624): `AttackGuard`, del jar. */
    internal fun debeAvisarSinAtacar(): Boolean =
        interactivo() && runCatching { forge.neo.match.AttackGuard.shouldAsk(gameController) }.getOrDefault(false)

    internal fun pulsarCancelar() {
        // El "Auto" del mulligan no se ensenya ni se atiende (decision 815).
        if (botones.devolviendoCartas) return
        // Con Deshacer en el menu (decision 391) el boton es "Fin de turno": lo
        // mismo que hace Forge cuando no hay nada que deshacer
        // (`InputPassPriority.onCancel`), sin pasar por el deshacer.
        if (botones.finDeTurno) {
            hecho("pressed End turn")
            enElMotor("fin de turno") { c ->
                (c as? forge.player.PlayerControllerHuman)?.autoPassUntilEndOfTurn()
                c.selectButtonOk()
            }
            return
        }
        hecho("pressed Cancel")
        // Y se mira otra vez al mandarlo: un segundo toque rapido en "Mulligan"
        // podria llegar cuando el motor ya pide las cartas.
        enElMotor("cancelar") { if (!forge.neo.match.MulliganTuck.isPending(it)) it.selectButtonCancel() }
    }

    /** Deshacer, desde el menu (decision 391). */
    internal fun deshacer() {
        hecho("pressed Undo (menu)")
        enElMotor("deshacer") { it.undoLastAction() }
    }

    /**
     * "RESOLVERLO TODO" (decision 274, Discord: seis disparos iguales, seis OK).
     * Pasa la prioridad hasta que la pila se vacie; se corta si un rival lanza
     * algo o con el Cancelar del aviso.  No junta nada: cada disparo se
     * resuelve aparte.  Lo delicado (los dos controladores, el del asiento con
     * `ManaColor` y el de la interfaz) es del escritorio: `ResolveAll`.
     */
    /**
     * "SI A TODO (N)" (decision 471, Discord 23-10-2026: cincuenta Flourishing
     * Defenses, si/no uno a uno).  Cuantos disparos iguales quedan si lo que
     * pregunta el motor es "Usar la habilidad disparada de X?" de un disparo
     * opcional TUYO; 0 si no.  Lo mismo que el escritorio (`yesToAllCount`).
     */
    private fun cuantosSiATodo(okEnabled: Boolean): Int = runCatching {
        if (!okEnabled || isSelecting) return@runCatching 0
        val top = gameView?.peekStack() ?: return@runCatching 0
        val llave = top.key ?: return@runCatching 0
        if (!top.isOptionalTrigger || top.activatingPlayer != currentPlayer) return@runCatching 0
        val pregunta = forge.util.Localizer.getInstance().getMessage("lblUseTriggeredAbilityOf").trim()
        if (pregunta.isEmpty() || !ultimoMensaje.contains(pregunta)) return@runCatching 0
        maxOf(1, gameView?.stack?.count { it?.key == llave } ?: 1)
    }.getOrDefault(0)

    /**
     * "SI A TODO" PARA EL "PUEDES" DE DENTRO DE UN DISPARO (decision 783,
     * Discord 09-12-2026: las fichas Moloid de Mole Man, "you may mill a card"
     * una a una en cada ataque).  El disparo no es opcional, lo es su efecto:
     * lo pregunta un `InputConfirm` si/no y el "siempre si" de Forge no lo ve.
     * La llave y lo que vale la decide el escritorio (`EffectAutoYes`, en el
     * jar); aqui solo se exige lo de este lado: botones activos, sin pago ni
     * eleccion, y que el texto llegara con ESTA misma pregunta pendiente
     * (los botones de un `InputConfirm` llegan antes que su texto).
     */
    private fun llaveDeEfecto(okLabel: String?, cancelLabel: String?, okEnabled: Boolean, cancelEnabled: Boolean): String? =
        runCatching {
            if (!okEnabled || !cancelEnabled || pagandoMana || isSelecting || !interactivo()) return@runCatching null
            val pregunta = preguntaActual()
            if (pregunta !is forge.gamemodes.match.input.InputConfirm || pregunta !== preguntaDelMensaje) {
                return@runCatching null
            }
            val top = gameView?.peekStack()
            forge.neo.match.EffectAutoYes.keyOf(top, top != null && esMio(top.activatingPlayer),
                ultimoMensaje, okLabel, cancelLabel)
        }.getOrNull()

    /**
     * Una pregunta ya recordada se contesta sola tras 250 ms (lo que se ve el
     * cartel), como los disparos de las reliquias: solo si el motor no ha
     * vuelto a hablar y sigue siendo LA MISMA pregunta.
     */
    private fun contestarEfectoPronto(llave: String, generacion: Int) {
        val pregunta = preguntaActual() ?: return
        Log.i(TAG, "si a todo (efecto): contestado solo " + llave.replace('\n', '|'))
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (generacion == generacionDeBotones.get() && preguntaActual() === pregunta) {
                NeoThreads.onInput {
                    if (generacion == generacionDeBotones.get() && preguntaActual() === pregunta) {
                        runCatching { gameController?.selectButtonOk() }
                    }
                }
            }
        }, 250L)
    }

    /** La llave del "puedes" que se pregunta ahora, si se puede recordar (ver [llaveDeEfecto]). */
    @Volatile private var llaveEfecto: String? = null
    /** La pregunta del motor que estaba pendiente cuando llego [ultimoMensaje]. */
    @Volatile private var preguntaDelMensaje: Any? = null
    /** Lo dicho con "Si a todo" a un "puedes" de dentro de un disparo. Dura la partida. */
    private val siATodoEfecto = forge.neo.match.EffectAutoYes()

    /**
     * Pulsado "Si a todo": lo mismo que "Siempre si" del cajon de la pila (con
     * su alcance y donde se deshace) mas ceder ese disparo, y Si a este.  Todo
     * por el hilo de entrada, en orden.
     */
    internal fun siATodo() {
        // El "puedes" de DENTRO de un disparo (decision 783): se recuerda aqui
        // y se dice Si a este.  Solo hay llave cuando no era el otro caso.
        val efecto = llaveEfecto
        if (efecto != null) {
            hecho("pressed yes to all (effect)")
            siATodoEfecto.remember(efecto)
            Log.i(TAG, "si a todo (efecto): recordado " + efecto.replace('\n', '|'))
            enElMotor("si a todo (efecto)") { it.selectButtonOk() }
            marcarSucio()
            return
        }
        val llave = runCatching { gameView?.peekStack()?.key }.getOrNull() ?: return
        NeoThreads.onInput {
            val gc = gameController ?: return@onInput
            val alcance = gc.yieldController?.isAbilityScope == true
            runCatching {
                gc.setTriggerDecision(llave, forge.player.AutoYieldStore.TriggerDecision.ACCEPT, alcance)
                gc.setShouldAutoYield(llave, true, alcance)
            }.onFailure { Log.w(TAG, "si a todo", it) }
        }
        enElMotor("si a todo") { it.selectButtonOk() }
    }

    /**
     * REPETIR ACCIONES (decision 851, Discord 22-12-2026: *"Is there no possible
     * way to set up macros for combos on Android?"*).  Lo hace entero el motor
     * (Forge #13234): apunta lo que haces en el turno, pregunta desde donde y
     * cuantas veces, y lo repite.  En el PC es el boton "Repetir acciones".
     */
    internal fun repetirAcciones() {
        hecho("pressed Repeat actions")
        enElMotor("repetir acciones") { it.macros()?.repeatRememberedActions() }
    }

    internal fun puedeRepetir(): Boolean =
        interactivo() && runCatching { gameController?.macros()?.canRepeat() == true }.getOrDefault(false)

    internal fun repitiendo(): Boolean =
        !isReplay && runCatching { gameController?.macros()?.isReplaying == true }.getOrDefault(false)

    private fun ponerBotonesDeRepetir() {
        val parada = runCatching { gameController?.macros()?.isPaused == true }.getOrDefault(false)
        botones = Botones(
            ok = forge.neo.NeoText.get(if (parada) "macro.step" else "macro.pause"),
            okActivo = true,
            cancelar = runCatching { forge.util.Localizer.getInstance().getMessage("lblCancel") }.getOrDefault("Cancel"),
            cancelarActivo = true,
        )
        marcarSucio()
    }

    /** El motor avisa de que empieza, se para o acaba: los botones lo dicen sin esperar a la siguiente pregunta. */
    override fun applyMacroState(state: forge.interfaces.IMacroSystem.State?) {
        super.applyMacroState(state)
        if (repitiendo()) ponerBotonesDeRepetir()
    }

    internal fun resolverTodo() {
        val yo = currentPlayer ?: return
        enElMotor("resolver todo") { forge.neo.match.ResolveAll.arm(it, yo) }
    }

    /** Lo que apaga el "resolverlo todo" se apaga tambien en el asiento. Ver [resolverTodo]. */
    override fun applyYieldUpdate(update: forge.gamemodes.match.YieldUpdate?) {
        super.applyYieldUpdate(update)
        runCatching { forge.neo.match.ResolveAll.mirrorOff(gameController, update) }
    }

    /**
     * EL VERBO UNIVERSAL.
     *
     * `selectCard` sirve para lanzar un hechizo, activar una habilidad, elegir
     * objetivo, sacrificar o declarar atacante.  **Quien decide que significa
     * es el input activo del motor, no nosotros**, y por eso no hay ni una
     * regla de Magic escrita aqui (seccion 8: no inventar logica de reglas).
     */
    /**
     * Si tocar esta carta cerraria una eleccion de "elige N" con el ajuste
     * puesto, la pregunta que hay que hacer; si no, null (decision 301).  Lo
     * decide el escritorio: `PickGuard`.
     */
    internal fun preguntaAntesDeElegir(id: Int): MatchHub.PreguntaEleccion? {
        if (!interactivo()) return null
        val carta = cartasPorId[id] ?: return null
        return runCatching {
            if (!forge.neo.match.PickGuard.shouldAsk(gameController, this, carta)) return@runCatching null
            val elegidas = forge.neo.match.PickGuard.picked(this, carta)
                .joinToString(", ") { forge.neo.card.CardText.nameOf(it) }
            MatchHub.PreguntaEleccion(id, mensajeSinContador.ifBlank { tr("¿Confirmar la elección?") }, elegidas)
        }.getOrNull()
    }

    /**
     * Si tocar esta carta activaria la habilidad de un permanente con el ajuste
     * puesto, la pregunta que hay que hacer; si no, null (decision 322).  Lo
     * decide el escritorio: `ActivateGuard`.
     */
    internal fun preguntaAntesDeActivar(id: Int): MatchHub.PreguntaActivar? {
        if (!interactivo()) return null
        val carta = cartasPorId[id] ?: return null
        return runCatching {
            if (!forge.neo.match.ActivateGuard.shouldAsk(gameController, carta)) return@runCatching null
            val nombre = forge.neo.card.CardText.nameOf(carta)
            val que = forge.neo.match.ActivateGuard.describe(gameController, carta)
            // Desde la mano (decision 401): ciclar sin querer.  Se dice POR QUE
            // no se lanza, que es lo que no se espera.
            if (forge.neo.match.ActivateGuard.fromHand(gameController, carta)) {
                MatchHub.PreguntaActivar(
                    id,
                    tr("{0} no se puede lanzar ahora", nombre),
                    tr("Tocarla haría esto: {0}", que),
                    tr("Sí, hacerlo"),
                )
            } else {
                MatchHub.PreguntaActivar(id, tr("¿Activar {0}?", nombre), que)
            }
        }.getOrNull()
    }

    /**
     * Si tocar esta carta ahora seria querer bloquear con ella (decision 432),
     * la pregunta; si no, null.  Lo decide el escritorio: `BlockIntent`.
     */
    internal fun preguntaBloquearOUsar(id: Int): MatchHub.PreguntaBloquear? {
        if (!interactivo()) return null
        val carta = cartasPorId[id] ?: return null
        return runCatching {
            if (!forge.neo.match.BlockIntent.wouldMeanBlock(gameController, carta)) return@runCatching null
            MatchHub.PreguntaBloquear(
                id,
                tr("¿Bloquear con {0}?", forge.neo.card.CardText.nameOf(carta)),
                tr("Te atacan, pero aún no es la declaración de bloqueadores: tocar ahora una criatura usa sus habilidades. «Bloquear» pasa a la declaración y la pone a bloquear."),
            )
        }.getOrNull()
    }

    /**
     * La criatura (y, si se arrastro sobre uno, el atacante) con la que bloquear
     * en cuanto el motor abra la declaracion (decision 432).  Se lee en
     * [updateButtons], que corre en el hilo del motor: por eso volatil.
     */
    @Volatile private var bloqueoPendiente: Pair<CardView, CardView?>? = null

    /**
     * EL AURA SOLTADA SOBRE UNA CRIATURA (decision 498, `AuraDrop` del
     * escritorio): la criatura con la que contestar la primera eleccion de
     * objetivo.  Se olvida al contestarla, si sale el menu de habilidades, al
     * volver a la prioridad o pasados unos segundos.
     */
    @Volatile private var auraPendiente: CardView? = null
    @Volatile private var auraDesde = 0L

    /** Lo arma el arrastre de la mano (`MatchHub.armarAura`). */
    internal fun armarAura(origenId: Int, destinoId: Int?) {
        val origen = cartasPorId[origenId]
        val destino = destinoId?.let { cartasPorId[it] }
        auraPendiente = runCatching { forge.neo.match.AuraDrop.creatureTarget(origen, destino) }.getOrNull()
        auraDesde = System.currentTimeMillis()
    }

    /**
     * Pasa la prioridad y deja apuntado el bloqueo.  Con [atacanteId], solo si
     * es de verdad un atacante y es el momento (`BlockIntent`).
     */
    internal fun bloquearAlDeclarar(bloqueadorId: Int, atacanteId: Int?): Boolean {
        val bloqueador = cartasPorId[bloqueadorId] ?: return false
        val atacante = atacanteId?.let { cartasPorId[it] }
        if (atacanteId != null) {
            val esAtacante = runCatching {
                gameView?.combat?.attackers?.any { it.id == atacanteId } == true
            }.getOrDefault(false)
            if (atacante == null || !esAtacante ||
                !runCatching { forge.neo.match.BlockIntent.wouldMeanBlock(gameController, bloqueador) }
                    .getOrDefault(false)
            ) return false
        }
        bloqueoPendiente = bloqueador to atacante
        hecho("block by intent with " + forge.neo.match.DetailLog.card(bloqueador))
        pulsarOk()
        return true
    }

    /**
     * El toque del bloqueo pendiente (decision 432).  Aqui `updateButtons` llega
     * un momento ANTES de que la declaracion acepte toques (por eso aparca los
     * botones), y un `selectCard` en ese hueco se pierde sin decir nada.  Lo
     * dice lo que devuelve: si el motor no lo acepta, se repite a los 150 ms,
     * unas cuantas veces.  El atacante va primero (`InputBlock`: "atacante,
     * luego bloqueador").
     */
    private fun bloquearCuandoAcepte(bloqueador: CardView, atacante: CardView?, intentos: Int) {
        enElMotor("bloquear con " + bloqueador.id) { c ->
            // En red (invitado), el anfitrion atiende cada orden en un hilo de
            // fondo: dos seguidas corrian A LA VEZ y le rompian la
            // sincronizacion (cartas grises; ver NeoMatchUI.respondInTwoSteps,
            // 11-11-2026).  El bloqueador espera a que llegue el atacante.
            if (atacante != null && gameView?.game == null) {
                c.selectCard(atacante, null, null)
                forge.util.ThreadUtil.delay(300) { bloquearCuandoAcepte(bloqueador, null, intentos) }
                return@enElMotor
            }
            if (atacante != null) c.selectCard(atacante, null, null)
            val hecho = c.selectCard(bloqueador, null, null)
            if (!hecho && intentos > 1 &&
                runCatching { forge.neo.match.BlockIntent.isDeclaringBlocks(c) }.getOrDefault(false)
            ) {
                forge.util.ThreadUtil.delay(150) { bloquearCuandoAcepte(bloqueador, atacante, intentos - 1) }
            }
        }
    }

    internal fun tocarCarta(id: Int) {
        val carta = cartasPorId[id] ?: return
        // Una tierra mientras se elige que girar para waterbend, convocar o
        // improvisar: ahi el motor no la acepta, asi que se pasa al pago y se
        // gira alli.  Ver [tierraQuePaga].
        if (tierraQuePaga(carta)) return
        hecho("tapped card " + forge.neo.match.DetailLog.card(carta))
        // Detras de lo que el motor tenga a medias en el hilo de interfaz
        // (decision 520): jugar una tierra deja ahi el recalculo de lo jugable,
        // que simula pagos con tus tierras, y lanzar justo despues pagaba de
        // verdad en medio.  Ver [NeoThreads.alFinalDeLaCola].
        NeoThreads.alFinalDeLaCola { tocarCartaYa(id, carta) }
    }

    private fun tocarCartaYa(id: Int, carta: CardView) {
        enElMotor("carta " + id) {
            // Volver a tocar la tierra que acabas de girar = deshacerla
            // (decision 575, Discord): se endereza y el mana vuelve.
            if (esLaUltimaFuente(it, carta)) {
                hecho("undid mana from " + forge.neo.match.DetailLog.card(carta))
                ultimaFuente = -1
                it.undoLastAction()
                return@enElMotor
            }
            // La ultima carta tocada.  Si dio mana lo dice el motor despues
            // ([esLaUltimaFuente]): el mana se resuelve en SU hilo, despues de
            // `selectCard`, asi que medir aqui la reserva no ve nada.
            ultimaFuente = id
            val aceptada = it.selectCard(carta, null, null)
            // Si el motor no la acepta, decir POR QUE cuando se sabe (decision
            // 419, el `CantPlay` del jar): un permanente cuya habilidad no se
            // puede usar no hacia nada al tocarlo (Weathered Wayfarer).
            if (!aceptada) {
                val porQue = runCatching { forge.neo.match.CantPlay.reason(it, carta) }.getOrNull()
                if (porQue != null) {
                    porQueNo = porQue
                    marcarSucio()
                }
            }
        }
    }

    /**
     * La ultima carta tocada (decision 575), o -1: si fue una fuente de mana,
     * tocarla otra vez la deshace.  Solo se escribe y se lee en el hilo de las ordenes ([enElMotor]).
     */
    private var ultimaFuente: Int = -1

    /**
     * Si tocar [carta] significa "deshacer" en vez de "activar" (decision 575;
     * el escritorio lo hace desde siempre: `NeoMatchUI.canUndoClick`).
     *
     * El motor solo deshace LA ULTIMA accion, asi que esto vale unicamente
     * para la ultima fuente que dio mana: tocar otra tierra girada no deshace
     * nada ajeno.  Y se le pregunta al propio motor si eso que se desharia es
     * de esta carta (`filterUndoStackByHost`), para que una marca que se
     * quede pegada no deje la carta sin responder.  Fuera del pago y de
     * cualquier pregunta: solo con tu prioridad normal delante.
     */
    private fun esLaUltimaFuente(control: forge.interfaces.IGameController, carta: CardView): Boolean {
        if (ultimaFuente < 0) return false
        return runCatching {
            val pch = control as forge.player.PlayerControllerHuman
            if (pch.inputQueue.input !is forge.gamemodes.match.input.InputPassPriority) return@runCatching false
            val yo = pch.player
            val c = yo.game.findById(ultimaFuente) ?: return@runCatching false
            // Dos Forest girados van en UNA pila y el toque manda la de
            // delante, que puede no ser la ultima: girados y del mismo nombre
            // son la misma carta a la vista, asi que vale cualquiera.
            val tocada = yo.game.findById(carta.id) ?: return@runCatching false
            if (tocada != c && !(tocada.isTapped && tocada.name == c.name)) return@runCatching false
            if (!c.isTapped || yo.manaPool.totalMana() <= 0) return@runCatching false
            val pila = yo.game.stack
            if (!pila.canUndo(yo) || pila.filterUndoStackByHost(c).none()) return@runCatching false
            // Si, girada, aun tiene algo que hacer (Basalt Monolith: su
            // "{3}: Untap"), el toque es suyo; deshacer sigue en el menu.
            !isActionable(carta) && !isActionable(c.view)
        }.getOrDefault(false)
    }

    /**
     * Tocar a un jugador.
     *
     * Lo pide el motor en mas sitios de los que parece: a quien atacas, un
     * objetivo que es un jugador, y el "quien empieza la partida" del primer
     * turno.  Sin esto, la partida se queda esperando para siempre en ese
     * ultimo caso y no hay forma de saber por que.
     */
    /** Si el motor esta pidiendo elegir esta carta AHORA.  Ver [MatchHub.elegirCarta]. */
    internal fun esElegible(id: Int): Boolean {
        val carta = cartasPorId[id] ?: return false
        return runCatching { isSelectable(carta) || vaAlFondo(carta) }.getOrDefault(false)
    }

    /**
     * Una carta de TU mano mientras devuelves las del mulligan (decision 815).
     * El motor (`InputLondonMulligan`) las acepta, pero no dice que se pueden
     * elegir, y la mano solo contesta al toque de las elegibles: habia que
     * arrastrarlas a la mesa, que no lo dice nadie.  Sin el "Auto", quien las
     * tocara se quedaba atascado.
     */
    private fun vaAlFondo(c: CardView): Boolean =
        botones.devolviendoCartas && c.zone == forge.game.zone.ZoneType.Hand && isLocalPlayer(c.controller)

    /** Ver [MatchHub.usarMana].  El motor quiere la codificacion de ManaAtom, no la de MagicColor. */
    internal fun usarMana(mascara: Int) {
        val atomo = when (mascara) {
            MagicColor.WHITE.toInt() -> forge.card.mana.ManaAtom.WHITE
            MagicColor.BLUE.toInt() -> forge.card.mana.ManaAtom.BLUE
            MagicColor.BLACK.toInt() -> forge.card.mana.ManaAtom.BLACK
            MagicColor.RED.toInt() -> forge.card.mana.ManaAtom.RED
            MagicColor.GREEN.toInt() -> forge.card.mana.ManaAtom.GREEN
            else -> forge.card.mana.ManaAtom.COLORLESS
        }
        enElMotor("mana " + mascara) { it.useMana(atomo.toByte()) }
    }

    /**
     * A QUIEN SE PUEDE ATACAR (decision 833): los rivales vivos del que tiene
     * el turno, con el mismo `isOpponentOf` que el escritorio, para que en
     * Two-Headed Giant no salga el companyero.  Id y nombre.
     *
     * Vacia para el invitado de red (sin `Game`): alli el anfitrion atiende
     * las ordenes en paralelo (ver [bloquearCuandoAcepte]) y la cadena de
     * [repartirAtaque] no esta garantizada.  Sin rivales no sale la ventana y
     * la pila ataca entera, como antes.
     */
    internal fun rivalesAtacables(): List<Pair<Int, String>> {
        val gv = gameView ?: return emptyList()
        if (gv.game == null) return emptyList()
        val turno = gv.playerTurn ?: return emptyList()
        return gv.players.orEmpty()
            .filter { !it.hasLost && it.isOpponentOf(turno) }
            .map { it.id to it.name.orEmpty() }
    }

    /**
     * REPARTIR EL ATAQUE DE UNA PILA (decision 833, Discord 20-12-2026: *"I
     * have 50 2/2 zombies.  I would like to attack opponent 1 with 20 zombies
     * and opponent 2 with 30"*).  Rival a rival y EN CADENA, en el hilo del
     * motor: se elige el rival y se mandan sus fichas, y solo entonces el
     * siguiente.  Por los caminos de siempre ([tocarJugador] y [tocarCarta])
     * no valia: van por colas distintas, y el segundo rival podia elegirse
     * antes de que llegaran las fichas del primero, que entonces iban contra
     * el que no era.  El escritorio: `NeoMatchUI.attackSplit`.
     *
     * Al acabar, el defensor vuelve a ser [casa], el rival que estabas viendo:
     * si no, el siguiente toque suelto atacaria al ultimo rival del reparto.
     *
     * @param reparto id del rival y los ids de las fichas que van contra el
     */
    internal fun repartirAtaque(reparto: List<Pair<Int, List<Int>>>, casa: Int) {
        hecho("split attack " + reparto.joinToString(" ") { it.first.toString() + "=" + it.second.size })
        // Las cartas se buscan AQUI, en el hilo de la interfaz, que es donde
        // vive `cartasPorId`.
        val conCartas = reparto.map { (rival, ids) -> rival to ids.mapNotNull { cartasPorId[it] } }
            .filter { it.second.isNotEmpty() }
        repartirDesde(conCartas, 0, casa)
    }

    private fun repartirDesde(reparto: List<Pair<Int, List<CardView>>>, i: Int, casa: Int) {
        if (i >= reparto.size) {
            enElMotor("reparto: vuelta a " + casa) { c ->
                if (!declarandoAtacantes()) return@enElMotor
                val rival = gameView?.players?.firstOrNull { it.id == casa } ?: return@enElMotor
                c.selectPlayer(rival, null)
            }
            return
        }
        val (rivalId, cartas) = reparto[i]
        enElMotor("reparto " + rivalId) { c ->
            if (!declarandoAtacantes()) return@enElMotor
            val rival = gameView?.players?.firstOrNull { it.id == rivalId } ?: return@enElMotor
            c.selectPlayer(rival, null)
            cartas.forEach { c.selectCard(it, null, null) }
            repartirDesde(reparto, i + 1, casa)
        }
    }

    internal fun tocarJugador(id: Int) {
        val jugador = gameView?.players?.firstOrNull { it.id == id } ?: return
        hecho("tapped player " + forge.neo.match.DetailLog.name(jugador))
        enElMotor("jugador " + id) { it.selectPlayer(jugador, null) }
    }

    private fun enElMotor(que: String, accion: (forge.interfaces.IGameController) -> Unit) {
        NeoThreads.onInput {
            val control = gameController
            if (control == null) {
                Log.d(TAG, "gesto sin controlador: " + que)
                return@onInput
            }
            try {
                accion(control)
            } catch (e: RuntimeException) {
                Log.d(TAG, "gesto descartado (" + que + "): " + e.javaClass.simpleName)
            }
        }
    }

    // ------------------------------------------------------------------
    // El enganche al bus del motor
    // ------------------------------------------------------------------

    /**
     * SIN ESTO LA MESA NO SE ENTERA DE NADA.
     *
     * En una partida local Forge **no** llama a `handleGameEvent`: suscribe su
     * propio manejador al bus de la partida.  Quien quiera enterarse se
     * suscribe.  El escritorio tiene el mismo metodo (`listenToTheEngine`) y
     * documenta el fallo real que costo descubrirlo: 21 turnos jugados sin una
     * sola linea de traza.
     *
     * Va en `openView` por el principio 8: es el punto por el que pasan TODAS
     * las partidas, las monte quien las monte.
     */
    private fun engancharAlBus() {
        val juego = gameView?.game ?: return
        // La misma partida dos veces duplicaria cada evento.
        if (juego === suscritoA) return
        suscritoA = juego
        juego.subscribeToEvents(Orejas(this))
        Log.i(TAG, "enganchado al bus de la partida")
    }

    /**
     * El oyente.  Guava reparte por el TIPO del parametro, asi que pedir
     * `GameEvent` los trae todos.  Corre en el hilo del motor.
     *
     * Guava se traga las excepciones de un oyente **en silencio**, asi que aqui
     * no puede escaparse ninguna: lo unico que hacemos es marcar sucio, pero si
     * eso fallara la mesa se congelaria sin decir por que.
     */
    private val pausaLecturaMs: Long
        get() = forge.neo.android.ui.Ajustes.leerInt(
            forge.neo.android.ui.Ajustes.AI_READING_SECONDS,
            forge.neo.android.ui.Ajustes.leerInt(forge.neo.android.ui.Ajustes.AI_TIMEOUT, 2)
        ).coerceIn(0, 5) * 1000L

    private fun pausaDeLectura(evento: forge.game.event.GameEvent) {
        val jugador = when (evento) {
            is forge.game.event.GameEventLandPlayed -> evento.player()
            is forge.game.event.GameEventSpellAbilityCast -> evento.si()?.activatingPlayer
            else -> null
        } ?: return
        if (!jugador.isAI || NeoThreads.isUiThread() || NeoThreads.isInputThread()) return
        val ms = pausaLecturaMs
        if (ms <= 0) return
        // El evento ya ha ocurrido: dejamos al refresco pintar antes de que avance la IA.
        // Solo duerme el emisor del evento; Android y la entrada siguen atendiendo.
        Log.i(TAG, "pausa de lectura " + ms + " ms: " + evento.javaClass.simpleName)
        try { Thread.sleep(ms) }
        catch (_: InterruptedException) { Thread.currentThread().interrupt() }
    }

    /**
     * PARA LA PARTIDA MIENTRAS EL JUGADOR LEE: carta ampliada, pila abierta,
     * menu o ajustes.  El `holdWhileReading` del escritorio, con su mismo
     * ajuste (`pauseWhileReading`, encendido de fabrica).  Pedido desde
     * itch.io el 28-09-2026: *"when reading card or stack the game did not
     * pause, in the pc version this is already implemented"*.
     *
     * Duerme el hilo que emite el evento, que es el del motor: la IA se para
     * de verdad.  Y va ANTES de marcar sucio, asi que al cerrar la carta la
     * jugada se ve entrar en vez de encontrarsela hecha.  Las guardias son las
     * del escritorio:
     *  - en RED no: el invitado no tiene motor, y el anfitrion parado congela
     *    a los demas;
     *  - nunca en el hilo de interfaz ni en el de entrada: el primero es la
     *    pantalla, y por el segundo vuelve el motor cuando el propio jugador
     *    toca algo - dormirlo seria no poder ni cerrar la carta;
     *  - se suelta al acabar la partida y, pase lo que pase, a los cinco
     *    minutos: que un fallo nuestro no deje la partida parada para siempre.
     *
     * Se pregunta cada 50 ms en vez de esperar un aviso: quien cierra la carta
     * es el hilo de interfaz, y un aviso perdido seria la partida parada.
     */
    private fun esperarMientrasLee() {
        if (isNetGame || !MatchHub.jugadorLeyendo) return
        if (!forge.neo.android.ui.Ajustes.leerBool(forge.neo.NeoSettings.PAUSE_WHILE_READING, true)) return
        if (NeoThreads.isUiThread() || NeoThreads.isInputThread()) return
        val hasta = System.currentTimeMillis() + TOPE_DE_LECTURA_MS
        while (MatchHub.jugadorLeyendo && gameView?.isGameOver != true) {
            if (System.currentTimeMillis() > hasta) {
                Log.w(TAG, "la pausa por lectura lleva " + TOPE_DE_LECTURA_MS + " ms: se sigue igual")
                return
            }
            try {
                Thread.sleep(50L)
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
                return
            }
        }
    }

    /**
     * LOS DESTELLOS DE LO QUE SE ACABA DE RESOLVER (decision 412): lo lee el
     * jar en el hilo del motor y en el momento del aviso, que es el unico en
     * que se puede (`SpellImpact`), y se pinta en el de interfaz.
     */
    private fun destellos(evento: forge.game.event.GameEvent) {
        // Desde el motor, nunca el estado de Compose (decision 424): EfectosParaElMotor.
        if (evento !is forge.game.event.GameEventSpellResolved || !forge.neo.android.ui.EfectosParaElMotor.destellos) return
        val impacto = forge.neo.match.SpellImpact.read(gameView?.game, evento)
        Log.d(TAG, "destellos: " + (impacto ?: "nada") + " (" + evento.spell() + ")")
        // LOS HECHIZOS FAMOSOS (decision 454): solo si RESUELVE (este aviso no
        // llega contrarrestado) y solo hechizos.  Las quitadas, sobre su objetivo.
        val famoso = forge.neo.match.SpellSignature.of(
            forge.neo.match.SpellImpact.resolvingSpellName(gameView?.game, evento))
        if (famoso != forge.neo.match.SpellSignature.NONE) {
            val sobre = (impacto?.targets?.firstOrNull() as? forge.game.card.CardView)?.id
            if (!famoso.atTarget || sobre != null) {
                NeoThreads.runLater { forge.neo.android.ui.GolpeDeHechizo.pedir(famoso, sobre) }
            }
        }
        if (impacto == null) return
        val llegada = impacto.arrived
        NeoThreads.runLater {
            val sinEntrada = llegada != null && llegada.isCommander && forge.neo.android.ui.EntradaComandante.encendida
            forge.neo.android.ui.Destellos.pedir(impacto, sinEntrada)
        }
    }

    /**
     * TU COMANDANTE ACABA DE ENTRAR EN LA MESA (decision 413): lanzado o de
     * cualquier otra forma.  Solo el tuyo; el del rival ya lo cuenta el aviso.
     */
    private fun entradaComandante(evento: forge.game.event.GameEvent) {
        if (evento !is forge.game.event.GameEventCardChangeZone ||
            !forge.neo.android.ui.EfectosParaElMotor.entrada
        ) return
        val carta = evento.card() ?: return
        if (evento.to()?.zoneType() != forge.game.zone.ZoneType.Battlefield) return
        if (evento.from()?.zoneType() == forge.game.zone.ZoneType.Battlefield) return
        // De TODOS, no solo el tuyo (decision 418): el del rival dice de quien es.
        if (!carta.isCommander) return
        val mio = esMio(carta.controller) || esMio(carta.owner)
        val subtitulo = if (mio) null else forge.neo.android.ui.tr("Comandante de {0}", nombreDe(carta.controller ?: carta.owner))
        val elementos = forge.neo.android.ui.Destellos.elementosDe(carta.currentState?.colors)
        // Como se pinta va con el aviso: la mesa no trae el campo del rival que no estas mirando.
        val cara = breve(carta)
        Log.d(TAG, "entrada del comandante: " + carta)
        // Los famosos llevan firma (decision 422): Sephiroth, sus plumas.
        // Alguna solo si es tuyo (Atraxa, que es Sephiroth en FCA).
        val firma = forge.neo.match.CommanderSignature.of(carta, mio)
        NeoThreads.runLater { forge.neo.android.ui.EntradaComandante.pedir(carta.id, cara, elementos, subtitulo, firma) }
    }

    /**
     * LA CARTA QUE DEJA LA MESA (decision 844): adonde va dice como se va.  La que
     * muere se quema, la que se exilia se deshace en luz, la que vuelve a la mano
     * va hacia su duenyo y la que solo se gasta (un Tesoro) se apaga y ya.  Lo
     * pinta `Fantasmas` cuando el retrato llega sin ella.
     */
    private fun salida(evento: forge.game.event.GameEvent) {
        if (evento !is forge.game.event.GameEventCardChangeZone || !forge.neo.android.ui.EfectosParaElMotor.destellos) return
        val carta = evento.card() ?: return
        if (evento.from()?.zoneType() != forge.game.zone.ZoneType.Battlefield) return
        val como = forge.neo.match.ImpactMotion.exitTo(evento.to()?.zoneType(), carta) ?: return
        forge.neo.android.ui.Fantasmas.seVa(carta.id, como)
    }

    /**
     * LO QUE ACABA DE IR A LA PILA Y VA A TENER SU EFECTO AL RESOLVERSE (un
     * comandante, un hechizo famoso): sus dibujos se leen mientras espera.
     */
    private fun preparar(evento: forge.game.event.GameEvent) {
        if (evento !is forge.game.event.GameEventSpellAbilityCast) return
        val carta = evento.sa()?.takeIf { it.isSpell }?.hostCard ?: return
        val cara = carta.currentState ?: return
        if (carta.isCommander && forge.neo.android.ui.EfectosParaElMotor.entrada) {
            val elementos = forge.neo.android.ui.Destellos.elementosDe(cara.colors)
            val firma = forge.neo.match.CommanderSignature.of(carta, esMio(carta.controller) || esMio(carta.owner))
            NeoThreads.runLater { forge.neo.android.ui.EntradaComandante.preparar(elementos, firma) }
        }
        val famoso = forge.neo.match.SpellSignature.of(cara.name)
        if (famoso != forge.neo.match.SpellSignature.NONE && forge.neo.android.ui.EfectosParaElMotor.destellos) {
            NeoThreads.runLater { forge.neo.android.ui.GolpeDeHechizo.preparar(famoso) }
        }
    }

    /**
     * LA CARTA QUE ENTRA EN LA MESA VUELA DESDE DONDE ESTABA (decision 526;
     * Discord, 26-10-2026: *"a quick float to the board from the opponent's
     * hand, or from where I release my card"*).  De la mano o del stack a la
     * mesa; lo pinta [forge.neo.android.ui.VuelosDeEntrada].  Va con los
     * efectos: encendidos, sale; apagados, no.  Sin ajuste propio (Ana).
     */
    private fun vueloDeEntrada(evento: forge.game.event.GameEvent) {
        if (evento !is forge.game.event.GameEventCardChangeZone || !forge.neo.android.ui.EfectosParaElMotor.destellos) return
        val carta = evento.card() ?: return
        if (evento.to()?.zoneType() != forge.game.zone.ZoneType.Battlefield) return
        val de = evento.from()?.zoneType() ?: return
        if (de != forge.game.zone.ZoneType.Hand && de != forge.game.zone.ZoneType.Stack) return
        val duenyo = carta.controller ?: carta.owner
        val mia = esMio(duenyo)
        forge.neo.android.ui.EntradasEnVuelo.pedir(carta.id, de == forge.game.zone.ZoneType.Stack, mia, duenyo?.id ?: -1)
    }

    /** EL NUMERO DEL DANO (decision 424): sobre la carta o la chapa que lo recibe. */
    private fun dano(evento: forge.game.event.GameEvent) {
        if (!forge.neo.android.ui.EfectosParaElMotor.destellos) return
        when (evento) {
            is forge.game.event.GameEventCardDamaged -> {
                if (evento.amount() <= 0) return
                val s = evento.source()
                val combate = s != null && (s.isAttacking || s.isBlocking)
                val veneno = evento.type() == forge.game.event.GameEventCardDamaged.DamageType.M1M1Counters
                val clave = forge.neo.android.ui.ClaveDeMesa.Carta(evento.card().id)
                val cuanto = evento.amount()
                NeoThreads.runLater { forge.neo.android.ui.Destellos.dano(clave, cuanto, combate, veneno) }
            }
            is forge.game.event.GameEventPlayerDamaged -> {
                if (evento.amount() <= 0) return
                val clave = forge.neo.android.ui.ClaveDeMesa.Jugador(evento.target().id)
                val cuanto = evento.amount()
                val combate = evento.combat()
                val veneno = evento.infect()
                NeoThreads.runLater { forge.neo.android.ui.Destellos.dano(clave, cuanto, combate, veneno) }
            }
            else -> {}
        }
    }

    /** EL GOLPE DEL COMBATE (decision 418): quien hace el dano se lanza hacia su victima. */
    private fun golpe(evento: forge.game.event.GameEvent) {
        val (fuente, objetivo) = when (evento) {
            is forge.game.event.GameEventCardDamaged -> {
                val s = evento.source() ?: return
                if (evento.amount() <= 0 || !(s.isAttacking || s.isBlocking)) return
                s to forge.neo.android.ui.ClaveDeMesa.Carta(evento.card().id)
            }
            is forge.game.event.GameEventPlayerDamaged -> {
                val s = evento.source() ?: return
                if (!evento.combat() || evento.amount() <= 0) return
                s to forge.neo.android.ui.ClaveDeMesa.Jugador(evento.target().id)
            }
            else -> return
        }
        NeoThreads.runLater { forge.neo.android.ui.Golpes.pedir(fuente.id, objetivo) }
    }

    private class Orejas(private val ui: AndroidMatchUI) {
        @com.google.common.eventbus.Subscribe
        fun recibir(evento: forge.game.event.GameEvent) {
            try {
                // El tutorial, LO PRIMERO (decision 478): lo de detras puede
                // parar el hilo, y el paso se quedaria sin su evento.
                Tutorial.evento(evento)
                ui.esperarMientrasLee()
                ui.detalle?.sync(ui.gameView)
                ui.marcarSucio()
                ui.dados(evento)
                ui.destellos(evento)
                ui.entradaComandante(evento)
                ui.vueloDeEntrada(evento)
                ui.golpe(evento)
                ui.dano(evento)
                ui.salida(evento)
                ui.preparar(evento)
                ui.pausaDeLectura(evento)
                ui.ofrecerTerminarAlCaer()
            } catch (e: RuntimeException) {
                Log.e(TAG, "fallo atendiendo un evento del motor", e)
            }
        }
    }

    // ------------------------------------------------------------------
    // Los que hacen que se pueda ver la partida
    // ------------------------------------------------------------------

    /**
     * LAS ESTADISTICAS DE TUS PARTIDAS (decision 945): las graba `forge.neo.stats`
     * del jar, el mismo codigo que el escritorio.  Aqui solo se le dice de que modo es,
     * y lo dice QUIEN MONTA la partida: el nombre se queda escrito en el disco para
     * siempre y dos modos no se distinguen desde aqui (ver `StatsMode`).
     *
     * null = no se graba: un puzzle, el tutorial, mirar a las IA.
     */
    var modoStats: String? = null
    var formatoStats: forge.neo.match.NeoFormat? = null
    var mazoStats: forge.deck.Deck? = null
    /** En red, el formato y tu mazo se saben al abrirse la partida, no al crear la mesa. */
    var salaStats: (() -> Pair<forge.neo.match.NeoFormat?, forge.deck.Deck?>)? = null
    /** De invitado el motor esta en el otro aparato: solo se sabe como acabo. */
    private var invitadoStats: forge.neo.stats.JoinedGame? = null

    private fun apuntarEstadisticas(myPlayers: TrackableCollection<PlayerView>?) {
        invitadoStats = null
        MatchHub.reiniciando = false
        val modo = modoStats
        if (modo == null || isReplay || myPlayers?.size != 1) return
        runCatching {
            salaStats?.invoke()?.let { (f, m) -> formatoStats = f; mazoStats = m }
            val juego = gameView?.game
            if (juego == null) {
                if (isNetGame) invitadoStats = forge.neo.stats.JoinedGame()
                return
            }
            if (juego.rules.gameType == forge.game.GameType.Puzzle) return
            forge.neo.stats.GameRecorder.attach(
                juego, juego.getPlayer(myPlayers.first()), modo, formatoStats, mazoStats,
            ) { MatchHub.reiniciando }
        }.onFailure { Log.w(TAG, "esta partida no entra en las estadisticas", it) }
    }

    override fun openView(myPlayers: TrackableCollection<PlayerView>?) {
        Log.i(
            TAG,
            "partida abierta. Asientos locales: " +
                (myPlayers?.toString() ?: "(ninguno, modo observador)")
        )
        sinImplementar.set(0)
        // El "si a todo" de los "puedes" de dentro de un disparo es de UNA partida.
        siATodoEfecto.clear()
        // LA IA ATASCADA PENSANDO (Discord, 11-11-2026, Teval: el aro quieto y
        // nada pasa). El vigia del jar apunta en que se queda, a «Últimos
        // fallos», con su boton de copiar. Ver AiStallWatch.
        runCatching {
            val juego = gameView?.game
            if (juego != null && !isReplay) {
                forge.neo.match.AiStallWatch.watch({ forge.neo.match.AiStallWatch.gameLine(juego) }) { informe ->
                    RegistroDeFallos.ensenyar(RegistroDeFallos.anotar(RegistroDeFallos.Donde.IA, informe))
                }
            }
        }
        // El gancho del banquillo (decision 431), aqui y no en la mesa: la mesa
        // sale antes que la partida y desde ahi no llegaba nunca.
        if (Pruebas.banquilloDePrueba) Thread {
            repeat(20) {
                Thread.sleep(3000)
                if (probarBanquillo()) return@Thread
            }
        }.start()
        siguientePedida.set(false)
        dadosDePrueba()
        mensaje = ""
        mensajeSinContador = ""
        rondas = forge.neo.match.RoundCounter()
        // "Has caido" se pregunta una vez POR PARTIDA (decision 622).
        caidaOfrecida.set(false)
        // Las estadisticas del final (decision 402): las cuenta el jar
        // (GameStats, el mismo que el escritorio), escuchando la partida.
        runCatching { forge.neo.match.GameStats.attach(gameView?.game) }
        apuntarEstadisticas(myPlayers)
        // Y tu mano en el registro cada turno, si lo pides (decision 525, HandLog del jar).
        runCatching { forge.neo.match.HandLog.attach(gameView?.game) }
        // Lo que ya has visto de la mano de un rival (decision 932, KnownHand del jar).
        manoConocida = runCatching {
            if (isReplay) null else forge.neo.match.KnownHand.forGame(manoConocida, gameView?.game)
        }.getOrNull()
        // "Le afecta" en la carta ampliada (decision 485): de ESTA partida.
        runCatching { forge.neo.card.AffectedBy.setGame(gameView?.game) }
        // El arte de las fichas de tu mazo (decision 854).  TokenArt, del jar.
        runCatching {
            forge.neo.card.TokenArt.playIn(if (isReplay || myPlayers.isNullOrEmpty()) null else gameView?.game, myPlayers)
                .forEach { CardImages.quererFichaExacta(it) }
        }
        // Los colores de Cryptic Spires: el motor solo se los pregunta a la IA
        // (decision 538, itch.io 27-10-2026).  CircledColors, del jar.
        runCatching { forge.neo.match.CircledColors.watch(gameView?.game) }
        // En una mesa de cuatro de Ascenso, si caes se acaba la partida (decision
        // 539): Forge la seguiria entre las IA.  AscentTableEnd, del jar.
        if (ascenso || cerrarAlCaer) runCatching { forge.neo.ascent.AscentTableEnd.watch(gameView?.game) }
        // El registro detallado (decision 342), si el ajuste esta puesto.  Las
        // fases las apunta solo, con las paradas de quien juega el turno.  En
        // una repeticion no (decision 594): pisaria el de tu ultima partida.
        detalle = if (!isReplay && forge.neo.android.ui.Ajustes.leerBool(REGISTRO_DETALLADO, false)) {
            runCatching {
                forge.neo.match.DetailLog.open(gameView, false) { turno, fase ->
                    val mio = turno != null && runCatching { isLocalPlayer(turno) }.getOrDefault(false)
                    if (mio) synchronized(paradas) { fase in paradas }
                    else synchronized(paradasRival) { fase in paradasRival }
                }
            }.onFailure { Log.w(TAG, "el registro detallado no se ha podido abrir", it) }.getOrNull()
        } else {
            null
        }
        botones = Botones()
        cartasPorId.clear()
        autoPagos.set(0)

        // QUE UNA TIERRA DUAL PREGUNTE QUE COLOR DA.
        //
        // Reportado jugando en el escritorio: *"dos montanyas y una dual
        // rojo/verde, juego algo que pide rojo y verde, y la dual coge rojo
        // sola: ya no tengo verde en ningun lado"*.
        //
        // En Forge una dual es **una sola habilidad** (`Produced$ Combo R G`),
        // asi que `InputPayMana` la activa directa y nunca pasa por ningun
        // menu.  Antes de activarla apunta los colores que hacen falta, y ahi
        // va bien; lo que rompe es `ManaEffect`, que para el unico mana que
        // produce la tierra coge `colorsNeeded[0]` - y el orden es WUBRG, o sea
        // que el rojo gana siempre.  Con un solo color,
        // `PlayerControllerHuman.chooseColor` lo devuelve **sin preguntar**.
        //
        // `forge.neo.match.ManaColor` releva el controlador del asiento por uno
        // que ensancha esa lista a lo que la habilidad puede producir de verdad
        // (`AbilityManaPart.getComboColors`); a partir de ahi pregunta el motor,
        // con nuestro dialogo de elegir.  Es Java puro del escritorio y se
        // referencia tal cual, igual que `SafeAi`.
        //
        // Va aqui - en `openView` - y no en quien monta la partida, por el
        // principio 8: es el unico punto por el que pasan TODAS las partidas,
        // incluidos los duelos de la Aventura y los nodos de Ascenso.
        leerAjustesDeMesa()

        runCatching {
            if (forge.neo.match.ManaColor.install(gameController)) {
                Log.i(TAG, "ManaColor instalado: las duales preguntaran el color")
            }
        }.onFailure { Log.w(TAG, "ManaColor no se pudo instalar: " + it) }
        // HOT SEAT (decision 221): empieza delante el primero (el tuyo), cada
        // asiento con su ManaColor y con su propio envoltorio para que las
        // preguntas por dialogo giren la mesa hacia quien las contesta.
        frente = null
        cortinaDe = null
        val asientos = myPlayers?.toList().orEmpty()
        if (asientos.size > 1) {
            frente = asientos.first()
            Log.i(TAG, "hot seat: " + asientos.size + " personas en este aparato")
            for (asiento in asientos) {
                runCatching {
                    forge.neo.match.ManaColor.install(getGameController(asiento))
                    val dueno = getGameController(asiento) as? forge.player.PlayerControllerHuman
                    val sentado = dueno?.player?.controller as? forge.player.PlayerControllerHuman
                    sentado?.setGui(forge.neo.match.HotSeatGui.wrap(this, anfitrionHotSeat, asiento))
                }.onFailure { Log.w(TAG, "hot seat: no se pudo preparar " + asiento + ": " + it) }
            }
        }
        // TODO lo que tenga que valer para TODAS las partidas va aqui y no en
        // quien las lanza: es el principio 8 del escritorio, y el momento de
        // cumplirlo llego cuando aparecio el SEGUNDO camino que monta partidas
        // (mirar y jugar).  Con los ajustes en el lanzador, uno de los dos se
        // habria quedado con otros - que es el fallo exacto que el escritorio
        // documenta.
        ajustesDelMotor()
        // Primero las guardadas y DESPUES las del puzzle, que se anyaden.
        cargarParadasGuardadas()
        pararEnTodasSiEsPuzzle()
        engancharAlBus()
        MatchHub.asociarUi(this)
        mandarParadasAlAnfitrion()
        publicar()
        alAbrir?.invoke()
    }

    /**
     * EN UN PUZZLE SE PARA EN LAS TRECE FASES.
     *
     * Las cuatro paradas de fabrica son las de una partida normal, donde
     * saltarse el mantenimiento no cuesta nada porque hay treinta turnos mas.
     * **Un puzzle es lo contrario**: 345 de los 372 se resuelven en UN turno, y
     * la solucion puede pasar por activar algo en el paso de mantenimiento, en
     * el inicio de combate o en el final del turno.  Con las paradas normales,
     * esas fases se pasarian solas y el puzzle seria irresoluble - **sin dar
     * ningun error**: se veria como "aqui falta una carta".
     *
     * Va aqui - en `openView` - y no en `PuzzleMatch`, por el principio 8: es
     * el unico punto por el que pasan todas las partidas, y el dia que haya un
     * segundo camino que monte puzzles (el tutorial, que es un puzzle sin
     * objetivo) lo heredara sin tocar nada.
     *
     * Y se **anyaden**, no se fijan: el jugador puede quitar las que le
     * molesten tocando la regleta, igual que en cualquier otra partida.
     */
    /**
     * Las paradas que dejo puestas el jugador la ultima vez (decision 155).
     * `"-"` es NINGUNA (decision 752, Discord: *"every game resets my enemy
     * phase stop"*): una lista vacia se guardaba en blanco, y en blanco es
     * "las de fabrica", asi que quitarlas todas no se recordaba.  Mismo
     * convenio que el PC (`NeoMatchUI.loadStops`).
     */
    private fun cargarParadasGuardadas() {
        fun leer(clave: String): List<PhaseType>? {
            val texto = forge.neo.android.ui.Ajustes.leer(clave, "")
            if (texto.isBlank()) return null
            if (texto.trim() == "-") return emptyList()
            return texto.split(",").mapNotNull { runCatching { PhaseType.valueOf(it.trim()) }.getOrNull() }
        }
        leer(PARADAS_MIAS)?.let { l -> synchronized(paradas) { paradas.clear(); paradas.addAll(l) } }
        leer(PARADAS_RIVAL)?.let { l -> synchronized(paradasRival) { paradasRival.clear(); paradasRival.addAll(l) } }
    }

    private fun pararEnTodasSiEsPuzzle() {
        // Una leccion del tutorial va como puzzle, pero se juega un turno
        // normal: parar en las trece fases seria dar a OK trece veces.
        if (TutorialMatch.activo) return
        val tipo = runCatching { gameView?.gameType }.getOrNull() ?: return
        if (tipo != forge.game.GameType.Puzzle) return
        synchronized(paradas) { paradas.addAll(PhaseType.values().toList()) }
        synchronized(paradasRival) { paradasRival.addAll(PhaseType.values().toList()) }
        Log.i(TAG, "puzzle: paradas en todas las fases")
    }

    /**
     * Los ajustes que necesita CUALQUIER partida nuestra.
     *
     * Nada de `prefs.save()`: mueren con el proceso, y es a proposito - son
     * ajustes de ESTA partida, no preferencias del jugador.
     */
    private fun ajustesDelMotor() {
        val prefs = runCatching { FModel.getPreferences() }.getOrNull() ?: return

        // El tope de tiempo de la IA.  Sin esto cada decision puede irse a los
        // 5 s de fabrica, y una partida entera se convierte en varios minutos
        // de pantalla quieta.  Con 2 s se sigue jugando bien: la IA casi nunca
        // agota el tope.  HostedMatch.startGame() lo lee en cada partida.
        //
        // Sale de nuestro fichero de ajustes, igual que en el escritorio, pero
        // con 2 s de respaldo en vez de los 5 de Forge: **en una tablet cada
        // segundo de la IA se multiplica por tres cuando hay tres rivales**.
        prefs.setPref(
            ForgePreferences.FPref.MATCH_AI_TIMEOUT,
            runCatching {
                forge.neo.NeoSettings.getInt(forge.neo.NeoSettings.AI_TIMEOUT, 2)
            }.getOrDefault(2).toString(),
        )

        // ⚠️ **ESTO ES LO QUE HACE QUE EL TURNO DEL RIVAL NO SEA UNA SUCESION
        // DE OK**, y llevaba sin ponerse desde el principio.
        //
        // Con `YIELD_AUTO_PASS_NO_ACTIONS` el motor calcula por su cuenta si
        // puedes hacer algo (`AvailableActions`) y **solo te da la prioridad
        // cuando la respuesta es que si**.  Las paradas de fase (decision 36)
        // arreglaron la mitad del problema - dejar de parar en las trece
        // fases -, pero seguian parando en las cuatro aunque no tuvieras ni
        // una carta que jugar.  Con tres rivales eso son doce paradas por
        // ronda para no hacer nada en ninguna.
        //
        // El escritorio lo tiene puesto desde hace tiempo
        // (`NeoGame.applyEnginePrefs`) y aqui se habia quedado fuera.
        // Con paradas explicitas no saltarse la prioridad por carecer de acciones legales.
        //
        // ⚠️ DE FABRICA, ENCENDIDO (24-09-2026, decision 140).  Apagado, el
        // motor cruzaba TU turno entero si no podias hacer nada - sin tierras
        // en la mano, de enderezar al descarte sin parar ni una vez -, y eso se
        // vio en cuanto la 1.0 arranco con los ajustes de fabrica: *"no me deja
        // hacer nada en mi turno y se autopasa"*.
        prefs.setPref(ForgePreferences.FPref.YIELD_AUTO_PASS_NO_ACTIONS,
            !forge.neo.android.ui.Ajustes.leerBool(forge.neo.android.ui.Ajustes.SMART_PASS, true))
        // Y por eso "pasar todo hasta que mantenga un boton" aqui no la mira.
        forge.neo.match.HoldPriority.ignoresAutoPass = true

        // Y que el motor diga ademas CUALES taparia el boton "Auto": manda la
        // lista por el mismo camino que los resaltados, con el peso a 2.  Sin
        // esta preferencia manda la lista sin pesar y el plan no se distingue.
        prefs.setPref(ForgePreferences.FPref.UI_SHOW_AUTOTAP_PREVIEW, true)

        // Aviso antes de perder mana flotante al pasar prioridad.  Sin esto,
        // tocar una fuente de mana por error se come el mana en silencio al
        // cambiar de fase - y desde que la barra del jugador pinta la reserva
        // (decision 36), perderla sin avisar se nota el doble.
        prefs.setPref(ForgePreferences.FPref.UI_MANA_LOST_PROMPT, true)

        // LA REGLA DE MULLIGAN.  No es una preferencia de Forge: `MulliganService`
        // la lee de `StaticData.instance()`.  Se aplica aqui - en cada partida -
        // y no solo al arrancar, que es lo que hace que cambiarla se note sin
        // reiniciar.
        runCatching {
            forge.StaticData.instance().setMulliganRule(
                forge.neo.match.FriendlyMulligan.apply(
                    if (ascenso) forge.neo.match.FriendlyMulligan.ASCENT_RULE
                    else forge.neo.NeoSettings.get(
                        forge.neo.NeoSettings.MULLIGAN_RULE,
                        forge.neo.NeoSettings.MULLIGAN_RULE_DEFAULT,
                    )
                )
            )
        }
        if (ascenso) {
            Log.i(TAG, "Ascenso: mulligan " + forge.neo.match.FriendlyMulligan.ASCENT_RULE + " (el ajuste dice " +
                forge.neo.NeoSettings.get(forge.neo.NeoSettings.MULLIGAN_RULE, forge.neo.NeoSettings.MULLIGAN_RULE_DEFAULT) + ")")
        }

        pasoInteligente(prefs)

        // "QUE PUEDO HACER AHORA MISMO", y viene de fabrica APAGADO.
        //
        // Con esto encendido, PlayerControllerHuman recorre tus zonas y nos
        // manda por setWeaklySelectable lo que puedes jugar o activar en este
        // instante - durante un pago de mana, exactamente tus fuentes
        // disponibles.  Es trabajo que el motor ya hace y que sin esta linea no
        // llega: el escritorio lo tuvo apagado y luego encendido pero sin
        // pintarlo, que viene a ser lo mismo.
        prefs.setPref(ForgePreferences.FPref.UI_SHOW_ACTIONABLE_HIGHLIGHTS, true)

        // ⚠️ ESTE APAGA UN CUELGUE, no es una preferencia de gusto.
        //
        // Viene ENCENDIDO de fabrica, y con el encendido
        // `PlayerControllerHuman.useSelectCardsInput` decide que una carta que
        // este en la BIBLIOTECA (o en el cementerio, el exilio, el mando o el
        // banquillo) **se elige clicandola en su zona**, no por dialogo: monta
        // un `InputSelectEntitiesFromList` y se queda esperando un `selectCard`.
        //
        // El escritorio puede permitirselo porque tiene visores de zona. Aqui
        // `openZones` no abre nada todavia, asi que no hay NADA que tocar: el
        // hilo del motor se queda parado para siempre, sin dialogo y sin un
        // solo error.  Reportado jugando: *"jugue Evolving Wilds, la
        // sacrifique y no me salia para buscar la tierra basica"* - y lo mismo
        // pasaria con cualquier tutor, con recuperar del cementerio o con
        // elegir algo del exilio, que son cientos de cartas.
        //
        // Apagado, el motor cae a la otra rama - mano y campo de batalla - que
        // es justo lo que SI sabemos pintar y tocar (`setSelectables` +
        // `tocarCarta`), y todo lo demas pasa por `chooseSingleEntityForEffect`,
        // o sea por el dialogo de elegir.  El puerto de libgdx llega al mismo
        // sitio por otro camino: devuelve `isLibgdxPort() = true`, y a nosotros
        // eso nos vale false a proposito (ver las trampas conocidas).
        //
        // Se revierte el dia que haya visor de zonas, y no antes.
        prefs.setPref(ForgePreferences.FPref.UI_SELECT_FROM_CARD_DISPLAYS, false)

        // Se dejan dichos en el registro.  Son ajustes que cambian COMO
        // pregunta el motor, y cuando uno no se aplica el sintoma es una
        // partida que se para sin decir nada - o sea justo lo que no se puede
        // diagnosticar sin saber con que ajustes se estaba jugando.
        Log.i(
            TAG,
            "ajustes: timeout=" + prefs.getPref(ForgePreferences.FPref.MATCH_AI_TIMEOUT) +
                " highlights=" + prefs.getPrefBoolean(ForgePreferences.FPref.UI_SHOW_ACTIONABLE_HIGHLIGHTS) +
                " selectFromDisplays=" + prefs.getPrefBoolean(ForgePreferences.FPref.UI_SELECT_FROM_CARD_DISPLAYS) +
                " autoPass=" + prefs.getPrefBoolean(ForgePreferences.FPref.YIELD_AUTO_PASS_NO_ACTIONS) +
                " pasoInteligente=" + prefs.getPrefBoolean(ForgePreferences.FPref.YIELD_AUTO_PASS_RESPECTS_INTERRUPTS)
        )
    }

    /**
     * QUE EL PASE AUTOMATICO SE PARE CUANDO PASA ALGO QUE TE IMPORTA.
     *
     * **Esto no lo programamos nosotros.**  Forge trae el sistema entero en
     * `YieldController`, y quien dispara las interrupciones es su
     * `FControlGameEventHandler`, que `HostedMatch` ya suscribe al bus de cada
     * partida.  Aqui solo se encienden preferencias: cero logica nuestra.
     *
     * El interruptor maestro es `YIELD_AUTO_PASS_RESPECTS_INTERRUPTS`: sin el,
     * las seis `YIELD_INTERRUPT_ON_*` **no hacen absolutamente nada**.
     *
     * ⚠️ Se escriben **siempre las seis**, tambien al apagar: si solo se
     * escribieran las del nivel elegido, bajar de "todo" a "poco" dejaria
     * encendidas las de antes y el ajuste mentiria.
     *
     * ⚠️ Y **apagado NO es "las seis a false"**: es dejarlas como vienen de
     * fabrica, que en Forge son ATTACKERS y OPPONENT_SPELL en **true**.
     * Forzarlas a false cambiaria el comportamiento de quien no ha tocado nada.
     */
    /**
     * Los ajustes de mesa, leidos UNA vez por partida.
     *
     * Se leen en `openView` y no en cada retrato: `NeoSettings` cachea, pero
     * preguntarle sesenta veces por segundo por algo que no puede cambiar a
     * mitad de partida es trabajo tirado.
     */
    @Volatile
    private var apilarFichas: Boolean = true

    /** Las tierras por el mana que dan (decision 762), apagado de fabrica. */
    @Volatile
    private var tierrasPorMana: Boolean = false

    @Volatile
    private var soloArte: Boolean = true
    private var sinNombres: Boolean = false
    private var nombreEncima: Boolean = false
    private var marcoDeColor: Boolean = true
    private var nombresEnMano: Boolean = true
    /** Decision 891. */
    private var manoEnAbanico: Boolean = true

    @Volatile
    private var pagoAutomatico: Boolean = true

    @Volatile
    private var confirmarCombate: Boolean = true

    /** Juntar en la pila los disparos iguales seguidos (decision 274). */
    @Volatile
    private var juntarPila: Boolean = true

    /**
     * Los ajustes se han cambiado CON LA PARTIDA EN MARCHA, desde el menu de la
     * mesa.  Los de la mesa se releen y se repinta: sin esto, apagar el pago
     * automatico no hacia nada hasta la partida siguiente, y el ajuste parecia
     * roto.  Los que el motor coge al empezar (paradas, IA) siguen diciendo
     * en su texto que se aplican en la siguiente.
     */
    internal fun releerAjustes() {
        leerAjustesDeMesa()
        marcarSucio()
    }

    private fun leerAjustesDeMesa() {
        juntarPila = runCatching { forge.neo.NeoSettings.groupStack() }.getOrDefault(true)
        apilarFichas = runCatching {
            forge.neo.NeoSettings.getBool(forge.neo.NeoSettings.STACK_CARDS, true)
        }.getOrDefault(true)
        tierrasPorMana = runCatching { forge.neo.NeoSettings.stackLandsByMana() }.getOrDefault(false)
        // Se guarda como NUMERO y no como si/no a proposito: en Ajustes son dos
        // opciones con nombre ("Solo el arte" / "La carta entera"), que se
        // entienden sin tener que adivinar que quiere decir "si".
        soloArte = runCatching {
            forge.neo.NeoSettings.getInt(forge.neo.android.ui.Ajustes.MESA_SOLO_ARTE, 1) == 1
        }.getOrDefault(true)
        // Donde va el nombre (decision 596), con lo que dijera el ajuste de
        // antes (decision 436) si todavia no se ha elegido.
        val lugar = forge.neo.android.ui.Ajustes.lugarDelNombre()
        sinNombres = lugar == forge.neo.android.ui.Ajustes.NOMBRE_NINGUNO
        nombreEncima = lugar == forge.neo.android.ui.Ajustes.NOMBRE_ENCIMA_DEL_ARTE
        marcoDeColor = runCatching {
            forge.neo.NeoSettings.getBool(forge.neo.android.ui.Ajustes.MESA_MARCO_DE_COLOR, true)
        }.getOrDefault(true)
        nombresEnMano = runCatching {
            forge.neo.NeoSettings.getBool(forge.neo.android.ui.Ajustes.MANO_NOMBRES, true)
        }.getOrDefault(true)
        manoEnAbanico = runCatching {
            forge.neo.NeoSettings.getBool(forge.neo.android.ui.Ajustes.MANO_ABANICO, true)
        }.getOrDefault(true)
        // ⚠️ En Android viene ENCENDIDO y en el escritorio apagado, y es una
        // diferencia a proposito: alli pagar a mano es clicar tierras con el
        // raton, y aqui es tocarlas de una en una en una pantalla donde ya
        // cuesta acertar.  Quien lo quiera a mano lo apaga en Ajustes.
        pagoAutomatico = runCatching {
            forge.neo.NeoSettings.getBool(forge.neo.NeoSettings.AUTO_MANA, true)
        }.getOrDefault(true)
        // Encendido de fabrica: saltarse el combate sin querer cuesta la
        // partida, y el precio de equivocarse al reves es un toque de mas una
        // vez por turno.
        confirmarCombate = runCatching {
            forge.neo.NeoSettings.getBool(forge.neo.android.ui.Ajustes.CONFIRMAR_COMBATE, true)
        }.getOrDefault(true)
        tocarMesaActua = runCatching {
            forge.neo.NeoSettings.getBool(forge.neo.android.ui.Ajustes.TOCAR_MESA_ACTUA, false)
        }.getOrDefault(false)
    }

    @Volatile
    private var tocarMesaActua: Boolean = false

    private fun pasoInteligente(prefs: ForgePreferences) {
        val on = runCatching {
            forge.neo.NeoSettings.getBool(forge.neo.NeoSettings.SMART_PASS, true)
        }.getOrDefault(true)
        val nivel = runCatching { forge.neo.NeoSettings.smartPassLevel() }.getOrDefault(0)

        prefs.setPref(ForgePreferences.FPref.YIELD_AUTO_PASS_RESPECTS_INTERRUPTS, on)
        // Las dos que Forge trae encendidas: te atacan, o el rival lanza algo.
        // Son las que cortan "Fin de turno", y tienen su ajuste (decision 444).
        val corta = runCatching { forge.neo.NeoSettings.endTurnInterrupts() }.getOrDefault(true)
        prefs.setPref(ForgePreferences.FPref.YIELD_INTERRUPT_ON_ATTACKERS, corta)
        prefs.setPref(ForgePreferences.FPref.YIELD_INTERRUPT_ON_OPPONENT_SPELL, corta)
        // Nivel 1: lo que te apunta a ti o a lo tuyo, y los barridos.
        prefs.setPref(ForgePreferences.FPref.YIELD_INTERRUPT_ON_TARGETING, on && nivel >= 1)
        prefs.setPref(ForgePreferences.FPref.YIELD_INTERRUPT_ON_MASS_REMOVAL, on && nivel >= 1)
        // Nivel 2: cada disparo y cada revelacion.  Es mucho parar.
        prefs.setPref(ForgePreferences.FPref.YIELD_INTERRUPT_ON_TRIGGERS, on && nivel >= 2)
        prefs.setPref(ForgePreferences.FPref.YIELD_INTERRUPT_ON_REVEAL, on && nivel >= 2)
    }

    // El motor dice que cartas espera que elijas, y que cartas PODRIAS usar.
    // Las dos cosas llegaban y se tiraban; pintarlas es la mitad de saber que
    // se espera de ti.  Se llama a super antes: quien guarda la lista es
    // AbstractGuiGame, nosotros solo pedimos un retrato nuevo.

    // Desde Forge #12259 (17-10-2026) llega TODO junto en cada cambio: las
    // cartas elegibles con su minimo y maximo, los objetivos y lo ya elegido.
    // Antes eran `setSelectables` (al abrir), `setHighlighted` (cada marca) y
    // `clearSelectables` (al cerrar).  Asi que lo de "al abrir" se hace cuando
    // cambian las cartas elegibles, y lo de "al cerrar", cuando se quedan en
    // nada (como `CMatchUI.setSelection` y `NeoMatchUI.setSelection`).
    override fun setSelection(nueva: forge.gamemodes.match.Selection) {
        val antes = getSelection()
        super.setSelection(nueva)
        resaltadoCambiado()
        if (antes.cards() != nueva.cards()) {
            if (nueva.cards().isEmpty()) {
                // Se acabo la eleccion: se cierra lo que abrio ella (lo que antes
                // hacian `restoreOldZones` / `hideZones`).
                if (zonaDeLaEleccion) {
                    zonaDeLaEleccion = false
                    zonaDelMotor = null
                    zonasDelMotor = emptyList()
                }
            } else {
                abrirZonasDeLaEleccion(nueva.cards(), nueva.max())
            }
        }
        marcarSucio()
        // DE INVITADO EN RED, los objetivos del STACK (decision 483, Discord:
        // solo el anfitrion podia contrarrestar).  El anfitrion pregunta por su
        // ProtocolGuiGame, cuyo canPickStackTargets es true SIEMPRE, y espera
        // que se toque la entrada en el stack.  Aqui se pregunta con el dialogo
        // de siempre y la respuesta va como ese toque: pickStackItem.
        if (interactivo() && nueva.offersStackItems() && !antes.offersStackItems()) {
            preguntarObjetivosDelStack(nueva)
        }
        // Y los botones de esta pregunta, si llegaron antes.
        val pregunta = preguntaActual()
        seleccionDe = pregunta
        if (pregunta != null) soltarBotonesPronto(pregunta)
    }

    /**
     * Elegir en el dialogo las entradas del stack que ofrece la pregunta y
     * mandarlas como si se hubieran tocado (decision 483).  En su propio hilo:
     * el dialogo espera al jugador.  Elegir una cierra la pregunta si era de
     * una; vacio es Cancelar, y si era obligatoria se vuelve a ofrecer.  Si
     * tambien vale una carta de la mesa (Chaoslace), vacio es "elijo en la mesa".
     */
    private fun preguntarObjetivosDelStack(sel: forge.gamemodes.match.Selection) {
        val ofrecidas = sel.targets().filterIsInstance<forge.game.spellability.StackItemView>()
            .filter { it !in sel.chosen() }
        if (ofrecidas.isEmpty()) return
        val titulo = ultimoMensaje.ifBlank { forge.neo.NeoText.get("pick.ask.title") }
        Thread({
            val elegidas = elegir(titulo, ofrecidas, 0, 1).orEmpty()
            if (elegidas.isEmpty()) {
                if (sel.cards().isNotEmpty()) return@Thread
                enElMotor("cancelar objetivo del stack") { it.selectButtonCancel() }
                Thread.sleep(600)
                val ahora = getSelection()
                if (ahora.offersStackItems() && ahora.targets() == sel.targets()) preguntarObjetivosDelStack(ahora)
                return@Thread
            }
            for (si in elegidas) enElMotor("objetivo del stack " + si.id) { pickStackItem(si) }
        }, "neo-stack-targets").apply { isDaemon = true }.start()
    }

    /**
     * Lo resaltado ("podrias jugar esto") llega dentro de la seleccion desde
     * Forge #12414 (25-10-2026); antes tenia su `setWeaklySelectable` /
     * `clearWeaklySelectable`.  `setOverlooked` lo pone `SafeActions.Guarded`
     * justo antes, en la misma llamada del prompt; una seleccion que llega sin
     * ella (otro prompt, o el que acaba) lo borra, como el `clear` de antes.
     */
    private fun resaltadoCambiado() {
        if (!porGirarRecien) idsPorGirar = emptySet()
        porGirarRecien = false
        marcarSucio()
    }

    @Volatile
    private var porGirarRecien = false

    /**
     * Lo que se puede lanzar pagando con artefactos o criaturas girados
     * (improvisar, convocar) y el motor no marca: lo estima la IA y la IA no
     * los cuenta.  Lo dice `SafeActions.Guarded` despues de cada resaltado del
     * motor, igual que en el escritorio (ver `forge.neo.match.TapToPay`).
     */
    override fun setOverlooked(cards: Collection<CardView>) {
        porGirarRecien = true
        val ids = cards.map { it.id }.toSet()
        if (ids == idsPorGirar) return
        idsPorGirar = ids
        marcarSucio()
    }

    @Volatile
    private var idsPorGirar: Set<Int> = emptySet()

    /**
     * LO QUE GIRARIA "AUTO", CON LA CARTA AUN BAJO EL DEDO (Discord,
     * 29-10-2026, con un video del Forge de movil: *"we can display the mana
     * payment method as soon as the card is selected"*).  Forge lo ensenya en
     * el pago, y con el pago automatico aqui ni se llega a ver; asi se ve antes
     * de soltar la carta en la mesa, y si no gusta se giran a mano las buenas.
     *
     * El calculo es el del escritorio (`forge.neo.match.TapPreview`, en el
     * jar): el mismo de Forge, y sin prevision cuando no se sabe (X, costes
     * opcionales, escavar...).  Va al final de la cola del hilo de interfaz,
     * donde Forge calcula la suya (decision 520), y con un respiro: al
     * deslizar por la mano solo cuenta la carta en la que te paras.
     */
    internal fun preverPago(id: Int?) {
        val turno = ++turnoPrevision
        if (id == null) {
            if (idsPorPagar.isNotEmpty() || costeDepende) {
                idsPorPagar = emptySet()
                costeDepende = false
                marcarSucio()
            }
            return
        }
        NeoThreads.alFinalDeLaCola(120L) {
            if (turno != turnoPrevision) return@alFinalDeLaCola
            val carta = cartasPorId[id]
            val control = gameController
            val previa = if (carta != null && control is forge.player.PlayerControllerHuman &&
                control.inputQueue.input is forge.gamemodes.match.input.InputPassPriority
            ) {
                forge.neo.match.TapPreview.of(gameView, carta)
            } else {
                null
            }
            val ids = previa?.ids() ?: emptySet()
            // "Depende de lo que elijas" (decision 584): una X, escavar...
            val depende = previa?.kind() == forge.neo.match.TapPreview.Kind.CHOICE
            if (ids != idsPorPagar || depende != costeDepende) {
                idsPorPagar = ids
                costeDepende = depende
                marcarSucio()
            }
        }
    }

    @Volatile
    private var idsPorPagar: Set<Int> = emptySet()

    /** La carta bajo el dedo no tiene prevision porque el coste depende de una eleccion (decision 584). */
    @Volatile
    private var costeDepende = false

    @Volatile
    private var turnoPrevision = 0

    override fun updateCurrentPlayer(player: PlayerView?) {
        // HOT SEAT: se gira la mesa hacia quien decide, pero no en el acto.
        // El pase automatico contesta en milisegundos cuando no tienes nada
        // que hacer, y girar en cada pase haria saltar la cortina sin parar.
        // Si a los 300 ms sigue siendo el, es que de verdad le toca.
        if (player != null && hotSeat()) {
            val f = frente
            if (f == null || f.id != player.id) {
                val peticion = peticionFrente.incrementAndGet()
                MatchHub.programar(300L, Runnable {
                    val ahora = currentPlayer
                    val antes = frente
                    if (peticion == peticionFrente.get() && ahora != null && ahora.id == player.id &&
                        (antes == null || antes.id != player.id)
                    ) cambiarFrente(player)
                })
            }
        }
        marcarSucio()
    }

    // ---------------------------------------------------------------------
    //  HOT SEAT: varias personas en el mismo aparato (decision 221)
    // ---------------------------------------------------------------------
    //
    // itch.io, 04-10-2026: *"Is there a way to play against yourself on
    // Android? ... Forge allows for setting up all players in a match to
    // human"*.  El motor ya sabe: una interfaz para todos los asientos humanos
    // (MatchLauncher), y `InputProxy` le dice en cada pregunta de quien es
    // (`setCurrentPlayer`).  Lo que faltaba era nuestro: la mesa daba por hecho
    // UN jugador local, siempre abajo.  Ahora abajo esta "el de delante", que
    // sigue a quien decide, y al cambiar sale una cortina.  Lo mismo que el
    // escritorio (`NeoMatchUI`), y los dialogos giran la mesa con el mismo
    // envoltorio por asiento (`forge.neo.match.HotSeatGui`, por el jar).

    /** El asiento que tiene la mesa delante.  Null fuera de un hot seat. */
    @Volatile
    private var frente: PlayerView? = null

    /** A quien se le pide que coja el aparato, o null si no hay cortina. */
    @Volatile
    private var cortinaDe: String? = null

    /** Cada cambio pedido: el que llega tarde no pisa al nuevo. */
    private val peticionFrente = java.util.concurrent.atomic.AtomicInteger()

    /** Si hay varias personas jugando en este aparato. */
    /**
     * Si la partida la ha ganado tu lado, por equipos (decision 605): seguir en
     * pie al final, o que siga en pie un aliado.  Lo mismo que el escritorio
     * (`NeoMatchUI`), y los aliados se le preguntan al motor (`NeoTeams.isAlly`).
     */
    fun ganaMiLado(gv: forge.game.GameView?): Boolean = runCatching {
        if (gv == null || forge.neo.match.NeoTeams.winningTeam(gv) < 0) return@runCatching false
        val yo = localPlayers.orEmpty()
        yo.any { p ->
            !p.hasLost || gv.players.any { o -> forge.neo.match.NeoTeams.isAlly(p, o) && !o.hasLost }
        }
    }.getOrDefault(false)

    private fun hotSeat(): Boolean = runCatching { (localPlayers?.size ?: 0) > 1 }.getOrDefault(false)

    private fun delante(): PlayerView? = if (hotSeat()) frente else null

    /**
     * Si este jugador es "el que juega ahora".  Fuera de un hot seat es
     * exactamente `isLocalPlayer`; dentro, solo el de delante.
     */
    // TU BIBLIOTECA, AUNQUE PIERDAS (decision 657, como el escritorio:
    // NeoMatchUI.libraryToShow).  A varios, quien pierde se va de la partida
    // con todas sus cartas (regla 800.4a) y al acabar no queda biblioteca.
    // Sin coste: el motor crea una lista NUEVA en cada cambio de la zona, asi
    // que basta con quedarse con la ultima mientras seguias vivo - una
    // asignacion por refresco, nada de copiar cartas.
    @Volatile private var bibliotecaAntesDePerder: Iterable<CardView>? = null

    /** La de arriba de tu mazo, sostenida si el motor la tapa un instante (decision 764). */
    private val cimaFija = forge.neo.match.TopCardHold()
    private val cimaPorMirar = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * Sostenida sin verla: otro retrato pasado el margen, por si de verdad ya no
     * se ve y no se repinta nada mas (se quedaria a la vista).
     */
    private fun volverAMirarLaCima() {
        if (!cimaPorMirar.compareAndSet(false, true)) return
        MatchHub.programar(forge.neo.match.TopCardHold.GRACE_MS + 100L, Runnable {
            cimaPorMirar.set(false)
            marcarSucio()
        })
    }

    private fun anotarBiblioteca(p: PlayerView) {
        val gv = gameView ?: return
        if (p.hasLost || gv.isGameOver || gv.game == null) return
        p.getCards(ZoneType.Library)?.let { bibliotecaAntesDePerder = it }
    }

    private fun partidaAcabadaYMia(p: PlayerView): Boolean {
        val gv = gameView ?: return false
        return gv.isGameOver && gv.game != null && esMio(p)
    }

    private fun ensenyaLaDeAntes(p: PlayerView): Boolean =
        bibliotecaAntesDePerder != null && p.getZoneSize(ZoneType.Library) == 0 && partidaAcabadaYMia(p)

    private fun bibliotecaQueSeEnsenya(p: PlayerView): Iterable<CardView>? =
        if (ensenyaLaDeAntes(p)) bibliotecaAntesDePerder else p.getCards(ZoneType.Library)

    private fun tamanyoBibliotecaQueSeEnsenya(p: PlayerView): Int =
        if (ensenyaLaDeAntes(p)) bibliotecaAntesDePerder?.count() ?: 0 else p.getZoneSize(ZoneType.Library)

    /**
     * Si el turno es tuyo: tuyo, o en Two-Headed Giant (decision 687) de tu
     * equipo, que lo juega entero.  Sin 2HG es `esMio(gv.playerTurn)`.
     */
    private fun turnoDeMiEquipo(gv: forge.game.GameView): Boolean {
        val turno = gv.playerTurn ?: return false
        if (esMio(turno)) return true
        return gv.players.orEmpty().any { esMio(it) && it.sharesTeamWith(turno) }
    }

    private fun esMio(p: PlayerView?): Boolean {
        if (p == null) return false
        if (!hotSeat()) return runCatching { isLocalPlayer(p) }.getOrDefault(false)
        val f = frente ?: return false
        return f.id == p.id
    }

    /** Quien va abajo: el de delante, tu asiento, o el primero si solo miras. */
    private fun abajoDe(todos: Iterable<PlayerView>): PlayerView? {
        val d = delante()
        if (d != null) todos.firstOrNull { it.id == d.id }?.let { return it }
        return todos.firstOrNull { isLocalPlayer(it) } ?: todos.firstOrNull()
    }

    /** La vista viva de un jugador (la de la partida en curso). */
    private fun vivoDe(p: PlayerView): PlayerView =
        gameView?.players?.firstOrNull { it.id == p.id } ?: p

    private fun cambiarFrente(asiento: PlayerView) {
        frente = asiento
        // Quien juega por los dos la puede quitar en Ajustes (decision 956).
        cortinaDe = if (forge.neo.NeoSettings.hotSeatCurtain()) vivoDe(asiento).name else null
        Log.i(TAG, "hot seat: delante " + vivoDe(asiento).name)
        // El "Te toca / Juega X" se escribio al llegar la pregunta, 300 ms
        // ANTES de girar la mesa: con el de antes delante.  Se rehace, o la
        // persona que coge el movil lee "Te toca" en el turno del otro.
        if (ultimoRutinario) {
            mensaje = (forge.neo.EngineText.prompt(promptRutinario()) + sufijoElegidas()).trim()
        }
        marcarSucio()
    }

    /** Si lo que hay en el cartel es el volcado rutinario de prioridad. */
    @Volatile
    private var ultimoRutinario = false
    /** El ultimo mensaje del motor: para reconocer "Usar la habilidad disparada de X?" (decision 471). */
    private var ultimoMensaje: String = ""

    /** Lo pide el envoltorio de un asiento antes de preguntarle algo. */
    internal fun traerAlFrente(asiento: PlayerView?) {
        if (asiento == null || !hotSeat()) return
        val f = frente
        if (f != null && f.id == asiento.id) return
        peticionFrente.incrementAndGet()
        cambiarFrente(asiento)
    }

    /** "Soy X, seguir": se quita la cortina. */
    internal fun quitarCortina() {
        cortinaDe = null
        marcarSucio()
    }

    private val anfitrionHotSeat = object : forge.neo.match.HotSeatGui.Host {
        override fun bringToFront(seat: PlayerView?) = traerAlFrente(seat)

        override fun isUiSetToSkipPhaseFor(asking: PlayerView?, turn: PlayerView?, phase: PhaseType?): Boolean {
            if (phase == null) return false
            if (!hotSeat() || asking == null) return isUiSetToSkipPhase(turn, phase)
            // Two-Headed Giant (decision 687): el turno del equipo es el tuyo.
            val mio = turn == null || turn.id == asking.id || asking.sharesTeamWith(turn)
            return !(if (mio) paradas else paradasRival).contains(phase)
        }
    }

    /**
     * Lo que se ve de una carta: con varias personas, solo lo que puede ver el
     * de delante (si no, el morfo de una se le ensenyaba a la otra).
     */
    override fun mayView(c: CardView?): Boolean {
        // Lo que ya te ha ensenyado de su mano (Thoughtseize), como en Arena (decision 932).
        if (manoConocida?.knows(c) == true && !hotSeat()) return true
        // TU BIBLIOTECA, boca arriba al acabar (decision 590, como el
        // escritorio): con la partida terminada ya no es informacion oculta.
        // Solo la tuya, y no en red de invitado (sin `Game`: no tiene sus cartas).
        if (c != null && c.zone == ZoneType.Library) {
            val gv = gameView
            if (gv != null && gv.isGameOver && gv.game != null) {
                val yo = runCatching { localPlayers?.firstOrNull() }.getOrNull()
                if (yo != null && yo == c.owner) return true
            }
        }
        // Y la de antes de perder (decision 657): esas cartas ya no estan en
        // ninguna zona.
        if (c != null) {
            val yo = runCatching { localPlayers?.firstOrNull() }.getOrNull()
            val antes = bibliotecaAntesDePerder
            if (yo != null && yo == c.owner && antes is Collection<*> && ensenyaLaDeAntes(yo) && antes.contains(c)) {
                return true
            }
        }
        // LA MANO DE TU ALIADO, a la vista (decision 497, como el escritorio):
        // por equipos el companyero te ensenya lo que lleva.  La vista llega
        // entera (tambien en red) y solo la tapaba la interfaz; solo la mano y
        // solo aliados de verdad (NeoTeams pregunta al motor).  Sale por donde
        // ya salia la mano revelada de un rival (`RevealedHand`, decision 260).
        if (c != null && c.zone == ZoneType.Hand) {
            val yo = runCatching { delante()?.let { vivoDe(it) } ?: localPlayers?.firstOrNull() }.getOrNull()
            if (forge.neo.match.NeoTeams.isAlly(yo, c.controller)) return true
        }
        val f = frente
        if (c == null || f == null || !hotSeat()) return super.mayView(c)
        if (gameController?.mayLookAtAllCards() == true) return true
        return c.canBeShownToAny(listOf(vivoDe(f)))
    }

    override fun mayFlip(cv: CardView?): Boolean {
        val todo = super.mayFlip(cv)
        val f = frente
        if (!todo || f == null || !hotSeat() || cv == null || !cv.isFaceDown) return todo
        return cv.canFaceDownBeShownToAny(listOf(vivoDe(f)))
    }

    override fun setCard(card: CardView?) {
        // De que carta viene la pregunta que llega ahora (decision 393, Archangel
        // of Strife: "War" o "Peace" sin la carta).  Como el escritorio.
        // Solo si avisa el HILO DE LA PARTIDA (decision 841): desde la interfaz es
        // el input que se pinta («¿Lanzarla?», que avisa DESPUES de su texto), y
        // guardada aqui la heredaba la siguiente eleccion sin carta: el modo del
        // rasgo de Henzie en Rogue con la imagen de Descendants' Path.
        if (NeoThreads.isUiThread()) {
            cartaQuePregunta = null
            return
        }
        cartaQuePregunta = card
        cartaQuePreguntaEn = System.currentTimeMillis()
        marcarSucio()
    }

    /**
     * LAS CARTAS DE UNA PREGUNTA DE SI/NO (decision 760, Forge #13114).
     *
     * Desde ese cambio, «¿Quieres copiar X?», «¿Ganar el control de X?», Strip
     * Mine... ya no ponen X en la pregunta: ponen la carta que origina el efecto
     * y mandan las afectadas aparte, por aqui, para una rejilla que no tenemos.
     * Sin esto el cartel ensenyaba el Clone en vez de lo que copia.  Se pone la
     * primera afectada en el cartel, que es lo que habia antes.  Llega justo
     * despues de [showPromptMessage], asi que pisa a la de origen.
     */
    override fun showAffectedCards(owner: PlayerView?, host: CardView?, affected: MutableList<CardView>?, question: String?) {
        val primera = affected?.firstOrNull() ?: return
        runCatching { breve(primera) }.getOrNull()?.takeIf { it.nombre.isNotBlank() }?.let {
            cartaDelPrompt = it
            marcarSucio()
        }
    }

    @Volatile private var cartaQuePregunta: CardView? = null
    @Volatile private var cartaQuePreguntaEn: Long = 0L

    /** La carta de [setCard] si la pregunta llega enseguida (4 s); se gasta. */
    private fun tomarCartaQuePregunta(): CardView? {
        val c = cartaQuePregunta
        cartaQuePregunta = null
        return c?.takeIf { System.currentTimeMillis() - cartaQuePreguntaEn < 4000 }
    }

    override fun setPanelSelection(card: CardView?) = marcarSucio()

    override fun showCombat() = marcarSucio()

    /**
     * Una moneda que se ve caer (decision 291): el sorteo de quien empieza y
     * las cartas que lanzan monedas.  Forge lo llama desde el 10-10-2026 con el
     * texto ya compuesto ("Has ganado el sorteo", "IA-1 ha sacado cara").  Se
     * espera a que caiga, como hace el movil de Forge, para que no cuente algo
     * que ya ha pasado varias jugadas atras; desde el hilo principal no se
     * espera nunca.  El escritorio hace lo mismo (`NeoMatchUI.showCoinFlip`).
     */
    override fun showCoinFlip(heads: Boolean, caption: String?, waitForTap: Boolean) {
        Log.i(TAG, "Moneda: " + caption + " (" + (if (heads) "cara" else "cruz") + ")")
        if (!interactivo()) return
        val palabras = runCatching { forge.util.Localizer.getInstance() }.getOrNull() ?: return
        MatchHub.lanzarMoneda(MatchHub.Moneda(
            id = System.nanoTime(),
            cara = heads,
            texto = caption.orEmpty(),
            palabraCara = palabras.getMessage("lblHeads"),
            palabraCruz = palabras.getMessage("lblTails"),
        ))
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return
        // Lo que dura la moneda en pantalla (Moneda.kt), con un poco de aire.
        try {
            Thread.sleep(1700)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    /**
     * LOS DADOS DE UNA CARTA QUE LOS TIRA (decision 300).  Discord, 11-10-2026
     * (Minty, con Mad Science Fair Project): *"A visual dice roll (toggle?) or
     * toast that shows us the dice roll for dice cards"*.  Llega por el bus de
     * la partida, en el hilo del motor y justo al tirar, y se espera a que
     * caigan para que lo que la carta pregunte despues salga detras.  El
     * escritorio igual (`NeoMatchUI.showDiceRoll`).
     *
     * QUIEN TIRA no lo dice el evento, pero el motor cuenta las tiradas de cada
     * jugador (`Player.roll()`) entre el primer `GameEventRollDie` y el
     * `GameEventRollDice`: el que ha subido es el que tira.
     */
    private var tiradasAntes: Map<Int, Int>? = null

    internal fun dados(evento: forge.game.event.GameEvent) {
        when (evento) {
            is forge.game.event.GameEventRollDie -> {
                evento.planar()?.let { mostrarPlanar(it); return }
                if (tiradasAntes != null) return
                val juego = gameView?.game ?: return
                tiradasAntes = juego.players.associate { it.id to it.numRollsThisTurn }
            }
            is forge.game.event.GameEventRollDice -> mostrarDados(evento.sides(), evento.results())
            else -> Unit
        }
    }

    /**
     * EL DADO PLANAR (decision 769).  Hasta hoy no se ensenyaba: el motor lo
     * tiraba y solo lo decia el registro.  Discord, 03-12-2026: *"a veces tiro
     * el dado y no sale nada"* - que es lo que hace el dado de verdad, cuatro
     * caras de seis en blanco, pero sin verlo parecia un fallo.  Ahora sale el
     * dado de la caja (`Dados.kt`), con la cara y que significa.  Lo tira quien
     * tiene el turno, como en el escritorio (`NeoMatchUI.showPlanarRoll`); y
     * como los numericos, el motor espera a que caiga.
     */
    private fun mostrarPlanar(resultado: forge.game.PlanarDice) {
        val cara = forge.neo.match.PlanarDieArt.face(resultado.name)
        val quien = runCatching { gameView?.game?.phaseHandler?.playerTurn?.name }.getOrNull()
        val texto = forge.neo.match.DiceCaption.planar(quien, forge.neo.NeoText.get("dice.planar." + cara))
        Log.i(TAG, "Dado planar: " + texto)
        if (!interactivo()) return
        MatchHub.lanzarDados(MatchHub.Dados(System.nanoTime(), 6, listOf(1), texto,
            planar = cara, explicacion = forge.neo.NeoText.get("dice.planar." + cara + ".what")))
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return
        // Lo que dura en pantalla (Dados.kt), con un poco de aire.
        try {
            Thread.sleep(2450)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    /**
     * El gancho `neo.diceTest` (ver `Pruebas.dadosDePrueba`), a los cuatro
     * segundos de abrir la mesa.  `planar:chaos` (o planeswalk, o blank) tira
     * el dado planar.
     */
    private fun dadosDePrueba() {
        val spec = Pruebas.dadosDePrueba ?: return
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            runCatching {
                val partes = spec.split(":")
                if (partes[0].trim().equals("planar", ignoreCase = true)) {
                    val cara = forge.neo.match.PlanarDieArt.face(partes.getOrNull(1))
                    MatchHub.lanzarDados(MatchHub.Dados(System.nanoTime(), 6, listOf(1),
                        forge.neo.match.DiceCaption.planar("Ana", forge.neo.NeoText.get("dice.planar." + cara)),
                        planar = cara, explicacion = forge.neo.NeoText.get("dice.planar." + cara + ".what")))
                    return@runCatching
                }
                val caras = partes[0].trim().toInt()
                val salen = partes[1].split(",").map { it.trim().toInt() }
                MatchHub.lanzarDados(MatchHub.Dados(System.nanoTime(), caras, salen,
                    forge.neo.match.DiceCaption.of("Ana", "Mad Science Fair Project", caras, salen)))
            }
        }, 4000)
    }

    private fun mostrarDados(caras: Int, resultados: List<Int>?) {
        val antes = tiradasAntes
        tiradasAntes = null
        if (resultados.isNullOrEmpty()) return
        val juego = gameView?.game
        val quien = if (antes == null || juego == null) null
        else juego.players.firstOrNull { it.numRollsThisTurn > (antes[it.id] ?: 0) }?.name
        val fuente = gameView?.stack?.firstOrNull()?.sourceCard
        val texto = forge.neo.match.DiceCaption.of(
            quien, fuente?.let { forge.neo.card.CardText.nameOf(it) }, caras, resultados)
        Log.i(TAG, "Dados: " + texto + " -> " + resultados)
        if (!interactivo()) return
        MatchHub.lanzarDados(MatchHub.Dados(System.nanoTime(), caras, resultados.take(6), texto))
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) return
        // Lo que duran en pantalla (Dados.kt), con un poco de aire.
        try {
            Thread.sleep(1950)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }

    override fun refreshField() = marcarSucio()

    override fun updateShards(shards: MutableIterable<PlayerView>?) = marcarSucio()

    /** De dia o de noche (decision 936): `AbstractGuiGame` lo guarda, y aqui no se ensenyaba. */
    override fun updateDayTime(daytime: String?) {
        super.updateDayTime(daytime)
        marcarSucio()
    }

    override fun showManaPool(player: PlayerView?) = marcarSucio()

    override fun hideManaPool(player: PlayerView?) = marcarSucio()

    /**
     * LO QUE EL MOTOR TE ESTA PIDIENDO, ya arreglado para leerlo.
     *
     * El texto crudo del motor **no se puede ensenyar tal cual**, y el
     * escritorio lleva cuatro arreglos encima de el que aqui faltaban todos
     * (`NeoMatchUI.showPromptMessage`).  Se replican los cuatro porque son
     * texto puro - ni una regla de Magic - y porque cada uno tapa un caso que
     * de verdad se ve jugando:
     *
     * 1. **El aviso roto de declarar atacantes** se tira ([esAvisoRotoDeAtaque]).
     * 2. **El volcado rutinario de prioridad** se cambia por uno en castellano
     *    que empieza por lo que de verdad se pregunta ([promptRutinario]).
     * 3. **La instruccion va delante** del recordatorio ([instruccionDelante]).
     * 4. **"Elegidas 2 de 3"** cuando hay una eleccion de varias en curso.
     *
     * Y ademas se guarda **la carta de la que viene la pregunta**, que el motor
     * manda en el tercer parametro y aqui se estaba tirando entera: cuando el
     * juego te para, lo primero que hace falta saber es de que carta viene.
     */
    /**
     * La linea de `PaySource` en la SEGUNDA del aviso: la barra solo pinta dos
     * ([BarraDePrompt]) y la segunda la gastaba el motor en "Cofre de mana (7) -",
     * sin descripcion detras.  Si la trae, va a continuacion.
     */
    private fun conLaCartaDelPago(aviso: String, deQuien: String): String {
        val lineas = aviso.lines().filter { it.isNotBlank() }
        val segunda = lineas.getOrNull(1).orEmpty().trim()
        val junta = if (segunda.isEmpty() || segunda.endsWith("-")) deQuien else "$deQuien $segunda"
        return (listOf(lineas.firstOrNull().orEmpty(), junta) + lineas.drop(2)).joinToString("\n")
    }

    override fun showPromptMessage(playerView: PlayerView?, message: String?, card: CardView?) {
        // UNA REPETICION (decision 594): el unico aviso es el de `ReplayPlayer`
        // ("Replaying Speed 1x."), en ingles en su codigo.  Lo traduce el jar.
        if (isReplay) {
            mensaje = forge.neo.match.ReplayText.prompt(message)
            cartaDelPrompt = null
            marcarSucio()
            return
        }
        anularEsperaVieja()
        if (esAvisoRotoDeAtaque(message)) return
        detalle?.let { d ->
            runCatching {
                d.sync(gameView)
                d.prompt(playerView, message, card)
            }
        }
        ultimoRutinario = esPromptRutinario(message)
        ultimoMensaje = message.orEmpty()
        preguntaDelMensaje = preguntaActual()
        // Una pregunta nueva borra el "por que no puedes": el aviso vale para
        // el boton que acabas de pulsar, no para media partida.
        //
        // ⚠️ SALVO EL DEL ATAQUE, que se quedaba sin ver NUNCA (informe de
        // itch.io, 28-09-2026: "No attack" no hacia nada).  El `PhaseHandler`
        // rechaza la declaracion, avisa por [message] y en ese mismo hilo
        // vuelve a abrir la peticion de atacantes - que pasa por aqui y
        // borraba el aviso antes del primer frame.  Aguanta mientras se siga
        // declarando el ataque, tambien si cambias de rival (el texto cambia,
        // la pregunta no), y se va con la primera pregunta que no sea esa.
        if (!(avisoDeAtaque && esPreguntaDeAtaque(message))) {
            porQueNo = ""
            avisoDeAtaque = false
        }
        // Y lo ultimo de todo: traducir lo que el motor escribio en ingles a la
        // fuerza.  El "Select target creature you control" no sale de ninguna
        // clave del Localizer: lo compone `TargetRestrictions` o viene del
        // `TgtPrompt$` del script de la carta, y Forge no lo traduce en ningun
        // idioma.  Lo arma `forge.neo.EngineText`, del escritorio (regla 2.2),
        // y si no reconoce la frase ENTERA la deja tal cual vino.
        //
        // Va al final y no antes porque todo lo de arriba RECONOCE el mensaje
        // del motor ([esAvisoRotoDeAtaque], [esPromptRutinario]); reconocer
        // sobre un texto que ya hemos reescrito seria reconocer lo nuestro.
        // GIRAR PARA PAGAR (waterbend, convocar, improvisar): el texto del
        // motor no dice que OK lleva al pago con mana.  Ver [textoDeGirar].
        val paso = runCatching { forge.neo.match.TapToPayStep.parse(message) }.getOrNull()
        pasoDeGirar = paso
        // Y el "Chooser:" de las pilas con varios rivales (decision 265,
        // Curator of Destinies): el motor espera que elijas QUE rival decide y
        // no lo dice.  Ver `forge.neo.match.PlayerPick`.
        val preguntado = runCatching {
            forge.neo.match.PlayerPick.explainChooser(message.orEmpty(), tr("¿Qué jugador decide? Toca su chapa: los que valen salen en verde."))
        }.getOrDefault(message.orEmpty())
        // "QUIEN EMPIEZA" (decision 384): el motor dice "(Haz clic en el
        // retrato)", que aqui no es un retrato y en vertical se cortaba.  Ahora
        // hay un boton por jugador ([BotonesDeJugador]).
        val quienEmpieza = runCatching {
            forge.util.Localizer.getInstance().getMessage("lblWhoWouldYouLiketoStartthisGame")
        }.getOrNull()
        val conQuien = if (!quienEmpieza.isNullOrBlank() && preguntado.contains(quienEmpieza)) {
            preguntado.replace(quienEmpieza, tr("¿Quién quieres que empiece? Toca su nombre o su chapa."))
        } else preguntado
        val delMotor = if (paso != null) textoDeGirar(paso) else forge.neo.EngineText.prompt(
            if (esPromptRutinario(message)) promptRutinario() else instruccionDelante(conQuien)
        )
        // DE QUE CARTA ES EL PAGO QUE PIDE UN EFECTO (decision 816, GitHub con
        // varias Mana Vault).  Lo dice el jar (`PaySource`).
        val base = runCatching { forge.neo.match.PaySource.line(gameController) }.getOrNull()
            ?.let { conLaCartaDelPago(delMotor, it) } ?: delMotor
        // PROLIFERAR (decision 273, Discord con Atraxa: "I can't select the
        // opponents permanents"): el motor solo ofrece lo que YA tiene
        // contadores, de cualquiera, y no lo dice; y su segundo boton ("Mine",
        // "All", "Clear all") no se explica solo.  Lo reconoce el escritorio.
        val prolifera = runCatching {
            forge.neo.match.NeoMatchUI.isProliferatePrompt(message)
        }.getOrDefault(false)
        val ayuda = if (prolifera) "\n" + tr("Solo se puede elegir lo que ya tiene contadores (permanentes y jugadores, también de los rivales). Toca lo que quieras; el botón junto a OK marca todos tus permanentes, y luego todo.") else ""
        // SLEIGHT OF HAND, la mejora del bazar (decision 390): la carta de mas
        // llega DESPUES de devolver las del mulligan, y sin decirlo parecia no
        // funcionar.  La frase la da el jar, como en el escritorio.
        val juegoDeManos = runCatching { forge.neo.quest.QuestSleight.note(message, gameView) }.getOrNull()
            ?.let { "\n" + it } ?: ""
        // "PUEDES" NO OBLIGA (decision 878): el objetivo se pide ya, el si o el no
        // al resolverse.  Lo dice el jar (`MayTarget`).  DELANTE del segundo
        // renglon y no al final: la barra solo pinta dos.  El texto de la carta
        // va detras, y al tocar el aviso se lee entero.
        // Y en ese mismo sitio, si el mulligan que se ofrece es gratis (decision
        // 899): son preguntas distintas, nunca salen las dos.
        val puedes = runCatching {
            forge.neo.match.MayTarget.line(gameController)
                ?: forge.neo.match.FriendlyMulligan.freeNote(gameController)
        }.getOrNull()
        val conPuedes = if (puedes == null) base else {
            val corte = base.indexOf('\n')
            if (corte < 0) base + "\n" + puedes
            else base.substring(0, corte) + "\n" + puedes + " " + base.substring(corte + 1)
        }
        mensajeSinContador = (conPuedes + ayuda + juegoDeManos).trim()
        mensaje = (conPuedes + ayuda + juegoDeManos + (if (paso != null) "" else sufijoElegidas())).trim()
        // La carta del cartel SOLO cuando hay una pregunta de verdad.  Con el
        // volcado rutinario de prioridad el motor manda la ultima carta que
        // toco, y dejarla puesta seria un cromo plantado en la barra todo el
        // rato senyalando algo que ya paso.
        cartaDelPrompt = if (card != null && !esPromptRutinario(message)) {
            runCatching { breve(card) }.getOrNull()?.takeIf { it.nombre.isNotBlank() }
        } else {
            null
        }
        marcarSucio()
    }

    /**
     * EL PASO DE GIRAR PARA PAGAR, mientras dura (o null).
     *
     * Itch.io, 06-10-2026, con mazos del set de Avatar: *"It is only allowing
     * me to pay with by tapping creatures and/or artifacts"*.  Waterbend,
     * convocar e improvisar se pagan en dos pasos: primero el motor pregunta
     * que artefactos o criaturas giras, y al dar OK llega el pago de siempre.
     * Nada lo decia, y tocar una tierra en el primero no hacia nada.  Lo
     * comun - reconocer el paso, saber si es el input activo, si una carta es
     * "tierra que paga el resto" - es del escritorio (`TapToPayStep`, por el
     * jar, regla 2.2).  Aqui va el texto, el boton "Pagar con maná" y el toque
     * de la tierra ([tierraQuePaga]).
     */
    @Volatile
    private var pasoDeGirar: forge.neo.match.TapToPayStep.Step? = null

    /** La tierra tocada en ese paso: se gira en cuanto llegue el pago. */
    @Volatile
    private var tierraPendiente: CardView? = null

    /**
     * Los textos, de las propiedades del escritorio (`taptopay.*`), como en la
     * decision 233: la mecanica y luego la version TACTIL del "o pulsa Pagar
     * con maná" (`restTouch`: "toca una tierra" y no "clica").
     */
    private fun textoDeGirar(paso: forge.neo.match.TapToPayStep.Step): String {
        val t = forge.neo.NeoText.get("taptopay." + paso.kind) + " " +
            forge.neo.NeoText.get("taptopay.restTouch", paso.left)
        return if (paso.head.isEmpty()) t else t + "\n" + forge.neo.EngineText.prompt(paso.head)
    }

    /** En ese paso, y con algo por pagar todavia. */
    private fun girandoConAlgoPorPagar(): Boolean {
        val paso = pasoDeGirar ?: return false
        return paso.somethingLeft() &&
            runCatching { forge.neo.match.TapToPayStep.isActive(gameController) }.getOrDefault(false)
    }

    /**
     * Tocar una tierra en el paso de girar = "lo pago con maná, empezando por
     * esta".  Se da el OK y la tierra se gira cuando llegue el pago (ver
     * [updateButtons]).
     *
     * @return si el toque se ha quedado aqui
     */
    private fun tierraQuePaga(carta: CardView): Boolean {
        val mia = runCatching { esMio(carta.controller) }.getOrDefault(false)
        if (!forge.neo.match.TapToPayStep.isLandThatPays(carta, mia) || !girandoConAlgoPorPagar()) {
            return false
        }
        Log.i(TAG, "girar para pagar: la tierra paga el resto: " + carta.id)
        tierraPendiente = carta
        enElMotor("pagar con maná") { it.selectButtonOk() }
        return true
    }

    /** La carta de la que viene la pregunta de ahora mismo, o null. */
    @Volatile
    private var cartaDelPrompt: CardBrief? = null

    /**
     * EL AVISO ROTO DE DECLARAR ATACANTES, que hay que tirar.
     *
     * Forge lo suelta con el defensor ya a `null`, o sea *"Selecciona las
     * criaturas para atacar a **null**"* - justo cuando acabas de terminar de
     * declararlos y ya no hay nada que elegir.  Pasa en los diez idiomas y les
     * pasa igual a las dos interfaces oficiales, asi que por la regla de oro no
     * se toca alli: se reconoce y se tira, y el siguiente aviso de verdad llega
     * solo.
     *
     * Se reconoce con [forge.neo.EnginePhrase] para que valga venga en el
     * idioma que venga, y se exige ademas el `" null "` literal, que es lo que
     * distingue el aviso roto del bueno - el bueno lleva ahi el nombre del
     * defensor.
     */
    /** Si es la peticion de declarar atacantes, a quien sea y en el idioma que sea. */
    private fun esPreguntaDeAtaque(message: String?): Boolean =
        message != null && runCatching {
            forge.neo.EnginePhrase.contains(message, "lblSelectAttackCreatures")
        }.getOrDefault(false)

    private fun esAvisoRotoDeAtaque(message: String?): Boolean =
        message != null &&
            message.contains(" null ") &&
            runCatching {
                forge.neo.EnginePhrase.contains(message, "lblSelectAttackCreatures")
            }.getOrDefault(false)

    /**
     * Si esto es el volcado rutinario de "tienes prioridad".
     *
     * Forge lo compone en `InputBase.getTurnPhasePriorityMessage`: cuatro
     * renglones en ingles ("Priority: X / Turn: 6 / Phase: ... / Stack: Empty")
     * que salen continuamente mientras juegas.  **No es una pregunta**, y sin
     * reconocerlo la barra de accion se pasa la partida ensenyando un volcado
     * de estado donde deberia decir que se espera de ti.
     */
    private fun esPromptRutinario(prompt: String?): Boolean {
        if (prompt.isNullOrBlank()) return true
        // El mando de REPRODUCCION (mirar una partida de IA contra IA) manda
        // `"Turn 8 (Liliana)"` **escrito a fuego en ingles** dentro de Forge
        // (`InputPlaybackControl`: es la unica linea de esa clase que no pasa
        // por el `Localizer`, asi que no se traduce en ninguno de los diez
        // idiomas).  Se reconoce aqui y se cambia por el nuestro, que ademas
        // dice la fase y lo que hay en la pila.
        if (forge.neo.match.ReplayText.isWatchTurn(prompt)) return true
        return runCatching {
            forge.neo.EnginePhrase.startsWith(prompt, "lblPriority", ": ")
        }.getOrDefault(false)
    }

    /** Mirando a dos IAs: si esta en pausa. */
    @Volatile private var miradaEnPausa = false

    /**
     * "Te toca" y por donde va el turno, en dos renglones y en castellano.
     *
     * Se compone del `GameView`, que ya lo tiene todo.  Es el mismo texto que
     * arma `NeoMatchUI.routinePrompt` en el escritorio, y por lo mismo: la
     * respuesta que uno busca - *de quien es el turno* - estaba escondida entre
     * cuatro renglones en ingles.
     */
    private fun promptRutinario(): String {
        val gv = gameView ?: return ""
        val activo = gv.playerTurn
        val mio = activo != null && runCatching { turnoDeMiEquipo(gv) }.getOrDefault(false)
        val sb = StringBuilder()
        sb.append(if (mio) tr("Te toca") else tr("Juega {0}", activo?.name ?: tr("el rival")))
        sb.append("\n")
        val ronda = rondaMostrada(gv)
        sb.append(if (ronda > 0) tr("Turno {0} (Ronda {1})", gv.turn, ronda) else tr("Turno {0}", gv.turn))
        val fase = Fase.deNombre(gv.phase?.name)
        if (fase != Fase.NINGUNA) sb.append("  -  ").append(tr(fase.nombreLargo))
        val enLaPila = gv.stack?.count() ?: 0
        if (enLaPila > 0) {
            sb.append("  -  ").append(
                if (enLaPila == 1) tr("1 en la pila") else tr("{0} en la pila", enLaPila)
            )
        }
        return sb.toString()
    }

    /**
     * PONE DELANTE LO QUE EL MOTOR TE ESTA PIDIENDO AHORA.
     *
     * Cuando hay que elegir objetivo, `InputSelectTargets` compone el aviso
     * siempre igual: primero la carta y el texto de la habilidad, despues una
     * linea en blanco, y al final la instruccion concreta.  Con una carta de
     * varios modos eso sale justo al reves de como hace falta - arriba los dos
     * modos que ya elegiste, que no distinguen nada, y abajo del todo la unica
     * linea que dice cual te esta pidiendo.
     *
     * Aqui se le da la vuelta.  **Y sirve para mas de lo que parece**: es
     * tambien lo que saca "Pay Mana Cost: {4}{B}{B}" de detras del nombre del
     * hechizo durante un pago.
     *
     * Si el aviso no tiene esa forma se devuelve tal cual: no se inventa nada
     * sobre un texto que no se reconoce.
     */
    private fun instruccionDelante(mensaje: String): String {
        if (mensaje.isEmpty()) return mensaje
        val m = LINEA_EN_BLANCO.find(mensaje) ?: return mensaje
        val recordatorio = mensaje.substring(0, m.range.first).trim()
        val instruccion = mensaje.substring(m.range.last + 1).trim()
        if (recordatorio.isEmpty() || instruccion.isEmpty()) return mensaje
        return instruccion + "\n" + recordatorio
    }

    /**
     * "Elegidas 2 de 3", cuando hay una eleccion de varias cartas en curso.
     *
     * El motor lleva la cuenta y la publica (`countPickedSelectables`,
     * `getSelectionMin/Max`); lo que faltaba era ensenyarla.  Con un "sacrifica
     * tres criaturas" no habia forma de saber por cual ibas: el borde verde
     * dice **cual** vale, no **cuantas te quedan**.
     *
     * Solo con mas de una: para elegir UNA sola, la eleccion se cierra en
     * cuanto tocas y el contador seria un parpadeo.
     */
    private fun sufijoElegidas(): String {
        val hay = runCatching { isSelecting }.getOrDefault(false)
        if (!hay) return ""
        val minimo = runCatching { selectionMin }.getOrDefault(0)
        val maximo = runCatching { selectionMax }.getOrDefault(0)
        val hacenFalta = if (minimo > 0) minimo else maximo
        if (hacenFalta <= 1) return ""
        val puestas = runCatching { elegidasAhora() }.getOrDefault(0)
        return "\n" + tr("Elegidas {0} de {1}", puestas, hacenFalta)
    }

    /**
     * Lo elegido hasta ahora: las cartas (`countPickedSelectables`) **y los
     * jugadores**.  Proliferar elige "permanentes y/o jugadores", y un jugador
     * elegido solo queda marcado (`setHighlighted`): contando cartas salia
     * "Elegidas 0 de 2" con el rival ya elegido (Discord, 10-10-2026, Contagion
     * Clasp; el escritorio, `NeoMatchUI.pickedSoFar`).
     */
    private fun elegidasAhora(): Int {
        var n = countPickedSelectables()
        if (selectionMax > 0) {
            gameView?.players?.forEach { if (isHighlighted(it)) n++ }
        }
        return n
    }

    /**
     * DE AQUI SALEN LOS BOTONES DE LA PARTIDA, Y DE NINGUN OTRO SITIO.
     *
     * Es el principio 1 del escritorio: los controles que actuan sobre la
     * partida viven en un solo sitio.  Alli costo caro romperlo - *"doy a OK
     * para cerrar el cartel y lo que hago es pasar turno"* - y aqui sale gratis
     * no cometerlo.
     */
    /**
     * EN RED, EL "ESPERANDO A..." QUE PISA TU TURNO (decision 340; el
     * escritorio, `NeoMatchUI.cancelStaleAwaitIfGuest`).  El anfitrion le manda
     * al invitado `awaitNextInput` y este se pinta el "esperando" a los 250 ms
     * por su cuenta; lo que lo anula, `cancelAwaitNextInput`, el motor lo llama
     * en el anfitrion y no viaja por el cable.  Si la prioridad vuelve antes de
     * esos 250 ms, el temporizador pisa la pregunta de verdad y te quedas sin
     * botones hasta tocar algo.  Una pregunta que llega anula la espera
     * pendiente; desde el propio temporizador no hace nada.  En local, nada.
     */
    private fun anularEsperaVieja() {
        val gv = gameView ?: return
        if (gv.game == null) cancelAwaitNextInput()
    }

    /**
     * EL "ESPERANDO A..." PEDIDO DESDE DOS HILOS A LA VEZ (decision 549; el
     * escritorio, `NeoMatchUI.awaitNextInput`).  `AbstractGuiGame` guarda la
     * tarea en un campo y programa el campo, sin cerrojo; lo llaman el hilo de
     * interfaz al cerrar una pregunta y el de la partida al pasar fases solo.
     * Si se cruzan programan la misma tarea dos veces, el `Timer` lanza
     * "Task already scheduled or cancelled" y la partida muere (Discord,
     * 28-10-2026, al empezar la partida 3 de un Bo3).
     *
     * Y ANULADO JUSTO EN MEDIO (decision 849): `cancelAwaitNextInput` es final y
     * vacia el mismo campo desde el hilo de interfaz, entre que se guarda la
     * tarea y se programa.  Este cerrojo no lo ve.  Lo que lanza entonces no
     * dice nada malo: ese aviso ya no hacia falta.
     */
    private val esperaLock = Any()

    override fun awaitNextInput() {
        synchronized(esperaLock) {
            try {
                super.awaitNextInput()
            } catch (e: NullPointerException) {
                android.util.Log.w("NeoMatch", "aviso de espera anulado al programarlo: $e")
            } catch (e: IllegalStateException) {
                android.util.Log.w("NeoMatch", "aviso de espera anulado al programarlo: $e")
            }
        }
    }

    // LOS BOTONES QUE LLEGAN ANTES QUE SU SELECCION (Forge #12259, 17-10-2026).
    // `InputBase.showMessageInitial` pide ahora los botones y DESPUES manda la
    // seleccion; antes las cartas elegibles llegaban primero.  Lo que aqui se
    // decide con `isSelecting` / `selectionMax` ("Resolverlo todo", el pase de
    // las reliquias) veia la seleccion vacia.  Asi que los botones de una
    // pregunta nueva se aparcan hasta que llega la seleccion de ESA pregunta, y
    // se procesan entonces, en el orden de siempre (como `NeoMatchUI.earlyButtons`).
    // Si no llegara, a los 300 ms.
    @Volatile private var seleccionDe: Any? = null
    @Volatile private var botonesPronto: Array<Any?>? = null

    private fun preguntaActual(): Any? =
        (gameController as? forge.player.PlayerControllerHuman)?.inputQueue?.input

    /**
     * SI EL MOTOR NO ESPERA QUE ELIJAS NADA (decision 817): tienes la prioridad,
     * o ni eso.  Es la condicion para que un toque en el nombre de un jugador
     * abra su informacion.  Al reves que `esperandoUnJugador` y a proposito: un
     * Lightning Bolt admite criaturas Y jugadores y ahi aquella no salta, asi
     * que aqui se dice lo que SI vale y todo lo demas (objetivos, atacantes,
     * bloqueos, pagos, preguntas) es elegir.  null = no se sabe: un invitado en
     * red o quien mira una partida, que no tienen la cola del motor.
     */
    internal fun sinNadaQueElegir(): Boolean? {
        val control = gameController as? forge.player.PlayerControllerHuman ?: return null
        return runCatching {
            when (control.inputQueue?.input) {
                null, is forge.gamemodes.match.input.InputPassPriority,
                is forge.gamemodes.match.input.InputLockUI -> true
                else -> false
            }
        }.getOrDefault(false)
    }

    private fun soltarBotonesPronto(pregunta: Any) {
        val b: Array<Any?>
        synchronized(this) {
            b = botonesPronto ?: return
            if (b[0] !== pregunta) return
            botonesPronto = null
        }
        updateButtons(b[1] as PlayerView?, b[2] as String?, b[3] as String?,
            b[4] as Boolean, b[5] as Boolean, b[6] as Boolean)
    }

    override fun updateButtons(
        owner: PlayerView?,
        okLabel: String?,
        cancelLabel: String?,
        okEnabled: Boolean,
        cancelEnabled: Boolean,
        focusOk: Boolean,
    ) {
        // UNA REPETICION (decision 594): los dos botones son los de
        // `ReplayPlayer` - Pausa/Seguir y Velocidad, o Cerrar al acabar - y nada
        // de lo de abajo (pagos, bloqueos, reliquias) tiene sentido en ella.
        if (isReplay) {
            botones = Botones(
                ok = forge.neo.match.ReplayText.label(okLabel).orEmpty(),
                okActivo = okEnabled,
                cancelar = forge.neo.match.ReplayText.label(cancelLabel).orEmpty(),
                cancelarActivo = cancelEnabled && !cancelLabel.isNullOrBlank(),
            )
            marcarSucio()
            return
        }
        // MIRANDO A DOS IAs (decision 909): los del mando de Forge, pausa (y paso
        // a paso) y velocidad.
        if (forge.neo.match.ReplayText.isWatchButtons(okLabel) && !hasLocalPlayers()) {
            miradaEnPausa = okLabel == "Resume"
            botones = Botones(
                ok = forge.neo.match.ReplayText.label(okLabel).orEmpty(),
                okActivo = okEnabled,
                cancelar = forge.neo.match.ReplayText.label(cancelLabel).orEmpty(),
                cancelarActivo = cancelEnabled,
            )
            marcarSucio()
            return
        }
        // REPITIENDO UN COMBO (decision 851): OK es "Pausa" / "Siguiente paso" y
        // Cancelar lo para.  Nada de lo de abajo: el pago automatico pulsaria
        // por su cuenta un pago que ya esta pagando la repeticion.
        if (repitiendo()) {
            pagandoMana = false
            ponerBotonesDeRepetir()
            return
        }
        // Una pregunta nueva (el pago, sin ir mas lejos): la prevision de la
        // mano ya no vale.  Ver [preverPago].
        if (idsPorPagar.isNotEmpty() || costeDepende) {
            turnoPrevision++
            idsPorPagar = emptySet()
            costeDepende = false
            marcarSucio()
        }
        // "Bloquear" en el paso de atacantes (decision 432): abierta ya la
        // declaracion, se toca la criatura.  LO PRIMERO: la declaracion se
        // aparca en el apartado de abajo y no llega nunca al resto.  El input
        // ya esta vivo (lo mira `isDeclaringBlocks`), asi que no es la trampa
        // del constructor (antes el atacante, si se arrastro
        // sobre uno: `InputBlock` entiende "atacante, luego bloqueador").
        bloqueoPendiente?.let { (bloqueador, atacante) ->
            if (runCatching { forge.neo.match.BlockIntent.isDeclaringBlocks(gameController) }.getOrDefault(false)) {
                bloqueoPendiente = null
                bloquearCuandoAcepte(bloqueador, atacante, 8)
            } else {
                val fase = gameView?.phase
                if (fase != PhaseType.COMBAT_DECLARE_ATTACKERS && fase != PhaseType.COMBAT_DECLARE_BLOCKERS) {
                    bloqueoPendiente = null
                }
            }
        }
        val pregunta = preguntaActual()
        if (pregunta is forge.gamemodes.match.input.InputBase && pregunta !== seleccionDe) {
            synchronized(this) {
                botonesPronto = arrayOf(pregunta, owner, okLabel, cancelLabel, okEnabled, cancelEnabled, focusOk)
            }
            forge.util.ThreadUtil.delay(300) { soltarBotonesPronto(pregunta) }
            return
        }
        anularEsperaVieja()
        devolverCompaneroRechazado()
        // El aura soltada sobre una criatura: si lo que se pregunta ahora es su
        // objetivo y esa criatura vale, se elige sola (decision 498).
        auraPendiente?.let { aura ->
            val ahora = System.currentTimeMillis()
            val pregunta2 = preguntaActual()
            if (ahora - auraDesde > 15_000 ||
                pregunta2 is forge.gamemodes.match.input.InputPassPriority && ahora - auraDesde > 1_000
            ) {
                auraPendiente = null
            } else if (pregunta2 is forge.gamemodes.match.input.InputSelectTargets &&
                forge.neo.match.AuraDrop.contains(getSelection().cards(), aura)
            ) {
                auraPendiente = null
                enElMotor("aura sobre " + aura.name) { it.selectCard(aura, null, null) }
            }
        }
        detalle?.let { d -> runCatching { d.buttons(okLabel, cancelLabel, okEnabled, cancelEnabled) } }
        // Que una partida larga no se coma los 512 MB del movil (decision 328,
        // `LkiPruner` del escritorio): un turno 45 a cuatro se paro por falta de
        // memoria.  En el hilo de los gestos, que es por donde pasa todo `stop()`
        // de este jugador: asi el motor no puede arrancar a mitad de la poda.
        val partida = gameView?.game
        if (partida != null) {
            NeoThreads.onInput { runCatching { forge.neo.match.LkiPruner.maybePrune(partida, this) } }
        }
        sincronizarDefensorInicial()
        // La tierra tocada en el paso de girar para pagar: ya ha llegado el
        // pago, se gira ella, y el resto se paga como siempre.  Si lo que llega
        // no es el pago (lo cubrian todo las criaturas), se olvida.  Se mira el
        // boton "Auto" y no el prompt: `InputPayMana` pide los botones ANTES de
        // mandar su texto.  Ver [tierraQuePaga].
        val tierra = tierraPendiente
        if (tierra != null && (esAuto(okLabel) ||
                !runCatching { forge.neo.match.TapToPayStep.isActive(gameController) }.getOrDefault(false))) {
            tierraPendiente = null
            if (esAuto(okLabel)) {
                Log.i(TAG, "girar para pagar: giro la tierra tocada: " + tierra.id)
                enElMotor("tierra que paga") { it.selectCard(tierra, null, null) }
            }
        }
        // "Si a todo": el de un disparo opcional tuyo (decision 471) o, si no
        // es eso, el del "puedes" de DENTRO de un disparo tuyo (decision 783:
        // el Moloid).  El segundo, si ya se dijo, se contesta solo mas abajo.
        val siATodoDisparo = cuantosSiATodo(okEnabled)
        val efectoAhora = if (siATodoDisparo > 0) null
            else llaveDeEfecto(okLabel, cancelLabel, okEnabled, cancelEnabled)
        llaveEfecto = efectoAhora?.takeIf { !siATodoEfecto.has(it) }
        // DESHACER EN EL MENU (decision 391, Discord: "my muscle memory kept
        // mess me over this undo button ... i just play land and end turn").
        // Forge usa el segundo boton para dos cosas: "Deshacer" si lo ultimo se
        // puede deshacer (jugar una tierra) y "Fin de turno" si no.  Con el
        // ajuste, el boton es SIEMPRE "Fin de turno" y deshacer va al menu.
        // Solo con el motor en esta maquina: el invitado no tiene controlador.
        val deshacerAparte = cancelLabel?.takeIf {
            cancelEnabled && forge.neo.android.ui.Ajustes.leerBool(DESHACER_EN_MENU, false) &&
                gameController is forge.player.PlayerControllerHuman &&
                runCatching { forge.neo.EnginePhrase.startsWith(it, "lblUndo", "") }.getOrDefault(false)
        }
        // El paso de devolver cartas de un mulligan, sin su "Auto" (decision 815).
        val devolviendo = runCatching { forge.neo.match.MulliganTuck.isStep(okLabel, cancelLabel) }.getOrDefault(false)
        botones = Botones(
            devolviendoCartas = devolviendo,
            // En el paso de girar, OK es "lo demas lo pago con maná": que lo diga.
            ok = if (girandoConAlgoPorPagar()) forge.neo.NeoText.get("taptopay.ok") else okLabel.orEmpty(),
            okActivo = okEnabled,
            cancelar = if (devolviendo) "" else if (deshacerAparte != null) {
                runCatching { forge.util.Localizer.getInstance().getMessage("lblEndTurn") }.getOrDefault("End Turn")
            } else cancelLabel.orEmpty(),
            deshacerEnMenu = deshacerAparte,
            finDeTurno = deshacerAparte != null,
            cancelarActivo = cancelEnabled && !devolviendo,
            // "Resolverlo todo (6)" (decision 274), solo con la prioridad de
            // siempre delante: el aviso rutinario, OK encendido y nada que
            // elegir ni pagar.  Lo cuenta el escritorio (`ResolveAll`).
            resolverTodo = runCatching {
                forge.neo.match.ResolveAll.count(
                    gameView, gameController,
                    okEnabled && ultimoRutinario && !esAuto(okLabel) && !isSelecting && selectionMax <= 0,
                )
            }.getOrDefault(0),
            siATodo = siATodoDisparo.takeIf { it > 0 }
                ?: if (efectoAhora == null || siATodoEfecto.has(efectoAhora)) 0
                else forge.neo.match.EffectAutoYes.sameOnStack(gameView, gameView?.peekStack()),
        )

        // PAGO AUTOMATICO DE MANA, estilo Arena.
        //
        // Forge ya sabe pagar solo: durante un pago el boton OK pasa a llamarse
        // "Auto" y al pulsarlo el motor usa la logica de mana de la IA para
        // tapar lo que haga falta.  Lo unico que faltaba era pulsarlo.  Sin
        // esto hay que ir tocando tierras una a una, que no es lo que hace ni
        // Arena ni una mesa de verdad.
        //
        // ⚠️ **Y HAY QUE ESPERAR A QUE EL MOTOR TERMINE SU VUELTA.**  Esto es
        // una carrera que el escritorio no puede tener, y costo una partida
        // colgada al lanzar un planeswalker (11-09-2026, reportado jugando:
        // *"he jugado a Liliana y se ha quedado pillado"*).
        //
        // El porque: `InputPayMana.updateMessage` hace TRES cosas en la misma
        // vuelta del hilo de interfaz - calcula las fuentes de mana, llama a
        // este `updateButtons`, y **despues** recorre el plan de tapeo
        // (`getAutoTapPreviewViews`) y arma el mensaje.  En el escritorio el
        // click en "Auto" llega por el mismo hilo, o sea **detras** de todo eso.
        // Aqui, pulsar desde el hilo de ENTRADA en cuanto llega el aviso mete a
        // `ComputerUtilMana.payManaCost` a tocar la reserva de mana **mientras
        // el hilo de interfaz todavia la esta recorriendo**.
        //
        // El `runLater` lo pone detras de la vuelta actual, que es exactamente
        // donde cae en el escritorio: el resto de `updateMessage` termina
        // primero y solo entonces se pulsa.
        //
        // El tope existe porque esto se pulsa solo: si el motor volviera a
        // pedir "Auto" indefinidamente - un pago que no se puede completar -
        // sin contador seria un bucle infinito con la pantalla quieta.
        // El boton "Auto" es la senyal de que hay un pago en curso: lo pone
        // `InputPayMana.updateButtons` y no lo pone nadie mas.
        pagandoMana = esAuto(okLabel)
        if (pagandoMana) {
            // Solo durante un pago: aqui es donde hace falta saber que paso, y
            // fuera de el serian dos lineas por fase.
            Log.d(
                TAG,
                "pago: boton=[" + okLabel + "] activo=" + okEnabled +
                    " autoMana=" + pagoAutomatico,
            )
        }
        // Y si el pago se ha acabado, vuelven los resaltados.  Ver [escaneos].
        if (!pagandoMana) escaneos(true)
        // Y CADA AVISO NUEVO DESCARTA LA PULSACION QUE ESTUVIERA EN EL AIRE.
        //
        // Es la otra mitad del arreglo del escritorio (su "numero de
        // generacion"): entre que se encola la pulsacion y se ejecuta, el motor
        // puede haber mandado otro `updateButtons` - un pago que ya se completo,
        // uno que se cancelo, o el siguiente hechizo.  Pulsar entonces es pulsar
        // un boton que ya no es el que se leyo.
        val generacion = generacionDeBotones.incrementAndGet()
        // El "puedes" de dentro de un disparo ya recordado: se contesta solo.
        if (efectoAhora != null && siATodoEfecto.has(efectoAhora)) {
            contestarEfectoPronto(efectoAhora, generacion)
        }
        // Se deja dicho POR QUE no se pulsa.  Un pago automatico que no salta
        // deja al jugador tocando tierras a mano sin saber si es un ajuste, un
        // tope o un fallo, y eso desde fuera es indistinguible.
        // Y LO PAGAS TU: apagado en ajustes es un camino legitimo, no un fallo,
        // pero hasta ahora era **mudo**.  El boton seguia llamandose "Auto", no
        // se pulsaba solo y no habia una sola linea diciendo que habia que
        // tocar tierras.  Ver [pagoAMano].
        pagoAMano = esAuto(okLabel) && okEnabled && hasLocalPlayers() &&
            (!pagoAutomatico || (pausaPorSacrificio != null && entradaDePago() === pausaPorSacrificio))
        // LO QUE SE PAGA, para el panel de tierras (decision 392, Discord:
        // "could we get a target mana value added somewhere?").  Se vuelve a
        // mirar con cada tierra: el motor pide los botones en cada pago parcial.
        pagando = if (esAuto(okLabel)) runCatching {
            forge.neo.match.PayingNow.of(gameController)?.let { p ->
                forge.neo.android.ui.Pagando(p.left().orEmpty(), p.card()?.let { breve(it).nombre }.orEmpty())
            }
        }.getOrNull() else null
        if (pagoAMano) {
            Log.i(TAG, "auto-pago: apagado en ajustes")
        }
        // ...SALVO QUE PAGAR SEA OPCIONAL (decision 195).  "Puede pagar {4}; si
        // lo hace, desgira la criatura" (Paralyze), un coste de "a menos que",
        // el eco: ahi Cancelar es "no pago", y pulsar Auto por el jugador le
        // cobraba el mana cada mantenimiento sin dejarle elegir (Discord,
        // 02-10-2026).  Se le deja el pago delante: Auto paga, Cancelar no.
        // `NeoPaymentPeek.isEffectPayment` es del escritorio, por el jar.
        val pagoOpcional = esAuto(okLabel) && runCatching {
            forge.gamemodes.match.input.NeoPaymentPeek.isEffectPayment(
                entradaDePago() as? forge.gamemodes.match.input.Input)
        }.getOrDefault(false)
        if (pagoOpcional) {
            Log.i(TAG, "auto-pago: pago opcional (lo pide un efecto), no se paga solo")
        }
        if (esAuto(okLabel) && okEnabled && hasLocalPlayers() && pagoAutomatico && !pagoOpcional &&
            (pausaPorSacrificio == null || entradaDePago() !== pausaPorSacrificio)
        ) {
            if (autoPagos.get() >= MAX_AUTO_PAGOS) {
                Log.w(TAG, "auto-pago: tope alcanzado (" + autoPagos.get() + ")")
            }
            if (autoPagos.incrementAndGet() <= MAX_AUTO_PAGOS) {
                // ⚠️ ANTES DE SOLTARLE EL "Auto" AL MOTOR: apagar el rastreo
                // de cartas accionables.  Es lo que evita que la partida
                // reviente a mitad de un pago.  Ver [escaneos].
                escaneos(false)
                // ⚠️ AL FINAL DE LA COLA, NO `runLater` (decision 520).  Esto
                // corre DENTRO de `InputPayMana.updateMessage`, en el hilo de
                // interfaz, y `runLater` ahi ejecuta en el acto: el "Auto"
                // salia al hilo de entrada con el resto de `updateMessage`
                // (`showSelection`, `showMessage`) aun por hacer.  El
                // comentario de arriba ya lo pedia ("detras de la vuelta
                // actual"); el `runLater` no lo hacia.  Y con el cuarto de
                // segundo del escritorio (`NeoMatchUI.AUTO_PAY_DELAY_MS`, que
                // nunca ha tenido este informe): el recalculo de lo jugable
                // que deja jugar una tierra, y que simula pagos con tus
                // tierras, tambien tiene que terminar.  Si en ese rato el motor
                // cambia de pregunta, la generacion de abajo lo descarta.
                NeoThreads.alFinalDeLaCola(RESPIRO_DEL_AUTO) {
                    val ahora = generacionDeBotones.get()
                    if (generacion != ahora) {
                        Log.i(TAG, "auto-pago descartado: gen " + generacion + " -> " + ahora)
                        return@alFinalDeLaCola
                    }
                    NeoThreads.onInput {
                        if (generacion != generacionDeBotones.get()) return@onInput
                        // "AUTO" NO SACRIFICA SIN PREGUNTAR (decision 500,
                        // `AutoPaySacrifice` del escritorio): si el plan de la IA
                        // usa Phyrexian Tower o similar, no se paga solo - lo
                        // pagas tu, y "Auto" pregunta (MatchHub.pulsarOk).
                        val pagoQueSeMira = entradaDePago()
                        // Y CON MANA FLOTANTE Y OTRAS FUENTES, ELIGES TU (decision
                        // 511, `FloatingManaChoice`): "Auto" gastaria primero lo
                        // flotante.  Se toca la reserva, las tierras, o "Auto".
                        if (runCatching { forge.neo.match.AutoPaySacrifice.culprit(pagoQueSeMira) }.getOrNull() != null ||
                            runCatching { forge.neo.match.FloatingManaChoice.applies(pagoQueSeMira) }.getOrDefault(false) ||
                            // Y si se ha pedido que no gire criaturas (decision 517).
                            runCatching { forge.neo.match.AutoPayCreatures.culprit(pagoQueSeMira) }.getOrNull() != null ||
                            // Y con K'rrik, el {B} se paga con vida tocando tu
                            // retrato: "Auto" gastaria antes los Pantanos
                            // (decision 780, `ConvokeForLife`).
                            runCatching { forge.neo.match.ConvokeForLife.holdsAutoPay(pagoQueSeMira) }.getOrDefault(false)
                        ) {
                            Log.i(TAG, "auto-pago parado: sacrificaria una carta o hay mana flotante")
                            pausaPorSacrificio = pagoQueSeMira
                            pagoAMano = true
                            escaneos(true)
                            marcarSucio()
                            return@onInput
                        }
                        // ⚠️ **UNA SOLA PULSACION POR PAGO, Y ESTO NO ES UNA
                        // OPTIMIZACION: LA SEGUNDA MATA UN HILO DEL MOTOR.**
                        //
                        // Encontrado jugando un puzzle (12-09-2026), y el
                        // registro lo cuenta entero en cuatro milisegundos:
                        //
                        //   pago: boton=[Auto] activo=true   -> pulsamos
                        //   pago: boton=[Auto] activo=false
                        //   pago: boton=[Auto] activo=true   -> volvemos a pulsar
                        //   FATAL EXCEPTION: Game-2  NoSuchElementException
                        //     en InputQueue.removeInput
                        //
                        // El porque esta escrito en el propio motor:
                        // `InputPayMana.onOk` empieza con
                        // `if (supportAutoPay() && !locked)` y el comentario de
                        // al lado dice *"prevent AI taking over from
                        // double-clicking Auto"*.  Pero `locked` lo suelta
                        // `updateMessage()`, que es justo lo que vuelve a
                        // encender el boton - o sea que entre nuestra primera
                        // pulsacion y la segunda el cerrojo ya no esta puesto.
                        // En el escritorio da igual: el click sale del MISMO
                        // hilo que pinta, asi que no puede colarse dentro de la
                        // vuelta del motor.  Aqui sale del hilo de ENTRADA.
                        //
                        // Y lo que se rompe no se ve como un error: las dos
                        // pulsaciones acaban en dos `stop()` a la vez sobre la
                        // misma pila de entradas, un `Game-N` se muere, y el
                        // `Tracker` - que es de un solo hilo - se queda con su
                        // contador de congelacion descuadrado.  **La partida
                        // sigue jugandose bien pero las vistas dejan de
                        // actualizarse**: cartas nuevas sin nombre, fuerzas que
                        // no cambian al encantar.  Sin este registro es
                        // indistinguible de "la mesa esta mal hecha".
                        //
                        // El generacion de arriba NO basta: cada aviso nuevo
                        // sube la generacion, asi que la segunda pulsacion
                        // llega con la suya, que es la buena.  Lo que hay que
                        // mirar es el PAGO, y su identidad es el objeto
                        // `Input` del motor.
                        val entrada = entradaDePago()
                        if (entrada != null && autoPulsadoSobre.getAndSet(entrada) === entrada) {
                            val n = autoRepetidas.incrementAndGet()
                            Log.i(TAG, "auto-pago: ya pulsado sobre este pago (x" + n + ")")
                            // Y SI EL MOTOR INSISTE, SE DICE.  Descartar una o
                            // dos es el ruido normal de un pago que se
                            // completa; muchas significa que aquella pulsacion
                            // no basto, y entonces el jugador tiene que poder
                            // enterarse de que le toca tocar tierras.
                            if (n >= MAX_REPETIDAS) {
                                pagoAtascado = true
                                escaneos(true)
                            }
                            return@onInput
                        }
                        autoRepetidas.set(0)
                        // Y apunta la hora, para que el "Auto" del jugador no
                        // entre encima en el mismo pago (decision 520).
                        puedePulsarAuto(entrada)
                        Log.i(TAG, "auto-pago: pulsando Auto")
                        runCatching { gameController?.selectButtonOk() }
                    }
                }
            } else {
                // Aqui no vamos a pulsar: si hay que pagar a mano, hacen falta
                // las fuentes resaltadas.
                escaneos(true)
                // Y SI EL TOPE SALTA, SE DICE.  Antes se dejaba de pulsar sin
                // mas: el jugador veia un boton "Auto" que no hacia nada y una
                // partida que no avanzaba, sin ninguna forma de saber que lo
                // que tenia que hacer era tocar sus tierras.  Eso es
                // exactamente lo que se ve como "se ha quedado pillado".
                pagoAtascado = true
            }
        } else if (esAuto(okLabel) && !okEnabled && hasLocalPlayers()) {
            // EL "Auto" GRIS, Y POR QUE.
            //
            // Encontrado midiendo, no leyendo: el motor manda el boton "Auto"
            // **desactivado** cuando no puede armar un plan de pago, y lo que
            // el jugador ve es un boton gris y una partida que no avanza.  Es
            // indistinguible de que el pago automatico este roto - de hecho
            // costo media hora de diagnostico creer justo eso.
            //
            // `okEnabled` sale de `InputPayMana.updateMessage`, que solo lo
            // enciende si `ensureAutoPayManaSources()` encontro con que pagar.
            // O sea que gris significa exactamente una cosa: **con lo que
            // tienes desgirado no llega**.
            pagoAtascado = true
            escaneos(true)
        } else {
            autoPagos.set(0)
            pagoAtascado = false
            // Ya no hay pago: la proxima vez que aparezca el "Auto" sera otro,
            // y tiene derecho a su pulsacion.  Sin esto, el primer pago de la
            // partida seria el unico que se pagaria solo.
            autoPulsadoSobre.set(null)
            autoRepetidas.set(0)
            escaneos(true)
            // Sin pago de por medio: un disparo de una reliquia TUYA encima
            // del stack se deja pasar solo.  Ver [dejarPasarReliquia].
            dejarPasarReliquia(okEnabled, generacion)
        }

        marcarSucio()
    }

    /**
     * LOS DISPAROS DE TUS RELIQUIAS SE RESUELVEN SOLOS (decision 296).
     *
     * Discord (Tommy, en el escritorio): con veinte reliquias, un OK por disparo
     * y turno sin nada que decidir.  Lo mismo que `NeoMatchUI.passRelicTriggerSoon`:
     * con el motor pidiendote PRIORIDAD (`InputPassPriority`, no una pregunta),
     * el disparo de una reliquia tuya encima del stack y el ajuste encendido
     * (`NeoSettings.RELIC_PASS`, de fabrica), se pulsa OK tras 250 ms - lo que
     * se ve en el cartel del stack.  Si en ese rato el motor vuelve a hablar, la
     * generacion ha cambiado y no se pulsa nada.  Lo que el disparo pregunte
     * (objetivos, un "puedes") se sigue preguntando; los del jefe paran.
     */
    private fun dejarPasarReliquia(okEnabled: Boolean, generacion: Int) {
        if (!okEnabled || isSelecting || selectionMax > 0) return
        val encendido = runCatching {
            forge.neo.NeoSettings.getBool(forge.neo.NeoSettings.RELIC_PASS, true)
        }.getOrDefault(true)
        if (!encendido) return
        val pch = gameController as? forge.player.PlayerControllerHuman ?: return
        if (pch.inputQueue.input !is forge.gamemodes.match.input.InputPassPriority) return
        val arriba = gameView?.stack?.firstOrNull() ?: return
        val fuente = arriba.sourceCard ?: return
        if (!arriba.isTrigger || !esMio(arriba.activatingPlayer) ||
            forge.neo.ascent.AscentRelics.byCardName(fuente.name) == null) return
        Log.i(TAG, "reliquia: se deja pasar su disparo: " + fuente.name)
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (generacion == generacionDeBotones.get()) {
                NeoThreads.onInput {
                    if (generacion == generacionDeBotones.get()) {
                        runCatching { gameController?.selectButtonOk() }
                    }
                }
            }
        }, 250L)
    }

    private val autoPagos = AtomicInteger(0)

    /**
     * Cuantas veces ha cambiado la botonera.
     *
     * Sirve para descartar una pulsacion automatica que se quedo en el aire:
     * ver [updateButtons].  Un contador y no una marca de tiempo porque lo que
     * importa no es cuanto ha pasado, sino **si el motor ha vuelto a hablar**.
     */
    private val generacionDeBotones = AtomicInteger(0)

    /**
     * EL PAGO AUTOMATICO SE HA RENDIDO y hay que pagar a mano.
     *
     * Se lee desde el hilo de interfaz y se escribe desde el del motor, asi que
     * va `@Volatile`.  Lo unico que hace es encender una linea de ayuda en la
     * barra de accion: tocar una tierra durante un pago YA funcionaba
     * (`selectCard` es el verbo universal), pero no habia nada que lo dijera.
     */
    @Volatile
    private var pagoAtascado: Boolean = false

    /**
     * HAY UN PAGO EN CURSO Y NO VAMOS A PULSAR "Auto" POR TI.
     *
     * Se enciende cuando el pago automatico esta **apagado en Ajustes**, que es
     * un camino que hasta ahora no decia nada: el boton se llamaba "Auto", no
     * se pulsaba solo, y la unica linea de ayuda que existia estaba atada a
     * [pagoAtascado], o sea al automatico rindiendose. Quien juega con el pago
     * a mano a proposito se quedaba sin ninguna instruccion.
     */
    @Volatile
    private var pagoAMano: Boolean = false

    /** El pago en curso, para el panel de tierras (decision 392). */
    @Volatile
    private var pagando: forge.neo.android.ui.Pagando? = null

    /**
     * SOBRE QUE PAGO SE PULSO YA "Auto".  Ver [entradaDePago].
     *
     * Guarda el objeto `Input` del motor, no un booleano, porque lo que hay que
     * distinguir no es "se ha pulsado" sino **"se ha pulsado sobre ESTE pago"**:
     * dos hechizos seguidos son dos pagos distintos y los dos merecen su
     * pulsacion.
     */
    private val autoPulsadoSobre = java.util.concurrent.atomic.AtomicReference<Any?>(null)

    /** Cuantas pulsaciones se han descartado sobre el mismo pago. Ver [MAX_REPETIDAS]. */
    private val autoRepetidas = AtomicInteger(0)

    /**
     * LA ENTRADA QUE EL MOTOR ESTA ATENDIENDO AHORA MISMO, si se puede saber.
     *
     * Es la identidad de un pago: `InputPayMana` es un objeto por pago, y el
     * motor lo cambia cuando empieza el siguiente.  Se pide por reflexion de
     * tipo - `as?` - y no se da por hecho: para un espectador el controlador no
     * es un `PlayerControllerHuman` y ahi no hay entrada que mirar.
     *
     * Devuelve null si no se puede leer, y **null significa "no lo se"**, no
     * "no hay": quien lo use tiene que seguir funcionando sin este dato.
     */
    private fun entradaDePago(): Any? = runCatching {
        (gameController as? forge.player.PlayerControllerHuman)?.inputQueue?.input
    }.getOrNull()

    /**
     * Reconoce el boton "Auto" del pago de mana **por su clave de idioma**, no
     * por la palabra: el motor manda la etiqueta ya traducida, y comparar con
     * "Auto" a pelo dejaria de funcionar el dia que se juegue en castellano.
     */
    private fun esAuto(okLabel: String?): Boolean {
        if (okLabel.isNullOrBlank()) return false
        val auto = runCatching { Localizer.getInstance().getMessage("lblAuto") }.getOrNull()
        return !auto.isNullOrBlank() && auto.equals(okLabel, ignoreCase = true)
    }

    /**
     * LA VISTA DE LA PARTIDA EN EL MOMENTO DE TERMINAR.
     *
     * Se guarda aparte porque `gameView` **no sobrevive al cierre del match**:
     * `HostedMatch.endCurrentGame()` llama a `afterGameEnd()` en cada interfaz
     * y ahi se suelta.  Y quien reparte el botin de la Aventura
     * (`NeoQuestRewards.apply`) necesita justo esa vista, un instante despues.
     *
     * Sin esto el sintoma seria el peor posible en un modo de coleccion: ganas
     * el duelo y no te dan nada, sin ningun error.
     */
    @Volatile
    internal var vistaFinal: forge.game.GameView? = null
        private set

    override fun afterGameEnd() {
        super.afterGameEnd()
        forge.neo.match.AiStallWatch.stop()
        if (isReplay) alCerrarRepeticion?.invoke()
    }

    override fun finishGame() {
        // Antes de leer los logros de abajo (decision 957).
        forge.localinstance.achievements.RoomWinAchievement.award(originalGameControllers)
        Log.i(TAG, "partida terminada: " + (gameView?.winningPlayerName ?: "sin ganador"))
        detalle?.let { d -> runCatching { d.end(gameView) } }
        vistaFinal = gameView
        invitadoStats?.let { g ->
            invitadoStats = null
            val yo = localPlayers?.firstOrNull()
            runCatching {
                val ganada = yo != null && gameView?.winningPlayerName == yo.name
                g.over(gameView, yo, ganada, formatoStats, mazoStats)
            }
        }
        // LOS LOGROS QUE SE ACABAN DE GANAR (decision 841, Discord 21-12-2026: en la
        // Horda salian en la partida de Quest o de Rogue SIGUIENTE).  El motor los
        // deja en la cola de AndroidGuiBase justo antes de esto, y solo la leian
        // los premios de Quest y la logica de Rogue.  La Quest sigue con los suyos.
        logrosFin = if (runCatching { gameView?.gameType }.getOrNull() == forge.game.GameType.Quest) null
            else AndroidGuiBase.drenarAvisos().joinToString("\n").ifBlank { null }
        publicar()

        // Si el jugador ya habia pedido salir, no tiene sentido ensenyarle la
        // pantalla de fin de partida: ya sabe lo que ha hecho.  Se cierra el
        // match directamente, que es lo que dispara `onMatchOver` y con el todo
        // lo que va detras (el botin de la Aventura, el premio de un nodo de
        // Ascenso).  Es literalmente lo que hace `NeoMatchUI.finishGame` en el
        // escritorio.
        if (salidaPedida.get()) {
            cerrarMatch()
        }
    }

    // ------------------------------------------------------------------
    // SALIR DE LA PARTIDA
    // ------------------------------------------------------------------

    /**
     * Si el jugador ya ha pedido salir.  Ver [salir].
     */
    private val salidaPedida = AtomicBoolean(false)

    /** Los logros ganados en la partida que acaba de terminar (ver [finishGame]). */
    @Volatile private var logrosFin: String? = null

    /**
     * Mientras esta puesto, las confirmaciones del motor se dan por aceptadas.
     *
     * Existe por UNA razon concreta: `AbstractGuiGame.concede()` levanta **su
     * propio** dialogo de confirmacion ("Concede current game?"), y a esas
     * alturas el jugador ya ha dicho que quiere salir.  Preguntarselo otra vez,
     * ademas en ingles, es el principio 6 al reves.
     */
    @Volatile
    private var confirmarSolo = false

    /**
     * SALIR DE LA PARTIDA, y no cortandola por lo sano: **se concede**.
     *
     * Es lo que hacen las tres GUIs de Forge y es lo unico correcto por dos
     * motivos distintos:
     *
     * 1. **El motor puede estar bloqueado esperando una decision tuya.**
     *    `endCurrentGame()` a secas lo deja ahi colgado; conceder lo libera por
     *    las buenas y deja que Forge cierre el match como toca.
     * 2. **Salirse de un duelo es RENDIRSE, no cerrar una ventana.**  Cuenta
     *    como derrota, la anota el motor, y el marcador de la Aventura se
     *    mueve.  Sin esto se podria abandonar cada duelo perdido y no perder
     *    nunca - que es lo que convierte un modo de progresion en nada.
     *
     * Corre en el hilo de ENTRADA: toca el motor y puede bloquearse.
     */
    internal fun salir() {
        // En una repeticion no hay nada que conceder: salir es pararla
        // (decision 594).  Sin esto `ReplayPlayer` seguiria "sonando" y no se
        // podria abrir otra.
        if (isReplay) {
            forge.gamemodes.net.client.ReplayPlayer.stopFor(this, false)
            return
        }
        salidaPedida.set(true)
        // En pausa, el hilo de la partida esta parado en el mando de Forge: sin
        // soltarlo no llegaria nunca a acabar.
        if (miradaEnPausa) runCatching { gameController?.selectButtonOk() }
        val vista = gameView
        if (vista != null && !vista.isGameOver) {
            confirmarSolo = true
            try {
                // En una mesa de tres o mas, rendirse SIN ejecutar las reglas
                // desde este hilo (decision 324, `QuietConcede` del
                // escritorio): `terminarDeVerdad` remata desde uno de partida.
                // En el mulligan Forge NO concede (su dialogo de error): ahi la
                // rendicion la pone `terminarDeVerdad` (decision 779).
                if (!forge.neo.match.QuietConcede.tryConcede(this) && !vista.isMulligan) {
                    concede()
                }
            } catch (t: RuntimeException) {
                // No se deja pasar en silencio, pero TAMPOCO se aborta la
                // salida: la remata `terminarDeVerdad()`.
                Log.w(TAG, "el motor ha fallado al conceder", t)
            } finally {
                confirmarSolo = false
            }
        }
        terminarDeVerdad()
        cerrarMatch()
    }

    /**
     * Que la partida se acabe DE VERDAD.
     *
     * Conceder no termina la partida cuando quedan rivales vivos (en una mesa a
     * cuatro te sales tu y las tres IAs siguen jugando).  Forge lo remata solo,
     * pero por un camino que se rompe si algo lanza por el medio - el
     * escritorio lo tiene documentado con su sintoma exacto: *"le di a salir y
     * no me salio, tuve que darle otra vez"*.
     *
     * Se toca el motor **desde un hilo de partida** (`GameAction.invoke`) y no
     * desde el nuestro: de ahi salian las `ConcurrentModificationException`.
     */
    /**
     * HAS CAIDO Y LAS IA SIGUEN (decision 622; Discord: *"is there no way to end
     * a game after the ai's knocked me out first?"*).  Forge sigue la partida
     * entre las IA en una mesa de tres o mas; una vez por partida se pregunta si
     * terminarla ya ([terminarDeVerdad], `AllHumansLost`, y el final de siempre)
     * o quedarse a mirar.  Como `NeoMatchUI.offerEndWhenOut` del escritorio.  No
     * en Ascenso ni donde se cierra sola ([cerrarAlCaer]), ni en red, ni en una
     * repeticion.  Corre en el hilo del motor (el bus).
     */
    internal fun ofrecerTerminarAlCaer() {
        if (isReplay || isNetGame || ascenso || cerrarAlCaer || caidaOfrecida.get() || !hasLocalPlayers()) return
        val vista = gameView ?: return
        if (vista.isGameOver) return
        val jugadores = vista.players ?: return
        if (jugadores.size <= 2) return
        val mios = localPlayers ?: return
        if (mios.isEmpty() || mios.any { !it.hasLost }) return
        val enPie = jugadores.count { !it.hasLost }
        if (enPie < 2 || !caidaOfrecida.compareAndSet(false, true)) return
        Log.i(TAG, "has caido con " + enPie + " en pie: se ofrece terminar la partida")
        MatchHub.ofrecerTerminar(enPie)
    }

    private val caidaOfrecida = AtomicBoolean(false)

    /** "Terminar la partida" tras caer (decision 622). */
    internal fun terminarAlCaer() {
        NeoThreads.onInput { terminarDeVerdad() }
    }

    private fun terminarDeVerdad() {
        val vista = gameView ?: return
        if (vista.isGameOver) return
        val juego = vista.game ?: return
        runCatching {
            juego.action.invoke {
                // SALIR ES PERDER (decision 779): en el mulligan Forge no te
                // deja rendirte, y setGameOver le daba la victoria a quien
                // seguia sin resultado - tu.  Abandonar la run de Ascenso en el
                // mulligan te daba el duelo y su premio.
                runCatching { forge.neo.match.QuietConcede.concedeRemaining(this@AndroidMatchUI) }
                runCatching { juego.setGameOver(forge.game.GameEndReason.AllHumansLost) }
                    .onFailure { Log.w(TAG, "no se ha podido cerrar la partida", it) }
            }
        }
    }

    /**
     * Cerrar el MATCH (no la partida): es lo que hace que `onMatchOver` dispare.
     *
     * Al acabar una partida Forge se queda esperando a que el jugador decida
     * que hacer (revancha o salir).  Mientras no conteste, el match **no** se
     * cierra - y quien esta esperando detras (el botin de la Aventura, el
     * premio de un nodo de Ascenso) no llega nunca.
     */
    /**
     * LA SIGUIENTE PARTIDA DEL MISMO PARTIDO (decision 313): un jefe de la
     * Aventura juega al mejor de tres.  Es el `CONTINUE` del escritorio: el
     * motor pide el banquillo (`sideboard`, que aqui deja el mazo como estaba)
     * y monta la partida siguiente, que vuelve a pasar por [openView].
     *
     * Una sola vez por partida: dos toques seguidos no pueden pedir dos.
     */
    /**
     * RENDIR SOLO ESTA PARTIDA (decision 618): `forge.neo.match.GameConcession`
     * del jar, la misma del escritorio.  No pasa por `concede()` de Forge, que
     * si no ve la partida terminada al instante manda QUIT y cierra el partido
     * entero; y no toca `salidaPedida`, que es lo que hace que al acabar salga
     * el final de siempre con "Siguiente partida" en vez de salir.
     */
    internal fun puedeRendirPartida(): Boolean =
        !cerrado.get() && hasLocalPlayers() && runCatching { forge.neo.match.GameConcession.possible(this) }.getOrDefault(false)

    internal fun rendirPartida() {
        if (!puedeRendirPartida()) return
        NeoThreads.onInput {
            runCatching { forge.neo.match.GameConcession.concede(this) }
                .onFailure { Log.w(TAG, "no se ha podido rendir la partida", it) }
        }
    }

    internal fun siguientePartida() {
        if (!siguientePedida.compareAndSet(false, true)) return
        NeoThreads.onInput {
            runCatching { gameController?.nextGameDecision(forge.gamemodes.match.NextGameDecision.CONTINUE) }
                .onFailure { Log.w(TAG, "no se ha podido seguir el partido", it) }
        }
    }

    private val siguientePedida = AtomicBoolean(false)

    internal fun cerrarMatch() {
        if (!cerrado.compareAndSet(false, true)) return
        NeoThreads.onInput {
            runCatching { gameController?.nextGameDecision(forge.gamemodes.match.NextGameDecision.QUIT) }
                .onFailure { Log.w(TAG, "no se ha podido cerrar el match", it) }
        }
    }

    private val cerrado = AtomicBoolean(false)

    /**
     * UN AVISO DEL MOTOR.  **Y hay que ensenyarlo donde se pueda usar.**
     *
     * Por aqui llega la explicacion de por que el motor no te deja terminar el
     * combate, y aqui se estaba tirando a un cartel generico.  Sintoma real, de
     * jugar: *"me pusieron goad a todas mis criaturas, se me olvido, y en mi
     * fase de combate le estaba dando a OK todo el rato sin que pasara nada"*.
     *
     * Tres caminos, y el escritorio ya los tiene separados (`NeoMatchUI.message`):
     *
     * 1. **Ataques**: el `PhaseHandler` manda un "Attack declaration invalid"
     *    que no explica nada ni en ingles.  Ahi no se puede AFIRMAR cual
     *    criatura tiene la culpa - el goad ni siquiera llega al `CardView` -,
     *    asi que se **cita el registro**, que es donde queda escrito lo que te
     *    han hecho.  Es una cita y se presenta como tal.
     * 2. **Bloqueos**: `CombatUtil.validateBlocks` SI explica, y **nombra la
     *    carta**.  `WhyNot.translate` traduce los siete motivos.
     * 3. **Lo demas**: por aqui llega tambien lo que NO es un error -
     *    `notifyOfValue` cuenta el resultado de una moneda, de un dado, de una
     *    votacion.  Presentar eso como "no se puede" seria peor que no
     *    ensenyarlo: el jugador creeria que ha hecho algo mal.  Se queda en el
     *    cartel informativo de siempre.
     */
    override fun message(message: String?, title: String?) {
        Log.i(TAG, "motor dice [" + title.orEmpty() + "] " + message.orEmpty())
        val texto = message.orEmpty().trim()
        if (texto.isEmpty()) return

        // --- El ataque: el motor solo dice "no vale", pero SABE por que ---
        //
        // Estamos en el hilo del motor y el `Combat` aun lleva la declaracion
        // rechazada, asi que `WhyNot.explainAttack` (del escritorio, regla 2.2)
        // lee el mismo calculo con el que el motor la ha rechazado: que
        // criaturas faltan o que restriccion se rompe, y un ataque que SI vale.
        // Vale para cualquier efecto (goad, "ataca si puede", "no puede atacar
        // sola", "como mucho dos atacantes"...), no para una lista de cartas.  Solo sin `Game`
        // - el invitado de una partida en red - se cae a citar el registro.
        if (texto == ATAQUE_INVALIDO) {
            avisoDeAtaque = true
            val motor = runCatching {
                // Con el nombre INGLES, que es el que pinta la baldosa: un aviso
                // que dice "Destructor" junto a una carta que dice "Juggernaut"
                // no te lleva a ella.
                forge.neo.match.WhyNot.explainAttack(gameView?.game?.combat) { it.name }
            }.getOrDefault(emptyList())
            if (motor.isNotEmpty()) {
                Log.i(TAG, "ataque rechazado: " + motor.joinToString(" | "))
                porQueNo = (listOf(forge.neo.NeoText.get("why.atk.head")) + motor).joinToString("\n")
                marcarSucio()
                return
            }
            val citas = runCatching { forge.neo.match.WhyNot.recentCompulsion(gameView, 3) }
                .getOrDefault(emptyList())
            porQueNo = if (citas.isEmpty()) {
                tr("No puedes declarar ese ataque. Alg\u00fan efecto te obliga a atacar o te lo impide.")
            } else {
                tr("No puedes declarar ese ataque. El registro dice:") + "\n" + citas.joinToString("\n")
            }
            marcarSucio()
            return
        }

        // --- El bloqueo: el motor SI explica, y nombra la carta ---
        val traducido = traducirMotivo(texto)
        if (traducido != null) {
            porQueNo = traducido
            marcarSucio()
            return
        }

        MatchHub.avisar(texto)
    }

    /**
     * El motivo de bloqueo del motor, en castellano, o null si no se reconoce.
     *
     * Se apoya en `WhyNot` del escritorio, que es Java puro y reconoce las
     * siete frases que devuelve `CombatUtil.validateBlocks`.
     *
     * ⚠️ **Y se comprueba que de verdad haya traducido.**  `NeoText.get`
     * devuelve **la clave misma** cuando no encuentra el texto, y sus
     * `.properties` viajan como recurso dentro del jar - si algun dia el
     * empaquetado del APK los dejara fuera, esto ensenyaria "why.block.alone"
     * en mitad de una partida.  Una clave no lleva espacios; cualquier frase
     * de verdad, si.  Sin traduccion se devuelve null y quien llama ensenya el
     * texto del motor, que esta en ingles pero **dice cual carta y por que**.
     */
    private fun traducirMotivo(texto: String): String? {
        val t = runCatching { forge.neo.match.WhyNot.translate(texto) }.getOrNull()
        if (t.isNullOrBlank()) return null
        return if (t.contains(' ')) t else texto
    }

    /**
     * ALGO NO SE PUEDE HACER.  El motor lo dice y aqui no se decia nada.
     *
     * Sin esto, tocar una carta que no se puede jugar - o un objetivo que no
     * vale - **no produce absolutamente ninguna respuesta**: ni un parpadeo, ni
     * una linea.  Y eso es indistinguible de que el toque no haya llegado, que
     * es lo peor que puede pasar en una interfaz tactil.
     */
    override fun flashIncorrectAction() {
        porQueNo = tr("Eso no se puede hacer ahora.")
        marcarSucio()
    }

    /**
     * El aviso de la barra de accion, o vacio.
     *
     * Se limpia solo cuando el motor vuelve a preguntar algo
     * ([showPromptMessage]): un "no puedes bloquear asi" que se quedara puesto
     * media partida seria peor que no ponerlo.
     */
    @Volatile
    private var porQueNo: String = ""

    /** Si [porQueNo] es el de un ataque rechazado, que aguanta la re-pregunta. */
    @Volatile
    private var avisoDeAtaque = false

    /** Lo que manda el `PhaseHandler` cuando el ataque no vale. Sin traducir. */
    private val ATAQUE_INVALIDO = "Attack declaration invalid"

    override fun showErrorDialog(message: String?, title: String?) {
        // Un error del motor SI se ensenya siempre: es lo que separa "la
        // partida se ha parado" de "la partida se ha parado y no se sabe por que".
        Log.e(TAG, "error del motor [" + title.orEmpty() + "] " + message.orEmpty())
        MatchHub.avisar(message.orEmpty())
    }

    override fun alertUser() = Unit

    override fun setPlayerAvatar(player: LobbyPlayer?, ihi: IHasIcon?) = Unit

    /**
     * LAS FASES EN LAS QUE SI QUEREMOS QUE LA PARTIDA SE PARE.
     *
     * Es la misma lista que `NeoMatchUI.stops` del escritorio, y copiarla no es
     * duplicar logica: son cuatro constantes de un ajuste de jugador, no una
     * regla.
     *
     * **Devolver `false` aqui - que es lo que se hacia - es lo que obligaba a
     * pulsar OK cinco o seis veces seguidas en el turno del rival**: sin
     * paradas, el motor te da prioridad en las trece fases, incluidos los seis
     * pasos del combate, y cada una es un OK. Reportado jugando: *"en su turno,
     * en fase de combate, le tenia que dar como cinco o seis veces al OK"*.
     *
     * Cuidado con la logica de Forge (`YieldController`): si la pila esta vacia
     * y decimos que si, se salta sin mas; si la pila tiene algo, esto se ignora
     * y manda `hasAvailableActions()`. O sea que decir "salta" **nunca** te
     * impide responder a un hechizo del rival. Es el comportamiento de Arena.
     */
    private val paradas: MutableSet<PhaseType> = java.util.Collections.synchronizedSet(
        java.util.EnumSet.of(
            PhaseType.MAIN1,
            PhaseType.MAIN2,
            PhaseType.COMBAT_DECLARE_ATTACKERS,
            PhaseType.COMBAT_DECLARE_BLOCKERS,
        )
    )

    /**
     * LAS DEL TURNO DEL RIVAL, aparte (decision 155).
     *
     * Hasta el 27-09-2026 habia una sola lista para los dos turnos, y el
     * motor pregunta POR JUGADOR (`isUiSetToSkipPhase(playerTurn, ...)`).  Es
     * lo que tiene Forge clasico - dos filas, "Oponente" y "Tu" - y lo que se
     * pidio: *"End step instant is crucial"*, o sea pararse en el final del
     * turno del RIVAL sin pararse en el tuyo.  [paradas] queda como las de TU
     * turno.
     *
     * De fabrica, el inicio de SU combate en vez de su primera fase principal
     * (decision 898): los mismos OK, y es cuando se giran atacantes.
     */
    private val paradasRival: MutableSet<PhaseType> = java.util.Collections.synchronizedSet(
        java.util.EnumSet.of(
            PhaseType.COMBAT_BEGIN,
            PhaseType.MAIN2,
            PhaseType.COMBAT_DECLARE_ATTACKERS,
            PhaseType.COMBAT_DECLARE_BLOCKERS,
        )
    )

    /**
     * Pone las dos listas de golpe: es lo que devuelve el dialogo de paradas.
     * Por NOMBRE, por lo mismo que [alternarParada].
     */
    internal fun fijarParadas(mias: Set<String>, delRival: Set<String>) {
        fun fases(n: Set<String>) = n.mapNotNull { runCatching { PhaseType.valueOf(it) }.getOrNull() }
        synchronized(paradas) { paradas.clear(); paradas.addAll(fases(mias)) }
        synchronized(paradasRival) { paradasRival.clear(); paradasRival.addAll(fases(delRival)) }
        // SE RECUERDAN: quien se monta "parar en el paso final del rival" lo
        // quiere en todas las partidas, como en Forge clasico.  Salvo en un
        // puzzle, que para en todas a proposito y no debe ensuciar las de
        // siempre.
        guardarParadas()
        marcarSucio()
        if (isNetGame) NeoThreads.onInput { mandarParadasAlAnfitrion() }
    }

    /**
     * Guarda las dos listas; vacia es `"-"`, no blanco (decision 752).  Salvo
     * en un puzzle (y el tutorial, que va como puzzle): para en todas a
     * proposito y no debe ensuciar las de siempre.
     */
    private fun guardarParadas() {
        if (runCatching { gameView?.gameType }.getOrNull() == forge.game.GameType.Puzzle) return
        fun texto(s: Set<PhaseType>) = synchronized(s) { s.joinToString(",") { it.name } }.ifEmpty { "-" }
        forge.neo.android.ui.Ajustes.escribir(PARADAS_MIAS, texto(paradas))
        forge.neo.android.ui.Ajustes.escribir(PARADAS_RIVAL, texto(paradasRival))
    }

    /**
     * Marca o desmarca una parada, como los "stops" de Arena.
     *
     * Llega por NOMBRE y no por `PhaseType` porque quien lo pide es la
     * regleta, que vive en Compose y no importa nada de Forge (ver [Fase]).
     * Un nombre que el motor no conozca se ignora en silencio, que es lo
     * correcto: no es un fallo del jugador, es una fase que ya no existe.
     */
    internal fun alternarParada(nombre: String) {
        val fase = runCatching { PhaseType.valueOf(nombre) }.getOrNull() ?: return
        synchronized(paradas) {
            if (!paradas.remove(fase)) paradas.add(fase)
        }
        // Tocando la regleta tambien se recuerda, como en el dialogo y en el
        // PC (decision 752).
        guardarParadas()
        marcarSucio()
        // En red, quien decide si se para es el ANFITRION: hay que decirselo.
        if (isNetGame) NeoThreads.onInput { mandarParadasAlAnfitrion() }
    }

    /**
     * EN RED, MIS PARADAS LAS APLICA EL OTRO (27-09-2026).
     *
     * El motor corre en el anfitrion, y es su controlador de este asiento
     * quien pregunta si me salto una fase.  Sin decirselo, usa las suyas por
     * defecto y el invitado se paraba en las trece: enderezar, mantenimiento,
     * robar... visto en el emulador.  `seedYieldStateOnHost` es de Forge
     * (`NetworkGuiGame`) y manda justo esto; las dos GUIs oficiales y el PC lo
     * llaman al abrir la partida.  En el anfitrion no hace nada: solo actua si
     * el controlador es de red, y eso solo pasa en el invitado.
     */
    private fun mandarParadasAlAnfitrion() {
        if (!isNetGame || gameView == null) return
        runCatching { seedYieldStateOnHost() }
            .onFailure { Log.w(TAG, "no se han podido mandar mis paradas al anfitrion", it) }
    }

    override fun isUiSetToSkipPhase(playerTurn: PlayerView?, phase: PhaseType?): Boolean {
        if (phase == null) return false
        // Sin asiento propio (mirando una partida de IAs) todo es "del rival".
        // Two-Headed Giant (decision 687): el turno de tu companyero es el tuyo,
        // y sus paradas son las tuyas.
        val mio = playerTurn != null && runCatching {
            isLocalPlayer(playerTurn) || gameView?.players.orEmpty().any {
                it.id != playerTurn.id && isLocalPlayer(it) && it.sharesTeamWith(playerTurn)
            }
        }.getOrDefault(false)
        val humano = gameController as? forge.player.PlayerControllerHuman
        val enElMotor = humano != null && !forge.gui.FThreads.isGuiThread()
        if ((if (mio) paradas else paradasRival).contains(phase)) {
            // Con parada ya tienes prioridad: solo se apunta lo que se puede lanzar
            // desde fuera de la mano, para no parar luego por ello (decision 548).
            if (enElMotor) runCatching { forge.neo.match.NewlyCastable.observe(humano!!.player) }
            // Y cuanto llevabas al entrar en la fase principal: si ya has jugado
            // algo, dejarla no pregunta (decision 556, PhaseGuard).
            if (enElMotor) runCatching { forge.neo.match.MainPhaseActivity.observe(humano!!.player) }
            return false
        }
        // Una fase sin parada se salta... salvo que tengas algo que SOLO se puede
        // activar en ella (Desert y el final del combate, decision 231): si no,
        // esa carta no se podria usar nunca.  Y si acaba de aparecer algo que
        // lanzar desde el cementerio o el exilio (Ebondeath, decision 548): una
        // vez.  Solo desde el hilo del motor, que es el que pregunta antes de dar
        // prioridad y el unico que puede leer la partida.  La logica es la del
        // escritorio, del jar.
        return !(enElMotor &&
            (runCatching { forge.neo.match.PhaseOnlyAbilities.worthStopping(humano!!.player, phase) }
                .getOrDefault(false) ||
                runCatching { forge.neo.match.NewlyCastable.worthStopping(humano!!.player) }
                    .getOrDefault(false)))
    }

    // ------------------------------------------------------------------
    // Los que PREGUNTAN.  Aqui esta el paso 4.
    // ------------------------------------------------------------------

    /**
     * HAY ALGUIEN A QUIEN PREGUNTAR?
     *
     * Es la guardia que protege el modo observador, y no es opcional.  En una
     * partida de IA contra IA nosotros somos un ESPECTADOR: el motor sigue
     * llamando a algunos de estos metodos, y levantar un dialogo modal ahi
     * pararia una partida en la que el jugador no participa **y dejaria el
     * hilo del motor bloqueado esperando a alguien que no tiene nada que
     * decidir**.
     *
     * `hasLocalPlayers()` lo contesta el propio `AbstractGuiGame` a partir de
     * los asientos que se le registraron, o sea que no hay que llevar la cuenta
     * por nuestro lado ni pasarle un "modo" al construirlo.  Es el equivalente
     * exacto del `interactive()` del escritorio.
     */
    private fun interactivo(): Boolean = hasLocalPlayers() && !isReplay

    /**
     * Lo que TODAVIA no sabe preguntar: cuenta la llamada y devuelve lo que
     * menos danyo hace.  Ver DECISIONES 13.
     *
     * Desde los pasos 4 y 4b esto ya no es el caso general: todo lo que
     * pregunta pasa por un dialogo.  Queda solo para el modo observador,
     * donde no hay a quien preguntar - `manipulateCardList` ya pregunta de
     * verdad (DECISIONES 25) y solo cae aqui en esa misma situacion.
     *
     * El numero sigue subiendo a la cabecera de la mesa a proposito: si una
     * carta rara cae aqui, se ve sin abrir el registro.
     */
    private fun <T> pendiente(que: String, respuesta: T): T {
        val n = sinImplementar.incrementAndGet()
        Log.w(TAG, "SIN IMPLEMENTAR (" + n + "): " + que)
        marcarSucio()
        return respuesta
    }

    // ------------------------------------------------------------------
    // El puente: de los tipos del motor al dialogo generico
    // ------------------------------------------------------------------

    /**
     * ELIGE N DE ESTA LISTA, y de aqui cuelga casi todo.
     *
     * Un solo sitio traduce del tipo del motor - que puede ser `CardView`,
     * `PlayerView`, `String`, `SpellAbilityView` o cualquier cosa - a las
     * [Opcion] que el dialogo entiende.  Ese es el motivo de que el dialogo no
     * conozca ni una clase de Forge: los tipos nuevos se anyaden aqui, no alli.
     *
     * @return lo elegido, o **null si nadie contesto** (se abandono la partida
     *   con el dialogo abierto).  Null y "lista vacia" NO son lo mismo: la
     *   segunda es una decision del jugador y la primera es que no la hubo, y
     *   quien llama tiene que poder caer a su respuesta segura.
     */
    private fun <T> elegir(
        titulo: String?,
        opciones: List<T>,
        min: Int,
        max: Int,
        ayuda: String = "",
        contexto: CardView? = null,
        etiqueta: ((T) -> String)? = null,
        /** Solo para llamadas del motor que entienden un `null`.  Ver `Pregunta.Elegir`. */
        cancelable: Boolean = false,
        /** Solo `getAbilityToPlay`.  Ver `Pregunta.Elegir.menuDeHabilidades`. */
        menuDeHabilidades: Boolean = false,
        /** Solo `order`.  Ver `Pregunta.Elegir.ordenarTodas`. */
        ordenarTodas: Boolean = false,
        /** Solo `order` con `canRemember`: recibe la casilla "Usar siempre este orden". */
        recordar: ((Boolean) -> Unit)? = null,
        /** Lo que llega ya marcado, en orden (el orden de la vez anterior). */
        marcadas: List<Int> = emptyList(),
        /** Ver `Pregunta.Elegir.sinOrden` (el banquillo). */
        sinOrden: Boolean = false,
    ): List<T>? {
        // En red, las cartas de ESTA partida: el invitado podia recibir la de la
        // anterior con el mismo numero, y la partida moria al contestar
        // (decision 542, `GuestCards` del jar).
        @Suppress("NAME_SHADOWING")
        val opciones: List<T> = forge.neo.net.GuestCards.fresh(opciones, gameView) ?: opciones
        if (opciones.isEmpty()) return emptyList()
        if (esElAvisoDeLaIa(titulo)) return emptyList()

        // reveal() llega como getChoices(msg, -1, -1, items): no es una
        // eleccion, es una lista que ensenyar.  El dialogo lo reconoce por el
        // maximo <= 0 y se pone en modo de solo mirar.  Sin este caso, un
        // "mira lo que hay en tu biblioteca" saldria como un dialogo que pide
        // elegir -1 cartas y no se podria cerrar.
        val revelar = min < 0 || max <= 0
        val lo = if (revelar) 0 else min.coerceIn(0, opciones.size)
        val hi = if (revelar) 0 else max.coerceIn(lo, opciones.size)

        // EL AVISO DE LA IA TRAE LAS CABECERAS DEL .dck EN CRUDO (24-09-2026):
        // "=== Mazo principal ===" salia como una fila mas, igual que las
        // cartas, y "Mazo  de Liliana" con dos espacios.  Solo se toca en ese
        // aviso, que es de solo mirar: ahi el indice no vuelve al motor.
        val avisoDeLaIa = revelar && loParece(titulo)
        // Mazmorras o un libro de hechizos (Saint Elenda, decision 938): con sus cartas.
        val conCartas = runCatching { forge.neo.card.DungeonFaces.drawable(opciones) }.getOrDefault(false)
        val filas = opciones.mapIndexed { i, v -> opcionDe(i, v, etiqueta, conCartas) }.let { todas ->
            if (!avisoDeLaIa) todas
            else todas.filterNot { it.carta == null && it.etiqueta.trim().matches(Regex("^=+.*=+$")) }
        }
        // "NOMBRA UNA CARTA": las de la partida primero, con "Ver todas"
        // (decision 756).  Se lee aqui, en el hilo del motor (NamesInGame, del jar).
        val deLaPartida = if (revelar || !forge.neo.match.NamesInGame.isCardNameChoice(opciones)) null
            else runCatching {
                forge.neo.match.NamesInGame.of(gameView?.game) { pl ->
                    (pl.controller as? forge.player.PlayerControllerHuman)?.gui === this
                }?.let { nombres ->
                    opciones.indices.filter { forge.neo.match.NamesInGame.contains(nombres, opciones[it]) }
                }?.takeIf { it.isNotEmpty() }
            }.getOrNull()
        val r = MatchHub.preguntar(
            Pregunta.Elegir(
                titulo = titulo.orEmpty().ifBlank { tr("Elige") }
                    .let { if (avisoDeLaIa) it.replace(Regex(" {2,}"), " ") else it },
                ayuda = ayuda,
                opciones = filas,
                minimo = lo,
                maximo = hi,
                contexto = contexto?.let { breve(it) },
                // Solo el aviso de la IA se puede apagar para siempre.  Y se
                // ofrece **aunque el ajuste este apagado**: es justo entonces
                // cuando el boton sirve para algo.
                silenciable = avisoDeLaIa,
                cancelable = cancelable,
                menuDeHabilidades = menuDeHabilidades,
                marcadas = marcadas,
                ordenarTodas = ordenarTodas,
                recordable = recordar != null,
                sinOrden = sinOrden,
                deLaPartida = deLaPartida,
            )
        )
        val indices = (r as? Respuesta.Elegidas)?.indices
        detalle?.let { d ->
            runCatching {
                d.asked(
                    titulo.orEmpty() + (if (revelar) " (shown, nothing to pick)" else " (pick $lo-$hi)"),
                    filas.map { it.etiqueta },
                    indices?.let { l -> if (l.isEmpty()) "(none)" else l.joinToString(" | ") { filas.getOrNull(it)?.etiqueta.orEmpty() } },
                )
            }
        }
        if (indices == null) return null
        recordar?.invoke((r as Respuesta.Elegidas).recordar)
        // Por INDICE y no por valor: dos copias de la misma carta son dos
        // opciones distintas aunque sean iguales por equals().
        return indices.mapNotNull { opciones.getOrNull(it) }
    }

    /**
     * SI ESTO ES EL AVISO DE "la IA no puede jugar bien estas cartas".
     *
     * Forge lo suelta **al empezar cada partida**
     * (`GameAction.revealUnplayableByAI`) y llega como un *reveal*, o sea que
     * se come una pantalla entera antes de cada duelo.  Es util la primera vez
     * y molesto a partir de la segunda - y en una campana se ve veinte veces
     * por run.
     *
     * Se puede silenciar con el MISMO ajuste que el escritorio
     * (`NeoSettings.HIDE_AI_WARNING`) y con su mismo valor de fabrica: **se
     * ensenya**.  Lo que no se hace es inventar aqui un comportamiento distinto
     * del que tiene el PC.
     *
     * Se reconoce por su etiqueta, pedida al mismo `Localizer` que la genera,
     * para que siga valiendo en cualquier idioma - comparar con el texto en
     * ingles dejaria de funcionar en cuanto se juegue en castellano.
     */
    private fun esElAvisoDeLaIa(titulo: String?): Boolean {
        if (!runCatching {
                forge.neo.NeoSettings.getBool(forge.neo.NeoSettings.HIDE_AI_WARNING, false)
            }.getOrDefault(false)
        ) {
            return false
        }
        return loParece(titulo)
    }

    /**
     * Si el titulo es el del aviso de la IA, **mire o no el ajuste**.
     *
     * Se separa de [esElAvisoDeLaIa] porque hacen dos preguntas distintas: una
     * es *"hay que tragarselo"* y esta es *"se puede ofrecer apagarlo"*.  Con
     * las dos juntas, el boton de "no volver a avisar" solo aparecia cuando el
     * ajuste ya estaba puesto - o sea, cuando el aviso ya no salia.
     */
    private fun loParece(titulo: String?): Boolean {
        if (titulo.isNullOrBlank()) return false
        val etiqueta = runCatching {
            Localizer.getInstance().getMessage("lblAICantPlayCards")
        }.getOrNull()
        return !etiqueta.isNullOrBlank() && titulo.contains(etiqueta, ignoreCase = true)
    }

    /**
     * Una lista de botones: si, no, "paga 3", "no pagues".
     *
     * Es el mismo dialogo con min = max = 1, y **la opcion por defecto viene ya
     * marcada**: eso convierte la pregunta de siempre en un solo toque en
     * Aceptar, que es la diferencia entre jugar y rellenar formularios.
     *
     * @return el indice elegido, o null si nadie contesto.
     */
    private fun elegirOpcion(
        titulo: String?,
        opciones: List<String>,
        porDefecto: Int,
        ayuda: String = "",
        contexto: CardView? = null,
    ): Int? {
        if (opciones.isEmpty()) return null
        val r = MatchHub.preguntar(
            Pregunta.Elegir(
                titulo = titulo.orEmpty().ifBlank { tr("Decide") },
                ayuda = ayuda,
                opciones = opciones.mapIndexed { i, s -> Opcion(i, s) },
                minimo = 1,
                maximo = 1,
                contexto = contexto?.let { breve(it) },
                marcadas = listOf(porDefecto.coerceIn(0, opciones.size - 1)),
            )
        )
        val i = (r as? Respuesta.Elegidas)?.indices?.firstOrNull()
        detalle?.let { d ->
            runCatching {
                d.asked(
                    (contexto?.let { "[" + forge.neo.match.DetailLog.card(it) + "] " } ?: "") + titulo.orEmpty(),
                    opciones,
                    i?.let { opciones.getOrNull(it) },
                )
            }
        }
        return i
    }

    /** Del tipo que sea a una opcion del dialogo.  El unico sitio que los conoce. */
    private fun <T> opcionDe(i: Int, valor: T, etiqueta: ((T) -> String)?, conCartas: Boolean = false): Opcion {
        val texto = when {
            etiqueta != null -> runCatching { etiqueta(valor) }.getOrNull().orEmpty()
            else -> valor?.toString().orEmpty()
        }
        return when (valor) {
            // Si es una carta se pinta COMO UNA CARTA.  Es lo que hace que un
            // "elige tres de estas veinte" se conteste mirando en vez de
            // leyendo veinte nombres seguidos.
            is CardView -> Opcion(
                indice = i,
                // Sin el "(12)" del toString() de Forge: es el numero interno
                // de la carta, y al ordenar salia "Elfos (1)" con la pastilla
                // del orden en 3 al lado - justo lo que liaba a quien pregunto
                // que carta queda arriba (decision 201).  La carta ya se ve
                // por su imagen, y el PC tampoco lo ensenya.
                etiqueta = (if (etiqueta == null) texto.replace(Regex("\\s\\(\\d+\\)$"), "") else texto)
                    .ifBlank { valor.currentState?.name.orEmpty() },
                carta = breve(valor),
                // De quien es, que en Commander es lo primero que hay que
                // saber de una criatura que te piden elegir.
                detalle = valor.controller?.name.orEmpty(),
            )
            // Las del banquillo (decision 431): cartas en papel, pintadas como cartas.
            is PaperCard -> Opcion(
                indice = i,
                etiqueta = texto.ifBlank { valor.name.orEmpty() },
                carta = runCatching { DeckLoader.retratarCarta(valor) }.getOrNull(),
            )
            is PlayerView -> Opcion(
                indice = i,
                etiqueta = texto.ifBlank { valor.name.orEmpty() },
                detalle = tr("{0} vidas", valor.life),
            )
            // La habilidad se ensenya con SU carta al lado: el texto de una
            // habilidad activada sin la carta delante no dice de que va.
            is SpellAbilityView -> Opcion(
                indice = i,
                // Sin etiqueta propia, el texto lleva el nombre real de la carta
                // si es tuya boca abajo: con cuatro de Magar pegando, ordenar
                // los disparos era a ciegas (decision 527).
                etiqueta = if (etiqueta == null) forge.neo.card.FaceDownName.label(valor) { mayFlip(it) }
                    else texto.ifBlank { valor.description.orEmpty() },
                carta = valor.hostCard?.let { breve(it) },
            ).let { op ->
                // Al ordenar disparos, QUE lo ha disparado ("Cantidad ganada: 14")
                // va al final del texto, y en la baldosa se quedaba en los
                // puntos suspensivos: tres Hurska iguales (decision 937).
                val corto = forge.neo.match.StackGroups.withoutCause(op.etiqueta).orEmpty()
                if (etiqueta != null || corto.isEmpty() || corto.length >= op.etiqueta.length) op
                else op.copy(etiqueta = corto, detalle = op.etiqueta.substring(corto.length).trim()
                    .removeSurrounding("[", "]").replace(NUMERO_DE_CARTA, ""))
            }
            // Un color de mana ("Selecciona el mana a producir": Mox Opal, Birds
            // of Paradise...).  El motor lo manda sin etiqueta, y su toString()
            // es el nombre de la constante: salia WHITE / BLUE / BLACK en
            // mayusculas y en ingles.  El nombre traducido lo da el propio
            // color, el mismo que usa Forge en su pregunta de dos colores.
            is MagicColor.Color -> Opcion(
                indice = i,
                etiqueta = if (etiqueta != null) texto else valor.translatedName,
            )
            // "Nombra una carta" (Cabal Therapy, decision 268): el nombre
            // traducido con el ingles detras, para que el buscador encuentre
            // los dos.  Antes era el toString() del motor: solo el ingles.
            is forge.game.card.CardFaceView -> Opcion(
                indice = i,
                etiqueta = if (etiqueta != null) texto else forge.neo.card.CardText.nameOf(valor),
                // Si es una mazmorra ("Which dungeon do you want to venture
                // into?"), su carta, con las salas: elegir solo por el nombre
                // era a ciegas (Discord, 05-11-2026; decision 630).  Ver
                // DungeonFaces, el mismo del escritorio.  Y desde la decision 938
                // las de un libro de hechizos; "nombra una carta", sin carta.
                carta = if (!conCartas) null
                    else runCatching { forge.neo.card.DungeonFaces.cardOf(valor)?.let { breve(it) } }.getOrNull(),
            )
            else -> Opcion(indice = i, etiqueta = texto)
        }
    }

    /**
     * Titulo y aclaracion, que el motor manda sueltos y a veces uno va vacio.
     * Si solo hay uno, ese es el titulo: un dialogo con la cabecera vacia y el
     * texto debajo se lee fatal.
     */
    private fun dosTextos(titulo: String?, mensaje: String?): Pair<String, String> {
        val t = titulo.orEmpty().trim()
        val m = mensaje.orEmpty().trim()
        return if (t.isBlank()) m to "" else t to m
    }

    // ------------------------------------------------------------------
    // Los 37, ya conectados
    // ------------------------------------------------------------------

    override fun showConfirmDialog(
        message: String?,
        title: String?,
        yesButtonText: String?,
        noButtonText: String?,
        defaultYes: Boolean,
    ): Boolean {
        // Ver `confirmarSolo`: durante una concesion el jugador ya ha dicho que
        // si, y el motor vuelve a preguntarlo por su cuenta.
        if (confirmarSolo) return true
        if (!interactivo()) return pendiente("showConfirmDialog", defaultYes)
        val (t, ayuda) = dosTextos(title, message)
        val opciones = listOf(
            yesButtonText.orEmpty().ifBlank { tr("S\u00ed") },
            noButtonText.orEmpty().ifBlank { tr("No") },
        )
        // SIN carta, y es lo correcto: aqui el motor no manda ninguna.
        return elegirOpcion(t, opciones, if (defaultYes) 0 else 1, ayuda) == 0
    }

    override fun confirm(
        c: CardView?,
        question: String?,
        defaultIsYes: Boolean,
        options: MutableList<String>?,
    ): Boolean {
        if (!interactivo()) return pendiente("confirm", defaultIsYes)
        val opciones = if ((options?.size ?: 0) >= 2) options!!.toList() else listOf(tr("S\u00ed"), tr("No"))
        // El motor SIEMPRE manda aqui la carta de la que viene la pregunta, y
        // hay que ensenyarla: sin ella, un disparo en tu paso final sale como
        // una linea de texto que no dice siquiera de que carta es.
        val i = elegirOpcion(question, opciones, if (defaultIsYes) 0 else 1, contexto = c)
        return if (i == null) defaultIsYes else i == 0
    }

    override fun showOptionDialog(
        message: String?,
        title: String?,
        icon: FSkinProp?,
        options: MutableList<String>?,
        defaultOption: Int,
    ): Int {
        if (!interactivo() || options.isNullOrEmpty()) {
            return pendiente("showOptionDialog", defaultOption)
        }
        val (t, ayuda) = dosTextos(title, message)
        return elegirOpcion(t, options.toList(), defaultOption, ayuda) ?: defaultOption
    }

    /**
     * ELEGIR UN NUMERO con lista corta y "otro numero" (decision 510).  Si es
     * la X de un hechizo, la lista llega hasta lo que puedes pagar y no hasta 9
     * (Discord, 25-10-2026): lo calcula `SafeActions.Guarded` antes de
     * preguntar, del jar (`AffordableX`).  "Otro numero" se queda.
     */
    override fun getInteger(message: String?, min: Int, max: Int, cutoff: Int): Int? =
        super.getInteger(message, min, max, forge.neo.match.AffordableX.cutoff(min, max, cutoff))

    /**
     * ESCRIBIR ALGO, que casi siempre es un numero.
     *
     * ⚠️ **Devolver cadena vacia aqui cuelga la partida entera**, y no de forma
     * sutil.  `AbstractGuiGame.getInteger` pregunta primero con una lista corta
     * (0..9 y "otro numero"); si eliges "otro numero" cae a un `while (true)`
     * que llama AQUI y solo sale con un numero o con una cancelacion (null).
     * Una cadena vacia no es ninguna de las dos, asi que el hilo del motor se
     * pone a girar **para siempre, al 100% de CPU y sin una sola traza**.
     *
     * Se llega ahi con cualquier X mayor que 9, con un multikicker repetido o
     * con "cuantos contadores" pasado de diez: no es un caso raro, es cuestion
     * de tiempo.  Por eso el tipo de vuelta es `String?` y por eso el dialogo
     * de escribir tiene boton de Cancelar.
     *
     * Ojo tambien al orden de los parametros, que enganya: `message` es el
     * texto de ayuda ("escribe un numero entre 0 y 15") y `title` el titulo.
     */
    override fun showInputDialog(
        message: String?,
        title: String?,
        icon: FSkinProp?,
        initialInput: String?,
        inputOptions: MutableList<String>?,
        isNumeric: Boolean,
    ): String? {
        if (!interactivo()) return pendiente("showInputDialog", initialInput)
        val (t, ayuda) = dosTextos(title, message)

        // Con opciones cerradas no hay nada que escribir: es una eleccion.
        if (!inputOptions.isNullOrEmpty()) {
            return elegir(t, inputOptions.toList(), 1, 1, ayuda)?.firstOrNull()
        }

        val r = MatchHub.preguntar(
            Pregunta.Escribir(
                titulo = t.ifBlank { tr("Escribe un valor") },
                ayuda = ayuda,
                inicial = initialInput.orEmpty(),
                numerico = isNumeric,
            )
        )
        // null es CANCELAR, y es una respuesta valida que el motor entiende.
        return (r as? Respuesta.Texto)?.valor
    }

    override fun <T : Any?> getChoices(
        message: String?,
        min: Int,
        max: Int,
        choices: MutableList<T>?,
        selected: MutableList<T>?,
        display: FSerializableFunction<T, String>?,
    ): MutableList<T> {
        val fuente = choices.orEmpty()
        // Los "min" primeros: es la unica respuesta que siempre es legal.
        val seguro = { ArrayList(fuente.take(min.coerceAtLeast(0))) }
        if (!interactivo()) return pendiente("getChoices", seguro())

        val picked = elegir(
            // En red, al invitado la linea del disparo le llega pegada al
            // titulo (TriggerSubject.wire, 10-10-2026): se despega.
            titulo = runCatching { forge.neo.match.TriggerSubject.titleOf(message) }.getOrDefault(message),
            opciones = fuente,
            min = min,
            max = max,
            // Si es el modo de un disparo, DE QUIEN habla ("Damaged: Lisian,
            // Amount: 4"): Parapet Thrasher a cinco jugadores (Discord,
            // 09-10-2026) eran tres preguntas iguales, una por rival danado.
            // Lo apunta el controlador del escritorio; ver TriggerSubject.
            ayuda = runCatching { forge.neo.match.TriggerSubject.detailFor(fuente, message) }.getOrNull().orEmpty(),
            // La carta que pregunta, si no se eligen cartas (decision 393).
            contexto = tomarCartaQuePregunta()?.takeIf { fuente.firstOrNull() !is CardView },
            etiqueta = display?.let { d -> { t: T -> d.apply(t).orEmpty() } },
        ) ?: return seguro()
        return ArrayList(picked)
    }

    override fun chooseSingleEntityForEffect(
        title: String?,
        optionList: MutableList<out GameEntityView>?,
        delayedReveal: DelayedReveal?,
        isOptional: Boolean,
    ): GameEntityView? {
        anotarVistas(delayedReveal?.cards)
        val fuente = optionList.orEmpty().toList()
        if (fuente.isEmpty()) return null
        val seguro = if (isOptional) null else fuente.first()
        if (!interactivo()) return pendiente("chooseSingleEntityForEffect", seguro)

        val picked = elegir(title, fuente, if (isOptional) 0 else 1, 1) ?: return seguro
        // Lista vacia SI es una respuesta cuando era opcional: el jugador ha
        // dicho que no.  Devolver la primera "por si acaso" seria elegir por el.
        val elegida = picked.firstOrNull()
        // SALVO EL COMPANERO (decision 355): el motor lo pregunta como opcional
        // pero con "ninguno" revienta (`Player.assignCompanion` hace
        // `moveTo(Command, null)`) y la partida muere antes de empezar.  Se le
        // da el primero y se deshace en el primer `updateButtons` (el mulligan
        // o jugar primero), con el motor esperando: `CompanionDecline` del jar.
        if (elegida == null && isOptional && esPreguntaDeCompanero(title)) {
            companeroRechazado = (fuente.first() as? CardView)?.currentState?.name
            return fuente.first()
        }
        return elegida
    }

    /** El companero que se dio al motor en lugar de "ninguno" (decision 355). */
    @Volatile private var companeroRechazado: String? = null

    private fun esPreguntaDeCompanero(title: String?): Boolean = runCatching {
        title != null && title == forge.util.Localizer.getInstance().getMessage("lblChooseACompanion")
    }.getOrDefault(false)

    private fun devolverCompaneroRechazado() {
        val nombre = companeroRechazado ?: return
        companeroRechazado = null
        val jugador = (gameController as? forge.player.PlayerControllerHuman)?.player ?: return
        forge.neo.match.CompanionDecline.undo(jugador, nombre)
    }

    override fun chooseEntitiesForEffect(
        title: String?,
        optionList: MutableList<out GameEntityView>?,
        min: Int,
        max: Int,
        delayedReveal: DelayedReveal?,
    ): MutableList<GameEntityView> {
        anotarVistas(delayedReveal?.cards)
        val fuente = optionList.orEmpty().toList()
        val seguro = { ArrayList<GameEntityView>(fuente.take(min.coerceAtLeast(0))) }
        if (fuente.isEmpty() || !interactivo()) {
            return if (fuente.isEmpty()) seguro() else pendiente("chooseEntitiesForEffect", seguro())
        }
        val picked = elegir(title, fuente, min, max) ?: return seguro()
        return ArrayList(picked)
    }

    /**
     * ORDENAR, que resulta ser el mismo dialogo.
     *
     * Lo elegido se guarda **en el orden en que se toca** y cada carta ensenya
     * su numero, asi que "coloca estas tres encima de tu biblioteca" se
     * contesta tocandolas en el orden que quieras.  No hace falta un dialogo de
     * arrastrar y soltar, que ademas en una tablet es un suplicio.
     *
     * ⚠️ Los limites que manda el motor son **cuantas pueden QUEDAR**, no
     * cuantas hay que elegir.  Sin darles la vuelta, un "deja como mucho una"
     * saldria como "elige como mucho una" y estaria del reves.
     */
    override fun <T : Any?> order(
        title: String?,
        top: String?,
        remainingObjectsMin: Int,
        remainingObjectsMax: Int,
        sourceChoices: MutableList<T>?,
        destChoices: MutableList<T>?,
        referenceCard: CardView?,
        applyToAll: Boolean,
        canRemember: Boolean,
    ): IGuiGame.OrderResult<T> {
        val fuente = sourceChoices.orEmpty()
        val ya = ArrayList<T>(destChoices.orEmpty())
        if (canRemember && interactivo()) return ordenarRecordando(title, top, fuente, ya, referenceCard)
        if (fuente.isEmpty()) return IGuiGame.OrderResult(ya, false)

        // El orden en que vinieron.  No es "el mejor", es el que no inventa.
        val seguro = {
            val todo = ArrayList(ya)
            todo.addAll(fuente)
            IGuiGame.OrderResult(todo, false)
        }
        if (!interactivo()) return pendiente("order", seguro())

        val n = fuente.size
        val elegirMin = if (remainingObjectsMax < 0) 0 else (n - remainingObjectsMax).coerceAtLeast(0)
        val elegirMax = if (remainingObjectsMin < 0) n else (n - remainingObjectsMin).coerceIn(elegirMin, n)

        // Adjuntar varias Auras o Equipos (Ardenn, decision 434): el motor pide
        // el ORDEN de todas con el titulo de "poner en el campo de batalla", y
        // parece que se eligen cuales.  Se dice lo que es (`AttachOrder`).
        val adjuntar = runCatching { forge.neo.match.AttachOrder.applies(fuente) }.getOrDefault(false)
        val picked = elegir(
            titulo = if (adjuntar) forge.neo.NeoText.get("order.attach.title") else title,
            opciones = fuente,
            min = elegirMin,
            max = maxOf(elegirMin, elegirMax),
            // Y debajo, que queda arriba y que abajo (decision 201): "Closest
            // to top" solo no dice si la 1 es la proxima que robas.  La frase
            // la decide el escritorio, que es quien sabe leer la etiqueta.
            ayuda = if (adjuntar) forge.neo.NeoText.get("order.attach.hint") else listOfNotNull(
                top?.takeIf { it.isNotBlank() },
                runCatching {
                    forge.neo.match.NeoMatchUI.orderHint(top, maxOf(elegirMin, elegirMax))
                }.getOrNull(),
                // Separar en dos pilas (decision 265): que pasa con las que
                // marcas y con las que no.  "Select cards for a face down
                // pile" solo no lo dice.
                runCatching { forge.neo.match.NeoMatchUI.pileHint(title) }.getOrNull(),
            ).joinToString("\n"),
            contexto = referenceCard,
            // "Auto" cuando hay que ordenarlas todas, como en Forge (cartas al
            // fondo de la biblioteca con Thrumming Stone, por ejemplo).
            ordenarTodas = elegirMin == n && n > 1,
        ) ?: return seguro()

        val ordenadas = ArrayList(ya)
        ordenadas.addAll(picked)
        return IGuiGame.OrderResult(ordenadas, false)
    }

    /**
     * ORDENAR DISPAROS SIMULTANEOS, como Forge: "Auto" y "Usar siempre este
     * orden" (marcada de fabrica).  La memoria es del motor
     * (`PlayerControllerHuman.orderedSALookup`); aqui solo se le devuelve el
     * `rememberDecision`.
     *
     * Si la vez anterior NO se marco la casilla, el motor manda aquel orden en
     * `destChoices` con la fuente vacia - "reordena si quieres" -.  Antes eso
     * se devolvia tal cual sin preguntar; ahora sale el dialogo con ese orden
     * ya puesto, que es lo que hace Forge.  Es el mismo cambio que
     * `NeoMatchUI.orderRemembering` en el escritorio.
     */
    private fun <T> ordenarRecordando(
        title: String?,
        top: String?,
        fuente: List<T>,
        ya: List<T>,
        referenceCard: CardView?,
    ): IGuiGame.OrderResult<T> {
        val todas = ArrayList<T>(ya).apply { addAll(fuente) }
        if (todas.isEmpty()) return IGuiGame.OrderResult(todas, false)
        var guardar = false
        val picked = elegir(
            titulo = title,
            opciones = todas,
            min = todas.size,
            max = todas.size,
            ayuda = top.orEmpty(),
            contexto = referenceCard,
            ordenarTodas = true,
            recordar = { guardar = it },
            marcadas = ya.indices.toList(),
        )
        if (picked == null || picked.size != todas.size) return IGuiGame.OrderResult(todas, false)
        if (guardar) ordenesGuardados = true
        // Para las demas tierras, no solo esta (`EntryOrder`, del jar).
        forge.neo.match.NeoMatchUI.orderAnswered(picked, guardar)
        return IGuiGame.OrderResult(ArrayList(picked), guardar)
    }

    /** Si hay algun orden de disparos guardado en esta partida.  Ver [olvidarOrdenes]. */
    @Volatile
    var ordenesGuardados = false
        private set

    /**
     * OLVIDAR LOS ORDENES GUARDADOS: el "Reset Saved Orders" del menu de
     * Forge, y la salida de una casilla que viene marcada de fabrica.
     */
    fun olvidarOrdenes() {
        ordenesGuardados = false
        runCatching {
            gameController?.sendYieldUpdate(forge.gamemodes.match.YieldUpdate.ClearAbilityOrders())
        }.onFailure { Log.w(TAG, "no se han podido olvidar los ordenes", it) }
    }

    /**
     * El menu de habilidades: que quieres hacer con esta carta.
     *
     * Con una sola habilidad **no se pregunta nada**, y eso no es un atajo: un
     * dialogo de una sola opcion es un toque de mas en cada tierra que giras,
     * o sea cinco por turno.  El motor solo manda varias cuando de verdad hay
     * varias.
     */
    override fun getAbilityToPlay(
        hostCard: CardView?,
        abilities: MutableList<SpellAbilityView>?,
        triggerEvent: ITriggerEvent?,
    ): SpellAbilityView? {
        val todas = abilities.orEmpty().toList()
        if (todas.size <= 1) return todas.firstOrNull()
        if (!interactivo()) return pendiente("getAbilityToPlay", todas.firstOrNull())
        // LAS IGUALES, JUNTAS (decision 191).  Marvin, Murderous Mimic tiene las
        // habilidades de todas tus criaturas: con una docena que hacen lo mismo,
        // el menu salia con doce opciones identicas.  `AbilityGroups` es la del
        // escritorio (por el jar): una opcion por grupo, con "xN", y si todo es
        // la misma habilidad se activa sin preguntar, como hace Forge con una.
        val grupos = forge.neo.match.AbilityGroups.of(todas)
        if (grupos.size == 1) return todas[grupos[0].chosen()]
        // Un aura con otra forma de jugarla: el menu de siempre, y el objetivo
        // lo elige el jugador (decision 498).
        auraPendiente = null
        val lista = grupos.map { todas[it.chosen()] }
        val veces = grupos.associate { todas[it.chosen()] to it.size() }
        // Cancelar aqui es "no hago nada", que es exactamente lo que espera el
        // motor si te arrepientes despues de tocar la carta.
        return elegir(
            titulo = hostCard?.currentState?.name.orEmpty().ifBlank { tr("\u00bfQu\u00e9 quieres hacer?") },
            opciones = lista,
            etiqueta = { sa: SpellAbilityView ->
                val n = veces[sa] ?: 1
                sa.description.orEmpty() + if (n > 1) "   \u00d7$n" else ""
            },
            min = 1,
            max = 1,
            contexto = hostCard,
            // `null` es "no hago nada", que es exactamente lo que espera el
            // motor si te arrepientes despues de tocar la carta.  Sin el boton,
            // un toque sin querer sobre un permanente con dos habilidades
            // OBLIGA a activar una.
            cancelable = true,
            // Y el unico sitio donde dos opciones con el mismo texto son la
            // misma carta lanzada de dos maneras.  Ver `Pregunta.Elegir`.
            menuDeHabilidades = true,
        )?.firstOrNull()
    }

    // ------------------------------------------------------------------
    // Los que REPARTEN.  Aqui esta el paso 4b.
    // ------------------------------------------------------------------
    //
    // Estos dos no son "elige N de esta lista": son "reparte N puntos entre
    // estos".  Es otra pieza (un mas/menos por fila con un total que tiene que
    // cuadrar) y por eso tiene su propio dialogo, `RepartoDialog`.
    //
    // Las respuestas automaticas SIGUEN estando y siguen siendo legales: se
    // usan cuando no hay a quien preguntar (modo observador) y cuando nadie
    // contesta.  La diferencia con antes es que ya no son la unica salida.

    /**
     * EL REPARTO DEL DANYO DE COMBATE.
     *
     * Es el unico momento en el que Magic te obliga a repartir a mano, y el
     * motor solo llega aqui cuando de verdad hay algo que decidir: dos
     * bloqueadores o mas, o uno con arrollar (ver
     * `PlayerControllerHuman.assignCombatDamage`, que filtra antes de
     * preguntar).  O sea que si este dialogo sale, sale porque hacia falta.
     *
     * Tres cosas que hay que entender del contrato del motor:
     *
     * 1. **La clave nula ES el defensor.**  Asi representa Forge el danyo que
     *    pasa de largo por arrollar; el propio `PlayerControllerHuman` lo
     *    comprueba con `e.getKey() == null`.  De ahi el molde de [mapaDanyo].
     * 2. **Devolver null es "no asignar"**, y no es lo mismo que repartir
     *    ceros: el motor lo entiende como que el jugador ha declinado.  Solo
     *    vale cuando el propio motor lo permite (`maySkip`).
     * 3. **El orden importa.**  Salvo que el motor diga `overrideOrder`, no se
     *    puede repartir al segundo bloqueador hasta que el primero tenga danyo
     *    letal.  Y **al defensor (arrollar) nunca**, haya orden o no, hasta
     *    que TODOS los bloqueadores tengan el letal.  El motor NO lo vuelve a
     *    comprobar: aplica el reparto que le llega.  Lo hace el dialogo con las
     *    reglas del escritorio (`DamageRules`, via [ReglasReparto]).
     */
    override fun assignCombatDamage(
        attacker: CardView?,
        blockers: MutableList<CardView>?,
        totalDamage: Int,
        defender: GameEntityView?,
        overrideOrder: Boolean,
        maySkip: Boolean,
    ): MutableMap<CardView, Int>? {
        val estado = attacker?.currentState
        val arrolla = estado?.hasTrample() == true && defender != null
        // Los bloqueadores en el orden que manda el motor y, si arrolla, el
        // defensor al final.  Una fila sin carta ES el defensor.
        val objetivos: List<CardView?> =
            blockers.orEmpty().toList() + (if (arrolla) listOf<CardView?>(null) else emptyList())
        if (objetivos.isEmpty() || totalDamage <= 0) return mapaDanyo(objetivos, emptyList())

        val mortal = estado?.hasDeathtouch() == true
        val infecta = estado?.hasInfect() == true
        val letales = objetivos.map { letalDe(it, defender, mortal, infecta) }
        // Letal en orden: es lo que se quiere el 95% de las veces, asi que el
        // dialogo se abre ya resuelto y casi siempre basta con Aceptar.
        val auto = repartoLetal(letales, totalDamage)

        if (!interactivo()) return pendiente("assignCombatDamage", mapaDanyo(objetivos, auto))

        val filas = objetivos.mapIndexed { i, c ->
            Reparto(
                indice = i,
                etiqueta = c?.currentState?.name.orEmpty().ifBlank { nombreDe(defender) },
                carta = c?.let { breve(it) },
                // El tope de cada fila es el TOTAL, no su letal: el exceso hay
                // que poder amontonarlo en alguien porque en Magic no se puede
                // dejar danyo sin repartir.
                tope = totalDamage,
                letal = letales[i],
                // Cuanto hace falta para matarlo.  No sale de la carta: lleva
                // dentro el danyo ya marcado este turno y el toque mortal, que
                // son justo las dos cosas que no se ven mirandola.
                detalle = if (letales[i] > 0) tr("letal {0}", letales[i]) else "",
            )
        }

        val r = MatchHub.preguntar(
            Pregunta.Repartir(
                titulo = tr("Reparte {0} puntos de combate", totalDamage),
                ayuda = if (overrideOrder && arrolla) {
                    tr("Como quieras entre los bloqueadores. Al defensor solo pasa lo que sobre cuando todos tengan lo justo para morir.")
                } else if (overrideOrder) {
                    tr("Como quieras entre los objetivos.")
                } else {
                    tr("En orden: hasta que uno no reciba lo justo para morir, no se puede pasar al siguiente.")
                },
                filas = filas,
                total = totalDamage,
                contexto = attacker?.let { breve(it) },
                enOrden = !overrideOrder,
                // La casilla de arrollar va con orden SIEMPRE: overrideOrder
                // quita el orden entre bloqueadores, no esta regla.  Hasta el
                // 25-09-2026 no se distinguia, y con arrollar se podia mandar
                // todo al jugador sin tocar a los bloqueadores.
                defensor = objetivos.map { it == null },
                sePuedeSaltar = maySkip,
                inicial = auto,
            )
        )

        val respuesta = r as? Respuesta.Repartidas
            // Nadie contesto (se abandono con el dialogo abierto): lo legal.
            ?: return mapaDanyo(objetivos, auto)
        val cantidades = respuesta.cantidades
            // "No asignar".  Null a proposito: el motor lo espera asi.
            ?: return null
        return mapaDanyo(objetivos, cantidades)
    }

    /**
     * "REPARTE N ENTRE ESTOS", que no siempre es danyo.
     *
     * ⚠️ **Esto contestaba solo y no hacia ruido**, y no era inocuo: por aqui
     * pasa **que mana produce una tierra de filtro**
     * (`PlayerControllerHuman.specifyManaCombo` acaba en este metodo), y el
     * orden de `ColorSet` pone el rojo antes que el blanco, asi que darle todo
     * al primer objetivo hacia que una *Rugged Prairie* produjera siempre
     * {R}{R} sin preguntar nada.  Es un fallo que el escritorio se comio
     * jugando - esta escrito en su `AmountDialog` - y aqui llegaba heredado.
     *
     * Tambien pasan por aqui los repartos de un hechizo con varios objetivos
     * (`DividedAsYouChoose`) y los escudos de `divideShield`.
     *
     * **El valor del mapa es el TOPE de cada objetivo**, no lo que lleva
     * asignado: en el combo de mana son las copias que deja el efecto (o 1 si
     * pide colores distintos), y en un reparto entre objetivos es el total.
     */
    override fun assignGenericAmount(
        effectSource: CardView?,
        targets: MutableMap<Any, Int>?,
        amount: Int,
        atLeastOne: Boolean,
        amountLabel: String?,
    ): MutableMap<Any, Int> {
        val fuente = targets.orEmpty()
        if (fuente.isEmpty() || amount <= 0) return LinkedHashMap()

        val claves = fuente.keys.toList()
        val topes = claves.map { k ->
            val tope = fuente[k] ?: 0
            // Sin tope declarado el tope es el total: nunca se puede repartir
            // mas de lo que hay.
            if (tope <= 0) amount else minOf(tope, amount)
        }
        val seguro = { mapaCantidades(claves, repartoSimple(topes, amount, atLeastOne)) }

        // Con un solo objetivo no hay nada que repartir, y preguntar seria un
        // dialogo con una sola respuesta posible - o sea un toque de mas.
        if (claves.size == 1) return seguro()
        if (!interactivo()) return pendiente("assignGenericAmount", seguro())

        val cosa = amountLabel.orEmpty().trim().ifBlank { tr("puntos") }
        val r = MatchHub.preguntar(
            Pregunta.Repartir(
                titulo = tr("Reparte {0} {1}", amount, cosa),
                ayuda = nombreDeCarta(effectSource),
                filas = claves.mapIndexed { i, k -> filaDe(i, k, topes[i]) },
                total = amount,
                contexto = effectSource?.let { breve(it) },
                minimoUno = atLeastOne,
                // NO se abre con el reparto hecho, al reves que el danyo.  Alli
                // el letal en orden es lo que quieres casi siempre; aqui no hay
                // ningun "casi siempre" - entre {R}{R} y {W}{W} no hay respuesta
                // por defecto, y ofrecer una es justo lo que estaba mal.
                inicial = repartoMinimo(topes, amount, atLeastOne),
            )
        )
        val cantidades = (r as? Respuesta.Repartidas)?.cantidades ?: return seguro()
        return mapaCantidades(claves, cantidades)
    }

    // ------------------------------------------------------------------
    // Las cuentas del reparto
    // ------------------------------------------------------------------

    /**
     * CUANTO DANYO HACE FALTA PARA MATAR A ESTO.
     *
     * No sale de mirar la carta: `getLethalDamage()` ya descuenta el danyo que
     * lleva marcado este turno, un planeswalker se mide en lealtad y un jugador
     * en vidas (o en venenos, si el atacante infecta).  Y el toque mortal lo
     * baja todo a uno, que es la diferencia entre repartir 6 a un 6/6 y
     * repartir 1.
     *
     * @param c null es la fila del DEFENSOR, que solo existe si hay arrollar.
     */
    private fun letalDe(
        c: CardView?,
        defensor: GameEntityView?,
        mortal: Boolean,
        infecta: Boolean,
    ): Int {
        if (c == null) {
            (defensor as? PlayerView)?.let { p ->
                return if (infecta) maxOf(1, venenoParaPerder()) else maxOf(1, p.life)
            }
            (defensor as? CardView)?.let { return lealtadDe(it) }
            return 1
        }
        if (c.currentState?.isPlaneswalker == true) return lealtadDe(c)
        val letal = maxOf(0, runCatching { c.lethalDamage }.getOrDefault(1))
        return if (mortal) minOf(letal, 1) else letal
    }

    private fun lealtadDe(pw: CardView): Int =
        runCatching { pw.currentState?.loyalty?.toInt() ?: 1 }.getOrDefault(1)

    /** Cuantos venenos matan en esta partida.  Diez, salvo que el formato diga otra cosa. */
    private fun venenoParaPerder(): Int =
        runCatching { gameView?.poisonCountersToLose ?: 10 }.getOrDefault(10)

    /**
     * LETAL EN ORDEN, y el exceso al ultimo.
     *
     * Es el reparto por defecto del danyo de combate y tambien la respuesta
     * segura cuando no hay a quien preguntar.  Lo que sobra se amontona en el
     * ultimo objetivo porque en Magic el exceso hay que asignarlo igual: un
     * mapa que no sume el total lo rechaza el motor.
     */
    private fun repartoLetal(letales: List<Int>, total: Int): List<Int> {
        val fuera = MutableList(letales.size) { 0 }
        if (fuera.isEmpty() || total <= 0) return fuera
        var queda = total
        for (i in fuera.indices) {
            if (queda <= 0) break
            val da = minOf(maxOf(letales[i], 0), queda)
            fuera[i] = da
            queda -= da
        }
        if (queda > 0) fuera[fuera.size - 1] += queda
        return fuera
    }

    /**
     * Un reparto legal sin preguntar: que sume el total y que nadie pase de su
     * tope.  Es el `autoSplit` del escritorio, y se usa cuando somos
     * espectadores o cuando nadie contesto.
     */
    private fun repartoSimple(topes: List<Int>, total: Int, unoACadaUno: Boolean): List<Int> {
        val fuera = repartoMinimo(topes, total, unoACadaUno).toMutableList()
        var queda = total - fuera.sum()
        for (i in fuera.indices) {
            if (queda <= 0) break
            val hueco = minOf(queda, maxOf(0, topes[i] - fuera[i]))
            fuera[i] += hueco
            queda -= hueco
        }
        return fuera
    }

    /** El minimo legal: nada, o uno a cada objetivo si el motor lo exige. */
    private fun repartoMinimo(topes: List<Int>, total: Int, unoACadaUno: Boolean): List<Int> {
        val uno = unoACadaUno && total >= topes.size
        return topes.map { if (uno) minOf(1, it) else 0 }
    }

    /**
     * El mapa del danyo que espera el motor.
     *
     * **La clave nula es el defensor** (arrollar), y un `LinkedHashMap` la
     * admite; el tipo de Kotlin no, de ahi el molde. El borrado de tipos hace
     * que en ejecucion sean el mismo mapa, y el motor solo mira las claves.
     */
    @Suppress("UNCHECKED_CAST")
    private fun mapaDanyo(objetivos: List<CardView?>, cantidades: List<Int>): MutableMap<CardView, Int> {
        val salida = LinkedHashMap<CardView?, Int>()
        objetivos.forEachIndexed { i, c -> salida[c] = cantidades.getOrElse(i) { 0 } }
        return salida as MutableMap<CardView, Int>
    }

    private fun mapaCantidades(claves: List<Any>, cantidades: List<Int>): MutableMap<Any, Int> {
        val salida = LinkedHashMap<Any, Int>()
        claves.forEachIndexed { i, k -> salida[k] = cantidades.getOrElse(i) { 0 } }
        return salida
    }

    /**
     * De la clave del motor a una fila del dialogo.  El unico sitio que conoce
     * los tipos, igual que [opcionDe] para el dialogo de elegir.
     *
     * Los tres que llegan de verdad: un COLOR (la tierra de filtro), una CARTA
     * y un JUGADOR.  El color se pinta como pastilla y no como la palabra
     * "rojo": un simbolo de mana se reconoce sin leerlo.
     */
    private fun filaDe(i: Int, clave: Any?, tope: Int): Reparto = when (clave) {
        is MagicColor.Color -> Reparto(
            indice = i,
            etiqueta = runCatching { clave.translatedName }.getOrNull().orEmpty()
                .ifBlank { clave.shortName.orEmpty() },
            tope = tope,
            mascara = clave.colorMask.toInt(),
        )
        is CardView -> Reparto(
            indice = i,
            etiqueta = clave.currentState?.name.orEmpty(),
            carta = breve(clave),
            tope = tope,
            detalle = clave.controller?.name.orEmpty(),
        )
        is PlayerView -> Reparto(
            indice = i,
            etiqueta = clave.name.orEmpty(),
            tope = tope,
            detalle = tr("{0} vidas", clave.life),
        )
        else -> Reparto(indice = i, etiqueta = clave?.toString().orEmpty(), tope = tope)
    }

    /** Como se llama el defensor: un jugador, o el planeswalker al que atacan. */
    private fun nombreDe(entidad: GameEntityView?): String = when (entidad) {
        is PlayerView -> entidad.name.orEmpty().ifBlank { tr("El defensor") }
        is CardView -> entidad.currentState?.name.orEmpty().ifBlank { tr("El defensor") }
        else -> tr("El defensor")
    }

    private fun nombreDeCarta(c: CardView?): String = c?.currentState?.name.orEmpty()

    /**
     * "Pon estas cartas encima o debajo de tu biblioteca."
     *
     * El unico camino real por el que el motor llega aqui es
     * `PlayerControllerHuman.arrangeForScry`, y solo si `UI_SELECT_FROM_CARD_DISPLAYS`
     * esta encendido - que aqui esta apagado a proposito (decision 22)
     * precisamente porque ese camino le ensenya al jugador la biblioteca
     * ENTERA para poder arrastrar dentro de ella, y la biblioteca **no se
     * ensenya nunca** (decision 24). O sea que HOY esto no se llama jugando:
     * el motor pregunta con `many()` + `order()` en su lugar, que son la
     * misma pieza de siempre.
     *
     * Pero el contrato es general (DECISIONES 25) y hay que contestarlo de
     * verdad, no solo dejarlo pasar: se pregunta SOLO por [manipulable] - las
     * unicas cartas que el motor deja mover, y las unicas cuya identidad ya
     * conoce el jugador (en un scry, ya reveladas) - y **nunca** se ensenya ni
     * se toca el resto de [cards], que podria ser el resto de la biblioteca.
     * Las fijas se quedan exactamente donde estaban.
     *
     * Se reutiliza el mismo dialogo de elegir de siempre ([elegir]), con la
     * misma idea que usa el escritorio cuando el visor de zonas no esta
     * disponible: primero "cuales van abajo" (una eleccion multiple; el orden
     * de los toques es el orden en que caen), despues el orden de las que
     * quedan arriba (el orden de los toques es el orden de llegada, igual que
     * en `order()`). Dos preguntas en vez de un arrastre, y ni una carta de
     * mas en pantalla.
     */
    override fun manipulateCardList(
        title: String?,
        cards: MutableIterable<CardView>?,
        manipulable: MutableIterable<CardView>?,
        secondPile: ZoneType?,
    ): MutableList<CardView> {
        val todas = cards?.toList().orEmpty()
        val moviles = manipulable?.toList().orEmpty().filter { it in todas }
        val seguro = { ArrayList(todas) }
        if (moviles.isEmpty()) return seguro()
        if (!interactivo()) return pendiente("manipulateCardList", seguro())

        // Desde Forge #13013 el contrato es siempre el mismo: un monton
        // encima de la biblioteca y otro en [secondPile] (el fondo de la
        // biblioteca en un scry, el cementerio en un surveil). Las fijas se
        // quedan donde estaban y las moviles van a los dos extremos, que es
        // justo lo que espera `PlayerControllerHuman.arrangeForMove`.
        val fijas = todas.filterNot { it in moviles }
        val arriba: List<CardView>
        val abajo: List<CardView>

        run {
            abajo = if (moviles.size > 1) {
                elegir(
                    title, moviles, 0, moviles.size,
                    ayuda = tr("Toca las que quieres al fondo de la biblioteca, en el orden en que caen. Las que dejes sin tocar van arriba."),
                ) ?: return seguro()
            } else {
                emptyList()
            }
            val restantes = moviles.filterNot { it in abajo }
            arriba = if (restantes.size > 1) {
                elegir(
                    title, restantes, restantes.size, restantes.size,
                    ayuda = tr("Ahora el orden encima de la biblioteca: la primera que toques queda arriba del todo."),
                ) ?: return seguro()
            } else {
                restantes
            }
        }

        val salida = ArrayList<CardView>(arriba.size + fijas.size + abajo.size)
        salida.addAll(arriba)
        salida.addAll(fijas)
        salida.addAll(abajo)
        return salida
    }

    /**
     * EL BANQUILLO ENTRE PARTIDAS DE UN AL MEJOR DE 3 (decision 431).
     *
     * El motor solo llama aqui cuando el formato lo admite (Commander no) y
     * antes de la segunda partida en adelante.  Como el escritorio: se ofrece
     * el pool ENTERO - lo que estaba en el mazo mas el banquillo - con el mazo
     * de ahora ya marcado, y se elige el mazo nuevo, de cualquier tamanyo legal
     * del formato.  El pool y el margen los calcula el jar (`BestOf`); el motor
     * valida el resultado y vuelve a preguntar si algo no cuadra.
     *
     * Null es "deja el mazo como estaba": sin jugador en este aparato, o sin
     * nada en el banquillo que cambiar.
     */
    /**
     * Gancho de prueba (decision 431, `Pruebas.banquilloDePrueba`): el banquillo
     * con tu mazo, por el mismo camino que el motor, en un hilo aparte (espera
     * la respuesta).  Dice en el registro con cuantas cartas te quedas.
     */
    internal fun probarBanquillo(): Boolean {
        val mazo = runCatching { gameView?.match?.players?.firstOrNull()?.deck }.getOrNull()
        if (mazo == null) {
            Log.w(TAG, "banquillo de prueba: aun no hay mazo")
            return false
        }
        Thread {
            // Un mazo sin banquillo (casi todos los de Forge) no le deja al
            // motor nada que preguntar: se le inventa uno con 15 del propio mazo.
            var banquillo = mazo.get(forge.deck.DeckSection.Sideboard) ?: CardPool()
            if (banquillo.isEmpty) {
                banquillo = CardPool()
                mazo.main.toFlatList().takeLast(15).forEach { banquillo.add(it) }
            }
            val r = sideboard(banquillo, mazo.main, null)
            Log.i(TAG, "banquillo de prueba: " + (r?.size ?: -1) + " cartas en el mazo nuevo")
        }.start()
        return true
    }

    override fun sideboard(
        sideboard: CardPool?,
        main: CardPool?,
        message: String?,
    ): MutableList<PaperCard>? {
        if (sideboard == null || main == null || !hasLocalPlayers()) return null
        val actual = main.toFlatList()
        val pozo = forge.neo.match.BestOf.sideboardPool(sideboard, main)
        if (pozo.size <= actual.size) return null
        val rango = forge.neo.match.BestOf.legalMainRange(gameView?.gameType, actual.size, pozo.size)
        // El mazo de ahora, marcado: cada copia con su propia opcion.
        val usadas = BooleanArray(pozo.size)
        val marcadas = ArrayList<Int>(actual.size)
        for (c in actual) {
            val i = pozo.indices.firstOrNull { !usadas[it] && pozo[it] == c } ?: continue
            usadas[i] = true
            marcadas.add(i)
        }
        // Las copias JUNTAS (decision 610): por nombre, con cuantas empiezan en
        // el mazo.  El orden del pozo se respeta, asi que el mazo sale primero.
        val enMazo = marcadas.toHashSet()
        val porNombre = LinkedHashMap<String, MutableList<Int>>()
        for (i in pozo.indices) porNombre.getOrPut(pozo[i].name) { ArrayList() }.add(i)
        val grupos = porNombre.map { (nombre, indices) ->
            val papel = pozo[indices[0]]
            val carta = runCatching { DeckLoader.retratarCarta(papel) }.getOrNull()
            GrupoDeBanquillo(
                nombre = carta?.nombre?.ifBlank { null } ?: nombre,
                carta = carta,
                // Las del mazo primero: son las que se devuelven al motor.
                indices = indices.sortedBy { if (it in enMazo) 0 else 1 },
                enMazo = indices.count { it in enMazo },
                tipos = tiposDeBanquillo(papel),
                busqueda = plegarBusqueda(listOf(nombre, carta?.nombre, carta?.tipo, carta?.texto,
                    papel.rules.type.toString(), papel.rules.oracleText).joinToString(" ") { it.orEmpty() }),
            )
        }
        val r = MatchHub.preguntar(
            Pregunta.Banquillo(forge.neo.NeoText.get("sideboard.title"), grupos, rango[0], rango[1])
        )
        val indices = (r as? Respuesta.Elegidas)?.indices ?: return null
        return ArrayList(indices.mapNotNull { pozo.getOrNull(it) })
    }

    /** Los bits de [TipoDeBanquillo] de una carta (instantaneos y conjuros, en "hechizos"). */
    private fun tiposDeBanquillo(c: PaperCard): Int {
        val t = c.rules.type
        var b = 0
        if (t.isCreature) b = b or TipoDeBanquillo.CRIATURA.bit
        if (t.isInstant || t.isSorcery) b = b or TipoDeBanquillo.HECHIZO.bit
        if (t.isArtifact) b = b or TipoDeBanquillo.ARTEFACTO.bit
        if (t.isEnchantment) b = b or TipoDeBanquillo.ENCANTAMIENTO.bit
        if (t.isPlaneswalker) b = b or TipoDeBanquillo.PLANESWALKER.bit
        if (t.isBattle) b = b or TipoDeBanquillo.BATALLA.bit
        if (t.isLand) b = b or TipoDeBanquillo.TIERRA.bit
        return b
    }

    /** Minusculas y sin tildes, como el buscador del dialogo. */
    private fun plegarBusqueda(s: String): String =
        java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
            .replace(Regex("\\p{M}"), "").replace("æ", "ae")

    // ------------------------------------------------------------------
    // Zonas.  Decision 28: lo que el motor marca para elegir abre su zona -
    // es lo que necesita un hechizo para apuntar a una carta oculta
    // (Regrowth, Eternal Witness, Unearth...).  `getChoices`/tutores NO
    // pasan por aqui: van por el dialogo de elegir (decision 22), que sigue
    // igual.
    // ------------------------------------------------------------------

    /**
     * Lo que queda de `openZones` desde el "IGuiGame cleanup" de Forge (#12056,
     * 28-09-2026): el aviso de que hay objetivos validos en el EXILIO
     * (`FControlGameEventHandler`: una carta presagiada o planeada).  No tiene
     * pareja de cierre - ver [cerrarZonaDelMotor].
     *
     * Battlefield, Hand y Stack se descartan porque ya se ven en la mesa sin
     * abrir nada, y Library porque decision 24 es tajante: **nunca** se
     * ensenya.
     */
    override fun openZones(
        controller: PlayerView?,
        zones: MutableCollection<ZoneType>?,
        players: MutableMap<PlayerView, Any>?,
    ) {
        // Mirando a dos IAs no hay nada que elegir: se abria sola el exilio de una.
        if (!interactivo() || zones.isNullOrEmpty() || players.isNullOrEmpty()) return
        val actualizaciones = PlayerZoneUpdates()
        for (jugador in players.keys) {
            for (zona in zones) {
                if (zonaAbrible(zona)) actualizaciones.add(PlayerZoneUpdate(jugador, zona))
            }
        }
        abrirPrimeraZonaConCartas(actualizaciones)
    }

    /**
     * Si la zona que se ve la abrio una eleccion ([abrirZonasDeLaEleccion]),
     * para que [clearSelectables] cierre solo esa y no una que el motor abrio
     * por su cuenta.
     */
    @Volatile
    private var zonaDeLaEleccion = false

    /**
     * "Abre las zonas de lo que se te marca": la pieza de verdad de la decision
     * 28.  Hasta el 28-09-2026 la pedia el motor - `TargetSelection` con
     * `openZones` + `restoreOldZones`, e `InputSelectEntitiesFromList` con
     * `tempShowZones` + `hideZones` -, y el "IGuiGame cleanup" de Forge (#12056)
     * quito esas cuatro llamadas: ahora la interfaz abre ella misma las zonas
     * de lo que le llega por `setSelectables`, como `CMatchUI` en el escritorio
     * (y `NeoMatchUI.setSelectables`).  Un maximo de 0 es "solo resaltar": no
     * se abre nada.
     */
    private fun abrirZonasDeLaEleccion(cards: Iterable<CardView>?, max: Int) {
        if (max <= 0 || cards == null) return
        val actualizaciones = PlayerZoneUpdates()
        for (c in cards) {
            val zona = c?.zone ?: continue
            val duenyo = c.owner ?: continue
            if (zonaAbrible(zona)) actualizaciones.add(PlayerZoneUpdate(duenyo, zona))
        }
        if (actualizaciones.isEmpty()) return
        abrirPrimeraZonaConCartas(actualizaciones)
        zonaDeLaEleccion = true
    }

    /**
     * SE ENSENYA UNA, Y LAS DEMAS SON PESTANYAS.  Con objetivos repartidos
     * entre varias zonas se abre la primera que tenga cartas, y el resto queda
     * en [zonasDelMotor] para que el visor las ofrezca.  Hasta el 27-09-2026
     * las demas se perdian: "target creature card in A graveyard" (The Scarab
     * God, Cemetery Reaper) abre un cementerio por jugador, y el del rival no
     * habia forma de verlo (decision 151).
     */
    private fun abrirPrimeraZonaConCartas(actualizaciones: Iterable<PlayerZoneUpdate>?) {
        // Todas las que tienen cartas, para las pestanyas del visor.  Una zona
        // vacia no puede tener el objetivo, asi que no se ofrece.
        val todas = mutableListOf<Pair<Int, ZoneType>>()
        for (u in actualizaciones ?: return) {
            val jugador = u.player ?: continue
            for (zona in u.zones) {
                if (!zonaAbrible(zona)) continue
                val par = jugador.id to zona
                if (par !in todas && runCatching { jugador.getZoneSize(zona) }.getOrDefault(0) > 0) todas += par
            }
        }
        zonasDelMotor = todas
        for (u in actualizaciones) {
            val jugador = u.player ?: continue
            for (zona in u.zones) {
                // El mismo filtro que openZones, y hace falta aqui TAMBIEN:
                // `setSelectables` lo llama tambien `InputSelectEntitiesFromList`
                // para descartar de tu PROPIA mano (util.useSelectCardsInput deja
                // pasar Hand/Battlefield aunque el pref este apagado), y esas dos
                // zonas ya se ven en la mesa (`ManoDelJugador`).  Sin el filtro,
                // descartar abria un panel duplicado tapando la mesa entera para
                // ensenyar las mismas siete cartas que ya estan debajo.
                // Probado de verdad: sin esto, el "Mano del autor" salia dos veces.
                if (!zonaAbrible(zona)) continue
                if (runCatching { jugador.getZoneSize(zona) }.getOrDefault(0) > 0) {
                    zonaDelMotor = jugador.id to zona
                    marcarSucio()
                    return
                }
            }
        }
    }

    private fun zonaAbrible(zona: ZoneType): Boolean = when (zona) {
        ZoneType.Battlefield, ZoneType.Hand, ZoneType.Stack, ZoneType.Library -> false
        else -> true
    }

    companion object {
        private const val TAG = "NeoMatch"

        /** El ajuste de la ronda al lado del turno (decision 348). */
        internal const val MOSTRAR_RONDA = "mostrarRonda"

        /** El ajuste de sacar Deshacer al menu (decision 391). */
        internal const val DESHACER_EN_MENU = "deshacerEnMenu"

        /** El ajuste del registro detallado (decision 342). */
        internal const val REGISTRO_DETALLADO = "registroDetallado"

        /** El "LOG STACK_ADD: " de las lineas del registro de siempre dentro del detallado. */
        private val LOG_TIPO = Regex("""^LOG [A-Z_]+: """)

        /** El " (12)" que el motor pone detras del nombre de cada carta en el texto de la pila. */
        private val NUMERO_DE_CARTA = Regex(""" \(\d+\)""")

        /** El seguro de [esperarMientrasLee]: cinco minutos mirando una carta no los hace nadie. */
        private const val TOPE_DE_LECTURA_MS = 5 * 60 * 1000L

        /** Donde se guardan las paradas de fase entre partidas (decision 155). */
        private const val PARADAS_MIAS = "androidPhaseStopsMine"
        private const val PARADAS_RIVAL = "androidPhaseStopsOpponent"

        /**
         * Cuantas veces seguidas se pulsa "Auto" solo antes de dejarselo al
         * jugador.  Un pago normal son una o dos; mas que esto significa que el
         * motor no consigue cerrarlo, y entonces mas vale ensenyar el boton que
         * quedarse dando vueltas con la pantalla quieta.
         */
        private const val MAX_AUTO_PAGOS = 8

        /**
         * Cuantas pulsaciones se descartan sobre el MISMO pago antes de avisar.
         *
         * Dos es el ruido normal: al completarse un pago el motor manda otro
         * aviso de botonera antes de cerrarlo, y esa pulsacion sobra.  De la
         * tercera en adelante ya no es ruido - es que aquella pulsacion no
         * basto -, y eso hay que decirlo en vez de dejar la mesa quieta.
         */
        private const val MAX_REPETIDAS = 3

        /** Lo que espera un segundo "Auto" sobre el mismo pago (decision 520). */
        private const val HUECO_ENTRE_AUTOS = 1500L

        /** Lo que espera el "Auto" automatico, como el escritorio (decision 520). */
        private const val RESPIRO_DEL_AUTO = 250L

        /**
         * Una linea en blanco: el separador que usa `InputSelectTargets` entre
         * el recordatorio de la carta y la instruccion concreta.
         *
         * `\\R` es cualquier salto de linea, que hace falta porque el motor
         * escribe con `System.lineSeparator()` y esto tambien tiene que valer
         * para un mensaje que llegue de una partida en red desde Windows.
         */
        /**
         * Que entradas del registro se ensenyan.
         *
         * La misma lista que `GameLogView.INTERESTING` del escritorio.  PHASE y
         * MANA se quedan fuera a proposito: cambian varias veces por turno, no
         * explican nada y ahogarian lo unico que importa.
         */
        private val TIPOS_DE_REGISTRO: Set<forge.game.GameLogEntryType> = java.util.EnumSet.of(
            forge.game.GameLogEntryType.STACK_ADD,
            forge.game.GameLogEntryType.STACK_RESOLVE,
            forge.game.GameLogEntryType.ZONE_CHANGE,
            forge.game.GameLogEntryType.DAMAGE,
            forge.game.GameLogEntryType.LIFE,
            forge.game.GameLogEntryType.COMBAT,
            forge.game.GameLogEntryType.DISCARD,
            forge.game.GameLogEntryType.LAND,
            forge.game.GameLogEntryType.EFFECT_REPLACED,
            forge.game.GameLogEntryType.TURN,
            forge.game.GameLogEntryType.MULLIGAN,
            forge.game.GameLogEntryType.INFORMATION,
        )

        private val LINEA_EN_BLANCO = Regex("\\R[ \\t]*\\R")
    }
}

/** Ver [AndroidMatchUI.impresas].  Una sola cache para todas las partidas. */
private val IMPRESAS = java.util.concurrent.ConcurrentHashMap<String, IntArray>()
