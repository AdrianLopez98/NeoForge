package forge.game;

/**
 * Quitar y devolver una expansion al formato de una Quest ya empezada.
 *
 * <p>Vive en el paquete del motor solo para llegar a {@code allowedSetCodes}, que es {@code protected} y mutable
 * a proposito ("mutable to support quest mode set unlocks"): Forge solo trae el camino de anyadir
 * ({@code GameFormatQuest.unlockSet}). No es una copia sombra: aqui no se pisa ninguna clase suya. Los filtros del
 * formato leen esa misma lista cada vez, asi que la tienda, los premios y los rivales lo notan al momento, y la
 * Quest la escribe en su fichero de siempre.
 */
public final class QuestSets {

    private QuestSets() {
    }

    public static boolean remove(final GameFormat format, final String code) {
        return format.allowedSetCodes.remove(code);
    }

    public static boolean add(final GameFormat format, final String code) {
        return !format.allowedSetCodes.contains(code) && format.allowedSetCodes.add(code);
    }
}
