package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.LimitedBridge
import forge.neo.android.engine.SerieBridge

/**
 * LAS PANTALLAS DEL LIMITADO.
 *
 * Tres, y ni una mas de momento: **la lista de eventos**, **crear uno** y **el
 * evento en marcha**.  El constructor de mazo no esta aqui porque ya existe
 * (`DeckEditorScreen`).  Desde el 23-09-2026 el mazo sale **vacio**, como en el
 * Forge de PC: lo monta el jugador, o "Montar solo" en el editor
 * (`LimitedAutoBuild`).  La excepcion es Jumpstart, cuyos dos sobres ya son el
 * mazo.
 *
 * Todo lo que sabe de limitado - abrir sobres, montar el pool, generar los siete
 * rivales, llevar el marcador - vive en `forge.neo.draft` del escritorio y se
 * referencia tal cual. Aqui solo se pinta.
 */

// ---------------------------------------------------------------------------
// La lista de eventos
// ---------------------------------------------------------------------------

@Composable
fun LimitadoListaScreen(
    titulo: String,
    /**
     * Los dos modos comparten pantalla porque comparten evento, pero **no
     * comparten como se entra**: en uno te dan seis sobres y en el otro pasas
     * tres. Una pantalla de draft que diga "seis sobres" esta mintiendo.
     */
    esDraft: Boolean,
    eventos: List<LimitedBridge.Evento>,
    cargando: Boolean,
    onNuevo: () -> Unit,
    onAbrir: (LimitedBridge.Evento) -> Unit,
    onBorrar: (LimitedBridge.Evento) -> Unit,
    onRenombrar: (LimitedBridge.Evento, String) -> Unit,
    onVolver: () -> Unit,
    /** El reto del dia (decision 918), solo con los drafts. */
    onRetoDiario: () -> Unit = {},
    /** Las series expansion a expansion (decision 907), solo con los sellados. */
    series: List<SerieBridge.Serie> = emptyList(),
    onAbrirSerie: (SerieBridge.Serie) -> Unit = {},
) {
    BackHandler(onBack = onVolver)
    // Decision 323: renombrar y borrar desde la lista, cualquier evento.
    var renombrando by remember { mutableStateOf<LimitedBridge.Evento?>(null) }
    var borrando by remember { mutableStateOf<LimitedBridge.Evento?>(null) }
    var verTerminados by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 10, intensidad = 0.3f)

        Column(Modifier.fillMaxSize()) {
            // En vertical, el titulo arriba y lo demas debajo (decision 281).
            CabeceraAdaptable(
                Modifier
                    .fillMaxWidth()
                    .background(Neo.Panel)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                inicio = {
                BotonPlano(tr("< Volver"), onPulsar = onVolver)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(titulo, color = Neo.Texto, style = MaterialTheme.typography.titleLarge)
                    Text(
                        // Sin "dos derrotas y se acaba": eso es el modo Arena,
                        // apagado de fabrica y sin casilla en Android.  Aqui
                        // se juega contra los siete, como en el Forge de PC.
                        if (esDraft) {
                            // Un cubo puede ser de dos a ocho (decision 826).
                            forge.neo.NeoText.get("draftNew.subtitle")
                        } else {
                            tr("Seis sobres, un pool y siete rivales con el suyo. Juegas contra los siete, ganes o pierdas.")
                        },
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 12.sp),
                    )
                }
                },
            ) {
                if (esDraft) {
                    BotonPlano(forge.neo.NeoText.get("draft.daily"), onPulsar = onRetoDiario)
                    Spacer(Modifier.width(10.dp))
                }
                BotonGrande(if (esDraft) tr("Draftear") else tr("Abrir sobres"), onPulsar = onNuevo)
            }

            if (cargando) {
                Centrado(tr("Leyendo tus eventos..."))
                return@Column
            }
            if (eventos.isEmpty() && series.isEmpty()) {
                if (esDraft) {
                    Centrado(
                        tr("Todav\u00eda no has drafteado nada."),
                        tr("Dale a \u00abDraftear\u00bb: eliges una expansi\u00f3n o un cubo, y pasas tres sobres con siete rivales que eligen a la vez que t\u00fa. Al acabar montas tu mazo con lo que hayas cogido y te enfrentas a lo que se llevaron ellos."),
                    )
                } else {
                    Centrado(
                        tr("Todav\u00eda no has abierto ning\u00fan sellado."),
                        tr("Dale a \u00abAbrir sobres\u00bb: eliges una expansi\u00f3n, se abren seis, montas tu mazo con lo que salga y se preparan siete rivales con pools del mismo tama\u00f1o."),
                    )
                }
                return@Column
            }

            // LOS TERMINADOS, JUNTOS Y PLEGADOS AL FINAL (decision 705; Discord,
            // 20-11-2026: *"store completed events together in a folder or to
            // at least reverse the order of the list?"*).  Sin ninguno en
            // curso, abiertos: si no, la lista saldria vacia.
            val enCurso = eventos.filter { !it.eliminado && !it.completado }
            val terminados = eventos.filter { it.eliminado || it.completado }
            val abiertos = verTerminados || enCurso.isEmpty()
            LazyColumn(
                Modifier.fillMaxSize().padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(series, key = { "serie:" + it.id }) { s -> FilaDeSerie(s) { onAbrirSerie(s) } }
                items(enCurso, key = { it.nombre }) { e ->
                    FilaDeEvento(e, { onAbrir(e) }, { renombrando = e }, { borrando = e })
                }
                if (terminados.isNotEmpty()) {
                    item(key = "+terminados") {
                        BotonPlano(
                            (if (abiertos) "\u25be  " else "\u25b8  ") +
                                forge.neo.NeoText.get("events.finished", terminados.size),
                            modifier = Modifier.padding(top = if (enCurso.isEmpty()) 0.dp else 8.dp),
                        ) { verTerminados = !abiertos }
                    }
                    if (abiertos) {
                        items(terminados, key = { it.nombre }) { e ->
                            FilaDeEvento(e, { onAbrir(e) }, { renombrando = e }, { borrando = e })
                        }
                    }
                }
            }
        }

        renombrando?.let { e ->
            DialogoDeNombre(
                titulo = tr("Ponle nombre a este evento"),
                inicial = e.etiqueta ?: e.titulo,
                marcador = tr("Por ejemplo, \"Goblins y dinosaurios\""),
                onCerrar = { renombrando = null },
                onAceptar = { texto, _ ->
                    renombrando = null
                    onRenombrar(e, texto)
                },
            )
        }
        // La grande es cancelar: se van el pool y los mazos de los rivales.
        borrando?.let { e ->
            Confirmacion(
                titulo = tr("\u00bfBorrar este evento?"),
                detalle = tr("Se borran \u00ab{0}\u00bb, tu pool y los mazos de los rivales. No se puede deshacer.", e.titulo),
                aceptar = tr("Borrar"),
                onAceptar = {
                    borrando = null
                    onBorrar(e)
                },
                onCancelar = { borrando = null },
            )
        }
    }
}

