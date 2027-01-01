package forge.neo.android.engine

import forge.neo.android.ui.tr
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import forge.localinstance.properties.ForgeConstants
import forge.neo.card.OfflineArt
import java.io.File
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * TRAER LAS IMAGENES DEL PC EN UN ZIP (24-09-2026, decision 128).
 *
 * Pedido desde itch.io: quien ya tiene miles de cartas bajadas en el PC no
 * quiere volver a bajarlas en el movil.  Y se puede, porque el movil guarda
 * las imagenes **con la misma estructura y los mismos nombres** que el PC
 * (`<cache>/pics/cards/...`, `<cache>/pics/arte/...`: las dos versiones lo
 * calculan con el mismo `ForgeConstants` y el mismo `OfflineArt`).
 *
 * El problema es DONDE: `Android/data/<paquete>/files` es la carpeta privada
 * de la aplicacion, y desde Android 11 ningun gestor de archivos entra ahi.
 * Por eso no se le pide al usuario que descomprima nada: elige el zip con el
 * selector del sistema (que no necesita ningun permiso) y lo descomprime la
 * propia aplicacion.  De paso se evita el otro fallo de `arte.cmd`: lo que
 * escribe `adb` no lo puede leer la app sin un `chmod`; lo que escribe ella, si.
 *
 * **Se acepta el zip tal como lo haria cualquiera** - de la carpeta `pics`,
 * de `cache`, de `datos` entero, o solo de `cards` -: ver [rutaDentroDePics].
 *
 * El estado vive aqui y no en la pantalla por lo mismo que [DescargaDeArte]:
 * tres gigas tardan minutos, y se puede bloquear el movil.  Por eso usa el
 * mismo [ServicioDeArte] en primer plano, y las dos cosas no van a la vez.
 */
object ImportarArte {

    private const val TAG = "NeoImportarArte"

    /** Las carpetas que Forge tiene dentro de `pics`, para reconocer un zip sin ella delante. */
    private val CARPETAS_DE_PICS = setOf(
        "arte", "own", "cards", "tokens", "icons", "symbols", "boosters", "boosterboxes",
        "fatpacks", "precons", "tournamentpacks", "planechase",
    )

    private val EXTENSIONES = setOf("jpg", "jpeg", "png", "webp")

    sealed interface Estado {
        data object Nada : Estado

        /** [leidos] y [total] son bytes del zip; [total] <= 0 si el selector no lo dice. */
        data class Importando(val nombre: String, val leidos: Long, val total: Long, val fotos: Int) : Estado

        data class Hecha(val fotos: Int, val yaEstaban: Int, val ignoradas: Int) : Estado

        data class Parada(val fotos: Int, val motivo: String) : Estado
    }

    /** Lo pinta la fila de Ajustes.  Solo se escribe en el hilo de UI. */
    var estado by mutableStateOf<Estado>(Estado.Nada)
        private set

    val ocupado: Boolean
        get() = estado is Estado.Importando

    @Volatile
    private var cancelado = false
    private var app: Context? = null

