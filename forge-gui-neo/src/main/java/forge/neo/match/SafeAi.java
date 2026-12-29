package forge.neo.match;

import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;

import forge.LobbyPlayer;
import forge.ai.PlayerControllerAi;
import forge.deck.Deck;
import forge.game.Game;
import forge.game.combat.Combat;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.gamemodes.match.HostedMatch;

/**
 * Que un fallo de la IA no se lleve la partida por delante.
 *
 * <p><b>De donde sale esto.</b> Jugando una partida en red a cuatro, la IA de
 * Forge revento con un NPE dentro de {@code AiBlockController} mientras decidia
 * bloqueos. La traza acaba asi:
 *
 * <pre>
 *   AiController.declareBlockersFor
 *   PhaseHandler.declareBlockersTurnBasedAction
 *   PhaseHandler.onPhaseBegin
 *   PhaseHandler.mainLoopStep
 *   PhaseHandler.mainGameLoop        &lt;-- EL BUCLE DE LA PARTIDA
 *   GameAction.startGame
 * </pre>
 *
 * <p>O sea que la excepcion se lleva <b>el bucle entero</b>. A partir de ahi no
 * hay partida: ni prioridad, ni fases, ni forma de conceder — el hilo <i>es</i>
 * la partida, y su maquina de estados vive en esa pila de llamadas. Los dos
 * jugadores se quedaron mirando una mesa muerta, con Salir sin efecto.
 *
 * <p><b>Por que no vale con "que la IA conceda".</b> Conceder es una accion de
 * la partida y hay que pedirsela al motor; con el bucle ya muerto no queda
 * nadie a quien pedirsela. Hay que cogerlo <b>antes</b> de que suba.
 *
 * <p><b>Y se puede, sin tocar el motor.</b> {@code PlayerControllerAi} es
 * publica, no es final y sus decisiones son sobrescribibles, y
 * {@code Player.dangerouslySetController} es publica — la usa el propio Forge
 * para sentar una IA en el sitio de quien se desconecta. Asi que al empezar
 * cada partida se le cambia el controlador a cada IA por uno igual pero
 * envuelto: si una decision revienta, se anota y esa IA <b>se salta esa
 * decision</b> (no ataca, no bloquea, o pasa) en vez de tirar la partida.
 *
 * <p>Es peor IA durante un instante, y una partida entera de diferencia.
 *
 * <p><b>Lo que NO hace:</b> no arregla el fallo de Forge — eso es un PR al
 * upstream, no un parche local (regla de oro) — ni protege contra un fallo del
 * motor de reglas. Solo contra la IA, que es el sitio donde un fallo no tiene
 * por que ser mortal.
 */
public final class SafeAi {

    private SafeAi() {
    }

    /**
     * Rompe la IA a proposito, para poder comprobar todo esto sin esperar a que
     * vuelva a salir la carta rara. {@code -Dneo.ai.crashTest=true}
     */
    private static final String CRASH_TEST = System.getProperty("neo.ai.crashTest", "");

    /** {@code -Dneo.ai.crashTest=true} falla una vez; {@code =always}, siempre. */
    private static final boolean CRASH_ALWAYS = "always".equalsIgnoreCase(CRASH_TEST);

    private static final boolean CRASH_ONCE = CRASH_ALWAYS
            || "true".equalsIgnoreCase(CRASH_TEST);

    /**
     * Cuantos fallos se le aguantan a una IA antes de retirarla.
     *
     * <p>Uno puede ser mala suerte. Tres seguidos no: significa que hay algo en
     * la mesa con lo que esa IA no sabe lidiar, y entonces <b>no vuelve a
     * bloquear ni a atacar en toda la partida</b>. Un rival que no hace nada es
     * peor que un rival menos: no es una partida, es un cadaver ocupando sitio.
     * A partir de ahi se retira y los demas siguen jugando.
     */
    private static final int MAX_FAILS = Integer.getInteger("neo.ai.maxFails", 3);

