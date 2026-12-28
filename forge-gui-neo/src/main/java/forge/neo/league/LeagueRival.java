package forge.neo.league;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Uno de los 47 rivales de una liga. <b>Es siempre el mismo</b>: el que te gano en
 * Bronce puede volver a cruzarse contigo en Oro tres temporadas despues, con su
 * nombre, su cara, su estilo y las cuentas pendientes.
 */
public final class LeagueRival {

    /**
     * Como juega. No es un adorno: decide que cartas prefiere al montar el mazo
     * ({@link LeagueDecks}) y con que perfil de IA se sienta.
     */
    public enum Style {
        /** Criaturas baratas y a por ti. */
        AGGRO("Reckless"),
        /** Quita lo que pones y roba cartas. */
        CONTROL("Cautious"),
        /** Un poco de todo. */
        BALANCED("Default"),
        /** Mana y bichos enormes. */
        BIG("Default"),
        /** Lo raro antes que lo bueno. */
        WILD("Experimental");

        final String profile;

        Style(final String profile) {
            this.profile = profile;
        }
    }

    /** Como acabo una temporada: en que liga y en que puesto. */
    public record Finish(int division, int position) {
    }

    public final int id;
    String name;
    /** Su cara en la hoja de Forge. */
    int face;
    Style style;
    /** Lo bueno que es, de 0 a 100: de cuantas cartas saca el mazo y como le va en los partidos simulados. */
    double power;
    /** Con que {@link #power} se monto el mazo que tiene guardado, o -1 si aun no tiene. */
    double deckPower = -1;
    /** Su comandante (nombre en ingles), o vacio en Estandar. */
    String commander = "";
    int titles;
    /** Partidos contra ti. */
    int beatYou;
    int lostToYou;
    final List<Finish> career = new ArrayList<>();

    LeagueRival(final int id) {
        this.id = id;
    }

    public String name() {
        return name;
    }

    public int face() {
        return face;
    }

    public Style style() {
        return style;
    }

    public double power() {
        return power;
    }

    public String commander() {
        return commander;
    }

    /** Cuantas veces ha sido campeon de Leyenda. */
    public int titles() {
        return titles;
    }

    public int beatYou() {
        return beatYou;
    }

    public int lostToYou() {
        return lostToYou;
    }

    /** Como ha acabado cada temporada, la primera delante. */
    public List<Finish> career() {
        return List.copyOf(career);
    }

    /** La liga mas alta en la que ha acabado una temporada, o -1 si es su primera. */
    public int bestDivision() {
        int best = -1;
        for (final Finish f : career) {
            best = Math.max(best, f.division());
        }
        return best;
    }

    // ------------------------------------------------------------------
    //  La fuerza
    // ------------------------------------------------------------------

    /** La fuerza normal en esa liga. */
    static double typicalPower(final int division) {
        return 8 + 17 * division;
    }

    static double firstPower(final int division, final Random rnd) {
        return clamp(typicalPower(division) + rnd.nextGaussian() * 5);
    }

    /**
     * Entre temporadas cada uno se acerca a lo que pide su nueva liga, con algo de
     * suerte. Sin lo primero, quien sube se quedaria siempre colista y quien baja
     * ganaria siempre; sin lo segundo, los mismos subirian y bajarian sin parar.
     */
    void rest(final int division, final Random rnd) {
        power = clamp(power + 0.35 * (typicalPower(division) - power) + rnd.nextGaussian() * 4);
    }

    private static double clamp(final double p) {
        return Math.max(0, Math.min(100, p));
    }

    // ------------------------------------------------------------------
    //  Guardar
    // ------------------------------------------------------------------

    void write(final Map<String, String> to) {
        final String k = "rival." + id + ".";
        to.put(k + "name", name);
        to.put(k + "face", String.valueOf(face));
        to.put(k + "style", style.name());
        to.put(k + "power", String.valueOf(power));
        to.put(k + "deckPower", String.valueOf(deckPower));
        to.put(k + "commander", commander);
        to.put(k + "record", titles + "," + beatYou + "," + lostToYou);
        final StringBuilder sb = new StringBuilder();
        for (final Finish f : career) {
            sb.append(f.division()).append(f.position());
        }
        to.put(k + "career", sb.toString());
    }

    static LeagueRival read(final int id, final Map<String, String> from) {
        final String k = "rival." + id + ".";
        final LeagueRival r = new LeagueRival(id);
        r.name = from.get(k + "name");
        r.face = Integer.parseInt(from.get(k + "face"));
        r.style = Style.valueOf(from.get(k + "style"));
        r.power = Double.parseDouble(from.get(k + "power"));
        r.deckPower = Double.parseDouble(from.get(k + "deckPower"));
        r.commander = from.getOrDefault(k + "commander", "");
        final int[] rec = LeagueSeason.split(from.get(k + "record"));
        r.titles = rec[0];
        r.beatYou = rec[1];
        r.lostToYou = rec[2];
        final String c = from.getOrDefault(k + "career", "");
        for (int i = 0; i + 1 < c.length(); i += 2) {
            r.career.add(new Finish(c.charAt(i) - '0', c.charAt(i + 1) - '0'));
        }
        return r;
    }
}
