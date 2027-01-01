package forge.neo.android.engine

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.core.content.FileProvider
import forge.neo.NeoText
import java.io.File

/** Manda algo nuestro a otra aplicacion: una imagen (decision 918) o un texto largo (962), como las repeticiones (595). */
object CompartirImagen {

    private const val TAG = "NeoForge"

    fun mandar(context: Context, imagen: Bitmap, nombre: String, alAcabar: (Boolean) -> Unit) =
        enviar(context, nombre, "image/png", NeoText.get("draft.share"), alAcabar) { f ->
            f.outputStream().use { check(imagen.compress(Bitmap.CompressFormat.PNG, 100, it)) }
            Log.i(TAG, "imagen para compartir: " + imagen.width + "x" + imagen.height + ", " + f.length())
        }

    /** Como archivo y no como texto: Android corta (o tira) un texto de una partida larga. */
    fun mandarTexto(context: Context, texto: String, nombre: String, alAcabar: (Boolean) -> Unit) =
        enviar(context, nombre, "text/plain", NeoText.get("replays.share"), alAcabar) { it.writeText(texto) }

    /** A donde haya dicho el selector de archivos.  [alAcabar] recibe el fallo, o null. */
    fun guardarTexto(context: Context, texto: String, uri: Uri, alAcabar: (String?) -> Unit) {
        NeoThreads.onInput {
            val fallo = runCatching {
                context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(texto.toByteArray()) }
            }.onFailure { Log.w(TAG, "no se ha podido guardar en " + uri, it) }.exceptionOrNull()
            NeoThreads.runLater { alAcabar(fallo?.let { it.message ?: it.javaClass.simpleName }) }
        }
    }

    private fun enviar(
        context: Context, nombre: String, tipo: String, titulo: String,
        alAcabar: (Boolean) -> Unit, escribir: (File) -> Unit,
    ) {
        NeoThreads.onInput {
            val uri = runCatching {
                val dir = File(context.cacheDir, "compartir").apply { mkdirs() }
                // Las de envios anteriores ya no hacen falta.
                dir.listFiles()?.forEach { it.delete() }
                val f = File(dir, nombre)
                escribir(f)
                FileProvider.getUriForFile(context, context.packageName + ".compartir", f)
            }.onFailure { Log.w(TAG, "no se ha podido preparar " + nombre, it) }.getOrNull()
            NeoThreads.runLater {
                alAcabar(
                    uri != null && runCatching {
                        val envio = Intent(Intent.ACTION_SEND).apply {
                            type = tipo
                            putExtra(Intent.EXTRA_STREAM, uri)
                            // Para que el menu de compartir pueda ensenyar la miniatura.
                            clipData = ClipData.newRawUri(null, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(
                            Intent.createChooser(envio, titulo).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }.onFailure { Log.w(TAG, "no hay con que compartir", it) }.isSuccess,
                )
            }
        }
    }
}
