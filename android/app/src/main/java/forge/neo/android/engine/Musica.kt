package forge.neo.android.engine

import android.media.AudioAttributes
import android.media.MediaPlayer
import android.util.Log
import forge.gui.GuiBase
import forge.sound.IAudioMusic
import forge.sound.MusicPlaylist
import forge.sound.SoundSystem
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * LA MUSICA.  Lo que suena, cuando y a que volumen.
 *
 * ## Esto NO es un reproductor
 *
 * Igual que `NeoMusic` en el escritorio: Forge ya trae la lista, el sorteo de
 * pistas y el encadenado (`SoundSystem` + `MusicPlaylist`).  Lo unico que le
 * faltaba aqui era **con que sonar** - `createAudioMusic` devolvia null desde el
 * primer dia (decision 79) - y **quien pide la lista de los menus**, que no la
 * pide nadie: la de partida si, porque la arranca `HostedMatch.startGame`.
 *
 * Suenan las pistas de fabrica de `res/music` (cuatro de menus y cuatro de
 * partida), o las que marques en Ajustes -> Sonido, tuyas incluidas (decision
 * 557): eso es `NeoMusic` del jar, el mismo del escritorio (su conjunto
 * propio, `UI_CURRENT_MUSIC_SET`, y tu biblioteca en `neo/music`, que es lo
 * que ya exporta la copia de seguridad con "Incluir musica").
 *
 * ## El volumen es UNO, y es el del escritorio
 *
 * `NeoSettings.MUSIC_VOLUME`, la misma clave del mismo `neo.properties`.  Se le
 * pasa al motor con `NeoSettings.applyAudioToEngine()`, que es codigo
 * compartido (regla 2.2): escribe `UI_VOL_MUSIC` y `UI_ENABLE_MUSIC` **en
 * memoria**, que es de donde lee `SoundSystem`.
 *
 * ⚠️ **Y la Aventura lo recibe al abrirse** ([forge.neo.android.aventura.AventuraBoot]).
 * En el escritorio costo una tarde: su musica sonaba al 100 porque en libGDX
 * `SoundSystem.isMuted()` mira el NUMERO y no el interruptor.  Aqui se le
 * escriben los dos, y lo que muevas en SU pantalla de ajustes vuelve al salir.
 *
 * ## Un solo hilo para todo lo nuestro
 *
 * `SoundSystem` no esta sincronizado, y aqui hay tres sitios que lo tocan: el
 * motor (al empezar partida), la interfaz (volumen, menus, segundo plano) y el
 * final de cada pista, que encadena la siguiente.  Lo nuestro va siempre por
 * [hilo]; el motor no se puede desviar, pero solo toca una vez por partida.
 * Y asi `changeBackgroundTrack` - que duerme 30 ms y prepara un fichero - nunca
 * corre en el hilo de la interfaz.
 */
object Musica {

    private const val TAG = "NeoMusica"

    private val hilo = Executors.newSingleThreadExecutor { r ->
        Thread(r, "musica").apply { isDaemon = true }
    }

    /** Lo que Android sabe reproducir de lo que Forge puede traer. */
    private val FORMATOS = setOf("mp3", "ogg", "wav", "m4a", "aac", "flac")

    fun esFormatoValido(nombre: String): Boolean =
        nombre.substringAfterLast('.', "").lowercase(Locale.ROOT) in FORMATOS

    /**
     * La plataforma, es la nuestra?
     *
     * Mientras manda el Adventure, `GuiBase` es su `GuiMobile` y la musica es la
     * suya (con libGDX): ahi no se toca nada.  Sin esta guarda, volver al menu
     * - que llama a [reanudar] ANTES de que la Activity de la Aventura se
     * destruya - le daria al play a una pista de libGDX que esta a punto de
     * liberarse.
     */
    private fun esNuestra(): Boolean = GuiBase.getInterface() is AndroidGuiBase

    private fun enSuHilo(que: String, tarea: () -> Unit) {
        hilo.execute {
            try {
                tarea()
            } catch (t: Throwable) {
                // Nunca revienta nada: la musica es lo primero que se sacrifica.
                Log.w(TAG, "no se pudo " + que + ": " + t)
            }
        }
    }

    /** Al terminar el arranque: el volumen al motor y la musica de los menus. */
    fun arrancar() = enSuHilo("arrancar la musica") {
        forge.neo.NeoSettings.applyAudioToEngine()
        // Nuestro conjunto de musica: lo marcado, o las de fabrica si no hay nada.
        forge.neo.look.NeoMusic.applyToEngine()
        if (esNuestra()) SoundSystem.instance.setBackgroundMusic(MusicPlaylist.MENUS)
    }

