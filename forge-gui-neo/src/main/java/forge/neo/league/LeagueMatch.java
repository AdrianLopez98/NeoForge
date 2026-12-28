package forge.neo.league;

import java.util.HashMap;
import java.util.Map;

import forge.card.CardRarity;
import forge.card.CardType;
import forge.card.MagicColor;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.neo.deck.DeckEditor;
import forge.neo.match.GameStats;

/**
 * Lo que se sabe de un partido tuyo al acabar: el resultado, lo que hiciste en la
 * mesa ({@link GameStats}, que ya lo llevaba apuntado) y con que mazo. De aqui
 * comen las misiones.
 */
public final class LeagueMatch {

    public final boolean won;
    /** Nadie gana: ni tu ni el (el motor lo da por empate). */
    public final boolean drawn;
    public final int yourGames;
    public final int theirGames;

    /** Turnos tuyos de la ultima partida, y con cuanta vida la acabaste. */
    int turns;
    int life;
    int damage;
    int spells;
    int kills;
    int lifeGained;
    int countered;

    // --- el mazo ---
    String colours = "";
    int rares;
    int creatures;
    boolean craftedInDeck;
    final Map<String, Integer> sets = new HashMap<>();

    // --- el rival, segun la clasificacion de antes del partido (lo pone la liga) ---
    boolean rivalAbove;
    boolean rivalLeads;
    boolean owed;

    public LeagueMatch(final int yourGames, final int theirGames) {
        this.yourGames = yourGames;
        this.theirGames = theirGames;
        this.won = yourGames > theirGames;
        this.drawn = yourGames == theirGames;
    }

    /**
     * El partido que se acaba de jugar en la mesa, o null si no cuenta: lo ha roto el
     * motor, no tu, y se puede volver a jugar. Salirse o rendirse es perderlo.
     */
    public static LeagueMatch of(final forge.neo.match.NeoGame.Result r, final String rival, final boolean bestOfThree) {
        final int theirs = r.gamesWon.getOrDefault(rival, 0);
        int mine = -theirs;
        for (final int n : r.gamesWon.values()) {
            mine += n;
        }
        final LeagueMatch m = score(r.completed, r.youConceded ? Boolean.FALSE : r.youWon, mine, theirs, r.games, bestOfThree);
        return m == null ? null : m.table(r.turns, r.yourLife, r.totals);
    }

    /**
     * Lo mismo leido del partido de Forge, para quien no pasa por {@code NeoGame.play}
     * (Android). Null si no llego a acabar ninguna partida: lo ha roto el motor.
     *
     * @param view tu asiento en la vista, o null
     */
    public static LeagueMatch read(final forge.game.Match m, final forge.game.player.RegisteredPlayer you,
            final forge.game.player.RegisteredPlayer rival, final forge.game.player.PlayerView view, final int turns,
            final boolean bestOfThree) {
        final int games = m == null ? 0 : com.google.common.collect.Iterables.size(m.getOutcomes());
        if (games == 0) {
            return null;
        }
        final Boolean won = forge.neo.match.NeoGame.conceded(m, you) ? Boolean.FALSE
                : forge.neo.deck.DeckRecord.outcome(m, you);
        final LeagueMatch out = score(true, won, m.getGamesWonBy(you.getPlayer()), m.getGamesWonBy(rival.getPlayer()),
                games, bestOfThree);
        return out.table(turns, view == null ? -1 : view.getLife(), GameStats.totalsOf(m, view));
    }

    /**
     * El marcador. Sin ganador hay dos casos que no son lo mismo: un empate de verdad,
     * con todas las partidas jugadas, y <b>haberse ido entre dos partidas</b> de un al
     * mejor de tres, que es perder como irse a mitad de una (si no, perder la primera y
     * salir valia un empate, con sus creditos).
     *
     * @param youWon null si nadie ha ganado el partido
     * @return null si lo ha roto el motor
     */
    static LeagueMatch score(final boolean completed, final Boolean youWon, final int mine, final int theirs,
            final int games, final boolean bestOfThree) {
        final int need = bestOfThree ? 2 : 1;
        if (Boolean.TRUE.equals(youWon)) {
            return new LeagueMatch(need, Math.min(theirs, need - 1));
        }
        if (Boolean.FALSE.equals(youWon)) {
            return lost(Math.min(mine, need - 1), bestOfThree);
        }
        if (!completed) {
            return null;
        }
        if (mine != theirs || bestOfThree && games < 3) {
            return lost(Math.min(mine, need - 1), bestOfThree);
        }
        final int each = Math.min(mine, need - 1);
        return new LeagueMatch(each, each);
    }

    /** Perdido, con las partidas que llevaras ganadas. */
    public static LeagueMatch lost(final int yourGames, final boolean bestOfThree) {
        return new LeagueMatch(yourGames, bestOfThree ? 2 : 1);
    }

    /**
     * Lo de la mesa.
     *
     * @param gameTurns los turnos de la partida, contando los de los dos
     * @param totals lo que hiciste, o null si no se pudo leer
     */
    public LeagueMatch table(final int gameTurns, final int yourLife, final GameStats.Totals totals) {
        turns = (gameTurns + 1) / 2;
        life = yourLife;
        if (totals != null) {
            damage = totals.damage();
            spells = totals.spells();
            kills = totals.kills();
            lifeGained = totals.lifeGained();
            countered = totals.countered();
        }
        return this;
    }

    LeagueMatch deck(final Deck deck, final java.util.Set<String> crafted) {
        byte mask = 0;
        for (final PaperCard c : LeagueDecks.cardsOf(deck)) {
            final CardType type = c.getRules().getType();
            if (type.isLand()) {
                continue;
            }
            mask |= c.getRules().getColor().getColor();
            rares += c.getRarity() == CardRarity.Rare || c.getRarity() == CardRarity.MythicRare ? 1 : 0;
            creatures += type.isCreature() ? 1 : 0;
            sets.merge(c.getEdition(), 1, Integer::sum);
            craftedInDeck |= !DeckEditor.isFreeBasic(c) && crafted.contains(c.getName());
        }
        final StringBuilder sb = new StringBuilder();
        for (final byte k : new byte[] {MagicColor.WHITE, MagicColor.BLUE, MagicColor.BLACK, MagicColor.RED,
                MagicColor.GREEN}) {
            if ((mask & k) != 0) {
                sb.append("WUBRG".charAt(indexOf(k)));
            }
        }
        colours = sb.toString();
        return this;
    }

    private static int indexOf(final byte colour) {
        return colour == MagicColor.WHITE ? 0 : colour == MagicColor.BLUE ? 1 : colour == MagicColor.BLACK ? 2
                : colour == MagicColor.RED ? 3 : 4;
    }
}
