package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.activity.compose.BackHandler
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.QuestBridge

/**
 * LA TIENDA: el pilar del modo.
 *
 * Cinco mostradores, y ninguno es un adorno:
 *
 * | | |
 * |---|---|
 * | **Sobres** | por expansion, con la plantilla real de esa expansion. Y el de **colector** cuando el set trae hojas de arte especial |
 * | **Cartas sueltas** | el mostrador que el motor repone en cada visita, y que crece con tu nivel. De aqui puede salir **cualquier carta del juego**, tambien las que nunca salieron en sobres |
 * | **Preconstruidos** | te meten las cartas en la coleccion Y el mazo montado, listo para jugarlo |
 * | **Cajas y lotes** | caja de 36 sobres, fat pack, tournament pack |
 * | **Secret Lair** | las cartas que **solo existen ahi** — los cruces con otras marcas, que no aparecen en ningun sobre |
 * | **Vender** | tu coleccion, la misma rejilla que en el cuartel (`VentaDeColeccion`, decision 298) |
 *
 * Todo lo de verdad lo hace el motor (`NeoQuestShop`): generar el sobre, cobrar
 * y meter las cartas.  Lo unico que se anyade es saber **cuales son nuevas**,
 * que es la mitad de la gracia de abrir un sobre.
 */
