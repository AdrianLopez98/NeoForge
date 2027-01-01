package forge.neo.android.engine

import android.util.Log
import forge.gamemodes.rogue.RogueConfig
import forge.gamemodes.rogue.RogueEvent
import forge.gamemodes.rogue.RogueMetaProgress
import forge.gamemodes.rogue.path.NodeBazaar
import forge.gamemodes.rogue.path.NodeChest
import forge.gamemodes.rogue.path.NodeEvent
import forge.gamemodes.rogue.path.NodePlanebound
import forge.gamemodes.rogue.path.NodeSanctum
import forge.neo.rogue.RogueDeckRules
import forge.neo.rogue.RogueMapModel
import forge.neo.rogue.RoguePathLayout
import forge.neo.rogue.RogueScriptedPrompts
import forge.neo.rogue.RogueSession
import forge.neo.rogue.RogueStartRules
import forge.neo.rogue.RogueTable

/**
 * LA SONDA DE ROGUE COMMANDER (decision 717): la logica del modo, entera y sin
 * pantallas, en el movil.  `--ez neo.rogueProbe true`.
 *
 * Recorre lo mismo que `roguecheck` en el escritorio (comandantes, Planebounds
 * con su mazo y su plano, empezar, guardar y recargar, el mapa, bazar, cofre,
 * santuario, evento, el mazo, abandonar) con las MISMAS respuestas
 * (`RogueScriptedPrompts`, del jar), y lo deja en el registro con la etiqueta
 * `NeoRogueSonda`.  Los duelos NO se juegan aqui: la mesa de prueba contesta
 * "no ha acabado", que el modo trata como partida rota y no como derrota.
 *
 * Existe para saber, ANTES de hacer una sola pantalla, si lo que el modo pide
 * a la plataforma (recursos, `IGuiBase`, API de Java) esta en Android: eso no
 * da error al compilar, revienta al usarse.
 *
 * ⚠️ Empezar una run BORRA las guardadas, como en el escritorio: solo en el
 * emulador.
 */
object RogueProbe {

    private const val TAG = "NeoRogueSonda"

    @Volatile
    private var corriendo = false

    fun correr() {
        if (corriendo) return
        corriendo = true
        Thread({
            var bien = 0
            var mal = 0
            fun ver(ok: Boolean, que: String) {
                if (ok) bien++ else mal++
                Log.i(TAG, (if (ok) "[ok ] " else "[MAL] ") + que)
            }
            try {
                val mazos = RogueConfig.loadRogueDecks()
                val libres = mazos.filter { !it.isExperimental && it.isUnlocked }
                ver(libres.isNotEmpty(), "${libres.size} comandantes para empezar (${mazos.size} en total)")

                val planebounds = RogueConfig.loadPlanebounds()
                val rotos = planebounds.filter {
                    RogueConfig.loadPlaneboundDeck(it) == null || RogueMapModel.planeCard(NodePlanebound(it)) == null
                }.map { it.planeboundName() }
                ver(planebounds.isNotEmpty() && rotos.isEmpty(),
                    "${planebounds.size} Planebounds con mazo y plano" + (if (rotos.isEmpty()) "" else "; rotos: $rotos"))

                val reglas = RogueStartRules()
                ver(reglas.commanders().isNotEmpty() && reglas.canStart(),
                    "pantalla de inicio: ${reglas.commanders().size} comandantes, se puede empezar")

                val guion = RogueScriptedPrompts()
                val sinMesa = RogueTable { Log.w(TAG, "duelo saltado (sonda)"); null }
                val sesion = RogueSession(guion, sinMesa)
                val run = sesion.beginNewRun(RogueSession.StartOptions(libres.first(), false, listOf(), 0))
                ver(run != null && run.path != null && run.currentNode != null,
                    "run nueva: ${run?.path?.nodeCount ?: 0} nodos, vida ${run?.currentLife ?: 0}")
                if (run != null) {
                    val nombre = run.name
                    RogueSession.forget()
                    val cargada = RogueSession.current()
                    ver(cargada != null && cargada.name == nombre, "guardar y volver a cargar")

                    val modelo = RogueMapModel.build(cargada ?: run)
                    val colocado = RoguePathLayout.layout((cargada ?: run).path,
                        { i -> if ((cargada ?: run).path.getNode(i) is NodePlanebound) doubleArrayOf(270.0, 260.0) else doubleArrayOf(75.0, 75.0) },
                        0.0, 1.0)
                    ver(modelo.rows.isNotEmpty() && colocado.bounds().size == (cargada ?: run).path.nodeCount,
                        "mapa: ${modelo.rows.size} filas, ${colocado.bounds().size} nodos colocados en " +
                            "${colocado.width().toInt()}x${colocado.height().toInt()}")

                    val viva = RogueSession.inMemory()
                    if (viva != null) {
                        viva.addGold(40)
                        val bazar = NodeBazaar()
                        sesion.enterForTest(bazar)
                        ver(bazar.isCompleted && guion.lastBazaarItems > 0, "bazar: ${guion.lastBazaarItems} cosas")
                        val cofre = NodeChest()
                        sesion.enterForTest(cofre)
                        ver(cofre.isCompleted && guion.lastChestChoices == 2, "cofre: dos botines")
                        viva.loseLife(5)
                        val santuario = NodeSanctum()
                        sesion.enterForTest(santuario)
                        ver(santuario.isCompleted, "santuario (descanso posible: ${guion.lastRestEnabled})")
                        val evento = NodeEvent()
                        evento.setEvent(RogueEvent.values()[0])
                        sesion.enterForTest(evento)
                        ver(evento.isCompleted || sesion.hasEnded(), "evento ${RogueEvent.values()[0].displayName}")

                        val mazo = RogueDeckRules(viva)
                        ver(mazo.basicLands().isNotEmpty(), "mazo: ${mazo.basicLands().size} basicas para anyadir")
                    }

                    RogueSession.abandon()
                    val historial = RogueMetaProgress.getInstance().runHistory
                    ver(RogueSession.inMemory() == null && historial.isNotEmpty(),
                        "abandonar: borrada y en el historial (${historial.size} runs)")
                }
                for (aviso in AndroidGuiBase.drenarAvisos()) {
                    Log.i(TAG, "[aviso] $aviso")
                }
            } catch (t: Throwable) {
                mal++
                Log.e(TAG, "[MAL] la sonda ha reventado", t)
            } finally {
                Log.i(TAG, "$bien bien, $mal mal")
                corriendo = false
            }
        }, "rogue-run").apply { isDaemon = true }.start()
    }
}
