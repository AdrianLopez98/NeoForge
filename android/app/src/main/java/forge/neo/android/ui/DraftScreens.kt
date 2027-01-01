package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.draw.alpha
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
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

/**
 * EL DRAFT: elegir de que, y pasar sobres.
 *
 * Lo unico que faltaba del draft en este proyecto era esto, la pantalla. Todo
 * lo demas - montar los sobres, repartirlos entre ocho, hacer que los siete
 * rivales elijan a la vez que tu, montarles el mazo con lo que se llevaron -
 * son 31 clases de `forge.gamemodes.limited` que el motor tiene hechas desde
 * siempre, detras de una interfaz de cinco metodos, y `NeoDraft` del escritorio
 * ya las envuelve.
 *
 * Y una vez guardado, un draft **es un evento de limitado como el sellado**:
 * mismo marcador, mismos siete rivales, mismo editor, mismas pantallas. Por eso
 * aqui solo estan las dos que el sellado no tiene.
 */

// ---------------------------------------------------------------------------
// De que se draftea
// ---------------------------------------------------------------------------

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun DraftNuevoScreen(
    expansiones: List<LimitedBridge.Expansion>,
    cubos: List<LimitedBridge.Cubo>,
    empezando: Boolean,
    /** [temporada]: cuantos drafts tiene la temporada que empieza, o 0 si va suelto (decision 771). */
    onEmpezar: (codigoExpansion: String?, cubo: String?, mezcla: List<Pair<String, Int>>?, bloque: String?, opciones: forge.neo.draft.CubeOptions, temporada: Int, commander: Boolean) -> Unit,
    onVolver: () -> Unit,
    bloques: List<LimitedBridge.Bloque> = emptyList(),
    /** Importado o quitado un cubo (decision 503): volver a leer la lista. */
    onRecargarCubos: (String?) -> Unit = {},
    /** Empezar con el ultimo codigo leido (decision 911); si no se puede, contesta por que. */
    onEmpezarConCodigo: (onFallo: (String) -> Unit) -> Unit = {},
    /** Abrir ya en el reto del dia (decision 918). */
    alReto: Boolean = false,
    onEmpezarReto: (dia: java.time.LocalDate, onFallo: (String) -> Unit) -> Unit = { _, _ -> },
    /** Seguir con el que ya has drafteado hoy. */
    onAbrirReto: (String) -> Unit = {},
) {
    // EL RETO DEL DIA (decision 918): el mismo para todos. Va por delante de las
    // demas pestanyas: elegir cualquiera lo quita.
    var porReto by rememberSaveable { mutableStateOf(alReto) }
    var porCubo by remember { mutableStateOf(false) }
    // CON UN CODIGO (decision 911): los mismos sobres que otro, como en Ascenso.
    var porCodigo by rememberSaveable { mutableStateOf(false) }
    var codigo by rememberSaveable { mutableStateOf(forge.neo.android.engine.Pruebas.codigoDeDraft ?: "") }
    var leido by remember { mutableStateOf<LimitedBridge.CodigoDeDraft?>(null) }
    LaunchedEffect(codigo, porCodigo) {
        leido = null
        if (porCodigo && codigo.isNotBlank()) {
            // Un respiro: leerlo recorre los cubos, y se puede estar escribiendo.
            kotlinx.coroutines.delay(250)
            LimitedBridge.leerCodigo(codigo) { if (it.texto == codigo) leido = it }
        }
    }
    // El cubo como Commander Draft (decision 690; Discord, 17-11-2026: "is there
    // any way to play a commander cube?").  Solo en la pestanya de cubos.
    var cuboCommander by remember { mutableStateOf(false) }
    // Y una expansion o una mezcla, tambien (decision 913): lo que se va a abrir
    // lo cuenta la linea de abajo, que en un movil tumbado no sobra ni una fila.
    var pideCommander by rememberSaveable { mutableStateOf(forge.neo.android.engine.Pruebas.limitadoCommander) }
    // Jugadores de la mesa (0 = los del cubo) y sin basicas gratis (decision
    // 826; Discord, 29-11-2026: "desert cubes" y "twobert or similar cubes").
    var jugadoresCubo by rememberSaveable { mutableStateOf(0) }
    var sinBasicas by rememberSaveable { mutableStateOf(false) }
    // Una expansion, una mezcla de varias, o un bloque (decision 179).  Tres
    // sobres por jugador, como siempre.
    var modo by remember { mutableStateOf(ModoDeSobres.UNA) }
    var mezcla by remember { mutableStateOf<List<Pair<String, Int>>>(emptyList()) }
    var bloqueDeMezcla by remember { mutableStateOf<String?>(null) }
    val sobresDraft = 3
    var elegida by remember(expansiones) { mutableStateOf(expansiones.firstOrNull()) }
    var cubo by remember { mutableStateOf<String?>(null) }
    var busqueda by remember { mutableStateOf("") }
    // Tus vecinos del draft (decision 700): el dialogo, y para releer la linea al cerrarlo.
    var verVecinos by remember { mutableStateOf(false) }
    var vecinosVersion by remember { mutableStateOf(0) }
    // Una temporada (decision 771; Discord, 03-12-2026: "a ladder style mode"):
    // 0 es un draft suelto, como siempre.
    var temporada by rememberSaveable { mutableStateOf(0) }

    val fichaCubo = if (porCubo) cubos.firstOrNull { it.nombre == cubo } else null
    val enLaMesa = fichaCubo?.let {
        if (jugadoresCubo == 0) it.jugadores else jugadoresCubo.coerceAtMost(it.maximo)
    } ?: (VECINOS_RIVALES + 1)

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
                BotonPlano(tr("< Volver"), habilitado = !empezando, onPulsar = onVolver)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(tr("De qu\u00e9 draftear"), color = Neo.Texto, style = MaterialTheme.typography.titleLarge)
                    Text(
                        forge.neo.NeoText.get("draftNew.subtitle"),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 12.sp),
                    )
                }
                },
            ) {
                if (!empezando && !porCodigo && !porReto) {
                    CampoDeTexto(
                        valor = busqueda,
                        modifier = Modifier.widthIn(min = 150.dp, max = 280.dp),
                        marcador = if (porCubo) forge.neo.NeoText.get("sealed.search") else tr("Buscar expansi\u00f3n"),
                        onCambio = { busqueda = it },
                    )
                }
            }

            if (empezando) {
                Centrado(
                    tr("Montando los sobres..."),
                    forge.neo.NeoText.get("draftNew.subtitle"),
                )
                return@Column
            }

            // Salta si no cabe (decision 281), tumbado tambien: con la casilla de
            // Commander, en un movil pequenyo o en aleman se quedaba fuera (913).
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                PestanyaDeLimitado(tr("Una expansi\u00f3n ({0})", expansiones.size), !porReto && !porCodigo && !porCubo && modo == ModoDeSobres.UNA) {
                    porCubo = false
                    porCodigo = false
                    porReto = false
                    modo = ModoDeSobres.UNA
                }
                Spacer(Modifier.width(8.dp))
                PestanyaDeLimitado(tr("Mezclar"), !porReto && !porCodigo && !porCubo && modo == ModoDeSobres.MEZCLA) {
                    porCubo = false
                    porCodigo = false
                    porReto = false
                    modo = ModoDeSobres.MEZCLA
                }
                Spacer(Modifier.width(8.dp))
                if (bloques.isNotEmpty()) {
                    PestanyaDeLimitado(tr("Bloque ({0})", bloques.size), !porReto && !porCodigo && !porCubo && modo == ModoDeSobres.BLOQUE) {
                        porCubo = false
                        porCodigo = false
                        porReto = false
                        modo = ModoDeSobres.BLOQUE
                    }
                    Spacer(Modifier.width(8.dp))
                }
                // Siempre: aunque no hubiera ninguno, ahi se importan de
                // CubeCobra (decision 503).
                PestanyaDeLimitado(tr("Un cubo ({0})", cubos.size), porCubo && !porCodigo && !porReto) {
                    porCubo = true
                    porCodigo = false
                    porReto = false
                }
                Spacer(Modifier.width(8.dp))
                PestanyaDeLimitado(tr("Con un c\u00f3digo"), porCodigo && !porReto) { porCodigo = true; porReto = false }
                Spacer(Modifier.width(8.dp))
                PestanyaDeLimitado(forge.neo.NeoText.get("draft.daily"), porReto) { porReto = true }
                if (!porCodigo && !porCubo && !porReto) {
                    val yaLoEs = modo == ModoDeSobres.UNA && elegida?.deCommander == true
                    Spacer(Modifier.width(8.dp))
                    CasillaDeCubo(tr("Commander"), pideCommander || yaLoEs, habilitada = !yaLoEs) { pideCommander = it }
                }
            }

            if (porReto) {
                RetoDelDia(Modifier.weight(1f), onEmpezarReto, onAbrirReto)
                return@Column
            }

            // El codigo dice todo lo demas: ni vecinos, ni temporada, ni opciones.
            if (porCodigo) {
                ConUnCodigo(codigo, leido, Modifier.weight(1f)) { codigo = it }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .background(Neo.Panel)
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    BotonGrande(
                        forge.neo.NeoText.get("draft.seed.play"),
                        habilitado = leido != null && leido?.problema == null,
                    ) {
                        onEmpezarConCodigo { fallo -> leido = leido?.copy(lineas = emptyList(), problema = fallo) }
                    }
                }
                return@Column
            }

            // LA MESA DEL CUBO (decision 826): cuantos jugadores, hasta los que da
            // de si, y sin basicas gratis.  Con poco alto (un movil tumbado) va AL
            // LADO de la lista: debajo se la comia entera.
            val opcionesAlLado = androidx.compose.ui.platform.LocalConfiguration.current.let {
                it.screenHeightDp < 600 && it.screenWidthDp > it.screenHeightDp
            }
            val mesaDelCubo: @Composable (Modifier) -> Unit = { m ->
                fichaCubo?.let {
                    OpcionesDeCubo(
                        cubo = it,
                        jugadores = enLaMesa,
                        onJugadores = { n -> jugadoresCubo = n },
                        commander = cuboCommander,
                        // Commander pone sus basicas: no se juntan.
                        onCommander = { on -> cuboCommander = on; if (on) sinBasicas = false },
                        sinBasicas = sinBasicas,
                        onSinBasicas = { on -> sinBasicas = on; if (on) cuboCommander = false },
                        modifier = m,
                    )
                }
            }

            if (porCubo) Row(Modifier.weight(1f)) {
                // Con la barra de importar de CubeCobra (decision 503).
                EleccionDeCubo(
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
                if (opcionesAlLado) {
                    mesaDelCubo(Modifier.width(340.dp)
                        .verticalScroll(androidx.compose.foundation.rememberScrollState()))
                }
            } else when (modo) {
                ModoDeSobres.UNA -> RejillaDeExpansiones(
                    visibles = visibles,
                    elegida = elegida,
                    onElegir = { elegida = it },
                    modifier = Modifier.weight(1f),
                )
                ModoDeSobres.MEZCLA -> Column(Modifier.weight(1f)) {
                    BarraDeMezcla(mezcla, sobresDraft) {
                        mezcla = it
                        if (it.isEmpty()) bloqueDeMezcla = null
                    }
                    RejillaDeExpansiones(
                        visibles = visibles,
                        elegida = null,
                        onElegir = { mezcla = anyadirSobre(mezcla, it.codigo, sobresDraft) },
                        modifier = Modifier.weight(1f),
                        cuentas = mezcla.toMap(),
                    )
                }
                ModoDeSobres.BLOQUE -> RejillaDeBloques(
                    bloques = bloques,
                    busqueda = busqueda,
                    onElegir = { b ->
                        mezcla = LimitedBridge.repartoDeBloque(b.nombre, sobresDraft)
                        bloqueDeMezcla = b.nombre
                        modo = ModoDeSobres.MEZCLA
                    },
                    modifier = Modifier.weight(1f),
                )
                // Jumpstart es solo del sellado (decision 202): aqui no hay pestanya.
                ModoDeSobres.JUMPSTART, ModoDeSobres.CUBO -> Unit
            }

            if (!opcionesAlLado) mesaDelCubo(Modifier.fillMaxWidth().background(Neo.Panel))

            // TUS VECINOS DEL DRAFT, y un boton a sus fichas (decision 700;
            // Discord, 18-11-2026: no se encontraba donde personalizarlos).  En
            // su propia fila, encima de la de empezar: al lado no cabe en
            // vertical.
            val lineaVecinos = remember(vecinosVersion, enLaMesa) {
                runCatching { forge.neo.draft.DraftSeats.neighborsLine(enLaMesa - 1) }.getOrDefault("")
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Neo.Panel)
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    lineaVecinos,
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 12.sp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                BotonPlano(forge.neo.NeoText.get("draft.neighbors.edit"), onPulsar = { verVecinos = true })
            }

            // LA TEMPORADA (decision 771): un draft suelto o 3, 5 o 7 contra los
            // mismos siete rivales, con clasificacion.  Los textos, del jar.
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Neo.Panel)
                    .padding(start = 20.dp, end = 20.dp, top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    forge.neo.NeoText.get("draftNew.season"),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 12.sp),
                )
                Spacer(Modifier.width(10.dp))
                Chip(forge.neo.NeoText.get("draftNew.season.off"), temporada == 0) { temporada = 0 }
                for (n in forge.neo.draft.DraftSeason.LENGTHS) {
                    Spacer(Modifier.width(6.dp))
                    Chip(forge.neo.NeoText.get("draftNew.season.n", n), temporada == n) { temporada = n }
                }
            }
            if (temporada > 0) {
                Text(
                    forge.neo.NeoText.get("draftNew.season.tip"),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 11.sp),
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth().background(Neo.Panel)
                        .padding(start = 20.dp, end = 20.dp, top = 4.dp),
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Neo.Panel)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val enMezcla = !porCubo && modo != ModoDeSobres.UNA
                val deCommander = pideCommander && !porCubo && (enMezcla || elegida?.deCommander != true)
                var resumen by remember { mutableStateOf("") }
                LaunchedEffect(deCommander, enMezcla, elegida, mezcla, bloqueDeMezcla) {
                    resumen = ""
                    if (deCommander && (if (enMezcla) totalDe(mezcla) == sobresDraft else elegida != null)) {
                        LimitedBridge.resumenDeCommander(
                            elegida?.codigo, if (enMezcla) mezcla else null, bloqueDeMezcla,
                        ) { resumen = it }
                    }
                }
                // Dos cartas por pick, en las expansiones que lo mandan (decision 920).
                // En una mezcla manda la primera, como en el motor.
                val picks = if (porCubo || deCommander) null
                else if (enMezcla) mezcla.firstOrNull()?.let { m -> expansiones.firstOrNull { it.codigo == m.first }?.picks }
                else elegida?.picks
                Column(Modifier.weight(1f)) {
                    Text(
                        if (porCubo) (cubo ?: tr("Elige un cubo"))
                        else if (enMezcla) (if (mezcla.isEmpty()) tr("Elige expansiones") else etiquetaDe(mezcla))
                        else (elegida?.nombre ?: tr("Elige una expansi\u00f3n")),
                        color = if (if (enMezcla) mezcla.isEmpty() else (if (porCubo) cubo else elegida?.codigo) == null) Neo.TextoSuave else Neo.Texto,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (porCubo) {
                            tr("Un cubo es una lista hecha a mano: los sobres salen de ah\u00ed.")
                        } else if (deCommander) {
                            resumen.ifEmpty { forge.neo.NeoText.get("draftNew.commander") }
                        } else if (enMezcla) {
                            tr("Sobres de varias expansiones, y se abren en este orden.")
                        } else {
                            tr("Tres sobres de la misma expansi\u00f3n, que es como se draftea de verdad.")
                        },
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 11.sp),
                    )
                    if (picks != null) {
                        Text(picks.replaceFirstChar { it.uppercase() }, color = Neo.Acento, style = TextStyle(fontSize = 12.sp))
                    }
                }
                Spacer(Modifier.width(16.dp))
                BotonGrande(
                    tr("Empezar el draft"),
                    habilitado = if (porCubo) cubo != null
                    else if (enMezcla) modo == ModoDeSobres.MEZCLA && totalDe(mezcla) == sobresDraft
                    else elegida != null,
                ) {
                    if (porCubo) onEmpezar(
                        null, cubo, null, null,
                        forge.neo.draft.CubeOptions(cuboCommander, jugadoresCubo, sinBasicas), temporada, false,
                    )
                    else if (enMezcla) onEmpezar(null, null, mezcla, bloqueDeMezcla, forge.neo.draft.CubeOptions.DEFAULT, temporada, deCommander)
                    else onEmpezar(elegida?.codigo, null, null, null, forge.neo.draft.CubeOptions.DEFAULT, temporada, deCommander)
                }
            }
        }

        if (verVecinos) {
            VecinosDelDraftDialog(onCerrar = { verVecinos = false; vecinosVersion++ })
        }
    }
}

