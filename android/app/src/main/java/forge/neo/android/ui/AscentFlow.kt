package forge.neo.android.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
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
import forge.neo.android.engine.AscentBridge
import forge.neo.android.engine.AscentMatch
import forge.neo.android.engine.MatchHub

/**
 * LA NAVEGACION DE ASCENSO.
 *
 * El bucle entero, que es lo que hace esta clase:
 *
 * ```
 *   mapa --eliges nodo--> se juega / se resuelve --> premio --> mapa
 *                                  |
 *                                  +-- pierdes --> se acaba la run
 * ```
 *
 * ⚠️ **Y el nodo se marca superado al GANARLO, no al entrar.**  Es la unica
 * forma de hacer trampa que tendria el modo: entrar en un combate, ver que la
 * partida va mal y cerrar el juego para que al volver el nodo siga ahi pero con
 * otra mano.
 *
 * Los que NO son de pelear (tienda, evento, tesoro) si se marcan al entrar, y
 * eso tambien es correcto: no hay partida que rebobinar, y lo que evita es
 * volver a tirar el escaparate o el evento saliendo del juego y entrando otra
 * vez.
 */
@Composable
fun AscentFlow(onSalir: () -> Unit, onAviso: (String) -> Unit) {

    val volviendo = vuelveASuPartida("ascenso")
    var pantalla by recuerdaViva("ascenso.pantalla") { mutableStateOf<PantallaAscenso>(PantallaAscenso.Entrando) }
    var run by recuerdaViva("ascenso.run") { mutableStateOf<AscentBridge.RunBrief?>(null) }
    var mapa by recuerdaViva("ascenso.mapa") { mutableStateOf<AscentBridge.MapaBrief?>(null) }

    // Los del montaje de una run.
    var maxAscension by recuerdaViva("ascenso.maxAscension") { mutableIntStateOf(0) }
    var topeAscension by recuerdaViva("ascenso.topeAscension") { mutableIntStateOf(10) }
    var victorias by recuerdaViva("ascenso.victorias") { mutableIntStateOf(0) }
    var hitos by recuerdaViva("ascenso.hitos") { mutableStateOf<List<String>>(emptyList()) }
    var efectosDeAscension by recuerdaViva("ascenso.efectosDeAscension") { mutableStateOf<List<String>>(emptyList()) }
    var comandantes by recuerdaViva("ascenso.comandantes") { mutableStateOf<List<Pair<Int, CardBrief>>>(emptyList()) }
    var busquedaComandante by recuerdaViva("ascenso.busquedaComandante") { mutableStateOf("") }
    // Los comandantes favoritos (decision 251).
    var favoritos by recuerdaViva("ascenso.favoritos") { mutableStateOf<Set<String>>(emptySet()) }
    var soloFavoritos by recuerdaViva("ascenso.soloFavoritos") { mutableStateOf(false) }
    var cuantosFavoritos by recuerdaViva("ascenso.cuantosFavoritos") { mutableIntStateOf(0) }
    // «Con mazo montado» (decision 598).
    var soloMontados by recuerdaViva("ascenso.soloMontados") { mutableStateOf(false) }
    var montados by recuerdaViva("ascenso.montados") { mutableStateOf<Set<Int>>(emptySet()) }
    // La identidad de color exacta (decision 668); -1 = todas.
    var identidad by recuerdaViva("ascenso.identidad") { mutableIntStateOf(-1) }
    // Cuantos colores, de tanto a tanto (decision 669).
    var minColores by recuerdaViva("ascenso.minColores") { mutableIntStateOf(0) }
    var maxColores by recuerdaViva("ascenso.maxColores") { mutableIntStateOf(5) }
    // Las paginas de comandantes (decision 261): por donde va la siguiente, si
    // quedan, y si ya se ha pedido.  [vueltaComandantes] tira lo que llegue de
    // una busqueda vieja (escribir mientras cargaba la pagina siguiente).
    var desdeComandantes by recuerdaViva("ascenso.desdeComandantes") { mutableIntStateOf(0) }
    var hayMasComandantes by recuerdaViva("ascenso.hayMasComandantes") { mutableStateOf(false) }
    var pidiendoComandantes by recuerdaViva("ascenso.pidiendoComandantes") { mutableStateOf(false) }
    var vueltaComandantes by recuerdaViva("ascenso.vueltaComandantes") { mutableIntStateOf(0) }
    val buscarDeNuevo: () -> Unit = {
        val vuelta = ++vueltaComandantes
        AscentBridge.buscarComandantes(
            busquedaComandante, conPozo = true, soloFavoritos = soloFavoritos, soloMontados = soloMontados,
            identidad = identidad, minColores = minColores, maxColores = maxColores,
        ) { pagina, mas ->
            if (vuelta == vueltaComandantes) {
                comandantes = pagina
                desdeComandantes = pagina.size
                hayMasComandantes = mas
                pidiendoComandantes = false
                favoritos = AscentBridge.favoritos
            }
        }
        AscentBridge.cuantosFavoritos { cuantosFavoritos = it }
        AscentBridge.montados { montados = it }
    }
    val fuenteComandantes = FuenteDeComandantes(
        hayMas = hayMasComandantes,
        onMas = {
            if (!pidiendoComandantes && hayMasComandantes) {
                pidiendoComandantes = true
                val vuelta = vueltaComandantes
                AscentBridge.buscarComandantes(
                    busquedaComandante, conPozo = true, soloFavoritos = soloFavoritos, soloMontados = soloMontados,
            identidad = identidad, minColores = minColores, maxColores = maxColores,
                    desde = desdeComandantes,
                ) { pagina, mas ->
                    if (vuelta == vueltaComandantes) {
                        // El de "Al azar" ya puede estar arriba: no se repite.
                        val ya = comandantes.mapTo(HashSet()) { it.first }
                        comandantes = comandantes + pagina.filter { it.first !in ya }
                        desdeComandantes += pagina.size
                        hayMasComandantes = mas
                        pidiendoComandantes = false
                    }
                }
            }
        },
        // De TODOS (decision 261): la busqueda y el filtro de favoritos se quitan,
        // y el elegido sale el primero de la lista entera - encima de unos
        // resultados que no son los suyos despistaria.
        alAzar = { listo ->
            AscentBridge.comandanteAlAzar(conPozo = true) { par ->
                if (par != null) {
                    busquedaComandante = ""
                    soloFavoritos = false
                    soloMontados = false
                    // Los filtros de color se quedan: el azar sale de ellos (decision 669).
                    val vuelta = ++vueltaComandantes
                    AscentBridge.buscarComandantes(
                        "", conPozo = true, identidad = identidad, minColores = minColores, maxColores = maxColores,
                    ) { pagina, mas ->
                        if (vuelta == vueltaComandantes) {
                            comandantes = listOf(par) + pagina.filter { it.first != par.first }
                            desdeComandantes = pagina.size
                            hayMasComandantes = mas
                            pidiendoComandantes = false
                            favoritos = AscentBridge.favoritos
                            listo(par.first)
                        }
                    }
                }
            }
        },
    )
    // De que expansiones salen las cartas (decision 200): la lista para elegir
    // se pide una vez; lo que deja el pozo elegido, en cada cambio.
    var expansiones by recuerdaViva("ascenso.expansiones") { mutableStateOf<List<AscentBridge.Expansion>>(emptyList()) }
    // Y con las Un-sets, para anyadir al bloque a medida (decision 741).
    var expansionesConUn by recuerdaViva("ascenso.expansionesConUn") { mutableStateOf<List<AscentBridge.Expansion>>(emptyList()) }
    var infoPozo by recuerdaViva("ascenso.infoPozo") { mutableStateOf<AscentBridge.InfoPozo?>(null) }
    LaunchedEffect(Unit) {
        AscentBridge.expansiones { expansiones = it }
        AscentBridge.expansiones(conUn = true) { expansionesConUn = it }
    }

    // Los del nodo en curso.
    var nodoActual by recuerdaViva("ascenso.nodoActual") { mutableStateOf(0 to 0) }
    var premio by recuerdaViva("ascenso.premio") { mutableStateOf<AscentBridge.PremioBrief?>(null) }
    var articulos by recuerdaViva("ascenso.articulos") { mutableStateOf<List<AscentBridge.ArticuloBrief>>(emptyList()) }
    var creditosTienda by recuerdaViva("ascenso.creditosTienda") { mutableIntStateOf(0) }
    // Tus reliquias para vender en la tienda (decision 540).
    var paraVender by recuerdaViva("ascenso.paraVender") { mutableStateOf<List<AscentBridge.VentaBrief>>(emptyList()) }
    var evento by recuerdaViva("ascenso.evento") { mutableStateOf<AscentBridge.EventoBrief?>(null) }
    var resultadoEvento by recuerdaViva("ascenso.resultadoEvento") { mutableStateOf<AscentBridge.ResultadoEvento?>(null) }
    var cartasDeEvento by recuerdaViva("ascenso.cartasDeEvento") { mutableStateOf<List<CardBrief>>(emptyList()) }
    /** Las del mazo que admiten otra copia, para la tienda y el espejo (decision 797). */
    var paraDuplicar by recuerdaViva("ascenso.paraDuplicar") { mutableStateOf<List<CardBrief>>(emptyList()) }
    var mazo by recuerdaViva("ascenso.mazo") { mutableStateOf<List<CardBrief>>(emptyList()) }
    var curaDescanso by recuerdaViva("ascenso.curaDescanso") { mutableIntStateOf(0) }
    var aTope by recuerdaViva("ascenso.aTope") { mutableStateOf(false) }
    var cuantasQuita by recuerdaViva("ascenso.cuantasQuita") { mutableIntStateOf(0) }
    var resumen by recuerdaViva("ascenso.resumen") { mutableStateOf<AscentBridge.Resumen?>(null) }
    var deVueltaA by recuerdaViva("ascenso.deVueltaA") { mutableStateOf<PantallaAscenso>(PantallaAscenso.Mapa) }
    // Lo que se consulta ENCIMA de un nodo (decision 181): "mazo", "reliquias"
    // o nada.  Va aparte de [mazo], que en el descanso, la tienda y el evento es
    // la lista de cartas para quitar.
    var consulta by recuerdaViva("ascenso.consulta") { mutableStateOf<String?>(null) }
    var consultaMazo by recuerdaViva("ascenso.consultaMazo") { mutableStateOf<List<CardBrief>>(emptyList()) }
    var consultaReliquias by recuerdaViva("ascenso.consultaReliquias") { mutableStateOf<List<AscentBridge.ReliquiaBrief>>(emptyList()) }
    // "mapa" (decision 299): la run y su mapa tal como estan, sin avanzarla.
    var consultaRun by recuerdaViva("ascenso.consultaRun") { mutableStateOf<AscentBridge.RunBrief?>(null) }
    var consultaMapa by recuerdaViva("ascenso.consultaMapa") { mutableStateOf<AscentBridge.MapaBrief?>(null) }
    var cuantasReliquias by recuerdaViva("ascenso.cuantasReliquias") { mutableIntStateOf(0) }

    /** El contador del boton "Reliquias (N)": cambia al coger una de premio, de tienda o de evento. */
    fun contarReliquias() {
        AscentBridge.reliquias { cuantasReliquias = it.size }
    }

    /** Se acabo la run: foto, desbloqueos y borrado.  En ese orden. */
    fun terminarRun(ganada: Boolean, cerradaAMedias: Boolean = false) {
        AscentBridge.terminar(ganada, cerradaAMedias) { r ->
            resumen = r
            pantalla = if (r == null) PantallaAscenso.Entrando else PantallaAscenso.Fin
            if (r == null) onSalir()
        }
    }

    /**
     * VOLVER AL MAPA, que es el unico sitio donde se cambia de acto.
     *
     * Todos los caminos de vuelta de un nodo pasan por aqui - el premio, el
     * descanso, la tienda, el evento, el visor del mazo y la pantalla de
     * continuar -, que es exactamente lo que pide `AscentBridge.volverAlMapa`:
     * antes habia un boton "Acto siguiente" en el mapa, y quien no lo pulsara
     * se quedaba encerrado en un acto ya ganado **con la run marcada como no
     * completable**.  Ver el aviso de esa funcion.
     */
    fun refrescarMapa() {
        AscentBridge.volverAlMapa { r, m, paso ->
            run = r
            mapa = m
            when (paso) {
                AscentBridge.Paso.RUN_GANADA -> terminarRun(true)
                AscentBridge.Paso.SIN_RUN -> onSalir()
                else -> pantalla = PantallaAscenso.Mapa
            }
        }
    }

    fun cargarDesbloqueos() {
        AscentBridge.desbloqueos { max, tope, v, h ->
            maxAscension = max
            topeAscension = tope
            victorias = v
            hitos = h
        }
        // Las diez frases de la escalera salen del motor y son texto fijo: se
        // piden una vez, no en cada toque del +/-.
        if (efectosDeAscension.isEmpty()) {
            AscentBridge.efectosDeAscension { efectosDeAscension = it }
        }
    }

    fun irAMontar() {
        cargarDesbloqueos()
        busquedaComandante = ""
        // Cada run nueva empieza con "todas" (decision 200).
        AscentBridge.ponerPozo("") { infoPozo = it }
        buscarDeNuevo()
        pantalla = PantallaAscenso.Montar
    }

    var preparando by recuerdaViva("ascenso.preparando") { mutableStateOf(false) }
    // El sobre del draft de salida (Estandar), mientras se draftea.
    var sobreDraft by recuerdaViva("ascenso.sobreDraft") { mutableStateOf<forge.neo.android.engine.LimitedBridge.Sobre?>(null) }
    var cogiendo by recuerdaViva("ascenso.cogiendo") { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        // De vuelta a un combate en marcha (decision 820): leer la run ahora
        // llevaria a "Continuar", con la mesa por detras.
        if (volviendo) return@LaunchedEffect
        // Android cerro la app con la run abierta (decision 843).
        val seguir = RetomarModo.tomar() != null
        // Lo primero de todo, y por el principio 8: registrar las reliquias en
        // el punto por el que pasan TODOS los caminos del modo.  Una reliquia
        // sin registrar no revienta - la run se juega sin ella, en silencio.
        AscentBridge.entrar(onFallo = { e ->
            // El error, a la vista: en Android no hay registro que mandarme y
            // una captura de esto basta para saber donde ha sido.
            onAviso(tr("Ascenso no ha podido abrir tu run ({0}). Mándame una captura de esto, por favor.",
                (e.javaClass.simpleName + ": " + e.message.orEmpty()).take(160)))
            onSalir()
        }) { r, cuantas, ganada, cerrada ->
            run = r
            if (cuantas == 0) onAviso(tr("Las reliquias de Ascenso no se han podido registrar."))
            if (cerrada) {
                // La app se cerro a mitad de un combate: cuenta como perdido
                // (decision 545), y el resumen lo dice.
                terminarRun(false, cerradaAMedias = true)
            } else if (ganada) {
                // La run estaba ganada y sin cerrar (se cerro el juego en el
                // botin del ultimo jefe).  Se cierra ahora, con su resumen.
                terminarRun(true)
            } else if (r == null) {
                cargarDesbloqueos()
                busquedaComandante = ""
                AscentBridge.ponerPozo("") { infoPozo = it }
                buscarDeNuevo()
                pantalla = PantallaAscenso.Montar
            } else if (seguir) {
                refrescarMapa()
            } else {
                pantalla = PantallaAscenso.Continuar
            }
        }
    }

    Apunta({
        when (pantalla) {
            is PantallaAscenso.Entrando, is PantallaAscenso.Continuar, is PantallaAscenso.Montar,
            is PantallaAscenso.Draft, is PantallaAscenso.DraftMazo, is PantallaAscenso.Fin -> null
            else -> "run"
        }
    }) { RetomarModo.dentro = it }

    BackHandler(enabled = Zoom.carta == null) {
        when (pantalla) {
            is PantallaAscenso.Continuar, is PantallaAscenso.Montar, is PantallaAscenso.Mapa -> onSalir()
            // Del draft de salida se vuelve al montaje: aun no hay run.
            is PantallaAscenso.Draft, is PantallaAscenso.DraftMazo -> {
                AscentBridge.soltarDraft()
                sobreDraft = null
                pantalla = PantallaAscenso.Montar
            }
            // Ni desde la mesa ni desde el premio: hay una partida en curso o
            // un botin sin recoger, y eso no se cierra de un manotazo.
            is PantallaAscenso.Mesa, is PantallaAscenso.Premio -> Unit
            is PantallaAscenso.Fin -> onSalir()
            // Mientras entra, atras SALE (decision 649): `refrescarMapa` pasa por
            // el hilo del motor, y si ese hilo esta ocupado - que es justo por lo
            // que no se sale de aqui - atras tampoco hacia nada.
            is PantallaAscenso.Entrando -> onSalir()
            else -> refrescarMapa()
        }
    }
    // Registrado DESPUES, asi que gana: con la consulta abierta, atras la cierra
    // y el nodo sigue ahi, con lo que ya se habia elegido.
    BackHandler(enabled = consulta != null && Zoom.carta == null) { consulta = null }

    // Al entrar en un nodo, el contador de reliquias al dia.
    LaunchedEffect(pantalla) {
        consulta = null
        when (pantalla) {
            is PantallaAscenso.Premio, is PantallaAscenso.Descanso,
            is PantallaAscenso.Tienda, is PantallaAscenso.Evento -> contarReliquias()
            else -> Unit
        }
    }

    val botonesDeConsulta: @Composable RowScope.() -> Unit = {
        BotonesDeConsulta(
            cuantasReliquias,
            onMazo = { AscentBridge.mazo { consultaMazo = it; consulta = "mazo" } },
            onReliquias = { AscentBridge.reliquias { consultaReliquias = it; consulta = "reliquias" } },
            onMapa = {
                AscentBridge.mapaParaMirar { r, m ->
                    consultaRun = r
                    consultaMapa = m
                    consulta = "mapa"
                }
            },
        )
    }

    Box(Modifier.fillMaxSize()) {
        when (pantalla) {

            is PantallaAscenso.Entrando -> Box(
                Modifier.fillMaxSize().background(Neo.Mesa),
                contentAlignment = Alignment.Center,
            ) {
                // Y SI TARDA DEMASIADO, UNA SALIDA (decision 649, principio 7): el
                // hilo del motor puede estar ocupado con otra cosa y entonces
                // esto no llega nunca.  A los 15 s, el aviso y "Volver".
                var tarda by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) {
                    kotlinx.coroutines.delay(15_000)
                    tarda = true
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(tr("Registrando las reliquias..."), color = Neo.TextoSuave)
                    if (tarda) {
                        Spacer(Modifier.height(12.dp))
                        Text(tr("Esto está tardando más de la cuenta."), color = Neo.Aviso)
                        Spacer(Modifier.height(10.dp))
                        BotonPlano(tr("Volver")) { onSalir() }
                    }
                }
            }

            // ---- continuar la run que hay -----------------------------
            is PantallaAscenso.Continuar -> {
                val r = run
                if (r == null) {
                    LaunchedEffect(Unit) { irAMontar() }
                } else {
                    AscentPickScreen(
                        run = r,
                        onContinuar = { refrescarMapa() },
                        onMazo = {
                            deVueltaA = PantallaAscenso.Continuar
                            AscentBridge.mazo { mazo = it; pantalla = PantallaAscenso.Mazo }
                        },
                        onNueva = { irAMontar() },
                        onAbandonar = { AscentBridge.abandonar { irAMontar() } },
                        onVolver = onSalir,
                    )
                }
            }

            // ---- montar una run ---------------------------------------
            is PantallaAscenso.Montar -> Box(Modifier.fillMaxSize()) { AscentSetupScreen(
                maxAscension = maxAscension,
                topeAscension = topeAscension,
                victorias = victorias,
                hitos = hitos,
                efectosDeAscension = efectosDeAscension,
                comandantes = comandantes,
                fuenteComandantes = fuenteComandantes,
                busqueda = busquedaComandante,
                hayRunAMedias = run != null,
                onBuscar = { texto ->
                    busquedaComandante = texto
                    buscarDeNuevo()
                },
                expansiones = expansiones,
                expansionesConUn = expansionesConUn,
                infoPozo = infoPozo,
                onPozo = { spec ->
                    AscentBridge.ponerPozo(spec) { info ->
                        infoPozo = info
                        buscarDeNuevo()
                    }
                },
                onSemilla = { fuente, texto, listo -> AscentBridge.leerSemilla(fuente, texto, listo) },
                favoritos = favoritos,
                soloFavoritos = soloFavoritos,
                cuantosFavoritos = cuantosFavoritos,
                onFavorito = { nombre ->
                    AscentBridge.alternarFavorito(nombre) {
                        // Quitando el ultimo con el filtro puesto, el filtro se va.
                        if (soloFavoritos && AscentBridge.favoritos.isEmpty()) soloFavoritos = false
                        buscarDeNuevo()
                    }
                },
                onSoloFavoritos = {
                    soloFavoritos = !soloFavoritos
                    buscarDeNuevo()
                },
                montados = FiltroMontados(soloMontados, montados) {
                    soloMontados = !soloMontados
                    buscarDeNuevo()
                },
                identidad = FiltroIdentidad(identidad, minColores, maxColores, onRango = { a, b ->
                    minColores = a
                    maxColores = b
                    buscarDeNuevo()
                }) { color ->
                    identidad = forge.neo.ascent.CommanderSearch.toggleIdentity(identidad, color)
                    buscarDeNuevo()
                },
                onEmpezarConCodigo = { codigoRun, propio, colores, indice, companero ->
                    preparando = true
                    AscentBridge.empezarConCodigo(codigoRun, propio, colores, indice, companero, onDraft = { sobre ->
                        preparando = false
                        sobreDraft = sobre
                        pantalla = PantallaAscenso.Draft
                    }) { nueva, fallo ->
                        preparando = false
                        if (fallo != null || nueva == null) {
                            onAviso(tr("La run no se pudo empezar.") + " " + (fallo ?: ""))
                        } else {
                            run = nueva
                            refrescarMapa()
                        }
                    }
                },
                onEmpezar = { commander, ascension, indice, colores, companero ->
                    preparando = true
                    AscentBridge.empezar(commander, ascension, indice, colores, companero, onDraft = { sobre ->
                        preparando = false
                        sobreDraft = sobre
                        pantalla = PantallaAscenso.Draft
                    }) { nueva, fallo ->
                        preparando = false
                        if (fallo != null || nueva == null) {
                            onAviso(tr("La run no se pudo empezar.") + " " + (fallo ?: ""))
                        } else {
                            run = nueva
                            refrescarMapa()
                        }
                    }
                },
                onVolver = onSalir,
            )
                // MONTANDO LA RUN (decision 649; Discord, 07-11-2026: *"Press play
                // and nothing happend"*).  Montar el mazo de salida tarda en un
                // movil, y la pantalla no decia nada: se volvia atras y se
                // entraba otra vez con el motor aun ocupado.  Tapa la pantalla
                // (un segundo toque no empieza otra) hasta que vuelve.
                if (preparando) Box(
                    Modifier.fillMaxSize()
                        .background(Neo.Mesa.copy(alpha = 0.88f))
                        .pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent() } },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(tr("Preparando tu run..."), color = Neo.Texto)
                }
            }

            // ---- el draft del mazo de salida (Estandar) -----------------
            is PantallaAscenso.Draft -> sobreDraft?.let { sobre ->
                DraftPickScreen(
                    sobre = sobre,
                    guardando = cogiendo,
                    onCambiarDeLado = { pick, listo -> AscentBridge.cambiarDeLadoSalida(pick, listo) },
                    onElegir = { i ->
                        if (!cogiendo) {
                            cogiendo = true
                            AscentBridge.elegirEnDraft(i) { siguiente, fallo ->
                                cogiendo = false
                                when {
                                    siguiente == null -> onAviso(tr("La run no se pudo empezar.") + " " + (fallo ?: ""))
                                    // El ultimo pick: a montar el mazo con el pool.
                                    siguiente.terminado -> {
                                        sobreDraft = null
                                        pantalla = PantallaAscenso.DraftMazo
                                    }
                                    else -> sobreDraft = siguiente
                                }
                            }
                        }
                    },
                    onAbandonar = {
                        AscentBridge.soltarDraft()
                        sobreDraft = null
                        pantalla = PantallaAscenso.Montar
                    },
                    totalSobres = forge.neo.ascent.AscentDraft.PACKS,
                )
            }

            // ---- montar el mazo de salida con el pool del draft --------
            // El constructor de limitado de siempre; guardar un mazo de 30
            // empieza la run.  Volver sin guardarlo vuelve al montaje.
            is PantallaAscenso.DraftMazo -> DeckEditorScreen(
                abrir = { onListo -> AscentBridge.abrirEditorDeSalida(onListo) },
                clave = "ascent-draft",
                onVolver = {
                    AscentBridge.soltarDraft()
                    pantalla = PantallaAscenso.Montar
                },
                onGuardado = {
                    AscentBridge.empezarConMazoDeSalida { nueva, fallo ->
                        when {
                            nueva != null -> {
                                run = nueva
                                refrescarMapa()
                            }
                            fallo != null -> onAviso(tr("La run no se pudo empezar.") + " " + fallo)
                        }
                    }
                },
                onBorrado = {},
                sePuedeBorrar = false,
            )

            // ---- el mapa ----------------------------------------------
            is PantallaAscenso.Mapa -> AscentMapScreen(
                run = run,
                mapa = mapa,
                onEntrar = { fila, columna ->
                    nodoActual = fila to columna
                    entrarEnNodo(
                        fila, columna,
                        onCombate = { pantalla = PantallaAscenso.Mesa },
                        onDescanso = {
                            AscentBridge.cuantoCura { cura, tope, cuantas ->
                                curaDescanso = cura
                                aTope = tope
                                cuantasQuita = cuantas
                                AscentBridge.mazoParaQuitar { cartas, _ ->
                                    mazo = cartas
                                    pantalla = PantallaAscenso.Descanso
                                }
                            }
                        },
                        onTienda = {
                            AscentBridge.tienda(fila, columna) { lista, creditos ->
                                articulos = lista
                                creditosTienda = creditos
                                AscentBridge.reliquiasParaVender { paraVender = it }
                                AscentBridge.mazoParaQuitar { cartas, _ ->
                                    mazo = cartas
                                    pantalla = PantallaAscenso.Tienda
                                }
                            }
                        },
                        onEvento = {
                            resultadoEvento = null
                            cartasDeEvento = emptyList()
                            AscentBridge.evento(fila, columna) { e ->
                                evento = e
                                pantalla = PantallaAscenso.Evento
                            }
                        },
                        onTesoro = {
                            AscentBridge.premio(fila, columna) { p ->
                                premio = p
                                pantalla = PantallaAscenso.Premio
                            }
                        },
                        onFallo = { onAviso(tr("Ese nodo ya no está disponible.")) },
                        onJugar = { f, c ->
                            AscentMatch.jugar(
                                f, c,
                                onArrancada = { fallo ->
                                    if (fallo != null) {
                                        onAviso(tr("El combate no arranc\u00f3.") + " " + fallo)
                                        refrescarMapa()
                                    }
                                },
                                onFin = { resultado ->
                                    // La mesa se limpia SIEMPRE al terminar,
                                    // haya ganado o no: quedarse mirando una
                                    // partida acabada sin salida es peor que
                                    // cualquier pantalla.
                                    MatchHub.abandonar()
                                    if (!resultado.viva) {
                                        terminarRun(false)
                                    } else if (resultado.escudo) {
                                        // Perdido, pero el escudo te ha salvado:
                                        // el nodo cuenta, SIN premio, y se dice.
                                        AscentBridge.marcarSuperado(f, c) {
                                            pantalla = PantallaAscenso.Mapa
                                            refrescarMapa()
                                            // Con la casilla de escudos (decision 715), que sepa que viene otro.
                                            val otro = runCatching {
                                                val r = forge.neo.ascent.AscentRun.current()
                                                r != null && r.hasWards() && r.act < forge.neo.ascent.AscentRun.ACTS
                                            }.getOrDefault(false)
                                            onAviso(tr("El escudo se ha roto: perdiste el duelo, pero la run sigue con {0} vidas. Ese nodo no da premio.", resultado.vida)
                                                + (if (otro) " " + forge.neo.NeoText.get("ascent.shield.broke.next") else ""))
                                        }
                                    } else {
                                        // Y AQUI se marca el nodo: al ganarlo.
                                        AscentBridge.marcarSuperado(f, c) {
                                            AscentBridge.premio(f, c) { p ->
                                                premio = p
                                                pantalla = PantallaAscenso.Premio
                                            }
                                        }
                                    }
                                },
                            )
                        },
                    )
                },
                onMazo = {
                    deVueltaA = PantallaAscenso.Mapa
                    AscentBridge.mazo { mazo = it; pantalla = PantallaAscenso.Mazo }
                },
                onAbandonar = { AscentBridge.abandonar { onSalir() } },
                onVolver = onSalir,
            )

            // ---- la mesa ----------------------------------------------
            is PantallaAscenso.Mesa -> TableScreen(
                mesa = MatchHub.mesa,
                arrancando = MatchHub.arrancando,
                onSalir = {
                    // Salir CONCEDE, o sea que se pierde el combate - y con el,
                    // la run.  Es lo correcto: si no, abandonar seria la forma
                    // de no perder nunca un nodo.
                    MatchHub.abandonar()
                },
                onTocarCarta = { MatchHub.tocarCarta(it) },
                onTocarJugador = { MatchHub.tocarJugador(it) },
                onOk = { MatchHub.pulsarOk() },
                onCancelar = { MatchHub.pulsarCancelar() },
                onAbrirZona = { j, z -> MatchHub.abrirZona(j, z) },
                onCerrarZona = { MatchHub.cerrarZona() },
                onCerrarZonaDelMotor = { MatchHub.cerrarZonaDelMotor() },
                onVerZonaDelMotor = { MatchHub.verZonaDelMotor(it) },
                onFijarParadas = { mias, rival -> MatchHub.fijarParadas(mias, rival) },
                onAlternarRegistro = { MatchHub.alternarRegistro() },
                onRecordarPila = { llave, que -> MatchHub.recordarDePila(llave, que) },
                onVerRival = { MatchHub.verRival(it) },
            )

            // ---- el premio --------------------------------------------
            is PantallaAscenso.Premio -> AscentRewardScreen(
                premio = premio,
                onCogerCarta = { AscentBridge.cogerCarta(it) {} },
                onCogerTierra = { AscentBridge.cogerTierra(it) {} },
                onSoltarCarta = { AscentBridge.soltarCarta(it) {} },
                onSoltarTierra = { i, copias -> AscentBridge.soltarTierra(i, copias) {} },
                onCogerReliquia = { AscentBridge.cogerReliquia(it) { contarReliquias() } },
                onCogerTodasLasReliquias = { AscentBridge.cogerTodasLasReliquias { contarReliquias() } },
                onDejarReliquias = { AscentBridge.dejarReliquias { contarReliquias() } },
                onSeguir = { premio = null; refrescarMapa() },
                consulta = botonesDeConsulta,
            )

            // ---- el descanso ------------------------------------------
            is PantallaAscenso.Descanso -> AscentRestScreen(
                vida = run?.vida ?: 0,
                vidaMaxima = run?.vidaMaxima ?: 0,
                cura = curaDescanso,
                aTope = aTope,
                cuantasQuita = cuantasQuita,
                mazo = mazo,
                onCurar = { AscentBridge.descansar {} },
                onQuitar = { indice ->
                    AscentBridge.quitarDelMazo(indice) { _, _ ->
                        AscentBridge.mazoParaQuitar { cartas, _ -> mazo = cartas }
                    }
                },
                onSeguir = {
                    val (f, c) = nodoActual
                    AscentBridge.marcarSuperado(f, c) { refrescarMapa() }
                },
                consulta = botonesDeConsulta,
            )

            // ---- la tienda --------------------------------------------
            is PantallaAscenso.Tienda -> AscentShopScreen(
                articulos = articulos,
                creditos = creditosTienda,
                mazo = mazo,
                onComprar = { indice ->
                    AscentBridge.comprarEnTienda(indice) { ok, lista, creditos ->
                        if (!ok) onAviso(tr("No se ha podido comprar."))
                        articulos = lista
                        creditosTienda = creditos
                        contarReliquias()
                    }
                },
                onQuitarPagando = { articulo, carta ->
                    AscentBridge.quitarPagando(articulo, carta) { ok, lista, creditos ->
                        if (!ok) onAviso(tr("No se ha podido quitar esa carta."))
                        articulos = lista
                        creditosTienda = creditos
                        AscentBridge.mazoParaQuitar { cartas, _ -> mazo = cartas }
                    }
                },
                paraDuplicar = paraDuplicar,
                onAbrirDuplicar = {
                    paraDuplicar = emptyList()
                    AscentBridge.mazoParaDuplicar { paraDuplicar = it }
                },
                onDuplicar = { articulo, carta ->
                    AscentBridge.duplicarPagando(articulo, carta) { _, lista, creditos ->
                        articulos = lista
                        creditosTienda = creditos
                        // Si luego se quita una, que la copia nueva ya este.
                        AscentBridge.mazoParaQuitar { cartas, _ -> mazo = cartas }
                    }
                },
                onSeguir = { refrescarMapa() },
                consulta = botonesDeConsulta,
                paraVender = paraVender,
                onVender = { id ->
                    AscentBridge.venderReliquia(id) { cobrado, quedan, creditos ->
                        if (cobrado <= 0) onAviso(tr("No se ha podido vender."))
                        paraVender = quedan
                        creditosTienda = creditos
                        contarReliquias()
                        // Lo que ya puedes pagar cambia con los creditos nuevos.
                        AscentBridge.refrescarTienda { lista, c ->
                            articulos = lista
                            creditosTienda = c
                        }
                    }
                },
            )

            // ---- un evento --------------------------------------------
            is PantallaAscenso.Evento -> AscentEventScreen(
                evento = evento,
                resultado = resultadoEvento,
                cartas = cartasDeEvento,
                mazo = mazo,
                onElegir = { indice ->
                    AscentBridge.elegirEnEvento(indice) { r ->
                        resultadoEvento = r
                        contarReliquias()
                        when (r?.despues) {
                            "PICK_CARD" -> AscentBridge.cartasDeEvento { cartasDeEvento = it }
                            "REMOVE_CARD", "REMOVE_CARD_FREE" ->
                                AscentBridge.mazoParaQuitar { cartas, _ -> mazo = cartas }
                            "DUPLICATE_FOR_LIFE", "DUPLICATE_FOR_CREDITS" -> {
                                paraDuplicar = emptyList()
                                AscentBridge.mazoParaDuplicar { paraDuplicar = it }
                            }
                            // La unica opcion que se juega en la mesa (decision 908).
                            "FIGHT_HORDE" -> {
                                val (f, c) = nodoActual
                                pantalla = PantallaAscenso.Mesa
                                AscentBridge.jugarHorda(
                                    f, c,
                                    onFallo = { otraVez, porque ->
                                        MatchHub.abandonar()
                                        resultadoEvento = null
                                        evento = otraVez
                                        pantalla = PantallaAscenso.Evento
                                        onAviso(tr("El combate no arranc\u00f3.") + " " + porque)
                                    },
                                    onFin = { fin ->
                                        MatchHub.abandonar()
                                        resultadoEvento = fin
                                        contarReliquias()
                                        pantalla = PantallaAscenso.Evento
                                    },
                                )
                            }
                            null -> onAviso(tr("Esa opci\u00f3n ya no está disponible."))
                            else -> Unit
                        }
                    }
                },
                onCogerCarta = { indice ->
                    // El MISMO metodo que el premio de un combate: las cartas
                    // que ofrece un evento salen del mismo pozo y se meten en
                    // el mazo por el mismo sitio (`AscentRewards.take`).
                    AscentBridge.cogerCarta(indice) {
                        resultadoEvento = resultadoEvento?.copy(despues = "NONE")
                    }
                },
                onQuitarCarta = { indice ->
                    AscentBridge.quitarDelMazo(indice) { _, _ ->
                        resultadoEvento = resultadoEvento?.copy(despues = "NONE")
                    }
                },
                paraDuplicar = paraDuplicar,
                onDuplicarCarta = { indice ->
                    AscentBridge.duplicarEnEvento(indice) { ok, vida, tope, creditos ->
                        if (ok) {
                            resultadoEvento = resultadoEvento?.copy(
                                despues = "NONE", vida = vida, vidaMaxima = tope, creditos = creditos)
                        }
                    }
                },
                onVolverAOpciones = { resultadoEvento = null },
                onSeguir = { refrescarMapa() },
                consulta = botonesDeConsulta,
            )

            // ---- el mazo ----------------------------------------------
            is PantallaAscenso.Mazo -> AscentDeckScreen(
                cartas = mazo,
                comandante = run?.comandante,
                companero = run?.companero,
                onVolver = { pantalla = deVueltaA },
                // Desde aqui si se cambia el arte (decision 250); por encima de
                // un nodo (la consulta de abajo) no.
                onCambiado = { nuevas, brief ->
                    mazo = nuevas
                    if (brief != null) run = brief
                },
            )

            // ---- el final ---------------------------------------------
            is PantallaAscenso.Fin -> {
                val r = resumen
                if (r == null) {
                    LaunchedEffect(Unit) { onSalir() }
                } else {
                    AscentOverScreen(
                        resumen = r,
                        // A la pantalla de montar, NO a empezar una run: de una
                        // run no se vuelve atras (principio 6).  Desde el
                        // resumen de la victoria, salir cierra ademas la run
                        // que se habia dejado viva por si se seguia.
                        onOtraVez = {
                            if (r.ofreceInfinito) {
                                AscentBridge.cerrarGanada { resumen = null; run = null; irAMontar() }
                            } else {
                                resumen = null; run = null; irAMontar()
                            }
                        },
                        onMenu = {
                            if (r.ofreceInfinito) AscentBridge.cerrarGanada { onSalir() } else onSalir()
                        },
                        onInfinito = if (!r.ofreceInfinito) null else {
                            {
                                AscentBridge.seguirInfinito { ok ->
                                    if (ok) {
                                        resumen = null
                                        refrescarMapa()
                                    }
                                }
                            }
                        },
                    )
                }
            }
        }

        // ---- la consulta, ENCIMA del nodo (decision 181) --------------
        when (consulta) {
            "mazo" -> AscentDeckScreen(
                cartas = consultaMazo,
                comandante = run?.comandante,
                companero = run?.companero,
                onVolver = { consulta = null },
            )
            "reliquias" -> AscentRelicsLook(consultaReliquias) { consulta = null }
            "mapa" -> AscentMapScreen(
                run = consultaRun ?: run,
                mapa = consultaMapa,
                onEntrar = { _, _ -> },
                onMazo = {},
                onAbandonar = {},
                onVolver = { consulta = null },
                soloMirar = true,
            )
        }
    }
}

