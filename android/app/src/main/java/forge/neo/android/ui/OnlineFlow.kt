package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.DeckLoader
import forge.neo.android.engine.HordaBridge
import forge.neo.android.engine.MatchHub
import forge.neo.android.engine.OnlineBridge
import forge.neo.net.NeoLobby

/**
 * LA PARTIDA EN RED (27-09-2026): crear sala o unirse, la sala, y la mesa.
 *
 * El mismo trato que las campanyas: un destino de `MainActivity` que se lleva
 * su navegacion dentro.  La logica, en [OnlineBridge]; aqui solo se pinta el
 * retrato que publica y se le mandan los toques.
 *
 * Cuando la partida se abre - la lanza el anfitrion, al invitado le LLEGA - se
 * pinta la mesa de siempre; al salir de ella se vuelve a la sala, que sigue
 * viva para la siguiente.
 */
@Composable
fun OnlineFlow(onSalir: () -> Unit) {
    val sala = OnlineBridge.sala

    if (OnlineBridge.enPartida) {
        TableScreen(
            mesa = MatchHub.mesa,
            arrancando = MatchHub.arrancando,
            onSalir = {
                MatchHub.abandonar()
                OnlineBridge.volverASala()
            },
            onTocarCarta = { MatchHub.tocarCarta(it) },
            onTocarJugador = { MatchHub.tocarJugador(it) },
            onOk = { MatchHub.pulsarOk() },
            onCancelar = { MatchHub.pulsarCancelar() },
            onAbrirZona = { j, z -> MatchHub.abrirZona(j, z) },
            onCerrarZona = { MatchHub.cerrarZona() },
            onCerrarZonaDelMotor = { MatchHub.cerrarZonaDelMotor() },
            onVerZonaDelMotor = { MatchHub.verZonaDelMotor(it) },
            onFijarParadas = { mias, rival -> MatchHub.fijarParadas(mias, rival) },
            onRecordarPila = { llave, que -> MatchHub.recordarDePila(llave, que) },
            onAlternarParada = { MatchHub.alternarParada(it) },
            onAlternarRegistro = { MatchHub.alternarRegistro() },
            onVerRival = { MatchHub.verRival(it) },
        )
        return
    }

    val salirDeLaSala = {
        OnlineBridge.salir()
    }
    if (sala == null) {
        BackHandler { onSalir() }
        EntradaEnRed(onVolver = onSalir)
    } else {
        BackHandler(enabled = Zoom.carta == null) { salirDeLaSala() }
        SalaScreen(sala, onSalir = salirDeLaSala)
    }
}

// ----------------------------------------------------------------------
// Crear o unirse
// ----------------------------------------------------------------------

/** El permiso de red local de Android 17 (ver el manifiesto).  Antes no existe. */
private const val PERMISO_RED_LOCAL = "android.permission.ACCESS_LOCAL_NETWORK"

