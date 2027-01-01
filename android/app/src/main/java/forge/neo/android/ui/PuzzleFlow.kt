package forge.neo.android.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import forge.neo.android.engine.MatchHub
import forge.neo.android.engine.PuzzleBridge
import forge.neo.android.engine.PuzzleMatch

/**
 * LA NAVEGACION DE LOS PUZZLES.
 *
 * El bucle mas corto del juego, y eso es lo que hace al modo lo que es:
 *
 * ```
 *   lista --eliges uno--> que se te pide --juegas--> mesa --> resuelto o no --> lista
 * ```
 *
 * No hay nada que guardar entre medias: un puzzle no tiene mazo que montar, ni
 * marcador, ni evento en disco.  Lo unico que persiste es **si lo resolviste**,
 * y eso lo escribe el motor solo (ver `PuzzleMatch`).
 *
 * Los filtros viven aqui y no dentro de la lista a proposito: al volver de una
 * partida se vuelve a **la misma serie y la misma dificultad** que estabas
 * mirando.  Con 372 puzzles, perder el filtro cada vez que juegas uno es
 * perder el sitio.
 */
@Composable
fun PuzzleFlow(
    onSalir: () -> Unit,
    onAviso: (String) -> Unit,
) {
    val volviendo = vuelveASuPartida("puzzle")
    var pantalla by recuerdaViva("puzzle.pantalla") { mutableStateOf<PantallaPuzzle>(PantallaPuzzle.Cargando) }
    var puzzles by recuerdaViva("puzzle.puzzles") { mutableStateOf<List<PuzzleBridge.Retrato>>(emptyList()) }
    var elegido by recuerdaViva("puzzle.elegido") { mutableStateOf<PuzzleBridge.Retrato?>(null) }
    var arrancando by recuerdaViva("puzzle.arrancando") { mutableStateOf(false) }
    // "Reiniciar el puzzle" (decision 362): se concede y, al acabar, se vuelve
    // a abrir el mismo en vez de volver a la lista.
    var reiniciando by recuerdaViva("puzzle.reiniciando") { mutableStateOf(false) }

    var serie by recuerdaViva("puzzle.serie") { mutableStateOf("") }
    var dificultad by recuerdaViva("puzzle.dificultad") { mutableStateOf("") }
    var soloSinResolver by recuerdaViva("puzzle.soloSinResolver") { mutableStateOf(false) }

    /**
     * Relee la carpeta.  Se hace tambien al volver de jugar, y no es por
     * gusto: la marca de resuelto la acaba de escribir el motor en disco, asi
     * que la lista que hay en memoria es de antes de resolverlo.
     */
    fun recargar(alTerminar: () -> Unit = {}) {
        PuzzleBridge.lista { lista, fallo ->
            puzzles = lista
            if (fallo != null) onAviso(fallo)
            alTerminar()
        }
    }

    LaunchedEffect(Unit) {
        if (!volviendo) recargar { pantalla = PantallaPuzzle.Lista }
    }

    fun jugar(p: PuzzleBridge.Retrato) {
        arrancando = true
        pantalla = PantallaPuzzle.Mesa
        PuzzleMatch.jugar(
            fichero = p.fichero,
            onArrancada = { fallo ->
                arrancando = false
                if (fallo != null) {
                    onAviso(tr("El puzzle no arranc\u00f3.") + " " + fallo)
                    pantalla = PantallaPuzzle.Detalle
                }
            },
            onFin = fin@{ resuelto ->
                arrancando = false
                if (reiniciando) {
                    reiniciando = false
                    jugar(p)
                    return@fin
                }
                onAviso(
                    if (resuelto) {
                        tr("Puzzle resuelto: {0}", p.nombre)
                    } else {
                        // Ni "has perdido" ni nada parecido: en un puzzle no
                        // perder es lo normal, y el modo se juega a reintentar.
                        tr("Este no ha salido. {0} sigue sin resolver.", p.nombre)
                    }
                )
                // A la lista y no al puzzle: el que quiera reintentarlo lo
                // tiene arriba del todo con su marca ya puesta, y el que no,
                // no se queda atrapado en la pantalla del que acaba de fallar.
                recargar { pantalla = PantallaPuzzle.Lista }
            },
        )
    }

    BackHandler(enabled = Zoom.carta == null) {
        when (pantalla) {
            is PantallaPuzzle.Lista, is PantallaPuzzle.Cargando -> onSalir()
            is PantallaPuzzle.Detalle -> if (!arrancando) pantalla = PantallaPuzzle.Lista
            // De la mesa no se sale de un manotazo: hay una partida en curso.
            // Se sale por el boton de la mesa, que concede.
            is PantallaPuzzle.Mesa -> Unit
        }
    }

    Box(Modifier.fillMaxSize()) {
        when (pantalla) {
            is PantallaPuzzle.Cargando, is PantallaPuzzle.Lista -> PuzzleListaScreen(
                puzzles = puzzles,
                cargando = pantalla is PantallaPuzzle.Cargando,
                serie = serie,
                dificultad = dificultad,
                soloSinResolver = soloSinResolver,
                onSerie = { serie = it },
                onDificultad = { dificultad = it },
                onSoloSinResolver = { soloSinResolver = it },
                onElegir = {
                    elegido = it
                    pantalla = PantallaPuzzle.Detalle
                },
                onAlAzar = {
                    // Uno sin resolver de entre los que el filtro deja ver.  Se
                    // entra por la pantalla del puzzle y no directo a la mesa:
                    // sin leer el objetivo, una posicion al azar no se puede
                    // jugar.
                    val candidatos = puzzles.filter {
                        (serie.isEmpty() || it.serie == serie) &&
                            (dificultad.isEmpty() || it.dificultad == dificultad) &&
                            !it.resuelto
                    }
                    if (candidatos.isEmpty()) {
                        onAviso(tr("No queda ninguno sin resolver con ese filtro."))
                    } else {
                        elegido = candidatos.random()
                        pantalla = PantallaPuzzle.Detalle
                    }
                },
                onVolver = onSalir,
            )

            is PantallaPuzzle.Detalle -> {
                val p = elegido
                if (p == null) {
                    LaunchedEffect(Unit) { pantalla = PantallaPuzzle.Lista }
                } else {
                    PuzzleDetalleScreen(
                        p = p,
                        arrancando = arrancando,
                        onJugar = { jugar(p) },
                        onVolver = { pantalla = PantallaPuzzle.Lista },
                    )
                }
            }

            is PantallaPuzzle.Mesa -> TableScreen(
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
                onRecordarPila = { llave, que -> MatchHub.recordarDePila(llave, que) },
                onVerRival = { MatchHub.verRival(it) },
                onAlternarParada = { MatchHub.alternarParada(it) },
                onAlternarRegistro = { MatchHub.alternarRegistro() },
                onReiniciar = {
                    if (!reiniciando) {
                        reiniciando = true
                        MatchHub.abandonar()
                    }
                },
            )
        }
    }
}

private sealed interface PantallaPuzzle {
    data object Cargando : PantallaPuzzle
    data object Lista : PantallaPuzzle
    data object Detalle : PantallaPuzzle
    data object Mesa : PantallaPuzzle
}