@Composable
fun QuestShopScreen(
    tienda: QuestBridge.Tienda?,
    cargando: Boolean,
    abierto: QuestBridge.Abierto?,
    comprando: Boolean,
    onComprar: (QuestBridge.Compra, Int) -> Unit,
    onCerrarSobre: () -> Unit,
    onVolver: () -> Unit,
    /** Varios de una vez (decision 279): sobres normales o de colector (305). */
    onComprarSobres: (QuestBridge.Compra, Int, Int) -> Unit = { que, i, _ -> onComprar(que, i) },
    /** Repetir la ultima compra de sobres desde el sobre abierto, o null. */
    onOtraVez: (() -> Unit)? = null,
    // VENDER (decision 298): la pestanya del escritorio, con la rejilla de la
    // coleccion (VentaDeColeccion).  La coleccion se pide al abrirla.
    coleccion: List<QuestBridge.EnColeccion> = emptyList(),
    cargandoColeccion: Boolean = false,
    sobranCopias: Int = 0,
    sobranCreditos: Int = 0,
    onAbrirVenta: () -> Unit = {},
    onVender: (indice: Int, cuantas: Int) -> Unit = { _, _ -> },
    onVenderRepetidas: () -> Unit = {},
    /** Vender un lote: el monton o lo que se ve (decision 306). */
    onVenderLote: (Map<Int, Int>) -> Unit = {},
    /** Tras cambiar el arte de una carta (decision 307). */
    onArteCambiado: (cobrado: Int, quedan: Long) -> Unit = { _, _ -> },
) {
    var pestanya by remember { mutableIntStateOf(0) }
    // Vender va la ULTIMA, como en el escritorio, y Secret Lair puede no
    // estar (decision 209): su numero depende de eso.
    val hayLair = tienda?.hayLair != false
    // Jumpstart va la segunda (decision 446), junto a los sobres.
    val pestanyaVenta = if (hayLair) 7 else 6
    val vendiendo = pestanya == pestanyaVenta
    LaunchedEffect(vendiendo) {
        if (vendiendo) onAbrirVenta()
    }
    // Cuantos sobres por compra: se queda al cambiar de expansion o de pestanya.
    var cantidad by rememberSaveable { mutableIntStateOf(1) }
    var busqueda by remember { mutableStateOf("") }
    var soloSobrantes by remember { mutableStateOf(false) }
    val enVenta = remember(coleccion, busqueda, soloSobrantes) {
        filtrarColeccion(coleccion, busqueda, soloSobrantes)
    }
    // QUE PUEDE SALIR (decision 286): por encima de todo, como el sobre abierto.
    var queSale by remember { mutableStateOf<QuestBridge.Contenido?>(null) }
    val verMazo: (QuestBridge.Compra, Int) -> Unit = { que, i ->
        QuestBridge.cartasDelMazo(que, i) { queSale = it }
    }
    val abrirQueSale: (Int, Boolean) -> Unit = { i, colector ->
        QuestBridge.queSale(i, colector) { queSale = it }
    }
    // Un mazo de Commander cuesta lo que diez sobres: se pregunta antes
    // (principio 6), y no basta un toque al pasar el dedo por la lista.
    var mazoPorComprar by remember { mutableStateOf<QuestBridge.LoteEnVenta?>(null) }
    // LO QUE SE COMPRA DE UN TOQUE, SE PREGUNTA (decision 311).  Discord,
    // 11-10-2026: *"purchasing a card currently is done by a single tap. This
    // is risky as you can easily accidentally buy stuff"*.  Y no solo las
    // sueltas: un preconstruido, una caja o un Secret Lair se compraban igual.
    // Los sobres no pasan por aqui: se compran con su boton, no tocando la fila.
    var porConfirmar by remember { mutableStateOf<Pedido?>(null) }
    val preguntar: (QuestBridge.Compra, Int) -> Unit = { que, i ->
        val t = tienda
        val p = when (que) {
            QuestBridge.Compra.SUELTA -> t?.sueltas?.firstOrNull { it.indice == i }
                ?.let { Pedido(que, i, it.carta.nombre, it.precio) }
            QuestBridge.Compra.PRECON -> t?.precons?.firstOrNull { it.indice == i }
                ?.let { Pedido(que, i, it.nombre, it.precio) }
            QuestBridge.Compra.CAJA -> t?.cajas?.firstOrNull { it.indice == i }
                ?.let { Pedido(que, i, it.nombre, it.precio) }
            QuestBridge.Compra.SECRET_LAIR -> t?.let { Pedido(que, i, tr("Secret Lair sorpresa"), it.precioSecretLair) }
            QuestBridge.Compra.DROP -> t?.drops?.firstOrNull { it.indice == i }
                ?.let { Pedido(que, i, it.nombre, it.precio) }
            QuestBridge.Compra.JUMPSTART -> t?.jumpstarts?.firstOrNull { it.indice == i }
                ?.let { Pedido(que, i, it.nombre, it.precio) }
            else -> null
        }
        // Sin saber que es ni cuanto cuesta no se pregunta a ciegas: se deja
        // como estaba.
        if (p != null) porConfirmar = p else onComprar(que, i)
    }
    // Y se piden al abrir su pestanya, no con la tienda: ponerles precio cuesta
    // unos segundos en un movil.  Otra vez cada vez que cambia la tienda (tras
    // una compra cambian los creditos), sin borrar la lista mientras tanto.
    var mazos by remember { mutableStateOf<List<QuestBridge.LoteEnVenta>?>(null) }
    LaunchedEffect(pestanya == 4, tienda) {
        if (pestanya == 4 && tienda != null) QuestBridge.mazosCommander { mazos = it }
    }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        Column(Modifier.fillMaxSize()) {

            CabeceraDeModo(
                titulo = tr("Tienda"),
                subtitulo = if (cargando) tr("Montando el mostrador...")
                else if (vendiendo) tr("{0} de {1} cartas distintas", enVenta.size, coleccion.size)
                else tr("Lo que se compra con cr\u00e9ditos"),
                onVolver = onVolver,
            ) {
                // Mientras se monta el mostrador no se sabe: un "0" decia que
                // no tenias nada, justo antes de ensenyar lo que tienes.
                Pastilla(tr("Cr\u00e9ditos"), tienda?.creditos?.toString() ?: "\u2014")
            }

            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Secret Lair va la ultima: sin ella (una Quest limitada a unas
                // expansiones que no la traen, decision 209) las demas no se mueven.
                Opciones(
                    listOf(tr("Sobres"), tr("Jumpstart"), tr("Sueltas"), tr("Preconstruidos"), tr("Mazos de Commander"), tr("Cajas")) +
                        (if (hayLair) listOf(tr("Secret Lair")) else emptyList()) +
                        listOf(tr("Vender")),
                    pestanya,
                    Modifier,
                ) { pestanya = it }
                Spacer(Modifier.width(12.dp))
                CampoDeTexto(busqueda, Modifier.width(200.dp), tr("Buscar")) { busqueda = it }
                if (vendiendo) {
                    Spacer(Modifier.width(8.dp))
                    BotonPlano(
                        if (soloSobrantes) tr("Todas") else tr("Solo lo que sobra"),
                    ) { soloSobrantes = !soloSobrantes }
                }
            }

            Spacer(Modifier.height(10.dp))

            if (tienda == null) {
                Vacio(if (cargando) tr("Un momento...") else tr("No hay ninguna partida de Quest cargada."))
            } else {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (pestanya) {
                        0 -> Sobres(tienda, busqueda, comprando, cantidad, { cantidad = it },
                            onComprar, onComprarSobres,
                            onQueSale = { abrirQueSale(it, false) },
                            // A la carta, no solo a la pestanya: se busca ahi.
                            onIrASueltas = { nombre -> pestanya = 2; busqueda = nombre })
                        // Los sobres Jumpstart (decision 446): cada uno trae un
                        // tema al azar, que se descubre al abrirlo.
                        1 -> Lotes(tienda.jumpstarts, QuestBridge.Compra.JUMPSTART, busqueda, comprando, preguntar,
                            aviso = tr("Veinte cartas de un tema al azar, listas para barajar con otro sobre Jumpstart."))
                        2 -> Sueltas(tienda, busqueda, comprando, preguntar)
                        3 -> Lotes(tienda.precons, QuestBridge.Compra.PRECON, busqueda, comprando, preguntar,
                            onVerCartas = { verMazo(QuestBridge.Compra.PRECON, it.indice) })
                        // Los mazos de Commander (decision 287): con su comandante
                        // y lo que te falta, y buscables por el comandante.
                        4 -> if (mazos == null) Vacio(tr("Un momento...")) else Lotes(mazos.orEmpty(), QuestBridge.Compra.COMMANDER, busqueda, comprando, onComprar,
                            aviso = tr("El mazo de 100 cartas entero, listo para jugar, y todas sus cartas a tu colección.") +
                                if (tienda.comandanteAlMazo) " " + tr("En esta Quest el comandante va dentro del mazo.") else "",
                            detalleDe = { l ->
                                listOf(l.codigo, l.comandante, tr("{0} cartas", l.cartas), tr("{0} aún no las tienes", l.nuevas))
                                    .filter { it.isNotBlank() }.joinToString("  ·  ")
                            },
                            onElegir = { mazoPorComprar = it },
                            onVerCartas = { verMazo(QuestBridge.Compra.COMMANDER, it.indice) })
                        // Los sobres de tierras basicas van arriba (decision 314):
                        // se dice, que nadie busca tierras en "Cajas".
                        5 -> Lotes(tienda.cajas, QuestBridge.Compra.CAJA, busqueda, comprando, preguntar,
                            aviso = tr("Arriba, los sobres de tierras b\u00e1sicas: siete de un mismo tipo."))
                        pestanyaVenta -> VentaDeColeccion(
                            coleccion, enVenta, cargandoColeccion, onVender, onVenderRepetidas, sobranCopias, sobranCreditos,
                            Modifier.fillMaxSize(), onVenderLote, onArteCambiado, soloSobrantes = soloSobrantes,
                        )
                        else -> SecretLair(tienda, busqueda, comprando, preguntar)
                    }
                }
            }
        }

        abierto?.let { SobreAbierto(it, onCerrarSobre, if (comprando) null else onOtraVez) }
        queSale?.let { c ->
            QueSale(c, onVolver = { queSale = null }, onColector = { abrirQueSale(c.indice, it) })
        }
        mazoPorComprar?.let { l ->
            BackHandler { mazoPorComprar = null }
            Confirmacion(
                titulo = tr("¿Comprar {0}?", l.nombre),
                detalle = tr("{0} créditos por el mazo entero: {1} cartas, {2} de ellas aún no las tienes.",
                    l.precio, l.cartas, l.nuevas) +
                    if (tienda?.comandanteAlMazo == true) "\n\n" + tr("En esta Quest el comandante va dentro del mazo.") else "",
                aceptar = tr("Comprar"),
                onAceptar = {
                    mazoPorComprar = null
                    onComprar(QuestBridge.Compra.COMMANDER, l.indice)
                },
                onCancelar = { mazoPorComprar = null },
            )
        }
        porConfirmar?.let { p ->
            BackHandler { porConfirmar = null }
            Confirmacion(
                titulo = tr("\u00bfComprar {0}?", p.nombre),
                detalle = tr("{0} cr\u00e9ditos. Te quedar\u00e1n {1}.", p.precio,
                    maxOf(0L, (tienda?.creditos ?: 0L) - p.precio)),
                aceptar = tr("Comprar"),
                onAceptar = {
                    porConfirmar = null
                    onComprar(p.que, p.indice)
                },
                onCancelar = { porConfirmar = null },
            )
        }
    }
}

