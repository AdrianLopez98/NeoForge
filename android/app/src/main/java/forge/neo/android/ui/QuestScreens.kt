package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import forge.neo.android.engine.QuestBridge
import forge.neo.android.engine.QuestMatch

/**
 * LA AVENTURA: elegir cual, montar una nueva y el cuartel general.
 *
 * Es el modo mas grande del juego - el escritorio lo describe como *"el bucle
 * entero: duelos, 37 desafios, 93 mundos, tienda de sobres y de venta, bazar
 * con mejoras y mascotas, sobre de premio, coleccion y constructor con tus
 * cartas"* - y aqui no se recorta nada: lo que cambia es como se toca.
 *
 * La logica no vive en estas pantallas.  Todo pasa por `QuestBridge`, que
 * llama al motor en su hilo y devuelve retratos inmutables (decision 12).
 */

// ======================================================================
//  Elegir aventura
// ======================================================================

/**
 * La lista de aventuras guardadas.
 *
 * Se **pregunta cual**, no se abre la ultima: con una aventura de Commander y
 * otra de Estandar a la vez no habria forma de llegar a la segunda.  Es el
 * mismo fallo que el escritorio arreglo en su dia.
 */
@Composable
fun QuestPickScreen(
    guardadas: List<QuestBridge.Guardada>,
    cargando: Boolean,
    onSeguir: (String) -> Unit,
    onNueva: () -> Unit,
    onBorrar: (String) -> Unit,
    onVolver: () -> Unit,
    /** Cambiarle el nombre (decision 475): el viejo, el nuevo, y null o el motivo de que no. */
    onRenombrar: (String, String, (String?) -> Unit) -> Unit = { _, _, fin -> fin(null) },
) {
    var aBorrar by remember { mutableStateOf<String?>(null) }
    var aRenombrar by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 18, intensidad = 0.55f)

        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = tr("Quest"),
                subtitulo = if (cargando) tr("Leyendo las partidas guardadas...")
                else (if (guardadas.size == 1) tr("1 partida") else tr("{0} partidas", guardadas.size)),
                onVolver = onVolver,
            ) {
                BotonGrande(tr("Nueva partida"), onPulsar = onNueva)
            }

            if (!cargando && guardadas.isEmpty()) {
                Vacio(tr("Todav\u00eda no has empezado ninguna. Empieza una nueva y elige con qu\u00e9 mazo."))
            }

            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(guardadas, key = { it.nombre }) { g ->
                    FilaDeLista(
                        titulo = g.nombre,
                        detalle = if (!g.legible) {
                            tr("Este fichero no se ha podido leer.")
                        } else {
                            (if (g.commander) tr("Commander") else tr("Est\u00e1ndar")) +
                                "  -  " + tr("nivel {0}", g.nivel) +
                                "  -  " + tr("{0} victorias, {1} derrotas", g.victorias, g.derrotas)
                        },
                        valor = if (g.legible) tr("{0} cr.", g.creditos) else "",
                        // Una partida ilegible SALE IGUAL, y por eso no se
                        // apaga del todo: es justamente la que se va a querer
                        // borrar, y esconderla la dejaria sin papelera.
                        apagada = !g.legible,
                        onTocar = if (g.legible) ({ onSeguir(g.nombre) }) else null,
                    ) {
                        Spacer(Modifier.height(10.dp))
                        FilaQueSalta {
                            if (g.legible) BotonPlano(tr("Seguir")) { onSeguir(g.nombre) }
                            if (g.legible) BotonPlano(forge.neo.NeoText.get("questPick.rename")) { aRenombrar = g.nombre }
                            BotonPlano(tr("Borrar")) { aBorrar = g.nombre }
                        }
                    }
                }
            }
        }

        // El nombre nuevo (decision 475).  Si no vale, el motivo sale en el mismo
        // dialogo y no se cierra: lo decide el jar (`NeoQuest.rename`).
        aRenombrar?.let { viejo ->
            DialogoDeNombre(
                titulo = forge.neo.NeoText.get("questPick.rename.title", viejo),
                inicial = viejo,
                marcador = forge.neo.NeoText.get("questPick.rename.prompt"),
                onCerrar = { aRenombrar = null },
                onAceptar = { nuevo, error ->
                    onRenombrar(viejo, nuevo) { motivo ->
                        if (motivo != null) error(motivo) else aRenombrar = null
                    }
                },
            )
        }

        // Borrar no se deshace: se pregunta.  Principio 6.
        aBorrar?.let { nombre ->
            Confirmacion(
                titulo = tr("\u00bfBorrar \u00ab{0}\u00bb?", nombre),
                detalle = tr("Se pierde la colecci\u00f3n entera, los cr\u00e9ditos y el progreso. Esto no se puede deshacer."),
                aceptar = tr("Borrar"),
                onAceptar = { aBorrar = null; onBorrar(nombre) },
                onCancelar = { aBorrar = null },
            )
        }
    }
}

// ======================================================================
//  Montar una aventura
// ======================================================================

/**
 * Montar una aventura nueva: nombre, modalidad, dificultad, mundo y con que
 * mazo se empieza.
 *
 * **El mazo de salida no es un adorno**: es lo que hace que la aventura tenga
 * cuesta arriba.  Empiezas con un preconstruido de verdad - jugable y bastante
 * malo - y lo vas mejorando con lo que salga de los sobres, en vez de con
 * trescientas cartas sueltas.
 *
 * **En Commander hay una segunda pestanya** (25-09-2026, como en el
 * escritorio): *Elegir comandante*, con la misma rejilla que Ascenso, y el mazo
 * se monta a su alrededor - mas flojo aun que un precon, casi todo comunes.
 * Y en Commander **no se ofrece el mundo**: ahi no cambia los rivales (el
 * gestor de duelos de Commander de Forge no lo mira), solo la tienda, y
 * ofrecerlo hacia creer otra cosa.
 *
 * **Y en los dos modos, «Elegir colores»** (decision 339, Discord: *"only
 * choose the starting color just like ascension"*): los colores de Ascenso
 * ([ColoresDelMazo]) y el mazo lo monta el escritorio (`NeoQuest.colourStarter`
 * en Estandar, `NeoQuest.commanderOfColours` en Commander).
 *
 * @param onEmpezar `comandante` es null si se empieza con preconstruido; si
 *   no, el indice de [comandantes] elegido, o -1 para uno al azar.  `colores`
 *   es la mascara de `MagicColor` si se empieza por colores (0 = al azar), o null
 * @param ocupado mientras se monta el mazo: el boton se apaga y lo dice
 */
