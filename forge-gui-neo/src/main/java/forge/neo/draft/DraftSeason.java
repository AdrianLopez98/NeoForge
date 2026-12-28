package forge.neo.draft;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import forge.card.CardEdition;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.NeoSettings;
import forge.neo.NeoText;

/**
 * <b>UNA TEMPORADA DE DRAFTS</b> (Discord, 03-12-2026: <i>"a season mode where
 * you can set up a series of like 5 drafts. Each draft is against the same set
 * of bots and you do a full rotisserie where you play all 7 other decks ... the
 * other bot v bot games are also simulated and full win/loss records get
 * generated for each player. Then those wins carry through to the next draft
 * and whoever has the most overall wins after the 5 drafts wins the
 * season"</i>).
 *
 * <p>Es una capa <b>encima</b> del draft de siempre, no un modo aparte: cada
 * draft de la temporada es un evento normal ({@link DraftRun}) con su tanda
 * contra los siete, y lo que se anyade es lo que lo une:
 *
 * <ul>
 * <li><b>Los mismos siete rivales</b> en todos los drafts: los asientos del
 *     primero ({@link DraftSeats}) se guardan y se le ponen a los siguientes
 *     ({@link NeoDraft#useSeats}). Un rival ES su asiento.</li>
 * <li><b>Las mismas expansiones</b>: el producto del primero ({@link #specOf})
 *     se vuelve a abrir en cada draft, sin pasar por la pantalla de elegir.</li>
 * <li><b>Las partidas entre IA, simuladas</b>: decision del autor (03-12-2026),
 *     <i>"que el resultado sea por el mazo mas fuerte y ya esta"</i>. La fuerza
 *     es la nota de mazo del propio Forge
 *     ({@code LimitedDeckEvaluator.getDeckDraftValue}, la misma con la que el
 *     sellado ordena a sus rivales del peor al mejor), y gana el que mas tiene.
 *     Se mide <b>al guardar el draft</b> y se guarda: los mazos de la IA ya no
 *     cambian, y asi un cambio de valoraciones en una actualizacion de Forge no
 *     reescribe una temporada a medias.</li>
 * <li><b>Un todos contra todos de verdad</b>, por rondas: en la ronda {@code r}
 *     tu juegas contra el rival {@code r} (el orden de la tanda de siempre) y
 *     los otros seis se emparejan entre ellos ({@link #botPairs}). Sus
 *     resultados se <b>destapan</b> a la vez que juegas la tuya, asi que la
 *     clasificacion se mueve contigo y la partida contra el lider se juega
 *     sabiendo que lo es.</li>
 * </ul>
 *
 * <p>El estado vive en {@code neo.properties}, como el de {@link DraftRun}:
 * {@code season.<id>.*}, el indice en {@code seasons}, y el evento sabe de que
 * temporada es por {@code draft.<evento>.season}. Tus resultados se apuntan
 * aqui partida a partida ({@link #onGame}, desde {@code DraftRun.record}), asi
 * que la temporada no depende de que el evento siga existiendo: si borras un
 * draft a medias, las partidas que no jugaste cuentan como derrotas y se puede
 * seguir con el siguiente.
 *
 * <p>Java puro y sin API que Android no tenga en la 26: la usan el escritorio
 * y Android.
 */
public final class DraftSeason {

    /** Cuantos drafts puede tener una temporada. */
    public static final int[] LENGTHS = {3, 5, 7};

    /** La de fabrica: la del que lo pidio. */
    public static final int DEFAULT_LENGTH = 5;

    /** El producto "todas las cartas de Forge". */
    public static final String SPEC_ALL = "all";

    private static final String INDEX = "seasons";
    private static final String MADE = "seasons.made";

    private final String id;

    private DraftSeason(final String id) {
        this.id = id;
    }

    // ------------------------------------------------------------------
    //  Encontrarlas
    // ------------------------------------------------------------------

