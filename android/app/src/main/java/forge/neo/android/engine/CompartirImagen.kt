package forge.neo.android.engine

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.util.Log
import androidx.core.content.FileProvider
import forge.neo.NeoText
import java.io.File

/** Manda una imagen nuestra a otra aplicacion (decision 918), como las repeticiones (595). */
object CompartirImagen {

    private const val TAG = "NeoForge"

    fun mandar(context: Context, imagen: Bitmap, nombre: String, alAcabar: (Boolean) -> Unit) {
        NeoThreads.onInput {
            val uri = runCatching {
                val dir = File(context.cacheDir, "compartir").apply { mkdirs() }
                // Las de envios anteriores ya no hacen falta.
                dir.listFiles()?.forEach { it.delete() }
                val f = File(dir, nombre)
                f.outputStream().use { check(imagen.compress(Bitmap.CompressFormat.PNG, 100, it)) }
                Log.i(TAG, "imagen para compartir: " + imagen.width + "x" + imagen.height + ", " + f.length())
                FileProvider.getUriForFile(context, context.packageName + ".compartir", f)
            }.onFailure { Log.w(TAG, "no se ha podido preparar la imagen", it) }.getOrNull()
            NeoThreads.runLater {
                alAcabar(
                    uri != null && runCatching {
                        val envio = Intent(Intent.ACTION_SEND).apply {
                            type = "image/png"
                            putExtra(Intent.EXTRA_STREAM, uri)
                            // Para que el menu de compartir pueda ensenyar la miniatura.
                            clipData = ClipData.newRawUri(null, uri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        context.startActivity(
                            Intent.createChooser(envio, NeoText.get("draft.share"))
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    }.onFailure { Log.w(TAG, "no hay con que compartir", it) }.isSuccess,
                )
            }
        }
    }
}
