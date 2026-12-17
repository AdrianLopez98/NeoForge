package forge.neo.ascent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import forge.card.CardRarity;
import forge.card.CardRules;
import forge.card.CardType;
import forge.card.ICardFace;
import forge.card.MagicColor;
import forge.deck.Deck;
import forge.deck.DeckFormat;
import forge.game.keyword.Keyword;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.NeoText;
import forge.neo.deck.GeneratedDecks;
import forge.util.CardTranslation;

/**
 * <b>El mazo de salida de Estandar, de un tema elegido</b> (Discord,
 * 16-12-2026: <i>"make it possible to start the run with a certain themed (like
 * dragon, sliver, vampire, mutate, evolve etc) starter deck of player's
 * choice"</i>). Lo que en Commander hace el comandante, aqui lo hace el tema.
 *
 * <h2>La lista de temas sale de las cartas</h2>
 *
 * <p>No hay una lista nuestra de tribus ni de mecanicas: se recorre la base de
 * cartas una vez y se apunta de que va cada una. Asi las expansiones nuevas
 * traen sus temas solas. Tres clases ({@link Kind}):
 * <ul>
 *   <li><b>tipos de criatura</b>: las criaturas de ese tipo y lo que lo nombra
 *       en su texto (los cambiaformas no: serian de todas las tribus);</li>
 *   <li><b>mecanicas</b>: las palabras clave del motor, las de accion
 *       (proliferate, explore...) y las de habilidad ("Landfall —");</li>
 *   <li><b>estilos</b> (fichas, contadores, cementerio...): los mismos patrones
 *       de texto que lee {@link CommanderTheme}.</li>
 * </ul>
 * Solo se ofrece el que da para un mazo: {@link #MIN_CARDS} cartas distintas,
 * comunes o infrecuentes, en dos colores como mucho y en las expansiones de la
 * run ({@link #options}).
 *
 * <h2>Flojo al empezar, y el tema crece en la run</h2>
 *
 * <p>El mazo sigue siendo el de principiante: 30 cartas, ni una rara, y parte
 * del generador de siempre. Solo cambia de que van {@link #THEMED} de sus 18
 * hechizos. Lo fuerte llega en los premios: las cartas del tema son la
 * "sinergia" de {@link AscentRewards} en Estandar — de un tercio de lo que se
 * ofrece al empezar a dos tercios arriba, con la rareza de cada altura, y
 * siempre una carta libre.
 *
 * <h2>El indice: una vez, y fuera de la pantalla</h2>
 *
 * <p>Leer las 33.000 cartas cuesta alrededor de un segundo, y en un telefono
 * varios: {@link #warmUp} lo hace en un hilo aparte y la pantalla espera a
 * {@link #ready}. Por eso NO llama a {@code Keyword.getKeywordSet} (guarda lo
 * leido en un mapa que no es de varios hilos) ni gasta azar compartido (la
 * misma semilla daria otro mazo la primera vez, como le paso a
 * {@code CommanderTheme}): lo vigila {@code ascentcheck}.
 *
 * <p>Sin JavaFX: Android lo usa por el jar.
 */
public final class AscentDeckTheme {

    private AscentDeckTheme() {
    }

    /** Que clase de tema es; el orden es el de la pantalla. */
    public enum Kind { STYLE, TRIBE, MECHANIC }

    /** Cuantos de los 18 hechizos del mazo de salida son del tema. */
    public static final int THEMED = 12;

    /** Las cartas distintas que hacen falta para ofrecer un tema: con dos copias de cada, {@link #THEMED}. */
    static final int MIN_CARDS = 6;

    /** Cuantas copias de una carta del tema pueden entrar en el mazo de salida. */
    private static final int MAX_COPIES = 2;

    /** Lo mas caro que entra: un mazo de salida no vive de bombas. */
    private static final int MAX_CMC = 5;

    /** Cuantas del tema caben de cada coste (0-1, 2, 3, 4, 5): que el mazo se pueda jugar. */
    private static final int[] CURVE = {3, 5, 4, 3, 2};

    /** Y cuantas del tema pueden no ser criaturas, en una tribu y en lo demas. */
    private static final int TRIBE_SPELLS = 3;
    private static final int OTHER_SPELLS = 6;

    private static final String KEYWORD = "kw:";
    private static final String STYLE = "style:";

