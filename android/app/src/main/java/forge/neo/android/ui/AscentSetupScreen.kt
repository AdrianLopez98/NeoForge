package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.AscentBridge

/**
 * MONTAR UNA RUN.
 *
 * Nunca se empieza una sin pasar por aqui: de una run **no se vuelve atras**,
 * asi que una casilla del menu que la empezara al pulsarla se llevaria por
 * delante la que hubiera a medias y dejaria dentro a quien solo entro a ver que
 * era esto (principio 6).
 *
 * Tres decisiones y ninguna es un ajuste:
 *
 * - **Con que reglas.**  Estandar son 30 cartas y 20 vidas; Commander son un
 *   comandante de ancla, 60 cartas y 40 vidas - y ahi **todo lo de cartas va
 *   por dos**: los premios dan 2 de 6 y quitar quita dos.
 * - **A que Ascension.**  Cada nivel toca un numero que ya existe, y **se
 *   apilan**: elegir el 5 mete los cinco.  Por eso se listan todos los que
 *   estaran activos, no solo el ultimo.
 * - **Con que comandante**, si es de Commander.  O que lo elija el juego: no
 *   todo el mundo quiere leerse ochocientos legendarios antes de empezar una
 *   run de cuarenta minutos.
 *
 * ⚠️ **Se reparte en dos columnas solo si caben** (21-09-2026).  Estaba escrito
 * con una columna fija de 360 dp, y en un movil en horizontal eso deja 280 dp
 * para la rejilla de comandantes: dos cartas por fila y la busqueda partida.
 * Por debajo de [ANCHO_DOS_COLUMNAS] se apila, que es lo que un movil pide.
 */
