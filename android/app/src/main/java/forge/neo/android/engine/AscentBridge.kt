package forge.neo.android.engine

import android.util.Log
import forge.deck.Deck
import forge.item.PaperCard
import forge.neo.NeoText
import forge.neo.android.ui.CardBrief
import forge.neo.ascent.AscentBattle
import forge.neo.ascent.AscentDecks
import forge.neo.ascent.AscentEvent
import forge.neo.ascent.AscentMap
import forge.neo.ascent.AscentNode
import forge.neo.ascent.AscentPlanes
import forge.neo.ascent.AscentRelic
import forge.neo.ascent.AscentRelics
import forge.neo.ascent.AscentRewards
import forge.neo.ascent.AscentRun
import forge.neo.ascent.AscentSeedDeck
import forge.neo.ascent.AscentShop
import forge.neo.ascent.AscentSummary
import forge.neo.ascent.AscentUnlocks
import java.util.Random

/**
 * ASCENSO, VISTO DESDE COMPOSE.  Ver DECISIONES 31.
 *
 * Igual que `QuestBridge`: ni una regla del modo vive aqui.  Los tres actos, el
 * mapa determinista, la curva de dificultad, las 37 reliquias, los 24 eventos,
 * la tienda, los premios, los hitos y la escalera de Ascension estan escritos y
 * medidos en `forge.neo.ascent` del escritorio - **10.429 lineas, cero
 * JavaFX**, porque ese modo se disenyo desde el principio para poder recorrerse
 * entero sin abrir una ventana (`AscentCheck`).  Se referencia tal cual, regla
 * 2.2.
 *
 * Lo unico que anyade este fichero es el cruce de hilos y el retrato inmutable
 * (decision 12).
 *
 * ## La run vive en el motor, no aqui
 *
 * `AscentRun` es un objeto que se MUTA y que se guarda solo en cada cambio
 * (`neo.properties`).  Aqui se guarda una referencia para no releerla del disco
 * en cada toque, pero **la verdad esta siempre en el fichero**: si algo se
 * pierde, `AscentRun.current()` la reconstruye.
 */
object AscentBridge {

    private const val TAG = "NeoAscenso"

    /** La run en curso.  Solo se toca desde el hilo del motor. */
    private var run: AscentRun? = null

    // ==================================================================
    //  Retratos
    // ==================================================================

    data class ReliquiaBrief(
        val id: String,
        val nombre: String,
        val rareza: String,
        val texto: String,
        val carta: CardBrief?,
        /** Sus colores (mascara WUBRG de MagicColor), 0 si sale para todos (decision 749). */
        val colores: Int = 0,
    )

    data class NodoBrief(
        val fila: Int,
        val columna: Int,
        /** COMBAT, ELITE, REST, SHOP, TREASURE, EVENT, BOSS, MELEE (mesa de cuatro). */
        val tipo: String,
        val superado: Boolean,
        /** Si desde donde estas se puede entrar en el AHORA. */
        val accesible: Boolean,
        /** Donde estas plantado. */
        val actual: Boolean,
        /** Los nodos a los que lleva, como "fila,columna". */
        val siguientes: List<String>,
        /** El jefe de la mesa del final: tres jefes y tu (decision 539). */
        val mesaFinal: Boolean = false,
    ) {
        val clave: String get() = "" + fila + "," + columna
    }

    data class RunBrief(
        val commander: Boolean,
        val acto: Int,
        val actos: Int,
        /** El nivel del modo infinito (decision 229), o 0 si no lo es. */
        val infinito: Int = 0,
        val vida: Int,
        val vidaMaxima: Int,
        val creditos: Int,
        val ascension: Int,
        val nodosSuperados: Int,
        val reliquias: List<ReliquiaBrief>,
        val nombreMazo: String,
        val cartasEnMazo: Int,
        val comandante: CardBrief?,
        /**
         * Su pareja de mando (Partner, Background...), o null.  La zona de mando
         * la llevaba desde la decision 452, pero "Tu mazo" solo ensenyaba el
         * primero y parecia que faltaba (Discord, 28-10-2026).
         */
        val companero: CardBrief? = null,
        /** El acto esta ganado: el jefe ya cayo. */
        val actoGanado: Boolean,
        val completada: Boolean,
        /**
         * Con cuanta vida EMPIEZA un duelo ahora mismo.
         *
         * No es [vida]: desde el suelo del 50% (`AscentRun.fightLife`) ningun
         * combate arranca por debajo de la mitad del maximo.  La ficha de un
         * nodo tiene que prometer el duelo que se juega, no otro.
         */
        val vidaDeCombate: Int,
        /** Cuantas cartas se llevan de un premio: 1 en Estandar, 2 en Commander. */
        val cartasPorPremio: Int,
        /** De cuantas se elige. */
        val opcionesDePremio: Int,
        /** El sitio del acto (el plano), para la cabecera del mapa. */
        val plano: String,
        /** El codigo para compartir la run (decision 234), o null en runs de antes. */
        val codigo: String? = null,
    )

    data class MapaBrief(
        val acto: Int,
        val filas: Int,
        val columnas: Int,
        val nodos: List<NodoBrief>,
        /**
         * La semilla de la run.
         *
         * La necesita el DIBUJO, no la logica: el papel del pergamino y el
         * desvio de cada nodo salen de ella, y sin eso el mapa vuelve a ser una
         * cuadricula perfecta que delata la matriz de 12x7.  Con la semilla, un
         * mapa guardado vuelve exactamente igual.
         */
        val semilla: Long,
    )

    // ==================================================================
    //  Entrar al modo
    // ==================================================================

    /**
     * Deja el modo listo y dice si hay una run a medias.
     *
     * ⚠️ Lo primero de todo es `AscentRelics.install()`, y va **aqui** por el
     * principio 8: es el punto por el que pasan todos los caminos del modo.
     * Una reliquia sin registrar no revienta - devuelve null al pedir su carta
     * y la run se juega sin ella, **en silencio**, que es la peor forma de
     * fallar.
     */
    fun entrar(
        /**
         * SI ALGO REVIENTA (decision 649; Discord, 07-11-2026: *"ascent mode
         * stuck"* en "Registrando las reliquias...").  Lo de abajo corre en el
         * hilo del motor y `safe` se tragaba la excepcion: `onListo` no llegaba
         * nunca y la pantalla se quedaba ahi para siempre, sin decir nada.
         */
        onFallo: (Throwable) -> Unit = {},
        onListo: (RunBrief?, cuantasReliquias: Int, ganada: Boolean, cerradaAMedias: Boolean) -> Unit,
    ) {
        NeoThreads.onEngine {
          try {
            val cuantas = runCatching { AscentRelics.install() }.getOrElse {
                Log.e(TAG, "las reliquias no se han podido registrar", it)
                0
            }
            // Cuantas, al registro: es la forma de saber EN EL DISPOSITIVO si
            // el jar trae el catalogo de hoy.  Las reliquias llegan solas por
            // el jar (regla 2.2), y un jar viejo no falla - trae menos, y las
            // de color simplemente no salen.  81 el 23-09-2026 (decision 124).
            Log.i(TAG, "reliquias registradas: " + cuantas)
            if (Pruebas.sondaDeckgen != 0L) {
                runCatching { forge.neo.ascent.AscentDeckgenProbe.run(Pruebas.sondaDeckgen, 3) }
                    .onFailure { Log.e(TAG, "sonda del generador", it) }
            }
            run = runCatching { AscentRun.current() }.getOrNull()
            // EL CAMBIO DE ACTO, TAMBIEN ANTES DE LA PANTALLA DE CONTINUAR.
            //
            // A quien tenga una run atascada, esa pantalla le diria "acto 1" y
            // al continuar apareceria en el 2, que se lee como otro fallo.
            // `advance()` es idempotente, asi que volver a llamarlo desde
            // [volverAlMapa] no hace nada.
            val ganada = run?.let { r ->
                runCatching { r.advance() == AscentRun.Step.RUN_COMPLETED }.getOrDefault(false)
            } ?: false
            // LA APP SE CERRO CON UN COMBATE A MEDIAS: se repite, como en Slay
            // the Spire (decision 759; hasta entonces contaba como perdido, 545).
            // Salvo que el combate siga vivo en este proceso (la pantalla se ha
            // vuelto a montar, no se ha cerrado nada).
            if (!ganada && !AscentMatch.enMarcha() && !MatchHub.hayPartidaViva() &&
                runCatching { run?.wasInterrupted() == true }.getOrDefault(false)) {
                Log.i(TAG, "la app se cerro a mitad de un combate: se repite")
                runCatching { run?.clearFighting() }
            }
            val cerrada = false
            val brief = run?.let { retratar(it) }
            NeoThreads.runLater { onListo(brief, cuantas, ganada, cerrada) }
          } catch (e: Throwable) {
            Log.e(TAG, "no se ha podido entrar en Ascenso", e)
            NeoThreads.runLater { onFallo(e) }
          }
        }
    }

    // ⚠️ NO HAY UN `refrescar()` SUELTO, y no es un olvido: la vuelta al mapa
    // tiene que pasar SIEMPRE por [volverAlMapa], que es quien cambia de acto.
    // Un metodo que solo releyera el estado seria un segundo camino de vuelta
    // por el que el acto no avanzaria - o sea el fallo de origen otra vez.

    /** SOLO desde el hilo del motor. */
    private fun retratar(r: AscentRun): RunBrief {
        val mazo = runCatching { AscentDecks.load(r) }.getOrNull()
        val mando = runCatching {
            mazo?.takeIf { it.has(forge.deck.DeckSection.Commander) }
                ?.get(forge.deck.DeckSection.Commander)?.toFlatList().orEmpty()
        }.getOrDefault(emptyList())
        val comandante = mando.firstOrNull()
        val companero = mando.getOrNull(1)
        return RunBrief(
            commander = r.mode == AscentRun.Mode.COMMANDER,
            acto = r.act,
            actos = AscentRun.ACTS,
            infinito = runCatching { r.endlessLevel() }.getOrDefault(0),
            vida = r.life,
            vidaMaxima = r.maxLife,
            creditos = r.credits,
            ascension = r.ascension,
            nodosSuperados = r.cleared,
            // Una reliquia que no se deja leer no tumba la run entera (decision 649).
            reliquias = runCatching { r.relics().map { retratar(it) } }.getOrDefault(emptyList()),
            nombreMazo = r.deckName.orEmpty(),
            cartasEnMazo = runCatching { mazo?.main?.countAll() ?: 0 }.getOrDefault(0),
            comandante = comandante?.let { DeckLoader.retratarCarta(it) },
            companero = companero?.let { DeckLoader.retratarCarta(it) },
            actoGanado = runCatching { r.actCleared() }.getOrDefault(false),
            completada = runCatching { r.isCompleted }.getOrDefault(false),
            vidaDeCombate = runCatching { r.fightLife() }.getOrDefault(r.life),
            cartasPorPremio = runCatching { r.cardBatch() }.getOrDefault(1),
            opcionesDePremio = runCatching { AscentRewards.choices(r.mode) }.getOrDefault(3),
            plano = runCatching { AscentPlanes.current(r)?.name.orEmpty() }.getOrDefault(""),
            codigo = runCatching { r.code }.getOrNull(),
        )
    }

    /** SOLO desde el hilo del motor. */
    private fun retratar(relic: AscentRelic): ReliquiaBrief = ReliquiaBrief(
        id = relic.id,
        nombre = relic.cardName,
        rareza = relic.rarity.name,
        texto = relic.text.orEmpty(),
        carta = runCatching {
            AscentRelics.cardOf(relic)?.let { DeckLoader.retratarCarta(it) }
        }.getOrNull(),
        colores = relic.colors.toInt() and 0xFF,
    )

    // ==================================================================
    //  Montar una run
    // ==================================================================

    /** Hasta que Ascension se puede jugar hoy, y cuantas runs se llevan. */
    fun desbloqueos(onListo: (maxAscension: Int, tope: Int, victorias: Int, hitos: List<String>) -> Unit) {
        NeoThreads.onEngine {
            val max = runCatching { AscentUnlocks.maxAscension() }.getOrDefault(0)
            val victorias = runCatching { AscentUnlocks.wins() }.getOrDefault(0)
            val hitos = runCatching {
                AscentUnlocks.feats().map { NeoText.get(it.nameKey) }
            }.getOrDefault(emptyList())
            NeoThreads.runLater { onListo(max, AscentUnlocks.MAX, victorias, hitos) }
        }
    }

