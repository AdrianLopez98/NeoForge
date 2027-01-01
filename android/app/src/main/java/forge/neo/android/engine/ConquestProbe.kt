package forge.neo.android.engine

import android.util.Log
import forge.neo.conquest.ConquestDeckContext
import forge.neo.conquest.ConquestFight
import forge.neo.conquest.ConquestMapView
import forge.neo.conquest.ConquestSession

/**
 * LA SONDA DE PLANAR CONQUEST (decision 870): la logica del modo, entera y sin
 * pantallas, en el movil.  `--ez neo.conquestProbe true`, etiqueta
 * `NeoConquestSonda`.
 *
 * Por lo mismo que [RogueProbe]: que falte un recurso, una clase con JavaFX o
 * una API de Java no da error al compilar, revienta al usarse.  Las batallas se
 * MONTAN (asientos, mazos, cara) pero no se juegan: la mesa contesta "no ha
 * acabado", que el modo trata como rota, y la siguiente tiene que poder empezar.
 *
 * Crea y borra su propia conquista; las del jugador no se tocan.
 */
object ConquestProbe {

    private const val TAG = "NeoConquestSonda"
    private const val NOMBRE = "sonda"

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
            fun <T> paso(que: String, f: () -> T): T? = try {
                f()
            } catch (t: Throwable) {
                ver(false, "$que: $t")
                Log.e(TAG, que, t)
                null
            }
            val t0 = System.currentTimeMillis()
            paso("borrar la de antes") { ConquestSession.delete(NOMBRE) }
            val planos = paso("planos") { ConquestSession.startPlanes() }.orEmpty()
            ver(planos.size > 5, "${planos.size} planos para empezar: ${planos.joinToString { it.name() }}")
            for (p in planos) {
                paso("comandantes de ${p.name()}") {
                    val c = ConquestSession.startCommanders(p.name())
                    val w = if (c.isEmpty()) emptyList() else ConquestSession.startWalkers(p.name(), c.first())
                    ver(c.isNotEmpty() && w.isNotEmpty(), "${p.name()}: ${c.size} comandantes, ${w.size} planeswalkers")
                }
            }
            paso("crear") {
                val p = planos.first { it.name() == "Alara" }
                val c = ConquestSession.startCommanders(p.name()).first()
                val w = ConquestSession.startWalkers(p.name(), c).first()
                val problema = ConquestSession.create(NOMBRE, p.name(), c, w)
                ver(problema == null, "crear una conquista: ${problema ?: "bien"}")
            }
            paso("mapa") {
                val m = ConquestSession.map()
                ver(m.cells().size == m.total() && m.lead().problem() == null,
                    "mapa: ${m.regions().size} regiones, ${m.cells().size} casillas, mazo de ${m.lead().cards()}")
                ver(ConquestSession.saves().any { it.name() == NOMBRE }, "sale en la lista de guardadas")
            }
            val sinMesa = ConquestFight.Table { s ->
                Log.i(TAG, "asientos: ${s.opponentPlayer().name}, mazo ${s.opponentDeck().main.countAll()}, " +
                    "cara ${s.face()?.name}, variantes ${s.variants()}, al mejor de ${s.gamesPerMatch()}")
                null
            }
            paso("batalla") {
                val a = ConquestFight.here()?.play(sinMesa)?.ending()
                val b = ConquestFight.here()?.play(sinMesa)?.ending()
                ver(a == ConquestFight.Ending.BROKEN && b == a, "una batalla rota no bloquea la siguiente ($a, $b)")
            }
            paso("caos") {
                val f = ConquestFight.chaos()
                val r = f.play(sinMesa)
                ver(r.ending() == ConquestFight.Ending.BROKEN && f.worldName() != null, "batalla del caos de ${f.worldName()}")
            }
            for (o in forge.gamemodes.planarconquest.ConquestEvent.ChaosWheelOutcome.values()) {
                paso("rueda $o") {
                    val r = ConquestFight.testWin(o.name, false)
                    ver(r.ending() == ConquestFight.Ending.WON, "rueda $o: ${r.steps().joinToString { it.kind().name }}")
                }
            }
            paso("region") {
                val r = ConquestFight.testWin("SHARDS", true)
                val m = ConquestSession.map()
                ver(r != null && m.regions()[0].done() && ConquestSession.leaders().size > 1,
                    "region entera: ${ConquestSession.leaders().size} comandantes")
                val lejos = m.cells().first { it.state() == ConquestMapView.State.OPEN && it.place() != m.at() }
                val camino = ConquestSession.walkTo(lejos.place())
                ver(camino != null && ConquestSession.map().at() == lejos.place(), "caminar ${camino?.size} casillas")
            }
            paso("eter") {
                val f = ConquestSession.startFilter()
                val e = ConquestSession.aether(f)
                val carta = if (e.available() && e.affordable()) ConquestSession.pull(f) else null
                ver(e.locked() > 0, "Eter: ${e.matching()} posibles, sale ${carta?.name}")
            }
            paso("exilio") {
                val una = ConquestSession.cards(false).filter { ConquestSession.tradeProblem(listOf(it), false) == null }.take(1)
                val fuera = ConquestSession.trade(una, false)
                val hay = ConquestSession.cards(true).size
                val vuelta = ConquestSession.trade(una, true)
                ver(una.isNotEmpty() && fuera == null && hay == 1, "exiliar ${una.firstOrNull()?.name}; recuperar: ${vuelta ?: "bien"}")
            }
            paso("mazo") {
                val ctx = ConquestDeckContext(ConquestSession.map().lead().card().name)
                val ed = forge.neo.deck.DeckEditor.copyOf(ctx, ctx.deck())
                ver(ctx.pool().isNotEmpty() && ed != null, "editor: ${ctx.pool().size} cartas en la coleccion")
                ctx.done()
            }
            paso("viajar") {
                ConquestSession.testEmblems(50)
                val otro = ConquestSession.planes().first { !it.unlocked() }
                val problema = ConquestSession.planeswalk(otro.name())
                ver(problema == null && ConquestSession.map().plane() == otro.name(), "viajar a ${otro.name()}: ${problema ?: "bien"}")
                ver(ConquestSession.stats(null).wins() > 0, "estadisticas")
            }
            // Un nombre que no es ASCII: el XML de Forge lo escribia en una carpeta que no existe.
            for (nombre in listOf("sonda 私の征服", "sonda conquête", "sonda Моё")) {
                paso("guardar «$nombre»") {
                    ConquestSession.delete(nombre)
                    val c = ConquestSession.startCommanders("Alara").first()
                    val w = ConquestSession.startWalkers("Alara", c).first()
                    val problema = ConquestSession.create(nombre, "Alara", c, w)
                    val sale = ConquestSession.saves().any { it.name() == nombre }
                    val abre = ConquestSession.open(nombre) && ConquestSession.map().save() == nombre
                    ver(problema == null && sale && abre, "«$nombre» se guarda y vuelve (sale $sale, abre $abre)")
                    ConquestSession.delete(nombre)
                }
            }
            paso("borrar") {
                ConquestSession.delete(NOMBRE)
                ver(ConquestSession.saves().none { it.name() == NOMBRE }, "borrar")
            }
            Log.i(TAG, "FIN: $bien bien, $mal mal, ${System.currentTimeMillis() - t0} ms")
            corriendo = false
        }, "conquest-sonda").start()
    }
}
