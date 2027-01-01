package forge.neo.android.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.QuestBridge

/**
 * TUS MAZOS DE LA QUEST, todos a la vista (decision 381).
 *
 * Discord, 16-10-2026: *"once you have multiple, just viewing one of them is a
 * process"*.  Antes esta pantalla era solo "elegir": tocar un mazo lo ponia EN
 * USO, y para mirar otro habia que elegirlo, editarlo y luego volver a elegir
 * el de antes.  Ahora es como el Forge de siempre y como el menu de mazos:
 *
 * - **Tocar un mazo lo SELECCIONA, no lo pone en uso.**  Brilla como el elegido
 *   del menu, y la barra de abajo dice que puedes hacer con el.
 * - **La barra de abajo**: "Usar este mazo" (la grande), "Ver y editar",
 *   "Duplicar" y, a la izquierda y lejos de la inercia, "Borrar".
 * - **Toque largo lee la carta**, el mismo gesto que en todas partes.
 *
 * Editar es seguro: el editor trabaja sobre una copia, y salir sin guardar no
 * toca nada.  Por eso "ver" y "editar" son el mismo boton.
 */
@Composable
internal fun QuestDecksScreen(
    mazos: List<QuestBridge.MazoBrief>,
    /**
     * El seleccionado, guardado FUERA: la pantalla sale de la composicion al
     * entrar en el editor, y al volver tiene que seguir en el que mirabas.
     */
    seleccion: String?,
    onSeleccionar: (String?) -> Unit,
    onUsar: (String) -> Unit,
    onEditar: (String) -> Unit,
    /** Duplica y devuelve el nombre de la copia (o null) para dejarla seleccionada. */
    onDuplicar: (String, (String?) -> Unit) -> Unit,
    onBorrar: (String) -> Unit,
    onNuevo: () -> Unit,
    onMontarAutomatico: () -> Unit,
    onVolver: () -> Unit,
    /**
     * Con que comandante montar (decision 474): los de tu coleccion, o null si
     * no se esta preguntando.  [onMontarCon] recibe la posicion, o null =
     * "Sorprendeme".
     */
    candidatos: List<CardBrief>? = null,
    onMontarCon: (Int?) -> Unit = {},
    onCancelarCandidatos: () -> Unit = {},
    /** Un mazo con dos sobres Jumpstart (decision 518): sus posiciones en la lista. */
    onMontarJumpstart: (Int, Int) -> Unit = { _, _ -> },
) {
    // Tus sobres Jumpstart apuntados (decision 518): el boton sale con dos o mas.
    var sobres by remember { mutableStateOf<List<QuestBridge.SobreJumpstart>>(emptyList()) }
    var eligiendoJumpstart by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(mazos.size) { QuestBridge.sobresJumpstart { sobres = it } }
    // Por NOMBRE y no por indice: la lista se rehace al volver del editor o al
    // duplicar, y un indice apuntaria a otro mazo.
    var aBorrar by remember { mutableStateOf<String?>(null) }
    val actual = mazos.firstOrNull { it.nombre == seleccion }
        ?: mazos.firstOrNull { it.elegido }
        ?: mazos.firstOrNull()

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = tr("Tus mazos"),
                subtitulo = if (mazos.size == 1) tr("1 mazo en esta campaña") else tr("{0} mazos en esta campaña", mazos.size),
                onVolver = onVolver,
            ) {
                BotonPlano(tr("Nuevo"), onPulsar = onNuevo)
                Spacer(Modifier.width(8.dp))
                BotonPlano(tr("Montar uno con lo que tengo"), onPulsar = onMontarAutomatico)
                if (sobres.size >= 2) {
                    Spacer(Modifier.width(8.dp))
                    BotonPlano(forge.neo.NeoText.get("quest.jumpstart.button")) { eligiendoJumpstart = true }
                }
            }

            if (mazos.isEmpty()) {
                Vacio(
                    tr("Todavía no has montado ninguno. Con «Montar uno con lo que tengo» el juego te arma uno jugable con tu colección."),
                    Modifier.weight(1f),
                )
            } else {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    // Como el menu de mazos: en pantalla corta manda el alto
                    // (carta 5:7 + dos lineas de nombre + margenes).
                    val corta = LocalPantallaCorta.current
                    val celda = if (!corta) 140.dp
                        else ((maxHeight - 24.dp - 46.dp) * 5f / 7f).coerceIn(78.dp, 140.dp)
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(minSize = celda),
                        contentPadding = PaddingValues(if (corta) 12.dp else 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(mazos, key = { it.nombre }) { m ->
                            BaldosaDeQuest(
                                mazo = m,
                                seleccionado = m.nombre == actual?.nombre,
                                onPulsar = { onSeleccionar(m.nombre) },
                            )
                        }
                    }
                }
                actual?.let { m ->
                    BarraDelMazo(
                        mazo = m,
                        onUsar = { onUsar(m.nombre) },
                        onEditar = { onEditar(m.nombre) },
                        onDuplicar = { onDuplicar(m.nombre) { copia -> if (copia != null) onSeleccionar(copia) } },
                        onBorrar = { aBorrar = m.nombre },
                    )
                }
            }
        }

        candidatos?.let { lista ->
            androidx.activity.compose.BackHandler(onBack = onCancelarCandidatos)
            Box(Modifier.fillMaxSize().background(Neo.Mesa).combinedClickable(onClick = {})) {
                Column(Modifier.fillMaxSize()) {
                    CabeceraDeModo(
                        titulo = tr("¿Con qué comandante?"),
                        subtitulo = tr("El juego monta el mazo con tu colección y te lo abre para retocarlo."),
                        onVolver = onCancelarCandidatos,
                    ) {
                        BotonPlano(tr("Sorpréndeme")) { onMontarCon(null) }
                    }
                    RejillaDeCartas(
                        cartas = lista,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        onTocar = { onMontarCon(it) },
                    )
                }
            }
        }

        aBorrar?.let { nombre ->
            Confirmacion(
                titulo = tr("¿Borrar el mazo «{0}»?", nombre),
                detalle = tr("Las cartas NO se pierden: en Quest el mazo es una lista sobre tu colección. Lo único que se deshace es el montaje."),
                aceptar = tr("Borrar"),
                onAceptar = { aBorrar = null; onSeleccionar(null); onBorrar(nombre) },
                onCancelar = { aBorrar = null },
            )
        }
        if (eligiendoJumpstart) {
            ElegirJumpstart(sobres, onCerrar = { eligiendoJumpstart = false }) { a, b ->
                eligiendoJumpstart = false
                onMontarJumpstart(a, b)
            }
        }
    }
}

