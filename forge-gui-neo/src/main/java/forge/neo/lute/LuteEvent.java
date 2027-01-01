package forge.neo.lute;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import forge.card.CardEdition;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import forge.neo.draft.DraftDeckContext;
import forge.neo.league.LeagueMatch;
import forge.neo.lute.LuteTournament.Match;
import forge.neo.lute.LuteTournament.Result;

/**
 * Un torneo abierto: lo que se puede hacer ahora y hacerlo. Las pantallas del PC y de
 * Android solo hablan con esto; cada cosa que cambia se guarda en el acto, y si no se
 * puede guardar no cambia.
 */
public final class LuteEvent {

    public static final int YOU = 0;

    /** Que toca. */
    public enum Step {
        /** El mazo no se puede jugar todavia. */
        DECK,
        /** Tienes partido. */
        PLAY,
        /** Hay que decidir que cartas cambian de manos, y hasta entonces no se sigue. */
        ANTE,
        /** Faltan partidos de los demas en esta ronda. */
        ROUND,
        OVER
    }

    /** Lo que ha traido una ronda al cerrarse. */
    public record News(List<LuteRewardCards.Award> awards) {

        public News {
            awards = List.copyOf(awards);
        }

        /** Lo que te has llevado de una manera ({@code ANTE}: lo que has ganado tu, no lo que entregas). */
        public List<PaperCard> gained(final LuteRewardCards.Kind kind) {
            final List<PaperCard> out = new ArrayList<>();
            for (final LuteRewardCards.Award a : awards) {
                if (a.kind() == kind && a.player() == YOU) {
                    out.addAll(a.cards());
                }
            }
            return out;
        }

        public List<PaperCard> lost() {
            final List<PaperCard> out = new ArrayList<>();
            for (final LuteRewardCards.Award a : awards) {
                if (a.kind() == LuteRewardCards.Kind.ANTE && a.player() != YOU && a.loser() == YOU) {
                    out.addAll(a.cards());
                }
            }
            return out;
        }

        public boolean isEmpty() {
            return awards.stream().noneMatch(a -> a.involves(YOU) && !a.cards().isEmpty());
        }
    }

    private final LuteEvents home;
    private final String id;
    private final String name;
    private final LutePracticeSession session;
    private boolean closing;

