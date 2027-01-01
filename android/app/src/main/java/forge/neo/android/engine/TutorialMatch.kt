package forge.neo.android.engine

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import forge.deck.Deck
import forge.game.GameRules
import forge.game.GameType
import forge.game.player.RegisteredPlayer
import forge.gamemodes.match.HostedMatch
import forge.gui.interfaces.IGuiGame
import forge.neo.NeoText
import forge.neo.match.SafeAi
import forge.neo.tutorial.NeoTutorial
import forge.neo.tutorial.TutorialLesson
import forge.neo.tutorial.TutorialProgress
import forge.neo.tutorial.TutorialState
import forge.player.GamePlayerUtil
import java.util.concurrent.atomic.AtomicBoolean

/**
 * EL TUTORIAL.  Ver DECISIONES 478.
 *
 * Las lecciones, sus mesas preparadas, los pasos y cuando se cierra cada uno
 * son del jar (`forge.neo.tutorial`), los mismos del escritorio.  Aqui se monta
 * la partida - como un puzzle ([PuzzleMatch]): dos asientos vacios, la posicion
 * en el `startGameHook` (`TutorialState`, que es `Puzzle` sin carta de
 * objetivo) y `GameType.Puzzle` para que no haya mulligan y empieces tu - y
 * se lleva la cuenta de por que paso vas ([Tutorial]).
 */
object TutorialMatch {

    private const val TAG = "NeoTutorial"

    private val enCurso = AtomicBoolean(false)

    /**
     * Si la partida de ahora es una leccion.  Lo mira `AndroidMatchUI` para NO
     * poner paradas en todas las fases como en un puzzle: aqui se aprende a
     * jugar un turno normal, y parar en las trece seria dar a OK trece veces.
     */
    @Volatile
    var activo = false
        private set

    /**
     * @param onArrancada en el hilo de interfaz: null si arranco, el fallo si no.
     * @param onFin en el hilo de interfaz, una vez, al cerrarse el match.
     */
    fun jugar(leccion: TutorialLesson, onArrancada: (String?) -> Unit, onFin: () -> Unit) {
        if (!enCurso.compareAndSet(false, true)) {
            if (MatchHub.hayPartidaViva()) {
                Log.w(TAG, "segunda leccion: ya hay una en marcha")
                return
            }
            Log.w(TAG, "cerrojo echado sin partida viva, se arranca de nuevo")
        }
        MatchHub.marcarArrancando(true)
        activo = true
        NeoThreads.onEngine {
            val gui = AndroidMatchUI()
            try {
                val posicion = TutorialState(leccion.state)
                MatchLauncher.prepararAlJugador()
                val match = HostedMatch()
                MatchHub.asociar(match)
                match.setStartGameHook(SafeAi.hook(match) { posicion.applyToGame(match.game) })

                val yo = RegisteredPlayer(Deck()).setPlayer(GamePlayerUtil.getGuiPlayer())
                yo.setStartingHand(0)
                val rival = RegisteredPlayer(Deck()).setPlayer(GamePlayerUtil.createAiPlayer("Rival", 1, ""))
                rival.setStartingHand(0)

                val reglas = GameRules(GameType.Puzzle)
                reglas.gamesPerMatch = 1
                match.setOnMatchOver {
                    enCurso.set(false)
                    activo = false
                    NeoThreads.runLater { onFin() }
                }
                Tutorial.empezar(leccion, gui)
                AndroidGuiBase.setGuiGameFactory { gui }
                match.startMatch(reglas, null, listOf(yo, rival), yo, gui as IGuiGame?)
                MatchHub.marcarArrancando(false)
                NeoThreads.runLater { onArrancada(null) }
            } catch (t: Throwable) {
                Log.e(TAG, "la leccion no arranco", t)
                enCurso.set(false)
                activo = false
                Tutorial.cerrar()
                MatchHub.asociar(null)
                MatchHub.marcarArrancando(false)
                NeoThreads.runLater { onArrancada(t.javaClass.simpleName + ": " + (t.message ?: "")) }
            }
        }
    }
}

