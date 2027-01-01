package forge.neo.android.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Los tokens de diseno del proyecto, tal cual estan en la seccion 6 del
 * las notas de diseño de escritorio.
 *
 * Se copian a proposito, aunque hoy no haya ni una carta pintada: si las dos
 * versiones divergen en los colores, dejan de parecer el mismo juego, y el
 * momento de evitarlo es antes de que existan cuarenta pantallas, no despues.
 *
 * No hay tema claro. La mesa es oscura para que brille el arte de las cartas,
 * y eso es una decision de producto, no una preferencia del sistema.
 */
object Neo {
    val Mesa = Color(0xFF12161C)
    val Panel = Color(0xFF1B212A)
    val Borde = Color(0xFF2C3542)
    val Texto = Color(0xFFE6EBF2)
    val TextoSuave = Color(0xFF8D9AAB)
    val Acento = Color(0xFF4A9BE0)
    val Valido = Color(0xFF4FB477)
    val Peligro = Color(0xFFD9534F)
    val Aviso = Color(0xFFE0A63C)

    /**
     * LO QUE YA HAS ELEGIDO en una eleccion de varias.
     *
     * Amarillo y no el ambar de [Aviso]: el ambar ya significa cuatro cosas en
     * la mesa (turno activo, comandante, blanco de un arrastre) y esto tiene
     * que distinguirse **del verde de "se puede elegir" que tiene al lado**.
     * Pedido asi jugando: *"que tuviese un borde amarillo, igual que cuando
     * atacas con una se pone rojo"*.
     */
    val Elegida = Color(0xFFF2D33C)
}

private val esquema = darkColorScheme(
    primary = Neo.Acento,
    onPrimary = Neo.Mesa,
    background = Neo.Mesa,
    onBackground = Neo.Texto,
    surface = Neo.Panel,
    onSurface = Neo.Texto,
    surfaceVariant = Neo.Panel,
    onSurfaceVariant = Neo.TextoSuave,
    outline = Neo.Borde,
    error = Neo.Peligro,
    tertiary = Neo.Valido,
)

private val tipografia = Typography(
    titleLarge = TextStyle(fontSize = 26.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Medium),
    bodyLarge = TextStyle(fontSize = 15.sp),
    bodyMedium = TextStyle(fontSize = 13.sp),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium),
)

/**
 * Tocar un hueco vacio CIERRA EL TECLADO, en toda la app (decision 176).
 *
 * La app va a pantalla completa (`MainActivity`: `hide(systemBars())`), y el
 * boton de "ocultar teclado" de Gboard y HeliBoard vive en la barra de
 * navegacion que escondemos.  Sin esto la unica salida es deslizar desde el
 * borde, que nadie adivina.  Informe de itch.io del 29-09-2026: *"can't hide
 * keyboard. Already tried Gboard and Heliboard"*.
 *
 * Mira en el pase FINAL y no consume nada: si un boton, una carta o un campo
 * de texto ya se han quedado el toque, aqui no se hace nada.
 */
@Composable
fun NeoTheme(
    /** Ver [margenDeBarras].  Solo lo pasa `MainActivity`; la Aventura tiene el suyo (libGDX). */
    esconderBarras: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    MaterialTheme(colorScheme = esquema, typography = tipografia) {
        // El reloj de las foil (decision 252): uno para todas, aqui en la raiz.
        FoilReloj.Motor()
        val foco = LocalFocusManager.current
        val barras = if (esconderBarras != null) margenDeBarras(esconderBarras) else Modifier
        Box(
            Modifier.fillMaxSize().then(barras).pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(pass = PointerEventPass.Final)
                    val arriba = waitForUpOrCancellation(PointerEventPass.Final)
                    if (arriba != null && !arriba.isConsumed) foco.clearFocus()
                }
            },
        ) {
            content()
        }
    }
}

