package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * LAS PIEZAS QUE COMPARTEN AVENTURA Y ASCENSO.
 *
 * Los dos modos son campanas: tienen cabecera con marcador, rejillas de cartas
 * que se tocan, pastillas de estado y listas de cosas que se compran.  Escrito
 * dos veces acabaria en dos cabeceras con alturas distintas y dos rejillas con
 * separaciones distintas, y eso se ve - es exactamente el motivo por el que
 * `Widgets.kt` existe para el resto del juego.
 *
 * Lo que NO va aqui es nada que sepa de un modo concreto: estas piezas no
 * conocen ni `QuestBridge` ni `AscentBridge`.
 */

/**
 * La cabecera de una pantalla de modo: volver, titulo, subtitulo y lo que haga
 * falta a la derecha.
 *
 * El boton de volver **siempre a la izquierda del todo** y siempre con el mismo
 * rotulo: en una campana se entra y se sale de seis pantallas distintas, y que
 * la salida cambie de sitio es como se acaba tocando otra cosa.
 */
@Composable
fun CabeceraDeModo(
    titulo: String,
    subtitulo: String = "",
    onVolver: (() -> Unit)? = null,
    rotuloVolver: String = tr("< Volver"),
    /**
     * Encoge la cabecera para pantallas donde el alto es el recurso escaso.
     *
     * No es un tema aparte: son los mismos elementos con menos relleno y el
     * titulo un escalon mas pequenyo.  En un movil en horizontal (411 dp de
     * alto) la cabecera de tablet se lleva 68 dp, que en el mapa de Ascenso son
     * mas de un carril de nodos.
     */
    compacta: Boolean = false,
    derecha: @Composable RowScope.() -> Unit = {},
) {
    // La lee tambien sola: cualquier pantalla corta se aprieta aunque no le
    // hayan dicho nada, que es como se evita tener que acordarse en cada una.
    val apretada = compacta || LocalPantallaCorta.current
    // EN VERTICAL (decision 281): el titulo en su fila, con dos lineas, y los
    // botones debajo en una fila que salta.  En un Row lo de la derecha se
    // quedaba su ancho y el titulo salia "Elige t...".
    if (LocalPantallaEstrecha.current) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onVolver != null) {
                    BotonPlano(rotuloVolver, onPulsar = onVolver)
                    Spacer(Modifier.width(10.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        titulo,
                        style = MaterialTheme.typography.titleMedium,
                        color = Neo.Texto,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitulo.isNotBlank()) {
                        Text(
                            subtitulo,
                            style = MaterialTheme.typography.bodySmall,
                            color = Neo.TextoSuave,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            FilaQueSaltaFila(Modifier.fillMaxWidth().padding(top = 6.dp)) { derecha() }
        }
        return
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(
                horizontal = if (apretada) 14.dp else 20.dp,
                vertical = if (apretada) 7.dp else 14.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onVolver != null) {
            BotonPlano(rotuloVolver, onPulsar = onVolver)
            Spacer(Modifier.width(if (apretada) 10.dp else 16.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                titulo,
                style = if (apretada) {
                    MaterialTheme.typography.titleMedium
                } else {
                    MaterialTheme.typography.titleLarge
                },
                color = Neo.Texto,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitulo.isNotBlank()) {
                Text(
                    subtitulo,
                    style = MaterialTheme.typography.bodyMedium,
                    color = Neo.TextoSuave,
                    maxLines = if (apretada) 1 else 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        derecha()
    }
}

/**
 * Una pastilla: un dato de una linea con su color.
 *
 * Es como se lee el estado de una run de un vistazo - vida, creditos, acto - y
 * por eso el numero va en monoespaciada: una columna de cifras que baila al
 * cambiar de digito se lee peor.
 */
@Composable
fun Pastilla(
    etiqueta: String,
    valor: String,
    color: Color = Neo.Acento,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Mana.mezcla(color, 0.16f))
            .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(20.dp))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            etiqueta.uppercase(),
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            valor,
            color = color,
            style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
        )
    }
}

/**
 * Una carta que se toca, con su rotulo debajo.
 *
 * @param apagada se pinta apagada y no responde.  **No desaparece**: una opcion
 *   que se va y vuelve hace bailar la fila entera, y el dedo acaba tocando
 *   donde ya no hay nada.  Es la misma regla que los botones de `Widgets.kt`.
 * @param resaltada el borde de "esta es la elegida" (o "esta se puede coger")
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CartaTocable(
    carta: CardBrief,
    modifier: Modifier = Modifier,
    rotulo: String = "",
    detalle: String = "",
    apagada: Boolean = false,
    resaltada: Boolean = false,
    colorResalte: Color = Neo.Valido,
    /**
     * La lista de la que forma parte, para pasar de carta deslizando en la
     * ampliacion (ver `Zoom.serie`).  Null = se amplia sola.
     */
    serie: List<CardBrief>? = null,
    enSerie: Int = 0,
    /** Botones que no cierran la ampliacion, para cada carta de [serie] (decision 441). */
    interruptoresPara: ((Int) -> List<Zoom.Interruptor>)? = null,
    /**
     * El boton de la ampliacion para cada carta de [serie] (cierra y lo hace):
     * «Comprar» en la tienda (decision 667).  Null = sin boton.
     */
    accionPara: ((Int) -> Pair<String, () -> Unit>?)? = null,
    /** Algo delante del rotulo (los colores de una reliquia, decision 749). */
    marca: (@Composable () -> Unit)? = null,
    /** En gris: una carta que no tienes (decision 791). Se toca y se amplia igual, en color. */
    gris: Boolean = false,
    onTocar: (() -> Unit)? = null,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(10.dp))
            .then(
                if (resaltada) {
                    Modifier.border(2.dp, colorResalte, RoundedCornerShape(10.dp))
                } else {
                    Modifier
                }
            )
            // LA PULSACION LARGA AMPLIA SIEMPRE, tambien cuando la carta esta
            // apagada y tambien cuando no hay nada que elegir.  En estas
            // pantallas se decide LEYENDO la carta - que reliquia coges, que
            // carta del mazo se va - y a este tamanyo el texto no se lee.  Es
            // el mismo gesto que en la mesa (seccion 7.3), asi que no hay que
            // aprender nada nuevo.
            .combinedClickable(
                onLongClick = {
                    if (serie != null) Zoom.mostrarEnSerie(serie, enSerie, accionPara) else Zoom.mostrar(carta)
                    if (serie != null && interruptoresPara != null) Zoom.conInterruptores(interruptoresPara)
                },
                onClick = { if (onTocar != null && !apagada) onTocar() },
            )
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box {
            CardFace(carta, Modifier.fillMaxWidth().then(if (gris) Modifier.enGris() else Modifier))
            if (apagada) {
                // Un velo por encima en vez de bajar el alfa de la carta: la
                // carta sigue leyendose (hay que poder decidir si la querrias)
                // y a la vez se ve que ahora mismo no.
                //
                // `matchParentSize` y no `fillMaxSize`: aquel mide lo que mide
                // la carta ya colocada; este cogeria la restriccion maxima del
                // padre y el velo se saldria de la carta.
                Box(
                    Modifier
                        .matchParentSize()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Neo.Mesa.copy(alpha = 0.62f))
                )
            }
        }
        if (rotulo.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
            if (marca != null) {
                marca()
                Spacer(Modifier.width(4.dp))
            }
            Text(
                rotulo,
                color = if (apagada) Neo.TextoSuave else Neo.Texto,
                style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                // Dos lineas: en un movil de pie la carta mide ~115 dp y
                // "NUEVA · PREMIO APARTE" se quedaba en "PREMIO AP..." (decision 294).
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            }
        }
        if (detalle.isNotBlank()) {
            Text(
                detalle,
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 10.sp, fontFamily = FontFamily.Monospace),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Una rejilla de cartas que se desplaza.
 *
 * Adaptativa y no de N columnas: la tablet es el objetivo (decision 2), pero un
 * movil no tiene por que verse roto por eso.
 */
@Composable
fun RejillaDeCartas(
    cartas: List<CardBrief>,
    modifier: Modifier = Modifier,
    ancho: Dp = 112.dp,
    relleno: PaddingValues = PaddingValues(16.dp),
    resaltada: (Int) -> Boolean = { false },
    apagada: (Int) -> Boolean = { false },
    rotulo: (Int) -> String = { "" },
    detalle: (Int) -> String = { "" },
    /**
     * Un rotulo a todo el ancho ANTES de la carta [i], o null.  Lo usa "Tu
     * mazo" de Ascenso por tipo (decision 285): "CRIATURAS · 23".
     */
    cabecera: (Int) -> String? = { null },
    onTocar: ((Int) -> Unit)? = null,
    /** Algo debajo de la carta [i] (el "×2 · Vender" del botin, decision 387), o null. */
    pie: (@Composable (Int) -> Unit)? = null,
    /**
     * Lo de ARRIBA, a todo el ancho y DENTRO de la rejilla: desplaza con las
     * cartas y se va al bajar (decision 462, Discord: en un movil en horizontal
     * "Tu mazo" gastaba mas de media pantalla antes de la primera carta).
     */
    encabezado: (@Composable () -> Unit)? = null,
    /** Para llevarla desde fuera a una carta (el "Al azar" de Planar Conquest, decision 886). */
    estado: androidx.compose.foundation.lazy.grid.LazyGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState(),
) {
    LazyVerticalGrid(
        state = estado,
        columns = GridCells.Adaptive(minSize = ancho),
        contentPadding = relleno,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = modifier,
    ) {
        encabezado?.let { e ->
            item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) { e() }
        }
        for (i in cartas.indices) {
            cabecera(i)?.let { texto ->
                item(span = { androidx.compose.foundation.lazy.grid.GridItemSpan(maxLineSpan) }) {
                    Column(Modifier.fillMaxWidth().padding(top = if (i == 0) 0.dp else 8.dp)) {
                        Text(
                            texto,
                            color = Neo.Texto,
                            style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                        )
                        Box(Modifier.fillMaxWidth().padding(top = 3.dp).height(1.dp).background(Neo.Borde))
                    }
                }
            }
            item {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CartaTocable(
                carta = cartas[i],
                rotulo = rotulo(i),
                detalle = detalle(i),
                apagada = apagada(i),
                resaltada = resaltada(i),
                serie = cartas,
                enSerie = i,
                // La pulsacion larga amplia SIEMPRE, tambien aqui: en estas
                // pantallas se decide leyendo la carta, no su nombre.
                onTocar = onTocar?.let { f -> { f(i) } },
            )
            pie?.invoke(i)
            }
            }
        }
    }
}

