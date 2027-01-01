package forge.neo.android.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculateCentroidSize
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.AscentBridge
import forge.neo.android.ui.Pergamino.pintarPapel
import kotlinx.coroutines.launch
import java.util.Random
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * EL MAPA DE UN ACTO.  **La pantalla estrella del modo.**
 *
 * Es la que sostiene Ascenso: *elegir camino es la decision*, y solo lo es
 * porque desde donde estas no se puede ir a cualquier sitio, sino solo a donde
 * lleva el nodo que acabas de superar.
 *
 * ## Es un mapa, no un grafo (y no una lista)
 *
 * Esta pantalla se ha rehecho entera (21-09-2026).  La anterior era un
 * `verticalScroll` con poligonos y una letra dentro sobre el tapete oscuro: se
 * leia como una lista de botones, que es exactamente lo que el escritorio
 * decidio no hacer.  Ahora hereda sus tres reglas de dibujo, y ninguna es un
 * adorno:
 *
 * 1. **Va sobre pergamino** ([Pergamino]), no sobre el tapete.  En la mesa
 *    manda "fondo oscuro, cartas luminosas" porque lo que brilla es el arte;
 *    aqui no hay cartas, hay iconos, y un icono sobre negro con lineas entre
 *    medias parece un grafo de depuracion.
 * 2. **Caminos punteados**, no lineas continuas.  Una fila de puntos se lee
 *    como una ruta; una linea, como un cable.
 * 3. **Los nodos no estan en una rejilla**: cada uno lleva su desvio, sacado de
 *    la semilla de la run.  Una cuadricula perfecta delata la matriz de 12x7.
 *
 * Y un icono por tipo, reconocible **por la silueta** ([dibujarIconoDeNodo]).
 *
 * ## Se pinta TUMBADO
 *
 * El modelo habla de **filas** (0 abajo, el jefe arriba) porque es como se
 * genera.  Aqui se pinta girado: **la progresion va de izquierda a derecha** y
 * las columnas son carriles de arriba abajo.  El motivo manda y es el mismo que
 * en el escritorio: una pantalla es **ancha**.  Doce pasos en vertical dejan
 * los nodos a 30 dp con medio mapa fuera de cuadro; en horizontal se recorre
 * como un mundo, que es lo que es.
 *
 * ## Un solo lienzo, y por que
 *
 * Los ~40 nodos y sus caminos se dibujan en **un** `Canvas` con el toque
 * resuelto a mano, no en 40 composables con `offset`.  Con composables, cada
 * pixel de arrastre relayoutea cuarenta cajas; asi el arrastre es una matriz.
 * El pergamino ademas se pinta **una vez** sobre un bitmap (ver [Pergamino]).
 *
 * ## Y el toque no entra en un combate de una vez
 *
 * Tocar un nodo abre su **ficha**; entrar es el boton de la ficha.  De un
 * combate no se sale sin ganarlo o sin perder la run (principio 6), asi que un
 * dedo que roza el nodo equivocado no puede costar la partida.  De paso, la
 * ficha es donde cabe lo que en el escritorio se lee pasando el raton por
 * encima - **con cuanta vida sale el rival** -, que es LA informacion con la
 * que se elige ruta y que en Android no se veia en ningun sitio.
 */
@Composable
fun AscentMapScreen(
    run: AscentBridge.RunBrief?,
    mapa: AscentBridge.MapaBrief?,
    onEntrar: (fila: Int, columna: Int) -> Unit,
    onMazo: () -> Unit,
    onAbandonar: () -> Unit,
    onVolver: () -> Unit,
    // SOLO MIRAR, desde encima de un nodo (decision 299): se ve entero y las
    // fichas se abren, pero no se entra en nada ni se abandona la run.
    soloMirar: Boolean = false,
) {
    var confirmarAbandono by remember { mutableStateOf(false) }
    var elegido by remember(mapa) { mutableStateOf<AscentBridge.NodoBrief?>(null) }
    var plan by remember { mutableStateOf<AscentBridge.PlanBrief?>(null) }
    var cargandoPlan by remember { mutableStateOf(false) }

    // La ficha del nodo pide el plan del duelo al motor: es la unica forma de
    // saber con cuanta vida sale el rival, porque esa curva vive alli
    // (AscentBattle) y no se puede replicar aqui sin que las dos versiones
    // acaben diciendo numeros distintos.
    LaunchedEffect(elegido) {
        val n = elegido
        plan = null
        cargandoPlan = false
        if (n != null && n.tipo in TIPOS_DE_COMBATE) {
            cargandoPlan = true
            AscentBridge.planDe(n.fila, n.columna) {
                plan = it
                cargandoPlan = false
            }
        }
    }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {

        Column(Modifier.fillMaxSize()) {

            BarraDelMapa(run, onVolver, onMazo, soloMirar) { confirmarAbandono = true }

            if (!run?.reliquias.isNullOrEmpty()) {
                TiraDeReliquias(run.reliquias)
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                if (mapa == null) {
                    Vacio(tr("Dibujando el mapa..."))
                } else {
                    Lienzo(
                        mapa = mapa,
                        elegido = elegido,
                        onTocarNodo = { elegido = it },
                    )
                }
            }
        }

        // ---- la ficha del nodo -------------------------------------------
        AnimatedVisibility(
            visible = elegido != null,
            enter = slideInVertically(tween(180)) { it },
            exit = slideOutVertically(tween(140)) { it },
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            elegido?.let { n ->
                FichaDeNodo(
                    nodo = n,
                    run = run,
                    plan = plan,
                    cargandoPlan = cargandoPlan,
                    onCerrar = { elegido = null },
                    onEntrar = { elegido = null; onEntrar(n.fila, n.columna) },
                    puedeEntrar = !soloMirar,
                )
            }
        }

        if (confirmarAbandono) {
            Confirmacion(
                titulo = tr("\u00bfAbandonar la run?"),
                // Que perder duela es el modo.  Lo que sobrevive - la Ascension
                // maxima y los hitos - vive aparte justo para eso, y decirlo
                // aqui es lo que evita que abandonar parezca perderlo todo.
                detalle = tr("Se pierden el mazo, las reliquias, los cr\u00e9ditos y el progreso del acto. La Ascensi\u00f3n que tengas desbloqueada y los hitos se quedan."),
                aceptar = tr("Abandonar"),
                onAceptar = { confirmarAbandono = false; onAbandonar() },
                onCancelar = { confirmarAbandono = false },
            )
        }
    }
}