@Composable
private fun EntradaEnRed(onVolver: () -> Unit) {
    var direccion by remember { mutableStateOf(OnlineBridge.ultimaDireccion) }
    // Modo streamer (Discord, 09-11-2026): las IP no salen en pantalla.
    var streamer by remember { mutableStateOf(forge.neo.net.StreamerMode.on()) }
    val corta = LocalPantallaCorta.current
    val ctx = androidx.compose.ui.platform.LocalContext.current

    // LO QUE SE QUERIA HACER, a la espera de que el jugador conteste al
    // permiso: null para crear, una direccion para unirse.  Se hace igual si lo
    // niega - en un PC o en un Android viejo no hace falta, y aqui el fallo que
    // sale ("no se pudo conectar") lleva el aviso de por que.
    var pendiente by remember { mutableStateOf<String?>(null) }
    var hayPendiente by remember { mutableStateOf(false) }
    val pedirPermiso = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission(),
    ) { concedido ->
        if (!concedido) {
            android.util.Log.w("NeoRed", "permiso de red local denegado")
        }
        if (hayPendiente) {
            hayPendiente = false
            OnlineBridge.abrir(pendiente, sinPermisoDeRedLocal = !concedido)
        }
    }
    val abrir: (String?) -> Unit = { destino ->
        val hace = android.os.Build.VERSION.SDK_INT >= 37 &&
            androidx.core.content.ContextCompat.checkSelfPermission(ctx, PERMISO_RED_LOCAL) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        if (hace) {
            pendiente = destino
            hayPendiente = true
            pedirPermiso.launch(PERMISO_RED_LOCAL)
        } else {
            OnlineBridge.abrir(destino)
        }
    }
    Column(Modifier.fillMaxSize().background(Neo.Mesa).windowInsetsPadding(WindowInsets.safeDrawing)) {
        CabeceraDeModo(
            titulo = tr("Partida en red"),
            subtitulo = tr("Con amigos, de móvil a móvil o contra el NeoForge del PC."),
            onVolver = onVolver,
            compacta = corta,
        )
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            FilaQueSeParte(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Panel(Modifier.widthIn(max = 420.dp)) {
                    Text(tr("Crear una sala"), color = Neo.Texto,
                        style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold))
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr("Tú eliges a qué se juega y los demás entran con tu dirección. Tu móvil hace de servidor: tiene que seguir con la aplicación abierta."),
                        color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
                    )
                    Spacer(Modifier.height(12.dp))
                    BotonGrande(tr("Crear sala")) { abrir(null) }
                }
                Panel(Modifier.widthIn(max = 420.dp)) {
                    Text(tr("Unirse a una sala"), color = Neo.Texto,
                        style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold))
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr("Pega el enlace de invitación, o la dirección que le sale al anfitrión, por ejemplo 192.168.1.20."),
                        color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp, lineHeight = 18.sp),
                    )
                    Spacer(Modifier.height(12.dp))
                    CampoDeTexto(direccion, Modifier.fillMaxWidth(), marcador = "http://192.168.1.20:36744/…", oculto = streamer) { direccion = it }
                    Spacer(Modifier.height(10.dp))
                    BotonGrande(tr("Unirse"), habilitado = direccion.isNotBlank()) {
                        abrir(direccion.trim())
                    }
                }
            }
            FilaModoStreamer(streamer) { streamer = it }
            // Lo que hay que saber antes, dicho una vez y donde se decide.
            Text(
                tr("En la misma wifi funciona tal cual. Para jugar desde casas distintas, lo más sencillo es una red privada como Tailscale, ZeroTier o Radmin: los datos móviles casi nunca dejan entrar a nadie. Y los dos tienen que llevar la misma versión de Forge (la sala avisa si no)."),
                color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp, lineHeight = 17.sp),
                modifier = Modifier.widthIn(max = 934.dp).padding(bottom = 20.dp),
            )
        }
    }
}

// ----------------------------------------------------------------------
// La sala
// ----------------------------------------------------------------------

