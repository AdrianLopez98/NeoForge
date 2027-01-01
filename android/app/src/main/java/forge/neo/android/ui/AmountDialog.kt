package forge.neo.android.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * EL DIALOGO DE CANTIDADES: "reparte N entre estos".
 *
 * Es la otra mitad del paso 4 y la ultima interaccion que contestaba sola.
 * Hermano de [PromptDialog] pero **no una variante suya**: alli se contesta
 * *cuales*, aqui *cuanto a cada uno*, y eso cambia todo lo de dentro - hay un
 * contador que tiene que cuadrar, un suelo y un techo por fila, y una regla de
 * orden.  Ver [Pregunta.Repartir] para los tres sitios de los que llega.
 *
 * Cuatro decisiones que se ven en el codigo:
 *
 * 1. **Aceptar no se enciende hasta que la suma cuadre.**  En Magic no se puede
 *    dejar danyo sin asignar, y un reparto que no suma el total lo rechaza el
 *    motor - o sea que dejarlo pulsar solo sirve para que el jugador descubra
 *    el problema despues y sin saber cual era.
 *
 * 2. **La carta se toca para sumar.**  Los botones de mas y menos siguen ahi
 *    (44 dp, que es lo que mide un dedo), pero repartir cinco puntos entre dos
 *    bloqueadores tocando las cartas es un gesto y no cinco punterias.  Y la
 *    pulsacion larga sigue siendo el zoom, igual que en todas partes.
 *
 * 3. **"Repartir solo" existe siempre.**  Es la salida cuando no apetece
 *    pensar - y ademas es lo que impide que este dialogo pueda atascar una
 *    partida el dia que llegue un reparto raro donde las cuentas no cuadren a
 *    mano.
 *
 * 4. **"No asignar" solo sale si el motor lo admite.**  No es lo mismo que
 *    repartir ceros: el motor lo espera como respuesta nula.  Ver
 *    [Respuesta.Repartidas].
 */