    /** Los estilos. Los que no son de {@link CommanderTheme} llevan aqui su patron. */
    private static final String[] STYLES = {"artifacts", "enchantments", "equipment", "tokens", "counters",
        "graveyard", "lifegain", "sacrifice", "spells", "landfall", "mill", "treasure"};

    private static final Pattern ARTIFACTS = Pattern.compile("artifacts? you control|artifact spell"
            + "|another artifact|\\bmetalcraft\\b|\\bimprovise\\b|affinity for artifacts");
    private static final Pattern ENCHANTMENTS = Pattern.compile("enchantments? you control|\\bconstellation\\b"
            + "|enchantment spell|another enchantment");
    private static final Pattern EQUIPMENT = Pattern.compile("\\bequipment\\b|\\bequipped\\b");
    private static final Pattern SPELLS = Pattern.compile("\\bprowess\\b|\\bmagecraft\\b|noncreature spell"
            + "|instant (?:or|and) sorcery|instant and/or sorcery");

    /** Palabras de ACCION, que el motor no tiene como palabra clave. En minuscula, como salen en el texto. */
    private static final String[] ACTIONS = {"proliferate", "scry", "surveil", "explore", "connive",
        "investigate", "discover", "adapt", "amass", "manifest", "goad", "venture", "populate",
        "bolster", "incubate", "fight", "regenerate"};

    /** Palabras clave que no dicen de que va un mazo: son como se lee la carta (auras, equipos) o no son de jugar. */
    private static final Set<String> NOT_THEMES = Set.of("Enchant", "Equip", "Protection", "Partner",
            "Devoid", "Chapter", "Start your engines", "TypeCycling", "Choose a Background", "Nightbound");

    /** "Landfall —", "Raid —" al empezar un renglon. */
    private static final Pattern ABILITY_WORD = Pattern.compile("(?m)^([A-Z][a-z]+(?: [a-z]+)?) —");

    private static final Pattern WORD = Pattern.compile("[A-Za-z][A-Za-z'-]*");

    /** Lo que se sabe de un tema. */
    static final class Entry {
        final String id;
        final Kind kind;
        final String name;
        /** Todas sus cartas, por nombre (premios). */
        final Set<String> names = new HashSet<>();
        /** Y las que valdrian para un mazo de salida, sin mirar expansiones, rareza ni color. */
        final List<PaperCard> playable = new ArrayList<>();

        Entry(final String id, final Kind kind, final String name) {
            this.id = id;
            this.kind = kind;
            this.name = name;
        }
    }

    /** Un tema que se puede elegir. */
    public static final class Option {
        public final String id;
        public final Kind kind;
        /** Como se ensenya, en el idioma del jugador. */
        public final String label;
        /** Cuantas cartas comunes e infrecuentes hay para el mazo de salida, en sus mejores colores. */
        public final int cards;

        Option(final String id, final Kind kind, final String label, final int cards) {
            this.id = id;
            this.kind = kind;
            this.label = label;
            this.cards = cards;
        }

        /** Si lo que se busca casa con el tema, en el idioma del jugador o en ingles, con tildes o sin ellas. */
        public boolean matches(final String search) {
            final String q = search == null ? "" : CommanderSearch.fold(search.trim());
            return q.isEmpty() || CommanderSearch.fold(label).contains(q)
                    || CommanderSearch.fold(id).contains(q);
        }
    }

    private static volatile Map<String, Entry> index;
    private static boolean warming;

    /** Si la lista de temas ya esta calculada: si no, pedirla se espera a que lo este. */
    public static boolean ready() {
        return index != null;
    }

    /** Calcula la lista en un hilo aparte, si no esta ni de camino. No espera. */
    public static synchronized void warmUp() {
        if (index != null || warming) {
            return;
        }
        warming = true;
        final Thread t = new Thread(AscentDeckTheme::index, "ascent-themes");
        t.setDaemon(true);
        t.start();
    }

    // ------------------------------------------------------------------
    //  El indice: de que va cada carta
    // ------------------------------------------------------------------

    private static Map<String, Entry> index() {
        if (index == null) {
            synchronized (LOCK) {
                if (index == null) {
                    index = build();
                }
            }
        }
        return index;
    }

    private static final Object LOCK = new Object();

