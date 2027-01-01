package forge.neo.android.engine

import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import forge.deck.Deck
import forge.gamemodes.rogue.BazaarPricing
import forge.gamemodes.rogue.RogueEvent
import forge.gamemodes.rogue.RogueRun
import forge.gamemodes.rogue.RogueTutorial
import forge.gamemodes.rogue.effect.BazaarItem
import forge.gamemodes.rogue.effect.ChestEffect
import forge.gamemodes.rogue.npc.NPC
import forge.gamemodes.rogue.npc.NPCContext
import forge.item.PaperCard
import forge.neo.NeoText
import forge.neo.rogue.RoguePrompts
import forge.neo.rogue.RogueCodex
import forge.neo.rogue.RogueSession
import forge.neo.rogue.RogueStartRules
import forge.neo.rogue.RogueText
import forge.util.Localizer
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.Executors
import java.util.function.Function

/**
 * ROGUE COMMANDER EN ANDROID (decision 718): el modo de Forge, con la logica
 * entera del jar (`forge.neo.rogue`, la misma que el escritorio) y pantallas de
 * Compose.
 *
 * ## Los hilos
 *
 * La logica PREGUNTA y se queda esperando (`RoguePrompts`), y un duelo la
 * bloquea hasta que acaba la partida.  Asi que corre en su propio hilo,
 * `rogue-run`, y NUNCA en el del motor: el duelo se juega en `forge-engine` y si
 * la logica esperase ahi no acabaria nunca (ver [RogueMatch]).  La interfaz
 * contesta por [contestar], y mientras la logica trabaja [ocupado] apaga los
 * botones (un doble toque lanzaba dos acciones en el escritorio).
 *
 * ## La pregunta pendiente
 *
 * Vive aqui y no en un `remember`: sobrevive a cualquier recomposicion y a
 * "ver el mapa".  Mientras hay una, el modo no se puede dejar (Atras no hace
 * nada): el hilo de la run esta esperando ESA respuesta, y salir sin darla lo
 * dejaria colgado.
 */
object RogueBridge {

    private const val TAG = "NeoRogue"

    enum class Pantalla { CARGANDO, INICIO, MAPA, MESA, MAZO, AETHER, HISTORIAL, CODEX }

    var pantalla by mutableStateOf(Pantalla.CARGANDO)
    var ocupado by mutableStateOf(false)

    /** Sube cada vez que la logica cambia algo: las pantallas lo leen para repintarse. */
    var version by mutableIntStateOf(0)

    /** Lo que la logica esta preguntando ahora, o null. */
    var pregunta by mutableStateOf<Pregunta?>(null)

    /** Si se esta mirando lo de debajo de la pregunta (el mapa), sin contestarla. */
    var mirando by mutableStateOf(false)

    /**
     * Si debajo de la pregunta hay un mapa que mirar.  Al empezar una run el
     * comandante pregunta cuando aun no hay ninguno: "Ver el mapa" ensenyaba la
     * pantalla de inicio (Discord, 20-12-2026).
     */
    val hayMapaQueMirar: Boolean get() = pantalla == Pantalla.MAPA || pantalla == Pantalla.MAZO

    /** Si hay una run para continuar (la pantalla de inicio). */
    var hayRun by mutableStateOf(false)

    private val hilo = Executors.newSingleThreadExecutor { r ->
        Thread(r, "rogue-run").apply { isDaemon = true }
    }

    private val preguntas = Preguntas()

    /** Dibujar la mesa / quitarla: lo hace el flujo. */
    private val mesa = RogueMatch(
        alPonerla = { pantalla = Pantalla.MESA },
        alQuitarla = { pantalla = Pantalla.MAPA; version++ },
    )

    val sesion: RogueSession by lazy { RogueSession(preguntas, mesa) }

    // ------------------------------------------------------------------
    // Lo que hace el jugador
    // ------------------------------------------------------------------