@Composable
fun QuestSetupScreen(
    mazos: List<QuestBridge.MazoBrief>,
    mundos: List<QuestBridge.MundoBrief>,
    commander: Boolean,
    comandantes: List<Pair<Int, CardBrief>>,
    busquedaComandante: String,
    ocupado: Boolean,
    onCambiarModalidad: (Boolean) -> Unit,
    onBuscarComandante: (String) -> Unit,
    /** Las paginas siguientes y el de "Al azar" (decision 261). */
    fuenteComandantes: FuenteDeComandantes? = null,
    /** Los favoritos, los mismos que en Ascenso (decision 469). */
    favoritos: Set<String>? = null,
    soloFavoritos: Boolean = false,
    cuantosFavoritos: Int = 0,
    onFavorito: (String) -> Unit = {},
    onSoloFavoritos: () -> Unit = {},
    /** Los filtros de color, los de Ascenso (decision 670); null = sin ellos. */
    identidad: FiltroIdentidad? = null,
    onEmpezar: (nombre: String, dificultad: Int, mazo: Int, mundo: Int, comandante: Int?, colores: Int?) -> Unit,
    /** Empezar abriendo sobres, solo en Estandar (decision 872). */
    onEmpezarConSobres: (nombre: String, dificultad: Int, mundo: Int) -> Unit = { _, _, _ -> },
    onVolver: () -> Unit,
    /** Las expansiones para el pozo (decision 209), de la mas vieja a la mas nueva. */
    expansiones: List<forge.neo.android.engine.AscentBridge.Expansion> = emptyList(),
    /** Lo que deja el pozo elegido; null con "todas". */
    infoPozo: QuestBridge.InfoPozo? = null,
    /** Cambiar el pozo: "" (todas), "range:LEA:4ED" o "set:ZEN,WWK". */
    onPozo: (String) -> Unit = {},
) {
    var nombre by remember { mutableStateOf(tr("Mi campa\u00f1a")) }
    var dificultad by remember { mutableIntStateOf(1) }
    // Menos vida para empezar, aparte de la dificultad (decision 427).
    var vidaBaja by remember { mutableStateOf(false) }
    // Los rivales con las expansiones de la Quest (decision 612, QuestRivalSets).
    var rivalesConPozo by remember { mutableStateOf(false) }
    // Rivales clasicos de Forge, solo en Commander (decision 748, QuestClassicRivals).
    var rivalesClasicos by remember { mutableStateOf(false) }
    var mazoElegido by remember { mutableIntStateOf(-1) }
    var mundoElegido by remember { mutableIntStateOf(0) }
    var busqueda by remember { mutableStateOf("") }
    var porComandante by remember { mutableStateOf(false) }
    var comandanteElegido by remember { mutableIntStateOf(-1) }
    var porColores by remember { mutableStateOf(false) }
    var colores by remember { mutableStateOf(listOf<Int>()) }
    // Empezar abriendo sobres, como un sellado (decision 872): solo en Estandar.
    var porSobres by remember { mutableStateOf(false) }
    var textoDeSobres by remember { mutableStateOf("") }

    // CON QUE EXPANSIONES (decision 209): 0 todas, 1 desde/hasta, 2 a mano.
    // El mismo selector que Ascenso.  Con un pozo, el mundo no se ofrece: los
    // dos dicen con que expansiones se juega.
    var tipoPozo by remember { mutableIntStateOf(0) }
    var desde by remember { mutableStateOf<String?>(null) }
    var hasta by remember { mutableStateOf<String?>(null) }
    var varias by remember { mutableStateOf(listOf<String>()) }
    var eligiendoExpansion by remember { mutableStateOf<String?>(null) }
    /** Las que habia al abrir la lista: si se cierra igual, no se recuenta nada. */
    var variasAlAbrir by remember { mutableStateOf(listOf<String>()) }
    // CON LAS DE ALCHEMY (decision 755; itch.io, 29-11-2026: "I don't think
    // there's an option to add Alchemy sets to Quest?").  Apagada, como estaba.
    // En desde/hasta las mete por fechas (":alchemy"); en "elegir", salen en la
    // lista.  Los extremos del desde/hasta nunca son de Alchemy.
    var conAlchemy by remember { mutableStateOf(false) }
    val sinAlchemy = remember(expansiones) { expansiones.filterNot { it.alchemy } }
    fun avisarPozo() {
        comandanteElegido = -1
        onPozo(
            when (tipoPozo) {
                1 -> if (desde != null && hasta != null) "range:$desde:$hasta" + (if (conAlchemy) ":alchemy" else "") else ""
                2 -> "set:" + varias.joinToString(",")
                else -> ""
            }
        )
    }
    // Al abrir la pantalla, todas: el pozo vive en el puente y no puede
    // colarse el de una Quest anterior.
    LaunchedEffect(Unit) { onPozo("") }
    val problemaPozo = tipoPozo != 0 && infoPozo?.problema == true

    // Al cambiar de modalidad la lista es otra: la seleccion vieja apuntaria a
    // un mazo que ya no esta donde estaba.  Y en Estandar no hay comandante.
    LaunchedEffect(commander) {
        mazoElegido = -1
        if (!commander) porComandante = false else porSobres = false
    }
    // Las expansiones llegan cuando el puente ya ha cambiado el pozo (infoPozo).
    LaunchedEffect(porSobres, mundoElegido, infoPozo, tipoPozo) {
        if (porSobres) QuestBridge.textoDeSobres(mundoElegido) { textoDeSobres = it }
    }
    // El pozo de comandantes se lee la primera vez que se abre la pestanya.
    LaunchedEffect(porComandante) {
        if (porComandante && comandantes.isEmpty()) onBuscarComandante(busquedaComandante)
    }

    val visibles = remember(mazos, busqueda) {
        if (busqueda.isBlank()) mazos
        // Por el nombre del mazo o por el de su comandante (la cara), que es lo
        // que pone debajo: buscando "felothar" no salia nada (Discord, 10-10-2026).
        else mazos.filter { m ->
            val cara = m.cara?.nombre
            m.nombre.contains(busqueda, ignoreCase = true) ||
                cara?.contains(busqueda, ignoreCase = true) == true ||
                (cara != null && runCatching { forge.util.CardTranslation.getTranslatedName(cara) }
                    .getOrNull()?.contains(busqueda, ignoreCase = true) == true)
        }
    }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 18, intensidad = 0.55f)

        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = tr("Nueva campa\u00f1a de Quest"),
                subtitulo = tr("Empiezas con un mazo flojo y una colecci\u00f3n vac\u00eda. Lo dem\u00e1s se gana jugando."),
                onVolver = onVolver,
            ) {
                BotonGrande(
                    if (ocupado && (porSobres || porColores || (commander && porComandante))) tr("Montando el mazo...") else tr("Empezar"),
                    habilitado = nombre.isNotBlank() && !ocupado && !problemaPozo,
                ) {
                    QuestBridge.vidaBaja = vidaBaja
                    QuestBridge.rivalesConPozo = rivalesConPozo
                    QuestBridge.rivalesClasicos = commander && rivalesClasicos
                    if (porSobres) onEmpezarConSobres(nombre.trim(), dificultad, mundoElegido)
                    else onEmpezar(
                        nombre.trim(), dificultad, mazoElegido, mundoElegido,
                        if (commander && porComandante && !porColores) comandanteElegido else null,
                        if (porColores) colores.fold(0) { m, c -> m or c } else null,
                    )
                }
            }

            // En vertical, dos pestanyas a todo el ancho (decision 281): la
            // columna de 340 dp dejaba los mazos en una tira de 40 y "Con que
            // mazo empiezas" salia letra a letra.
            DosPaneles(
                etiquetas = tr("Campa\u00f1a") to tr("Tu mazo"),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                anchoIzquierda = if (LocalPantallaCorta.current) 262.dp else 340.dp,
                separacion = 0.dp,
                izquierda = {

                // ---- la columna de decisiones -----------------------------
                    // Ancho segun la pantalla: en un movil en horizontal una
                    // columna de 340 dp deja el contenido en 560, y ahi es
                    // donde viven las cartas.  Ver LocalPantallaCorta.
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 12.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Bloque(tr("C\u00f3mo se llama")) {
                        CampoDeTexto(nombre, Modifier.fillMaxWidth(), tr("Mi campa\u00f1a")) { nombre = it }
                    }

                    Bloque(
                        tr("Con qu\u00e9 reglas"),
                        // No es un ajuste de dificultad: cambia el juego entero.
                        // Y lo aplica el motor (`DeckConstructionRules`), no
                        // nosotros.
                        if (commander) tr("Toda la campa\u00f1a con mazos de comandante y 40 vidas")
                        else tr("Mazos de 60 cartas y 20 vidas, como una partida normal"),
                    ) {
                        Opciones(
                            listOf(tr("Est\u00e1ndar"), tr("Commander")),
                            if (commander) 1 else 0,
                        ) { onCambiarModalidad(it == 1) }
                    }

                    Bloque(
                        tr("Lo dif\u00edcil que se pone"),
                        tr("Decide cada cu\u00e1ntas victorias suben de nivel los rivales y cada cu\u00e1nto toca sobre de premio."),
                    ) {
                        Opciones(
                            listOf(tr("F\u00e1cil"), tr("Normal"), tr("Dif\u00edcil"), tr("Experta")),
                            dificultad,
                        ) { dificultad = it }
                        // Discord, 18-10-2026: 15 vidas (30 en Commander) como
                        // reto, sin tocar la dificultad.  Lo aplica el jar
                        // (forge.neo.quest.QuestLowLife) en cada duelo.
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { vidaBaja = !vidaBaja },
                        ) {
                            androidx.compose.material3.Checkbox(checked = vidaBaja, onCheckedChange = { vidaBaja = it })
                            Column {
                                Text(tr("Empezar con menos vida: 15 (30 en Commander)"), color = Neo.Texto,
                                    style = TextStyle(fontSize = 14.sp))
                                Text(tr("Aparte de la dificultad. El elixir y lo demás del bazar siguen sumando encima."),
                                    color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                            }
                        }
                        // Discord, 28-11-2026: los mazos al azar del Forge de
                        // siempre. Solo en Commander; lo aplica el jar.
                        if (commander) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.clickable { rivalesClasicos = !rivalesClasicos },
                            ) {
                                androidx.compose.material3.Checkbox(checked = rivalesClasicos, onCheckedChange = { rivalesClasicos = it })
                                Column {
                                    Text(forge.neo.NeoText.get("questNew.classicRivals"), color = Neo.Texto,
                                        style = TextStyle(fontSize = 14.sp))
                                    Text(forge.neo.NeoText.get("questNew.classicRivals.hint"),
                                        color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                                }
                            }
                        }
                    }

                    SeccionPozo(
                        tipo = tipoPozo,
                        onTipo = { t ->
                            tipoPozo = t
                            if (t == 1 && desde == null && sinAlchemy.isNotEmpty()) {
                                desde = sinAlchemy.first().codigo
                                hasta = sinAlchemy.last().codigo
                            }
                            if (t != 0) mundoElegido = 0
                            avisarPozo()
                        },
                        desde = expansiones.firstOrNull { it.codigo == desde }?.nombre,
                        hasta = expansiones.firstOrNull { it.codigo == hasta }?.nombre,
                        varias = expansiones.filter { it.codigo in varias }.map { it.codigo to it.nombre },
                        onQuitar = { codigo ->
                            varias = varias - codigo
                            avisarPozo()
                        },
                        onElegir = {
                            variasAlAbrir = varias
                            eligiendoExpansion = it
                        },
                        onVariasAlAzar = { n ->
                            forge.neo.android.engine.AscentBridge.expansionesAlAzar(n) { codigos ->
                                if (codigos.isNotEmpty()) {
                                    varias = codigos
                                    avisarPozo()
                                }
                            }
                        },
                        info = null,
                        commander = commander,
                        problema = if (infoPozo?.problema == true) infoPozo.texto else null,
                        titulo = tr("Con qu\u00e9 expansiones (opcional)"),
                        texto = infoPozo?.texto,
                    )
                    // Con "todas" no sale: ahi los sobres de Alchemy van por
                    // Ajustes, como siempre (decision 755).
                    if (tipoPozo != 0) {
                        val cambiarAlchemy = { si: Boolean ->
                            conAlchemy = si
                            if (!si) varias = varias.filterNot { c -> expansiones.any { it.codigo == c && it.alchemy } }
                            avisarPozo()
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clickable { cambiarAlchemy(!conAlchemy) },
                        ) {
                            androidx.compose.material3.Checkbox(checked = conAlchemy, onCheckedChange = { cambiarAlchemy(it) })
                            Column {
                                Text(forge.neo.NeoText.get("questNew.alchemy"), color = Neo.Texto,
                                    style = TextStyle(fontSize = 14.sp))
                                Text(forge.neo.NeoText.get("questNew.alchemy.hint"),
                                    color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                            }
                        }
                    }
                    // Atado a ESTA Quest, no a los Ajustes (decision 612): vale para
                    // las expansiones elegidas y para el mundo en el que estes.
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { rivalesConPozo = !rivalesConPozo },
                    ) {
                        androidx.compose.material3.Checkbox(checked = rivalesConPozo, onCheckedChange = { rivalesConPozo = it })
                        Column {
                            Text(forge.neo.NeoText.get("questNew.rivalSets"), color = Neo.Texto,
                                style = TextStyle(fontSize = 14.sp))
                            Text(forge.neo.NeoText.get("questNew.rivalSets.hint"),
                                color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
                        }
                    }

                    if (!commander && tipoPozo == 0) Bloque(
                        tr("En qu\u00e9 mundo"),
                        // Un mundo NO es un decorado: cambia las expansiones de
                        // la tienda, los premios y la carpeta de rivales.
                        tr("Cambia con qu\u00e9 se juega: las expansiones de la tienda, los premios y contra qui\u00e9n peleas."),
                    ) {
                        if (mundos.isEmpty()) {
                            Text(
                                tr("Leyendo los mundos..."),
                                color = Neo.TextoSuave,
                                style = TextStyle(fontSize = 12.sp),
                            )
                        } else {
                            // Son 93 (itch.io, 10-10-2026: *"a search button for
                            // the quest world? There's so many"*).  El elegido
                            // no se esconde nunca: dejaria de verse cual es.
                            var buscaMundo by remember { mutableStateOf("") }
                            BuscadorAncho(buscaMundo, { buscaMundo = it }, tr("Buscar mundo o expansión..."))
                            Spacer(Modifier.height(6.dp))
                            val visibles = mundos.indices.filter { it == mundoElegido || mundoCoincide(mundos[it], buscaMundo) }
                            LazyColumn(
                                Modifier.fillMaxWidth().height(190.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                items(visibles.size) { k ->
                                    val i = visibles[k]
                                    val m = mundos[i]
                                    FilaDeLista(
                                        titulo = m.nombre + (if (m.principal) "  " + tr("(por defecto)") else ""),
                                        detalle = if (m.expansiones.isBlank()) {
                                            if (m.principal) {
                                                tr("Todas las cartas y los rivales de siempre.")
                                            } else if (m.cartas > 0) {
                                                tr("{0} cartas", m.cartas)
                                            } else {
                                                tr("Sin lista fija: se decide al empezar.")
                                            }
                                        } else {
                                            m.expansiones
                                        },
                                        resaltada = i == mundoElegido,
                                        onTocar = { mundoElegido = i },
                                    )
                                }
                            }
                        }
                    }
                }

                },
                derecha = {
                // ---- y la rejilla de mazos de salida ----------------------
                Column(Modifier.fillMaxSize().padding(start = if (LocalPantallaEstrecha.current) 12.dp else 0.dp)) {
                    // Elegir solo los colores, en los dos modos (decision 339): la
                    // pestanya tercera en Commander y la segunda en Estandar.  Y en
                    // Estandar, abrir sobres (decision 872).
                    val pestanas = if (commander) listOf(tr("Preconstruido"), tr("Elegir comandante"), tr("Elegir colores"))
                    else listOf(tr("Preconstruido"), tr("Elegir colores"), forge.neo.NeoText.get("questNew.tab.packs"))
                    Opciones(
                        pestanas,
                        when {
                            porSobres -> 2
                            porColores -> if (commander) 2 else 1
                            commander && porComandante -> 1
                            else -> 0
                        },
                        Modifier.padding(end = 20.dp, bottom = 10.dp),
                    ) {
                        porSobres = !commander && it == 2
                        porColores = it == (if (commander) 2 else 1)
                        porComandante = commander && it == 1
                    }
                    if (porSobres) {
                        Column(
                            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(end = 20.dp, bottom = 20.dp),
                        ) {
                            Text(textoDeSobres, color = Neo.Valido, style = TextStyle(fontSize = 14.sp))
                            Spacer(Modifier.height(8.dp))
                            Text(
                                forge.neo.NeoText.get("questNew.packs.hint", forge.neo.quest.QuestSealedStart.PACKS),
                                color = Neo.TextoSuave,
                                style = TextStyle(fontSize = 12.sp),
                            )
                        }
                    } else if (porColores) {
                        Column(
                            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(end = 20.dp, bottom = 20.dp),
                        ) {
                            // Hasta cinco (decision 344): un comandante o un
                            // Estandar de cinco colores es una eleccion como otra.
                            ColoresDelMazo(colores, maximo = 5) { colores = it }
                            Spacer(Modifier.height(12.dp))
                            Text(
                                if (commander) tr("Solo eliges los colores, como en Ascenso: sale un comandante al azar de exactamente esos colores y se monta a su alrededor el mismo mazo flojo que al elegirlo. Sin marcar ninguno, cualquier comandante.")
                                else tr("Solo eliges los colores, como en Ascenso: se monta un mazo flojo de 60 cartas, solo comunes e infrecuentes, que ir\u00e1s mejorando con lo que ganes. Sin marcar ninguno, salen uno o dos al azar."),
                                color = Neo.TextoSuave,
                                style = TextStyle(fontSize = 12.sp),
                            )
                        }
                    } else if (commander && porComandante) {
                      // En vertical, en dos filas como en Ascenso (decision 479):
                      // con `false` fijo el titulo y su explicacion se quedaban en
                      // una columna de una palabra por linea.  Se mide AQUI, como
                      // Ascenso: con LocalPantallaEstrecha seguia saliendo en una fila.
                      BoxWithConstraints(Modifier.fillMaxSize()) {
                        SelectorDeComandante(
                            comandantes = comandantes,
                            busqueda = busquedaComandante,
                            elegido = comandanteElegido,
                            estrecho = maxWidth < 600.dp,
                            onBuscar = onBuscarComandante,
                            onElegir = { comandanteElegido = it },
                            fuente = fuenteComandantes,
                            favoritos = favoritos,
                            soloFavoritos = soloFavoritos,
                            cuantosFavoritos = cuantosFavoritos,
                            onFavorito = onFavorito,
                            onSoloFavoritos = onSoloFavoritos,
                            identidad = identidad,
                            detalle = tr("Se monta un mazo flojo a su alrededor: casi todo comunes, algunas infrecuentes y alguna rara. Pega con el comandante, pero lo tendr\u00e1s que mejorar con lo que ganes."),
                        )
                      }
                    } else {
                    CabeceraAdaptable(
                        Modifier.fillMaxWidth().padding(end = 20.dp, bottom = 8.dp),
                        inicio = {
                        Column(Modifier.weight(1f)) {
                            Text(
                                tr("Con qu\u00e9 mazo empiezas"),
                                style = MaterialTheme.typography.titleMedium,
                                color = Neo.Texto,
                            )
                            Text(
                                if (mazoElegido < 0) {
                                    tr("Sin elegir: empezar\u00e1s con un mont\u00f3n de cartas sueltas y habr\u00e1 que montar el mazo.")
                                } else {
                                    mazos.getOrNull(mazoElegido)?.nombre.orEmpty()
                                },
                                color = if (mazoElegido < 0) Neo.Aviso else Neo.Valido,
                                style = TextStyle(fontSize = 11.sp),
                                maxLines = if (LocalPantallaEstrecha.current) 3 else 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        },
                    ) {
                        CampoDeTexto(busqueda, Modifier.width(200.dp), tr("Buscar mazo")) { busqueda = it }
                        Spacer(Modifier.width(8.dp))
                        // Uno al azar de los que se ven (con la busqueda puesta, de esos):
                        // pedido en Discord el 22-10-2026, "a random option for
                        // preconstructed decks". El nombre sale arriba, como al tocarlo.
                        BotonPlano(tr("Al azar"), habilitado = visibles.isNotEmpty()) {
                            mazoElegido = mazos.indexOf(visibles.random())
                        }
                        Spacer(Modifier.width(8.dp))
                        BotonPlano(tr("Sin mazo")) { mazoElegido = -1 }
                    }

                    if (mazos.isEmpty()) {
                        Vacio(tr("Leyendo los preconstruidos del motor..."))
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 130.dp),
                            contentPadding = PaddingValues(end = 20.dp, bottom = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            items(visibles.size) { i ->
                                val m = visibles[i]
                                val real = mazos.indexOf(m)
                                CartaTocable(
                                    carta = m.cara ?: CardBrief(nombre = m.nombre),
                                    rotulo = m.nombre,
                                    detalle = tr("{0} cartas", m.cartas),
                                    resaltada = real == mazoElegido,
                                    onTocar = { mazoElegido = real },
                                )
                            }
                        }
                    }
                    }
                }
                },
            )
        }

        eligiendoExpansion?.let { hueco ->
            ElegirExpansion(
                // Los extremos del desde/hasta, sin Alchemy; para elegir una a
                // una, con ellas si la casilla esta puesta (decision 755).
                expansiones = if (hueco == "desde" || hueco == "hasta" || !conAlchemy) sinAlchemy else expansiones,
                onElegir = { codigo ->
                    when (hueco) {
                        "desde" -> desde = codigo
                        else -> hasta = codigo
                    }
                    eligiendoExpansion = null
                    avisarPozo()
                },
                // UNA A UNA, sin cerrar la lista (decision 794): al cerrarla se
                // recuentan las cartas, una vez y no con cada marca.
                marcadas = if (hueco == "una") varias else null,
                onMarcar = { varias = it },
                onCerrar = {
                    eligiendoExpansion = null
                    if (hueco == "una" && varias != variasAlAbrir) avisarPozo()
                },
            )
        }
    }
}