    static Map<String, Entry> build() {
        final Map<String, Entry> out = new LinkedHashMap<>();
        // "Elf", "Elfs" y "Elves" son el mismo tipo.
        final Map<String, String> typeWords = new HashMap<>();
        for (final String t : CardType.getAllCreatureTypes()) {
            typeWords.put(t, t);
            typeWords.put(t + "s", t);
            typeWords.put(CardType.getPluralType(t), t);
        }
        final Map<String, String> keywordWords = new HashMap<>();
        final Map<String, String> phrases = new LinkedHashMap<>();
        for (final Keyword k : Keyword.getAllKeywords()) {
            final String name = k.toString();
            if (name == null || name.isEmpty() || NOT_THEMES.contains(name)) {
                continue;
            }
            final String lower = name.toLowerCase(Locale.ROOT);
            if (lower.indexOf(' ') < 0) {
                keywordWords.put(lower, name);
            } else {
                phrases.put(lower, name);
            }
        }
        for (final String a : ACTIONS) {
            final String name = Character.toUpperCase(a.charAt(0)) + a.substring(1);
            keywordWords.put(a, name);
            keywordWords.put(a + "s", name);
        }

        final List<PaperCard> cards = new ArrayList<>(FModel.getMagicDb().getCommonCards().getUniqueCards());
        cards.sort(Comparator.comparing(PaperCard::getName));
        final Set<String> ids = new HashSet<>();
        for (final PaperCard c : cards) {
            final CardRules rules = c.getRules();
            if (rules == null || AscentRewards.rebalanced(c) || GeneratedDecks.notForDecks(c)
                    || rules.getType().isBasicLand()) {
                continue;
            }
            ids.clear();
            final CardType type = rules.getType();
            final String text = rules.getOracleText() == null ? "" : rules.getOracleText().replace("\\n", "\n");
            final String lower = text.toLowerCase(Locale.ROOT);
            if (!type.hasAllCreatureTypes()) {
                for (final String t : type.getCreatureTypes()) {
                    ids.add(t);
                }
            }
            addKeywords(rules.getMainPart(), keywordWords, phrases, ids);
            addKeywords(rules.getOtherPart(), keywordWords, phrases, ids);
            final Matcher words = WORD.matcher(text);
            while (words.find()) {
                final String w = words.group();
                // Los tipos, con mayuscula; las mecanicas, en minuscula: asi
                // "Storm Crow deals..." no cuenta como la mecanica Storm.
                final String hit = Character.isUpperCase(w.charAt(0)) ? typeWords.get(w) : null;
                if (hit != null) {
                    ids.add(hit);
                }
                final String kw = keywordWords.get(w);
                if (kw != null) {
                    ids.add(KEYWORD + kw);
                }
            }
            for (final Map.Entry<String, String> p : phrases.entrySet()) {
                if (lower.contains(p.getKey())) {
                    ids.add(KEYWORD + p.getValue());
                }
            }
            final Matcher ability = ABILITY_WORD.matcher(text);
            while (ability.find()) {
                final String word = ability.group(1);
                if (!word.startsWith("Choose") && !word.startsWith("Equip")) {
                    ids.add(KEYWORD + word);
                }
            }
            for (final String s : STYLES) {
                if (isStyle(s, rules, lower)) {
                    ids.add(STYLE + s);
                }
            }
            final boolean playable = !type.isLand() && AscentRewards.castable(c)
                    && rules.getManaCost().getCMC() <= MAX_CMC && !rules.getAiHints().getRemAIDecks()
                    && DeckFormat.Commander.isLegalCard(c);
            for (final String id : ids) {
                final Entry e = out.computeIfAbsent(id, AscentDeckTheme::entry);
                e.names.add(c.getName());
                if (playable) {
                    e.playable.add(c);
                }
            }
        }
        out.values().removeIf(e -> e.playable.size() < MIN_CARDS);
        return out;
    }

    /** Las palabras clave del guion de la carta ("Mutate:3 W", "First Strike", "Ward 2"). */
    private static void addKeywords(final ICardFace face, final Map<String, String> words,
                                    final Map<String, String> phrases, final Set<String> ids) {
        if (face == null || face.getKeywords() == null) {
            return;
        }
        for (final String k : face.getKeywords()) {
            final int colon = k.indexOf(':');
            final String name = (colon < 0 ? k : k.substring(0, colon)).toLowerCase(Locale.ROOT);
            String hit = words.getOrDefault(name, phrases.get(name));
            if (hit == null && name.indexOf(' ') > 0) {
                hit = words.get(name.substring(0, name.indexOf(' ')));
            }
            if (hit != null) {
                ids.add(KEYWORD + hit);
            }
        }
    }

