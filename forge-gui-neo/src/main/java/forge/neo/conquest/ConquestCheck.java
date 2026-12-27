package forge.neo.conquest;

import forge.game.GameType;
import forge.game.GameView;
import forge.gamemodes.planarconquest.ConquestBattle;
import forge.gamemodes.planarconquest.ConquestCommander;
import forge.gamemodes.planarconquest.ConquestData;
import forge.gamemodes.planarconquest.ConquestEvent;
import forge.gamemodes.planarconquest.ConquestEvent.ChaosWheelOutcome;
import forge.gamemodes.planarconquest.ConquestLocation;
import forge.gamemodes.planarconquest.ConquestPlane;
import forge.gamemodes.planarconquest.ConquestRewardStep;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgeConstants;
import forge.model.FModel;
import forge.neo.match.NeoMatchUI;
import java.io.File;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * {@code conquestcheck}: Planar Conquest de punta a punta, sin ventana.
 *
 * <p>Los planos con todos sus eventos (que sin {@code res/conquest} no fallan: se
 * inventan "Random 3" con un mazo cualquiera y nadie se entera), y una conquista de
 * verdad: crearla, ganar, perder, que la partida reviente, la ruleta en cada
 * casilla, el caos al mejor de tres, el Eter, el exilio, cambiar de comandante y
 * viajar. Las batallas son partidas de verdad: el que tiene que perder empieza con
 * 0 vidas.
 *
 * <p>Usa una conquista propia y la borra al acabar; las del jugador no se tocan.
 */
public final class ConquestCheck {

    private static final String NAME = "neo check";

    private static int passed;
    private static int failed;

    private ConquestCheck() {
    }

    private static void check(final boolean ok, final String good, final String bad) {
        if (ok) {
            passed++;
            System.out.println("  [ok] " + good);
        } else {
            failed++;
            System.out.println("  [MAL] " + bad);
        }
    }