    /**
     * Entrar en el modo: SIEMPRE por el inicio, como Forge.  Salvo con [alMapa]:
     * Android cerro la app con la run abierta (decision 843) y se sigue por ella.
     */
    fun entrar(alMapa: Boolean = false) {
        // LA RUN YA ESTA A MEDIAS DE ALGO - un duelo o una pregunta - y su hilo,
        // ocupado (decision 820): se vuelve a lo que habia.  Sin esto, la carga
        // se ponia a la cola detras del duelo y no acababa nunca.
        if (ocupado || pregunta != null) return
        // LA SEGUNDA VEZ NO SE CARGA NADA (decision 825): los comandantes ya estan
        // leidos, asi que el inicio sale al momento y solo se repinta si la run
        // guardada resulta ser otra cosa.
        val yaLeido = RogueStartRules.rosterReady()
        pantalla = if (yaLeido) Pantalla.INICIO else Pantalla.CARGANDO
        hilo.execute {
            val run = runCatching { RogueSession.current() }.getOrNull()
            // Antes de ensenyar el inicio, que si no los leia en el hilo de interfaz.
            runCatching { RogueStartRules.roster() }.onFailure { Log.e(TAG, "comandantes", it) }
            NeoThreads.runLater {
                val habia = hayRun
                hayRun = run != null
                if (pantalla == Pantalla.CARGANDO) pantalla = Pantalla.INICIO
                if (!yaLeido || habia != hayRun) version++
                if (alMapa && hayRun && pantalla == Pantalla.INICIO) irAlMapa()
            }
            // Lo que hace Forge al ensenyar el inicio: la historia de Teferi
            // entre runs, el aviso del modo infinito y dos tutoriales.
            runCatching { sesion.betweenRuns() }.onFailure { Log.e(TAG, "entre runs", it) }
            avisos()
        }
    }

    /** Empezar una run nueva (la pregunta de abandonar la que hubiera la hace el inicio). */
    fun empezar(opciones: RogueSession.StartOptions) = hacer({ sesion.beginNewRun(opciones) != null }) { ok ->
        if (ok == true) irAlMapa()
    }

    fun continuar() = irAlMapa()

    private fun irAlMapa() {
        pantalla = Pantalla.MAPA
        version++
        hilo.execute {
            RogueSession.inMemory()?.runTimer?.start()
            runCatching { sesion.mapTutorials() }
            avisos()
        }
        probarAlLlegarAlMapa()
    }

    /** El gancho de prueba `neo.rogueMock` (decision 719): ver [Pruebas.rogueMock]. */
    private fun probarAlLlegarAlMapa() {
        val que = Pruebas.rogueMock ?: return
        Pruebas.rogueMock = null
        Log.w(TAG, "GANCHO DE PRUEBA: nodo '" + que + "' al llegar al mapa")
        hacer({
            val run = RogueSession.inMemory() ?: return@hacer false
            when (que) {
                "bazar" -> { run.addGold(40); sesion.enterForTest(forge.gamemodes.rogue.path.NodeBazaar()) }
                // El dado de un evento (decision 831), con un 14.
                "dado" -> preguntas.dice("Lost, Not Forgotten", 20, 14, "Find Loot - Gain the {{Item}} Treasure Chest.")
                "cofre" -> sesion.enterForTest(forge.gamemodes.rogue.path.NodeChest())
                "santuario" -> { run.loseLife(5); sesion.enterForTest(forge.gamemodes.rogue.path.NodeSanctum()) }
                "evento" -> sesion.enterForTest(forge.gamemodes.rogue.path.NodeEvent().apply { setEvent(forge.gamemodes.rogue.RogueEvent.values().random()) })
                "perder" -> {
                    // Sin planos: perder antes del primer turno siendo el duenyo
                    // del plano revienta el motor (lo mismo hace roguecheck).
                    run.addCustomRunModification(forge.gamemodes.rogue.effect.CustomRunModification.VOID)
                    sesion.setTestLives(0, -1)
                    if (run.currentNode is forge.gamemodes.rogue.path.NodePlanebound) sesion.enterNode()
                }
                "jefe" -> {
                    run.currentNodeIndex = run.path.nodeCount - 1
                    sesion.setTestLives(-1, 0)
                    sesion.enterNode()
                }
            }
            true
        }) { despuesDeUnNodo() }
    }

