package forge.neo.android.ui

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import android.hardware.input.InputManager
import android.os.Build
import android.os.SystemClock
import android.view.Choreographer
import android.view.InputDevice
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.Window
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import forge.neo.android.engine.EngineBoot
import forge.neo.android.engine.MatchHub
import forge.neo.pad.PadAction
import forge.neo.pad.PadGate
import forge.neo.pad.PadPointer
import forge.neo.pad.PadSettings
import forge.neo.pad.PadState
import java.lang.ref.WeakReference

/**
 * EL MANDO EN ANDROID (decision 853): un puntero que TOCA COMO UN DEDO.
 *
 * Por Bluetooth, por cable o de los que abrazan el movil: Android los entrega
 * todos igual.  La palanca mueve el puntero y la A/✕ es el dedo, asi que ninguna
 * pantalla sabe que hay un mando y no se ha tocado ninguna.  Que hace cada boton
 * y como se mueve lo decide `forge.neo.pad.PadPointer`, el mismo del PC.
 *
 * Apagado de fabrica (Ajustes -> General -> Mando).  Apagado, los eventos pasan de
 * largo tal cual; encendido y sin tocar el mando no hay nada en marcha: el
 * [latido] solo corre mientras una palanca este fuera del centro.
 *
 * Todo en el hilo de interfaz.
 */
object Mando : PadPointer.Output {

    const val GRANDE = 0
    const val MENU = 1

    private val estado = PadState()
    private val puntero = PadPointer(this)

    /** En pixeles de pantalla.  NaN: aun no ha salido. */
    private var x = Float.NaN
    private var y = Float.NaN
    private var visible = false

    private var alto = 1000
    private var latiendo = false
    private var ultimo = 0L

    /** Lo que se esta tocando: la vista y cuando empezo. */
    private var tocando: WeakReference<View>? = null
    private var desde = 0L
    /** Un toque nuestro en marcha: para no confundirlo con el dedo de verdad. */
    private var nuestro = false

    private var ventana: WeakReference<Window>? = null
    private var atras: (() -> Unit)? = null

    /** El boton grande y el del menu de la mesa, en pixeles de pantalla.  Ver [action]. */
    private val botonesDeMesa = arrayOfNulls<Rect>(2)

    /** La mano, que tiene su propio gesto: abre la carta de ese punto y dice si habia. */
    internal var leerEnLaMano: ((Float, Float) -> Boolean)? = null

    /** "Aceptar" de la eleccion abierta, solo si ya has marcado algo.  Lo pone `Elegir`. */
    internal var aceptarEleccion: (() -> Unit)? = null

    fun activado(): Boolean = EngineBoot.listo() && PadSettings.enabled()

    /** Los mandos que ve Android ahora mismo. */
    fun conectados(): List<String> = InputDevice.getDeviceIds().toList().mapNotNull { InputDevice.getDevice(it) }
        .filter { !it.isVirtual && esMando(it.sources) }.map { it.name }.distinct()

    private fun esMando(fuentes: Int) =
        fuentes and InputDevice.SOURCE_GAMEPAD == InputDevice.SOURCE_GAMEPAD ||
            fuentes and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK

    fun ponerBoton(cual: Int, donde: Rect?) {
        botonesDeMesa[cual] = donde
    }

    /**
     * Escucha el mando en esta ventana.
     *
     * @param nuestra si ahora manda nuestra interfaz; en el mapa de la Aventura no,
     *                que ahi el mando es de Forge
     * @param conMapa  si debajo hay una vista de libGDX: ver [ensenyar]
     * @param alVolver lo que hace el boton Atras aqui
     * @param aMedias  si hay delante un menu de Forge: ahi la palanca es nuestra y
     *                 el resto suyo, y la A de quien se movio el ultimo ([PadGate])
     */
    fun enganchar(w: Window, nuestra: () -> Boolean = { true }, conMapa: Boolean = false,
                  aMedias: () -> Boolean = { false }, alVolver: () -> Unit) {
        val antes = w.callback ?: return
        if (antes is Escucha) return
        if (conMapa) deMapa = WeakReference(w)
        w.callback = Escucha(antes, w, nuestra, aMedias, alVolver)
    }