@Composable
fun AscentSetupScreen(
    maxAscension: Int,
    topeAscension: Int,
    victorias: Int,
    hitos: List<String>,
    /**
     * Las diez frases de la escalera, en orden, **tal cual las dice el motor**.
     *
     * Antes estaban escritas a mano aqui y ya habian mentido: decian que el
     * descanso curaba "20% en vez de 30%" cuando el escritorio habia cambiado
     * la formula del nivel 2 a "la mitad de lo que te falta".  Ver
     * `AscentBridge.efectosDeAscension`.
     */
    efectosDeAscension: List<String>,
    comandantes: List<Pair<Int, CardBrief>>,
    busqueda: String,
    hayRunAMedias: Boolean,
    onBuscar: (String) -> Unit,
    onEmpezar: (commander: Boolean, ascension: Int, indiceComandante: Int, colores: Int, indiceCompanero: Int) -> Unit,
    onVolver: () -> Unit,
    /** Las expansiones para el pozo de la run (decision 200), de la mas vieja a la mas nueva. */
    expansiones: List<forge.neo.android.engine.AscentBridge.Expansion> = emptyList(),
    /** Las mismas y las Un-sets, para anyadir una a una al bloque (decision 741). */
    expansionesConUn: List<forge.neo.android.engine.AscentBridge.Expansion> = emptyList(),
    /** Lo que deja el pozo elegido; null con "todas". */
    infoPozo: forge.neo.android.engine.AscentBridge.InfoPozo? = null,
    /** Cambiar el pozo: "" (todas), "range:LEA:4ED" o "set:LEG". */
    onPozo: (String) -> Unit = {},
    /**
     * Leer la semilla (decision 234): `fuente` 1 = reto de la semana, 2 = un
     * codigo pegado, 3 = el reto de hoy (decision 237).  Contesta lo que dice,
     * o la clave del error.
     */
    onSemilla: (fuente: Int, codigo: String, (AscentBridge.SemillaBrief?, String?) -> Unit) -> Unit =
        { _, _, listo -> listo(null, null) },
    /**
     * Empezar la run de ese codigo (el del reto de la semana tambien es un
     * codigo).  Con `propio`, el mismo mundo con los colores o el comandante
     * elegidos aqui (indice de [comandantes]).
     */
    onEmpezarConCodigo: (codigo: String, propio: Boolean, colores: Int, indiceComandante: Int, indiceCompanero: Int) -> Unit =
        { _, _, _, _, _ -> },
    /** Los comandantes favoritos (decision 251): por nombre, el filtro, cuantos, y marcar uno. */
    favoritos: Set<String>? = null,
    soloFavoritos: Boolean = false,
    cuantosFavoritos: Int = 0,
    onFavorito: (String) -> Unit = {},
    onSoloFavoritos: () -> Unit = {},
    /** «Con mazo montado» (decision 598): el filtro y cuales lo tienen. null = sin el. */
    montados: FiltroMontados? = null,
    identidad: FiltroIdentidad? = null,
    /** Las paginas siguientes de comandantes y el de "Al azar" (decision 261). */
    fuenteComandantes: FuenteDeComandantes? = null,
) {
    // LA SEMILLA (decision 234): nueva al azar (0, las pestanyas de Estandar y
    // Commander), el reto de la semana (1), la de un codigo (2) o el reto de hoy
    // (3, decision 237).  Con un reto, el resto de la pantalla lo pone el codigo.
    var fuente by remember { mutableIntStateOf(0) }
    // El ultimo reto elegido: volver a la pestanya de Retos lo deja donde estaba.
    var reto by remember { mutableIntStateOf(3) }
    // El reloj de los retos: la cuenta atras, y si cambia el dia (en UTC), se
    // vuelve a leer la semilla - quien deje la pantalla abierta a medianoche no
    // se queda con el reto de ayer.
    var ahora by remember { mutableStateOf(java.time.Instant.now()) }
    var dia by remember { mutableStateOf(forge.neo.ascent.AscentSeed.today()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(15_000)
            ahora = java.time.Instant.now()
            val hoy = forge.neo.ascent.AscentSeed.today(ahora)
            if (hoy != dia) dia = hoy
        }
    }
    var codigo by remember { mutableStateOf("") }
    var semilla by remember { mutableStateOf<AscentBridge.SemillaBrief?>(null) }
    var errorSemilla by remember { mutableStateOf<String?>(null) }
    // Con un codigo pegado: su mazo (false) o el mio (true).  El reto de la
    // semana no lo ofrece: ahi todos con el mismo.
    var mazoPropio by remember { mutableStateOf(false) }
    val propio = fuente == 2 && mazoPropio
    LaunchedEffect(fuente, codigo, dia) {
        if (fuente == 0) {
            semilla = null
            errorSemilla = null
        } else {
            onSemilla(fuente, codigo) { brief, error ->
                semilla = brief
                errorSemilla = error
            }
        }
    }
    val problemaSemilla: String? = when {
        fuente == 0 -> null
        semilla == null -> textoDeErrorDeSemilla(if (fuente == 2 && codigo.isBlank()) "ascent.seed.err.empty" else errorSemilla)
        else -> problemaDe(semilla!!, propio, semanal = fuente == 1)
    }
    var commander by remember { mutableStateOf(false) }
    // El ultimo nivel elegido sale marcado (como el escritorio, decision 334),
    // recortado a lo desbloqueado.
    var ascension by remember {
        mutableIntStateOf(runCatching {
            forge.neo.NeoSettings.getInt(forge.neo.NeoSettings.ASCENT_LAST_ASCENSION, 0)
                .coerceIn(0, forge.neo.ascent.AscentUnlocks.maxAscension())
        }.getOrDefault(0))
    }
    var elegido by remember { mutableIntStateOf(-1) }
    // EL COMPANERO (decision 452): si el elegido lo admite, sus candidatos; el
    // elegido de entre ellos (indice de `comandantes`, -1 = sin el); y si se
    // esta eligiendo, en la rejilla de siempre encima de todo.
    var companeros by remember { mutableStateOf<List<Pair<Int, CardBrief>>>(emptyList()) }
    var companero by remember { mutableIntStateOf(-1) }
    var eligiendoCompanero by remember { mutableStateOf(false) }
    LaunchedEffect(elegido) {
        companero = -1
        companeros = emptyList()
        if (elegido >= 0) AscentBridge.companerosDe(elegido) { lista, fijo ->
            companeros = lista
            companero = fijo
        }
    }
    // Las mesas de cuatro (decision 539), en el mismo ajuste que el escritorio:
    // AscentBridge.empezar lo lee al montar la run.
    var mesas by remember {
        mutableStateOf(runCatching { forge.neo.NeoSettings.getBool(AscentBridge.MESAS, false) }.getOrDefault(false))
    }
    // La casilla de copias (decision 691), en el mismo ajuste que el escritorio.
    var copias by remember {
        mutableStateOf(runCatching { forge.neo.NeoSettings.getBool(AscentBridge.COPIAS, false) }.getOrDefault(false))
    }
    // La casilla de escudos (decision 715), en el mismo ajuste que el escritorio.
    var escudos by remember {
        mutableStateOf(runCatching { forge.neo.NeoSettings.getBool(AscentBridge.ESCUDOS, false) }.getOrDefault(false))
    }
    // EMPEZAR CON UN PRECONSTRUIDO (decision 743): la pestanya de Commander,
    // en el mismo ajuste que el escritorio; el elegido va al puente, que es
    // quien lo lee al empezar (null = uno al azar).
    var porPrecon by remember {
        mutableStateOf(runCatching { forge.neo.NeoSettings.getBool(AscentBridge.PRECON, false) }.getOrDefault(false))
    }
    var precons by remember { mutableStateOf<List<forge.neo.android.engine.QuestBridge.MazoBrief>>(emptyList()) }
    var preconElegido by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(commander, porPrecon) {
        if (commander && porPrecon && precons.isEmpty()) AscentBridge.precons { precons = it }
    }
    LaunchedEffect(preconElegido) { AscentBridge.preconElegido = preconElegido }
    val pestanyaPrecon = PestanyaPrecon(
        activa = porPrecon,
        precons = precons,
        elegido = preconElegido,
        onActiva = { on ->
            porPrecon = on
            runCatching {
                forge.neo.NeoSettings.setBool(AscentBridge.PRECON, on)
                forge.neo.NeoSettings.save()
            }
        },
        onElegir = { preconElegido = it },
    )
    // El mazo de salida de Estandar: generado, de un tema (decision 798) o
    // drafteado, en los mismos ajustes que el escritorio: AscentBridge.empezar
    // los lee al montar la run.
    var salida by remember {
        mutableStateOf(runCatching {
            when {
                forge.neo.NeoSettings.getBool(AscentBridge.DRAFT, false) -> Salida.DRAFT
                forge.neo.NeoSettings.getBool(AscentBridge.TEMATICO, false) -> Salida.TEMA
                else -> Salida.GENERADO
            }
        }.getOrDefault(Salida.GENERADO))
    }
    val onSalida: (Salida) -> Unit = { s ->
        salida = s
        runCatching {
            forge.neo.NeoSettings.setBool(AscentBridge.DRAFT, s == Salida.DRAFT)
            forge.neo.NeoSettings.setBool(AscentBridge.TEMATICO, s == Salida.TEMA)
            forge.neo.NeoSettings.save()
        }
    }
    // El companero va JUNTO AL ELEGIDO, encima de la rejilla (decision 543):
    // en la columna de ajustes quedaba fuera de la vista al tocar el
    // comandante abajo, y lo siguiente que se veia era "Empezar" (Discord,
    // 28-10-2026: *"selecting him just starts the run"*).
    val companeroArriba: @Composable () -> Unit = {
        FilaDeCompanero(
            companeros = companeros,
            companero = companero,
            onAnadir = { eligiendoCompanero = true },
            onQuitar = { companero = -1 },
        )
    }
    val filaCompanero: @Composable () -> Unit = {
        FilaDeMesas(mesas) { on ->
            mesas = on
            runCatching {
                forge.neo.NeoSettings.setBool(AscentBridge.MESAS, on)
                forge.neo.NeoSettings.save()
            }
        }
    }
    // La casilla de copias (decision 691): solo al montar una run nueva de
    // Commander.  Con un codigo las copias las dice el codigo (2C), asi que ahi
    // no sale: una casilla que no hace nada es peor que no tenerla.
    val filaCopias: @Composable () -> Unit = {
        FilaDeCopias(copias) { on ->
            copias = on
            runCatching {
                forge.neo.NeoSettings.setBool(AscentBridge.COPIAS, on)
                forge.neo.NeoSettings.save()
            }
        }
    }
    // La casilla de escudos (decision 715): en los dos modos, solo al montar
    // una run nueva (con un codigo lo dice el codigo, WD).
    val filaEscudos: @Composable () -> Unit = {
        FilaDeEscudos(escudos) { on ->
            escudos = on
            runCatching {
                forge.neo.NeoSettings.setBool(AscentBridge.ESCUDOS, on)
                forge.neo.NeoSettings.save()
            }
        }
    }
    var confirmar by remember { mutableStateOf(false) }
    // Los colores del mazo de Estandar, EN EL ORDEN EN QUE SE MARCARON: marcar
    // una tercera suelta la mas antigua, y para saber cual es hace falta el
    // orden.  Ver [ColoresDelMazo].
    var colores by remember { mutableStateOf(listOf<Int>()) }
    val mascara = colores.fold(0) { m, c -> m or c }

    // DE QUE EXPANSIONES (decision 200): 0 todas, 1 desde/hasta, 2 las que se
    // elijan una a una - un bloque a medida (decision 208; antes era "solo una").
    var tipoPozo by remember { mutableIntStateOf(0) }
    var desde by remember { mutableStateOf<String?>(null) }
    var hasta by remember { mutableStateOf<String?>(null) }
    var varias by remember { mutableStateOf(listOf<String>()) }
    // En el desde/hasta, si entran tambien las Un-sets (decision 741; apagado).
    var conUn by remember { mutableStateOf(false) }
    // Que hueco se esta eligiendo en el selector: "desde", "hasta", "una" (anyadir) o null.
    var eligiendoExpansion by remember { mutableStateOf<String?>(null) }
    val todasConUn = expansionesConUn.ifEmpty { expansiones }
    fun specPozo(): String = when (tipoPozo) {
        1 -> if (desde != null && hasta != null) "range:$desde:$hasta" + (if (conUn) ":un" else "") else ""
        // "set:" sin ninguna es "aun no has elegido": el motor lo
        // dice y no deja empezar.  NO es "todas".
        2 -> "set:" + varias.joinToString(",")
        else -> ""
    }
    fun avisarPozo() {
        // El comandante elegido puede haberse quedado fuera: se suelta.
        elegido = -1
        onPozo(specPozo())
    }
    // Las combinaciones guardadas (decision 458): las del jar, como el escritorio.
    fun leerGuardadas() = forge.neo.ascent.AscentPoolPresets.all()
        .map { it.serialize() to forge.neo.ascent.AscentPoolPresets.label(it) }
    var guardadas by remember { mutableStateOf(leerGuardadas()) }
    fun usarGuardada(spec: String) {
        val p = forge.neo.ascent.AscentPool.parse(spec)
        when (p.kind) {
            forge.neo.ascent.AscentPool.Kind.RANGE -> { tipoPozo = 1; desde = p.from; hasta = p.to; conUn = p.withUn }
            forge.neo.ascent.AscentPool.Kind.SET -> { tipoPozo = 2; varias = p.sets.toList() }
            else -> tipoPozo = 0
        }
        avisarPozo()
    }
    // EL TEMA (decision 798): los que dan para un mazo con estas expansiones y
    // colores.  null = aun se esta leyendo (la primera vez son 33.000 cartas).
    val conTema = fuente == 0 && !commander && salida == Salida.TEMA
    var temas by remember { mutableStateOf<List<forge.neo.ascent.AscentDeckTheme.Option>?>(null) }
    var tema by remember { mutableStateOf(runCatching { forge.neo.NeoSettings.get(AscentBridge.TEMA, null) }.getOrNull()) }
    var eligiendoTema by remember { mutableStateOf(false) }
    val pozoDeTemas = specPozo()
    LaunchedEffect(conTema, pozoDeTemas, mascara) {
        if (conTema) {
            temas = null
            temas = AscentBridge.temas(pozoDeTemas, mascara)
        }
    }
    val temaPuesto = temas?.firstOrNull { it.id == tema }
    val ponerTema: (String) -> Unit = { id ->
        tema = id
        runCatching {
            forge.neo.NeoSettings.set(AscentBridge.TEMA, id)
            forge.neo.NeoSettings.save()
        }
    }
    val filaTema: @Composable () -> Unit = {
        FilaDeTema(temas, temaPuesto, tema, onElegir = { eligiendoTema = true }) {
            temas?.randomOrNull()?.let { ponerTema(it.id) }
        }
    }
    // Al volver a "nueva al azar", el pozo de la pantalla otra vez: "elegir el
    // mio" con un codigo de Commander lo cambia por el del codigo.
    fun cambiarFuente(nueva: Int) {
        if (nueva == 0 && fuente != 0) avisarPozo()
        fuente = nueva
    }
    // Estandar · Commander · Retos: la primera pregunta (decision 237).
    val queJugar: @Composable () -> Unit = {
        QueJugar(
            commander = commander,
            fuente = fuente,
            onModo = { c ->
                cambiarFuente(0)
                commander = c
                elegido = -1
            },
            onRetos = { if (fuente == 0) cambiarFuente(reto) },
            onFuente = {
                reto = it
                cambiarFuente(it)
            },
            codigo = codigo,
            onCodigo = { codigo = it },
            semilla = semilla,
            ahora = ahora,
        )
    }
    val problemaPozo = if (tipoPozo == 0) null
        else if (commander) infoPozo?.problemaCommander else infoPozo?.problemaEstandar
    val seccionPozo: @Composable () -> Unit = {
        SeccionPozo(
            tipo = tipoPozo,
            onTipo = { t ->
                tipoPozo = t
                if (t == 1 && desde == null && expansiones.isNotEmpty()) {
                    desde = expansiones.first().codigo
                    hasta = expansiones.last().codigo
                }
                avisarPozo()
            },
            desde = expansiones.firstOrNull { it.codigo == desde }?.nombre,
            hasta = expansiones.firstOrNull { it.codigo == hasta }?.nombre,
            // En el orden de la lista (de la mas vieja a la mas nueva), no en el
            // que se anyadieron: un bloque se lee por fechas.
            varias = todasConUn.filter { it.codigo in varias }.map { it.codigo to it.nombre },
            conUn = conUn,
            onConUn = {
                conUn = !conUn
                avisarPozo()
            },
            aviso = forge.neo.ascent.AscentPool.parse(specPozo()).warning()?.let { forge.neo.NeoText.get(it) },
            onQuitar = { codigo ->
                varias = varias - codigo
                avisarPozo()
            },
            onElegir = { eligiendoExpansion = it },
            info = infoPozo,
            commander = commander,
            problema = problemaPozo,
            // Una expansion al azar (decision 269): deja puesto "Elegir
            // expansiones" con esa sola; otro toque, otra.
            guardadas = guardadas,
            actual = forge.neo.ascent.AscentPool.parse(specPozo()).serialize(),
            onUsarGuardada = { usarGuardada(it) },
            onOlvidarGuardada = {
                forge.neo.ascent.AscentPoolPresets.remove(forge.neo.ascent.AscentPool.parse(it))
                guardadas = leerGuardadas()
            },
            onGuardar = forge.neo.ascent.AscentPool.parse(specPozo()).takeIf {
                problemaPozo == null && infoPozo != null && forge.neo.ascent.AscentPoolPresets.canSave(it)
            }?.let { p -> {
                forge.neo.ascent.AscentPoolPresets.save(p)
                guardadas = leerGuardadas()
            } },
            onAlAzar = {
                val antes = if (tipoPozo == 2) varias.singleOrNull() else null
                AscentBridge.expansionAlAzar(commander, antes) { codigo ->
                    if (codigo != null) {
                        tipoPozo = 2
                        varias = listOf(codigo)
                        avisarPozo()
                    }
                }
            },
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(Neo.Mesa)) {
        val dosColumnas = maxWidth >= ANCHO_DOS_COLUMNAS
        // Se guarda aqui: dentro del `Column` de abajo el receptor ya es
        // `ColumnScope` y `maxHeight` deja de resolverse.
        val altoDisponible = maxHeight

        ParticleField(Modifier.fillMaxSize(), cuantas = 22, intensidad = 0.7f)

        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = tr("Nueva run"),
                subtitulo = tr("Tres actos. Si pierdes, se pierde todo menos lo que ya te has ganado."),
                onVolver = onVolver,
            ) {
                // Con un pozo con el que no se puede jugar, no se empieza: el
                // motivo sale debajo de las expansiones.
                BotonGrande(
                    // Ya jugado (decision 239): lo mismo, dicho como es.
                    if (fuente != 0 && semilla?.jugado != null) tr("Jugar otra vez") else tr("Empezar"),
                    habilitado = if (fuente == 0) problemaPozo == null && (!conTema || temaPuesto != null)
                        else semilla != null && problemaSemilla == null,
                ) {
                    if (hayRunAMedias) confirmar = true
                    else if (fuente == 0) onEmpezar(commander, ascension, elegido, mascara, companero)
                    else semilla?.let { onEmpezarConCodigo(it.codigo, propio, mascara, elegido, companero) }
                }
            }

            if (fuente != 0) {
                // Con semilla, solo ella: el modo, las cartas, los colores y la
                // Ascension los pone el codigo.  Dos sitios que dijeran cosas
                // distintas serian un control que no hace lo que parece.
                val conComandantes = propio && semilla?.commander == true
                val ladoSemilla: @Composable () -> Unit = {
                    queJugar()
                    ResumenDeSemilla(fuente, semilla, problemaSemilla, efectosDeAscension, propio)
                    // Con draft no hay mazo que elegir: los sobres son los del codigo.
                    if (fuente == 2 && semilla != null && semilla?.draft != true) {
                        MazoDeLaSemilla(mazoPropio) { suyo ->
                            mazoPropio = suyo
                            elegido = -1
                            // Los comandantes, del pozo del CODIGO: el de la
                            // pantalla puede ser otro.
                            if (suyo && semilla?.commander == true) onPozo(semilla?.pozoSpec.orEmpty())
                        }
                        if (propio && semilla?.commander == false) ColoresDelMazo(colores) { colores = it }
                        if (propio && semilla?.commander == true) filaCompanero()
                    }
                }
                if (!conComandantes) {
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) { ladoSemilla() }
                } else if (dosColumnas) {
                    Row(Modifier.weight(1f).fillMaxWidth()) {
                        Column(
                            Modifier
                                .width(360.dp)
                                .fillMaxHeight()
                                .verticalScroll(rememberScrollState())
                                .padding(start = 20.dp, end = 12.dp, bottom = 20.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) { ladoSemilla() }
                        Column(Modifier.weight(1f).fillMaxHeight()) {
                            Comandantes(
                                commander = true, comandantes = comandantes, busqueda = busqueda,
                                elegido = elegido, estrecho = false, onBuscar = onBuscar,
                                onElegir = { elegido = it },
                                bajoElElegido = { if (propio && semilla?.commander == true) companeroArriba() },
                                fuente = fuenteComandantes,
                            )
                        }
                    }
                } else {
                    AjustesOComandante(Modifier.weight(1f).fillMaxWidth(), altoDisponible * 0.52f,
                        ajustes = { ladoSemilla() }) {
                            Comandantes(
                                commander = true, comandantes = comandantes, busqueda = busqueda,
                                elegido = elegido, estrecho = true, onBuscar = onBuscar,
                                onElegir = { elegido = it },
                                bajoElElegido = { if (propio && semilla?.commander == true) companeroArriba() },
                                fuente = fuenteComandantes,
                            )
                    }
                }
            } else if (dosColumnas) {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        Modifier
                            .width(360.dp)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 20.dp, end = 12.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        queJugar()
                        Ajustes(
                            commander = commander,
                            colores = colores,
                            onColores = { colores = it },
                            salida = salida,
                            onSalida = onSalida,
                            tema = filaTema,
                            ascension = ascension,
                            onAscension = {
                                ascension = it
                                runCatching { forge.neo.NeoSettings.setInt(forge.neo.NeoSettings.ASCENT_LAST_ASCENSION, it) }
                            },
                            maxAscension = maxAscension,
                            topeAscension = topeAscension,
                            victorias = victorias,
                            hitos = hitos,
                            efectos = efectosDeAscension,
                        )
                        seccionPozo()
                        if (commander) {
                            filaCompanero()
                            filaCopias()
                        }
                        filaEscudos()
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        Comandantes(
                            commander = commander,
                            comandantes = comandantes,
                            busqueda = busqueda,
                            elegido = elegido,
                            estrecho = false,
                            onBuscar = onBuscar,
                            onElegir = { elegido = it },
                            bajoElElegido = companeroArriba,
                            fuente = fuenteComandantes,
                            favoritos = favoritos,
                            soloFavoritos = soloFavoritos,
                            cuantosFavoritos = cuantosFavoritos,
                            onFavorito = onFavorito,
                            onSoloFavoritos = onSoloFavoritos,
                            montados = montados,
                            identidad = identidad,
                            precon = pestanyaPrecon,
                        )
                    }
                }
            } else {
                // Apilado: los ajustes arriba y los comandantes debajo, cada uno
                // con su altura.  Un solo scroll - anidar la rejilla dentro de
                // una columna que ya se desplaza es justo el "scroll anidado
                // incomodo" que hay que evitar.  En Commander, PESTANYAS (ver
                // AjustesOComandante).
                AjustesOComandante(Modifier.weight(1f).fillMaxWidth(), altoDisponible * 0.52f,
                    pestanyas = commander, ajustes = {
                        queJugar()
                        Ajustes(
                            commander = commander,
                            colores = colores,
                            onColores = { colores = it },
                            salida = salida,
                            onSalida = onSalida,
                            tema = filaTema,
                            ascension = ascension,
                            onAscension = {
                                ascension = it
                                runCatching { forge.neo.NeoSettings.setInt(forge.neo.NeoSettings.ASCENT_LAST_ASCENSION, it) }
                            },
                            maxAscension = maxAscension,
                            topeAscension = topeAscension,
                            victorias = victorias,
                            hitos = hitos,
                            efectos = efectosDeAscension,
                        )
                        seccionPozo()
                        if (commander) {
                            filaCompanero()
                            filaCopias()
                        }
                        filaEscudos()
                    }) {
                        Comandantes(
                            commander = commander,
                            comandantes = comandantes,
                            busqueda = busqueda,
                            elegido = elegido,
                            estrecho = true,
                            onBuscar = onBuscar,
                            onElegir = { elegido = it },
                            bajoElElegido = companeroArriba,
                            fuente = fuenteComandantes,
                            favoritos = favoritos,
                            soloFavoritos = soloFavoritos,
                            cuantosFavoritos = cuantosFavoritos,
                            onFavorito = onFavorito,
                            onSoloFavoritos = onSoloFavoritos,
                            montados = montados,
                            identidad = identidad,
                            precon = pestanyaPrecon,
                        )
                }
            }
        }

        eligiendoExpansion?.let { hueco ->
            // Lo marcado va a un borrador y pasa al pozo AL CERRAR, si ha
            // cambiado: los temas y los comandantes se recalculan con cada pozo
            // y seria una vez por toque (decision 800).
            var borrador by remember { mutableStateOf(varias) }
            ElegirExpansion(
                expansiones = if (hueco == "una") todasConUn else expansiones,
                onElegir = { codigo ->
                    when (hueco) {
                        "desde" -> desde = codigo
                        else -> hasta = codigo
                    }
                    eligiendoExpansion = null
                    avisarPozo()
                },
                marcadas = if (hueco == "una") borrador else null,
                onMarcar = { borrador = it },
                onCerrar = {
                    eligiendoExpansion = null
                    if (hueco == "una" && borrador != varias) {
                        varias = borrador
                        avisarPozo()
                    }
                },
            )
        }

        if (eligiendoTema) {
            ElegirTema(temas.orEmpty(), tema, onElegir = {
                ponerTema(it)
                eligiendoTema = false
            }, onCerrar = { eligiendoTema = false })
        }

        if (eligiendoCompanero) {
            var buscarCompanero by remember { mutableStateOf("") }
            val q = buscarCompanero.trim().lowercase()
            Box(
                Modifier
                    .fillMaxSize()
                    .background(Neo.Mesa)
                    .padding(top = 12.dp),
            ) {
                Column(Modifier.fillMaxSize()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        BotonPlano(tr("< Volver")) { eligiendoCompanero = false }
                    }
                    SelectorDeComandante(
                        comandantes = if (q.isEmpty()) companeros
                            else companeros.filter { it.second.nombre.lowercase().contains(q) },
                        busqueda = buscarCompanero,
                        elegido = companero,
                        estrecho = !dosColumnas,
                        onBuscar = { buscarCompanero = it },
                        onElegir = {
                            companero = it
                            eligiendoCompanero = false
                        },
                        titulo = tr("Su compañero o trasfondo"),
                        conAlAzar = false,
                    )
                }
            }
        }

        if (confirmar) {
            Confirmacion(
                titulo = tr("Tienes una run a medias"),
                detalle = tr("Empezar una nueva la borra: su mazo, sus reliquias y su progreso. No hay vuelta atr\u00e1s."),
                aceptar = tr("Empezar de todas formas"),
                onAceptar = {
                    confirmar = false
                    if (fuente == 0) onEmpezar(commander, ascension, elegido, mascara, companero)
                    else semilla?.let { onEmpezarConCodigo(it.codigo, propio, mascara, elegido, companero) }
                },
                onCancelar = { confirmar = false },
            )
        }
    }
}

