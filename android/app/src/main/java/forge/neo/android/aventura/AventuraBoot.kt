package forge.neo.android.aventura

import android.util.Log
import forge.gui.GuiBase
import forge.gui.interfaces.IGuiBase
import forge.localinstance.properties.ForgeConstants
import forge.localinstance.properties.ForgePreferences.FPref
import forge.model.FModel
import java.io.File

/**
 * LO QUE HAY QUE DEJAR PUESTO ANTES DE ABRIR EL ADVENTURE, Y QUITAR AL SALIR.
 *
 * Espejo del `AdventureSettings` del escritorio, con una diferencia de fondo:
 * alli el Adventure corre **en otro proceso** y se le escribe su fichero de
 * preferencias; aqui es **el mismo proceso y el mismo `ForgePreferences` ya
 * cargado en memoria**, asi que escribir el fichero no cambiaria nada.  Se
 * tocan las preferencias vivas, y por eso hay que **reponerlas** al salir: son
 * las mismas que usan el menu, la mesa y los demas modos.
 *
 * Es la decision 4 de la seccion 9 de las notas de diseño, tomada a proposito:
 * **comparte preferencias y repone**.  Darle carpeta propia obligaria a un
 * segundo `ForgeConstants`, que es estatico y se fija una sola vez en el
 * arranque - o sea, imposible sin reiniciar la aplicacion.
 */
object AventuraBoot {

    private const val TAG = AventuraActivity.TAG

    /**
     * La version que se le dice a Forge que es esta.
     *
     * ⚠️ **No es cosmetica: es lo que apaga su actualizador.**
     * `AssetsDownloader.checkForUpdates` compara esta cadena con el contenido
     * de `<assets>/version.txt` y, si coinciden y hay skin cargado, **sigue sin
     * preguntar nada**.  Si no coinciden, en Android acaba ofreciendo bajarse
     * un APK de Forge de 12 MB y 270 MB de recursos encima de los nuestros.
     *
     * O sea que el camino de "no molestar" es el suyo, no un parche: se le
     * escribe el mismo numero en los dos sitios.
     */
    const val VERSION = "NeoForge-Android"

    /** La `IGuiBase` de NeoForge, guardada mientras manda el Adventure. */
    @Volatile
    private var guiDeNeoForge: IGuiBase? = null

    /** Lo que habia en las preferencias antes de tocarlas. */
    private val prefsAnteriores = LinkedHashMap<FPref, String>()

    /** Lo que se le puso, para saber al salir si lo ha cambiado el jugador. */
    private val prefsPuestas = LinkedHashMap<FPref, String>()

    /**
     * Antes de crear la aplicacion de libGDX.  Corre en el hilo principal.
     *
     * @param volumenSonido el volumen de efectos de NeoForge, 0-100
     * @param volumenMusica el de la musica, 0-100.  EL MISMO que suena en el menu
     */
    fun antesDeAbrir(volumenSonido: Int, volumenMusica: Int) {
        guardarYPoner(
            // EL IDIOMA, que es la mitad de la fase 6.
            //
            // Nuestro idioma vive en `neo.properties`, no en las preferencias
            // del motor: `EngineBoot` lo usa para arrancar y **lo repone**
            // (NeoLanguage.restoreEngineValue), asi que a estas alturas
            // UI_LANGUAGE vale lo que dijera Forge, no lo que elegiste tu.  Y el
            // Adventure lo lee de ahi para sus fuentes y sus traducciones.
            //
            // Se pone el nuestro solo si Forge trae ese idioma; si no, ingles.
            // Poner uno que no existe deja sus menus a medias, sin dar error.
            FPref.UI_LANGUAGE to idiomaDelMotor(),
            // Directo al mapa: sin su pantalla de "Modo clasico / Modo aventura",
            // que aqui no significa nada - el modo clasico es todo lo demas de
            // esta aplicacion.
            FPref.UI_SELECTOR_MODE to "Adventure",
            // SU MUSICA, A NUESTRO VOLUMEN.  Y HACEN FALTA LAS DOS CLAVES.
            //
            // Hasta el 23-09-2026 aqui se apagaba, como en el escritorio.  Pero
            // alli se apaga porque la Aventura es OTRO PROCESO y la musica de
            // NeoForge sigue sonando detras: dos musicas a la vez.  Aqui es el
            // mismo proceso y el mismo `SoundSystem`, la nuestra se para al
            // entrar (Musica.pararAntesDeLaAventura), y lo que queda es la
            // suya - la del mapa, que cambia con el bioma y en las mazmorras.
            //
            // `SoundSystem.isMuted()` mira cosas distintas segun la plataforma:
            // fuera de libGDX mira el interruptor (UI_ENABLE_MUSIC), pero en
            // libGDX - que es lo que corre en el mapa - mira solo
            // `UI_VOL_MUSIC < 1` y el interruptor le da igual.  Con solo el
            // interruptor, su musica sonaba al 100 (el escritorio lo descubrio
            // jugando el 17-09-2026): por eso va EL NUMERO, y el interruptor
            // detras para que los dos digan lo mismo.
            FPref.UI_ENABLE_MUSIC to (volumenMusica > 0).toString(),
            FPref.UI_VOL_MUSIC to volumenMusica.toString(),
            // Y los efectos, al volumen que tenga NeoForge.
            FPref.UI_VOL_SOUNDS to volumenSonido.toString(),
            FPref.UI_ENABLE_SOUNDS to (volumenSonido > 0).toString(),
        )
        sellarVersion()
        crearCarpetasDeSuInterfaz()
        aventuraEnIngles()
    }

