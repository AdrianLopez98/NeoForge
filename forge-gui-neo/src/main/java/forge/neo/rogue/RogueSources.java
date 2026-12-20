package forge.neo.rogue;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * <b>Que ficheros de Forge hemos COPIADO para Rogue Commander, y con que huella.</b>
 *
 * <p>La logica del modo esta en {@code forge-gui/gamemodes/rogue} y la usamos
 * tal cual: sus arreglos llegan solos con cada rebase. Pero una parte de la
 * logica vivia en las pantallas Swing de {@code forge-gui-desktop} (los
 * "helpers" de cada nodo, el inicio de la run, el reparto de premios), y esa la
 * copiamos a {@code forge.neo.rogue}. Desde Forge #13023 (25-11-2026) esa
 * logica esta en {@code forge-gui/gamemodes/rogue/flow} sin Swing
 * ({@code RogueFlow} con una interfaz {@code RogueDecisions}); nuestras copias
 * siguen siendo las nuestras, y se vigila el original nuevo. Si Card-Forge la cambia, el rebase
 * NO avisa: la copia se quedaria vieja sin decir nada.
 *
 * <p>Por eso {@code roguecheck} compara la huella de cada original con la de
 * aqui. Si sale en rojo: abrir el original y la copia (misma estructura, lo
 * nuestro marcado {@code NEOFORGE}), repetir el cambio, y poner la huella nueva.
 * La huella se calcula sin los {@code \r}, para que no dependa de como saque
 * git los saltos de linea.
 */
public final class RogueSources {

    private RogueSources() {
    }

    /** Original (ruta desde forge/) → huella SHA-256 de cuando se copio. → copia nuestra. */
    static final Map<String, String[]> COPIED = new LinkedHashMap<>();

    private static final String D = "forge-gui-desktop/src/main/java/forge/screens/home/rogue/";
    private static final String F = "forge-gui/src/main/java/forge/gamemodes/rogue/flow/";

