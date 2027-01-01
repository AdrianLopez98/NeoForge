package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.game.GameType
import forge.neo.NeoText
import forge.neo.android.engine.ConquestBridge
import forge.neo.android.engine.ConquestBridge.Pantalla
import forge.neo.android.engine.DeckEditorBridge
import forge.neo.android.engine.MatchHub
import kotlinx.coroutines.delay

/**
 * PLANAR CONQUEST (decision 870): el modo de conquistar planos de Forge, con la
 * logica del jar (la misma del escritorio, `NeoAppConquest`) y pantallas de
 * Compose.  Este fichero reparte; el mapa esta en [ConquestMapa], los premios en
 * [ConquestPremios] y lo demas en [ConquestPantallas].
 */
@Composable
fun ConquestFlow(onSalir: () -> Unit) {
    // Si Android ha rehecho la pantalla (decision 843), a donde estaba: vive en el puente.
    val volviendo = vuelveASuPartida("conquest")
    LaunchedEffect(Unit) {
        if (!volviendo) ConquestBridge.entrar(seguir = RetomarModo.tomar())
    }
    val pantalla = ConquestBridge.pantalla
    Apunta({
        when (pantalla) {
            Pantalla.CARGANDO, Pantalla.LISTA, Pantalla.NUEVA -> null
            else -> ConquestBridge.mapa?.v?.save()
        }
    }) { RetomarModo.dentro = it }

    /** Titulo, texto, boton de hacerlo y que hace. */
    var pregunta by remember { mutableStateOf<PreguntaDeConquista?>(null) }
    val preguntar: (PreguntaDeConquista) -> Unit = { pregunta = it }

    // La salida de cada pantalla: el boton de volver y el Atras de Android hacen lo mismo.
    val volver: () -> Unit = {
        when (pantalla) {
            Pantalla.CARGANDO, Pantalla.LISTA -> onSalir()
            Pantalla.NUEVA -> {
                val n = ConquestBridge.nueva
                when {
                    n != null && n.paso > 0 -> ConquestBridge.irAlPaso(n, n.paso - 1)
                    n == null || n.primera -> onSalir()
                    else -> ConquestBridge.lista()
                }
            }
            Pantalla.MAPA -> ConquestBridge.lista()
            Pantalla.CARTAS -> ConquestBridge.salirDeLaColeccion()
            Pantalla.GRUPO, Pantalla.ETER, Pantalla.PLANOS -> ConquestBridge.volverAlMapa()
            Pantalla.MAZO, Pantalla.MESA -> {}
        }
    }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        when (pantalla) {
            Pantalla.CARGANDO -> Column(Modifier.fillMaxSize()) {
                CabeceraDeModo(NeoText.get("menu.conquest"), onVolver = onSalir, compacta = true)
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Neo.Acento)
                }
            }
            Pantalla.LISTA -> ConquestLista(volver, preguntar)
            Pantalla.NUEVA -> ConquestBridge.nueva?.let { ConquestNueva(it, volver) }
            Pantalla.MAPA -> ConquestBridge.mapa?.let { ConquestMapa(it, volver) }
            Pantalla.MESA -> TableScreen(
                mesa = MatchHub.mesa,
                arrancando = MatchHub.arrancando,
                // Salir de la mesa CONCEDE.  Aqui perder no cuesta nada: la casilla sigue ahi.
                onSalir = { MatchHub.abandonar() },
                onTocarCarta = { MatchHub.tocarCarta(it) },
                onTocarJugador = { MatchHub.tocarJugador(it) },
                onOk = { MatchHub.pulsarOk() },
                onCancelar = { MatchHub.pulsarCancelar() },
                onAbrirZona = { j, z -> MatchHub.abrirZona(j, z) },
                onCerrarZona = { MatchHub.cerrarZona() },
                onCerrarZonaDelMotor = { MatchHub.cerrarZonaDelMotor() },
                onVerZonaDelMotor = { MatchHub.verZonaDelMotor(it) },
                onFijarParadas = { mias, rival -> MatchHub.fijarParadas(mias, rival) },
                onAlternarRegistro = { MatchHub.alternarRegistro() },
                onRecordarPila = { llave, que -> MatchHub.recordarDePila(llave, que) },
                onVerRival = { MatchHub.verRival(it) },
            )
            Pantalla.MAZO -> ConquestBridge.mazo?.let { ctx ->
                DeckEditorScreen(
                    abrir = { alListo ->
                        DeckEditorBridge.abrirConContexto(ctx, GameType.PlanarConquest, ctx.deck(), ctx.deck().name, alListo)
                    },
                    clave = ctx.deck().name,
                    onVolver = { ConquestBridge.salirDelMazo() },
                    onGuardado = { ConquestBridge.salirDelMazo() },
                    onBorrado = { ConquestBridge.salirDelMazo() },
                    // El mazo se llama como su comandante: es como Forge lo encuentra.
                    sePuedeBorrar = false,
                    sePuedeRenombrar = false,
                )
            }
            Pantalla.GRUPO -> ConquestBridge.grupo?.let { ConquestGrupo(it, volver) }
            Pantalla.CARTAS -> ConquestBridge.coleccion?.let { ConquestColeccion(it, volver, preguntar) }
            Pantalla.ETER -> ConquestBridge.eter?.let { ConquestEter(it, volver) }
            Pantalla.PLANOS -> ConquestBridge.planos?.let { ConquestPlanos(it, volver, preguntar) }
        }

        if (pantalla != Pantalla.MESA && pantalla != Pantalla.CARGANDO) Trabajando()

        if (pantalla == Pantalla.MAPA) {
            ConquestBridge.estadisticas?.let { ConquestEstadisticas(it) { ConquestBridge.estadisticas = null } }
            ConquestBridge.premios.firstOrNull()?.let { ConquestPremio(it) }
        }

        pregunta?.let { p ->
            Confirmacion(
                titulo = p.titulo, detalle = p.detalle, aceptar = p.aceptar,
                onAceptar = { pregunta = null; p.si() },
                onCancelar = { pregunta = null },
            )
        }
        ConquestBridge.aviso?.let { (titulo, texto) ->
            CuadroDeConquista {
                Text(titulo, color = Neo.Texto, style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold))
                Spacer(Modifier.height(10.dp))
                Text(texto, color = Neo.TextoSuave, style = TextStyle(fontSize = 14.sp), textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                BotonGrande(NeoText.get("rogue.ok")) { ConquestBridge.aviso = null }
            }
        }
    }

    // Siempre puesto: sin el, Atras en la mesa o en el editor cerraria la app.  Ahi
    // no hace nada: cada uno tiene su salida, que pregunta.
    BackHandler(enabled = Zoom.carta == null) {
        when {
            ConquestBridge.aviso != null -> ConquestBridge.aviso = null
            pregunta != null -> pregunta = null
            ConquestBridge.estadisticas != null -> ConquestBridge.estadisticas = null
            // Un premio se acaba con su boton: Atras no lo salta sin querer.
            ConquestBridge.premios.isNotEmpty() -> {}
            ConquestBridge.ocupado && pantalla != Pantalla.CARGANDO -> {}
            else -> volver()
        }
    }
}

