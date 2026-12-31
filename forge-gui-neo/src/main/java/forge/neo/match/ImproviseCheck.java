package forge.neo.match;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;

/**
 * El auto-pass con improvisar y convocar, sin ventana (ver {@link TapToPay}).
 *
 * <p>Todas en tu fase principal, con el hechizo en la mano:
 *
 * <ul>
 *   <li><b>La del informe</b>: Reverse Engineer (3UU, improvisar), dos Islas y
 *       tres Ornitopteros. El motor tiene que decir "no hay acciones" — si no lo
 *       dice, Card-Forge ha cambiado su estimacion y esto sobra — y nosotros
 *       tenemos que parar.</li>
 *   <li><b>Falta mana de color</b>: una Isla y los mismos Ornitopteros. Los
 *       artefactos solo pagan genérico y faltan {U}: no se para.</li>
 *   <li><b>Sin artefactos</b>: dos Islas solas. No se para.</li>
 *   <li><b>Convocar</b>: Stoke the Flames (2RR), dos Montanas y dos Grizzly
 *       Bears. Se para.</li>
 * </ul>
 *
 * <p>Se mira el <b>primer</b> veredicto de cada mesa. Se ejecuta con
 * {@code run.cmd improvisecheck}.
 */
public final class ImproviseCheck {

    private ImproviseCheck() {
    }

    private static int passed;
    private static int failed;

    private static final String ENGINEER = "Reverse Engineer|Set:KLD";
    private static final String THOPTER = "Ornithopter|Set:M15";
    private static final String ISLAND = "Island|Set:M21";
    private static final String STOKE = "Stoke the Flames|Set:M15";
    private static final String MOUNTAIN = "Mountain|Set:M21";
    private static final String BEARS = "Grizzly Bears|Set:6ED";

    /** El tope de cada mesa: se acaban solas mucho antes. */
    private static final int SECONDS = 60;

