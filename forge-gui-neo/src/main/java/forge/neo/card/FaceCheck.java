package forge.neo.card;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import forge.StaticData;
import forge.card.ICardFace;
import forge.game.card.CardFaceView;
import forge.game.card.CardView;
import forge.item.PaperCard;

/**
 * <b>Elegir por nombre, con las cartas delante</b> — {@code run.cmd facecheck}:
 * los libros de hechizos de TODAS las cartas se pueden pintar, y "nombra una
 * carta" sigue siendo una lista. Ver {@link DungeonFaces#drawable}.
 */
public final class FaceCheck {

    private static final Pattern BOOK = Pattern.compile("(?<![A-Za-z])Spellbook\\$ ([^|\\n]+)");

    private FaceCheck() {
    }

    private static int passed;
    private static int failed;

    public static void run() {
        passed = 0;
        failed = 0;
        int books = 0;
        final List<String> bad = new ArrayList<>();
        for (final PaperCard pc : StaticData.instance().getCommonCards().getUniqueCards()) {
            final ICardFace main = pc.getRules().getMainPart();
            final List<String> lines = new ArrayList<>();
            for (final Map.Entry<String, String> v : main.getVariables()) {
                lines.add(v.getValue());
            }
            main.getAbilities().forEach(lines::add);
            for (final String line : lines) {
                final Matcher m = BOOK.matcher(line);
                while (m.find()) {
                    final List<CardFaceView> faces = new ArrayList<>();
                    for (final String n : m.group(1).split(",")) {
                        final ICardFace f = StaticData.instance().getCommonCards()
                                .getFaceByName(n.trim().replace(";", ","));
                        if (f != null) {
                            faces.add(new CardFaceView(f));
                        }
                    }
                    books++;
                    if (!DungeonFaces.drawable(faces) || !wrong(faces).isEmpty()) {
                        bad.add(pc.getName() + " " + wrong(faces));
                    }
                }
            }
        }
        check(books > 40, books + " libros de hechizos encontrados");
        check(bad.isEmpty(), "todos se pueden ensenyar como cartas " + bad);

        final List<CardFaceView> dungeons = new ArrayList<>();
        StaticData.instance().getAllTokens().getRules().values().stream().filter(r -> r.isEnterableDungeon())
                .forEach(r -> dungeons.add(new CardFaceView(r.getMainPart())));
        check(!dungeons.isEmpty() && DungeonFaces.drawable(dungeons), dungeons.size() + " mazmorras, como antes");

        final List<CardFaceView> all = new ArrayList<>();
        StaticData.instance().getCommonCards().streamAllFaces().map(CardFaceView::new).forEach(all::add);
        final long t0 = System.nanoTime();
        final boolean list = !DungeonFaces.drawable(all);
        check(list && (System.nanoTime() - t0) < 5_000_000L, "\"nombra una carta\" (" + all.size()
                + " nombres) sigue siendo una lista, y no se mira carta a carta");
        check(!DungeonFaces.drawable(List.of("Rojo", "Azul")) && !DungeonFaces.drawable(List.of())
                && !DungeonFaces.drawable(null), "y lo que no son nombres de carta, tampoco");

        System.out.printf("%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de elegir por nombre han fallado");
        }
    }

    /** Las que no tienen carta, o la tienen de otra. */
    private static List<String> wrong(final List<CardFaceView> faces) {
        final List<String> out = new ArrayList<>();
        for (final CardFaceView f : faces) {
            final CardView v = DungeonFaces.cardOf(f);
            if (v == null || !f.getName().equals(v.getCurrentState().getName())) {
                out.add(f.getName() + " -> " + (v == null ? null : v.getCurrentState().getName()));
            }
        }
        return out;
    }

    private static void check(final boolean ok, final String what) {
        if (ok) {
            passed++;
        } else {
            failed++;
        }
        System.out.println((ok ? "  OK   " : "  [MAL] ") + what);
    }
}
