package forge.neo.android.ui

import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import forge.neo.card.PtBoxStyle
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * LA MESA.
 *
 * ⚠️ **Rehecha entera el 21-09-2026 (decision 112).**  Lo que habia funcionaba
 * y era ilegible: cabecera de 36 dp, barra de rival de 36, barra de accion de
 * 56 y un carril de pila de hasta 260 dp que **encogia el tablero** cada vez
 * que alguien lanzaba algo.  Medido en un movil en horizontal, al tablero le
 * quedaba poco mas de la mitad de la pantalla - y dentro de esa mitad las
 * cartas se desplazaban horizontalmente, o sea que **la mesa no se podia
 * entender mirandola**.
 *
 * Las cuatro reglas de ahora:
 *
 * 1. **El tablero ES la interfaz.**  Solo dos franjas finas le quitan sitio, y
 *    lo que hay en ellas - vida, montones - es mesa, no controles.  Todo lo
 *    demas flota encima y **solo cuando hace falta**.
 * 2. **No se desplaza nada.**  Las cartas encogen, se solapan y se apilan
 *    (`Tablero.repartir`).  Si para entender la mesa hay que arrastrar, esto
 *    ha fallado.
 * 3. **Arriba el rival, abajo tu, en medio el combate**, siempre y en todos los
 *    formatos.  Un jugador tiene que saber de quien es cada carta sin leer.
 * 4. **Ampliar es donde se lee.**  Las cartas de la mesa no tienen que caber su
 *    texto de reglas: para eso esta la pulsacion larga, y contar con ella es lo
 *    que permite que quepan todas.
 *
 * Lo que NO ha cambiado, y es deliberado: los retratos inmutables, los cuatro
 * gestos que hablan con el motor, el pellizco, las flechas de combate y los
 * dialogos.  Esto es una redistribucion del espacio, no una reescritura de la
 * partida.
 */
@Composable
fun TableScreen(
    mesa: TableSnapshot,
    arrancando: Boolean,
    onSalir: () -> Unit,
    onTocarCarta: (Int) -> Unit = {},
    onTocarJugador: (Int) -> Unit = {},
    onOk: () -> Unit = {},
    onCancelar: () -> Unit = {},
    onAbrirZona: (Int, String) -> Unit = { _, _ -> },
    onCerrarZona: () -> Unit = {},
    onCerrarZonaDelMotor: () -> Unit = {},
    onVerZonaDelMotor: (Int) -> Unit = {},
    onRecordarPila: (String, String) -> Unit = { _, _ -> },
    onAlternarParada: (String) -> Unit = {},
    onFijarParadas: (Set<String>, Set<String>) -> Unit = { _, _ -> },
    // Sin valor por defecto A PROPOSITO: con `{}` el modo que se olvidaba de
    // pasarlo compilaba igual y "Registro" cerraba el menu sin abrir nada
    // (Quest, Ascenso y Limitado; decision 230).
    onAlternarRegistro: () -> Unit,
    onVerRival: (Int) -> Unit = {},
    /** "Reiniciar el puzzle" en el menu de la mesa (decision 362); null = no sale. */
    onReiniciar: (() -> Unit)? = null,
    /** Si [onReiniciar] reinicia una partida suelta y no un puzzle: cambia los textos. */
    reiniciarEsPartida: Boolean = false,
    /**
     * Una banda ENCIMA de la mesa, con alto de verdad (el tutorial, decision
     * 478): casi todo lo que pide se contesta tocando cartas, asi que no puede
     * flotar por delante de ellas.  null = la mesa entera, como siempre.
     */
    banda: (@Composable () -> Unit)? = null,
) {
    // Con el arabe la aplicacion va de derecha a izquierda, pero la MESA no:
    // es geometria de juego (decision 205).  Con otro idioma, lo de siempre.
    androidx.compose.runtime.CompositionLocalProvider(
        LocalReiniciarPartida provides onReiniciar,
        LocalReiniciarEsPartida provides reiniciarEsPartida,
    ) {
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
        banda?.invoke()
        Box(Modifier.weight(1f).fillMaxWidth()) {
        MesaSinEspejar {
            MesaDeJuego(
                mesa, arrancando, onSalir, onTocarCarta, onTocarJugador, onOk, onCancelar,
                onAbrirZona, onCerrarZona, onCerrarZonaDelMotor, onVerZonaDelMotor,
                onRecordarPila, onAlternarParada, onFijarParadas, onAlternarRegistro, onVerRival,
            )
        }
        }
        }
        // La moneda (decision 291), encima de la mesa y fuera del espejo: su
        // texto se lee en el sentido del idioma, como los dialogos.
        forge.neo.android.engine.MatchHub.moneda?.let { MonedaQueCae(it) }
        // Los dados (decision 300), igual que la moneda.
        forge.neo.android.engine.MatchHub.dados?.let { DadosQueRuedan(it) }
        // "No has puesto a nadie a bloquear" (decision 211), fuera del espejo:
        // es un dialogo, y en arabe se lee de derecha a izquierda como los demas.
        // La respuesta segura es la grande: volver a bloquear.
        // "¿Confirmar la eleccion?" (decision 301): la respuesta segura, la
        // grande, es volver a elegir.
        forge.neo.android.engine.MatchHub.preguntaEleccion?.let { p ->
            Confirmacion(
                titulo = p.titulo,
                detalle = tr("Has elegido: {0}", p.elegidas),
                aceptar = tr("Confirmar"),
                onAceptar = { forge.neo.android.engine.MatchHub.confirmarEleccion() },
                onCancelar = { forge.neo.android.engine.MatchHub.cambiarEleccion() },
                cancelar = tr("Cambiar"),
            )
        }
        // "¿Activar Merfolk Looter?" (decision 322): la respuesta segura, la
        // grande, es no activarla.
        forge.neo.android.engine.MatchHub.preguntaActivar?.let { p ->
            Confirmacion(
                titulo = p.titulo,
                detalle = p.texto,
                aceptar = p.aceptar.ifBlank { tr("Activar") },
                onAceptar = { forge.neo.android.engine.MatchHub.confirmarActivar() },
                onCancelar = { forge.neo.android.engine.MatchHub.cancelarActivar() },
            )
        }
        // "¿Bloquear con Devoted Druid?" (decision 432): lo marcado, lo que casi
        // seguro se queria, es bloquear; tocar fuera no hace ninguna de las dos.
        forge.neo.android.engine.MatchHub.preguntaBloquear?.let { p ->
            Confirmacion(
                titulo = p.titulo,
                detalle = p.texto,
                aceptar = tr("Usar sus habilidades"),
                onAceptar = { forge.neo.android.engine.MatchHub.usarSusHabilidades() },
                onCancelar = { forge.neo.android.engine.MatchHub.bloquearConElla() },
                cancelar = tr("Bloquear"),
                onFondo = { forge.neo.android.engine.MatchHub.olvidarBloquear() },
            )
        }
        forge.neo.android.engine.MatchHub.preguntaDeFase?.let { p ->
            Confirmacion(
                titulo = p.titulo,
                detalle = p.detalle,
                aceptar = p.seguir,
                onAceptar = { forge.neo.android.engine.MatchHub.seguirDeFase() },
                onCancelar = { forge.neo.android.engine.MatchHub.quedarseEnLaFase() },
                cancelar = forge.neo.NeoText.get("phase.ask.stay"),
            )
        }
        forge.neo.android.engine.MatchHub.preguntandoSacrificio?.let { fuente ->
            Confirmacion(
                titulo = forge.neo.NeoText.get("mana.autoSac.title"),
                detalle = forge.neo.NeoText.get("mana.autoSac.detail", fuente),
                aceptar = forge.neo.NeoText.get("mana.autoSac.go"),
                onAceptar = { forge.neo.android.engine.MatchHub.seguirSacrificando() },
                onCancelar = { forge.neo.android.engine.MatchHub.pagarAMano() },
                cancelar = forge.neo.NeoText.get("mana.autoSac.manual"),
            )
        }
        // Has caido y las IA siguen (decision 622).
        forge.neo.android.engine.MatchHub.caidoConEnPie?.let { enPie ->
            Confirmacion(
                titulo = forge.neo.NeoText.get("out.title"),
                detalle = forge.neo.NeoText.get("out.detail", enPie),
                aceptar = forge.neo.NeoText.get("out.end"),
                onAceptar = { forge.neo.android.engine.MatchHub.terminarAlCaer() },
                onCancelar = { forge.neo.android.engine.MatchHub.seguirMirandoAlCaer() },
                cancelar = forge.neo.NeoText.get("out.watch"),
            )
        }
        if (forge.neo.android.engine.MatchHub.preguntandoBloqueo) {
            Confirmacion(
                titulo = tr("¿No bloqueas con nada?"),
                detalle = tr("No has puesto ninguna criatura a bloquear y tienes con qué. Si sigues, el daño del combate entra entero."),
                aceptar = tr("Seguir sin bloquear"),
                onAceptar = { forge.neo.android.engine.MatchHub.seguirSinBloquear() },
                onCancelar = { forge.neo.android.engine.MatchHub.volverABloquear() },
                cancelar = tr("Volver a bloquear"),
            )
        }
        if (forge.neo.android.engine.MatchHub.preguntandoAtaque) {
            Confirmacion(
                titulo = forge.neo.NeoText.get("attack.ask.title"),
                detalle = forge.neo.NeoText.get("attack.ask.detail"),
                aceptar = forge.neo.NeoText.get("attack.ask.go"),
                onAceptar = { forge.neo.android.engine.MatchHub.seguirSinAtacar() },
                onCancelar = { forge.neo.android.engine.MatchHub.volverAAtacar() },
                cancelar = forge.neo.NeoText.get("attack.ask.stay"),
            )
        }
    }
    }
}

