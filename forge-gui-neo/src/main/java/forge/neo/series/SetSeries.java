package forge.neo.series;

import java.io.File;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import forge.card.CardEdition;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckGroup;
import forge.deck.DeckSection;
import forge.deck.io.DeckGroupSerializer;
import forge.gamemodes.limited.CardRanker;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgeConstants;
import forge.model.FModel;
import forge.neo.NeoSettings;
import forge.neo.NeoText;
import forge.neo.deck.DeckEditor;
import forge.neo.draft.CommanderAutoBuild;
import forge.neo.draft.CommanderDraft;
import forge.neo.draft.CommanderPacks;
import forge.neo.draft.DraftDeckContext;
import forge.neo.draft.LimitedAutoBuild;
import forge.neo.draft.NeoSealed;
import forge.neo.match.NeoGame;
import forge.util.MyRandom;
import forge.util.storage.IStorage;
import forge.util.storage.StorageImmediatelySerialized;

/**
 * <b>LA SERIE: las expansiones de Magic, una a una y en el orden en que
 * salieron</b>, contra un solo rival de la IA. La idea es de Justin (Discord,
 * 27-12-2026), de su addon "Progression Series".
 *
 * <p>Cada ronda es una expansion: los dos abris los mismos sobres de ella, la
 * coleccion de cada uno <b>crece</b> y con todo lo que tienes montas un mazo y
 * jugais. Quien gana se lleva una carta a elegir de esa expansion; quien
 * pierde, unos sobres mas, y tras {@link #BAN_AFTER} derrotas seguidas le quita
 * una carta al otro. Asi ninguno se escapa del todo.
 *
 * <p>Casi todo ya estaba: es un sellado que no se tira al acabar. Los dos mazos
 * viven en un {@link DeckGroup} como los de sellado y draft (mazo y banda
 * disjuntos, la coleccion es la suma), con su editor
 * ({@link DraftDeckContext}: solo lo que has abierto, y sus artes) y su montador
 * ({@link LimitedAutoBuild}). Lo de mas va en {@code neo.properties}, como
 * {@code DraftSeason}: {@code series.<id>.*} y el indice en {@code series}.
 *
 * <p><b>En Commander</b> (Justin, 28-12-2026): los mazos son de 60 con las reglas
 * de nuestro draft de Commander ({@link CommanderDraft}) y no de 100, que con
 * sobres de una sola expansion no se juntan en las primeras rondas. Como en los
 * sobres casi no salen legendarias, cada ronda los dos se llevan una a elegir
 * ({@link Step#LEADER}); la primera, {@link #FIRST_LEADERS}, por si son de un
 * solo color, que hacen pareja.
 *
 * <p>Se guardan DATOS y no frases: el historial se escribe al pintarlo, en el
 * idioma que toque.
 *
 * <p>Java puro y sin API que Android no tenga en la 26.
 */
public final class SetSeries {

    /** Cuantas expansiones puede durar. 0 = hasta la ultima que haya salido. */
    public static final int[] LENGTHS = {5, 10, 20, 0};
    public static final int DEFAULT_LENGTH = 10;

    /** Sobres por ronda: 36 es la caja entera de verdad. */
    public static final int[] PACKS = {6, 12, 24, 36};
    public static final int DEFAULT_PACKS = 12;

    /** Los sobres de consuelo de quien pierde la ronda, sea quien sea. */
    public static final int PITY = 3;
    /** Derrotas seguidas para poder quitarle una carta al rival. */
    public static final int BAN_AFTER = 3;

    /** En Commander, los comandantes que se lleva cada uno en la primera ronda; en las demas, uno. */
    public static final int FIRST_LEADERS = 2;
    /** Entre cuantos se elige como poco: si la expansion no llega, con los de las de al lado. */
    private static final int LEADER_CHOICE = 6;

    /** Que parte de tus sobres abre el rival. */
    public enum Rival {
        EASY(0.6), NORMAL(1), HARD(1.6);

        private final double share;

        Rival(final double share) {
            this.share = share;
        }

