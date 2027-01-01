package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * EL DIALOGO DE "ELIGE N DE ESTA LISTA".
 *
 * Es la pieza que separa MIRAR una partida de JUGARLA, y la razon es de
 * cobertura, no de estetica: los metodos genericos de `IGuiGame` cubren la
 * inmensa mayoria de las interacciones raras de las 33.239 cartas.  Con un
 * dialogo decente aqui, **ninguna carta puede bloquear la partida** aunque no
 * tenga una interfaz hecha a medida.  Es la estrategia del las notas de diseño del
 * escritorio (su seccion 8) y vale igual aqui.
 *
 * Tres decisiones que se ven en el codigo y conviene entender:
 *
 * 1. **No conoce ni un tipo del motor.**  Recibe [Opcion], que es una etiqueta
 *    y opcionalmente el retrato de una carta.  Ver [Pregunta].
 *
 * 2. **Si son cartas, se pintan como cartas.**  Elegir por imagen es mas
 *    rapido que leer una columna de nombres, y en una tablet el dedo tiene
 *    donde caer.  Es el principio "la carta es la protagonista" de la seccion
 *    6 del escritorio.
 *
 * 3. **El orden de los toques ES la respuesta.**  Cuando se puede elegir mas
 *    de una, lo elegido se guarda en el orden en que se toca y cada carta
 *    ensenya su numero.  Eso convierte el mismo dialogo en el de `order()`
 *    - colocar cartas encima de tu biblioteca, repartir danyo entre
 *    bloqueadores - sin una linea de mas.
 *
 * Lo que NO hace, a proposito: contestarse solo con un toque cuando solo hay
 * que elegir una.  Se toca para marcar y se pulsa Aceptar, siempre.  Ahorra un
 * toque de cada dos, pero un roce en la pantalla equivocada sacrificaria tu
 * comandante sin preguntar, y eso no se puede deshacer.
 */
@Composable
fun PromptDialog(
    pregunta: Pregunta?,
    /** Si el jugador ha apartado el dialogo para mirar la mesa (MatchHub.mirandoMesa). */
    mirando: Boolean = false,
    /** null = este dialogo no ofrece "Ver la mesa". */
    onMirar: ((Boolean) -> Unit)? = null,
    /**
     * Si la ventana se queda quieta al abrirse el teclado
     * ([VentanaQuietaConTeclado]).  Solo la Aventura lo apaga: ver alli.
     */
    ventanaQuieta: Boolean = true,
    onResponder: (Respuesta) -> Unit,
) {
    if (pregunta == null) return

    // Nace detras de la entrada de un comandante: espera a que acabe (decision 882).  Una
    // que ya se veia no se quita nunca: perderia lo marcado.
    var yaVista by remember(pregunta) { mutableStateOf(false) }
    if (!yaVista) {
        if (EntradaComandante.tapa) return
        androidx.compose.runtime.SideEffect { yaVista = true }
    }

    // MIRANDO LA MESA: la pastilla para volver (y el Atras del sistema, que
    // hace lo mismo), y el dialogo SIGUE COMPUESTO pero en una caja de tamanyo
    // cero y recortada: no se ve, no recibe toques - el dedo llega a la mesa de
    // debajo - y conserva lo que llevaras marcado.  Sacarlo de la composicion
    // con un `return` perdia las casillas marcadas: visto en el emulador,
    // "1 de 1" volvia como "0 de 1".
    val mirandoAhora = mirando && onMirar != null

    // ⚠️ CON EL TECLADO, LA VENTANA QUIETA (decision 318).  Este dialogo se
    // pinta en la ventana de la Activity, no en un `Dialog`, y se movia DOS
    // veces: Android desplazaba la ventana para ensenyar el campo y el
    // `imePadding` de abajo subia el panel.  "Cuanto vale X" salia por arriba
    // con la caja en una raya y Aceptar y Cancelar sin letra - y el teclado se
    // abre solo, el campo pide el foco.  Mirando la mesa no hay campo a la
    // vista, asi que la ventana vuelve a desplazarse como siempre.
    if (ventanaQuieta && !mirandoAhora) VentanaQuietaConTeclado()

    if (mirandoAhora) {
        BackHandler { onMirar!!(false) }
        Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing)) {
            PastillaDeMirar(
                tr("Volver a la pregunta"), activa = true,
                Modifier.align(Alignment.TopCenter).padding(top = 52.dp),
            ) { onMirar!!(false) }
        }
    }

    val entrada by animateFloatAsState(
        targetValue = 1f,
        animationSpec = tween(180),
        label = "dialogo",
    )

    BoxWithConstraints(
        if (mirandoAhora) Modifier.size(0.dp).clipToBounds() else Modifier
            .fillMaxSize()
            // El teclado se come la mitad de abajo de la pantalla, y ahi es
            // donde estan Aceptar y Cancelar.  Sin esto, el dialogo de escribir
            // un numero se contesta a ciegas: escribes y no ves donde pulsar.
            .imePadding()
            .background(Neo.Mesa.copy(alpha = 0.88f))
            // Se traga los toques.  Sin esto, tocar "fuera" del dialogo llega a
            // la mesa de detras y el jugador acaba jugando cartas sin querer
            // mientras contesta una pregunta.  Y NO cierra: una pregunta del
            // motor no se puede esquivar, hay un hilo esperandola.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = cerrarTeclado(),
            ),
        contentAlignment = Alignment.Center,
    ) {
        // ⚠️ CUANTO HUECO QUEDA DE VERDAD, medido DESPUES del `imePadding`.
        //
        // Con el teclado abierto en un movil en horizontal quedan ~137 dp, y
        // los rellenos de tablet (24 fuera + 18 dentro) se comen 84 de esos:
        // al panel le sobraban 53 dp para titulo, ayuda, caja y botonera, asi
        // que **se salia por arriba de la pantalla** y lo unico visible era el
        // borde de abajo.  Visto en el emulador (21-09-2026).  Apretado, el
        // dialogo se queda en lo que hay que leer y lo que hay que pulsar.
        // (Lo de salirse por arriba era sobre todo la ventana desplazada, que
        // lo arregla `VentanaQuietaConTeclado`, decision 318; lo que cabe en
        // el hueco sigue siendo cosa de esto.)
        val apretado = maxHeight < 260.dp
        // En un movil, los rellenos de tablet (24 + 18 por lado) eran 84 dp de
        // 411 que no pintaban nada: justo lo que les faltaba a las cartas.
        val corta = LocalPantallaCorta.current
        val fuera = if (apretado) 8.dp else if (corta) 12.dp else 24.dp
        val dentro = if (apretado) 10.dp else if (corta) 12.dp else 18.dp
        Box(
            Modifier
                .alpha(entrada)
                .scale(0.97f + 0.03f * entrada)
                // Con la pastilla de "ver la mesa" encima, el panel baja lo
                // justo para no quedar debajo de ella cuando llena el alto.
                .padding(start = fuera, end = fuera, bottom = fuera,
                    top = fuera + if (onMirar != null && !apretado) 34.dp else 0.dp)
                // El banquillo, a todo lo ancho: cuantas mas cartas por fila, menos
                // desplazarse (decision 610).
                .widthIn(max = if (pregunta is Pregunta.Banquillo) 1600.dp else 900.dp)
                .fillMaxWidth()
                // NO se estira a lo alto: el panel mide lo que mida su
                // contenido, hasta llenar la pantalla si hace falta.  Con un
                // alto fijo, un "si o no" salia como un panel de pantalla
                // completa con dos botones perdidos abajo del todo, que ademas
                // deja el dedo lejos de lo que acaba de leer.
                .clip(RoundedCornerShape(14.dp))
                .background(Neo.Panel)
                .border(1.dp, Neo.Acento.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                .padding(dentro),
        ) {
            when (pregunta) {
                is Pregunta.Elegir -> Elegir(pregunta, apretado, onResponder)
                is Pregunta.Escribir -> Escribir(pregunta, apretado, onResponder)
                is Pregunta.Repartir -> RepartoDialog(pregunta, onResponder)
                is Pregunta.Banquillo -> BanquilloDialog(pregunta, onResponder)
            }
        }
        // "Ver la mesa", en la franja de arriba y sin tapar el panel: para
        // decidir que se contesta hay que poder mirar lo que ha pasado (el
        // registro, la pila, el cementerio del rival).  Con el teclado abierto
        // no sale: ahi no sobra alto y se esta escribiendo, no decidiendo.
        if (onMirar != null && !apretado) {
            PastillaDeMirar(
                // En el banquillo, la pastilla dice tambien que se esta haciendo:
                // el titulo del motor no cabe junto a las dos zonas (decision 610).
                if (pregunta is Pregunta.Banquillo) tr("Cambia tu banquillo · toca para ver la mesa")
                else tr("Ver la mesa"), activa = false,
                Modifier.align(Alignment.TopCenter).padding(top = 4.dp),
            ) { onMirar(true) }
        }
    }
}