@Composable
private fun MesaDeJuego(
    mesa: TableSnapshot,
    arrancando: Boolean,
    onSalir: () -> Unit,
    onTocarCarta: (Int) -> Unit,
    onTocarJugador: (Int) -> Unit,
    onOk: () -> Unit,
    onCancelar: () -> Unit,
    onAbrirZona: (Int, String) -> Unit,
    onCerrarZona: () -> Unit,
    onCerrarZonaDelMotor: () -> Unit,
    onVerZonaDelMotor: (Int) -> Unit,
    onRecordarPila: (String, String) -> Unit,
    onAlternarParada: (String) -> Unit,
    onFijarParadas: (Set<String>, Set<String>) -> Unit,
    onAlternarRegistro: () -> Unit,
    onVerRival: (Int) -> Unit,
) {
    // DONDE ESTA CADA CARTA Y CADA JUGADOR, para poder unirlos con una flecha
    // (decision 80).  Vive aqui - una partida, un cuaderno - y lo rellenan las
    // baldosas y las chapas al colocarse.  Fuera de combate no lo lee nadie.
    val posiciones = remember { PosicionesDeMesa() }

    // AL IRSE LA MESA, VUELVE LA MUSICA DE LOS MENUS.  La de partida la pone
    // el motor (`HostedMatch.startGame`), pero nadie la quita: sin esto,
    // despues de la primera partida la musica de combate sonaba en el menu
    // para siempre.  Aqui y no en cada modo porque TODOS pasan por esta
    // pantalla - Commander, Quest, Ascenso, puzzles, limitado.  Dentro de la
    // Aventura no hace nada: alli la musica es suya (ver Musica.menus).
    DisposableEffect(Unit) {
        onDispose { forge.neo.android.engine.Musica.menus() }
    }
    // La mesa en vertical o siguiendo el giro, si se ha pedido (decision 193).
    // Aqui por lo mismo que la musica: todas las mesas pasan por esta pantalla.
    OrientacionDeMesa(mesa.idPartida, mesa.jugadores.size)
    // Donde va el aviso (decision 196): leido una vez, y en el acto si se
    // cambia desde los ajustes de dentro de la partida.
    val avisoGuardadoArriba = remember { Ajustes.avisoArriba() }
    val avisoArriba = Ajustes.avisoPosicionViva?.let { it == 1 } ?: avisoGuardadoArriba
    var tierrasAbiertas by remember { mutableStateOf(false) }
    // Las tierras de un rival en grande (decision 336): su id, o null.
    var tierrasDeRival by remember { mutableStateOf<Int?>(null) }
    var menuAbierto by remember { mutableStateOf(false) }
    // El chat de una partida en red (decision 316).  Fuera de red no existe.
    var chatAbierto by remember { mutableStateOf(false) }
    val enRed = forge.neo.android.engine.OnlineBridge.enPartida
    var ajustesAbiertos by remember { mutableStateOf(false) }
    var paradasAbiertas by remember { mutableStateOf(false) }
    // LA INTERFAZ ESCONDIDA (25-09-2026): solo la mesa, para girar tierras y
    // activar habilidades sin que el aviso y los botones tapen tus artefactos.
    // Ver [BotonDeInterfaz].
    var interfazOculta by remember { mutableStateOf(false) }
    var cajon by remember { mutableStateOf(Cajon.NINGUNO) }

    // Al pagar a mano se abre solo, salvo que el ajuste diga que no (decision
    // 258: "an option to disable the land pop ups when paying manually"); al
    // acabar el pago se cierra igual, lo abriera quien lo abriera.
    LaunchedEffect(mesa.pagoAMano) {
        tierrasAbiertas = mesa.pagoAMano && Ajustes.leerBool(Ajustes.LAND_PANEL_ON_PAY, true)
    }
    // ATRAS ABRE EL MENU DE LA PARTIDA (decision 961), y nunca sale ni concede.  Va
    // el PRIMERO de la mesa: lo que se abra encima tiene el suyo, se registra
    // despues y gana.  Siempre puesto, para que no llegue a los del modo ni a
    // Android (en una partida suelta se iba de la aplicacion).  Una repeticion no:
    // ahi atras la cierra, que no hay nada que perder.
    BackHandler(enabled = !mesa.repeticion) {
        when {
            Zoom.carta != null -> Zoom.cerrar()
            // Una pregunta del motor tapa la mesa: el menu saldria debajo.
            forge.neo.android.engine.MatchHub.pregunta != null || mesa.terminada || arrancando -> Unit
            else -> menuAbierto = true
        }
    }
    BackHandler(enabled = tierrasAbiertas) { tierrasAbiertas = false }
    BackHandler(enabled = tierrasDeRival != null) { tierrasDeRival = null }
    LaunchedEffect(mesa.jugadores, tierrasDeRival) {
        if (tierrasDeRival != null && mesa.jugadores.none { it.id == tierrasDeRival && it.tierras.isNotEmpty() }) {
            tierrasDeRival = null
        }
    }
    // Un cajon abierto sobre algo que ya no existe es un panel vacio que tapa
    // la mesa y no dice por que.
    LaunchedEffect(mesa.pila.isEmpty(), mesa.combate.isEmpty()) {
        if (cajon == Cajon.PILA && mesa.pila.isEmpty()) cajon = Cajon.NINGUNO
        if (cajon == Cajon.COMBATE && mesa.combate.isEmpty()) cajon = Cajon.NINGUNO
    }

    val bloqueadoresArrastrables = if (mesa.declarandoBloqueadores)
        mesa.jugadores.filter { it.esLocal }.flatMap { it.criaturas }.map { it.id }.toSet()
    else emptySet()

    // EL MOTOR ESTA ESPERANDO QUE SENYALES ALGO.
    //
    // Se calcula UNA vez y aqui arriba porque lo que hace con el dato cada
    // baldosa es apagarse: lo que no vale se atenua y lo valido se queda a
    // plena luz, que es la seccion 15 del encargo.  Sin esto, "elige una
    // criatura" en una mesa de veinte permanentes obliga a ir tocando a ver
    // cual responde.
    val apuntando = mesa.jugadores.any { j ->
        j.campo.any { it.seleccionable } || j.cartasEnMano.any { it.seleccionable } ||
            j.mando.any { it.seleccionable } || j.comandantes.any { it.seleccionable }
    }

    // ESCONDIDA DE VERDAD solo mientras el motor no te pregunta nada.  Si te
    // pide elegir (el objetivo de la habilidad que acabas de activar, a quien
    // atacar, que descartar), el aviso y su "Cancelar" vuelven solos, y al
    // contestar se esconden otra vez: esconder la interfaz no puede dejarte
    // sin saber que se espera de ti.
    // EN VERTICAL, LAS CARTAS COMO EN EL FORGE DE MOVIL (decision 551), si esta
    // puesto: filas del mismo tamanyo que se desplazan y la mano como una fila
    // mas.  Ahi nada queda encima de las cartas, asi que no hay interfaz que
    // esconder.
    LaunchedEffect(Unit) { DisposicionForge.asegurarLeida(); TamanoDeMesa.asegurarLeido() }
    val configuracionDeMesa = androidx.compose.ui.platform.LocalConfiguration.current
    val mesaEnVertical = configuracionDeMesa.screenHeightDp > configuracionDeMesa.screenWidthDp
    val modoForge = mesaEnVertical && DisposicionForge.encendida
    // EN HORIZONTAL (decision 766, rehecha): la mesa de siempre ENTERA - mano,
    // chapas, botones, montones -, y solo las cartas del campo de cada jugador
    // en las dos filas de Forge (ver CampoDeJugador).  Ana, con captura de la
    // primera version (mano como fila y una columna al lado): *"quiero que sea
    // exactamente igual que el formato horizontal normal pero con las
    // disposiciones de la mesa del Forge, dos filas y ya esta"*.
    val filasForgeEnHorizontal = !mesaEnVertical && DisposicionForge.enHorizontal
    val sinInterfaz = interfazOculta && !apuntando && !mesa.eligiendoJugador && !modoForge

    // EN VERTICAL, FILAS QUE SE DESPLAZAN (decision 417), si esta puesto.
    LaunchedEffect(Unit) { FilasDesplazables.asegurarLeido() }
    val configuracion = androidx.compose.ui.platform.LocalConfiguration.current
    val enVertical = configuracion.screenHeightDp > configuracion.screenWidthDp
    CompositionLocalProvider(
        LocalPosicionesDeMesa provides posiciones,
        LocalBloqueadoresArrastrables provides bloqueadoresArrastrables,
        LocalApuntando provides apuntando,
        LocalAccionElegir provides mesa.accionElegir,
        LocalObjetivosDePila provides remember(mesa.pila.firstOrNull()) {
            mesa.pila.firstOrNull()?.let { ObjetivosDePila(it.idsCartasObjetivo.toSet(), it.idsJugadoresObjetivo.toSet()) }
                ?: ObjetivosDePila()
        },
        LocalFilasDesplazables provides (enVertical && FilasDesplazables.encendido),
        LocalSinNombres provides mesa.sinNombres,
        LocalNombreEncima provides mesa.nombreEncima,
        LocalMarcoDeColor provides mesa.marcoDeColor,
        LocalNombresEnMano provides mesa.nombresEnMano,
        LocalManoEnAbanico provides mesa.manoEnAbanico,
    ) {
    Box(Modifier.fillMaxSize().background(Neo.Mesa).windowInsetsPadding(WindowInsets.safeDrawing)) {

        // Tapete procedural y quieto: profundidad sin un bucle de fotogramas.
        // El tapete elegido en Personalizar, o la mesa de siempre.
        // Con el tapete SOLO EN EL CAMPO (decision 877), aqui va la mesa de
        // siempre y el tapete lo pone el tablero, mas abajo.
        val tapeteEnElCampo = Ajustes.leerBool(forge.neo.NeoSettings.PLAYMAT_FIELD_ONLY, false) &&
            mesa.jugadores.isNotEmpty() &&
            Personalizacion.enUso(Personalizacion.Tipo.TAPETE) != Personalizacion.NINGUNO
        if (tapeteEnElCampo) ArenaFondo(Modifier.fillMaxSize())
        else FondoPersonal(Personalizacion.Tipo.TAPETE, Modifier.fillMaxSize())

        if (mesa.jugadores.isEmpty()) {
            Esperando(arrancando)
        } else {
            // TU ASIENTO SIEMPRE ABAJO.  En una mesa de verdad te sientas en un
            // sitio y el rival enfrente; que tu mitad salte de arriba a abajo
            // segun el orden en que el motor devolvio los jugadores es de las
            // cosas que mas desorientan.
            //
            // Mirando una partida de solo IAs no hay asiento propio: el primero
            // hace de "abajo".  Sin esto, en modo observador se veia una sola
            // mesa y la otra mitad de la partida no salia.
            val yo = mesa.jugadores.firstOrNull { it.esLocal } ?: mesa.jugadores.firstOrNull()
            val rivales = mesa.jugadores.filter { it !== yo }
            // LAS QUE SE ESTAN YENDO guardan su sitio en la fila hasta que les llega el golpe
            // (decision 844).  Solo para PINTAR las mesas: todo lo demas mira la de verdad.
            remember(mesa) { Fantasmas.mesaNueva(mesa, posiciones) }
            val mesaPintada = Fantasmas.conHuecos(mesa)
            fun pintado(j: PlayerSnapshot): PlayerSnapshot = mesaPintada.jugadores.firstOrNull { it.id == j.id } ?: j
            // Y al motor no le llega ni un toque sobre ellas: para el ya no estan.
            val tocarEnMesa = remember(onTocarCarta) { { id: Int -> if (!Fantasmas.yaNoEsta(id)) onTocarCarta(id) } }
            // DOS MESAS Y SOLO DOS, pase lo que pase (decision 43): con cuatro
            // no se leeria ninguna.  Quien se ve arriba lo decide el MOTOR, que
            // ademas cambia solo cuando hay algo que elegir en la mesa de otro
            // - eso no es comodidad, es lo unico que evita una partida
            // bloqueada en una pregunta que no se puede contestar.
            val arriba = rivales.firstOrNull { it.id == mesa.rivalVisto } ?: rivales.firstOrNull()
            // TODAS LAS MESAS A LA VEZ (decision 489): en filas o, desde la 490,
            // en cuadricula.  0 = pestanyas, como siempre.  Se lee en cada repintado.
            //
            // ⚠️ SOLO SI CABE (01-11-2026, Discord con captura de un movil en
            // vertical: cartas reducidas a una tira).  Cada casilla de la
            // cuadricula mide la mitad del ancho, y en un movil de pie eso son
            // ~205 dp: de cada campo solo se ve un trozo y hay que desplazar de
            // lado en todas.  Ana: "es imposible que funcione bien".  Ahi va la
            // mesa de siempre, un rival cada vez con sus pestanyas; en
            // horizontal y en tablet, la cuadricula como hasta ahora.
            val caben = LocalConfiguration.current.screenWidthDp >= ANCHO_PARA_TODAS_LAS_MESAS
            val mesasALaVez = caben && Ajustes.leerBool(Ajustes.MESAS_RIVALES, false)
            // En orden de turno a partir de ti (en red no eres el primer asiento):
            // la cuadricula los sienta en ese orden alrededor.
            val rivalesEnOrden = mesa.jugadores.indexOf(yo).let { i ->
                if (i < 0) rivales else mesa.jugadores.drop(i + 1) + mesa.jugadores.take(i)
            }
            // Con todos a la vista, cada rival lleva su chapa en su casilla: la
            // franja de arriba se queda sin pestanyas ni chapa del centro.
            val todosALaVista = mesasALaVez && rivales.count { !it.haPerdido } > 1
            // Y en cuadricula la tuya va en tu casilla, no junto a la mano...
            // salvo si estas solo en tu mitad (dos rivales en pie): entonces tu
            // campo es el de siempre y tu chapa tambien (decision 688).
            val chapaEnMiCasilla = todosALaVista && rivales.count { !it.haPerdido } >= 3

            val elegiblesEnMano = yo?.cartasEnMano.orEmpty().count { it.seleccionable }

            // EL AVISO SE APARTA DE LO QUE HAY QUE TOCAR (decision 561, Discord
            // 29-10-2026 con captura: el aviso de arriba a la derecha tapaba el
            // planeswalker del rival justo cuando el motor pedia elegirlo).  Se
            // prueba cada hueco por orden - el que el jugador eligio en Ajustes,
            // el otro, la franja de arriba a la izquierda si no lleva pestanyas
            // de rivales - y si en todos pisa algo elegible, se recoge.  Mientras
            // no cambie la pregunta no vuelve atras: nada de dar saltos.
            val idsElegibles = mesa.jugadores.flatMap { j -> j.campo + j.cartasEnMano + j.mando }
                .filter { it.seleccionable }.map { it.id }.toSet()
            // EN VERTICAL, EL PLANO A LA IZQUIERDA (decision 803, Discord
            // 17-12-2026 con captura de Rogue Commander).  A la derecha de la
            // chapa solo hay sitio para la regleta y el menu: con un plano de
            // nombre largo el menu se quedaba con tamanyo cero.  La izquierda esta
            // vacia si no hay fichas de rival; si las hay, el plano se queda a la
            // derecha y solo con su simbolo.
            val estrecha = LocalPantallaEstrecha.current
            val conFichas = rivales.size > 1 && !todosALaVista
            val planoALaIzquierda = estrecha && mesa.planos.isNotEmpty() && !conFichas && !todosALaVista
            val izquierdaLibre = !conFichas && !planoALaIzquierda
            val huecos = buildList {
                if (avisoArriba) { add(HuecoDeAviso.ARRIBA); add(HuecoDeAviso.ABAJO) }
                else { add(HuecoDeAviso.ABAJO); add(HuecoDeAviso.ARRIBA) }
                if (izquierdaLibre) add(HuecoDeAviso.IZQUIERDA)
                add(HuecoDeAviso.RECOGIDO)
            }
            var huecoAviso by remember(mesa.mensaje, idsElegibles, mesa.jugadoresElegibles, mesa.eligiendoJugador, avisoArriba) {
                mutableIntStateOf(0)
            }
            val hueco = huecos[huecoAviso.coerceAtMost(huecos.lastIndex)]
            // Abierto por el jugador para leerlo, se queda donde esta (decision 881).
            val avisoAbierto = remember(mesa.mensaje) { mutableStateOf(false) }
            // Lo que ocupa el aviso cuando va arriba a la derecha: la tarjeta de la
            // pila baja eso para no taparlo (decision 789).
            var altoDelAvisoPx by remember { mutableIntStateOf(0) }
            val apartarSiPisa = Modifier.onGloballyPositioned { c ->
                if (huecoAviso >= huecos.lastIndex || !c.isAttached || avisoAbierto.value) return@onGloballyPositioned
                if (idsElegibles.isEmpty() && !mesa.eligiendoJugador) return@onGloballyPositioned
                val r = c.boundsInRoot()
                if (r.width <= 0f) return@onGloballyPositioned
                if (posiciones.pisa(r) { k ->
                        k is ClaveDeMesa.Carta && k.id in idsElegibles ||
                            k is ClaveDeMesa.Jugador && mesa.puedeElegirse(k.id)
                    }) huecoAviso++
            }
            var manoPedida by remember(yo?.id) { mutableStateOf<Boolean?>(null) }
            var abiertaPorElMotor by remember(yo?.id) { mutableStateOf(false) }
            LaunchedEffect(elegiblesEnMano) {
                // Una pregunta nueva no queda escondida detras de una decision
                // anterior de plegar la mano.
                if (elegiblesEnMano > 0) {
                    manoPedida = true
                    abiertaPorElMotor = true
                } else if (abiertaPorElMotor) {
                    // Y al contestarla se vuelve a lo de antes (decision 217):
                    // la abrio la pregunta, no el jugador.
                    manoPedida = null
                    abiertaPorElMotor = false
                }
            }
            // DECLARANDO ATACANTES O BLOQUEADORES, LA MANO SE RECOGE (decision
            // 217).  Reportado en itch.io: *"A siege target is under UI elements
            // on the bottom right ... I have to hide my hand to even see it"*.
            // Una batalla que lanzas es TUYA y va a tu banda de atras, que es
            // justo lo que tapa la mano abierta - y ahi no se puede jugar nada
            // de la mano.  En combate ya salia recogida de fabrica, pero una
            // mano abierta una vez (a mano, o por una pregunta del motor) se
            // quedaba abierta para siempre.  Vuelve a lo de fabrica en cada
            // declaracion; si la despliegas despues, es tuya.
            val declarando = mesa.declarandoAtacantes || mesa.declarandoBloqueadores
            LaunchedEffect(declarando) {
                if (declarando && elegiblesEnMano == 0) manoPedida = null
            }
            // SIN NADA QUE JUGAR, LA MANO BAJA (decision 544, apagado de fabrica;
            // Discord, 28-10-2026: *"automatically collapses the hand area
            // downward when none of the cards in hand can be cast"*).  Como en
            // combate: en cada cambio entre "hay algo" y "no hay nada" se vuelve
            // a lo de fabrica, y desplegarla a mano vale hasta el siguiente o
            // hasta el turno siguiente.
            val manoSeRecoge = Ajustes.leerBool(Ajustes.MANO_SE_RECOGE, false)
            // Las de fuera cuentan (decision 571): son jugables desde la mano.
            // Y en el MULLIGAN no se recoge (decision 602; Discord, 01-11-2026:
            // *"I hope the hand can be expanded during the mulligan phase"*):
            // ahi no se puede jugar nada, pero es justo cuando hay que mirarla.
            // Mientras se decide, el motor todavia no ha empezado el turno 1.
            val nadaQueJugar = mesa.turno > 0 &&
                (yo?.cartasEnMano.orEmpty() + yo?.cartasDeFuera.orEmpty())
                    .none { it.jugable || it.seleccionable }
            LaunchedEffect(nadaQueJugar, manoSeRecoge, mesa.turno) {
                if (manoSeRecoge && elegiblesEnMano == 0) {
                    // En el mulligan, abierta: lo de fabrica en un movil bajo es
                    // recogida, y ahi tampoco se veria.
                    manoPedida = if (nadaQueJugar) false else if (mesa.turno == 0) true else null
                }
            }

            // Donde acaba la mesa y donde empiezan el aviso y los botones, para que
            // la tarjeta de la pila se quede encima de ellos (decision 789).
            var pieDeMesaPx by remember { mutableIntStateOf(0) }
            var cimaDeBotonesPx by remember { mutableIntStateOf(0) }
            BoxWithConstraints(
                Modifier.fillMaxSize().onGloballyPositioned { pieDeMesaPx = it.boundsInRoot().bottom.toInt() },
            ) {
                val anchoTotal = maxWidth
                // LA MANO CON SU FILA ENTERA (decision 380, apagado de fabrica):
                // en vertical y estrecho, tu chapa sube a su linea y la mano se
                // queda con todo el ancho.  Lo que se coloca contando con el
                // alto de la mano suma [lineaDeChapa].
                val manoAncha = Ajustes.leerBool(Ajustes.HAND_FULL_ROW, false) &&
                    maxWidth < maxHeight && maxWidth < 480.dp && yo != null
                val lineaDeChapa = if (manoAncha && !chapaEnMiCasilla) LINEA_DE_CHAPA else 0.dp
                val mano = arenaHandLayout(
                    maxHeight.value, manoPedida, mesa.fase.esCombate, elegiblesEnMano > 0,
                )
                // Con la mano VACIA tambien, si hay algo que lanzar desde el
                // cementerio o el exilio (decision 580, Discord: *"when the hand
                // is empty, cards in the exile and graveyard zones that can be
                // cast ... don't seem to show up"*): sin esto la zona de la
                // mano no se pintaba, y ellas viven ahi (decision 571).
                val hayMano = yo?.esLocal == true && (yo.mano > 0 || yo.cartasDeFuera.isNotEmpty())
                // Con la interfaz escondida la mano se recoge tambien: abierta
                // se sube encima de tu mitad de la mesa, que es justo lo que
                // se queria dejar a la vista.
                val manoAbierta = hayMano && mano.expanded && !sinInterfaz
                val altoMano by animateDpAsState(
                    if (manoAbierta) mano.height.dp else MANO_RECOGIDA.dp, tween(180), label = "mano",
                )
                // Lo que mide abierta, para que los botones no se muevan (696).
                val altoManoAbierta = arenaHandLayout(maxHeight.value, true, false, false).height.dp

                // Las filas de la mesa de Forge (decision 551): quien se ve y a que
                // tamanyo va la carta, la misma en toda la mesa.
                val rivalesForge = if (todosALaVista) rivalesEnOrden.filter { !it.haPerdido }
                    else listOfNotNull(arriba)
                // Con la carta entera, como Forge (ver MesaEstiloForge).
                val medidasForge = remember(maxWidth, maxHeight, rivalesForge.size, yo?.esLocal, TamanoDeMesa.factor) {
                    medidasForge(
                        (maxHeight - FRANJA_SUPERIOR - BANDA_DE_ABAJO_FORGE).value, maxWidth.value,
                        rivalesForge.size, yo?.esLocal == true, soloArte = false,
                    )
                }

                // EL ZOOM DE LA MESA (seccion 7.3, decision 26).  El factor se
                // acumula en un solo numero compartido para que las dos mitades
                // se acerquen juntas, y el propio  coerceIn  hace de reset.
                var escalaMesa by remember { mutableFloatStateOf(1f) }
                var desplazamientoMesa by remember { mutableStateOf(Offset.Zero) }

                // Para "tocar la mesa vacia": el detector de toques se monta una
                // vez, asi que lee la mesa y la accion de su momento por aqui.
                // Y donde esta el tablero va en una caja y no en un estado:
                // anotarlo en cada colocacion no tiene que repintar nada.
                val mesaActual by rememberUpdatedState(mesa)
                val okActual by rememberUpdatedState(onOk)
                val escondidaActual by rememberUpdatedState(sinInterfaz)
                val cajaDelTablero = remember { arrayOfNulls<LayoutCoordinates>(1) }

                // El rincon de los botones.  Se anima porque aparece y
                // desaparece varias veces por turno: sin animar, tu banda de
                // tierras daba un salto cada vez que el motor encendia un boton.
                val verBotones = botonesVisibles(mesa) && !sinInterfaz
                //
                // Y EN LA FRANJA DE LA MANO NO TAPAN NADA (decision 929; Benzmerc y
                // Ana, 30-12-2026, a cuatro y en horizontal: apilados llegaban a la
                // fila de tus criaturas).  Con tu mesa en un cuarto de la pantalla, o
                // con las cartas en filas de Forge, van abajo, en fila, a la derecha
                // de la mano, y el campo no les guarda sitio.
                val botonesConLaMano = maxWidth > maxHeight && !modoForge && yo?.esLocal == true &&
                    (chapaEnMiCasilla || filasForgeEnHorizontal)
                val anchoDeBotones = if (botonesConLaMano) (anchoTotal * .27f).coerceIn(200.dp, 280.dp) else 0.dp
                val reservaDeBotones by animateDpAsState(
                    if (verBotones && !botonesConLaMano) 200.dp else 0.dp,
                    tween(180), label = "reserva",
                )

                val alSoltar: (Int, Arrastre.Blanco?) -> Unit = { origen, donde ->
                    // ⚠️ DECLARANDO ATACANTES EL ORDEN SE INVIERTE, y no es un
                    // capricho: `InputAttack` solo entiende **"defensor, luego
                    // atacantes"**.  Con el orden normal, arrastrar una criatura
                    // sobre Nissa la mandaba contra el defensor ANTERIOR: el
                    // ataque se declaraba perfectamente, solo que contra quien
                    // no era.
                    //
                    // ⚠️ PERO LO QUE VIENE DE LA MANO NO ES COMBATE NUNCA, y se
                    // mira lo primero (decision 226).  `declarandoBloqueadores`
                    // mira la FASE, y la fase sigue siendo la de bloqueadores
                    // despues de declararlos, cuando ya tienes prioridad para
                    // lanzar un instantaneo: el arrastre se tomaba por un
                    // bloqueo, no hacia nada y la carta volvia a la mano.  Y
                    // tocar una carta de la mano no la juega, asi que no habia
                    // otra forma (itch.io, 05-10-2026, con video: Nightmare's
                    // Thirst con Inspired Charge en la pila).
                    val desdeLaMesa = mesa.jugadores.any { j -> j.campo.any { it.id == origen } }
                    if (!desdeLaMesa) {
                        // FUERA DE LA MESA, SOLTAR ES LANZAR Y NADA MAS.  Antes
                        // se tocaba ademas lo de debajo del dedo, y si el
                        // lanzamiento no salia (sin mana, o una carta que ahora
                        // no se puede jugar) ese segundo toque ACTIVABA el
                        // permanente de debajo - y una habilidad de girar no se
                        // deshace (itch.io, 28-09-2026: "I tried to swipe up to
                        // play a card and hit an existing card while dragging,
                        // and it activated that instead").  El objetivo lo pide
                        // el motor despues, como en el escritorio.  Decision 171.
                        // Salvo un aura soltada sobre una criatura, que la elige
                        // de objetivo ella sola (decision 498).
                        forge.neo.android.engine.MatchHub.armarAura(origen, donde)
                        onTocarCarta(origen)
                    } else if (mesa.declarandoAtacantes && donde is Arrastre.Blanco.Jugador) {
                        onTocarJugador(donde.id)
                        onTocarCarta(origen)
                    } else if (mesa.declarandoBloqueadores) {
                        // Y AL BLOQUEAR, IGUAL: `InputBlock` guarda un atacante
                        // actual y todo lo que toques se entiende referido a el.
                        parejaDeBloqueoArrastrada(mesa, origen, donde)?.let { (atacante, bloqueador) ->
                            onTocarCarta(atacante)
                            onTocarCarta(bloqueador)
                        }
                    } else if (donde is Arrastre.Blanco.Carta &&
                        forge.neo.android.engine.MatchHub.bloquearArrastrando(origen, donde.id)
                    ) {
                        // Te atacan y aun no se declaran bloqueadores: soltar tu
                        // criatura sobre un atacante pasa y le bloquea (decision
                        // 432).  Ya lo ha hecho la llamada de arriba.
                    } else if (mesa.declarandoAtacantes) {
                        // En combate, como siempre.
                        onTocarCarta(origen)
                        when (donde) {
                            is Arrastre.Blanco.Carta -> onTocarCarta(donde.id)
                            is Arrastre.Blanco.Jugador -> onTocarJugador(donde.id)
                            null -> Unit
                        }
                    }
                    // Y un permanente arrastrado fuera de combate no hace nada:
                    // tocarlo sigue activandolo, pero un dedo que empieza el
                    // gesto encima de el, no.
                }
                // Desde una que ya se esta yendo (decision 844), nada: el motor ya no la tiene en la
                // mesa, y soltarla se tomaria por lanzarla.
                val soltarEnMesa: (Int, Arrastre.Blanco?) -> Unit = { origen, donde ->
                    if (!Fantasmas.yaNoEsta(origen)) alSoltar(origen, donde)
                }

                // ------------------------------------------------------------
                // EL TABLERO.  Se lleva todo menos las dos franjas.
                // ------------------------------------------------------------
                Box(
                    Modifier
                        .fillMaxSize()
                        .padding(
                            top = FRANJA_SUPERIOR,
                            bottom = if (modoForge) BANDA_DE_ABAJO_FORGE else MANO_RECOGIDA.dp + 4.dp + lineaDeChapa,
                        )
                        // EL GESTO VA FUERA DE LA CAPA ESCALADA, y no es un
                        // detalle: puesto dentro, el dedo llega en coordenadas
                        // ya divididas por la escala y la mesa se moveria menos
                        // cuanto mas acercada este - al reves de lo que se
                        // espera.
                        .pellizcoDeMesa { factor, movimiento, foco ->
                            if (factor > 1.01f) forge.neo.android.engine.Tutorial.gesto(forge.neo.tutorial.Gesture.BOARD_ZOOM)
                            val antes = escalaMesa
                            escalaMesa = (escalaMesa * factor).coerceIn(1f, 2.5f)
                            // El factor DE VERDAD: si el tope ha recortado el
                            // zoom y se usara el crudo, el punto de debajo de
                            // los dedos se iria solo al llegar al maximo.
                            val real = if (antes > 0f) escalaMesa / antes else 1f
                            desplazamientoMesa =
                                if (escalaMesa <= 1.001f) Offset.Zero
                                else foco + movimiento - (foco - desplazamientoMesa) * real
                        }
                        // TOCAR LA MESA VACIA PULSA EL BOTON PRINCIPAL, si el
                        // jugador lo ha encendido (Ajustes.TOCAR_MESA_ACTUA).
                        // Solo llega aqui el toque que ninguna carta se ha
                        // quedado, y aun asi se mira que el punto no caiga en una
                        // carta anotada: pasar prioridad por tocar una carta que
                        // no respondia seria justo el fallo que esto no puede
                        // tener.  Y nunca en una decision de combate (ver la
                        // guardia de `AccionesContextuales`).
                        .then(
                            if (mesa.tocarMesaActua) Modifier.onGloballyPositioned { cajaDelTablero[0] = it }
                                .pointerInput(Unit) {
                                    detectTapGestures { punto ->
                                        val m = mesaActual
                                        val raiz = cajaDelTablero[0]?.takeIf { it.isAttached }?.localToRoot(punto)
                                        val enCombate = m.decisionDeCombate &&
                                            (m.declarandoAtacantes || m.declarandoBloqueadores)
                                        // NUNCA el toque de una ampliacion (decision 742, Discord
                                        // 27-11-2026 con video): mantener pulsado el comandante, el
                                        // dado planar o un rasgo de la zona de mando, que no estan en
                                        // `posiciones`, abria la carta y al soltar el dedo ese mismo
                                        // toque llegaba aqui como "mesa vacia" y pasaba.  Con la
                                        // carta ampliada, o recien cerrada, no es la mesa.
                                        val enAmpliacion = Zoom.carta != null ||
                                            System.currentTimeMillis() - Zoom.cerradaEn < 600
                                        if (raiz != null && !posiciones.hayAlgoEn(raiz) && !enCombate &&
                                            !enAmpliacion &&
                                            // Ni devolviendo cartas del mulligan: un dedo
                                            // que no acierta en la carta no puede
                                            // confirmarlo (decision 815).
                                            !m.botones.devolviendoCartas &&
                                            m.hayJugadorLocal && m.botones.ok.isNotBlank() &&
                                            m.botones.okActivo && !escondidaActual
                                        ) {
                                            okActual()
                                        }
                                    }
                                }
                            else Modifier,
                        ),
                ) {
                    // Quieto al acercar la mesa, como el de pantalla completa.
                    if (tapeteEnElCampo) FondoPersonal(
                        Personalizacion.Tipo.TAPETE,
                        Modifier.fillMaxSize().padding(horizontal = 4.dp)
                            .clip(androidx.compose.foundation.shape.RoundedCornerShape(12.dp)),
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            // ⚠️ EL RECORTE VA FUERA DE LA CAPA, NO DENTRO.
                            // `clip = true` dentro del `graphicsLayer` recorta
                            // en coordenadas **de la capa**, o sea que el propio
                            // recorte se escala: al acercar, la mesa se salia
                            // por arriba y se comia la franja de encima.
                            .clipToBounds()
                            .graphicsLayer {
                                scaleX = escalaMesa
                                scaleY = escalaMesa
                                // Al escalar desde el centro, lo que se sale por
                                // cada lado es la mitad de lo que ha crecido:
                                // mas que eso seria empujar la mesa fuera de su
                                // marco y dejar la pantalla en blanco.
                                val topeX = size.width * (escalaMesa - 1f) / 2f
                                val topeY = size.height * (escalaMesa - 1f) / 2f
                                // Mas el temblor de un hechizo gordo (decision 454).
                                translationX = desplazamientoMesa.x.coerceIn(-topeX, topeX) + GolpeDeHechizo.sacudida
                                translationY = desplazamientoMesa.y.coerceIn(-topeY, topeY)
                                // Con un efecto encima, como textura (decision 844): ver `hayEfectoEncima`.
                                // Acercada no, que la textura se veria borrosa.
                                compositingStrategy =
                                    if (escalaMesa == 1f && hayEfectoEncima) androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                                    else androidx.compose.ui.graphics.CompositingStrategy.Auto
                            },
                    ) {
                        if (modoForge) MesaEstiloForge(
                            mesaPintada, rivalesForge.map(::pintado), yo?.let(::pintado), medidasForge, tocarEnMesa, onTocarJugador, soltarEnMesa, onAbrirZona,
                            onVerTierras = { tierrasDeRival = it },
                        ) else CompositionLocalProvider(LocalFilasForge provides filasForgeEnHorizontal) {
                            ArenaMesa(
                                mesaPintada, arriba?.let(::pintado), yo?.let(::pintado), tocarEnMesa, onTocarJugador, soltarEnMesa, onAbrirZona,
                                onVerTierras = { tierrasDeRival = it },
                                reservaDeBotones = reservaDeBotones,
                                // Todos los rivales a la vez (decision 489), los que siguen en pie.
                                // Solo los que siguen en pie: al caer uno, la cuadricula se
                                // recoloca y te deja mas sitio a ti (ver MesaEnCuadricula).
                                todosLosRivales = if (todosALaVista) rivalesEnOrden.filter { !it.haPerdido }.map(::pintado) else emptyList(),
                            )
                        }
                    }
                }

                // LAS FLECHAS DEL COMBATE, sobre la pantalla ENTERA.
                //
                // A pantalla completa y no sobre el tablero: las chapas de
                // jugador viven ahora en las franjas, o sea fuera del tablero, y
                // un lienzo del tamanyo del tablero recortaria justo la punta de
                // la flecha que dice a quien estas atacando.
                //
                // Fuera de la capa escalada porque los rectangulos que lee ya
                // vienen transformados, y es un `Canvas`, o sea que **el dedo lo
                // atraviesa**: una flecha que se comiera un toque seria un
                // bloqueo que no se puede declarar.
                if (mesa.combate.isNotEmpty()) {
                    FlechasDeCombate(mesa.combate, posiciones, Modifier.fillMaxSize())
                }
                // Y la de la pila a sus objetivos (decision 151).  Solo la de
                // ARRIBA, que es lo que se va a resolver: con cinco cosas en la
                // pila, cinco abanicos de flechas no dicen nada.
                mesa.pila.firstOrNull()?.let { cima ->
                    if (!sinInterfaz && (cima.idsCartasObjetivo.isNotEmpty() || cima.idsJugadoresObjetivo.isNotEmpty())) {
                        FlechasDePila(cima.idsCartasObjetivo, cima.idsJugadoresObjetivo, posiciones, Modifier.fillMaxSize())
                    }
                }
                // LOS DESTELLOS de lo que se acaba de resolver (decision 412).
                // Como las flechas: a pantalla completa, fuera de la capa
                // escalada y sin coger el dedo.  Vacio, ni existe.
                DestellosDeMesa(posiciones, mesa, Modifier.fillMaxSize())
                // El equipo que cambia de criatura, volando (decision 445).
                VuelosDeEnganche(posiciones, mesa, Modifier.fillMaxSize())
                // Y la carta que entra en la mesa (decision 526).
                VuelosDeEntrada(posiciones, mesa, Modifier.fillMaxSize())
                // LA ENTRADA DE TU COMANDANTE (decision 413), encima de todo
                // lo de la mesa y por debajo de los paneles.
                // Con sitio para la mano ABIERTA siempre: se pliega y se abre a mitad de la entrada.
                EscenaEntradaComandante(posiciones, if (modoForge) maxOf(altoManoAbierta, BANDA_DE_ABAJO_FORGE) else altoManoAbierta + 12.dp)
                // Los hechizos famosos al resolverse (decision 454).
                EscenaGolpeDeHechizo(posiciones)
                // La mesa de AHORA, no la del primer instante (que puede estar vacia).
                val mesaDePrueba by androidx.compose.runtime.rememberUpdatedState(mesa)
                LaunchedEffect(Unit) {
                    EntradaComandante.asegurarLeido()
                    if (forge.neo.android.engine.Pruebas.entradaDePrueba) {
                        while (true) {
                            kotlinx.coroutines.delay(2500)
                            val mia = mesaDePrueba.jugadores.firstOrNull { it.esLocal }?.campo?.firstOrNull { it.esCriatura }
                            if (mia != null) EntradaComandante.pedir(
                                mia.id, mia.carta, listOf(forge.neo.match.Element.FIRE, forge.neo.match.Element.LIGHT),
                                firma = forge.neo.android.engine.Pruebas.firmaDePrueba,
                            )
                        }
                    }
                }
                // El gancho de la mesa preparada (decision 929): cuando ya tienes la prioridad.
                forge.neo.android.engine.Pruebas.mesaPreparada?.let { nombre ->
                    val lista = mesa.botones.okActivo && mesa.turno >= 1 && mesa.jugadores.any { it.esLocal && it.mano > 0 }
                    val contexto = androidx.compose.ui.platform.LocalContext.current
                    var puesta by remember { mutableStateOf(false) }
                    LaunchedEffect(lista) {
                        if (!lista || puesta) return@LaunchedEffect
                        kotlinx.coroutines.delay(3000)
                        puesta = true
                        val lineas = java.io.File(contexto.getExternalFilesDir(null), nombre).readLines()
                        forge.neo.android.engine.MatchHub.trampa { it.setupGameState(lineas) }
                    }
                }
                // El gancho de prueba del numero del dano (decision 424).
                if (forge.neo.android.engine.Pruebas.danoDePrueba) LaunchedEffect(Unit) {
                    var k = 0
                    while (true) {
                        kotlinx.coroutines.delay(800)
                        mesaDePrueba.jugadores.forEach { j ->
                            if (!j.esLocal) j.campo.forEach { Destellos.dano(ClaveDeMesa.Carta(it.id), 1 + k++ % 6, true, false) }
                            Destellos.dano(ClaveDeMesa.Jugador(j.id), 1 + k % 5, !j.esLocal, !j.esLocal && k % 2 == 0)
                        }
                    }
                }
                // Las piezas de los destellos, leidas en cuanto hay una carta en la
                // mesa (ya se sabe a que tamanyo): el primer hechizo las encuentra hechas.
                val densidadDePiezas = LocalDensity.current.density
                LaunchedEffect(Unit) {
                    val una = snapshotFlow {
                        posiciones.claves().firstNotNullOfOrNull { c -> posiciones.enRaiz(c)?.takeIf { c is ClaveDeMesa.Carta && it.width > 1f } }
                    }.filterNotNull().first()
                    Destellos.preparar(una.width, una.height, densidadDePiezas)
                }
                // Los ganchos de prueba de un hechizo famoso y de las cartas que se van (decision 844).
                if (forge.neo.android.engine.Pruebas.hechizoDePrueba != forge.neo.match.SpellSignature.NONE || forge.neo.android.engine.Pruebas.salidasDePrueba) {
                    LaunchedEffect(Unit) {
                        Destellos.asegurarLeido()
                        while (true) {
                            kotlinx.coroutines.delay(3000)
                            val suyas = mesaDePrueba.jugadores.filter { !it.esLocal }.flatMap { it.campo }.filter { it.esCriatura }
                            val firma = forge.neo.android.engine.Pruebas.hechizoDePrueba
                            // Congelado, uno solo: dos encima falsean la captura.
                            if (firma != forge.neo.match.SpellSignature.NONE && GolpeDeHechizo.vivos.isEmpty()) GolpeDeHechizo.pedir(firma, if (firma.atTarget) suyas.firstOrNull()?.id else null)
                            if (forge.neo.android.engine.Pruebas.salidasDePrueba) suyas.forEachIndexed { i, c ->
                                val salidas = forge.neo.match.ImpactMotion.Exit.entries
                                posiciones.enRaiz(ClaveDeMesa.Carta(c.id))?.let { Fantasmas.probar(c, it, salidas[i % salidas.size]) }
                            }
                        }
                    }
                }
                LaunchedEffect(Unit) {
                    Destellos.asegurarLeido()
                    // El gancho de prueba: una tanda cada 0,8 s sobre lo que haya.
                    if (forge.neo.android.engine.Pruebas.destellosDePrueba) {
                        while (true) {
                            kotlinx.coroutines.delay(800)
                            val claves = posiciones.claves()
                            val mias = mesa.jugadores.firstOrNull { it.esLocal }?.campo
                                ?.map { ClaveDeMesa.Carta(it.id) }?.toSet().orEmpty()
                            Destellos.probar(
                                claves.filter { it is ClaveDeMesa.Carta },
                                origen = claves.firstOrNull { it is ClaveDeMesa.Jugador },
                                entran = mias,
                            )
                        }
                    }
                }

                // ------------------------------------------------------------
                // LA FRANJA DE ARRIBA: el rival, las fases y el menu.
                // ------------------------------------------------------------
                // ⚠️ LA CHAPA DEL RIVAL, EN EL CENTRO (decision 122).  Como en
                // Arena: el rival arriba en medio y tu abajo en medio.  No es
                // estetica - la chapa es ADONDE SE ATACA, y en el centro la
                // flecha va al sitio obvio en vez de cruzar la mesa en diagonal
                // hasta una esquina.  Los dos laterales pesan lo mismo, y eso
                // es lo que la deja centrada de verdad: con uno solo, se
                // centraria en lo que sobra.
                Row(
                    Modifier.align(Alignment.TopCenter).fillMaxWidth().height(FRANJA_SUPERIOR)
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // SIN NADA EN MEDIO, EL LATERAL IZQUIERDO NO PESA (Discord,
                    // 29-10-2026, en chino y en vertical: la regleta y su dialogo
                    // "partially cut off").  Los dos pesos iguales estan para
                    // centrar la chapa del rival; sin chapa en la franja (la mesa
                    // de Forge la pone encima de su campo, decision 551) y sin
                    // fichas, la mitad izquierda se quedaba vacia y la regleta
                    // con la otra mitad.
                    val centroVacio = !(arriba != null && !todosALaVista && !modoForge) &&
                        !(rivales.size > 1 && !todosALaVista)
                    Row(
                        if (centroVacio) Modifier else Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                    // ⚠️ LOS OTROS RIVALES VAN AQUI, en la franja.
                    //
                    // Estaban debajo, flotando sobre el tablero, y ahi **caen
                    // justo encima de los artefactos del rival** - reportado
                    // con captura: "40 Liliana" y "33 Chandra" tapando su
                    // Obelisk y su Sol Ring.  En la franja hay hueco de sobra
                    // (con tres rivales son dos fichas, porque el tercero es la
                    // chapa de al lado) y ahi no hay ni una carta que tapar.
                    if (rivales.size > 1 && !todosALaVista) {
                        FichasDeRival(
                            rivales = rivales.filter { it.id != arriba?.id },
                            visto = mesa.rivalVisto,
                            deTurno = mesa.deTurno,
                            eligiendoJugador = mesa.eligiendoJugador,
                            elegible = { mesa.puedeElegirse(it) },
                            // Con los botones de jugador a la vista, la ficha
                            // cambia de mesa y no elige (decision 409).
                            tocarElige = !(mesa.hayJugadorLocal && mesa.jugadoresElegibles.isNotEmpty()),
                            onVerRival = onVerRival,
                            onTocarJugador = onTocarJugador,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                    }
                    if (planoALaIzquierda) EtiquetaDePlano(mesa.planos)
                    }
                    // En la de Forge, la chapa va encima de su campo (decision 551).
                    arriba?.takeIf { !todosALaVista && !modoForge }?.let { j ->
                        Spacer(Modifier.width(6.dp))
                        ChapaDeJugador(
                            j, mesa.esDeTurno(j.id), mesa.puedeElegirse(j.id),
                            onTocarJugador, onAbrirZona,
                            montonesEnLaMesa = true,
                        )
                        Spacer(Modifier.width(6.dp))
                    }
                    Row(
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // EL PLANO ACTIVO (decision 264): su nombre, siempre a la
                        // vista; tocarlo lo amplia (girado para leerlo).
                        if (mesa.planos.isNotEmpty() && !planoALaIzquierda) {
                            EtiquetaDePlano(mesa.planos, corta = estrecha)
                            Spacer(Modifier.width(4.dp))
                        }
                        RegletaDeFases(
                            turno = mesa.turno,
                            ronda = mesa.ronda,
                            esDeNoche = mesa.esDeNoche,
                            faseMotor = mesa.faseMotor,
                            faseAgrupada = mesa.fase,
                            turnoMio = mesa.jugadores.any { it.esLocal && mesa.esDeTurno(it.id) },
                            paradasMias = mesa.paradas,
                            paradasRival = mesa.paradasRival,
                            onEditar = { paradasAbiertas = true },
                            // Con peso: la regleta se queda con lo que SOBRA y el
                            // boton del menu se mide antes.  En vertical (decision
                            // 193) la regleta no cabia y empujaba el menu fuera de
                            // la pantalla, con tamano cero: sin el no se podia ni
                            // abrir la pausa ni salir de la partida.
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Spacer(Modifier.width(4.dp))
                        if (enRed) {
                            BotonDeChat(forge.neo.android.engine.OnlineBridge.chatSinLeer) { chatAbierto = true }
                            Spacer(Modifier.width(4.dp))
                        }
                        BotonDeMenu(mesa) { menuAbierto = true }
                    }
                }

                // EL AVISO ARRIBA A LA DERECHA, si se ha pedido (decision 196):
                // debajo de la regleta de fases, lejos de tus cartas, que es lo
                // que hay que tocar cuando el aviso pide elegir.
                // EN CUADRICULA, EL AVISO VA EN LA FRANJA DE ARRIBA (decision 490):
                // abajo a la derecha caia encima de tu casilla, justo en lo que te
                // pide tocar.  La franja la dejan libre las pestanyas que se fueron.
                // En la de Forge el aviso va abajo, junto a tu chapa (decision 551).
                if (!sinInterfaz && todosALaVista && !modoForge) {
                    AvisoDeMesa(
                        mesa,
                        Modifier.align(Alignment.TopStart).padding(start = 6.dp)
                            .heightIn(max = if (avisoAbierto.value) Dp.Unspecified else FRANJA_SUPERIOR).widthIn(max = anchoTotal * .62f),
                        compacto = true, estadoAbierto = avisoAbierto,
                    )
                } else if (EntradaComandante.tapa) {
                    // Los de arriba caen encima de la entrada (decision 882); el de abajo, no.
                } else if (!sinInterfaz && !modoForge && hueco == HuecoDeAviso.ARRIBA) {
                    AvisoDeMesa(
                        mesa,
                        Modifier.align(Alignment.TopEnd)
                            .padding(top = FRANJA_SUPERIOR + 8.dp, end = 6.dp)
                            .widthIn(max = anchoTotal * .45f)
                            .onSizeChanged { altoDelAvisoPx = it.height }
                            .then(apartarSiPisa),
                        estadoAbierto = avisoAbierto,
                    )
                } else if (!sinInterfaz && !modoForge && hueco == HuecoDeAviso.IZQUIERDA) {
                    // En la franja, en una linea y a la izquierda de la chapa
                    // del rival, que va en el centro.
                    AvisoDeMesa(
                        mesa,
                        Modifier.align(Alignment.TopStart).padding(start = 6.dp)
                            .heightIn(max = if (avisoAbierto.value) Dp.Unspecified else FRANJA_SUPERIOR).widthIn(max = anchoTotal * .36f)
                            .then(apartarSiPisa),
                        compacto = true, estadoAbierto = avisoAbierto,
                    )
                }

                // LO QUE SE DICE EN EL CHAT, unos segundos arriba en el centro
                // (decision 316): ahi no tapa ni tu mano ni los botones.
                if (enRed && !chatAbierto) {
                    AvisoDeChatReciente(
                        Modifier.align(Alignment.TopCenter).padding(top = FRANJA_SUPERIOR + 6.dp),
                    ) { chatAbierto = true }
                }

                // LA PILA Y EL COMBATE, pegados al canto derecho y flotando.
                //
                // ⚠️ El relleno de abajo no es simetria: **es lo que ocupan los
                // botones**.  Sin el, la chapa de la pila se centraba en el alto
                // util y su pie quedaba debajo de "Fin de turno" - o sea que la
                // linea que dice A QUIEN APUNTA el hechizo, que es la mitad de
                // por que existe la chapa, no se leia (visto en el movil de QA).
                // Con un comandante entrando, espera (decision 882).
                if (!sinInterfaz && !EntradaComandante.tapa) Column(
                    Modifier.align(Alignment.CenterEnd)
                        .padding(top = FRANJA_SUPERIOR, bottom = if (modoForge) BANDA_DE_ABAJO_FORGE + 8.dp else 112.dp),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    val densidad = androidx.compose.ui.platform.LocalDensity.current
                    // Con peso y sin llenar: la chapa de combate se mide antes y
                    // la tarjeta se queda con el alto que sobre (decision 789).
                    PilaEnLaMesa(
                        mesa.pila,
                        teToca = mesa.botones.okActivo,
                        eligiendo = apuntando || mesa.eligiendoJugador || mesa.pagoAMano || mesa.pagando != null ||
                            mesa.declarandoAtacantes || mesa.declarandoBloqueadores,
                        ancho = minOf(if (anchoTotal > 1000.dp) 300.dp else 250.dp, anchoTotal * .62f),
                        modifier = Modifier.weight(1f, fill = false),
                        arriba = if (!modoForge && !todosALaVista && hueco == HuecoDeAviso.ARRIBA)
                            with(densidad) { altoDelAvisoPx.toDp() } + 14.dp else 0.dp,
                        // Los 112 de abajo ya los pone esta columna.
                        abajo = if (modoForge || cimaDeBotonesPx == 0) 0.dp
                            else (with(densidad) { (pieDeMesaPx - cimaDeBotonesPx).toDp() } - 112.dp).coerceIn(0.dp, 160.dp),
                        onAbrir = { cajon = Cajon.PILA },
                    )
                    if (mesa.combate.isNotEmpty()) {
                        ChapaDeCombate(mesa.combate) { cajon = Cajon.COMBATE }
                    }
                }

                // ------------------------------------------------------------
                // LA FRANJA DE ABAJO: tu chapa, tu mano y lo que se te pide.
                // ------------------------------------------------------------
                // En la de Forge (decision 551), una banda de alto fijo con tu
                // chapa, el aviso y los botones; la mano es una fila del tablero.
                if (modoForge) Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    BotonesDeJugador(
                        mesa, onTocarJugador,
                        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    BandaDeAbajoForge(mesa, yo, onTocarJugador, onAbrirZona, onOk, onCancelar)
                } else Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                    // Si el motor espera un JUGADOR, un boton con cada nombre
                    // (decision 384), encima del aviso y los botones.
                    // En cuadricula no: todas las chapas estan a la vista y se tocan
                    // (en verde cuando valen), y los botones caian encima de la tuya.
                    if (!sinInterfaz && !todosALaVista) BotonesDeJugador(
                        mesa, onTocarJugador,
                        Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                    // EL AVISO Y LOS BOTONES, JUNTOS Y A LA DERECHA.
                    //
                    // Estaban en las dos esquinas y eran **dos intrusiones** en
                    // el tablero en vez de una: el cartel se plantaba encima de
                    // tu primera criatura por la izquierda y los botones encima
                    // de tus artefactos por la derecha.  Juntos, el lado
                    // izquierdo de la mesa se queda limpio - y ademas se leen
                    // donde ya estas mirando, que es el boton que vas a pulsar.
                    if (!sinInterfaz) Row(
                        Modifier.fillMaxWidth()
                            .onGloballyPositioned { cimaDeBotonesPx = it.boundsInRoot().top.toInt() }
                            .padding(horizontal = 6.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        if (!todosALaVista && (hueco == HuecoDeAviso.ABAJO || hueco == HuecoDeAviso.RECOGIDO)) {
                            AvisoDeMesa(
                                mesa,
                                Modifier.widthIn(max = anchoTotal * .52f).then(apartarSiPisa),
                                forzarRecogido = hueco == HuecoDeAviso.RECOGIDO, estadoAbierto = avisoAbierto,
                            )
                            Spacer(Modifier.width(8.dp))
                        }
                        if (!botonesConLaMano) AccionesContextuales(mesa, onOk, onCancelar, visibles = verBotones)
                    }
                    // LOS BOTONES NO SE MUEVEN AL ABRIR O CERRAR LA MANO
                    // (decision 696; Discord, 18-11-2026: *"the hand collapsing
                    // and expanding also moved the action buttons. This can lead
                    // to misclicks"*).  Van siempre a la altura de la mano
                    // ABIERTA: con ella recogida queda un hueco transparente
                    // debajo, por el que se ve y se toca la mesa.  Un boton que
                    // cambia de sitio se acaba pulsando donde ya no esta
                    // (principio 6b).
                    if (!sinInterfaz && hayMano && mano.canExpand && !botonesConLaMano) {
                        Spacer(Modifier.height((altoManoAbierta - altoMano).coerceAtLeast(0.dp)))
                    }
                    // Tu chapa en su linea, A LA DERECHA (decision 380), debajo de
                    // los botones: con la mano desplegada esta linea queda encima
                    // de la mesa, y a la izquierda tapaba el monton de tu
                    // biblioteca.  La derecha ya es de los controles.
                    if (manoAncha && !chapaEnMiCasilla) yo?.let { j ->
                        Box(
                            Modifier.fillMaxWidth().height(LINEA_DE_CHAPA).padding(horizontal = 6.dp),
                            contentAlignment = Alignment.CenterEnd,
                        ) {
                            ChapaDeJugador(
                                j, mesa.esDeTurno(j.id), mesa.puedeElegirse(j.id),
                                onTocarJugador, onAbrirZona,
                                montonesEnLaMesa = true,
                                // Aqui no le quita sitio a nadie: el tope de
                                // las de los rivales.
                                anchoFijo = 150.dp,
                            )
                        }
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .height(altoMano)
                            .then(
                                if (manoAbierta) Modifier.background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color(0xF00A0F16))
                                    )
                                ) else Modifier
                            )
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        val conMano = yo?.takeIf { hayMano }
                        // TU CHAPA, PEGADA A LA IZQUIERDA, con la vida y los
                        // montones dentro; la mano se queda con el resto y se
                        // pinta en el medio.
                        //
                        // ⚠️ La decision 122 la llevo al centro, debajo de la del
                        // rival, como en Arena, y se deshizo el 24-09-2026:
                        // *"mi nombre dejalo a la izquierda pegado, y mi mano en
                        // el centro, como estaba"*.  Las chapas de los RIVALES
                        // siguen centradas arriba: esas son adonde se ataca.
                        if (!manoAncha && !chapaEnMiCasilla) yo?.let { j ->
                            ChapaDeJugador(
                                j, mesa.esDeTurno(j.id), mesa.puedeElegirse(j.id),
                                onTocarJugador, onAbrirZona,
                                Modifier.padding(bottom = 2.dp),
                                montonesEnLaMesa = true,
                                // Con tope: un nombre largo no se come la mano
                                // (decisiones 364 y 380).
                                anchoFijo = 72.dp,
                            )
                        }
                        if (conMano == null) {
                            // Mirando una partida de IA contra IA no hay mano
                            // que ensenyar, y eso es correcto: no es tuya.
                            Spacer(Modifier.weight(1f))
                        } else if (manoAbierta) {
                            ManoEnAbanico(conMano, onTocarCarta, alSoltar,
                                Modifier.weight(1f).fillMaxHeight())
                            Box(
                                Modifier.width(34.dp).fillMaxHeight()
                                    .clickable { manoPedida = false },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text("\u2304", color = Neo.Aviso, fontSize = 20.sp)
                            }
                        } else {
                            ManoRecogida(conMano, Modifier.weight(1f).fillMaxHeight()) {
                                // Con la interfaz escondida, tocar la mano la
                                // vuelve a traer toda: si quieres jugar una
                                // carta, quieres tambien los botones.
                                if (sinInterfaz) {
                                    interfazOculta = false
                                    manoPedida = true
                                } else if (mano.canExpand) {
                                    manoPedida = true
                                } else {
                                    // Sin sitio para desplegarla, la mano se
                                    // mira en el visor de zonas.
                                    onAbrirZona(conMano.id, "Hand")
                                }
                            }
                        }
                        // El sitio de los botones, este o no este encendido alguno:
                        // la mano no puede bailar con ellos (decision 929).
                        if (botonesConLaMano) Spacer(Modifier.width(anchoDeBotones))
                        // SIEMPRE, con mano o sin ella, abierta o recogida: es
                        // la unica forma de volver, asi que no puede irse nunca.
                        BotonDeInterfaz(
                            oculta = interfazOculta,
                            teEspera = mesa.hayJugadorLocal && mesa.botones.hayAlguno,
                            modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
                        ) { interfazOculta = !interfazOculta }
                    }
                }

                // Los botones junto a la mano (decision 929): fuera de su fila, que
                // recogida mide menos que un boton.
                if (botonesConLaMano && verBotones) Box(
                    Modifier.align(Alignment.BottomEnd)
                        .padding(end = 46.dp, bottom = 3.dp).width(anchoDeBotones),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    AccionesContextuales(mesa, onOk, onCancelar, enFila = true, cartelEncima = true)
                }

                // LA CARTA DE LA MANO QUE SE ESTA MIRANDO.
                //
                // Se pinta AQUI y no dentro de la mano porque este es el unico
                // sitio que sabe cuanto hueco queda de verdad por encima del
                // carril: dentro salia cortada por arriba (ver [CartaEnLaMano]).
                if (modoForge && hayMano) {
                    // Encima de la fila de la mano, que es la ultima del tablero.
                    val debajo = BANDA_DE_ABAJO_FORGE + medidasForge.fila.dp
                    PreviaDeMano(
                        altoDisponible = maxHeight - debajo - FRANJA_SUPERIOR,
                        anchoTotal = anchoTotal,
                        modifier = Modifier.align(Alignment.BottomStart).padding(bottom = debajo + 4.dp),
                    )
                } else if (manoAbierta) {
                    PreviaDeMano(
                        altoDisponible = maxHeight - altoMano - lineaDeChapa - FRANJA_SUPERIOR,
                        anchoTotal = anchoTotal,
                        modifier = Modifier.align(Alignment.BottomStart)
                            .padding(bottom = altoMano + lineaDeChapa + 4.dp),
                    )
                }

                // LA PILA ABIERTA, encima de todo lo de la mesa.  Ver
                // [AbanicoDePila]: se abre tocando el "xN" de una baldosa.
                PanelDeAbanico(mesa, todosALaVista, onTocarCarta)

                // QUITAR EL ZOOM, y que se vea que se puede.  El pellizco hacia
                // dentro tambien lo quita, pero cuando la mesa se ha ido de
                // sitio lo que hace falta es un boton: el gesto que te ha metido
                // en el lio no es el primero en el que piensas para salir.
                if (escalaMesa > 1.001f) {
                    Box(
                        Modifier.align(Alignment.BottomStart)
                            .padding(
                                start = 8.dp,
                                bottom = if (modoForge) BANDA_DE_ABAJO_FORGE + 8.dp
                                    else MANO_RECOGIDA.dp + 52.dp + lineaDeChapa,
                            ),
                    ) {
                        BotonPlano(tr("Quitar el zoom")) {
                            escalaMesa = 1f
                            desplazamientoMesa = Offset.Zero
                        }
                    }
                }

                if (tierrasAbiertas && yo?.esLocal == true) {
                    PanelDeTierras(yo.tierras, onTocarCarta, { tierrasAbiertas = false }, Modifier.fillMaxSize(), mana = yo.mana,
                        pagando = mesa.pagando)
                }
                // LAS DE UN RIVAL, solo para mirar (decision 336).
                // Si deja de verse su campo (otra pestanya de rival, o ha perdido), se
                // cierra solo en vez de quedarse en "0 / 0".
                mesa.jugadores.firstOrNull { it.id == tierrasDeRival && it.tierras.isNotEmpty() }?.let { rival ->
                    PanelDeTierras(
                        rival.tierras,
                        tocar = { id -> rival.tierras.firstOrNull { it.id == id }?.let { ampliarDeMesa(it, rival.tierras) } },
                        cerrar = { tierrasDeRival = null },
                        modifier = Modifier.fillMaxSize(),
                        deRival = rival.nombre,
                    )
                }
            }

            // EL CAJON, por encima del tablero y por debajo de todo lo demas.
            when (cajon) {
                Cajon.PILA -> if (mesa.pila.isNotEmpty()) CajonDePila(mesa.pila, mesa.hayRecordado, onRecordarPila) { cajon = Cajon.NINGUNO }
                Cajon.COMBATE -> if (mesa.combate.isNotEmpty()) CajonDeCombate(mesa.combate) { cajon = Cajon.NINGUNO }
                Cajon.NINGUNO -> Unit
            }

            if (paradasAbiertas) {
                DialogoDeParadas(mesa.paradas, mesa.paradasRival, onFijarParadas,
                    onCerrar = { paradasAbiertas = false },
                    orden = ordenDeTurnos(mesa.jugadores, mesa.deTurno, mesa.equipoDe),
                    esDeNoche = mesa.esDeNoche)
            }

            if (menuAbierto) {
                MenuDeMesa(
                    mesa,
                    onCerrar = { menuAbierto = false },
                    onTierras = { tierrasAbiertas = true },
                    onRegistro = onAlternarRegistro,
                    onAjustes = {
                        forge.neo.android.engine.Tutorial.gesto(forge.neo.tutorial.Gesture.SETTINGS_OPEN)
                        ajustesAbiertos = true
                    },
                    onSalir = onSalir,
                )
            }

            // LOS AJUSTES SIN SALIR DE LA PARTIDA, a pantalla completa y
            // encima de todo: son ajustes, no la mesa.  La partida se para
            // mientras estan abiertos (ver ParaLaPartidaMientrasSeVe).
            if (ajustesAbiertos) {
                Box(Modifier.fillMaxSize()) {
                    ParaLaPartidaMientrasSeVe()
                    AjustesScreen(
                        onVolver = {
                            ajustesAbiertos = false
                            forge.neo.android.engine.MatchHub.ajustesCambiados()
                        },
                        enPartida = true,
                    )
                }
            }
        }

        // EL VISOR, encima de la mesa y debajo del dialogo del motor: una
        // pregunta tiene un hilo esperando detras y un cementerio no, asi que si
        // coinciden manda la pregunta.
        //
        // ⚠️ Que boton de cerrar se pasa lo decide `delMotor`, NO
        // `puedesElegir`: desde que un cementerio propio con un Gravecrawler
        // dentro tambien vale `puedesElegir`, mirar ese campo vaciaba el hueco
        // equivocado y el visor se quedaba abierto para siempre (decision 28).
        mesa.zonaAbierta?.takeUnless { it.delMotor && EntradaComandante.tapa }?.let { z ->
            VisorDeZona(z, onTocarCarta, if (z.delMotor) onCerrarZonaDelMotor else onCerrarZona, onVerZonaDelMotor)
        }

        mesa.registro?.let { lineas -> PanelDeRegistro(lineas, mesa.registroParaCopiar, onAlternarRegistro) }

        if (enRed && chatAbierto) {
            PanelDeChat(forge.neo.android.engine.OnlineBridge.sala?.chat.orEmpty()) { chatAbierto = false }
        }

        // UN RESPIRO ANTES DEL CARTEL (decision 541, Discord, metior: *"lingering
        // on the life total for a second or 2 before fading in the 'You win' like
        // in MTG Arena"*): el ultimo golpe y la vida a 0 se ven, y el cartel
        // entra fundido.  Sin camara lenta ni temblor: las animaciones de esta
        // mesa son cortas y explican algo, y eso no explica nada.
        var finALaVista by remember(mesa.terminada) { mutableStateOf(false) }
        // «Ver la mesa» desde el cartel (decision 590): lo aparta para mirar
        // la mesa como quedo -tu biblioteca ya se ve boca arriba- y una
        // pastilla arriba lo devuelve.
        var finApartado by remember(mesa.terminada) { mutableStateOf(false) }
        LaunchedEffect(mesa.terminada) {
            if (mesa.terminada) {
                kotlinx.coroutines.delay(RESPIRO_FIN_MS)
                finALaVista = true
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = mesa.terminada && finALaVista && !finApartado,
            enter = androidx.compose.animation.fadeIn(tween(300)),
        ) {
            // Si has ganado TU, y no solo quien gano: es lo que decide si el
            // cartel celebra o informa.
            val tuyo = mesa.ganaMiLado || mesa.jugadores.any {
                it.esLocal && !mesa.ganador.isNullOrBlank() && it.nombre == mesa.ganador
            }
            // Una repeticion (decision 594): ni fiesta ni "siguiente partida"
            // (lo que se graba es una partida suelta), y el titulo lo dice.
            FinDePartida(mesa.ganador, tuyo && !mesa.repeticion, onSalir, mesa.partidoSigue && !mesa.repeticion,
                mesa.partidaNumero, mesa.partidasDelPartido, mesa.marcador, mesa.motivoFin,
                onVerMesa = { finApartado = true }, repeticion = mesa.repeticion)
        }
        if (mesa.terminada && finALaVista && finApartado) {
            Box(Modifier.fillMaxSize().padding(top = 10.dp), contentAlignment = Alignment.TopCenter) {
                Text(
                    tr("Volver al resultado"),
                    color = Neo.Texto,
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(Neo.Panel)
                        .border(1.dp, Neo.Acento, RoundedCornerShape(50))
                        .clickable { finApartado = false }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
    }
}

/** Lo que se queda la mesa a la vista antes del cartel de fin (decision 541). */
private const val RESPIRO_FIN_MS = 1500L

/** Que hay abierto sobre la mesa.  Uno como mucho: dos cajones se taparian. */
private enum class Cajon { NINGUNO, PILA, COMBATE }

/**
 * EL BOTON DEL MENU.  Tres rotulos fijos de la cabecera vieja caben aqui.
 *
 * Avisa cuando dentro hay algo que mirar - un pago a mano pendiente, o llamadas
 * del motor sin implementar -, porque si no seria un boton que no dice nunca
 * nada y nadie lo abriria.
 */
@Composable
private fun BotonDeMenu(mesa: TableSnapshot, onPulsar: () -> Unit) {
    val avisa = mesa.pagoAMano || mesa.sinImplementar > 0
    Box(
        Modifier.botonDelMando(Mando.MENU).size(30.dp).clip(RoundedCornerShape(8.dp))
            .background(Color(0x730B1219))
            .border(1.dp, (if (avisa) Neo.Aviso else Neo.Borde).copy(alpha = .6f), RoundedCornerShape(8.dp))
            .clickable(onClick = onPulsar)
            .semantics { contentDescription = tr("Men\u00fa de la partida") },
        contentAlignment = Alignment.Center,
    ) {
        Text("\u2261", color = if (avisa) Neo.Aviso else Neo.TextoSuave, fontSize = 15.sp)
    }
}

/**
 * EL COMBATE, EN UNA CHAPA.
 *
 * Las flechas dicen quien pega a quien encima de las propias cartas (decision
 * 80) y son el sitio donde se lee el combate.  Esta chapa contesta a lo unico
 * que las flechas no pueden: **cuanto entra si no haces nada**, y quien ataca a
 * un rival que ahora mismo no se esta viendo - ahi la flecha no tiene donde
 * acabar.
 */
@Composable
private fun ChapaDeCombate(combate: List<Enfrentamiento>, onAbrir: () -> Unit) {
    val libres = combate.filter { it.pasaSinBloquear }
    val entran = libres.sumOf { it.atacante.fuerza }
    Column(
        Modifier
            .widthIn(max = 98.dp)
            .clip(RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp))
            .background(Color(0xCC0E1620))
            .border(1.dp, Neo.Peligro.copy(alpha = .5f), RoundedCornerShape(topStart = 12.dp, bottomStart = 12.dp))
            .clickable(onClick = onAbrir)
            .padding(horizontal = 8.dp, vertical = 5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(tr("COMBATE"), color = Neo.Peligro, fontSize = 9.sp, fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace)
        Text(tr("{0} ataques", combate.size), color = Neo.TextoSuave, fontSize = 9.sp)
        // CRIATURAS con criaturas y el DANYO aparte (decision 214).  Decia
        // "6 ataques / 9 sin bloquear" con el 9 siendo la fuerza sumada, y se
        // leia como nueve criaturas sin bloquear de seis que atacan.
        if (libres.isNotEmpty()) {
            Text(tr("{0} sin bloquear", libres.size), color = Neo.TextoSuave, fontSize = 9.sp)
            Text(
                tr("{0} de da\u00f1o", entran), color = Neo.Peligro, fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** El resumen en palabras del combate, en el mismo cajon que la pila. */
@Composable
private fun CajonDeCombate(combate: List<Enfrentamiento>, onCerrar: () -> Unit) {
    BackHandler(onBack = onCerrar)
    Box(Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = .55f)).clickable(onClick = onCerrar)) {
        Column(
            Modifier.align(Alignment.CenterEnd).fillMaxHeight().widthIn(max = 320.dp)
                .background(Neo.Panel.copy(alpha = .97f))
                .clickable(enabled = false) {}
                .verticalScroll(rememberScrollState()).padding(8.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("COMBATE"), color = Neo.Peligro, fontSize = 11.sp, fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace, modifier = Modifier.weight(1f))
                BotonPlano(tr("Cerrar"), onPulsar = onCerrar)
            }
            Spacer(Modifier.height(6.dp))
            PanelDeCombate(combate, Modifier.fillMaxWidth())
        }
    }
}


/**
 * El mana flotante.  Con [onUsar] (solo el tuyo) cada pastilla se toca para
 * gastarla en el pago en curso, como los pips del escritorio: sin esto el mana
 * que sobra de una tierra que da dos se quedaba ahi sin forma de usarlo, y el
 * pago automatico elegia por ti cual.
 */
@Composable
internal fun ReservaDeMana(
    mana: List<ManaFlotante>, onUsar: ((Int) -> Unit)? = null,
    /** Mas juntas y pequenyas, para la chapa de ancho fijo (decision 567): asi caben las seis. */
    apretada: Boolean = false,
) {
    // La explicacion del mana restringido que se esta leyendo (decision 782).
    var explicando by remember { mutableStateOf<String?>(null) }
    explicando?.let { texto -> ExplicacionDeMana(texto) { explicando = null } }
    Row(
        horizontalArrangement = Arrangement.spacedBy(if (apretada) 2.dp else if (onUsar != null) 6.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        mana.forEach { m ->
            // EL MANA QUE SOLO VALE PARA ALGO (decision 782): anillo ambar y,
            // mantenida, de que carta viene y para que sirve.  Sin pagar nada
            // en curso, un toque normal tambien lo explica.
            val restringida = m.ayuda.isNotEmpty()
            val recorte = if (onUsar != null && !apretada) Modifier.clip(RoundedCornerShape(8.dp)) else Modifier
            val toque = when {
                restringida -> recorte.combinedClickable(
                    onClick = { if (onUsar != null) onUsar(m.mascara) else explicando = m.ayuda },
                    onLongClick = { explicando = m.ayuda },
                )
                onUsar != null -> recorte.clickable { onUsar(m.mascara) }
                else -> recorte
            }
            // El anillo va POR DENTRO de la pastilla: no cambia ningun tamanyo.
            val anillo = if (restringida) Modifier.border(1.5.dp, Neo.Aviso, CircleShape) else Modifier
            Row(
                // El toque se lleva algo de margen alrededor: 16 dp de
                // pastilla no se aciertan con un dedo.
                // Apretada, sin recortar: la pastillita del numero asoma por la
                // esquina y el recorte redondo se la comeria.
                if (onUsar != null) toque.padding(2.dp) else toque,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Apretada, 13 dp: caben las SEIS (cinco colores e incoloro) en los
                // 112 dp de la chapa (Ana, 29-10-2026).
                if (apretada) {
                    // Y CUANTOS, EN LA ESQUINA Y NO AL LADO: "x2" a la derecha de cada
                    // una pedia casi 200 dp con las seis dobles.  Asi cada color mide
                    // lo mismo tenga 1 o 9, y la chapa no cambia de ancho por eso.
                    // Con dos o tres cifras (un combo de mana a tope: "123") la
                    // pastillita asoma mas: se le guarda sitio a la derecha para
                    // que no tape el simbolo de al lado.
                    Box(Modifier.padding(end = when {
                        m.cuantos >= 100 -> 9.dp
                        m.cuantos >= 10 -> 5.dp
                        else -> 0.dp
                    })) {
                        PastillaSuelta(m.mascara, anillo, tamano = 13.dp)
                        if (m.cuantos > 1) Text(
                            m.cuantos.toString(),
                            color = if (restringida) Neo.Aviso else Neo.Texto,
                            style = TextStyle(fontSize = 7.sp, fontWeight = FontWeight.Bold, lineHeight = 7.sp),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .offset(x = 4.dp, y = (-3).dp)
                                .background(Neo.Mesa.copy(alpha = .92f), RoundedCornerShape(3.dp))
                                .border(0.5.dp, Neo.Borde, RoundedCornerShape(3.dp))
                                .padding(horizontal = 1.5.dp),
                        )
                    }
                    return@Row
                }
                PastillaSuelta(m.mascara, anillo, tamano = if (onUsar == null) 13.dp else 16.dp)
                if (m.cuantos > 1) {
                    Text(
                        "x" + m.cuantos,
                        color = if (restringida) Neo.Aviso else Neo.Texto,
                        style = TextStyle(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        ),
                        modifier = Modifier.padding(start = 1.dp),
                    )
                }
            }
        }
    }
}

/**
 * EL GLOBO DEL MANA RESTRINGIDO (decision 782): el texto de
 * `RestrictedMana.describe`, encima de la reserva (o debajo si no cabe), y se
 * cierra tocando donde sea.  Una ventanita aparte para no empujar la fila.
 */
@Composable
private fun ExplicacionDeMana(texto: String, onCerrar: () -> Unit) {
    val hueco = with(androidx.compose.ui.platform.LocalDensity.current) { 4.dp.roundToPx() }
    val posicion = remember(hueco) {
        object : androidx.compose.ui.window.PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: androidx.compose.ui.unit.IntRect,
                windowSize: androidx.compose.ui.unit.IntSize,
                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                popupContentSize: androidx.compose.ui.unit.IntSize,
            ): androidx.compose.ui.unit.IntOffset {
                val x = anchorBounds.left.coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
                val arriba = anchorBounds.top - popupContentSize.height - hueco
                val y = if (arriba >= 0) arriba
                else (anchorBounds.bottom + hueco).coerceAtMost((windowSize.height - popupContentSize.height).coerceAtLeast(0))
                return androidx.compose.ui.unit.IntOffset(x, y)
            }
        }
    }
    androidx.compose.ui.window.Popup(
        popupPositionProvider = posicion,
        onDismissRequest = onCerrar,
        properties = androidx.compose.ui.window.PopupProperties(focusable = menuConFoco(alCerrar = onCerrar)),
    ) {
        Box(
            Modifier
                .widthIn(max = 300.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Aviso.copy(alpha = .7f), RoundedCornerShape(10.dp))
                .clickable(onClick = onCerrar)
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            Text(texto, color = Neo.Texto, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp))
        }
    }
}

@Composable
internal fun Vida(vida: Int, haPerdido: Boolean, tamanoSp: Float) {
    // Verde, ambar y rojo, con los cortes puestos sobre 40 - que es lo que
    // empieza teniendo un jugador de Commander, no 20.  La primera version
    // heredo los cortes de un formato de 20 vidas y pintaba en verde a un
    // jugador con 17, o sea a menos de la mitad y a un golpe de perder.
    val color = when {
        haPerdido -> Neo.TextoSuave
        vida <= 10 -> Neo.Peligro
        vida <= 20 -> Neo.Aviso
        else -> Neo.Valido
    }
    val animado by animateColorAsState(color, tween(250), label = "vida")

    // EL GOLPE SE VE, NO SOLO EL RESULTADO.
    //
    // Es el efecto que mas falta hacia de toda la mesa y no es adorno: el
    // numero cambiaba **sin mas**, asi que perder cuatro vidas por un ataque que
    // no miraste y perder una por un dolor de tierra se veian exactamente
    // igual.  Lo que se recuerda de una partida de Arena es justo esto - el
    // `-3` subiendo -, y lo que hace es contestar a "que acaba de pasarme".
    //
    // Se dispara solo cuando el numero cambia, asi que en reposo **no hay ni un
    // fotograma de mas**: es la regla de bateria de la seccion 7.1 - un efecto
    // que tenga la GPU trabajando sin que pase nada esta mal aunque se vea
    // bien.
    var delta by remember { mutableIntStateOf(0) }
    var anterior by remember { mutableIntStateOf(vida) }
    val pulso = remember { Animatable(1f) }
    val subida = remember { Animatable(1f) }
    LaunchedEffect(vida) {
        if (vida == anterior) return@LaunchedEffect
        delta = vida - anterior
        anterior = vida
        // El numero da un tirON y vuelve: 110 + 140 ms, dentro de la banda de
        // la seccion 7.1.  Sin esto el cartel flotante se lee como si fuera de
        // otro sitio en vez de salir del propio marcador.
        launch {
            pulso.snapTo(1f)
            pulso.animateTo(1.18f, tween(110))
            pulso.animateTo(1f, tween(140))
        }
        subida.snapTo(0f)
        // ⚠️ 700 ms, y es la unica excepcion consciente a la banda de 150-250.
        // Aquella es para TRANSICIONES; esto es **texto que hay que leer**, y
        // un `-3` que se va en un cuarto de segundo no se lee: se intuye.  El
        // movimiento sigue siendo corto - sube 22 dp -, lo que dura es poder
        // mirarlo.
        subida.animateTo(1f, tween(700))
    }

    Box(contentAlignment = Alignment.Center) {
        Text(
            if (haPerdido) "X" else "" + vida,
            color = animado,
            maxLines = 1,
            style = TextStyle(fontSize = tamanoSp.sp, fontWeight = FontWeight.Bold),
            modifier = Modifier.graphicsLayer {
                scaleX = pulso.value
                scaleY = pulso.value
            },
        )
        if (delta != 0 && subida.value < 1f) {
            val t = subida.value
            Text(
                (if (delta > 0) "+" else "") + delta,
                color = if (delta > 0) Neo.Valido else Neo.Peligro,
                maxLines = 1,
                softWrap = false,
                style = TextStyle(
                    fontSize = (tamanoSp * 0.62f).sp,
                    fontWeight = FontWeight.Bold,
                ),
                modifier = Modifier.graphicsLayer {
                    // Sube y se va, y se va **al final**: mientras sube se lee
                    // entero.  Con un desvanecido lineal desde el primer
                    // fotograma, a la mitad del recorrido ya no hay nada que
                    // mirar.
                    translationY = -(22.dp.toPx() * t)
                    alpha = if (t < 0.6f) 1f else 1f - (t - 0.6f) / 0.4f
                },
            )
        }
    }
}

/**
 * UNA ZONA: cuantas cartas hay y, si se puede, la puerta para verlas.
 *
 * Se pinta como una pastilla con marco desde el 11-09-2026, y no es estetica:
 * un numero suelto en una esquina no parece un boton, y esto **es** un boton -
 * es la unica forma de ver el cementerio y el exilio.  El area de toque llega a
 * 26 dp de alto por lo de siempre: por debajo se falla uno de cada tres.
 */
@Composable
private fun VisorDeZona(
    z: ZonaAbierta,
    onTocarCarta: (Int) -> Unit,
    onCerrar: () -> Unit,
    onVerZona: (Int) -> Unit = {},
) {
    val corta = LocalPantallaCorta.current
    // EN VERTICAL, VARIAS POR FILA (decision 746; Discord, 28-11-2026, con
    // video: *"too few cards can be shown at once; if there are dozens of
    // cards in the graveyard, it looks painful"*).  Con casillas de 144 dp en
    // un movil de pie salia UNA carta por fila.  Ahora 3 o 4: se leen peor,
    // pero se ve la zona entera, y un toque la amplia (mantener, si se puede
    // elegir).  El panel ademas usa todo el ancho.
    val estrecha = LocalPantallaEstrecha.current
    val noHacerNada: () -> Unit = {}

    // LANZAR DESDE EL VISOR LO CIERRA.
    //
    // El visor tapa la mesa entera, y despues de lanzar un Gravecrawler lo que
    // hace falta ver es la mesa, no un cementerio que ya no tiene nada.  Sin
    // esto el jugador se quedaba mirando "Aqui no hay nada" con el hechizo ya
    // en la pila detras.
    //
    // Solo cuando lo abrio el JUGADOR: la del motor la cierra el motor, que es
    // el unico que sabe si su pregunta esta contestada - un `openZones` puede
    // pedir dos cartas seguidas.
    val cerrarAlJugar: (Int) -> Unit = { id -> onTocarCarta(id); onCerrar() }
    val tocar: (Int) -> Unit = if (z.delMotor) onTocarCarta else cerrarAlJugar

    BackHandler(enabled = Zoom.carta == null, onBack = onCerrar)

    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = if (z.delMotor) 0.86f else 0.62f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                // Con un hilo del motor esperando detras, tocar fuera no
                // esquiva la pregunta - el boton "Cerrar" de la cabecera
                // sigue ahi para el caso raro de una zona sin pareja de
                // cierre (ver AndroidMatchUI.cerrarZonaDelMotor).
                onClick = if (z.delMotor) noHacerNada else onCerrar,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .padding(if (corta || estrecha) 12.dp else 24.dp)
                .fillMaxWidth(if (z.delMotor || estrecha) 1f else .90f)
                .clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel)
                .border(
                    1.dp,
                    (if (z.puedesElegir) Neo.Valido else Neo.Acento).copy(alpha = 0.55f),
                    RoundedCornerShape(14.dp),
                )
                // Se traga los toques: tocar DENTRO del panel no puede
                // cerrarlo, o mirar una carta lo cerraria.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(if (corta || estrecha) 12.dp else 18.dp),
        ) {
            Column(Modifier.fillMaxWidth()) {

                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            z.titulo ?: tr("{0} de {1}", nombreDeZona(z.zona), z.jugador),
                            color = Neo.Texto,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            (if (z.cartas.size == 1) tr("1 carta") else tr("{0} cartas", z.cartas.size)) +
                                "  -  " + (
                                    when {
                                        z.zona == "Hand" && !z.manoAjena -> tr("toca para jugar o elegir; mant\u00e9n para ampliar")
                                        z.delMotor -> tr("toca la que quieras elegir")
                                        // El caso Gravecrawler: no hay nadie
                                        // esperando, pero AHI dentro tienes algo
                                        // que puedes lanzar.  Decirlo es la
                                        // mitad de que sirva de algo.
                                        z.puedesElegir -> tr("las verdes se pueden jugar desde aqu\u00ed")
                                        else -> tr("toca una para verla entera")
                                    }
                                ),
                            color = if (z.puedesElegir) Neo.Valido else Neo.TextoSuave,
                            style = TextStyle(fontSize = 11.sp),
                        )
                    }
                    BotonPlano(tr("Cerrar"), onPulsar = onCerrar)
                }

                // UNA PESTANYA POR ZONA ABIERTA (decision 151).  Con The Scarab
                // God el motor abre los cementerios de todos, y sin esto solo se
                // veia el tuyo: el objetivo del rival no tenia por donde tocarse.
                if (z.pestanyas.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        z.pestanyas.forEachIndexed { i, p -> PestanyaDelVisor(p) { onVerZona(i) } }
                    }
                }

                Spacer(Modifier.height(10.dp))

                // La funda del rival, para las cartas de su mano que no conoces
                // (decision 933).  Fuera del hilo de interfaz, como en MontonesDeMesa.
                val funda by androidx.compose.runtime.produceState<Personalizacion.Opcion?>(null, z.manoAjena, z.funda, z.fundaId) {
                    value = if (!z.manoAjena) null else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        z.fundaId?.let { Personalizacion.opcionDe(Personalizacion.Tipo.FUNDA, it) }
                            ?: Personalizacion.fundaDeRival(z.funda)
                    }
                }

                if (z.cartas.isEmpty()) {
                    Text(
                        tr("Aqu\u00ed no hay nada."),
                        color = Neo.TextoSuave,
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                } else {
                    // weight(1f, fill = false): el panel mide lo que mida su
                    // contenido hasta llenar la pantalla, y entonces la rejilla
                    // se desplaza.  Es la misma leccion que el dialogo de
                    // repartir - sin esto el pie se sale y se lo come el
                    // recorte (ver las trampas conocidas).
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(if (estrecha) 80.dp else if (corta) 112.dp else 144.dp),
                        modifier = Modifier.weight(1f, fill = false).fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(z.cartas, key = { it.id }) { c ->
                            val responde = c.seleccionable || c.jugable
                            if (z.manoAjena && c.bocaAbajo && !responde) {
                                DorsoConFunda(funda, RoundedCornerShape(10.dp),
                                    Modifier.fillMaxWidth().aspectRatio(5f / 7f))
                            } else if (if (z.manoAjena) responde else z.puedesElegir || z.zona == "Hand") {
                                // El mismo verbo universal que el resto de la
                                // mesa (tocarCarta = selectCard): quien decide
                                // si vale es el motor, no nosotros (seccion 8).
                                // No arrastrable - en un visor no hay donde
                                // soltar nada.
                                CartaDeZonaElegible(c, tocar, z.cartas, z.zona)
                            } else {
                                // Aqui un toque corto AMPLIA: en una zona de
                                // solo mirar no hay nada que elegir ni que
                                // arrastrar.
                                Box(Modifier.fillMaxWidth()) {
                                    CardFace(
                                        c.carta,
                                        Modifier
                                            .fillMaxWidth()
                                            .clickable { ampliarEnZona(c, z.cartas) },
                                        destacada = c.comandante,
                                    )
                                    ContadoresEnZona(c, z.zona)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PestanyaDelVisor(p: PestanyaDeZona, onPulsar: () -> Unit) {
    val color = when {
        p.abierta -> Neo.Acento
        p.conElegibles -> Neo.Valido
        else -> Neo.Borde
    }
    Row(
        Modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (p.abierta) Neo.Acento.copy(alpha = 0.22f) else Neo.Mesa)
            .border(1.dp, color, RoundedCornerShape(10.dp))
            .clickable(onClick = onPulsar)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // El punto verde: aqui dentro hay algo que puedes elegir.
        if (p.conElegibles) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(Neo.Valido))
            Spacer(Modifier.width(6.dp))
        }
        Text(
            tr("{0} de {1}", nombreDeZona(p.zona), p.jugador) + " (" + p.cartas + ")",
            color = if (p.abierta) Neo.Texto else Neo.TextoSuave,
            style = TextStyle(fontSize = 13.sp),
            maxLines = 1,
        )
    }
}

@Composable
private fun CartaDeZonaElegible(
    c: CardOnTable,
    onTocarCarta: (Int) -> Unit,
    zona: List<CardOnTable>,
    nombreZona: String,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .gestosDeCarta(
                carta = c,
                arrastrable = false,
                onTocar = { onTocarCarta(c.id) },
                onZoom = { ampliarEnZona(c, zona) },
                onSoltar = {},
            )
            .clip(RoundedCornerShape(8.dp))
            .border(
                // Verde por DOS motivos, y los dos significan "esta va":
                // el motor la ha marcado como elegible (`seleccionable`), o se
                // puede lanzar desde aqui (`jugable` - Gravecrawler y compania).
                width = if (c.seleccionable || c.jugable) 3.dp else 1.dp,
                color = if (c.seleccionable || c.jugable) {
                    Neo.Valido
                } else {
                    Mana.tinta(c.carta.colores).copy(alpha = 0.45f)
                },
                shape = RoundedCornerShape(8.dp),
            )
            .padding(2.dp),
    ) {
        CardFace(c.carta, Modifier.fillMaxWidth(), destacada = c.comandante)
        ContadoresEnZona(c, nombreZona)
    }
}

/**
 * LOS CONTADORES DE UNA CARTA EXILIADA (decision 795): los de tiempo de
 * Suspender y los que ponga quien la exilio.  Arriba, como en la mesa, y solo
 * en el exilio: en las demas zonas ninguna carta los lleva.  Sin la lealtad
 * (`destacado`), que fuera de la mesa no cuenta nada.  No recogen el toque.
 */
@Composable
private fun ContadoresEnZona(c: CardOnTable, zona: String) {
    if (zona != "Exile") return
    val suyos = c.contadores.filterNot { it.destacado }
    if (suyos.isEmpty()) return
    androidx.compose.foundation.layout.FlowRow(
        Modifier.padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        suyos.forEach { PastillaDeContador(it, tam = 10.sp) }
    }
}

/**
 * El nombre de una zona del motor, en castellano.
 *
 * Por NOMBRE y no por el enum, igual que [Fase.deNombre] y por lo mismo: asi
 * este fichero no importa nada de Forge.  Y el `else` deja el nombre crudo a la
 * vista en vez de callarse.
 */
private fun nombreDeZona(zona: String): String = when (zona) {
    "Graveyard" -> tr("Cementerio")
    "Exile" -> tr("Exilio")
    "Hand" -> tr("Mano")
    "Library" -> tr("Biblioteca")
    "Command" -> tr("Zona de mando")
    "Sideboard" -> tr("Banquillo")
    "Battlefield" -> tr("Campo de batalla")
    else -> zona
}

// ---------------------------------------------------------------------------
// La zona de mando
// ---------------------------------------------------------------------------

/**
 * LA ZONA DE MANDO.  En Commander no es un adorno: es el formato.
 *
 * Faltaba, y se notaba jugando - *"no se ve al comandante, no hay zona de
 * mando"*.  La barra del jugador lo decia con una linea de texto, y de una
 * linea de texto **no se puede lanzar nada**.
 *
 * Ensenya dos cosas distintas y las dos hacen falta:
 *
 * 1. **Tus comandantes, esten donde esten.**  Si estan en el mando salen a
 *    plena luz y se pueden tocar para lanzarlos; si no, salen apagados y con
 *    un rotulo que dice donde han acabado (en juego, en el cementerio,
 *    exiliados).  "Donde esta mi comandante" es la pregunta que uno se hace
 *    cada turno en este formato, y no tenerla contestada obliga a buscarlo por
 *    la mesa.
 * 2. **Lo demas que haya en la zona**: emblemas y efectos sueltos.  Es estado
 *    de la partida que no se pinta en ningun otro sitio, o sea que sin esto es
 *    invisible.
 *
 * El sitio tampoco es casual: entre el jugador y su campo, separado por una
 * linea, que es donde esta en una mesa de verdad.
 */
/**
 * La pastilla "+N" de la zona de mando: lo que no cabe a la vista, y al
 * tocarla se abre la zona entera (decision 219).
 *
 * SE ILUMINA SI DENTRO HAY ALGO QUE USAR (decision 754, Discord 29-11-2026:
 * *"Don't want to forget that they are there"*).  En vertical solo queda a la
 * vista el comandante, y el dado planar o una reliquia que se active pasan
 * aqui: con el color de "jugable" la pastilla dice que dentro hay algo.
 */
@Composable
internal fun PastillaDeMando(ocultas: List<CardOnTable>, onVerTodo: () -> Unit, modifier: Modifier = Modifier) {
    val usable = ocultas.any { it.jugable || it.seleccionable }
    val color = if (usable) Ajustes.colorJugable() else Neo.Aviso
    Box(
        modifier
            .heightIn(min = 32.dp)
            .widthIn(min = 32.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(color.copy(alpha = if (usable) .30f else .18f))
            .border(if (usable) 2.dp else 1.dp, color.copy(alpha = if (usable) 1f else .7f), RoundedCornerShape(16.dp))
            .clickable(onClick = onVerTodo)
            .semantics { contentDescription = tr("Ver toda la zona de mando") }
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text("+${ocultas.size}", color = color, fontSize = 12.sp, fontWeight = FontWeight.Bold)
    }
}

/**
 * Una carta de la zona de mando.
 *
 * @see ArenaMesa  El apagado no es estetico: distingue "esta aqui y lo
 *   puedes lanzar" de "esta en otra parte", que son dos situaciones
 *   completamente distintas y hasta ahora se veian igual.
 */
@Composable
internal fun PiezaDeMando(c: CardOnTable, haciaArriba: Boolean, onTocarCarta: (Int) -> Unit) {
    val enLaZona = c.zona == "Command"
    val corta = LocalPantallaCorta.current

    Column(
        Modifier.fillMaxHeight(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(Modifier.weight(1f, fill = false)) {
            CardMini(
                // Sin el estado de combate: quien ataca es su carta del campo.
                // Con el, la copia del mando tambien "avanzaba" y se comia su
                // propio rotulo de EN JUEGO.
                c.copy(atacando = false, bloqueando = false),
                haciaArriba = haciaArriba,
                // Desde el mando NO se arrastra: se toca.  Arrastrar cuesta un
                // gesto entero y aqui no hay a donde llevarla - el motor ya
                // sabe que hacer con un comandante que se toca.
                arrastrable = false,
                onTocar = { onTocarCarta(c.id) },
                onSoltar = {},
                anotarPosicion = false,
                modifier = Modifier
                    // ⚠️ EL TOPE VA PRIMERO.  Con  fillMaxHeight()  delante, las
                    // restricciones llegan aqui con el minimo ya fijado al alto
                    // del padre y el  heightIn  no puede bajarlo: el comandante
                    // salia del alto entero de la franja y se comia el 17% del
                    // ancho de la mesa.
                    .heightIn(max = if (corta) 92.dp else 150.dp)
                    .fillMaxHeight()
                    .aspectRatio(5f / 7f)
                    // Apagado cuando NO esta en la zona.  No es estetica:
                    // distingue "esta aqui y lo puedes lanzar" de "esta en otra
                    // parte", que hasta ahora se veian igual.
                    .alpha(if (enLaZona) 1f else 0.42f),
            )

            // EL IMPUESTO, encima de la carta y solo cuando lo hay.
            //
            // Dos genericos por cada vez que se ha lanzado.  Es el numero que
            // decide si el comandante vuelve a la mesa o no, y de cabeza se
            // lleva mal a partir de la tercera vez.
            if (enLaZona && c.impuesto != 0) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(2.dp)
                        .clip(RoundedCornerShape(4.dp))
                        // En negativo es una rebaja (decision 859): azul.
                        .background(if (c.impuesto < 0) Neo.Acento else Neo.Aviso)
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Text(
                        if (c.impuesto > 0) "+" + c.impuesto else c.impuesto.toString(),
                        color = Neo.Mesa,
                        style = TextStyle(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        ),
                    )
                }
            }
        }

        // DONDE ESTA, cuando no esta aqui.  Es media respuesta a la pregunta
        // que uno se hace en Commander; la otra media es que se vea la carta.
        //
        // EN VERTICAL, LA ABREVIATURA (decision 803, Discord 17-12-2026: "the
        // command zone is shown as 'COMMAN'"): la del escritorio (CMD), que ya
        // esta en los once idiomas.  Y lo que no quepa - CEMENTERIO, BIBLIOTECA -
        // se encoge en vez de cortarse; el alto de linea es fijo para que la
        // carta no cambie de tamanyo segun donde este.
        TextoQueCabe(
            when {
                !enLaZona -> dondeEsta(c.zona)
                LocalPantallaEstrecha.current -> forge.neo.NeoText.get("zone.command")
                else -> tr("MANDO")
            },
            color = if (enLaZona) Neo.Aviso else Neo.TextoSuave,
            style = TextStyle(fontSize = 8.sp, fontWeight = FontWeight.Bold, lineHeight = 9.5.sp),
            minimo = 5.sp,
        )
    }
}

/**
 * El nombre del motor para una zona, en castellano y corto.
 *
 * Por NOMBRE y no por el enum, igual que [Fase.deNombre] y por lo mismo: asi
 * este fichero no importa nada de Forge.  Y el `else` no se calla - deja el
 * nombre crudo a la vista en vez de fingir que la carta no esta en ninguna
 * parte.
 */
private fun dondeEsta(zona: String): String = when (zona) {
    "Battlefield" -> tr("EN JUEGO")
    "Graveyard" -> tr("CEMENTERIO")
    "Exile" -> tr("EXILIO")
    "Hand" -> tr("MANO")
    "Library" -> tr("BIBLIOTECA")
    "Stack" -> tr("EN LA PILA")
    "" -> "?"
    else -> zona.uppercase()
}

// ---------------------------------------------------------------------------
// Las cartas del campo
// ---------------------------------------------------------------------------

/**
 * Lo que tiene que medir la pantalla para ver todas las mesas a la vez: dos
 * casillas de la cuadricula de al menos 320 dp (`ANCHO_MINIMO_DE_CASILLA`) y el
 * respiro.  Un movil de pie (~410 dp) no llega; uno tumbado y las tablets, si.
 */
internal const val ANCHO_PARA_TODAS_LAS_MESAS = 660

internal const val PROPORCION_BALDOSA = 1.13f

/**
 * La huella de una baldosa segun el ajuste.
 *
 * Con la carta entera vuelve a ser 5:7, que es la proporcion de una carta de
 * Magic de verdad (63x88 mm): encoger un cromo cambiandole ademas la forma
 * seria deformarlo.
 */
internal fun proporcionDeBaldosa(soloArte: Boolean): Float =
    if (soloArte) PROPORCION_BALDOSA else 5f / 7f

/**
 * Cuanto encoge una carta al girarla 90 grados, para que quepa en su hueco.
 *
 * El lado largo pasa a ser el corto, asi que el factor es **la proporcion mas
 * corta de las dos**: con la baldosa apaisada manda su ancho (1,13) y con el
 * cromo entero manda su alto (7/5).
 */
internal fun encogidoAlGirar(soloArte: Boolean): Float =
    if (soloArte) 1f / PROPORCION_BALDOSA else 5f / 7f

/**
 * UN HUECO DE LA MESA: una carta y lo que lleve enganchado.
 *
 * **Lo enganchado no ocupa hueco propio.**  Un equipo o un aura viaja con la
 * criatura a la que esta pegado, como en Arena y como en el escritorio
 * (`CardStackNode.setAttachments`).  Antes cada equipo tenia su propia baldosa
 * en la fila de permanentes, o sea que lo unico que se veia era que habia un
 * equipo por ahi suelto — no a QUIEN equipaba, que es la mitad de lo que
 * significa un equipo.  Reportado jugando: *"tenia dos o tres equipamientos
 * equipados a mi comandante y no lo veia en ningun lado"*.
 *
 * ⚠️ **Van DETRAS y asomando por ARRIBA, del tamanyo de una carta** (decision
 * 534, Discord 27-10-2026: *"Could Enchantments and Equips stack behind the
 * cards?"*, con una foto de tres cartas apiladas).  Antes eran miniaturas de
 * un tercio de ancho colgando por debajo, y el carril reservaba ese sitio a
 * TODAS sus cartas: las que no llevaban nada se estiraban hasta el fondo del
 * hueco, mas altas que una carta, y el recorte se les comia los lados (*"equipments
 * cause all other creatures (and the equipment itself) to crop"*).  Ahora cada
 * carta del carril mide lo mismo, este equipada o no, y lo enganchado es una
 * carta de verdad detras de su anfitriona que ensenya **su tira de nombre**,
 * como las tierras en cascada (decision 122) y como en Arena.  La fuerza y la
 * resistencia de la criatura siguen a la vista: lo enganchado queda debajo.
 */
@Composable
internal fun HuecoDeCarta(
    c: CardOnTable,
    cuantas: Int,
    haciaArriba: Boolean,
    arrastrable: Boolean,
    onTocar: (Int) -> Unit,
    onSoltar: (Int, Arrastre.Blanco?) -> Unit,
    modifier: Modifier = Modifier,
    /** Tira de nombre + arte, o el cromo entero.  Ver `Ajustes.MESA_SOLO_ARTE`. */
    soloArte: Boolean = true,
    /**
     * El carril esta solapado, o sea que **a esta carta le tapan el canto
     * derecho**.  La baldosa mueve ahi lo que hay que leer.
     */
    comprimida: Boolean = false,
    /** Cuanto del hueco se reserva ARRIBA para lo enganchado.  Ver el carril. */
    voladizo: Float = 0f,
    /** Las cartas de la pila, para abrirla tocando su "xN".  Ver [AbanicoDePila]. */
    idsDePila: List<Int> = emptyList(),
    /**
     * LO ENGANCHADO, A UN LADO (la fila de Forge, decision 551): cada carta
     * asoma [ASOMA_LATERAL] de su ancho por la izquierda y la criatura va a la
     * derecha, a su tamanyo.  El hueco ya viene mas ancho; nada encoge.
     */
    lateral: Boolean = false,
    /** Otra carta la tapa menos la tira de arriba (cascada de tierras).  Ver [TiraDeCascada]. */
    asomaLaTira: Boolean = false,
) {
    // EN HORIZONTAL CON LAS FILAS DE FORGE (decision 766c) una carta girada se
    // ve como en la mesa de siempre: gira ENCOGIENDO dentro de su hueco.  Sin
    // encoger, con "solo el arte" (baldosa apaisada) se salia de la fila.
    val giroDeMesa = LocalFilasForge.current
    if (lateral && (c.enganchadas.isNotEmpty() || (c.girada && !giroDeMesa))) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            val visibles = c.enganchadas.take(ASOMAN)
            // La carta a lo alto del hueco; girada, ocupa su alto de ancho (el
            // hueco ya viene asi de la fila) y gira sin encoger.
            val anchoCarta = maxHeight * proporcionDeBaldosa(soloArte)
            val asoma = anchoCarta * ASOMA_LATERAL
            // La mas lejana a la izquierda del todo, y cada una encima de la
            // anterior: se ve el canto de todas y la criatura entera.
            visibles.asReversed().forEachIndexed { orden, a ->
                Enganchada(
                    a, onTocar, soloArte, comprimida = true,
                    Modifier.align(Alignment.TopStart).offset(x = asoma * orden)
                        .width(anchoCarta).fillMaxHeight(),
                )
            }
            Box(
                Modifier.align(Alignment.TopEnd).width(if (c.girada && !giroDeMesa) maxHeight else anchoCarta).fillMaxHeight(),
                contentAlignment = Alignment.Center,
            ) {
                CardMini(
                    c, cuantas = cuantas, haciaArriba = haciaArriba, arrastrable = arrastrable,
                    onTocar = { onTocar(c.id) }, onSoltar = { onSoltar(c.id, it) }, soloArte = soloArte,
                    comprimida = comprimida,
                    idsDePila = idsDePila,
                    modifier = Modifier.width(anchoCarta).fillMaxHeight(),
                    encogerAlGirar = giroDeMesa,
                )
            }
            if (c.enganchadas.size > visibles.size) {
                MasEncima(c, c.enganchadas.size - visibles.size, Alignment.BottomStart, Modifier.align(Alignment.BottomStart))
            }
        }
        return
    }
    if (voladizo <= 0f) {
        CardMini(
            c,
            cuantas = cuantas,
            haciaArriba = haciaArriba,
            arrastrable = arrastrable,
            onTocar = { onTocar(c.id) },
            onSoltar = { donde -> onSoltar(c.id, donde) },
            soloArte = soloArte,
            comprimida = comprimida,
            modifier = modifier.fillMaxSize(),
            idsDePila = idsDePila,
            asomaLaTira = asomaLaTira,
        )
        return
    }
    // ⚠️ AUNQUE ESTA NO LLEVE NADA, mide lo que una carta y no el hueco entero:
    // el hueco es mas alto porque guarda sitio para lo enganchado de OTRA del
    // carril, y estirar la baldosa hasta el fondo es justo lo que recortaba los
    // lados de las criaturas de al lado de un equipo.
    BoxWithConstraints(modifier.fillMaxSize()) {
        val visibles = c.enganchadas.take(ASOMAN)
        if (visibles.isNotEmpty()) {
            // Cada una asoma lo mismo; la mas lejana arriba del todo.  Se
            // pintan de la mas lejana a la mas cercana para que se tapen como
            // un monton de verdad, y la anfitriona la ultima, encima de todas.
            val asoma = maxHeight * (voladizo / visibles.size)
            visibles.asReversed().forEachIndexed { orden, a ->
                val i = visibles.size - 1 - orden
                Enganchada(
                    a, onTocar, soloArte, comprimida,
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(1f - voladizo)
                        .offset(y = -asoma * (i + 1)),
                )
            }
            if (c.enganchadas.size > visibles.size) {
                MasEncima(c, c.enganchadas.size - visibles.size, Alignment.TopEnd, Modifier.align(Alignment.TopEnd))
            }
        }
        CardMini(
            c, cuantas = cuantas, haciaArriba = haciaArriba, arrastrable = arrastrable,
            onTocar = { onTocar(c.id) }, onSoltar = { onSoltar(c.id, it) }, soloArte = soloArte,
            comprimida = comprimida,
            idsDePila = idsDePila,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .fillMaxHeight(1f - voladizo),
        )
    }
}

