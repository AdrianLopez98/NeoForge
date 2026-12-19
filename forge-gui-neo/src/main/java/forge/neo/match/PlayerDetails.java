package forge.neo.match;

import java.util.Locale;

import forge.game.card.CardView;
import forge.game.player.PlayerView;
import forge.neo.NeoText;
import forge.util.CardTranslation;
import forge.util.Localizer;

/**
 * El estado de un jugador tal y como lo escribe el motor
 * ({@code PlayerView.getDetails()}), <b>sin decir dos veces el mismo
 * nombre</b>. Lo usan el escritorio ({@code TableBinder}) y Android.
 *
 * <p>El renglon del dano de comandante nombra al jugador Y a su comandante, y
 * con los rivales llamados como su comandante (Personalizar → Rivales) salia
 * "Commander damage from Rafiq of the Many Rafiq of the Many: 15" (Discord,
 * 19-12-2026). Si los dos nombres son el mismo, se dice uno; si el rival se
 * llama de otra manera, siguen saliendo los dos. Cuenta como el mismo el nombre
 * corto que pone ese ajuste ("Atraxa" y "Atraxa, Praetors' Voice"), pero no el
 * "Atraxa 2" de cuando hay dos: ahi el numero es lo unico que los distingue.
 *
 * <p>No se compone nada mas: lo demas es el texto del motor, sin tocar.
 */
public final class PlayerDetails {

    private PlayerDetails() {
    }

    /** El texto, o "" si el motor todavia no lo tiene. */
    public static String of(final PlayerView p) {
        if (p == null) {
            return "";
        }
        try {
            final String base = p.getDetails();
            return base == null ? "" : sayOnce(p, base).trim();
        } catch (final RuntimeException e) {
            return "";
        }
    }

    /**
     * Lo mismo, con otra vida que la del motor: la Horda ensenya su biblioteca
     * ({@code TableBinder.setRivalLife}), y debajo salia "Vidas: -12".
     */
    public static String of(final PlayerView p, final int shownLife) {
        final String text = of(p);
        if (text.isEmpty()) {
            return text;
        }
        final Localizer l = Localizer.getInstance();
        return replaceLine(text, l.getMessage("lblLifeHas", p.getLife()).strip(),
                l.getMessage("lblLifeHas", shownLife).strip());
    }

    private static String sayOnce(final PlayerView p, final String base) {
        String text = base;
        for (final PlayerView other : p.getOpponents()) {
            if (other.getCommanders() == null) {
                continue;
            }
            for (final CardView commander : other.getCommanders()) {
                final int damage = p.getCommanderDamage(commander);
                if (damage <= 0 || !sameName(other.getName(), commander.getName())) {
                    continue;
                }
                final String shown = CardTranslation.getTranslatedName(commander.getName());
                // El mismo renglon que escribe PlayerView.getPlayerCommanderInfo.
                final String theirs = Localizer.getInstance().getMessage(
                        "lblNCommanderDamageFromPlayerCommander", other, shown, damage).strip();
                text = replaceLine(text, theirs, NeoText.get("details.commanderDamage", shown, damage));
            }
        }
        return text;
    }

    /** El renglon ENTERO: buscarlo suelto cogeria tambien el principio de otro. */
    private static String replaceLine(final String text, final String line, final String by) {
        final String[] lines = text.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].strip().equals(line)) {
                lines[i] = by;
            }
        }
        return String.join("\n", lines);
    }

    /** Si ese jugador se llama como su comandante: entero o hasta la coma, en ingles o traducido. */
    static boolean sameName(final String player, final String commander) {
        if (player == null || player.isBlank() || commander == null) {
            return false;
        }
        final String who = player.strip().toLowerCase(Locale.ROOT);
        for (final String name : new String[] {commander, CardTranslation.getTranslatedName(commander)}) {
            if (name == null) {
                continue;
            }
            final String full = name.strip().toLowerCase(Locale.ROOT);
            final int faces = full.indexOf(" // ");
            final String front = faces > 0 ? full.substring(0, faces) : full;
            // La coma china y japonesa es otra.
            final String shortName = front.split("[,\uFF0C\u3001]", 2)[0].strip();
            if (who.equals(full) || who.equals(front) || who.equals(shortName)) {
                return true;
            }
        }
        return false;
    }
}
