package forge.neo.android.engine

import android.util.Log
import forge.item.PaperCard
import forge.neo.NeoText
import forge.neo.android.ui.CardBrief
import forge.neo.match.NeoFormat
import forge.neo.series.SetSeries

/**
 * LA SERIE EXPANSION A EXPANSION (decision 907), por el lado del motor.
 *
 * Las reglas enteras son del jar (`forge.neo.series.SetSeries`, las mismas del
 * PC): que se abre, que se gana y como se guarda.  Aqui solo se retrata para
 * Compose y se lanza la partida.  Los textos son los de `NeoText`.
 */
object SerieBridge {

    private const val TAG = "NeoSerie"

    /** Una expansion por la que empezar, en orden de salida. */
    data class Opcion(val codigo: String, val nombre: String, val anyo: Int)

    data class Ronda(
        val codigo: String,
        val nombre: String,
        /** 1 ganada, -1 perdida, 0 sin jugar. */
        val resultado: Int,
        val premio: String,
    )

    /** Una serie tal y como se pinta. */
    data class Serie(
        val id: String,
        val nombre: String,
        val ronda: Int,
        val total: Int,
        val expansion: String,
        val anyo: Int,
        val paso: SetSeries.Step,
        val sobres: Int,
        val ganadas: Int,
        val perdidas: Int,
        val coleccion: Int,
        val enMazo: Int,
        val puedeJugar: Boolean,
        val rondas: List<Ronda>,
        /** El rival ya tiene mazo: se puede mirar. */
        val rivalConMazo: Boolean,
        /** Con mazos de Commander de 60 (decision 919). */
        val commander: Boolean,
        /** Comandantes que quedan por elegir en esta ronda. */
        val comandantes: Int,
    )

    /** Lo que devuelve abrir sobres o perder: la serie como queda y las cartas nuevas. */
    data class Nuevas(val serie: Serie, val titulo: String, val cartas: List<CardBrief>)

    /** Una lista de cartas para elegir una; el indice es el de esta lista. */
    data class Eleccion(val que: Que, val cartas: List<CardBrief>)

    /** Que se elige.  [clave] es la de sus textos: `series.<clave>.title`, `.note`, `.take`. */
    enum class Que(val clave: String) { PREMIO("prize"), QUITAR("ban"), COMANDANTE("leader") }

    fun opciones(onListo: (List<Opcion>) -> Unit) = enMotor(emptyList<Opcion>(), onListo) {
        SetSeries.chronology().map { Opcion(it.code.orEmpty(), it.name.orEmpty(), anyoDe(it)) }
    }

    fun todas(onListo: (List<Serie>) -> Unit) = enMotor(emptyList<Serie>(), onListo) {
        SetSeries.all().map(::retratar)
    }

    fun crear(codigo: String, rondas: Int, sobres: Int, rival: SetSeries.Rival, alMejorDe3: Boolean,
              commander: Boolean, onListo: (Serie?) -> Unit) = enMotor(null, onListo) {
        val desde = SetSeries.chronology().firstOrNull { it.code == codigo } ?: return@enMotor null
        SetSeries.create(desde, rondas, sobres, rival, alMejorDe3, commander)?.let(::retratar)
    }

    fun leer(id: String, onListo: (Serie?) -> Unit) = enMotor(null, onListo) { SetSeries.byId(id)?.let(::retratar) }

    fun abrir(id: String, onListo: (Nuevas?) -> Unit) = enMotor(null, onListo) {
        val s = SetSeries.byId(id) ?: return@enMotor null
        val cartas = s.open()
        Nuevas(retratar(s), NeoText.get("series.got", cartas.size, s.edition()?.name.orEmpty()), ordenadas(cartas))
    }

    /** El mazo que lleva el rival ahora, por coste (Justin, 28-12-2026). */
    fun mazoDelRival(id: String, onListo: (Nuevas?) -> Unit) = enMotor(null, onListo) {
        val s = SetSeries.byId(id) ?: return@enMotor null
        val mazo = s.rivalDeck()
        val cartas = mazo?.commanders.orEmpty() + mazo?.main?.toFlatList().orEmpty()
            .sortedWith(compareBy<PaperCard> { it.rules.type.isLand }.thenBy { it.rules.manaCost.cmc }.thenBy { it.name })
        Nuevas(retratar(s), NeoText.get("series.rival.deck"), cartas.map { DeckLoader.retratarCarta(it) })
    }

    /** Lo que se puede elegir ahora: el premio, o la que se le quita al rival. */
    private var ofrecidas: List<PaperCard> = emptyList()

    fun paraElegir(id: String, onListo: (Eleccion?) -> Unit) = enMotor(null, onListo) {
        val s = SetSeries.byId(id) ?: return@enMotor null
        val que = when (s.step()) {
            SetSeries.Step.BAN -> Que.QUITAR
            SetSeries.Step.LEADER -> Que.COMANDANTE
            else -> Que.PREMIO
        }
        ofrecidas = when (que) {
            Que.QUITAR -> s.rivalCards()
            Que.COMANDANTE -> s.leaders()
            Que.PREMIO -> s.prizes()
        }
        Eleccion(que, ofrecidas.map { DeckLoader.retratarCarta(it) })
    }

