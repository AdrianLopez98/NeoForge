package forge.neo.android

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import forge.neo.android.engine.DeckImportBridge
import forge.neo.android.engine.DeckLoader
import forge.neo.android.engine.NeoThreads
import forge.neo.android.engine.EngineBoot
import forge.neo.android.engine.MatchHub
import forge.neo.android.engine.MatchLauncher
import forge.neo.android.engine.PromptProbe
import forge.neo.android.engine.Pruebas
import forge.neo.android.engine.ThreadProbe
import forge.neo.android.engine.DeckEditorBridge
import forge.neo.android.ui.AjusteDeRivales
import forge.neo.android.ui.AjustesScreen
import forge.neo.android.ui.ComandanteDialog
import forge.neo.android.ui.CortinaHotSeat
import forge.neo.android.ui.DireccionDelIdioma
import forge.neo.android.ui.titulo
import forge.neo.android.ui.tr
import forge.neo.android.ui.ArrastreOverlay
import forge.neo.android.ui.AscentFlow
import forge.neo.android.ui.LimitadoFlow
import forge.neo.android.ui.Aviso
import forge.neo.android.ui.BootScreen
import forge.neo.android.ui.QuestFlow
import forge.neo.android.ui.CardZoomOverlay
import forge.neo.android.ui.DeckEditorScreen
import forge.neo.android.ui.DeckPickerScreen
import forge.neo.android.ui.HomeScreen
import forge.neo.android.ui.ImportDialog
import forge.neo.android.ui.LocalPantallaCorta
import forge.neo.android.ui.Modo
import forge.neo.android.ui.porQueNoSePuede
import forge.neo.android.ui.NeoTheme
import forge.neo.android.ui.OtrosFormatosScreen
import forge.neo.android.ui.PANTALLA_CORTA_BAJO
import forge.neo.android.ui.PuzzleFlow
import forge.neo.android.ui.PerfilDeIA
import forge.neo.android.ui.RivalesDialog
import forge.neo.android.ui.PromptDialog
import forge.neo.android.ui.Zoom
import forge.neo.android.ui.TableScreen
import forge.neo.match.NeoFormat

/**
 * La navegacion, que hoy son tres pantallas y un  when.
 *
 * No hay biblioteca de navegacion a proposito.  Con tres destinos, uno de ellos
 * el arranque, meterla solo anyade un grafo que mantener; entra el dia que haya
 * pila de vuelta atras de verdad (mesa -> zoom de carta -> menu de pausa) y no
 * antes.  La Activity SI se recrea (con poca memoria, con la app detras), y con
 * una partida en marcha hay que volver a ella: ver `PantallaViva`.
 */
/**
 * Que `NeoFormat` del motor le corresponde a cada casilla del menu, o null si
 * esa casilla todavia no tiene pantalla (Draft, Aventura...).  Es la UNICA
 * tabla que junta el enum de la interfaz (`Modo`, con sus colores y su
 * descripcion) con el del motor (`NeoFormat`, con sus reglas): a proposito,
 * para que anyadir un modo nuevo sea tocar una linea aqui y no reesparcir el
 * `when` por media Activity.
 */
private fun formatoDe(modo: Modo): NeoFormat? = when (modo) {
    Modo.COMMANDER -> NeoFormat.COMMANDER
    Modo.ESTANDAR -> NeoFormat.ESTANDAR
    Modo.BRAWL -> NeoFormat.BRAWL
    Modo.OATHBREAKER -> NeoFormat.OATHBREAKER
    else -> null
}

class MainActivity : ComponentActivity() {

    private sealed interface Pantalla {
        data object Arranque : Pantalla
        data object Menu : Pantalla
        data object Mazos : Pantalla
        data object Mesa : Pantalla
        data object Ajustes : Pantalla
        data object Personalizar : Pantalla
        /** @param clave null = mazo nuevo; si no, el que se esta editando */
        data class Editor(val clave: String?, val nombreNuevo: String,
                          /** Para uno nuevo: la coleccion donde se guarda (null = "Mis mazos"). */
                          val coleccion: String? = null) : Pantalla

        /**
         * LAS CAMPANAS, cada una con su navegacion dentro.
         *
         * Aqui son UN destino cada una y no nueve, a proposito: la Aventura
         * tiene cuartel general, tienda, bazar, coleccion, mazos, editor, mesa
         * y botin, y Ascenso mapa, premio, descanso, tienda, evento, mazo y
         * resumen.  Metidos aqui serian dieciseis destinos y treinta campos de
         * estado en esta clase - que es exactamente como el `NeoApp` del
         * escritorio llego a 4.896 lineas.  Cada modo se lleva lo suyo.
         */
        data object Quest : Pantalla
        data object Ascenso : Pantalla
        /**
         * Rogue Commander (decisiones 718 a 720): casilla en el menu desde la
         * 720; `--ez neo.rogue true` sigue entrando directo (pruebas).
         */
        data object Rogue : Pantalla

        /** Planar Conquest (decision 870).  `--ez neo.conquest true` entra directo (pruebas). */
        data object Conquest : Pantalla
        /** El creador de cartas (decision 917). */
        data object Creador : Pantalla

        /** La Horda (decision 819). */
        data object Horda : Pantalla
        data object Liga : Pantalla
        /** L.U.T.E. (decision 960).  `--ez neo.lute true` entra directo (pruebas). */
        data object Lute : Pantalla
        /** El tutorial (decision 478). */
        data object Tutorial : Pantalla

        /**
         * EL LIMITADO, que tampoco es un destino sino su propio bucle.
         *
         * Sellado y draft son **el mismo evento** con otra forma de repartir
         * las cartas (`DraftRun.Kind`), asi que comparten pantallas: la lista,
         * el marcador, el pool, el editor y la mesa.  Dos destinos serian dos
         * copias de todo eso para cambiar un enum.
         */
        data class Limitado(val tipo: forge.neo.draft.DraftRun.Kind) : Pantalla

        /**
         * LOS PUZZLES, que tambien traen su propio bucle.
         *
         * Son solo tres pantallas - lista, que se te pide, mesa - pero por lo
         * mismo que las campanas: el filtro de la lista y el puzzle elegido son
         * estado de ESE modo, y subirlo aqui empieza el camino por el que
         * `NeoApp` del escritorio llego a 4.896 lineas.
         */
        data object Puzzles : Pantalla

        /**
         * "Otros formatos": Modern, Pioneer, Pauper, PreDH, Momir...
         *
         * Una casilla del menu y no quince, porque todos contestan la misma
         * pregunta que Estandar - elige un mazo y juega - con otro pozo de
         * cartas.  Desde aqui se salta a [Mazos] con el formato ya puesto.
         */
        data object OtrosFormatos : Pantalla

        /** Las dos casillas que no son partidas: se entra, se mira y se sale. */
        data object Enciclopedia : Pantalla
        data object Logros : Pantalla

        /** Las estadisticas (decision 945); con [mazo], directas a su pagina y vuelve a la lista de mazos. */
        data class Estadisticas(val mazo: String? = null) : Pantalla

        /** Las repeticiones (decision 594): la lista, y la mesa al ver una. */
        data object Repeticiones : Pantalla

        /** La partida en red: sala, y la mesa cuando empieza.  Su propio bucle. */
        data object Online : Pantalla
    }

    /** Donde esta el jugador, para quien pregunta desde fuera de la composicion. */
    private var dondeEsta: Pantalla = Pantalla.Arranque

    /**
     * Lo que esta pantalla recuerda cuando Android la rehace (decisiones 820 y
     * 843): siempre con una partida, y sin ella en cualquier sitio que no sea el
     * menu, salvo que la pantalla la haya cerrado el jugador.
     */
    private val duenyoDePantalla = forge.neo.android.ui.PantallaViva.Duenyo(
        seVa = { lifecycle.currentState == androidx.lifecycle.Lifecycle.State.DESTROYED },
        seGuarda = {
            (!isFinishing && dondeEsta != Pantalla.Arranque && dondeEsta != Pantalla.Menu) ||
                MatchHub.hayPartidaViva() || forge.neo.android.engine.OnlineBridge.enPartida ||
                forge.neo.android.engine.Repeticiones.viendo
        },
    )

    /** Entrar en la Aventura en cuanto se llegue al menu.  Se gasta una vez. */
    private var abrirAventuraAlArrancar = false

    /**
     * Una repeticion que ha llegado de otra app (decision 613,
     * [ReplayReceiverActivity]): su copia en la cache, que se importa y se ve
     * en cuanto se este en el menu con el motor listo.  Se gasta una vez.
     */
    private var frpPendiente by mutableStateOf<String?>(null)

    /** El modo donde estaba al cerrarse la app entera (decision 843).  Se gasta una vez. */
    private var idARetomar: String? = null
    private var runARetomar: String? = null

    private fun idDeModo(p: Pantalla): String? = when (p) {
        is Pantalla.Quest -> "quest"
        is Pantalla.Ascenso -> "ascenso"
        is Pantalla.Rogue -> "rogue"
        is Pantalla.Conquest -> "conquest"
        is Pantalla.Horda -> "horda"
        is Pantalla.Liga -> "liga"
        is Pantalla.Lute -> "lute"
        is Pantalla.Puzzles -> "puzzles"
        is Pantalla.Limitado -> "limitado." + p.tipo.name
        else -> null
    }