private val TIPOS_DE_COMBATE = setOf("COMBAT", "ELITE", "BOSS", "MELEE")

// ======================================================================
//  El cromo
// ======================================================================

@Composable
private fun BarraDelMapa(
    run: AscentBridge.RunBrief?,
    onVolver: () -> Unit,
    onMazo: () -> Unit,
    soloMirar: Boolean,
    onAbandonar: () -> Unit,
) {
    // El sitio del acto va pegado al titulo y no como pastilla suelta: "ACTO 1"
    // y al lado "Akoum" se lee como un lugar; una pastilla mas entre la vida y
    // los creditos se lee como otro numero que no se entiende.
    val plano = run?.plano.orEmpty()
    CabeceraDeModo(
        titulo = (if ((run?.infinito ?: 0) > 0) tr("Modo infinito \u00b7 nivel \u221e{0}", run?.infinito ?: 1)
            else tr("Acto {0} de {1}", run?.acto ?: 1, run?.actos ?: 3)) +
            (if (plano.isBlank()) "" else "  \u00b7  " + plano),
        subtitulo = if (soloMirar) tr("Solo para mirar: vuelve para decidir.") else
            (if (run?.commander == true) tr("Commander") else tr("Est\u00e1ndar")) +
            (if ((run?.ascension ?: 0) > 0) "  \u00b7  " + tr("Ascensi\u00f3n {0}", run?.ascension) else "") +
            "  \u00b7  " + tr("{0} nodos superados", run?.nodosSuperados ?: 0),
        onVolver = onVolver,
        rotuloVolver = if (soloMirar) tr("< Volver") else tr("< Men\u00fa"),
        compacta = true,
    ) {
        Pastilla(tr("Vida"), "" + (run?.vida ?: 0) + "/" + (run?.vidaMaxima ?: 0), Neo.Peligro)
        Spacer(Modifier.width(8.dp))
        Pastilla(tr("Oro"), "" + (run?.creditos ?: 0), Neo.Aviso)
        Spacer(Modifier.width(8.dp))
        // El codigo de la run (decision 234): corto, que la cabecera de un movil
        // no da para el entero; al tocarlo se copia entero.
        if (run?.codigo != null) {
            BotonCodigo(run.codigo, corto = true)
            Spacer(Modifier.width(8.dp))
        }
        // Solo mirar: el mazo ya esta en el nodo, y abandonar desde aqui no toca.
        if (!soloMirar) {
            BotonPlano(tr("Mazo ({0})", run?.cartasEnMazo ?: 0), onPulsar = onMazo)
            Spacer(Modifier.width(8.dp))
            BotonPlano(tr("Abandonar"), onPulsar = onAbandonar)
        }
    }
}

/**
 * Las reliquias que llevas puestas.
 *
 * Siempre a la vista y no detras de un boton: son pasivas que cambian como se
 * juega cada combate, y la decision de que ruta coger se toma contando con
 * ellas.  Tocar una la amplia - son cartas de Magic de verdad.
 */
@Composable
private fun TiraDeReliquias(reliquias: List<AscentBridge.ReliquiaBrief>) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            tr("RELIQUIAS"),
            color = Neo.TextoSuave,
            style = TextStyle(fontSize = 9.sp, fontFamily = FontFamily.Monospace),
        )
        reliquias.forEach { r ->
            val color = colorDeRareza(r.rareza)
            Box(
                Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Mana.mezcla(color, 0.18f))
                    .border(1.dp, color.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
                    .clickable {
                        if (r.carta != null) {
                            Zoom.mostrarEnSerie(
                                reliquias.mapNotNull { it.carta },
                                reliquias.take(reliquias.indexOf(r)).count { it.carta != null },
                            )
                        }
                    }
                    // 8 dp de alto de relleno dejan la pastilla en ~28 dp, que
                    // es poco para un dedo.  Lo que se toca aqui es una carta
                    // que hay que poder leer, asi que se sube a 36.
                    // Con colores (decision 749), los puntitos se comen el
                    // relleno de la izquierda: la pastilla mide lo mismo.
                    .padding(
                        start = if (r.colores == 0) 10.dp
                        else (10 - 7 * cuantosColores(r.colores) - 2 * (cuantosColores(r.colores) - 1) - 3).coerceAtLeast(2).dp,
                        end = 10.dp, top = 8.dp, bottom = 8.dp,
                    )
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (r.colores != 0) {
                        PuntosDeReliquia(r.colores)
                        Spacer(Modifier.width(3.dp))
                    }
                    Text(
                        r.nombre,
                        color = color,
                        style = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                    )
                }
            }
        }
    }
}

