package forge.neo.ui;

import forge.neo.NeoText;

import javafx.geometry.Pos;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.FlowPane;
import java.util.Locale;
import java.util.function.IntConsumer;

/** Five independent native mana toggles. Zero means no palette selected,
 * not a colorless-only restriction. WUBRG bits match LuteColorPlan. */
final class LuteManaSelector extends FlowPane {
    private static final String[] LETTERS={"W","U","B","R","G"};
    private static final String[] NAMES={"lute.white","lute.blue","lute.black","lute.red","lute.green"};
    private final ToggleButton[] colors=new ToggleButton[5];
    private int mask;

    LuteManaSelector(String id,IntConsumer onChange){
        super(UiScale.px(8),UiScale.px(6));
        setId(id);setAlignment(Pos.CENTER_LEFT);
        setMinWidth(0);setPrefWrapLength(UiScale.px(256));
        for(int i=0;i<colors.length;i++){
            final int bit=1<<i;
            String letter=LETTERS[i],name=NeoText.get(NAMES[i]);
            var button=new ToggleButton(letter);
            colors[i]=button;button.setId(id+"-"+letter.toLowerCase(Locale.ROOT));
            button.setAccessibleText(name);button.setTooltip(new Tooltip(name+NeoText.get("lute.clickToToggle")));
            button.getStyleClass().addAll("lute-mana-toggle","mana-"+letter.toLowerCase(Locale.ROOT));
            double size=UiScale.px(42);
            button.setMinSize(size,size);button.setPrefSize(size,size);button.setMaxSize(size,size);
            var symbol=ManaIcons.view(letter,UiScale.px(28));
            if(symbol!=null){
                symbol.getStyleClass().add("lute-mana-symbol");
                button.setGraphic(symbol);button.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
            }
            button.setOnAction(e->{
                mask=button.isSelected()?mask|bit:mask&~bit;
                onChange.accept(mask);
            });
            getChildren().add(button);
        }
    }
    void compact(){
        setHgap(UiScale.px(5));setVgap(UiScale.px(4));
        double size=UiScale.px(36);
        // Keep the compact palette atomic in its enclosing adaptive toolbar.
        // Extra pixels cover per-button layout snapping at fractional UI scale.
        double width=5*Math.ceil(size)+4*Math.ceil(getHgap())+UiScale.px(4);
        setPrefWrapLength(width);setMinWidth(width);setPrefWidth(width);setMaxWidth(width);
        for(var button:colors){
            button.setMinSize(size,size);button.setPrefSize(size,size);button.setMaxSize(size,size);
            if(button.getGraphic() instanceof javafx.scene.image.ImageView view){
                view.setFitWidth(UiScale.px(24));view.setFitHeight(UiScale.px(24));
            }
        }
    }
    int mask(){return mask;}
    void setMask(int value){
        if(value<0||value>31)throw new IllegalArgumentException(NeoText.get("lute.invalidManaPalette"));
        mask=value;
        for(int i=0;i<colors.length;i++)colors[i].setSelected((value&(1<<i))!=0);
    }
}
