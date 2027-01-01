package forge.neo.android.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import forge.neo.android.ui.tr
import forge.card.CardRarity
import forge.card.CardType
import forge.deck.Deck
import forge.deck.DeckUrlLoader
import forge.item.PaperCard
import forge.neo.android.ui.CardBrief
import forge.neo.deck.DeckEditor
import forge.neo.match.NeoFormat
import forge.neo.quest.NeoQuestWorlds
import java.io.IOException
import java.util.function.Predicate

/**
 * EL EDITOR DE MAZOS, VISTO DESDE COMPOSE.
 *
 * Toda la logica de construccion - legalidad, identidad de color del
 * comandante, copias, curva de mana - vive en [forge.neo.deck.DeckEditor], que
 * ya es headless y no conoce ni Compose ni Android (ver su comentario: "la
 * pantalla es reemplazable, esto no").  Aqui no se reescribe ni una regla:
 * solo se anyade la misma pieza que en TableModels (DECISIONES 12).
 *
 * Un `DeckEditor` es un objeto que se MUTA - anyadir, quitar, cambiar de
 * comandante - y eso, igual que un `*View` del motor, no es seguro leerlo
 * directamente desde Compose mientras cambia.  Asi que cada operacion se hace
 * en el hilo del motor y publica un [Retrato] inmutable de vuelta.
 *
 * La identidad de una fila es su INDICE en la ultima lista publicada, no la
 * carta (decision 15/19: dos Sol Ring en el mismo mazo son dos filas
 * distintas).  Como aqui la sesion vive mientras se edita - no es un dialogo
 * de una sola pregunta - el indice se guarda en un cache que solo toca el
 * hilo del motor, por construccion (es un `Executor` de un solo hilo: no hace
 * falta ni un lock).
 */
object DeckEditorBridge {

    /** Una carta de una lista, con lo que hace falta para pintarla y decidir. */
    data class Fila(
        val id: Int,
        val carta: CardBrief,
        val cantidad: Int,
        val cabenMas: Boolean,
        /** Marcada con la estrella.  Ver [alternarFavorita]. */
        val favorita: Boolean = false,
        /**
         * Cuantas TIENES, o -1 si no se cuentan (todo Magic, o una basica de
         * la Aventura, que salen gratis).  Solo en el catalogo de una
         * coleccion: sin el numero, ordenar por cantidad pareceria ordenar mal.
         */
        val tienes: Int = -1,
        /** Lo que te dan por ella, o -1 si no se ensenya (solo ordenando por precio). */
        val precio: Int = -1,
        /** Es la foil (decision 246): decide si la ampliacion dice "Marcar como foil" o "Quitar el foil". */
        val foil: Boolean = false,
        /** Es la portada elegida del mazo (decision 466, `DeckCover`): sin comandante. */
        val portada: Boolean = false,
        /**
         * La cabecera del grupo en que cae, con cuantas hay ("Criaturas (74)"),
         * o "" sin grupos.  Ver [Grupo].
         */
        val grupo: String = "",
        /**
         * LA LISTA DE DESEOS DE LA QUEST (decision 369): cuantas copias de esta
         * carta lleva el mazo que NO tienes (`DeckEditor.missingOf`).  0 fuera
         * de la Quest.
         */
        val falta: Int = 0,
        /** En el catalogo con "Todas las cartas": una que no tienes.  Se pinta en gris. */
        val sinTener: Boolean = false,
        /** Game Changer, solo donde hay brackets (`DeckEditor.isGameChanger`, decision 895). */
        val gameChanger: Boolean = false,
        /** No vale en el mazo: prohibida, de otro color o copias de mas.  En rojo (decision 895). */
        val ilegal: Boolean = false,
    )

    /**
     * LOS GRUPOS DEL CATALOGO (decision 327; Discord, 12-10-2026: el "Groups"
     * del editor de Forge).  Los de `DeckEditor.Group`, los mismos que el
     * escritorio: el catalogo se parte en grupos y cada uno se ordena con el
     * [Orden] elegido - por tipo y, dentro, por coste.
     */
    enum class Grupo(val group: DeckEditor.Group) {
        NINGUNO(DeckEditor.Group.NONE),
        TIPO(DeckEditor.Group.TYPE),
        COLOR(DeckEditor.Group.COLOR),
        COSTE(DeckEditor.Group.COST),
        RAREZA(DeckEditor.Group.RARITY),
    }

    /**
     * COMO SE ORDENA EL CATALOGO (Discord, 03-10-2026: *"not having any way to
     * choose the sorting of card, either by quantities, mana cost, cardprice,
     * alphabetical, or by the time it's collected"*).
     *
     * Los criterios son los de `DeckEditor.Sort` del escritorio, que ordena
     * DENTRO de `find` - antes de cortar en las primeras 60, que es lo que
     * hace que "lo ultimo" o "lo mas caro" salgan arriba de verdad.  Tambien
     * la cantidad (`Sort.COUNT`): empezo ordenandose aqui, y al llevarlo al PC
     * paso al escritorio, que es donde vive lo compartido (regla 2.2).
     */
    enum class Orden(val sort: DeckEditor.Sort) {
        NOMBRE(DeckEditor.Sort.NAME),
        /** Lo que mas llevan los mazos con tu comandante (decision 946). */
        MAS_JUGADAS(DeckEditor.Sort.PLAYED),
        LO_ULTIMO(DeckEditor.Sort.NEWEST),
        CANTIDAD(DeckEditor.Sort.COUNT),
        PRECIO(DeckEditor.Sort.PRICE),
        COSTE(DeckEditor.Sort.COST),
        COLOR(DeckEditor.Sort.COLOR),
        TIPO(DeckEditor.Sort.TYPE),
        RAREZA(DeckEditor.Sort.RARITY),
        EDICION(DeckEditor.Sort.SET),
        FUERZA(DeckEditor.Sort.POWER),
        RESISTENCIA(DeckEditor.Sort.TOUGHNESS),
    }

    data class Retrato(
        val nombreMazo: String,
        val comandantes: List<Fila>,
        val usaComandante: Boolean,
        /**
         * Si el formato tiene DOS huecos en la zona de mando: el comandante y
         * un **hechizo insignia**.  Solo Oathbreaker.
         *
         * Sin esto el mazo no se podia acabar **en ningun caso**: la pestanya
         * "Comandante" solo ofrece lo que `isLegalCommander` acepta, que ahi
         * son planeswalkers, y el hechizo entra por la otra puerta del motor
         * (`canBeSignatureSpell`).  El mazo se quedaba para siempre en *"is
         * missing a signature spell"*.  Reportado en el escritorio el
         * 21-09-2026.
         */
        val usaHechizoInsignia: Boolean,
        val grupos: List<Pair<String, List<Fila>>>,
        val cartasPrincipal: Int,
        val tierras: Int,
        val problema: String?,
        val jugable: Boolean,
        val puedeGuardar: Boolean,
        val bloqueado: String?,
        val esNuevo: Boolean,
        val sinGuardar: Boolean,
        /** 8 casillas: 0,1,2,...,6 y "7 o mas". Sin tierras (no se lanzan). */
        val curvaDeMana: List<Int>,
        /** Simbolos de coste por color, en orden WUBRG. */
        val pipsDeColor: List<Int>,
        /** Cuantas tierras dan cada color, W U B R G (decision 848). */
        val coloresDeTierras: List<Int> = emptyList(),
        val costeMedio: Double,
        /**
         * Si se ofrece "Montar solo": solo en limitado, donde el evento llega
         * con el principal VACIO a proposito y el pool entero en la banda
         * (NeoSealed / NeoDraft del escritorio).  Sin el boton habia que meter
         * las 40 cartas a mano - reportado en itch.io el 28-09-2026.
         */
        val puedeMontarSolo: Boolean,
        /** Decision 677: "Completar" (rellenar lo que falta sin quitar nada, `DeckEditor.completeDeck`). */
        val puedeCompletar: Boolean = false,
        /** Si TODO el mazo es foil: decide si el menu dice "Todas foil" o "Quitar el foil a todas". */
        val todoFoil: Boolean = false,
        /** Si se ofrece cambiar todo el arte: solo donde los artes son libres (decision 874). */
        val arteDeGolpe: Boolean = false,
        /**
         * Si el pool es lo draftado (limitado, decision 671): "Rellenar
         * automatico" tira de TODAS las cartas y ahi no vale.
         */
        val esLimitado: Boolean = false,
        /** Reglas de la casa (decision 470, `forge.neo.deck.HouseRules`): si se ofrecen aqui y si estan puestas. */
        val permiteReglasCasa: Boolean = false,
        val reglasCasa: Boolean = false,
        /** El enlace del que se importo (decision 589, `DeckSource`), o null: el boton de actualizar. */
        val enlace: String? = null,
        /**
         * EL BANQUILLO, sin el companero (decision 248): un mazo importado de
         * Moxfield lo trae con el "maybeboard" y no se podia ver.  Vacio en limitado.
         */
        val banquillo: List<Fila> = emptyList(),
        /** Cuantas sobran en el banquillo por el limite del formato (Commander: 10); 0 si cabe. */
        val banquilloSobra: Int = 0,
        /** Si el mazo admite banquillo (no en limitado ni en la Aventura): ofrece "Al banquillo". */
        val tieneBanquillo: Boolean = false,
        /**
         * Los ordenes que tienen sentido aqui: cantidad solo en una coleccion,
         * precio solo donde se vende (la Aventura) y "lo ultimo" solo donde se
         * lleva la cuenta.  Lo deciden `DeckEditor.isLimited`, `hasPrices` y
         * `tracksAcquisition`, como el selector del escritorio.
         */
        val ordenes: List<Orden> = listOf(Orden.NOMBRE),
        /**
         * EL ORDEN DEL MAZO, dentro de cada tipo (decision 218; itch.io: *"No
         * sort in deck, Why ?"*).  Los que valen ahi (`DeckEditor.deckSorts`:
         * sin tipo, que ya son los grupos), el puesto y si va al reves.
         */
        val ordenesDelMazo: List<Orden> = listOf(Orden.COSTE),
        val ordenMazo: Orden = Orden.COSTE,
        val mazoInvertido: Boolean = false,
        /**
         * El mundo de la Quest para el filtro "Solo de Urza" (itch.io,
         * 10-10-2026), ya con su nombre para ensenyar; null si no se ofrece
         * (`NeoQuestWorlds.deckFilterWorld`, el mismo que el escritorio).
         */
        val mundo: String? = null,
        /**
         * "MIS CARTAS / TODAS LAS CARTAS" (decision 369; Discord, 15-10-2026):
         * si se ofrece (solo la Quest) y si esta puesto.  Con todas, se meten
         * cartas que no tienes; el mazo se guarda pero no se juega hasta
         * tenerlas.  La logica es la del jar (`DeckEditor.setShowAllCards`).
         */
        val puedeVerTodas: Boolean = false,
        val verTodas: Boolean = false,
        /** Cuantas copias del mazo no tienes (`DeckEditor.missingTotal`). */
        val faltan: Int = 0,
    )

