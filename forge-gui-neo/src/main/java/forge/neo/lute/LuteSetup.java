package forge.neo.lute;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import forge.card.CardEdition;
import forge.neo.ascent.AscentPool;
import forge.neo.lute.LutePools.Rarity;

/**
 * Como se quiere el torneo: lo que se elige en la pantalla de crear, y nada mas.
 *
 * <p>Las reglas de Zero6288 tienen casi un centenar de ajustes. Aqui se eligen cinco
 * {@link Style estilos} ya pensados y una docena de opciones; {@link #options} las
 * convierte en las suyas. Lo mismo en el PC y en Android, y en una linea de texto
 * ({@link #code()}) para mandarselo a alguien.
 */
public final class LuteSetup {

    /** Con que te pones a jugar. Cada uno trae sus opciones puestas y se pueden cambiar. */
    public enum Style {
        /** Abres sobres, montas el mazo y con eso hasta el final. */
        SEALED,
        /** Entre rondas el mazo mejora: botin al ganar, un sobre al perder y cambios. */
        LOOT,
        /** Las cartas se juegan de verdad: el que pierde las entrega. */
        ANTE,
        /** Un monton comun con copias contadas: lo que tienes tu no lo tiene nadie mas. */
        RESERVE,
        /** Como la apuesta, sin limite de derrotas: quien se queda sin cartas, fuera. */
        ROYALE;

        /** Las cartas salen de un monton comun y no de sobres. */
        public boolean shared() {
            return this == RESERVE || this == ROYALE;
        }
    }

    public enum Format { SINGLE, DOUBLE, SWISS, ROUND_ROBIN }

    /** Que se lleva el que gana. */
    public enum Prize { NONE, COPIES, ANTE }

    /** En la apuesta, quien elige que cartas cambian de manos. */
    public enum Chooser { LOSER, CHANCE, WINNER }

    public enum Rivals { NORMAL, HARD, MIXED }

    public static final int[] PLAYERS = {4, 8, 16, 32};
    public static final int MIN_PACKS = 3;
    public static final int MAX_PACKS = 12;
    /** En la lucha por quedar el ultimo: los colores de salida al azar. */
    public static final int ANY_COLOURS = 0;

    private static final String CODE = "LUTE1";
    /** Rondas de tope de una ROYALE: a esas alturas quedan dos o tres y gana el que va primero. */
    private static final int ROYALE_ROUNDS = 10;
    /**
     * Los rivales no cambian cartas. Sus reglas dejan que lo hagan, pero cada cambio prueba
     * media docena de mazos: con 32 jugadores, mas de diez segundos por ronda en un PC.
     */
    private static final boolean RIVALS_TRADE = false;
    private static final int MAX_COPIES = LuteSharedSupply.MAX_COPIES;

    private Style style;
    private AscentPool pool = AscentPool.ALL;
    private int players = 8;
    private Format format = Format.DOUBLE;
    private boolean bestOfThree = true;
    private LuteSeries.Mode progression = LuteSeries.Mode.STANDALONE;
    private int packs = 6;
    private Prize prize = Prize.NONE;
    private Chooser chooser = Chooser.LOSER;
    private boolean recovery;
    private boolean trading;
    private Rivals rivals = Rivals.NORMAL;
    private int colours = ANY_COLOURS;

    public LuteSetup() {
        style(Style.LOOT);
    }

    /** Cambiar de estilo pone sus opciones; las expansiones, los jugadores y los rivales se quedan. */
    public void style(final Style s) {
        style = s;
        prize = s == Style.SEALED ? Prize.NONE : s == Style.ANTE || s == Style.ROYALE ? Prize.ANTE : Prize.COPIES;
        recovery = s == Style.LOOT || s == Style.RESERVE;
        trading = s == Style.LOOT || s == Style.RESERVE;
        chooser = Chooser.LOSER;
        if (s == Style.ROYALE) {
            progression = LuteSeries.Mode.STANDALONE;
        }
    }

    public Style style() {
        return style;
    }

    public AscentPool pool() {
        return pool;
    }

    public void pool(final AscentPool p) {
        pool = p == null ? AscentPool.ALL : p;
    }

    public int players() {
        return players;
    }

    public void players(final int n) {
        players = n;
        if (format == Format.ROUND_ROBIN && n > 8) {
            format = Format.SWISS;
        }
    }

    public Format format() {
        return format;
    }

    public void format(final Format f) {
        format = f;
    }

    /** Todos contra todos con mas de ocho no se acabaria nunca; y en la ROYALE no hay cuadro. */
    public List<Format> formats() {
        if (style == Style.ROYALE) {
            return List.of();
        }
        return players > 8 ? List.of(Format.SINGLE, Format.DOUBLE, Format.SWISS) : List.of(Format.values());
    }