    /** Todas las temporadas guardadas, la mas nueva primero. */
    public static List<DraftSeason> all() {
        final List<DraftSeason> out = new ArrayList<>();
        for (final String id : split(NeoSettings.get(INDEX, null))) {
            final DraftSeason s = new DraftSeason(id);
            if (s.exists()) {
                out.add(s);
            }
        }
        Collections.reverse(out);
        return out;
    }

    /** La temporada a la que pertenece ese draft, o null. */
    public static DraftSeason ofEvent(final String eventName) {
        if (eventName == null) {
            return null;
        }
        final String id = NeoSettings.get(linkKey(eventName), null);
        if (id == null) {
            return null;
        }
        final DraftSeason s = new DraftSeason(id);
        return s.exists() && s.events().contains(eventName) ? s : null;
    }

    public static DraftSeason byId(final String id) {
        if (id == null) {
            return null;
        }
        final DraftSeason s = new DraftSeason(id);
        return s.exists() ? s : null;
    }

    public String id() {
        return id;
    }

    private boolean exists() {
        return NeoSettings.get(key("spec"), null) != null;
    }

    // ------------------------------------------------------------------
    //  Lo que se guarda
    // ------------------------------------------------------------------

    /** "Temporada 3". */
    public String label() {
        return NeoText.get("season.name", NeoSettings.getInt(key("number"), 1));
    }

    /** Cuantos drafts tiene la temporada. */
    public int total() {
        return Math.max(1, NeoSettings.getInt(key("total"), DEFAULT_LENGTH));
    }

    /** De que son los sobres: ver {@link #specOf}. */
    public String spec() {
        return NeoSettings.get(key("spec"), SPEC_ALL);
    }

    /** "Bloomburrow (BLB)", o el cubo, o la mezcla: lo que se draftea. */
    public String productName() {
        return NeoSettings.get(key("product"), "");
    }

    /** Los siete rivales, los del primer draft. */
    public List<DraftSeats.Seat> seats() {
        return DraftSeats.parse(NeoSettings.get(key("seats"), null));
    }

    /** Los drafts de la temporada, en orden (nombres de evento). */
    public List<String> events() {
        final List<String> out = new ArrayList<>();
        for (final String e : split(NeoSettings.get(key("events"), null))) {
            out.add(decode(e));
        }
        return out;
    }

    /** El numero (desde 1) de ese draft en la temporada, o 0 si no es de ella. */
    public int draftNumber(final String eventName) {
        return events().indexOf(eventName) + 1;
    }

    /** El draft que se esta jugando (el ultimo empezado), o null. */
    public String currentEvent() {
        final List<String> e = events();
        return e.isEmpty() ? null : e.get(e.size() - 1);
    }

    // ------------------------------------------------------------------
    //  Como va
    // ------------------------------------------------------------------

    /** Si el draft numero {@code k} (desde 0) ya no tiene partidas por jugar. */
    private boolean draftDone(final int k, final List<String> events) {
        if (k < 0 || k >= events.size()) {
            return false;
        }
        final int n = bots(k);
        return youResults(k).length() >= n || !eventExists(events.get(k));
    }

    /** Si el draft que se esta jugando ya ha terminado su tanda. */
    public boolean currentDone() {
        final List<String> e = events();
        return e.isEmpty() || draftDone(e.size() - 1, e);
    }

    /** Si ya se jugaron todos los drafts. */
    public boolean isOver() {
        return events().size() >= total() && currentDone();
    }

    /** Si toca abrir el siguiente draft. */
    public boolean canStartNext() {
        return !isOver() && events().size() < total() && currentDone();
    }

    /** Cuantos drafts se han empezado. */
    public int started() {
        return events().size();
    }

    // ------------------------------------------------------------------
    //  La clasificacion
    // ------------------------------------------------------------------

