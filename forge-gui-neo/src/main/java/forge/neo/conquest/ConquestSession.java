package forge.neo.conquest;

import forge.deck.Deck;
import forge.card.CardRarity;
import forge.card.ColorSet;
import forge.gamemodes.planarconquest.ConquestAether;
import forge.gamemodes.planarconquest.ConquestCommander;
import forge.gamemodes.planarconquest.ConquestController;
import forge.gamemodes.planarconquest.ConquestData;
import forge.gamemodes.planarconquest.ConquestEvent;
import forge.gamemodes.planarconquest.ConquestLocation;
import forge.gamemodes.planarconquest.ConquestPlane;
import forge.gamemodes.planarconquest.ConquestPlaneData;
import forge.gamemodes.planarconquest.ConquestPreferences.CQPref;
import forge.gamemodes.planarconquest.ConquestRegion;
import forge.gamemodes.planarconquest.ConquestUtil;
import forge.gamemodes.quest.QuestUtil;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgeConstants;
import forge.model.FModel;
import forge.neo.NeoText;
import forge.util.FileUtil;
import java.io.File;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * Planar Conquest sin pantallas: todo lo que las nuestras le piden al modo de
 * Forge ({@code forge.gamemodes.planarconquest}), que pone las reglas, los
 * planos, los premios y el guardado. Sin JavaFX: lo usa tambien Android.
 *
 * <p>Es el mismo papel que hace {@code ConquestGame} en la web de Forge, y sigue
 * sus pasos (que se puede pisar, que save se puede leer, como se pide un pull).
 *
 * <p><b>Nada de aqui en el hilo de interfaz.</b> Cargar un plano lee sus cartas,
 * crear una conquista monta un mazo, y los planeswalkers de salida recorren
 * todas las cartas. Y <b>todo en el MISMO hilo</b>: {@code ConquestPlane} se
 * carga a trozos sin proteger, asi que dos hilos a la vez lo verian a medias.
 *
 * <p>Los metodos de Forge que abren sus propios dialogos
 * ({@code exileCards}, {@code retrieveCardsFromExile}, {@code promptForName}) no se
 * usan: hay una version de cada uno que solo contesta.
 */
public final class ConquestSession {

    private ConquestSession() {
    }

    /** Una conquista guardada, para la lista. */
    public record Save(String name, PaperCard walker, String plane, PaperCard art, boolean artBack,
                       int conquered, int events, int cards, int shards, int emblems, long savedAt) {
    }

    /** Un plano de la lista: abierto o no, y cuanto llevas. */
    public record Plane(String name, String description, PaperCard art, boolean artBack, int events,
                        int conquered, List<String> regions, boolean unlocked, boolean current) {
    }

    /** Uno de tus comandantes. */
    public record Leader(String name, PaperCard card, String origin, int wins, int losses, int cards,
                         String problem, boolean selected, boolean isNew) {
    }

    /** Lo que hay ahora mismo en el Eter con ese filtro. */
    public record Aether(ConquestAether.Filter filter, int locked, int matching, int strict,
                         int commons, int uncommons, int rares, int mythics, int cost, int shards) {
        /** Si hay algo que sacar de la rareza pedida (la misma pregunta que se hace Forge). */
        public boolean available() {
            return matching > 0 && strict > 0;
        }

        public boolean affordable() {
            return shards >= cost;
        }
    }

    // ------------------------------------------------------------------
    // Las conquistas guardadas
    // ------------------------------------------------------------------

    /** Todas las que se pueden leer, la ultima jugada primero. */
    public static List<Save> saves() {
        final List<Save> out = new ArrayList<>();
        for (final ConquestData d : ConquestController.listSaves()) {
            if (!readable(d)) {
                System.err.println("[conquest] esta conquista no se puede leer: " + d.getDirectory());
                continue;
            }
            final ConquestPlane plane = d.getCurrentPlane();
            final ConquestRegion.ArtCard art = art(plane.getRegions().get(0));
            out.add(new Save(shown(d.getName()), d.getPlaneswalker(), title(plane), art.card(), art.backFace(),
                    d.getCurrentPlaneData().getConqueredCount(), plane.getEventCount(), d.getUnlockedCardCount(),
                    d.getAEtherShards(), d.getPlaneswalkEmblems(), new File(d.getDirectory(), "data.xml").lastModified()));
        }
        out.sort(Comparator.comparingLong(Save::savedAt).reversed());
        return out;
    }