/** Lo que se va a comprar, para preguntarlo (decision 311). */
private data class Pedido(val que: QuestBridge.Compra, val indice: Int, val nombre: String, val precio: Int)

// ----------------------------------------------------------------------

@Composable
private fun Sobres(
    tienda: QuestBridge.Tienda,
    busqueda: String,
    comprando: Boolean,
    cantidad: Int,
    onCantidad: (Int) -> Unit,
    onComprar: (QuestBridge.Compra, Int) -> Unit,
    onComprarSobres: (QuestBridge.Compra, Int, Int) -> Unit,
    onQueSale: (Int) -> Unit = {},
    onIrASueltas: (String) -> Unit = {},
) {
    // ¿EN QUE SOBRE SALE UNA CARTA? (decision 286).  Escribes, sugiere las que
    // salen en algun sobre de la tienda y, al elegir una, la lista se queda con
    // sus sobres: primero el mas barato para conseguirla.
    var texto by rememberSaveable { mutableStateOf("") }
    var nombres by remember { mutableStateOf<List<Pair<String, String>>?>(null) }
    var donde by remember { mutableStateOf<QuestBridge.Donde?>(null) }
    val sugerencias = remember(texto, nombres, donde) {
        val q = texto.trim().lowercase()
        val todos = nombres
        if (donde != null || todos == null || q.length < 2) emptyList()
        else {
            val empiezan = ArrayList<Pair<String, String>>()
            val contienen = ArrayList<Pair<String, String>>()
            for (p in todos) {
                val en = p.first.lowercase()
                val tr = p.second.lowercase()
                if (en.startsWith(q) || tr.startsWith(q)) empiezan.add(p)
                else if (en.contains(q) || tr.contains(q)) contienen.add(p)
                if (empiezan.size >= 8) break
            }
            (empiezan + contienen).take(8)
        }
    }
    val origenPor = remember(donde) { donde?.origenes?.associateBy { it.indice } ?: emptyMap() }
    val visibles = remember(tienda.ediciones, busqueda, donde) {
        val base = donde?.let { d -> d.origenes.mapNotNull { o -> tienda.ediciones.getOrNull(o.indice) } }
            ?: tienda.ediciones
        if (busqueda.isBlank()) base
        else base.filter {
            it.nombre.contains(busqueda, ignoreCase = true) ||
                it.codigo.contains(busqueda, ignoreCase = true)
        }
    }
    val estrecha = LocalPantallaEstrecha.current
    val foco = androidx.compose.ui.platform.LocalFocusManager.current
    val elegir: (String, String) -> Unit = { en, traducido ->
        texto = traducido
        // Fuera el teclado: lo que viene ahora (donde sale) se lee, no se escribe.
        foco.clearFocus()
        QuestBridge.dondeSale(en) { donde = it }
    }
    Column(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 2.dp)) {
        // ⚠️ En horizontal el teclado tapa todo lo que hay debajo del campo:
        // las sugerencias van A SU LADO, en una tira que se desliza, que queda
        // por encima del teclado.  De pie hay sitio debajo y van en lista.
        Row(verticalAlignment = Alignment.CenterVertically) {
            CampoDeTexto(texto, Modifier.width(300.dp), tr("\u00bfEn qu\u00e9 sobre sale una carta?")) {
                texto = it
                if (donde != null) donde = null
                if (nombres == null) QuestBridge.nombresEnSobres { l -> nombres = l }
            }
            if (!estrecha && sugerencias.isNotEmpty()) {
                Spacer(Modifier.width(10.dp))
                Row(
                    Modifier.weight(1f).horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for ((en, traducido) in sugerencias) {
                        Chip(traducido, false) { elegir(en, traducido) }
                    }
                }
            }
        }
        if (estrecha && sugerencias.isNotEmpty()) {
            Column(
                Modifier.fillMaxWidth().padding(top = 2.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Neo.Panel)
                    .border(1.dp, Neo.Acento, RoundedCornerShape(8.dp)),
            ) {
                for ((en, traducido) in sugerencias) {
                    Text(
                        if (traducido == en) en else "$traducido  \u00b7  $en",
                        color = Neo.Texto,
                        style = TextStyle(fontSize = 13.sp),
                        maxLines = 1,
                        modifier = Modifier.fillMaxWidth()
                            .clickable { elegir(en, traducido) }
                            .padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                }
            }
        }
        donde?.let { d -> CartelDeDondeSale(d, tienda, onQuitar = { donde = null; texto = "" }, onIrASueltas) }
    }
    if (visibles.isEmpty()) {
        if (donde == null) Vacio(tr("Ninguna expansi\u00f3n con ese nombre."))
        return@Column
    }
    // CUANTOS SOBRES POR COMPRA (Discord, 09-10-2026: "add an option to buy
    // multiple packs at once").  Uno arriba para toda la lista: es como
    // compras, no que compras.  Decision 279.
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(tr("Sobres por compra"), color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
        Spacer(Modifier.width(10.dp))
        BotonPlano("\u2212", habilitado = cantidad > 1) { onCantidad(cantidad - 1) }
        Text("\u00d7" + cantidad, color = Neo.Texto, style = TextStyle(fontSize = 15.sp),
            modifier = Modifier.padding(horizontal = 10.dp))
        BotonPlano("+", habilitado = cantidad < MAX_SOBRES) { onCantidad(cantidad + 1) }
    }
    LazyColumn(
        Modifier.weight(1f).fillMaxWidth(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(visibles.size) { i ->
            val e = visibles[i]
            val total = e.precio * cantidad
            val llega = tienda.creditos >= total
            val origen = origenPor[e.indice]
            FilaDeLista(
                titulo = e.nombre + "  (" + e.codigo + ")",
                // Con una carta buscada: cada cuanto sale AQUI y lo que cuesta
                // de media una copia, que es por lo que esta ordenada la lista.
                detalle = listOfNotNull(
                    e.anyo.ifBlank { null },
                    origen?.let { unaDeCada(it.unaDeCada) },
                    origen?.let { tr("\u2248 {0} cr. por copia", it.costePorCopia) },
                ).joinToString("  \u00b7  "),
                valor = tr("{0} cr.", total),
                apagada = !llega || comprando,
                resaltada = origen != null && i == 0,
            ) {
                Spacer(Modifier.height(8.dp))
                FilaQueSalta {
                    BotonPlano(
                        if (cantidad == 1) tr("Comprar sobre") else tr("Comprar {0} sobres", cantidad),
                        habilitado = llega && !comprando,
                    ) { onComprarSobres(QuestBridge.Compra.SOBRE, e.indice, cantidad) }

                    // Antes de comprar, que es cuando se decide (decision 286).
                    BotonPlano(tr("Qu\u00e9 puede salir")) { onQueSale(e.indice) }

                    // El de COLECTOR solo sale si la expansion tiene hojas de
                    // arte especial de verdad.  Sin ellas seria un sobre normal
                    // mas caro, que es exactamente el timo que no queremos.
                    //
                    // Y con los mismos "sobres por compra" que el normal
                    // (Discord, 11-10-2026: "was there a reason that same
                    // system couldn't be added to the collector variants?").
                    // Decision 305.
                    if (e.colector) {
                        val totalColector = e.precioColector * cantidad
                        BotonPlano(
                            if (cantidad == 1) tr("Colector  -  {0} cr.", e.precioColector)
                            else tr("{0} de colector  -  {1} cr.", cantidad, totalColector),
                            habilitado = tienda.creditos >= totalColector && !comprando,
                        ) { onComprarSobres(QuestBridge.Compra.COLECTOR, e.indice, cantidad) }
                    }
                }
                if (e.colector) {
                    Text(
                        tr("Trae una de cada: {0}. La rara, en foil.", e.hojasDeArte),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 10.sp),
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
    }
    }
}

/** "1 de cada 137" / "En todos los sobres". */
/** Lo que mide cada rejilla de la tienda al pellizcarla (decision 433). */
private const val ZOOM_SUELTAS = "questShopSinglesZoom"
private const val ZOOM_QUE_SALE = "questShopPreviewZoom"

private fun unaDeCada(n: Int): String =
    if (n <= 1) tr("En todos los sobres") else tr("1 de cada {0}", n)

/**
 * Donde sale la carta buscada: en cuantos sobres, el mas barato para
 * conseguirla, si tambien sale en un colector y si esta en el mostrador de
 * sueltas (comprarla ahi suele ser mas barato que buscarla a sobres, y el que
 * empieza no lo sabe).
 */
@Composable
private fun CartelDeDondeSale(
    d: QuestBridge.Donde,
    tienda: QuestBridge.Tienda,
    onQuitar: () -> Unit,
    onIrASueltas: (String) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(top = 8.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Neo.Panel)
            .border(1.dp, Neo.Acento, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        d.cara?.let {
            CartaTocable(it, Modifier.width(64.dp))
            Spacer(Modifier.width(10.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                when (d.origenes.size) {
                    0 -> tr("{0} no sale en ning\u00fan sobre de esta tienda", d.traducido)
                    1 -> tr("{0} sale en 1 sobre de esta tienda", d.traducido)
                    else -> tr("{0} sale en {1} sobres de esta tienda", d.traducido, d.origenes.size)
                },
                color = Neo.Texto,
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold),
            )
            d.origenes.firstOrNull()?.let { o ->
                tienda.ediciones.getOrNull(o.indice)?.let { e ->
                    Text(
                        tr("Lo m\u00e1s barato: {0} \u00b7 {1} \u00b7 \u2248 {2} cr\u00e9ditos por copia",
                            e.nombre, unaDeCada(o.unaDeCada), o.costePorCopia),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 12.sp),
                    )
                }
            }
            if (d.colectores.isNotEmpty()) {
                Text(
                    tr("Tambi\u00e9n en el sobre de colector de: {0}", d.colectores.joinToString(", ")),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 12.sp),
                )
            }
            d.precioSuelta?.let {
                Text(
                    tr("Est\u00e1 en el mostrador de cartas sueltas: {0} cr\u00e9ditos", it),
                    color = Neo.Valido,
                    style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                )
            }
            if (d.origenes.isEmpty() && d.limitada) {
                Text(
                    tr("Tu Quest solo vende las expansiones que elegiste."),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 12.sp),
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Column(horizontalAlignment = Alignment.End) {
            if (d.precioSuelta != null) {
                BotonPlano(tr("Ir a sueltas")) { onIrASueltas(d.traducido) }
                Spacer(Modifier.height(6.dp))
            }
            BotonPlano(tr("Quitar")) { onQuitar() }
        }
    }
}

/**
 * QUE PUEDE SALIR en un sobre (decision 286), antes de comprarlo: las cartas
 * por rareza, cada cuanto sale cada una y cuantas trae un sobre de cada rareza,
 * cuales tienes ya (borde verde y "✓ 2") y un filtro Me faltan / Las tengo.
 * Mantener pulsado amplia y se desliza a las demas.  Lo calcula
 * `PackContents` del escritorio, que vigila `packcheck` abriendo sobres.
 */
@Composable
internal fun QueSale(
    c: QuestBridge.Contenido,
    onVolver: () -> Unit,
    onColector: (Boolean) -> Unit,
) {
    var buscar by remember(c.indice) { mutableStateOf("") }
    var filtro by remember(c.indice) { mutableIntStateOf(0) }
    // LOS FILTROS DE LA ENCICLOPEDIA (decision 310): color o identidad, rareza,
    // coste y tipo.  Discord, 11-10-2026: *"say if we are building a black/red
    // deck we could filter by those to better see whats possible from what
    // set"*.  Se quedan al cambiar a colector: es la misma pregunta.
    var verFiltros by remember { mutableStateOf(false) }
    var colores by remember { mutableIntStateOf(0) }
    var porIdentidad by remember { mutableStateOf(true) }
    var rarezasF by remember { mutableStateOf(emptySet<forge.card.CardRarity>()) }
    var costes by remember { mutableStateOf(emptySet<Int>()) }
    var tiposF by remember { mutableStateOf(emptySet<forge.card.CardType.CoreType>()) }
    val activos = listOf(colores != 0, rarezasF.isNotEmpty(), costes.isNotEmpty(), tiposF.isNotEmpty()).count { it }
    val base = remember(c, buscar, colores, porIdentidad, rarezasF, costes, tiposF) {
        val q = buscar.trim().lowercase()
        c.cartas.filter { p ->
            (q.isEmpty() || p.buscable.contains(q)) &&
                // Dentro de un grupo se suma (rojo O negro), entre grupos se
                // exige (rojo Y criatura): como la enciclopedia.
                (colores == 0 || ((if (porIdentidad) p.carta.colores else p.color) and colores) != 0) &&
                (rarezasF.isEmpty() || p.rarezaReal in rarezasF) &&
                (costes.isEmpty() || minOf(p.cmc, 7) in costes) &&
                (tiposF.isEmpty() || p.tipos.any { it in tiposF })
        }
    }
    val visibles = remember(base, filtro) {
        when (filtro) {
            1 -> base.filter { it.tengo == 0 }
            2 -> base.filter { it.tengo > 0 }
            else -> base
        }
    }
    val cartas = remember(visibles) { visibles.map { it.carta } }
    val rarezas = listOf(tr("M\u00edticas"), tr("Raras"), tr("Infrecuentes"), tr("Comunes"),
        tr("Especiales"), tr("Tierras b\u00e1sicas"), tr("Otras"))
    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = if (c.mazo) forge.neo.NeoText.get("shop.deckPreview.title", c.nombre)
                else if (c.colector) tr("Qu\u00e9 puede salir \u00b7 {0} \u00b7 colector", c.nombre)
                else tr("Qu\u00e9 puede salir \u00b7 {0}", c.nombre),
                subtitulo = if (c.mazo) forge.neo.NeoText.get("shop.deckPreview.detail",
                    c.porSobre, c.cartas.size, c.cartas.count { it.tengo > 0 })
                else tr("Pueden salir {0} cartas distintas \u00b7 cada sobre trae {1} \u00b7 ya tienes {2}",
                    c.cartas.size, c.porSobre, c.cartas.count { it.tengo > 0 }),
                onVolver = onVolver,
            )
            FilaQueSaltaFila(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), alFinal = false) {
                CampoDeTexto(buscar, Modifier.width(220.dp),
                    if (c.mazo) forge.neo.NeoText.get("shop.deckPreview.search") else tr("Buscar en este sobre")) { buscar = it }
                if (c.hayColector) {
                    Opciones(listOf(tr("Sobre normal"), tr("De colector")), if (c.colector) 1 else 0) {
                        if ((it == 1) != c.colector) onColector(it == 1)
                    }
                }
                Opciones(
                    listOf(
                        tr("Todas ({0})", base.size),
                        tr("Me faltan ({0})", base.count { it.tengo == 0 }),
                        tr("Las tengo ({0})", base.count { it.tengo > 0 }),
                    ),
                    filtro,
                ) { filtro = it }
                BotonPlano(
                    (if (verFiltros) tr("Filtros \u25b4") else tr("Filtros \u25be")) +
                        (if (activos > 0) " ($activos)" else ""),
                ) { verFiltros = !verFiltros }
            }
            if (verFiltros) {
                Column(
                    Modifier
                        .padding(horizontal = 20.dp, vertical = 4.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Neo.Panel.copy(alpha = 0.5f))
                        // Con tope: en un movil los filtros abiertos no pueden
                        // comerse la rejilla entera (como la enciclopedia).
                        .heightIn(max = 190.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilaQueSalta {
                        Mana.ORDEN.forEach { m ->
                            ChipDeColor(m, (colores and m) != 0) { colores = colores xor m }
                        }
                        Chip(if (porIdentidad) tr("Identidad de color") else tr("Color de la carta"), porIdentidad) {
                            porIdentidad = !porIdentidad
                        }
                        BotonPlano(tr("Quitar filtros"), habilitado = activos > 0) {
                            colores = 0; rarezasF = emptySet(); costes = emptySet(); tiposF = emptySet()
                        }
                    }
                    FilaQueSalta {
                        EtiquetaDeFiltro(tr("Rareza"))
                        RAREZAS_DEL_FILTRO.forEach { (letra, rareza) ->
                            Chip(letra, rareza in rarezasF, colorDeRareza(rareza)) {
                                rarezasF = if (rareza in rarezasF) rarezasF - rareza else rarezasF + rareza
                            }
                        }
                        EtiquetaDeFiltro(tr("Coste"))
                        for (cmc in 0..7) {
                            Chip(if (cmc == 7) "7+" else cmc.toString(), cmc in costes) {
                                costes = if (cmc in costes) costes - cmc else costes + cmc
                            }
                        }
                    }
                    FilaQueSalta {
                        EtiquetaDeFiltro(tr("Tipo"))
                        TIPOS_DEL_FILTRO.forEach { tipo ->
                            Chip(tipo.translatedName, tipo in tiposF) {
                                tiposF = if (tipo in tiposF) tiposF - tipo else tiposF + tipo
                            }
                        }
                    }
                }
            }
            if (visibles.isEmpty()) {
                Vacio(tr("Ninguna carta coincide."))
            } else {
                // Pellizcar acerca o aleja (decision 433), como las sueltas.
                val zoom = rememberZoomDeRejilla(ZOOM_QUE_SALE, 96f)
                RejillaDeCartas(
                    cartas = cartas,
                    modifier = Modifier.weight(1f).pellizcoDeRejilla(zoom),
                    ancho = zoom.dp,
                    resaltada = { visibles[it].tengo > 0 },
                    rotulo = { if (c.mazo) "\u00d7" + visibles[it].copias else unaDeCada(visibles[it].unaDeCada) },
                    detalle = { val n = visibles[it].tengo; if (n > 0) "\u2713 $n" else "" },
                    cabecera = { i ->
                        val r = visibles[i].rareza
                        if (i > 0 && visibles[i - 1].rareza == r) null
                        else {
                            val per = c.porRareza[r] ?: 0.0
                            val cuantas = if (c.mazo) "\u00d7" + Math.round(per)
                            else if (per >= 0.95) tr("\u2248 {0} por sobre", Math.round(per))
                            else tr("\u2248 1 de cada {0} sobres trae una", Math.max(1L, Math.round(1.0 / per)))
                            rarezas.getOrElse(r) { rarezas.last() }.uppercase() + "  \u00b7  " +
                                visibles.count { it.rareza == r } + "     " + cuantas
                        }
                    },
                )
            }
        }
    }
}

