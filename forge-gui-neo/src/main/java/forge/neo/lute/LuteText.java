package forge.neo.lute;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import forge.card.CardEdition;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.NeoText;
import forge.neo.look.NeoLook;
import forge.neo.lute.LuteTournament.Match;
import forge.neo.lute.LuteTournament.Result;

/** Como se cuenta un torneo, en el PC y en Android. */
public final class LuteText {

    private LuteText() {
    }

    public static String style(final LuteSetup.Style s) {
        return NeoText.get("lute.style." + s.name());
    }

    public static String styleNote(final LuteSetup.Style s) {
        return NeoText.get("lute.style." + s.name() + ".desc");
    }

    public static String format(final LuteSetup.Format f) {
        return NeoText.get("lute.format." + f.name());
    }

    public static String formatNote(final LuteSetup s) {
        return s.style() == LuteSetup.Style.ROYALE ? NeoText.get("lute.format.ROYALE.desc")
                : NeoText.get("lute.format." + s.format().name() + ".desc", s.swissRounds());
    }

    public static String run(final LuteSeries.Mode m) {
        return NeoText.get("lute.run." + m.name());
    }

    public static String runNote(final LuteSeries.Mode m) {
        return NeoText.get("lute.run." + m.name() + ".desc");
    }

    public static String name(final LuteEvent e, final int id) {
        if (id != LuteEvent.YOU) {
            return e.session().playerName(id);
        }
        final String me = NeoLook.playerName();
        return me == null || me.isBlank() ? NeoText.get("stats.you") : me;
    }

    private static String format(final LuteEvent e) {
        final LuteTournament.Settings s = e.tournament().settings();
        return switch (s.format()) {
            case ELIMINATION -> format(s.lossLimit() == 1 ? LuteSetup.Format.SINGLE : LuteSetup.Format.DOUBLE);
            case SWISS -> format(LuteSetup.Format.SWISS);
            case ROUND_ROBIN -> format(LuteSetup.Format.ROUND_ROBIN);
            default -> "";
        };
    }

    /** "Botin · Doble eliminacion · 8 jugadores". */
    public static String kind(final LuteEvent e) {
        final List<String> out = new ArrayList<>();
        out.add(style(e.style()));
        if (!format(e).isEmpty()) {
            out.add(format(e));
        }
        out.add(NeoText.get("lute.players.n", e.tournament().settings().players()));
        if (e.session().series() != null) {
            out.add(NeoText.get("lute.run.number", run(e.session().progression()), e.session().series().number()));
        }
        return String.join("   \u00b7   ", out);
    }

    /** Por donde va. */
    public static String where(final LuteEvent e) {
        if (e.tournament().finished()) {
            return place(e);
        }
        return NeoText.get("lute.round", e.tournament().round().number()) + "   \u00b7   " + score(e, LuteEvent.YOU)
                + (e.out() ? "   \u00b7   " + NeoText.get("lute.out") : "");
    }

    /** "3-1", o con los empates detras si los hay. */
    public static String score(final LuteEvent e, final int id) {
        final LuteTournament.Standing s = e.tournament().standings().stream().filter(x -> x.id() == id).findFirst().get();
        return s.wins() + "-" + s.losses() + (s.draws() > 0 ? "-" + s.draws() : "");
    }

    public static boolean champion(final LuteEvent e) {
        return e.tournament().champions().contains(LuteEvent.YOU);
    }

    public static String place(final LuteEvent e) {
        return champion(e) ? NeoText.get("lute.place.first", e.tournament().settings().players())
                : NeoText.get("lute.place", e.place(), e.tournament().settings().players());
    }

    /** El titular del final. */
    public static String verdict(final LuteEvent e) {
        final List<Integer> who = e.tournament().champions();
        return champion(e) ? NeoText.get("lute.champion.you")
                : NeoText.get("lute.champion", who.isEmpty() ? "" : name(e, who.get(0)));
    }

    /** Debajo: que pasa ahora con la serie, o null si era un torneo suelto. */
    public static String fate(final LuteEvent e) {
        final LuteSeries s = e.session().series();
        if (s == null) {
            return null;
        }
        final long titles = s.prior().get(LuteEvent.YOU).championships() + (champion(e) ? 1 : 0);
        final String key = s.mode() == LuteSeries.Mode.CAREER ? "lute.fate.career"
                : e.canContinue() ? "lute.fate.alive" : "lute.fate.dead";
        return NeoText.get(key, s.number(), titles, s.qualifyingPlaces());
    }