@Composable
internal fun RepartoDialog(p: Pregunta.Repartir, onResponder: (Respuesta) -> Unit) {

    // Atado A LA PREGUNTA, igual que en el dialogo de elegir: dos repartos
    // seguidos (dos atacantes bloqueados en el mismo combate) no pueden heredar
    // los numeros del anterior.
    val cantidades = remember(p) {
        mutableStateListOf<Int>().apply { addAll(arranque(p)) }
    }

    val gastado = cantidades.sum()
    val queda = p.total - gastado
    val cuadra = queda == 0

    fun suelo(i: Int): Int = if (p.minimoUno) minOf(1, p.filas[i].tope) else 0

    // El danyo de combate va con las reglas del escritorio (ver ReglasReparto):
    // el defensor espera siempre a que los bloqueadores tengan el letal, haya
    // orden entre ellos o no.  Los demas repartos siguen con la regla de abajo.
    val reglas = remember(p) {
        p.defensor?.let { d -> ReglasReparto(p.total, p.filas.map { it.letal }, d, !p.enOrden) }
    }

    /**
     * La regla de ordenacion de bloqueadores: no se le puede dar nada a una
     * fila hasta que las anteriores tengan danyo LETAL.  Es regla de Magic, y
     * comprobarla aqui evita que el motor rechace el reparto entero.
     */
    fun leTocaA(i: Int): Boolean {
        if (reglas != null) return !reglas.esperando(cantidades, i)
        if (!p.enOrden) return true
        for (j in 0 until i) {
            if (cantidades[j] < p.filas[j].letal) return false
        }
        return true
    }

    fun sumar(i: Int, cuanto: Int) {
        val quiere = cantidades[i] + cuanto
        if (quiere < suelo(i) || quiere > p.filas[i].tope) return
        if (cuanto > 0 && (queda <= 0 || !leTocaA(i))) return
        if (reglas != null) {
            // Puede tocar OTRAS filas: quitarle el letal a un bloqueador borra
            // lo que iba al defensor.  Por eso vuelve el reparto entero.
            val nuevo = reglas.sumar(cantidades, i, cuanto) ?: return
            for (j in cantidades.indices) cantidades[j] = nuevo[j]
            return
        }
        cantidades[i] = quiere
    }

    /**
     * ESCRIBIR EL NUMERO (decision 257, Discord: *"you could edit the number
     * directly instead of having to manualy click the + a thousand times ... I
     * had to manualy click 44 times"*).  Se recorta a lo que cabe - entre el
     * suelo y lo que queda mas lo que ya tiene, sin pasar del tope - y pasa por
     * [sumar], asi que las reglas del orden y del letal valen igual.
     */
    fun poner(i: Int, n: Int) {
        val maximo = minOf(p.filas[i].tope, cantidades[i] + queda)
        val quiere = n.coerceIn(suelo(i), maxOf(suelo(i), maximo))
        if (quiere != cantidades[i]) sumar(i, quiere - cantidades[i])
    }

    // A cual se le esta escribiendo el numero, o -1.
    var editando by remember(p) { mutableStateOf(-1) }
    if (editando in cantidades.indices) {
        val i = editando
        EditorDeNumero(
            nombre = p.filas[i].etiqueta,
            actual = cantidades[i],
            maximo = minOf(p.filas[i].tope, cantidades[i] + queda),
        ) { n ->
            if (n != null) poner(i, n)
            editando = -1
        }
        return
    }

    // ⚠️ EN UN MOVIL LA CABECERA SE VA A UN LADO.
    //
    // Apilado - cabecera, cartas, botonera - en 411 dp de alto a las cartas les
    // quedaban ~45 dp: un "LETAL" rojo tapando un sello, y un "..." donde iba
    // el nombre del otro bloqueador (reportado con captura, 26-09-2026).  Un
    // movil en horizontal lo que tiene de sobra es ANCHO, asi que la carta que
    // pregunta, el titulo y la ayuda pasan a una columna a la izquierda, y cada
    // objetivo pone sus botones AL LADO de su carta y no debajo.  Las cartas se
    // quedan con casi todo el alto del panel.
    val tumbado = LocalPantallaCorta.current

    // ⚠️ EN VERTICAL EL PIE NO CABE EN UNA FILA (decision 360; Discord, 14-10-2026, con
    // captura: "I can't seem to confirm damage on this screen").  Contador,
    // Reiniciar, Repartir solo y Aceptar miden mas que un movil de pie, y el
    // que se quedaba fuera por la derecha era justo Aceptar: el motor
    // esperando una respuesta que no se podia dar.  Sin ancho, dos filas, y
    // Aceptar abajo a la derecha, entero.
    val pie: @Composable () -> Unit = {
        val herramientas: @Composable () -> Unit = {
            BotonPlano(tr("Reiniciar")) {
                val de0 = arranque(p)
                for (i in cantidades.indices) cantidades[i] = de0[i]
            }
            Spacer(Modifier.width(8.dp))

            // La salida de emergencia.  Reparte lo legal y lo deja a la vista
            // para que se revise antes de aceptar: si ademas contestara, un
            // toque de mas mandaria un reparto que nadie ha mirado.
            // Sin letales (contadores, danyo que no es de combate) reparte A
            // PARTES IGUALES y lo dice; con ellos, letal en orden (decision 257).
            BotonPlano(if (p.filas.any { it.letal > 0 }) tr("Repartir solo") else tr("A partes iguales")) {
                val auto = automatico(p)
                for (i in cantidades.indices) cantidades[i] = auto[i]
            }
        }
        val contestar: @Composable () -> Unit = {
            if (p.sePuedeSaltar) {
                // NO es repartir ceros: el motor lo espera como respuesta nula.
                BotonPlano(tr("No asignar")) { onResponder(Respuesta.Repartidas(null)) }
                Spacer(Modifier.width(8.dp))
            }

            BotonGrande(tr("Aceptar"), habilitado = cuadra) {
                onResponder(Respuesta.Repartidas(cantidades.toList()))
            }
        }
        val estado: @Composable () -> Unit = {
            Text(
                if (cuadra) tr("cuadra") else tr("quedan {0}", queda),
                color = if (cuadra) Neo.Valido else Neo.Aviso,
                style = TextStyle(fontSize = 13.sp, fontFamily = FontFamily.Monospace),
            )
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            if (!pieEnDosFilas(maxWidth, p.sePuedeSaltar)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    estado()
                    Spacer(Modifier.weight(1f))
                    herramientas()
                    Spacer(Modifier.width(8.dp))
                    contestar()
                }
            } else {
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        estado()
                        Spacer(Modifier.weight(1f))
                        herramientas()
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) { contestar() }
                }
            }
        }
    }

    /** Un objetivo, con su carta de [carta] de alto y su fila de [alto]. */
    @Composable
    fun Objetivo(i: Int, alto: Dp, carta: Dp) {
        val fila = p.filas[i]
        Fila(
            fila = fila,
            alto = alto,
            carta = carta,
            tumbada = tumbado,
            cantidad = cantidades[i],
            puedeSubir = queda > 0 && cantidades[i] < fila.tope && leTocaA(i),
            puedeBajar = cantidades[i] > suelo(i),
            // Se dice QUE esta esperando, en vez de dejar los botones apagados
            // sin mas: unos controles que no responden y no explican por que
            // se leen como un dialogo roto.
            esperando = !leTocaA(i),
            onSumar = { sumar(i, 1) },
            onRestar = { sumar(i, -1) },
            onEditar = { editando = i },
        )
    }

    /**
     * Los objetivos, colocados segun [forma].  El tamanyo de la carta sale de
     * lo que MIDE el hueco de verdad, no de una cifra: ver [medirCarta].
     */
    val objetivos: @Composable (Modifier, Forma) -> Unit = { modificador, forma ->
        // ⚠️ weight(1f, fill = false) NO ES DECORACION (lo pone quien llama):
        // sin el, esta fila se lleva su alto natural, empuja el pie fuera del
        // panel y **el recorte se lo come**.  El sintoma no es una barra de
        // desplazamiento: es un dialogo sin contador y sin Aceptar, o sea una
        // partida bloqueada con el hilo del motor esperando.  Reportado jugando
        // en un movil, con la habilidad de Axebane Guardian y sus cinco colores.
        BoxWithConstraints(modificador.fillMaxWidth()) {
            if (!forma.desplaza) {
                val porFila = enFilas(p.filas.size, forma.filas).coerceAtLeast(1)
                val trozos = p.filas.indices.toList().chunked(porFila)
                val altoFila = (maxHeight - HUECO * (trozos.size - 1)) / trozos.size.coerceAtLeast(1)
                val carta = medirCarta(maxWidth, altoFila, porFila, tumbado)
                Column(verticalArrangement = Arrangement.spacedBy(HUECO)) {
                    for (trozo in trozos) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(HUECO, Alignment.CenterHorizontally),
                        ) {
                            for (i in trozo) Objetivo(i, altoFila, carta)
                        }
                    }
                }
            } else {
                // NO CABEN LEGIBLES: rejilla que se desplaza en vertical, con
                // su barra a un lado.  Veinte bloqueadores (un token de
                // Hornet Queen, una Pack Rat) no caben en ninguna pantalla, y
                // repartirlos no puede depender de que quepan: la carta se
                // queda del tamanyo en que se lee, caben las columnas que
                // quepan, y lo que no, se baja con el dedo.  La cabecera y el
                // pie NO se desplazan: el contador y Aceptar siempre a la vista.
                val carta = forma.carta
                val ancho = anchoDeObjetivo(carta, tumbado)
                val columnas = ((maxWidth - BARRA + HUECO) / (ancho + HUECO)).toInt().coerceAtLeast(1)
                val altoFila = if (tumbado) maxOf(carta, CONTROLES_TUMBADA_ALTO) else carta + DEBAJO_DE_LA_CARTA + 30.dp
                val desliz = rememberScrollState()
                val pista = Neo.Borde
                val mando = Neo.Acento
                Box(
                    Modifier.drawWithContent {
                        drawContent()
                        if (desliz.maxValue > 0) {
                            // La barra se pinta SIEMPRE que haya mas, no solo
                            // al desplazar: es la unica pista de que abajo
                            // quedan bloqueadores sin repartir.
                            val alto = size.height
                            val total = alto + desliz.maxValue
                            val largo = (alto * alto / total).coerceAtLeast(24.dp.toPx())
                            val y = (alto - largo) * desliz.value / desliz.maxValue
                            val x = size.width - 4.dp.toPx()
                            drawRoundRect(pista, Offset(x, 0f), Size(4.dp.toPx(), alto), CornerRadius(2.dp.toPx()))
                            drawRoundRect(mando, Offset(x, y), Size(4.dp.toPx(), largo), CornerRadius(2.dp.toPx()))
                        }
                    },
                ) {
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(desliz).padding(end = BARRA),
                        verticalArrangement = Arrangement.spacedBy(HUECO),
                    ) {
                        for (trozo in p.filas.indices.toList().chunked(columnas)) {
                            Row(
                                Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(HUECO, Alignment.CenterHorizontally),
                            ) {
                                for (i in trozo) Objetivo(i, altoFila, carta)
                            }
                        }
                    }
                }
            }
        }
    }

    // CUAL DE LOS REPARTOS POSIBLES da la carta mas grande EN ESTA PANTALLA.
    //
    // Nada de "un movil es asi y una tablet es asa": con dos objetivos en un
    // movil lo mejor es la cabecera a un lado y las cartas a todo el alto; con
    // cuatro bloqueadores y el defensor, la cabecera arriba y una fila.  Es la
    // idea de `Tablero.repartir` en la mesa (decision 112): se prueban las
    // formas, se mide cada una y se queda la que ensenya mas carta.  Las cuentas
    // de aqui son una ESTIMACION del hueco - sirven para elegir la forma -; el
    // tamanyo final lo mide cada forma con su BoxWithConstraints.
    //
    // Y si ninguna da una carta que se lea, no se encoge mas: se desplaza.
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val ancho = maxWidth
        val alto = if (maxHeight == Dp.Infinity) ancho * 0.5f else maxHeight
        val n = p.filas.size.coerceAtLeast(1)
        val lateral = anchoCabeceraLateral(ancho)
        val altoCabecera = if (p.contexto != null) ALTO_CABECERA_CON_CARTA else ALTO_CABECERA_SIN_CARTA

        val formas = buildList {
            for (cabecera in Cabecera.entries) {
                // La cabecera a un lado solo en pantalla corta: en una tablet
                // el alto sobra y el ancho es de las cartas.
                if (cabecera == Cabecera.LADO && !tumbado) continue
                val w = if (cabecera == Cabecera.LADO) ancho - lateral - HUECO_CABECERA else ancho
                // El pie en dos filas (decision 360) se lleva su alto de las cartas:
                // sin contarlo, se elegiria una forma sin desplazamiento que luego
                // no cabe, y lo que se recorta son los botones de + y -.
                val altoPie = ALTO_PIE + if (pieEnDosFilas(w, p.sePuedeSaltar)) ALTO_SEGUNDA_FILA_PIE else 0.dp
                val h = alto - altoPie - if (cabecera == Cabecera.LADO) 0.dp else altoCabecera
                for (filas in 1..n) {
                    val altoFila = (h - HUECO * (filas - 1)) / filas
                    // Una fila en la que no caben sus botones no vale: el boton
                    // de + recortado es un reparto que no se puede hacer.
                    if (altoFila < altoMinimoDeFila(tumbado)) break
                    add(Forma(cabecera, filas, medirCarta(w, altoFila, enFilas(n, filas), tumbado)))
                }
            }
        }
        val mejor = formas.maxByOrNull { it.carta }
        val forma = if (mejor != null && mejor.carta >= CARTA_LEGIBLE) mejor else Forma(
            cabecera = if (tumbado) Cabecera.LADO else Cabecera.ARRIBA,
            filas = 0,
            // Tumbada, la carta llena el alto de sus botones: no cuesta nada.
            carta = if (tumbado) maxOf(CARTA_LEGIBLE, CONTROLES_TUMBADA_ALTO) else CARTA_LEGIBLE,
            desplaza = true,
        )

        when (forma.cabecera) {
            Cabecera.LADO -> Row(Modifier.fillMaxWidth()) {
                CabeceraLateral(p.titulo, p.ayuda, p.contexto, lateral)
                Spacer(Modifier.width(HUECO_CABECERA))
                Column(Modifier.weight(1f)) {
                    objetivos(Modifier.weight(1f, fill = false), forma)
                    Spacer(Modifier.height(10.dp))
                    pie()
                }
            }

            Cabecera.ARRIBA -> Column(Modifier.fillMaxWidth()) {
                Encabezado(p.titulo, p.ayuda, p.contexto)
                Spacer(Modifier.height(if (tumbado) 8.dp else 14.dp))
                objetivos(Modifier.weight(1f, fill = false), forma)
                Spacer(Modifier.height(if (tumbado) 10.dp else 16.dp))
                pie()
            }
        }
    }
}