    // ------------------------------------------------------------------
    // TU MUSICA (decision 557, como "Personalizar -> Musica" del escritorio)
    // ------------------------------------------------------------------

    /** Una pista, para la pantalla: de que lista es, si suena y si es tuya (se puede borrar). */
    data class PistaVista(
        val lista: MusicPlaylist,
        val fichero: String,
        val nombre: String,
        val suena: Boolean,
        val tuya: Boolean,
    )

    /**
     * Lo que se puede traer: lo que suena en TODOS los Android (los formatos de
     * `MediaPlayer` de serie) y tambien en el escritorio, porque la copia de
     * seguridad lleva tu musica de uno a otro.  OGG y FLAC sonarian aqui, pero
     * no en el PC (JavaFX).
     */
    val FORMATOS_PROPIOS = listOf("mp3", "m4a", "wav")

    /** Las pistas de los menus y las de la partida. */
    fun pistas(onListo: (List<PistaVista>, List<PistaVista>) -> Unit) = enSuHilo("leer las pistas") {
        val menus = vistas(MusicPlaylist.MENUS)
        val partida = vistas(MusicPlaylist.MATCH)
        NeoThreads.runLater { onListo(menus, partida) }
    }

    private fun vistas(lista: MusicPlaylist): List<PistaVista> =
        forge.neo.look.NeoMusic.tracks(lista)
            // Una de un PC (AIFF) que Android no sabe tocar no se ofrece.
            .filter { esFormatoValido(it.fileName) }
            .map { PistaVista(lista, it.fileName, it.label, it.isEnabled, it.isImported) }

    private fun pista(v: PistaVista) =
        forge.neo.look.NeoMusic.tracks(v.lista).firstOrNull { it.fileName == v.fichero }

    /** Que suene o que no.  [onListo] con false si no se pudo. */
    fun alternar(v: PistaVista, onListo: (Boolean) -> Unit) = enSuHilo("cambiar una pista") {
        val t = pista(v)
        val ok = t != null && forge.neo.look.NeoMusic.setEnabled(t, !t.isEnabled)
        if (ok) volverASonar(v.lista)
        NeoThreads.runLater { onListo(ok) }
    }

    /** Borra una tuya (de tu musica y de lo que suena). */
    fun borrar(v: PistaVista, onListo: (Boolean) -> Unit) = enSuHilo("borrar una pista") {
        val t = pista(v)
        val ok = t != null && forge.neo.look.NeoMusic.delete(t)
        if (ok) volverASonar(v.lista)
        NeoThreads.runLater { onListo(ok) }
    }

    /**
     * Trae una cancion del selector del sistema a [lista], y queda sonando.
     *
     * Se copia a un fichero con su nombre de verdad (el selector da un `content://`,
     * no una ruta) y de ahi `NeoMusic.importTrack`, que se queda dos copias: la de
     * tu musica y la que suena.  Si el nombre no trae extension se saca del tipo.
     *
     * @param onListo null si ha ido bien, o lo que hay que decir
     */
    fun importar(context: android.content.Context, uri: android.net.Uri, lista: MusicPlaylist, onListo: (String?) -> Unit) =
        enSuHilo("importar una cancion") {
            val fallo = runCatching { importarYa(context, uri, lista) }.getOrElse { t ->
                Log.w(TAG, "no se pudo importar " + uri + ": " + t)
                forge.neo.android.ui.tr("No se ha podido importar la canción.")
            }
            NeoThreads.runLater { onListo(fallo) }
        }