    static {
        // Desde Forge #13023 (25-11-2026) los helpers de cada nodo viven en
        // forge-gui/gamemodes/rogue/flow, ya sin Swing (RogueDecisions).
        put(F + "NodeBazaarHelper.java", "5a80a3c113f8b9d1dd251b0b3a1ea4e5c3b170ef9b9ceb43229b7ee8de8ccb44", "RogueBazaar");
        put(F + "NodeChestHelper.java", "e740ba19ffc3248ca73a8706b336fd89f927c8d354be7484a0cd854fb90297de", "RogueChest");
        put(F + "NodeEventHelper.java", "789f1e29c40782e09219dcbb050727fd363d66c6df4579567aaac91eafacbbb2", "RogueEvents");
        put(F + "NodeSanctumHelper.java", "d4b16825498e43d5d3af16c405595627355e9def47311604aa6ac4ca8f3cf9eb", "RogueSanctum");
        put(F + "NodeEffectResultHelper.java", "db18bf0e21dd4a04085efad70eb8857d08c2da4d36e9a91a7836f221a4d94e8a", "RogueEffectResults");
        put(F + "EffectResultHelper.java", "e4178139f8ed5298a9fec11082240c21e461426a93bb718818f4695d15679830", "RogueCardEffects");
        put(F + "NodePlaneboundHelper.java", "804467afcfb056d071519aba14ab6f42596820615aaf44af01b2263dca96f682", "RogueDuel");
        put("forge-gui-desktop/src/main/java/forge/screens/match/RogueWinLose.java",
            "9511afc14aabc169a7ce8c5c8bc741bb1a8cb9db9e2be1c096b8c533ed5a768c", "RogueDuel");
        // El flujo de la run (mapa, nodos, fin de partida) y el inicio: antes en
        // CSubmenuRogueMap/Start de Swing, desde #13023 en RogueFlow/RogueStart.
        put(F + "RogueFlow.java", "eb566df61339398069a948ad393f79206d5a653ee8762b3da1f20057a19b522e", "RogueSession y RogueDuel");
        put(F + "RogueStart.java", "be1771e1d0b2559a94df30939de36331972b18a419accbcbcfa9cc5076065381", "RogueSession y RogueStartRules");
        put(D + "CSubmenuRogueMap.java", "7b43507ad56bb03bb9afaf2a1ca5503abfd3bfac96161368590032e2504c6e85", "RogueSession");
        put(D + "CSubmenuRogueStart.java", "fc7803a4567d41a3c5eb0449cb33eb07664ab111bc4286e98c9641bc992981a2", "RogueSession");
        put(D + "PathVisualizerPanel.java", "e8e16cff8a82071ce2afe75b0dc0692b4769fc450af53d390433ff130d4fd201",
            "RogueMapModel, RoguePathLayout y ui.RogueMapScreen");
        // Que nodos salen boca abajo: desde #13023 lo calcula RoguePath.isFaceDown.
        put("forge-gui/src/main/java/forge/gamemodes/rogue/path/RoguePath.java",
            "5b548a508b9bfcbc7ca1186c194919b8d6da8bacd3b33c7cfad9c0cf551cfe85", "RogueMapModel");
        // El dibujo de cada nodo del mapa (24-11-2026: fiel al de Forge).
        put(D + "NodePanel.java", "56c2aa85cc070307d7839a4095453a3bb31fe95f18b5530a15eee4ac60fd9b73", "ui.RogueMapScreen");
        put(D + "NodeCircularPanel.java", "55e062220b2039da14c5e859164d9dd3704c9fa2ffa164b720f96d8df649b8cf", "ui.RogueMapScreen");
        put(D + "NodePlaneboundPanel.java", "35f3fe36fb389b31aa4c461055a35d45d6dcaba3399b0f0193507abaf44e351b",
            "ui.RogueMapScreen y ui.RogueNodeIcons");
        put(D + "NodeSanctumPanel.java", "bfb9e24b1c1dac1287c8783de922604054c7f8658abf80a83ad04bd5914d5213", "ui.RogueNodeIcons");
        put(D + "NodeBazaarPanel.java", "971038e5fc2c7821c2c7b02079367208143ac60403f7be06507ed66d608707f5", "ui.RogueNodeIcons");
        put(D + "NodeChestPanel.java", "89bc9b1954c9da1bf42046c9a63bc40ab445655c39978ad579169a286b6417b1", "ui.RogueNodeIcons");
        put(D + "NodeEventPanel.java", "30b3fe01e9564c180f1eea3da61e0d510ebd681ac76dc9b92f20e8f884d6d53d", "ui.RogueNodeIcons");
        // Las reglas que Forge tiene en sus pantallas (24-11-2026, para Android).
        put(D + "VSubmenuRogueStart.java", "175a0edf93c2685bed72c95ccc15e30dc6941cf3044c764261799d9a9d660286", "RogueStartRules");
        put(D + "CSubmenuRogueAether.java", "4b4c8232386149ee4ca6a27deec58b75f758f32435ac612e03cefa1d38cbaa45", "RogueMeta");
        put(D + "VSubmenuRogueAether.java", "e315e66dc9add0a0024e419a110b5550ab66b78b85ee980803adeaccc41090d1", "RogueMeta");
        put(D + "VSubmenuRogueHistory.java", "657eafb1c3109783796070315ccbee7b5313853b73b9e82b38090192c3a030c7", "RogueMeta");
        put(D + "VSubmenuRogueCodex.java", "0a3e8092e2af0f8f4d9b44eb6a829f43b1f1fc16f580f1e4fba38db22bd113bb", "RogueCodex");
        put(D + "CSubmenuRogueCodex.java", "f221598bc33a30582aefd50fdc40720e142f84d57a755455bdb5cc82cf4e7eea", "RogueCodex");
        put(D + "CommanderSelectionDialog.java", "d38ef779556616b8c3ecba4e95e2bc02c2940a33a11a81a15ce1c1fc52926ef6", "RogueSession");
        put("forge-gui-desktop/src/main/java/forge/screens/deckeditor/controllers/CEditorRogue.java",
            "9e1158d86d6b423ee45184fbad1b6dd0c53713c1b90dda1ba931434721bbf5f3", "RogueDeckRules");
        put("forge-gui/src/main/java/forge/gamemodes/rogue/RogueDeckEdits.java",
            "e3a47c35174d224cf41746102c5bf53c8eb7ee8d2eab503fe20c3d4649b51fa0", "RogueDeckRules");
    }

    private static void put(final String original, final String sha, final String copy) {
        COPIED.put(original, new String[] {sha, copy});
    }

    /**
     * Los originales que han cambiado desde que se copiaron ("ruta → copia"),
     * o null si no esta el codigo de Forge (se mira desde forge/forge-gui-neo).
     */
    public static List<String> changed() {
        final File root = new File("..");
        if (!new File(root, "forge-gui-desktop").isDirectory()) {
            return null;
        }
        final List<String> out = new ArrayList<>();
        for (final Map.Entry<String, String[]> e : COPIED.entrySet()) {
            final File f = new File(root, e.getKey());
            final String now = f.isFile() ? sha(f) : "(no esta)";
            if (!e.getValue()[0].equals(now)) {
                out.add(e.getKey() + " -> " + e.getValue()[1]);
            }
        }
        return out;
    }

    private static String sha(final File f) {
        try {
            final byte[] raw = Files.readAllBytes(f.toPath());
            final ByteArrayOutputStream clean = new ByteArrayOutputStream(raw.length);
            for (final byte b : raw) {
                if (b != '\r') {
                    clean.write(b);
                }
            }
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(clean.toByteArray()));
        } catch (final Exception e) {
            return "(" + e + ")";
        }
    }
}