    private static Entry entry(final String id) {
        return id.startsWith(STYLE) ? new Entry(id, Kind.STYLE, id.substring(STYLE.length()))
                : id.startsWith(KEYWORD) ? new Entry(id, Kind.MECHANIC, id.substring(KEYWORD.length()))
                : new Entry(id, Kind.TRIBE, id);
    }

    private static boolean isStyle(final String style, final CardRules rules, final String lower) {
        final CardType type = rules.getType();
        switch (style) {
            case "artifacts":
                return type.isArtifact() || ARTIFACTS.matcher(lower).find();
            case "enchantments":
                return type.isEnchantment() || ENCHANTMENTS.matcher(lower).find();
            case "equipment":
                return type.hasSubtype("Equipment") || EQUIPMENT.matcher(lower).find();
            case "spells":
                return SPELLS.matcher(lower).find();
            default:
                // Los patrones de CommanderTheme son caros y esto son 33.000
                // cartas: primero, si lleva alguna de sus palabras.
                for (final String word : HINTS.get(style)) {
                    if (lower.contains(word)) {
                        return CommanderTheme.gives(style, lower);
                    }
                }
                return false;
        }
    }

    /** Sin ninguna de estas palabras, el patron de ese estilo no puede casar. */
    static final Map<String, List<String>> HINTS = Map.of(
            "tokens", List.of("token", "populate"),
            "counters", List.of("+1/+1 counter", "proliferate"),
            "graveyard", List.of("graveyard", "delirium", "threshold", "flashback", "escape", "unearth",
                    "dredge", "descend", "surveil"),
            "lifegain", List.of("life", "lifelink"),
            "sacrifice", List.of("sacrifice", " dies"),
            "landfall", List.of("land"),
            "mill", List.of("mill", "surveil", "dredge", "put the top "),
            "treasure", List.of("treasure"));

    // ------------------------------------------------------------------
    //  Que se puede elegir
    // ------------------------------------------------------------------

    /** Si una carta del tema vale para el mazo de salida: comun o infrecuente, de la run y de esos colores. */
    private static PaperCard starter(final PaperCard raw, final AscentPool pool, final int colours) {
        if ((raw.getRules().getColorIdentity().getColor() & ~colours) != 0 || !pool.allows(raw)) {
            return null;
        }
        final PaperCard c = pool.printing(raw);
        final CardRarity rarity = pool.rarity(raw);
        return c != null && (rarity == CardRarity.Common || rarity == CardRarity.Uncommon) ? c : null;
    }

    /** Los colores que se pueden jugar: los pedidos, o las diez parejas. */
    private static List<Byte> colourSets(final byte colours) {
        final List<Byte> out = new ArrayList<>();
        if (colours != AscentSeedDeck.NO_COLOURS) {
            out.add(colours);
            return out;
        }
        for (int i = 0; i < MagicColor.WUBRG.length; i++) {
            for (int j = i + 1; j < MagicColor.WUBRG.length; j++) {
                out.add((byte) (MagicColor.WUBRG[i] | MagicColor.WUBRG[j]));
            }
        }
        return out;
    }

    /** Cuantas cartas de salida da ese tema en cada juego de colores. */
    private static int[] counts(final Entry e, final AscentPool pool, final List<Byte> sets) {
        final int[] out = new int[sets.size()];
        for (final PaperCard raw : e.playable) {
            final PaperCard c = starter(raw, pool, MagicColor.ALL_COLORS);
            if (c == null) {
                continue;
            }
            final int id = c.getRules().getColorIdentity().getColor();
            for (int i = 0; i < out.length; i++) {
                if ((id & ~sets.get(i)) == 0) {
                    out[i]++;
                }
            }
        }
        return out;
    }

