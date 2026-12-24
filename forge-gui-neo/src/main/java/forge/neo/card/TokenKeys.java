package forge.neo.card;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import forge.ImageKeys;
import forge.StaticData;
import forge.card.CardEdition;

/**
 * <b>Las fichas que llegan sin expansion en su clave de imagen.</b>
 *
 * <p>Discord, 23-10-2026, con Ginger, Queen of Sweets (Reality Fracture
 * Commander): su Gingerbrute salia sin imagen y con "esta carta no se baja de
 * Scryfall", y Scryfall SI la tiene (TFRC n.º 12). Ginger no crea la ficha
 * con un guion de ficha sino <b>copiando la carta por su nombre</b>
 * ({@code CopyPermanent | DefinedName$ Gingerbrute}), y para eso Forge busca
 * la imagen en la seccion {@code [other]} de cada expansion
 * ({@code StaticData.getOtherImageKey}). En la de FRC el Gingerbrute esta en
 * {@code [tokens]}, asi que no lo encuentra y se queda con
 * {@code t:gingerbrute} a secas — y {@code ImageFetcher} descarta una clave de
 * ficha sin expansion ("malformed").
 *
 * <p>Arreglarlo en el fichero de la expansion es tocar Forge (regla de oro).
 * Aqui se <b>completa la clave</b> antes de buscar o bajar nada: la expansion
 * mas reciente cuya lista {@code [tokens]} tenga ese nombre. Con
 * {@code t:gingerbrute|FRC} el descargador de Forge ya sabe ir a Scryfall.
 * Si ninguna la tiene, la clave se queda como estaba.
 *
 * <p>Pura y en el jar: la usan {@code CardImages} y la de NeoForge Android.
 */
public final class TokenKeys {

    private TokenKeys() {
    }

    /** nombre de ficha -> expansion ("" = ninguna la tiene). */
    private static final Map<String, String> SETS = new ConcurrentHashMap<>();

    /** La clave con su expansion si era una ficha sin ella; si no, la misma. */
    public static String complete(final String imageKey) {
        if (imageKey == null || !imageKey.startsWith(ImageKeys.TOKEN_PREFIX) || imageKey.indexOf('|') >= 0) {
            return imageKey;
        }
        String name = imageKey.substring(ImageKeys.TOKEN_PREFIX.length());
        String back = "";
        if (name.endsWith(ImageKeys.BACKFACE_POSTFIX)) {
            back = ImageKeys.BACKFACE_POSTFIX;
            name = name.substring(0, name.length() - back.length());
        }
        if (name.isEmpty()) {
            return imageKey;
        }
        name = fixCase(name);
        final String set = SETS.computeIfAbsent(name, TokenKeys::newestSetListing);
        return set.isEmpty() ? imageKey : ImageKeys.TOKEN_PREFIX + name + "|" + set + back;
    }

    /**
     * La clave con la que se BUSCA EN EL DISCO la cara de atras de una ficha
     * (SinbadEV, Discord, 06-12-2026: el Pirexiano de Incubator, siempre sin
     * imagen). El motor da {@code t:phyrexian|MOM|17$alt}; el descargador de
     * Forge quita el {@code $alt} y guarda {@code MOM/17_phyrexian.jpg}, pero
     * {@code ImageKeys.getImageFile} lo deja en el numero y busca
     * {@code MOM/17$alt_phyrexian}: se bajaba y no se encontraba nunca.
     *
     * <p>Solo para buscar. Al PEDIRLA hace falta el {@code $alt}
     * ({@link #complete}), que es lo que pide a Scryfall la cara de atras.
     */
    public static String fileKey(final String imageKey) {
        final String key = complete(imageKey);
        if (key == null || !key.startsWith(ImageKeys.TOKEN_PREFIX) || !key.endsWith(ImageKeys.BACKFACE_POSTFIX)) {
            return key;
        }
        final String front = key.substring(0, key.length() - ImageKeys.BACKFACE_POSTFIX.length());
        final int set = front.indexOf('|');
        if (set < 0) {
            return key;
        }
        // Con numero, el nombre ya es el de la otra cara. Sin el, "_back".
        return front.indexOf('|', set + 1) >= 0 ? front
                : front.substring(0, set) + "_back" + front.substring(set);
    }

    /**
     * Unos pocos guiones escriben su emblema con mayuscula ("Emblem_dovin_baan")
     * y las listas de Forge lo llevan en minuscula: salia sin imagen.
     */
    static String fixCase(final String name) {
        return name.startsWith("Emblem_") ? name.toLowerCase(java.util.Locale.ROOT) : name;
    }

    private static String newestSetListing(final String tokenName) {
        try {
            final StaticData data = StaticData.instance();
            if (data == null) {
                return "";
            }
            CardEdition best = null;
            for (final CardEdition e : data.getEditions()) {
                // En [tokens] o en [other]: Forge pasa a veces una ficha de una
                // lista a la otra (el Gingerbrute de FRC, #13008, 22-11-2026).
                if (e.getType() == CardEdition.Type.CUSTOM_SET
                        || e.getTokens().get(tokenName).isEmpty() && e.findOther(tokenName) == null) {
                    continue;
                }
                if (best == null || e.getDate().after(best.getDate())) {
                    best = e;
                }
            }
            if (best == null) {
                return "";
            }
            if (!best.getTokens().get(tokenName).isEmpty()) {
                return best.getCode();
            }
            // En [other] hace falta el numero: sin el, el descargador de Forge
            // solo mira [tokens] y dice "No download URLs" (24-12-2026, el
            // emblema de Daretti salia siempre en gris).
            final java.util.Collection<String> numbers = TokenArt.othersOf(best, tokenName);
            final String number = numbers.isEmpty() ? "" : numbers.iterator().next();
            return number.isEmpty() ? best.getCode() : best.getCode() + "|" + number;
        } catch (final RuntimeException e) {
            return "";
        }
    }
}
