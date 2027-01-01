package forge.neo.android.engine

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import forge.deck.Deck
import forge.gamemodes.match.GameLobby
import forge.gamemodes.match.LobbySlotType
import forge.gamemodes.net.ChatMessage
import forge.gamemodes.net.event.UpdateLobbyPlayerEvent
import forge.interfaces.IPlayerChangeListener
import forge.localinstance.properties.ForgeConstants
import forge.neo.android.ui.Ajustes
import forge.neo.android.ui.tr
import forge.neo.match.NeoFormat
import forge.neo.net.NeoLobby
import forge.neo.net.NeoOnline
import forge.neo.net.NetPhrases
import forge.neo.net.NetReach
import java.util.concurrent.Executors

/**
 * LA PARTIDA EN RED (27-09-2026): hospedar o unirse, la sala, y la mesa.
 *
 * Todo lo que no es pantalla es del escritorio y llega por el jar (regla 2.2):
 * `NeoOnline` entra por `NetConnectUtil` - el camino oficial de Forge, con sus
 * comandos de anfitrion y su aviso de versiones distintas - y `NeoLobby`
 * decide que se juega, que mazo le toca a una IA, quien puede quitar que
 * asiento.  El protocolo es el de Forge, asi que **un movil y un PC con la
 * misma version juegan en la misma sala**.
 *
 * Aqui hay lo que en el PC es `LobbyScreen` sin JavaFX, con la misma regla de
 * siempre: el `GameLobby` es un objeto VIVO que tocan los hilos de netty, asi
 * que no cruza a Compose.  Cruza [Sala], un retrato inmutable que se rehace en
 * un hilo propio ([sala]) cada vez que Forge avisa de algo.
 *
 * Y la mesa es la de siempre: el motor la pide con `getNewGuiGame()` - el
 * anfitrion al empezar, el invitado al conectar - y se le da una
 * `AndroidMatchUI` que avisa al abrirse ([enPartida]).  Lo que el invitado
 * necesitaba de mas vive en dos sitios: la base `NetworkGuiGame` de
 * `AndroidMatchUI` y el hilo de red de `NeoThreads.onRed`.
 *
 * Lo que NO esta todavia, y se dice: el draft y el sellado en red (en el PC
 * son un evento entero de media hora) y la comprobacion de si se llega desde
 * internet (`NetReach` pregunta al router por UPnP, que aqui no esta montado).
 */
object OnlineBridge {

    private const val TAG = "NeoRed"

    data class Asiento(
        val indice: Int,
        val nombre: String,
        /** "Tu", "IA", "Amigo" o "Esperando a alguien". */
        val quien: String,
        val abierto: Boolean,
        val mazo: String?,
        val listo: Boolean,
        val puedoEditar: Boolean,
        val puedoQuitar: Boolean,
        val soyYo: Boolean,
        val esIA: Boolean,
        /** 0..7, como el desplegable "Equipo" de Forge. */
        val equipo: Int,
        /** Es el archienemigo (con uno contra todos, decision 329). */
        val archienemigo: Boolean = false,
    )

    data class Sala(
        val anfitrion: Boolean = false,
        /** Todavia no hay lobby atado: conectando, o hospedando. */
        val conectando: Boolean = true,
        val fallo: String? = null,
        val estado: String = "",
        val formato: NeoFormat? = null,
        val asientos: List<Asiento> = emptyList(),
        val puedeEmpezar: Boolean = false,
        val partidaEnCurso: Boolean = false,
        /** {nombre de la red, ip:puerto}.  Solo el anfitrion. */
        val direcciones: List<Pair<String, String>> = emptyList(),
        val chat: List<String> = emptyList(),
        /** Archenemy en la sala (decision 329): nadie, uno contra todos o todos. */
        val archienemigo: NeoLobby.Archenemy = NeoLobby.Archenemy.OFF,
        /** Si el modo lo admite (los construidos, como en local; no en Momir ni en limitado). */
        val archienemigoPosible: Boolean = false,
        /** Planechase en la sala (Discord, 10-11-2026), encima del modo como Archenemy. */
        val planechase: Boolean = false,
        /** Si el modo lo admite (los construidos; no en Momir ni en limitado). */
        val planechasePosible: Boolean = false,
        /** Tiny Leaders a 20 vidas (decision 949): solo lo ve el anfitrion; a los demas se lo dice el chat. */
        val veinteVidas: Boolean = false,
        val veinteVidasPosible: Boolean = false,
        /** Two-Headed Giant en la sala (decision 774): parejas por asiento, 0+1 contra 2+3. */
        val dosCabezas: Boolean = false,
        /** Si el modo lo admite (Commander y Estandar, como en local). */
        val dosCabezasPosible: Boolean = false,
        /** Con 2HG, si hay justo cuatro asientos y los cuatro ocupados (si no, no se puede empezar). */
        val dosCabezasAsientosBien: Boolean = true,
        /** El tipo de partida (decision 839): lo que manda que se ensenya debajo.  Sale de la sala (NeoLobby.kindOf). */
        val tipo: NeoLobby.Kind = NeoLobby.Kind.FREE,
        /** La Horda en la sala (decision 838): a cual se juega, o null.  Al invitado le llega por el chat. */
        val horda: forge.neo.net.NetHorde? = null,
        /** Si el modo la admite (los que llevan mazo; no en Momir ni en limitado). */
        val hordaPosible: Boolean = false,
        /** Con la Horda, si caben los supervivientes (cuatro como mucho). */
        val hordaAsientosBien: Boolean = true,
    ) {
        val necesitaMazo: Boolean get() = formato?.let { NeoLobby.needsDeck(it) } ?: true

        /** El nombre del archienemigo, con uno contra todos. */
        val nombreDelArchienemigo: String get() = asientos.firstOrNull { it.archienemigo && !it.abierto }?.nombre ?: "?"
    }

