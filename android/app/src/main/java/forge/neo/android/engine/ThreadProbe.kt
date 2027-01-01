package forge.neo.android.engine

import forge.gui.FThreads

/**
 * LA PRUEBA QUE DE VERDAD IMPORTA.
 *
 * Que el motor lea las cartas en Android era previsible: el Forge oficial de
 * Android ya lo hace con estos mismos jares. Lo que no estaba contestado es si
 * el MODELO DE HILOS aguanta aqui, porque es lo unico que se lleva por delante
 * el proyecto entero si falla.
 *
 * En el escritorio ese modelo se sostiene sobre Platform.enterNestedEventLoop
 * de JavaFX. Android no tiene bucle de eventos anidado y ademas prohibe
 * bloquear el hilo principal, asi que aqui hace falta que funcione otra cosa:
 * el hilo de ENTRADA de NeoThreads.
 *
 * Esto no simula nada. Llama a forge.gui.FThreads, que es la clase real del
 * motor y la que decide si una partida puede arrancar o no.
 */
object ThreadProbe {

    data class Comprobacion(val que: String, val bien: Boolean, val detalle: String)

    /**
     * Corre las cinco comprobaciones y devuelve el resultado por el hilo de
     * interfaz. Se llama despues de arrancar el motor porque FThreads pregunta
     * a GuiBase, que hasta entonces no esta puesto.
     */
    fun comprobar(onHecho: (List<Comprobacion>) -> Unit) {
        NeoThreads.onEngine {
            val out = mutableListOf<Comprobacion>()

            // 1. El motor tiene que ver su propio hilo como "no es el de UI".
            //    Si isGuiThread() mintiera, el motor se negaria a bloquearse
            //    esperando al jugador y la partida no arrancaria siquiera.
            val enMotor = FThreads.isGuiThread()
            out += Comprobacion(
                "El hilo del motor NO es el de interfaz",
                !enMotor,
                "FThreads.isGuiThread() = " + enMotor + " en '" + Thread.currentThread().name + "'",
            )

            // 2. La asercion real que hace Forge antes de bloquearse.
            //    Es la que tumbaba los primeros intentos del escritorio.
            val assert2 = runCatching { FThreads.assertExecutedByEdt(false) }
            out += Comprobacion(
                "assertExecutedByEdt(false) pasa en el hilo del motor",
                assert2.isSuccess,
                assert2.exceptionOrNull()?.toString() ?: "sin excepcion",
            )

            // 3. Lo mismo visto desde el otro lado: en el hilo de interfaz,
            //    el motor tiene que reconocerlo COMO el de interfaz.
            var enUi = false
            NeoThreads.runAndWait { enUi = FThreads.isGuiThread() }
            out += Comprobacion(
                "El hilo principal SI es el de interfaz",
                enUi,
                "FThreads.isGuiThread() = " + enUi + " en el hilo principal",
            )

            // 4. invokeInEdtAndWait desde el hilo del motor. El motor lo llama
            //    constantemente; una implementacion mal hecha se interbloquea
            //    justo aqui y la aplicacion se queda muerta sin decir nada.
            val t0 = System.nanoTime()
            val ida = runCatching {
                var tocado = false
                FThreads.invokeInEdtAndWait { tocado = true }
                check(tocado) { "el bloque no llego a ejecutarse" }
            }
            val msIda = (System.nanoTime() - t0) / 1_000_000.0
            out += Comprobacion(
                "invokeInEdtAndWait desde el motor no se interbloquea",
                ida.isSuccess,
                ida.exceptionOrNull()?.toString() ?: ("ida y vuelta en " + fmt(msIda) + " ms"),
            )

            // 5. LA DE VERDAD: una pregunta bloqueante contestada desde la
            //    interfaz, por el camino que usara cada uno de los 37 metodos
            //    de IGuiGame. El que pregunta es el hilo de ENTRADA, que es
            //    donde caeran los gestos del jugador, no el hilo principal.
            val t1 = System.nanoTime()
            val respuesta = java.util.concurrent.ArrayBlockingQueue<String>(1)
            NeoThreads.onInput {
                val pregunta = Ask<String, String>("Elige una criatura")
                // La interfaz se entera y contesta cuando quiere. Aqui se
                // simula que contesta enseguida, que es el caso PEOR: es
                // cuando aparecen las carreras que con un humano no se dan.
                NeoThreads.runLater { pregunta.respond("Llanowar Elves") }
                respuesta.offer(pregunta.await())
            }
            val elegido = respuesta.poll(5, java.util.concurrent.TimeUnit.SECONDS)
            val msVuelta = (System.nanoTime() - t1) / 1_000_000.0
            out += Comprobacion(
                "Pregunta bloqueante contestada sin bucle anidado",
                elegido == "Llanowar Elves",
                if (elegido == null) {
                    "SE COLGO: nadie contesto en 5 s"
                } else {
                    "respondio '" + elegido + "' en " + fmt(msVuelta) + " ms"
                },
            )

            NeoThreads.runLater { onHecho(out) }
        }
    }

    private fun fmt(v: Double): String = String.format(java.util.Locale.US, "%.1f", v)
}
