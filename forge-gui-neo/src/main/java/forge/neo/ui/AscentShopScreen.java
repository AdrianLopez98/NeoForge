package forge.neo.ui;

import java.util.List;

import forge.game.card.CardView;
import forge.item.PaperCard;
import forge.neo.NeoText;
import forge.neo.ascent.AscentDecks;
import forge.neo.ascent.AscentRelic;
import forge.neo.ascent.AscentRelics;
import forge.neo.ascent.AscentRun;
import forge.neo.ascent.AscentShop;
import forge.neo.card.CardNode;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;

/**
 * La tienda: en que se gastan los creditos.
 *
 * <h2>Se elige primero y se compra despues, siempre</h2>
 *
 * <p>Es la misma regla que la tienda de la aventura, y por el mismo motivo:
 * <b>comprar no se deshace</b>. Aqui no hay ni un click que gaste creditos por
 * si mismo — clicar un articulo lo <b>selecciona</b> y enciende el boton de
 * comprar, que es el unico que cobra. En un modo donde el dinero es escaso y no
 * vuelve, un gasto por accidente es de los peores fallos posibles (principio 6).
 *
 * <p>Y el click derecho amplia la carta, como en todo el juego: en una tienda
 * hay que poder LEER lo que se compra antes de pagarlo.
 *
 * <h2>Lo que no se puede pagar se ve que no se puede pagar</h2>
 *
 * <p>Un articulo que no llega se queda apagado y con el precio en rojo, en vez
 * de dejarte clicarlo y contestarte que no. El estado se ve, no se lee
 * (principio 3 de la §6 de las notas de diseño).
 */
public class AscentShopScreen extends StackPane {

    /** Que se puede hacer aqui. */
    public interface Actions {
        /** Terminado: al mapa. */
        void done();
    }

    private final AscentRun run;
    private final List<AscentShop.Item> stock;
    private final Actions actions;
    private final double cardWidth;
    /** Refresca el contador de reliquias de los botones de consulta. */
    private Runnable quickLook;

    private final VBox body = new VBox(14);
    /** La fila del mostrador que hay puesta, y el ancho con el que se hizo. */
    private Region shelf;
    private double shelfCell;
    private AscentShop.Item selected;
    /** La reliquia tuya elegida para vender, en la vista de vender. */
    private AscentRelic sellPick;

    public AscentShopScreen(final AscentRun run, final List<AscentShop.Item> stock,
                            final double cardWidth, final Actions actions) {
        this.run = run;
        this.stock = stock;
        this.actions = actions;
        this.cardWidth = cardWidth;
        getStyleClass().add("ascent-map-root");

        final Parchment paper = new Parchment(run.getSeed() + 55L, Color.web("#E9DCB6"));
        StackPane.setMargin(paper, new Insets(10));

        // Centrado en el papel: el mostrador son cinco fichas y una fila de
        // botones, o sea que pegado arriba deja media pantalla de pergamino
        // vacio debajo. La vista de "que carta se va" si crece, y ahi el
        // ScrollPane se queda con lo que sobra.
        body.setAlignment(Pos.CENTER);
        // El borde del papel esta ROTO: ver Parchment.SAFE_EDGE.
        body.setPadding(new Insets(Parchment.SAFE_EDGE, 28, Parchment.SAFE_EDGE, 28));
        rebuild();
        // Al saber el ancho de la ventana (o al cambiarlo), si las fichas ya no
        // caben o vuelven a caber. Solo con el mostrador delante: no se toca
        // una eleccion a medias.
        shelfCell = cellWidth();
        widthProperty().addListener((o, was, now) -> {
            if (shelf != null && shelf.getParent() == body && Math.abs(cellWidth() - shelfCell) > 0.5) {
                shelfCell = cellWidth();
                // Fuera del layout: cambiar hijos en mitad de uno no vale.
                javafx.application.Platform.runLater(() -> {
                    if (shelf.getParent() == body) {
                        rebuild();
                    }
                });
            }
        });
        // -Dneo.ascent.shopSell=true abre la vista de vender, y con
        // -Dneo.ascent.shopSellPick=N deja elegida la N-esima: para capturarla.
        if (Boolean.getBoolean("neo.ascent.shopSell") && !run.relics().isEmpty()) {
            final int pick = Integer.getInteger("neo.ascent.shopSellPick", -1);
            if (pick >= 0 && pick < run.relics().size()) {
                sellPick = run.relics().get(pick);
            }
            showSell();
        }

        getChildren().addAll(paper, body);
        // "Tu mazo" y "Reliquias" a mano, como en el mapa: ver AscentQuickLook.
        quickLook = AscentQuickLook.install(this, run, cardWidth);
        CardZoom.install(this);
    }

