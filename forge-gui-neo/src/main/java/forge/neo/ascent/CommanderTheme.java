package forge.neo.ascent;

import java.util.AbstractMap;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;

import forge.card.CardRules;
import forge.card.CardSplitType;
import forge.card.CardType;
import forge.card.DeckHints;
import forge.item.PaperCard;
import forge.model.FModel;

/**
 * <b>De que va un comandante que la matriz no conoce</b>, leido de su propia
 * carta.
 *
 * <p>Discord, 02-11-2026: <i>"picking the new Codie as your commander will just
 * throw a random series of cards in ... none of them have Prepared spells"</i>,
 * y lo mismo con Tam, the Possibility y los planeswalkers. {@link AscentSynergy}
 * sale de mazos reales, y de un comandante recien salido no hay ninguno: el mazo
 * salia de los staples de su color, sin tema, y el comandante se quedaba de
 * adorno.
 *
 * <p>Tres pistas, todas de la carta y ninguna inventada:
 * <ul>
 * <li>sus {@code DeckHints} / {@code DeckNeeds} — lo que el propio script dice
 *     que quiere al lado (lo usa el generador de limitado de Forge);</li>
 * <li>los <b>tipos que nombra como suyos</b> en el oracle: "planeswalker spells
 *     you cast", "Elves you control", "instant or sorcery card"... — no basta
 *     con nombrarlos: "destroy target artifact" no es un mazo de artefactos;</li>
 * <li>"prepared" / "prepare": las cartas con hechizo de preparar
 *     ({@link CardSplitType#Prepare}).</li>
 * <li><b>las mecanicas de su texto</b> ({@link #MECHANICS}, 16-11-2026, Ana:
 *     <i>"mete lo de las mecanicas en CommanderTheme cuando forge no reconoce
 *     el comandante"</i>): landfall, mill, cementerio, la cima de la
 *     biblioteca, fichas, contadores +1/+1, ganar vidas, sacrificar, hechizos,
 *     tesoros, el monarca y robar. Muad'Dib, Prophet Foretold no daba ninguna
 *     de las otras pistas (Human Noble Warrior son clases genericas) y salia
 *     con cartas de sus colores sin mas.</li>
 * </ul>
 * El peso de cada carta es lo que se juega en Commander
 * ({@link AscentSynergy#popularity()}), y 1 si no sale ahi: el mismo orden al
 * azar con peso que el resto del pozo. Vacio si la carta no da ninguna pista.
 */
public final class CommanderTheme {

    private CommanderTheme() {
    }

    /** Tipos de carta que un comandante puede pedir por su nombre. */
    private static final String[] CARD_TYPES = {
            "Planeswalker", "Artifact", "Enchantment", "Equipment", "Aura", "Vehicle",
            "Saga", "Instant", "Sorcery", "Battle", "Legendary"};

    /**
     * Una mecanica: si el texto del comandante la pide ({@code wants}), van al
     * tema las cartas cuyo texto la tiene ({@code gives}). Las dos en
     * minusculas y sobre el oracle entero. No son sinonimos sueltos: "mill"
     * pide cartas que muelen o que juegan con lo molido, no cualquier carta
     * que nombre el cementerio de un rival.
     */
    private record Mechanic(String name, Pattern wants, Pattern gives) {
        Mechanic(final String name, final String wants, final String gives) {
            this(name, Pattern.compile(wants), Pattern.compile(gives));
        }
    }

