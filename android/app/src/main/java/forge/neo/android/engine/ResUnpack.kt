package forge.neo.android.engine

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipInputStream

/**
 * LOS RECURSOS DEL MOTOR, SACADOS DEL APK.  El paso 8 y la decision 10.
 *
 * Hasta aqui, `res/` llegaba al dispositivo con `adb push`. Eso vale para
 * probar en la maquina que tiene el cable puesto y **no vale para nada mas**:
 * el APK solo arrancaba en un dispositivo que hubiera visto ESTE PC. El
 * requisito del proyecto es que el juego funcione entero sin PC y sin
 * internet, asi que los recursos viajan dentro del APK y se sacan la primera
 * vez que se abre.
 *
 * ---------------------------------------------------------------------------
 * LAS TRES COSAS QUE HAY QUE ENTENDER
 * ---------------------------------------------------------------------------
 *
 * 1. **Va todo en UN zip, no en 55.034 assets sueltos.** `AssetManager.open()`
 *    no puede leer un asset **comprimido** de mas de 1 MB, asi que el zip se
 *    empaqueta sin comprimir (`noCompress` en el build) y se lee de un tiron.
 *    Y sacar 55.034 ficheros de uno en uno tarda minutos en un movil; de un
 *    flujo unico, segundos.
 *
 * 2. **El sello decide si hay que volver a extraer.** Es un fichero de tres
 *    lineas que el empaquetado deja al lado del zip: perfil, cuantos ficheros
 *    y una huella. Si el que hay puesto no coincide con el del APK, se vuelve
 *    a sacar. Sin esto, instalar un APK nuevo con mas recursos dejaria los
 *    viejos y **el modo recien anyadido saldria vacio, sin un solo error** -
 *    que es exactamente el fallo que la seccion 9 del las notas de diseño manda no
 *    repetir.
 *
 * 3. **Si los recursos estan ahi y NO hay sello, no se toca nada.** Eso
 *    significa que los puso `recursos.cmd` a mano, que es como se trabaja en el
 *    emulador de desarrollo. Machacar 290 MB por encima de lo que alguien acaba
 *    de empujar seria el peor regalo posible.
 */
object ResUnpack {

    private const val TAG = "NeoBoot"

    /** El zip y su sello, tal y como los deja `empaquetarRecursos`. */
    private const val ZIP = "res.zip"
    private const val SELLO = "res.sello"

    /** El sello ya instalado, dentro de la propia carpeta que describe. */
    private const val SELLO_PUESTO = ".sello"

    /** Cada cuantos ficheros se avisa del progreso.  Ver [extraer]. */
    private const val CADA = 250

    /**
     * MARCA DE "EXTRAYENDO", FUERA de `res/` (decision 378).  Se pone antes de
     * empezar y se quita al poner el sello.  Si esta al arrancar, la anterior no
     * termino: hay que rehacerla desde limpio.
     *
     * Sin ella, una extraccion cortada dejaba `res/cardsfolder` SIN sello, que
     * [haceFalta] toma por "lo puso recursos.cmd a mano, no se toca": Reintentar
     * arrancaba con media carpeta y fallaba en cadena (falta `tokenscripts`;
     * puesta a mano, faltan los idiomas...).  Solo desinstalar lo arreglaba.
     * Discord, 16-10-2026, Android 8.1.
     */
    private const val EXTRAYENDO = "res.extrayendo"

    /** Lo viejo de una actualizacion, apartado mientras se extrae lo nuevo. */
    private const val VIEJO = "res-viejo"

    /** Trae este APK los recursos dentro? */
    fun hayEnElApk(context: Context): Boolean = selloDelApk(context) != null