    /** Una fila de la clasificacion. */
    public static final class Standing {
        /** null para ti. */
        public final DraftSeats.Seat seat;
        /** El rival (desde 0), o -1 para ti. */
        public final int bot;
        public final String name;
        public final int wins;
        public final int losses;
        /** Las del draft que se esta jugando. */
        public final int draftWins;
        public final int draftLosses;
        /** 1 el primero; los empatados comparten puesto. */
        public int position;
        /**
         * Como te fue contra el EN EL DRAFT EN CURSO: 1 le ganaste, -1 te gano, 0
         * todavia no habeis jugado (Discord, 22-12-2026: <i>"I cannot remember who i
         * played already in a draft and whether i beat or lost to their deck"</i>).
         */
        public int versusYou;

        Standing(final DraftSeats.Seat seat, final int bot, final String name, final int wins,
                 final int losses, final int draftWins, final int draftLosses) {
            this.seat = seat;
            this.bot = bot;
            this.name = name;
            this.wins = wins;
            this.losses = losses;
            this.draftWins = draftWins;
            this.draftLosses = draftLosses;
        }

        public boolean isYou() {
            return bot < 0;
        }

        /**
         * Como se escribe en la tabla: "Ana (tu)", o solo "Tu" si no te has
         * puesto nombre (con el "You" de fabrica salia "You (you)").
         */
        public String shown() {
            if (!isYou()) {
                return name;
            }
            return name == null || name.isBlank() ? NeoText.get("season.youAlone") : NeoText.get("season.you", name);
        }

        /**
         * Si va primero DE VERDAD: a 0-0 todos comparten el puesto 1, y marcar
         * a los ocho como lideres (y poner la estrella al rival) era mentir.
         */
        public boolean leads() {
            return position == 1 && wins + losses > 0;
        }

        /** Si ya ha jugado algo en la temporada: sin partidas, su puesto no dice nada. */
        public boolean played() {
            return wins + losses > 0;
        }
    }

    /**
     * La clasificacion de la temporada: tu y los siete, con todo lo jugado
     * (lo tuyo y lo destapado de los demas), del primero al ultimo.
     *
     * @param you tu nombre, para tu fila
     */
    public List<Standing> standings(final String you) {
        final List<DraftSeats.Seat> seats = seats();
        final int n = seats.size();
        final List<Played> drafts = new ArrayList<>();
        final List<String> events = events();
        for (int k = 0; k < events.size(); k++) {
            final int bots = Math.min(n, bots(k));
            final String real = youResults(k);
            String mine = real;
            if (!eventExists(events.get(k))) {
                // Un draft borrado a medias: lo que no jugaste, perdido.
                final StringBuilder sb = new StringBuilder(mine);
                while (sb.length() < bots) {
                    sb.append('L');
                }
                mine = sb.toString();
            }
            drafts.add(new Played(id + "/" + k, powers(k), mine, real));
        }
        return table(seats, drafts, you);
    }

    /** Un draft jugado: la semilla de sus empates, la fuerza de cada rival y tus resultados. */
    private static final class Played {
        private final String seed;
        private final double[] power;
        /** Los que cuentan, y los que jugaste de verdad. */
        private final String mine;
        private final String real;

        Played(final String seed, final double[] power, final String mine, final String real) {
            this.seed = seed;
            this.power = power;
            this.mine = mine;
            this.real = real;
        }
    }

    /**
     * La clasificacion de UN draft sin temporada, con las mismas cuentas: ver
     * {@link DraftRun#standings}.
     */
    static List<Standing> single(final String eventName, final List<DraftSeats.Seat> seats, final String power,
                                 final String mine, final String you) {
        return table(seats, Collections.singletonList(
                new Played("draft/" + eventName, parsePowers(power), mine, mine)), you);
    }

