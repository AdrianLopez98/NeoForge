# -*- coding: cp1252 -*-
"""
LAS COPIAS SOMBRA DEL MODO AVENTURA, GENERADAS - NO GUARDADAS.

Para que un combate del Adventure de Forge se juegue en NUESTRA mesa hay que
interceptar dos clases suyas (`DuelScene` y `DeckEditScene`).  La unica forma
es una "copia sombra": un fichero con el MISMO nombre completo que el suyo, con
una linea anyadida, que gana al suyo.

Este guion la fabrica **en cada compilacion, a partir del fichero original de
Forge**, en vez de guardar una copia aqui.  La diferencia importa:

  - una copia guardada se queda atras EN SILENCIO.  Forge cambia su DuelScene,
    el rebase no da ningun conflicto - nuestra copia no es su fichero - y
    seguiriamos jugando con su version vieja sin que nada fallara;
  - generandola, cada compilacion parte de su fichero de hoy.  Y si Forge mueve
    el sitio donde hay que insertar, esto **se para con un mensaje** en vez de
    producir un fichero a medias.

No se toca ni un fichero de Forge ni del proyecto de escritorio: se leen.

    python tools/copias-sombra.py <src de forge-gui-mobile> <carpeta destino>
"""
import io
import os
import sys


class NoEncaja(Exception):
    pass


def parchear(texto, anclas, fichero):
    """Sustituye cada ancla por su version parcheada.  Grita si no esta."""
    for viejo, nuevo in anclas:
        if texto.count(viejo) != 1:
            raise NoEncaja(
                "En %s no encuentro (o hay mas de uno) el sitio donde insertar:\n"
                "----\n%s\n----\n"
                "Forge ha cambiado ese fichero.  Hay que mirar su version nueva y\n"
                "actualizar el ancla en tools/copias-sombra.py." % (fichero, viejo)
            )
        texto = texto.replace(viejo, nuevo, 1)
    return texto


CABECERA = (
    "// GENERADO.  No se edita: lo rehace tools/copias-sombra.py en cada compilacion,\n"
    "// a partir de %s\n"
    "// Es una COPIA SOMBRA: tiene el nombre completo de una clase de Forge y la\n"
    "// sustituye.  Aqui no hay classpath (todo se funde en .dex), asi que la de\n"
    "// Forge se excluye del jar - ver la tarea  copiasSombra  de app/build.gradle.kts.\n"
)


# LA MARCA, y no es decoracion.
#
# Si por lo que sea acabara cargandose la clase de FORGE en vez de la nuestra,
# todo compilaria y arrancaria igual: lo unico que pasaria es que los combates
# de la Aventura saldrian con SU mesa, sin dar un solo error.  Este campo es lo
# que permite preguntarlo EN EJECUCION (ver AventuraCheck).
MARCA = "NEOFORGE_COPIA_SOMBRA"
MARCA_CAMPO = (
    "\n    /** Marca de que esta cargada NUESTRA copia, y no la de Forge. */\n"
    "    public static final String " + MARCA + " = \"%s\";\n"
)


