package forge.neo.android.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import java.io.File
import java.net.URI

/**
 * POR QUE NO HA LLEGADO CADA IMAGEN (decision 852).
 *
 * Informe 12 de GitHub: a un jugador le faltaba el arte de las cartas nuevas en
 * tres versiones seguidas, a nadie mas le pasaba, y lo unico que lo contaba era
 * un `Log.d` que en su movil no ve nadie.  Aqui se apunta el ULTIMO motivo de
 * cada imagen que falta, para copiarlo desde Ajustes -> Datos y mandarlo.
 *
 * Solo en memoria y con techo: al cerrar el juego se olvida.  Si una imagen
 * llega al final, sale de la lista: lo que queda es lo que falta de verdad.
 *
 * **Nada personal**: ni IP (los errores de Java las llevan dentro, y se
 * quitan), ni el nombre de la wifi, ni que servidor DNS usa: solo si lo hay.
 * En ingles a proposito, como el registro detallado: es para un informe.
 */
object RegistroDeImagenes {

    private const val MAXIMO = 60
    private const val EN_EL_TEXTO = 25

    private class Fallo(val cuando: Long, val servidor: String, val motivo: String, val veces: Int)

    /** Por fichero de destino, la mas reciente al final. */
    private val fallos = LinkedHashMap<String, Fallo>()
    private var llegadas = 0
    private var intentosFallidos = 0

    /** Una imagen que ha llegado entera a [destino]. */
    fun llego(destino: String) = synchronized(fallos) {
        llegadas++
        fallos.remove(nombre(destino))
        Unit
    }

    /** Un intento que no ha salido.  [url] vacia: no se ha llegado a preguntar a nadie. */
    fun fallo(destino: String, url: String, motivo: String) = synchronized(fallos) {
        intentosFallidos++
        val clave = nombre(destino)
        val veces = (fallos.remove(clave)?.veces ?: 0) + 1
        fallos[clave] = Fallo(System.currentTimeMillis(), servidor(url), motivo, veces)
        while (fallos.size > MAXIMO) fallos.remove(fallos.keys.first())
    }

    /**
     * Se pidio tres veces y no contesto nadie: el motor se volvio sin bajarla.
     * Si ya hay un motivo apuntado, vale mas ese.
     */
    fun sinRespuesta(clave: String) {
        synchronized(fallos) {
            val carta = clave.removePrefix("c:").substringBefore("|")
            if (fallos.keys.any { it.substringAfter('/').trimEnd { c -> c.isDigit() } == carta }) return
        }
        fallo(sinFichero(clave), "", "no answer")
    }

    /** Ya se ve (ha llegado por otro camino): fuera de las que no contestaron. */
    fun yaEsta(clave: String) = synchronized(fallos) {
        fallos.remove(sinFichero(clave))
        Unit
    }

    private fun sinFichero(clave: String) = clave.removePrefix("c:").replace("|", " - ").replace('/', '+')

    /** Lo que dice una excepcion, sin direcciones IP. */
    fun motivoDe(t: Throwable): String {
        val mensaje = t.message.orEmpty()
            .substringBefore(" from /")
            .replace(Regex("/[0-9a-fA-F.:]{3,}(%\\w+)?"), "")
            .replace('\n', ' ')
            .take(140)
        return t.javaClass.simpleName + if (mensaje.isBlank()) "" else ": $mensaje"
    }

    /** Lo que se copia. */
    fun comoTexto(context: Context): String {
        val hora = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.ROOT)
        val sb = StringBuilder()
        sb.append("Card images - Neo Forge ").append(version(context))
            .append(" - Android ").append(Build.VERSION.RELEASE).append(" - ").append(Build.MODEL).append('\n')
        sb.append("Network: ").append(red(context)).append('\n')
        // Antes de arrancar el motor no se toca: ForgeConstants a medias revienta (como RegistroDeFallos).
        val listo = EngineBoot.listo()
        val enLinea = if (!listo) null else runCatching {
            forge.model.FModel.getPreferences().getPrefBoolean(
                forge.localinstance.properties.ForgePreferences.FPref.UI_ENABLE_ONLINE_IMAGE_FETCHER
            )
        }.getOrNull()
        sb.append("Download images: ").append(if (enLinea == false) "OFF" else "on")
            .append(" - Scryfall pause: ").append(if (listo && CardImages.hayCorte()) "yes" else "no")
            .append(" - free space: ").append(if (listo) libres() else "?").append('\n')
        synchronized(fallos) {
            sb.append("Since the game was opened: ").append(llegadas).append(" downloaded, ")
                .append(intentosFallidos).append(" failed tries, ").append(fallos.size).append(" still missing")
            fallos.entries.reversed().take(EN_EL_TEXTO).forEach { (clave, f) ->
                sb.append('\n').append(hora.format(java.util.Date(f.cuando))).append("  ").append(clave)
                    .append("  ").append(f.servidor).append("  ").append(f.motivo)
                if (f.veces > 1) sb.append("  x").append(f.veces)
            }
        }
        return sb.toString()
    }

    /** "MSC/Vibranium Dynamo": la carpeta y la carta, sin la ruta del movil. */
    private fun nombre(destino: String): String {
        if (!destino.contains('/')) return destino
        val f = File(destino)
        val n = f.name.replace(Regex("\\.(fullborder|full)?\\.?(jpg|png|webp)$"), "")
        return (f.parentFile?.name?.plus("/") ?: "") + n
    }

    private fun servidor(url: String): String =
        if (url.isBlank()) "-" else runCatching { URI(url.replace(' ', '+').replace("|", "")).host }.getOrNull() ?: "?"

    private fun version(context: Context): String = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull() ?: "?"

    private fun libres(): String = runCatching {
        val b = File(forge.localinstance.properties.ForgeConstants.CACHE_CARD_PICS_DIR).let { d ->
            generateSequence(d) { it.parentFile }.first { it.exists() }.usableSpace
        }
        (b / (1024 * 1024)).toString() + " MB"
    }.getOrDefault("?")

    private fun red(context: Context): String = runCatching {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val red = cm.activeNetwork ?: return@runCatching "none"
        val c = cm.getNetworkCapabilities(red) ?: return@runCatching "none"
        val partes = ArrayList<String>()
        if (c.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) partes.add("Wi-Fi")
        if (c.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) partes.add("mobile data")
        if (c.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) partes.add("cable")
        if (c.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) partes.add("VPN")
        if (partes.isEmpty()) partes.add("other")
        if (!c.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)) partes.add("no internet access")
        if (Build.VERSION.SDK_INT >= 28) {
            val dns = cm.getLinkProperties(red)
            if (dns?.privateDnsServerName != null) partes.add("custom private DNS")
        }
        if (cm.restrictBackgroundStatus == ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED) partes.add("data saver")
        partes.joinToString(", ")
    }.getOrDefault("?")
}