/**
 * UN EQUIPO O UN AURA, detras de su anfitriona y asomando su tira de nombre.
 *
 * Es una baldosa como cualquier otra ([CardMini]): se TOCA - mover un equipo a
 * otra criatura es una jugada, no una lectura - y la pulsacion larga la amplia.
 * Lo unico que se le anyade es el numero de sus contadores **en la tira que
 * queda a la vista**: los de la baldosa van debajo del nombre, o sea tapados.
 */
@Composable
private fun Enganchada(
    a: CardOnTable,
    onTocar: (Int) -> Unit,
    soloArte: Boolean,
    comprimida: Boolean,
    modifier: Modifier = Modifier,
) {
    // Mientras vuela a su nueva criatura (decision 445), la de verdad no se ve.
    val enVuelo = a.id in EnganchesEnVuelo.ids
    // Lo EXILIADO por la carta, no enganchado a ella (decision 572): desvaido,
    // que no se tome por un aura.  Es informacion; la carta sigue en el exilio.
    val exiliada = a.zona == "Exile"
    Box(modifier.graphicsLayer { alpha = if (enVuelo) 0f else if (exiliada) .55f else 1f }) {
        // Sus contadores, aqui no: la baldosa los pone en lo alto y taparian
        // el nombre, que es lo unico que asoma.  Van en la pastilla de abajo.
        CardMini(
            a.copy(contadores = emptyList()), haciaArriba = false, arrastrable = false,
            onTocar = { onTocar(a.id) }, onSoltar = {},
            soloArte = soloArte, comprimida = comprimida,
            modifier = Modifier.fillMaxSize(),
        )
        // LOS CONTADORES, tambien aqui.
        //
        // Un equipo enganchado no es solo un adorno: la Umezawa's Jitte **es
        // sus contadores de carga**, y sin ellos no se puede decidir si atacar
        // (reportado jugando, 12-09-2026).  Solo el NUMERO y solo el mayor, y
        // en el canto que no tapa la vecina del carril.
        numeroDeContador(a.contadores)?.let { n ->
            Box(
                Modifier
                    .align(if (comprimida) Alignment.TopStart else Alignment.TopEnd)
                    .padding(1.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Neo.Mesa.copy(alpha = 0.85f))
                    .padding(horizontal = 3.dp),
            ) {
                Text(
                    n,
                    color = Neo.Aviso,
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    ),
                )
            }
        }
    }
}