    /** Un save cortado a la mitad no tiene planos, o no tiene nada: no se puede abrir. */
    private static boolean readable(final ConquestData d) {
        return d.getPlaneswalker() != null && d.getCurrentLocation() != null && d.getCurrentPlaneData() != null
                && d.getCommanders().iterator().hasNext();
    }

    /**
     * Si la carpeta de una conquista tiene que ser ASCII: en Android, siempre.
     *
     * <p>El XML de Forge ({@code XmlUtil.saveDocument}) escribe con
     * {@code StreamResult(File)}, y el de Android toma la ruta ya codificada
     * ({@code %E7%A7%81...}) por el nombre de verdad: con una letra que no sea
     * inglesa escribe en una carpeta que no existe, el error se traga y la
     * conquista se pierde al salir. En japones, ruso o frances le pasaba al
     * nombre de fabrica. Java de escritorio si la descodifica.
     */
    static volatile boolean asciiFolders = "Dalvik".equals(System.getProperty("java.vm.name"));

    /** El nombre que se le da a Forge, que es el de la carpeta: {@code .79C1} por cada letra que no es ASCII (la {@code ~} tambien la codifica Android). */
    static String stored(final String name) {
        if (!asciiFolders || name.chars().allMatch(c -> c < 128)) {
            return name;
        }
        final StringBuilder out = new StringBuilder();
        for (final char c : name.toCharArray()) {
            if (c < 128) {
                out.append(c);
            } else {
                out.append(String.format(Locale.ROOT, ".%04X", (int) c));
            }
        }
        return out.toString();
    }

    /** Lo contrario de {@link #stored}. Un nombre no puede llevar puntos: {@code clean} los quita. */
    static String shown(final String stored) {
        final StringBuilder out = new StringBuilder();
        for (int i = 0; i < stored.length(); i++) {
            if (stored.charAt(i) == '.' && i + 5 <= stored.length()
                    && stored.substring(i + 1, i + 5).chars().allMatch(c -> Character.digit(c, 16) >= 0)) {
                out.append((char) Integer.parseInt(stored.substring(i + 1, i + 5), 16));
                i += 4;
            } else {
                out.append(stored.charAt(i));
            }
        }
        return out.toString();
    }

    private static File dir(final String name) {
        return new File(ForgeConstants.CONQUEST_SAVE_DIR, stored(name).replace(' ', '_'));
    }

    /** La conquista con ese nombre, o null si no esta o no se puede leer. */
    private static ConquestData find(final String name) {
        for (final ConquestData d : ConquestController.listSaves()) {
            if (shown(d.getName()).equals(name) && readable(d)) {
                return d;
            }
        }
        return null;
    }

    public static boolean open(final String name) {
        final ConquestData d = find(name);
        if (d == null) {
            return false;
        }
        // Traida de un PC: se leeria, pero no se podria volver a guardar.
        if (!stored(name).equals(d.getName()) && !dir(name).exists()) {
            d.rename(stored(name));
        }
        FModel.getConquest().cancelBattle();
        FModel.getConquest().load(d);
        ConquestAcquired.forget();
        ConquestAcquired.sync();
        return true;
    }

    /** Le cambia el nombre. Devuelve por que no puede, o null si ha podido. */
    public static String rename(final String name, final String to) {
        final ConquestData d = find(name);
        final String clean = clean(to);
        if (d == null || clean.equals(name)) {
            return null;
        }
        final String problem = nameProblem(clean);
        if (problem != null) {
            return problem;
        }
        d.rename(stored(clean));
        // rename() no dice si el disco se ha negado (un fichero abierto): se mira.
        return dir(clean).isDirectory() ? null : forge.neo.NeoText.get("conquest.renameFailed");
    }

