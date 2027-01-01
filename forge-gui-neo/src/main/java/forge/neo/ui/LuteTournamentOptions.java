package forge.neo.ui;

import forge.neo.NeoText;

import forge.neo.lute.LuteTournament;
import forge.neo.lute.LuteSeries;
import forge.neo.lute.LuteMatchSeries;
import javafx.scene.control.*;
import javafx.scene.layout.*;
import javafx.util.StringConverter;
import java.util.List;
import java.util.stream.IntStream;

/** Event constraints shared with the deterministic tournament scheduler. */
final class LuteTournamentOptions extends VBox {
    private final ComboBox<String> format = new ComboBox<>();
    private final ComboBox<LuteSeries.Mode> progression = new ComboBox<>();
    private final Label progressionHint=new Label();
    private final VBox progressionArea=new VBox(5);
    private final ComboBox<Integer> qualifyingPlaces=new ComboBox<>();
    private final HBox qualificationRow=new HBox(8,new Label(NeoText.get("lute.qualifyForNextTournamentTop")),qualifyingPlaces);
    private final ComboBox<Integer> players;
    private final ComboBox<Integer> losses = new ComboBox<>();
    private final ComboBox<Integer> wins = new ComboBox<>();
    private final ComboBox<Integer> rounds = new ComboBox<>();
    private final ComboBox<String> match = new ComboBox<>();
    private final Label hint = new Label();
    private final Label roundsLabel=new Label(NeoText.get("lute.rounds3")),matchLabel=new Label(NeoText.get("lute.matchFormat"));
    private final GridPane limits = new GridPane();
    private boolean refreshing;
    private LuteRewardOptions rewardOptions;

