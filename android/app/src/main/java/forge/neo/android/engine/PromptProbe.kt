package forge.neo.android.engine

import forge.neo.android.ui.CardBrief
import forge.neo.android.ui.Mana
import forge.neo.android.ui.Opcion
import forge.neo.android.ui.Pregunta
import forge.neo.android.ui.Reparto
import forge.neo.android.ui.Respuesta

/**
 * LA COMPROBACION DEL DIALOGO DE ELEGIR.
 *
 * Hermana de [ThreadProbe] y por el mismo motivo: hay una pieza de la que
 * depende todo lo demas y hace falta poder mirarla a la cara sin montar una
 * partida entera.
 *
 * Aqui la pieza es el camino completo de una pregunta:
 *
 * ```
 *   hilo del MOTOR  --  MatchHub.preguntar()  -->  pantalla (Compose)
 *                   <--   Ask.respond()       --   el dedo del jugador
 * ```
 *
 * **Y no se puede probar de otra forma todavia.**  El dialogo solo salta cuando
 * hay un asiento humano ([AndroidMatchUI.interactivo]), y hoy la unica partida
 * que se lanza es de IA contra IA - o sea que sin esto, el paso 4 se quedaria
 * escrito y sin ver hasta que llegue el paso 6.  Escribir una pieza y no
 * mirarla es como se acumulan tres fallos a la vez.
 *
 * Lo que comprueba, que es exactamente lo que puede salir mal:
 *
 * 1. Que el hilo del motor se **bloquea de verdad** y no sigue adelante con una
 *    respuesta a medias.
 * 2. Que la respuesta **vuelve al que preguntaba**, y no a otro sitio.
 * 3. Que el hilo de interfaz **no se bloquea** mientras tanto: si se bloqueara,
 *    el propio dialogo no se pintaria y Android mataria la aplicacion.
 *
 * No simula nada: usa el mismo `MatchHub.preguntar` que usan los 37 metodos.
 */
object PromptProbe {