    // ------------------------------------------------------------------

    private void rebuild() {
        if (quickLook != null) {
            quickLook.run();
        }
        body.getChildren().clear();

        final Label title = new Label(NeoText.get("ascent.shop.title"));
        title.getStyleClass().add("ascent-act");

        final Label credits = new Label(NeoText.get("ascent.credits") + "  " + run.getCredits());
        credits.getStyleClass().addAll("ascent-pill-base", "ascent-pill");

        final Label hint = new Label(NeoText.get("ascent.shop.hint"));
        hint.getStyleClass().add("ascent-hint");

        shelf = shelf();
        body.getChildren().addAll(title, credits, hint, shelf);

        final Button buy = new Button(buyLabel());
        buy.getStyleClass().addAll("ascent-button", "btn-primary");
        buy.setDisable(selected == null || !affordable(selected));
        buy.setOnAction(e -> confirmBuy());

        final Button leave = new Button(NeoText.get("ascent.shop.leave"));
        leave.getStyleClass().add("ascent-button");
        leave.setOnAction(e -> actions.done());

        final HBox buttons = new HBox(14, leave, buy);
        buttons.setAlignment(Pos.CENTER);
        // Vender reliquias (Ana, 27-10-2026), a la izquierda: es lo
        // secundario, y lo que no se deshace no va donde va la inercia de
        // salir (principio 12). Solo si tienes alguna que vender.
        if (!run.relics().isEmpty()) {
            final Button sell = new Button(NeoText.get("ascent.shop.sellRelics", run.relics().size()));
            sell.setId("ascent-shop-sell");
            sell.getStyleClass().add("ascent-button");
            sell.setOnAction(e -> {
                selected = null;
                sellPick = null;
                showSell();
            });
            buttons.getChildren().add(0, sell);
        }
        body.getChildren().add(buttons);
    }

    /**
     * <b>Vender una reliquia</b> (Ana, 27-10-2026). Como comprar: se elige
     * primero y se vende despues con el boton, que es lo unico que cobra — una
     * reliquia vendida no vuelve (ni a ti ni a los premios de la run). Cada una
     * dice lo que te dan, que depende de su rareza ({@link AscentShop#sellPrice}).
     */
    private void showSell() {
        if (quickLook != null) {
            quickLook.run();
        }
        body.getChildren().clear();
        final Label title = new Label(NeoText.get("ascent.shop.sellTitle"));
        title.getStyleClass().add("ascent-act");
        final Label credits = new Label(NeoText.get("ascent.credits") + "  " + run.getCredits());
        credits.getStyleClass().addAll("ascent-pill-base", "ascent-pill");
        final Label hint = new Label(NeoText.get("ascent.shop.sellHint"));
        hint.getStyleClass().add("ascent-hint");
        hint.setWrapText(true);

        final javafx.scene.layout.FlowPane grid = new javafx.scene.layout.FlowPane(16, 16);
        grid.setAlignment(Pos.CENTER);
        for (final AscentRelic relic : run.relics()) {
            grid.getChildren().add(sellCell(relic));
        }
        final javafx.scene.control.ScrollPane scroll = new javafx.scene.control.ScrollPane(grid);
        scroll.getStyleClass().add("dialog-scroll");
        scroll.setFitToWidth(true);
        scroll.setHbarPolicy(javafx.scene.control.ScrollPane.ScrollBarPolicy.NEVER);
        VBox.setVgrow(scroll, Priority.ALWAYS);

        final Button back = new Button(NeoText.get("common.back"));
        back.getStyleClass().add("ascent-button");
        back.setOnAction(e -> {
            sellPick = null;
            rebuild();
        });
        final Button sell = new Button(sellPick == null ? NeoText.get("ascent.shop.sellPick")
                : NeoText.get("ascent.shop.sellFor", AscentShop.sellPrice(run, sellPick)));
        sell.setId("ascent-shop-sell-confirm");
        sell.getStyleClass().addAll("ascent-button", "btn-primary");
        sell.setDisable(sellPick == null);
        sell.setOnAction(e -> {
            AscentShop.sellRelic(run, sellPick);
            sellPick = null;
            if (run.relics().isEmpty()) {
                rebuild();
            } else {
                showSell();
            }
        });
        final HBox buttons = new HBox(14, back, sell);
        buttons.setAlignment(Pos.CENTER);
        body.getChildren().addAll(title, credits, hint, scroll, buttons);
    }

