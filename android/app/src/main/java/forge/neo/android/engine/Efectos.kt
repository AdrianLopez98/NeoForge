package forge.neo.android.engine

import android.media.AudioAttributes
import android.media.MediaMetadataRetriever
import android.media.SoundPool
import android.os.SystemClock
import android.util.Log
import forge.sound.IAudioClip
import forge.sound.SoundEffectType
import forge.sound.SoundSystem
import java.io.File

/**
 * LOS EFECTOS DE SONIDO: girar una tierra, robar, el golpe de un combate.
 *
 * Hermano de [Musica], y con la misma regla: **esto no decide que suena.**
 * `SoundSystem` ya escucha los sucesos de la partida (`HostedMatch` lo suscribe)
 * y traduce cada uno a un efecto con `EventVisualizer`; lo unico que faltaba era
 * el `IAudioClip` - `createAudioClip` devolvia null - y los 39 ficheros de
 * `res/sound`, que no viajaban en el APK (decision 79).  Ver DECISIONES 119.
 *
 * ## Por que `SoundPool` y no `MediaPlayer`
 *
 * Un efecto dura medio segundo y puede sonar diez veces por turno, a veces
 * **encima de si mismo** (cuatro tierras giradas de golpe).  `MediaPlayer` abre
 * el fichero y un decodificador cada vez; `SoundPool` lo decodifica una vez a
 * memoria y lo lanza sin latencia.  Uno solo para toda la aplicacion.
 *
 * ## El volumen
 *
 * `NeoSettings.SOUND_VOLUME`, la clave del escritorio, igual que la musica con
 * la suya.  `SoundSystem` le pasa a cada `play` el `UI_VOL_SOUNDS / 100`, y a la
 * Aventura se le escribe el mismo numero al entrar (ya lo hacia desde la
 * decision 94, pero sin ficheros no sonaba nada).
 */
object Efectos {

    private const val TAG = "NeoEfectos"

    /** Cuantos pueden sonar a la vez.  Un combate grande no pasa de aqui. */
    private const val A_LA_VEZ = 8

    private val pool: SoundPool by lazy {
        SoundPool.Builder()
            .setMaxStreams(A_LA_VEZ)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
            .also { it.setOnLoadCompleteListener { _, id, estado -> alCargar(id, estado) } }
    }

    /** Los que se han pedido tocar antes de estar cargados, por id. */
    private val esperando = HashMap<Int, Clip>()

    /**
     * Lo que `AndroidGuiBase.createAudioClip` le devuelve al motor.
     *
     * `filename` es el nombre del recurso ("tap.mp3"); donde esta de verdad lo
     * decide `SoundSystem.getSoundResource`, que es quien sabe de conjuntos de
     * sonido y de carpetas propias.  Es lo mismo que hace `GuiMobile`.
     */
    fun crear(filename: String): IAudioClip? = runCatching {
        val fichero = SoundSystem.instance.getSoundResource(filename)
        val deForge: IAudioClip? = fichero?.let { Clip(it) }
        // LOS SONIDOS DE NEO FORGE (decision 494): si el evento los tiene, un
        // clip que elige variante en cada reproduccion (forge.neo.sound.NeoSounds,
        // del jar, lo mismo que el escritorio).
        if (forge.neo.sound.NeoSounds.has(filename)) Monton(filename, deForge) else deForge
    }.onFailure { Log.w(TAG, "no se pudo abrir " + filename + ": " + it) }.getOrNull()

    private val extras = HashMap<File, Clip>()

    /**
     * Un sonido de Neo Forge que Forge no tiene (la entrada del comandante,
     * abrir un sobre).  false si no suena (el ajuste apagado).
     */
    fun extra(evento: String): Boolean = runCatching {
        val f = forge.neo.sound.NeoSounds.pick(evento) ?: return false
        val v = forge.neo.sound.NeoSounds.volume()
        if (v > 0f) synchronized(extras) { extras.getOrPut(f) { Clip(f) } }.play(v)
        true
    }.getOrDefault(false)

    /**
     * El clip de un evento con sonidos de Neo Forge.  Forge guarda UN clip por
     * evento y lo reutiliza, asi que la variante al azar se elige en cada
     * reproduccion - y el ajuste vale al momento, sin reiniciar.
     */
    private class Monton(private val nombre: String, private val deForge: IAudioClip?) : IAudioClip {
        private val nuestros = HashMap<File, Clip>()

        @Volatile
        private var ultimo: IAudioClip? = null

        override fun play(value: Float) {
            // Destruir se decide un momento despues, con la carta ya en el
            // cementerio (`forge.neo.sound.DestroySound`, Forge #12500).
            forge.neo.sound.NeoSounds.play(nombre) {
                val f = forge.neo.sound.NeoSounds.pick(nombre)
                val c = if (f == null) deForge else synchronized(nuestros) { nuestros.getOrPut(f) { Clip(f) } }
                c?.let { ultimo = it; it.play(value) }
            }
        }

        override fun isDone(): Boolean = ultimo?.isDone ?: true

        override fun stop() {
            deForge?.stop()
            synchronized(nuestros) { nuestros.values.forEach { it.stop() } }
        }

        override fun loop() {
            deForge?.let { ultimo = it; it.loop() }
        }

        override fun dispose() {
            deForge?.dispose()
            synchronized(nuestros) { nuestros.values.forEach { it.dispose() } }
        }
    }

