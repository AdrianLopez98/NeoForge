package forge.neo.android.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items as itemsDeLista
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.DeckLoader

/**
 * ELEGIR MAZO: LA REJILLA DE COMANDANTES.
 *
 * La idea que la sostiene es la misma que la del escritorio (DeckTile): un mazo
 * se elige MIRANDO, no leyendo.  Todo el mundo recuerda sus mazos por el
 * comandante - "el de Sephiroth" - y nadie por el nombre del fichero.  Por eso
 * la portada de cada baldosa es la carta del comandante, dibujada entera
 * (CardFace), y el nombre del mazo va debajo y en pequenyo.
 *
 * Lo que esta pantalla anyade respecto al escritorio, y es exactamente lo que
 * la decision 8 permite hacer aqui:
 *
 * - LOS FILTROS SON PASTILLAS DE COLOR, no una lista desplegable.  En Commander
 *   la identidad de color ES la propiedad del mazo, asi que filtrar por ella
 *   tiene que costar un toque.
 * - EL MAZO ELEGIDO BRILLA.  Un reflejo lento que recorre la carta, y solo
 *   sobre ESA.  Cumple la regla: la animacion explica algo (cual has elegido) y
 *   se paga una sola vez, no treinta.
 * - LAS BALDOSAS ENTRAN ESCALONADAS.  200 ms, dentro de la ventana de 150-250.
 */
/** El zoom de la rejilla de mazos (decision 385). */
private const val ZOOM_MAZOS = "deckPickerZoom"

/** Ver los mazos en lista y no en rejilla (decision 606), y se recuerda. */
private const val MAZOS_EN_LISTA = "deckPickerList"

/**
 * LO FILTRADO, mientras dure la sesion y por formato (decision 404; Discord,
 * 17-10-2026: *"if we then back out, the filter we had set is reset ... I have
 * to keep going back and entering the filter each time"*).  Al abrir un mazo
 * en el editor esta pantalla sale de la composicion y sus `remember` se
 * pierden: aqui se apunta la busqueda, los colores, el formato, la expansion y
 * la pestanya, y al volver se reponen.  Lo mismo que hace el escritorio
 * (`HomeScreen.lastFilterFor`).
 */
private object FiltrosDeMazos {
    var formato: String? = null
    var busqueda = ""
    var formatoFiltro: forge.neo.match.NeoFormat? = null
    var eraFiltro: String? = null
    var bracketFiltro = 0
    var colores = 0
    var deQuien: DeQuien? = null
    var coleccion: String? = null
}