    /**
     * Hay que extraer?
     *
     * Las tres respuestas, en orden: no hay nada que extraer, no hay recursos
     * puestos, o los que hay son de otro APK.
     */
    fun haceFalta(context: Context): Boolean {
        val delApk = selloDelApk(context) ?: return false
        // Una extraccion a medias: no son recursos puestos a mano.
        if (File(EngineBoot.assetsDir(context), EXTRAYENDO).exists()) return true
        if (!EngineBoot.recursosPuestos(context)) return true
        val puesto = selloPuesto(context)
            // Recursos sin sello = los empujo  recursos.cmd .  No se tocan...
            // salvo que les falte lo que el motor necesita para arrancar: eso
            // es una extraccion cortada de antes de la marca de arriba (decision
            // 378), no un  recursos.cmd , que siempre lo sube.
            ?: return !completos(File(EngineBoot.assetsDir(context), "res"))
        return puesto != delApk
    }

    /**
     * SACA EL ZIP A DISCO.  Se llama desde el hilo del MOTOR (lo hace
     * [EngineBoot]): son cientos de megas y decenas de miles de ficheros, o
     * sea justo lo que no se hace en el hilo de interfaz.
     *
     * @param onProgreso se llama cada [CADA] ficheros con (hechos, total). El
     *   total sale del sello, porque contar las entradas de un zip obliga a
     *   leerlo entero antes de empezar - y entonces la barra apareceria cuando
     *   ya no hace falta.
     */
    fun extraer(context: Context, onProgreso: (Int, Int) -> Unit) {
        val sello = selloDelApk(context) ?: return
        val total = cuantos(sello)
        val base = EngineBoot.assetsDir(context)
        val raiz = File(base, "res")
        val marca = File(base, EXTRAYENDO)
        val aMedias = marca.exists()
        // Lo apartado por una actualizacion anterior que no llego a borrarse.
        File(base, VIEJO).takeIf { it.exists() }?.deleteRecursively()
        marca.writeText("1")

        // ⚠️ **UNA ACTUALIZACION BORRA LO VIEJO ANTES DE EXTRAER.**
        //
        // Extraer ENCIMA sobrescribe lo que coincide y **deja para siempre lo
        // que el APK nuevo ya no trae**.  No daba ningun error - por eso no se
        // habia visto - pero al quitar del empaquetado las carpetas que esta
        // aplicacion no abre (decision 79) se convertia en 229 MB muertos en
        // el movil de quien ya tenia la version anterior.  Y el dia que una
        // carpeta se renombre, el motor leeria la vieja.
        //
        // Solo se borra cuando hay un sello PUESTO, o sea cuando esto es una
        // actualizacion: en una instalacion limpia no hay nada que borrar, y
        // unos recursos empujados a mano no llegan hasta aqui - `haceFalta`
        // los respeta precisamente por no tener sello.
        //
        // Y NO se borra y se vuelve a crear la MISMA ruta al momento: en el
        // almacenamiento externo de Android 8 (sdcardfs) eso falla a ratos, y
        // la carpeta de un fichero "no existe" justo despues de crearla (Discord,
        // 16-10-2026: FileNotFoundException en adventure/.../esix.dck).  Lo viejo
        // se APARTA con un renombrado y se borra al terminar.  Lo mismo si la
        // anterior se quedo a medias: se empieza de cero.
        val puesto = File(raiz, SELLO_PUESTO)
        if (raiz.exists() && (puesto.isFile || aMedias)) {
            Log.i(TAG, if (aMedias) "extraccion anterior a medias: se empieza de cero"
                else "actualizacion: se aparta res/ antes de extraer")
            val viejo = File(base, VIEJO)
            if (!raiz.renameTo(viejo)) {
                raiz.deleteRecursively()
            }
        }
        carpeta(raiz)

        // El sello se borra ANTES. Si la extraccion se corta a la mitad (se
        // queda sin bateria, se cierra la aplicacion), lo que queda es una
        // carpeta incompleta SIN sello, o sea "hay que volver a extraer". Con
        // el sello puesto de antemano, lo que quedaria es una instalacion rota
        // que se da por buena para siempre.
        puesto.delete()

        val canonica = raiz.canonicalPath + File.separator
        var hechos = 0
        val buffer = ByteArray(64 * 1024)

        context.assets.open(ZIP).use { entrada ->
            ZipInputStream(entrada.buffered(128 * 1024)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val destino = File(raiz, entry.name)
                    // Falla ruidoso: una entrada que se sale de su carpeta es
                    // un zip manipulado, no un caso raro que se ignora.
                    if (!destino.canonicalPath.startsWith(canonica)) {
                        throw SecurityException("entrada fuera de res/: " + entry.name)
                    }
                    if (entry.isDirectory) {
                        carpeta(destino)
                    } else {
                        destino.parentFile?.let { carpeta(it) }
                        abrir(destino).use { salida ->
                            while (true) {
                                val leidos = zip.read(buffer)
                                if (leidos < 0) break
                                salida.write(buffer, 0, leidos)
                            }
                        }
                        hechos++
                        if (hechos % CADA == 0) onProgreso(hechos, total)
                    }
                    zip.closeEntry()
                }
            }
        }

