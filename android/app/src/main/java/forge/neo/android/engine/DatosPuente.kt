package forge.neo.android.engine

import android.content.Context
import android.net.Uri
import android.util.Log
import forge.neo.android.ui.tr
import forge.neo.data.NeoBackup
import java.io.File

/**
 * TUS DATOS EN UN ZIP: exportar e importar (decision 186).
 *
 * Las cuentas son las del jar (`forge.neo.data.NeoBackup`), las mismas que en
 * el escritorio, y el zip es el mismo: la carpeta de datos de Android tiene la
 * forma de la de Windows ([CarpetaPublica]), asi que uno hecho en el PC se
 * importa aqui y al reves.  La Aventura va aparte en el zip y aqui se escribe
 * en `<datos>/adventure`, que es donde la lee Forge en el movil.
 *
 * Android no deja escribir donde se quiera: se exporta a un zip temporal y se
 * copia al sitio que el jugador elige con el selector del sistema; para
 * importar, al reves.  Importar NO escribe ahora: deja el zip preparado y el
 * arranque lo aplica antes de cargar el motor ([EngineBoot]).
 */
object DatosPuente {

    private const val TAG = "NeoDatos"

    /** Lo que paso en la ultima importacion, para ensenyarlo una vez en el menu. */
    @Volatile
    var resultado: java.util.Properties? = null

    fun lugares(context: Context): NeoBackup.Places {
        val raiz = CarpetaPublica.raizDeDatos(EngineBoot.assetsDir(context.applicationContext))
        return NeoBackup.Places(raiz, File(raiz, "adventure"))
    }

    /** En el arranque, antes del motor: aplica lo pendiente y guarda el resultado. */
    fun alArrancar(context: Context): Boolean {
        val l = lugares(context)
        if (!NeoBackup.hasPending(l.root)) return false
        NeoBackup.applyPending(l)
        resultado = NeoBackup.takeResult(l.root)
        Log.i(TAG, "importacion aplicada: " + resultado)
        return true
    }

    /** Lo que ocupa la musica importada, en MB (para la casilla). */
    fun musicaMb(context: Context): Long {
        val r = lugares(context).root
        return (tamanyo(File(r, "neo/music")) + tamanyo(File(r, "custom"))) shr 20
    }

    private fun tamanyo(f: File): Long =
        if (f.isFile) f.length() else f.listFiles()?.sumOf { tamanyo(it) } ?: 0L

    /** Exporta a [destino] (lo que devolvio el selector).  [onListo] con el texto a ensenyar. */
    fun exportar(context: Context, destino: Uri, conMusica: Boolean, onListo: (String) -> Unit) {
        val app = context.applicationContext
        Thread({
            val texto = try {
                val tmp = File(app.cacheDir, "neoforge-export.zip")
                val s = NeoBackup.export(lugares(app), tmp, conMusica,
                    runCatching { forge.neo.NeoVersion.neoVersion() }.getOrDefault(""), "android")
                app.contentResolver.openOutputStream(destino, "w")?.use { out ->
                    tmp.inputStream().use { it.copyTo(out) }
                } ?: throw java.io.IOException("no se puede escribir en el sitio elegido")
                tmp.delete()
                tr("Guardado: {0} ({1} mazos, {2} ficheros).", nombreDe(app, destino), s.decks, s.total())
            } catch (e: Exception) {
                Log.e(TAG, "exportar", e)
                tr("No se ha podido: {0}", e.message ?: e.toString())
            }
            NeoThreads.runLater { onListo(texto) }
        }, "neo-exportar").start()
    }

    /** Copia el zip elegido y dice que trae; `null` si no se pudo leer. */
    fun mirar(context: Context, origen: Uri, onListo: (File?, NeoBackup.Summary?) -> Unit) {
        val app = context.applicationContext
        Thread({
            var f: File? = null
            var s: NeoBackup.Summary? = null
            try {
                val tmp = File(app.cacheDir, "neoforge-import.zip")
                app.contentResolver.openInputStream(origen)?.use { input ->
                    tmp.outputStream().use { input.copyTo(it) }
                }
                f = tmp
                s = NeoBackup.inspect(tmp)
            } catch (e: Exception) {
                Log.e(TAG, "mirar", e)
            }
            NeoThreads.runLater { onListo(f, s) }
        }, "neo-mirar").start()
    }

    /** Lo deja listo para el siguiente arranque.  `null` si bien; si no, el error. */
    fun preparar(context: Context, zip: File, modo: NeoBackup.Mode): String? =
        try {
            NeoBackup.stage(lugares(context).root, zip, modo)
            null
        } catch (e: Exception) {
            Log.e(TAG, "preparar", e)
            e.message ?: e.toString()
        }

    /** El texto del resultado de la ultima importacion, una vez; `null` si no hubo. */
    fun textoDelResultado(): String? {
        val r = resultado ?: return null
        resultado = null
        r.getProperty("error")?.let { return tr("No se ha podido importar") + ". " + tr("No se ha tocado nada. ({0})", it) }
        val from = r.getProperty("from", "").replaceFirstChar { it.uppercase() }.ifEmpty { "?" }
        return if (r.getProperty("mode") == "REPLACE") {
            tr("Todo queda como en la copia de {2} (Neo Forge {3}): {0} ficheros. Lo que había antes está guardado en: {4}",
                r.getProperty("written", "0"), r.getProperty("kept", "0"), from,
                r.getProperty("version", "?"), r.getProperty("backup", ""))
        } else {
            tr("{0} ficheros nuevos de {2} (Neo Forge {3}); {1} que ya tenías se han dejado como estaban. Lo que había antes está guardado en: {4}",
                r.getProperty("written", "0"), r.getProperty("kept", "0"), from,
                r.getProperty("version", "?"), r.getProperty("backup", ""))
        }
    }

    private fun nombreDe(context: Context, uri: Uri): String =
        runCatching {
            context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
        }.getOrNull() ?: (uri.lastPathSegment ?: "zip")
}