    private fun importarYa(context: android.content.Context, uri: android.net.Uri, lista: MusicPlaylist): String? {
        val resolver = context.contentResolver
        var nombre = runCatching {
            resolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()?.trim().orEmpty()
        if (nombre.isBlank()) nombre = "cancion"
        var ext = nombre.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext !in FORMATOS_PROPIOS) {
            val porTipo = when (resolver.getType(uri)?.lowercase(Locale.ROOT)) {
                "audio/mpeg", "audio/mp3" -> "mp3"
                "audio/mp4", "audio/x-m4a", "audio/m4a", "audio/aac", "audio/mp4a-latm" -> "m4a"
                "audio/wav", "audio/x-wav", "audio/wave", "audio/vnd.wave" -> "wav"
                else -> null
            } ?: return forge.neo.android.ui.tr("Esa canción no se puede usar: tiene que ser MP3, M4A o WAV.")
            nombre = (if (ext.isEmpty()) nombre else nombre.substringBeforeLast('.')) + "." + porTipo
            ext = porTipo
        }
        // Sin barras ni cosas raras en el nombre del fichero.
        nombre = nombre.map { if (it in "\\/:*?\"<>|") '_' else it }.joinToString("")
        val carpeta = java.io.File(context.cacheDir, "musica-importada").apply { mkdirs() }
        val tmp = java.io.File(carpeta, nombre)
        try {
            resolver.openInputStream(uri)?.use { entrada ->
                tmp.outputStream().use { salida -> entrada.copyTo(salida) }
            } ?: return forge.neo.android.ui.tr("No se ha podido importar la canción.")
            if (tmp.length() == 0L) return forge.neo.android.ui.tr("No se ha podido importar la canción.")
            forge.neo.look.NeoMusic.importTrack(lista, tmp)
                ?: return forge.neo.android.ui.tr("No se ha podido importar la canción.")
        } finally {
            tmp.delete()
        }
        Log.i(TAG, "importada " + nombre + " (" + ext + ") a " + lista)
        volverASonar(lista)
        return null
    }

    /**
     * Si lo que ha cambiado es la lista que suena, se vuelve a empezar: asi
     * marcar, desmarcar o traer una cancion se oye al momento, y no al acabar la
     * que suena.  En [hilo].
     */
    private fun volverASonar(lista: MusicPlaylist) {
        if (!esNuestra() || SoundSystem.instance.currentPlaylist != lista) return
        SoundSystem.instance.setBackgroundMusic(null)
        SoundSystem.instance.setBackgroundMusic(lista)
    }

    /**
     * Vuelta a la musica de los menus.  La llama la mesa al desaparecer, en
     * cualquier modo: la de partida la pone el motor, pero nadie la quita.
     */
    fun menus() = enSuHilo("volver a la musica de los menus") {
        if (esNuestra()) SoundSystem.instance.setBackgroundMusic(MusicPlaylist.MENUS)
    }

    /**
     * Volumen nuevo, 0-100.  Se guarda y se oye al momento.
     *
     * `refreshVolume` basta para la pista que suena; y con 0 no hay pista
     * (`isMuted`), asi que subir desde 0 la arranca solo - `refreshVolume` lo
     * hace cuando hay lista y no hay pista.
     */
    /**
     * @param guardar si se escribe ya en `neo.properties`.  El deslizador pasa
     *   `false` mientras se arrastra - se oye al momento, pero no se escribe el
     *   fichero sesenta veces por segundo - y `true` al soltar.
     */
    fun ponerVolumen(valor: Int, guardar: Boolean = true) {
        val v = valor.coerceIn(0, 100)
        runCatching {
            forge.neo.NeoSettings.setInt(forge.neo.NeoSettings.MUSIC_VOLUME, v)
            if (guardar) forge.neo.NeoSettings.save()
        }
        enSuHilo("cambiar el volumen") {
            forge.neo.NeoSettings.applyAudioToEngine()
            if (!esNuestra()) return@enSuHilo
            if (v == 0) {
                // A 0 se para de verdad y no se queda sonando en silencio: un
                // MediaPlayer a volumen 0 sigue gastando bateria.  La lista se
                // conserva para que subir el volumen la vuelva a arrancar.
                val lista = SoundSystem.instance.currentPlaylist
                SoundSystem.instance.stopBackgroundMusic()
                if (lista != null) SoundSystem.instance.setBackgroundMusic(lista)
            } else {
                SoundSystem.instance.refreshVolume()
            }
        }
    }

    /** El volumen guardado, 0-100. */
    fun volumen(): Int = runCatching {
        forge.neo.NeoSettings.getInt(
            forge.neo.NeoSettings.MUSIC_VOLUME, forge.neo.NeoSettings.MUSIC_VOLUME_DEFAULT)
    }.getOrDefault(10)

    /** Si la aplicacion se ve.  Lo escriben [pausar] y [reanudar]. */
    @Volatile
    private var enPrimerPlano = true

    /**
     * La pista que suena ha muerto (su `MediaPlayer` dio error).  Se apunta en
     * vez de arreglarse al momento si la aplicacion esta minimizada: poner otra
     * pista ahi la haria sonar con la aplicacion fuera de la vista.
     */
    @Volatile
    private var pistaRota = false