    fun entrarEnNodo() = hacer({ sesion.enterNode(); true }) { despuesDeUnNodo() }

    fun tirarPlano() = hacer({ sesion.rerollSelectedPlanebound(); true }) { despuesDeUnNodo() }

    /** Elegir otro nodo de la fila: no pregunta nada, se hace aqui mismo. */
    fun elegirNodo(indice: Int) {
        if (ocupado) return
        val run = RogueSession.inMemory() ?: return
        if (RogueSession.select(run, indice)) version++
    }

    fun guardarYSalir(alAcabar: (Boolean) -> Unit) = hacer({ RogueSession.saveAndQuit() }) { ok ->
        hayRun = RogueSession.hasRunToAbandon()
        pantalla = Pantalla.INICIO
        alAcabar(ok == true)
    }

    fun abandonar() = hacer({ RogueSession.abandon(); true }) {
        hayRun = false
        pantalla = Pantalla.INICIO
        version++
    }

    /** Salir del mazo: guardar y evaluar logros, fuera del hilo de interfaz. */
    fun salirDelMazo(reglas: forge.neo.rogue.RogueDeckRules) {
        pantalla = Pantalla.MAPA
        version++
        hilo.execute { runCatching { reglas.leave() }; avisos() }
    }

    fun abrir(p: Pantalla) {
        pantalla = p
        version++
    }

    // ------------------------------------------------------------------
    // El Codex (decision 828): lee mazos del disco, asi que todo va en el hilo
    // de la run y la pantalla se llena cuando llega.
    // ------------------------------------------------------------------

    /** El Codex leido, o null mientras se lee. */
    var codex by mutableStateOf<RogueCodex?>(null)

    /** De pie no caben la lista y lo elegido: si se esta viendo lo elegido (Atras vuelve a la lista). */
    var codexEnDetalle by mutableStateOf(false)

    fun abrirCodex() {
        codex = null
        codexEnDetalle = false
        abrir(Pantalla.CODEX)
        hilo.execute {
            runCatching { sesion.codexOpened() }.onFailure { Log.e(TAG, "codex", it) }
            avisos()
            leerElCodex()
        }
    }

    private fun leerElCodex() {
        val leido = runCatching { RogueCodex.load() }.onFailure { Log.e(TAG, "codex", it) }.getOrNull()
        NeoThreads.runLater {
            codexEnDetalle = false
            codex = leido
        }
    }

    /** Algo del Codex que lee del disco, y su resultado en el hilo de interfaz. */
    fun <T : Any> leerDelCodex(trabajo: () -> T?, alLlegar: (T) -> Unit) {
        hilo.execute {
            val r = runCatching(trabajo).onFailure { Log.e(TAG, "codex", it) }.getOrNull()
            if (r != null) NeoThreads.runLater { alLlegar(r) }
        }
    }

    /** Borra TODO el progreso del modo, tambien lo que abre el Codex: se vuelve al inicio. */
    fun borrarProgreso() = hacer({ forge.gamemodes.rogue.RogueMetaProgress.getInstance().reset(); true }) {
        pantalla = Pantalla.INICIO
        version++
    }

    fun borrarTutoriales() {
        hilo.execute {
            runCatching { forge.gamemodes.rogue.RogueMetaProgress.getInstance().resetTutorials() }
            leerElCodex()
        }
    }

    /** Despues de un nodo: el mapa al dia, o el final si la run se acabo. */
    private fun despuesDeUnNodo() {
        if (sesion.hasEnded() || RogueSession.inMemory() == null) {
            val ganada = sesion.endedWon()
            val l = Localizer.getInstance()
            hayRun = false
            pantalla = Pantalla.INICIO
            version++
            hilo.execute {
                preguntas.message(l.getMessage(if (ganada) "lblRogueRunCompleted" else "lblRogueRunLost"),
                    NeoText.get(if (ganada) "rogue.end.won" else "rogue.end.lost"))
                runCatching { sesion.betweenRuns() }
                avisos()
            }
            return
        }
        pantalla = Pantalla.MAPA
        version++
    }

