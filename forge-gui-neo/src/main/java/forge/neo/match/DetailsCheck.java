package forge.neo.match;

import java.util.List;
import java.util.Map;

import forge.game.card.CardView;
import forge.game.player.PlayerView;
import forge.localinstance.properties.ForgeConstants;
import forge.trackable.TrackableProperty;
import forge.trackable.Tracker;
import forge.util.Localizer;

/**
 * {@code run.cmd detailscheck}: el detalle de un jugador no dice dos veces el
 * mismo nombre, y sigue diciendo los dos cuando son distintos. Ver
 * {@link PlayerDetails}.
 *
 * <p>El renglon se busca por como lo escribe el motor, asi que se prueba en
 * TODOS los idiomas de Forge: si cambiaran el texto o el orden de sus huecos,
 * aqui se ve.
 */
public final class DetailsCheck {

    private static final String RAFIQ = "Rafiq of the Many";
    private static final String ATRAXA = "Atraxa, Praetors' Voice";

    private static int passed;
    private static int failed;

    private DetailsCheck() {
    }

    public static void run() {
        final String before = forge.model.FModel.getPreferences()
                .getPref(forge.localinstance.properties.ForgePreferences.FPref.UI_LANGUAGE);
        try {
            for (final String lang : new String[] {"en-US", "es-ES", "de-DE", "fr-FR", "it-IT", "ja-JP",
                    "ko-KR", "pt-BR", "ru-RU", "zh-CN"}) {
                Localizer.getInstance().setLanguage(lang, ForgeConstants.LANG_DIR);
                one(lang, RAFIQ, RAFIQ, true);
                one(lang, "Atraxa", ATRAXA, true);
                one(lang, "Atraxa 2", ATRAXA, false);
                one(lang, "Pepito", RAFIQ, false);
            }
        } finally {
            Localizer.getInstance().setLanguage(before, ForgeConstants.LANG_DIR);
        }
        System.out.printf("%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " detalles con el nombre mal");
        }
    }

    private static void one(final String lang, final String rival, final String commander, final boolean once) {
        final Tracker tracker = new Tracker();
        final CardView mine = new CardView(10, tracker, "Atraxa, Grand Unifier");
        final CardView theirs = new CardView(20, tracker, commander);
        final PlayerView me = player(1, tracker, "Ashraf", mine);
        final PlayerView other = player(2, tracker, rival, theirs);
        me.set(TrackableProperty.Opponents, new forge.trackable.TrackableCollection<>(other));
        other.set(TrackableProperty.Opponents, new forge.trackable.TrackableCollection<>(me));
        me.set(TrackableProperty.CommanderDamage, Map.of(20, 15));

        final String shown = forge.util.CardTranslation.getTranslatedName(commander);
        final String text = PlayerDetails.of(me);
        final List<String> lines = text.lines().map(String::strip).filter(l -> !l.isEmpty()).toList();
        final String last = lines.isEmpty() ? "" : lines.get(lines.size() - 1);
        final boolean hasDamage = last.contains("15") && last.contains(shown);
        final String rest = last.replaceFirst(java.util.regex.Pattern.quote(shown), "");
        // "Si sale el nombre del rival aparte del de la carta". El italiano de
        // Forge no lo dice nunca (pone dos veces el comandante): es suyo.
        final boolean saysRival = rest.contains(rival);
        final boolean ok = hasDamage && (once ? !saysRival && !rest.contains(shown)
                : saysRival || "it-IT".equals(lang));
        check(ok, lang + ", rival \"" + rival + "\": " + last);
        check(lines.size() == me.getDetails().lines().filter(l -> !l.isBlank()).count(),
                lang + ", rival \"" + rival + "\": los demas renglones siguen ahi (" + lines.size() + ")");
    }

    private static PlayerView player(final int id, final Tracker tracker, final String name, final CardView commander) {
        final PlayerView p = new PlayerView(id, tracker);
        p.set(TrackableProperty.Name, name);
        p.set(TrackableProperty.Commander, new forge.trackable.TrackableCollection<>(commander));
        return p;
    }

    private static void check(final boolean ok, final String what) {
        System.out.println((ok ? "  [BIEN] " : "  [MAL]  ") + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }
}
