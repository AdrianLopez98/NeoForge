package forge.neo.android.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * LA MESA EN VERTICAL (decision 193, pedido en Discord el 02-10-2026).
 *
 * Un jugador forzaba la app en vertical con otra aplicacion: la mesa se le veia
 * bien asi, pero el resto de modos (menus, constructor, Quest, draft...) los
 * necesita en horizontal.  Asi que la orientacion se cambia SOLO mientras hay
 * una mesa en pantalla, y al salir de ella vuelve la de siempre.
 *
 * - [MESA_HORIZONTAL] (de fabrica): como siempre, `sensorLandscape`.
 * - [MESA_SEGUIR_GIRO]: sigue al sensor, vertical u horizontal, pero RESPETA el
 *   bloqueo de giro del sistema (`fullUser`, decision 426): con el giro bloqueado se
 *   queda en la orientacion del movil, como Chrome.  Hasta la 1.0.27 era
 *   `fullSensor`, que giraba aunque el jugador lo hubiera bloqueado.
 * - [MESA_VERTICAL]: fija en vertical (`sensorPortrait`).
 * - [MESA_POR_JUGADORES]: vertical si sois dos y horizontal si sois mas (decision 935).
 *
 * Girar no reinicia la Activity: el manifest declara `configChanges` con
 * orientation y screenSize, asi que el motor y la partida siguen igual.  Y lo
 * que depende del alto (`LocalPantallaCorta`) se mide dentro de un
 * `BoxWithConstraints` en `MainActivity`, asi que se vuelve a medir al girar.
 *
 * **La Aventura, al entrar y no despues.**  Sus duelos se pintan encima del
 * Adventure de libGDX, y Forge mide la pantalla UNA vez al crearse
 * (`Forge.create`): girar debajo cambiaria su superficie con el mapa ya
 * montado.  Asi que la orientacion se decide al abrirla ([aventuraEnVertical],
 * decision 293) y la mesa de sus duelos se queda en la que haya.
 *
 * Se llama desde [TableScreen], el punto por el que pasan todas las mesas
 * (principio 8 del escritorio), y no desde cada modo.
 */