/** El rotulo de un grupo de filtros ("Rareza", "Coste"), como en la enciclopedia. */
@Composable
private fun EtiquetaDeFiltro(texto: String) {
    Text(
        texto,
        color = Neo.TextoSuave,
        style = TextStyle(fontSize = 11.sp),
        modifier = Modifier.padding(top = 5.dp),
    )
}

/** Tope de sobres por compra: una caja son 36, y eso ya esta en Cajas. */
private const val MAX_SOBRES = 24

@Composable
private fun Sueltas(
    tienda: QuestBridge.Tienda,
    busqueda: String,
    comprando: Boolean,
    onComprar: (QuestBridge.Compra, Int) -> Unit,
) {
    // COLORES Y ORDEN (decision 477; itch.io, 23-10-2026: "a way to sort
    // cards in the Singles shop"; Ana: y el selector de colores del editor).
    // El orden se recuerda, con la misma clave que el escritorio.
    var colores by remember { mutableIntStateOf(0) }
    var incoloras by remember { mutableStateOf(false) }
    var multicolor by remember { mutableStateOf(false) }
    var orden by remember { mutableIntStateOf(Ajustes.leerInt(ORDEN_SUELTAS, 0).coerceIn(0, 4)) }
    val porColor = remember(tienda.sueltas, colores, incoloras, multicolor) {
        tienda.sueltas.filter { e ->
            val id = e.carta.colores
            (colores == 0 && !incoloras && !multicolor) ||
                (id and colores) != 0 ||
                (incoloras && id == 0) ||
                (multicolor && Integer.bitCount(id) > 1)
        }
    }
    val ordenadas = remember(porColor, orden) {
        val nombre = compareBy<QuestBridge.EnVenta> { it.carta.nombre.lowercase() }
        when (orden) {
            1 -> porColor.sortedWith(compareBy<QuestBridge.EnVenta> { it.precio }.then(nombre))
            2 -> porColor.sortedWith(compareByDescending<QuestBridge.EnVenta> { it.precio }.then(nombre))
            3 -> porColor.sortedWith(compareBy<QuestBridge.EnVenta> { it.cmc }.then(nombre))
            4 -> porColor.sortedWith(compareByDescending<QuestBridge.EnVenta> { it.rareza }.then(nombre))
            else -> porColor
        }
    }
    Column(Modifier.fillMaxSize()) {
    Row(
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
        Text(forge.neo.NeoText.get("sort.caption"), color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp),
            modifier = Modifier.padding(end = 6.dp))
        listOf("sort.wantedFirst", "sort.priceLow", "sort.priceHigh", "sort.manaValue", "sort.rarity")
            .forEachIndexed { i, clave ->
                ChipTexto(forge.neo.NeoText.get(clave), orden == i) {
                    orden = i
                    Ajustes.escribirInt(ORDEN_SUELTAS, i)
                }
                Spacer(Modifier.width(4.dp))
            }
    }
    SueltasRejilla(tienda, ordenadas, busqueda, comprando, onComprar)
    }
}

