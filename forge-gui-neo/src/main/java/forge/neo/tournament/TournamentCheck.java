package forge.neo.tournament;

import java.util.Locale;

import forge.deck.Deck;
import forge.neo.match.NeoFormat;
import forge.neo.match.NeoGame;
import forge.neo.match.NeoMatchUI;
import forge.player.GamePlayerUtil;

/**
 * Un cuadro de torneo entero sin ventana: genera los participantes, resuelve
 * los emparejamientos ajenos AL AZAR (aquí no hay mesa que enseñar, así que
 * ni "verla" ni el timeout de una simulación real tienen sentido — eso se
 * comprueba con capturas, no aquí), juega las tuyas con el modo automático
 * hasta quedar eliminado o coronarte campeón, y comprueba que el cuadro se
 * guarda, se recarga y sigue accesible una vez terminado (a diferencia del
 * draft, un torneo completo NO se borra solo: se queda para poder mirarlo).
 *
 * <p>Nada de esto se ve en una captura: el ciclo completo — generar N-1
 * rivales con mazo fijo, resolver emparejamientos, avanzar de ronda, cerrar
 * el cuadro — sólo se rompe jugando de verdad. Fue también lo que cazó el
 * fallo real de {@code TournamentIO} — ver el javadoc de {@link NeoTournament}.
 *
 * <p>{@code run.cmd tournamentcheck}
 */
public final class TournamentCheck {

    private TournamentCheck() {
    }

    public static void run() {
        final long t0 = System.currentTimeMillis();

        final Deck mine = NeoGame.firstCommanderDeck();
        if (mine == null) {
            System.out.println("  FALLO: no hay ningun mazo de Commander con el que probar.");
            return;
        }

        final NeoTournament tournament = NeoTournament.start(mine, 4, NeoFormat.COMMANDER);
        if (tournament == null) {
            System.out.println("  FALLO: el motor no ha podido generar el cuadro.");
            return;
        }
        final String name = tournament.getName();
        final int size = tournament.getSize();
        System.out.printf(Locale.ROOT, "  Torneo '%s': cuadro de %d (%d rondas)%n",
                name, size, tournament.totalRounds());

        final NeoTournament reloaded = NeoTournament.current();
        final boolean persistOk = reloaded != null && name.equals(reloaded.getName())
                && reloaded.getSize() == size && reloaded.getDeck() != null;
        System.out.println(persistOk
                ? "  OK - el cuadro se guarda y NeoTournament.current() lo recupera igual"
                : "  FALLO - la persistencia no cuadra al recargar");

        int rounds = 0;
        while (!tournament.isOver() && rounds < tournament.totalRounds() + 1) {
            // Las ajenas, al azar e instantaneas -- aqui no hay mesa que
            // enseñar, y "ver la partida" es justo lo que este comprobador
            // no puede probar (necesita ventana).
            for (final int[] pair : tournament.pendingMatches()) {
                if (pair[0] != 0 && pair[1] != 0) {
                    tournament.recordRandom(pair[0], pair[1]);
                }
            }
            if (tournament.isOver()) {
                break;
            }
            final Deck rival = tournament.yourOpponentThisRound();
            if (rival == null) {
                break;
            }
            final NeoGame.Result r = NeoGame.play(mine, 1, NeoMatchUI.Mode.AUTO_PLAY, 90, false,
                    null, null, true, NeoFormat.COMMANDER, java.util.List.of(rival), 1);
            final boolean won = r.winner != null
                    && r.winner.equals(GamePlayerUtil.getGuiPlayer().getName());
            tournament.record(won);
            rounds++;
            System.out.printf(Locale.ROOT, "  Tu partida %d: %s%s%n", rounds, won ? "ganada" : "perdida",
                    r.completed ? "" : " (TIMEOUT, no cuenta como fallo del torneo)");
        }
        // Si has quedado eliminado, el cuadro puede seguir SIN ti (rondas
        // restantes, todas ajenas) hasta salir un campeon.
        for (int i = 0; i < tournament.totalRounds() && !tournament.isOver(); i++) {
            for (final int[] pair : tournament.pendingMatches()) {
                tournament.recordRandom(pair[0], pair[1]);
            }
        }

        final boolean finished = tournament.isOver();
        System.out.println(finished
                ? "  OK - el cuadro se cierra de verdad (" + tournament.getStatus() + ")"
                : "  FALLO - el torneo se ha quedado a medias");

        final boolean stillThere = finished && NeoTournament.current() != null
                && name.equals(NeoTournament.current().getName());
        System.out.println(stillThere
                ? "  OK - un torneo terminado NO se borra solo: se puede seguir mirando el cuadro"
                : "  FALLO - el cuadro ha desaparecido nada mas terminar");

        tournament.abandon();
        final boolean cleaned = NeoTournament.current() == null;
        System.out.println(cleaned
                ? "  OK - abandonar limpia el cuadro y 'torneo actual'"
                : "  FALLO - abandonar no ha limpiado el estado");

        System.out.println();
        System.out.println("  -- Estandar --");
        final Deck standardMine = forge.deck.DeckgenUtil.buildCardGenDeck(
                forge.model.FModel.getFormats().getStandard(), true);
        if (standardMine == null) {
            System.out.println("  FALLO: no se ha podido generar un mazo de Estandar para probar.");
        } else {
            final NeoTournament est = NeoTournament.start(standardMine, 4, NeoFormat.ESTANDAR);
            if (est == null) {
                System.out.println("  FALLO: el cuadro de Estandar no se ha podido montar.");
            } else {
                for (final int[] pair : est.pendingMatches()) {
                    est.recordRandom(pair[0], pair[1]);
                }
                final boolean estOk = est.currentRoundIndex() > 0 || est.isOver();
                System.out.println(estOk
                        ? "  OK - Estandar genera rivales y las ajenas se resuelven al azar sin jugar a mano"
                        : "  FALLO - el cuadro de Estandar no avanza");
                est.abandon();
            }
        }

        System.out.println();
        System.out.println("  -- Pauper --");
        final java.util.List<Deck> pauperDecks = NeoFormat.PAUPER.decks();
        final Deck pauperMine = pauperDecks.isEmpty()
                ? forge.deck.DeckgenUtil.buildCardGenDeck(NeoFormat.PAUPER.poolFormat(), false)
                : pauperDecks.get(0);
        final NeoTournament pau = NeoTournament.start(pauperMine, 4, NeoFormat.PAUPER);
        if (pau == null) {
            System.out.println("  FALLO: el cuadro de Pauper no se ha podido montar.");
        } else {
            boolean allLegal = true;
            for (int i = 1; i < 4; i++) {
                final Deck d = pau.deckOf(i);
                allLegal &= d != null && NeoFormat.PAUPER.poolFormat().isDeckLegal(d);
            }
            System.out.println(allLegal
                    ? "  OK - Pauper: los tres rivales llevan mazos legales de Pauper"
                    : "  FALLO - Pauper: algun rival no es legal en Pauper");
            pau.abandon();
        }

        checkRivalPool(mine);

        System.out.printf(Locale.ROOT, "%n  %ds%n", (System.currentTimeMillis() - t0) / 1000);
    }