    /**
     * Se puede apagar con {@code -Dneo.ai.guard=false}.
     *
     * <p>Apagarlo no quita el envoltorio: lo que hace es <b>volver a lanzar</b>
     * la excepcion en vez de tragarsela. Y es a proposito — la primera version
     * se saltaba el envoltorio entero, y como el inyector de fallos vive dentro,
     * la contraprueba no rompia nada y "pasaba" sin demostrar nada. Una prueba
     * que no puede fallar no prueba nada.
     *
     * <p>Sirve para dos cosas: demostrar que sin el la partida SI se muere, y
     * que una sesion futura pueda descartarlo si alguna vez tapa un fallo que
     * convenga ver.
     */
    /**
     * Cuantas veces seguidas se le deja volver a elegir a una IA cuya unica
     * eleccion ya habia fallado este turno, antes de hacerla pasar. Ver
     * {@code Guarded.alreadyFailed}.
     */
    private static final int FAILED_RETRIES = 3;

    /** {@code -Dneo.ai.failTest=N}: ver {@code Guarded.failTest}. */
    private static final int FAIL_TEST = Integer.getInteger("neo.ai.failTest", 0);

    private static final boolean GUARD =
            !"false".equalsIgnoreCase(System.getProperty("neo.ai.guard", "true"));

    /** Cuantas decisiones se han rescatado. Lo mira el comprobador. */
    private static final AtomicInteger RESCUES = new AtomicInteger();

    public static int rescues() {
        return RESCUES.get();
    }

    /** Cuantas IA se han retirado por fallar demasiado. */
    private static final AtomicInteger CONCEDES = new AtomicInteger();

    public static int concedes() {
        return CONCEDES.get();
    }

    public static void resetRescues() {
        RESCUES.set(0);
    }

    /**
     * El gancho de arranque de un match, con el blindaje puesto.
     *
     * <p>Se COMPONE en vez de sustituir: ese gancho ya lo usan los puzzles y la
     * prueba del comandante exiliado, y quedarse con el seria cambiar un fallo
     * por otro.
     *
     * @param extra lo que ya hubiera que hacer al empezar; puede ser null
     */
    public static Runnable hook(final HostedMatch match, final Runnable extra) {
        return () -> {
            try {
                protect(match.getGame());
            } catch (final RuntimeException e) {
                // Blindar es un extra: si fallara, la partida sigue como antes.
                System.out.println("[ia] no se ha podido blindar la IA: " + e);
            }
            // Y otro envoltorio del motor que tiene que ir en TODAS las
            // partidas: el color elegido de Clara Oswald / The Prismatic Piper
            // (ver CommanderColorKeeper). Va aqui porque este gancho ya pasa
            // por todos los modos, en el PC, en Android y en la red.
            try {
                CommanderColorKeeper.install(match.getGame());
                NotedTypeGuard.install();
            } catch (final RuntimeException e) {
                System.out.println("[comandante] no se ha podido enganchar: " + e);
            }
            // Y el limite de fichas, si el jugador lo ha puesto (ver TokenLimit).
            try {
                TokenLimit.install(match.getGame());
            } catch (final RuntimeException e) {
                System.out.println("[fichas] no se ha podido poner el limite: " + e);
            }
            // Y que un turno con cientos de disparos no llene la memoria (ver TurnMemory).
            try {
                TurnMemory.install(match.getGame());
            } catch (final RuntimeException e) {
                System.out.println("[memoria] no se ha podido enganchar: " + e);
            }
            // Y que la IA no pruebe jugadas, si el jugador lo ha apagado (ver AiLookahead).
            AiLookahead.install(match.getGame());
            if (extra != null) {
                extra.run();
            }
        };
    }

    /**
     * Envuelve el controlador de cada IA de esta partida.
     *
     * @return cuantas IA se han blindado
     */
    public static int protect(final Game game) {
        if (game == null) {
            return 0;
        }
        if (GUARD) {
            // En cada partida: tiene que ser la de fuera (ver AttackLoopBreaker).
            AttackLoopBreaker.install();
        }
        int n = 0;
        for (final Player p : game.getPlayers()) {
            if (!(p.getController() instanceof PlayerControllerAi) || p.getController() instanceof Guarded) {
                continue;
            }
            final Guarded safe = new Guarded(game, p, p.getLobbyPlayer());
            // El perfil que el motor deduce del mazo se recalcula, no se
            // hereda: el campo es privado y su fuente — el mazo — sigue a mano.
            final Deck deck = p.getRegisteredPlayer() == null
                    ? null : p.getRegisteredPlayer().getDeck();
            if (deck != null) {
                safe.setupAutoProfile(deck);
            }
            p.dangerouslySetController(safe);
            n++;
        }
        if (n > 0) {
            System.out.printf(Locale.ROOT, "  [ai] %d opponent(s) guarded against engine crashes%n", n);
        }
        return n;
    }

