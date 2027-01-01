package forge.neo.android.engine

import android.util.Log
import forge.card.CardEdition
import forge.neo.NeoText
import forge.neo.deck.SetRotation
import forge.neo.league.League
import forge.neo.quest.NeoQuest
import forge.neo.quest.NeoQuestRotation

/**
 * RETIRAR EXPANSIONES, en la Quest y en la Liga (decision 930).  Las reglas son del jar ([SetRotation],
 * [NeoQuestRotation], `League.rotation`); aqui solo se hace la foto para pintarla.
 */
object RotacionBridge {

    private const val TAG = "NeoRotacion"

    class Opcion(val codigo: String, val nombre: String, val tienes: Int)

    /** [mirar]: si se puede y lo que pierde tu mazo se le pregunta al jar, fuera del hilo de la interfaz. */
    class Vista(
        val texto: String,
        val opciones: List<Opcion>,
        val marcadas: Set<String>,
        val retiradas: List<Opcion>,
        val mirar: (Set<String>) -> Pair<Boolean, String>,
    )

    private fun nombre(e: CardEdition) =
        e.name + (e.date?.let { "  ·  " + java.text.SimpleDateFormat("yyyy").format(it) } ?: "")

    private fun opciones(l: List<SetRotation.Option>) = l.map { Opcion(it.edition().code, nombre(it.edition()), it.owned()) }

    /** Si se puede con esas, y lo que hay que decir debajo. */
    private fun veredicto(marcadas: Set<String>, problema: (Set<String>) -> String?, pierde: (Set<String>) -> Int): Pair<Boolean, String> {
        if (marcadas.isEmpty()) return false to ""
        problema(marcadas)?.let { return false to NeoText.get(it) }
        val n = pierde(marcadas)
        return true to if (n == 0) "" else NeoText.get("rotation.lost", n)
    }

    /** Null si no hay nada que retirar: se empieza la temporada sin preguntar. */
    fun deLaLiga(l: League): Vista? {
        val o = l.rotation()
        if (o.isEmpty()) return null
        val marcadas = l.suggestedRotation()
        return Vista(NeoText.get("rotation.league", SetRotation.markedNote(marcadas)), opciones(o), marcadas, emptyList()) {
            veredicto(it, l::rotationProblem, l::rotationLoss)
        }
    }

    // ---- la Quest ----------------------------------------------------

    /** La linea del cuartel, o null si esta Quest no tiene rotacion. */
    fun lineaDelCuartel(): String? = runCatching {
        if (!NeoQuestRotation.available()) null
        else NeoText.get("rotation.now", NeoQuestRotation.options().size, NeoQuestRotation.retired().size)
    }.getOrNull()

    /** [alSubir]: solo si los rivales acaban de subir de nivel, y con unas ya marcadas.  Null si no toca. */
    fun deLaQuest(alSubir: Boolean, onListo: (Vista?) -> Unit) = enElMotor({
        if (!NeoQuestRotation.available() || (alSubir && !NeoQuestRotation.due())) null
        else {
            val marcadas = if (alSubir) NeoQuestRotation.suggested() else emptySet()
            Vista(
                if (alSubir) NeoText.get("rotation.quest.up", NeoQuest.tierLabel(), SetRotation.markedNote(marcadas))
                else NeoText.get("rotation.quest"),
                opciones(NeoQuestRotation.options()), marcadas,
                NeoQuestRotation.retiredSets().map { Opcion(it.code, nombre(it), 0) },
            ) { veredicto(it, NeoQuestRotation::problem, NeoQuestRotation::lost) }
        }
    }, onListo)

    /** Contestada: se retiran esas (ninguna, si se sigue con todas) y, si era la propuesta, no se repite. */
    fun contestar(retirar: Set<String>, alSubir: Boolean, onListo: () -> Unit) = enElMotor({
        if (retirar.isNotEmpty()) NeoQuestRotation.retire(retirar)
        if (alSubir) NeoQuestRotation.asked()
    }) { onListo() }

    fun devolver(codigo: String, onListo: () -> Unit) = enElMotor({ NeoQuestRotation.restore(codigo) }) { onListo() }

    private fun <T> enElMotor(que: () -> T?, luego: (T?) -> Unit) {
        NeoThreads.onEngine {
            val r = runCatching(que).onFailure { Log.e(TAG, "rotacion", it) }.getOrNull()
            NeoThreads.runLater { luego(r) }
        }
    }

    fun mirar(v: Vista, marcadas: Set<String>, onListo: (Pair<Boolean, String>) -> Unit) =
        enElMotor({ v.mirar(marcadas) }) { onListo(it ?: (false to "")) }
}