    /** Lo que se pinta.  Estado de Compose: la pantalla se repinta sola. */
    var sala by mutableStateOf<Sala?>(null)
        private set

    /** Hay una partida en red en la mesa: se ensenya la mesa y no la sala. */
    var enPartida by mutableStateOf(false)
        private set

    /**
     * EL CHAT EN LA MESA (decision 316): cuanto ha llegado sin que se este
     * viendo, para el numero del boton, y la ultima linea con un contador
     * delante, para el aviso que sale unos segundos encima de la mesa (el
     * contador hace que dos lineas iguales seguidas cuenten como dos).  Solo
     * con la partida en marcha: en la sala el chat esta siempre a la vista.
     */
    var chatSinLeer by mutableStateOf(0)
        private set
    var chatNuevo by mutableStateOf<Pair<Int, String>?>(null)
        private set
    private var chatVisible = false

    /** El panel del chat se abre (o se cierra) en la mesa.  Hilo de interfaz. */
    fun chatALaVista(abierto: Boolean) {
        chatVisible = abierto
        if (abierto) {
            chatSinLeer = 0
            chatNuevo = null
        }
    }

    /** A donde nos unimos la ultima vez, para "volver a unirme". */
    var ultimaDireccion: String = ""
        private set

    // ---- lo vivo, solo desde el hilo de la sala ----------------------------

    /**
     * Un hilo propio y no el del motor: con la partida en marcha el del motor
     * esta ocupado, y la sala tiene que seguir atendiendo el chat y a quien se
     * cae.  Tampoco el de netty: rehacer el retrato lee el lobby entero.
     */
    private val hilo = Executors.newSingleThreadExecutor { r ->
        Thread(r, "neo-sala").apply { isDaemon = true }
    }

    @Volatile
    private var online: NeoOnline? = null
    private var lobby: GameLobby? = null
    private var cambios: IPlayerChangeListener? = null
    private var anfitrion = false
    private var fallo: String? = null
    private var primerRepaso = true
    private var formatoVisto: NeoFormat? = null
    private var archienemigoVisto = NeoLobby.Archenemy.OFF
    private var asientoArchienemigoVisto = -1
    private var planechaseVisto = false
    private var dosCabezasVisto = false
    private var hordaVista: forge.neo.net.NetHorde? = null
    private val chat = ArrayList<String>()

