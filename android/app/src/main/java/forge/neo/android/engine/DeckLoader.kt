package forge.neo.android.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import forge.deck.Deck
import forge.item.PaperCard
import forge.model.FModel
import forge.neo.android.ui.CardBrief
import forge.neo.match.NeoFormat

/**
 * LOS MAZOS, LEIDOS DEL MOTOR Y CONVERTIDOS EN ALGO QUE COMPOSE PUEDA PINTAR.
 *
 * La conversion no es ceremonia.  Tiene un motivo concreto de cada lado:
 *
 * - HACIA LA INTERFAZ: lo que sale de aqui es inmutable y no arrastra ni una
 *   clase del motor, asi que la pantalla se puede mirar en una vista previa de
 *   Compose sin arrancar Forge, que son 19 segundos por cada cambio de color.
 *
 * - HACIA EL MOTOR: leer un Deck toca ficheros y CardRules, y eso NO puede
 *   pasar en el hilo de interfaz.  Aqui se hace entero en el hilo del motor y
 *   lo que cruza es una lista ya hecha.
 *
 * Lo que NO se hace, y es la regla de la seccion 8 del las notas de diseño: duplicar el
 * estado del motor.  El Deck de verdad se queda donde estaba; aqui solo viaja
 * su retrato y una clave para volver a encontrarlo cuando toque jugar.
 */
object DeckLoader {

    /** De donde sale un mazo.  Cambia como se presenta, no que se puede hacer. */
    enum class Origen { MIO, PRECON }

    /**
     * El retrato de un mazo.
     *
     * @param clave con que se recupera el Deck de verdad.  Lleva el origen
     *   dentro porque los nombres se repiten: hay precons y mazos propios que
     *   se llaman igual, y sin el prefijo se elegiria el que no es.
     */
    data class DeckBrief(
        val clave: String,
        val nombre: String,
        val origen: Origen,
        /** Reglas de la casa (decision 470): se ensenya en la baldosa. */
        val reglasCasa: Boolean = false,
        val comandante: CardBrief?,
        val colores: Int,
        val cartas: Int,
        /** "TDC 2025", sacado de los corchetes del nombre.  Puede ir vacio. */
        val edicion: String,
        /**
         * La coleccion en la que vive, o null si esta suelto en "Mis mazos".
         * Ver `forge.neo.deck.DeckCollections` (escritorio, 27-09-2026).
         */
        val coleccion: String? = null,
        /**
         * La epoca del mazo (decision 325): el codigo de su expansion
         * (`forge.neo.deck.DeckEra`), solo en las listas de construido.
         */
        val era: String? = null,
        /** "Core Set 2019 (M19)", para el selector. */
        val eraNombre: String? = null,
        /** La fecha de esa expansion, para ordenar el selector de la mas nueva a la mas vieja. */
        val eraFecha: Long = 0L,
        /**
         * El bracket de Commander CALCULADO por Forge (decision 703,
         * `forge.neo.deck.DeckBracket`), 0 fuera de Commander.  El que pongas
         * tu se lee aparte, en el momento ([nombreMazo]), porque cambia.
         */
        val bracket: Int = 0,
        /** El nombre del mazo tal cual (con corchetes): la marca de bracket va por el. */
        val nombreMazo: String = "",
    )

    /**
     * Si la lista cargada admite filtrar por formato y por expansion
     * (`DeckEra.appliesTo`: construido de 60).  Estado de Compose: solo se
     * escribe en el hilo de interfaz.
     */
    var conEpocas by mutableStateOf(false)
        private set

