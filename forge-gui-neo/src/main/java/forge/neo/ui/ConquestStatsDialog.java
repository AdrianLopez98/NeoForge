package forge.neo.ui;

import forge.gamemodes.planarconquest.ConquestData;
import forge.neo.NeoText;
import javafx.geometry.HPos;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/** Los numeros de la conquista: este plano y todos. */
public final class ConquestStatsDialog extends VBox {

    private final GridPane grid = new GridPane();
    private int row;

    public ConquestStatsDialog(final String plane, final ConquestData.Stats here, final ConquestData.Stats all, final Runnable close) {
        super(16);
        getStyleClass().addAll("dialog", "cq-reward");
        setPadding(new Insets(24, 34, 24, 34));
        setAlignment(Pos.CENTER);
        setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        grid.setHgap(34);
        grid.setVgap(9);
        line("", plane, NeoText.get("conquest.stats.all"), "cq-section");
        line(NeoText.get("conquest.stats.battles"), here.wins() + " / " + here.losses(), all.wins() + " / " + all.losses(), "cq-body");
        line(NeoText.get("conquest.stats.events"), of(here.conquered(), here.events()), of(all.conquered(), all.events()), "cq-body");
        line(NeoText.get("conquest.stats.cards"), of(here.unlockedCards(), here.cards()), of(all.unlockedCards(), all.cards()), "cq-body");
        line(NeoText.get("conquest.stats.commanders"), of(here.commanders(), here.allCommanders()),
                of(all.commanders(), all.allCommanders()), "cq-body");
        line(NeoText.get("conquest.stats.walkers"), of(here.planeswalkers(), here.allPlaneswalkers()),
                of(all.planeswalkers(), all.allPlaneswalkers()), "cq-body");
        final Button ok = ConquestPage.button("common.close", "btn-primary", close);
        getChildren().addAll(ConquestPage.label(NeoText.get("conquest.door.stats"), "cq-plane"), grid, ok);
    }

    private static String of(final int a, final int b) {
        return String.format("%,d / %,d", a, b);
    }

    private void line(final String name, final String a, final String b, final String style) {
        final Label[] cells = {ConquestPage.label(name, "cq-dim"), ConquestPage.label(a, style), ConquestPage.label(b, style)};
        for (int i = 0; i < cells.length; i++) {
            cells[i].setMinWidth(Region.USE_PREF_SIZE);
            GridPane.setHalignment(cells[i], i == 0 ? HPos.LEFT : HPos.RIGHT);
            grid.add(cells[i], i, row);
        }
        row++;
    }
}
