package forge.neo.ui;

import forge.neo.NeoText;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;

/**
 * Pasar paginas.
 *
 * <p>Las rejillas de esta interfaz cortan en unas decenas de elementos porque
 * cada uno es una carta con su imagen y pintar cientos de golpe deja la pantalla
 * pegada. Pero cortar sin mas es mentir: la lista decia "40 de 173" y no habia
 * ninguna forma de ver los otros 133.
 *
 * <p>Se esconde solo cuando todo cabe en una pagina, para no ensuciar el caso
 * normal.
 *
 * <p>Regla que sale de aqui, y que vale para el resto del proyecto: <b>si algo
 * se recorta, tiene que haber forma de llegar a lo recortado.</b>
 */
public class Pager extends HBox {

    private final Button prev = new Button("‹");
    private final Button next = new Button("›");
    private final Label label = new Label();
    private final Runnable onChange;

    private int page;
    private int pageSize;
    private int total;

    public Pager(final int pageSize, final Runnable onChange) {
        this.pageSize = pageSize;
        this.onChange = onChange;

        setSpacing(6);
        setAlignment(Pos.CENTER_LEFT);
        getStyleClass().add("pager");

        label.getStyleClass().add("dialog-counter");

        prev.getStyleClass().add("segment");
        prev.setMinWidth(Region.USE_PREF_SIZE);
        prev.setOnAction(e -> go(page - 1));

        next.getStyleClass().add("segment");
        next.setMinWidth(Region.USE_PREF_SIZE);
        next.setOnAction(e -> go(page + 1));

        getChildren().addAll(prev, label, next);
    }

    /**
     * Dice cuantos elementos hay en total y coloca la pagina.
     *
     * <p>Se llama cada vez que cambia el filtro o la busqueda. La pagina se
     * recorta al ultimo valor valido: si estabas en la 5 y ahora solo hay dos,
     * quedarte en la 5 dejaria la rejilla vacia sin explicacion.
     */
    public void setTotal(final int total) {
        this.total = total;
        final int last = Math.max(0, pageCount() - 1);
        if (page > last) {
            page = last;
        }
        refresh();
    }

    /** Vuelve a la primera pagina (al cambiar de pestanya o de busqueda). */
    public void reset() {
        page = 0;
    }

    /** Va a la pagina en la que cae el elemento {@code index}. */
    public void goToItem(final int index) {
        go(Math.max(0, index) / pageSize);
    }

    private void go(final int target) {
        final int last = Math.max(0, pageCount() - 1);
        final int clamped = Math.max(0, Math.min(last, target));
        if (clamped == page) {
            return;
        }
        page = clamped;
        refresh();
        onChange.run();
    }

    private void refresh() {
        final int pages = pageCount();
        final boolean needed = pages > 1;
        setVisible(needed);
        // Con fitTo el sitio se guarda SIEMPRE: si al esconderse devolviera su
        // alto, el visor cambiaria de tamanyo por repaginar, y repaginar por
        // cambiar de tamanyo es un bucle.
        setManaged(needed || fitted);
        if (!needed) {
            return;
        }
        label.setText(NeoText.get("pager.page", page + 1, pages));
        prev.setDisable(page == 0);
        next.setDisable(page >= pages - 1);
    }

    private int pageCount() {
        return total <= 0 ? 1 : (total + pageSize - 1) / pageSize;
    }

    /** El primer indice de la pagina actual. */
    public int from() {
        return page * pageSize;
    }

    /** El indice siguiente al ultimo de la pagina actual. */
    public int to() {
        return Math.min(total, from() + pageSize);
    }

    public int getPageSize() {
        return pageSize;
    }

    public void setPageSize(final int size) {
        this.pageSize = Math.max(1, size);
        refresh();
    }

    /** El alto de casilla mas grande visto hasta ahora (ver {@link #fitTo}). Solo crece. */
    private double fitTileH;
    /** Lo mismo con el ancho: una estimacion corta cuenta una columna de mas. Solo crece. */
    private double fitTileW;
    /** Lo que se reserva para la barra vertical (ver {@link #setScrollbarReserve}). */
    private double scrollbarReserve = 16;