/**
 * QUE VAS A JUGAR (decision 237, espejo de `AscentSetupScreen.modeRow` del
 * escritorio): **Estandar · Commander · Retos**.  En Retos, las runs que son
 * las mismas para todos: el reto de hoy (una nueva cada dia), el de la semana
 * y la de un codigo pegado.  Las dos primeras salen de la fecha: sin internet
 * y a un toque de empezar.  Antes era una fila "Semilla" encima de todo.
 */
@Composable
private fun QueJugar(
    commander: Boolean,
    fuente: Int,
    onModo: (commander: Boolean) -> Unit,
    onRetos: () -> Unit,
    onFuente: (Int) -> Unit,
    codigo: String,
    onCodigo: (String) -> Unit,
    semilla: AscentBridge.SemillaBrief?,
    ahora: java.time.Instant,
) {
    val retos = fuente != 0
    Column {
        Text(tr("Qu\u00e9 vas a jugar"), style = MaterialTheme.typography.titleSmall, color = Neo.Texto)
        Spacer(Modifier.height(8.dp))
        Opciones(
            listOf(tr("Est\u00e1ndar"), tr("Commander"), tr("Retos")),
            if (retos) 2 else if (commander) 1 else 0,
        ) {
            when (it) {
                0 -> onModo(false)
                1 -> onModo(true)
                else -> onRetos()
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            when {
                retos -> tr("La misma run para todos: el reto de hoy, el de la semana o el c\u00f3digo que te pase otro.")
                commander -> tr("Comandante de ancla, 60 cartas y 40 vidas. Todo lo de cartas va por dos: los premios dan 2 de 6 y quitar quita dos.")
                else -> tr("30 cartas y 20 vidas. Uno o dos colores, y ni una rara: el mazo de salida es flojo a prop\u00f3sito.")
            },
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 11.sp),
        )
        if (retos) {
            // Los retos no suben la Ascension (decision 240), en su propia linea:
            // quien gane uno y no vea subir nada tiene que saber por que.
            Spacer(Modifier.height(4.dp))
            Text(
                tr("Los retos no desbloquean niveles de Ascensión: esos solo se ganan con tus runs al azar."),
                color = Neo.Aviso,
                style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold),
            )
            Spacer(Modifier.height(12.dp))
            // Hoy, la semana, un codigo: las fuentes 3, 1 y 2.
            Opciones(
                listOf(tr("Reto de hoy"), tr("Reto de la semana"), tr("Con un c\u00f3digo")),
                when (fuente) { 3 -> 0; 1 -> 1; else -> 2 },
            ) { onFuente(listOf(3, 1, 2)[it]) }
            Spacer(Modifier.height(6.dp))
            // El tema de la semana, en grande (decision 241).
            val mundos = semilla?.mundos.orEmpty()
            if (fuente == 1 && mundos.size >= 2) {
                Text(
                    tr("Esta semana: {0} y {1}", mundos[0], mundos[1]),
                    color = Neo.Texto,
                    style = MaterialTheme.typography.titleSmall,
                )
                Spacer(Modifier.height(4.dp))
            }
            if (fuente == 2) {
                CampoDeCodigo(codigo, onCambio = onCodigo)
                Spacer(Modifier.height(6.dp))
            }
            Text(
                when (fuente) {
                    3 -> tr("Uno nuevo cada d\u00eda y el mismo para todo el que lo juegue, est\u00e9 donde est\u00e9: sale de la fecha, sin internet. Sin Ascensi\u00f3n, para que pueda cualquiera.")
                    1 -> tr("Semana {0} de {1}. Cada semana, dos mundos de Magic distintos (solo sus cartas) y m\u00e1s dif\u00edcil: Ascensi\u00f3n {2}, la tengas desbloqueada o no. Tienes toda la semana.",
                        semilla?.semana ?: 0, semilla?.anyo ?: 0, forge.neo.ascent.AscentSeed.WEEKLY_ASCENSION)
                    else -> tr("Pega el c\u00f3digo de otra run y jugar\u00e1s la misma: el mismo mapa, los mismos rivales y los mismos premios.")
                },
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
            )
            if (fuente != 2) {
                Spacer(Modifier.height(4.dp))
                Text(cuentaAtras(fuente == 3, ahora), color = Neo.Texto, style = TextStyle(fontSize = 12.sp))
                // Si ya lo has jugado, y como te fue (decision 239).  Solo el de
                // AHORA: el de ayer se borra al leerlo, y el nuevo no sale hecho.
                semilla?.jugado?.let { r ->
                    Spacer(Modifier.height(4.dp))
                    Text(textoDeJugado(r), color = Neo.Valido, style = TextStyle(fontSize = 12.sp))
                }
                // La racha, con su llama (decision 242).
                semilla?.racha?.let { st ->
                    if (st.current > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "\uD83D\uDD25 " + textoDeRacha(st.current, semanal = fuente == 1),
                            color = Neo.Aviso,
                            style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold),
                        )
                        if (!st.doneNow) {
                            Text(
                                if (fuente == 1) tr("Supera el de esta semana para no perderla.")
                                else tr("Supera el de hoy para no perderla."),
                                color = Neo.TextoSuave,
                                style = TextStyle(fontSize = 11.sp),
                            )
                        }
                    }
                    if (st.best > st.current) {
                        Text(tr("Tu mejor racha: {0}", st.best), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
                    }
                }
            }
        }
    }
}

/** "Racha: 5 dias seguidos" (o semanas).  Lo usa tambien el resumen del final. */
internal fun textoDeRacha(n: Int, semanal: Boolean): String = when {
    semanal && n == 1 -> tr("Racha: 1 semana")
    semanal -> tr("Racha: {0} semanas seguidas", n)
    n == 1 -> tr("Racha: 1 d\u00eda")
    else -> tr("Racha: {0} d\u00edas seguidos", n)
}

/** "Ya lo has superado" o "tu mejor intento: acto 2, 7 nodos". */
private fun textoDeJugado(r: forge.neo.ascent.AscentChallenges.Result): String = when {
    r.won && r.endless > 0 -> tr("\u2713 Ya lo has superado, y llegaste al nivel \u221e{0} del modo infinito.", r.endless)
    r.won -> tr("\u2713 Ya lo has superado.")
    else -> tr("\u2713 Ya lo has jugado. Tu mejor intento: acto {0}, {1} nodos superados.", r.act, r.cleared)
}

/** "Nuevo reto en 14 h 3 min, a las 02:00." - la hora, en la del movil. */
private fun cuentaAtras(diario: Boolean, ahora: java.time.Instant): String {
    val siguiente = if (diario) forge.neo.ascent.AscentSeed.nextDaily(ahora)
        else forge.neo.ascent.AscentSeed.nextWeekly(ahora)
    val f = forge.neo.ascent.AscentSeed.timeLeft(ahora, siguiente)
    val tramo = when {
        f[0] > 0 -> tr("{0} d {1} h", f[0], f[1])
        f[1] > 0 -> tr("{0} h {1} min", f[1], f[2])
        else -> tr("{0} min", f[2])
    }
    if (!diario) return tr("Nuevo reto en {0}.", tramo)
    val a = siguiente.atZone(java.time.ZoneId.systemDefault()).toLocalTime()
        .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))
    return tr("Nuevo reto en {0}, a las {1}.", tramo, a)
}