/**
 * El numero del contador mas numeroso, para pintarlo donde no cabe la palabra.
 *
 * El motor manda el contador como texto ya montado ("CARGA 6", "+1/+1 x2"...),
 * asi que el numero se saca de ahi en vez de pedir un campo que no existe. Si
 * no hay ninguno se devuelve null y no se pinta nada: una pastilla vacia sobre
 * una carta de 20 dp es ruido.
 */
private fun numeroDeContador(contadores: List<Contador>): String? {
    var mejor: Int = -1
    for (c in contadores) {
        val n = Regex("\\d+").findAll(c.texto).mapNotNull { it.value.toIntOrNull() }.maxOrNull()
        if (n != null && n > mejor) mejor = n
    }
    if (mejor >= 0) return mejor.toString()
    // Hay contadores pero ninguno trae numero: al menos se dice que hay algo.
    return if (contadores.isEmpty()) null else "*"
}

/**
 * UNA CARTA EN LA MESA.
 *
 * No es [CardFace]: a este tamanyo - hay que meter doce en una fila - las
 * cuatro franjas de una carta no se leen, y pintarlas seria gastar fotogramas
 * en algo ilegible.  Lo que SI se lee y lo que hay que ver de una criatura
 * mientras juegas es: **quien es, cuanto pega, si esta girada y si esta
 * atacando.**  Eso es lo que se dibuja, y nada mas.
 *
 * Cuando se pueda tocar una carta (paso 6), el detalle grande sera [CardFace] a
 * pantalla completa.  Esta version pequenya no tiene por que crecer.
 */