// ======================================================================
//  El mapa
// ======================================================================

/** Lo que mide un paso del mapa, en dp.  De aqui salen todas las cuentas. */
private val PASO_X = 92.dp
private val PASO_Y = 58.dp
private val MARGEN = 30.dp

/** Cuanto se puede acercar y alejar.  Poco a proposito: no es una mesa. */
private const val ESCALA_MIN = 0.55f
private const val ESCALA_MAX = 1.9f

@Composable
private fun Lienzo(
    mapa: AscentBridge.MapaBrief,
    elegido: AscentBridge.NodoBrief?,
    onTocarNodo: (AscentBridge.NodoBrief?) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val assets = androidx.compose.ui.platform.LocalContext.current.assets
        val densidad = LocalDensity.current
        val pasoX = with(densidad) { PASO_X.toPx() }
        val pasoY = with(densidad) { PASO_Y.toPx() }
        val margen = with(densidad) { MARGEN.toPx() }
        val anchoVista = with(densidad) { maxWidth.toPx() }
        val altoVista = with(densidad) { maxHeight.toPx() }

        // ---- de que tamanyo es el mundo -----------------------------
        //
        // Dos cuentas, y la segunda es la que hace que esto se vea como el
        // mapa del escritorio:
        //
        // 1. **La rejilla de nodos** mide lo que miden sus pasos, y de ahi
        //    sale la escala de partida: la que hace que quepa el acto ENTERO.
        //    Todo el mapa se ve desde el principio - con sus iconos, incluidos
        //    los caminos que no has cogido -, que es lo que convierte elegir en
        //    una decision y no en una moneda al aire.
        // 2. **El papel llena el hueco.**  El pergamino no es del tamanyo de la
        //    rejilla sino del mayor de los dos, y los nodos se centran dentro.
        //    Sin esto, en una tablet (1280x800) la rejilla se queda en el 63%
        //    del alto y el resto es tapete oscuro alrededor de una hoja
        //    flotando: exactamente lo que el pergamino existe para evitar.
        // EN VERTICAL, EL MAPA SUBE (decision 281): con la pantalla mas alta
        // que ancha, las filas van de abajo arriba y los carriles de lado a
        // lado, como en Slay the Spire.  Tumbado en un movil en vertical se
        // veia un tercio del acto y el jefe quedaba fuera, a la derecha.
        val vertical = altoVista > anchoVista
        val rejillaAncho = if (vertical) margen * 2 + pasoY * mapa.columnas else margen * 2 + pasoX * mapa.filas
        val rejillaAlto = if (vertical) margen * 2 + pasoX * mapa.filas else margen * 2 + pasoY * mapa.columnas
        val escalaInicial = remember(anchoVista, altoVista, rejillaAncho, rejillaAlto) {
            min(anchoVista / rejillaAncho, altoVista / rejillaAlto)
                // El suelo NO se negocia: por debajo, un nodo deja de poder
                // tocarse con un dedo.  Si no cabe a esa escala, se arrastra -
                // que es justamente lo que el mapa sabe hacer.
                .coerceIn(0.78f, ESCALA_MAX)
        }
        val mundoAncho = max(rejillaAncho, anchoVista / escalaInicial)
        val mundoAlto = max(rejillaAlto, altoVista / escalaInicial)
        val radioBase = min(pasoX, pasoY) * 0.30f

        // Donde cae cada nodo, con su desvio propio.  Se calcula UNA vez por
        // mapa: sin el `remember`, cada fotograma de arrastre volveria a tirar
        // cuarenta numeros aleatorios y los nodos temblarian.
        val puestos = remember(mapa, pasoX, pasoY, mundoAncho, mundoAlto, vertical) {
            val tumbado = colocar(
                mapa, pasoX, pasoY,
                // La rejilla, centrada dentro del papel.
                margenX = if (vertical) (mundoAlto - pasoX * mapa.filas) / 2f else (mundoAncho - pasoX * mapa.filas) / 2f,
                margenY = if (vertical) (mundoAncho - pasoY * mapa.columnas) / 2f else (mundoAlto - pasoY * mapa.columnas) / 2f,
            )
            // De pie: el avance (x) pasa a ser la altura contada desde abajo, y
            // los carriles (y), el ancho.  Los mismos desvios, solo girados.
            if (!vertical) tumbado
            else tumbado.map { Puesto(it.nodo, x = it.y, y = mundoAlto - it.x, tamanyo = it.tamanyo) }
        }
        val porClave = remember(puestos) { puestos.associateBy { it.nodo.clave } }
        var escala by remember(mapa) { mutableFloatStateOf(escalaInicial) }
        val desplazamiento = remember(mapa) { Animatable(Offset.Zero, Offset.VectorConverter) }
        val alcance = rememberCoroutineScope()

        fun limites(s: Float): Pair<Offset, Offset> {
            // Si el mundo cabe entero, se centra y no se puede arrastrar: un
            // mapa que se va flotando cuando no hace falta se siente roto.
            val minX = if (mundoAncho * s <= anchoVista) (anchoVista - mundoAncho * s) / 2f
            else anchoVista - mundoAncho * s
            val maxX = if (mundoAncho * s <= anchoVista) minX else 0f
            val minY = if (mundoAlto * s <= altoVista) (altoVista - mundoAlto * s) / 2f
            else altoVista - mundoAlto * s
            val maxY = if (mundoAlto * s <= altoVista) minY else 0f
            return Offset(minX, minY) to Offset(maxX, maxY)
        }

        fun limitar(o: Offset, s: Float): Offset {
            val (lo, hi) = limites(s)
            return Offset(o.x.coerceIn(lo.x, hi.x), o.y.coerceIn(lo.y, hi.y))
        }

        // EL MAPA SIGUE AL JUGADOR.
        //
        // Se centra sobre **el nodo mas avanzado al que puedes ir**, que es
        // donde esta la decision: ahi se ve a la vez a donde puedes seguir y de
        // donde vienes.  Sin esto, un mapa recien abierto ensenya la fila 0 - o
        // sea el principio del acto - y hay que ir a buscar con el dedo lo
        // unico que se puede tocar.
        LaunchedEffect(mapa, anchoVista, altoVista) {
            val objetivo = puestos.filter { it.nodo.accesible }.minByOrNull { it.nodo.fila }
                ?: puestos.filter { it.nodo.superado }.maxByOrNull { it.nodo.fila }
                ?: puestos.firstOrNull()
            if (objetivo != null && anchoVista > 1f) {
                // Un poco a la izquierda del centro: lo que viene DESPUES es lo
                // que hay que ver, y eso esta a la derecha.  De pie, un poco
                // por debajo: lo que viene esta arriba.
                val destino = if (vertical) Offset(
                    anchoVista * 0.5f - objetivo.x * escala,
                    altoVista * 0.64f - objetivo.y * escala,
                ) else Offset(
                    anchoVista * 0.36f - objetivo.x * escala,
                    altoVista * 0.5f - objetivo.y * escala,
                )
                val (lo, hi) = limites(escala)
                desplazamiento.updateBounds(lo, hi)
                desplazamiento.animateTo(limitar(destino, escala), tween(520))
            }
        }

        // El latido de lo que se puede tocar.  Es la unica animacion continua
        // de la pantalla y explica algo (por donde puedes seguir), que es la
        // regla de la seccion 7.1 del las notas de diseño.
        val late = rememberInfiniteTransition(label = "nodos")
        val pulso by late.animateFloat(
            initialValue = 0.45f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(1200), RepeatMode.Reverse),
            label = "pulso",
        )

        // El papel, con su lado mayor a 1400 px como mucho (de pie, el mayor
        // es el alto).
        val ladoMayor = max(1f, max(mundoAncho, mundoAlto))
        val papel = Pergamino.recordar(
            ancho = (mundoAncho * min(1f, 1400f / ladoMayor)).toInt(),
            alto = (mundoAlto * min(1f, 1400f / ladoMayor)).toInt(),
            semilla = mapa.semilla + mapa.acto,
            tinta = Pergamino.tintaDelActo(mapa.acto),
        )

        Canvas(
            Modifier
                .fillMaxSize()
                .gestosDeMapa(
                    onTransformar = { centroide, arrastre, zoom ->
                        val nueva = (escala * zoom).coerceIn(ESCALA_MIN, ESCALA_MAX)
                        val factor = nueva / escala
                        // Acercar POR DONDE ESTAN LOS DEDOS: el punto del mapa
                        // que hay debajo del centroide se queda quieto.  Sin
                        // esto, el pellizco acerca desde el centro de la
                        // pantalla y lo que querias mirar se va fuera - que es
                        // el mismo fallo que la mesa arreglo en la decision 67.
                        val bruto = centroide -
                            (centroide - desplazamiento.value) * factor + arrastre
                        escala = nueva
                        val (lo, hi) = limites(nueva)
                        alcance.launch {
                            desplazamiento.updateBounds(lo, hi)
                            desplazamiento.snapTo(limitar(bruto, nueva))
                        }
                    },
                    onSoltar = { velocidad ->
                        // Inercia.  Con los limites puestos, el mapa se para
                        // solo al llegar al borde en vez de rebotar.
                        alcance.launch {
                            val (lo, hi) = limites(escala)
                            desplazamiento.updateBounds(lo, hi)
                            desplazamiento.animateDecay(
                                Offset(velocidad.x, velocidad.y),
                                exponentialDecay(frictionMultiplier = 1.1f),
                            )
                        }
                    },
                    onTocar = { punto ->
                        val enMundo = (punto - desplazamiento.value) / escala
                        // El radio de toque no es el del dibujo: es el mayor de
                        // los dos, para que un nodo pequenyo en un mapa alejado
                        // siga teniendo una diana de dedo de verdad (48 dp).
                        val minimoEnMundo = with(densidad) { 24.dp.toPx() } / escala
                        val elegido2 = puestos
                            .map { it to hypot(it.x - enMundo.x, it.y - enMundo.y) }
                            .filter { (p, d) ->
                                d <= max(radioBase * p.tamanyo * 1.25f, minimoEnMundo)
                            }
                            .minByOrNull { it.second }?.first
                        onTocarNodo(elegido2?.nodo)
                    },
                ),
        ) {
            withTransform({
                translate(desplazamiento.value.x, desplazamiento.value.y)
                scale(escala, escala, pivot = Offset.Zero)
            }) {
                // 1. El papel.
                if (papel != null) {
                    drawImage(
                        image = papel,
                        dstOffset = androidx.compose.ui.unit.IntOffset.Zero,
                        dstSize = androidx.compose.ui.unit.IntSize(
                            mundoAncho.toInt(), mundoAlto.toInt(),
                        ),
                    )
                } else {
                    pintarPapel(mundoAncho, mundoAlto, mapa.semilla + mapa.acto,
                        Pergamino.tintaDelActo(mapa.acto))
                }

                // 2. Los caminos, en puntos.
                dibujarCaminos(puestos, porClave, radioBase)

                // 3. Y los nodos.
                for (p in puestos) {
                    dibujarNodo(assets, p, radioBase, pulso, elegido?.clave == p.nodo.clave)
                }
            }
        }

        // La pista de que esto se arrastra.  Solo mientras no se haya tocado
        // nada: en cuanto se abre una ficha ya se ha entendido.
        if (elegido == null && (mundoAncho * escala > anchoVista + 8f || mundoAlto * escala > altoVista + 8f)) {
            Text(
                tr("arrastra para recorrer el acto  \u00b7  pellizca para acercar"),
                color = Neo.Mesa.copy(alpha = 0.55f),
                style = TextStyle(fontSize = 10.sp, fontWeight = FontWeight.SemiBold),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 8.dp),
            )
        }
    }
}

