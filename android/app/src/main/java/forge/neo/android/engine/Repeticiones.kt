package forge.neo.android.engine

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import forge.gamemodes.net.client.ReplayPlayer
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import forge.neo.match.ReplayShare
import java.io.File

/**
 * LAS REPETICIONES (31-10-2026, decision 594): tus ultimas partidas, para
 * volver a verlas.
 *
 * Lo trajo Forge el 16-10-2026 (#12255/#12266): cada partida tuya contra la IA
 * se graba sola (`ReplaySession`) y se guardan las 20 ultimas (`ReplayStore`).
 * Hasta hoy aqui estaba apagado (decision 395) porque no habia visor.
 *
 * Verla es la mesa de siempre montada **como la de un invitado en red**: una
 * grabacion son los mensajes que habria recibido un espectador, y
 * `ReplayPlayer` los pasa por el mismo cliente.  O sea que todo lo de pintar ya
 * lo sabia hacer [AndroidMatchUI] desde la partida en red (decision 158); lo
 * propio de la repeticion vive en ella detras de `isReplay`.  Es lo mismo que
 * hace el escritorio (`NeoApp.playReplay`).
 */
object Repeticiones {

    private const val TAG = "NeoRepeticiones"

    /** Lo que se espera a que la mesa se abra.  En el emulador tarda ~2 s. */
    private const val ESPERA_MAXIMA_MS = 20_000L

    /** La mesa de la ultima que se pidio abrir.  Ver [ver]. */
    @Volatile
    private var ultima: AndroidMatchUI? = null

    /** Si hay una repeticion en la mesa.  Estado de Compose: lo lee la pantalla. */
    var viendo by mutableStateOf(false)
        private set

    /**
     * Las grabadas y las importadas, la partida mas reciente primero.  Lee el
     * disco: fuera del hilo de interfaz.  La logica es la del escritorio
     * (`ReplayShare`, del jar).
     */
    fun lista(): List<ReplayShare.Entry> =
        runCatching { ReplayShare.list() }
            .onFailure { Log.w(TAG, "no se ha podido leer la lista", it) }
            .getOrDefault(emptyList())

    // ------------------------------------------------------------------
    // COMPARTIR E IMPORTAR (31-10-2026, decision 595)
    // ------------------------------------------------------------------

    /**
     * El panel de compartir de Android con la repeticion.  Se copia a
     * `cache/compartir` con un nombre que se entiende ("Ana vs Ajani
     * 2026-10-31 1643.frp") y se sirve por el FileProvider del manifiesto:
     * Android no deja pasar a otra aplicacion un fichero de nuestra carpeta.
     */
    fun compartir(context: Context, entrada: ReplayShare.Entry, alFallar: () -> Unit) {
        NeoThreads.onInput {
            val uri = runCatching {
                val dir = File(context.cacheDir, "compartir").apply { mkdirs() }
                // Las de envios anteriores ya no hacen falta.
                dir.listFiles()?.forEach { it.delete() }
                val copia = File(dir, ReplayShare.shareName(entrada))
                entrada.file.copyTo(copia, overwrite = true)
                FileProvider.getUriForFile(context, context.packageName + ".compartir", copia)
            }.onFailure { Log.w(TAG, "no se ha podido preparar " + entrada.file.name, it) }.getOrNull()
            NeoThreads.runLater {
                if (uri == null) {
                    alFallar()
                    return@runLater
                }
                val envio = Intent(Intent.ACTION_SEND).apply {
                    type = "application/octet-stream"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, entrada.title)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                runCatching {
                    context.startActivity(
                        Intent.createChooser(envio, forge.neo.NeoText.get("replays.share"))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                }.onFailure {
                    Log.w(TAG, "no hay con que compartir", it)
                    alFallar()
                }
            }
        }
    }

    /**
     * Importar la que haya elegido el jugador con el selector de ficheros.
     * [alAcabar] recibe la frase que hay que ensenyar (en su idioma, la del
     * jar) y si ha entrado una nueva, en el hilo de interfaz.
     */
    fun importar(context: Context, uri: Uri, alAcabar: (String, Boolean) -> Unit) {
        NeoThreads.onInput {
            val r = runCatching {
                context.contentResolver.openInputStream(uri)!!.use { ReplayShare.importFrom(it) }
            }.onFailure { Log.w(TAG, "no se ha podido importar " + uri, it) }.getOrNull()
            val texto = r?.message() ?: forge.neo.NeoText.get("replays.importFailed")
            val nueva = r?.outcome == ReplayShare.Outcome.ADDED
            NeoThreads.runLater { alAcabar(texto, nueva) }
        }
    }

    /** Quitar una importada (las grabadas aqui las gestiona Forge). */
    fun quitar(entrada: ReplayShare.Entry, alAcabar: () -> Unit) {
        NeoThreads.onInput {
            runCatching { ReplayShare.remove(entrada) }
            NeoThreads.runLater { alAcabar() }
        }
    }

    /**
     * Abrir una.  La mesa sale sola cuando el motor la abre ([AndroidMatchUI.alAbrir]);
     * si no se puede leer, [alFallar] en el hilo de interfaz.
     */
    fun ver(fichero: File, alFallar: () -> Unit) {
        if (viendo) return
        // UNA ANTERIOR QUE NO LLEGO A ABRIRSE (de otra version, rota) deja a
        // `ReplayPlayer` creyendo que suena: sin pararla, no se abre ninguna mas.
        ultima?.let { ReplayPlayer.stopFor(it, false) }
        if (ReplayPlayer.isPlaying()) return
        val abierta = java.util.concurrent.atomic.AtomicBoolean(false)
        val ui = AndroidMatchUI().also { u ->
            u.alAbrir = {
                Log.i(TAG, "repeticion abierta: " + fichero.name)
                abierta.set(true)
                NeoThreads.runLater { viendo = true }
            }
            // El "Cerrar" del final: se vuelve a la lista como al salir con Atras.
            // Si se cierra sin haberse abierto, es que no se ha podido leer.
            u.alCerrarRepeticion = {
                NeoThreads.runLater { if (abierta.get()) salir() else alFallar() }
            }
        }
        ultima = ui
        // Y si en un rato no ha abierto la mesa ni ha fallado, tampoco va a
        // hacerlo: se para y se dice, en vez de dejar la lista bloqueada.
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            if (!abierta.get() && ultima === ui) {
                Log.w(TAG, "la repeticion no se ha abierto: " + fichero.name)
                ReplayPlayer.stopFor(ui, false)
                alFallar()
            }
        }, ESPERA_MAXIMA_MS)
        // Leer la cabecera es disco: en el hilo de ENTRADA, no en el de interfaz.
        NeoThreads.onInput {
            try {
                ReplayPlayer.play(fichero, ui)
            } catch (t: Throwable) {
                Log.w(TAG, "no se ha podido abrir " + fichero.name, t)
                // Que el reloj de arriba no lo diga otra vez.
                if (ultima === ui) ultima = null
                NeoThreads.runLater { alFallar() }
            }
        }
    }

    /** Dejar de verla y volver a la lista.  Se puede llamar dos veces. */
    fun salir() {
        if (viendo) MatchHub.abandonar()
        viendo = false
    }
}