        /** Cuantos abre cuando tu abres {@code yours}. */
        public int packs(final int yours) {
            return Math.max(3, (int) Math.round(yours * share));
        }
    }

    /** Que toca hacer ahora. */
    public enum Step {
        /** Abrir los sobres de la expansion de esta ronda. */
        OPEN,
        /** Solo en Commander: elegir el comandante de la ronda. */
        LEADER,
        /** Montar el mazo y jugar. */
        PLAY,
        /** Has ganado: elegir una carta de la expansion. */
        PRIZE,
        /** Demasiadas derrotas seguidas: quitarle una carta al rival (o pasar). */
        BAN,
        /** Pasar a la siguiente expansion. */
        NEXT,
        OVER
    }

    private static final String INDEX = "series";
    private static final String MADE = "series.made";

    private static IStorage<DeckGroup> storage;

    private final String id;

    private SetSeries(final String id) {
        this.id = id;
    }

    // ------------------------------------------------------------------
    //  Crearlas y encontrarlas
    // ------------------------------------------------------------------

    /** Beta y Unlimited son Alfa otra vez, carta por carta: empezar por ella serian tres rondas iguales. */
    private static final List<String> SAME_AS_ALPHA = List.of("LEB", "2ED");

    /** Las expansiones de una serie: basicas y expansiones con sobres que ya han salido, por fecha. */
    public static List<CardEdition> chronology() {
        final Date now = new Date();
        final List<CardEdition> out = new ArrayList<>();
        for (final CardEdition e : NeoSealed.editions()) {
            if ((e.getType() == CardEdition.Type.CORE || e.getType() == CardEdition.Type.EXPANSION)
                    && !SAME_AS_ALPHA.contains(e.getCode()) && e.getDate() != null && !e.getDate().after(now)) {
                out.add(e);
            }
        }
        out.sort(Comparator.comparing(CardEdition::getDate).thenComparing(CardEdition::getCode));
        return out;
    }

    /**
     * Una serie nueva. No abre nada: la primera ronda empieza en {@link Step#OPEN}.
     *
     * @param first la expansion de la primera ronda
     * @param rounds cuantas rondas, o 0 para llegar hasta la ultima
     * @param commander con mazos de Commander de 60 en vez de los de 40
     */
    public static SetSeries create(final CardEdition first, final int rounds, final int packs, final Rival rival,
                                   final boolean bestOfThree, final boolean commander) {
        final List<String> order = new ArrayList<>();
        boolean in = false;
        for (final CardEdition e : chronology()) {
            in |= e.getCode().equals(first.getCode());
            if (in && (rounds <= 0 || order.size() < rounds)) {
                order.add(e.getCode());
            }
        }
        if (order.isEmpty()) {
            return null;
        }
        String id = "s" + System.currentTimeMillis();
        while (NeoSettings.get("series." + id + ".order", null) != null) {
            id += "x";
        }
        final SetSeries s = new SetSeries(id);
        final int number = NeoSettings.getInt(MADE, 0) + 1;
        NeoSettings.setInt(MADE, number);
        s.put("number", number);
        // La lista entera, y no "desde esta": una expansion que Forge anyada en
        // medio no puede cambiar las rondas de una serie empezada.
        NeoSettings.set(s.key("order"), String.join(",", order));
        s.put("packs", Math.max(1, packs));
        NeoSettings.set(s.key("rival"), rival.name());
        s.put("games", bestOfThree ? 3 : 1);
        s.put("round", 0);
        if (commander) {
            s.put("commander", 1);
        }
        NeoSettings.set(s.key("step"), Step.OPEN.name());
        final List<String> all = split(NeoSettings.get(INDEX, null));
        all.add(id);
        NeoSettings.set(INDEX, String.join(",", all));

        // El mazo se llama como su grupo (lo exige DeckGroupSerializer) y el
        // editor ensenya ese nombre: por eso es "Serie 3" y no el id.
        String group = s.label();
        while (storage().contains(group)) {
            group += " +";
        }
        NeoSettings.set(s.key("group"), group);
        final DeckGroup g = new DeckGroup(s.groupName());
        final Deck mine = new Deck(s.groupName());
        final Deck theirs = new Deck("rival");
        if (commander) {
            // Las mismas marcas que un sellado de Commander: de ahi salen el editor y sus reglas.
            mine.getTags().add(CommanderDraft.TAG);
            mine.getTags().add(CommanderDraft.PARTNERS_TAG);
            theirs.getTags().add(CommanderDraft.PARTNERS_TAG);
        }
        g.setHumanDeck(mine);
        g.addAiDeck(theirs);
        storage().add(g);
        NeoSettings.save();
        return s;
    }