// ----------------------------------------------------------------------
//  Colocar
// ----------------------------------------------------------------------

/** Un nodo ya colocado en el mundo. */
private class Puesto(
    val nodo: AscentBridge.NodoBrief,
    val x: Float,
    val y: Float,
    /** 1 normal, mas grande para elite y jefe. */
    val tamanyo: Float,
)

/**
 * Donde cae cada nodo.
 *
 * **La FILA va al eje X**: la progresion se pinta tumbada.  Y cada nodo lleva
 * un desvio propio sacado de la semilla - sin el, el mapa es una cuadricula
 * perfecta y se le ve la matriz de 12x7, que es lo que lo devuelve a parecer un
 * grafo.
 */
private fun colocar(
    mapa: AscentBridge.MapaBrief,
    pasoX: Float,
    pasoY: Float,
    margenX: Float,
    margenY: Float,
): List<Puesto> {
    val azar = Random(mapa.semilla * 7919L + mapa.acto)
    return mapa.nodos.map { n ->
        val dx = (azar.nextFloat() - 0.5f) * 0.55f
        val dy = (azar.nextFloat() - 0.5f) * 0.55f
        Puesto(
            nodo = n,
            x = margenX + (n.fila + 0.5f + dx * 0.55f) * pasoX,
            y = margenY + (n.columna + 0.5f + dy * 0.55f) * pasoY,
            // El jefe y la elite son mas grandes.  No es un adorno: son los dos
            // nodos por los que se decide una ruta, y tienen que verse venir
            // desde el otro lado del mapa.
            tamanyo = when (n.tipo) {
                "BOSS" -> 1.55f
                "ELITE" -> 1.22f
                // La mesa de cuatro, entre las dos, como en el escritorio.
                "MELEE" -> 1.15f
                else -> 1f
            },
        )
    }
}