    /** Lo que Forge tiene que saber de la pantalla.  Llega en cualquier hilo. */
    private val vista = object : NeoOnline.View {
        override fun bindLobby(l: GameLobby) {
            hilo.execute {
                lobby = l
                // El modo lo pone el anfitrion, Commander de salida; el
                // invitado lo recibe por el cable.
                if (anfitrion) runCatching { NeoLobby.setFormat(l, NeoFormat.COMMANDER) }
                refrescar()
            }
        }

        override fun addChat(message: ChatMessage?) {
            if (message == null) return
            // Los avisos del servidor llegan en ingles: NetPhrases los lee y
            // los dice en el idioma del jugador (y marca quien se ha caido).
            val leida = runCatching { NetPhrases.read(message.source, message.message) }.getOrNull()
            // Modo streamer: tampoco por aqui (NetPhrases ya la tapa; esto es si falla).
            val frase = forge.neo.net.StreamerMode.hide(leida?.text() ?: message.message.orEmpty())
            anotar(frase)
            // Que alguien se ha caido (o ha vuelto) es de la PARTIDA, no
            // charla: sale encima de la mesa aunque se hayan apagado los
            // mensajes del chat (decision 319).
            val deLaPartida = leida?.kind() == NetPhrases.Kind.DISCONNECTED ||
                leida?.kind() == NetPhrases.Kind.RECONNECTED ||
                leida?.kind() == NetPhrases.Kind.REPLACED_BY_AI
            if (frase.isNotBlank()) {
                NeoThreads.runLater {
                    if (enPartida && !chatVisible) {
                        chatSinLeer++
                        if (deLaPartida || Ajustes.leerBool(Ajustes.CHAT_POPUP, true)) {
                            chatNuevo = ((chatNuevo?.first ?: 0) + 1) to frase
                        }
                    }
                }
            }
        }

        override fun connectionLost(message: String?) {
            anotar(message ?: tr("Se ha perdido la conexión."))
            fallar(tr("Se ha perdido la conexión."))
        }

        override fun setPlayerChangeListener(listener: IPlayerChangeListener?) {
            hilo.execute { cambios = listener }
        }

        override fun update(fullUpdate: Boolean) {
            hilo.execute {
                val l = lobby
                if (l != null && anfitrion) {
                    // Antes de que el servidor reparta: lo que se limpia aqui ya
                    // viaja limpio.  Ver NeoLobby.clearOpenSeats.
                    runCatching { NeoLobby.clearOpenSeats(l) }
                }
                if (l != null && !anfitrion && l.numberOfSlots > 0) {
                    // Ya sentados: decimos que version llevamos (NetBuild), y
                    // si la del anfitrion es otra salen avisados los dos.
                    online?.announceBuild()
                }
                refrescar()
            }
        }

        override fun update(slot: Int, type: LobbySlotType?) {
            hilo.execute { refrescar() }
        }
    }

    // ------------------------------------------------------------------
    // Entrar y salir
    // ------------------------------------------------------------------

    /**
     * @param direccion null para hospedar; si no, `ip` o `ip:puerto`
     * @param sinPermisoDeRedLocal el jugador ha negado el permiso de red local
     *   (Android 17): se intenta igual, y si falla se dice que probablemente es eso
     */
    fun abrir(direccion: String?, sinPermisoDeRedLocal: Boolean = false) {
        faltaPermiso = sinPermisoDeRedLocal
        cerrarAntes()
        val esAnfitrion = direccion == null
        hilo.execute {
            anfitrion = esAnfitrion
            fallo = null
            lobby = null
            cambios = null
            primerRepaso = true
            formatoVisto = null
            archienemigoVisto = NeoLobby.Archenemy.OFF
            asientoArchienemigoVisto = -1
            planechaseVisto = false
            dosCabezasVisto = false
            hordaVista = null
            synchronized(chat) { chat.clear() }
            val o = NeoOnline(vista)
            online = o
            publicar(Sala(anfitrion = esAnfitrion, estado = if (esAnfitrion) tr("Abriendo la sala...") else tr("Conectando...")))

            // LA MESA LA PIDE EL MOTOR, y hay que dejarsela puesta ANTES: el
            // invitado la pide dentro de `join`, el anfitrion al empezar.  Una
            // nueva cada vez: reaprovecharla arrastraria la partida anterior.
            AndroidGuiBase.setGuiGameFactory { mesaNueva() }
            AndroidGuiBase.setOnMatchCreated { m ->
                MatchHub.asociar(m)
                // La IA blindada, como en cualquier partida nuestra: una
                // decision suya que revienta no se lleva la partida entera.
                runCatching { m.setStartGameHook(forge.neo.match.SafeAi.hook(m, null)) }
                m
            }

            try {
                val respuesta = if (esAnfitrion) {
                    // Sin UPnP: aqui no hay servicio que lo haga, y la pregunta
                    // la haria Forge con un dialogo en mitad de la conexion.
                    o.host(false)
                } else {
                    val d = NetReach.normaliseAddress(direccion!!)
                    ultimaDireccion = d
                    o.join(d)
                }
                leerRespuesta(respuesta?.message, if (esAnfitrion) null else ultimaDireccion)
                if (esAnfitrion) {
                    val dirs = runCatching {
                        NeoOnline.localAddresses().map { it[0] to it[1] }
                    }.getOrDefault(emptyList()).ifEmpty {
                        listOf(tr("Esta red") to runCatching { NeoOnline.shareAddress() }.getOrDefault("?"))
                    }
                    direcciones = dirs.take(4)
                }
                refrescar()
            } catch (t: Throwable) {
                Log.e(TAG, "no se ha podido " + (if (esAnfitrion) "hospedar" else "conectar"), t)
                if (esAnfitrion) runCatching { NeoLobby.stopHosting() }
                fallar(
                    if (esAnfitrion) tr("No se ha podido abrir la sala en el puerto {0}.", NeoLobby.port())
                    else forge.neo.net.StreamerMode.hide(tr("No se ha podido conectar: {0}", t.message ?: t.javaClass.simpleName)),
                )
            }
        }
    }