@Composable
private fun FilaDeEvento(
    e: LimitedBridge.Evento,
    onAbrir: () -> Unit,
    onRenombrar: () -> Unit,
    onBorrar: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Neo.Panel.copy(alpha = 0.6f))
            .border(
                1.dp,
                if (e.terminado) Neo.Borde else Neo.Acento.copy(alpha = 0.5f),
                RoundedCornerShape(10.dp),
            )
            .clickable(onClick = onAbrir)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                // Decision 323: el nombre del jugador, los temas de Jumpstart o
                // el de siempre.
                e.titulo,
                color = Neo.Texto,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(3.dp))
            Text(
                // La expansion delante: cinco eventos llamados "Sellado 1..5"
                // no se distinguen en nada, y el pool de un limitado ES su
                // expansion.
                // "sin usar" y no "en el pool": el pool es la suma de las dos
                // mitades - en limitado el mazo y la banda son DISJUNTOS -, asi
                // que llamar pool a una de ellas hace que las cuentas no cuadren
                // delante del jugador.
                // Con nombre propio, los temas de Jumpstart siguen a la vista.
                // De una temporada (decision 771): "Temporada 1 · Draft 2 de 5".
                (e.temporada?.let { it.corta + "   -   " } ?: "") +
                    (if (e.etiqueta != null && e.temas != null) e.temas + "   -   " else "") +
                    (if (e.expansion.isBlank()) "" else e.expansion + "   -   ") +
                    tr("{0} en el mazo  -  {1} sin usar", e.cartasEnMazo, e.cartasEnPool),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Marcador(e)
        Spacer(Modifier.width(10.dp))
        // Decision 323: renombrar y borrar, terminado o no.  Hasta el
        // 12-10-2026 solo se podia borrar lo TERMINADO, y "desde dentro" no
        // habia forma (Discord: "you need to complete 7 matches to delete
        // it").  En un menu y no dos botones: en vertical la fila no da mas.
        Box {
            var menu by remember { mutableStateOf(false) }
            BotonPlano("\u22ee", onPulsar = { menu = true })
            DropdownMenu(
                expanded = menu,
                onDismissRequest = { menu = false },
                properties = androidx.compose.ui.window.PopupProperties(focusable = menuConFoco(menu) { menu = false }),
                modifier = Modifier.background(Neo.Panel),
            ) {
                DropdownMenuItem(
                    text = { Text(tr("Renombrar"), color = Neo.Texto) },
                    onClick = { menu = false; onRenombrar() },
                )
                DropdownMenuItem(
                    text = { Text(tr("Borrar"), color = Neo.Peligro) },
                    onClick = { menu = false; onBorrar() },
                )
            }
        }
    }
}

/**
 * EL MARCADOR: victorias, derrotas y cuantas quedan.
 *
 * En modo Arena las derrotas van con su tope al lado ("1/2") porque **dos
 * acaban con el evento**, y eso cambia como se juega la siguiente ronda.  Fuera
 * de Arena no hay tope: se juega contra los siete gane o pierda, y un "7/2"
 * (visto el 02-10-2026 tras siete derrotas) dice algo que no existe.  Por lo
 * mismo, una tanda acabada sin Arena es "terminado", no "completado" en verde:
 * con 0-7 no hay nada que celebrar.
 */
@Composable
private fun Marcador(e: LimitedBridge.Evento) {
    Column(horizontalAlignment = Alignment.End) {
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                "" + e.victorias,
                color = Neo.Valido,
                style = TextStyle(
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                ),
            )
            Text(
                " - ",
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 18.sp, fontFamily = FontFamily.Monospace),
            )
            Text(
                if (e.arena) "" + e.derrotas + "/" + e.derrotasParaAcabar else "" + e.derrotas,
                color = if (e.arena && e.derrotas >= e.derrotasParaAcabar) Neo.Peligro else Neo.Aviso,
                style = TextStyle(
                    fontSize = 26.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                ),
            )
        }
        Text(
            when {
                e.eliminado -> tr("eliminado")
                e.completado -> if (e.arena) tr("completado") else tr("terminado")
                else -> tr("quedan {0}", e.quedan)
            },
            color = when {
                e.eliminado -> Neo.Peligro
                e.completado && e.arena -> Neo.Valido
                else -> Neo.TextoSuave
            },
            style = TextStyle(fontSize = 10.sp),
        )
    }
}

