package forge.neo.ui;

import forge.neo.NeoText;
import forge.neo.deck.DeckEditor;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

/**
 * La curva de mana del mazo: cuantos hechizos cuestan cada cantidad.
 *
 * <p>Es el unico grafico del deck builder, y esta porque responde de un vistazo
 * a la pregunta que todo el mundo se hace al montar un mazo: <i>¿voy a tener
 * algo que hacer los primeros turnos?</i> Una lista de numeros no la responde;
 * la silueta de las barras, si.
 *
 * <p>Las tierras no aparecen — no se lanzan — y todo lo de coste 7 o mas se
 * junta en la ultima barra, que es como se lee siempre una curva.
 */
public class ManaCurvePane extends VBox {

    private final HBox bars = new HBox(4);
    private final Label caption = new Label(NeoText.get("curve.caption"));
    private final HBox legend=new HBox(10);
    private final Label average=new Label();
    private final boolean review;

    private static final double MAX_HEIGHT = 64;

    public ManaCurvePane() { this(false); }

    public ManaCurvePane(boolean review) {
        this.review=review;
        if(review)open=true;
        getStyleClass().add("mana-curve");
        setSpacing(6);
        setPadding(new Insets(10, 12, 8, 12));

        caption.getStyleClass().add("caption");
        bars.setAlignment(Pos.BOTTOM_LEFT);
        bars.setMinHeight(UiScale.px(MAX_HEIGHT + 38));
        bars.setPrefHeight(UiScale.px(MAX_HEIGHT + 38));
        // Aire para la cifra de la barra mas alta: sin el, se montaba encima
        // del titulo.
        bars.setPadding(new Insets(UiScale.px(20), 0, 0, 0));

        // PLEGABLE (Ana, 06-10-2026: "se ensenyan demasiado pocas cartas del
        // mazo y la curva ocupa mucha"). Plegada de fabrica: queda su titulo en
        // una linea, y al clicarlo se abre. Se recuerda en neo.properties.
        caption.setCursor(javafx.scene.Cursor.HAND);
        caption.setId("mana-curve-toggle");
        caption.setOnMouseClicked(e -> {
            open = !open;
            if(!review){forge.neo.NeoSettings.set(OPEN_KEY, open ? "true" : null);
                forge.neo.NeoSettings.save();}
            applyOpen();
        });
        if(review){
            bars.setId("deck-review-curve-bars");
            legend.setId("deck-review-curve-legend");
            legend.setAlignment(Pos.CENTER);
            average.setId("deck-review-average");
            average.getStyleClass().add("home-subtitle");
            average.setMaxWidth(Double.MAX_VALUE);average.setAlignment(Pos.CENTER);
            getChildren().addAll(caption,legend,bars,average);
        }else getChildren().addAll(caption, bars);
        applyOpen();
    }

    private static final String OPEN_KEY = "deck.curveOpen";
    private boolean open = forge.neo.NeoSettings.getBool(OPEN_KEY, false)
            || Boolean.getBoolean("neo.deck.curveOpen");
    private String captionText = NeoText.get("curve.caption");

    private double barMinWidth = 22;

    /**
     * Para una columna de ancho fijo (el mazo de Rogue Commander): las barras se
     * reparten lo que haya y el titulo parte en dos lineas. Sin esto, abrirla
     * ensanchaba la columna y movia el mazo de al lado.
     */
    public ManaCurvePane fitTo(final double width) {
        barMinWidth = 0;
        bars.setSpacing(2);
        caption.setWrapText(true);
        setMinWidth(width);
        setPrefWidth(width);
        setMaxWidth(width);
        return this;
    }

    private void applyOpen() {
        bars.setVisible(open);
        bars.setManaged(open);
        caption.setText((open ? "▾  " : "▸  ") + captionText);
        if(review){
            legend.setVisible(open);legend.setManaged(open);
            average.setVisible(open);average.setManaged(open);
        }
    }

    /** Vuelve a dibujar con la curva que le pase el editor. */
    public void update(final int[] curve) {
        bars.getChildren().clear();

        int peak = 1;
        for (final int n : curve) {
            peak = Math.max(peak, n);
        }

        int total = 0;
        for (int cmc = 0; cmc < curve.length; cmc++) {
            total += curve[cmc];
            bars.getChildren().add(bar(cmc, curve[cmc], peak, curve.length));
        }

        captionText = total == 0
                ? NeoText.get("curve.caption")
                : NeoText.get("curve.captionWith", total);
        applyOpen();
    }