    public static void delete(final String name) {
        final ConquestData saved = find(name);
        final File d = saved == null ? dir(name) : saved.getDirectory();
        if (d.isDirectory() && new File(ForgeConstants.CONQUEST_SAVE_DIR).equals(d.getParentFile())) {
            FileUtil.deleteDirectory(d);
            ConquestAcquired.forget();
        }
    }

    private static String clean(final String name) {
        final String out = QuestUtil.cleanString(name == null ? "" : name).trim();
        // La carpeta no puede pasar de 255 bytes, y cada letra no ASCII ocupa cinco.
        return out.length() > 40 ? out.substring(0, 40).trim() : out;
    }

    // ------------------------------------------------------------------
    // Una nueva
    // ------------------------------------------------------------------

    /** Los planos por los que se puede empezar. */
    public static List<Plane> startPlanes() {
        final List<Plane> out = new ArrayList<>();
        for (final ConquestPlane p : FModel.getPlanes()) {
            if (!p.isUnreachable()) {
                out.add(plane(p, null));
            }
        }
        return out;
    }

    /** Uno al azar que no sea el que ya hay (salvo que no haya otro); null si no hay ninguno. */
    public static <T> T another(final List<T> from, final T current) {
        final List<T> rest = new ArrayList<>(from);
        if (rest.size() > 1) {
            rest.remove(current);
        }
        // Un azar propio: el de Forge es el de las partidas, y tirar de el cambiaria lo que sale despues.
        return rest.isEmpty() ? null : rest.get(java.util.concurrent.ThreadLocalRandom.current().nextInt(rest.size()));
    }

    public static List<PaperCard> startCommanders(final String plane) {
        final ConquestPlane p = planeNamed(plane);
        return p == null ? List.of() : paper(p.getAwardableCommanders());
    }

    /** Los planeswalkers de los colores de ese comandante. Recorre todas las cartas. */
    public static List<PaperCard> startWalkers(final String plane, final PaperCard commander) {
        final ConquestPlane p = planeNamed(plane);
        if (p == null || commander == null) {
            return List.of();
        }
        final List<PaperCard> out = paper(ConquestUtil.getStartingPlaneswalkerOptions(commander, p));
        out.sort(Comparator.comparing(PaperCard::getName));
        return out;
    }

    /** Sin las versiones de Alchemy ("A-..."): son las mismas cartas retocadas para Arena, repetidas. */
    private static List<PaperCard> paper(final Iterable<PaperCard> cards) {
        final List<PaperCard> out = new ArrayList<>();
        for (final PaperCard c : cards) {
            if (!c.getName().startsWith("A-")) {
                out.add(c);
            }
        }
        return out;
    }

    public static int startShards() {
        return FModel.getConquestPreferences().getPrefInt(CQPref.AETHER_START_SHARDS);
    }

    /** Por que ese nombre no vale, o null. */
    public static String nameProblem(final String name) {
        final String clean = clean(name);
        final File asIs = new File(ForgeConstants.CONQUEST_SAVE_DIR, clean.replace(' ', '_'));
        // Si hay una conquista de verdad con ese nombre sin pasar a ASCII, tampoco vale.
        return ConquestUtil.getNameProblem(new File(asIs, "data.xml").exists() ? clean : stored(clean));
    }

    /** "Mi conquista", o "Mi conquista 2" si ya hay una. */
    public static String freeName(final String base) {
        String name = base;
        for (int i = 2; nameProblem(name) != null && i < 1000; i++) {
            name = base + " " + i;
        }
        return name;
    }

    /** La crea (con su mazo) y la deja abierta. Devuelve por que no puede, o null. */
    public static String create(final String name, final String plane, final PaperCard commander, final PaperCard walker) {
        final String problem = nameProblem(name);
        if (problem != null) {
            return problem;
        }
        final ConquestPlane p = planeNamed(plane);
        if (p == null || commander == null || walker == null) {
            return NeoText.get("conquest.no.start");
        }
        FModel.getConquest().cancelBattle();
        FModel.getConquest().create(stored(clean(name)), p, walker, commander);
        ConquestAcquired.forget();
        ConquestAcquired.sync(); // el mazo de salida no es "lo ultimo"
        seen(); // el mazo inicial entero marcado como "nueva" no dice nada
        return null;
    }