    /** Uno de muestra, para que el deslizador de Ajustes se oiga al soltarlo. */
    fun muestra() {
        runCatching { SoundSystem.instance.play(SoundEffectType.Tap, false) }
    }

    /** Volumen nuevo, 0-100.  Ver [Musica.ponerVolumen]. */
    fun ponerVolumen(valor: Int, guardar: Boolean = true) {
        runCatching {
            forge.neo.NeoSettings.setInt(forge.neo.NeoSettings.SOUND_VOLUME, valor.coerceIn(0, 100))
            if (guardar) forge.neo.NeoSettings.save()
            // Aqui mismo y no en el hilo de la musica: son dos preferencias en
            // memoria, y la muestra que suena justo despues tiene que leer ya
            // el volumen nuevo.
            forge.neo.NeoSettings.applyAudioToEngine()
        }
    }

    fun volumen(): Int = runCatching {
        forge.neo.NeoSettings.getInt(
            forge.neo.NeoSettings.SOUND_VOLUME, forge.neo.NeoSettings.SOUND_VOLUME_DEFAULT)
    }.getOrDefault(10)

    private fun alCargar(id: Int, estado: Int) {
        val clip = synchronized(esperando) { esperando.remove(id) } ?: return
        if (estado == 0) clip.alCargar() else {
            Log.w(TAG, "no se pudo cargar el efecto " + id + " (estado " + estado + "), se reintentara")
            clip.alFallar()
        }
    }

    /**
     * Un efecto.
     *
     * `SoundPool.load` es asincrono y el primer `play` llega casi siempre antes
     * de que termine - la primera tierra de la partida -, asi que ese se guarda
     * y suena en cuanto el fichero esta listo en vez de perderse.
     *
     * `isDone` lo pide `SoundSystem` para los efectos "sincronizados" (uno a la
     * vez, como el contador de vida).  `SoundPool` no sabe cuando acaba un
     * sonido, asi que se mide la duracion una vez al abrirlo.
     */
    private class Clip(private val fichero: File) : IAudioClip {
        private var id: Int
        private val duracionMs: Long
        private var cargado = false
        /** La carga fallo: el siguiente [play] la repite.  Ver [alFallar]. */
        private var fallido = false
        private var volumenPendiente: Float? = null
        private var stream = 0
        private var acabaEn = 0L
        private var liberado = false

        init {
            // Sin `use`: MediaMetadataRetriever solo es AutoCloseable desde la
            // API 29, y el minSdk es 26.
            val r = MediaMetadataRetriever()
            duracionMs = try {
                r.setDataSource(fichero.absolutePath)
                r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            } catch (e: RuntimeException) {
                null
            } finally {
                runCatching { r.release() }
            } ?: 1000L
            // Bajo el mismo candado que el aviso de carga: si el fichero cargara
            // antes de apuntarlo en `esperando`, el aviso no encontraria a nadie
            // y el primer efecto se perderia.
            id = cargar()
        }

        private fun cargar(): Int = synchronized(esperando) {
            pool.load(fichero.absolutePath, 1).also { esperando[it] = this }
        }

        /**
         * UNA CARGA FALLIDA NO PUEDE SER PARA SIEMPRE.  `SoundSystem` cachea el
         * clip por tipo durante toda la sesion, asi que si este se quedara sin
         * cargar ese efecto no volveria a sonar nunca.  Y falla justo en el caso
         * del informe de itch.io: con la aplicacion minimizada la partida sigue
         * (juega la IA), los efectos que suenan por primera vez se cargan en
         * segundo plano, y hay moviles que ahi no le dan un decodificador a la
         * aplicacion.  Resultado: al volver solo suenan los que ya estaban
         * cargados de antes (girar una tierra) y el resto calla.
         */
        fun alFallar() {
            synchronized(this) {
                fallido = true
                volumenPendiente = null
            }
        }

        fun alCargar() {
            val pendiente = synchronized(this) {
                cargado = true
                volumenPendiente.also { volumenPendiente = null }
            }
            if (pendiente != null) play(pendiente)
        }

        override fun play(value: Float) {
            synchronized(this) {
                if (liberado) return
                val v = value.coerceIn(0f, 1f)
                if (fallido) {
                    fallido = false
                    runCatching { pool.unload(id) }
                    id = cargar()
                    volumenPendiente = v
                    return
                }
                if (!cargado) {
                    volumenPendiente = v
                    return
                }
                stream = pool.play(id, v, v, 1, 0, 1f)
                acabaEn = SystemClock.uptimeMillis() + duracionMs
            }
        }

        override fun isDone(): Boolean = synchronized(this) {
            SystemClock.uptimeMillis() >= acabaEn
        }

        override fun stop() {
            synchronized(this) {
                if (stream != 0) pool.stop(stream)
                acabaEn = 0L
            }
        }

        override fun loop() {
            synchronized(this) {
                if (liberado || !cargado) return
                stream = pool.play(id, 1f, 1f, 1, -1, 1f)
                acabaEn = Long.MAX_VALUE
            }
        }

        override fun dispose() {
            synchronized(this) {
                if (liberado) return
                liberado = true
                if (stream != 0) pool.stop(stream)
                pool.unload(id)
            }
            synchronized(esperando) { esperando.remove(id) }
        }
    }
}