    public boolean bestOfThree() {
        return bestOfThree;
    }

    public void bestOfThree(final boolean three) {
        bestOfThree = three;
    }

    public LuteSeries.Mode progression() {
        return progression;
    }

    public void progression(final LuteSeries.Mode m) {
        progression = m;
    }

    public int packs() {
        return packs;
    }

    public void packs(final int n) {
        packs = Math.max(MIN_PACKS, Math.min(MAX_PACKS, n));
    }

    public Prize prize() {
        return prize;
    }

    public void prize(final Prize p) {
        prize = p;
    }

    public Chooser chooser() {
        return chooser;
    }

    public void chooser(final Chooser c) {
        chooser = c;
    }

    public boolean recovery() {
        return recovery;
    }

    public void recovery(final boolean on) {
        recovery = on;
    }

    /** A una derrota y sin mas torneos detras no hay partido siguiente para el que reforzarse. */
    public boolean canRecover() {
        return style != Style.ROYALE && (progression.ongoing() || format != Format.SINGLE);
    }

    public boolean trading() {
        return trading;
    }

    public void trading(final boolean on) {
        trading = on;
    }

    public Rivals rivals() {
        return rivals;
    }

    public void rivals(final Rivals r) {
        rivals = r;
    }

    public int colours() {
        return colours;
    }

    /** La pareja de colores de la ROYALE, o {@link #ANY_COLOURS}. Ver {@link LuteColorPlan#PAIRS}. */
    public void colours(final int mask) {
        colours = LuteColorPlan.PAIRS.contains(mask) ? mask : ANY_COLOURS;
    }

    /** Rondas de un suizo: las que hacen falta para que solo uno pueda ganarlas todas. */
    public int swissRounds() {
        return players <= 8 ? 3 : players == 16 ? 4 : 5;
    }

    // ------------------------------------------------------------------
    //  A las reglas
    // ------------------------------------------------------------------

    /** No dan las expansiones elegidas: hay que poner mas, menos jugadores o menos sobres. */
    public static final class NotEnoughCards extends Exception {
        private static final long serialVersionUID = 1L;
    }

    LuteTournament.Settings tournament() {
        final LuteMatchSeries.Format games = bestOfThree ? LuteMatchSeries.Format.BO3 : LuteMatchSeries.Format.BO1;
        if (style == Style.ROYALE) {
            return new LuteTournament.Settings(LuteTournament.Format.BATTLE_ROYAL, players, 0, 0, ROYALE_ROUNDS, games);
        }
        return switch (formats().contains(format) ? format : Format.SWISS) {
            case SINGLE -> new LuteTournament.Settings(LuteTournament.Format.ELIMINATION, players, 1, 0, 0, games);
            case DOUBLE -> new LuteTournament.Settings(LuteTournament.Format.ELIMINATION, players, 2, 0, 0, games);
            case SWISS -> new LuteTournament.Settings(LuteTournament.Format.SWISS, players, 0, 0, swissRounds(), games);
            case ROUND_ROBIN ->
                    new LuteTournament.Settings(LuteTournament.Format.ROUND_ROBIN, players, 0, 0, players - 1, games);
        };
    }

    /**
     * Las expansiones de este torneo: las que has puesto o, si has puesto muchas, unas
     * cuantas al azar de entre ellas. De una que no trae sobres no se abre ninguno.
     */
    List<String> sets(final Random rnd) {
        final List<String> can = new ArrayList<>(candidates());
        Collections.shuffle(can, rnd);
        final List<String> out = new ArrayList<>(can.subList(0, Math.min(used(), can.size())));
        out.sort(Comparator.naturalOrder());
        return out;
    }

    /** De las elegidas, las que valen: las que ya han salido y traen sobres. */
    public List<String> candidates() {
        final List<String> can = new ArrayList<>();
        final java.util.Set<String> in = pool.isAll() ? null : pool.codes();
        for (final CardEdition e : pool.isAll() ? AscentPool.editions() : AscentPool.pickableEditions()) {
            if ((in == null || in.contains(e.getCode())) && LuteSealedPool.available(e)
                    && !e.getDate().after(new java.util.Date())
                    && (pool.kind == AscentPool.Kind.SET || e.getAllCardsInSet().size() >= AscentPool.MIN_CARDS)) {
                can.add(e.getCode());
            }
        }
        return can;
    }