@Composable
private fun Bloque(titulo: String, detalle: String = "", contenido: @Composable () -> Unit) {
    Column {
        Text(titulo, style = MaterialTheme.typography.titleSmall, color = Neo.Texto)
        if (detalle.isNotBlank()) {
            Text(detalle, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
        }
        Spacer(Modifier.height(8.dp))
        contenido()
    }
}

// ======================================================================
//  El cuartel general
// ======================================================================

/**
 * EL CUARTEL GENERAL: de aqui cuelga todo el modo.
 *
 * Se reconstruye entero cada vez que se vuelve a el, a proposito: los creditos,
 * las cartas y el nivel de los rivales cambian con cada duelo, y refrescar
 * campo a campo es como se cuelan los numeros viejos.
 *
 * **Los rivales se eligen mirando, no leyendo.**  Cada duelo se presenta con
 * una carta - su comandante en Commander, o la mejor carta de su mazo - por lo
 * mismo que la rejilla de mazos: de un nombre como *"King Goldemar"* no se saca
 * ni de que color es ni contra que bomba juegas, y entonces elegir duelo deja
 * de ser una decision.
 */
@Composable
fun QuestHomeScreen(
    cuartel: QuestBridge.Cuartel?,
    cargando: Boolean,
    onJugar: (indice: Int, esDesafio: Boolean) -> Unit,
    onTienda: () -> Unit,
    onBazar: () -> Unit,
    /** Las preferencias de Forge (decision 297). */
    onPreferencias: () -> Unit,
    onColeccion: () -> Unit,
    onMazos: () -> Unit,
    onEditarMazo: () -> Unit,
    onNuevoMazo: () -> Unit,
    onVolver: () -> Unit,
    /** El Coliseo (decision 349): solo en una Quest de Commander. */
    onColiseo: () -> Unit = {},
    /** El torneo de la Quest (decision 476), en las dos modalidades. */
    onCopa: () -> Unit = {},
    /** Desbloquear una expansion (decision 481). */
    onDesbloquear: () -> Unit = {},
    onRetirar: () -> Unit = {},
    /** Los torneos de draft (decision 351). */
    onTorneos: () -> Unit = {},
    /** Abrir el sobre del dia (decision 353). */
    onSobreDelDia: () -> Unit = {},
) {
    if (cuartel == null) {
        Box(Modifier.fillMaxSize().background(Neo.Mesa), contentAlignment = Alignment.Center) {
            Text(
                if (cargando) tr("Abriendo la campa\u00f1a...") else tr("No hay ninguna partida de Quest cargada."),
                color = Neo.TextoSuave,
                style = MaterialTheme.typography.bodyLarge,
            )
        }
        return
    }

    // La vitrina (decision 509): se lee al abrirla, no con el cuartel.
    var vitrina by remember { mutableStateOf<QuestBridge.Vitrina?>(null) }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 20, intensidad = 0.6f)

        Column(Modifier.fillMaxSize()) {

            CabeceraDeModo(
                titulo = cuartel.nombre,
                subtitulo = (if (cuartel.commander) tr("Commander") else tr("Est\u00e1ndar")) +
                    (if (cuartel.mundo.isBlank()) "" else "  -  " + cuartel.mundo) +
                    (if (cuartel.rango.isBlank()) "" else "  -  " + cuartel.rango),
                onVolver = onVolver,
            ) {
                Pastilla(tr("Cr\u00e9ditos"), "" + cuartel.creditos)
                Spacer(Modifier.width(8.dp))
                Pastilla(tr("Nivel"), "" + cuartel.nivel, Neo.Valido)
                Spacer(Modifier.width(8.dp))
                Pastilla(tr("Marcador"), "" + cuartel.victorias + "-" + cuartel.derrotas, Neo.TextoSuave)
                Spacer(Modifier.width(10.dp))
                BotonPlano(forge.neo.NeoText.get("trophies.button"), onPulsar = { QuestBridge.vitrina { vitrina = it } })
                Spacer(Modifier.width(8.dp))
                // Como en el escritorio, en la cabecera: valen para todas las
                // Quests, no son de esta.
                BotonPlano(forge.neo.NeoText.get("questPrefs.button"), onPulsar = onPreferencias)
            }

            // En vertical, pestanyas (decision 281), con los duelos primero:
            // es a lo que se viene.
            DosPaneles(
                etiquetas = tr("Tu campa\u00f1a") to tr("Duelos de hoy"),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                anchoIzquierda = if (LocalPantallaCorta.current) 250.dp else 300.dp,
                separacion = 0.dp,
                primera = 1,
                izquierda = {

                // ---- la columna de la izquierda: tu, y a donde se va -------
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(start = 20.dp, end = 12.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Panel {
                        Text(tr("Tu mazo"), style = MaterialTheme.typography.titleSmall, color = Neo.Texto)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            cuartel.mazoActual ?: tr("Ninguno elegido"),
                            color = if (cuartel.mazoActual == null) Neo.Aviso else Neo.Texto,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        // QUE LE PASA AL MAZO PARA NO PODER JUGARLO.  Lo
                        // contesta el motor con las reglas de ESTA aventura, y
                        // decirlo aqui es lo que evita el callejon sin salida
                        // de un boton de jugar que no hace nada.
                        cuartel.problemaMazo?.let {
                            Spacer(Modifier.height(6.dp))
                            Text(it, color = Neo.Peligro, style = TextStyle(fontSize = 11.sp))
                        }
                        Spacer(Modifier.height(10.dp))
                        // FlowRow y no Row: en un movil la columna es estrecha y
                        // el tercer boton se quedaba con el sitio que sobraba -
                        // casi nada -, y como su texto encoge para caber
                        // (TextoQueCabe), salia un recuadro vacio.  Si no caben
                        // los tres, "Nuevo" baja a la linea siguiente entero.
                        FilaQueSalta {
                            BotonPlano(tr("Tus mazos"), onPulsar = onMazos)
                            BotonPlano(tr("Editar"), habilitado = cuartel.mazoActual != null, onPulsar = onEditarMazo)
                            BotonPlano(tr("Nuevo"), onPulsar = onNuevoMazo)
                        }
                    }

                    Panel {
                        Text(tr("Tu colecci\u00f3n"), style = MaterialTheme.typography.titleSmall, color = Neo.Texto)
                        Spacer(Modifier.height(6.dp))
                        Dato(tr("Cartas"), miles(cuartel.cartasTotales))
                        Dato(tr("Distintas"), miles(cuartel.cartasDistintas))
                        // Lo que te falta del mundo (decision 255).
                        // En dos lineas: el nombre del mundo puede ser largo
                        // ("Adventures in the Forgotten Realms (*)") y en la
                        // misma fila que el numero partia la cifra en vertical.
                        cuartel.progresoMundo?.let { p ->
                            Spacer(Modifier.height(4.dp))
                            Text(
                                tr("Te faltan de {0}", p.world),
                                color = Neo.TextoSuave,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Dato(miles(p.owned) + " / " + miles(p.total), miles(p.missing()))
                        }
                        Dato(tr("Vidas de partida"), "" + cuartel.vidas)
                        Spacer(Modifier.height(10.dp))
                        BotonPlano(tr("Ver la colecci\u00f3n"), onPulsar = onColeccion)
                    }

                    Panel {
                        Text(tr("D\u00f3nde gastar"), style = MaterialTheme.typography.titleSmall, color = Neo.Texto)
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr("La tienda vende sobres, cartas sueltas, preconstruidos y cajas. El bazar vende mejoras permanentes y mascotas."),
                            color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 11.sp),
                        )
                        Spacer(Modifier.height(10.dp))
                        FilaQueSalta {
                            // Con cartas que te faltan a la venta, el boton lo dice
                            // y se resalta (decision 377); las tienes las primeras.
                            val faltan = cuartel.paraTusMazos
                            BotonPlano(
                                if (faltan > 0) forge.neo.NeoText.get("quest.shopWanted", faltan) else tr("Tienda"),
                                resaltado = faltan > 0,
                                onPulsar = onTienda,
                            )
                            BotonPlano(tr("Bazar"), onPulsar = onBazar)
                            // Los torneos de draft de Forge (decision 351), junto
                            // a la tienda y el bazar como en el escritorio.
                            BotonPlano(forge.neo.NeoText.get("questDraft.button"), onPulsar = onTorneos)
                        }
                    }
                }

                },
                derecha = {
                // ---- y los rivales ----------------------------------------
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(start = if (LocalPantallaEstrecha.current) 14.dp else 0.dp, end = 20.dp, bottom = 20.dp),
                ) {
                    val puedeJugar = cuartel.mazoActual != null && cuartel.problemaMazo == null

                    // EL SOBRE DEL DIA (decision 353), arriba del todo mientras
                    // esta por abrir.  Abierto, desaparece: no se acumulan.
                    cuartel.sobreDelDia?.let { edicion ->
                        Panel(borde = Neo.Aviso.copy(alpha = 0.6f)) {
                            Text(
                                forge.neo.NeoText.get("daily.caption"),
                                color = Neo.Aviso,
                                style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                forge.neo.NeoText.get("daily.ready", edicion),
                                color = Neo.Texto,
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            Spacer(Modifier.height(10.dp))
                            BotonGrande(forge.neo.NeoText.get("daily.open"), onPulsar = onSobreDelDia)
                        }
                        Spacer(Modifier.height(16.dp))
                    }

                    Seccion(
                        tr("Duelos de hoy"),
                        // Los rivales suben de nivel con tus VICTORIAS, no con
                        // el reloj.  Decirlo es lo que convierte el marcador en
                        // una barra de progreso.
                        tr("Rivales {0}", cuartel.nivelRival.lowercase()) + "  -  " +
                            (if (cuartel.victoriasParaSubirRival > 0) {
                                tr("suben en {0} victorias", cuartel.victoriasParaSubirRival)
                            } else {
                                tr("ya est\u00e1n al m\u00e1ximo")
                            }),
                    )
                    FilaDeRivales(cuartel.duelos, puedeJugar) { onJugar(it, false) }

                    if (cuartel.commander) {
                        // EL COLISEO (decision 349): Commander a cuatro contra
                        // tres rivales fuertes.  Aqui solo una linea y el boton:
                        // lo que es, lo que cuesta y contra quien se ve en su
                        // pantalla, antes de pagar.
                        Spacer(Modifier.height(18.dp))
                        Seccion(
                            forge.neo.NeoText.get("colosseum.title"),
                            forge.neo.NeoText.get("colosseum.subtitle"),
                        )
                        BotonPlano(forge.neo.NeoText.get("colosseum.see"), onPulsar = onColiseo)
                    }

                    // EL TORNEO DE LA QUEST (decision 476): Commander a cuatro
                    // o construido, con entrada y premio segun tu nivel.  Al
                    // lado de los de draft, que siguen igual.
                    Spacer(Modifier.height(18.dp))
                    Seccion(forge.neo.NeoText.get("cup.caption"), forge.neo.NeoText.get("cup.subtitle"))
                    BotonPlano(forge.neo.NeoText.get("cup.see"), onPulsar = onCopa)

                    // DESBLOQUEAR EXPANSIONES (decision 481): solo en una Quest
                    // con expansiones elegidas, como el Forge de siempre.
                    cuartel.desbloqueo?.let { linea ->
                        Spacer(Modifier.height(18.dp))
                        Seccion(forge.neo.NeoText.get("quest.unlock.caption"), linea)
                        BotonPlano(forge.neo.NeoText.get("quest.unlock.see"), habilitado = cuartel.desbloqueos > 0,
                            onPulsar = onDesbloquear)
                    }
                    // Y RETIRARLAS (decision 930), para que cambie el meta.
                    cuartel.rotacion?.let { linea ->
                        Spacer(Modifier.height(18.dp))
                        Seccion(forge.neo.NeoText.get("rotation.caption"), linea)
                        BotonPlano(forge.neo.NeoText.get("rotation.title"), onPulsar = onRetirar)
                    }

                    Spacer(Modifier.height(18.dp))

                    Seccion(
                        tr("Desaf\u00edos"),
                        if (cuartel.desafios.isEmpty()) {
                            if (cuartel.victoriasParaDesafio > 0) {
                                tr("El siguiente llega en {0} victorias.", cuartel.victoriasParaDesafio)
                            } else {
                                tr("Todav\u00eda no hay ninguno abierto.")
                            }
                        } else {
                            // Un desafio NO es un duelo mas: es una situacion
                            // preparada, con su mazo, su vida y sus cartas ya
                            // en la mesa.  Y los que no son repetibles se
                            // juegan UNA vez en toda la aventura: eso hay que
                            // decirlo antes, no despues.
                            tr("Situaciones preparadas: mazo fijo, vida rara y cartas ya en la mesa.")
                        },
                    )
                    if (cuartel.desafios.isEmpty()) {
                        Vacio(tr("Gana duelos y se ir\u00e1n abriendo."))
                    } else {
                        FilaDeRivales(cuartel.desafios, puedeJugar) { onJugar(it, true) }
                    }

                    if (!puedeJugar) {
                        Spacer(Modifier.height(16.dp))
                        Text(
                            cuartel.problemaMazo
                                ?: tr("Elige un mazo antes de jugar: sin mazo no hay duelo."),
                            color = Neo.Aviso,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                },
            )
        }
        vitrina?.let { DialogoDeVitrina(it) { vitrina = null } }
    }
}

@Composable
private fun Seccion(titulo: String, detalle: String) {
    Column(Modifier.padding(bottom = 8.dp)) {
        Text(titulo, style = MaterialTheme.typography.titleMedium, color = Neo.Texto)
        Text(detalle, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
    }
}

@Composable
private fun FilaDeRivales(
    rivales: List<QuestBridge.Rival>,
    puedeJugar: Boolean,
    onJugar: (Int) -> Unit,
) {
    if (rivales.isEmpty()) return
    LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        items(rivales, key = { it.esDesafio.toString() + it.indice }) { r ->
            val tono = colorDeNivel(r.nivel)
            Column(
                Modifier
                    .width(160.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Neo.Panel)
                    // El borde del color de su dificultad, como en el PC.
                    .border(1.dp, tono.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
                    .then(if (puedeJugar) Modifier.clickable { onJugar(r.indice) } else Modifier)
                    .padding(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CartaTocable(
                    // Al duelo SORPRESA no se le pregunta la cara: su mazo es
                    // el de otro rival prestado, asi que ensenyar una carta
                    // suya seria decir algo falso.  Se dibuja una carta sin
                    // nombre, que es exactamente lo que se sabe de el.
                    carta = r.cara ?: CardBrief(
                        nombre = "?",
                        tipo = tr("Rival sorpresa"),
                        texto = tr("Su mazo es el de otro rival, al azar. No se sabe cu\u00e1l hasta jugar."),
                    ),
                    apagada = !puedeJugar,
                    onTocar = if (puedeJugar) ({ onJugar(r.indice) }) else null,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    r.titulo,
                    color = Neo.Texto,
                    style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                if (r.descripcion.isNotBlank()) {
                    // De que va su mazo.  Lo escribe Forge en el fichero del
                    // duelo y es la mitad de lo que hace que elegir rival sea
                    // una decision: la carta dice contra que bomba juegas y
                    // esto dice de que va el mazo entero.
                    Text(
                        r.descripcion,
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 10.sp),
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (r.dificultad.isNotBlank()) {
                    // UNA PASTILLA DEL COLOR DE SU NIVEL - verde facil, ambar
                    // medio, rojo dificil, morado experto -, como en el PC.
                    // Antes era "easy" en gris y en ingles: habia que leerlo
                    // para saber contra que jugabas.
                    Spacer(Modifier.height(4.dp))
                    Text(
                        r.dificultad,
                        color = if (r.nivel == 2) androidx.compose.ui.graphics.Color.White
                        else androidx.compose.ui.graphics.Color(0xFF12161C),
                        style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(tono)
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                }
                if (r.unaSolaVez) {
                    Text(
                        tr("una sola vez"),
                        color = Neo.Aviso,
                        style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                    )
                }
                if (r.recompensa.isNotBlank()) {
                    Text(
                        r.recompensa,
                        color = Neo.Acento,
                        style = TextStyle(fontSize = 10.sp, fontFamily = FontFamily.Monospace),
                    )
                }
            }
        }
    }
}

/** El color de una dificultad de la Quest: los mismos que el escritorio (neo.css, tier-*). */
private fun colorDeNivel(nivel: Int): androidx.compose.ui.graphics.Color = when (nivel) {
    1 -> Neo.Aviso
    2 -> Neo.Peligro
    3, 4 -> androidx.compose.ui.graphics.Color(0xFFC08BFF)
    else -> Neo.Valido
}

// ======================================================================
//  El botin
// ======================================================================

/**
 * LO QUE TE LLEVAS DEL DUELO.
 *
 * Existe por un motivo concreto: antes las recompensas se aplicaban en silencio
 * y volvias al cuartel con unos numeros distintos sin saber por que - que en un
 * modo de coleccion es media recompensa perdida.
 *
 * Las cartas **nuevas** se marcan.  Es la mitad de la gracia de abrir algo, y
 * hay que mirarlo ANTES de repartir porque despues ya estan todas dentro.
 */
@Composable
fun QuestRewardScreen(botin: QuestMatch.Botin, onSeguir: () -> Unit) {
    // CUANTAS TIENES Y VENDER AQUI MISMO (decision 387).  Solo con las cartas de
    // verdad a mano (el botin de un duelo); el resto se queda como estaba.
    var creditos by remember { androidx.compose.runtime.mutableLongStateOf(botin.creditos) }
    var estado by remember { mutableStateOf<List<QuestBridge.EnBotin>>(emptyList()) }
    var vendido by remember { mutableStateOf<String?>(null) }
    var vendiendo by remember { mutableStateOf(false) }
    LaunchedEffect(botin) {
        if (botin.impresiones.isNotEmpty()) {
            QuestBridge.estadoDelBotin(botin.impresiones, true) { estado = it }
        }
    }
    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(
            Modifier.fillMaxSize(),
            cuantas = if (botin.ganado) 34 else 12,
            intensidad = if (botin.ganado) 1.1f else 0.4f,
        )

        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = botin.titulo ?: if (botin.ganado) tr("Has ganado") else tr("Has perdido"),
                subtitulo = botin.subtitulo ?: tr("contra {0}", botin.rival),
            ) {
                Pastilla(tr("Cr\u00e9ditos"), "" + creditos)
                Spacer(Modifier.width(8.dp))
                Pastilla(tr("Marcador"), "" + botin.victorias + "-" + botin.derrotas, Neo.TextoSuave)
                Spacer(Modifier.width(12.dp))
                BotonGrande(tr("Al cuartel general"), onPulsar = onSeguir)
            }

            if (!botin.hayAlgo()) {
                Vacio(
                    if (botin.ganado) tr("No ha ca\u00eddo nada esta vez.")
                    else tr("Perder no cuesta cartas: solo el duelo.")
                )
            }

            val resumen: @Composable (Modifier) -> Unit = { modificador ->
                Column(modificador.verticalScroll(rememberScrollState())) {
                    Panel {
                        Text(
                            tr("Lo que ha pasado"),
                            style = MaterialTheme.typography.titleSmall,
                            color = Neo.Texto,
                        )
                        Spacer(Modifier.height(8.dp))
                        vendido?.let {
                            Text(it, color = Neo.Valido, style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 6.dp))
                        }
                        botin.lineas.forEach { linea ->
                            Text(
                                // El motor manda algunas lineas con
                                // etiquetas HTML sueltas (<u>Milled</u>).
                                // Se limpian: aqui no hay quien las pinte.
                                linea.replace(Regex("<[^>]*>"), "").trim(),
                                color = Neo.TextoSuave,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(vertical = 3.dp),
                            )
                        }
                    }
                }
            }
            val cartas: @Composable (Modifier, PaddingValues) -> Unit = { modificador, relleno ->
                Column(modificador) {
                    Text(
                        // Una sola (la promo del 4.o de un torneo, decision
                        // 351): "1 cartas - 1 nuevas" se leia mal.
                        if (botin.cartas.size == 1) {
                            tr("1 carta") + if (botin.cuantasNuevas > 0) "  -  " + tr("Nueva") else ""
                        } else {
                            tr("{0} cartas  -  {1} nuevas", botin.cartas.size, botin.cuantasNuevas)
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = Neo.Texto,
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    RejillaDeCartas(
                        cartas = botin.cartas,
                        modifier = Modifier.weight(1f),
                        relleno = relleno,
                        resaltada = { botin.nuevas.getOrElse(it) { false } },
                        rotulo = {
                            val nueva = botin.nuevas.getOrElse(it) { false }
                            val aparte = botin.aparte.getOrElse(it) { false }
                            when {
                                aparte && nueva -> tr("NUEVA") + " · " + tr("PREMIO APARTE")
                                aparte -> tr("PREMIO APARTE")
                                nueva -> tr("NUEVA")
                                else -> ""
                            }
                        },
                        pie = if (estado.size != botin.cartas.size) null else { i ->
                            val e = estado[i]
                            Row(verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                modifier = Modifier.padding(top = 2.dp)) {
                                if (e.tienes > 0) {
                                    Text(forge.neo.NeoText.get("haul.owned", e.tienes),
                                        color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
                                }
                                BotonPlano(
                                    when {
                                        e.vendible -> forge.neo.NeoText.get("haul.sell", e.precio)
                                        e.enMazo -> forge.neo.NeoText.get("haul.sell.kept")
                                        else -> forge.neo.NeoText.get("haul.sell.none")
                                    },
                                    habilitado = e.vendible && !vendiendo,
                                ) {
                                    vendiendo = true
                                    QuestBridge.venderDelBotin(botin.impresiones[i]) { cobrado, linea, cr ->
                                        if (cobrado > 0) {
                                            creditos = cr
                                            vendido = linea
                                        }
                                        // Dos copias iguales son dos casillas: se relee todo.
                                        QuestBridge.estadoDelBotin(botin.impresiones, false) {
                                            estado = it
                                            vendiendo = false
                                        }
                                    }
                                }
                            }
                        },
                    )
                }
            }

            // DE PIE, UNO ENCIMA DEL OTRO (decision 294).  Discord, con un
            // plegable: en la pantalla de fuera el resumen se quedaba sus 256 dp
            // y a las cartas les tocaban ~60 - una columna de rotulos verdes con
            // "16 car / ds" letra a letra.  Como el final de Ascenso: el resumen
            // arriba con tope de alto, y las cartas debajo a todo el ancho.
            if (LocalPantallaEstrecha.current) {
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val alto = maxHeight
                    Column(Modifier.fillMaxSize()) {
                        if (botin.lineas.isNotEmpty()) {
                            resumen(
                                Modifier
                                    .fillMaxWidth()
                                    .then(if (botin.cartas.isNotEmpty()) Modifier.heightIn(max = alto * 0.4f) else Modifier)
                                    .padding(horizontal = 16.dp),
                            )
                            Spacer(Modifier.height(12.dp))
                        }
                        if (botin.cartas.isNotEmpty()) {
                            cartas(
                                Modifier.weight(1f).fillMaxWidth().padding(start = 16.dp),
                                PaddingValues(end = 16.dp, bottom = 16.dp),
                            )
                        }
                    }
                }
            } else Row(Modifier.weight(1f).fillMaxWidth()) {
                if (botin.lineas.isNotEmpty()) {
                    resumen(
                        Modifier
                            .width(if (LocalPantallaCorta.current) 256.dp else 320.dp)
                            .fillMaxHeight()
                            .padding(start = 20.dp, end = 12.dp, bottom = 20.dp),
                    )
                }

                if (botin.cartas.isNotEmpty()) {
                    cartas(
                        Modifier.weight(1f).fillMaxHeight(),
                        PaddingValues(end = 20.dp, bottom = 20.dp),
                    )
                }
            }
        }
    }
}

// ======================================================================
//  La coleccion
// ======================================================================

/**
 * QUE CARTAS TIENES, y cuales sobran.
 *
 * Vender **a mano** deja vender lo que quieras, tambien la ultima copia: quien
 * quiera deshacerse de una carta manda.  Lo que se avisa es cuantas **sobran**
 * segun las reglas de esta aventura - una en Commander, cuatro en Estandar - y
 * eso lo contesta el motor, no una cuenta nuestra.
 */
@Composable
fun QuestCollectionScreen(
    cartas: List<QuestBridge.EnColeccion>,
    creditos: Long,
    cargando: Boolean,
    onVender: (indice: Int, cuantas: Int) -> Unit,
    onVenderRepetidas: () -> Unit,
    sobranCopias: Int,
    sobranCreditos: Int,
    onVolver: () -> Unit,
    onVenderLote: (Map<Int, Int>) -> Unit = {},
    onArteCambiado: (cobrado: Int, quedan: Long) -> Unit = { _, _ -> },
    /** Solo pruebas (`Pruebas.tomarColeccionQuest`): la busqueda ya escrita. */
    busquedaInicial: String = "",
    /** El mundo en que estas, si tiene expansiones propias (decision 791); null = sin esos filtros. */
    mundo: String? = null,
) {
    var busqueda by remember { mutableStateOf(busquedaInicial) }
    var soloSobrantes by remember { mutableStateOf(false) }
    // QUE SE VE (decision 791): 0 todas, 1 las mias del mundo, 2 las que me
    // faltan.  Las ultimas no son tuyas: se piden aparte, la primera vez que se
    // miran, y con ellas la rejilla es solo de mirar.
    var muestra by rememberSaveable { mutableIntStateOf(0) }
    val faltando = mundo != null && muestra == 2
    // Con `cartas`: vender la ultima copia de una la vuelve a hacer faltar.
    var faltan by remember(mundo, cartas) { mutableStateOf<List<QuestBridge.EnColeccion>?>(null) }
    LaunchedEffect(faltando, mundo, cartas) {
        if (faltando && faltan == null) QuestBridge.faltanDelMundo { faltan = it }
    }
    val base = remember(cartas, faltan, muestra, mundo) {
        when {
            mundo == null || muestra == 0 -> cartas
            muestra == 1 -> cartas.filter { it.delMundo }
            else -> faltan.orEmpty()
        }
    }
    // La coleccion en texto para otro programa (decision 450); null = cerrado.
    var exportada by remember { mutableStateOf<String?>(null) }
    val visibles = remember(base, busqueda, soloSobrantes, faltando) {
        filtrarColeccion(base, busqueda, soloSobrantes && !faltando)
    }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = tr("Tu colección"),
                subtitulo = if (cargando || (faltando && faltan == null)) tr("Leyendo la colección...")
                else tr("{0} de {1} cartas distintas", visibles.size, base.size),
                onVolver = onVolver,
            ) {
                CampoDeTexto(busqueda, Modifier.width(200.dp), tr("Buscar carta")) { busqueda = it }
                Spacer(Modifier.width(8.dp))
                // De lo que no tienes no sobra nada: fuera, en vez de un boton
                // que no hace nada (principio 1).
                if (!faltando) {
                    BotonPlano(
                        if (soloSobrantes) tr("Todas") else tr("Solo lo que sobra"),
                    ) { soloSobrantes = !soloSobrantes }
                    Spacer(Modifier.width(8.dp))
                }
                if (!cargando && cartas.isNotEmpty()) {
                    BotonPlano(forge.neo.NeoText.get("collection.export")) {
                        QuestBridge.exportarColeccion { exportada = it }
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Pastilla(tr("Créditos"), "" + creditos)
            }
            if (mundo != null) {
                // Los textos, del jar: los mismos del escritorio, en los once idiomas.
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    ChipTexto(forge.neo.NeoText.get("collection.world.all"), muestra == 0) { muestra = 0 }
                    ChipTexto(forge.neo.NeoText.get("collection.world.mine", mundo), muestra == 1) { muestra = 1 }
                    ChipTexto(forge.neo.NeoText.get("collection.world.missing", mundo), muestra == 2) { muestra = 2 }
                }
            }
            if (faltando && faltan?.isEmpty() == true) {
                Vacio(forge.neo.NeoText.get("collection.world.done", mundo), Modifier.weight(1f))
            } else {
                // La coleccion ENTERA aunque se vea solo la del mundo: el monton
                // para vender cuenta lo apartado en cualquiera de las dos.
                VentaDeColeccion(
                    if (faltando) base else cartas, visibles, cargando || (faltando && faltan == null), onVender, onVenderRepetidas,
                    sobranCopias, sobranCreditos, Modifier.weight(1f), onVenderLote, onArteCambiado,
                    soloSobrantes = soloSobrantes && !faltando, soloMirar = faltando,
                )
            }
        }

        exportada?.let { texto ->
            ConfirmarPanel(
                titulo = forge.neo.NeoText.get("collection.export.title"),
                texto = tr("Una línea por impresión, con la expansión y el número: cópiala e impórtala en Moxfield, Archidekt, ManaBox o cualquier programa que lea listas de colección.") +
                    "\n\n" + texto,
                textoAceptar = tr("Cerrar"),
                textoCopiar = texto,
                colorAceptar = Neo.Acento,
                onCancelar = { exportada = null },
                onAceptar = { exportada = null },
            )
        }
    }
}

/** Las cartas de la coleccion que pasan la busqueda y, si se pide, solo las que sobran. */
fun filtrarColeccion(
    cartas: List<QuestBridge.EnColeccion>,
    busqueda: String,
    soloSobrantes: Boolean,
): List<QuestBridge.EnColeccion> {
    // Cada palabra en el nombre, el tipo o el TEXTO, en el orden que sea
    // (decision 397): "defender" o "flying, vigilance".  Antes solo el nombre.
    val palabras = forge.neo.deck.SearchTerms.parse(busqueda)
    return cartas.filter {
        forge.neo.deck.SearchTerms.allIn(palabras, it.busqueda.ifEmpty { it.carta.nombre.lowercase() }) &&
            (!soloSobrantes || it.sobran > 0)
    }
}

/**
 * VENDER: la rejilla de tu coleccion, la carta elegida con sus botones y
 * "vender todas las repetidas".
 *
 * Vive aparte de [QuestCollectionScreen] porque sale en DOS sitios: ahi y en
 * la pestanya "Vender" de la tienda (decision 298).  Discord, 11-10-2026, en
 * una tableta: *"How can I sell cards to the shop in quest mode? ... I can't
 * seem to switch to a sell mode only a buy mode"* - vender estaba solo en la
 * coleccion, y en el escritorio es una pestanya de la tienda.  Quien quiere
 * vender lo busca donde se compra.
 *
 * La busqueda y el "solo lo que sobra" los pone quien la usa, en su cabecera:
 * aqui llegan ya aplicados ([visibles]).
 *
 * VENDER EN LOTE (decision 306).  Discord, 11-10-2026: *"mass sell cards in
 * quest with the exception of cards needed in currently built decks and/or
 * even filter out cards to sell by their rarity or color identity"*, y *"in
 * forge adventure ... you can mark cards and basically send them to a kind of
 * 'sell pile'"*.  Tres piezas, las del escritorio:
 *
 * - **Filtros** de identidad de color, rareza y "sin las de mis mazos".
 * - **El monton**: desde la carta elegida se aparta para vender, y se vende
 *   todo junto.
 * - **Vender lo que se ve**, si no hay monton.
 *
 * Y los dos venden **solo las copias que no usa ningun mazo** ([libres]): asi
 * es como lo pidieron, y asi un lote no puede romper un mazo.  Preguntan
 * antes, con cuantas copias y cuanto dan.
 */
@Composable
fun VentaDeColeccion(
    cartas: List<QuestBridge.EnColeccion>,
    visibles: List<QuestBridge.EnColeccion>,
    cargando: Boolean,
    onVender: (indice: Int, cuantas: Int) -> Unit,
    onVenderRepetidas: () -> Unit,
    sobranCopias: Int,
    sobranCreditos: Int,
    modifier: Modifier = Modifier,
    onVenderLote: (Map<Int, Int>) -> Unit = {},
    /** Tras cambiar el arte de una carta (decision 307): lo cobrado o -1, y los creditos que quedan. */
    onArteCambiado: (cobrado: Int, quedan: Long) -> Unit = { _, _ -> },
    /** Si quien llama tiene puesto «Solo lo que sobra»: para decir por que no sale nada. */
    soloSobrantes: Boolean = false,
    /**
     * Cartas que NO son tuyas (las que te faltan del mundo, decision 791): en
     * gris, sin precio ni nada de vender, y tocar una la amplia.
     */
    soloMirar: Boolean = false,
) {
    // CAMBIAR EL ARTE (decision 307): las impresiones de la elegida, cuantas
    // copias y la que se va a pagar.
    var artes by remember { mutableStateOf<QuestBridge.ArtesDeCarta?>(null) }
    var copiasArte by remember { mutableIntStateOf(1) }
    var arteElegido by remember { mutableStateOf<Int?>(null) }

    // QUE CARTA ESTA ELEGIDA, por su clave (decision 306: el indice se corre al
    // vender la ultima copia de otra).
    //
    // ⚠️ Tocar una carta la ELIGE, no la vende (DECISIONES 35).  Vender es
    // irreversible y se paga en cartas, asi que no puede estar a un toque de
    // distancia de mirar - es el principio 6, y ademas es lo que hace el
    // escritorio (`QuestShopScreen.sellTile` solo pone `chosenSell`).
    var elegida by remember { mutableStateOf<String?>(null) }
    // El panel de la elegida, plegado a una linea (decision 486).
    var panelPlegado by remember { mutableStateOf(false) }
    // Los filtros, plegables y recordados (decision 486).
    var filtrosAbiertos by remember { mutableStateOf(Ajustes.leerBool("questSellFilters", true)) }

    // La elegida puede haberse acabado - se vendio la ultima copia - o haberse
    // salido del filtro.  Dejar el panel abierto sobre una carta que ya no esta
    // seria vender a ciegas la siguiente vez.
    val aLaVenta = remember(cartas, elegida) { cartas.firstOrNull { it.clave == elegida } }

    // ---- los filtros de vender (decision 306) ----
    var colores by remember { mutableIntStateOf(0) }
    var incoloras by remember { mutableStateOf(false) }
    var multicolor by remember { mutableStateOf(false) }
    var rarezas by remember { mutableStateOf(emptySet<forge.card.CardRarity>()) }
    var sinMisMazos by remember { mutableStateOf(false) }
    // Tipo y coste, como el constructor (decision 397: "todas esas cosas que
    // tenemos en el creador de mazos tenemos que tenerlo tambien en la parte
    // de coleccion").  El 7 es "7 o mas".
    var tipos by remember { mutableStateOf(emptySet<forge.card.CardType.CoreType>()) }
    var costes by remember { mutableStateOf(emptySet<Int>()) }
    // ORDENAR POR VALOR (decision 473, itch.io 23-10-2026: "sort by
    // cost/value"): la mas cara primero; a igual precio, por nombre.
    var porValor by remember { mutableStateOf(false) }
    var porColor by remember { mutableStateOf(false) }
    val filtradas = remember(visibles, colores, incoloras, multicolor, rarezas, sinMisMazos, tipos, costes, porValor, porColor, soloMirar) {
        visibles.filter { e ->
            val id = e.carta.colores
            (rarezas.isEmpty() || e.rareza in rarezas) &&
                (tipos.isEmpty() || e.tipos.any { it in tipos }) &&
                (costes.isEmpty() || minOf(e.cmc, 7) in costes) &&
                (!sinMisMazos || soloMirar || e.libres > 0) &&
                // Dentro del color se SUMA, como en el constructor.
                ((colores == 0 && !incoloras && !multicolor) ||
                    (id and colores) != 0 ||
                    (incoloras && id == 0) ||
                    (multicolor && Integer.bitCount(id) > 1))
        }.let {
            if (porValor && !soloMirar) it.sortedByDescending { e -> e.precioVenta }
            else if (porColor) it.sortedWith(compareBy(forge.neo.deck.DeckEditor.colorOrder()) { e -> e.papel })
            else it
        }
    }

    // ---- el monton para vender, por clave ----
    var monton by remember { mutableStateOf(emptySet<String>()) }
    // Lo apartado que sigue en la coleccion (vendida la ultima copia, se va).
    val apartadas = remember(cartas, monton) { cartas.filter { it.clave in monton } }
    // Lo que venderia el lote: el monton si hay, si no lo que se ve.  Solo las
    // copias que no usa ningun mazo.
    val lote = if (apartadas.isNotEmpty()) apartadas else filtradas
    val loteCopias = lote.sumOf { it.libres }
    val loteCreditos = lote.sumOf { it.libres * it.precioVenta }
    var preguntar by remember { mutableStateOf(false) }
    // VER EL MONTON (decision 358).  Pedido con cientos de cartas apartadas:
    // la marca de cada una y la linea del resumen no dejan repasarlo.  La
    // rejilla ensenya SOLO lo apartado, sin filtros (si no, lo que no los pasa
    // no se veria), y desde ahi se saca lo que sobre.  Vaciado el monton, se
    // vuelve sola a la coleccion.
    var verMonton by remember { mutableStateOf(false) }
    val mirandoMonton = verMonton && apartadas.isNotEmpty()
    val enRejilla = if (mirandoMonton) apartadas else filtradas
    LaunchedEffect(apartadas.isEmpty()) { if (apartadas.isEmpty()) verMonton = false }

    Box(modifier) {
    Column(Modifier.fillMaxSize()) {
        if (sobranCopias > 0 && !soloMirar) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    tr("Sobran {0} copias repetidas: {1} cr\u00e9ditos.", sobranCopias, sobranCreditos),
                    color = Neo.TextoSuave,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                BotonPlano(tr("Vender todas las repetidas"), onPulsar = onVenderRepetidas)
            }
        }

        if (!cargando && cartas.isEmpty() && !soloMirar) {
            Vacio(tr("Todav\u00eda no tienes ninguna carta. Compra un sobre en la tienda."))
        }

        // ---- filtros: identidad de color, rareza y lo que no usan tus mazos ----
        if (cartas.isNotEmpty()) {
            // Mirando el monton los filtros no mandan: fuera, para que no
            // parezca que filtran lo que se ve (principio 1).
            if (!mirandoMonton && filtrosAbiertos) Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Mana.ORDEN.forEach { m ->
                    ChipDeColor(m, (colores and m) != 0) { colores = colores xor m }
                    Spacer(Modifier.width(6.dp))
                }
                ChipDeColor(0, incoloras) { incoloras = !incoloras }
                Spacer(Modifier.width(6.dp))
                ChipDeColor("M", Mana.Oro, multicolor) { multicolor = !multicolor }
                Spacer(Modifier.width(14.dp))
                Text(tr("Rareza"), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp),
                    modifier = Modifier.padding(end = 6.dp))
                RAREZAS_DEL_FILTRO.forEach { (letra, rareza) ->
                    ChipTexto(letra, rareza in rarezas, colorDeRareza(rareza)) {
                        rarezas = if (rareza in rarezas) rarezas - rareza else rarezas + rareza
                    }
                    Spacer(Modifier.width(4.dp))
                }
                // Los dos son de lo TUYO: mirando las que faltan no pintan nada.
                if (!soloMirar) {
                    Spacer(Modifier.width(10.dp))
                    ChipTexto(tr("Sin las de mis mazos"), sinMisMazos) { sinMisMazos = !sinMisMazos }
                    Spacer(Modifier.width(10.dp))
                    // El texto del jar: "Valor", en los once idiomas.
                    ChipTexto(forge.neo.NeoText.get("sort.caption") + " " + forge.neo.NeoText.get("sort.value"),
                        porValor) { porValor = !porValor; porColor = false }
                }
                // Discord, 26-12-2026 (decision 889).  Tambien en las que faltan.
                Spacer(Modifier.width(if (soloMirar) 10.dp else 4.dp))
                ChipTexto(forge.neo.NeoText.get("sort.caption") + " " + forge.neo.NeoText.get("draft.sort.color"),
                    porColor) { porColor = !porColor; porValor = false }
            }
            // Tipo y coste, en su propia fila como en el constructor.
            if (!mirandoMonton && filtrosAbiertos) Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())
                    .padding(start = 20.dp, end = 20.dp, top = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(tr("Tipo"), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp),
                    modifier = Modifier.padding(end = 6.dp))
                TIPOS_DEL_FILTRO.forEach { tipo ->
                    ChipTexto(tipo.translatedName, tipo in tipos) {
                        tipos = if (tipo in tipos) tipos - tipo else tipos + tipo
                    }
                    Spacer(Modifier.width(4.dp))
                }
                Spacer(Modifier.width(14.dp))
                Text(tr("Coste"), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp),
                    modifier = Modifier.padding(end = 6.dp))
                (0..7).forEach { cmc ->
                    ChipTexto(if (cmc == 7) "7+" else cmc.toString(), cmc in costes) {
                        costes = if (cmc in costes) costes - cmc else costes + cmc
                    }
                    Spacer(Modifier.width(4.dp))
                }
            }

            // ---- el lote: el monton, o lo que se ve ----
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    if (soloMirar) forge.neo.NeoText.get("count.cards", filtradas.size)
                    else if (apartadas.isNotEmpty())
                        tr("Mont\u00f3n para vender: {0} cartas \u00b7 {1} copias fuera de tus mazos \u00b7 {2} cr.",
                            apartadas.size, loteCopias, loteCreditos)
                    else tr("Lo que se ve, fuera de tus mazos: {0} copias \u00b7 {1} cr.", loteCopias, loteCreditos),
                    color = if (apartadas.isNotEmpty()) Neo.Texto else Neo.TextoSuave,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                if (!mirandoMonton) {
                    // El punto dice que hay filtros puestos aunque esten plegados.
                    val puestos = colores != 0 || incoloras || multicolor || rarezas.isNotEmpty() ||
                        tipos.isNotEmpty() || costes.isNotEmpty() || porColor || (!soloMirar && (sinMisMazos || porValor))
                    BotonPlano((if (filtrosAbiertos) tr("Filtros ▴") else tr("Filtros ▾")) + if (puestos) " •" else "") {
                        filtrosAbiertos = !filtrosAbiertos
                        Ajustes.escribirBool("questSellFilters", filtrosAbiertos)
                    }
                    Spacer(Modifier.width(8.dp))
                }
                if (apartadas.isNotEmpty()) {
                    BotonPlano(if (mirandoMonton) tr("Ver toda la colecci\u00f3n") else tr("Ver el mont\u00f3n")) {
                        verMonton = !mirandoMonton
                    }
                    Spacer(Modifier.width(8.dp))
                    BotonPlano(tr("Vaciar el mont\u00f3n")) { monton = emptySet() }
                    Spacer(Modifier.width(8.dp))
                }
                if (!soloMirar) BotonPlano(
                    if (apartadas.isNotEmpty()) tr("Vender el mont\u00f3n") else tr("Vender lo que se ve"),
                    habilitado = loteCopias > 0 && !cargando,
                ) { preguntar = true }
            }
        }

        // Una rejilla en blanco parecia rota (decision 791; Discord, 13-12-2026:
        // "whenever I tap it, basically my collection goes to zero"): se dice que
        // no hay nada y, si es por «Solo lo que sobra», que es lo que sobra.
        if (!cargando && cartas.isNotEmpty() && enRejilla.isEmpty()) {
            val nadaSobra = soloSobrantes && cartas.none { it.sobran > 0 }
            Vacio(
                if (nadaSobra) forge.neo.NeoText.get("shop.sell.noSpare") + " " +
                    forge.neo.NeoText.get("shop.sell.spareWhy", QuestBridge.copiasQueSeGuardan)
                else forge.neo.NeoText.get("shop.sell.noMatch"),
            )
        }

        val serie = remember(enRejilla) { enRejilla.map { it.carta } }
        // Pellizcar acerca o aleja las cartas (decision 433), como en la tienda
        // y el editor (decision 371), y se recuerda.
        val zoom = rememberZoomDeRejilla("questSellZoom", 118f)
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = zoom.dp),
            // Con el panel flotando, hueco abajo para llegar a la ultima fila.
            contentPadding = PaddingValues(start = 20.dp, top = 20.dp, end = 20.dp,
                bottom = if (aLaVenta == null) 20.dp else if (panelPlegado) 90.dp else 230.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f).pellizcoDeRejilla(zoom),
        ) {
            items(enRejilla.size) { i ->
                val e = enRejilla[i]
                val esLaElegida = e.clave == elegida
                val apartada = e.clave in monton
                CartaTocable(
                    carta = e.carta,
                    rotulo = if (soloMirar) "" else (if (apartada) "\u2713 " else "") + "x" + e.copias +
                        (if (e.sobran > 0) "  " + tr("(sobran {0})", e.sobran) else ""),
                    detalle = if (soloMirar) "" else tr("{0} cr. cada una", e.precioVenta),
                    gris = soloMirar,
                    resaltada = esLaElegida || apartada || e.sobran > 0,
                    colorResalte = when {
                        esLaElegida -> Neo.Acento
                        apartada -> Neo.Peligro
                        else -> Neo.Aviso
                    },
                    serie = serie,
                    enSerie = i,
                    // Tocar ELIGE.  Volver a tocarla la suelta, que es la
                    // unica forma de cerrar el panel sin vender nada desde
                    // la propia rejilla.
                    // Una que no tienes no se elige: se amplia, en color.
                    onTocar = {
                        if (soloMirar) Zoom.mostrarEnSerie(serie, i)
                        else elegida = if (esLaElegida) null else e.clave
                    },
                )
            }
        }
    }

        // ---- la carta elegida, FLOTANDO abajo (decision 486) ------------
        // Antes iba encima de la rejilla y la empujaba: en un movil en
        // horizontal, con los filtros, no quedaba sitio para la coleccion
        // (Discord, 23-10-2026: "covers the entire collection ... kind of
        // impossible to select anything").  Ahora flota sobre la rejilla, que
        // deja hueco abajo para poder llegar a lo de debajo, y se pliega a una
        // linea.
        if (aLaVenta != null) {
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                if (panelPlegado) {
                    Panel(Modifier, borde = Neo.Acento) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                aLaVenta.carta.nombre + "  ·  " +
                                    tr("{0} cr. cada una  -  tienes {1}", aLaVenta.precioVenta, aLaVenta.copias),
                                color = Neo.Texto,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            BotonPlano(tr("Vender una")) { onVender(aLaVenta.indice, 1) }
                            Spacer(Modifier.width(6.dp))
                            BotonPlano("▴") { panelPlegado = false }
                            Spacer(Modifier.width(6.dp))
                            BotonPlano("✕") { elegida = null }
                        }
                    }
                } else {
                    Panel(Modifier, borde = Neo.Acento) {
                        Column(Modifier.fillMaxWidth()) {
                            Column(Modifier.fillMaxWidth()) {
                                Text(
                                    aLaVenta.carta.nombre,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Neo.Texto,
                                )
                                Text(
                                    tr("{0} cr. cada una  -  tienes {1}", aLaVenta.precioVenta, aLaVenta.copias),
                                    color = Neo.TextoSuave,
                                    style = TextStyle(fontSize = 11.sp),
                                )
                                Text(
                                    // Si la usa un mazo, eso primero: es lo que se
                                    // rompe.  Si no, avisar cuando vender deja la
                                    // carta a CERO, y decir que con ella se va ese
                                    // arte: en la aventura la impresion es contenido.
                                    //
                                    // Hasta la decision 306 decia "todas tus copias
                                    // estan en algun mazo" por no SOBRAR (pasar de las
                                    // que se guardan), aunque no tuvieras ningun mazo.
                                    // Ahora se mira lo que usan de verdad ([libres]).
                                    when {
                                        aLaVenta.libres <= 0 ->
                                            tr("Todas tus copias est\u00e1n en alg\u00fan mazo.")
                                        aLaVenta.libres < aLaVenta.copias ->
                                            tr("{0} en tus mazos; {1} se pueden vender sin tocarlos.",
                                                aLaVenta.copias - aLaVenta.libres, aLaVenta.libres)
                                        aLaVenta.copias <= 1 ->
                                            tr("Es tu \u00fanica copia: al venderla pierdes tambi\u00e9n esta impresi\u00f3n.")
                                        aLaVenta.sobran > 0 ->
                                            tr("Te sobran {0} que no usa ning\u00fan mazo.", aLaVenta.sobran)
                                        else ->
                                            tr("Ning\u00fan mazo la usa.")
                                    },
                                    color = if (aLaVenta.copias <= 1 || aLaVenta.libres <= 0) Neo.Peligro else Neo.TextoSuave,
                                    style = TextStyle(fontSize = 11.sp),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            FilaQueSaltaFila(Modifier.fillMaxWidth()) {
                            // Otro arte, pagando (decision 307).  Las basicas no.
                            if (!aLaVenta.basica) {
                                BotonPlano(tr("Cambiar el arte")) {
                                    QuestBridge.artesDe(aLaVenta.indice) {
                                        artes = it
                                        copiasArte = maxOf(1, it?.copias ?: 1)
                                    }
                                }
                            }
                            // Al monton, o fuera de el (decision 306).  Solo si hay
                            // algo que vender sin tocar un mazo, o ya estaba.
                            val apartada = aLaVenta.clave in monton
                            if (apartada || aLaVenta.libres > 0) {
                                BotonPlano(if (apartada) tr("Sacar del mont\u00f3n") else tr("Al mont\u00f3n para vender")) {
                                    monton = if (apartada) monton - aLaVenta.clave else monton + aLaVenta.clave
                                }
                            }
                            BotonPlano(tr("Vender una")) { onVender(aLaVenta.indice, 1) }
                            if (aLaVenta.sobran > 0) {
                                BotonPlano(tr("Vender las {0} que sobran", aLaVenta.sobran)) {
                                    onVender(aLaVenta.indice, aLaVenta.sobran)
                                }
                            }
                            BotonPlano(tr("Minimizar ▾")) { panelPlegado = true }
                            BotonPlano(tr("Dejarlo")) { elegida = null }
                            }
                        }
                    }
                }
            }
        }

    // Lo que no se deshace, se pregunta: cuantas copias y cuanto dan.  La
    // respuesta grande es cancelar (principio 6).
    if (preguntar) {
        val plan = lote.filter { it.libres > 0 }.associate { it.indice to it.libres }
        Confirmacion(
            titulo = tr("\u00bfVender {0} copias por {1} cr\u00e9ditos?", loteCopias, loteCreditos),
            detalle = tr("Solo las copias que no usa ninguno de tus mazos: tus mazos no pierden nada. Lo vendido vuelve al mostrador de sueltas, m\u00e1s caro."),
            aceptar = tr("Vender"),
            onAceptar = {
                preguntar = false
                monton = emptySet()
                onVenderLote(plan)
            },
            onCancelar = { preguntar = false },
        )
    }

    // ---- cambiar el arte (decision 307) ----
    artes?.let { a ->
        val contador: (@Composable () -> Unit)? =
            if (a.copias > 1) { { ContadorDeCopias(copiasArte, a.copias) { copiasArte = it } } } else null
        SelectorDeArte(
            titulo = tr("Cambiar el arte \u00b7 {0}", a.nombre),
            ayuda = if (a.impresiones.size <= 1)
                tr("Esta carta no tiene otro arte en las expansiones de esta Quest.")
            else tr("Se paga por copia, seg\u00fan la rareza, y los artes especiales (borderless, showcase, arte extendido, Secret Lair) cuestan el triple. Los mazos que la usan se quedan con las copias viejas que te queden y el resto pasa al arte nuevo."),
            impresiones = a.impresiones,
            onCancelar = { artes = null },
            onElegir = { id -> if (id != 0) arteElegido = id },
            cabecera = contador,
        )
    }
    val elegidoArte = arteElegido
    val conArtes = artes
    if (elegidoArte != null && conArtes != null) {
        val destino = conArtes.impresiones.getOrNull(elegidoArte)
        val total = (conArtes.precios.getOrNull(elegidoArte) ?: 0) * copiasArte
        Confirmacion(
            titulo = tr("\u00bfCambiar el arte?"),
            detalle = tr("{0} copias de {1}, al arte de {2}, por {3} cr\u00e9ditos. Los mazos que la usan se quedan con las copias viejas que te queden y el resto pasa al arte nuevo.",
                copiasArte, conArtes.nombre, destino?.rotulo?.substringAfter("\n") ?: "", total),
            aceptar = tr("Cambiar"),
            onAceptar = {
                arteElegido = null
                QuestBridge.cambiarArte(elegidoArte, copiasArte) { cobrado, quedan ->
                    if (cobrado >= 0) {
                        artes = null
                        elegida = null
                    }
                    onArteCambiado(cobrado, quedan)
                }
            },
            onCancelar = { arteElegido = null },
        )
    }
    }
}

