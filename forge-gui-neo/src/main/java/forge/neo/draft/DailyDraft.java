package forge.neo.draft;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;

import forge.card.CardDb;
import forge.card.CardEdition;
import forge.card.CardRarity;
import forge.gamemodes.limited.CardRanker;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.NeoSettings;
import forge.neo.NeoText;
import forge.neo.ascent.AscentSeed;

/**
 * <b>El draft del dia</b> (Ana, 28-12-2026: <i>"que sea otra pestanyita de reto
 * diario, para todos el mismo, una expansion"</i>): la expansion y los sobres salen
 * de la fecha en UTC, sin internet, como {@link AscentSeed#daily}.
 *
 * <p>Un codigo pegado lleva una huella y avisa si los sobres son otros; aqui no hay
 * con que comparar, asi que <b>nada del jugador puede cambiarlos</b>: no pasa por las
 * cartas creadas ({@code NeoDraft.mixMine}) y se abre sin sus cartas excluidas. Lo que
 * si los cambia es otra version, igual que en Ascenso.
 *
 * <p>Cuenta el <b>primer</b> draft que se termina de elegir ese dia; se puede repetir,
 * pero la imagen lo dice. No es un antitrampas: no hay clasificacion con nadie.
 *
 * <p>Sin JavaFX: lo usa tambien Android.
 */
public final class DailyDraft {

    /**
     * Las expansiones que pueden tocar, escritas a mano: la lista del motor crece con cada
     * actualizacion y mezcla las que no dan un draft normal. Fuera: Commander Legends y
     * Commander Masters (60 cartas), Conspiracy (sobres que nadie puede coger), las de
     * broma, Alchemy, las de sobres de menos de quince cartas y las de iniciacion.
     */
    static final String SETS = "LEA ICE LEG MIR VIS WTH TMP STH EXO USG ULG UDS MMQ NMS PCY INV PLS APC ODY TOR JUD "
            + "ONS LGN SCG 8ED MRD DST 5DN CHK BOK SOK 9ED RAV GPT DIS CSP TSP PLC FUT 10E LRW MOR SHM EVE ALA CFX "
            + "ARB M10 ZEN WWK ROE M11 SOM MBS NPH M12 ISD DKA AVR M13 RTR GTC DGM MMA M14 THS BNG JOU VMA M15 KTK "
            + "FRF DTK TPR MM2 ORI BFZ OGW SOI EMA EMN KLD AER MM3 AKH HOU XLN IMA RIX A25 DOM M19 GRN UMA RNA WAR "
            + "MH1 M20 ELD THB IKO M21 AKR ZNR KLR KHM TSR STX MH2 AFR MID VOW NEO SNC DMU BRO DMR ONE SIR MOM LTR "
            + "WOE LCI RVR MKM OTJ MH3 BLB DSK FDN PIO INR DFT TDM FIN EOE SPM TLA ECL TMT SOS MSH HOB FRA TRK";

    /** "dia|evento|resultado" del ultimo primer intento. Fuera de las claves del evento: borrarlo no lo olvida. */
    private static final String KEY = "draftDaily";
    private static final String STREAK = KEY + ".streak";

    private DailyDraft() {
    }

    // ------------------------------------------------------------------
    //  Que toca
    // ------------------------------------------------------------------

    /** El dia del reto, el mismo en todo el mundo. */
    public static LocalDate today() {
        return AscentSeed.today();
    }

    /** La expansion de ese dia: se dan todas una vez, en otro orden cada vuelta. */
    static String codeOf(final LocalDate day) {
        final List<String> sets = new ArrayList<>(List.of(SETS.split(" ")));
        final long n = day.toEpochDay();
        final long lap = Math.floorDiv(n, sets.size());
        Collections.shuffle(sets, new Random(AscentSeed.fnv64("NeoForge daily draft lap " + lap)));
        return sets.get((int) Math.floorMod(n, sets.size()));
    }

