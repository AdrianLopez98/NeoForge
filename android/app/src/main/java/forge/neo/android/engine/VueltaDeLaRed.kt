package forge.neo.android.engine

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.util.Log

/**
 * AVISA A LAS IMAGENES DE QUE HA VUELTO LA CONEXION (decision 852).
 *
 * **No pregunta nada, ni a Android ni a internet**: se apunta una vez y es
 * Android quien llama.  Sin este aviso, una carta que se quedo sin arte con la
 * red caida seguia asi hasta que algo repintara la mesa.
 *
 * Cuenta como "ha vuelto" una red nueva (tambien pasar de wifi a datos) y la
 * misma red que pasa a tener internet de verdad.  Lo demas que manda Android
 * (la cobertura cambia varias veces por minuto) no llega a [CardImages].
 */
internal object VueltaDeLaRed {

    private var red: Network? = null
    private var conInternet = false

    fun iniciar(context: Context) {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        // Hay moviles que lo niegan (demasiados apuntados): se juega igual, sin esto.
        runCatching {
            cm.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val ahora = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    val vuelve = network != red || (ahora && !conInternet)
                    red = network
                    conInternet = ahora
                    if (vuelve) avisar()
                }

                override fun onLost(network: Network) {
                    if (network == red) {
                        red = null
                        conInternet = false
                    }
                }
            })
        }.onFailure { Log.w("NeoImg", "sin aviso de la red: $it") }
    }

    /** En el hilo de interfaz, que es donde tiene que nacer [CardImages] (decision 805). */
    private fun avisar() {
        if (!EngineBoot.listo()) return
        NeoThreads.runLater { CardImages.haVueltoLaRed() }
    }
}