    private static final List<Mechanic> MECHANICS = List.of(
            new Mechanic("landfall",
                    "landfall|whenever a land (?:you control )?enters|play an additional land",
                    "landfall|whenever a land (?:you control )?enters|play an additional land"
                            + "|search your library for [^.]*\\blands?\\b[^.]*onto the battlefield"
                            + "|land cards? from your hand onto the battlefield|lands? from your graveyard"),
            new Mechanic("mill",
                    "\\byou (?:may )?mill\\b|mill (?:a|one|two|three|x) cards?\\b(?! target)",
                    "\\bmills?\\b|\\bsurveil\\b|\\bdredge\\b|put the top [^.]* into your graveyard"),
            new Mechanic("graveyard",
                    "delirium|threshold|card types among cards in your graveyard|from your graveyard"
                            + "|cards? in your graveyard|\\bflashback\\b|\\bescape\\b|\\bdescend",
                    "delirium|threshold|from your graveyard|cards? in your graveyard|\\bflashback\\b"
                            + "|\\bescape\\b|\\bunearth\\b|\\bdredge\\b|\\bdescend|\\bsurveil\\b"),
            new Mechanic("top",
                    "top card of your library",
                    "top card of your library|\\bscry\\b|\\bsurveil\\b|look at the top"),
            new Mechanic("tokens",
                    "create[^.]*\\btokens?\\b|tokens you control|\\bpopulate\\b",
                    "create[^.]*\\btokens?\\b|tokens you control|\\bpopulate\\b"),
            new Mechanic("counters",
                    "\\+1/\\+1 counters?|\\bproliferate\\b",
                    "\\+1/\\+1 counters?|\\bproliferate\\b"),
            new Mechanic("lifegain",
                    "whenever you gain life|you gain (?:\\d+|x|that much) life|\\blifelink\\b",
                    "whenever you gain life|gain (?:\\d+|x|that much) life|\\blifelink\\b"),
            new Mechanic("sacrifice",
                    "sacrifice (?:another|a creature|an artifact|a permanent)|sacrifices a"
                            + "|whenever (?:another |a )?(?:nontoken )?creatures?[^.]* dies",
                    "sacrifice (?:another|a creature|an artifact|a permanent)"
                            + "|whenever (?:another |a )?(?:nontoken )?creatures?[^.]* dies"),
            new Mechanic("spells",
                    "\\bprowess\\b|\\bmagecraft\\b|noncreature spell",
                    "\\bprowess\\b|\\bmagecraft\\b|noncreature spell"),
            new Mechanic("treasure",
                    "\\btreasures?\\b",
                    "\\btreasures?\\b"),
            new Mechanic("monarch",
                    "\\bmonarch\\b",
                    "\\bmonarch\\b"),
            new Mechanic("draw",
                    "second card each turn|whenever (?:you|a player|an opponent) draws|each draw two",
                    "second card each turn|whenever (?:you|a player|an opponent) draws|each player draws"
                            + "|draw two cards"));

    /** Las mecanicas que pide este texto (en minusculas). */
    private static List<Mechanic> mechanicsOf(final String lower) {
        final List<Mechanic> out = new ArrayList<>();
        for (final Mechanic m : MECHANICS) {
            if (m.wants().matcher(lower).find()) {
                out.add(m);
            }
        }
        return out;
    }

    /** Si un texto (en minusculas) tiene esa mecanica. Lo usa {@link AscentDeckTheme} para sus estilos:
     * si cambia un patron, sus {@code HINTS} tienen que seguir cubriendolo. */
    static boolean gives(final String mechanic, final String lower) {
        for (final Mechanic m : MECHANICS) {
            if (m.name().equals(mechanic)) {
                return m.gives().matcher(lower).find();
            }
        }
        return false;
    }

    private static final Map<String, List<Map.Entry<PaperCard, Integer>>> CACHE = new HashMap<>();

    /** Las cartas del tema de este comandante, con su peso. Vacio si no hay pistas. */
    public static synchronized List<Map.Entry<PaperCard, Integer>> poolOf(final PaperCard commander) {
        if (commander == null) {
            return List.of();
        }
        // CON SU PROPIO AZAR (seedcheck, 04-11-2026: la misma semilla de Ascenso
        // con Krenko daba otro mazo la segunda vez). Leer el tema gasta tiradas
        // del azar compartido (MyRandom: la base de cartas elige impresiones),
        // y solo la PRIMERA vez, que es la que lo calcula: con una semilla
        // puesta, la run de despues ya no era la misma. El tema no depende del
        // azar; la run, si. Asi la primera y las demas gastan lo mismo: nada.
        final List<Map.Entry<PaperCard, Integer>> known = CACHE.get(commander.getName());
        if (known != null) {
            return known;
        }
        final List<Map.Entry<PaperCard, Integer>> out = ownRandom(commander, () -> compute(commander));
        CACHE.put(commander.getName(), out);
        return out;
    }

