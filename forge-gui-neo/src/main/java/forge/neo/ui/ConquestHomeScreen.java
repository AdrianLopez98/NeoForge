package forge.neo.ui;

import forge.neo.NeoText;
import forge.neo.conquest.ConquestSession;
import java.util.List;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/** Tus conquistas guardadas: seguir con una, cambiarle el nombre, borrarla o empezar otra. */
public final class ConquestHomeScreen extends ConquestPage {

    public interface Actions {
        void open(String name);

        void create();

        void rename(String name, String to);

        void delete(String name);

        void back();
    }

    private final Actions actions;

    public ConquestHomeScreen(final List<ConquestSession.Save> saves, final Actions actions) {
        super(NeoText.get("menu.conquest"), NeoText.get("menu.conquest.desc"));
        this.actions = actions;
        final VBox list = new VBox(12);
        list.setAlignment(Pos.TOP_CENTER);
        list.setPadding(new Insets(22, 30, 22, 30));
        for (final ConquestSession.Save s : saves) {
            list.getChildren().add(row(s));
        }
        final ScrollPane scroll = new ScrollPane(list);
        scroll.setFitToWidth(true);
        scroll.getStyleClass().add("rogue-map-scroll");
        layout.setCenter(scroll);
        final Button create = button("conquest.new", "btn-primary", actions::create);
        create.getStyleClass().add("btn-play");
        footer(actions::back, create);
    }

    private Region row(final ConquestSession.Save s) {
        final double h = UiScale.px(96);
        final ArtPane art = new ArtPane(s.art(), s.artBack(), 12);
        // A la derecha y con su proporcion: a lo ancho de toda la fila seria una rendija.
        art.setMaxWidth(h * 3);
        StackPane.setAlignment(art, Pos.CENTER_RIGHT);
        final Region shade = new Region();
        shade.getStyleClass().add("cq-save-shade");
        final ArtPane face = new ArtPane(s.walker(), false, 10);
        face.setMinSize(h * 0.8, h * 0.7);
        face.setPrefSize(h * 0.8, h * 0.7);
        face.setMaxSize(h * 0.8, h * 0.7);
        final VBox text = new VBox(2, label(s.name(), "cq-side-name"),
                label(NeoText.get("conquest.save.line", s.plane(), s.conquered(), s.events()), "cq-body"),
                label(NeoText.get("conquest.save.purse", s.cards(), String.format("%,d", s.shards()), s.emblems()), "cq-dim"));
        text.setAlignment(Pos.CENTER_LEFT);
        HBox.setHgrow(text, Priority.ALWAYS);
        final Button play = button("questPick.play", "btn-primary", () -> actions.open(s.name()));
        final Button rename = button("questPick.rename", "btn-secondary", () -> askName(s.name(), s.name()));
        final Button bin = button("questPick.delete", "btn-danger", () -> ask(NeoText.get("conquest.delete.ask"),
                NeoText.get("conquest.delete.detail", s.name()), NeoText.get("questPick.delete.yes"),
                () -> actions.delete(s.name())));
        final HBox line = new HBox(14, face, text, bin, rename, play);
        line.setAlignment(Pos.CENTER_LEFT);
        line.setPadding(new Insets(12, 16, 12, 14));
        final Region frame = new Region();
        frame.getStyleClass().add("cq-frame");
        frame.setMouseTransparent(true);
        final StackPane row = new StackPane(art, shade, line, frame);
        row.getStyleClass().add("cq-save");
        row.setMaxWidth(UiScale.px(980));
        row.setMinHeight(h);
        // La fila entera entra: es el gesto obvio. Los botones se quedan con su clic.
        row.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.PRIMARY) {
                actions.open(s.name());
            }
        });
        for (final Button b : List.of(play, rename, bin)) {
            b.setOnMouseClicked(javafx.event.Event::consume);
        }
        return row;
    }

    private void askName(final String name, final String typed) {
        dialogs().show(TextDialog.line(NeoText.get("questPick.rename.title", name),
                NeoText.get("questPick.rename.prompt"), typed, text -> {
                    dialogs().hide();
                    if (text != null && !text.isBlank() && !text.equals(name)) {
                        actions.rename(name, text);
                    }
                }, dialogs()::hide));
    }

    /** Por que no se ha podido (un nombre repetido, por ejemplo). */
    public void problem(final String text) {
        tell(NeoText.get("menu.conquest"), text);
    }
}