    /**
     * QUE ENDURECE CADA NIVEL DE ASCENSION, escrito para el jugador.
     *
     * **Sale del motor, no de aqui.**  Hasta ahora esta pantalla llevaba las
     * diez frases escritas a mano, y ya habian mentido: decia *"el descanso
     * cura menos (20% en vez de 30%)"* cuando el escritorio cambio la formula
     * del nivel 2 a *"la mitad de lo que te falta"* - o sea que la run salia
     * distinta de lo que la pantalla prometia, **sin dar ningun error**.  Con
     * `AscentUnlocks.effectKeysUpTo` la frase vive donde vive el efecto, esta
     * en los diez idiomas y la vigila el comprobador del escritorio.
     *
     * Se devuelven **los diez**, en orden, y la pantalla ensenya los N
     * primeros: los niveles se apilan (`ascension >= N` en cada sitio que los
     * mira), asi que elegir el 5 mete cinco cambios de reglas y hay que decir
     * los cinco.  Se piden una vez y no en cada toque del +/-: son texto fijo.
     */
    fun efectosDeAscension(onListo: (List<String>) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching {
                AscentUnlocks.effectKeysUpTo(AscentUnlocks.MAX).map { NeoText.get(it) }
            }.getOrDefault(emptyList())
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /** Los comandantes elegibles para una run de Commander. */
    private var comandantes: List<PaperCard> = emptyList()

    /** De que pozo salio [comandantes]: el de la run o todos (la Quest). */
    private var comandantesDe: forge.neo.ascent.AscentPool? = null

    /**
     * DE QUE EXPANSIONES SALEN LAS CARTAS DE LA PROXIMA RUN (decision 200).
     *
     * Pedido en Discord el 02-10-2026: *"restrict ... to a certain edition or
     * card sets (e.g. 4th ed and earlier)"*.  Todo lo de verdad vive en el
     * escritorio (`forge.neo.ascent.AscentPool`, por el jar): que cartas
     * entran, los rivales convertidos, los premios y el arte de esas
     * expansiones.  Aqui solo se recuerda lo elegido.  De fabrica, todas.
     */
    private var pozo: forge.neo.ascent.AscentPool = forge.neo.ascent.AscentPool.ALL

    /** Una expansion para el selector: su codigo y como se lee. */
    data class Expansion(
        val codigo: String,
        val nombre: String,
        /** Si es de Alchemy (`AscentPool.isAlchemy`): la Quest nueva las ofrece con su casilla (decision 755). */
        val alchemy: Boolean = false,
    )

    /**
     * Lo que deja el pozo elegido.  Los motivos por los que no se puede jugar
     * vienen ya traducidos del escritorio (`ascent.pool.problem.*`).
     */
    data class InfoPozo(
        val cartas: Int,
        val comandantes: Int,
        val problemaEstandar: String?,
        val problemaCommander: String?,
    )

    /**
     * Las expansiones que se pueden elegir, de la mas vieja a la mas nueva.
     * Con [conUn], tambien las de broma (Un-sets): solo para anyadirlas una a
     * una a un bloque (decision 741, `AscentPool.pickableEditions`).
     */
    fun expansiones(conUn: Boolean = false, conAlchemy: Boolean = false, onListo: (List<Expansion>) -> Unit) {
        NeoThreads.onEngine {
            val anyo = java.text.SimpleDateFormat("yyyy", java.util.Locale.ROOT)
            val fuera = runCatching {
                forge.neo.ascent.AscentPool.editions(conUn, conAlchemy).map { ed ->
                    Expansion(ed.code, ed.name + " (" + ed.code + ")" +
                        (ed.date?.let { "  \u00b7  " + anyo.format(it) } ?: ""),
                        forge.neo.ascent.AscentPool.isAlchemy(ed))
                }
            }.getOrDefault(emptyList())
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /**
     * Pone el pozo de la proxima run ("" = todas, "range:LEA:4ED", "set:LEG")
     * y rehace los comandantes con el.  null = todas.
     */
    fun ponerPozo(spec: String, onListo: (InfoPozo?) -> Unit) {
        NeoThreads.onEngine {
            pozo = forge.neo.ascent.AscentPool.parse(spec)
            usarComandantesDe(pozo)
            val p = pozo
            val info = if (p.isAll) null else runCatching {
                InfoPozo(
                    p.spellCount(), p.commanderCount(),
                    p.problem(AscentRun.Mode.STANDARD)?.let { NeoText.get(it, forge.neo.ascent.AscentPool.MIN_CARDS) },
                    p.problem(AscentRun.Mode.COMMANDER)?.let { NeoText.get(it, forge.neo.ascent.AscentPool.MIN_CARDS) },
                )
            }.getOrNull()
            NeoThreads.runLater { onListo(info) }
        }
    }

    /**
     * UNA EXPANSION AL AZAR que de para una run (decision 269, Discord: *"a
     * random set selection button? It could be chaotic, but it would definitely
     * be fun"*).  La elige `AscentPool.randomSet` del jar, el mismo que el
     * escritorio; en el hilo del motor porque mira las cartas.
     *
     * @param evitar la que ya estaba, para que otro toque cambie
     */
    fun expansionAlAzar(commander: Boolean, evitar: String?, onListo: (String?) -> Unit) {
        NeoThreads.onEngine {
            val codigo = runCatching {
                forge.neo.ascent.AscentPool.randomSet(
                    if (commander) AscentRun.Mode.COMMANDER else AscentRun.Mode.STANDARD,
                    java.util.Random(), evitar,
                )
            }.getOrNull()
            NeoThreads.runLater { onListo(codigo) }
        }
    }

    /**
     * VARIAS EXPANSIONES AL AZAR para la Quest nueva (decision 678, itch.io:
     * *"a button to pick an X number of random sets? Like 5 or 10"*).  Las
     * elige `AscentPool.randomSets` del jar, igual que el escritorio.
     */
    fun expansionesAlAzar(cuantas: Int, onListo: (List<String>) -> Unit) {
        NeoThreads.onEngine {
            val codigos = runCatching {
                forge.neo.ascent.AscentPool.randomSets(cuantas, java.util.Random())
            }.getOrDefault(emptyList())
            NeoThreads.runLater { onListo(codigos) }
        }
    }

    /** Los de [comandantesDe], sin las cartas creadas. */
    private var deFabrica: List<PaperCard> = emptyList()

    /**
     * Solo desde el hilo del motor.
     *
     * @param conMias la Quest, no Ascenso: con «que salgan en todos lados», tus leyendas creadas
     *   delante (`CustomEverywhere.withCommanders`, por el jar; decision 952)
     */
    private fun usarComandantesDe(p: forge.neo.ascent.AscentPool, conMias: Boolean = false) {
        if (deFabrica.isEmpty() || comandantesDe != p) {
            deFabrica = runCatching { AscentSeedDeck.commanderPool(p) }.getOrDefault(emptyList())
            comandantesDe = p
        }
        comandantes = if (conMias) forge.neo.custom.CustomEverywhere.withCommanders(deFabrica) else deFabrica
    }

    /**
     * LOS COMPANEROS POSIBLES del comandante [indice] (decision 452, Discord:
     * *"is there a way to select a partner/background on ascent?"*): Partner,
     * Background, Doctor... los dice el escritorio (`AscentSeedDeck.partnersFor`,
     * por el jar), del mismo pozo.  Con sus indices de [comandantes], para
     * elegirlos en la misma rejilla.  Vacio si no admite companero.
     */
    fun companerosDe(indice: Int, onListo: (List<Pair<Int, CardBrief>>, Int) -> Unit) {
        NeoThreads.onEngine {
            var fijo = -1
            // ⚠️ DE `partnersFor` TAL CUAL, no filtrando [comandantes] (Discord,
            // 28-10-2026: "Burakos for the Background ... didn't work on android").
            // Un Background no es un comandante - es un encantamiento -, asi que
            // con el filtro Burakos se quedaba sin ninguna opcion.  Los indices
            // son de [parejas], la lista de este comandante.
            val lista = runCatching {
                val cmd = comandantes.getOrNull(indice)
                if (cmd == null) emptyList() else AscentSeedDeck.partnersFor(cmd, comandantesDe ?: pozo)
            }.getOrDefault(emptyList())
            parejas = lista
            val fuera = runCatching {
                val cmd = comandantes.getOrNull(indice)
                // "Partner with X" (decision 543): X sale ya marcada.
                val pareja = cmd?.let { AscentSeedDeck.fixedPartner(it, comandantesDe ?: pozo) }?.name
                lista.withIndex().map {
                    if (it.value.name == pareja) fijo = it.index
                    it.index to DeckLoader.retratarCarta(it.value)
                }
            }.getOrDefault(emptyList())
            NeoThreads.runLater { onListo(fuera, fijo) }
        }
    }

    /** Las parejas posibles del ultimo comandante que se miro ([companerosDe]). */
    @Volatile
    private var parejas: List<PaperCard> = emptyList()

    fun cargarComandantes(onListo: (List<CardBrief>) -> Unit) {
        NeoThreads.onEngine {
            usarComandantesDe(forge.neo.ascent.AscentPool.ALL)
            // Son ~10.800: se retratan bajo demanda desde la pantalla, que
            // busca por nombre.  Aqui solo se guarda el pozo.
            NeoThreads.runLater { onListo(emptyList()) }
        }
    }

    /**
     * Busca comandantes por nombre: una PAGINA de [LIMITE_BUSQUEDA] a partir de
     * [desde], y si quedan mas.
     *
     * Hasta la decision 261 solo existia la primera pagina y no habia forma de
     * llegar a las demas (Discord, 08-10-2026: *"it won't load more
     * commanders"*): se veian los 60 primeros por orden alfabetico - todos
     * "Agent of..." - y el resto solo buscando por nombre.  Ahora la rejilla
     * pide la siguiente al acercarse al final (principio 5).
     *
     * @param conPozo los de las expansiones de la run (pantalla de Ascenso);
     *   sin el, todos — la Quest de Commander tambien elige de aqui, y el pozo
     *   de una run no puede colarsele.
     */
    fun buscarComandantes(
        texto: String,
        conPozo: Boolean = false,
        // El de la Quest nueva (decision 209), que no es el de la run.
        otroPozo: forge.neo.ascent.AscentPool? = null,
        /** Solo los favoritos (decision 251).  Desde la decision 469 tambien en la Quest: es UNA lista. */
        soloFavoritos: Boolean = false,
        /** Solo los que salen con mazo montado (decision 598): los que conoce la matriz de Forge. */
        soloMontados: Boolean = false,
        /** El filtro de color (decision 668): los que llevan esos colores, primero los de solo esos; -1 = todas. */
        identidad: Int = -1,
        /** Cuantos colores en la identidad, de [minColores] a [maxColores] (decision 669). */
        minColores: Int = 0,
        maxColores: Int = 5,
        /** Por donde empieza la pagina, en la lista ya filtrada. */
        desde: Int = 0,
        onListo: (pagina: List<Pair<Int, CardBrief>>, hayMas: Boolean) -> Unit,
    ) {
        NeoThreads.onEngine {
            val indices = filtrarComandantes(texto, conPozo, otroPozo, soloFavoritos, soloMontados, identidad, minColores, maxColores)
            val de = desde.coerceIn(0, indices.size)
            val hasta = minOf(indices.size, de + LIMITE_BUSQUEDA)
            // Solo se retrata la pagina: retratar los ~10.800 es lo caro.
            val fuera = indices.subList(de, hasta).map { it to DeckLoader.retratarCarta(comandantes[it]) }
            val hayMas = hasta < indices.size
            NeoThreads.runLater { onListo(fuera, hayMas) }
        }
    }

    /**
     * UNO AL AZAR de los que casan con lo buscado (decision 261), ya elegido y
     * para ensenyarlo.  Antes "Al azar" solo soltaba la eleccion y el comandante
     * salia al empezar: el boton no hacia nada visible (Discord, 08-10-2026:
     * *"have the Random commander button pick a random commander but have it
     * show up"*).  **De TODOS los del pozo**, no de lo que se esta mirando:
     * ni la busqueda ni el filtro de favoritos cuentan (Ana, 08-10-2026: "que
     * el random sea random entre todos").  El pozo si: un comandante de fuera
     * de las expansiones de la run no se podria jugar.  `null` si no hay ninguno.
     */
    fun comandanteAlAzar(
        conPozo: Boolean = false,
        otroPozo: forge.neo.ascent.AscentPool? = null,
        onListo: (Pair<Int, CardBrief>?) -> Unit,
    ) {
        NeoThreads.onEngine {
            usarComandantesDe(otroPozo ?: if (conPozo) pozo else forge.neo.ascent.AscentPool.ALL, conMias = otroPozo != null)
            // Con filtros de color en la run, uno de los que dejan (decision 669).
            val deColor = indicesDeColor()
            val par = if (deColor != null) {
                if (deColor.isEmpty()) null else deColor.random().let { it to DeckLoader.retratarCarta(comandantes[it]) }
            } else if (comandantes.isEmpty()) null else {
                val i = kotlin.random.Random.nextInt(comandantes.size)
                i to DeckLoader.retratarCarta(comandantes[i])
            }
            NeoThreads.runLater { onListo(par) }
        }
    }

    /**
     * Los indices de [comandantes] que casan, en el orden de la rejilla.  Solo
     * desde el hilo del motor.  Los favoritos de Ascenso (decision 251) van los
     * primeros: dos pasadas por el pozo, para no perder los indices.
     */
    private fun filtrarComandantes(
        texto: String,
        conPozo: Boolean,
        otroPozo: forge.neo.ascent.AscentPool?,
        soloFavoritos: Boolean,
        soloMontados: Boolean = false,
        identidad: Int = -1,
        minColores: Int = 0,
        maxColores: Int = 5,
    ): List<Int> {
        usarComandantesDe(otroPozo ?: if (conPozo) pozo else forge.neo.ascent.AscentPool.ALL, conMias = otroPozo != null)
        // Los filtros de color de la pantalla (decisiones 669 y 670, Ascenso y
        // Quest): de ahi saca el azar.  Cada busqueda los pone, asi que valen
        // los de la pantalla que esta abierta.
        filtroDeColor = intArrayOf(identidad, minColores, maxColores)
        val q = texto.trim().lowercase()
        // Los MISMOS favoritos en la Quest y en Ascenso (decision 469, Discord
        // 23-10-2026: "starting a new quest run shares my Favorites list from
        // Ascent and vice versa").  Antes solo los usaba Ascenso.
        val fav = forge.neo.ascent.AscentFavorites.names()
        favoritos = fav
        val fuera = ArrayList<Int>()
        for (pasada in 0..1) {
            // Sin favoritos, una sola pasada (la segunda las repetiria todas).
            if (pasada == 1 && (fav.isEmpty() || soloFavoritos)) break
            for ((i, c) in comandantes.withIndex()) {
                if (fav.isNotEmpty() && (c.name in fav) != (pasada == 0)) continue
                // Por nombre, tipo, habilidad o expansion, cada palabra en algun
                // sitio (decision 276): `CommanderSearch` del escritorio.
                if (q.isNotEmpty() && !forge.neo.ascent.CommanderSearch.matches(c, q)) continue
                if (soloMontados && !forge.neo.ascent.AscentSynergy.knows(c)) continue
                if (!forge.neo.ascent.CommanderSearch.identityMatches(c, identidad)) continue
                if (!forge.neo.ascent.CommanderSearch.colourCountIn(c, minColores, maxColores)) continue
                fuera.add(i)
            }
        }
        // El filtro de color, como Arena (decision 668): primero los de justo
        // esos colores.  `sortedBy` es estable: los favoritos siguen delante.
        if (identidad != -1) {
            return fuera.sortedBy { forge.neo.ascent.CommanderSearch.identityExtra(comandantes[it], identidad) }
        }
        return fuera
    }

    /**
     * Los filtros de color puestos en la run (decision 669): identidad, minimo y
     * maximo de colores.  El azar respeta SOLO estos (la busqueda y los
     * favoritos no: decision 261).
     */
    @Volatile
    private var filtroDeColor = intArrayOf(-1, 0, 5)

    /** Los indices de [comandantes] que dejan los filtros de color; null si no hay ninguno puesto. */
    private fun indicesDeColor(): List<Int>? {
        val f = filtroDeColor
        if (f[0] == -1 && f[1] <= 0 && f[2] >= 5) return null
        return comandantes.indices.filter {
            forge.neo.ascent.CommanderSearch.identityMatches(comandantes[it], f[0]) &&
                forge.neo.ascent.CommanderSearch.colourCountIn(comandantes[it], f[1], f[2])
        }
    }

    /** Los comandantes favoritos de Ascenso, por nombre: los de la ultima busqueda. */
    @Volatile
    var favoritos: Set<String> = emptySet()
        private set

    /** Marca o desmarca un favorito (decision 251).  Es `AscentFavorites` del escritorio. */
    fun alternarFavorito(nombre: String, onListo: () -> Unit) {
        NeoThreads.onEngine {
            forge.neo.ascent.AscentFavorites.toggle(nombre)
            favoritos = forge.neo.ascent.AscentFavorites.names()
            NeoThreads.runLater { onListo() }
        }
    }

    /** Cuantos favoritos deja el pozo de la run puesto (o el de la Quest nueva, [otroPozo]). */
    fun cuantosFavoritos(otroPozo: forge.neo.ascent.AscentPool? = null, onListo: (Int) -> Unit) {
        NeoThreads.onEngine {
            usarComandantesDe(otroPozo ?: pozo, conMias = otroPozo != null)
            val n = runCatching { forge.neo.ascent.AscentFavorites.only(comandantes).size }.getOrDefault(0)
            NeoThreads.runLater { onListo(n) }
        }
    }

    /**
     * «CON MAZO MONTADO» (decision 598; Discord, 31-10-2026: con Vona o Munda
     * *"I got completely random cards in my deck"*).  Los indices de [comandantes]
     * que la matriz de mazos reales de Forge conoce: esos salen con un mazo de
     * salida montado para ellos; los demas, solo de sus colores.  Son ~1.000 de
     * ~3.800, y no depende de EDHREC.  `AscentSynergy.knows`, del jar.
     */
    fun montados(onListo: (Set<Int>) -> Unit) {
        NeoThreads.onEngine {
            usarComandantesDe(pozo)
            val n = runCatching {
                comandantes.indices.filter { forge.neo.ascent.AscentSynergy.knows(comandantes[it]) }.toSet()
            }.getOrDefault(emptySet())
            NeoThreads.runLater { onListo(n) }
        }
    }

    private const val LIMITE_BUSQUEDA = 60

    /**
     * El comandante de ese indice de [buscarComandantes].  **Solo desde el hilo
     * del motor**, que es donde vive el pozo.  Lo usa tambien la Quest de
     * Commander al empezar eligiendo comandante (`QuestBridge.empezarConComandante`).
     */
    internal fun comandanteEn(indice: Int): PaperCard? = comandantes.getOrNull(indice)

    /**
     * Uno al azar de los que dejan los filtros de color (decisiones 669 y 670);
     * null si no hay filtro o no queda ninguno: entonces lo sortea quien llama,
     * como siempre.  Solo desde el hilo del motor.
     */
    internal fun comandanteDeColorAlAzar(): PaperCard? =
        indicesDeColor()?.takeIf { it.isNotEmpty() }?.random()?.let { comandantes[it] }

    /**
     * Empieza una run.
     *
     * **Pisa la que hubiera**, y por eso quien llame tiene que haber
     * preguntado: de una run no se vuelve atras (principio 6).
     *
     * @param indiceComandante en Commander, el que eligio el jugador; -1 para
     *   que salga uno al azar.  En Estandar se ignora
     * @param colores en Estandar, la mascara de `MagicColor` que pidio el
     *   jugador (hasta dos), o 0 para que salgan al azar.  En Commander se
     *   ignora: los manda el comandante.  El tope de dos lo vuelve a imponer
     *   el escritorio donde se construye el mazo (`AscentSeedDeck`), asi que
     *   aqui no hace falta fiarse de la pantalla.  Decision 123.
     */
    fun empezar(
        commander: Boolean,
        ascension: Int,
        indiceComandante: Int,
        colores: Int,
        /** Su companero de mando (decision 452), indice de [parejas]; -1 = sin el. */
        indiceCompanero: Int = -1,
        /** Estandar con el draft de salida puesto: se abre el primer sobre y la run espera. */
        onDraft: (LimitedBridge.Sobre) -> Unit = {},
        onListo: (RunBrief?, String?) -> Unit,
    ) {
        NeoThreads.onEngine {
            try {
                AscentRelics.install()
                // La casilla de escudos (decision 715), en los dos modos y en
                // el mismo ajuste que el escritorio.
                val escudos = forge.neo.NeoSettings.getBool(ESCUDOS, false)
                if (!commander && forge.neo.NeoSettings.getBool(DRAFT, false)) {
                    // El draft de salida: la run no existe hasta acabarlo, asi
                    // que la que hubiera a medias sigue ahi si se sale.
                    val receta = forge.neo.ascent.AscentSeed.fresh(AscentRun.Mode.STANDARD, ascension,
                        AscentSeedDeck.NO_COLOURS, null, pozo).withDraft(true).withWards(escudos)
                    val sobre = abrirDraft(receta, false)
                    NeoThreads.runLater { onDraft(sobre) }
                    return@onEngine
                }
                // UN MAZO DE TEMA (decision 798): la pantalla no deja empezar
                // sin uno que valga, asi que aqui ya esta elegido.
                val tema = if (commander || !forge.neo.NeoSettings.getBool(TEMATICO, false)) null
                    else forge.neo.NeoSettings.get(TEMA, null)
                if (tema != null) {
                    AscentRun.current()?.discard()
                    val receta = forge.neo.ascent.AscentSeed.fresh(AscentRun.Mode.STANDARD, ascension,
                        if (colores == 0) AscentSeedDeck.NO_COLOURS else colores.toByte(), null, pozo)
                        .withTheme(tema).withWards(escudos)
                    val nueva = AscentRun.beginThemed(receta)
                    run = nueva
                    val brief = retratar(nueva)
                    NeoThreads.runLater { onListo(brief, null) }
                    return@onEngine
                }
                // EMPEZAR CON UN PRECONSTRUIDO (decision 743, como el
                // escritorio): la pestanya «Preconstruido» de Commander. El
                // elegido, o uno al azar; lo demas de la run, igual.
                if (commander && forge.neo.NeoSettings.getBool(PRECON, false)) {
                    val todos = forge.neo.ascent.AscentPrecons.all()
                    val mazo = preconElegido?.let { n -> todos.firstOrNull { it.name == n } } ?: todos.randomOrNull()
                    if (mazo != null) {
                        AscentRun.current()?.discard()
                        val receta = forge.neo.ascent.AscentSeed.fresh(AscentRun.Mode.COMMANDER, ascension,
                            AscentSeedDeck.NO_COLOURS, null, null, pozo,
                            forge.neo.NeoSettings.getBool(MESAS, false))
                            .withCopies(forge.neo.NeoSettings.getBool(COPIAS, false))
                            .withWards(escudos)
                            .withPrecon(mazo.name)
                        val nueva = AscentRun.beginPrecon(receta)
                        run = nueva
                        val brief = retratar(nueva)
                        NeoThreads.runLater { onListo(brief, null) }
                        return@onEngine
                    }
                }
                // Su mazo se va con ella: si no, la carpeta de Ascenso acumula
                // cadaveres.
                AscentRun.current()?.discard()
                val modo = if (commander) AscentRun.Mode.COMMANDER else AscentRun.Mode.STANDARD
                // Sin elegir pero con filtros de color: uno de los que dejan
                // (decision 669).  Sin filtros, lo sortea la run como siempre.
                val cmd = if (commander) {
                    comandantes.getOrNull(indiceComandante)
                        ?: comandanteDeColorAlAzar()
                } else null
                // En Commander el mazo de salida lo monta el generador del
                // escritorio que va DE LO QUE VA TU COMANDANTE (AscentSynergy,
                // sobre res/deckgendecks/Commander.dat).  Llega solo por el
                // jar: es este mismo `begin`.
                val mascara = if (commander || colores == 0) {
                    AscentSeedDeck.NO_COLOURS
                } else {
                    colores.toByte()
                }
                val companero = if (cmd != null) parejas.getOrNull(indiceCompanero) else null
                // Las mesas de cuatro (decision 539): el interruptor de la
                // pantalla las apunta en el mismo ajuste que el escritorio.
                val mesas = commander && forge.neo.NeoSettings.getBool(MESAS, false)
                // Y la casilla de copias (decision 691), igual.
                val copias = commander && forge.neo.NeoSettings.getBool(COPIAS, false)
                val nueva = AscentRun.begin(modo, ascension, if (commander) 40 else 20, cmd, companero, mascara, pozo,
                    mesas, copias, escudos)
                run = nueva
                val brief = retratar(nueva)
                NeoThreads.runLater { onListo(brief, null) }
            } catch (t: Throwable) {
                Log.e(TAG, "la run no se pudo empezar", t)
                NeoThreads.runLater {
                    onListo(null, t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje"))
                }
            }
        }
    }

    // ==================================================================
    //  La semilla (decision 234): el reto de la semana y los codigos
    // ==================================================================

    /**
     * Lo que dice una semilla, para ensenyarlo antes de empezar.  Los textos los
     * pone la pantalla; aqui solo lo que hace falta saber.
     */
    /** Donde se recuerda el interruptor de las mesas de cuatro: el mismo ajuste que el escritorio. */
    const val MESAS = "ascentSetup.melee"

    /** Donde se recuerda la casilla de copias (decision 691): el mismo ajuste que el escritorio. */
    const val COPIAS = "ascentSetup.copies"

    /** Donde se recuerda la casilla de escudos (decision 715): el mismo ajuste que el escritorio. */
    const val ESCUDOS = "ascentSetup.wards"

    /** Donde se recuerda si el mazo de salida se draftea: el mismo ajuste que el escritorio. */
    const val DRAFT = "ascentSetup.draft"

    /** Donde se recuerda si el mazo de salida es de un tema, y cual (decision 798): los ajustes del escritorio. */
    const val TEMATICO = "ascentSetup.themed"
    const val TEMA = "ascentSetup.theme"

    /**
     * Los temas que dan para un mazo con esas expansiones y colores (decision
     * 798).  Fuera del hilo del motor: la primera vez se leen las 33.000 cartas.
     */
    suspend fun temas(spec: String, colores: Int): List<forge.neo.ascent.AscentDeckTheme.Option> =
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            runCatching {
                forge.neo.ascent.AscentDeckTheme.options(forge.neo.ascent.AscentPool.parse(spec),
                    if (colores == 0) AscentSeedDeck.NO_COLOURS else colores.toByte())
            }.onFailure { Log.w(TAG, "no se han podido leer los temas", it) }.getOrDefault(emptyList())
        }

    /**
     * Donde se recuerda la pestanya «Preconstruido» de Commander (decision
     * 743): el mismo ajuste que el escritorio. [empezar] lo lee.
     */
    const val PRECON = "ascentSetup.precon"

    /** El preconstruido elegido en la pantalla, por nombre; null = uno al azar. Lo lee [empezar]. */
    @Volatile
    var preconElegido: String? = null

    /** Los preconstruidos de Commander de Forge para empezar (`AscentPrecons`), retratados. */
    fun precons(onListo: (List<QuestBridge.MazoBrief>) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching {
                forge.neo.ascent.AscentPrecons.all().map { d ->
                    val cara = d.commanders.firstOrNull()
                    var mascara = 0
                    for (c in d.commanders) mascara = mascara or c.rules.colorIdentity.color.toInt()
                    QuestBridge.MazoBrief(
                        nombre = d.name.orEmpty(),
                        cartas = d.main.countAll() + d.commanders.size,
                        cara = cara?.let { runCatching { DeckLoader.retratarCarta(it) }.getOrNull() },
                        colores = mascara,
                        elegido = false,
                        problema = null,
                    )
                }
            }.onFailure { Log.w(TAG, "no se han podido leer los preconstruidos", it) }.getOrDefault(emptyList())
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    // ==================================================================
    //  El draft del mazo de salida (Estandar; Discord, 08-11-2026)
    // ==================================================================

    /** El draft en curso, o null.  Solo lo toca el hilo del motor. */
    private var draftSalida: forge.neo.ascent.AscentDraft? = null
    private var draftDesdeCodigo = false
    private var sobreSalida: List<PaperCard> = emptyList()

    /** El reparto de lo cogido en mazo y banquillo (decision 694), como en [LimitedBridge]. */
    private var repartoSalida = forge.neo.draft.PickedPool()

    /** Pasa el pick [pick] al mazo o al banquillo del draft de salida.  Contesta el banquillo nuevo. */
    fun cambiarDeLadoSalida(pick: Int, onListo: (Set<Int>) -> Unit) {
        NeoThreads.onEngine {
            val d = draftSalida
            val ahora = if (d == null) emptySet() else runCatching {
                repartoSalida.toggle(pick)
                repartoSalida.planInto(d, d.picked())
                repartoSalida.sideboard()
            }.getOrDefault(emptySet())
            NeoThreads.runLater { onListo(ahora) }
        }
    }

    /** Abre el draft de esta receta y devuelve el primer sobre.  Hilo del MOTOR. */
    private fun abrirDraft(receta: forge.neo.ascent.AscentSeed.Recipe, desdeCodigo: Boolean): LimitedBridge.Sobre {
        val d = forge.neo.ascent.AscentDraft(receta)
        draftSalida = d
        repartoSalida = forge.neo.draft.PickedPool()
        contextoSalida = null
        mazoSalida = null
        draftDesdeCodigo = desdeCodigo
        return retratarSobreSalida(d)
    }

    private fun retratarSobreSalida(d: forge.neo.ascent.AscentDraft): LimitedBridge.Sobre {
        val vivas = d.currentCards()
        sobreSalida = vivas
        val orden: List<Int> = runCatching { forge.neo.draft.PackOrder.order(vivas) }
            .getOrDefault(vivas.indices.toList())
        return LimitedBridge.Sobre(
            ronda = d.round(),
            pick = d.pickNumber(),
            quedan = d.cardsLeft(),
            producto = d.productName().orEmpty(),
            cartas = orden.map { DeckLoader.retratarCarta(vivas[it]) },
            indiceReal = orden,
            cogidas = d.picked().map { DeckLoader.retratarCarta(it) },
            terminado = d.isDone,
            cogidasPapel = d.picked(),
            banquillo = repartoSalida.sideboard(),
        )
    }

    /** El constructor del mazo de salida, cuando el draft acaba (`AscentPoolContext`, del jar). */
    private var contextoSalida: forge.neo.draft.AscentPoolContext? = null
    /** El mazo de 30 que se guardo en ese constructor; null mientras no haya uno valido. */
    @Volatile private var mazoSalida: Deck? = null

    /**
     * Coge la carta `indice` del sobre.  Contesta el sobre siguiente; con el
     * ultimo pick, el sobre sale `terminado` y toca montar el mazo
     * ([abrirEditorDeSalida]).
     */
    fun elegirEnDraft(indice: Int, onListo: (LimitedBridge.Sobre?, String?) -> Unit) {
        NeoThreads.onEngine {
            try {
                val d = draftSalida ?: throw IllegalStateException("no hay draft de salida")
                sobreSalida.getOrNull(indice)?.let { d.pick(it) }
                // El reparto, ANTES de montar el constructor: si no, el ultimo
                // pick iria siempre al banquillo (decision 694).
                runCatching { repartoSalida.planInto(d, d.picked()) }
                if (d.isDone && contextoSalida == null) {
                    mazoSalida = null
                    contextoSalida = forge.neo.draft.AscentPoolContext(d.picked(),
                        NeoText.get("ascent.draft.deckName")) { mazo -> mazoSalida = mazo }
                }
                val sobre = retratarSobreSalida(d)
                NeoThreads.runLater { onListo(sobre, null) }
            } catch (t: Throwable) {
                Log.e(TAG, "el draft de salida revento", t)
                NeoThreads.runLater { onListo(null, t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje")) }
            }
        }
    }

    /** El constructor de limitado con el pool del draft: 30 cartas justas y basicas gratis. */
    fun abrirEditorDeSalida(onListo: (DeckEditorBridge.Retrato) -> Unit) {
        NeoThreads.onEngine {
            val c = contextoSalida ?: return@onEngine
            DeckEditorBridge.abrirConContexto(c, forge.game.GameType.Sealed, c.startingDeck(),
                NeoText.get("ascent.draft.deckName"), onListo)
        }
    }

    /**
     * Tras guardar en el constructor: si el mazo guardado tiene 30 cartas, la
     * run empieza con el.  Si no, contesta null sin error (el editor ya dice
     * por que no vale).
     */
    fun empezarConMazoDeSalida(onListo: (RunBrief?, String?) -> Unit) {
        NeoThreads.onEngine {
            try {
                val d = draftSalida
                val mazo = mazoSalida
                if (d == null || mazo == null) {
                    NeoThreads.runLater { onListo(null, null) }
                    return@onEngine
                }
                AscentRun.current()?.discard()
                val nueva = AscentRun.beginDrafted(d.recipe(), mazo, draftDesdeCodigo)
                draftSalida = null
                contextoSalida = null
                mazoSalida = null
                run = nueva
                val brief = retratar(nueva)
                NeoThreads.runLater { onListo(brief, null) }
            } catch (t: Throwable) {
                Log.e(TAG, "la run del draft no se pudo empezar", t)
                NeoThreads.runLater { onListo(null, t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje")) }
            }
        }
    }

    /** Se sale del draft de salida: no se ha creado ninguna run. */
    fun soltarDraft() {
        NeoThreads.onEngine {
            draftSalida = null
            contextoSalida = null
            mazoSalida = null
        }
    }

    data class SemillaBrief(
        val codigo: String,
        val commander: Boolean,
        val ascension: Int,
        /** Los colores pedidos (mascara de MagicColor), 0 = los decide la semilla. */
        val colores: Int,
        /** El codigo trae comandante (lo eligio quien lo hizo). */
        val conComandante: Boolean,
        /** Su nombre, si lo tienes; null si no esta entre tus cartas. */
        val comandante: String?,
        /** 0 todas, 1 desde/hasta, 2 unas en concreto. */
        val tipoPozo: Int,
        /** Los nombres de las expansiones: desde y hasta, o la lista. */
        val pozoNombres: List<String>,
        val version: String,
        val mismaVersion: Boolean,
        /** Hasta que Ascension tienes desbloqueada. */
        val maxAscension: Int,
        /** Por que ese pozo no se puede jugar, ya traducido; null si se puede. */
        val problemaPozo: String?,
        val semana: Int,
        val anyo: Int,
        /** El pozo del codigo tal cual ("", "range:LEA:4ED", "set:..."), para buscar comandantes en el. */
        val pozoSpec: String = "",
        /**
         * Si ya has jugado ESTE reto (el de hoy o el de la semana) y tu mejor
         * intento (decision 239, `AscentChallenges`).  Null con un codigo pegado
         * o si aun no lo has jugado.
         */
        val jugado: forge.neo.ascent.AscentChallenges.Result? = null,
        /** Los dos mundos del reto de la semana ("Kamigawa", "Khans of Tarkir"); vacio si no es el semanal (decision 241). */
        val mundos: List<String> = emptyList(),
        /** La racha de retos superados seguidos de este tipo (decision 242); null con un codigo. */
        val racha: forge.neo.ascent.AscentChallenges.Streak? = null,
        /** Con mesas de cuatro (decision 539): el reto del dia de Commander, o un codigo con 4P. */
        val mesas: Boolean = false,
        /** Con copias de una carta (decision 691): un codigo con 2C. */
        val copias: Boolean = false,
        /** Con escudos (decision 715): un codigo con WD. */
        val escudos: Boolean = false,
        /** Con el mazo de salida drafteado de sobres (`DR` en el codigo). */
        val draft: Boolean = false,
        /** El tema del mazo de salida (`T.` en el codigo, decision 798), ya traducido; null = sin tema. */
        val tema: String? = null,
        /** El codigo trae un tema que aqui no existe o no da para un mazo. */
        val temaRoto: Boolean = false,
    )

    /**
     * Lee el reto de la semana (`fuente` 1) o un codigo pegado (2).  Contesta la
     * semilla, o la clave del error (`ascent.seed.err.*`) si el codigo no vale.
     */
    fun leerSemilla(fuente: Int, texto: String, onListo: (SemillaBrief?, String?) -> Unit) {
        NeoThreads.onEngine {
            // El dia de los retos es el de UTC: cambian a la vez en todo el mundo.
            val hoy = forge.neo.ascent.AscentSeed.today()
            val leida = if (fuente == 1) {
                forge.neo.ascent.AscentSeed.weekly(hoy) to null
            } else if (fuente == 3) {
                // El reto de hoy (decision 237): de la fecha, sin internet.
                forge.neo.ascent.AscentSeed.daily(hoy) to null
            } else {
                val p = forge.neo.ascent.AscentSeed.parse(texto)
                p.recipe to p.error
            }
            val r = leida.first
            if (r == null) {
                NeoThreads.runLater { onListo(null, leida.second) }
                return@onEngine
            }
            val brief = runCatching {
                val tema = if (r.hasTheme()) forge.neo.ascent.AscentDeckTheme.of(r) else null
                val nombre = { c: String ->
                    runCatching { forge.model.FModel.getMagicDb().editions.get(c)?.name }.getOrNull() ?: c
                }
                SemillaBrief(
                    codigo = r.code(),
                    commander = r.mode == AscentRun.Mode.COMMANDER,
                    mesas = r.melee,
                    copias = r.copies,
                    escudos = r.wards,
                    draft = r.draft,
                    tema = tema?.let { forge.neo.ascent.AscentDeckTheme.label(it) },
                    temaRoto = r.hasTheme() &&
                        (tema == null || !forge.neo.ascent.AscentDeckTheme.fits(tema, r.pool, r.colours)),
                    ascension = r.ascension,
                    colores = r.colours.toInt(),
                    conComandante = r.hasCommander() || r.hasPrecon(),
                    // Con companero, los dos (decision 452); si el codigo pide uno
                    // que no esta, como si faltara el comandante.
                    comandante = if (r.hasPrecon()) forge.neo.ascent.AscentPrecons.find(r)?.name
                    else AscentSeedDeck.commanderFor(r)?.name?.let { n ->
                        if (!r.hasPartner()) n else AscentSeedDeck.partnerFor(r)?.let { "$n + ${it.name}" }
                    },
                    tipoPozo = r.pool.kind.ordinal,
                    pozoNombres = when (r.pool.kind) {
                        forge.neo.ascent.AscentPool.Kind.RANGE -> listOf(nombre(r.pool.from), nombre(r.pool.to))
                        forge.neo.ascent.AscentPool.Kind.SET -> r.pool.sets.map(nombre)
                        else -> emptyList()
                    },
                    version = r.version,
                    mismaVersion = r.sameVersion(),
                    maxAscension = AscentUnlocks.maxAscension(),
                    problemaPozo = r.pool.problem(r.mode)?.let {
                        NeoText.get(it, forge.neo.ascent.AscentPool.MIN_CARDS)
                    },
                    semana = forge.neo.ascent.AscentSeed.weekOf(hoy),
                    anyo = forge.neo.ascent.AscentSeed.weekYear(hoy),
                    pozoSpec = if (r.pool.isAll) "" else r.pool.serialize(),
                    mundos = if (fuente == 1) forge.neo.ascent.AscentSeed.weeklyWorlds(hoy) else emptyList(),
                    racha = when (fuente) {
                        3 -> forge.neo.ascent.AscentChallenges.streakFor(forge.neo.ascent.AscentChallenges.Kind.DAILY)
                        1 -> forge.neo.ascent.AscentChallenges.streakFor(forge.neo.ascent.AscentChallenges.Kind.WEEKLY)
                        else -> null
                    },
                    jugado = when (fuente) {
                        3 -> forge.neo.ascent.AscentChallenges.resultFor(forge.neo.ascent.AscentChallenges.Kind.DAILY)
                        1 -> forge.neo.ascent.AscentChallenges.resultFor(forge.neo.ascent.AscentChallenges.Kind.WEEKLY)
                        else -> null
                    },
                )
            }.onFailure { Log.w(TAG, "no se ha podido leer la semilla", it) }.getOrNull()
            NeoThreads.runLater { onListo(brief, if (brief == null) "ascent.seed.err.bad" else null) }
        }
    }

    /**
     * Empieza la run de un codigo (o la del reto de la semana: su codigo).  Pisa
     * la que hubiera, como [empezar].
     */
    fun empezarConCodigo(
        codigo: String,
        /** Con mi mazo: el mismo mundo del codigo, con estos colores o este comandante. */
        propio: Boolean = false,
        colores: Int = 0,
        indiceComandante: Int = -1,
        indiceCompanero: Int = -1,
        onDraft: (LimitedBridge.Sobre) -> Unit = {},
        onListo: (RunBrief?, String?) -> Unit,
    ) {
        NeoThreads.onEngine {
            try {
                AscentRelics.install()
                val leida = forge.neo.ascent.AscentSeed.parse(codigo).recipe
                    ?: throw IllegalArgumentException("codigo no valido: " + codigo)
                val receta = if (!propio) leida else leida.withDeck(
                    if (leida.mode == AscentRun.Mode.STANDARD) colores.toByte() else AscentSeedDeck.NO_COLOURS,
                    if (leida.mode == AscentRun.Mode.COMMANDER) comandantes.getOrNull(indiceComandante)?.name else null,
                    if (leida.mode == AscentRun.Mode.COMMANDER && indiceComandante >= 0)
                        parejas.getOrNull(indiceCompanero)?.name else null,
                )
                if (receta.draft) {
                    // Un codigo con draft: los mismos sobres para todos.
                    val sobre = abrirDraft(receta, true)
                    NeoThreads.runLater { onDraft(sobre) }
                    return@onEngine
                }
                AscentRun.current()?.discard()
                val nueva = AscentRun.begin(receta)
                run = nueva
                val brief = retratar(nueva)
                NeoThreads.runLater { onListo(brief, null) }
            } catch (t: Throwable) {
                Log.e(TAG, "la run del codigo no se pudo empezar", t)
                NeoThreads.runLater {
                    onListo(null, t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje"))
                }
            }
        }
    }

    /** Abandona la run en curso.  No hay vuelta atras. */
    fun abandonar(onListo: () -> Unit) {
        NeoThreads.onEngine {
            // Abandonar en modo infinito tambien cuenta hasta donde llegaste:
            // la run ya estaba ganada (decision 229).
            runCatching {
                val r = run
                if (r != null && r.isEndless) AscentUnlocks.recordEndless(r.mode, r.endlessLevel())
            }
            // Si era el reto de hoy o el de la semana, cuenta como jugado
            // (decision 239): abandonar no pasa por `terminar`.
            runCatching { forge.neo.ascent.AscentChallenges.recordAbandoned(run) }
            runCatching { run?.discard() }
            run = null
            NeoThreads.runLater { onListo() }
        }
    }

    // ==================================================================
    //  El mapa
    // ==================================================================

    /**
     * Los nodos del acto en curso, con los caminos ya resueltos.
     *
     * El mapa **no se guarda**: se reconstruye de la semilla, que es
     * determinista.  Guardar el grafo seria guardar algo que ya sabemos
     * calcular y que dejaria de casar en cuanto se tocaran los pesos.
     *
     * SOLO desde el hilo del motor, y solo desde [volverAlMapa].
     */
    private fun construirMapa(r: AscentRun): MapaBrief {
        val map = r.map()
        val accesibles = runCatching { r.available().map { it.key() }.toSet() }.getOrDefault(emptySet())
        val nodos = ArrayList<NodoBrief>()
        for (fila in 0 until AscentMap.ROWS) {
            for (n in map.row(fila)) {
                nodos.add(
                    NodoBrief(
                        fila = n.row,
                        columna = n.col,
                        tipo = n.kind.name,
                        superado = n.isCleared,
                        accesible = n.key() in accesibles,
                        // Donde estas plantado: el ultimo superado del que
                        // salen los accesibles.  El motor no lo publica suelto,
                        // pero es exactamente "superado y con hijos accesibles".
                        actual = n.isCleared && n.next.any { it.key() in accesibles },
                        siguientes = n.next.map { it.key() },
                        mesaFinal = r.isFinalTable(n),
                    )
                )
            }
        }
        return MapaBrief(r.act, AscentMap.ROWS, AscentMap.COLS, nodos, r.seed)
    }

    /** Que ha pasado al volver de un nodo.  El `AscentRun.Step` del motor. */
    enum class Paso { SIGUE, ACTO_NUEVO, RUN_GANADA, SIN_RUN }

    /**
     * **VOLVER AL MAPA**, que es el unico sitio donde se cambia de acto.
     *
     * Aqui estaba el fallo que el escritorio arreglo el 17-09-2026 y que este
     * proyecto seguia teniendo: el jefe esta en la ultima fila y **no sale ni
     * un camino de el**, asi que al ganarlo `available()` devuelve la lista
     * vacia y el mapa se queda en un callejon sin salida.  Android lo tapaba
     * con un boton "Acto siguiente" que llamaba a `nextAct()` - o sea con un
     * SEGUNDO sitio que decide cuando cambia el acto, que es exactamente el
     * origen del fallo alli: quien no pulsara ese boton (cerrar la aplicacion
     * en la pantalla del botin del jefe, por ejemplo) se quedaba encerrado, y
     * como `act` no pasaba de 1, `isCompleted()` - que pide `act >= ACTS` - no
     * podia ser cierto jamas.
     *
     * Ahora es `advance()`, que es idempotente, y se llama en el punto por el
     * que pasan **todos** los caminos de vuelta de un nodo: el premio del jefe,
     * el visor del mazo, la pantalla de continuar y la partida que revienta.
     */
    fun volverAlMapa(onListo: (RunBrief?, MapaBrief?, Paso) -> Unit) {
        NeoThreads.onEngine {
            val r = run ?: AscentRun.current()?.also { run = it }
            if (r == null) {
                NeoThreads.runLater { onListo(null, null, Paso.SIN_RUN) }
                return@onEngine
            }
            // La lista de temas, en otro hilo y antes del primer premio: ahi
            // se notaria la espera (decision 798).
            if (r.theme != null) forge.neo.ascent.AscentDeckTheme.warmUp()
            val paso = runCatching {
                when (r.advance()) {
                    AscentRun.Step.NEXT_ACT -> Paso.ACTO_NUEVO
                    AscentRun.Step.RUN_COMPLETED -> Paso.RUN_GANADA
                    else -> Paso.SIGUE
                }
            }.getOrDefault(Paso.SIGUE)
            if (paso == Paso.ACTO_NUEVO) {
                // Al registro: cuando alguien reporte algo raro de su run, el
                // fichero tiene que decir por donde iba.
                Log.i(
                    TAG,
                    "acto " + r.act + " de " + AscentRun.ACTS + " - " + r.life +
                        " vidas, " + r.relics().size + " reliquias",
                )
            }
            // Ganada: no se pinta mapa ninguno.  Quien llama cierra la run.
            val brief = if (paso == Paso.RUN_GANADA) null else retratar(r)
            val mapa = if (paso == Paso.RUN_GANADA) null else construirMapa(r)
            NeoThreads.runLater { onListo(brief, mapa, paso) }
        }
    }

    /**
     * EL MAPA PARA MIRAR, desde encima de un nodo (decision 299): la run y su
     * mapa tal cual, SIN `advance()`.  Volver al mapa de verdad
     * ([volverAlMapa]) puede cambiar de acto o cerrar la run; mirarlo no.
     */
    fun mapaParaMirar(onListo: (RunBrief?, MapaBrief?) -> Unit) {
        NeoThreads.onEngine {
            val r = run ?: AscentRun.current()?.also { run = it }
            val brief = r?.let { runCatching { retratar(it) }.getOrNull() }
            val mapa = r?.let { runCatching { construirMapa(it) }.getOrNull() }
            NeoThreads.runLater { onListo(brief, mapa) }
        }
    }

    /** El nodo de esa casilla, resuelto en el hilo del motor. */
    private fun nodoDe(r: AscentRun, fila: Int, columna: Int): AscentNode? =
        r.map().row(fila).firstOrNull { it.col == columna }

    /** Que clase de nodo es, para que la pantalla sepa a donde ir. */
    fun tipoDe(fila: Int, columna: Int, onListo: (String?) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val tipo = if (r == null) null
                else if (Pruebas.eventoDePrueba != null) "EVENT"
                else nodoDe(r, fila, columna)?.kind?.name
            NeoThreads.runLater { onListo(tipo) }
        }
    }

    /**
     * Marca un nodo como resuelto.
     *
     * ⚠️ Los nodos que **no** son de pelear se marcan AL ENTRAR (tienda,
     * evento, tesoro), y eso es lo correcto: no hay partida que rebobinar, y lo
     * que evita es volver a tirar el escaparate o el evento saliendo del juego
     * y entrando otra vez.  Los de pelear se marcan **al ganarlos**, nunca al
     * entrar - si no, entrar en un combate, ver que va mal y cerrar el juego
     * dejaria el nodo resuelto de gratis.
     */
    fun marcarSuperado(fila: Int, columna: Int, onListo: (Boolean) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val nodo = if (r == null) null else nodoDe(r, fila, columna)
            val ok = r != null && nodo != null && r.clear(nodo)
            NeoThreads.runLater { onListo(ok) }
        }
    }

    // ⚠️ AQUI HABIA UN `siguienteActo()` QUE LLAMABA A `nextAct()`, Y SE HA
    // QUITADO A PROPOSITO.  Era el segundo sitio que decidia cuando cambia el
    // acto, que es el origen exacto del fallo que dejo el modo sin final en el
    // escritorio.  Ahora lo hace [volverAlMapa] con `advance()`, y solo el.

    // ==================================================================
    //  El mazo de la run
    // ==================================================================

    /** El mazo, de mas caro a mas barato: el orden canonico de todas las vistas. */
    /**
     * Las reliquias de la run AHORA, para consultarlas desde un nodo (decision
     * 181): la `RunBrief` del mapa se queda vieja en cuanto coges una de premio.
     */
    fun reliquias(onListo: (List<ReliquiaBrief>) -> Unit) {
        NeoThreads.onEngine {
            val lista = runCatching { run?.relics()?.map { retratar(it) } }.getOrNull() ?: emptyList()
            NeoThreads.runLater { onListo(lista) }
        }
    }

    fun mazo(onListo: (List<CardBrief>) -> Unit) {
        NeoThreads.onEngine {
            val cartas = leerMazoVisto()
            NeoThreads.runLater { onListo(cartas) }
        }
    }

    // ------------------------------------------------------------------
    //  El arte del mazo, a mitad de run (decision 250)
    // ------------------------------------------------------------------

    /** Las cartas de "Tu mazo" tal como se ensenyan, para saber cual se toca. */
    private var mazoVisto: List<PaperCard> = emptyList()
    private var cambiandoArteDe: PaperCard? = null
    private var impresionesArte: List<PaperCard> = emptyList()

    /**
     * El rotulo del grupo de cada carta de "Tu mazo", ya traducido y en el
     * mismo orden: por tipo, su tipo ("Criaturas"); por coste, "Coste 5" y las
     * tierras aparte (`AscentDecks.headerOf`).  Lo lee la pantalla para poner
     * un rotulo al empezar cada grupo (decision 285).
     */
    @Volatile
    var gruposVistos: List<String> = emptyList()
        private set

    /** "Criaturas 23 · Hechizos 10 · Tierras 28": `AscentDecks.typeLine`. */
    @Volatile
    var tiposVistos: String = ""
        private set

    /** Si el mazo se ensenya por tipo (la preferencia del escritorio). */
    fun porTipo(): Boolean = runCatching { AscentDecks.byType() }.getOrDefault(false)

    /** SOLO desde el hilo del motor. */
    private fun leerMazoVisto(): List<CardBrief> {
        val r = run
        // En el orden que haya elegido el jugador, el mismo del escritorio:
        // por coste o por tipo (decision 285).
        mazoVisto = if (r == null) emptyList() else runCatching {
            AscentDecks.sorted(AscentDecks.load(r))
        }.getOrDefault(emptyList())
        gruposVistos = runCatching {
            mazoVisto.map { AscentDecks.headerOf(it) }
        }.getOrDefault(emptyList())
        tiposVistos = runCatching { AscentDecks.typeLine(mazoVisto) }.getOrDefault("")
        return mazoVisto.map { DeckLoader.retratarCarta(it) }
    }

    /** Cambia el orden (por coste / por tipo) y contesta el mazo de nuevo. */
    fun ordenarPorTipo(porTipo: Boolean, onListo: (List<CardBrief>) -> Unit) {
        NeoThreads.onEngine {
            runCatching { AscentDecks.setByType(porTipo) }
            val cartas = leerMazoVisto()
            NeoThreads.runLater { onListo(cartas) }
        }
    }

    /**
     * Las impresiones de la carta [indice] de "Tu mazo" (o del comandante, con
     * [deMando]): es `AscentDecks.printingsOf` del escritorio.  La actual, la
     * primera.  Contesta el nombre, las impresiones y cuantas copias hay.
     */
    fun impresionesDe(
        indice: Int,
        deMando: Boolean,
        onListo: (String, List<DeckEditorBridge.Impresion>, Int) -> Unit,
    ) {
        NeoThreads.onEngine {
            val r = run
            val carta = if (deMando) {
                // 0 el comandante, 1 su pareja (en el orden del mazo).
                runCatching { AscentDecks.load(r)?.commanders?.getOrNull(indice) }.getOrNull()
            } else mazoVisto.getOrNull(indice)
            if (r == null || carta == null) {
                NeoThreads.runLater { onListo("", emptyList(), 0) }
                return@onEngine
            }
            val todas = runCatching { AscentDecks.printingsOf(carta) }.getOrDefault(emptyList())
                .sortedByDescending { it == carta }
            cambiandoArteDe = carta
            impresionesArte = todas
            val filas = todas.mapIndexed { i, c ->
                DeckEditorBridge.Impresion(i, DeckLoader.retratarCarta(c), DeckEditorBridge.rotuloDe(c), c == carta,
                    fullArt = runCatching { forge.neo.deck.FullArt.`is`(c) }.getOrDefault(false))
            }
            val copias = runCatching { AscentDecks.copiesOf(r, carta) }.getOrDefault(1)
            NeoThreads.runLater { onListo(carta.name, filas, copias) }
        }
    }

    /** Pone ese arte a [copias] copias y contesta el mazo y la run de nuevo. */
    fun elegirImpresion(id: Int, copias: Int, onListo: (List<CardBrief>, RunBrief?) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val de = cambiandoArteDe
            val a = impresionesArte.getOrNull(id)
            if (r != null && de != null && a != null) {
                runCatching { AscentDecks.switchPrinting(r, de, a, copias) }
                    .onFailure { Log.w(TAG, "no se ha podido cambiar el arte", it) }
                // Y si recuerdas los artes, este es ya tu favorito (decision 271,
                // `AscentArt` del jar: el mismo que el escritorio).
                runCatching { forge.neo.ascent.AscentArt.remember(a) }
            }
            cambiandoArteDe = null
            impresionesArte = emptyList()
            val cartas = leerMazoVisto()
            val brief = r?.let { retratar(it) }
            NeoThreads.runLater { onListo(cartas, brief) }
        }
    }

    /** Y las mismas, con el indice con el que se quitan. */
    private var mazoActual: List<PaperCard> = emptyList()

    fun mazoParaQuitar(onListo: (List<CardBrief>, puedeQuitar: Boolean) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            // El mismo orden que "Tu mazo" (decision 285): si cada sitio
            // ordenara a su manera, la carta cambiaria de sitio segun la puerta.
            mazoActual = if (r == null) emptyList() else runCatching {
                AscentDecks.sorted(AscentDecks.load(r))
            }.getOrDefault(emptyList())
            val puede = r != null && runCatching { AscentShop.canRemove(r) }.getOrDefault(false)
            val fuera = mazoActual.map { DeckLoader.retratarCarta(it) }
            NeoThreads.runLater { onListo(fuera, puede) }
        }
    }

    /**
     * Quita del mazo la carta de ese indice.
     *
     * @return si el mazo todavia admite quitar mas (el suelo es
     *   [AscentShop.MIN_DECK]: un mazo vacio no arranca partida, y eso seria
     *   una run perdida en una pantalla de descanso)
     */
    fun quitarDelMazo(indice: Int, onListo: (quitada: Boolean, puedeMas: Boolean) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val carta = mazoActual.getOrNull(indice)
            var quitada = false
            if (r != null && carta != null) {
                val deck = AscentDecks.load(r)
                if (deck != null && deck.main.contains(carta) && AscentShop.canRemove(r)) {
                    deck.main.remove(carta)
                    AscentDecks.save(deck)
                    // Y no se te vuelve a ofrecer (decision 272, `AscentRun.noteCut`
                    // del jar).  La tienda lo apunta sola: es `AscentShop.removeCard`.
                    runCatching { r.noteCut(carta.name) }
                    quitada = true
                }
            }
            val puedeMas = r != null && runCatching { AscentShop.canRemove(r) }.getOrDefault(false)
            NeoThreads.runLater { onListo(quitada, puedeMas) }
        }
    }

    // ==================================================================
    //  El descanso
    // ==================================================================

    /** Cuanto curaria descansar ahora mismo.  Nunca cero. */
    fun cuantoCura(onListo: (Int, aTope: Boolean, puedeQuitar: Int) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val cura = runCatching { r?.restHeal() ?: 0 }.getOrDefault(0)
            val aTope = r != null && r.life >= r.maxLife
            // Cuantas se quitan: 1 en Estandar y 2 en Commander, donde el mazo
            // es de 60 y los premios meten dos por nodo.
            val cuantas = if (r != null && runCatching { AscentShop.canRemove(r) }.getOrDefault(false)) {
                r.cardBatch()
            } else {
                0
            }
            NeoThreads.runLater { onListo(cura, aTope, cuantas) }
        }
    }

    fun descansar(onListo: () -> Unit) {
        NeoThreads.onEngine {
            runCatching { run?.let { it.heal(it.restHeal()) } }
            NeoThreads.runLater { onListo() }
        }
    }

    // ==================================================================
    //  El premio de un nodo
    // ==================================================================

    data class PremioBrief(
        val creditos: Int,
        val cartas: List<CardBrief>,
        val tierras: List<CardBrief>,
        /** Cuantas copias entra cada tierra, en el mismo orden. */
        val copiasDeTierra: List<Int>,
        val reliquias: List<ReliquiaBrief>,
        /** Si hay que elegir UNA reliquia (jefe) o se llevan todas. */
        val eligesReliquia: Boolean,
        /** Cuantas cartas te puedes llevar: 1 en Estandar, 2 en Commander. */
        val elecciones: Int,
    )

    private var premioCartas: List<PaperCard> = emptyList()
    private var premioTierras: List<PaperCard> = emptyList()
    private var premioReliquias: List<AscentRelic> = emptyList()

    /**
     * El premio de ese nodo, con los creditos **ya ingresados**.
     *
     * Los creditos se dan al pedirlo y no al cerrar la pantalla a proposito: es
     * lo que hace el escritorio, y asi cerrar la aplicacion en la pantalla del
     * botin no te deja sin ellos.
     */
    fun premio(fila: Int, columna: Int, onListo: (PremioBrief?) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val nodo = if (r == null) null else nodoDe(r, fila, columna)
            if (r == null || nodo == null) {
                NeoThreads.runLater { onListo(null) }
                return@onEngine
            }
            val got = runCatching { AscentRewards.of(r, nodo) }.getOrNull()
            if (got == null) {
                NeoThreads.runLater { onListo(null) }
                return@onEngine
            }
            if (got.credits > 0) r.addCredits(got.credits)

            premioCartas = got.cards.orEmpty()
            premioTierras = got.lands.orEmpty()
            premioReliquias = got.relics.orEmpty()

            val brief = PremioBrief(
                creditos = got.credits,
                // Con el ajuste, la nota de draft de Forge (decision 672).
                cartas = premioCartas.map { c ->
                    DeckLoader.retratarCarta(c).let { b ->
                        if (forge.neo.NeoSettings.showDraftRanking()) b.copy(notaDraft = forge.neo.draft.DraftRank.shown(c)) else b
                    }
                },
                tierras = premioTierras.map { DeckLoader.retratarCarta(it) },
                copiasDeTierra = premioTierras.map {
                    runCatching { AscentRewards.copiesOf(r, it) }.getOrDefault(0)
                },
                reliquias = premioReliquias.map { retratar(it) },
                eligesReliquia = got.chooseOne,
                elecciones = got.picks,
            )
            NeoThreads.runLater { onListo(brief) }
        }
    }

    /** La carta del premio cuyo arte se esta eligiendo (decision 513), o -1. */
    private var premioArteIndice = -1

    /**
     * LAS IMPRESIONES DE UNA CARTA DEL PREMIO, antes de cogerla (decision 513,
     * Discord 26-10-2026: *"in addition to 'choose your own art' you could
     * select an available printing on this screen"*).  Las mismas que "Tu
     * mazo" (`AscentDecks.printingsOf`), la actual primero.
     */
    fun impresionesDePremio(indice: Int, onListo: (String, List<DeckEditorBridge.Impresion>) -> Unit) {
        NeoThreads.onEngine {
            val carta = premioCartas.getOrNull(indice)
            if (carta == null) {
                NeoThreads.runLater { onListo("", emptyList()) }
                return@onEngine
            }
            val todas = runCatching { AscentDecks.printingsOf(carta) }.getOrDefault(emptyList())
                .sortedByDescending { it == carta }
            premioArteIndice = indice
            impresionesArte = todas
            val filas = todas.mapIndexed { i, c ->
                DeckEditorBridge.Impresion(i, DeckLoader.retratarCarta(c), DeckEditorBridge.rotuloDe(c), c == carta,
                    fullArt = runCatching { forge.neo.deck.FullArt.`is`(c) }.getOrDefault(false))
            }
            NeoThreads.runLater { onListo(carta.name, filas) }
        }
    }

    /**
     * Cambia la carta [premioArteIndice] del premio por esa impresion: la que
     * se coja despues entra al mazo con ese arte.  Contesta la carta nueva, o
     * null si no se pudo.  Recuerda el arte si "Recordar estos artes" esta
     * puesto, como en "Tu mazo".
     */
    fun elegirImpresionDePremio(id: Int, onListo: (CardBrief?) -> Unit) {
        NeoThreads.onEngine {
            val i = premioArteIndice
            val a = impresionesArte.getOrNull(id)
            var brief: CardBrief? = null
            if (a != null && i in premioCartas.indices) {
                premioCartas = premioCartas.toMutableList().also { it[i] = a }
                runCatching { forge.neo.ascent.AscentArt.remember(a) }
                brief = DeckLoader.retratarCarta(a)
            }
            premioArteIndice = -1
            impresionesArte = emptyList()
            NeoThreads.runLater { onListo(brief) }
        }
    }

    fun cogerCarta(indice: Int, onListo: () -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val carta = premioCartas.getOrNull(indice)
            if (r != null && carta != null) runCatching { AscentRewards.take(r, carta) }
            NeoThreads.runLater { onListo() }
        }
    }

    fun cogerTierra(indice: Int, onListo: () -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val tierra = premioTierras.getOrNull(indice)
            if (r != null && tierra != null) runCatching { AscentRewards.takeLands(r, tierra) }
            NeoThreads.runLater { onListo() }
        }
    }