/** Con que se va a jugar segun la semilla, en vez de los controles. */
@Composable
private fun ResumenDeSemilla(
    fuente: Int,
    semilla: AscentBridge.SemillaBrief?,
    problema: String?,
    efectos: List<String>,
    /** Con mi mazo: lo del codigo no se dice (se elige debajo). */
    propio: Boolean = false,
) {
    if (semilla == null) {
        if (problema != null && fuente == 2) {
            Text(problema, color = Neo.Peligro, style = TextStyle(fontSize = 12.sp))
        }
        return
    }
    Panel {
        Text(tr("Con esta semilla jugar\u00e1s"), style = MaterialTheme.typography.titleSmall, color = Neo.Texto)
        Spacer(Modifier.height(6.dp))
        val linea = @Composable { t: String -> Text(t, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp)) }
        linea(tr("{0} \u00b7 Ascensi\u00f3n: {1}",
            if (semilla.commander) tr("Commander") else tr("Est\u00e1ndar"),
            if (semilla.ascension == 0) tr("Ninguna") else "" + semilla.ascension))
        if (semilla.mesas) linea(forge.neo.NeoText.get("ascent.seed.sum.melee"))
        if (semilla.copias) linea(forge.neo.NeoText.get("ascent.seed.sum.copies", forge.neo.ascent.AscentRewards.COPIES))
        if (semilla.escudos) linea(forge.neo.NeoText.get("ascent.seed.sum.wards"))
        if (propio) {
            // El mazo lo eliges debajo.
        } else if (semilla.commander) {
            linea(if (!semilla.conComandante) tr("Comandante: lo decide la semilla")
                else semilla.comandante?.let { tr("Elegido: {0}", it) }
                    ?: tr("El comandante de este c\u00f3digo no est\u00e1 entre tus cartas (\u00bfotra versi\u00f3n?)."))
        } else if (semilla.draft) {
            linea(forge.neo.NeoText.get("ascent.seed.sum.draft"))
        } else {
            semilla.tema?.let { linea(forge.neo.NeoText.get("ascent.seed.sum.theme", it)) }
            linea(if (semilla.colores == 0) tr("Colores: los decide la semilla")
                else tr("Colores: {0}", letrasDeColor(semilla.colores)))
        }
        linea(when (semilla.tipoPozo) {
            1 -> tr("Cartas: de {0} a {1}", semilla.pozoNombres.getOrElse(0) { "" }, semilla.pozoNombres.getOrElse(1) { "" })
            2 -> tr("Cartas: {0}",
                forge.neo.ascent.AscentPoolPresets.some(semilla.pozoNombres, ", ", 12))
            else -> tr("Cartas: todas las expansiones")
        })
        if (fuente == 1 || fuente == 3) {
            // El de los retos tambien a la vista: para comprobar entre amigos
            // que es el mismo, y para pegarlo con el resultado en Discord.
            Spacer(Modifier.height(6.dp))
            BotonCodigo(semilla.codigo)
        }
        if (problema != null) {
            Spacer(Modifier.height(6.dp))
            Text(problema, color = Neo.Peligro, style = TextStyle(fontSize = 12.sp))
        } else if (semilla.ascension > 0) {
            Spacer(Modifier.height(6.dp))
            efectos.take(semilla.ascension).forEachIndexed { i, texto ->
                Text("" + (i + 1) + ". " + texto, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
            }
        }
    }
}

/** "WB", en el orden de siempre. */
private fun letrasDeColor(mascara: Int): String {
    val letras = listOf(
        forge.card.MagicColor.WHITE.toInt() to "W", forge.card.MagicColor.BLUE.toInt() to "U",
        forge.card.MagicColor.BLACK.toInt() to "B", forge.card.MagicColor.RED.toInt() to "R",
        forge.card.MagicColor.GREEN.toInt() to "G",
    )
    return letras.filter { (mascara and it.first) != 0 }.joinToString("") { it.second }
}

/**
 * EL MAZO DE SALIDA CON UN CODIGO: el del codigo (todos en igualdad) o el mio
 * (el mismo mapa, rivales y jefes, con tu mazo).  Espejo de
 * `AscentSetupScreen.deckChoice` del escritorio.
 */
@Composable
private fun MazoDeLaSemilla(propio: Boolean, onPropio: (Boolean) -> Unit) {
    Column {
        Text(tr("Mazo de salida"), style = MaterialTheme.typography.titleSmall, color = Neo.Texto)
        Spacer(Modifier.height(8.dp))
        Opciones(listOf(tr("El del c\u00f3digo"), tr("Elegir el m\u00edo")), if (propio) 1 else 0) { onPropio(it == 1) }
        Spacer(Modifier.height(6.dp))
        Text(
            if (propio) tr("El mismo mapa, los mismos rivales y los mismos jefes, con tu mazo. Si no eliges nada, lo decide la semilla.")
            else tr("El mismo con el que empez\u00f3 quien te pas\u00f3 el c\u00f3digo: todos en igualdad de condiciones."),
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 11.sp),
        )
    }
}

/** Por que no se puede empezar con esa semilla, o null. */
private fun problemaDe(s: AscentBridge.SemillaBrief, propio: Boolean = false, semanal: Boolean = false): String? = when {
    // Con otra version no se deja empezar (decision 236): cambian las cartas.
    !s.mismaVersion -> tr("Este c\u00f3digo es de Neo Forge {0} y t\u00fa tienes la {1}. Con otra versi\u00f3n cambian las cartas y no ser\u00eda la misma run, as\u00ed que no se puede empezar: pide un c\u00f3digo de tu versi\u00f3n o actualiza.", s.version, forge.neo.NeoVersion.neoVersion())
    // El de la semana va a su Ascension la tengas o no (decision 241): los
    // retos no desbloquean nada, asi que tampoco piden nada.
    !semanal && s.ascension > s.maxAscension -> if (s.maxAscension == 0)
        tr("Esta semilla es de Ascensi\u00f3n {0} y a\u00fan no has desbloqueado ninguna.", s.ascension)
        else tr("Esta semilla es de Ascensi\u00f3n {0} y t\u00fa tienes desbloqueada hasta la {1}.", s.ascension, s.maxAscension)
    s.problemaPozo != null -> s.problemaPozo
    !propio && s.conComandante && s.comandante == null ->
        tr("El comandante de este c\u00f3digo no est\u00e1 entre tus cartas (\u00bfotra versi\u00f3n?).")
    !propio && s.temaRoto -> forge.neo.NeoText.get("ascent.seed.err.theme")
    else -> null
}

/** Los errores de leer un codigo (las claves de `AscentSeed.parse`). */
private fun textoDeErrorDeSemilla(clave: String?): String? = when (clave) {
    null -> null
    "ascent.seed.err.empty" -> tr("Pega un c\u00f3digo.")
    "ascent.seed.err.noSeed" -> tr("A ese c\u00f3digo le falta la semilla (las ocho letras del final).")
    else -> tr("Ese c\u00f3digo no se entiende. C\u00f3pialo entero, tal como sale en el mapa.")
}

/**
 * LOS COLORES DEL MAZO DE ESTANDAR.  Decision 123, espejo del escritorio
 * (el plan de Ascenso 6.3b).
 *
 * En Commander los colores los manda el comandante.  En Estandar los sorteaba
 * el juego, o sea que **la decision mas grande de la run - con que vas a jugar
 * cuarenta minutos - se tomaba sola**.
 *
 * Las mismas dos decisiones que el PC, y por lo mismo:
 *
 * - **Hasta dos.**  El mazo de salida son 30 cartas con doce tierras: a tres
 *   colores la mitad de las manos no se lanzan.  Marcar una TERCERA suelta la
 *   mas antigua en vez de no hacer nada: un boton que no reacciona parece
 *   roto; uno que reacciona ensenya la regla sin un cartel de error.
 * - **Sin boton "Al azar" aparte.**  Serian dos controles para una decision,
 *   con un estado imposible (pulsado Y dos marcadas?).  Lo que quita la duda
 *   de "no marque nada, se me olvido?" es la linea de debajo, que dice
 *   **siempre** que va a pasar.  Empezar una run no se deshace.
 */
@Composable
internal fun ColoresDelMazo(
    colores: List<Int>,
    /** Ascenso, dos; la Quest, hasta cinco (decision 344: alli no hay mazos de 30). */
    maximo: Int = 2,
    onColores: (List<Int>) -> Unit,
) {
    Text(tr("Tus colores"), style = MaterialTheme.typography.titleSmall, color = Neo.Texto)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WUBRG.forEach { c ->
            val marcado = c in colores
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .border(
                        if (marcado) 3.dp else 1.dp,
                        if (marcado) Neo.Aviso else Neo.Borde,
                        CircleShape,
                    )
                    .clickable {
                        onColores(
                            when {
                                marcado -> colores - c
                                colores.size >= maximo -> colores.drop(1) + c
                                else -> colores + c
                            }
                        )
                    }
                    .graphicsLayer { alpha = if (marcado || colores.isEmpty()) 1f else 0.45f },
                contentAlignment = Alignment.Center,
            ) {
                PastillaSuelta(c, tamano = 36.dp)
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Text(
        when (colores.size) {
            0 -> tr("Al azar: saldr\u00e1n uno o dos colores.")
            1 -> tr("Un solo color: {0}.", tr(NOMBRE_DE_COLOR.getValue(colores[0])))
            // En el orden WUBRG y no en el de marcado: "blanco y negro" se lee
            // igual lo marques como lo marques.
            2 -> WUBRG.filter { it in colores }.map { tr(NOMBRE_DE_COLOR.getValue(it)) }
                .let { tr("Dos colores: {0} y {1}.", it[0], it[1]) }
            // Tres o mas: solo la Quest (decision 344).
            else -> WUBRG.filter { it in colores }.map { tr(NOMBRE_DE_COLOR.getValue(it)) }
                .let { tr("{0} colores: {1}.", it.size, it.joinToString(", ")) }
        },
        color = if (colores.isEmpty()) Neo.TextoSuave else Neo.Valido,
        style = TextStyle(fontSize = 11.sp),
    )
}

/** Las mascaras de `MagicColor`, en el orden de siempre. */
private val WUBRG = listOf(1, 2, 4, 8, 16)

private val NOMBRE_DE_COLOR = mapOf(
    1 to marca("blanco"), 2 to marca("azul"), 4 to marca("negro"), 8 to marca("rojo"), 16 to marca("verde"),
)

/** Por debajo de esto la pantalla se apila.  Un movil en horizontal esta debajo. */
private val ANCHO_DOS_COLUMNAS = 820.dp

@Composable
private fun Ajustes(
    commander: Boolean,
    colores: List<Int>,
    onColores: (List<Int>) -> Unit,
    ascension: Int,
    onAscension: (Int) -> Unit,
    maxAscension: Int,
    topeAscension: Int,
    victorias: Int,
    hitos: List<String>,
    efectos: List<String>,
    salida: Salida = Salida.GENERADO,
    onSalida: (Salida) -> Unit = {},
    /** El tema elegido y el boton de elegirlo (decision 798). */
    tema: @Composable () -> Unit = {},
) {
    // El modo (Estandar o Commander) y lo que es se eligen arriba, en
    // [QueJugar] (decision 237).  Aqui, lo que depende de el.
    Column {
        if (commander) {
            // El generador nuevo (decision 123) no tiene control: se dice que
            // esta, porque es lo que cambia elegir bien el comandante.
            Text(
                tr("El mazo de salida se construye alrededor de tu comandante, con las cartas que la gente juega con \u00e9l. Si no se conoce, sale uno de su color."),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
            )
        } else {
            // Primero COMO se monta el mazo; los colores solo si lo genera el juego.
            FilaDeSalida(salida, onSalida)
            if (salida == Salida.TEMA) {
                Spacer(Modifier.height(10.dp))
                tema()
            }
            if (salida != Salida.DRAFT) {
                Spacer(Modifier.height(10.dp))
                ColoresDelMazo(colores, onColores = onColores)
            }
        }
    }

    Column {
        Text(
            tr("Ascensi\u00f3n {0}", ascension),
            style = MaterialTheme.typography.titleSmall,
            color = Neo.Texto,
        )
        Text(
            if (maxAscension <= 0) {
                tr("Se desbloquean completando runs. Llevas {0}.", victorias)
            } else {
                tr("Desbloqueada hasta la {0} de {1}.", maxAscension, topeAscension) + "  " +
                    tr("{0} runs completadas.", victorias)
            },
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 11.sp),
        )
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BotonPlano("-", habilitado = ascension > 0) { onAscension(ascension - 1) }
            Box(Modifier.width(56.dp), contentAlignment = Alignment.Center) {
                Text(
                    "" + ascension,
                    color = if (ascension == 0) Neo.TextoSuave else Neo.Peligro,
                    style = TextStyle(fontSize = 22.sp, fontFamily = FontFamily.Monospace),
                )
            }
            BotonPlano("+", habilitado = ascension < maxAscension) { onAscension(ascension + 1) }
            if (maxAscension > 0 && ascension < maxAscension) {
                Spacer(Modifier.width(6.dp))
                BotonPlano(tr("Al m\u00e1ximo")) { onAscension(maxAscension) }
            }
        }
        if (ascension > 0) {
            Spacer(Modifier.height(8.dp))
            Panel(borde = Neo.Aviso.copy(alpha = 0.4f)) {
                Text(
                    tr("Todo esto estar\u00e1 activo"),
                    style = MaterialTheme.typography.titleSmall,
                    color = Neo.Aviso,
                )
                Spacer(Modifier.height(6.dp))
                // Se listan TODOS los que estaran activos y no solo el ultimo,
                // porque es lo que se va a jugar: los niveles se acumulan, y
                // elegir el 5 sin decir los cinco es una run que sale peor sin
                // que puedas saber por que (principio 6).
                efectos.take(ascension).forEachIndexed { i, texto ->
                    Row {
                        Text(
                            "" + (i + 1) + ".",
                            color = Neo.Aviso,
                            style = TextStyle(
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            ),
                            modifier = Modifier.width(22.dp),
                        )
                        Text(texto, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
                    }
                    Spacer(Modifier.height(4.dp))
                }
                if (efectos.isEmpty()) {
                    Text(
                        tr("Cada nivel endurece una regla, y se acumulan."),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 11.sp),
                    )
                }
            }
        }
    }

    if (hitos.isNotEmpty()) {
        Panel(borde = Neo.Valido.copy(alpha = 0.4f)) {
            Text(
                tr("Hitos conseguidos"),
                style = MaterialTheme.typography.titleSmall,
                color = Neo.Valido,
            )
            Spacer(Modifier.height(4.dp))
            hitos.forEach {
                Text(it, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
            }
            Spacer(Modifier.height(4.dp))
            Text(
                tr("Abren eventos que a partir de ahora pueden salir en tus runs."),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 10.sp),
            )
        }
    }
}