@Composable
private fun SalaScreen(sala: OnlineBridge.Sala, onSalir: () -> Unit) {
    var eligiendoMazoPara by remember { mutableStateOf<Int?>(null) }
    /** El mazo que no ha entrado por llevar cartas creadas por ti. */
    var conMisCartas by remember { mutableStateOf<String?>(null) }
    /** El asiento para el que se esta montando un mazo nuevo (decision 499). */
    var montandoPara by remember { mutableStateOf<Int?>(null) }
    /** Eligiendo una de «Mas hordas» (decision 906): null = no; vacia = leyendolas. */
    var masHordas by remember { mutableStateOf<List<HordaBridge.Retrato>?>(null) }
    val verMasHordas = {
        masHordas = emptyList()
        HordaBridge.hordas { if (masHordas != null) masHordas = it.filter { h -> h.enRed } }
    }
    val corta = LocalPantallaCorta.current

    Box(Modifier.fillMaxSize().background(Neo.Mesa).windowInsetsPadding(WindowInsets.safeDrawing)) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = if (sala.anfitrion) tr("Tu sala") else tr("Sala de red"),
                subtitulo = sala.estado,
                onVolver = onSalir,
                rotuloVolver = tr("< Salir"),
                compacta = corta,
            ) {
                if (sala.anfitrion && !sala.conectando) {
                    BotonPlano(tr("+ IA"), habilitado = sala.asientos.size < forge.neo.net.NeoLobby.MAX_SEATS && !sala.partidaEnCurso) {
                        OnlineBridge.anyadirIA()
                    }
                    Spacer(Modifier.width(6.dp))
                    BotonPlano(tr("+ Hueco"), habilitado = sala.asientos.size < forge.neo.net.NeoLobby.MAX_SEATS && !sala.partidaEnCurso) {
                        OnlineBridge.anyadirHueco()
                    }
                    Spacer(Modifier.width(10.dp))
                    BotonGrande(tr("Empezar"), habilitado = sala.puedeEmpezar) { OnlineBridge.empezar() }
                }
            }

            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val ancha = maxWidth > 760.dp
                if (ancha) {
                    Row(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                        Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState())) {
                            CuerpoDeSala(sala, verMasHordas) { eligiendoMazoPara = it }
                        }
                        Spacer(Modifier.width(14.dp))
                        Chat(sala.chat, Modifier.width(300.dp).fillMaxHeight().padding(bottom = 12.dp))
                    }
                } else {
                    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
                            CuerpoDeSala(sala, verMasHordas) { eligiendoMazoPara = it }
                        }
                        Chat(sala.chat, Modifier.fillMaxWidth().height(150.dp).padding(bottom = 8.dp))
                    }
                }
            }
        }

        // Un mazo con cartas creadas por ti no se puede jugar en red (decision 917).
        conMisCartas?.let { nombre ->
            Mensaje(forge.neo.NeoText.get("custom.online.title"), forge.neo.NeoText.get("custom.online.text", nombre)) { conMisCartas = null }
        }

        eligiendoMazoPara?.let { i ->
            ElegirMazoDeSala(
                formato = sala.formato,
                onElegir = { mazo ->
                    eligiendoMazoPara = null
                    conMisCartas = mazo.name.takeIf { forge.neo.custom.CustomCards.inDeck(mazo) }
                    OnlineBridge.elegirMazo(i, mazo)
                },
                onGenerar = if (sala.formato?.isCommanderStyle() == true) {
                    { eligiendoMazoPara = null; OnlineBridge.generarMazo(i) }
                } else null,
                // CREAR O IMPORTAR SIN SALIR DE LA SALA (decision 499): el
                // editor por encima, y la conexion sigue.  Importar una lista
                // esta dentro del propio editor.
                onNuevo = if (sala.formato != null) {
                    { eligiendoMazoPara = null; montandoPara = i }
                } else null,
                onCerrar = { eligiendoMazoPara = null },
            )
        }

        masHordas?.let { lista ->
            BackHandler { masHordas = null }
            MasHordas(
                hordas = lista,
                elegida = sala.horda?.horde.orEmpty(),
                onElegir = { id ->
                    masHordas = null
                    sala.horda?.let { if (!sala.partidaEnCurso) OnlineBridge.cambiarHorda(it.withHorde(id)) }
                },
                onVolver = { masHordas = null },
            )
        }

        montandoPara?.let { i ->
            val formato = sala.formato
            if (formato == null) {
                montandoPara = null
            } else {
                Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
                    DeckEditorScreen(
                        abrir = { onListo ->
                            forge.neo.android.engine.DeckEditorBridge.abrirNuevo(
                                formato, tr("Mazo nuevo"), null, onListo,
                            )
                        },
                        clave = "sala-" + i,
                        onVolver = { montandoPara = null },
                        onGuardado = { clave ->
                            montandoPara = null
                            // Al guardar, ese mazo a tu asiento.
                            DeckLoader.cargarMazos(formato) {
                                DeckLoader.deckDe(clave)?.let {
                                    conMisCartas = it.name.takeIf { _ -> forge.neo.custom.CustomCards.inDeck(it) }
                                    OnlineBridge.elegirMazo(i, it)
                                }
                            }
                        },
                        onBorrado = { montandoPara = null },
                    )
                }
            }
        }
    }
}