    /** Solo pruebas. */
    public static void testEmblems(final int n) {
        model().rewardPlaneswalkEmblems(n);
    }

    /**
     * Solo capturas: una conquista nueva con casillas ganadas y colocada donde haya
     * un evento de esa variante. Borra la que hubiera con ese nombre.
     */
    public static void testStart(final String name, final String plane, final int won, final String variant) {
        delete(name);
        final PaperCard lead = startCommanders(plane).get(0);
        create(name, plane, lead, startWalkers(plane, lead).get(0));
        final ConquestData data = model();
        final ConquestPlane p = data.getCurrentPlane();
        final int per = p.getRowsPerRegion() * p.getCols();
        for (int i = 0; i < p.getEventCount(); i++) {
            // Por columnas del camino: como se avanza jugando.
            final ConquestLocation loc = new ConquestLocation(p, i / per, i % per / p.getCols(), i % p.getCols());
            final boolean here = variant != null && playable(loc).getVariants().stream().anyMatch(v -> v.name().equals(variant));
            if (here && data.getCurrentPlaneData().getConqueredCount() >= won) {
                data.setCurrentLocation(loc);
                break;
            }
            if (i < won || variant != null) {
                data.addWin(loc.getEvent().createBattle(loc, 0));
            }
        }
    }

    // ------------------------------------------------------------------
    // El mapa
    // ------------------------------------------------------------------

    static ConquestData model() {
        return FModel.getConquest().getModel();
    }

    public static ConquestMapView map() {
        ConquestAcquired.sync();
        final ConquestData data = model();
        final ConquestPlane plane = data.getCurrentPlane();
        final ConquestPlaneData planeData = data.getCurrentPlaneData();
        final List<ConquestMapView.Region> regions = new ArrayList<>();
        final List<ConquestMapView.Cell> cells = new ArrayList<>();
        for (int r = 0; r < plane.getRegions().size(); r++) {
            final ConquestRegion region = plane.getRegions().get(r);
            int won = 0;
            for (int row = 0; row < plane.getRowsPerRegion(); row++) {
                for (int col = 0; col < plane.getCols(); col++) {
                    final ConquestMapView.Cell c = cell(new ConquestLocation(plane, r, row, col), planeData);
                    won += c.state() == ConquestMapView.State.WON ? 1 : 0;
                    cells.add(c);
                }
            }
            final ConquestRegion.ArtCard art = art(region);
            regions.add(new ConquestMapView.Region(region.getName(), art.card(), art.backFace(),
                    region.getColorSet(), won, plane.getRowsPerRegion() * plane.getCols()));
        }
        final ConquestCommander c = data.getSelectedCommander();
        return new ConquestMapView(shown(data.getName()), title(plane), description(plane), plane.getRowsPerRegion(), plane.getCols(),
                regions, cells, place(data.getCurrentLocation()), data.getPlaneswalker(),
                new ConquestMapView.Lead(c.getCard(), c.getDeck().getMain().countAll(), c.getDeckProblem(),
                        c.getRecord().getWins(), c.getRecord().getLosses()),
                data.getAEtherShards(), data.getPlaneswalkEmblems());
    }

    private static ConquestMapView.Cell cell(final ConquestLocation loc, final ConquestPlaneData planeData) {
        final boolean won = planeData.hasConquered(loc);
        if (!won && !reachable(loc, planeData)) {
            return new ConquestMapView.Cell(place(loc), ConquestMapView.State.FOG, null, null, null,
                    Collections.emptySet(), 0, 0, null);
        }
        final ConquestEvent e = loc.getEvent();
        final ConquestEvent.ConquestEventRecord record = planeData.getEventRecord(loc);
        return new ConquestMapView.Cell(place(loc), won ? ConquestMapView.State.WON : ConquestMapView.State.OPEN,
                e.getName(), opponentName(e.getOpponentName(), e.getName()), face(e), Collections.unmodifiableSet(e.getVariants()),
                record == null ? 0 : record.getTotalWins(), record == null ? 0 : record.getTotalLosses(),
                e.getTemporaryUnlock() == null ? null : e.getTemporaryUnlock().replace('_', ' '));
    }

