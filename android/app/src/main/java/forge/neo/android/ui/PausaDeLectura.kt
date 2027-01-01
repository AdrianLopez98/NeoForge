package forge.neo.android.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import forge.neo.android.engine.MatchHub

/**
 * MIENTRAS ESTO SE PINTA, EL JUGADOR ESTA LEYENDO y la partida espera.
 *
 * Se pone dentro de lo que se lee - la carta ampliada, la pila abierta, el
 * menu de la mesa, los ajustes -, y cuenta al entrar en la composicion y
 * descuenta al salir.  Asi no hay un "leyendo = false" que olvidar en cada
 * forma de cerrar (boton, atras, tocar fuera): se cierre como se cierre,
 * deja de pintarse y descuenta.
 *
 * Fuera de una partida no hace nada: el contador solo lo mira el motor.
 */
@Composable
internal fun ParaLaPartidaMientrasSeVe() {
    DisposableEffect(Unit) {
        MatchHub.empezarALeer()
        onDispose { MatchHub.dejarDeLeer() }
    }
}
