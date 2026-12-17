package forge.neo.deck;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.TreeSet;

import forge.card.CardRules;
import forge.card.ColorSet;
import forge.deck.CardPool;
import forge.deck.CommanderBracketCalculator;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.deck.DeckSection;
import forge.deck.DeckgenUtil;
import forge.game.GameType;
import forge.deck.generation.DeckGeneratorBase;
import forge.gamemodes.limited.CardThemedCommanderDeckBuilder;
import forge.gamemodes.limited.CardThemedDeckBuilder;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.neo.ascent.AscentSynergy;
import forge.neo.ascent.CommanderTheme;
import forge.util.MyRandom;

/**
 * Los mazos de Commander que monta el generador de Forge, sin las cartas que
 * el propio formato no deja meter.
 *
 * <p><b>Por que existe.</b> {@code DeckgenUtil.generateRandomCommanderDeck}
 * sin {@code isCardGen} baraja el pozo entero de la identidad del comandante
 * con {@code DeckFormat.isLegalCardPredicate}, que mira la lista de prohibidas
 * pero <b>no</b> el limite de copias que trae la propia carta
 * ({@code K:DeckLimit}). Y hay una con limite cero: <b>Gleemox</b>, la broma
 * de los promos de MTGO — <i>"This card is banned."</i>,
 * {@code K:DeckLimit:0}. Es incolora, asi que cabe con cualquier comandante:
 * medido el 02-10-2026, <b>3 de cada 300</b> mazos al azar la traian (y 2 de
 * 200 con un comandante monoblanco, que tiene menos pozo donde diluirla). El
 * motor la da luego por ilegal ({@code "must not contain more than 0 copies
 * of the card Gleemox"}), pero nadie se lo pregunta a un rival: la partida
 * empezaba igual y la IA jugaba con un Mox gratis que dice que esta prohibido.
 * Es lo que hizo fallar {@code deckcheck} con Brad Boimler.
 *
 * <p>No se toca el generador (regla de oro): se limpia lo que devuelve. Lo que
 * sobra se cambia por <b>la basica que el mazo ya lleva mas</b> — la misma
 * impresion, para no colar otra edicion en una run de Ascenso con expansiones
 * elegidas — y el mazo se queda en su tamaño. Solo si no trae ninguna se usa
 * Wastes, que es lo que pone el Adventure de Forge para rellenar
 * ({@code DuelScene.PLACEHOLDER_MAIN}): incolora y basica, vale con cualquier
 * comandante (si el formato la deja; si no, la carta sale sin sustituta).
 *
 * <p>Solo toca el <b>principal</b>, que es lo que monta el generador, y solo
 * cuenta lo que hay fuera de el si se le pasa:
 * {@link #fixCopyLimits(Deck, DeckFormat, CardPool)}. Es lo que usa "Generar
 * mazo" del constructor, con la zona de mando y el banquillo del jugador, que
 * el generador no conoce. ⚠️ Y en ese mismo camino — Oathbreaker con
 * {@code isCardGen=true} — el generador repite tambien <b>su propia</b> zona
 * de mando: medido el 02-10-2026, 68 de 200 mazos de Arlinn Kord traian en el
 * principal el planeswalker o el hechizo que el mismo habia elegido. En
 * Commander (800 mazos, con y sin {@code isCardGen}) y en el "Generame uno" de
 * Oathbreaker, Brawl y Tiny Leaders (600), ni una vez. Un sitio nuevo que
 * genere Oathbreaker con {@code isCardGen=true} y se quede el mazo entero
 * tiene que pasarle su propia zona de mando.
 *
 * <p>El camino de {@code isCardGen=true} saca las cartas de mazos de verdad y
 * no la trajo ninguna vez (0 de 150 con Krenko), pero pasar por aqui no cuesta
 * nada: si no hay nada de mas, el mazo no se toca.
 *
 * <p><b>Y las cartas nuestras, a cero copias</b> ({@link #notForDecks}).
 * Discord, 10-10-2026, con captura: <i>"Forgefather's Anvil is broken. Can't
 * play it"</i> — una reliquia de Ascenso en el mazo de salida de una run de
 * Commander. {@code AscentRelics} las mete en la base de cartas de verdad, y
 * su {@code AI:RemoveDeck:All} solo las aparta de los mazos de la IA: el
 * mismo camino de arriba, el que baraja el pozo entero para un mazo
 * <b>humano</b>, no mira ninguna marca, y como son incoloras caben con
 * cualquier comandante. Sin coste no se pueden lanzar: una carta muerta. Pasa
 * en cuanto Ascenso las ha registrado, o sea en la propia run y en cualquier
 * "Generar mazo" de despues en la misma sesion.
 *
 * <p>Y un caso que no se arregla limpiando: con un comandante que admite
 * companero de mando el generador monta para <b>otra</b> zona de mando. Eso
 * no se lava despues, se monta de otra forma: {@link #forCommandZone}.
 */