    private var direcciones: List<Pair<String, String>> = emptyList()

    @Volatile
    private var faltaPermiso = false

    /** Salir de la sala, se este donde se este. */
    fun salir() {
        cerrarAntes()
        sala = null
        enPartida = false
        chatSinLeer = 0
        chatNuevo = null
    }

    private fun cerrarAntes() {
        val o = online
        online = null
        hilo.execute {
            lobby = null
            cambios = null
            if (o != null) runCatching { o.leave() }.onFailure { Log.w(TAG, "al salir", it) }
            AndroidGuiBase.setOnMatchCreated(null)
        }
    }

    /**
     * La partida ha terminado y el jugador ha salido de la mesa: a la sala.
     * La sala sigue viva - el anfitrion puede montar otra sin que nadie vuelva
     * a entrar.
     */
    fun volverASala() {
        enPartida = false
        chatSinLeer = 0
        chatNuevo = null
        hilo.execute { refrescar() }
    }

    /**
     * Lo que contesta Forge al conectar.  No lanza cuando falla: devuelve una
     * linea de chat con un prefijo interno, o una cadena centinela si la
     * direccion no vale, que pintados tal cual salian como `<<_TSOH_DILAVNI_<<`.
     */
    private fun leerRespuesta(crudo: String?, direccion: String?) {
        // Modo streamer: el "Connected to X:puerto" de Forge iba tal cual a la
        // sala del invitado (Discord, 09-11-2026). Lleva la direccion escrita,
        // aunque sea un nombre y no una IP: se tapa al entrar.
        val texto = forge.neo.net.StreamerMode.hide(crudo, direccion)
        if (texto.isNullOrBlank()) return
        when {
            texto == ForgeConstants.INVALID_HOST_COMMAND -> fallar(tr("Esa dirección no es válida."))
            texto.startsWith(ForgeConstants.CONN_ERROR_PREFIX) -> {
                val detalle = texto.substring(ForgeConstants.CONN_ERROR_PREFIX.length).trim()
                anotar(detalle)
                fallar(forge.neo.net.StreamerMode.hide(tr("No se ha podido conectar: {0}", detalle.lineSequence().firstOrNull().orEmpty())))
            }
            else -> anotar(texto)
        }
    }

    /** Tu mazo tal como lo elegiste, por asiento: el de la sala viaja y no es el mismo objeto (decision 945). */
    private val mazosElegidos = java.util.concurrent.ConcurrentHashMap<Int, Deck>()

    private fun formatoYMazo(): Pair<NeoFormat?, Deck?> {
        val l = lobby ?: return null to null
        val f = NeoLobby.formatOf(l)
        val mio = (0 until l.numberOfSlots).firstOrNull { i ->
            if (anfitrion) l.getSlot(i)?.type == LobbySlotType.LOCAL else l.mayEdit(i)
        }
        return f to (if (mio == null || !NeoLobby.needsDeck(f)) null else mazosElegidos[mio])
    }

    private fun mesaNueva(): AndroidMatchUI = AndroidMatchUI().also { ui ->
        ui.modoStats = forge.neo.stats.StatsMode.ONLINE
        ui.salaStats = ::formatoYMazo
        ui.alAbrir = {
            Log.i(TAG, "la partida en red se ha abierto")
            NeoThreads.runLater { enPartida = true }
        }
    }

    // ------------------------------------------------------------------
    // Lo que hace el jugador en la sala
    // ------------------------------------------------------------------

    /** El anfitrion cambia el modo.  Le quita el mazo a todo el mundo (NeoLobby). */
    fun cambiarFormato(f: NeoFormat) = conLobby { l ->
        if (!anfitrion || l.isMatchActive) return@conLobby
        NeoLobby.setFormat(l, f)
        // Las IAs vuelven a quedarse listas solas, con un mazo del modo nuevo.
        for (i in 0 until l.numberOfSlots) {
            val s = l.getSlot(i) ?: continue
            if (s.type != LobbySlotType.AI) continue
            val mazo = runCatching { NeoLobby.randomAiDeck(f, l, i) }.getOrNull()
            if (mazo != null) mandarMazo(i, mazo)
            if (mazo != null || !NeoLobby.needsDeck(f)) mandar(i, UpdateLobbyPlayerEvent.isReadyUpdate(true))
        }
    }