    /** Una reliquia tuya: su carta, su texto y lo que te dan por ella. */
    private Region sellCell(final AscentRelic relic) {
        final VBox cell = new VBox(6);
        cell.setAlignment(Pos.TOP_CENTER);
        cell.getStyleClass().add("ascent-shop-item");
        final PaperCard card = AscentRelics.cardOf(relic);
        if (card != null) {
            final CardNode node = new CardNode(cardWidth);
            node.setRotationEnabled(false);
            node.setCard(CardView.getCardForUi(card));
            cell.getChildren().add(node);
        }
        final Label name = new Label(relic.getCardName());
        name.getStyleClass().add("ascent-info-title");
        RelicColors.decorate(name, relic);
        name.setWrapText(true);
        name.setMaxWidth(cardWidth);
        cell.getChildren().add(name);
        // Su texto, como en el mostrador: no tiene arte, y vender a ciegas es
        // tan malo como comprar a ciegas.
        if (card != null && card.getRules() != null) {
            final String text = card.getRules().getOracleText();
            if (text != null && !text.isBlank()) {
                final Label what = new Label(text);
                what.getStyleClass().add("ascent-info-text");
                what.setWrapText(true);
                what.setMaxWidth(cardWidth);
                cell.getChildren().add(what);
            }
        }
        final Label price = new Label(NeoText.get("ascent.shop.sellPrice", AscentShop.sellPrice(run, relic)));
        price.getStyleClass().addAll("ascent-pill-base", "ascent-pill");
        cell.getChildren().add(price);
        final boolean picked = sellPick != null && relic.getId().equals(sellPick.getId());
        if (picked) {
            cell.getStyleClass().add("ascent-shop-item-picked");
        }
        cell.setCursor(javafx.scene.Cursor.HAND);
        cell.setOnMouseClicked(e -> {
            // Elegir no vende: lo unico que cobra es el boton de abajo.
            if (e.getButton() != MouseButton.PRIMARY) {
                return;
            }
            sellPick = picked ? null : relic;
            showSell();
        });
        return cell;
    }

    /** Que pone el boton de comprar segun lo elegido. */
    private String buyLabel() {
        if (selected == null) {
            return NeoText.get("ascent.shop.pickFirst");
        }
        if (selected.getKind() == AscentShop.Kind.REMOVE) {
            // Comprar esto no acaba aqui: hay que elegir QUE carta se va, y esa
            // es la decision de verdad. El boton lo dice para que nadie crea
            // que ya ha pagado por algo sin elegir.
            return NeoText.get("ascent.shop.buyRemove", selected.getPrice());
        }
        if (selected.getKind() == AscentShop.Kind.DUPLICATE) {
            return NeoText.get("ascent.shop.buyDuplicate", selected.getPrice());
        }
        return NeoText.get("ascent.shop.buy", selected.getPrice());
    }

    /** El mostrador. */
    private Region shelf() {
        final HBox row = new HBox(16);
        row.setAlignment(Pos.CENTER);
        // Los dos servicios (quitar y duplicar), uno encima del otro en la
        // ultima columna: con el escudo serian siete fichas, y siete no caben
        // a 1080p sin encoger las cartas.
        final boolean both = stock.stream().anyMatch(i -> i.getKind() == AscentShop.Kind.DUPLICATE);
        final VBox services = new VBox(16);
        for (final AscentShop.Item item : stock) {
            if (both && (item.getKind() == AscentShop.Kind.REMOVE || item.getKind() == AscentShop.Kind.DUPLICATE)) {
                final Region cell = cell(item);
                VBox.setVgrow(cell, Priority.ALWAYS);
                services.getChildren().add(cell);
                continue;
            }
            row.getChildren().add(cell(item));
        }
        if (both) {
            row.getChildren().add(services);
        }
        return row;
    }

    /**
     * El ancho de la carta de cada ficha: el de siempre, o lo que quepa. Con el
     * escudo en venta son seis columnas, y a 1440p no cabian: la ultima salia
     * cortada por el borde de la pantalla.
     */
    private double cellWidth() {
        final double wanted = cardWidth * 1.1;
        final int columns = stock.size()
                - (stock.stream().anyMatch(i -> i.getKind() == AscentShop.Kind.DUPLICATE) ? 1 : 0);
        if (getWidth() <= 0 || columns <= 0) {
            return wanted;
        }
        // Los margenes del papel (28 + 10 por lado), el hueco entre fichas y
        // el relleno de cada una (12 por lado, mas su borde).
        final double free = getWidth() - 2 * 38 - 16 * (columns - 1) - columns * 27.0;
        return Math.max(90, Math.min(wanted, Math.floor(free / columns)));
    }