    /** El idioma que habia al entrar, si hubo que pasar a ingles (el arabe). */
    private var idiomaAntesDeEntrar: String? = null

    /**
     * EL ARABE NO ENTRA EN LA AVENTURA (decision 205).  Aqui la Aventura corre
     * en el MISMO proceso y reutiliza el `Localizer` ya cargado: con el arabe,
     * sus pantallas de libGDX recibirian texto arabe, que sus letras no tienen
     * ni saben escribir de derecha a izquierda.  Como en el escritorio, la
     * Aventura entera en ingles: el motor y nuestros textos, mientras dura.
     * Con cualquier otro idioma no hace nada.
     */
    private fun aventuraEnIngles() {
        val ahora = runCatching { forge.neo.NeoLanguage.current() }.getOrNull() ?: return
        if (!forge.neo.NeoLanguage.isProvided(ahora)) return
        idiomaAntesDeEntrar = ahora
        runCatching {
            forge.util.Localizer.getInstance().initialize(forge.neo.NeoLanguage.DEFAULT, ForgeConstants.LANG_DIR)
            forge.util.Lang.createInstance(forge.neo.NeoLanguage.DEFAULT)
        }.onFailure { Log.w(TAG, "aventura en ingles: " + it) }
        forge.neo.android.ui.Traduccion.usarDelMotor(forge.neo.NeoLanguage.DEFAULT)
        Log.i(TAG, "aventura en ingles (el juego esta en " + ahora + ")")
    }

    /** Y al salir, el idioma de antes. */
    private fun volverAlIdioma() {
        val antes = idiomaAntesDeEntrar ?: return
        idiomaAntesDeEntrar = null
        runCatching {
            forge.neo.ArabicLang.installIfArabic(antes)
            forge.util.Localizer.getInstance().initialize(antes, ForgeConstants.LANG_DIR)
            forge.util.Lang.createInstance(antes)
        }.onFailure { Log.w(TAG, "vuelta al idioma: " + it) }
        forge.neo.android.ui.Traduccion.usarDelMotor(antes)
        Log.i(TAG, "de vuelta en " + antes)
    }

    /**
     * ⚠️ **SIN `cache/skins`, LA AVENTURA SALE SIN UNA SOLA LETRA.**
     *
     * `FSkin.loadLight` mira PRIMERO si existe `CACHE_SKINS_DIR`, y si no
     * existe se va al `fallback_skin` **sin mirar siquiera el tema de verdad**.
     * Ese respaldo es una carpeta de assets dentro del APK del Forge oficial
     * que aqui no existe, asi que se queda sin `font1.ttf`, `FSkinFont` se
     * monta con un `BitmapFont` a null y a partir de ahi **cada fotograma**
     * lanza un `NullPointerException` al pintar cualquier texto.  Lo que se ve
     * es una pantalla de carga sin texto que no avanza: ni un error en
     * pantalla, y el registro lleno de trazas identicas.
     *
     * En el Forge oficial estas dos carpetas las crea su `AssetsDownloader` al
     * descomprimir los recursos.  Aqui los recursos llegan por otro camino
     * (dentro del APK o por `recursos.cmd`), asi que hay que crearlas: no estan
     * en `ForgeConstants.PROFILE_DIRS`, que es lo que crea `FModel.initialize`.
     */
    private fun crearCarpetasDeSuInterfaz() {
        listOf(ForgeConstants.CACHE_SKINS_DIR, ForgeConstants.FONTS_DIR).forEach { ruta ->
            val dir = File(ruta)
            if (!dir.isDirectory && !dir.mkdirs()) {
                Log.w(TAG, "no se pudo crear " + ruta)
            }
        }
    }

    /** Al cerrar su Activity.  Deja las preferencias como estaban. */
    fun despuesDeCerrar() {
        volverAlIdioma()
        if (prefsAnteriores.isEmpty()) return
        val prefs = FModel.getPreferences()
        traerLosVolumenes(prefs)
        prefsAnteriores.forEach { (clave, valor) -> prefs.setPref(clave, valor) }
        prefs.save()
        Log.i(TAG, "preferencias repuestas: " + prefsAnteriores.keys.joinToString(", "))
        prefsAnteriores.clear()
    }

