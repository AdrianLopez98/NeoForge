package forge.neo.android.engine

import android.util.Log
import forge.neo.NeoSettings
import forge.neo.NeoText
import forge.neo.android.ui.CardBrief
import forge.neo.horde.Horde
import forge.neo.horde.HordeBattle
import forge.neo.horde.MyHordes
import forge.neo.match.NeoFormat
import java.util.Random

/**
 * LA HORDA EN ANDROID (decision 819): tu mazo contra una biblioteca que se juega
 * sola.
 *
 * Las reglas, las hordas y los asientos son los del jar (`forge.neo.horde`,
 * el mismo que el escritorio): aqui solo se elige y se lanza con el
 * [MatchLauncher] de siempre, que ya admite asientos de fuera (`NeoGame.Seating`,
 * la puerta del Commander Draft).  Lo elegido se guarda con las claves del PC
 * (`horde.*`), que no comparte nadie mas.
 */
object HordaBridge {

    private const val TAG = "NeoHorda"

    /** Una horda, para elegirla: su nombre en tu idioma y la carta que la representa. */
    data class Retrato(
        val id: String, val nombre: String, val carta: CardBrief?,
        /** Lista nueva en cada partida, con cartas al azar de un tipo de criatura (decision 906). */
        val alAzar: Boolean = false,
        /** Quien la hizo, en las de jugadores. */
        val autor: String? = null,
        /** Hecha por ti (decision 926). */
        val mia: Boolean = false,
        /** Se puede jugar en red: sin cartas creadas por ti, que tus amigos no tienen. */
        val enRed: Boolean = true,
    ) {
        /** Las nueve de siempre: las de la fila.  Las demas van detras de «Mas hordas». */
        val fija: Boolean get() = !alAzar && autor == null && !mia
    }

    fun hordas(onListo: (List<Retrato>) -> Unit) {
        NeoThreads.onEngine {
            val lista = runCatching {
                val enRed = MyHordes.online().map { it.id }
                (Horde.everything() + MyHordes.list()).map { h ->
                    Retrato(
                        h.id, h.name, HordeBattle.face(h)?.let { DeckLoader.retratarCarta(it) },
                        h.isRandom, h.author, h.isMine, !h.isMine || h.id in enRed,
                    )
                }
            }.onFailure { Log.e(TAG, "no se han podido leer las hordas", it) }.getOrDefault(emptyList())
            NeoThreads.runLater { onListo(lista) }
        }
    }

    fun nombre(id: String): String = Horde.name(id)

    // ------------------------------------------------------------------
    //  Las tuyas (decision 926): la logica es la del jar, `MyHordes`
    // ------------------------------------------------------------------

    /** Lo que se ha entendido de la lista, ya con sus cartas para pintarlas. */
    class Lectura(
        val leida: MyHordes.Reading,
        val caras: Map<String, CardBrief>,
        /** Las fichas entre las que elegir: su guion y su carta. */
        val fichas: List<Pair<String, CardBrief>>,
    )

    /** Lee una lista escrita o pegada.  [llevas]: las fichas ya elegidas, que van las primeras. */
    fun leerLista(texto: String, llevas: List<String>, onListo: (Lectura?) -> Unit) {
        NeoThreads.onEngine {
            val lectura = runCatching {
                val leida = MyHordes.reading(texto)
                val todas = leida.kept(true).keys
                Lectura(
                    leida,
                    todas.mapNotNull { n -> MyHordes.card(n)?.let { n to DeckLoader.retratarCarta(it) } }.toMap(),
                    (llevas + MyHordes.suggestions(todas)).distinct()
                        .mapNotNull { s -> MyHordes.token(s)?.let { s to DeckLoader.retratarFicha(it) } },
                )
            }.onFailure { Log.e(TAG, "no se ha podido leer la lista", it) }.getOrNull()
            NeoThreads.runLater { onListo(lectura) }
        }
    }