internal class PreguntaDeConquista(val titulo: String, val detalle: String, val aceptar: String, val si: () -> Unit)

/** Una raya arriba si lo que se ha pedido tarda (cargar un plano nuevo, un par de segundos). */
@Composable
private fun Trabajando() {
    var tarda by remember { mutableStateOf(false) }
    val ocupado = ConquestBridge.ocupado
    LaunchedEffect(ocupado) {
        tarda = false
        if (ocupado) {
            delay(350)
            tarda = true
        }
    }
    if (tarda) LinearProgressIndicator(Modifier.fillMaxWidth(), color = Mana.Oro, trackColor = Color.Transparent)
}

/** Un cuadro centrado sobre lo de debajo, que no deja tocarlo. */
@Composable
internal fun CuadroDeConquista(ancho: Dp = 460.dp, contenido: @Composable () -> Unit) {
    Box(
        Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = 0.86f)).clickable(enabled = true, onClick = {}),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .padding(14.dp)
                .widthIn(max = ancho)
                .clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel)
                .border(1.dp, Mana.Oro.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 22.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) { contenido() }
    }
}

// ----------------------------------------------------------------------
// Piezas de todo el modo
// ----------------------------------------------------------------------

/** Los dibujos de linea del escritorio (`ConquestPage`, `ConquestRewards`), en su cuadro de 12x12. */
internal object IconosDeConquista {
    private fun leer(d: String): Path = PathParser().parsePathString(d).toPath()
    val GEMA = leer("M6 0 L11 4.2 L6 12 L1 4.2 Z M1 4.2 L11 4.2 M6 0 L4 4.2 L6 12 L8 4.2 Z")
    val EMBLEMA = leer("M1 12 L1 5.5 A5 5 0 0 1 11 5.5 L11 12 M6 4 L7 6.8 L6 10 L5 6.8 Z")
    val SOBRE = leer("M2 0 L10 0 L10 12 L2 12 Z M2 2.4 L10 2.4 M2 9.6 L10 9.6")
    val CAOS = leer("M6 0 L7.2 4.2 L11.4 3 L8.4 6 L11.4 9 L7.2 7.8 L6 12 L4.8 7.8 L0.6 9 L3.6 6 L0.6 3 L4.8 4.2 Z")
    val VISTO = leer("M1 6 L4.6 9.6 L11 2.4")

