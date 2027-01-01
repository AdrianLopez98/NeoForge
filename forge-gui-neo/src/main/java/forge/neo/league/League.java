package forge.neo.league;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.IntConsumer;

import forge.card.CardEdition;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.deck.io.DeckSerializer;
import forge.deck.io.DeckStorage;
import forge.item.PaperCard;
import forge.neo.NeoSettings;
import forge.neo.ascent.AscentPool;
import forge.neo.ascent.AscentRun;
import forge.neo.ascent.AscentSeedDeck;
import forge.neo.ascent.AscentSynergy;
import forge.neo.deck.AcquiredBook;
import forge.neo.deck.DeckEditor;
import forge.neo.deck.SetRotation;
import forge.neo.draft.NeoSealed;
import forge.neo.league.LeagueSeason.Fixture;
import forge.neo.look.NeoLook;
import forge.neo.match.NeoFormat;
import forge.neo.quest.NeoCommanderDuels;
import forge.util.MyRandom;
import forge.util.storage.IStorage;
import forge.util.storage.StorageImmediatelySerialized;

/**
 * <b>LA LIGA</b>: seis ligas de ocho, de Bronce a Leyenda. Juegas una jornada contra
 * cada rival de la tuya, suben dos y bajan dos, y los otros 47 hacen lo mismo entre
 * ellos y siguen ahi la temporada que viene. La idea es de Justin (Discord,
 * 27-12-2026); el disenyo, en {@code LIGA.md}.
 *
 * <p>Esta clase es la partida guardada: donde vas, lo que tienes y el paso de los
 * dias. Las cuentas de la temporada son de {@link LeagueSeason}; los mazos, de
 * {@link LeagueDecks}; las misiones, de {@link LeagueMission}.
 *
 * <p><b>Un solo fichero por liga</b>, escrito aparte y cambiado de golpe: si se va la
 * luz abriendo un sobre, o se ha abierto o no, nunca a medias (el sobre gastado y las
 * cartas sin llegar). Los mazos van al lado, cada uno en el suyo.
 *
 * <p>Java puro, sin JavaFX y sin API que Android no tenga en la 26. Todo lo que
 * cambia algo es {@code synchronized}: la partida acaba en el hilo del motor.
 */
public final class League {

    /** Los sobres con los que se empieza en Estandar. */
    public static final int START_PACKS = 10;
    /** En Commander ya sales con un mazo: esto es para irlo mejorando. */
    public static final int START_PACKS_COMMANDER = 4;
    public static final int PACK_PRICE = 100;
    public static final int MISSIONS = 3;

    private static final int WIN_CREDITS = 60;
    private static final int DRAW_CREDITS = 40;
    private static final int LOSS_CREDITS = 25;
    /** Los sobres del final, por puesto. */
    private static final int[] SEASON_PACKS = {5, 4, 3, 2, 2, 2, 1, 1};

    /**
     * Cuantos puntos de fuerza hacen que un partido pase de cara o cruz a casi
     * seguro. Medido con partidas de verdad entre IAs ({@code leaguecheck},
     * {@code -Dneo.league.measure}).
     */
    static final double SPREAD = 95;
    /**
     * En Commander la fuerza pesa mucho menos: con cien cartas de una en una, 45 puntos
     * de diferencia son 51 de 90. Asi lo que se simula es lo que se ve en la mesa.
     */
    static final double SPREAD_COMMANDER = 250;
    /** Ni el mejor gana siempre: un mazo se atasca de mana. */
    private static final double SUREST = 0.88;

    /** Que toca hacer. */
    public enum Step {
        /** Jugar tu partido de hoy. */
        MATCH,
        /** Ya has jugado, o no te toca: ver los otros, o pasar de jornada. */
        DAY_OVER,
        /** Se acabo la temporada. */
        SEASON_OVER
    }

    /** Lo que da ganar, perder o acabar la temporada. */
    public record Payout(int credits, int dust, int packs, List<LeagueMission> missions) {
    }

    /** Como acabo tu temporada. */
    public record SeasonEnd(int season, int division, int position, int newDivision, Payout prize) {
    }

    private static final String FILE = "league.txt";
    private static final String CARDS = "[cards]";

    private final File dir;

    private int number;
    /** El que le pones tu, o vacio: entonces es "Liga 3". */
    private String name = "";
    private NeoFormat format;
    private AscentPool pool;
    /** La expansion que entra con la proxima temporada, o vacio ({@link #newSets}). */
    private String nextSet = "";
    /** Las que has retirado: ni se abren ni se juegan, pero tus cartas suyas siguen aqui ({@link #rotation}). */
    private final Set<String> retired = new TreeSet<>();
    private boolean bestOfThree;
    private long seed;

    private int seasonNumber = 1;
    private int day;
    private LeagueSeason season;
    private final Map<Integer, LeagueRival> rivals = new LinkedHashMap<>();
    private SeasonEnd lastEnd;

    private int credits;
    private int dust;
    private int packs;
    private final CardPool cards = new CardPool();
    private final Set<String> crafted = new TreeSet<>();
    private String activeDeck = "";
    private IStorage<Deck> decks;
    private final AcquiredBook acquired = new AcquiredBook();

    private final List<LeagueMission> missions = new ArrayList<>();
    private LeagueMission seasonMission;
    private boolean swapped;

    private final List<LeagueNews> news = new ArrayList<>();
    private final List<LeagueRival.Finish> career = new ArrayList<>();
    private int wins;
    private int losses;
    private int draws;
    private int streak;
    private int bestStreak;
    private int titles;

    private League(final File dir) {
        this.dir = dir;
    }

    // ------------------------------------------------------------------
    //  Crearlas y encontrarlas
    // ------------------------------------------------------------------

    private static File root() {
        return new File(NeoLook.root(), "league");
    }

    /** Todas, la ultima jugada primero. La que no se pueda leer se salta, y se queda en el disco. */
    public static List<League> all() {
        final List<League> out = new ArrayList<>();
        final File[] dirs = root().listFiles();
        if (dirs != null) {
            Arrays.sort(dirs, Comparator.comparingLong((File d) -> -new File(d, FILE).lastModified()));
            for (final File d : dirs) {
                final League l = open(d);
                if (l != null) {
                    out.add(l);
                }
            }
        }
        return out;
    }

    public static League byId(final String id) {
        return id == null || id.isEmpty() ? null : open(new File(root(), id));
    }

    /** Por que no se puede empezar con esas expansiones: la clave del texto, o null si se puede. */
    public static String problem(final AscentPool pool, final boolean commander) {
        final String p = pool.problem(commander ? AscentRun.Mode.COMMANDER : AscentRun.Mode.STANDARD);
        return p != null ? p : boosterSets(pool).isEmpty() ? "league.problem.noPacks" : null;
    }

