package forge.neo.lute;

import forge.gui.GuiBase;
import forge.neo.NeoBoot;
import forge.neo.NeoPortable;
import forge.neo.platform.ConsoleUiDispatcher;
import forge.neo.platform.NeoGuiBase;
import java.nio.file.Path;

/** Standalone test process. Run from a disposable installation with res/ and -Dneo.dataDir. */
public final class LuteSoloCheck {
    private LuteSoloCheck() {}

    public static void main(String[] args) {
        try {
            NeoPortable.apply();
            if (!NeoPortable.isPortable()) throw new IllegalStateException("Specify a temporary neo.dataDir");
            Path root = Path.of(System.getProperty("neo.dataDir")).toRealPath().resolve("lute");
            if (!LuteEventLibrary.profile().root().toAbsolutePath().normalize().equals(root))
                throw new AssertionError("Event data outside the game profile");
            GuiBase.setInterface(new NeoGuiBase(new ConsoleUiDispatcher()));
            NeoBoot.loadEngine(null);
            for (String suite : ("saves events multidecks challenge rewards ante anteSession collectionLimit "
                    + "recycling protection colors battleRoyal acquisition trades deckLoot series sealed "
                    + "escalatingAnte openingExpansions").split(" ")) {
                System.setProperty("lute.check." + suite, "true");
            }
            LuteForgeCheck.run();
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }
}
