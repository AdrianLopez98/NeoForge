package forge.neo.android.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect

/**
 * VOLVER AL MODO EN EL QUE ESTABAS (decision 843).
 *
 * Discord, 22-12-2026: en el mapa de Rogue Commander le llamaron por telefono,
 * hablo 3 o 4 minutos y al volver salio el menu.  Son dos casos y cada uno tiene
 * lo suyo:
 *
 * - Android rehace solo la PANTALLA: [PantallaViva] le devuelve la que habia.
 * - Android cierra la APP ENTERA (el proceso): no queda nada en memoria, y lo
 *   unico que sobrevive es el `Bundle` de la Activity.  Ahi se apunta esto - el
 *   modo y si habia una run abierta -, y al acabar de cargar se entra en el modo
 *   y se le da a "Continuar" por ti.  La run ya se guardaba.
 *
 * Quitar la app de recientes o salir por el menu no deja `Bundle`: se empieza en
 * el menu, como siempre.  Todo desde el hilo de interfaz.
 */
object RetomarModo {

    /**
     * La run abierta en el modo que se ve: el nombre de la Quest, o "run" en
     * Ascenso y Rogue.  null = en su portada.  Lo dice cada modo al pintarse.
     */
    var dentro: String? = null

    private var pendiente: String? = null

    /** Lo que dejo apuntado la app antes de cerrarse.  Lo consume [tomar], una vez. */
    fun prepara(run: String?) {
        pendiente = run
    }

    /** La run que hay que abrir al entrar en el modo, o null.  Se gasta. */
    fun tomar(): String? = pendiente.also { pendiente = null }
}

/**
 * Apunta [valor] cada vez que cambia.  Se lee AQUI, en la composicion, y no
 * dentro del `SideEffect`: lo que se lee dentro no hace repintar, y el modo se
 * quedaba apuntado como al arrancar (probado: se volvia al menu).
 */
@Composable
fun <T> Apunta(valor: () -> T, en: (T) -> Unit) {
    val v = valor()
    SideEffect { en(v) }
}
