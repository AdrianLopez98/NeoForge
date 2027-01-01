package forge.neo.android.engine

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.atomic.AtomicReference

/**
 * LOS TRES HILOS.  Es la pieza mas importante del proyecto; si algo se cuelga,
 * el 90% de las veces es esto.
 *
 *   1. UI      - el hilo principal de Android.  Pinta Compose.  NUNCA llama al
 *                motor y NUNCA se bloquea (Android lo mata si lo haces).
 *   2. MOTOR   - donde corre la partida de Forge.  Se bloquea a gusto: es
 *                exactamente lo que el motor espera cuando pregunta algo.
 *   3. ENTRADA - donde se atienden los gestos del jugador.
 *
 * El hilo 3 es la diferencia con la version de escritorio, y no es un capricho.
 * El motor de Forge llama HACIA ATRAS en el mismo hilo: si tocas una carta y
 * eso acaba en selectCard, Forge puede reentrar pidiendo que habilidad quieres
 * SIN cambiar de hilo.  En JavaFX eso obliga a abrir un bucle de eventos
 * anidado (Platform.enterNestedEventLoop) porque el gesto se atendio en el hilo
 * que tiene que pintar el dialogo.
 *
 * Android no tiene bucle anidado y prohibe bloquear el hilo principal, asi que
 * aqui se resuelve por diseno: la UI no llama al motor, publica la intencion en
 * el hilo de ENTRADA.  Cuando Forge reentra, lo hace sobre ese hilo, y
 * bloquearlo no le quita un frame a nadie.
 *
 * Sale mas limpio que en el escritorio.  El riesgo que tumbaba la via de
 * GluonFX aqui, sencillamente, no existe.
 */
object NeoThreads {

    private val main = Handler(Looper.getMainLooper())

    private val engineExec = Executors.newSingleThreadExecutor { r ->
        Thread(r, "forge-engine").apply { isDaemon = true; priority = Thread.NORM_PRIORITY }
    }

    private val inputExec = Executors.newSingleThreadExecutor { r ->
        Thread(r, "player-input").apply { isDaemon = true }
    }

    // --- hilo de UI ---------------------------------------------------------
    // Mismo contrato que forge.neo.platform.UiDispatcher del escritorio, para
    // que la costura sea la misma a los dos lados.

    fun isUiThread(): Boolean = Looper.myLooper() === Looper.getMainLooper()

    /**
     * SIEMPRE AL FINAL DE LA COLA del hilo de interfaz, aunque ya se este en el
     * (decision 520).  [runLater] ejecuta en el acto si ya estas en el hilo de
     * interfaz, y eso NO deja terminar lo que el motor esta haciendo en el:
     * `InputPayMana.updateMessage` llama a `updateButtons("Auto")` y DESPUES
     * sigue (`showSelection`, `showMessage`).  Y lo que el motor deja a medias
     * en ese hilo al jugar una tierra - el recalculo de lo jugable, que simula
     * pagos con tus tierras - tambien.  Un gesto soltado en medio podia pagar
     * de verdad durante esa simulacion: dos tierras giradas, su mana flotando
     * y aun "Pay {2}".
     */
    fun alFinalDeLaCola(task: Runnable) {
        main.post { safe(task) }
    }

    /** Lo mismo, pero dentro de [ms]: el respiro del "Auto" automatico (decision 520). */
    fun alFinalDeLaCola(ms: Long, task: Runnable) {
        main.postDelayed({ safe(task) }, ms)
    }

    fun runLater(task: Runnable) {
        if (isUiThread()) safe(task) else main.post { safe(task) }
    }

    /**
     * Ojo: si ya estas en el hilo de UI se ejecuta EN LINEA en vez de esperar.
     * Esperarse a uno mismo es un interbloqueo garantizado, y el motor llama
     * aqui desde los dos lados.
     */
    fun runAndWait(task: Runnable) {
        if (isUiThread()) { safe(task); return }
        val done = CountDownLatch(1)
        val failure = AtomicReference<RuntimeException?>()
        main.post {
            try { task.run() }
            catch (e: RuntimeException) { failure.set(e) }
            catch (e: Exception) { failure.set(RuntimeException(e)) }
            finally { done.countDown() }
        }
        done.await()
        failure.get()?.let { throw it }
    }

    // --- hilo del motor -----------------------------------------------------

    fun onEngine(task: Runnable) = engineExec.execute { safe(task) }