public final class GeneratedDecks {

    private GeneratedDecks() {
    }

    /** La basica de reserva, si el mazo no trae ninguna. */
    private static final String FALLBACK_BASIC = "Wastes";

    /**
     * "Genérame uno": comandante al azar y su mazo, ya limpio.
     *
     * <p>Es {@code DeckgenUtil.generateCommanderDeck} y nada mas: el que usan
     * el selector de rival, el torneo y la sala en red.
     */
    public static Deck commanderDeck(final boolean forAi, final GameType type) {
        final Deck deck = type == GameType.Commander ? randomCommanderDeck(forAi, type.getDeckFormat())
                : DeckgenUtil.generateCommanderDeck(forAi, type);
        if (deck != null) {
            fixCopyLimits(deck, type.getDeckFormat());
        }
        return deck;
    }

    /**
     * Lo de {@code DeckgenUtil.generateCommanderDeck} (un comandante legal al
     * azar, con la misma criba), pero el mazo con {@link #forCommander}: Forge
     * lo montaba siempre por colores, aunque conociera al comandante
     * (16-11-2026). Los que admiten companero siguen con el generador, que les
     * busca uno.
     */
    private static Deck randomCommanderDeck(final boolean forAi, final DeckFormat format) {
        final Predicate<CardRules> canPlay = forAi ? DeckGeneratorBase.AI_CAN_PLAY
                : forge.card.CardRulesPredicates.IS_KEPT_IN_RANDOM_DECKS;
        final List<PaperCard> legal = new ArrayList<>();
        for (final PaperCard c : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            if (format.isLegalCard(c) && format.isLegalCommander(c.getRules()) && canPlay.test(c.getRules())) {
                legal.add(c);
            }
        }
        if (legal.isEmpty()) {
            return DeckgenUtil.generateCommanderDeck(forAi, GameType.Commander);
        }
        final PaperCard commander = legal.get(MyRandom.getRandom().nextInt(legal.size()));
        if (commander.getRules().canBePartnerCommander()) {
            return DeckgenUtil.generateRandomCommanderDeck(commander, format, forAi,
                    AscentSynergy.knows(commander));
        }
        return forCommander(commander, format, forAi);
    }

    /** Cuantas cartas del tema van delante, como mucho: el resto es el relleno de sus colores. */
    static final int THEMED = 35;

    /**
     * El mazo para un comandante que <b>la matriz no conoce</b>, con el tema
     * leido de su carta ({@link CommanderTheme}: sus pistas, los tipos que pide,
     * tribus y mecanicas como landfall, mill o cementerio). 16-11-2026, Ana:
     * <i>"cuando forge no reconoce el comandante, en vez de hacer uno solo con
     * los colores correctos pero sin sinergia"</i>. Lo que hacia Forge
     * ({@code isCardGen=false}) eran 400 cartas al azar de su identidad.
     *
     * <p>Aqui van primero hasta {@link #THEMED} cartas del tema (en orden al
     * azar con peso, lo mas jugado antes) y detras el relleno de sus colores,
     * tambien con el peso de lo que se juega en Commander
     * ({@link AscentSynergy#popularity()}): ramp, robo y quitar que de verdad se
     * usan, y no una carta cualquiera. Lo monta <b>el mismo montador</b> que el
     * generador ({@code CardThemedCommanderDeckBuilder}: curva, tierras y
     * colores), que recorre la lista en orden; el tope de bracket, el de las
     * preferencias.
     *
     * <p>Solo en Commander y Tiny Leaders: Oathbreaker necesita su hechizo
     * insignia y Brawl sale de otra matriz; ahi sigue el de siempre.
     *
     * @param partner     el segundo comandante del jugador, o null
     * @param outsideMain lo que ya va fuera del principal, para no repetirlo
     * @return el mazo, o null si la carta no da ninguna pista (y entonces el de
     *         siempre de Forge) o el formato no es de los de arriba
     */
    public static Deck themed(final PaperCard commander, final PaperCard partner, final DeckFormat format,
                              final CardPool outsideMain, final boolean forAi) {
        if (commander == null || !(format.equals(DeckFormat.Commander) || format.equals(DeckFormat.TinyLeaders))) {
            return null;
        }
        final Map<String, Map.Entry<PaperCard, Integer>> theme = new LinkedHashMap<>();
        for (final PaperCard cmd : partner == null ? List.of(commander) : List.of(commander, partner)) {
            for (final Map.Entry<PaperCard, Integer> e : CommanderTheme.poolOf(cmd)) {
                theme.merge(e.getKey().getName(), e, (a, b) -> a);
            }
        }
        if (theme.isEmpty()) {
            return null;
        }
        final ColorSet identity = ColorSet.fromMask(commander.getRules().getColorIdentity().getColor()
                | (partner == null ? 0 : partner.getRules().getColorIdentity().getColor()));
        final Predicate<CardRules> colours = new CardThemedDeckBuilder.MatchColorIdentity(identity)
                .or(DeckGeneratorBase.COLORLESS_CARDS);
        final Set<String> taken = new HashSet<>(countByNormalizedName(outsideMain).keySet());
        taken.add(normalized(commander.getName()));
        if (partner != null) {
            taken.add(normalized(partner.getName()));
        }
        final Predicate<PaperCard> fits = c -> format.isLegalCard(c) && colours.test(c.getRules())
                && !c.getRules().getType().isBasicLand() && !notForDecks(c)
                && (!forAi || DeckGeneratorBase.AI_CAN_PLAY.test(c.getRules()))
                && !taken.contains(normalized(c.getName()));

        final List<PaperCard> candidates = new ArrayList<>();
        final Set<String> seen = new HashSet<>();
        for (final PaperCard c : weightedOrder(new ArrayList<>(theme.values()))) {
            if (candidates.size() >= THEMED) {
                break;
            }
            if (fits.test(c) && seen.add(c.getName())) {
                candidates.add(c);
            }
        }
        if (candidates.isEmpty()) {
            return null;
        }
        final int themed = candidates.size();
        // El relleno: todo lo de sus colores, lo mas jugado antes.
        final Map<String, Integer> weight = new HashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : AscentSynergy.popularity()) {
            weight.merge(e.getKey().getName(), e.getValue(), Math::max);
        }
        final List<Map.Entry<PaperCard, Integer>> rest = new ArrayList<>();
        for (final PaperCard c : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            if (!seen.contains(c.getName()) && fits.test(c)) {
                rest.add(Map.entry(c, weight.getOrDefault(c.getName(), 1)));
            }
        }
        for (final PaperCard c : weightedOrder(rest)) {
            if (candidates.size() >= 400) {
                break;
            }
            candidates.add(c);
        }
        final int maxBracket = FModel.getPreferences().getPrefInt(FPref.DECKGEN_MAXIMUM_COMMANDER_BRACKET);
        final List<PaperCard> pool = limitToBracket(candidates, commander, partner, maxBracket);