    fun elegirMazo(indice: Int, mazo: Deck) = conLobby { l ->
        // Una carta creada por ti no existe en el movil de los demas (decision 917):
        // el mazo no llegaria entero.  Se dice y no se manda.
        if (forge.neo.custom.CustomCards.inDeck(mazo)) {
            anotar(forge.neo.NeoText.get("custom.online.text", mazo.name))
            return@conLobby
        }
        mandarMazo(indice, mazo)
        mazosElegidos[indice] = mazo
        // Una IA no tiene nada mas que decidir: con mazo, lista.
        val s = l.getSlot(indice)
        if (s != null && s.type == LobbySlotType.AI && !s.isReady) {
            mandar(indice, UpdateLobbyPlayerEvent.isReadyUpdate(true))
        }
    }

    /** "Generame uno": Brawl, Oathbreaker y Tiny Leaders no traen preconstruidos. */
    fun generarMazo(indice: Int) = conLobby { l ->
        val f = NeoLobby.formatOf(l)
        val mazo = runCatching { NeoLobby.generateDeck(f) }.getOrNull()
        if (mazo == null) anotar(tr("El motor no ha podido montar un mazo de {0}.", f.label))
        else elegirMazo(indice, mazo)
    }

    fun alternarListo(indice: Int) = conLobby { l ->
        val s = l.getSlot(indice) ?: return@conLobby
        mandar(indice, UpdateLobbyPlayerEvent.isReadyUpdate(!s.isReady))
    }

    fun cambiarEquipo(indice: Int, equipo: Int) = conLobby {
        mandar(indice, UpdateLobbyPlayerEvent.teamUpdate(equipo))
    }

    /**
     * ARCHENEMY EN RED (decision 329): lo pone el anfitrion, encima del modo.
     * Todo lo hace `NeoLobby` (el mismo jar que el escritorio): la variante,
     * la marca del asiento, los equipos y, al empezar, los esquemas.
     */
    fun cambiarArchienemigo(modo: NeoLobby.Archenemy) = conLobby { l ->
        if (!anfitrion || l.isMatchActive) return@conLobby
        NeoLobby.setArchenemy(l, modo)
    }

    /**
     * PLANECHASE EN RED (Discord, 10-11-2026): lo pone el anfitrion, encima
     * del modo.  Lo hace `NeoLobby` (el mismo jar que el escritorio): la
     * variante y, al empezar, el mazo planar al azar de quien no traiga uno.
     */
    fun cambiarPlanechase(si: Boolean) = conLobby { l ->
        if (!anfitrion || l.isMatchActive) return@conLobby
        NeoLobby.setPlanechase(l, si)
    }

    /** TINY LEADERS A 20 VIDAS EN RED (decision 949; Discord, 31-12-2026).  A todos los de la mesa: lo hace `NetHostedMatch`. */
    fun cambiarVeinteVidas(si: Boolean) = conLobby { l ->
        if (!anfitrion || l.isMatchActive) return@conLobby
        NeoLobby.setTinyLife(l, si)
    }

    /**
     * TWO-HEADED GIANT EN RED (decision 774; Discord, 05-12-2026): lo pone el
     * anfitrion.  Lo hace `NeoLobby` (el jar): la variante, las parejas por
     * asiento y quitar Archenemy y Planechase, que no van con el.
     */
    fun cambiarDosCabezas(si: Boolean) = conLobby { l ->
        if (!anfitrion || l.isMatchActive) return@conLobby
        NeoLobby.setTwoHeaded(l, si)
    }

    /**
     * LA HORDA EN RED (decision 838; Ana, 21-12-2026): la pone el anfitrion, y
     * con ella sus ajustes (cual, dificultad, tamanyo, vidas).  null la quita.
     * Lo hace `NeoLobby` (el jar): quitar Archenemy, Planechase y 2HG, y al
     * empezar `NetHostedMatch` sienta a la Horda.  Contarlo a los invitados lo
     * hace el repaso (`NeoOnline.announceHorde`).
     */
    fun cambiarHorda(h: forge.neo.net.NetHorde?) = conLobby { l ->
        if (!anfitrion || l.isMatchActive) return@conLobby
        NeoLobby.setHorde(l, h)
    }

    /**
     * EL TIPO DE PARTIDA (decision 839): una casilla quita lo del anterior y
     * pone lo del nuevo.  Lo hace `NeoLobby.setKind` (el jar), con los mismos
     * interruptores de siempre.
     */
    fun cambiarTipo(k: NeoLobby.Kind) = conLobby { l ->
        if (!anfitrion || l.isMatchActive) return@conLobby
        NeoLobby.setKind(l, k)
    }