    /** Un articulo: lo que es, lo que cuesta y si te llega. */
    private Region cell(final AscentShop.Item item) {
        final VBox cell = new VBox(6);
        cell.setAlignment(Pos.TOP_CENTER);
        cell.getStyleClass().add("ascent-shop-item");

        final PaperCard card = item.getKind() == AscentShop.Kind.CARD ? item.getCard()
                : item.getKind() == AscentShop.Kind.RELIC ? AscentRelics.cardOf(item.getRelic())
                : null;
        if (card != null) {
            final CardNode node = new CardNode(cellWidth());
            node.setRotationEnabled(false);
            node.setCard(CardView.getCardForUi(card));
            cell.getChildren().add(node);
        } else {
            // Los servicios (quitar y duplicar carta) no tienen carta que
            // ensenyar, asi que ocupan el mismo hueco con su rotulo: si midiera distinto, la fila
            // se descuadraria y parecería que falta algo.
            final Label icon = new Label(item.getKind() == AscentShop.Kind.DUPLICATE ? "×2" : "✕");
            icon.getStyleClass().add("ascent-shop-icon");
            // Media altura si van los dos en una columna (ver shelf).
            final boolean shared = stock.stream().anyMatch(i -> i.getKind() == AscentShop.Kind.DUPLICATE);
            icon.setMinSize(cellWidth(), cellWidth() * (shared ? 0.4 : 1.4));
            icon.setAlignment(Pos.CENTER);
            cell.getChildren().add(icon);
        }

        final Label name = new Label(label(item));
        name.getStyleClass().add("ascent-info-title");
        if (item.getKind() == AscentShop.Kind.RELIC) {
            RelicColors.decorate(name, item.getRelic());
        }
        name.setWrapText(true);
        name.setMaxWidth(cellWidth());
        cell.getChildren().add(name);

        // Una reliquia nuestra no tiene arte: sin su texto se compraria a
        // ciegas, igual que en la pantalla de premio.
        if (item.getKind() == AscentShop.Kind.RELIC && card != null
                && card.getRules() != null) {
            final String text = card.getRules().getOracleText();
            if (text != null && !text.isBlank()) {
                final Label what = new Label(text);
                what.getStyleClass().add("ascent-info-text");
                what.setWrapText(true);
                what.setMaxWidth(cellWidth());
                cell.getChildren().add(what);
            }
        }

        // Duplicar dice que su precio sube: es lo unico de aqui que cambia con el uso.
        if (item.getKind() == AscentShop.Kind.DUPLICATE) {
            final Label what = new Label(NeoText.get("ascent.shop.duplicate.desc"));
            what.getStyleClass().add("ascent-info-text");
            what.setWrapText(true);
            what.setMaxWidth(cellWidth());
            cell.getChildren().add(what);
        }

        final Label price = new Label(NeoText.get("ascent.shop.price", item.getPrice()));
        price.getStyleClass().addAll("ascent-pill-base",
                affordable(item) ? "ascent-pill" : "ascent-pill-danger");
        cell.getChildren().add(price);

        if (item.isSold()) {
            final Label sold = new Label(NeoText.get("ascent.shop.sold"));
            sold.getStyleClass().add("ascent-hint");
            cell.getChildren().add(sold);
            cell.setOpacity(0.45);
            cell.setDisable(true);
            return cell;
        }
        if (!affordable(item)) {
            cell.setOpacity(0.55);
        }
        if (item == selected) {
            cell.getStyleClass().add("ascent-shop-item-picked");
        }

        cell.setCursor(javafx.scene.Cursor.HAND);
        cell.setOnMouseClicked(e -> {
            // Solo el izquierdo elige, y elegir NO compra: lo unico que cobra
            // es el boton de abajo.
            if (e.getButton() != MouseButton.PRIMARY) {
                return;
            }
            selected = item == selected ? null : item;
            rebuild();
        });
        return cell;
    }