@Composable
fun DeckPickerScreen(
    mazos: List<DeckLoader.DeckBrief>,
    cargando: Boolean,
    elegido: String?,
    /** Cambia el vocabulario de la pantalla: "comandante" solo si el formato lo tiene. */
    usaComandante: Boolean,
    /** "Commander", "Estandar", "Brawl"... Para el aviso de "no hay mazos todavia". */
    tituloFormato: String,
    onElegir: (DeckLoader.DeckBrief) -> Unit,
    onJugar: (DeckLoader.DeckBrief) -> Unit,
    onMirar: (DeckLoader.DeckBrief) -> Unit,
    onVolver: () -> Unit,
    onNuevoMazo: () -> Unit,
    onImportar: () -> Unit,
    /** Las colecciones de internet (decision 903); null = el formato no tiene. */
    onBajarMazos: (() -> Unit)? = null,
    onEditar: (DeckLoader.DeckBrief) -> Unit,
    /** Contra quien se va a jugar.  Lo resume el boton "Rivales". */
    ajusteRivales: AjusteDeRivales = AjusteDeRivales(),
    /** Cuantos rivales admite el formato.  1 = duelo, y no hay nada que elegir. */
    maxRivales: Int = 1,
    onAbrirRivales: () -> Unit = {},
    /**
     * Las colecciones del formato, tambien las vacias (ver
     * `DeckLoader.colecciones`).  Lista vacia + [admiteColecciones] a false =
     * formato sin colecciones (draft, sellado): ni pestanyas ni "Mover".
     */
    colecciones: List<String> = emptyList(),
    admiteColecciones: Boolean = false,
    /** Un mazo nuevo, dentro de la coleccion abierta (o null = "Mis mazos"). */
    onNuevoMazoEn: (String?) -> Unit = { onNuevoMazo() },
    /** Las operaciones: cada una contesta con un error escrito, o null. */
    onCrearColeccion: (String, (String?) -> Unit) -> Unit = { _, _ -> },
    onRenombrarColeccion: (String, String, (String?) -> Unit) -> Unit = { _, _, _ -> },
    onBorrarColeccion: (String, (String?) -> Unit) -> Unit = { _, _ -> },
    onMover: (DeckLoader.DeckBrief, String?, (String?) -> Unit) -> Unit = { _, _, _ -> },
    /** Renombrar un mazo tuyo aqui mismo (decision 709).  `(mazo, nombre, listo(error))`. */
    onRenombrarMazo: (DeckLoader.DeckBrief, String, (String?) -> Unit) -> Unit = { _, _, _ -> },
    /** Duplicar un mazo tuyo (decision 711).  `(mazo, nombre, listo(error))`. */
    onDuplicarMazo: (DeckLoader.DeckBrief, String, (String?) -> Unit) -> Unit = { _, _, _ -> },
    /** A sus estadisticas (decision 945). */
    onEstadisticas: ((DeckLoader.DeckBrief) -> Unit)? = null,
    /** El nombre que se ofrece para la copia.  `(mazo, listo(nombre))`. */
    onNombreDeCopia: (DeckLoader.DeckBrief, (String) -> Unit) -> Unit = { m, listo -> listo(m.nombre + " (2)") },
    /** Las notas de un mazo tuyo.  `(mazo, listo(texto))`. */
    onNotasDe: (DeckLoader.DeckBrief, (String) -> Unit) -> Unit = { _, listo -> listo("") },
    /** Guardar las notas.  `(mazo, texto, listo(error))`. */
    onGuardarNotas: (DeckLoader.DeckBrief, String, (String?) -> Unit) -> Unit = { _, _, _ -> },
    /**
     * Con que comandante juega el mazo elegido en la proxima partida (decision
     * 184): quien lo lleva ahora, si hay otro que elegir, y abrir el dialogo.
     * null = el formato no lo admite (Oathbreaker, Estandar...): ni boton.
     */
    comandante: String? = null,
    hayComandante: Boolean = false,
    onComandante: (() -> Unit)? = null,
    /**
     * TU MAZO AL AZAR (decision 222): de que lista se sortea - "mine",
     * "stock", "all" o "c:<coleccion>" -, o null si has elegido uno.  Lo
     * guarda MainActivity; aqui solo se pinta y se pide.
     */
    alAzar: String? = null,
    onAlAzar: ((String?) -> Unit)? = null,
    /** Jugar (true) o ver a la IA (false) con un mazo de esta lista, sorteado alli. */
    onJugarAlAzar: ((List<DeckLoader.DeckBrief>, Boolean) -> Unit)? = null,
    /**
     * Filtrar por formato y por expansion (decision 325): solo en las listas de
     * construido.  `onLegalesEn` pide al motor que mazos valen en un formato.
     */
    filtrosDeEpoca: Boolean = false,
    onLegalesEn: ((forge.neo.match.NeoFormat, (Set<String>) -> Unit) -> Unit)? = null,
) {
    // Lo que tenias filtrado en este formato (decision 404), o nada.
    val previos = remember { FiltrosDeMazos.takeIf { it.formato == tituloFormato } }
    var enLista by remember { mutableStateOf(Ajustes.leerBool(MAZOS_EN_LISTA, false)) }
    var busqueda by remember { mutableStateOf(previos?.busqueda ?: "") }
    // Decision 325: formato (con las claves legales, que llegan del motor) y
    // epoca elegidos; null = cualquiera.  `eligiendoEpoca`: 1 formato, 2 epoca.
    var formatoFiltro by remember { mutableStateOf(previos?.formatoFiltro) }
    var legales by remember { mutableStateOf<Set<String>?>(null) }
    var eraFiltro by remember { mutableStateOf(previos?.eraFiltro) }
    var eligiendoEpoca by remember { mutableIntStateOf(0) }
    // EL BRACKET DE COMMANDER (decision 703, `forge.neo.deck.DeckBracket`):
    // el filtro (0 todos, 1-5, -1 sin poner por ti), el mazo cuyo bracket se
    // esta mirando, su porque, y `marcas` sube al poner o quitar uno.
    val formatoDeLista = DeckLoader.formatoCargado
    val conBracket = remember(formatoDeLista) {
        runCatching { forge.neo.deck.DeckBracket.appliesTo(formatoDeLista) }.getOrDefault(false)
    }
    var bracketFiltro by remember { mutableIntStateOf(previos?.bracketFiltro ?: 0) }
    var eligiendoBracket by remember { mutableStateOf(false) }
    var bracketDe by remember { mutableStateOf<DeckLoader.DeckBrief?>(null) }
    var porQueBracket by remember { mutableStateOf<Pair<String, String>?>(null) }
    var marcas by remember { mutableIntStateOf(0) }
    fun marcaDe(m: DeckLoader.DeckBrief): Int? = runCatching {
        forge.neo.deck.DeckBracket.marked(formatoDeLista, m.nombreMazo)
    }.getOrNull()
    fun bracketDe(m: DeckLoader.DeckBrief): Int = marcaDe(m) ?: m.bracket
    // QUE NO LES TOQUE A LOS RIVALES AL AZAR (decision 867, `forge.neo.deck.RivalDecks`).
    fun vetado(m: DeckLoader.DeckBrief): Boolean = marcas >= 0 && runCatching {
        forge.neo.deck.RivalDecks.banned(formatoDeLista, m.nombreMazo)
    }.getOrDefault(false)
    // GANADAS Y PERDIDAS CON EL (decision 873, `forge.neo.deck.DeckRecord`); null tambien si esta apagado en Ajustes (944).
    fun recordDe(m: DeckLoader.DeckBrief): forge.neo.deck.DeckRecord? = if (marcas < 0) null else runCatching {
        forge.neo.deck.DeckRecord.shown(formatoDeLista, m.nombreMazo)
    }.getOrNull()
    LaunchedEffect(formatoFiltro, mazos) {
        legales = null
        val f = formatoFiltro
        if (f != null) onLegalesEn?.invoke(f) { legales = it }
    }
    // Las epocas que hay en la lista, de la mas nueva a la mas vieja, con cuantos mazos.
    val epocas = remember(mazos) {
        mazos.filter { it.era != null }
            .groupBy { it.era!! }
            .map { (code, l) -> Triple(code, l.first().eraNombre ?: code, l.size) to l.first().eraFecha }
            .sortedByDescending { it.second }
            .map { it.first }
    }
    // Mascara de colores exigidos.  0 = sin filtro.
    var filtro by remember { mutableIntStateOf(previos?.colores ?: 0) }
    var deQuien by remember { mutableStateOf(previos?.deQuien ?: DeQuien.TODOS) }
    // Con una coleccion abierta, cual.  Manda sobre [deQuien].
    var coleccion by remember { mutableStateOf(previos?.coleccion) }
    // Y se apunta en cada cambio, para la proxima vez (decision 404).
    androidx.compose.runtime.SideEffect {
        FiltrosDeMazos.formato = tituloFormato
        FiltrosDeMazos.busqueda = busqueda
        FiltrosDeMazos.formatoFiltro = formatoFiltro
        FiltrosDeMazos.eraFiltro = eraFiltro
        FiltrosDeMazos.bracketFiltro = bracketFiltro
        FiltrosDeMazos.colores = filtro
        FiltrosDeMazos.deQuien = deQuien
        FiltrosDeMazos.coleccion = coleccion
    }
    // El dialogo que haya abierto encima de la rejilla, si hay alguno.
    var dialogo by remember { mutableStateOf<DialogoColeccion?>(null) }

    // Si la coleccion abierta desaparece (borrada, renombrada), se vuelve a
    // "Mis mazos" en vez de ensenyar una pestanya que ya no existe.
    LaunchedEffect(colecciones) {
        val c = coleccion
        if (c != null && colecciones.none { it.equals(c, ignoreCase = true) }) {
            coleccion = null
            deQuien = DeQuien.MIOS
        }
    }

    // "Mis mazos" son los SUELTOS: los de una coleccion van en su pestanya.
    val mios = remember(mazos) {
        mazos.count { it.origen == DeckLoader.Origen.MIO && it.coleccion == null }
    }

    // TUS MAZOS SE ABREN SOLOS SI TIENES ALGUNO.
    //
    // Es lo que se viene a hacer el 90% de las veces, y con 174 mazos en la
    // rejilla los tuyos son una aguja en un pajar: en la captura del movil, el
    // unico mazo propio estaba el primero **por orden alfabetico**, no porque
    // nadie lo hubiera puesto ahi.  Se calcula una vez por lista cargada, asi
    // que cambiar de pestanya a mano sigue mandando.
    // Salvo si vuelves de mirar un mazo: entonces sigues donde estabas (decision 404).
    LaunchedEffect(mios) { if (mios > 0 && previos == null) deQuien = DeQuien.MIOS }

    val visibles = remember(mazos, busqueda, filtro, deQuien, coleccion, formatoFiltro, legales, eraFiltro,
        bracketFiltro, marcas) {
        mazos.filter { m ->
            val texto = busqueda.isBlank() ||
                m.nombre.contains(busqueda, ignoreCase = true) ||
                (m.comandante?.nombre?.contains(busqueda, ignoreCase = true) ?: false) ||
                // La expansion y el anyo que ya salen en la baldosa ("TDC 2025"),
                // y el nombre largo de la expansion (decision 345, Discord).
                m.edicion.contains(busqueda.trim(), ignoreCase = true) ||
                (m.eraNombre?.contains(busqueda.trim(), ignoreCase = true) ?: false)
            // "Contiene TODOS los colores marcados", que es como se busca un
            // mazo de verdad ("uno que tenga negro y verde"), y no "contiene
            // alguno", que devuelve media lista y no sirve para nada.
            val color = filtro == 0 || (m.colores and filtro) == filtro
            val donde = coleccion?.let { m.coleccion == it } ?: deQuien.admite(m)
            // Mientras el motor dice cuales valen, se ve la lista sin recortar.
            val enFormato = formatoFiltro == null || (legales?.contains(m.clave) ?: true)
            val deEpoca = eraFiltro == null || m.era == eraFiltro
            val deBracket = !conBracket || bracketFiltro == 0 ||
                (if (bracketFiltro < 0) marcaDe(m) == null else bracketDe(m) == bracketFiltro)
            texto && color && donde && enFormato && deEpoca && deBracket
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Neo.Mesa)) {
        val compacta = maxWidth < 900.dp

        ParticleField(Modifier.fillMaxSize(), cuantas = 18, intensidad = 0.55f)

        Column(Modifier.fillMaxSize()) {

            // Un mazo que no se podia leer y se ha apartado (decision 249).
            val apartados = forge.neo.android.engine.DeckLoader.mazosApartados
            if (apartados.isNotEmpty()) {
                Text(
                    tr("Un mazo de tu carpeta no se podía leer y bloqueaba la lista: lo he apartado (renombrado a .dck.roto, sin borrar nada). {0}", apartados.joinToString(", ")) +
                        "  ✕",
                    color = Neo.Aviso,
                    style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { forge.neo.android.engine.DeckLoader.mazosApartados = emptyList() }
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }

            // Una carta creada por ti que no se ha podido cargar (decision 917): su mazo
            // sale sin ella, y aqui es donde se nota.
            if (forge.neo.android.engine.CreadorBridge.rotas.isNotEmpty()) {
                Text(
                    avisoDeRotas().replace("\n\n", "\n") + "  ✕",
                    color = Neo.Aviso,
                    style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { forge.neo.android.engine.CreadorBridge.rotas = emptyList() }
                        .padding(horizontal = 20.dp, vertical = 6.dp),
                )
            }

            // ---- cabecera ------------------------------------------------
            // En vertical (decision 281): el titulo en su fila y los botones
            // debajo; en una sola, el titulo salia "Elige t...".
            if (LocalPantallaEstrecha.current) Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    BotonPlano(tr("< Volver"), onPulsar = onVolver)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            if (usaComandante) tr("Elige tu comandante") else tr("Elige tu mazo"),
                            style = MaterialTheme.typography.titleMedium,
                            color = Neo.Texto,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            if (cargando) tr("Leyendo los mazos del motor...")
                            else tr("{0} de {1} mazos", visibles.size, mazos.size),
                            style = MaterialTheme.typography.bodySmall,
                            color = Neo.TextoSuave,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(Modifier.fillMaxWidth().padding(top = 6.dp).horizontalScroll(rememberScrollState(), reverseScrolling = true),
                    horizontalArrangement = Arrangement.End) {
                    if (onBajarMazos != null) {
                        BotonPlano(forge.neo.NeoText.get("home.download"), onPulsar = onBajarMazos)
                        Spacer(Modifier.width(8.dp))
                    }
                    BotonPlano(tr("Importar"), onPulsar = onImportar)
                    Spacer(Modifier.width(8.dp))
                    BotonPlano(tr("Nuevo mazo")) { onNuevoMazoEn(coleccion) }
                }
            } else Row(
                Modifier.fillMaxWidth().padding(horizontal = if (compacta) 12.dp else 20.dp,
                    vertical = if (compacta) 4.dp else 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BotonPlano(tr("< Volver"), onPulsar = onVolver)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (usaComandante) tr("Elige tu comandante") else tr("Elige tu mazo"),
                        style = MaterialTheme.typography.titleLarge,
                        color = Neo.Texto,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        if (cargando) tr("Leyendo los mazos del motor...")
                        else tr("{0} de {1} mazos", visibles.size, mazos.size),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Neo.TextoSuave,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!compacta) Buscador(
                    busqueda,
                    placeholder = if (usaComandante) tr("Buscar mazo o comandante") else tr("Buscar mazo"),
                ) { busqueda = it }
                Spacer(Modifier.width(12.dp))
                if (onBajarMazos != null) {
                    BotonPlano(forge.neo.NeoText.get("home.download"), onPulsar = onBajarMazos)
                    Spacer(Modifier.width(8.dp))
                }
                BotonPlano(tr("Importar"), onPulsar = onImportar)
                Spacer(Modifier.width(8.dp))
                BotonPlano(tr("Nuevo mazo")) { onNuevoMazoEn(coleccion) }
            }

            // ---- de quien es cada mazo ----------------------------------
            //
            // Reportado nada mas probarlo: *"deberiamos tener una pestanya para
            // tus mazos y otra para los que vienen con Forge, para encontrar
            // los tuyos facil"*.  Y con razon: son **174 mazos** en la misma
            // rejilla, de los cuales 173 los trae el motor.  Buscar el tuyo era
            // acordarse de como lo llamaste y escribirlo.
            //
            // El dato ya existia (`DeckBrief.origen`): solo faltaba ensenyarlo.
            //
            // Y las COLECCIONES van pegadas a "Mis mazos", porque son eso mismo
            // - mazos tuyos - repartidos en cajones.  La fila se desliza de lado
            // si no cabe: con varias colecciones, en un movil no cabria.
            Row(
                Modifier.fillMaxWidth().padding(horizontal = if (compacta) 12.dp else 20.dp)
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DeQuien.entries.forEach { d ->
                    val cuantos = when (d) {
                        DeQuien.TODOS -> mazos.size
                        DeQuien.MIOS -> mios
                        DeQuien.FORGE -> mazos.count { it.origen == DeckLoader.Origen.PRECON }
                    }
                    PestanyaDeMazos(
                        texto = d.etiqueta,
                        cuantos = cuantos,
                        activa = coleccion == null && deQuien == d,
                        // Una pestanya vacia no se puede elegir: dejaria la
                        // rejilla en blanco sin decir por que.  Se queda a la
                        // vista - con su cero - porque "no tienes mazos
                        // propios todavia" tambien es una respuesta.
                        habilitada = cuantos > 0 || (coleccion != null && d == DeQuien.MIOS),
                    ) { deQuien = d; coleccion = null }
                    if (d == DeQuien.MIOS && admiteColecciones) {
                        colecciones.forEach { c ->
                            // Una coleccion vacia SI se puede abrir: se acaba
                            // de crear y lo que hay dentro es la explicacion
                            // de como llenarla.  Mantener pulsado, las opciones.
                            PestanyaDeMazos(
                                texto = c,
                                cuantos = mazos.count { it.coleccion == c },
                                activa = coleccion == c,
                                habilitada = true,
                                onMantener = { dialogo = DialogoColeccion.Opciones(c) },
                            ) { coleccion = c }
                        }
                        PestanyaDeMazos(
                            texto = "+",
                            cuantos = -1,
                            activa = false,
                            habilitada = true,
                        ) { dialogo = DialogoColeccion.Nueva(null) }
                    }
                }
                // AL AZAR (decision 222): tu mazo, sorteado de la lista que
                // estas viendo.  Encendido mientras va al azar DE ESTA lista;
                // tocarlo en otra pestanya cambia de lista.
                if (onAlAzar != null) {
                    val aqui = coleccion?.let { "c:" + it } ?: when (deQuien) {
                        DeQuien.MIOS -> "mine"
                        DeQuien.FORGE -> "stock"
                        DeQuien.TODOS -> "all"
                    }
                    Spacer(Modifier.width(6.dp))
                    PestanyaDeMazos(
                        texto = tr("Al azar"),
                        cuantos = -1,
                        activa = alAzar == aqui,
                        habilitada = poolAlAzar(mazos, aqui).isNotEmpty(),
                    ) { onAlAzar(aqui) }
                }
            }
            if (coleccion != null) {
                Text(
                    tr("Mantén pulsada una colección para renombrarla o borrarla"),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 11.sp),
                    modifier = Modifier.padding(horizontal = if (compacta) 12.dp else 20.dp,
                        vertical = 2.dp),
                )
            }

            Spacer(Modifier.height(8.dp))

            // ---- el buscador, en vertical -------------------------------
            // EN SU PROPIA FILA (decision 681, Discord, 15-11-2026: *"search deck ...
            // is not available in portrait"*).  Iba con weight(1f) al lado de los
            // filtros, pero esos van en una fila con scroll horizontal, que se
            // queda todo el ancho: al buscador le tocaban 0 dp y no se veia.
            if (compacta) {
                Buscador(
                    busqueda,
                    if (usaComandante) tr("Buscar mazo o comandante") else tr("Buscar mazo"),
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                ) { busqueda = it }
                Spacer(Modifier.height(6.dp))
            }

            // ---- filtros de color ---------------------------------------
            Row(
                Modifier.fillMaxWidth().padding(horizontal = if (compacta) 12.dp else 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                // LISTA O REJILLA (decision 606; Discord, 01-11-2026: *"add a
                // list view for decks, just like the original Forge"*).  En
                // lista el nombre se lee entero, que es como se distinguen
                // treinta mazos con portada parecida.
                BotonPlano(if (enLista) "\u25a6  " + tr("Rejilla") else "\u2630  " + tr("Lista")) {
                    enLista = !enLista
                    Ajustes.escribirBool(MAZOS_EN_LISTA, enLista)
                }
                Mana.ORDEN.forEach { m ->
                    FiltroDeColor(
                        mascara = m,
                        activo = filtro and m != 0,
                        onPulsar = { filtro = filtro xor m },
                    )
                }
                // Decision 325: formato y expansion, al final de la tira (que
                // ya se desliza de lado en vertical).
                if (filtrosDeEpoca) {
                    BotonPlano((formatoFiltro?.label ?: tr("Cualquier formato")) + "  \u25be") {
                        eligiendoEpoca = 1
                    }
                    BotonPlano((epocas.firstOrNull { it.first == eraFiltro }?.second
                        ?: tr("Cualquier expansi\u00f3n")) + "  \u25be") {
                        eligiendoEpoca = 2
                    }
                }
                // El bracket (decision 703), solo en Commander y similares.
                // En la tira que se desliza: no le quita sitio a nadie.
                if (conBracket) {
                    BotonPlano(forge.neo.deck.DeckBracket.shortFilterLabel(bracketFiltro) + "  \u25be") {
                        eligiendoBracket = true
                    }
                }
                }
                if (filtro != 0 || formatoFiltro != null || eraFiltro != null || bracketFiltro != 0) {
                    Spacer(Modifier.width(4.dp))
                    BotonPlano(tr("Quitar filtro")) {
                        filtro = 0
                        formatoFiltro = null
                        eraFiltro = null
                        bracketFiltro = 0
                    }
                }
            }

            Spacer(Modifier.height(10.dp))

            // ---- la rejilla ----------------------------------------------
            // Con tus mazos ya puestos y los de Forge aun por llegar (decision
            // 787), la pestanya que se queda vacia tambien dice que esta leyendo.
            if (cargando && visibles.isEmpty()) {
                // ⚠️ UN ESTADO DE CARGA QUE SE VE.  Con la rejilla vacia y el
                // subtitulo en gris arriba del todo, leer los 173 mazos del
                // motor se veia como una pantalla en blanco que no hace nada.
                Box(Modifier.weight(1f)) {
                    Vacio(tr("Leyendo los mazos de {0}...", tituloFormato))
                }
            } else if (!cargando && visibles.isEmpty() && coleccion != null
                && busqueda.isBlank() && filtro == 0) {
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Text(
                        tr("Esta colección está vacía. Elige un mazo de otra pestaña y dale a \"Mover\" / \"Más…\", o a \"Nuevo mazo\" para montar uno dentro."),
                        color = Neo.TextoSuave,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 520.dp).padding(20.dp),
                    )
                }
            } else if (!cargando && visibles.isEmpty()) {
                Box(Modifier.weight(1f)) { Vacio(mazos.isEmpty(), tituloFormato) }
            } else if (enLista) {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = if (compacta) 12.dp else 20.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                ) {
                    itemsDeLista(visibles, key = { it.clave }) { mazo ->
                        FilaDeMazo(
                            mazo = mazo,
                            elegido = mazo.clave == elegido,
                            onPulsar = { onElegir(mazo) },
                            bracket = if (conBracket) bracketDe(mazo) else 0,
                            marcado = conBracket && marcaDe(mazo) != null,
                            onBracket = { bracketDe = mazo },
                            vetado = vetado(mazo),
                            record = recordDe(mazo),
                        )
                    }
                }
            } else BoxWithConstraints(Modifier.weight(1f)) {
                // ⚠️ EN UN MOVIL MANDA EL ALTO, TAMBIEN PARA EL NOMBRE (24-09-2026).
                // Con 108 dp de ancho la carta ya mide 151 de alto, y con el
                // nombre debajo la baldosa pasaba del hueco: los nombres de la
                // primera fila quedaban cortados por la barra de abajo (se leia
                // media linea de "Abzan Armor").  La celda sale del alto que
                // hay: carta 5:7 + dos lineas de nombre + los margenes.
                val corta = LocalPantallaCorta.current
                // PELLIZCAR acerca o aleja los mazos (decision 385; Discord, un
                // plegable cerrado en vertical: un mazo por fila).  Lo mismo que
                // las rejillas del editor (decision 371), y se recuerda.  En
                // pantalla corta manda ademas el alto: como mucho, lo que cabe.
                val zoom = rememberZoomDeRejilla(ZOOM_MAZOS, 150f)
                val celda = if (!corta) zoom.dp
                    else minOf(zoom.dp, ((maxHeight - 24.dp - 46.dp) * 5f / 7f).coerceIn(78.dp, 150.dp))
                LazyVerticalGrid(
                    // Adaptativo y no un numero de columnas fijo: la tablet es
                    // el objetivo (decision 2), pero un movil o una pantalla
                    // partida no tienen por que verse rotos por eso.
                    //
                    // Y mas pequenya en pantalla corta: una carta de 150 dp de
                    // ancho son 210 de ALTO, y en un movil en horizontal la
                    // rejilla mide ~230 - o sea una sola fila, cortada por la
                    // barra de abajo.  Manda el alto, como en toda esta
                    // interfaz (ver LocalPantallaCorta).
                    columns = GridCells.Adaptive(minSize = celda),
                    contentPadding = PaddingValues(if (LocalPantallaCorta.current) 12.dp else 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize().pellizcoDeRejilla(zoom),
                ) {
                    items(visibles, key = { it.clave }) { mazo ->
                        BaldosaDeMazo(
                            mazo = mazo,
                            elegido = mazo.clave == elegido,
                            onPulsar = { onElegir(mazo) },
                            bracket = if (conBracket) bracketDe(mazo) else 0,
                            marcado = conBracket && marcaDe(mazo) != null,
                            onBracket = { bracketDe = mazo },
                            vetado = vetado(mazo),
                            record = recordDe(mazo),
                            // Ampliado, se pasa al comandante del mazo de al
                            // lado (decision 315).
                            onAmpliar = {
                                val conCara = visibles.filter { it.comandante != null }
                                Zoom.mostrarEnSerie(
                                    conCara.map { it.comandante!! },
                                    conCara.indexOfFirst { it.clave == mazo.clave },
                                )
                            },
                        )
                    }
                }
            }

            // ---- la barra de abajo ---------------------------------------
            // TODO lo que actua sobre la partida vive AQUI y en ningun otro
            // sitio.  Es el principio 1 del escritorio, y el fallo que costo
            // caro alli ("doy a OK para cerrar el cartel y lo que hago es pasar
            // turno") sale gratis no repetirlo si se respeta desde el principio.
            val actual = if (alAzar != null) null else visibles.firstOrNull { it.clave == elegido }
                ?: mazos.firstOrNull { it.clave == elegido }
            val pool = alAzar?.let { poolAlAzar(mazos, it) }
            BarraDeAccion(
                actual, usaComandante, ajusteRivales, maxRivales,
                onJugar, onMirar, onEditar, onAbrirRivales,
                compacta,
                onMover = if (admiteColecciones) { m -> dialogo = DialogoColeccion.Mover(m) } else null,
                // Renombrar sin abrir el editor (decision 709): solo los tuyos,
                // y donde hay colecciones (no un evento de draft o sellado).
                // "Mas...": renombrar, duplicar y notas (decisiones 709 y 711).
                onRenombrar = if (admiteColecciones) { m -> dialogo = DialogoColeccion.MasMazo(m) } else null,
                comandante = comandante,
                hayComandante = hayComandante,
                onComandante = onComandante,
                azar = if (alAzar != null && pool != null) {
                    tr("de {0}  -  {1} mazos", nombreDeAzar(alAzar), pool.size)
                } else null,
                onAzar = if (alAzar != null && pool != null && pool.isNotEmpty() && onJugarAlAzar != null) {
                    { jugando -> onJugarAlAzar(pool, jugando) }
                } else null,
                ocupado = cargando,
            )
        }

        // ---- formato y expansion (decision 325) --------------------------
        if (eligiendoEpoca == 1) {
            val formatos = forge.neo.deck.DeckEra.FORMATS
            DialogoDeLista(
                titulo = tr("Formato"),
                detalle = tr("Solo los mazos cuyas cartas son legales en ese formato."),
                opciones = listOf(tr("Cualquier formato")) + formatos.map { it.label },
                onCerrar = { eligiendoEpoca = 0 },
                onElegir = { i ->
                    formatoFiltro = if (i == 0) null else formatos[i - 1]
                    eligiendoEpoca = 0
                },
            )
        } else if (eligiendoEpoca == 2) {
            DialogoDeLista(
                titulo = tr("Expansi\u00f3n"),
                detalle = tr("La de cada mazo: la de un preconstruido, o la m\u00e1s nueva de la que vienen sus cartas (sin contar reimpresiones)."),
                opciones = listOf(tr("Cualquier expansi\u00f3n")) +
                    epocas.map { (_, nombre, n) -> nombre + "  \u00b7  " + n },
                onCerrar = { eligiendoEpoca = 0 },
                onElegir = { i ->
                    eraFiltro = if (i == 0) null else epocas[i - 1].first
                    eligiendoEpoca = 0
                },
            )
        }

        // ---- el bracket (decision 703) ----------------------------------
        if (eligiendoBracket) {
            val valores = forge.neo.deck.DeckBracket.filterValues()
            DialogoDeLista(
                titulo = forge.neo.NeoText.get("bracket.title"),
                detalle = forge.neo.NeoText.get("bracket.help"),
                opciones = valores.map { forge.neo.deck.DeckBracket.filterLabel(it) },
                onCerrar = { eligiendoBracket = false },
                onElegir = { i ->
                    bracketFiltro = valores[i]
                    eligiendoBracket = false
                },
            )
        }
        bracketDe?.let { m ->
            DialogoDeBracket(
                mazo = m,
                marcado = marcaDe(m),
                onMarcar = { b ->
                    runCatching { forge.neo.deck.DeckBracket.mark(formatoDeLista, m.nombreMazo, b) }
                    marcas++
                    bracketDe = null
                },
                onPorQue = {
                    porQueBracket = m.nombre to (DeckLoader.explicacionDeBracket(m.clave) +
                        "\n\n" + forge.neo.NeoText.get("bracket.help"))
                    bracketDe = null
                },
                onCerrar = { bracketDe = null },
            )
        }
        porQueBracket?.let { (titulo, texto) ->
            MarcoDeDialogo(onCerrar = { porQueBracket = null }) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(titulo, style = MaterialTheme.typography.titleLarge, color = Neo.Texto)
                    Spacer(Modifier.height(8.dp))
                    Text(texto, color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                        BotonPlano(tr("Cerrar")) { porQueBracket = null }
                    }
                }
            }
        }

        // ---- los dialogos de colecciones -------------------------------
        when (val d = dialogo) {
            null -> Unit
            is DialogoColeccion.Nueva -> DialogoDeNombre(
                titulo = tr("Nueva colección"),
                inicial = "",
                onCerrar = { dialogo = null },
                onAceptar = { nombre, error ->
                    onCrearColeccion(nombre) { e ->
                        if (e != null) error(e) else {
                            val mazo = d.moverDespues
                            if (mazo != null) {
                                onMover(mazo, nombre.trim()) { e2 ->
                                    if (e2 != null) error(e2) else {
                                        dialogo = null
                                        coleccion = nombre.trim()
                                    }
                                }
                            } else {
                                dialogo = null
                                coleccion = nombre.trim()
                            }
                        }
                    }
                },
            )
            is DialogoColeccion.MasMazo -> {
                // Uno de Forge no se renombra ni lleva notas: se copia, o se le
                // quita del azar de los rivales (decision 867).
                val acciones: List<Pair<String, () -> Unit>> = buildList {
                    if (d.mazo.origen == DeckLoader.Origen.MIO) {
                        add(tr("Renombrar") to { dialogo = DialogoColeccion.RenombrarMazo(d.mazo) })
                        add(tr("Duplicar") to {
                            onNombreDeCopia(d.mazo) { n -> dialogo = DialogoColeccion.DuplicarMazo(d.mazo, n) }
                        })
                        add(tr("Notas") to {
                            onNotasDe(d.mazo) { t -> dialogo = DialogoColeccion.NotasMazo(d.mazo, t) }
                        })
                    } else {
                        add(tr("Copiar a…") to { dialogo = DialogoColeccion.Mover(d.mazo) })
                    }
                    onEstadisticas?.let { ir -> add(forge.neo.NeoText.get("deck.statistics") to { dialogo = null; ir(d.mazo) }) }
                    val ya = vetado(d.mazo)
                    add(forge.neo.NeoText.get("deck.rivalBan") + (if (ya) "  \u2713" else "") to {
                        runCatching { forge.neo.deck.RivalDecks.ban(formatoDeLista, d.mazo.nombreMazo, !ya) }
                        marcas++
                        dialogo = null
                    })
                    if (recordDe(d.mazo) != null) {
                        add(forge.neo.NeoText.get("deck.record.reset") to { dialogo = DialogoColeccion.RecordACero(d.mazo) })
                    }
                }
                DialogoDeLista(
                    titulo = d.mazo.nombre,
                    opciones = acciones.map { it.first },
                    onCerrar = { dialogo = null },
                    onElegir = { i -> acciones[i].second() },
                )
            }
            // No se deshace: pregunta, y dice lo que se pierde.
            is DialogoColeccion.RecordACero -> DialogoDeLista(
                titulo = d.mazo.nombre,
                detalle = recordDe(d.mazo)?.let {
                    forge.neo.NeoText.get("deck.record.tip", it.won(), it.lost())
                },
                opciones = listOf(forge.neo.NeoText.get("deck.record.reset.yes")),
                onCerrar = { dialogo = null },
            ) {
                runCatching { forge.neo.deck.DeckRecord.clear(formatoDeLista, d.mazo.nombreMazo) }
                marcas++
                dialogo = null
            }
            is DialogoColeccion.DuplicarMazo -> DialogoDeNombre(
                titulo = tr("Duplicar mazo"),
                inicial = d.sugerido,
                marcador = tr("Nombre de la copia"),
                onCerrar = { dialogo = null },
                onAceptar = { nombre, error ->
                    onDuplicarMazo(d.mazo, nombre) { e ->
                        if (e != null) error(e) else dialogo = null
                    }
                },
            )
            is DialogoColeccion.NotasMazo -> DialogoDeNotas(
                titulo = tr("Notas") + " \u00b7 " + d.mazo.nombre,
                inicial = d.texto,
                onCerrar = { dialogo = null },
                onGuardar = { texto, error ->
                    onGuardarNotas(d.mazo, texto) { e ->
                        if (e != null) error(e) else dialogo = null
                    }
                },
            )
            is DialogoColeccion.RenombrarMazo -> DialogoDeNombre(
                titulo = tr("Renombrar mazo"),
                inicial = d.mazo.nombre,
                marcador = tr("Nombre del mazo"),
                onCerrar = { dialogo = null },
                onAceptar = { nombre, error ->
                    onRenombrarMazo(d.mazo, nombre) { e ->
                        if (e != null) error(e) else dialogo = null
                    }
                },
            )
            is DialogoColeccion.Renombrar -> DialogoDeNombre(
                titulo = tr("Renombrar colección"),
                inicial = d.nombre,
                onCerrar = { dialogo = null },
                onAceptar = { nombre, error ->
                    onRenombrarColeccion(d.nombre, nombre) { e ->
                        if (e != null) error(e) else {
                            dialogo = null
                            coleccion = nombre.trim()
                        }
                    }
                },
            )
            is DialogoColeccion.Opciones -> DialogoDeLista(
                titulo = d.nombre,
                opciones = listOf(tr("Renombrar colección"), tr("Borrar colección")),
                onCerrar = { dialogo = null },
            ) { i ->
                dialogo = if (i == 0) DialogoColeccion.Renombrar(d.nombre)
                    else DialogoColeccion.Borrar(d.nombre)
            }
            is DialogoColeccion.Borrar -> {
                var error by remember(d) { mutableStateOf<String?>(null) }
                DialogoDeLista(
                    titulo = tr("¿Borrar la colección \"{0}\"?", d.nombre),
                    detalle = error ?: tr("No se borra ningún mazo: sus {0} mazos vuelven a \"Mis mazos\".",
                        mazos.count { it.coleccion == d.nombre }),
                    opciones = listOf(tr("Borrar colección")),
                    onCerrar = { dialogo = null },
                ) {
                    onBorrarColeccion(d.nombre) { e ->
                        if (e != null) error = e else {
                            dialogo = null
                            coleccion = null
                            deQuien = DeQuien.MIOS
                        }
                    }
                }
            }
            is DialogoColeccion.Mover -> {
                val mazo = d.mazo
                val mio = mazo.origen == DeckLoader.Origen.MIO
                // Los destinos: "Mis mazos" (si no esta ya ahi), las demas
                // colecciones, y crear una nueva.  Un preconstruido no se
                // mueve, se COPIA: el original vuelve en cada arranque.
                val destinos = ArrayList<String?>()
                if (!mio || mazo.coleccion != null) destinos.add(null)
                colecciones.filter { it != mazo.coleccion }.forEach { destinos.add(it) }
                var error by remember(d) { mutableStateOf<String?>(null) }
                DialogoDeLista(
                    titulo = if (mio) tr("Mover a…") else tr("Copiar a…"),
                    detalle = error ?: mazo.nombre,
                    opciones = destinos.map { it ?: tr("Mis mazos") } + tr("Nueva colección…"),
                    onCerrar = { dialogo = null },
                ) { i ->
                    if (i >= destinos.size) {
                        dialogo = DialogoColeccion.Nueva(mazo)
                    } else {
                        val destino = destinos[i]
                        onMover(mazo, destino) { e ->
                            if (e != null) error = e else {
                                dialogo = null
                                coleccion = destino
                                if (destino == null) deQuien = DeQuien.MIOS
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Que dialogo de colecciones hay abierto. */
private sealed interface DialogoColeccion {
    /** Pedir el nombre de una nueva; con [moverDespues], meter ese mazo al crearla. */
    data class Nueva(val moverDespues: DeckLoader.DeckBrief?) : DialogoColeccion
    data class Renombrar(val nombre: String) : DialogoColeccion
    data class Opciones(val nombre: String) : DialogoColeccion
    data class Borrar(val nombre: String) : DialogoColeccion
    data class Mover(val mazo: DeckLoader.DeckBrief) : DialogoColeccion
    data class RenombrarMazo(val mazo: DeckLoader.DeckBrief) : DialogoColeccion
    data class MasMazo(val mazo: DeckLoader.DeckBrief) : DialogoColeccion
    data class DuplicarMazo(val mazo: DeckLoader.DeckBrief, val sugerido: String) : DialogoColeccion
    data class RecordACero(val mazo: DeckLoader.DeckBrief) : DialogoColeccion
    data class NotasMazo(val mazo: DeckLoader.DeckBrief, val texto: String) : DialogoColeccion
}

/**
 * EL MARCO DE UN DIALOGO: velo oscuro que cierra al tocarlo y un panel encima.
 * El mismo aspecto que el de importar dentro del editor.
 */
@Composable
private fun MarcoDeDialogo(onCerrar: () -> Unit, contenido: @Composable () -> Unit) {
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.88f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onCerrar,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .padding(24.dp)
                .widthIn(max = 460.dp)
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Acento.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = cerrarTeclado(),
                )
                .padding(18.dp),
        ) { contenido() }
    }
}

/**
 * Pedir un nombre (de coleccion, o el de la copia de un mazo: decision 263).
 * El error, si lo hay, se ensenya debajo.
 */
@Composable
internal fun DialogoDeNombre(
    titulo: String,
    inicial: String,
    onCerrar: () -> Unit,
    onAceptar: (String, (String) -> Unit) -> Unit,
    marcador: String = tr("Nombre de la colección (por ejemplo, \"Sets de 2010\")"),
) {
    var texto by remember { mutableStateOf(inicial) }
    var error by remember { mutableStateOf<String?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    val aceptar = {
        if (!ocupado && texto.isNotBlank()) {
            ocupado = true
            onAceptar(texto) { e ->
                ocupado = false
                error = e
            }
        }
    }
    MarcoDeDialogo(onCerrar = { if (!ocupado) onCerrar() }) {
        Column {
            Text(titulo, style = MaterialTheme.typography.titleLarge, color = Neo.Texto)
            Spacer(Modifier.height(12.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Neo.Mesa)
                    .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                BasicTextField(
                    value = texto,
                    onValueChange = { texto = it; error = null },
                    singleLine = true,
                    textStyle = TextStyle(color = Neo.Texto, fontSize = 15.sp),
                    cursorBrush = SolidColor(Neo.Acento),
                    // El ✓ del teclado acepta (decision 323): en un movil
                    // apaisado el teclado tapa los botones del dialogo.
                    keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                        imeAction = androidx.compose.ui.text.input.ImeAction.Done,
                    ),
                    keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { aceptar() }),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (texto.isEmpty()) {
                    Text(
                        marcador,
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 14.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (error != null) {
                Spacer(Modifier.height(10.dp))
                Text(error ?: "", color = Neo.Aviso, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                BotonPlano(tr("Cancelar"), habilitado = !ocupado) { onCerrar() }
                Spacer(Modifier.width(10.dp))
                BotonGrande(tr("Aceptar"), habilitado = !ocupado && texto.isNotBlank()) { aceptar() }
            }
        }
    }
}

/**
 * LAS NOTAS DE UN MAZO (decision 711): texto libre de varias lineas, que se
 * guarda dentro del `.dck` (`forge.neo.deck.DeckNotes`, el del escritorio por
 * el jar).  Sin el "OK" del teclado: alli el Intro es un salto de linea.
 */
@Composable
internal fun DialogoDeNotas(
    titulo: String,
    inicial: String,
    onCerrar: () -> Unit,
    onGuardar: (String, (String) -> Unit) -> Unit,
) {
    var texto by remember { mutableStateOf(inicial) }
    var error by remember { mutableStateOf<String?>(null) }
    var ocupado by remember { mutableStateOf(false) }
    MarcoDeDialogo(onCerrar = { if (!ocupado) onCerrar() }) {
        Column {
            Text(titulo, style = MaterialTheme.typography.titleLarge, color = Neo.Texto,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(
                tr("Lo que quieras recordar de este mazo: qué probar, qué cambiar, cómo juega. Se guardan dentro del mazo."),
                color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(10.dp))
            // LOS BOTONES AL LADO DEL CUADRO, NO DEBAJO: con el teclado abierto
            // en horizontal solo se ve la franja del cuadro, y "Guardar" debajo
            // quedaba tapado (visto en el emulador).  Aqui el Intro es un salto
            // de linea, asi que el teclado no puede guardar como en los nombres.
            Row(verticalAlignment = Alignment.Top) {
                Box(
                    Modifier
                        .weight(1f)
                        .heightIn(min = 120.dp, max = 220.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Neo.Mesa)
                        .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    BasicTextField(
                        value = texto,
                        onValueChange = {
                            if (it.length <= forge.neo.deck.DeckNotes.MAX) { texto = it; error = null }
                        },
                        textStyle = TextStyle(color = Neo.Texto, fontSize = 15.sp),
                        cursorBrush = SolidColor(Neo.Acento),
                        modifier = Modifier.fillMaxWidth().heightIn(min = 100.dp),
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(horizontalAlignment = Alignment.End) {
                    BotonGrande(tr("Guardar"), habilitado = !ocupado) {
                        ocupado = true
                        onGuardar(texto) { e ->
                            ocupado = false
                            error = e
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    BotonPlano(tr("Cancelar"), habilitado = !ocupado) { onCerrar() }
                }
            }
            if (error != null) {
                Spacer(Modifier.height(10.dp))
                Text(error ?: "", color = Neo.Aviso, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Una lista de opciones de un toque, con un texto opcional debajo del titulo. */
@Composable
private fun DialogoDeLista(
    titulo: String,
    detalle: String? = null,
    opciones: List<String>,
    onCerrar: () -> Unit,
    onElegir: (Int) -> Unit,
) {
    MarcoDeDialogo(onCerrar = onCerrar) {
        Column {
            Text(titulo, style = MaterialTheme.typography.titleLarge, color = Neo.Texto,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detalle != null) {
                Spacer(Modifier.height(4.dp))
                Text(detalle, color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.heightIn(max = 320.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                itemsDeLista(opciones.indices.toList()) { i ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Neo.Mesa)
                            .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
                            .clickable { onElegir(i) }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
                    ) {
                        Text(opciones[i], color = Neo.Texto, fontSize = 14.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                BotonPlano(tr("Cancelar")) { onCerrar() }
            }
        }
    }
}

/**
 * LA PASTILLA DEL BRACKET (decision 703): "B3".  Rellena si lo has puesto tu,
 * solo el borde si es el que calcula Forge.  Un toque abre [DialogoDeBracket];
 * el toque no llega a la baldosa.  Con un minimo de 32x26 dp para el dedo.
 */
@Composable
private fun PastillaDeBracket(bracket: Int, marcado: Boolean, onPulsar: () -> Unit,
                              modifier: Modifier = Modifier) {
    Box(
        modifier
            .sizeIn(minWidth = 32.dp, minHeight = 26.dp)
            .clickable(onClick = onPulsar),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            forge.neo.NeoText.get("bracket.badge", bracket),
            color = if (marcado) Neo.Mesa else Neo.Texto,
            style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold),
            maxLines = 1,
            modifier = Modifier
                .clip(RoundedCornerShape(5.dp))
                .background(if (marcado) Neo.Acento else Neo.Mesa.copy(alpha = 0.88f))
                .border(1.dp, Neo.Acento, RoundedCornerShape(5.dp))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

/** "No para rivales" (decision 867): se quita desde "Mas...". */
@Composable
private fun PastillaDeVetado(modifier: Modifier = Modifier) {
    Text(
        forge.neo.NeoText.get("deck.rivalBan.badge"),
        color = Neo.Aviso,
        style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Neo.Mesa.copy(alpha = 0.88f))
            .border(1.dp, Neo.Aviso, RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** Las partidas ganadas y perdidas con el (decision 873); se pone a cero desde "Mas...". */
@Composable
private fun PastillaDeRecord(record: forge.neo.deck.DeckRecord, modifier: Modifier = Modifier) {
    Text(
        forge.neo.NeoText.get("deck.record.badge", record.won(), record.lost()),
        color = Neo.Texto,
        style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Neo.Mesa.copy(alpha = 0.88f))
            .border(1.dp, Neo.Borde, RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/**
 * EL BRACKET DE UN MAZO (decision 703): el calculado, el tuyo, ponerlo del 1
 * al 5, volver al calculado y el porque.  Todo desliza: en un movil en
 * horizontal no cabe de alto.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun DialogoDeBracket(
    mazo: DeckLoader.DeckBrief,
    marcado: Int?,
    onMarcar: (Int?) -> Unit,
    onPorQue: () -> Unit,
    onCerrar: () -> Unit,
) {
    val nombre = { b: Int -> b.toString() + " \u00b7 " + forge.neo.deck.DeckBracket.name(b) }
    MarcoDeDialogo(onCerrar = onCerrar) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(mazo.nombre, style = MaterialTheme.typography.titleLarge, color = Neo.Texto,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(forge.neo.NeoText.get("bracket.calculated", nombre(mazo.bracket)),
                color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium)
            if (marcado != null) {
                Text(forge.neo.NeoText.get("bracket.marked", nombre(marcado)),
                    color = Neo.Acento, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(10.dp))
            for (b in 1..forge.neo.deck.DeckBracket.MAX) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (marcado == b) Neo.Acento.copy(alpha = 0.22f) else Neo.Mesa)
                        .border(1.dp, if (marcado == b) Neo.Acento else Neo.Borde, RoundedCornerShape(8.dp))
                        .clickable { onMarcar(b) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(forge.neo.NeoText.get("bracket.filter.n", b, forge.neo.deck.DeckBracket.name(b)),
                        color = Neo.Texto, fontSize = 14.sp)
                }
            }
            Spacer(Modifier.height(6.dp))
            // EN FLOWROW: en vertical, con la marca puesta, los tres botones no
            // caben en una fila ("Cerrar" se salia y el resto encogia la letra).
            // El que no cabe, baja.
            androidx.compose.foundation.layout.FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                BotonPlano(forge.neo.NeoText.get("bracket.why")) { onPorQue() }
                if (marcado != null) BotonPlano(forge.neo.NeoText.get("bracket.unmark")) { onMarcar(null) }
                BotonPlano(tr("Cerrar")) { onCerrar() }
            }
        }
    }
}

/**
 * UNA BALDOSA.  La carta del comandante, el nombre del mazo y poco mas.
 *
 * El escalado del elegido es 1.04 y no 1.15: en una rejilla apretada, una
 * baldosa que crece mucho se mete debajo de sus vecinas y parece un fallo de
 * dibujo.  Lo que dice "esta es" es el marco dorado y el brillo; la escala solo
 * lo acompanya.
 */
@Composable
private fun BaldosaDeMazo(
    mazo: DeckLoader.DeckBrief,
    elegido: Boolean,
    onPulsar: () -> Unit,
    onAmpliar: () -> Unit = { Zoom.mostrar(mazo.comandante) },
    /** El bracket que vale (decision 703), 0 = no se ensenya. */
    bracket: Int = 0,
    marcado: Boolean = false,
    onBracket: () -> Unit = {},
    /** Marcado para que no les toque a los rivales al azar (decision 867). */
    vetado: Boolean = false,
    record: forge.neo.deck.DeckRecord? = null,
) {
    val escala by animateFloatAsState(
        targetValue = if (elegido) 1.04f else 1f,
        animationSpec = tween(180),
        label = "escala",
    )

    Column(
        modifier = Modifier
            .scale(escala)
            // SIN clip.  El halo del elegido se sale a proposito por los cuatro
            // lados, y recortarlo a la baldosa lo dejaba en una linea de color
            // pegada al borde que no se veia.  Por eso tambien la pulsacion va
            // sin  indication: la onda de Material necesitaria ese recorte.
            // Toque corto elige el mazo, toque largo LEE al comandante.  Es el
            // mismo gesto que en la mesa y en el dialogo (seccion 7.3), y aqui
            // contesta la pregunta que se hace de verdad en esta pantalla: "y
            // este que hace?".
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onLongClick = onAmpliar,
                onClick = onPulsar,
            )
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier.drawBehind {
                // El halo va DETRAS de la carta y sale del color de su
                // identidad: asi la seleccion se ve incluso de reojo, que es
                // como se mira una rejilla mientras se decide.
                if (!elegido) return@drawBehind
                val centro = Offset(size.width / 2f, size.height / 2f)
                val radio = size.maxDimension * 0.62f
                drawCircle(
                    brush = Mana.halo(mazo.colores, radio, centro),
                    radius = radio,
                    center = centro,
                )
            }
        ) {
            val cara = mazo.comandante
            if (cara != null) {
                CardFace(cara, Modifier.fillMaxWidth(), destacada = elegido)
            } else {
                // Sin portada NO se deja un hueco gris: se dice que pasa.  Un
                // mazo sin cartas legibles es un problema, y callarselo lo
                // convierte en "esa baldosa que no carga nunca".
                CardFace(
                    CardBrief(nombre = mazo.nombre, tipo = tr("mazo sin cartas legibles")),
                    Modifier.fillMaxWidth(),
                    destacada = elegido,
                )
            }

            if (elegido) Reflejo(Modifier.matchParentSize())
            // EL BRACKET (decision 703): arriba a la izquierda, sobre el arte y
            // bajo la barra del nombre, como en el escritorio.
            if (bracket > 0) BoxWithConstraints(Modifier.matchParentSize()) {
                PastillaDeBracket(
                    bracket, marcado, onBracket,
                    Modifier.align(Alignment.TopStart).padding(start = 4.dp, top = maxWidth * 0.15f),
                )
            }
            // Debajo de la del bracket y encima del arte: la baldosa mide lo mismo.
            if (vetado) BoxWithConstraints(Modifier.matchParentSize()) {
                PastillaDeVetado(Modifier.align(Alignment.TopStart).padding(
                    start = 4.dp, end = 4.dp, top = maxWidth * 0.15f + (if (bracket > 0) 28.dp else 0.dp)))
            }
            // Y el record, el ultimo de la columna (decision 873).
            if (record != null) BoxWithConstraints(Modifier.matchParentSize()) {
                val encima = (if (bracket > 0) 28.dp else 0.dp) + (if (vetado) 24.dp else 0.dp)
                PastillaDeRecord(record, Modifier.align(Alignment.TopStart).padding(
                    start = 4.dp, end = 4.dp, top = maxWidth * 0.15f + encima))
            }
            // REGLAS DE LA CASA (decision 470): la tira encima de la carta, que
            // no se confunda con un mazo normal.
            if (mazo.reglasCasa) {
                Text(
                    forge.neo.NeoText.get("deck.houseRules.badge"),
                    color = Neo.Mesa,
                    style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 26.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(4.dp))
                        .background(Neo.Aviso)
                        .padding(horizontal = 8.dp, vertical = 2.dp),
                )
            }
        }

        Spacer(Modifier.height(6.dp))

        Text(
            text = mazo.nombre,
            color = if (elegido) Neo.Texto else Neo.TextoSuave,
            style = TextStyle(
                fontSize = 12.sp,
                fontWeight = if (elegido) FontWeight.SemiBold else FontWeight.Normal,
            ),
            textAlign = TextAlign.Center,
            // Tres lineas y no dos (decision 606): los nombres largos de los
            // mazos traidos de Forge ("S2610-Izzet Spellementals (S2610)") se
            // cortaban justo en lo que los distingue.
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(3.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            IdentidadDeColor(mazo.colores, tamano = 11.dp)
            Spacer(Modifier.width(6.dp))
            Text(
                // La edicion y el numero de cartas en el mismo renglon: son las
                // dos cosas que se comparan entre mazos parecidos, y separadas
                // obligan a mirar dos sitios.
                if (mazo.edicion.isBlank()) "" + mazo.cartas
                else mazo.edicion + "  -  " + mazo.cartas,
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 10.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * UN MAZO EN LA LISTA (decision 606): la portada pequenya, el nombre ENTERO,
 * los colores, la edicion y las cartas.  Toque corto elige, largo amplia la
 * portada, como en la rejilla.
 */
@Composable
private fun FilaDeMazo(
    mazo: DeckLoader.DeckBrief,
    elegido: Boolean,
    onPulsar: () -> Unit,
    bracket: Int = 0,
    marcado: Boolean = false,
    onBracket: () -> Unit = {},
    /** Marcado para que no les toque a los rivales al azar (decision 867). */
    vetado: Boolean = false,
    record: forge.neo.deck.DeckRecord? = null,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (elegido) Neo.Acento.copy(alpha = 0.18f) else Neo.Panel)
            .border(1.dp, if (elegido) Neo.Aviso else Neo.Borde, RoundedCornerShape(8.dp))
            .combinedClickable(
                interactionSource = null,
                indication = null,
                onLongClick = { mazo.comandante?.let { Zoom.mostrar(it) } },
                onClick = onPulsar,
            )
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(40.dp)) {
            CardFace(
                mazo.comandante ?: CardBrief(nombre = mazo.nombre, tipo = ""),
                Modifier.fillMaxWidth(),
                esquina = 4.dp,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                mazo.nombre,
                color = Neo.Texto,
                style = TextStyle(fontSize = 15.sp, fontWeight = if (elegido) FontWeight.SemiBold else FontWeight.Normal),
            )
            val detalle = listOfNotNull(
                mazo.comandante?.nombre?.takeIf { it != mazo.nombre },
                mazo.edicion.takeIf { it.isNotBlank() },
            ).joinToString("  \u00b7  ")
            if (detalle.isNotEmpty()) {
                Text(detalle, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp),
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(10.dp))
        if (bracket > 0) {
            PastillaDeBracket(bracket, marcado, onBracket)
            Spacer(Modifier.width(10.dp))
        }
        if (vetado) {
            PastillaDeVetado()
            Spacer(Modifier.width(10.dp))
        }
        if (record != null) {
            PastillaDeRecord(record)
            Spacer(Modifier.width(10.dp))
        }
        IdentidadDeColor(mazo.colores, tamano = 13.dp)
        Spacer(Modifier.width(10.dp))
        Text("" + mazo.cartas, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
    }
}

/**
 * EL REFLEJO DEL MAZO ELEGIDO.
 *
 * Una banda diagonal clara que cruza la carta cada dos segundos y medio.  Es la
 * primera cosa puramente decorativa del proyecto y por eso lleva las tres
 * cautelas de la seccion 7.1 escritas encima:
 *
 * 1. SOLO EN UNA CARTA.  El elegido, y no hay dos.  Treinta reflejos a la vez
 *    serian treinta animaciones y una mesa ilegible.
 * 2. NO TAPA NADA.  Blanco al 10%: se ve el movimiento, se sigue leyendo el
 *    nombre por debajo.  Si hubiera que subirlo para que se notara, sobraria.
 * 3. SE PARA SOLO.  Es un rememberInfiniteTransition dentro de un  if
 *    (elegido), asi que al cambiar de mazo el anterior deja de animarse; no hay
 *    nada que apagar a mano y no queda ningun reloj vivo de fondo.
 */
@Composable
internal fun Reflejo(modifier: Modifier = Modifier) {
    val reloj = rememberInfiniteTransition(label = "reflejo")
    val avance by reloj.animateFloat(
        initialValue = -0.4f,
        targetValue = 1.4f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2500, easing = LinearEasing),
        ),
        label = "avance",
    )
    Box(
        modifier.drawBehind {
            val ancho = size.width
            val alto = size.height
            val x = avance * ancho
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.10f),
                        Color.Transparent,
                    ),
                    start = Offset(x - ancho * 0.18f, 0f),
                    end = Offset(x + ancho * 0.18f, alto),
                ),
            )
        }
    )
}

@Composable
internal fun FiltroDeColor(mascara: Int, activo: Boolean, onPulsar: () -> Unit) {
    val color = Mana.color(mascara)
    Box(
        Modifier
            .size(30.dp)
            .clip(CircleShape)
            // Apagado se pinta el color mezclado con la mesa y NO en gris: en
            // gris los cinco filtros se ven iguales y hay que leer la letra
            // para saber cual es cual.
            .background(if (activo) color else Mana.mezcla(color, 0.25f))
            .border(
                width = if (activo) 2.dp else 1.dp,
                color = if (activo) Neo.Texto else Neo.Borde,
                shape = CircleShape,
            )
            .clickable(onClick = onPulsar),
        contentAlignment = Alignment.Center,
    ) {
        // El SIMBOLO de mana de Forge si esta puesto el ajuste (decision 733,
        // Discord 26-11-2026: *"Can mana symbols also be displayed on this
        // interface?"*), el mismo que va debajo de cada mazo.  Sin el ajuste,
        // la letra de siempre.
        SimboloOLetra(Mana.letra(mascara), activo, 22.dp, 14.sp)
    }
}

/**
 * Lo de dentro de un filtro de color: el simbolo de mana de Forge (decision
 * 733) o, sin el ajuste de simbolos o sin simbolo para esa letra ("M" de
 * multicolor), la letra.  Apagado, el simbolo va medio transparente, como la
 * letra va en gris.
 */
@Composable
internal fun SimboloOLetra(letra: String, activo: Boolean, lado: androidx.compose.ui.unit.Dp,
                           tamLetra: androidx.compose.ui.unit.TextUnit) {
    val icono = remember(letra) { IconosDeMana.de(letra) }
    if (icono != null) {
        androidx.compose.foundation.Image(
            icono, contentDescription = letra,
            modifier = Modifier.size(lado),
            alpha = if (activo) 1f else 0.55f,
            filterQuality = androidx.compose.ui.graphics.FilterQuality.High,
        )
    } else {
        Text(letra, color = if (activo) Neo.Mesa else Neo.TextoSuave,
            style = TextStyle(fontSize = tamLetra, fontWeight = FontWeight.Bold))
    }
}

/**
 * El titulo del pie.  Con comandante, quien lo lleva AHORA (el elegido para la
 * proxima partida, decision 184).  Sin el, el NOMBRE DEL MAZO: la carta de la
 * portada ya se ve en la baldosa, y lo que distingue un mazo de otro es su
 * nombre (decision 603).
 */
private fun tituloDelPie(mazo: DeckLoader.DeckBrief?, usaComandante: Boolean,
                         comandante: String?, azar: String?): String =
    if (azar != null) tr("Al azar")
    else if (mazo == null) tr("Ningún mazo elegido")
    else if (!usaComandante) mazo.nombre
    else (if (mazo.comandante != null) comandante else null)
        ?: mazo.comandante?.nombre ?: mazo.nombre

@Composable
private fun Buscador(texto: String, placeholder: String = tr("Buscar mazo o comandante"),
    modifier: Modifier = Modifier.width(230.dp), onCambio: (String) -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Neo.Panel)
            .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        // BasicTextField y no un TextField de Material: aquel trae etiqueta
        // flotante, linea de abajo y 56 dp de alto que no hacen falta aqui y
        // que no se parecen a nada mas del juego.
        BasicTextField(
            value = texto,
            onValueChange = onCambio,
            singleLine = true,
            textStyle = TextStyle(color = Neo.Texto, fontSize = 14.sp),
            cursorBrush = SolidColor(Neo.Acento),
            modifier = Modifier.fillMaxWidth(),
        )
        if (texto.isEmpty()) {
            Text(
                placeholder,
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 14.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun BarraDeAccion(
    mazo: DeckLoader.DeckBrief?,
    usaComandante: Boolean,
    ajusteRivales: AjusteDeRivales,
    maxRivales: Int,
    onJugar: (DeckLoader.DeckBrief) -> Unit,
    onMirar: (DeckLoader.DeckBrief) -> Unit,
    onEditar: (DeckLoader.DeckBrief) -> Unit,
    onAbrirRivales: () -> Unit,
    compacta: Boolean,
    /** Llevar el mazo a una coleccion (copiarlo, si no es tuyo).  null = sin colecciones. */
    onMover: ((DeckLoader.DeckBrief) -> Unit)? = null,
    /**
     * "Mas..." del mazo elegido, si es tuyo: renombrar, duplicar y notas
     * (decisiones 709 y 711).  null = aqui no hay colecciones.  Un boton y no
     * tres: en horizontal la barra ya va justa y el nombre del comandante se
     * cortaba.  Uno de Forge lo lleva EN VEZ de "Mover" (decision 867).
     */
    onRenombrar: ((DeckLoader.DeckBrief) -> Unit)? = null,
    comandante: String? = null,
    hayComandante: Boolean = false,
    onComandante: (() -> Unit)? = null,
    /** Con tu mazo al azar: de que lista y cuantos ("de Mis mazos - 12 mazos"). */
    azar: String? = null,
    /** Jugar (true) o mirar (false) al azar.  null = no se puede (lista vacia). */
    onAzar: ((Boolean) -> Unit)? = null,
    /**
     * Aun faltan mazos por leer (decision 787): tus mazos ya se ven, pero
     * jugar, mirar y los rivales esperan a la lista entera, porque los rivales
     * al azar salen de ella.
     */
    ocupado: Boolean = false,
) {
    // EN VERTICAL (decision 281): quien juega y "Jugar" arriba, y el resto de
    // botones debajo en una fila que salta.  En una sola fila no cabian y
    // "Jugar" se quedaba sin texto en el borde.
    if (LocalPantallaEstrecha.current) {
        Column(
            Modifier.fillMaxWidth().background(Neo.Panel).padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    tituloDelPie(mazo, usaComandante, comandante, azar),
                    color = if (mazo == null && azar == null) Neo.TextoSuave else Neo.Texto,
                    style = if (usaComandante || mazo == null) MaterialTheme.typography.titleMedium
                        else TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(10.dp))
                BotonGrande(tr("Jugar"), habilitado = !ocupado && (mazo != null || onAzar != null)) {
                    if (onAzar != null) onAzar(true) else mazo?.let(onJugar)
                }
            }
            FilaQueSalta(Modifier.fillMaxWidth().padding(top = 6.dp)) {
                BotonPlano(tr("Editar"), habilitado = mazo != null) { mazo?.let(onEditar) }
                val deForge = onRenombrar != null && mazo?.origen == DeckLoader.Origen.PRECON
                if (onMover != null && !deForge) {
                    BotonPlano(tr("Mover"), habilitado = mazo != null) { mazo?.let(onMover) }
                }
                // Con uno de Forge, "Mas..." va EN EL SITIO de "Mover" y lleva
                // dentro "Copiar a..." (decision 867): la barra mide lo mismo.
                if (onRenombrar != null && mazo != null) {
                    BotonPlano(tr("Más…")) { onRenombrar(mazo) }
                }
                BotonPlano(tr("Ver a la IA"), habilitado = !ocupado && (mazo != null || onAzar != null)) {
                    if (onAzar != null) onAzar(false) else mazo?.let(onMirar)
                }
                if (onComandante != null && mazo?.comandante != null) {
                    BotonPlano(tr("Comandante"), habilitado = hayComandante, onPulsar = onComandante)
                }
                BotonPlano(tr("Rivales"), habilitado = !ocupado, onPulsar = onAbrirRivales)
            }
            Text(
                resumenDeRivales(ajusteRivales, maxRivales),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        return
    }
    Row(
        Modifier
            .fillMaxWidth()
            .background(Neo.Panel)
            .padding(horizontal = if (compacta) 12.dp else 20.dp,
                vertical = if (compacta) 4.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            // Sin comandante, el NOMBRE DEL MAZO y no su carta portada, y
            // encogiendo la letra para que quepa entero: un jugador los llama
            // "Standard-2026-10-Selesnya Ouroboroid" y aqui salia la carta
            // clave (Discord, 01-11-2026).
            TextoQueCabe(
                tituloDelPie(mazo, usaComandante, comandante, azar),
                color = if (mazo == null && azar == null) Neo.TextoSuave else Neo.Texto,
                style = MaterialTheme.typography.titleMedium,
                minimo = 10.sp,
            )
            if (!compacta) Text(
                if (azar != null) azar
                else if (mazo == null) {
                    if (usaComandante) tr("Toca un comandante para elegirlo") else tr("Toca un mazo para elegirlo")
                }
                // Sin comandante el nombre ya va encima: no se repite.
                else listOfNotNull(
                    if (usaComandante) mazo.nombre + (if (mazo.edicion.isBlank()) "" else " [" + mazo.edicion + "]")
                        else mazo.edicion.ifBlank { null }?.let { "[$it]" },
                    tr("{0} cartas", mazo.cartas),
                    if (mazo.origen == DeckLoader.Origen.PRECON) tr("preconstruido")
                        else mazo.coleccion ?: tr("tuyo"),
                ).joinToString("  -  "),
                color = Neo.TextoSuave,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(16.dp))

        // DOS BOTONES, y el de jugar es el grande.
        //
        // Mirar no desaparece ahora que se puede jugar: ver a la IA llevar un
        // mazo es la forma mas barata de entender una carta rara sin gastar una
        // partida, y ademas es el unico camino que prueba la mesa sin gestos de
        // por medio cuando algo se rompe.
        // Editar sale TAMBIEN en los preconstruidos, como en el PC: es la unica
        // forma de ver que lleva un mazo antes de jugarlo (informe de itch.io,
        // 27-09-2026).  Es seguro - el editor trabaja sobre una COPIA, salir sin
        // guardar no toca nada y guardar deja un mazo tuyo con su nombre.
        BotonPlano(tr("Editar"), habilitado = mazo != null) { mazo?.let(onEditar) }
        Spacer(Modifier.width(12.dp))
        val deForge = onRenombrar != null && mazo?.origen == DeckLoader.Origen.PRECON
        if (onMover != null && !deForge) {
            BotonPlano(tr("Mover"), habilitado = mazo != null) { mazo?.let(onMover) }
            Spacer(Modifier.width(12.dp))
        }
        // Los dos juntos, solo con un mazo TUYO (decision 709): con uno de Forge
        // le quitaban sitio al nombre del comandante, que se cortaba ("Almirante
        // Azofar, la Inh...") en un movil en horizontal.  Con uno de Forge,
        // "Mas..." va en el sitio de "Mover" y lleva dentro "Copiar a..." (867).
        if (onRenombrar != null && mazo != null) {
            BotonPlano(tr("Más…")) { onRenombrar(mazo) }
            Spacer(Modifier.width(12.dp))
        }
        // "Ver a la IA" y no "Mirar": en ingles salia "View", y quien lo pulsaba
        // esperaba la lista del mazo, no una partida de IA contra IA.
        BotonPlano(tr("Ver a la IA"), habilitado = !ocupado && (mazo != null || onAzar != null)) {
            if (onAzar != null) onAzar(false) else mazo?.let(onMirar)
        }
        Spacer(Modifier.width(12.dp))

        // CON QUE COMANDANTE (decision 184), antes de "Rivales" porque va con
        // TU mazo.  Dice quien lo lleva sin abrirlo, como el de rivales; y
        // apagado si el mazo no tiene otra carta que pueda llevarlo (sigue
        // ahi: un boton que aparece y desaparece hace bailar la barra).
        if (onComandante != null && mazo?.comandante != null) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                BotonPlano(tr("Comandante"), habilitado = hayComandante, onPulsar = onComandante)
                Spacer(Modifier.height(3.dp))
                if (!compacta) Text(
                    comandante ?: mazo.comandante.nombre,
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 10.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 150.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
        }

        // CONTRA QUIEN JUEGAS, a un toque y **sin abrirlo para saberlo**.
        //
        // El boton dice como esta configurado ("2 rivales - IA agresiva"), asi
        // que el caso normal - un rival, mazo aleatorio - no cuesta ni un toque
        // de mas: se da a Jugar como siempre.  Commander se juega a cuatro, y
        // hasta ahora aqui no habia forma de pedirlo.
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            BotonPlano(tr("Rivales"), habilitado = !ocupado, onPulsar = onAbrirRivales)
            Spacer(Modifier.height(3.dp))
            if (!compacta) Text(
                // En un formato de duelo el boton sigue valiendo - se elige la
                // IA y el mazo del rival - pero no promete cuatro jugadores.
                resumenDeRivales(ajusteRivales, maxRivales),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 10.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 240.dp),
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.End) {
            BotonGrande(tr("Jugar"), habilitado = !ocupado && (mazo != null || onAzar != null)) {
                if (onAzar != null) onAzar(true) else mazo?.let(onJugar)
            }
            Spacer(Modifier.height(3.dp))
            if (!compacta) Text(
                if (azar != null) tr("t\u00fa con un mazo al azar, contra la IA")
                else tr("t\u00fa con este mazo, contra la IA"),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 10.sp),
            )
        }
    }
}

/**
 * Lo que dice "Rivales" debajo, sin abrirlo: cuantos e IA y, si has elegido el
 * mazo de alguno, CUAL (itch.io, 09-10-2026: *"it would be nice if when you
 * select the deck for the AI commander that it actually updates the UI to show
 * the deck name"*).  El dialogo vuelve arriba al elegir y la fila con el nombre
 * se quedaba fuera de la vista: fuera, nada decia que se hubiera elegido.
 */
internal fun resumenDeRivales(a: AjusteDeRivales, maxRivales: Int): String {
    val base = if (maxRivales > 1) a.resumen
    else tr("duelo") + "  -  " + tr("IA {0}", a.perfil.etiqueta.lowercase())
    val nombres = a.mazosPedidos().take(if (maxRivales > 1) a.cuantos else 1)
        .filterNotNull().map { nombreDeMazoDeRival(it) }
    return if (nombres.isEmpty()) base else tr("contra {0}", nombres.joinToString(", ")) + "  -  " + base
}

/** El nombre de un mazo por su clave ("PRECON/Ahoy Mateys [LCC] [2023]" -> "Ahoy Mateys"). */
private fun nombreDeMazoDeRival(clave: String): String {
    DeckLoader.coleccionDeAzar(clave)?.let { return tr("Al azar de {0}", it) }
    DeckLoader.listaDeAzar(clave)?.let {
        if (it == DeckLoader.LISTA_GENERADA) return tr("Uno nuevo en cada partida")
        return tr("Al azar de {0}", if (it == "mine") tr("Mis mazos") else tr("Los de Forge"))
    }
    return clave.substringAfterLast('/').replace(Regex("""\s*\[[^\]]*\]"""), "").trim()
}

@Composable
private fun Vacio(sinMazos: Boolean, tituloFormato: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                if (sinMazos) tr("Todav\u00eda no hay ning\u00fan mazo de {0}", tituloFormato)
                else tr("Ning\u00fan mazo encaja con el filtro"),
                color = Neo.Texto,
                style = MaterialTheme.typography.titleMedium,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                // Falla ruidoso: una rejilla vacia sin explicacion es
                // exactamente el fallo que documenta el paso 0 del plan (sin
                // res/adventure la pantalla salia vacia y sin decir nada). Sin
                // preconstruidos (faltan en res/, o el formato no trae) queda
                // "Nuevo mazo" o "Importar" para llenar la rejilla.
                if (sinMazos) tr("Monta uno con \"Nuevo mazo\" o pega uno con \"Importar\"")
                // Decision 325: tambien formato y expansion, asi que "algun filtro".
                else tr("Prueba a quitar alg\u00fan filtro o a vaciar la b\u00fasqueda"),
                color = Neo.TextoSuave,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

/**
 * Los mazos de los que sale tu mazo al azar (decision 222).  Las mismas listas
 * que las pestanyas: "mine" son todos los tuyos (como la pestanya), "stock" los
 * del motor, "all" todos y "c:X" los de la coleccion X.
 */
internal fun poolAlAzar(mazos: List<DeckLoader.DeckBrief>, clave: String): List<DeckLoader.DeckBrief> =
    when {
        clave.startsWith("c:") -> mazos.filter { it.coleccion == clave.substring(2) }
        clave == "mine" -> mazos.filter { it.origen == DeckLoader.Origen.MIO }
        clave == "stock" -> mazos.filter { it.origen == DeckLoader.Origen.PRECON }
        else -> mazos
    }

private fun nombreDeAzar(clave: String): String = when {
    clave.startsWith("c:") -> clave.substring(2)
    clave == "mine" -> tr("Mis mazos")
    clave == "stock" -> tr("Los de Forge")
    else -> tr("Todos")
}

/**
 * DE QUIEN ES EL MAZO.  Tuyo, del motor, o da igual.
 *
 * No es un filtro mas: es **la primera pregunta** que se hace quien abre esta
 * pantalla, y hasta hoy no tenia respuesta - los 173 preconstruidos que trae
 * Forge y el que acabas de importar salian mezclados por orden alfabetico.
 */
private enum class DeQuien(val etiqueta: String) {
    MIOS(tr("Mis mazos")),
    FORGE(tr("Los de Forge")),
    TODOS(tr("Todos")),
    ;

    fun admite(m: DeckLoader.DeckBrief): Boolean = when (this) {
        TODOS -> true
        MIOS -> m.origen == DeckLoader.Origen.MIO
        FORGE -> m.origen == DeckLoader.Origen.PRECON
    }
}

/**
 * Una pestanya con su cuenta dentro.
 *
 * El numero va pegado y no en un renglon aparte porque es **la mitad de la
 * informacion**: "Mis mazos 0" y "Mis mazos 12" llevan a sitios distintos, y
 * enterarse despues de cambiar de pestanya cuesta un viaje de ida y vuelta.
 */
@Composable
private fun PestanyaDeMazos(
    texto: String,
    /** Negativo = sin numero (el "+" de crear coleccion). */
    cuantos: Int,
    activa: Boolean,
    habilitada: Boolean,
    /** Mantener pulsado: las opciones de una coleccion.  null = nada. */
    onMantener: (() -> Unit)? = null,
    onPulsar: () -> Unit,
) {
    val tinta = when {
        activa -> Neo.Mesa
        habilitada -> Neo.Texto
        else -> Neo.TextoSuave.copy(alpha = .45f)
    }
    Row(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .background(if (activa) Neo.Acento else Neo.Panel)
            .border(
                1.dp,
                if (activa) Neo.Acento else Neo.Borde,
                RoundedCornerShape(20.dp),
            )
            .combinedClickable(
                enabled = habilitada,
                onLongClick = onMantener,
                onClick = { if (!activa) onPulsar() },
            )
            .padding(horizontal = 14.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(texto, color = tinta, fontSize = 13.sp,
            fontWeight = if (activa) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
        if (cuantos >= 0) Text(
            "" + cuantos,
            color = if (activa) Neo.Mesa.copy(alpha = .75f) else Neo.TextoSuave,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
        )
    }
}