    /** Los filtros finos del catalogo, calcados de los del escritorio (DeckBuilderScreen). */
    data class FiltrosCatalogo(
        /** Mascara de [Mana]: 0 = cualquier color. */
        val colores: Int = 0,
        /**
         * Incoloras y multicolor, como el escritorio (Discord, 09-10-2026: *"can
         * we get colorless and gold filter?"*).  Suman con los colores: verde, o
         * incolora, o de dos colores o mas.
         */
        val incoloras: Boolean = false,
        val multicolor: Boolean = false,
        val rarezas: Set<CardRarity> = emptySet(),
        val tipos: Set<CardType.CoreType> = emptySet(),
        /** 0..6, y 7 significa "7 o mas". Vacio = cualquier coste. */
        val costes: Set<Int> = emptySet(),
        val soloLoQueCabe: Boolean = true,
        /**
         * Tambien en el texto de reglas: ENCENDIDO de fabrica (decision 386,
         * como el escritorio): "defender" no salia en ningun sitio.  Apagado,
         * solo nombre y tipo.
         */
        val buscarEnReglas: Boolean = true,
        /** Solo las marcadas con la estrella (ver [alternarFavorita]). */
        val soloFavoritas: Boolean = false,
        /**
         * Sin las que ya estan TODAS en el mazo (Discord, 03-10-2026: *"having
         * it still in the list is really cluttering the list"*).  Apagado de
         * fabrica: lo que ya no cabe se atenua y sigue a la vista, porque es
         * parte de la coleccion; quien prefiere no verlo lo enciende y se
         * queda encendido.  Ver [buscarCartas].
         */
        val ocultarPuestas: Boolean = false,
        /**
         * UN FORMATO O UNA EXPANSION (decision 343, Discord: *"a filter on the
         * catalogue for Formats and sets (one filter, same as Forge)"*).  Uno
         * de los dos o ninguno: el nombre del formato de Forge ("Standard",
         * "Modern"...) o el codigo de la expansion.  Ver [opcionesDeConjunto].
         */
        val formato: String? = null,
        val edicion: String? = null,
        /** Solo las que valen en el mundo de la Quest en que estas (ver [Retrato.mundo]). */
        val soloDelMundo: Boolean = false,
    )

    private var editor: DeckEditor? = null

    /**
     * Con que `GameType` se reconocen las secciones al pegar un mazo DENTRO del
     * editor (ver `importarEnEditor`).
     *
     * Hace falta guardarlo aparte porque `DeckEditor.getFormat()` devuelve el
     * `DeckContext` generico, y de ahi salen las reglas de construccion pero no
     * el `GameType` - que es lo que `DeckImportController` necesita para saber
     * que seccion es cada linea.
     *
     * Y ya no es un `NeoFormat`: desde la AVENTURA el contexto es
     * `QuestDeckContext` (catalogo = tu coleccion, cajon = los mazos de la
     * aventura), que no es ningun formato del menu.
     */
    private var tipoDePartida: forge.game.GameType = forge.game.GameType.Commander

    // Los tres caches de identidad-por-indice.  Solo los toca el hilo del
    // motor: buscar() y publicar() corren ahi, y anyadir/quitar tambien.
    private var catalogoActual: List<PaperCard> = emptyList()

    // ---------------------------------------------------------------------
    //  AUTOVENDER (decision 223): el de la Aventura, como en el escritorio
    // ---------------------------------------------------------------------
    //
    // Discord, 04-10-2026: *"Is it possible to mark a card as autosell in the
    // neoforge deck editor in Adventure mode? If so: how, on android?"*.  En el
    // escritorio ya estaba (menu de clic derecho y "Autovender lo filtrado");
    // aqui no.  La logica es la MISMA, del jar: `AdventureDeckContext` dice que
    // acciones tiene cada carta (`DeckEditor.contextActions`) y que haria
    // vender todo lo filtrado (`DeckEditor.bulkAutoSell`).  Aqui solo se pinta.

    /** Si este editor vende (la Aventura).  Estado de Compose: lo lee la pantalla. */
    var autoventa by mutableStateOf(false)
        private set

    /**
     * LAS BASICAS DE LA AVENTURA (decision 262): de que ediciones salen las
     * cinco que se ofrecen aunque no las tengas - las de tus Landscape
     * Sketchbook y la de fabrica - y cual va.  Vacia fuera de la Aventura.  La
     * logica es la del jar (`DeckEditor.basicLandEditions`); aqui solo se elige.
     */
    data class EdicionDeBasicas(val codigo: String, val nombre: String, val elegida: Boolean)

    var edicionesDeBasicas by mutableStateOf<List<EdicionDeBasicas>>(emptyList())
        private set

    /** Solo desde el hilo del motor. */
    private fun leerEdicionesDeBasicas(ed: DeckEditor) {
        val todas = runCatching { ed.basicLandEditions() }.getOrDefault(emptyList())
        val actual = runCatching { ed.basicLandSet() }.getOrNull()
        val lista = todas.map { EdicionDeBasicas(it.code, it.name, it == actual) }
        NeoThreads.runLater { edicionesDeBasicas = lista }
    }

