package forge.neo.league;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * <b>Una mision</b>: tienes tres a la vez y otra para toda la temporada. Se guarda
 * que hay que hacer, cuanto llevas y que da; la frase la escribe la pantalla, en
 * el idioma que toque.
 *
 * <p>Todas se miran con lo que ya sabe la liga o con lo que queda apuntado al
 * acabar la partida ({@link LeagueMatch}): ninguna le pregunta nada al motor
 * mientras se juega.
 */
public final class LeagueMission {

    /** Que se cobra. */
    public enum Prize {
        PACKS, CREDITS, DUST
    }

    /** Que hay que hacer. */
    public enum Kind {
        // --- resultados ---
        WIN(3, 5, 1), STREAK(2, 3, 2),
        /** Ganar a alguien que va por delante de ti en la clasificacion. */
        UPSET(1, 2, 2),
        /** Ganar al primero. */
        LEADER(1, 1, 3),
        /** Ganar a alguien que ya te ha ganado. */
        REVENGE(1, 1, 2),
        /** Ganar sin perder ninguna partida (al mejor de tres). */
        SWEEP(1, 2, 2),
        /** Acabar jornadas en puestos de ascenso. */
        TOP_TWO(2, 3, 2),
        // --- como se gana ---
        /** Ganar en tantos turnos tuyos, o menos. */
        FAST(6, 8, 2),
        /** Ganar una partida que llegue a tantos turnos tuyos. */
        LONG(10, 14, 1),
        /** Ganar con tanta vida, o mas. */
        HEALTHY(15, 20, 1),
        /** Ganar con tanta vida, o menos. */
        CLOSE(5, 8, 2),
        // --- lo que haces en la mesa, sumando partidas ---
        DAMAGE(40, 80, 1), SPELLS(25, 45, 1), KILLS(8, 16, 1), LIFE(10, 25, 1), COUNTER(2, 4, 2),
        // --- con que mazo ---
        /** Ganar con un mazo que lleve ese color ({@link LeagueMission#arg}). */
        COLOUR(1, 2, 1),
        ONE_COLOUR(1, 1, 2),
        /** Ganar con un mazo con tantas raras y miticas, o menos. */
        HUMBLE(3, 6, 2),
        CREATURES(18, 24, 1), FEW_CREATURES(8, 12, 2),
        /** Ganar con tantas cartas de una expansion ({@link LeagueMission#arg}). */
        SET(8, 14, 1),
        /** Ganar con una carta fabricada en el mazo. */
        CRAFTED(1, 1, 1),
        // --- fuera de la mesa ---
        OPEN(3, 6, 1), CRAFT(1, 3, 1),
        /** Ver entero un partido de otros. */
        WATCH(1, 1, 1),
        // --- de temporada: una, y para todo el anyo ---
        SEASON_WINS(4, 5, 3), SEASON_PROMOTE(1, 1, 4), SEASON_STAY(1, 1, 3), SEASON_UPSETS(3, 3, 4),
        SEASON_STREAK(4, 4, 4);

        final int min;
        final int max;
        /** Lo que cuesta, de 1 a 4: de ahi sale el premio. */
        final int effort;

        Kind(final int min, final int max, final int effort) {
            this.min = min;
            this.max = max;
            this.effort = effort;
        }

        boolean season() {
            return name().startsWith("SEASON_");
        }

        /** Si el numero es una condicion ("en 6 turnos o menos") y no algo que se cuenta. */
        public boolean condition() {
            switch (this) {
                case FAST:
                case LONG:
                case HEALTHY:
                case CLOSE:
                case HUMBLE:
                case CREATURES:
                case FEW_CREATURES:
                case SET:
                    return true;
                default:
                    return false;
            }
        }
    }

    public final Kind kind;
    public final int target;
    /** El color (W, U, B, R, G) o la expansion, segun cual sea; vacio en las demas. */
    public final String arg;
    public final Prize prize;
    public final int amount;
    int progress;

    LeagueMission(final Kind kind, final int target, final String arg, final Prize prize, final int amount,
                  final int progress) {
        this.kind = kind;
        this.target = target;
        this.arg = arg;
        this.prize = prize;
        this.amount = amount;
        this.progress = progress;
    }

    public int progress() {
        return progress;
    }

    /** Cuanto hay que juntar: las que son una condicion se cumplen de una vez. */
    public int goal() {
        return kind.condition() ? 1 : target;
    }

    public boolean done() {
        return progress >= goal();
    }

    // ------------------------------------------------------------------
    //  Repartirlas
    // ------------------------------------------------------------------

    /** Una nueva que se pueda hacer y que no se repita con las que hay. */
    static LeagueMission draw(final League league, final List<LeagueMission> now, final Kind avoid, final Random rnd) {
        final List<Kind> can = new ArrayList<>();
        for (final Kind k : Kind.values()) {
            if (!k.season() && k != avoid && now.stream().noneMatch(m -> m.kind == k) && possible(k, league)) {
                can.add(k);
            }
        }
        return make(can.get(rnd.nextInt(can.size())), league, rnd);
    }

    /** La de la temporada: subir si estas para subir, no bajar si acabas de llegar. */
    static LeagueMission drawSeason(final League league, final Random rnd) {
        final List<Kind> can = new ArrayList<>(List.of(Kind.SEASON_WINS, Kind.SEASON_UPSETS, Kind.SEASON_STREAK));
        if (league.division() < LeagueSeason.DIVISIONS - 1) {
            can.add(Kind.SEASON_PROMOTE);
            can.add(Kind.SEASON_PROMOTE);
        }
        if (league.division() > 0) {
            can.add(Kind.SEASON_STAY);
        }
        return make(can.get(rnd.nextInt(can.size())), league, rnd);
    }