@Composable
internal fun CardMini(
    c: CardOnTable,
    haciaArriba: Boolean,
    arrastrable: Boolean,
    onTocar: () -> Unit,
    onSoltar: (Arrastre.Blanco?) -> Unit,
    modifier: Modifier = Modifier,
    /** Cuantas cartas identicas hay debajo de esta.  1 = una carta sola. */
    cuantas: Int = 1,
    /** Tira de nombre + arte (lo normal) o el cromo entero encogido. */
    soloArte: Boolean = true,
    /**
     * LE TAPAN EL CANTO DERECHO, porque su carril va solapado.
     *
     * Cambia una sola cosa y es la que hace que el solape sea posible: **la
     * fuerza se va al canto izquierdo**, que es el que queda a la vista.  Sin
     * esto, una fila de ocho criaturas solapadas ensenya exactamente una P/R -
     * la de la ultima -, o sea que el solape dejaria de ser una forma de ver
     * mas para pasar a ser una forma de ver menos.
     */
    comprimida: Boolean = false,
    /**
     * Si esta baldosa escucha el dedo por su cuenta.
     *
     * La MANO lo apaga: alli el gesto es de la mano entera (ver
     * [ManoEnAbanico]), porque deslizar de una carta a otra sin soltar no se
     * puede hacer con un detector por carta - el primero que coge el dedo se lo
     * queda y el vecino no se entera de que existe.
     */
    gestos: Boolean = true,
    /**
     * SI ANOTA DONDE ESTA, para que le salgan las flechas de combate.
     *
     * La zona de mando lo apaga: ensenya a tu comandante **este donde este**, y
     * si esta en juego hay dos baldosas con el mismo id.  Las dos anotaban y
     * ganaba la ultima en pintarse - la del mando -, asi que la flecha de
     * ataque de Sephiroth salia de la esquina de la zona de mando y no de su
     * carta en el campo.  Reportado con captura el 24-09-2026.
     */
    anotarPosicion: Boolean = true,
    /** Ver [AbanicoDePila]: tocar el "xN" abre la pila. */
    idsDePila: List<Int> = emptyList(),
    /**
     * Si encoge al girarse para caber en su hueco.  La fila de Forge (decision
     * 550) le da a la girada un hueco de su alto de ancho, como Forge, y ahi
     * gira entera.
     */
    encogerAlGirar: Boolean = true,
    /**
     * Encoge al girarse segun SU tamanyo de verdad y no segun el de una baldosa
     * de la mesa: para el [PanelDeTierras], donde la carta ocupa el ancho de su
     * columna y girada se salia de la fila (decision 876).
     */
    encogerASuMedida: Boolean = false,
    /** Con la carta entera, y otra encima que solo le deja la tira de arriba.  Ver [TiraDeCascada]. */
    asomaLaTira: Boolean = false,
) {
    // Las de su campo, para pasar de una a otra ampliada (decision 315).
    val serieDeMesa = LocalSerieDeMesa.current
    // Girada: se rota y se encoge.  El encogido es obligatorio y no estetico -
    // al rotar 90 grados el lado largo pasa a ser el corto y se comeria a la de
    // al lado.
    //
    // ⚠️ **El factor sale de la proporcion, no de un numero a mano.**  Estuvo
    // clavado en 0,72, que es lo que necesitaba una carta 5:7 (su lado largo es
    // 1,4 veces el corto).  Al pasar la baldosa a apaisada (1,13) ese 0,72
    // encogia casi un 30% de mas: las tierras giradas quedaban como una tira
    // vertical con el arte aplastado, y se veia en cuanto habia cuatro tapadas.
    // ⚠️ TAMBIEN EN LA CASCADA DE TIERRAS.  La decision 122 las dejaba sin
    // girar - apagadas y con un simbolo delante - para que siguiera asomando el
    // nombre, y no gusto: *"no me gusta que no se gire, mejor que se giren"*.
    // Una tierra girada se reconoce de un vistazo; un simbolo hay que leerlo.
    val rotar = c.girada
    val giro by animateFloatAsState(
        targetValue = if (rotar) 90f else 0f,
        animationSpec = tween(200),
        label = "girar",
    )
    // El atacante actual del bloqueo (decision 728) ademas crece un poco, como
    // en el escritorio: el borde solo se confunde con los demas bordes.
    val encogeEnMesa by animateFloatAsState(
        targetValue = (if (rotar && encogerAlGirar && !encogerASuMedida) encogidoAlGirar(soloArte) else 1f) *
            (if (c.atacanteActual) 1.06f else 1f),
        animationSpec = tween(200),
        label = "encoger",
    )
    // Las atacantes se adelantan HACIA EL RIVAL.  Es la senyal mas barata que
    // hay de "esto va a por ti", y se lee antes que cualquier borde de color.
    //
    // La direccion depende de en que mitad de la mesa este el jugador, y no es
    // un detalle: con todas avanzando hacia arriba, las del de arriba se
    // metian en su propia barra y parecia que retrocedian.
    //
    // ⚠️ **Es una FRACCION del alto de la carta, no un numero de pixeles.**
    // Estuvo clavado en 8, y `translationY` va en pixeles: en un movil a x2,75
    // eso son 3 dp de avance sobre una carta de 80 - o sea nada, y el avance
    // que la seccion 14 del encargo pide "que se note" no se notaba.  Un 16%
    // del alto se ve en cualquier pantalla y a cualquier tamanyo de carta.
    val avance by animateFloatAsState(
        targetValue = if (c.atacando) (if (haciaArriba) 0.16f else -0.16f) else 0f,
        animationSpec = tween(200),
        label = "avanzar",
    )
    // EL GOLPE DEL COMBATE (decision 418): al hacer dano se lanza hacia lo
    // que golpea y vuelve.  Solo existe mientras dura.
    // Cada carta, solo la suya: leida a pelo, un golpe volvia a componer TODAS las de la mesa.
    val golpeDeCombate = remember(c.id) { androidx.compose.runtime.derivedStateOf { Golpes.pendientes[c.id] } }.value
    val posicionesGolpe = LocalPosicionesDeMesa.current
    // Donde esta la baldosa SIN adelantarse ni golpear (decision 578): se apunta
    // antes del `graphicsLayer`, asi que no lo mueve su propio avance.
    var sitioBase by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    val empuje = remember { Animatable(0f) }
    var haciaGolpe by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    LaunchedEffect(golpeDeCombate?.first) {
        // ⚠️ SIEMPRE VUELVE A SU SITIO (decision 439; Discord, 19-10-2026: *"the
        // cards just clip into each other or stay on a weird position"* tras un
        // bloqueo).  Un segundo golpe de la misma carta (dañar dos veces: doble
        // ataque, primer golpe) cancelaba este a medio camino, y si el nuevo no
        // podia animar (sin posicion, o sin distancia) el empuje se quedaba en
        // 0,6: la carta, desplazada para siempre.  Ahora cualquier salida
        // —acabar, no poder o ser cancelado— la deja en 0.
        try {
            val g = golpeDeCombate ?: return@LaunchedEffect
            val desde = posicionesGolpe?.enRaiz(ClaveDeMesa.Carta(c.id))
            val hasta = posicionesGolpe?.enRaiz(g.second)
            if (desde != null && hasta != null) {
                val v = hasta.center - desde.center
                val d = v.getDistance()
                if (d > 1f) {
                    haciaGolpe = v / d * minOf(d * 0.35f, desde.height * 0.45f)
                    empuje.snapTo(0f)
                    empuje.animateTo(1f, tween(110, easing = androidx.compose.animation.core.FastOutLinearInEasing))
                    empuje.animateTo(0f, tween(220, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
                }
            }
        } finally {
            Golpes.acabar(c.id, golpeDeCombate)
            if (empuje.value != 0f) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { empuje.snapTo(0f) }
            }
        }
    }
    // LO QUE NO SE PUEDE ELEGIR SE APAGA.
    //
    // Mientras el motor espera que senyales algo, la mesa entera dice cuales
    // valen: las validas se quedan a plena luz con su borde verde y el resto se
    // atenua.  Es la seccion 15 del encargo, y contesta a un caso muy concreto
    // de jugar - "elige una criatura" con veinte permanentes en la mesa -,
    // donde antes habia que ir tocando a ver cual respondia.
    //
    // No apaga NUNCA lo que esta en combate: en mitad de una eleccion sigue
    // haciendo falta ver quien ataca a quien para decidir.
    val apagada = LocalApuntando.current && !c.seleccionable && !c.atacando && !c.bloqueando
    val luz by animateFloatAsState(if (apagada) 0.42f else 1f, tween(180), label = "apuntar")

    // EL ORDEN DE ESTE  when  ES LA PRIORIDAD DE LO QUE HAY QUE VER.
    //
    // Lo seleccionable va primero y no es discutible: significa "el motor no
    // sigue hasta que elijas una de estas".  Si una atacante que ademas es
    // elegible se pintara de rojo, el jugador se quedaria mirando una mesa en
    // la que nada dice que se espera de el.
    val esObjetivo = c.id in LocalObjetivosDePila.current.cartas
    val borde = when {
        // Lo que hay debajo del dedo mientras arrastras manda sobre todo lo
        // demas: es lo unico que contesta a "si suelto aqui, a que le doy".
        Arrastre.esBlanco(c.id) -> Neo.Aviso
        // YA ELEGIDA manda sobre "se puede elegir", y en ese orden: cuando el
        // motor pide tres criaturas, lo que hay que distinguir de un vistazo no
        // es cuales valen - valen muchas - sino **cuales llevas ya**.
        c.elegida -> Neo.Elegida
        // El atacante al que le estas poniendo bloqueadores (decision 728).
        // BLANCO desde la decision 732, no ambar: el ambar y el dorado de la
        // flecha de bloqueo eran casi el mismo color, y con dos atacantes uno
        // encima del otro "brilla esta y la flecha va a la otra" se leia como
        // un bloqueo mal dibujado.  El blanco no lo usa ningun otro estado.
        // Antes que lo seleccionable: es justo lo que hay que distinguir.
        c.atacanteActual -> Neo.Texto
        // Y cada pareja del bloqueo (atacante bloqueada y sus bloqueadoras),
        // del color de su flecha (decision 732): la flecha y sus dos puntas se
        // leen como una sola cosa.
        c.emparejada -> Ajustes.colorFlecha(false)
        c.seleccionable -> Neo.Valido
        // Objetivo de lo de arriba de la pila (decision 443): el violeta de sus
        // flechas.  Despues de lo que el motor te pide elegir, que manda.
        esObjetivo -> COLOR_OBJETIVO
        // Y lo desplazado de fase, en gris apagado: no puede atacar, no puede
        // bloquear y no se puede senyalar, asi que ningun marco de accion vale.
        c.fueraDeFase -> Neo.TextoSuave
        c.atacando -> Neo.Peligro
        c.bloqueando -> Neo.Acento
        // EL COMANDANTE QUE PUEDES LANZAR (decision 744; Discord, 28-11-2026:
        // *"I often forget to even cast my commander"*): en la zona de mando
        // gana el color de lo jugable, como en la mano.  Antes el naranja de
        // comandante lo tapaba siempre.  En el campo se queda el naranja: ahi
        // es lo que lo distingue.
        c.jugable && c.zona == "Command" -> Ajustes.colorJugable()
        c.comandante -> Neo.Aviso
        // Lo que giraria "Auto" para la carta bajo tu dedo (decision 570): el
        // ambar del plan de pago del escritorio.
        c.porPagar -> Neo.Aviso
        // El color de lo jugable es un ajuste (decision 512): el azul se perdia
        // en las cartas azules.
        c.jugable -> Ajustes.colorJugable()
        else -> Mana.tinta(c.carta.colores).copy(alpha = 0.45f)
    }
    // LO QUE EL MOTOR ESTA ESPERANDO, LATIENDO.
    //
    // El borde verde ya decia "elige una de estas", pero es un borde quieto en
    // una mesa llena de bordes, y lo que significa no es un estado mas: es
    // **la partida detenida hasta que toques una**.  Un latido lento lo dice
    // desde el otro lado de la pantalla sin leer nada.
    //
    // Y solo existe mientras hay algo que elegir: fuera de una eleccion no se
    // anima ni un pixel, que es la regla de bateria de la seccion 7.1.
    //
    // 900 ms de ida y vuelta, y **eso no contradice la banda de 150-250**: esa
    // es para transiciones - algo que pasa de un estado a otro -, y esto es una
    // respiracion.  A 200 ms seria un parpadeo, o sea ruido.
    // Se lee al PINTAR y no aqui (decision 856): aqui volvia a componer la carta en cada fotograma.
    val latido = if (c.seleccionable && !c.elegida) {
        val reloj = rememberInfiniteTransition(label = "elegible")
        reloj.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "latido",
        )
    } else {
        null
    }
    val grosor = when {
        Arrastre.esBlanco(c.id) -> 3.dp
        c.elegida -> 3.5.dp
        c.atacanteActual -> 4.dp
        c.emparejada -> 3.5.dp
        c.seleccionable -> 3.dp
        esObjetivo -> 3.dp
        c.porPagar -> 3.dp
        c.jugable && c.zona == "Command" -> 3.dp
        c.jugable -> 2.5.dp
        c.atacando || c.bloqueando || c.comandante -> 2.dp
        else -> 1.dp
    }

    // La foto, si ya esta bajada.  Una carta boca abajo no tiene clave, asi que
    // no hay riesgo de ensenyar lo que no se puede ver.
    //
    // ⚠️ EN SOLO ARTE, "TIENE FOTO" ES LO QUE SE PINTA (decision 784).  Esta
    // baldosa pinta el RECORTE y decidia por el ESCANEO: cuando la cache
    // soltaba el escaneo y el recorte seguia, la carta salia con su arte Y el
    // nombre grande en medio, y el arte cambiaba de encuadre (sin la tira de
    // arriba).  Con la mesa llena eso era un parpadeo en cada repintado.  Y el
    // escaneo ni se lee mientras haya recorte: ver [arteDeMesa].
    val pintura = if (soloArte) arteDeMesa(c.carta.imageKey) else null
    val arte = if (soloArte) null else arteDe(c.carta.imageKey)
    val conFoto = if (soloArte) pintura != null else arte != null

    // El destello del golpe.  Se dispara solo cuando el danyo SUBE: el motor lo
    // pone a cero al final del turno, y un destello al curarse seria mentir.
    val golpe = remember { Animatable(0f) }
    var danoAnterior by remember { mutableIntStateOf(c.dano) }
    LaunchedEffect(c.dano) {
        // Como el golpe de combate: cancelado a medias (llega otro dano antes de
        // acabar) no puede quedarse en rojo (decision 439).
        try {
            if (c.dano > danoAnterior) {
                golpe.snapTo(1f)
                golpe.animateTo(0f, tween(420))
            }
            danoAnterior = c.dano
        } finally {
            if (golpe.value != 0f && c.dano <= danoAnterior) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.NonCancellable) { golpe.snapTo(0f) }
            }
        }
    }

    // LA PILA SE VE COMO UNA PILA, no solo como un numero.
    //
    // El `x10` dice cuantas hay pero hay que LEERLO; los bordes asomando por
    // detras dicen "aqui hay varias" sin leer nada, que es lo que hace Arena y
    // lo que hace una pila de cartas de verdad encima de la mesa.  El numero se
    // queda: con diez Pantanos, "varias" no basta.
    //
    // El hueco se **reserva** (el relleno de abajo) en vez de dibujar fuera de
    // la baldosa: las filas de la mesa se desplazan y recortan, asi que lo que
    // se pinte fuera se lo come la primera o la ultima de la fila - un fallo
    // que ademas solo se veria en los extremos, que es la peor forma de
    // encontrarlo.
    val sombras = (cuantas - 1).coerceAtMost(2)
    val hueco = if (sombras > 0) (2 * sombras).dp else 0.dp

    // Mientras su copia vuela a la mesa (decision 526), la de verdad no se ve.
    // Se mira en su capa y no aqui: aqui, cada vuelo volvia a componer todas las cartas.
    // Y la que se va (decision 844), lo mismo.
    Box(
        modifier
            .graphicsLayer {
                if (anotarPosicion) {
                    if (c.id in EntradasEnVuelo.ids) alpha = 0f
                    if (c.zona == "Battlefield") Fantasmas.enSuFila[c.id]?.vestir(this)
                }
            }
            // LA PULSACION LARGA AMPLIA LA CARTA.  Es el click derecho del
            // escritorio (seccion 7.3) y de momento el UNICO gesto de la mesa:
            // el toque corto todavia no hace nada porque jugar es el paso 6, y
            // un toque que a veces juega y a veces no seria peor que ninguno.
            //
            // Una carta boca abajo no se amplia - Zoom.mostrar lo filtra por el
            // nombre vacio - y eso es correcto: no sabemos que es.
            // Toque corto = selectCard, que es el verbo universal del motor:
            // lanzar, activar, apuntar, sacrificar, atacar.  Aqui no se decide
            // QUE significa - eso lo decide el input activo del motor (seccion
            // 8: no inventar reglas).  Arrastrar y quedarse quieto van en el
            // mismo detector porque son el mismo dedo: ver [gestosDeCarta].
            // AMPLIAR UNA CARTA DE LA MESA ENSENYA TAMBIEN LO QUE LLEVA
            // ENCIMA y como esta ahora mismo.  Es lo que faltaba: sin esto, la
            // unica forma de saber que hace el equipo que lleva pegado era
            // ampliar el cromo de debajo, uno por uno - y en la version de PC
            // eso sale en el panel de detalle sin hacer nada.
            .then(
                if (!gestos) Modifier else Modifier.gestosDeCarta(
                    carta = c,
                    arrastrable = arrastrable,
                    onTocar = onTocar,
                    onZoom = { ampliarDeMesa(c, serieDeMesa) },
                    onSoltar = onSoltar,
                )
            )
            .onGloballyPositioned { coords ->
                if (coords.isAttached) {
                    val a = coords.localToRoot(Offset.Zero)
                    val r = androidx.compose.ui.geometry.Rect(
                        a.x, a.y, a.x + coords.size.width, a.y + coords.size.height,
                    )
                    if (sitioBase != r) sitioBase = r
                }
            }
            .graphicsLayer {
                rotationZ = giro
                // En el panel de tierras: a medio girar, a medio encoger, para caber siempre.
                val encoge = if (!encogerASuMedida || size.width <= size.height) encogeEnMesa
                else encogeEnMesa * (1f - (1f - size.height / size.width) * kotlin.math.abs(giro) / 90f)
                scaleX = encoge
                scaleY = encoge
                // EL AVANCE NO PISA LA LINEA DEL CENTRO (decision 578; Discord,
                // 29-10-2026, una captura con las atacantes del rival encima de
                // «Declare attackers»).  El 16% del alto, como mucho hasta 3 dp
                // antes de la linea: con la mesa justa de alto el hueco era menor.
                // La caja que se VE cuenta el giro (las atacantes suelen ir
                // giradas) y el encoger; y la cuenta se hace en la raiz, que con la
                // mesa acercada no mide lo mismo que la baldosa.
                var dy = avance * size.height
                val linea = posicionesGolpe?.lineaDeCombate
                val base = sitioBase
                if (dy != 0f && linea != null && base != null && size.width > 0f) {
                    val k = base.width / size.width
                    val rad = Math.toRadians(giro.toDouble())
                    val medio = 0.5f * encoge * (kotlin.math.abs(size.width * kotlin.math.sin(rad)) +
                        kotlin.math.abs(size.height * kotlin.math.cos(rad))).toFloat() * k
                    val margen = 3.dp.toPx() * k
                    val centro = base.center.y
                    dy = if (dy > 0f) {
                        dy.coerceAtMost(((linea.top - margen - (centro + medio)) / k).coerceAtLeast(0f))
                    } else {
                        dy.coerceAtLeast(-((centro - medio - (linea.bottom + margen)) / k).coerceAtLeast(0f))
                    }
                }
                translationY = dy + haciaGolpe.y * empuje.value
                translationX = haciaGolpe.x * empuje.value
                // LA ENFERMEDAD DE INVOCACION ya no apaga la carta (decision
                // 781): la apagaba al 0.72, como el escritorio, y en Discord
                // se quejaron de que apenas se notaba y de que la carta se leia
                // peor.  Ahora la dice un reloj abajo a la izquierda
                // (`RelojDeMareo`), igual que en el PC.
                alpha = luz * when {
                    // Desplazada de fase: **es como si no existiera**.
                    c.fueraDeFase -> 0.38f
                    else -> 1f
                }
            }
            // DESPUES del `graphicsLayer` y no antes: lo que hay que apuntar es
            // donde se VE la carta, y ahi dentro estan el giro de las giradas y
            // el adelantarse de las atacantes.  Anotado antes, la flecha de un
            // ataque saldria del sitio que la criatura acaba de dejar.
            // La que acaba de volver a la mano no anota la suya mientras la vieja se va de la mesa (decision 844).
            .then(
                if (anotarPosicion && (c.zona == "Battlefield" || !Fantasmas.seVeAun(c.id))) Modifier.anotaPosicion(ClaveDeMesa.Carta(c.id))
                else Modifier
            )
            // LOS BORDES DE LAS QUE HAY DEBAJO.  Detras del `graphicsLayer` a
            // proposito: asi giran y se apagan con la baldosa, y una pila de
            // tierras giradas sigue pareciendo una pila.
            .drawBehind {
                if (sombras <= 0) return@drawBehind
                val radio = CornerRadius(6.dp.toPx())
                // De la mas lejana a la mas cercana: cada una asoma un poco mas
                // abajo y es un poco mas estrecha, que es como se ve una pila
                // apoyada en la mesa.  La mitad de arriba queda escondida
                // detras de la baldosa y no hace falta calcularla bien.
                for (i in sombras downTo 1) {
                    val dx = (3 * i).dp.toPx()
                    val arriba = size.height * 0.45f
                    val abajo = size.height - hueco.toPx() + (2 * i).dp.toPx()
                    val caja = Size(size.width - 2 * dx, abajo - arriba)
                    drawRoundRect(Neo.Mesa, Offset(dx, arriba), caja, radio)
                    drawRoundRect(
                        borde.copy(alpha = 0.5f),
                        Offset(dx, arriba),
                        caja,
                        radio,
                        style = Stroke(width = 1.dp.toPx()),
                    )
                }
            }
            // El hueco de esos bordes se RESERVA en vez de pintarse fuera de la
            // baldosa: las filas de la mesa se desplazan y recortan, asi que lo
            // que se pinte fuera se lo comeria la primera o la ultima de la
            // fila - un fallo que solo se veria en los extremos, que es la peor
            // forma de encontrarlo.
            .padding(bottom = hueco)
            .clip(RoundedCornerShape(6.dp))
            .drawBehind {
                // El degradado de la identidad solo mientras no haya foto: con
                // la carta puesta encima no se veria, y calcularlo por
                // fotograma para nada es tiempo de GPU tirado.
                if (!conFoto) {
                    drawRect(brush = Mana.degradado(c.carta.colores, size.width, size.height, 0.45f))
                }
            }
            .then(
                // UNA TIERRA QUE ENTRARIA GIRADA (decision 707): el borde de
                // jugable, DISCONTINUO.  Por la forma y no por otro color: el
                // de jugable lo elige el jugador y el ambar ya es de "Auto".
                if (c.entraGirada && borde == Ajustes.colorJugable()) {
                    Modifier.drawWithContent {
                        drawContent()
                        val g = grosor.toPx()
                        drawRoundRect(
                            color = borde,
                            topLeft = Offset(g / 2f, g / 2f),
                            size = androidx.compose.ui.geometry.Size(size.width - g, size.height - g),
                            cornerRadius = CornerRadius(6.dp.toPx()),
                            style = androidx.compose.ui.graphics.drawscope.Stroke(
                                width = g,
                                pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(
                                    floatArrayOf(9.dp.toPx(), 6.dp.toPx()),
                                ),
                            ),
                        )
                    }
                } else if (latido != null) {
                    val engorda = !Arrastre.esBlanco(c.id) && !c.atacanteActual && !c.emparejada
                    // El mismo borde de abajo, latiendo.
                    Modifier.drawWithContent {
                        drawContent()
                        val v = latido.value
                        val g = (if (engorda) grosor + 1.5.dp * v else grosor).toPx()
                        drawRoundRect(
                            // El verde tambien respira, no solo el grosor: un borde que
                            // solo engorda se lee como un fallo de pintado.
                            color = lerp(borde, Color.White, 0.32f * v),
                            topLeft = Offset(g / 2f, g / 2f),
                            size = Size(size.width - g, size.height - g),
                            cornerRadius = CornerRadius(6.dp.toPx() - g / 2f),
                            style = Stroke(width = g),
                        )
                    }
                } else Modifier.border(
                    width = grosor,
                    color = borde,
                    shape = RoundedCornerShape(6.dp),
                )
            )
            // EL GOLPE, EN LA CARTA QUE LO RECIBE.
            //
            // El danyo ya salia - la resistencia baja - pero **no se veia
            // llegar**: en un combate de seis criaturas los numeros cambian
            // todos a la vez y no hay forma de saber cual acaba de recibir.
            // Un destello de 420 ms contesta a eso y desaparece; fuera de un
            // golpe no cuesta ni un fotograma.
            .drawWithContent {
                drawContent()
                if (golpe.value > 0f) {
                    drawRoundRect(
                        color = Neo.Peligro.copy(alpha = 0.5f * golpe.value),
                        cornerRadius = CornerRadius(6.dp.toPx()),
                    )
                }
            },
    ) {
        // LA BALDOSA NO ES UN CROMO ENCOGIDO: ES NOMBRE + ARTE.
        //
        // Hasta hoy se pintaba el escaneo ENTERO reducido a 82x112 dp, y
        // midiendolo salio lo que se veia jugando: **el 44% de la baldosa era
        // texto imposible de leer** - el tipo, el recuadro de reglas y el pie
        // de imprenta -, y el nombre de la carta quedaba en 4 dp, o sea en
        // nada.  Lo unico util, el dibujo, se llevaba el 45%.
        //
        // Asi que se tira lo que no se puede leer y se reparte entre lo que si:
        // una tira con el nombre escrito por NOSOTROS - legible siempre, y
        // tambien cuando no hay foto - y debajo el arte recortado del escaneo
        // (ver `soloElArte`).  Al mismo alto, el arte pasa a ocupar el triple.
        //
        // Es lo que hace Arena, y de ahi salio: *"ahi se ve todo mucho mas"*.
        //
        // Y es un AJUSTE, no una imposicion: quien prefiera el cromo entero lo
        // dice en Ajustes y vuelve a tener la carta de siempre.  Por defecto,
        // el arte.
        if (!soloArte) {
            if (arte != null) {
                Image(
                    bitmap = arte,
                    contentDescription = c.carta.nombre,
                    modifier = Modifier.fillMaxSize().brilloFoil(c.carta.foil),
                    contentScale = ContentScale.Crop,
                )
            }
            if (asomaLaTira) {
                TiraDeCascada(c, cuantas, idsDePila)
                // Lo que asoma ya lo dice la tira: ni la cuenta ni los contadores otra vez.
                Box(Modifier.fillMaxSize()) {
                    CuerpoDeBaldosa(if (c.contadores.isEmpty()) c else c.copy(contadores = emptyList()),
                        arte != null, cuantas = 1)
                }
                return@Box
            }
            Box(Modifier.fillMaxSize()) {
                if (arte == null) {
                    // Sin foto, el nombre es lo unico que identifica la carta.
                    Text(
                        if (c.bocaAbajo) tr("boca abajo") else c.carta.nombre,
                        color = if (c.bocaAbajo) Neo.TextoSuave else Neo.Texto,
                        modifier = Modifier.align(Alignment.TopStart).padding(3.dp),
                        style = TextStyle(fontSize = 9.sp, lineHeight = 11.sp),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                CuerpoDeBaldosa(c, arte != null, cuantas, comprimida = comprimida,
                    idsDePila = idsDePila)
            }
            return@Box
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            // La tira crece con la baldosa pero con topes: en la fila de
            // tierras, que es la mas baja, un porcentaje puro dejaba el nombre
            // en 7 sp.  Y en una fila casi vacia, sin tope, salia un rotulo
            // gigante encima de un arte pequenyo.
            val tira = (maxHeight * 0.19f).coerceIn(18.dp, 23.dp)
            val letra = with(LocalDensity.current) { (tira * 0.62f).toSp() }

            // EL ARTE A TODO EL HUECO Y EL NOMBRE FLOTANDO ENCIMA, como Arena.
            //
            // La primera version le daba al nombre una tira propia y el arte se
            // quedaba con el resto.  Mirando las capturas de Arena se ve que
            // ellos no hacen eso: la barra del nombre va **sobre** el dibujo,
            // translucida, y el dibujo ocupa la baldosa entera.  Son 19% mas de
            // arte por el mismo sitio, y el nombre se lee igual porque debajo
            // lleva su propio fondo.
            // EL MARCO DEL COLOR DE LA CARTA (decision 574, Discord, con una
            // captura de Arena: *"a border around the Cards in Art Only mode
            // that matches each card's color"*).  Su color, oro si es de
            // varios, gris si de ninguno (artefactos, tierras), en el mismo
            // degradado diagonal que los mazos: con dos paradas parece
            // material y no un rectangulo pintado.  Fino, para quitarle poco
            // arte: lo que se busca es saber el color de un vistazo.
            val marco = if (LocalMarcoDeColor.current && !c.bocaAbajo) {
                (maxWidth * 0.06f).coerceIn(3.dp, 5.dp)
            } else {
                0.dp
            }
            // EL NOMBRE ENCIMA DEL ARTE, NO SOBRE EL (decision 596, Discord:
            // *"the card name and its background overlaps the card art"*).  Un
            // ajuste: la tira se queda arriba y el dibujo ocupa el resto.
            //
            // La baldosa NO crece, y es a proposito: medir distinto cada fila
            // es lo que podria descuadrar la mesa.  Y apenas se pierde dibujo:
            // el recorte (~1,57) es mas apaisado que la baldosa (1,13), asi que
            // a toda la baldosa ya se le cortaban los lados; sin la tira queda
            // un hueco de ~1,40 y el dibujo sale casi entero, algo mas pequenyo
            // y sin nada encima.
            //
            // ⚠️ En una baldosa baja no: la tira tiene un minimo (18 dp) para
            // que el nombre se lea, y en la fila de tierras de un movil se
            // quedaria con media baldosa y el dibujo en una raya.  Si la tira
            // pasa de un tercio del alto, el nombre vuelve a ir sobre el dibujo.
            val nombreEncima = LocalNombreEncima.current && conFoto && tira <= maxHeight / 3f
            if (pintura != null) {
                if (marco > 0.dp) {
                    val densidad = LocalDensity.current
                    val anchoPx = with(densidad) { maxWidth.toPx() }
                    val altoPx = with(densidad) { maxHeight.toPx() }
                    Box(
                        Modifier.fillMaxSize()
                            // Mas vivo (decision 658): el marco es lo que dice
                            // de que color es la carta de un vistazo.
                            .background(Mana.degradadoDeMarco(c.carta.coloresMarco, anchoPx, altoPx)),
                    )
                }
                Image(
                    painter = pintura,
                    contentDescription = c.carta.nombre,
                    modifier = Modifier.fillMaxSize()
                        .then(if (nombreEncima) Modifier.padding(top = tira) else Modifier)
                        .then(
                            when {
                                marco > 0.dp && nombreEncima ->
                                    Modifier.padding(start = marco, end = marco, bottom = marco)
                                        .clip(RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
                                marco > 0.dp -> Modifier.padding(marco).clip(RoundedCornerShape(3.dp))
                                else -> Modifier
                            },
                        )
                        .brilloFoil(c.carta.foil),
                    contentScale = ContentScale.Crop,
                )
            }
            // ⚠️ SIN FOTO, EL NOMBRE SE QUEDA CON LA BALDOSA ENTERA.
            //
            // La tira de una linea es lo correcto **sobre el arte**: ahi el
            // dibujo ya dice que carta es y el nombre solo lo confirma.  Sin
            // dibujo no dice nada nadie, y un nombre recortado a una linea
            // dejaba la carta en un rectangulo oscuro con `"Puzzle ..."`
            // dentro - visto jugando un puzzle, cuyo objetivo viaja como carta
            // en la zona de mando.  Pasa tambien con fichas, emblemas y **con
            // cualquier carta cuya foto no se haya descargado todavia**, o sea
            // con media mesa en modo avion.
            val sinFoto = !conFoto && !c.bocaAbajo
            // SIN NOMBRES (decision 436): con foto, la tira no se pinta.  Lo
            // demas de la baldosa (fuerza, contadores, el «xN» de la pila) lo
            // pinta [CuerpoDeBaldosa] como con la carta entera, sin dejar sitio
            // a la tira.  Sin foto, el nombre es lo unico que dice que carta
            // es, y se queda.
            if (LocalSinNombres.current && !sinFoto && !c.bocaAbajo) {
                CuerpoDeBaldosa(c, true, cuantas, comprimida = comprimida, idsDePila = idsDePila)
                return@BoxWithConstraints
            }
            // ⚠️ SOLAPADA, EL NOMBRE SIN FOTO VA A LA IZQUIERDA (24-09-2026).
            //
            // Centrado se partia a lo ancho de la baldosa ENTERA y la de la
            // derecha tapaba el centro: en la prueba de estres (25 tierras, 34
            // criaturas, 17 artefactos y encantamientos) se leia "Lig / ing" por
            // Lightning Greaves.  A la izquierda se lee el principio de cada
            // renglon, que es el canto que queda a la vista.
            val centrado = sinFoto && !comprimida
            Box(
                Modifier
                    .align(if (centrado) Alignment.Center else Alignment.TopStart)
                    .fillMaxWidth()
                    .then(if (sinFoto) Modifier else Modifier.height(tira))
                    // Translucido y no opaco: por los bordes se sigue viendo
                    // que hay dibujo debajo, que es lo que evita que parezca
                    // una etiqueta pegada encima de la carta.
                    // Con el marco de color, la tira lleva su color (como la
                    // barra del nombre de Arena): sigue siendo oscura para
                    // leer el nombre, pero ya no es una etiqueta gris aparte.
                    // Encima del dibujo (decision 596) no hay nada que dejar
                    // ver por los bordes: opaca, que se lea como la barra del
                    // nombre de la carta y no como un hueco.
                    .background(
                        if (marco > 0.dp && !sinFoto) {
                            tiraDeColor(c.carta.coloresMarco)
                                .copy(alpha = if (nombreEncima) 1f else 0.9f)
                        } else {
                            Neo.Mesa.copy(alpha = if (sinFoto) 0.42f else if (nombreEncima) 1f else 0.78f)
                        },
                    )
                    .padding(horizontal = 4.dp, vertical = if (sinFoto) 4.dp else 0.dp),
                contentAlignment = if (centrado) Alignment.Center else Alignment.CenterStart,
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = if (centrado) {
                        Arrangement.Center
                    } else {
                        Arrangement.Start
                    },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    // CUANTAS HAY, delante del nombre si la de la derecha la
                    // tapa (decision 220): detras, con un nombre largo ("Emeria,
                    // the Sky Ruin x2"), caia justo en la parte tapada.
                    // Reportado en el escritorio, que lo tenia peor.
                    val cuenta: @Composable () -> Unit = {
                        Text(
                            "x" + cuantas,
                            color = Neo.Aviso,
                            maxLines = 1,
                            softWrap = false,
                            style = TextStyle(
                                fontSize = letra,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                            ),
                            modifier = Modifier.abrePila(idsDePila),
                        )
                    }
                    if (cuantas > 1 && comprimida) {
                        cuenta()
                        Spacer(Modifier.width(3.dp))
                    }
                    Text(
                        // Boca abajo no se inventa un nombre: se dice que lo esta.
                        if (c.bocaAbajo) tr("boca abajo") else c.carta.nombre,
                        color = when {
                            c.bocaAbajo -> Neo.TextoSuave
                            else -> Neo.Texto
                        },
                        maxLines = if (sinFoto) 3 else 1,
                        softWrap = sinFoto,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = if (centrado) TextAlign.Center else null,
                        style = TextStyle(
                            fontSize = letra,
                            lineHeight = letra * 1.15f,
                            fontWeight = FontWeight.Medium,
                        ),
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    // CUANTAS HAY, EN LA MISMA TIRA DEL NOMBRE.
                    //
                    // Estaba como insignia suelta debajo de la tira y **en una
                    // baldosa corta se salia por abajo**: en un movil la fila
                    // de permanentes medía 26 dp, la tira se llevaba 13 y la
                    // insignia empezaba en el 15 - o sea fuera.  Reportado con
                    // captura: *"el encantamiento tenia 2 iguales y el x2 ni se
                    // ve"*, y sin dar ningun error, que es lo de siempre con
                    // Compose recortando.
                    //
                    // Aqui no puede pasar: la tira siempre esta, y ademas se
                    // lee donde ya se esta mirando - el nombre y cuantas son
                    // son la misma frase ("Bosque x10").
                    if (cuantas > 1 && !comprimida) {
                        Spacer(Modifier.width(3.dp))
                        cuenta()
                    }
                }
            }
            // Los contadores y las letras empiezan DEBAJO de la barra: encima
            // taparian el nombre justo cuando acaba de hacerse legible.
            // Y la cuenta no se repite: ya esta en la tira, aqui arriba.
            CuerpoDeBaldosa(c, conFoto, cuantas = 1, sangriaArriba = tira,
                comprimida = comprimida, altoLibre = maxHeight - tira)
        }
    }
}

/**
 * EL NOMBRE DE UNA TIERRA TAPADA, CON LA CARTA ENTERA (decision 912).
 *
 * Discord, 28-12-2026: *"There are forests and swamp in this pile ... I cannot
 * read the types or detect the artwork"*.  La cascada deja asomar **la tira del
 * nombre** (decision 122), pero esa tira solo la escribe «Solo el arte»: con la
 * carta entera asomaba la impresa, que a este tamanyo son 4 dp de letra.  Aqui
 * va la misma tira - nombre y color de su mana - en el sitio exacto que asoma.
 *
 * ⚠️ Girada, la carta rota y lo que asoma arriba es su canto IZQUIERDO: la tira
 * va ahi, dada la vuelta, y se lee derecha.  Mas gruesa por lo que encoge.
 */
@Composable
private fun BoxScope.TiraDeCascada(c: CardOnTable, cuantas: Int, idsDePila: List<Int>) {
    BoxWithConstraints(Modifier.matchParentSize()) {
        val encoge = if (c.girada) encogidoAlGirar(false) else 1f
        val tira = Tablero.tiraDeNombre(maxHeight.value).dp / encoge
        val letra = with(LocalDensity.current) { (tira * 0.62f).toSp() }
        val sitio = if (c.girada) {
            Modifier.align(Alignment.CenterStart)
                .offset(x = (tira - maxWidth) / 2)
                .requiredSize(maxHeight, tira)
                .graphicsLayer { rotationZ = -90f }
        } else {
            Modifier.align(Alignment.TopStart).fillMaxWidth().height(tira)
        }
        Row(
            sitio
                .background(tiraDeColor(c.carta.coloresMarco))
                // La marca de elegida va en la esquina de arriba a la izquierda
                // de la carta: girada, a la derecha de la tira.
                .padding(
                    start = if (c.elegida && !c.girada) 20.dp else 4.dp,
                    end = if (c.elegida && c.girada) 20.dp else 4.dp,
                ),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (c.bocaAbajo) tr("boca abajo") else c.carta.nombre,
                color = if (c.bocaAbajo) Neo.TextoSuave else Neo.Texto,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis,
                style = TextStyle(fontSize = letra, lineHeight = letra * 1.15f, fontWeight = FontWeight.Medium),
                modifier = Modifier.weight(1f, fill = false),
            )
            if (cuantas > 1) Text(
                "x" + cuantas,
                color = Neo.Aviso,
                maxLines = 1,
                softWrap = false,
                style = TextStyle(fontSize = letra, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
                modifier = Modifier.abrePila(idsDePila),
            )
            c.contadores.take(2).forEach { PastillaDeContador(it) }
        }
    }
}

/**
 * Lo que va ENCIMA del arte de una baldosa: solo estado de partida.
 *
 * Se separo de [CardMini] cuando la baldosa dejo de ser un cromo entero: ahora
 * hay dos cajas (la tira del nombre y el arte) y esto vive en la segunda, no en
 * la baldosa entera.  Sin separarlo, los contadores se pintaban encima del
 * nombre y lo tapaban justo cuando acababa de hacerse legible.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
/**
 * Que le pasa a la carta que se elija ahora (decision 637), o null.  Una para
 * toda la mesa: el motor solo espera una eleccion a la vez.
 */
internal val LocalAccionElegir =
    androidx.compose.runtime.compositionLocalOf<forge.neo.match.ChoiceAction?> { null }

@Composable
private fun BoxScope.CuerpoDeBaldosa(
    c: CardOnTable,
    hayArte: Boolean,
    cuantas: Int,
    /** Cuanto bajar para no meterse debajo de la barra del nombre. */
    sangriaArriba: Dp = 0.dp,
    /** Le tapan el canto derecho: lo que hay que leer se va a la izquierda. */
    comprimida: Boolean = false,
    idsDePila: List<Int> = emptyList(),
    /** Lo que queda debajo de la barra del nombre: la lealtad crece hasta donde quepa. */
    altoLibre: Dp = Dp.Unspecified,
) {
    // CUANTAS GIRARIA "AUTO" DE ESTE MONTON (decision 710; Discord, 22-11-2026):
    // el borde ambar de la pila no dice si es una de las ocho Montanyas o las
    // ocho.  En medio del arte, que en una tierra no tapa nada que haya que leer.
    if (c.porPagarEnPila > 0) {
        Box(
            Modifier
                .align(Alignment.Center)
                .clip(RoundedCornerShape(5.dp))
                .background(Neo.Aviso)
                .padding(horizontal = 5.dp, vertical = 1.dp),
        ) {
            Text(
                "×" + c.porPagarEnPila,
                color = Neo.Mesa,
                maxLines = 1,
                softWrap = false,
                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold),
            )
        }
    }
    run {

        // QUE LE VA A PASAR SI LA ELIGES (decision 637; Discord, 06-11-2026:
        // "it was not very obvious that a card caused a sacrifice and sadly i
        // sacrificed the card").  En el escritorio sale al pasar el raton; aqui
        // no hay raton, asi que va en todas las que se pueden elegir y aun no
        // estan elegidas: tenidas del color de la accion y con su nombre.
        val accion = LocalAccionElegir.current
        if (accion != null && c.seleccionable && !c.elegida) {
            val tinte = Color(accion.argb)
            Box(
                Modifier
                    .matchParentSize()
                    .background(tinte.copy(alpha = .30f))
                    .border(2.dp, tinte),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    accion.label().uppercase(),
                    color = Color.White,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Clip,
                    style = TextStyle(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                    modifier = Modifier
                        .background(Neo.Mesa.copy(alpha = .8f), RoundedCornerShape(3.dp))
                        .padding(horizontal = 3.dp, vertical = 1.dp),
                )
            }
        }

        // LA MARCA DE "YA LA HAS ELEGIDO".
        //
        // El borde ambar ya lo dice, pero un borde mas en una mesa llena de
        // bordes se confunde: la marca es lo que se lee **sin comparar**.  Va
        // arriba a la izquierda, que es la esquina que queda a la vista cuando
        // el carril va solapado (ver `comprimida`).
        if (c.elegida) {
            Box(
                Modifier
                    .align(Alignment.TopStart)
                    .padding(top = sangriaArriba)
                    .padding(2.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Neo.Elegida)
                    .padding(horizontal = 4.dp),
            ) {
                Text(
                    "\u2713",
                    color = Neo.Mesa,
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                )
            }
        }

        // LA INSIGNIA DE LA PILA DE FICHAS.  Arriba a la derecha: los
        // contadores van arriba a la izquierda y la fuerza abajo a la derecha.
        //
        // ⚠️ Las letras de combate (volar, toque mortal...) van en esa misma
        // esquina, en el renglon de los contadores, y se pintan DESPUES: dos
        // Wall of Air apiladas salian con "F DF" encima del "x2" (Discord,
        // 11-10-2026, decision 308).  Ese renglon le deja su hueco
        // ([anchoInsignia]), y las letras quedan a su izquierda.
        //
        // ⚠️ **Solo llega aqui con el cromo entero** (`soloArte` apagado), que
        // es el unico modo sin tira de nombre.  Con la tira, la cuenta va
        // dentro de ella: colgada debajo se salia de las baldosas cortas y no
        // se veia.  Ver [CardMini].
        //
        // ⚠️ **Comprimida, a la IZQUIERDA** (decision 416): con la fila
        // solapada, el canto derecho lo tapa la carta siguiente y el "x2" no se
        // veia (Discord, 18-10-2026, en vertical: *"I actually have 2 X Erg
        // Raiders but the x2 is not showing due to the overlap"*).  Es lo mismo
        // que ya hacen la fuerza y las letras de combate.
        if (cuantas > 1) {
            Box(
                Modifier
                    .align(if (comprimida) Alignment.TopStart else Alignment.TopEnd)
                    .padding(top = sangriaArriba, start = if (comprimida && c.elegida) 20.dp else 0.dp)
                    .abrePila(idsDePila)
                    .padding(2.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Neo.Texto.copy(alpha = 0.92f))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            ) {
                Text(
                    "x" + cuantas,
                    color = Neo.Mesa,
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    ),
                )
            }
        }

        // Lo que ocupa la insignia de arriba: "x" y la cifra en monoespaciada a
        // 10 sp (~0,62 em por letra) mas sus margenes.  En sp, para que crezca
        // con la letra del sistema igual que el texto.
        val anchoInsignia = with(LocalDensity.current) { (10.sp.toDp() * 0.62f) * ("x" + cuantas).length } + 14.dp

        // LA LEALTAD ABAJO A LA DERECHA, encima de la impresa (decision 767;
        // Discord, 02-12-2026, un mazo de 19 planeswalkers: el numero impreso se
        // quedaba a la vista y mentia).  Ajuste apagado de fabrica, la misma
        // clave que el escritorio.  `destacado` es justo la lealtad o la defensa.
        val lealtadAbajo = Ajustes.leerBool(forge.neo.card.CounterHelp.LOYALTY_BOTTOM_RIGHT, false)
        val lealtad = if (lealtadAbajo) c.contadores.firstOrNull { it.destacado } else null
        val arriba = if (lealtad != null) c.contadores - lealtad else c.contadores

        // Encima de la foto va SOLO lo que la foto no puede saber: el estado de
        // la partida.  Una carta impresa no dice cuanto danyo lleva encima.
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = sangriaArriba)
                .padding(3.dp),
        ) {

            // LOS CONTADORES, arriba del todo.
            //
            // Una criatura 2/2 con tres +1/+1 ya se pintaba 5/5, pero **no se
            // veia por que**, y la diferencia importa: los contadores
            // sobreviven a un efecto que quite las auras, y los -1/-1 no se
            // curan al final del turno.  Y la lealtad de un planeswalker no
            // salia en ninguna parte, que es el numero que decide si aguanta.
            //
            // Y a su derecha, en el mismo renglon, LAS PALABRAS CLAVE QUE
            // DECIDEN EL COMBATE: una letra por palabra y nada mas.  En un
            // cromo de 60 dp no cabe "Deathtouch", pero **si cabe saber que lo
            // tiene**, que es lo que decide si bloqueas o no; la palabra
            // entera, con su explicacion, se lee ampliando la carta.
            //
            // Los dos en un solo Row y cada uno a su lado: se miran a la vez en
            // combate, y en renglones distintos uno de los dos se sale de la
            // carta.
            if (arriba.isNotEmpty() || c.combate.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top,
                ) {
                    // Comprimida, la insignia de la pila va a la izquierda: su hueco, delante.
                    if (cuantas > 1 && comprimida) Spacer(Modifier.width(anchoInsignia))
                    // ⚠️ TODOS los tipos, no solo los +1/+1 y los -1/-1.
                    //
                    // El motor ya los publica todos - los de palabra clave y
                    // los a medida incluidos - y aqui se pintan todos, que es
                    // lo que se pidio: *"que cada carta que tenga x
                    // contadores que los contadores siempre salgan"*.
                    //
                    // Y en FILA QUE SE PARTE, no en un `Row`: la baldosa del
                    // centro es mas estrecha que la de las tierras, y con tres
                    // pastillas el `Row` **se comia la tercera sin decir
                    // nada** (visto en el escenario de QA: `+2 1 SHLD 1 S`).
                    // Un contador a medias es peor que un renglon de mas.
                    // Con seis se corta ya de verdad, pero entonces lo dice
                    // un `+N` - la baldosa entera serian pastillas.
                    androidx.compose.foundation.layout.FlowRow(
                        Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        arriba.take(6).forEach { ct -> PastillaDeContador(ct, letraEnCarta(ct, altoLibre)) }
                        if (arriba.size > 6) {
                            PastillaDeContador(Contador("+" + (arriba.size - 6), 0x9E9E9E))
                        }
                        // COMPRIMIDA, LAS LETRAS SE VIENEN A LA IZQUIERDA.
                        //
                        // Volar y toque mortal son lo que decide si bloqueas, y
                        // en una fila solapada el canto derecho - donde van
                        // normalmente - esta debajo de la carta siguiente.  En
                        // la misma fila que los contadores quedan en el trozo
                        // que si se ve, y ademas se leen juntos, que es como se
                        // miran en combate.
                        if (comprimida) c.combate.take(3).forEach { LetraDeCombate(it, c.iconosCombate[it]) }
                    }
                    if (!comprimida) Row(horizontalArrangement = Arrangement.spacedBy(1.dp)) {
                        c.combate.take(4).forEach { k -> LetraDeCombate(k, c.iconosCombate[k]) }
                    }
                    // El hueco de la insignia de la pila, que va en esta misma
                    // esquina (decision 308).
                    if (cuantas > 1 && !comprimida) Spacer(Modifier.width(anchoInsignia))
                }
            }

            // LOS MARCADORES: en que habitacion esta, su nivel de Clase o del
            // Anillo.  Es estado de juego que decide lo que hace la carta, y
            // no se pintaba en ninguna parte.  Uno solo: son raros, y dos
            // renglones sobre una baldosa de mesa no caben.
            c.marcadores.firstOrNull()?.let { m ->
                EncimaDeLaCarta(hayArte) {
                    Text(
                        m,
                        color = Neo.Aviso,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Clip,
                        style = TextStyle(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                    )
                }
            }

        }

        // ⚠️ LA FUERZA VA ANCLADA ABAJO, FUERA DE LA COLUMNA (24-09-2026).
        //
        // Iba al final de la columna de arriba, detras de un `Spacer(weight)`.
        // Con la baldosa baja - la prueba de estres, 34 criaturas en dos filas
        // de un movil - el renglon de contadores y letras ya se comia el alto,
        // la columna se desbordaba y **la F/R salia por debajo de la baldosa**:
        // el 5/5 de Serra Angel cortado a la mitad, justo en las criaturas con
        // palabras clave, que son las que se miran en combate.  Anclada por su
        // cuenta siempre se ve; si no cabe todo, lo que tapa son las letras,
        // que ademas se leen ampliando.
        Row(
            Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(3.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // ⚠️ AQUI YA NO SE ESCRIBE EL COMBATE.  **Se dibuja** (decision 80).
            //
            // Habia tres rotulos sobre la carta - `PASA`, `xN` y `BLOQUEA` - y
            // el primero estaba directamente mal: en Magic *pasar* es lo que se
            // hace con la prioridad, o sea lo contrario de atacar.  Reportado
            // jugando: *"puede dar a confusion ese pasa, de que estas pasando y
            // no atacando con esa criatura"*.
            //
            // Y no se arreglaba escribiendolo mejor: lo que hay que saber en
            // combate son **parejas**, y una pareja no cabe en una palabra
            // pegada a una de las dos mitades.  Ahora lo dicen las flechas
            // (`FlechasDeCombate`) y, con las cartas y sus fuerzas, el panel de
            // combate.  Tres sitios diciendo lo mismo era lo que llenaba la
            // baldosa de letra de 8 sp.
            run {
                // ⚠️ COMPRIMIDA, LA FUERZA VA A LA IZQUIERDA.
                //
                // Es lo que hace que solapar sirva para algo: la carta de la
                // derecha tapa el canto derecho de esta, y ahi es justo donde
                // vive la P/R.  Sin moverla, una fila de ocho criaturas
                // solapadas ensenyaria **una sola fuerza** - la de la ultima -,
                // o sea que ver mas cartas costaria dejar de ver lo unico que
                // hay que leer de ellas.
                if (comprimida && (c.esCriatura || lealtad != null)) {
                    if (c.esCriatura) FuerzaYResistencia(c, hayArte)
                    lealtad?.let { if (c.esCriatura) Spacer(Modifier.width(2.dp)); PastillaDeContador(it, letraEnCarta(it, altoLibre)) }
                    Spacer(Modifier.weight(1f))
                }
                if (c.ficha) {
                    // "ficha" y no una inicial: una F suelta en la esquina no
                    // la descifra nadie, y saber que ocho de tus criaturas son
                    // fichas cambia como lees la mesa (se van al morir, no
                    // vuelven).
                    //
                    // softWrap = false: en una baldosa estrecha la palabra se
                    // partia por la mitad y salia "fich / a", que se ve en las
                    // capturas y es peor que no poner nada.
                    EncimaDeLaCarta(hayArte) {
                        Text(
                            tr("ficha"),
                            color = Neo.TextoSuave,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Clip,
                            style = TextStyle(fontSize = 8.sp),
                        )
                    }
                }
                // MAREO DE INVOCACION (decision 781): un reloj dibujado (una
                // letra de reloj puede no existir en la fuente del movil).  Lo
                // que significa va al ampliarla (`zoom.sick`).
                if (c.enfermo && c.esCriatura) {
                    EncimaDeLaCarta(hayArte) { RelojDeMareo() }
                }
                // PROVOCADA (decision 577): solo el icono, en el color de
                // "atencion" y al lado de lo que ya ocupa esta esquina, para no
                // tapar nada.  Quien la provoco sale al ampliarla
                // (`AffectedBy`, "Provocada por X").
                if (c.provocada) {
                    EncimaDeLaCarta(hayArte) {
                        Text(
                            "⚔",
                            color = Neo.Aviso,
                            maxLines = 1,
                            softWrap = false,
                            style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        )
                    }
                }
                Spacer(Modifier.weight(1f))
                if (!comprimida && c.esCriatura) FuerzaYResistencia(c, hayArte)
                if (!comprimida) lealtad?.let {
                    if (c.esCriatura) Spacer(Modifier.width(2.dp))
                    PastillaDeContador(it, letraEnCarta(it, altoLibre))
                }
            }
        }
    }
}