    /** Todas, la mas nueva primero. */
    public static List<SetSeries> all() {
        final List<SetSeries> out = new ArrayList<>();
        for (final String id : split(NeoSettings.get(INDEX, null))) {
            final SetSeries s = new SetSeries(id);
            if (s.exists()) {
                out.add(s);
            }
        }
        Collections.reverse(out);
        return out;
    }

    public static SetSeries byId(final String id) {
        final SetSeries s = id == null ? null : new SetSeries(id);
        return s != null && s.exists() ? s : null;
    }

    private boolean exists() {
        return NeoSettings.get(key("order"), null) != null && group() != null;
    }

    /** La borra entera: sus mazos y lo apuntado. */
    public void delete() {
        if (group() != null) {
            storage().delete(groupName());
        }
        final List<String> left = split(NeoSettings.get(INDEX, null));
        left.remove(id);
        NeoSettings.set(INDEX, left.isEmpty() ? null : String.join(",", left));
        for (final String k : new String[] {"group", "number", "order", "packs", "rival", "games", "round", "step", "results",
                "prizes", "streak", "bans", "commander", "leaders"}) {
            NeoSettings.set(key(k), null);
        }
        NeoSettings.save();
    }

    // ------------------------------------------------------------------
    //  Como va
    // ------------------------------------------------------------------

    public String id() {
        return id;
    }

    /** "Serie 3". */
    public String label() {
        return NeoText.get("series.name", number());
    }

    public int number() {
        return NeoSettings.getInt(key("number"), 1);
    }

    /** Las expansiones, una por ronda (codigos). */
    public List<String> order() {
        return split(NeoSettings.get(key("order"), null));
    }

    public int total() {
        return order().size();
    }

    /** La ronda en curso, desde 0. */
    public int round() {
        return Math.min(NeoSettings.getInt(key("round"), 0), Math.max(0, total() - 1));
    }

    /** La expansion de esta ronda. */
    public CardEdition edition() {
        return edition(round());
    }

    public CardEdition edition(final int round) {
        final List<String> order = order();
        return round < 0 || round >= order.size() ? null
                : FModel.getMagicDb().getEditions().get(order.get(round));
    }

    public Step step() {
        try {
            return Step.valueOf(NeoSettings.get(key("step"), Step.OPEN.name()));
        } catch (final IllegalArgumentException e) {
            return Step.OPEN;
        }
    }

    public int packs() {
        return NeoSettings.getInt(key("packs"), DEFAULT_PACKS);
    }

    public Rival rival() {
        try {
            return Rival.valueOf(NeoSettings.get(key("rival"), Rival.NORMAL.name()));
        } catch (final IllegalArgumentException e) {
            return Rival.NORMAL;
        }
    }

    /** Partidas por ronda: una, o al mejor de tres. */
    public int games() {
        return NeoSettings.getInt(key("games"), 3);
    }

    /** Si se juega con comandante. */
    public boolean isCommander() {
        return NeoSettings.getInt(key("commander"), 0) == 1;
    }

    /** Una letra por ronda jugada: 'W' o 'L'. */
    public String results() {
        return NeoSettings.get(key("results"), "");
    }

    public int wins() {
        return (int) results().chars().filter(c -> c == 'W').count();
    }

    public int losses() {
        return results().length() - wins();
    }