/**
 * UNAS POCAS CARTAS, CENTRADAS Y GRANDES.
 *
 * No es una rejilla: una rejilla adaptativa reparte columnas por todo el ancho,
 * y con tres cartas en una tablet eso las deja arrinconadas a la izquierda con
 * medio metro de vacio al lado.  Aqui las cartas son la decision - se elige
 * MIRANDO - asi que van al medio y lo mas grandes que quepan.
 *
 * En filas de [porFila] como mucho: en Commander se ofrecen seis, y seis en una
 * sola fila no caben de ancho sin encogerlas hasta que dejan de leerse.  Tres y
 * tres cabe, y ademas es como se lee el premio - dos ofertas de 1 de 3, que es
 * exactamente lo que son.
 *
 * ⚠️ **[ancho] ES UN TOPE, NO UNA MEDIDA** (12-09-2026).  Estuvo siendo un
 * ancho fijo, y con una carta 5:7 eso fija tambien el ALTO: 190 dp de ancho son
 * 266 de alto, y en el botin de Ascenso en un movil el hueco son ~200.  Compose
 * no avisa - **recorta en silencio** -, asi que las cartas del premio salian
 * cortadas por abajo justo en la pantalla donde hay que leerlas para elegir
 * (reportado con captura, *"en modo ascenso las rewards se ven cortadas"*).
 *
 * Ahora el ancho sale del hueco que de verdad hay: manda el ALTO, que es de lo
 * que va corta esta pantalla, y el tope solo evita que tres cartas en una
 * tablet vacia salgan como posters.
 */