    /** Cuantas de esas se usan en un torneo, o todas si son menos: las demas se quedan fuera al azar. */
    public int used() {
        final int most = style.shared() ? players <= 8 ? 2 : players == 16 ? 3 : 5 : packs;
        return style.shared() && pool.kind == AscentPool.Kind.SET ? Integer.MAX_VALUE : most;
    }

    /** Lo que trae cada sobre, sobre por sobre: para repartir de un monton lo mismo que saldria de sobres. */
    private Map<Rarity, LutePools.Rule> dealt() {
        final Map<Rarity, LutePools.Rule> out = new EnumMap<>(Rarity.class);
        out.put(Rarity.MYTHIC, new LutePools.Rule(Math.max(1, packs / 6), false));
        out.put(Rarity.RARE, new LutePools.Rule(packs - packs / 6, false));
        out.put(Rarity.UNCOMMON, new LutePools.Rule(packs * 3, false));
        out.put(Rarity.COMMON, new LutePools.Rule(packs * 10, false));
        return out;
    }

    private LuteRewardConfig rewards(final LuteTournament.Settings t, final List<String> sets, final Random rnd) {
        final boolean recover = recovery && canRecover();
        final LuteRewardPolicy.Recovery often = canRecover()
                ? LuteRewardPolicy.Recovery.defaults(t, progression.ongoing()) : new LuteRewardPolicy.Recovery(1, 0);
        final boolean pack = recover && !style.shared();
        final boolean ante = prize == Prize.ANTE;
        return new LuteRewardConfig(recover, recover, often, LuteRewardConfig.Scope.TOURNAMENT_SETS, false,
                LuteRewardConfig.values(0, 1, 3, 10),
                new LuteRewardPolicy.Victory(prize != Prize.NONE, prize != Prize.NONE, 1, LuteRewardPolicy.DrawPrize.NONE),
                ante ? LuteRewardConfig.LootSource.ANTE_RANDOM : LuteRewardConfig.LootSource.MAIN_DECK,
                LuteRewardConfig.values(10, 25, 35, 30), LuteRewardConfig.values(1, 1, 3, 5),
                // En la ROYALE cada ronda se juega una carta mas: si no, se hace eterna (40 rondas y quedaban dos).
                style == Style.ROYALE ? 1 : 0,
                ante && chooser == Chooser.LOSER, ante && chooser == Chooser.WINNER, java.util.Set.of(),
                pack ? Map.of(sets.get(rnd.nextInt(sets.size())), 1) : Map.of(), false);
    }

    private LuteTradeConfig trades() {
        // Dos por una al azar, tres por una del color que quieras, cinco por una mejor y una por dos peores.
        return new LuteTradeConfig(trading, 2, 3, 3, LuteRewardConfig.Scope.TOURNAMENT_SETS, false, 5, 2,
                LuteTradeConfig.ReserveVisibility.VISIBLE, RIVALS_TRADE, LuteTradeConfig.LimitPeriod.ROUND);
    }

    private List<String> profiles() {
        return switch (rivals) {
            case NORMAL -> List.of("Default");
            case HARD -> List.of("Hard", "Hardest");
            case MIXED -> List.of("Cautious", "Default", "Reckless", "Hard");
        };
    }

    private LuteEventOptions options(final LutePools.Settings cards, final int copies, final List<String> sets,
            final Random rnd) {
        final LuteTournament.Settings t = tournament();
        return new LuteEventOptions(cards, players, t, rewards(t, sets, rnd), trades(), profiles(), progression, copies,
                LuteCollectionLimit.UNLIMITED, style == Style.ROYALE);
    }

    /** Abre los sobres de todos y sienta a los rivales con su mazo. Tarda unos segundos: fuera del hilo de la pantalla. */
    public LutePracticeSession create(final long seed) throws NotEnoughCards {
        final Random rnd = new Random(seed);
        final List<String> sets = sets(rnd);
        if (sets.isEmpty()) {
            throw new NotEnoughCards();
        }
        return style.shared() ? fromReserve(sets, seed, rnd) : fromPacks(sets, seed, rnd);
    }

    private LutePracticeSession fromPacks(final List<String> sets, final long seed, final Random rnd)
            throws NotEnoughCards {
        final Map<String, Integer> each = new java.util.LinkedHashMap<>();
        for (int i = 0; i < packs; i++) {
            each.merge(sets.get(i % sets.size()), 1, Integer::sum);
        }
        final LuteEventOptions o = options(LuteSealedPool.settings(sets, each, LuteStartingEvent.DECK_SIZE), 0, sets, rnd);
        // Un sobre de una expansion rara puede traer demasiadas tierras: se abre otra vez antes de rendirse.
        for (int i = 0; i < 4; i++) {
            try {
                return open(LuteStartingEvent.create(o.pool(), players, seed + i, List.of()), o, null, seed);
            } catch (final IllegalArgumentException | IllegalStateException e) {
                System.err.println("[lute] no salen mazos de " + each + ": " + e.getMessage());
            }
        }
        throw new NotEnoughCards();
    }

