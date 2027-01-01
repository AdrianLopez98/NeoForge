package forge.neo.android.engine

import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import forge.neo.android.ui.Ajustes
import forge.neo.update.ItchVersion
import java.util.concurrent.atomic.AtomicBoolean

/**
 * SI HAY UN APK MAS NUEVO EN ITCH.IO (28-09-2026, decision 166).
 *
 * Pedido en itch.io para el PC y traido aqui el mismo dia: quien se baja el
 * APK a mano no se entera de los arreglos si no vuelve a mirar la pagina.
 *
 * **Lo que no depende de nada llega por el jar** (regla 2.2):
 * `forge.neo.update.ItchVersion` pregunta a itch.io, lee su respuesta y
 * compara versiones por numeros.  Aqui solo queda lo que es de Android:
 * CUANDO se pregunta, en que hilo, y que se recuerda.  El canal es el del APK
 * ([ItchVersion.ANDROID_CHANNEL]), que va por su propia numeracion (1.0.x), y
 * se compara con la version del manifiesto, no con la del motor.
 *
 * Y la regla de todo esto, igual que en el PC: **sin internet no pasa nada.**
 * Un hilo propio, tope de cinco segundos, y cualquier fallo es "no se sabe",
 * que se pinta igual que "estas al dia": sin aviso.  Nunca en el hilo
 * principal (ahi Android ni siquiera deja abrir un socket).
 */
object AvisoDeVersion {

    /** Encendido de fabrica; la misma clave que el PC (`NeoSettings.UPDATE_CHECK`). */
    const val ACTIVO = "updateCheck"

    /** La version a la que se le dio "Ahora no".  La misma clave que el PC. */
    const val DESCARTADA = "update.dismissed"

    /** Lo que ha dicho itch.io, o null: sin linea, un error, o aun no ha contestado. */
    var enItch by mutableStateOf<String?>(null)
        private set

    /** Estado y no lectura del fichero: al darle a "Ahora no" el aviso se va en el acto. */
    private var descartada by mutableStateOf<String?>(null)

    private val empezado = AtomicBoolean(false)

    /** Se ha buscado a mano (decision 915): vale aunque los avisos esten apagados. */
    private var aMano by mutableStateOf(false)

    fun activo(): Boolean = Ajustes.leerBool(ACTIVO, true)

    /**
     * Pregunta una vez por proceso.  Se llama al ensenyar el menu, que es el
     * primer sitio donde ya se puede leer `neo.properties`.  Nunca bloquea ni
     * lanza.
     *
     * @param mia la version del APK; si no se entiende, no se pregunta
     */
    fun comprobar(mia: String?) {
        if (ItchVersion.clean(mia) == null || !activo() || !empezado.compareAndSet(false, true)) return
        descartada = Ajustes.leer(DESCARTADA, "").ifBlank { null }
        runCatching {
            Thread({
                val v = runCatching {
                    ItchVersion.fetch(ItchVersion.url(ItchVersion.ANDROID_CHANNEL), "NeoForge-Android/$mia")
                }.getOrNull()
                if (v != null) Handler(Looper.getMainLooper()).post { enItch = v }
            }, "neo-version").apply { isDaemon = true }.start()
        }
    }

    /** La mas nueva, aunque se le haya dado "Ahora no": el puntito del boton. */
    fun nueva(mia: String?): String? =
        if (activo() || aMano) ItchVersion.offerFor(mia, enItch, null) else null

    /** De la que hay que avisar en grande, o null. */
    fun aviso(mia: String?): String? =
        if (activo() || aMano) ItchVersion.offerFor(mia, enItch, descartada) else null

    /**
     * «Buscar actualizaciones», en Ajustes (decision 915).  Una pregunta por
     * pulsacion.  Si hay una nueva se olvida el "Ahora no".
     *
     * @param alSaber en el hilo principal: si se ha podido saber, y la nueva o
     *                null si esta al dia
     */
    fun buscar(mia: String?, alSaber: (Boolean, String?) -> Unit) {
        Thread({
            val v = runCatching {
                if (ItchVersion.clean(mia) == null) null
                else Pruebas.versionEnItch ?: ItchVersion.fetch(ItchVersion.url(ItchVersion.ANDROID_CHANNEL), "NeoForge-Android/$mia")
            }.getOrNull()
            Handler(Looper.getMainLooper()).post {
                val nueva = ItchVersion.offerFor(mia, v, null)
                if (v != null) {
                    enItch = v
                    aMano = true
                }
                if (nueva != null) {
                    descartada = null
                    Ajustes.escribir(DESCARTADA, "")
                }
                alSaber(v != null, nueva)
            }
        }, "neo-version-ahora").apply { isDaemon = true }.start()
    }

    /** "Ahora no": esa version no vuelve a salir en grande.  La siguiente, si. */
    fun descartar(version: String) {
        descartada = version
        Ajustes.escribir(DESCARTADA, version)
    }
}