    /**
     * Una IA normal, pero que no se lleva la partida si se cae.
     *
     * <p>Solo se envuelven las decisiones que el <b>bucle de la partida</b> le
     * pide directamente, que son las que al reventar lo matan: declarar
     * atacantes, declarar bloqueadoras y elegir que jugar. Envolver los ciento
     * y pico metodos restantes seria mucha superficie para tapar fallos que no
     * cuelgan nada.
     */
    private static final class Guarded extends PlayerControllerAi {

        private boolean crashedOnce;

        /** Fallos de ESTA IA en esta partida. */
        private int fails;

        Guarded(final Game game, final Player p, final LobbyPlayer lp) {
            super(game, p, lp);
        }

        @Override
        public void declareAttackers(final Player attacker, final Combat combat) {
            // Lo de una decision anterior no cuenta (ver AttackLoopBreaker).
            AttackLoopBreaker.takeTripped();
            try {
                // El inyector pincha tambien aqui, y no solo en los bloqueos:
                // declarar atacantes pasa TODOS los turnos, mientras que
                // bloquear solo si alguien te ataca. Con una prueba que
                // depende de que te ataquen, unas veces se ejecuta y otras no.
                boom();
                // "Agresividad de la IA contigo" (FriendlyAttacks): en una
                // partida libre de Commander con el ajuste puesto, decide sin
                // ti si no eres claramente la mayor amenaza. Si no, como
                // siempre.
                FriendlyAttacks.declare(attacker, combat, () -> super.declareAttackers(attacker, combat));
            } catch (final RuntimeException | StackOverflowError e) {
                // Sin atacantes: esta IA se queda en casa este turno.
                if (!GUARD) {
                    throw e;
                }
                report(attacker, "declarar atacantes", e);
            } finally {
                loopBroken(attacker);
            }
        }

        /**
         * Si en esta decision se ha cortado el bucle de "ataque invalido" de
         * una simulacion ({@link AttackLoopBreaker}), se le apaga a esta IA la
         * busqueda Monte Carlo del ataque el resto de la partida: la mesa sigue
         * igual, y cada turno volveria a dar las mismas vueltas. Sigue
         * atacando con su criterio de siempre.
         */
        private void loopBroken(final Player attacker) {
            final String line = AttackLoopBreaker.takeTripped();
            if (line == null) {
                return;
            }
            RESCUES.incrementAndGet();
            try {
                getAi().setFlatMonteCarloAttackOverride(false);
            } catch (final RuntimeException e) {
                System.out.println("  [ia] no se ha podido apagar la busqueda de ataque: " + e);
            }
            System.out.printf(Locale.ROOT,
                    "  [ia] %s: la simulacion de su ataque se quedaba dando vueltas (%s)."
                            + " Ataca sin ella el resto de la partida.%n",
                    attacker == null ? "una IA" : attacker.getName(), line);
        }

        @Override
        public void declareBlockers(final Player defender, final Combat combat) {
            try {
                boom();
                super.declareBlockers(defender, combat);
            } catch (final RuntimeException | StackOverflowError e) {
                // Los bloqueos que ya hubiera puesto valen: cada uno se valido
                // al ponerse. Lo que no llegara a decidir, no bloquea.
                if (!GUARD) {
                    throw e;
                }
                report(defender, "declarar bloqueadoras", e);
            }
        }