@Composable
internal fun OrientacionDeMesa(idPartida: Int, jugadores: Int) {
    val activity = activityDe(LocalContext.current) ?: return
    if (activity.javaClass.name.endsWith(".AventuraActivity")) return
    // Con "tambien fuera de la partida" la orientacion ya la lleva toda la app
    // (OrientacionDeLaApp): la mesa no tiene nada que cambiar ni que devolver.
    // Salvo segun los jugadores, que ahi la mesa puede no ir como los menus.
    val guardado = remember { Ajustes.leerInt(Ajustes.ORIENTACION_MESA, MESA_HORIZONTAL) }
    val modo = Ajustes.orientacionMesaViva ?: guardado
    if (orientacionEnTodo() && modo != MESA_POR_JUGADORES) return
    // Los que se SENTARON: si a cuatro caen dos, la mesa no se gira a mitad.
    val sentados = remember(idPartida) { IntArray(1) }
    sentados[0] = maxOf(sentados[0], jugadores)
    val orientacion = orientacionDeLaMesa(modo, sentados[0]) ?: return
    DisposableEffect(activity, orientacion) {
        val antes = activity.requestedOrientation
        activity.requestedOrientation = orientacion
        onDispose {
            // Al salir de la mesa, por donde sea (ganar, conceder, error,
            // atras), vuelve lo que habia: horizontal para todo lo demas.
            // Salvo que ahora la lleve toda la app (decision 281).
            activity.requestedOrientation =
                if (orientacionEnTodo()) orientacionPara(Ajustes.orientacionMesaViva ?: guardado)
                else if (antes == ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                else antes
        }
    }
}

/** La de una mesa de [jugadores], o null si todavia no se sabe cuantos sois. */
internal fun orientacionDeLaMesa(modo: Int, jugadores: Int): Int? = when {
    modo != MESA_POR_JUGADORES -> orientacionPara(modo)
    jugadores <= 0 -> null
    jugadores <= 2 -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
}

/**
 * SI LA AVENTURA SE ABRE EN VERTICAL (decision 293, Discord 10-10-2026: *"Adventure
 * mode in portrait in Forge works and looks absolutely fine"*).  El Adventure de
 * Forge trae todas sus pantallas en vertical (`ui/..._portrait.json`); hasta hoy
 * le deciamos siempre "horizontal".
 *
 * Sigue a [Ajustes.ORIENTACION_MESA] aunque los menus vayan en horizontal: el
 * mapa y sus duelos van en la MISMA orientacion (no se puede girar debajo, ver
 * arriba), y quien pone la mesa en vertical quiere los duelos en vertical.
 * "Girar" no puede seguir al movil dentro, asi que se queda como estaba la
 * pantalla al entrar: [giroVertical].
 */
internal fun aventuraEnVertical(giroVertical: Boolean): Boolean =
    when (Ajustes.orientacionMesaViva ?: Ajustes.leerInt(Ajustes.ORIENTACION_MESA, MESA_HORIZONTAL)) {
        // Segun los jugadores, tambien: sus duelos son de dos.
        MESA_VERTICAL, MESA_POR_JUGADORES -> true
        MESA_SEGUIR_GIRO -> giroVertical
        else -> false
    }

/** Si la orientacion de la mesa vale tambien para los menus (decision 281). */
internal fun orientacionEnTodo(): Boolean =
    Ajustes.orientacionTodoViva ?: Ajustes.leerBool(Ajustes.ORIENTACION_TODO, false)

/**
 * TODA LA APP EN LA ORIENTACION DE LA MESA (decision 281).  Va en la raiz de
 * `MainActivity`: con [Ajustes.ORIENTACION_TODO] encendido, la Activity entera
 * gira como diga [Ajustes.ORIENTACION_MESA] (vertical, o seguir el giro); si no,
 * horizontal como siempre y la mesa se las apanya sola ([OrientacionDeMesa]).
 * Girar no reinicia nada: el manifest declara `configChanges`.
 */
@Composable
internal fun OrientacionDeLaApp() {
    val activity = activityDe(LocalContext.current) ?: return
    val todo = orientacionEnTodo()
    val modo = Ajustes.orientacionMesaViva ?: Ajustes.leerInt(Ajustes.ORIENTACION_MESA, MESA_HORIZONTAL)
    DisposableEffect(activity, todo, modo) {
        val o = if (todo) orientacionPara(modo) else ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        activity.requestedOrientation = o
        recordarParaArrancar(activity, o)
        onDispose { }
    }
}

/**
 * LA CARGA, YA EN SU ORIENTACION (decision 429, Discord 18-10-2026: *"I'd like the
 * app to remember portrait"*).  La pantalla de carga sale antes de que se pueda
 * leer `neo.properties` (leerlo antes de que EngineBoot ponga las rutas revienta
 * el arranque entero, ver MainActivity), asi que salia siempre en horizontal, la
 * del manifest, y giraba al llegar al menu.
 *
 * Cada vez que [OrientacionDeLaApp] aplica una orientacion se apunta aqui, en las
 * preferencias de Android, que se leen al instante; y `MainActivity.onCreate` la
 * pone antes del primer fotograma ([orientacionDeArranque]).  Es un espejo, no un
 * ajuste: el de verdad sigue en `neo.properties`, y si discrepan gana el de verdad
 * en cuanto el motor esta listo.  La primerisima vez no hay nada: horizontal.
 */
internal fun recordarParaArrancar(c: Context, orientacion: Int) {
    runCatching {
        c.getSharedPreferences(PREFS_ARRANQUE, Context.MODE_PRIVATE).edit()
            .putInt(CLAVE_ORIENTACION, orientacion).apply()
    }
}

/** La orientacion apuntada por [recordarParaArrancar], o null si no hay ninguna. */
internal fun orientacionDeArranque(c: Context): Int? = runCatching {
    val p = c.getSharedPreferences(PREFS_ARRANQUE, Context.MODE_PRIVATE)
    if (p.contains(CLAVE_ORIENTACION)) p.getInt(CLAVE_ORIENTACION, 0) else null
}.getOrNull()

private const val PREFS_ARRANQUE = "neo.arranque"
private const val CLAVE_ORIENTACION = "orientacion"

/**
 * La orientacion de cada modo, la misma para la mesa y para toda la app.
 *
 * «Girar» es `fullUser` y no `fullSensor` (decision 426, Discord 18-10-2026: *"it ignores
 * the device rotation settings ... apps like google chrome will stay in portrait"*): sigue
 * al sensor solo si el sistema deja girar, y con el giro bloqueado se queda en la del
 * movil.  Horizontal y Vertical siguen siendo `sensor*` a proposito: son orientaciones
 * FORZADAS, y ahi darle la vuelta al movil (cargador a un lado o al otro) tiene que
 * seguir funcionando aunque el giro este bloqueado, como en casi todos los juegos.
 */
internal fun orientacionPara(modo: Int): Int = when (modo) {
    MESA_SEGUIR_GIRO -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
    // Segun los jugadores: esto es lo de los menus; la mesa, en orientacionDeLaMesa.
    MESA_VERTICAL, MESA_POR_JUGADORES -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
    else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
}

private fun activityDe(c: Context): Activity? {
    var x: Context? = c
    while (x is ContextWrapper) {
        if (x is Activity) return x
        x = x.baseContext
    }
    return null
}

/** Los valores de [Ajustes.ORIENTACION_MESA]. */
internal const val MESA_HORIZONTAL = 0
internal const val MESA_SEGUIR_GIRO = 1
internal const val MESA_VERTICAL = 2
internal const val MESA_POR_JUGADORES = 3