    /** La carta que te llevaste en esa ronda, o vacio. */
    public String prize(final int round) {
        final String[] all = NeoSettings.get(key("prizes"), "").split(",", -1);
        return round < all.length ? decode(all[round]) : "";
    }

    /** Las que le has quitado al rival. */
    public List<String> bans() {
        final List<String> out = new ArrayList<>();
        for (final String b : split(NeoSettings.get(key("bans"), null))) {
            out.add(decode(b));
        }
        return out;
    }

    // ------------------------------------------------------------------
    //  Los mazos
    // ------------------------------------------------------------------

    private static synchronized IStorage<DeckGroup> storage() {
        if (storage == null) {
            final File dir = new File(ForgeConstants.DECK_BASE_DIR, "series");
            dir.mkdirs();
            storage = new StorageImmediatelySerialized<>("Series decks",
                    new DeckGroupSerializer(dir, ForgeConstants.DECK_BASE_DIR));
        }
        return storage;
    }

    /** Solo la prueba: olvida lo leido, para que lo siguiente salga del disco. */
    static synchronized void forgetStorage() {
        storage = null;
    }

    private String groupName() {
        return NeoSettings.get(key("group"), "series-" + id);
    }

    private DeckGroup group() {
        return storage().get(groupName());
    }

    /** Tu mazo: el principal es lo que juegas y la banda, el resto de tu coleccion. */
    public Deck deck() {
        final DeckGroup g = group();
        return g == null ? null : g.getHumanDeck();
    }

    /** El mazo del rival, sin su banda: las cartas que no juega no son un banquillo. */
    public Deck rivalDeck() {
        final Deck d = rivalPool();
        if (d == null) {
            return null;
        }
        return played(d, d.getName());
    }

    /** Lo que se juega de un mazo: el principal y, si lo hay, el comandante. */
    private static Deck played(final Deck d, final String name) {
        final Deck out = new Deck(name);
        out.getMain().addAll(d.getMain());
        if (d.has(DeckSection.Commander)) {
            out.getOrCreate(DeckSection.Commander).addAll(d.get(DeckSection.Commander));
        }
        out.getTags().addAll(d.getTags());
        return out;
    }

    /** Todas las cartas de un mazo de la serie, el comandante incluido y sin las basicas. */
    private static List<PaperCard> cardsOf(final Deck d) {
        final List<PaperCard> out = LimitedAutoBuild.poolOf(d);
        if (d != null && d.has(DeckSection.Commander)) {
            out.addAll(d.get(DeckSection.Commander).toFlatList());
        }
        return out;
    }

    private Deck rivalPool() {
        final DeckGroup g = group();
        return g == null || g.getAiDecks().isEmpty() ? null : g.getAiDecks().get(0);
    }

    /** El tuyo para jugar: sin la coleccion en la banda, que al mejor de tres saldria entera como banquillo. */
    public Deck deckToPlay() {
        final Deck d = deck();
        return d == null ? null : played(d, label());
    }

    /** Quien monta los asientos de la partida, o null si basta con el formato: en Commander, sus reglas. */
    public NeoGame.Seating seating() {
        return isCommander() ? CommanderDraft.seating() : null;
    }

    /** El editor de tu mazo: solo lo que has abierto, y con las artes que te han tocado. */
    public DraftDeckContext editor() {
        return new DraftDeckContext(groupName(), storage(), true, null);
    }

    /** Lo que le falta a tu mazo para poder jugar, o null. */
    public String deckProblem() {
        final Deck d = deck();
        return d == null ? null : editor().conformanceProblem(d);
    }

    /** Cuantas cartas tienes, sin basicas. */
    public int collectionSize() {
        return cardsOf(deck()).size();
    }

    /** Cuantas cartas lleva tu mazo ahora, contando el comandante. */
    public int deckSize() {
        final Deck d = deck();
        return d == null ? 0 : d.getMain().countAll() + d.getCommanders().size();
    }

    // ------------------------------------------------------------------
    //  Una ronda
    // ------------------------------------------------------------------