        @Override
        public List<SpellAbility> chooseSpellAbilityToPlay() {
            droppedFailed = false;
            try {
                final List<SpellAbility> chosen = forbiddenToCast(failTest(super.chooseSpellAbilityToPlay()));
                if (chosen != null && !chosen.isEmpty()) {
                    if (FAIL_TEST > 0 && (failedInARow > 0 || droppedFailed)) {
                        System.out.println("[ia] prueba: " + getPlayer().getName() + " elige en su lugar " + chosen);
                    }
                    failedInARow = 0;
                    return chosen;
                }
                // Nada que hacer: el dado planar, que la IA no ve sola. Ver
                // PlanarDiceAi.
                final SpellAbility roll = PlanarDiceAi.pick(this);
                if (roll != null || !droppedFailed) {
                    failedInARow = 0;
                    return roll == null ? chosen : List.of(roll);
                }
                // Lo unico que eligio ya habia fallado. Lista vacia = el motor
                // le vuelve a preguntar (PhaseHandler solo entiende null como
                // "paso"), que es lo que hacia antes... pero entonces hasta 999
                // veces. Aqui, unas pocas: la eleccion del Monte Carlo es al
                // azar y a la segunda puede salir otra jugada buena, y no se
                // quiere que la IA pase sin lanzar lo que si podia. Despues,
                // null: pasa.
                if (++failedInARow < FAILED_RETRIES) {
                    return List.of();
                }
                if (FAIL_TEST > 0) {
                    System.out.println("[ia] prueba: " + getPlayer().getName() + " pasa tras "
                            + failedInARow + " elecciones ya fallidas");
                }
                failedInARow = 0;
                return null;
            } catch (final RuntimeException | StackOverflowError e) {
                // null es "no juego nada", que es justo lo que devuelve la IA
                // cuando no encuentra jugada. O sea: pasa.
                if (!GUARD) {
                    throw e;
                }
                report(getPlayer(), "elegir que jugar", e);
                failedInARow = 0;
                return null;
            }
        }

        /**
         * <b>Lo que una regla le prohibe lanzar, no lo lanza</b> (Discord,
         * 30-10-2026: Rakdos, Lord of Riots lanzado sin que el rival perdiera
         * vida, "You can't cast this spell unless an opponent lost life").
         *
         * <p>Al humano el motor se lo para al empezar a lanzar
         * ({@code PlaySpellAbility}: {@code checkRestrictions} con la carta ya en
         * la pila). A la IA no: {@code ComputerUtil.handlePlayingSpellAbility}
         * mueve la carta a la pila y paga sin volver a mirarlo, y se fia de lo
         * que decidio antes. Aqui se repite esa misma comprobacion del motor
         * ({@code AiController.canPlaySa}: una copia de la carta "en la pila")
         * con lo que la IA ya ha elegido. Si no puede, se apunta como intento
         * fallido (no la vuelve a elegir en este turno) y se queda fuera.
         */
        private List<SpellAbility> forbiddenToCast(final List<SpellAbility> chosen) {
            if (chosen == null || chosen.isEmpty()) {
                return chosen;
            }
            final List<SpellAbility> out = new java.util.ArrayList<>(chosen.size());
            for (final SpellAbility sa : chosen) {
                // Una tierra que el motor deja jugar sin permiso (Grenzo con las
                // del cementerio rival): no se juega. Ver PhantomLandPlay.
                if (PhantomLandPlay.illegal(sa, getPlayer())) {
                    continue;
                }
                // Lo que ya fallo este turno, fuera: el motor lo iba a rechazar
                // igual (ComputerUtil.handlePlayingSpellAbility mira esta misma
                // memoria lo primero y devuelve false sin hacer nada). Ver
                // alreadyFailed.
                if (alreadyFailed(sa)) {
                    droppedFailed = true;
                    continue;
                }
                if (sa != null && sa.isSpell() && !sa.isCopied() && !mayCast(sa)) {
                    getAi().noteFailedCast(forge.ai.AiController.castKey(sa));
                    continue;
                }
                out.add(sa);
            }
            return out;
        }

        /** En esta eleccion se quito algo que ya habia fallado. */
        private boolean droppedFailed;

        /** Cuantas veces seguidas lo unico elegido ya habia fallado. */
        private int failedInARow;

        /** Elecciones con la prueba de fallos: cuenta para "cada N". */
        private int failTestCount;

