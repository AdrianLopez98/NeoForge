package forge.neo.android.engine

import forge.card.CardRarity
import forge.card.CardType
import forge.item.PaperCard
import forge.model.FModel
import forge.neo.android.ui.CardBrief
import forge.neo.deck.CardLibrary
import forge.neo.quest.NeoQuest
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.function.Predicate

/**
 * LA ENCICLOPEDIA: todas las cartas para MIRARLAS, sin mazo detras (27-09-2026).
 *
 * Pedida en itch.io para el PC (*"browse and filter cards without having to
 * enter the deck-building screen"*) y traida aqui el mismo dia.  Toda la logica
 * es la del escritorio, `forge.neo.deck.CardLibrary`, que llega por el jar
 * (regla 2.2): buscar, expansion con SU impresion, formato, "lo ultimo", orden
 * por novedad y "tengo / me faltan" contra una Quest.  Aqui solo hay el mismo
 * patron que el editor (`DeckEditorBridge`): todo se pregunta en el hilo del
 * motor y a Compose solo cruzan retratos inmutables ([CardBrief]).
 *
 * ## Por paginas, y por que
 *
 * Una consulta vacia son 33.000 cartas.  Retratarlas todas de golpe son un par
 * de segundos de hilo del motor para pintar las doce primeras.  Asi que la
 * lista de `PaperCard` se queda aqui, y la rejilla pide retratos por tramos a
 * medida que se desplaza ([pagina]).  La identidad de una casilla es su indice
 * en la ULTIMA busqueda: por eso cada busqueda lleva un numero, y una pagina
 * que llega de una busqueda vieja se tira.
 */
object LibraryBridge {

    /** Lo que la pantalla necesita para montar sus desplegables. */
    data class Arranque(
        val total: Int,
        val ediciones: List<Edicion>,
        /** La ultima expansion ya publicada, para el boton "Lo ultimo". */
        val ultima: String?,
        val formatos: List<String>,
        /** Las partidas de Quest guardadas.  Vacio = no hay filtro de coleccion. */
        val quests: List<String>,
        val questActual: String?,
        /** Los ilustradores, de la A a la Z (decision 958). */
        val artistas: List<String> = emptyList(),
    )

    data class Edicion(val codigo: String, val nombre: String, val fecha: String, val cartas: Int)

    /** Lo que se pide.  Todo opcional: la consulta vacia devuelve todo. */
    data class Consulta(
        val texto: String = "",
        /** Tambien en el texto de reglas: encendido de fabrica, como el editor (decision 386). */
        val enReglas: Boolean = true,
        /** Mascara de `Mana`: 0 = cualquier color. */
        val colores: Int = 0,
        /** Color de la CARTA (false) o identidad de comandante (true). */
        val porIdentidad: Boolean = false,
        val rarezas: Set<CardRarity> = emptySet(),
        val tipos: Set<CardType.CoreType> = emptySet(),
        /** 0..6, y 7 significa "7 o mas". */
        val costes: Set<Int> = emptySet(),
        val edicion: String? = null,
        val formato: String? = null,
        /** Uno de [Arranque.artistas]. */
        val artista: String? = null,
        val orden: CardLibrary.Sort = CardLibrary.Sort.NAME,
        val propiedad: CardLibrary.Ownership = CardLibrary.Ownership.ALL,
        val quest: String? = null,
        /**
         * LAS FICHAS en vez de las cartas (decision 491; Discord, 24-10-2026).
         * Solo vale [texto]: lo demas es de cartas.  `forge.neo.card.TokenLibrary`.
         */
        val fichas: Boolean = false,
    ) {
        val filtrosFinos: Boolean
            get() = colores != 0 || rarezas.isNotEmpty() || tipos.isNotEmpty() || costes.isNotEmpty()
    }

    // Solo los toca el hilo del motor.
    private var resultados: List<PaperCard> = emptyList()
    /** Las fichas de la ultima busqueda, si era de fichas (entonces [resultados] va vacio). */
    private var fichas: List<forge.item.PaperToken> = emptyList()
    private var busqueda = 0
    private var coleccionDe: String? = null
    private var coleccion: Set<String>? = null
    /** La expansion de la ultima busqueda: con una elegida, solo vale un arte suyo. */
    private var edicionActual: String? = null
    private var artistaActual: String? = null
    private var textoActual: String = ""

    /**
     * EL ARTE ELEGIDO para cada carta (nombre en minusculas), con "Ver sus
     * artes" (decision 162).  Para toda la sesion, como en el PC
     * (`CardLibraryScreen.chosenArt`): no toca ningun mazo ni el arte
     * preferido de Forge, aqui solo se mira.  Solo lo toca el hilo del motor.
     */
    private val artes = HashMap<String, PaperCard>()
    /** La carta cuyos artes estan abiertos, y esos artes. */
    private var abiertaDe: PaperCard? = null
    private var artesAbiertos: List<PaperCard> = emptyList()

