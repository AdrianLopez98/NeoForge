package forge.neo.android

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.util.Log
import java.io.File

/**
 * UNA REPETICION (.frp) QUE LLEGA DE OTRA APP (decision 613, Discord,
 * 03-11-2026: *"imagine if .frp files could directly open on Neo Forge?"*):
 * "Compartir -> Neo Forge" desde Discord, Drive o el gestor de archivos, o
 * "Abrir con" en los que lo ofrezcan.
 *
 * Una Activity aparte, sin ventana, y no `MainActivity` directamente: esa va
 * en modo `standard`, asi que un "Abrir con" la crearia OTRA VEZ encima de la
 * app que lo pide, con su propio menu.  Esta copia el fichero a la cache (no
 * necesita el motor: solo bytes), le pasa la ruta a la `MainActivity` de
 * siempre (`EXTRA_FRP`, que la recoge tambien en `onNewIntent`) y se cierra.
 * Lo que no sea una repeticion lo rechaza la cabecera al importarlo, no la
 * extension: muchas apps mandan el fichero sin nombre ni tipo.
 */
class ReplayReceiverActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val uri = uriDe(intent)
        val copia = uri?.let { copiar(it) }
        if (copia != null) {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    .putExtra(EXTRA_FRP, copia.absolutePath),
            )
        } else {
            Log.w(TAG, "no ha llegado ningun fichero que copiar: " + intent)
        }
        finish()
    }

    private fun uriDe(i: Intent?): Uri? = when (i?.action) {
        Intent.ACTION_VIEW -> i.data
        Intent.ACTION_SEND -> @Suppress("DEPRECATION") (i.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
        else -> null
    }

    /** Copia a la cache con un nombre propio; null si no se puede leer o es enorme. */
    private fun copiar(uri: Uri): File? = runCatching {
        val dir = File(cacheDir, "recibidas").apply { mkdirs() }
        val destino = File(dir, "recibida-" + System.currentTimeMillis() + forge.neo.match.ReplayShare.EXTENSION)
        contentResolver.openInputStream(uri)!!.use { entrada ->
            destino.outputStream().use { salida ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = entrada.read(buf)
                    if (n <= 0) break
                    total += n
                    // Una repeticion son unos KB: mas de 50 MB no lo es.
                    if (total > 50L * 1024 * 1024) error("demasiado grande")
                    salida.write(buf, 0, n)
                }
            }
        }
        destino
    }.onFailure { Log.w(TAG, "no se ha podido copiar " + uri, it) }.getOrNull()

    companion object {
        private const val TAG = "NeoReplay"

        /** La ruta de la repeticion que hay que importar y ver, en el Intent de `MainActivity`. */
        const val EXTRA_FRP = "forge.neo.android.FRP"
    }
}