    private LutePracticeSession fromReserve(final List<String> sets, final long seed, final Random rnd)
            throws NotEnoughCards {
        final List<LutePools.Card<forge.item.PaperCard>> catalog = LuteForgeCatalog.cards(sets);
        final LuteColorPlan plan = style == Style.ROYALE
                ? new LuteColorPlan(colours == ANY_COLOURS
                        ? LuteColorPlan.PAIRS.get(rnd.nextInt(LuteColorPlan.PAIRS.size())) : colours, LuteColorPlan.BALANCED, true)
                : LuteColorPlan.NONE;
        int fits = 0;
        for (int copies = 1; copies <= MAX_COPIES; copies++) {
            final Map<String, Integer> each = new java.util.LinkedHashMap<>();
            for (final String s : sets) {
                each.put(s, copies);
            }
            try {
                final LutePools.Settings cards = new LutePools.Settings(sets, LutePools.Distribution.EVERYONE_RANDOM, null,
                        dealt(), true, LuteStartingEvent.DECK_SIZE, plan, each, true);
                final LuteSharedSupply supply = LuteSharedSupply.create(cards, copies, catalog);
                final List<LuteStartingEvent.Participant> all = LuteStartingEvent.createShared(cards, players, seed, supply);
                // Con lo justo no quedaria nada que ganar ni que cambiar: una copia mas de cada.
                if (++fits == 2 || copies == MAX_COPIES) {
                    return open(all, options(cards, copies, sets, rnd), supply, seed);
                }
            } catch (final IllegalArgumentException | IllegalStateException e) {
                if (copies == MAX_COPIES) {
                    System.err.println("[lute] no da el monton de " + sets + ": " + e.getMessage());
                }
            }
        }
        throw new NotEnoughCards();
    }

    private static LutePracticeSession open(final List<LuteStartingEvent.Participant> all, final LuteEventOptions o,
            final LuteSharedSupply supply, final long seed) {
        final LutePracticeSession s = new LutePracticeSession(all, seed, o.pool());
        if (supply != null) {
            s.configureShared(supply);
        }
        s.configureSeries(o.progression(), o.qualifyingPlaces());
        s.configureCollectionLimit(o.collectionLimit());
        s.configureRecycling(o.recycleEliminated());
        s.startTournament(o.tournament(), o.rewards());
        s.configureTrading(o.trading());
        s.configureAiProfiles(o.aiProfiles());
        return s;
    }

    // ------------------------------------------------------------------
    //  En una linea
    // ------------------------------------------------------------------

    /** Para mandarselo a alguien y para acordarse de lo ultimo que elegiste. No lleva que cartas salieron. */
    public String code() {
        return String.join("~", CODE, style.name(), String.valueOf(players), format.name(), bestOfThree ? "3" : "1",
                progression.name(), String.valueOf(packs), prize.name(), chooser.name(), recovery ? "1" : "0",
                trading ? "1" : "0", rivals.name(), String.valueOf(colours), pool.serialize());
    }

    /** Null si no es un codigo de estos. */
    public static LuteSetup parse(final String text) {
        final String[] p = text == null ? new String[0] : text.trim().split("~", -1);
        if (p.length != 14 || !CODE.equals(p[0])) {
            return null;
        }
        try {
            final LuteSetup s = new LuteSetup();
            s.style(Style.valueOf(p[1]));
            final int n = Integer.parseInt(p[2]);
            if (java.util.Arrays.stream(PLAYERS).noneMatch(k -> k == n)) {
                return null;
            }
            s.format(Format.valueOf(p[3]));
            s.players(n);
            s.bestOfThree("3".equals(p[4]));
            s.progression(s.style == Style.ROYALE ? LuteSeries.Mode.STANDALONE : LuteSeries.Mode.valueOf(p[5]));
            s.packs(Integer.parseInt(p[6]));
            s.prize(s.style == Style.ROYALE ? Prize.ANTE : Prize.valueOf(p[7]));
            s.chooser(Chooser.valueOf(p[8]));
            s.recovery("1".equals(p[9]));
            s.trading("1".equals(p[10]));
            s.rivals(Rivals.valueOf(p[11]));
            s.colours(Integer.parseInt(p[12]));
            s.pool(AscentPool.parse(p[13]));
            return s;
        } catch (final RuntimeException e) {
            return null;
        }
    }
}
