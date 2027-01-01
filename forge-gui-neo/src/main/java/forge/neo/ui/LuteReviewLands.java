package forge.neo.ui;

import forge.card.CardEdition;
import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.deck.DeckEditor;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleButton;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import java.util.ArrayList;
import java.util.List;

/** Move the existing review controls into the builder's own header; never change the card area. */
public final class LuteReviewLands {
    private static final String KEY = LuteReviewLands.class.getName();
    private LuteReviewLands() {}
    public interface Host { Region luteBasicChip(PaperCard card); }

    public static List<PaperCard> available(DeckEditor editor) {
        if (!editor.isLimited()) return List.of();
        return editor.find("", true, p -> editor.owned(p) == Integer.MAX_VALUE,
                Integer.MAX_VALUE, false).cards;
    }

    public static void mount(BorderPane review, BorderPane layout, DeckStackView stack,
                             DeckEditor editor, ComboBox<CardEdition> sourceEdition, Host host) {
        if (!editor.isLimited() || review.getProperties().containsKey(KEY) || available(editor).isEmpty()) return;
        // Check the known native layout first. If any structure differs, leave the native
        // review intact. No anonymous control lookups or changes to the actual stack.
        if (!(layout.getTop() instanceof VBox header) || header.getChildren().size()!=2
                || !(header.getChildren().get(0) instanceof HBox titleBar)
                || !(header.getChildren().get(1) instanceof Label status)
                || !(stack.getContent() instanceof VBox content) || content.getChildren().size()!=2
                || !(content.getChildren().get(0) instanceof HBox strip) || strip.getChildren().size()!=4
                || !(strip.getChildren().get(0) instanceof HBox group)
                || !(strip.getChildren().get(1) instanceof TextField search)
                || !"deck-review-search".equals(search.getId())
                || !(strip.getChildren().get(3) instanceof Label zoomHint)
                || !(review.getTop() instanceof HBox reviewBar) || reviewBar.getChildren().size()!=4
                || !(reviewBar.getChildren().get(0) instanceof Label scaleLabel)
                || reviewBar.getChildren().get(1)!=stack.reviewScaleControl()
                || !(reviewBar.getChildren().get(3) instanceof ToggleButton statsToggle)
                || !"lute-visual-stats-toggle".equals(statsToggle.getId())
                || review.getCenter()!=stack) {
            System.err.println("L.U.T.E. toolbar: native layout did not match; left unchanged");
            return;
        }
        Panel panel=null;
        try {
            panel=new Panel(review,header,titleBar,status,content,strip,group,search,zoomHint,reviewBar,scaleLabel,
                    stack.reviewScaleControl(),statsToggle,editor,sourceEdition,host);
            panel.attach();
            review.getProperties().put(KEY,panel);
        } catch (RuntimeException ex) {
            if (panel!=null) panel.restoreNative();
            System.err.println("L.U.T.E. toolbar could not mount: "+ex);
        }
    }

    public static void update(BorderPane review) {
        if (review != null && review.getProperties().get(KEY) instanceof Panel p) p.refresh();
    }
    public static void setReview(BorderPane review, boolean active) {
        if (review != null && review.getProperties().get(KEY) instanceof Panel p) p.show(active);
    }