/**
 * LA FUERZA Y LA RESISTENCIA, que es el numero que mas se mira de la mesa.
 *
 * El danyo ya marcado va **restado a la vista**: lo que importa en combate es
 * cuanto aguanta AHORA, no su resistencia impresa.  Si lleva danyo se pinta
 * ademas en rojo, que es lo que distingue un 3/1 de un 3/4 con tres encima -
 * mueren igual, pero solo uno de los dos se cura al final del turno.
 *
 * Se saco a su propia pieza al llegar el solape: se pinta a la izquierda o a
 * la derecha segun si a la carta le tapan el canto, y dos copias del mismo
 * texto acabarian divergiendo.
 */
@Composable
private fun FuerzaYResistencia(c: CardOnTable, hayArte: Boolean) {
    // DE FABRICA, LA PASTILLA NEGRA DE SIEMPRE, que se lee mejor (Ana,
    // 07-11-2026).  La caja de la carta impresa, solo si se activa en
    // Ajustes (decision 658).
    if (!Ajustes.leerBool(PtBoxStyle.CARD_STYLE, false)) {
        FuerzaYResistenciaClasica(c, hayArte)
        return
    }
    // LA CAJA DE LA CARTA DE VERDAD (decision 658; Discord, 07-11-2026, con
    // maqueta: *"what if cards had a card-like background for it's
    // power/toughness?"*).  Medida sobre la maqueta pixel a pixel: marco en
    // relieve con las esquinas en chaflan redondeadas, una ranura oscura y el
    // panel del color de la carta.  La forma y los colores son de
    // `forge.neo.card.PtBoxStyle` (del jar), los mismos que el escritorio.
    //
    // Las cifras se centran por la altura de sus MAYUSCULAS, no por la caja de
    // la letra (que deja hueco distinto arriba y abajo y las dejaba caidas).
    val medidor = rememberTextMeasurer()
    val densidad = LocalDensity.current
    val letal = letalFR(c)
    val texto = if (letal) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = Color(PtBoxStyle.LETHAL_INK))) {
                append("" + c.fuerza + "/" + (c.resistencia - c.dano))
            }
        }
    } else textoDeFuerzaEnCaja(c)
    val medida = remember(texto) { medidor.measure(texto, ESTILO_FR) }
    val fuentePx = with(densidad) { ESTILO_FR.fontSize.toPx() }
    val altoPx = Math.round(fuentePx * PtBoxStyle.HEIGHT_PER_FONT).toFloat()
    val anchoPx = kotlin.math.ceil(
        maxOf(altoPx * PtBoxStyle.MIN_WIDTH, medida.size.width + altoPx * PtBoxStyle.SIDE_ROOM),
    )
    val panel = if (letal) PtBoxStyle.LETHAL_PANEL else PtBoxStyle.panel(c.carta.coloresMarco)
    val pinceles = remember(panel) {
        Triple(
            gradienteFR(PtBoxStyle.RIM_AT, PtBoxStyle.rim(panel)),
            gradienteFR(PtBoxStyle.GROOVE_AT, PtBoxStyle.groove(panel)),
            gradienteFR(PtBoxStyle.PANEL_AT, PtBoxStyle.panelFill(panel)),
        )
    }
    Canvas(
        Modifier.size(with(densidad) { anchoPx.toDp() }, with(densidad) { altoPx.toDp() }),
    ) {
        val w = size.width
        val h = size.height
        val marco = caminoFR(0f, 0f, w, h, h * PtBoxStyle.CHAMFER, h)
        // La sombra y el filo oscuro de fuera, que la despegan del arte.
        translate(top = h * 0.04f) { drawPath(marco, Color.Black.copy(alpha = 0.45f)) }
        drawPath(marco, Color.Black.copy(alpha = 0.6f), style = Stroke(width = maxOf(1f, h * 0.05f)))
        drawPath(marco, brushFR(pinceles.first, h))
        val g = PtBoxStyle.GROOVE
        drawPath(
            caminoFR(h * g[0], h * g[1], w - h * g[2], h - h * g[3], h * (PtBoxStyle.CHAMFER - 0.06f), h),
            brushFR(pinceles.second, h, h * g[1], h - h * g[3]),
        )
        val p = PtBoxStyle.PANEL
        val pl = h * p[0]
        val pr = w - h * p[2]
        drawPath(
            caminoFR(pl, h * p[1], pr, h - h * p[3], h * (PtBoxStyle.CHAMFER - 0.08f), h),
            brushFR(pinceles.third, h, h * p[1], h - h * p[3]),
        )
        val base = h * PtBoxStyle.TEXT_CENTER_Y + fuentePx * CAP_FR / 2f
        drawText(
            medida,
            topLeft = Offset((pl + pr) / 2f - medida.size.width / 2f, base - medida.firstBaseline),
        )
    }
}

/** La pastilla negra de siempre (decision 122): la de fabrica. */
@Composable
private fun FuerzaYResistenciaClasica(c: CardOnTable, hayArte: Boolean) {
    EncimaDeLaCarta(hayArte) {
        Text(
            textoDeFuerza(c),
            maxLines = 1,
            softWrap = false,
            style = TextStyle(
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            ),
        )
    }
}

/** La letra de las cifras: la serif del sistema (Noto Serif), en negrita. */
private val ESTILO_FR = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Serif)

/** Altura de las mayusculas de Noto Serif, en fracciones del tamanyo. */
private const val CAP_FR = 0.714f

private class GradienteFR(val at: FloatArray, val colores: List<Color>)

private fun gradienteFR(at: FloatArray, argb: IntArray) = GradienteFR(at, argb.map { Color(it) })

/** El degradado vertical de una capa, de [arriba] a [abajo] (por defecto, toda la caja). */
private fun brushFR(g: GradienteFR, h: Float, arriba: Float = 0f, abajo: Float = h): Brush =
    Brush.verticalGradient(
        colorStops = Array(g.at.size) { i -> g.at[i] to g.colores[i] },
        startY = arriba,
        endY = abajo,
    )

/** Un rectangulo con las esquinas en chaflan redondeado (`PtBoxStyle.rounded`). */
private fun caminoFR(x0: Float, y0: Float, x1: Float, y1: Float, chaflan: Float, h: Float): androidx.compose.ui.graphics.Path {
    val c = PtBoxStyle.rounded(
        PtBoxStyle.chamfered(x0.toDouble(), y0.toDouble(), x1.toDouble(), y1.toDouble(), chaflan.toDouble()),
        (h * PtBoxStyle.ROUND).toDouble(),
    )
    val n = c.size / 6
    return androidx.compose.ui.graphics.Path().apply {
        moveTo(c[0].toFloat(), c[1].toFloat())
        for (i in 0 until n) {
            if (i > 0) lineTo(c[i * 6].toFloat(), c[i * 6 + 1].toFloat())
            quadraticTo(c[i * 6 + 2].toFloat(), c[i * 6 + 3].toFloat(), c[i * 6 + 4].toFloat(), c[i * 6 + 5].toFloat())
        }
        close()
    }
}

/** Le queda 0 o menos: muere con el danyo que ya lleva. */
private fun letalFR(c: CardOnTable) = c.dano > 0 && c.resistencia - c.dano <= 0

/**
 * La F/R de la caja clara: lo mismo que [textoDeFuerza] (cifra a cifra, verde
 * si sube, rojo si baja o lleva danyo), con los tonos oscuros que se leen
 * sobre el pergamino.
 */
internal fun textoDeFuerzaEnCaja(c: CardOnTable) = buildAnnotatedString {
    fun oscuro(claro: Color) = when (claro) {
        Neo.Valido -> Color(PtBoxStyle.UP)
        Neo.Peligro -> Color(PtBoxStyle.DOWN)
        else -> Color(PtBoxStyle.INK)
    }
    val aguanta = c.resistencia - c.dano
    withStyle(SpanStyle(color = oscuro(colorDeFuerza(c)))) { append("" + c.fuerza) }
    withStyle(SpanStyle(color = Color(PtBoxStyle.INK))) { append("/") }
    withStyle(SpanStyle(color = oscuro(colorDeResistencia(c)))) { append("" + aguanta) }
}