# --- DuelScene: el combate se juega en nuestra mesa -------------------------
DUEL = [
    (
        "            winner = humanPlayer == hostedMatch.getGame().getMatch().getWinner();",
        """            // ---- NEOFORGE-2: el ganador se pregunta al MATCH, no al juego ----
            // Con nuestra mesa esto corre DESPUES de que HostedMatch.endCurrentGame()
            // haya puesto el juego a null - es lo que avisa a la interfaz de que el
            // duelo acabo -, asi que getGame() era null: saltaba un NPE, se lo tragaba
            // el catch de abajo y el duelo contaba como DERROTA aunque hubieras ganado.
            // Te echaba de la mazmorra y no cobrabas, sin un solo mensaje.
            // getMatch() sigue ahi y responde lo mismo: getGame().getMatch() ES ese match.
            winner = humanPlayer == hostedMatch.getMatch().getWinner();""",
    ),
    (
        "        Match match = hostedMatch.getGame().getMatch();",
        """        // ---- NEOFORGE-3: el marcador de una ronda de torneo, del MATCH ----
        // Por lo mismo que NEOFORGE-2: aqui el juego ya es null, y al acabar un
        // duelo de torneo EventScene.setWinner reventaba (Forge #13472, 24-12-2026).
        Match match = hostedMatch.getMatch();""",
    ),
    (
        "        //hostedMatch.setEndGameHook(() -> DuelScene.this.GameEnd());",
        """        // ---- NEOFORGE: el combate se juega en NUESTRA mesa ----
        // Todo lo de arriba (mazos, objetos, bendiciones, efectos de mazmorra y
        // vida) es de Forge sin tocar: ahi viven las reglas del modo.  Nosotros
        // solo jugamos la partida que ya esta montada.
        if (forge.neo.android.aventura.PuenteAventura.duelosEnNuestraMesa()) {
            forge.neo.android.aventura.PuenteAventura.jugarDuelo(hostedMatch, rules,
                    appliedVariants, players, humanPlayer, enemy.getName(), () -> {
                        GameEnd();
                        if (!hasCallbackExit())
                            exitDuelScene();
                    });
            return;
        }

        //hostedMatch.setEndGameHook(() -> DuelScene.this.GameEnd());""",
    ),
]

# --- DeckEditScene: el editor es el nuestro ---------------------------------
#
# El ancla es SOLO la firma de enter(), sin nada de su cuerpo.  Forge ha
# reescrito ese metodo dos veces, y las dos el APK dejo de compilar de golpe sin
# que nadie tocara el proyecto (que es justo lo que este guion existe para
# cazar):
#   - primero quito el  screen = null  que era la ancla original;
#   - el 23-09-2026 ("Fix DeckEditScene") quito la cache del editor y la linea
#     renderTransitionScreen = false  que era la ancla siguiente.
# La firma no se mueve mientras exista el metodo.  Se inserta ANTES de todo, que
# es donde lo tiene tambien el escritorio.
DECK = [
    (
        "    @Override\n    public void enter() {\n",
        """    @Override
    public void enter() {
        // ---- NEOFORGE: el editor de mazos es el NUESTRO ----
        // Los mazos de evento (draft, jumpstart) siguen con el suyo: tienen
        // reglas propias que nuestro editor no conoce.
        if (currentEvent == null && forge.neo.android.aventura.PuenteAventura.editorNuestro()) {
            Adventure.getInstance().renderTransitionScreen = false;
            forge.neo.android.aventura.PuenteAventura.abrirEditor(
                    () -> forge.Forge.switchToLast());
            return;
        }
""",
    ),
]

# ---- NPCEncounterComposite (Rogue Commander, decision 731) ----------------
# Forge #13023 (25-11-2026) anyadio levelChoices con un `switch` que devuelve
# arrays de cinco enums distintos (TyvarEncounter[], GontiEncounter[]...).  La
# JVM lo acepta; el verificador de ANDROID (ART) junta esos tipos en Enum[], ve
# que Enum no es un NPCEncounter y RECHAZA LA CLASE ENTERA: VerifyError al
# empezar una run, en el bazar, en los eventos y tras cada duelo.  Aqui el
# switch pasa a un metodo que devuelve cada array por separado, y cada uno SI
# es de una clase que implementa NPCEncounter.  Lo demas, de Forge sin tocar.
NPC = [
    (
        """        NPCEncounter[] encounters = switch (npc) {
            case TYVAR -> TyvarEncounter.values();
            case GONTI -> GontiEncounter.values();
            case NARSET -> NarsetEncounter.values();
            case HENZIE -> HenzieEncounter.values();
            case TEFERI -> TeferiEncounter.values();
        };""",
        """        // ---- NEOFORGE: sin el switch que ART no verifica (ver encountersOf) ----
        NPCEncounter[] encounters = encountersOf(npc);""",
    ),
    (
        "    private static String activeEncounterName(NPCEncounter[] encounters, int currentLevel) {",
        """    // ---- NEOFORGE: el switch de levelChoices, en un metodo ----
    // Cada return lleva el array de UN enum, que ART si acepta como NPCEncounter[].
    private static NPCEncounter[] encountersOf(NPC npc) {
        switch (npc) {
            case TYVAR: return TyvarEncounter.values();
            case GONTI: return GontiEncounter.values();
            case NARSET: return NarsetEncounter.values();
            case HENZIE: return HenzieEncounter.values();
            case TEFERI: return TeferiEncounter.values();
            default: return new NPCEncounter[0];
        }
    }

    private static String activeEncounterName(NPCEncounter[] encounters, int currentLevel) {""",
    ),
]

