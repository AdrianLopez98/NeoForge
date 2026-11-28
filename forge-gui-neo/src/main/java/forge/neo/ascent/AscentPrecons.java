package forge.neo.ascent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.model.FModel;

/**
 * <b>Empezar una run de Commander con un preconstruido</b> (Ana, 28-11-2026,
 * a raiz de una propuesta de Discord con los Guild Kits).
 *
 * <p>El mazo de salida de siempre es flojo a proposito (60 cartas, casi todo
 * comunes): la gracia de la run es mejorarlo. Con un precon se empieza con
 * sus cien cartas tal cual — el comandante, y su mazo — y lo demas es la run
 * de siempre: el mapa, los premios y los rivales salen de la semilla y del
 * pozo de expansiones. Las cartas del precon pueden ser de fuera del pozo: el
 * pozo manda en lo que se gana, no en con que se empieza.
 *
 * <p>Los rivales ya se ajustan a la fuerza de tu mazo
 * ({@code AscentBattle.power}), asi que un precon fuerte no deja la run
 * regalada: la deja distinta.
 *
 * <p>Va en el codigo de la run ({@link AscentSeed.Recipe#precon}, {@code P.}):
 * el mismo codigo, el mismo mazo. Lo usa tambien NeoForge Android por el jar.
 */
public final class AscentPrecons {

    private AscentPrecons() {
    }

    /**
     * Los preconstruidos de Commander de Forge que traen comandante, por
     * nombre. Sin comandante no hay de donde sacar la identidad de color ni la
     * zona de mando: esos no se ofrecen.
     */
    public static List<Deck> all() {
        final List<Deck> out = new ArrayList<>();
        try {
            for (final Deck d : FModel.getDecks().getCommanderPrecons()) {
                if (d != null && !d.getCommanders().isEmpty()) {
                    out.add(d);
                }
            }
        } catch (final RuntimeException e) {
            System.err.println("[ascenso] no se han podido leer los preconstruidos: " + e);
        }
        out.sort(Comparator.comparing(d -> d.getName().toLowerCase(Locale.ROOT)));
        return out;
    }

    /** El precon de ese nombre, o {@code null}. */
    public static Deck byName(final String name) {
        if (name == null) {
            return null;
        }
        for (final Deck d : all()) {
            if (d.getName().equals(name)) {
                return d;
            }
        }
        return null;
    }

    /**
     * El precon que pide una receta: por nombre si es de aqui, o por su huella
     * si se ha leido de un codigo. {@code null} si no lo tienes (otra version de
     * las cartas).
     */
    public static Deck find(final AscentSeed.Recipe r) {
        if (r == null || !r.hasPrecon()) {
            return null;
        }
        if (r.precon != null) {
            return byName(r.precon);
        }
        for (final Deck d : all()) {
            if (AscentSeed.commanderHash(d.getName()).equals(r.preconHash)) {
                return d;
            }
        }
        return null;
    }

    /**
     * El mazo de la run: la zona de mando y el mazo del precon, y nada mas (ni
     * banquillo ni planos, que la run no usa). Con los artes favoritos si estan
     * puestos y, desde la Ascension 3, con la carta maldita, como el de siempre.
     */
    static Deck starting(final Deck precon, final String name, final int ascension, final AscentPool pool) {
        final Deck out = new Deck(name);
        out.getOrCreate(DeckSection.Commander).addAll(precon.get(DeckSection.Commander));
        out.getMain().addAll(precon.getMain());
        final Deck withArt = AscentArt.withFavourites(out, pool == null ? AscentPool.ALL : pool);
        if (ascension >= 3) {
            AscentSeedDeck.curse(withArt);
        }
        return withArt;
    }
}