    private static List<Standing> table(final List<DraftSeats.Seat> seats, final List<Played> drafts, final String you) {
        final int n = seats.size();
        final int[] w = new int[n + 1];
        final int[] l = new int[n + 1];
        final int[] dw = new int[n + 1];
        final int[] dl = new int[n + 1];
        for (int k = 0; k < drafts.size(); k++) {
            final boolean current = k == drafts.size() - 1;
            final Played played = drafts.get(k);
            final int bots = Math.min(n, played.power.length);
            if (bots <= 0) {
                continue;
            }
            final String mine = played.mine;
            final int rounds = Math.min(bots, mine.length());
            for (int r = 0; r < rounds; r++) {
                final boolean won = mine.charAt(r) == 'W';
                tally(w, l, dw, dl, n, won ? n : r, won ? r : n, current);
                for (final int[] p : botPairs(r, bots)) {
                    final int winner = winnerOf(played.seed, played.power, p[0], p[1]);
                    tally(w, l, dw, dl, n, winner, winner == p[0] ? p[1] : p[0], current);
                }
            }
            if (bots % 2 == 0 && rounds >= bots) {
                // Con un numero par de rivales no hay rondas limpias: los
                // cruces entre ellos se destapan todos al acabar el draft.
                for (int a = 0; a < bots; a++) {
                    for (int b = a + 1; b < bots; b++) {
                        final int winner = winnerOf(played.seed, played.power, a, b);
                        tally(w, l, dw, dl, n, winner, winner == a ? b : a, current);
                    }
                }
            }
        }
        final List<Standing> out = new ArrayList<>();
        out.add(new Standing(null, -1, you == null || you.isBlank() ? "" : you,
                w[n], l[n], dw[n], dl[n]));
        for (int i = 0; i < n; i++) {
            final Standing s = new Standing(seats.get(i), i, seats.get(i).name, w[i], l[i], dw[i], dl[i]);
            final String real = drafts.isEmpty() ? "" : drafts.get(drafts.size() - 1).real;
            s.versusYou = i >= real.length() ? 0 : real.charAt(i) == 'W' ? 1 : -1;
            out.add(s);
        }
        // Mas victorias arriba; con las mismas, menos derrotas (un draft
        // borrado deja huecos). Empate: mismo puesto, y tu primero de los
        // empatados solo por estar en la lista antes (el orden es estable).
        out.sort((a, b) -> a.wins != b.wins ? Integer.compare(b.wins, a.wins)
                : Integer.compare(a.losses, b.losses));
        for (int i = 0; i < out.size(); i++) {
            final Standing s = out.get(i);
            final Standing prev = i == 0 ? null : out.get(i - 1);
            s.position = prev != null && prev.wins == s.wins && prev.losses == s.losses
                    ? prev.position : i + 1;
        }
        return out;
    }

    /** La fila de ese rival (desde 0), o null. */
    public Standing standingOf(final int bot, final String you) {
        for (final Standing s : standings(you)) {
            if (s.bot == bot) {
                return s;
            }
        }
        return null;
    }

    /** Los primeros: el campeon, o los empatados en cabeza. */
    public List<Standing> leaders(final String you) {
        final List<Standing> out = new ArrayList<>();
        for (final Standing s : standings(you)) {
            if (s.position == 1) {
                out.add(s);
            }
        }
        return out;
    }

    private static void tally(final int[] w, final int[] l, final int[] dw, final int[] dl, final int n,
                              final int winner, final int loser, final boolean current) {
        if (winner < 0 || winner > n || loser < 0 || loser > n) {
            return;
        }
        w[winner]++;
        l[loser]++;
        if (current) {
            dw[winner]++;
            dl[loser]++;
        }
    }

    /**
     * Los cruces entre rivales de la ronda {@code r}, con {@code n} rivales: el
     * metodo del circulo con tu sitio fijo. Tu juegas contra el {@code r} (el
     * de la tanda); los demas, en parejas {@code (r+j, r-j)}. Con siete rivales
     * son tres partidas por ronda y en siete rondas se cruzan todos una vez.
     * Con un numero par no cuadra, y entonces no hay cruces por ronda (los
     * destapa {@link #standings} al acabar el draft).
     */
    static List<int[]> botPairs(final int r, final int n) {
        final List<int[]> out = new ArrayList<>();
        if (n < 3 || n % 2 == 0) {
            return out;
        }
        for (int j = 1; j <= (n - 1) / 2; j++) {
            out.add(new int[] {Math.floorMod(r + j, n), Math.floorMod(r - j, n)});
        }
        return out;
    }