    /**
     * Los temas que dan para un mazo con esas expansiones y esos colores
     * ({@link AscentSeedDeck#NO_COLOURS} = los que mejor le vayan), por clase y
     * por nombre. La primera vez recorre la base de cartas entera.
     */
    public static List<Option> options(final AscentPool pool, final byte colours) {
        final AscentPool p = pool == null ? AscentPool.ALL : pool;
        final List<Byte> sets = colourSets(colours);
        final List<Option> out = new ArrayList<>();
        for (final Entry e : index().values()) {
            int best = 0;
            for (final int n : counts(e, p, sets)) {
                best = Math.max(best, n);
            }
            if (best >= MIN_CARDS) {
                out.add(new Option(e.id, e.kind, label(e.id), best));
            }
        }
        // "Perro" es Dog y tambien Jackal: si dos se llaman igual, el ingles detras.
        final Set<String> once = new HashSet<>();
        final Set<String> twice = new TreeSet<>();
        for (final Option o : out) {
            if (!once.add(o.label)) {
                twice.add(o.label);
            }
        }
        out.replaceAll(o -> o.kind == Kind.TRIBE && twice.contains(o.label) && !o.label.equals(o.id)
                ? new Option(o.id, o.kind, o.label + " (" + o.id + ")", o.cards) : o);
        final java.text.Collator abc = java.text.Collator.getInstance();
        out.sort(Comparator.comparing((Option o) -> o.kind).thenComparing(o -> o.label, abc));
        return out;
    }

    /** Si ese tema da para un mazo con esas expansiones y esos colores. */
    public static boolean fits(final String id, final AscentPool pool, final byte colours) {
        final Entry e = id == null ? null : index().get(id);
        if (e == null) {
            return false;
        }
        for (final int n : counts(e, pool == null ? AscentPool.ALL : pool, colourSets(colours))) {
            if (n >= MIN_CARDS) {
                return true;
            }
        }
        return false;
    }

    /** Uno cualquiera de los que valen ("Sorpresa"), o null si no hay ninguno. */
    public static String random(final AscentPool pool, final byte colours, final Random rnd) {
        final List<Option> all = options(pool, colours);
        return all.isEmpty() ? null : all.get(rnd.nextInt(all.size())).id;
    }

    /** El tema con esa huella (la del codigo de run), o null. */
    public static String byHash(final String hash) {
        for (final String id : index().keySet()) {
            if (hash(id).equals(hash)) {
                return id;
            }
        }
        return null;
    }

    /** El tema de una receta, venga elegido o en la huella de un codigo; null si no lleva o no existe. */
    public static String of(final AscentSeed.Recipe r) {
        return r == null || !r.hasTheme() ? null : r.theme != null ? r.theme : byHash(r.themeHash);
    }

    /** La huella de un tema para el codigo: los nombres llevan espacios y guiones. */
    static String hash(final String id) {
        return AscentSeed.commanderHash("theme " + id);
    }

    /** El nombre del tema en el idioma del jugador. Las mecanicas van en ingles, como en el texto de las cartas. */
    public static String label(final String id) {
        if (id == null) {
            return "";
        }
        if (id.startsWith(STYLE)) {
            return NeoText.get("ascent.theme." + id.substring(STYLE.length()));
        }
        if (id.startsWith(KEYWORD)) {
            return id.substring(KEYWORD.length());
        }
        return tribeLabel(id);
    }

    /**
     * "Dragon" en el idioma del jugador. No hay una tabla de tipos traducidos,
     * pero si renglones de tipo enteros: se busca una criatura que solo sea de
     * ese tipo ("Creature — Dragon") y se lee lo de detras de la raya.
     */
    private static String tribeLabel(final String tribe) {
        final Entry e = index().get(tribe);
        if (e != null) {
            for (final PaperCard c : e.playable) {
                final String line = c.getRules().getType().toString();
                if (!line.endsWith("Creature - " + tribe)) {
                    continue;
                }
                final String translated = CardTranslation.getTranslatedType(c.getName(), line);
                if (translated == null || translated.equals(line)) {
                    continue;
                }
                final int dash = Math.max(translated.lastIndexOf('—'), Math.max(translated.lastIndexOf('–'),
                        Math.max(translated.lastIndexOf(" - ") + 1, translated.lastIndexOf('～'))));
                final String name = dash <= 0 ? "" : translated.substring(dash + 1).trim();
                if (!name.isEmpty()) {
                    return name;
                }
            }
        }
        return tribe;
    }