    /**
     * `by` no reparte los metodos con cuerpo de la interfaz de Java, asi que los
     * dos que hay van a mano: si no, dejarian de llegar a la Activity.
     */
    private class Escucha(
        val antes: Window.Callback,
        val w: Window,
        val nuestra: () -> Boolean,
        val aMedias: () -> Boolean,
        val alVolver: () -> Unit,
    ) : Window.Callback by antes {

        private val puerta = PadGate()
        /** La A que se apreto aqui se suelta aqui, mande quien mande ya. */
        private var nuestraA = false

        override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>?, menu: Menu?, deviceId: Int) =
            antes.onProvideKeyboardShortcuts(data, menu, deviceId)

        override fun onPointerCaptureChanged(hasCapture: Boolean) = antes.onPointerCaptureChanged(hasCapture)

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (esMando(event.source) && activado()) {
                if (nuestra()) {
                    if (tecla(event, w, alVolver)) return true
                } else if (event.keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                    val abajo = event.action == KeyEvent.ACTION_DOWN
                    if (nuestraA || abajo && event.repeatCount == 0 && puerta.clicks(aMedias()) &&
                        !forge.neo.adventure.MenuPointer.marked()) {
                        nuestraA = abajo
                        return tecla(event, w, alVolver)
                    }
                } else if (event.keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_RIGHT) {
                    mandaLaCruceta()
                }
            }
            return antes.dispatchKeyEvent(event)
        }

        override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
            if (event.source and InputDevice.SOURCE_JOYSTICK == InputDevice.SOURCE_JOYSTICK &&
                event.actionMasked == MotionEvent.ACTION_MOVE && activado()) {
                if (nuestra()) {
                    vigente = nuestra
                    palancas(event, w, alVolver)
                    return true
                }
                val menu = aMedias()
                if (event.getAxisValue(MotionEvent.AXIS_HAT_X) != 0f || event.getAxisValue(MotionEvent.AXIS_HAT_Y) != 0f) {
                    mandaLaCruceta()
                }
                val mueve = puerta.stick(menu, event.getAxisValue(MotionEvent.AXIS_X).toDouble(),
                    event.getAxisValue(MotionEvent.AXIS_Y).toDouble())
                if (menu) {
                    if (mueve) com.badlogic.gdx.Gdx.app?.postRunnable { forge.neo.adventure.MenuPointer.unmark() }
                    vigente = aMedias
                    palancas(event, w, alVolver, cruceta = false, izquierda = mueve)
                } else {
                    esconder() // andando por el mapa no pinta nada
                }
                // Y a Forge tambien, que la cruceta de casi todos los mandos viene aqui.
            }
            return antes.dispatchGenericMotionEvent(event)
        }

        private fun mandaLaCruceta() {
            puerta.dpad()
            com.badlogic.gdx.Gdx.app?.postRunnable { forge.neo.adventure.MenuPointer.remark() }
            esconder()
        }

        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
            // El dedo de verdad: el puntero se quita de en medio.
            if (!nuestro && event.actionMasked == MotionEvent.ACTION_DOWN) esconder()
            return antes.dispatchTouchEvent(event)
        }

        override fun onWindowFocusChanged(hasFocus: Boolean) {
            if (!hasFocus && ventana?.get() === w) soltarTodo()
            antes.onWindowFocusChanged(hasFocus)
        }
    }

    // ------------------------------------------------------------------ entrada

    private val botones = mapOf(
        KeyEvent.KEYCODE_BUTTON_A to PadState.SOUTH,
        KeyEvent.KEYCODE_BUTTON_B to PadState.EAST,
        KeyEvent.KEYCODE_BUTTON_X to PadState.WEST,
        KeyEvent.KEYCODE_BUTTON_Y to PadState.NORTH,
        KeyEvent.KEYCODE_BUTTON_L1 to PadState.L1,
        KeyEvent.KEYCODE_BUTTON_R1 to PadState.R1,
        KeyEvent.KEYCODE_BUTTON_START to PadState.START,
        KeyEvent.KEYCODE_BUTTON_SELECT to PadState.SELECT,
        KeyEvent.KEYCODE_DPAD_UP to PadState.UP,
        KeyEvent.KEYCODE_DPAD_DOWN to PadState.DOWN,
        KeyEvent.KEYCODE_DPAD_LEFT to PadState.LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT to PadState.RIGHT,
    )

    private fun tecla(e: KeyEvent, w: Window, alVolver: () -> Unit): Boolean {
        val abajo = e.action == KeyEvent.ACTION_DOWN
        when (e.keyCode) {
            // Los que mandan los gatillos como botones y no como ejes.
            KeyEvent.KEYCODE_BUTTON_L2 -> { estado.l2 = if (abajo) 1f else 0f; return true }
            KeyEvent.KEYCODE_BUTTON_R2 -> { estado.r2 = if (abajo) 1f else 0f; return true }
        }
        val b = botones[e.keyCode] ?: return false
        if (e.repeatCount > 0) return true
        preparar(w, alVolver)
        // Antes del cambio: asi el primer boton del mando ya cuenta.
        dar(0.0)
        estado.set(b, abajo)
        dar(0.0)
        latir()
        return true
    }

    /** Si lo que mueve el puntero sigue siendo nuestro: en el mapa la palanca anda. */
    private var vigente: () -> Boolean = { true }

    private fun palancas(e: MotionEvent, w: Window, alVolver: () -> Unit, cruceta: Boolean = true, izquierda: Boolean = true) {
        preparar(w, alVolver)
        dar(0.0)
        estado.leftX = if (izquierda) e.getAxisValue(MotionEvent.AXIS_X) else 0f
        estado.leftY = if (izquierda) e.getAxisValue(MotionEvent.AXIS_Y) else 0f
        estado.rightX = e.getAxisValue(MotionEvent.AXIS_Z)
        estado.rightY = e.getAxisValue(MotionEvent.AXIS_RZ)
        estado.l2 = maxOf(e.getAxisValue(MotionEvent.AXIS_LTRIGGER), e.getAxisValue(MotionEvent.AXIS_BRAKE))
        estado.r2 = maxOf(e.getAxisValue(MotionEvent.AXIS_RTRIGGER), e.getAxisValue(MotionEvent.AXIS_GAS))
        if (!cruceta) {
            latir()
            return
        }
        // La cruceta, que en casi todos es un eje.
        val hx = e.getAxisValue(MotionEvent.AXIS_HAT_X)
        val hy = e.getAxisValue(MotionEvent.AXIS_HAT_Y)
        estado.set(PadState.LEFT, hx < -0.5f)
        estado.set(PadState.RIGHT, hx > 0.5f)
        estado.set(PadState.UP, hy < -0.5f)
        estado.set(PadState.DOWN, hy > 0.5f)
        latir()
    }

    private fun preparar(w: Window, alVolver: () -> Unit) {
        if (ventana?.get() !== w) ventana = WeakReference(w)
        atras = alVolver
        val v = w.decorView
        // La ventana de un dialogo puede ser pequenya: la medida es la pantalla.
        val m = v.resources.displayMetrics
        alto = minOf(m.widthPixels, m.heightPixels)
        if (x.isNaN()) {
            x = m.widthPixels / 2f
            y = m.heightPixels / 2f
        }
    }

    private fun dar(segundos: Double) = puntero.update(estado, segundos, alto.toDouble(), PadSettings.speed())

    /** Si hay algo que se mueve solo mientras se mantiene. */
    private fun quieto() = maxOf(
        kotlin.math.hypot(estado.leftX, estado.leftY), kotlin.math.abs(estado.rightY)) < 0.15f &&
        estado.buttons and (PadState.UP or PadState.DOWN or PadState.LEFT or PadState.RIGHT) == 0

    private fun latir() {
        if (latiendo || quieto()) return
        latiendo = true
        ultimo = 0
        Choreographer.getInstance().postFrameCallback(latido)
    }

    private val latido: Choreographer.FrameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(ahora: Long) {
            if (!vigente()) {
                soltarTodo()
                esconder()
            }
            if (quieto()) {
                latiendo = false
                dar(0.0)
                return
            }
            dar(if (ultimo == 0L) 0.016 else (ahora - ultimo) / 1e9)
            ultimo = ahora
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    /** Al cambiar de ventana o apagarlo: nada se queda apretado ni andando solo. */
    fun soltarTodo() {
        puntero.reset()
        estado.clear()
    }

    // ------------------------------------------------------------------ salida

    override fun move(dx: Double, dy: Double) {
        val m = ventana?.get()?.decorView?.resources?.displayMetrics ?: return
        x = (x + dx.toFloat()).coerceIn(1f, m.widthPixels - 2f)
        y = (y + dy.toFloat()).coerceIn(1f, m.heightPixels - 2f)
        ensenyar()
        tocando?.get()?.let { tocar(it, MotionEvent.ACTION_MOVE) }
    }

    override fun press(down: Boolean) {
        if (down) {
            ensenyar()
            val v = debajo() ?: return
            desde = SystemClock.uptimeMillis()
            tocando = WeakReference(v)
            tocar(v, MotionEvent.ACTION_DOWN)
        } else {
            val v = tocando?.get()
            tocando = null
            if (v != null) tocar(v, MotionEvent.ACTION_UP)
        }
    }

    override fun scroll(notches: Int) {
        val v = debajo() ?: return
        val e = evento(v, MotionEvent.ACTION_SCROLL, x, y, SystemClock.uptimeMillis(),
            InputDevice.SOURCE_MOUSE, -notches.toFloat())
        v.dispatchGenericMotionEvent(e)
        e.recycle()
    }

    /** View/Share mantenido: pararse en la proxima prioridad (`HoldPriority`, del jar). */
    override fun hold(down: Boolean) = forge.neo.match.HoldPriority.hold(down)

    override fun action(action: PadAction) {
        when (action) {
            PadAction.BACK -> atras?.invoke()
            // El toque se lo lleva lo que haya delante, igual que en PASS.
            PadAction.MENU -> botonesDeMesa[MENU]?.let { tocarBoton(it) } ?: atras?.invoke()
            // LEER ES DEJAR EL DEDO: el mismo gesto que abre la carta en todas
            // las pantallas.  Menos en la mano, donde el dedo quieto solo la asoma
            // y, si el motor pregunta, soltarlo CONTESTA.
            PadAction.READ -> {
                val v0 = debajo()
                if (v0 != null && v0 === ventana?.get()?.decorView && Zoom.carta == null && !preguntando() &&
                    leerEnLaMano?.invoke(x, y) == true) {
                    ensenyar()
                    return
                }
                press(true)
                val v = tocando?.get() ?: return
                v.postDelayed({ if (tocando?.get() === v) press(false) },
                    ViewConfiguration.getLongPressTimeout() + 120L)
            }
            // PASAR ES TOCAR EL BOTON GRANDE, no llamar al motor: con un menu o
            // una carta delante el toque se lo lleva lo que hay delante, y pasan
            // las mismas preguntas ("¿sin bloquear?") que con el dedo.
            PadAction.PASS -> {
                // Lo que se revela solo tiene "Entendido": aqui es ese boton
                // (decision 863).  Una pregunta de verdad no se contesta sola.
                val p = MatchHub.pregunta
                if (p is Pregunta.Elegir && p.soloMirar && !MatchHub.mirandoMesa && Zoom.carta == null) {
                    MatchHub.responder(Respuesta.Elegidas(emptyList()))
                    return
                }
                // Y si ya has marcado algo tu, "Aceptar" (decision 892).
                if (p is Pregunta.Elegir && !MatchHub.mirandoMesa && Zoom.carta == null) {
                    aceptarEleccion?.invoke()
                    return
                }
                val r = botonesDeMesa[GRANDE] ?: return
                if (!preguntando()) tocarBoton(r)
            }
            PadAction.UNDO -> if (botonesDeMesa[MENU] != null && Zoom.carta == null && !preguntando()) MatchHub.deshacer()
            PadAction.LOG -> Unit
        }
    }

    private fun tocarBoton(r: Rect) {
        val v = ventana?.get()?.decorView ?: return
        desde = SystemClock.uptimeMillis()
        tocar(v, MotionEvent.ACTION_DOWN, r.center.x, r.center.y)
        tocar(v, MotionEvent.ACTION_UP, r.center.x, r.center.y)
    }

    private fun preguntando() = MatchHub.pregunta != null || MatchHub.preguntandoBloqueo ||
        MatchHub.preguntandoAtaque || MatchHub.preguntaDeFase != null || MatchHub.preguntandoSacrificio != null

    private fun tocar(v: View, accion: Int, px: Float = x, py: Float = y) {
        val e = evento(v, accion, px, py, desde, InputDevice.SOURCE_TOUCHSCREEN, 0f)
        nuestro = true
        try {
            v.dispatchTouchEvent(e)
        } finally {
            nuestro = false
            e.recycle()
        }
    }

    private val sitio = IntArray(2)

    private fun evento(v: View, accion: Int, px: Float, py: Float, abajo: Long, fuente: Int, rueda: Float): MotionEvent {
        v.getLocationOnScreen(sitio)
        val dedo = MotionEvent.PointerProperties().apply {
            id = 0
            toolType = if (fuente == InputDevice.SOURCE_MOUSE) MotionEvent.TOOL_TYPE_MOUSE else MotionEvent.TOOL_TYPE_FINGER
        }
        val donde = MotionEvent.PointerCoords().apply {
            x = px - sitio[0]
            y = py - sitio[1]
            pressure = 1f
            size = 1f
            if (rueda != 0f) setAxisValue(MotionEvent.AXIS_VSCROLL, rueda)
        }
        return MotionEvent.obtain(abajo, SystemClock.uptimeMillis(), accion, 1, arrayOf(dedo), arrayOf(donde),
            0, 0, 1f, 1f, 0, 0, fuente, 0)
    }

    /** Las ventanas de la app, de abajo arriba. */
    private fun ventanas(): List<View> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) WindowInspector.getGlobalWindowViews()
        else listOfNotNull(ventana?.get()?.decorView)

    /** La que recibiria un dedo puesto ahi: la de mas arriba, o la que lo tapa todo. */
    private fun debajo(): View? {
        for (v in ventanas().asReversed()) {
            if (!v.isShown || v.windowToken == null) continue
            val p = v.layoutParams as? WindowManager.LayoutParams ?: return v
            if (p.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE != 0) continue
            v.getLocationOnScreen(sitio)
            if (x >= sitio[0] && y >= sitio[1] && x < sitio[0] + v.width && y < sitio[1] + v.height) return v
            val deja = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
            if (p.flags and deja == 0) return v
        }
        return ventana?.get()?.decorView
    }

    /**
     * Al cerrarse la Activity.  Este objeto vive lo que el proceso, y la Aventura
     * se cierra y se abre dentro del mismo: sin esto se quedaria agarrada entera.
     */
    fun soltarVentana(w: Window) {
        esconder()
        soltarTodo()
        if (ventana?.get() === w) {
            ventana = null
            atras = null
            tocando = null
        }
        if (deMapa?.get() === w) deMapa = null
    }

    // ------------------------------------------------------------------ el dibujo

    /**
     * La flecha va en la capa de encima de CADA ventana (`ViewOverlay`): no ocupa,
     * no recoloca nada y sale tambien sobre un dialogo, que es otra ventana.
     *
     * En la Aventura no vale: el mapa es una SurfaceView, Android da por vacio ese
     * trozo de ventana y lo que haya solo en el overlay no se ve (paso en la
     * prueba).  Ahi es una vista de verdad, y solo mientras la flecha se ve.
     */
    private val flechas = java.util.WeakHashMap<View, Flecha>()
    private var deMapa: WeakReference<Window>? = null
    private var capa: View? = null

    private fun ensenyar() {
        visible = true
        for (v in ventanas()) {
            val f = flechas.getOrPut(v) {
                Flecha(v.resources.displayMetrics.density).also { f ->
                    if (v === deMapa?.get()?.decorView && v is android.view.ViewGroup) {
                        val c = object : View(v.context) {
                            override fun onDraw(canvas: Canvas) = f.draw(canvas)
                        }
                        c.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        v.addView(c, android.view.ViewGroup.LayoutParams(-1, -1))
                        capa = c
                    } else {
                        v.overlay.add(f)
                    }
                }
            }
            v.getLocationOnScreen(sitio)
            f.en(x - sitio[0], y - sitio[1])
            if (v === capa?.parent) capa?.invalidate()
        }
    }

    fun esconder() {
        if (!visible) return
        visible = false
        for ((v, f) in flechas) v.overlay.remove(f)
        flechas.clear()
        // Puede llegar en mitad de un toque: quitarla ahi mismo romperia el reparto.
        val c = capa ?: return
        capa = null
        c.visibility = View.INVISIBLE
        c.post { (c.parent as? android.view.ViewGroup)?.removeView(c) }
    }

    private class Flecha(private val d: Float) : Drawable() {
        private val forma = Path().apply {
            moveTo(0f, 0f)
            lineTo(0f, 20f * d)
            lineTo(5.2f * d, 15.6f * d)
            lineTo(8.6f * d, 23f * d)
            lineTo(12f * d, 21.4f * d)
            lineTo(8.7f * d, 14.2f * d)
            lineTo(15f * d, 14f * d)
            close()
        }
        private val dentro = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFE6EBF2.toInt() }
        private val borde = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFF12161C.toInt()
            style = Paint.Style.STROKE
            strokeWidth = 1.8f * d
            strokeJoin = Paint.Join.ROUND
        }
        private var px = 0f
        private var py = 0f

        fun en(nx: Float, ny: Float) {
            px = nx
            py = ny
            val m = (2 * d).toInt()
            setBounds(nx.toInt() - m, ny.toInt() - m, (nx + 17 * d).toInt() + m, (ny + 25 * d).toInt() + m)
        }

        override fun draw(canvas: Canvas) {
            canvas.save()
            canvas.translate(px, py)
            canvas.drawPath(forma, dentro)
            canvas.drawPath(forma, borde)
            canvas.restore()
        }

        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit
        @Deprecated("De Drawable")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }

    /** Avisa cuando se conecta o se quita un mando, mientras alguien mire (Ajustes). */
    @Composable
    internal fun MirarConectados(alCambiar: () -> Unit) {
        val contexto = androidx.compose.ui.platform.LocalContext.current
        DisposableEffect(Unit) {
            val im = contexto.getSystemService(InputManager::class.java)
            val oyente = object : InputManager.InputDeviceListener {
                override fun onInputDeviceAdded(id: Int) = alCambiar()
                override fun onInputDeviceRemoved(id: Int) = alCambiar()
                override fun onInputDeviceChanged(id: Int) = alCambiar()
            }
            im?.registerInputDeviceListener(oyente, android.os.Handler(android.os.Looper.getMainLooper()))
            onDispose { im?.unregisterInputDeviceListener(oyente) }
        }
    }
}

