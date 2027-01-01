package forge.neo.ui;

import forge.neo.NeoText;

import forge.game.card.CardView;
import forge.item.PaperCard;
import forge.neo.card.CardNode;
import forge.neo.lute.*;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.*;
import java.util.*;
import java.util.function.Consumer;

/** A completed loss is saved before entering this screen. Card clicks build a
 * tentative offer; the ledger changes only on confirmation. */
public final class LuteAnteChoiceScreen extends BorderPane {
    /** The identity is opaque to the graphical screen: a solo Pick. */
    public record Candidate(PaperCard card,String zone,Object identity){}
    public interface Plan {
        LutePools.Rarity rarity();
        int total();
        List<LutePools.Rarity> tiers();
        Plan forTier(LutePools.Rarity rarity);
        Map<LutePools.Rarity,Integer> required();
        List<Candidate> options(List<Candidate> selected);
        LutePools.Rarity activeRarity(int selected);
        List<Candidate> preview(LutePools.Rarity rarity,List<Candidate> selected);
    }
    public interface Data {
        Plan plan();
        boolean expanded();
        boolean chooseTier();
        boolean tierOnly();
        boolean claiming();
        String instruction();
        String details(Plan plan);
        String message();
    }
    public interface Actions {
        void submit(LutePools.Rarity rarity,List<Candidate> picks);
        void exit();
        void viewCollection(LuteAnteChoiceScreen screen);
    }
    private record SoloPlan(LuteAnte.ChoicePlan source) implements Plan {
        public LutePools.Rarity rarity(){return source.rarity();}
        public int total(){return source.total();}
        public List<LutePools.Rarity> tiers(){return List.copyOf(source.tiers());}
        public Plan forTier(LutePools.Rarity rarity){return new SoloPlan(source.forTier(rarity));}
        public Map<LutePools.Rarity,Integer> required(){return source.required();}
        public List<Candidate> options(List<Candidate> selected){return candidates(source.options(soloPicks(selected)));}
        public LutePools.Rarity activeRarity(int selected){return source.activeRarity(selected);}
        public List<Candidate> preview(LutePools.Rarity rarity,List<Candidate> selected){return candidates(source.preview(rarity,soloPicks(selected)));}
    }
    private static List<Candidate> candidates(List<LuteAnte.Pick> picks){
        return picks.stream().map(p->new Candidate(p.card(),p.zone()==LuteAnte.Zone.MAIN?NeoText.get("lute.mainDeck"):NeoText.get("lute.unusedCollection"),p)).toList();
    }
    private static List<LuteAnte.Pick> soloPicks(List<Candidate> selected){return selected.stream().map(p->(LuteAnte.Pick)p.identity()).toList();}
    private static Data solo(LutePracticeSession session){
        return new Data(){
            public Plan plan(){return new SoloPlan(session.pendingAntePlan());}
            public boolean expanded(){return session.rewards().expandedAnte();}
            public boolean chooseTier(){return session.humanChoosesAnteTier();}
            public boolean tierOnly(){return chooseTier()&&!session.humanPicksAnteCards();}
            public boolean claiming(){return session.humanClaimsAnte();}
            public String instruction(){return tierOnly()?(session.rewards().loserChoosesAnte()?NeoText.get("lute.chooseOneAvailableRarityTheOpponentChooses"):NeoText.get("lute.chooseOneAvailableRarityCardsAreDrawn")):chooseTier()?NeoText.get("lute.browseAllEligibleRaritiesChooseOneTier"):expanded()?NeoText.get("lute.completeTheRaritySectionsFromHighestTo"):NeoText.get("lute.clickACardToSelectItRight");}
            public String details(Plan plan){var match=session.pendingAnte().result().match();int rival=match.first()==0?match.second():match.first();
                return NeoText.get("lute.round")+match.round()+(claiming()?NeoText.get("lute.wonAgainst2"):NeoText.get("lute.lostAgainst2"))+session.playerName(rival)+" · "+(expanded()?session.rewards().anteRollMode()+" · "+plan.total()+NeoText.get("lute.cardS"):plan.total()+" "+plan.rarity()+NeoText.get("lute.cardS"));}
            public String message(){return session.message().startsWith(NeoText.get("lute.anteSelectionFailed2"))||session.message().startsWith(NeoText.get("lute.pairingRemainsPending2"))||session.saveStatus().startsWith(NeoText.get("lute.notSaved"))?session.message()+" · "+session.saveStatus():"";}
        };
    }
    private Plan plan;
    private final Plan initialPlan;
    private final Data data;
    private boolean enabled=true,submitting;
    private final Label status=new Label();
    private final boolean expanded,tierOnly,chooseTier;
    private final EnumMap<LutePools.Rarity,Plan> variants=new EnumMap<>(LutePools.Rarity.class);
    private final EnumMap<LutePools.Rarity,List<Candidate>> initialTierOptions=new EnumMap<>(LutePools.Rarity.class);
    private final EnumMap<LutePools.Rarity,RadioButton> tierButtons=new EnumMap<>(LutePools.Rarity.class);
    private final ComboBox<String> scale=new ComboBox<>();
    private double cardScale=1.0;
    private LutePools.Rarity displayedRarity;
    private final VBox raritySections=new VBox(12),selectedSections=new VBox(12);
    private final EnumMap<LutePools.Rarity,Boolean> openSections=new EnumMap<>(LutePools.Rarity.class);
    private final Label details=new Label();
    private final List<Candidate> selected=new ArrayList<>();
    private final FlowPane available=new FlowPane(10,10),offer=new FlowPane(10,10);
    private final Label count=new Label();
    private final Button confirm=new Button(NeoText.get("lute.confirmAnte")),undo=new Button(NeoText.get("lute.undoLast")),clear=new Button(NeoText.get("lute.clear"));
    public LuteAnteChoiceScreen(LutePracticeSession session,Consumer<List<LuteAnte.Pick>> submit,Runnable exit,Consumer<LuteAnteChoiceScreen> viewCollection){
        this(solo(session),new Actions(){
            public void submit(LutePools.Rarity rarity,List<Candidate> picks){
                submit.accept(session.humanChoosesAnteTier()&&!session.humanPicksAnteCards()?session.automaticAnteTier(rarity):soloPicks(picks));
            }
            public void exit(){exit.run();}
            public void viewCollection(LuteAnteChoiceScreen screen){viewCollection.accept(screen);}
        });
    }
    public LuteAnteChoiceScreen(Data data,Actions actions){
        this.data=data;initialPlan=plan=data.plan();
        expanded=data.expanded();chooseTier=data.chooseTier();tierOnly=data.tierOnly();
        if(chooseTier)for(var r:initialPlan.tiers()){
            var variant=initialPlan.forTier(r);variants.put(r,variant);
            if(!tierOnly)initialTierOptions.put(r,variant.options(List.of()));
        }
        displayedRarity=plan.rarity();
        getStyleClass().addAll("table-root","home","lute-screen");setId("lute-ante-choice");setPadding(new Insets(UiScale.px(20)));
        getStylesheets().add(Objects.requireNonNull(getClass().getResource("/forge/neo/lute-ante-gallery.css")).toExternalForm());
        boolean claiming=data.claiming();
        var title=new Label(tierOnly?NeoText.get("lute.anteChooseYourRarity"):claiming?NeoText.get("lute.anteChooseCardsToClaim"):NeoText.get("lute.anteChooseCardsToSurrender"));title.getStyleClass().add("home-title");
        var instruction=new Label(data.instruction());
        instruction.setWrapText(true);instruction.getStyleClass().add("caption");
        var collection=new Button(NeoText.get("lute.viewCollection"));collection.setId("lute-ante-collection");
        collection.getStyleClass().add("btn-secondary");
        collection.setTooltip(new Tooltip(NeoText.get("lute.browseYourOwnedCardsWithoutChangingYour")));
        collection.setOnAction(e->actions.viewCollection(this));
        var headerGap=new Region();HBox.setHgrow(headerGap,Priority.ALWAYS);
        var titleRow=new HBox(12,title,headerGap);
        if(!tierOnly){
            scale.setId("lute-ante-scale");
            scale.getItems().setAll("70%","80%","90%","100%","115%","130%","150%");
            scale.setValue("100%");scale.setAccessibleText(NeoText.get("lute.cardScale"));
            scale.valueProperty().addListener((o,old,value)->{
                if(value==null)return;
                cardScale=Integer.parseInt(value.substring(0,value.length()-1))/100.0;
                refresh();
            });
            titleRow.getChildren().addAll(new Label(NeoText.get("lute.cardScale")),scale);
        }
        titleRow.getChildren().add(collection);titleRow.setAlignment(Pos.CENTER_LEFT);
        var header=new VBox(8,titleRow,details,instruction);
        if(chooseTier){
            var group=new ToggleGroup();var tiers=new HBox(10);tiers.setAlignment(Pos.CENTER_LEFT);
            var label=new Label(NeoText.get("lute.chooseRarity"));tiers.getChildren().add(label);
            for(var r:initialPlan.tiers()){
                var variant=variants.get(r);
                var button=new RadioButton(r+" · "+variant.total());button.setId("lute-ante-tier-"+r.name());button.setToggleGroup(group);button.setSelected(r==plan.rarity());
                button.setStyle("-fx-text-fill:"+rarityColor(r)+";");
                tierButtons.put(r,button);
                button.setOnAction(e->{
                    if(enabled&&!submitting&&selected.isEmpty()){activateTier(r);refresh();}
                    else tierButtons.get(displayedRarity).setSelected(true);
                });
                tiers.getChildren().add(button);
            }
            header.getChildren().add(tiers);
        }
        status.setWrapText(true);status.getStyleClass().add("caption");
        status.setText(data.message());status.visibleProperty().bind(status.textProperty().isNotEmpty());status.managedProperty().bind(status.visibleProperty());
        header.getChildren().add(status);header.setPadding(new Insets(0,0,UiScale.px(12),0));setTop(header);
        available.setAlignment(Pos.TOP_LEFT);offer.setAlignment(Pos.TOP_LEFT);
        var left=expanded?sectionPanel(tierOnly?NeoText.get("lute.availableRarity"):NeoText.get("lute.eligibleCards"),raritySections):panel(NeoText.get("lute.eligibleCards"),available);
        var right=expanded?sectionPanel(claiming?NeoText.get("lute.yourLoot"):NeoText.get("lute.yourPayment"),selectedSections):panel(claiming?NeoText.get("lute.yourLoot"):NeoText.get("lute.yourPayment"),offer);
        HBox.setHgrow(left,Priority.ALWAYS);HBox.setHgrow(right,Priority.ALWAYS);left.setMaxWidth(Double.MAX_VALUE);right.setMaxWidth(Double.MAX_VALUE);
        left.prefWidthProperty().bind(widthProperty().multiply(.65));right.prefWidthProperty().bind(widthProperty().multiply(.35));
        setCenter(new HBox(UiScale.px(14),left,right));
        confirm.setId("lute-ante-confirm");confirm.getStyleClass().add("btn-primary");
        confirm.setOnAction(e->{if(!confirm.isDisabled()){submitting=true;updateButtons();actions.submit(plan.rarity(),List.copyOf(selected));}});
        undo.setOnAction(e->{if(enabled&&!submitting&&!selected.isEmpty()){selected.remove(selected.size()-1);refresh();}});
        clear.setOnAction(e->{if(enabled&&!submitting){selected.clear();refresh();}});
        var leave=new Button(NeoText.get("lute.saveReturnToEvents"));leave.setId("lute-ante-save-exit");leave.getStyleClass().add("btn-secondary");leave.setOnAction(e->actions.exit());
        undo.getStyleClass().add("btn-secondary");clear.getStyleClass().add("btn-secondary");
        count.setId("lute-ante-selection-count");
        var footer=new HBox(10,count,new Region(),leave,undo,clear,confirm);HBox.setHgrow(footer.getChildren().get(1),Priority.ALWAYS);
        footer.setAlignment(Pos.CENTER_RIGHT);footer.setPadding(new Insets(UiScale.px(14),0,0,0));setBottom(footer);
        refresh();
    }
    private static VBox panel(String title,FlowPane grid){
        var label=new Label(title);label.getStyleClass().add("caption");
        var scroll=new ScrollPane(grid);scroll.getStyleClass().add("lute-board-scroll");scroll.setFitToWidth(true);scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        grid.setPadding(new Insets(8));grid.prefWrapLengthProperty().bind(scroll.widthProperty().subtract(26));
        VBox.setVgrow(scroll,Priority.ALWAYS);
        var panel=new VBox(8,label,scroll);panel.setPadding(new Insets(12));panel.setMinWidth(0);panel.getStyleClass().add("lute-panel");
        return panel;
    }
    private static VBox sectionPanel(String title,VBox content){
        var label=new Label(title);label.getStyleClass().add("caption");
        var scroll=new ScrollPane(content);scroll.getStyleClass().add("lute-board-scroll");scroll.setFitToWidth(true);scroll.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);
        content.setPadding(new Insets(8));VBox.setVgrow(scroll,Priority.ALWAYS);
        var panel=new VBox(8,label,scroll);panel.setPadding(new Insets(12));panel.setMinWidth(0);panel.getStyleClass().add("lute-panel");return panel;
    }
    private static String rarityColor(LutePools.Rarity r){return switch(r){case MYTHIC->"#e69b59";case RARE->"#d4b66b";case UNCOMMON->"#a6c4db";case COMMON->"#e4e4e1";};}
    private static String rarityTitle(LutePools.Rarity r){var s=r.name().toLowerCase(Locale.ROOT);return Character.toUpperCase(s.charAt(0))+s.substring(1);}
    private int countRarity(LutePools.Rarity r){return (int)selected.stream().filter(p->LuteTradeCards.rarity(p.card())==r).count();}
    private void activateTier(LutePools.Rarity r){
        if(!chooseTier||!selected.isEmpty()||!variants.containsKey(r))return;
        plan=variants.get(r);displayedRarity=r;
        tierButtons.get(r).setSelected(true);
    }
    private void pick(Candidate p,LutePools.Rarity r){
        if(!enabled||submitting||tierOnly)return;
        if(chooseTier&&r!=displayedRarity){
            if(!selected.isEmpty())return;
            activateTier(r);
        }
        if(selected.size()<plan.total()&&plan.options(selected).contains(p)){
            selected.add(p);refresh();
        }
    }
    private void refreshSections(){
        raritySections.getChildren().clear();selectedSections.getChildren().clear();
        if(tierOnly){
            var label=new Label(rarityTitle(plan.rarity())+" · "+plan.total()+NeoText.get("lute.cardS"));label.setStyle("-fx-text-fill:"+rarityColor(plan.rarity())+"; -fx-font-size: 18px;");
            raritySections.getChildren().addAll(label,new Label(NeoText.get("lute.thePaymentWillBeRevealedAfterConfirmation")));
            updateButtons();return;
        }
        var options=plan.options(selected);var active=plan.activeRarity(selected.size());int i=0;
        for(var r:LutePools.Rarity.values()){
            if(chooseTier&&!variants.containsKey(r))continue;
            var variant=chooseTier?variants.get(r):plan;
            int required=variant.required().getOrDefault(r,0);if(required==0)continue;
            int chosen=countRarity(r);boolean live=r==active;
            boolean otherTier=chooseTier&&r!=displayedRarity;
            boolean canSwitch=otherTier&&selected.isEmpty();
            boolean selectable=live||canSwitch;
            var grid=new FlowPane(10,10);grid.setAlignment(Pos.TOP_LEFT);grid.setPadding(new Insets(8));grid.prefWrapLengthProperty().bind(raritySections.widthProperty().subtract(50));
            grid.getStyleClass().add("lute-ante-card-grid");
            var cards=otherTier?initialTierOptions.get(r):live?options:chosen==required?List.<Candidate>of():plan.preview(r,selected);
            int previewIndex=0;
            for(var candidate:cards){
                var tile=tile(candidate,selectable?()->pick(candidate,r):null);
                if(live)tile.setId("lute-ante-option-"+i++);
                else tile.setId("lute-ante-preview-"+r.name()+"-"+previewIndex++);
                // Keep preview names/zone labels fully legible, dim only the card image.
                if(!selectable)tile.getChildren().get(0).setOpacity(.76);
                grid.getChildren().add(tile);
            }
            if(cards.isEmpty())grid.getChildren().add(new Label(chosen==required?NeoText.get("lute.complete"):chooseTier?NeoText.get("lute.noEligibleCards"):NeoText.get("lute.completeTheHigherSectionFirst")));
            String status=otherTier?(canSwitch?NeoText.get("lute.available2"):NeoText.get("lute.clearPicksToSwitch")):live?(chooseTier?NeoText.get("lute.active"):""):chosen==required?NeoText.get("lute.complete2"):NeoText.get("lute.preview");
            var heading=new Label(rarityTitle(r)+" · "+chosen+" / "+required+NeoText.get("lute.selected")+status);
            heading.setStyle("-fx-text-fill:"+rarityColor(r)+"; -fx-font-weight: bold;");
            var section=new TitledPane("",grid);section.setGraphic(heading);section.getStyleClass().add("lute-ante-section");section.setId("lute-ante-section-"+r.name());section.setAnimated(false);section.setExpanded(openSections.getOrDefault(r,true));
            section.expandedProperty().addListener((o,old,value)->openSections.put(r,value));raritySections.getChildren().add(section);
            if(otherTier)continue;
            var awarded=new FlowPane(10,10);awarded.prefWrapLengthProperty().bind(selectedSections.widthProperty().subtract(28));
            for(var pick:selected)if(LuteTradeCards.rarity(pick.card())==r)awarded.getChildren().add(tile(pick,null));
            var title=new Label(rarityTitle(r)+" · "+chosen+" / "+required);title.setStyle("-fx-text-fill:"+rarityColor(r)+"; -fx-font-weight: bold;");
            selectedSections.getChildren().addAll(title,awarded);
        }
        updateButtons();
    }
    private void refresh(){
        for(var entry:tierButtons.entrySet()){
            entry.getValue().setDisable(!selected.isEmpty()&&entry.getKey()!=displayedRarity);
        }
        details.setText(data.details(plan));
        if(expanded){refreshSections();return;}
        offer.getChildren().clear();
        available.getChildren().clear();
        if(selected.size()<plan.total()){
            int i=0;
            for(var candidate:plan.options(selected)){var tile=tile(candidate,()->pick(candidate,plan.rarity()));tile.setId("lute-ante-option-"+i++);available.getChildren().add(tile);}
        }else available.getChildren().add(new Label(NeoText.get("lute.complete")));

        for(var pick:selected)offer.getChildren().add(tile(pick,null));
        updateButtons();
    }
    private void updateButtons(){
        if(tierOnly)count.setText(plan.total()+NeoText.get("lute.cardSFromSelectedRarity"));
        else count.setText(selected.size()+" / "+plan.total()+NeoText.get("lute.cardsSelected"));
        confirm.setDisable(!enabled||submitting||!tierOnly&&selected.size()!=plan.total());
        undo.setDisable(!enabled||submitting||tierOnly||selected.isEmpty());
        clear.setDisable(!enabled||submitting||tierOnly||selected.isEmpty());
        tierButtons.forEach((r,b)->b.setDisable(!enabled||submitting||!selected.isEmpty()&&r!=displayedRarity));
    }
    public String cardScale(){return scale.getValue();}
    public void restoreScale(String value){if(value!=null&&scale.getItems().contains(value))scale.setValue(value);}
    private VBox tile(Candidate pick,Runnable choose){
        var view=CardView.getCardForUi(pick.card());
        double w=UiScale.px(125)*cardScale;
        var face=new CardNode(w);face.setRotationEnabled(false);face.setCard(view);
        var name=new Label(pick.card().getName());name.setWrapText(true);name.setMaxWidth(w);
        var zone=new Label(pick.zone());zone.getStyleClass().add("caption");
        var box=new VBox(3,face,name,zone);box.setAlignment(Pos.TOP_CENTER);box.setPrefWidth(w+8);
        box.getStyleClass().add("lute-trade-tile");
        if(choose!=null)box.getStyleClass().add("lute-ante-pickable");
        box.addEventFilter(javafx.scene.input.MouseEvent.MOUSE_CLICKED,e->{if(e.getButton()==MouseButton.SECONDARY)CardZoom.show(face,view);else if(e.getButton()==MouseButton.PRIMARY&&choose!=null)choose.run();e.consume();});
        if(choose!=null){box.setFocusTraversable(true);box.setOnKeyPressed(e->{if(e.getCode()==javafx.scene.input.KeyCode.ENTER||e.getCode()==javafx.scene.input.KeyCode.SPACE)choose.run();});}
        var tooltip=new Tooltip(pick.card().getName()+"\n"+pick.card().getRules().getType()+"\n"+pick.card().getRules().getOracleText());tooltip.setWrapText(true);tooltip.setMaxWidth(450);Tooltip.install(box,tooltip);
        return box;
    }
}