    /**
     * Lo que solo se calcula la primera vez, con un azar suyo (ver
     * {@link #poolOf}): el compartido se deja como estaba.
     */
    private static <T> T ownRandom(final PaperCard commander, final java.util.function.Supplier<T> work) {
        final java.util.Random before = forge.util.MyRandom.getRandom();
        forge.util.MyRandom.setRandom(new java.util.Random(commander.getName().hashCode()));
        try {
            return work.get();
        } finally {
            forge.util.MyRandom.setRandom(before);
        }
    }

    /** Lo que se ha leido de la carta, para el registro y el comprobador. */
    public static List<String> clues(final PaperCard commander) {
        final List<String> out = new ArrayList<>();
        if (commander != null) {
            build(commander, out);
        }
        return out;
    }

    private static final Map<String, Predicate<CardRules>> FILTERS = new HashMap<>();

    /**
     * Si esta carta es del tema de este comandante. Lo usa {@link AscentTheme}
     * para que Ascenso cuente tambien lo que no es tribu (las de preparar).
     */
    public static synchronized boolean matches(final PaperCard commander, final PaperCard card) {
        if (commander == null || card == null) {
            return false;
        }
        final Predicate<CardRules> p = FILTERS.computeIfAbsent(commander.getName(),
                n -> {
                    final Predicate<CardRules> b = ownRandom(commander,
                            () -> build(commander, new ArrayList<>()));
                    return b == null ? r -> false : b;
                });
        return p.test(card.getRules());
    }

    /** Si la carta da alguna pista. */
    public static boolean hasTheme(final PaperCard commander) {
        return commander != null && !clues(commander).isEmpty();
    }

