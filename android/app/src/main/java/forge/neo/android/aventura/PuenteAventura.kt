package forge.neo.android.aventura

import android.util.Log
import com.badlogic.gdx.Gdx
import forge.game.GameRules
import forge.game.GameType
import forge.game.player.RegisteredPlayer
import forge.gamemodes.match.HostedMatch
import forge.gui.interfaces.IGuiBase
import forge.gui.interfaces.IGuiGame
import forge.localinstance.properties.ForgeConstants
import forge.neo.android.engine.AndroidGuiBase
import forge.neo.android.engine.AndroidMatchUI
import forge.neo.android.engine.MatchHub
import forge.neo.android.engine.NeoThreads
import java.util.concurrent.CountDownLatch

/**
 * EL UNICO PUNTO POR EL QUE EL ADVENTURE DE FORGE ENTRA EN NUESTRAS PANTALLAS.
 *
 * Lo llaman las **copias sombra** de `DuelScene` y `DeckEditScene`, que no se
 * guardan aqui: las genera `tools/copias-sombra.py` desde el codigo de Forge en
 * cada compilacion (ver la seccion de sombras de `app/build.gradle.kts`).  Por
 * eso los metodos son `@JvmStatic` y de firma simple: los escribe un guion
 * dentro de codigo Java, y cuanto menos tenga que saber ese guion, menos hay
 * que tocarlo cuando Forge cambie.
 *
 * ## Lo que NO se hace aqui, y es lo importante
 *
 * **No se monta la partida.**  Eso lo hace `DuelScene.enter()`, y ahi viven las
 * reglas del modo: que mazo lleva el enemigo, los objetos del personaje, las
 * bendiciones, el efecto de la mazmorra, la vida con la que empiezas y la
 * variante que se juega.  Montar un `HostedMatch` por nuestra cuenta seria
 * **inventar el modo** - el fallo del principio 8 del proyecto hermano.
 *
 * Lo que llega aqui es ese match ya hecho.  Nosotros solo lo **jugamos**, y al
 * acabar se devuelve el control para que su `GameEnd()` reparta el botin.
 *
 * ## Los cuatro hilos
 *
 * Todo esto se llama desde el **hilo de render de libGDX** y tiene que volver
 * enseguida, o el mapa se congela.  Asi que se pide el relevo, se ensenya la
 * mesa y se vuelve; la partida corre en un hilo propio, Compose pinta en el
 * principal, y el hilo de render **sigue vivo detras de la mesa** - que es lo
 * que permite a [RutaGuiBase] mandarle tareas sin colgarse (las notas de diseño 3.2).
 */
object PuenteAventura {

    private const val TAG = AventuraActivity.TAG

    /** La Activity que tiene el mapa y donde se pinta la mesa encima. */
    @Volatile
    private var activity: AventuraActivity? = null

    /** La plataforma del Adventure, guardada mientras dura lo nuestro. */
    @Volatile
    private var guiDelAdventure: IGuiBase? = null

    fun armar(a: AventuraActivity) {
        activity = a
        Log.i(TAG, "puente armado: los duelos y el editor son los nuestros")
    }

    /** Al cerrar la Activity.  Sin esto el puente apuntaria a una Activity muerta. */
    fun desarmar() {
        activity = null
    }

    // ------------------------------------------------------------------
    // EL DUELO
    // ------------------------------------------------------------------

    @JvmStatic
    fun duelosEnNuestraMesa(): Boolean = activity != null

