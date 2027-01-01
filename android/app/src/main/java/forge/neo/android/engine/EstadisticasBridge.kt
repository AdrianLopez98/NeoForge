package forge.neo.android.engine

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import forge.model.FModel
import forge.neo.android.ui.CardBrief
import forge.neo.stats.CardStats
import forge.neo.stats.DeckIdentity
import forge.neo.stats.DeckStats
import forge.neo.stats.GameLog
import forge.neo.stats.GameStore
import forge.neo.stats.StatsMode
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * LAS ESTADISTICAS (decision 945): lee lo que ha grabado `forge.neo.stats` del jar.
 *
 * Las cuentas son todas suyas; aqui solo se carga, se filtra y se busca la carta de
 * cada nombre.  Las partidas viven en memoria MIENTRAS se mira la pantalla y se
 * sueltan al salir ([soltar]): son miles de sucesos y en un movil la memoria es de la
 * mesa.
 */
object EstadisticasBridge {

    private const val TAG = "NeoStats"

    /** null = leyendo todavia. */
    var todas by mutableStateOf<List<GameLog>?>(null)
        private set

    fun cargar() {
        NeoThreads.onEngine {
            val t0 = System.currentTimeMillis()
            val leidas = runCatching {
                GameStore.flush()
                GameStore.mine().load().also { l -> l.forEach { DeckIdentity.findLands(it.deck) } }
            }.onFailure { Log.e(TAG, "no se han podido leer las partidas", it) }.getOrDefault(emptyList())
            Log.i(TAG, "" + leidas.size + " partidas en " + (System.currentTimeMillis() - t0) + " ms")
            NeoThreads.runLater { todas = leidas }
        }
    }

    fun soltar() {
        todas = null
    }

    fun dia(g: GameLog): LocalDate = Instant.ofEpochMilli(g.start).atZone(ZoneId.systemDefault()).toLocalDate()

    fun filtrar(de: List<GameLog>, modo: String?, anyo: Int?): List<GameLog> =
        if (modo == null && anyo == null) de
        else de.filter { (modo == null || StatsMode.label(it) == modo) && (anyo == null || dia(it).year == anyo) }

    /** La carta de ese nombre (en ingles, como se graba), o null si Forge ya no la trae. */
    fun retrato(nombre: String?): CardBrief? {
        if (nombre == null) return null
        val cartas = FModel.getMagicDb().commonCards
        if (!cartas.contains(nombre)) return null
        return runCatching { cartas.getCard(nombre)?.let { DeckLoader.retratarCarta(it) } }.getOrNull()
    }

    /** La carta que hace de cara de un mazo: su comandante, o la que mas danyo ha hecho. */
    fun portada(d: DeckStats): String? =
        d.commanders().firstOrNull() ?: CardStats.of(d.games).filter { !it.land }
            .maxWithOrNull(compareBy<CardStats> { it.damage }.thenBy { it.timesCast })?.name
}