    /**
     * Si pide algo que no es una tribu (sus pistas, preparar o un tipo de
     * carta). Entonces sus propios tipos de criatura no son el tema: Codie es
     * un Construct y va de hechizos preparados.
     */
    public static boolean hasMechanic(final PaperCard commander) {
        if (commander == null) {
            return false;
        }
        final CardRules rules = commander.getRules();
        final String lower = rules.getOracleText() == null ? ""
                : rules.getOracleText().toLowerCase(Locale.ROOT);
        final DeckHints hints = rules.getAiHints().getDeckHints();
        final DeckHints needs = rules.getAiHints().getDeckNeeds();
        if (hints != null && hints.isValid() || needs != null && needs.isValid() || prepares(lower)
                || !mechanicsOf(lower).isEmpty()) {
            return true;
        }
        for (final String type : CARD_TYPES) {
            if (asOwn(lower, type.toLowerCase(Locale.ROOT), plural(type).toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static boolean prepares(final String lower) {
        return lower.contains("prepared") || Pattern.compile("\\bprepare\\b").matcher(lower).find();
    }

    private static List<Map.Entry<PaperCard, Integer>> compute(final PaperCard commander) {
        final List<String> clues = new ArrayList<>();
        final Predicate<CardRules> wanted = build(commander, clues);
        if (wanted == null) {
            return List.of();
        }
        final Map<String, Integer> weight = new HashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : AscentSynergy.popularity()) {
            weight.merge(e.getKey().getName(), e.getValue(), Math::max);
        }
        final List<Map.Entry<PaperCard, Integer>> out = new ArrayList<>();
        for (final PaperCard c : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            if (c.getName().equals(commander.getName()) || !wanted.test(c.getRules())) {
                continue;
            }
            out.add(new AbstractMap.SimpleImmutableEntry<>(c, weight.getOrDefault(c.getName(), 1)));
        }
        System.out.println("[tema] " + commander.getName() + ": " + clues + " -> " + out.size() + " cartas");
        return out;
    }

    /** El filtro de las cartas que pegan, o null si la carta no da pistas. */
    private static Predicate<CardRules> build(final PaperCard commander, final List<String> clues) {
        final CardRules rules = commander.getRules();
        final List<Predicate<CardRules>> any = new ArrayList<>();
        final String oracle = rules.getOracleText() == null ? "" : rules.getOracleText();
        final String lower = oracle.toLowerCase(Locale.ROOT);

        final DeckHints hints = rules.getAiHints().getDeckHints();
        final DeckHints needs = rules.getAiHints().getDeckNeeds();
        for (final DeckHints h : new DeckHints[] {hints, needs}) {
            if (h != null && h.isValid()) {
                clues.add("hints");
                // Se filtra UNA vez sobre todas: DeckHints trabaja con listas.
                final Set<String> names = new java.util.HashSet<>();
                for (final PaperCard p : h.filter(FModel.getMagicDb().getCommonCards().getUniqueCards())) {
                    names.add(p.getName());
                }
                any.add(r -> names.contains(r.getName()));
            }
        }

        if (prepares(lower)) {
            clues.add("prepare");
            any.add(r -> r.getSplitType() == CardSplitType.Prepare);
        }

        for (final String type : CARD_TYPES) {
            if (asOwn(lower, type.toLowerCase(Locale.ROOT), plural(type).toLowerCase(Locale.ROOT))) {
                clues.add(type);
                if ("Instant".equals(type) || "Sorcery".equals(type)) {
                    any.add(r -> r.getType().isInstant() || r.getType().isSorcery());
                } else {
                    any.add(r -> r.getType().hasStringType(type));
                }
            }
        }

        // Las mecanicas, solo si la carta no ha dado ya una pista mas fuerte
        // (sus DeckHints, preparar o un tipo que pide como suyo): son la red
        // de los que no dan ninguna. Tam pide planeswalkers y nombra los
        // +1/+1 de pasada; con las dos, las de contadores le quitaban el
        // sitio a los planeswalkers (ascentcheck, 16-11-2026).
        for (final Mechanic m : any.isEmpty() ? mechanicsOf(lower) : List.<Mechanic>of()) {
            clues.add(m.name());
            any.add(r -> r.getOracleText() != null
                    && m.gives().matcher(r.getOracleText().toLowerCase(Locale.ROOT)).find());
        }

        // Las tribus, con la regla de Ascenso: las que nombra y las suyas que
        // no son una clase generica (estas, solo si no pide otra cosa). Una
        // cambiaformas no cuenta como de todas.
        final Set<String> tribes = new LinkedHashSet<>(AscentTheme.themeOf(commander, null, !hasMechanic(commander)));
        for (final String t : tribes) {
            clues.add(t);
            any.add(r -> !r.getType().hasAllCreatureTypes() && r.getType().hasCreatureType(t));
        }

        if (any.isEmpty()) {
            return null;
        }
        return r -> {
            for (final Predicate<CardRules> p : any) {
                if (p.test(r)) {
                    return true;
                }
            }
            return false;
        };
    }

    /** El plural de Forge, y si no lo sabe (Planeswalker, Artifact...), con una s. */
    private static String plural(final String type) {
        final String p = CardType.getPluralType(type);
        return p.equals(type) ? type + "s" : p;
    }

    /**
     * Si el texto pide ese tipo <b>como suyo</b>: "X spell(s)", "X(s) you
     * control", "X card(s)", "X permanent(s)", "another X", "each X". Con la
     * palabra entera, para que "Elf" no salga de "Elfhame".
     */
    private static boolean asOwn(final String text, final String singular, final String plural) {
        final String w = "(?:" + Pattern.quote(singular) + "|" + Pattern.quote(plural) + ")";
        return Pattern.compile("(?:\\b" + w + "\\b(?: or [a-z]+)? (?:spells?|cards?|permanents?|you control|you cast)"
                + "|\\b(?:another|each|other) " + w + "\\b"
                + "|\\b" + w + " types\\b)").matcher(text).find();
    }
}