/** Pegar el codigo de otro draft, y que se va a draftear con el (decision 911). */
@Composable
private fun ConUnCodigo(
    codigo: String,
    leido: LimitedBridge.CodigoDeDraft?,
    modifier: Modifier = Modifier,
    onCambio: (String) -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(androidx.compose.foundation.rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .widthIn(max = 720.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            forge.neo.NeoText.get("draft.seed.desc"),
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 13.sp),
        )
        CampoDeCodigo(
            codigo,
            marcador = forge.neo.NeoText.get("draft.seed.paste", forge.neo.ascent.AscentSeed.currentVersion()),
            onCambio = onCambio,
        )
        if (leido?.problema != null) {
            Text(leido.problema, color = Neo.Peligro, style = TextStyle(fontSize = 13.sp))
        } else if (leido != null) {
            Column {
                Text(
                    forge.neo.NeoText.get("draft.seed.plays"),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 12.sp),
                )
                for (linea in leido.lineas) {
                    Text(linea, color = Neo.Valido, style = MaterialTheme.typography.titleMedium)
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// El sobre
// ---------------------------------------------------------------------------

/**
 * PASAR SOBRES.
 *
 * Tocar una carta la coge. Y **el sobre viene ordenado por color y coste**, no
 * en el orden en que lo manda el motor: lo primero que decide un pick es de que
 * color va a ir el mazo, y con las quince cartas desordenadas hay que recorrer
 * el sobre entero con la vista cuarenta y cinco veces seguidas.
 *
 * Debajo, **siempre a la vista, lo que llevas cogido**. No es un lujo: un draft
 * son cuarenta y cinco decisiones encadenadas y cada una depende de las
 * anteriores. En el escritorio eso lo resuelve un panel lateral; aqui es una
 * fila que se desplaza, por lo mismo que la mano de la mesa no es un abanico.
 */
@Composable
fun DraftPickScreen(
    sobre: LimitedBridge.Sobre,
    guardando: Boolean,
    onElegir: (Int) -> Unit,
    onAbandonar: () -> Unit,
    /** Cuantos sobres hay: 3 en un draft; el de salida de Ascenso lleva mas. */
    totalSobres: Int = sobre.sobres,
    /** Pasa un pick al mazo o al banquillo y contesta el banquillo nuevo (decision 694). */
    onCambiarDeLado: ((Int, (Set<Int>) -> Unit) -> Unit)? = null,
) {
    var confirmarSalida by remember { mutableStateOf(false) }
    // Las notas de ESTE sobre, a peticion (decision 910): con el siguiente se
    // apagan solas.  Con el ajuste encendido estan siempre y no hay boton.
    val siempre = remember(sobre) { runCatching { forge.neo.NeoSettings.showDraftRanking() }.getOrDefault(false) }
    var verNotas by remember(sobre.ronda, sobre.pick) { mutableStateOf(false) }
    val cartas = remember(sobre, verNotas, siempre) {
        if (siempre || verNotas) sobre.cartas else sobre.cartas.map { it.copy(notaDraft = null) }
    }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        Column(Modifier.fillMaxSize()) {
            val hayNotas = !siempre && !guardando && sobre.cartas.any { it.notaDraft != null }
            val textos: @Composable (Modifier) -> Unit = { m ->
                Column(m) {
                    Text(
                        if (totalSobres == 3) tr("Sobre {0} de 3   -   pick {1}", sobre.ronda, sobre.pick)
                        else forge.neo.NeoText.get("draft.progress", sobre.ronda, sobre.pick, sobre.quedan, totalSobres),
                        color = Neo.Texto,
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Text(
                        sobre.producto.ifBlank { tr("Draft") } +
                            "   -   " + tr("{0} cartas en el sobre", sobre.quedan),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 12.sp),
                    )
                    // Dos cartas por pick (decision 920): sin esto parece que se repite el sobre.
                    sobre.picks?.let { p ->
                        Text(p.replaceFirstChar { it.uppercase() }, color = Neo.Acento, style = TextStyle(fontSize = 12.sp))
                    }
                    // A quien pasas y de quien recibes, con nombre (decision 695).
                    sobre.paso?.let { paso ->
                        Text(paso, color = Neo.Acento, style = TextStyle(fontSize = 12.sp), maxLines = 2)
                    }
                }
            }
            val notas: @Composable () -> Unit = {
                BotonCodigo(sobre.codigo, corto = true)
                if (sobre.codigo != null && hayNotas) Spacer(Modifier.width(10.dp))
                if (hayNotas) {
                    BotonPlano(forge.neo.NeoText.get(if (verNotas) "draft.ratings.hide" else "draft.ratings.show")) {
                        verNotas = !verNotas
                    }
                }
            }
            val cuenta: @Composable () -> Unit = {
                // Cuantas llevas cogidas, **sin denominador**: un draft no son
                // siempre 45 picks - depende del sobre de cada set, y este de
                // Innistrad Remastered son 14 por sobre, o sea 42. Un "/45"
                // fijo se equivoca en la mitad de las expansiones.
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        "" + sobre.cogidas.size,
                        color = Neo.Acento,
                        style = TextStyle(
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        ),
                    )
                    Text(tr("cogidas"), color = Neo.TextoSuave, style = TextStyle(fontSize = 10.sp))
                }
            }
            val cabecera = Modifier
                .fillMaxWidth()
                .background(Neo.Panel)
                .padding(horizontal = 20.dp, vertical = 10.dp)
            if (LocalPantallaEstrecha.current && (hayNotas || sobre.codigo != null)) {
                // De pie no caben los dos botones al lado del titulo: van debajo.
                Column(cabecera) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        textos(Modifier.weight(1f))
                        cuenta()
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        BotonPlano(tr("Abandonar"), habilitado = !guardando) { confirmarSalida = true }
                        Spacer(Modifier.weight(1f))
                        notas()
                    }
                }
            } else {
                Row(cabecera, verticalAlignment = Alignment.CenterVertically) {
                    BotonPlano(tr("Abandonar"), habilitado = !guardando) { confirmarSalida = true }
                    Spacer(Modifier.width(16.dp))
                    textos(Modifier.weight(1f))
                    notas()
                    if (hayNotas || sobre.codigo != null) Spacer(Modifier.width(16.dp))
                    cuenta()
                }
            }

            if (guardando) {
                Centrado(
                    tr("Guardando el draft..."),
                    tr("Se est\u00e1n montando los mazos de los siete rivales con lo que se llevaron ellos. El tuyo lo montas t\u00fa con lo que has cogido."),
                )
                return@Column
            }

            LazyVerticalGrid(
                // Grandes a proposito: un pick es LA decision del modo y hay
                // que poder leer el texto de reglas sin ampliar carta por
                // carta. Con 132 dp caben ocho por fila y no se lee ninguna.
                columns = GridCells.Adaptive(if (LocalPantallaCorta.current || LocalPantallaEstrecha.current) 120.dp else 196.dp),
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(vertical = 12.dp),
            ) {
                items(cartas.size) { i ->
                    val c = cartas[i]
                    CardFace(
                        c,
                        // Los tres gestos de siempre: tocar coge, mantener
                        // amplia.  Aqui no hay arrastre - no hay a donde -, asi
                        // que se usa el mismo par que en la rejilla de mazos.
                        Modifier
                            .fillMaxWidth()
                            // Los mismos dos gestos que en la rejilla de mazos:
                            // tocar coge, mantener amplia.  Aqui no hay arrastre
                            // porque no hay a donde arrastrar.
                            .combinedClickable(
                                onClick = { onElegir(sobre.indiceReal.getOrElse(i) { i }) },
                                onLongClick = { Zoom.mostrarEnSerie(cartas, i) },
                            ),
                    )
                }
            }

            TiraDeCogidas(sobre, onCambiarDeLado)
        }

        if (confirmarSalida) {
            Confirmacion(
                titulo = tr("Abandonar el draft"),
                detalle = tr("Un draft a medias NO se guarda: las {0} cartas que llevas cogidas se pierden y hay que empezar de cero. El draft se guarda cuando se acaban los tres sobres, no antes.", sobre.cogidas.size),
                aceptar = tr("Abandonar"),
                onCancelar = { confirmarSalida = false },
                onAceptar = { confirmarSalida = false; onAbandonar() },
            )
        }
    }
}

