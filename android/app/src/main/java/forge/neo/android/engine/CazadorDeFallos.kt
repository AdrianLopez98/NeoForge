package forge.neo.android.engine

import android.util.Log

/**
 * EL FALLO QUE MATA UNA PARTIDA EN SILENCIO.
 *
 * ---------------------------------------------------------------------------
 * Esto no es una red de seguridad de adorno: tapa **la peor forma de fallar que
 * tiene este proyecto**, y se encontro leyendo el volcado de hilos de una
 * partida colgada de verdad (11-09-2026, turno 47 de una mesa de cuatro).
 * ---------------------------------------------------------------------------
 *
 * **El diagnostico.** La mesa se quedo en *"Waiting for Liliana..."* y no volvio
 * nunca. Los 38 hilos del proceso estaban **dormidos**: ninguno trabajaba y
 * ninguno iba a despertar. Y en el volcado faltaba uno - **no habia ningun hilo
 * de partida**.
 *
 * Forge corre el bucle de la partida en `ThreadUtil.invokeInGameThread`, que es
 * un `Executors.newCachedThreadPool` con hilos llamados `Game-N`. Un
 * *cached pool* tiene dos propiedades que aqui se juntan mal:
 *
 * 1. Si el `Runnable` lanza, el hilo **muere** y el pool lo recicla.
 * 2. `execute()` manda esa excepcion al manejador del hilo y, si no hay
 *    ninguno, **al `System.err`** - que en Android es una linea de logcat que
 *    nadie esta mirando.
 *
 * O sea: una excepcion cualquiera dentro de `PhaseHandler.mainGameLoop` deja la
 * partida muerta **sin un solo aviso**. Ni error, ni dialogo, ni pantalla de
 * fin: la mesa sigue pintada, con sus cartas y sus vidas, y no pasa nada nunca.
 * Es indistinguible de "la IA esta pensando".
 *
 * **Por que no lo tapa `SafeAi`.** Aquel blinda las DECISIONES de la IA -
 * atacar, bloquear - que es donde el escritorio se comio un NPE. Pero el bucle
 * de la partida hace muchas mas cosas: resolver la pila, aplicar acciones
 * basadas en estado, mover cartas de zona. Cualquiera de esas puede lanzar.
 *
 * **Lo que hace esto.** Pone un manejador global de excepciones no capturadas:
 *
 * - Si el hilo es uno de partida (`Game-...`) o uno nuestro, **lo cuenta**: al
 *   registro con su traza entera, y a la pantalla con un aviso que dice que la
 *   partida se ha parado y por que. Falla ruidoso, que es la seccion 8.
 * - Si es cualquier otro hilo, **se delega en el de Android** sin tocarlo: un
 *   fallo del hilo principal tiene que seguir matando el proceso, porque eso
 *   sale en un informe y esto no.
 *
 * ⚠️ **Esto NO reanuda la partida.** Una vez que el bucle ha salido, no hay
 * forma de volver a meterlo: el estado del motor se quedo a medias. Lo unico
 * que se puede hacer - y es muchisimo - es **decirlo**, para que el jugador
 * salga y vuelva a empezar en vez de esperar diez minutos a una IA que ya no
 * existe, y para que el fallo se pueda arreglar en vez de quedar como *"a
 * veces se queda pillado"*.
 */
object CazadorDeFallos {

    private const val TAG = "NeoMatch"

    /**
     * El manejador de ANDROID, el que habia antes del primero nuestro.
     *
     * Se guarda una sola vez y no se sustituye nunca: es el que mata el proceso
     * cuando falla el hilo principal, y eso tiene que seguir pasando.  Si al
     * reponer el nuestro se guardara "el que hubiera", acabariamos delegando en
     * el de Forge (ver [instalar]) y un fallo del hilo principal ya no cerraria
     * la aplicacion.
     */
    private var deAndroid: Thread.UncaughtExceptionHandler? = null

    @Volatile
    private var puesto = false

    /**
     * QUE HACER SI SE MUERE EL HILO DE RENDER DE LA AVENTURA, o null.
     *
     * Lo pone `AventuraActivity` mientras esta abierta.  El motor, el menu y el
     * resto de la aplicacion siguen bien cuando se muere ese hilo - lo que no
     * se puede es seguir en la Aventura, porque el mapa se queda con su ultima
     * imagen y no responde ni al boton Atras (lo atiende el propio hilo que ha
     * muerto).  Asi que se cierra, diciendo por que.
     */
    @Volatile
    var alMorirElHiloDeRender: ((Throwable) -> Unit)? = null

    /** El nuestro, uno solo, para poder preguntar si sigue puesto. */
    private val nuestro = Thread.UncaughtExceptionHandler { hilo, fallo ->
        // AL REGISTRO SIEMPRE, sea de quien sea el hilo.  Apuntarlo cuesta una
        // linea y es la diferencia entre poder arreglarlo y no: el 18-09-2026
        // el hilo de render de la Aventura se murio dos veces sin dejar rastro.
        Log.e(TAG, "excepcion no capturada en el hilo '" + hilo.name + "'", fallo)

        when {
            esDeLaPartida(hilo) -> contarlo(hilo, fallo)

            // El hilo de render de libGDX.  NO se delega en Android - que
            // mataria la aplicacion entera por un fallo de la Aventura - sino
            // que se cierra la Aventura y se vuelve al menu con el motor vivo.
            esDeRender(hilo) && alMorirElHiloDeRender != null -> {
                Log.e(TAG, "HA MUERTO EL HILO DE RENDER DE LA AVENTURA; se cierra y se vuelve al menu")
                runCatching { alMorirElHiloDeRender?.invoke(fallo) }
            }

            // Lo demas se devuelve tal cual: un fallo del hilo principal tiene
            // que seguir matando el proceso, porque eso sale en un informe y
            // esto no.  PERO ANTES SE APUNTA (decision 776, Discord 06-12-2026:
            // *"while swiping through enlarged cards ... the game kicks me out
            // and restart the app"*): el informe de Android no lo ve nadie, y
            // sin la traza no hay por donde empezar.  Va a «Últimos fallos» y
            // se ensenya al volver a abrir ([RegistroDeFallos.cierrePendiente]).
            else -> {
                runCatching { anotarCierre(hilo, fallo) }
                deAndroid?.uncaughtException(hilo, fallo)
            }
        }
    }