@Composable
private fun CuerpoDeSala(sala: OnlineBridge.Sala, onMasHordas: () -> Unit, onElegirMazo: (Int) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 16.dp)) {
        if (sala.fallo != null) {
            Text(sala.fallo, color = Neo.Peligro, style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold))
        }

        // ---- el tipo de partida (decision 839): la pregunta grande, arriba ----
        // Una casilla por tipo y debajo solo lo que ese tipo pide (como el PC).
        // Se lee de la sala (NeoLobby.kindOf, del jar): no es estado nuevo.
        sala.formato?.let { f ->
            Column {
                Etiqueta(forge.neo.NeoText.get("lobby.kind"))
                // Aqui no se montan drafts en red: el tipo "Draft o sellado"
                // solo sale si la sala ya lo es (de invitado).
                val tipos = NeoLobby.Kind.values().filter {
                    it != NeoLobby.Kind.EVENT && NeoLobby.kindAllowed(it, f)
                }
                if (sala.anfitrion && sala.tipo != NeoLobby.Kind.EVENT) {
                    Opciones(tipos.map { nombreDeTipo(it) }, tipos.indexOf(sala.tipo)) { i ->
                        if (!sala.partidaEnCurso) OnlineBridge.cambiarTipo(tipos[i])
                    }
                } else {
                    Text(nombreDeTipo(sala.tipo), color = Neo.Texto, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold))
                }
            }
        }

        // ---- el formato: lo decide el anfitrion, el invitado lo lee ----
        sala.formato?.let { f ->
            Column {
                Etiqueta(forge.neo.NeoText.get("lobby.format"))
                if (sala.anfitrion) {
                    // Solo los que admiten el tipo elegido (Momir no va con la Horda).
                    val lista = OnlineBridge.formatos.filter { NeoLobby.kindAllowed(sala.tipo, it) }
                    Opciones(lista.map { it.label }, lista.indexOf(f)) { i ->
                        if (!sala.partidaEnCurso) OnlineBridge.cambiarFormato(lista[i])
                    }
                } else {
                    Text(f.label, color = Neo.Texto, style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.SemiBold))
                }
                val nota = if (sala.necesitaMazo) f.description
                else tr("{0}. Aquí no hace falta mazo: lo monta el motor.", f.description.trimEnd('.', ' '))
                Text(nota, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                    modifier = Modifier.padding(top = 4.dp))
            }
        }

        // ---- Archenemy (decision 329): con su tipo de partida; el "no" es elegir otro tipo ----
        if (sala.tipo == NeoLobby.Kind.ARCHENEMY) {
            Column {
                Etiqueta("Archenemy")
                if (sala.anfitrion) {
                    val modos = listOf(NeoLobby.Archenemy.ONE, NeoLobby.Archenemy.ALL)
                    Opciones(listOf(tr("Uno contra todos"), tr("Todos")), modos.indexOf(sala.archienemigo)) { i ->
                        if (!sala.partidaEnCurso) OnlineBridge.cambiarArchienemigo(modos[i])
                    }
                }
                val nota = when (sala.archienemigo) {
                    NeoLobby.Archenemy.ONE -> tr("{0} es el archienemigo: 40 vidas (60 en Commander), empieza él y pone en marcha un esquema en cada fase principal suya; los demás juegan juntos contra él. Si su mazo no trae esquemas, 20 al azar.", sala.nombreDelArchienemigo)
                    NeoLobby.Archenemy.ALL -> tr("Archenemy Rumble: todos son archienemigos, cada uno con sus esquemas y 40 vidas, todos contra todos.")
                    else -> tr("Un jugador es el archienemigo: 40 vidas (60 en Commander), empieza él y pone en marcha un esquema al principio de cada fase principal suya. Los demás juegan juntos contra él. Los esquemas salen de la sección de esquemas del mazo, o 20 al azar.")
                }
                Text(nota, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                    modifier = Modifier.padding(top = 4.dp))
            }
        }

        // ---- Planechase (Discord, 10-11-2026): encima del modo, lo decide el anfitrion ----
        if (sala.planechasePosible && (sala.anfitrion || sala.planechase)) {
            Column {
                Etiqueta("Planechase")
                if (sala.anfitrion) {
                    Opciones(listOf(tr("No"), tr("Sí")), if (sala.planechase) 1 else 0) { i ->
                        if (!sala.partidaEnCurso) OnlineBridge.cambiarPlanechase(i == 1)
                    }
                }
                if (sala.planechase) {
                    Text(tr("Cada jugador lleva su mazo planar: el de su mazo si trae uno, y si no, uno al azar. Para tirar el dado planar, toca \"Planar Dice\" en tu zona de mando durante tu fase principal."),
                        color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                        modifier = Modifier.padding(top = 4.dp))
                }
            }
        }

        // ---- Tiny Leaders a 20 vidas (decision 949) ----
        if (sala.veinteVidasPosible) {
            Column {
                Etiqueta(forge.neo.NeoText.get("home.tiny20"))
                Opciones(listOf(tr("No"), tr("Sí")), if (sala.veinteVidas) 1 else 0) { i ->
                    if (!sala.partidaEnCurso) OnlineBridge.cambiarVeinteVidas(i == 1)
                }
                Text(forge.neo.NeoText.get("home.tiny20.tip"), color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp), modifier = Modifier.padding(top = 4.dp))
            }
        }

        // ---- Two-Headed Giant (decision 774): con su tipo de partida ----
        if (sala.tipo == NeoLobby.Kind.TWO_HEADED) {
            Column {
                Etiqueta("Two-Headed Giant")
                if (sala.dosCabezas) {
                    Text(tr("Equipos de dos por orden de asiento: los dos primeros asientos juegan juntos contra los dos últimos. Cada equipo comparte turno, vida (30, o 60 en Commander), veneno (se pierde con 15) y daño de comandante, y ve la mano de su compañero. Las reglas son las de Forge."),
                        color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                        modifier = Modifier.padding(top = 4.dp))
                    if (!sala.dosCabezasAsientosBien) {
                        Text(tr("Two-Headed Giant necesita justo cuatro asientos, y los cuatro ocupados. Ahora: {0} ocupados de {1}.",
                            sala.asientos.count { !it.abierto }, sala.asientos.size),
                            color = Neo.Aviso, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }

        // ---- La Horda (decision 838): con su tipo de partida ----
        if (sala.tipo == NeoLobby.Kind.HORDE) {
            Column {
                Etiqueta(forge.neo.NeoText.get("horde.title"))
                val h = sala.horda
                if (sala.anfitrion) {
                    if (h != null) {
                        val hordas = forge.neo.horde.Horde.all()
                        val deMas = h.horde != forge.neo.net.NetHorde.RANDOM && hordas.none { it.id == h.horde }
                        val niveles = forge.neo.horde.HordeBattle.Level.values()
                        val tamanyos = forge.neo.horde.HordeBattle.Size.values()
                        val vidas = forge.neo.horde.HordeBattle.Life.values()
                        val arriba = Modifier.padding(top = 6.dp)
                        Opciones(
                            listOf(forge.neo.NeoText.get("lobby.horde.random")) +
                                hordas.map { it.name } +
                                // La ultima abre las demas, y si la elegida es una de ellas lleva su nombre.
                                listOf(
                                    forge.neo.NeoText.get("horde.more") +
                                        if (deMas) ": " + forge.neo.horde.Horde.name(h.horde) else "",
                                ),
                            when {
                                h.horde == forge.neo.net.NetHorde.RANDOM -> 0
                                deMas -> hordas.size + 1
                                else -> hordas.indexOfFirst { it.id == h.horde } + 1
                            },
                            arriba,
                        ) { i ->
                            if (i > hordas.size) {
                                if (!sala.partidaEnCurso) onMasHordas()
                            } else if (!sala.partidaEnCurso) {
                                OnlineBridge.cambiarHorda(h.withHorde(if (i == 0) forge.neo.net.NetHorde.RANDOM else hordas[i - 1].id))
                            }
                        }
                        Opciones(niveles.map { forge.neo.NeoText.get("horde.level." + it.name, it.setupTurns) }, h.level.ordinal, arriba) {
                            if (!sala.partidaEnCurso) OnlineBridge.cambiarHorda(h.withLevel(niveles[it]))
                        }
                        // Las cartas de verdad, que crecen con los supervivientes (HordeBattle.cards).
                        val supervivientes = sala.asientos.count { !it.abierto }.coerceIn(1, forge.neo.net.NetHorde.MAX_SURVIVORS)
                        Opciones(tamanyos.map { forge.neo.NeoText.get("horde.size." + it.name, forge.neo.horde.HordeBattle.cards(it, supervivientes)) }, h.size.ordinal, arriba) {
                            if (!sala.partidaEnCurso) OnlineBridge.cambiarHorda(h.withSize(tamanyos[it]))
                        }
                        Opciones(vidas.map { forge.neo.NeoText.get("horde.life." + it.name, it.points) }, h.life.ordinal, arriba) {
                            if (!sala.partidaEnCurso) OnlineBridge.cambiarHorda(h.withLife(vidas[it]))
                        }
                    }
                } else if (h != null) {
                    Text(h.describe(sala.asientos.count { !it.abierto }), color = Neo.Texto, style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold))
                }
                if (h != null) {
                    Text(forge.neo.NeoText.get("lobby.horde.note"),
                        color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                        modifier = Modifier.padding(top = 4.dp))
                    if (!sala.hordaAsientosBien) {
                        Text(forge.neo.NeoText.get("lobby.horde.seats",
                            sala.asientos.count { !it.abierto }, forge.neo.net.NetHorde.MAX_SURVIVORS),
                            color = Neo.Aviso, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
        }

        // ---- la direccion que hay que pasar (solo el anfitrion) ----
        if (sala.anfitrion && sala.direcciones.isNotEmpty()) {
            val portapapeles = LocalClipboardManager.current
            var streamer by remember { mutableStateOf(forge.neo.net.StreamerMode.on()) }
            Column {
                Etiqueta(tr("Tu dirección, para que entren"))
                FilaModoStreamer(streamer) { streamer = it }
                sala.direcciones.forEach { (red, dir) ->
                    // Tapada en modo streamer, con su "Mostrar"; "Copiar" copia la de verdad.
                    var vista by remember(dir) { mutableStateOf(false) }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Text(if (streamer && !vista) forge.neo.net.StreamerMode.MASK else dir, color = Neo.Acento,
                            style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace))
                        Spacer(Modifier.width(8.dp))
                        Text(red, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp),
                            modifier = Modifier.weight(1f, fill = false), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.width(8.dp))
                        if (streamer) {
                            BotonPlano(if (vista) tr("Ocultar") else tr("Mostrar")) { vista = !vista }
                            Spacer(Modifier.width(6.dp))
                        }
                        BotonPlano(tr("Copiar")) { portapapeles.setText(AnnotatedString(dir)) }
                    }
                }
            }
        }

        // ---- los asientos ----
        if (sala.conectando && sala.asientos.isEmpty()) {
            Text(tr("Conectando..."), color = Neo.TextoSuave, style = TextStyle(fontSize = 14.sp))
        }
        sala.asientos.forEach { a -> FilaDeAsiento(a, sala, onElegirMazo) }
    }
}

@Composable
private fun FilaDeAsiento(a: OnlineBridge.Asiento, sala: OnlineBridge.Sala, onElegirMazo: (Int) -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (a.soyYo) Mana.mezcla(Neo.Acento, 0.10f) else Neo.Panel)
            .border(1.dp, if (a.listo) Neo.Valido.copy(alpha = 0.7f) else Neo.Borde, RoundedCornerShape(10.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(a.nombre, color = if (a.abierto) Neo.TextoSuave else Neo.Texto,
                    style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(a.quien, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
            }
            if (!a.abierto) {
                // Listo: el boton del propio asiento; en los demas, solo se lee.
                val puedeListo = a.puedoEditar && (!sala.necesitaMazo || a.mazo != null)
                Chip(if (a.listo) tr("Listo") else tr("No listo"), a.listo, Neo.Valido) {
                    if (puedeListo) OnlineBridge.alternarListo(a.indice)
                }
            }
            if (a.puedoQuitar) {
                Spacer(Modifier.width(8.dp))
                BotonPlano("✕") { OnlineBridge.quitar(a.indice) }
            }
        }
        if (!a.abierto) {
            Spacer(Modifier.height(8.dp))
            FilaQueSalta {
                if (sala.necesitaMazo) {
                    BotonPlano(
                        a.mazo ?: tr("Elegir mazo"),
                        habilitado = a.puedoEditar && !sala.partidaEnCurso,
                    ) { onElegirMazo(a.indice) }
                } else {
                    Text(tr("Mazo del motor"), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp),
                        modifier = Modifier.padding(top = 8.dp))
                }
                // Con uno contra todos los equipos los pone el motor (el
                // archienemigo en uno, los demas en otro): en su sitio, quien
                // lo es.  El anfitrion lo cambia tocando la fila de otro.
                if (sala.archienemigo == NeoLobby.Archenemy.ONE && sala.archienemigoPosible) {
                    if (sala.anfitrion) {
                        Chip("\u2605 " + tr("Archienemigo"), a.archienemigo, Neo.Aviso) {
                            if (!sala.partidaEnCurso && !a.archienemigo) OnlineBridge.hacerArchienemigo(a.indice)
                        }
                    } else if (a.archienemigo) {
                        Text("\u2605 " + tr("Archienemigo"), color = Neo.Aviso,
                            style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                            modifier = Modifier.padding(top = 8.dp))
                    }
                }
                // Con la Horda todos son supervivientes del mismo equipo (decision 838).
                else if (sala.horda != null) {
                    Text(forge.neo.NeoText.get("lobby.horde.team"), color = Neo.Valido,
                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(top = 8.dp))
                }
                // Con Two-Headed Giant las parejas las pone la sala por asiento
                // (y las vuelve a poner en cada cambio): el equipo, fijo.
                else if (sala.dosCabezas) {
                    Text(tr("Equipo {0}", a.equipo + 1), color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                        modifier = Modifier.padding(top = 8.dp))
                }
                // El equipo, como el desplegable "Equipo" del lobby de Forge.
                // De fabrica cada uno en el suyo (todos contra todos).
                else if (sala.asientos.count { !it.abierto } > 2) {
                    BotonPlano(tr("Equipo {0}", a.equipo + 1), habilitado = a.puedoEditar && !sala.partidaEnCurso) {
                        OnlineBridge.cambiarEquipo(a.indice, (a.equipo + 1) % forge.neo.match.NeoTeams.MAX_TEAMS)
                    }
                }
            }
        }
    }
}

/** La casilla del modo streamer: se guarda en los ajustes (StreamerMode, del jar). */
@Composable
private fun FilaModoStreamer(puesto: Boolean, onCambio: (Boolean) -> Unit) {
    val cambiar: (Boolean) -> Unit = {
        forge.neo.net.StreamerMode.set(it)
        onCambio(it)
    }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.clickable { cambiar(!puesto) },
    ) {
        androidx.compose.material3.Checkbox(checked = puesto, onCheckedChange = { cambiar(it) })
        Text(tr("Modo streamer (ocultar las IP)"), color = Neo.Texto, style = TextStyle(fontSize = 14.sp))
    }
}