        /**
         * Solo con {@code -Dneo.ai.failTest=N}: cada N elecciones, la primera
         * jugada que no sea tierra se apunta como fallida ANTES de filtrar, como
         * si el motor la hubiera rechazado. Es la forma de ver el guarda de
         * {@link #alreadyFailed} en partidas enteras, que de forma natural casi
         * nunca salta.
         */
        private List<SpellAbility> failTest(final List<SpellAbility> chosen) {
            if (FAIL_TEST <= 0 || chosen == null || ++failTestCount % FAIL_TEST != 0) {
                return chosen;
            }
            for (final SpellAbility sa : chosen) {
                if (sa != null && !sa.isLandAbility() && !sa.isCopied() && !sa.isTrigger()) {
                    getAi().noteFailedCast(forge.ai.AiController.castKey(sa));
                    System.out.println("[ia] prueba: " + sa.getHostCard() + " se da por fallida");
                    break;
                }
            }
            return chosen;
        }

        /** La ultima vez que se aviso de un intento repetido, para no llenar el registro. */
        private String lastFailedNote;

        /**
         * <b>Si ya fallo este turno, no se vuelve a elegir</b> (Discord,
         * 04-12-2026: la IA "se queda esperando un rato y luego sigue").
         *
         * <p>El registro lo cuenta entero: Anne elige <i>Bygone Marvels</i>, el
         * motor ve que no tiene objetivos legales, no la lanza y la apunta como
         * fallida ({@code AiController.noteFailedCast}). Pero la IA la vuelve a
         * elegir: la heuristica ya no la aprueba ({@code canPlaySa} mira esa
         * memoria), pero el Monte Carlo la recupera como "jugada descubierta"
         * ({@code isLegalDiscovery} no descarta {@code CantPlayAi}, e
         * {@code isStillCastable} solo mira que se pueda pagar), y
         * {@code PlayerControllerAi.playChosenSpellAbility} devuelve
         * {@code true} aunque no haya jugado nada, asi que el bucle de
         * prioridad ({@code PhaseHandler}) cree que ha actuado y le vuelve a
         * preguntar. Vuelve a elegir lo mismo, el motor lo vuelve a rechazar...
         * 999 veces, que es el tope del motor ("AI looped too much"): hasta
         * <b>tres minutos y medio</b> de mesa parada, con la IA pensando entera
         * cada vuelta.
         *
         * <p>Quitarlo aqui no cambia ninguna jugada: es exactamente lo que el
         * motor iba a rechazar sin hacer nada (mismas condiciones que
         * {@code ComputerUtil.handlePlayingSpellAbility}, menos las tierras).
         * Si era lo unico que habia elegido, se le deja volver a elegir hasta
         * {@link SafeAi#FAILED_RETRIES} veces (el Monte Carlo es al azar y puede
         * salir otra jugada buena) y luego pasa: tres vueltas en vez de 999.
         * El caso de Bygone Marvels no se ha reproducido; se prueba forzandolo
         * con {@code -Dneo.ai.failTest=N}.
         */
        private boolean alreadyFailed(final SpellAbility sa) {
            try {
                // Las mismas condiciones que ComputerUtil.handlePlayingSpellAbility,
                // y las tierras fuera: esas se juegan sin pasar por ahi
                // (PlayerControllerAi.playChosenSpellAbility), asi que el motor
                // no las rechazaria.
                if (sa == null || sa.isLandAbility() || sa.isCopied() || sa.isTrigger()
                        || !getAi().hasFailedToCast(sa)) {
                    return false;
                }
                final String key = forge.ai.AiController.castKey(sa);
                if (!key.equals(lastFailedNote)) {
                    lastFailedNote = key;
                    System.out.println("[ia] " + getPlayer().getName() + ": " + sa.getHostCard()
                            + " ya fallo este turno, no se vuelve a intentar");
                }
                return true;
            } catch (final RuntimeException e) {
                // Si no se sabe, lo de siempre: decide la IA.
                return false;
            }
        }

        private boolean mayCast(final SpellAbility sa) {
            try {
                final forge.game.card.Card host = sa.getHostCard();
                if (host == null || host.isInPlay()) {
                    return true;
                }
                final forge.game.card.Card lki = forge.game.card.CardCopyService.getLKICopy(host);
                lki.setLKICMC(-1);
                lki.setLastKnownZone(host.getGame().getStackZone());
                lki.setCastFrom(host.getZone());
                return sa.checkRestrictions(lki, getPlayer());
            } catch (final RuntimeException e) {
                // Si no se sabe, lo de siempre: decide la IA.
                return true;
            }
        }

