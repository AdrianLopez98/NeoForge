package forge.neo.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import forge.neo.android.engine.AscentBridge

/**
 * LAS PANTALLAS DE UN NODO: premio, descanso, tienda y evento.
 *
 * Ninguna decide nada.  Que se ofrece, que cuesta y que pasa al elegirlo lo
 * contesta `AscentBridge`, o sea la logica del escritorio - que ademas esta
 * **sembrada con la clave del nodo**: salir del juego antes de elegir y volver
 * da exactamente lo mismo, que es lo que impide tirar los dados hasta que salga
 * lo que quieres.
 */

// ======================================================================
//  El premio
// ======================================================================

/**
 * LO QUE TE LLEVAS DE UN NODO.
 *
 * Elegir 1 de 3 es el bucle entero del modo: es lo unico que hace que el mazo
 * del final de la run no se parezca al del principio, y por eso el mazo de
 * salida es flojo a proposito.  En Commander es 2 de 6, que es la MISMA
 * proporcion hecha dos veces - alli el mazo es de 60 cartas y una sola no se
 * notaria.
 *
 * **Y se puede no coger nada.**  En un mazo de treinta cartas, meter una mala
 * es peor que no meter ninguna: negarse tiene que ser una opcion de verdad.
 *
 * La reliquia va SOLA y primero: el premio de un jefe son tres reliquias con su
 * texto MAS las cartas MAS la fila de tierras, y todo junto no cabe - se comia
 * el titulo por arriba y el boton de salir por abajo, o sea que la pantalla mas
 * importante de la run se quedaba sin salida visible.
 */