    /**
     * La carta con la que se presenta: la que dice Forge; si no es una carta (los
     * "Planar Warden" y "Avatar3" de muchos eventos), la mejor de su mazo, como los
     * rivales de la Quest. Null en los eventos sin escribir: su mazo es al azar.
     */
    static PaperCard face(final ConquestEvent e) {
        final PaperCard card = e.getAvatarCard();
        return card != null || e.getAvatar() == null ? card : forge.neo.quest.DuelFace.bestCardOf(deckOf(e));
    }

    /** Su mazo, o null si Forge no sabe montarlo (ver {@link #playable}). */
    static Deck deckOf(final ConquestEvent e) {
        try {
            return e.getDeck();
        } catch (final RuntimeException x) {
            return null;
        }
    }

    /**
     * El evento, o uno igual que si se pueda jugar. Sin mazo escrito, Forge se
     * inventa uno a partir de la carta del rival o de una legendaria de la region;
     * si no hay ni una ni otra, revienta, y esa casilla no se podria pasar nunca.
     * Entonces manda la primera criatura de la region.
     */
    static ConquestEvent playable(final ConquestLocation loc) {
        final ConquestEvent e = loc.getEvent();
        if (deckOf(e) != null) {
            return e;
        }
        final ConquestRegion region = loc.getPlane().getRegions().get(loc.getRegionIndex());
        for (final PaperCard c : region.getCardPool().getAllCards()) {
            if (c.getRules().getType().isCreature()) {
                return new ConquestEvent(region, e.getName(), e.getDescription(), null, e.getVariants(), c.getName(),
                        e.getTemporaryUnlock());
            }
        }
        return e;
    }

    /** "Avatar3" es el hueco sin rellenar de Forge: ahi, el nombre del evento. */
    static String opponentName(final String name, final String event) {
        return name.matches("Avatar\\d+") ? event : name;
    }

    /** Se puede luchar en la primera casilla del plano y al lado de lo conquistado. */
    private static boolean reachable(final ConquestLocation loc, final ConquestPlaneData planeData) {
        if (loc.isAt(0, 0, 0)) {
            return true;
        }
        for (final ConquestLocation n : loc.getNeighbors()) {
            if (planeData.hasConquered(n)) {
                return true;
            }
        }
        return false;
    }

    private static ConquestMapView.Place place(final ConquestLocation loc) {
        return new ConquestMapView.Place(loc.getRegionIndex(), loc.getRow(), loc.getCol());
    }

    private static ConquestLocation location(final ConquestMapView.Place p) {
        return new ConquestLocation(model().getCurrentPlane(), p.region(), p.row(), p.col());
    }

    /**
     * Camina hasta ahi y guarda. Devuelve el camino, con la salida incluida (uno
     * solo si ya se estaba), o null si no se puede llegar.
     */
    public static List<ConquestMapView.Place> walkTo(final ConquestMapView.Place to) {
        final ConquestLocation dest = location(to);
        if (dest.equals(model().getCurrentLocation())) {
            return List.of(to);
        }
        final List<ConquestLocation> path = model().moveTo(dest);
        return path == null ? null : path.stream().map(ConquestSession::place).toList();
    }

    // ------------------------------------------------------------------
    // Los planos
    // ------------------------------------------------------------------

    /** Los planos a los que se puede ir, los tuyos primero. */
    public static List<Plane> planes() {
        final ConquestData data = model();
        final List<Plane> out = new ArrayList<>();
        for (final ConquestPlane p : FModel.getPlanes()) {
            if (!p.isUnreachable() || p == data.getCurrentPlane()) {
                out.add(plane(p, data));
            }
        }
        out.sort(Comparator.comparing((Plane p) -> !p.current()).thenComparing(p -> !p.unlocked())
                .thenComparing(Plane::name));
        return out;
    }

    public static int unlockCost() {
        return model().getPlaneUnlockCost();
    }

