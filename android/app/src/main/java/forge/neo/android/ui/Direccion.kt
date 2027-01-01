package forge.neo.android.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection

/**
 * EL ARABE, DE DERECHA A IZQUIERDA (decision 205).
 *
 * La regla es la del escritorio (`forge.neo.ui.Rtl`): los menus se dan la
 * vuelta, como cualquier aplicacion en arabe, y LA MESA NO - es geometria de
 * juego, y las cartas son objetos impresos.
 *
 * Con cualquier otro idioma esto entrega LA MISMA direccion que ya habia: el
 * manifiesto declara `supportsRtl`, asi que quien tiene el movil en hebreo o
 * persa ya veia la aplicacion espejada, y eso no se toca.  Y va siempre por el
 * mismo `CompositionLocalProvider`, sin `if` alrededor del contenido: cambiar de
 * rama al saberse el idioma (que pasa al arrancar el motor) recrearia todo lo
 * de dentro y se perderia su estado.
 */
internal const val ARABE = "ar-MA"

/** Toda la aplicacion: de derecha a izquierda si se juega en arabe. */
@Composable
fun DireccionDelIdioma(contenido: @Composable () -> Unit) {
    val dir = if (Traduccion.idioma == ARABE) LayoutDirection.Rtl else LocalLayoutDirection.current
    CompositionLocalProvider(LocalLayoutDirection provides dir) { contenido() }
}

/**
 * La mesa: de izquierda a derecha SIEMPRE, con el idioma que sea.
 *
 * Antes solo con el arabe, y un movil en hebreo, persa o urdu (RTL del
 * sistema) veia la mesa espejada.  Peor que feo: la mano coloca cada carta con
 * `offset(x)`, que en RTL se espeja, pero el dedo se busca con la x de verdad
 * (`cartaEn`), asi que al tocar la segunda por la izquierda reaccionaba la
 * segunda por la derecha (Discord, 06-11-2026; decision 633).
 */
@Composable
fun MesaSinEspejar(contenido: @Composable () -> Unit) {
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) { contenido() }
}
