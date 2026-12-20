package forge.neo.rogue;

import forge.card.CardRarity;
import forge.deck.Deck;
import forge.gamemodes.rogue.CodexHelper;
import forge.gamemodes.rogue.CodexHelper.CodexState;
import forge.gamemodes.rogue.CodexHelper.JournalEntry;
import forge.gamemodes.rogue.RogueConfig;
import forge.gamemodes.rogue.RogueDeck;
import forge.gamemodes.rogue.RogueMetaProgress;
import forge.gamemodes.rogue.RoguePlanebound;
import forge.gamemodes.rogue.RoguePlaneboundType;
import forge.gamemodes.rogue.TextHelper;
import forge.gamemodes.rogue.effect.RogueEffect;
import forge.item.PaperCard;
import forge.util.Localizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * <b>El Codex de Rogue Commander</b>, sin pantalla: lo que has visto y
 * conseguido entre todas tus runs (pedido en Discord por quien lo conoce de
 * Forge). La cuenta la lleva Forge ({@link CodexHelper} y
 * {@link RogueMetaProgress}, y se apunta al jugar desde siempre); aqui esta lo
 * que Forge tiene en su pantalla Swing ({@code VSubmenuRogueCodex} /
 * {@code CSubmenuRogueCodex}): que apartados hay y que sale en cada uno. La
 * usan el escritorio ({@code RogueCodexScreen}) y Android.
 *
 * <p>⚠️ <b>Lee mazos del disco</b> (los comandantes, los Planebounds, las
 * cartas de los rasgos): {@link #load()} y las paginas se piden desde el hilo
 * de la run, nunca desde el de la interfaz. Lo leido se guarda en este objeto,
 * que vive lo que dure la pantalla.
 *
 * <p>⚠️ Una carta {@linkplain Entry#hidden() que no conoces} NO se puede
 * ensenyar de ninguna forma: ni su nombre ni ampliada. Las pantallas pintan un
 * dorso sin carta detras.
 */
public final class RogueCodex {

    /** Los apartados, en el orden de Forge. */
    public enum Tab {
        STATS("lblRogueGlobalStats"),
        COMMANDERS("lblRogueCommanders"),
        PLANEBOUNDS("lblRoguePlanebounds"),
        TRAITS("lblRogueTraits"),
        JOURNAL("lblRogueJournal");

        private final String key;

        Tab(final String key) {
            this.key = key;
        }

        public String label() {
            return Localizer.getInstance().getMessage(key);
        }
    }

    /** Una carta del Codex: la carta y que sabes de ella. */
    public static final class Entry {
        public final PaperCard card;
        public final CodexState state;

        Entry(final PaperCard card, final CodexState state) {
            this.card = card;
            this.state = state;
        }

        /** Nunca la has visto: solo el dorso. */
        public boolean hidden() {
            return state == CodexState.UNKNOWN;
        }

        /** La has visto pero no la has tenido: apagada. */
        public boolean dimmed() {
            return state == CodexState.SEEN;
        }
    }

    /** Un grupo de cartas con su titulo. {@code plane}: es el plano, que se pinta tumbado. */
    public static final class Section {
        public final String title;
        public final List<Entry> entries;
        public final boolean plane;

        Section(final String title, final List<Entry> entries, final boolean plane) {
            this.title = title;
            this.entries = entries;
            this.plane = plane;
        }
    }

    /** Lo que se ve a la derecha (o en la pantalla entera): titulo, cuentas y cartas. */
    public static final class Page {
        /** null = sin titulo (los rasgos). */
        public final String title;
        public final List<String> stats;
        public final List<Section> sections;
        /** Lo que se dice si no hay nada que ensenyar, o null. */
        public final String empty;

        Page(final String title, final List<String> stats, final List<Section> sections, final String empty) {
            this.title = title;
            this.stats = stats;
            this.sections = sections;
            this.empty = empty;
        }
    }

    /** Un comandante o un Planebound de la lista de la izquierda. */
    public static final class Choice {
        /** Si se puede abrir: un comandante desbloqueado o un Planebound con el que te has cruzado. */
        public final boolean open;
        /** El avatar de Forge; el de la interrogacion si no se puede abrir. */
        public final int avatar;
        public final String label;
        /** El rotulo de su grupo (el tipo de Planebound, "Experimental"), o null. */
        public final String group;
        final RogueDeck commander;
        final RoguePlanebound planebound;

        Choice(final boolean open, final int avatar, final String label, final String group,
               final RogueDeck commander, final RoguePlanebound planebound) {
            this.open = open;
            this.avatar = open && avatar >= 0 && avatar < QUESTION_AVATAR ? avatar
                : open ? 0 : QUESTION_AVATAR;
            this.label = label;
            this.group = group;
            this.commander = commander;
            this.planebound = planebound;
        }
    }

    /** Un bloque de numeros de las estadisticas: titulo y sus lineas. */
    public static final class Stats {
        public final String title;
        public final List<String> lines;

        Stats(final String title, final List<String> lines) {
            this.title = title;
            this.lines = lines;
        }
    }

    /** El avatar de la interrogacion en la hoja de Forge ({@code VSubmenuRogueCodex.getQuestionAvatarImage}). */
    public static final int QUESTION_AVATAR = 125;

    private final RogueMetaProgress progress = RogueMetaProgress.getInstance();
    private final Map<Choice, Page> pages = new HashMap<>();
    private List<Stats> stats = List.of();
    private List<Choice> commanders = List.of();
    private List<Choice> planebounds = List.of();
    private Page traits;
    private List<JournalEntry> tutorials = List.of();
    private List<JournalEntry> story = List.of();

    private RogueCodex() {
    }

    /** Lo lee todo menos las paginas de cada comandante y Planebound. Fuera del hilo de interfaz. */
    public static RogueCodex load() {
        final RogueCodex c = new RogueCodex();
        c.stats = c.readStats();
        c.commanders = c.readCommanders();
        c.planebounds = c.readPlanebounds();
        c.traits = c.readTraits();
        c.readJournal();
        return c;
    }

    public List<Stats> stats() {
        return stats;
    }

    public List<Choice> commanders() {
        return commanders;
    }

    public List<Choice> planebounds() {
        return planebounds;
    }

    public Page traits() {
        return traits;
    }

    /** Los tutoriales que ya te han salido. */
    public List<JournalEntry> tutorials() {
        return tutorials;
    }

    /** Los capitulos de la historia que ya has visto. */
    public List<JournalEntry> story() {
        return story;
    }

    /** El primero que se puede abrir (Forge: nunca uno experimental), o null. */
    public static Choice first(final List<Choice> choices) {
        for (final Choice c : choices) {
            if (c.open && (c.commander == null || !c.commander.isExperimental())) {
                return c;
            }
        }
        return null;
    }

    /** Lo que se dice donde iria la pagina cuando no se puede abrir ninguno. */
    public static String nothingToOpen(final Tab tab) {
        return Localizer.getInstance().getMessage(tab == Tab.COMMANDERS
            ? "lblRogueNoUnlockedCommanders" : "lblRogueEncounterAPlaneboundToUnlockItsDeck");
    }

    /** La pagina de un comandante o de un Planebound. La primera vez lee mazos: fuera del hilo de interfaz. */
    public synchronized Page page(final Choice choice) {
        if (choice == null || !choice.open) {
            return null;
        }
        Page p = pages.get(choice);
        if (p == null) {
            p = choice.commander != null ? commanderPage(choice.commander) : planeboundPage(choice.planebound);
            pages.put(choice, p);
        }
        return p;
    }

    /** Si esa pagina ya esta leida (se puede pintar sin esperar). */
    public synchronized Page pageIfRead(final Choice choice) {
        return pages.get(choice);
    }

    // ------------------------------------------------------------------
    // Lo que hay en cada apartado (VSubmenuRogueCodex)
    // ------------------------------------------------------------------

    private List<Stats> readStats() {
        final int completed = progress.getTotalRunsCompleted();
        final int won = progress.getTotalRunsWon();
        final List<Stats> out = new ArrayList<>();
        out.add(new Stats(msg("lblRogueRunStatistics"), List.of(
            msg("lblRogueTotalPlaytime", TextHelper.formatHoursMinutesSeconds(progress.getTotalPlaytimeMillis())),
            msg("lblRogueRunsStarted", progress.getTotalRunsStarted()),
            msg("lblRogueRunsCompleted", completed),
            msg("lblRogueRunsWon", won),
            msg("lblRogueRunsLost", completed - won))));
        out.add(new Stats(msg("lblRogueMatchStatistics"), List.of(
            msg("lblRogueMatchesWon", progress.getTotalMatchesWon()),
            msg("lblRogueMatchesLost", progress.getTotalMatchesLost()))));
        out.add(new Stats(msg("lblRogueMilestones"), List.of(
            msg("lblRogueMaxLife", progress.getMaxLifeInRun()),
            msg("lblRogueMaxGold", progress.getMaxGoldInRun()),
            msg("lblRogueMaxCreatureTypes", progress.getMaxCreatureTypesInDeck()),
            msg("lblRogueMaxArtifacts", progress.getMaxArtifactsInDeck()),
            msg("lblRogueMaxSharedCreatureType", progress.getMaxSharedCreatureTypeInDeck()),
            msg("lblRogueMaxLegendaryPermanents", progress.getMaxLegendaryPermanentsInDeck()),
            msg("lblRogueMaxNonbasicLands", progress.getMaxNonbasicLandsInDeck()))));
        return out;
    }

    /**
     * {@code CodexHelper.codexCommanders}, con los comandantes ya leidos
     * ({@link RogueStartRules#roster()}): por nombre, y los experimentales al
     * final y solo con las runs a medida desbloqueadas.
     */
    private List<Choice> readCommanders() {
        final List<RogueDeck> decks = new ArrayList<>(RogueStartRules.roster());
        decks.sort(Comparator.comparing(RogueDeck::isExperimental)
            .thenComparing(RogueDeck::getName, String.CASE_INSENSITIVE_ORDER));
        final List<Choice> out = new ArrayList<>();
        for (final RogueDeck d : decks) {
            final boolean experimental = d.isExperimental();
            if (experimental && !progress.isCustomRunsUnlocked()) {
                continue;
            }
            final boolean open = experimental || d.isUnlocked();
            out.add(new Choice(open, d.getAvatarIndex(), open ? d.getName() : msg("lblRogueLockedCommander"),
                experimental ? msg("lblRogueExperimentalCommanders") : null, d, null));
        }
        return out;
    }

    private List<Choice> readPlanebounds() {
        final List<RoguePlanebound> all = CodexHelper.codexPlanebounds();
        final List<Choice> out = new ArrayList<>();
        for (final RoguePlaneboundType type : RoguePlaneboundType.values()) {
            for (final RoguePlanebound p : all) {
                if (p.type() != type) {
                    continue;
                }
                final boolean met = progress.hasEncounteredPlanebound(p);
                out.add(new Choice(met, p.avatarIndex(), met ? p.planeboundName() : msg("lblRogueUnknownPlanebound"),
                    type.name(), null, p));
            }
        }
        return out;
    }

    private Page readTraits() {
        final Map<CodexHelper.TraitCategory, List<RogueEffect>> byCategory =
            new EnumMap<>(CodexHelper.TraitCategory.class);
        byCategory.putAll(CodexHelper.getCodexTraitsByCategory());
        final List<Section> sections = new ArrayList<>();
        final List<CodexState> states = new ArrayList<>();
        for (final CodexHelper.TraitCategory category : CodexHelper.TraitCategory.values()) {
            final List<Entry> entries = new ArrayList<>();
            for (final RogueEffect e : byCategory.getOrDefault(category, List.of())) {
                final PaperCard card = e.getEffectCard();
                if (card != null) {
                    entries.add(new Entry(card, CodexHelper.state(progress, e)));
                }
            }
            states.addAll(statesOf(entries));
            sections.add(new Section(category.label(), entries, false));
        }
        return new Page(null, List.of(
            msg("lblRogueSeenTraits", CodexHelper.countSeen(states), states.size()),
            msg("lblRogueAcquiredTraits", CodexHelper.countAcquired(states), states.size())), sections, null);
    }

    private void readJournal() {
        final List<JournalEntry> tut = new ArrayList<>();
        final List<JournalEntry> sto = new ArrayList<>();
        for (final JournalEntry e : CodexHelper.journal(progress)) {
            (e.story() ? sto : tut).add(e);
        }
        tutorials = tut;
        story = sto;
    }

    private Page commanderPage(final RogueDeck d) {
        final List<Entry> nonMythics = new ArrayList<>();
        final List<Entry> mythics = new ArrayList<>();
        for (final PaperCard card : d.getRewardPoolCards()) {
            // Un experimental no lleva cuenta: se ensenya entero (Forge).
            final CodexState state = d.isExperimental() ? CodexState.ACQUIRED : CodexHelper.state(progress, d, card);
            (card.getRarity() == CardRarity.MythicRare ? mythics : nonMythics).add(new Entry(card, state));
        }
        final List<Entry> commander = new ArrayList<>();
        final List<Entry> start = new ArrayList<>();
        final Deck deck = d.getStartDeck();
        if (deck != null) {
            for (final PaperCard c : deck.getCommanders()) {
                commander.add(new Entry(c, CodexState.ACQUIRED));
            }
            for (final PaperCard c : CodexHelper.eachBasicOnce(deck.getMain().toFlatList())) {
                start.add(new Entry(c, CodexState.ACQUIRED));
            }
        }
        final List<CodexState> rewards = statesOf(nonMythics);
        rewards.addAll(statesOf(mythics));

        final List<String> lines = new ArrayList<>();
        if (d.isExperimental()) {
            if (d.getContributor() != null) {
                lines.add(msg("lblRogueContributedBy", d.getContributor()));
            }
        } else {
            final String name = d.getCommanderCardName();
            lines.add(msg("lblRogueCommanderRunCount", progress.getRunsStartedWithCommander(name)));
            lines.add(msg("lblRogueCommanderWins", progress.getRunsWonWithCommander(name)));
            lines.add(msg("lblRogueMaxDescension", progress.getMaxDescensionWon(name)));
            lines.add(msg("lblRogueMaxEndless", progress.getMaxEndlessCompleted(name)));
            lines.add(msg("lblRogueSeenCards", CodexHelper.countSeen(rewards), rewards.size()));
            lines.add(msg("lblRogueAcquiredCards", CodexHelper.countAcquired(rewards), rewards.size()));
        }
        final List<Section> sections = new ArrayList<>();
        sections.add(new Section(msg("lblCommander"), commander, false));
        sections.add(new Section(msg("lblRogueRewardPoolNonMythics"), sorted(nonMythics), false));
        sections.add(new Section(msg("lblRogueRewardPoolMythics"), sorted(mythics), false));
        sections.add(new Section(msg("lblRogueStartDeck"), sorted(start), false));
        return new Page(d.getName(), lines, sections, null);
    }

    private Page planeboundPage(final RoguePlanebound p) {
        final List<Entry> commanders = new ArrayList<>();
        final List<Entry> cards = new ArrayList<>();
        final Deck deck = RogueConfig.loadPlaneboundDeck(p);
        if (deck != null) {
            for (final PaperCard c : deck.getCommanders()) {
                commanders.add(new Entry(c, CodexHelper.state(progress, p, c)));
            }
            for (final PaperCard c : CodexHelper.eachBasicOnce(
                    deck.getAllCardsInASinglePool(false, false).toFlatList())) {
                cards.add(new Entry(c, CodexHelper.state(progress, p, c)));
            }
        }
        final List<String> lines = new ArrayList<>();
        // Forge le pone " times" a mano detras, en ingles: aqui no.
        lines.add(msg("lblRoguePlaneboundSlain", progress.getPlaneboundWins(p)));
        lines.add(msg("lblRoguePlaneboundDefeats", progress.getPlaneboundLosses(p)));
        lines.add(msg("lblRogueSeenCards", CodexHelper.countSeen(statesOf(cards)), cards.size()));

        final List<Section> sections = new ArrayList<>();
        sections.add(new Section(msg("lblCommander"), sorted(commanders), false));
        final PaperCard plane = CodexHelper.getPlaneCard(p);
        if (plane != null) {
            final List<Entry> one = new ArrayList<>();
            one.add(new Entry(plane, CodexState.ACQUIRED));
            sections.add(new Section(msg("lblPlane"), one, true));
        }
        sections.add(new Section(msg("lblDeck"), sorted(cards), false));
        return new Page(p.planeboundName() + " - " + p.planeName(), lines, sections, null);
    }

    // ------------------------------------------------------------------

    private static List<Entry> sorted(final List<Entry> entries) {
        entries.sort((a, b) -> CodexHelper.CODEX_CARD_ORDER.compare(a.card, b.card));
        return entries;
    }

    private static List<CodexState> statesOf(final List<Entry> entries) {
        final List<CodexState> out = new ArrayList<>();
        for (final Entry e : entries) {
            out.add(e.state);
        }
        return out;
    }

    private static String msg(final String key, final Object... args) {
        return RogueText.clean(Localizer.getInstance().getMessage(key, args));
    }
}