    fun preparar(onListo: (Arranque) -> Unit) {
        NeoThreads.onEngine {
            // Lo caro: recorrer las ~95.000 impresiones una vez.  Se queda
            // hecho para toda la sesion (CardLibrary es un singleton).
            val lib = CardLibrary.get()
            val fecha = SimpleDateFormat("yyyy-MM", Locale.ROOT)
            val ediciones = lib.editions().map { ed ->
                Edicion(ed.code, ed.name, ed.date?.let { fecha.format(it) }.orEmpty(), lib.countIn(ed.code))
            }
            val formatos = runCatching {
                (FModel.getFormats().sanctionedList + FModel.getFormats().casualList).map { it.name }
            }.getOrDefault(emptyList())
            val quests = runCatching { NeoQuest.saves() }.getOrDefault(emptyList())
            val actual = runCatching { if (NeoQuest.isActive()) NeoQuest.name() else null }.getOrNull()
            val arranque = Arranque(
                total = lib.size(),
                ediciones = ediciones,
                ultima = lib.latestRelease()?.code,
                formatos = formatos,
                quests = quests,
                questActual = actual?.takeIf { it in quests } ?: quests.firstOrNull(),
                artistas = lib.artists(),
            )
            NeoThreads.runLater { onListo(arranque) }
        }
    }

    /**
     * Busca y devuelve el total y la primera pagina.
     *
     * @param onListo (numero de busqueda, total, primeras)
     */
    fun buscar(c: Consulta, porPagina: Int, onListo: (Int, Int, List<CardBrief>) -> Unit) {
        NeoThreads.onEngine {
            if (c.fichas) {
                fichas = forge.neo.card.TokenLibrary.find(c.texto)
                resultados = emptyList()
                val n = ++busqueda
                val primeras = retratos(0, porPagina)
                val total = fichas.size
                NeoThreads.runLater { onListo(n, total, primeras) }
                return@onEngine
            }
            fichas = emptyList()
            val lib = CardLibrary.get()
            val q = CardLibrary.Query()
            q.text = c.texto
            q.rulesText = c.enReglas
            q.extra = if (c.filtrosFinos) fino(c) else null
            q.setCode = c.edicion
            edicionActual = c.edicion
            q.artist = c.artista
            artistaActual = c.artista
            textoActual = c.texto
            q.format = c.formato?.let { runCatching { FModel.getFormats().getFormat(it) }.getOrNull() }
            q.sort = c.orden
            q.ownership = c.propiedad
            if (c.propiedad != CardLibrary.Ownership.ALL) q.owned = coleccionDe(c.quest)
            resultados = lib.find(q)
            val n = ++busqueda
            val primeras = retratos(0, porPagina)
            val total = resultados.size
            NeoThreads.runLater { onListo(n, total, primeras) }
        }
    }

    /** Mas retratos de la busqueda [n], desde [desde].  Si ya hay otra, no contesta. */
    fun pagina(n: Int, desde: Int, cuantas: Int, onListo: (Int, List<CardBrief>) -> Unit) {
        NeoThreads.onEngine {
            if (n != busqueda) return@onEngine
            val tramo = retratos(desde, cuantas)
            NeoThreads.runLater { onListo(desde, tramo) }
        }
    }

    private fun retratos(desde: Int, cuantas: Int): List<CardBrief> {
        if (fichas.isNotEmpty()) {
            val hasta = minOf(fichas.size, desde + cuantas)
            if (desde >= hasta) return emptyList()
            return fichas.subList(desde, hasta).map { DeckLoader.retratarFicha(it) }
        }
        val hasta = minOf(resultados.size, desde + cuantas)
        if (desde >= hasta) return emptyList()
        return resultados.subList(desde, hasta).map { DeckLoader.retratarCarta(visible(it)) }
    }

    private fun clave(c: PaperCard) = c.name.lowercase(Locale.ROOT)

    /** La impresion que se ensenya: la elegida, si hay y cabe en el filtro. */
    private fun visible(c: PaperCard): PaperCard {
        val arte = artes[clave(c)] ?: return c
        return if (CardLibrary.artFits(arte, edicionActual, artistaActual, textoActual)) arte else c
    }