    /** Empezar con el zip que ha devuelto el selector. */
    fun empezar(context: Context, uri: Uri) {
        check(NeoThreads.isUiThread()) { "ImportarArte se toca desde el hilo de UI" }
        if (ocupado || DescargaDeArte.ocupado) return
        val ctx = context.applicationContext
        app = ctx

        var nombre = tr("el zip")
        var total = -1L
        runCatching {
            ctx.contentResolver.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val n = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val s = c.getColumnIndex(OpenableColumns.SIZE)
                    if (n >= 0 && !c.isNull(n)) nombre = c.getString(n)
                    if (s >= 0 && !c.isNull(s)) total = c.getLong(s)
                }
            }
        }

        // Las fotos ya van comprimidas (JPEG): descomprimidas ocupan lo mismo
        // que el zip.  Mejor decirlo ANTES que llenar el movil a medias.
        val libres = runCatching { File(ForgeConstants.CACHE_DIR).usableSpace }.getOrDefault(0L)
        if (total > 0 && libres in 1 until total) {
            estado = Estado.Parada(0, tr("No cabe: el zip ocupa {0} MB y en el m\u00f3vil quedan {1} MB libres.", megas(total), megas(libres)))
            return
        }

        cancelado = false
        estado = Estado.Importando(nombre, 0, total, 0)
        ServicioDeArte.encender(ctx)
        Thread({ trabajar(ctx, uri, nombre, total) }, "NeoImportarArte").apply { isDaemon = true }.start()
    }

    /** Parar, desde la fila o desde la notificacion.  Lo ya copiado se queda. */
    fun parar() {
        cancelado = true
    }

    /** Volver al boton (desde [Estado.Hecha] o [Estado.Parada]). */
    fun cerrar() {
        check(NeoThreads.isUiThread()) { "ImportarArte se toca desde el hilo de UI" }
        if (!ocupado) estado = Estado.Nada
    }

    private fun trabajar(ctx: Context, uri: Uri, nombre: String, total: Long) {
        var fotos = 0
        var yaEstaban = 0
        var ignoradas = 0
        var ultimoAviso = 0L
        var final: Estado
        try {
            val raiz = File(ForgeConstants.CACHE_DIR, "pics").canonicalFile
            val entrada = ctx.contentResolver.openInputStream(uri)
                ?: throw IOException("el sistema no deja abrir " + nombre)
            val contador = Contador(entrada.buffered(1 shl 16))
            ZipInputStream(contador).use { zip ->
                val buffer = ByteArray(1 shl 16)
                var e = zip.nextEntry
                while (e != null && !cancelado) {
                    val rel = if (e.isDirectory) null else rutaDentroDePics(e.name)
                    if (e.isDirectory) {
                        // nada: las carpetas se crean al escribir
                    } else if (rel == null) {
                        ignoradas++
                    } else {
                        val destino = File(raiz, rel).canonicalFile
                        // Un zip con "../" no puede escribir fuera de pics.
                        if (!destino.path.startsWith(raiz.path + File.separator)) {
                            ignoradas++
                        } else if (destino.length() > 0) {
                            // Misma ruta es la misma impresion: ya la tiene.
                            yaEstaban++
                        } else {
                            destino.parentFile?.mkdirs()
                            // A un temporal y luego se renombra: si se corta a
                            // mitad, no queda una foto rota con el nombre bueno
                            // (que la siguiente vez se daria por buena).
                            val temporal = File(destino.parentFile, destino.name + ".importando")
                            temporal.outputStream().use { out ->
                                while (true) {
                                    val n = zip.read(buffer)
                                    if (n < 0) break
                                    out.write(buffer, 0, n)
                                }
                            }
                            if (!temporal.renameTo(destino)) {
                                temporal.delete()
                                throw IOException("no se pudo escribir " + destino.name)
                            }
                            fotos++
                        }
                    }
                    val ahora = System.currentTimeMillis()
                    if (ahora - ultimoAviso > 250) {
                        ultimoAviso = ahora
                        val leidos = contador.leidos
                        val f = fotos
                        NeoThreads.runLater {
                            if (estado is Estado.Importando) {
                                estado = Estado.Importando(nombre, leidos, total, f)
                                ServicioDeArte.refrescar()
                            }
                        }
                    }
                    e = zip.nextEntry
                }
            }
            final = when {
                cancelado -> Estado.Parada(fotos, tr("Parado. Lo ya copiado se queda: si vuelves a elegir el mismo zip, se salta lo que ya est\u00e1."))
                fotos == 0 && yaEstaban == 0 -> Estado.Parada(0, tr("En {0} no hay im\u00e1genes de cartas. Tiene que ser un zip de la carpeta pics (o de cache, o de datos) de NeoForge o de Forge.", nombre))
                else -> Estado.Hecha(fotos, yaEstaban, ignoradas)
            }
        } catch (e: Exception) {
            // IOException de un zip roto o de un disco lleno, SecurityException
            // si el proveedor revoca el permiso a mitad: nada de eso tiene que
            // tirar la aplicacion, y lo ya copiado vale.
            Log.e(TAG, "importando " + nombre, e)
            // Android 14+ corta el zip ENTERO en cuanto una entrada trae "../"
            // (ZipPathValidator, antes de que [rutaDentroDePics] la vea).  No
            // escribe nada fuera, pero el mensaje suyo no lo entiende nadie.
            val motivo = if (e is java.util.zip.ZipException &&
                e.message?.startsWith("Invalid zip entry path") == true) {
                tr("El zip trae una ruta con \u00ab..\u00bb y Android no deja seguir ley\u00e9ndolo. Vuelve a comprimir la carpeta pics con el explorador de Windows.")
            } else {
                tr("Se cort\u00f3: {0}.", e.message ?: e.javaClass.simpleName)
            }
            final = Estado.Parada(fotos, motivo + " " + tr("Lo ya copiado se queda."))
        }
        Log.i(TAG, "$nombre: $fotos nuevas, $yaEstaban ya estaban, $ignoradas ignoradas")
        val resultado = final
        NeoThreads.runLater {
            estado = resultado
            // Lo recien copiado tiene que VERSE sin reiniciar: lo mismo que
            // hace la descarga al terminar (DescargaDeArte.alTerminar).
            if (fotos > 0) {
                runCatching { OfflineArt.forget() }
                CardImages.vaciar()
            }
            val aviso = when (resultado) {
                is Estado.Hecha -> tr("Im\u00e1genes importadas: {0} nuevas.", DescargaDeArte.miles(resultado.fotos))
                is Estado.Parada -> resultado.motivo
                else -> null
            }
            app?.let { ServicioDeArte.apagar(it, aviso) }
        }
    }

    /**
     * Donde va esa entrada del zip, relativa a `pics`, o null si no es una foto
     * de carta.
     *
     * Cada uno comprime lo que le parece: la carpeta `pics`, `cache`, `datos`
     * entero, `NeoForge\datos\cache\pics`, o `cards` sola.  Asi que se busca
     * el primer tramo que se llame `pics` y se toma lo que va detras; si no lo
     * hay, el primero que sea una carpeta de las que Forge tiene dentro de
     * `pics` (`cards`, `arte`, `cards-es`...).  Una carpeta de edicion suelta
     * (`M21/`) no se reconoce a proposito: sin saber de donde viene, no se
     * sabe donde va.
     */
    internal fun rutaDentroDePics(nombre: String): String? {
        val partes = nombre.replace('\\', '/').split('/').filter { it.isNotEmpty() && it != "." }
        if (partes.isEmpty() || partes.any { it == ".." }) return null
        if (partes.any { it == "__MACOSX" } || partes.last().startsWith("._")) return null
        val ext = partes.last().substringAfterLast('.', "").lowercase()
        if (ext !in EXTENSIONES) return null

        val pics = partes.indexOfFirst { it.equals("pics", ignoreCase = true) }
        val resto = if (pics >= 0) {
            partes.drop(pics + 1)
        } else {
            val i = partes.indexOfFirst { esCarpetaDePics(it) }
            if (i < 0) return null
            partes.drop(i)
        }
        // Al menos carpeta + fichero: una foto suelta en la raiz de pics no es de nadie.
        if (resto.size < 2) return null
        return resto.joinToString(File.separator)
    }

    private fun esCarpetaDePics(s: String): Boolean {
        val l = s.lowercase()
        return l in CARPETAS_DE_PICS || l.startsWith("cards-")
    }

    fun megas(bytes: Long): String = DescargaDeArte.miles((bytes / (1024 * 1024)).toInt())

    /** El texto de la notificacion, que es lo que se ve con el movil bloqueado. */
    internal fun textoNotificacion(): Pair<String, String> = when (val e = estado) {
        is Estado.Importando -> tr("Importando im\u00e1genes") to
            tr("{0} fotos", DescargaDeArte.miles(e.fotos)) +
            (if (e.total > 0) " - " + porciento(e) + " %" else "")
        else -> tr("Im\u00e1genes de las cartas") to ""
    }

    fun porciento(e: Estado.Importando): Int =
        if (e.total <= 0) 0 else (e.leidos * 100 / e.total).toInt().coerceIn(0, 100)

    /** Cuenta los bytes del zip que se van leyendo: es la unica barra fiable. */
    private class Contador(inner: InputStream) : FilterInputStream(inner) {
        @Volatile
        var leidos = 0L
            private set

        override fun read(): Int {
            val b = super.read()
            if (b >= 0) leidos++
            return b
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            if (n > 0) leidos += n
            return n
        }

        override fun skip(n: Long): Long {
            val s = super.skip(n)
            if (s > 0) leidos += s
            return s
        }
    }
}
