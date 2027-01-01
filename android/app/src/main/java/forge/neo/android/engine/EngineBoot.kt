package forge.neo.android.engine

import forge.neo.android.ui.tr
import android.content.Context
import android.util.Log
import forge.gui.GuiBase
import forge.StaticData
import forge.localinstance.properties.ForgeConstants
import forge.model.FModel
import forge.neo.NeoLanguage
import forge.gui.interfaces.IProgressBar
import java.io.File

/**
 * EL ARRANQUE DEL MOTOR.
 *
 * Es la prueba de concepto entera: si esto llega al final, quiere decir que las
 * 33.696 cartas, las reglas y la IA de Forge corren sobre ART sin tocar una
 * linea del motor. Lo demas del proyecto es interfaz.
 *
 * EL ORDEN IMPORTA Y NO ES NEGOCIABLE:
 *
 *   1. GuiBase.setInterface(...)  - lo PRIMERO de todo.
 *   2. FModel.initialize(...)
 *
 * ForgeConstants.ASSETS_DIR es un  static final  que se calcula llamando a
 * GuiBase.getInterface().getAssetsDir() cuando la clase se carga por primera
 * vez. En cuanto alguien toca ForgeConstants ya no hay vuelta atras: si el
 * IGuiBase no estaba puesto, la ruta se queda mal para toda la ejecucion y el
 * sintoma sale mucho despues, como "no encuentro ninguna carta".
 */
object EngineBoot {

    private const val TAG = "NeoBoot"

    /** En que va el arranque. Lo pinta Compose. */
    sealed interface Estado {
        data object Parado : Estado
        data class Cargando(val que: String, val hecho: Int, val total: Int) : Estado
        data class Listo(val resumen: Resumen) : Estado
        data class Fallo(val mensaje: String, val detalle: String) : Estado
    }

    data class Resumen(
        val cartasUnicas: Int,
        val impresiones: Int,
        val ediciones: Int,
        val mazosCommander: Int,
        val segundos: Double,
        val assetsDir: String,
        /**
         * LAS CARPETAS DE `res/` QUE FALTAN, por su nombre (`quest`, `draft`...).
         *
         * Existe porque **un modo sin sus recursos no da ningun error**: la
         * pantalla sale vacia y es indistinguible de un fallo nuestro.  Pasa
         * de verdad - `compilar.cmd -Pneo.res=jugar` deja fuera media docena
         * de modos a proposito, y un `recursos.cmd --minimo` tambien -, asi
         * que el menu lo dice en la tarjeta en vez de dejar entrar a una
         * pantalla en blanco.
         *
         * Se mira aqui y no en cada modo porque aqui ya estamos en el hilo del
         * motor y con `ForgeConstants` resuelto; hacerlo en Compose seria leer
         * el disco desde el hilo que pinta.
         */
        val carpetasQueFaltan: Set<String> = emptySet(),
    )

    /**
     * Las carpetas de `res/` que cada modo necesita, y que se comprueban.
     *
     * Solo las que se sabe que se leen: inventar una dependencia apagaria una
     * tarjeta que funciona, que es peor que no avisar.
     */
    // ⚠️ **UNA FUNCION Y NO UN `val`, Y ESTO NO ES ESTILO.**  Un `val` del
    // objeto se inicializa en su `<clinit>`, o sea la primera vez que alguien
    // nombra `EngineBoot` - que es **antes** de `GuiBase.setInterface(...)` -, y
    // tocar `ForgeConstants` ahi peta con un `NullPointerException` en
    // `getAssetsDir()` que mata la aplicacion entera en el arranque.  Es la
    // misma trampa que la decision 29 (tocar `NeoFormat` antes de que el motor
    // montara el `Localizer`), y se cayo en ella otra vez el 12-09-2026.
    private fun carpetasDeModo() = listOf(
        ForgeConstants.RES_DIR + "quest",
        ForgeConstants.RES_DIR + "draft",
        ForgeConstants.RES_DIR + "sealed",
        ForgeConstants.RES_DIR + "puzzle",
        ForgeConstants.RES_DIR + "blockdata",
        ForgeConstants.RES_DIR + "cube",
        // El Adventure de Forge, que NO es el Quest de arriba.  Son 178 MB y
        // por eso la decision 79 los dejo fuera del APK; sin ellos el modo sale
        // vacio y sin dar un solo error, que es justo lo que esta lista evita.
        ForgeConstants.RES_DIR + "adventure",
        // Los pozos de "Otros formatos" (Modern, Pioneer, Pauper...).  Sin esta
        // carpeta `FModel.getFormats()` no encuentra ni uno y la pantalla sale
        // con todas las casillas vacias, **sin dar un error**.
        ForgeConstants.RES_DIR + "formats",
    )