/** Donde va la pregunta: a un lado o arriba. */
private enum class Cabecera { LADO, ARRIBA }

/**
 * Una forma de colocar el dialogo, y lo grande que sale la carta con ella.
 * [desplaza]: la rejilla con barra, cuando ninguna forma deja la carta legible.
 */
private data class Forma(val cabecera: Cabecera, val filas: Int, val carta: Dp, val desplaza: Boolean = false)

/** Lo que ocupa un objetivo a lo ancho: su carta y sus botones. */
private fun anchoDeObjetivo(carta: Dp, tumbada: Boolean): Dp =
    if (tumbada) carta * 5f / 7f + COLUMNA_TUMBADA else maxOf(carta * 5f / 7f, ANCHO_DE_CONTROLES)

/** La barra de desplazamiento y su margen. */
private val BARRA = 12.dp


/**
 * La cabecera a un lado: la carta que pregunta con el titulo al lado, y la
 * ayuda debajo.  Su ancho es una PARTE del panel ([anchoCabeceraLateral]), y la
 * carta una parte de ese ancho; con desplazamiento porque la ayuda del danyo de
 * combate son tres lineas largas.
 */
@Composable
private fun CabeceraLateral(titulo: String, ayuda: String, contexto: CardBrief?, ancho: Dp) {
    Column(Modifier.width(ancho).verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.Top) {
            if (contexto != null) {
                Box(
                    Modifier
                        .width(ancho * 0.32f)
                        .combinedClickable(onLongClick = { Zoom.mostrar(contexto) }, onClick = {}),
                ) {
                    CardFace(contexto, Modifier.fillMaxWidth().clickable { Zoom.mostrar(contexto) })
                }
                Spacer(Modifier.width(10.dp))
            }
            Text(
                titulo.ifBlank { tr("El juego está esperando") },
                color = Neo.Texto,
                style = MaterialTheme.typography.titleSmall,
            )
        }
        if (ayuda.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(
                ayuda,
                color = Neo.TextoSuave,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

// ---------------------------------------------------------------------------
// Las medidas.  Lo unico FIJO es lo que mide un dedo (los botones de 44 dp) y
// lo que miden los textos; todo lo demas sale de la pantalla.
// ---------------------------------------------------------------------------

private val HUECO = 12.dp
/** Ancho a partir del cual el pie cabe en una fila (con margen para los idiomas largos). */
private val PIE_EN_UNA_FILA = 540.dp
private val HUECO_CABECERA = 14.dp

/** El pie (estado + botones) con su separacion: lo que mide [BotonGrande]. */
private val ALTO_PIE = 62.dp

/** Lo que anyade la segunda fila del pie: Aceptar (BotonGrande) y su separacion. */
private val ALTO_SEGUNDA_FILA_PIE = 58.dp

/** Si en [ancho] el pie va en dos filas (decision 360).  La misma cuenta para pintarlo y para medirlo. */
private fun pieEnDosFilas(ancho: Dp, conNoAsignar: Boolean): Boolean =
    ancho < PIE_EN_UNA_FILA + (if (conNoAsignar) 130.dp else 0.dp)

/** La cabecera de arriba: con la carta que pregunta, o solo el texto. */
private val ALTO_CABECERA_CON_CARTA = 118.dp
private val ALTO_CABECERA_SIN_CARTA = 64.dp

/** La cabecera lateral: una cuarta parte del panel, entre lo que se lee y lo que estorba. */
private fun anchoCabeceraLateral(panel: Dp): Dp = (panel * 0.24f).coerceIn(150.dp, 260.dp)

/** El hueco del numero en la columna de botones de una fila tumbada. */
private val ANCHO_NUMERO_TUMBADA = 56.dp

/** Y lo que se lleva esa columna, al lado de su carta. */
private val COLUMNA_TUMBADA = ANCHO_NUMERO_TUMBADA + 6.dp

/**
 * Lo que mide de alto esa columna: "letal N", "+", numero, "-" y el subrayado.
 * Por debajo de esto la fila recortaria un boton.
 */
private val CONTROLES_TUMBADA_ALTO = 44.dp * 2 + 34.dp + 18.dp + 8.dp

/** En la fila de tablet, lo que va DEBAJO de la carta: "letal N", botones y subrayado. */
private val DEBAJO_DE_LA_CARTA = 44.dp + 34.dp

/**
 * Por debajo de este alto el nombre de una carta deja de leerse.  No es un
 * tamanyo que se imponga: es el SUELO a partir del cual se prefiere desplazar
 * a encoger (la rejilla con barra).  Medido en el emulador: a 150 dp el nombre y el texto se leen, a
 * 50 no queda ni el nombre.
 */
private val CARTA_LEGIBLE = 120.dp

/** Por debajo de esto una carta no se lee: esa forma no vale. */
private val CARTA_MINIMA = 56.dp

private fun altoMinimoDeFila(tumbada: Boolean): Dp =
    if (tumbada) CONTROLES_TUMBADA_ALTO else CARTA_MINIMA + DEBAJO_DE_LA_CARTA

private fun enFilas(a: Int, b: Int): Int = (a + b - 1) / b

/**
 * EL ALTO DE LA CARTA en un hueco de [ancho] x [alto] con [porFila] objetivos.
 *
 * Lo pone lo que antes se acabe: el alto de la fila (menos lo que va debajo, si
 * no es tumbada) o el ancho que le toca (menos su columna de botones, si lo es),
 * en proporcion 5:7.  Y nunca mas ancha que un cuarto del hueco: en una tablet
 * con un solo objetivo saldria un cartel de pantalla entera.
 */
private fun medirCarta(ancho: Dp, alto: Dp, porFila: Int, tumbada: Boolean): Dp {
    val cuota = (ancho - HUECO * (porFila - 1)) / porFila.coerceAtLeast(1)
    val util = if (tumbada) cuota - COLUMNA_TUMBADA else cuota
    val anchoCarta = util.coerceAtMost(ancho * 0.25f)
    val porAlto = if (tumbada) alto else alto - DEBAJO_DE_LA_CARTA
    return minOf(porAlto, anchoCarta * 7f / 5f).coerceAtLeast(0.dp)
}

// ---------------------------------------------------------------------------
// Una fila: la cara, el numero y los dos botones
// ---------------------------------------------------------------------------

/**
 * Lo que mide la fila de controles: los dos botones de 44 dp - que **no se
 * encogen**, porque 44 es lo que mide un dedo - y el numero de en medio.
 *
 * La columna de cada objetivo nunca baja de aqui, aunque su carta sea mas
 * estrecha.  Sin esto, en cuanto la carta se encogia la fila se salia por los
 * lados y **el boton de + se quedaba fuera**: se podia restar pero no sumar,
 * que es la mitad del dialogo.
 */
private val ANCHO_DE_CONTROLES = 140.dp

/**
 * El hueco del numero.  Era de 24 dp y ahi no cabe un "21": con 32 puntos de
 * arrollar repartiendose, el numero que decide la jugada salia partido.
 */
private val ANCHO_NUMERO = 48.dp

@Composable
private fun Fila(
    fila: Reparto,
    alto: Dp,
    carta: Dp,
    tumbada: Boolean,
    cantidad: Int,
    puedeSubir: Boolean,
    puedeBajar: Boolean,
    esperando: Boolean,
    onSumar: () -> Unit,
    onRestar: () -> Unit,
    onEditar: () -> Unit = {},
) {
    val letal = fila.letal > 0 && cantidad >= fila.letal
    val realce by animateFloatAsState(
        targetValue = if (letal) 1f else 0f,
        animationSpec = tween(140),
        label = tr("letal"),
    )

    if (tumbada) {
        FilaTumbada(fila, carta, cantidad, letal, realce, puedeSubir, puedeBajar, esperando, onSumar, onRestar, onEditar)
        return
    }

    // ⚠️ LA CARTA SE QUEDA CON LO QUE SOBRA, Y NO AL REVES.
    //
    // Antes el ancho de la carta salia de restarle al alto una cifra fija por
    // "lo que va debajo" (82 dp).  Lo de debajo medía mas - el "letal 4", el
    // contador, el aviso del orden, el subrayado - y la fila, que tiene su alto
    // contado, **recortaba justo el final: el numero y los botones**.  Con 32
    // puntos de arrollar que repartir, el dialogo se quedaba sin lo unico que
    // hay que leer (reportado con captura, 23-09-2026).
    //
    // Ahora no hay cuenta que se pueda quedar corta: la columna ocupa el alto
    // que hay, los controles se miden solos, y la carta coge el resto con su
    // proporcion 5:7 - hasta [carta], que es lo que le toca de ancho en esta
    // pantalla (ver medirCarta).
    Column(
        Modifier.heightIn(max = alto).widthIn(min = ANCHO_DE_CONTROLES),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CaraTocable(
            fila, cantidad, letal, puedeSubir, onSumar,
            Modifier
                .weight(1f, fill = false)
                .heightIn(max = carta)
                .aspectRatio(5f / 7f, matchHeightConstraintsFirst = true),
        )

        if (fila.detalle.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                fila.detalle,
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.height(6.dp))

        Row(verticalAlignment = Alignment.CenterVertically) {
            Paso("-", puedeBajar, onRestar)
            NumeroDeFila(cantidad, letal, onEditar)
            Paso("+", puedeSubir, onSumar)
        }

        // El aviso del orden, y solo cuando aplica.  Sin el, los botones
        // apagados de la tercera carta no dicen por que estan apagados.
        if (esperando) {
            Spacer(Modifier.height(2.dp))
            Text(
                tr("letal antes"),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 9.sp),
                maxLines = 1,
            )
        }

        // Un subrayado que crece con el realce.  Es adorno, pero adorno que
        // EXPLICA (seccion 7.1): marca la fila que ya esta resuelta.
        //
        // Su hueco se reserva SIEMPRE, aunque no se pinte: la carta se queda con
        // lo que sobra (ver arriba), asi que si el subrayado solo ocupara sitio
        // al existir, la fila que llega a letal encogeria su carta y subiria sus
        // botones - las columnas bailando justo mientras se reparte.
        Spacer(Modifier.height(3.dp))
        Box(
            Modifier
                .width(ANCHO_DE_CONTROLES * realce)
                .height(2.dp)
                .background(Neo.Peligro),
        )
    }
}

/**
 * La fila de un movil: la carta con todo el alto que hay y los controles en
 * columna a su derecha, "+" arriba y "-" abajo como en un selector.
 *
 * Debajo de la carta no cabe nada en 411 dp sin que la carta lo pague, y al
 * lado sobra: dos bloqueadores con su columna de botones son ~450 dp de un
 * ancho de ~650.
 */
@Composable
private fun FilaTumbada(
    fila: Reparto,
    carta: Dp,
    cantidad: Int,
    letal: Boolean,
    realce: Float,
    puedeSubir: Boolean,
    puedeBajar: Boolean,
    esperando: Boolean,
    onSumar: () -> Unit,
    onRestar: () -> Unit,
    onEditar: () -> Unit = {},
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        CaraTocable(
            fila, cantidad, letal, puedeSubir, onSumar,
            Modifier
                .height(carta)
                .aspectRatio(5f / 7f, matchHeightConstraintsFirst = true),
        )
        Spacer(Modifier.width(6.dp))
        Column(
            Modifier.width(ANCHO_NUMERO_TUMBADA),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (fila.detalle.isNotBlank()) {
                Text(
                    fila.detalle,
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 11.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
            }
            Paso("+", puedeSubir, onSumar)
            NumeroDeFila(cantidad, letal, onEditar)
            Paso("-", puedeBajar, onRestar)
            if (esperando) {
                Spacer(Modifier.height(2.dp))
                Text(
                    tr("letal antes"),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 9.sp),
                    maxLines = 1,
                )
            }
            // El mismo subrayado que la fila de tablet, y con su hueco siempre
            // reservado por lo mismo: que la columna no baile al llegar a letal.
            Spacer(Modifier.height(3.dp))
            Box(
                Modifier
                    .width(44.dp * realce)
                    .height(2.dp)
                    .background(Neo.Peligro),
            )
        }
    }
}

/**
 * El numero de una fila.  Amarillo al llegar a letal: es el numero que hay que
 * mirar, y asi se lee de lejos cual ya muere sin buscar la etiqueta.
 */
@Composable
private fun NumeroDeFila(cantidad: Int, letal: Boolean, onEditar: () -> Unit = {}) {
    // Tocarlo abre [EditorDeNumero] (decision 257).  No es un campo de texto
    // aqui mismo: al salir el teclado el dialogo se recoloca, el campo se
    // vuelve a crear y pierde el foco - el teclado se abria y se cerraba solo.
    Text(
        "" + cantidad,
        color = when {
            letal -> Neo.Aviso
            cantidad > 0 -> Neo.Texto
            else -> Neo.TextoSuave
        },
        modifier = Modifier
            .width(ANCHO_NUMERO)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onEditar),
        textAlign = TextAlign.Center,
        maxLines = 1,
        style = TextStyle(
            fontSize = 26.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline,
        ),
    )
}