    /**
     * Rivales sacados de una lista (Discord, 09-12-2026): con una de dos mazos
     * y un cuadro de 4, los tres rivales salen de ella (uno repetido) y no son
     * tu mazo mientras haya otros; una lista sin nada jugable no monta cuadro.
     */
    private static void checkRivalPool(final Deck mine) {
        System.out.println();
        System.out.println("  -- Rivales de una lista --");
        final java.util.List<Deck> stock = new java.util.ArrayList<>();
        for (final Deck d : NeoFormat.COMMANDER.decks()) {
            if (!NeoFormat.COMMANDER.isMine(d) && !d.getName().equals(mine.getName())) {
                stock.add(d);
            }
        }
        final java.util.List<Deck> pool = TournamentRivals.playable(stock, NeoFormat.COMMANDER);
        if (pool.size() < 2) {
            System.out.println("  FALLO: no hay dos preconstruidos de Commander jugables para probar.");
            return;
        }
        final java.util.List<Deck> two = new java.util.ArrayList<>(pool.subList(0, 2));
        final java.util.List<Deck> withMine = new java.util.ArrayList<>(two);
        withMine.add(mine);
        final NeoTournament t = NeoTournament.start(mine, 4, NeoFormat.COMMANDER, withMine);
        if (t == null) {
            System.out.println("  FALLO: el cuadro con rivales de una lista no se ha podido montar.");
            return;
        }
        final java.util.Set<String> names = new java.util.HashSet<>();
        for (final Deck d : two) {
            names.add(d.getName());
        }
        boolean fromList = true;
        int mineCount = 0;
        final java.util.Set<String> seen = new java.util.HashSet<>();
        for (int i = 1; i < 4; i++) {
            final Deck d = t.deckOf(i);
            if (d == null) {
                fromList = false;
                continue;
            }
            seen.add(d.getName());
            if (d.getName().equals(mine.getName())) {
                mineCount++;
            } else if (!names.contains(d.getName())) {
                fromList = false;
            }
        }
        System.out.println(fromList && seen.containsAll(names) && mineCount <= 1
                ? "  OK - los rivales salen de la lista (los dos mazos, y el tuyo como mucho al final)"
                : "  FALLO - rivales fuera de la lista o tu mazo antes de tiempo: " + seen);
        final NeoTournament reloaded = NeoTournament.current();
        boolean sameAfterReload = reloaded != null;
        for (int i = 1; sameAfterReload && i < 4; i++) {
            sameAfterReload = reloaded.deckOf(i) != null
                    && reloaded.deckOf(i).getName().equals(t.deckOf(i).getName());
        }
        System.out.println(sameAfterReload
                ? "  OK - al recargar, cada rival conserva el mazo de la lista"
                : "  FALLO - al recargar los rivales han cambiado de mazo");
        t.abandon();

        final Deck broken = new Deck("Sin comandante");
        final NeoTournament none = NeoTournament.start(mine, 4, NeoFormat.COMMANDER,
                java.util.List.of(broken));
        System.out.println(none == null
                ? "  OK - una lista sin ningun mazo jugable no monta el cuadro"
                : "  FALLO - una lista sin mazos jugables ha montado un cuadro");
        if (none != null) {
            none.abandon();
        }
    }
}