    @Volatile
    private var arrancado = false

    /** Si el motor ya ha arrancado: desde ahi se puede tocar `ForgeConstants` (decision 326). */
    fun listo(): Boolean = arrancado

    /**
     * CON QUE IDIOMA SE CARGO EL MOTOR, o null si todavia no se ha cargado.
     *
     * No es informacion de adorno: es lo unico que deja saber si el idioma
     * elegido en Ajustes es el que se esta usando de verdad.  Cambiarlo solo
     * escribe nuestro `neo.properties`; los nombres de carta y los mensajes
     * del motor ya estan leidos y no se recargan (ver el gancho de abajo), asi
     * que hace falta reiniciar - y la pantalla de Ajustes lo dice comparando
     * esto con lo elegido.  Sin este dato habria que fiarse de la memoria del
     * jugador, y "lo cambie y no pasa nada" es justo el fallo que esa pantalla
     * tiene prohibido.
     */
    @Volatile
    var idiomaCargado: String? = null
        private set

    /** Si es la primerisima vez que se abre el juego: se entra por el tutorial (decision 478). */
    @Volatile
    var primeraVez = false

    /**
     * Donde vive todo: res/ (lo que empujamos con recursos.cmd), y al lado
     * data/ y cache/, que los crea el propio motor.
     *
     * getExternalFilesDir es la carpeta privada de la app en el almacenamiento
     * compartido: se puede llenar con  adb push  sin permisos ni root, y
     * desaparece al desinstalar. Es lo que hace comoda la prueba.
     */
    fun assetsDir(context: Context): File =
        context.getExternalFilesDir(null) ?: context.filesDir

    /**
     * true si los recursos del motor ya estan en el dispositivo.
     *
     * Pueden haber llegado de dos sitios: del propio APK (lo normal desde el
     * paso 8, ver [ResUnpack]) o de un  recursos.cmd  desde el PC, que es como
     * se trabaja en el emulador.  Aqui da igual cual de los dos: lo que se
     * comprueba es que esten.
     *
     * Se comprueba lo MISMO que exige CardStorageReader en su constructor: que
     * exista la carpeta  res/cardsfolder  y que sea un directorio. El zip, si
     * lo hay, va DENTRO de ella (el motor hace  new File(cardsfolder, "cardsfolder.zip") ),
     * nunca al lado. Comprobar otra cosa aqui solo sirve para dejar pasar el
     * fallo hasta el motor, donde el mensaje es peor.
     */
    fun recursosPuestos(context: Context): Boolean =
        File(File(assetsDir(context), "res"), "cardsfolder").isDirectory