    /** Las expansiones de ese pozo que venden sobres, la mas nueva primero. */
    static List<CardEdition> boosterSets(final AscentPool pool) {
        final Set<String> codes = pool.isAll() ? null : pool.codes();
        final List<CardEdition> out = new ArrayList<>();
        for (final CardEdition e : NeoSealed.editions()) {
            if (codes == null || codes.contains(e.getCode())) {
                out.add(e);
            }
        }
        return out;
    }

    /**
     * Una liga nueva, con sus 47 rivales. <b>Fuera del hilo de la pantalla</b>: en
     * Commander monta tu mazo de salida.
     *
     * @param commander el tuyo, o null en Estandar
     * @return null si no ha salido el mazo de ese comandante
     */
    public static League create(final AscentPool pool, final boolean bestOfThree, final PaperCard commander) {
        final long now = System.currentTimeMillis();
        String id = "l" + now;
        while (new File(root(), id).exists()) {
            id += "x";
        }
        final League l = new League(new File(root(), id));
        l.format = commander == null ? NeoFormat.ESTANDAR : NeoFormat.COMMANDER;
        l.pool = pool;
        l.bestOfThree = bestOfThree;
        l.seed = MyRandom.getRandom().nextLong();
        for (final League other : all()) {
            l.number = Math.max(l.number, other.number);
        }
        l.number++;
        l.packs = commander == null ? START_PACKS : START_PACKS_COMMANDER;
        l.credits = PACK_PRICE;
        Deck start = null;
        if (commander != null) {
            start = NeoCommanderDuels.starter(commander);
            start = start == null ? null : pool.restrictStarter(start, AscentRun.Mode.COMMANDER, new Random(l.seed));
            if (start == null || start.getMain().isEmpty()) {
                return null;
            }
            for (final PaperCard c : LeagueDecks.cardsOf(start)) {
                l.cards.add(c);
            }
        }
        l.fillWorld();
        l.missions();
        l.openBook(true);
        l.save();
        if (start != null) {
            start.setName(commander.getName());
            l.decks().add(start);
            l.activeDeck = start.getName();
            l.save();
        }
        return l;
    }

    /** Lo mas largo que puede ser su nombre: cabe en una linea a 1080p y en un movil. */
    public static final int MAX_NAME = 30;

    /** El nombre que le has puesto, o su numero. Para "Borrar la liga X". */
    public String label() {
        return name.isEmpty() ? String.valueOf(number) : name;
    }

    /** Como se llama en la lista: tu nombre, o "Liga 3". */
    public String title() {
        return name.isEmpty() ? forge.neo.NeoText.get("league.name", number) : name;
    }

    /**
     * Le pone nombre (Discord, 01-01-2027: <i>"an in-app feature to name league
     * save files"</i>); vacio, vuelve a su numero. Solo cambia lo que se lee: la
     * carpeta es la misma, y tampoco pasa a ser la ultima jugada.
     */
    public synchronized void rename(final String wanted) {
        String n = wanted == null ? "" : wanted.replaceAll("\\p{Cntrl}", " ").strip();
        if (n.codePointCount(0, n.length()) > MAX_NAME) {
            n = n.substring(0, n.offsetByCodePoints(0, MAX_NAME)).strip();
        }
        name = n;
        final File f = new File(dir, FILE);
        final long played = f.lastModified();
        save();
        f.setLastModified(played);
    }

    /** La borra entera, con sus mazos. */
    public synchronized void delete() {
        deleteAll(dir);
    }

    private static void deleteAll(final File f) {
        final File[] inside = f.listFiles();
        if (inside != null) {
            for (final File i : inside) {
                deleteAll(i);
            }
        }
        try {
            Files.deleteIfExists(f.toPath());
        } catch (final IOException e) {
            System.err.println("[liga] no se ha podido borrar " + f + ": " + e);
        }
    }

    // ------------------------------------------------------------------
    //  Los rivales
    // ------------------------------------------------------------------

    /** Las caras de la hoja de Forge. En Android no hay ImageIO con que contarlas. */
    private static int faces() {
        try {
            return Math.max(2, NeoLook.builtInAvatarCount());
        } catch (final LinkageError | RuntimeException e) {
            return 126;
        }
    }

    private void fillWorld() {
        final Random rnd = new Random(seed);
        final Set<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        names.add(NeoLook.playerName());
        final int all = faces();
        final String mine = NeoSettings.get(NeoLook.AVATAR, "sprite:avatar:0");
        final List<Integer> faceOrder = new ArrayList<>();
        // Ni la tuya ni la ultima de la hoja, que es un interrogante.
        for (int i = 0; i < Math.max(1, all - 1); i++) {
            if (!("sprite:avatar:" + i).equals(mine)) {
                faceOrder.add(i);
            }
        }
        Collections.shuffle(faceOrder, rnd);
        final List<PaperCard> commanders = isCommander() ? rivalCommanders(rnd) : List.of();
        final int[][] seats = new int[LeagueSeason.DIVISIONS][LeagueSeason.SEATS];
        int id = LeagueSeason.YOU;
        for (int d = 0; d < LeagueSeason.DIVISIONS; d++) {
            for (int s = 0; s < LeagueSeason.SEATS; s++) {
                seats[d][s] = id;
                if (id != LeagueSeason.YOU) {
                    final LeagueRival r = new LeagueRival(id);
                    r.name = freeName(names, id);
                    r.face = faceOrder.get(id % faceOrder.size());
                    r.style = LeagueRival.Style.values()[rnd.nextInt(LeagueRival.Style.values().length)];
                    r.power = LeagueRival.firstPower(d, rnd);
                    r.commander = commanders.isEmpty() ? "" : commanders.get(id % commanders.size()).getName();
                    rivals.put(id, r);
                }
                id++;
            }
        }
        season = new LeagueSeason(seats, rnd.nextLong());
    }

    /** Los nombres no se repiten nunca: el ganador de un partido que se mira se sabe por el suyo. */
    private static String freeName(final Set<String> taken, final int id) {
        for (int i = 0; i < 200; i++) {
            final String n = forge.util.GuiDisplayUtil.getRandomAiName();
            if (n != null && !n.isBlank() && taken.add(n)) {
                return n;
            }
        }
        String n = "Rival " + id;
        while (!taken.add(n)) {
            n += "'";
        }
        return n;
    }

    /**
     * Los comandantes que hay para elegir y para los rivales: sin los de broma
     * ni los prohibidos. En la lista de Ascenso salia el primero "1996 World
     * Champion"; alli no se quitan porque cambiaria lo que sale con cada semilla.
     */
    public static List<PaperCard> commanders(final AscentPool pool) {
        final List<PaperCard> all = AscentSeedDeck.commanderPool(pool);
        final List<PaperCard> out = new ArrayList<>(all.size());
        for (final PaperCard c : all) {
            if (SERIOUS.computeIfAbsent(c.getName(), n -> AscentSeedDeck.seriousAndLegal(c))) {
                out.add(c);
            }
        }
        return out.isEmpty() ? all : out;
    }