/**
 * LAS BARRAS DEL SISTEMA QUE VUELVEN (decision 410).
 *
 * La app las esconde (`MainActivity.esconderBarras`), pero en algunas tablets
 * vuelven y se quedan: en un Android de antes del 11 basta con abrir el teclado
 * para que el sistema borre la orden.  Reportado en Discord con capturas: el
 * "< Back" y el "Play" de los menus, debajo de la barra de estado y de la de
 * navegacion.  La mesa no lo sufria porque ya deja su sitio a las barras
 * (`safeDrawing`); los menus no.
 *
 * Dos pasos, y el segundo solo si el primero no basta:
 *
 * 1. Si estan a la vista, con la ventana enfocada y sin teclado, **se vuelven
 *    a esconder** (a los 0,7 s, para no pelearse con lo que las haya sacado).
 * 2. Si siguen ahi 1,5 s despues - un movil que no hace caso -, **todo se mete
 *    dentro de ellas**, como la mesa.
 *
 * Con las barras escondidas el hueco vale cero, o sea que **donde ya iba bien no
 * cambia nada**: ni un pixel.  Las que se sacan deslizando desde el borde no
 * cuentan: el sistema las pone por encima y no cambian el hueco.  Y con el
 * teclado abierto no se toca nada: de eso se encargan las decisiones 176 y 318,
 * que costaron lo suyo.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun margenDeBarras(esconder: () -> Unit): Modifier {
    val densidad = androidx.compose.ui.platform.LocalDensity.current
    val direccion = androidx.compose.ui.platform.LocalLayoutDirection.current
    // ⚠️ La de estado y la de navegacion, NO `systemBars`: en Compose esa
    // incluye `captionBar`, el asa que Android 15 pone arriba en las tablets
    // (48 px, siempre a la vista y no se puede esconder).  Con ella, todas las
    // tablets modernas habrian bajado los menus 48 px.  Visto en el emulador.
    val hueco = WindowInsets.statusBars.union(WindowInsets.navigationBars)
    val visibles = hueco.getTop(densidad) > 0 || hueco.getBottom(densidad) > 0 ||
        hueco.getLeft(densidad, direccion) > 0 || hueco.getRight(densidad, direccion) > 0
    val teclado = WindowInsets.isImeVisible
    val enfocada = androidx.compose.ui.platform.LocalWindowInfo.current.isWindowFocused
    var tercas by remember { mutableStateOf(false) }
    LaunchedEffect(visibles, teclado, enfocada) {
        if (!visibles) {
            tercas = false
            return@LaunchedEffect
        }
        // Sin foco (un dialogo del sistema, la cortina de notificaciones) las
        // barras son de otro; al volver el foco las esconde `MainActivity`.
        if (teclado || !enfocada) return@LaunchedEffect
        kotlinx.coroutines.delay(700)
        esconder()
        kotlinx.coroutines.delay(1500)
        tercas = true
    }
    return if (tercas && !teclado) Modifier.windowInsetsPadding(hueco) else Modifier
}

/**
 * PANTALLA CORTA: un movil en horizontal, que no es para lo que esta medida
 * esta interfaz.
 *
 * El objetivo del proyecto es una tablet de 10" en horizontal (seccion 7.2 del
 * las notas de diseño), y ahi el ancho no es el problema: **es el ALTO**.  Los numeros,
 * que es lo que decide esto:
 *
 *     tablet  (Nexus 10)   1280 x  800 dp
 *     movil   (Pixel 7)     914 x  411 dp     <- casi la MITAD de alto
 *
 * La mesa reparte el alto entre las franjas de los jugadores, y encima de eso
 * hay cabecera, mano y barra de botones, que miden lo que miden.  En 411 dp,
 * los 150 de la mano y los 40 sp de la vida se comen la mesa entera y a cada
 * jugador le quedan 90 dp para dos filas de cartas: ilegible.
 *
 * Asi que **no se cambia la interfaz, se encoge el marco**: lo fijo (la mano,
 * la barra del jugador, el numero de la vida, los rellenos) mide menos, y todo
 * lo que sobra se lo quedan las cartas, que crecen con el hueco que hay.  No
 * hay una segunda pantalla que mantener, que es como se acaban teniendo dos
 * mesas distintas y solo una probada.
 *
 * Es un `staticCompositionLocalOf` y no un parametro por dos motivos: lo leen
 * ocho composables a distinta profundidad, y **no cambia mientras se juega**
 * (la orientacion esta fijada a horizontal en el manifest), o sea que no hace
 * falta que Compose siga sus lecturas.
 */