    /** Viaja a un plano, pagando sus emblemas si aun no era tuyo. Devuelve por que no puede, o null. */
    public static String planeswalk(final String name) {
        final ConquestData data = model();
        final ConquestPlane p = planeNamed(name);
        if (p == null) {
            return NeoText.get("conquest.no.go");
        }
        if (!data.isPlaneUnlocked(p)) {
            if (!data.spendPlaneswalkEmblems(data.getPlaneUnlockCost())) {
                return NeoText.get("conquest.no.emblems");
            }
            data.unlockPlane(p);
        }
        data.planeswalkTo(p);
        data.saveData();
        return null;
    }

    private static Plane plane(final ConquestPlane p, final ConquestData data) {
        final ConquestRegion.ArtCard art = art(p.getRegions().get(0));
        final ConquestPlaneData planeData = data == null ? null : data.getPlaneData(p);
        final List<String> regions = new ArrayList<>();
        p.getRegions().forEach(r -> regions.add(r.getName()));
        return new Plane(title(p), description(p), art.card(), art.backFace(), p.getEventCount(),
                planeData == null ? 0 : planeData.getConqueredCount(), regions, planeData != null,
                data != null && data.getCurrentPlane() == p);
    }

    /**
     * La carta que ilustra una region. {@code getArtCard} de Forge revienta si la
     * que nombra {@code regions.txt} no existe: entonces, la primera legendaria de
     * la region, para que un nombre mal escrito no deje sin abrir el plano entero.
     */
    static ConquestRegion.ArtCard art(final ConquestRegion region) {
        try {
            return region.getArtCard();
        } catch (final RuntimeException e) {
            PaperCard any = null;
            for (final PaperCard c : region.getCommanders()) {
                any = c;
                break;
            }
            for (final PaperCard c : region.getCardPool().getAllCards()) {
                any = any == null ? c : any;
                break;
            }
            return new ConquestRegion.ArtCard(any != null ? any
                    : FModel.getMagicDb().getCommonCards().getCard("Island"), false);
        }
    }

    private static ConquestPlane planeNamed(final String title) {
        for (final ConquestPlane p : FModel.getPlanes()) {
            if (!p.isUnreachable() && title(p).equals(title)) {
                return p;
            }
        }
        return null;
    }

    static String title(final ConquestPlane p) {
        return p.getName().replace('_', ' ');
    }

    /** La descripcion sin su segunda linea ("Consists of 54 events..."): eso lo decimos nosotros. */
    static String description(final ConquestPlane p) {
        final String d = p.getDescription();
        if (d == null) {
            return "";
        }
        final int cut = d.indexOf("Consists of ");
        return (cut < 0 ? d : d.substring(0, cut)).replace("\\n", " ").trim();
    }

    // ------------------------------------------------------------------
    // Tu grupo
    // ------------------------------------------------------------------

    /** Tus comandantes: el elegido primero, luego los que tienen mazo. */
    public static List<Leader> leaders() {
        final ConquestData data = model();
        final ConquestCommander lead = data.getSelectedCommander();
        final List<Leader> out = new ArrayList<>();
        for (final ConquestCommander c : data.getCommanders()) {
            out.add(new Leader(c.getName(), c.getCard(), c.getOrigin(), c.getRecord().getWins(), c.getRecord().getLosses(),
                    c.getDeck().getMain().countAll(), c.getDeckProblem(), c == lead, data.isNewCard(c.getCard())));
        }
        out.sort(Comparator.comparing((Leader l) -> !l.selected()).thenComparing(l -> l.cards() == 0)
                .thenComparing(Leader::name));
        return out;
    }

    static ConquestCommander commander(final String name) {
        for (final ConquestCommander c : model().getCommanders()) {
            if (c.getName().equals(name)) {
                return c;
            }
        }
        return null;
    }

    public static void lead(final String commander) {
        final ConquestCommander c = commander(commander);
        if (c != null) {
            model().setSelectedCommander(c);
            model().saveData();
        }
    }