    /**
     * Cuanto ancho se guarda para la barra de desplazamiento vertical.
     *
     * <p>16 de fabrica. Una rejilla cuyo visor NO tiene barra (la pagina ya es
     * lo que cabe) pone 0: si no, cuenta una columna menos de las que mete el
     * {@code FlowPane} y las filas salen desiguales — diez arriba, ocho abajo.
     */
    public void setScrollbarReserve(final double px) {
        this.scrollbarReserve = Math.max(0, px);
    }
    /** Filas como mucho, mientras el visor no cambie (ver {@link #fitTo}). Solo baja. */
    private int fitRowCap = Integer.MAX_VALUE;
    private double fitViewW;
    private double fitViewH;
    /** Si la pagina la decide {@link #fitTo}. */
    private boolean fitted;

    /**
     * Lo que puede bailar el alto del visor sin que la ventana haya cambiado.
     *
     * <p>Con Windows al 125% cada alto se redondea a pixeles de verdad, y segun
     * lo que se este colocando el visor media 668,8 o 670,4. Con 1 px de
     * holgura eso contaba como "han cambiado la ventana", soltaba el tope de
     * filas, y la rejilla se repaginaba en cada fotograma: "Bloque" vacio y el
     * numero de paginas bailando (Discord, 18-12-2026). Arrastrando el borde
     * despacio no se pierde nada: se compara con el ultimo alto ACEPTADO, asi
     * que los cambios pequenyos se van sumando.
     */
    private static final double FIT_SLACK = 6;