val LocalPantallaCorta = staticCompositionLocalOf { false }

/**
 * A partir de aqui la mesa se aprieta.  520 dp deja fuera a los moviles (411)
 * y dentro a las tablets pequenyas de 7" (~600), que es donde queda el corte
 * natural: por debajo de eso, la mano a 150 dp ya es un tercio de la pantalla.
 */
val PANTALLA_CORTA_BAJO = 520

/**
 * LA PANTALLA ES ESTRECHA: un movil en vertical (decision 281).  Hasta el
 * 09-10-2026 la app entera iba en horizontal y nada se pensaba para menos de
 * ~700 dp de ancho; ahora los menus pueden girar, y en un movil en vertical
 * quedan 411.  Se mide una vez en `MainActivity` (como [LocalPantallaCorta]) y
 * lo leen las cabeceras ([CabeceraDeModo]) y las pantallas de dos columnas
 * ([DosPaneles]) para apilarse en vez de estrujarse: con un `Row`, lo de ancho
 * fijo se queda su sitio y al titulo le tocaba cero - letra a letra.
 *
 * Cambia al girar: es `static`, asi que se recompone todo lo de debajo, que es
 * justo lo que hace falta.
 */
val LocalPantallaEstrecha = staticCompositionLocalOf { false }

/** Por debajo de este ancho (dp) la pantalla es estrecha.  Una tablet de 7" en vertical (~600) no lo es. */
val ANCHO_ESTRECHO = 600

/**
 * Para los paneles que se tragan el toque (`clickable(onClick = {})`, para que
 * tocar dentro no cierre el dialogo): asi el toque en un hueco del panel
 * cierra el teclado, como en el resto de la app.  Ver [NeoTheme].
 */
@Composable
fun cerrarTeclado(): () -> Unit {
    val foco = LocalFocusManager.current
    return { foco.clearFocus() }
}

/**
 * ⚠️ PARA TODO PANEL CON `imePadding` QUE SE PINTE EN LA VENTANA DE LA ACTIVITY
 * (no en un `Dialog`, que tiene la suya y no lo necesita).
 *
 * `MainActivity` no declara `windowSoftInputMode`, asi que al abrirse el
 * teclado Android DESPLAZA la ventana para que se vea el campo... y el panel
 * ademas sube por su cuenta (`imePadding`).  Las dos cosas juntas lo sacan por
 * arriba: el chat de la mesa se quedaba en negro hasta la siguiente tecla
 * (decision 316), importar un mazo salia con el titulo cortado, el campo en
 * una raya y el nombre fuera de la pantalla (decision 317), y en la pregunta
 * de escribir un numero solo se veia el borde de abajo, con Aceptar y Cancelar
 * sin letra (`PromptDialog`, decision 318).  Visto las tres veces en el
 * emulador.
 *
 * Mientras esto este compuesto la ventana pasa a `SOFT_INPUT_ADJUST_RESIZE`
 * (a pantalla completa eso es "no me muevas, ya me apanyo con los insets"), y
 * al salir vuelve a DESPLAZAR, que es lo que tenia.
 *
 * ⚠️ Volver a "lo que tenia" no vale tal cual: lo que tenia es "sin
 * especificar" (0), y eso no se puede devolver - `setSoftInputMode(0)` no toca
 * nada, y aunque lo tocara ViewRootImpl conserva el ajuste anterior.  Hasta el
 * 11-10-2026 se hacia asi, y tras abrir el chat una vez la ventana se quedaba en
 * RESIZE para siempre: un campo bajo, sin `imePadding`, acababa debajo del
 * teclado.  "Sin especificar" Android lo resuelve en DESPLAZAR (Compose no
 * registra vistas de scroll; `dumpsys window` dice `adjust=pan` nada mas
 * arrancar), asi que se pone eso a mano.
 */
