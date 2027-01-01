package forge.neo.ui;

import forge.neo.NeoText;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import forge.game.card.CardView;
import forge.item.PaperCard;
import forge.neo.card.CardNode;
import forge.neo.deck.DeckEditor;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.Cursor;
import javafx.scene.input.MouseButton;
import javafx.scene.input.ScrollEvent;
import javafx.scene.input.ZoomEvent;
import forge.neo.NeoSettings;
import forge.neo.platform.NeoOs;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;

/**
 * El mazo entero de un vistazo, como la vista visual de Moxfield.
 *
 * <p>Una columna por tipo de carta, y dentro de cada una las cartas apiladas
 * dejando ver la franja del titulo. Asi caben 100 cartas en una pantalla sin
 * renunciar al arte, que es lo que una lista de texto no consigue.
 *
 * <p>Es la vista para <i>repasar</i> el mazo. La de dos columnas es para
 * <i>montarlo</i>. Moxfield hace la misma separacion y funciona.
 */
public class DeckStackView extends ScrollPane {

    private final DeckEditor editor;
    /** Ancho de carta a zoom 1: el que decide la escala de la interfaz. */
    private final double baseWidth;
    private double cardWidth;
    private double cardHeight;
    /**
     * Cuanto se ha acercado o alejado el jugador (Ctrl + rueda).
     *
     * <p>Hace falta porque el tamanyo de partida sale de la escala de la
     * interfaz, y en un monitor 2K a escala 100% la ventana es tan grande que
     * las cartas quedan diminutas y medio mazo sobra por la derecha
     * (reportado, 24-09-2026). Se recuerda entre sesiones.
     */
    private double zoom;
    private boolean autoReviewScale;
    private javafx.scene.control.ComboBox<String> reviewScale;
    private boolean syncingScale;
    private static final String ZOOM_KEY = "deck.visual.zoom";
    private final String zoomKey;
    private static final double ZOOM_MIN = 0.5;
    private static final double ZOOM_MAX = 2.5;
    private static final double ZOOM_STEP = 1.1;
    private final Label zoomHint = new Label();
    private final CardActions actions;

    /**
     * Que se puede hacer con una carta de esta vista.
     *
     * <p>Son las MISMAS acciones que en la lista de la pantalla de edicion, y a
     * proposito: cambiar de vista no deberia cambiar lo que hacen tus manos.
     */
    public interface CardActions {
        /** Ensenyar la carta a tamanyo de lectura. */
        void zoom(PaperCard card);

        /** Menu de la carta: ver, cambiar edicion, quitar. */
        void menu(PaperCard card, Region anchor, double screenX, double screenY, boolean isCommander);

        /** Una copia mas (el "+" de la carta). Sin implementar, no hay botones. */
        default void add(PaperCard card) {
        }

        /** Una copia menos (el "-" de la carta). */
        default void remove(PaperCard card) {
        }

        /** Si los botones de copias tienen sentido aqui. */
        default boolean canEdit() {
            return false;
        }

        /** El filtro del mazo de la vista de montar ("Filtrar"): lo que no pasa, no sale. */
        default boolean accepts(PaperCard card) {
            return true;
        }
    }

    /**
     * COMO SE AGRUPA (Discord, 24-10-2026: ver el mazo por coste, color o
     * rareza, no solo por tipo). Los mismos criterios y textos que los grupos
     * del catalogo ({@link DeckEditor#groupKey}). Se recuerda.
     */
    private DeckEditor.Group group;
    private static final String GROUP_KEY = "deck.visual.group";
    private final javafx.scene.control.TextField search = new javafx.scene.control.TextField();
    private final List<javafx.scene.control.Button> groupButtons = new ArrayList<>();
    private boolean splitCurve;
    private javafx.scene.control.Button curveButton;
    private static final String SPLIT_CURVE_KEY = "deck.visual.creatureCurve";

    private final HBox columns = new HBox(16);