    /** Ese asiento pasa a ser el archienemigo.  Solo el anfitrion. */
    fun hacerArchienemigo(indice: Int) = conLobby { l ->
        if (!anfitrion || l.isMatchActive) return@conLobby
        NeoLobby.setArchenemySeat(l, indice)
    }

    fun anyadirIA() = anyadir(LobbySlotType.AI)

    fun anyadirHueco() = anyadir(LobbySlotType.OPEN)

    private fun anyadir(tipo: LobbySlotType) = conLobby { l ->
        if (!anfitrion || l.numberOfSlots >= NeoLobby.MAX_SEATS) return@conLobby
        l.addSlot()
        val i = l.numberOfSlots - 1
        if (tipo == LobbySlotType.AI) {
            mandar(i, NeoLobby.aiSeatEvent(l))
            // Y se sienta ya con un mazo DEL MODO y lista: sentar una IA y
            // tener que elegirle mazo Y marcarla lista era lo que mas pasos
            // costaba de la sala en el PC.
            val f = NeoLobby.formatOf(l)
            val mazo = runCatching { NeoLobby.randomAiDeck(f, l, i) }.getOrNull()
            if (mazo != null) mandarMazo(i, mazo)
            if (mazo != null || !NeoLobby.needsDeck(f)) mandar(i, UpdateLobbyPlayerEvent.isReadyUpdate(true))
        }
    }

    fun quitar(indice: Int) = conLobby { l ->
        // NeoLobby.removeSeat y no removeSlot: con Archenemy, Forge revienta al
        // quitar el asiento marcado (decision 329).
        if (anfitrion && NeoLobby.mayRemoveSeat(l, indice)) NeoLobby.removeSeat(l, indice)
    }

    fun decir(texto: String) {
        val t = texto.trim()
        if (t.isEmpty()) return
        hilo.execute { online?.say(t) }
    }

    /**
     * EMPEZAR.  `startGame()` devuelve null y **ya ha dicho por que** con su
     * aviso (falta un mazo, alguien no esta listo, un mazo ilegal).  Las DOS
     * mitades van dentro del try: el fallo real del PC reventaba DENTRO del
     * Runnable, que es donde se monta la partida, y el boton se quedaba sin
     * hacer nada.
     */
    fun empezar() = conLobby { l ->
        if (!anfitrion) return@conLobby
        val arranque = try {
            // Archenemy: 20 esquemas al azar al archienemigo que no traiga los
            // suyos, como en local.  Antes de startGame, que es quien los lee.
            NeoLobby.prepareSchemes(l)
            // Planechase: un mazo planar al azar a quien no traiga uno.
            NeoLobby.preparePlanes(l)
            // "Al azar en cada partida": nombre nuevo a cada IA (decision 632).
            for (i in 0 until l.numberOfSlots) {
                val nombre = runCatching { NeoLobby.rerolledAiName(l, i) }.getOrNull()
                if (nombre != null) mandar(i, UpdateLobbyPlayerEvent.nameUpdate(nombre))
            }
            l.startGame()
        } catch (t: Throwable) {
            Log.e(TAG, "no se ha podido empezar", t)
            anotar(tr("No se ha podido empezar: {0}", t.message ?: t.javaClass.simpleName))
            null
        } ?: return@conLobby
        // En el hilo del motor, como cualquier partida nuestra (MatchLauncher):
        // monta el HostedMatch y arranca el motor.
        MatchHub.marcarArrancando(true)
        NeoThreads.onEngine {
            try {
                arranque.run()
            } catch (t: Throwable) {
                Log.e(TAG, "la partida en red no arranco", t)
                anotar(tr("No se ha podido empezar: {0}", t.message ?: t.javaClass.simpleName))
            } finally {
                MatchHub.marcarArrancando(false)
            }
        }
    }

    private fun conLobby(accion: (GameLobby) -> Unit) {
        hilo.execute {
            val l = lobby ?: return@execute
            try {
                accion(l)
            } catch (t: Throwable) {
                Log.e(TAG, "accion de sala", t)
                anotar(t.message ?: t.javaClass.simpleName)
            }
            refrescar()
        }
    }

    /**
     * Un cambio de asiento, por el MISMO camino en los dos lados: el
     * `IPlayerChangeListener` que dio Forge al conectar (en el anfitrion aplica
     * y reparte; en el invitado lo manda por el cable).
     */
    private fun mandar(indice: Int, e: UpdateLobbyPlayerEvent) {
        cambios?.update(indice, e)
    }