    private static final java.util.Map<String, Boolean> SERIOUS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Primero los que juega la gente (su mazo sale bien), luego los demas. */
    private List<PaperCard> rivalCommanders(final Random rnd) {
        final List<PaperCard> known = new ArrayList<>();
        final List<PaperCard> rest = new ArrayList<>();
        for (final PaperCard c : commanders(pool)) {
            (AscentSynergy.knows(c) ? known : rest).add(c);
        }
        Collections.shuffle(known, rnd);
        Collections.shuffle(rest, rnd);
        known.addAll(rest);
        return known;
    }

    public LeagueRival rival(final int id) {
        return rivals.get(id);
    }

    /** El nombre de un competidor: el tuyo es el que tengas puesto en Personalizar. */
    public String nameOf(final int id) {
        if (id != LeagueSeason.YOU) {
            return rivals.get(id).name;
        }
        final String me = NeoLook.playerName();
        return me == null || me.isBlank() ? forge.neo.NeoText.get("stats.you") : me;
    }

    private File deckFile(final LeagueRival r) {
        return new File(new File(dir, "rivals"), "r" + r.id + ".dck");
    }

    /**
     * El mazo de ese rival. La primera vez hay que montarlo (hasta un par de
     * segundos): <b>fuera del hilo de la pantalla</b>. Si ha mejorado desde
     * entonces, lo rehace.
     */
    public synchronized Deck deckOf(final LeagueRival r) {
        final File f = deckFile(r);
        if (r.deckPower >= 0 && Math.abs(r.deckPower - r.power) < 6 && f.isFile()) {
            final Deck saved = DeckSerializer.fromFile(f);
            if (saved != null && !saved.getMain().isEmpty()) {
                return saved;
            }
        }
        final Deck made = LeagueDecks.forRival(r, isCommander(), pool, boosterSets(), new Random(MyRandom.getRandom().nextLong()));
        if (made == null) {
            return f.isFile() ? DeckSerializer.fromFile(f) : null;
        }
        f.getParentFile().mkdirs();
        DeckSerializer.writeDeck(made, f);
        r.deckPower = r.power;
        save();
        return made;
    }

    /** Si su mazo ya esta montado y se puede ensenyar sin esperar. */
    public boolean hasDeck(final LeagueRival r) {
        return r.deckPower >= 0 && deckFile(r).isFile();
    }

    /** Monta los de tu liga que falten. Fuera del hilo de la pantalla. */
    public void prepareRivals(final IntConsumer progress) {
        int done = 0;
        for (final int id : season.members(division())) {
            if (id != LeagueSeason.YOU) {
                deckOf(rivals.get(id));
                progress.accept(++done);
            }
        }
    }

    public boolean rivalsReady() {
        for (final int id : season.members(division())) {
            if (id != LeagueSeason.YOU && !(hasDeck(rivals.get(id))
                    && Math.abs(rivals.get(id).deckPower - rivals.get(id).power) < 6)) {
                return false;
            }
        }
        return true;
    }

    /** Con que IA se sienta: la de su estilo, y desde Platino las buenas de Forge. */
    public String aiProfileOf(final LeagueRival r) {
        final int d = season.divisionOf(r.id);
        return d >= 5 ? "Hardest" : d >= 3 ? "Hard" : r.style.profile;
    }

    // ------------------------------------------------------------------
    //  Donde vas
    // ------------------------------------------------------------------

    public String id() {
        return dir.getName();
    }

    public int number() {
        return number;
    }

    public NeoFormat format() {
        return format;
    }

    public boolean isCommander() {
        return format == NeoFormat.COMMANDER;
    }

    public boolean bestOfThree() {
        return bestOfThree;
    }

    public AscentPool pool() {
        return pool;
    }

    public List<CardEdition> boosterSets() {
        return boosterSets(pool);
    }

    /**
     * De donde se fabrica: las de los sobres y, detras, las de tu liga que no venden
     * sobres (Discord, 29-12-2026: <i>"I can't seem to craft cards from sets with no
     * packs, like Final Fantasy Commander"</i>). Se podian elegir y sus cartas no habia
     * forma de conseguirlas. Las de los sobres van delante: con ellas ya se fabricaba, y
     * asi cada carta conserva su impresion y lo que costaba.
     */
    public List<CardEdition> craftSets() {
        final Set<CardEdition> out = new java.util.LinkedHashSet<>(boosterSets());
        final Set<String> codes = pool.isAll() ? null : pool.codes();
        final List<CardEdition> rest = AscentPool.editions(true, true);
        java.util.Collections.reverse(rest);
        for (final CardEdition e : rest) {
            if (codes == null ? AscentPool.COUNTED.contains(e.getType()) : codes.contains(e.getCode())) {
                out.add(e);
            }
        }
        return new ArrayList<>(out);
    }

    /**
     * Las que se pueden sumar al acabar una temporada, la mas nueva primero (Discord,
     * 29-12-2026: <i>"I find the slowly changing meta fun"</i>). Una por temporada, y si
     * se quiere. Vacia si la liga ya es con todas.
     */
    public List<CardEdition> newSets() {
        final List<CardEdition> out = new ArrayList<>(boosterSets(AscentPool.ALL));
        out.removeAll(boosterSets());
        return out;
    }

    /** La que entra con la proxima temporada, o null. */
    public CardEdition nextSet() {
        for (final CardEdition e : nextSet.isEmpty() ? List.<CardEdition>of() : newSets()) {
            if (e.getCode().equals(nextSet)) {
                return e;
            }
        }
        return null;
    }

    /** Null para dejarlo como esta. Solo con la temporada acabada: hasta entonces, nada cambia. */
    public synchronized void setNextSet(final CardEdition e) {
        if (step() == Step.SEASON_OVER && (e == null || newSets().contains(e))) {
            nextSet = e == null ? "" : e.getCode();
            save();
        }
    }

    /** Entra la expansion elegida. De los rivales que ya tenian mazo, la mitad se hace otro; los demas, cuando mejoren. */
    private void addNextSet(final Random rnd) {
        final CardEdition e = nextSet();
        nextSet = "";
        if (e == null) {
            return;
        }
        final Set<String> codes = new TreeSet<>(pool.codes());
        codes.add(e.getCode());
        pool = AscentPool.sets(codes);
        // Volver a meter una retirada es esto mismo.
        retired.remove(e.getCode());
        for (final LeagueRival r : rivals.values()) {
            if (rnd.nextBoolean()) {
                r.deckPower = -1;
            }
        }
    }

    // ------------------------------------------------------------------
    //  Retirar expansiones
    // ------------------------------------------------------------------

    /**
     * Las que se pueden retirar al acabar la temporada, la que mas cartas tuyas tiene primero. Vacia con todas las
     * expansiones, o si solo quedaria una: algo hay que abrir.
     */
    public List<SetRotation.Option> rotation() {
        final Set<String> codes = nextCodes(Set.of());
        return pool.isAll() || step() != Step.SEASON_OVER || codes.size() < 2 ? List.of()
                : SetRotation.options(craftSets(), cards);
    }