    /**
     * Las claves de los mazos cargados cuyas cartas son legales en ese
     * formato (decision 325).  Se calcula al elegir el formato, no al cargar:
     * nueve formatos por cientos de mazos serian segundos en un movil.
     */
    fun legalesEn(formato: NeoFormat, onListo: (Set<String>) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching {
                porClave.filter { (_, deck) -> forge.neo.deck.DeckEra.legalIn(deck, formato) }.keys.toSet()
            }.getOrDefault(emptySet())
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /** El retrato con su epoca, si la lista la usa. */
    private fun conEpoca(retrato: DeckBrief, deck: Deck, usar: Boolean): DeckBrief {
        if (!usar) return retrato
        val era = runCatching { forge.neo.deck.DeckEra.eraOf(deck) }.getOrNull() ?: return retrato
        return retrato.copy(
            era = era.code,
            eraNombre = forge.neo.deck.DeckEra.label(era),
            eraFecha = era.date?.time ?: 0L,
        )
    }

    /**
     * LAS COLECCIONES DEL FORMATO, TAMBIEN LAS VACIAS.
     *
     * No se pueden sacar de la lista de mazos: una coleccion recien creada no
     * tiene ninguno y desapareceria justo cuando el jugador la acaba de crear.
     * Es estado de Compose y se escribe SOLO en el hilo de interfaz (runLater).
     */
    var colecciones by mutableStateOf<List<String>>(emptyList())
        private set

    /**
     * El indice para volver del retrato al Deck.  Se SUSTITUYE entero, nunca
     * se toca uno publicado (decision 787): lo monta el hilo del motor y lo
     * lee el de interfaz.
     */
    @Volatile
    private var porClave: Map<String, Deck> = emptyMap()

    /** El formato de los mazos cargados: para saber si un mazo vale de rival (decision 259). */
    @Volatile
    private var tipoCargado: forge.game.GameType? = null

    /**
     * El formato de la lista cargada (decision 703): el bracket de los mazos y
     * de los rivales al azar va por formato.  Lo lee la pantalla de mazos.
     */
    @Volatile
    var formatoCargado: NeoFormat? = null
        private set

    /**
     * Carga los mazos de UN FORMATO (los tuyos y los preconstruidos que traiga)
     * y contesta en el hilo de interfaz.
     *
     * Se llama al motor SIEMPRE por este camino, aunque parezca de sobra para
     * un simple listado: FModel.getDecks() construye el almacen la primera vez
     * que se le pregunta, y eso abre y parsea ficheros.  En el hilo principal
     * es un ANR de manual.
     *
     * No hay nada de Commander escrito aqui a proposito: `NeoFormat.decks()`
     * ya sabe de que carpeta sale cada formato (y si trae precons o no), y
     * `NeoFormat.isMine()` ya sabe distinguir lo tuyo de lo que trae Forge -
     * es la misma pregunta que se hacia dos veces a mano con `recoger()`.
     */
    fun cargarMazos(
        formato: NeoFormat,
        /**
         * TUS MAZOS ANTES QUE LOS DE FORGE (decision 787).  Si se pasa, se
         * llama con los tuyos (sueltos y colecciones) en cuanto estan, y luego
         * [onListo] con la lista entera.  Solo si tienes alguno.  Ver
         * [cargarMazosAhora].
         */
        onTuyos: ((List<DeckBrief>) -> Unit)? = null,
        onListo: (List<DeckBrief>) -> Unit,
    ) {
        NeoThreads.onEngine {
            val ordenados = cargarMazosAhora(formato,
                onTuyos?.let { aviso -> { tuyos: List<DeckBrief> -> NeoThreads.runLater { aviso(tuyos) } } })
            NeoThreads.runLater { onListo(ordenados) }
        }
    }

    /**
     * Lo mismo que [cargarMazos], pero SINCRONO: para cuando ya se esta en
     * el hilo del motor y hace falta la lista YA - por ejemplo, justo despues
     * de guardar un mazo importado o editado, que es el mismo hilo que lo
     * acaba de escribir.
     */
    /** Los mazos que no se podian leer y se acaban de apartar; la pantalla de mazos lo dice (decision 249). */
    var mazosApartados by androidx.compose.runtime.mutableStateOf<List<String>>(emptyList())

    fun cargarMazosAhora(
        formato: NeoFormat,
        /** Ver [cargarMazos].  Se llama EN EL HILO DEL MOTOR. */
        onTuyos: ((List<DeckBrief>) -> Unit)? = null,
    ): List<DeckBrief> {
        val fuera = ArrayList<DeckBrief>()
        // El indice se monta aparte y se publica entero (decision 787): el
        // hilo de interfaz lo lee (`mazosRivales`, `deckDe`) y no puede ver
        // uno a medio llenar.
        val indice = HashMap<String, Deck>()
        tipoCargado = runCatching { formato.gameType }.getOrNull()
        formatoCargado = formato

        val todos = formato.decks()
        val epocas = runCatching { forge.neo.deck.DeckEra.appliesTo(formato) }.getOrDefault(false)
        NeoThreads.runLater { conEpocas = epocas }
        // Un .dck que Forge no sabe leer tumbaba la carpeta entera: el jar lo
        // aparta (BrokenDecks, a .dck.roto) y aqui se avisa (decision 249).
        val rotos = runCatching { forge.neo.deck.BrokenDecks.takePending() }.getOrDefault(emptyList())
        if (rotos.isNotEmpty()) NeoThreads.runLater { mazosApartados = rotos }

        // TUS MAZOS PRIMERO, LOS DE FORGE DESPUES (decision 787, Discord
        // 11-12-2026: *"hold off on loading all of Forge's decks if I've
        // already set the filter to my decks"*).  Lo caro no es leerlos sino
        // retratarlos: Forge guarda las cartas de cada mazo sin resolver y las
        // resuelve la primera vez que alguien mira dentro (`Deck.
        // loadDeferredSections`, sin hilos de por medio).  Medido en el
        // emulador: 4 tuyos en 0,65 s y los 184 de Commander en 4,2 s, solo la
        // primera vez de cada sesion.  El orden final no cambia: la lista se
        // ordena igual al final, y dentro de cada grupo se respeta el de
        // `decks()`.
        val (tuyos, deForge) = todos.partition { esTuyo(formato, it) }

        // Un mazo, a la lista y al indice.  Un mazo roto no puede tumbar el
        // listado entero.  Pasa de verdad: un fichero a medio guardar, o una
        // carta que ya no existe tras actualizar el motor.  Se salta ese y
        // siguen los demas.
        fun meter(deck: Deck, origen: Origen, coleccion: String?) {
            runCatching { conEpoca(retratar(deck, origen, coleccion), deck, epocas) }
                .onSuccess { retrato ->
                    // DOS BALDOSAS CON LA MISMA CLAVE TUMBAN LA APLICACION: la
                    // rejilla de mazos es perezosa y Compose no admite claves
                    // repetidas ("Key ... was already used").  Si a pesar de
                    // `esTuyo` se repite una, se queda la primera.
                    if (indice.containsKey(retrato.clave)) {
                        android.util.Log.w("DeckLoader", "clave repetida, se salta: " + retrato.clave)
                        return@onSuccess
                    }
                    indice[retrato.clave] = deck
                    fuera += retrato
                }
                .onFailure { t ->
                    android.util.Log.w("DeckLoader", "mazo ilegible: " + deck.name, t)
                }
        }

        for (deck in tuyos) meter(deck, Origen.MIO, null)

        // LAS COLECCIONES: subcarpetas de la del formato, con las MISMAS clases
        // del escritorio (seccion 2.2: se referencia, no se copia).  Son mazos
        // tuyos, asi que van como MIO, y la clave lleva la coleccion dentro
        // porque el mismo nombre puede estar suelto y en una coleccion.
        val nombres = if (forge.neo.deck.DeckCollections.isSupported(formato)) {
            forge.neo.deck.DeckCollections.list(formato)
        } else emptyList()
        for (col in nombres) {
            for (deck in forge.neo.deck.DeckCollections.decks(formato, col)) meter(deck, Origen.MIO, col)
        }
        NeoThreads.runLater { colecciones = nombres }

        // Los tuyos ya estan: se ensenyan, si hay alguno y quedan los de Forge
        // por retratar.  El indice que se publica es una copia: el de verdad se
        // sigue llenando.
        if (onTuyos != null && fuera.isNotEmpty() && deForge.isNotEmpty()) {
            porClave = HashMap(indice)
            onTuyos(ordenar(fuera))
        }

        for (deck in deForge) meter(deck, Origen.PRECON, null)

        porClave = indice
        return ordenar(fuera)
    }

    private fun ordenar(lista: List<DeckBrief>): List<DeckBrief> =
        lista.sortedWith(compareBy({ it.origen.ordinal }, { it.nombre.lowercase() }))

    /**
     * SI ESTE MAZO ES TUYO, mirando el MAZO y no solo su nombre.
     *
     * `NeoFormat.isMine` pregunta por el nombre a tu carpeta, y eso no basta:
     * un mazo tuyo que se llama igual que un preconstruido ("Abzan Armor [TDC]
     * [2025]", guardado tal cual al retocar el precon) hacia que los DOS
     * salieran como tuyos, con la misma clave, y la aplicacion se cerraba al
     * abrir la lista de Commander (visto en el emulador el 02-10-2026).  Tuyo
     * es el que esta guardado en tu carpeta; el otro, con el mismo nombre, es
     * el de Forge.
     */
    private fun esTuyo(formato: NeoFormat, deck: Deck): Boolean {
        if (!formato.isMine(deck)) return false
        // Draft y sellado no viven en `storage()`: ahi manda `isMine` tal cual.
        if (formato == NeoFormat.DRAFT || formato == NeoFormat.SELLADO) return true
        val guardado = runCatching { formato.storage().get(deck.name) }.getOrNull() ?: return true
        return guardado === deck
    }

    /** El Deck de verdad, para montar la partida.  null si ya no existe. */
    fun deckDe(clave: String): Deck? = porClave[clave]

    /**
     * Un mazo cualquiera que no sea el de [clave].  Para el rival.
     *
     * Al azar y no "el siguiente de la lista": con el siguiente, mirar dos
     * partidas seguidas del mismo mazo enfrentaria siempre a la misma pareja, y
     * lo que se quiere de una partida de prueba es que salgan cartas distintas.
     *
     * Devuelve null solo si no hay un segundo mazo, que es un caso real - el
     * dispositivo sin  res/quest  - y por eso quien llama tiene que decirlo.
     */
    /**
     * LOS MAZOS DE LOS RIVALES de una partida a varios.
     *
     * @param mio la clave del mazo del jugador, para no repetirlo
     * @param elegidos uno por rival; **null = "el que sea"**, y entonces lo
     *   sortea esta funcion.  Es la misma forma que usa el escritorio
     *   (`HomeScreen.resolvedOpponentDecks`): un hueco a null significa
     *   aleatorio, asi que la pantalla no tiene que decidir nada.
     *
     * Los sorteados **no se repiten entre si**: tres rivales con el mismo mazo
     * son una partida rarisima y casi siempre un error.  Si no hay mazos
     * suficientes se repite, que es mejor que devolver menos rivales de los que
     * el jugador pidio.
     */
    /**
     * "AL AZAR DE UNA COLECCION" (decision 175): la clave de un rival que se
     * sortea solo entre los mazos de esa coleccion.  Pedido en itch.io: se
     * podia al azar entre todos, pero no entre los de una coleccion propia.
     */
    const val PREFIJO_AZAR_COLECCION = "azar-coleccion:"

    fun claveAzarDe(coleccion: String): String = PREFIJO_AZAR_COLECCION + coleccion

    fun coleccionDeAzar(clave: String?): String? =
        clave?.takeIf { it.startsWith(PREFIJO_AZAR_COLECCION) }?.substring(PREFIJO_AZAR_COLECCION.length)

    /**
     * "AL AZAR DE MIS MAZOS / DE LOS DE FORGE" (decision 270, Discord: *"limit
     * the pool of random AI decks to just a specific group? Like only in X
     * folder"*).  Las mismas listas que tu propio azar (decision 222,
     * `poolAlAzar`): "mine" son todos los tuyos, sueltos y en colecciones;
     * "stock", los del motor.
     */
    const val PREFIJO_AZAR_LISTA = "azar-lista:"

    fun claveAzarDeLista(lista: String): String = PREFIJO_AZAR_LISTA + lista

    fun listaDeAzar(clave: String?): String? =
        clave?.takeIf { it.startsWith(PREFIJO_AZAR_LISTA) }?.substring(PREFIJO_AZAR_LISTA.length)

    /** Si la clave de un rival es un "al azar de..." y no un mazo concreto ni el azar de todos. */
    fun esAzarAcotado(clave: String?): Boolean = coleccionDeAzar(clave) != null || listaDeAzar(clave) != null

    /**
     * "UNO NUEVO EN CADA PARTIDA" (decision 597, Discord: *"Random AI commander
     * deck: at this time you click random and it will display a deck name
     * instead of generating a deck on game start"*).  Una lista mas del azar,
     * pero sin mazos detras: el rival juega un mazo que el generador de Forge
     * monta **al empezar la partida** (un comandante al azar y su mazo, sacado
     * de mazos reales: `NeoLobby.generateDeck`, el "Generame uno" de la sala).
     * No se guarda en ningun sitio.  Solo en los formatos con comandante.
     */
    const val LISTA_GENERADA = "gen"

    fun esGenerado(clave: String?): Boolean = listaDeAzar(clave) == LISTA_GENERADA

    /**
     * Los mazos de los rivales con [LISTA_GENERADA], por su posicion.  Lee el
     * catalogo entero: **en el hilo del motor**, nunca en el de interfaz (son
     * unos segundos por mazo en un movil).  Los que no salen se quedan fuera, y
     * [mazosRivales] les sortea uno de los de siempre.
     */
    fun generarRivales(formato: forge.neo.match.NeoFormat, elegidos: List<String?>): Map<Int, Deck> =
        elegidos.indices.filter { esGenerado(elegidos[it]) }.mapNotNull { i ->
            forge.neo.net.NeoLobby.generateDeck(formato)?.let { i to it }
        }.toMap()

    /** Si ese mazo (por su clave) entra en esa lista: "mine" o "stock". */
    private fun enLista(clave: String, lista: String): Boolean = when (lista) {
        "mine" -> clave.startsWith(Origen.MIO.name + "/") || clave.startsWith(PREFIJO_COLECCION)
        "stock" -> clave.startsWith(Origen.PRECON.name + "/")
        else -> true
    }

    fun mazosRivales(
        mio: String,
        elegidos: List<String?>,
        /** Los ya generados por [generarRivales], por posicion. */
        generados: Map<Int, Deck> = emptyMap(),
    ): List<Deck> {
        // RIVALES MODERNOS, si el ajuste lo pide.
        //
        // La bolsa lleva TODOS los mazos siempre: lo unico que cambia es el
        // orden en que salen.  Y el motivo esta medido en el escritorio: de los
        // 505 preconstruidos de Estandar que trae Forge, 392 son de antes de
        // 2018, asi que un sorteo plano saca casi siempre un rival de hace
        // veinte anyos y con escaneos que a tamanyo de mesa no se leen.
        //
        // `DeckAge` es Java puro del escritorio y se referencia tal cual.
        // Menos los que has marcado para que no les toquen (decision 867,
        // `RivalDecks` del escritorio).  Sin ninguno marcado, la misma lista.
        val todos = forge.neo.deck.RivalDecks.allowedOrAll(formatoCargado,
            porClave.entries.filter { it.key != mio }.map { it.value }).orEmpty()
        val libres = runCatching {
            if (forge.neo.NeoSettings.getBool(forge.neo.NeoSettings.MODERN_RIVALS, true)) {
                forge.neo.deck.DeckAge.shuffleFavouringModern(todos, java.util.Random())
            } else {
                todos.shuffled()
            }
        }.getOrDefault(todos.shuffled())
        // POR BRACKET, si lo has pedido (decision 703): los que encajan con el
        // tuyo, delante.  Ordena, no filtra: nadie se queda sin mazo.
        val miMazo = porClave[mio]
        fun porBracket(lista: List<Deck>): List<Deck> = runCatching {
            forge.neo.deck.DeckBracket.rivalsFirst(formatoCargado, lista, miMazo)
        }.getOrDefault(lista)
        val libresOrdenados = porBracket(libres)
        val usados = HashSet<String>()
        var siguiente = 0
        // Los que no son legales (un mazo tuyo a medio hacer, sin tierras),
        // detras: solo salen si no queda otro (decision 259, `RivalDecks` del
        // escritorio).
        //
        // ⚠️ LA LEGALIDAD, SOLO DE LOS QUE VAN SALIENDO (decision 270).  Antes
        // se comprobaba la bolsa entera (`readyFirst`: los ~178 de Commander,
        // uno por uno con el motor) y esto corre en el hilo principal; con un
        // rival "al azar de Los de Forge" se hacia dos veces y el emulador
        // pasaba de cinco segundos: Android sacaba "NeoForge no responde".  Se
        // mira en el orden del sorteo y se para en el primero que vale, que da
        // lo mismo que `readyFirst` y luego el primero libre.
        // Es `RivalDecks.firstFree` del escritorio, por el jar.
        val listoYa = java.util.IdentityHashMap<Deck, Boolean>()
        fun listo(d: Deck): Boolean = listoYa.getOrPut(d) { forge.neo.deck.RivalDecks.ready(d, tipoCargado) }
        fun primeroLibre(lista: List<Deck>): Deck? =
            forge.neo.deck.RivalDecks.firstFree(lista, tipoCargado, usados, listoYa)
        // El tuyo y los elegidos a mano ya estan en la mesa: el azar no los
        // repite, ni por nombre ni por comandante (decision 951).
        forge.neo.deck.RivalDecks.take(usados, miMazo)
        elegidos.forEach { c -> forge.neo.deck.RivalDecks.take(usados, c?.let { porClave[it] }) }
        generados.values.forEach { forge.neo.deck.RivalDecks.take(usados, it) }
        return elegidos.mapIndexed { i, clave ->
            // Uno nuevo, generado para esta partida (decision 597).  Si el
            // generador no pudo, sigue abajo como un "al azar" de todos.
            generados[i]?.let { return@mapIndexed it }
            val aMano = clave?.let { porClave[it] }
            if (aMano != null) {
                // EL ESPEJO (decision 786): tu propio mazo, elegido a mano para
                // un rival.  Se le da una COPIA para que los dos asientos no
                // compartan el mismo objeto (el comandante elegido, el
                // banquillo de un al mejor de 3).  Al azar no sale nunca.
                if (clave == mio) {
                    runCatching { aMano.copyTo(aMano.name) as Deck }.getOrNull()?.let { return@mapIndexed it }
                }
                return@mapIndexed aMano
            }
            // Al azar, pero dentro de una coleccion o de una lista (tus mazos,
            // los de Forge: decision 270).  Si se ha quedado vacia, cae al azar
            // de siempre.
            val coleccion = coleccionDeAzar(clave)
            val lista = listaDeAzar(clave)
            if (coleccion != null || lista != null) {
                val dentro = porClave.entries
                    .filter {
                        it.key != mio &&
                            (if (coleccion != null) coleccionDeClave(it.key) == coleccion else enLista(it.key, lista!!))
                    }
                    .map { it.value }
                    // Con todos marcados se queda vacia y cae al azar de siempre.
                    .let { forge.neo.deck.RivalDecks.allowed(formatoCargado, it).orEmpty() }
                // Los de Forge, como el azar de siempre: los modernos antes si
                // el ajuste lo pide.  Los tuyos, tal cual.
                val deLaColeccion = if (lista == "stock" && runCatching {
                        forge.neo.NeoSettings.getBool(forge.neo.NeoSettings.MODERN_RIVALS, true)
                    }.getOrDefault(true)) {
                    forge.neo.deck.DeckAge.shuffleFavouringModern(dentro, java.util.Random())
                } else {
                    dentro.shuffled()
                }
                if (deLaColeccion.isNotEmpty()) {
                    return@mapIndexed primeroLibre(porBracket(deLaColeccion))
                        ?: deLaColeccion.firstOrNull { listo(it) } ?: deLaColeccion.first()
                }
            }
            // El primero de la bolsa que no se haya usado ya (y que valga).
            var pick = primeroLibre(libresOrdenados)
            if (pick == null && libres.isNotEmpty()) {
                // Mas rivales que mazos: se repite, de los que valen.  Solo
                // aqui se mira la bolsa entera, y es un caso rarisimo.
                val listos = libres.filter { listo(it) }.ifEmpty { libres }
                pick = listos[siguiente++ % listos.size]
            }
            pick ?: porClave[mio]!!
        }
    }

    fun otroMazoQue(clave: String): Deck? =
        porClave.entries.filter { it.key != clave }.randomOrNull()?.value

    /** La clave de un mazo de una coleccion.  Ver [DeckBrief.clave]. */
    fun claveEnColeccion(coleccion: String, nombre: String): String =
        PREFIJO_COLECCION + coleccion + "/" + nombre

    /** La coleccion que lleva dentro una clave, o null si no es de ninguna. */
    fun coleccionDeClave(clave: String): String? {
        if (!clave.startsWith(PREFIJO_COLECCION)) return null
        val resto = clave.substring(PREFIJO_COLECCION.length)
        val barra = resto.indexOf('/')
        return if (barra <= 0) null else resto.substring(0, barra)
    }

    private const val PREFIJO_COLECCION = "COL/"

    private fun retratar(deck: Deck, origen: Origen, coleccion: String? = null): DeckBrief {
        val comandantes = deck.commanders
        val cara: PaperCard? = comandantes.firstOrNull() ?: primeraCarta(deck)

        // La identidad se saca del comandante y NO del mazo entero, y no es un
        // atajo: en Commander la identidad del comandante es la regla que
        // decide que puede entrar en el mazo.  Es LA propiedad del mazo.
        var mascara = 0
        for (c in comandantes) {
            mascara = mascara or c.rules.colorIdentity.color.toInt()
        }
        // SIN COMANDANTE (Estandar, Brawl a medias...), LOS COLORES DE SUS CARTAS
        // menos las tierras (una dual no hace bicolor un mazo), como el
        // escritorio (HomeScreen.coloursOf).  Antes salia el color de la
        // portada, y un mazo de cuatro colores con portada verde decia verde
        // (decision 530; Discord, 27-10-2026: *"the key card on the cover can't
        // include all the colors of the deck"*).
        if (comandantes.isEmpty()) {
            runCatching {
                for ((carta, _) in deck.main) {
                    if (!carta.rules.type.isLand) mascara = mascara or carta.rules.color.color.toInt()
                }
            }
            if (mascara == 0 && cara != null) mascara = cara.rules.colorIdentity.color.toInt()
        }

        return DeckBrief(
            clave = if (coleccion != null) claveEnColeccion(coleccion, deck.name)
                else origen.name + "/" + deck.name,
            nombre = sinCorchetes(deck.name),
            origen = origen,
            reglasCasa = forge.neo.deck.HouseRules.isOn(deck),
            comandante = cara?.let { retratarCarta(it) },
            colores = mascara,
            // EL MAZO ENTERO, con la zona de mando: en Commander son 100, que
            // es como las cuenta el jugador (itch.io, 09-10-2026: "99" parecia
            // un mazo al que le faltaba una).  El editor dice "99 + comandante".
            cartas = deck.main.countAll() +
                (if (deck.has(forge.deck.DeckSection.Commander)) deck.get(forge.deck.DeckSection.Commander).countAll() else 0),
            edicion = corchetes(deck.name),
            coleccion = coleccion,
            bracket = if (runCatching { forge.neo.deck.DeckBracket.appliesTo(formatoCargado) }.getOrDefault(false))
                runCatching { forge.neo.deck.DeckBracket.calculated(deck) }.getOrDefault(0) else 0,
            nombreMazo = deck.name.orEmpty(),
        )
    }

    /** El porque del bracket calculado de un mazo, por su clave (decision 703). */
    fun explicacionDeBracket(clave: String): String =
        porClave[clave]?.let { runCatching { forge.neo.deck.DeckBracket.explanation(it) }.getOrDefault("") }.orEmpty()

    // Los 173 preconstruidos se llaman "Abzan Armor [TDC] [2025]".  Los
    // corchetes son la edicion y el anyo, y en una rejilla ocupan la mitad del
    // renglon para decir algo que casi nunca se mira - pero que a veces SI se
    // mira ("el Mardu de 2021, no el de 2018"), asi que no se tiran: se bajan
    // a su propia linea, en pequenyo.
    //
    // La clave se calcula con el nombre ENTERO, no con este: es lo que
    // identifica el fichero, y dos precons del mismo mazo en anyos distintos
    // dejarian de distinguirse.
    private val CORCHETE = Regex("""\s*\[([^\]]*)\]""")

    private fun sinCorchetes(nombre: String): String =
        CORCHETE.replace(nombre, "").trim()

    private fun corchetes(nombre: String): String =
        CORCHETE.findAll(nombre).joinToString(" ") { it.groupValues[1] }

    /** La portada elegida (decision 466, `DeckCover`) o, si no hay, la primera. */
    /**
     * Una carta YA HECHA (una ficha de `forge.neo.card.CardTokens`) a CardBrief:
     * nombre, coste, tipo, fuerza y la clave de su imagen (decision 468).
     */
    fun retratarVista(c: forge.game.card.CardView): CardBrief {
        val st = c.currentState
        val esCriatura = st?.type?.isCreature == true
        return CardBrief(
            nombre = runCatching { forge.neo.card.CardText.nameOf(st) }.getOrDefault(st?.name.orEmpty()),
            coste = st?.manaCost?.toString().orEmpty(),
            tipo = runCatching { forge.neo.card.CardText.typeOf(st) }.getOrDefault(st?.type?.toString().orEmpty()),
            colores = st?.colors?.color?.toInt() ?: 0,
            poder = if (esCriatura) st!!.power.toString() else "",
            resistencia = if (esCriatura) st!!.toughness.toString() else "",
            texto = runCatching { forge.neo.card.CardText.rulesOf(st).ifBlank { c.text.orEmpty() } }.getOrDefault(""),
            imageKey = st?.getImageKey(null).orEmpty(),
        )
    }

    /** Las fichas que crea una carta, por la clave de su imagen; vacio en una ficha o si no crea ninguna. */
    fun fichasQueCrea(imageKey: String): List<CardBrief> = runCatching {
        if (!imageKey.startsWith(forge.ImageKeys.CARD_PREFIX)) return emptyList()
        val pc = forge.util.ImageUtil.getPaperCardFromImageKey(imageKey) ?: return emptyList()
        // Y sus emblemas (el Monarca, el Anillo...), decision 864.
        (forge.neo.card.CardTokens.of(pc) + forge.neo.card.CardTokens.emblemsOf(pc, false)).map { retratarVista(it) }
    }.getOrDefault(emptyList())

    /**
     * El spellbook de una carta de Arena (Dragon Typhoon...), por la clave de su
     * imagen; vacio si no tiene (Discord, 11-11-2026).  `CardSpellbook`, del jar.
     */
    fun spellbookDe(imageKey: String): List<CardBrief> = runCatching {
        if (!imageKey.startsWith(forge.ImageKeys.CARD_PREFIX)) return emptyList()
        val pc = forge.util.ImageUtil.getPaperCardFromImageKey(imageKey) ?: return emptyList()
        forge.neo.card.CardSpellbook.of(pc).map { retratarVista(it) }
    }.getOrDefault(emptyList())

    private fun primeraCarta(deck: Deck): PaperCard? =
        forge.neo.deck.DeckCover.of(deck)

    /**
     * PaperCard -> CardBrief.  Lo unico que sabe de las dos capas a la vez.
     *
     * Publico a proposito: en cuanto haya mesa, todo lo que pinte una carta va
     * a pasar por aqui, y tener DOS conversiones (una para el listado y otra
     * para la mesa) es como se acaba viendo un tipo de linea distinto en cada
     * pantalla.
     */
    /**
     * Una FICHA a CardBrief: la carta de una mascota de la Quest en un nivel
     * (`PetArt.levelCard`, decision 352).  Su clave de imagen es la del token
     * (`t:petwolf_lvl1`), que `CardImages` sabe bajar.
     */
    fun retratarFicha(token: forge.item.PaperToken): CardBrief {
        val reglas = token.rules
        return CardBrief(
            nombre = token.name,
            tipo = reglas?.type?.toString().orEmpty(),
            colores = runCatching { reglas.colorIdentity.color.toInt() }.getOrDefault(0),
            poder = if (reglas?.type?.isCreature == true) reglas.power.orEmpty() else "",
            resistencia = if (reglas?.type?.isCreature == true) reglas.toughness.orEmpty() else "",
            texto = saltosDeLinea(reglas?.oracleText.orEmpty()),
            imageKey = runCatching { token.getImageKey(false).orEmpty() }.getOrDefault(""),
        )
    }

    /**
     * El texto de reglas con sus SALTOS DE LINEA de verdad (decision 620).  En
     * el script de la carta el Oracle va en una linea, con un `\n` escrito
     * (barra y ene) entre habilidad y habilidad, y la carta dibujada (la que no
     * tiene imagen) lo ensenyaba tal cual: *"Flying, first strike,
     * lifelink\nWhen Abigale enters..."*.  La traduccion trae lo mismo.
     */
    private fun saltosDeLinea(texto: String): String = texto.replace("\\n", "\n")

    fun retratarCarta(card: PaperCard): CardBrief {
        val reglas = card.rules
        return CardBrief(
            // EN EL IDIOMA DEL JUEGO (decision 438; Discord, 19-10-2026, en
            // chino: *"card name and rule texts doesn't work"*).  Fuera de la
            // partida salian siempre en ingles aunque Forge trae la traduccion
            // (`res/languages/cardnames-xx-XX.txt`).  Lo hace `CardText`, el
            // mismo del escritorio, que vuelve al ingles si falta una carta.
            nombre = runCatching { forge.neo.card.CardText.nameOf(card) }.getOrDefault(card.name),
            coste = reglas.manaCost?.toString().orEmpty(),
            tipo = runCatching { forge.neo.card.CardText.typeOf(card) }
                .getOrDefault(reglas.type?.toString().orEmpty()),
            colores = reglas.colorIdentity.color.toInt(),
            poder = if (reglas.type != null && reglas.type.isCreature) reglas.power.orEmpty() else "",
            resistencia = if (reglas.type != null && reglas.type.isCreature) reglas.toughness.orEmpty() else "",
            legendaria = reglas.type?.isLegendary ?: false,
            apaisada = forge.neo.card.Sideways.reads(reglas),
            texto = saltosDeLinea(runCatching { forge.util.CardTranslation.getTranslatedOracle(card.name) }.getOrNull()
                ?.takeIf { it.isNotBlank() } ?: reglas.oracleText.orEmpty()),
            // false = la cara de delante.  Es la clave de BUSQUEDA (c:Nombre|
            // EDICION|N), no la ruta del fichero; traducirla es cosa de
            // CardImages, que es el unico sitio que sabe hacerlo bien.
            imageKey = runCatching { card.getImageKey(false).orEmpty() }.getOrDefault(""),
            foil = card.isFoil,
            // La otra cara, para darle la vuelta al ampliarla (decision 216).
            // Las "Flip" de Kamigawa no: las dos mitades estan en la MISMA foto.
            imageKeyOtraCara = runCatching {
                val tipoDeCarta = reglas.splitType
                if (tipoDeCarta == forge.card.CardSplitType.Transform ||
                    tipoDeCarta == forge.card.CardSplitType.Modal ||
                    tipoDeCarta == forge.card.CardSplitType.Meld
                ) card.getImageKey(true).orEmpty() else ""
            }.getOrDefault(""),
            // DE QUE IMPRESION ES.  Solo se usa donde la impresion es la
            // eleccion (el selector de comandante de Ascenso): en una partida
            // la edicion no cambia ninguna jugada y no se pinta.
            edicion = runCatching { card.edition.orEmpty() }.getOrDefault(""),
            numero = runCatching { card.collectorNumber.orEmpty() }.getOrDefault(""),
            artista = runCatching { card.artist.orEmpty() }.getOrDefault(""),
        )
    }
}