/** La clave del orden de las sueltas: la misma que el escritorio (`QuestShopScreen.SINGLES_SORT`). */
private const val ORDEN_SUELTAS = "quest.singlesSort"

@Composable
private fun SueltasRejilla(
    tienda: QuestBridge.Tienda,
    lista: List<QuestBridge.EnVenta>,
    busqueda: String,
    comprando: Boolean,
    onComprar: (QuestBridge.Compra, Int) -> Unit,
) {
    val visibles = remember(lista, busqueda) {
        if (busqueda.isBlank()) lista
        // Tambien por el TIPO y el TEXTO (Discord, 16-10-2026: *"deathtouch"
        // or "flash" ... so we can build the deck around the types, even if we
        // dont know the name of the card"*), como el constructor (decision 382).
        else {
            // Cada palabra en cualquier sitio, en el orden que sea (decision 397).
            val palabras = forge.neo.deck.SearchTerms.parse(busqueda)
            lista.filter {
                forge.neo.deck.SearchTerms.allIn(palabras, it.carta.nombre.lowercase(),
                    it.carta.tipo.lowercase(), it.carta.texto.lowercase(),
                    it.carta.palabras.joinToString(" ") { p -> p.titulo }.lowercase())
            }
        }
    }
    if (visibles.isEmpty()) {
        Vacio(
            if (tienda.sueltas.isEmpty()) {
                tr("Hoy no hay cartas sueltas. El mostrador se repone y crece con tu nivel.")
            } else {
                tr("Ninguna carta con ese nombre.")
            }
        )
        return
    }
    val serie = remember(visibles) { visibles.map { it.carta } }
    // PELLIZCAR acerca o aleja las cartas (decision 433; Discord, 19-10-2026:
    // *"make the following cards displays zoom able just like we have now when
    // viewing decks: The shop - Singles, Sell, and Packs"*).  Las piezas de las
    // rejillas del editor (decision 371), y se recuerda.
    val zoom = rememberZoomDeRejilla(ZOOM_SUELTAS, 118f)
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = zoom.dp),
        contentPadding = PaddingValues(20.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize().pellizcoDeRejilla(zoom),
    ) {
        items(visibles.size) { i ->
            val c = visibles[i]
            CartaTocable(
                carta = c.carta,
                // "Nueva": no tienes ninguna con este nombre (decision 255); y si
                // ya la tienes, cuantas (decision 372), con el texto del jar.
                rotulo = when {
                    // Te falta en un mazo (decision 377): lo primero que se lee.
                    c.paraTuMazo -> "★ " + forge.neo.NeoText.get("shop.wanted")
                    c.nueva -> "✦ " + tr("Nueva")
                    c.tienes > 0 -> forge.neo.NeoText.get("shop.owned", c.tienes)
                    else -> ""
                },
                detalle = tr("{0} cr.", c.precio),
                apagada = !c.puedoPagar || comprando,
                serie = serie,
                enSerie = i,
                // COMPRAR DESDE LA CARTA AMPLIADA (decision 667; Discord,
                // 11-11-2026: «a buy button in the shop when looking at card
                // details»): se pasa de carta deslizando y se compra la que se
                // mira, sin salir a buscarla.  Pregunta antes, como el toque.
                accionPara = { k ->
                    visibles.getOrNull(k)?.takeIf { it.puedoPagar && !comprando }?.let { e ->
                        (tr("Comprar") + " · " + tr("{0} cr.", e.precio)) to
                            { onComprar(QuestBridge.Compra.SUELTA, e.indice) }
                    }
                },
                onTocar = { onComprar(QuestBridge.Compra.SUELTA, c.indice) },
            )
        }
    }
}

