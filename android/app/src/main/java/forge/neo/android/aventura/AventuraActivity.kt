package forge.neo.android.aventura

import forge.neo.android.ui.tr
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.FrameLayout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ComposeView
import com.badlogic.gdx.ApplicationListener
import com.badlogic.gdx.backends.android.AndroidApplication
import com.badlogic.gdx.backends.android.AndroidApplicationConfiguration
import forge.neo.android.engine.DeckEditorBridge
import forge.neo.android.engine.EngineBoot
import forge.neo.android.engine.MatchHub
import forge.neo.android.ui.ArrastreOverlay
import forge.neo.android.ui.CardZoomOverlay
import forge.neo.android.ui.Zoom
import androidx.activity.compose.BackHandler
import forge.neo.android.ui.DeckEditorScreen
import forge.neo.android.ui.NeoTheme
import forge.neo.android.ui.PromptDialog
import forge.neo.android.ui.TableScreen

/**
 * LA VENTANA DE LIBGDX, Y NUESTRAS PANTALLAS ENCIMA.
 *
 * ## Por que una Activity aparte del menu
 *
 * libGDX **no es una vista**: es una aplicacion entera con su bucle de render,
 * su hilo y su ciclo de vida, y `Gdx.app`, `Gdx.gl` y `Gdx.files` son estado
 * **estatico** que se monta al crearla y se desmonta al destruirla.  Metida
 * dentro de `MainActivity` habria que decidir en cada `onPause` de quien es el
 * turno; asi lo decide el sistema.  Es la decision 1 de la seccion 9 de
 * las notas de diseño.
 *
 * ## Y por que la MESA no abre una tercera Activity
 *
 * Porque una `AndroidApplication` **para su hilo de render al perder el foco**,
 * y durante un duelo hay codigo del Adventure esperando tareas en ese hilo (ver
 * [RutaGuiBase]).  Con la mesa en otra Activity, esas tareas no se ejecutarian
 * nunca: un cuelgue, no un error.  Es la trampa 5 de la seccion 6 de
 * las notas de diseño, y se esquiva por disenyo - **la mesa se pinta ENCIMA**, en la
 * misma Activity, sobre la vista de libGDX que sigue viva debajo.
 *
 * Asi que aqui hay dos capas:
 *
 * ```
 *   +--------------------------------------+
 *   |  ComposeView   (mesa / editor)       |  <- GONE mientras se camina
 *   +--------------------------------------+
 *   |  vista de libGDX   (el mapa)         |  <- siempre viva
 *   +--------------------------------------+
 * ```
 */
class AventuraActivity : AndroidApplication() {

    /** Lo que hay pintado encima del mapa ahora mismo. */
    private sealed interface Encima {
        data object Nada : Encima
        data class Mesa(val enemigo: String) : Encima
        data class Editor(val alCerrar: () -> Unit) : Encima
        data class Comandante(
            val eleccion: MazoInicialAventura.Eleccion,
            val onElegido: (forge.item.PaperCard) -> Unit,
        ) : Encima
    }