    /** Las cartas de ese tema, por nombre: las que se favorecen en los premios. Vacio si no existe. */
    public static Set<String> names(final String id) {
        final Entry e = id == null ? null : index().get(id);
        return e == null ? Set.of() : Collections.unmodifiableSet(e.names);
    }

    // ------------------------------------------------------------------
    //  El mazo
    // ------------------------------------------------------------------

    /**
     * Con que colores sale ese tema si el jugador no ha pedido ninguno: una de
     * las parejas en las que hay cartas de sobra. No siempre la mejor, o un
     * mazo de vampiros seria siempre el mismo.
     */
    static byte coloursFor(final String id, final AscentPool pool, final Random rnd) {
        final Entry e = index().get(id);
        final List<Byte> sets = colourSets(AscentSeedDeck.NO_COLOURS);
        if (e == null) {
            return sets.get(rnd.nextInt(sets.size()));
        }
        final int[] n = counts(e, pool, sets);
        int best = 0;
        for (final int v : n) {
            best = Math.max(best, v);
        }
        final List<Byte> good = new ArrayList<>();
        for (int i = 0; i < n.length; i++) {
            if (n[i] >= MIN_CARDS && n[i] * 3 >= best * 2) {
                good.add(sets.get(i));
            }
        }
        return good.isEmpty() ? sets.get(rnd.nextInt(sets.size())) : good.get(rnd.nextInt(good.size()));
    }

    /**
     * Mete el tema en un mazo de salida recien generado de esos colores:
     * {@link #THEMED} de sus hechizos pasan a ser del tema, y los demas se
     * quedan repartidos entre los dos colores. Mismo numero de cartas, mismas
     * tierras (las basicas, repartidas segun lo que haya quedado) y ni una rara.
     */
    static void apply(final Deck deck, final String id, final byte colours, final AscentPool pool,
                      final Random rnd) {
        final Entry e = index().get(id);
        if (e == null) {
            return;
        }
        final List<PaperCard> own = new ArrayList<>();
        for (final PaperCard raw : e.playable) {
            final PaperCard c = starter(raw, pool, colours);
            if (c != null) {
                own.add(c);
            }
        }
        Collections.shuffle(own, rnd);
        final List<PaperCard> themed = pick(own, e.kind == Kind.TRIBE ? TRIBE_SPELLS : OTHER_SPELLS,
                e.kind == Kind.TRIBE ? e.id : null);

        final List<PaperCard> rest = new ArrayList<>();
        for (final Map.Entry<PaperCard, Integer> entry : StablePrint.inOrder(deck.getMain())) {
            if (!entry.getKey().getRules().getType().isLand()) {
                for (int i = 0; i < entry.getValue(); i++) {
                    rest.add(entry.getKey());
                }
            }
        }
        final int spells = rest.size();
        for (final PaperCard c : rest) {
            deck.getMain().remove(c, 1);
        }
        final List<PaperCard> chosen = new ArrayList<>(themed.subList(0, Math.min(themed.size(), spells)));
        // Los que se quedan del generador: de los colores que el tema ha dejado
        // cortos, y las baratas primero. Una rara (el generador, o el paso a
        // las expansiones de la run, cuelan alguna) se queda fuera si se puede.
        rest.sort(Comparator.comparing((PaperCard c) -> isRare(c, pool))
                .thenComparingInt(c -> c.getRules().getManaCost().getCMC()));
        while (chosen.size() < spells && !rest.isEmpty()) {
            PaperCard best = null;
            int fewest = Integer.MAX_VALUE;
            for (final PaperCard c : rest) {
                final int has = leastOf(chosen, c.getRules().getColorIdentity().getColor() & colours)
                        + (isRare(c, pool) ? 100 : 0);
                if (has < fewest && copies(chosen, c) < 4) {
                    fewest = has;
                    best = c;
                }
            }
            if (best == null) {
                best = rest.get(0);
            }
            rest.remove(best);
            chosen.add(best);
        }
        for (final PaperCard c : chosen) {
            deck.getMain().add(c);
        }
        basics(deck, chosen, colours, pool);
    }