        final CardThemedCommanderDeckBuilder gen =
                new CardThemedCommanderDeckBuilder(commander, partner, pool, forAi, format);
        gen.setSingleton(true);
        gen.setUseArtifacts(!FModel.getPreferences().getPrefBoolean(FPref.DECKGEN_ARTIFACTS));
        final CardPool cards = gen.getDeck(format.getMainRange().getMaximum(), forAi);

        final Deck deck = new Deck("Generated " + format + " deck (" + commander.getName()
                + (partner == null ? "" : "--" + partner.getName()) + ")");
        deck.setDirectory("generated/commander");
        deck.getMain().addAll(cards);
        deck.getOrCreate(DeckSection.Commander).add(commander);
        if (partner != null) {
            deck.get(DeckSection.Commander).add(partner);
        }
        System.out.println("[tema] mazo de " + commander.getName() + ": " + CommanderTheme.clues(commander)
                + ", " + themed + " candidatas del tema");
        return deck;
    }

    /**
     * El mazo para este comandante, el mejor que se sabe hacer: con la matriz
     * de Forge si lo conoce ({@code isCardGen=true}), con su tema
     * ({@link #themed}) si no, y si su carta tampoco da pistas, el de siempre
     * (sus colores). Para un comandante sin companero propio: los que lo
     * admiten van por {@link #forCommandZone}.
     */
    public static Deck forCommander(final PaperCard commander, final DeckFormat format, final boolean forAi) {
        if (AscentSynergy.knows(commander)) {
            try {
                return DeckgenUtil.generateRandomCommanderDeck(commander, format, forAi, true);
            } catch (final RuntimeException e) {
                System.err.println("[generar] la matriz ha fallado con " + commander.getName() + ": " + e);
            }
        }
        final Deck t = themed(commander, null, format, new CardPool(), forAi);
        return t != null ? t : DeckgenUtil.generateRandomCommanderDeck(commander, format, forAi, false);
    }

    /**
     * Si {@code generateRandomCommanderDeck} le buscaria a este comandante un
     * companero de mando <b>suyo</b>, y montaria el mazo para los dos.
     *
     * <p>Es la misma pregunta que se hace el generador con {@code isCardGen}:
     * en Oathbreaker el segundo hueco es el hechizo insignia (y eso ya lo
     * limpia {@link #fixCopyLimits}); en el resto, cualquier comandante que
     * admita companero — Partner, Background, Doctor... —, tenga el jugador
     * uno puesto o no.
     */
    public static boolean picksItsOwnPartner(final PaperCard commander, final DeckFormat format) {
        return commander != null && !format.equals(DeckFormat.Oathbreaker)
                && commander.getRules().canBePartnerCommander();
    }

    /**
     * "Generar mazo" del constructor para un comandante que admite companero:
     * el principal para la zona de mando <b>del jugador</b>.
     *
     * <p><b>Por que no vale el generador.</b> Solo recibe un comandante, y si
     * admite companero le busca <b>siempre</b> uno suyo, al azar
     * ({@code getRandomPartnerCommander}), y monta 98 cartas para la identidad
     * de los dos. El constructor tiraba ese companero y se quedaba el
     * principal: medido el 02-10-2026, Thrasios solo, <b>20 de 20</b> mazos
     * con 7-30 cartas fuera de su identidad y una carta de menos (98 + 1);
     * Thrasios con Tymna, <b>14 de 30</b> (cuando le tocaba Rograkh o Kraum).
     * Cambiar lo de fuera por basicas lo dejaba legal, pero con ~20 tierras de
     * mas.
     *
     * <p>Asi que se hace lo que hace el generador con {@code isCardGen=true},
     * con el companero que tiene puesto el jugador o con ninguno: las cartas
     * que la matriz de Commander junta con <b>los dos</b> (sumando lo que se
     * juega con cada uno), ordenadas al azar con peso
     * ({@code prepareWeightedRandomizedCardPool}), sin lo que el formato no
     * deja ni lo que ya esta en la zona de mando o el banquillo, con el tope de
     * bracket de las preferencias, y <b>el mismo montador</b>
     * ({@code CardThemedCommanderDeckBuilder}, que usa el companero para los
     * colores y para quitarle una carta al tamanyo). Lo unico del generador que
     * no se copia es el recorte al azar de hasta cuatro cartas: el orden con
     * peso ya da la variedad.
     *
     * <p>La matriz es la de Commander tambien en Tiny Leaders, como en el
     * generador. Brawl sale de otra (la de Estandar), pero hoy <b>ningun</b>
     * comandante de Brawl admite companero (medido el 02-10-2026: 0, por 224
     * de Commander y 95 de Tiny Leaders); si llega uno, aqui se monta con las
     * cartas de la de Commander que Brawl deja, que es legal aunque no sea la
     * suya.
     *
     * <p>No limpia el limite de copias: eso lo hace quien lo llama, con
     * {@link #fixCopyLimits(Deck, DeckFormat, CardPool)}, igual que con lo que
     * devuelve el generador.
     *
     * @param partner     el segundo comandante del jugador, o null
     * @param outsideMain lo que el mazo ya lleva fuera del principal (banquillo
     *                    y zona de mando), para no repetirlo
     * @return el mazo con su zona de mando, o null si la matriz no conoce a
     *         ninguno de los dos (como el generador, que ahi revienta)
     */
    public static Deck forCommandZone(final PaperCard commander, final PaperCard partner,
                                      final DeckFormat format, final CardPool outsideMain) {
        return forCommandZone(commander, partner, format, outsideMain,
                FModel.getPreferences().getPrefInt(FPref.DECKGEN_MAXIMUM_COMMANDER_BRACKET));
    }

    /**
     * Igual, con el techo de potencia que se diga y no el de las preferencias:
     * Ascenso monta su mazo de salida con el suyo ({@code AscentSeedDeck}).
     */
    public static Deck forCommandZone(final PaperCard commander, final PaperCard partner,
                                      final DeckFormat format, final CardPool outsideMain,
                                      final int maxBracket) {
        final Map<String, Map.Entry<PaperCard, Integer>> together = new LinkedHashMap<>();
        for (final PaperCard cmd : partner == null ? List.of(commander) : List.of(commander, partner)) {
            for (final Map.Entry<PaperCard, Integer> e : AscentSynergy.poolOf(cmd)) {
                together.merge(e.getKey().getName(), e,
                        (a, b) -> Map.entry(a.getKey(), a.getValue() + b.getValue()));
            }
        }
        if (together.isEmpty()) {
            return null;
        }

        final Set<String> taken = new HashSet<>(countByNormalizedName(outsideMain).keySet());
        taken.add(normalized(commander.getName()));
        if (partner != null) {
            taken.add(normalized(partner.getName()));
        }
        final List<PaperCard> candidates = new ArrayList<>();
        for (final PaperCard c : weightedOrder(new ArrayList<>(together.values()))) {
            if (format.isLegalCard(c) && !taken.contains(normalized(c.getName()))) {
                candidates.add(c);
            }
        }
        fillShort(candidates, commander, partner, format, taken);
        final List<PaperCard> pool = limitToBracket(candidates, commander, partner, maxBracket);

        final CardThemedCommanderDeckBuilder gen =
                new CardThemedCommanderDeckBuilder(commander, partner, pool, false, format);
        gen.setSingleton(true);
        gen.setUseArtifacts(!FModel.getPreferences().getPrefBoolean(FPref.DECKGEN_ARTIFACTS));
        final CardPool cards = gen.getDeck(format.getMainRange().getMaximum(), false);

        final Deck deck = new Deck("Generated " + format + " deck (" + commander.getName()
                + (partner == null ? "" : "--" + partner.getName()) + ")");
        deck.setDirectory("generated/commander");
        deck.getMain().addAll(cards);
        deck.getOrCreate(DeckSection.Commander).add(commander);
        if (partner != null) {
            deck.get(DeckSection.Commander).add(partner);
        }
        return deck;
    }

    /** Con menos hechizos que estos, el montador de Forge rellena al azar (usa unos 65). */
    public static final int ENOUGH_SPELLS = 85;

    /**
     * Cuantas de estas puede usar el montador: ni tierras ni de otro color, que
     * las descarta el (de las 256 de Tevesh Szat, casi todas son de los colores
     * de los companeros con que se juega).
     */
    public static int spells(final List<PaperCard> cards, final ColorSet identity) {
        int n = 0;
        for (final PaperCard c : cards) {
            if (!c.getRules().getType().isLand()
                    && c.getRules().getColorIdentity().hasNoColorsExcept(identity)) {
                n++;
            }
        }
        return n;
    }

    /**
     * Si los candidatos no llegan para un mazo (Tevesh Szat con Keleth: la
     * matriz conoce muy pocas cartas de SUS colores), los completa con lo que mas se
     * juega de sus colores.
     *
     * <p>Sin esto los completaba el montador ({@code addRandomCards}) con
     * cualquier carta, y <b>con un azar sin semilla</b>: el mismo codigo de
     * Ascenso daba otro mazo cada vez (17-12-2026).
     */
    private static void fillShort(final List<PaperCard> candidates, final PaperCard commander,
                                  final PaperCard partner, final DeckFormat format, final Set<String> taken) {
        final ColorSet identity = ColorSet.fromMask(commander.getRules().getColorIdentity().getColor()
                | (partner == null ? 0 : partner.getRules().getColorIdentity().getColor()));
        final int missing = ENOUGH_SPELLS - spells(candidates, identity);
        if (missing <= 0) {
            return;
        }
        final Set<String> seen = new HashSet<>(taken);
        for (final PaperCard c : candidates) {
            seen.add(normalized(c.getName()));
        }
        final Map<String, Integer> weight = new HashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : AscentSynergy.popularity()) {
            weight.merge(e.getKey().getName(), e.getValue(), Math::max);
        }
        final List<Map.Entry<PaperCard, Integer>> rest = new ArrayList<>();
        for (final PaperCard c : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            if (!c.getRules().getType().isLand() && format.isLegalCard(c) && !notForDecks(c)
                    && c.getRules().getColorIdentity().hasNoColorsExcept(identity)
                    && !c.getRules().getAiHints().getRemAIDecks()
                    && !seen.contains(normalized(c.getName()))) {
                rest.add(Map.entry(c, weight.getOrDefault(c.getName(), 1)));
            }
        }
        // Por nombre antes de sortear: el orden de carga no puede decidir nada.
        rest.sort(java.util.Comparator.comparing(e -> e.getKey().getName()));
        final List<PaperCard> order = weightedOrder(rest);
        candidates.addAll(order.subList(0, Math.min(missing, order.size())));
    }

    /**
     * Las cartas en orden al azar <b>con peso</b>: lo que mas se juega sale
     * antes, sin ser siempre lo mismo. Es
     * {@code DeckgenUtil.prepareWeightedRandomizedCardPool}, que es privado.
     */
    private static List<PaperCard> weightedOrder(final List<Map.Entry<PaperCard, Integer>> pool) {
        final Map<Map.Entry<PaperCard, Integer>, Double> key = new IdentityHashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : pool) {
            key.put(e, Math.log(MyRandom.getRandom().nextDouble()) / Math.max(1, e.getValue()));
        }
        pool.sort((a, b) -> Double.compare(key.get(b), key.get(a)));
        final List<PaperCard> out = new ArrayList<>(pool.size());
        for (final Map.Entry<PaperCard, Integer> e : pool) {
            out.add(e.getKey());
        }
        return out;
    }

    /**
     * Lo mismo que {@code DeckgenUtil.limitCardsToCommanderBracket}, que es
     * privado: se van metiendo cartas mientras el mazo que resultaria —
     * comandante y companero incluidos — no pase del bracket. Solo hace algo
     * entre 1 y 3, igual que alli. El bracket lo calcula el motor
     * ({@code CommanderBracketCalculator}).
     *
     * <p><b>Salvo si el comandante ya se pasa EL SOLO</b> (17-12-2026): Grand
     * Arbiter Augustin IV es un <i>game changer</i>, o sea bracket 3, y con
     * techo 2 no entraba NI UNA carta. El montador se quedaba sin candidatas y
     * rellenaba el mazo con cartas al azar, con un azar que encima no lleva
     * semilla ({@code CardThemedDeckBuilder.addRandomCards}): un mazo sin
     * sentido, y distinto cada vez con el mismo codigo de Ascenso. Su potencia
     * ya la ha elegido el jugador; lo que se limita es lo demas, asi que las
     * cartas se juzgan sin contarlo a el.
     *
     * @param partner el segundo comandante, o null
     */
    public static List<PaperCard> limitToBracket(final List<PaperCard> cards, final PaperCard commander,
                                                 final PaperCard partner, final int maxBracket) {
        if (maxBracket < 1 || maxBracket >= 4) {
            return cards;
        }
        final List<PaperCard> out = new ArrayList<>();
        Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.addAll(CommanderBracketCalculator.getCardNames(commander));
        names.addAll(CommanderBracketCalculator.getCardNames(partner));
        if (CommanderBracketCalculator.calculate(names).getBracket() > maxBracket) {
            names.clear();
        }
        for (final PaperCard c : cards) {
            final Set<String> next = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            next.addAll(names);
            next.addAll(CommanderBracketCalculator.getCardNames(c));
            if (CommanderBracketCalculator.calculate(next).getBracket() <= maxBracket) {
                out.add(c);
                names = next;
            }
        }
        return out;
    }

    /**
     * Cambia por una basica cada carta que el formato no deja tener tantas
     * veces en el principal.
     *
     * <p>El limite lo contesta el motor ({@code DeckFormat.getMaxCardCopies}):
     * el de la carta si trae {@code DeckLimit}, ninguno si es basica o "any
     * number of", y el del formato si no. Se cuenta por nombre, que es como
     * cuenta {@code getDeckConformanceProblem}.
     *
     * @return cuantas cartas ha cambiado (0 si el mazo ya estaba bien)
     */
    public static int fixCopyLimits(final Deck deck, final DeckFormat format) {
        return fixCopyLimits(deck, format, new CardPool());
    }

    /**
     * Lo mismo, contando tambien lo que el mazo ya lleva <b>fuera</b> del
     * principal.
     *
     * <p>Es "Generar mazo" del constructor: el principal sale del generador y
     * la zona de mando y el banquillo son los del jugador. El generador solo
     * recibe el comandante, asi que el hechizo insignia (Oathbreaker) y el
     * companero del banquillo no los conoce y los puede meter en el principal:
     * medido el 02-10-2026, <b>18 de 30</b> mazos de Arlinn Kord traian su
     * Moonmist y 18 de 30 de Runo Stromkirk su Gyruda — y el mazo recien
     * generado salia ya sin poderse guardar (<i>"must not contain more than 1
     * copies of the card Moonmist"</i>).
     *
     * <p>Se cuenta como {@code DeckFormat.getDeckConformanceProblem}: por
     * nombre normalizado, y las cartas con un numero fijo
     * ({@code DeckLimit}, los Siete Enanos) solo en el principal. Solo se
     * quita del principal: lo de fuera es del jugador.
     *
     * @param outsideMain lo que el mazo lleva fuera del principal y el motor
     *        cuenta con el (banquillo y zona de mando)
     */
    public static int fixCopyLimits(final Deck deck, final DeckFormat format, final CardPool outsideMain) {
        final CardPool main = deck.getMain();
        final Map<String, Integer> outside = countByNormalizedName(outsideMain);
        final Set<String> seen = new HashSet<>();
        final List<String> removed = new ArrayList<>();
        final boolean colourless = colourlessCommander(deck, outsideMain);
        int total = 0;
        for (final Map.Entry<PaperCard, Integer> e : entries(main)) {
            final String name = e.getKey().getName();
            if (!seen.add(name)) {
                continue;
            }
            final int inMain = main.countByName(name);
            final int alsoOutside = DeckFormat.canHaveSpecificNumberInDeck(e.getKey()) == null
                    ? outside.getOrDefault(normalized(name), 0) : 0;
            final int max = notForDecks(e.getKey()) || colourless && deadWithoutColours(e.getKey())
                    ? 0 : format.getMaxCardCopies(e.getKey());
            final int excess = Math.min(inMain, inMain + alsoOutside - max);
            if (excess <= 0) {
                continue;
            }
            removeByName(main, name, excess);
            total += excess;
            removed.add(excess > 1 ? name + " x" + excess : name);
        }
        refill(deck, format, total, removed);
        return total;
    }

    /**
     * <b>Maná que con un comandante incoloro no da nada</b> (Discord,
     * 07-11-2026, Ascenso con Molecule Man: <i>"since he is colorless any mana
     * stone that produces color of his identity will basically be a dull
     * card"</i>). Arcane Signet, Commander's Sphere, Command Tower, Path of
     * Ancestry, Hidden Hideout: TODAS sus habilidades de mana son "de un color
     * de la identidad de tu comandante", y sin colores eso no produce nada.
     * Opal Palace no: tambien da {C}. Se lee del script
     * ({@code Produced$ Combo ColorIdentity}), asi que las que salgan valen solas.
     */
    public static boolean deadWithoutColours(final PaperCard card) {
        if (card == null || card.getRules() == null) {
            return false;
        }
        boolean identityMana = false;
        for (final String a : card.getRules().getMainPart().getAbilities()) {
            if (!a.contains("AB$ Mana")) {
                continue;
            }
            if (!a.contains("Produced$ Combo ColorIdentity")) {
                return false;
            }
            identityMana = true;
        }
        return identityMana;
    }

    /**
     * Si el comandante (o los dos) no tiene ningun color. Del mazo, o si el
     * generador solo dio el principal, de lo que va fuera de el.
     */
    private static boolean colourlessCommander(final Deck deck, final CardPool outsideMain) {
        java.util.List<PaperCard> cmds = deck.getCommanders();
        if (cmds.isEmpty() && outsideMain != null) {
            cmds = new ArrayList<>();
            for (final Map.Entry<PaperCard, Integer> e : outsideMain) {
                if (e.getKey().getRules() != null && e.getKey().getRules().canBeCommander()) {
                    cmds.add(e.getKey());
                }
            }
        }
        if (cmds.isEmpty()) {
            return false;
        }
        for (final PaperCard c : cmds) {
            if (c.getRules() == null || !c.getRules().getColorIdentity().isColorless()) {
                return false;
            }
        }
        return true;
    }

    /**
     * Una carta que no va en ningun mazo: las nuestras — las reliquias de
     * Ascenso y el segundo aliento del jefe, que {@code AscentRelics} registra
     * con {@code setCustom()} — y cualquier otra personalizada. Ver la cabecera.
     */
    public static boolean notForDecks(final PaperCard card) {
        return card != null && card.getRules() != null
                && (card.getRules().isCustom() || uncastable(card.getRules()));
    }

    /**
     * Una carta sin coste que no es tierra y que no se puede suspender ni
     * empalmar: no hay forma de jugarla. Discord, 04-11-2026, con captura:
     * <i>"I don't think this card is meant to enter a ascent deck"</i> —
     * Garruk the Slayer, la de los Prerelease Challenge de M15 (cuarenta de
     * lealtad... para jugar CONTRA ella), en el mazo de salida de una run de
     * Commander. Forge la da por legal y su tema (planeswalkers) la cogia.
     * Ancestral Vision, Lotus Bloom o Living End se quedan: se suspenden.
     */
    static boolean uncastable(final forge.card.CardRules rules) {
        final forge.card.mana.ManaCost cost = rules.getManaCost();
        if (cost == null || !cost.isNoCost() || rules.getType().isLand()) {
            return false;
        }
        for (final String k : rules.getMainPart().getKeywords()) {
            if (k.startsWith("Suspend") || k.startsWith("Splice")) {
                return false;
            }
        }
        return true;
    }

    /**
     * Quita del principal las cartas que no van en ningun mazo
     * ({@link #notForDecks}) y las cambia por su basica, como
     * {@link #fixCopyLimits}.
     *
     * <p>Es para un mazo que <b>ya existe</b>: el de una run de Ascenso que se
     * monto antes del arreglo y se lleva la reliquia dentro. Uno recien
     * generado no lo necesita, porque pasa por {@link #fixCopyLimits}.
     *
     * @return cuantas ha cambiado (0 si no habia ninguna)
     */
    public static int dropCustomCards(final Deck deck) {
        if (deck == null) {
            return 0;
        }
        final CardPool main = deck.getMain();
        final List<String> removed = new ArrayList<>();
        int total = 0;
        for (final Map.Entry<PaperCard, Integer> e : entries(main)) {
            if (notForDecks(e.getKey())) {
                main.remove(e.getKey(), e.getValue());
                total += e.getValue();
                removed.add(e.getKey().getName());
            }
        }
        refill(deck, deck.has(DeckSection.Commander) ? DeckFormat.Commander : DeckFormat.Constructed,
                total, removed);
        return total;
    }

    /**
     * <b>Lo que no lleva ningun rival nuestro</b>: en Ascenso desde el acto 2
     * ({@code AscentBattle.withoutBanned}) y en la Quest siempre
     * ({@code QuestRivalSets.withoutBanned}). Pedido en Discord el 12-12-2026.
     * Aetherflux Reservoir se paga con 50 de vida y hace 50 de daño; es la
     * unica carta de Forge que cobra 50 de golpe. En tu mazo sigue valiendo.
     */
    public static final Set<String> RIVAL_BANNED = Set.of("Aetherflux Reservoir");

    /**
     * Ese mazo sin las cartas con esos nombres, cambiadas por su basica como en
     * {@link #fixCopyLimits}. Si no lleva ninguna devuelve <b>el mismo</b>; si
     * las lleva, una copia: el que llega puede ser un preconstruido de Forge, y
     * ese lo comparte toda la aplicacion.
     */
    public static Deck without(final Deck deck, final DeckFormat format, final Set<String> names) {
        if (deck == null) {
            return null;
        }
        Deck out = deck;
        final List<String> removed = new ArrayList<>();
        int total = 0;
        for (final String name : names) {
            final int copies = deck.getMain().countByName(name);
            if (copies == 0) {
                continue;
            }
            if (out == deck) {
                out = new Deck(deck, deck.getName());
            }
            removeByName(out.getMain(), name, copies);
            total += copies;
            removed.add(copies > 1 ? name + " x" + copies : name);
        }
        refill(out, format, total, removed);
        return out;
    }

    /** Pone {@code total} basicas en el hueco de lo quitado, y lo apunta. */
    private static void refill(final Deck deck, final DeckFormat format, final int total,
                               final List<String> removed) {
        if (total == 0) {
            return;
        }
        final CardPool main = deck.getMain();
        final PaperCard basic = mostCommonBasic(main, format);
        if (basic != null) {
            main.add(basic, total);
        }
        System.out.println("[neo] mazo generado (" + deck.getName() + "): fuera " + removed
                + (basic != null ? ", en su lugar " + total + " " + basic.getName()
                        : ", y sin basica con que rellenar"));
    }

    /** Cuantas copias hay de cada nombre, agrupadas como las agrupa el motor. */
    private static Map<String, Integer> countByNormalizedName(final CardPool pool) {
        final Map<String, Integer> out = new HashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : pool) {
            out.merge(normalized(e.getKey().getName()), e.getValue(), Integer::sum);
        }
        return out;
    }

    private static String normalized(final String name) {
        return FModel.getMagicDb().getCommonCards().getNormalizedName(name);
    }

    /** Una copia de las entradas, para poder tocar el pozo mientras se recorre. */
    private static List<Map.Entry<PaperCard, Integer>> entries(final CardPool pool) {
        final List<Map.Entry<PaperCard, Integer>> out = new ArrayList<>();
        for (final Map.Entry<PaperCard, Integer> e : pool) {
            out.add(Map.entry(e.getKey(), e.getValue()));
        }
        return out;
    }

    /** Quita {@code amount} copias de ese nombre, sea cual sea la impresion. */
    private static void removeByName(final CardPool pool, final String name, final int amount) {
        int left = amount;
        for (final Map.Entry<PaperCard, Integer> e : entries(pool)) {
            if (left == 0) {
                break;
            }
            if (e.getKey().getName().equals(name)) {
                final int n = Math.min(left, e.getValue());
                pool.remove(e.getKey(), n);
                left -= n;
            }
        }
    }

    /**
     * La basica de la que el mazo lleva mas copias; si no lleva ninguna,
     * Wastes, pero solo si el formato la deja (Brawl tira de unas pocas
     * expansiones). Si tampoco, nada: mejor una carta de menos, que el motor
     * dice con todas las letras, que una ilegal.
     */
    private static PaperCard mostCommonBasic(final CardPool pool, final DeckFormat format) {
        // Por NOMBRE, y a igualdad el primero por orden alfabetico: el mazo
        // reparte las basicas entre varios artes y se recorre en un orden que
        // depende de la impresion, asi que contando impresiones el mismo codigo
        // de Ascenso rellenaba con otra basica segun el arte preferido
        // (17-12-2026, ver ascent.StablePrint).
        final Map<String, Integer> copies = new java.util.TreeMap<>();
        final Map<String, PaperCard> prints = new HashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : pool) {
            if (e.getKey().getRules().getType().isBasicLand()) {
                copies.merge(e.getKey().getName(), e.getValue(), Integer::sum);
                prints.put(e.getKey().getName(), e.getKey());
            }
        }
        PaperCard best = null;
        int most = 0;
        for (final Map.Entry<String, Integer> e : copies.entrySet()) {
            if (e.getValue() > most) {
                best = prints.get(e.getKey());
                most = e.getValue();
            }
        }
        if (best != null) {
            return best;
        }
        final PaperCard wastes = FModel.getMagicDb().getCommonCards().getCard(FALLBACK_BASIC);
        return wastes != null && format.isLegalCard(wastes) ? wastes : null;
    }
}
