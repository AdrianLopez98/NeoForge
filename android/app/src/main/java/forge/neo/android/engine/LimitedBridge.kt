package forge.neo.android.engine

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import forge.neo.android.ui.tr
import android.util.Log
import forge.deck.Deck
import forge.deck.DeckGroup
import forge.item.PaperCard
import forge.neo.android.ui.CardBrief
import forge.neo.draft.DraftRun
import forge.neo.draft.NeoSealed
import forge.neo.match.NeoFormat

/**
 * LIMITADO: SELLADO Y DRAFT.  El unico puente al modo.
 *
 * Misma regla que `QuestBridge` y `AscentBridge` (decisiones 30 y 31), y por el
 * mismo motivo: **por aqui solo cruzan retratos inmutables**, nunca objetos
 * vivos del motor.  Todo lo que toca `FModel` corre en el hilo del MOTOR y
 * contesta en el de interfaz.
 *
 * **Y aqui no hay ni una regla de limitado escrita.**  Abrir sobres, montar el
 * pool, generar los siete rivales y llevar el marcador ya esta hecho en
 * `forge.neo.draft` del escritorio - 2.075 lineas **sin un solo import de
 * JavaFX**, o sea reutilizable tal cual (regla 2.2).  Lo que falta en Android
 * son las pantallas, no la logica.
 *
 * Lo que hace este fichero es traducir:
 *
 *   `NeoSealed`  abrir sobres y montar el evento
 *   `DraftRun`   el marcador: dos derrotas y se acaba, siete rivales
 *   `NeoFormat`  las reglas de mesa (40 cartas, 20 vidas, sin comandante)
 */
object LimitedBridge {

    private const val TAG = "NeoLimitado"

    /** Una expansion de la que se puede abrir un sobre. */
    data class Expansion(
        val codigo: String,
        val nombre: String,
        val anyo: Int,
        /** Si ya se draftea como Commander sin pedirlo: Commander Legends y compania (decision 913). */
        val deCommander: Boolean = false,
        /** "4 jugadores, dos cartas por pick" (decision 920), o null en las de siempre. */
        val picks: String? = null,
    )

    /**
     * UN BLOQUE DE FORGE (decision 179): su nombre y sus expansiones con sobre
     * ("KTK \u00b7 FRF").  Tal cual los trae Forge (`res/blockdata/blocks.txt`).
     */
    data class Bloque(val nombre: String, val codigos: String)