/**
 * A donde lleva tocar un nodo.
 *
 * Un `when` sobre el tipo y nada mas - pero el tipo hay que preguntarselo al
 * motor, que es quien tiene el mapa.
 */
private fun entrarEnNodo(
    fila: Int,
    columna: Int,
    onCombate: () -> Unit,
    onJugar: (Int, Int) -> Unit,
    onDescanso: () -> Unit,
    onTienda: () -> Unit,
    onEvento: () -> Unit,
    onTesoro: () -> Unit,
    onFallo: () -> Unit,
) {
    AscentBridge.tipoDe(fila, columna) { tipo ->
        when (tipo) {
            "COMBAT", "ELITE", "BOSS", "MELEE" -> { onCombate(); onJugar(fila, columna) }
            "REST" -> onDescanso()
            // La tienda y el evento se marcan resueltos AL ENTRAR: no hay
            // partida que rebobinar, y lo que evita es rerodar el escaparate o
            // el evento saliendo del juego y volviendo.
            "SHOP" -> AscentBridge.marcarSuperado(fila, columna) { onTienda() }
            "EVENT" -> AscentBridge.marcarSuperado(fila, columna) { onEvento() }
            "TREASURE" -> AscentBridge.marcarSuperado(fila, columna) { onTesoro() }
            else -> onFallo()
        }
    }
}

private sealed interface PantallaAscenso {
    data object Entrando : PantallaAscenso
    data object Continuar : PantallaAscenso
    data object Montar : PantallaAscenso
    data object Draft : PantallaAscenso
    data object DraftMazo : PantallaAscenso
    data object Mapa : PantallaAscenso
    data object Mesa : PantallaAscenso
    data object Premio : PantallaAscenso
    data object Descanso : PantallaAscenso
    data object Tienda : PantallaAscenso
    data object Evento : PantallaAscenso
    data object Mazo : PantallaAscenso
    data object Fin : PantallaAscenso
}