    /**
     * Los dos abris los sobres de la ronda y el rival rehace su mazo. Tu mazo se
     * queda como estaba, con las cartas nuevas en la coleccion.
     *
     * @return lo que te ha salido, en el orden de los sobres
     */
    public List<PaperCard> open() {
        final CardEdition e = edition();
        if (step() != Step.OPEN || e == null) {
            return List.of();
        }
        final List<PaperCard> mine = addPacks(deck(), e, packs(), List.of());
        if (mine.isEmpty()) {
            return mine;
        }
        addPacks(rivalPool(), e, rival().packs(packs()), bans());
        if (isCommander()) {
            final int leaders = round() == 0 ? FIRST_LEADERS : 1;
            put("leaders", leaders);
            rivalLeaders(leaders);
        }
        rebuildRival();
        step(isCommander() ? Step.LEADER : Step.PLAY);
        return mine;
    }

    /** Cuantos comandantes te quedan por elegir en esta ronda. */
    public int leadersLeft() {
        return step() == Step.LEADER ? NeoSettings.getInt(key("leaders"), 1) : 0;
    }

    /**
     * Los comandantes entre los que se elige: los de la expansion de la ronda y, si
     * son pocos, los de las anteriores mas cercanas (o las siguientes, si aun no
     * habia: en Alfa no existian las legendarias). Sin los que ya tienes.
     */
    public List<PaperCard> leaders() {
        return leaders(cardsOf(deck()), List.of());
    }

    private List<PaperCard> leaders(final List<PaperCard> have, final List<String> banned) {
        final Set<String> not = new HashSet<>(banned);
        for (final PaperCard c : have) {
            not.add(c.getName());
        }
        final List<CardEdition> all = chronology();
        final CardEdition now = edition();
        final int at = Math.max(0, all.indexOf(now));
        final List<PaperCard> out = new ArrayList<>();
        for (int i = 0; i < all.size() && out.size() < LEADER_CHOICE; i++) {
            for (final PaperCard c : CommanderPacks.of(List.of(all.get(i <= at ? at - i : i)))) {
                if (not.add(c.getName())) {
                    out.add(c);
                }
            }
        }
        return out;
    }

    /**
     * Te llevas ese comandante; null = uno al azar.
     *
     * @return el que te has llevado, o null si no tocaba
     */
    public PaperCard takeLeader(final PaperCard card) {
        if (step() != Step.LEADER) {
            return null;
        }
        final List<PaperCard> all = leaders();
        final PaperCard got = card != null || all.isEmpty() ? card : all.get(MyRandom.getRandom().nextInt(all.size()));
        if (got != null) {
            deck().getOrCreate(DeckSection.Sideboard).add(got);
            save();
        }
        final int left = got == null ? 0 : leadersLeft() - 1;
        put("leaders", left);
        step(left > 0 ? Step.LEADER : Step.PLAY);
        return got;
    }

    /** Los del rival: ve unos cuantos y se queda con los que mejor van con lo que tiene. */
    private void rivalLeaders(final int howMany) {
        final List<PaperCard> pool = cardsOf(rivalPool());
        final List<PaperCard> seen = new ArrayList<>(leaders(pool, bans()));
        Collections.shuffle(seen, MyRandom.getRandom());
        final List<PaperCard> look = seen.subList(0, Math.min(LEADER_CHOICE, seen.size()));
        final List<PaperCard> all = LimitedAutoBuild.best(pool, isCommander());
        all.addAll(look);
        final Set<PaperCard> take = new LinkedHashSet<>(CommanderAutoBuild.best(all));
        take.retainAll(look);
        take.addAll(look);
        final CardPool side = rivalPool().getOrCreate(DeckSection.Sideboard);
        int n = 0;
        for (final PaperCard c : take) {
            if (n++ < howMany) {
                side.add(c);
            }
        }
    }