    /** Null si este Neo Forge no la tiene. */
    public static CardEdition edition(final LocalDate day) {
        return FModel.getMagicDb().getEditions().get(codeOf(day));
    }

    /**
     * Unas cartas de esa expansion para presentarla: sus raras y miticas mejor valoradas,
     * sin mirar los sobres (seria contar lo que sale).
     */
    public static List<PaperCard> showcase(final CardEdition edition, final int howMany) {
        final List<PaperCard> all = new ArrayList<>();
        if (edition == null) {
            return all;
        }
        final java.util.Set<String> names = new java.util.HashSet<>();
        for (final PaperCard c : FModel.getMagicDb().getCommonCards().getAllCards(edition)) {
            if ((c.getRarity() == CardRarity.MythicRare || c.getRarity() == CardRarity.Rare)
                    && !c.getRules().getType().isLand() && names.add(c.getName())) {
                all.add(c);
            }
        }
        all.sort(java.util.Comparator.comparingDouble((PaperCard c) -> -CardRanker.getRawScore(c))
                .thenComparing(PaperCard::getName));
        return new ArrayList<>(all.subList(0, Math.min(howMany, all.size())));
    }

    static long seedOf(final LocalDate day) {
        // Dos veces: el FNV de dos dias seguidos comparte los bits altos, y los codigos se parecian.
        return DraftSeed.clip(new Random(AscentSeed.fnv64("NeoForge daily draft " + day)).nextLong());
    }

    /** Abre los sobres de ese dia, o null si no se puede. */
    public static NeoDraft start(final LocalDate day) {
        final CardEdition edition = edition(day);
        if (edition == null) {
            return null;
        }
        final NeoDraft draft = CardDb.withExclusionsLifted(
                () -> DraftSeason.startDraft("set:" + edition.getCode(), seedOf(day)));
        if (draft != null) {
            draft.setDaily(day);
            // Y los mismos nombres (y con ellos, las caras) para todos: sin tus vecinos
            // ni el azar de siempre. El paso -1 no lo usa ningun sobre.
            draft.useSeats(DraftSeed.with(seedOf(day), -1, () -> DraftSeats.strangers(draft.seats().size())));
        }
        return draft;
    }

    // ------------------------------------------------------------------
    //  Como vas
    // ------------------------------------------------------------------

    /** Lo que has hecho con el de un dia. */
    public static final class Status {
        /** El draft que cuenta, o null si aun no lo has drafteado o lo has borrado. */
        public final String event;
        /** Si ya has terminado de elegir: el siguiente no cuenta. */
        public final boolean drafted;
        /** "5-2" al acabar todas las partidas; null si no. */
        public final String result;

        private Status(final String event, final boolean drafted, final String result) {
            this.event = event;
            this.drafted = drafted;
            this.result = result;
        }
    }

    public static Status status(final LocalDate day) {
        final String[] p = first();
        if (p == null || !p[0].equals(String.valueOf(day.toEpochDay()))) {
            return new Status(null, false, null);
        }
        return new Status(exists(p[1]) ? p[1] : null, true, p[2].isEmpty() ? null : p[2]);
    }

    /** {dia, evento, resultado}, o null. */
    private static String[] first() {
        final String[] p = NeoSettings.get(KEY, "").split("\\|", -1);
        return p.length == 3 ? p : null;
    }

    private static boolean exists(final String event) {
        for (final forge.deck.DeckGroup g : DraftRun.Kind.DRAFT.storage()) {
            if (g.getName().equals(event)) {
                return true;
            }
        }
        return false;
    }

    /** El nombre con que se guarda. En ASCII y con la fecha: es una carpeta. */
    public static String eventName(final LocalDate day) {
        final String base = "Daily " + day;
        String name = base;
        for (int i = 2; exists(name); i++) {
            name = base + " (" + i + ")";
        }
        return name;
    }

