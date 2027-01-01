package forge.neo.android.aventura

import android.app.Activity
import android.app.ActivityManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.Environment
import android.util.Log
import android.view.WindowManager
import forge.interfaces.IDeviceAdapter
import forge.util.HWInfo
import io.sentry.protocol.Device
import io.sentry.protocol.OperatingSystem
import org.apache.commons.lang3.tuple.Pair
import org.jupnp.DefaultUpnpServiceConfiguration
import org.jupnp.UpnpServiceConfiguration
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.util.Date
import java.util.function.BiFunction

/**
 * LO QUE EL ADVENTURE DE FORGE LE PREGUNTA A LA PLATAFORMA.
 *
 * `forge.Forge` no arranca sin un [IDeviceAdapter]: es como pregunta si hay
 * internet, de que tamanyo es la pantalla o donde estan las descargas.  El
 * Forge oficial de Android tiene el suyo dentro de `forge.app.Main`, que es una
 * `Activity` de 1.070 lineas con su propio splash, sus permisos, su descarga de
 * recursos y sus propios `res/layout`.  Traerla entera seria meter otra
 * aplicacion dentro de esta, asi que de ahi **solo se reproduce lo que el motor
 * de verdad pregunta**, que es esto.
 *
 * ⚠️ **`exit()` NO mata el proceso, y esa es la diferencia que importa.**  En
 * el Forge oficial, salir del Adventure es salir de la aplicacion; aqui es
 * *volver al menu*, con el motor cargado y todo lo demas intacto detras.  Matar
 * el proceso costaria los 46 s de arranque en cada vuelta.
 */