    /** Un mazo como lista, sin sus tierras. */
    fun listaDeMazo(clave: String, onListo: (String) -> Unit) {
        NeoThreads.onEngine {
            val texto = runCatching { DeckLoader.deckDe(clave)?.let { MyHordes.textOf(it) } }
                .onFailure { Log.e(TAG, "no se ha podido leer el mazo", it) }.getOrNull().orEmpty()
            NeoThreads.runLater { onListo(texto) }
        }
    }

    /** La tuya con ese identificador, o null. */
    fun mia(id: String): Horde? = runCatching { MyHordes.list().firstOrNull { it.id == id } }.getOrNull()

    /** La guarda.  Su identificador, o null si no se ha podido. */
    fun guardarMia(
        nombre: String, cartas: Map<String, Int>, fichas: List<String>, parte: MyHordes.Share, portada: String?,
        antes: Horde?, onListo: (String?) -> Unit,
    ) {
        NeoThreads.onEngine {
            val id = runCatching { MyHordes.save(nombre, cartas, fichas, parte, portada, antes).id }
                .onFailure { Log.e(TAG, "la horda no se ha podido guardar", it) }.getOrNull()
            NeoThreads.runLater { onListo(id) }
        }
    }

    fun borrarMia(h: Horde) {
        runCatching { MyHordes.delete(h) }.onFailure { Log.e(TAG, "la horda no se ha podido borrar", it) }
    }

    /** Los formatos con mazos que elegir: los del PC. */
    val formatos: List<NeoFormat> = HordeBattle.formats()

    fun leer(clave: String, deFabrica: String): String =
        runCatching { NeoSettings.get("horde.$clave", deFabrica) }.getOrNull() ?: deFabrica

    fun guardar(clave: String, valor: String) {
        runCatching {
            NeoSettings.set("horde.$clave", valor)
            NeoSettings.save()
        }
    }

    /**
     * Juega.  La biblioteca de la Horda se sortea en el hilo del motor: lee el
     * catalogo de cartas.
     *
     * @param onFin en el hilo de interfaz, una vez, al cerrarse el match.
     */
    fun jugar(
        horda: String,
        nivel: HordeBattle.Level,
        tamanyo: HordeBattle.Size,
        vidas: HordeBattle.Life,
        formato: NeoFormat,
        mazo: String,
        /** El mazo de cada aliado IA (decision 837), o null en los que van al azar: se tiran aqui, en cada partida. */
        aliados: List<String?>,
        onListo: (String?) -> Unit,
        onFin: () -> Unit,
    ) {
        MatchHub.marcarArrancando(true)
        NeoThreads.onEngine {
            val mio = DeckLoader.deckDe(mazo)
            val azar = Random()
            val batalla = runCatching {
                // Sin repetir, si se puede, los que ya estan en la mesa (decision 951).
                val elegidos = aliados.map { clave -> clave?.let { DeckLoader.deckDe(it) } }
                val sentados = (elegidos + mio).toMutableList()
                val suyos = elegidos.mapNotNull { d ->
                    (d ?: HordeBattle.randomAlly(formato, azar, sentados)).also { sentados.add(it) }
                }
                HordeBattle(Horde.byId(horda), nivel, tamanyo, vidas, formato, nombre(horda), azar, suyos)
            }.onFailure { Log.e(TAG, "la horda no se ha podido montar", it) }
            val b = batalla.getOrNull()
            if (mio == null || b == null) {
                MatchHub.marcarArrancando(false)
                NeoThreads.runLater { onListo(batalla.exceptionOrNull()?.message ?: mazo) }
                return@onEngine
            }
            NeoThreads.runLater {
                // suelta: con el modo desarrollador puesto, sus trampas tambien aqui (decision 822).
                // Tu, tus aliados y la Horda la ultima: juega cuando ya han jugado todos.
                MatchLauncher.jugar(
                    listOf(mio) + b.seatDecks(), formato, onFin = { onFin() }, asientos = b, suelta = true,
                    onListo = onListo,
                )
            }
        }
    }
}