// ---------------------------------------------------------------------------
// Abrir sobres
// ---------------------------------------------------------------------------

@Composable
fun SelladoNuevoScreen(
    expansiones: List<LimitedBridge.Expansion>,
    nombreSugerido: String,
    creando: Boolean,
    onCrear: (nombre: String, codigo: String, sobres: Int, mezcla: List<Pair<String, Int>>?, bloque: String?, commander: Boolean) -> Unit,
    onVolver: () -> Unit,
    bloques: List<LimitedBridge.Bloque> = emptyList(),
    jumpstarts: List<LimitedBridge.Jumpstart> = emptyList(),
    onCrearJumpstart: (nombre: String, codigo: String, tema1: String?, tema2: String?) -> Unit = { _, _, _, _ -> },
    /** Los cubos (decision 503): los de Forge y los importados de CubeCobra. */
    cubos: List<LimitedBridge.Cubo> = emptyList(),
    onRecargarCubos: (String?) -> Unit = {},
    onCrearCubo: (nombre: String, cubo: String, sobres: Int, commander: Boolean) -> Unit = { _, _, _, _ -> },
    /** Montar una serie expansion a expansion (decision 907). */
    onSerie: () -> Unit = {},
) {
    var elegida by remember(expansiones) { mutableStateOf(expansiones.firstOrNull()) }
    var cubo by remember { mutableStateOf<String?>(null) }
    // Un sellado de Commander (decision 913) pide mas sobres: los dice el jar.
    var commander by remember { mutableStateOf(forge.neo.android.engine.Pruebas.limitadoCommander) }
    var sobres by remember { mutableStateOf(if (commander) forge.neo.draft.NeoSealed.COMMANDER_BOOSTERS else 6) }
    var sobresAntes by remember { mutableStateOf(6) }
    var busqueda by remember { mutableStateOf("") }
    // Una expansion, una mezcla de varias, o un bloque (decision 179).
    var modo by remember { mutableStateOf(ModoDeSobres.UNA) }
    var mezcla by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var bloqueDeMezcla by remember { mutableStateOf<String?>(null) }
    // Jumpstart (decision 202): el producto, sus dos temas (null = al azar)
    // y que se esta eligiendo en la rejilla: 0 el producto, 1 o 2 ese sobre.
    var jsProducto by remember { mutableStateOf<LimitedBridge.Jumpstart?>(null) }
    var jsTema1 by remember { mutableStateOf<String?>(null) }
    var jsTema2 by remember { mutableStateOf<String?>(null) }
    var jsEligiendo by remember { mutableStateOf(0) }

    BackHandler(enabled = !creando, onBack = onVolver)

    val visibles = remember(expansiones, busqueda) {
        if (busqueda.isBlank()) expansiones
        else expansiones.filter {
            it.nombre.contains(busqueda, true) || it.codigo.contains(busqueda, true)
        }
    }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 10, intensidad = 0.3f)

        Column(Modifier.fillMaxSize()) {
            // En vertical, el titulo arriba y lo demas debajo (decision 281).
            CabeceraAdaptable(
                Modifier
                    .fillMaxWidth()
                    .background(Neo.Panel)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                inicio = {
                BotonPlano(tr("< Volver"), habilitado = !creando, onPulsar = onVolver)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        tr("De qu\u00e9 expansi\u00f3n"),
                        color = Neo.Texto,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        tr("{0} expansiones tienen sobre. Las m\u00e1s nuevas, primero.", expansiones.size),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 12.sp),
                    )
                }
                },
            ) {
                CampoDeTexto(
                    valor = busqueda,
                    modifier = Modifier.widthIn(min = 150.dp, max = 280.dp),
                    marcador = tr("Buscar expansi\u00f3n"),
                    onCambio = { busqueda = it },
                )
            }

            if (creando) {
                Centrado(
                    tr("Abriendo sobres..."),
                    tr("Se est\u00e1n abriendo los tuyos y los de los siete rivales. Todo lo que salga va a tu pool: el mazo lo montas t\u00fa, o con \u00abMontar solo\u00bb en el editor."),
                )
                return@Column
            }

            PestanyasDeSobres(modo, bloques.size, jumpstarts.size, cubos.size, onSerie) { modo = it }
            when (modo) {
                ModoDeSobres.CUBO -> EleccionDeCubo(
                    cubos = cubos,
                    busqueda = busqueda,
                    elegido = cubo,
                    onElegir = { cubo = it },
                    onCambio = { nuevo ->
                        if (nuevo != null) cubo = nuevo else if (cubos.none { it.nombre == cubo }) cubo = null
                        onRecargarCubos(nuevo)
                    },
                    modifier = Modifier.weight(1f),
                )
                ModoDeSobres.JUMPSTART -> EleccionDeJumpstart(
                    jumpstarts = jumpstarts,
                    busqueda = busqueda,
                    producto = jsProducto,
                    tema1 = jsTema1,
                    tema2 = jsTema2,
                    eligiendo = jsEligiendo,
                    onProducto = {
                        if (it != jsProducto) {
                            jsProducto = it
                            jsTema1 = null
                            jsTema2 = null
                        }
                    },
                    onEligiendo = { jsEligiendo = it },
                    onTema = { sobre, tema ->
                        if (sobre == 1) jsTema1 = tema else jsTema2 = tema
                        jsEligiendo = 0
                    },
                    modifier = Modifier.weight(1f),
                )
                ModoDeSobres.UNA -> RejillaDeExpansiones(
                    visibles = visibles,
                    elegida = elegida,
                    onElegir = { elegida = it },
                    modifier = Modifier.weight(1f),
                )
                ModoDeSobres.MEZCLA -> Column(Modifier.weight(1f)) {
                    BarraDeMezcla(mezcla, sobres) {
                        mezcla = it
                        if (it.isEmpty()) bloqueDeMezcla = null
                    }
                    RejillaDeExpansiones(
                        visibles = visibles,
                        elegida = null,
                        onElegir = { mezcla = anyadirSobre(mezcla, it.codigo, sobres) },
                        modifier = Modifier.weight(1f),
                        cuentas = mezcla.toMap(),
                    )
                }
                ModoDeSobres.BLOQUE -> RejillaDeBloques(
                    bloques = bloques,
                    busqueda = busqueda,
                    onElegir = { b ->
                        mezcla = LimitedBridge.repartoDeBloque(b.nombre, sobres)
                        bloqueDeMezcla = b.nombre
                        modo = ModoDeSobres.MEZCLA
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            val enCubo = modo == ModoDeSobres.CUBO
            val enMezcla = modo != ModoDeSobres.UNA && !enCubo
            val enJumpstart = modo == ModoDeSobres.JUMPSTART
            // En vertical (decision 281): lo que se va a abrir arriba, y los
            // sobres y "Abrir" debajo.  En una fila la frase salia palabra a
            // palabra.
            CabeceraAdaptable(
                Modifier
                    .fillMaxWidth()
                    .background(Neo.Panel)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                inicio = {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (enJumpstart) jsProducto?.let {
                            tr("{0}: {1} + {2}", it.nombre, jsTema1 ?: tr("Al azar"), jsTema2 ?: tr("Al azar"))
                        } ?: tr("Elige un Jumpstart")
                        else if (enCubo) (cubo ?: tr("Elige un cubo"))
                        else if (enMezcla) (if (mezcla.isEmpty()) tr("Elige expansiones") else etiquetaDe(mezcla))
                        else elegida?.nombre ?: tr("Elige una expansi\u00f3n"),
                        color = if (if (enJumpstart) jsProducto == null else if (enCubo) cubo == null else if (enMezcla) mezcla.isEmpty() else elegida == null)
                            Neo.TextoSuave else Neo.Texto,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (enJumpstart) tr("Dos sobres de Jumpstart ya son tu mazo. Los siete rivales abren dos temas al azar.")
                        else if (commander) forge.neo.NeoText.get("sealed.withCommander")
                        else tr("Se abrir\u00e1n {0} sobres para ti y los mismos para cada uno de los siete rivales.", sobres),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 11.sp),
                    )
                }
                },
            ) {
                Spacer(Modifier.width(16.dp))
                // Seis es el sellado de verdad.  Los otros dos estan por lo de
                // siempre: probar rapido (4) y un pool grande para trastear (8).
                // En Jumpstart siempre son dos: no se pregunta.
                if (!enJumpstart) listOf(4, 6, 8).forEach { n ->
                    // Con cuatro, a la mitad de los mazos de 60 les faltan cartas.
                    val vale = !commander || n >= forge.neo.draft.NeoSealed.DEFAULT_BOOSTERS
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (n == sobres) Neo.Acento else Neo.Mesa.copy(alpha = 0.7f))
                            .border(
                                1.dp,
                                if (n == sobres) Neo.Acento else Neo.Borde,
                                RoundedCornerShape(6.dp),
                            )
                            .clickable(enabled = vale) { sobres = n }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(
                            tr("{0} sobres", n),
                            color = if (n == sobres) Neo.Mesa else if (vale) Neo.Texto else Neo.TextoSuave.copy(alpha = 0.5f),
                            style = TextStyle(fontSize = 12.sp),
                        )
                    }
                    Spacer(Modifier.width(6.dp))
                }
                if (!enJumpstart) CasillaDeCubo(tr("Commander"), commander) { si ->
                    commander = si
                    if (si) {
                        sobresAntes = sobres
                        sobres = maxOf(sobres, forge.neo.draft.NeoSealed.COMMANDER_BOOSTERS)
                    } else {
                        sobres = sobresAntes
                    }
                }
                Spacer(Modifier.width(10.dp))
                BotonGrande(
                    tr("Abrir"),
                    habilitado = if (enJumpstart) jsProducto != null
                    else if (enCubo) cubo != null
                    else if (enMezcla) modo == ModoDeSobres.MEZCLA && totalDe(mezcla) == sobres else elegida != null,
                ) {
                    if (enJumpstart) jsProducto?.let { onCrearJumpstart(nombreSugerido, it.codigo, jsTema1, jsTema2) }
                    else if (enCubo) cubo?.let { onCrearCubo(nombreSugerido, it, sobres, commander) }
                    else if (enMezcla) onCrear(nombreSugerido, "", sobres, mezcla, bloqueDeMezcla, commander)
                    else elegida?.let { onCrear(nombreSugerido, it.codigo, sobres, null, null, commander) }
                }
            }
        }
    }
}