    /**
     * Una barra con su cuenta encima y su coste debajo.
     *
     * <p>La altura es proporcional al pico, no absoluta: lo que interesa es la
     * forma de la curva, no cuantas cartas hay en total.
     */
    private Region bar(final int cmc, final int count, final int peak, final int slots) {
        final Label value = new Label(count == 0 ? "" : String.valueOf(count));
        value.getStyleClass().add("curve-value");

        final Region fill = new Region();
        fill.getStyleClass().add("curve-bar");
        // Una barra de altura 0 no se ve; se le deja un hilo para que la casilla
        // vacia siga leyendose como parte de la curva.
        fill.setPrefHeight(count == 0 ? 2 : Math.max(4, UiScale.px(MAX_HEIGHT) * count / (double) peak));
        fill.setMinHeight(Region.USE_PREF_SIZE);
        fill.setMaxWidth(Double.MAX_VALUE);
        fill.pseudoClassStateChanged(EMPTY, count == 0);

        final Label label = new Label(cmc == slots - 1 ? (cmc + "+") : String.valueOf(cmc));
        label.getStyleClass().add("curve-label");

        final VBox column = new VBox(2, value, fill, label);
        column.setAlignment(Pos.BOTTOM_CENTER);
        column.setMinWidth(UiScale.px(barMinWidth));
        if (barMinWidth == 0) {
            column.setPrefWidth(0);
        }
        HBox.setHgrow(column, Priority.ALWAYS);
        return column;
    }

    private static final javafx.css.PseudoClass EMPTY =
            javafx.css.PseudoClass.getPseudoClass("empty");

    /** Review-only stacked mana curve, with creature and noncreature totals. */
    public void update(final forge.neo.deck.DeckReviewData data) {
        int peak=1;
        for(int i=0;i<data.creatures.length;i++)peak=Math.max(peak,data.creatures[i]+data.otherSpells[i]);
        legend.getChildren().setAll(legendItem(NeoText.get("lute.creatures2"),data.creatureCount,"curve-creature"),
                legendItem(NeoText.get("lute.otherSpells2"),data.otherCount,"curve-other"));
        bars.getChildren().clear();
        for(int i=0;i<data.creatures.length;i++){
            final int c=data.creatures[i],o=data.otherSpells[i];
            var total=new Label(Integer.toString(c+o));total.getStyleClass().add("curve-value");
            var stack=new VBox(0);stack.setMaxWidth(Double.MAX_VALUE);
            if(c+o==0)stack.getChildren().add(segment(2,"curve-empty"));
            else{
                if(o>0)stack.getChildren().add(segment(UiScale.px(MAX_HEIGHT)*o/peak,"curve-other"));
                if(c>0)stack.getChildren().add(segment(UiScale.px(MAX_HEIGHT)*c/peak,"curve-creature"));
            }
            var label=new Label(i==data.creatures.length-1?i+"+":Integer.toString(i));label.getStyleClass().add("curve-label");
            var column=new VBox(2,total,stack,label);column.setAlignment(Pos.BOTTOM_CENTER);
            column.setMinWidth(UiScale.px(22));column.setPrefWidth(UiScale.px(25));HBox.setHgrow(column,Priority.ALWAYS);
            javafx.scene.control.Tooltip.install(column,new javafx.scene.control.Tooltip(label.getText()+NeoText.get("lute.mana")+c+NeoText.get("lute.creatures3")+o+NeoText.get("lute.otherSpells3")));
            bars.getChildren().add(column);
        }
        average.setText(NeoText.get("lute.averageManaValue", String.format(java.util.Locale.ROOT, "%.2f", data.average)));
        captionText=NeoText.get("curve.captionWith",data.spells);
        applyOpen();
    }
    private static Region segment(double height,String style){
        var fill=new Region();fill.getStyleClass().addAll("review-curve-segment",style);
        fill.setMinHeight(height);fill.setPrefHeight(height);fill.setMaxHeight(height);
        fill.setMaxWidth(Double.MAX_VALUE);return fill;
    }
    private static HBox legendItem(String name,int total,String style){
        var swatch=segment(UiScale.px(9),style);swatch.setMinWidth(UiScale.px(9));swatch.setPrefWidth(UiScale.px(9));swatch.setMaxWidth(UiScale.px(9));
        var text=new Label(name+" "+total);text.getStyleClass().add("home-subtitle");
        var box=new HBox(5,swatch,text);box.setAlignment(Pos.CENTER_LEFT);return box;
    }

    /** Atajo: leer la curva directamente del editor. */
    public void update(final DeckEditor editor) {
        update(editor.manaCurve());
    }
}