    /** Cambia la edicion de las basicas ofrecidas; luego hay que volver a buscar. */
    fun elegirEdicionDeBasicas(codigo: String, onListo: () -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            ed.basicLandEditions().firstOrNull { it.code == codigo }?.let { ed.setBasicLandSet(it) }
            leerEdicionesDeBasicas(ed)
            NeoThreads.runLater { onListo() }
        }
    }

    /** Una accion de una carta del catalogo, ya con su texto traducido (del jar). */
    class AccionDeCatalogo(val texto: String, val nota: String?, val habilitada: Boolean, internal val hacer: Runnable)

    /** Lo que haria "autovender lo filtrado": cuantas cartas, copias y oro. */
    class PlanAutoventa(val cartas: Int, val copias: Int, val oro: Int, internal val hacer: Runnable)

    /** La ultima busqueda, entera, para "autovender lo filtrado" (no solo la pagina). */
    private class Busqueda(val query: String, val soloCabe: Boolean, val fino: Predicate<PaperCard>, val reglas: Boolean)
    private var ultimaBusqueda: Busqueda? = null

    /** Las acciones de autovender de la carta [id] del catalogo, y su nombre. */
    fun accionesDeCatalogo(id: Int, onListo: (String, List<AccionDeCatalogo>) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val carta = catalogoActual.getOrNull(id) ?: return@onEngine
            val acciones = runCatching { ed.contextActions(carta) }.getOrDefault(emptyList()).map {
                AccionDeCatalogo(it.label(), it.note(), it.enabled(), it.run())
            }
            val nombre = DeckLoader.retratarCarta(carta).nombre
            NeoThreads.runLater { onListo(nombre, acciones) }
        }
    }

    /**
     * EL AUTOVENDER DE UNA CARTA, COMO INTERRUPTOR (decision 367): cuantas hay
     * marcadas y cuantas mas se pueden marcar.  Null si esa no se vende.  Del
     * jar (`DeckEditor.autoSellToggle`), la misma cuenta que las acciones.
     */
    class EstadoAutoventa(val marcadas: Int, val sobran: Int, internal val marcar: Runnable, internal val desmarcar: Runnable)

    fun estadoAutoventa(id: Int, onListo: (EstadoAutoventa?) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val carta = catalogoActual.getOrNull(id)
            val t = if (carta == null) null else runCatching { ed.autoSellToggle(carta) }.getOrNull()
            val e = t?.let { EstadoAutoventa(it.marked(), it.spare(), it.markAll(), it.unmarkAll()) }
            NeoThreads.runLater { onListo(e) }
        }
    }

    /** Encendido: las desmarca todas.  Apagado: marca todas las que sobran. */
    fun alternarAutoventa(e: EstadoAutoventa, onListo: () -> Unit) {
        NeoThreads.onEngine {
            runCatching { if (e.marcadas > 0) e.desmarcar.run() else e.marcar.run() }
                .onFailure { android.util.Log.w("NeoEditor", "autovender: " + it) }
            NeoThreads.runLater(onListo)
        }
    }

    /** Hace una de esas acciones (en el hilo del motor: espera al de libGDX). */
    fun hacerAccion(accion: AccionDeCatalogo, onListo: () -> Unit) {
        NeoThreads.onEngine {
            runCatching { accion.hacer.run() }
                .onFailure { android.util.Log.w("NeoEditor", "accion de catalogo: " + it) }
            NeoThreads.runLater(onListo)
        }
    }

    /** Lo que haria vender TODO lo que deja ver el filtro, o null si aqui no se vende. */
    fun planAutoventa(onListo: (PlanAutoventa?) -> Unit) {
        val ed = editor ?: return
        val b = ultimaBusqueda
        NeoThreads.onEngine {
            val plan = if (b == null) null else runCatching {
                val todas = ed.find(b.query, b.soloCabe, b.fino, Int.MAX_VALUE, b.reglas).cards
                ed.bulkAutoSell(todas)
            }.getOrNull()
            NeoThreads.runLater {
                onListo(plan?.let { PlanAutoventa(it.cards(), it.copies(), it.value(), it.run()) })
            }
        }
    }

    fun ejecutarAutoventa(plan: PlanAutoventa, onListo: () -> Unit) {
        NeoThreads.onEngine {
            runCatching { plan.hacer.run() }
                .onFailure { android.util.Log.w("NeoEditor", "autovender lo filtrado: " + it) }
            NeoThreads.runLater(onListo)
        }
    }
    private var comandantesCandidatos: List<PaperCard> = emptyList()
    private var hechizosCandidatos: List<PaperCard> = emptyList()
    @Volatile
    private var filasDelMazo: List<PaperCard> = emptyList()
    private var filasDelBanquillo: List<PaperCard> = emptyList()

    /**
     * La carta de una fila del mazo, para el filtro de la pantalla
     * (`forge.neo.deck.DeckFilter`, decision 218).  Se lee desde la interfaz:
     * la lista se cambia entera de golpe, nunca se toca por dentro.
     */
    fun cartaDelMazo(id: Int): PaperCard? = filasDelMazo.getOrNull(id)

    /** Donde se recuerda el orden del mazo (decision 218). */
    private const val ORDEN_MAZO = "deckEditorDeckSort"
    private const val ORDEN_MAZO_INVERTIDO = "deckEditorDeckSortReversed"

    /** Ordenar el mazo de otra forma; se recuerda para el proximo que se abra. */
    fun ordenarMazo(orden: Orden, invertido: Boolean, onListo: (Retrato) -> Unit) {
        forge.neo.android.ui.Ajustes.escribir(ORDEN_MAZO, orden.name)
        forge.neo.android.ui.Ajustes.escribirBool(ORDEN_MAZO_INVERTIDO, invertido)
        NeoThreads.onEngine { responder(onListo) }
    }
    private var comandantesDelMazo: List<PaperCard> = emptyList()

    /**
     * La coleccion en la que se guarda lo que se esta editando, o null para
     * "Mis mazos".  Sin esto, editar un mazo de una coleccion lo DUPLICABA en
     * "Mis mazos" (el mismo fallo que tuvo el escritorio; ver su
     * `CollectionContext`).
     */
    private var coleccion: String? = null

    /** Donde guarda el editor: el formato, o su coleccion. */
    private fun contextoDe(formato: NeoFormat, col: String?): forge.neo.deck.DeckContext =
        if (col == null) formato else forge.neo.deck.CollectionContext(formato, col)

    /** Con que clave sale en la lista el mazo recien guardado con este nombre. */
    fun claveGuardada(nombre: String): String {
        val col = coleccion
        return if (col != null) DeckLoader.claveEnColeccion(col, nombre)
            else DeckLoader.Origen.MIO.name + "/" + nombre
    }

    fun abrirNuevo(formato: NeoFormat, nombreBase: String, onListo: (Retrato) -> Unit) {
        abrirNuevo(formato, nombreBase, null, onListo)
    }

    /** Un mazo nuevo, guardado en [col] (la pestanya abierta) o en "Mis mazos". */
    fun abrirNuevo(formato: NeoFormat, nombreBase: String, col: String?, onListo: (Retrato) -> Unit) {
        NeoThreads.onEngine {
            tipoDePartida = formato.gameType
            coleccion = col
            val contexto = contextoDe(formato, col)
            editor = DeckEditor.createNew(contexto, nombreLibreEn(nombreBase, contexto))
            marcarCopiable()
            responder(onListo)
        }
    }

    fun abrirExistente(formato: NeoFormat, clave: String, onListo: (Retrato) -> Unit) {
        NeoThreads.onEngine {
            val deck = DeckLoader.deckDe(clave) ?: return@onEngine
            tipoDePartida = formato.gameType
            coleccion = DeckLoader.coleccionDeClave(clave)
            editor = DeckEditor.copyOf(contextoDe(formato, coleccion), deck)
            marcarCopiable()
            responder(onListo)
        }
    }

    private fun nombreLibreEn(base: String, contexto: forge.neo.deck.DeckContext): String {
        val storage = contexto.storage()
        if (!storage.contains(base)) return base
        var n = 2
        while (storage.contains(base + " (" + n + ")")) n++
        return base + " (" + n + ")"
    }

    /**
     * EL MISMO EDITOR, con otro catalogo y otro cajon.
     *
     * Es lo que hace que el constructor de la AVENTURA cueste una clase y no
     * una pantalla entera: el buscador, la curva de mana, las columnas por
     * tipo, la legalidad y el "rellenar automatico" son exactamente el mismo
     * codigo.  Lo unico que cambia lo dice el `DeckContext`
     * (`QuestDeckContext`): el catalogo es **tu coleccion** y no las 33.000
     * cartas de Magic, el techo de copias es **lo que tienes**, y se guarda en
     * los mazos de la aventura.
     *
     * ⚠️ Se llama YA DENTRO del hilo del motor cuando el contexto viene de
     * ahi - construir un `QuestDeckContext` recorre la coleccion entera - asi
     * que el contexto entra hecho en vez de construirse aqui.
     *
     * @param deck null para empezar uno de cero; si no, se edita una COPIA -
     *   asi salir sin guardar es de verdad no tocar nada
     */
    fun abrirConContexto(
        contexto: forge.neo.deck.DeckContext,
        gameType: forge.game.GameType,
        deck: forge.deck.Deck?,
        nombreNuevo: String,
        onListo: (Retrato) -> Unit,
    ) {
        NeoThreads.onEngine {
            tipoDePartida = gameType
            coleccion = null
            editor = if (deck == null) {
                DeckEditor.createNew(contexto, nombreNuevo)
            } else {
                DeckEditor.copyOf(contexto, deck)
            }
            editor?.let { leerEdicionesDeBasicas(it) }
            marcarCopiable()
            responder(onListo)
        }
    }

    /** Se llama al salir del editor, se haya guardado o no. */
    fun cerrar() {
        editor = null
        catalogoActual = emptyList()
        ultimaBusqueda = null
        autoventa = false
        edicionesDeBasicas = emptyList()
        copiable = false
        conNotas = false
        comandantesCandidatos = emptyList()
        hechizosCandidatos = emptyList()
        filasDelMazo = emptyList()
        comandantesDelMazo = emptyList()
        cambiandoArteDe = null
        impresiones = emptyList()
    }

    /**
     * @param limite cuantas ensenyar; lo controla la pantalla, que lo va
     *   subiendo con "cargar mas" en vez de repetir la busqueda ella misma.
     */
    fun buscarCartas(
        query: String,
        filtros: FiltrosCatalogo,
        orden: Orden,
        /** El orden al reves (decision 218): se invierte el criterio, no la lista. */
        invertido: Boolean,
        limite: Int,
        onListo: (filas: List<Fila>, total: Int) -> Unit,
    ) = buscarCartas(query, filtros, orden, invertido, Grupo.NINGUNO, limite, onListo)

    fun buscarCartas(
        query: String,
        filtros: FiltrosCatalogo,
        orden: Orden,
        invertido: Boolean,
        /** Los grupos del catalogo (decision 327). */
        grupo: Grupo,
        limite: Int,
        onListo: (filas: List<Fila>, total: Int) -> Unit,
    ) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            // Las que ya estan todas en el mazo: `DeckEditor.usedUpNames`, que
            // las mira UNA vez por busqueda sobre el mazo y no carta a carta
            // del catalogo (ver alli por que).
            val puestas: Set<String> = if (filtros.ocultarPuestas) ed.usedUpNames() else emptySet()
            val fino = filtroFino(ed, filtros, puestas)
            // `find` ordena ANTES de cortar en las primeras [limite], que es lo
            // que hace que lo ultimo, lo mas caro o de lo que mas tienes salgan
            // arriba de verdad.
            ed.sort = orden.sort
            ed.setSortReversed(invertido)
            ed.group = grupo.group
            // Con grupos se piden TODAS para contar cuantas hay en cada uno (la
            // cabecera lo dice), y luego se corta igual.  El orden ya se hace
            // sobre todas antes de cortar: traerlas no cuesta casi nada.
            val agrupado = grupo != Grupo.NINGUNO
            val resultado = ed.find(query, filtros.soloLoQueCabe, fino,
                if (agrupado) Int.MAX_VALUE else limite, filtros.buscarEnReglas)
            val porGrupo = HashMap<String, Int>()
            if (agrupado) {
                // Las copias que tienes, no las cartas distintas (decision 370):
                // `DeckEditor.catalogueCopies`, la misma cuenta que el escritorio.
                for (c in resultado.cards) {
                    val g = ed.catalogueGroupOf(c) ?: continue
                    porGrupo[g] = (porGrupo[g] ?: 0) + ed.catalogueCopies(c)
                }
            }
            val cartas = if (resultado.cards.size > limite) resultado.cards.subList(0, limite).toList()
                else resultado.cards
            catalogoActual = cartas
            ultimaBusqueda = Busqueda(query, filtros.soloLoQueCabe, fino, filtros.buscarEnReglas)
            // Si este editor vende: solo la Aventura contesta algo que no sea null.
            val vende = runCatching { ed.bulkAutoSell(emptyList()) != null }.getOrDefault(false)
            if (vende != autoventa) NeoThreads.runLater { autoventa = vende }
            val coleccion = ed.isLimited
            val todas = ed.showsAllCards()
            val conPrecio = orden == Orden.PRECIO
            val filas = cartas.mapIndexed { i, c ->
                Fila(
                    // Lo que ensenya la pastilla, del jar (decision 533): en limitado,
                    // de ESTA impresion y solo el mazo; fuera, por nombre.
                    i, DeckLoader.retratarCarta(c), ed.catalogueHave(c), ed.roomFor(c) > 0, esFavorita(c),
                    tienes = if (coleccion) tienesDe(ed, c) else -1,
                    // Lo que no se vende (las basicas) no dice "0 de oro": no
                    // tiene precio, que no es lo mismo que valer cero.
                    precio = if (conPrecio) runCatching { ed.format.price(c) }.getOrDefault(0).takeIf { it > 0 } ?: -1 else -1,
                    grupo = if (!agrupado) "" else ed.catalogueGroupOf(c)?.let { g ->
                        DeckEditor.catalogueGroupLabel(g) + " (" + (porGrupo[g] ?: 0) + ")"
                    }.orEmpty(),
                    falta = ed.missingOf(c),
                    sinTener = todas && ed.owned(c) == 0,
                    gameChanger = ed.isGameChanger(c),
                )
            }
            NeoThreads.runLater { onListo(filas, resultado.total) }
        }
    }

    /**
     * El mismo predicado "fino" que compone DeckBuilderScreen en el escritorio:
     * color, rareza, tipo y coste se preguntan juntos porque el buscador ya
     * recorre el catalogo una sola vez.  Lo usan el catalogo y, desde la
     * decision 320, la busqueda de comandante y de hechizo insignia.
     */
    private fun filtroFino(ed: DeckEditor, filtros: FiltrosCatalogo, puestas: Set<String>): Predicate<PaperCard> {
            val delMundo = if (filtros.soloDelMundo) mundoDelFiltro(ed)?.let { NeoQuestWorlds.deckFilter(it) } else null
            // El formato, con las reglas del motor: las mismas que el filtro de
            // formato del escritorio (DeckBuilderScreen) y la Enciclopedia.
            val delFormato = filtros.formato?.let { nombre ->
                runCatching { forge.model.FModel.getFormats().getFormat(nombre)?.filterRules }.getOrNull()
            }
            // La expansion: la carta vale si tiene una impresion en ella, como
            // el escritorio (`inChosenSet`).  Con una coleccion (Quest, draft)
            // tiene que ser ESA impresion, que es la que tienes.
            val codigo = filtros.edicion
            val conColeccion = codigo != null && runCatching { ed.format.pool() != null }.getOrDefault(false)
            // Con "Todas las cartas" (decision 369), una que NO tienes es como en
            // el catalogo de todo Magic: vale cualquier impresion suya en esa
            // expansion.  Como el escritorio (`inChosenSet`).
            val todas = runCatching { ed.showsAllCards() }.getOrDefault(false)
            val deLaEdicion: Set<String>? = if (codigo == null || (conColeccion && !todas)) null else runCatching {
                forge.model.FModel.getMagicDb().editions.get(codigo)?.allCardsInSet?.map { it.name() }?.toHashSet()
            }.getOrNull() ?: emptySet()
            return Predicate<PaperCard> { carta ->
                if (delFormato != null && !delFormato.test(carta)) return@Predicate false
                if (codigo != null && !carta.edition.equals(codigo, ignoreCase = true)) {
                    val estricto = conColeccion && !(todas && ed.owned(carta) == 0)
                    if (estricto || deLaEdicion?.contains(carta.name) != true) return@Predicate false
                }
                val reglas = carta.rules
                if (filtros.rarezas.isNotEmpty() && carta.rarity !in filtros.rarezas) {
                    return@Predicate false
                }
                if (filtros.tipos.isNotEmpty() && filtros.tipos.none { it in reglas.type.coreTypes }) {
                    return@Predicate false
                }
                if (filtros.costes.isNotEmpty()) {
                    val cmc = minOf(reglas.manaCost.cmc, 7)
                    if (cmc !in filtros.costes) return@Predicate false
                }
                if (filtros.soloFavoritas && !esFavorita(carta)) return@Predicate false
                if (delMundo != null && !delMundo.test(carta)) return@Predicate false
                if (filtros.colores != 0 || filtros.incoloras || filtros.multicolor) {
                    // El color (decision 407, Discord: "when filtering by
                    // single colour, the multicolors also show up"): las de
                    // esos colores, las tierras que los dan, y las multicolor
                    // solo con "M".  La regla es del jar (ColourFilter), la
                    // misma que el escritorio.
                    if (!forge.neo.deck.ColourFilter.matches(
                            carta, filtros.colores.toByte(), filtros.incoloras, filtros.multicolor,
                        )) return@Predicate false
                }
                if (carta.name in puestas) return@Predicate false
                true
            }
    }

    /** Una entrada de la lista "Formato o expansion": su texto y lo que pone. */
    data class OpcionDeConjunto(val texto: String, val formato: String?, val edicion: String?)

    private var opcionesDeConjuntoHechas: List<OpcionDeConjunto>? = null

    /**
     * La lista del filtro "Formato o expansion" (decision 343): los formatos
     * de Forge y luego las expansiones con cartas, la mas nueva primero.  Se
     * hace una vez por sesion, en el hilo del motor.
     */
    fun opcionesDeConjunto(onListo: (List<OpcionDeConjunto>) -> Unit) {
        opcionesDeConjuntoHechas?.let { onListo(it); return }
        NeoThreads.onEngine {
            val formatos = runCatching {
                (forge.model.FModel.getFormats().sanctionedList + forge.model.FModel.getFormats().casualList).map { it.name }.distinct()
            }.getOrDefault(emptyList())
            val ediciones = runCatching {
                forge.model.FModel.getMagicDb().editions
                    .filter { it.allCardsInSet.isNotEmpty() }
                    .sortedWith(compareByDescending<forge.card.CardEdition> { it.date }.thenBy { it.name })
            }.getOrDefault(emptyList())
            val lista = formatos.map { OpcionDeConjunto(tr("Formato: {0}", it), it, null) } +
                ediciones.map { OpcionDeConjunto(it.code + " \u00b7 " + it.name, null, it.code) }
            opcionesDeConjuntoHechas = lista
            NeoThreads.runLater { onListo(lista) }
        }
    }

    /**
     * "Mis cartas / Todas las cartas" (decision 369): cambia el catalogo y
     * deja el mazo tal cual.  La pantalla vuelve a buscar al ver el retrato
     * nuevo ([Retrato.verTodas] es clave de su busqueda).
     */
    fun verTodasLasCartas(on: Boolean, onListo: (Retrato) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            // Contesta SIEMPRE: la pantalla deja los botones quietos hasta oir
            // la respuesta, y un fallo aqui los dejaba quietos para siempre.
            try {
                ed.setShowAllCards(on)
            } finally {
                responder(onListo)
            }
        }
    }

    /** Cuantas tienes, o -1 si no se cuentan (fuera de una coleccion, o una basica de la Aventura). */
    private fun tienesDe(ed: DeckEditor, c: PaperCard): Int {
        val n = ed.catalogueOf(c)
        return if (n == Int.MAX_VALUE) -1 else n
    }

    /**
     * Con los filtros del panel (decision 320): el texto de reglas, color,
     * tipo, rareza, coste.  "Solo lo que cabe" y "ocultar las ya puestas" no
     * entran: preguntan por el comandante, que es lo que se esta eligiendo.
     */
    /**
     * @param limite cuantos ensenyar, como en [buscarCartas]: lo sube la
     * pantalla con "Cargar mas".  Antes era siempre 60 y sin boton (Discord,
     * 23-11-2026: *"my available commander list is only showing the top 60 ...
     * they all start with the letter A"*).  Se pide uno de mas para saber si
     * hay mas, que es lo que va en el segundo parametro de [onListo].
     */
    fun buscarComandantes(query: String, filtros: FiltrosCatalogo, limite: Int, onListo: (List<Fila>, Boolean) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val todos = ed.commanderCandidates(query, limite + 1, filtroFino(ed, filtros, emptySet()), filtros.buscarEnReglas)
            val hits = todos.take(limite)
            comandantesCandidatos = hits
            val filas = hits.mapIndexed { i, c -> Fila(i, DeckLoader.retratarCarta(c), 0, true, gameChanger = ed.isGameChanger(c)) }
            NeoThreads.runLater { onListo(filas, todos.size > limite) }
        }
    }

    /**
     * EL HECHIZO INSIGNIA de Oathbreaker: instantaneos y conjuros.
     *
     * Cache aparte del de comandantes a proposito: son dos listas vivas a la
     * vez - se cambia de pestanya sin perder ninguna - y la identidad de una
     * fila es su indice en SU lista.  Compartir el cache seria elegir la carta
     * equivocada al volver de una pestanya a la otra.
     */
    fun buscarHechizosInsignia(query: String, filtros: FiltrosCatalogo, limite: Int, onListo: (List<Fila>, Boolean) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val todos = runCatching {
                ed.signatureCandidates(query, limite + 1, filtroFino(ed, filtros, emptySet()), filtros.buscarEnReglas)
            }.getOrDefault(emptyList())
            val hits = todos.take(limite)
            hechizosCandidatos = hits
            val filas = hits.mapIndexed { i, c -> Fila(i, DeckLoader.retratarCarta(c), 0, true) }
            NeoThreads.runLater { onListo(filas, todos.size > limite) }
        }
    }

    /** @return null si ha ido bien; el motivo si esa carta no cabe */
    fun anyadirDelCatalogo(id: Int, onListo: (Retrato, String?) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val carta = catalogoActual.getOrNull(id)
            val motivo = if (carta == null) {
                tr("Esa carta ya no est\u00e1 en la lista: vuelve a buscar.")
            } else {
                val rechazo = ed.rejectionReason(carta)
                if (rechazo == null) ed.add(carta, 1)
                rechazo
            }
            responderCon(onListo, motivo)
        }
    }

    fun elegirComandante(id: Int, onListo: (Retrato, String?) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val carta = comandantesCandidatos.getOrNull(id)
            val motivo = when {
                carta == null -> tr("Esa carta ya no est\u00e1 en la lista: vuelve a buscar.")
                // Con reglas de la casa (decision 470), un segundo comandante que
                // no es companyero se ANYADE en vez de sustituir al que hay.
                ed.canAddSecondCommander(carta) ->
                    if (ed.addSecondCommander(carta)) null else tr("Esa carta no puede ser tu comandante.")
                !ed.setCommander(carta) -> tr("Esa carta no puede ser tu comandante.")
                else -> null
            }
            responderCon(onListo, motivo)
        }
    }

    /**
     * Pone el hechizo insignia.  **Es el mismo `setCommander` del motor**: las
     * dos cartas viven en la MISMA zona (`DeckSection.Commander`) y el editor
     * compartido ya sabe sustituir la del hueco que toca sin tirar la otra.
     */
    fun elegirHechizoInsignia(id: Int, onListo: (Retrato, String?) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val carta = hechizosCandidatos.getOrNull(id)
            val motivo = when {
                carta == null -> tr("Esa carta ya no est\u00e1 en la lista: vuelve a buscar.")
                !ed.setCommander(carta) -> tr("Esa carta no puede ser tu hechizo insignia.")
                else -> null
            }
            responderCon(onListo, motivo)
        }
    }

    fun quitarComandante(id: Int, onListo: (Retrato) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            comandantesDelMazo.getOrNull(id)?.let(ed::removeCommander)
            responder(onListo)
        }
    }

    fun quitarDelMazo(id: Int, cantidad: Int, onListo: (Retrato) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            filasDelMazo.getOrNull(id)?.let { ed.remove(it, cantidad) }
            responder(onListo)
        }
    }

    /**
     * EL "-" DEL CATALOGO: quitar del mazo una carta sin ir a buscarla a el.
     *
     * Pedido desde itch.io (28-09-2026): *"imagine miss clicking and adding
     * unnecessary card and now you should search that single card in your
     * deck"*.  Con cuarenta cartas en la columna del mazo, deshacer un toque
     * de mas era buscarla a ojo.
     *
     * ⚠️ El catalogo ensenya UNA impresion por carta y el mazo puede llevar
     * otra (o varias: cuatro Montanyas de M20 y veinte de ECL), y
     * `DeckEditor.remove` quita por impresion.  Por eso se busca en el mazo
     * por NOMBRE, prefiriendo la misma impresion si esta - lo mismo que hace
     * `countOf`, que es el numero que ensenya la fila.
     */
    fun quitarDelCatalogo(id: Int, onListo: (Retrato, String?) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val carta = catalogoActual.getOrNull(id)
            val enElMazo = when {
                carta == null -> null
                carta in filasDelMazo -> carta
                else -> filasDelMazo.firstOrNull { it.name == carta.name }
            }
            val motivo = when {
                carta == null -> tr("Esa carta ya no está en la lista: vuelve a buscar.")
                enElMazo == null -> tr("{0} no está en el mazo principal.", carta.name)
                else -> { ed.remove(enElMazo, 1); null }
            }
            responderCon(onListo, motivo)
        }
    }

    /**
     * LA ESTRELLA: marcar una carta como favorita, o desmarcarla.
     *
     * Pedido desde itch.io (28-09-2026), sobre todo para la Aventura, donde
     * el catalogo es una coleccion de cientos de cartas sin orden.
     *
     * No es un dato nuestro: es el `starCount` de `CardPreferences`, el mismo
     * `cardprefs.xml` donde Forge ya guarda el arte preferido (ver
     * `DeckEditor.rememberArt`) y donde el Forge clasico guarda sus
     * estrellas.  Va POR NOMBRE, no por impresion - una favorita lo es con
     * cualquier arte - y por eso vale igual en el catalogo que en el mazo.
     *
     * @param delMazo si [id] es una fila del mazo (true) o del catalogo
     */
    fun alternarFavorita(id: Int, delMazo: Boolean, onListo: (Retrato) -> Unit) {
        NeoThreads.onEngine {
            val carta = (if (delMazo) filasDelMazo else catalogoActual).getOrNull(id)
            if (carta != null) {
                try {
                    val prefs = forge.gui.card.CardPreferences.getPrefs(carta)
                    prefs.starCount = if (prefs.starCount > 0) 0 else 1
                    forge.gui.card.CardPreferences.save()
                } catch (e: RuntimeException) {
                    // Como con el arte preferido: que no se guarde la estrella
                    // no puede tumbar el editor.
                    System.err.println("[neo] no se ha podido guardar la favorita: " + e)
                }
            }
            responder(onListo)
        }
    }

    private fun esFavorita(carta: PaperCard): Boolean =
        runCatching { forge.gui.card.CardPreferences.getPrefs(carta).starCount > 0 }.getOrDefault(false)

    /** Otra copia de una carta que YA esta en el mazo (tierras basicas, sobre todo). */
    fun anyadirCopiaDelMazo(id: Int, onListo: (Retrato, String?) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val carta = filasDelMazo.getOrNull(id)
            val motivo = if (carta == null) {
                tr("Esa carta ya no est\u00e1 en el mazo.")
            } else {
                val rechazo = ed.rejectionReason(carta)
                if (rechazo == null) ed.add(carta, 1)
                rechazo
            }
            responderCon(onListo, motivo)
        }
    }

    // ------------------------------------------------------------------
    // CAMBIAR EL ARTE
    // ------------------------------------------------------------------

    /** Una impresion de la carta, con su rotulo ya montado ("MH2 - Modern Horizons 2 - 267"). */
    data class Impresion(
        val id: Int, val carta: CardBrief, val rotulo: String, val esLaActual: Boolean,
        /** False en "Todos" de la Quest: ese arte no lo tienes (ArtWishes del escritorio). */
        val tuya: Boolean = true,
        /** Es full art (`forge.neo.deck.FullArt`): el "Solo full art" del selector (decision 616). */
        val fullArt: Boolean = false,
    )

    /**
     * Si este editor deja elegir artes que no tienes: la Quest, con "Mis artes /
     * Todos" (decision 379).  Lee solo el formato del editor, nada del mazo.
     */
    fun permiteArtesDeseados(): Boolean = runCatching { editor?.allowsArtWishes() == true }.getOrDefault(false)

    /**
     * La carta a la que se le esta cambiando el arte, y sus impresiones.
     *
     * Se guarda la CARTA y no el indice de su fila: entre abrir el selector y
     * elegir, el retrato se puede haber rehecho (un "+" en otra fila) y el
     * indice apuntaria a otra.  Solo lo toca el hilo del motor, como los otros
     * caches.
     */
    private var cambiandoArteDe: PaperCard? = null
    /** Si [cambiandoArteDe] es del banquillo y no del principal. */
    private var cambiandoArteDelBanquillo = false
    private var impresiones: List<PaperCard> = emptyList()

    /**
     * Las impresiones de una carta DEL MAZO (o de la zona de mando).
     *
     * Quien decide cuales se ofrecen es `DeckEditor.printingsOf`, del
     * escritorio: fuera de la Aventura son todas, y dentro **solo las que has
     * abierto** (`QuestDeckContext`).  Aqui no se repite esa regla.
     *
     * @param deMando true si la fila es de la zona de mando y no del principal
     */
    fun impresionesDe(
        id: Int,
        deMando: Boolean,
        /**
         * En la Quest, TODAS las impresiones y no solo las tuyas (decision 379):
         * elegir una que no tienes la deja como arte deseado, y esas copias no se
         * juegan hasta conseguirla.  Es `DeckEditor.allPrintingsOf`.
         */
        todos: Boolean = false,
        /**
         * La fila es del BANQUILLO (Discord, 03-11-2026: en el principal se
         * podia cambiar el arte y en el banquillo no).  `id` es entonces de
         * sus filas, y [elegirImpresion] cambia las copias de alli
         * (`DeckEditor.switchSideboardPrinting`).
         */
        delBanquillo: Boolean = false,
        /** `copias`: cuantas de ESTA impresion hay en el principal (decision 244: con varias, se elige cuantas cambian). */
        onListo: (nombre: String, List<Impresion>, copias: Int) -> Unit,
    ) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val carta = (if (delBanquillo) filasDelBanquillo else if (deMando) comandantesDelMazo else filasDelMazo).getOrNull(id)
            if (carta == null) {
                NeoThreads.runLater { onListo("", emptyList(), 0) }
                return@onEngine
            }
            val copias = if (deMando) 1 else runCatching {
                if (delBanquillo) ed.copiesOfPrintingInSideboard(carta) else ed.copiesOfPrintingInMain(carta)
            }.getOrDefault(1)
            // La que llevas, la PRIMERA: con 134 Sol Ring ordenados por edicion,
            // la actual quedaba perdida al fondo y no habia forma de saber con
            // que arte ibas antes de cambiarlo.
            val todas = runCatching { if (todos) ed.allPrintingsOf(carta) else ed.printingsOf(carta) }
                .getOrDefault(emptyList())
                .sortedByDescending { it == carta }
            cambiandoArteDe = carta
            cambiandoArteDelBanquillo = delBanquillo
            impresiones = todas
            val filas = todas.mapIndexed { i, c ->
                Impresion(i, DeckLoader.retratarCarta(c), rotuloDe(c), c == carta,
                    tuya = !todos || runCatching { ed.ownsPrinting(c) }.getOrDefault(true),
                    fullArt = runCatching { forge.neo.deck.FullArt.`is`(c) }.getOrDefault(false))
            }
            NeoThreads.runLater { onListo(carta.name, filas, copias) }
        }
    }

    // ------------------------------------------------------------------
    // El arte de las fichas (decision 854)
    // ------------------------------------------------------------------

    /** Una de las fichas que crea la carta: su guion y su nombre ("Soldado 1/1"). */
    data class FichaDeCarta(val guion: String, val nombre: String)

    private var fichasDeCarta: Map<String, forge.game.card.CardView> = emptyMap()
    private var guionAbierto = ""
    private var artesDeFicha: List<forge.neo.card.TokenArt.Printing?> = emptyList()
    private var propiasAlAbrir: Set<String> = emptySet()

    /**
     * Las fichas que crea la carta de esa fila; vacio si ninguna, o en la
     * Aventura, que no guarda las etiquetas de un mazo (`savesDeckTags`).
     */
    fun fichasDe(id: Int, deMando: Boolean, delBanquillo: Boolean, onListo: (List<FichaDeCarta>) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val carta = (if (delBanquillo) filasDelBanquillo else if (deMando) comandantesDelMazo else filasDelMazo).getOrNull(id)
            fichasDeCarta = if (carta == null || !ed.format.savesDeckTags()) emptyMap()
            else runCatching { forge.neo.card.TokenArt.tokensOf(carta) }.getOrDefault(emptyMap())
            val lista = fichasDeCarta.map { (guion, c) ->
                val b = DeckLoader.retratarVista(c)
                FichaDeCarta(guion, if (b.poder.isBlank()) b.nombre else b.nombre + " " + b.poder + "/" + b.resistencia)
            }
            NeoThreads.runLater { onListo(lista) }
        }
    }

    /**
     * Los artes de esa ficha: primero "Automatico", luego el que lleva el mazo
     * y luego los demas.  Todo lo decide `forge.neo.card.TokenArt`, del jar.
     */
    fun artesDeFicha(guion: String, onListo: (List<Impresion>) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val vista = fichasDeCarta[guion] ?: return@onEngine
            val elegida = ed.getTokenArt(guion)
            val todas = forge.neo.card.TokenArt.printingsOf(guion)
            guionAbierto = guion
            artesDeFicha = listOf(null) + todas.sortedByDescending { it.sameAs(elegida) }
            propiasAlAbrir = clavesPropias()
            val filas = artesDeFicha.mapIndexed { i, p ->
                if (p != null) CardImages.quererFichaExacta(p.imageKey())
                val c = if (p == null) vista else p.view()
                Impresion(
                    i, DeckLoader.retratarVista(c),
                    p?.label() ?: forge.neo.NeoText.get("tokenArt.auto"),
                    if (p == null) elegida == null else p.sameAs(elegida),
                )
            }
            NeoThreads.runLater { onListo(filas) }
        }
    }

    private fun clavesPropias(): Set<String> = artesDeFicha.mapNotNull { it?.imageKey() }
        .filter { runCatching { forge.neo.card.OwnImage.isOwn(it) }.getOrDefault(false) }.toSet()

    /** Elige ese arte para las fichas del mazo ([id] 0 = automatico) y vuelve a listarlos. */
    fun elegirArteDeFicha(id: Int, onListo: (Retrato, List<Impresion>) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            if (id in artesDeFicha.indices) ed.setTokenArt(guionAbierto, artesDeFicha[id])
            responderCon({ r, _ -> artesDeFicha(guionAbierto) { onListo(r, it) } }, null)
        }
    }

    /**
     * Al cerrar la ampliacion: si le has puesto TU imagen a una impresion, esa
     * queda elegida.  Si no, tu imagen estaria en una que la mesa quiza no
     * ensenye nunca.  En la automatica se le pone a la impresion que saldria.
     */
    fun trasAmpliarFicha(onCambio: (Retrato, List<Impresion>) -> Unit) {
        NeoThreads.onEngine {
            val nuevas = clavesPropias() - propiasAlAbrir
            val i = artesDeFicha.indexOfFirst { it != null && it.imageKey() in nuevas }
            if (i > 0) NeoThreads.runLater { elegirArteDeFicha(i, onCambio) }
        }
    }

    /**
     * Cambia el arte de `copias` copias (de fabrica todas, y entonces lo deja
     * como preferido en Forge).  Es `DeckEditor.switchPrinting` tal cual
     * (decision 244: nueve Nazgul con nueve artes, treinta llanuras de dos).
     */
    fun elegirImpresion(id: Int, copias: Int = Int.MAX_VALUE, onListo: (Retrato, String?) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val de = cambiandoArteDe
            val a = impresiones.getOrNull(id)
            val motivo = if (de == null || a == null) {
                tr("Esa carta ya no est\u00e1 en el mazo.")
            } else {
                if (cambiandoArteDelBanquillo) ed.switchSideboardPrinting(de, a, copias)
                else ed.switchPrinting(de, a, copias)
                null
            }
            cambiandoArteDe = null
            impresiones = emptyList()
            responderCon(onListo, motivo)
        }
    }

    /**
     * "MH2 - Modern Horizons 2 - 267".  El codigo es lo que la gente sabe de
     * memoria, el nombre lo que reconoce y el numero distingue dos artes de la
     * misma edicion (un Secret Lair tiene docenas).  Igual que
     * `PrintingDialog.editionName` del escritorio, que es JavaFX.
     */
    /** "MH2 - Modern Horizons 2 - 123". Tambien lo usa la Enciclopedia. */
    internal fun rotuloDe(c: PaperCard): String {
        val codigo = c.edition.orEmpty()
        val nombre = runCatching {
            forge.model.FModel.getMagicDb().editions.get(codigo)?.name
        }.getOrNull()
        val sb = StringBuilder(codigo)
        if (!nombre.isNullOrBlank() && nombre != codigo) sb.append(" - ").append(nombre)
        val numero = c.collectorNumber.orEmpty()
        if (numero.isNotBlank() && numero != forge.item.IPaperCard.NO_COLLECTOR_NUMBER) {
            sb.append(" - ").append(numero)
        }
        if (c.isFoil) sb.append(" - foil")
        return sb.toString()
    }

    /** Rellena el principal con lo que genera el motor para el comandante actual. */
    fun rellenarAutomatico(onListo: (Retrato, String?) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val anyadidas = ed.generateForCommander()
            // -1 es "no hay comandante"; cualquier otro negativo, que el motor no
            // ha podido (decision 640: con Nick Fury, Agent of S.H.I.E.L.D. salia
            // "elige antes un comandante" con el comandante puesto).
            val motivo = when {
                anyadidas == -1 -> tr("Elige antes un comandante: sin \u00e9l, no se sabe qu\u00e9 generar.")
                anyadidas < 0 -> tr("El motor no ha podido generar un mazo para este comandante. M\u00f3ntalo a mano.")
                else -> null
            }
            responderCon(onListo, motivo)
        }
    }

    /**
     * "COMPLETAR" (decision 677, Discord: *"some sort of auto fill to an
     * uncompleted deck ... with a little human guidance"*, y en la Quest
     * *"suggest a card and have you recommend other cards that could
     * complement it"*).  Lo que has puesto se queda y el motor rellena hasta
     * el minimo del formato, alrededor de tus cartas o de tu comandante.  Es
     * `DeckEditor.completeDeck` del jar, el mismo que el boton del escritorio.
     */
    fun completar(tamano: Int = 0, onListo: (Retrato, String?) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val antes = ed.mainCount()
            val objetivo = if (tamano > 0) tamano else ed.mainTarget()
            val motivo = if (antes >= objetivo) {
                forge.neo.NeoText.get("deck.complete.full", objetivo)
            } else {
                val metidas = if (tamano > 0) ed.completeDeck(tamano) else ed.completeDeck()
                when {
                    metidas == forge.neo.deck.DeckEditor.COMPLETE_NO_SOURCE -> forge.neo.NeoText.get("deck.complete.noSource")
                    metidas < 0 -> forge.neo.NeoText.get("deck.complete.failed")
                    antes + metidas < objetivo ->
                        forge.neo.NeoText.get("deck.complete.short", metidas, objetivo - antes - metidas)
                    else -> null
                }
            }
            responderCon(onListo, motivo)
        }
    }

    /**
     * HASTA CUANTAS puede "Completar" (decision 680): una sola, o en la Quest
     * sin comandante 40 o 60 a elegir (`DeckEditor.completeSizes`, del jar).
     */
    fun tamanosCompletar(onListo: (IntArray) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val t = runCatching { ed.completeSizes() }.getOrDefault(intArrayOf(0))
            NeoThreads.runLater { onListo(t) }
        }
    }

    /**
     * "Montar solo" en limitado: el motor monta 40 con el pool.
     *
     * Lo hace `DeckEditor.autoBuildFromPool()` del escritorio (regla 2.2):
     * vacia el principal a la banda y saca de la banda lo que elige el motor,
     * asi que el pool (principal + banda) no cambia de tamanyo nunca.
     */
    fun montarSolo(onListo: (Retrato, String?) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val metidas = ed.autoBuildFromPool()
            val motivo = if (metidas < 0) tr("El motor no ha podido montar un mazo con este pool. M\u00f3ntalo a mano.") else null
            responderCon(onListo, motivo)
        }
    }

    /**
     * GUARDAR UNA COPIA (decision 263): el mazo tal cual - artes, foil,
     * banquillo, comandante - con otro nombre, y se sigue editando la copia.
     * Es `DeckEditor.saveAsCopy` del jar.  Discord, 08-10-2026: copiaba
     * exportando e importando la lista y perdia los artes y el foil.
     */
    var copiable by mutableStateOf(false)
        private set

    /**
     * Si el mazo lleva NOTAS desde el editor (decision 714): donde se renombra.
     * El sellado usa ese comentario para sus temas del Jumpstart.
     */
    var conNotas by mutableStateOf(false)
        private set

    /** Solo desde el hilo del motor, al abrir un mazo. */
    private fun marcarCopiable() {
        val copia = runCatching { editor?.format?.canCopy() == true }.getOrDefault(false)
        val notas = runCatching { editor?.format?.canRename() == true }.getOrDefault(false)
        NeoThreads.runLater { copiable = copia; conNotas = notas }
    }

    /** Las notas del mazo que se edita (decision 714). */
    fun notas(onListo: (String) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val texto = ed.notes
            NeoThreads.runLater { onListo(texto) }
        }
    }

    /** Se las pone al mazo; se escriben al guardar, como el nombre. */
    fun ponerNotas(texto: String, onListo: (Retrato) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            ed.notes = texto
            responder(onListo)
        }
    }

    /** El nombre que se propone para la copia: "Nombre (2)". */
    fun nombreDeCopia(onListo: (String) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val n = ed.copyName()
            NeoThreads.runLater { onListo(n) }
        }
    }

    /** @return el motivo si no se ha podido (el nombre ya es de otro mazo) */
    fun guardarCopia(nombre: String, onListo: (Retrato, String?) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val ok = ed.saveAsCopy(nombre)
            responderCon(onListo, if (ok) null
                else tr("Ya tienes un mazo llamado «{0}». Elige otro nombre.", nombre.trim()))
        }
    }

    fun renombrar(nombre: String, onListo: (Retrato) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            ed.name = nombre
            responder(onListo)
        }
    }

    /** @return null si se ha guardado; el motivo si no se ha podido */
    fun guardar(onListo: (Boolean, String?) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val bloqueo = ed.blockingProblem()
            if (bloqueo != null) {
                NeoThreads.runLater { onListo(false, bloqueo) }
                return@onEngine
            }
            ed.save()
            NeoThreads.runLater { onListo(true, null) }
        }
    }

    fun borrar(onListo: () -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            ed.delete()
            NeoThreads.runLater { onListo() }
        }
    }

    /** Los nombres de lo que sobra (prohibido, fuera de identidad, copias de mas). Vacio = nada que limpiar. */
    fun cartasIlegales(onListo: (List<String>) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val nombres = ed.illegalCards().map { it.name }
            NeoThreads.runLater { onListo(nombres) }
        }
    }

    /** Quita de golpe todo lo que [cartasIlegales] ha ensenyado. */
    fun limpiar(onListo: (Retrato) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            ed.removeIllegal()
            responder(onListo)
        }
    }

    /**
     * "QUITAR LAS QUE NO TENGO" (decision 373): las cartas que el mazo lleva y
     * no tienes, ya con su "xN", para preguntar antes.  `DeckEditor.missingCards`.
     */
    fun cartasQueFaltan(onListo: (List<String>) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val nombres = runCatching {
                // El NOMBRE (traducido), no `rotuloDe`: ese es la impresion ("YWOE - ... - 13").
                ed.missingCards().map { (c, n) -> forge.neo.card.CardText.nameOf(c) + if (n > 1) " ×$n" else "" }
            }.getOrDefault(emptyList())
            NeoThreads.runLater { onListo(nombres) }
        }
    }

    /** Y quitarlas: deja el mazo con lo que tienes (`DeckEditor.removeMissing`). */
    fun quitarLoQueFalta(onListo: (Retrato) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            try {
                ed.removeMissing()
            } finally {
                responder(onListo)
            }
        }
    }

    /**
     * TODO EL MAZO FOIL, o quitarselo si ya lo es entero (decision 206).  Es
     * `DeckEditor.setAllFoil` del escritorio: en Quest, draft o sellado solo las
     * cartas cuya foil tienes, y sin tocar el arte preferido de ninguna.
     */
    /** Pone o quita las reglas de la casa del mazo (decision 470). */
    fun alternarReglasCasa(onListo: (Retrato) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            ed.setHouseRules(!ed.isHouseRules())
            responder(onListo)
        }
    }

    /** El arte de todo el mazo de golpe (decision 874): lo que hay que ensenar. */
    class ArtesDelMazo internal constructor(
        internal val cambio: forge.neo.deck.DeckArtSwap,
        val expansiones: List<AscentBridge.Expansion>,
        val sePuedeVolver: Boolean,
    ) {
        val total: Int get() = cambio.total()
        fun cambiarian(codigos: List<String>): Int = cambio.count(codigos)
        fun conLasDeEnMedio(codigos: List<String>): List<String> = cambio.withBetween(codigos)
    }

    /** `DeckEditor.artSwap` del escritorio: se mira el mazo una vez, al abrir. */
    fun artesDelMazo(onListo: (ArtesDelMazo) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val cambio = ed.artSwap()
            val anyo = java.text.SimpleDateFormat("yyyy", java.util.Locale.ROOT)
            val lista = cambio.editions().map {
                AscentBridge.Expansion(it.code, "${it.name} (${it.code})  \u00b7  ${anyo.format(it.date)}  \u00b7  ${cambio.cardsIn(it.code)}")
            }
            val listo = ArtesDelMazo(cambio, lista, ed.canUndoArtSwap())
            NeoThreads.runLater { onListo(listo) }
        }
    }

    fun cambiarTodoElArte(artes: ArtesDelMazo, codigos: List<String>, onListo: (Retrato) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            ed.swapAllArt(artes.cambio, codigos)
            responder(onListo)
        }
    }

    fun volverAlArteDeAntes(onListo: (Retrato) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            ed.undoArtSwap()
            responder(onListo)
        }
    }

    fun ponerTodoFoil(onListo: (Retrato, String?) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val aFoil = !ed.isAllFoil()
            val cambiadas = ed.setAllFoil(aFoil)
            val motivo = if (cambiadas == 0 && aFoil && ed.isLimited) {
                tr("Ninguna carta del mazo te ha salido foil todavía.")
            } else null
            responderCon(onListo, motivo)
        }
    }

    /**
     * EL FOIL DE UNA CARTA del mazo (decision 246, Discord: *"select one card
     * to be foil ... not all of them"*).  Lo mismo que el "Marcar como foil" del
     * escritorio (`DeckBuilderScreen.foilAction`): las copias de esa impresion,
     * y en Quest, draft o sellado solo si te ha salido la foil (`canFoil`).
     */
    fun alternarFoil(id: Int, onListo: (Retrato, String?) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val carta = filasDelMazo.getOrNull(id)
            val motivo = when {
                carta == null -> tr("Esa carta ya no está en el mazo.")
                !carta.isFoil && !ed.canFoil(carta) -> forge.neo.NeoText.get("deck.foilLocked")
                else -> {
                    ed.switchPrinting(carta, if (carta.isFoil) carta.unFoiled else carta.foiled)
                    null
                }
            }
            responderCon(onListo, motivo)
        }
    }

    /**
     * EL FOIL DEL COMANDANTE (decision 267, Discord: *"al seleccionarlo solo te
     * deja change art, no anyadir el foil"*).  El de [alternarFoil] miraba solo
     * las filas del mazo, y el comandante vive aparte, en la zona de mando.
     * `switchPrinting` del escritorio ya cambia tambien esa zona: es lo que hace
     * su menu del comandante (`DeckBuilderScreen.foilAction`).
     */
    fun alternarFoilDeMando(id: Int, onListo: (Retrato, String?) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val carta = comandantesDelMazo.getOrNull(id)
            val motivo = when {
                carta == null -> tr("Esa carta ya no está en el mazo.")
                !carta.isFoil && !ed.canFoil(carta) -> forge.neo.NeoText.get("deck.foilLocked")
                else -> {
                    ed.switchPrinting(carta, if (carta.isFoil) carta.unFoiled else carta.foiled)
                    null
                }
            }
            responderCon(onListo, motivo)
        }
    }

    /** Una carta del banquillo: al mazo (`alMazo`) o fuera (decision 248). */
    fun tocarBanquillo(id: Int, alMazo: Boolean, onListo: (Retrato) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            filasDelBanquillo.getOrNull(id)?.let {
                if (alMazo) ed.moveSideboardToMain(it) else ed.removeFromSideboard(it, 1)
            }
            responder(onListo)
        }
    }

    /** Una fila del mazo, al banquillo (decision 249). */
    fun alBanquillo(id: Int, onListo: (Retrato) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            filasDelMazo.getOrNull(id)?.let { ed.moveMainToSideboard(it) }
            responder(onListo)
        }
    }

    /**
     * LA PORTADA DEL MAZO (decision 466): la pone, o la quita si ya lo era.
     * Solo sin comandante; con el, la portada es el comandante.  Va en las
     * cartas clave de Forge (`forge.neo.deck.DeckCover`, compartido).
     */
    fun alternarPortada(id: Int, onListo: (Retrato) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            filasDelMazo.getOrNull(id)?.let { if (!ed.usesCommander()) ed.toggleCover(it) }
            responder(onListo)
        }
    }

    /** Vacia el banquillo menos el companero (decision 248). */
    fun vaciarBanquillo(onListo: (Retrato) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            ed.clearSideboard()
            responder(onListo)
        }
    }

    /**
     * Solo lo que te falta del mazo en la Quest, como lista para copiar
     * (decision 415, `DeckEditor.missingText`).
     */
    fun exportarLoQueFalta(onListo: (String) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            val texto = ed.missingText()
            NeoThreads.runLater { onListo(texto) }
        }
    }

    /** El mazo tal como lo leerian Moxfield o Archidekt, para copiar y pegar fuera. */
    fun exportarComoTexto(conEdicion: Boolean = false, onListo: (String) -> Unit) {
        val ed = editor ?: return
        NeoThreads.onEngine {
            // Con "(SET) 123" en cada linea si se pide (decision 654).
            val texto = ed.toText(conEdicion)
            NeoThreads.runLater { onListo(texto) }
        }
    }

    /** Lo que ha pasado al pegar un mazo entero DENTRO del editor (decision 27). */
    data class ResumenImportEnEditor(
        val retrato: Retrato,
        val anyadidas: Int,
        val comandantesNuevos: List<String>,
        val comandantesRechazados: List<String>,
        val desconocidas: List<String>,
        val ilegales: List<String>,
        /**
         * Las copias que no tienes (decision 369): en la Quest entran igual, y
         * hay que decirlo o el "todo bien" esconderia que no se puede jugar.
         */
        val faltan: Int = 0,
    ) {
        /** Un texto listo para ensenyar, o null si ha ido perfecto y no hay nada que contar. */
        fun resumen(): String? {
            if (comandantesNuevos.isEmpty() && comandantesRechazados.isEmpty() &&
                desconocidas.isEmpty() && ilegales.isEmpty() && faltan == 0
            ) {
                return null
            }
            val sb = StringBuilder(tr("A\u00f1adidas {0} cartas.", anyadidas))
            if (faltan > 0) {
                sb.append("\n\n").append(forge.neo.NeoText.get("deck.import.missing", faltan))
            }
            if (comandantesNuevos.isNotEmpty()) {
                sb.append("\n\n" + tr("Comandante:") + " ").append(comandantesNuevos.joinToString(", "))
            }
            if (comandantesRechazados.isNotEmpty()) {
                sb.append("\n\n" + tr("No pueden ser comandante aqu\u00ed:") + "\n").append(comandantesRechazados.joinToString("\n"))
            }
            if (desconocidas.isNotEmpty()) {
                sb.append("\n\n" + tr("No se han reconocido {0} l\u00edneas:", desconocidas.size) + "\n")
                    .append(desconocidas.take(10).joinToString("\n"))
            }
            if (ilegales.isNotEmpty()) {
                sb.append("\n\n" + tr("Se han metido igual, pero no caben (usa \u00abLimpiar\u00bb para quitarlas):") + "\n")
                    .append(ilegales.take(10).joinToString("\n"))
            }
            return sb.toString()
        }
    }

    /**
     * Pega un mazo ENTERO dentro del que se esta editando: por URL o por texto,
     * exactamente el mismo cuadro (decision de DeckImportBridge). El comandante
     * se fija ANTES que las cartas -- es el que decide la identidad de color, o
     * sea que cuales caben -- y la lista entra COMPLETA, quepa o no: filtrar al
     * pegar se probo con un mazo real y se perdieron 38 cartas sin forma de
     * recuperarlas. Lo que sobra se ve con [cartasIlegales] y se quita con
     * [limpiar]; mientras tanto el mazo simplemente no se puede guardar
     * ([Retrato.puedeGuardar]).
     */
    fun importarEnEditor(
        entrada: String,
        reemplazar: Boolean = false,
        onListo: (ResumenImportEnEditor?, String?) -> Unit,
    ) {
        val ed = editor ?: return
        val texto = entrada.trim()
        if (texto.isBlank()) {
            onListo(null, tr("Pega una decklist o un enlace."))
            return
        }
        NeoThreads.onEngine {
            try {
                val deck: Deck
                val desconocidas: List<String>
                var dibujos: List<forge.neo.deck.LinkedArt.Art> = emptyList()
                if (DeckImportBridge.pareceUrl(texto)) {
                    val traido = forge.deck.NeoDeckUrlLoader.loadAll(texto)
                    deck = traido.deck()
                        ?: throw IOException(tr("Ese enlace no trae ning\u00fan mazo."))
                    // Las personalizadas de Archidekt que no son de Magic (decision 860).
                    desconocidas = traido.unknown()
                    // En la Quest el arte es uno que TIENES: la carta entra con
                    // el suyo y no hay donde poner el del mazo.
                    if (!ed.format.allowsMissing()) dibujos = traido.art()
                    // ACTUALIZAR DESDE EL ENLACE (decision 589): solo con el
                    // mazo ya bajado, para no vaciar nada si falla la red.
                    if (reemplazar) ed.clearForUpdate()
                    // Y de donde salio, para poder volver a traerlo.
                    ed.setSource(texto)
                    // Al actualizar, tambien su nombre de alli (decision 773;
                    // Discord, 04-12-2026). Sin pisar otro mazo: "(2)", "(3)".
                    if (reemplazar) ed.adoptName(deck.name)
                } else {
                    val resultado = parsearDecklist(
                        texto,
                        ed.name ?: "",
                        ed.format.deckFormat(),
                        tipoDePartida,
                    )
                    deck = resultado.deck
                        ?: throw IOException(tr("No se ha reconocido ninguna carta en ese texto."))
                    desconocidas = resultado.problemas
                }

                val rechazados = ArrayList<String>()
                for (c in deck.commanders) {
                    if (!ed.setCommander(c)) rechazados.add(c.name)
                }
                val nuevos = ed.commanders().map { it.name }

                var anyadidas = 0
                for ((carta, cantidad) in deck.main) {
                    anyadidas += ed.addAnyway(carta, cantidad)
                }
                // Y el banquillo (decision 675): lo que venia bajo "Sideboard"
                // se perdia sin decirlo.
                if (deck.has(forge.deck.DeckSection.Sideboard)) {
                    for ((carta, cantidad) in deck.get(forge.deck.DeckSection.Sideboard)) {
                        anyadidas += ed.addSideboardAnyway(carta, cantidad)
                    }
                }

                val ilegales = ed.illegalCards().map { c ->
                    val motivo = ed.rejectionReason(c)
                    if (motivo == null) c.name else c.name + " - " + motivo
                }

                val retrato = construirRetrato()!!
                val resumen = ResumenImportEnEditor(retrato, anyadidas, nuevos, rechazados, desconocidas, ilegales,
                    faltan = ed.missingTotal())
                NeoThreads.runLater { onListo(resumen, null) }
                forge.neo.android.ui.DibujosDelMazo.ofrecer(dibujos, ed.deck)
            } catch (e: IOException) {
                val porque = DeckImportBridge.explicarFallo(texto, e.message)
                NeoThreads.runLater { onListo(null, porque ?: tr("No se ha podido leer ese enlace.")) }
            } catch (e: RuntimeException) {
                NeoThreads.runLater { onListo(null, tr("No se ha podido importar: {0}", e.message)) }
            }
        }
    }

    private fun responder(onListo: (Retrato) -> Unit) {
        val retrato = construirRetrato() ?: return
        NeoThreads.runLater { onListo(retrato) }
    }

    private fun responderCon(onListo: (Retrato, String?) -> Unit, motivo: String?) {
        val retrato = construirRetrato() ?: return
        NeoThreads.runLater { onListo(retrato, motivo) }
    }

    /** SOLO desde el hilo del motor: lee y muta los caches de identidad. */
    private fun construirRetrato(): Retrato? {
        val ed = editor ?: return null

        val comandantes = ed.commanders()
        comandantesDelMazo = comandantes
        val filasComandante = comandantes.mapIndexed { i, c ->
            Fila(i, DeckLoader.retratarCarta(c), 1, false, foil = c.isFoil,
                gameChanger = ed.isGameChanger(c), ilegal = ed.isBanned(c))
        }
        // Lo que no vale, en rojo (decision 895): la misma lista que "Limpiar".
        val ilegales = runCatching { ed.illegalCards().mapTo(HashSet()) { it.name } }.getOrDefault(HashSet())

        // El orden del mazo que se eligio (decision 218).  Se pone aqui, y no al
        // abrir, porque hay cuatro formas de abrir el editor y todas pasan por
        // este retrato.
        val pedido = runCatching {
            Orden.valueOf(forge.neo.android.ui.Ajustes.leer(ORDEN_MAZO, Orden.COSTE.name))
        }.getOrDefault(Orden.COSTE)
        ed.setDeckSort(pedido.sort, forge.neo.android.ui.Ajustes.leerBool(ORDEN_MAZO_INVERTIDO, false))

        val flat = ArrayList<PaperCard>()
        val grupos = ArrayList<Pair<String, List<Fila>>>()
        for (grupo in DeckEditor.GROUPS) {
            val entradas = ed.cardsInGroup(grupo)
            if (entradas.isEmpty()) continue
            val filas = entradas.map { (carta, cantidad) ->
                val id = flat.size
                flat.add(carta)
                Fila(id, DeckLoader.retratarCarta(carta), cantidad, ed.roomFor(carta) > 0, esFavorita(carta),
                    foil = carta.isFoil, falta = ed.missingOf(carta), portada = ed.isCover(carta),
                    gameChanger = ed.isGameChanger(carta), ilegal = carta.name in ilegales)
            }
            grupos.add(DeckEditor.groupLabel(grupo) to filas)
        }
        // Y los mazos aparte, Atracciones y Contraptions (decision 652): como un
        // grupo mas, al final.  Sus filas van en la misma lista que las del
        // principal, asi que el - / + y la ampliacion valen igual: el editor
        // del jar sabe en que mazo esta cada carta.
        for (seccion in DeckEditor.EXTRA_SECTIONS) {
            val entradas = runCatching { ed.extraCards(seccion) }.getOrDefault(emptyList())
            if (entradas.isEmpty()) continue
            val filas = entradas.map { e ->
                val id = flat.size
                flat.add(e.key)
                Fila(id, DeckLoader.retratarCarta(e.key), e.value, ed.roomFor(e.key) > 0, esFavorita(e.key),
                    foil = e.key.isFoil, falta = ed.missingOf(e.key))
            }
            // Esquemas y planos (decision 770): si aun no llegan al minimo, se
            // dice en la cabecera que mientras se juegan unos al azar.
            val aviso = runCatching { ed.extraSectionWarning(seccion) }.getOrNull()
            grupos.add((DeckEditor.extraSectionLabel(seccion) + (if (aviso != null) " · " + aviso else "")) to filas)
        }
        filasDelMazo = flat

        val banquillo = runCatching { ed.sideboardCards() }.getOrDefault(emptyList())
        filasDelBanquillo = banquillo.map { it.key }
        val filasBanquillo = banquillo.mapIndexed { i, e ->
            Fila(i, DeckLoader.retratarCarta(e.key), e.value, false, foil = e.key.isFoil,
                gameChanger = ed.isGameChanger(e.key), ilegal = e.key.name in ilegales)
        }

        return Retrato(
            nombreMazo = ed.name ?: "",
            comandantes = filasComandante,
            usaComandante = ed.usesCommander(),
            usaHechizoInsignia = runCatching { ed.usesSignatureSpell() }.getOrDefault(false),
            grupos = grupos,
            cartasPrincipal = ed.mainCount(),
            tierras = ed.landCount(),
            problema = ed.problem(),
            jugable = ed.isPlayable(),
            puedeGuardar = ed.blockingProblem() == null,
            bloqueado = ed.blockingProblem(),
            esNuevo = ed.savedAs == null,
            sinGuardar = ed.isDirty,
            curvaDeMana = ed.manaCurve().toList(),
            pipsDeColor = ed.colourPips().toList(),
            coloresDeTierras = runCatching { ed.landColours().toList() }.getOrDefault(emptyList()),
            costeMedio = ed.averageCmc(),
            puedeMontarSolo = ed.canAutoBuild(),
            puedeCompletar = runCatching { ed.canComplete() }.getOrDefault(false),
            esLimitado = runCatching { ed.format.poolInSideboard() }.getOrDefault(false),
            todoFoil = runCatching { ed.isAllFoil() }.getOrDefault(false),
            arteDeGolpe = ed.canSwapAllArt(),
            permiteReglasCasa = runCatching { ed.format.allowsHouseRules() }.getOrDefault(false),
            enlace = runCatching { if (ed.format.poolInSideboard()) null else ed.source() }.getOrNull(),
            reglasCasa = runCatching { ed.isHouseRules() }.getOrDefault(false),
            banquillo = filasBanquillo,
            banquilloSobra = runCatching { ed.sideboardOverflow() }.getOrDefault(0),
            tieneBanquillo = runCatching { ed.hasSideboard() }.getOrDefault(false),
            ordenes = Orden.entries.filter { o ->
                when (o) {
                    Orden.CANTIDAD -> ed.isLimited
                    Orden.PRECIO -> ed.hasPrices()
                    Orden.MAS_JUGADAS -> ed.usesCommander()
                    Orden.LO_ULTIMO -> ed.tracksAcquisition()
                    else -> true
                }
            },
            ordenesDelMazo = ed.deckSorts().mapNotNull { s -> Orden.entries.firstOrNull { it.sort == s } },
            ordenMazo = Orden.entries.firstOrNull { it.sort == ed.deckSort } ?: Orden.COSTE,
            mazoInvertido = ed.isDeckSortReversed,
            mundo = mundoDelFiltro(ed)?.let { forge.neo.quest.NeoQuest.worldLabel(it) },
            puedeVerTodas = ed.canShowAllCards(),
            verTodas = ed.showsAllCards(),
            faltan = ed.missingTotal(),
        )
    }

    /** Solo en el editor de la Quest; ver `NeoQuestWorlds.deckFilterWorld`. */
    private fun mundoDelFiltro(ed: DeckEditor): forge.gamemodes.quest.QuestWorld? =
        if (ed.format is forge.neo.quest.QuestDeckContext) runCatching { NeoQuestWorlds.deckFilterWorld() }.getOrNull() else null
}