    fun bloques(onListo: (List<Bloque>) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching {
                forge.neo.draft.PackMix.blocks().map {
                    Bloque(it.name.orEmpty(), forge.neo.draft.PackMix.blockCodes(it))
                }
            }.getOrDefault(emptyList())
            Log.i(TAG, "bloques: " + fuera.size)
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /**
     * La mezcla de un bloque con [sobres] sobres, repartida como en el
     * escritorio (`PackMix.fromBlock`: primero la mas nueva, lo que sobra a la
     * mas vieja).  Solo lee datos ya cargados: se puede llamar desde la
     * interfaz.
     */
    fun repartoDeBloque(nombre: String, sobres: Int): List<Pair<String, Int>> = runCatching {
        val b = forge.model.FModel.getBlocks().firstOrNull { it.name == nombre }
        if (b == null) emptyList()
        else forge.neo.draft.PackMix.fromBlock(b, sobres).entries().map { it.key.code to it.value }
    }.getOrDefault(emptyList())

    /**
     * SOBRES AL AZAR (decision 389): [sobres] sobres de expansiones al azar,
     * `PackMix.random` del escritorio.  Otra llamada, otra tirada.
     */
    fun mezclaAlAzar(sobres: Int): List<Pair<String, Int>> = runCatching {
        forge.neo.draft.PackMix.random(sobres, java.util.Random()).entries().map { it.key.code to it.value }
    }.getOrDefault(emptyList())

    /** De (codigo, sobres) al `PackMix` del escritorio; null si falta alguna expansion. */
    private fun armarMezcla(mezcla: List<Pair<String, Int>>, bloque: String?): forge.neo.draft.PackMix? {
        val m = forge.neo.draft.PackMix()
        for ((codigo, n) in mezcla) {
            val ed = forge.model.FModel.getMagicDb().editions.get(codigo) ?: return null
            m.set(ed, n)
        }
        if (bloque != null) {
            forge.model.FModel.getBlocks().firstOrNull { it.name == bloque }?.let { m.setBlock(it) }
        }
        return if (m.isEmpty()) null else m
    }

    /**
     * Un evento guardado: tu pool, tus siete rivales y el marcador.
     *
     * @param quedan partidas que faltan, contadas por el motor
     *   (`DraftRun.getRemaining`): fuera de Arena baja tambien al perder.
     * @param derrotasParaAcabar viene del motor ([DraftRun.MAX_LOSSES]) y no de
     *   una constante nuestra: si el escritorio lo cambia, esto lo sigue.
     *   **Solo vale en modo Arena** ([arena]): fuera de el, perder no acaba
     *   nada y pintar "7/2" seria mentir.
     */
    data class Evento(
        val nombre: String,
        val victorias: Int,
        val derrotas: Int,
        val quedan: Int,
        val eliminado: Boolean,
        val completado: Boolean,
        val cartasEnMazo: Int,
        val cartasEnPool: Int,
        val derrotasParaAcabar: Int,
        /**
         * Si el evento va con las reglas de Arena: dos derrotas y se borra.
         *
         * Lo dice el motor (`DraftRun.isArena`), apagado de fabrica desde el
         * 23-09-2026 en el escritorio.  Aqui no hay casilla para encenderlo,
         * asi que lo normal es false - pero un evento traido del PC puede
         * venir con el puesto, y entonces el marcador tiene que contarlo.
         */
        val arena: Boolean,
        /**
         * De que expansion salio el pool, deducido de las propias cartas.
         *
         * No se guarda en ningun sitio - un `DeckGroup` es un nombre y unos
         * mazos - asi que se cuenta de donde vienen las cartas y gana la
         * mayoria. Importa: el pool de un sellado **es** su expansion, y sin
         * decirlo la lista son cinco eventos llamados "Sellado 1..5" sin nada
         * que los distinga.
         */
        val expansion: String,
        /** Contra quien va la siguiente ronda, tal y como lo llama el motor. */
        val siguienteRival: String,
        /**
         * Por que el mazo NO se puede jugar, ya en castellano, o null.
         *
         * Sale de `DeckContext.conformanceProblem`, que es el mismo juez que
         * usa el editor, traducido con el mismo `DeckProblem`. Escribirlo aqui
         * a mano ("menos de 40 cartas") seria inventar las reglas de
         * construccion en un segundo sitio - y ya se equivocarian entre ellas
         * el dia que el motor cambie el minimo.
         */
        val problema: String?,
        /**
         * Como se llama a la vista (decision 323): el nombre que le ha puesto el
         * jugador, los temas de Jumpstart o su nombre ("Sellado 3" en el idioma
         * de la app).  `nombre` sigue siendo la clave: con el se abre y se borra.
         */
        val titulo: String = nombre,
        /** El nombre que le ha puesto el jugador, o null (`DraftRun.getLabel`). */
        val etiqueta: String? = null,
        /** Los temas de un sellado de Jumpstart, "Goblins + Dinosaurs", o null. */
        val temas: String? = null,
        /**
         * Si la tanda va a partidas de cuatro, tu contra tres rivales (decision
         * 689, `DraftRun.isPods`): solo en un Commander Draft.  [quedan] cuenta
         * entonces PARTIDAS, no rivales.
         */
        val aCuatro: Boolean = false,
        /** Si se puede cambiar ahora: Commander Draft y antes de la primera partida. */
        val puedeACuatro: Boolean = false,
        /** Cada rival al mejor de 3, con banquillo (decision 826): el ajuste del escritorio. */
        val alMejorDe3: Boolean = false,
        /** Si la siguiente ronda puede ir al mejor de 3: contra uno, y no en un Commander Draft. */
        val puedeMejorDe3: Boolean = false,
        /** De que temporada es este draft (decision 771), o null si va suelto. */
        val temporada: Temporada? = null,
        /** Tu puesto en un draft suelto con clasificacion (decision 847), o null si no la tiene. */
        val puesto: String? = null,
        /** El codigo para compartir estos mismos sobres (decision 911), o null si es de antes o no es un draft. */
        val codigo: String? = null,
        /** Si es el reto del dia (decision 918). */
        val delDia: Boolean = false,
        /** Si ya hay algo que contar en una imagen (decision 918). */
        val compartible: Boolean = false,
    ) {
        val terminado: Boolean get() = eliminado || completado

        /** Si se puede empezar una ronda ahora mismo. */
        val jugable: Boolean get() = !terminado && problema == null && quedan > 0
    }

    // ------------------------------------------------------------------
    //  Crear un sellado
    // ------------------------------------------------------------------

    /**
     * LAS EXPANSIONES CON SOBRE, de la mas nueva a la mas vieja.
     *
     * El orden lo pone `NeoSealed.editions()`; aqui solo se retratan.  Y el
     * anyo sale de `Calendar`, **no de `Date.toString()`**: aquello empieza por
     * el dia de la semana y `.take(4)` daba "Fri" - es una trampa que este
     * proyecto ya se comio en la tienda de la Aventura.
     */
    fun expansiones(onListo: (List<Expansion>) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching {
                NeoSealed.editions().mapNotNull { e ->
                    val fecha = runCatching { e.date }.getOrNull()
                    val anyo = if (fecha == null) 0 else runCatching {
                        java.util.Calendar.getInstance().apply { time = fecha }
                            .get(java.util.Calendar.YEAR)
                    }.getOrDefault(0)
                    Expansion(e.code.orEmpty(), e.name.orEmpty(), anyo,
                        runCatching { forge.neo.draft.CommanderDraft.isNative(e) }.getOrDefault(false),
                        runCatching { forge.neo.draft.PickNote.of(e) }.getOrNull())
                }
            }.getOrDefault(emptyList())
            Log.i(TAG, "expansiones con sobre: " + fuera.size)
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /** Un nombre libre para el proximo evento.  Lo elige el motor. */
    fun nombreSugerido(onListo: (String) -> Unit) {
        NeoThreads.onEngine {
            val n = runCatching { NeoSealed.nextName() }.getOrDefault("Sellado")
            NeoThreads.runLater { onListo(n) }
        }
    }

    /**
     * MONTA UN SELLADO ENTERO y lo deja listo para jugar.
     *
     * `NeoSealed.create` hace las cuatro cosas: abre tus sobres, los guarda en
     * la banda - que es como Forge representa *"las cartas de las que aun tienes
     * que sacar el mazo"* -, y abre los pools de los siete rivales, cada uno
     * con su mazo montado por `SealedDeckBuilder`.
     *
     * El tuyo sale **vacio** desde el 23-09-2026, como en el Forge de PC: lo
     * montas en el editor, a mano o con "Montar solo".
     *
     * @param onListo el nombre del evento creado, o null con el motivo
     */
    fun crearSellado(
        nombre: String,
        codigoExpansion: String,
        sobres: Int,
        mezcla: List<Pair<String, Int>>? = null,
        bloque: String? = null,
        /** Un sobre de comandantes mas y mazos de 60, tambien los rivales (decision 913). */
        commander: Boolean = false,
        onListo: (String?, String?) -> Unit,
    ) {
        NeoThreads.onEngine {
            var fallo: String? = null
            var creado: String? = null
            try {
                val ed = forge.model.FModel.getMagicDb().editions.get(codigoExpansion)
                if (mezcla != null) {
                    // Sobres de VARIAS expansiones (decision 179).
                    val mix = armarMezcla(mezcla, bloque)
                    val grupo = if (mix == null) null else NeoSealed.create(nombre, mix, commander)
                    if (grupo == null) {
                        fallo = tr("No se han podido abrir sobres de {0}.", mix?.label() ?: "?")
                    } else {
                        creado = grupo.name
                        Log.i(TAG, "sellado creado: " + creado + " (" + mix?.label() + ")")
                    }
                } else if (ed == null) {
                    fallo = tr("No encuentro la expansi\u00f3n {0}.", codigoExpansion)
                } else {
                    val grupo = NeoSealed.create(nombre, forge.neo.draft.PackMix.of(ed, sobres), commander)
                    if (grupo == null) {
                        fallo = tr("No se han podido abrir sobres de {0}.", ed.name)
                    } else {
                        creado = grupo.name
                        Log.i(TAG, "sellado creado: " + creado + " (" + ed.code + ", " + sobres + " sobres)")
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "no se ha podido crear el sellado", t)
                fallo = t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje")
            }
            NeoThreads.runLater { onListo(creado, fallo) }
        }
    }

    // ------------------------------------------------------------------
    //  Jumpstart (decision 202)
    // ------------------------------------------------------------------

    /** Un producto de Jumpstart: su codigo, su nombre y los nombres de sus temas. */
    data class Jumpstart(
        val codigo: String, val nombre: String, val temas: List<String>,
        /** Los colores de cada tema (mascara WUBRG), por su nombre (decision 697). */
        val colores: Map<String, Int> = emptyMap(),
    )

    /**
     * LOS JUMPSTART QUE TRAE FORGE, del mas nuevo al mas viejo.  Los lee
     * `forge.neo.draft.Jumpstart` del jar, el mismo que usa el escritorio, de
     * `res/blockdata/blocks.txt`: aqui solo se retratan.
     */
    fun jumpstarts(onListo: (List<Jumpstart>) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching {
                forge.neo.draft.Jumpstart.products().map { p ->
                    // Con los colores de cada tema (decision 697): los de sus
                    // cartas que no son tierra, del jar.  Los 475 temas de los
                    // nueve productos, 22 ms en el escritorio.
                    Jumpstart(p.code, p.name, p.themes.map { it.name },
                        p.themes.associate { it.name to runCatching { forge.neo.draft.Jumpstart.colors(it) }.getOrDefault(0) })
                }
            }.getOrDefault(emptyList())
            Log.i(TAG, "jumpstarts: " + fuera.size)
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /**
     * MONTA UN SELLADO DE JUMPSTART: dos sobres tematicos para ti (los temas
     * elegidos, o al azar con null) y dos al azar para cada rival.  Dos sobres
     * de Jumpstart ya son un mazo de 40, asi que van al mazo y no a la banda:
     * se puede jugar sin pasar por el editor.
     *
     * @param onListo el nombre del evento creado, o null con el motivo
     */
    fun crearJumpstart(
        nombre: String,
        codigo: String,
        tema1: String?,
        tema2: String?,
        onListo: (String?, String?) -> Unit,
    ) {
        NeoThreads.onEngine {
            var fallo: String? = null
            var creado: String? = null
            try {
                val p = forge.neo.draft.Jumpstart.byCode(codigo)
                if (p == null) {
                    fallo = tr("No encuentro la expansi\u00f3n {0}.", codigo)
                } else {
                    val t1 = p.themes.firstOrNull { it.name == tema1 }
                    val t2 = p.themes.firstOrNull { it.name == tema2 }
                    val grupo = NeoSealed.createJumpstart(nombre, p, t1, t2)
                    if (grupo == null) {
                        fallo = tr("No se han podido abrir sobres de {0}.", p.name)
                    } else {
                        creado = grupo.name
                        Log.i(TAG, "jumpstart creado: " + creado + " (" + p.code + ")")
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "no se ha podido crear el jumpstart", t)
                fallo = t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje")
            }
            NeoThreads.runLater { onListo(creado, fallo) }
        }
    }

    // ------------------------------------------------------------------
    //  Los eventos guardados
    // ------------------------------------------------------------------

    fun eventos(tipo: DraftRun.Kind, onListo: (List<Evento>) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching {
                val guardados: Iterable<DeckGroup> =
                    if (tipo == DraftRun.Kind.SEALED) NeoSealed.saved() else forge.neo.draft.NeoDraft.saved()
                // EN EL ORDEN DEL JAR (decision 705, `DraftRun.sorted`): en curso
                // arriba, terminados al final, y en cada grupo el mas nuevo
                // primero.  El almacen de Forge los da por nombre.
                val orden = runCatching { DraftRun.sorted(tipo).map { it.name } }.getOrDefault(emptyList())
                guardados.mapNotNull { g -> g?.name?.let { retratar(it, tipo) } }
                    .sortedBy { e -> orden.indexOf(e.nombre).let { if (it < 0) Int.MAX_VALUE else it } }
            }.getOrDefault(emptyList())
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /** Un solo evento, recien leido.  Para refrescar el marcador tras jugar. */
    fun evento(nombre: String, tipo: DraftRun.Kind, onListo: (Evento?) -> Unit) {
        NeoThreads.onEngine {
            val e = runCatching { retratar(nombre, tipo) }.getOrNull()
            NeoThreads.runLater { onListo(e) }
        }
    }

    /**
     * EL RETRATO DE UN EVENTO, o null si ese evento ya no existe.
     *
     * ⚠️ **`DraftRun.of` NUNCA devuelve null**: construye uno con el nombre que
     * le des, exista o no.  Quien dice si el evento esta ahi es su `DeckGroup`,
     * o sea `getDeck()`.
     *
     * Sin esta comprobacion pasa algo peor que un fallo, porque no se parece a
     * uno: al eliminarte, `DraftRun.record` **borra el evento** (`discard()`),
     * y el `DraftRun` huerfano que queda tiene 0 victorias, 0 derrotas y
     * `opponents()` vacio... con lo cual `isCompleted()` es `0 >= 0` = **true**.
     * Encontrado jugando: pierdes la segunda ronda y la pantalla te felicita
     * con *"Completado. Enhorabuena."* y un mazo de cero cartas.
     */
    /**
     * A PARTIDAS DE CUATRO o no (decision 689): la casilla del evento.  Solo
     * cambia antes de la primera partida (`DraftRun.setPods` lo comprueba).
     */
    fun ponerACuatro(nombre: String, tipo: DraftRun.Kind, on: Boolean, onListo: (Evento?) -> Unit) {
        NeoThreads.onEngine {
            val e = runCatching {
                DraftRun.of(nombre, tipo).setPods(on)
                retratar(nombre, tipo)
            }.getOrNull()
            NeoThreads.runLater { onListo(e) }
        }
    }

    /** Al mejor de 3 o no (decision 826): el mismo ajuste que el escritorio, para la siguiente ronda. */
    fun ponerMejorDe3(nombre: String, tipo: DraftRun.Kind, on: Boolean, onListo: (Evento?) -> Unit) {
        NeoThreads.onEngine {
            val e = runCatching {
                forge.neo.NeoSettings.setBool(forge.neo.NeoSettings.DRAFT_BO3, on)
                forge.neo.NeoSettings.save()
                retratar(nombre, tipo)
            }.getOrNull()
            NeoThreads.runLater { onListo(e) }
        }
    }

    private fun retratar(nombre: String, tipo: DraftRun.Kind): Evento? {
        val run = DraftRun.of(nombre, tipo) ?: return null
        val mazo = runCatching { run.deck }.getOrNull() ?: return null
        return Evento(
            nombre = nombre,
            victorias = run.wins,
            derrotas = run.losses,
            quedan = run.remaining,
            eliminado = run.isEliminated,
            completado = run.isCompleted,
            cartasEnMazo = runCatching { mazo?.main?.countAll() ?: 0 }.getOrDefault(0),
            delDia = runCatching { run.dailyDay() != null }.getOrDefault(false),
            compartible = runCatching { forge.neo.draft.DraftShare.ready(run) }.getOrDefault(false),
            codigo = if (tipo == DraftRun.Kind.DRAFT) runCatching { run.code() }.getOrNull() else null,
            // La banda es el pool: lo que abriste y aun no has metido en el mazo.
            cartasEnPool = runCatching {
                mazo?.get(forge.deck.DeckSection.Sideboard)?.countAll() ?: 0
            }.getOrDefault(0),
            derrotasParaAcabar = DraftRun.MAX_LOSSES,
            arena = run.isArena,
            // Lo dice el jar (decision 845): se apunta al guardar el evento. Deducirlo
            // de las cartas ponia una expansion cualquiera en un cubo.
            expansion = runCatching { run.product() }.getOrDefault(""),
            // POR POSICION, NUNCA POR EL NOMBRE DEL MAZO.
            //
            // Parece que bastaria con `nextOpponent().name`, y los rivales de
            // un sellado hasta traen uno ("Rival 3")... pero `NeoSealed.create`
            // los bautiza ANTES de llamar a `rankAiDecks`, que los **reordena**
            // del peor al mejor.  O sea que el nombre se queda donde estaba y
            // la posicion no: en la segunda ronda de un sellado salia "ahora
            // toca Rival 7", que parece el ultimo y era el segundo.
            //
            // La cuenta buena es la que usa `nextOpponent()` por dentro:
            // `wins + losses`.  Y decirlo como "2 de 7" no es adorno - los
            // rivales van del peor al mejor, asi que la posicion ES la
            // dificultad de la ronda.
            aCuatro = runCatching { run.isPods }.getOrDefault(false),
            puedeACuatro = runCatching {
                !run.isOver && run.canChangeArena() && run.canPlayPods()
            }.getOrDefault(false),
            alMejorDe3 = runCatching { forge.neo.NeoSettings.bo3() }.getOrDefault(false),
            puedeMejorDe3 = runCatching {
                // El reto del dia va siempre a una: el mismo para todos (decision 918).
                !run.isOver && !run.isPods && run.dailyDay() == null &&
                    !forge.neo.draft.CommanderDraft.`is`(mazo)
            }.getOrDefault(false),
            siguienteRival = runCatching {
                val cuantos = run.opponents().size
                if (run.isPods && cuantos > 0) {
                    // Los tres de la partida que toca, contados desde 1.
                    val i = run.nextOpponentIndexes().map { it + 1 }
                    val asientos = runCatching { run.seats() }.getOrDefault(emptyList())
                    if (asientos.size == cuantos) {
                        // Con asientos (decision 695), por su nombre.
                        val n = run.nextOpponentIndexes().map { asientos[it].name }
                        return@runCatching tr("los rivales {0}, {1} y {2} de {3}", n[0], n[1], n[2], cuantos)
                    }
                    return@runCatching tr("los rivales {0}, {1} y {2} de {3}", i[0], i[1], i[2], cuantos)
                }
                val cual = (run.wins + run.losses + 1).coerceAtMost(maxOf(cuantos, 1))
                // En una temporada, su puesto ("n.\u00ba 1 de la temporada"): es
                // lo que hace que la ronda contra el lider pese (decision 771).
                val rango = run.nextOpponentIndexes().firstOrNull()?.let { puestoEnTemporada(run, it) }.orEmpty()
                // Con asientos (decision 695): quien es y donde se sento.
                val asientos = runCatching { run.seats() }.getOrDefault(emptyList())
                val quien = run.nextOpponentIndexes().firstOrNull()
                if (cuantos <= 0) ""
                else if (quien != null && quien < asientos.size)
                    tr("el rival {0} de {1}", cual, cuantos) + " (" + forge.neo.NeoText.get("draft.seat.who",
                        asientos[quien].name, forge.neo.draft.DraftSeats.whereSits(quien, asientos.size)) + ")" + rango
                else tr("el rival {0} de {1}", cual, cuantos) + rango
            }.getOrDefault(""),
            titulo = runCatching {
                val visto = run.displayName()
                val numero = run.defaultNumber()
                if (visto == nombre && numero > 0) tr("Sellado {0}", numero) else visto
            }.getOrDefault(nombre),
            etiqueta = runCatching { run.label }.getOrNull(),
            temas = runCatching { run.themes() }.getOrNull(),
            temporada = runCatching { retratarTemporada(nombre, run) }.getOrNull(),
            puesto = runCatching {
                if (run.season() != null || run.standings(tuNombre()).isEmpty()) null
                else puestoEnTemporada(run, -1).removePrefix("  \u00b7  ")
            }.getOrNull(),
            problema = runCatching {
                // El Commander Draft se mira con sus reglas (60 con el
                // comandante) y sin el pool de la banda (decision 671).
                if (forge.neo.draft.CommanderDraft.`is`(mazo)) {
                    forge.neo.deck.DeckProblem.translate(forge.neo.draft.CommanderDraft.problem(mazo))
                } else {
                    val formato = if (tipo == DraftRun.Kind.SEALED) NeoFormat.SELLADO else NeoFormat.DRAFT
                    forge.neo.deck.DeckProblem.translate(formato.conformanceProblem(mazo))
                }
            }.getOrNull(),
        )
    }

    /**
     * EL POOL DE UN EVENTO: lo que abriste, mazo y banda juntos.
     *
     * Se devuelven **retratos** y ordenado por coste, que es como se mira un
     * pool para montar: primero saber que hay barato.
     */
    fun pool(nombre: String, tipo: DraftRun.Kind, onListo: (List<CardBrief>, List<CardBrief>) -> Unit) {
        NeoThreads.onEngine {
            var enMazo: List<CardBrief> = emptyList()
            var enBanda: List<CardBrief> = emptyList()
            runCatching {
                val mazo = DraftRun.of(nombre, tipo)?.deck
                enMazo = cartas(mazo, forge.deck.DeckSection.Main)
                enBanda = cartas(mazo, forge.deck.DeckSection.Sideboard)
            }
            NeoThreads.runLater { onListo(enMazo, enBanda) }
        }
    }

    // ------------------------------------------------------------------
    //  EL RETO DEL DIA Y SU IMAGEN (decision 918)
    // ------------------------------------------------------------------

    /** El reto de hoy: que toca y como lo llevas. */
    class Diario(
        val dia: java.time.LocalDate,
        val expansion: String?,
        val fecha: String,
        /** Unas cartas de la expansion, para saber a que se va. */
        val muestra: List<CardBrief>,
        /** El evento guardado, para abrirlo, o null. */
        val evento: String?,
        val drafteado: Boolean,
        /** "5-2" cuando has jugado la tanda, o null. */
        val resultado: String?,
        /** "Racha: 3 dias", o vacio. */
        val racha: String,
    )

    /**
     * El ultimo leido, en un estado que la pestanya mira: se pide antes que los cubos, y
     * llega cuando la pantalla ya esta puesta.  Volver a pedirlo alli esperaba detras de ellos.
     */
    var retoLeido by androidx.compose.runtime.mutableStateOf<Diario?>(null)
        private set

    fun retoDelDia() {
        NeoThreads.onEngine {
            val dia = forge.neo.draft.DailyDraft.today()
            val desde = System.currentTimeMillis()
            val d = runCatching {
                val e = forge.neo.draft.DailyDraft.edition(dia)
                val como = forge.neo.draft.DailyDraft.status(dia)
                Diario(
                    dia, e?.name,
                    forge.neo.draft.PickNote.after(forge.neo.draft.DailyDraft.dateText(dia), forge.neo.draft.PickNote.of(e)),
                    forge.neo.draft.DailyDraft.showcase(e, 5).map { DeckLoader.retratarCarta(it) },
                    como.event, como.drafted, como.result, forge.neo.draft.DailyDraft.streakText(dia),
                )
            }.onFailure { Log.e(TAG, "el reto del dia no se puede leer", it) }
                .getOrElse { Diario(dia, null, "", emptyList(), null, false, null, "") }
            Log.i(TAG, "reto del " + dia + ": " + d.expansion + ", " + (System.currentTimeMillis() - desde) + " ms")
            NeoThreads.runLater { retoLeido = d }
        }
    }

    /** La imagen de un draft: que dice, donde va cada carta y las cartas, en el mismo orden. */
    class Foto(val que: forge.neo.draft.DraftShare, val cartas: List<CardBrief>)

    fun foto(nombre: String, tipo: DraftRun.Kind, onListo: (Foto?) -> Unit) {
        NeoThreads.onEngine {
            val f = runCatching {
                val que = forge.neo.draft.DraftShare.of(DraftRun.of(nombre, tipo), tuNombre())
                Foto(que, que.slots.map { DeckLoader.retratarCarta(it.card) })
            }.onFailure { Log.e(TAG, "la imagen del draft no se puede montar", it) }.getOrNull()
            NeoThreads.runLater { onListo(f) }
        }
    }

    private fun cartas(mazo: Deck?, seccion: forge.deck.DeckSection): List<CardBrief> {
        val pool = runCatching { mazo?.get(seccion) }.getOrNull() ?: return emptyList()
        val fuera = ArrayList<PaperCard>()
        for (e in pool) {
            repeat(e.value) { fuera.add(e.key) }
        }
        return fuera
            .sortedWith(
                compareBy(
                    { runCatching { it.rules.manaCost.cmc }.getOrDefault(0) },
                    { it.name.orEmpty() },
                )
            )
            .map { DeckLoader.retratarCarta(it) }
    }

    // ------------------------------------------------------------------
    //  EL DRAFT: pasar sobres
    // ------------------------------------------------------------------

    /**
     * EL SOBRE QUE TIENES DELANTE, retratado.
     *
     * Un retrato y no el `CardPool` vivo, igual que todo lo que cruza este
     * puente: el motor devuelve **un objeto distinto en cada llamada** y quien
     * lo guarde se queda con un sobre que ya no existe.
     *
     * @param indiceReal de cada carta pintada a su sitio en `currentCards()`.
     *   Va aparte porque el sobre se ordena para que se pueda leer - por color
     *   y coste - y sin esta tabla elegir la tercera carta de la pantalla
     *   cogeria la tercera del motor, que es otra.
     */
    data class Sobre(
        val ronda: Int,
        val pick: Int,
        val quedan: Int,
        val producto: String,
        val cartas: List<CardBrief>,
        val indiceReal: List<Int>,
        val cogidas: List<CardBrief>,
        val terminado: Boolean,
        /**
         * Lo cogido, las cartas del motor (decision 694): para ordenarlo y para
         * la curva (`PickedPool`, del jar).  Son de solo lectura.
         */
        val cogidasPapel: List<PaperCard> = emptyList(),
        /** Que picks (por posicion en [cogidas]) van al banquillo (decision 694). */
        val banquillo: Set<Int> = emptySet(),
        /** "Pasas a Ajani · recibes de Chandra" (decision 695), o null sin asientos. */
        val paso: String? = null,
        /** "Dos cartas por pick" (decision 920), o null en un draft normal. */
        val picks: String? = null,
        /** Los sobres de la mesa: tres, o los que diga el cubo (decision 826). */
        val sobres: Int = 3,
        /** El codigo de estos sobres (decision 911); null en los torneos de la Quest. */
        val codigo: String? = null,
    )

    /**
     * EL DRAFT EN CURSO.
     *
     * ⚠️ **Vive en memoria y solo en memoria** hasta que se guarda, exactamente
     * igual que en el escritorio: `NeoDraft` no persiste nada - lo hace
     * `save()`, al final. Si la aplicacion se cierra a mitad, el draft se
     * pierde. Por eso la pantalla avisa antes de salir en vez de dejar salir
     * con un toque.
     *
     * Solo lo toca el hilo del motor.
     */
    private var draft: forge.neo.draft.NeoDraft? = null

    /** Las cartas del sobre tal y como las tiene el motor, para poder elegir. */
    private var sobreVivo: List<PaperCard> = emptyList()

    /**
     * El reparto de lo cogido en mazo y banquillo MIENTRAS se draftea (decision
     * 694, Discord: *"a way to move cards to sideboard, organize by mana cost,
     * all while drafting"*).  El del escritorio (`PickedPool`): se le pasa al
     * draft en cada retrato, asi que tambien con el ultimo pick, antes de
     * guardar.  Solo lo toca el hilo del motor.
     */
    private var reparto = forge.neo.draft.PickedPool()

    /**
     * La temporada que se cobra al guardar este draft (decision 771): una nueva,
     * o el siguiente draft de una que ya existe.  Null en un draft suelto.  Como
     * en el escritorio (`NeoAppDraft.pendingSeason`).  Hilo del motor.
     */
    private var temporadaPendiente: forge.neo.draft.DraftSeason.Pending? = null

    fun hayDraftEnCurso(): Boolean = draft != null

    /**
     * UN DRAFT QUE NO ES DE ESTE MODO: el de un torneo de la Quest (decision
     * 351).  Lo abre `NeoQuestDrafts.enter` (que cobra la entrada) y aqui solo
     * se adopta, para que los picks vayan por la pantalla y el
     * [elegirDelSobre] de siempre.  En el hilo del MOTOR, como todo lo de `draft`.
     */
    internal fun empezarDraftExterno(d: forge.neo.draft.NeoDraft): Sobre {
        draft = d
        reparto = forge.neo.draft.PickedPool()
        return retratarSobre(d)
    }

    /**
     * Devuelve el draft adoptado y lo suelta: al terminarlo no se guarda como un
     * evento de Draft (lo cierra `NeoQuestDrafts.finishDraft`).  Hilo del MOTOR.
     */
    internal fun soltarDraftExterno(): forge.neo.draft.NeoDraft? {
        val d = draft
        soltarDraft()
        return d
    }

    /** Un cubo: su nombre, cuantas cartas tiene y si lo trajo el jugador de CubeCobra. */
    data class Cubo(
        val nombre: String,
        val cartas: Int,
        val importado: Boolean,
        /** Los jugadores de fabrica y los que da de si (decision 826, `CubeOptions`). */
        val jugadores: Int = 8,
        val maximo: Int = 8,
        /** Que parte son tierras, en %: sin basicas gratis, de ahi salen todas. */
        val tierras: Int = 0,
    )

    /**
     * Los cubos: los importados de CubeCobra delante (decision 503) y los que
     * trae Forge en `res/cube`.  `NeoDraft.cubes`, del jar, como el escritorio.
     */
    fun cubos(onListo: (List<Cubo>) -> Unit) {
        NeoThreads.onEngine {
            val fuera = runCatching {
                forge.neo.draft.NeoDraft.cubes().filter { !it.name.isNullOrBlank() }.map {
                    Cubo(
                        it.name, it.cardPool.countAll(), forge.neo.draft.CubeCobra.isImported(it),
                        forge.neo.draft.CubeOptions.defaultPlayers(it),
                        forge.neo.draft.CubeOptions.maxPlayers(it),
                        forge.neo.draft.CubeOptions.landPercent(it),
                    )
                }
            }.getOrDefault(emptyList())
            Log.i(TAG, "cubos: " + fuera.size)
            NeoThreads.runLater { onListo(fuera) }
        }
    }

    /**
     * IMPORTA UN CUBO DE CUBECOBRA (decision 503, Discord 25-10-2026).  Hace
     * red: en un hilo suyo, ni el del motor ni el de la pantalla.  Se descarga
     * una vez y queda guardado; despues sale en [cubos] sin internet.
     *
     * @param onListo el nombre con el que sale en la lista, o null con el motivo
     */
    fun importarCubo(texto: String, onListo: (String?, String?) -> Unit) {
        Thread({
            var nombre: String? = null
            var fallo: String? = null
            try {
                nombre = forge.neo.draft.CubeCobra.download(texto)
            } catch (e: forge.neo.draft.CubeCobra.ImportException) {
                Log.w(TAG, "CubeCobra: " + e.message)
                fallo = when (e.reason) {
                    forge.neo.draft.CubeCobra.Reason.BAD_ID -> forge.neo.NeoText.get("cube.import.badId")
                    forge.neo.draft.CubeCobra.Reason.NETWORK -> forge.neo.NeoText.get("cube.import.network")
                    else -> forge.neo.NeoText.get("cube.import.notFound")
                }
            } catch (t: Throwable) {
                Log.e(TAG, "CubeCobra", t)
                fallo = forge.neo.NeoText.get("cube.import.network")
            }
            NeoThreads.runLater { onListo(nombre, fallo) }
        }, "neo-cubecobra").apply { isDaemon = true }.start()
    }

    /** Quita un cubo importado (decision 503). */
    fun quitarCubo(nombre: String, onListo: () -> Unit) {
        NeoThreads.onEngine {
            runCatching {
                forge.neo.draft.NeoDraft.cubes().firstOrNull { it.name == nombre }
                    ?.let { forge.neo.draft.CubeCobra.delete(it) }
            }
            NeoThreads.runLater { onListo() }
        }
    }

    /**
     * MONTA UN SELLADO DE CUBO (decision 503): `NeoSealed.createCube`, del
     * jar.  Cada jugador abre sus sobres del cubo entero.
     */
    fun crearSelladoDeCubo(nombre: String, cubo: String, sobres: Int, commander: Boolean = false, onListo: (String?, String?) -> Unit) {
        NeoThreads.onEngine {
            var fallo: String? = null
            var creado: String? = null
            try {
                val c = forge.neo.draft.NeoDraft.cubes().firstOrNull { it.name == cubo }
                val grupo = if (c == null) null else NeoSealed.createCube(nombre, c, sobres, commander)
                if (grupo == null) {
                    fallo = tr("No se han podido abrir sobres de {0}.", cubo)
                } else {
                    creado = grupo.name
                    Log.i(TAG, "sellado de cubo creado: " + creado + " (" + cubo + ", " + sobres + " sobres)")
                }
            } catch (t: Throwable) {
                Log.e(TAG, "no se ha podido crear el sellado de cubo", t)
                fallo = t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje")
            }
            NeoThreads.runLater { onListo(creado, fallo) }
        }
    }

    /** Un nombre libre para el proximo draft. */
    fun nombreSugeridoDeDraft(onListo: (String) -> Unit) {
        NeoThreads.onEngine {
            // A mano y no en el escritorio porque `NeoDraft` no publica un
            // `nextName()` como `NeoSealed`, y esto no es una regla del draft:
            // es ponerle titulo a una pantalla.
            val n = runCatching {
                val puestos = forge.neo.draft.NeoDraft.saved().mapNotNull { it?.name }.toSet()
                (1..500).map { "Draft " + it }.firstOrNull { it !in puestos } ?: "Draft"
            }.getOrDefault("Draft")
            NeoThreads.runLater { onListo(n) }
        }
    }

    /** "Un sobre de comandantes y 4 sobres de Dominaria, dos cartas por pick": lo que se va a abrir (decision 913). */
    private fun resumenDeCommander(producto: String, sobres: Int): String =
        if (producto.isEmpty()) forge.neo.NeoText.get("draftNew.chosenAllCommander", sobres)
        else forge.neo.NeoText.get("draftNew.chosenCommander", producto, sobres)

    /** Lo mismo de lo que hay elegido en la pantalla; cuantos sobres, lo cuenta el jar. */
    fun resumenDeCommander(
        codigoExpansion: String?,
        mezcla: List<Pair<String, Int>>?,
        bloque: String?,
        onListo: (String) -> Unit,
    ) {
        NeoThreads.onEngine {
            val r = runCatching {
                if (mezcla != null) armarMezcla(mezcla, bloque)?.let {
                    resumenDeCommander(it.label(), forge.neo.draft.NeoDraft.commanderBoosters(it))
                } else forge.model.FModel.getMagicDb().editions.get(codigoExpansion.orEmpty())?.let {
                    resumenDeCommander(it.name, forge.neo.draft.NeoDraft.commanderBoosters(it))
                }
            }.getOrNull().orEmpty()
            NeoThreads.runLater { onListo(r) }
        }
    }

    /**
     * EMPIEZA UN DRAFT de una expansion (tres sobres) o de un cubo.
     *
     * Tres sobres de LA MISMA expansion y no `LimitedPoolType.Full`, que es lo
     * facil: con aquel cada sobre sale de una plantilla generica y en el mismo
     * sobre conviven una carta de 1994 y una de este anyo. Eso no es draftear
     * un set - con su curva, sus arquetipos y sus comunes buenas -, es abrir
     * cartas al azar.
     *
     * El caos (`LimitedPoolType.Chaos`) se deja fuera **a proposito**: por
     * dentro pregunta el tema con un `SGuiChoose`, o sea un dialogo del motor
     * levantado desde fuera de una partida. El cubo tiene el mismo problema y
     * ahi si hay solucion, porque el escritorio la dejo hecha (ver
     * `AndroidGuiBase.getChoices` y `NeoDraft.startCube`).
     */
    fun empezarDraft(
        codigoExpansion: String?,
        cubo: String?,
        mezcla: List<Pair<String, Int>>? = null,
        bloque: String? = null,
        /** Commander Draft (decision 690), jugadores y sin basicas gratis (decision 826). */
        opciones: forge.neo.draft.CubeOptions = forge.neo.draft.CubeOptions.DEFAULT,
        /** Cuantos drafts tiene la temporada que empieza con este, o 0 si va suelto (decision 771). */
        temporada: Int = 0,
        /** Commander Draft de una expansion o una mezcla (decision 913); un cubo lo dice en [opciones]. */
        commander: Boolean = false,
        onListo: (Sobre?, String?) -> Unit,
    ) {
        NeoThreads.onEngine {
            var fallo: String? = null
            var primero: Sobre? = null
            try {
                soltarDraft()
                val mix = if (mezcla != null) armarMezcla(mezcla, bloque) else null
                val ed = if (mezcla == null && cubo.isNullOrBlank() && !codigoExpansion.isNullOrBlank())
                    forge.model.FModel.getMagicDb().editions.get(codigoExpansion) else null
                val nuevo = when {
                    // Sobres de VARIAS expansiones (decision 179): un codigo
                    // por sobre, en orden.  La misma llamada del motor.
                    mezcla != null -> mix?.let {
                        if (commander) forge.neo.draft.NeoDraft.startCommander(it) else forge.neo.draft.NeoDraft.start(it)
                    }
                    !cubo.isNullOrBlank() -> forge.neo.draft.NeoDraft.startCube(cubo, opciones)
                    ed != null -> if (commander) forge.neo.draft.NeoDraft.startCommander(ed) else forge.neo.draft.NeoDraft.start(ed)
                    else -> null
                }
                // Una temporada (decision 771): se apunta el producto para abrir
                // los mismos sobres en cada draft.  Se cobra al guardar.
                if (nuevo != null && temporada > 0) {
                    val spec = when {
                        mix != null -> forge.neo.draft.DraftSeason.specOf(mix)
                        !cubo.isNullOrBlank() -> forge.neo.draft.DraftSeason.specOfCube(cubo, opciones)
                        ed != null -> forge.neo.draft.DraftSeason.specOf(ed)
                        else -> null
                    }?.let { if (commander) forge.neo.draft.DraftSeason.commander(it) else it }
                    if (spec != null) {
                        temporadaPendiente = forge.neo.draft.DraftSeason.Pending.newSeason(spec, nuevo.productName(), temporada)
                    }
                }
                if (nuevo == null) {
                    fallo = tr("No se han podido montar los sobres de {0}.", cubo ?: codigoExpansion ?: "?")
                } else {
                    draft = nuevo
                    primero = retratarSobre(nuevo)
                    Log.i(TAG, "draft empezado: " + nuevo.productName())
                }
            } catch (t: Throwable) {
                Log.e(TAG, "el draft no arranco", t)
                soltarDraft()
                fallo = t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje")
            }
            val r = primero
            val f = fallo
            NeoThreads.runLater { onListo(r, f) }
        }
    }

    /**
     * LO QUE DICE UN CODIGO PEGADO (decision 911), antes de abrir nada.
     *
     * @param lineas de que es: la expansion o el cubo, y sus opciones
     * @param problema por que no se puede jugar aqui, ya escrito, o null si se puede
     */
    data class CodigoDeDraft(val texto: String, val lineas: List<String>, val problema: String?)

    /** La receta del ultimo codigo leido: leerla otra vez recorre todos los cubos.  Hilo del motor. */
    private var receta: forge.neo.draft.DraftSeed? = null

    private fun enTexto(problema: Array<Any?>): String =
        forge.neo.NeoText.get(problema[0] as String, *problema.drop(1).toTypedArray())

    /** Lee el codigo que se ha pegado.  Lo mismo que el escritorio (`DraftSetupScreen.refreshCode`). */
    fun leerCodigo(texto: String, onListo: (CodigoDeDraft) -> Unit) {
        NeoThreads.onEngine {
            val r = runCatching {
                val leido = forge.neo.draft.DraftSeed.parse(texto)
                receta = leido.recipe
                val problema = if (leido.ok()) leido.recipe.problem() else arrayOf<Any?>(leido.error)
                if (problema != null) return@runCatching CodigoDeDraft(texto, emptyList(), enTexto(problema))
                val lineas = mutableListOf<String>()
                val cubo = leido.recipe.cubeOptions()
                lineas += when {
                    cubo != null -> leido.recipe.productName()
                    leido.recipe.isCommander ->
                        resumenDeCommander(leido.recipe.productName(), leido.recipe.commanderBoosters())
                    leido.recipe.isAllCards -> forge.neo.NeoText.get("draftNew.chosenAll")
                    else -> forge.neo.NeoText.get("draftNew.chosen", leido.recipe.productName())
                }
                if (cubo != null) {
                    if (cubo.players > 0) lineas += forge.neo.NeoText.get("draft.seed.players", cubo.players)
                    if (cubo.commander) lineas += forge.neo.NeoText.get("draft.seed.commander")
                    if (cubo.noBasics) lineas += forge.neo.NeoText.get("draft.seed.noBasics")
                }
                CodigoDeDraft(texto, lineas, null)
            }.getOrElse {
                Log.e(TAG, "el codigo no se ha podido leer", it)
                receta = null
                CodigoDeDraft(texto, emptyList(), forge.neo.NeoText.get("draft.seed.err.bad"))
            }
            NeoThreads.runLater { onListo(r) }
        }
    }

    /** EMPIEZA EL DRAFT DE UN CODIGO: los mismos sobres que quien lo compartio, o por que no. */
    fun empezarConCodigo(onListo: (Sobre?, String?) -> Unit) = empezarCompartido(onListo) {
        val abierto = receta?.start()
        abierto?.draft to (abierto?.problem ?: arrayOf<Any?>("draft.seed.err.open"))
    }

    /** EMPIEZA EL RETO DE ESE DIA (decision 918): los mismos sobres para todos. */
    fun empezarDelDia(dia: java.time.LocalDate, onListo: (Sobre?, String?) -> Unit) = empezarCompartido(onListo) {
        forge.neo.draft.DailyDraft.start(dia) to arrayOf<Any?>("draft.daily.none")
    }

    private fun empezarCompartido(
        onListo: (Sobre?, String?) -> Unit,
        abrir: () -> Pair<forge.neo.draft.NeoDraft?, Array<Any?>>,
    ) {
        NeoThreads.onEngine {
            var primero: Sobre? = null
            var fallo: String? = null
            try {
                soltarDraft()
                val (nuevo, problema) = abrir()
                if (nuevo == null) {
                    fallo = enTexto(problema)
                } else {
                    draft = nuevo
                    primero = retratarSobre(nuevo)
                    Log.i(TAG, "draft empezado con codigo: " + nuevo.code())
                }
            } catch (t: Throwable) {
                Log.e(TAG, "el draft del codigo no arranco", t)
                soltarDraft()
                fallo = t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje")
            }
            NeoThreads.runLater { onListo(primero, fallo) }
        }
    }

    /**
     * COGE UNA CARTA del sobre y pasa al siguiente.
     *
     * @param indice el de [Sobre.indiceReal], no el de la pantalla
     *
     * ⚠️ La carta que se coge **puede no ser la pedida**, y no es un fallo: hay
     * cartas que cambian el propio draft (el Archdemon of Paliano te obliga a
     * coger la primera, Lore Seeker te hace saltarte un pick). Lo resuelve
     * `NeoDraft.pick`, que es quien sabe de eso; aqui solo se repinta con lo
     * que haya quedado.
     */
    fun elegirDelSobre(indice: Int, onListo: (Sobre?) -> Unit) {
        NeoThreads.onEngine {
            val d = draft
            if (d == null) {
                NeoThreads.runLater { onListo(null) }
                return@onEngine
            }
            runCatching {
                val carta = sobreVivo.getOrNull(indice)
                if (carta == null) d.skip() else d.pick(carta)
            }.onFailure { Log.e(TAG, "el pick revent\u00f3", it) }
            val ahora = runCatching { retratarSobre(d) }.getOrNull()
            NeoThreads.runLater { onListo(ahora) }
        }
    }

    /**
     * GUARDA EL DRAFT: tu pool y los siete mazos que draftearon los rivales.
     *
     * Lo de los rivales no es adorno: sus mazos los monta el motor con lo que
     * fueron cogiendo **a tu lado, pick a pick**. Es lo que hace que jugar un
     * draft signifique algo, y es la razon de que esto sea un `DeckGroup` y no
     * un mazo.
     */
    fun guardarDraft(nombre: String, onListo: (String?, String?) -> Unit) {
        NeoThreads.onEngine {
            var creado: String? = null
            var fallo: String? = null
            try {
                val d = draft
                if (d == null) {
                    fallo = tr("No hay ning\u00fan draft en curso.")
                } else {
                    // En una temporada se llama "Temporada 1 \u00b7 Draft 2", si esta libre.
                    val pendiente = temporadaPendiente
                    val propio = runCatching { pendiente?.suggestedName() }.getOrNull()
                    val libre = propio != null && runCatching {
                        forge.neo.draft.NeoDraft.saved().none { it?.name == propio }
                    }.getOrDefault(false)
                    // El reto del dia ya tiene nombre: el suyo y su fecha (decision 918).
                    val dia = d.daily()
                    val grupo = d.save(
                        if (dia != null) forge.neo.draft.DailyDraft.eventName(dia) else if (libre) propio else nombre,
                    )
                    if (grupo == null) {
                        fallo = tr("No se ha podido guardar el draft.")
                    } else {
                        creado = grupo.name
                        Log.i(TAG, "draft guardado: " + creado)
                        if (pendiente != null) {
                            runCatching { pendiente.attach(grupo.name, d) }
                                .onFailure { Log.e(TAG, "la temporada no se apunto", it) }
                        }
                        soltarDraft()
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "no se ha podido guardar el draft", t)
                fallo = t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje")
            }
            val c = creado
            val f = fallo
            NeoThreads.runLater { onListo(c, f) }
        }
    }

    /** Tira el draft a medias.  Lo pide el jugador, nunca solo. */
    fun abandonarDraft(onListo: () -> Unit) {
        NeoThreads.onEngine {
            Log.i(TAG, "draft abandonado a medias")
            soltarDraft()
            NeoThreads.runLater { onListo() }
        }
    }

    private fun soltarDraft() {
        draft = null
        temporadaPendiente = null
        sobreVivo = emptyList()
        reparto = forge.neo.draft.PickedPool()
    }

    /**
     * Pasa el pick numero [pick] (posicion en [Sobre.cogidas]) al mazo o al
     * banquillo, y se lo dice al draft.  Contesta el banquillo nuevo.
     */
    fun cambiarDeLado(pick: Int, onListo: (Set<Int>) -> Unit) {
        NeoThreads.onEngine {
            val d = draft
            val ahora = if (d == null) emptySet() else runCatching {
                reparto.toggle(pick)
                reparto.planInto(d, d.picked())
                reparto.sideboard()
            }.getOrDefault(emptySet())
            NeoThreads.runLater { onListo(ahora) }
        }
    }

    /**
     * El sobre, ordenado para que se pueda leer.
     *
     * Como en Arena (decision 375; Discord, 15-10-2026: *"sorted by rarity with
     * the land at the end"*): por rareza, de mitica a comun, y dentro de cada una
     * por color y coste, que es como lo ordenaba esto antes - lo siguiente que
     * decide un pick es de que color va a ir el mazo.  La basica, al final.  Lo
     * decide el jar (`PackOrder`), el mismo orden que el escritorio.  Tal y como
     * lo manda el motor - orden de impresion - habia que recorrerlo entero con la
     * vista en cada uno de los cuarenta y cinco picks.
     */
    private fun retratarSobre(d: forge.neo.draft.NeoDraft): Sobre {
        val vivas = runCatching { d.currentCards() }.getOrDefault(emptyList())
        sobreVivo = vivas

        val orden: List<Int> = runCatching { forge.neo.draft.PackOrder.order(vivas) }
            .getOrDefault(vivas.indices.toList())
        val cogidas = runCatching { d.picked() }.getOrDefault(emptyList())
        // El reparto, al draft en cada retrato: tambien el del ultimo pick,
        // que es lo que se guarda (decision 694).
        runCatching { reparto.planInto(d, cogidas) }
        return Sobre(
            ronda = runCatching { d.round() }.getOrDefault(0),
            pick = runCatching { d.pickNumber() }.getOrDefault(0),
            quedan = runCatching { d.cardsLeft() }.getOrDefault(0),
            producto = runCatching { d.productName().orEmpty() }.getOrDefault(""),
            // La nota de draft de Forge en cada una; si se ve, lo decide la
            // pantalla: con el ajuste (672) o con el boton de ese sobre (910).
            cartas = orden.map { i ->
                DeckLoader.retratarCarta(vivas[i]).let { b ->
                    b.copy(notaDraft = forge.neo.draft.DraftRank.shown(vivas[i]))
                }
            },
            indiceReal = orden,
            cogidas = cogidas.map { DeckLoader.retratarCarta(it) },
            terminado = runCatching { d.isDone } .getOrDefault(true),
            cogidasPapel = cogidas,
            banquillo = reparto.sideboard(),
            paso = runCatching { d.passNote() }.getOrNull(),
            picks = runCatching { d.pickNote() }.getOrNull(),
            sobres = runCatching { d.packs() }.getOrDefault(3),
            codigo = runCatching { d.code() }.getOrNull(),
        )
    }

    // ------------------------------------------------------------------
    //  Jugar una ronda
    // ------------------------------------------------------------------

    /**
     * ARRANCA LA SIGUIENTE RONDA del evento.
     *
     * El rival lo elige `DraftRun.nextOpponent()`: son los siete pools que se
     * abrieron al crear el evento, **no preconstruidos**.  Eso es lo que hace
     * que un limitado tenga sentido - te enfrentas a mazos del mismo tamanyo y
     * de las mismas cartas.
     *
     * ⚠️ El evento se marca como **el actual** antes de jugar
     * (`makeCurrent`): es lo que permite que al acabar la partida se sepa a
     * que marcador apuntar el resultado, igual que hace el escritorio.
     */
    fun jugarRonda(
        nombre: String,
        tipo: DraftRun.Kind,
        onFin: (Boolean) -> Unit,
        onListo: (String?) -> Unit,
    ) {
        NeoThreads.onEngine {
            val fallo = try {
                val run = DraftRun.of(nombre, tipo)
                val mio = run?.deck
                // Uno, o los tres de la ronda si va a partidas de cuatro (decision 689).
                val rivales = run?.nextOpponents().orEmpty()
                val rival = rivales.firstOrNull()
                when {
                    // `of` nunca devuelve null (construye uno con el nombre
                    // que le des); quien dice si el evento existe es su mazo.
                    mio == null -> tr("Ese evento ya no existe.")
                    mio.main.countAll() == 0 ->
                        tr("Ese evento no tiene mazo montado todav\u00eda.")
                    rival == null -> tr("No quedan rivales en este evento.")
                    else -> {
                        run.makeCurrent()
                        actual = nombre to tipo
                        Log.i(TAG, "ronda de " + nombre + " contra " + rivales.joinToString { nombreDe(it) })
                        null.also {
                            MatchLauncher.jugar(
                                listOf(mio) + rivales,
                                if (tipo == DraftRun.Kind.SEALED) NeoFormat.SELLADO else NeoFormat.DRAFT,
                                "",
                                // Abandonar CONCEDE (`MatchHub.abandonar`), asi
                                // que salirse llega aqui como derrota sin un
                                // solo caso especial - que es justo la regla que
                                // la Aventura aprendio por las malas.
                                onFin,
                                // AL MEJOR DE 3 (decision 826), como el escritorio:
                                // contra un rival y nunca en un Commander Draft.
                                // En el reto del dia, siempre a una (lo dice el jar).
                                partidas = run.gamesPerMatch(rivales.size),
                                // COMMANDER DRAFT (decision 671): reglas de
                                // Commander, como el escritorio.
                                asientos = asientosDe(run, mio, if (tipo == DraftRun.Kind.SEALED) NeoFormat.SELLADO else NeoFormat.DRAFT),
                            ) { f -> NeoThreads.runLater { onListo(f) } }
                        }
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "la ronda no arranco", t)
                t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje")
            }
            // Solo se contesta aqui si hubo fallo ANTES de lanzar: si se lanzo,
            // contesta el propio MatchLauncher con su resultado.
            if (fallo != null) NeoThreads.runLater { onListo(fallo) }
        }
    }

    /**
     * Quien monta los asientos de la ronda: el Commander Draft pone sus reglas
     * (decision 671) y, si el draft tiene asientos con nombre (decision 695,
     * `DraftSeats`), cada rival se sienta con el suyo.  Sin nada de eso, null:
     * como siempre.
     */
    private fun asientosDe(run: DraftRun, mio: Deck, formato: NeoFormat): forge.neo.match.NeoGame.Seating? {
        val base = if (forge.neo.draft.CommanderDraft.`is`(mio)) forge.neo.draft.CommanderDraft.seating() else null
        val asientos = runCatching { run.seats() }.getOrDefault(emptyList())
        if (asientos.isEmpty()) return base
        return forge.neo.draft.DraftSeats.seating(
            base, formato, forge.neo.draft.DraftSeats.chairs(asientos, run.nextOpponentIndexes()),
        ) { seat, perfil -> Rivales.sentarAsiento(seat, perfil) }
    }

    /**
     * Como llamar a un mazo rival en el registro.
     *
     * Los mazos que el motor monta para los siete rivales de un DRAFT salen sin
     * nombre de verdad: `BoosterDeckBuilder` les deja el `toString()` de su
     * `DeckColors`, o sea `forge.gamemodes.limited.DeckColors@8fce0ed`. No
     * rompe nada - el nombre del JUGADOR lo pone `MatchLauncher` - pero en el
     * registro es basura, y una linea de registro que no se puede leer es una
     * sesion de depuracion perdida.
     */
    private fun nombreDe(mazo: Deck?): String {
        val n = runCatching { mazo?.name.orEmpty() }.getOrDefault("")
        return if (n.isBlank() || n.contains("@")) "un mazo drafteado" else n
    }

    /** Que evento esta jugando una ronda ahora mismo, para apuntarle el resultado. */
    @Volatile
    private var actual: Pair<String, DraftRun.Kind>? = null

    /**
     * APUNTA EL RESULTADO de la ronda que acaba de terminar.
     *
     * Se llama al cerrar la mesa y no al ganar: una partida se puede abandonar,
     * y abandonar **cuenta como derrota** - es la misma regla que la Aventura
     * aprendio por las malas (ver las trampas conocidas).
     *
     * @param gane null = no se sabe quien gano (la partida no llego a terminar)
     */
    fun anotarRonda(gane: Boolean?, onListo: (Evento?, String?) -> Unit) {
        val quien = actual
        if (quien == null || gane == null) {
            NeoThreads.runLater { onListo(null, null) }
            return
        }
        actual = null
        NeoThreads.onEngine {
            var e: Evento? = null
            var desenlace: String? = null
            runCatching {
                val run = DraftRun.of(quien.first, quien.second)
                // El marcador ANTES de anotar.  Hace falta porque
                // `DraftRun.record` **borra el evento** al eliminarte (su
                // `discard()`), y a partir de ahi ya no hay a quien preguntarle
                // como acabo: el retrato sale null y la pantalla volveria a la
                // lista sin decir una palabra, como si no hubiera pasado nada.
                val victorias = (run?.wins ?: 0) + (if (gane) 1 else 0)
                val derrotas = (run?.losses ?: 0) + (if (gane) 0 else 1)

                run?.record(gane)
                Log.i(TAG, "ronda anotada en " + quien.first + ": " + (if (gane) "victoria" else "derrota"))

                e = retratar(quien.first, quien.second)
                if (e == null) {
                    desenlace = if (derrotas >= DraftRun.MAX_LOSSES) {
                        tr("Eliminado de {0} con {1} derrotas. El evento se cierra: abre otros sobres para volver a empezar.", quien.first, derrotas)
                    } else {
                        tr("Completado {0} con {1} victorias. El evento se cierra.", quien.first, victorias)
                    }
                }
            }
            NeoThreads.runLater { onListo(e, desenlace) }
        }
    }

    // ------------------------------------------------------------------
    //  Temporadas de draft (decision 771)
    // ------------------------------------------------------------------

    /**
     * La temporada de un draft, tal y como se pinta en su evento.
     *
     * La logica entera es del jar (`forge.neo.draft.DraftSeason`, la misma del
     * escritorio): los mismos siete rivales en los mismos asientos draft tras
     * draft, y sus partidas entre ellos simuladas por la fuerza del mazo.  Tus
     * partidas se apuntan solas: `DraftRun.record` ya avisa a la temporada.
     * Los textos salen de `NeoText`, los mismos once idiomas que el PC.
     */
    data class Temporada(
        /** "Temporada 1 \u00b7 Draft 2 de 5 \u00b7 Dominaria (DOM)". */
        val linea: String,
        /** "Temporada 1 \u00b7 Draft 2 de 5", para la lista. */
        val corta: String,
        /** Tu puesto: "n.\u00ba 2 de la temporada (5-3)", o vacio. */
        val tuPuesto: String,
        /** Si este draft esta jugado y toca abrir el siguiente. */
        val puedeSiguiente: Boolean,
        /** "Siguiente draft (3 de 5)" o "Clasificacion". */
        val textoSiguiente: String,
        val terminada: Boolean,
    )

    /** Una fila de la clasificacion. */
    data class FilaTemporada(
        val puesto: Int,
        val nombre: String,
        val tu: Boolean,
        /** Primero de verdad: con partidas jugadas (a 0-0 todos son el 1). */
        val lider: Boolean,
        val temporada: String,
        val draft: String,
        /** En el draft en curso: 1 le ganaste, -1 te gano, 0 sin jugar (decision 846). */
        val contraTi: Int = 0,
    )

    /** La clasificacion entera, para [forge.neo.android.ui.TemporadaScreen]. */
    data class Clasificacion(
        val titulo: String,
        val subtitulo: String,
        /** "\u00a1Has ganado la temporada!" / "Campeon de la temporada: X", o null si sigue. */
        val campeon: String?,
        val ganaste: Boolean,
        /** "Has acabado n.\u00ba 3 con 9-5.", o null. */
        val tuFinal: String?,
        val filas: List<FilaTemporada>,
        val terminada: Boolean,
        val puedeSiguiente: Boolean,
        val textoSiguiente: String,
        /** El evento del draft en curso (para "Abrir"), o null. */
        val eventoActual: String?,
        /** De un draft suelto (decision 847): una sola columna y nada que borrar. */
        val suelta: Boolean = false,
    )

    private fun tuNombre(): String =
        runCatching { forge.neo.look.NeoLook.playerName() }.getOrDefault("")

    /** "  \u00b7  n.\u00ba 1 de la temporada (6-2)  \u2605 lidera la temporada", o vacio. */
    private fun puestoEnTemporada(run: DraftRun, bot: Int): String {
        val t = run.season()
        val s = (if (t != null) t.standingOf(bot, tuNombre())
            else run.standings(tuNombre()).firstOrNull { it.bot == bot }) ?: return ""
        // Sin partidas jugadas, "n.o 1 (0-0)" no dice nada: todos lo son.
        if (!s.played()) return ""
        return "  \u00b7  " + forge.neo.NeoText.get(if (t != null) "season.rank" else "draft.rank", s.position, s.wins, s.losses) +
            (if (s.leads() && !s.isYou) "  " + forge.neo.NeoText.get(if (t != null) "season.leaderMark" else "draft.leaderMark") else "")
    }

    private fun retratarTemporada(nombre: String, run: DraftRun): Temporada? {
        val t = run.season() ?: return null
        val n = t.draftNumber(nombre)
        val corta = t.label() + " \u00b7 " + forge.neo.NeoText.get("season.progress", n, t.total(), "")
            .replace(Regex("[\\s\u00b7]+$"), "")
        return Temporada(
            linea = t.label() + "  \u00b7  " + forge.neo.NeoText.get("season.progress", n, t.total(), t.productName()),
            corta = corta,
            tuPuesto = puestoEnTemporada(run, -1).removePrefix("  \u00b7  "),
            puedeSiguiente = t.canStartNext(),
            textoSiguiente = if (t.canStartNext())
                forge.neo.NeoText.get("season.next", t.started() + 1, t.total())
            else forge.neo.NeoText.get("season.standings"),
            terminada = t.isOver,
        )
    }

    /** La de un draft que no va en una temporada (decision 847), o null si no la tiene. */
    private fun clasificacionSuelta(nombre: String): Clasificacion? {
        val run = DraftRun.of(nombre) ?: return null
        val tabla = run.standings(tuNombre())
        if (tabla.isEmpty()) return null
        val producto = run.product()
        return Clasificacion(
            titulo = forge.neo.NeoText.get("draft.standings"),
            subtitulo = run.displayName() + (if (producto.isBlank()) "" else "  \u00b7  " + producto),
            campeon = null,
            ganaste = false,
            tuFinal = null,
            filas = tabla.map {
                FilaTemporada(
                    puesto = it.position,
                    nombre = it.shown(),
                    tu = it.isYou,
                    lider = it.leads(),
                    temporada = "",
                    draft = "${it.draftWins} - ${it.draftLosses}",
                    contraTi = it.versusYou,
                )
            },
            terminada = false,
            puedeSiguiente = false,
            textoSiguiente = "",
            eventoActual = null,
            suelta = true,
        )
    }

    /** La clasificacion de la temporada del evento [nombre]. */
    fun clasificacion(nombre: String, onListo: (Clasificacion?) -> Unit) {
        NeoThreads.onEngine {
            val c = runCatching {
                val t = forge.neo.draft.DraftSeason.ofEvent(nombre) ?: return@runCatching clasificacionSuelta(nombre)
                val yo = tuNombre()
                val tabla = t.standings(yo)
                val terminada = t.isOver
                val lideres = if (terminada) t.leaders(yo) else emptyList()
                val ganaste = lideres.any { it.isYou }
                val mio = tabla.firstOrNull { it.isYou }
                val producto = t.productName()
                Clasificacion(
                    titulo = t.label(),
                    subtitulo = if (terminada)
                        forge.neo.NeoText.get("season.over") + (if (producto.isBlank()) "" else "  \u00b7  " + producto)
                    else forge.neo.NeoText.get("season.progress", maxOf(1, t.started()), t.total(), producto),
                    campeon = if (!terminada) null
                    else if (ganaste) forge.neo.NeoText.get("season.championYou")
                    else forge.neo.NeoText.get("season.champion", lideres.joinToString(" \u00b7 ") { it.shown() }),
                    ganaste = ganaste,
                    tuFinal = if (terminada && !ganaste && mio != null)
                        forge.neo.NeoText.get("season.yourPlace", mio.position, mio.wins, mio.losses) else null,
                    filas = tabla.map {
                        FilaTemporada(
                            puesto = it.position,
                            nombre = it.shown(),
                            tu = it.isYou,
                            lider = it.leads(),
                            temporada = "${it.wins} - ${it.losses}",
                            draft = if (terminada) "" else "${it.draftWins} - ${it.draftLosses}",
                            contraTi = if (terminada) 0 else it.versusYou,
                        )
                    },
                    terminada = terminada,
                    puedeSiguiente = t.canStartNext(),
                    textoSiguiente = forge.neo.NeoText.get("season.next", t.started() + 1, t.total()),
                    eventoActual = if (terminada) null else t.currentEvent(),
                )
            }.onFailure { Log.e(TAG, "la clasificacion revento", it) }.getOrNull()
            NeoThreads.runLater { onListo(c) }
        }
    }

    /**
     * EL SIGUIENTE DRAFT de la temporada del evento [nombre]: los mismos sobres
     * y los mismos rivales, sin pasar por la pantalla de elegir.  Contesta el
     * primer sobre, como [empezarDraft].
     */
    fun siguienteDeTemporada(nombre: String, onListo: (Sobre?, String?) -> Unit) {
        NeoThreads.onEngine {
            var fallo: String? = null
            var primero: Sobre? = null
            try {
                soltarDraft()
                val t = forge.neo.draft.DraftSeason.ofEvent(nombre)
                val nuevo = if (t != null && t.canStartNext()) t.startNext() else null
                if (t == null || nuevo == null) {
                    fallo = forge.neo.NeoText.get("season.cantOpen")
                } else {
                    draft = nuevo
                    temporadaPendiente = forge.neo.draft.DraftSeason.Pending.next(t)
                    primero = retratarSobre(nuevo)
                    Log.i(TAG, "siguiente draft de " + t.label() + ": " + nuevo.productName())
                }
            } catch (t: Throwable) {
                Log.e(TAG, "el siguiente draft no arranco", t)
                soltarDraft()
                fallo = t.javaClass.simpleName + ": " + (t.message ?: "sin mensaje")
            }
            val r = primero
            val f = fallo
            NeoThreads.runLater { onListo(r, f) }
        }
    }

    /** Borra la temporada del evento [nombre].  Los drafts se quedan, como drafts normales. */
    fun borrarTemporada(nombre: String, onListo: () -> Unit) {
        NeoThreads.onEngine {
            runCatching { forge.neo.draft.DraftSeason.ofEvent(nombre)?.delete() }
                .onFailure { Log.e(TAG, "no se pudo borrar la temporada", it) }
            NeoThreads.runLater { onListo() }
        }
    }

    // ------------------------------------------------------------------
    //  Montar el mazo
    // ------------------------------------------------------------------

    /**
     * ABRE EL EDITOR DE SIEMPRE SOBRE EL POOL DE ESTE EVENTO.
     *
     * No hay pantalla de construccion de limitado, y no hace falta: el
     * escritorio ya resolvio esto con un `DeckContext`, que es el punto donde
     * el editor pregunta *"que cartas hay"* y *"cuantas puedo poner"*.
     * `DraftDeckContext` contesta con **tu pool y nada mas**, mas las cinco
     * basicas sin techo - que en limitado no salen de ningun sobre.
     *
     * Y esto es justo lo que separa un limitado de una tirada de dados: el
     * motor monta el mazo solo y **elige dos colores**.  El escritorio se llevo
     * el aviso jugando - *"me he hecho un mono negro, al final del sobre ya no
     * quedaba negro, y ahora el mazo me mete las rojas que cogi de relleno"*.
     * Un mazo que no se puede tocar convierte cuarenta y cinco decisiones en
     * ninguna.
     *
     * ⚠️ Todo esto ocurre **en el hilo del motor**: construir el contexto
     * recorre el pool entero, y ni el contexto ni el `Deck` pueden cruzar a
     * Compose.  Lo que sale por el otro lado es el retrato del editor, que si
     * es inmutable.
     */
    fun abrirEditor(
        nombre: String,
        tipo: DraftRun.Kind,
        onListo: (DeckEditorBridge.Retrato) -> Unit,
    ) {
        NeoThreads.onEngine {
            val run = DraftRun.of(nombre, tipo)
            // Otra vez: `of` no devuelve null.  El mazo si.
            if (run?.deck == null) {
                Log.w(TAG, "no se puede editar: no encuentro el evento " + nombre)
                return@onEngine
            }
            DeckEditorBridge.abrirConContexto(
                contexto = forge.neo.draft.DraftDeckContext(run),
                // El GameType solo decide como se reconocen las secciones al
                // pegar una lista; las reglas de construccion salen del
                // contexto, que es quien sabe que esto es limitado.
                gameType = if (tipo == DraftRun.Kind.SEALED) {
                    forge.game.GameType.Sealed
                } else {
                    forge.game.GameType.Draft
                },
                deck = run.deck,
                nombreNuevo = nombre,
                onListo = onListo,
            )
        }
    }

    /**
     * Le pone nombre a un evento (decision 323).  Es una etiqueta
     * (`DraftRun.setLabel`): el evento sigue guardado con el suyo.
     */
    fun renombrar(nombre: String, tipo: DraftRun.Kind, etiqueta: String, onListo: () -> Unit) {
        NeoThreads.onEngine {
            runCatching { DraftRun.of(nombre, tipo)?.setLabel(etiqueta) }
            NeoThreads.runLater { onListo() }
        }
    }

    /**
     * Tira un evento, terminado o a medias (decision 323).  Lo pide el
     * jugador, nunca solo, y la lista pregunta antes.
     */
    fun borrar(nombre: String, tipo: DraftRun.Kind, onListo: () -> Unit) {
        NeoThreads.onEngine {
            runCatching { DraftRun.of(nombre, tipo)?.discard() }
            NeoThreads.runLater { onListo() }
        }
    }
}