    /** Las que propone el juego de entre {@link #rotation}. Solo una propuesta: nada sale si no lo dice el jugador. */
    public Set<String> suggestedRotation() {
        return SetRotation.suggest(rotation(), r -> rotationProblem(r) == null);
    }

    /** Por que no se puede empezar la temporada sin esas: la clave del texto, o null si se puede. */
    public String rotationProblem(final Set<String> retire) {
        if (retire.isEmpty()) {
            return null;
        }
        final Set<String> codes = nextCodes(retire);
        if (codes.isEmpty()) {
            return "rotation.problem.none";
        }
        final String p = problem(AscentPool.sets(codes), isCommander());
        if (p != null) {
            return p;
        }
        final Set<String> all = new TreeSet<>(retired);
        all.addAll(retire);
        final List<PaperCard> commanders = new ArrayList<>();
        final List<PaperCard> spells = new ArrayList<>();
        for (final Map.Entry<PaperCard, Integer> e : cards) {
            if (e.getKey().getRules().getType().isLand() || SetRotation.isOut(e.getKey(), codes, all)) {
                continue;
            }
            if (e.getKey().getRules().canBeCommander()) {
                commanders.add(e.getKey());
            }
            for (int i = 0; i < (isCommander() ? 1 : Math.min(4, e.getValue())); i++) {
                spells.add(e.getKey());
            }
        }
        if (isCommander() && commanders.isEmpty()) {
            return "rotation.problem.commander";
        }
        // Las basicas son gratis y siempre sale un mazo legal, pero uno de tierras no se puede jugar, y hasta que
        // acabe la temporada no vuelve nada: con lo que quede tiene que haber para uno de verdad.
        return LeagueDecks.enough(spells, isCommander() ? commanders : null) ? null : "rotation.problem.deck";
    }

    /** Cuantas cartas de tu mazo se quedarian fuera. */
    public int rotationLoss(final Set<String> retire) {
        final Set<String> all = new TreeSet<>(retired);
        all.addAll(retire);
        return SetRotation.lost(deck(), nextCodes(retire), all);
    }

    /** Las de la temporada que viene, con la que entra y sin {@code retire}. */
    private Set<String> nextCodes(final Set<String> retire) {
        final Set<String> out = new TreeSet<>(pool.codes());
        final CardEdition add = nextSet();
        if (add != null) {
            out.add(add.getCode());
        }
        out.removeAll(retire);
        return out;
    }

    /** Las retiradas, por codigo. */
    public Set<String> retired() {
        return java.util.Collections.unmodifiableSet(retired);
    }

    /** Si esa carta es de una retirada y ya no se puede jugar. */
    public boolean isOut(final PaperCard card) {
        return !retired.isEmpty() && SetRotation.isOut(card, pool.codes(), retired);
    }

    private void retire(final Set<String> codes) {
        codes.retainAll(pool.codes());
        if (codes.isEmpty()) {
            return;
        }
        final Set<String> left = new TreeSet<>(pool.codes());
        left.removeAll(codes);
        pool = AscentPool.sets(left);
        retired.addAll(codes);
        // Aqui si, todos: lo retirado no lo juega nadie.
        rivals.values().forEach(r -> r.deckPower = -1);
    }

    public LeagueSeason season() {
        return season;
    }

    public int seasonNumber() {
        return seasonNumber;
    }

    /**
     * La jornada, desde 0. {@link LeagueSeason#DAYS} y la siguiente son las rondas de la
     * promocion; {@link LeagueSeason#ROUNDS}, que ya se ha acabado la temporada.
     */
    public int day() {
        return day;
    }

    /** La ultima en la que hay algo que ensenyar: la de hoy o, ya acabada, la de los ultimos partidos. */
    public int shownDay() {
        int d = Math.min(day, LeagueSeason.ROUNDS - 1);
        while (d >= LeagueSeason.DAYS && season.day(division(), d).isEmpty()) {
            d--;
        }
        return d;
    }

    public int division() {
        return season.divisionOf(LeagueSeason.YOU);
    }

    /** Tu puesto ahora mismo, desde 1. */
    public int position() {
        return season.positionOf(LeagueSeason.YOU, LeagueSeason.DAYS);
    }

    /** Tu partido, o null si no juegas: en la promocion no estan todos. */
    public Fixture myMatch() {
        return season.matchOf(LeagueSeason.YOU, shownDay());
    }

    /** Contra quien juegas hoy, o null. */
    public LeagueRival opponent() {
        final Fixture f = myMatch();
        return f == null ? null : rivals.get(f.other(LeagueSeason.YOU));
    }

    public Step step() {
        if (day >= LeagueSeason.ROUNDS) {
            return Step.SEASON_OVER;
        }
        final Fixture f = myMatch();
        return f == null || f.played() ? Step.DAY_OVER : Step.MATCH;
    }

    /** Si ese partido es al mejor de tres: lo que elegiste, y la promocion siempre. */
    public boolean bestOfThree(final Fixture f) {
        return bestOfThree || f != null && f.playoff();
    }

    /** Lo de la temporada que acaba de terminar, mientras {@link #step} es SEASON_OVER. */
    public SeasonEnd lastEnd() {
        return lastEnd;
    }

    public int wins() {
        return wins;
    }

    public int losses() {
        return losses;
    }

    public int draws() {
        return draws;
    }

    /** Victorias seguidas ahora. */
    public int streak() {
        return streak;
    }

    public int bestStreak() {
        return bestStreak;
    }

    public int titles() {
        return titles;
    }

    public List<LeagueRival.Finish> career() {
        return List.copyOf(career);
    }

    public List<LeagueNews> news() {
        return List.copyOf(news);
    }

    // ------------------------------------------------------------------
    //  Los partidos
    // ------------------------------------------------------------------

    /** La probabilidad de que {@code a} le gane UNA partida a {@code b}. */
    static double chance(final double a, final double b, final boolean commander) {
        final double p = 1 / (1 + Math.exp((b - a) / (commander ? SPREAD_COMMANDER : SPREAD) * 2));
        return Math.max(1 - SUREST, Math.min(SUREST, p));
    }

    /**
     * El resultado de un partido que no mira nadie. <b>Sale siempre el mismo</b> para
     * ese partido de esa temporada: cerrar y volver a entrar no lo sortea otra vez.
     */
    int[] simulated(final Fixture f) {
        final Random rnd = new Random(Arrays.hashCode(new long[] {seed, seasonNumber, f.day(), f.home(), f.away()}));
        // Dos semillas seguidas dan primeros numeros parecidos: se tiran los primeros.
        rnd.nextLong();
        rnd.nextLong();
        final double p = chance(rivals.get(f.home()).power, rivals.get(f.away()).power, isCommander());
        final int need = bestOfThree(f) ? 2 : 1;
        int a = 0;
        int b = 0;
        while (a < need && b < need) {
            if (rnd.nextDouble() < p) {
                a++;
            } else {
                b++;
            }
        }
        return new int[] {a, b};
    }