/**
 * POR QUE PASO VA LA LECCION.  Toda la logica es `TutorialProgress` del jar;
 * aqui se le dan los eventos del motor, los gestos de la mesa y un repaso cada
 * 250 ms (la banda), y se publica el paso para pintarlo.
 *
 * La regla que costo una leccion entera en el escritorio vale igual: **un paso
 * pregunta si algo YA HA PASADO**, y por eso el evento se le da lo primero de
 * todo en `AndroidMatchUI.Orejas`, antes de nada que pueda parar el hilo.
 */
object Tutorial {

    /** Lo que pinta la banda. */
    data class Paso(
        val titulo: String,
        val cuerpo: String,
        /** Paso de leer: lleva "Siguiente".  Los demas se cierran solos. */
        val deLeer: Boolean,
        val numero: Int,
        val total: Int,
        val leccion: String,
        /** La leccion entera hecha: la banda ofrece la siguiente o volver. */
        val terminada: Boolean = false,
    )

    /** El paso de ahora, o null si no hay leccion. */
    var paso by mutableStateOf<Paso?>(null)
        private set

    private val cerrojo = Any()
    private var progreso: TutorialProgress? = null
    @Volatile
    private var ui: AndroidMatchUI? = null

    fun empezar(leccion: TutorialLesson, gui: AndroidMatchUI) {
        synchronized(cerrojo) {
            ui = gui
            val p = TutorialProgress(leccion)
            progreso = p
            p.goTo(0, gui.gameView, yo(gui))
            publicar(p)
        }
    }

    fun cerrar() {
        synchronized(cerrojo) {
            progreso = null
            ui = null
        }
        NeoThreads.runLater { paso = null }
    }

    /** Un gesto de la mesa que el motor no ve (`forge.neo.tutorial.Gesture`). */
    fun gesto(que: String) {
        synchronized(cerrojo) {
            val p = progreso ?: return
            if (p.gesture(que)) avanzar(p)
        }
    }

    /** Un evento del motor, o un repaso si es null.  Desde cualquier hilo. */
    fun evento(evento: forge.game.event.GameEvent?) {
        synchronized(cerrojo) {
            val p = progreso ?: return
            val gui = ui ?: return
            if (p.isFinished) return
            val cerrado = runCatching { p.sample(gui.gameView, yo(gui), evento) }.getOrDefault(false)
            if (cerrado) avanzar(p)
        }
    }

    /** "Siguiente" en un paso de leer, o "Saltar este paso". */
    fun siguiente() {
        synchronized(cerrojo) {
            val p = progreso ?: return
            avanzar(p)
        }
    }

    private fun avanzar(p: TutorialProgress) {
        val gui = ui
        val acabada = p.next(gui?.gameView, gui?.let { yo(it) })
        if (acabada) {
            runCatching { NeoTutorial.markDone(p.lesson.id) }
        }
        publicar(p)
    }

    private fun yo(gui: AndroidMatchUI) = runCatching { gui.localPlayers?.firstOrNull() }.getOrNull()

    private fun publicar(p: TutorialProgress) {
        val step = p.current()
        val nuevo = if (step == null) {
            Paso(NeoText.get("tutorial.done"), "", true, p.size(), p.size(), p.lesson.title, terminada = true)
        } else {
            Paso(movil("${step.key}.title", step.title), movil("${step.key}.body", step.body), step.isRead, p.index + 1, p.size(), p.lesson.title)
        }
        NeoThreads.runLater { paso = nuevo }
    }

    /**
     * El texto del paso EN EL MOVIL: los que hablan de clic derecho, Ctrl+rueda
     * o Escape tienen su version `.body.android` (mantener pulsado, pellizcar,
     * el boton ≡).  Si no la hay, el del escritorio, que no habla de controles.
     */
    private fun movil(clave: String, escritorio: String): String {
        val k = "$clave.android"
        val t = NeoText.get(k)
        return if (t == k || t.isBlank()) escritorio else t
    }
}