    // El Atras "de verdad" (el del sistema) solo se llama cuando ninguna
    // pantalla de Compose se ha quedado con el gesto.
    private val soporte = SoporteCompose { atrasDelSistema() }
    private var capaCompose: ComposeView? = null
    /** La vista de libGDX: al quitar nuestra capa se le devuelve el foco (decision 243). */
    private var vistaDelMapa: View? = null
    private var queHayEncima by mutableStateOf<Encima>(Encima.Nada)
    private var adaptador: AdaptadorAndroid? = null
    /** La orientacion que se pidio en onCreate (decision 293). */
    private var enVertical = false
    /** Poner el mapa en pantalla, si aun espera a que acabe el giro (decision 359). */
    private var mapaPendiente: (() -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Si Android rehace la app directamente aqui (proceso muerto con la
        // Aventura delante), MainActivity no ha pasado y los textos no tendrian
        // de donde leer: saldria todo en castellano (decision 304).
        forge.neo.android.ui.Traduccion.iniciar(this)
        soporte.alCrear(savedInstanceState)
        // El mando (decision 853): nuestro en el duelo y el editor; en el mapa, de
        // Forge.  Menos en vertical, que Forge no lo admite: ahi, el puntero.  Y en
        // sus menus, a medias: la palanca mueve el puntero y la cruceta sigue igual.
        forge.neo.android.ui.Mando.enganchar(window, { queHayEncima !is Encima.Nada || enVertical }, conMapa = true,
            aMedias = { yaSeAbrio && forge.neo.adventure.MenuPointer.menuOpen() }) {
            if (queHayEncima is Encima.Nada) {
                // El Atras del mapa lo caza libGDX como tecla.
                for (que in intArrayOf(android.view.KeyEvent.ACTION_DOWN, android.view.KeyEvent.ACTION_UP)) {
                    dispatchKeyEvent(android.view.KeyEvent(que, android.view.KeyEvent.KEYCODE_BACK))
                }
            } else {
                @Suppress("DEPRECATION") onBackPressed()
            }
        }

        val que = intent?.getStringExtra(EXTRA_QUE) ?: QUE_AVENTURA
        Log.i(TAG, "onCreate(): abriendo '" + que + "'")

        // Por si se ha llegado aqui sin pasar por `abrir` (la autoprueba, un
        // intent a mano): el Adventure NO se puede crear dos veces en el mismo
        // proceso.  Ver `abrir`.
        if (que == QUE_AVENTURA && yaSeAbrio) {
            reiniciarYVolver(this)
            return
        }

        // LA ORIENTACION, ANTES DE QUE EXISTA LA SUPERFICIE (decision 293).
        // Forge mide la pantalla UNA vez, en su `create()`, que libGDX llama
        // al dimensionar la superficie por primera vez: lo que se pida despues
        // le llega como un giro de un mapa ya montado.  Aqui la ventana aun no
        // se ha ensenyado, asi que nace ya en la que toca.  Sigue al ajuste de
        // la mesa; el manifest (sensorLandscape) solo es lo de fabrica.
        val vertical = forge.neo.android.ui.aventuraEnVertical(
            intent?.getBooleanExtra(EXTRA_GIRO_VERTICAL, false) ?: false)
        requestedOrientation =
            if (vertical) android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
            else android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        Log.i(TAG, "orientacion de la Aventura: " + (if (vertical) "vertical" else "horizontal"))
        enVertical = vertical

        val config = AndroidApplicationConfiguration().apply {
            // Sin acelerometro, brujula ni giroscopio: no se usan y encenderlos
            // gasta bateria desde el primer fotograma.
            useAccelerometer = false
            useCompass = false
            useGyroscope = false
            // El mapa no necesita profundidad ni stencil, y pedirlos cuesta
            // memoria de GPU que aqui hace falta para el arte de las cartas.
            depth = 0
            stencil = 0
            useImmersiveMode = true
        }

        val listener: ApplicationListener = when (que) {
            QUE_PRUEBA_DE_VIDA -> PruebaDeVida { runOnUiThread { finish() } }
            QUE_AVENTURA -> adventureDeForge(vertical)
            else -> throw IllegalArgumentException(
                "no se que es '" + que + "'.  Ver AventuraActivity.QUE_*")
        }

        // initializeForView y no initialize: asi la vista de libGDX es UNA MAS
        // y podemos poner la nuestra encima.
        val vistaGdx: View = initializeForView(listener, config)
        vistaDelMapa = vistaGdx

        val raiz = FrameLayout(this)
        // ⚠️ EL MAPA NO ENTRA HASTA QUE LA VENTANA HA GIRADO (decision 359).
        //
        // La Activity nace apaisada (manifest) y gira al pedirle vertical, sin
        // recrearse (`configChanges`).  Si la superficie de libGDX se crea antes
        // de acabar el giro, `Forge.create` mide la pantalla APAISADA y se la
        // queda para siempre: el mapa se ve bien (sus escenas se reajustan en
        // cada resize), pero los avisos de Forge se pintan con esa camara y
        // salen aplastados - el "Card Lost" del ante, con el OK metido en una
        // esquina (Discord, 14-10-2026, con captura).  En el emulador el giro
        // acaba antes y no se ve; en un movil de verdad depende del momento.
        // Sin meter la vista no hay superficie, asi que se mete cuando la
        // orientacion ya es la pedida, y como mucho a los 2 s (si el giro no
        // llega, mejor un aviso torcido que una Aventura que no abre).
        val ponerMapa = {
            raiz.addView(vistaGdx, 0, FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        }
        if (orientacionLista(resources.configuration)) {
            ponerMapa()
        } else {
            Log.i(TAG, "el mapa espera a que la ventana gire")
            mapaPendiente = ponerMapa
            raiz.postDelayed({ soltarMapa("no ha llegado el giro en 2 s") }, 2000)
        }

        val compose = ComposeView(this)
        compose.visibility = View.GONE
        raiz.addView(compose, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        capaCompose = compose

        // Que el modo oscuro del movil no recoloree la app (decision 900).
        if (android.os.Build.VERSION.SDK_INT >= 29) window.decorView.isForceDarkAllowed = false
        setContentView(raiz)
        // Los tres duenyos van ANTES de que el ComposeView se enganche a la
        // ventana, o Compose se planta al arrancar.  Ver SoporteCompose.
        soporte.enlazar(raiz)
        compose.setContent { NeoTheme { Contenido() } }

        if (que == QUE_AVENTURA) {
            PuenteAventura.armar(this)
            // La autoprueba, si se ha pedido por adb.  Apagada siempre salvo
            // eso: ver `Pruebas.autopruebaAventura`.
            MazoInicialAventura.armar(this)
            // Cuando consigues cada carta, para "Lo ultimo conseguido" del
            // editor (decision 238).  Una vez por proceso, aunque se vuelva.
            runCatching { forge.neo.adventure.AccesoAventura.armarRegistroDeCartas() }
                .onFailure { Log.w(TAG, "registro de cartas conseguidas: " + it) }

            // EL LIBRO DE MISIONES NO PUEDE CERRAR LA APLICACION.
            //
            // Es un fallo de Forge y el escritorio ya lo tenia arreglado desde
            // el 19-09: `Config.getFile` busca la traduccion de un fichero solo
            // por su NOMBRE, y `ui/quests.json` - el DISENYO de la pantalla -
            // choca con `Shandalar/languages/quests-es-ES.json`, que son las
            // MISIONES traducidas.  Lo carga como `UIData`, revienta la lectura
            // del JSON y el hilo de render se muere.  Aqui sale siempre porque
            // la Aventura arranca en el idioma de NeoForge (decision 71).
            //
            // ⚠️ El arreglo NO se reescribe: es `forge.neo.adventure.UiFileClash`
            // del escritorio (regla 2.2).  Lo que no se podia reutilizar es
            // *cuando* se llama - alli lo hace `WindowPlacement`, que es de
            // LWJGL -, y eso es lo unico que se pone aqui.
            //
            // En el hilo de libGDX por una razon concreta: `Config.instance()`
            // no esta sincronizado, y llamarlo desde el hilo principal mientras
            // el Adventure arranca podria crear DOS configuraciones.
            com.badlogic.gdx.Gdx.app?.postRunnable {
                runCatching { forge.neo.adventure.UiFileClash.apply() }
                    .onFailure { Log.w(TAG, "no se pudo revisar los disenyos traducidos", it) }
                // La cruceta del mando en los dialogos de Forge (OK / Abortar).
                runCatching { forge.neo.adventure.PadDialogs.install() }
                    .onFailure { Log.w(TAG, "mando en los dialogos", it) }
            }

            // SI SE MUERE EL HILO DE RENDER, SE SALE; NUNCA UN MAPA CONGELADO.
            //
            // Con el hilo muerto el mapa se queda con su ultima imagen y ni el
            // boton Atras responde - lo atiende el propio hilo que ha muerto -,
            // asi que la unica salida seria matar la aplicacion.  Los dos caminos
            // por los que puede morir llegan aqui: con excepcion por el cazador
            // de fallos, y sin ella (interrumpido) por el vigilante.
            forge.neo.android.engine.CazadorDeFallos.alMorirElHiloDeRender = { fallo ->
                cerrarPorFallo(fallo.javaClass.simpleName + (fallo.message?.let { ": " + it.take(400) } ?: ""))
            }
            VigilanteDeRender.alMorir = { cerrarPorFallo("el mapa ha dejado de pintarse") }
            VigilanteDeRender.arrancar()
            // Y la comprobacion de lo que puede estar mal y funcionar igual.
            AventuraCheck.comprobar()
            forge.neo.android.engine.Pruebas.autopruebaAventura?.let {
                AutopruebaAventura.armar(it, this)
            }
        }
    }

    // ------------------------------------------------------------------
    // LO QUE SE PINTA ENCIMA
    // ------------------------------------------------------------------

    @androidx.compose.runtime.Composable
    private fun Contenido() {
        // LO CORTA Y LO ESTRECHA QUE ES LA PANTALLA, medido como en MainActivity
        // y por lo mismo: la mesa, el editor y los dialogos lo leen para
        // encogerse o apilarse.  Aqui no se media, y con la Aventura en vertical
        // (decision 293) un movil de 411 dp de ancho se creia una tablet.
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
            androidx.compose.runtime.CompositionLocalProvider(
                forge.neo.android.ui.LocalPantallaCorta provides
                    (maxHeight.value < forge.neo.android.ui.PANTALLA_CORTA_BAJO),
                forge.neo.android.ui.LocalPantallaEstrecha provides
                    (maxWidth.value < forge.neo.android.ui.ANCHO_ESTRECHO),
            ) { Capas() }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Capas() {
        // Surface opaco a proposito: debajo sigue habiendo un mapa pintandose, y
        // una mesa translucida sobre un mapa animado es ilegible.
        Surface(modifier = Modifier, color = androidx.compose.material3.MaterialTheme.colorScheme.background) {
            when (val e = queHayEncima) {
                is Encima.Nada -> Unit

                is Encima.Mesa -> {
                    TableScreen(
                        mesa = MatchHub.mesa,
                        arrancando = MatchHub.arrancando,
                        // Salir de un duelo del Adventure es CONCEDER, igual que
                        // en el Quest: el motor lo anota como derrota y su
                        // GameEnd() reparte lo que toque.  Cerrar la pantalla sin
                        // conceder dejaria al Adventure esperando un resultado
                        // que no llega nunca.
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
                        onAlternarParada = { MatchHub.alternarParada(it) },
                        onAlternarRegistro = { MatchHub.alternarRegistro() },
                        onVerRival = { MatchHub.verRival(it) },
                    )
                    // El mismo orden que en el menu: el fantasma de la carta
                    // que se arrastra encima de la mesa, la pregunta encima de
                    // el, y la carta ampliada la ultima - se amplia DESDE
                    // dentro de la pregunta ("elige tres de estas veinte"), asi
                    // que al reves saldria debajo de quien la ha pedido.
                    ArrastreOverlay(MatchHub.mesa)
                    // Sin la ventana quieta con el teclado (decision 318): esta
                    // ventana es la de libGDX, con su modo inmersivo, y en un
                    // Android de antes del 15 pasarla a RESIZE podria encoger
                    // el mapa de debajo.  Sin probar aqui; en MainActivity si.
                    PromptDialog(MatchHub.pregunta, MatchHub.mirandoMesa, { MatchHub.mirarMesa(it) },
                        ventanaQuieta = false) { MatchHub.responder(it) }
                }

                is Encima.Editor -> DeckEditorScreen(
                    abrir = { onListo -> EditorDeAventura.abrir(onListo) },
                    clave = "aventura",
                    onVolver = e.alCerrar,
                    onGuardado = { e.alCerrar() },
                    onBorrado = e.alCerrar,
                    // El mazo del personaje NO se puede borrar: es el unico que
                    // tiene y sin el no se puede entrar a un combate.  Un boton
                    // que lleva a un callejon sin salida es peor que no tenerlo.
                    sePuedeBorrar = false,
                )

                is Encima.Comandante -> EleccionDeComandante(e.eleccion, e.onElegido)
            }

            // LA CARTA AMPLIADA, FUERA DEL `when` Y ENCIMA DE TODO.
            //
            // Vivia dentro de la rama de la mesa, y el editor del personaje
            // tambien amplia cartas: la pulsacion larga ponia la carta en `Zoom`
            // y no habia nadie que la pintara.  Reportado como *"me quedo
            // pulsando un nombre y no sale el arte"* - no salia nada.  Y como
            // `Zoom` se quedaba con la carta puesta, aparecia de golpe en el
            // siguiente duelo.  Aqui cubre la mesa, el editor y la eleccion de
            // comandante, y sigue yendo despues de la pregunta del motor.
            if (queHayEncima !is Encima.Nada) {
                CardZoomOverlay()
                BackHandler(enabled = Zoom.carta != null) { Zoom.cerrar() }
            }
        }
    }

    /**
     * Cierra la Aventura diciendo por que.  Desde cualquier hilo.
     *
     * El motor, el menu y las demas partidas siguen bien: lo que se ha roto es
     * el mapa.  Si habia un duelo en marcha, se concede - igual que al pulsar
     * Salir -, porque el hilo de ese duelo esta esperando un resultado y sin
     * esto se quedaria colgado para siempre.
     */
    fun cerrarPorFallo(causa: String) = runOnUiThread {
        if (isFinishing) return@runOnUiThread
        Log.e(TAG, "se cierra la Aventura por un fallo: " + causa)
        if (queHayEncima is Encima.Mesa) {
            runCatching { MatchHub.abandonar() }
        }
        // Sin esto, cerrar con el hilo de render muerto mata el proceso a los
        // 4 s (o se queda colgado para siempre): libGDX espera a que ESE hilo
        // conteste a la pausa y al cierre.  Ver AccesoGraficos.
        runCatching {
            com.badlogic.gdx.backends.android.AccesoGraficos.relevarHiloMuerto(graphics)
        }.onFailure { Log.e(TAG, "no se pudo relevar al hilo de render", it) }
        // Decision 326: no un Toast de tres segundos que nadie llega a leer
        // (Discord: "it went away before I could read it"), sino el dialogo del
        // menu, que se queda, deja copiar el fallo y volver a entrar.  Y queda
        // en Ajustes -> Datos -> \u00ab\u00daltimos fallos\u00bb.
        val fallo = forge.neo.android.engine.RegistroDeFallos.anotar(
            forge.neo.android.engine.RegistroDeFallos.Donde.AVENTURA, causa,
        )
        forge.neo.android.engine.RegistroDeFallos.ensenyar(fallo)
        finish()
    }

    /** Desde cualquier hilo: ensenya la mesa encima del mapa. */
    fun mostrarMesa(enemigo: String) = runOnUiThread {
        queHayEncima = Encima.Mesa(enemigo)
        capaCompose?.visibility = View.VISIBLE
    }

    /** Desde cualquier hilo: ensenya el editor encima del mapa. */
    fun mostrarEditor(alCerrar: () -> Unit) = runOnUiThread {
        queHayEncima = Encima.Editor(alCerrar)
        capaCompose?.visibility = View.VISIBLE
    }

    /** Desde cualquier hilo: los tres comandantes de una partida nueva. */
    fun mostrarEleccionDeComandante(
        eleccion: MazoInicialAventura.Eleccion,
        onElegido: (forge.item.PaperCard) -> Unit,
    ) = runOnUiThread {
        queHayEncima = Encima.Comandante(eleccion, onElegido)
        capaCompose?.visibility = View.VISIBLE
    }

    /** Y lo quita.  El mapa nunca se paro, asi que no hay nada que reanudar. */
    fun ocultarEncima() = runOnUiThread {
        forge.neo.android.ui.Mando.soltarTodo()
        forge.neo.android.ui.Mando.esconder()
        queHayEncima = Encima.Nada
        capaCompose?.let {
            // EL FOCO, DE VUELTA AL MAPA (decision 243).  Discord: "adventure
            // mode save slot name change not showing keyboard".  libGDX solo
            // pide el foco al primer toque, y Android solo saca el teclado para
            // la vista que lo tiene: si en nuestra capa se habia escrito algo
            // (el buscador del editor), el foco se quedaba en ella, oculta, y
            // los campos de texto de Forge (guardar partida, renombrar mazo)
            // ya no sacaban teclado nunca.
            it.clearFocus()
            it.visibility = View.GONE
        }
        vistaDelMapa?.requestFocus()
    }

    // ------------------------------------------------------------------

    /**
     * El Adventure de Forge, montado a mano.
     *
     * Su lanzador oficial es `forge.app.Main`, una `Activity` de 1.070 lineas
     * con splash propio, permisos, descarga de recursos, UPnP y sus propios
     * `res/layout`.  Nada de eso hace falta aqui - los recursos ya estan y el
     * motor lleva rato cargado -, asi que se llama directamente a la fabrica
     * que aquella usa por dentro: `Forge.getApp`.
     *
     * El orden no es intercambiable:
     *
     * 1. **las preferencias**, mientras `FModel` todavia es nuestro;
     * 2. **la plataforma**, que se cede dejandola vacia para que Forge ponga la
     *    suya (ver [AventuraBoot.cederPlataforma]);
     * 3. **`getApp`**, que ya la encuentra lista.
     */
    private fun adventureDeForge(vertical: Boolean): ApplicationListener {
        val volumen = runCatching {
            forge.neo.NeoSettings.getInt(
                forge.neo.NeoSettings.SOUND_VOLUME, forge.neo.NeoSettings.SOUND_VOLUME_DEFAULT)
        }.getOrDefault(10)

        yaSeAbrio = true
        AventuraBoot.antesDeAbrir(volumen, forge.neo.android.engine.Musica.volumen())
        // La musica del menu se para ANTES de ceder la plataforma: despues ya
        // no seria nuestra y nadie la liberaria.  Ver Musica.
        forge.neo.android.engine.Musica.pararAntesDeLaAventura()
        AventuraBoot.cederPlataforma()

        val assets = EngineBoot.assetsDir(this).absolutePath + java.io.File.separator
        val a = AdaptadorAndroid(this, AventuraBoot.VERSION)
        adaptador = a

        Log.i(TAG, "abriendo el Adventure de Forge sobre " + assets)
        return forge.Forge.getApp(
            AdaptadorAndroid.hardware(this),
            AdaptadorAndroid.portapapeles(this),
            a,
            assets,
            // androidOrientation = "esta en vertical": con eso elige sus
            // pantallas `*_portrait.json` (decision 293).  Tiene que decir lo
            // mismo que la orientacion pedida en onCreate, o pintaria el mapa
            // de una forma en una pantalla de la otra.
            vertical,
            a.isTablet,
            android.os.Build.VERSION.SDK_INT,
        )
    }

    /** Si la ventana ya esta en la orientacion que se pidio. */
    private fun orientacionLista(c: android.content.res.Configuration): Boolean =
        (c.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT) == enVertical

    private fun soltarMapa(por: String) {
        val poner = mapaPendiente ?: return
        mapaPendiente = null
        Log.i(TAG, "el mapa entra: " + por)
        poner()
    }

    override fun onConfigurationChanged(newConfig: android.content.res.Configuration) {
        super.onConfigurationChanged(newConfig)
        if (mapaPendiente != null && orientacionLista(newConfig)) soltarMapa("la ventana ya ha girado")
    }

    // ------------------------------------------------------------------
    // CICLO DE VIDA.  El soporte de Compose va a remolque de la Activity.
    // ------------------------------------------------------------------

    override fun onStart() {
        super.onStart()
        soporte.alArrancar()
    }

    override fun onResume() {
        super.onResume()
        soporte.alReanudar()
        VigilanteDeRender.enPrimerPlano(true)
    }

    override fun onPause() {
        VigilanteDeRender.enPrimerPlano(false)
        soporte.alPausar()
        super.onPause()
    }

    override fun onStop() {
        soporte.alParar()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        soporte.alGuardar(outState)
        super.onSaveInstanceState(outState)
    }

    override fun onDestroy() {
        Log.i(TAG, "onDestroy()")
        forge.neo.android.ui.Mando.soltarVentana(window)
        PuenteAventura.desarmar()
        MazoInicialAventura.desarmar()
        VigilanteDeRender.parar()
        forge.neo.android.engine.CazadorDeFallos.alMorirElHiloDeRender = null
        // La plataforma vuelve a ser la nuestra SIEMPRE, tambien si el Adventure
        // se ha ido por las malas: sin esto el menu vuelve con la GuiBase de
        // Forge puesta y la siguiente partida no arranca - y no da ningun error,
        // que es lo peor que puede pasar aqui.
        AventuraBoot.recuperarPlataforma()
        AventuraBoot.despuesDeCerrar()
        // Y la musica del menu otra vez, con el volumen que se haya dejado
        // dentro.  Despues de las dos de arriba: necesita la plataforma nuestra
        // y el volumen ya traido.
        forge.neo.android.engine.Musica.alVolverDeLaAventura()
        runCatching { DeckEditorBridge.cerrar() }
        soporte.alDestruir()
        super.onDestroy()
    }

    /**
     * EL BOTON ATRAS SIGNIFICA TRES COSAS DISTINTAS (las notas de diseño 6.7).
     *
     * - con la mesa delante: es del duelo, y ahi lo maneja la propia mesa;
     * - con el editor delante: cerrar el editor;
     * - en el mapa: es de la Aventura, y lo atiende libGDX (Forge caza la tecla
     *   Atras el solo).
     */
    @Deprecated("El Adventure caza la tecla Atras por su cuenta; aqui solo se reparte")
    override fun onBackPressed() {
        when (queHayEncima) {
            // Con algo nuestro delante, primero lo ven los `BackHandler` de
            // Compose (cerrar la carta ampliada, cerrar un dialogo).  Si ninguno
            // se lo queda, cae en `atrasDelSistema`.
            is Encima.Mesa, is Encima.Editor, is Encima.Comandante ->
                soporte.onBackPressedDispatcher.onBackPressed()
            is Encima.Nada -> atrasDelSistema()
        }
    }

    /** Atras cuando no lo quiere nadie de Compose. */
    private fun atrasDelSistema() {
        when (queHayEncima) {
            // Durante un duelo, Atras no cierra nada: salir se le PIDE al motor
            // desde el boton de la mesa, porque salir es conceder.  Cerrar la
            // pantalla por las bravas dejaria al Adventure esperando un
            // resultado que no llega nunca.  Tragarselo es a proposito.
            is Encima.Mesa -> Unit
            is Encima.Editor -> (queHayEncima as Encima.Editor).alCerrar()
            // Elegir comandante es de una sola vez y no tiene vuelta atras: sin
            // mazo no hay aventura.  Atras no hace nada, a proposito.
            is Encima.Comandante -> Unit
            // En el mapa, Atras es del Adventure: Forge caza esa tecla el solo.
            is Encima.Nada -> @Suppress("DEPRECATION") super.onBackPressed()
        }
    }

    companion object {
        const val TAG = "NeoAventura"

        const val EXTRA_QUE = "neo.aventura.que"

        /** La prueba de vida de la fase 1: libGDX pintando, y nada del juego. */
        const val QUE_PRUEBA_DE_VIDA = "prueba-de-vida"

        /** El modo Aventura de verdad: el mapa del mundo de Forge. */
        const val QUE_AVENTURA = "aventura"

        fun intent(contexto: Context, que: String = QUE_AVENTURA): Intent =
            Intent(contexto, AventuraActivity::class.java).putExtra(EXTRA_QUE, que)
                // Como esta la pantalla de quien la abre: con la mesa en
                // "Girar", la Aventura se queda asi (ver aventuraEnVertical).
                .putExtra(EXTRA_GIRO_VERTICAL,
                    contexto.resources.configuration.orientation ==
                        android.content.res.Configuration.ORIENTATION_PORTRAIT)

        /** Si la pantalla estaba en vertical al pedir la Aventura (decision 293). */
        const val EXTRA_GIRO_VERTICAL = "neo.aventura.giroVertical"

        /**
         * Pedido al lanzador en el intent de reinicio: "en cuanto el motor este
         * listo, vuelve a abrir la Aventura".  Lo lee `MainActivity`.
         */
        const val EXTRA_ABRIR_AL_ARRANCAR = "neo.aventura.abrirAlArrancar"

        /** Si el Adventure de Forge ya se ha creado una vez en este proceso. */
        @Volatile
        private var yaSeAbrio = false

        /**
         * ENTRA EN LA AVENTURA.  Y SI YA SE ENTRO UNA VEZ, REINICIA ANTES.
         *
         * ⚠️ **El Adventure de Forge es de UNA vez por proceso** (decision 97).
         * `Forge.getApp` guarda su `Forge` en un estatico y a partir de la
         * segunda llamada **devuelve el mismo, ya desmontado**, sin volver a
         * poner su `GuiMobile` - y como al entrar le cedemos la plataforma
         * dejando `GuiBase` a null, su `create()` revienta en
         * `((GuiMobile) GuiBase.getInterface()).captureGlThread()` con un
         * `NullPointerException`.  Y aunque se esquivara ese, detras vienen
         * `initialized` a true (no recarga el skin), `isDisposed` a true (no
         * pinta nada) y `MapStage`, `Adventure` y compania con las texturas
         * de un contexto GL que ya no existe.
         *
         * No es cosa nuestra: el Forge oficial tiene lo mismo apuntado como
         * TODO en su `Main.exit()`, y su "reiniciar" rearranca el proceso.
         * Poner a cero sus estaticos por reflexion seria perseguir una lista
         * que Forge cambia sin avisar, asi que se hace lo mismo que alli: **un
         * proceso nuevo**, que vuelve directo al mapa en cuanto el motor esta
         * listo.  Se paga el arranque solo al VOLVER a entrar, no al salir.
         *
         * Se reinicia desde el menu, donde no hay partida a medias; lo del
         * Adventure lo guarda el al salir.
         */
        fun abrir(actividad: android.app.Activity) {
            if (yaSeAbrio) {
                reiniciarYVolver(actividad)
            } else {
                actividad.startActivity(intent(actividad))
            }
        }

        /** Proceso nuevo que entra solo en la Aventura.  No vuelve. */
        private fun reiniciarYVolver(contexto: Context) {
            Log.i(TAG, "la Aventura ya se abrio en este proceso: se reinicia para volver a entrar")
            val componente = contexto.packageManager
                .getLaunchIntentForPackage(contexto.packageName)
                ?.component
            if (componente != null) {
                contexto.startActivity(
                    Intent.makeRestartActivityTask(componente)
                        .putExtra(EXTRA_ABRIR_AL_ARRANCAR, true),
                )
            }
            Runtime.getRuntime().exit(0)
        }
    }
}