    /** ⚠️ Solo con el motor listo: `DraftRun` tira de el (ver `formatoActivo`). */
    private fun modoDeId(id: String): Pantalla? = when (id) {
        "quest" -> Pantalla.Quest
        "ascenso" -> Pantalla.Ascenso
        "rogue" -> Pantalla.Rogue
        "conquest" -> Pantalla.Conquest
        "horda" -> Pantalla.Horda
        "liga" -> Pantalla.Liga
        "lute" -> Pantalla.Lute
        "puzzles" -> Pantalla.Puzzles
        else -> forge.neo.draft.DraftRun.Kind.values()
            .firstOrNull { id == "limitado." + it.name }?.let { Pantalla.Limitado(it) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        // Aun cargando tras un cierre: lo que se iba a retomar sigue pendiente.
        val id = if (dondeEsta == Pantalla.Arranque) idARetomar else idDeModo(dondeEsta)
        outState.putString(GUARDA_MODO, id)
        outState.putString(GUARDA_RUN,
            if (dondeEsta == Pantalla.Arranque) runARetomar else forge.neo.android.ui.RetomarModo.dentro)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(ReplayReceiverActivity.EXTRA_FRP)?.let { frpPendiente = it }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // UNA SOLA VEZ (decision 820).  Si la app se abrio desde el instalador o
        // un navegador y luego se toca su icono, Android pone OTRA copia de esta
        // pantalla encima de la que habia: se veia el menu, con el duelo debajo.
        // La copia se quita y queda a la vista la de siempre.
        if (!isTaskRoot && intent?.action == android.content.Intent.ACTION_MAIN &&
            intent?.hasCategory(android.content.Intent.CATEGORY_LAUNCHER) == true) {
            finish()
            return
        }
        // Los textos de la interfaz, en el idioma del dispositivo hasta que el
        // motor diga el elegido (decision 139).
        forge.neo.android.ui.Traduccion.iniciar(this)
        // La carga ya en la orientacion de la app, antes del primer fotograma
        // (decision 429): el ajuste de verdad aun no se puede leer.
        forge.neo.android.ui.orientacionDeArranque(this)?.let { requestedOrientation = it }
        // El mando, si se enciende en Ajustes (decision 853).
        forge.neo.android.ui.Mando.enganchar(window) {
            // Si no hay nada que cerrar, nada: el Atras de Android minimizaria el juego.
            if (onBackPressedDispatcher.hasEnabledCallbacks()) onBackPressedDispatcher.onBackPressed()
        }
        aPantallaCompleta()
        // Los ganchos de prueba, si los hay.  Vienen apagados y solo se
        // encienden con un  adb  explicito: ver `Pruebas`.
        Pruebas.leerDe(intent, (applicationInfo.flags and
            android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0)
        sacarBarrasDePrueba()
        // Venimos del reinicio que pide volver a entrar en la Aventura (ver
        // AventuraActivity.abrir).  Solo en el primer onCreate: sin la
        // comprobacion, un onCreate posterior la abriria otra vez.
        abrirAventuraAlArrancar = savedInstanceState == null &&
            intent?.getBooleanExtra(
                forge.neo.android.aventura.AventuraActivity.EXTRA_ABRIR_AL_ARRANCAR, false,
            ) == true
        if (savedInstanceState == null) {
            intent?.getStringExtra(ReplayReceiverActivity.EXTRA_FRP)?.let { frpPendiente = it }
        }

        idARetomar = savedInstanceState?.getString(GUARDA_MODO)
        runARetomar = savedInstanceState?.getString(GUARDA_RUN)

        // Que el modo oscuro del movil no recoloree la app (decision 900).
        if (android.os.Build.VERSION.SDK_INT >= 29) window.decorView.isForceDarkAllowed = false
        setContent {
            // El arabe, de derecha a izquierda; con otro idioma no cambia nada
            // (decision 205, ver DireccionDelIdioma).
            NeoTheme(esconderBarras = ::esconderBarras) { DireccionDelIdioma {
            CompositionLocalProvider(forge.neo.android.ui.LocalDuenyoDePantalla provides duenyoDePantalla) {
                var estado by forge.neo.android.ui.recuerdaViva("app.estado") { mutableStateOf<EngineBoot.Estado>(EngineBoot.Estado.Parado) }
                // Toda la app en vertical si se ha pedido (decision 281).
                // ⚠️ SOLO CON EL MOTOR LISTO: leer los ajustes es leer
                // NeoSettings, que tira de ForgeConstants, y antes de que
                // EngineBoot ponga las rutas eso revienta su inicializacion
                // para todo el proceso (NoClassDefFoundError al arrancar).
                if (estado is EngineBoot.Estado.Listo) forge.neo.android.ui.OrientacionDeLaApp()
                val comprobaciones = remember { mutableStateListOf<ThreadProbe.Comprobacion>() }
                var pantalla by forge.neo.android.ui.recuerdaViva("app.pantalla") { mutableStateOf<Pantalla>(Pantalla.Arranque) }
                forge.neo.android.ui.Apunta({ pantalla }) { dondeEsta = it }
                // CON PARTIDA, LA PANTALLA NO SE APAGA SOLA (decision 763),
                // como en otros juegos: si se bloquea a mitad, Android puede
                // rehacer esta Activity y la mesa se queda por detras.  Solo
                // con partida: en los menus manda el reposo del sistema.
                val conPartida = forge.neo.android.engine.MatchHub.conPartida
                LaunchedEffect(conPartida) {
                    val f = android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                    if (conPartida) window.addFlags(f) else window.clearFlags(f)
                }

                var mazos by forge.neo.android.ui.recuerdaViva("app.mazos") { mutableStateOf<List<DeckLoader.DeckBrief>>(emptyList()) }
                var cargandoMazos by forge.neo.android.ui.recuerdaViva("app.cargandoMazos") { mutableStateOf(false) }
                var elegido by forge.neo.android.ui.recuerdaViva("app.elegido") { mutableStateOf<String?>(null) }
                var mostrarImportar by forge.neo.android.ui.recuerdaViva("app.mostrarImportar") { mutableStateOf(false) }
                // Los mazos de internet (decision 903), encima de la pantalla de mazos.
                var bajandoMazos by remember { mutableStateOf(false) }
                // Con que formato se esta jugando ahora mismo - Commander,
                // Estandar, Brawl...  Decide de que carpeta salen los mazos,
                // que dialecto usa la pantalla ("comandante" o "mazo") y con
                // que reglas arranca la partida.  Vive aqui y no en `Pantalla`
                // porque `Mazos` y `Editor` lo necesitan los dos.
                //
                // Empieza en null A PROPOSITO: `NeoFormat.COMMANDER` carga la
                // clase `NeoFormat`, y esta a su vez `GameType`, cuyo
                // constructor pide un texto a `Localizer` - que el motor
                // todavia no ha montado en este punto de la composicion
                // (`EngineBoot.arrancar` se dispara en el `LaunchedEffect` de
                // abajo, mas tarde).  Poner aqui `NeoFormat.COMMANDER` como
                // valor inicial tumbaba la app entera con un
                // NullPointerException en `GameType.<clinit>` antes de pintar
                // ni el arranque.  Solo se toca `NeoFormat` desde `onModo`,
                // que no puede ocurrir hasta que el menu esta en pantalla y
                // el motor, por tanto, ya esta listo.
                var formatoActivo by forge.neo.android.ui.recuerdaViva("app.formatoActivo") { mutableStateOf<NeoFormat?>(null) }

                // De donde se entro a la pantalla de mazos, para que "volver"
                // vuelva a donde estabas y no siempre al menu.  Un formato de
                // "Otros formatos" se elige desde su rejilla, y devolver al
                // menu obliga a recorrer dos pantallas para cambiar de idea.
                var desdeOtrosFormatos by forge.neo.android.ui.recuerdaViva("app.desdeOtrosFormatos") { mutableStateOf(false) }
                // REINICIAR LA PARTIDA SUELTA (itch.io, 16-11-2026; el escritorio
                // ya lo tenia en Escape): se concede y, cuando el match se cierra
                // (onFin), se vuelve a lanzar con LOS MISMOS asientos, rivales
                // incluidos, como el escritorio.  null = esta partida no se
                // reinicia (ver a la IA, Momir Basic).
                var relanzarSuelta by forge.neo.android.ui.recuerdaViva("app.relanzarSuelta") { mutableStateOf<(() -> Unit)?>(null) }
                var reiniciandoSuelta by forge.neo.android.ui.recuerdaViva("app.reiniciandoSuelta") { mutableStateOf(false) }

                // Lo que hay que decirle al jugador y que no cabe en un sitio
                // fijo.  Un solo aviso a la vez: dos carteles a la vez es como
                // se acaba tapando el que importaba.
                var aviso by forge.neo.android.ui.recuerdaViva("app.aviso") { mutableStateOf<String?>(null) }
                // Lo que paso al importar tus datos (decision 186): se queda
                // hasta "Aceptar", no como el aviso de 4 segundos.
                // Lo que no ha entrado de un mazo importado (decision 860): tambien
                // hasta "Aceptar".  En los 4 segundos no da tiempo a leer una
                // lista, y la pregunta de los dibujos lo tapaba.
                var mazoImportado by forge.neo.android.ui.recuerdaViva("app.mazoImportado") { mutableStateOf<String?>(null) }
                var resultadoImportacion by forge.neo.android.ui.recuerdaViva("app.resultadoImportacion") { mutableStateOf<String?>(null) }

                // CONTRA QUIEN SE JUEGA.  Vive aqui y no en la pantalla de
                // mazos porque tiene que sobrevivir a entrar y salir de ella:
                // quien ha pedido tres rivales no quiere volver a decirlo cada
                // vez que cambia de mazo.
                //
                // Se lee del MISMO fichero que el escritorio (`NeoSettings`,
                // claves `opponents` y `aiProfile`), asi que la aplicacion se
                // abre como la dejaste.
                // ⚠️ ARRANCA CON LOS VALORES DE FABRICA Y SE LEE DESPUES.
                //
                // `NeoSettings` parece inocente - es un `.properties` nuestro -
                // pero para saber DONDE esta ese fichero llama a
                // `ForgeConstants`, y esa clase no existe hasta que el motor ha
                // arrancado.  Leerlo aqui, en la composicion, revienta la
                // aplicacion entera con un `NoClassDefFoundError` **antes de
                // pintar nada**.
                //
                // Es exactamente la misma trampa que ya mordio con `NeoFormat`
                // y el `Localizer` (las trampas conocidas, paso 11): cualquier clase de
                // `forge.neo` puede arrastrar media instalacion de Forge detras.
                // La regla que queda: **nada de `forge.*` antes de que
                // `EngineBoot` diga que esta listo.**
                var ajusteRivales by forge.neo.android.ui.recuerdaViva("app.ajusteRivales") { mutableStateOf(AjusteDeRivales()) }
                var eligiendoRivales by forge.neo.android.ui.recuerdaViva("app.eligiendoRivales") { mutableStateOf(false) }
                // ELEGIR COMANDANTE para la proxima partida (decision 184).
                // De que mazo (su clave) se esta eligiendo comandante: el tuyo o
                // el de un rival.  null = dialogo cerrado.
                var comandantePara by forge.neo.android.ui.recuerdaViva("app.comandantePara") { mutableStateOf<String?>(null) }
                var comandanteDelMazo by forge.neo.android.ui.recuerdaViva("app.comandanteDelMazo") { mutableStateOf<String?>(null) }
                var hayComandanteQueElegir by forge.neo.android.ui.recuerdaViva("app.hayComandanteQueElegir") { mutableStateOf(false) }
                var refrescoComandante by forge.neo.android.ui.recuerdaViva("app.refrescoComandante") { mutableStateOf(0) }
                LaunchedEffect(elegido, formatoActivo, refrescoComandante) {
                    val clave = elegido
                    val f = formatoActivo
                    comandanteDelMazo = null
                    hayComandanteQueElegir = false
                    if (clave != null && f != null && forge.neo.android.engine.ComandantePuente.seOfrece(f)) {
                        forge.neo.android.engine.ComandantePuente.actual(clave, f) { quien ->
                            comandanteDelMazo = quien.joinToString(" + ") { it.nombre }.ifEmpty { null }
                        }
                        forge.neo.android.engine.ComandantePuente.hayEleccion(clave, f) {
                            hayComandanteQueElegir = it
                        }
                    }
                }

                // CUANTOS RIVALES SE PUEDEN PONER: de 1 a 3 en TODOS los
                // formatos, como en el escritorio (decision 331).  Cuantos hay
                // puestos se recuerda por formato: AjusteDeRivales.paraFormato.
                val maxRivales = AjusteDeRivales.MAXIMO

                // Arranca solo al abrir. Es la misma decision que NeoBoot en el
                // escritorio: la pantalla sale primero y el motor carga
                // detras, porque 19 s de nada es indistinguible de un arranque
                // que no ha funcionado.
                LaunchedEffect(Unit) {
                    EngineBoot.arrancar(this@MainActivity) { nuevo ->
                        estado = nuevo
                        // En cuanto el motor esta listo, la comprobacion de
                        // hilos se dispara sola: es lo que hemos venido a ver.
                        // Y con el motor en pie ya se puede leer nuestro
                        // fichero de ajustes: contra cuantos jugaste la ultima
                        // vez y con que IA.  Ver el comentario de ajusteRivales.
                        if (nuevo is EngineBoot.Estado.Listo) {
                            runCatching {
                                ajusteRivales = AjusteDeRivales(
                                    cuantos = forge.neo.NeoSettings
                                        .getInt(forge.neo.NeoSettings.OPPONENTS, 1)
                                        .coerceIn(1, AjusteDeRivales.MAXIMO),
                                    perfil = PerfilDeIA.deClave(
                                        forge.neo.NeoSettings
                                            .get(forge.neo.NeoSettings.AI_PROFILE, "Default")
                                    ),
                                )
                            }
                        }
                        // Si se acaba de importar (Ajustes -> Tus datos), decirlo.
                        if (nuevo is EngineBoot.Estado.Listo) {
                            forge.neo.android.engine.DatosPuente.textoDelResultado()?.let { resultadoImportacion = it }
                        }
                        // Nunca con una partida en marcha: esta pantalla vuelve a ella
                        // (decision 820) y la sonda usa los hilos del motor.
                        if (nuevo is EngineBoot.Estado.Listo && comprobaciones.isEmpty() && !MatchHub.hayPartidaViva()) {
                            ThreadProbe.comprobar { resultados ->
                                comprobaciones.clear()
                                comprobaciones.addAll(resultados)
                            }
                        }
                    }
                }

                /**
                 * ABRIR UN FORMATO: a su pantalla de mazos, o directo a la
                 * partida si se monta el mazo solo (Momir Basic, MoJhoSto).
                 *
                 * Un solo sitio y no dos, porque aqui llegan **dos caminos**:
                 * la casilla del menu y "Otros formatos".  Con la comprobacion
                 * repetida en cada uno, el dia que una de las dos se olvidara
                 * de `isAutoGenerated` se abriria una pantalla de mazos vacia
                 * para un formato que no tiene mazos.
                 */
                fun abrirFormato(formato: NeoFormat, desdeOtros: Boolean = false) {
                    desdeOtrosFormatos = desdeOtros
                    if (runCatching { formato.isAutoGenerated }.getOrDefault(false)) {
                        formatoActivo = formato
                        relanzarSuelta = null
                        pantalla = Pantalla.Mesa
                        MatchLauncher.jugarAutoGenerado(
                            formato,
                            ajusteRivales.paraFormato(formato).cuantos,
                            forge.neo.look.RivalSetup.perRival(ajusteRivales.perfil.clave),
                        ) { fallo ->
                            if (fallo != null) {
                                aviso = tr("La partida no arranc\u00f3.") + " " + fallo
                                pantalla = Pantalla.Menu
                            }
                        }
                        return
                    }
                    // Un formato nuevo no hereda la lista ni la seleccion del
                    // anterior: son mazos de otra carpeta.
                    formatoActivo = formato
                    mazos = emptyList()
                    elegido = null
                    pantalla = Pantalla.Mazos
                    cargandoMazos = true
                    // TUS MAZOS ANTES (decision 787): salen en cuanto estan, y
                    // los de Forge detras.  Mientras, `cargandoMazos` sigue
                    // puesto: la pantalla no deja jugar ni abrir los rivales
                    // (los "al azar" se sacan de la lista entera).  Si entre
                    // tanto has cambiado de formato, lo que llega no es tuyo.
                    DeckLoader.cargarMazos(
                        formato,
                        onTuyos = { if (formatoActivo == formato) mazos = it },
                    ) {
                        if (formatoActivo == formato) {
                            mazos = it
                            cargandoMazos = false
                        }
                    }
                }

                /**
                 * Vuelve a leer los mazos del formato activo, tras tocar las
                 * colecciones.  Con [seleccionar], ese queda elegido (el mazo
                 * recien movido, que cambia de clave al cambiar de sitio).
                 */
                fun recargarMazos(seleccionar: String?) {
                    val formato = formatoActivo ?: return
                    cargandoMazos = true
                    DeckLoader.cargarMazos(formato) {
                        mazos = it
                        cargandoMazos = false
                        if (seleccionar != null) elegido = seleccionar
                        else if (it.none { m -> m.clave == elegido }) elegido = null
                    }
                }

                // TU MAZO AL AZAR (decision 222), recordado por formato en el
                // mismo neo.properties y con la misma clave que el escritorio.
                var miAzar by remember(formatoActivo) {
                    mutableStateOf(formatoActivo?.let { f ->
                        runCatching { forge.neo.NeoSettings.get("deckRandom." + f.name, "") }
                            .getOrNull()?.ifBlank { null }
                    })
                }
                fun ponerMiAzar(clave: String?) {
                    if (miAzar == clave) return
                    miAzar = clave
                    val f = formatoActivo ?: return
                    runCatching {
                        forge.neo.NeoSettings.set("deckRandom." + f.name, clave ?: "")
                        forge.neo.NeoSettings.save()
                    }
                }
                // Uno de la lista que se pueda jugar en este formato, con su
                // comandante elegido; null si no hay ninguno.  Lo dice el motor.
                fun sortearMiMazo(lista: List<DeckLoader.DeckBrief>): DeckLoader.DeckBrief? {
                    val f = formatoActivo ?: return null
                    val df = f.gameType.deckFormat
                    return lista.shuffled().firstOrNull { b ->
                        val d = DeckLoader.deckDe(b.clave)?.let {
                            forge.neo.android.engine.ComandantePuente.aplicar(it, f)
                        }
                        d != null && runCatching { df.getDeckConformanceProblem(d) == null }.getOrDefault(false)
                    }
                }

                fun arrancarPartida(
                    elegidoMazo: DeckLoader.DeckBrief,
                    jugando: Boolean,
                    /** Los rivales ya generados (decision 597); null = aun no se ha mirado. */
                    generados: Map<Int, forge.deck.Deck>? = null,
                ) {
                    // CON LA LISTA A MEDIAS NO SE ARRANCA (decision 787): los
                    // rivales al azar saldrian solo de tus mazos.  La barra ya
                    // no deja; esto es por si algun camino se la salta.
                    if (cargandoMazos && generados == null) return
                    // Con el comandante elegido para esta partida, si hay (decision 184).
                    val mio = DeckLoader.deckDe(elegidoMazo.clave)?.let {
                        forge.neo.android.engine.ComandantePuente.aplicar(it, formatoActivo)
                    }
                    // UN MAZO ILEGAL NO SE JUEGA SIN QUERER (decision 470, como el
                    // escritorio): solo si lleva las reglas de la casa, y solo en
                    // estas partidas libres.  Antes Android no lo miraba nunca.
                    val fmt = formatoActivo
                    if (mio != null && fmt != null) {
                        val problema = runCatching { fmt.gameType.deckFormat.getDeckConformanceProblem(mio) }.getOrNull()
                        if (problema != null && !(fmt.allowsHouseRules() && forge.neo.deck.HouseRules.isOn(mio))) {
                            aviso = forge.neo.NeoText.get("home.summary.invalid", fmt.label, mio.name.orEmpty(),
                                forge.neo.deck.DeckProblem.translate(problema)) +
                                (if (fmt.allowsHouseRules()) "\n" + forge.neo.NeoText.get("home.houseRules.hint") else "")
                            return
                        }
                    }
                    // DUEL COMMANDER (decision 772): con su lista (Sol Ring) casi
                    // ningun mazo de fabrica es legal, y sin otro que el tuyo no
                    // habia partida.  Ahi los rivales al azar se generan, como en
                    // el lobby de Forge y en el escritorio, por el camino de los
                    // generados a mano (en el hilo del motor).
                    val pedidos = ajusteRivales.paraFormato(formatoActivo).mazosPedidos().let { p ->
                        if (fmt == forge.neo.match.NeoFormat.DUEL_COMMANDER && mazos.size < 2) {
                            p.map { it ?: DeckLoader.claveAzarDeLista(DeckLoader.LISTA_GENERADA) }
                        } else {
                            p
                        }
                    }
                    // Con todos los rivales generados (decision 597) no hace
                    // falta un segundo mazo: los suyos los monta el motor.
                    val todosGenerados = fmt != null && fmt.isCommanderStyle() &&
                        pedidos.isNotEmpty() && pedidos.all { DeckLoader.esGenerado(it) }
                    if (mio == null || (mazos.size < 2 && !todosGenerados)) {
                        aviso = tr("Hace falta un segundo mazo para montar la partida, y solo hay {0}.", mazos.size)
                        return
                    }
                    // RIVALES GENERADOS (decision 597): el motor les monta un
                    // mazo nuevo al empezar.  Lee el catalogo entero, asi que en
                    // el hilo del motor, con la mesa ya en "Repartiendo..." para
                    // que no parezca colgado; y luego se sigue por aqui.
                    if (generados == null && fmt != null && fmt.isCommanderStyle() &&
                        pedidos.any { DeckLoader.esGenerado(it) }) {
                        pantalla = Pantalla.Mesa
                        forge.neo.android.engine.MatchHub.marcarArrancando(true)
                        NeoThreads.onEngine {
                            val hechos = runCatching { DeckLoader.generarRivales(fmt, pedidos) }
                                .getOrDefault(emptyMap())
                            NeoThreads.runLater {
                                forge.neo.android.engine.MatchHub.marcarArrancando(false)
                                // Si mientras tanto ha salido de la mesa, no se arranca nada.
                                if (pantalla == Pantalla.Mesa) arrancarPartida(elegidoMazo, jugando, hechos)
                            }
                        }
                        return
                    }
                    // UNO, DOS O TRES RIVALES.  Los que no estan elegidos a
                    // mano los sortea `DeckLoader`, que ademas evita que dos
                    // rivales lleven el mismo mazo.
                    // RECORTADO AL FORMATO.  El ajuste se guarda uno solo para
                    // toda la aplicacion, asi que hay que preguntarle al formato
                    // a cuantos se juega: sin esto, pedir tres rivales en
                    // Commander y entrar despues en Estandar montaba un Estandar
                    // a cuatro.
                    val rivales = DeckLoader.mazosRivales(elegidoMazo.clave, pedidos, generados.orEmpty())
                    if (rivales.isEmpty()) {
                        aviso = tr("No hay mazos para los rivales.")
                        if (pantalla == Pantalla.Mesa) pantalla = Pantalla.Mazos
                        return
                    }
                    pantalla = Pantalla.Mesa
                    val alFallar: (String?) -> Unit = { fallo ->
                        if (fallo != null) {
                            aviso = tr("La partida no arranc\u00f3.") + " " + fallo
                            pantalla = Pantalla.Mazos
                        }
                    }
                    // Y los rivales, con el comandante elegido para su mazo, si hay.
                    val mazosDeRivales = rivales.map {
                        forge.neo.android.engine.ComandantePuente.aplicar(it, formatoActivo)
                    }
                    // BARAJADOS OTRA VEZ en cada partida, revancha incluida, si esta
                    // la casilla (decision 875).  Apagada, la misma lista de siempre.
                    fun asientosDeAhora(): List<forge.deck.Deck> = listOf(mio) + runCatching {
                        val f = formatoActivo!!
                        forge.neo.match.SeatShuffle.forGame(f, mazosDeRivales.size,
                            forge.neo.match.NeoTeams.fromSetting(forge.neo.NeoSettings.teams(f), mazosDeRivales.size),
                            mazosDeRivales)
                    }.getOrDefault(mazosDeRivales)
                    // Partida normal: cada rival con su IA si le pusiste una
                    // (decision 197).  Draft, sellado, Quest y Ascenso no pasan
                    // por aqui y siguen mandando sobre la suya.
                    val perfil = forge.neo.look.RivalSetup.perRival(ajusteRivales.perfil.clave)
                    val planechase = forge.neo.android.ui.Ajustes.leerBool(forge.neo.NeoSettings.PLANECHASE, false)
                    // Archenemy, y quien lo es (como el escritorio).
                    // Solo a cuatro (decision 330): es uno contra un equipo.
                    val archienemigo = if (rivales.size >= forge.neo.match.Archenemy.MIN_OPPONENTS &&
                        forge.neo.android.ui.Ajustes.leerBool(forge.neo.NeoSettings.ARCHENEMY, false))
                        forge.neo.match.Archenemy.Who.byId(
                            forge.neo.android.ui.Ajustes.leer(forge.neo.NeoSettings.ARCHENEMY_WHO, "me"))
                    else null
                    // Two-Headed Giant (decision 687): solo a cuatro, como el escritorio.
                    val dosCabezas = rivales.size == forge.neo.match.TwoHeadedGiant.OPPONENTS &&
                        forge.neo.android.ui.Ajustes.leerBool(forge.neo.NeoSettings.TWO_HEADED_GIANT, false)
                    val tinyA20 = forge.neo.android.ui.Ajustes.leerBool(forge.neo.NeoSettings.TINY_LIFE_20, false)
                    if (jugando) {
                        val formatoDeLaPartida = formatoActivo!!
                        val amable = forge.neo.android.ui.Ajustes.leerInt(forge.neo.match.FriendlyAttacks.SETTING, 0)
                        val partidas = runCatching { forge.neo.NeoSettings.bestOf(formatoDeLaPartida) }.getOrDefault(1)
                        fun lanzar() {
                            MatchLauncher.jugar(
                                asientosDeAhora(), formatoDeLaPartida, perfil,
                                // Al cerrarse: si se ha pedido reiniciar, otra
                                // vez lo mismo; si no, nada (no lleva marcador).
                                { _ ->
                                    // El record del mazo (decision 873).  Reiniciar a
                                    // medias no es perder: es empezar otra vez la misma.
                                    MatchLauncher.ultimaSuelta?.let { r ->
                                        if (!(reiniciandoSuelta && r.rendida)) runCatching {
                                            forge.neo.deck.DeckRecord.add(formatoDeLaPartida, mio.name, r.ganada)
                                        }
                                    }
                                    if (reiniciandoSuelta) {
                                        reiniciandoSuelta = false
                                        if (pantalla == Pantalla.Mesa) lanzar()
                                    }
                                },
                                planechase, archienemigo,
                                // Decision 398: el launcher solo lo usa en Commander.
                                amable = amable,
                                // Al mejor de 3 (decision 431), por formato, como el escritorio.
                                partidas = partidas,
                                suelta = true,
                                dosCabezas = dosCabezas,
                                tinyA20 = tinyA20,
                                onListo = alFallar,
                            )
                        }
                        relanzarSuelta = ::lanzar
                        reiniciandoSuelta = false
                        lanzar()
                    } else {
                        relanzarSuelta = null
                        MatchLauncher.observar(asientosDeAhora(), formatoActivo!!, perfil, planechase, archienemigo, dosCabezas, tinyA20, alFallar)
                    }
                }

                // ES LA PANTALLA LA QUE ES CORTA, no una de sus vistas.
                //
                // Se mide UNA vez y aqui arriba porque la decision vale para
                // todo lo que se pinta - la mesa, los dialogos y la ampliacion
                // de una carta -, y **los dialogos se pintan fuera de la
                // mesa**.  Medirlo dentro de TableScreen dejaba precisamente a
                // los dialogos creyendo que estaban en una tablet: el de
                // repartir se salia por abajo y se llevaba el Aceptar con el,
                // que es una partida bloqueada.  Ver LocalPantallaCorta.
                BoxWithConstraints(Modifier.fillMaxSize()) {
                CompositionLocalProvider(
                    LocalPantallaCorta provides (maxHeight.value < PANTALLA_CORTA_BAJO),
                    forge.neo.android.ui.LocalPantallaEstrecha provides
                        (maxWidth.value < forge.neo.android.ui.ANCHO_ESTRECHO),
                ) {
                Box(Modifier.fillMaxSize()) {
                    when (pantalla) {
                        is Pantalla.Arranque -> BootScreen(
                            estado = estado,
                            comprobaciones = comprobaciones,
                            onArrancar = {
                                comprobaciones.clear()
                                EngineBoot.arrancar(this@MainActivity) { estado = it }
                            },
                            onComprobarHilos = {
                                ThreadProbe.comprobar { resultados ->
                                    comprobaciones.clear()
                                    comprobaciones.addAll(resultados)
                                }
                            },
                            onProbarDialogo = { PromptProbe.probar { aviso = it } },
                            onEntrar = {
                                // LA PRIMERA VEZ, al tutorial (decision 478).
                                if (EngineBoot.primeraVez) {
                                    EngineBoot.primeraVez = false
                                    runCatching { forge.neo.tutorial.NeoTutorial.markSeen() }
                                    pantalla = Pantalla.Tutorial
                                } else {
                                    // Android cerro la app entera estando en un
                                    // modo (decision 843): se vuelve a el.
                                    val modo = idARetomar?.let { id -> runCatching { modoDeId(id) }.getOrNull() }
                                    if (modo != null) forge.neo.android.ui.RetomarModo.prepara(runARetomar)
                                    idARetomar = null
                                    runARetomar = null
                                    pantalla = modo ?: Pantalla.Menu
                                    // Las notas de la version nueva (decision 666).
                                    forge.neo.android.ui.NovedadesDelParche.mirar()
                                }
                            },
                        )

                        is Pantalla.Menu -> {
                            val listo = estado as? EngineBoot.Estado.Listo
                            if (listo == null) {
                                // No deberia pasar: al menu solo se llega desde
                                // el arranque terminado.  Si pasa se vuelve en
                                // vez de pintar un menu sin motor detras.  Va
                                // en un LaunchedEffect y no suelto porque
                                // cambiar estado DURANTE la composicion deja a
                                // Compose recomponiendo lo que acaba de leer.
                                LaunchedEffect(Unit) { pantalla = Pantalla.Arranque }
                            } else {
                                // LA AUTOPRUEBA DE LA AVENTURA entra sola en el
                                // modo en cuanto el motor esta listo, para que
                                // probarla sea UN comando y no cuatro toques.
                                // Apagada siempre salvo por adb (ver `Pruebas`).
                                // Y lo mismo al volver del reinicio que pide
                                // entrar otra vez (AventuraActivity.abrir).
                                // UNA REPETICION DE OTRA APP (decision 613): se
                                // importa (si ya estaba, la que habia) y se ve.
                                // Solo desde el menu: si llega en mitad de una
                                // partida, espera a que se vuelva a el.
                                LaunchedEffect(frpPendiente) {
                                    val ruta = frpPendiente ?: return@LaunchedEffect
                                    frpPendiente = null
                                    NeoThreads.onInput {
                                        val fichero = java.io.File(ruta)
                                        val r = runCatching { forge.neo.match.ReplayShare.importFile(fichero) }.getOrNull()
                                        runCatching { fichero.delete() }
                                        NeoThreads.runLater {
                                            android.widget.Toast.makeText(this@MainActivity,
                                                r?.message() ?: forge.neo.NeoText.get("replays.importFailed"),
                                                android.widget.Toast.LENGTH_LONG).show()
                                            pantalla = Pantalla.Repeticiones
                                            val e = r?.entry
                                            // Tambien "de otra version", como Ver: una
                                            // del PC siempre lo es aqui y se ve bien.
                                            if (e != null &&
                                                (r.outcome == forge.neo.match.ReplayShare.Outcome.ADDED ||
                                                    r.outcome == forge.neo.match.ReplayShare.Outcome.ALREADY)) {
                                                forge.neo.android.engine.Repeticiones.ver(e.file) { }
                                            }
                                        }
                                    }
                                }
                                LaunchedEffect(Unit) {
                                    if (Pruebas.sondaRogue) {
                                        Pruebas.sondaRogue = false
                                        forge.neo.android.engine.RogueProbe.correr()
                                    }
                                    if (Pruebas.sondaConquest) {
                                        Pruebas.sondaConquest = false
                                        forge.neo.android.engine.ConquestProbe.correr()
                                    }
                                    Pruebas.codigosDeDraft?.let { todos ->
                                        Pruebas.codigosDeDraft = null
                                        forge.neo.android.engine.NeoThreads.onEngine {
                                            java.io.File(filesDir, "draftseed.txt").writeText(todos.split(',').joinToString("") {
                                                it + "\n" + forge.neo.draft.DraftSeedCheck.fromCode(it, 0) + "\n"
                                            })
                                            android.util.Log.i("NeoDraftSeed", "escrito")
                                        }
                                    }
                                    if (Pruebas.abrirLiga) {
                                        Pruebas.abrirLiga = false
                                        pantalla = Pantalla.Liga
                                    }
                                    if (Pruebas.abrirLute) {
                                        Pruebas.abrirLute = false
                                        pantalla = Pantalla.Lute
                                    }
                                    if (Pruebas.abrirConquest) {
                                        Pruebas.abrirConquest = false
                                        pantalla = Pantalla.Conquest
                                    }
                                    if (Pruebas.abrirRogue) {
                                        Pruebas.abrirRogue = false
                                        pantalla = Pantalla.Rogue
                                    }
                                    if (Pruebas.autopruebaAventura != null || abrirAventuraAlArrancar) {
                                        abrirAventuraAlArrancar = false
                                        forge.neo.android.aventura.AventuraActivity
                                            .abrir(this@MainActivity)
                                    }
                                }
                                // ATRAS EN EL MENU: "SALIR DE NEO FORGE?" (decision 332).
                                //
                                // Desde Android 12, Atras en la pantalla raiz ya no
                                // cierra la aplicacion: la manda al fondo con todo
                                // vivo - el motor, sus hilos y el servicio del arte
                                // si estaba bajando -.  Un jugador lo reporto tal
                                // cual: *"whenever I exit the game it doesn't fully
                                // close itself and just continues in the
                                // background"*.  Ahora se pregunta, y Salir cierra
                                // de verdad ([salirDelTodo]).
                                //
                                // Va ANTES de HomeScreen a proposito: un BackHandler
                                // compuesto despues manda, asi que lo que el menu
                                // abra con el suyo se cierra primero.  Y no salta
                                // con nada de esta clase encima (carta ampliada,
                                // rivales, comandante, importar, un aviso).
                                var preguntarSalir by remember { mutableStateOf(false) }
                                // ENCENDIDO DE FABRICA desde la decision 768 (Ana,
                                // 02-12-2026: "me salgo de la aplicacion pero sigue
                                // sonando la musica").  En la 346 estaba apagado;
                                // sigue pudiendo apagarse en Ajustes.
                                val salirConAtras = remember { forge.neo.android.ui.Ajustes.leerBool(forge.neo.android.ui.Ajustes.EXIT_ON_BACK, true) }
                                BackHandler(
                                    enabled = salirConAtras && !preguntarSalir && Zoom.carta == null && aviso == null &&
                                        !eligiendoRivales && comandantePara == null && !mostrarImportar,
                                ) { preguntarSalir = true }
                                HomeScreen(
                                    resumen = listo.resumen,
                                    onAjustes = { pantalla = Pantalla.Ajustes },
                                    onPersonalizar = { pantalla = Pantalla.Personalizar },
                                    onModo = { modo ->
                                        val formato = formatoDe(modo)
                                        // Una sola fuente para "se puede o no":
                                        // la misma que pinta la tarjeta.  Con
                                        // dos, el dia que una diga que si y la
                                        // otra que no se entra a una pantalla
                                        // vacia.
                                        val noSePuede =
                                            modo.porQueNoSePuede(listo.resumen.carpetasQueFaltan)
                                        if (noSePuede != null) {
                                            aviso = modo.titulo + ": " + noSePuede
                                        } else if (modo == Modo.QUEST) {
                                            pantalla = Pantalla.Quest
                                        } else if (modo == Modo.AVENTURA) {
                                            // EL ADVENTURE DE FORGE, que no es
                                            // una pantalla de Compose sino otra
                                            // Activity entera: libGDX trae su
                                            // propio bucle de render (ver
                                            // AventuraActivity).
                                            // Y solo UNA vez por proceso:
                                            // la segunda reinicia (ver abrir).
                                            forge.neo.android.aventura.AventuraActivity
                                                .abrir(this@MainActivity)
                                        } else if (modo == Modo.ASCENSO) {
                                            pantalla = Pantalla.Ascenso
                                        } else if (modo == Modo.CONQUEST) {
                                            pantalla = Pantalla.Conquest
                                        } else if (modo == Modo.ROGUE) {
                                            pantalla = Pantalla.Rogue
                                        } else if (modo == Modo.LIGA) {
                                            pantalla = Pantalla.Liga
                                        } else if (modo == Modo.LUTE) {
                                            pantalla = Pantalla.Lute
                                        } else if (modo == Modo.HORDA) {
                                            pantalla = Pantalla.Horda
                                        } else if (modo == Modo.SELLADO) {
                                            pantalla = Pantalla.Limitado(
                                                forge.neo.draft.DraftRun.Kind.SEALED,
                                            )
                                        } else if (modo == Modo.TUTORIAL) {
                                            pantalla = Pantalla.Tutorial
                                        } else if (modo == Modo.PUZZLE) {
                                            pantalla = Pantalla.Puzzles
                                        } else if (modo == Modo.DRAFT) {
                                            pantalla = Pantalla.Limitado(
                                                forge.neo.draft.DraftRun.Kind.DRAFT,
                                            )
                                        } else if (modo == Modo.OTROS) {
                                            pantalla = Pantalla.OtrosFormatos
                                        } else if (modo == Modo.ENCICLOPEDIA) {
                                            pantalla = Pantalla.Enciclopedia
                                        } else if (modo == Modo.CARTAS) {
                                            pantalla = Pantalla.Creador
                                        } else if (modo == Modo.LOGROS) {
                                            pantalla = Pantalla.Logros
                                        } else if (modo == Modo.ESTADISTICAS) {
                                            pantalla = Pantalla.Estadisticas()
                                        } else if (modo == Modo.REPETICIONES) {
                                            pantalla = Pantalla.Repeticiones
                                        } else if (modo == Modo.ONLINE) {
                                            pantalla = Pantalla.Online
                                        } else if (formato == null) {
                                            aviso = modo.titulo + ": " + tr("sin pantalla todav\u00eda")
                                        } else {
                                            abrirFormato(formato)
                                        }
                                    },
                                )
                                if (preguntarSalir) {
                                    // Lo que se pierde, dicho: si el arte estaba
                                    // bajando, se para (lo bajado se queda).
                                    val bajando = forge.neo.android.engine.DescargaDeArte.estado is
                                        forge.neo.android.engine.DescargaDeArte.Estado.Bajando
                                    forge.neo.android.ui.Confirmacion(
                                        titulo = tr("\u00bfSalir de Neo Forge?"),
                                        detalle = if (bajando) {
                                            tr("La descarga del arte se para: lo ya bajado se queda.")
                                        } else {
                                            tr("Se cierra del todo, sin quedarse abierto en segundo plano.")
                                        },
                                        aceptar = tr("Salir"),
                                        onAceptar = {
                                            preguntarSalir = false
                                            salirDelTodo()
                                        },
                                        onCancelar = { preguntarSalir = false },
                                    )
                                    // Atras con la pregunta abierta es Cancelar.
                                    BackHandler { preguntarSalir = false }
                                }
                            }
                        }

                        is Pantalla.OtrosFormatos -> OtrosFormatosScreen(
                            onFormato = { abrirFormato(it, desdeOtros = true) },
                            onVolver = { pantalla = Pantalla.Menu },
                        )

                        is Pantalla.Enciclopedia -> forge.neo.android.ui.EnciclopediaScreen(
                            onVolver = { pantalla = Pantalla.Menu },
                        )

                        is Pantalla.Logros -> forge.neo.android.ui.LogrosScreen(
                            onVolver = { pantalla = Pantalla.Menu },
                        )

                        is Pantalla.Estadisticas -> forge.neo.android.ui.EstadisticasFlow(
                            mazo = (pantalla as Pantalla.Estadisticas).mazo,
                            onSalir = {
                                pantalla = if ((pantalla as? Pantalla.Estadisticas)?.mazo == null) Pantalla.Menu else Pantalla.Mazos
                            },
                        )

                        is Pantalla.Repeticiones -> forge.neo.android.ui.RepeticionesFlow(
                            onSalir = { pantalla = Pantalla.Menu },
                        )

                        is Pantalla.Online -> forge.neo.android.ui.OnlineFlow(
                            onSalir = { pantalla = Pantalla.Menu },
                        )

                        is Pantalla.Personalizar -> forge.neo.android.ui.PersonalizarScreen(
                            onVolver = { pantalla = Pantalla.Menu },
                        )

                        is Pantalla.Ajustes -> AjustesScreen(
                            onVolver = {
                                pantalla = Pantalla.Menu
                                // Lo que se acaba de cambiar puede afectar a la
                                // proxima partida, asi que se relee ya: el
                                // numero de rivales y el perfil de IA viven en
                                // el mismo fichero.
                                runCatching {
                                    ajusteRivales = AjusteDeRivales(
                                        cuantos = forge.neo.NeoSettings
                                            .getInt(forge.neo.NeoSettings.OPPONENTS, 1)
                                            .coerceIn(1, AjusteDeRivales.MAXIMO),
                                        perfil = PerfilDeIA.deClave(
                                            forge.neo.NeoSettings
                                                .get(forge.neo.NeoSettings.AI_PROFILE, "Default")
                                        ),
                                    )
                                }
                            },
                        )

                        is Pantalla.Mazos -> DeckPickerScreen(
                            mazos = mazos,
                            cargando = cargandoMazos,
                            elegido = elegido,
                            usaComandante = formatoActivo!!.isCommanderStyle(),
                            tituloFormato = formatoActivo!!.label,
                            // Formato y expansion (decision 325): lo decide el jar.
                            filtrosDeEpoca = DeckLoader.conEpocas,
                            onLegalesEn = { f, cb -> DeckLoader.legalesEn(f, cb) },
                            onElegir = { elegido = it.clave; ponerMiAzar(null) },
                            // TU MAZO AL AZAR (decision 222): de la lista que
                            // estabas viendo, sorteado al darle a Jugar.
                            alAzar = miAzar,
                            onAlAzar = { ponerMiAzar(it) },
                            onJugarAlAzar = { lista, jugando ->
                                val toca = sortearMiMazo(lista)
                                if (toca == null) {
                                    aviso = tr("Ninguno de esos mazos se puede jugar en este formato.")
                                } else {
                                    android.util.Log.i("NeoMazos", "mazo al azar: " + toca.nombre)
                                    arrancarPartida(toca, jugando)
                                }
                            },
                            // Jugar y mirar son la MISMA partida con un asiento
                            // distinto: un solo sitio la monta y el booleano es
                            // lo unico que cambia.  Dos caminos separados es
                            // como acaban jugandose con ajustes distintos.
                            onJugar = { m -> arrancarPartida(m, true) },
                            onMirar = { m -> arrancarPartida(m, false) },
                            ajusteRivales = ajusteRivales.paraFormato(formatoActivo),
                            maxRivales = maxRivales,
                            onAbrirRivales = { eligiendoRivales = true },
                            comandante = comandanteDelMazo,
                            hayComandante = hayComandanteQueElegir,
                            onComandante = if (forge.neo.android.engine.ComandantePuente.seOfrece(formatoActivo)) {
                                { comandantePara = elegido }
                            } else null,
                            onVolver = {
                                pantalla = if (desdeOtrosFormatos) {
                                    Pantalla.OtrosFormatos
                                } else {
                                    Pantalla.Menu
                                }
                            },
                            onNuevoMazo = { pantalla = Pantalla.Editor(null, tr("Mazo nuevo")) },
                            onImportar = { mostrarImportar = true },
                            onBajarMazos = if (forge.neo.deck.NetDecks.isSupported(formatoActivo!!.gameType)) {
                                { bajandoMazos = true }
                            } else null,
                            onEditar = { m -> pantalla = Pantalla.Editor(m.clave, m.nombre) },
                            // LAS COLECCIONES (escritorio, 27-09-2026): cada
                            // operacion va por ColeccionesBridge y, si sale
                            // bien, se recarga la lista para que se vea ya.
                            colecciones = forge.neo.android.engine.DeckLoader.colecciones,
                            admiteColecciones = forge.neo.deck.DeckCollections
                                .isSupported(formatoActivo!!),
                            onNuevoMazoEn = { col ->
                                pantalla = Pantalla.Editor(null, tr("Mazo nuevo"), col)
                            },
                            onCrearColeccion = { nombre, listo ->
                                forge.neo.android.engine.ColeccionesBridge
                                    .crear(formatoActivo!!, nombre) { e ->
                                        if (e == null) recargarMazos(null)
                                        listo(e)
                                    }
                            },
                            onRenombrarColeccion = { de, a, listo ->
                                forge.neo.android.engine.ColeccionesBridge
                                    .renombrar(formatoActivo!!, de, a) { e ->
                                        if (e == null) recargarMazos(null)
                                        listo(e)
                                    }
                            },
                            onBorrarColeccion = { nombre, listo ->
                                forge.neo.android.engine.ColeccionesBridge
                                    .borrar(formatoActivo!!, nombre) { e ->
                                        recargarMazos(null)
                                        listo(e)
                                    }
                            },
                            onMover = { m, destino, listo ->
                                forge.neo.android.engine.ColeccionesBridge
                                    .mover(formatoActivo!!, m.clave, destino) { e, nueva ->
                                        if (e == null) recargarMazos(nueva)
                                        listo(e)
                                    }
                            },
                            onRenombrarMazo = { m, nombre, listo ->
                                forge.neo.android.engine.ColeccionesBridge
                                    .renombrarMazo(formatoActivo!!, m.clave, nombre) { e, nueva ->
                                        if (e == null) recargarMazos(nueva)
                                        listo(e)
                                    }
                            },
                            onDuplicarMazo = { m, nombre, listo ->
                                forge.neo.android.engine.ColeccionesBridge
                                    .duplicarMazo(formatoActivo!!, m.clave, nombre) { e, nueva ->
                                        if (e == null) recargarMazos(nueva)
                                        listo(e)
                                    }
                            },
                            onEstadisticas = { m ->
                                pantalla = Pantalla.Estadisticas(
                                    forge.neo.stats.DeckIdentity.of(DeckLoader.deckDe(m.clave), formatoActivo!!.name))
                            },
                            onNombreDeCopia = { m, listo ->
                                forge.neo.android.engine.ColeccionesBridge
                                    .nombreDeCopia(formatoActivo!!, m.clave, listo)
                            },
                            onNotasDe = { m, listo ->
                                forge.neo.android.engine.ColeccionesBridge.notasDe(m.clave, listo)
                            },
                            onGuardarNotas = { m, texto, listo ->
                                forge.neo.android.engine.ColeccionesBridge
                                    .guardarNotas(formatoActivo!!, m.clave, texto, listo)
                            },
                        )

                        is Pantalla.Editor -> {
                            val destino = pantalla as Pantalla.Editor
                            DeckEditorScreen(
                                abrir = { onListo ->
                                    if (destino.clave == null) {
                                        DeckEditorBridge.abrirNuevo(
                                            formatoActivo!!, destino.nombreNuevo,
                                            destino.coleccion, onListo,
                                        )
                                    } else {
                                        DeckEditorBridge.abrirExistente(
                                            formatoActivo!!, destino.clave, onListo,
                                        )
                                    }
                                },
                                clave = destino.clave,
                                onVolver = { pantalla = Pantalla.Mazos },
                                onGuardado = { claveGuardada ->
                                    cargandoMazos = true
                                    DeckLoader.cargarMazos(formatoActivo!!) {
                                        mazos = it
                                        cargandoMazos = false
                                        elegido = claveGuardada
                                    }
                                    pantalla = Pantalla.Mazos
                                },
                                // Distinto de "volver": un mazo borrado tiene que
                                // desaparecer de la lista, no solo dejar de verse
                                // hasta el proximo reinicio.
                                onBorrado = {
                                    elegido = null
                                    cargandoMazos = true
                                    DeckLoader.cargarMazos(formatoActivo!!) {
                                        mazos = it
                                        cargandoMazos = false
                                    }
                                    pantalla = Pantalla.Mazos
                                },
                            )
                        }

                        is Pantalla.Mesa -> TableScreen(
                            mesa = MatchHub.mesa,
                            arrancando = MatchHub.arrancando,
                            onSalir = {
                                relanzarSuelta = null
                                reiniciandoSuelta = false
                                MatchHub.abandonar()
                                // Momir Basic y MoJhoSto no tienen pantalla de
                                // mazos (se montan solos): volver ahi era una
                                // lista vacia.  Se vuelve a donde se eligieron,
                                // como en el escritorio (decision 172).
                                val sinMazos = runCatching {
                                    formatoActivo?.isAutoGenerated == true
                                }.getOrDefault(false)
                                pantalla = when {
                                    !sinMazos -> Pantalla.Mazos
                                    desdeOtrosFormatos -> Pantalla.OtrosFormatos
                                    else -> Pantalla.Menu
                                }
                            },
                            // Los cuatro gestos que hablan con el motor.  Van
                            // por MatchHub, que los mete en el hilo de ENTRADA:
                            // desde Compose no se llama al motor jamas (regla 2
                            // de la seccion 6).
                            onTocarCarta = { MatchHub.tocarCarta(it) },
                            onTocarJugador = { MatchHub.tocarJugador(it) },
                            onOk = { MatchHub.pulsarOk() },
                            onCancelar = { MatchHub.pulsarCancelar() },
                            // Mirar una zona NO le dice nada al motor: solo
                            // cambia lo que trae el proximo retrato.  Por eso
                            // no pasa por el hilo de ENTRADA como los cuatro
                            // gestos de arriba.
                            onAbrirZona = { jugador, zona -> MatchHub.abrirZona(jugador, zona) },
                            onCerrarZona = { MatchHub.cerrarZona() },
                            onCerrarZonaDelMotor = { MatchHub.cerrarZonaDelMotor() },
                            onVerZonaDelMotor = { MatchHub.verZonaDelMotor(it) },
                            onFijarParadas = { mias, rival -> MatchHub.fijarParadas(mias, rival) },
                            onRecordarPila = { llave, que -> MatchHub.recordarDePila(llave, que) },
                            // Las paradas de fase tampoco son un gesto de
                            // partida: cambian lo que el motor CONTESTARA la
                            // proxima vez que pregunte si puede saltarse una
                            // fase, no lo que hace ahora.
                            onAlternarParada = { MatchHub.alternarParada(it) },
                            onAlternarRegistro = { MatchHub.alternarRegistro() },
                            onVerRival = { MatchHub.verRival(it) },
                            // Reiniciar (itch.io, 16-11-2026): solo la partida
                            // suelta que juegas tu, y nunca con una repeticion.
                            onReiniciar = relanzarSuelta?.let {
                                {
                                    if (!reiniciandoSuelta) {
                                        reiniciandoSuelta = true
                                        MatchHub.reiniciando = true
                                        MatchHub.abandonar()
                                    }
                                }
                            },
                            reiniciarEsPartida = true,
                        )

                        // Las dos campanas.  Cada una se lleva su navegacion:
                        // desde aqui solo se entra y se sale.
                        is Pantalla.Quest -> QuestFlow(
                            onSalir = { pantalla = Pantalla.Menu },
                            onAviso = { aviso = it },
                        )

                        is Pantalla.Ascenso -> AscentFlow(
                            onSalir = { pantalla = Pantalla.Menu },
                            onAviso = { aviso = it },
                        )

                        is Pantalla.Creador -> forge.neo.android.ui.CreadorFlow(
                            onSalir = { pantalla = Pantalla.Menu },
                            onAviso = { aviso = it },
                        )

                        is Pantalla.Horda -> forge.neo.android.ui.HordaFlow(
                            onSalir = { pantalla = Pantalla.Menu },
                            onAviso = { aviso = it },
                        )

                        is Pantalla.Rogue -> forge.neo.android.ui.RogueFlow(
                            onSalir = { pantalla = Pantalla.Menu },
                            onAviso = { aviso = it },
                        )

                        is Pantalla.Liga -> forge.neo.android.ui.LigaFlow(onSalir = { pantalla = Pantalla.Menu })
                        is Pantalla.Lute -> forge.neo.android.ui.LuteFlow(onSalir = { pantalla = Pantalla.Menu })

                        is Pantalla.Conquest -> forge.neo.android.ui.ConquestFlow(
                            onSalir = { pantalla = Pantalla.Menu },
                        )

                        is Pantalla.Puzzles -> PuzzleFlow(
                            onSalir = { pantalla = Pantalla.Menu },
                            onAviso = { aviso = it },
                        )

                        is Pantalla.Tutorial -> forge.neo.android.ui.TutorialFlow(
                            onSalir = { pantalla = Pantalla.Menu },
                            onAviso = { aviso = it },
                        )

                        is Pantalla.Limitado -> LimitadoFlow(
                            tipo = (pantalla as Pantalla.Limitado).tipo,
                            onSalir = { pantalla = Pantalla.Menu },
                            onAviso = { aviso = it },
                        )
                    }

                    // Lo mismo para un importado y para uno de internet.
                    fun entrar(ok: forge.neo.android.engine.DeckImportBridge.Resultado.Ok) {
                                mazos = ok.mazos
                                elegido = ok.clave
                                // Y sin "Al azar" (decision 902): si no, Jugar sacaba otro.
                                ponerMiAzar(null)
                                // Lo que no vale se dice con nombre y motivo: el
                                // mazo esta guardado, pero no se puede jugar
                                // hasta quitarlo en el editor (decision 614).
                                val partes = ArrayList<String>()
                                if (ok.ilegales.isNotEmpty()) {
                                    partes += tr("Importado, pero estas cartas no valen en {0}. El mazo está guardado, pero no se podrá jugar hasta quitarlas en el editor:", formatoActivo!!.label) +
                                        "\n" + ok.ilegales.take(10).joinToString("\n") { "  " + it } +
                                        (if (ok.ilegales.size > 10) "\n  " + tr("y {0} más", ok.ilegales.size - 10) else "")
                                }
                                if (ok.desconocidas.isNotEmpty()) {
                                    partes += tr("Importado, pero no se han reconocido {0} cartas.", ok.desconocidas.size) +
                                        "\n" + ok.desconocidas.take(10).joinToString("\n") { "  " + it }
                                }
                                if (partes.isNotEmpty()) mazoImportado = partes.joinToString("\n\n")
                    }
                    if (mostrarImportar) {
                        ImportDialog(
                            formato = formatoActivo!!,
                            onCerrar = { mostrarImportar = false },
                            onImportado = { ok -> mostrarImportar = false; entrar(ok) },
                        )
                    }
                    if (bajandoMazos) {
                        forge.neo.android.ui.MazosDeInternetScreen(
                            formato = formatoActivo!!,
                            onVolver = { bajandoMazos = false },
                            onAnyadido = { ok -> bajandoMazos = false; entrar(ok) },
                        )
                    }

                    // Dos fuentes de avisos y un solo cartel: el nuestro y
                    // el del motor (message/showErrorDialog).  El del motor
                    // manda, porque suele decir por que se ha parado algo.
                    // CONTRA QUIEN JUEGAS.  Por encima de la pantalla de
                    // mazos y por debajo de la ampliacion de carta, que es lo
                    // que se hace DESDE aqui al elegir el mazo de un rival.
                    if (eligiendoRivales) {
                        RivalesDialog(
                            ajuste = ajusteRivales.paraFormato(formatoActivo),
                            mazos = mazos,
                            miMazo = elegido,
                            maxRivales = maxRivales,
                            formato = formatoActivo,
                            onCambiar = { nuevo ->
                                ajusteRivales = nuevo
                                // Se guarda al cambiarlo y no al jugar: si la
                                // aplicacion se cierra por el camino, lo que
                                // acabas de elegir sigue ahi.
                                runCatching {
                                    // Por formato, como el escritorio (decision 331).
                                    val f = formatoActivo
                                    if (f != null) {
                                        forge.neo.NeoSettings.setOpponents(f, nuevo.cuantos)
                                        // El mazo de cada rival, por formato (decision 400).
                                        for (i in 0 until AjusteDeRivales.MAXIMO) {
                                            forge.neo.NeoSettings.setRivalDeck(f, i, nuevo.mazos.getOrNull(i))
                                        }
                                    } else {
                                        forge.neo.NeoSettings.setInt(
                                            forge.neo.NeoSettings.OPPONENTS, nuevo.cuantos,
                                        )
                                    }
                                    forge.neo.NeoSettings.set(
                                        forge.neo.NeoSettings.AI_PROFILE, nuevo.perfil.clave,
                                    )
                                    forge.neo.NeoSettings.save()
                                }
                            },
                            onCerrar = { eligiendoRivales = false },
                            onComandante = if (forge.neo.android.engine.ComandantePuente.seOfrece(formatoActivo)) {
                                { clave -> comandantePara = clave }
                            } else null,
                        )
                    }
                    // CON QUE COMANDANTE (decision 184).  En el mismo sitio que
                    // el de rivales, y por lo mismo: se amplian cartas desde dentro.
                    val claveComandante = comandantePara
                    val formatoComandante = formatoActivo
                    if (claveComandante != null && formatoComandante != null) {
                        ComandanteDialog(
                            clave = claveComandante,
                            nombreMazo = mazos.firstOrNull { it.clave == claveComandante }?.nombre.orEmpty(),
                            formato = formatoComandante,
                            onElegido = {
                                comandantePara = null
                                refrescoComandante++
                            },
                            onCerrar = { comandantePara = null },
                        )
                    }

                    mazoImportado?.let { texto ->
                        forge.neo.android.ui.ResultadoDeImportacion(texto, tr("Mazo importado")) { mazoImportado = null }
                    }

                    resultadoImportacion?.let { texto ->
                        forge.neo.android.ui.ResultadoDeImportacion(texto) { resultadoImportacion = null }
                    }

                    // Los dibujos propios de un mazo de Archidekt (decision
                    // 860): se importa desde aqui y desde el editor.
                    forge.neo.android.ui.DibujosDelMazo.Pregunta { aviso = it }

                    Aviso(MatchHub.aviso ?: aviso) {
                        MatchHub.cerrarAviso()
                        aviso = null
                    }

                    // EL FALLO QUE NO SE VA SOLO (decision 326): la Aventura
                    // cerrada por un fallo, o una partida parada.  Encima del
                    // aviso y de la mesa: se queda hasta que se cierra.
                    forge.neo.android.engine.RegistroDeFallos.pendiente?.let { f ->
                        val enAventura = f.donde == forge.neo.android.engine.RegistroDeFallos.Donde.AVENTURA
                        forge.neo.android.ui.DialogoDeFallo(
                            fallo = f,
                            onReintentar = if (enAventura) {
                                {
                                    forge.neo.android.engine.RegistroDeFallos.cerrar()
                                    forge.neo.android.aventura.AventuraActivity.abrir(this@MainActivity)
                                }
                            } else null,
                            onSalir = if (!enAventura && MatchHub.hayPartidaViva()) {
                                {
                                    forge.neo.android.engine.RegistroDeFallos.cerrar()
                                    MatchHub.abandonar()
                                }
                            } else null,
                            onCerrar = { forge.neo.android.engine.RegistroDeFallos.cerrar() },
                        )
                    }

                    // LAS NOTAS DE LA VERSION NUEVA, con apoyar el proyecto
                    // (decision 666).  Encima de todo, como el fallo.
                    forge.neo.android.ui.NovedadesDelParche.pendiente?.let { (v, n) ->
                        forge.neo.android.ui.NovedadesDelParche.Dialogo(v, n)
                    }

                    // EL DIALOGO DE ELEGIR VA AQUI ARRIBA, no dentro de la mesa.
                    //
                    // Encima de todo porque es lo unico que hay un hilo del
                    // motor esperando; y FUERA de TableScreen porque el motor
                    // pregunta cosas ANTES de que exista una mesa que pintar
                    // (quien empieza, el mulligan) y una pregunta que no se
                    // puede pintar es un cuelgue, no un dialogo perdido.
                    PromptDialog(MatchHub.pregunta, MatchHub.mirandoMesa, { MatchHub.mirarMesa(it) }) { MatchHub.responder(it) }

                    // Y la carta ampliada ENCIMA del dialogo: se amplia desde
                    // dentro de el ("elige tres de estas veinte"), asi que si
                    // fuera al reves la ampliacion saldria debajo de lo que la
                    // ha pedido.
                    // El fantasma de la carta que se arrastra.  Encima de la
                    // mesa y debajo del dialogo: mientras arrastras no puede
                    // haber una pregunta abierta, pero si puede haber llegado
                    // un aviso.
                    ArrastreOverlay(MatchHub.mesa)

                    CardZoomOverlay()
                    BackHandler(enabled = Zoom.carta != null) { Zoom.cerrar() }

                    // HOT SEAT (decision 221): la cortina al pasar el movil, por
                    // encima de todo - tambien del dialogo, que espera debajo.
                    MatchHub.mesa?.cortina?.let { quien ->
                        CortinaHotSeat(quien) { MatchHub.quitarCortina() }
                    }

                    // EL BOTON DE ATRAS DEL SISTEMA, que hasta ahora no hacia
                    // nada en estas pantallas: **cerraba la aplicacion**.
                    //
                    // Con la carta ampliada abierta manda el manejador de
                    // arriba; con un dialogo encima, el suyo.  Aqui solo se
                    // atiende la navegacion de verdad, y solo donde hay un
                    // sitio al que volver: desde el menu SI se sale, que es lo
                    // que un usuario de Android espera de la pantalla raiz.
                    //
                    // Las campanas (Quest, Ascenso, Limitado, Puzzles) llevan
                    // el suyo dentro, porque son las que saben por que pantalla
                    // van; este solo cubre lo que decide esta clase.
                    BackHandler(
                        enabled = Zoom.carta == null && !eligiendoRivales && comandantePara == null && !mostrarImportar && !bajandoMazos &&
                            (pantalla is Pantalla.Mazos || pantalla is Pantalla.Ajustes ||
                                pantalla is Pantalla.OtrosFormatos || pantalla is Pantalla.Logros),
                    ) {
                        pantalla = when (pantalla) {
                            is Pantalla.Mazos ->
                                if (desdeOtrosFormatos) Pantalla.OtrosFormatos else Pantalla.Menu
                            else -> Pantalla.Menu
                        }
                    }
                }
                }
                }
            }
            }
            } // NeoTheme (la de arriba cierra DireccionDelIdioma)
        }
    }

    // LA MUSICA SE CALLA CON LA APLICACION FUERA DE LA VISTA.  Sin esto seguia
    // sonando con la pantalla apagada o en otra aplicacion, que en un movil es
    // lo primero que hace desinstalar algo.  Antes del arranque no hace nada:
    // `Musica` mira de quien es la plataforma antes de tocar el motor.
    override fun onStart() {
        super.onStart()
        forge.neo.android.engine.Musica.reanudar()
    }

    override fun onStop() {
        forge.neo.android.engine.Musica.pausar()
        super.onStop()
    }

    /**
     * SALIR DE VERDAD, con el "Salir" del dialogo de Atras en el menu
     * (decision 332).
     *
     * `finish()` no basta: el proceso sigue vivo con el motor de Forge cargado y
     * sus hilos, y si el arte estaba bajando, su servicio en primer plano lo
     * mantiene encendido.  Asi que se para la descarga (lo bajado se queda), se
     * calla la musica, se quita la tarea de recientes y se termina el proceso.
     * Lo del jugador ya esta en disco: ajustes, mazos y partidas se guardan al
     * cambiar, no al salir.  El margen es para que la parada de la descarga
     * (que va por el hilo de interfaz) y una escritura de ajustes recien pedida
     * terminen antes.
     */
    private fun salirDelTodo() {
        runCatching { forge.neo.android.engine.DescargaDeArte.parar() }
        runCatching { forge.neo.android.engine.Musica.pausar() }
        finishAndRemoveTask()
        window.decorView.postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 400)
    }

    /**
     * Sin barra de estado ni barra de navegacion.
     *
     * No es por quedar bonito: la mesa reparte el alto entre los jugadores y
     * cada franja cuenta, pero sobre todo la barra de estado se comia el
     * "Turno N" de la cabecera - el reloj del sistema quedaba encima del
     * numero. Las barras siguen ahi: se sacan deslizando desde el borde.
     *
     * Se hace en la Activity y no por tema porque asi vale tambien para las
     * pantallas de antes de la partida, que tampoco tienen nada que hacer con
     * la hora del sistema en medio.
     */
    private fun aPantallaCompleta() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        esconderBarras()
    }