    /** La aplicacion pasa a segundo plano: la musica se calla. */
    fun pausar() {
        enPrimerPlano = false
        enSuHilo("pausar la musica") {
            if (esNuestra()) SoundSystem.instance.pause()
        }
    }

    /**
     * Y vuelve.
     *
     * ⚠️ Si la pista murio mientras tanto, `resume` no basta: `SoundSystem`
     * sigue creyendo que tiene una y nunca pide otra, y la aplicacion se queda
     * muda para el resto de la sesion (informe de itch.io, 27-09-2026).  Con
     * la aplicacion minimizada Android puede quitarle el decodificador a un
     * `MediaPlayer` en pausa, y eso llega como error, no como excepcion.
     */
    fun reanudar() {
        enPrimerPlano = true
        enSuHilo("reanudar la musica") {
            if (!esNuestra()) return@enSuHilo
            runCatching { SoundSystem.instance.resume() }
                .onFailure { Log.w(TAG, "la pista no se pudo reanudar: " + it); pistaRota = true }
            if (pistaRota) otraPista()
        }
    }

    /** Descarta la pista muerta y pone otra de la misma lista.  En [hilo]. */
    private fun otraPista() {
        pistaRota = false
        Log.i(TAG, "la pista murio: se pone otra")
        SoundSystem.instance.changeBackgroundTrack()
    }

    /** Lo llama una [Pista] cuando su `MediaPlayer` da error. */
    private fun alMorirUnaPista() {
        pistaRota = true
        enSuHilo("recuperar la musica") {
            if (pistaRota && enPrimerPlano && esNuestra()) otraPista()
        }
    }

    /**
     * Antes de ceder la plataforma a la Aventura: la nuestra se para.
     *
     * Y se espera a que este parada, porque justo despues `GuiBase` pasa a ser
     * la de Forge y lo que quedara sonando ya no lo liberaria nadie - dos
     * musicas encima, que es el fallo del escritorio del 17-09-2026 con otra
     * forma.
     */
    fun pararAntesDeLaAventura() {
        runCatching {
            hilo.submit {
                SoundSystem.instance.stopBackgroundMusic()
                // Y LOS EFECTOS: `SoundSystem` los cachea por tipo sin mirar
                // quien los creo, asi que sin esto la Aventura tocaria nuestros
                // `Efectos` en vez de los suyos de libGDX.  Tambien vacia la
                // cache de rutas, que depende de su carpeta.
                SoundSystem.instance.invalidateSoundCache()
            }.get(2, TimeUnit.SECONDS)
        }.onFailure { Log.w(TAG, "no se pudo parar la musica antes de la Aventura: " + it) }
    }

    /**
     * Al volver de la Aventura, con la plataforma ya recuperada.
     *
     * Tres cosas que Forge deja puestas y que aqui sobran:
     *
     * 1. **Su carpeta de musica.**  `GuiBase.setAdventureDirectory` la busca
     *    PRIMERO, asi que sin quitarla los menus seguirian sonando con la
     *    musica de la Aventura.  Solo la lee `SoundSystem`: es seguro quitarla.
     * 2. **Las listas cacheadas.**  `MusicPlaylist` guarda los ficheros de cada
     *    lista y `invalidateMusicPlaylist` es un aviso de UN solo uso: lo gasta
     *    la primera lista que se relee y las demas se quedan con lo viejo.  Por
     *    eso se relee cada una justo despues de su aviso.
     * 3. **Su pista**, que ya la libero al cerrarse (`Forge.dispose`) pero deja
     *    la lista puesta; y con la lista puesta `setBackgroundMusic(MENUS)` no
     *    hace nada.
     */
    fun alVolverDeLaAventura() = enSuHilo("recuperar la musica tras la Aventura") {
        GuiBase.setAdventureDirectory(null)
        SoundSystem.instance.stopBackgroundMusic()
        // Sus efectos fuera: eran de libGDX, y los nuestros se recrean solos
        // la proxima vez que suenen.  `Forge.dispose` ya lo hace, pero no
        // sabemos si ha llegado antes que esto.
        SoundSystem.instance.invalidateSoundCache()
        for (lista in listOf(MusicPlaylist.MENUS, MusicPlaylist.MATCH)) {
            MusicPlaylist.invalidateMusicPlaylist()
            lista.randomFilename
        }
        forge.neo.NeoSettings.applyAudioToEngine()
        // Y nuestro conjunto otra vez, por si la Aventura lo ha cambiado.
        forge.neo.look.NeoMusic.applyToEngine()
        if (esNuestra()) SoundSystem.instance.setBackgroundMusic(MusicPlaylist.MENUS)
    }