    /**
     * Metida en el panel del mazo del constructor, al lado del catalogo (la
     * vista "Columnas", Discord 09-11-2026), y no a pantalla completa. Cambia
     * cuatro cosas: sin buscador (el panel ya tiene su filtro del mazo), con
     * cartas mas pequenyas y su propio tamanyo recordado (el sitio es otro), y
     * con un minimo de cartas por columna: el panel tiene poco alto, y en 1080
     * cabia UNA carta por columna — treinta criaturas eran treinta columnas.
     * Mejor una columna que baja con la rueda que un mazo que solo se ve de
     * lado.
     */
    private final boolean compact;

    public DeckStackView(final DeckEditor editor, final double cardWidth,
                         final CardActions actions) {
        this(editor, cardWidth, actions, false);
    }

    public DeckStackView(final DeckEditor editor, final double cardWidth,
                         final CardActions actions, final boolean compact) {
        this.editor = editor;
        this.compact = compact;
        this.zoomKey = compact ? "deck.columns.zoom" : editor.getFormat().visualReviewTools() ? "lute.deck.visual.zoom" : ZOOM_KEY;
        // Mas pequenya que en la mesa: aqui lo que importa es cuantas caben,
        // y el nombre se sigue leyendo.
        //
        // Y nunca mas pequenya que un 14% del alto de la pantalla. El ancho que
        // llega viene de la mesa, que hasta el 24-09-2026 tenia un tope FIJO de
        // 150 px: en un 2K a escala 100% la carta se quedaba igual de pequenya
        // en una ventana un tercio mas alta, y el mazo salia diminuto y lejano
        // (queja de Discord). Desde que el tope crece con el alto
        // (UiScale.cardWidth) los dos numeros coinciden casi al pixel; el
        // minimo se queda de red. Lee el alto de UiScale y no de Screen para
        // que -Dneo.win lo mueva igual que al resto.
        this.baseWidth = compact ? Math.min(cardWidth * 0.5, UiScale.screenHeight() * 0.12)
                : Math.max(cardWidth * 0.85, UiScale.screenHeight() * 0.14);
        this.zoom = clampZoom(NeoSettings.getDouble(zoomKey, 1));
        sizeCards();
        this.actions = actions;

        getStyleClass().add("dialog-scroll");
        setHbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);
        setVbarPolicy(ScrollPane.ScrollBarPolicy.AS_NEEDED);

        final double side = compact ? 4 : 26;
        columns.setPadding(new Insets(4, side, compact ? 8 : 26, side));
        columns.setAlignment(Pos.TOP_LEFT);