@Composable
fun CartasCentradas(
    cartas: List<CardBrief>,
    modifier: Modifier = Modifier,
    ancho: Dp = 190.dp,
    porFila: Int = 3,
    rotulo: (Int) -> String = { "" },
    detalle: (Int) -> String = { "" },
    apagada: (Int) -> Boolean = { false },
    resaltada: (Int) -> Boolean = { false },
    onTocar: ((Int) -> Unit)? = null,
    /** Botones en la carta ampliada, que no cierran el carrusel (decisiones 441 y 462). */
    interruptoresPara: ((Int) -> List<Zoom.Interruptor>)? = null,
) {
    val filas = cartas.indices.chunked(porFila)
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        // Lo que la carta NO es: el relleno de [CartaTocable] y los renglones
        // que lleva debajo.  Se mira si ALGUNA los trae, no la de al lado: en
        // una fila todas miden lo mismo, y calcularlo por carta dejaria la fila
        // escalonada.
        val hayRotulo = cartas.indices.any { rotulo(it).isNotBlank() }
        val hayDetalle = cartas.indices.any { detalle(it).isNotBlank() }
        val extra = 8.dp + (if (hayRotulo) 18.dp else 0.dp) + (if (hayDetalle) 13.dp else 0.dp)

        val cabeEnAlto = if (constraints.hasBoundedHeight && filas.isNotEmpty()) {
            val libre = maxHeight - 14.dp * (filas.size - 1) - extra * filas.size
            // 5/7 es la proporcion de una carta (ver CardFace): el alto que
            // toca a cada fila decide el ancho, no al reves.
            (libre / filas.size) * (5f / 7f)
        } else {
            // Sin tope de alto - dentro de un scroll vertical - no hay nada que
            // repartir y manda el ancho de siempre.
            ancho
        }
        val cabeEnAncho = (maxWidth - 16.dp * (porFila - 1)) / porFila - 8.dp
        // El suelo es para que un hueco absurdo no deje cartas de cero: mas
        // vale que sobresalga a que desaparezca.
        val real = minOf(ancho, cabeEnAlto, cabeEnAncho).coerceAtLeast(56.dp)

        Column(
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            filas.forEach { fila ->
                Row(
                    horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.Top,
                ) {
                    fila.forEach { i ->
                        CartaTocable(
                            carta = cartas[i],
                            modifier = Modifier.width(real),
                            rotulo = rotulo(i),
                            detalle = detalle(i),
                            apagada = apagada(i),
                            resaltada = resaltada(i),
                            serie = cartas,
                            enSerie = i,
                            interruptoresPara = interruptoresPara,
                            onTocar = onTocar?.let { f -> { f(i) } },
                        )
                    }
                }
            }
        }
    }
}