    /**
     * DEVOLVER lo que acabas de coger de ESTE premio (decision 275, Discord:
     * *"I meant to long press and examine this card, not select it before I
     * could read it. Now it's stuck"*).  Tocar coge y mantener pulsado lee: un
     * toque de mas se llevaba la carta sin vuelta atras.  Lo hace el escritorio
     * (`AscentRewards.untake`): la misma impresion que entro, y no cuenta como
     * quitada.
     */
    fun soltarCarta(indice: Int, onListo: () -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val carta = premioCartas.getOrNull(indice)
            if (r != null && carta != null) runCatching { AscentRewards.untake(r, carta) }
            NeoThreads.runLater { onListo() }
        }
    }

    /** Lo mismo con la tierra extra: las [copias] que entraron (las que se ofrecian). */
    fun soltarTierra(indice: Int, copias: Int, onListo: () -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val tierra = premioTierras.getOrNull(indice)
            if (r != null && tierra != null) runCatching { AscentRewards.untakeLands(r, tierra, copias) }
            NeoThreads.runLater { onListo() }
        }
    }

    fun cogerReliquia(indice: Int, onListo: () -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val relic = premioReliquias.getOrNull(indice)
            if (r != null && relic != null) runCatching { r.addRelic(relic) }
            NeoThreads.runLater { onListo() }
        }
    }

    /** Las que se apuntaron solas al verlas (no las que ya tenias): las unicas que se pueden dejar. */
    private val reliquiasDadas = java.util.Collections.synchronizedList(mutableListOf<forge.neo.ascent.AscentRelic>())

    /** Las que se llevan solas (todos los nodos menos el jefe). */
    fun cogerTodasLasReliquias(onListo: () -> Unit) {
        NeoThreads.onEngine {
            val r = run
            reliquiasDadas.clear()
            if (r != null) for (relic in premioReliquias) {
                if (runCatching { r.addRelic(relic) }.getOrDefault(false)) reliquiasDadas.add(relic)
            }
            NeoThreads.runLater { onListo() }
        }
    }

    /**
     * "Dejarla" (decision 529, Discord 27-10-2026: *"definitely needs the
     * ability to NOT accept a relic"*): quita la que se apunto al verla.  Se
     * apunta al verla para que cerrar la app aqui no te deje sin ella.
     */
    fun dejarReliquias(onListo: () -> Unit) {
        NeoThreads.onEngine {
            val r = run
            if (r != null) for (relic in reliquiasDadas.toList()) runCatching { r.removeRelic(relic) }
            reliquiasDadas.clear()
            NeoThreads.runLater { onListo() }
        }
    }

    // ==================================================================
    //  La tienda
    // ==================================================================

    data class ArticuloBrief(
        val indice: Int,
        /** CARD, RELIC, REMOVE, DUPLICATE. */
        val tipo: String,
        val carta: CardBrief?,
        val reliquia: ReliquiaBrief?,
        val precio: Int,
        val vendido: Boolean,
        val puedoPagar: Boolean,
        /** Solo REMOVE: cuantas cartas quita el servicio. */
        val cuantasQuita: Int,
        /** Solo REMOVE: si ya se pago y solo queda elegir cual. */
        val pagado: Boolean,
    )

    private var tiendaActual: List<AscentShop.Item> = emptyList()

    /** Una reliquia tuya que se puede vender, y lo que te dan (decision 540). */
    data class VentaBrief(
        val reliquia: ReliquiaBrief,
        val precio: Int,
    )

    /** Tus reliquias con su precio de venta: lo decide el jar (`AscentShop.sellPrice`). */
    fun reliquiasParaVender(onListo: (List<VentaBrief>) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val fuera = if (r == null) emptyList() else runCatching {
                r.relics().map { VentaBrief(retratar(it), AscentShop.sellPrice(r, it)) }
            }.getOrDefault(emptyList())
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /**
     * Vende esa reliquia (decision 540): se quita, se cobra y no vuelve a
     * salir en la run.  Contesta lo cobrado (0 si no se pudo), tus reliquias
     * que quedan y los creditos.
     */
    fun venderReliquia(id: String, onListo: (cobrado: Int, quedan: List<VentaBrief>, creditos: Int) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val cobrado = if (r == null) 0 else runCatching {
                r.relics().firstOrNull { it.id == id }?.let { AscentShop.sellRelic(r, it) } ?: 0
            }.getOrDefault(0)
            val quedan = if (r == null) emptyList() else runCatching {
                r.relics().map { VentaBrief(retratar(it), AscentShop.sellPrice(r, it)) }
            }.getOrDefault(emptyList())
            val creditos = r?.credits ?: 0
            NeoThreads.runLater { onListo(cobrado, quedan, creditos) }
        }
    }

    fun tienda(fila: Int, columna: Int, onListo: (List<ArticuloBrief>, creditos: Int) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val nodo = if (r == null) null else nodoDe(r, fila, columna)
            tiendaActual = if (r == null || nodo == null) {
                emptyList()
            } else {
                runCatching { AscentShop.stock(r, nodo) }.getOrDefault(emptyList())
            }
            val fuera = retratarTienda(r)
            val creditos = r?.credits ?: 0
            NeoThreads.runLater { onListo(fuera, creditos) }
        }
    }

    /**
     * Lo mismo que hay en el mostrador, retratado otra vez: al vender una
     * reliquia cambia lo que puedes pagar.  **No** [tienda], que monta un
     * escaparate NUEVO y volvia a poner a la venta lo ya comprado (decision 796).
     */
    fun refrescarTienda(onListo: (List<ArticuloBrief>, creditos: Int) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val fuera = retratarTienda(r)
            val creditos = r?.credits ?: 0
            NeoThreads.runLater { onListo(fuera, creditos) }
        }
    }

    /** SOLO desde el hilo del motor. */
    private fun retratarTienda(r: AscentRun?): List<ArticuloBrief> =
        tiendaActual.mapIndexed { i, item ->
            ArticuloBrief(
                indice = i,
                tipo = item.kind.name,
                carta = item.card?.let { DeckLoader.retratarCarta(it) },
                reliquia = item.relic?.let { retratar(it) },
                precio = item.price,
                vendido = item.isSold,
                puedoPagar = r != null && r.credits >= item.price,
                cuantasQuita = item.removals,
                pagado = item.isPaid,
            )
        }

    fun comprarEnTienda(indice: Int, onListo: (Boolean, List<ArticuloBrief>, creditos: Int) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val item = tiendaActual.getOrNull(indice)
            val ok = r != null && item != null && runCatching { AscentShop.buy(r, item) }.getOrDefault(false)
            val fuera = retratarTienda(r)
            val creditos = r?.credits ?: 0
            NeoThreads.runLater { onListo(ok, fuera, creditos) }
        }
    }

    /**
     * Paga por quitar una carta y la quita.
     *
     * ⚠️ Se cobra **una vez** aunque se quiten dos (Commander): lo que se
     * compra es el servicio, no cada carta.  De eso ya sabe `AscentShop`.
     */
    fun quitarPagando(
        indiceArticulo: Int,
        indiceCarta: Int,
        onListo: (Boolean, List<ArticuloBrief>, creditos: Int) -> Unit,
    ) {
        NeoThreads.onEngine {
            val r = run
            val item = tiendaActual.getOrNull(indiceArticulo)
            val carta = mazoActual.getOrNull(indiceCarta)
            val ok = r != null && item != null && carta != null &&
                runCatching { AscentShop.removeCard(r, item, carta) }.getOrDefault(false)
            val fuera = retratarTienda(r)
            val creditos = r?.credits ?: 0
            NeoThreads.runLater { onListo(ok, fuera, creditos) }
        }
    }

    // ---- duplicar una carta del mazo (decision 797) --------------------

    /** Las que admiten otra copia, en el orden en que se pintan.  Aparte de [mazoActual]: son otras. */
    private var duplicables: List<PaperCard> = emptyList()

    /** Las cartas del mazo de las que cabe otra copia: lo decide el jar (`AscentShop.duplicable`). */
    fun mazoParaDuplicar(onListo: (List<CardBrief>) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            duplicables = if (r == null) emptyList() else runCatching { AscentShop.duplicable(r) }.getOrDefault(emptyList())
            val fuera = duplicables.map { DeckLoader.retratarCarta(it) }
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /** Paga el servicio de duplicar y mete la copia.  `AscentShop` no cobra dos veces el mismo articulo. */
    fun duplicarPagando(
        indiceArticulo: Int,
        indiceCarta: Int,
        onListo: (Boolean, List<ArticuloBrief>, creditos: Int) -> Unit,
    ) {
        NeoThreads.onEngine {
            val r = run
            val item = tiendaActual.getOrNull(indiceArticulo)
            val carta = duplicables.getOrNull(indiceCarta)
            val ok = r != null && item != null && carta != null &&
                runCatching { AscentShop.duplicateCard(r, item, carta) }.getOrDefault(false)
            val fuera = retratarTienda(r)
            val creditos = r?.credits ?: 0
            NeoThreads.runLater { onListo(ok, fuera, creditos) }
        }
    }

    /** Con que se paga en el espejo, desde que se elige la opcion hasta que se hace la copia. */
    private var espejo: AscentEvent.Extra? = null

    /**
     * La copia del evento del espejo: aqui es donde se cobra.  Una sola vez:
     * dos toques seguidos llegan los dos, y el segundo ya no encuentra [espejo].
     */
    fun duplicarEnEvento(indiceCarta: Int, onListo: (Boolean, vida: Int, vidaMaxima: Int, creditos: Int) -> Unit) {
        NeoThreads.onEngine {
            val r = run ?: return@onEngine
            val como = espejo ?: return@onEngine
            val carta = duplicables.getOrNull(indiceCarta)
            val ok = carta != null && runCatching { AscentEvent.duplicate(r, como, carta) }.getOrDefault(false)
            if (ok) espejo = null
            val vida = r.life
            val tope = r.maxLife
            val creditos = r.credits
            NeoThreads.runLater { onListo(ok, vida, tope, creditos) }
        }
    }

    // ==================================================================
    //  Los eventos
    // ==================================================================

    data class OpcionEvento(
        val indice: Int,
        val texto: String,
        val disponible: Boolean,
        /** Por que no se puede, para decirlo en vez de dejar un boton muerto. */
        val motivo: String,
    )

    data class EventoBrief(
        val id: String,
        val titulo: String,
        val texto: String,
        val opciones: List<OpcionEvento>,
        val vida: Int,
        val vidaMaxima: Int,
        val creditos: Int,
    )

    /** Lo que ha pasado al elegir, y que pantalla hace falta despues. */
    data class ResultadoEvento(
        val texto: String,
        /** NONE, PICK_CARD, REMOVE_CARD, REMOVE_CARD_FREE, DUPLICATE_FOR_LIFE, DUPLICATE_FOR_CREDITS, FIGHT_HORDE. */
        val despues: String,
        val vida: Int,
        val vidaMaxima: Int,
        val creditos: Int,
    )

    private var eventoActual: AscentEvent? = null
    private var azarDelEvento: Random? = null

    fun evento(fila: Int, columna: Int, onListo: (EventoBrief?) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val nodo = if (r == null) null else nodoDe(r, fila, columna)
            if (r == null || nodo == null) {
                NeoThreads.runLater { onListo(null) }
                return@onEngine
            }
            // Sembrado con la clave del nodo: si se sorteara suelto, salir del
            // juego antes de elegir y volver daria otro evento - o sea tirar
            // los dados hasta que salga el que quieres.
            eventoActual = runCatching {
                Pruebas.eventoDePrueba?.let { AscentEvent.byId(it) } ?: AscentEvent.of(r, nodo)
            }.getOrNull()
            azarDelEvento = runCatching { AscentEvent.rng(r, nodo) }.getOrNull()
            val brief = eventoActual?.let { retratarEvento(r, it) }
            NeoThreads.runLater { onListo(brief) }
        }
    }

    /** SOLO desde el hilo del motor. */
    private fun retratarEvento(r: AscentRun, e: AscentEvent): EventoBrief = EventoBrief(
        id = e.id,
        titulo = NeoText.get(e.titleKey),
        texto = NeoText.get(e.textKey),
        opciones = e.choices.mapIndexed { i, c ->
            val puede = c.isAvailable(r)
            OpcionEvento(
                indice = i,
                texto = NeoText.get(c.labelKey, *c.getLabelArgs(r)),
                disponible = puede,
                motivo = if (puede || c.blockedKey == null) "" else NeoText.get(c.blockedKey),
            )
        },
        vida = r.life,
        vidaMaxima = r.maxLife,
        creditos = r.credits,
    )

    fun elegirEnEvento(indice: Int, onListo: (ResultadoEvento?) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val e = eventoActual
            val rnd = azarDelEvento
            if (r == null || e == null || rnd == null) {
                NeoThreads.runLater { onListo(null) }
                return@onEngine
            }
            val opcion = e.choices.getOrNull(indice)
            if (opcion == null || !opcion.isAvailable(r)) {
                NeoThreads.runLater { onListo(null) }
                return@onEngine
            }
            val outcome = runCatching { opcion.apply(r, rnd) }.getOrNull()
            espejo = outcome?.extra?.takeIf { it.name.startsWith("DUPLICATE") }
            val fuera = if (outcome == null) null else resultadoDe(r, outcome)
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    private fun resultadoDe(r: AscentRun, outcome: AscentEvent.Outcome) = ResultadoEvento(
        texto = NeoText.get(outcome.messageKey, *outcome.args),
        despues = outcome.extra.name,
        vida = r.life,
        vidaMaxima = r.maxLife,
        creditos = r.credits,
    )

    /**
     * La partida del evento de la Horda (decision 908, `AscentHorde` del jar).
     * La apuesta ya esta cobrada; las vidas de esta partida no son las de la run
     * y perderla no la acaba, asi que no pasa por [AscentMatch].
     *
     * @param onFallo no ha llegado a jugarse: la apuesta se ha devuelto y se puede elegir otra vez.
     * @param onFin   en el hilo de interfaz, con lo que hay que ensenyar.
     */
    fun jugarHorda(fila: Int, columna: Int, onFallo: (EventoBrief?, String) -> Unit, onFin: (ResultadoEvento) -> Unit) {
        MatchHub.marcarArrancando(true)
        NeoThreads.onEngine {
            val r = run ?: return@onEngine
            val nodo = nodoDe(r, fila, columna)
            val mio = mazoDeLaRun()
            val batalla = runCatching { forge.neo.ascent.AscentHorde.battle(r, nodo) }
                .onFailure { Log.e(TAG, "la Horda del evento no se ha podido montar", it) }
            val b = batalla.getOrNull()
            fun devolver(porque: String) {
                forge.neo.ascent.AscentHorde.refund(r)
                val otraVez = eventoActual?.let { retratarEvento(r, it) }
                NeoThreads.runLater { onFallo(otraVez, porque) }
            }
            if (nodo == null || mio == null || b == null) {
                MatchHub.marcarArrancando(false)
                devolver(batalla.exceptionOrNull()?.message.orEmpty())
                return@onEngine
            }
            NeoThreads.runLater {
                MatchLauncher.jugar(
                    listOf(mio) + b.seatDecks(), forge.neo.ascent.AscentHorde.format(r), asientos = b,
                    onFin = { ganado ->
                        NeoThreads.onEngine {
                            val fuera = resultadoDe(r, forge.neo.ascent.AscentHorde.settle(r, nodo, ganado))
                            NeoThreads.runLater { onFin(fuera) }
                        }
                    },
                    onListo = { fallo -> if (fallo != null) NeoThreads.onEngine { devolver(fallo) } },
                )
            }
        }
    }

    /**
     * Las tres cartas de un evento que da carta (`PICK_CARD`).
     *
     * Del **mismo pozo que los premios** a proposito: la rareza del acto y los
     * colores del mazo son las dos reglas que hacen que una carta ofrecida sea
     * una carta jugable, y valen igual venga de un combate o de un evento.
     */
    fun cartasDeEvento(onListo: (List<CardBrief>) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            val rnd = azarDelEvento
            premioCartas = if (r == null || rnd == null) emptyList() else runCatching {
                AscentRewards.offer(r, r.act, rnd, AscentRewards.CHOICES)
            }.getOrDefault(emptyList())
            val fuera = premioCartas.map { DeckLoader.retratarCarta(it) }
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    // ==================================================================
    //  El final de la run
    // ==================================================================

    data class Resumen(
        val ganada: Boolean,
        val commander: Boolean,
        val acto: Int,
        val nodos: Int,
        val vida: Int,
        val vidaMaxima: Int,
        val creditos: Int,
        val ascension: Int,
        val desbloqueada: Boolean,
        val reliquias: List<ReliquiaBrief>,
        val mazo: List<CardBrief>,
        val comandante: String?,
        /** Los hitos que esta run acaba de conseguir, con lo que abren. */
        val hitos: List<Pair<String, String>>,
        /**
         * Que trae el nivel recien desbloqueado.
         *
         * Sin esto el desbloqueo es un numero: no hay forma de saber si lo que
         * te acaban de dar es un escalon o un muro, y el premio de haber ganado
         * una run entera se queda en una pastilla.  Vacio si no hubo.
         */
        val efectoDesbloqueado: String,
        /** Runs completadas en total (no las de esta run: las de siempre). */
        val victoriasTotales: Int,
        /** Se perdio por cerrar la app a mitad de un combate (decision 545). */
        val cerradaAMedias: Boolean = false,
        /** El nivel infinito al que se llego, o 0 (decision 229). */
        val infinito: Int = 0,
        /** El record de profundidad de ese modo, despues de esta run. */
        val recordInfinito: Int = 0,
        /** Si esta run acaba de batir el record. */
        val nuevoRecord: Boolean = false,
        /**
         * Es la victoria, con la run TODAVIA VIVA: se ofrece seguir en modo
         * infinito, y las otras salidas la cierran ([cerrarGanada]).
         */
        val ofreceInfinito: Boolean = false,
        /** El codigo de la run, para retar a otro a la misma (decision 234). */
        val codigo: String? = null,
        /** Superado un reto: su racha (decision 242), y si es de semanas.  0 si no era un reto. */
        val racha: Int = 0,
        val rachaSemanal: Boolean = false,
    )

    /**
     * Se acabo la run: se hace la foto, se apuntan los desbloqueos y **se
     * borra**.
     *
     * El orden importa y no es negociable:
     *
     * 1. `AscentUnlocks.recordWin` ANTES de borrar - los desbloqueos viven en
     *    sus propias claves justo para no irse con la run, pero la Ascension a
     *    la que se jugo hay que leerla de la run.
     * 2. La FOTO antes de borrar - `discard()` se lleva el `.dck` y el bloque
     *    `ascent.*` entero, o sea **todo lo que el resumen tiene que ensenyar**.
     * 3. Los hitos se calculan A PARTIR de la foto.
     * 4. Y se borra **aqui**, no al volver al menu: si se dejara para despues,
     *    cerrar el juego en esta pantalla dejaria la run guardada y el modo
     *    ofreceria continuar una partida que ya se perdio - que es lo unico que
     *    un roguelike no puede permitirse.
     */
    /** La racha del reto que esta run acaba de superar, o null si no era un reto o no se gano (decision 242). */
    private fun rachaDe(s: AscentSummary): forge.neo.ascent.AscentChallenges.Streak? = runCatching {
        if (!s.isWon) return@runCatching null
        val tipo = forge.neo.ascent.AscentChallenges.kindOf(s.code) ?: return@runCatching null
        forge.neo.ascent.AscentChallenges.streakFor(tipo)
    }.getOrNull()

    fun terminar(ganada: Boolean, onListo: (Resumen?) -> Unit) = terminar(ganada, false, onListo)

    fun terminar(ganada: Boolean, cerradaAMedias: Boolean, onListo: (Resumen?) -> Unit) {
        NeoThreads.onEngine {
            val r = run
            if (r == null) {
                NeoThreads.runLater { onListo(null) }
                return@onEngine
            }
            // MODO INFINITO (decision 229).  Dos casos nuevos, y en los dos la
            // victoria ya cuenta: se apunta UNA vez, al caer el jefe final.
            val infinita = runCatching { r.isEndless }.getOrDefault(false)
            val completada = !infinita && ganada && runCatching { r.isCompleted }.getOrDefault(false)
            val conHitos: AscentSummary
            var ofrece = false
            if (infinita) {
                // Se acabo una run infinita: hasta donde llegaste y si es record.
                val nivel = r.endlessLevel()
                val record = runCatching { AscentUnlocks.recordEndless(r.mode, nivel) }.getOrDefault(false)
                val foto = AscentSummary.of(r, true, false)
                    .withEndlessRecord(AscentUnlocks.bestEndless(r.mode), record)
                conHitos = foto.withFeats(runCatching { AscentUnlocks.record(foto) }.getOrDefault(emptyList()))
                r.discard()
                run = null
            } else if (completada) {
                // La victoria: se apunta (una sola vez aunque se cierre la app
                // en el resumen) y la run NO se borra, que "Seguir" la necesita.
                var desbloqueada = false
                var nuevos: List<forge.neo.ascent.AscentFeat> = emptyList()
                if (!r.isVictoryRecorded) {
                    // Solo una run AL AZAR sube la Ascension (decision 240): la de un
                    // codigo o un reto no.  Lo decide `recordWin(run)`, del jar.
                    desbloqueada = runCatching { AscentUnlocks.recordWin(r) }.getOrDefault(false)
                    nuevos = runCatching { AscentUnlocks.record(AscentSummary.of(r, true, desbloqueada)) }
                        .getOrDefault(emptyList())
                    r.markVictoryRecorded()
                }
                conHitos = AscentSummary.of(r, true, desbloqueada).withFeats(nuevos)
                ofrece = true
            } else {
                val foto = AscentSummary.of(r, false, false)
                // Se apuntan tambien PERDIENDO: lo que la derrota se lleva es la
                // run, no lo que ya te habias ganado.
                val nuevos = runCatching { AscentUnlocks.record(foto) }.getOrDefault(emptyList())
                conHitos = foto.withFeats(nuevos)
                r.discard()
                run = null
            }
            Log.i(TAG, "run terminada: " + conHitos + if (ofrece) " (se ofrece el modo infinito)" else "")

            val fuera = Resumen(
                ganada = conHitos.isWon,
                commander = conHitos.mode == AscentRun.Mode.COMMANDER,
                acto = conHitos.act,
                nodos = conHitos.cleared,
                vida = conHitos.life,
                vidaMaxima = conHitos.maxLife,
                creditos = conHitos.credits,
                ascension = conHitos.ascension,
                desbloqueada = conHitos.isUnlocked,
                reliquias = conHitos.relics.map { retratar(it) },
                mazo = conHitos.deck.map { DeckLoader.retratarCarta(it) },
                comandante = conHitos.commander,
                hitos = conHitos.feats.map { NeoText.get(it.nameKey) to NeoText.get(it.opensKey) },
                efectoDesbloqueado = if (!conHitos.isUnlocked) "" else runCatching {
                    NeoText.get(AscentUnlocks.effectKey(conHitos.ascension + 1))
                }.getOrDefault(""),
                victoriasTotales = runCatching { AscentUnlocks.wins() }.getOrDefault(0),
                infinito = conHitos.endless,
                cerradaAMedias = cerradaAMedias,
                recordInfinito = conHitos.endlessBest,
                nuevoRecord = conHitos.isEndlessRecord,
                ofreceInfinito = ofrece,
                codigo = conHitos.code,
                racha = rachaDe(conHitos)?.current ?: 0,
                rachaSemanal = rachaDe(conHitos) != null &&
                    runCatching { forge.neo.ascent.AscentChallenges.kindOf(conHitos.code) == forge.neo.ascent.AscentChallenges.Kind.WEEKLY }.getOrDefault(false),
            )
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /**
     * Seguir la run ganada en modo infinito (decision 229): el primer acto de
     * despues del jefe final, con la vida llena y el mismo mazo.
     */
    fun seguirInfinito(onListo: (Boolean) -> Unit) {
        NeoThreads.onEngine {
            val ok = runCatching { run?.enterEndless() == true }.getOrDefault(false)
            Log.i(TAG, "modo infinito: " + ok + " " + run)
            NeoThreads.runLater { onListo(ok) }
        }
    }

    /** Salir del resumen de la victoria sin seguir: ahora si se borra la run. */
    fun cerrarGanada(onListo: () -> Unit) {
        NeoThreads.onEngine {
            runCatching { run?.discard() }
            run = null
            NeoThreads.runLater { onListo() }
        }
    }

    // ==================================================================
    //  Lo que necesita el duelo de un nodo
    // ==================================================================

    /** El plan del duelo de ese nodo, para ensenyarlo ANTES de pelear. */
    data class PlanBrief(
        val tipo: String,
        val rival: String,
        val caraDelRival: CardBrief?,
        val tuVida: Int,
        val vidaDelRival: Int,
        val perfilIa: String,
        val ventaja: Int,
        val reliquiasDelRival: List<CardBrief>,
        /** Cuantos rivales: 1 en un duelo, 3 en una mesa (decision 539). */
        val rivales: Int = 1,
    )

    fun planDe(fila: Int, columna: Int, onListo: (PlanBrief?) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching {
                val r = run ?: return@runCatching null
                val nodo = nodoDe(r, fila, columna) ?: return@runCatching null
                if (!AscentBattle.isBattle(nodo.kind)) return@runCatching null
                val plan = AscentBattle.plan(r, nodo)
                PlanBrief(
                    tipo = nodo.kind.name,
                    // En una mesa, los tres mazos: cada uno es una amenaza.
                    rival = plan.rivals.joinToString(" \u00b7 ") { AscentBattle.name(it.deck) },
                    caraDelRival = plan.opponentFace?.let { DeckLoader.retratarCarta(it) },
                    tuVida = plan.yourLife,
                    // La de cada uno: en la mesa son la misma (la del final
                    // puede subir la del primero, por el segundo aliento).
                    vidaDelRival = plan.opponentLife,
                    perfilIa = plan.aiProfile.orEmpty(),
                    ventaja = plan.opponentHeadStart.size,
                    reliquiasDelRival = plan.rivals.flatMap { it.relics }.map { DeckLoader.retratarCarta(it) },
                    rivales = plan.rivals.size,
                )
            }.getOrNull()
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /** SOLO para `AscentMatch`, que corre ya en el hilo del motor. */
    internal fun runAhora(): AscentRun? = run ?: AscentRun.current()?.also { run = it }

    internal fun nodoAhora(fila: Int, columna: Int): AscentNode? =
        runAhora()?.let { nodoDe(it, fila, columna) }

    /** Apunta la vida con la que se sale del duelo.  @return si la run sigue viva */
    internal fun anotarVida(vida: Int): Boolean =
        runAhora()?.recordLife(vida) ?: false

    internal fun mazoDeLaRun(): Deck? = runAhora()?.let { AscentDecks.load(it) }
}