    /** De cada cien veces, cuantas ganaria el de casa ese partido (de otros dos). */
    public int odds(final Fixture f) {
        final double p = chance(rivals.get(f.home()).power, rivals.get(f.away()).power, isCommander());
        return (int) Math.round(100 * (bestOfThree(f) ? p * p * (3 - 2 * p) : p));
    }

    /** Resuelve un partido de otros sin verlo. */
    public synchronized void simulate(final Fixture f) {
        if (!f.has(LeagueSeason.YOU)) {
            final int[] r = simulated(f);
            season.record(f, r[0], r[1]);
            save();
        }
    }

    /** Lo que ha pasado en un partido de otros que se ha visto en la mesa hasta el final. */
    public synchronized List<LeagueMission> watched(final Fixture f, final int homeGames, final int awayGames) {
        final List<LeagueMission> done = new ArrayList<>();
        if (!f.has(LeagueSeason.YOU) && season.record(f, homeGames, awayGames)) {
            happened(LeagueMission.Kind.WATCH, 1, done);
            save();
        }
        return done;
    }

    /** Tu partido de hoy. Paga, mueve las misiones y lo apunta todo; null si ya estaba jugado. */
    public synchronized Payout finish(final LeagueMatch m, final Deck deck) {
        final Fixture f = myMatch();
        if (step() != Step.MATCH) {
            return null;
        }
        final LeagueRival r = opponent();
        final int mine = season.positionOf(LeagueSeason.YOU, day);
        final int theirs = season.positionOf(r.id, day);
        m.deck(deck, crafted);
        m.rivalAbove = day > 0 && theirs < mine;
        m.rivalLeads = day > 0 && theirs == 1;
        m.owed = r.beatYou > 0;
        final boolean home = f.home() == LeagueSeason.YOU;
        season.record(f, home ? m.yourGames : m.theirGames, home ? m.theirGames : m.yourGames);
        int pay = DRAW_CREDITS;
        if (m.won) {
            wins++;
            streak++;
            bestStreak = Math.max(bestStreak, streak);
            r.lostToYou++;
            pay = WIN_CREDITS;
        } else if (m.drawn) {
            draws++;
            streak = 0;
        } else {
            losses++;
            streak = 0;
            r.beatYou++;
            pay = LOSS_CREDITS;
        }
        pay += pay / 6 * division();
        final int gained = m.won ? 1 : 0;
        credits += pay;
        packs += gained;
        final List<LeagueMission> done = new ArrayList<>();
        for (final LeagueMission q : new ArrayList<>(missions)) {
            if (q.match(this, m, streak)) {
                complete(q, done);
            }
        }
        if (seasonMission != null && !seasonMission.done() && seasonMission.match(this, m, streak)) {
            pay(seasonMission);
            done.add(seasonMission);
        }
        save();
        return new Payout(pay, 0, gained, done);
    }

    // ------------------------------------------------------------------
    //  El paso de los dias
    // ------------------------------------------------------------------

    /**
     * Cierra la jornada: se resuelve lo que no se haya visto, en todas las ligas, y
     * salen las noticias. Con la ultima ronda de la promocion se cierra la temporada.
     *
     * @return las misiones que se completan con esto
     */
    public synchronized List<LeagueMission> closeDay() {
        final List<LeagueMission> done = new ArrayList<>();
        if (step() != Step.DAY_OVER) {
            return done;
        }
        final int closed = day;
        do {
            for (int d = 0; d < LeagueSeason.DIVISIONS; d++) {
                for (final Fixture f : season.day(d, day)) {
                    if (!f.played()) {
                        final int[] r = simulated(f);
                        season.record(f, r[0], r[1]);
                    }
                }
            }
            day++;
            // En Leyenda no hay final: una ronda vacia no se ensenya.
        } while (day > LeagueSeason.DAYS && day < LeagueSeason.ROUNDS && season.day(division(), day).isEmpty());
        swapped = false;
        final boolean league = closed < LeagueSeason.DAYS;
        if (league && position() <= 2) {
            happened(LeagueMission.Kind.TOP_TWO, 1, done);
        }
        news.clear();
        news.addAll(league ? dayNews() : playoffNews(closed));
        if (day >= LeagueSeason.ROUNDS) {
            closeSeason(done);
        }
        save();
        return done;
    }

    private void closeSeason(final List<LeagueMission> done) {
        final int d = division();
        final int pos = position();
        final LeagueSeason.Fate fate = season.fate(LeagueSeason.YOU);
        final boolean up = fate == LeagueSeason.Fate.UP;
        final boolean down = fate == LeagueSeason.Fate.DOWN;
        final int next = d + (up ? 1 : down ? -1 : 0);
        if (seasonMission != null && !seasonMission.done()
                && (seasonMission.kind == LeagueMission.Kind.SEASON_PROMOTE && up
                || seasonMission.kind == LeagueMission.Kind.SEASON_STAY && !down)) {
            seasonMission.happened(seasonMission.kind, 1);
            pay(seasonMission);
            done.add(seasonMission);
        }
        final boolean champion = d == LeagueSeason.DIVISIONS - 1 && pos == 1;
        titles += champion ? 1 : 0;
        final int gotPacks = SEASON_PACKS[pos - 1] + (up ? 2 : 0) + (champion ? 5 : 0);
        final int gotCredits = (LeagueSeason.SEATS + 1 - pos) * 25 + 25 * d;
        final int gotDust = 60 * (d + 1) + (up ? 100 : 0);
        packs += gotPacks;
        credits += gotCredits;
        dust += gotDust;
        lastEnd = new SeasonEnd(seasonNumber, d, pos, next, new Payout(gotCredits, gotDust, gotPacks, List.of()));
        career.add(new LeagueRival.Finish(d, pos));
        for (int v = 0; v < LeagueSeason.DIVISIONS; v++) {
            final List<LeagueSeason.Row> t = season.table(v);
            for (int i = 0; i < t.size(); i++) {
                final LeagueRival r = rivals.get(t.get(i).id);
                if (r != null) {
                    r.career.add(new LeagueRival.Finish(v, i + 1));
                    r.titles += v == LeagueSeason.DIVISIONS - 1 && i == 0 ? 1 : 0;
                }
            }
        }
    }

    /** Empieza la siguiente temporada: cada uno en su liga nueva, y las IAs con el mazo mejorado. */
    public synchronized void nextSeason() {
        nextSeason(Set.of());
    }

    /** Lo mismo, y con ella se retiran esas expansiones ({@link #rotation}); si no se puede, no sale ninguna. */
    public synchronized void nextSeason(final Set<String> retire) {
        if (step() != Step.SEASON_OVER) {
            return;
        }
        final Set<String> out = rotationProblem(retire) == null ? new TreeSet<>(retire) : new TreeSet<>();
        final Random rnd = new Random(seed * 31 + seasonNumber);
        final int[][] seats = season.nextSeats();
        final List<LeagueNews> fresh = seasonNews(seats);
        for (int d = 0; d < seats.length; d++) {
            for (final int id : seats[d]) {
                if (id != LeagueSeason.YOU) {
                    rivals.get(id).rest(d, rnd);
                }
            }
        }
        season = new LeagueSeason(seats, rnd.nextLong());
        addNextSet(rnd);
        retire(out);
        seasonNumber++;
        day = 0;
        swapped = false;
        seasonMission = null;
        missions();
        news.clear();
        news.addAll(fresh);
        save();
    }

