package forge.neo.conquest;

import forge.card.ColorSet;
import forge.game.GameType;
import forge.item.PaperCard;
import java.util.List;
import java.util.Set;

/**
 * Lo que se pinta del mapa de Planar Conquest: una FOTO del plano, sacada en el
 * hilo del modo ({@link ConquestSession#map()}). La pantalla no toca nunca los
 * objetos de Forge: cargar un plano lee su pozo de cartas entero, y mirarlo desde
 * el hilo de interfaz mientras otro lo carga lo encontraria a medias.
 */
public record ConquestMapView(String save, String plane, String description, int rows, int cols,
                              List<Region> regions, List<Cell> cells, Place at,
                              PaperCard walker, Lead lead, int shards, int emblems) {

    /** Niebla: no se sabe que hay. Abierta: se puede luchar. Conquistada: ganada al menos una vez. */
    public enum State { FOG, OPEN, WON }

    /** Un sitio del plano, con las coordenadas del motor. */
    public record Place(int region, int row, int col) {
    }

    /** Una region: su nombre, la carta de la que sale su ilustracion y como va. */
    public record Region(String name, PaperCard art, boolean artBack, ColorSet colours, int conquered, int total) {
        public boolean done() {
            return conquered == total;
        }
    }

    /** Una casilla. En la niebla solo se sabe donde esta. */
    public record Cell(Place place, State state, String name, String opponent, PaperCard avatar,
                       Set<GameType> variants, int wins, int losses, String portal) {
    }

    /** El comandante con el que se juega. {@code problem}: por que no puede, o null. */
    public record Lead(PaperCard card, int cards, String problem, int wins, int losses) {
    }

    public Cell cell(final Place p) {
        for (final Cell c : cells) {
            if (c.place().equals(p)) {
                return c;
            }
        }
        return null;
    }

    public int conquered() {
        return regions.stream().mapToInt(Region::conquered).sum();
    }

    public int total() {
        return regions.stream().mapToInt(Region::total).sum();
    }
}