/**
 * LOS AJUSTES DE LA RUN Y EL COMANDANTE, en una pantalla estrecha (decision 683,
 * Discord, 15-11-2026: *"it is a pain to choose a commander because the
 * space/portrait is tiny"*).  Apilados, los ajustes se quedaban hasta la mitad
 * del alto y la cabecera del selector (titulo, buscador, botones, colores) se
 * comia el resto: en un movil en vertical la rejilla de comandantes no tenia
 * ni una fila.  Con [pestanyas], dos pestanyas a todo el alto, como la Quest
 * nueva (decision 281); sin ellas (Estandar: abajo solo va la explicacion de
 * la run), apilados como siempre.
 */
@Composable
private fun AjustesOComandante(
    modifier: Modifier,
    altoAjustes: androidx.compose.ui.unit.Dp,
    pestanyas: Boolean = true,
    ajustes: @Composable () -> Unit,
    comandante: @Composable () -> Unit,
) {
    if (pestanyas) {
        var cual by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(0) }
        Column(modifier) {
            Opciones(
                listOf(tr("Ajustes"), tr("Tu comandante")),
                cual,
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) { cual = it }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (cual == 0) {
                    Column(
                        Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) { ajustes() }
                } else {
                    comandante()
                }
            }
        }
    } else {
        Column(modifier) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = altoAjustes)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) { ajustes() }
            Spacer(Modifier.height(10.dp))
            Box(Modifier.weight(1f).fillMaxWidth()) { comandante() }
        }
    }
}

@Composable
private fun Comandantes(
    commander: Boolean,
    comandantes: List<Pair<Int, CardBrief>>,
    busqueda: String,
    elegido: Int,
    estrecho: Boolean,
    onBuscar: (String) -> Unit,
    onElegir: (Int) -> Unit,
    favoritos: Set<String>? = null,
    soloFavoritos: Boolean = false,
    cuantosFavoritos: Int = 0,
    onFavorito: (String) -> Unit = {},
    onSoloFavoritos: () -> Unit = {},
    montados: FiltroMontados? = null,
    identidad: FiltroIdentidad? = null,
    fuente: FuenteDeComandantes? = null,
    bajoElElegido: @Composable () -> Unit = {},
    /** «Elegir comandante · Preconstruido» (decision 743); null = sin pestanyas (con un codigo). */
    precon: PestanyaPrecon? = null,
) {
    if (commander && precon != null) {
        Column(Modifier.fillMaxSize()) {
            Opciones(
                listOf(tr("Elegir comandante"), tr("Preconstruido")),
                if (precon.activa) 1 else 0,
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
            ) { precon.onActiva(it == 1) }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (precon.activa) {
                    Preconstruidos(precon)
                } else {
                    Comandantes(
                        commander = true, comandantes = comandantes, busqueda = busqueda, elegido = elegido,
                        estrecho = estrecho, onBuscar = onBuscar, onElegir = onElegir, favoritos = favoritos,
                        soloFavoritos = soloFavoritos, cuantosFavoritos = cuantosFavoritos, onFavorito = onFavorito,
                        onSoloFavoritos = onSoloFavoritos, montados = montados, identidad = identidad,
                        fuente = fuente, bajoElElegido = bajoElElegido,
                    )
                }
            }
        }
        return
    }
    if (!commander) {
        // ⚠️ AQUI HABIA UN HUECO VACIO con una frase en gris en medio.
        //
        // En Estandar no hay comandante que elegir, asi que media pantalla se
        // quedaba en negro con un renglon flotando - que es justo el aspecto de
        // "pantalla sin terminar".  Y es el sitio donde mejor cabe lo unico que
        // nadie te ha contado todavia: **que es una run**.  Quien entra por
        // primera vez decide aqui si le apetece empezar.
        ComoFuncionaUnaRun()
        return
    }
    SelectorDeComandante(
        comandantes = comandantes,
        busqueda = busqueda,
        elegido = elegido,
        estrecho = estrecho,
        onBuscar = onBuscar,
        onElegir = onElegir,
        favoritos = favoritos,
        soloFavoritos = soloFavoritos,
        cuantosFavoritos = cuantosFavoritos,
        onFavorito = onFavorito,
        onSoloFavoritos = onSoloFavoritos,
        montados = montados,
        identidad = identidad,
        fuente = fuente,
        bajoElElegido = bajoElElegido,
    )
}

/** La pestanya de los preconstruidos (decision 743): su estado vive en la pantalla. */
class PestanyaPrecon(
    val activa: Boolean,
    val precons: List<forge.neo.android.engine.QuestBridge.MazoBrief>,
    /** El nombre del elegido; null = uno al azar. */
    val elegido: String?,
    val onActiva: (Boolean) -> Unit,
    val onElegir: (String?) -> Unit,
)

/**
 * EMPEZAR CON UN PRECONSTRUIDO (decision 743, espejo de la pestanya del
 * escritorio): los de Commander de Forge, buscar, uno al azar, y la rejilla.
 * Se empieza con sus 100 cartas; lo demas de la run es lo de siempre.
 */
@Composable
private fun Preconstruidos(p: PestanyaPrecon) {
    var busqueda by remember { mutableStateOf("") }
    val visibles = remember(p.precons, busqueda) {
        if (busqueda.isBlank()) p.precons
        else p.precons.filter { m ->
            val cara = m.cara?.nombre
            m.nombre.contains(busqueda, ignoreCase = true) ||
                cara?.contains(busqueda, ignoreCase = true) == true ||
                (cara != null && runCatching { forge.util.CardTranslation.getTranslatedName(cara) }
                    .getOrNull()?.contains(busqueda, ignoreCase = true) == true)
        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CampoDeTexto(busqueda, Modifier.weight(1f), tr("Buscar por mazo o comandante")) { busqueda = it }
            Spacer(Modifier.width(8.dp))
            BotonPlano(tr("Uno al azar")) { p.onElegir(null) }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            if (p.elegido == null) tr("Elegido: un preconstruido al azar") else tr("Elegido: {0}", p.elegido),
            color = Neo.Valido,
            style = TextStyle(fontSize = 12.sp),
        )
        Text(
            tr("Empiezas con sus 100 cartas tal cual, no con el mazo flojo de siempre. Premios, tienda y rivales son los de cualquier run, y los rivales se ajustan a lo fuerte que sea tu mazo."),
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 11.sp),
        )
        Spacer(Modifier.height(8.dp))
        if (p.precons.isEmpty()) {
            Vacio(tr("Leyendo los preconstruidos del motor..."))
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 120.dp),
                contentPadding = PaddingValues(bottom = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(visibles.size) { i ->
                    val m = visibles[i]
                    val suyo = m.nombre == p.elegido
                    CartaTocable(
                        carta = m.cara ?: CardBrief(nombre = m.nombre),
                        rotulo = m.nombre,
                        detalle = tr("{0} cartas", m.cartas),
                        resaltada = suyo,
                        // Otro toque sobre el elegido lo suelta: vuelve a «uno al azar».
                        onTocar = { p.onElegir(if (suyo) null else m.nombre) },
                    )
                }
            }
        }
    }
}

/**
 * «CON MAZO MONTADO» (decision 598): solo los comandantes que la matriz de
 * mazos reales de Forge conoce, que son los que salen con un mazo de salida
 * hecho para ellos; los demas, solo de sus colores.  [conocidos] son indices
 * de la lista de comandantes (`AscentBridge.montados`).
 */
class FiltroMontados(
    val activo: Boolean,
    val conocidos: Set<Int>,
    val onPulsar: () -> Unit,
)

/**
 * EL FILTRO DE COLOR, COMO ARENA (decision 668; Discord, 12-11-2026: «any easy
 * way to search for mono color commanders?»).  Marcar verde da todos los que
 * llevan verde, primero los monoverdes y luego los que anyaden colores: un
 * filtro de verde no esconde un verde-blanco (Ana).  [mascara] es la de `MagicColor`, 0 = incoloros,
 * -1 = todas; [onPulsar] recibe el color tocado (0 = incoloro) y lo combina
 * `CommanderSearch.toggleIdentity`, del jar: lo mismo que el escritorio.
 */
class FiltroIdentidad(
    val mascara: Int,
    /** Cuantos colores, de [minColores] a [maxColores] (decision 669). */
    val minColores: Int = 0,
    val maxColores: Int = 5,
    val onRango: (Int, Int) -> Unit = { _, _ -> },
    val onPulsar: (Int) -> Unit,
)

/**
 * CUANTOS COLORES, DE TANTO A TANTO (decision 669; Discord, 12-11-2026: «maybe
 * I am in the mood for 2 or 3 colors ... maybe I hate five color»).  Una
 * pastilla «Colores 0-5» que abre un menu con el minimo y el maximo.
 */