    val EMBLEMAS = Color(0xFFE3B954)
    val FRAGMENTOS = Color(0xFF6CC4E8)
}

/** Dibuja [icono] de [lado] px con su esquina en (0, 0). */
internal fun DrawScope.icono(icono: Path, lado: Float, color: Color, grosor: Float = 1.1f) {
    scale(lado / 12f, androidx.compose.ui.geometry.Offset.Zero) {
        drawPath(icono, color, style = Stroke(grosor, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable
internal fun Icono(dibujo: Path, color: Color, lado: Dp, grosor: Float = 1.1f) {
    Canvas(Modifier.size(lado)) {
        // Un dedo de margen: el trazo sale medio grosor por fuera.
        val m = size.width * 0.06f
        translate(m, m) { icono(dibujo, size.width - 2 * m, color, grosor) }
    }
}

/** Lo que llevas: emblemas y fragmentos. */
@Composable
internal fun Monedero(emblemas: Int, fragmentos: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Moneda(IconosDeConquista.EMBLEMA, IconosDeConquista.EMBLEMAS, emblemas, NeoText.get("conquest.emblems.tip"))
        Moneda(IconosDeConquista.GEMA, IconosDeConquista.FRAGMENTOS, fragmentos, NeoText.get("conquest.shards.tip"))
    }
}

/** En el escritorio lo que es sale al pasar el raton; aqui, al tocarla. */
@Composable
private fun Moneda(dibujo: Path, color: Color, cuanto: Int, que: String) {
    Row(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0x8C0B0E13))
            .border(1.dp, Neo.Borde, RoundedCornerShape(20.dp))
            .clickable { ConquestBridge.aviso = NeoText.get("menu.conquest") to que }
            .padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icono(dibujo, color, 14.dp)
        Spacer(Modifier.width(6.dp))
        Text(miles(cuanto), color = color, maxLines = 1, softWrap = false,
            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold))
    }
}

/** El recorte del dibujo de una carta, llenando su hueco.  Sin foto aun, un fondo liso. */
@Composable
internal fun Recorte(clave: String, modifier: Modifier = Modifier, alfa: Float = 1f) {
    val pintor = arteDeMesa(clave)
    Box(modifier.background(Brush.linearGradient(listOf(Color(0xFF2B3645), Color(0xFF171E28))))) {
        if (pintor != null) {
            Image(pintor, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alpha = alfa)
        }
    }
}

/** El sitio donde estas, de fondo de la pantalla y muy apagado. */
@Composable
internal fun FondoDeConquista(clave: String?, contenido: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize()) {
        if (!clave.isNullOrBlank()) {
            Recorte(clave, Modifier.fillMaxSize(), alfa = 0.55f)
            Box(Modifier.fillMaxSize().background(
                Brush.verticalGradient(listOf(Neo.Mesa.copy(alpha = 0.80f), Neo.Mesa.copy(alpha = 0.93f)))))
        }
        contenido()
    }
}

/** La barra de abajo: lo secundario a la izquierda y la principal a la derecha; de pie, en dos filas. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun PieDeConquista(secundario: @Composable RowScope.() -> Unit = {}, principal: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().background(Neo.Panel).padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilaQueSaltaFila(Modifier.weight(1f), alFinal = false) { secundario() }
        Spacer(Modifier.width(8.dp))
        principal()
    }
}