    private String label(final AscentShop.Item item) {
        switch (item.getKind()) {
            case CARD:
                return item.getCard() == null ? "?" : item.getCard().getName();
            case RELIC:
                return item.getRelic() == null ? "?" : item.getRelic().getCardName();
            case DUPLICATE:
                return NeoText.get("ascent.shop.duplicate");
            default:
                // En Commander el servicio quita DOS por el mismo precio, y eso
                // tiene que decirlo la etiqueta: un mostrador que cobra por algo
                // sin decir cuanto da es el principio 1.
                return item.getRemovals() > 1
                        ? NeoText.get("ascent.shop.removeN", item.getRemovals())
                        : NeoText.get("ascent.shop.remove");
        }
    }

    /** Si el jugador puede pagarlo (y, si es un borrado, si queda mazo). */
    private boolean affordable(final AscentShop.Item item) {
        if (item.getPrice() > run.getCredits()) {
            return false;
        }
        return item.getKind() != AscentShop.Kind.REMOVE || AscentShop.canRemove(run);
    }

    // ------------------------------------------------------------------

    private void confirmBuy() {
        if (selected == null) {
            return;
        }
        if (selected.getKind() == AscentShop.Kind.REMOVE) {
            showDeck(selected);
            return;
        }
        if (selected.getKind() == AscentShop.Kind.DUPLICATE) {
            showDuplicate(selected);
            return;
        }
        AscentShop.buy(run, selected);
        selected = null;
        rebuild();
    }

    /**
     * Elegir de que carta quieres otra igual. Solo salen las que admiten una
     * copia mas ({@link AscentShop#duplicable}); cobra al elegirla, y hasta
     * entonces se puede volver.
     */
    private void showDuplicate(final AscentShop.Item item) {
        body.getChildren().clear();
        final Label title = new Label(NeoText.get("ascent.shop.duplicateTitle"));
        title.getStyleClass().add("ascent-act");
        final AscentDeckView grid = new AscentDeckView(AscentShop.duplicable(run), cardWidth * 0.85, card -> {
            AscentShop.duplicateCard(run, item, card);
            selected = null;
            rebuild();
        });
        VBox.setVgrow(grid, Priority.ALWAYS);
        final Button back = new Button(NeoText.get("common.back"));
        back.getStyleClass().add("ascent-button");
        back.setOnAction(e -> {
            selected = null;
            rebuild();
        });
        final HBox buttons = new HBox(back);
        buttons.setAlignment(Pos.CENTER);
        body.getChildren().addAll(title, grid, buttons);
    }

    /** Elegir que carta se va. Sale del mazo entero, como en el descanso. */
    private void showDeck(final AscentShop.Item item) {
        body.getChildren().clear();

        final int left = item.getRemovals();
        final Label title = new Label(left > 1
                ? NeoText.get("ascent.rest.removeTitleN", left)
                : NeoText.get("ascent.rest.removeTitle"));
        title.getStyleClass().add("ascent-act");

        final AscentDeckView grid = new AscentDeckView(
                AscentDecks.sortedByCost(AscentDecks.load(run)), cardWidth * 0.85,
                card -> {
                    // Cobra y quita en el mismo paso: es AscentShop quien
                    // decide si se puede (creditos y suelo del mazo), cuantas
                    // van en la tanda y si ya se ha pagado — no la pantalla.
                    AscentShop.removeCard(run, item, card);
                    // En Commander son dos: se vuelve al mazo, ya sin la
                    // primera. Si el suelo del mazo corto la tanda, isSold()
                    // lo dice y se sale.
                    if (item.getRemovals() > 0 && !item.isSold()) {
                        showDeck(item);
                        return;
                    }
                    selected = null;
                    rebuild();
                });
        VBox.setVgrow(grid, Priority.ALWAYS);

        // Salida sin coste: entrar a mirar el mazo no puede atraparte en la
        // pantalla que cobra (principio 7).
        //
        // ⚠️ Sin coste solo ANTES de pagar. Con la primera ya quitada, ese
        // boton se lleva la segunda quitada que ya has pagado — asi que ahi
        // deja de ofrecerse: la unica salida es elegirla.
        final Button back = new Button(NeoText.get("common.back"));
        back.getStyleClass().add("ascent-button");
        back.setOnAction(e -> {
            selected = null;
            rebuild();
        });
        final HBox buttons = new HBox(back);
        buttons.setAlignment(Pos.CENTER);

        body.getChildren().add(title);
        body.getChildren().add(grid);
        if (!item.isPaid()) {
            body.getChildren().add(buttons);
        }
    }
}