/**
 * LA REJILLA DE EXPANSIONES, compartida por el sellado y el draft.
 *
 * Las dos pantallas preguntan exactamente lo mismo - **de que set son los
 * sobres** - y la unica diferencia es cuantos se abren.  Dos copias de esto
 * serian dos sitios donde arreglar el dia que una expansion se pinte mal.
 */
@Composable
internal fun RejillaDeExpansiones(
    visibles: List<LimitedBridge.Expansion>,
    elegida: LimitedBridge.Expansion?,
    onElegir: (LimitedBridge.Expansion) -> Unit,
    modifier: Modifier = Modifier,
    /** En la mezcla (decision 179): cuantos sobres lleva cada expansion. */
    cuentas: Map<String, Int> = emptyMap(),
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(240.dp),
        modifier = modifier.fillMaxWidth().padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 14.dp),
    ) {
        items(visibles, key = { it.codigo }) { x ->
            val cuantos = cuentas[x.codigo] ?: 0
            val puesta = x.codigo == elegida?.codigo || cuantos > 0
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(
                        if (puesta) Neo.Acento.copy(alpha = 0.2f)
                        else Neo.Panel.copy(alpha = 0.5f)
                    )
                    .border(
                        if (puesta) 2.dp else 1.dp,
                        if (puesta) Neo.Acento else Neo.Borde,
                        RoundedCornerShape(8.dp),
                    )
                    .clickable { onElegir(x) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        x.nombre,
                        color = Neo.Texto,
                        style = TextStyle(fontSize = 13.sp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        x.codigo + (if (x.anyo > 0) "  -  " + x.anyo else ""),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 10.sp, fontFamily = FontFamily.Monospace),
                    )
                }
                if (cuantos > 0) {
                    Text("\u00d7" + cuantos, color = Neo.Acento,
                        style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold))
                }
            }
        }
    }
}