        File(raiz, SELLO_PUESTO).writeText(sello)
        marca.delete()
        File(base, VIEJO).takeIf { it.exists() }?.deleteRecursively()
        onProgreso(hechos, total)
        Log.i(TAG, "recursos extraidos: " + hechos + " ficheros en " + raiz.absolutePath)
    }

    // ------------------------------------------------------------------

    /**
     * Crea la carpeta y COMPRUEBA que existe, con unos reintentos: `mkdirs`
     * puede devolver false sin que nadie lo mire, y el fallo salia luego, en el
     * fichero de dentro.  Si en su sitio hay un FICHERO (una extraccion vieja
     * rara), se quita.
     */
    private fun carpeta(dir: File) {
        repeat(6) { intento ->
            if (dir.isDirectory) return
            if (dir.isFile) dir.delete()
            if (dir.mkdirs() || dir.isDirectory) return
            Thread.sleep(40L * (intento + 1))
        }
        if (!dir.isDirectory) {
            throw java.io.IOException("no se ha podido crear la carpeta " + dir.absolutePath)
        }
    }

    /**
     * Abre el fichero para escribir, con unos reintentos si "no existe" su
     * carpeta (el fallo de sdcardfs de arriba): se vuelve a crear y se prueba
     * otra vez.  Falla al abrir, antes de leer nada del zip, asi que reintentar
     * no pierde datos.
     */
    private fun abrir(destino: File): FileOutputStream {
        var ultimo: java.io.FileNotFoundException? = null
        repeat(6) { intento ->
            try {
                return FileOutputStream(destino)
            } catch (e: java.io.FileNotFoundException) {
                ultimo = e
                Log.w(TAG, "no se pudo abrir " + destino.name + " (intento " + (intento + 1) + "): " + e.message)
                Thread.sleep(40L * (intento + 1))
                destino.parentFile?.let { carpeta(it) }
            }
        }
        throw ultimo ?: java.io.FileNotFoundException(destino.absolutePath)
    }

    /** Lo que el motor abre al arrancar: si falta algo, la carpeta esta a medias. */
    private fun completos(res: File): Boolean =
        listOf("cardsfolder", "tokenscripts", "languages", "editions").all { File(res, it).isDirectory }

    private fun selloDelApk(context: Context): String? = runCatching {
        context.assets.open(SELLO).use { it.readBytes().toString(Charsets.US_ASCII) }
    }.getOrNull()

    private fun selloPuesto(context: Context): String? = runCatching {
        val f = File(File(EngineBoot.assetsDir(context), "res"), SELLO_PUESTO)
        if (f.isFile) f.readText(Charsets.US_ASCII) else null
    }.getOrNull()

    /** El "ficheros=N" del sello.  0 si no se entiende: la barra sale sin fin. */
    private fun cuantos(sello: String): Int = sello.lineSequence()
        .firstOrNull { it.startsWith("ficheros=") }
        ?.removePrefix("ficheros=")
        ?.trim()
        ?.toIntOrNull()
        ?: 0
}