    /**
     * Quien gana entre los rivales {@code a} y {@code b} en el draft {@code k}:
     * el de mazo mas fuerte. Si empatan (sin valoraciones de Forge para ese
     * producto, o dos mazos iguales), una moneda <b>fija</b>, la misma cada vez
     * que se mira: si no, la clasificacion cambiaria al repintarla.
     */
    int botWinner(final int k, final int a, final int b) {
        return winnerOf(id + "/" + k, powers(k), a, b);
    }

    private static int winnerOf(final String seed, final double[] power, final int a, final int b) {
        final double pa = a < power.length ? power[a] : 0;
        final double pb = b < power.length ? power[b] : 0;
        if (Math.abs(pa - pb) > 1e-9) {
            return pa > pb ? a : b;
        }
        final int lo = Math.min(a, b);
        final int hi = Math.max(a, b);
        return ((seed + "/" + lo + "/" + hi).hashCode() & 1) == 0 ? lo : hi;
    }

    /** Cuantos rivales tiene el draft {@code k}. */
    private int bots(final int k) {
        return powers(k).length;
    }

    private double[] powers(final int k) {
        return parsePowers(NeoSettings.get(key("d" + k + ".power"), null));
    }

    private static double[] parsePowers(final String saved) {
        final List<String> raw = split(saved);
        final double[] out = new double[raw.size()];
        for (int i = 0; i < out.length; i++) {
            try {
                out[i] = Double.parseDouble(raw.get(i));
            } catch (final NumberFormatException e) {
                out[i] = 0;
            }
        }
        return out;
    }

    private String youResults(final int k) {
        return NeoSettings.get(key("d" + k + ".you"), "");
    }

    /** Tus resultados del draft {@code k}, "WLW...", en el orden de la tanda. */
    public String yourResults(final String eventName) {
        final int k = events().indexOf(eventName);
        return k < 0 ? "" : youResults(k);
    }

