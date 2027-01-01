package forge.neo.android.engine

import forge.neo.android.ui.tr
import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import android.util.Log
import androidx.core.content.ContextCompat
import java.io.File

/**
 * LOS DATOS EN UNA CARPETA QUE SE VE: `Documents/NeoForge` (24-09-2026, decision 129).
 *
 * Pedido desde itch.io: poder copiar los mazos y las partidas, hacer copia de
 * seguridad y **sincronizarlos con el PC** (Syncthing y compania).  En la
 * carpeta de siempre (`Android/data/<paquete>/files`) no se puede: desde
 * Android 11 ningun gestor de archivos ni ninguna app de sincronizar entra ahi.
 *
 * **Es opcional y viene apagado.**  Cuesta un permiso que asusta ("acceso a
 * todos los archivos"), y la carpeta privada tiene una ventaja que no hay que
 * quitarle a nadie sin preguntar: nadie mas la toca.
 *
 * ## Por que se puede sin tocar el motor
 *
 * Forge saca TODAS sus carpetas de datos de dos rutas - `userDir` y `cacheDir`
 * (`ForgeProfileProperties`) - y en movil las deriva de `ASSETS_DIR`, salvo
 * que esten puestas `forge.ios.userDir` / `forge.ios.cacheDir`: el gancho que
 * Forge usa en iOS para lo mismo (el bundle es de solo lectura).  Se ponen aqui
 * como propiedades del sistema **antes de que nadie toque `ForgeConstants`**, y
 * mazos, preferencias, Quest, Aventura, puzzles resueltos y la cache de
 * imagenes se van solos.  `res/` NO se mueve: sale del APK y no es del jugador.
 *
 * ## La misma forma que la carpeta `datos\` del PC
 *
 * `userDir` es la raiz y `cacheDir` es `raiz/cache` - exactamente lo que
 * escribe `NeoPortable` en el `.exe` de Windows.  Asi `datos\` del PC y
 * `Documents/NeoForge` del movil son **la misma carpeta**, y sincronizar es
 * copiar una encima de la otra.
 *
 * ## La mudanza, al arrancar y no desde Ajustes
 *
 * Se decide en Ajustes, pero se hace en el SIGUIENTE arranque, antes del motor:
 * con el motor cargado, las preferencias y los mazos se estan leyendo y
 * escribiendo mientras se copian.  La eleccion vive en `SharedPreferences` y no
 * en `neo.properties` por lo mismo: ese fichero esta DENTRO de lo que se muda.
 */
object CarpetaPublica {

    private const val TAG = "NeoCarpeta"
    private const val PREFS = "neo_almacen"
    private const val CLAVE_PUBLICA = "publica"
    private const val CLAVE_MUDANZA = "mudanza"
    private const val CLAVE_GALERIA = "galeria_ocultada"

    enum class Mudanza { A_PUBLICA, A_PRIVADA }