    /**
     * Se acabo el partido de la ronda.
     *
     * @return los sobres de consuelo si la has perdido; vacio si la has ganado
     */
    public List<PaperCard> record(final boolean won) {
        if (step() != Step.PLAY) {
            return List.of();
        }
        NeoSettings.set(key("results"), results() + (won ? 'W' : 'L'));
        NeoSettings.set(key("prizes"), NeoSettings.get(key("prizes"), "") + (results().length() > 1 ? "," : ""));
        final int streak = won ? 0 : NeoSettings.getInt(key("streak"), 0) + 1;
        put("streak", streak);
        final List<PaperCard> pity = won ? List.of() : addPacks(deck(), edition(), PITY, List.of());
        if (won) {
            // El consuelo es para los dos: si solo lo cobraras tu, ganar siempre
            // dejaria al rival sin nada que oponer en tres rondas.
            addPacks(rivalPool(), edition(), PITY, bans());
        } else {
            final PaperCard theirs = rivalPrize();
            if (theirs != null) {
                rivalPool().getOrCreate(DeckSection.Sideboard).add(theirs);
            }
        }
        save();
        step(won ? Step.PRIZE : streak >= BAN_AFTER ? Step.BAN : afterRound());
        return pity;
    }

    /** Las cartas de la expansion de esta ronda, una de cada y las raras delante: de ahi sale el premio. */
    public List<PaperCard> prizes() {
        final CardEdition e = edition();
        final Map<String, PaperCard> byName = new TreeMap<>();
        if (e != null) {
            for (final PaperCard c : FModel.getMagicDb().getCommonCards().getAllCards()) {
                if (c.getEdition().equals(e.getCode()) && !DeckEditor.isFreeBasic(c)) {
                    byName.putIfAbsent(c.getName(), c);
                }
            }
        }
        final List<PaperCard> out = new ArrayList<>(byName.values());
        out.sort(Comparator.comparingInt((PaperCard c) -> -c.getRarity().ordinal()).thenComparing(PaperCard::getName));
        return out;
    }

    /** La que se lleva el rival cuando gana el: una de las diez mejores, segun las notas de draft de Forge. */
    private PaperCard rivalPrize() {
        final List<String> bans = bans();
        final List<PaperCard> best = new ArrayList<>(prizes());
        best.removeIf(c -> bans.contains(c.getName()) || c.getRules().getAiHints().getRemAIDecks());
        best.sort(Comparator.comparingDouble((PaperCard c) -> -CardRanker.getRawScore(c)));
        return best.isEmpty() ? null : best.get(MyRandom.getRandom().nextInt(Math.min(10, best.size())));
    }

    public void takePrize(final PaperCard card) {
        if (step() != Step.PRIZE || card == null) {
            return;
        }
        deck().getOrCreate(DeckSection.Sideboard).add(card);
        final String all = NeoSettings.get(key("prizes"), "");
        NeoSettings.set(key("prizes"), all + encode(card.getName()));
        save();
        step(afterRound());
    }

    /** Los nombres de lo que tiene el rival, para quitarle una. */
    public List<PaperCard> rivalCards() {
        final Map<String, PaperCard> byName = new TreeMap<>();
        for (final PaperCard c : cardsOf(rivalPool())) {
            byName.putIfAbsent(c.getName(), c);
        }
        final List<PaperCard> out = new ArrayList<>(byName.values());
        out.sort(Comparator.comparingInt((PaperCard c) -> -c.getRarity().ordinal()).thenComparing(PaperCard::getName));
        return out;
    }

    /** Le quita al rival todas las copias de esa carta, para siempre; null = no le quitas nada. */
    public void ban(final PaperCard card) {
        if (step() != Step.BAN) {
            return;
        }
        if (card != null) {
            final List<PaperCard> left = cardsOf(rivalPool());
            left.removeIf(c -> c.getName().equals(card.getName()));
            setRival(left);
            final TreeSet<String> all = new TreeSet<>(split(NeoSettings.get(key("bans"), null)));
            all.add(encode(card.getName()));
            NeoSettings.set(key("bans"), String.join(",", all));
            save();
        }
        put("streak", 0);
        step(afterRound());
    }

    private Step afterRound() {
        return round() + 1 >= total() ? Step.OVER : Step.NEXT;
    }