@Composable
private fun Lotes(
    lotes: List<QuestBridge.LoteEnVenta>,
    que: QuestBridge.Compra,
    busqueda: String,
    comprando: Boolean,
    onComprar: (QuestBridge.Compra, Int) -> Unit,
    /** Una linea encima de la lista, o nada. */
    aviso: String = "",
    detalleDe: (QuestBridge.LoteEnVenta) -> String = { it.detalle },
    /** Si se da, tocar elige (para preguntar) en vez de comprar directamente. */
    onElegir: ((QuestBridge.LoteEnVenta) -> Unit)? = null,
    /** "Ver las cartas" de un mazo, o nada (decision 531, Discord 27-10-2026). */
    onVerCartas: ((QuestBridge.LoteEnVenta) -> Unit)? = null,
) {
    val visibles = remember(lotes, busqueda) {
        if (busqueda.isBlank()) lotes
        // Por el comandante tambien: "Atraxa" encuentra su mazo (decision 287).
        else lotes.filter {
            it.nombre.contains(busqueda, ignoreCase = true) || it.comandante.contains(busqueda, ignoreCase = true) ||
                it.codigo.equals(busqueda.trim(), ignoreCase = true)
        }
    }
    if (visibles.isEmpty()) {
        Vacio(tr("Hoy no hay nada de esto en el mostrador."))
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (aviso.isNotBlank()) {
            item {
                Text(aviso, color = Neo.TextoSuave, style = TextStyle(fontSize = 12.sp))
            }
        }
        items(visibles.size) { i ->
            val l = visibles[i]
            Row(verticalAlignment = Alignment.CenterVertically) {
                l.cara?.let {
                    CartaTocable(it, Modifier.width(96.dp))
                    Spacer(Modifier.width(12.dp))
                }
                FilaDeLista(
                    titulo = l.nombre,
                    detalle = detalleDe(l),
                    valor = tr("{0} cr.", l.precio),
                    apagada = !l.puedoPagar || comprando,
                    onTocar = { if (onElegir != null) onElegir(l) else onComprar(que, l.indice) },
                ) {
                    // Si ya lo has comprado, cuantas veces (decision 552).
                    if (l.compradas > 0) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            forge.neo.NeoText.get("shop.bought", l.compradas),
                            color = Neo.Acento,
                            style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                            modifier = Modifier
                                .border(1.dp, Neo.Acento, RoundedCornerShape(50))
                                .padding(horizontal = 8.dp, vertical = 1.dp),
                        )
                    }
                    if (onVerCartas != null) {
                        Spacer(Modifier.height(6.dp))
                        BotonPlano(forge.neo.NeoText.get("shop.deckPreview")) { onVerCartas(l) }
                    }
                }
            }
        }
    }
}