    /** El marcador de un partido, visto desde el primero: "2 - 1". */
    public static String games(final Result r) {
        int a = 0;
        int b = 0;
        for (final LuteMatchSeries.Outcome o : r.games()) {
            a += o == LuteMatchSeries.Outcome.FIRST ? 1 : 0;
            b += o == LuteMatchSeries.Outcome.SECOND ? 1 : 0;
        }
        if (a + b == 0 && r.decisive()) {
            // Abandonado: no hay partidas que contar.
            a = r.outcome() == LuteMatchSeries.Outcome.FIRST ? 1 : 0;
            b = 1 - a;
        }
        return a + " - " + b;
    }

    /** Quien lo ha ganado, o -1. */
    public static int winner(final Result r) {
        return r == null || !r.decisive() ? -1 : r.outcome() == LuteMatchSeries.Outcome.FIRST ? r.match().first()
                : r.match().second();
    }

    /** Por que no tienes partido. */
    public static String idle(final LuteEvent e) {
        final Integer bye = e.tournament().round() == null ? null : e.tournament().round().bye();
        if (bye != null && bye == LuteEvent.YOU) {
            return NeoText.get("lute.bye");
        }
        return NeoText.get(e.out() ? "lute.idle.out" : "lute.idle.wait");
    }

    public static List<Match> roundOf(final LuteEvent e, final int number) {
        final List<Match> out = new ArrayList<>();
        if (e.tournament().round() != null && e.tournament().round().number() == number) {
            out.addAll(e.tournament().round().matches());
        } else {
            e.tournament().history().stream().map(Result::match).filter(m -> m.round() == number).forEach(out::add);
        }
        out.sort(java.util.Comparator.<Match>comparingInt(m -> LuteEvent.isYours(m) ? 0 : 1).thenComparingInt(Match::table));
        return out;
    }

    public static String deck(final LuteEvent e) {
        final int missing = e.cardsMissing();
        return e.ready() ? NeoText.get("lute.deck.ready", e.deck().getMain().countAll())
                : missing > 0 ? NeoText.get("lute.deck.missing", missing) : NeoText.get("lute.deck.wrong");
    }

    /** Las reglas de este torneo, una por renglon. */
    public static List<String> rules(final LuteEvent e) {
        final List<String> out = new ArrayList<>();
        out.add(NeoText.get(e.bestOfThree() ? "series.games.3" : "series.games.1"));
        final LuteRewardConfig w = e.session().rewards();
        if (e.style() == LuteSetup.Style.ROYALE) {
            out.add(NeoText.get("lute.rule.royale"));
        }
        if (w.ante()) {
            out.add(NeoText.get(w.winnerChoosesAnte() ? "lute.rule.ante.WINNER"
                    : w.choosesAnte() ? "lute.rule.ante.LOSER" : "lute.rule.ante.CHANCE"));
        } else if (w.victory().enabled()) {
            out.add(NeoText.get(e.session().sharedStock() ? "lute.rule.prize.reserve" : "lute.rule.prize"));
        }
        if (w.reinforcement()) {
            final CardEdition set = e.recoverySet();
            out.add(set == null ? NeoText.get("lute.rule.recovery.reserve")
                    : NeoText.get("lute.rule.recovery", set.getName()));
        }
        if (e.trades()) {
            out.add(NeoText.get("lute.rule.trades", e.session().tradeConfig().limit()));
        }
        if (e.session().sharedStock()) {
            out.add(NeoText.get("lute.rule.reserve", e.session().sharedCopies()));
        }
        return out;
    }

    public static String sets(final LuteEvent e) {
        return e.session().settings().sets().stream().map(c -> {
            final CardEdition ed = FModel.getMagicDb().getEditions().get(c);
            return ed == null ? c : ed.getName();
        }).collect(Collectors.joining(", "));
    }

    public static String rarity(final PaperCard c) {
        final LutePools.Rarity r = LuteTradeCards.rarity(c);
        return r == null ? "" : NeoText.get("lute.rarity." + r.name());
    }

    public static String deal(final LutePick.Trade t, final LutePick.Deal d) {
        return NeoText.get("lute.trade." + d.name(), t.cost(d),
                t.event().session().tradeConfig().payout(LuteTradeCards.Direction.DOWN));
    }

    public static String colour(final LuteTradeCards.Color c) {
        return NeoText.get("lute.colour." + (c == LuteTradeCards.Color.COLORLESS ? "C" : switch (c.mask()) {
            case 1 -> "W";
            case 2 -> "U";
            case 4 -> "B";
            case 8 -> "R";
            default -> "G";
        }));
    }

    /** Para pegarlo donde sea. */
    public static String share(final LuteEvent e) {
        final StringBuilder b = new StringBuilder("L.U.T.E. \u00b7 Neo Forge\n");
        b.append(kind(e).replaceAll(" +", " ")).append('\n');
        b.append(place(e)).append(" \u00b7 ").append(score(e, LuteEvent.YOU)).append('\n');
        return b.append(sets(e)).toString();
    }
}