/**
 * LA F/R CON SU COLOR, NUMERO A NUMERO, como en Arena.
 *
 * Verde lo que esta por encima de lo impreso, rojo lo que esta por debajo, y la
 * resistencia **tambien en rojo si lleva danyo** (que va restado a la vista:
 * lo que importa en combate es cuanto aguanta AHORA).  Por separado y no la
 * pastilla entera, porque un Giant Growth al reves (+3/-3) no es ni una cosa ni
 * la otra, y pintarla de un solo color mentiria en uno de los dos numeros.
 *
 * Sin impresa conocida (una ficha) no hay con que comparar y solo se tinta el
 * danyo.  Decision 122.
 */
internal fun textoDeFuerza(c: CardOnTable) = buildAnnotatedString {
    val aguanta = c.resistencia - c.dano
    withStyle(SpanStyle(color = colorDeFuerza(c))) { append("" + c.fuerza) }
    withStyle(SpanStyle(color = Neo.Texto)) { append("/") }
    withStyle(SpanStyle(color = colorDeResistencia(c))) { append("" + aguanta) }
}

internal fun colorDeFuerza(c: CardOnTable): Color {
    val base = c.fuerzaImpresa ?: return Neo.Texto
    return when {
        c.fuerza > base -> Neo.Valido
        c.fuerza < base -> Neo.Peligro
        else -> Neo.Texto
    }
}

internal fun colorDeResistencia(c: CardOnTable): Color {
    if (c.dano > 0) return Neo.Peligro
    val base = c.resistenciaImpresa ?: return Neo.Texto
    return when {
        c.resistencia > base -> Neo.Valido
        c.resistencia < base -> Neo.Peligro
        else -> Neo.Texto
    }
}

/**
 * Un contador encima de una carta.
 *
 * **El color lo pone el motor** (`CounterType.getRed/Green/Blue`), no una lista
 * nuestra: hay contadores de palabra clave y contadores a medida, y cualquier
 * lista escrita a mano se queda corta en la siguiente carta rara.  La tinta se
 * elige por la luminosidad del fondo, que es lo unico que garantiza que se lea
 * sobre un contador claro y sobre uno oscuro.
 */
/**
 * UNA PALABRA CLAVE DE COMBATE, en una letra.
 *
 * La inicial en castellano donde la hay - **V**olar, **M**ortal, **A**rrollar -
 * porque es lo que el jugador tiene en la cabeza, y el color dice de que grupo
 * es sin tener que leer: lo que impide bloquear va en azul, lo que mata va en
 * rojo, y el resto en gris.
 *
 * ⚠️ Los titulos llegan **en ingles** porque los monta el motor
 * (`KeywordView.title()`), y ahi no se traducen. Se traducen a la letra aqui, y
 * lo que no este en la tabla sale con su inicial inglesa - que sigue siendo
 * mejor que nada y no se queda sin pintar.
 */
@Composable
private fun LetraDeCombate(titulo: String, icono: String? = null) {
    // EL ICONO DE FORGE (decision 642; Discord, 06-11-2026: "iconos como en el
    // PC en vez de DT"), el mismo de la mesa del escritorio y de su hoja.  En
    // el MISMO hueco que la letra (13 dp de alto, como la pastilla de texto):
    // no puede tapar mas arte ni montarse sobre la de al lado.  Sin icono, o
    // con el ajuste apagado, la letra de siempre.
    if (icono != null && IconosDeHabilidad.encendidos()) {
        val img = IconosDeMana.de(forge.neo.card.ManaSymbols.ofProp(icono))
        if (img != null) {
            Box(
                Modifier
                    .size(13.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(Neo.Mesa.copy(alpha = 0.85f)),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.foundation.Image(
                    img, contentDescription = titulo,
                    modifier = Modifier.size(12.dp),
                    filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
                )
            }
            return
        }
    }
    // Fuera del castellano, la inicial INGLESA (F de Flying, no V de volar):
    // el titulo que llega del motor es ingles, y "V" en una mesa en ingles no
    // le dice nada a nadie (reportado desde itch.io, 27-09-2026).
    if (Traduccion.idioma != "es-ES") {
        LetraDeCombateIngles(titulo)
        return
    }
    val (letra, color) = when (titulo) {
        "Flying" -> "V" to Neo.Acento
        "Reach" -> "AL" to Neo.Acento
        "Menace" -> "AM" to Neo.Acento
        "Shadow", "Horsemanship", "Fear", "Intimidate", "Skulk" -> "EV" to Neo.Acento
        "Deathtouch" -> "M" to Neo.Peligro
        "First Strike" -> "1" to Neo.Peligro
        "Double Strike" -> "2" to Neo.Peligro
        "Indestructible" -> "IN" to Neo.Valido
        "Protection" -> "PR" to Neo.Valido
        "Hexproof" -> "HX" to Neo.Valido
        "Ward" -> "W" to Neo.Valido
        "Trample" -> "A" to Neo.Aviso
        "Lifelink" -> "VV" to Neo.Aviso
        "Vigilance" -> "VG" to Neo.TextoSuave
        "Defender" -> "DF" to Neo.TextoSuave
        else -> titulo.take(1).uppercase() to Neo.TextoSuave
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(Neo.Mesa.copy(alpha = 0.85f))
            .border(1.dp, color.copy(alpha = 0.7f), RoundedCornerShape(3.dp))
            .padding(horizontal = 2.dp),
    ) {
        Text(
            letra,
            color = color,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            ),
        )
    }
}

/** [LetraDeCombate] con las iniciales inglesas, para cualquier idioma que no sea el castellano. */
@Composable
private fun LetraDeCombateIngles(titulo: String) {
    val (letra, color) = when (titulo) {
        "Flying" -> "F" to Neo.Acento
        "Reach" -> "R" to Neo.Acento
        "Menace" -> "MN" to Neo.Acento
        "Shadow", "Horsemanship", "Fear", "Intimidate", "Skulk" -> "EV" to Neo.Acento
        "Deathtouch" -> "DT" to Neo.Peligro
        "First Strike" -> "1" to Neo.Peligro
        "Double Strike" -> "2" to Neo.Peligro
        "Indestructible" -> "IN" to Neo.Valido
        "Protection" -> "PR" to Neo.Valido
        "Hexproof" -> "HX" to Neo.Valido
        "Ward" -> "W" to Neo.Valido
        "Trample" -> "T" to Neo.Aviso
        "Lifelink" -> "LL" to Neo.Aviso
        "Vigilance" -> "VG" to Neo.TextoSuave
        "Defender" -> "DF" to Neo.TextoSuave
        else -> titulo.take(1).uppercase() to Neo.TextoSuave
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(Neo.Mesa.copy(alpha = 0.85f))
            .border(1.dp, color.copy(alpha = 0.7f), RoundedCornerShape(3.dp))
            .padding(horizontal = 2.dp),
    ) {
        Text(
            letra,
            color = color,
            maxLines = 1,
            softWrap = false,
            style = TextStyle(
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            ),
        )
    }
}

/**
 * Cuanto se ve la lealtad (y la defensa): 15 sp frente a los 9 del resto de
 * contadores, como el 1,75x del escritorio (decision 814; Discord, 18-12-2026:
 * es lo que mas se mira de un planeswalker).  Antes, 10.
 */
private val LETRA_DE_LEALTAD = 15.sp

/**
 * La letra de un contador EN UNA CARTA de la mesa: grande si es la lealtad.
 *
 * ⚠️ Lo pide la carta y no la pastilla (decision 818): `destacado` lo llevan
 * tambien los del JUGADOR (energia, robadas, el monarca...), y al crecer todos
 * no cabian en la chapa (Discord, 19-12-2026).
 *
 * Y solo hasta donde quepa: en una fila apretada en vertical quedan 20 dp bajo
 * el nombre, y a 15 sp el numero salia cortado por abajo.  Nunca menos de 10,
 * lo de siempre.  Los 8 dp son los margenes; 1,35, el renglon de la monoespaciada.
 */
@Composable
private fun letraEnCarta(c: Contador, altoLibre: Dp): androidx.compose.ui.unit.TextUnit? {
    if (!c.destacado) return null
    if (altoLibre == Dp.Unspecified) return LETRA_DE_LEALTAD
    val cabe = with(LocalDensity.current) { ((altoLibre - 8.dp).coerceAtLeast(0.dp) / 1.35f).toSp() }
    return cabe.value.coerceIn(10f, LETRA_DE_LEALTAD.value).sp
}

/** @param tam la letra, si no es la de siempre (los del exilio, decision 795; la lealtad). */
@Composable
internal fun PastillaDeContador(c: Contador, tam: androidx.compose.ui.unit.TextUnit? = null) {
    val fondo = Color(0xFF000000.toInt() or c.color)
    val claro = (fondo.red * 0.299f + fondo.green * 0.587f + fondo.blue * 0.114f) > 0.6f
    Box(
        Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(fondo.copy(alpha = 0.92f))
            .padding(horizontal = 3.dp, vertical = 1.dp),
    ) {
        Text(
            c.texto,
            color = if (claro) Neo.Mesa else Color.White,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip,
            style = TextStyle(
                fontSize = tam ?: if (c.destacado) 10.sp else 9.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            ),
        )
    }
}

/**
 * Una pastilla oscura detras del texto, **solo cuando hay foto**.
 *
 * Sobre la carta dibujada el fondo ya es oscuro y el numero se lee; sobre una
 * foto de Scryfall puede caer encima de un cielo claro y desaparecer. Y el
 * numero que desaparece es justo el que hay que mirar en combate.
 */
/** El reloj del mareo de invocacion: esfera y dos agujas, del alto de la letra de la esquina. */
@Composable
private fun RelojDeMareo() {
    Canvas(Modifier.size(10.dp)) {
        val w = size.width
        val trazo = w * 0.13f
        drawCircle(Neo.Texto, radius = w * 0.42f, center = Offset(w * 0.5f, w * 0.5f), style = Stroke(width = trazo))
        val manecillas = androidx.compose.ui.graphics.Path().apply {
            moveTo(w * 0.5f, w * 0.24f)
            lineTo(w * 0.5f, w * 0.5f)
            lineTo(w * 0.7f, w * 0.62f)
        }
        drawPath(
            manecillas, Neo.Texto,
            style = Stroke(
                width = trazo,
                cap = androidx.compose.ui.graphics.StrokeCap.Round,
                join = androidx.compose.ui.graphics.StrokeJoin.Round,
            ),
        )
    }
}

@Composable
private fun EncimaDeLaCarta(hayFoto: Boolean, contenido: @Composable () -> Unit) {
    if (!hayFoto) {
        contenido()
        return
    }
    Box(
        Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(Neo.Mesa.copy(alpha = 0.78f))
            .padding(horizontal = 3.dp, vertical = 1.dp),
    ) {
        contenido()
    }
}

// ---------------------------------------------------------------------------
// Pila, pie y final
// ---------------------------------------------------------------------------

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PilaFlotante(
    pila: List<StackSnapshot>,
    modifier: Modifier = Modifier,
    onRecordar: ((String, String) -> Unit)? = null,
) {
    Column(
        modifier
            .width(250.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Neo.Panel.copy(alpha = 0.95f))
            .border(1.dp, Neo.Acento.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
            .padding(12.dp),
    ) {
        Text(
            tr("PILA") + " \u00b7 ${pila.objetos}",
            color = Neo.Acento,
            style = TextStyle(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            ),
        )
        Spacer(Modifier.height(6.dp))
        // GameView.peekStack() devuelve el PRIMERO. El snapshot conserva ese orden;
        // invertirlo mostraba primero el hechizo de debajo de la respuesta.
        pila.forEachIndexed { index, item ->
            // Donde empieza esta fila contando las de verdad: una fila puede
            // juntar seis disparos iguales (decision 274).
            val puesto = pila.take(index).sumOf { it.veces } + 1
            // Solo estado de lectura. Una entrada distinta no hereda el despliegue anterior.
            var efectoAbierto by remember(item) { mutableStateOf(false) }
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (index == 0) Neo.Acento.copy(alpha = .09f) else Color.Transparent)
                    // Se puede AMPLIAR desde aqui.  Es lo que convierte la pila
                    // en algo que se puede leer de verdad: el texto corto dice
                    // que hace, y la carta entera dice por que.
                    .clickable(enabled = item.carta != null) {
                        // De una a otra deslizando (decision 315).  Las filas sin
                        // carta no cuentan.
                        val conCarta = pila.mapNotNull { it.carta }
                        Zoom.mostrarEnSerieSinOcultas(conCarta, pila.take(index).count { it.carta != null })
                    }
                    .padding(6.dp),
            ) {
                Text(if (index == 0) tr("1 - SIGUIENTE") else tr("{0} - DESPU\u00c9S", puesto),
                    color = if (index == 0) Neo.Aviso else Neo.TextoSuave,
                    style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(4.dp))
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        item.carta?.let {
                            // La misma imagen que en preguntas, sin descargar recursos nuevos.
                            MiniCarta(it, 38.dp)
                            Spacer(Modifier.width(7.dp))
                        }
                        Column(Modifier.weight(1f)) {
                        // "Disparo" delante del nombre: un disparo y el hechizo
                        // de la misma carta se llaman igual, y saber cual de
                        // los dos esta resolviendo cambia lo que va a pasar.
                        if (item.esDisparo) {
                            Text(
                                // OPCIONAL cambia lo que hay que hacer: uno
                                // obligatorio se resuelve solo y uno opcional
                                // **va a preguntar**.  Con tres cosas en la
                                // pila, es la diferencia entre esperar y
                                // quedarse mirando sin saber a que.
                                if (item.disparoOpcional) tr("DISPARO OPCIONAL") + " " else tr("DISPARO") + " ",
                                color = Neo.Aviso,
                                style = TextStyle(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                            )
                        } else if (item.esHabilidad) {
                            // Una habilidad activada NO es un hechizo: no se
                            // contrarresta con un contrahechizo.  Se veian
                            // iguales.
                            Text(
                                tr("HABILIDAD") + " ",
                                color = Neo.Acento,
                                style = TextStyle(fontSize = 8.sp, fontWeight = FontWeight.Bold),
                            )
                        } else {
                            Text(tr("HECHIZO"), color = Neo.TextoSuave,
                                style = TextStyle(fontSize = 8.sp, fontWeight = FontWeight.Bold))
                        }
                        }
                    }
                    // El nombre usa todo el ancho: junto al arte se partia en silabas.
                    Spacer(Modifier.height(3.dp))
                    Text(
                            item.fuente.ifBlank { item.texto } +
                                if (item.veces > 1) "  \u00d7${item.veces}" else "",
                            color = Neo.Texto,
                            style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium),
                            maxLines = Int.MAX_VALUE,
                            overflow = TextOverflow.Ellipsis,
                        )
                    Spacer(Modifier.height(5.dp))
                    // LOS COSTES OPCIONALES, que el motor publica APARTE del
                    // texto.  Sin esto, un hechizo con kicker pagado hace mas
                    // de lo que dice y no hay forma de saberlo.
                    if (item.costesOpcionales.isNotBlank()) {
                        Text(
                            item.costesOpcionales,
                            color = Neo.Aviso,
                            style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            maxLines = Int.MAX_VALUE,
                        )
                    }
                    Column {
                        Text(
                            item.quien,
                            color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 10.sp),
                            maxLines = Int.MAX_VALUE,
                        )
                        // A QUIEN APUNTA.  En una mesa de cuatro es la mitad de
                        // la informacion: saber que hay un rayo en la pila no
                        // sirve de nada si no sabes si va para ti.
                        if (item.objetivos.isNotEmpty()) {
                            Text(
                                "\u2192 " + item.objetivos.joinToString(", "),
                                color = Neo.Acento,
                                style = TextStyle(fontSize = 10.sp),
                                maxLines = Int.MAX_VALUE,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    // "NO ME VUELVAS A PREGUNTAR" (decision 152): lo del menu
                    // de click derecho de la pila del PC, en botones, porque
                    // aqui no hay click derecho.  Encendido = relleno.
                    val r = item.recordar
                    if (onRecordar != null && r != null) {
                        Spacer(Modifier.height(4.dp))
                        androidx.compose.foundation.layout.FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            if (r.disparoMio) {
                                BotonRecordar(tr("Siempre s\u00ed"), r.decision == "ACCEPT") { onRecordar(r.llave, "siempreSi") }
                                BotonRecordar(tr("Siempre no"), r.decision == "DECLINE") { onRecordar(r.llave, "siempreNo") }
                            }
                            BotonRecordar(tr("No pararme por esto"), r.cediendo) { onRecordar(r.llave, "ceder") }
                        }
                    }
                    // La descripcion del motor puede ocupar toda la pantalla del movil.
                    // Su control queda antes del texto para poder recogerlo sin buscar el final.
                    if (item.texto.isNotBlank() && item.texto != item.fuente) {
                        androidx.compose.material3.TextButton(
                            onClick = { efectoAbierto = !efectoAbierto },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                            contentPadding = PaddingValues(horizontal = 2.dp),
                        ) {
                            Text(if (efectoAbierto) tr("Ocultar efecto") else tr("Ver efecto"),
                                color = Neo.Acento, fontSize = 11.sp)
                        }
                        if (efectoAbierto) {
                            Text(item.texto, color = Neo.TextoSuave,
                                style = TextStyle(fontSize = 10.sp, lineHeight = 13.sp))
                        }
                    }
                }
            }
        }
    }
}

/**
 * EL COMBATE, EMPAREJADO.  Quien ataca a quien y quien le sale al paso.
 *
 * **Es lo que faltaba para que el combate se entendiera.**  Las atacantes ya se
 * adelantaban y las bloqueadoras ya tenian el borde azul, pero cual bloquea a
 * cual no habia forma de saberlo - y eso es justo lo que hay que decidir
 * mientras el motor pide bloqueadores.  El escritorio lo dibuja con flechas
 * (`CombatOverlay`); entre dos franjas de una tablet no hay sitio para flechas,
 * asi que aqui se dice con las cartas pequenyas y una linea de texto.
 *
 * **Lo que no esta bloqueado se pinta en rojo y lo dice con la palabra**: es la
 * informacion que decide si recibes el golpe o no, y la que hay que ver sin
 * contar cartas.
 *
 * El orden es el que da el motor, que es el de declaracion.  No se reordena:
 * con bandas de ataque, el orden significa algo.
 */