/**
 * LO QUE LLEVAS COGIDO, partido en MAZO y BANQUILLO mientras drafteas (decision
 * 694; Discord, 18-11-2026: *"a way to move cards to sideboard, organize by mana
 * cost, all while drafting"*), como el escritorio y Arena.  Una sola tira para
 * no quitarle alto al sobre: primero el mazo y, tras una marca, el banquillo.
 * Tocar una carta la pasa al otro lado; mantenerla, la amplia.  Los cuatro
 * ordenes y la curva son los del escritorio (`PickedPool`, del jar), y el orden
 * se recuerda en el mismo ajuste.  Lo nuevo entra al mazo; las basicas, no.
 *
 * Sin [onCambiarDeLado] (no deberia pasar), la tira de siempre: lo ultimo
 * primero y tocar amplia.
 */
@Composable
private fun TiraDeCogidas(sobre: LimitedBridge.Sobre, onCambiarDeLado: ((Int, (Set<Int>) -> Unit) -> Unit)?) {
    val cogidas = sobre.cogidas
    if (cogidas.isEmpty()) {
        Box(
            Modifier
                .fillMaxWidth()
                .background(Neo.Panel.copy(alpha = 0.6f))
                .padding(vertical = 18.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                tr("Lo que vayas cogiendo saldrá aquí."),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 12.sp),
            )
        }
        return
    }
    val papel = sobre.cogidasPapel
    val repartir = onCambiarDeLado != null && papel.size == cogidas.size
    var banquillo by remember(sobre) { mutableStateOf(sobre.banquillo) }
    var orden by remember { mutableStateOf(forge.neo.draft.PickedPool.savedSort()) }
    val ordenados: List<Int> = remember(papel, orden) {
        if (!repartir) cogidas.indices.reversed().toList()
        else runCatching { forge.neo.draft.PickedPool.order(papel, orden).map { it } }
            .getOrDefault(cogidas.indices.reversed().toList())
    }
    val enMazo = ordenados.filter { it !in banquillo }
    val enBanquillo = ordenados.filter { it in banquillo }
    val curva = remember(papel, banquillo) {
        if (!repartir) "" else runCatching {
            forge.neo.draft.PickedPool.stats(enMazo.sorted().map { papel[it] })
        }.getOrDefault("")
    }
    val ancho = if (LocalPantallaCorta.current) 48.dp else 62.dp
    Column(
        Modifier
            .fillMaxWidth()
            .background(Neo.Panel.copy(alpha = 0.6f))
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        if (!repartir) {
            Text(
                tr("Tu pool ({0})   -   lo último, primero", cogidas.size),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 10.sp),
            )
        } else {
            val recuento: @Composable (Modifier) -> Unit = { m ->
                Column(m) {
                    Text(
                        tr("Mazo · {0}", enMazo.size) + "   " + tr("Banquillo · {0}", enBanquillo.size),
                        color = Neo.Texto,
                        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    )
                    Text(curva, color = Neo.TextoSuave, style = TextStyle(fontSize = 10.sp), maxLines = 1)
                }
            }
            val ordenes: @Composable () -> Unit = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    for (s in forge.neo.draft.PickedPool.Sort.values()) {
                        Chip(forge.neo.draft.PickedPool.label(s), s == orden) {
                            orden = s
                            runCatching { forge.neo.draft.PickedPool.saveSort(s) }
                        }
                    }
                }
            }
            // De pie no caben los cuatro botones al lado del recuento (decision
            // 693, la misma pega que el registro): van debajo.
            if (LocalPantallaEstrecha.current) {
                recuento(Modifier.fillMaxWidth())
                Spacer(Modifier.height(4.dp))
                ordenes()
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    recuento(Modifier.weight(1f))
                    ordenes()
                }
            }
            Text(
                tr("Toca una carta para pasarla al mazo o al banquillo; mantenla pulsada para ampliarla."),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 10.sp),
            )
        }
        Spacer(Modifier.height(6.dp))
        val enOrden = if (repartir) enMazo + enBanquillo else ordenados
        val cartas = enOrden.map { cogidas[it] }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
            items(enOrden.size) { n ->
                val i = enOrden[n]
                if (repartir && n == enMazo.size) {
                    // La marca del banquillo, justo antes de su primera carta.
                    Box(Modifier.padding(horizontal = 6.dp).width(2.dp).height(ancho * 1.2f).background(Neo.Acento))
                }
                CardFace(
                    cogidas[i],
                    Modifier
                        .width(ancho)
                        .then(if (repartir && i in banquillo) Modifier.alpha(0.55f) else Modifier)
                        .combinedClickable(
                            onClick = {
                                if (repartir) onCambiarDeLado?.invoke(i) { nuevo -> banquillo = nuevo }
                                else Zoom.mostrarEnSerie(cartas, n)
                            },
                            onLongClick = { Zoom.mostrarEnSerie(cartas, n) },
                        ),
                )
            }
        }
    }
}