@Composable
private fun SecretLair(
    tienda: QuestBridge.Tienda,
    busqueda: String,
    comprando: Boolean,
    onComprar: (QuestBridge.Compra, Int) -> Unit,
) {
    val visibles = remember(tienda.drops, busqueda) {
        if (busqueda.isBlank()) tienda.drops
        else tienda.drops.filter { it.nombre.contains(busqueda, ignoreCase = true) }
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            FilaDeLista(
                titulo = tr("Secret Lair sorpresa"),
                // El criterio: una carta entra si TODAS sus impresiones estan
                // en Secret Lair.  O sea los cruces con otras marcas, que no
                // salen en ningun sobre - que es justo el hueco que esto tapa.
                detalle = tr("Dos cartas al azar de las que no salen en ning\u00fan otro sitio."),
                valor = tr("{0} cr.", tienda.precioSecretLair),
                apagada = !tienda.puedoPagarSecretLair || comprando,
                onTocar = { onComprar(QuestBridge.Compra.SECRET_LAIR, 0) },
            )
        }
        if (visibles.isNotEmpty()) {
            item {
                Text(
                    tr("Drops con nombre"),
                    style = MaterialTheme.typography.titleMedium,
                    color = Neo.Texto,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Text(
                    tr("Aqu\u00ed las cartas se ven ANTES de pagar: no hay sorpresa que guardar."),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 11.sp),
                )
            }
        }
        items(visibles.size) { i ->
            val d = visibles[i]
            FilaDeLista(
                titulo = d.nombre,
                detalle = tr("{0} cartas exclusivas", d.cartas.size),
                valor = tr("{0} cr.", d.precio),
                apagada = !d.puedoPagar || comprando,
                onTocar = { onComprar(QuestBridge.Compra.DROP, d.indice) },
            ) {
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    // Se ven seis; ampliada se pasa por TODAS las del lote.
                    d.cartas.take(6).forEachIndexed { k, c ->
                        CartaTocable(c, Modifier.width(78.dp), serie = d.cartas, enSerie = k)
                    }
                }
            }
        }
    }
}

// ----------------------------------------------------------------------

/**
 * EL SOBRE, ABIERTO.
 *
 * Ocupa la pantalla entera a proposito: abrir un sobre es el momento del modo,
 * y verlo en una esquina lo convierte en un recibo.  Las **nuevas** se marcan,
 * que es la mitad de la gracia.
 */

