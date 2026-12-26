package forge.neo.ui;

import forge.game.card.CardView;
import forge.item.PaperCard;
import forge.neo.card.CardNode;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ScrollPane;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * Una rejilla de cartas con paginas, para elegir una o varias: los comandantes, los
 * planeswalkers y la coleccion de Planar Conquest. Por paginas porque una coleccion
 * llega a miles, y cada carta pide su imagen al montarse.
 */
final class ConquestCardGrid extends VBox {

    private static final int PAGE = 40;

    private final FlowPane flow = new FlowPane();
    private final ScrollPane scroll = new ScrollPane(flow);
    private final Pager pager = new Pager(PAGE, this::paint);
    private final Map<PaperCard, Region> frames = new HashMap<>();
    private final double width;
    private final Function<PaperCard, Node> caption;
    private final Consumer<PaperCard> onClick;
    private List<PaperCard> cards = List.of();
    private Predicate<PaperCard> selected = c -> false;
    private Node last;

    /** @param caption lo que va debajo de cada carta, o null si no va nada */
    ConquestCardGrid(final double width, final Function<PaperCard, Node> caption, final Consumer<PaperCard> onClick) {
        this.width = width;
        this.caption = caption;
        this.onClick = onClick;
        flow.setHgap(14);
        flow.setVgap(14);
        flow.setRowValignment(javafx.geometry.VPos.TOP);
        flow.setPadding(new Insets(16, 20, 16, 20));
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        scroll.getStyleClass().add("rogue-map-scroll");
        VBox.setVgrow(scroll, Priority.ALWAYS);
        pager.setAlignment(Pos.CENTER);
        pager.setPadding(new Insets(6));
        getChildren().addAll(scroll, pager);
    }

    /** @param keepPage si es la misma lista con algo cambiado: no volver a la primera pagina */
    void setCards(final List<PaperCard> list, final Predicate<PaperCard> isSelected, final boolean keepPage) {
        cards = list;
        selected = isSelected;
        if (!keepPage) {
            pager.reset();
        }
        pager.setTotal(list.size());
        final boolean pages = list.size() > PAGE;
        pager.setVisible(pages);
        pager.setManaged(pages);
        paint();
    }

    /** Algo detras de la ultima carta, en su mismo hueco (o null). Antes de {@code setCards}. */
    void setLast(final Node node) {
        last = node;
    }

    /** Solo los marcos: nada se vuelve a montar. */
    void repaintSelection() {
        frames.forEach((c, f) -> ConquestPage.mark(f, selected.test(c)));
    }

    /** Va a donde esta esa carta: a su pagina y a su altura. */
    void goTo(final PaperCard card) {
        pager.goToItem(cards.indexOf(card));
        final Region frame = frames.get(card);
        if (frame != null) {
            ConquestPage.reveal(scroll, frame);
        }
    }

    private void paint() {
        frames.clear();
        flow.getChildren().clear();
        scroll.setVvalue(0);
        for (final PaperCard c : cards.subList(Math.min(pager.from(), cards.size()), Math.min(pager.to(), cards.size()))) {
            final CardNode node = new CardNode(width);
            node.setRotationEnabled(false);
            node.setHoverEnabled(false);
            node.setBadgesVisible(false);
            node.setCard(CardView.getCardForUi(c));
            final Region frame = new Region();
            frame.getStyleClass().add("cq-card-frame");
            frame.setMouseTransparent(true);
            final StackPane card = new StackPane(node, frame);
            card.setMaxSize(USE_PREF_SIZE, USE_PREF_SIZE);
            card.getStyleClass().add("cq-card");
            final VBox cell = new VBox(4, card);
            cell.setAlignment(Pos.TOP_CENTER);
            cell.setMaxWidth(width);
            if (caption != null) {
                final Node text = caption.apply(c);
                if (text != null) {
                    cell.getChildren().add(text);
                }
            }
            cell.setOnMouseClicked(e -> {
                if (e.getButton() == MouseButton.PRIMARY) {
                    onClick.accept(c);
                }
            });
            ConquestPage.mark(frame, selected.test(c));
            frames.put(c, frame);
            flow.getChildren().add(cell);
        }
        if (last != null && pager.to() >= cards.size()) {
            flow.getChildren().add(last);
        }
    }
}
