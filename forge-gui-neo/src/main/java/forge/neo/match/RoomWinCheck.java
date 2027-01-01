package forge.neo.match;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import forge.localinstance.achievements.Achievement;
import forge.localinstance.achievements.AltWinAchievements;
import forge.neo.tutorial.TutorialLesson;
import forge.neo.tutorial.TutorialState;

/**
 * {@code run.cmd roomwincheck}: ganar con Promising Stairs, con sus dos puertas abiertas,
 * da su logro. Una partida de verdad: cuatro habitaciones con las ocho puertas abiertas, y
 * el mantenimiento del jugador la gana. Ver {@code RoomWinAchievement}.
 */
public final class RoomWinCheck {

    private RoomWinCheck() {
    }

    private static Achievement stairs() {
        AltWinAchievements.instance.load();
        for (final Achievement a : AltWinAchievements.instance) {
            if (a.getKey().equals("Promising Stairs")) {
                return a;
            }
        }
        throw new IllegalStateException("Forge ya no tiene el logro de Promising Stairs");
    }

    public static void run() {
        if (stairs().isActive()) {
            throw new IllegalStateException("el logro ya estaba ganado: hay que probarlo con datos vacios");
        }
        final String open = "|UnlockedRoom:LeftSplit|UnlockedRoom:RightSplit;";
        final List<String> state = new ArrayList<>(Arrays.asList(
                "turn=4", "activeplayer=ai", "activephase=MAIN2",
                "humanlife=20", "ailife=20",
                "humanbattlefield=Central Elevator" + open + "Bottomless Pool" + open
                        + "Charred Foyer" + open + "Cramped Vents" + open + "Island",
                "humanhand=", "humanlibrary=Island;Island;Island;Island;Island",
                "humangraveyard=", "humanexile=", "humancommand=",
                "aibattlefield=", "aihand=", "ailibrary=Island;Island;Island;Island;Island",
                "aigraveyard=", "aiexile=", "aicommand="));
        final TutorialLesson lesson = new TutorialLesson("roomwin", state, List.of());
        NeoGame.playTutorial(lesson, new TutorialState(lesson.getState()),
                NeoMatchUI.Mode.AUTO_PLAY, 30, null, false, ui -> { });
        if (!stairs().isActive()) {
            throw new IllegalStateException("se gana y no se apunta el logro");
        }
        System.out.println("  1 bien, 0 mal");
    }
}