@Composable
private fun RangoDeColores(filtro: FiltroIdentidad) {
    Box {
        var menu by remember { mutableStateOf(false) }
        val puesto = filtro.minColores > 0 || filtro.maxColores < 5
        Chip(tr("Colores") + " " + filtro.minColores + "\u2013" + filtro.maxColores, puesto) { menu = true }
        androidx.compose.material3.DropdownMenu(
            expanded = menu,
            onDismissRequest = { menu = false },
            properties = androidx.compose.ui.window.PopupProperties(focusable = menuConFoco(menu) { menu = false }),
            modifier = Modifier.background(Neo.Panel),
        ) {
            Column(Modifier.padding(horizontal = 14.dp, vertical = 8.dp)) {
                Text(
                    tr("Cu\u00e1ntos colores en la identidad (0 = incoloro)"),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 11.sp),
                )
                for ((titulo, esMin) in listOf(tr("M\u00ednimo") to true, tr("M\u00e1ximo") to false)) {
                    Spacer(Modifier.height(8.dp))
                    Text(titulo, color = Neo.Texto, style = TextStyle(fontSize = 12.sp))
                    Spacer(Modifier.height(4.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (n in 0..5) {
                            val activo = if (esMin) n == filtro.minColores else n == filtro.maxColores
                            Chip(n.toString(), activo) {
                                if (esMin) filtro.onRango(n, maxOf(n, filtro.maxColores))
                                else filtro.onRango(minOf(n, filtro.minColores), n)
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Las seis pastillas W U B R G C: los que llevan esos colores, primero los de solo esos. */
@Composable
private fun PastillasDeIdentidad(filtro: FiltroIdentidad) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        (WUBRG + 0).forEach { c ->
            val marcado = filtro.mascara != -1 && if (c == 0) filtro.mascara == 0 else (filtro.mascara and c) != 0
            Box(
                Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .border(if (marcado) 3.dp else 1.dp, if (marcado) Neo.Aviso else Neo.Borde, CircleShape)
                    .clickable { filtro.onPulsar(c) }
                    .graphicsLayer { alpha = if (marcado || filtro.mascara == -1) 1f else 0.4f },
                contentAlignment = Alignment.Center,
            ) {
                PastillaSuelta(c, tamano = 26.dp)
            }
        }
        RangoDeColores(filtro)
        Text(
            if (filtro.mascara == -1) tr("Por color") else tr("Primero los de solo esos colores"),
            color = if (filtro.mascara == -1) Neo.TextoSuave else Neo.Valido,
            style = TextStyle(fontSize = 11.sp),
        )
    }
}

/**
 * LA REJILLA PARA ELEGIR COMANDANTE: buscador, "al azar" y las cartas.
 *
 * Sale de Ascenso y la usa tambien la Quest de Commander cuando se empieza
 * eligiendo comandante en vez de preconstruido (25-09-2026).  Una sola rejilla
 * para los dos modos: lo que se arregle en una - la impresion debajo de cada
 * carta, el estado vacio que dice que hacer - llega a la otra.
 *
 * Los indices son los de `AscentBridge.buscarComandantes`, que es quien guarda
 * el pozo de comandantes.
 *
 * @param detalle una linea debajo del titulo; vacia para no poner nada
 * @param fuente de donde salen las paginas siguientes y el comandante al azar
 *   (decision 261); null = sin paginas y "Al azar" solo suelta la eleccion
 */
@Composable
internal fun SelectorDeComandante(
    comandantes: List<Pair<Int, CardBrief>>,
    busqueda: String,
    elegido: Int,
    estrecho: Boolean,
    onBuscar: (String) -> Unit,
    onElegir: (Int) -> Unit,
    detalle: String = "",
    fuente: FuenteDeComandantes? = null,
    /**
     * Los comandantes favoritos (decision 251), por nombre; null = sin estrellas.
     * La Quest los usa desde la decision 469 (la misma lista).  Salen los
     * primeros: lo ordena `AscentBridge.buscarComandantes`.
     */
    favoritos: Set<String>? = null,
    soloFavoritos: Boolean = false,
    cuantosFavoritos: Int = 0,
    onFavorito: (String) -> Unit = {},
    onSoloFavoritos: () -> Unit = {},
    /** «Con mazo montado» (decision 598); null = sin el filtro (la Quest, el companero). */
    montados: FiltroMontados? = null,
    /** La identidad exacta (decision 668); null = sin las pastillas. */
    identidad: FiltroIdentidad? = null,
    /** El titulo de encima (decision 452: el companero usa esta misma rejilla). */
    titulo: String? = null,
    /** Si lleva "Al azar" (el companero no). */
    conAlAzar: Boolean = true,
    /** Debajo del nombre del elegido: el companero de Ascenso (decision 543). */
    bajoElElegido: @Composable () -> Unit = {},
) {
    val tituloDeArriba = titulo ?: tr("Tu comandante")
    Column(Modifier.fillMaxSize()) {
        val titulo: @Composable (Modifier) -> Unit = { m ->
            Column(m) {
                Text(
                    tituloDeArriba,
                    style = MaterialTheme.typography.titleMedium,
                    color = Neo.Texto,
                )
                Text(
                    if (elegido < 0) {
                        tr("Sin elegir: saldrá uno al azar.")
                    } else {
                        comandantes.firstOrNull { it.first == elegido }?.second?.nombre
                            ?: tr("Elegido")
                    },
                    color = if (elegido < 0) Neo.TextoSuave else Neo.Valido,
                    style = TextStyle(fontSize = 11.sp),
                )
                if (detalle.isNotBlank()) {
                    Text(detalle, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
                }
                // Que mazo le espera (decision 598): que no se descubra jugando.
                if (elegido >= 0 && montados != null && montados.conocidos.isNotEmpty()) {
                    Text(
                        forge.neo.NeoText.get(
                            if (elegido in montados.conocidos) "ascent.setup.tunedYes" else "ascent.setup.tunedNo",
                        ),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 11.sp),
                    )
                }
                if (elegido >= 0) bajoElElegido()
            }
        }
        val buscarYBotones: @Composable (Modifier) -> Unit = { campo ->
            CampoDeTexto(
                busqueda,
                campo,
                // Busca tambien por tipo, habilidad y expansion (decision 276):
                // la pista lo dice, que un campo que pone "comandante" invita a
                // escribir solo nombres.
                tr("Nombre, tipo, habilidad…"),
                onCambio = onBuscar,
            )
            Spacer(Modifier.width(8.dp))
            // Elige UNO de todos y lo ensenya el primero (decision 261).  Que
            // lo decida el juego al empezar sigue siendo no elegir ninguno: tocar
            // otra vez el elegido lo suelta.
            if (conAlAzar) {
                BotonPlano(tr("Al azar")) {
                    if (fuente != null) fuente.alAzar { onElegir(it) } else onElegir(-1)
                }
            }
            if (favoritos != null && (cuantosFavoritos > 0 || soloFavoritos)) {
                Spacer(Modifier.width(8.dp))
                Chip("★ " + cuantosFavoritos, soloFavoritos, colorActivo = Color(0xFFF5B82E), onPulsar = onSoloFavoritos)
            }
            if (montados != null && (montados.conocidos.isNotEmpty() || montados.activo)) {
                Spacer(Modifier.width(8.dp))
                Chip(tr("Montados") + " " + montados.conocidos.size, montados.activo, onPulsar = montados.onPulsar)
            }
        }
        // EN DOS FILAS TAMBIEN SI NO CABE EN UNA (decision 607; Discord,
        // 01-11-2026, con captura: "Your commander" una letra por linea en un
        // movil apaisado).  Con "Montados 1023" (decision 598) el buscador y
        // sus botones piden ~480 dp, y en la columna derecha de un movil
        // tumbado no quedaba nada para el titulo.  Se mira el ancho de verdad,
        // no solo si la pantalla es estrecha.
        BoxWithConstraints(Modifier.fillMaxWidth()) {
        val enDosFilas = estrecho || maxWidth < 680.dp
        if (enDosFilas) {
            // EN ESTRECHO, EN DOS FILAS (decision 414).  En una sola, el titulo se
            // quedaba con lo que sobraba del buscador y los botones: en vertical
            // salia "Tu com man der" en cuatro lineas, y al aparecer la estrella
            // de favoritos, una letra por linea - tan alto que la rejilla se
            // quedaba sin sitio y no habia forma de llegar a las cartas.
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(start = if (estrecho) 16.dp else 0.dp, end = 20.dp, bottom = 8.dp),
            ) {
                titulo(Modifier.fillMaxWidth())
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    buscarYBotones(Modifier.weight(1f))
                }
            }
        } else {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(end = 20.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                titulo(Modifier.weight(1f))
                buscarYBotones(Modifier.widthIn(min = 140.dp, max = 220.dp))
            }
        }
        }
        if (identidad != null) {
            Box(Modifier.padding(start = if (estrecho) 16.dp else 0.dp, end = 20.dp, bottom = 8.dp)) {
                PastillasDeIdentidad(identidad)
            }
        }

        if (comandantes.isEmpty()) {
            // Un estado vacio que dice que hacer, no un hueco en blanco.
            Vacio(
                if (identidad != null && (identidad.mascara != -1 || identidad.minColores > 0 ||
                        identidad.maxColores < 5) && busqueda.isBlank()) {
                    tr("Ningún comandante tiene esos colores.")
                } else if (busqueda.isBlank()) {
                    tr("Cargando los legendarios...")
                } else {
                    tr("Ning\u00fan comandante se llama as\u00ed. Prueba con menos letras.")
                }
            )
        } else {
            val rejilla = rememberLazyGridState()
            // LA PAGINA SIGUIENTE (decision 261): se pide al acercarse al final.
            // Antes la rejilla se acababa en la 60 y no habia forma de ver mas.
            val cercaDelFinal by remember {
                derivedStateOf {
                    val info = rejilla.layoutInfo
                    val ultima = info.visibleItemsInfo.lastOrNull()?.index ?: 0
                    info.totalItemsCount > 0 && ultima >= info.totalItemsCount - 12
                }
            }
            LaunchedEffect(cercaDelFinal, comandantes.size, fuente?.hayMas) {
                if (cercaDelFinal && fuente?.hayMas == true) fuente.onMas()
            }
            // EL ELEGIDO A LA VISTA: el que sale "Al azar" va el primero, pero si
            // estabas abajo del todo no lo verias.  Si ya se ve, no se mueve nada.
            LaunchedEffect(elegido) {
                val pos = comandantes.indexOfFirst { it.first == elegido }
                if (pos >= 0 && rejilla.layoutInfo.visibleItemsInfo.none { it.index == pos }) {
                    rejilla.animateScrollToItem(pos)
                }
            }
            val serie = remember(comandantes) { comandantes.map { it.second } }
            // MARCAR Y ELEGIR SIN SALIR DEL CARRUSEL (decision 441, Discord:
            // *"favorite interesting looking ones without leaving the carousel or
            // losing my place"*).  Los botones leen el estado de AHORA (la
            // estrella llega cuando contesta el motor) y se refrescan solos.
            val elegidoAhora = rememberUpdatedState(elegido)
            val favoritosAhora = rememberUpdatedState(favoritos)
            LaunchedEffect(elegido, favoritos) { Zoom.refrescarInterruptores() }
            // La lista de ESTA composicion: al marcar un favorito la rejilla se
            // reordena, y la ampliacion sigue con la que se abrio.
            val instantanea = comandantes
            val interruptoresPara: (Int) -> List<Zoom.Interruptor> = { j ->
                val (indiceJ, cartaJ) = instantanea[j]
                buildList {
                    favoritosAhora.value?.let { fav ->
                        add(Zoom.Interruptor(tr("Favorito"), cartaJ.nombre in fav, true) { onFavorito(cartaJ.nombre) })
                    }
                    val es = indiceJ == elegidoAhora.value
                    add(Zoom.Interruptor(if (es) tr("Elegido") else tr("Elegir"), es, true) {
                        onElegir(if (es) -1 else indiceJ)
                    })
                }
            }
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = if (estrecho) 104.dp else 124.dp),
                state = rejilla,
                contentPadding = PaddingValues(
                    start = if (estrecho) 12.dp else 0.dp,
                    end = 20.dp,
                    bottom = 20.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                items(comandantes.size) { i ->
                    val (indice, carta) = comandantes[i]
                    Box {
                        CartaTocable(
                            carta = carta,
                            // DE QUE IMPRESION ES.  Un legendario popular tiene
                            // cinco o seis impresiones con el MISMO nombre, y aqui
                            // se elige **una**: sin esto son cinco casillas
                            // identicas (y si el arte exacto aun no ha llegado, se
                            // ven ademas con el mismo dibujo).
                            detalle = carta.impresion,
                            resaltada = indice == elegido,
                            serie = serie,
                            enSerie = i,
                            interruptoresPara = interruptoresPara,
                            // Tocar el elegido lo suelta y vuelve a "que salga
                            // uno al azar al empezar", como en el escritorio.
                            onTocar = { onElegir(if (indice == elegido) -1 else indice) },
                        )
                        if (favoritos != null) {
                            // Sobre el dibujo, a la izquierda: mas arriba tapaba el
                            // nombre, a la derecha el coste y abajo va la impresion.
                            EstrellaDeFavorito(
                                carta.nombre in favoritos,
                                Modifier.align(Alignment.TopStart).padding(top = 26.dp),
                            ) {
                                onFavorito(carta.nombre)
                            }
                        }
                    }
                }
                if (fuente?.hayMas == true) {
                    item(span = { GridItemSpan(maxLineSpan) }) {
                        Text(
                            tr("Cargando los legendarios..."),
                            color = Neo.TextoSuave,
                            style = TextStyle(fontSize = 11.sp),
                            modifier = Modifier.padding(vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * DE DONDE SALEN MAS COMANDANTES, y uno al azar (decision 261).  La rejilla los
 * pide; quien la monta (Ascenso, la Quest) sabe de que pozo y con que busqueda.
 *
 * @param alAzar elige uno de TODOS los del pozo (sin busqueda ni filtro), lo
 *   pone el primero de la lista y contesta su indice
 */
class FuenteDeComandantes(
    val hayMas: Boolean = false,
    val onMas: () -> Unit = {},
    val alAzar: ((Int) -> Unit) -> Unit = {},
)

/**
 * La estrella de favorito de un comandante (decision 251).  Su toque es suyo:
 * marcar un favorito no es elegirlo para esta run.
 */
@Composable
private fun EstrellaDeFavorito(activa: Boolean, modifier: Modifier, onTocar: () -> Unit) {
    Box(
        modifier
            .padding(4.dp)
            .size(30.dp)
            .background(Color(0xC8121619), CircleShape)
            .clickable(onClick = onTocar),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            if (activa) "★" else "☆",
            color = if (activa) Color(0xFFF5B82E) else Color(0xFFF2E6C9),
            style = TextStyle(fontSize = 18.sp),
        )
    }
}

/**
 * QUE ES UNA RUN, para quien no lo sabe todavia.
 *
 * Tres frases y ninguna es de adorno: contestan las tres preguntas que se hace
 * quien mira esta pantalla por primera vez - **cuanto dura**, **que se gana** y
 * **que se pierde** -, que es lo que decide si empieza una.
 */
@Composable
private fun ComoFuncionaUnaRun() {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(start = 8.dp, end = 20.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        Text(tr("C\u00f3mo funciona una run"), style = MaterialTheme.typography.titleMedium, color = Neo.Texto)
        Spacer(Modifier.height(12.dp))
        Paso(
            "1",
            tr("Tres actos, doce nodos cada uno"),
            tr("El mapa se bifurca: eliges por d\u00f3nde subir. Combates, \u00e9lites, eventos, tiendas, tesoros y una hoguera antes de cada jefe."),
        )
        Paso(
            "2",
            tr("El mazo se hace por el camino"),
            tr("Empiezas con uno flojo a prop\u00f3sito. Cada nodo ganado te deja elegir una carta, y quitar una mala vale tanto como a\u00f1adir una buena."),
        )
        Paso(
            "3",
            tr("Si pierdes, se pierde la run"),
            tr("El mazo, las reliquias y el oro se van contigo. Lo que se queda para siempre son los hitos y la Ascensi\u00f3n que hayas desbloqueado."),
        )
    }
}

@Composable
private fun Paso(numero: String, titulo: String, detalle: String) {
    Row(Modifier.padding(bottom = 14.dp)) {
        Text(
            numero,
            color = Neo.Acento,
            style = TextStyle(
                fontSize = 20.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
            ),
            modifier = Modifier.width(34.dp),
        )
        Column {
            Text(titulo, color = Neo.Texto, style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(2.dp))
            Text(detalle, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp, lineHeight = 16.sp))
        }
    }
}

/**
 * CONTINUAR O ABANDONAR la run que hay.
 *
 * Se pregunta antes de cargar el mapa entero: con una run a medias, entrar al
 * modo no puede significar "sigue jugando" sin mas - y abandonar tiene que ser
 * explicito, no un descuido.
 */
@Composable
fun AscentPickScreen(
    run: AscentBridge.RunBrief,
    onContinuar: () -> Unit,
    onMazo: () -> Unit,
    onNueva: () -> Unit,
    onAbandonar: () -> Unit,
    onVolver: () -> Unit,
) {
    var confirmar by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 22, intensidad = 0.7f)

        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = tr("Tienes una run a medias"),
                subtitulo = (if (run.commander) tr("Commander") else tr("Est\u00e1ndar")) +
                    "  \u00b7  " + (if (run.infinito > 0) tr("Modo infinito \u00b7 nivel \u221e{0}", run.infinito)
                        else tr("acto {0} de {1}", run.acto, run.actos)) +
                    (if (run.ascension > 0) "  \u00b7  " + tr("Ascensi\u00f3n {0}", run.ascension) else "") +
                    (if (run.plano.isBlank()) "" else "  \u00b7  " + run.plano),
                onVolver = onVolver,
                rotuloVolver = tr("< Men\u00fa"),
            )

            Column(
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // Las pastillas se parten en dos filas si hace falta: en un
                // movil las cinco seguidas se salian por la derecha, y lo que
                // se perdia era el tamanyo del mazo.
                FilaQueSeParte(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pastilla(tr("Vida"), "" + run.vida + "/" + run.vidaMaxima, Neo.Peligro)
                    Pastilla(tr("Oro"), "" + run.creditos, Neo.Aviso)
                    Pastilla(tr("Nodos"), "" + run.nodosSuperados, Neo.TextoSuave)
                    Pastilla(tr("Reliquias"), "" + run.reliquias.size, Neo.Aviso)
                    Pastilla(tr("Mazo"), "" + run.cartasEnMazo, Neo.Valido)
                }

                run.comandante?.let {
                    Spacer(Modifier.height(14.dp))
                    CartaTocable(it, Modifier.width(120.dp), rotulo = it.nombre)
                }

                Spacer(Modifier.height(20.dp))

                FilaQueSeParte(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    BotonGrande(tr("Continuar"), onPulsar = onContinuar)
                    BotonPlano(tr("Ver el mazo"), onPulsar = onMazo)
                    BotonPlano(tr("Run nueva"), onPulsar = onNueva)
                    BotonPlano(tr("Abandonar")) { confirmar = true }
                }
            }
        }

        if (confirmar) {
            Confirmacion(
                titulo = tr("\u00bfAbandonar la run?"),
                detalle = tr("Se pierden el mazo, las reliquias, los cr\u00e9ditos y el progreso. La Ascensi\u00f3n desbloqueada y los hitos se quedan."),
                aceptar = tr("Abandonar"),
                onAceptar = { confirmar = false; onAbandonar() },
                onCancelar = { confirmar = false },
            )
        }
    }
}

/**
 * DE QUE EXPANSIONES SALEN LAS CARTAS (decision 200).
 *
 * Todas (de fabrica), desde una hasta otra, o las que se elijan una a una
 * (un bloque a medida, decision 208: "an all-Marvel block, Zendikar,
 * Eldrazi").  Cada elegida sale como una pastilla; tocarla la quita.  Debajo, cuantas
 * cartas deja y cuantos comandantes - o por que no se puede jugar, que es lo
 * que hay que saber ANTES de empezar y no en el primer premio vacio.  El
 * filtro entero vive en el escritorio (`AscentPool`, por el jar): mazo,
 * comandantes, premios, tienda, rivales y el arte de esas expansiones.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
internal fun SeccionPozo(
    tipo: Int,
    onTipo: (Int) -> Unit,
    desde: String?,
    hasta: String?,
    varias: List<Pair<String, String>>,
    onQuitar: (String) -> Unit,
    onElegir: (String) -> Unit,
    info: forge.neo.android.engine.AscentBridge.InfoPozo?,
    commander: Boolean,
    problema: String?,
    /** El desde/hasta con las Un-sets (decision 741); null = sin la casilla (la Quest). */
    conUn: Boolean? = null,
    onConUn: () -> Unit = {},
    /** Un aviso que no impide empezar (solo Un-sets en el bloque), o null. */
    aviso: String? = null,
    // La Quest (decision 209) pone su titulo y su linea de debajo, que no
    // habla de rivales: alli no cambian.  null = lo de Ascenso.
    titulo: String? = null,
    texto: String? = null,
    /**
     * UNA EXPANSION AL AZAR (decision 269).  No es un tipo mas: es una cuarta
     * opcion que nunca queda marcada y deja puesto "Elegir expansiones" con una
     * sola, que se ve y se puede quitar.  null = sin ella (la Quest).
     */
    onAlAzar: (() -> Unit)? = null,
    /**
     * LAS COMBINACIONES GUARDADAS (decision 458, Discord: *"save multiple set
     * combinations"*): (spec, rotulo), la ultima primero.  null = sin ellas (la
     * Quest).  [actual] es el spec puesto, para marcar la suya.
     */
    guardadas: List<Pair<String, String>>? = null,
    actual: String = "",
    onUsarGuardada: (String) -> Unit = {},
    onOlvidarGuardada: (String) -> Unit = {},
    /** Guardar la puesta, o null si no se puede (todas, ya guardada, no da para una run). */
    onGuardar: (() -> Unit)? = null,
    /**
     * VARIAS AL AZAR (decision 678, itch.io: *"pick an X number of random
     * sets"*): con "Elegir expansiones", una fila "- · N al azar · +" debajo de
     * "Anadir".  Cambia la lista entera; otro toque, otras.  null = sin ella
     * (Ascenso, que tiene su "Al azar" de una sola).
     */
    onVariasAlAzar: ((Int) -> Unit)? = null,
) {
    var cuantasAlAzar by androidx.compose.runtime.saveable.rememberSaveable { mutableIntStateOf(5) }
    Column {
        if (titulo != null) {
            Text(titulo, style = MaterialTheme.typography.titleSmall, color = Neo.Texto)
        } else {
            Text(tr("Cartas"), style = MaterialTheme.typography.titleSmall, color = Neo.Texto)
        }
        Spacer(Modifier.height(8.dp))
        Opciones(
            listOfNotNull(tr("Todas"), tr("Desde / hasta"), tr("Elegir expansiones"),
                onAlAzar?.let { tr("Al azar") }),
            tipo,
        ) { if (it == 3) onAlAzar?.invoke() else onTipo(it) }
        if (!guardadas.isNullOrEmpty()) {
            Spacer(Modifier.height(8.dp))
            Text(forge.neo.NeoText.get("ascent.pool.saved"), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
            Spacer(Modifier.height(4.dp))
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for ((spec, rotulo) in guardadas) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        // La puesta, en el color de "elegida": se ve cual es.
                        BotonPlano(if (spec == actual) "\u2713 $rotulo" else rotulo) { onUsarGuardada(spec) }
                        Spacer(Modifier.width(2.dp))
                        BotonPlano("\u00d7") { onOlvidarGuardada(spec) }
                    }
                }
            }
        }
        if (tipo == 1) {
            Spacer(Modifier.height(8.dp))
            BotonPlano(tr("Desde: {0}", desde ?: "\u2026")) { onElegir("desde") }
            Spacer(Modifier.height(6.dp))
            BotonPlano(tr("Hasta: {0}", hasta ?: "\u2026")) { onElegir("hasta") }
            if (conUn != null) {
                Spacer(Modifier.height(6.dp))
                BotonPlano((if (conUn) "\u2713 " else "\u2610 ") + forge.neo.NeoText.get("ascent.pool.includeUn"),
                    onPulsar = onConUn)
            }
        } else if (tipo == 2) {
            Spacer(Modifier.height(8.dp))
            BotonPlano(tr("A\u00f1adir una expansi\u00f3n\u2026")) { onElegir("una") }
            if (onVariasAlAzar != null) {
                // Su propia fila, con FlowRow: en vertical no cabe al lado de
                // "Anadir" y asi baja entera en vez de apretar los botones.
                Spacer(Modifier.height(6.dp))
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    BotonPlano("\u2212") { if (cuantasAlAzar > 1) cuantasAlAzar-- }
                    BotonPlano(tr("{0} al azar", cuantasAlAzar)) { onVariasAlAzar(cuantasAlAzar) }
                    BotonPlano("+") { if (cuantasAlAzar < 30) cuantasAlAzar++ }
                }
            }
            if (varias.size > 24) {
                // Con "Marcar todas" son mas de 300: un muro de pastillas que
                // ademas hay que componer entero.  Cuantas van, y la lista con
                // las marcas esta a un toque, en el boton de arriba.
                Spacer(Modifier.height(6.dp))
                Text(forge.neo.NeoText.get("ascent.pool.picked", varias.size), color = Neo.Texto,
                    style = TextStyle(fontSize = 13.sp))
            } else if (varias.isNotEmpty()) {
                Spacer(Modifier.height(6.dp))
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for ((codigo, nombre) in varias) {
                        // Solo el nombre y el codigo: el anyo ya se vio al elegirla.
                        BotonPlano(nombre.substringBefore("  \u00b7") + "  \u00d7") { onQuitar(codigo) }
                    }
                }
            }
        }
        if (tipo != 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                problema ?: texto ?: info?.let {
                    if (commander) tr("{0} cartas y {1} comandantes para el mazo, los premios y los rivales.",
                        String.format(java.util.Locale.getDefault(), "%,d", it.cartas), it.comandantes)
                    else tr("{0} cartas para el mazo, los premios y los rivales.",
                        String.format(java.util.Locale.getDefault(), "%,d", it.cartas))
                } ?: "\u2026",
                color = if (problema != null) Neo.Peligro else Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
            )
            if (aviso != null && problema == null) {
                Spacer(Modifier.height(4.dp))
                Text(aviso, color = Neo.Aviso, style = TextStyle(fontSize = 11.sp))
            }
            if (onGuardar != null) {
                Spacer(Modifier.height(6.dp))
                BotonPlano(forge.neo.NeoText.get("ascent.pool.save"), onPulsar = onGuardar)
            }
        }
    }
}