/**
 * El reto del dia (decision 918; Ana, 28-12-2026): que toca hoy, unas cartas de la
 * expansion, cuanto queda y como lo llevas.  Todo lo decide el jar (`DailyDraft`), igual
 * que en el escritorio; aqui solo se pinta.
 */
@Composable
private fun RetoDelDia(
    modifier: Modifier,
    onEmpezar: (java.time.LocalDate, (String) -> Unit) -> Unit,
    onAbrir: (String) -> Unit,
) {
    var quedan by remember { mutableStateOf(forge.neo.draft.DailyDraft.countdown()) }
    var fallo by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        LimitedBridge.retoDelDia()
        while (true) {
            kotlinx.coroutines.delay(15_000)
            quedan = forge.neo.draft.DailyDraft.countdown()
            // Ha cambiado de dia con la pantalla abierta.
            if (LimitedBridge.retoLeido?.dia != forge.neo.draft.DailyDraft.today()) LimitedBridge.retoDelDia()
        }
    }
    fun t(clave: String, vararg que: Any) = forge.neo.NeoText.get(clave, *que)

    val r = LimitedBridge.retoLeido?.takeIf { it.dia == forge.neo.draft.DailyDraft.today() }
    Column(modifier) {
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center,
        ) {
            if (r == null) {
                Text(tr("Montando los sobres..."), color = Neo.TextoSuave)
                return@BoxWithConstraints
            }
            // Las cinco en una fila, sin comerse el texto en un movil tumbado.
            val ancho = minOf((maxWidth - 40.dp - 32.dp) / 5, maxHeight * 0.36f, 170.dp)
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    r.expansion ?: t("draft.daily.none"), color = Neo.Texto,
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
                Text(r.fecha + "  \u00b7  " + quedan, color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(vertical = 6.dp)) {
                    r.muestra.forEachIndexed { i, c ->
                        CardFace(c, Modifier.width(ancho).clickable { Zoom.mostrarEnSerie(r.muestra, i) })
                    }
                }
                // Como lo llevas, antes que la explicacion: en un movil tumbado no cabe todo.
                if (r.drafteado) {
                    Text(
                        r.resultado?.let { t("draft.daily.result", it) } ?: t("draft.daily.done"),
                        color = Neo.Valido, style = TextStyle(fontSize = 14.sp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                }
                if (r.racha.isNotBlank()) {
                    Text(
                        "\uD83D\uDD25 " + r.racha, color = Neo.Aviso,
                        style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    )
                    if (!r.drafteado) {
                        Text(t("draft.daily.keep"), color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp))
                    }
                }
                Text(
                    t("draft.daily.desc"), color = Neo.Texto, style = TextStyle(fontSize = 14.sp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.widthIn(max = 640.dp),
                )
                fallo?.let { Text(it, color = Neo.Peligro, style = TextStyle(fontSize = 13.sp)) }
            }
        }
        Row(
            Modifier.fillMaxWidth().background(Neo.Panel).padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val evento = r?.evento
            if (evento != null) {
                BotonPlano(t("draft.daily.again")) { onEmpezar(r.dia) { fallo = it } }
                Spacer(Modifier.width(12.dp))
                BotonGrande(t("draft.daily.open")) { onAbrir(evento) }
            } else {
                BotonGrande(
                    t(if (r?.drafteado == true) "draft.daily.again" else "draft.daily.play"),
                    habilitado = r?.expansion != null,
                ) { r?.let { onEmpezar(it.dia) { f -> fallo = f } } }
            }
        }
    }
}