    /** Las del tema que entran: por curva, criaturas sobre todo, y repitiendo solo si faltan. */
    private static List<PaperCard> pick(final List<PaperCard> own, final int maxSpells, final String tribe) {
        // En una tribu, primero las que SON de la tribu; las que solo la
        // nombran, en el hueco de los hechizos.
        own.sort(Comparator.comparing(c -> tribe != null && !isOf(c, tribe)));
        final List<PaperCard> out = new ArrayList<>();
        final int[] curve = new int[CURVE.length];
        int spells = 0;
        for (int round = 0; round < MAX_COPIES * 2 && out.size() < THEMED; round++) {
            // Primero una de cada dentro de la curva, luego otra copia, y solo
            // si aun faltan, fuera de ella.
            final int copies = round % 2 + 1;
            final boolean loose = round >= 2;
            for (final PaperCard c : own) {
                if (out.size() >= THEMED) {
                    break;
                }
                final boolean spell = !c.getRules().getType().isCreature() || tribe != null && !isOf(c, tribe);
                final int at = Math.max(0, Math.min(CURVE.length - 1, c.getRules().getManaCost().getCMC() - 1));
                if (copies(out, c) >= copies || !loose && (curve[at] >= CURVE[at] || spell && spells >= maxSpells)) {
                    continue;
                }
                out.add(c);
                curve[at]++;
                spells += spell ? 1 : 0;
            }
        }
        return out;
    }

    static boolean isRare(final PaperCard c, final AscentPool pool) {
        final CardRarity r = pool.rarity(c);
        return r == CardRarity.Rare || r == CardRarity.MythicRare;
    }

    private static boolean isOf(final PaperCard c, final String tribe) {
        return c.getRules().getType().getCreatureTypes().contains(tribe);
    }

    private static int copies(final List<PaperCard> cards, final PaperCard card) {
        int n = 0;
        for (final PaperCard c : cards) {
            n += c.getName().equals(card.getName()) ? 1 : 0;
        }
        return n;
    }

    /** Cuantas cartas hay ya del color mas escaso de esos. Un incoloro, como si sobrara. */
    private static int leastOf(final List<PaperCard> cards, final int colours) {
        if (colours == 0) {
            return cards.size();
        }
        int least = Integer.MAX_VALUE;
        for (final byte m : MagicColor.WUBRG) {
            if ((colours & m) != 0) {
                least = Math.min(least, ofColour(cards, m));
            }
        }
        return least;
    }

    private static int ofColour(final List<PaperCard> cards, final byte colour) {
        int n = 0;
        for (final PaperCard c : cards) {
            n += (c.getRules().getColorIdentity().getColor() & colour) != 0 ? 1 : 0;
        }
        return n;
    }

    /** Las basicas, repartidas segun las cartas de cada color; ninguno con menos de un tercio. */
    private static void basics(final Deck deck, final List<PaperCard> spells, final byte colours,
                               final AscentPool pool) {
        int slots = 0;
        for (final PaperCard c : deck.getMain().toFlatList()) {
            if (c.getRules().getType().isBasicLand()) {
                slots++;
                deck.getMain().remove(c, 1);
            }
        }
        final List<Integer> used = new ArrayList<>();
        int total = 0;
        for (int i = 0; i < MagicColor.WUBRG.length; i++) {
            if ((colours & MagicColor.WUBRG[i]) != 0) {
                final int n = ofColour(spells, MagicColor.WUBRG[i]);
                if (n > 0) {
                    used.add(i);
                    total += n;
                }
            }
        }
        if (used.isEmpty()) {
            // Todo incoloro: las de los colores pedidos, para lo que venga en la run.
            for (int i = 0; i < MagicColor.WUBRG.length; i++) {
                if ((colours & MagicColor.WUBRG[i]) != 0) {
                    used.add(i);
                }
            }
        }
        int left = slots;
        for (int k = 0; k < used.size(); k++) {
            final int i = used.get(k);
            int n = left;
            if (k < used.size() - 1) {
                final int floor = slots / 3;
                final int share = total == 0 ? slots / used.size()
                        : Math.round((float) slots * ofColour(spells, MagicColor.WUBRG[i]) / total);
                n = Math.max(floor, Math.min(slots - floor, share));
            }
            final PaperCard basic = pool.printing(FModel.getMagicDb().getCommonCards()
                    .getCard(MagicColor.Constant.BASIC_LANDS.get(i)));
            deck.getMain().add(basic, n);
            left -= n;
        }
    }
}