    /**
     * @param indice en la lista de [paraElegir], o null: no quitar nada, o un comandante al azar
     * @return la serie, y la carta que ha salido si era al azar
     */
    fun elegir(id: String, indice: Int?, onListo: (Nuevas?) -> Unit) = enMotor(null, onListo) {
        val s = SetSeries.byId(id) ?: return@enMotor null
        val carta = indice?.let { ofrecidas.getOrNull(it) }
        var salida: PaperCard? = null
        when (s.step()) {
            SetSeries.Step.BAN -> s.ban(carta)
            SetSeries.Step.LEADER -> salida = s.takeLeader(carta).takeIf { carta == null }
            else -> s.takePrize(carta)
        }
        Nuevas(retratar(s), NeoText.get("series.leader.got"), ordenadas(listOfNotNull(salida)))
    }

    fun siguiente(id: String, onListo: (Serie?) -> Unit) = enMotor(null, onListo) {
        SetSeries.byId(id)?.let { it.next(); retratar(it) }
    }

    fun borrar(id: String, onListo: (Boolean) -> Unit) = enMotor(false, onListo) {
        SetSeries.byId(id)?.delete()
        true
    }

    fun abrirEditor(id: String, onListo: (DeckEditorBridge.Retrato) -> Unit) {
        NeoThreads.onEngine {
            val s = SetSeries.byId(id) ?: return@onEngine
            DeckEditorBridge.abrirConContexto(
                contexto = s.editor(),
                gameType = forge.game.GameType.Sealed,
                deck = s.deck(),
                nombreNuevo = s.label(),
                onListo = onListo,
            )
        }
    }

    /**
     * LA PARTIDA DE LA RONDA.  Abandonar concede (`MatchHub.abandonar`), asi que
     * salirse llega a [onFin] como derrota.
     */
    fun jugar(id: String, onFin: (Boolean) -> Unit, onListo: (String?) -> Unit) {
        NeoThreads.onEngine {
            try {
                val s = SetSeries.byId(id)
                val mio = s?.deckToPlay()
                val rival = s?.rivalDeck()
                if (mio == null || rival == null) {
                    NeoThreads.runLater { onListo("") }
                } else {
                    MatchLauncher.jugar(listOf(mio, rival), NeoFormat.SELLADO, "", onFin, partidas = s.games(),
                        // En Commander, sus reglas: las de los drafts de Commander.
                        asientos = s.seating(), modoStats = forge.neo.stats.StatsMode.SERIES) { f ->
                        NeoThreads.runLater { onListo(f) }
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "la ronda no arranco", t)
                NeoThreads.runLater { onListo(t.javaClass.simpleName + ": " + (t.message ?: "")) }
            }
        }
    }

    /** Apunta la ronda; si se ha perdido, con los sobres de consuelo. */
    fun anotar(id: String, gane: Boolean, onListo: (Nuevas?) -> Unit) = enMotor(null, onListo) {
        val s = SetSeries.byId(id) ?: return@enMotor null
        val cartas = s.record(gane)
        Nuevas(retratar(s), NeoText.get("series.pity", SetSeries.PITY, s.edition()?.name.orEmpty()), ordenadas(cartas))
    }

    private fun retratar(s: SetSeries): Serie {
        val resultados = s.results()
        val rondas = (0 until s.total()).map { r ->
            val e = s.edition(r)
            Ronda(
                e?.code ?: s.order()[r],
                e?.name.orEmpty(),
                if (r >= resultados.length) 0 else if (resultados[r] == 'W') 1 else -1,
                s.prize(r).let { if (it.isEmpty()) it else forge.util.CardTranslation.getTranslatedName(it) },
            )
        }
        val e = s.edition()
        return Serie(
            s.id(), s.label(), s.round() + 1, s.total(), e?.name.orEmpty(), e?.let(::anyoDe) ?: 0, s.step(), s.packs(),
            s.wins(), s.losses(), s.collectionSize(), s.deckSize(), s.deckProblem() == null, rondas,
            s.rivalDeck()?.main?.isEmpty == false, s.isCommander, s.leadersLeft(),
        )
    }

    private fun ordenadas(cartas: List<PaperCard>): List<CardBrief> =
        cartas.sortedWith(compareByDescending<PaperCard> { it.rarity.ordinal }.thenBy { it.name })
            .map { DeckLoader.retratarCarta(it) }

    private fun anyoDe(e: forge.card.CardEdition): Int =
        java.util.Calendar.getInstance().apply { time = e.date }.get(java.util.Calendar.YEAR)

    private fun <T> enMotor(siFalla: T, onListo: (T) -> Unit, que: () -> T) {
        NeoThreads.onEngine {
            val r = try {
                que()
            } catch (t: Throwable) {
                Log.e(TAG, "la serie ha fallado", t)
                siFalla
            }
            NeoThreads.runLater { onListo(r) }
        }
    }
}