// ======================================================================
//  Confirmacion
// ======================================================================

/**
 * "Seguro?", para lo que no se deshace.
 *
 * Aqui y no en `Widgets.kt` porque de esto solo hay en las campanas: borrar una
 * aventura, abandonar una run.  Es el principio 6 - lo irreversible se
 * pregunta - y el boton peligroso **no** va marcado como el principal: el que
 * resalta es cancelar.
 */
@Composable
fun Confirmacion(
    titulo: String,
    detalle: String,
    aceptar: String,
    onAceptar: () -> Unit,
    onCancelar: () -> Unit,
    // La respuesta segura, la grande.  "Cancelar" salvo que se diga otra cosa
    // (el aviso de los bloqueos: "Volver a bloquear", decision 211).
    cancelar: String = tr("Cancelar"),
    // Tocar fuera del cuadro.  Lo de siempre es cancelar; cuando "cancelar" es
    // una accion de verdad (el bloquear de la decision 432), fuera no hace nada.
    onFondo: () -> Unit = onCancelar,
) {
    // Atras, lo mismo que tocar fuera (decision 961): en la mesa, si no, abriria
    // el menu de la partida por debajo de la pregunta.
    androidx.activity.compose.BackHandler(enabled = Zoom.carta == null, onBack = onFondo)
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.88f))
            .clickable(onClick = onFondo),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                // ⚠️ TOPE, NO MEDIDA.  Con `width(420.dp)` fijo, en una pantalla
                // corta el cuadro no encoge: se sale por los lados y se lleva
                // los botones con el, o sea que la pregunta que no se puede
                // deshacer se queda sin "Cancelar" visible.  Es la misma
                // familia de fallo que la decision 80.
                .fillMaxWidth(0.92f)
                .widthIn(max = 420.dp)
                .heightIn(max = 380.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Peligro.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
                .clickable(onClick = {})
                .padding(22.dp),
        ) {
            Column {
                Text(titulo, style = MaterialTheme.typography.titleMedium, color = Neo.Texto)
                Spacer(Modifier.height(10.dp))
                // El detalle se desplaza si hace falta, pero los botones NO se
                // van con el: viven fuera del scroll.
                Box(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Text(detalle, color = Neo.TextoSuave, style = MaterialTheme.typography.bodyMedium)
                }
                Spacer(Modifier.height(18.dp))
                // LOS DOS DEL MISMO TAMANYO (decision 563, Discord: *"Could you
                // make the Confirm and Cancel buttons the same size?"*).  La segura
                // se sigue distinguiendo por el color, que es lo que dice el
                // principio 6b ("con la respuesta segura marcada"); que encima
                // fuera mas grande hacia parecer la otra un boton de segunda.
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    BotonPlano(aceptar, modifier = Modifier.weight(1f).heightIn(min = 48.dp), onPulsar = onAceptar)
                    BotonGrande(cancelar, modifier = Modifier.weight(1f).heightIn(min = 48.dp), onPulsar = onCancelar)
                }
            }
        }
    }
}

/**
 * El buscador de mundos (crear Quest y viajar en el bazar): por nombre o por
 * expansion, como el escritorio (`QuestBazaarScreen.paintWorlds`).
 */
internal fun mundoCoincide(m: QuestBridge.MundoBrief, busqueda: String): Boolean {
    val q = busqueda.trim()
    return q.isEmpty() || m.nombre.contains(q, ignoreCase = true) || m.expansiones.contains(q, ignoreCase = true)
}