    LuteTournamentOptions(ComboBox<Integer> players) {
        super(8);
        this.players = players;
        format.getItems().setAll(NeoText.get("lute.practice2"), NeoText.get("lute.elimination"), NeoText.get("lute.swiss"), NeoText.get("lute.roundRobin"), NeoText.get("lute.battleRoyal"));
        format.setId("lute-event-format"); format.setValue(NeoText.get("lute.swiss"));
        match.setId("lute-event-match"); match.getItems().setAll(NeoText.get("lute.bestOfOne"), NeoText.get("lute.bestOfThree"));
        match.setValue(NeoText.get("lute.bestOfOne"));
        losses.setId("lute-event-losses"); wins.setId("lute-event-wins"); rounds.setId("lute-event-rounds");
        StringConverter<Integer> capConverter = new StringConverter<>() {
            public String toString(Integer n) { return n == null ? "" : n == 0 ? NeoText.get("lute.unlimited") : n.toString(); }
            public Integer fromString(String value) { return NeoText.get("lute.unlimited").equals(value) ? 0 : Integer.valueOf(value); }
        };
        losses.setConverter(capConverter); wins.setConverter(capConverter);
        var top=new GridPane();setupGrid(top);
        top.addRow(0,new Label(NeoText.get("lute.tournamentFormat")),matchLabel,new Label(NeoText.get("lute.players2")));
        top.addRow(1,format,match,players);
        setupGrid(limits);
        limits.addRow(0,roundsLabel,new Label(NeoText.get("lute.lossLimit")),new Label(NeoText.get("lute.winLimit")));
        limits.addRow(1,rounds,losses,wins);
        for(var box:List.of(format,match,players,rounds,losses,wins,progression)){box.setMaxWidth(Double.MAX_VALUE);box.setMinWidth(0);box.getStyleClass().add("team-combo");}
        hint.getStyleClass().add("caption"); hint.setWrapText(true);
        progression.setId("lute-progression");
        progression.getItems().setAll(LuteSeries.Mode.values());progression.setValue(LuteSeries.Mode.STANDALONE);
        progressionHint.getStyleClass().add("caption");progressionHint.setWrapText(true);progressionHint.setMinWidth(0);
        qualifyingPlaces.setId("lute-ironman-cutoff");qualifyingPlaces.setValue(3);
        var progressRow=new HBox(8,progression,progressionHint);
        HBox.setHgrow(progression,Priority.ALWAYS);HBox.setHgrow(progressionHint,Priority.ALWAYS);
        progression.setPrefWidth(UiScale.px(205));progressionHint.setPrefWidth(UiScale.px(240));
        progressRow.setAlignment(javafx.geometry.Pos.CENTER_LEFT);
        progressionArea.getChildren().addAll(new Label(NeoText.get("lute.progression")),progressRow,qualificationRow);
        getChildren().addAll(top,limits,progressionArea,hint);
        progression.valueProperty().addListener((o,a,b)->{if(!refreshing){updateProgressionHint();if(rewardOptions!=null)rewardOptions.adjust(settings(),progression());}});
        format.valueProperty().addListener((o,a,b) -> refresh(true));
        players.valueProperty().addListener((o,a,b) -> refresh(false));
        rounds.valueProperty().addListener((o,a,b) -> refresh(false));
        losses.valueProperty().addListener((o,a,b) -> { if (!refreshing && rewardOptions != null) rewardOptions.adjust(settings(),progression()); });
        wins.valueProperty().addListener((o,a,b) -> { if (!refreshing && rewardOptions != null) rewardOptions.adjust(settings(),progression()); });
        refresh(true);
    }
    private static void setupGrid(GridPane g){
        g.setHgap(UiScale.px(8));g.setVgap(UiScale.px(4));
        for(int i=0;i<3;i++){var c=new ColumnConstraints();c.setPercentWidth(100.0/3);c.setHgrow(Priority.ALWAYS);c.setMinWidth(0);g.getColumnConstraints().add(c);}
    }
    void formatChanged(Runnable changed){
        for(var box:List.of(format,progression,qualifyingPlaces,losses,wins,rounds,match,players))
            box.valueProperty().addListener((o,a,b)->{if(!refreshing)changed.run();});
    }
    void connectRewards(LuteRewardOptions options) { rewardOptions = options; options.adjust(settings(),progression()); }
    private static void choices(ComboBox<Integer> box, List<Integer> values, int fallback) {
        Integer old = box.getValue();
        if (!box.getItems().equals(values)) box.getItems().setAll(values);
        box.setValue(old != null && values.contains(old) ? old : fallback);
    }
    private void refresh(boolean changedFormat) {
        if (refreshing) return;
        refreshing = true;
        try {
            boolean practice = NeoText.get("lute.practice2").equals(format.getValue());
            boolean elimination = NeoText.get("lute.elimination").equals(format.getValue());
            boolean rr = NeoText.get("lute.roundRobin").equals(format.getValue());
            boolean battle=NeoText.get("lute.battleRoyal").equals(format.getValue());
            String oldMatch = match.getValue();
            var modes = elimination ? List.of(NeoText.get("lute.bestOfOne"), NeoText.get("lute.bestOfThree"))
                    : List.of(NeoText.get("lute.bestOfOne"), NeoText.get("lute.bestOfTwo"), NeoText.get("lute.bestOfThree"));
            if (!match.getItems().equals(modes)) match.getItems().setAll(modes);
            match.setValue(modes.contains(oldMatch) ? oldMatch : NeoText.get("lute.bestOfOne"));
            limits.setVisible(!practice); limits.setManaged(!practice);matchLabel.setVisible(!practice);matchLabel.setManaged(!practice);match.setVisible(!practice);match.setManaged(!practice);
            progressionArea.setVisible(!practice);progressionArea.setManaged(!practice);
            if(practice)progression.setValue(LuteSeries.Mode.STANDALONE);
            progression.setDisable(practice);
            choices(players, rr ? List.of(4,6,8) : List.of(4,8,16,32), 8);
            choices(qualifyingPlaces,IntStream.range(1,players.getValue()).boxed().toList(),Math.min(3,players.getValue()-1));
            updateProgressionHint();
            int maxRounds = Math.min(7, players.getValue() - 1);
            if (elimination) {
                choices(losses, List.of(1,2,3), 2);
                if (changedFormat) losses.setValue(2);
                choices(rounds, List.of(0), 0); choices(wins, List.of(0), 0);
            } else if(battle){
                choices(losses,List.of(0),0);choices(wins,List.of(0),0);
                var safetyLimits=new java.util.ArrayList<>(List.of(4,8,16,24,32,48,64,96,LuteTournament.MAX_BATTLE_ROUNDS));
                // Preserve a historical preset's exact limit when restored,
                // without cluttering the new-event choices.
                var prior=rounds.getValue();
                if(!changedFormat&&prior!=null&&prior>=1&&prior<=LuteTournament.MAX_BATTLE_ROUNDS&&!safetyLimits.contains(prior)){
                    safetyLimits.add(prior);safetyLimits.sort(Integer::compareTo);
                }
                choices(rounds,safetyLimits,LuteTournament.MAX_BATTLE_ROUNDS);
                if(changedFormat)rounds.setValue(LuteTournament.MAX_BATTLE_ROUNDS);
            } else if (rr) {
                choices(losses, List.of(0), 0); choices(wins, List.of(0), 0);
                choices(rounds, List.of(players.getValue()-1), players.getValue()-1);
            } else {
                choices(rounds, IntStream.rangeClosed(3,maxRounds).boxed().toList(), Math.min(5,maxRounds));
                choices(losses, List.of(0,1,2,3,4,5), 0);
                choices(wins, IntStream.rangeClosed(0,rounds.getValue()).boxed().toList(), 0);
                if (changedFormat) { losses.setValue(0); wins.setValue(0); }
            }
            roundsLabel.setText(battle?NeoText.get("lute.roundSafetyLimit"):NeoText.get("lute.rounds3"));
            losses.setDisable(rr||battle); wins.setDisable(rr || elimination||battle); rounds.setDisable(rr || elimination);
            hint.setText(practice ? NeoText.get("lute.playAnyOpponentWithoutTournamentStandings")
                    : battle?NeoText.get("lute.lastViableCollectionWinsNoMatchLoss"):"");hint.setVisible(practice||battle);hint.setManaged(practice||battle);
        } finally { refreshing = false; }
        if (rewardOptions != null) rewardOptions.adjust(settings(),progression());
    }

