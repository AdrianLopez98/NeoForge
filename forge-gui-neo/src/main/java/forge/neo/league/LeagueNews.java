package forge.neo.league;

/**
 * Una noticia de la jornada: que ha pasado y a quien. Es un DATO; la frase la
 * escribe la pantalla en el idioma que toque ({@code league.news.<kind>}).
 *
 * @param a el protagonista (0 = tu)
 * @param b el otro, si lo hay, o -1
 * @param n el numero de la noticia (cuantas seguidas, que liga...)
 */
public record LeagueNews(Kind kind, int a, int b, int n) {

    public enum Kind {
        /** a es el nuevo primero. */
        LEADER,
        /** a lleva n victorias seguidas. */
        STREAK,
        /** a lleva n derrotas seguidas. */
        SLUMP,
        /** a, que iba muy por detras, ha ganado a b. */
        UPSET,
        /** a ha acabado con el pleno de b, que llevaba n de n. */
        ENDS_RUN,
        /** a va primero en Leyenda. */
        TOP,
        /** a ha ganado Leyenda: es su titulo numero n. */
        CHAMPION,
        /** a gana a b su semifinal de la promocion. */
        FINALIST,
        /** a gana a b la final, y sube. */
        PROMOTED,
        /** a gana a b, y el que baja es b. */
        SAVED,
        /** a sube a la liga n. */
        UP,
        /** a baja a la liga n. */
        DOWN,
        /** a, que ya te ha ganado n veces, vuelve a tu liga. */
        BACK
    }

    String write() {
        return kind.name() + ":" + a + ":" + b + ":" + n;
    }

    static LeagueNews read(final String s) {
        try {
            final String[] p = s.split(":");
            return new LeagueNews(Kind.valueOf(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2]),
                    Integer.parseInt(p[3]));
        } catch (final RuntimeException e) {
            return null;
        }
    }
}
