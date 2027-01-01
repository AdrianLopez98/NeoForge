package forge.neo.android.engine

import forge.deck.Deck
import forge.item.PaperCard
import forge.neo.android.ui.CardBrief
import forge.neo.deck.CommanderChoice
import forge.neo.match.NeoFormat

/**
 * ELEGIR CON QUE COMANDANTE JUEGA UN MAZO, solo para la proxima partida
 * (decision 184).
 *
 * Lo trajo Forge el 29-09-2026 (#12052) a su lobby; el escritorio lo tiene en
 * su pantalla de mazos.  Las cuentas son las del jar (`CommanderChoice`, que a
 * su vez son las de Forge): quien puede llevar el mazo, con que pareja, y la
 * COPIA del mazo con otros comandantes.  Aqui solo se pasan a `CardBrief` para
 * pintarlas y se hacen en el hilo del motor: para cada carta del mazo el
 * motor mira si seguiria siendo legal con ella.
 *
 * El mazo guardado no se toca nunca.  Lo elegido se recuerda en la sesion, por
 * mazo, y `aplicar` lo pone al arrancar la partida.
 */
object ComandantePuente {

    /** Una opcion para pintar: la carta (o la pareja de siempre) y su etiqueta. */
    data class Opcion(
        val indice: Int,
        val cartas: List<CardBrief>,
        val porDefecto: Boolean,
        val sugerido: Boolean,
        /** Es la que lleva el mazo ahora. */
        val actual: Boolean,
    )

    data class Parejas(
        val parejas: List<CardBrief>,
        /** Si puede ir sin pareja (si no, "Sin pareja" no se ofrece). */
        val sinPareja: Boolean,
        /** Cual lleva ahora: -1 sin pareja, o su indice en `parejas`; null si ninguna. */
        val actual: Int?,
    )

    // Lo ultimo que se ha ensenyado, para contestar por indice sin mandar
    // PaperCard a la interfaz.  Solo se toca en el hilo del motor.
    private var mazoMirado: Deck? = null
    private var opciones: List<CommanderChoice.Option> = emptyList()
    private var parejasMiradas: List<PaperCard> = emptyList()
    private var comandanteMirado: PaperCard? = null

    fun seOfrece(formato: NeoFormat?): Boolean =
        formato != null && CommanderChoice.applies(formato.gameType)

    private fun df(formato: NeoFormat) = formato.gameType.deckFormat

    /** Quien lo lleva ahora (lo elegido, o los de siempre), para el boton. */
    fun actual(clave: String, formato: NeoFormat, onListo: (List<CardBrief>) -> Unit) {
        NeoThreads.onEngine {
            val deck = DeckLoader.deckDe(clave)
            val quien = if (deck == null) emptyList()
                else (CommanderChoice.remembered(deck, df(formato)) ?: deck.commanders)
                    .map { DeckLoader.retratarCarta(it) }
            NeoThreads.runLater { onListo(quien) }
        }
    }

    /** Si ese mazo tiene a quien elegir. */
    fun hayEleccion(clave: String, formato: NeoFormat, onListo: (Boolean) -> Unit) {
        NeoThreads.onEngine {
            val deck = DeckLoader.deckDe(clave)
            val hay = deck != null && runCatching {
                CommanderChoice.hasChoices(deck, CommanderChoice.options(deck, df(formato)), df(formato))
            }.getOrDefault(false)
            NeoThreads.runLater { onListo(hay) }
        }
    }

    fun opciones(clave: String, formato: NeoFormat, onListo: (List<Opcion>) -> Unit) {
        NeoThreads.onEngine {
            val deck = DeckLoader.deckDe(clave)
            val lista = if (deck == null) emptyList() else runCatching {
                CommanderChoice.options(deck, df(formato))
            }.getOrDefault(emptyList())
            mazoMirado = deck
            opciones = lista
            val ahora = deck?.let { CommanderChoice.remembered(it, df(formato)) ?: it.commanders }
            val brief = lista.mapIndexed { i, o ->
                Opcion(
                    indice = i,
                    cartas = o.commanders.map { DeckLoader.retratarCarta(it) },
                    porDefecto = o.isDefault,
                    sugerido = o.isSuggested,
                    actual = ahora != null && (CommanderChoice.same(o.commanders, ahora) ||
                        // Una pareja elegida que no es la de siempre: la marca
                        // va a su primera mitad, la que se eligio en el paso 1.
                        (o.commanders.size == 1 && ahora.size == 2 && deck != null &&
                            !CommanderChoice.same(ahora, deck.commanders) && ahora[0] == o.commanders[0])),
                )
            }
            NeoThreads.runLater { onListo(brief) }
        }
    }

    /** Las parejas posibles de la opcion `indice` (vacio: no admite pareja). */
    fun parejas(indice: Int, formato: NeoFormat, onListo: (Parejas) -> Unit) {
        NeoThreads.onEngine {
            val deck = mazoMirado
            val o = opciones.getOrNull(indice)
            val res = if (deck == null || o == null || o.commanders.size != 1) {
                Parejas(emptyList(), true, null)
            } else {
                val c = o.commanders[0]
                val lista = runCatching { CommanderChoice.partners(deck, c, df(formato)) }
                    .getOrDefault(emptyList())
                comandanteMirado = c
                parejasMiradas = lista
                val ahora = CommanderChoice.remembered(deck, df(formato)) ?: deck.commanders
                val actual = when {
                    ahora.size == 1 && ahora[0] == c -> -1
                    ahora.size == 2 && ahora.contains(c) -> lista.indexOfFirst { ahora.contains(it) }.takeIf { it >= 0 }
                    else -> null
                }
                Parejas(lista.map { DeckLoader.retratarCarta(it) },
                    CommanderChoice.allowsNoPartner(deck, o, df(formato)), actual)
            }
            NeoThreads.runLater { onListo(res) }
        }
    }

    /**
     * Elegir: la opcion `indice`, y si es una carta con pareja, `pareja` (su
     * indice en lo ultimo que dio `parejas`, o -1 = sin pareja).
     */
    fun elegir(indice: Int, pareja: Int?, formato: NeoFormat, onListo: () -> Unit) {
        NeoThreads.onEngine {
            val deck = mazoMirado
            val o = opciones.getOrNull(indice)
            if (deck != null && o != null) {
                val eleccion: List<PaperCard> = if (pareja == null || pareja < 0) o.commanders
                    else listOfNotNull(comandanteMirado, parejasMiradas.getOrNull(pareja))
                CommanderChoice.remember(deck, df(formato), eleccion)
            }
            NeoThreads.runLater { onListo() }
        }
    }

    /** El mazo tal y como se va a jugar.  En el hilo que sea: no llama a la interfaz. */
    fun aplicar(deck: Deck, formato: NeoFormat?): Deck {
        if (formato == null || !seOfrece(formato)) return deck
        return CommanderChoice.apply(deck, CommanderChoice.remembered(deck, df(formato)))
    }
}
