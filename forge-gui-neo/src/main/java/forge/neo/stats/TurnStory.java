package forge.neo.stats;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** A game told turn by turn: what each player did, in the words of the table and without repeating itself. */
public final class TurnStory {

    /** What a line is about, in the order they are told. */
    public enum What { DREW, SEARCHED, LAND, CAST, COUNTERED, ENTERED, RETURNED, DISCARDED, DIED, LEFT, HIT, HIT_CARDS, OUT }

    /** One thing, maybe several times: "Zombie ×3", or "Cloud → Atraxa 4". */
    public static final class Item {
        /** The card, or null (damage from no card). */
        public final String card;
        /** Who was hit, or -1. */
        public final int target;
        public int times;
        public int amount;

        Item(final String card, final int target) {
            this.card = card;
            this.target = target;
        }
    }

    public static final class Turn {
        /** Of the whole table. */
        public final int number;
        /** Of its owner. */
        public final int round;
        public final int owner;
        /** By seat: whose turn it is first, and then the rest in the order they acted. */
        public final Map<Integer, Map<What, List<Item>>> did = new LinkedHashMap<>();
        /** By seat: life before and after, only for whoever changed. */
        public final Map<Integer, int[]> life = new TreeMap<>();

        Turn(final int number, final int round, final int owner) {
            this.number = number;
            this.round = round;
            this.owner = owner;
            did.put(owner, new TreeMap<>());
        }

        public List<Item> items(final int seat, final What w) {
            return did.getOrDefault(seat, Map.of()).getOrDefault(w, List.of());
        }

        public int count(final int seat, final What w) {
            return items(seat, w).stream().mapToInt(i -> i.times).sum();
        }

        /** Damage to players. */
        public int damage(final int seat) {
            return items(seat, What.HIT).stream().mapToInt(i -> i.amount).sum();
        }

        private void add(final int seat, final What w, final String card, final int target, final int amount) {
            final List<Item> in = did.computeIfAbsent(seat, s -> new TreeMap<>()).computeIfAbsent(w, x -> new ArrayList<>());
            Item it = null;
            for (final Item i : in) {
                if (i.target == target && java.util.Objects.equals(i.card, card)) {
                    it = i;
                }
            }
            if (it == null) {
                it = new Item(card, target);
                in.add(it);
            }
            it.times++;
            it.amount += amount;
        }
    }

    private TurnStory() {
    }

    public static List<Turn> of(final GameLog g) {
        final TurnOrder order = TurnOrder.of(g);
        final List<Turn> turns = new ArrayList<>();
        for (int t = 1; t <= order.turns(); t++) {
            turns.add(new Turn(t, order.round(t), order.owner(t)));
        }
        // What was played and then entered, or went back to the hand and so left, is told once.
        final Map<Integer, Set<Integer>> played = new java.util.HashMap<>();
        final Map<Integer, Set<Integer>> returned = new java.util.HashMap<>();
        for (final GameLog.Event e : g.events) {
            if (e.k == GameLog.Kind.CAST || e.k == GameLog.Kind.LAND) {
                played.computeIfAbsent(e.t, x -> new HashSet<>()).add(e.i);
            } else if (e.k == GameLog.Kind.RETURN) {
                returned.computeIfAbsent(e.t, x -> new HashSet<>()).add(e.i);
            }
        }
        final Map<Integer, Integer> life = new java.util.HashMap<>();
        for (final GameLog.Event e : g.events) {
            if (e.k == GameLog.Kind.LIFE) {
                final Integer before = life.put(e.p, e.n);
                if (e.t >= 1 && before != null && before != e.n) {
                    final int[] now = turns.get(e.t - 1).life.computeIfAbsent(e.p, p -> new int[] {before, e.n});
                    now[1] = e.n;
                }
                continue;
            }
            if (e.t < 1) {
                continue;
            }
            final Turn t = turns.get(e.t - 1);
            switch (e.k) {
                case DRAW -> t.add(e.p, What.DREW, e.c, -1, 0);
                case FETCH -> t.add(e.p, What.SEARCHED, e.c, -1, 0);
                case LAND -> t.add(e.p, What.LAND, e.c, -1, 0);
                case CAST -> t.add(e.p, What.CAST, e.c, -1, 0);
                case COUNTERED -> t.add(e.p, What.COUNTERED, e.c, -1, 0);
                case RETURN -> t.add(e.p, What.RETURNED, e.c, -1, 0);
                case DISCARD -> t.add(e.p, What.DISCARDED, e.c, -1, 0);
                case ENTER -> {
                    if (!played.getOrDefault(e.t, Set.of()).contains(e.i)) {
                        t.add(e.p, What.ENTERED, e.c, -1, 0);
                    }
                }
                case LEAVE -> {
                    if ("dies".equals(e.x)) {
                        t.add(e.p, What.DIED, e.c, -1, 0);
                    } else if (!returned.getOrDefault(e.t, Set.of()).contains(e.i)) {
                        t.add(e.p, What.LEFT, e.c, -1, 0);
                    }
                }
                case HIT -> t.add(e.p, What.HIT, e.c, e.q == null ? -1 : e.q, e.n);
                case HIT_CARD -> t.add(e.p, What.HIT_CARDS, e.c, -1, e.n);
                case OUT -> t.add(e.p, What.OUT, null, -1, 0);
                default -> {
                }
            }
        }
        return turns;
    }
}