# Las que sobran en cuanto FORGE las arregla.  Forge #13078 (26-11-2026) quito
# ese switch de NPCEncounterComposite por su cuenta: con su version ya no hace
# falta copia, y el ancla de arriba ya no esta.  Si el fichero trae SU arreglo
# (esta cadena) y no el switch, no se genera nada y se borra la copia vieja; si
# no trae ni lo uno ni lo otro, se para como siempre - Forge lo ha vuelto a
# cambiar y hay que mirarlo.
ARREGLADO_EN_FORGE = {
    "NPCEncounterComposite.java": "List<NPCEncounter> encounters = new ArrayList<>();",
}

# (de donde: "mobile" = forge-gui-mobile/src, "gui" = forge-gui/src/main/java;
#  paquete; fichero; anclas)
COPIAS = [
    ("mobile", "forge/adventure/scene", "DuelScene.java", DUEL),
    ("mobile", "forge/adventure/scene", "DeckEditScene.java", DECK),
    ("gui", "forge/gamemodes/rogue/npc", "NPCEncounterComposite.java", NPC),
]


def marcar(texto, nombre):
    """Anyade el campo de la marca justo despues de abrir la clase."""
    clase = nombre[:-len(".java")]
    i = texto.find("public class " + clase)
    enum = False
    if i < 0:
        i = texto.find("public enum " + clase)
        enum = i >= 0
    if i < 0:
        raise NoEncaja("En %s no encuentro la declaracion de la clase." % nombre)
    j = texto.find("{", i)
    if j < 0:
        raise NoEncaja("En %s no encuentro donde empieza la clase." % nombre)
    if enum:
        # En un enum las constantes van primero: la marca, detras de su ";".
        j = texto.find(";", j)
        if j < 0:
            raise NoEncaja("En %s no encuentro el final de las constantes del enum." % nombre)
    return texto[:j + 1] + (MARCA_CAMPO % clase) + texto[j + 1:]


def main():
    if len(sys.argv) != 3:
        print(__doc__)
        return 2
    raices = {
        "mobile": sys.argv[1],
        # forge-gui, al lado de forge-gui-mobile en el mismo arbol de Forge
        "gui": os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(sys.argv[1]))),
                            "forge-gui", "src", "main", "java"),
    }
    for raiz, paquete, nombre, anclas in COPIAS:
        origen = os.path.join(raices[raiz], *paquete.split("/"))
        destino = os.path.join(sys.argv[2], *paquete.split("/"))
        if not os.path.isdir(origen):
            print("No encuentro el codigo de Forge en: " + origen)
            return 1
        if not os.path.isdir(destino):
            os.makedirs(destino)
        ruta = os.path.join(origen, nombre)
        with io.open(ruta, encoding="utf-8") as f:
            texto = f.read()
        salida = os.path.join(destino, nombre)
        arreglo = ARREGLADO_EN_FORGE.get(nombre)
        if arreglo and arreglo in texto and anclas[0][0] not in texto:
            if os.path.exists(salida):
                os.remove(salida)
            print("copia sombra: " + nombre + " ya no hace falta (Forge lo ha arreglado)")
            continue
        try:
            texto = parchear(texto, anclas, nombre)
        except NoEncaja as e:
            print(str(e))
            return 1
        texto = marcar(texto, nombre)
        with io.open(salida, "w", encoding="utf-8") as f:
            f.write((CABECERA % ruta.replace("\\", "/")) + texto)
        print("copia sombra: " + nombre + " (" + str(len(anclas)) + " bloques insertados)")
    return 0


if __name__ == "__main__":
    sys.exit(main())