    /** Se ha guardado el draft de ese dia: si es el primero, es el que cuenta. */
    static void saved(final String event, final LocalDate day) {
        final String id = String.valueOf(day.toEpochDay());
        final String[] p = first();
        final boolean counts = p == null || !p[0].equals(id) || p[1].equals(event);
        DraftRun.saveDaily(event, id + "|" + (counts ? "1" : "2"));
        if (counts) {
            NeoSettings.set(KEY, id + "|" + event + "|");
            markDone(day);
            NeoSettings.save();
        }
    }

    /** Ha acabado la primera tanda de ese draft: repetirla ya no cambia el resultado. */
    static void finished(final DraftRun run) {
        final String[] p = first();
        if (p != null && p[1].equals(run.getName()) && p[2].isEmpty()) {
            NeoSettings.set(KEY, p[0] + "|" + p[1] + "|" + run.getWins() + "-" + run.getLosses());
            NeoSettings.save();
        }
    }

    // ------------------------------------------------------------------
    //  La racha: dias seguidos terminando de elegir. Con las partidas no,
    //  que son siete y pocas veces caben en un dia.
    // ------------------------------------------------------------------

    /** {ultimo dia, racha, mejor}. */
    private static long[] readStreak() {
        final String[] p = NeoSettings.get(STREAK, "").split("\\|");
        try {
            return new long[] {Long.parseLong(p[0]), Long.parseLong(p[1]), Long.parseLong(p[2])};
        } catch (final RuntimeException e) {
            return new long[] {-1L, 0L, 0L};
        }
    }

    private static void markDone(final LocalDate day) {
        final long[] st = readStreak();
        final long id = day.toEpochDay();
        if (st[0] >= id) {
            return;
        }
        final long now = st[0] == id - 1 ? st[1] + 1 : 1;
        NeoSettings.set(STREAK, id + "|" + now + "|" + Math.max(st[2], now));
    }

    /** Los dias seguidos que llevas, o 0 si se rompio. */
    public static int streak(final LocalDate today) {
        final long[] st = readStreak();
        final long now = today.toEpochDay();
        return st[0] == now || st[0] == now - 1 ? (int) st[1] : 0;
    }

    public static int bestStreak() {
        return (int) readStreak()[2];
    }

    /** "28 dic 2026", en el idioma de la interfaz. */
    public static String dateText(final LocalDate day) {
        return java.time.format.DateTimeFormatter.ofLocalizedDate(java.time.format.FormatStyle.MEDIUM)
                .withLocale(locale()).format(day);
    }

    private static java.util.Locale locale() {
        try {
            return java.util.Locale.forLanguageTag(forge.neo.NeoLanguage.current());
        } catch (final RuntimeException e) {
            return java.util.Locale.getDefault();
        }
    }

    /** "Reto diario · 28 dic 2026"; el titulo del evento en las dos interfaces. */
    static String title(final LocalDate day, final boolean counts) {
        return NeoText.get(counts ? "draft.daily.event" : "draft.daily.event.again", dateText(day));
    }

    /** "Nuevo reto en 14 h 3 min, a las 02:00." */
    public static String countdown() {
        final java.time.Instant now = java.time.Instant.now();
        final java.time.Instant next = AscentSeed.nextDaily(now);
        final int[] left = AscentSeed.timeLeft(now, next);
        final String span = left[0] > 0 ? NeoText.get("ascent.seed.left.dh", left[0], left[1])
                : left[1] > 0 ? NeoText.get("ascent.seed.left.hm", left[1], left[2])
                : NeoText.get("ascent.seed.left.m", left[2]);
        return NeoText.get("ascent.seed.next.at", span, next.atZone(java.time.ZoneId.systemDefault()).toLocalTime()
                .format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")));
    }

    /** "Racha: 5 dias seguidos", o "" si no hay. */
    public static String streakText(final LocalDate today) {
        final int n = streak(today);
        return n <= 0 ? "" : n == 1 ? NeoText.get("ascent.challenge.streak.day1")
                : NeoText.get("ascent.challenge.streak.days", n);
    }
}