@Composable
internal fun PanelDeCombate(combate: List<Enfrentamiento>, modifier: Modifier = Modifier) {
    val sinBloquear = combate.count { it.pasaSinBloquear }
    val corta = LocalPantallaCorta.current
    Column(
        modifier
            // Mas ancho que antes porque las baldosas lo son: el arte recortado
            // es apaisado (1,39) y a igual alto ocupa el doble de ancho que el
            // cromo.  Se paga en anchura, que en una tablet en horizontal es
            // justo lo que sobra (seccion 7.2), y se cobra en poder distinguir
            // que criatura esta bloqueando a cual.
            .width(if (corta) 250.dp else 300.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Neo.Panel.copy(alpha = 0.95f))
            .border(1.dp, Neo.Peligro.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .padding(10.dp),
    ) {
        Text(
            tr("COMBATE"),
            color = Neo.Peligro,
            style = TextStyle(
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                fontFamily = FontFamily.Monospace,
            ),
        )
        if (sinBloquear > 0) {
            Text(
                if (sinBloquear == 1) tr("1 pasa sin bloquear") else tr("{0} pasan sin bloquear", sinBloquear),
                color = Neo.Peligro,
                style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
            )
        }
        Spacer(Modifier.height(6.dp))
        // Se desplaza: un ataque masivo son quince criaturas, y el panel no
        // puede crecer hasta taparlo todo.
        LazyColumn(Modifier.heightIn(max = 190.dp)) {
            items(combate, key = { it.atacante.id }) { e ->
                Row(
                    Modifier.padding(vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CartaDeCombate(e.atacante, Neo.Peligro)
                    Spacer(Modifier.width(5.dp))
                    if (e.bloqueadores.isEmpty() && e.yaBloqueada) {
                        // Su bloqueador ha muerto, pero sigue bloqueada: no
                        // pega (decision 187).
                        Text(
                            tr("bloqueada: su bloqueador ya no está"),
                            color = Neo.TextoSuave,
                            maxLines = 2,
                            modifier = Modifier.weight(1f),
                            style = TextStyle(fontSize = 10.sp),
                        )
                    } else if (e.bloqueadores.isEmpty()) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                tr("sin bloquear"),
                                color = Neo.Peligro,
                                maxLines = 1,
                                style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                            )
                            Text(
                                // A quien va el golpe.  Con un planeswalker o
                                // una batalla en la mesa esto deja de ser
                                // evidente, y ahi es donde mas se agradece.
                                "a " + e.defensor,
                                color = Neo.TextoSuave,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                style = TextStyle(fontSize = 9.sp),
                            )
                        }
                    } else {
                        Text(
                            "x",
                            color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 11.sp),
                        )
                        Spacer(Modifier.width(5.dp))
                        Row(
                            Modifier.weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            // Dos en pantalla corta y tres en tablet: es lo que
                            // cabe con la baldosa apaisada.  Lo que no cabe se
                            // cuenta, que es mejor que dibujar medio bloqueador.
                            val caben = if (corta) 2 else 3
                            e.bloqueadores.take(caben).forEach { b ->
                                CartaDeCombate(b, Neo.Acento)
                            }
                            if (e.bloqueadores.size > caben) {
                                Text(
                                    "+" + (e.bloqueadores.size - caben),
                                    color = Neo.TextoSuave,
                                    style = TextStyle(fontSize = 9.sp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Una carta dentro del panel de combate: su arte, su marco y su fuerza.
 *
 * Diminuta y aun asi ampliable con la pulsacion larga, que es la misma regla
 * que en el resto de la mesa: **cualquier carta que se vea se puede leer**.
 *
 * ⚠️ **Y es el ARTE RECORTADO, no el cromo encogido.**  Aqui no hay nombre - no
 * cabe -, asi que reconocer la criatura depende **solo** del dibujo, y a 34 dp
 * el escaneo entero es el marco, el recuadro de reglas y el pie: o sea nada.
 * Es la misma cuenta de la decision 73 un tamanyo mas abajo, y por eso la
 * baldosa tambien es apaisada: el arte de una carta de Magic lo es, y meterlo
 * en una huella de 5:7 obligaria a recortarle los lados justo cuando es lo
 * unico que queda.
 */
@Composable
private fun CartaDeCombate(c: CardOnTable, marco: Color) {
    val recorte = arteDeMesa(c.carta.imageKey)
    val alto = if (LocalPantallaCorta.current) 28.dp else 34.dp
    Box(
        Modifier
            .height(alto)
            .aspectRatio(if (recorte != null) ARTE_PROPORCION else 5f / 7f)
            .clip(RoundedCornerShape(3.dp))
            .drawBehind {
                if (recorte == null) {
                    drawRect(brush = Mana.degradado(c.carta.colores, size.width, size.height, 0.55f))
                }
            }
            .border(1.dp, marco.copy(alpha = 0.8f), RoundedCornerShape(3.dp))
            .clickable { Zoom.mostrar(c.carta, c.enganchadas.map { it.carta }, estadoDe(c), elegibles = elegiblesEncima(c)) },
        contentAlignment = Alignment.BottomCenter,
    ) {
        if (recorte != null) {
            Image(
                painter = recorte,
                contentDescription = c.carta.nombre,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
            )
        }
        if (c.esCriatura) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(Neo.Mesa.copy(alpha = 0.8f)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    textoDeFuerza(c),
                    maxLines = 1,
                    softWrap = false,
                    style = TextStyle(
                        fontSize = 8.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    ),
                )
            }
        }
    }
}

/**
 * LAS CARTAS DE UN CAMPO, por las que se pasa deslizando al ampliar una
 * (decision 315).  Las pone [CampoDeJugador]: criaturas, el resto y tierras, una
 * por pila - diez fichas iguales se ven como una baldosa, y deslizar por las
 * diez seria ver diez veces la misma.  Vacia fuera de un campo (la zona de
 * mando, el combate): ahi se amplia la carta sola.
 */
internal val LocalSerieDeMesa = compositionLocalOf<List<CardOnTable>> { emptyList() }

/** Con «solo el arte», sin la tira del nombre sobre el dibujo (decision 436).  Lo pone la mesa. */
internal val LocalSinNombres = compositionLocalOf { false }

/** Con «Solo el arte», el nombre encima del dibujo y no sobre el (decision 596).  Lo pone la mesa. */
internal val LocalNombreEncima = compositionLocalOf { false }

/** Con «Solo el arte», el marco del color de la carta (decision 574). */
internal val LocalMarcoDeColor = compositionLocalOf { true }

/** La tira del nombre sobre las cartas de la mano (decision 627). */
internal val LocalNombresEnMano = compositionLocalOf { true }

/** La mano en abanico, o recta (`Ajustes.MANO_ABANICO`, decision 891). */
internal val LocalManoEnAbanico = compositionLocalOf { true }

/**
 * Amplia una carta de la mesa con las de su campo, cada una con lo que lleva
 * encima y como esta.  Si no esta en la serie (o va sola), como siempre.
 */
internal fun ampliarDeMesa(c: CardOnTable, serie: List<CardOnTable>) {
    val vistas = serie.filter { it.carta.nombre.isNotBlank() }
    val i = vistas.indexOfFirst { it.id == c.id }
    if (i < 0 || vistas.size < 2) {
        Zoom.mostrar(c.carta, c.enganchadas.map { it.carta }, estadoDe(c), elegibles = elegiblesEncima(c),
            conContadores = c.contadores, conMutadas = c.mutadas.map { it.carta })
        return
    }
    Zoom.mostrarEnSerieDeMesa(
        vistas.map { it.carta }, i,
        encimaPara = { k -> vistas[k].enganchadas.map { it.carta } },
        estadoPara = { k -> estadoDe(vistas[k]) },
        elegiblesPara = { k -> elegiblesEncima(vistas[k]) },
        contadoresPara = { k -> vistas[k].contadores },
        mutadasPara = { k -> vistas[k].mutadas.map { it.carta } },
    )
}

/**
 * De lo que lleva encima, el id de lo que el motor te pide elegir ahora (null
 * lo demas): en la mesa asoman tres y el resto es un "+N", y desde la carta
 * ampliada se puede elegir cualquiera (decision 338).
 */
private fun elegiblesEncima(c: CardOnTable): List<Int?> =
    c.enganchadas.map { if (it.seleccionable) it.id else null }

/** Una carta de una zona abierta (cementerio, exilio...) con las demas de la zona. */
private fun ampliarEnZona(c: CardOnTable, zona: List<CardOnTable>) {
    val i = zona.indexOfFirst { it.id == c.id }
    if (i < 0) Zoom.mostrar(c.carta) else Zoom.mostrarEnSerieSinOcultas(zona.map { it.carta }, i)
}

/**
 * UNA CARTA MUY PEQUENYA, la que se ensenya al lado de una pregunta.
 *
 * Mismo razonamiento que en [CartaDeCombate] y que en la decision 73: a 48 dp
 * de alto el escaneo entero **no se lee** - la mitad es marco y recuadro de
 * reglas -, asi que se ensenya el **arte recortado**, que es lo unico que a ese
 * tamanyo sigue diciendo que carta es.  El nombre no hace falta: esta en el
 * renglon de al lado, que es la pregunta.
 *
 * Y si no hay escaneo se dibuja la carta entera, que es el respaldo de siempre
 * (decision 11): sin foto no hay arte que recortar, y nuestro dibujo al menos
 * trae el nombre escrito.
 */
@Composable
internal fun MiniCarta(c: CardBrief, alto: Dp) {
    val recorte = arteDeMesa(c.imageKey)
    if (recorte == null) {
        CardFace(c, Modifier.height(alto).clickable { Zoom.mostrar(c) }, esquina = 4.dp)
        return
    }
    Image(
        painter = recorte,
        contentDescription = c.nombre,
        modifier = Modifier
            .height(alto)
            .aspectRatio(ARTE_PROPORCION)
            .clip(RoundedCornerShape(4.dp))
            .brilloFoil(c.foil)
            .border(1.dp, Neo.Borde, RoundedCornerShape(4.dp))
            .clickable { Zoom.mostrar(c) },
        contentScale = ContentScale.Crop,
    )
}

/**
 * EL REGISTRO DE LA PARTIDA: todo lo que ha pasado, turno por turno.
 *
 * Nace de un problema real jugando, el mismo que en el escritorio: *"de repente
 * me han matado una criatura y no se ni como, porque va todo rapidisimo"*.
 * Cuando el rival hace algo a lo que no puedes responder, el motor **ni te da
 * prioridad**: la mesa cambia sola y no queda rastro de por que.
 *
 * Dos decisiones de presentacion, las dos copiadas del escritorio porque las
 * dos estan razonadas alli:
 *
 * - **Agrupado por turnos**, con su cabecera. Un rio de lineas sin cortes no se
 *   puede leer hacia atras, que es justo para lo que sirve esto.
 * - **Lo tuyo en otro color.** Lo que importa es lo que te toca a ti o a tus
 *   cartas, y tiene que saltar a la vista sin leerlo todo.
 *
 * Y el turno mas reciente va **arriba**: en una partida de Commander de
 * cuarenta turnos, abrir el registro y tener que bajar hasta el final para ver
 * lo ultimo es justo lo que esto evita.
 */
/**
 * El registro de siempre como texto, para el portapapeles (decision 625).  En
 * pantalla el turno mas reciente va arriba; copiado, en el orden en que paso,
 * que es como se lee en un mensaje.
 */
private fun textoParaCopiar(lineas: List<LineaDeRegistro>): String {
    val turnos = ArrayList<MutableList<LineaDeRegistro>>()
    for (l in lineas) {
        if (l.cabeceraDeTurno || turnos.isEmpty()) turnos.add(ArrayList())
        turnos.last().add(l)
    }
    return turnos.asReversed().flatten().joinToString("\n") { l ->
        if (l.cabeceraDeTurno) "\n== ${l.texto} ==" else l.texto
    }.trim()
}

/** "NeoForge log 2027-01-01 1254.txt": con los dos puntos no lo aceptan todas las tarjetas. */
private fun nombreDelRegistro(): String = "NeoForge log " +
    java.text.SimpleDateFormat("yyyy-MM-dd HHmm", java.util.Locale.ROOT).format(java.util.Date()) + ".txt"

@Composable
private fun PanelDeRegistro(lineas: List<LineaDeRegistro>, paraCopiar: String?, onCerrar: () -> Unit) {
    val corta = LocalPantallaCorta.current
    val portapapeles = androidx.compose.ui.platform.LocalClipboardManager.current

    BackHandler(enabled = Zoom.carta == null, onBack = onCerrar)

    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.88f))
            // Se cierra tocando fuera: aqui no hay ningun hilo del motor
            // esperando, solo estas mirando lo que ha pasado.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCerrar,
            ),
        contentAlignment = Alignment.Center,
    ) {
        // ESTRECHA (decision 693, Discord, 18-11-2026: "Game log in portrait no
        // good"): un movil de pie o plegado.  Ahi el 62% del ancho dejaba al
        // titulo sin sitio al lado de los dos botones y salia una letra por
        // linea.  De pie: casi todo el ancho, y los botones debajo del titulo.
        val estrecha = maxWidth < 600.dp
        Box(
            Modifier
                .padding(if (corta || estrecha) 12.dp else 24.dp)
                .fillMaxWidth(if (estrecha) 0.96f else if (corta) 0.92f else 0.75f)
                .clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Acento.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(if (corta) 12.dp else 18.dp),
        ) {
            Column(Modifier.fillMaxWidth()) {
                var fallo by remember { mutableStateOf<String?>(null) }
                // Debajo del titulo y no en el boton: asi no crece ni empuja a los demas.
                var guardado by remember { mutableStateOf<String?>(null) }
                var ultimoNombre by remember { mutableStateOf("") }
                val titulo: @Composable (Modifier) -> Unit = { m ->
                    Column(m) {
                        Text(
                            tr("Registro de la partida"),
                            color = Neo.Texto,
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            fallo?.let { tr("No se ha podido: {0}", it) } ?: guardado?.let { "\u2713  $it" } ?: tr("Lo m\u00e1s reciente, arriba. Lo tuyo, en color."),
                            color = if (fallo == null) Neo.TextoSuave else Neo.Aviso,
                            style = TextStyle(fontSize = 11.sp),
                        )
                    }
                }
                // El detallado se copia entero, para mandarlo con un
                // informe de fallo (decision 342).  Y el normal tambien
                // (decision 625, Discord: "android should have the option
                // to copy log too"): lo que se ve, en orden de partida.
                val texto = paraCopiar ?: textoParaCopiar(lineas)
                var copiado by remember { mutableStateOf(false) }
                // EN UN ARCHIVO (decision 962; Discord, 01-01-2027: *"the copy all
                // button doesn't really work for a longer game"*): lo que se copia
                // tiene tope en Android y una partida de treinta turnos lo pasa.
                val context = androidx.compose.ui.platform.LocalContext.current
                val textoAlDia by androidx.compose.runtime.rememberUpdatedState(texto)
                // En la Aventura no hay quien atienda el selector (decision 927): alli, solo compartir.
                val guardar = if (androidx.activity.compose.LocalActivityResultRegistryOwner.current == null) null
                else androidx.activity.compose.rememberLauncherForActivityResult(
                    androidx.activity.result.contract.ActivityResultContracts.CreateDocument("text/plain"),
                ) { uri ->
                    if (uri != null) {
                        forge.neo.android.engine.CompartirImagen.guardarTexto(context, textoAlDia, uri) {
                            fallo = it
                            guardado = if (it == null) ultimoNombre else null
                        }
                    }
                }
                val botones: @Composable () -> Unit = {
                    if (texto.isNotEmpty()) {
                        BotonPlano(
                            if (copiado) forge.neo.NeoText.get("log.copied") else tr("Copiar todo"),
                            onPulsar = {
                                runCatching { portapapeles.setText(androidx.compose.ui.text.AnnotatedString(texto)) }
                                    .onSuccess { copiado = true }
                                    .onFailure { fallo = it.message ?: it.javaClass.simpleName }
                            },
                        )
                        if (guardar != null) BotonPlano(
                            tr("Guardar"),
                            onPulsar = {
                                ultimoNombre = nombreDelRegistro()
                                runCatching { guardar.launch(ultimoNombre) }
                                    .onFailure { fallo = it.message ?: it.javaClass.simpleName }
                            },
                        )
                        BotonPlano(forge.neo.NeoText.get("replays.share"), onPulsar = {
                            forge.neo.android.engine.CompartirImagen.mandarTexto(context, texto, nombreDelRegistro()) { ok ->
                                fallo = if (ok) null else "-"
                            }
                        })
                    }
                    BotonPlano(tr("Cerrar"), onPulsar = onCerrar)
                }
                if (estrecha) {
                    titulo(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    androidx.compose.foundation.layout.FlowRow(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) { botones() }
                } else {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        titulo(Modifier.weight(1f))
                        botones()
                    }
                }
                Spacer(Modifier.height(10.dp))
                if (lineas.isEmpty()) {
                    Text(
                        tr("Todav\u00eda no ha pasado nada que contar."),
                        color = Neo.TextoSuave,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(vertical = 16.dp),
                    )
                } else {
                    LazyColumn(
                        Modifier.weight(1f, fill = false).fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        items(lineas.size) { i ->
                            val l = lineas[i]
                            if (l.cabeceraDeTurno) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(top = if (i == 0) 0.dp else 10.dp, bottom = 2.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(Neo.Acento.copy(alpha = 0.16f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp),
                                ) {
                                    Text(
                                        l.texto,
                                        color = Neo.Acento,
                                        style = TextStyle(
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                    )
                                }
                            } else {
                                // Decision 399: la carta de la linea delante, y
                                // los nombres de carta subrayados; tocar una u
                                // otro la amplia.
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (l.carta != null) {
                                        Box(Modifier.padding(start = 2.dp)) { MiniCarta(l.carta, 22.dp) }
                                    } else if (lineas.any { it.carta != null }) {
                                        Spacer(Modifier.width(24.dp))
                                    }
                                    val base = if (l.mia) Neo.Texto else Neo.TextoSuave
                                    val texto = if (l.trozos.isEmpty()) {
                                        androidx.compose.ui.text.AnnotatedString(l.texto)
                                    } else {
                                        androidx.compose.ui.text.buildAnnotatedString {
                                            for (t in l.trozos) {
                                                val carta = t.carta
                                                if (carta == null) {
                                                    append(t.texto)
                                                } else {
                                                    withLink(
                                                        androidx.compose.ui.text.LinkAnnotation.Clickable(
                                                            tag = carta.nombre,
                                                            styles = androidx.compose.ui.text.TextLinkStyles(
                                                                androidx.compose.ui.text.SpanStyle(
                                                                    color = Neo.Acento,
                                                                    textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
                                                                )
                                                            ),
                                                        ) { Zoom.mostrar(carta) }
                                                    ) { append(t.texto) }
                                                }
                                            }
                                        }
                                    }
                                    Text(
                                        texto,
                                        color = base,
                                        style = TextStyle(
                                            fontSize = 12.sp,
                                            lineHeight = 16.sp,
                                            fontWeight = if (l.mia) FontWeight.Medium else FontWeight.Normal,
                                        ),
                                        modifier = Modifier.padding(start = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * COMO ESTA UNA CARTA AHORA MISMO, en una linea.
 *
 * Es lo que se ensenya al ampliarla, y contesta la pregunta que uno se hace al
 * mirar una criatura en la mesa: *"por que pone 4/4 en la carta y aqui sale
 * 7/6"*.  Se monta aqui - en la capa de pintura - y no en el retrato porque es
 * puro texto para leer: el retrato ya trae los numeros sueltos, que es lo que
 * de verdad hay que pasar por la costura.
 */
private fun estadoDe(c: CardOnTable): String {
    val partes = ArrayList<String>(5)
    if (c.esCriatura) {
        partes += "" + c.fuerza + "/" + c.resistencia
        if (c.dano > 0) partes += tr("{0} de da\u00f1o (aguanta {1})", c.dano, c.resistencia - c.dano)
    }
    // Los que tienen nombre entero salen aparte, con lo que hacen (decision
    // 704); aqui solo los que no (de otra fuente).
    c.contadores.forEach { if (it.nombre.isBlank()) partes += it.texto.trim() }
    if (c.fueraDeFase) partes += tr("desplazada de fase: es como si no estuviera")
    if (c.girada) partes += tr("girada")
    if (c.enfermo) partes += forge.neo.NeoText.get("zoom.sick")
    if (c.atacando) {
        partes += if (c.bloqueadaPor == 0 && c.yaBloqueada) {
            tr("ataca a {0}, bloqueada: su bloqueador ya no está", c.ataca)
        } else if (c.bloqueadaPor == 0) {
            tr("ataca a {0}, sin bloquear", c.ataca)
        } else {
            tr("ataca a {0}, bloqueada por {1}", c.ataca, c.bloqueadaPor)
        }
    }
    if (c.bloqueando && c.bloqueaA.isNotBlank()) partes += tr("bloquea a {0}", c.bloqueaA)
    if (c.impuesto > 0) partes += tr("impuesto de comandante +{0}", c.impuesto)
    if (c.impuesto < 0) partes += forge.neo.NeoText.get("zone.commanderDiscount", -c.impuesto)
    // La etiqueta de lo elegido sale aqui con su rotulo (decision 335).
    c.marcadores.forEach { if (it != c.elegido) partes += it }
    partes += c.elegidoLineas
    // Lo que OTRAS cartas le hacen (decision 485, Discord: "cannot be
    // activated, source: Collector Ouphe"; y quien la provoca).  Se calcula
    // aqui, al ampliar, y no en cada refresco de la mesa.
    runCatching { forge.neo.card.AffectedBy.ofId(c.id) }.getOrDefault(emptyList())
        .forEach { partes += "⚠ " + forge.neo.card.AffectedBy.text(it) }
    if (c.emparejadaCon.isNotBlank()) partes += tr("emparejada con {0}", c.emparejadaCon)
    if (c.copiaDe.isNotBlank()) partes += tr("es una copia de {0}", c.copiaDe)
    if (c.exiliadaPor.isNotBlank()) partes += tr("la tiene exiliada {0}", c.exiliadaPor)
    if (c.seLlevoExiliado.isNotEmpty()) {
        partes += tr("tiene exiliado: {0}", c.seLlevoExiliado.joinToString(", "))
    }
    return partes.joinToString("  -  ")
}


@Composable
private fun Esperando(arrancando: Boolean) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (arrancando) tr("Repartiendo...") else tr("La mesa est\u00e1 vac\u00eda"),
                color = Neo.Texto,
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                // Barajar 2 x 100 cartas y resolver los mulligans de la IA
                // tarda unos segundos en una tablet. Decirlo evita que parezca
                // que no ha pasado nada.
                if (arrancando) tr("El juego est\u00e1 barajando y repartiendo las manos iniciales.")
                else tr("Si esto no cambia, la partida no ha llegado a arrancar."),
                color = Neo.TextoSuave,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun FinDePartida(
    ganador: String?,
    hasGanado: Boolean,
    onSalir: () -> Unit,
    partidoSigue: Boolean = false,
    numero: Int = 0,
    total: Int = 0,
    /** "Marcador: Ana 1 · IA-1 0" al mejor de 3 (decision 431), o null. */
    marcador: String? = null,
    /** Por que se ha acabado (decision 442), o null. */
    motivo: String? = null,
    /** Aparta el cartel para mirar la mesa (decision 590), o null. */
    onVerMesa: (() -> Unit)? = null,
    repeticion: Boolean = false,
) {
    var estadisticas by remember { mutableStateOf<List<String>?>(null) }
    BoxWithConstraints(
        Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = 0.86f)),
        contentAlignment = Alignment.Center,
    ) {
        // El alto que le toca al motivo (decision 775): un tercio de la
        // pantalla, entre 56 y 200 dp.  En un movil fino tumbado son ~110 dp
        // y el resto de frases se leen con su scroll; y si ni asi caben los
        // botones (letra del sistema enorme), se desplaza el cartel entero.
        val altoMotivo = (maxHeight * 0.33f).coerceIn(56.dp, 200.dp)
        // AQUI SI HAY FIESTA, y es el unico sitio de la mesa donde cabe.
        //
        // Durante la partida las particulas serian ruido encima de la
        // informacion (principio 3: si hay que tocar la mesa, la mesa se ve).
        // Cuando la partida ha TERMINADO no queda nada que leer debajo, asi que
        // es el unico momento en que un efecto puede no explicar nada y estar
        // bien igualmente.
        //
        // Y solo al ganar: celebrar una derrota es peor que no celebrar nada.
        if (hasGanado) {
            ParticleField(Modifier.fillMaxSize(), cuantas = 34, intensidad = 1f, semilla = 21)
        }
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                if (repeticion) forge.neo.NeoText.get("replay.finished") else tr("Partida terminada"),
                color = Neo.Texto,
                style = MaterialTheme.typography.titleLarge,
            )
            Spacer(Modifier.height(10.dp))
            // SIN GANADOR ES EMPATE (decision 579; r/forgeMTG, 29-10-2026: el
            // motor declara tablas con la pila pasada de 999 objetos, un disparo
            // obligatorio sin fin o todos perdiendo a la vez).  Como Forge
            // (`ViewWinLose.composeTitle`): su "It's a draw!", ya traducido, y
            // sin el verde de ganar.
            val empate = ganador.isNullOrBlank()
            Text(
                if (empate) {
                    runCatching { forge.util.Localizer.getInstance().getMessage("lblItsADraw") }
                        .getOrDefault(tr("Sin ganador"))
                } else {
                    tr("Gana {0}", ganador)
                },
                color = if (empate) Neo.Texto else Neo.Valido,
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
            )
            if (!marcador.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(marcador, color = Neo.Texto, style = MaterialTheme.typography.bodyMedium)
            }
            // POR QUE (decision 442, Discord: ganar con el rival a 22 vidas sin
            // saber por que; era el dano de comandante).  Desde la decision 775
            // cada frase lleva el turno y el ultimo golpe (Eliminations, del
            // jar) y en una mesa a cuatro son tres frases largas: con tope de
            // alto y su propio scroll, para que en horizontal no echen los
            // botones de la pantalla.  Corto, se ve igual que antes.
            if (!motivo.isNullOrBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(motivo, color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 520.dp).padding(horizontal = 16.dp)
                        .heightIn(max = altoMotivo).verticalScroll(rememberScrollState()))
            }
            if (partidoSigue) {
                // A MITAD DE UN PARTIDO (decision 313): "Volver" aqui cerraba el
                // partido sin ganador, y la Aventura lo cobraba como derrota
                // aunque acabaras de ganar al jefe.  Los textos son los del
                // escritorio (GameOverScreen), por el jar.
                Spacer(Modifier.height(6.dp))
                Text(
                    forge.neo.NeoText.get("over.gameProgress", numero, total),
                    color = Neo.TextoSuave,
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(24.dp))
                FilaDeFin {
                    // Rendirse a la izquierda y en pequenyo: no se deshace, y no
                    // puede estar donde va la inercia (principio 6b).
                    BotonPlano(forge.neo.NeoText.get("over.concede"), onPulsar = onSalir)
                    if (onVerMesa != null) {
                        BotonPlano(forge.neo.NeoText.get("overlay.peek"), onPulsar = onVerMesa)
                    }
                    BotonGrande(forge.neo.NeoText.get("over.continueMatch")) { forge.neo.android.engine.MatchHub.siguientePartida() }
                }
            } else {
                Spacer(Modifier.height(24.dp))
                FilaDeFin {
                    // LAS ESTADISTICAS (decision 402, Discord: "a post game
                    // review"), a la izquierda: lo secundario, como en el PC.
                    // En una repeticion no hay estadisticas: se cuentan
                    // escuchando la partida, y aqui no corre ninguna.
                    if (!repeticion) {
                        BotonPlano(forge.neo.NeoText.get("stats.button")) {
                            estadisticas = forge.neo.android.engine.MatchHub.estadisticas()
                        }
                    }
                    if (onVerMesa != null) {
                        BotonPlano(forge.neo.NeoText.get("overlay.peek"), onPulsar = onVerMesa)
                    }
                    BotonGrande(tr("Volver"), onPulsar = onSalir)
                }
            }
        }
        estadisticas?.let { lineas -> PanelDeEstadisticas(lineas) { estadisticas = null } }
    }
}

/**
 * Los botones del final, en una fila si caben.  En vertical no siempre: son tres
 * y el ultimo, «Siguiente partida», se salia de la pantalla (decision 827).
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FilaDeFin(botones: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        Modifier.padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) { botones() }
}

/** Las estadisticas de la partida (decision 402): las frases las hace el jar. */
@Composable
private fun PanelDeEstadisticas(lineas: List<String>, onCerrar: () -> Unit) {
    androidx.activity.compose.BackHandler(onBack = onCerrar)
    Box(
        Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = 0.7f)).clickable(onClick = onCerrar),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(16.dp)
                .widthIn(max = 560.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Borde, RoundedCornerShape(12.dp))
                .clickable(enabled = false) {}
                .padding(18.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(forge.neo.NeoText.get("stats.title"), color = Neo.Texto, style = MaterialTheme.typography.titleMedium)
            if (lineas.isEmpty()) {
                Text(forge.neo.NeoText.get("stats.none"), color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium)
            }
            lineas.forEach { l ->
                Text("•  " + l, color = Neo.Texto, style = MaterialTheme.typography.bodyMedium)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                BotonGrande(forge.neo.NeoText.get("common.close"), onPulsar = onCerrar)
            }
        }
    }
}

/**
 * UNA BALDOSA DE LA MESA: una carta, o una pila de fichas identicas.
 *
 * @param cara la que se dibuja y la que recibe el toque.  Con fichas
 *   indistinguibles da igual cual sea, que es justo lo que permite apilarlas.
 */
internal data class PilaDeMesa(
    val cara: CardOnTable,
    val cuantas: Int,
    /** Todas las cartas de la pila, la cara incluida.  Para abrirla: [AbanicoDePila]. */
    val todas: List<CardOnTable> = listOf(cara),
)

/**
 * AGRUPA LO INDISTINGUIBLE, como Arena y como el escritorio (`BattlefieldPane`).
 *
 * Es lo que evita que la mesa se inunde: once saprolings - o **diez Islas** -
 * son once baldosas identicas que empujan fuera de la fila todo lo que de
 * verdad hay que leer.
 *
 * ⚠️ **Antes solo se apilaban las FICHAS, y eso cambio el 12-09-2026.**  El
 * motivo de entonces era bueno - *"dos copias de la misma carta son dos
 * permanentes con su propia historia"* - pero esa historia, si existe, **se
 * ve**: la clave de agrupacion lleva dentro si esta girada, si esta enferma,
 * cuanto danyo tiene, sus contadores, lo que lleva enganchado y su combate. Si
 * dos baldosas coinciden en todo eso, no hay ninguna historia que distinguir:
 * son dos dibujos iguales ocupando el doble de sitio.
 *
 * Lo hizo urgente la baldosa nueva, que es un 55% mas ancha por ser legible:
 * sin apilar, diez tierras basicas se comian la fila entera.
 *
 * Lo que ataca o bloquea no se agrupa aunque sea indistinguible: en combate
 * cada criatura tiene su propio emparejamiento.
 *
 * @param permitido el ajuste de apilar fichas.  Ya NO se apaga al elegir:
 *   ver `claveDePila` (decision 464).
 */
internal fun apilarIguales(cartas: List<CardOnTable>, permitido: Boolean): List<PilaDeMesa> {
    // Las tierras por el mana que dan (decision 762) se apilan aunque
    // "Apilar las cartas iguales" este apagado, como en el escritorio.
    if (!permitido && cartas.none { it.pilaPorMana != null }) return cartas.map { PilaDeMesa(it, 1) }
    val fuera = ArrayList<PilaDeMesa>(cartas.size)
    // LinkedHashMap: el orden de la fila lo manda el motor y no se toca.
    val indicePorClave = LinkedHashMap<String, Int>()
    for (c in cartas) {
        val clave = if (permitido || c.pilaPorMana != null) claveDePila(c) else null
        if (clave == null) {
            fuera += PilaDeMesa(c, 1)
            continue
        }
        val donde = indicePorClave[clave]
        if (donde == null) {
            indicePorClave[clave] = fuera.size
            fuera += PilaDeMesa(c, 1)
        } else {
            val antes = fuera[donde]
            fuera[donde] = antes.copy(
                // Si "Auto" giraria alguna del monton, el monton lleva el
                // borde (decision 570).  Sin partirlo: partir la fila cada vez
                // que el dedo pasa a otra carta de la mano la haria bailar.
                cara = if (c.porPagar && !antes.cara.porPagar) antes.cara.copy(porPagar = true) else antes.cara,
                cuantas = antes.cuantas + 1,
                todas = antes.todas + c,
            )
        }
    }
    // Y CUANTAS del monton giraria "Auto" (decision 710): la cara lleva la
    // cuenta para pintar el "xN" ambar en medio.  Despues de agrupar, para no
    // tocar la clave: el monton no se parte al mover el dedo por la mano.
    // Tambien en las sueltas, con su "x1" (decision 712: Discord, 22-11-2026,
    // "counting above the lands that are about to be tapped"): la cuenta va
    // en la mesa y no hay tira encima de la carta.
    for (i in fuera.indices) {
        val p = fuera[i]
        val n = p.todas.count { it.porPagar }
        if (n > 0) fuera[i] = p.copy(cara = p.cara.copy(porPagar = true, porPagarEnPila = n))
    }
    return fuera
}

/**
 * La clave de agrupacion de una baldosa, o null si esta carta no se agrupa.
 *
 * **Lleva dentro todo lo que se ve.**  Esa es la garantia de que apilar no
 * esconde nada: si dos cartas dan la misma clave, sus dos baldosas se dibujan
 * exactamente igual.
 *
 * ⚠️ **`jugable` se agrupa sin mas, y `seleccionable` va DENTRO de la clave.**
 * "Jugable" es *podrias tocar esta* - y con cuatro Pantanos desgirados da igual
 * cual toques -.  "Seleccionable" es *el motor espera que elijas de estas*:
 * hasta el 22-10-2026 eso desapilaba la fila entera, y con trescientas fichas
 * eran trescientas baldosas de golpe (Discord: *"a way to have tokens not fan
 * out when selecting them as having a lot of them make the game crash"*).
 * Ahora la pila se queda, partida en elegibles y no elegibles (la ficha que
 * pide "sacrifica OTRA" es gemela de las demas), asi que tocarla es tocar una
 * que vale, y su "xN" deja elegir CUANTAS ([PanelDeAbanico]).  Decision 464.
 *
 * ⚠️ **Y `elegida` va DENTRO de la clave.**  Reportado en el escritorio el
 * 20-09-2026 con Clever Concealment: dos fichas iguales apiladas, convocar
 * pide girar dos, tocas la pila y solo entra **una** - la de delante, porque
 * tocar una pila manda siempre su primera carta y el motor ya la tenia.  La
 * segunda no habia forma de elegirla.  No basta con mirar `seleccionable`:
 * convocar no publica `setSelectables` (ver `CardOnTable.elegida`), lo unico
 * que hace es marcar lo elegido.  Con "ya elegida" en la clave, la pila **se
 * parte sola** en cuanto entra la primera - la elegida a un lado y la que
 * queda al otro - y la segunda se toca como cualquier otra carta.
 */
private fun claveDePila(c: CardOnTable): String? {
    if (c.atacando || c.bloqueando) return null
    if (c.enganchadas.isNotEmpty()) return null
    // Boca abajo no se agrupa: no sabemos que son, asi que no podemos afirmar
    // que sean iguales.
    if (c.bocaAbajo) return null
    // El tipo, los colores y el texto (decision 611, Discord: la Soldier artefacto
    // de Myrel se apilaba con la Soldier de Mobilize, mismo nombre y 1/1).
    // Con el ajuste, una tierra va por el mana que da y no por su nombre
    // (decision 762): un Forest y Khalni Garden en la misma pila.
    val quien = c.pilaPorMana?.let { "tierra|$it" }
        ?: (c.carta.nombre + "|" + c.fuerza + "/" + c.resistencia +
            "|" + c.carta.tipo + "|" + c.carta.colores + "|" + c.carta.texto)
    return quien + (if (Fantasmas.yaNoEsta(c.id)) "|se va" else "") +
        "|" + c.girada + "|" + c.enfermo + "|" + c.dano + "|" + c.fueraDeFase +
        "|" + c.elegida + "|" + c.seleccionable + "|" + c.apuntada + "|" + c.provocada +
        "|" + c.contadores.joinToString(",") { it.texto } +
        "|" + c.combate.joinToString(",") +
        // Y LO QUE LLEVA ATADO (decision 566, Discord con video: dos copias de
        // un mismo encantamiento, una con tu criatura exiliada debajo; apiladas,
        // tocar la pila mandaba siempre la de delante).  Lo exiliado, con quien
        // va emparejada, de que es copia, lo elegido y los marcadores del motor.
        "|" + c.atadas + "|" + c.emparejadaCon + "|" + c.copiaDe +
        "|" + c.elegido + "|" + c.marcadores.joinToString(",")
}


/**
 * ESCONDER LA INTERFAZ Y VOLVER A TRAERLA (pedido el 25-09-2026).
 *
 * Con la mesa llena, el aviso ("Te toca - Turno 21") y los botones ("Fin de
 * turno", "Pasar") se montan encima de tus artefactos de la derecha, y ahi es
 * justo donde estan los que quieres girar o activar.  Este boton esconde TODO
 * lo que no es la mesa - el aviso, los botones, las chapas de la pila y del
 * combate, la mano abierta - y el mismo boton lo trae de vuelta.
 *
 * Tres decisiones:
 *
 * - **Vive en la franja de la mano, al final, y no se va nunca.**  Es la unica
 *   forma de volver: si pudiera desaparecer, esconder la interfaz seria una
 *   trampa.  La franja de la mano esta FUERA del tablero, asi que el boton no
 *   tapa ninguna carta.
 * - **El motor sigue igual.**  No se pasa nada ni se contesta nada: solo se
 *   deja de pintar.  Las cartas se siguen tocando, y los dialogos del motor
 *   (elegir, pagar) salen encima como siempre, porque no viven aqui.
 * - **Nunca te deja sin saber que se espera de ti.**  Si el motor te pide
 *   ELEGIR algo (el objetivo de la habilidad que acabas de activar, a quien
 *   atacar), el aviso y su "Cancelar" vuelven solos mientras dura la pregunta,
 *   y al contestar se esconden otra vez (`sinInterfaz`).  Si solo espera un
 *   boton (Pasar, Fin de turno), el ojo se pone del color de aviso y late un
 *   punto.  Tocar la mano recogida tambien trae la interfaz de vuelta.
 */
@Composable
private fun BotonDeInterfaz(
    oculta: Boolean,
    teEspera: Boolean,
    modifier: Modifier = Modifier,
    onPulsar: () -> Unit,
) {
    val etiqueta = if (oculta) tr("Mostrar la interfaz") else tr("Esconder la interfaz")
    val tono = if (oculta) Neo.Aviso else Neo.TextoSuave
    Box(
        modifier
            .size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (oculta) Mana.mezcla(Neo.Aviso, 0.22f) else Neo.Panel.copy(alpha = 0.85f))
            .border(1.dp, if (oculta) Neo.Aviso else Neo.Borde, RoundedCornerShape(8.dp))
            .clickable(onClick = onPulsar)
            .semantics { contentDescription = etiqueta },
        contentAlignment = Alignment.Center,
    ) {
        // Un ojo: abierto con la interfaz a la vista, tachado escondida.
        Canvas(Modifier.size(20.dp)) {
            val w = size.width
            val h = size.height
            val grosor = w * 0.09f
            val ojo = androidx.compose.ui.graphics.Path().apply {
                moveTo(w * 0.05f, h * 0.5f)
                quadraticTo(w * 0.5f, h * 0.05f, w * 0.95f, h * 0.5f)
                quadraticTo(w * 0.5f, h * 0.95f, w * 0.05f, h * 0.5f)
                close()
            }
            drawPath(ojo, tono, style = Stroke(width = grosor))
            drawCircle(tono, radius = w * 0.13f, center = Offset(w * 0.5f, h * 0.5f))
            if (oculta) {
                drawLine(tono, Offset(w * 0.12f, h * 0.12f), Offset(w * 0.88f, h * 0.88f), strokeWidth = grosor)
            }
        }
        if (oculta && teEspera) {
            // Aqui dentro (decision 856): fuera corria toda la partida sin verse, y era
            // casi una quinta parte del trabajo de la interfaz.
            val alfa = rememberInfiniteTransition(label = "interfaz").animateFloat(
                initialValue = 0.35f, targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
                label = "interfaz-latido",
            )
            Box(
                Modifier.align(Alignment.TopEnd).padding(3.dp).size(7.dp)
                    .graphicsLayer { alpha = alfa.value }
                    .clip(CircleShape).background(Neo.Aviso),
            )
        }
    }
}

/** Un interruptor pequenyo del cajon de la pila (decision 152).  Encendido = relleno. */
@Composable
private fun BotonRecordar(texto: String, encendido: Boolean, onPulsar: () -> Unit) {
    Box(
        Modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(if (encendido) Neo.Valido.copy(alpha = 0.30f) else Color.Transparent)
            .border(1.dp, if (encendido) Neo.Valido else Neo.Borde, RoundedCornerShape(8.dp))
            .clickable(onClick = onPulsar)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            (if (encendido) "\u2713 " else "") + texto,
            color = if (encendido) Neo.Texto else Neo.TextoSuave,
            fontSize = 11.sp,
        )
    }
}

/** Donde puede ir el aviso de la mesa (decision 561). */
internal enum class HuecoDeAviso { ARRIBA, ABAJO, IZQUIERDA, RECOGIDO }

/**
 * Si las palabras de combate de la mesa van con el icono de Forge o con su
 * letra (decision 642).  La clave del escritorio (`keywordBadges`): alli
 * enciende o apaga los iconos; aqui, apagado, deja las letras de siempre.
 */
internal object IconosDeHabilidad {
    fun encendidos(): Boolean = runCatching {
        forge.neo.NeoSettings.getBool(forge.neo.NeoSettings.KEYWORD_BADGES, true)
    }.getOrDefault(true)
}


/**
 * LA TIRA DEL NOMBRE DEL COLOR DE LA CARTA, viva pero legible (decision 658).
 * Tanto color como se pueda con el nombre en blanco encima: las claras
 * (blanco, dorado, incoloro) se quedan mas cerca de la mesa, que si no el
 * nombre no se lee.
 */
internal fun tiraDeColor(mascara: Int): Color {
    val tinta = if (mascara == Mana.NEGRO) Mana.MarcoNegro else Mana.tinta(mascara)
    var t = 0.78f
    var c = lerp(Neo.Mesa, tinta, t)
    while (c.luminance() > 0.20f && t > 0.4f) {
        t -= 0.06f
        c = lerp(Neo.Mesa, tinta, t)
    }
    return c
}