// ----------------------------------------------------------------------
//  Pintar
// ----------------------------------------------------------------------

private val TINTA_ABIERTO = Color(0xFF2F6FA8)
private val TINTA_CERRADO = Color(0xFF7A6D55)
private val TINTA_HECHO = Color(0xFF8A7C63)

/**
 * Los caminos, en puntos.
 *
 * Una curva de Bezier recorrida a pasos, dejando un punto en cada uno.  Es lo
 * que hace que se lea como una ruta de mapa y no como un cable.  El control se
 * separa en horizontal, que es la direccion en la que avanza el mapa: asi los
 * caminos salen y entran por los lados y no se pisan con el icono.
 */
private fun DrawScope.dibujarCaminos(
    puestos: List<Puesto>,
    porClave: Map<String, Puesto>,
    radio: Float,
) {
    for (desde in puestos) {
        for (clave in desde.nodo.siguientes) {
            val hasta = porClave[clave] ?: continue
            // ⚠️ UN CAMINO ABIERTO LO SON SUS DOS EXTREMOS, no solo el de
            // llegada.  Mirando unicamente el hijo, las aristas que llegan al
            // nodo accesible desde vecinos donde no has estado salian tambien
            // encendidas: el mapa ensenyaba rutas que no se pueden tomar.
            val recorrido = desde.nodo.superado && hasta.nodo.superado
            val abierto = desde.nodo.superado && hasta.nodo.accesible
            val color = when {
                recorrido -> TINTA_HECHO
                abierto -> TINTA_ABIERTO
                else -> TINTA_CERRADO.copy(alpha = 0.75f)
            }
            val pasos = max(6f, hypot(hasta.x - desde.x, hasta.y - desde.y) / (radio * 0.8f))
            val cx = (desde.x + hasta.x) / 2f
            val cy = (desde.y + hasta.y) / 2f
            var i = 1
            while (i < pasos) {
                val t = i / pasos
                val u = 1 - t
                val x = u * u * desde.x + 2 * u * t * cx + t * t * hasta.x
                val y = u * u * desde.y + 2 * u * t * cy + t * t * hasta.y
                drawCircle(
                    color = color,
                    radius = radio * (if (abierto) 0.17f else 0.13f),
                    center = Offset(x, y),
                )
                i++
            }
        }
    }
}