/**
 * ESCRIBIR CUANTOS A UNO (decision 257): un panel pequeno en lugar del reparto,
 * con SU PROPIO TECLADO de numeros.
 *
 * No el del sistema: al abrirse, Android desplaza la ventana para dejar a la
 * vista el campo Y el dialogo sube por su `imePadding` - las dos cosas a la
 * vez, y el panel acababa por encima de la pantalla (visto en el emulador).
 * Diez botones dentro del panel no mueven nada, y en un juego se pulsan mejor.
 * El primer numero que se pulsa sustituye al que habia.
 */
@Composable
private fun EditorDeNumero(nombre: String, actual: Int, maximo: Int, onListo: (Int?) -> Unit) {
    var texto by remember { mutableStateOf("" + actual) }
    var fresco by remember { mutableStateOf(true) }
    fun tecla(d: Char) {
        val base = if (fresco) "" else texto
        fresco = false
        texto = (base + d).trimStart('0').take(4).ifEmpty { "0" }
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                tr("¿Cuántos a {0}? (hasta {1})", nombre, maximo),
                color = Neo.Texto,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Box(
                Modifier
                    .width(110.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Neo.Mesa)
                    .border(1.dp, Neo.Acento, RoundedCornerShape(8.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    texto,
                    color = if ((texto.toIntOrNull() ?: 0) > maximo) Neo.Aviso else Neo.Texto,
                    style = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace),
                    maxLines = 1,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        for (fila in listOf("12345", "67890")) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (d in fila) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        BotonPlano("" + d) { tecla(d) }
                    }
                }
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (fila == "12345") {
                        BotonPlano("⌫") {
                            fresco = false
                            texto = texto.dropLast(1).ifEmpty { "0" }
                        }
                    } else {
                        BotonPlano(tr("Todo")) {
                            fresco = false
                            texto = "" + maximo
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            BotonPlano(tr("Cancelar")) { onListo(null) }
            Spacer(Modifier.width(8.dp))
            BotonGrande(tr("Aceptar")) { onListo(texto.toIntOrNull()) }
        }
    }
}

/**
 * La carta de un objetivo.  Tocarla suma uno; la pulsacion larga amplia, igual
 * que en la mesa y en el dialogo de elegir.  Que el mismo gesto signifique lo
 * mismo en todas partes es la mitad de que una interfaz se aprenda sola.
 */
@Composable
private fun CaraTocable(
    fila: Reparto,
    cantidad: Int,
    letal: Boolean,
    puedeSubir: Boolean,
    onSumar: () -> Unit,
    modifier: Modifier,
) {
    Box(
        modifier.combinedClickable(
            onLongClick = { Zoom.mostrar(fila.carta) },
            onClick = { if (puedeSubir) onSumar() },
        ),
    ) {
        Cara(fila, Modifier.fillMaxSize(), destacada = letal)
        if (letal) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Neo.Peligro)
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            ) {
                // "LETAL" escrito y no una calavera: en una fila de
                // bloqueadores hay que saber de un vistazo cual muere, y un
                // icono que hay que aprenderse no sirve la primera vez.
                Text(
                    if (cantidad > fila.letal) tr("LETAL") + " +" + (cantidad - fila.letal) else tr("LETAL"),
                    color = Neo.Texto,
                    style = TextStyle(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                    // Sin esto, en una carta estrecha se partia letra a letra
                    // ("LE / TA / L") y tapaba la carta entera.
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}

/**
 * La cara de una fila.  Tres tipos, y son los tres que llegan de verdad: una
 * CARTA (un bloqueador, un objetivo), un COLOR (la tierra de filtro) y
 * cualquier otra cosa - que en la practica es un jugador o el defensor.
 */
@Composable
private fun Cara(fila: Reparto, modifier: Modifier, destacada: Boolean) {
    when {
        fila.carta != null -> CardFace(
            carta = fila.carta,
            modifier = modifier,
            destacada = destacada,
        )

        fila.mascara >= 0 -> BoxWithConstraints(
            modifier
                .aspectRatio(5f / 7f)
                .clip(RoundedCornerShape(10.dp))
                .background(Mana.mezcla(Mana.color(fila.mascara), 0.20f))
                .border(1.dp, Mana.color(fila.mascara), RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center,
        ) {
            val lado = maxWidth
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // La pastilla crece con la carta: es lo unico que hay que ver
                // de un color, asi que se lleva casi la mitad del ancho.
                PastillaSuelta(fila.mascara, tamano = lado * 0.44f)
                Spacer(Modifier.height(8.dp))
                Text(
                    fila.etiqueta,
                    color = Neo.Texto,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                )
            }
        }

        else -> Box(
            modifier
                .aspectRatio(5f / 7f)
                .clip(RoundedCornerShape(10.dp))
                .background(Neo.Panel)
                .border(1.dp, if (destacada) Neo.Peligro else Neo.Borde, RoundedCornerShape(10.dp))
                .padding(10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                fila.etiqueta,
                color = Neo.Texto,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** El boton de un punto.  Redondo y de 44 dp, que es lo que mide un dedo. */
@Composable
private fun Paso(signo: String, habilitado: Boolean, onPulsar: () -> Unit) {
    val interaccion = remember { MutableInteractionSource() }
    val pulsado by interaccion.collectIsPressedAsState()
    val escala by animateFloatAsState(
        targetValue = if (pulsado && habilitado) 0.9f else 1f,
        animationSpec = tween(100),
        label = "paso",
    )
    Box(
        Modifier
            .scale(escala)
            .size(44.dp)
            .clip(CircleShape)
            .background(if (habilitado) Mana.mezcla(Neo.Acento, 0.30f) else Neo.Panel)
            .border(1.dp, if (habilitado) Neo.Acento else Neo.Borde, CircleShape)
            .clickable(
                enabled = habilitado,
                interactionSource = interaccion,
                indication = null,
                onClick = onPulsar,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            signo,
            color = if (habilitado) Neo.Texto else Mana.mezcla(Neo.TextoSuave, 0.45f),
            style = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold),
        )
    }
}

// ---------------------------------------------------------------------------
// Las cuentas
// ---------------------------------------------------------------------------

/**
 * Con que reparto se abre.
 *
 * Lo normal es que lo mande quien pregunta ([Pregunta.Repartir.inicial]): para
 * el danyo de combate es letal en orden, y para un combo de mana es cero a
 * proposito - entre {R}{R} y {W}{W} no hay respuesta por defecto.  El respaldo
 * de aqui es el minimo legal, que es lo unico que se puede suponer sin saber de
 * que reparto se trata.
 */
private fun arranque(p: Pregunta.Repartir): List<Int> {
    if (p.inicial.size == p.filas.size) return p.inicial
    val uno = p.minimoUno && p.total >= p.filas.size
    return p.filas.map { if (uno) minOf(1, it.tope) else 0 }
}

/**
 * UN REPARTO LEGAL SIN PENSAR: lo que hace "Repartir solo".
 *
 * Legal quiere decir dos cosas: que sume exactamente el total y que ninguna
 * fila pase de su tope.  Con letales (el danyo de combate) reparte letal en
 * orden, que es lo que se quiere casi siempre; sin ellos llena en orden, que es
 * lo mismo que hace el escritorio en `AmountDialog.autoSplit`.
 */
private fun automatico(p: Pregunta.Repartir): List<Int> {
    val fuera = MutableList(p.filas.size) { 0 }
    if (p.filas.isEmpty() || p.total <= 0) return fuera
    // Sin letales: A PARTES IGUALES (decision 257, Discord: *"the split for me
    // just puts all of the counters into the first creature"*).  Es
    // `EvenSplit` del escritorio (por el jar).
    if (p.filas.none { it.letal > 0 }) {
        val parte = forge.neo.match.EvenSplit.of(p.filas.map { it.tope }, p.total, p.minimoUno)
        for (i in fuera.indices) fuera[i] = parte[i]
        return fuera
    }

    var queda = p.total
    if (p.minimoUno) {
        for (i in fuera.indices) {
            if (queda <= 0) break
            fuera[i] = minOf(1, p.filas[i].tope)
            queda -= fuera[i]
        }
    }
    for (i in fuera.indices) {
        if (queda <= 0) break
        // Con letal se da lo justo para matar; sin el, lo que quepa.
        val quiere = if (p.filas[i].letal > 0) p.filas[i].letal else p.filas[i].tope
        val hueco = minOf(queda, (minOf(quiere, p.filas[i].tope) - fuera[i]).coerceAtLeast(0))
        fuera[i] += hueco
        queda -= hueco
    }
    // El exceso HAY QUE ASIGNARLO IGUAL: en Magic no se puede dejar danyo sin
    // repartir, asi que se amontona en la ultima fila donde quepa.
    if (queda > 0) {
        val i = fuera.indices.lastOrNull { fuera[it] < p.filas[it].tope } ?: fuera.lastIndex
        fuera[i] += queda
    }
    return fuera
}
