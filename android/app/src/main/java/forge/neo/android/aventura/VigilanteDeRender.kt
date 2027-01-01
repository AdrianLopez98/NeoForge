package forge.neo.android.aventura

import android.util.Log
import com.badlogic.gdx.Gdx

/**
 * SI EL MAPA SE PARA, QUE SE SEPA - Y DICIENDO DE QUE DE LAS DOS SE HA PARADO.
 *
 * ## Por que existe
 *
 * El 18-09-2026, probando la Aventura, **el mapa se quedo congelado**: ni el
 * personaje andaba, ni los enemigos se movian, ni el boton del menu respondia.
 * El volcado de hilos dijo lo que habia pasado: el hilo de render de libGDX
 * (`GLThread`) **ya no existia**.  Ni un error en el registro, ni un cierre de
 * la aplicacion: el proceso vivo y la ultima imagen en pantalla.
 *
 * Eso es lo que la seccion 8 del las notas de diseño prohibe - fallar en silencio -, y sin
 * esto quien lo vea piensa que el juego se ha colgado, lo mata, y no queda ni un
 * rastro con el que arreglarlo.
 *
 * ## Y por que distingue dos casos
 *
 * Porque la primera version decia "ha muerto" **y casi siempre se equivocaba**.
 * Crear un mundo nuevo deja el hilo de render sin pintar **mas de un minuto**:
 * una sola estructura del generador tarda 13 s y el recolector de basura libera
 * 30 MB cada 800 ms (medido el 18-09-2026).  Un aviso que grita "ha muerto"
 * cada vez que se crea una partida es peor que no avisar: enseniya a no leerlo.
 *
 * Asi que se miran **dos cosas distintas**:
 *
 * - **El hilo esta o no esta.**  Si desaparece de la lista de hilos, esta muerto
 *   y no vuelve: eso se dice una vez, claro, y no se repite.
 * - **Cuanto lleva sin pintar.**  Si esta vivo pero atascado, se dice que esta
 *   ocupado y cuanto lleva, sin llamarlo muerto.  Solo a partir de mucho rato.
 */
object VigilanteDeRender {

    private const val TAG = AventuraActivity.TAG

    /**
     * Cuanto sin pintar es "atascado" y no "trabajando".
     *
     * Un minuto, y no quince segundos: **crear un mundo tarda mas que eso**.
     */
    private const val ATASCO_MS = 60_000L

    /**
     * Que vigilante manda.  Uno por cada vez que se abre la Aventura.
     *
     * Hace falta porque el hilo viejo puede seguir dormido cuando se vuelve a
     * entrar, y entre una Activity y la siguiente **no hay hilo de render**:
     * sin esto, el vigilante viejo lo veria, diria "ha muerto" y cerraria la
     * Aventura que se acaba de abrir.
     */
    @Volatile
    private var generacion = 0

    @Volatile
    private var enPrimerPlano = false

    /**
     * Que hacer si el hilo desaparece SIN excepcion (por ejemplo, porque
     * alguien lo interrumpio: `GLSurfaceView` sale de su bucle en silencio
     * ante un `InterruptedException`).  Con excepcion ya se entera
     * `CazadorDeFallos`; esto cubre el otro camino, que no pasa por el.
     */
    @Volatile
    var alMorir: (() -> Unit)? = null

    fun arrancar() {
        val miGeneracion = ++generacion
        val hilo = Thread({
            var ultimoId = -1L
            var ultimoCambio = System.currentTimeMillis()
            var avisadoAtasco = false
            var avisadoMuerto = false
            var lleguoAHaber = false

            while (generacion == miGeneracion) {
                Thread.sleep(3000)
                if (generacion != miGeneracion) break
                if (!enPrimerPlano) {
                    ultimoCambio = System.currentTimeMillis()
                    avisadoAtasco = false
                    continue
                }

                // El cazador de fallos, repuesto si alguien lo ha pisado.  Es una
                // comparacion de referencias si sigue puesto; y si no lo estaba,
                // sin el una excepcion en el mapa lo congela sin dejar rastro
                // (DECISIONES 96).
                forge.neo.android.engine.CazadorDeFallos.instalar()

                val hay = hayHiloDeRender()
                if (hay) lleguoAHaber = true

                // 1. El caso definitivo: estaba y ya no esta.
                if (lleguoAHaber && !hay && !avisadoMuerto) {
                    avisadoMuerto = true
                    Log.e(TAG, "EL HILO DE RENDER DE LIBGDX HA MUERTO.  El mapa se quedaria " +
                        "con su ultima imagen sin responder ni al boton Atras; se cierra la " +
                        "Aventura y se vuelve al menu.")
                    runCatching { alMorir?.invoke() }
                    continue
                }

                // 2. El caso de "esta, pero no pinta".
                val id = runCatching { Gdx.graphics?.frameId ?: -1L }.getOrDefault(-1L)
                if (id != ultimoId) {
                    ultimoId = id
                    ultimoCambio = System.currentTimeMillis()
                    avisadoAtasco = false
                    continue
                }
                val parado = System.currentTimeMillis() - ultimoCambio
                if (parado >= ATASCO_MS && !avisadoAtasco) {
                    avisadoAtasco = true
                    Log.w(TAG, "el mapa lleva " + (parado / 1000) + " s sin pintar un fotograma " +
                        "(fotograma " + id + ") y su hilo sigue vivo: esta ocupado, no muerto.  " +
                        "Crear un mundo nuevo tarda asi de verdad.")
                }
            }
        }, "neo-aventura-vigilante")
        hilo.isDaemon = true
        hilo.start()
    }

    /**
     * Si el hilo de render sigue existiendo.
     *
     * Se busca por nombre porque es lo unico que hay: `GLSurfaceView` lo crea
     * por su cuenta y no lo expone.  Se mira el grupo raiz para no perderselo.
     */
    private fun hayHiloDeRender(): Boolean = runCatching {
        var grupo = Thread.currentThread().threadGroup ?: return false
        while (grupo.parent != null) grupo = grupo.parent
        val hilos = arrayOfNulls<Thread>(grupo.activeCount() + 16)
        val n = grupo.enumerate(hilos, true)
        (0 until n).any { hilos[it]?.name?.startsWith("GLThread") == true }
    }.getOrDefault(true)   // ante la duda, NO se dice que ha muerto

    fun enPrimerPlano(si: Boolean) {
        enPrimerPlano = si
    }

    fun parar() {
        generacion++
        enPrimerPlano = false
        alMorir = null
    }
}