/**
 * El selector de expansion: buscador y lista, de la mas vieja a la mas nueva.
 *
 * Con [marcadas], de VARIAS (decision 794): cada toque marca o desmarca y la
 * lista sigue abierta, con "Marcar todas" (con algo buscado, solo las que se
 * ven) y "Quitar todas".  null = elegir una y cerrar, como siempre.
 */
@Composable
internal fun ElegirExpansion(
    expansiones: List<forge.neo.android.engine.AscentBridge.Expansion>,
    onElegir: (String) -> Unit,
    onCerrar: () -> Unit,
    marcadas: List<String>? = null,
    onMarcar: (List<String>) -> Unit = {},
    /** Otro titulo, y una linea debajo (el arte de todo el mazo, decision 874). */
    titulo: String? = null,
    ayuda: String? = null,
    /** Un boton mas junto a "Quitar todas". */
    otroBoton: (@Composable () -> Unit)? = null,
    /** Debajo de la lista: lo que haria y el boton de hacerlo. */
    pie: (@Composable () -> Unit)? = null,
) {
    androidx.activity.compose.BackHandler(onBack = onCerrar)
    val puestas = remember(marcadas) { marcadas?.toSet().orEmpty() }
    var busca by remember { mutableStateOf("") }
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.92f))
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = onCerrar,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.8f)
                .fillMaxHeight(0.86f)
                .clip(RoundedCornerShape(12.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Acento.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(titulo ?: if (marcadas != null) tr("Elegir expansiones") else tr("Elige la expansi\u00f3n"), style = MaterialTheme.typography.titleMedium,
                    color = Neo.Texto, modifier = Modifier.weight(1f))
                BotonPlano(tr("Volver"), onPulsar = onCerrar)
            }
            if (ayuda != null) Text(ayuda, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
            Spacer(Modifier.height(10.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(Neo.Mesa)
                    .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                androidx.compose.foundation.text.BasicTextField(
                    value = busca,
                    onValueChange = { busca = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Neo.Texto, fontSize = 14.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(Neo.Acento),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (busca.isEmpty()) {
                    Text(tr("Buscar por nombre o c\u00f3digo"), color = Neo.TextoSuave, style = TextStyle(fontSize = 14.sp))
                }
            }
            Spacer(Modifier.height(8.dp))
            val vistas = remember(busca, expansiones) {
                val q = busca.trim()
                if (q.isEmpty()) expansiones else expansiones.filter { it.nombre.contains(q, ignoreCase = true) }
            }
            if (marcadas != null) {
                // FlowRow: en vertical, con un idioma largo, bajan enteros.
                androidx.compose.foundation.layout.FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    BotonPlano(forge.neo.NeoText.get("ascent.pool.selectAll")) {
                        onMarcar(marcadas + vistas.map { it.codigo }.filter { it !in puestas })
                    }
                    BotonPlano(forge.neo.NeoText.get("ascent.pool.selectNone")) { onMarcar(emptyList()) }
                    otroBoton?.invoke()
                    Text(forge.neo.NeoText.get("ascent.pool.picked", puestas.size), color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 13.sp))
                }
                Spacer(Modifier.height(8.dp))
            }
            androidx.compose.foundation.lazy.LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                items(vistas.size, key = { vistas[it].codigo }) { i ->
                    val e = vistas[i]
                    if (marcadas != null) {
                        val puesta = e.codigo in puestas
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(6.dp))
                                .background(if (puesta) Neo.Valido.copy(alpha = 0.16f) else Neo.Mesa.copy(alpha = 0.5f))
                                .clickable { onMarcar(if (puesta) marcadas - e.codigo else marcadas + e.codigo) }
                                .padding(horizontal = 10.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(if (puesta) "\u2713" else "\u2610", color = if (puesta) Neo.Valido else Neo.TextoSuave,
                                style = TextStyle(fontSize = 15.sp), modifier = Modifier.width(24.dp))
                            Text(e.nombre, color = Neo.Texto, style = TextStyle(fontSize = 13.sp), maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        }
                    } else Text(
                        e.nombre,
                        color = Neo.Texto,
                        style = TextStyle(fontSize = 13.sp),
                        maxLines = 1,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .background(Neo.Mesa.copy(alpha = 0.5f))
                            .clickable { onElegir(e.codigo) }
                            .padding(horizontal = 10.dp, vertical = 9.dp),
                    )
                }
            }
            if (pie != null) {
                Spacer(Modifier.height(8.dp))
                pie()
            }
        }
    }
}