    /**
     * Gancho de prueba (decision 410): a los 8 s se sacan las barras, como hace
     * el teclado en un Android de antes del 11.  Despues de `Pruebas.leerDe`:
     * antes, el gancho todavia no esta leido.
     */
    private fun sacarBarrasDePrueba() {
        if (Pruebas.barrasDePrueba == null) return
        window.decorView.postDelayed({
            barrasDePruebaFuera = true
            WindowCompat.getInsetsController(window, window.decorView)
                .show(WindowInsetsCompat.Type.systemBars())
        }, 8000)
    }

    /**
     * Esconde las barras.  **No basta con hacerlo una vez** (decision 410): en
     * un Android de antes del 11 el teclado, un dialogo o volver de otra
     * aplicacion borran la orden, y en una tablet se quedaban encima de los
     * menus.  Por eso tambien al recuperar el foco, y desde la raiz de la
     * interfaz cuando vuelven solas (`NeoTheme`, `margenDeBarras`).  Si ya
     * estan escondidas no hace nada.
     */
    private fun esconderBarras() {
        // "tercas": un movil que no hace caso, para probar el paso 2.
        if (barrasDePruebaFuera && Pruebas.barrasDePrueba == "tercas") return
        WindowCompat.getInsetsController(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }

    private var barrasDePruebaFuera = false

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) esconderBarras()
    }

    private companion object {
        /** Lo que sobrevive a que Android cierre la app entera (decision 843). */
        const val GUARDA_MODO = "neo.modo"
        const val GUARDA_RUN = "neo.run"
    }
}
