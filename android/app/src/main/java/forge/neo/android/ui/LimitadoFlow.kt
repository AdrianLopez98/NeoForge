package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import forge.neo.android.engine.LimitedBridge
import forge.neo.android.engine.MatchHub
import forge.neo.android.engine.SerieBridge
import forge.neo.draft.DraftRun

/**
 * LA NAVEGACION DEL LIMITADO (sellado, y manyana draft).
 *
 * El bucle es mucho mas corto que el de una campana, y a proposito:
 *
 * ```
 *   lista --abres sobres--> evento --juegas ronda--> mesa --> se anota --> evento
 *                                        |
 *                                        +-- contra los siete --> se acaba
 *                                            (en modo Arena: dos derrotas)
 * ```
 *
 * Dos cosas que NO estan aqui y estan bien donde estan:
 *
 * - **Montar el mazo** es el editor de siempre ([DeckEditorScreen]).  El motor
 *   deja el pool en el banquillo y el mazo vacio (salvo en Jumpstart), y el
 *   editor solo anyade "Montar solo" para limitado: por lo demas es un mazo mas.
 * - **Con quien juegas cada ronda** lo decide `DraftRun.nextOpponent()`, que va
 *   sacando los siete pools que se abrieron a la vez que el tuyo.  Elegirlo
 *   aqui seria inventar el emparejamiento del torneo.
 *
 * ⚠️ **El resultado se apunta al cerrarse el match, no al ganar.**  Abandonar
 * concede ([MatchHub.abandonar]), asi que salirse de una ronda que va mal llega
 * como derrota sin un solo caso especial - que es justo la regla que la
 * Aventura tuvo que aprender por las malas.
 */