    public static List<PaperCard> walkers() {
        final List<PaperCard> out = new ArrayList<>();
        model().getSortedPlaneswalkers().forEach(out::add);
        return out;
    }

    public static void setWalker(final PaperCard card) {
        if (walkers().contains(card)) {
            model().setPlaneswalker(card);
            model().saveData();
        }
    }

    // ------------------------------------------------------------------
    // El Eter y el exilio
    // ------------------------------------------------------------------

    /** El filtro con el que se abre: criaturas baratas de los colores de tu comandante. */
    public static ConquestAether.Filter startFilter() {
        return ConquestAether.Filter.startingFor(model().getSelectedCommander());
    }

    public static ColorSet leadColours() {
        return model().getSelectedCommander().getCard().getRules().getColorIdentity();
    }

    public static Aether aether(final ConquestAether.Filter f) {
        final ConquestAether.Pools pools = ConquestAether.pools(model(), f);
        final int[] by = new int[4];
        for (final PaperCard c : pools.filtered()) {
            final CardRarity r = c.getRarity();
            by[r == CardRarity.MythicRare ? 3 : r == CardRarity.Rare || r == CardRarity.Special ? 2
                    : r == CardRarity.Uncommon ? 1 : 0]++;
        }
        return new Aether(f, pools.locked().size(), pools.filtered().size(), pools.strict().size(),
                by[0], by[1], by[2], by[3], ConquestAether.cost(pools, f), model().getAEtherShards());
    }

    /** Saca una carta: la paga, la desbloquea y guarda. Null si no hay o no llega. */
    public static PaperCard pull(final ConquestAether.Filter f) {
        return ConquestAether.pull(model(), f);
    }

    /** Tu coleccion (sin lo exiliado) o lo exiliado, por nombre. */
    public static List<PaperCard> cards(final boolean exiled) {
        final List<PaperCard> out = new ArrayList<>();
        if (exiled) {
            model().getExiledCards().forEach(out::add);
        } else {
            out.addAll(ConquestUtil.getAvailablePool().toFlatList());
        }
        out.sort(Comparator.comparing((PaperCard c) -> c.getName().toLowerCase(Locale.ROOT)));
        return out;
    }

    public static boolean isNew(final PaperCard c) {
        return model().isNewCard(c);
    }

    /** Al salir de la coleccion: lo nuevo ya se ha visto. */
    public static void seen() {
        model().resetNewCards();
        model().saveData();
    }

    /** Lo que da exiliarla, o lo que cuesta recuperarla. */
    public static int value(final PaperCard c, final boolean exiled) {
        return exiled ? model().getRetrieveCost(List.of(c)) : model().getExileValue(List.of(c));
    }

    /** Lo mismo de varias a la vez. */
    public static int value(final List<PaperCard> cards, final boolean exiled) {
        return exiled ? model().getRetrieveCost(cards) : model().getExileValue(cards);
    }

    /** Por que no se puede (esta en un mazo, faltan fragmentos...), o null. */
    public static String tradeProblem(final List<PaperCard> cards, final boolean retrieve) {
        if (retrieve) {
            return model().getRetrieveProblem(cards);
        }
        // Forge solo tiene este aviso en ingles; los demas los trae traducidos.
        boolean any = false;
        boolean all = true;
        for (final ConquestCommander c : model().getCommanders()) {
            any = true;
            all &= cards.contains(c.getCard());
        }
        return any && all ? NeoText.get("conquest.no.lastCommander") : model().getExileProblem(cards);
    }

    /** Exilia (o recupera) y guarda. Devuelve por que no puede, o null. */
    public static String trade(final List<PaperCard> cards, final boolean retrieve) {
        if (cards.isEmpty()) {
            return null;
        }
        final String problem = tradeProblem(cards, retrieve);
        if (problem != null) {
            return problem;
        }
        if (retrieve) {
            model().retrieve(cards);
        } else {
            model().exile(cards);
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Los numeros
    // ------------------------------------------------------------------

    /** Las cuentas de un plano, o de todos con null (que carga los que falten). */
    public static ConquestData.Stats stats(final String plane) {
        return model().getStats(plane == null ? null : planeNamed(plane));
    }
}