    /** Lo que `AndroidGuiBase.createAudioMusic` le devuelve al motor. */
    fun crear(ruta: String): IAudioMusic? = runCatching { Pista(ruta) }
        .onFailure { Log.w(TAG, "no se pudo abrir " + ruta + ": " + it) }
        .getOrNull()

    /**
     * Una pista, sobre un `MediaPlayer`.
     *
     * Todo va con candado y mirando [liberada]: `SoundSystem` llama a
     * `dispose()` desde un hilo mientras el aviso de fin de pista puede estar
     * llegando por otro, y un `MediaPlayer` ya liberado **lanza** en cuanto se
     * le pregunta algo - incluido `isPlaying`.
     */
    private class Pista(ruta: String) : IAudioMusic {
        private val player = MediaPlayer()
        private var liberada = false

        init {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            player.setDataSource(ruta)
            // Sincrono a proposito: es un fichero local y esto ya corre fuera
            // del hilo de la interfaz (el del motor, o [hilo]).
            player.prepare()
        }

        override fun play(onComplete: Runnable) {
            synchronized(this) {
                if (liberada) return
                // El aviso llega por el hilo principal (quien creo la pista no
                // tiene Looper), y lo que encadena duerme y abre un fichero:
                // fuera de ahi.
                player.setOnCompletionListener {
                    enSuHilo("encadenar la siguiente pista") {
                        if (synchronized(this) { !liberada }) onComplete.run()
                    }
                }
                // CON LA APLICACION FUERA DE LA VISTA, PREPARADA PERO CALLADA
                // (decision 811).  `changeBackgroundTrack` de Forge suena al
                // momento y ademas pone `shouldPlayMusic` a true, o sea que
                // deshace la pausa de [pausar].  Desde que el servicio de la
                // partida (757) mantiene vivo el proceso, Android puede cerrar
                // la pantalla sin cerrarlo: la mesa se va, [menus] pone otra
                // lista y sonaba en otra aplicacion o con el movil bloqueado
                // (Discord, 18-12-2026).  Aqui, en el fondo, valen TODOS los
                // caminos: [menus], el motor al empezar partida, el fin de pista.
                // Al volver, [reanudar] -> `SoundSystem.resume` la arranca.
                if (enPrimerPlano) player.start()
            }
        }

        init {
            // SIN ESTO UN ERROR ES SILENCIO PARA SIEMPRE: el `MediaPlayer` pasa
            // a estado de error, no suena ni lanza, y `SoundSystem` no se entera.
            // Devolver true evita ademas que Android llame al aviso de fin de
            // pista, que encadenaria otra aunque la aplicacion este minimizada.
            player.setOnErrorListener { _, que, extra ->
                Log.w(TAG, "error en la pista (" + que + ", " + extra + ")")
                val era = synchronized(this) { !liberada }
                if (era) alMorirUnaPista()
                true
            }
        }

        override fun pause() {
            synchronized(this) { if (!liberada && player.isPlaying) player.pause() }
        }

        override fun resume() {
            // `start` en estado de error no suena y a veces lanza: que lo sepa
            // [reanudar], que es quien pone otra.
            // Y nada de sonar desde el fondo: `setBackgroundMusic` reanuda la
            // pista guardada sin mirar si se ve la aplicacion (decision 811).
            synchronized(this) { if (!liberada && enPrimerPlano && !player.isPlaying) player.start() }
        }

        override fun stop() {
            synchronized(this) { if (!liberada) runCatching { player.stop() } }
        }

        override fun dispose() {
            synchronized(this) {
                if (liberada) return
                liberada = true
                player.setOnCompletionListener(null)
                runCatching { player.stop() }
                player.release()
            }
        }

        override fun setVolume(value: Float) {
            // LINEAL, y es a proposito: el `AndroidMusic` de libGDX - la musica
            // de la Aventura - le pasa el mismo numero tal cual a su
            // `MediaPlayer`.  Una curva aqui haria que el mismo volumen sonara
            // distinto en el menu y en el mapa, que es justo lo que no puede
            // pasar.
            val v = value.coerceIn(0f, 1f)
            synchronized(this) { if (!liberada) player.setVolume(v, v) }
        }

        override fun isPlaying(): Boolean = synchronized(this) {
            !liberada && player.isPlaying
        }
    }
}