@Composable
private fun Etiqueta(texto: String) {
    Text(texto.uppercase(), color = Neo.TextoSuave,
        style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.8.sp),
        modifier = Modifier.padding(bottom = 4.dp))
}

/**
 * El chat de la sala.  Tambien el de la mesa (`PanelDeChat`, decision 316):
 * con [onCerrar] lleva su boton de cerrar, y [vacio] es lo que se dice mientras
 * nadie ha escrito nada.
 */
@Composable
internal fun Chat(
    lineas: List<String>,
    modifier: Modifier,
    onCerrar: (() -> Unit)? = null,
    vacio: String? = null,
) {
    var escribiendo by remember { mutableStateOf("") }
    val lista = rememberLazyListState()
    // PEGADO A LO ULTIMO, tambien cuando la lista ENCOGE: al salir el teclado
    // (el chat de la mesa sube por encima de el) se quedaba ensenyando las
    // primeras lineas, o sea justo lo que no se esta contestando.
    var alto by remember { mutableIntStateOf(0) }
    LaunchedEffect(lineas.size, alto) { if (lineas.isNotEmpty()) lista.scrollToItem(lineas.lastIndex) }
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Neo.Panel)
            .border(1.dp, Neo.Borde, RoundedCornerShape(10.dp))
            .padding(10.dp),
    ) {
        if (onCerrar == null) {
            Etiqueta(tr("Chat"))
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Etiqueta(tr("Chat"))
                Spacer(Modifier.weight(1f))
                BotonPlano(tr("Cerrar"), onPulsar = onCerrar)
            }
        }
        if (lineas.isEmpty() && vacio != null) {
            Text(vacio, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp),
                modifier = Modifier.padding(vertical = 4.dp))
        }
        LazyColumn(
            state = lista,
            modifier = Modifier.weight(1f).fillMaxWidth()
                .onSizeChanged { alto = it.height },
        ) {
            items(lineas) { l ->
                Text(l, color = Neo.Texto, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp),
                    modifier = Modifier.padding(vertical = 2.dp))
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            CampoDeTexto(escribiendo, Modifier.weight(1f), marcador = tr("Escribe...")) { escribiendo = it }
            Spacer(Modifier.width(6.dp))
            BotonPlano(tr("Enviar"), habilitado = escribiendo.isNotBlank()) {
                OnlineBridge.decir(escribiendo)
                escribiendo = ""
            }
        }
    }
}