    /**
     * Corre [trabajo] en el hilo de la run con la pantalla ocupada, y luego
     * [despues] en el de interfaz.  Un fallo no se lleva la run: se dice y se
     * vuelve a lo que habia.
     */
    private fun <T> hacer(trabajo: () -> T, despues: (T?) -> Unit) {
        if (ocupado) return
        ocupado = true
        hilo.execute {
            var resultado: T? = null
            var fallo: Throwable? = null
            try {
                resultado = trabajo()
            } catch (t: Throwable) {
                fallo = t
                Log.e(TAG, "ha fallado una accion del modo", t)
            }
            avisos()
            if (fallo != null) {
                preguntas.message(NeoText.get("rogue.error.title"), NeoText.get("rogue.error", fallo.toString()))
            }
            val r = resultado
            NeoThreads.runLater {
                ocupado = false
                version++
                despues(r)
            }
        }
    }

    /** Los desbloqueos y logros que la logica ha dejado en cola (showImageDialog). */
    private fun avisos() {
        for (aviso in AndroidGuiBase.drenarAvisos()) {
            preguntas.message(NeoText.get("rogue.notice"), aviso)
        }
    }

    /** La interfaz contesta la pregunta pendiente. */
    fun contestar(valor: Any?) {
        val p = pregunta ?: return
        pregunta = null
        mirando = false
        p.respuesta.offer(Caja(valor))
    }

    // ------------------------------------------------------------------
    // Las preguntas, en las formas que pinta la interfaz
    // ------------------------------------------------------------------

    class Caja(val valor: Any?)

    /** Un trozo de un resultado: rotulo, texto y cartas. */
    data class Seccion(val rotulo: String, val texto: String, val cartas: List<PaperCard>)

    /** Una opcion con nombre y explicacion (evento, cofre, santuario, NPC). */
    data class Opcion(
        val rotulo: String,
        val descripcion: String,
        val activa: Boolean = true,
        val porQueNo: String = "",
        val carta: PaperCard? = null,
        /**
         * Lo que nombra (decision 740): cartas que se amplian y palabras del modo
         * que se explican, tocandolas SIN elegir la opcion.  `RoguePreviews`, del jar.
         */
        val pastillas: List<forge.neo.rogue.RoguePreviews.Item> = emptyList(),
    )

    sealed class Pregunta(val titulo: String) {
        val respuesta = ArrayBlockingQueue<Caja>(1)

        /** Un aviso (un boton) o si/no ([no] vacio = un solo boton). */
        class Aviso(titulo: String, val texto: String, val si: String, val no: String) : Pregunta(titulo)

        /** Un dado que ha tirado un evento (decision 831). */
        class Dado(titulo: String, val caras: Int, val resultado: Int, val texto: String) : Pregunta(titulo)

        /** Un resultado con secciones de cartas. */
        class Resultado(titulo: String, val texto: String, val secciones: List<Seccion>) : Pregunta(titulo)

        /**
         * Elegir entre [min] y [max] cartas.  Contesta la lista, o [VOLVER_A_TIRAR].
         * Con [porNombre] la lista es enorme (todos los comandantes) y se busca.
         */
        class Cartas(
            titulo: String,
            val cartas: List<PaperCard>,
            val min: Int,
            val max: Int,
            val oro: Int?,
            val volverATirar: String?,
            val puedeVolverATirar: Boolean,
            val porNombre: Boolean = false,
        ) : Pregunta(titulo)