    // ------------------------------------------------------------------
    //  Las noticias
    // ------------------------------------------------------------------

    /** Las de la jornada que acaba de cerrarse, la mas gorda delante; como mucho cuatro. */
    private List<LeagueNews> dayNews() {
        final List<LeagueNews> out = new ArrayList<>();
        final int d = division();
        final List<LeagueSeason.Row> before = season.table(d, day - 1);
        final List<LeagueSeason.Row> after = season.table(d, day);
        if (day > 1 && before.get(0).id != after.get(0).id) {
            out.add(new LeagueNews(LeagueNews.Kind.LEADER, after.get(0).id, before.get(0).id, 0));
        }
        final Map<Integer, Integer> place = new HashMap<>();
        for (int i = 0; i < before.size(); i++) {
            place.put(before.get(i).id, i);
        }
        for (final Fixture f : season.day(d, day - 1)) {
            final int w = f.winner();
            if (w < 0) {
                continue;
            }
            final int l = f.other(w);
            final LeagueSeason.Row lost = before.get(place.get(l));
            if (day > 3 && lost.won == day - 1) {
                out.add(new LeagueNews(LeagueNews.Kind.ENDS_RUN, w, l, day - 1));
            } else if (day > 2 && place.get(w) - place.get(l) >= 4) {
                out.add(new LeagueNews(LeagueNews.Kind.UPSET, w, l, 0));
            }
        }
        for (final int id : season.members(d)) {
            int run = 0;
            for (int g = day - 1; g >= 0; g--) {
                final int w = season.matchOf(id, g).winner();
                final int one = w < 0 ? 0 : w == id ? 1 : -1;
                if (one == 0 || run != 0 && Integer.signum(run) != one) {
                    break;
                }
                run += one;
            }
            if (run >= 3) {
                out.add(new LeagueNews(LeagueNews.Kind.STREAK, id, -1, run));
            } else if (run <= -3) {
                out.add(new LeagueNews(LeagueNews.Kind.SLUMP, id, -1, -run));
            }
        }
        out.sort(Comparator.comparingInt((LeagueNews n) -> n.kind().ordinal()));
        while (out.size() > 4) {
            out.remove(out.size() - 1);
        }
        final int top = LeagueSeason.DIVISIONS - 1;
        if (day == LeagueSeason.DAYS) {
            final int champion = season.table(top).get(0).id;
            if (champion != LeagueSeason.YOU) {
                out.add(0, new LeagueNews(LeagueNews.Kind.CHAMPION, champion, -1, rivals.get(champion).titles + 1));
            }
        } else if (day == 4 && d != top) {
            out.add(new LeagueNews(LeagueNews.Kind.TOP, season.table(top, day).get(0).id, -1, 0));
        }
        return out;
    }

    /** Las de la ronda de la promocion que se acaba de cerrar: quien ha pasado y a costa de quien. */
    private List<LeagueNews> playoffNews(final int round) {
        final List<LeagueNews> out = new ArrayList<>();
        for (final Fixture f : season.day(division(), round)) {
            final int w = f.through();
            out.add(new LeagueNews(f.isFinal() ? LeagueNews.Kind.PROMOTED : f.toStay() ? LeagueNews.Kind.SAVED
                    : LeagueNews.Kind.FINALIST, w, f.other(w), 0));
        }
        return out;
    }

    /** Al empezar: quien ha subido y bajado de los que conoces, y los que vuelven. */
    private List<LeagueNews> seasonNews(final int[][] seats) {
        final List<LeagueNews> back = new ArrayList<>();
        final List<LeagueNews> moves = new ArrayList<>();
        final int was = division();
        int now = 0;
        for (int d = 0; d < seats.length; d++) {
            for (final int id : seats[d]) {
                now = id == LeagueSeason.YOU ? d : now;
            }
        }
        for (final int id : seats[now]) {
            final LeagueRival r = rivals.get(id);
            if (r != null && season.divisionOf(id) != was && r.beatYou > 0) {
                back.add(new LeagueNews(LeagueNews.Kind.BACK, id, -1, r.beatYou));
            }
        }
        for (final int id : season.members(was)) {
            for (int d = 0; id != LeagueSeason.YOU && d < seats.length; d++) {
                final int to = d;
                if (d != was && Arrays.stream(seats[d]).anyMatch(x -> x == id)) {
                    moves.add(new LeagueNews(to > was ? LeagueNews.Kind.UP : LeagueNews.Kind.DOWN, id, -1, to));
                }
            }
        }
        back.addAll(moves);
        return back;
    }

    // ------------------------------------------------------------------
    //  Las misiones
    // ------------------------------------------------------------------

    public synchronized List<LeagueMission> openMissions() {
        return List.copyOf(missions);
    }

    public LeagueMission seasonMission() {
        return seasonMission;
    }

    private void missions() {
        final Random rnd = MyRandom.getRandom();
        while (missions.size() < MISSIONS) {
            missions.add(LeagueMission.draw(this, missions, null, rnd));
        }
        if (seasonMission == null) {
            seasonMission = LeagueMission.drawSeason(this, rnd);
        }
    }

    /** Si hoy aun se puede cambiar una mision por otra: una al dia. */
    public boolean canSwap() {
        return !swapped && step() != Step.SEASON_OVER;
    }

    public synchronized void swap(final LeagueMission m) {
        final int i = missions.indexOf(m);
        if (i >= 0 && canSwap()) {
            missions.set(i, LeagueMission.draw(this, missions, m.kind, MyRandom.getRandom()));
            swapped = true;
            save();
        }
    }

    private void complete(final LeagueMission m, final List<LeagueMission> done) {
        pay(m);
        done.add(m);
        missions.set(missions.indexOf(m), LeagueMission.draw(this, missions, null, MyRandom.getRandom()));
    }

    private void pay(final LeagueMission m) {
        switch (m.prize) {
            case PACKS:
                packs += m.amount;
                break;
            case CREDITS:
                credits += m.amount;
                break;
            default:
                dust += m.amount;
                break;
        }
    }

    private void happened(final LeagueMission.Kind what, final int howMany, final List<LeagueMission> done) {
        for (final LeagueMission m : new ArrayList<>(missions)) {
            if (m.happened(what, howMany)) {
                complete(m, done);
            }
        }
    }

    boolean owesRevenge() {
        for (int g = day; g < LeagueSeason.DAYS; g++) {
            final Fixture f = season.matchOf(LeagueSeason.YOU, g);
            if (!f.played() && rivals.get(f.other(LeagueSeason.YOU)).beatYou > 0) {
                return true;
            }
        }
        return false;
    }