/**
 * Una baldosa: la carta de portada, el nombre y los colores.  El seleccionado
 * brilla como el elegido del menu de mazos (halo del color del mazo, marco
 * dorado y el reflejo); el que esta EN USO lleva su pastilla verde, que es otra
 * cosa: puedes estar mirando uno y jugar con otro.
 */
@Composable
private fun BaldosaDeQuest(
    mazo: QuestBridge.MazoBrief,
    seleccionado: Boolean,
    onPulsar: () -> Unit,
) {
    val escala by animateFloatAsState(
        targetValue = if (seleccionado) 1.04f else 1f,
        animationSpec = tween(180),
        label = "escala",
    )
    Column(
        Modifier
            .scale(escala)
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onLongClick = { mazo.cara?.let { Zoom.mostrar(it) } },
                onClick = onPulsar,
            )
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.drawBehind {
                if (!seleccionado) return@drawBehind
                val centro = Offset(size.width / 2f, size.height / 2f)
                val radio = size.maxDimension * 0.62f
                drawCircle(brush = Mana.halo(mazo.colores, radio, centro), radius = radio, center = centro)
            }
        ) {
            CardFace(
                mazo.cara ?: CardBrief(nombre = mazo.nombre, tipo = tr("mazo sin cartas legibles")),
                Modifier.fillMaxWidth(),
                destacada = seleccionado,
            )
            if (seleccionado) Reflejo(Modifier.matchParentSize())
            if (mazo.elegido) {
                // Sobre el ARTE y no arriba del todo: ahi tapaba el nombre de
                // la carta.
                Etiqueta(tr("EN USO"), Neo.Valido,
                    Modifier.align(androidx.compose.ui.BiasAlignment(-1f, -0.15f)).padding(horizontal = 8.dp))
            }
            if (mazo.problema != null) {
                // Que no se puede jugar se ve sin seleccionarlo; el motivo, en
                // la barra de abajo.
                Etiqueta("!", Neo.Peligro,
                    Modifier.align(androidx.compose.ui.BiasAlignment(1f, -0.15f)).padding(horizontal = 8.dp))
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            mazo.nombre,
            color = if (seleccionado) Neo.Texto else Neo.TextoSuave,
            style = TextStyle(fontSize = 12.sp, fontWeight = if (seleccionado) FontWeight.SemiBold else FontWeight.Normal),
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(3.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IdentidadDeColor(mazo.colores, tamano = 11.dp)
            Spacer(Modifier.width(6.dp))
            Text("" + mazo.cartas, color = Neo.TextoSuave, style = TextStyle(fontSize = 10.sp))
        }
    }
}

