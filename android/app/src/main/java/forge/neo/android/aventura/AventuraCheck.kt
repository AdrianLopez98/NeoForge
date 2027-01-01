package forge.neo.android.aventura

import android.util.Log

/**
 * LO QUE SE ROMPE EN SILENCIO EN EL MODO AVENTURA.  Fase 8 de las notas de diseño.
 *
 * Aqui no se comprueba que el codigo compile - de eso ya se encarga el
 * compilador - sino **lo que puede estar mal y funcionar igual**, que es lo
 * que nadie descubre hasta dos horas mas tarde:
 *
 * 1. **Que la copia sombra cargada sea la NUESTRA.**  Si se cargara la de
 *    Forge, todo arrancaria igual y los combates saldrian con **su** mesa: ni
 *    un error, ni una pista.  Se pregunta por la marca que el generador le pone
 *    (`NEOFORGE_COPIA_SOMBRA`), que la de Forge no tiene.
 * 2. **Que el bloque que nos llama siga dentro.**  Una copia sombra sin su
 *    bloque es la clase de Forge con otro nombre de fichero.
 * 3. **Que el reparto de hilos siga sabiendo de quien es cada tarea.**  Si
 *    `RutaGuiBase` dejara de reconocer a libGDX, el sintoma seria un cuelgue en
 *    mitad de un duelo, meses despues (ver su lista MEDIDA).
 * 4. **Que los arreglos que viven en el jar del escritorio hayan llegado.**
 *    Los jares se leen de la compilacion Maven de al lado (regla 2.2), y unos
 *    jares viejos no fallan: hacen lo de antes.  Hoy son dos - el libro de
 *    misiones y la lista de prohibidas del editor - y los dos se notan mucho
 *    despues de haberlos perdido.
 *
 * Corre al abrir la Aventura y **solo escribe en el registro**: no impide
 * jugar.  Un comprobador que cierra la aplicacion por una comprobacion suya es
 * peor que el fallo que vigila.
 */
object AventuraCheck {

    private const val TAG = AventuraActivity.TAG

    private const val MARCA = "NEOFORGE_COPIA_SOMBRA"

    fun comprobar() {
        var mal = 0
        mal += copiaSombra("forge.adventure.scene.DuelScene", "jugarDuelo")
        mal += copiaSombra("forge.adventure.scene.DeckEditScene", "abrirEditor")
        mal += repartoDeHilos()
        mal += arregloDeDisenyosTraducidos()
        mal += editorSinListaDeProhibidas()

        if (mal == 0) {
            Log.i(TAG, "comprobacion: todo en orden (copias sombra nuestras, reparto de hilos)")
        } else {
            Log.e(TAG, "comprobacion: " + mal + " cosa(s) MAL.  Ver arriba; la Aventura puede " +
                "funcionar igual y hacer lo que no es.")
        }
    }

    /**
     * @param llamada un metodo de [PuenteAventura] que esa copia tiene que
     *   llamar.  No se puede leer el codigo en ejecucion, asi que lo que se
     *   comprueba es la MARCA; el nombre va en el mensaje para que quien lo lea
     *   sepa que buscar.
     */
    private fun copiaSombra(clase: String, llamada: String): Int {
        val c = runCatching { Class.forName(clase) }.getOrNull()
        if (c == null) {
            Log.e(TAG, "  [MAL] " + clase + " no existe.  Sin ella no hay modo Aventura.")
            return 1
        }
        val marca = runCatching { c.getDeclaredField(MARCA).get(null) }.getOrNull()
        if (marca == null) {
            Log.e(TAG, "  [MAL] " + clase + " es la de FORGE, no la nuestra: los combates " +
                "saldran con su mesa y no con la nuestra, sin dar ningun error.  " +
                "Mira la seccion de sombras de app/build.gradle.kts y que " +
                "PuenteAventura." + llamada + " siga siendo quien la llama.")
            return 1
        }
        Log.i(TAG, "  [OK] " + clase + " es nuestra copia sombra")
        return 0
    }