/**
 * Una fila de una lista de cosas que se compran o se eligen.
 *
 * @param apagada igual que en [CartaTocable]: se ve, no desaparece.
 */
@Composable
fun FilaDeLista(
    titulo: String,
    detalle: String = "",
    valor: String = "",
    apagada: Boolean = false,
    resaltada: Boolean = false,
    onTocar: (() -> Unit)? = null,
    /** Cuantas lineas del detalle se ven.  El bazar las quiere todas (decision 295). */
    lineasDetalle: Int = 3,
    /** Algo delante del titulo (los colores de una reliquia, decision 749). */
    marca: (@Composable () -> Unit)? = null,
    contenido: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(if (resaltada) Mana.mezcla(Neo.Acento, 0.14f) else Neo.Panel)
            .border(
                1.dp,
                if (resaltada) Neo.Acento.copy(alpha = 0.6f) else Neo.Borde,
                RoundedCornerShape(10.dp),
            )
            .then(if (onTocar != null && !apagada) Modifier.clickable { onTocar() } else Modifier)
            .padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                if (marca != null) {
                    marca()
                    Spacer(Modifier.width(6.dp))
                }
                Text(
                    titulo,
                    color = if (apagada) Neo.TextoSuave else Neo.Texto,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                }
                if (detalle.isNotBlank()) {
                    Text(
                        detalle,
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 11.sp),
                        maxLines = lineasDetalle,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            if (valor.isNotBlank()) {
                Spacer(Modifier.width(12.dp))
                Text(
                    valor,
                    // Lo que no te llega se ve apagado, NO se esconde: saber
                    // cuanto te falta es informacion.
                    color = if (apagada) Neo.Peligro.copy(alpha = 0.75f) else Neo.Acento,
                    style = TextStyle(
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                    ),
                )
            }
        }
        contenido()
    }
}