/** Una pastilla sobre la esquina de la carta. */
@Composable
private fun Etiqueta(texto: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Neo.Mesa.copy(alpha = .88f))
            .border(1.dp, color, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(texto, color = color, style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold))
    }
}

/**
 * Lo que se hace con el mazo seleccionado.  "Usar" es la grande y la ultima;
 * "Borrar" la primera, lejos de ella (principio 6b del escritorio: lo que no
 * se deshace no va donde va la inercia).  Si ya esta en uso, "Usar" se queda
 * apagado diciendolo, en vez de desaparecer y hacer bailar la barra.
 */
@Composable
private fun BarraDelMazo(
    mazo: QuestBridge.MazoBrief,
    onUsar: () -> Unit,
    onEditar: () -> Unit,
    onDuplicar: () -> Unit,
    onBorrar: () -> Unit,
) {
    val usar = if (mazo.elegido) tr("En uso") else tr("Usar este mazo")
    val datos: @Composable () -> Unit = {
        Text(
            mazo.nombre,
            color = Neo.Texto,
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            IdentidadDeColor(mazo.colores, tamano = 12.dp)
            Spacer(Modifier.width(8.dp))
            Text(tr("{0} cartas", mazo.cartas), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
        }
        mazo.problema?.let {
            Text(it, color = Neo.Peligro, style = TextStyle(fontSize = 11.sp), maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
    if (LocalPantallaEstrecha.current) {
        Column(Modifier.fillMaxWidth().background(Neo.Panel).padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) { datos() }
                Spacer(Modifier.width(10.dp))
                BotonGrande(usar, habilitado = !mazo.elegido, onPulsar = onUsar)
            }
            FilaQueSalta(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                BotonPlano(tr("Ver y editar"), onPulsar = onEditar)
                BotonPlano(tr("Duplicar"), onPulsar = onDuplicar)
                BotonPlano(tr("Borrar"), onPulsar = onBorrar)
            }
        }
        return
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(Neo.Panel)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BotonPlano(tr("Borrar"), onPulsar = onBorrar)
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) { datos() }
        Spacer(Modifier.width(16.dp))
        BotonPlano(tr("Duplicar"), onPulsar = onDuplicar)
        Spacer(Modifier.width(10.dp))
        BotonPlano(tr("Ver y editar"), onPulsar = onEditar)
        Spacer(Modifier.width(12.dp))
        BotonGrande(usar, habilitado = !mazo.elegido, onPulsar = onUsar)
    }
}

/**
 * ELEGIR DOS SOBRES JUMPSTART (decision 518).  Los dos ultimos tocados son los
 * que valen: tocar un tercero suelta el primero.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun ElegirJumpstart(
    sobres: List<QuestBridge.SobreJumpstart>,
    onCerrar: () -> Unit,
    onMontar: (Int, Int) -> Unit,
) {
    var elegidos by remember { mutableStateOf(listOf<Int>()) }
    androidx.activity.compose.BackHandler(onBack = onCerrar)
    Box(
        Modifier.fillMaxSize().background(Neo.Mesa.copy(alpha = .8f))
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null, onClick = onCerrar,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier.padding(16.dp).widthIn(max = 640.dp).clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel).border(1.dp, Neo.Borde, RoundedCornerShape(14.dp))
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null, onClick = {},
                )
                .verticalScroll(androidx.compose.foundation.rememberScrollState())
                .padding(16.dp),
        ) {
            Text(forge.neo.NeoText.get("quest.jumpstart.title"), color = Neo.Texto, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(4.dp))
            Text(forge.neo.NeoText.get("quest.jumpstart.sub"), color = Neo.TextoSuave, fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                sobres.forEachIndexed { i, s ->
                    val marcado = i in elegidos
                    val forma = RoundedCornerShape(8.dp)
                    Text(
                        s.tema + "  \u00b7  " + forge.neo.NeoText.get("quest.jumpstart.cards", s.cartas),
                        color = if (marcado) Neo.Mesa else Neo.Texto,
                        fontSize = 12.sp,
                        modifier = Modifier.clip(forma)
                            .background(if (marcado) Neo.Acento else Neo.Mesa.copy(alpha = .5f))
                            .border(1.dp, if (marcado) Neo.Acento else Neo.Borde, forma)
                            .clickable {
                                elegidos = if (marcado) elegidos - i else (elegidos + i).takeLast(2)
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Row(Modifier.fillMaxWidth()) {
                BotonPlano(forge.neo.NeoText.get("common.cancel"), onPulsar = onCerrar)
                Spacer(Modifier.weight(1f))
                BotonGrande(forge.neo.NeoText.get("quest.jumpstart.build"), habilitado = elegidos.size == 2) {
                    onMontar(elegidos[0], elegidos[1])
                }
            }
        }
    }
}