    /**
     * Arranca el motor en el hilo del motor. [onEstado] se llama SIEMPRE en el
     * hilo de interfaz, para que Compose pueda pintarlo sin pensar.
     */
    fun arrancar(context: Context, onEstado: (Estado) -> Unit) {
        val appContext = context.applicationContext
        val dir = assetsDir(appContext)

        // LO PRIMERO DE TODO, y antes de que exista ninguna partida: el
        // manejador que convierte una mesa muerta en un aviso.  Ver
        // [CazadorDeFallos] - tapa la peor forma de fallar que tiene esto.
        CazadorDeFallos.instalar()

        fun avisar(e: Estado) = NeoThreads.runLater { onEstado(e) }

        if (arrancado) {
            avisar(resumenDeLoYaCargado(dir))
            return
        }

        NeoThreads.onEngine {
            val t0 = System.nanoTime()
            try {
                // ---- 0. los recursos, si vienen dentro del APK -------------
                // El paso 8: un APK que se instala y funciona, sin PC delante.
                // Solo la primera vez, y solo si de verdad hace falta: ver
                // ResUnpack, que distingue "no hay nada" de "los puso
                // recursos.cmd a mano" y de "este APK trae otros".
                if (ResUnpack.haceFalta(appContext)) {
                    avisar(Estado.Cargando(tr("Instalando los recursos (solo la primera vez)"), 0, 0))
                    ResUnpack.extraer(appContext) { hechos, total ->
                        avisar(Estado.Cargando(tr("Instalando los recursos"), hechos, total))
                    }
                }

                if (!recursosPuestos(appContext)) {
                    avisar(
                        Estado.Fallo(
                            tr("Faltan los recursos del juego"),
                            if (ResUnpack.hayEnElApk(appContext)) {
                                tr("El juego los trae dentro, pero no se han podido guardar en:\n{0}\n\n\u00bfQueda sitio en el dispositivo?",
                                    dir.absolutePath)
                            } else {
                                "No hay res/cardsfolder en:\n" + dir.absolutePath +
                                    "\n\nEste APK se compilo SIN recursos dentro" +
                                    " (-Pneo.res=ninguno).\nEmpujalos desde el PC con:\n" +
                                    "    recursos.cmd"
                            }
                        )
                    )
                    return@onEngine
                }

                // ---- 0b. DONDE VAN LOS DATOS (decision 129) -----------------
                // Tiene que ser aqui: antes de setInterface y de tocar
                // ForgeConstants, que fija las carpetas la primera vez que se
                // lee y ya no las vuelve a mirar.  Si hay una mudanza pendiente
                // (se eligio en Ajustes), se hace ahora, con el motor parado.
                CarpetaPublica.aplicar(appContext, dir) { texto, hechos, total ->
                    avisar(Estado.Cargando(texto, hechos, total))
                }

                // ---- 0c. UNA IMPORTACION DE DATOS PREPARADA (decision 186) --
                // Aqui por lo mismo que la mudanza: con el motor parado.  Con
                // el cargado, al cerrarse volveria a guardar lo que tenia
                // encima de lo importado.
                runCatching {
                    if (forge.neo.data.NeoBackup.hasPending(DatosPuente.lugares(appContext).root)) {
                        avisar(Estado.Cargando(tr("Importando tus datos"), 0, 0))
                        DatosPuente.alArrancar(appContext)
                    }
                }.onFailure { Log.e(TAG, "importar datos", it) }

                avisar(Estado.Cargando(tr("Preparando el motor"), 0, 0))

                // ---- 1. la plataforma, ANTES que nada -----------------------
                // El separador final es obligatorio (ver AndroidGuiBase).
                val assets = dir.absolutePath + File.separator
                GuiBase.setInterface(AndroidGuiBase(assets))

                // Tocar ForgeConstants aqui, ya con el IGuiBase puesto, deja la
                // ruta fijada bien y ademas lo deja dicho en el registro.
                Log.i(TAG, "ASSETS_DIR = " + ForgeConstants.ASSETS_DIR)
                Log.i(TAG, "RES_DIR    = " + ForgeConstants.RES_DIR)
                Log.i(TAG, "USER_DIR   = " + ForgeConstants.USER_DIR)
                Log.i(TAG, "CACHE_DIR  = " + ForgeConstants.CACHE_DIR)

                // ---- 1b. LA PRIMERA VEZ (decision 478) ---------------------
                // Antes de que nada escriba neo.properties (el idioma lo
                // escribe al cargar el motor): sin fichero, es una instalacion
                // nueva y se entra por el tutorial.  Quien ya juega tiene el
                // fichero y no se lo encuentra delante.
                primeraVez = runCatching {
                    forge.neo.tutorial.NeoTutorial.isFirstRun() || forge.neo.tutorial.NeoTutorial.claimOwedWelcome()
                }.getOrDefault(false)
                Log.i(TAG, "primera vez = " + primeraVez)

                // ---- 2. el motor -------------------------------------------
                val barra = object : IProgressBar {
                    private var maximo = 0
                    private var descripcion = ""
                    override fun setDescription(s0: String?) {
                        descripcion = s0.orEmpty()
                        // Cada etapa al registro, con su segundo: asi se ve
                        // en  registro.cmd  donde se va el arranque (itch.io,
                        // 09-11-2026: "around 30 seconds").
                        Log.i(TAG, "etapa: " + descripcion + " (" +
                            "%.1f".format(java.util.Locale.ROOT, (System.nanoTime() - t0) / 1e9) + " s)")
                        avisar(Estado.Cargando(descripcion, 0, maximo))
                    }

                    override fun setValue(progress: Int) {
                        avisar(Estado.Cargando(descripcion, progress, maximo))
                    }

                    override fun reset() {
                        avisar(Estado.Cargando(descripcion, 0, maximo))
                    }

                    override fun setShowETA(b0: Boolean) = Unit
                    override fun setShowCount(b0: Boolean) = Unit
                    override fun setPercentMode(percentMode0: Boolean) = Unit
                    override fun getMaximum(): Int = maximo
                    override fun setMaximum(maximum0: Int) {
                        maximo = maximum0
                    }
                }

                // ---- 2b. EL IDIOMA, y SOLO vale aqui ------------------
                //
                // El segundo parametro de  initialize  es el gancho
                // `adjustPrefs`, que el motor llama ANTES de leer nada.  Es el
                // unico momento que sirve: Forge precarga los nombres de carta
                // traducidos antes de abrir  cardsfolder  ("Do this first so
                // PaperCards see the real preference", dice el propio motor),
                // asi que poner  FPref.UI_LANGUAGE  despues no traduce nada.
                //
                // Hasta hoy iba `null`, y el sintoma era el peor de todos
                // porque NO era un fallo: los menus salian en castellano - son
                // nuestros - y todo lo que se lee JUGANDO salia en ingles, que
                // es lo que mas se lee.  Ver DECISIONES 71.
                //
                // El gancho es el MISMO del escritorio (`NeoBoot.loadEngine`),
                // sin una linea nuestra: `NeoLanguage` lista los idiomas que de
                // verdad hay en  res/languages , guarda el elegido en nuestro
                // neo.properties y de fabrica coge el del dispositivo.
                // EL ARABE (1.0.11, decision 205), el primer idioma que no
                // trae Forge: su fichero del motor va en el jar, y aqui el
                // Localizer no mira el jar sino  res/languages , asi que se
                // deja ahi.  Sale en la lista como los demas.
                //
                // El fichero se copia SOLO si el idioma elegido es el arabe, y
                // si no, se quita: la pantalla de ajustes del Forge de movil
                // (la de la Aventura) lista los idiomas mirando esa carpeta, y
                // con otro idioma no puede aparecer.  Elegirlo no lo necesita:
                // NeoLanguage lo encuentra en el APK.
                runCatching {
                    val carpeta = File(ForgeConstants.LANG_DIR)
                    if (NeoLanguage.isProvided(NeoLanguage.current())) {
                        NeoLanguage.installProvided(carpeta)
                    } else {
                        NeoLanguage.removeProvided(carpeta)
                    }
                }.onFailure { Log.w(TAG, "arabe: " + it) }
                Log.i(TAG, "idioma = " + NeoLanguage.currentLabel())
                idiomaCargado = NeoLanguage.current()
                // Y nuestra interfaz en el mismo: sin esto, "Pasar" al lado de
                // "End Turn" (decision 139).
                forge.neo.android.ui.Traduccion.usarDelMotor(idiomaCargado)
                FModel.initialize(barra, NeoLanguage.hook())
                // Tu lista de prohibidas de cada formato (decision 524, BanList del jar).
                runCatching { forge.neo.deck.BanList.applyAll() }
                // Las cartas creadas por el jugador (decision 917), tambien antes de los
                // mazos: si no estan cuando se lee uno, sale como "carta que no existe".
                runCatching { CreadorBridge.alArrancar() }.onFailure { Log.w(TAG, "cartas propias: " + it) }
                // Antes de que nadie lea los mazos: uno roto, Forge lo borra o
                // tumba la carpeta entera (BrokenDecks, decision 249).
                forge.neo.deck.BrokenDecks.atStartup()
                // TUS PERFILES DE IA (decision 778): los `.ai` que importaste en
                // Rivales, juntos con los de Forge para el motor.  Justo tras
                // FModel.initialize, como el escritorio (NeoBoot).  Sin ninguno no
                // hace nada, y si algo falla el motor se queda con los suyos.
                runCatching { forge.neo.look.AiProfiles.install() }
                // Y se repone en cuanto el motor ha leido lo suyo: el idioma
                // de verdad vive en nuestro fichero, no en el del motor.  Ver
                // NeoLanguage.restoreEngineValue.
                NeoLanguage.restoreEngineValue()

                // Y EL CAZADOR DE FALLOS, OTRA VEZ.  `FModel.initialize` toca
                // `forge.error.ExceptionHandler` (pruneForgeLogs), y el `static {}`
                // de esa clase se queda con el manejador de TODO el proceso.  Sin
                // esta linea, lo que se instalo arriba del todo no vale para nada
                // a partir de aqui.  Ver CazadorDeFallos.instalar y DECISIONES 96.
                CazadorDeFallos.instalar()

                // LAS REPETICIONES (decision 594, antes apagadas por la 395):
                // Forge graba cada partida contra la IA (#12255) si
                // UI_RECORD_REPLAYS lo dice, y lo mira en `HostedMatch.startGame`,
                // ANTES de `openView` - por eso va aqui y no en la mesa.  Manda
                // nuestro ajuste, el mismo que el escritorio; solo en memoria:
                // el fichero del motor no se toca.  Ver [grabarRepeticiones].
                grabarRepeticiones(forge.neo.NeoSettings.recordReplays())

                // Y EL NOMBRE DEL JUGADOR, antes de que exista ninguna partida.
                //
                // Con `FPref.PLAYER_NAME` en blanco, `HostedMatch.startGame`
                // abre el dialogo de primera vez de Forge - en ingles y en
                // mitad de tu primera partida.  Aqui hay nombre desde el
                // arranque, asi que esa rama no se alcanza nunca.  Ver
                // MatchLauncher.asegurarNombreDeJugador.
                MatchLauncher.asegurarNombreDeJugador()

                // Y QUE IMPRESION SE PINTA: la mas reciente y de edicion normal,
                // que es lo de fabrica del escritorio.  Android no lo llamaba
                // nunca, asi que el motor se quedaba con la suya - y en un
                // puzzle o en un mazo de la IA salian artes de 1993 en blanco y
                // negro al lado de los de hoy (decision 122).  Codigo compartido
                // (regla 2.2): el mismo `applyCardArtToEngine` que usa el PC.
                runCatching { forge.neo.NeoSettings.applyCardArtToEngine() }
                    .onFailure { Log.w(TAG, "no se pudo aplicar la preferencia de arte", it) }

                // Y LA MUSICA: el volumen de neo.properties al motor, y la
                // lista de los menus, que no la pide nadie mas.  Ver Musica.
                Musica.arrancar()
                // Las Nazgul y los Teferi de otra ilustracion, en sus sobres
                // (decision 592, AltArtsInPacks del jar).  DE FONDO y AL FINAL:
                // monta las hojas de las ~680 ediciones y en el movil eran
                // ~12 s de "Cargando mazos..." (itch.io, 09-11-2026); en
                // medio, ademas, le quitaba CPU al generador de mazos.
                runCatching { forge.neo.card.AltArtsInPacks.installInBackground() }
                arrancado = true
                // Si la ultima vez se cerro por un fallo, se dice (decision 776).
                runCatching { RegistroDeFallos.cierrePendiente() }

                val segundos = (System.nanoTime() - t0) / 1_000_000_000.0
                Log.i(TAG, "motor arrancado en " + segundos + " s")
                avisar(resumenDeLoYaCargado(dir, segundos))
            } catch (t: Throwable) {
                Log.e(TAG, "el motor no arranco", t)
                avisar(
                    Estado.Fallo(
                        t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje"),
                        t.stackTraceToString().lineSequence().take(25).joinToString("\n"),
                    )
                )
            }
        }
    }