    private static final class Panel {
        final BorderPane review;
        final VBox header,content;
        final Label status,zoomHint;
        final ToggleButton statsToggle;
        final HBox titleBar,strip,group,reviewBar,scale;
        final TextField search;
        final Label scaleLabel;
        final ComboBox<?> scaleControl;
        final FlowPane row = new FlowPane();
        final Label lands = new Label(NeoText.get("lute.deck.basics"));
        final ComboBox<CardEdition> edition = new ComboBox<>();
        final ComboBox<CardEdition> sourceEdition;
        final DeckEditor editor;
        final Host host;
        final List<Node> chipNodes = new ArrayList<>();
        boolean syncing;
        Panel(BorderPane review,VBox header,HBox titleBar,Label status,VBox content,
              HBox strip,HBox group,TextField search,Label zoomHint,HBox reviewBar,Label scaleLabel,
              ComboBox<?> scaleControl,ToggleButton statsToggle,DeckEditor editor,
              ComboBox<CardEdition> sourceEdition,Host host) {
            this.review=review;this.header=header;this.titleBar=titleBar;this.status=status;
            this.content=content;this.zoomHint=zoomHint;this.statsToggle=statsToggle;
            this.strip=strip;this.group=group;
            this.search=search;this.reviewBar=reviewBar;this.scaleLabel=scaleLabel;
            this.scaleControl=scaleControl;this.editor=editor;this.sourceEdition=sourceEdition;this.host=host;
            row.setId("lute-review-toolbar"); row.setAlignment(Pos.CENTER_LEFT);
            row.setHgap(UiScale.px(8)); row.setVgap(UiScale.px(6));
            row.setPrefWrapLength(UiScale.px(1560)); row.setMinWidth(0); row.setMaxWidth(Double.MAX_VALUE);
            scale=new HBox(UiScale.px(6)); scale.setAlignment(Pos.CENTER_LEFT);
            scale.setId("lute-review-toolbar-scale");
            lands.getStyleClass().add("caption");lands.setId("lute-review-basics-heading");
            edition.setId("lute-review-basic-edition");
            edition.getStyleClass().add("builder-sort");
            edition.setConverter(sourceEdition.getConverter());
            edition.setTooltip(sourceEdition.getTooltip()==null?null:new javafx.scene.control.Tooltip(sourceEdition.getTooltip().getText()));
            edition.setOnAction(e->{
                if(syncing || edition.getValue()==null)return;
                editor.setBasicLandSet(edition.getValue());
                sourceEdition.setValue(edition.getValue());
                refresh();
            });
            // Create the controls before moving any native nodes.
            refresh();
        }
        void attach() {
            // Both previous rows must be detached, not just emptied. The stack's
            // fixed-height original strip otherwise still consumes 34 scaled pixels.
            strip.getChildren().removeAll(group,search,zoomHint);
            reviewBar.getChildren().removeAll(scaleLabel,scaleControl,statsToggle);
            content.getChildren().remove(strip);
            review.setTop(null);
            if(content.getChildren().size()!=1 || review.getTop()!=null)
                throw new IllegalStateException(NeoText.get("lute.obsoleteRowsNotRemoved"));
            scale.getChildren().setAll(scaleLabel,scaleControl);
            row.getChildren().setAll(group,search,scale,lands,edition);
            row.getChildren().addAll(chipNodes);
            show(true);
        }
        void show(boolean on) {
            if(on) {
                if(header.getChildren().contains(row))return;
                if(!header.getChildren().remove(status))return;
                row.getChildren().add(0,status);
                header.getChildren().add(row);
                titleBar.getChildren().addAll(zoomHint,statsToggle);
                // Title row retains existing buttons and the original native statistics
                // toggle. Hide the nonessential hint on narrow windows, never the toggle.
                zoomHint.visibleProperty().bind(header.widthProperty().greaterThanOrEqualTo(UiScale.px(1050)));
                zoomHint.managedProperty().bind(zoomHint.visibleProperty());
            } else {
                if(header.getChildren().remove(row)){
                    row.getChildren().remove(status);
                    if(!header.getChildren().contains(status))header.getChildren().add(status);
                }
                zoomHint.managedProperty().unbind();
                zoomHint.visibleProperty().unbind();
                zoomHint.setManaged(true);zoomHint.setVisible(true);
                titleBar.getChildren().removeAll(zoomHint,statsToggle);
            }
        }
        void restoreNative() {
            show(false);
            row.getChildren().removeAll(group,search,scale);
            scale.getChildren().removeAll(scaleLabel,scaleControl);
            if(!strip.getChildren().contains(group))strip.getChildren().add(0,group);
            if(!strip.getChildren().contains(search))strip.getChildren().add(1,search);
            if(!reviewBar.getChildren().contains(scaleLabel))reviewBar.getChildren().add(0,scaleLabel);
            if(!reviewBar.getChildren().contains(scaleControl))reviewBar.getChildren().add(1,scaleControl);
            if(!strip.getChildren().contains(zoomHint))strip.getChildren().add(zoomHint);
            if(!reviewBar.getChildren().contains(statsToggle))reviewBar.getChildren().add(statsToggle);
            if(!content.getChildren().contains(strip))content.getChildren().add(0,strip);
            if(review.getTop()!=reviewBar)review.setTop(reviewBar);
        }
        void refresh() {
            syncing=true;
            try {
                List<CardEdition> editions=editor.basicLandEditions();
                if(!edition.getItems().equals(editions))edition.getItems().setAll(editions);
                edition.setValue(editor.basicLandSet());
                edition.setVisible(!editions.isEmpty());edition.setManaged(!editions.isEmpty());
            } finally { syncing=false; }
            List<Node> replacement=new ArrayList<>();
            for(PaperCard p:available(editor)){
                Region chip=host.luteBasicChip(p);
                chip.setId("lute-review-basic-"+p.getName().toLowerCase(java.util.Locale.ROOT).replace(' ','-'));
                replacement.add(chip);
            }
            row.getChildren().removeAll(chipNodes);
            chipNodes.clear();chipNodes.addAll(replacement);
            if(row.getChildren().contains(lands))row.getChildren().addAll(chipNodes);
        }
    }
}