    private static boolean possible(final Kind k, final League league) {
        final boolean commander = league.isCommander();
        switch (k) {
            case SWEEP:
                return league.bestOfThree();
            case REVENGE:
                return league.owesRevenge();
            // En Commander los colores los pone el comandante, y las raras tambien.
            case COLOUR:
            case ONE_COLOUR:
            case HUMBLE:
                return !commander;
            case SET:
                return league.missionSet() != null;
            case CRAFTED:
                return league.hasCrafted();
            case UPSET:
            case LEADER:
                return league.day() > 0;
            default:
                return true;
        }
    }

    private static LeagueMission make(final Kind k, final League league, final Random rnd) {
        int target = k.min + rnd.nextInt(k.max - k.min + 1);
        String arg = "";
        if (league.isCommander()) {
            // El doble de vida y casi el doble de cartas.
            switch (k) {
                case HEALTHY:
                case DAMAGE:
                case CLOSE:
                    target = target * 7 / 4;
                    break;
                case FAST:
                case LONG:
                    target += 3;
                    break;
                case CREATURES:
                case SET:
                    target = target * 5 / 4;
                    break;
                case FEW_CREATURES:
                    target = target * 2;
                    break;
                default:
                    break;
            }
        }
        if (k == Kind.COLOUR) {
            arg = String.valueOf("WUBRG".charAt(rnd.nextInt(5)));
        } else if (k == Kind.SET) {
            arg = league.missionSet();
        } else if (k == Kind.DAMAGE || k == Kind.SPELLS) {
            target = target / 5 * 5;
        }
        // Lo dificil del numero tambien cuenta: el mas alto de su tipo paga un poco mas.
        final boolean hard = k.max > k.min && target >= (k.min + k.max + 1) / 2 && !k.condition();
        final int effort = k.effort + (hard ? 1 : 0);
        final int what = k.season() ? 0 : rnd.nextInt(4);
        final Prize prize = what < 2 ? Prize.PACKS : what == 2 ? Prize.CREDITS : Prize.DUST;
        final int amount = prize == Prize.PACKS ? Math.max(1, k.season() ? effort : (effort + 1) / 2)
                : prize == Prize.CREDITS ? 60 + 50 * effort : 50 + 60 * effort;
        return new LeagueMission(k, target, arg, prize, amount, 0);
    }

    // ------------------------------------------------------------------
    //  Como van
    // ------------------------------------------------------------------

    /** Lo que ha pasado en tu partido. Devuelve si con esto se completa. */
    boolean match(final League league, final LeagueMatch m, final int streak) {
        if (done()) {
            return false;
        }
        switch (kind) {
            case WIN:
            case SEASON_WINS:
                add(m.won ? 1 : 0);
                break;
            case STREAK:
            case SEASON_STREAK:
                progress = m.won ? Math.min(target, Math.max(progress, streak)) : 0;
                break;
            case UPSET:
            case SEASON_UPSETS:
                add(m.won && m.rivalAbove ? 1 : 0);
                break;
            case LEADER:
                add(m.won && m.rivalLeads ? 1 : 0);
                break;
            case REVENGE:
                add(m.won && m.owed ? 1 : 0);
                break;
            case SWEEP:
                add(m.won && m.theirGames == 0 ? 1 : 0);
                break;
            case FAST:
                add(m.won && m.turns > 0 && m.turns <= target ? 1 : 0);
                break;
            case LONG:
                add(m.won && m.turns >= target ? 1 : 0);
                break;
            case HEALTHY:
                add(m.won && m.life >= target ? 1 : 0);
                break;
            case CLOSE:
                add(m.won && m.life > 0 && m.life <= target ? 1 : 0);
                break;
            case DAMAGE:
                add(m.damage);
                break;
            case SPELLS:
                add(m.spells);
                break;
            case KILLS:
                add(m.kills);
                break;
            case LIFE:
                add(m.lifeGained);
                break;
            case COUNTER:
                add(m.countered);
                break;
            case COLOUR:
                add(m.won && m.colours.contains(arg) ? 1 : 0);
                break;
            case ONE_COLOUR:
                add(m.won && m.colours.length() == 1 ? 1 : 0);
                break;
            case HUMBLE:
                add(m.won && m.rares <= target ? 1 : 0);
                break;
            case CREATURES:
                add(m.won && m.creatures >= target ? 1 : 0);
                break;
            case FEW_CREATURES:
                add(m.won && m.creatures <= target ? 1 : 0);
                break;
            case SET:
                add(m.won && m.sets.getOrDefault(arg, 0) >= target ? 1 : 0);
                break;
            case CRAFTED:
                add(m.won && m.craftedInDeck ? 1 : 0);
                break;
            default:
                break;
        }
        return done();
    }

    /** Lo que no es un partido: abrir sobres, fabricar, ver a otros. */
    boolean happened(final Kind what, final int howMany) {
        if (kind != what || done()) {
            return false;
        }
        add(howMany);
        return done();
    }

    private void add(final int n) {
        progress = Math.min(goal(), progress + Math.max(0, n));
    }

    // ------------------------------------------------------------------
    //  Guardar
    // ------------------------------------------------------------------

    String write() {
        return kind.name() + ":" + target + ":" + arg + ":" + prize.name() + ":" + amount + ":" + progress;
    }

    /** Null si es de un tipo que ya no existe: sale otra en su sitio. */
    static LeagueMission read(final String s) {
        try {
            final String[] p = s.split(":", -1);
            return new LeagueMission(Kind.valueOf(p[0]), Integer.parseInt(p[1]), p[2], Prize.valueOf(p[3]),
                    Integer.parseInt(p[4]), Integer.parseInt(p[5]));
        } catch (final RuntimeException e) {
            return null;
        }
    }
}