    /**
     * Pone el nuestro, o LO REPONE si alguien lo ha quitado.
     *
     * ⚠️ **Hace falta llamarlo mas de una vez, y no es por desconfianza.**
     * `forge.error.ExceptionHandler` tiene un `static {}` que hace
     * `Thread.setDefaultUncaughtExceptionHandler(new ExceptionHandler())` - o
     * sea que **la primera vez que alguien toca esa clase, se queda con el
     * proceso entero**.  Y la toca el propio `FModel.initialize` (con
     * `pruneForgeLogs`), en mitad de NUESTRO arranque.  Su manejador no mata
     * nada y solo llama a `BugReporter`: sobre el mapa de la Aventura eso fue un
     * hilo de render muerto, la ultima imagen congelada y ni una linea en el
     * registro (DECISIONES 96).
     *
     * Asi que se llama al empezar el arranque, otra vez en cuanto el motor ha
     * cargado, y cada pocos segundos mientras la Aventura esta abierta.  Si ya
     * estaba puesto no hace nada; si no, lo dice y lo repone.
     */
    @Synchronized
    fun instalar() {
        val actual = Thread.getDefaultUncaughtExceptionHandler()
        if (actual === nuestro) return
        if (!puesto) {
            puesto = true
            deAndroid = actual
            Log.i(TAG, "cazador de fallos instalado")
        } else {
            Log.w(TAG, "alguien habia quitado el cazador de fallos (" +
                (actual?.javaClass?.name ?: "nadie") + "); se repone")
        }
        Thread.setDefaultUncaughtExceptionHandler(nuestro)
    }

    /** El hilo de render de libGDX: `GLSurfaceView` lo llama asi y no lo expone. */
    private fun esDeRender(hilo: Thread): Boolean = hilo.name.orEmpty().startsWith("GLThread")

    /**
     * Si este hilo lleva la partida.
     *
     * Por el NOMBRE y no por otra cosa, que es como lo distingue el propio
     * motor: `ThreadUtil.isGameThread()` hace exactamente
     * `getName().startsWith("Game")`. Se anyaden los nuestros porque un fallo
     * ahi tiene el mismo efecto - una mesa que deja de responder.
     */
    private fun esDeLaPartida(hilo: Thread): Boolean {
        val n = hilo.name.orEmpty()
        return n.startsWith("Game") ||
            n == "forge-engine" ||
            n == "player-input" ||
            n == "neo-retratos"
    }

    private fun contarlo(hilo: Thread, fallo: Throwable) {
        // La traza ya la ha escrito el manejador; aqui solo se dice lo que
        // significa, que no es lo mismo.
        Log.e(TAG, "ESE FALLO MATA LA PARTIDA (hilo '" + hilo.name + "')")

        // Y a la pantalla, corto y en castellano.  El jugador no necesita la
        // traza; necesita saber que la partida ya no va a seguir.
        val causa = raiz(fallo)
        // Decision 326: en el dialogo que no se va solo (con Copiar y Salir de
        // la partida), y no en el Aviso de cuatro segundos.  Y queda en
        // Ajustes -> Datos -> \u00ab\u00daltimos fallos\u00bb.
        runCatching {
            RegistroDeFallos.ensenyar(RegistroDeFallos.anotar(RegistroDeFallos.Donde.PARTIDA,
                causa.javaClass.simpleName + (causa.message?.let { ": " + it.take(400) } ?: "") +
                    // Y DONDE (decision 519, Discord 26-10-2026): un NullPointerException
                    // sin traza no se puede ni buscar.  Las primeras lineas van con
                    // el fallo a «Ultimos fallos» y al Copiar, para pegarlas en
                    // Discord; el hilo, para saber si es el motor o nosotros.
                    "\n  hilo: " + hilo.name +
                    causa.stackTrace.take(12).joinToString("") { "\n  at " + it }))
        }
    }

    /**
     * El fallo que va a CERRAR la aplicacion (decision 776): se apunta con la
     * traza y la memoria (si es un `OutOfMemoryError`, cuanta habia es lo
     * primero que hay que mirar), y se marca para ensenyarlo al volver.
     */
    private fun anotarCierre(hilo: Thread, fallo: Throwable) {
        val causa = raiz(fallo)
        val rt = Runtime.getRuntime()
        val mb = 1024L * 1024L
        RegistroDeFallos.anotarCierre(
            causa.javaClass.simpleName + (causa.message?.let { ": " + it.take(400) } ?: "") +
                "\n  hilo: " + hilo.name +
                "\n  memoria: " + ((rt.totalMemory() - rt.freeMemory()) / mb) + " de " + (rt.maxMemory() / mb) + " MB" +
                ", imagenes: " + runCatching { CardImages.cuantasEnMemoria() }.getOrDefault(-1) +
                causa.stackTrace.take(16).joinToString("") { "\n  at " + it })
    }

    /** La causa de verdad: un `InvocationTargetException` no dice nada. */
    private fun raiz(t: Throwable): Throwable {
        var actual = t
        var vueltas = 0
        while (actual.cause != null && actual.cause !== actual && vueltas < 8) {
            actual = actual.cause!!
            vueltas++
        }
        return actual
    }
}