/**
 * La pastilla de "ver la mesa" / "volver a la pregunta".
 *
 * EN AMBAR (decision 836, Ana 20-12-2026): en el azul de la interfaz *"no
 * destaca y no lo veo"*, y al volver se confundia con el marco del rival.  El
 * ambar es el color de "hay una decision pendiente"; el rojo no, que en la mesa
 * es danyo letal.  Mirando la mesa, rellena y un poco mas grande.
 */
@Composable
internal fun PastillaDeMirar(texto: String, activa: Boolean, modifier: Modifier, onPulsar: () -> Unit) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (activa) Neo.Aviso else Neo.Panel)
            .border(1.5.dp, Neo.Aviso, RoundedCornerShape(50))
            .clickable(onClick = onPulsar)
            .padding(horizontal = if (activa) 18.dp else 14.dp, vertical = if (activa) 8.dp else 6.dp),
    ) {
        Text(
            texto,
            color = if (activa) Neo.Mesa else Neo.Aviso,
            style = TextStyle(fontSize = if (activa) 15.sp else 13.sp, fontWeight = FontWeight.Bold),
        )
    }
}

// ---------------------------------------------------------------------------
// Elegir N de una lista
// ---------------------------------------------------------------------------

/** Minusculas y sin tildes, para buscar: "aether" encuentra "Æther". */
/** Cuantas opciones se ven de una lista enorme antes de "Ver mas" (decision 421). */
private const val PAGINA = 120

private fun plegar(s: String): String =
    java.text.Normalizer.normalize(s.lowercase(), java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "").replace("\u00e6", "ae")

@Composable
private fun BuscadorDeOpciones(
    texto: String,
    pista: String = tr("Escribe para buscar..."),
    modifier: Modifier = Modifier.fillMaxWidth(),
    onCambio: (String) -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Neo.Panel)
            .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 9.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        androidx.compose.foundation.text.BasicTextField(
            value = texto,
            onValueChange = onCambio,
            singleLine = true,
            textStyle = androidx.compose.ui.text.TextStyle(color = Neo.Texto, fontSize = 14.sp),
            cursorBrush = androidx.compose.ui.graphics.SolidColor(Neo.Acento),
            modifier = Modifier.fillMaxWidth(),
        )
        if (texto.isEmpty()) {
            Text(
                pista,
                color = Neo.TextoSuave,
                style = androidx.compose.ui.text.TextStyle(fontSize = 14.sp),
                maxLines = 1,
            )
        }
    }
}