@Composable
fun AscentRewardScreen(
    premio: AscentBridge.PremioBrief?,
    onCogerCarta: (Int) -> Unit,
    onCogerTierra: (Int) -> Unit,
    /** Devolver una carta cogida, mientras sigas aqui (decision 275). */
    onSoltarCarta: (Int) -> Unit = {},
    /** Devolver la tierra cogida: indice y copias que entraron (decision 275). */
    onSoltarTierra: (Int, Int) -> Unit = { _, _ -> },
    onCogerReliquia: (Int) -> Unit,
    onCogerTodasLasReliquias: () -> Unit,
    /** Quitar la que se apunto sola (decision 529). */
    onDejarReliquias: () -> Unit = {},
    onSeguir: () -> Unit,
    /** "Tu mazo" y "Reliquias", a la derecha de la cabecera (decision 181). */
    consulta: @Composable RowScope.() -> Unit = {},
) {
    if (premio == null) {
        Box(Modifier.fillMaxSize().background(Neo.Mesa), contentAlignment = Alignment.Center) {
            Text(tr("Repartiendo..."), color = Neo.TextoSuave)
        }
        return
    }

    // Lo que ya se ha cogido, por indice.  Vive aqui y no en el puente porque
    // es estado de ESTA pantalla: al salir de ella el premio se acabo.
    var cogidas by remember { mutableStateOf(setOf<Int>()) }
    // La tierra cogida, por indice; -1 = ninguna.  Indice y no si/no porque se
    // puede DEVOLVER (decision 275), y para eso hay que saber cual era.
    var tierraCogida by remember { mutableStateOf(-1) }
    val hayTierraCogida = tierraCogida >= 0
    var reliquiaHecha by remember { mutableStateOf(premio.reliquias.isEmpty()) }
    var noQuieroMas by remember { mutableStateOf(false) }
    // Las cartas del premio, que pueden cambiar de arte antes de cogerlas
    // (decision 513).  Copia de pantalla: el puente lleva la de verdad.
    var cartasPremio by remember(premio) { mutableStateOf(premio.cartas) }
    // El selector de arte abierto: indice de la carta, nombre e impresiones.
    var selectorPremio by remember {
        mutableStateOf<Triple<Int, String, List<forge.neo.android.engine.DeckEditorBridge.Impresion>>?>(null)
    }

    // ⚠️ LA QUE SE LLEVA SOLA SE APUNTA AL VERLA, no al pulsar el boton.
    //
    // El nodo se marca resuelto al ENTRAR (un tesoro no tiene partida que
    // rebobinar), asi que si la reliquia se apuntara al pulsar "Quedarmela",
    // cerrar la aplicacion en esta pantalla dejaria el nodo gastado y la
    // reliquia sin dar - y en un modo donde no se puede volver atras eso no se
    // arregla.  Es ademas lo que hace el escritorio.
    LaunchedEffect(premio) {
        if (premio.reliquias.isNotEmpty() && !premio.eligesReliquia) {
            onCogerTodasLasReliquias()
        }
    }

    val quedan = premio.elecciones - cogidas.size
    val hayCartas = premio.cartas.isNotEmpty() && quedan > 0 && !noQuieroMas
    val hayTierra = premio.tierras.isNotEmpty() && !hayTierraCogida && !noQuieroMas

    // DEVOLVER (decision 275): lo cogido se puede soltar mientras sigas en esta
    // pantalla.  Y al soltar se vuelve a elegir: si habias dado a "Ya esta",
    // devolver una carta es justo querer coger otra.
    val soltarCarta: (Int) -> Unit = { i ->
        onSoltarCarta(i)
        cogidas = cogidas - i
        noQuieroMas = false
    }
    val soltarTierra: () -> Unit = {
        if (tierraCogida >= 0) {
            onSoltarTierra(tierraCogida, premio.copiasDeTierra.getOrElse(tierraCogida) { 0 })
        }
        tierraCogida = -1
        noQuieroMas = false
    }
    val terminado = reliquiaHecha && !hayCartas && !hayTierra

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 28, intensidad = 0.95f)

        Column(Modifier.fillMaxSize()) {

            CabeceraDeModo(
                titulo = tr("Bot\u00edn"),
                subtitulo = when {
                    !reliquiaHecha && premio.eligesReliquia -> tr("Elige una reliquia")
                    !reliquiaHecha -> tr("Te llevas esta reliquia")
                    quedan > 1 -> tr("Elige {0} cartas", quedan)
                    hayCartas -> tr("Elige una carta")
                    else -> ""
                },
            ) {
                consulta()
                Spacer(Modifier.width(10.dp))
                if (premio.creditos > 0) Pastilla(tr("Cr\u00e9ditos"), "+" + premio.creditos)
                if (terminado) {
                    Spacer(Modifier.width(12.dp))
                    BotonGrande(tr("Al mapa"), onPulsar = onSeguir)
                }
            }

            // ---- la reliquia, primero y sola --------------------------
            if (!reliquiaHecha) {
                Column(Modifier.weight(1f).fillMaxWidth()) {
                    Row(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .verticalScroll(rememberScrollState()),
                        // ⚠️ ANCHO FIJO, NO `weight(1f)`.  Con una sola
                        // reliquia - que es el caso normal: solo el jefe ofrece
                        // tres - el peso le daba la pantalla ENTERA, y una
                        // carta con proporcion 5:7 sobre 2000 dp de ancho se
                        // come el alto de sobra: el nombre y el texto se
                        // quedaban fuera.  Y el texto es justamente lo unico
                        // con lo que se puede decidir.
                        horizontalArrangement = Arrangement.spacedBy(24.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // En un movil la carta baja de 190 a 140 dp, o sea de
                        // 266 de alto a 196: es la misma cuenta que en
                        // `CartasCentradas` - una carta 5:7 con el ancho fijo
                        // fija tambien el alto, y ahi el alto es lo que no hay.
                        // Aqui la fila se desplaza, asi que no se recortaba;
                        // lo que pasaba es que habia que desplazarla para ver
                        // una sola reliquia, que es casi peor.
                        val corta = LocalPantallaCorta.current
                        // Y si no caben todas (el jefe ofrece tres, y en una
                        // pantalla cuadrada la tercera salia estrujada, con el
                        // texto letra a letra), se reparten el ancho que hay.
                        val anchoPantalla = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp
                        val n = premio.reliquias.size.coerceAtLeast(1)
                        val cabe = ((anchoPantalla - 40 - 24 * (n - 1)) / n).coerceAtLeast(120)
                        val anchoReliquia = minOf(if (corta) 200 else 260, cabe).dp
                        premio.reliquias.forEachIndexed { i, r ->
                            Column(
                                Modifier.width(anchoReliquia),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                CartaTocable(
                                    carta = r.carta ?: CardBrief(nombre = r.nombre, texto = r.texto),
                                    modifier = Modifier.width(if (corta) 140.dp else 190.dp),
                                    rotulo = r.nombre,
                                    marca = if (r.colores != 0) { { PuntosDeReliquia(r.colores) } } else null,
                                    serie = premio.reliquias.map { it.carta ?: CardBrief(nombre = it.nombre, texto = it.texto) },
                                    enSerie = i,
                                    onTocar = if (premio.eligesReliquia) {
                                        { onCogerReliquia(i); reliquiaHecha = true }
                                    } else {
                                        null
                                    },
                                )
                                Spacer(Modifier.height(8.dp))
                                // ⚠️ QUE HACE la reliquia, debajo y siempre.
                                // Sin esto se elige a ciegas: una reliquia
                                // nuestra no tiene arte, asi que la carta sale
                                // como un rectangulo con el nombre - y entre
                                // "+2/+2 a tus criaturas" y "robas tres cartas"
                                // no hay decision posible si no se lee cual es
                                // cual.
                                Text(
                                    r.texto,
                                    color = Neo.TextoSuave,
                                    style = TextStyle(fontSize = 12.sp),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                    // Y SE PUEDE DEJAR (decision 529, Discord 27-10-2026: una
                    // reliquia de +1 al dano le rompio una run de Ghyrson
                    // Starn, que vive de hacer exactamente 1).  Lo que no se
                    // deshace, a la izquierda (principio 12 del escritorio).
                    Row(
                        Modifier.fillMaxWidth().padding(20.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (premio.eligesReliquia) {
                            BotonPlano(forge.neo.NeoText.get("ascent.reward.skipRelic")) { reliquiaHecha = true }
                        } else {
                            // Ya es tuya (ver el LaunchedEffect de arriba): "Dejarla" la quita.
                            BotonPlano(forge.neo.NeoText.get("ascent.reward.leaveRelic")) {
                                onDejarReliquias()
                                reliquiaHecha = true
                            }
                            BotonGrande(forge.neo.NeoText.get("ascent.reward.keepRelic")) { reliquiaHecha = true }
                        }
                    }
                }
                return@Column
            }

            // ---- y las cartas ------------------------------------------
            if (hayCartas) {
                // ELEGIR DESDE EL CARRUSEL (decision 462, Discord: *"allow us to
                // choose said card when examining from the carousel"*): como el
                // selector de comandante (441).  Al coger la ultima que toca, el
                // carrusel se cierra: ya no queda nada que elegir.
                val cogidasAhora = androidx.compose.runtime.rememberUpdatedState(cogidas)
                val quedanAhora = androidx.compose.runtime.rememberUpdatedState(quedan)
                LaunchedEffect(cogidas) { Zoom.refrescarInterruptores() }
                val interruptoresPremio: (Int) -> List<Zoom.Interruptor> = { j ->
                    val es = j in cogidasAhora.value
                    listOf(Zoom.Interruptor(if (es) tr("COGIDA") else tr("Elegir"), es, es || quedanAhora.value > 0) {
                        if (es) {
                            soltarCarta(j)
                        } else {
                            onCogerCarta(j)
                            cogidas = cogidas + j
                            if (quedanAhora.value <= 1) Zoom.cerrar()
                        }
                    }) + if (es) emptyList() else listOf(
                        // EL ARTE, ANTES DE COGERLA (decision 513).  Cogida no:
                        // ya esta en el mazo, y alli se cambia desde "Tu mazo".
                        Zoom.Interruptor(tr("Cambiar arte"), false, true) {
                            AscentBridge.impresionesDePremio(j) { nombre, lista ->
                                if (lista.size > 1) {
                                    Zoom.cerrar()
                                    selectorPremio = Triple(j, nombre, lista)
                                }
                            }
                        },
                    )
                }
                // La cogida NO se apaga: una carta apagada no se puede tocar,
                // y tocarla otra vez es como se devuelve (decision 275).  Va
                // resaltada, que es lo que es: elegida.
                CartasCentradas(
                    cartas = cartasPremio,
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    resaltada = { it in cogidas },
                    rotulo = { if (it in cogidas) tr("COGIDA") else "" },
                    detalle = { if (it in cogidas) tr("toca: devolver") else "" },
                    interruptoresPara = interruptoresPremio,
                    onTocar = { i ->
                        if (i in cogidas) {
                            soltarCarta(i)
                        } else {
                            onCogerCarta(i)
                            cogidas = cogidas + i
                        }
                    },
                )
            } else {
                // ⚠️ AQUI HABIA UN `Box(Modifier.weight(1f))` VACIO cuando ya
                // habias elegido carta pero quedaba la tierra por coger: media
                // pantalla en negro con la tierra flotando abajo a la
                // izquierda.  Se ve la MISMA ficha de "al mazo" en los dos
                // casos, que ademas es la ultima ocasion de mirar lo que te
                // llevas: en el mapa el mazo es solo un numero.
                Column(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Lo que te llevas, la tierra incluida, y se puede devolver
                    // tocandolo (decision 275).
                    val indicesTuyos = cartasPremio.indices.filter { it in cogidas }
                    val tierraTuya = premio.tierras.getOrNull(tierraCogida)
                    val tuyas = indicesTuyos.map { cartasPremio[it] } + listOfNotNull(tierraTuya)
                    if (premio.cartas.isEmpty()) {
                        // Un tesoro no ofrece cartas: lo suyo era la reliquia,
                        // y ya se ha visto.  Decir "no te has llevado nada"
                        // aqui seria mentir.
                        Text(
                            tr("La reliquia ya es tuya. Se queda contigo el resto de la run."),
                            color = Neo.Valido,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    } else if (tuyas.isEmpty()) {
                        Text(
                            tr("No te has llevado nada. Meter una carta mala es peor que no meter ninguna."),
                            color = Neo.TextoSuave,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    } else {
                        Text(
                            tr("Al mazo"),
                            style = MaterialTheme.typography.titleMedium,
                            color = Neo.Valido,
                        )
                        Spacer(Modifier.height(10.dp))
                        CartasCentradas(
                            tuyas,
                            ancho = 150.dp,
                            detalle = { tr("toca: devolver") },
                            onTocar = { j ->
                                if (j < indicesTuyos.size) soltarCarta(indicesTuyos[j]) else soltarTierra()
                            },
                        )
                    }
                }
            }

            // ---- la tierra y la salida, en la misma fila ---------------
            //
            // En horizontal a proposito: esta pantalla se queda sin ALTO mucho
            // antes que sin ancho, y en filas apiladas habria que encoger las
            // cartas - que es lo unico que hay que mirar aqui - para caber.
            if (!terminado) {
                // En vertical salta: el boton baja a su linea (decision 281).
                FilaAdaptable(
                    Modifier.fillMaxWidth().padding(20.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // La fila sigue con la tierra ya cogida: ahi se ve cual es y
                    // ahi se devuelve o se cambia por otra (decision 275).
                    if (premio.tierras.isNotEmpty() && !noQuieroMas) {
                        Column {
                            Text(
                                tr("Y adem\u00e1s, una tierra"),
                                color = Neo.Texto,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                // NO cuesta tu carta: es un extra.  Y hay que
                                // cogerla, no se regala - si no, al final de la
                                // run acabas con tierras de mas.
                                tr("Es un extra: no gasta tu elecci\u00f3n."),
                                color = Neo.TextoSuave,
                                style = TextStyle(fontSize = 10.sp),
                            )
                        }
                        FilaQueSeParte(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            val tierrasALaVista = premio.tierras.filterIndexed { k, _ ->
                                premio.copiasDeTierra.getOrElse(k) { 0 } > 0
                            }
                            premio.tierras.forEachIndexed { i, t ->
                                val copias = premio.copiasDeTierra.getOrElse(i) { 0 }
                                if (copias <= 0) return@forEachIndexed
                                val esLaCogida = i == tierraCogida
                                CartaTocable(
                                    carta = t,
                                    modifier = Modifier.width(78.dp),
                                    serie = tierrasALaVista,
                                    enSerie = tierrasALaVista.indexOf(t),
                                    resaltada = esLaCogida,
                                    detalle = if (esLaCogida) tr("toca: devolver")
                                        else if (copias > 1) "x" + copias else "",
                                    onTocar = {
                                        when {
                                            esLaCogida -> soltarTierra()
                                            else -> {
                                                // Otra con una ya cogida: se cambia.
                                                // Una por premio, como siempre.
                                                if (hayTierraCogida) soltarTierra()
                                                onCogerTierra(i)
                                                tierraCogida = i
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    BotonPlano(
                        // "No coger ninguna" solo es verdad si no has cogido
                        // ninguna.  Con una en el bolsillo, lo que se rechaza
                        // es el resto: un boton no puede decir algo que no es.
                        if (cogidas.isEmpty() && !hayTierraCogida) tr("No coger ninguna") else tr("Ya est\u00e1"),
                    ) { noQuieroMas = true }
                }
            }
        }
        // El arte de una carta del premio, antes de cogerla (decision 513).
        selectorPremio?.let { (j, nombre, impresiones) ->
            SelectorDeArte(
                titulo = tr("Arte de {0}", nombre),
                ayuda = tr("Es solo el dibujo: la run no cambia."),
                impresiones = impresiones,
                onCancelar = { selectorPremio = null },
                onElegir = { id ->
                    selectorPremio = null
                    AscentBridge.elegirImpresionDePremio(id) { nueva ->
                        if (nueva != null && j in cartasPremio.indices) {
                            cartasPremio = cartasPremio.toMutableList().also { it[j] = nueva }
                        }
                    }
                },
            )
        }
    }
}

// ======================================================================
//  El descanso
// ======================================================================

/**
 * EL DESCANSO: curarte **o** quitar una carta.  Una de las dos.
 *
 * Es la decision que mas se piensa de la run, y lo es **porque no se pueden
 * hacer las dos**: curarte es sobrevivir al acto siguiente, quitar una carta
 * mala es que el mazo funcione mejor el resto de la partida.  Dar las dos
 * convierte el nodo en un tramite y deja el mazo hinchandose sin freno.
 *
 * ⚠️ **Con la vida llena, curarse SIGUE pulsable.**  Apagarlo dejaba una
 * pantalla con una sola salida - quitar una carta -, o sea que llegar sano al
 * descanso te OBLIGABA a tocar el mazo.  Lo que cambia es el rotulo, no el
 * boton: prometer "curarte 6 vidas" cuando no va a curar ninguna seria otra
 * cosa.
 */
@Composable
fun AscentRestScreen(
    vida: Int,
    vidaMaxima: Int,
    cura: Int,
    aTope: Boolean,
    cuantasQuita: Int,
    mazo: List<CardBrief>,
    onCurar: () -> Unit,
    onQuitar: (Int) -> Unit,
    onSeguir: () -> Unit,
    /** "Tu mazo" y "Reliquias", a la derecha de la cabecera (decision 181). */
    consulta: @Composable RowScope.() -> Unit = {},
) {
    var eligiendo by remember { mutableStateOf(false) }
    var quedanPorQuitar by remember { mutableStateOf(cuantasQuita) }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 14, intensidad = 0.5f)

        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = if (eligiendo) {
                    if (quedanPorQuitar > 1) tr("Quita {0} cartas", quedanPorQuitar) else tr("Qu\u00e9 carta se va")
                } else {
                    tr("Descanso")
                },
                subtitulo = if (eligiendo) {
                    tr("Lo m\u00e1s caro primero: casi siempre lo que sobra es lo que nunca puedes pagar.")
                } else {
                    tr("Solo una de las dos cosas.")
                },
                onVolver = if (eligiendo) ({ eligiendo = false }) else null,
            ) {
                consulta()
                Spacer(Modifier.width(10.dp))
                Pastilla(tr("Vida"), "" + vida + "/" + vidaMaxima, Neo.Peligro)
            }

            if (!eligiendo) {
                Column(
                    Modifier.weight(1f).fillMaxWidth(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    FilaQueSeParte(
                        Modifier.padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterHorizontally),
                    ) {
                        BotonGrande(
                            if (aTope) tr("Descansar (ya est\u00e1s a tope)") else tr("Curarte {0} vidas", cura),
                        ) { onCurar(); onSeguir() }
                        BotonPlano(
                            if (cuantasQuita > 1) tr("Quitar {0} cartas del mazo", cuantasQuita)
                            else tr("Quitar una carta del mazo"),
                            habilitado = cuantasQuita > 0,
                        ) { eligiendo = true }
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(
                        tr("Quitar una carta mala vale tanto como a\u00f1adir una buena."),
                        color = Neo.TextoSuave,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    if (cuantasQuita <= 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            // El suelo del mazo manda: un mazo vacio no arranca
                            // partida, y eso seria una run perdida en una
                            // pantalla de descanso.
                            tr("El mazo est\u00e1 en el m\u00ednimo: no se le puede quitar nada m\u00e1s."),
                            color = Neo.Aviso,
                            style = TextStyle(fontSize = 11.sp),
                        )
                    }
                }
            } else {
                RejillaDeCartas(
                    cartas = mazo,
                    modifier = Modifier.weight(1f),
                    ancho = 104.dp,
                    onTocar = { i ->
                        onQuitar(i)
                        quedanPorQuitar--
                        if (quedanPorQuitar <= 0) onSeguir()
                    },
                )
            }
        }
    }
}

// ======================================================================
//  La tienda
// ======================================================================

/**
 * LA TIENDA DE UN NODO: en que se gastan los creditos.
 *
 * Vende cuatro cosas y solo cuatro:
 *
 * - **cartas**, del mismo pozo que los premios - la del combate te da 1 de 3 al
 *   azar, esta te deja elegir a cambio de dinero;
 * - **una reliquia**, la unica que se puede comprar (las demas hay que
 *   ganarselas);
 * - **quitar una carta**, que en un mazo de treinta es la compra que mas cambia
 *   una run;
 * - **otra copia de una carta tuya** (decision 797), mas cara cada vez.
 *
 * No vende vida a proposito: curarse es lo que decide el descanso, y poder
 * comprarlo aqui dejaria ese nodo sin la mitad de su decision.
 */
@Composable
fun AscentShopScreen(
    articulos: List<AscentBridge.ArticuloBrief>,
    creditos: Int,
    mazo: List<CardBrief>,
    onComprar: (Int) -> Unit,
    onQuitarPagando: (indiceArticulo: Int, indiceCarta: Int) -> Unit,
    onSeguir: () -> Unit,
    /** "Tu mazo" y "Reliquias", a la derecha de la cabecera (decision 181). */
    consulta: @Composable RowScope.() -> Unit = {},
    /** Tus reliquias, para venderlas (decision 540). */
    paraVender: List<AscentBridge.VentaBrief> = emptyList(),
    onVender: (String) -> Unit = {},
    /** Las cartas de las que cabe otra copia (decision 797); se piden al abrir su rejilla. */
    paraDuplicar: List<CardBrief> = emptyList(),
    onAbrirDuplicar: () -> Unit = {},
    onDuplicar: (indiceArticulo: Int, indiceCarta: Int) -> Unit = { _, _ -> },
) {
    /** El servicio abierto, sea quitar o duplicar: el indice de su articulo. */
    var quitandoCon by remember { mutableStateOf<Int?>(null) }
    // La reliquia marcada para vender: vender no se deshace, asi que el primer
    // toque marca y el boton que sale debajo es lo unico que cobra.
    var vendiendo by remember { mutableStateOf<String?>(null) }

    // EL SERVICIO SE CIERRA SOLO CUANDO SE HA SERVIDO.
    //
    // En Estandar quita UNA carta, asi que en cuanto se elige ya no queda nada
    // que hacer aqui - y sin esto la rejilla del mazo se quedaba abierta
    // invitando a quitar otra que ya no esta pagada.  En Commander quita dos y
    // el articulo sigue sin venderse hasta la segunda, que es exactamente
    // cuando toca cerrar.  Lo decide `AscentShop`, no esta pantalla.
    LaunchedEffect(articulos) {
        val i = quitandoCon
        if (i != null && articulos.getOrNull(i)?.vendido == true) {
            quitandoCon = null
        }
    }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        Column(Modifier.fillMaxSize()) {
            val servicio = quitandoCon?.let { articulos.getOrNull(it) }
            CabeceraDeModo(
                titulo = when {
                    servicio == null -> tr("Tienda")
                    servicio.tipo == "DUPLICATE" -> forge.neo.NeoText.get("ascent.shop.duplicateTitle")
                    else -> tr("Qu\u00e9 carta se va")
                },
                subtitulo = when {
                    // El precio se cobra al elegir la PRIMERA, no al abrir la
                    // rejilla: decir "ya esta pagado" antes de tiempo seria
                    // prometer algo que no ha pasado.
                    servicio == null -> tr("Lo que hay hoy. El escaparate no cambia aunque salgas y vuelvas.")
                    servicio.pagado && servicio.cuantasQuita > 0 ->
                        tr("Ya est\u00e1 pagado: te quedan {0} por quitar.", servicio.cuantasQuita)
                    else -> tr("Se cobran {0} cr\u00e9ditos al elegir.", servicio.precio)
                },
                onVolver = if (quitandoCon != null) ({ quitandoCon = null }) else null,
            ) {
                consulta()
                Spacer(Modifier.width(10.dp))
                Pastilla(tr("Cr\u00e9ditos"), "" + creditos)
                Spacer(Modifier.width(12.dp))
                if (quitandoCon == null) BotonGrande(tr("Al mapa"), onPulsar = onSeguir)
            }

            val eligiendo = quitandoCon
            if (eligiendo != null) {
                val duplicando = servicio?.tipo == "DUPLICATE"
                RejillaDeCartas(
                    cartas = if (duplicando) paraDuplicar else mazo,
                    modifier = Modifier.weight(1f),
                    ancho = 104.dp,
                    onTocar = { i -> if (duplicando) onDuplicar(eligiendo, i) else onQuitarPagando(eligiendo, i) },
                )
                return@Column
            }

            // Las cartas del mostrador, para pasar de una a otra ampliadas.
            val cartasDeLaTienda = articulos.mapNotNull { if (it.tipo == "CARD") it.carta else null }
            LazyColumn(
                Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(articulos.size) { i ->
                    val a = articulos[i]
                    when (a.tipo) {
                        "CARD" -> Row(verticalAlignment = Alignment.CenterVertically) {
                            a.carta?.let {
                                CartaTocable(
                                    it,
                                    // 76 dp y no 96: la miniatura solo esta
                                    // para reconocer la carta de un vistazo (el
                                    // nombre y el tipo van al lado), y una
                                    // carta de 96 dp con proporcion 5:7 estira
                                    // la fila a 134 dp de alto - tres articulos
                                    // y ya no cabe el mostrador.  Para leerla
                                    // esta la pulsacion larga.
                                    Modifier.width(76.dp),
                                    apagada = a.vendido || !a.puedoPagar,
                                    serie = cartasDeLaTienda,
                                    enSerie = articulos.take(i).count { it.tipo == "CARD" && it.carta != null },
                                    onTocar = { onComprar(a.indice) },
                                )
                                Spacer(Modifier.width(12.dp))
                            }
                            FilaDeLista(
                                titulo = a.carta?.nombre.orEmpty(),
                                detalle = a.carta?.tipo.orEmpty(),
                                valor = if (a.vendido) tr("VENDIDA") else tr("{0} cr.", a.precio),
                                apagada = a.vendido || !a.puedoPagar,
                                onTocar = { onComprar(a.indice) },
                            )
                        }

                        "RELIC" -> FilaDeLista(
                            titulo = a.reliquia?.nombre.orEmpty(),
                            marca = a.reliquia?.takeIf { it.colores != 0 }?.let { rel -> { PuntosDeReliquia(rel.colores, 8.dp) } },
                            detalle = a.reliquia?.texto.orEmpty(),
                            valor = if (a.vendido) tr("VENDIDA") else tr("{0} cr.", a.precio),
                            apagada = a.vendido || !a.puedoPagar,
                            onTocar = { onComprar(a.indice) },
                        )

                        "DUPLICATE" -> FilaDeLista(
                            titulo = forge.neo.NeoText.get("ascent.shop.duplicate"),
                            detalle = forge.neo.NeoText.get("ascent.shop.duplicate.desc"),
                            valor = if (a.vendido) tr("HECHO") else tr("{0} cr.", a.precio),
                            apagada = a.vendido || !a.puedoPagar,
                            onTocar = {
                                onAbrirDuplicar()
                                quitandoCon = a.indice
                            },
                        )

                        else -> FilaDeLista(
                            titulo = if (a.cuantasQuita > 1) {
                                tr("Quitar {0} cartas del mazo", a.cuantasQuita)
                            } else {
                                tr("Quitar una carta del mazo")
                            },
                            // Se cobra UNA vez aunque se quiten dos: lo que se
                            // compra es el servicio, no cada carta.
                            detalle = tr("Quitar la peor carta vale m\u00e1s que a\u00f1adir una buena."),
                            valor = if (a.vendido) tr("HECHO") else tr("{0} cr.", a.precio),
                            apagada = a.vendido || (!a.puedoPagar && !a.pagado),
                            onTocar = { quitandoCon = a.indice },
                        )
                    }
                }

                // VENDER RELIQUIAS (decision 540): debajo del mostrador, cada una
                // con lo que te dan por su rareza.
                if (paraVender.isNotEmpty()) {
                    item {
                        Spacer(Modifier.height(8.dp))
                        Text(forge.neo.NeoText.get("ascent.shop.sellTitle"),
                            style = MaterialTheme.typography.titleSmall, color = Neo.Texto)
                        Text(forge.neo.NeoText.get("ascent.shop.sellHint"),
                            color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
                    }
                    items(paraVender.size) { i ->
                        val v = paraVender[i]
                        val marcada = vendiendo == v.reliquia.id
                        Column {
                            FilaDeLista(
                                titulo = v.reliquia.nombre,
                                marca = if (v.reliquia.colores != 0) { { PuntosDeReliquia(v.reliquia.colores, 8.dp) } } else null,
                                detalle = v.reliquia.texto,
                                valor = forge.neo.NeoText.get("ascent.shop.sellPrice", v.precio),
                                apagada = false,
                                onTocar = { vendiendo = if (marcada) null else v.reliquia.id },
                            )
                            if (marcada) {
                                Spacer(Modifier.height(6.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    BotonPlano(tr("Cancelar")) { vendiendo = null }
                                    BotonGrande(forge.neo.NeoText.get("ascent.shop.sellFor", v.precio)) {
                                        vendiendo = null
                                        onVender(v.reliquia.id)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ======================================================================
//  Los eventos
// ======================================================================

/**
 * UN EVENTO: un texto, dos o tres opciones y lo que pasa con cada una.
 *
 * La regla que separa esto de una tragaperras: **una opcion dice lo que hace, o
 * dice que es una apuesta.**  Nunca las dos cosas a medias.  Las normales
 * llevan su efecto escrito con el numero; las de azar dicen que son de azar y
 * con que probabilidad.
 *
 * Y tres mas, todas por lo mismo: un evento **nunca mata** (el danyo deja en 1
 * como minimo), **siempre se puede uno marchar** sin coste, y **lo que no se
 * puede pagar se ve apagado con el motivo** en vez de dejarte tocarlo y
 * contestarte que no.
 */
@Composable
fun AscentEventScreen(
    evento: AscentBridge.EventoBrief?,
    resultado: AscentBridge.ResultadoEvento?,
    /** Cuando el resultado pide elegir carta: las tres que se ofrecen. */
    cartas: List<CardBrief>,
    /** Y cuando pide quitar: el mazo. */
    mazo: List<CardBrief>,
    onElegir: (Int) -> Unit,
    onCogerCarta: (Int) -> Unit,
    onQuitarCarta: (Int) -> Unit,
    /** Y cuando pide duplicar (el espejo, decision 797): las que admiten otra copia. */
    paraDuplicar: List<CardBrief>,
    onDuplicarCarta: (Int) -> Unit,
    onVolverAOpciones: () -> Unit,
    onSeguir: () -> Unit,
    /** "Tu mazo" y "Reliquias", a la derecha de la cabecera (decision 181). */
    consulta: @Composable RowScope.() -> Unit = {},
) {
    if (evento == null) {
        Box(Modifier.fillMaxSize().background(Neo.Mesa), contentAlignment = Alignment.Center) {
            Text("...", color = Neo.TextoSuave)
        }
        return
    }

    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        ParticleField(Modifier.fillMaxSize(), cuantas = 16, intensidad = 0.55f)

        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(titulo = evento.titulo) {
                consulta()
                Spacer(Modifier.width(10.dp))
                Pastilla(tr("Vida"), "" + (resultado?.vida ?: evento.vida) + "/" +
                    (resultado?.vidaMaxima ?: evento.vidaMaxima), Neo.Peligro)
                Spacer(Modifier.width(8.dp))
                Pastilla(tr("Cr\u00e9ditos"), "" + (resultado?.creditos ?: evento.creditos))
            }

            when {
                // ---- todavia no se ha elegido -------------------------
                resultado == null -> Column(
                    Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 28.dp, vertical = 24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        evento.texto,
                        color = Neo.Texto,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 760.dp).padding(bottom = 24.dp),
                    )
                    evento.opciones.forEach { o ->
                        Column(
                            Modifier.padding(vertical = 5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            // ⚠️ `contentAlignment` y no un `Box` a secas: el
                            // boton se dimensiona por su texto, asi que dentro
                            // de una caja de ancho fijo se quedaba pegado a la
                            // izquierda y las opciones salian escalonadas.  Y
                            // el ancho fijo si hace falta: opciones de anchos
                            // distintos se leen como cosas distintas, y son
                            // alternativas de lo mismo.
                            // Tope y no medida: en un movil 560 dp se salen de
                            // la pantalla, y lo que se pierde es el boton.
                            Box(
                                Modifier.fillMaxWidth(0.94f).widthIn(max = 560.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (o.disponible) {
                                    BotonGrande(o.texto, color = Neo.Acento) { onElegir(o.indice) }
                                } else {
                                    BotonGrande(o.texto, habilitado = false) {}
                                }
                            }
                            if (!o.disponible && o.motivo.isNotBlank()) {
                                // Un boton apagado sin explicacion deja al
                                // jugador buscando que ha hecho mal.
                                Text(
                                    o.motivo,
                                    color = Neo.Aviso,
                                    style = TextStyle(fontSize = 11.sp),
                                    textAlign = TextAlign.Center,
                                )
                            }
                        }
                    }
                }

                // ---- hay que elegir una carta -------------------------
                resultado.despues == "PICK_CARD" -> Column(Modifier.weight(1f).fillMaxWidth()) {
                    Text(
                        tr("Elige una carta"),
                        style = MaterialTheme.typography.titleMedium,
                        color = Neo.Texto,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    CartasCentradas(
                        cartas = cartas,
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        onTocar = onCogerCarta,
                    )
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        // Se puede no coger ninguna, igual que en el premio: en
                        // un mazo de treinta, meter una mala es peor que no
                        // meter ninguna.  Aqui lo que se pago ya esta pagado,
                        // asi que la salida va al mapa.
                        BotonPlano(tr("No coger ninguna"), onPulsar = onSeguir)
                    }
                }

                // ---- o quitar una ------------------------------------
                resultado.despues.startsWith("REMOVE_CARD") -> Column(Modifier.weight(1f).fillMaxWidth()) {
                    Text(
                        tr("Qu\u00e9 carta se va"),
                        style = MaterialTheme.typography.titleMedium,
                        color = Neo.Texto,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    RejillaDeCartas(
                        cartas = mazo,
                        modifier = Modifier.weight(1f),
                        ancho = 104.dp,
                        onTocar = onQuitarCarta,
                    )
                    // Solo se puede volver cuando TODAVIA no ha pasado nada (la
                    // hoguera).  Con el coleccionista no: ya te ha pagado, y
                    // salir sin entregar la carta seria dinero gratis.
                    if (resultado.despues == "REMOVE_CARD_FREE") {
                        Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                            BotonPlano(tr("Volver"), onPulsar = onVolverAOpciones)
                        }
                    }
                }

                // ---- o duplicarla: se paga al elegir, asi que se puede volver
                resultado.despues.startsWith("DUPLICATE") -> Column(Modifier.weight(1f).fillMaxWidth()) {
                    Text(
                        forge.neo.NeoText.get("ascent.shop.duplicateTitle"),
                        style = MaterialTheme.typography.titleMedium,
                        color = Neo.Texto,
                        modifier = Modifier.padding(horizontal = 20.dp),
                    )
                    RejillaDeCartas(
                        cartas = paraDuplicar,
                        modifier = Modifier.weight(1f),
                        ancho = 104.dp,
                        onTocar = onDuplicarCarta,
                    )
                    Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                        BotonPlano(tr("Volver"), onPulsar = onVolverAOpciones)
                    }
                }

                // ---- o ya esta ---------------------------------------
                else -> Column(
                    Modifier.weight(1f).fillMaxWidth().padding(28.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        resultado.texto,
                        color = Neo.Texto,
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.widthIn(max = 760.dp).padding(bottom = 24.dp),
                    )
                    BotonGrande(tr("Al mapa"), onPulsar = onSeguir)
                }
            }
        }
    }
}

// ======================================================================
//  El final de la run
// ======================================================================

/**
 * EL RESUMEN: donde se decide si hay otra run.
 *
 * El criterio de exito declarado del modo es *"apetece volver a intentarlo
 * despues de perder"*, y sin esto perder te devolvia al menu **sin decir
 * nada**: ni cuanto habias subido, ni con que mazo, ni que llevabas.  El
 * momento donde se decide si hay otra estaba en blanco.
 *
 * La run **ya no existe** cuando esto se ve: lo que se pinta es una foto hecha
 * antes de borrarla.
 */
@Composable
fun AscentOverScreen(
    resumen: AscentBridge.Resumen,
    onOtraVez: () -> Unit,
    onMenu: () -> Unit,
    /** Seguir en modo infinito; solo en el resumen de la victoria (decision 229). */
    onInfinito: (() -> Unit)? = null,
) {
    BoxWithConstraints(Modifier.fillMaxSize().background(Neo.Mesa)) {
        val dosColumnas = maxWidth >= 820.dp
        // Se guarda aqui: dentro del `Column` de abajo el receptor ya es
        // `ColumnScope` y `maxHeight` deja de resolverse.
        val altoDisponible = maxHeight

        ParticleField(
            Modifier.fillMaxSize(),
            cuantas = if (resumen.ganada) 40 else 10,
            intensidad = if (resumen.ganada) 1.2f else 0.35f,
        )

        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = if (resumen.ganada) tr("Run completada") else tr("Se acab\u00f3"),
                subtitulo = if (resumen.infinito > 0) {
                    tr("Modo infinito: llegaste al nivel \u221e{0}", resumen.infinito)
                } else if (resumen.ganada) {
                    tr("Los tres actos")
                } else {
                    tr("Acto {0}, {1} nodos superados", resumen.acto, resumen.nodos)
                },
            ) {
                BotonPlano(tr("Al men\u00fa"), onPulsar = onMenu)
                Spacer(Modifier.width(12.dp))
                if (onInfinito != null) {
                    BotonPlano(tr("Otra run"), onPulsar = onOtraVez)
                    Spacer(Modifier.width(12.dp))
                    BotonGrande(tr("Seguir en modo infinito"), onPulsar = onInfinito)
                } else {
                    BotonGrande(tr("Otra run"), onPulsar = onOtraVez)
                }
            }

            if (onInfinito != null) {
                Text(
                    tr("Mismo mazo, reliquias y cr\u00e9ditos. Cada nivel, los rivales tienen m\u00e1s vida, m\u00e1s reliquias y m\u00e1s tierras de salida, hasta que caigas. La victoria ya est\u00e1 apuntada."),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 12.sp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }
            if (resumen.infinito > 0) {
                Text(
                    if (resumen.nuevoRecord) tr("\u00a1Nuevo r\u00e9cord de profundidad: \u221e{0}!", resumen.recordInfinito)
                    else tr("Tu r\u00e9cord: \u221e{0}", resumen.recordInfinito),
                    color = Neo.Aviso,
                    style = TextStyle(fontSize = 14.sp, fontWeight = FontWeight.Bold),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                )
            }

            // LA CHAPA DE UNA RUN GANADA: lo que se ensenya en una captura.
            //
            // Portada del escritorio, donde salio de que subir de Ascension no
            // se notara en ningun sitio: ganar a nivel 6 se veia exactamente
            // igual que ganar sin Ascension, y una escalera que no se nota que
            // has subido no es una escalera.
            //
            // Solo al ganar Y con nivel > 0: a nivel 0 repetiria palabra por
            // palabra el titulo que tiene encima, y un trofeo por haber perdido
            // seria mentir al jugador.
            if (resumen.ganada && resumen.ascension > 0) {
                Trofeo(resumen)
            }

            if (dosColumnas) {
                Row(Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        Modifier
                            .width(320.dp)
                            .fillMaxHeight()
                            .verticalScroll(rememberScrollState())
                            .padding(start = 20.dp, end = 12.dp, bottom = 20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        ResumenDeLaRun(resumen)
                    }
                    Column(Modifier.weight(1f).fillMaxHeight()) {
                        MazoDelFinal(resumen, Modifier.weight(1f))
                    }
                }
            } else {
                Column(Modifier.weight(1f).fillMaxWidth()) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(max = altoDisponible * 0.46f)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        ResumenDeLaRun(resumen)
                    }
                    Spacer(Modifier.height(8.dp))
                    MazoDelFinal(resumen, Modifier.weight(1f), estrecho = true)
                }
            }
        }
    }
}

/** La chapa dorada de la victoria, con el nivel en grande. */
@Composable
private fun Trofeo(resumen: AscentBridge.Resumen) {
    Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Mana.mezcla(Neo.Aviso, 0.18f))
                .border(1.5.dp, Neo.Aviso.copy(alpha = 0.7f), RoundedCornerShape(12.dp))
                .padding(horizontal = 22.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                tr("ASCENSI\u00d3N {0}", resumen.ascension),
                color = Neo.Aviso,
                style = TextStyle(
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                ),
            )
            Text(
                (if (resumen.commander) tr("Commander") else tr("Est\u00e1ndar")) + "  \u00b7  " +
                    tr("{0} runs completadas", resumen.victoriasTotales),
                color = Neo.TextoSuave,
                style = TextStyle(fontSize = 11.sp),
            )
        }
    }
}

@Composable
private fun ResumenDeLaRun(resumen: AscentBridge.Resumen) {
    // Perdida por cerrar la app a mitad de un combate (decision 545).
    if (resumen.cerradaAMedias) {
        Text(
            forge.neo.NeoText.get("ascent.over.interrupted", resumen.acto),
            color = Neo.Peligro,
            style = TextStyle(fontSize = 13.sp),
        )
    }
    // El codigo de la run, para retar a otro a la misma (decision 234).
    BotonCodigo(resumen.codigo)
    // Superado un reto: la racha, con su llama.  Es lo que se captura para
    // presumir (decision 242).
    if (resumen.racha > 0) {
        Text(
            "\uD83D\uDD25 " + textoDeRacha(resumen.racha, resumen.rachaSemanal),
            color = Neo.Aviso,
            style = TextStyle(fontSize = 16.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
        )
    }
    // Lo UNICO que sobrevive a la run, asi que se dice aqui y con claridad: es
    // la respuesta a "y todo esto para que".
    if (resumen.desbloqueada) {
        Panel(borde = Neo.Aviso.copy(alpha = 0.6f)) {
            Text(
                tr("Ascensi\u00f3n {0} desbloqueada", resumen.ascension + 1),
                style = MaterialTheme.typography.titleSmall,
                color = Neo.Aviso,
            )
            if (resumen.efectoDesbloqueado.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                // Y QUE trae.  Sin esto el desbloqueo es un numero: no hay
                // forma de saber si lo que te acaban de dar es un escalon o un
                // muro, y el premio de una run entera se queda en una pastilla.
                Text(
                    tr("A\u00f1ade: {0}", resumen.efectoDesbloqueado),
                    color = Neo.TextoSuave,
                    style = TextStyle(fontSize = 11.sp),
                )
            }
        }
    }

    Panel {
        Text(tr("C\u00f3mo acab\u00f3"), style = MaterialTheme.typography.titleSmall, color = Neo.Texto)
        Spacer(Modifier.height(6.dp))
        Dato(tr("Modo"), if (resumen.commander) tr("Commander") else tr("Est\u00e1ndar"))
        Dato(tr("Acto"), "" + resumen.acto)
        Dato(tr("Nodos"), "" + resumen.nodos)
        Dato(tr("Vida"), "" + resumen.vida + "/" + resumen.vidaMaxima)
        Dato(tr("Oro"), "" + resumen.creditos)
        // La Ascension solo cuando NO hay chapa: ganando, el trofeo de arriba ya
        // lo dice con letra grande, y repetirlo aqui es el mismo dato dos veces.
        if (!(resumen.ganada && resumen.ascension > 0)) {
            Dato(tr("Ascensi\u00f3n"), "" + resumen.ascension)
        }
        resumen.comandante?.let { Dato(tr("Comandante"), it) }
    }

    if (resumen.hitos.isNotEmpty()) {
        Panel(borde = Neo.Valido.copy(alpha = 0.5f)) {
            Text(
                tr("Hitos conseguidos"),
                style = MaterialTheme.typography.titleSmall,
                color = Neo.Valido,
            )
            Spacer(Modifier.height(6.dp))
            resumen.hitos.forEach { (nombre, abre) ->
                Text(nombre, color = Neo.Texto, style = MaterialTheme.typography.bodyLarge)
                // La mitad que hace que el hito valga la pena: QUE abre.  Sin
                // eso es un cartel de enhorabuena y nada mas.
                Text(abre, color = Neo.TextoSuave, style = TextStyle(fontSize = 11.sp))
                Spacer(Modifier.height(8.dp))
            }
        }
    }

    if (resumen.reliquias.isNotEmpty()) {
        Panel {
            Text(
                tr("{0} reliquias", resumen.reliquias.size),
                style = MaterialTheme.typography.titleSmall,
                color = Neo.Texto,
            )
            Spacer(Modifier.height(6.dp))
            resumen.reliquias.forEach { r ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    PuntosDeReliquia(r.colores)
                    if (r.colores != 0) Spacer(Modifier.width(4.dp))
                    Text(
                        r.nombre,
                        color = Neo.Acento,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Text(r.texto, color = Neo.TextoSuave, style = TextStyle(fontSize = 10.sp))
                Spacer(Modifier.height(6.dp))
            }
        }
    }
}

@Composable
private fun MazoDelFinal(
    resumen: AscentBridge.Resumen,
    modifier: Modifier = Modifier,
    estrecho: Boolean = false,
) {
    Column(modifier) {
        Text(
            // Lo que hace que este momento funcione en un roguelike es VER lo
            // que habias construido: el mazo del final no se parece en nada al
            // que te dieron, y esa es la historia de la run.
            tr("El mazo con el que acabaste  \u00b7  {0} cartas", resumen.mazo.size),
            style = MaterialTheme.typography.titleMedium,
            color = Neo.Texto,
            modifier = Modifier.padding(start = if (estrecho) 16.dp else 0.dp, bottom = 8.dp),
        )
        RejillaDeCartas(
            cartas = resumen.mazo,
            modifier = Modifier.weight(1f),
            ancho = if (estrecho) 80.dp else 96.dp,
            relleno = PaddingValues(
                start = if (estrecho) 12.dp else 0.dp,
                end = 20.dp,
                bottom = 20.dp,
            ),
        )
    }
}

// ======================================================================
//  El mazo de la run
// ======================================================================

/**
 * Mirar el mazo.  De mas caro a mas barato, como en todas partes... o POR
 * TIPO (decision 285, Discord: *"add the ability to sort by type ... see how
 * many lands I have as well as other card types"*): una linea con cuantas hay
 * de cada tipo, los botones Por coste / Por tipo y, por tipo, un rotulo al
 * empezar cada grupo.  La preferencia es la del escritorio (`AscentDecks`).
 *
 * Y cambiar el ARTE (decision 250, Discord: *"final fantasy sets duh ... I hate
 * marvel cards"*): tocar una carta abre el selector del editor.  Es solo el
 * dibujo - `AscentDecks.switchPrinting` del escritorio -.  Con [onCambiado] null
 * se mira y nada mas: por encima de un premio, una tienda o un descanso, que ya
 * tienen su copia del mazo.
 */
@Composable
fun AscentDeckScreen(
    cartas: List<CardBrief>,
    comandante: CardBrief?,
    onVolver: () -> Unit,
    onCambiado: ((List<CardBrief>, AscentBridge.RunBrief?) -> Unit)? = null,
    /** Su pareja de mando, al lado del comandante (Discord, 28-10-2026). */
    companero: CardBrief? = null,
) {
    var selector by remember { mutableStateOf<Pair<String, List<forge.neo.android.engine.DeckEditorBridge.Impresion>>?>(null) }
    // La lista que se ensenya: la que llega, o la reordenada desde aqui.
    var lista by remember(cartas) { mutableStateOf(cartas) }
    var porTipo by remember { mutableStateOf(AscentBridge.porTipo()) }
    val grupos = remember(lista) { AscentBridge.gruposVistos }
    val tipos = remember(lista) { AscentBridge.tiposVistos }
    var copiasDelArte by remember { mutableIntStateOf(1) }
    var copiasACambiar by remember { mutableIntStateOf(1) }
    val abrir: (Int, Boolean) -> Unit = { indice, deMando ->
        AscentBridge.impresionesDe(indice, deMando) { nombre, lista, copias ->
            if (lista.size > 1) {
                copiasDelArte = copias
                copiasACambiar = copias
                selector = nombre to lista
            }
        }
    }
    Box(Modifier.fillMaxSize().background(Neo.Mesa)) {
        Column(Modifier.fillMaxSize()) {
            CabeceraDeModo(
                titulo = tr("Tu mazo"),
                subtitulo = (if (porTipo) tr("{0} cartas, por tipo", lista.size)
                    else tr("{0} cartas, de más cara a más barata", lista.size)) +
                    if (onCambiado != null) "  ·  " + tr("Toca una carta para cambiar su arte.") else "",
                onVolver = onVolver,
            )
            // Todo lo de aqui abajo va DENTRO de la rejilla y se va al bajar
            // (decision 462): en un movil en horizontal se comia mas de media
            // pantalla antes de la primera carta.
            RejillaDeCartas(
                cartas = lista,
                modifier = Modifier.weight(1f),
                ancho = 104.dp,
                cabecera = { i ->
                    val g = grupos.getOrNull(i)
                    if (g == null || g == grupos.getOrNull(i - 1)) null
                    else g.uppercase() + "  ·  " + grupos.count { it == g }
                },
                onTocar = if (onCambiado != null) ({ i -> abrir(i, false) }) else null,
                encabezado = { Column {
            // Cuantas de cada tipo y en que orden (decision 285).
            FilaQueSaltaFila(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), alFinal = false) {
                if (tipos.isNotEmpty()) {
                    Text(
                        tipos,
                        color = Neo.Texto,
                        style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(end = 12.dp),
                    )
                }
                Chip(tr("Por coste"), !porTipo) {
                    if (porTipo) {
                        porTipo = false
                        AscentBridge.ordenarPorTipo(false) { lista = it }
                    }
                }
                Chip(tr("Por tipo"), porTipo) {
                    if (!porTipo) {
                        porTipo = true
                        AscentBridge.ordenarPorTipo(true) { lista = it }
                    }
                }
            }
            // RECORDAR LOS ARTES (decision 271, Discord: "every time I start a
            // new run, I have to edit the deck styles over again").  Apagado de
            // fabrica; con el puesto, el arte que eliges es tu favorito y las
            // runs siguientes, los premios y la tienda salen con el.
            if (onCambiado != null) {
                var recordar by remember {
                    mutableStateOf(runCatching { forge.neo.ascent.AscentArt.enabled() }.getOrDefault(false))
                }
                Row(Modifier.padding(horizontal = 20.dp, vertical = 4.dp)) {
                    Chip((if (recordar) "✓ " else "") + tr("Recordar estos artes para las próximas runs"), recordar) {
                        recordar = !recordar
                        runCatching { forge.neo.ascent.AscentArt.setEnabled(recordar) }
                    }
                }
            }
            // El comandante, una carta MAS y del tamanyo de las otras, con su
            // rotulo encima como los grupos (decision 462).
            comandante?.let {
                Column(Modifier.padding(top = 6.dp)) {
                    Text(
                        tr("Tu comandante").uppercase(),
                        color = Neo.Texto,
                        style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                    )
                    Box(Modifier.fillMaxWidth().padding(top = 3.dp, bottom = 8.dp).height(1.dp).background(Neo.Borde))
                    // Con su pareja al lado (Partner, Background...): la zona de
                    // mando ya la llevaba, pero aqui solo salia el primero y
                    // parecia que faltaba (Discord, 28-10-2026).
                    androidx.compose.foundation.layout.Row(
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
                    ) {
                        CartaTocable(
                            it,
                            Modifier.width(104.dp),
                            onTocar = if (onCambiado != null) ({ abrir(0, true) }) else null,
                        )
                        companero?.let { pareja ->
                            CartaTocable(
                                pareja,
                                Modifier.width(104.dp),
                                onTocar = if (onCambiado != null) ({ abrir(1, true) }) else null,
                            )
                        }
                    }
                }
            }
                } },
            )
        }
        selector?.let { (nombre, impresiones) ->
            SelectorDeArte(
                titulo = tr("Arte de {0}", nombre),
                ayuda = tr("Es solo el dibujo: la run no cambia."),
                impresiones = impresiones,
                onCancelar = { selector = null },
                cabecera = if (copiasDelArte <= 1) null else {
                    { ContadorDeCopias(copiasACambiar, copiasDelArte) { copiasACambiar = it } }
                },
                onElegir = { id ->
                    selector = null
                    AscentBridge.elegirImpresion(id, copiasACambiar) { nuevas, brief ->
                        onCambiado?.invoke(nuevas, brief)
                    }
                },
            )
        }
    }
}
