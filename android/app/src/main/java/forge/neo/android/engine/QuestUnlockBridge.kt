package forge.neo.android.engine

import android.util.Log
import forge.neo.NeoText
import forge.neo.android.ui.CardBrief
import forge.neo.quest.NeoQuest
import forge.neo.quest.NeoQuestUnlock

/**
 * DESBLOQUEAR EXPANSIONES EN LA QUEST.  Ver DECISIONES 481.
 *
 * Las reglas son del jar (`NeoQuestUnlock`, el escritorio igual): un
 * desbloqueo cada 20 victorias, las mas cercanas en fecha primero, el precio y
 * los tres sobres de regalo.  Aqui solo se leen y se pinta el botin.
 */
object QuestUnlockBridge {

    private const val TAG = "NeoDesbloqueo"

    /** Una expansion que se puede abrir. */
    data class Oferta(val indice: Int, val nombre: String, val precio: Int, val llega: Boolean)

    private var actuales: List<NeoQuestUnlock.Offer> = emptyList()

    /** La linea del cuartel, o null si esta Quest no desbloquea. */
    fun lineaDelCuartel(): String? = runCatching {
        if (!NeoQuestUnlock.available()) return@runCatching null
        val t = NeoQuestUnlock.tokens()
        if (t > 0) NeoText.get(if (t == 1) "quest.unlock.has.one" else "quest.unlock.has.many", t, NeoQuestUnlock.used())
        else NeoText.get("quest.unlock.wait", NeoQuestUnlock.winsPerUnlock(), NeoQuestUnlock.winsToNext())
    }.getOrNull()

    fun ofertas(onListo: (List<Oferta>, Long) -> Unit) {
        NeoThreads.onEngine {
            val creditos = runCatching { NeoQuest.credits() }.getOrDefault(0L)
            val lista = runCatching { NeoQuestUnlock.offers() }.getOrDefault(emptyList())
            actuales = lista
            val out = lista.mapIndexed { i, o ->
                val anyo = o.edition.date?.let { " (" + java.text.SimpleDateFormat("yyyy").format(it) + ")" } ?: ""
                Oferta(i, o.edition.name + anyo + "  ·  " + o.edition.code, o.price, creditos >= o.price)
            }
            NeoThreads.runLater { onListo(out, creditos) }
        }
    }

    /** Desbloquea la [indice]: el botin trae los sobres de regalo, o null si no se pudo. */
    fun desbloquear(indice: Int, onListo: (QuestMatch.Botin?) -> Unit) {
        NeoThreads.onEngine {
            val botin = runCatching {
                val o = actuales.getOrNull(indice) ?: return@runCatching null
                val r = NeoQuestUnlock.unlock(o) ?: return@runCatching null
                val cartas = ArrayList<CardBrief>()
                val nuevas = ArrayList<Boolean>()
                for (p in r.packs) for (c in p.cards.orEmpty()) {
                    runCatching { DeckLoader.retratarCarta(c) }.getOrNull()?.let {
                        cartas.add(it)
                        nuevas.add(p.isNew(c))
                    }
                }
                val lineas = ArrayList<String>()
                lineas.add(NeoText.get("quest.unlock.doneTitle", r.edition.name))
                lineas.add(if (r.packs.isEmpty()) NeoText.get("quest.unlock.noPacks") else NeoText.get("quest.unlock.doneSub"))
                QuestMatch.Botin(
                    ganado = true,
                    rival = r.edition.name,
                    lineas = lineas,
                    cartas = cartas,
                    nuevas = nuevas,
                    creditos = NeoQuest.credits(),
                    nivel = NeoQuest.level(),
                    victorias = NeoQuest.wins(),
                    derrotas = NeoQuest.losses(),
                )
            }.onFailure { Log.e(TAG, "no se ha podido desbloquear", it) }.getOrNull()
            NeoThreads.runLater { onListo(botin) }
        }
    }
}