/**
 * JUMPSTART EN EL SELLADO (decision 202).
 *
 * Pedido en Discord el 02-10-2026: los Jumpstart de Forge, *"as their packs"*.
 * Primero se elige el producto (Jumpstart 2022, el de Avatar...) y luego, si
 * se quiere, el tema de cada uno de los dos sobres; lo que no se elige sale al
 * azar, como abrir un sobre de verdad.  El escritorio pregunta lo mismo con dos
 * desplegables; aqui, con 120 temas, una lista desplegable no se maneja con el
 * dedo, asi que tocar un sobre cambia la rejilla a sus temas y elegir uno
 * vuelve a la de productos.
 */
@Composable
internal fun EleccionDeJumpstart(
    jumpstarts: List<LimitedBridge.Jumpstart>,
    busqueda: String,
    producto: LimitedBridge.Jumpstart?,
    tema1: String?,
    tema2: String?,
    eligiendo: Int,
    onProducto: (LimitedBridge.Jumpstart) -> Unit,
    onEligiendo: (Int) -> Unit,
    onTema: (sobre: Int, tema: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        Text(
            tr("Cada sobre es un tema de unas 20 cartas con sus tierras, y los dos juntos ya son tu mazo de 40."),
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 12.sp),
            modifier = Modifier.padding(horizontal = 20.dp),
        )
        if (producto != null) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(1 to tema1, 2 to tema2).forEach { (n, tema) ->
                    val activo = eligiendo == n
                    Column(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (activo) Neo.Acento.copy(alpha = 0.2f) else Neo.Panel.copy(alpha = 0.6f))
                            .border(if (activo) 2.dp else 1.dp, if (activo) Neo.Acento else Neo.Borde, RoundedCornerShape(8.dp))
                            .clickable { onEligiendo(if (activo) 0 else n) }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Text(tr("Sobre {0}", n), color = Neo.TextoSuave, style = TextStyle(fontSize = 10.sp))
                        Text(
                            tema ?: tr("Al azar"),
                            color = Neo.Texto,
                            style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (n == 1) Spacer(Modifier.width(10.dp))
                }
            }
        }
        if (eligiendo == 0 || producto == null) {
            val visibles = if (busqueda.isBlank()) jumpstarts
            else jumpstarts.filter { it.nombre.contains(busqueda, true) || it.codigo.contains(busqueda, true) }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(240.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 10.dp),
            ) {
                items(visibles, key = { it.codigo + it.nombre }) { p ->
                    val puesto = p.codigo == producto?.codigo && p.nombre == producto.nombre
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (puesto) Neo.Acento.copy(alpha = 0.2f) else Neo.Panel.copy(alpha = 0.5f))
                            .border(if (puesto) 2.dp else 1.dp, if (puesto) Neo.Acento else Neo.Borde, RoundedCornerShape(8.dp))
                            .clickable { onProducto(p) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Text(p.nombre, color = Neo.Texto, style = TextStyle(fontSize = 13.sp),
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(
                            p.codigo + "  -  " + tr("{0} temas", p.temas.size),
                            color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 10.sp, fontFamily = FontFamily.Monospace),
                        )
                    }
                }
            }
        } else {
            val elegido = if (eligiendo == 1) tema1 else tema2
            // "Al azar" va primero, como una opcion mas: es la de abrir un sobre a ciegas.
            val temas = listOf<String?>(null) + producto.temas.filter {
                busqueda.isBlank() || it.contains(busqueda, true)
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(180.dp),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 10.dp),
            ) {
                // Sin clave: un nombre de tema repetido en blocks.txt tumbaria la rejilla.
                items(temas) { t ->
                    val puesto = t == elegido
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (puesto) Neo.Acento.copy(alpha = 0.2f) else Neo.Panel.copy(alpha = 0.5f))
                            .border(if (puesto) 2.dp else 1.dp, if (puesto) Neo.Acento else Neo.Borde, RoundedCornerShape(8.dp))
                            .clickable { onTema(eligiendo, t) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                t ?: tr("Al azar"),
                                color = if (t == null) Neo.Acento else Neo.Texto,
                                style = TextStyle(fontSize = 13.sp, fontWeight = if (t == null) FontWeight.Bold else FontWeight.Normal),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            // SUS COLORES (decision 697; Discord, 18-11-2026:
                            // *"add for each line of jumpstart deck the mana
                            // symbols of the colour/theme"*), como los de los
                            // mazos: dos temas hacen un mazo, y se ve si casan.
                            val colores = t?.let { producto.colores[it] } ?: 0
                            if (colores != 0) {
                                Spacer(Modifier.width(8.dp))
                                IdentidadDeColor(colores, tamano = 14.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// El evento en marcha
// ---------------------------------------------------------------------------

@Composable
fun LimitadoEventoScreen(
    evento: LimitedBridge.Evento,
    enMazo: List<CardBrief>,
    enPool: List<CardBrief>,
    onJugar: () -> Unit,
    onEditarMazo: () -> Unit,
    onVolver: () -> Unit,
    /** La casilla de jugar la tanda a partidas de cuatro (decision 689). */
    onACuatro: (Boolean) -> Unit = {},
    /** La casilla de jugar cada rival al mejor de 3 (decision 826). */
    onMejorDe3: (Boolean) -> Unit = {},
    /** Abrir el siguiente draft de la temporada (decision 771). */
    onSiguienteDeTemporada: () -> Unit = {},
    /** La clasificacion de la temporada (decision 771). */
    onClasificacion: () -> Unit = {},
    /** La imagen con el mazo y el resultado (decision 918). */
    onCompartir: () -> Unit = {},
) {
    var viendoPool by remember { mutableStateOf(false) }
    BackHandler(onBack = onVolver)

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 8, intensidad = 0.25f)

        Column(Modifier.fillMaxSize()) {
            // En vertical, el titulo arriba y lo demas debajo (decision 281).
            CabeceraAdaptable(
                Modifier
                    .fillMaxWidth()
                    .background(Neo.Panel)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                inicio = {
                BotonPlano(tr("< Volver"), onPulsar = onVolver)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        evento.titulo,
                        color = Neo.Texto,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        when {
                            evento.eliminado -> tr("Eliminado: dos derrotas.")
                            // Sin Arena se acaba al jugar contra todos, ganes
                            // o pierdas: con 0-7 un "Enhorabuena" es burla.
                            evento.completado && !evento.arena ->
                                tr("Tanda terminada: has jugado contra todos los rivales.")
                            evento.completado -> tr("Completado. Enhorabuena.")
                            // Contra QUIEN va la siguiente, no solo cuantas
                            // quedan: los siete rivales estan ordenados del
                            // peor al mejor (lo hace `rankAiDecks` al crear el
                            // evento), asi que saber por cual vas dice como de
                            // dura va a ser la ronda.
                            evento.aCuatro -> (if (evento.quedan == 1) tr("Queda una partida.")
                                else tr("Quedan {0} partidas.", evento.quedan)) +
                                (if (evento.siguienteRival.isBlank()) ""
                                else "   " + tr("Ahora toca {0}, y van del peor al mejor.", evento.siguienteRival))
                            else -> (if (evento.quedan == 1) tr("Queda un rival.")
                                else tr("Quedan {0} rivales.", evento.quedan)) +
                                (if (evento.siguienteRival.isBlank()) ""
                                // En un draft los rivales van por asiento, no
                                // del peor al mejor (eso es el sellado).
                                else if (evento.siguienteRival.contains("(")) "   " + tr("Ahora toca {0}.", evento.siguienteRival)
                                else "   " + tr("Ahora toca {0}, y van del peor al mejor.", evento.siguienteRival))
                        },
                        color = when {
                            evento.eliminado -> Neo.Peligro
                            evento.completado && evento.arena -> Neo.Valido
                            else -> Neo.TextoSuave
                        },
                        style = TextStyle(fontSize = 12.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                },
            ) {
                // La imagen (decision 918): aqui mientras se juega, y al acabar es el
                // boton grande de abajo (salvo en una temporada, que ahi va lo siguiente).
                if (evento.compartible && (!evento.terminado || evento.temporada != null)) {
                    BotonPlano(forge.neo.NeoText.get("draft.share"), onPulsar = onCompartir)
                    Spacer(Modifier.width(10.dp))
                }
                // El codigo para compartir estos sobres (decision 911): se copia de un toque.
                if (evento.codigo != null) {
                    BotonCodigo(evento.codigo, corto = true)
                    Spacer(Modifier.width(16.dp))
                }
                Marcador(evento)
            }

            // LA TEMPORADA (decision 771): de cual es, como vas, y la
            // clasificacion a un toque.
            evento.temporada?.let { t ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp),
                ) {
                    Text(
                        t.linea + (if (t.tuPuesto.isBlank()) "" else "  ·  " + t.tuPuesto),
                        color = Neo.Aviso,
                        style = TextStyle(fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    BotonPlano(forge.neo.NeoText.get("season.standings"), onPulsar = onClasificacion)
                }
            }
            // Un draft suelto tambien tiene la suya (decision 847). Con sitio, el
            // "al mejor de 3" va en su misma fila: en un movil tumbado, una fila
            // mas se comia el mazo de debajo.
            val mejorDe3Arriba = evento.puesto != null && evento.puedeMejorDe3 &&
                androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
            evento.puesto?.let { puesto ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp),
                ) {
                    if (mejorDe3Arriba) {
                        CasillaMejorDe3(evento, onMejorDe3)
                        Spacer(Modifier.width(24.dp))
                    }
                    Text(
                        puesto,
                        color = Neo.Aviso,
                        style = TextStyle(fontSize = 12.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Medium),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(10.dp))
                    BotonPlano(forge.neo.NeoText.get("draft.standings"), onPulsar = onClasificacion)
                }
            }

            // A PARTIDAS DE CUATRO (decision 689): en un Commander Draft y
            // antes de la primera partida, como el escritorio.
            if (evento.puedeACuatro) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .padding(horizontal = 20.dp)
                        .clickable { onACuatro(!evento.aCuatro) },
                ) {
                    androidx.compose.material3.Checkbox(
                        checked = evento.aCuatro,
                        onCheckedChange = { onACuatro(it) },
                    )
                    Text(
                        forge.neo.NeoText.get("draft.podMode"),
                        color = Neo.Texto,
                        style = TextStyle(fontSize = 14.sp),
                    )
                }
            }

            // AL MEJOR DE 3 (decision 826; Discord, 29-11-2026: "for 1v1 cube
            // draft, best of 3"), como el escritorio.
            if (evento.puedeMejorDe3 && !mejorDe3Arriba) {
                CasillaMejorDe3(evento, onMejorDe3, Modifier.padding(horizontal = 20.dp))
            }

            // El motivo va EN LA FILA solo si cabe de verdad (decision 620): las
            // pestanyas, sus 320 dp y los dos botones piden unos 900 dp.  Por
            // debajo, en una tablet pequenya o una ventana partida, iba en la
            // fila igual y aplastaba "Montar el mazo" hasta dejarlo sin texto;
            // ahora va en su propia linea, debajo.
            val motivoEnLaFila = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 900
            // En vertical salta (decision 281): las pestanyas, el motivo y los
            // dos botones no caben en una fila de un movil.
            FilaAdaptable(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                PestanyaDeLimitado(tr("Mi mazo ({0})", enMazo.size), !viendoPool) { viendoPool = false }
                Spacer(Modifier.width(8.dp))
                PestanyaDeLimitado(tr("Sin usar ({0})", enPool.size), viendoPool) { viendoPool = true }
                Spacer(Modifier.weight(1f))

                // POR QUE NO SE PUEDE JUGAR, delante del boton apagado.
                //
                // Un boton gris sin explicacion es la peor forma de decir que
                // no: con un mazo de 35 cartas el jugador ve "Jugar" apagado y
                // no tiene forma de saber que le faltan cinco.  El motivo lo da
                // el motor (`conformanceProblem`), el mismo juez que el editor.
                val porQueNo = evento.problema
                if (porQueNo != null && !evento.terminado && motivoEnLaFila) {
                    Text(
                        porQueNo,
                        color = Neo.Aviso,
                        style = TextStyle(fontSize = 12.sp),
                        maxLines = 2,
                        // Lo que SOBRE, hasta 320 dp, medido despues de los
                        // botones: un ancho fijo se media antes que ellos.
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false).widthIn(max = 320.dp),
                    )
                    Spacer(Modifier.width(12.dp))
                }

                // Con el mazo roto, MONTAR es lo que hay que pulsar: pasa a ser
                // el boton grande y "Jugar" se queda apagado detras.  Es el
                // principio de no dejar al jugador sin saber que se espera de
                // el: con los dos botones iguales, uno apagado y otro plano, no
                // hay nada que diga cual es el camino.
                if (evento.problema != null && !evento.terminado) {
                    BotonGrande(tr("Montar el mazo"), onPulsar = onEditarMazo)
                } else {
                    BotonPlano(tr("Montar el mazo"), onPulsar = onEditarMazo)
                }
                Spacer(Modifier.width(10.dp))
                // Jugar solo mientras el evento siga vivo Y el mazo sea legal:
                // un boton que arranca una ronda que el motor va a rechazar es
                // un boton que miente.
                val temporada = evento.temporada
                if (evento.terminado && temporada != null) {
                    // Tanda jugada en una temporada: lo siguiente es el
                    // siguiente draft (o, si era el ultimo, la clasificacion).
                    BotonGrande(
                        temporada.textoSiguiente,
                        onPulsar = if (temporada.puedeSiguiente) onSiguienteDeTemporada else onClasificacion,
                    )
                } else if (evento.terminado && evento.compartible) {
                    BotonGrande(forge.neo.NeoText.get("draft.share"), onPulsar = onCompartir)
                } else {
                    BotonGrande(
                        tr("Jugar la siguiente ronda"),
                        habilitado = evento.jugable,
                        onPulsar = onJugar,
                    )
                }
            }
            if (!motivoEnLaFila && !evento.terminado) {
                evento.problema?.let {
                    Text(
                        it,
                        color = Neo.Aviso,
                        style = TextStyle(fontSize = 12.sp),
                        modifier = Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                    )
                }
            }

            val cartas = if (viendoPool) enPool else enMazo
            if (cartas.isEmpty()) {
                Centrado(
                    if (viendoPool) tr("No te sobra ni una carta: est\u00e1n todas en el mazo.")
                    else tr("El mazo est\u00e1 vac\u00edo."),
                    // El motor lo da como "tendria que tener al menos 40 cartas": sin
                    // mayuscula ni punto, y pegado a la frase de detras se leia mal.
                    evento.problema?.let { comoFrase(it) + " " + tr("Usa \u00abMontar el mazo\u00bb.") }
                        ?: tr("Con el mazo vac\u00edo no se puede jugar: usa \u00abMontar el mazo\u00bb."),
                )
                return@Column
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(if (LocalPantallaCorta.current) 84.dp else 112.dp),
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 20.dp),
            ) {
                items(cartas.size) { i ->
                    val c = cartas[i]
                    CardFace(
                        c,
                        // Ampliada, se pasa a la de al lado deslizando (decision 315).
                        Modifier.fillMaxWidth().clickable { Zoom.mostrarEnSerie(cartas, i) },
                    )
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Piezas compartidas
// ---------------------------------------------------------------------------

@Composable
internal fun Centrado(titulo: String, detalle: String = "") {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(40.dp),
        ) {
            Text(titulo, color = Neo.Texto, style = MaterialTheme.typography.titleMedium)
            if (detalle.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    detalle,
                    color = Neo.TextoSuave,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.fillMaxWidth(0.92f).widthIn(max = 560.dp),
                )
            }
        }
    }
}