@Composable
fun LimitadoFlow(
    tipo: DraftRun.Kind,
    onSalir: () -> Unit,
    onAviso: (String) -> Unit,
) {
    val volviendo = vuelveASuPartida("limitado")
    var pantalla by recuerdaViva("limitado.pantalla") { mutableStateOf<PantallaLimitado>(PantallaLimitado.Cargando) }
    var eventos by recuerdaViva("limitado.eventos") { mutableStateOf<List<LimitedBridge.Evento>>(emptyList()) }
    var abierto by recuerdaViva("limitado.abierto") { mutableStateOf<LimitedBridge.Evento?>(null) }
    var enMazo by recuerdaViva("limitado.enMazo") { mutableStateOf<List<CardBrief>>(emptyList()) }
    var enPool by recuerdaViva("limitado.enPool") { mutableStateOf<List<CardBrief>>(emptyList()) }
    var expansiones by recuerdaViva("limitado.expansiones") { mutableStateOf<List<LimitedBridge.Expansion>>(emptyList()) }
    var sugerido by recuerdaViva("limitado.sugerido") { mutableStateOf("") }
    var creando by recuerdaViva("limitado.creando") { mutableStateOf(false) }

    // Los del draft.  El sobre es un retrato: el `CardPool` vivo del motor
    // cambia de objeto en cada pick y guardarlo seria guardar un sobre que ya
    // no existe.
    var cubos by recuerdaViva("limitado.cubos") { mutableStateOf<List<LimitedBridge.Cubo>>(emptyList()) }
    // Los bloques de Forge (decision 179), para draft y sellado.
    var bloques by recuerdaViva("limitado.bloques") { mutableStateOf<List<LimitedBridge.Bloque>>(emptyList()) }
    // Los Jumpstart (decision 202), solo para el sellado.
    var jumpstarts by recuerdaViva("limitado.jumpstarts") { mutableStateOf<List<LimitedBridge.Jumpstart>>(emptyList()) }
    var sobre by recuerdaViva("limitado.sobre") { mutableStateOf<LimitedBridge.Sobre?>(null) }
    // La clasificacion de una temporada (decision 771) y de que evento se abrio.
    var clasificacion by recuerdaViva("limitado.clasificacion") { mutableStateOf<LimitedBridge.Clasificacion?>(null) }
    var eventoDeTemporada by recuerdaViva("limitado.eventoDeTemporada") { mutableStateOf<String?>(null) }

    // El reto del dia y la imagen para compartir (decision 918).
    var enElReto by recuerdaViva("limitado.enElReto") { mutableStateOf(false) }
    var foto by recuerdaViva("limitado.foto") { mutableStateOf<LimitedBridge.Foto?>(null) }

    // La serie expansion a expansion (decision 907): vive con los sellados.
    var series by recuerdaViva("limitado.series") { mutableStateOf<List<SerieBridge.Serie>>(emptyList()) }
    var serieAbierta by recuerdaViva("limitado.serieAbierta") { mutableStateOf<String?>(null) }

    val titulo = if (tipo == DraftRun.Kind.SEALED) tr("Sellado") else tr("Draft")

    fun irALaLista() {
        pantalla = PantallaLimitado.Cargando
        sobre = null
        LimitedBridge.eventos(tipo) {
            eventos = it
            if (tipo == DraftRun.Kind.SEALED) {
                SerieBridge.todas { s ->
                    series = s
                    pantalla = PantallaLimitado.Lista
                }
            } else {
                pantalla = PantallaLimitado.Lista
            }
        }
    }

    /**
     * Abre un evento con su mazo y su pool.
     *
     * Las cartas se piden SIEMPRE, tambien al volver de una ronda: montar el
     * mazo desde el editor cambia el contenido por detras, y una pantalla que
     * ensenya el pool de hace diez minutos es peor que una que no lo ensenya.
     */
    fun abrir(e: LimitedBridge.Evento) {
        abierto = e
        LimitedBridge.pool(e.nombre, tipo) { mazo, pool ->
            enMazo = mazo
            enPool = pool
            pantalla = PantallaLimitado.Evento
        }
    }

    /** Vuelve a leer del motor el evento abierto.  Tras jugar, tras editar. */
    fun refrescar() {
        val e = abierto
        if (e == null) {
            irALaLista()
            return
        }
        LimitedBridge.evento(e.nombre, tipo) { fresco ->
            if (fresco == null) irALaLista() else abrir(fresco)
        }
    }

    /** La clasificacion de la temporada del evento [nombre] (decision 771). */
    fun verClasificacion(nombre: String) {
        LimitedBridge.clasificacion(nombre) { c ->
            if (c == null) {
                refrescar()
            } else {
                eventoDeTemporada = nombre
                clasificacion = c
                pantalla = PantallaLimitado.Temporada
            }
        }
    }

    /** Los sobres del siguiente draft de la temporada: mismos sobres, mismos rivales. */
    fun siguienteDeTemporada(nombre: String) {
        pantalla = PantallaLimitado.Cargando
        LimitedBridge.siguienteDeTemporada(nombre) { primero, fallo ->
            if (primero == null) {
                onAviso(fallo ?: forge.neo.NeoText.get("season.cantOpen"))
                verClasificacion(nombre)
            } else {
                sobre = primero
                pantalla = PantallaLimitado.Picks
            }
        }
    }

    /** La pantalla de elegir que se abre, con las listas pedidas. */
    fun nuevo() {
        pantalla = PantallaLimitado.Cargando
        // Las expansiones valen para los dos: la pregunta es la
        // misma - de que set son los sobres - y lo unico que cambia
        // es cuantos se abren y si se pasan.
        LimitedBridge.expansiones { lista ->
            expansiones = lista
            LimitedBridge.bloques { b -> bloques = b }
            if (tipo == DraftRun.Kind.SEALED) {
                LimitedBridge.jumpstarts { j -> jumpstarts = j }
                // Tambien en el sellado (decision 503), y detras.
                LimitedBridge.cubos { c -> cubos = c }
                LimitedBridge.nombreSugerido { n ->
                    sugerido = n
                    pantalla = PantallaLimitado.Nuevo
                }
            } else {
                LimitedBridge.nombreSugeridoDeDraft { n ->
                    sugerido = n
                    pantalla = PantallaLimitado.Nuevo
                }
                // El reto del dia, antes que los cubos: si no, esperaba a los
                // once segundos de abajo (medido el 28-12-2026).
                LimitedBridge.retoDelDia()
                // Los cubos llegan DETRAS y no delante: leer los 94
                // ficheros de `res/draft` son once segundos medidos
                // en el emulador, y nadie tiene que esperarlos para
                // elegir una expansion - que es lo que hace el 99%
                // de las veces.  La pestanya aparece cuando llegan.
                LimitedBridge.cubos { c -> cubos = c }
            }
        }
    }

    LaunchedEffect(tipo) { if (!volviendo) irALaLista() }

    BackHandler(enabled = Zoom.carta == null) {
        when (pantalla) {
            is PantallaLimitado.Lista, is PantallaLimitado.Cargando -> onSalir()
            is PantallaLimitado.Nuevo -> if (!creando) irALaLista()
            is PantallaLimitado.Evento -> irALaLista()
            is PantallaLimitado.Editor -> Unit
            // Del draft no se sale hacia atras: hay cartas cogidas que NO
            // estan guardadas en ningun sitio.  Se sale por "Abandonar", que
            // dice lo que se pierde.
            is PantallaLimitado.Picks -> Unit
            // De la mesa no se sale de un manotazo: hay una ronda en curso y
            // salirse cuenta como derrota.  Se sale por el boton de la mesa.
            is PantallaLimitado.Mesa -> Unit
            // La clasificacion lleva su propio BackHandler.
            is PantallaLimitado.Temporada -> Unit
            // La serie lleva el suyo.
            is PantallaLimitado.Serie -> Unit
        }
    }

    Box(Modifier.fillMaxSize()) {
        when (pantalla) {

            is PantallaLimitado.Cargando -> Box(
                Modifier.fillMaxSize().background(Neo.Mesa),
                contentAlignment = Alignment.Center,
            ) {
                Text(tr("Leyendo tus eventos..."), color = Neo.TextoSuave)
            }

            is PantallaLimitado.Lista -> LimitadoListaScreen(
                titulo = titulo,
                esDraft = tipo == DraftRun.Kind.DRAFT,
                eventos = eventos,
                cargando = false,
                onNuevo = {
                    enElReto = false
                    nuevo()
                },
                onRetoDiario = {
                    enElReto = true
                    nuevo()
                },
                onAbrir = { abrir(it) },
                series = series,
                onAbrirSerie = { serieAbierta = it.id; pantalla = PantallaLimitado.Serie },
                onBorrar = { e -> LimitedBridge.borrar(e.nombre, tipo) { irALaLista() } },
                onRenombrar = { e, etiqueta ->
                    LimitedBridge.renombrar(e.nombre, tipo, etiqueta) { irALaLista() }
                },
                onVolver = onSalir,
            )

            is PantallaLimitado.Nuevo -> if (tipo == DraftRun.Kind.DRAFT) DraftNuevoScreen(
                expansiones = expansiones,
                cubos = cubos,
                empezando = creando,
                bloques = bloques,
                onRecargarCubos = { LimitedBridge.cubos { c -> cubos = c } },
                onEmpezar = { codigo, cubo, mezcla, bloque, opciones, temporada, commander ->
                    creando = true
                    LimitedBridge.empezarDraft(codigo, cubo, mezcla, bloque, opciones, temporada, commander) { primero, fallo ->
                        creando = false
                        if (primero == null) {
                            onAviso(tr("El draft no se pudo empezar.") + " " + (fallo ?: ""))
                            irALaLista()
                        } else {
                            sobre = primero
                            pantalla = PantallaLimitado.Picks
                        }
                    }
                },
                alReto = enElReto,
                onEmpezarReto = { dia, onFallo ->
                    creando = true
                    LimitedBridge.empezarDelDia(dia) { primero, fallo ->
                        creando = false
                        if (primero == null) {
                            onFallo(fallo ?: "")
                        } else {
                            sobre = primero
                            pantalla = PantallaLimitado.Picks
                        }
                    }
                },
                onAbrirReto = { nombre ->
                    LimitedBridge.evento(nombre, tipo) { e -> if (e == null) irALaLista() else abrir(e) }
                },
                onEmpezarConCodigo = { onFallo ->
                    creando = true
                    LimitedBridge.empezarConCodigo { primero, fallo ->
                        creando = false
                        if (primero == null) {
                            onFallo(fallo ?: "")
                        } else {
                            sobre = primero
                            pantalla = PantallaLimitado.Picks
                        }
                    }
                },
                onVolver = { irALaLista() },
            ) else SelladoNuevoScreen(
                expansiones = expansiones,
                nombreSugerido = sugerido,
                creando = creando,
                bloques = bloques,
                jumpstarts = jumpstarts,
                cubos = cubos,
                onRecargarCubos = { LimitedBridge.cubos { c -> cubos = c } },
                onCrearCubo = { nombre, cubo, sobres, commander ->
                    creando = true
                    LimitedBridge.crearSelladoDeCubo(nombre, cubo, sobres, commander) { creado, fallo ->
                        creando = false
                        if (creado == null) {
                            onAviso(tr("No se han podido abrir los sobres.") + " " + (fallo ?: ""))
                            irALaLista()
                        } else {
                            LimitedBridge.evento(creado, tipo) { e ->
                                if (e == null) irALaLista() else abrir(e)
                            }
                        }
                    }
                },
                onCrearJumpstart = { nombre, codigo, tema1, tema2 ->
                    creando = true
                    LimitedBridge.crearJumpstart(nombre, codigo, tema1, tema2) { creado, fallo ->
                        creando = false
                        if (creado == null) {
                            onAviso(tr("No se han podido abrir los sobres.") + " " + (fallo ?: ""))
                            irALaLista()
                        } else {
                            LimitedBridge.evento(creado, tipo) { e ->
                                if (e == null) irALaLista() else abrir(e)
                            }
                        }
                    }
                },
                onCrear = { nombre, codigo, sobres, mezcla, bloque, commander ->
                    creando = true
                    LimitedBridge.crearSellado(nombre, codigo, sobres, mezcla, bloque, commander) { creado, fallo ->
                        creando = false
                        if (creado == null) {
                            onAviso(tr("No se han podido abrir los sobres.") + " " + (fallo ?: ""))
                            irALaLista()
                        } else {
                            LimitedBridge.evento(creado, tipo) { e ->
                                if (e == null) irALaLista() else abrir(e)
                            }
                        }
                    }
                },
                onSerie = { serieAbierta = null; pantalla = PantallaLimitado.Serie },
                onVolver = { irALaLista() },
            )

            is PantallaLimitado.Serie -> SerieFlow(serieAbierta, onSalir = { irALaLista() }, onAviso = onAviso)

            is PantallaLimitado.Evento -> {
                val e = abierto
                if (e == null) {
                    LaunchedEffect(Unit) { irALaLista() }
                } else {
                    LimitadoEventoScreen(
                        evento = e,
                        enMazo = enMazo,
                        enPool = enPool,
                        onJugar = {
                            pantalla = PantallaLimitado.Mesa
                            LimitedBridge.jugarRonda(
                                e.nombre, tipo,
                                onFin = { gane ->
                                    // La mesa se limpia SIEMPRE al terminar:
                                    // quedarse mirando una partida acabada sin
                                    // salida es peor que cualquier pantalla.
                                    MatchHub.abandonar()
                                    LimitedBridge.anotarRonda(gane) { fresco, desenlace ->
                                        // Sin retrato el evento ya no existe:
                                        // el motor lo borra al eliminarte
                                        // (`DraftRun.record`).  Se dice, que si
                                        // no la pantalla vuelve a la lista y
                                        // parece que la ronda no conto.
                                        if (desenlace != null) onAviso(desenlace)
                                        if (fresco == null) {
                                            abierto = null
                                            irALaLista()
                                        } else {
                                            abierto = fresco
                                            refrescar()
                                        }
                                    }
                                },
                            ) { fallo ->
                                if (fallo != null) {
                                    onAviso(tr("La ronda no arranc\u00f3.") + " " + fallo)
                                    refrescar()
                                }
                            }
                        },
                        onEditarMazo = { pantalla = PantallaLimitado.Editor },
                        onVolver = { irALaLista() },
                        onACuatro = { on ->
                            LimitedBridge.ponerACuatro(e.nombre, tipo, on) { fresco ->
                                if (fresco != null) abierto = fresco
                            }
                        },
                        onMejorDe3 = { on ->
                            LimitedBridge.ponerMejorDe3(e.nombre, tipo, on) { fresco ->
                                if (fresco != null) abierto = fresco
                            }
                        },
                        onSiguienteDeTemporada = { siguienteDeTemporada(e.nombre) },
                        onClasificacion = { verClasificacion(e.nombre) },
                        onCompartir = { LimitedBridge.foto(e.nombre, tipo) { foto = it } },
                    )
                }
            }

            // ---- pasar sobres ----------------------------------------
            is PantallaLimitado.Picks -> {
                val s = sobre
                if (s == null) {
                    LaunchedEffect(Unit) { irALaLista() }
                } else {
                    DraftPickScreen(
                        sobre = s,
                        guardando = creando,
                        onCambiarDeLado = { pick, listo -> LimitedBridge.cambiarDeLado(pick, listo) },
                        onElegir = { indice ->
                            LimitedBridge.elegirDelSobre(indice) { siguiente ->
                                if (siguiente == null) {
                                    onAviso(tr("El draft se ha perdido."))
                                    irALaLista()
                                } else if (siguiente.terminado) {
                                    // Se acabaron los tres sobres: AQUI es
                                    // donde el draft existe por primera vez en
                                    // disco.  Guardar y entrar en el evento es
                                    // un solo paso a proposito - una pantalla
                                    // de "enhorabuena" entre medias solo estaria
                                    // pidiendo otro toque.
                                    sobre = siguiente
                                    creando = true
                                    LimitedBridge.guardarDraft(sugerido) { creado, fallo ->
                                        creando = false
                                        if (creado == null) {
                                            onAviso(tr("El draft no se ha podido guardar.") + " " + (fallo ?: ""))
                                            irALaLista()
                                        } else {
                                            // El sobre NO se suelta aqui.  La
                                            // pantalla de picks lo pinta, y
                                            // vaciarlo antes de que llegue el
                                            // evento la manda sola a la lista
                                            // (su `LaunchedEffect` de rescate),
                                            // que es justo lo que hacia que un
                                            // draft recien terminado no se
                                            // abriera.  Lo suelta `irALaLista`.
                                            LimitedBridge.evento(creado, tipo) { e ->
                                                if (e == null) irALaLista() else abrir(e)
                                            }
                                        }
                                    }
                                } else {
                                    sobre = siguiente
                                }
                            }
                        },
                        onAbandonar = {
                            LimitedBridge.abandonarDraft {
                                sobre = null
                                irALaLista()
                            }
                        },
                    )
                }
            }

            // ---- montar el mazo con TU pool ---------------------------
            is PantallaLimitado.Editor -> {
                val e = abierto
                if (e == null) {
                    LaunchedEffect(Unit) { irALaLista() }
                } else {
                    DeckEditorScreen(
                        abrir = { onListo -> LimitedBridge.abrirEditor(e.nombre, tipo, onListo) },
                        clave = e.nombre,
                        onVolver = { refrescar() },
                        onGuardado = { refrescar() },
                        // Un mazo de limitado NO se borra: borrarlo dejaria el
                        // evento vivo y sin con que jugar, que es un callejon
                        // sin salida.  El evento entero se tira desde la lista.
                        onBorrado = { refrescar() },
                        sePuedeBorrar = false,
                    )
                }
            }

            // ---- la clasificacion de una temporada (decision 771) ------
            is PantallaLimitado.Temporada -> {
                val c = clasificacion
                val desde = eventoDeTemporada
                if (c == null || desde == null) {
                    LaunchedEffect(Unit) { irALaLista() }
                } else {
                    TemporadaScreen(
                        datos = c,
                        onVolver = { refrescar() },
                        onSiguiente = { siguienteDeTemporada(desde) },
                        onAbrirActual = { actual ->
                            LimitedBridge.evento(actual, tipo) { e ->
                                if (e == null) irALaLista() else abrir(e)
                            }
                        },
                        onBorrar = {
                            LimitedBridge.borrarTemporada(desde) {
                                clasificacion = null
                                refrescar()
                            }
                        },
                    )
                }
            }

            is PantallaLimitado.Mesa -> TableScreen(
                mesa = MatchHub.mesa,
                arrancando = MatchHub.arrancando,
                onSalir = { MatchHub.abandonar() },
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
        }
        // Encima del evento, que es de quien es la imagen (decision 918).
        foto?.let { f ->
            if (pantalla is PantallaLimitado.Evento) DraftCompartir(f) { foto = null }
        }
    }
}

private sealed interface PantallaLimitado {
    data object Cargando : PantallaLimitado
    data object Lista : PantallaLimitado
    data object Nuevo : PantallaLimitado
    data object Evento : PantallaLimitado
    data object Editor : PantallaLimitado
    data object Picks : PantallaLimitado
    data object Mesa : PantallaLimitado
    data object Temporada : PantallaLimitado
    data object Serie : PantallaLimitado
}