/**
 * Un campo de texto de una linea, con el aspecto del resto del juego.
 *
 * No es un `TextField` de Material por lo mismo que los botones: aquel trae 56
 * dp de alto, su etiqueta flotante y su linea de subrayado, y aqui hace falta
 * una caja con texto dentro.
 */
@Composable
fun CampoDeTexto(
    valor: String,
    modifier: Modifier = Modifier,
    marcador: String = "",
    numerico: Boolean = false,
    oculto: Boolean = false,
    onCambio: (String) -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Neo.Mesa)
            .border(1.dp, Neo.Borde, RoundedCornerShape(8.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (valor.isEmpty() && marcador.isNotEmpty()) {
            Text(marcador, color = Neo.TextoSuave, style = TextStyle(fontSize = 14.sp))
        }
        BasicTextField(
            value = valor,
            onValueChange = { texto ->
                onCambio(if (numerico) texto.filter { it.isDigit() } else texto)
            },
            singleLine = true,
            textStyle = TextStyle(fontSize = 14.sp, color = Neo.Texto),
            cursorBrush = SolidColor(Neo.Acento),
            // El modo streamer: la IP que se escribe sale en puntos.
            visualTransformation = if (oculto) androidx.compose.ui.text.input.PasswordVisualTransformation()
                else androidx.compose.ui.text.input.VisualTransformation.None,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/**
 * Un grupo de opciones excluyentes: modalidad, dificultad, pestanyas.
 *
 * Todas a la vista y no un desplegable: son dos o cuatro, y un desplegable
 * esconde la mitad de la decision detras de un toque.
 */
@Composable
fun Opciones(
    opciones: List<String>,
    elegida: Int,
    modifier: Modifier = Modifier,
    /** Pegadas a la derecha (decision 482: el editor a una mano). */
    alDerecha: Boolean = false,
    onElegir: (Int) -> Unit,
) {
    // FilaQueSalta y no Row: con cuatro opciones en una columna estrecha
    // ("Facil / Normal / Dificil / Experta" en un movil) la ultima se quedaba
    // sin ancho y su texto se partia en una letra por linea.  Ahora, si no
    // cabe, baja entera a la linea siguiente.  Y el texto no se parte nunca.
    FilaQueSalta(modifier, alDerecha) {
        opciones.forEachIndexed { i, texto ->
            val activa = i == elegida
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (activa) Mana.mezcla(Neo.Acento, 0.22f) else Neo.Panel)
                    .border(
                        1.dp,
                        if (activa) Neo.Acento else Neo.Borde,
                        RoundedCornerShape(8.dp),
                    )
                    .clickable { onElegir(i) }
                    .padding(horizontal = 14.dp, vertical = 9.dp),
            ) {
                Text(
                    texto,
                    color = if (activa) Neo.Texto else Neo.TextoSuave,
                    style = TextStyle(
                        fontSize = 13.sp,
                        fontWeight = if (activa) FontWeight.Bold else FontWeight.Normal,
                    ),
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * UNA FILA DE BOTONES QUE, SI NO CABE, SIGUE EN LA LINEA DE ABAJO.
 *
 * Es lo que hay que usar para una fila de botones u opciones en una columna
 * que no se sabe lo ancha que va a ser - o sea, en cualquier pantalla que
 * tenga que valer para un movil y para una tablet.  Con un `Row` el ultimo
 * hijo se queda con lo que sobre, y eso en un movil puede ser nada: "Experta"
 * salia letra a letra y el boton "Nuevo" del cuartel, vacio (25-09-2026).
 */
/**
 * Como [FilaQueSalta], pero el contenido es un `RowScope` (lo que reciben las
 * cabeceras en `derecha`), alineado a la derecha.  `FlowRowScope` es un
 * `RowScope`, asi que lo que se escribio para un Row vale tal cual.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun FilaQueSaltaFila(
    modifier: Modifier = Modifier,
    /** A la derecha (lo de siempre, botones de accion) o a la izquierda. */
    alFinal: Boolean = true,
    contenido: @Composable RowScope.() -> Unit,
) {
    androidx.compose.foundation.layout.FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp, if (alFinal) Alignment.End else Alignment.Start),
        verticalArrangement = Arrangement.spacedBy(6.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        contenido()
    }
}

/**
 * UNA CABECERA QUE EN VERTICAL SE PARTE EN DOS (decision 281).
 *
 * Para las cabeceras propias (con fondo, buscador o boton grande) que no son
 * [CabeceraDeModo]: [inicio] es lo de la izquierda - volver y el titulo, con su
 * `weight` - y [acciones] lo de la derecha.  Con sitio, todo en una fila como
 * siempre; en una pantalla estrecha, las acciones bajan a una fila que salta,
 * alineada a la derecha.  En un Row, un buscador de 280 dp dejaba al titulo a
 * cero y salia letra a letra.
 */
@Composable
fun CabeceraAdaptable(
    modifier: Modifier = Modifier,
    inicio: @Composable RowScope.() -> Unit,
    acciones: @Composable RowScope.() -> Unit = {},
) {
    if (LocalPantallaEstrecha.current) {
        Column(modifier) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) { inicio() }
            FilaQueSaltaFila(Modifier.fillMaxWidth().padding(top = 6.dp)) { acciones() }
        }
    } else {
        Row(modifier, verticalAlignment = Alignment.CenterVertically) {
            inicio()
            acciones()
        }
    }
}

/**
 * Una fila que en vertical salta (decision 281): `Row` con sitio y `FlowRow`
 * en una pantalla estrecha, con el mismo contenido (un `weight` sigue valiendo:
 * en un `FlowRow` llena lo que queda de su linea).  Para las filas de abajo de
 * una pantalla - tierra, botones, salir - que en un movil en vertical no caben
 * y estrujaban lo de la izquierda.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun FilaAdaptable(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.Start,
    contenido: @Composable RowScope.() -> Unit,
) {
    if (LocalPantallaEstrecha.current) {
        androidx.compose.foundation.layout.FlowRow(
            modifier,
            horizontalArrangement = horizontalArrangement,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) { contenido() }
    } else {
        Row(modifier, horizontalArrangement = horizontalArrangement, verticalAlignment = Alignment.CenterVertically) {
            contenido()
        }
    }
}

/**
 * DOS COLUMNAS QUE EN VERTICAL SON PESTANYAS (decision 281).
 *
 * En horizontal, una al lado de la otra con sus pesos, como siempre.  En una
 * pantalla estrecha no caben las dos (cada una se quedaba con ~180 dp y su
 * texto salia letra a letra), y apilarlas obliga a meter una lista dentro de
 * otra, que Compose no deja.  Asi que se ve UNA, a todo el ancho, y dos
 * pestanyas arriba cambian de una a otra.
 */
@Composable
fun DosPaneles(
    etiquetas: Pair<String, String>,
    modifier: Modifier = Modifier,
    pesoIzquierda: Float = 1f,
    pesoDerecha: Float = 1f,
    separacion: Dp = 12.dp,
    /** En vertical, la que sale primero (0 la izquierda, 1 la derecha). */
    primera: Int = 0,
    /** Con sitio, la de la izquierda con este ancho fijo (y la otra con lo que sobre) en vez de por pesos. */
    anchoIzquierda: Dp? = null,
    /** Las dos pestanyas pegadas a la derecha, donde llega el pulgar (decision 482). */
    pestanyasALaDerecha: Boolean = false,
    izquierda: @Composable () -> Unit,
    derecha: @Composable () -> Unit,
) {
    if (LocalPantallaEstrecha.current) {
        var cual by rememberSaveable { mutableIntStateOf(primera) }
        // Cada pestanya guarda su estado al salir de ella (decision 788): sin
        // esto, la que se oculta se tira entera y al volver la lista empieza
        // otra vez arriba.  Discord: *"when you change back to catalogue it
        // takes you back to the beginning"*.  Las listas de Compose guardan su
        // posicion con rememberSaveable, que es justo lo que esto conserva.
        val guardado = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
        Column(modifier) {
            Opciones(
                listOf(etiquetas.first, etiquetas.second),
                cual,
                Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                alDerecha = pestanyasALaDerecha,
            ) { cual = it }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                guardado.SaveableStateProvider(cual) {
                    if (cual == 0) izquierda() else derecha()
                }
            }
        }
    } else {
        Row(modifier) {
            if (anchoIzquierda != null) {
                Box(Modifier.width(anchoIzquierda).fillMaxHeight()) { izquierda() }
            } else {
                Box(Modifier.weight(pesoIzquierda).fillMaxSize()) { izquierda() }
            }
            Spacer(Modifier.width(separacion))
            Box(Modifier.weight(pesoDerecha).fillMaxSize()) { derecha() }
        }
    }
}

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun FilaQueSalta(modifier: Modifier = Modifier, alDerecha: Boolean = false, contenido: @Composable () -> Unit) {
    androidx.compose.foundation.layout.FlowRow(
        modifier,
        horizontalArrangement = if (alDerecha) Arrangement.spacedBy(8.dp, Alignment.End) else Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        contenido()
    }
}

/** "No hay nada aqui": un callejon sin salida siempre tiene que decir por que. */
@Composable
fun Vacio(mensaje: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
        Text(
            mensaje,
            color = Neo.TextoSuave,
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

/**
 * UNA FILA QUE SE PARTE en vez de salirse por el borde.
 *
 * Es el arreglo de un fallo que Compose comete **en silencio**: un `Row` con
 * cinco pastillas o cuatro botones no encoge ni avisa - mide lo que mide y lo
 * que no cabe **se recorta**, asi que en un movil el ultimo boton simplemente
 * no esta.  Es exactamente la misma familia de fallo que la decision 80 (el
 * botin cortado) y la 40 (los contadores fuera de la barra): no da error, solo
 * desaparece.
 *
 * Con esto, lo que no cabe baja a la linea de abajo.  Se usa en todas las
 * botoneras y marcadores de las campanas, que es donde hay mas de tres cosas
 * seguidas.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun FilaQueSeParte(
    modifier: Modifier = Modifier,
    horizontalArrangement: Arrangement.Horizontal = Arrangement.spacedBy(8.dp),
    verticalArrangement: Arrangement.Vertical = Arrangement.spacedBy(8.dp),
    contenido: @Composable androidx.compose.foundation.layout.FlowRowScope.() -> Unit,
) {
    androidx.compose.foundation.layout.FlowRow(
        modifier = modifier,
        horizontalArrangement = horizontalArrangement,
        verticalArrangement = verticalArrangement,
        content = contenido,
    )
}