class AdaptadorAndroid(
    private val activity: Activity,
    private val version: String,
) : IDeviceAdapter {

    private val contexto: Context = activity.applicationContext

    private val esTablet: Boolean =
        (contexto.resources.configuration.screenLayout and Configuration.SCREENLAYOUT_SIZE_MASK) >=
            Configuration.SCREENLAYOUT_SIZE_LARGE

    // ---- red ---------------------------------------------------------------
    //
    // Se contesta de verdad, y no "false para que no moleste": con un false la
    // Aventura no bajaria el arte que le falte, y eso se ve como cartas en
    // blanco sin ningun error.  Lo que si hay que evitar - que Forge ofrezca
    // actualizar SU apk - se evita por otro lado, en AventuraBoot.
    private fun hayRed(soloWifi: Boolean): Boolean = runCatching {
        val cm = contexto.getSystemService(Context.CONNECTIVITY_SERVICE)
            as android.net.ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        val wifi = caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
        val movil = caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR)
        if (soloWifi) wifi else (wifi || movil)
    }.getOrDefault(false)

    override fun isConnectedToInternet(): Boolean = hayRed(false)

    override fun isConnectedToWifi(): Boolean = hayRed(true)

    override fun isTablet(): Boolean = esTablet

    override fun getDownloadsDir(): String =
        (contexto.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: contexto.cacheDir)
            .absolutePath + "/"

    override fun getVersionString(): String = version

    // Lo que el Forge oficial saca del feed de commits de GitHub.  Aqui no hay
    // actualizador, asi que no hay cambios que contar: vacio es la respuesta
    // honesta, no un hueco por rellenar.
    override fun getLatestChanges(commitsAtom: String?, desde: Date?, hasta: Date?): String = ""

    override fun getReleaseTag(releaseAtom: String?): String = ""

    override fun openFile(filename: String?): Boolean = false

    /**
     * La casilla "Modo horizontal (requiere reiniciar)" de los ajustes del
     * Adventure (decision 293).  Hasta hoy no hacia nada: Forge pedia reiniciar,
     * se volvia al menu y al entrar la casilla volvia sola a como estaba - un
     * control que no hace lo que parece (principio 1 del escritorio).
     *
     * Ahora escribe NUESTRO ajuste, el de la orientacion de la mesa, que es del
     * que sale la de la Aventura (`aventuraEnVertical`): uno solo, que se
     * cambia desde dos sitios.  Lo llama el hilo de libGDX; el estado vivo es
     * de Compose y va por el hilo principal.
     */
    override fun setLandscapeMode(landscapeMode: Boolean) {
        val modo = if (landscapeMode) forge.neo.android.ui.MESA_HORIZONTAL
            else forge.neo.android.ui.MESA_VERTICAL
        Log.i(AventuraActivity.TAG, "el Adventure pide " +
            (if (landscapeMode) "horizontal" else "vertical") + ": se guarda en la orientacion de la mesa")
        forge.neo.android.ui.Ajustes.escribirInt(forge.neo.android.ui.Ajustes.ORIENTACION_MESA, modo)
        activity.runOnUiThread { forge.neo.android.ui.Ajustes.orientacionMesaViva = modo }
    }

    override fun preventSystemSleep(preventSleep: Boolean) {
        activity.runOnUiThread {
            if (preventSleep) {
                activity.window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                activity.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    /**
     * Reiniciar la Aventura NO es reiniciar la aplicacion: aqui solo se sale.
     * Quien quiera volver a entrar toca la tarjeta otra vez, y de paso se
     * ahorra el arranque del motor.
     */
    override fun restart() = exit()

    override fun exit() {
        Log.i(AventuraActivity.TAG, "el Adventure pide salir: se cierra su Activity")
        activity.runOnUiThread { activity.finish() }
    }

    override fun closeSplashScreen() = Unit

    override fun convertToJPEG(input: InputStream, output: OutputStream) =
        convertir(input, output, Bitmap.CompressFormat.JPEG)

    override fun convertToPNG(input: InputStream, output: OutputStream) =
        convertir(input, output, Bitmap.CompressFormat.PNG)

    private fun convertir(input: InputStream, output: OutputStream, formato: Bitmap.CompressFormat) {
        val mapa = BitmapFactory.decodeStream(input) ?: return
        mapa.compress(formato, 100, output)
        mapa.recycle()
    }

    /**
     * Un WebP para una textura del mapa (Forge #12983, 28-12-2026): libGDX no lo
     * lee y Forge se lo pide a la plataforma.  RGBA y sin premultiplicar, como
     * el suyo: es lo que espera un `Pixmap`.
     */
    override fun decodeWebp(file: File, rgba: BiFunction<Int, Int, ByteBuffer>) {
        val opciones = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inPremultiplied = false
        }
        val mapa = BitmapFactory.decodeFile(file.path, opciones) ?: throw IOException("No es una imagen WebP: $file")
        try {
            mapa.copyPixelsToBuffer(rgba.apply(mapa.width, mapa.height))
        } finally {
            mapa.recycle()
        }
    }

    override fun getRealScreenSize(real: Boolean): Pair<Int, Int> {
        val m = contexto.resources.displayMetrics
        return Pair.of(m.widthPixels, m.heightPixels)
    }

    /**
     * Los mandos.  Con esto Forge enciende SU navegacion por mando en el mapa, asi
     * que solo si el jugador ha elegido jugar con mando (decision 853); si no,
     * vacio, como siempre.  Elegido, nunca vacio: solo se mira al entrar, y el
     * mando se puede encender despues.
     */
    override fun getGamepads(): ArrayList<String> =
        if (forge.neo.android.ui.Mando.activado()) ArrayList(forge.neo.android.ui.Mando.conectados().ifEmpty { listOf("mando") })
        else ArrayList()

    override fun getUpnpPlatformService(): UpnpServiceConfiguration =
        DefaultUpnpServiceConfiguration()

    // `useSystemFilePicker` y `pickFile` se quedan como vienen (no hay): son el
    // selector con el que Forge restaura una copia traida de fuera, desde el
    // 27-12-2026 (#13477). Con `false` su menu sale como hasta ahora.

    companion object {

        /** El portapapeles, lo unico que `Forge.getApp` pide aparte. */
        fun portapapeles(contexto: Context): com.badlogic.gdx.utils.Clipboard =
            object : com.badlogic.gdx.utils.Clipboard {
                private val cm = contexto
                    .getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

                override fun hasContents(): Boolean = contents.isNotEmpty()

                override fun getContents(): String = runCatching {
                    cm.primaryClip?.takeIf { it.itemCount > 0 }
                        ?.getItemAt(0)?.coerceToText(contexto)?.toString().orEmpty()
                }.getOrDefault("")

                override fun setContents(texto: String?) {
                    runCatching { cm.setPrimaryClip(ClipData.newPlainText("Forge", texto)) }
                }
            }

        /**
         * Lo que Forge usa para decidir cuanta memoria de texturas se permite.
         *
         * No es cosmetico: con `totalDeviceRAM` a 0 - que es lo que sale si no
         * se le pasa nada - Forge deja `allowCardBG` apagado y la cache de
         * imagenes en el minimo, y el mapa se ve peor sin que nadie sepa por
         * que.  Se le dice la memoria de verdad del dispositivo.
         */
        fun hardware(contexto: Context): HWInfo {
            val am = contexto.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            am.getMemoryInfo(info)

            val device = Device()
            device.name = Build.MODEL
            device.manufacturer = Build.MANUFACTURER
            device.model = Build.MODEL
            device.memorySize = info.totalMem

            val os = OperatingSystem()
            os.name = "Android"
            os.version = Build.VERSION.RELEASE
            os.rawDescription =
                "Android " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"

            return HWInfo(device, os, false)
        }
    }
}