/**
 * Una pestanya del limitado.
 *
 * Con nombre propio y no `Pestanya` a secas porque el editor de mazos ya tiene
 * una suya, privada y con otro aspecto: dos funciones con el mismo nombre en el
 * mismo paquete son ambiguas aunque ninguna de las dos se equivoque.
 */
@Composable
internal fun PestanyaDeLimitado(texto: String, elegida: Boolean, onPulsar: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (elegida) Neo.Acento else Neo.Panel.copy(alpha = 0.6f))
            .border(1.dp, if (elegida) Neo.Acento else Neo.Borde, RoundedCornerShape(6.dp))
            .clickable(onClick = onPulsar)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(
            texto,
            color = if (elegida) Neo.Mesa else Neo.Texto,
            style = TextStyle(
                fontSize = 13.sp,
                fontWeight = if (elegida) FontWeight.Bold else FontWeight.Normal,
            ),
        )
    }
}

/** Una expansion, mezclar, o bloque (decision 179): comun al draft y al sellado. */
@Composable
internal fun PestanyasDeSobres(
    modo: ModoDeSobres,
    bloques: Int,
    jumpstarts: Int = 0,
    /** Solo el sellado la pasa (decision 503): -1, sin pestanya de cubos. */
    cubos: Int = -1,
    /** Solo el sellado: lleva a otra pantalla, por eso la flecha (decision 907). */
    onSerie: (() -> Unit)? = null,
    onModo: (ModoDeSobres) -> Unit,
) {
    // En vertical salta (decision 281): con Jumpstart son cuatro y no caben.
    FilaAdaptable(
        Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        PestanyaDeLimitado(tr("Una expansi\u00f3n"), modo == ModoDeSobres.UNA) { onModo(ModoDeSobres.UNA) }
        Spacer(Modifier.width(8.dp))
        PestanyaDeLimitado(tr("Mezclar"), modo == ModoDeSobres.MEZCLA) { onModo(ModoDeSobres.MEZCLA) }
        if (bloques > 0) {
            Spacer(Modifier.width(8.dp))
            PestanyaDeLimitado(tr("Bloque ({0})", bloques), modo == ModoDeSobres.BLOQUE) { onModo(ModoDeSobres.BLOQUE) }
        }
        // Solo el sellado los pasa (decision 202).
        if (jumpstarts > 0) {
            Spacer(Modifier.width(8.dp))
            PestanyaDeLimitado(tr("Jumpstart"), modo == ModoDeSobres.JUMPSTART) { onModo(ModoDeSobres.JUMPSTART) }
        }
        if (cubos >= 0) {
            Spacer(Modifier.width(8.dp))
            PestanyaDeLimitado(tr("Un cubo ({0})", cubos), modo == ModoDeSobres.CUBO) { onModo(ModoDeSobres.CUBO) }
        }
        if (onSerie != null) {
            Spacer(Modifier.width(8.dp))
            PestanyaDeLimitado(forge.neo.NeoText.get("series.new") + "  \u203a", false, onSerie)
        }
    }
}

/** Mayuscula al principio y punto al final, para pegarle otra frase detras. */
private fun comoFrase(texto: String): String {
    val t = texto.trim().replaceFirstChar { it.uppercase() }
    return if (t.isEmpty() || t.last() in ".!?") t else "$t."
}

/** La casilla de "al mejor de 3" (decision 826): en su fila o en la de la clasificacion (847). */
@Composable
private fun CasillaMejorDe3(
    evento: LimitedBridge.Evento,
    onMejorDe3: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.clickable { onMejorDe3(!evento.alMejorDe3) },
    ) {
        androidx.compose.material3.Checkbox(
            checked = evento.alMejorDe3,
            onCheckedChange = { onMejorDe3(it) },
        )
        Text(
            forge.neo.NeoText.get("draft.bo3"),
            color = Neo.Texto,
            style = TextStyle(fontSize = 14.sp),
        )
    }
}