/**
 * Dentro de un `Dialog` de Compose, que es OTRA ventana y se lleva los botones
 * del mando: sin esto, con uno abierto el mando no haria nada.
 */
@Composable
internal fun MandoEnDialogo(alVolver: () -> Unit) {
    val vista = LocalView.current
    DisposableEffect(vista) {
        (vista.parent as? DialogWindowProvider)?.window?.let { Mando.enganchar(it, alVolver = alVolver) }
        onDispose { Mando.soltarTodo() }
    }
}

/**
 * Los menus flotantes (`Popup`, `DropdownMenu`) con foco son otra ventana SIN
 * `Window`, y el mando se quedaria mudo con uno abierto.  Jugando con mando van
 * sin foco: los botones siguen llegando a la de debajo y el puntero los toca igual.
 * [alCerrar] es lo que hace entonces el boton de volver.
 */
@Composable
internal fun menuConFoco(abierto: Boolean = true, alCerrar: () -> Unit): Boolean {
    val conMando = Mando.activado()
    androidx.activity.compose.BackHandler(enabled = abierto && conMando, onBack = alCerrar)
    return !conMando
}

/** Un boton de la mesa dice donde esta, para el que lo pulsa desde el mando. */
@Composable
internal fun androidx.compose.ui.Modifier.botonDelMando(cual: Int, activo: Boolean = true): androidx.compose.ui.Modifier {
    DisposableEffect(cual) { onDispose { Mando.ponerBoton(cual, null) } }
    if (!activo) {
        androidx.compose.runtime.SideEffect { Mando.ponerBoton(cual, null) }
        return this
    }
    return this.onGloballyPositioned { Mando.ponerBoton(cual, it.boundsInWindow()) }
}
