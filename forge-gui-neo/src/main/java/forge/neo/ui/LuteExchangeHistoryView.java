package forge.neo.ui;

import forge.neo.NeoText;

import forge.item.PaperCard;
import forge.neo.lute.LutePools.Rarity;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import java.util.*;
import java.util.function.Function;

/** Shared solo/private-game tournament receipts. Only the caller's disclosed cards are supplied.
 * Never reads a collection, reserve, host state or private rival deck. */
public final class LuteExchangeHistoryView {
    private LuteExchangeHistoryView(){}
    public enum Reason { ELIMINATED, EXCESS }
    public record ReturnRow<T>(int round,String player,Reason reason,int count,List<T> cards){
        public ReturnRow{
            Objects.requireNonNull(player);Objects.requireNonNull(reason);
            cards=List.copyOf(cards);
            if(count<cards.size())throw new IllegalArgumentException(NeoText.get("lute.invalidReturnCount"));
        }
        public String toString(){
            return NeoText.get("lute.round")+round+" · "+player+" · "+count+NeoText.get("lute.cards4")+
                (reason==Reason.ELIMINATED?NeoText.get("lute.eliminatedCollection"):NeoText.get("lute.excessCards"));
        }
    }
    /** Deliberately has no card identities or deck contents. */
    public record RivalRow(int round,String player,int payment,Rarity paidRarity,int quantity,Rarity rarity,String color){
        public String toString(){return (round>0?NeoText.get("lute.round")+round:round<0?NeoText.get("lute.beforeRound1"):NeoText.get("lute.tournamentRoundNotRecorded"))+" · "+player+" · "+payment+" "+paidRarity+" → "+quantity+" "+rarity+" · "+color;}
    }
    private static Label caption(String text){
        var label=new Label(text);label.getStyleClass().add("caption");label.setWrapText(true);return label;
    }
    private static void show(Region node,boolean show){node.setVisible(show);node.setManaged(show);}
    private static VBox panel(Label heading,ListView<?> list){
        heading.setStyle("-fx-font-weight: bold; -fx-font-size: 1.15em;");
        heading.setWrapText(true);
        var box=new VBox(8,heading,list);box.getStyleClass().add("lute-panel");
        box.setMinWidth(0);box.setPadding(new Insets(12));VBox.setVgrow(list,Priority.ALWAYS);return box;
    }
    // Preserve the selected occurrence, not just its first equal aggregate.
    private static <T> int sameOccurrence(List<T> old,List<T> next,int selected){
        if(selected<0||selected>=old.size())return -1;
        T value=old.get(selected);int occurrence=0;
        for(int i=0;i<selected;i++)if(Objects.equals(old.get(i),value))occurrence++;
        for(int i=0;i<next.size();i++)if(Objects.equals(next.get(i),value)&&occurrence--==0)return i;
        return -1;
    }
    private static <T> void cells(ListView<T> list,Function<T,String> text){
        list.setCellFactory(v->new ListCell<>(){
            @Override protected void updateItem(T item,boolean empty){
                super.updateItem(item,empty);
                setText(empty||item==null?null:text.apply(item));
                setGraphic(null);
            }
        });
    }
    private static void notice(Label note,boolean incomplete){
        note.setText(incomplete?NeoText.get("lute.olderReceiptsMayBeUnavailableOlderSave"):"");
        show(note,incomplete);
    }
    public static final class Rivals extends VBox {
        private final Label heading=caption(""),note=caption("");
        private final ListView<RivalRow> rows=new ListView<>();
        private List<RivalRow> current=List.of();
        public Rivals(){
            super(8);setId("lute-rival-history-panel");setPadding(new Insets(12));
            heading.setId("lute-rival-summary");note.setId("lute-rival-history-notice");
            rows.setId("lute-rival-exchanges");
            rows.setPlaceholder(caption(NeoText.get("lute.noTradesYetCompletedPlayerAndRival")));
            cells(rows,RivalRow::toString);
            getChildren().addAll(heading,note,rows);VBox.setVgrow(rows,Priority.ALWAYS);
            update(List.of(),false,false);
        }
        public void update(List<RivalRow> entries,boolean incomplete,boolean reset){
            heading.setText(entries.size()+NeoText.get("lute.completedTradesCardIdentitiesRemainPrivate"));
            notice(note,incomplete);
            if(!reset&&entries.equals(current))return;
            int oldIndex=rows.getSelectionModel().getSelectedIndex();
            // Presentation newest first; track occurrences in chronological order
            // so adding an identical new exchange cannot shift the selection.
            int chronological=current.size()-1-oldIndex;
            int next=reset||oldIndex<0?-1:sameOccurrence(current,entries,chronological);
            current=List.copyOf(entries);
            var ordered=new ArrayList<>(current);Collections.reverse(ordered);
            rows.getItems().setAll(ordered);
            if(next>=0)rows.getSelectionModel().select(current.size()-1-next);
            else rows.getSelectionModel().clearSelection();
        }
    }
    public static final class Returns<T> extends VBox {
        private final Label heading=new Label(),note=caption(""),detail=caption("");
        private final ListView<ReturnRow<T>> rows=new ListView<>();
        private final ListView<T> cards=new ListView<>();
        private final VBox preview=new VBox(8);
        private final Function<T,String> cardName;
        private Function<T,PaperCard> printing;
        private List<ReturnRow<T>> current=List.of();
        public Returns(Function<T,String> cardName){
            super(8);this.cardName=Objects.requireNonNull(cardName);
            setId("lute-return-history-panel");setPadding(new Insets(12));
            heading.setId("lute-return-summary");note.setId("lute-return-history-notice");detail.setId("lute-return-detail");
            rows.setId("lute-return-entries");cards.setId("lute-return-cards");preview.setId("lute-return-preview");
            rows.setPlaceholder(caption(NeoText.get("lute.noCollectionsReturnedYet")));
            cards.setPlaceholder(caption(NeoText.get("lute.selectAReturnedCollection")));
            cells(rows,ReturnRow::toString);cells(cards,cardName);
            var left=panel(heading,rows);left.getChildren().add(1,note);left.setPrefWidth(400);
            var right=panel(new Label(NeoText.get("lute.cardsReturned")),cards);right.getChildren().add(1,detail);right.setPrefWidth(500);
            HBox.setHgrow(left,Priority.ALWAYS);HBox.setHgrow(right,Priority.ALWAYS);
            preview.setAlignment(Pos.CENTER);preview.setPadding(new Insets(12));show(preview,false);
            var body=new HBox(14,left,right,preview);body.setMinWidth(0);VBox.setVgrow(body,Priority.ALWAYS);
            getChildren().add(body);
            rows.getSelectionModel().selectedItemProperty().addListener((o,a,b)->showCards(b));
            cards.getSelectionModel().selectedItemProperty().addListener((o,a,b)->showPreview(b));
            update(List.of(),false,true,null);
        }
        public void update(List<ReturnRow<T>> entries,boolean incomplete,boolean reset,Function<T,PaperCard> resolver){
            printing=resolver;
            heading.setText((entries.stream().anyMatch(r->r.reason()==Reason.EXCESS)?NeoText.get("lute.reserveReturns"):NeoText.get("lute.returnedCollections"))+
                " · "+entries.size()+" · "+entries.stream().mapToLong(ReturnRow::count).sum()+NeoText.get("lute.cards2"));
            notice(note,incomplete);
            if(!reset&&entries.equals(current))return;
            var old=rows.getSelectionModel().getSelectedItem();
            int oldCard=cards.getSelectionModel().getSelectedIndex();
            int next=reset?-1:sameOccurrence(current,entries,rows.getSelectionModel().getSelectedIndex());
            current=List.copyOf(entries);
            rows.getSelectionModel().clearSelection();
            rows.getItems().setAll(current);
            if(next>=0){
                rows.getSelectionModel().select(next);
                if(old!=null&&oldCard>=0&&oldCard<cards.getItems().size())cards.getSelectionModel().select(oldCard);
            }else if(!current.isEmpty())rows.getSelectionModel().selectFirst();
            else showCards(null);
        }
        private void showCards(ReturnRow<T> entry){
            cards.getSelectionModel().clearSelection();cards.getItems().clear();showPreview(null);
            if(entry==null){show(detail,false);cards.setPlaceholder(caption(NeoText.get("lute.selectAReturnedCollection")));return;}
            int hidden=entry.count()-entry.cards().size();
            detail.setText(hidden>0?hidden+NeoText.get("lute.card2")+(hidden==1?NeoText.get("lute.identityIs"):NeoText.get("lute.identitiesAre"))+NeoText.get("lute.unavailable"):"");
            show(detail,hidden>0);
            cards.setPlaceholder(caption(entry.count()==0?NeoText.get("lute.noCardsWereReturned"):NeoText.get("lute.cardIdentitiesAreNotAvailableForThis")));
            cards.getItems().setAll(entry.cards());
            if(!entry.cards().isEmpty())cards.getSelectionModel().selectFirst();
        }
        private void showPreview(T card){
            preview.getChildren().clear();show(preview,false);
            if(card==null||printing==null)return;
            try{
                var paper=printing.apply(card);
                if(paper==null)return;
                preview.getChildren().add(LuteDashboardView.preview(paper,UiScale.px(220)));
                show(preview,true);
            }catch(RuntimeException unavailable){/* Keep the exact printing name even when artwork/printing is unavailable. */}
        }
    }
}