    /** `Documents/NeoForge`. */
    fun raiz(): File =
        File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "NeoForge")

    /** La ruta como la vera el jugador en su gestor de archivos. */
    fun rutaVisible(): String = "Documents/NeoForge"

    /** Si el jugador la ha elegido (tenga o no el permiso ahora mismo). */
    fun elegida(context: Context): Boolean = prefs(context).getBoolean(CLAVE_PUBLICA, false)

    /**
     * Si ESTE arranque la esta usando.  Puede no coincidir con [elegida]: si
     * el permiso se ha quitado desde los ajustes de Android, se arranca con la
     * privada - y eso hay que decirlo, ver [sinPermiso].
     */
    @Volatile
    var activa = false
        private set

    /** Elegida, pero sin permiso: los datos de la carpeta publica no se estan viendo. */
    @Volatile
    var sinPermiso = false
        private set

    fun hayPermiso(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Environment.isExternalStorageManager()
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
                PackageManager.PERMISSION_GRANTED
        }

    /** Lo decide Ajustes; se aplica al reiniciar. */
    fun elegir(context: Context, publica: Boolean) {
        if (publica == elegida(context)) return
        prefs(context).edit()
            .putBoolean(CLAVE_PUBLICA, publica)
            .putString(CLAVE_MUDANZA, (if (publica) Mudanza.A_PUBLICA else Mudanza.A_PRIVADA).name)
            .commit() // commit y no apply: justo despues se mata el proceso para reiniciar
    }

    /**
     * La carpeta de datos que se usa AHORA (la de Forge: decks, quest...): la
     * publica si esta activa, o `data/` en la privada.  Despues de [aplicar].
     */
    fun raizDeDatos(assetsDir: File): File = if (activa) raiz() else File(assetsDir, "data")

    /** Si en la carpeta publica ya hay datos (de otra instalacion, o traidos del PC). */
    fun publicaConDatos(): Boolean =
        raiz().listFiles()?.any { it.name != "cache" && !it.name.startsWith(".") } == true

    /**
     * EL GANCHO DEL ARRANQUE.  Hilo del motor, **antes** de `GuiBase.setInterface`
     * y de tocar `ForgeConstants`: despues ya no sirve de nada.
     *
     * @param assetsDir la carpeta privada ([EngineBoot.assetsDir]).
     * @param avisar    para la barra de la pantalla de carga durante la mudanza.
     */
    fun aplicar(context: Context, assetsDir: File, avisar: (String, Int, Int) -> Unit) {
        val p = prefs(context)
        val quiere = p.getBoolean(CLAVE_PUBLICA, false)
        val permiso = hayPermiso(context)
        val privadaData = File(assetsDir, "data")
        val privadaCache = File(assetsDir, "cache")
        val publica = raiz()

        val mudanza = p.getString(CLAVE_MUDANZA, null)?.let { runCatching { Mudanza.valueOf(it) }.getOrNull() }
        if (mudanza != null && permiso) {
            try {
                when (mudanza) {
                    Mudanza.A_PUBLICA -> {
                        // Si ya hay datos alli (del PC, o de antes de desinstalar)
                        // mandan esos: pisarlos con los del movil seria perder
                        // justo lo que se ha querido traer.  Los del movil se
                        // quedan donde estaban, de copia.
                        if (!publicaConDatos()) {
                            copiar(privadaData, publica, pisar = false, mover = false, avisar = avisar,
                                texto = tr("Copiando tus datos a {0}", rutaVisible()))
                        }
                        copiar(privadaCache, File(publica, "cache"), pisar = false, mover = true,
                            avisar = avisar, texto = tr("Moviendo las im\u00e1genes a {0}", rutaVisible()))
                    }
                    Mudanza.A_PRIVADA -> {
                        // Al volver, mandan los de la publica: son los que se
                        // estaban usando.  Y alli se quedan, que son del jugador.
                        copiar(publica, privadaData, pisar = true, mover = false, avisar = avisar,
                            texto = tr("Copiando tus datos a la carpeta de la aplicaci\u00f3n"),
                            saltar = setOf("cache"))
                        copiar(File(publica, "cache"), privadaCache, pisar = false, mover = true,
                            avisar = avisar, texto = tr("Moviendo las im\u00e1genes a la carpeta de la aplicaci\u00f3n"))
                    }
                }
                p.edit().remove(CLAVE_MUDANZA).commit()
            } catch (e: Exception) {
                // No se borra la marca: el siguiente arranque vuelve a intentarlo,
                // y como nunca se pisa lo movido, repetir no cuesta nada.
                Log.e(TAG, "la mudanza ha fallado", e)
            }
        }

        activa = quiere && permiso
        sinPermiso = quiere && !permiso
        if (activa) {
            publica.mkdirs()
            ocultarDeLaGaleria(context, publica)
            System.setProperty("forge.ios.userDir", publica.absolutePath)
            System.setProperty("forge.ios.cacheDir", File(publica, "cache").absolutePath)
            Log.i(TAG, "datos en " + publica.absolutePath)
        } else {
            System.clearProperty("forge.ios.userDir")
            System.clearProperty("forge.ios.cacheDir")
            if (sinPermiso) Log.w(TAG, "elegida la carpeta publica pero sin permiso: se usa la privada")
        }
    }

    /**
     * Que las ~36.000 imagenes de cartas no inunden la Galeria (reportado desde
     * itch.io el 27-09-2026).  En la carpeta privada no pasaba: `Android/data`
     * no lo indexa nadie.  En `Documents` si, y un `.nomedia` es la forma que
     * tiene Android de decir "esto no es multimedia": lo respeta el indexador
     * del sistema, y la Galeria lee de ahi.  Va en la RAIZ y no solo en
     * `cache/` porque tapetes y fundas importados (decisiones 133 y 136)
     * tambien son imagenes, y son copias, no fotos del jugador.
     *
     * No cambia nada mas: los gestores de archivos y las apps de sincronizar
     * van por el sistema de ficheros, no por el indice, y siguen viendolo todo.
     *
     * OJO: el `.nomedia` solo frena lo NUEVO.  Lo que ya estaba indexado se
     * queda en la Galeria hasta que el indexador vuelve a escanear ESA carpeta,
     * y eso lo hace cuando quiere: un jugador lo creo a mano, reinicio, y se le
     * fueron todas las ediciones menos dos (CMM y C16).  Medido en el emulador
     * (Android 17, 27-09-2026): escanear el propio `.nomedia` no quita nada, ni
     * el broadcast MEDIA_SCANNER_SCAN_FILE; escanear una subcarpeta quita solo
     * esa; escanear la RAIZ quita todo el arbol.  Por eso se escanea la raiz,
     * y una vez aunque el `.nomedia` ya exista - si lo puso el jugador, nadie
     * ha pedido todavia ese escaneo.
     */
    private fun ocultarDeLaGaleria(context: Context, raiz: File) {
        val marca = File(raiz, ".nomedia")
        try {
            if (!marca.exists()) {
                marca.createNewFile()
                Log.i(TAG, "creado " + marca)
            }
            val p = prefs(context)
            if (!p.getBoolean(CLAVE_GALERIA, false)) {
                // Asincrono: lo hace el proceso del indexador, no el arranque.
                android.media.MediaScannerConnection.scanFile(
                    context.applicationContext, arrayOf(raiz.absolutePath), null, null)
                p.edit().putBoolean(CLAVE_GALERIA, true).apply()
            }
        } catch (e: Exception) {
            // Un adorno: sin el, la aplicacion funciona igual.
            Log.w(TAG, "no se ha podido ocultar " + raiz + " de la galeria", e)
        }
    }

    /**
     * Copia (o mueve) un arbol.  Fichero a fichero, porque entre
     * `Android/data` y `Documents` un `renameTo` de la carpeta entera no esta
     * garantizado: son el mismo disco, pero el sistema de ficheros de Android
     * (FUSE) decide.
     *
     * @param pisar  si un fichero ya esta en el destino, se sustituye.
     * @param mover  borra el original despues (solo para la cache: se regenera).
     */
    private fun copiar(
        desde: File, hacia: File, pisar: Boolean, mover: Boolean,
        avisar: (String, Int, Int) -> Unit, texto: String, saltar: Set<String> = emptySet(),
    ) {
        if (!desde.isDirectory) return
        val todos = desde.walkTopDown()
            .onEnter { it == desde || it.relativeTo(desde).path.split(File.separatorChar).first() !in saltar }
            .filter { it.isFile }
            .toList()
        if (todos.isEmpty()) return
        var hechos = 0
        avisar(texto, 0, todos.size)
        for (f in todos) {
            val destino = File(hacia, f.relativeTo(desde).path)
            if (!destino.exists() || pisar) {
                destino.parentFile?.mkdirs()
                val movido = mover && !destino.exists() && f.renameTo(destino)
                if (!movido) {
                    val temporal = File(destino.parentFile, destino.name + ".mudando")
                    f.copyTo(temporal, overwrite = true)
                    if (destino.exists()) destino.delete()
                    if (!temporal.renameTo(destino)) throw java.io.IOException("no se pudo escribir " + destino)
                    if (mover) f.delete()
                }
            } else if (mover) {
                // Ya estaba: misma ruta es la misma imagen.
                f.delete()
            }
            hechos++
            if (hechos % 200 == 0 || hechos == todos.size) avisar(texto, hechos, todos.size)
        }
        if (mover) {
            // Las carpetas vacias que deja la mudanza, de abajo arriba.
            desde.walkBottomUp().filter { it.isDirectory && it != desde }.forEach { it.delete() }
        }
        Log.i(TAG, texto + ": " + todos.size + " ficheros")
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