    /**
     * Lanza las CINCO formas de pregunta desde el hilo del motor, una detras
     * de otra, y cuenta que paso.
     *
     * Cinco y no una porque son cinco ramas distintas - cartas, lista de
     * botones, escribir un numero, repartir danyo y repartir mana - y probar
     * solo la primera dejaria las otras cuatro sin mirar.  Y encadenadas a proposito: asi se comprueba de paso
     * que una pregunta se cierra del todo antes de que entre la siguiente, que
     * es donde se cuelgan estas cosas.
     *
     * @param onHecho se llama en el hilo de interfaz con el resultado en
     *   castellano.  Va a un aviso, no al registro: lo que se quiere saber es
     *   si el dialogo hizo lo que decia, y eso se mira, no se busca.
     */
    fun probar(onHecho: (String) -> Unit) {
        NeoThreads.onEngine {
            val hilo = Thread.currentThread().name
            val t0 = System.nanoTime()
            val partes = ArrayList<String>()

            // 0. UNA SOLA CARTA, CERO O UNA (decision 785, Discord 11-12-2026):
            //    el tutor de Urza's Cave.  Tocar la carta la marca, volver a
            //    tocarla la desmarca, y Aceptar sin nada marcado no contesta:
            //    el cero va por "Ninguna".  Lo que hay que mirar es que se vea
            //    SOLA si esta marcada o no, sin otra carta al lado.
            partes += "una o ninguna: " + texto(
                MatchHub.preguntar(
                    Pregunta.Elegir(
                        titulo = "Busca una tierra (0 o 1)",
                        ayuda = "Prueba del dialogo: toca la carta dos veces y mira si se nota.",
                        opciones = listOf(Opcion(0, CARTAS[0].nombre, CARTAS[0])),
                        minimo = 0,
                        maximo = 1,
                        marcadas = listOf(0),
                    )
                )
            )

            // 1. Elegir cartas.  Es la forma que toman getChoices,
            //    chooseEntitiesForEffect y order: la que cubre casi todo.
            partes += "cartas: " + texto(
                MatchHub.preguntar(
                    Pregunta.Elegir(
                        titulo = "Elige una o dos criaturas",
                        ayuda = "Prueba del dialogo. No hay partida detras: el hilo '" + hilo +
                            "' esta parado aqui hasta que contestes, igual que lo estaria el motor.",
                        opciones = CARTAS.mapIndexed { i, c -> Opcion(i, c.nombre, c) },
                        minimo = 1,
                        maximo = 2,
                    )
                )
            )

            // 2. Una lista de botones con la opcion de siempre ya marcada.  Es
            //    la forma de confirm, showConfirmDialog y showOptionDialog, y
            //    hay que probarla aparte porque se pinta como lista y no como
            //    cartas: son dos ramas distintas del dialogo.
            partes += "opciones: " + texto(
                MatchHub.preguntar(
                    Pregunta.Elegir(
                        titulo = "Quieres pagar {2} para que no se destruya?",
                        opciones = listOf("Pagar {2}", "No pagar").mapIndexed { i, s -> Opcion(i, s) },
                        minimo = 1,
                        maximo = 1,
                        marcadas = listOf(0),
                    )
                )
            )

            // 3. Escribir un numero.  Es la que colgaba la partida entera si se
            //    contestaba con cadena vacia (ver AndroidMatchUI.showInputDialog),
            //    asi que probarla no es por completar la coleccion.
            partes += "numero: " + texto(
                MatchHub.preguntar(
                    Pregunta.Escribir(
                        titulo = "Cuanto vale X?",
                        ayuda = "Escribe un numero entre 0 y 15.",
                        inicial = "0",
                        numerico = true,
                    )
                )
            )

            // 4. Repartir el danyo de combate.  Es la rama del paso 4b, y es
            //    otro dialogo entero (un mas/menos por fila con un total que
            //    tiene que cuadrar), no una variante del de arriba.  Se prueba
            //    con arrollar y con dos bloqueadores porque ahi salen a la vez
            //    las dos reglas que tiene: el letal en orden y el exceso.
            partes += "combate: " + texto(
                MatchHub.preguntar(
                    Pregunta.Repartir(
                        titulo = "Reparte 5 puntos de combate",
                        ayuda = "En orden: hasta que uno no reciba lo justo para morir, no se " +
                            "puede pasar al siguiente.",
                        filas = listOf(
                            Reparto(0, CARTAS[0].nombre, CARTAS[0], tope = 5, letal = 1, detalle = "letal 1"),
                            Reparto(1, CARTAS[1].nombre, CARTAS[1], tope = 5, letal = 4, detalle = "letal 4"),
                            Reparto(2, "El rival", tope = 5, letal = 40, detalle = "40 vidas"),
                        ),
                        total = 5,
                        contexto = CARTAS[2],
                        enOrden = true,
                        // Letal en orden, que es como se abre de verdad.
                        inicial = listOf(1, 4, 0),
                    )
                )
            )

            // 5. El combo de mana, con LOS CINCO COLORES y una carta de
            //    contexto.  Va aparte del reparto de danyo por dos motivos:
            //
            //    - Es el caso que NO se abre con el reparto hecho: entre {R}{R}
            //      y {W}{W} no hay respuesta por defecto, y darla era justo el
            //      fallo que el escritorio se comio jugando.
            //    - Y es **el dialogo mas alto que existe**, o sea el que se
            //      salia de la pantalla en un movil y dejaba el Aceptar fuera
            //      del panel.  Se prueba con cinco colores a proposito: es el
            //      caso que lo rompio de verdad (la habilidad de Axebane
            //      Guardian), no el mas comodo de escribir.
            partes += "mana: " + texto(
                MatchHub.preguntar(
                    Pregunta.Repartir(
                        titulo = "Reparte 2 mana",
                        ayuda = "Axebane Guardian",
                        contexto = CARTAS[0],
                        filas = listOf(
                            Reparto(0, "White", tope = 2, mascara = Mana.BLANCO),
                            Reparto(1, "Blue", tope = 2, mascara = Mana.AZUL),
                            Reparto(2, "Black", tope = 2, mascara = Mana.NEGRO),
                            Reparto(3, "Red", tope = 2, mascara = Mana.ROJO),
                            Reparto(4, "Green", tope = 2, mascara = Mana.VERDE),
                        ),
                        total = 2,
                    )
                )
            )

            val ms = (System.nanoTime() - t0) / 1_000_000.0
            NeoThreads.runLater {
                onHecho(
                    "El dialogo contesto al hilo del motor en " +
                        String.format(java.util.Locale.US, "%.1f", ms) + " ms.  " +
                        partes.joinToString("  |  ")
                )
            }
        }
    }

    /** La respuesta, en castellano.  Va a un aviso, no al registro. */
    private fun texto(respuesta: Respuesta): String = when (respuesta) {
        is Respuesta.Elegidas ->
            if (respuesta.indices.isEmpty()) {
                "ninguna"
            } else {
                respuesta.indices.joinToString(", ")
            }
        is Respuesta.Texto -> respuesta.valor ?: "(cancelado)"
        is Respuesta.Repartidas ->
            respuesta.cantidades?.joinToString("+") ?: "(no asignar)"
        Respuesta.Cancelada -> "se cancelo sin contestar"
    }

    /**
     * Tres cartas inventadas, una de cada color.
     *
     * No se leen del motor a proposito: esto tiene que poder probarse aunque el
     * arranque de Forge falle, que es justo cuando mas falta hace saber que
     * partes siguen en pie.
     */
    private val CARTAS = listOf(
        CardBrief(
            nombre = "Llanowar Elves",
            coste = "{G}",
            tipo = "Creature - Elf Druid",
            colores = Mana.VERDE,
            poder = "1",
            resistencia = "1",
        ),
        CardBrief(
            nombre = "Serra Angel",
            coste = "{3}{W}{W}",
            tipo = "Creature - Angel",
            colores = Mana.BLANCO,
            poder = "4",
            resistencia = "4",
        ),
        CardBrief(
            nombre = "Shivan Dragon",
            coste = "{4}{R}{R}",
            tipo = "Creature - Dragon",
            colores = Mana.ROJO,
            poder = "5",
            resistencia = "5",
        ),
    )
}