    private fun mandarMazo(indice: Int, mazo: Deck) {
        for (e in NeoLobby.deckEvents(mazo)) mandar(indice, e)
        // Con "su comandante" en Rivales, la IA se llama como el de su mazo
        // (decision 632; la regla es la del PC, en NeoLobby).
        val l = lobby ?: return
        val nombre = runCatching { NeoLobby.aiNameForDeck(l, indice, mazo) }.getOrNull()
        if (nombre != null) mandar(indice, UpdateLobbyPlayerEvent.nameUpdate(nombre))
    }

    // ------------------------------------------------------------------
    // El retrato
    // ------------------------------------------------------------------

    private fun anotar(linea: String) {
        if (linea.isBlank()) return
        synchronized(chat) {
            chat.add(linea)
            while (chat.size > 200) chat.removeAt(0)
        }
        hilo.execute { refrescar() }
    }

    private fun fallar(por: String) {
        hilo.execute {
            fallo = if (faltaPermiso) {
                por + " " + tr("Sin el permiso de red local, Android no deja hablar con otros dispositivos de tu red: actívalo en los ajustes de la aplicación.")
            } else {
                por
            }
            refrescar()
        }
    }

    /** Solo desde [hilo]. */
    private fun refrescar() {
        val l = lobby
        val lineas = synchronized(chat) { chat.toList() }
        if (l == null) {
            val antes = sala ?: Sala(anfitrion = anfitrion)
            publicar(antes.copy(fallo = fallo, chat = lineas, conectando = fallo == null,
                estado = fallo ?: antes.estado))
            return
        }
        // Sin asientos no hay sala todavia: el lobby del invitado nace vacio y
        // sin variantes, que se lee como "Estandar" - y decir a que se juega en
        // una sala en la que no se ha entrado (o que ha fallado) es mentir.
        val formato = if (l.numberOfSlots == 0) null else runCatching { NeoLobby.formatOf(l) }.getOrNull()
        // "El anfitrion ha cambiado el modo", salvo en el primer repaso: el
        // lobby vacio del invitado nace sin variantes (o sea "Estandar") y se
        // rellena con el primer reparto.
        if (formato != formatoVisto && !primerRepaso && formato != null) {
            synchronized(chat) { chat.add(tr("Ahora se juega a {0}.", formato.label)) }
        }
        formatoVisto = formato
        // Archenemy: lo mismo, cada lado lo anuncia en su idioma.
        val archienemigo = runCatching { NeoLobby.archenemyOf(l) }.getOrDefault(NeoLobby.Archenemy.OFF)
        val asientoArchienemigo = runCatching { NeoLobby.archenemySeat(l) }.getOrDefault(-1)
        if (!primerRepaso && formato != null && (archienemigo != archienemigoVisto ||
                (archienemigo == NeoLobby.Archenemy.ONE && asientoArchienemigo != asientoArchienemigoVisto))) {
            val nombre = l.getSlot(asientoArchienemigo)?.name ?: "?"
            val linea = when (archienemigo) {
                NeoLobby.Archenemy.ONE -> tr("{0} es el archienemigo.", nombre)
                NeoLobby.Archenemy.ALL -> tr("Archenemy Rumble: todos son archienemigos.")
                else -> tr("Ya no hay archienemigo.")
            }
            synchronized(chat) { chat.add(linea) }
        }
        archienemigoVisto = archienemigo
        asientoArchienemigoVisto = asientoArchienemigo
        // Planechase: lo mismo.
        val planechase = runCatching { NeoLobby.planechaseOn(l) }.getOrDefault(false)
        val limitado = runCatching { forge.neo.net.NeoNetEvent.isLimited(l) }.getOrDefault(false)
        if (!primerRepaso && formato != null && planechase != planechaseVisto && !limitado) {
            synchronized(chat) {
                chat.add(if (planechase) tr("Planechase activado: planos y dado planar.") else tr("Ya no se juega con Planechase."))
            }
        }
        planechaseVisto = planechase
        // Two-Headed Giant: lo mismo.
        val dosCabezas = runCatching { NeoLobby.twoHeadedOn(l) }.getOrDefault(false)
        if (!primerRepaso && formato != null && dosCabezas != dosCabezasVisto && !limitado) {
            synchronized(chat) {
                chat.add(if (dosCabezas) tr("Two-Headed Giant activado: dos equipos de dos.") else tr("Ya no se juega a Two-Headed Giant."))
            }
        }
        dosCabezasVisto = dosCabezas
        // La Horda: lo mismo, con los textos del jar.  Y el anfitrion se la
        // cuenta a los invitados (no viaja con la sala: ver NetHorde).
        val horda = runCatching { NeoLobby.hordeOf(l) }.getOrNull()
        if (!primerRepaso && formato != null && horda != hordaVista && !limitado) {
            synchronized(chat) {
                chat.add(if (horda != null) forge.neo.NeoText.get("lobby.horde.changed.on", horda.describe())
                    else forge.neo.NeoText.get("lobby.horde.changed.off"))
            }
        }
        hordaVista = horda
        if (anfitrion) runCatching { online?.announceHorde(l) }
        val hordaCabe = horda == null || runCatching { NeoLobby.hordeSeatsOk(l) }.getOrDefault(true)
        primerRepaso = l.numberOfSlots == 0

        val asientos = (0 until l.numberOfSlots).map { i ->
            val s = l.getSlot(i)
            val abierto = s == null || s.type == LobbySlotType.OPEN
            // Quien soy yo se pregunta distinto en cada lado (LobbySlotType esta
            // escrito desde el SERVIDOR): en el invitado, mayEdit(i) es "este es
            // mi asiento"; en el anfitrion, el mio es el LOCAL.
            val soyYo = !abierto && (if (anfitrion) s!!.type == LobbySlotType.LOCAL else l.mayEdit(i))
            val esIA = !abierto && s!!.type == LobbySlotType.AI
            Asiento(
                indice = i,
                nombre = if (abierto) tr("Hueco libre") else s!!.name ?: "?",
                quien = when {
                    abierto -> tr("Esperando a alguien")
                    soyYo -> tr("Tú")
                    esIA -> tr("IA")
                    else -> tr("Amigo")
                },
                abierto = abierto,
                mazo = if (abierto) null else s!!.deck?.name,
                listo = !abierto && s!!.isReady,
                puedoEditar = !abierto && l.mayEdit(i),
                puedoQuitar = anfitrion && runCatching { NeoLobby.mayRemoveSeat(l, i) }.getOrDefault(false),
                soyYo = soyYo,
                esIA = esIA,
                equipo = if (abierto) 0 else s!!.team.coerceAtLeast(0),
                archienemigo = !abierto && s!!.isArchenemy,
            )
        }
        val sentados = runCatching { NeoLobby.activeSlots(l).size }.getOrDefault(0)
        val sinListo = runCatching { l.findFirstUnreadySlot() }.getOrNull()
        val estado = when {
            fallo != null -> fallo!!
            l.isMatchActive -> tr("Hay una partida en marcha.")
            sentados < NeoLobby.MIN_SEATS -> tr("Esperando a que entre alguien.")
            sinListo != null -> tr("Esperando a que {0} esté listo.", sinListo.name ?: "?")
            anfitrion -> tr("Todo listo: {0} jugadores.", sentados)
            else -> tr("Todo listo: esperando a que el anfitrión empiece.")
        }
        publicar(
            Sala(
                anfitrion = anfitrion,
                conectando = false,
                fallo = fallo,
                estado = estado,
                formato = formato,
                asientos = asientos,
                puedeEmpezar = anfitrion && fallo == null && !l.isMatchActive &&
                    sinListo == null && sentados >= NeoLobby.MIN_SEATS &&
                    (!dosCabezas || NeoLobby.twoHeadedSeatsOk(l)) && hordaCabe,
                partidaEnCurso = l.isMatchActive,
                direcciones = direcciones,
                chat = synchronized(chat) { chat.toList() },
                archienemigo = archienemigo,
                archienemigoPosible = formato != null && NeoLobby.archenemyAllowed(formato) &&
                    !runCatching { forge.neo.net.NeoNetEvent.isLimited(l) }.getOrDefault(false),
                planechase = planechase,
                // Solo donde combina: todos contra todos y Archenemy.
                planechasePosible = formato != null && NeoLobby.planechaseFits(l, formato) && !limitado,
                veinteVidas = runCatching { NeoLobby.tinyLifeOn(l) }.getOrDefault(false),
                veinteVidasPosible = anfitrion && runCatching { NeoLobby.tinyLifeAllowed(l) }.getOrDefault(false),
                tipo = runCatching { NeoLobby.kindOf(l) }.getOrDefault(NeoLobby.Kind.FREE),
                dosCabezas = dosCabezas,
                dosCabezasPosible = formato != null && NeoLobby.twoHeadedAllowed(formato) && !limitado,
                dosCabezasAsientosBien = !dosCabezas || NeoLobby.twoHeadedSeatsOk(l),
                horda = horda,
                hordaPosible = formato != null && NeoLobby.hordeAllowed(formato) && !limitado,
                hordaAsientosBien = hordaCabe,
            ),
        )
    }

    private fun publicar(s: Sala) {
        NeoThreads.runLater {
            // Se descarta si entretanto se ha salido de la sala.
            if (online != null || s.fallo != null) sala = s
        }
    }

    /** Los modos que se pueden elegir en red, los mismos que en el PC. */
    val formatos: List<NeoFormat> get() = NeoLobby.FORMATS
}