    private static boolean eventExists(final String eventName) {
        for (final forge.deck.DeckGroup g : DraftRun.Kind.DRAFT.storage()) {
            if (g.getName().equals(eventName)) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------
    //  Apuntar
    // ------------------------------------------------------------------

    /**
     * Una partida de la tanda de ese draft, ganada o perdida. Lo llama
     * {@code DraftRun.record}, que es por donde pasan las del escritorio y las
     * de Android. Si el draft no es de una temporada, no hace nada.
     */
    public static void onGame(final String eventName, final boolean won) {
        final DraftSeason s = ofEvent(eventName);
        if (s == null) {
            return;
        }
        final int k = s.events().indexOf(eventName);
        if (k < 0) {
            return;
        }
        final String now = s.youResults(k);
        if (now.length() >= s.bots(k)) {
            return;
        }
        NeoSettings.set(s.key("d" + k + ".you"), now + (won ? 'W' : 'L'));
        NeoSettings.save();
    }

    /**
     * Lo que queda pendiente entre empezar un draft de temporada y guardarlo:
     * una temporada nueva (producto y largo) o la siguiente de una que ya
     * existe. Lo guarda quien abre los sobres y lo cobra al guardar el draft
     * ({@link #attach}).
     */
    public static final class Pending {
        private final String spec;
        private final String product;
        private final int total;
        private final DraftSeason season;

        private Pending(final String spec, final String product, final int total, final DraftSeason season) {
            this.spec = spec;
            this.product = product;
            this.total = total;
            this.season = season;
        }

        /** Una temporada nueva de {@code total} drafts de ese producto. */
        public static Pending newSeason(final String spec, final String product, final int total) {
            return spec == null || total <= 0 ? null : new Pending(spec, product, total, null);
        }

        /** El siguiente draft de esa temporada. */
        public static Pending next(final DraftSeason season) {
            return season == null ? null : new Pending(null, null, 0, season);
        }

        /** El nombre que se le propone al draft: "Temporada 2 · Draft 3". */
        public String suggestedName() {
            final int number = season != null
                    ? NeoSettings.getInt(season.key("number"), 1)
                    : NeoSettings.getInt(MADE, 0) + 1;
            final int draft = season != null ? season.started() + 1 : 1;
            return NeoText.get("season.draftName", number, draft);
        }

        /**
         * El draft ya esta guardado con ese nombre: se mete en la temporada
         * (creandola si es la primera) y se mide la fuerza de los rivales.
         *
         * @return la temporada, o null si algo no cuadra (el draft sigue
         *         siendo un draft normal)
         */
        public DraftSeason attach(final String eventName, final NeoDraft draft) {
            try {
                final DraftSeason s = season != null ? season : create(spec, product, total, draft);
                if (s == null) {
                    return null;
                }
                s.addEvent(eventName);
                return s;
            } catch (final RuntimeException e) {
                System.err.println("[temporada] no se ha podido apuntar el draft: " + e);
                return null;
            }
        }
    }

    private static DraftSeason create(final String spec, final String product, final int total,
                                      final NeoDraft first) {
        final List<DraftSeats.Seat> seats = first == null ? null : first.seats();
        if (seats == null || seats.isEmpty()) {
            return null;
        }
        final int number = NeoSettings.getInt(MADE, 0) + 1;
        String id = "s" + System.currentTimeMillis();
        while (NeoSettings.get("season." + id + ".spec", null) != null) {
            id = id + "x";
        }
        final DraftSeason s = new DraftSeason(id);
        NeoSettings.setInt(MADE, number);
        NeoSettings.setInt(s.key("number"), number);
        NeoSettings.setInt(s.key("total"), total);
        NeoSettings.set(s.key("spec"), spec);
        NeoSettings.set(s.key("product"), product == null ? "" : product);
        NeoSettings.set(s.key("seats"), DraftSeats.serialize(seats));
        final List<String> index = new ArrayList<>(split(NeoSettings.get(INDEX, null)));
        index.add(id);
        NeoSettings.set(INDEX, String.join(",", index));
        NeoSettings.save();
        return s;
    }

    private void addEvent(final String eventName) {
        final List<String> raw = new ArrayList<>(split(NeoSettings.get(key("events"), null)));
        final int k = raw.size();
        raw.add(encode(eventName));
        NeoSettings.set(key("events"), String.join(",", raw));
        NeoSettings.set(linkKey(eventName), id);
        NeoSettings.set(key("d" + k + ".power"), measure(DraftRun.of(eventName).opponents()));
        NeoSettings.set(key("d" + k + ".you"), "");
        NeoSettings.save();
    }

    /**
     * La fuerza de cada mazo rival, en su orden: la nota de mazo de Forge
     * ({@code getDeckDraftValue}, mas es mejor). Si a alguno le falta (un cubo
     * o una expansion sin valoraciones), se mide a todos con la nota media de
     * sus cartas ({@link DraftRank}); y si tampoco, cero para todos y decide la
     * moneda fija de {@link #botWinner}. Medir a unos con una vara y a otros
     * con otra no seria justo.
     */
    static String measure(final List<Deck> decks) {
        final double[] scores = new double[decks.size()];
        boolean allForge = !decks.isEmpty();
        for (int i = 0; i < decks.size(); i++) {
            double v = 0;
            try {
                v = forge.gamemodes.limited.LimitedDeckEvaluator.getDeckDraftValue(decks.get(i));
            } catch (final RuntimeException e) {
                v = 0;
            }
            scores[i] = v;
            if (!(v > 0)) {
                allForge = false;
            }
        }
        final List<String> out = new ArrayList<>();
        for (int i = 0; i < decks.size(); i++) {
            final double v = allForge ? scores[i] : averageRank(decks.get(i));
            out.add(String.format(Locale.ROOT, "%.6f", v));
        }
        return String.join(",", out);
    }

    private static double averageRank(final Deck deck) {
        if (deck == null) {
            return 0;
        }
        double sum = 0;
        int count = 0;
        for (final java.util.Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            final Integer r = DraftRank.of(e.getKey());
            if (r != null) {
                sum += r * (double) e.getValue();
                count += e.getValue();
            }
        }
        return count == 0 ? 0 : sum / count;
    }

    // ------------------------------------------------------------------
    //  Abrir el siguiente
    // ------------------------------------------------------------------

    /** El producto de una expansion. */
    public static String specOf(final CardEdition edition) {
        return edition == null ? SPEC_ALL : "set:" + edition.getCode();
    }

    /** El producto de una mezcla (o un bloque). */
    public static String specOf(final PackMix mix) {
        if (mix == null || mix.isEmpty()) {
            return SPEC_ALL;
        }
        final String codes = String.join(",", mix.codes());
        return "mix:" + codes + (mix.block() == null ? "" : ";" + encode(mix.block().getName()));
    }

    /** Delante de un producto que se draftea como Commander ({@link CommanderSetDraft}). */
    static final String COMMANDER = "cmd:";

    /**
     * El mismo producto, como Commander Draft. Commander Legends y compania ya lo
     * son sin pedirlo, y un cubo lo lleva en sus opciones: esos se quedan igual.
     */
    public static String commander(final String spec) {
        final String s = spec == null ? SPEC_ALL : spec;
        if (isCommander(s) || s.startsWith("cube:")) {
            return s;
        }
        final PackMix mix = s.startsWith("mix:") ? mixOf(s) : null;
        final List<CardEdition> sets = new ArrayList<>();
        if (s.startsWith("set:")) {
            sets.add(FModel.getMagicDb().getEditions().get(s.substring(4)));
        } else if (mix != null) {
            for (final java.util.Map.Entry<CardEdition, Integer> e : mix.entries()) {
                sets.add(e.getKey());
            }
        }
        boolean already = !sets.isEmpty();
        for (final CardEdition e : sets) {
            already &= CommanderDraft.isNative(e);
        }
        return already ? s : COMMANDER + s;
    }

    static boolean isCommander(final String spec) {
        return spec != null && spec.startsWith(COMMANDER);
    }

    /** El producto a secas: de que son los sobres. */
    static String product(final String spec) {
        return isCommander(spec) ? spec.substring(COMMANDER.length()) : spec;
    }

    /** El producto de un cubo. */
    public static String specOfCube(final String cubeName, final CubeOptions options) {
        return "cube:" + options.flags() + ":" + encode(cubeName);
    }

    /**
     * Abre los sobres del siguiente draft: el mismo producto y los mismos
     * rivales en los mismos asientos. Null si no toca o si el motor no ha
     * podido abrirlos (un cubo que ya no esta, una expansion desaparecida).
     */
    public NeoDraft startNext() {
        if (!canStartNext()) {
            return null;
        }
        final NeoDraft d = startDraft(spec());
        if (d != null) {
            d.useSeats(seats());
        }
        return d;
    }

    /** Los nombres de un producto guardado, o vacio si es de todas las cartas. */
    static String nameOf(final String full) {
        final String spec = product(full);
        if (spec.startsWith("cube:")) {
            return decode(spec.substring(5).split(":", 2)[1]);
        }
        if (spec.startsWith("set:")) {
            final CardEdition ed = FModel.getMagicDb().getEditions().get(spec.substring(4));
            return ed == null ? "" : ed.getName() + " (" + ed.getCode() + ")";
        }
        final PackMix mix = spec.startsWith("mix:") ? mixOf(spec) : null;
        return mix == null ? "" : NeoDraft.nameOf(mix);
    }

    static NeoDraft startDraft(final String spec) {
        return startDraft(spec, DraftSeed.fresh());
    }

    /** La mezcla que dice un producto guardado ("mix:DOM,DOM,M19;Bloque"), o null si falta una expansion. */
    static PackMix mixOf(final String spec) {
        final String body = spec.substring(4);
        final int semi = body.indexOf(';');
        final String block = semi < 0 ? null : decode(body.substring(semi + 1));
        final PackMix mix = new PackMix();
        for (final String code : split(semi < 0 ? body : body.substring(0, semi))) {
            final CardEdition ed = FModel.getMagicDb().getEditions().get(code);
            if (ed == null) {
                return null;
            }
            mix.add(ed);
        }
        if (block != null) {
            for (final forge.model.CardBlock b : PackMix.blocks()) {
                if (block.equals(b.getName())) {
                    mix.setBlock(b);
                    break;
                }
            }
        }
        return mix;
    }

    /** Lo mismo con esa semilla: el draft de un codigo ({@link DraftSeed}). */
    static NeoDraft startDraft(final String spec, final long seed) {
        try {
            if (isCommander(spec)) {
                return NeoDraft.startCommander(product(spec), seed);
            }
            if (spec == null || SPEC_ALL.equals(spec)) {
                return NeoDraft.start(forge.gamemodes.limited.LimitedPoolType.Full, seed);
            }
            if (spec.startsWith("set:")) {
                final CardEdition ed = FModel.getMagicDb().getEditions().get(spec.substring(4));
                return ed == null ? null : NeoDraft.start(ed, seed);
            }
            if (spec.startsWith("mix:")) {
                return NeoDraft.start(mixOf(spec), seed);
            }
            if (spec.startsWith("cube:")) {
                final String body = spec.substring(5);
                final int colon = body.indexOf(':');
                return colon < 0 ? null : NeoDraft.startCube(decode(body.substring(colon + 1)),
                        CubeOptions.fromFlags(body.substring(0, colon)), seed);
            }
        } catch (final RuntimeException e) {
            System.err.println("[temporada] no se han podido abrir los sobres de " + spec + ": " + e);
        }
        return null;
    }

    // ------------------------------------------------------------------
    //  Borrar
    // ------------------------------------------------------------------

    /**
     * Borra la temporada. Los drafts se quedan, como drafts normales: son tus
     * mazos y tus pools, y eso no se tira por cerrar una clasificacion.
     */
    public void delete() {
        final List<String> events = events();
        for (int k = 0; k < events.size(); k++) {
            NeoSettings.set(key("d" + k + ".power"), null);
            NeoSettings.set(key("d" + k + ".you"), null);
            if (id.equals(NeoSettings.get(linkKey(events.get(k)), null))) {
                NeoSettings.set(linkKey(events.get(k)), null);
            }
        }
        for (final String f : new String[] {"number", "total", "spec", "product", "seats", "events"}) {
            NeoSettings.set(key(f), null);
        }
        final List<String> index = new ArrayList<>(split(NeoSettings.get(INDEX, null)));
        index.remove(id);
        NeoSettings.set(INDEX, index.isEmpty() ? null : String.join(",", index));
        NeoSettings.save();
    }

    // ------------------------------------------------------------------

    private String key(final String field) {
        return "season." + id + "." + field;
    }

    static String linkKey(final String eventName) {
        return "draft." + eventName + ".season";
    }

    private static List<String> split(final String raw) {
        final List<String> out = new ArrayList<>();
        if (raw == null || raw.isEmpty()) {
            return out;
        }
        for (final String s : raw.split(",")) {
            if (!s.isEmpty()) {
                out.add(s);
            }
        }
        return out;
    }

    static String encode(final String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (final java.io.UnsupportedEncodingException e) {
            return s;
        }
    }

    static String decode(final String s) {
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (final java.io.UnsupportedEncodingException | IllegalArgumentException e) {
            return s;
        }
    }
}
