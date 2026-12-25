package forge.neo.ui;

import forge.neo.NeoText;
import forge.neo.card.CardText;

import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.game.card.CardView;
import forge.item.PaperCard;
import forge.neo.card.CardNode;
import javafx.css.PseudoClass;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.text.TextAlignment;

/**
 * Un mazo, representado por la carta de su comandante.
 *
 * <p>Es la idea que sostiene la pantalla de inicio: <b>el mazo se elige mirando,
 * no leyendo</b>. Todo el mundo recuerda sus mazos por el comandante ("el de
 * Sephiroth"), no por el nombre del fichero.
 *
 * <p>Si el mazo no tiene comandante — no deberia pasar en Commander — se queda
 * la primera carta: mejor una portada rara que un hueco gris.
 *
 * <p>Vive aparte para poder usarse en los dos sitios donde se elige un mazo: la
 * pantalla de inicio y el selector del mazo de cada rival.
 */
public final class DeckTile extends VBox {

    private static final PseudoClass SELECTED = PseudoClass.getPseudoClass("selected");

    private final Deck deck;
    private final CardNode cover;
    /** El ancho de la carta, para colocar la pastilla del bracket bajo su nombre. */
    private final double artWidth;

    public DeckTile(final Deck deck, final double width) {
        this.deck = deck;
        this.artWidth = width;
        getStyleClass().add("deck-tile");
        setSpacing(8);
        setAlignment(Pos.TOP_CENTER);
        setPadding(new Insets(10));

        cover = new CardNode(width);
        cover.setHoverEnabled(false);
        final PaperCard face = commanderOf(deck);
        if (face != null) {
            cover.setCard(CardView.getCardForUi(face));
            // El marco de comandante SOLO si de verdad hay uno. La portada cae
            // a la primera carta del mazo cuando no lo hay, y ponerle el marco
            // igual pintaba un indicador de comandante en cada mazo de
            // Estandar, formato que no tiene comandantes.
            cover.setCommanderStyle(hasCommander(deck));
        }

        final Label name = new Label(deck == null ? "" : deck.getName());
        name.getStyleClass().add("deck-tile-name");
        name.setWrapText(true);
        name.setMaxWidth(width);
        name.setAlignment(Pos.CENTER);
        name.setTextAlignment(TextAlignment.CENTER);

        final Label sub = new Label(face == null
                ? NeoText.get("count.cards", totalCards(deck))
                : CardText.nameOf(face));
        sub.getStyleClass().add("deck-tile-sub");
        sub.setWrapText(true);
        sub.setMaxWidth(width);
        sub.setAlignment(Pos.CENTER);
        sub.setTextAlignment(TextAlignment.CENTER);

        final StackPane art = new StackPane(cover);
        // Reglas de la casa (forge.neo.deck.HouseRules): una tira ENCIMA de la
        // carta, que se vea siempre (el nombre de debajo lo tapa a veces el pie
        // de la pantalla de mazos) y que no se confunda con un mazo normal.
        if (forge.neo.deck.HouseRules.isOn(deck)) {
            final Label house = new Label(NeoText.get("deck.houseRules.badge"));
            house.getStyleClass().add("deck-tile-house");
            house.setMouseTransparent(true);
            StackPane.setAlignment(house, Pos.BOTTOM_CENTER);
            StackPane.setMargin(house, new Insets(0, 0, width * 0.2, 0));
            art.getChildren().add(house);
        }
        getChildren().addAll(art, name, sub);
    }

    /**
     * Las cartas del mazo ENTERO: el principal mas la zona de mando. En
     * Commander son 100, que es como las cuenta el jugador; "99 cartas" parecia
     * un mazo al que le faltaba una (itch.io, 09-10-2026). El editor si dice
     * "99 + comandante", que es donde se monta.
     */
    static int totalCards(final forge.deck.Deck deck) {
        if (deck == null) {
            return 0;
        }
        final int main = deck.getMain().countAll();
        return deck.has(forge.deck.DeckSection.Commander)
                ? main + deck.get(forge.deck.DeckSection.Commander).countAll() : main;
    }

    /** La papelera de este mazo, si lo suyo es que se pueda borrar. */
    private Button bin;

    /**
     * Pone la papelera en la esquina de la portada.
     *
     * <p><b>Se ve en el mazo elegido y en el que tienes debajo del raton</b>, no
     * en los sesenta a la vez. Las dos condiciones hacen falta y por motivos
     * distintos: en el elegido, porque si no <i>nadie descubre que existe</i> —
     * un boton que solo aparece al pasar por encima hay que saber buscarlo; al
     * pasar por encima, porque borrar un mazo que no es el elegido no deberia
     * obligar a elegirlo antes.
     *
     * <p>Lo que no se hace es encenderlas todas: es lo unico de esta pantalla
     * que no se puede deshacer, y una rejilla llena de papeleras invita justo a
     * lo que no hay que hacer.
     *
     * <p>Y consume su propio click: encima hay una baldosa entera que significa
     * "elige este mazo", asi que sin esto borrar seleccionaria tambien.
     */
    public void setOnDelete(final Runnable onDelete) {
        if (onDelete == null || !(getChildren().get(0) instanceof StackPane box)) {
            return;
        }
        bin = new Button(NeoText.get("deck.delete"));
        // Estilo propio y no el `btn-danger` de siempre, por una razon que solo
        // se ve mirandolo: aquel es transparente con el texto apagado, y encima
        // del arte de una carta — que es dibujo a todo color — no se lee. Se
        // dibujo bien desde el primer momento y aun asi parecia que no estaba.
        bin.getStyleClass().add("deck-tile-bin");
        bin.setFocusTraversable(false);
        bin.setVisible(false);
        bin.setOnAction(e -> onDelete.run());
        bin.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_CLICKED,
                javafx.event.Event::consume);