    boolean hasCrafted() {
        return !crafted.isEmpty();
    }

    /** Una expansion de la que tengas cartas de sobra para la mision, o null. */
    String missionSet() {
        final Map<String, Integer> have = new HashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : cards) {
            if (!e.getKey().getRules().getType().isLand() && !retired.contains(e.getKey().getEdition())) {
                have.merge(e.getKey().getEdition(), e.getValue(), Integer::sum);
            }
        }
        // Si todo lo que tienes es de la misma, no hay nada que elegir.
        return have.size() < 2 ? null : have.entrySet().stream().filter(e -> e.getValue() >= 40)
                .max(Map.Entry.<String, Integer>comparingByValue().thenComparing(Map.Entry::getKey))
                .map(Map.Entry::getKey).orElse(null);
    }

    // ------------------------------------------------------------------
    //  Dinero, sobres y polvo
    // ------------------------------------------------------------------

    public int credits() {
        return credits;
    }

    public int dust() {
        return dust;
    }

    /** Sobres por abrir: la expansion la eliges al abrirlos. */
    public int packs() {
        return packs;
    }

    /** Compra sobres. Falso si no llega. */
    public synchronized boolean buyPacks(final int howMany) {
        if (howMany <= 0 || credits < howMany * PACK_PRICE) {
            return false;
        }
        credits -= howMany * PACK_PRICE;
        packs += howMany;
        save();
        return true;
    }

    /** Lo que ha salido de unos sobres, las misiones que se completan y las cartas que no tenias. */
    public record Opened(List<PaperCard> cards, List<LeagueMission> missions, Set<String> fresh) {
    }

    /** Abre sobres de esa expansion. Las basicas no entran: son gratis. */
    public synchronized Opened open(final CardEdition e, final int howMany) {
        final int n = Math.min(howMany, packs);
        final List<LeagueMission> done = new ArrayList<>();
        final List<PaperCard> got = new ArrayList<>();
        if (n <= 0 || !boosterSets().contains(e)) {
            return new Opened(got, done, Set.of());
        }
        for (final PaperCard c : NeoSealed.openBoosters(e, n)) {
            if (!DeckEditor.isFreeBasic(c)) {
                got.add(c);
            }
        }
        if (got.isEmpty()) {
            return new Opened(got, done, Set.of());
        }
        packs -= n;
        final Set<String> fresh = new TreeSet<>();
        got.forEach(c -> fresh.add(c.getName()));
        for (final Map.Entry<PaperCard, Integer> had : cards) {
            fresh.remove(had.getKey().getName());
        }
        got.forEach(cards::add);
        happened(LeagueMission.Kind.OPEN, n, done);
        save();
        return new Opened(got, done, fresh);
    }

    // ------------------------------------------------------------------
    //  La coleccion (la parte del polvo, en LeagueCraft)
    // ------------------------------------------------------------------

    /** Lo que tienes, por impresion. No se toca desde fuera. */
    public CardPool cards() {
        return cards;
    }

    /** Las copias de esa impresion que lleva el mazo que mas lleva. */
    synchronized int usedIn(final PaperCard c) {
        int most = 0;
        for (final Deck d : decks()) {
            int n = 0;
            for (final Map.Entry<DeckSection, CardPool> s : d) {
                n += s.getValue().count(c);
            }
            most = Math.max(most, n);
        }
        return most;
    }

    synchronized boolean breakUp(final PaperCard c, final int howMany, final int gain) {
        if (howMany <= 0 || cards.count(c) - usedIn(c) < howMany) {
            return false;
        }
        cards.remove(c, howMany);
        dust += gain;
        return true;
    }

    synchronized List<LeagueMission> craft(final PaperCard c, final int cost) {
        if (dust < cost) {
            return null;
        }
        dust -= cost;
        cards.add(c);
        crafted.add(c.getName());
        final List<LeagueMission> done = new ArrayList<>();
        happened(LeagueMission.Kind.CRAFT, 1, done);
        save();
        return done;
    }

    /** Cuando entro esa carta, para "lo ultimo primero". */
    long acquiredAt(final PaperCard c) {
        return acquired.stampOf(LeagueDeckContext.key(c));
    }

    private void openBook(final boolean fresh) {
        acquired.read(new File(dir, "acquired.txt"));
        if (fresh) {
            noteCards(true);
        }
    }

    private void noteCards(final boolean rebase) {
        final Map<String, Integer> counts = new HashMap<>();
        for (final Map.Entry<PaperCard, Integer> e : cards) {
            counts.merge(LeagueDeckContext.key(e.getKey()), e.getValue(), Integer::sum);
        }
        acquired.update(counts, rebase || acquired.isEmpty(), System.currentTimeMillis());
        acquired.write();
    }

    // ------------------------------------------------------------------
    //  Tus mazos
    // ------------------------------------------------------------------

    public synchronized IStorage<Deck> decks() {
        if (decks == null) {
            final File d = new File(dir, "decks");
            d.mkdirs();
            decks = new StorageImmediatelySerialized<>("League decks", new DeckStorage(d, dir.getPath()));
        }
        return decks;
    }

    /** El mazo con el que juegas, o null si aun no tienes ninguno. */
    public synchronized Deck deck() {
        final Deck d = activeDeck.isEmpty() ? null : decks().get(activeDeck);
        if (d != null) {
            return d;
        }
        final java.util.Iterator<Deck> any = decks().iterator();
        return any.hasNext() ? any.next() : null;
    }

    public synchronized void setDeck(final String name) {
        activeDeck = name == null ? "" : name;
        save();
    }

    /**
     * Monta un mazo con lo mejor que tienes y lo deja puesto. En Commander, alrededor
     * del comandante que ya llevas. <b>Pisa el mazo actual</b>: quien lo llame
     * pregunta antes si habia uno.
     *
     * @return falso si no hay cartas ni para empezar
     */
    public synchronized boolean autoDeck() {
        final Deck now = deck();
        final List<PaperCard> can = new ArrayList<>(cards.toFlatList());
        can.removeIf(this::isOut);
        List<PaperCard> commanders = now == null ? List.of() : now.getCommanders();
        if (isCommander() && !commanders.isEmpty() && commanders.stream().anyMatch(this::isOut)) {
            // Tu comandante se ha ido con su expansion: el que mejor vaya con lo que te queda.
            final PaperCard other = LeagueDecks.commanderFor(can);
            commanders = other == null ? List.of() : List.of(other);
        }
        if (isCommander() && commanders.isEmpty()) {
            return false;
        }
        final CardPool main = LeagueDecks.build(can, LeagueRival.Style.BALANCED,
                isCommander() ? commanders : null, new Random(1));
        if (main == null) {
            return false;
        }
        final Deck d = now == null ? new Deck(forge.neo.NeoText.get("league.deck.first")) : new Deck(now, now.getName());
        if (isCommander()) {
            d.getOrCreate(DeckSection.Commander).clear();
            commanders.forEach(c -> d.get(DeckSection.Commander).add(c));
        }
        d.getMain().clear();
        d.getMain().addAll(main);
        if (d.has(DeckSection.Sideboard)) {
            d.get(DeckSection.Sideboard).clear();
        }
        decks().add(d);
        setDeck(d.getName());
        return true;
    }

    /** Lo que le falta a tu mazo para jugar, o null. */
    public String deckProblem() {
        final Deck d = deck();
        return d == null ? null : new LeagueDeckContext(this).conformanceProblem(d);
    }

    // ------------------------------------------------------------------
    //  Guardar
    // ------------------------------------------------------------------

    synchronized void save() {
        final Map<String, String> m = new LinkedHashMap<>();
        m.put("number", String.valueOf(number));
        m.put("name", name);
        m.put("format", format.name());
        m.put("pool", pool.serialize());
        m.put("nextSet", nextSet);
        m.put("retired", String.join(",", retired));
        m.put("bestOfThree", String.valueOf(bestOfThree));
        m.put("seed", String.valueOf(seed));
        m.put("season", String.valueOf(seasonNumber));
        m.put("day", String.valueOf(day));
        m.put("credits", String.valueOf(credits));
        m.put("dust", String.valueOf(dust));
        m.put("packs", String.valueOf(packs));
        m.put("deck", activeDeck);
        m.put("record", LeagueSeason.join(new int[] {wins, losses, draws, streak, bestStreak, titles}));
        m.put("swapped", String.valueOf(swapped));
        final StringBuilder c = new StringBuilder();
        career.forEach(f -> c.append(f.division()).append(f.position()));
        m.put("career", c.toString());
        if (lastEnd != null) {
            m.put("lastEnd", LeagueSeason.join(new int[] {lastEnd.season(), lastEnd.division(), lastEnd.position(),
                    lastEnd.newDivision(), lastEnd.prize().credits(), lastEnd.prize().dust(), lastEnd.prize().packs()}));
        }
        for (int i = 0; i < missions.size(); i++) {
            m.put("mission." + i, missions.get(i).write());
        }
        if (seasonMission != null) {
            m.put("mission.season", seasonMission.write());
        }
        for (int i = 0; i < news.size(); i++) {
            m.put("news." + i, news.get(i).write());
        }
        season.write(m);
        rivals.values().forEach(r -> r.write(m));
        final StringBuilder out = new StringBuilder();
        m.forEach((k, v) -> out.append(k).append('=').append(v.replace('\n', ' ')).append('\n'));
        crafted.forEach(n -> out.append("crafted=").append(n).append('\n'));
        out.append(CARDS).append('\n').append(cards.toCardList("\n")).append('\n');
        try {
            dir.mkdirs();
            final File tmp = new File(dir, FILE + ".tmp");
            Files.write(tmp.toPath(), out.toString().getBytes(StandardCharsets.UTF_8));
            Files.move(tmp.toPath(), new File(dir, FILE).toPath(), StandardCopyOption.REPLACE_EXISTING);
        } catch (final IOException e) {
            System.err.println("[liga] no se ha podido guardar " + dir + ": " + e);
        }
        noteCards(false);
    }

    private static League open(final File dir) {
        final File f = new File(dir, FILE);
        if (!f.isFile()) {
            return null;
        }
        try {
            final Map<String, String> m = new HashMap<>();
            final List<String> list = new ArrayList<>();
            final League l = new League(dir);
            boolean inCards = false;
            for (final String line : Files.readAllLines(f.toPath(), StandardCharsets.UTF_8)) {
                final int eq = line.indexOf('=');
                if (inCards) {
                    if (!line.isBlank()) {
                        list.add(line);
                    }
                } else if (line.equals(CARDS)) {
                    inCards = true;
                } else if (line.startsWith("crafted=")) {
                    l.crafted.add(line.substring(eq + 1));
                } else if (eq > 0) {
                    m.put(line.substring(0, eq), line.substring(eq + 1));
                }
            }
            l.cards.addAll(CardPool.fromCardList(list));
            l.read(m);
            l.openBook(false);
            return l;
        } catch (final IOException | RuntimeException e) {
            System.err.println("[liga] no se ha podido leer " + dir + ": " + e);
            return null;
        }
    }

    private void read(final Map<String, String> m) {
        number = Integer.parseInt(m.get("number"));
        name = m.getOrDefault("name", "");
        format = NeoFormat.valueOf(m.get("format"));
        pool = AscentPool.parse(m.get("pool"));
        nextSet = m.getOrDefault("nextSet", "");
        for (final String c : m.getOrDefault("retired", "").split(",")) {
            if (!c.isEmpty()) {
                retired.add(c);
            }
        }
        bestOfThree = Boolean.parseBoolean(m.get("bestOfThree"));
        seed = Long.parseLong(m.get("seed"));
        seasonNumber = Integer.parseInt(m.get("season"));
        day = Integer.parseInt(m.get("day"));
        credits = Integer.parseInt(m.get("credits"));
        dust = Integer.parseInt(m.get("dust"));
        packs = Integer.parseInt(m.get("packs"));
        activeDeck = m.getOrDefault("deck", "");
        final int[] rec = LeagueSeason.split(m.get("record"));
        wins = rec[0];
        losses = rec[1];
        draws = rec[2];
        streak = rec[3];
        bestStreak = rec[4];
        titles = rec[5];
        swapped = Boolean.parseBoolean(m.get("swapped"));
        final String c = m.getOrDefault("career", "");
        for (int i = 0; i + 1 < c.length(); i += 2) {
            career.add(new LeagueRival.Finish(c.charAt(i) - '0', c.charAt(i + 1) - '0'));
        }
        final int[] e = LeagueSeason.split(m.get("lastEnd"));
        if (e.length == 7) {
            lastEnd = new SeasonEnd(e[0], e[1], e[2], e[3], new Payout(e[4], e[5], e[6], List.of()));
        }
        season = LeagueSeason.read(m);
        for (int id = 1; id < LeagueSeason.DIVISIONS * LeagueSeason.SEATS; id++) {
            rivals.put(id, LeagueRival.read(id, m));
        }
        for (int i = 0; m.containsKey("mission." + i); i++) {
            final LeagueMission q = LeagueMission.read(m.get("mission." + i));
            if (q != null) {
                missions.add(q);
            }
        }
        seasonMission = m.containsKey("mission.season") ? LeagueMission.read(m.get("mission.season")) : null;
        for (int i = 0; m.containsKey("news." + i); i++) {
            final LeagueNews n = LeagueNews.read(m.get("news." + i));
            if (n != null) {
                news.add(n);
            }
        }
        missions();
    }

    @Override
    public String toString() {
        return id() + " T" + seasonNumber + " J" + (day + 1) + " liga " + division() + " puesto " + position() + " "
                + credits + " cr " + dust + " polvo " + packs + " sobres";
    }
}