/** Un nodo: su chapa, su icono y su estado. */
private fun DrawScope.dibujarNodo(
    assets: android.content.res.AssetManager,
    p: Puesto,
    radioBase: Float,
    pulso: Float,
    seleccionado: Boolean,
) {
    val n = p.nodo
    val r = radioBase * p.tamanyo
    val c = Offset(p.x, p.y)
    val puede = n.accesible
    val hecho = n.superado

    // La chapa.  Los colores son los del escritorio: el mapa de las dos
    // versiones tiene que verse como el mismo sitio.
    val chapa = when {
        hecho -> Color(0xFFB9A884)
        puede -> Color(0xFF33404F)
        n.tipo == "BOSS" || n.tipo == "ELITE" -> Color(0xFF5E4038)
        n.tipo == "MELEE" -> Color(0xFF4E5A3C)
        else -> Color(0xFF6E6553)
    }

    // La sombra del que se puede pisar: es lo que lo separa del papel sin
    // tener que leer nada.
    if (puede) {
        drawCircle(
            color = TINTA_ABIERTO.copy(alpha = 0.34f * pulso),
            radius = r * 1.62f,
            center = c,
        )
        drawCircle(
            color = TINTA_ABIERTO.copy(alpha = 0.18f * pulso),
            radius = r * 2.1f,
            center = c,
        )
    }

    drawCircle(color = Color(0x33000000), radius = r * 1.04f, center = c + Offset(0f, r * 0.10f))
    drawCircle(color = chapa, radius = r, center = c)
    drawCircle(
        color = when {
            puede -> TINTA_ABIERTO
            hecho -> TINTA_HECHO
            else -> Color(0xFF4C4436)
        },
        radius = r,
        center = c,
        style = Stroke(width = if (puede) r * 0.16f else r * 0.09f),
    )

    dibujarIconoDeNodo(
        assets, n.tipo, c, r * 1.62f,
        when {
            puede -> IconosDeNodo.Estado.ABIERTO
            hecho -> IconosDeNodo.Estado.HECHO
            else -> IconosDeNodo.Estado.LEJOS
        },
    )

    // La marca del superado, fuera de la chapa para no comerse el icono.
    if (hecho) {
        val v = Path().apply {
            moveTo(c.x + r * 0.62f, c.y + r * 0.86f)
            lineTo(c.x + r * 0.92f, c.y + r * 1.14f)
            lineTo(c.x + r * 1.42f, c.y + r * 0.50f)
        }
        drawPath(v, color = Color(0xFF2F6B41), style = Stroke(width = r * 0.22f))
    }

    // Y el cerco del elegido: la ficha de abajo habla de ESTE.
    if (seleccionado) {
        drawCircle(
            color = Color(0xFF1D2A36),
            radius = r * 1.42f,
            center = c,
            style = Stroke(width = r * 0.13f),
        )
    }
}

// ----------------------------------------------------------------------
//  Los gestos
// ----------------------------------------------------------------------

/**
 * ARRASTRAR, PELLIZCAR Y TOCAR, en un solo reconocedor.
 *
 * Se escribe a mano y no con `detectTransformGestures` + `detectTapGestures`
 * por dos motivos que se notan con el dedo:
 *
 * - **La inercia.**  El reconocedor de fabrica no publica velocidad, y sin
 *   velocidad no hay momentum: el mapa se para en seco donde levantas el dedo,
 *   que en un mapa de 1.100 dp de ancho obliga a arrastrar cuatro veces.
 * - **El toque y el arrastre son el mismo dedo**, igual que en la mesa
 *   (`Arrastre.kt`): se separan por movimiento, no por tiempo.  Con dos
 *   reconocedores encadenados hay un momento en que los dos creen que el gesto
 *   es suyo.
 */
private fun Modifier.gestosDeMapa(
    onTransformar: (centroide: Offset, arrastre: Offset, zoom: Float) -> Unit,
    onSoltar: (Velocity) -> Unit,
    onTocar: (Offset) -> Unit,
): Modifier = this.then(
    Modifier.pointerInput(Unit) {
        gestos(onTransformar, onSoltar, onTocar)
    }
)