        /**
         * Texto por paginas y, al final, opciones.  Contesta el indice de la
         * opcion, [VOLVER_A_TIRAR], [SALTAR] o -1 (seguir, sin opciones).
         */
        class Opciones(
            titulo: String,
            val paginas: List<String>,
            val opciones: List<Opcion>,
            val tiradas: Int,
            /** El boton de no coger nada ("Saltar", "Dejar el botin"...), o null. */
            val saltar: String?,
            /** Teferi en un tutorial: "Saltar todos los tutoriales". */
            val tutorial: Boolean = false,
            /** Las opciones como cartas en fila (el cofre) y no en lista. */
            val enFila: Boolean = false,
            /**
             * La cara de quien habla (NPC o Teferi), su numero en la hoja de
             * avatares de Forge, como `NPCDialog`; null si no habla nadie.
             */
            val cara: Int? = null,
            /** Lo que nombra el texto (un evento), como las de cada opcion (decision 740). */
            val pastillas: List<forge.neo.rogue.RoguePreviews.Item> = emptyList(),
        ) : Pregunta(titulo)

        /** El bazar.  Contesta un `BazaarAnswer`. */
        class Bazar(
            titulo: String,
            val articulos: List<BazaarItem>,
            val oro: Int,
            val volverATirar: String?,
            val puedeVolverATirar: Boolean,
            val pestanya: Int,
        ) : Pregunta(titulo)
    }

    const val VOLVER_A_TIRAR = -100
    const val SALTAR = -200

    /** El total de lo marcado en el bazar, como lo cuenta Forge. */
    fun costeDelBazar(marcados: Collection<BazaarItem>): Int = BazaarPricing.calculateItemsTotalCost(LinkedHashSet(marcados))

    /** El mazo de la run, para "Ver mazo". */
    fun mazoDeLaRun(): Deck? = RogueSession.inMemory()?.currentDeck

    // ------------------------------------------------------------------

    /** `RoguePrompts` en el movil: cada metodo publica su pregunta y espera. */
    private class Preguntas : RoguePrompts {

        private fun preguntar(p: Pregunta): Any? {
            check(!NeoThreads.isUiThread()) { "Rogue: una pregunta desde el hilo de interfaz se colgaria" }
            NeoThreads.runLater {
                RogueBridge.mirando = false
                RogueBridge.pregunta = p
            }
            return try {
                p.respuesta.take().valor
            } catch (e: InterruptedException) {
                Thread.currentThread().interrupt()
                null
            }
        }

        override fun message(title: String?, text: String?) {
            preguntar(Pregunta.Aviso(RogueText.clean(title), RogueText.clean(text), NeoText.get("rogue.ok"), ""))
        }

        override fun dice(title: String?, sides: Int, result: Int, text: String?) {
            preguntar(Pregunta.Dado(RogueText.clean(title), sides, result, RogueText.clean(text)))
        }

        override fun confirm(title: String?, text: String?, yes: String?, no: String?): Boolean =
            preguntar(Pregunta.Aviso(RogueText.clean(title), RogueText.clean(text), yes.orEmpty(), no.orEmpty())) == true

        override fun result(title: String?, text: String?, sections: MutableList<RoguePrompts.Section>?) {
            val s = sections.orEmpty().map {
                Seccion(RogueText.clean(it.label()), RogueText.clean(it.text()), it.cards().orEmpty().filterNotNull())
            }
            preguntar(Pregunta.Resultado(RogueText.clean(title), RogueText.clean(text), s))
        }

        override fun cardReward(
            title: String?, cards: MutableList<PaperCard>, maxPicks: Int,
            rerollLabel: String?, rerollCost: Int, rerollEnabled: Boolean, gold: Int,
        ): MutableList<PaperCard>? {
            val r = preguntar(Pregunta.Cartas(
                NeoText.get("rogue.reward.title", RogueText.clean(title), maxPicks), cards, 0, maxPicks,
                gold, RogueText.rerollLabel(rerollLabel, rerollCost), rerollEnabled,
            ))
            if (r == VOLVER_A_TIRAR) return null
            @Suppress("UNCHECKED_CAST")
            return ArrayList((r as? List<PaperCard>).orEmpty())
        }