        StackPane.setAlignment(bin, Pos.TOP_RIGHT);
        StackPane.setMargin(bin, new Insets(6));
        box.getChildren().add(bin);

        hoverProperty().addListener((o, was, now) -> updateBin());
    }

    private void updateBin() {
        if (bin != null) {
            bin.setVisible(isHover() || selected);
        }
        if (mover != null) {
            mover.setVisible(isHover() || selected);
        }
        if (renamer != null) {
            renamer.setVisible(isHover() || selected);
        }
    }

    private Button renamer;

    /**
     * Pone "Mas..." DEBAJO DE LA PAPELERA, en la columna de la derecha: abre
     * el menu con Renombrar, Duplicar y Notas (Discord, 21 y 22-11-2026). Un
     * boton y no tres: encima de una carta, cuatro palabras se comian el arte,
     * y en una baldosa estrecha (Steam Deck) se pisaban. Borrar se queda
     * aparte, arriba: lo que no se deshace no va en el mismo menu que lo que si
     * (principio 6b). Le pasa el propio boton a quien lo llama, que es donde se
     * ancla el menu. Se ve cuando se ve la papelera. Llamar DESPUES de
     * {@link #setOnDelete}.
     */
    public void setOnMore(final java.util.function.Consumer<javafx.scene.Node> onMore) {
        if (onMore == null || !(getChildren().get(0) instanceof StackPane box)) {
            return;
        }
        renamer = new Button(NeoText.get("deck.tileMore"));
        renamer.getStyleClass().addAll("deck-tile-bin", "deck-tile-rename");
        renamer.setId("deck-tile-more");
        renamer.setFocusTraversable(false);
        renamer.setVisible(false);
        renamer.setMinSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        renamer.setOnAction(e -> onMore.accept(renamer));
        renamer.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_CLICKED,
                javafx.event.Event::consume);

        // La papelera y esto, en una columna arriba a la derecha. La columna no
        // se queda con los clics de lo que tiene debajo (la carta).
        final javafx.scene.layout.VBox column = new javafx.scene.layout.VBox(4);
        column.setAlignment(Pos.TOP_RIGHT);
        column.setPickOnBounds(false);
        column.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        if (bin != null) {
            box.getChildren().remove(bin);
            column.getChildren().add(bin);
        }
        column.getChildren().add(renamer);
        StackPane.setAlignment(column, Pos.TOP_RIGHT);
        StackPane.setMargin(column, new Insets(6));
        box.getChildren().add(column);

        if (bin == null && mover == null) {
            hoverProperty().addListener((o, was, now) -> updateBin());
        }
    }

    private Button mover;

    /**
     * Las notas del mazo ({@code forge.neo.deck.DeckNotes}), al pasar el raton
     * por la baldosa, en un globo: se leen sin abrir nada. Vacio, sin globo.
     */
    public void setNotes(final String notes) {
        if (notes == null || notes.isBlank()) {
            return;
        }
        final javafx.scene.control.Tooltip tip = new javafx.scene.control.Tooltip(
                NeoText.get("deck.notes") + "\n" + notes);
        tip.setWrapText(true);
        tip.setMaxWidth(UiScale.px(420));
        tip.setShowDelay(javafx.util.Duration.millis(400));
        tip.setShowDuration(javafx.util.Duration.INDEFINITE);
        javafx.scene.control.Tooltip.install(this, tip);
    }

    /**
     * Pone "Mover" en la esquina de enfrente de la papelera: llevar el mazo a
     * otra coleccion ({@code forge.neo.deck.DeckCollections}).
     *
     * <p>Se ve cuando se ve la papelera y por lo mismo — en el elegido para que
     * se descubra, al pasar por encima para no tener que elegirlo antes. Le
     * pasa el propio boton a quien lo llama, que es donde se ancla el menu.
     */
    public void setOnMove(final java.util.function.Consumer<javafx.scene.Node> onMove) {
        if (onMove == null || !(getChildren().get(0) instanceof StackPane box)) {
            return;
        }
        mover = new Button(NeoText.get("home.collection.move"));
        mover.getStyleClass().addAll("deck-tile-bin", "deck-tile-move");
        mover.setFocusTraversable(false);
        mover.setVisible(false);
        mover.setOnAction(e -> onMove.accept(mover));
        mover.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_CLICKED,
                javafx.event.Event::consume);

        StackPane.setAlignment(mover, Pos.TOP_LEFT);
        StackPane.setMargin(mover, new Insets(6));
        box.getChildren().add(mover);

        if (bin == null) {
            hoverProperty().addListener((o, was, now) -> updateBin());
        }
    }

    /**
     * EL BRACKET, en una pastilla ARRIBA a la izquierda, sobre el arte y
     * justo debajo de la barra del nombre ({@code forge.neo.deck.DeckBracket};
     * Discord, 19-11-2026). Rellena si lo has puesto tu, solo el borde si es
     * el calculado. Arriba y no abajo: a 1080p la primera fila de mazos solo
     * ensenya la mitad de arriba de la carta hasta que se baja. Por debajo de
     * "Mover" (arriba del todo, solo al pasar o elegido) para no pisarlo; y
     * fuera de las lineas de texto, que ya parten en dos. Al clicarla,
     * {@code onClick} con la propia pastilla (donde se ancla el menu); el clic
     * no llega a la carta.
     */
    public void setBracket(final int bracket, final boolean marked,
                           final java.util.function.Consumer<javafx.scene.Node> onClick) {
        if (!(getChildren().get(0) instanceof StackPane box)) {
            return;
        }
        final Button pill = new Button(NeoText.get("bracket.badge", bracket));
        pill.getStyleClass().add("deck-tile-bracket");
        if (marked) {
            pill.getStyleClass().add("deck-tile-bracket-marked");
        }
        pill.setId("deck-tile-bracket");
        pill.setFocusTraversable(false);
        pill.setMinSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        pill.setTooltip(new javafx.scene.control.Tooltip(
                NeoText.get("bracket.title") + " " + bracket + " · " + forge.neo.deck.DeckBracket.name(bracket)));
        pill.setOnAction(e -> onClick.accept(pill));
        pill.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_CLICKED, javafx.event.Event::consume);
        StackPane.setAlignment(pill, Pos.TOP_LEFT);
        StackPane.setMargin(pill, new Insets(artWidth * 0.16 + 6, 0, 0, 8));
        box.getChildren().add(pill);
        hasBracket = true;
    }

    private boolean hasBracket;

    /**
     * La pastilla de "no para rivales" ({@code forge.neo.deck.RivalDecks}):
     * debajo de la del bracket, encima del arte, asi que la baldosa mide lo
     * mismo. No recoge clics: se quita desde "Mas...". Llamar DESPUES de
     * {@link #setBracket}.
     */
    public void setRivalBanned() {
        if (!(getChildren().get(0) instanceof StackPane box)) {
            return;
        }
        final Label ban = new Label(NeoText.get("deck.rivalBan.badge"));
        ban.getStyleClass().add("deck-tile-ban");
        ban.setId("deck-tile-ban");
        ban.setMouseTransparent(true);
        ban.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        StackPane.setAlignment(ban, Pos.TOP_LEFT);
        StackPane.setMargin(ban, new Insets(artWidth * 0.16 + 6 + (hasBracket ? UiScale.px(28) : 0), 0, 0, 8));
        box.getChildren().add(ban);
        hasBan = true;
    }

    private boolean hasBan;

    /**
     * Las partidas ganadas y perdidas con el ({@code forge.neo.deck.DeckRecord}),
     * en la misma columna de pastillas: encima del arte, asi que la baldosa mide
     * lo mismo. Sin partidas no hay pastilla. Llamar DESPUES de
     * {@link #setBracket} y {@link #setRivalBanned}.
     */
    public void setRecord(final forge.neo.deck.DeckRecord record) {
        if (record == null || record.isEmpty() || !(getChildren().get(0) instanceof StackPane box)) {
            return;
        }
        final Label pill = new Label(NeoText.get("deck.record.badge", record.won(), record.lost()));
        pill.getStyleClass().add("deck-tile-record");
        pill.setId("deck-tile-record");
        pill.setMouseTransparent(true);
        pill.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
        final int above = (hasBracket ? 1 : 0) + (hasBan ? 1 : 0);
        StackPane.setAlignment(pill, Pos.TOP_LEFT);
        StackPane.setMargin(pill, new Insets(artWidth * 0.16 + 6 + above * UiScale.px(28), 0, 0, 8));
        box.getChildren().add(pill);
    }

    /** Si el mazo lleva comandante de verdad, no una portada de repuesto. */
    public static boolean hasCommander(final Deck deck) {
        return deck != null && deck.has(DeckSection.Commander)
                && !deck.get(DeckSection.Commander).isEmpty();
    }

    /** El comandante del mazo, o la primera carta si no lo tiene. */
    public static PaperCard commanderOf(final Deck deck) {
        // El comandante, o la portada elegida (23-10-2026), o la primera.
        return forge.neo.deck.DeckCover.of(deck);
    }

    public Deck getDeck() {
        return deck;
    }

    private boolean selected;

    public void setSelected(final boolean on) {
        selected = on;
        pseudoClassStateChanged(SELECTED, on);
        cover.setSelectable(on);
        updateBin();
    }

    public void refresh() {
        cover.refresh();
    }
}