    fun isEngineThread(): Boolean = Thread.currentThread().name == "forge-engine"

    // --- hilo de entrada del jugador ---------------------------------------

    /**
     * Lo que hace un gesto de la interfaz.  Compose llama a esto; el motor se
     * llama desde dentro.  Nunca al reves.
     */
    fun onInput(task: Runnable) = inputExec.execute { safe(task) }

    fun isInputThread(): Boolean = Thread.currentThread().name == "player-input"

    // --- hilo de la red (27-09-2026) ----------------------------------------

    private val redExec = Executors.newSingleThreadExecutor { r ->
        Thread(r, "neo-red").apply { isDaemon = true }
    }

    /**
     * LO QUE EL CLIENTE DE RED MANDA "AL HILO DE INTERFAZ".
     *
     * En el INVITADO de una partida en red, Forge ejecuta cada llamada que le
     * llega por el cable - tambien las que esperan respuesta, `getChoices`,
     * `confirm` - con `FThreads.invokeInEdtNowOrLater` (`GameClientHandler`,
     * `super(true)`).  En el escritorio eso es el hilo de JavaFX, que sabe
     * anidar bucles; aqui seria el hilo PRINCIPAL, y una pregunta del motor
     * bloquearia la pantalla entera esperando un toque que esa misma pantalla
     * ya no puede recibir.
     *
     * Asi que lo que llega desde un hilo de netty va aqui: un hilo propio, EN
     * ORDEN (las jugadas se aplican en el orden en que llegan), y que no es el
     * de interfaz - que es justo como vive la mesa en una partida local, donde
     * le habla el hilo del motor.  El servidor no pasa por aqui: su manejador
     * ya usa hilos de fondo (`GameServerHandler`, `super(false)`).
     */
    fun onRed(task: Runnable) = redExec.execute { safe(task) }

    /** Si quien llama es un hilo de E/S de netty (el cable). */
    fun isNettyThread(): Boolean =
        Thread.currentThread() is io.netty.util.concurrent.FastThreadLocalThread

    private fun safe(task: Runnable) {
        try {
            task.run()
        } catch (t: Throwable) {
            // Falla ruidoso, nunca en silencio: una excepcion tragada en el hilo
            // de UI deja la partida viva pero muerta, que es lo peor de todo.
            android.util.Log.e("NeoThreads", "tarea reventada en ${Thread.currentThread().name}", t)
        }
    }
}

/**
 * UNA PREGUNTA BLOQUEANTE DEL MOTOR.
 *
 * Es el patron con el que se contestan los 37 metodos de IGuiGame: el hilo que
 * pregunta (motor o entrada) se queda esperando; el hilo de UI pinta y
 * responde.  Una cola de un hueco y no un CompletableFuture porque aqui no hace
 * falta encadenar nada y el cierre es mas evidente.
 *
 * @param P lo que se le ensena al jugador.  @param R lo que devuelve.
 */
class Ask<P, R>(val prompt: P) {

    // ArrayBlockingQueue(1) y NO SynchronousQueue, y esto no es un detalle:
    // el SynchronousQueue solo entrega si YA hay alguien esperando, asi que una
    // respuesta que llegue antes de que el motor alcance await() se pierde y la
    // partida se queda colgada para siempre.  Es la trampa que el proyecto de
    // escritorio tiene documentada en su seccion 5 (setSelectables contestado
    // desde el constructor del input), y no la nota nadie jugando a mano porque
    // un humano tarda 100 ms en tocar.  Aqui la interfaz puede contestar en 0.
    private val slot = ArrayBlockingQueue<Box<R>>(1)

    private class Box<T>(val value: T)

    /** Lo llama el hilo del motor (o el de entrada).  Se queda parado aqui. */
    fun await(): R {
        check(!NeoThreads.isUiThread()) {
            "Ask.await() desde el hilo de UI: eso es un cuelgue instantaneo. " +
                "El gesto tiene que pasar por NeoThreads.onInput { }."
        }
        return slot.take().value
    }

    /** Lo llama el hilo de UI cuando el jugador ha decidido. */
    fun respond(answer: R) {
        // offer y no put: si el que preguntaba ya se fue (partida abandonada)
        // esto no puede quedarse colgado reteniendo el hilo de UI.  Y si ya
        // habia respuesta, manda la primera: contestar dos veces no reabre nada.
        slot.offer(Box(answer))
    }
}