    public static void run() {
        passed = 0;
        failed = 0;
        SafeActions.forceScanOnForTest();

        // 1. La del informe.
        play("informe", ENGINEER,
                ISLAND + ";" + ISLAND + ";" + THOPTER + ";" + THOPTER + ";" + THOPTER, true);
        final TapToPay.Verdict report = TapToPay.first();
        final Boolean engine = TapToPay.engineSawActions();
        check(report != null && "Reverse Engineer".equals(report.reason()),
                "se para por Reverse Engineer (" + report + ")");
        if (Boolean.TRUE.equals(engine)) {
            System.out.println("  NOTA el motor YA ve la accion: Card-Forge ha cambiado la "
                    + "estimacion de improvisar y TapToPay sobra. Mirar antes de quitarlo");
        } else {
            check(Boolean.FALSE.equals(engine),
                    "el motor, en cambio, dice que no hay acciones (el hueco existe: " + engine + ")");
        }

        // 2. Falta mana de color: los artefactos no pagan {U}.
        play("falta azul", ENGINEER, ISLAND + ";" + THOPTER + ";" + THOPTER + ";" + THOPTER, false);
        check(TapToPay.first() == null && TapToPay.holds() == 0,
                "con una sola Isla no se para: falta {U} (" + TapToPay.first() + ")");

        // 3. Sin artefactos.
        play("sin artefactos", ENGINEER, ISLAND + ";" + ISLAND, false);
        check(TapToPay.first() == null && TapToPay.holds() == 0,
                "sin artefactos no se para (" + TapToPay.first() + ")");

        // 4. Convocar. Desde Forge #12362 (30-10-2026) el propio motor cuenta a
        // las criaturas al ver si se puede pagar ("for the AI or for the
        // playable-card scan"), y TapToPay solo para lo que el motor NO ve
        // (overlooked: canPayManaCost). O sea: aqui ya no tiene que parar. Si
        // Card-Forge lo deshace, esto se pone en rojo y hay que volver a mirarlo.
        play("convocar", STOKE, MOUNTAIN + ";" + MOUNTAIN + ";" + BEARS + ";" + BEARS, false);
        check(TapToPay.first() == null && TapToPay.holds() == 0,
                "convocar lo ve ya el motor (Forge #12362), TapToPay no para (" + TapToPay.first() + ")");

        // 5. Convocar con K'rrik (GitHub, 08-12-2026): las criaturas que Forge
        // pone en un {B} que pagaria la vida pueden pasar al generico. Ver
        // ConvokeForLife. Hoarding Broodlord {5}{B}{B}{B}.
        convokeForLife();

        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de improvisar han fallado");
        }
    }

    private static void convokeForLife() {
        System.out.println("  Convocar para lo generico (ConvokeForLife)");
        final forge.card.mana.ManaCost broodlord =
                new forge.card.mana.ManaCost(new forge.card.mana.ManaCostParser("5 B B B"));
        final forge.card.mana.ManaCostShard b = forge.card.mana.ManaCostShard.BLACK;
        final forge.card.mana.ManaCostShard g = forge.card.mana.ManaCostShard.GENERIC;
        // Cinco criaturas negras: Forge pone tres en {B}{B}{B} y dos en generico.
        final java.util.Map<String, forge.card.mana.ManaCostShard> five = new java.util.LinkedHashMap<>();
        five.put("a", b);
        five.put("b", b);
        five.put("c", b);
        five.put("d", g);
        five.put("e", g);
        check(ConvokeForLife.movable(five.values(), broodlord, true) == 3,
                "con K'rrik, las tres del {B} pueden pasar al generico (quedan 3 de {5})");
        check(ConvokeForLife.movable(five.values(), broodlord, false) == 0,
                "sin K'rrik no se pregunta nada");
        final java.util.Map<String, forge.card.mana.ManaCostShard> moved =
                ConvokeForLife.toGeneric(five, 3, true);
        check(moved.values().stream().allMatch(s -> s == g) && moved.size() == 5,
                "las cinco pagan {5} y el {B}{B}{B} queda para la vida (" + moved + ")");
        // Ocho criaturas: tres en {B} y cinco en generico; no queda generico.
        final java.util.List<forge.card.mana.ManaCostShard> eight =
                java.util.List.of(b, b, b, g, g, g, g, g);
        check(ConvokeForLife.movable(eight, broodlord, true) == 0,
                "con el generico ya pagado no se pregunta");
        // Tres criaturas en {B}: quedan {5}, se pueden mover las tres.
        check(ConvokeForLife.movable(java.util.List.of(b, b, b), broodlord, true) == 3,
                "tres en {B} con {5} por pagar: las tres");
        // Pirexiano sin K'rrik: {1}{B/P} con una criatura negra en el pip.
        final forge.card.mana.ManaCost phyrexian =
                new forge.card.mana.ManaCost(new forge.card.mana.ManaCostParser("1 B/P"));
        check(ConvokeForLife.movable(java.util.List.of(forge.card.mana.ManaCostShard.BP),
                        phyrexian, false) == 1,
                "un pip pirexiano tambien se puede pasar al generico");
        final java.util.Map<String, forge.card.mana.ManaCostShard> two = new java.util.LinkedHashMap<>();
        two.put("a", b);
        two.put("b", b);
        final java.util.Map<String, forge.card.mana.ManaCostShard> one = ConvokeForLife.toGeneric(two, 1, true);
        check(one.get("a") == g && one.get("b") == b, "mover una deja la otra en {B} (" + one + ")");
    }

    private static void play(final String title, final String hand, final String battlefield,
                             final boolean probeEngine) {
        System.out.println("  Mesa: " + title);
        TapToPay.resetForTest(probeEngine);
        final TutorialLesson lesson = new TutorialLesson("improvise", Arrays.asList(
                "turn=3", "activeplayer=human", "activephase=MAIN1",
                "humanlife=20", "ailife=20",
                "humanbattlefield=" + battlefield,
                "humanhand=" + hand,
                // Dos cartas y que no den mana: la partida se acaba sola en unos turnos. Con siete
                // tierras seguia viva al llegar el tope y sus ultimos turnos se colaban en la
                // mesa siguiente, o se robaba la tierra que faltaba (rojos del 22 y del 31-12-2026).
                "humanlibrary=" + BEARS + ";" + BEARS,
                "humangraveyard=", "humanexile=", "humancommand=",
                "aibattlefield=" + ISLAND, "aihand=",
                "ailibrary=" + (ISLAND + ";").repeat(6) + ISLAND,
                "aigraveyard=", "aiexile=", "aicommand="), List.of());
        NeoGame.playTutorial(lesson, new TutorialState(lesson.getState()),
                NeoMatchUI.Mode.AUTO_PLAY, SECONDS, null, false, null);
    }

    private static void check(final boolean ok, final String what) {
        if (ok) {
            passed++;
            System.out.println("  OK   " + what);
        } else {
            failed++;
            System.out.println("  MAL  " + what);
        }
    }
}