    /**
     * LO QUE EL JUGADOR HAYA MOVIDO EN LOS AJUSTES DE LA AVENTURA, SE QUEDA.
     *
     * La Aventura trae su propia pantalla de ajustes con sus dos deslizadores,
     * y escriben en las mismas `UI_VOL_*` que se le pusieron al entrar.  Si al
     * salir se repusieran sin mas, bajar la musica dentro del mapa duraria
     * hasta la siguiente vez que se abriera - y volveria a sonar alta, sin que
     * nada explicara por que.  Un volumen, en los dos sitios: si alli cambio,
     * lo nuevo pasa a `neo.properties`.
     */
    private fun traerLosVolumenes(prefs: forge.localinstance.properties.ForgePreferences) {
        val claves = mapOf(
            FPref.UI_VOL_MUSIC to forge.neo.NeoSettings.MUSIC_VOLUME,
            FPref.UI_VOL_SOUNDS to forge.neo.NeoSettings.SOUND_VOLUME,
        )
        var cambiado = false
        claves.forEach { (suya, nuestra) ->
            val ahora = prefs.getPref(suya)
            if (ahora != prefsPuestas[suya]) {
                ahora.toIntOrNull()?.let {
                    forge.neo.NeoSettings.setInt(nuestra, it.coerceIn(0, 100))
                    cambiado = true
                    Log.i(TAG, "volumen cambiado dentro de la Aventura: " + nuestra + "=" + it)
                }
            }
        }
        if (cambiado) runCatching { forge.neo.NeoSettings.save() }
    }

    /** El idioma de NeoForge si Forge lo trae; si no, ingles. */
    private fun idiomaDelMotor(): String {
        val quiero = runCatching { forge.neo.NeoLanguage.current() }
            .getOrDefault(forge.neo.NeoLanguage.DEFAULT)
        // El arabe (decision 205) lo ponemos nosotros en  res/languages , asi
        // que su fichero SI esta; pero el mapa es libGDX, sin letras arabes ni
        // escritura de derecha a izquierda: la Aventura, en ingles.
        if (runCatching { forge.neo.NeoLanguage.isProvided(quiero) }.getOrDefault(false)) {
            return forge.neo.NeoLanguage.DEFAULT
        }
        val fichero = File(ForgeConstants.LANG_DIR, quiero + ".properties")
        return if (fichero.isFile) quiero else forge.neo.NeoLanguage.DEFAULT
    }

    private fun guardarYPoner(vararg valores: kotlin.Pair<FPref, String>) {
        val prefs = FModel.getPreferences()
        prefsAnteriores.clear()
        prefsPuestas.clear()
        valores.forEach { (clave, valor) ->
            prefsAnteriores[clave] = prefs.getPref(clave)
            prefsPuestas[clave] = valor
            prefs.setPref(clave, valor)
        }
        prefs.save()
        Log.i(TAG, "preferencias para la Aventura: " +
            valores.joinToString(", ") { it.first.name + "=" + it.second })
    }

    /**
     * Deja `version.txt` diciendo lo mismo que [VERSION].
     *
     * Es el interruptor de su actualizador (ver [VERSION]).  Se reescribe en
     * cada entrada porque es barato y porque asi un `res/` cambiado a mano no
     * deja el fichero mintiendo.
     */
    private fun sellarVersion() {
        runCatching {
            File(ForgeConstants.ASSETS_DIR, "version.txt").writeText(VERSION)
        }.onFailure { Log.w(TAG, "no se pudo sellar version.txt: " + it) }
    }

    // ------------------------------------------------------------------------
    // EL RELEVO DE PLATAFORMA.  La pieza mas delicada (las notas de diseño 3.1).
    // ------------------------------------------------------------------------

    /**
     * Le cede la plataforma al Adventure.
     *
     * El motor admite **una sola** `IGuiBase`, y las dos que hacen falta no son
     * intercambiables:
     *
     * - la nuestra, `AndroidGuiBase`, con `isLibgdxPort() = false` a proposito,
     *   porque queremos el camino de siempre en `HostedMatch`, `InputConfirm` e
     *   `InputPayMana`;
     * - la suya, `GuiMobile`, con `isLibgdxPort() = true`, que su codigo da por
     *   sentada - `Forge.create()` hace un `(GuiMobile) GuiBase.getInterface()`
     *   sin preguntar, asi que con la nuestra puesta ni siquiera arranca.
     *
     * Asi que no se elige una: **se turnan**.  Y el turno se cede dejando
     * `GuiBase` a null, porque `Forge.getApp` solo instala su `GuiMobile` -y
     * con el, el portapapeles, el adaptador y si es tablet- cuando lo encuentra
     * vacio.  Ponerle el nuestro y esperar que lo sustituya no funciona: mira
     * el null, no el tipo.
     */
    fun cederPlataforma() {
        guiDeNeoForge = GuiBase.getInterface()
        GuiBase.setInterface(null)
        Log.i(TAG, "plataforma cedida al Adventure (GuiBase = null, la pondra Forge)")
    }

    /** Y la recupera al salir.  Sin esto, el menu vuelve muerto. */
    fun recuperarPlataforma() {
        val mia = guiDeNeoForge ?: return
        GuiBase.setInterface(mia)
        guiDeNeoForge = null
        Log.i(TAG, "plataforma recuperada: " + mia.javaClass.simpleName)
    }
}