        override fun chooseCards(
            title: String?, subtitle: String?, cards: MutableList<PaperCard>, min: Int, max: Int,
            run: RogueRun?, preview: Function<MutableList<PaperCard>, Deck>?,
        ): MutableList<PaperCard> {
            val cabecera = if (subtitle.isNullOrBlank()) RogueText.clean(title)
            else RogueText.clean(title) + " · " + RogueText.clean(subtitle)
            @Suppress("UNCHECKED_CAST")
            // Por tipo y luego por coste, como Forge y como el PC (RoguePrompts.shown).
            val r = preguntar(Pregunta.Cartas(cabecera, RoguePrompts.shown(cards), min, max, null, null, false)) as? List<PaperCard>
            return ArrayList(r.orEmpty())
        }

        override fun npc(ctx: NPCContext, rerolls: Int): RoguePrompts.NpcAnswer {
            val opciones = ctx.choices().map {
                Opcion(RogueText.clean(it.label()), RogueText.clean(it.npcEffect()?.description),
                    pastillas = forge.neo.rogue.RoguePreviews.of(it.npcEffect()))
            }
            val r = preguntar(Pregunta.Opciones(ctx.displayName(), ctx.flavorTextChunks().map { RogueText.clean(it) },
                opciones, rerolls, null, cara = ctx.avatarIndex())) as? Int ?: -1
            return when {
                r == VOLVER_A_TIRAR -> RoguePrompts.NpcAnswer(true, null)
                r in ctx.choices().indices -> RoguePrompts.NpcAnswer(false, ctx.choices()[r].npcEffect())
                else -> RoguePrompts.NpcAnswer(false, null)
            }
        }

        override fun tutorial(tutorial: RogueTutorial): Boolean {
            // El campo `name` de Forge ("Teferi, Master of Time"); en Kotlin
            // `name` seria el del enum ("TEFERI").
            val teferi = runCatching { NPC::class.java.getField("name").get(NPC.TEFERI) as String }.getOrDefault("Teferi")
            val r = preguntar(Pregunta.Opciones(teferi + " · " + tutorial.title,
                tutorial.messageChunks.map { RogueText.clean(it) }, emptyList(), 0, null, tutorial = true,
                cara = NPC.TEFERI.avatarIndex))
            return r == SALTAR
        }

        override fun event(event: RogueEvent, run: RogueRun?, rerolls: Int): RoguePrompts.EventAnswer {
            val opciones = event.choices.map { c ->
                val activa = c.effect().isChoiceAvailable(run)
                Opcion(RogueText.clean(c.label()), RogueText.clean(c.effect().description), activa,
                    if (activa) "" else RogueText.clean(c.effect().getUnavailableReason(run)),
                    pastillas = forge.neo.rogue.RoguePreviews.of(c.effect()))
            }
            val r = preguntar(Pregunta.Opciones(RogueText.clean(event.displayName),
                listOf(RogueText.clean(event.description)), opciones, rerolls, null,
                pastillas = forge.neo.rogue.RoguePreviews.of(event.previewReferences))) as? Int ?: -1
            return when {
                r == VOLVER_A_TIRAR -> RoguePrompts.EventAnswer(true, null)
                r in event.choices.indices -> RoguePrompts.EventAnswer(false, event.choices[r])
                else -> RoguePrompts.EventAnswer(false, null)
            }
        }

        override fun chest(choices: MutableList<ChestEffect>, run: RogueRun?, rerolls: Int): RoguePrompts.ChestAnswer {
            val opciones = choices.map {
                Opcion(RogueText.clean(it.displayName), RogueText.clean(it.description), carta = it.effectCard,
                    pastillas = forge.neo.rogue.RoguePreviews.of(it))
            }
            val r = preguntar(Pregunta.Opciones(Localizer.getInstance().getMessage("lblRogueChooseYourLoot"),
                emptyList(), opciones, rerolls, Localizer.getInstance().getMessage("lblRogueSkipLoot"),
                enFila = true)) as? Int ?: SALTAR
            return when {
                r == VOLVER_A_TIRAR -> RoguePrompts.ChestAnswer(true, null)
                r in choices.indices -> RoguePrompts.ChestAnswer(false, choices[r])
                else -> RoguePrompts.ChestAnswer(false, null)
            }
        }

