package forge.neo.lute;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import forge.deck.Deck;
import forge.item.PaperCard;
import forge.neo.lute.LuteTradeCards.Color;
import forge.neo.lute.LuteTradeCards.Direction;

/**
 * Elegir unas cuantas cartas: las de la apuesta o las que das en un cambio. Dice cuales
 * hay, cuales se pueden tocar y cuando basta; la pantalla solo las pinta. Cada carta sale
 * una vez aunque tengas varias copias, y cada toque coge una mas.
 */
public abstract class LutePick {

    protected final List<PaperCard> picked = new ArrayList<>();

    /** Las que se ensenyan, sin repetir. */
    public abstract List<PaperCard> cards();

    /** Cuantas hay que coger. */
    public abstract int total();

    /** Se puede coger una copia (mas) de esa. */
    public abstract boolean can(PaperCard card);

    public int count(final PaperCard card) {
        return java.util.Collections.frequency(picked, card);
    }

    public List<PaperCard> picked() {
        return List.copyOf(picked);
    }

    public boolean complete() {
        return total() > 0 && picked.size() == total();
    }

    /** Coge una copia; si no puede ser y ya tenia, las suelta. */
    public void touch(final PaperCard card) {
        if (can(card)) {
            picked.add(card);
        } else {
            picked.removeIf(card::equals);
        }
    }

    public void clear() {
        picked.clear();
    }

    // ------------------------------------------------------------------

    /** Las cartas que cambian de manos tras un partido con apuesta. */
    public static final class Ante extends LutePick {

        private final LuteEvent event;

        public Ante(final LuteEvent event) {
            this.event = event;
        }

        /** Las mismas, con el sitio de donde salen. Quitar una puede dejar fuera a las que iban detras. */
        private List<LuteAnte.Pick> picks() {
            final List<LuteAnte.Pick> out = new ArrayList<>();
            for (final PaperCard c : List.copyOf(picked)) {
                final LuteAnte.Pick p = find(event.anteOptions(out), c);
                if (p == null) {
                    picked.remove(c);
                } else {
                    out.add(p);
                }
            }
            return out;
        }

        private static LuteAnte.Pick find(final List<LuteAnte.Pick> in, final PaperCard c) {
            return in.stream().filter(p -> p.card().equals(c)).findFirst().orElse(null);
        }

        @Override
        public List<PaperCard> cards() {
            final LinkedHashSet<PaperCard> out = new LinkedHashSet<>();
            event.anteOptions(List.of()).forEach(p -> out.add(p.card()));
            final List<LuteAnte.Pick> now = picks();
            now.forEach(p -> out.add(p.card()));
            if (now.size() < total()) {
                event.anteOptions(now).forEach(p -> out.add(p.card()));
            }
            return List.copyOf(out);
        }

        @Override
        public int total() {
            return event.anteTotal();
        }

        @Override
        public boolean can(final PaperCard card) {
            final List<LuteAnte.Pick> now = picks();
            return now.size() < total() && find(event.anteOptions(now), card) != null;
        }

        /** Las entrega. Null si no valen. */
        public LuteEvent.News confirm() {
            return event.ante(picks());
        }
    }

    // ------------------------------------------------------------------

    /** Los cuatro cambios que hay. */
    public enum Deal {
        /** Varias por otra de su rareza, la que salga. */
        ANY(Direction.SAME),
        /** Varias por otra de su rareza del color que quieras. */
        COLOUR(Direction.SAME),
        /** Varias por una de la rareza de arriba. */
        UP(Direction.UP),
        /** Una por varias de la rareza de abajo. */
        DOWN(Direction.DOWN);

        private final Direction direction;

        Deal(final Direction direction) {
            this.direction = direction;
        }
    }

    /** Los colores que se pueden pedir: el que sea, solo o con otros. */
    public static final List<Color> COLOURS = List.of(Color.WHITE_MIX, Color.BLUE_MIX, Color.BLACK_MIX, Color.RED_MIX,
            Color.GREEN_MIX, Color.COLORLESS);

    public static final class Trade extends LutePick {

        private final LuteEvent event;
        private final Map<PaperCard, Integer> owned = new HashMap<>();
        private final Map<PaperCard, Integer> played = new HashMap<>();
        private final List<PaperCard> order = new ArrayList<>();
        private Deal deal = Deal.ANY;
        private Color colour = Color.WHITE_MIX;

        public Trade(final LuteEvent event) {
            this.event = event;
            final Deck d = event.deck();
            for (final PaperCard c : event.tradeable()) {
                if (LuteTradeCards.rarity(c) != null && owned.merge(c, 1, Integer::sum) == 1) {
                    order.add(c);
                    played.put(c, d.getMain().count(c));
                }
            }
            // Delante las que no llevas en el mazo, y dentro de eso de la mas comun a la mas rara.
            order.sort(java.util.Comparator.<PaperCard, Boolean>comparing(c -> spare(c) == 0)
                    .thenComparing(c -> -LuteTradeCards.rarity(c).ordinal())
                    .thenComparing(c -> c.getName()));
        }

        LuteEvent event() {
            return event;
        }

        public Deal deal() {
            return deal;
        }

        public void deal(final Deal d) {
            deal = d;
            clear();
        }

        public Color colour() {
            return colour;
        }

        public void colour(final Color c) {
            colour = c;
        }

        public int owned(final PaperCard c) {
            return owned.getOrDefault(c, 0);
        }

        /** Las copias que no llevas en el mazo. */
        public int spare(final PaperCard c) {
            return owned(c) - played.getOrDefault(c, 0);
        }

        /** Las que dan por lo que pides. */
        public int gives() {
            return event.session().tradeConfig().payout(deal.direction);
        }

        @Override
        public List<PaperCard> cards() {
            return order.stream().filter(c -> deal.direction.target(LuteTradeCards.rarity(c)) != null).toList();
        }

        @Override
        public int total() {
            return cost(deal);
        }

        public int cost(final Deal d) {
            return event.session().tradeConfig().cost(d == Deal.COLOUR ? Color.WHITE : Color.ANY, d.direction);
        }

        @Override
        public boolean can(final PaperCard card) {
            return picked.size() < total() && count(card) < owned(card)
                    && deal.direction.target(LuteTradeCards.rarity(card)) != null
                    && (picked.isEmpty() || LuteTradeCards.rarity(picked.get(0)) == LuteTradeCards.rarity(card));
        }

        /** Lo que recibes, o null si no se ha podido. */
        public List<PaperCard> confirm() {
            return event.trade(picked(), deal == Deal.COLOUR ? colour : Color.ANY, deal.direction);
        }
    }
}