/** Como se monta el mazo de salida de Estandar. */
internal enum class Salida { GENERADO, TEMA, DRAFT }

/**
 * Mazo de salida: generado, de un tema (decision 798) o drafteado de sobres
 * (Estandar; Discord, 08-11-2026 y 16-12-2026).  Espejo de
 * `AscentSetupScreen.draftRow` del escritorio, con sus mismos textos.
 */
@Composable
private fun FilaDeSalida(salida: Salida, onCambiar: (Salida) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(forge.neo.NeoText.get("ascent.setup.startDeck"), style = MaterialTheme.typography.titleSmall, color = Neo.Texto)
        // FlowRow: son tres, y con un idioma largo no caben en una columna de 360.
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Chip(forge.neo.NeoText.get("ascent.setup.start.generated"), salida == Salida.GENERADO) { onCambiar(Salida.GENERADO) }
            Chip(forge.neo.NeoText.get("ascent.setup.start.themed"), salida == Salida.TEMA) { onCambiar(Salida.TEMA) }
            Chip(forge.neo.NeoText.get("ascent.setup.start.draft"), salida == Salida.DRAFT) { onCambiar(Salida.DRAFT) }
        }
        Text(
            when (salida) {
                Salida.DRAFT -> forge.neo.NeoText.get("ascent.setup.start.draft.desc", forge.neo.ascent.AscentDraft.PACKS,
                    forge.neo.ascent.AscentDraft.PACK_SIZE, forge.neo.ascent.AscentDraft.PICKS_PER_PACK)
                Salida.TEMA -> forge.neo.NeoText.get("ascent.setup.start.themed.desc", forge.neo.ascent.AscentDeckTheme.THEMED)
                Salida.GENERADO -> forge.neo.NeoText.get("ascent.setup.start.generated.desc")
            },
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 11.sp),
        )
    }
}

/**
 * El tema del mazo de salida (decision 798): cual es, elegirlo en su lista
 * ([ElegirTema]) o al azar.  Con `temas` null aun se estan leyendo las cartas.
 */
@Composable
private fun FilaDeTema(
    temas: List<forge.neo.ascent.AscentDeckTheme.Option>?,
    puesto: forge.neo.ascent.AscentDeckTheme.Option?,
    /** El id elegido, valga o no con estas expansiones y colores. */
    elegido: String?,
    onElegir: () -> Unit,
    onAlAzar: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            when {
                temas == null -> forge.neo.NeoText.get("ascent.theme.loading")
                temas.isEmpty() -> forge.neo.NeoText.get("ascent.theme.empty")
                puesto != null -> forge.neo.NeoText.get("ascent.theme.chosen", puesto.label)
                elegido == null -> forge.neo.NeoText.get("ascent.theme.pick")
                else -> forge.neo.NeoText.get("ascent.theme.noFit", forge.neo.ascent.AscentDeckTheme.label(elegido))
            },
            color = if (puesto != null) Neo.Texto else if (temas == null) Neo.TextoSuave else Neo.Aviso,
            style = TextStyle(fontSize = 13.sp),
        )
        androidx.compose.foundation.layout.FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            BotonPlano(tr("Elegir"), habilitado = !temas.isNullOrEmpty(), onPulsar = onElegir)
            BotonPlano(forge.neo.NeoText.get("ascent.theme.random"), habilitado = !temas.isNullOrEmpty(), onPulsar = onAlAzar)
        }
    }
}

/**
 * La lista de temas (decision 798), a pantalla completa como la de expansiones:
 * son cientos, y en la columna de ajustes serian un scroll dentro de otro.
 * Tipos de criatura, mecanicas y estilos; buscando, las tres a la vez.
 */
@Composable
private fun ElegirTema(
    temas: List<forge.neo.ascent.AscentDeckTheme.Option>,
    elegido: String?,
    onElegir: (String) -> Unit,
    onCerrar: () -> Unit,
) {
    androidx.activity.compose.BackHandler(onBack = onCerrar)
    val clases = listOf(forge.neo.ascent.AscentDeckTheme.Kind.TRIBE, forge.neo.ascent.AscentDeckTheme.Kind.MECHANIC,
        forge.neo.ascent.AscentDeckTheme.Kind.STYLE)
    var clase by remember { mutableStateOf(temas.firstOrNull { it.id == elegido }?.kind ?: clases[0]) }
    var busca by remember { mutableStateOf("") }
    val sinOnda = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Box(
        Modifier
            .fillMaxSize()
            .background(Neo.Mesa.copy(alpha = 0.92f))
            .clickable(interactionSource = sinOnda, indication = null, onClick = onCerrar),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            Modifier
                .fillMaxWidth(0.9f)
                .fillMaxHeight(0.9f)
                .clip(RoundedCornerShape(12.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Acento.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .clickable(interactionSource = sinOnda, indication = null, onClick = {})
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(forge.neo.NeoText.get("ascent.setup.theme"), style = MaterialTheme.typography.titleMedium,
                    color = Neo.Texto, modifier = Modifier.weight(1f))
                BotonPlano(tr("Volver"), onPulsar = onCerrar)
            }
            CampoDeTexto(busca, Modifier.fillMaxWidth(), forge.neo.NeoText.get("ascent.theme.search")) { busca = it }
            androidx.compose.foundation.layout.FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                clases.forEach { c ->
                    Chip(forge.neo.NeoText.get("ascent.theme.tab." + c.name.lowercase(java.util.Locale.ROOT)),
                        busca.isBlank() && c == clase) {
                        clase = c
                        busca = ""
                    }
                }
            }
            val vistos = remember(busca, clase, temas) {
                if (busca.isBlank()) temas.filter { it.kind == clase } else temas.filter { it.matches(busca) }
            }
            if (vistos.isEmpty()) {
                Text(forge.neo.NeoText.get("ascent.theme.none"), color = Neo.TextoSuave, style = TextStyle(fontSize = 13.sp))
            }
            // Cada lista empieza arriba: la de la pestanya anterior podia ir por abajo.
            androidx.compose.runtime.key(clase, busca) {
                androidx.compose.foundation.layout.FlowRow(
                    Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    vistos.forEach { o ->
                        val puesto = o.id == elegido
                        Text(
                            o.label,
                            color = if (puesto) Neo.Mesa else Neo.Texto,
                            style = TextStyle(fontSize = 13.sp),
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(if (puesto) Neo.Acento else Neo.Mesa)
                                .clickable { onElegir(o.id) }
                                .padding(horizontal = 13.dp, vertical = 9.dp),
                        )
                    }
                }
            }
        }
    }
}

/**
 * Partidas: 1 contra 1 o mesas de cuatro (decision 539).  Solo en Commander:
 * va junto a la del companero, que ya solo sale ahi.
 */
@Composable
private fun FilaDeMesas(mesas: Boolean, onCambiar: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(forge.neo.NeoText.get("ascent.setup.melee"), style = MaterialTheme.typography.titleSmall, color = Neo.Texto)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Chip(forge.neo.NeoText.get("ascent.setup.melee.off"), !mesas) { onCambiar(false) }
            Chip(forge.neo.NeoText.get("ascent.setup.melee.on"), mesas) { onCambiar(true) }
        }
        Text(
            forge.neo.NeoText.get(if (mesas) "ascent.setup.melee.on.desc" else "ascent.setup.melee.off.desc"),
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 11.sp),
        )
    }
}

/**
 * Mas de una copia de una carta (decision 691, espejo de
 * `AscentSetupScreen.copiesRow`).  Una casilla, solo en Commander: va con las
 * mesas, que ya solo salen ahi.
 */
@Composable
private fun FilaDeCopias(copias: Boolean, onCambiar: (Boolean) -> Unit) {
    val n = forge.neo.ascent.AscentRewards.COPIES
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable { onCambiar(!copias) },
        ) {
            androidx.compose.material3.Checkbox(checked = copias, onCheckedChange = { onCambiar(it) })
            Text(
                forge.neo.NeoText.get("ascent.setup.copies", n),
                color = Neo.Texto,
                style = TextStyle(fontSize = 13.sp),
            )
        }
        Text(
            forge.neo.NeoText.get("ascent.setup.copies.desc", n),
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 11.sp),
        )
    }
}

/**
 * Empezar con un escudo (decision 715, espejo de
 * `AscentSetupScreen.wardsRow`): un Shattering Ward al empezar y otro al
 * empezar los actos 2 y 3 si se rompio.  En los dos modos.
 */
@Composable
private fun FilaDeEscudos(escudos: Boolean, onCambiar: (Boolean) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.clickable { onCambiar(!escudos) },
        ) {
            androidx.compose.material3.Checkbox(checked = escudos, onCheckedChange = { onCambiar(it) })
            Text(
                forge.neo.NeoText.get("ascent.setup.wards"),
                color = Neo.Texto,
                style = TextStyle(fontSize = 13.sp),
            )
        }
        Text(
            forge.neo.NeoText.get("ascent.setup.wards.desc"),
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 11.sp),
        )
    }
}

/**
 * EL COMPANERO DE MANDO (decision 452, espejo de `AscentSetupScreen.partnerRow`
 * del escritorio): con un comandante que lo admite (Partner, "Choose a
 * Background", Doctor...), lo elegido y un boton para anadirlo, cambiarlo o
 * quitarlo.  Nada si el comandante no admite.
 */
@Composable
private fun FilaDeCompanero(
    companeros: List<Pair<Int, CardBrief>>,
    companero: Int,
    onAnadir: () -> Unit,
    onQuitar: () -> Unit,
) {
    if (companeros.isEmpty()) return
    val nombre = companeros.firstOrNull { it.first == companero }?.second?.nombre
    // En una fila, debajo del elegido: la rejilla de debajo necesita el alto.
    Row(
        Modifier.padding(top = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (nombre != null) Text("+ $nombre", color = Neo.Valido, style = TextStyle(fontSize = 12.sp))
        BotonPlano(if (nombre == null) tr("+ Añadir compañero o trasfondo") else tr("Cambiar compañero"), onPulsar = onAnadir)
        if (nombre != null) BotonPlano(tr("Quitar"), onPulsar = onQuitar)
    }
}