@Composable
fun VentanaQuietaConTeclado() {
    val actividad = LocalContext.current.actividad()
    DisposableEffect(actividad) {
        val ventana = actividad?.window
        val antes = ventana?.attributes?.softInputMode
        @Suppress("DEPRECATION")
        ventana?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        val mia = ++generacionTeclado
        onDispose {
            if (ventana != null && antes != null) {
                val ajuste = antes and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST
                // RESIZE tampoco es "lo de antes": es el de otro panel que aun
                // no habia devuelto el suyo (ver devolverCuandoBaje).
                devolverCuandoBaje(
                    ventana,
                    if (ajuste == WindowManager.LayoutParams.SOFT_INPUT_ADJUST_UNSPECIFIED ||
                        ajuste == WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                    ) (antes and WindowManager.LayoutParams.SOFT_INPUT_MASK_ADJUST.inv()) or
                        WindowManager.LayoutParams.SOFT_INPUT_ADJUST_PAN
                    else antes,
                    mia,
                )
            }
        }
    }
}

/**
 * Cuantas veces se ha puesto [VentanaQuietaConTeclado].  Si otro panel con
 * campo se abre antes de que el anterior haya devuelto el modo, la vuelta del
 * viejo NO se aplica: le quitaria el RESIZE al nuevo.
 */
private var generacionTeclado = 0

/**
 * ⚠️ CERRAR EL PANEL CON EL TECLADO ABIERTO DEJABA LA MESA ENCOGIDA (decision
 * 347, Discord: *"if you close the typing field before minimizing the keyboard
 * the screen will remain compressed as if the keyboard is still open"*).
 *
 * Al quitar el panel el teclado seguia arriba, y el modo se devolvia a
 * DESPLAZAR con el teclado delante: la ventana se quedaba con el alto que le
 * habia dejado el RESIZE y Android ya no la estiraba al bajarlo.  Solo se
 * arreglaba saliendo de la partida, o abriendo el teclado y bajandolo otra vez
 * (a veces a la segunda o tercera, segun cuando cayera el cambio).
 *
 * Asi que primero se BAJA el teclado, y el modo de antes se pone cuando ya no
 * esta (se mira cada 50 ms, un segundo como mucho), con un recalculo de los
 * insets y del tamanyo.
 */
private fun devolverCuandoBaje(ventana: android.view.Window, modo: Int, generacion: Int) {
    val vista = ventana.decorView
    runCatching {
        androidx.core.view.WindowCompat.getInsetsController(ventana, vista)
            .hide(androidx.core.view.WindowInsetsCompat.Type.ime())
    }
    var intentos = 0
    val devolver = object : Runnable {
        override fun run() {
            if (generacion != generacionTeclado) return
            val arriba = androidx.core.view.ViewCompat.getRootWindowInsets(vista)
                ?.isVisible(androidx.core.view.WindowInsetsCompat.Type.ime()) == true
            if (arriba && intentos++ < 20) {
                vista.postDelayed(this, 50)
                return
            }
            @Suppress("DEPRECATION")
            ventana.setSoftInputMode(modo)
            androidx.core.view.ViewCompat.requestApplyInsets(vista)
            vista.requestLayout()
        }
    }
    vista.post(devolver)
}

/** La Activity de debajo de un contexto de Compose (puede venir envuelta). */
private fun Context.actividad(): Activity? {
    var c: Context? = this
    while (c is ContextWrapper) {
        if (c is Activity) return c
        c = c.baseContext
    }
    return null
}
