package forge.neo.deck;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import forge.deck.CommanderBracketCalculator;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgeConstants;
import forge.neo.NeoSettings;
import forge.neo.NeoText;
import forge.neo.match.NeoFormat;
import forge.util.FileUtil;
import forge.util.Localizer;

/**
 * <b>El bracket de Commander de un mazo</b> (Discord, 19-11-2026: <i>"support
 * for commander brackets (1-5 + uncategorized)? Being able to mark/categorize/
 * filter decks ... and also an option to limit which decks AI opponents can
 * pick"</i>). Sin JavaFX: lo usan el PC y Android.
 *
 * <p><b>Dos fuentes, y manda la tuya.</b> Se CALCULA un bracket minimo, del 2
 * al 5 ({@link #minimum}), y como la intencion del mazo no se puede calcular,
 * cada mazo se puede MARCAR a mano (1-5); sin marca, vale el calculado. "Sin
 * categoria" en el filtro son los que no has marcado.
 *
 * <p><b>Los brackets de Wizards del 14-12-2026, con reglas y lista NUESTRAS.</b>
 * Forge tiene su calculo ({@code CommanderBracketCalculator}), pero a
 * 17-12-2026 sigue con los de antes: del 1 al 4 y la lista vieja de Game
 * Changers. De el se usa lo que no ha cambiado - que cartas destruyen tierras,
 * cuales dan turnos extra y que parejas son combo - y aqui van los limites de
 * cada bracket y los 59 Game Changers ({@link #GAME_CHANGERS}). {@code deckcheck}
 * avisa si la lista de Forge deja de ser la vieja: ese dia se comparan y se
 * mira si lo nuestro sobra. Los mazos que GENERA Forge con "bracket maximo"
 * (Ascenso, Quest, Al azar) siguen con el calculo suyo: es su forma de medir
 * la fuerza, y cambiarlo cambiaria las semillas.
 *
 * <p><b>La marca va en {@code neo.properties}, no en el {@code .dck}</b>
 * ({@code bracket.<FORMATO>.<mazo>}): los de Forge y los de internet no se
 * pueden guardar desde el selector, y asi tambien se pueden marcar. Lo
 * comparten el PC y Android (decision 129). Si renombras un mazo, pierde la
 * marca (vuelve al calculado).
 *
 * <p><b>Los rivales al azar</b> ({@link #rivalsFirst}) van ordenados con los
 * que encajan delante, no filtrados: si ninguno encaja, sale uno igual, como
 * cuando no hay mazos legales ({@code RivalDecks}). Nunca un rival sin mazo.
 */
public final class DeckBracket {

    private DeckBracket() {
    }

    /** El mas alto que existe (Unlimited: ahi dentro esta el cEDH). */
    public static final int MAX = 5;

    private static final String KEY = "bracket.";

    /** Lo que se le pide a un rival al azar, comparado con tu mazo. */
    public enum Limit {
        ANY, AT_MOST, SAME, AT_LEAST;

