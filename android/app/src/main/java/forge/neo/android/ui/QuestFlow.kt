package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import forge.neo.android.engine.DeckEditorBridge
import forge.neo.android.engine.MatchHub
import forge.neo.android.engine.QuestBridge
import forge.neo.android.engine.QuestMatch

/**
 * LA NAVEGACION DE LA AVENTURA.
 *
 * Vive aqui y no en `MainActivity` por la misma leccion que el escritorio tiene
 * escrita en su auditoria: alli `NeoApp` llego a 4.896 lineas **porque cada
 * modo nuevo le dejaba dentro sus tres campos y sus ocho metodos**.  Un modo
 * con nueve pantallas y seis fuentes de datos es un modo, no tres campos: se
 * lleva su navegacion entera consigo.
 *
 * El bucle, que es lo que hace esta clase:
 *
 * ```
 *   elegir aventura --> cuartel general --> duelo --> botin --> cuartel
 *                            |
 *                            +--> tienda / bazar / coleccion / mazos
 * ```
 */
@Composable
fun QuestFlow(onSalir: () -> Unit, onAviso: (String) -> Unit) {

    val volviendo = vuelveASuPartida("quest")
    var pantalla by recuerdaViva("quest.pantalla") { mutableStateOf<PantallaQuest>(PantallaQuest.Elegir) }
    var cargando by recuerdaViva("quest.cargando") { mutableStateOf(true) }

    var guardadas by recuerdaViva("quest.guardadas") { mutableStateOf<List<QuestBridge.Guardada>>(emptyList()) }
    var cuartel by recuerdaViva("quest.cuartel") { mutableStateOf<QuestBridge.Cuartel?>(null) }
    var tienda by recuerdaViva("quest.tienda") { mutableStateOf<QuestBridge.Tienda?>(null) }
    var abierto by recuerdaViva("quest.abierto") { mutableStateOf<QuestBridge.Abierto?>(null) }
    // El sobre del dia (decision 353): abierto encima del cuartel.
    var sobreDiario by recuerdaViva("quest.sobreDiario") { mutableStateOf<QuestBridge.Abierto?>(null) }
    var abriendoDiario by recuerdaViva("quest.abriendoDiario") { mutableStateOf(false) }
    var comprando by recuerdaViva("quest.comprando") { mutableStateOf(false) }
    /**
     * La ultima compra de sobres (cuales, indice, cuantos), para "otro sobre".
     * Decision 279; y de colector tambien, decision 305.
     */
    var ultimosSobres by recuerdaViva("quest.ultimosSobres") { mutableStateOf<Triple<QuestBridge.Compra, Int, Int>?>(null) }
    var bazar by recuerdaViva("quest.bazar") { mutableStateOf<QuestBridge.Bazar?>(null) }
    var coleccion by recuerdaViva("quest.coleccion") { mutableStateOf<List<QuestBridge.EnColeccion>>(emptyList()) }
    // Solo pruebas (decision 397): la coleccion abierta con una busqueda puesta.
    var busquedaDePrueba by recuerdaViva("quest.busquedaDePrueba") { mutableStateOf("") }
    var sobranCopias by recuerdaViva("quest.sobranCopias") { mutableIntStateOf(0) }
    var sobranCreditos by recuerdaViva("quest.sobranCreditos") { mutableIntStateOf(0) }
    var botin by recuerdaViva("quest.botin") { mutableStateOf<QuestMatch.Botin?>(null) }
    // El Coliseo (decision 349): lo que ensenya su pantalla antes de pagar.
    var coliseo by recuerdaViva("quest.coliseo") { mutableStateOf<forge.neo.android.engine.ColosseumMatch.Datos?>(null) }
    // El torneo de la Quest (decision 476).
    var copa by recuerdaViva("quest.copa") { mutableStateOf<forge.neo.android.engine.QuestCupMatch.Datos?>(null) }
    var botinVuelveACopa by recuerdaViva("quest.botinVuelveACopa") { mutableStateOf(false) }
    // Desbloquear expansiones (decision 481).
    var ofertas by recuerdaViva("quest.ofertas") { mutableStateOf<List<forge.neo.android.engine.QuestUnlockBridge.Oferta>?>(null) }
    var creditosOfertas by recuerdaViva("quest.creditosOfertas") { mutableStateOf(0L) }
    // Los torneos de draft (decision 351).
    var torneo by recuerdaViva("quest.torneo") { mutableStateOf<forge.neo.android.engine.QuestDraftsBridge.Torneo?>(null) }
    var sobreTorneo by recuerdaViva("quest.sobreTorneo") { mutableStateOf<forge.neo.android.engine.LimitedBridge.Sobre?>(null) }
    var premioTorneo by recuerdaViva("quest.premioTorneo") { mutableStateOf<forge.neo.android.engine.QuestDraftsBridge.Premio?>(null) }
    var ocupadoTorneo by recuerdaViva("quest.ocupadoTorneo") { mutableStateOf(false) }
    fun recargarTorneo() {
        forge.neo.android.engine.QuestDraftsBridge.cargar { torneo = it }
    }

    // Los de montar una aventura nueva.
    var commanderNueva by recuerdaViva("quest.commanderNueva") { mutableStateOf(false) }
    var mazosDeSalida by recuerdaViva("quest.mazosDeSalida") { mutableStateOf<List<QuestBridge.MazoBrief>>(emptyList()) }
    var mundos by recuerdaViva("quest.mundos") { mutableStateOf<List<QuestBridge.MundoBrief>>(emptyList()) }
    // Empezar por comandante: la rejilla es la de Ascenso, y su pozo tambien.
    var comandantesNueva by recuerdaViva("quest.comandantesNueva") { mutableStateOf<List<Pair<Int, CardBrief>>>(emptyList()) }
    var busquedaComandanteNueva by recuerdaViva("quest.busquedaComandanteNueva") { mutableStateOf("") }
    // Con que expansiones (decision 209): la lista para elegir, lo que deja el
    // pozo puesto y su especificacion (hay que volver a mirarla al cambiar de
    // reglas: en Commander hacen falta comandantes).
    var expansionesNueva by recuerdaViva("quest.expansionesNueva") {
        mutableStateOf<List<forge.neo.android.engine.AscentBridge.Expansion>>(emptyList())
    }
    var infoPozoNueva by recuerdaViva("quest.infoPozoNueva") { mutableStateOf<QuestBridge.InfoPozo?>(null) }
    var specPozoNueva by recuerdaViva("quest.specPozoNueva") { mutableStateOf("") }
    // Los comandantes, del pozo de la Quest: se buscan cuando el puente ya lo
    // tiene puesto (ponerPozo corre en el hilo del motor).
    // Por paginas, como en Ascenso (decision 261).
    var desdeComandantesNueva by recuerdaViva("quest.desdeComandantesNueva") { mutableIntStateOf(0) }
    var hayMasComandantesNueva by recuerdaViva("quest.hayMasComandantesNueva") { mutableStateOf(false) }
    var pidiendoComandantesNueva by recuerdaViva("quest.pidiendoComandantesNueva") { mutableStateOf(false) }
    var vueltaComandantesNueva by recuerdaViva("quest.vueltaComandantesNueva") { mutableIntStateOf(0) }
    // Los favoritos, los MISMOS que en Ascenso (decision 469).
    var favoritosNueva by recuerdaViva("quest.favoritosNueva") { mutableStateOf<Set<String>>(emptySet()) }
    var soloFavoritosNueva by recuerdaViva("quest.soloFavoritosNueva") { mutableStateOf(false) }
    var cuantosFavoritosNueva by recuerdaViva("quest.cuantosFavoritosNueva") { mutableIntStateOf(0) }
    // Los filtros de color, los de Ascenso (decision 670).
    var identidadNueva by recuerdaViva("quest.identidadNueva") { mutableIntStateOf(-1) }
    var minColoresNueva by recuerdaViva("quest.minColoresNueva") { mutableIntStateOf(0) }
    var maxColoresNueva by recuerdaViva("quest.maxColoresNueva") { mutableIntStateOf(5) }
    fun buscarComandantesNueva(texto: String) {
        val vuelta = ++vueltaComandantesNueva
        forge.neo.android.engine.AscentBridge.buscarComandantes(
            texto, otroPozo = QuestBridge.pozo, soloFavoritos = soloFavoritosNueva,
            identidad = identidadNueva, minColores = minColoresNueva, maxColores = maxColoresNueva,
        ) { pagina, mas ->
            if (vuelta == vueltaComandantesNueva) {
                comandantesNueva = pagina
                desdeComandantesNueva = pagina.size
                hayMasComandantesNueva = mas
                pidiendoComandantesNueva = false
                favoritosNueva = forge.neo.android.engine.AscentBridge.favoritos
            }
        }
        forge.neo.android.engine.AscentBridge.cuantosFavoritos(QuestBridge.pozo) { cuantosFavoritosNueva = it }
    }
    val fuenteComandantesNueva = FuenteDeComandantes(
        hayMas = hayMasComandantesNueva,
        onMas = {
            if (!pidiendoComandantesNueva && hayMasComandantesNueva) {
                pidiendoComandantesNueva = true
                val vuelta = vueltaComandantesNueva
                forge.neo.android.engine.AscentBridge.buscarComandantes(
                    busquedaComandanteNueva, otroPozo = QuestBridge.pozo, soloFavoritos = soloFavoritosNueva,
                    identidad = identidadNueva, minColores = minColoresNueva, maxColores = maxColoresNueva,
                    desde = desdeComandantesNueva,
                ) { pagina, mas ->
                    if (vuelta == vueltaComandantesNueva) {
                        val ya = comandantesNueva.mapTo(HashSet()) { it.first }
                        comandantesNueva = comandantesNueva + pagina.filter { it.first !in ya }
                        desdeComandantesNueva += pagina.size
                        hayMasComandantesNueva = mas
                        pidiendoComandantesNueva = false
                    }
                }
            }
        },
        // De TODOS (decision 261): se quita la busqueda y sale el primero.
        alAzar = { listo ->
            forge.neo.android.engine.AscentBridge.comandanteAlAzar(otroPozo = QuestBridge.pozo) { par ->
                if (par != null) {
                    busquedaComandanteNueva = ""
                    val vuelta = ++vueltaComandantesNueva
                    forge.neo.android.engine.AscentBridge.buscarComandantes(
                        "", otroPozo = QuestBridge.pozo,
                        identidad = identidadNueva, minColores = minColoresNueva, maxColores = maxColoresNueva,
                    ) { pagina, mas ->
                        if (vuelta == vueltaComandantesNueva) {
                            comandantesNueva = listOf(par) + pagina.filter { it.first != par.first }
                            desdeComandantesNueva = pagina.size
                            hayMasComandantesNueva = mas
                            pidiendoComandantesNueva = false
                            listo(par.first)
                        }
                    }
                }
            }
        },
    )
    fun ponerPozoNueva(spec: String) {
        specPozoNueva = spec
        QuestBridge.ponerPozo(spec, commanderNueva) { info ->
            infoPozoNueva = info
            if (comandantesNueva.isNotEmpty()) buscarComandantesNueva(busquedaComandanteNueva)
        }
    }
    // Mientras se crea la campanya (y en Commander por comandante, se monta el
    // mazo): Empezar no se puede pulsar dos veces, y no se puede salir - si
    // no, al terminar te meteria en el cuartel desde otra pantalla.
    var empezando by recuerdaViva("quest.empezando") { mutableStateOf(false) }

    // Y los del editor: el contexto se construye en el hilo del motor (recorre
    // la coleccion entera), asi que llega hecho y se guarda.
    var contextoDeMazos by recuerdaViva("quest.contextoDeMazos") { mutableStateOf<forge.neo.quest.QuestDeckContext?>(null) }
    var mazoAEditar by recuerdaViva("quest.mazoAEditar") { mutableStateOf<String?>(null) }
    // Si al editor se ha entrado desde "Tus mazos", se vuelve ahi (decision 381).
    var editorDesdeMazos by recuerdaViva("quest.editorDesdeMazos") { mutableStateOf(false) }
    var mazoSeleccionado by recuerdaViva("quest.mazoSeleccionado") { mutableStateOf<String?>(null) }
    var nombreDeMazoNuevo by recuerdaViva("quest.nombreDeMazoNuevo") { mutableStateOf(tr("Mi mazo")) }
    // "Montar uno con lo que tengo" en Commander pregunta el comandante (decision 474).
    var candidatosMontar by recuerdaViva("quest.candidatosMontar") { mutableStateOf<List<CardBrief>?>(null) }

    // Retirar expansiones (decision 930): la ventana, y si es la propuesta de cuando los rivales suben de nivel.
    var rotacion by remember { mutableStateOf<forge.neo.android.engine.RotacionBridge.Vista?>(null) }
    var rotacionAlSubir by remember { mutableStateOf(false) }

    fun recargarCuartel(entrando: Boolean = false) {
        if (entrando) cargando = true
        QuestBridge.cuartel {
            cuartel = it
            cargando = false
            if (it?.rotacion != null && rotacion == null) {
                forge.neo.android.engine.RotacionBridge.deLaQuest(true) { v ->
                    // Solo en el cuartel y sin nada delante: si no, a la proxima.
                    if (v != null && rotacion == null && pantalla is PantallaQuest.Cuartel) {
                        rotacionAlSubir = true
                        rotacion = v
                    }
                }
            }
            if (it == null && pantalla !is PantallaQuest.Elegir) {
                // Sin aventura cargada no hay cuartel que pintar: se vuelve a
                // la lista en vez de dejar una pantalla muerta.
                pantalla = PantallaQuest.Elegir
            }
        }
    }

    /**
     * Lo monta el MOTOR con tu coleccion (una carta por nombre, decision 474),
     * con un nombre libre - antes era "Mi mazo" a pelo y pisaba el anterior -,
     * y lo abre en el constructor para retocarlo, en vez de volver al cuartel.
     */
    fun montarConLoQueTengo(indice: Int?) {
        QuestBridge.nombreLibreDeMazo { libre ->
            QuestBridge.montarMazoAutomatico(libre, indice) { nombre ->
                if (nombre == null) {
                    onAviso(tr("Tu colecci\u00f3n no da todav\u00eda para un mazo legal."))
                    return@montarMazoAutomatico
                }
                onAviso(tr("Montado \u00ab{0}\u00bb con lo que tienes.", nombre))
                recargarCuartel()
                QuestBridge.contextoDeMazos { ctx, _ ->
                    if (ctx == null) {
                        pantalla = PantallaQuest.Cuartel
                    } else {
                        contextoDeMazos = ctx
                        mazoAEditar = nombre
                        mazoSeleccionado = nombre
                        editorDesdeMazos = true
                        pantalla = PantallaQuest.Editor
                    }
                }
            }
        }
    }

    fun recargarGuardadas() {
        cargando = true
        QuestBridge.listarGuardadas { guardadas = it; cargando = false }
    }

    // VENDER, desde la coleccion del cuartel y desde la pestanya "Vender" de
    // la tienda (decision 298): lo mismo en los dos sitios.
    var cargandoVenta by recuerdaViva("quest.cargandoVenta") { mutableStateOf(false) }
    fun recargarVenta() {
        QuestBridge.coleccion { coleccion = it; cargandoVenta = false }
        QuestBridge.previoDeRepetidas { c, cr -> sobranCopias = c; sobranCreditos = cr }
    }
    fun trasVender(quedan: Long) {
        cuartel = cuartel?.copy(creditos = quedan)
        recargarVenta()
        // Lo vendido vuelve al mostrador de sueltas (NeoQuestSell.sellOne) y
        // los creditos suben: la tienda se vuelve a pedir, como tras comprar.
        if (pantalla is PantallaQuest.Tienda) QuestBridge.tienda { tienda = it }
    }
    fun venderCarta(indice: Int, cuantas: Int) {
        QuestBridge.venderCarta(indice, cuantas) { cobrado, quedan ->
            if (cobrado > 0) onAviso(tr("Vendida por {0} créditos.", cobrado))
            trasVender(quedan)
        }
    }
    fun venderLote(plan: Map<Int, Int>) {
        QuestBridge.venderLote(plan) { copias, creditos, quedan ->
            if (copias > 0) onAviso(tr("Vendidas {0} copias por {1} cr\u00e9ditos.", copias, creditos))
            trasVender(quedan)
        }
    }
    fun trasCambiarArte(cobrado: Int, quedan: Long) {
        onAviso(
            if (cobrado >= 0) tr("Arte cambiado por {0} cr\u00e9ditos.", cobrado)
            else tr("No se ha podido cambiar el arte: comprueba los cr\u00e9ditos.")
        )
        trasVender(quedan)
    }
    fun venderRepetidas() {
        QuestBridge.venderRepetidas { copias, creditos, quedan ->
            onAviso(tr("Vendidas {0} repetidas por {1} créditos.", copias, creditos))
            trasVender(quedan)
        }
    }

    /** Abrir la Quest [nombre] y a su cuartel. */
    fun seguirQuest(nombre: String) {
        cargando = true
        QuestBridge.cargar(nombre) { ok ->
            if (ok) {
                pantalla = PantallaQuest.Cuartel
                recargarCuartel(true)
            } else {
                cargando = false
                onAviso(tr("Esa partida de Quest no se ha podido abrir."))
                recargarGuardadas()
            }
        }
    }

    LaunchedEffect(Unit) {
        if (volviendo) return@LaunchedEffect
        // Android cerro la app con esta Quest abierta (decision 843).
        val abierta = RetomarModo.tomar()
        if (abierta != null) seguirQuest(abierta) else recargarGuardadas()
    }
    Apunta({
        when (pantalla) {
            is PantallaQuest.Elegir, is PantallaQuest.Nueva -> null
            else -> cuartel?.nombre
        }
    }) { RetomarModo.dentro = it }
    // Gancho de prueba (decision 294): el botin sin jugar el duelo.
    LaunchedEffect(Unit) {
        if (forge.neo.android.engine.Pruebas.tomarBotinQuest()) {
            botin = QuestMatch.botinDeMuestra()
            pantalla = PantallaQuest.Botin
        }
    }

    // Gancho de prueba (decision 397): al llegar al cuartel, la coleccion con
    // una busqueda ya escrita.
    LaunchedEffect(pantalla) {
        if (pantalla is PantallaQuest.Cuartel) {
            forge.neo.android.engine.Pruebas.tomarColeccionQuest()?.let { q ->
                busquedaDePrueba = q
                pantalla = PantallaQuest.Coleccion
                cargando = true
                QuestBridge.coleccion { coleccion = it; cargando = false }
            }
        }
    }

    // El boton de atras del sistema hace lo mismo que "Volver" de cada
    // pantalla.  Un modo con nueve pantallas y sin atras se recorre a base de
    // aprenderse donde esta el boton de cada una.
    BackHandler(enabled = Zoom.carta == null) {
        when (pantalla) {
            is PantallaQuest.Elegir -> onSalir()
            is PantallaQuest.Nueva -> if (!empezando) { pantalla = PantallaQuest.Elegir; recargarGuardadas() }
            is PantallaQuest.Cuartel -> onSalir()
            // Desde la mesa NO se sale con atras: hay una partida en curso y
            // eso se abandona a proposito, no de un manotazo (principio 6).
            is PantallaQuest.Mesa -> Unit
            // A mitad del draft se sale con su "Abandonar" (devuelve la
            // entrada); la rara hay que elegirla (ya se ha cobrado); el editor
            // tiene su propio volver.
            is PantallaQuest.TorneoPicks, is PantallaQuest.TorneoRara, is PantallaQuest.TorneoEditor -> Unit
            is PantallaQuest.Torneos -> if (!ocupadoTorneo) { pantalla = PantallaQuest.Cuartel; recargarCuartel() }
            else -> { pantalla = PantallaQuest.Cuartel; recargarCuartel() }
        }
    }

    Box(Modifier.fillMaxSize()) {
        when (val actual = pantalla) {

            // ---- elegir aventura --------------------------------------
            is PantallaQuest.Elegir -> QuestPickScreen(
                guardadas = guardadas,
                cargando = cargando,
                onSeguir = { nombre -> seguirQuest(nombre) },
                onNueva = {
                    pantalla = PantallaQuest.Nueva
                    QuestBridge.cargarMazosDeSalida(commanderNueva) { mazosDeSalida = it }
                    QuestBridge.cargarMundos { mundos = it }
                },
                onBorrar = { nombre -> QuestBridge.borrar(nombre) { recargarGuardadas() } },
                onRenombrar = { viejo, nuevo, fin ->
                    QuestBridge.renombrar(viejo, nuevo) { motivo ->
                        fin(motivo)
                        if (motivo == null) recargarGuardadas()
                    }
                },
                onVolver = onSalir,
            )

            // ---- montar una nueva -------------------------------------
            is PantallaQuest.Nueva -> QuestSetupScreen(
                mazos = mazosDeSalida,
                mundos = mundos,
                commander = commanderNueva,
                comandantes = comandantesNueva,
                fuenteComandantes = fuenteComandantesNueva,
                favoritos = favoritosNueva,
                soloFavoritos = soloFavoritosNueva,
                cuantosFavoritos = cuantosFavoritosNueva,
                onFavorito = { nombre ->
                    forge.neo.android.engine.AscentBridge.alternarFavorito(nombre) {
                        if (soloFavoritosNueva && forge.neo.android.engine.AscentBridge.favoritos.isEmpty()) {
                            soloFavoritosNueva = false
                        }
                        buscarComandantesNueva(busquedaComandanteNueva)
                    }
                },
                onSoloFavoritos = {
                    soloFavoritosNueva = !soloFavoritosNueva
                    buscarComandantesNueva(busquedaComandanteNueva)
                },
                identidad = FiltroIdentidad(identidadNueva, minColoresNueva, maxColoresNueva, onRango = { a, b ->
                    minColoresNueva = a
                    maxColoresNueva = b
                    buscarComandantesNueva(busquedaComandanteNueva)
                }) { color ->
                    identidadNueva = forge.neo.ascent.CommanderSearch.toggleIdentity(identidadNueva, color)
                    buscarComandantesNueva(busquedaComandanteNueva)
                },
                busquedaComandante = busquedaComandanteNueva,
                ocupado = empezando,
                onCambiarModalidad = { esCommander ->
                    commanderNueva = esCommander
                    mazosDeSalida = emptyList()
                    QuestBridge.cargarMazosDeSalida(esCommander) { mazosDeSalida = it }
                    ponerPozoNueva(specPozoNueva)
                },
                onBuscarComandante = { texto ->
                    busquedaComandanteNueva = texto
                    buscarComandantesNueva(texto)
                },
                expansiones = expansionesNueva,
                infoPozo = infoPozoNueva,
                onPozo = { spec ->
                    if (expansionesNueva.isEmpty()) {
                        // Con las de Alchemy: la pantalla las ensenya solo con su casilla (decision 755).
                        forge.neo.android.engine.AscentBridge.expansiones(conAlchemy = true) { expansionesNueva = it }
                    }
                    ponerPozoNueva(spec)
                },
                onEmpezar = { nombre, dificultad, mazo, mundo, comandante, colores ->
                    cargando = true
                    empezando = true
                    val alTerminar: (String?) -> Unit = { fallo ->
                        empezando = false
                        if (fallo == null) {
                            pantalla = PantallaQuest.Cuartel
                            recargarCuartel(true)
                        } else {
                            cargando = false
                            onAviso(tr("La campa\u00f1a no se pudo empezar.") + " " + fallo)
                        }
                    }
                    if (colores != null) {
                        // Por colores (decision 339): tambien se monta un mazo.
                        QuestBridge.empezarConColores(nombre, commanderNueva, dificultad, colores, mundo, alTerminar)
                    } else if (comandante != null) {
                        // Montar el mazo tarda un momento (la primera vez carga
                        // la matriz de sinergias): el boton lo dice.
                        QuestBridge.empezarConComandante(nombre, dificultad, comandante, alTerminar)
                    } else {
                        QuestBridge.empezar(nombre, commanderNueva, dificultad, mazo, mundo, alTerminar)
                    }
                },
                onEmpezarConSobres = { nombre, dificultad, mundo ->
                    cargando = true
                    empezando = true
                    QuestBridge.empezarConSobres(nombre, dificultad, mundo) { sobres, fallo ->
                        empezando = false
                        if (sobres != null) {
                            // Encima del cuartel, como el sobre del dia: ya es todo suyo.
                            sobreDiario = sobres
                            pantalla = PantallaQuest.Cuartel
                            recargarCuartel(true)
                        } else {
                            cargando = false
                            onAviso(tr("La campa\u00f1a no se pudo empezar.") + " " + fallo.orEmpty())
                        }
                    }
                },
                onVolver = { if (!empezando) { pantalla = PantallaQuest.Elegir; recargarGuardadas() } },
            )

            // ---- el cuartel general -----------------------------------
            is PantallaQuest.Cuartel -> {
                QuestHomeScreen(
                cuartel = cuartel,
                cargando = cargando,
                onJugar = { indice, esDesafio ->
                    pantalla = PantallaQuest.Mesa
                    QuestMatch.jugar(
                        indice,
                        esDesafio,
                        onArrancada = { fallo ->
                            if (fallo != null) {
                                onAviso(tr("El duelo no arranc\u00f3.") + " " + fallo)
                                pantalla = PantallaQuest.Cuartel
                                recargarCuartel()
                            }
                        },
                        // Cuando llega el botin se ensenya, venga de donde
                        // venga: el jugador puede estar ya en el cuartel
                        // (ver el `onSalir` de la mesa), y lo que ha ganado
                        // tiene que verse igual.
                        onBotin = { b ->
                            botin = b
                            recargarCuartel()
                            if (b.hayAlgo()) {
                                pantalla = PantallaQuest.Botin
                            } else {
                                pantalla = PantallaQuest.Cuartel
                            }
                        },
                    )
                },
                onTienda = {
                    pantalla = PantallaQuest.Tienda
                    tienda = null
                    cargando = true
                    QuestBridge.tienda { tienda = it; cargando = false }
                },
                onPreferencias = { pantalla = PantallaQuest.Preferencias },
                onBazar = {
                    pantalla = PantallaQuest.Bazar
                    bazar = null
                    cargando = true
                    QuestBridge.bazar { bazar = it; cargando = false }
                    // Los mundos viven en el bazar, igual que en el escritorio
                    // (ver QuestBazaarScreen).  Se piden aqui y no al entrar en
                    // el modo porque son 93 y hay que recorrerlos enteros para
                    // contar sus cartas.
                    QuestBridge.cargarMundos { mundos = it }
                },
                onColeccion = {
                    pantalla = PantallaQuest.Coleccion
                    cargando = true
                    QuestBridge.coleccion { coleccion = it; cargando = false }
                    QuestBridge.previoDeRepetidas { c, cr -> sobranCopias = c; sobranCreditos = cr }
                },
                onMazos = { mazoSeleccionado = null; pantalla = PantallaQuest.Mazos },
                onSobreDelDia = {
                    // Una vez: un segundo toque llegaria con el sobre ya abierto.
                    if (!abriendoDiario) {
                        abriendoDiario = true
                        QuestBridge.abrirSobreDelDia { a ->
                            abriendoDiario = false
                            // Un segundo toque con la fila aun puesta (mientras se
                            // rehace el cuartel) llega con el sobre ya abierto: ni
                            // aviso ni tapar el que se esta ensenyando (decision 550).
                            if (a == null && QuestBridge.yaAbiertoHoy) {
                                recargarCuartel()
                                return@abrirSobreDelDia
                            }
                            sobreDiario = a
                            // Un boton que no hace nada es peor que un aviso.
                            if (a == null) onAviso(forge.neo.NeoText.get("daily.failed")
                                + (QuestBridge.falloSobreDelDia?.let { "\n(" + it + ")" } ?: ""))
                            // Abierto, la fila se va (y la coleccion sube).
                            recargarCuartel()
                        }
                    }
                },
                onTorneos = {
                    torneo = null
                    pantalla = PantallaQuest.Torneos
                    recargarTorneo()
                },
                onColiseo = {
                    coliseo = null
                    pantalla = PantallaQuest.Coliseo
                    forge.neo.android.engine.ColosseumMatch.datos { coliseo = it }
                },
                onDesbloquear = {
                    ofertas = null
                    pantalla = PantallaQuest.Desbloqueo
                    forge.neo.android.engine.QuestUnlockBridge.ofertas { l, c -> ofertas = l; creditosOfertas = c }
                },
                onRetirar = { forge.neo.android.engine.RotacionBridge.deLaQuest(false) { rotacion = it; rotacionAlSubir = false } },
                onCopa = {
                    copa = null
                    pantalla = PantallaQuest.Copa
                    forge.neo.android.engine.QuestCupMatch.datos { copa = it }
                },
                onEditarMazo = {
                    val nombre = cuartel?.mazoActual
                    if (nombre == null) {
                        onAviso(tr("No hay ning\u00fan mazo elegido."))
                    } else {
                        QuestBridge.contextoDeMazos { ctx, cuantas ->
                            if (ctx == null || cuantas == 0) {
                                // Sin cartas no hay nada que montar: dejar
                                // entrar a un catalogo vacio es un callejon
                                // sin salida.
                                onAviso(tr("Todav\u00eda no tienes cartas. Compra un sobre en la tienda."))
                            } else {
                                contextoDeMazos = ctx
                                mazoAEditar = nombre
                                editorDesdeMazos = false
                                pantalla = PantallaQuest.Editor
                            }
                        }
                    }
                },
                onNuevoMazo = {
                    QuestBridge.contextoDeMazos { ctx, cuantas ->
                        if (ctx == null || cuantas == 0) {
                            onAviso(tr("Todav\u00eda no tienes cartas. Compra un sobre en la tienda."))
                        } else {
                            contextoDeMazos = ctx
                            mazoAEditar = null
                            editorDesdeMazos = false
                            QuestBridge.nombreLibreDeMazo { nombreDeMazoNuevo = it }
                            pantalla = PantallaQuest.Editor
                        }
                    }
                },
                onVolver = onSalir,
            )
                // El sobre del dia, encima del cuartel (decision 353).
                sobreDiario?.let { SobreAbierto(it, onCerrar = { sobreDiario = null }, resumen = it.nota) }
            }

            // ---- la mesa ----------------------------------------------
            is PantallaQuest.Mesa -> TableScreen(
                mesa = MatchHub.mesa,
                arrancando = MatchHub.arrancando,
                onSalir = {
                    // Salir CONCEDE (ver MatchHub.abandonar): en la aventura
                    // eso no es cerrar una ventana, es rendirse - y cuenta como
                    // derrota, que es lo que hace que el marcador signifique
                    // algo.  El botin llega despues por `onBotin`.
                    // Si era el Coliseo y aun se montaban los mazos, no empieza
                    // y se devuelve la entrada (decision 349).
                    forge.neo.android.engine.ColosseumMatch.cancelarSiArrancando()
                    forge.neo.android.engine.QuestCupMatch.cancelarSiArrancando()
                    MatchHub.abandonar()
                    pantalla = PantallaQuest.Cuartel
                    recargarCuartel()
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

            // ---- desbloquear una expansion (decision 481) ----------------
            is PantallaQuest.Desbloqueo -> DesbloqueoScreen(
                ofertas = ofertas,
                creditos = creditosOfertas,
                onElegir = { i ->
                    forge.neo.android.engine.QuestUnlockBridge.desbloquear(i) { b ->
                        recargarCuartel()
                        if (b == null) {
                            onAviso(tr("No se ha podido desbloquear."))
                            pantalla = PantallaQuest.Cuartel
                        } else {
                            botin = b
                            pantalla = PantallaQuest.Botin
                        }
                    }
                },
                onVolver = { pantalla = PantallaQuest.Cuartel; recargarCuartel() },
            )

            // ---- el torneo de la Quest (decision 476) --------------------
            is PantallaQuest.Copa -> {
                fun recargarCopa() {
                    copa = null
                    forge.neo.android.engine.QuestCupMatch.datos { copa = it }
                }
                CopaScreen(
                    datos = copa,
                    onEntrar = {
                        forge.neo.android.engine.QuestCupMatch.entrar { ok ->
                            if (!ok) onAviso(forge.neo.NeoText.get("cup.enterFailed"))
                            recargarCopa()
                            recargarCuartel()
                        }
                    },
                    onJugar = {
                        pantalla = PantallaQuest.Mesa
                        forge.neo.android.engine.QuestCupMatch.jugar(
                            onArrancada = { fallo ->
                                if (fallo != null) {
                                    onAviso(fallo)
                                    pantalla = PantallaQuest.Copa
                                    recargarCopa()
                                }
                            },
                            // Pasar de ronda, quedar fuera o el premio, con la
                            // pantalla de botin de siempre.
                            onFin = { b, alTorneo ->
                                botin = b
                                botinVuelveACopa = alTorneo
                                recargarCuartel()
                                pantalla = PantallaQuest.Botin
                            },
                        )
                    },
                    onRetirarse = { forge.neo.android.engine.QuestCupMatch.retirarse { recargarCopa(); recargarCuartel() } },
                    onCerrar = { forge.neo.android.engine.QuestCupMatch.cerrar { recargarCopa() } },
                    onElegir = { i -> forge.neo.android.engine.QuestCupMatch.elegir(i) { recargarCopa() } },
                    onVolver = { pantalla = PantallaQuest.Cuartel; recargarCuartel() },
                    // Mirar otra mesa entre IAs (decision 553); al acabar, de vuelta al cuadro.
                    onMirar = { i ->
                        pantalla = PantallaQuest.Mesa
                        forge.neo.android.engine.QuestCupMatch.mirar(
                            i,
                            onArrancada = { fallo ->
                                if (fallo != null) {
                                    onAviso(fallo)
                                    pantalla = PantallaQuest.Copa
                                    recargarCopa()
                                }
                            },
                            onFin = {
                                pantalla = PantallaQuest.Copa
                                recargarCopa()
                            },
                        )
                    },
                )
            }

            // ---- el Coliseo (decision 349) -----------------------------
            is PantallaQuest.Coliseo -> ColiseoScreen(
                datos = coliseo,
                onEntrar = {
                    pantalla = PantallaQuest.Mesa
                    forge.neo.android.engine.ColosseumMatch.jugar(
                        onArrancada = { fallo ->
                            if (fallo != null) {
                                onAviso(fallo)
                                pantalla = PantallaQuest.Coliseo
                                coliseo = null
                                forge.neo.android.engine.ColosseumMatch.datos { coliseo = it }
                                recargarCuartel()
                            }
                        },
                        // El premio o la derrota, con la pantalla de botin de
                        // siempre (las cartas del sobre de colector con las
                        // nuevas marcadas).
                        onFin = { b ->
                            botin = b
                            recargarCuartel()
                            pantalla = PantallaQuest.Botin
                        },
                    )
                },
                onVolver = { pantalla = PantallaQuest.Cuartel; recargarCuartel() },
            )

            // ---- los torneos de draft (decision 351) --------------------
            is PantallaQuest.Torneos -> TorneosScreen(
                torneo = torneo,
                ocupado = ocupadoTorneo,
                onEntrar = { indice ->
                    ocupadoTorneo = true
                    forge.neo.android.engine.QuestDraftsBridge.entrar(indice) { primero ->
                        ocupadoTorneo = false
                        if (primero == null) {
                            onAviso(tr("No se ha podido entrar en el torneo."))
                            recargarTorneo()
                        } else {
                            sobreTorneo = primero
                            pantalla = PantallaQuest.TorneoPicks
                        }
                    }
                },
                onUsarFicha = { indice ->
                    forge.neo.android.engine.QuestDraftsBridge.usarFicha(indice) { recargarTorneo() }
                },
                onMontar = { pantalla = PantallaQuest.TorneoEditor },
                onEmpezar = {
                    ocupadoTorneo = true
                    forge.neo.android.engine.QuestDraftsBridge.empezar {
                        ocupadoTorneo = false
                        recargarTorneo()
                    }
                },
                onJugar = {
                    pantalla = PantallaQuest.Mesa
                    forge.neo.android.engine.QuestDraftsBridge.jugar(
                        onArrancada = { fallo ->
                            if (fallo != null) {
                                onAviso(fallo)
                                pantalla = PantallaQuest.Torneos
                                recargarTorneo()
                            }
                        },
                        // Ya apuntada (ganada o perdida): de vuelta al cuadro,
                        // venga de donde venga (salir de la mesa lleva antes al
                        // cuartel).
                        onFin = {
                            pantalla = PantallaQuest.Torneos
                            recargarTorneo()
                            recargarCuartel()
                        },
                    )
                },
                onCobrar = {
                    ocupadoTorneo = true
                    forge.neo.android.engine.QuestDraftsBridge.cobrar { p ->
                        ocupadoTorneo = false
                        recargarCuartel()
                        if (p == null) {
                            recargarTorneo()
                        } else if (p.raras.isNotEmpty()) {
                            premioTorneo = p
                            pantalla = PantallaQuest.TorneoRara
                        } else {
                            botin = botinDeTorneo(p, null, false)
                            pantalla = PantallaQuest.Botin
                        }
                    }
                },
                onVolver = { if (!ocupadoTorneo) { pantalla = PantallaQuest.Cuartel; recargarCuartel() } },
            )

            is PantallaQuest.TorneoPicks -> {
                val s = sobreTorneo
                if (s == null) {
                    LaunchedEffect(Unit) { pantalla = PantallaQuest.Torneos; recargarTorneo() }
                } else {
                    DraftPickScreen(
                        sobre = s,
                        guardando = ocupadoTorneo,
                        onCambiarDeLado = { pick, listo -> forge.neo.android.engine.LimitedBridge.cambiarDeLado(pick, listo) },
                        onElegir = { indice ->
                            forge.neo.android.engine.LimitedBridge.elegirDelSobre(indice) { siguiente ->
                                if (siguiente == null) {
                                    onAviso(tr("El draft se ha perdido."))
                                    pantalla = PantallaQuest.Torneos
                                    recargarTorneo()
                                } else if (siguiente.terminado) {
                                    // Los tres sobres: el pool y los siete mazos
                                    // rivales a la Quest, y a montar el mazo.
                                    sobreTorneo = siguiente
                                    ocupadoTorneo = true
                                    forge.neo.android.engine.QuestDraftsBridge.terminarDraft {
                                        ocupadoTorneo = false
                                        sobreTorneo = null
                                        pantalla = PantallaQuest.Torneos
                                        recargarTorneo()
                                    }
                                } else {
                                    sobreTorneo = siguiente
                                }
                            }
                        },
                        onAbandonar = {
                            forge.neo.android.engine.QuestDraftsBridge.cancelarDraft {
                                sobreTorneo = null
                                pantalla = PantallaQuest.Torneos
                                recargarTorneo()
                                recargarCuartel()
                            }
                        },
                    )
                }
            }

            is PantallaQuest.TorneoEditor -> DeckEditorScreen(
                abrir = { onListo -> forge.neo.android.engine.QuestDraftsBridge.abrirEditor(onListo) },
                clave = "torneo-de-la-quest",
                onVolver = { pantalla = PantallaQuest.Torneos; recargarTorneo() },
                onGuardado = { pantalla = PantallaQuest.Torneos; recargarTorneo() },
                onBorrado = { pantalla = PantallaQuest.Torneos; recargarTorneo() },
                // El mazo del torneo no se borra: sin el no hay con que jugar.
                sePuedeBorrar = false,
            )

            is PantallaQuest.TorneoRara -> {
                val p = premioTorneo
                if (p == null) {
                    LaunchedEffect(Unit) { pantalla = PantallaQuest.Cuartel; recargarCuartel() }
                } else {
                    ElegirRaraScreen(p.raras) { indice ->
                        forge.neo.android.engine.QuestDraftsBridge.tomarRara(indice) { nueva ->
                            botin = botinDeTorneo(p, p.raras.getOrNull(indice), nueva)
                            premioTorneo = null
                            recargarCuartel()
                            pantalla = PantallaQuest.Botin
                        }
                    }
                }
            }

            // ---- el botin ---------------------------------------------
            is PantallaQuest.Botin -> {
                val b = botin
                if (b == null) {
                    LaunchedEffect(Unit) { pantalla = PantallaQuest.Cuartel }
                } else {
                    QuestRewardScreen(b) {
                        botin = null
                        recargarCuartel()
                        // Del torneo con ronda o carta pendiente, de vuelta a el (decision 484).
                        if (botinVuelveACopa) {
                            botinVuelveACopa = false
                            copa = null
                            forge.neo.android.engine.QuestCupMatch.datos { copa = it }
                            pantalla = PantallaQuest.Copa
                        } else {
                            pantalla = PantallaQuest.Cuartel
                        }
                    }
                }
            }

            // ---- la tienda --------------------------------------------
            is PantallaQuest.Tienda -> QuestShopScreen(
                tienda = tienda,
                cargando = cargando,
                abierto = abierto,
                comprando = comprando,
                onComprar = { que, indice ->
                    if (!comprando) {
                        comprando = true
                        QuestBridge.comprar(que, indice) { resultado ->
                            comprando = false
                            if (resultado == null) {
                                onAviso(tr("No se ha podido comprar: comprueba los cr\u00e9ditos."))
                            } else if (que == QuestBridge.Compra.SUELTA) {
                                // Una carta suelta no se "abre" (decision 311):
                                // ya la has visto al elegirla, y la pantalla de
                                // sobre solo cortaba el ir comprando.
                                onAviso(tr("Comprada: {0}, por {1} cr\u00e9ditos.",
                                    resultado.cartas.firstOrNull()?.nombre.orEmpty(), resultado.pagado))
                            } else {
                                abierto = resultado
                            }
                            // El mostrador cambia con cada compra: las sueltas
                            // se retiran y los creditos bajan.  Se vuelve a
                            // pedir entero en vez de refrescar campo a campo.
                            QuestBridge.tienda { tienda = it }
                        }
                    }
                },
                onCerrarSobre = { abierto = null },
                onVolver = { pantalla = PantallaQuest.Cuartel; recargarCuartel() },
                onComprarSobres = { que, indice, cantidad ->
                    if (!comprando) {
                        comprando = true
                        ultimosSobres = Triple(que, indice, cantidad)
                        QuestBridge.comprar(que, indice, cantidad) { resultado ->
                            comprando = false
                            if (resultado == null) {
                                onAviso(tr("No se ha podido comprar: comprueba los cr\u00e9ditos."))
                            } else {
                                abierto = resultado
                            }
                            QuestBridge.tienda { tienda = it }
                        }
                    }
                },
                // Otro igual desde el sobre abierto: se queda puesto el que hay
                // hasta que llega el nuevo, y si no se puede, se dice.
                onOtraVez = {
                    val u = ultimosSobres
                    if (u != null && !comprando) {
                        comprando = true
                        QuestBridge.comprar(u.first, u.second, u.third) { resultado ->
                            comprando = false
                            if (resultado == null) {
                                onAviso(tr("No se ha podido comprar: comprueba los cr\u00e9ditos."))
                            } else {
                                abierto = resultado
                            }
                            QuestBridge.tienda { tienda = it }
                        }
                    }
                },
                coleccion = coleccion,
                cargandoColeccion = cargandoVenta,
                sobranCopias = sobranCopias,
                sobranCreditos = sobranCreditos,
                onAbrirVenta = { cargandoVenta = true; recargarVenta() },
                onVender = { indice, cuantas -> venderCarta(indice, cuantas) },
                onVenderRepetidas = { venderRepetidas() },
                onVenderLote = { venderLote(it) },
                onArteCambiado = { cobrado, quedan -> trasCambiarArte(cobrado, quedan) },
            )

            // ---- el bazar ---------------------------------------------
            // ---- las preferencias de Forge (decision 297) -----------
            is PantallaQuest.Preferencias -> QuestPrefsScreen(onVolver = {
                pantalla = PantallaQuest.Cuartel
                recargarCuartel()
            })

            is PantallaQuest.Bazar -> QuestBazaarScreen(
                bazar = bazar,
                // Sin mundos no sale "Viajar": una Quest con solo unas
                // expansiones no viaja (decision 209).
                mundos = if (cuartel?.puedeViajar == false) emptyList() else mundos,
                cargando = cargando,
                onComprar = { indice ->
                    QuestBridge.comprarEnBazar(indice) { ok ->
                        if (!ok) onAviso(tr("No se ha podido comprar."))
                        // ⚠️ La lista de un puesto CAMBIA SOLA: lo comprado
                        // desaparece y las mascotas ensenyan el nivel
                        // siguiente.  Hay que volver a pedirla o el mostrador
                        // se queda con lo de antes.
                        QuestBridge.bazar { bazar = it }
                    }
                },
                onElegirMascota = { hueco, nombre ->
                    QuestBridge.elegirMascota(hueco, nombre) {
                        QuestBridge.bazar { bazar = it }
                    }
                },
                // Apagar o bajar una mejora (decision 515): cambia la vida del
                // cuartel (el Elixir) y lo que vende el puesto.
                onNivelDeMejora = { mejora, nivel ->
                    QuestBridge.nivelDeMejora(mejora.tipo, nivel) {
                        QuestBridge.bazar { bazar = it }
                        recargarCuartel()
                    }
                },
                onViajar = { indice ->
                    QuestBridge.viajar(indice) { ok ->
                        if (!ok) {
                            onAviso(tr("No se ha podido viajar a ese mundo."))
                        } else {
                            // Viajar reescribe los duelos de hoy y el
                            // escaparate: si no se vuelve a leer todo, el
                            // cuartel sigue ensenyando los rivales del mundo
                            // anterior y el jugador cree que no ha pasado nada.
                            onAviso(tr("Has viajado. Los duelos de hoy son otros."))
                            QuestBridge.cargarMundos { mundos = it }
                            QuestBridge.bazar { bazar = it }
                            recargarCuartel()
                        }
                    }
                },
                onVolver = { pantalla = PantallaQuest.Cuartel; recargarCuartel() },
            )

            // ---- la coleccion -----------------------------------------
            is PantallaQuest.Coleccion -> QuestCollectionScreen(
                cartas = coleccion,
                creditos = cuartel?.creditos ?: 0,
                cargando = cargando,
                onVender = { indice, cuantas -> venderCarta(indice, cuantas) },
                onVenderRepetidas = { venderRepetidas() },
                sobranCopias = sobranCopias,
                sobranCreditos = sobranCreditos,
                onVolver = { pantalla = PantallaQuest.Cuartel; recargarCuartel() },
                onVenderLote = { venderLote(it) },
                onArteCambiado = { cobrado, quedan -> trasCambiarArte(cobrado, quedan) },
                busquedaInicial = busquedaDePrueba,
                mundo = cuartel?.progresoMundo?.world,
            )

            // ---- elegir mazo de la aventura ---------------------------
            // Todos a la vista: tocar SELECCIONA, y la barra de abajo dice que
            // hacer con el (decision 381).
            is PantallaQuest.Mazos -> QuestDecksScreen(
                mazos = cuartel?.mazos.orEmpty(),
                seleccion = mazoSeleccionado,
                onSeleccionar = { mazoSeleccionado = it },
                onUsar = { nombre ->
                    QuestBridge.elegirMazo(nombre) {
                        pantalla = PantallaQuest.Cuartel
                        recargarCuartel()
                    }
                },
                onEditar = { nombre ->
                    QuestBridge.contextoDeMazos { ctx, cuantas ->
                        if (ctx == null || cuantas == 0) {
                            onAviso(tr("Todavía no tienes cartas. Compra un sobre en la tienda."))
                        } else {
                            contextoDeMazos = ctx
                            mazoAEditar = nombre
                            editorDesdeMazos = true
                            pantalla = PantallaQuest.Editor
                        }
                    }
                },
                onDuplicar = { nombre, listo ->
                    QuestBridge.duplicarMazo(nombre) { copia ->
                        if (copia == null) onAviso(tr("No se ha podido duplicar el mazo."))
                        else onAviso(tr("Copia guardada como «{0}».", copia))
                        recargarCuartel()
                        listo(copia)
                    }
                },
                onBorrar = { nombre ->
                    QuestBridge.borrarMazo(nombre) { recargarCuartel() }
                },
                onMontarJumpstart = { a, b ->
                    QuestBridge.montarJumpstart(a, b) { nombre ->
                        if (nombre != null) mazoSeleccionado = nombre
                        recargarCuartel()
                    }
                },
                onNuevo = {
                    QuestBridge.contextoDeMazos { ctx, cuantas ->
                        if (ctx == null || cuantas == 0) {
                            onAviso(tr("Todavía no tienes cartas. Compra un sobre en la tienda."))
                        } else {
                            contextoDeMazos = ctx
                            mazoAEditar = null
                            editorDesdeMazos = true
                            QuestBridge.nombreLibreDeMazo { nombreDeMazoNuevo = it }
                            pantalla = PantallaQuest.Editor
                        }
                    }
                },
                onMontarAutomatico = {
                    // En Commander, primero con que comandante (decision 474,
                    // itch.io 23-10-2026: salia siempre el primero, Smaug).
                    if (cuartel?.commander == true) {
                        QuestBridge.candidatosComandante { lista ->
                            if (lista.isEmpty()) onAviso(tr("Tu colecci\u00f3n no da todav\u00eda para un mazo legal."))
                            else candidatosMontar = lista
                        }
                    } else montarConLoQueTengo(null)
                },
                candidatos = candidatosMontar,
                onMontarCon = { indice ->
                    candidatosMontar = null
                    montarConLoQueTengo(indice)
                },
                onCancelarCandidatos = { candidatosMontar = null },
                onVolver = { pantalla = PantallaQuest.Cuartel; recargarCuartel() },
            )

            // ---- el constructor con TU coleccion ----------------------
            is PantallaQuest.Editor -> {
                val ctx = contextoDeMazos
                if (ctx == null) {
                    LaunchedEffect(Unit) { pantalla = PantallaQuest.Cuartel }
                } else {
                    val queMazo = mazoAEditar
                    DeckEditorScreen(
                        abrir = { onListo ->
                            DeckEditorBridge.abrirConContexto(
                                contexto = ctx,
                                // Quest: sus reglas de construccion salen del
                                // contexto (y son las de Commander si la
                                // aventura lo es); el GameType solo decide como
                                // se reconocen las secciones al pegar un mazo.
                                gameType = forge.game.GameType.Quest,
                                deck = queMazo?.let { nombre ->
                                    forge.model.FModel.getQuest().myDecks.get(nombre)
                                },
                                nombreNuevo = nombreDeMazoNuevo,
                                onListo = onListo,
                            )
                        },
                        clave = queMazo,
                        onVolver = {
                            pantalla = if (editorDesdeMazos) PantallaQuest.Mazos else PantallaQuest.Cuartel
                            recargarCuartel()
                        },
                        onGuardado = { nombre ->
                            // Si no tenias mazo elegido y acabas de guardar uno,
                            // se elige solo: el paso siguiente evidente es jugar
                            // con el, y obligar a pasar por "cambiar de mazo"
                            // seria hacer clicar lo obvio.
                            if (cuartel?.mazoActual == null) {
                                QuestBridge.elegirMazo(nombre) { recargarCuartel() }
                            } else {
                                recargarCuartel()
                            }
                            pantalla = if (editorDesdeMazos) PantallaQuest.Mazos else PantallaQuest.Cuartel
                        },
                        onBorrado = {
                            pantalla = if (editorDesdeMazos) PantallaQuest.Mazos else PantallaQuest.Cuartel
                            recargarCuartel()
                        },
                    )
                }
            }
        }
        // Retirar expansiones (decision 930): encima del cuartel.
        rotacion?.takeIf { pantalla is PantallaQuest.Cuartel }?.let { v ->
            val alSubir = rotacionAlSubir
            fun contestar(cuales: Set<String>) {
                forge.neo.android.engine.RotacionBridge.contestar(cuales, alSubir) {
                    rotacion = null
                    if (cuales.isNotEmpty()) recargarCuartel()
                }
            }
            VentanaDeRotacion(
                v,
                onRetirar = ::contestar,
                onSeguir = { contestar(emptySet()) },
                onDevolver = { c ->
                    forge.neo.android.engine.RotacionBridge.devolver(c) {
                        rotacion = null
                        recargarCuartel()
                    }
                },
            )
        }
    }
}

/**
 * Las pantallas de la aventura.
 *
 * Un `sealed interface` y no un `enum` aunque hoy ninguna lleve datos: el dia
 * que una los lleve (y el editor ya estuvo a punto) el cambio es local en vez
 * de tocar todos los sitios que comparan.
 */
private sealed interface PantallaQuest {
    data object Elegir : PantallaQuest
    data object Nueva : PantallaQuest
    data object Cuartel : PantallaQuest
    data object Mesa : PantallaQuest
    data object Botin : PantallaQuest
    data object Coliseo : PantallaQuest
    data object Copa : PantallaQuest
    data object Desbloqueo : PantallaQuest
    data object Torneos : PantallaQuest
    data object TorneoPicks : PantallaQuest
    data object TorneoEditor : PantallaQuest
    data object TorneoRara : PantallaQuest
    data object Tienda : PantallaQuest
    data object Bazar : PantallaQuest
    data object Preferencias : PantallaQuest
    data object Coleccion : PantallaQuest
    data object Mazos : PantallaQuest
    data object Editor : PantallaQuest
}

/**
 * El premio de un torneo con la pantalla de botin de siempre (decision 351):
 * el titulo del puesto, el del torneo debajo, las notas del escritorio y las
 * cartas (la rara elegida la primera, marcada como aparte).
 */
private fun botinDeTorneo(
    p: forge.neo.android.engine.QuestDraftsBridge.Premio,
    rara: CardBrief?,
    raraNueva: Boolean,
): QuestMatch.Botin {
    val titulo = when {
        !p.empezado -> forge.neo.NeoText.get("questDraft.leftTitle")
        p.puesto == 1 -> forge.neo.NeoText.get("questDraft.champion")
        else -> forge.neo.NeoText.get(
            "questDraft.placed", forge.neo.android.engine.QuestDraftsBridge.palabraDePuesto(p.puesto),
        )
    }
    val lineas = ArrayList<String>()
    if (p.empezado && p.creditos > 0) lineas.add(forge.neo.NeoText.get("questDraft.noteCredits", p.creditos))
    if (p.ficha) lineas.add(forge.neo.NeoText.get("questDraft.noteToken"))
    lineas.add(forge.neo.NeoText.get("questDraft.notePool"))
    if (p.empezado && !p.commander) lineas.add(forge.neo.NeoText.get("questDraft.noteDeck"))
    val cartas = listOfNotNull(rara) + p.cartas
    val nuevas = (if (rara != null) listOf(raraNueva) else emptyList()) + p.nuevas
    val aparte = (if (rara != null) listOf(true) else emptyList()) + p.cartas.map { false }
    return QuestMatch.Botin(
        ganado = p.empezado && p.puesto <= 2,
        rival = p.titulo,
        lineas = lineas,
        cartas = cartas,
        nuevas = nuevas,
        creditos = p.creditosAhora,
        nivel = p.nivel,
        victorias = p.victorias,
        derrotas = p.derrotas,
        aparte = aparte,
        titulo = titulo,
        subtitulo = p.titulo,
    )
}