private suspend fun PointerInputScope.gestos(
    onTransformar: (Offset, Offset, Float) -> Unit,
    onSoltar: (Velocity) -> Unit,
    onTocar: (Offset) -> Unit,
) {
    awaitEachGesture {
        var zoomAcumulado = 1f
        var arrastreAcumulado = Offset.Zero
        var paso = false
        val holgura = viewConfiguration.touchSlop
        val velocidades = VelocityTracker()

        val primero = awaitFirstDown(requireUnconsumed = false)
        velocidades.resetTracking()
        velocidades.addPosition(primero.uptimeMillis, primero.position)

        var cancelado = false
        do {
            val evento = awaitPointerEvent()
            cancelado = evento.changes.any { it.isConsumed }
            if (!cancelado) {
                val zoom = evento.calculateZoom()
                val arrastre = evento.calculatePan()
                if (!paso) {
                    zoomAcumulado *= zoom
                    arrastreAcumulado += arrastre
                    val tamanyo = evento.calculateCentroidSize(useCurrent = false)
                    val movimientoZoom = abs(1 - zoomAcumulado) * tamanyo
                    if (movimientoZoom > holgura || arrastreAcumulado.getDistance() > holgura) {
                        paso = true
                    }
                }
                if (paso) {
                    val centroide = evento.calculateCentroid(useCurrent = false)
                    if (centroide != Offset.Unspecified &&
                        (zoom != 1f || arrastre != Offset.Zero)
                    ) {
                        onTransformar(centroide, arrastre, zoom)
                    }
                    evento.changes.forEach { if (it.positionChanged()) it.consume() }
                }
                evento.changes.firstOrNull { it.id == primero.id }?.let {
                    if (it.pressed) velocidades.addPosition(it.uptimeMillis, it.position)
                }
            }
        } while (!cancelado && evento.changes.any { it.pressed })

        if (!paso && !cancelado) {
            onTocar(primero.position)
        } else if (paso) {
            onSoltar(runCatching { velocidades.calculateVelocity() }.getOrDefault(Velocity.Zero))
        }
    }
}

// ======================================================================
//  La ficha de un nodo
// ======================================================================

/**
 * QUE HAY EN ESE NODO, y el boton de entrar.
 *
 * Es lo que en el escritorio se lee pasando el raton por encima.  Aqui hace
 * ademas de confirmacion: entrar en un combate arranca la partida y de ahi solo
 * se sale ganandola o perdiendo la run, asi que **no puede dispararse con un
 * roce**.
 */
@Composable
private fun FichaDeNodo(
    nodo: AscentBridge.NodoBrief,
    run: AscentBridge.RunBrief?,
    plan: AscentBridge.PlanBrief?,
    cargandoPlan: Boolean,
    onCerrar: () -> Unit,
    onEntrar: () -> Unit,
    puedeEntrar: Boolean = true,
) {
    val assets = androidx.compose.ui.platform.LocalContext.current.assets
    val color = colorDeNodo(nodo.tipo)
    Box(
        Modifier
            .fillMaxWidth()
            .padding(12.dp),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            Modifier
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                // ⚠️ ALTO MINIMO, Y NO ES ESTETICA.  La ficha esta anclada
                // abajo, asi que al llegar los numeros del duelo el panel crece
                // y **los botones suben**: el dedo que ya iba a "Pelear" cae en
                // el hueco que acaba de dejar.  Con el suelo puesto, la
                // botonera no se mueve entre "Midiendo al rival..." y el
                // resultado.  Cazado probandolo en el emulador.
                .heightIn(min = 156.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Neo.Panel)
                .border(1.dp, color.copy(alpha = 0.55f), RoundedCornerShape(16.dp))
                // ⚠️ Y SE COME LOS TOQUES.  Un `background` no intercepta nada
                // en Compose: sin esto, tocar el panel - en el 80% de su
                // superficie, que no es un boton - **atraviesa** hasta el lienzo
                // del mapa y selecciona otro nodo por detras de la ficha.  No
                // da ningun error: simplemente la ficha empieza a hablar de un
                // nodo que no has tocado.
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                ) {}
                .padding(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // El mismo icono del mapa, para que no haya que adivinar de que
                // nodo habla la ficha.
                Canvas(Modifier.size(34.dp)) {
                    drawCircle(color = Mana.mezcla(color, 0.22f), radius = size.minDimension / 2f)
                    dibujarIconoDeNodo(
                        assets, nodo.tipo, Offset(size.width / 2f, size.height / 2f), size.minDimension * 0.88f,
                        IconosDeNodo.Estado.ABIERTO,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        if (nodo.mesaFinal) forge.neo.NeoText.get("ascent.node.finalTable") else nombreDeNodo(nodo.tipo),
                        style = MaterialTheme.typography.titleMedium,
                        color = color,
                    )
                    Text(
                        estadoDeNodo(nodo),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 11.sp),
                    )
                }
                BotonPlano(tr("Cerrar"), onPulsar = onCerrar)
                if (nodo.accesible && puedeEntrar) {
                    Spacer(Modifier.width(10.dp))
                    BotonGrande(
                        if (nodo.tipo in TIPOS_DE_COMBATE) tr("Pelear") else tr("Entrar"),
                        onPulsar = onEntrar,
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                if (nodo.mesaFinal) forge.neo.NeoText.get("ascent.node.finalTable.desc")
                else queHayEnElNodo(nodo.tipo, run),
                color = Neo.Texto,
                style = MaterialTheme.typography.bodyMedium,
            )

            // LO QUE DECIDE LA RUTA: con cuanta vida sales tu y con cuanta sale
            // el rival.  El numero sale del motor (`AscentBattle`), que es
            // quien tiene la curva - replicarla aqui seria tener dos.
            if (nodo.tipo in TIPOS_DE_COMBATE) {
                Spacer(Modifier.height(10.dp))
                when {
                    plan != null -> Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Pastilla(tr("Tus vidas"), "" + plan.tuVida, Neo.Valido)
                        // En una mesa, la de cada uno de los tres.
                        Pastilla(if (plan.rivales > 1) tr("Las suyas") + " \u00d7" + plan.rivales else tr("Las suyas"),
                            "" + plan.vidaDelRival, Neo.Peligro)
                        if (plan.reliquiasDelRival.isNotEmpty()) {
                            Pastilla(tr("Sus reliquias"), "" + plan.reliquiasDelRival.size, Neo.Aviso)
                        }
                        if (plan.ventaja > 0) {
                            Pastilla(tr("Ya en mesa"), "" + plan.ventaja, Neo.Aviso)
                        }
                    }

                    cargandoPlan -> Text(
                        tr("Midiendo al rival..."),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 11.sp),
                    )

                    else -> Unit
                }
                plan?.rival?.takeIf { it.isNotBlank() }?.let {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr("Su mazo: {0}", it),
                        color = Neo.TextoSuave,
                        style = TextStyle(fontSize = 11.sp),
                    )
                }
            }

            if (!nodo.accesible) {
                Spacer(Modifier.height(10.dp))
                Text(
                    if (nodo.superado) {
                        tr("Ya has pasado por aqu\u00ed.")
                    } else {
                        tr("No sale ning\u00fan camino hasta aqu\u00ed desde donde est\u00e1s.")
                    },
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 11.sp),
                )
            }
        }
    }
}