// ----------------------------------------------------------------------
// Elegir mazo para un asiento
// ----------------------------------------------------------------------

/**
 * Los mazos DEL MODO DE LA SALA, tuyos primero: en una sala de Brawl se
 * ofrecen los de Brawl.  Y "Generame uno" en los formatos con comandante,
 * porque Brawl, Oathbreaker y Tiny Leaders no traen preconstruidos y sin eso
 * quien no se haya montado uno se encuentra la lista vacia.
 */
@Composable
private fun ElegirMazoDeSala(
    formato: forge.neo.match.NeoFormat?,
    onElegir: (forge.deck.Deck) -> Unit,
    onGenerar: (() -> Unit)?,
    onNuevo: (() -> Unit)? = null,
    onCerrar: () -> Unit,
) {
    var mazos by remember { mutableStateOf<List<DeckLoader.DeckBrief>?>(null) }
    var filtro by remember { mutableStateOf("") }
    LaunchedEffect(formato) {
        if (formato != null) DeckLoader.cargarMazos(formato) { mazos = it } else mazos = emptyList()
    }
    BackHandler { onCerrar() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.85f))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onCerrar() },
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(16.dp)
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Borde, RoundedCornerShape(12.dp))
                .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                .padding(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Elige mazo"), color = Neo.Texto,
                    style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), modifier = Modifier.weight(1f))
                onNuevo?.let {
                    BotonPlano(forge.neo.NeoText.get("picker.newDeck"), onPulsar = it)
                    Spacer(Modifier.width(6.dp))
                }
                onGenerar?.let {
                    BotonPlano(tr("Genérame uno"), onPulsar = it)
                    Spacer(Modifier.width(6.dp))
                }
                BotonPlano(tr("Cerrar"), onPulsar = onCerrar)
            }
            Spacer(Modifier.height(8.dp))
            CampoDeTexto(filtro, Modifier.fillMaxWidth(), marcador = tr("Buscar")) { filtro = it }
            Spacer(Modifier.height(8.dp))
            val lista = mazos
            if (lista == null) {
                Text(tr("Cargando mazos..."), color = Neo.TextoSuave)
            } else {
                val f = filtro.trim().lowercase()
                val visibles = lista
                    .filter { f.isEmpty() || it.nombre.lowercase().contains(f) }
                    .sortedBy { if (it.origen == DeckLoader.Origen.MIO) 0 else 1 }
                if (visibles.isEmpty()) {
                    Text(tr("No hay mazos de este modo."), color = Neo.TextoSuave)
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(visibles, key = { it.clave }) { m ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(Neo.Mesa.copy(alpha = 0.5f))
                                .clickable { DeckLoader.deckDe(m.clave)?.let(onElegir) }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            IdentidadDeColor(m.colores, tamano = 10.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(m.nombre, color = Neo.Texto, style = TextStyle(fontSize = 14.sp),
                                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            if (m.origen == DeckLoader.Origen.MIO) {
                                Text(tr("tuyo"), color = Neo.Acento, style = TextStyle(fontSize = 11.sp))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** El nombre de cada tipo de partida de la sala (decision 839), con los textos del jar. */
private fun nombreDeTipo(k: NeoLobby.Kind): String = when (k) {
    NeoLobby.Kind.TWO_HEADED -> forge.neo.NeoText.get("home.2hg")
    NeoLobby.Kind.ARCHENEMY -> forge.neo.NeoText.get("home.archenemy")
    NeoLobby.Kind.HORDE -> forge.neo.NeoText.get("horde.title")
    NeoLobby.Kind.EVENT -> forge.neo.NeoText.get("net.event")
    else -> forge.neo.NeoText.get("lobby.kind.free")
}