    /**
     * LOS ARTES de la carta [indice] de la ultima busqueda, con el que se ve
     * ahora el PRIMERO (con 134 Sol Ring, el actual se perdia al fondo).  El
     * orden es el del jar: de la expansion mas nueva a la mas vieja
     * (`CardLibrary.printingsOf`).
     *
     * @param onListo (nombre, artes, si tiene un arte elegido)
     */
    fun artesDe(indice: Int, onListo: (String, List<DeckEditorBridge.Impresion>, Boolean) -> Unit) {
        NeoThreads.onEngine {
            val carta = resultados.getOrNull(indice)
            if (carta == null) {
                NeoThreads.runLater { onListo("", emptyList(), false) }
                return@onEngine
            }
            val actual = visible(carta)
            val todas = CardLibrary.get().printingsOf(carta).sortedByDescending { it == actual }
            abiertaDe = carta
            artesAbiertos = todas
            val filas = todas.mapIndexed { i, c ->
                DeckEditorBridge.Impresion(i, DeckLoader.retratarCarta(c), DeckEditorBridge.rotuloDe(c), c == actual,
                    fullArt = runCatching { forge.neo.deck.FullArt.`is`(c) }.getOrDefault(false))
            }
            val elegido = artes.containsKey(clave(carta))
            val nombre = forge.neo.card.CardText.nameOf(carta)
            NeoThreads.runLater { onListo(nombre, filas, elegido) }
        }
    }

    /**
     * Deja puesto el arte [id] de los abiertos (o quita el elegido si es -1) y
     * devuelve el retrato nuevo de la carta [indice], para cambiarlo en la
     * rejilla sin volver a buscar.
     */
    fun elegirArte(indice: Int, id: Int, onListo: (CardBrief?) -> Unit) {
        NeoThreads.onEngine {
            val de = abiertaDe
            val carta = resultados.getOrNull(indice)
            if (de == null || carta == null || clave(de) != clave(carta)) {
                NeoThreads.runLater { onListo(null) }
                return@onEngine
            }
            val arte = artesAbiertos.getOrNull(id)
            if (id < 0 || arte == null) artes.remove(clave(carta)) else artes[clave(carta)] = arte
            val retrato = DeckLoader.retratarCarta(visible(carta))
            NeoThreads.runLater { onListo(retrato) }
        }
    }

    /**
     * Color, rareza, tipo y coste: el mismo predicado que el catalogo del
     * editor (`DeckEditorBridge.buscarCartas`), con una diferencia pedida por
     * el PC: aqui el color se puede preguntar de las dos maneras, porque "que
     * cartas rojas hay" y "que cabe en un mazo de Kaalia" son preguntas
     * distintas.
     */
    private fun fino(c: Consulta) = Predicate<PaperCard> { carta ->
        val reglas = carta.rules
        if (c.rarezas.isNotEmpty() && carta.rarity !in c.rarezas) return@Predicate false
        if (c.tipos.isNotEmpty() && c.tipos.none { it in reglas.type.coreTypes }) return@Predicate false
        if (c.costes.isNotEmpty() && minOf(reglas.manaCost.cmc, 7) !in c.costes) return@Predicate false
        if (c.colores != 0) {
            val suyos = (if (c.porIdentidad) reglas.colorIdentity else reglas.color).color.toInt()
            if (suyos and c.colores == 0) return@Predicate false
        }
        true
    }

    /**
     * Los nombres que tienes en esa Quest.  La que esta en curso ya esta en
     * memoria; otra se lee SIN cargarla (`NeoQuest.peek`), asi que mirar no
     * cambia cual es la partida en curso.  Se guarda para no releer el fichero
     * en cada letra que se escribe en el buscador.
     */
    private fun coleccionDe(quest: String?): Set<String> {
        if (quest == null) return emptySet()
        if (quest == coleccionDe) coleccion?.let { return it }
        val nombres = runCatching {
            if (NeoQuest.isActive() && quest == NeoQuest.name()) {
                CardLibrary.namesOf(NeoQuest.collection())
            } else {
                val data = NeoQuest.peek(quest)
                CardLibrary.namesOf(data?.assets?.cardPool)
            }
        }.getOrDefault(emptySet())
        coleccionDe = quest
        coleccion = nombres
        return nombres
    }

    /** El nombre de la lista para lo que pone en una carta ("A & B": el primero), o null. */
    fun artistaDeLaLista(credito: String, onListo: (String?) -> Unit) {
        NeoThreads.onEngine {
            val nombre = CardLibrary.creditIn(CardLibrary.get(), credito)
            NeoThreads.runLater { onListo(nombre) }
        }
    }

    /** Al salir: 33.000 referencias no tienen por que quedarse vivas. */
    fun cerrar() {
        NeoThreads.onEngine {
            resultados = emptyList()
            fichas = emptyList()
            abiertaDe = null
            artesAbiertos = emptyList()
            busqueda++
            coleccionDe = null
            coleccion = null
        }
    }
}