private fun estadoDeNodo(n: AscentBridge.NodoBrief): String = when {
    n.superado -> tr("Superado")
    n.accesible -> tr("Puedes ir ahora")
    else -> tr("Fuera de tu camino")
}

/**
 * Que hay dentro de cada nodo, escrito para quien decide la ruta.
 *
 * Los numeros de cartas salen de la run: en Commander todo lo que va de cartas
 * va por dos, y escribirlo fijo diria "1 de 3" tambien alli.
 */
private fun queHayEnElNodo(tipo: String, run: AscentBridge.RunBrief?): String {
    val cuantas = run?.cartasPorPremio ?: 1
    val de = run?.opcionesDePremio ?: 3
    return when (tipo) {
        "COMBAT" -> if (cuantas == 1) tr("Un duelo normal. Al ganarlo eliges 1 carta de {0}, y hay oro.", de)
            else tr("Un duelo normal. Al ganarlo eliges {0} cartas de {1}, y hay oro.", cuantas, de)
        "ELITE" -> tr("Un rival duro: m\u00e1s vida y un mazo por encima del de su piso. Paga mejor, y deja una reliquia.")
        "BOSS" -> tr("El jefe del acto: el doble de vida, dos reliquias y la ventaja de salida. Al caer se pasa de acto con tu mazo, tus reliquias y tu oro.")
        "REST" -> if (cuantas == 1) tr("Una hoguera. O te curas del todo, o te quitas 1 carta del mazo. Las dos cosas no.")
            else tr("Una hoguera. O te curas del todo, o te quitas {0} cartas del mazo. Las dos cosas no.", cuantas)
        "SHOP" -> tr("Un puesto de mercado: cartas, reliquias y quitar una carta pagando.")
        "TREASURE" -> tr("Un cofre: oro y cartas sin pelear.")
        "EVENT" -> tr("Algo va a pasar. Se lee y se elige; algunos cobran vida.")
        "MELEE" -> forge.neo.NeoText.get("ascent.node.melee.desc", cuantas, de)
        else -> tr("Un nodo del mapa.")
    }
}

/**
 * El color de cada clase de nodo.
 *
 * Se eligen con criterio y no al azar: el nodo se acaba reconociendo por su
 * color igual que un mazo por el suyo.  Rojo lo que pelea, verde lo que cura,
 * ambar lo que se compra, morado lo que sorprende.
 */
internal fun colorDeNodo(tipo: String): Color = when (tipo) {
    "COMBAT" -> Mana.R
    "ELITE" -> Neo.Peligro
    "REST" -> Neo.Valido
    "SHOP" -> Neo.Acento
    "TREASURE" -> Neo.Aviso
    "EVENT" -> Mana.U
    "BOSS" -> Mana.B
    "MELEE" -> Mana.G
    else -> Neo.TextoSuave
}

internal fun colorDeRareza(rareza: String): Color = when (rareza) {
    "LEGENDARY" -> Neo.Aviso
    "BOSS" -> Neo.Peligro
    "RARE" -> Neo.Acento
    else -> Neo.TextoSuave
}

internal fun nombreDeNodo(tipo: String): String = when (tipo) {
    "COMBAT" -> tr("Combate")
    "ELITE" -> tr("\u00c9lite")
    "REST" -> tr("Descanso")
    "SHOP" -> tr("Tienda")
    "TREASURE" -> tr("Tesoro")
    "EVENT" -> tr("Evento")
    "BOSS" -> tr("Jefe del acto")
    "MELEE" -> forge.neo.NeoText.get("ascent.node.melee")
    else -> tipo
}