    /**
     * Hace que la pagina sea <b>lo que cabe</b> en el visor, y no un numero fijo.
     *
     * <p>Con 24 fijas, las casillas de texto (las expansiones del sellado y del
     * draft) llenaban un tercio de la pantalla en 1080p y aun menos en 2K, y el
     * resto se quedaba vacio con "Pagina 1 de 9" debajo (24-09-2026). Cuenta
     * columnas con el ancho de casilla y filas con el alto de la mas alta que
     * se haya pintado, y conserva el primer elemento a la vista al recalcular.
     *
     * <p>El alto medido solo crece: si pudiera bajar, una pagina de casillas de
     * una linea daria mas filas, la siguiente traeria casillas de dos, bajaria
     * de nuevo... y la rejilla no pararia de repaginarse. Y como las casillas
     * no miden todas lo mismo (hay nombres de tres lineas), si aun asi la
     * pagina pintada no cabe se quita una fila, y esa rebaja dura mientras el
     * visor no cambie de tamanyo: por lo mismo, solo baja.
     *
     * @param tileW ancho de una casilla, en px (con su padding)
     * @param tileH alto estimado hasta que se pinte la primera
     * @param min   nunca menos que esto por pagina
     */
    public void fitTo(final javafx.scene.control.ScrollPane scroll,
                      final javafx.scene.layout.FlowPane grid,
                      final double tileW, final double tileH, final int min) {
        fitTileH = tileH;
        fitTileW = tileW;
        fitted = true;
        final java.util.function.BooleanSupplier step = () -> {
            final javafx.geometry.Bounds b = scroll.getViewportBounds();
            if (b.getWidth() <= 0 || b.getHeight() <= 0) {
                return false;
            }
            // EL TAMANYO TIPICO DE UNA CASILLA (la mediana), no el de la mayor.
            // Con la mayor, la carta que crece bajo el raton contaba: bastaba
            // pasar por encima de una para que la pagina perdiera una columna
            // para siempre y quedaran huecos al final (itch.io, 24-10-2026:
            // "the bottom 2 cards seems to be not shown").  Si TODAS miden mas
            // de lo calculado, la mediana tambien lo dice.
            final java.util.List<Double> ws = new java.util.ArrayList<>();
            final java.util.List<Double> hs = new java.util.ArrayList<>();
            for (final javafx.scene.Node n : grid.getChildren()) {
                if (n instanceof Region r && r.getWidth() > 0) {
                    ws.add(r.getWidth());
                    hs.add(r.getHeight());
                }
            }
            if (!ws.isEmpty()) {
                java.util.Collections.sort(ws);
                java.util.Collections.sort(hs);
                fitTileW = Math.max(fitTileW, ws.get(ws.size() / 2));
                fitTileH = Math.max(fitTileH, hs.get(hs.size() / 2));
            }
            // Solo un cambio de tamanyo DE VERDAD reinicia el tope de filas. La
            // barra de desplazamiento que aparece al desbordar estrecha el
            // visor unos px; si eso contara, desbordar quitaria la barra,
            // quitarla devolveria la fila, y la rejilla no pararia nunca.
            // El ancho, con la holgura de la barra y nada mas: con 40 px fijos, en
            // una rejilla SIN barra (la enciclopedia) ensanchar la ventana 30 px
            // no daba la columna que ya cabia.
            if (Math.abs(b.getHeight() - fitViewH) > FIT_SLACK
                    || Math.abs(b.getWidth() - fitViewW) > Math.max(1, scrollbarReserve + 4)) {
                fitViewW = b.getWidth();
                fitViewH = b.getHeight();
                fitRowCap = Integer.MAX_VALUE;
            }
            final javafx.geometry.Insets pad = grid.getPadding();
            // Las columnas, con el ancho del ULTIMO cambio de verdad y sitio para
            // la barra: con el ancho de cada momento, la barra que aparece y
            // desaparece haria bailar el numero de columnas.
            final int cols = Math.max(1, (int) ((fitViewW - scrollbarReserve - pad.getLeft() - pad.getRight()
                    + grid.getHgap()) / (fitTileW + grid.getHgap())));
            // Las filas, con el alto ACEPTADO por lo mismo: con el de cada momento,
            // 1,6 px de redondeo eran una fila mas o una menos.
            final int rows = Math.max(1, (int) ((fitViewH - pad.getTop() - pad.getBottom()
                    + grid.getVgap()) / (fitTileH + grid.getVgap())));
            int shownRows = Math.min(rows, fitRowCap);
            // La pagina pintada no cabe (una fila de casillas mas altas): una
            // fila menos, y ya no se vuelve a subir con este visor. Pero solo si
            // la cuenta no la iba a acortar YA: con la de 24 de fabrica puesta,
            // que no quepa no dice nada de la de 16 que toca.
            final int painted = (pageSize + cols - 1) / cols;
            if (shownRows >= painted && grid.getChildren().size() >= pageSize && neededHeight(grid, b.getWidth()) > b.getHeight() + 1
                    && painted > 1) {
                fitRowCap = painted - 1;
                shownRows = fitRowCap;
            }
            final int size = Math.max(min, cols * Math.max(1, shownRows));
            if (size == pageSize) {
                return false;
            }
            final int first = from();
            pageSize = size;
            page = first / size;
            setTotal(total);
            onChange.run();
            return true;
        };
        // Hasta que cuadre, y en el mismo paso: esperar al siguiente fotograma
        // era ver la rejilla cambiar de tamanyo. El tope es por si acaso: cada
        // vuelta de mas quita una fila, asi que se para sola mucho antes.
        final Runnable fit = () -> {
            for (int i = 0; i < 20 && step.getAsBoolean(); i++) {
                // step ya ha repintado: se mide lo nuevo.
            }
        };
        scroll.viewportBoundsProperty().addListener((o, was, is) -> fit.run());
        // Despues de pintar ya se sabe cuanto mide de verdad una casilla.
        grid.heightProperty().addListener((o, was, is) -> fit.run());
    }

    /**
     * Lo que pide de alto la pagina que hay puesta AHORA.
     *
     * <p>No vale {@code grid.getHeight()}: recien repintada sigue siendo el de la
     * pagina anterior, y una pagina que ya cabia perdia otra fila mas. Las
     * casillas nuevas aun no tienen estilo, de ahi el {@code applyCss}.
     */
    private static double neededHeight(final javafx.scene.layout.FlowPane grid, final double width) {
        if (grid.getScene() == null) {
            return grid.getHeight();
        }
        grid.applyCss();
        return grid.prefHeight(width);
    }
}