    LuteEvent(final LuteEvents home, final String id, final String name, final LutePracticeSession session) {
        this.home = home;
        this.id = id;
        this.name = name;
        this.session = session;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public LutePracticeSession session() {
        return session;
    }

    public LuteTournament tournament() {
        return session.tournament();
    }

    /** Falso si el disco no deja: lo que se acaba de hacer no se ha quedado. */
    public synchronized boolean save() {
        try {
            home.store(id).save(session);
            return true;
        } catch (final IOException | RuntimeException e) {
            System.err.println("[lute] no se ha guardado: " + e);
            e.printStackTrace();
            return false;
        }
    }

    // ------------------------------------------------------------------
    //  Que toca
    // ------------------------------------------------------------------

    public Step step() {
        if (session.pendingAnte() != null) {
            return Step.ANTE;
        }
        if (tournament().finished()) {
            return Step.OVER;
        }
        return yours() == null ? Step.ROUND : ready() ? Step.PLAY : Step.DECK;
    }

    /** Tu partido de esta ronda si esta por jugar, o null. */
    public Match yours() {
        return tournament().pending().stream().filter(LuteEvent::isYours).findFirst().orElse(null);
    }

    public static boolean isYours(final Match m) {
        return m.first() == YOU || m.second() == YOU;
    }

    public static int rivalIn(final Match m) {
        return m.first() == YOU ? m.second() : m.first();
    }

    /** Los de los demas que faltan en esta ronda. */
    public List<Match> others() {
        return tournament().pending().stream().filter(m -> !isYours(m)).toList();
    }

    /** Ya no te quedan partidos en este torneo, aunque siga. */
    public boolean out() {
        return !tournament().finished() && !tournament().hasPotentialFutureMatch(YOU);
    }

    public Result resultOf(final Match m) {
        return tournament().history().stream().filter(r -> r.match().equals(m)).findFirst().orElse(null);
    }

    public LuteTournament.Standing you() {
        return tournament().standings().stream().filter(s -> s.id() == YOU).findFirst().get();
    }

    /** Tu puesto: el de ahora, o el final si ya ha acabado. */
    public int place() {
        final List<LuteTournament.Standing> all = tournament().finalStandings();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).id() == YOU) {
                return i + 1;
            }
        }
        return all.size();
    }

    public LuteSetup.Style style() {
        return session.battleRoyal() ? LuteSetup.Style.ROYALE : session.sharedStock() ? LuteSetup.Style.RESERVE
                : session.rewards().ante() ? LuteSetup.Style.ANTE
                : session.rewards().victory().enabled() || session.rewards().reinforcement() || session.tradeConfig().enabled()
                        ? LuteSetup.Style.LOOT : LuteSetup.Style.SEALED;
    }

    public boolean bestOfThree() {
        return tournament().settings().matchFormat() == LuteMatchSeries.Format.BO3;
    }

    // ------------------------------------------------------------------
    //  El mazo
    // ------------------------------------------------------------------

    public Deck deck() {
        return session.humanDeck();
    }

    /** El editor de siempre, con lo que tienes. Al guardar en el se guarda el torneo. */
    public DraftDeckContext editor() {
        return session.editorContext(this::save);
    }

    public boolean ready() {
        return session.deckProblem() == null;
    }

    public int cardsMissing() {
        return Math.max(0, session.settings().deckSize() - deck().getMain().countAll());
    }

    /** El que montaria un rival con tus cartas. Falso si no da. */
    public synchronized boolean autoDeck() {
        final List<PaperCard> cards = session.owned(YOU);
        final int size = session.settings().deckSize();
        final CardPool built = LuteDeckBuilder.build(cards, session.players().get(YOU).edition(), size);
        if (built == null || built.countAll() != size) {
            return false;
        }
        final Deck before = new Deck(deck());
        final Deck out = new Deck(before.getName());
        out.getMain().add(built.toFlatList());
        final List<PaperCard> rest = new ArrayList<>(cards);
        for (final PaperCard p : built.toFlatList()) {
            rest.remove(p);
        }
        out.getOrCreate(DeckSection.Sideboard).add(rest);
        session.restoreHumanDeck(out);
        if (save()) {
            return true;
        }
        session.restoreHumanDeck(before);
        return false;
    }

    // ------------------------------------------------------------------
    //  Los partidos
    // ------------------------------------------------------------------

    /**
     * Tu partido ha acabado.
     *
     * @param m el marcador, o null si lo ha roto el motor: no cuenta y se vuelve a jugar
     * @param played los dos mazos con los que se acabo, el tuyo y el del rival: de ahi sale el botin
     */
    public synchronized News finish(final LeagueMatch m, final List<Deck> played) {
        final Match pairing = yours();
        return pairing == null ? null
                : record(LuteMatchResults.of(tournament().settings(), pairing, m), played.get(0), played.get(1));
    }

    /** Te has ido a mitad: perdido. */
    public synchronized News concede() {
        final Match pairing = yours();
        return pairing == null ? null : record(LuteMatchResults.conceded(pairing), deck(),
                session.players().get(rivalIn(pairing)).deck());
    }

    /** Uno de los demas, visto en la mesa hasta el final. */
    public synchronized News watched(final Match pairing, final int first, final int second) {
        final Result r = LuteMatchResults.of(tournament().settings(), pairing, first, second, true);
        return r == null ? quick(pairing) : record(r, null, null);
    }

    /** Uno de los demas, sin verlo. Sale siempre el mismo para ese partido: volver a entrar no lo repite. */
    public synchronized News quick(final Match pairing) {
        return isYours(pairing) || !tournament().pending().contains(pairing) ? null
                : record(LuteQuickResult.of(session, pairing), null, null);
    }

    /** Todos los que faltan de la ronda. */
    public synchronized News closeRound() {
        final List<LuteRewardCards.Award> got = new ArrayList<>();
        // Se guarda una vez y no quince: si se corta a la mitad, salen los mismos resultados.
        closing = true;
        try {
            for (final Match m : others()) {
                final News n = quick(m);
                if (n == null) {
                    break;
                }
                got.addAll(n.awards());
            }
        } finally {
            closing = false;
        }
        save();
        return new News(got);
    }

    /** Null si no se ha podido apuntar: el partido sigue por jugar. */
    private News record(final Result r, final Deck yours, final Deck theirs) {
        if (r == null) {
            return null;
        }
        try {
            LutePracticeSession.LootSnapshot played = null;
            if (session.usesOpponentLoot()) {
                final boolean first = r.match().first() == YOU;
                final Deck a = yours == null ? deckOf(r.match().first()) : first ? yours : theirs;
                final Deck b = yours == null ? deckOf(r.match().second()) : first ? theirs : yours;
                try {
                    played = session.freezeLoot(r.match(), a, b);
                } catch (final RuntimeException e) {
                    // Al cerrar la mesa de golpe los mazos pueden no estar enteros: valen los de antes.
                    System.err.println("[lute] sin los mazos de la mesa: " + e.getMessage());
                    played = session.freezeLoot(r.match(), deckOf(r.match().first()), deckOf(r.match().second()));
                }
                if (isYours(r.match()) && session.stageAnteChoice(r, played)) {
                    save();
                    return new News(List.of());
                }
            }
            return settle(r, played);
        } catch (final RuntimeException e) {
            System.err.println("[lute] el partido no se ha podido apuntar: " + e);
            e.printStackTrace();
            return null;
        }
    }

    private News settle(final Result r, final LutePracticeSession.LootSnapshot played) {
        final List<LuteRewardCards.Award> got = session.recordTournament(r, catalog(), played);
        if (!closing) {
            save();
        }
        return new News(got);
    }

    private Deck deckOf(final int seat) {
        return seat == YOU ? deck() : session.players().get(seat).deck();
    }

    private List<LutePools.Card<PaperCard>> cards;

    /** De donde salen las cartas que se ganan o se cambian. Del monton comun, si lo hay, no hace falta. */
    private List<LutePools.Card<PaperCard>> catalog() {
        if (session.sharedStock()) {
            return List.of();
        }
        if (cards == null) {
            cards = LuteForgeCatalog.cards(session.settings().sets());
        }
        return cards;
    }

    // ------------------------------------------------------------------
    //  La apuesta
    // ------------------------------------------------------------------

    /** Cuantas hay que elegir. */
    public int anteTotal() {
        return session.pendingAntePlan().total();
    }

    /** Las que se pueden elegir ahora, con esas ya elegidas. Las del principio son las del mazo. */
    public List<LuteAnte.Pick> anteOptions(final List<LuteAnte.Pick> chosen) {
        return session.pendingAntePlan().options(chosen);
    }

    /** Lo ganas tu (eliges de las suyas) o lo pagas tu (eliges de las tuyas). */
    public boolean anteIsYours() {
        return session.humanClaimsAnte();
    }

    public int anteRival() {
        return rivalIn(session.pendingAnte().result().match());
    }

    /** Null si esas no valen. */
    public synchronized News ante(final List<LuteAnte.Pick> chosen) {
        try {
            final Result r = session.pendingAnte().result();
            return settle(r, session.chosenAnte(chosen));
        } catch (final RuntimeException e) {
            System.err.println("[lute] la apuesta no vale: " + e);
            return null;
        }
    }

    // ------------------------------------------------------------------
    //  Los cambios
    // ------------------------------------------------------------------

    public boolean trades() {
        return session.tradeConfig().enabled();
    }

    /** Cuantos te quedan en esta ronda. */
    public int tradesLeft() {
        return session.canTrade() ? Math.max(0, session.tradeConfig().limit() - session.tradesUsed(YOU)) : 0;
    }

    /** Lo que recibes, o null si no se puede. */
    public synchronized List<PaperCard> trade(final List<PaperCard> offer, final LuteTradeCards.Color colour,
            final LuteTradeCards.Direction direction) {
        final LutePracticeSession.DeckState decks = session.deckState();
        final List<PaperCard> owned = session.owned(YOU);
        final LuteTradeCards.Trade t;
        try {
            t = session.trade(offer, colour, direction, catalog());
        } catch (final RuntimeException e) {
            System.err.println("[lute] el cambio no vale: " + e.getMessage());
            return null;
        }
        if (!save()) {
            session.rollbackTrade(t, decks, owned);
            return null;
        }
        return t.receivedCards();
    }

    /** Las tuyas que se pueden cambiar: las tierras basicas, no. Primero las que no llevas en el mazo. */
    public List<PaperCard> tradeable() {
        final List<PaperCard> out = new ArrayList<>();
        for (final PaperCard p : session.owned(YOU)) {
            if (!p.getRules().getType().isBasicLand()) {
                out.add(p);
            }
        }
        return out;
    }

    // ------------------------------------------------------------------
    //  Seguir
    // ------------------------------------------------------------------

    public boolean canContinue() {
        return session.series() != null && session.canContinueSeries();
    }

    /** El torneo siguiente de la serie, o null si no se ha podido. */
    public synchronized LuteEvent next() {
        try {
            return save() ? home.next(this) : null;
        } catch (final IOException | RuntimeException e) {
            System.err.println("[lute] no se ha podido seguir: " + e);
            e.printStackTrace();
            return null;
        }
    }

    /** La expansion de donde sale el sobre de consuelo, o null si no es un sobre. */
    public CardEdition recoverySet() {
        return session.rewards().reinforcementPacks().keySet().stream().findFirst()
                .map(c -> forge.model.FModel.getMagicDb().getEditions().get(c)).orElse(null);
    }

    static Random random(final LutePracticeSession s, final Match m) {
        final Random r = new Random(java.util.Arrays.hashCode(new long[] {s.seed(), m.round(), m.table(), m.first(),
                m.second()}));
        r.nextLong();
        r.nextLong();
        return r;
    }
}