        public String label() {
            return NeoText.get("bracket.limit." + name().toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** El ajuste de los rivales al azar, por formato. */
    public static Limit limit(final NeoFormat format) {
        final String v = NeoSettings.get(KEY + "limit." + (format == null ? "" : format.name()), "");
        for (final Limit l : Limit.values()) {
            if (l.name().equals(v)) {
                return l;
            }
        }
        return Limit.ANY;
    }

    public static void setLimit(final NeoFormat format, final Limit limit) {
        NeoSettings.set(KEY + "limit." + (format == null ? "" : format.name()),
                limit == null || limit == Limit.ANY ? null : limit.name());
        NeoSettings.save();
    }

    /** Si el bracket tiene sentido en este formato (los de comandante). */
    public static boolean appliesTo(final NeoFormat format) {
        return format != null && format.isCommanderStyle();
    }

    // ------------------------------------------------------------------
    //  La marca
    // ------------------------------------------------------------------

    private static String markKey(final NeoFormat format, final String deckName) {
        return KEY + (format == null ? "" : format.name()) + "." + deckName;
    }

    /** Lo mismo por NOMBRE de mazo (Android trabaja con resumenes, no con el Deck). */
    public static Integer marked(final NeoFormat format, final String deckName) {
        if (deckName == null || deckName.isEmpty()) {
            return null;
        }
        final int v = NeoSettings.getInt(markKey(format, deckName), 0);
        return v >= 1 && v <= MAX ? v : null;
    }

    public static void mark(final NeoFormat format, final String deckName, final Integer bracket) {
        if (deckName == null || deckName.isEmpty()) {
            return;
        }
        NeoSettings.set(markKey(format, deckName),
                bracket == null || bracket < 1 || bracket > MAX ? null : String.valueOf(bracket));
        NeoSettings.save();
    }

    /** El que le has puesto tu, 1-5, o null si no lo has marcado. */
    public static Integer marked(final NeoFormat format, final Deck deck) {
        return deck == null ? null : marked(format, deck.getName());
    }

    /** Marcarlo (1-5) o quitar la marca (null). Se guarda en el acto. */
    public static void mark(final NeoFormat format, final Deck deck, final Integer bracket) {
        if (deck != null) {
            mark(format, deck.getName(), bracket);
        }
    }

    // ------------------------------------------------------------------
    //  El calculado
    // ------------------------------------------------------------------

    /**
     * Por OBJETO: {@code Deck.equals} compara el contenido entero, y un mazo
     * guardado de nuevo es otro objeto (se recalcula, que es lo correcto). Se
     * vacia si crece demasiado, por no guardar los de antes para siempre.
     */
    private static final Map<Deck, Integer> CALCULATED =
            Collections.synchronizedMap(new IdentityHashMap<>());

    /** El minimo que le corresponde por lo que lleva, 2-5 ({@link #minimum}), recordado por mazo. */
    public static int calculated(final Deck deck) {
        if (deck == null) {
            return MIN_CALCULATED;
        }
        final Integer hit = CALCULATED.get(deck);
        if (hit != null) {
            return hit;
        }
        int b;
        try {
            b = minimum(deck);
        } catch (final RuntimeException e) {
            // Sin las listas de Forge (res/lists) o con un mazo raro: el mas bajo.
            b = MIN_CALCULATED;
        }
        if (CALCULATED.size() > 4000) {
            CALCULATED.clear();
        }
        CALCULATED.put(deck, b);
        return b;
    }

    /**
     * El minimo que se da por calculado: NUNCA POR DEBAJO DE 2 (Discord,
     * 20-11-2026: <i>"there are no Bracket 2 deck in the premade decks, they
     * are all classed as bracket 1 ... bracket 1 and 2 are technically the same
     * apart from the intent"</i>). Las restricciones del 1 y del 2 son las
     * mismas; solo cambia la intencion. El 1 lo pone quien quiera, a mano.
     */
    public static final int MIN_CALCULATED = 2;

    // ------------------------------------------------------------------
    //  Las reglas del 14-12-2026
    // ------------------------------------------------------------------

    /** Cuantos Game Changers caben en el 3 y en el 4, y cuantos de ellos de mana rapido en el 4. */
    private static final int CHANGERS_IN_3 = 3;
    private static final int CHANGERS_IN_4 = 6;
    private static final int FAST_MANA_IN_4 = 3;

    /** Los Game Changers de "Permanent Fast Mana": ninguno en el 3, tres como mucho en el 4. */
    static final Set<String> FAST_MANA = names("Ancient Tomb", "Chrome Mox", "Gaea's Cradle", "Gemstone Caverns",
            "Grim Monolith", "Lion's Eye Diamond", "Mana Vault", "Mishra's Workshop", "Mox Amber", "Mox Diamond",
            "Mox Opal", "Serra's Sanctum");

    /**
     * Los 59 Game Changers del 14-12-2026
     * (magic.wizards.com, "Commander Brackets Beta Update"). Entraron Griselbrand,
     * Sylvan Primordial, Entomb, Demonic Consultation, Tainted Pact, Displacer
     * Kitten, Mana Drain, Mox Opal, Mox Amber y Gemstone Caverns; salieron
     * Biorhythm, Coalition Victory, Consecrated Sphinx y Panoptic Mirror.
     */
    static final Set<String> GAME_CHANGERS = changers();

    /** Si esa carta es un Game Changer (la lista de arriba). */
    public static boolean isGameChanger(final String name) {
        return name != null && GAME_CHANGERS.contains(name);
    }

    private static Set<String> changers() {
        final Set<String> all = names(
                // Disruption
                "Aura Shards", "Braids, Cabal Minion", "Cyclonic Rift", "Drannith Magistrate", "Farewell",
                "Fierce Guardianship", "Force of Will", "Glacial Chasm", "Grand Arbiter Augustin IV", "Humility",
                "Narset, Parter of Veils", "Notion Thief", "Opposition Agent", "Orcish Bowmasters",
                "Teferi's Protection", "Tergrid, God of Fright", "The Tabernacle at Pendrell Vale",
                // Tutors
                "Crop Rotation", "Demonic Consultation", "Demonic Tutor", "Enlightened Tutor", "Entomb", "Gamble",
                "Gifts Ungiven", "Imperial Seal", "Intuition", "Mystical Tutor", "Natural Order",
                "Survival of the Fittest", "Tainted Pact", "Vampiric Tutor", "Worldly Tutor",
                // Resource Advantage
                "Bolas's Citadel", "Field of the Dead", "Griselbrand", "Jeska's Will", "Mana Drain", "Necropotence",
                "Rhystic Study", "Seedborn Muse", "Smothering Tithe", "Sylvan Primordial", "The One Ring",
                // Combo Pieces
                "Ad Nauseam", "Displacer Kitten", "Thassa's Oracle", "Underworld Breach");
        all.addAll(FAST_MANA);
        return all;
    }

    /**
     * Los que Forge tiene por "turnos encadenados" y dan UN turno y se acabaron.
     * La regla de ahora es si piensas tomar mas de un turno extra, con una carta
     * por mazo como vara de medir: una de estas, sola, no sube nada.
     */
    private static final Set<String> ONE_SINGLE_TURN = names("Time Warp", "Temporal Manipulation",
            "Capture of Jingzhou", "Timestream Navigator");

    private static Set<String> names(final String... cards) {
        final Set<String> out = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        Collections.addAll(out, cards);
        return out;
    }

    /** Lo que se ha encontrado en el mazo y cuenta para el bracket. */
    private record Findings(List<String> changers, List<String> fastMana, List<String> landDenial,
                            List<String> extraTurns, boolean manyTurns, List<String> combos) {

        int bracket() {
            if (!landDenial.isEmpty() || changers.size() > CHANGERS_IN_4 || fastMana.size() > FAST_MANA_IN_4) {
                return 5;
            }
            if (changers.size() > CHANGERS_IN_3 || !fastMana.isEmpty() || manyTurns || !combos.isEmpty()) {
                return 4;
            }
            return changers.isEmpty() ? MIN_CALCULATED : 3;
        }
    }

    private static Findings find(final Deck deck) {
        final Set<String> inDeck = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (deck != null) {
            for (final Map.Entry<PaperCard, Integer> e : deck.getAllCardsInASinglePool()) {
                // Los nombres de las dos caras, y el entero: los mismos que mira Forge.
                inDeck.addAll(CommanderBracketCalculator.getCardNames(e.getKey()));
            }
        }
        final List<String> chained = in(ForgeLists.CHAINED_TURNS, inDeck);
        final Set<String> turns = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        turns.addAll(in(ForgeLists.EXTRA_TURNS, inDeck));
        turns.addAll(chained);
        final boolean many = turns.size() > 1 || chained.stream().anyMatch(c -> !ONE_SINGLE_TURN.contains(c));
        final Set<String> combos = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (final String[] c : ForgeLists.COMBOS) {
            if (inDeck.contains(c[0]) && inDeck.contains(c[1])) {
                combos.add(c[0] + " + " + c[1]);
            }
        }
        return new Findings(in(GAME_CHANGERS, inDeck), in(FAST_MANA, inDeck), in(ForgeLists.LAND_DENIAL, inDeck),
                new ArrayList<>(turns), many, new ArrayList<>(combos));
    }

    /**
     * Las listas de Forge que siguen valiendo ({@code res/lists}), leidas de sus
     * mismos ficheros: {@code CommanderBracketCalculator} las tiene privadas y
     * solo da un numero y un texto, los dos con los limites de antes. Se leen la
     * primera vez que hace falta un bracket, ya con el motor cargado.
     */
    private static final class ForgeLists {
        static final Set<String> LAND_DENIAL = read(ForgeConstants.COMMANDER_BRACKET_MASS_LAND_DENIAL_FILE);
        static final Set<String> EXTRA_TURNS = read(ForgeConstants.COMMANDER_BRACKET_EXTRA_TURNS_FILE);
        static final Set<String> CHAINED_TURNS = read(ForgeConstants.COMMANDER_BRACKET_CHAINED_EXTRA_TURNS_FILE);
        /** Las parejas que son combo, de principio o de final de partida: ahora da igual. */
        static final List<String[]> COMBOS = new ArrayList<>();

        static {
            for (final String line : read(ForgeConstants.COMMANDER_BRACKET_COMBOS_FILE)) {
                final String[] p = line.split("\\s*\\|\\s*");
                if (p.length >= 3) {
                    COMBOS.add(new String[] {p[1].trim(), p[2].trim()});
                }
            }
        }
    }

    /** Un fichero de lista de Forge: una cosa por linea, y lo que sigue a # es comentario. */
    static Set<String> read(final String file) {
        final Set<String> out = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (final String line : FileUtil.readFile(file)) {
            final int hash = line.indexOf('#');
            final String name = (hash < 0 ? line : line.substring(0, hash)).trim();
            if (!name.isEmpty()) {
                out.add(name);
            }
        }
        return out;
    }

    private static List<String> in(final Set<String> list, final Set<String> deck) {
        final List<String> out = new ArrayList<>();
        for (final String name : list) {
            if (deck.contains(name)) {
                out.add(name);
            }
        }
        return out;
    }

    /**
     * El bracket minimo por lo que lleva el mazo AHORA, 2-5, sin recordarlo: es
     * el que usa el constructor, donde el mazo cambia sin dejar de ser el mismo
     * objeto. Para una lista, {@link #calculated}.
     *
     * <p>Destruccion masiva de tierras, 7 Game Changers o 4 de mana rapido: 5.
     * De 4 a 6 Game Changers, uno de mana rapido, mas de un turno extra o un
     * combo de dos cartas: 4. De 1 a 3 Game Changers: 3. Nada de eso: 2.
     */
    public static int minimum(final Deck deck) {
        return find(deck).bracket();
    }

    /**
     * El porque del calculado, en el idioma del juego: los titulos son los de
     * Forge y los motivos los nuestros (los suyos dicen los limites de antes).
     * En un 2, delante va por que no es un 1.
     */
    public static String explanation(final Deck deck) {
        try {
            final Findings f = find(deck);
            final int b = f.bracket();
            final StringBuilder sb = new StringBuilder();
            if (b == MIN_CALCULATED) {
                sb.append(NeoText.get("bracket.floor")).append("\n\n");
            }
            sb.append(forge("lblCommanderBracketMinimum", b)).append("\n\n");
            final int n = f.changers().size();
            section(sb, forge("lblCommanderBracketGameChangers"), f.changers(),
                    n > CHANGERS_IN_4 ? "bracket.reason.changers5" : n > CHANGERS_IN_3 ? "bracket.reason.changers4"
                            : n > 0 ? "bracket.reason.changers3" : null);
            section(sb, NeoText.get("bracket.fastMana"), f.fastMana(),
                    f.fastMana().size() > FAST_MANA_IN_4 ? "bracket.reason.fastMana5"
                            : f.fastMana().isEmpty() ? null : "bracket.reason.fastMana4");
            section(sb, forge("lblCommanderBracketMassLandDenial"), f.landDenial(),
                    f.landDenial().isEmpty() ? null : "bracket.reason.lands");
            section(sb, forge("lblCommanderBracketExtraTurns"), f.extraTurns(),
                    f.manyTurns() ? "bracket.reason.turns" : f.extraTurns().isEmpty() ? null : "bracket.reason.oneTurn");
            section(sb, forge("lblCommanderBracketTwoCardCombos"), f.combos(),
                    f.combos().isEmpty() ? null : "bracket.reason.combos");
            return sb.toString();
        } catch (final RuntimeException e) {
            return "";
        }
    }

    private static String forge(final String key, final Object... args) {
        return Localizer.getInstance().getMessage(key, args);
    }

    private static void section(final StringBuilder sb, final String title, final List<String> cards,
                                final String reason) {
        sb.append(title).append('\n');
        if (cards.isEmpty()) {
            sb.append("  ").append(forge("lblNone")).append('\n');
        }
        for (final String card : cards) {
            sb.append("  ").append(card).append('\n');
        }
        if (reason != null) {
            sb.append("  ").append(NeoText.get(reason)).append('\n');
        }
        sb.append('\n');
    }

    /** El que vale: el tuyo si lo has marcado, si no el calculado. */
    public static int of(final NeoFormat format, final Deck deck) {
        final Integer m = marked(format, deck);
        return m != null ? m : calculated(deck);
    }

    // ------------------------------------------------------------------
    //  Filtro y rivales
    // ------------------------------------------------------------------

    /** Lo que se elige en el filtro: 0 = todos, 1-5 = ese bracket, -1 = sin marcar. */
    public static final int FILTER_ANY = 0;
    public static final int FILTER_UNMARKED = -1;

    public static boolean matches(final NeoFormat format, final Deck deck, final int filter) {
        if (filter == FILTER_ANY) {
            return true;
        }
        if (filter == FILTER_UNMARKED) {
            return marked(format, deck) == null;
        }
        return of(format, deck) == filter;
    }

    /** Las opciones del filtro, en orden: todos, 1..5, sin marcar. */
    public static int[] filterValues() {
        return new int[] {FILTER_ANY, 1, 2, 3, 4, 5, FILTER_UNMARKED};
    }

    public static String filterLabel(final int filter) {
        return filter == FILTER_ANY ? NeoText.get("bracket.filter.any")
                : filter == FILTER_UNMARKED ? NeoText.get("bracket.filter.unmarked")
                : NeoText.get("bracket.filter.n", filter, name(filter));
    }

    /** Lo mismo, corto, para el filtro cerrado: "Bracket", "B4", "Sin poner". */
    public static String shortFilterLabel(final int filter) {
        return filter == FILTER_ANY ? NeoText.get("bracket.title")
                : filter == FILTER_UNMARKED ? NeoText.get("bracket.filter.unmarkedShort")
                : NeoText.get("bracket.badge", filter);
    }

    /** El nombre del bracket: Exhibition, Battlecruiser, Clash, High-Power, Unlimited. */
    public static String name(final int bracket) {
        return bracket >= 1 && bracket <= MAX ? NeoText.get("bracket.name." + bracket) : "";
    }

    /** Si un rival con ese mazo encaja con el limite, contra tu bracket. */
    public static boolean fits(final NeoFormat format, final Deck rival, final int mine, final Limit limit) {
        if (limit == null || limit == Limit.ANY || rival == null) {
            return true;
        }
        final int b = of(format, rival);
        switch (limit) {
            case AT_MOST:
                return b <= mine;
            case SAME:
                return b == mine;
            case AT_LEAST:
                return b >= mine;
            default:
                return true;
        }
    }

    /**
     * La bolsa de los rivales al azar con los que encajan DELANTE, cada grupo
     * en el orden que traia (el sorteo, y los modernos antes si toca). Con
     * {@link Limit#ANY}, o fuera de Commander, la misma lista.
     */
    public static List<Deck> rivalsFirst(final NeoFormat format, final List<Deck> pool, final Deck mine) {
        final Limit limit = limit(format);
        if (pool == null || mine == null || limit == Limit.ANY || !appliesTo(format)) {
            return pool;
        }
        final int me = of(format, mine);
        final List<Deck> good = new ArrayList<>();
        final List<Deck> rest = new ArrayList<>();
        for (final Deck d : pool) {
            (fits(format, d, me, limit) ? good : rest).add(d);
        }
        good.addAll(rest);
        return good;
    }
}