    @JvmStatic
    fun jugarDuelo(
        match: HostedMatch,
        rules: GameRules,
        variants: Set<GameType>?,
        players: List<RegisteredPlayer>,
        human: RegisteredPlayer,
        enemigo: String,
        volverAlAdventure: Runnable,
    ) {
        val a = activity ?: run {
            Log.w(TAG, "jugarDuelo sin Activity: no deberia pasar")
            return
        }
        Log.i(TAG, "duelo contra " + enemigo + " (" + players.size + " asientos, " +
            rules.gameType + ")")

        // Gancho de prueba (ver `Pruebas.rivalMinimo`): los rivales empiezan con
        // 1 vida, para llegar al camino de la VICTORIA - cobrar, seguir en la
        // mazmorra - sin jugar la partida entera.  Es lo mismo que ya hacen
        // Ascenso y los formatos del menu.  Apagado siempre salvo por adb.
        if (forge.neo.android.engine.Pruebas.rivalMinimo) {
            players.filter { it !== human }.forEach { it.setStartingLife(1) }
            Log.w(TAG, "GANCHO DE PRUEBA: " + enemigo + " empieza con 1 vida")
        }

        // EL RELEVO, desde el hilo de render: es el unico momento en que se
        // sabe con certeza cual es ese hilo.
        tomarElRelevo()

        val gui = AndroidMatchUI()
        gui.modoStats = forge.neo.stats.StatsMode.ADVENTURE
        MatchHub.marcarArrancando(true)
        MatchHub.asociar(match)
        a.mostrarMesa(enemigo)

        val hilo = Thread({
            try {
                AndroidGuiBase.setGuiGameFactory { gui }
                val acabado = CountDownLatch(1)
                match.setOnMatchOver { acabado.countDown() }
                // La IA blindada, igual que en cualquier partida nuestra: si una
                // decision suya revienta se lleva el bucle de la partida por
                // delante, y aqui ademas seria un duelo perdido en una mazmorra.
                match.setStartGameHook(forge.neo.match.SafeAi.hook(match, null))

                MatchHub.marcarArrancando(false)
                // startMatch NO vuelve hasta que el duelo acaba.
                match.startMatch(rules, variants, players, human, gui as IGuiGame)
                acabado.await()

                Log.i(TAG, "duelo terminado; gana: " +
                    ((gui.vistaFinal ?: gui.gameView)?.winningPlayerName ?: "?"))
            } catch (t: Throwable) {
                Log.e(TAG, "el duelo del Adventure ha fallado", t)
            } finally {
                terminar(volverAlAdventure)
            }
        }, "Game-neo-aventura")
        hilo.isDaemon = true
        hilo.start()
    }

    // ------------------------------------------------------------------
    // EL EDITOR
    // ------------------------------------------------------------------

    @JvmStatic
    fun editorNuestro(): Boolean = activity != null

    @JvmStatic
    fun abrirEditor(volverAlAdventure: Runnable) {
        val a = activity ?: return
        Log.i(TAG, "abriendo NUESTRO editor con el mazo del personaje")
        tomarElRelevo()
        // SIN el fondo de los avisos: ese es del duelo, y lo quita su
        // afterGameEnd.  Del editor no lo quitaba nadie, y se quedaba encima
        // del mapa: NEGRO al pulsar Volver (Discord, 03-10-2026; decision 207).
        a.mostrarEditor { terminar(volverAlAdventure, conFondoDeAvisos = false) }
    }

    // ------------------------------------------------------------------

    private fun tomarElRelevo() {
        guiDelAdventure = RutaGuiBase.tomarElRelevo(
            ForgeConstants.ASSETS_DIR, Thread.currentThread())
    }

    /**
     * Cierra lo nuestro y le devuelve el mando al Adventure.
     *
     * ⚠️ El orden no es intercambiable: **primero la plataforma**, porque el
     * `GameEnd()` de `DuelScene` reparte el botin con codigo de libGDX y con la
     * nuestra puesta sus dialogos irian al hilo equivocado.  Y
     * `volverAlAdventure` corre en **su** hilo, que es donde espera correr.
     */
    private fun terminar(volverAlAdventure: Runnable, conFondoDeAvisos: Boolean = true) {
        RutaGuiBase.devolverElRelevo(guiDelAdventure)
        guiDelAdventure = null

        NeoThreads.runLater {
            MatchHub.asociar(null)
            activity?.ocultarEncima()
        }

        Gdx.app.postRunnable {
            // Antes de GameEnd, una pantalla de Forge para que sus avisos de fin
            // de duelo (frase del jefe al perder, cartas del ante) se vean y se
            // puedan pulsar.  Sin ella quedaba NEGRO: el aviso esperaba su OK
            // sobre nada, porque con nuestra mesa DuelScene nunca abre su
            // pantalla de partida.  Decision 180; el escritorio igual.
            if (conFondoDeAvisos) {
                // Si Forge midio la pantalla con otra forma que la de ahora, sus
                // avisos salen aplastados (decision 359): que quede en el log.
                runCatching {
                    val fw = forge.Forge.getScreenWidth(); val fh = forge.Forge.getScreenHeight()
                    val gw = Gdx.graphics.width; val gh = Gdx.graphics.height
                    if ((fw > fh) != (gw > gh)) {
                        Log.w(TAG, "Forge midio la pantalla " + fw + "x" + fh + " y la superficie es " +
                            gw + "x" + gh + ": sus avisos saldran aplastados")
                    }
                }
                runCatching { forge.neo.adventure.DialogBackdrop.open() }
                    .onFailure { Log.e(TAG, "no se pudo abrir el fondo de los avisos", it) }
            }
            runCatching { volverAlAdventure.run() }
                .onFailure { Log.e(TAG, "al volver al Adventure", it) }
        }
    }
}