    private fun resumenDeLoYaCargado(dir: File, segundos: Double = 0.0): Estado.Listo {
        // Cuantos puzzles hay, para la casilla del menu (decision 813).
        PuzzleBridge.contar()
        val datos = StaticData.instance()
        val unicas = datos.commonCards.uniqueCards.size
        val impresiones = datos.commonCards.allCards.size
        val ediciones = datos.editions.orderedEditions.count()
        val commander = runCatching { FModel.getDecks().commander.size() }.getOrDefault(0)
        return Estado.Listo(
            Resumen(
                cartasUnicas = unicas,
                impresiones = impresiones,
                ediciones = ediciones,
                mazosCommander = commander,
                segundos = segundos,
                assetsDir = dir.absolutePath,
                carpetasQueFaltan = carpetasDeModo()
                    .filterNot { File(it).isDirectory }
                    .map { File(it).name }
                    .toSet(),
            )
        )
    }

    /**
     * Grabar o no las partidas (decision 594).  Lo llama el arranque y el
     * interruptor de Ajustes: la partida siguiente ya lo lleva.
     */
    fun grabarRepeticiones(si: Boolean) {
        runCatching {
            FModel.getPreferences().setPref(
                forge.localinstance.properties.ForgePreferences.FPref.UI_RECORD_REPLAYS, si)
        }
    }
}