    /**
     * Comprueba que el reparto de hilos reconoce lo de libGDX y lo del motor.
     *
     * Con ejemplos de los dos lados, incluidos los dos casos que costaron
     * medirlo: `forge.card` y `forge.util` **existen en los dos sitios**.
     */
    /**
     * QUE EL ARREGLO DEL LIBRO DE MISIONES SIGA EN EL JAR DEL MOTOR.
     *
     * `UiFileClash` vive en el escritorio (regla 2.2) y aqui se llama por su
     * nombre.  Si los jares se quedan atras - o alguien la vuelve a dejar
     * package-private, que es como nacio -, la llamada falla **en el primer
     * fotograma y en una linea de registro que nadie mira**, y el sintoma
     * aparece media hora despues: tocas el libro de misiones y la aplicacion se
     * cierra.  Eso es exactamente lo que vigila este fichero.
     *
     * No se comprueba que la cache este ya rellena: esto corre en `onCreate` y
     * el arreglo se aplica en el hilo de libGDX, o sea despues.
     */
    private fun arregloDeDisenyosTraducidos(): Int {
        val c = runCatching { Class.forName("forge.neo.adventure.UiFileClash") }.getOrNull()
        val m = c?.let { runCatching { it.getMethod("apply") }.getOrNull() }
        if (m == null) {
            Log.e(TAG, "  [MAL] no se alcanza UiFileClash.apply() del escritorio: el libro de " +
                "misiones cerrara la aplicacion en cuanto se toque.  Recompila el motor.")
            return 1
        }
        return 0
    }

    /**
     * QUE EL EDITOR DE LA AVENTURA NO APLIQUE LA LISTA DE PROHIBIDAS.
     *
     * `DeckFormat.Commander.isLegalCard` no es una regla de construccion: es el
     * formato de torneo - las prohibidas de `res/formats` mas el veto a las
     * `A-` de Alchemy -, y Forge no lo pregunta nunca dentro de la Aventura,
     * donde el pozo **es tu coleccion**.  Con el puesto, una partida de *Realm
     * of Legends* traida de Forge abre el editor con **274 cartas tuyas
     * marcadas como ilegales**, cartas que el propio modo te ha dado.
     *
     * El arreglo vive en el escritorio (`AdventureDeckContext.enforcesCardPool`,
     * 22-09-2026, reportado en Reddit) y aqui llega por el jar.  Que llegue es
     * justo lo que puede fallar en silencio: unos jares viejos y el editor
     * vuelve a mentir sin dar ningun error.
     */
    private fun editorSinListaDeProhibidas(): Int {
        val c = runCatching { Class.forName("forge.neo.adventure.AdventureDeckContext") }.getOrNull()
        val m = c?.let { runCatching { it.getDeclaredMethod("enforcesCardPool") }.getOrNull() }
        if (m == null) {
            Log.e(TAG, "  [MAL] AdventureDeckContext no trae enforcesCardPool(): el editor " +
                "marcara como ilegales cartas tuyas que el modo te ha dado (las prohibidas " +
                "del formato Commander y las A- de Alchemy).  Recompila el motor.")
            return 1
        }
        return 0
    }

    private fun repartoDeHilos(): Int {
        val deLibgdx = listOf(
            "forge.adventure.scene.DuelScene",
            "forge.adventure.stage.GameHUD$$" + "Lambda0",
            "forge.screens.TransitionScreen",
            "forge.Forge$1",
            "forge.card.CardRenderer",
            "forge.util.Utils",
        )
        val delMotor = listOf(
            "forge.neo.android.engine.AndroidMatchUI",
            "forge.gamemodes.match.HostedMatch",
            "forge.game.GameAction",
            // Los dos de abajo son el motivo de que la lista este medida: van en
            // paquetes que libGDX tambien usa.
            "forge.card.CardDb",
            "forge.util.ThreadUtil",
        )
        var mal = 0
        deLibgdx.forEach {
            if (!RutaGuiBase.esDeLibgdx(it)) {
                Log.e(TAG, "  [MAL] " + it + " deberia ir al hilo de libGDX y no va: " +
                    "una tarea suya en el hilo principal es un crash seco de OpenGL.")
                mal++
            }
        }
        delMotor.forEach {
            if (RutaGuiBase.esDeLibgdx(it)) {
                Log.e(TAG, "  [MAL] " + it + " NO es de libGDX y se esta mandando a su hilo: " +
                    "eso revienta Compose.")
                mal++
            }
        }
        if (mal == 0) {
            Log.i(TAG, "  [OK] el reparto de hilos distingue los dos lados (" +
                (deLibgdx.size + delMotor.size) + " ejemplos)")
        }
        return mal
    }
}