        override fun bazaar(
            items: MutableList<BazaarItem>, run: RogueRun?, title: String?, rerollLabel: String?,
            rerollEnabled: Boolean, tab: Int,
        ): RoguePrompts.BazaarAnswer {
            val r = preguntar(Pregunta.Bazar(RogueText.clean(title), items, run?.currentGold ?: 0,
                rerollLabel, rerollEnabled, tab))
            return r as? RoguePrompts.BazaarAnswer ?: RoguePrompts.BazaarAnswer(false, emptySet(), tab)
        }

        override fun sanctum(offer: RoguePrompts.SanctumOffer, run: RogueRun?): RoguePrompts.SanctumAnswer {
            val l = Localizer.getInstance()
            val opciones = ArrayList<Opcion>()
            opciones += Opcion(l.getMessage("lblRogueRest"), RogueText.clean(offer.restDescription()),
                offer.restEnabled(), if (offer.restEnabled()) "" else RogueText.clean(offer.restDisabledReason()),
                pastillas = forge.neo.rogue.RoguePreviews.ofText(offer.restDescription()))
            val cocinar = l.getMessage("lblRogueCookDescription", "{{Item}}")
            opciones += Opcion(l.getMessage("lblRogueCook"), RogueText.clean(cocinar),
                pastillas = forge.neo.rogue.RoguePreviews.ofText(cocinar))
            val reflexionar = l.getMessage("lblRogueReflectDescription", "{{Removal Credits}}")
            opciones += Opcion(l.getMessage("lblRogueReflect"), RogueText.clean(reflexionar),
                pastillas = forge.neo.rogue.RoguePreviews.ofText(reflexionar))
            for (c in offer.extraChoices()) {
                opciones += Opcion(RogueText.clean(c.label()), RogueText.clean(c.description()),
                    pastillas = forge.neo.rogue.RoguePreviews.ofText(c.description()))
            }
            val r = preguntar(Pregunta.Opciones(l.getMessage("lblRogueSanctum"),
                listOf(l.getMessage("lblRogueChooseAction")), opciones, 0, NeoText.get("rogue.skip"))) as? Int ?: SALTAR
            return when (r) {
                0 -> RoguePrompts.SanctumAnswer(RoguePrompts.SanctumPick.HEAL, null)
                1 -> RoguePrompts.SanctumAnswer(RoguePrompts.SanctumPick.COOK, null)
                2 -> RoguePrompts.SanctumAnswer(RoguePrompts.SanctumPick.REFLECT, null)
                in 3 until opciones.size ->
                    RoguePrompts.SanctumAnswer(RoguePrompts.SanctumPick.CUSTOM, offer.extraChoices()[r - 3])
                else -> RoguePrompts.SanctumAnswer(RoguePrompts.SanctumPick.SKIP, null)
            }
        }

        override fun chooseCommander(
            eligible: MutableList<PaperCard>, partners: Function<PaperCard, MutableList<PaperCard>>,
        ): MutableList<PaperCard> {
            val l = Localizer.getInstance()
            @Suppress("UNCHECKED_CAST")
            val elegido = (preguntar(Pregunta.Cartas(l.getMessage("lblRogueChooseAnyCommander"), eligible, 1, 1,
                null, null, false, porNombre = true)) as? List<PaperCard>)?.firstOrNull()
                ?: return ArrayList()
            val companeros = partners.apply(elegido)
            if (companeros.isNullOrEmpty()) return arrayListOf(elegido)
            @Suppress("UNCHECKED_CAST")
            val companero = (preguntar(Pregunta.Cartas(l.getMessage("lblChoosePartnerFor", elegido.name), companeros,
                0, 1, null, null, false, porNombre = true)) as? List<PaperCard>)?.firstOrNull()
            return if (companero == null) arrayListOf(elegido) else arrayListOf(elegido, companero)
        }
    }
}