/** El titulo de una pregunta con el teclado abierto: una linea, y pequenyo. */
@Composable
private fun TituloApretado(titulo: String, modifier: Modifier = Modifier) {
    TextoConMana(
        titulo.ifBlank { tr("El juego est\u00e1 esperando") },
        color = Neo.Texto,
        style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
private fun Elegir(p: Pregunta.Elegir, apretado: Boolean, onResponder: (Respuesta) -> Unit) {
    // "Que puede salir" de una expansion, encima de la pregunta y sin cerrarla
    // (decision 459): la misma vista que la tienda.
    var viendoSobre by remember { mutableStateOf<forge.neo.android.engine.QuestBridge.Contenido?>(null) }
    viendoSobre?.let { c ->
        val cerrarSobre = {
            Zoom.cerrar()
            viendoSobre = null
        }
        androidx.compose.ui.window.Dialog(
            onDismissRequest = cerrarSobre,
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false),
        ) {
            // ⚠️ El Dialog es OTRA ventana, por encima de la app: la carta
            // ampliada que se pinta en la principal (MainActivity) quedaba
            // DETRAS y solo se veia al volver (Discord, 23-10-2026: "you
            // double-tap it, hold it nothing comes up").  Se pinta tambien
            // aqui dentro, y se cierra con el panel.  Decision 465.
            MandoEnDialogo { if (Zoom.carta != null) Zoom.cerrar() else cerrarSobre() }
            Box {
                QueSale(c, onVolver = cerrarSobre, onColector = {})
                CardZoomOverlay()
            }
        }
    }
    // Atado A LA PREGUNTA: dos preguntas seguidas no pueden heredar lo que se
    // marco en la anterior.  Con  remember { }  a secas, la segunda saldria con
    // las casillas de la primera puestas.
    val elegidas = remember(p) {
        mutableStateListOf<Int>().apply {
            addAll(p.marcadas.filter { it in p.opciones.indices })
        }
    }

    val tope = p.maximo.coerceAtLeast(0)
    val suficientes = elegidas.size >= p.minimo && elegidas.size <= tope
    // Marcada de fabrica, como en Forge ("Always use this order").
    // Marcada de fabrica, y luego como la dejaste (decision 923).
    var recordar by remember(p) {
        mutableStateOf(forge.neo.NeoSettings.getBool(forge.neo.NeoSettings.ALWAYS_THIS_ORDER, true))
    }
    val cambiarRecordar = { si: Boolean ->
        recordar = si
        forge.neo.NeoSettings.setBool(forge.neo.NeoSettings.ALWAYS_THIS_ORDER, si)
    }

    // LISTAS ENORMES (decision 233): "elige un nombre de carta" manda los
    // ~34.000 nombres.  La lista ya es perezosa, pero sin buscador no habia
    // forma de llegar a uno.  Primero lo que EMPIEZA por lo escrito.
    val conBuscador = !p.hayCartas && !p.soloMirar && p.opciones.size > 60
    var busqueda by remember(p) { mutableStateOf("") }
    // Solo las de la partida, salvo con "Ver todas" (decision 756).
    var verTodas by remember(p) { mutableStateOf(false) }
    val soloPartida = conBuscador && p.deLaPartida != null && !verTodas
    // ⚠️ LAS CLAVES, FUERA DEL HILO DE LA PANTALLA (decision 421, Discord:
    // Liar's Pendulum "muestra todas y se ralentiza").  Plegar 35.000 nombres
    // (Normalizer y una Regex por nombre) en la primera composicion congelaba
    // la pantalla segundos.  Mientras se calculan, se busca sin plegar.
    val clavesListas by androidx.compose.runtime.produceState<List<String>?>(null, p, conBuscador) {
        value = if (!conBuscador) null else kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            p.opciones.map { plegar(it.etiqueta) }
        }
    }
    val visibles = remember(p, busqueda, clavesListas, soloPartida) {
        val q = plegar(busqueda.trim())
        val base = if (soloPartida) p.deLaPartida.orEmpty().filter { it in p.opciones.indices }
            else p.opciones.indices.toList()
        if (!conBuscador || q.isEmpty()) base
        else {
            val claves = clavesListas ?: p.opciones.map { it.etiqueta.lowercase() }
            base.filter { claves[it].startsWith(q) } +
                base.filter { !claves[it].startsWith(q) && claves[it].contains(q) }
        }
    }
    // PAGINADA (decision 421): de una lista enorme se ven las primeras
    // [PAGINA] y un boton para ver mas, como el escritorio ("Se ven 120 de
    // 35.275: escribe para afinar").  Escribir vuelve a la primera pagina.
    var mostradas by remember(p, busqueda) { mutableStateOf(PAGINA) }
    val visiblesPagina = if (conBuscador && visibles.size > mostradas) visibles.take(mostradas) else visibles

    // Y ENTRE CARTAS (decision 254, Discord: *"add the option to type for the
    // name of the card when looking inside the library instead of having to
    // find among all of the cards"*): con una docena ya no se ven de un
    // vistazo.  Por el nombre (el que sale y el traducido) y por el tipo, y
    // vale tambien en las de solo mirar.
    val buscadorDeCartas = p.hayCartas && p.opciones.size >= 12
    val clavesCartas = remember(p) {
        p.opciones.map { o ->
            val c = o.carta
            val traducido = if (c == null) "" else runCatching {
                forge.util.CardTranslation.getTranslatedName(c.nombre).orEmpty()
            }.getOrDefault("")
            plegar(listOf(o.etiqueta, c?.nombre.orEmpty(), traducido, c?.tipo.orEmpty()).joinToString(" | "))
        }
    }
    val cartasVisibles = remember(p, busqueda) {
        val q = plegar(busqueda.trim())
        if (!buscadorDeCartas || q.isEmpty()) p.opciones
        else p.opciones.filterIndexed { i, _ -> clavesCartas[i].contains(q) }
    }

    val hayBuscador = buscadorDeCartas || conBuscador
    val nadaCoincide = if (buscadorDeCartas) cartasVisibles.isEmpty() else visibles.isEmpty()

    // ⚠️ APRETADO Y CON BUSCADOR = ESCRIBIENDO CON EL TECLADO (decision 321).
    //
    // En un movil apaisado el teclado deja ~114 dp dentro del panel, y cabecera,
    // buscador, lista y pie uno debajo de otro no entran: la lista se quedaba
    // en CERO - se escribia a ciegas - y Aceptar salia sin letra.  Alto falta y
    // ancho sobra, asi que todo va a lo ancho: titulo, buscador y pie en una
    // fila, y lo que coincide en una tira de fichas debajo, que ensenya varias
    // a la vez.  Al cerrar el teclado vuelve el dialogo de siempre, con lo
    // marcado intacto (`elegidas` no depende de esto).
    val tira = apretado && hayBuscador

    val cuentaPie: @Composable () -> Unit = {
        if (!p.soloMirar) {
            Text(
                cuenta(elegidas.size, p.minimo, tope),
                color = if (suficientes) Neo.Valido else Neo.TextoSuave,
                style = TextStyle(fontSize = 13.sp, fontFamily = FontFamily.Monospace),
            )
        }
    }
    val botonesPie: @Composable () -> Unit = {
        if (p.soloMirar) {
            // APAGAR ESTE AVISO PARA SIEMPRE.
            //
            // Forge suelta el de "la IA no sabe jugar bien estas cartas" al
            // empezar cada partida **y por cada IA**: con tres rivales son
            // tres pantallas seguidas antes de poder jugar.  El ajuste ya
            // existia (`HIDE_AI_WARNING`, el mismo del escritorio) y solo
            // faltaba el boton.
            if (p.silenciable) {
                BotonPlano(tr("No volver a avisar")) {
                    runCatching {
                        forge.neo.NeoSettings.setBool(
                            forge.neo.NeoSettings.HIDE_AI_WARNING, true,
                        )
                        forge.neo.NeoSettings.save()
                    }
                    onResponder(Respuesta.Elegidas(emptyList()))
                }
                Spacer(Modifier.width(8.dp))
            }
            // Un reveal no tiene respuesta: solo hay que cerrarlo.  El
            // motor espera la lista vacia.
            BotonGrande(tr("Entendido")) { onResponder(Respuesta.Elegidas(emptyList())) }
        } else {
            // "Todas" solo cuando de verdad caben todas.  Un boton que a
            // veces hace lo que dice y a veces la mitad es peor que no
            // tenerlo.
            // AUTO: todas en el orden en que vienen, y contesta.  Es el
            // boton de Forge; con el, "Todas" sobra (hace lo mismo con un
            // toque de mas).
            if (p.ordenarTodas && p.opciones.size > 1) {
                BotonPlano(tr("Auto")) {
                    // Como el de Forge: lo que ya hayas ordenado primero, y
                    // el resto detras en el orden en que vienen.
                    val orden = elegidas.toList() + p.opciones.map { it.indice }.filterNot { it in elegidas }
                    onResponder(Respuesta.Elegidas(orden, p.recordable && recordar))
                }
                Spacer(Modifier.width(8.dp))
            } else if (p.varias && p.opciones.size > 1 && tope >= p.opciones.size) {
                BotonPlano(tr("Todas")) {
                    elegidas.clear()
                    p.opciones.forEach { elegidas.add(it.indice) }
                }
                Spacer(Modifier.width(8.dp))
            }
            // "Quitar" solo cuando se pueden elegir VARIAS.  Con una
            // sola, tocar otra ya cambia la eleccion, asi que el boton no
            // sirve para nada y ademas deja Aceptar apagado - un control
            // cuyo unico efecto es bloquear el de al lado.
            if (p.varias && elegidas.isNotEmpty()) {
                BotonPlano(tr("Quitar")) { elegidas.clear() }
                Spacer(Modifier.width(8.dp))
            }
            // "Ninguna" contesta y cierra; solo sale si elegir cero es
            // legal.  Es el "no, gracias" de las preguntas opcionales, y
            // sin el hay que adivinar que Aceptar sin nada marcado vale.
            if (p.minimo <= 0) {
                BotonPlano(tr("Ninguna")) { onResponder(Respuesta.Elegidas(emptyList(), p.recordable && recordar)) }
                Spacer(Modifier.width(8.dp))
            }
            // ARREPENTIRSE, donde el motor lo admite.  Ver `cancelable`:
            // hoy es el menu de habilidades, y hace falta porque en una
            // pantalla tactil se toca una carta sin querer - y sin esto,
            // esa carta te obliga a activar algo.
            if (p.cancelable && p.minimo > 0) {
                BotonPlano(tr("Cancelar")) { onResponder(Respuesta.Elegidas(emptyList())) }
                Spacer(Modifier.width(8.dp))
            }
            // ACEPTAR CON NADA MARCADO NO CONTESTA "NINGUNA" (decision 785).
            //
            // Cuando elegir cero es legal, Aceptar sin nada marcado mandaba la
            // lista vacia: un toque de mas sobre la unica carta la desmarcaba y
            // el tutor no buscaba nada (Discord, 11-12-2026, Urza's Cave en un
            // "elige 0 o 1").  No se deshace, asi que el cero se contesta con
            // "Ninguna", que esta justo al lado y dice lo que hace.
            val aCiegas = elegidas.isEmpty() && p.minimo <= 0 && tope > 0 && p.opciones.isNotEmpty()
            val aceptar = { onResponder(Respuesta.Elegidas(elegidas.toList(), p.recordable && recordar)) }
            BotonGrande(tr("Aceptar"), habilitado = suficientes && !aCiegas) { aceptar() }
            // Y EL TRIANGULO (Y) DEL MANDO, si ya has marcado algo TU (decision 892).
            // Es tambien el boton de pasar: con nada marcado, o solo con lo que
            // venia marcado, contestaria al motor por inercia.
            val conMando = suficientes && elegidas.isNotEmpty() && elegidas.toList() != p.marcadas
            androidx.compose.runtime.DisposableEffect(p, conMando, elegidas.toList(), recordar) {
                val pulsar: (() -> Unit)? = if (conMando) aceptar else null
                Mando.aceptarEleccion = pulsar
                onDispose { if (Mando.aceptarEleccion === pulsar) Mando.aceptarEleccion = null }
            }
        }
    }

    Column(Modifier.fillMaxWidth()) {

        if (!apretado) {
            Encabezado(p.titulo, p.ayuda, p.contexto)
            Spacer(Modifier.height(10.dp))
        } else if (!hayBuscador) {
            TituloApretado(p.titulo)
            Spacer(Modifier.height(8.dp))
        }

        if (hayBuscador) {
            // Y la CAJA no cambia de sitio en el arbol al pasar a apretado: lo
            // que aparece a su lado entra por un `if` propio.  Si cambiara,
            // perderia el foco, el teclado se cerraria y vuelta a empezar.
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                if (tira) {
                    TituloApretado(p.titulo, Modifier.widthIn(max = 240.dp))
                    Spacer(Modifier.width(10.dp))
                }
                BuscadorDeOpciones(
                    busqueda,
                    if (buscadorDeCartas) tr("Buscar por nombre o tipo...") else tr("Escribe para buscar..."),
                    Modifier.weight(1f),
                ) { busqueda = it }
                if (tira) {
                    Spacer(Modifier.width(10.dp))
                    cuentaPie()
                    Spacer(Modifier.width(8.dp))
                    botonesPie()
                }
            }
            // "Ver todas" (decision 756): las de la partida o los ~35.000.
            if (conBuscador && p.deLaPartida != null) Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 4.dp).clickable { verTodas = !verTodas },
            ) {
                androidx.compose.material3.Checkbox(checked = verTodas, onCheckedChange = { verTodas = it })
                Text(forge.neo.NeoText.get("choice.search.showAll"), color = Neo.Texto,
                    style = MaterialTheme.typography.bodyMedium)
                if (soloPartida && !nadaCoincide) {
                    Spacer(Modifier.width(10.dp))
                    Text(forge.neo.NeoText.get("choice.search.inGame", visibles.size), color = Neo.TextoSuave,
                        style = MaterialTheme.typography.bodySmall, maxLines = 2,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
            if (nadaCoincide) Text(
                if (soloPartida) forge.neo.NeoText.get("choice.search.noneInGame") else tr("Nada coincide con lo escrito"),
                color = Neo.TextoSuave,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 6.dp),
            )
            Spacer(Modifier.height(if (tira) 6.dp else 8.dp))
        }

        if (tira) {
            // Por nombre tambien las cartas: es lo que se esta escribiendo, y una
            // carta no se lee en 44 dp de alto.  Al cerrar el teclado vuelven.
            val ficha: @Composable (Opcion, String) -> Unit = { o, etiqueta ->
                LineaElegible(
                    opcion = o,
                    etiqueta = etiqueta,
                    puesto = puesto(elegidas, o.indice, p.varias && !p.sinOrden),
                    marcada = elegidas.contains(o.indice),
                    soloMirar = p.soloMirar,
                    onTocar = { alternar(elegidas, o.indice, tope) },
                    compacta = true,
                )
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (buscadorDeCartas) {
                    items(cartasVisibles, key = { it.indice }) { o -> ficha(o, o.etiqueta) }
                } else {
                    items(visiblesPagina, key = { p.opciones[it].indice }) { i ->
                        ficha(p.opciones[i], p.ramas.getOrElse(i) { p.opciones[i].etiqueta })
                    }
                }
            }
        } else {
            // fill = false: la lista ocupa lo que necesita y no mas.  Es lo que
            // hace que tres cartas salgan en un panel de tres cartas y no en uno
            // de pantalla completa con un hueco debajo.
            Box(Modifier.weight(1f, fill = false).fillMaxWidth()) {
                if (p.opciones.isEmpty()) {
                    Text(
                        tr("No hay nada que elegir."),
                        color = Neo.TextoSuave,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                } else if (p.hayCartas) {
                    // 132 dp de ancho minimo por carta: por debajo de eso el nombre
                    // deja de leerse, que es justo lo unico por lo que se elige.
                    // En un movil, 96: una carta de 132 son 185 dp de alto y no
                    // cabe ni una fila entre la cabecera y los botones.
                    // LA SERIE para la ampliacion (decision 277, Discord: *"add the
                    // arrows that let us look at the next card ... when searching a
                    // deck for multiple cards"*): mantener pulsada una abre esa y las
                    // flechas pasan a las de al lado, como en los premios.  Son las
                    // que se ven, o sea las que deja el buscador.
                    val serie = remember(cartasVisibles) {
                        cartasVisibles.map { it.carta ?: CardBrief(nombre = it.etiqueta) }
                    }
                    LazyVerticalGrid(
                        columns = GridCells.Adaptive(if (LocalPantallaCorta.current) 96.dp else 132.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(2.dp),
                    ) {
                        items(cartasVisibles, key = { it.indice }) { o ->
                            CartaElegible(
                                opcion = o,
                                puesto = puesto(elegidas, o.indice, p.varias && !p.sinOrden),
                                marcada = elegidas.contains(o.indice),
                                apagada = !p.soloMirar && tope > 1 && elegidas.size >= tope && !elegidas.contains(o.indice),
                                soloMirar = p.soloMirar,
                                onTocar = { alternar(elegidas, o.indice, tope) },
                                onAmpliar = {
                                    Zoom.mostrarEnSerie(serie, cartasVisibles.indexOf(o).coerceAtLeast(0))
                                },
                            )
                        }
                    }
                } else {
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        // EL TRONCO, UNA VEZ Y ARRIBA.  Ver `Pregunta.Elegir.tronco`:
                        // cuando las opciones solo se distinguen por lo que llevan
                        // pegado al final - los costes alternativos de Forge -,
                        // repetirlo en cada fila es lo que hacia que dos opciones
                        // distintas se leyeran como la misma.
                        if (p.tronco.isNotBlank()) item(key = "tronco") {
                            TextoConMana(
                                p.tronco,
                                color = Neo.TextoSuave,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                        items(visiblesPagina, key = { p.opciones[it].indice }) { i ->
                            val o = p.opciones[i]
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.weight(1f)) {
                                    LineaElegible(
                                        opcion = o,
                                        etiqueta = p.ramas.getOrElse(i) { o.etiqueta },
                                        puesto = puesto(elegidas, o.indice, p.varias && !p.sinOrden),
                                        marcada = elegidas.contains(o.indice),
                                        soloMirar = p.soloMirar,
                                        onTocar = { alternar(elegidas, o.indice, tope) },
                                    )
                                }
                                // Una expansion (el sobre de premio, decision 459):
                                // mirar que trae antes de elegirla.
                                // En vertical (Discord, 25-10-2026), una lupa: el texto
                                // entero se comia media fila y el nombre del sobre salia
                                // letra a letra ("Fourt / h / Editio / n").
                                o.edicion?.let { codigo ->
                                    Spacer(Modifier.width(6.dp))
                                    val estrecho = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 600
                                    BotonPlano(if (estrecho) "🔍" else forge.neo.NeoText.get("shop.preview")) {
                                        forge.neo.android.engine.QuestBridge.queSaleDe(codigo) { viendoSobre = it }
                                    }
                                }
                            }
                        }
                        if (visiblesPagina.size < visibles.size) item(key = "mas") {
                            Column(
                                Modifier.fillMaxWidth().padding(vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Text(
                                    tr("Se ven {0} de {1}: escribe para afinar", visiblesPagina.size, visibles.size),
                                    color = Neo.TextoSuave,
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Spacer(Modifier.height(6.dp))
                                BotonPlano(tr("Ver {0} más", minOf(PAGINA, visibles.size - visiblesPagina.size))) {
                                    mostradas += PAGINA
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            if (p.recordable && !p.soloMirar) {
                Row(
                    Modifier.clip(RoundedCornerShape(6.dp)).clickable { cambiarRecordar(!recordar) }
                        .padding(vertical = 2.dp, horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    androidx.compose.material3.Checkbox(
                        checked = recordar,
                        onCheckedChange = { cambiarRecordar(it) },
                    )
                    Text(
                        tr("Usar siempre este orden en esta partida"),
                        color = Neo.TextoSuave,
                        fontSize = 13.sp,
                    )
                }
                Spacer(Modifier.height(6.dp))
            }

            // EL PIE SALTA DE LINEA (decision 363).  Era un Row: en un movil en
            // vertical la cuenta y "Todas / Quitar / Ninguna" ya llenaban el
            // ancho y "Aceptar", el ultimo, se salia por la derecha - el scry
            // no se podia contestar (Discord, 14-10-2026, con captura).  Con
            // sitio queda igual que antes; sin el, los botones bajan a otra
            // linea, a la derecha.
            FilaQueSaltaFila(Modifier.fillMaxWidth()) {
                cuentaPie()
                Spacer(Modifier.weight(1f))
                botonesPie()
            }
        }
    }
}

/**
 * Marcar y desmarcar.
 *
 * El caso de una sola: tocar otra **cambia** la eleccion en vez de no hacer
 * nada.  Obligar a desmarcar antes es el tipo de paso de mas que no se perdona
 * cuando llevas doscientas preguntas jugadas.
 */
private fun alternar(elegidas: MutableList<Int>, indice: Int, tope: Int) {
    if (tope <= 0) return
    if (elegidas.contains(indice)) {
        elegidas.remove(indice)
        return
    }
    if (tope == 1) {
        elegidas.clear()
        elegidas.add(indice)
        return
    }
    // Con el cupo lleno no se hace nada: el contador de abajo ya dice cuantas
    // caben, y quitar una por su cuenta seria decidir por el jugador.
    if (elegidas.size < tope) elegidas.add(indice)
}

/** El numero que ensenya una carta elegida, o 0 si el orden da igual. */
private fun puesto(elegidas: List<Int>, indice: Int, varias: Boolean): Int =
    if (!varias) 0 else elegidas.indexOf(indice) + 1

private fun cuenta(cuantas: Int, minimo: Int, maximo: Int): String = when {
    minimo == maximo -> tr("{0} de {1}", cuantas, minimo)
    else -> tr("{0}  (de {1} a {2})", cuantas, minimo, maximo)
}

// ---------------------------------------------------------------------------
// Escribir un numero
// ---------------------------------------------------------------------------

@Composable
private fun Escribir(p: Pregunta.Escribir, apretado: Boolean, onResponder: (Respuesta) -> Unit) {
    // TextFieldValue y no un String suelto: hace falta poder decir que el
    // valor de partida entra SELECCIONADO.  El motor manda cosas como "0" en
    // initialInput, y sin la seleccion escribir 12 da "012" - que se parece
    // demasiado a lo que querias como para que lo notes antes de aceptar.
    var campo by remember(p) {
        mutableStateOf(TextFieldValue(p.inicial, TextRange(0, p.inicial.length)))
    }
    val texto = campo.text
    val vale = if (p.numerico) texto.toIntOrNull() != null else texto.isNotBlank()

    // El cursor entra solo en la caja.  No es comodidad: la seleccion de
    // arriba solo sirve si el foco llega SIN un toque, porque tocar la caja
    // coloca el cursor y deshace la seleccion.  Con esto, "cuanto vale X" se
    // contesta escribiendo el numero y ya; sin esto, escribes 7 sobre el 0 que
    // venia y mandas 07.
    val foco = remember(p) { FocusRequester() }
    LaunchedEffect(p) { runCatching { foco.requestFocus() } }

    val botones: @Composable () -> Unit = {
        // Cancelar SI existe aqui, y es importante: el bucle de
        // AbstractGuiGame.getInteger solo sale con un numero o con una
        // cancelacion.  Sin esta salida, una X mal escrita deja al jugador
        // atrapado en el dialogo.
        BotonPlano(tr("Cancelar")) { onResponder(Respuesta.Texto(null)) }
        Spacer(Modifier.width(8.dp))
        BotonGrande(tr("Aceptar"), habilitado = vale) {
            onResponder(Respuesta.Texto(texto))
        }
    }

    Column(Modifier.fillMaxWidth()) {

        // ⚠️ APRETADO, LA CABECERA SE QUEDA EN EL TITULO.
        //
        // Lo que hace falta para contestar es la caja y los botones; el titulo
        // dice que se pregunta y la ayuda lo repite mas largo.  Con el teclado
        // abierto no cabe todo, y lo que Compose recorta - en silencio - es
        // justo lo de abajo, o sea lo que hay que pulsar.  Asi que aqui se
        // decide que se va, en vez de dejar que se vaya lo que no puede irse.
        if (apretado) {
            TextoConMana(
                p.titulo,
                color = Neo.Texto,
                style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
        } else {
            Encabezado(p.titulo, p.ayuda, p.contexto)
            Spacer(Modifier.height(16.dp))
        }

        // ⚠️ APRETADO, LOS BOTONES AL LADO DE LA CAJA (decision 318).
        //
        // Con el teclado en un movil apaisado quedan ~150 dp: titulo, caja y
        // una fila de botones debajo no caben, y Compose aplastaba la fila -
        // Aceptar y Cancelar salian sin letra.  Ancho sobra, asi que van a la
        // derecha de la caja.  Y es la CAJA la que no se mueve: si cambiara de
        // sitio en el arbol al abrirse el teclado perderia el foco, el teclado
        // se cerraria y volveria a cambiar.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Neo.Mesa)
                    .border(1.dp, if (vale) Neo.Acento else Neo.Borde, RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                BasicTextField(
                    value = campo,
                    onValueChange = { nuevo ->
                        // Se filtra AL ESCRIBIR y no al aceptar: un teclado
                        // numerico de Android sigue dejando meter comas y signos
                        // segun el idioma del sistema, y un "12,5" que se rechaza
                        // al final no dice donde estaba el problema.
                        campo = if (p.numerico) {
                            nuevo.copy(text = nuevo.text.filter { it.isDigit() || it == '-' })
                        } else {
                            nuevo
                        }
                    },
                    singleLine = true,
                    textStyle = TextStyle(
                        color = Neo.Texto,
                        fontSize = if (p.numerico) 28.sp else 18.sp,
                        fontFamily = if (p.numerico) FontFamily.Monospace else FontFamily.Default,
                    ),
                    cursorBrush = SolidColor(Neo.Acento),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = if (p.numerico) KeyboardType.Number else KeyboardType.Text,
                    ),
                    modifier = Modifier.fillMaxWidth().focusRequester(foco),
                )
            }
            if (apretado) {
                Spacer(Modifier.width(10.dp))
                botones()
            }
        }

        if (!apretado) {
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                botones()
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Las piezas
// ---------------------------------------------------------------------------

// internal y no private: lo comparte el dialogo de repartir (AmountDialog.kt).
// La cabecera es la misma pregunta en los dos sitios y tiene que verse igual.
@Composable
internal fun Encabezado(titulo: String, ayuda: String, contexto: CardBrief?) {
    Row(verticalAlignment = Alignment.Top) {
        // La carta de la que viene la pregunta, si la hay.  Pequenya pero
        // entera: lo que se necesita saber es QUE la pregunta, y para eso hay
        // que poder leerla.
        //
        // En un movil va a 64 dp y no a 96, y no es cosmetica: son 45 dp de
        // alto que le quita al dialogo, y el alto es justo lo que falta ahi.
        if (contexto != null) {
            // Y se toca para leerla en grande (decision 885).
            CardFace(contexto, Modifier.width(if (LocalPantallaCorta.current) 76.dp else 96.dp)
                .clickable { Zoom.mostrar(contexto) })
            Spacer(Modifier.width(if (LocalPantallaCorta.current) 10.dp else 14.dp))
        }
        Column(Modifier.weight(1f)) {
            TextoConMana(
                titulo.ifBlank { tr("El juego est\u00e1 esperando") },
                color = Neo.Texto,
                style = MaterialTheme.typography.titleMedium,
            )
            if (ayuda.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                TextoConMana(
                    ayuda,
                    color = Neo.TextoSuave,
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

@Composable
private fun CartaElegible(
    opcion: Opcion,
    puesto: Int,
    marcada: Boolean,
    /**
     * Ya no caben mas y esta no esta elegida: se apaga para que las elegidas
     * resalten.  Con tope 1 no: tocar otra cambia la eleccion, y diecinueve
     * cartas apagadas en un "elige 1 de 20" parecerian bloqueadas.
     */
    apagada: Boolean = false,
    soloMirar: Boolean,
    onTocar: () -> Unit,
    /** Mantener pulsada: ampliarla, con las de al lado (decision 277). */
    onAmpliar: () -> Unit = { Zoom.mostrar(opcion.carta) },
) {
    val realce by animateFloatAsState(
        targetValue = if (marcada) 1f else 0f,
        animationSpec = tween(140),
        label = tr("elegida"),
    )
    Column(
        Modifier
            .fillMaxWidth()
            .alpha(if (apagada) 0.55f else 1f)
            .scale(1f + 0.03f * realce)
            // Toque corto elige, toque largo AMPLIA.  Es la traduccion del
            // click derecho del escritorio (seccion 7.3), y aqui hace mas
            // falta que en ningun sitio: te estan pidiendo elegir entre
            // veinte cartas y la mitad no las conoces de memoria.
            //
            // El largo funciona incluso en modo "solo mirar": un reveal es
            // justo cuando mas ganas tienes de leer lo que te ensenyan.
            .combinedClickable(
                onLongClick = onAmpliar,
                onClick = { if (!soloMirar) onTocar() },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth()) {
            // LA ELEGIDA SE VE SOLA, sin otra al lado con la que compararla
            // (decision 785).  Antes era el borde dorado de `destacada`, que es
            // el del COMANDANTE, con 2,5 dp: en un "elige 0 o 1" de una sola
            // carta no se notaba si estaba marcada o no (Discord, 11-12-2026).
            // Ahora, borde gordo de acento y una marca en el centro, que es
            // donde va el numero de orden y solo tapa arte.  No cambia tamanyos.
            CardFace(
                carta = opcion.carta ?: CardBrief(nombre = opcion.etiqueta),
                modifier = Modifier.fillMaxWidth(),
            )
            if (marcada) {
                Box(
                    Modifier
                        .matchParentSize()
                        .border(3.5.dp, Neo.Acento, RoundedCornerShape(10.dp)),
                )
            }
            if (puesto <= 0 && marcada) {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(40.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Neo.Acento)
                        .border(2.dp, Neo.Mesa, RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "\u2713",
                        color = Neo.Mesa,
                        style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
                    )
                }
            }
            if (puesto > 0) {
                // EL NUMERO DE ORDEN, encima del arte y no en una esquina.
                //
                // Cuando se pueden elegir varias, el orden en que se tocan ES
                // la respuesta que espera  order() : que carta va encima de la
                // biblioteca, a que bloqueador se le reparte el danyo primero.
                //
                // En la esquina de arriba tapaba el coste de mana, que es
                // justo uno de los datos por los que se elige.  En el centro
                // solo tapa el arte, que aqui es inventado.
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .size(40.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(Neo.Aviso),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "" + puesto,
                        color = Neo.Mesa,
                        style = TextStyle(
                            fontSize = 20.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        ),
                    )
                }
            }
        }
        // ⚠️ LA ETIQUETA, CUANDO DICE ALGO QUE LA CARTA NO DICE.
        //
        // Esto tapaba un fallo que hace imposible contestar: **elegir entre
        // dos habilidades de la MISMA carta**.  Ciclar Starstorm o lanzarla
        // salen como dos cromos identicos de Starstorm, porque la etiqueta -
        // que es justo la descripcion de la habilidad - solo se pintaba
        // cuando la opcion **no** traia carta.  Visto jugando.
        //
        // Se compara con el nombre para no repetirlo: en un "elige tres
        // criaturas" la etiqueta ES el nombre, y pintarlo debajo de la carta
        // que ya lo lleva impreso es ruido.
        val nombre = opcion.carta?.nombre.orEmpty()
        val etiquetaUtil = opcion.etiqueta.isNotBlank() && opcion.etiqueta != nombre
        if (etiquetaUtil) {
            Spacer(Modifier.height(3.dp))
            TextoConMana(
                opcion.etiqueta,
                color = Neo.Texto,
                style = TextStyle(fontSize = 10.sp, lineHeight = 13.sp, textAlign = TextAlign.Center),
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // La letra pequenya va DEBAJO de la carta, no encima: de quien es una
        // criatura se lee de reojo, pero no a costa de tapar su linea de tipo.
        if (opcion.detalle.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                opcion.detalle,
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 10.sp, textAlign = TextAlign.Center),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun LineaElegible(
    opcion: Opcion,
    /** Lo que se escribe en la fila, que no siempre es [Opcion.etiqueta]: ver
     *  `Pregunta.Elegir.ramas`. */
    etiqueta: String = opcion.etiqueta,
    puesto: Int,
    marcada: Boolean,
    soloMirar: Boolean,
    onTocar: () -> Unit,
    /** Ficha de la tira de apretado: mide lo que su texto, en una linea. */
    compacta: Boolean = false,
) {
    val borde: Color = if (marcada) Neo.Acento else Neo.Borde
    Row(
        Modifier
            .then(if (compacta) Modifier.widthIn(max = 320.dp) else Modifier.fillMaxWidth())
            .clip(RoundedCornerShape(8.dp))
            .background(if (marcada) Mana.mezcla(Neo.Acento, 0.18f) else Neo.Mesa)
            .border(1.dp, borde, RoundedCornerShape(8.dp))
            .clickable(enabled = !soloMirar, onClick = onTocar)
            // 44 dp de alto MINIMO: es lo que mide un dedo.  Una lista de
            // opciones de 24 dp se falla una de cada tres veces.  Y minimo y
            // no fijo porque aqui caen tambien los textos de habilidad, que
            // son frases enteras ("{7}{R}: hace danyo igual a su fuerza a la
            // criatura o jugador objetivo"): con el alto clavado se recortaba
            // justo lo que hay que leer para elegir.
            .heightIn(min = 44.dp)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!soloMirar) {
            Box(
                Modifier
                    .size(18.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (marcada) Neo.Acento else Color.Transparent)
                    .border(1.dp, borde, RoundedCornerShape(4.dp)),
                contentAlignment = Alignment.Center,
            ) {
                if (marcada) {
                    Text(
                        if (puesto > 0) "" + puesto else "X",
                        color = Neo.Mesa,
                        style = TextStyle(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace,
                        ),
                    )
                }
            }
            Spacer(Modifier.width(12.dp))
        }
        TextoConMana(
            etiqueta,
            color = Neo.Texto,
            style = MaterialTheme.typography.bodyLarge,
            // 4 y no 3: con el tronco fuera, lo que queda en la fila es
            // justo lo que hay que leer, y cortarlo seria cortar la unica
            // diferencia entre dos opciones.
            maxLines = if (compacta) 1 else 4,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = !compacta),
        )
        if (opcion.detalle.isNotBlank()) {
            Spacer(Modifier.width(10.dp))
            Text(
                opcion.detalle,
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
                maxLines = 1,
            )
        }
    }
}