    /** A la siguiente expansion. */
    public void next() {
        if (step() != Step.NEXT) {
            return;
        }
        put("round", round() + 1);
        step(Step.OPEN);
    }

    /** Monta tu mazo solo, con todo lo que tienes. Falso si el motor no puede. */
    public boolean autoBuild() {
        final Deck d = deck();
        final List<PaperCard> pool = cardsOf(d);
        if (!build(d, pool, landSet())) {
            return false;
        }
        save();
        return true;
    }

    // ------------------------------------------------------------------
    //  Por dentro
    // ------------------------------------------------------------------

    /** Abre sobres y los mete en la banda: las basicas no, que son gratis. */
    private static List<PaperCard> addPacks(final Deck to, final CardEdition e, final int howMany,
                                            final List<String> banned) {
        final List<PaperCard> got = new ArrayList<>();
        for (final PaperCard c : NeoSealed.openBoosters(e, howMany)) {
            if (!DeckEditor.isFreeBasic(c) && !banned.contains(c.getName())) {
                got.add(c);
            }
        }
        final CardPool pool = to.getOrCreate(DeckSection.Sideboard);
        for (final PaperCard c : got) {
            pool.add(c);
        }
        return got;
    }

    private void rebuildRival() {
        setRival(cardsOf(rivalPool()));
        save();
    }

    private void setRival(final List<PaperCard> pool) {
        build(rivalPool(), pool, landSet());
    }

    /** Las tierras, de la ultima expansion abierta que las tenga. */
    private String landSet() {
        for (int r = round(); r >= 0; r--) {
            final CardEdition e = edition(r);
            if (e != null && e.hasBasicLands()) {
                return e.getCode();
            }
        }
        return null;
    }

    /** Reparte ese pozo entre lo que se juega (lo que monte el motor) y la banda. */
    private boolean build(final Deck deck, final List<PaperCard> pool, final String lands) {
        final List<PaperCard> left = new ArrayList<>(pool);
        CardPool main = null;
        CardPool leaders = null;
        if (isCommander()) {
            final Deck built = CommanderAutoBuild.build(LimitedAutoBuild.best(pool, isCommander()), null, lands);
            if (built != null) {
                leaders = LimitedAutoBuild.fromPool(built.get(DeckSection.Commander), left);
                main = LimitedAutoBuild.fromPool(built.getMain(), left);
            }
        } else {
            main = LimitedAutoBuild.build(LimitedAutoBuild.best(pool, isCommander()), lands);
            if (main != null) {
                main = LimitedAutoBuild.fromPool(main, left);
            }
        }
        deck.getMain().clear();
        if (main != null) {
            deck.getMain().addAll(main);
        }
        if (deck.has(DeckSection.Commander)) {
            deck.get(DeckSection.Commander).clear();
        }
        if (leaders != null) {
            deck.getOrCreate(DeckSection.Commander).addAll(leaders);
        }
        final CardPool side = deck.getOrCreate(DeckSection.Sideboard);
        side.clear();
        side.add(left);
        return main != null;
    }

    private void save() {
        final DeckGroup g = group();
        if (g != null) {
            storage().add(g);
        }
    }

    private void step(final Step s) {
        NeoSettings.set(key("step"), s.name());
        NeoSettings.save();
    }

    private void put(final String what, final int value) {
        NeoSettings.setInt(key(what), value);
    }

    private String key(final String what) {
        return "series." + id + "." + what;
    }

    private static List<String> split(final String raw) {
        final List<String> out = new ArrayList<>();
        if (raw != null) {
            for (final String s : raw.split(",")) {
                if (!s.isEmpty()) {
                    out.add(s);
                }
            }
        }
        return out;
    }

    private static String encode(final String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (final java.io.UnsupportedEncodingException e) {
            return s;
        }
    }

    private static String decode(final String s) {
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (final java.io.UnsupportedEncodingException e) {
            return s;
        }
    }

    @Override
    public String toString() {
        return id + " ronda " + (round() + 1) + "/" + total() + " " + step() + " " + results();
    }
}