    public static void run() {
        final String before = FModel.getConquestPreferences().getPref(
                forge.gamemodes.planarconquest.ConquestPreferences.CQPref.CURRENT_CONQUEST);
        System.setProperty("neo.bo3.auto", "true");
        try {
            ConquestSession.delete(NAME);
            planes();
            create();
            battles();
            wheel();
            region();
            variants();
            chaos();
            deck();
            aether();
            party();
            travel();
            saves();
        } finally {
            System.clearProperty("neo.bo3.auto");
            ConquestFight.nextWheel = null;
            FModel.getConquest().cancelBattle();
            FModel.getConquest().setModel(null);
            ConquestSession.delete(NAME);
            ConquestSession.delete(NAME + " 2");
            FModel.getConquestPreferences().setPref(
                    forge.gamemodes.planarconquest.ConquestPreferences.CQPref.CURRENT_CONQUEST, before);
            FModel.getConquestPreferences().save();
        }
        System.out.printf("%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de Planar Conquest han fallado");
        }
    }

    private static void planes() {
        System.out.println("  Los planos");
        final long t0 = System.nanoTime();
        final List<ConquestSession.Plane> start = ConquestSession.startPlanes();
        final long ms = (System.nanoTime() - t0) / 1_000_000;
        check(start.size() >= 20, start.size() + " planos por los que empezar (cargarlos todos: " + ms + " ms)",
                "faltan planos: " + start.size() + ". ¿Esta res/conquest?");
        final List<String> bad = new ArrayList<>();
        final Map<GameType, Integer> variants = new EnumMap<>(GameType.class);
        int events = 0;
        int random = 0;
        int portals = 0;
        int borrowed = 0;
        final List<String> patched = new ArrayList<>();
        for (final ConquestPlane p : FModel.getPlanes()) {
            for (int i = 0; i < p.getRegions().size(); i++) {
                try {
                    p.getRegions().get(i).getArtCard();
                } catch (final RuntimeException e) {
                    bad.add(p.getName() + ": region sin ilustracion " + p.getRegions().get(i).getName());
                }
                if (ConquestSession.art(p.getRegions().get(i)).card() == null) {
                    check(false, "", "region sin ninguna carta: " + p.getRegions().get(i));
                }
                for (int row = 0; row < p.getRowsPerRegion(); row++) {
                    for (int col = 0; col < p.getCols(); col++) {
                        final ConquestLocation loc = new ConquestLocation(p, i, row, col);
                        final ConquestEvent e = loc.getEvent();
                        if (ConquestSession.playable(loc) != e) {
                            patched.add(p.getName() + ": " + e.getName());
                        }
                        if (ConquestSession.deckOf(ConquestSession.playable(loc)) == null) {
                            check(false, "", "sin mazo posible: " + p.getName() + ": " + e.getName());
                        }
                        events++;
                        if (e.getAvatar() == null && e.getName().contains(" - Random ")) {
                            random++;
                            continue;
                        }
                        if (e.getAvatarCard() == null) {
                            borrowed++;
                            // Regatha y compania no se pueden visitar y Forge los tiene a medias.
                            if (ConquestSession.face(e) == null && !p.isUnreachable()) {
                                bad.add(p.getName() + ": sin cara " + e.getName());
                            }
                        }
                        e.getVariants().forEach(v -> variants.merge(v, 1, Integer::sum));
                        if (e.getTemporaryUnlock() != null) {
                            portals++;
                            if (forge.gamemodes.planarconquest.ConquestUtil.getPlaneByName(e.getTemporaryUnlock()) == null) {
                                bad.add(p.getName() + ": portal a un plano que no existe " + e.getTemporaryUnlock());
                            }
                        }
                    }
                }
            }
        }
        check(events - random > 1000, events + " eventos, " + random + " sin escribir (mazo al azar), " + borrowed + " con la cara de su mejor carta, " + portals
                + " portales, variantes " + variants, "casi ningun evento esta escrito: " + random + " de " + events);
        System.out.println("  mazos que Forge no sabe montar, con repuesto: " + patched);
        // Las regiones de planos sin abrir a las que Forge no puso carta (Ulgrotha,
        // Regatha) se avisan: su ilustracion sale del repuesto.
        check(bad.size() < 6, "cada rival tiene su cara" + (bad.isEmpty() ? "" : " (menos " + bad + ")"),
                bad.size() + " datos de los planos no cuadran: " + bad);
    }

    private static void create() {
        System.out.println("  Una conquista nueva");
        final List<PaperCard> commanders = ConquestSession.startCommanders("Alara");
        final long t0 = System.nanoTime();
        final List<PaperCard> walkers = commanders.isEmpty() ? List.of()
                : ConquestSession.startWalkers("Alara", commanders.get(0));
        System.out.println("  " + commanders.size() + " comandantes, " + walkers.size() + " planeswalkers para "
                + (commanders.isEmpty() ? "-" : commanders.get(0)) + " (" + (System.nanoTime() - t0) / 1_000_000 + " ms)");
        check(ConquestSession.nameProblem(" ") != null, "sin nombre no se crea", "deja crearla sin nombre");
        final String problem = ConquestSession.create(NAME, "Alara", commanders.get(0), walkers.get(0));
        final ConquestMapView m = problem == null ? ConquestSession.map() : null;
        check(m != null && m.lead().problem() == null && m.lead().cards() >= 40 && m.shards() == ConquestSession.startShards(),
                m == null ? "" : "creada con " + m.lead().card() + ": mazo de " + m.lead().cards() + ", " + m.shards() + " fragmentos",
                "no se crea bien: " + (m == null ? problem : m.lead()));
        check(ConquestSession.nameProblem(NAME) != null, "el mismo nombre dos veces no vale", "deja repetir nombre");
        check(count(m, ConquestMapView.State.OPEN) == 1 && count(m, ConquestMapView.State.WON) == 0
                        && m.cells().size() == m.total() && m.total() == 54,
                "el mapa empieza con una casilla abierta y " + count(m, ConquestMapView.State.FOG) + " en la niebla",
                "el mapa no empieza como debe");
        check(ConquestSession.saves().stream().anyMatch(s -> s.name().equals(NAME)), "sale en la lista", "no sale en la lista");
        check(ConquestSession.walkTo(new ConquestMapView.Place(2, 0, 0)) == null, "a la niebla no se puede ir", "se puede ir a la niebla");
    }

    private static long count(final ConquestMapView m, final ConquestMapView.State s) {
        return m.cells().stream().filter(c -> c.state() == s).count();
    }

    /** Juega con esas vidas (-1 = las suyas). {@code null}: la partida "revienta". */
    private static ConquestFight.Result fight(final ConquestFight fight, final Integer mine, final int theirs) {
        final ConquestNeoTable table = new ConquestNeoTable(() -> null, () -> { }, NeoMatchUI.Mode.AUTO_PLAY, 120);
        return fight.play(seats -> {
            if (mine == null) {
                return null;
            }
            if (mine >= 0) {
                seats.human().setStartingLife(mine);
            }
            if (theirs >= 0) {
                seats.opponent().setStartingLife(theirs);
            }
            return table.play(seats);
        });
    }

    private static void battles() {
        System.out.println("  Batallas");
        final ConquestFight.Result broken = fight(ConquestFight.here(), null, -1);
        check(broken.ending() == ConquestFight.Ending.BROKEN && FModel.getConquest().getActiveBattle() == null
                        && ConquestSession.map().cells().get(0).losses() == 0,
                "si la partida revienta no cuenta, y se puede volver a luchar", "una partida rota se queda abierta o cuenta");
        final ConquestFight.Result lost = fight(ConquestFight.here(), 0, -1);
        final ConquestMapView.Cell c = ConquestSession.map().cells().get(0);
        check(lost.ending() == ConquestFight.Ending.LOST && c.losses() == 1 && c.state() == ConquestMapView.State.OPEN,
                "perder se apunta y no conquista", "perder: " + lost + " " + c);
        ConquestFight.nextWheel = ChaosWheelOutcome.BOOSTER;
        final int cards = ConquestSession.cards(false).size();
        final ConquestFight.Result won = fight(ConquestFight.here(), -1, 0);
        final ConquestMapView m = ConquestSession.map();
        check(won.ending() == ConquestFight.Ending.WON && won.firstWin() && m.cells().get(0).state() == ConquestMapView.State.WON
                        && m.emblems() == 1 && m.lead().wins() == 1,
                "ganar conquista la casilla y da un emblema", "ganar: " + won + ", emblemas " + m.emblems());
        check(count(m, ConquestMapView.State.OPEN) == 2, "y abre las dos de al lado", "abre " + count(m, ConquestMapView.State.OPEN));
        final ConquestRewardStep booster = step(won, ConquestRewardStep.Kind.BOOSTER);
        check(booster != null && booster.cards().size() == 15
                        && ConquestSession.cards(false).size() == cards + booster.cards().stream().filter(r -> !r.isDuplicate()).count(),
                "el sobre trae 15 cartas y entran en la coleccion", "el sobre no entra bien: " + booster);
        final List<ConquestMapView.Place> path = ConquestSession.walkTo(new ConquestMapView.Place(0, 1, 0));
        check(path != null && path.size() == 2 && ConquestSession.map().at().equals(new ConquestMapView.Place(0, 1, 0)),
                "se camina a la de al lado", "no se puede caminar: " + path);
        final ConquestFight.Result here = fight(ConquestFight.here(), -1, 0);
        check(here.ending() == ConquestFight.Ending.WON && ConquestSession.map().emblems() == 2,
                "y ahi tambien se gana", "la segunda batalla: " + here);
        ConquestSession.walkTo(new ConquestMapView.Place(0, 0, 0));
        final ConquestFight.Result again = fight(ConquestFight.here(), -1, 0);
        check(again.ending() == ConquestFight.Ending.WON && !again.firstWin() && ConquestSession.map().emblems() == 2,
                "repetir una ya conquistada da la ruleta, pero no otro emblema", "repetir: " + again);
    }

    private static ConquestRewardStep step(final ConquestFight.Result r, final ConquestRewardStep.Kind kind) {
        return r.steps().stream().filter(s -> s.kind() == kind).findFirst().orElse(null);
    }

    /** Cobra sin jugar: la batalla dada por ganada, con la ruleta donde se diga. */
    private static List<ConquestRewardStep> claim(final ConquestLocation loc, final ChaosWheelOutcome wheel) {
        final ConquestBattle b = loc.getEvent().createBattle(loc, 0);
        ConquestSession.model().addWin(b);
        return FModel.getConquest().claimRewards(b, wheel);
    }

    private static void wheel() {
        System.out.println("  La ruleta");
        boolean same = true;
        for (final ChaosWheelOutcome o : ChaosWheelOutcome.values()) {
            for (int i = 0; i < 40; i++) {
                same &= ConquestWheel.at(ConquestWheel.rotationFor(o)) == o;
            }
        }
        // En el hilo que acaba de jugar: la IA siembra el azar de su hilo para simular
        // (FlatMonteCarloPicker) y, si no lo devolviera, la rueda saldria siempre igual.
        int chaos = 0;
        for (int i = 0; i < 800; i++) {
            chaos += ChaosWheelOutcome.random() == ChaosWheelOutcome.CHAOS ? 1 : 0;
        }
        check(chaos > 50 && chaos < 160, "y al azar: " + chaos + " veces el caos de 800 (tocan 100)",
                "la rueda no es al azar: " + chaos + " veces el caos de 800");
        check(same, "se para en lo que da", "la rueda se para en una cosa y da otra: Forge ha cambiado el orden");
        final ConquestData d = ConquestSession.model();
        for (final ChaosWheelOutcome o : ChaosWheelOutcome.values()) {
            final int shards = d.getAEtherShards();
            final int emblems = d.getPlaneswalkEmblems();
            final List<ConquestRewardStep> steps = claim(d.getCurrentLocation(), o);
            final long boosters = steps.stream().filter(s -> s.kind() == ConquestRewardStep.Kind.BOOSTER).count();
            final boolean ok = switch (o) {
                case BOOSTER -> boosters == 1;
                case DOUBLE_BOOSTER -> boosters == 2;
                case SHARDS -> d.getAEtherShards() == shards + 1000;
                case DOUBLE_SHARDS -> d.getAEtherShards() == shards + 2000;
                case PLANESWALK -> d.getPlaneswalkEmblems() == emblems + 5;
                case CHAOS -> steps.stream().anyMatch(s -> s.kind() == ConquestRewardStep.Kind.CHAOS_BATTLE);
            };
            check(ok, o + ": da lo suyo", o + " no da lo suyo: " + steps);
        }
    }

    private static void region() {
        System.out.println("  Una region entera");
        final ConquestData d = ConquestSession.model();
        final ConquestPlane p = d.getCurrentPlane();
        List<ConquestRewardStep> last = List.of();
        for (int row = 0; row < p.getRowsPerRegion(); row++) {
            for (int col = 0; col < p.getCols(); col++) {
                final ConquestLocation loc = new ConquestLocation(p, 0, row, col);
                if (!d.getCurrentPlaneData().hasConquered(loc)) {
                    last = claim(loc, ChaosWheelOutcome.SHARDS);
                }
            }
        }
        final ConquestRewardStep c = last.stream().filter(s -> s.kind() == ConquestRewardStep.Kind.REGION_COMMANDER).findFirst().orElse(null);
        check(c != null && ConquestSession.map().regions().get(0).done()
                        && ConquestSession.leaders().stream().anyMatch(l -> l.name().equals(c.cards().get(0).getCard().getName())),
                "conquistarla da un comandante: " + (c == null ? "" : c.cards().get(0).getCard()), "no da comandante: " + last);
        check(ConquestSession.map().cells().stream().anyMatch(x -> x.place().region() == 1 && x.state() == ConquestMapView.State.OPEN),
                "y se abre la siguiente", "la region siguiente sigue cerrada");
    }

    /** Una batalla de verdad de cada formato raro: que los asientos se monten y la partida acabe. */
    private static void variants() {
        System.out.println("  Cada formato, en una partida de verdad");
        final ConquestData d = ConquestSession.model();
        final ConquestLocation home = d.getCurrentLocation();
        for (final GameType v : List.of(GameType.Commander, GameType.Vanguard, GameType.Planeswalker, GameType.Planechase)) {
            ConquestLocation found = null;
            for (final ConquestPlane p : FModel.getPlanes()) {
                for (int i = 0; found == null && !p.isUnreachable() && i < p.getEventCount(); i++) {
                    final int per = p.getRowsPerRegion() * p.getCols();
                    final ConquestLocation loc = new ConquestLocation(p, i / per, i % per % p.getRowsPerRegion(), i % per / p.getRowsPerRegion());
                    if (loc.getEvent().getVariants().contains(v)) {
                        found = loc;
                    }
                }
            }
            if (found == null) {
                check(false, "", "ningun evento usa " + v);
                continue;
            }
            d.unlockPlane(found.getPlane());
            d.setCurrentLocation(found);
            final int[] life = new int[1];
            final ConquestFight.Result r = ConquestFight.here().play(seats -> {
                life[0] = seats.human().getStartingLife();
                seats.opponent().setStartingLife(3);
                final GameView g = new ConquestNeoTable(() -> null, () -> { }, NeoMatchUI.Mode.AUTO_PLAY, 150).play(seats);
                return g;
            });
            check(r.ending() != ConquestFight.Ending.BROKEN && (v != GameType.Commander || life[0] == 30),
                    v + ": \"" + r.event() + "\" jugada hasta el final (" + r.ending() + ", empiezas con " + life[0] + ")",
                    v + ": la partida no acaba: " + r + " vidas " + life[0]);
        }
        d.setCurrentLocation(home);
    }

    private static void chaos() {
        System.out.println("  El caos");
        final ConquestFight f = ConquestFight.chaos();
        final ConquestFight.Result won = fight(f, -1, 0);
        final long boosters = won.steps().stream().filter(s -> s.kind() == ConquestRewardStep.Kind.BOOSTER).count();
        check(won.ending() == ConquestFight.Ending.WON && boosters == 3
                        && ConquestSession.model().getChaosBattleRecord().getWins() == 1,
                "contra " + f.opponentName() + " (" + f.worldName() + "), al mejor de tres: tres sobres", "el caos: " + won);
        System.setProperty("neo.bo3.auto", "false");
        final ConquestFight.Result left = fight(ConquestFight.chaos(), -1, 0);
        System.setProperty("neo.bo3.auto", "true");
        check(left.ending() == ConquestFight.Ending.LOST && left.steps().isEmpty()
                        && ConquestSession.model().getChaosBattleRecord().getLosses() == 1
                        && FModel.getConquest().getActiveBattle() == null,
                "dejarlo con una partida ganada es perderlo", "dejarlo a medias: " + left);
    }

    private static void deck() {
        System.out.println("  El editor de mazos");
        final String lead = ConquestSession.leaders().get(0).name();
        final ConquestDeckContext ctx = new ConquestDeckContext(lead);
        final forge.neo.deck.DeckEditor editor = forge.neo.deck.DeckEditor.copyOf(ctx, ctx.deck());
        check(!editor.canSwapAllArt(), "el arte de todo el mazo de golpe no se ofrece", "deja cambiar todo el arte");
        final int size = editor.mainCount();
        PaperCard out = null;
        for (final Map.Entry<PaperCard, Integer> e : ctx.deck().getMain()) {
            if (!e.getKey().getRules().getType().isBasicLand()) {
                out = e.getKey();
            }
        }
        editor.remove(out, 1);
        check(editor.problem() != null, "con 39 cartas no vale: " + editor.problem(), "con 39 cartas vale");
        editor.save();
        ctx.done();
        check(ConquestSession.leaders().get(0).problem() != null && ConquestFight.here() == null,
                "y con ese mazo no se puede luchar", "deja luchar con 39 cartas");
        final int back = editor.add(out, 5);
        check(back == 1 && editor.mainCount() == size, "de cada carta, una", "deja meter " + back + " copias");
        final PaperCard forest = FModel.getMagicDb().getCommonCards().getCard("Forest");
        editor.add(forest, 3);
        editor.save();
        ctx.done();
        final ConquestSession.Leader l = ConquestSession.leaders().get(0);
        check(l.problem() == null && l.cards() == size + 3 && ConquestSession.commander(lead).getDeck().getCommanders().size() == 1,
                "guardado con tres basicas mas y su comandante en su sitio", "no se guarda bien: " + l);
        check(!ctx.canRename() && !ctx.canCopy(), "y no se puede renombrar", "se puede renombrar");
    }

    private static void aether() {
        System.out.println("  El Eter y el exilio");
        final ConquestSession.Aether a = ConquestSession.aether(ConquestSession.startFilter());
        final int shards = ConquestSession.map().shards();
        final PaperCard got = ConquestSession.pull(a.filter());
        check(a.available() && got != null && ConquestSession.map().shards() == shards - a.cost()
                        && ConquestSession.cards(false).contains(got) && ConquestSession.isNew(got)
                        && ConquestSession.aether(a.filter()).matching() == a.matching() - 1,
                "se saca " + got + " por " + a.cost() + " (quedaban " + a.matching() + ")", "el Eter: " + a + " -> " + got);
        // Lo ultimo primero en el editor: la recien sacada, delante; las de salida, sin hora.
        final forge.neo.deck.DeckEditor newest = forge.neo.deck.DeckEditor.copyOf(
                new ConquestDeckContext(ConquestSession.leaders().get(0).name()), new forge.deck.Deck("neo-ultimo"));
        newest.setSort(forge.neo.deck.DeckEditor.Sort.NEWEST);
        final List<PaperCard> first = newest.find("", false, null, 3).cards;
        final PaperCard start = ConquestSession.leaders().get(0).card();
        check(!first.isEmpty() && first.get(0).getName().equals(got.getName()) && ConquestAcquired.at(got) > 0
                        && ConquestAcquired.at(start) == 0, "y en el editor sale la primera por \"lo ultimo\"",
                "lo ultimo primero: " + first + ", " + start + " " + ConquestAcquired.at(start));
        final String open = ConquestSession.map().save();
        final long stamp = ConquestAcquired.at(got);
        check(ConquestSession.open(open) && ConquestAcquired.at(got) == stamp && ConquestAcquired.at(start) == 0,
                "y al volver a abrir la conquista sigue sabiendo cuando fue", "al reabrir se pierde la hora");
        final int before = ConquestSession.map().shards();
        final int value = ConquestSession.value(got, false);
        final String p1 = ConquestSession.trade(List.of(got), false);
        final boolean exiled = ConquestSession.cards(true).contains(got) && !ConquestSession.cards(false).contains(got);
        final int cost = ConquestSession.value(got, true);
        final String p2 = ConquestSession.trade(List.of(got), true);
        check(p1 == null && p2 == null && exiled && ConquestSession.map().shards() == before + value - cost
                        && ConquestSession.cards(false).contains(got),
                "exiliarla da " + value + " y recuperarla cuesta " + cost, "el exilio: " + p1 + " / " + p2);
        final PaperCard walker = ConquestSession.model().getPlaneswalker();
        check(ConquestSession.trade(List.of(walker), false) != null, "tu planeswalker no se puede exiliar", "se puede exiliar");
        ConquestSession.model().spendAEtherShards(ConquestSession.map().shards());
        check(ConquestSession.pull(a.filter()) == null, "sin fragmentos no se saca nada", "saca cartas gratis");
    }

    private static void party() {
        System.out.println("  El grupo");
        final List<ConquestSession.Leader> all = ConquestSession.leaders();
        final ConquestSession.Leader other = all.get(1);
        ConquestSession.lead(other.name());
        final ConquestMapView m = ConquestSession.map();
        check(all.get(0).selected() && m.lead().card().getName().equals(other.name()) && m.lead().problem() != null
                        && ConquestFight.here() == null,
                "un comandante nuevo no tiene mazo y no puede luchar: " + m.lead().problem(), "cambiar de comandante: " + m.lead());
        ConquestSession.lead(all.get(0).name());
        check(ConquestSession.walkers().contains(ConquestSession.model().getPlaneswalker()), ConquestSession.walkers().size()
                + " planeswalkers", "tu planeswalker no sale en la lista");
        final ConquestCommander lead = ConquestSession.model().getSelectedCommander();
        check(lead.getName().equals(all.get(0).name()), "y se vuelve al de antes", "no vuelve");
    }

    private static void travel() {
        System.out.println("  Viajar");
        final ConquestData d = ConquestSession.model();
        d.spendPlaneswalkEmblems(d.getPlaneswalkEmblems());
        final ConquestSession.Plane locked = ConquestSession.planes().stream().filter(p -> !p.unlocked()).findFirst().orElseThrow();
        check(ConquestSession.planeswalk(locked.name()) != null && ConquestSession.map().plane().equals("Alara"),
                "sin emblemas no se viaja", "viaja gratis");
        d.rewardPlaneswalkEmblems(ConquestSession.unlockCost());
        final String problem = ConquestSession.planeswalk(locked.name());
        check(problem == null && ConquestSession.map().plane().equals(locked.name()) && ConquestSession.map().emblems() == 0
                        && count(ConquestSession.map(), ConquestMapView.State.OPEN) == 1,
                "con ellos, si: " + locked.name(), "no llega: " + problem);
        check(ConquestSession.planeswalk("Alara") == null && ConquestSession.map().regions().get(0).done(),
                "y se vuelve a Alara gratis, como estaba", "Alara no esta como estaba");
        final long t0 = System.nanoTime();
        final ConquestData.Stats s = ConquestSession.stats(null);
        check(s.conquered() >= 9 && s.cards() > 5000, "las cuentas de todos los planos (" + (System.nanoTime() - t0) / 1_000_000 + " ms): " + s,
                "las cuentas no salen: " + s);
    }

    /**
     * Nombres que no son ASCII. En Android la carpeta tiene que serlo (ver
     * {@code ConquestSession.asciiFolders}): aqui se prueba de las dos formas, y
     * que una conquista hecha en un PC se pueda seguir en un movil.
     */
    private static void names() {
        final boolean was = ConquestSession.asciiFolders;
        final PaperCard commander = ConquestSession.startCommanders("Alara").get(0);
        final PaperCard walker = ConquestSession.startWalkers("Alara", commander).get(0);
        try {
            for (final boolean ascii : new boolean[] {false, true}) {
                final List<String> bad = new ArrayList<>();
                for (final String end : new String[] {"私の征服", "conquête", "Моё", "غزوتي"}) {
                    ConquestSession.asciiFolders = ascii;
                    final String name = NAME + " " + end;
                    ConquestSession.delete(name);
                    if (ConquestSession.create(name, "Alara", commander, walker) != null
                            || !ConquestSession.map().save().equals(name)) {
                        bad.add("crear " + end);
                    }
                    final File dir = FModel.getConquest().getModel().getDirectory();
                    if (dir.getName().chars().allMatch(c -> c < 128) != ascii || !new File(dir, "data.xml").isFile()) {
                        bad.add("carpeta " + dir.getName());
                    }
                    ConquestSession.asciiFolders = true; // la abre un movil
                    FModel.getConquest().setModel(null);
                    if (ConquestSession.saves().stream().noneMatch(s -> s.name().equals(name))
                            || ConquestSession.nameProblem(name) == null || !ConquestSession.open(name)
                            || !ConquestSession.map().save().equals(name)
                            || !FModel.getConquest().getModel().getDirectory().getName().chars().allMatch(c -> c < 128)) {
                        bad.add("volver a " + end);
                    }
                    if (ConquestSession.rename(name, name + " é") != null || !ConquestSession.open(name + " é")) {
                        bad.add("renombrar " + end);
                    }
                    ConquestSession.delete(name + " é");
                    ConquestSession.delete(name);
                    if (ConquestSession.saves().stream().anyMatch(s -> s.name().contains(end))) {
                        bad.add("borrar " + end);
                    }
                }
                check(bad.isEmpty(), "los nombres que no son ingleses se guardan y vuelven, con carpeta "
                        + (ascii ? "ASCII" : "normal"), "nombres que no vuelven: " + bad);
            }
        } finally {
            ConquestSession.asciiFolders = was;
        }
    }

    private static void saves() {
        System.out.println("  Guardar, renombrar y borrar");
        final ConquestMapView was = ConquestSession.map();
        FModel.getConquest().setModel(null);
        check(ConquestSession.open(NAME) && same(was, ConquestSession.map()), "vuelve de disco igual", "no vuelve igual: "
                + ConquestSession.map());
        check(ConquestSession.rename(NAME, NAME + " 2") == null && ConquestSession.open(NAME + " 2")
                        && same(was, ConquestSession.map()), "renombrada, sigue entera", "renombrarla la rompe");
        // Un save cortado a la mitad no puede tumbar la lista.
        final File broken = new File(ForgeConstants.CONQUEST_SAVE_DIR, NAME.replace(' ', '_'));
        broken.mkdirs();
        final int n = ConquestSession.saves().size();
        check(ConquestSession.saves().stream().noneMatch(s -> s.name().equals(NAME)) && !ConquestSession.open(NAME),
                "una conquista vacia no se ofrece ni se abre (hay " + n + ")", "se ofrece una conquista rota");
        names();
        ConquestSession.delete(NAME);
        ConquestSession.delete(NAME + " 2");
        check(!broken.exists() && !ConquestSession.open(NAME + " 2"), "borradas", "no se borran");
    }

    private static boolean same(final ConquestMapView a, final ConquestMapView b) {
        return a.plane().equals(b.plane()) && a.at().equals(b.at()) && a.shards() == b.shards() && a.emblems() == b.emblems()
                && a.conquered() == b.conquered() && a.walker().equals(b.walker()) && a.lead().cards() == b.lead().cards();
    }
}