        /**
         * Resolver un disparo suyo sin pasar por el stack.
         *
         * <h2>Por que esta aqui</h2>
         *
         * <p>Es el tercer sitio por el que el motor entra en la IA, y el que
         * mas lejos llega: {@code WrappedAbility.resolve} resuelve el disparo
         * <b>entero</b> por dentro de esta llamada. O sea que una carta rara
         * que reviente al resolverse mata el hilo de la partida desde aqui, no
         * desde una decision de la IA.
         *
         * <p>Caso real, reportado jugando el 03-09-2026 y dos veces seguidas:
         * el jefe de Ascenso se quedaba sin esquemas y un "pon otro esquema en
         * movimiento" ({@code SetInMotionEffect}) llamaba a
         * {@code Player.setSchemeInMotion} <b>sin comprobar que quedara
         * alguno</b>; ese metodo hace {@code getZone(SchemeDeck).get(0)}, que
         * con el mazo vacio devuelve {@code null}, y {@code GameAction.moveTo}
         * reventaba con un NPE. La partida se caia a mitad y el jugador
         * aparecia en el mapa: <i>"en medio de la batalla con el boss me saca
         * de la partida"</i>.
         *
         * <h2>Y por que tragarselo es lo correcto aqui</h2>
         *
         * <p>No es solo que sea mejor que perder la partida — que tambien. En
         * ese caso concreto, lo que el efecto pedia era imposible: <b>no habia
         * otro esquema que poner en movimiento</b>. Saltarselo es exactamente
         * lo que tenia que pasar.
         *
         * <p>Lo que se pierde es que un disparo puede quedarse a medias, con la
         * primera mitad aplicada. Es el trato de siempre de esta clase, y sigue
         * siendo mejor que un hilo de partida muerto.
         *
         * <p>Va en {@code SafeAi} y no en Ascenso a proposito: el hueco del
         * motor no es de ese modo, y {@code SafeAi} lo llevan TODAS las
         * partidas (principio 8).
         */
        @Override
        public void playSpellAbilityNoStack(final SpellAbility effectSA,
                                            final boolean canSetupTargets) {
            try {
                if (canSetupTargets && ForEachPlayerTargets.applies(effectSA)) {
                    // Lo mismo que el de Forge (elegir y jugar), con el recorte
                    // de "uno por jugador" en medio. Ver ForEachPlayerTargets.
                    getAi().doTrigger(effectSA, true);
                    ForEachPlayerTargets.trim(effectSA);
                    forge.ai.ComputerUtil.playNoStack(getPlayer(), effectSA, getGame(), true);
                } else {
                    super.playSpellAbilityNoStack(effectSA, canSetupTargets);
                }
            } catch (final RuntimeException | StackOverflowError e) {
                if (!GUARD) {
                    throw e;
                }
                report(getPlayer(), "resolver "
                        + (effectSA == null || effectSA.getHostCard() == null
                            ? "un disparo suyo" : effectSA.getHostCard().getName()), e);
            }
        }

        /**
         * Un disparo suyo que apunta "para cada jugador, hasta uno que ese
         * jugador controle" (Nils, Discipline Enforcer): la IA se ponia dos
         * objetivos suyos. Ver {@link ForEachPlayerTargets}.
         *
         * <p>Solo en ESOS disparos se hace a mano lo que hace
         * {@code PlayerControllerAi.playTrigger}: preparar
         * ({@code prepareSingleSa}, que es privado: modal, quien elige los
         * objetivos, y {@code doTrigger}), recortar, y jugar. Cualquier otro
         * disparo va por el de Forge tal cual, asi que si Card-Forge cambia ese
         * camino, solo se nota en estos.
         */
        @Override
        public boolean playTrigger(final forge.game.card.Card host,
                                   final forge.game.trigger.WrappedAbility wrapperAbility,
                                   final boolean isMandatory) {
            if (!ForEachPlayerTargets.applies(wrapperAbility)) {
                return super.playTrigger(host, wrapperAbility, isMandatory);
            }
            if (!prepareLikeForge(host, wrapperAbility, isMandatory)) {
                return false;
            }
            ForEachPlayerTargets.trim(wrapperAbility);
            return forge.ai.ComputerUtil.playNoStack(wrapperAbility.getActivatingPlayer(), wrapperAbility,
                    getGame(), true);
        }