        // El aviso de que se puede cambiar el tamanyo: sin el, quien tiene las
        // cartas diminutas no tiene forma de adivinarlo. Con zoom puesto, un
        // click vuelve al tamanyo de siempre (principio 7: una salida que no
        // haya que adivinar).
        zoomHint.getStyleClass().add("home-subtitle");
        zoomHint.setOnMouseClicked(e -> {autoReviewScale=false;setZoom(1, Double.NaN);updateScaleChoice();});
        // Agrupar por y buscar, a la izquierda; el zoom, a la derecha.
        try {
            group = DeckEditor.Group.valueOf(NeoSettings.get(GROUP_KEY, DeckEditor.Group.TYPE.name()));
        } catch (final IllegalArgumentException e) {
            group = DeckEditor.Group.TYPE;
        }
        if (group == DeckEditor.Group.NONE) {
            group = DeckEditor.Group.TYPE;
        }
        splitCurve = !compact && NeoSettings.getBool(SPLIT_CURVE_KEY,false);
        final Label groupCaption = new Label(NeoText.get("deck.visual.groupBy"));
        groupCaption.getStyleClass().add("caption");
        groupCaption.setMinWidth(Region.USE_PREF_SIZE);
        final HBox groupBox = new HBox(4, groupCaption);
        groupBox.setAlignment(Pos.CENTER_LEFT);
        for (final DeckEditor.Group g : new DeckEditor.Group[] {DeckEditor.Group.TYPE,
                DeckEditor.Group.COST, DeckEditor.Group.COLOR, DeckEditor.Group.RARITY}) {
            final javafx.scene.control.Button b = new javafx.scene.control.Button(
                    NeoText.get("deck.group." + g.name().toLowerCase(java.util.Locale.ROOT)));
            b.getStyleClass().add("segment");
            b.setMinWidth(Region.USE_PREF_SIZE);
            b.setUserData(g);
            b.setOnAction(e -> {
                group = g;
                splitCurve = false;
                if(!compact) NeoSettings.setBool(SPLIT_CURVE_KEY,false);
                NeoSettings.set(GROUP_KEY, g.name());
                NeoSettings.save();
                refresh();
            });
            groupButtons.add(b);
            groupBox.getChildren().add(b);
        }
        if (!compact) {
            curveButton = new javafx.scene.control.Button(NeoText.get("lute.creatureCurve"));
            curveButton.setId("deck-creature-curve");
            curveButton.getStyleClass().add("segment");
            curveButton.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("lute.creaturesAndOtherSpellsOnSeparateRows")));
            curveButton.setMinWidth(Region.USE_PREF_SIZE);
            curveButton.setOnAction(e -> {
                splitCurve = true;
                NeoSettings.setBool(SPLIT_CURVE_KEY,true);
                NeoSettings.save();
                refresh();
            });
            groupBox.getChildren().add(curveButton);
        }
        search.setId("deck-review-search");
        search.setPromptText(compact?NeoText.get("deck.filterDeck.search"):NeoText.get("lute.searchNamesTypesOrRulesText"));
        if(!compact)search.setTooltip(new javafx.scene.control.Tooltip(NeoText.get("lute.searchCardNamesTypesAndOracleRules")));
        search.setAccessibleText(NeoText.get("lute.searchDeckNamesTypesAndRulesText"));
        search.setPrefWidth(UiScale.px(compact?200:235));search.setMinWidth(UiScale.px(105));
        search.textProperty().addListener((o, a, b) -> refresh());
        final Region hintGap = new Region();
        HBox.setHgrow(hintGap, javafx.scene.layout.Priority.ALWAYS);
        final HBox hintRow = compact ? new HBox(10, groupBox, hintGap, zoomHint)
                : new HBox(10, groupBox, search, hintGap, zoomHint);
        // En el panel puede no caber entero: el aviso del zoom es lo que cede.
        zoomHint.setMinWidth(0);
        hintRow.setAlignment(Pos.CENTER_LEFT);
        hintRow.setPadding(new Insets(8, side, 0, side));
        hintRow.setMinHeight(UiScale.px(HINT_SPACE));
        hintRow.setPrefHeight(UiScale.px(HINT_SPACE));
        final VBox content = new VBox(hintRow, columns);
        content.setFillWidth(false);
        setContent(content);
        // La fila del aviso mide lo que se ve y se desplaza con el scroll: asi
        // se queda a la vista aunque el mazo sobre por la derecha.
        final Runnable pin = () -> {
            final double w = getViewportBounds().getWidth();
            hintRow.setPrefWidth(w);
            hintRow.setMaxWidth(w);
            final double extra = content.getBoundsInLocal().getWidth() - w;
            hintRow.setTranslateX(extra > 0 ? getHvalue() * extra : 0);
        };
        hvalueProperty().addListener((o, x, y) -> pin.run());
        viewportBoundsProperty().addListener((o, x, y) -> pin.run());
        content.boundsInLocalProperty().addListener((o, x, y) -> pin.run());
        updateHint();

        // Ctrl + rueda acerca y aleja, como la mesa (seccion 12b). Va en un
        // filtro para que el ScrollPane no se lleve antes la rueda.
        //
        // La rueda sola, si no hay nada que desplazar a lo alto (lo normal:
        // las columnas se reparten para caber), mueve a lo ancho. Es donde
        // esta el resto del mazo, y la barra de abajo queda muy lejos.
        addEventFilter(ScrollEvent.SCROLL, e -> {
            if (NeoOs.ctrl(e)) {
                if (e.getDeltaY() != 0) {
                    autoReviewScale=false;setZoom(zoom * (e.getDeltaY() > 0 ? ZOOM_STEP : 1 / ZOOM_STEP), e.getSceneX());updateScaleChoice();
                }
                e.consume();
                return;
            }
            final double extraH = content.getBoundsInLocal().getHeight() - getViewportBounds().getHeight();
            final double extraW = content.getBoundsInLocal().getWidth() - getViewportBounds().getWidth();
            if (extraH <= 1 && extraW > 1 && e.getDeltaX() == 0 && e.getDeltaY() != 0) {
                setHvalue(clamp01(getHvalue() - e.getDeltaY() / extraW));
                e.consume();
            }
        });
        // Pellizcar en el trackpad, en un Mac. En Windows el pellizco ya llega
        // como Ctrl + rueda.
        if (NeoOs.MAC) {
            addEventFilter(ZoomEvent.ZOOM, e -> {
                autoReviewScale=false;setZoom(zoom * e.getZoomFactor(), e.getSceneX());updateScaleChoice();
                e.consume();
            });
        }

        // Cuantas cartas caben a lo alto depende del tamanyo de la ventana, asi
        // que hay que recalcular cuando cambia. Es lo que permite repartir un
        // grupo largo en varias columnas en vez de mandarlo fuera de pantalla.
        viewportBoundsProperty().addListener((o, a, b) -> {
            final int fits = fitsPerColumn(b.getHeight());
            if (fits != perColumn) {
                perColumn = fits;
                refresh();
            }
        });

        refresh();
    }

    /** Cuantas cartas caben apiladas en una columna de este alto. */
    private int fitsPerColumn(final double viewportHeight) {
        return Math.max(compact ? COMPACT_MIN_PER_COLUMN : 1, fitsInHeight(viewportHeight));
    }

    /** En el panel del constructor, nunca menos cartas que estas por columna. */
    private static final int COMPACT_MIN_PER_COLUMN = 8;

    private int fitsInHeight(final double viewportHeight) {
        final double usable = viewportHeight - UiScale.px(HEADING_SPACE + HINT_SPACE) - 40;
        if (usable < cardHeight) {
            return 1;
        }
        return Math.max(1, (int) ((usable - cardHeight) / (cardHeight * CardPile.peek())) + 1);
    }

    /** Alto que se lleva el titulo de la columna. */
    private static final double HEADING_SPACE = 26;

    /** Alto de la fila del aviso de zoom (y de agrupar y buscar). */
    private static final double HINT_SPACE = 34;

    private void sizeCards() {
        cardWidth = baseWidth * zoom;
        cardHeight = cardWidth * CardNode.ASPECT;
    }

    private static double clampZoom(final double z) {
        return Double.isNaN(z) ? 1 : Math.max(ZOOM_MIN, Math.min(ZOOM_MAX, z));
    }

    private static double clamp01(final double v) {
        return Math.max(0, Math.min(1, v));
    }

    /** Separate local card scale; the main application scale is never modified. */
    public javafx.scene.control.ComboBox<String> reviewScaleControl() {
        if(reviewScale!=null)return reviewScale;
        reviewScale=new javafx.scene.control.ComboBox<>();
        reviewScale.setId("lute-visual-scale");
        reviewScale.getItems().addAll(NeoText.get("lute.auto"),"90%","100%","115%","130%");
        updateScaleChoice();
        reviewScale.setOnAction(e->{
            if(syncingScale)return;
            String value=reviewScale.getValue();
            if(value==null)return;
            autoReviewScale=value.equals(NeoText.get("lute.auto"));
            if(autoReviewScale)fitReviewScale();
            else setZoom(Double.parseDouble(value.replace("%",""))/100,Double.NaN);
        });
        viewportBoundsProperty().addListener((o,a,b)->{if(autoReviewScale)fitReviewScale();});
        return reviewScale;
    }
    private void fitReviewScale(){
        double width=getViewportBounds().getWidth();
        if(width<=0)return;
        // Target approximately six columns while preserving readable cards.
        setZoom(Math.max(.65, Math.min(1.3,(width-UiScale.px(110))/(6*baseWidth))),Double.NaN);
    }
    private void updateScaleChoice(){
        if(reviewScale==null)return;
        syncingScale=true;
        try{
            String pct=autoReviewScale?NeoText.get("lute.auto"):Math.round(zoom*100)+"%";
            reviewScale.setValue(pct);
        }finally{syncingScale=false;}
    }

    private void updateHint() {
        final String pct = Math.round(zoom * 100) + "%";
        zoomHint.setText(NeoText.get("deck.zoom.hint", NeoOs.ctrlLabel(), pct)
                + (Math.abs(zoom - 1) > 0.01 ? "  ·  " + NeoText.get("deck.zoom.reset") : ""));
        zoomHint.setCursor(Math.abs(zoom - 1) > 0.01 ? Cursor.HAND : Cursor.DEFAULT);
    }

    /**
     * Cambia el tamanyo de las cartas y rehace las columnas, dejando quieta la
     * columna que hay bajo el raton ({@code sceneX}; NaN = no importa).
     */
    private void setZoom(final double wanted, final double sceneX) {
        final double z = clampZoom(wanted);
        if (Math.abs(z - zoom) < 0.001) {
            return;
        }
        // Donde cae el raton, en fraccion del ancho del contenido, y a cuanto
        // del borde izquierdo de lo que se ve.
        final double contentW = columns.getWidth();
        double fraction = Double.NaN;
        double offset = 0;
        if (!Double.isNaN(sceneX) && contentW > 0) {
            final double x = columns.sceneToLocal(sceneX, 0).getX();
            fraction = x / contentW;
            offset = sceneToLocal(sceneX, 0).getX();
        }

        zoom = z;
        sizeCards();
        NeoSettings.setDouble(zoomKey, zoom);
        NeoSettings.save();
        updateHint();updateScaleChoice();
        perColumn = fitsPerColumn(getViewportBounds().getHeight());
        refresh();

        if (!Double.isNaN(fraction)) {
            layout();
            final double newW = columns.getWidth();
            final double extra = getContent().getBoundsInLocal().getWidth() - getViewportBounds().getWidth();
            if (extra > 0) {
                setHvalue(clamp01((fraction * newW - offset) / extra));
            }
        }
    }

    /** Cuantas caben por columna ahora mismo; 0 = todavia no se sabe. */
    private int perColumn;

    /** Vuelve a montar las columnas con lo que hay ahora en el mazo. */
    public final void refresh() {
        columns.getChildren().clear();
        illegal.clear();
        for (final PaperCard c : editor.illegalCards()) {
            illegal.add(c.getName());
        }

        final String text = search.getText() == null ? "" : search.getText().trim();
        final List<PaperCard> commanders = editor.commanders();
        if (!commanders.isEmpty()) {
            final List<Region> cards = new ArrayList<>();
            for (final PaperCard c : commanders) {
                if(forge.neo.deck.DeckFilter.matchesReview(c,text))cards.add(stackedCard(c, 1, true));
            }
            addGroup(NeoText.get("deck.commander"), cards.size(), cards);
        }

        for (final javafx.scene.control.Button b : groupButtons) {
            b.pseudoClassStateChanged(javafx.css.PseudoClass.getPseudoClass("selected"), !splitCurve && b.getUserData() == group);
        }
        if (curveButton!=null) curveButton.pseudoClassStateChanged(
                javafx.css.PseudoClass.getPseudoClass("selected"),splitCurve);
        if (splitCurve) {
            renderCreatureCurve(text);
            return;
        }
        for (final Map.Entry<String, List<Map.Entry<PaperCard, Integer>>> g
                : editor.deckGroups(group).entrySet()) {
            final List<Region> cards = new ArrayList<>();
            int count = 0;
            for (final Map.Entry<PaperCard, Integer> e : g.getValue()) {
                if (!actions.accepts(e.getKey()) || !forge.neo.deck.DeckFilter.matchesReview(e.getKey(),text)) {
                    continue;
                }
                cards.add(stackedCard(e.getKey(), e.getValue(), false));
                count += e.getValue();
            }
            addGroup(group == DeckEditor.Group.TYPE ? DeckEditor.groupLabel(g.getKey())
                    : DeckEditor.catalogueGroupLabel(g.getKey()), count, cards);
        }

        if (columns.getChildren().isEmpty()) {
            final Label empty = new Label(NeoText.get("deck.empty.short"));
            empty.getStyleClass().add("home-subtitle");
            columns.getChildren().add(empty);
        }
        openProbe();
    }

    /**
     * Two independent mana curves, with aligned cost columns and a separate
     * land pile. The same existing card controls, copy counts, and filters
     * remain active. Creature lands count as lands, artifact creatures as creatures.
     */
    private void renderCreatureCurve(final String text) {
        var creatures=new java.util.TreeMap<Integer,List<Map.Entry<PaperCard,Integer>>>();
        var spells=new java.util.TreeMap<Integer,List<Map.Entry<PaperCard,Integer>>>();
        var lands=new ArrayList<Map.Entry<PaperCard,Integer>>();
        for(var bucket:editor.deckGroups(DeckEditor.Group.COST).values()) for(var e:bucket) {
            PaperCard c=e.getKey();
            if(!actions.accepts(c) || !forge.neo.deck.DeckFilter.matchesReview(c,text)) continue;
            var type=c.getRules().getType();
            if(type.isLand()) lands.add(e);
            else {
                int mana=Math.max(0,Math.min(7,c.getRules().getManaCost().getCMC()));
                (type.isCreature()?creatures:spells).computeIfAbsent(mana,k->new ArrayList<>()).add(e);
            }
        }
        var costs=new java.util.TreeSet<Integer>(); costs.addAll(creatures.keySet());costs.addAll(spells.keySet());
        var grid=new javafx.scene.layout.GridPane();
        grid.setId("deck-split-curve");grid.setHgap(16);grid.setVgap(12);
        grid.setAlignment(Pos.TOP_LEFT);
        int cTotal=creatures.values().stream().flatMap(List::stream).mapToInt(Map.Entry::getValue).sum();
        int sTotal=spells.values().stream().flatMap(List::stream).mapToInt(Map.Entry::getValue).sum();
        Label cTitle=new Label(NeoText.get("lute.creatures")+cTotal+")");
        cTitle.setId("deck-curve-creatures");cTitle.getStyleClass().add("deck-curve-heading");
        Label sTitle=new Label(NeoText.get("lute.otherSpells")+sTotal+")");
        sTitle.setId("deck-curve-spells");sTitle.getStyleClass().add("deck-curve-heading");
        int span=Math.max(1,costs.size());
        grid.add(cTitle,0,0,span,1);grid.add(sTitle,0,2,span,1);
        int col=0;
        for(int cost:costs) {
            String heading=NeoText.get("lute.mv")+(cost==7?"7+":Integer.toString(cost));
            grid.add(curvePile(heading,creatures.getOrDefault(cost,List.of())),col,1);
            grid.add(curvePile(heading,spells.getOrDefault(cost,List.of())),col,3);
            col++;
        }
        if(costs.isEmpty()) {
            grid.add(new Label(NeoText.get("lute.noCreatures")),0,1);
            grid.add(new Label(NeoText.get("lute.noOtherSpells")),0,3);
        }
        if(!lands.isEmpty()) {
            Region landPile=curvePile(NeoText.get("lute.lands2"),lands);
            landPile.setId("deck-curve-lands");
            grid.add(landPile,span,0,1,4);
        }
        columns.getChildren().add(grid);
    }

    private Region curvePile(String heading,List<Map.Entry<PaperCard,Integer>> entries) {
        if(entries.isEmpty()) {
            Region space=new Region();space.setMinWidth(cardWidth);return space;
        }
        var sorted=new ArrayList<>(entries);
        sorted.sort(java.util.Comparator.comparingInt((Map.Entry<PaperCard,Integer> e)->e.getKey().getRules().getManaCost().getCMC())
                .thenComparing(e->e.getKey().getName(),String.CASE_INSENSITIVE_ORDER));
        var pile=new CardPile(cardWidth,cardHeight);
        int count=0;
        for(var e:sorted) {
            pile.getChildren().add(stackedCard(e.getKey(),e.getValue(),false));
            count+=e.getValue();
        }
        var box=column(heading,count,pile);
        javafx.scene.layout.GridPane.setValignment(box,javafx.geometry.VPos.TOP);
        return box;
    }

    /**
     * {@code -Dneo.deck.hover=N}: abre la primera pila que tenga carta debajo de
     * la N, como si le pasara el raton. Es para verla en una captura, que no
     * tiene raton.
     */
    private void openProbe() {
        final Integer at = Integer.getInteger("neo.deck.hover");
        if (at == null) {
            return;
        }
        for (final javafx.scene.Node col : columns.getChildren()) {
            if (col instanceof VBox) {
                for (final javafx.scene.Node n : ((VBox) col).getChildren()) {
                    if (n instanceof CardPile && ((CardPile) n).getChildren().size() > at + 1) {
                        final javafx.scene.Node box = ((CardPile) n).getChildren().get(at);
                        ((CardPile) n).openAt(box);
                        // Y con la carta ampliada y sus - / + a la vista, como
                        // con el raton encima (Discord, 01-11-2026: la carta
                        // tapaba los botones).
                        if (box instanceof StackPane) {
                            for (final javafx.scene.Node c : ((StackPane) box).getChildren()) {
                                if (c instanceof CardNode) {
                                    ((CardNode) c).hoverForTest();
                                } else if (c instanceof HBox) {
                                    c.setVisible(true);
                                }
                            }
                        }
                        return;
                    }
                }
            }
        }
    }

    /**
     * Mete un grupo, partiendolo en varias columnas si no cabe a lo alto.
     *
     * <p>Es lo que hace Moxfield: antes que mandar treinta criaturas fuera de la
     * pantalla, se sigue en la columna de al lado. A lo ancho sobra sitio casi
     * siempre, y el objetivo de esta vista es ver el mazo entero de una vez.
     *
     * <p>La continuacion lleva el mismo titulo con "(sigue)" para que no parezca
     * un grupo distinto.
     */
    private void addGroup(final String name, final int count, final List<Region> cards) {
        if (cards.isEmpty()) {
            return;
        }
        final int max = perColumn > 0 ? perColumn : cards.size();
        for (int from = 0; from < cards.size(); from += max) {
            final int to = Math.min(cards.size(), from + max);
            final CardPile pile = new CardPile(cardWidth, cardHeight);
            pile.getChildren().addAll(cards.subList(from, to));
            columns.getChildren().add(from == 0
                    ? column(name, count, pile)
                    : columnContinued(name, pile));
        }
    }

    /** La segunda columna y siguientes de un grupo que no cabia. */
    private Region columnContinued(final String name, final CardPile pile) {
        final Label heading = new Label(name + "  " + NeoText.get("deck.more"));
        heading.getStyleClass().addAll("deck-group", "deck-group-cont");
        heading.setMinHeight(Region.USE_PREF_SIZE);
        return columnBox(heading, pile);
    }

    /** Una columna: titulo con el recuento y debajo la pila. */
    private Region column(final String name, final int count, final CardPile pile) {
        final Label heading = new Label(name + "  (" + count + ")");
        heading.getStyleClass().add("deck-group");
        heading.setMinHeight(Region.USE_PREF_SIZE);

        return columnBox(heading, pile);
    }

    private Region columnBox(final Label heading, final CardPile pile) {
        final VBox box = new VBox(4, heading, pile);
        box.setAlignment(Pos.TOP_LEFT);
        // Sin esto el HBox estira las columnas al alto de la mas larga y las
        // pilas cortas quedan flotando.
        box.setFillWidth(false);
        // La columna mide lo que la carta o lo que el titulo, lo que sea mas
        // ancho: con el zoom alejado la carta es mas estrecha que "Comandante
        // (1)", y recortarlo a "Comanda..." no dice nada.
        heading.setMinWidth(Region.USE_PREF_SIZE);
        box.setMinWidth(Region.USE_PREF_SIZE);
        box.setMaxWidth(Region.USE_PREF_SIZE);
        box.setMaxHeight(Region.USE_PREF_SIZE);
        return box;
    }

    /** Las que no valen ahora mismo: en rojo, como en la lista. */
    private final java.util.Set<String> illegal = new java.util.HashSet<>();

    /**
     * Una carta de la pila.
     *
     * <p>Click derecho la amplia y click izquierdo quita una copia, los mismos
     * gestos que en la pantalla de edicion: cambiar de vista no deberia cambiar
     * lo que hacen tus manos.
     */
    private Region stackedCard(final PaperCard card, final int amount, final boolean isCommander) {
        final CardNode node = new CardNode(cardWidth);
        node.setRotationEnabled(false);
        node.setBadgesVisible(false);
        node.setCard(CardView.getCardForUi(card));
        if (isCommander) {
            node.setCommanderStyle(true);
        }

        final StackPane box = new StackPane(node);
        if(!compact){box.getStyleClass().add("deck-review-card");box.setUserData(card);}

        // Varias copias se ensenyan como una carta con su "×N": apilar cuatro
        // Islas identicas ocupa sitio y no dice nada que el numero no diga.
        if (amount > 1) {
            final Label count = new Label("×" + amount);
            count.getStyleClass().add("catalogue-count");
            box.getChildren().add(count);
            StackPane.setAlignment(count, Pos.TOP_RIGHT);
            StackPane.setMargin(count, new Insets(3));
            // Delante de la carta ampliada, como los botones de abajo.
            count.setViewOrder(-2);
        }
        if (isCommander ? editor.isBanned(card) : illegal.contains(card.getName())) {
            GameChangerIcon.invalidVeil(box, cardWidth);
        }
        GameChangerIcon.onCard(box, editor, card, cardWidth);

        box.setOnMouseClicked(e -> {
            if (e.getButton() == MouseButton.SECONDARY) {
                actions.menu(card, box, e.getScreenX(), e.getScreenY(), isCommander);
            } else if (e.getButton() == MouseButton.PRIMARY) {
                actions.zoom(card);
            }
        });

        // Quitar o anyadir una copia sin salir de esta vista, como en la lista:
        // los botones salen al pasar el raton (el comandante va por su menu).
        if (!isCommander && actions.canEdit()) {
            final HBox steps = new HBox(3, stepButton("-", () -> actions.remove(card)),
                    stepButton("+", () -> actions.add(card)));
            steps.setAlignment(Pos.CENTER);
            steps.setMaxSize(Region.USE_PREF_SIZE, Region.USE_PREF_SIZE);
            steps.setVisible(false);
            box.getChildren().add(steps);
            StackPane.setAlignment(steps, Pos.BOTTOM_CENTER);
            StackPane.setMargin(steps, new Insets(0, 0, 6, 0));
            // Por encima de la carta: al pasar el raton, CardNode se amplia y se
            // pone delante (viewOrder -1) y tapaba sus propios botones (Discord,
            // 01-11-2026, con captura). -2 gana a eso.
            steps.setViewOrder(-2);
            box.hoverProperty().addListener((o, a, b) -> steps.setVisible(b));
        }

        // Al pasar por encima, la pila se abre por debajo de esta carta para
        // leerla entera sin taparle el paso a la de abajo: ver CardPile.
        //
        // NO se pinta por delante (setViewOrder/toFront): JavaFX reparte el
        // raton en el mismo orden en que pinta, y la carta entera tapaba las
        // franjas de las de debajo, que dejaban de poder senyalarse.
        box.setOnMouseEntered(e -> {
            if (box.getParent() instanceof CardPile) {
                ((CardPile) box.getParent()).openAt(box);
            }
        });
        return box;
    }

    private static javafx.scene.control.Button stepButton(final String text, final Runnable action) {
        final javafx.scene.control.Button b = new javafx.scene.control.Button(text);
        b.getStyleClass().add("stepper");
        b.setOnAction(e -> action.run());
        // Sin esto el clic llega tambien a la carta y ademas la amplia.
        b.addEventHandler(javafx.scene.input.MouseEvent.MOUSE_CLICKED, javafx.event.Event::consume);
        return b;
    }

}