    LuteSeries.Mode progression(){return NeoText.get("lute.practice2").equals(format.getValue())?LuteSeries.Mode.STANDALONE:progression.getValue();}
    int qualifyingPlaces(){return progression()==LuteSeries.Mode.IRONMAN?qualifyingPlaces.getValue():0;}
    private void updateProgressionHint(){
        boolean iron=progression()==LuteSeries.Mode.IRONMAN;qualificationRow.setVisible(iron);qualificationRow.setManaged(iron);
        progressionHint.setText(switch(progression()){
            case CAREER -> NeoText.get("lute.battleRoyal").equals(format.getValue())?NeoText.get("lute.freshPoolsEachTournamentRivalsAndCareer"):NeoText.get("lute.chooseToContinueAfterAnyCompletedTournament");
            case IRONMAN -> NeoText.get("lute.battleRoyal").equals(format.getValue())?NeoText.get("lute.finishWithinTheSelectedCutoffToContinue"):NeoText.get("lute.finishWithinTheSelectedCutoffToKeep");
            case STANDALONE -> NeoText.get("lute.oneTournamentWithNoContinuingCareer");
        });
    }
    void apply(LuteTournament.Settings t,int count,LuteSeries.Mode mode,int cutoff) {
        refreshing=true;
        try {
            format.setValue(t==null?NeoText.get("lute.practice2"):switch(t.format()) {
                case ELIMINATION -> NeoText.get("lute.elimination"); case SWISS -> NeoText.get("lute.swiss"); case ROUND_ROBIN -> NeoText.get("lute.roundRobin"); case BATTLE_ROYAL -> NeoText.get("lute.battleRoyal");
            });
            players.setValue(count);progression.setValue(t==null?LuteSeries.Mode.STANDALONE:mode);
        } finally { refreshing=false; }
        refresh(true);
        qualifyingPlaces.setValue(mode==LuteSeries.Mode.IRONMAN?cutoff:Math.min(3,count-1));
        if(t!=null) {
            rounds.setValue(t.rounds()); losses.setValue(t.lossLimit()); wins.setValue(t.winLimit());
            match.setValue(switch(t.matchFormat()) {
                case BO1 -> NeoText.get("lute.bestOfOne"); case BO2 -> NeoText.get("lute.bestOfTwo"); case BO3 -> NeoText.get("lute.bestOfThree");
            });
            if(rewardOptions!=null) rewardOptions.adjust(settings(),progression());
        }
    }

    LuteTournament.Settings settings() {
        if (NeoText.get("lute.practice2").equals(format.getValue())) return null;
        var f = NeoText.get("lute.elimination").equals(format.getValue()) ? LuteTournament.Format.ELIMINATION
                : NeoText.get("lute.roundRobin").equals(format.getValue()) ? LuteTournament.Format.ROUND_ROBIN
                : NeoText.get("lute.battleRoyal").equals(format.getValue()) ? LuteTournament.Format.BATTLE_ROYAL
                : LuteTournament.Format.SWISS;
        var games = NeoText.get("lute.bestOfTwo").equals(match.getValue()) ? LuteMatchSeries.Format.BO2
                : NeoText.get("lute.bestOfThree").equals(match.getValue()) ? LuteMatchSeries.Format.BO3
                : LuteMatchSeries.Format.BO1;
        return new LuteTournament.Settings(f, players.getValue(), losses.getValue(), wins.getValue(),
                rounds.getValue(), games);
    }
}