        /**
         * Por aqui entran casi todos sus disparos (los que van a la pila, Nils
         * incluido; {@link #playTrigger} solo ve los estaticos). Si ninguno
         * apunta "uno por jugador", el de Forge tal cual. Si alguno si, se
         * recorre en el MISMO orden que decide Forge y cada uno va al de Forge
         * de uno en uno, salvo esos, que se preparan, se recortan y se apilan
         * como hace Forge ({@code prepareSingleSa} + {@code playStack}).
         */
        @Override
        public void orderAndPlaySimultaneousSa(final List<SpellAbility> activePlayerSAs) {
            boolean any = false;
            for (final SpellAbility sa : activePlayerSAs) {
                any |= sa.isTrigger() && !sa.isCopied() && ForEachPlayerTargets.applies(sa);
            }
            if (!any) {
                super.orderAndPlaySimultaneousSa(activePlayerSAs);
                return;
            }
            for (final SpellAbility sa : orderSimultaneousSa(activePlayerSAs)) {
                if (sa.isTrigger() && !sa.isCopied() && ForEachPlayerTargets.applies(sa)) {
                    if (prepareLikeForge(sa.getHostCard(), sa, true)) {
                        ForEachPlayerTargets.trim(sa);
                        forge.ai.ComputerUtil.playStack(sa, getPlayer(), getGame());
                    }
                } else {
                    super.orderAndPlaySimultaneousSa(new java.util.ArrayList<>(List.of(sa)));
                }
            }
        }

        /** {@code PlayerControllerAi.prepareSingleSa}, que es privado. */
        private boolean prepareLikeForge(final forge.game.card.Card host, SpellAbility sa,
                                         final boolean isMandatory) {
            if (sa.getApi() == forge.game.ability.ApiType.Charm) {
                if (!forge.game.ability.effects.CharmEffect.makeChoices(sa)) {
                    return false;
                }
                if (!sa.hasParam("Random")) {
                    return true;
                }
                sa = sa.getSubAbility();
            }
            if (sa.hasParam("TargetingPlayer")) {
                final Player targetingPlayer = forge.game.ability.AbilityUtils.getDefinedPlayers(
                        host, sa.getParam("TargetingPlayer"), sa).get(0);
                sa.setTargetingPlayer(targetingPlayer);
                return targetingPlayer.getController().chooseTargetsFor(sa);
            }
            return getAi().doTrigger(sa, isMandatory);
        }

        /** Solo con -Dneo.ai.crashTest=true, y una sola vez por IA. */
        private void boom() {
            if (CRASH_ALWAYS || (CRASH_ONCE && !crashedOnce)) {
                crashedOnce = true;
                throw new IllegalStateException("fallo de IA de mentira (prueba)");
            }
        }

        /**
         * Anota el fallo y, si esa IA ya no levanta cabeza, la retira.
         *
         * <p>Retirarla es <b>concederla</b> ({@code Player.concede()}, que es
         * publica y solo apunta el resultado: el motor la saca en la siguiente
         * comprobacion de estado). En una partida a cuatro eso deja a los otros
         * tres jugando, que es de lo que se trataba. En una a dos termina la
         * partida — pero es que a dos ya se habia terminado.
         */
        private void report(final Player who, final String what, final Throwable e) {
            RESCUES.incrementAndGet();
            fails++;
            final String name = who == null ? "una IA" : who.getName();
            System.out.printf(Locale.ROOT,
                    "  [ia] %s ha fallado al %s (%s). Se salta esa decision (%d de %d).%n",
                    name, what, e, fails, MAX_FAILS);
            if (fails < MAX_FAILS || who == null || who.getOutcome() != null) {
                return;
            }
            System.out.printf(Locale.ROOT,
                    "  [ia] %s ha fallado %d veces: se retira de la partida"
                            + " para que los demas puedan seguir.%n", name, fails);
            try {
                who.concede();
                CONCEDES.incrementAndGet();
            } catch (final RuntimeException ex) {
                System.out.printf(Locale.ROOT, "  [ia] y encima no se ha podido retirar: %s%n", ex);
            }
        }
    }
}
