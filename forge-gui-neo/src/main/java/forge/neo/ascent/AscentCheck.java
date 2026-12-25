package forge.neo.ascent;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.Set;

import forge.deck.Deck;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.neo.NeoText;

/**
 * Una run entera de Ascenso, sin ventana.
 *
 * <h2>Por que hace falta, y por que no basta con {@link AscentProbe}</h2>
 *
 * <p>La sonda contesta <i>el motor deja hacer esto</i>. Esto otro contesta <i>el
 * bucle del modo se cierra</i>: empezar, recorrer un mapa nodo a nodo eligiendo
 * camino, cobrar los premios, arrastrar la vida, pasar de acto, guardar,
 * recargar a mitad y terminar — ganando y perdiendo.
 *
 * <p><b>Ninguno de los fallos que caza aqui revienta.</b> Un premio que se
 * sortea dos veces distinto, una vida que no se arrastra, un mapa que al
 * recargar sale otro, un nodo al que no se puede llegar: todos dejan el juego
 * funcionando y el modo roto. Por eso se comprueba a volumen y no jugando una
 * partida.
 *
 * <h2>Aqui no se juega ninguna partida</h2>
 *
 * <p>A proposito, y es la decision que hace que esto sirva: una run son ~37
 * nodos y jugarlos de verdad son horas. El resultado de cada combate se
 * <b>simula</b> (ganas y pierdes vida) y lo que se comprueba es <b>todo lo que
 * hay alrededor</b>, que es donde estan los fallos mudos. Que una partida de
 * Ascenso arranca de verdad —con su vida arrastrada, sus esquemas y sus
 * reliquias— ya lo miden las sondas 1 a 4 de {@link AscentProbe}, jugando.
 */
public final class AscentCheck {

    private AscentCheck() {
    }

    private static int passed;
    private static int failed;

    /** Cuantas runs se recorren de punta a punta. */
    private static final int RUNS = 20;

    /**
     * Cuanto tiene que subir la potencia de los rivales del acto 1 al 3.
     *
     * <p>Se exige <b>de punta a punta</b> y no escalon a escalon, y eso se
     * decidio midiendo: los 173 preconstruidos de Commander son todos mazos de
     * verdad con una proporcion de raras parecida, asi que entre dos escalones
     * seguidos la diferencia es pequenya (x1,17) por mucho que del primero al
     * ultimo haya un x1,5 claro. Pedir x1,25 <b>en cada paso</b> no habria
     * cazado ningun fallo: habria obligado a inventarse una puntuacion que
     * separara mas de lo que el pozo separa.
     *
     * <p>Lo que si se exige en cada paso es que <b>suba</b>. Las dos cosas
     * juntas son la comprobacion util: la escalera no baja en ningun escalon, y
     * el final es de verdad otra cosa que el principio.
     */
    private static final double GAP = 1.40;

    public static void run() {
        passed = 0;
        failed = 0;

        // ⚠️ Esto escribe en ascent.*, en los hitos y en decks/ascenso/ de
        // verdad: son runs de mentira, pero los ficheros son los del jugador.
        // Ver AscentCheckGuard: sin devolverlo todo, pasar los comprobadores
        // le BORRA la run que tenga a medias y le llena la carpeta de mazos.
        final AscentCheckGuard prestado = new AscentCheckGuard();
        try {
            curvaDeDificultad();
            curvaSigueTuPoder();
            reliquiasBienEscritas();
            legendarias();
            reliquiasDeJefe();
            elJefeNoEsArchienemigo();
            recorrerRuns();
            elActoPasaSolo();
            modoInfinito();
            elRouterLoLlama();
            sueloDeCombate();
            nivelesExplicados();
            laVeta();
            premios();
            tierrasEnElPremio();
            elDobleEnCommander();
            comandanteMulticolor();
            companeroDelGenerador();
            premioSoloCartasJugables();
            reliquiasPorColor();
            siluetasDistinguibles();
            coloresDelMazoDeEstandar();
            comandantesSinDuplicados();
            singletonEnCommander();
            cualquierNumeroDeCopias();
            copiasConLaCasilla();
            sinRebalanceadas();
            comandanteSoloEnElMando();
            calidadDelPremio();
            sinergia();
            expansiones();
            reliquiasQueLaIaPuedeLlevar();
            descanso();
            tienda();
            duplicar();
            AscentThemeCheck.run((ok, what) -> check(ok, what));
            escudo();
            escudosDeSalida();
            conchaSoloEnCommander();
            preconDeSalida();
            eventos();
            planos();
            resumen();
            guardarYRecargar();
            perderYAbandonar();
            desbloqueos();
            hitos();
            nivelesDeAscension();
            elArteSeCambia();
            comandantesFavoritos();
            mesasDeCuatro();
            mesasSinFichas();
            cerrarAMedias();
            temaDeTribu();
            curvaDeSalida();
            salidaSinRaras();
            mazosGenerados();
            cartaVetadaAlRival();
            parejaDeMando();
            venderReliquias();
        } finally {
            final List<String> sobras = prestado.restore();
            if (!sobras.isEmpty()) {
                fail("limpieza: " + sobras.size() + " mazo(s) de runs de prueba se habian"
                        + " quedado en decks/ascenso — alguna sonda no hace discard(); ya"
                        + " borrados: " + String.join(", ", sobras));
            }
        }

        System.out.printf(Locale.ROOT, "%n  %d bien, %d mal%n", passed, failed);
        if (failed > 0) {
            throw new IllegalStateException(failed + " comprobacion(es) de la run han fallado");
        }
    }

    // ------------------------------------------------------------------
    //  1. La curva de dificultad sube de verdad
    // ------------------------------------------------------------------

    /**
     * Que el acto 3 sea mas duro que el 1, <b>medido</b>.
     *
     * <p>"Los rivales del acto 3 son mas fuertes" es una frase, no un hecho:
     * los mazos salen de una lista ordenada por una puntuacion nuestra, y si
     * esa puntuacion no separara nada, los tres actos darian rivales
     * indistinguibles y el modo entero se sentiria plano <b>sin que nada
     * fallara</b>. Asi que se mide: la media del tercio de arriba tiene que
     * ganarle a la del tercio de abajo.
     */
    private static void curvaDeDificultad() {
        for (final AscentRun.Mode mode : AscentRun.Mode.values()) {
            final List<Deck> pool = AscentBattle.pool(mode);
            if (pool.size() < 30) {
                fail("curva (" + mode + "): el pozo de rivales son solo " + pool.size()
                        + " mazos, no da para tres escalones");
                continue;
            }
            final double bajo = averagePower(pool, 0);
            final double medio = averagePower(pool, 1);
            final double alto = averagePower(pool, 2);
            // No basta con "sube": con "sube" a secas esto pasaba con
            // 0,05 -> 0,06 -> 0,18, o sea con el acto 2 dando rivales
            // indistinguibles de los del 1 y la comprobacion diciendo que todo
            // bien. Se pide que suba en cada escalon Y que el final sea de
            // verdad otra cosa que el principio.
            if (bajo < medio && medio < alto && bajo * GAP <= alto) {
                ok(String.format(Locale.ROOT,
                        "curva (%s): %d rivales, potencia media %.2f -> %.2f -> %.2f",
                        mode, pool.size(), bajo, medio, alto));
            } else {
                fail(String.format(Locale.ROOT,
                        "curva (%s): la escalera no se sostiene (%.2f, %.2f, %.2f; "
                                + "cada escalon tiene que subir y el ultimo ser x%.2f del primero)",
                        mode, bajo, medio, alto, GAP));
            }
        }

        curvaDeLaRun();
        jefeYElite();
        commanderSearch();
    }

    /**
     * La curva de la run entera, nodo a nodo, <b>impresa</b>.
     *
     * <p>Se comprueba sobre la <b>altura</b> de la run y no sobre el acto,
     * porque es asi como esta escrita: con la dificultad atada al acto, los
     * doce nodos de un acto salian identicos y el salto llegaba de golpe al
     * cambiar de mapa — cuando lo que ha crecido durante esos doce nodos es tu
     * mazo, una carta por combate.
     *
     * <p>Y lo primero que exige es que <b>el principio sea un paseo</b>: con 20
     * de vida arrastrada, el rival del primer nodo tiene 6. Un roguelike que te
     * mata en el nodo 1 con el mazo de salida no es dificil, es injusto.
     */
    private static void curvaDeLaRun() {
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("curva: no se ha podido montar la run de prueba");
            return;
        }
        final List<Integer> vidas = new ArrayList<>();
        final List<String> perfiles = new ArrayList<>();
        final List<Integer> ventajas = new ArrayList<>();
        final StringBuilder tabla = new StringBuilder();
        try {
            for (int act = 1; act <= AscentRun.ACTS; act++) {
                while (run.getAct() < act && run.nextAct()) {
                    // subir de acto sin pelear: aqui solo se mira el plan
                }
                // Filas 0, 4 y 9. No {0, 6, 10}: la 10 es el descanso obligatorio
                // y la 11 el jefe, asi que el tercer muestreo no encontraba
                // ningun combate y la tabla se quedaba SIN la parte alta de cada
                // acto — justo el tramo que hay que mirar.
                for (final int row : new int[]{0, 4, AscentMap.ROWS - 3}) {
                    final AscentNode node = combatAt(run, row);
                    if (node == null) {
                        continue;
                    }
                    final AscentBattle.Plan plan = AscentBattle.plan(run, node);
                    vidas.add(plan.opponentLife);
                    perfiles.add(plan.aiProfile);
                    ventajas.add(plan.opponentHeadStart.size());
                    tabla.append(String.format(Locale.ROOT, "%n         acto %d fila %2d -> "
                                    + "%2d vidas | %-10s | ventaja %d | %s",
                            act, node.getRow(), plan.opponentLife, plan.aiProfile,
                            plan.opponentHeadStart.size(),
                            AscentBattle.name(plan.opponentDeck)));
                }
            }
        } finally {
            run.discard();
        }
        if (vidas.size() < 6) {
            fail("curva: no se han podido muestrear suficientes nodos de combate");
            return;
        }

        // 1. El primer rival tiene que ser un paseo.
        final int primera = vidas.get(0);
        final int tuya = 20;
        if (primera <= tuya * 0.4) {
            ok("curva: el PRIMER rival tiene " + primera + " vidas contra tus " + tuya
                    + " — sales con ventaja de sobra" + tabla);
        } else {
            fail("curva: el primer rival ya tiene " + primera + " vidas contra tus " + tuya
                    + "; los primeros nodos tienen que ser un paseo" + tabla);
        }

        // 2. Y no puede bajar en ningun tramo.
        int baja = -1;
        for (int i = 1; i < vidas.size(); i++) {
            if (vidas.get(i) < vidas.get(i - 1)) {
                baja = i;
            }
        }
        if (baja < 0) {
            ok("curva: la vida del rival no baja en ningun tramo (" + vidas.get(0) + " -> "
                    + vidas.get(vidas.size() - 1) + ")");
        } else {
            fail("curva: la vida del rival BAJA en el tramo " + baja + ": " + vidas);
        }

        // 3. Y el final tiene que ser otra cosa que el principio.
        if (vidas.get(vidas.size() - 1) >= primera * 3) {
            ok("curva: el ultimo rival tiene " + (vidas.get(vidas.size() - 1) / (double) primera)
                    + "x la vida del primero");
        } else {
            fail("curva: del primer al ultimo rival la vida solo pasa de " + primera + " a "
                    + vidas.get(vidas.size() - 1) + ", que no se nota");
        }

        // 4. Sube DENTRO del acto 1, no solo al cambiar de acto.
        if (vidas.get(2) > vidas.get(0)) {
            ok("curva: dentro del acto 1 ya sube (" + vidas.get(0) + " -> " + vidas.get(2) + ")");
        } else {
            fail("curva: los doce nodos del acto 1 dan el mismo rival ("
                    + vidas.get(0) + "); el salto solo llega al cambiar de mapa");
        }

        // 5. Las otras dos palancas.
        if (perfiles.get(0).equals("Cautious")
                && perfiles.get(perfiles.size() - 1).equals("Reckless")) {
            ok("curva: la IA va de " + perfiles.get(0) + " a " + perfiles.get(perfiles.size() - 1));
        } else {
            fail("curva: el caracter de la IA no recorre la escalera: " + perfiles);
        }
        if (ventajas.get(0) == 0 && ventajas.get(ventajas.size() - 1) > 0) {
            ok("curva: la ventaja de salida va de " + ventajas.get(0) + " a "
                    + ventajas.get(ventajas.size() - 1) + " tierras");
        } else {
            fail("curva: la ventaja de salida no escala: " + ventajas);
        }
    }

    /**
     * Que el rival se estire cuando TU te haces fuerte.
     *
     * <p>Decision del autor: la curva escala con las pasivas y las cartas buenas
     * que consigues, no solo con el numero de nodo. Sin esto, una run que
     * engancha dos reliquias de jefe pasea por el acto 3 — la dificultad iba
     * contando pasos mientras el jugador multiplicaba su potencia.
     *
     * <p>Y lo segundo que se exige es lo contrario, y es igual de importante:
     * que <b>suba menos de lo que te ha dado</b>. Si el rival recuperara toda la
     * ventaja, mejorar el mazo no serviria de nada y el modo entero se quedaria
     * sin su bucle.
     */
    private static void curvaSigueTuPoder() {
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("poder: no se ha podido montar la run de prueba");
            return;
        }
        final int sinNada;
        final int cargado;
        try {
            final double climb = AscentBattle.progress(2, 6);
            sinNada = AscentBattle.lifeAt(run.getMaxLife(), climb, AscentBattle.playerEdge(run));

            // La misma run, pero con todo: las reliquias puestas y el mazo
            // lleno de cartas buenas.
            for (final AscentRelic r : AscentRelics.all()) {
                run.addRelic(r);
            }
            final Deck mazo = AscentDecks.load(run);
            if (mazo != null) {
                for (final PaperCard c : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
                    if (StablePrint.rarity(c) == forge.card.CardRarity.MythicRare
                            && c.getRules() != null && !c.getRules().getType().isLand()) {
                        mazo.getMain().add(c, 12);
                        break;
                    }
                }
                AscentDecks.save(mazo);
            }
            cargado = AscentBattle.lifeAt(run.getMaxLife(), climb, AscentBattle.playerEdge(run));
        } finally {
            run.discard();
        }

        if (cargado > sinNada) {
            ok("poder: el rival se estira con lo que llevas — " + sinNada
                    + " vidas con las manos vacias, " + cargado
                    + " con todas las reliquias y el mazo cargado");
        } else {
            fail("poder: el rival NO nota que te has hecho fuerte (" + sinNada + " frente a "
                    + cargado + "); una run que engancha dos reliquias pasearia el acto 3");
        }
        if (cargado <= sinNada * 1.6) {
            ok("poder: y sube MENOS de lo que te ha dado, asi que mejorar sigue"
                    + " mereciendo mucho la pena");
        } else {
            fail("poder: el rival recupera demasiada ventaja (" + sinNada + " -> " + cargado
                    + "); asi mejorar el mazo no serviria de nada");
        }
    }

    /**
     * Que un jefe ofrezca TRES reliquias distintas, y en los tres actos.
     *
     * <p>Se comprueba en los tres jefes seguidos y no en uno: el pozo de
     * reliquias de jefe se va vaciando segun las coges, asi que el caso que se
     * rompe es el <b>tercero</b> — y solo aparece si se recorre la run entera.
     */
    private static void reliquiasDeJefe() {
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("jefe: no se ha podido montar la run de prueba");
            return;
        }
        try {
            final Set<String> mias = new HashSet<>();
            for (int act = 1; act <= AscentRun.ACTS; act++) {
                while (run.getAct() < act && run.nextAct()) {
                    // subir sin pelear: aqui solo interesa el premio del jefe
                }
                final AscentRewards.Reward premio = AscentRewards.of(run, run.map().boss());
                if (!premio.chooseOne || premio.relics.size() != AscentRewards.RELIC_CHOICES) {
                    fail("jefe: el del acto " + act + " ofrece " + premio.relics.size()
                            + " reliquias en vez de " + AscentRewards.RELIC_CHOICES + " a elegir");
                    return;
                }
                final Set<String> ids = new HashSet<>();
                for (final AscentRelic r : premio.relics) {
                    ids.add(r.getId());
                    if (mias.contains(r.getId())) {
                        fail("jefe: el del acto " + act + " ofrece " + r.getCardName()
                                + ", que ya llevas puesta");
                        return;
                    }
                }
                if (ids.size() != AscentRewards.RELIC_CHOICES) {
                    fail("jefe: el del acto " + act + " ofrece la misma reliquia dos veces");
                    return;
                }
                // Te quedas una, como en la partida de verdad.
                final AscentRelic elegida = premio.relics.get(act - 1);
                run.addRelic(elegida);
                mias.add(elegida.getId());
            }
            ok("jefe: los tres ofrecen " + AscentRewards.RELIC_CHOICES
                    + " reliquias distintas, y ninguna que ya lleves");
        } finally {
            run.discard();
        }

        int deJefe = 0;
        for (final AscentRelic r : AscentRelics.all()) {
            if (r.getRarity() == AscentRelic.Rarity.BOSS) {
                deJefe++;
            }
        }
        final int hacenFalta = AscentRun.ACTS + AscentRewards.RELIC_CHOICES - 1;
        if (deJefe >= hacenFalta) {
            ok("jefe: hay " + deJefe + " reliquias de jefe en el catalogo (hacen falta "
                    + hacenFalta + " para que el ultimo siga eligiendo entre tres)");
        } else {
            fail("jefe: solo hay " + deJefe + " reliquias de jefe y hacen falta " + hacenFalta
                    + "; el tercer jefe se quedaria sin de donde elegir");
        }
    }

    /**
     * Que TODAS las reliquias se registren y lleven su clave de zona.
     *
     * <p>Son {@code EffectZone$ Command} para las estaticas y
     * {@code TriggerZones$ Command} para los disparos, y sin ellas <b>la carta
     * esta en el mando y no hace absolutamente nada</b>: por defecto una
     * estatica y un disparo solo miran el campo de batalla. Forge no avisa —
     * ni error, ni excepcion, ni traza.
     *
     * <p>Esto NO sustituye a jugar cada reliquia ({@code reliccheck}, fase 2):
     * un script puede llevar las dos claves y aun asi no hacer lo que dice. Pero
     * es el fallo mudo mas comun del mecanismo y cuesta cero comprobarlo.
     */
    /**
     * Que al jefe NO se le pongan esquemas de archienemigo.
     *
     * <h2>Por que se comprueba algo que "ya no esta"</h2>
     *
     * <p>Porque estuvo tres dias y volver a ponerlo parece una mejora. No lo
     * es: Archienemigo esta disenyado para <b>3 contra 1</b>, y en el 1c1 de
     * Ascenso cada esquema cae entero sobre una sola persona y encima cada
     * turno. Reportado jugando el 03-09-2026: <i>"el boss me ha reventado en
     * turno 3, 0 chances... es imposible ganar a un boss"</i>.
     *
     * <p>Y de paso cubre un cuelgue: sin esquemas no se puede llegar al fallo
     * del motor que tiraba la partida a mitad del combate contra el jefe
     * ({@code setSchemeInMotion} pidiendo el primero de un mazo vacio).
     *
     * <p>Se comprueba en los tres actos y en los dos modos, porque la variante
     * se anyade en un solo sitio pero el asiento se monta por acto.
     */
    private static void elJefeNoEsArchienemigo() {
        boolean limpio = true;
        boolean conReliquias = true;
        for (final AscentRun.Mode mode : AscentRun.Mode.values()) {
            final AscentRun run = demoRun(mode);
            if (run == null) {
                return;
            }
            try {
                final AscentBattle.Plan plan = AscentBattle.plan(run, run.map().boss());
                if (plan.schemes != null
                        || plan.variants.contains(forge.game.GameType.Archenemy)) {
                    limpio = false;
                }
                // Y que lo que SI le hace jefe siga ahi: si esto se cae, el
                // jefe se ha quedado en un combate con mas vida.
                //
                // Una en el acto 1 y dos despues (AscentBattle.bossRelics): al
                // jefe del acto 1 le puede tocar una reliquia que multiplique su
                // salida, y ahi el jugador todavia no tiene con que responder.
                if (plan.opponentRelics == null || plan.opponentRelics.isEmpty()) {
                    conReliquias = false;
                }
            } finally {
                discard(run);
            }
        }
        if (limpio) {
            ok("el jefe no es archienemigo en ningun acto ni modo (Archenemy es de 3c1)");
        } else {
            fail("el jefe lleva esquemas de archienemigo: en 1c1 eso es imposible de ganar");
        }
        if (conReliquias) {
            ok("y sigue llevando sus reliquias, que es lo que le hace jefe");
        } else {
            fail("el jefe se ha quedado sin reliquias");
        }
    }

    private static void reliquiasBienEscritas() {
        final List<String> mal = new ArrayList<>();
        final List<String> sinCarta = new ArrayList<>();
        for (final AscentRelic r : AscentRelics.all()) {
            final String script = AscentRelics.scriptOf(r.getId());
            if (AscentRelics.cardOf(r) == null || script == null) {
                sinCarta.add(r.getId());
                continue;
            }
            final boolean estatica = script.contains("\nS:");
            final boolean disparo = script.contains("\nT:");
            // La tercera familia, desde el 23-09-2026: los efectos de
            // REEMPLAZO ("si una fuente tuya fuese a hacer danyo...", "no se
            // pueden contrarrestar"). Su clave es otra -- ActiveZones$ -- y es
            // igual de muda: sin ella, en el mando no reemplazan nada.
            final boolean reemplazo = script.contains("\nR:");
            if (estatica && !script.contains("EffectZone$ Command")) {
                mal.add(r.getId() + " (estatica sin EffectZone$ Command)");
            }
            if (disparo && !script.contains("TriggerZones$ Command")) {
                mal.add(r.getId() + " (disparo sin TriggerZones$ Command)");
            }
            if (reemplazo && !script.contains("ActiveZones$ Command")) {
                mal.add(r.getId() + " (reemplazo sin ActiveZones$ Command)");
            }
            // El escudo NO actua en la partida: actua en la run, al perder
            // (AscentRelics#SHIELD). Lo comprueba escudo().
            if (!estatica && !disparo && !reemplazo && !AscentRelics.isShield(r)) {
                mal.add(r.getId() + " (ni estatica ni disparo: no hace nada)");
            }
        }
        if (sinCarta.isEmpty()) {
            ok("reliquias: las " + AscentRelics.all().size()
                    + " del catalogo existen como carta del motor");
        } else {
            fail("reliquias: el motor no encuentra la carta de " + sinCarta);
        }
        if (mal.isEmpty()) {
            ok("reliquias: todas llevan su clave de zona (sin ella estarian en el mando"
                    + " sin hacer nada, y Forge no lo dice)");
        } else {
            fail("reliquias: sin la clave de zona NO hacen nada: " + mal);
        }
    }

    /**
     * El descanso: que cure algo, que no pase del maximo y que la Ascension 2
     * lo recorte de verdad.
     *
     * <p>Es la mitad de la decision mas pensada de la run — curarte <b>o</b>
     * quitar una carta — asi que si curara cero, o curara por encima del
     * maximo, el nodo estaria mintiendo sobre lo que ofrece. Y el recorte de la
     * Ascension 2 es de los que no se ven jugando: son dos vidas de diferencia
     * repartidas por toda la run.
     */
    private static void descanso() {
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("descanso: no se ha podido montar la run de prueba");
            return;
        }
        try {
            // A media vida: es donde se cura de verdad. Y sin Ascension la
            // hoguera cura ENTERO (19-09-2026) — no "algo": si volviera a ser
            // un porcentaje, con el suelo de fightLife() curarse por debajo de
            // la mitad no valdria casi nada y el nodo seria un tramite.
            run.recordLife(run.getMaxLife() / 2);
            final int falta = run.getMaxLife() - run.getLife();
            final int cura = run.restHeal();
            if (cura == falta) {
                ok("descanso: cura entero — " + cura + " con " + run.getLife() + "/"
                        + run.getMaxLife() + ", sin pasarse del maximo");
            } else {
                fail("descanso: cura " + cura + " con " + run.getLife() + "/"
                        + run.getMaxLife() + ", y tendria que curar los " + falta
                        + " que faltan");
            }

            // Curar de verdad no puede pasar del maximo.
            run.heal(999);
            if (run.getLife() == run.getMaxLife()) {
                ok("descanso: curar de mas deja la vida al maximo, no por encima");
            } else {
                fail("descanso: curando 999 la vida ha quedado en " + run.getLife()
                        + " de " + run.getMaxLife());
            }

            // Y a tope, sigue sin devolver cero: la pantalla decide si lo
            // ofrece, pero el numero nunca es una mentira.
            if (run.restHeal() > 0) {
                ok("descanso: a vida llena el numero sigue siendo valido (lo que"
                        + " se apaga es el boton, no el calculo)");
            } else {
                fail("descanso: a vida llena devuelve cero, y un nodo que cura cero miente");
            }
        } finally {
            run.discard();
        }

        // Ascension 2: cura menos. No se ve jugando y es justo lo que endurece.
        final AscentRun facil = demoRun(AscentRun.Mode.STANDARD);
        final AscentRun duro = AscentRun.start(AscentRun.Mode.STANDARD, 2, 20,
                facil == null ? null : facil.getDeckName());
        final int curaFacil;
        final int curaDuro;
        try {
            duro.recordLife(1);
            curaDuro = duro.restHeal();
        } finally {
            duro.discard();
        }
        if (facil == null) {
            fail("descanso: no se ha podido comparar con Ascension 2");
            return;
        }
        try {
            facil.recordLife(1);
            curaFacil = facil.restHeal();
        } finally {
            facil.discard();
        }
        // Con la cura entera, "recorta" ya no basta: lo que hay que exigir es
        // que la Ascension 2 NO te deje a tope, que es en lo que consiste ese
        // nivel. Con 1 vida de 20 le faltan 19: cura 10 y se queda en 11.
        final boolean recorta = curaDuro < curaFacil;
        final boolean noLlena = curaDuro < 19;
        if (recorta && noLlena) {
            ok("descanso: la Ascension 2 recorta la cura (" + curaFacil + " -> " + curaDuro
                    + ") y no deja la vida a tope");
        } else {
            fail("descanso: la Ascension 2 " + (recorta ? "" : "cura lo mismo ")
                    + (noLlena ? "" : "deja la vida a tope ")
                    + "(" + curaFacil + " y " + curaDuro + ")");
        }
    }

    /**
     * Las legendarias: que existan, que salgan <b>poco</b> y que salgan.
     *
     * <p>Las dos mitades importan igual. Una legendaria que sale a menudo deja
     * de ser un regalo y pasa a ser el modo; una que no sale nunca es codigo
     * muerto y cinco reliquias escritas para nada. Y ninguna de las dos cosas se
     * ve jugando: harian falta veinte runs para notar que la probabilidad esta
     * mal, y para entonces ya se ha decidido que el modo "no engancha".
     *
     * <p>Se mide sobre diez mil tiradas, que es lo unico que distingue un 4% de
     * un 0% y de un 40%.
     */
    private static void legendarias() {
        int cuantas = 0;
        for (final AscentRelic r : AscentRelics.all()) {
            if (r.getRarity() == AscentRelic.Rarity.LEGENDARY) {
                cuantas++;
            }
        }
        if (cuantas >= 3) {
            ok("legendarias: hay " + cuantas + " en el catalogo de "
                    + AscentRelics.all().size() + " reliquias");
        } else {
            fail("legendarias: solo hay " + cuantas + "; con tan pocas, la que salga"
                    + " sera siempre la misma y deja de ser una sorpresa");
        }

        final int tiradas = 10000;
        final Random rnd = new Random(20260902L);
        final int[] deComun = new int[AscentRelic.Rarity.values().length];
        final int[] deJefe = new int[AscentRelic.Rarity.values().length];
        for (int i = 0; i < tiradas; i++) {
            deComun[AscentRewards.rollRarity(AscentRelic.Rarity.COMMON, rnd).ordinal()]++;
            deJefe[AscentRewards.rollRarity(AscentRelic.Rarity.BOSS, rnd).ordinal()]++;
        }
        final double pct = 100.0 * deComun[AscentRelic.Rarity.LEGENDARY.ordinal()] / tiradas;
        final double pctJefe = 100.0 * deJefe[AscentRelic.Rarity.LEGENDARY.ordinal()] / tiradas;
        if (pct > 0.5 && pct < 12) {
            ok(String.format(Locale.ROOT, "legendarias: salen el %.1f%% de las veces en un"
                    + " tesoro y el %.1f%% en un jefe — raras, pero no imposibles",
                    pct, pctJefe));
        } else {
            fail(String.format(Locale.ROOT, "legendarias: salen el %.1f%% de las veces en un"
                    + " tesoro, que no es 'muy raro pero posible'", pct));
        }

        // Y que una comun siga siendo lo normal: si el sorteo subiera de rareza
        // demasiado, el escalon comun no significaria nada.
        final double comunes = 100.0 * deComun[AscentRelic.Rarity.COMMON.ordinal()] / tiradas;
        if (comunes > 60) {
            ok(String.format(Locale.ROOT,
                    "legendarias: un tesoro sigue dando comun el %.0f%% de las veces", comunes));
        } else {
            fail(String.format(Locale.ROOT, "legendarias: un tesoro solo da comun el %.0f%%"
                    + " de las veces; el sorteo sube de rareza demasiado", comunes));
        }
    }

    /**
     * Los desbloqueos: que suban al ganar y que <b>sobrevivan a la derrota</b>.
     *
     * <p>La segunda mitad es la que importa. {@link AscentRun#discard()} borra
     * todas las claves que empiezan por {@code ascent.} — que perder duela es el
     * modo — asi que un desbloqueo guardado ahi dentro se iria con la primera
     * derrota. Y ese fallo <b>no da ningun error</b>: solo hace que ganar no
     * signifique nada y que el modo no progrese jamas. Por eso los desbloqueos
     * viven en sus propias claves y por eso esto se comprueba.
     */
    private static void desbloqueos() {
        final int maxAntes = AscentUnlocks.maxAscension();
        final int winsAntes = AscentUnlocks.wins();
        try {
            AscentUnlocks.resetForTest(0, 0);

            // Ganar sube uno.
            final boolean subio = AscentUnlocks.recordWin(0);
            if (subio && AscentUnlocks.maxAscension() == 1 && AscentUnlocks.wins() == 1) {
                ok("desbloqueos: completar una run sube la Ascension a 1");
            } else {
                fail("desbloqueos: tras ganar, ascension=" + AscentUnlocks.maxAscension()
                        + " victorias=" + AscentUnlocks.wins());
            }

            // Ganar en FACIL no puede bajar lo que ya tenias.
            AscentUnlocks.resetForTest(5, 3);
            AscentUnlocks.recordWin(0);
            if (AscentUnlocks.maxAscension() == 5) {
                ok("desbloqueos: ganar en una Ascension baja no baja la que llevabas");
            } else {
                fail("desbloqueos: ganar en Ascension 0 con la 5 desbloqueada la ha dejado en "
                        + AscentUnlocks.maxAscension());
            }

            // Y no se pasa del tope.
            AscentUnlocks.resetForTest(AscentUnlocks.MAX, 0);
            AscentUnlocks.recordWin(AscentUnlocks.MAX);
            if (AscentUnlocks.maxAscension() == AscentUnlocks.MAX) {
                ok("desbloqueos: no se pasa del tope (" + AscentUnlocks.MAX + ")");
            } else {
                fail("desbloqueos: se ha pasado del tope: " + AscentUnlocks.maxAscension());
            }

            // LO IMPORTANTE: perder una run no se los lleva.
            AscentUnlocks.resetForTest(4, 7);
            final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
            if (run == null) {
                fail("desbloqueos: no se ha podido montar la run de prueba");
                return;
            }
            run.discard();
            if (AscentUnlocks.maxAscension() == 4 && AscentUnlocks.wins() == 7) {
                ok("desbloqueos: perder la run NO se lleva lo que te habias ganado"
                        + " (ascension 4, 7 victorias siguen ahi)");
            } else {
                fail("desbloqueos: perder la run se ha llevado los desbloqueos —"
                        + " ascension " + AscentUnlocks.maxAscension()
                        + ", victorias " + AscentUnlocks.wins()
                        + "; asi ganar no significa nada y el modo no progresa nunca");
            }
        } finally {
            AscentUnlocks.resetForTest(maxAntes, winsAntes);
        }
    }

    /**
     * Los niveles de Ascension sueltos: 1, 3, 7, 8 y 9 (el 2, 4, 5 y 6 ya
     * tienen su propio comprobador donde se miden — descanso, curva y jefe).
     *
     * <p>Cada uno se compara CONTRA si mismo sin el nivel, no "a ojo": son
     * cambios de dos vidas o de una fila de mapa, del tipo que <b>no se nota
     * jugando</b> y que aqui SI se puede medir con exactitud.
     */
    private static void nivelesDeAscension() {
        ascension1EliteUnaFilaAntes();
        tiendaNoAntesDeTiempo();
        ascension3CartaMaldita();
        ascension5JefeConVentajaExtra();
        ascension7UnaEliteMas();
        ascension8EmpiezaMagullado();
        ascension9TiendaMasCara();
        ascension10SegundoAliento();
    }

    /**
     * Ascension 5: "el jefe roba un esquema extra el primer turno" no se
     * puede hacer sin tocar {@code forge-game} — el robo de esquema del
     * archienemigo esta escrito a fuego en {@code PhaseHandler}, sin gancho
     * de carta (ver el comentario en {@code AscentBattle.plan}). Mismo
     * espiritu por un camino que SI es nuestro: el jefe entra con una carta
     * mas ya en mesa. Se compara sobre el mismo nodo (el jefe siempre esta en
     * la ultima fila, y la altura de la run en el primer acto no depende de
     * la semilla) asi que la unica diferencia posible es esa carta de mas.
     */
    private static void ascension5JefeConVentajaExtra() {
        final AscentRun normal = demoRun(AscentRun.Mode.STANDARD);
        final AscentRun ascendido = begin(AscentRun.Mode.STANDARD, 5);
        try {
            if (normal == null || ascendido == null) {
                fail("ascension 5: no se ha podido montar la run de prueba");
                return;
            }
            final int ventajaNormal =
                    AscentBattle.plan(normal, normal.map().boss()).opponentHeadStart.size();
            final int ventajaAscendida =
                    AscentBattle.plan(ascendido, ascendido.map().boss()).opponentHeadStart.size();
            if (ventajaAscendida == ventajaNormal + 1) {
                ok("ascension 5: el jefe entra con una carta mas en mesa (" + ventajaNormal
                        + " -> " + ventajaAscendida + ")");
            } else {
                fail("ascension 5: ventaja del jefe sin Ascension=" + ventajaNormal
                        + ", con Ascension 5=" + ventajaAscendida + " (deberia ser una mas)");
            }
        } finally {
            discard(normal);
            discard(ascendido);
        }
    }

    /**
     * Ascension 10: el jefe del acto 3 lleva una TERCERA reliquia — su
     * "segundo aliento" — que dispara sola con la vida baja
     * ({@code Count$YourLifeTotal}, ver los scripts). Tres cosas, y las tres
     * hacen falta: que las dos cartas (una por modo) esten registradas; que
     * el jefe del acto 3 la lleve; y que el jefe del acto 1 —el mismo
     * Ascension, otro acto— NO la lleve, porque es "el jefe del acto 3", no
     * todos.
     *
     * <p>⚠️ Que NO aparezcan en el catalogo del deck builder se comprueba en
     * {@code run.cmd deckcheck} y no aqui: {@code getUniqueCards()} SI las
     * trae en cuanto el motor reindexa la base entera, y eso hay que forzarlo
     * ({@code AscentRelics.exposeInUniqueCardsForTest}) — mirarlo de pasada
     * daria un verde que no demuestra nada. El filtro de verdad vive en
     * {@code CardIndex}.
     */
    private static void ascension10SegundoAliento() {
        final List<String> mal = new ArrayList<>();
        for (final AscentRun.Mode mode : AscentRun.Mode.values()) {
            if (AscentRelics.bossPhaseCard(mode) == null) {
                mal.add(mode + " (no registrada)");
            }
        }
        if (mal.isEmpty()) {
            ok("ascension 10: el segundo aliento esta registrado para los dos modos");
        } else {
            fail("ascension 10: " + mal);
        }

        final AscentRun jefe3run = begin(AscentRun.Mode.STANDARD, 10);
        if (jefe3run == null) {
            fail("ascension 10: no se ha podido montar la run de prueba");
        } else {
            try {
                jefe3run.nextAct();
                jefe3run.nextAct(); // acto 3
                final AscentBattle.Plan jefe3 = AscentBattle.plan(jefe3run, jefe3run.map().boss());
                final String nombreEsperado = AscentRelics.bossPhaseCard(AscentRun.Mode.STANDARD).getName();
                boolean loTiene = false;
                for (final PaperCard c : jefe3.opponentRelics) {
                    if (c.getName().equals(nombreEsperado)) {
                        loTiene = true;
                        break;
                    }
                }
                if (loTiene && jefe3.opponentRelics.size() == 3) {
                    ok("ascension 10: el jefe del acto 3 lleva su tercera reliquia,"
                            + " el segundo aliento");
                } else {
                    fail("ascension 10: el jefe del acto 3 lleva " + jefe3.opponentRelics.size()
                            + " reliquias con el segundo aliento=" + loTiene
                            + " (deberian ser 3 y true)");
                }
            } finally {
                discard(jefe3run);
            }
        }

        final AscentRun jefe1run = begin(AscentRun.Mode.STANDARD, 10);
        if (jefe1run == null) {
            fail("ascension 10: no se ha podido montar la segunda run de prueba");
        } else {
            try {
                final AscentBattle.Plan jefe1 = AscentBattle.plan(jefe1run, jefe1run.map().boss());
                if (jefe1.opponentRelics.size() == 1) {
                    ok("ascension 10: el jefe del acto 1 (no el 3) se queda con su reliquia"
                            + " de siempre, sin segundo aliento");
                } else {
                    fail("ascension 10: el jefe del acto 1 con Ascension 10 lleva "
                            + jefe1.opponentRelics.size() + " reliquias (deberia ser 1:"
                            + " el segundo aliento es solo del acto 3)");
                }
            } finally {
                discard(jefe1run);
            }
        }
    }

    /**
     * Ascension 1: una elite puede salir en la fila 3, que sin Ascension esta
     * vedada (§{@code AscentMap.NO_HARD_BEFORE}). Se generan 200 mapas de cada
     * lado: sin Ascension NUNCA tiene que verse una elite ahi; con Ascension 1,
     * alguna vez si — no en todos, porque sigue siendo un sorteo.
     */
    private static void ascension1EliteUnaFilaAntes() {
        boolean sinAscensionEnFila3 = false;
        boolean conAscensionEnFila3 = false;
        for (int i = 0; i < 200; i++) {
            if (countKindAt(new AscentMap(9001L + i, 1, 0), AscentNode.Kind.ELITE, 3) > 0) {
                sinAscensionEnFila3 = true;
            }
            if (countKindAt(new AscentMap(9001L + i, 1, 1), AscentNode.Kind.ELITE, 3) > 0) {
                conAscensionEnFila3 = true;
            }
        }
        if (!sinAscensionEnFila3 && conAscensionEnFila3) {
            ok("ascension 1: las elites pueden salir en la fila 3 (una antes de lo normal)"
                    + " — nunca sin Ascension, alguna vez con ella");
        } else {
            fail("ascension 1: fila 3 con elite — sin Ascension=" + sinAscensionEnFila3
                    + " (deberia ser siempre false), con Ascension 1=" + conAscensionEnFila3
                    + " (deberia ser true alguna vez)");
        }
    }

    /**
     * La tienda no sale en las primeras filas del acto 1 (Discord, 29-11-2026:
     * en la 3 o la 4 no tienes creditos para comprar nada). En el acto 2 si
     * puede, porque traes los del acto anterior. 200 mapas de cada.
     */
    private static void tiendaNoAntesDeTiempo() {
        boolean acto1Pronto = false;
        boolean acto2Pronto = false;
        for (int i = 0; i < 200; i++) {
            final AscentMap uno = new AscentMap(9301L + i, 1, 0);
            final AscentMap dos = new AscentMap(9301L + i, 2, 0);
            for (int r = 1; r <= 3; r++) {
                acto1Pronto |= countKindAt(uno, AscentNode.Kind.SHOP, r) > 0;
                acto2Pronto |= countKindAt(dos, AscentNode.Kind.SHOP, r) > 0;
            }
        }
        if (!acto1Pronto && acto2Pronto) {
            ok("tienda: nunca en las filas 1-3 del acto 1 (sin creditos), alguna vez en las del acto 2");
        } else {
            fail("tienda: en las filas 1-3, acto 1=" + acto1Pronto + " (deberia ser false), acto 2="
                    + acto2Pronto + " (deberia ser true alguna vez)");
        }
    }

    /**
     * Ascension 3: el mazo de salida trae la carta maldita (Millstone) y NO
     * crece de tamano — se sustituye un hechizo, no se anyade uno de mas — y
     * sin Ascension esa carta no aparece.
     */
    private static void ascension3CartaMaldita() {
        final AscentRun sana = demoRun(AscentRun.Mode.STANDARD);
        final AscentRun maldita = begin(AscentRun.Mode.STANDARD, 3);
        try {
            if (sana == null || maldita == null) {
                fail("ascension 3: no se ha podido montar la run de prueba");
                return;
            }
            final Deck deckSana = AscentDecks.load(sana);
            final Deck deckMaldita = AscentDecks.load(maldita);
            final boolean laTieneMaldita = hasCard(deckMaldita, "Millstone");
            // ⚠️ "El mazo sano NO la lleva" no se puede exigir de UN mazo, y
            // exigirlo hacia que esta sonda saliera en rojo sola de vez en
            // cuando (visto el 05-09-2026, 1 de cada 4 corridas). El motivo es
            // que Millstone es una carta REAL del motor —se eligio asi a
            // proposito, ver AscentSeedDeck.CURSED_CARD— y un generador de
            // mazos incoloros puede meterla por su cuenta. Una prueba que falla
            // sola es peor que no tenerla: acostumbra a mirar el rojo y seguir.
            //
            // Lo que si es cierto siempre: con la Ascension puesta la lleva
            // SIEMPRE, y sin ella casi nunca. Se mide sobre una muestra.
            int sanasConLaCarta = 0;
            final int MUESTRA = 8;
            for (int i = 0; i < MUESTRA; i++) {
                final Deck otra = AscentSeedDeck.generate(
                        AscentRun.Mode.STANDARD, null, "sonda-maldicion-" + i, 0);
                if (hasCard(otra, "Millstone")) {
                    sanasConLaCarta++;
                }
            }
            final boolean laTieneSana = sanasConLaCarta > MUESTRA / 2;
            final int tamSana = size(deckSana);
            final int tamMaldita = size(deckMaldita);
            if (laTieneMaldita && !laTieneSana && tamSana == tamMaldita) {
                ok("ascension 3: el mazo sale con la carta maldita (Millstone), sin cambiar"
                        + " de tamano (" + tamMaldita + " cartas)");
            } else {
                fail("ascension 3: con Ascension la lleva=" + laTieneMaldita
                        + " (deberia ser true); sin Ascension sale en " + sanasConLaCarta
                        + " de " + MUESTRA + " mazos (deberian ser pocos); tamanos "
                        + tamSana + "/" + tamMaldita + " (deberian ser iguales)");
            }
        } finally {
            discard(sana);
            discard(maldita);
        }
    }

    /**
     * Ascension 7: una elite mas por acto, GARANTIZADA. Se compara contra la
     * Ascension 6 (que ya trae el adelanto de fila de la 1, acumulativo) para
     * aislar justo el efecto de la 7: subir el peso del sorteo solo movería
     * una MEDIA, y el jugador juega un mapa, no quinientos — por eso aqui se
     * exige que NUNCA salga con menos o igual.
     */
    private static void ascension7UnaEliteMas() {
        int totalSinForzar = 0;
        int totalForzado = 0;
        int vecesSinSubir = 0;
        final int muestras = 200;
        for (int i = 0; i < muestras; i++) {
            final int sinForzar = countKindAt(new AscentMap(9500L + i, 2, 6), AscentNode.Kind.ELITE, -1);
            final int forzado = countKindAt(new AscentMap(9500L + i, 2, 7), AscentNode.Kind.ELITE, -1);
            totalSinForzar += sinForzar;
            totalForzado += forzado;
            if (forzado <= sinForzar) {
                vecesSinSubir++;
            }
        }
        if (vecesSinSubir == 0) {
            ok(String.format(Locale.ROOT,
                    "ascension 7: una elite mas GARANTIZADA por acto (media %.2f -> %.2f)",
                    totalSinForzar / (double) muestras, totalForzado / (double) muestras));
        } else {
            fail("ascension 7: " + vecesSinSubir + " de " + muestras + " mapas no ganaron"
                    + " ninguna elite de mas — no esta garantizado");
        }
    }

    /** Ascension 8: se empieza al 90% del techo de vida, redondeado y con suelo de 1. */
    private static void ascension8EmpiezaMagullado() {
        final AscentRun normal = AscentRun.start(AscentRun.Mode.STANDARD, 0, 20, "sonda-8-normal");
        final int vidaNormal = normal.getLife();
        normal.discard();
        final AscentRun magullado = AscentRun.start(AscentRun.Mode.STANDARD, 8, 20, "sonda-8-magullado");
        final int vidaMagullada = magullado.getLife();
        magullado.discard();
        if (vidaNormal == 20 && vidaMagullada == 18) {
            ok("ascension 8: se empieza al 90% de la vida (" + vidaNormal + " -> "
                    + vidaMagullada + ")");
        } else {
            fail("ascension 8: vida al empezar sin Ascension=" + vidaNormal
                    + " (deberia ser 20), con Ascension 8=" + vidaMagullada
                    + " (deberia ser 18)");
        }
    }

    /**
     * Ascension 9: todo cuesta un 25% mas. Se mide sobre el servicio de
     * quitar carta porque es el UNICO precio del mostrador sin el ±15% de
     * jitter — asi la comparacion es exacta y no aproximada.
     */
    private static void ascension9TiendaMasCara() {
        final AscentRun barata = demoRun(AscentRun.Mode.STANDARD);
        final AscentRun cara = begin(AscentRun.Mode.STANDARD, 9);
        try {
            if (barata == null || cara == null) {
                fail("ascension 9: no se ha podido montar la run de prueba");
                return;
            }
            final int precioNormal = removePrice(barata);
            final int precioAscension9 = removePrice(cara);
            if (precioNormal > 0 && precioAscension9 == Math.round(precioNormal * 1.25f / 5) * 5) {
                ok("ascension 9: quitar una carta cuesta un 25% mas (" + precioNormal + " -> "
                        + precioAscension9 + ")");
            } else {
                fail("ascension 9: quitar carta cuesta " + precioNormal + " sin Ascension y "
                        + precioAscension9 + " con la 9 — no cuadra con un 25% mas");
            }
        } finally {
            discard(barata);
            discard(cara);
        }
    }

    /** Lo que cuesta quitar una carta en la tienda de la primera fila de este mapa. */
    private static int removePrice(final AscentRun run) {
        final AscentNode node = run.map().entries().get(0);
        for (final AscentShop.Item item : AscentShop.stock(run, node)) {
            if (item.getKind() == AscentShop.Kind.REMOVE) {
                return item.getPrice();
            }
        }
        return -1;
    }

    /** Igual que {@link #demoRun}, pero con una Ascension concreta. */
    private static AscentRun begin(final AscentRun.Mode mode, final int ascension) {
        try {
            return AscentRun.begin(mode, ascension, mode == AscentRun.Mode.COMMANDER ? 40 : 20, null);
        } catch (final RuntimeException e) {
            System.out.println("  [MAL]  no se ha podido empezar una run de Ascension "
                    + ascension + ": " + e);
            return null;
        }
    }

    /** {@code run.discard()}, aguantando un {@code null} de una run que no se pudo montar. */
    private static void discard(final AscentRun run) {
        if (run != null) {
            run.discard();
        }
    }

    /** Si esa carta esta en el mazo principal, por nombre. */
    private static boolean hasCard(final Deck deck, final String name) {
        if (deck == null) {
            return false;
        }
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            if (e.getKey().getName().equals(name)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Cuantos nodos de ese tipo hay en el mapa. Con {@code row >= 0} cuenta
     * solo esa fila; con {@code -1}, el mapa entero.
     */
    private static int countKindAt(final AscentMap map, final AscentNode.Kind kind, final int row) {
        int n = 0;
        if (row >= 0) {
            for (final AscentNode node : map.row(row)) {
                if (node.getKind() == kind) {
                    n++;
                }
            }
            return n;
        }
        for (int r = 0; r < AscentMap.ROWS; r++) {
            for (final AscentNode node : map.row(r)) {
                if (node.getKind() == kind) {
                    n++;
                }
            }
        }
        return n;
    }

    /** Un nodo de combate en esa fila, o el mas cercano por encima. */
    private static AscentNode combatAt(final AscentRun run, final int row) {
        final AscentMap map = run.map();
        for (int r = row; r < AscentMap.ROWS - 1; r++) {
            for (final AscentNode n : map.row(r)) {
                if (n.getKind() == AscentNode.Kind.COMBAT) {
                    return n;
                }
            }
        }
        return null;
    }

    /**
     * Que un jefe sea un jefe y una elite sea una elite.
     *
     * <p>Un jefe sin nada que lo distinga es <b>un rival normal con el doble de
     * vida</b>, y eso no da ningun error: la partida se juega, se gana y nadie
     * se entera de que la pelea de jefe no existio. Lo mismo con la reliquia de
     * la elite puesta en el asiento equivocado, que ademas te la REGALA.
     *
     * <p>Lo que le hace jefe ya <b>no son los esquemas</b> (se quitaron el
     * 03-09-2026: Archienemigo es de 3c1 y en 1c1 no se puede ganar — ver
     * {@code elJefeNoEsArchienemigo}), sino sus <b>dos reliquias</b>, el doble
     * de vida y un mazo un escalon por encima del de su piso.
     */
    private static void jefeYElite() {
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("jefe: no se ha podido montar la run de prueba");
            return;
        }
        try {
            final AscentNode boss = run.map().boss();
            final AscentBattle.Plan jefe = AscentBattle.plan(run, boss);
            final AscentNode combate = firstOfKind(run, AscentNode.Kind.COMBAT);
            final AscentBattle.Plan corriente = combate == null ? null
                    : AscentBattle.plan(run, combate);
            if (corriente != null && jefe.opponentLife > corriente.opponentLife) {
                ok("jefe: " + jefe.opponentLife + " vidas contra las "
                        + corriente.opponentLife + " de un combate de su piso");
            } else {
                fail("jefe: no tiene mas vida que un combate normal — seria un rival mas");
            }
            // El jefe del acto 1 lleva UNA; los de los actos 2 y 3, dos. Se
            // comprueban los tres seguidos: el numero por acto es justo lo que
            // se cambio el 05-09-2026 ("me destrozo, le toco una reliquia que le
            // daba 3 manas incoloros"), asi que mirar solo uno dejaria sin
            // comprobar la mitad de la regla.
            final int[] esperadas = {1, 2, 2};
            final List<String> mal = new ArrayList<>();
            for (int act = 1; act <= AscentRun.ACTS; act++) {
                final int llevan = AscentBattle.plan(run, run.map().boss()).opponentRelics.size();
                if (llevan != esperadas[act - 1]) {
                    mal.add("acto " + act + ": " + llevan + " en vez de " + esperadas[act - 1]);
                }
                if (act < AscentRun.ACTS && !run.nextAct()) {
                    break;
                }
            }
            if (mal.isEmpty()) {
                ok("jefe: lleva 1 reliquia en el acto 1 y 2 en los siguientes, y en SU asiento");
            } else {
                fail("jefe: reliquias por acto — " + mal);
            }
            if (jefe.yourRelics.isEmpty()) {
                ok("jefe: las reliquias del rival no se cuelan en tu asiento");
            } else {
                fail("jefe: al jugador le han salido " + jefe.yourRelics.size()
                        + " reliquias que no ha ganado");
            }

            // La elite se compara con un combate de SU MISMA ALTURA: contra uno
            // de mas abajo saldria mas dura por estar arriba, no por ser elite.
            //
            // ⚠️ Y se busca en VARIOS mapas, no en uno. Un acto trae ~2 elites
            // de 12 nodos, asi que hay mapas sin ninguna — y con un solo mapa
            // esta comprobacion salia en ROJO una corrida de cada tantas, sin
            // que nada estuviera mal. Una prueba que falla sola es peor que no
            // tenerla: acostumbra a mirar el rojo y seguir.
            AscentRun conElite = run;
            AscentNode elite = firstOfKind(run, AscentNode.Kind.ELITE);
            int mapasMirados = 1;
            int sinElite = elite == null ? 1 : 0;
            final List<AscentRun> descartar = new ArrayList<>();
            while (elite == null && mapasMirados < 20) {
                final AscentRun otra = demoRun(AscentRun.Mode.STANDARD);
                if (otra == null) {
                    break;
                }
                mapasMirados++;
                descartar.add(otra);
                elite = firstOfKind(otra, AscentNode.Kind.ELITE);
                if (elite == null) {
                    sinElite++;
                } else {
                    conElite = otra;
                }
            }
            if (elite == null) {
                fail("elite: 20 mapas seguidos sin una sola elite — eso no es mala suerte");
                for (final AscentRun r : descartar) {
                    r.discard();
                }
                return;
            }
            if (sinElite > 0) {
                ok("elite: encontrada al " + mapasMirados + "º mapa (" + sinElite
                        + " sin ninguna: un acto de 12 nodos puede quedarse sin elite)");
            }
            final AscentRun dueno = conElite;
            final AscentBattle.Plan pe = AscentBattle.plan(dueno, elite);
            final int normal = AscentBattle.lifeAt(dueno.getMaxLife(),
                    AscentBattle.progress(dueno.getAct(), elite.getRow()),
                    AscentBattle.playerEdge(dueno));
            if (pe.opponentLife > normal && pe.opponentRelics.size() == 1) {
                ok("elite: " + pe.opponentLife + " vidas contra las " + normal
                        + " de un combate a su misma altura, y una reliquia propia");
            } else {
                fail("elite: no se distingue de un combate de su altura (" + pe.opponentLife
                        + " frente a " + normal + ", " + pe.opponentRelics.size() + " reliquias)");
            }
            for (final AscentRun r : descartar) {
                r.discard();
            }
        } finally {
            run.discard();
        }
    }

    // ------------------------------------------------------------------
    //  2. Recorrer runs enteras
    // ------------------------------------------------------------------

    /**
     * Veinte runs de tres actos, de la primera fila al jefe.
     *
     * <p>Lo que se comprueba en cada paso es que <b>solo se puede ir a donde el
     * mapa deja ir</b>: el movimiento se pide con {@link AscentRun#clear} y se
     * exige que acepte los nodos accesibles y rechace el resto. Un mapa que
     * dejara saltar de cualquier nodo a cualquier otro seria un mapa sin
     * decisiones, que es de lo unico que vive el modo.
     */
    private static void recorrerRuns() {
        int completadas = 0;
        int nodos = 0;
        final Map<AscentNode.Kind, Integer> vistos = new LinkedHashMap<>();
        String porQue = null;

        for (int i = 0; i < RUNS && porQue == null; i++) {
            final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
            if (run == null) {
                porQue = "no se ha podido empezar la run " + i;
                break;
            }
            try {
                final Random rnd = new Random(i * 7919L);
                for (int act = 1; act <= AscentRun.ACTS; act++) {
                    if (run.getAct() != act) {
                        porQue = "run " + i + ": deberia ir por el acto " + act
                                + " y va por el " + run.getAct();
                        break;
                    }
                    while (!run.actCleared()) {
                        final List<AscentNode> opciones = run.available();
                        if (opciones.isEmpty()) {
                            porQue = "run " + i + " acto " + act
                                    + ": callejon sin salida despues de "
                                    + run.getCleared() + " nodos";
                            break;
                        }
                        final AscentNode elegido = opciones.get(rnd.nextInt(opciones.size()));
                        // Un nodo de otra rama tiene que estar prohibido: si se
                        // pudiera entrar, elegir camino no significaria nada.
                        final AscentNode lejano = farFrom(run, opciones);
                        if (lejano != null && run.canEnter(lejano)) {
                            porQue = "run " + i + ": se puede saltar a un nodo que no toca ("
                                    + lejano + ")";
                            break;
                        }
                        if (!run.clear(elegido)) {
                            porQue = "run " + i + ": el mapa no deja entrar en " + elegido;
                            break;
                        }
                        vistos.merge(elegido.getKind(), 1, Integer::sum);
                        nodos++;
                    }
                    if (porQue != null) {
                        break;
                    }
                    // ⚠️ Aqui NO se llama a nextAct(). Se llama a lo MISMO que
                    // llama el juego al volver de un nodo, que es lo unico que
                    // demuestra algo: mientras esto hacia el cambio de acto por
                    // su cuenta, el comprobador pasaba en verde con el modo sin
                    // final, porque ejecutaba a mano el paso que en el juego
                    // faltaba. Ver AscentRun.advance().
                    final AscentRun.Step paso = run.advance();
                    final AscentRun.Step toca = act < AscentRun.ACTS
                            ? AscentRun.Step.NEXT_ACT : AscentRun.Step.RUN_COMPLETED;
                    if (paso != toca) {
                        porQue = "run " + i + ": al caer el jefe del acto " + act
                                + " la run dice " + paso + " y tendria que decir " + toca;
                        break;
                    }
                }
                if (porQue == null && run.isCompleted()) {
                    completadas++;
                }
            } finally {
                run.discard();
            }
        }

        if (porQue != null) {
            fail("recorrido: " + porQue);
        } else if (completadas == RUNS) {
            ok("recorrido: " + RUNS + " runs de " + AscentRun.ACTS + " actos completadas ("
                    + nodos + " nodos, " + (nodos / RUNS) + " por run)");
        } else {
            fail("recorrido: solo " + completadas + "/" + RUNS + " runs llegaron al final");
        }

        // Que se vea de todo. Un mapa que solo diera combates seria un pasillo.
        final Set<AscentNode.Kind> faltan = new HashSet<>();
        for (final AscentNode.Kind k : AscentNode.Kind.values()) {
            // La mesa de cuatro solo sale con las mesas puestas, y estas runs
            // son 1 contra 1: la mira mesasDeCuatro().
            if (!vistos.containsKey(k) && k != AscentNode.Kind.MELEE) {
                faltan.add(k);
            }
        }
        if (faltan.isEmpty()) {
            ok("recorrido: han salido los siete tipos de nodo de una run 1 contra 1 " + vistos);
        } else {
            fail("recorrido: no ha salido ni un nodo de " + faltan + " en " + RUNS + " runs");
        }
    }

    /**
     * <b>Que ganar el jefe te lleve al acto siguiente, sin que nadie empuje.</b>
     *
     * <p>Este es el fallo que estuvo vivo desde que existe el modo y que nada
     * cazaba: {@code nextAct()} <b>no lo llamaba el juego</b>, solo el
     * comprobador, que lo usaba para plantarse en un acto y montar su
     * escenario. O sea que los actos 2 y 3 se verificaban ejecutando a mano el
     * paso que en la partida faltaba. Jugando, ganabas el jefe del acto 1 y el
     * mapa se quedaba en un callejon sin salida — el jefe esta en la ultima
     * fila y no sale un solo camino de el — y como {@code act} no pasaba de 1,
     * {@link AscentRun#isCompleted()} no podia ser cierto jamas: <b>ninguna run
     * era ganable</b>.
     *
     * <p>Por eso aqui no se toca {@code nextAct()} ni una vez. Se hace lo unico
     * que demuestra algo: ganar el jefe y mirar si desde el mapa se puede
     * seguir jugando, que es exactamente lo que el jugador reporto que no
     * pasaba.
     */
    /**
     * <b>El modo infinito</b> (Discord, 05-10-2026): ganada la run, se sigue con
     * el mismo mazo y cada nivel es mas duro, hasta perder.
     *
     * <p>Se juega por el mismo camino que el juego ({@code advance()}, nunca
     * {@code nextAct()} a mano: la leccion del 17-09) y se mide lo que el
     * jugador nota: que se puede entrar, que hay mapa, que el rival de cada
     * nivel es mas duro que el del anterior, que se guarda y que el record se
     * apunta. Y lo que no debe pasar: entrar dos veces, o que el mapa infinito
     * se llene de elites.
     */
    private static void modoInfinito() {
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("modo infinito: no se ha podido montar la run");
            return;
        }
        final int recordAntes = AscentUnlocks.bestEndless(AscentRun.Mode.STANDARD);
        try {
            final Random rnd = new Random(20261005L);
            AscentRun.Step paso = AscentRun.Step.CONTINUE;
            for (int act = 1; act <= AscentRun.ACTS; act++) {
                if (!walkToBoss(run, rnd)) {
                    fail("modo infinito: no se ha llegado al jefe del acto " + act);
                    return;
                }
                paso = run.advance();
            }
            if (paso != AscentRun.Step.RUN_COMPLETED || run.isEndless()) {
                fail("modo infinito: la run no se ha ganado como siempre (" + paso + ")");
                return;
            }
            // El jefe del acto 3, como referencia de lo que es "normal".
            final AscentBattle.Plan jefeNormal = AscentBattle.plan(run, firstOfKind(run, AscentNode.Kind.BOSS));

            if (!run.enterEndless()) {
                fail("modo infinito: con la run ganada no deja entrar");
                return;
            }
            if (run.enterEndless()) {
                fail("modo infinito: deja entrar DOS veces");
                return;
            }
            if (!run.isEndless() || run.endlessLevel() != 1 || run.getAct() != AscentRun.ACTS + 1
                    || run.isCompleted() || !run.isVictoryRecorded()) {
                fail("modo infinito: al entrar, " + run + " nivel " + run.endlessLevel()
                        + (run.isCompleted() ? " y se da por completada" : ""));
                return;
            }
            if (run.getLife() != run.getMaxLife() || run.getCleared() != 0 || run.available().isEmpty()) {
                fail("modo infinito: el primer nivel no empieza con la vida llena y un mapa nuevo ("
                        + run + ", " + run.available().size() + " nodos a mano)");
                return;
            }
            // La mezcla de nodos es la del acto 3: lo que sube es el rival.
            final int elites = countKindAt(run.map(), AscentNode.Kind.ELITE, -1);
            if (elites > AscentMap.ROWS * AscentMap.COLS / 2) {
                fail("modo infinito: el mapa del nivel 1 trae " + elites + " elites");
                return;
            }

            final AscentBattle.Plan jefe1 = AscentBattle.plan(run, firstOfKind(run, AscentNode.Kind.BOSS));
            if (!walkToBoss(run, rnd) || run.advance() != AscentRun.Step.NEXT_ACT
                    || run.endlessLevel() != 2) {
                fail("modo infinito: ganado el jefe del nivel 1 no se pasa al 2 (" + run + ")");
                return;
            }
            final AscentBattle.Plan jefe2 = AscentBattle.plan(run, firstOfKind(run, AscentNode.Kind.BOSS));
            if (jefe1.opponentRelics.size() <= jefeNormal.opponentRelics.size()
                    || jefe2.opponentRelics.size() <= jefe1.opponentRelics.size()) {
                fail("modo infinito: las reliquias del jefe no suben (acto 3 "
                        + jefeNormal.opponentRelics.size() + ", nivel 1 " + jefe1.opponentRelics.size()
                        + ", nivel 2 " + jefe2.opponentRelics.size() + ")");
                return;
            }
            if (jefe2.opponentHeadStart.size() <= jefe1.opponentHeadStart.size()) {
                fail("modo infinito: el nivel 2 no da mas tierras de salida que el 1 ("
                        + jefe1.opponentHeadStart.size() + " y " + jefe2.opponentHeadStart.size() + ")");
                return;
            }
            // La vida depende ademas del mazo de cada uno, asi que se mide la
            // formula, que es lo que se le suma encima.
            if (!(AscentBattle.endlessLife(30, 0) < AscentBattle.endlessLife(30, 1)
                    && AscentBattle.endlessLife(30, 1) < AscentBattle.endlessLife(30, 3))) {
                fail("modo infinito: la vida del rival no sube con el nivel");
                return;
            }
            if (AscentBattle.endlessRelics(AscentNode.Kind.COMBAT, 1) < 1
                    || AscentBattle.endlessRelics(AscentNode.Kind.BOSS, 20) + 2 < AscentBattle.ENDLESS_MAX_RELICS) {
                fail("modo infinito: reliquias de un combate normal o tope mal puestos");
                return;
            }

            // Se guarda y se recarga como cualquier run.
            final AscentRun recargada = AscentRun.current();
            if (recargada == null || !recargada.isEndless() || recargada.endlessLevel() != 2) {
                fail("modo infinito: al recargar no sigue en el nivel 2 (" + recargada + ")");
                return;
            }

            // El resumen dice hasta donde llegaste, y el record se apunta.
            if (AscentSummary.of(run, true, false).getEndless() != 2) {
                fail("modo infinito: el resumen no dice el nivel al que llegaste");
                return;
            }
            AscentUnlocks.setBestEndlessForTest(AscentRun.Mode.STANDARD, 0);
            if (!AscentUnlocks.recordEndless(AscentRun.Mode.STANDARD, 2)
                    || AscentUnlocks.recordEndless(AscentRun.Mode.STANDARD, 1)
                    || AscentUnlocks.bestEndless(AscentRun.Mode.STANDARD) != 2) {
                fail("modo infinito: el record de profundidad no se apunta bien");
                return;
            }
            ok("modo infinito: tras ganar se entra una sola vez; cada nivel es un mapa nuevo con"
                    + " la vida llena, el jefe pasa de " + jefeNormal.opponentRelics.size() + " a "
                    + jefe1.opponentRelics.size() + " y " + jefe2.opponentRelics.size()
                    + " reliquias y gana tierras de salida; se guarda y el record se apunta");
        } finally {
            AscentUnlocks.setBestEndlessForTest(AscentRun.Mode.STANDARD, recordAntes);
            run.discard();
        }
    }

    private static void elActoPasaSolo() {
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("cambio de acto: no se ha podido montar la run");
            return;
        }
        try {
            final Random rnd = new Random(20260917L);
            for (int act = 1; act <= AscentRun.ACTS; act++) {
                if (!walkToBoss(run, rnd)) {
                    fail("cambio de acto: no se ha llegado al jefe del acto " + act);
                    return;
                }
                final AscentRun.Step paso = run.advance();
                if (act < AscentRun.ACTS) {
                    if (paso != AscentRun.Step.NEXT_ACT) {
                        fail("cambio de acto: ganado el jefe del acto " + act
                                + ", la run dice " + paso + " en vez de NEXT_ACT");
                        return;
                    }
                    if (run.getAct() != act + 1) {
                        fail("cambio de acto: se sigue en el acto " + run.getAct()
                                + " despues de pasar del " + act);
                        return;
                    }
                    // Lo que el jugador ve: que haya a donde ir. Sin esto, el
                    // contador podria subir y el mapa seguir siendo el
                    // callejon sin salida de antes.
                    if (run.available().isEmpty()) {
                        fail("cambio de acto: el mapa del acto " + run.getAct()
                                + " no tiene ni un nodo al que entrar");
                        return;
                    }
                    if (run.getCleared() != 0) {
                        fail("cambio de acto: el acto " + run.getAct() + " empieza con "
                                + run.getCleared() + " nodos ya resueltos");
                        return;
                    }
                } else {
                    if (paso != AscentRun.Step.RUN_COMPLETED) {
                        fail("cambio de acto: ganado el jefe del ultimo acto, la run dice "
                                + paso + " en vez de RUN_COMPLETED");
                        return;
                    }
                    if (!run.isCompleted()) {
                        fail("cambio de acto: el jefe del acto " + AscentRun.ACTS
                                + " ha caido y la run no se da por ganada");
                        return;
                    }
                }
            }
            ok("cambio de acto: ganar el jefe lleva al acto siguiente y el ultimo gana la run,"
                    + " sin llamar a nextAct()");
        } finally {
            run.discard();
        }
    }

    /**
     * <b>Que el router SIGA llamando a {@code advance()}.</b>
     *
     * <p>Esto no comprueba un comportamiento: comprueba un <b>cable</b>, y hace
     * falta justo por como se colo el fallo. {@link #elActoPasaSolo()} demuestra
     * que la run sabe pasar de acto, pero eso ya era cierto ANTES del arreglo —
     * {@code nextAct()} funcionaba perfectamente. Lo que no habia era quien lo
     * llamara. O sea que un comprobador que solo mire la logica del modo vuelve
     * a pasar en verde el dia que alguien quite la llamada de
     * {@code NeoAppAscent.showMap}, que es exactamente el fallo que se acaba de
     * arreglar.
     *
     * <p>Y no se puede comprobar jugando: {@code showMap} pinta una pantalla de
     * JavaFX, y esta bateria corre sin ventana. Asi que se mira el
     * <b>bytecode</b>, que es donde el nombre del metodo llamado queda escrito
     * en el pozo de constantes. Mismo espiritu que {@code adventurecheck}, que
     * vigila con un hash que las copias de clases de Forge no se queden atras.
     *
     * <p>Es una red basta —dice que se nombra, no que se llame en el sitio
     * bueno— pero caza lo unico que hay que cazar aqui: que el router se quede
     * <b>sin</b> el cambio de acto y nadie se entere hasta que un jugador gane
     * un acto 1 y se quede encerrado en el mapa.
     */
    private static void elRouterLoLlama() {
        final String clase = "/forge/neo/NeoAppAscent.class";
        final byte[] bytes;
        try (java.io.InputStream in = AscentCheck.class.getResourceAsStream(clase)) {
            if (in == null) {
                fail("cableado: no se encuentra " + clase + " en el classpath");
                return;
            }
            bytes = in.readAllBytes();
        } catch (final java.io.IOException e) {
            fail("cableado: no se ha podido leer " + clase + ": " + e);
            return;
        }
        // El pozo de constantes guarda en texto plano el nombre de cada metodo
        // llamado y el de la clase donde vive.
        final String pool = new String(bytes, java.nio.charset.StandardCharsets.ISO_8859_1);
        if (!pool.contains("forge/neo/ascent/AscentRun")) {
            fail("cableado: NeoAppAscent ni siquiera nombra a AscentRun");
            return;
        }
        if (!pool.contains("advance")) {
            fail("cableado: NeoAppAscent NO llama a AscentRun.advance() —"
                    + " ganar un jefe deja el mapa sin salida y la run no se puede ganar");
            return;
        }
        ok("cableado: el router llama a advance() al volver de un nodo");
    }

    /**
     * <b>El suelo: ningun combate empieza por debajo de la mitad del maximo.</b>
     *
     * <p>Se mira donde importa, no solo en {@code fightLife()}: en el
     * {@code Plan} que monta la partida, que es lo que acaba en
     * {@code setStartingLife}. Y se exigen las dos mitades del contrato — que
     * el duelo EMPIECE en el suelo y que la vida de la run NO se toque hasta
     * que el duelo acabe. Un suelo que se escribiera en la run se veria
     * igual en el duelo, pero haria que el mapa mintiera sobre lo que te han
     * hecho y que curarse en el descanso por debajo de la mitad fuera magia.
     */
    private static void sueloDeCombate() {
        for (final AscentRun.Mode mode : AscentRun.Mode.values()) {
            final AscentRun run = demoRun(mode);
            if (run == null) {
                fail("suelo (" + mode + "): no se ha podido montar la run");
                continue;
            }
            try {
                final int max = run.getMaxLife();
                final int suelo = (max + 1) / 2;
                final AscentNode combate = firstOfKind(run, AscentNode.Kind.COMBAT);
                if (combate == null) {
                    fail("suelo (" + mode + "): el mapa no tiene ni un combate");
                    continue;
                }

                run.recordLife(1);
                final int planBajo = AscentBattle.plan(run, combate).yourLife;
                final boolean runIntacta = run.getLife() == 1;

                final int alto = max - 1;
                run.recordLife(alto);
                final int planAlto = AscentBattle.plan(run, combate).yourLife;

                if (planBajo == suelo && runIntacta && planAlto == alto) {
                    ok("suelo (" + mode + "): con 1 vida el duelo empieza con " + suelo + " de "
                            + max + ", con " + alto + " empieza con " + alto
                            + ", y la vida de la run no se toca");
                } else {
                    fail("suelo (" + mode + "): con 1 vida el duelo empieza con " + planBajo
                            + " (deberia " + suelo + "), la run " + (runIntacta ? "intacta" : "TOCADA")
                            + ", con " + alto + " empieza con " + planAlto);
                }
            } finally {
                run.discard();
            }
        }
    }

    /**
     * <b>Que cada nivel de Ascension diga lo que hace.</b>
     *
     * <p>Desde el 19-09-2026 la pantalla de montar la run lista lo que estara
     * activo y el resumen dice que trae el nivel recien desbloqueado. Si falta
     * la frase de uno, {@code NeoText} devuelve <b>la clave pelada</b>: en
     * pantalla sale "ascent.ascension.7" y queda como un fallo del juego.
     *
     * <p>Se miran las dos direcciones. Que no falte ninguna de las diez, y que
     * no sobre una once: una frase de mas no se ve en ningun sitio —nadie la
     * pinta— pero significa que alguien quito un nivel y se dejo el texto, o
     * que creyo anyadir uno y no lo hizo.
     *
     * <p>⚠️ Lo que esto <b>no</b> puede comprobar es que la frase diga la
     * verdad: el efecto vive repartido por seis clases y nada lo ata al texto.
     * Ver {@link AscentUnlocks#effectKey(int)}.
     */
    private static void nivelesExplicados() {
        final List<Integer> mudos = new ArrayList<>();
        for (int i = 1; i <= AscentUnlocks.MAX; i++) {
            final String key = AscentUnlocks.effectKey(i);
            final String text = NeoText.get(key);
            if (text == null || text.isBlank() || text.equals(key)) {
                mudos.add(i);
            }
        }
        final String sobrante = "ascent.ascension." + (AscentUnlocks.MAX + 1);
        final boolean sobra = !sobrante.equals(NeoText.get(sobrante));

        if (mudos.isEmpty() && !sobra) {
            ok("ascension: los " + AscentUnlocks.MAX + " niveles dicen que endurecen");
        } else if (!mudos.isEmpty()) {
            fail("ascension: sin texto los niveles " + mudos
                    + " — en pantalla saldria la clave pelada");
        } else {
            fail("ascension: hay texto para el nivel " + (AscentUnlocks.MAX + 1)
                    + ", que no existe: o falta el nivel o sobra la frase");
        }

        // Y que lo acumulado sea acumulado de verdad: el nivel N trae N cosas.
        // Si esto deja de cumplirse es que los niveles han dejado de apilarse,
        // y entonces la pantalla de montar esta mintiendo sobre lo que ofrece.
        final int cuantas = AscentUnlocks.effectKeysUpTo(AscentUnlocks.MAX).size();
        if (cuantas == AscentUnlocks.MAX) {
            ok("ascension: al nivel " + AscentUnlocks.MAX + " se listan las "
                    + cuantas + " reglas que estaran activas");
        } else {
            fail("ascension: al nivel " + AscentUnlocks.MAX + " se listan " + cuantas
                    + " reglas y tendrian que ser " + AscentUnlocks.MAX);
        }
    }

    /**
     * <b>La veta cambia basicas por tierras buenas, y no toca el tamanyo del
     * mazo.</b>
     *
     * <p>Que el evento exista, tenga textos y este detras de su hito ya lo
     * miran las pruebas de arriba — y eso pasaria en verde con un efecto que no
     * hiciera nada, que es el fallo clasico de este modo. Aqui se mira lo
     * unico que importa: que despues de excavar haya <b>menos basicas</b>,
     * <b>mas tierras buenas</b> y <b>las mismas cartas</b>. Lo ultimo no es un
     * detalle: el tamanyo del mazo es una invariante que da por sentada el
     * resto del modo, y un evento que lo engorde se nota tres nodos despues
     * sin que nada falle.
     */
    private static void laVeta() {
        final List<String> bloqueados = new ArrayList<>();
        int funciona = 0;
        for (final AscentRun.Mode mode : AscentRun.Mode.values()) {
            final AscentRun run = demoRun(mode);
            if (run == null) {
                fail("veta (" + mode + "): no se ha podido montar la run");
                continue;
            }
            try {
                final AscentEvent veta = AscentEvent.byId("vein");
                if (veta == null) {
                    fail("veta: el evento no esta en el catalogo");
                    return;
                }
                final AscentEvent.Choice excavar = veta.getChoices().get(0);
                // Un mazo MONOCOLOR en el acto 1 no tiene ninguna tierra buena
                // que ofrecer: una dual pide dos colores tuyos y las raras no
                // entran hasta el acto 2. Eso no es un fallo — el evento lo
                // dice y deja salir — pero significa que la prueba tiene que
                // buscar el acto donde el evento SI hace algo, en vez de dar
                // por hecho el primero.
                int acto = 1;
                while (!excavar.isAvailable(run) && acto < AscentRun.ACTS) {
                    run.nextAct();
                    acto++;
                }
                if (!excavar.isAvailable(run)) {
                    bloqueados.add(mode.toString());
                    continue;
                }

                final Deck antes = AscentDecks.load(run);
                if (antes == null) {
                    fail("veta (" + mode + "): la run no tiene mazo");
                    continue;
                }
                final int cartasAntes = antes.getMain().countAll();
                final int basicasAntes = basicas(antes);
                final int buenasAntes = tierrasBuenas(antes);

                excavar.apply(run, new Random(11));

                final Deck luego = AscentDecks.load(run);
                final int cartasLuego = luego == null ? -1 : luego.getMain().countAll();
                final int basicasLuego = luego == null ? -1 : basicas(luego);
                final int buenasLuego = luego == null ? -1 : tierrasBuenas(luego);

                if (basicasLuego < basicasAntes && buenasLuego > buenasAntes
                        && cartasLuego == cartasAntes) {
                    funciona++;
                    ok("veta (" + mode + ", acto " + acto + "): cambia basicas por tierras buenas ("
                            + basicasAntes + " -> " + basicasLuego + " basicas, " + buenasAntes
                            + " -> " + buenasLuego + " buenas) sin cambiar el tamanyo del mazo ("
                            + cartasAntes + ")");
                } else {
                    fail("veta (" + mode + "): basicas " + basicasAntes + " -> " + basicasLuego
                            + ", buenas " + buenasAntes + " -> " + buenasLuego
                            + ", cartas " + cartasAntes + " -> " + cartasLuego);
                }
            } finally {
                run.discard();
            }
        }
        if (funciona == 0) {
            fail("veta: no hace nada en ningun modo ni en ningun acto — el desbloqueo de"
                    + " Ascension 6 abriria un nodo vacio");
        } else if (!bloqueados.isEmpty()) {
            ok("veta: bloqueada en " + bloqueados + " (mazo sin dos colores y sin raras),"
                    + " y lo dice en vez de hacer nada");
        }
    }

    /** Cuantas basicas hay en el mazo, contando copias. */
    private static int basicas(final Deck deck) {
        int n = 0;
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            if (e.getKey().getRules() != null && e.getKey().getRules().getType().isBasicLand()) {
                n += e.getValue();
            }
        }
        return n;
    }

    /** Y cuantas tierras que NO son basicas, que es lo que la veta mete. */
    private static int tierrasBuenas(final Deck deck) {
        int n = 0;
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            final PaperCard c = e.getKey();
            if (c.getRules() != null && c.getRules().getType().isLand()
                    && !c.getRules().getType().isBasicLand()) {
                n += e.getValue();
            }
        }
        return n;
    }

    /** Camina el mapa hasta tumbar al jefe del acto en curso. */
    private static boolean walkToBoss(final AscentRun run, final Random rnd) {
        int vueltas = 0;
        while (!run.actCleared()) {
            if (++vueltas > AscentMap.ROWS * AscentMap.COLS) {
                return false;
            }
            final List<AscentNode> opciones = run.available();
            if (opciones.isEmpty() || !run.clear(opciones.get(rnd.nextInt(opciones.size())))) {
                return false;
            }
        }
        return true;
    }

    // ------------------------------------------------------------------
    //  3. Los premios
    // ------------------------------------------------------------------

    /**
     * Que lo que da un nodo se pueda jugar, no se repita y no se pueda repetir
     * la tirada saliendo del juego.
     */
    private static void premios() {
        for (final AscentRun.Mode mode : AscentRun.Mode.values()) {
            final AscentRun run = demoRun(mode);
            if (run == null) {
                fail("premios (" + mode + "): no se ha podido montar la run");
                continue;
            }
            try {
                final AscentNode node = firstOfKind(run, AscentNode.Kind.COMBAT);
                if (node == null) {
                    fail("premios (" + mode + "): el mapa no tiene combates");
                    continue;
                }
                final AscentRewards.Reward r = AscentRewards.of(run, node);
                final int esperadas = AscentRewards.choices(mode);
                if (r.cards.size() == esperadas && r.picks == AscentRun.cardBatch(mode)) {
                    ok("premios (" + mode + "): eliges " + r.picks + " de " + esperadas
                            + " cartas, y " + r.credits + " creditos");
                } else {
                    fail("premios (" + mode + "): " + r.cards.size() + " cartas ofrecidas y "
                            + r.picks + " elecciones; se esperaban " + esperadas + " y "
                            + AscentRun.cardBatch(mode));
                }

                // El mismo nodo, otra vez: tiene que dar EXACTAMENTE lo mismo.
                // Si no, salir del juego antes de elegir y volver seria tirar
                // los dados hasta que salga la carta que quieres.
                final AscentRewards.Reward otra = AscentRewards.of(run, node);
                if (sameCards(r.cards, otra.cards) && r.credits == otra.credits) {
                    ok("premios (" + mode + "): el premio de un nodo no cambia al volver a mirarlo");
                } else {
                    fail("premios (" + mode + "): el premio se sortea cada vez que se mira");
                }

                // Y que se puedan jugar: en Commander es una REGLA (identidad
                // del comandante) y una carta fuera de ella no cabe en el mazo.
                final forge.card.ColorSet colores = AscentRewards.colorsOf(run);
                final List<String> fuera = new ArrayList<>();
                for (final PaperCard c : r.cards) {
                    if (!c.getRules().getColorIdentity().hasNoColorsExcept(colores)) {
                        fuera.add(c.getName());
                    }
                }
                if (fuera.isEmpty()) {
                    ok("premios (" + mode + "): las " + r.cards.size()
                            + " cartas caben en el mazo (" + colores + ")");
                } else {
                    fail("premios (" + mode + "): cartas que no se pueden jugar: " + fuera);
                }

                // Y que la elegida entre en el mazo de verdad, en el disco.
                if (!r.cards.isEmpty()) {
                    final int antes = AscentDecks.load(run).getMain().countAll();
                    AscentRewards.take(run, r.cards.get(0));
                    final int despues = AscentDecks.load(run).getMain().countAll();
                    if (despues == antes + 1) {
                        ok("premios (" + mode + "): la carta elegida entra en el mazo guardado ("
                                + antes + " -> " + despues + ")");
                    } else {
                        fail("premios (" + mode + "): el mazo sigue con " + despues
                                + " cartas despues de coger una");
                    }
                }

                // La reliquia de una elite, y que no se repita una que ya llevas.
                //
                // ⚠️ Si el mapa de esta run no trae elite, esto NO se puede
                // saltar en silencio: el numero de comprobaciones bailaria de
                // una corrida a otra y un dia faltaria esta sin que nadie lo
                // notara. Se buscan actos hasta encontrar una.
                AscentNode elite = firstOfKind(run, AscentNode.Kind.ELITE);
                while (elite == null && run.nextAct()) {
                    elite = firstOfKind(run, AscentNode.Kind.ELITE);
                }
                if (elite == null) {
                    fail("premios (" + mode + "): ningun acto de esta run trae una elite,"
                            + " asi que su reliquia se queda sin comprobar");
                } else {
                    final AscentRewards.Reward pe = AscentRewards.of(run, elite);
                    if (pe.singleRelic() == null) {
                        fail("premios (" + mode + "): una elite no ha dado reliquia");
                    } else {
                        run.addRelic(pe.singleRelic());
                        boolean repetida = false;
                        for (int i = 0; i < 20; i++) {
                            final AscentRelic otraR = AscentRewards.relic(run,
                                    AscentRelic.Rarity.COMMON, new Random(i));
                            if (otraR != null && otraR.getId().equals(pe.singleRelic().getId())) {
                                repetida = true;
                                break;
                            }
                        }
                        if (repetida) {
                            fail("premios (" + mode + "): se ofrece otra vez una reliquia"
                                    + " que ya llevas (" + pe.singleRelic().getCardName() + ")");
                        } else {
                            ok("premios (" + mode + "): la elite da reliquia ("
                                    + pe.singleRelic().getCardName() + ") y no se repite despues");
                        }
                    }
                }
            } finally {
                run.discard();
            }
        }
    }

    /**
     * Que se puedan meter <b>tierras</b> en el mazo, y que ensanchen tus
     * colores en Estandar pero no en Commander.
     *
     * <h2>Por que hace falta comprobarlo</h2>
     *
     * <p>Reportado jugando (05-09-2026): el mazo crece nodo a nodo con hechizos
     * y la base de mana no crece nunca, asi que se empieza con 12 tierras de 30
     * y se acaba con 12 de 40. La forma de arreglarlo es cambiar la carta del
     * premio por tierras ({@code AscentRewards.takeLands}).
     *
     * <p>Y lo segundo es lo que <b>no puede fallar en silencio</b>: en Estandar
     * meter una Isla tiene que abrirte las cartas azules — es la mitad del
     * valor de la opcion, y decidido con el jugador — pero en <b>Commander no
     * puede pasar</b>, porque los colores los manda la identidad del comandante
     * y una carta fuera de ella deja el mazo <b>ilegal</b>: el motor lo
     * rechazaria al empezar el nodo siguiente, o sea una run perdida por una
     * eleccion que el juego te ofrecio.
     */
    private static void tierrasEnElPremio() {
        for (final AscentRun.Mode mode : AscentRun.Mode.values()) {
            final AscentRun run = demoRunSinCincoColores(mode);
            if (run == null) {
                fail("tierras (" + mode + "): no se ha podido montar la run");
                continue;
            }
            try {
                final List<PaperCard> basicas = AscentRewards.basicLandsFor(run);
                final forge.card.ColorSet colores = AscentRewards.colorsOf(run);
                elMontonDeTierras(run, mode, colores);
                if (basicas.isEmpty()) {
                    fail("tierras (" + mode + "): no se ofrece ni una basica, asi que"
                            + " la base de mana no se puede arreglar en toda la run");
                    continue;
                }
                // Todas tienen que ser jugables: una basica de un color que el
                // mazo no juega es una carta muerta, y en Commander es ilegal.
                final List<String> fuera = new ArrayList<>();
                for (final PaperCard b : basicas) {
                    if (!b.getRules().getType().isBasicLand()
                            || !b.getRules().getColorIdentity().hasNoColorsExcept(colores)) {
                        fuera.add(b.getName());
                    }
                }
                if (fuera.isEmpty()) {
                    ok("tierras (" + mode + "): se ofrecen " + basicas.size()
                            + " basicas y todas son de tus colores (" + colores + ")");
                } else {
                    fail("tierras (" + mode + "): se ofrecen basicas que no puedes jugar: "
                            + fuera);
                }

                // Y que entren en el mazo de verdad, en el disco, de dos en dos.
                final int antes = AscentDecks.load(run).getMain().countAll();
                AscentRewards.takeLands(run, basicas.get(0));
                final int despues = AscentDecks.load(run).getMain().countAll();
                if (despues == antes + AscentRewards.LANDS_INSTEAD) {
                    ok("tierras (" + mode + "): coger la tierra del premio mete "
                            + AscentRewards.LANDS_INSTEAD + " en el mazo guardado ("
                            + antes + " -> " + despues + "); no cuesta ninguna de tus"
                            + " elecciones de carta");
                } else {
                    fail("tierras (" + mode + "): el mazo ha pasado de " + antes + " a "
                            + despues + " cartas, y deberian ser "
                            + AscentRewards.LANDS_INSTEAD + " mas");
                }

                // Lo que separa los dos modos: meter una basica de OTRO color.
                final PaperCard ajena = offColourBasic(colores);
                if (ajena == null) {
                    fail("tierras (" + mode + "): ni tras varios intentos sale un mazo"
                            + " de menos de cinco colores, asi que no se puede comprobar"
                            + " si ensancha");
                    continue;
                }
                AscentRewards.takeLands(run, ajena);
                final forge.card.ColorSet ahora = AscentRewards.colorsOf(run);
                final boolean ensancha = !ahora.hasNoColorsExcept(colores);
                if (mode == AscentRun.Mode.STANDARD && ensancha) {
                    ok("tierras (STANDARD): meter " + ajena.getName()
                            + " ensancha tus colores (" + colores + " -> " + ahora
                            + "), asi que ya te ofreceran cartas de ese color");
                } else if (mode == AscentRun.Mode.STANDARD) {
                    fail("tierras (STANDARD): meter " + ajena.getName() + " NO ensancha"
                            + " los colores (" + colores + "); el premio seguira dando"
                            + " solo los de salida y la tierra no sirve de nada");
                } else if (!ensancha) {
                    ok("tierras (COMMANDER): meter " + ajena.getName() + " NO cambia tus"
                            + " colores (" + ahora + "): los manda el comandante, y una"
                            + " carta fuera de su identidad dejaria el mazo ilegal");
                } else {
                    fail("tierras (COMMANDER): meter " + ajena.getName() + " ha ensanchado"
                            + " los colores a " + ahora + "; el premio ofreceria cartas"
                            + " fuera de la identidad del comandante y el mazo seria ilegal");
                }
            } finally {
                run.discard();
            }
        }
    }

    /**
     * Que el premio ensenye <b>tierras de verdad</b>, no solo basicas, y que
     * sean tantas como cosas te puedes llevar.
     *
     * <h2>Que se vigila, y por que no se ve jugando</h2>
     *
     * <p>El premio es un solo monton: {@code choices} conjuros <b>mas</b>
     * {@code cardBatch} tierras, y eliges {@code picks} de todo ello — <i>"seis
     * conjuros y dos tierras, y eliges dos"</i>, que pueden ser una dual y una
     * criatura. Tres cosas se pueden romper sin dar ningun error:
     *
     * <ul>
     *   <li><b>Que las tierras buenas no salgan nunca.</b> Un premio con solo
     *       basicas funciona perfectamente; solo es peor, y hacen falta varias
     *       runs para sospecharlo.
     *   <li><b>Que salgan mas segun subes.</b> Es lo que se pidio, y es una
     *       probabilidad: se mide sobre muchos nodos, no sobre uno.
     *   <li><b>El singleton de Commander.</b> Dos copias de una dual van
     *       contra el formato, y lo decidiria una opcion que el propio juego te
     *       ofrecio (sin la casilla de copias).
     * </ul>
     */
    private static void elMontonDeTierras(final AscentRun run, final AscentRun.Mode mode,
                                          final forge.card.ColorSet colores) {
        final int slots = run.cardBatch();
        // Cuantas opciones distintas puede llegar a haber sin contar las
        // tierras buenas: una por color del mazo.
        final int posibles = AscentRewards.basicLandsFor(run).size();
        int nodos = 0;
        int conBuena = 0;
        int malCount = 0;
        int fuera = 0;
        int copiasMal = 0;
        final int[] buenasPorActo = new int[AscentRun.ACTS];
        final int[] huecosPorActo = new int[AscentRun.ACTS];
        for (int act = 1; act <= AscentRun.ACTS; act++) {
            // ⚠️ UN solo Random para los cuarenta nodos, no uno por nodo.
            //
            // Con `new Random(act * 1000 + i)` dentro del bucle, lo que se pide
            // es el PRIMER double de semillas consecutivas — y eso en Java esta
            // sesgadisimo (es la misma trampa que midio "cara 60 de 60" en la
            // apuesta del tahur, el plan de Ascenso). La primera version de esta
            // sonda dio 0 tierras buenas de 120 en Estandar, donde solo hay un
            // hueco por nodo y por tanto solo se miraba ese primer valor. En la
            // partida de verdad no pasa: para cuando `of()` llega a las
            // tierras, el sorteo de las cartas y los creditos ya ha consumido
            // media docena de tiradas.
            final Random rnd = new Random(act * 7919L);
            for (int i = 0; i < 40; i++) {
                final List<PaperCard> lands = AscentRewards.landsFor(run, act, rnd);
                nodos++;
                // ⚠️ NO se exige siempre `slots`. Un mazo MONOCOLOR en el acto 1
                // tiene una sola opcion de tierra que exista: su basica — una
                // dual necesita dos colores, y las raras no entran hasta el
                // acto 2. Ofrecer una ahi es lo correcto; repetir la misma
                // Montanya en los dos huecos seria ofrecer dos veces lo mismo.
                //
                // Lo que si se exige, y es lo que importa: nunca cero, nunca
                // mas de las que te puedes llevar, y los dos huecos llenos en
                // cuanto el mazo tenga colores para llenarlos.
                if (lands.size() < 1 || lands.size() > slots
                        || (posibles >= slots && lands.size() != slots)) {
                    malCount++;
                }
                huecosPorActo[act - 1] += lands.size();
                boolean buena = false;
                final java.util.Set<String> vistas = new HashSet<>();
                for (final PaperCard l : lands) {
                    if (!l.getRules().getType().isLand()
                            || !l.getRules().getColorIdentity().hasNoColorsExcept(colores)
                            || !vistas.add(l.getName())) {
                        fuera++;
                    }
                    if (!l.getRules().getType().isBasicLand()) {
                        buena = true;
                        buenasPorActo[act - 1]++;
                        // ⚠️ En Commander una no basica es de UNA copia (sin la
                        // casilla de copias). Lo contesta el motor, no nosotros.
                        if (mode == AscentRun.Mode.COMMANDER
                                && AscentRewards.copiesOf(run, l) > 1) {
                            copiasMal++;
                        }
                    }
                }
                if (buena) {
                    conBuena++;
                }
            }
        }

        if (malCount == 0) {
            ok("monton (" + mode + "): cada nodo ofrece hasta " + slots + " tierra(s) — o sea "
                    + AscentRewards.choices(mode) + " conjuros + " + slots
                    + " tierras y eliges " + slots + " de todo el monton"
                    + (posibles >= slots ? ""
                    : " (este mazo es de " + posibles + " color(es), asi que en el acto 1"
                    + " puede quedarse en una: no hay mas tierras que existan)"));
        } else {
            fail("monton (" + mode + "): " + malCount + " de " + nodos + " nodos han ofrecido"
                    + " un numero de tierras que no toca (hasta " + slots + ", y "
                    + slots + " exactas con " + posibles + " colores en el mazo)");
        }
        if (fuera == 0) {
            ok("monton (" + mode + "): ninguna tierra ofrecida se sale de " + colores
                    + " ni se repite dentro del mismo nodo");
        } else {
            fail("monton (" + mode + "): " + fuera + " tierras ofrecidas fuera de " + colores
                    + " o repetidas");
        }
        if (conBuena > 0) {
            ok(String.format(Locale.ROOT, "monton (%s): salen duales/triples y monocolores buenas"
                    + " en el %.0f%% de los nodos, no solo basicas", mode,
                    100.0 * conBuena / nodos));
        } else {
            fail("monton (" + mode + "): en " + nodos + " nodos no ha salido ni una tierra que"
                    + " no fuera basica; una base de mana no se arregla solo con basicas");
        }
        // Y que suba: el acto 3 tiene que traer mas que el 1.
        if (buenasPorActo[2] > buenasPorActo[0]) {
            ok("monton (" + mode + "): y son mas comunes segun subes — " + buenasPorActo[0]
                    + " en el acto 1, " + buenasPorActo[1] + " en el 2, " + buenasPorActo[2]
                    + " en el 3 (de " + huecosPorActo[0] + " huecos por acto)");
        } else {
            fail("monton (" + mode + "): las tierras buenas NO se hacen mas comunes al subir ("
                    + buenasPorActo[0] + " / " + buenasPorActo[1] + " / " + buenasPorActo[2] + ")");
        }
        if (mode != AscentRun.Mode.COMMANDER) {
            return;
        }
        if (copiasMal == 0) {
            ok("monton (COMMANDER): ninguna tierra no basica entraria por duplicado — el"
                    + " formato es de una copia");
        } else {
            fail("monton (COMMANDER): " + copiasMal + " tierras no basicas entrarian con 2"
                    + " copias, y el formato es de una");
        }
    }

    /**
     * Como {@link #demoRun}, pero con un mazo que <b>no</b> juegue los cinco
     * colores.
     *
     * <p>El mazo de salida sale al azar, y de vez en cuando cae uno de cinco
     * colores (un comandante WUBRG, o un Estandar que los junta todos). Con
     * ese mazo no hay basica "de otro color" que meter, y la mitad de
     * {@link #tierrasEnElPremio} — si la tierra ensancha o no tus colores —
     * no tiene nada que probar. Eso ponia la bateria en rojo por pura suerte
     * (24-09-2026: 152 bien / 1 mal, y a la siguiente 153 / 0).
     *
     * <p>Asi que se vuelve a tirar, con otra run entera, hasta que salga uno
     * con algun color libre. Si tras {@code INTENTOS} siguen saliendo todos
     * de cinco, se devuelve el ultimo igualmente y la prueba falla con su
     * mensaje: eso ya no es mala suerte, es que el generador se ha torcido.
     */
    private static AscentRun demoRunSinCincoColores(final AscentRun.Mode mode) {
        final int intentos = 20;
        AscentRun run = null;
        for (int i = 0; i < intentos; i++) {
            if (run != null) {
                run.discard();
            }
            run = demoRun(mode);
            if (run == null || offColourBasic(AscentRewards.colorsOf(run)) != null) {
                return run;
            }
        }
        System.out.println("  [aviso] tierras (" + mode + "): " + intentos
                + " mazos seguidos de cinco colores");
        return run;
    }

    /** Una basica de un color que el mazo NO juega, para la prueba de arriba. */
    private static PaperCard offColourBasic(final forge.card.ColorSet colores) {
        for (int i = 0; i < forge.card.MagicColor.WUBRG.length; i++) {
            if (colores.hasAnyColor(forge.card.MagicColor.WUBRG[i])) {
                continue;
            }
            final PaperCard b = FModel.getMagicDb().getCommonCards()
                    .getCard(forge.card.MagicColor.Constant.BASIC_LANDS.get(i));
            if (b != null) {
                return b;
            }
        }
        return null;
    }

    /**
     * Que en Commander <b>todo lo que va de cartas vaya por dos</b>.
     *
     * <h2>Por que</h2>
     *
     * <p>El mazo de Commander es de 60 (§24.1) y eso, solo, hacia peor el
     * bucle: una carta de premio dentro de sesenta no se nota como dentro de
     * veinte. Decision del autor (05-09-2026): si el mazo es el doble, lo que se
     * mueve tiene que ser el doble — <b>2 de 6</b> en el premio y <b>dos</b> al
     * quitar, en el descanso y en la tienda.
     *
     * <h2>Y lo que se vigila de verdad</h2>
     *
     * <p>Que la <b>proporcion</b> siga siendo 1 de 3. Doblar solo lo que te
     * llevas sin doblar lo ofrecido daria 2 de 3, y eso no es elegir: es
     * descartar. Y que la tienda <b>cobre una sola vez</b> por las dos: cobrar
     * por carta dejaria el precio del mostrador mintiendo (principio 1).
     */
    private static void elDobleEnCommander() {
        final int estandar = AscentRun.cardBatch(AscentRun.Mode.STANDARD);
        final int commander = AscentRun.cardBatch(AscentRun.Mode.COMMANDER);
        if (estandar == 1 && commander == 2) {
            ok("doble: en Commander se mueven " + commander + " cartas de golpe, en Estandar "
                    + estandar);
        } else {
            fail("doble: la tanda de cartas es " + estandar + " en Estandar y " + commander
                    + " en Commander; se esperaba 1 y 2");
        }

        final int ofreceE = AscentRewards.choices(AscentRun.Mode.STANDARD);
        final int ofreceC = AscentRewards.choices(AscentRun.Mode.COMMANDER);
        if (ofreceE == AscentRewards.CHOICES * estandar
                && ofreceC == AscentRewards.CHOICES * commander
                && ofreceC / commander == ofreceE / estandar) {
            ok("doble: se ofrecen " + ofreceE + " y " + ofreceC + " cartas, o sea la MISMA"
                    + " proporcion (1 de " + AscentRewards.CHOICES + ") hecha dos veces");
        } else {
            fail("doble: " + ofreceE + " y " + ofreceC + " cartas ofrecidas — la proporcion"
                    + " no se mantiene, y con 2 de 3 elegir es casi descartar");
        }

        // Y la tienda: dos quitadas por UN solo cobro.
        final AscentRun run = demoRun(AscentRun.Mode.COMMANDER);
        if (run == null) {
            fail("doble: no se ha podido montar la run de Commander");
            return;
        }
        try {
            AscentNode node = firstOfKind(run, AscentNode.Kind.SHOP);
            if (node == null) {
                node = run.map().boss();
            }
            final AscentShop.Item servicio = AscentShop.stock(run, node).stream()
                    .filter(i -> i.getKind() == AscentShop.Kind.REMOVE).findFirst().orElse(null);
            if (servicio == null) {
                fail("doble: el mostrador de Commander no trae el servicio de quitar carta");
                return;
            }
            if (servicio.getRemovals() != commander) {
                fail("doble: la tienda de Commander quita " + servicio.getRemovals()
                        + " cartas y deberian ser " + commander);
                return;
            }
            run.addCredits(servicio.getPrice() * 3);
            final int bolsa = run.getCredits();
            final Deck deck = AscentDecks.load(run);
            final int antes = size(deck);
            final List<PaperCard> orden = AscentDecks.sortedByCost(deck);
            final boolean una = AscentShop.removeCard(run, servicio, orden.get(0));
            final int trasUna = run.getCredits();
            final boolean dos = AscentShop.removeCard(run, servicio,
                    AscentDecks.sortedByCost(AscentDecks.load(run)).get(0));
            final int despues = size(AscentDecks.load(run));
            if (una && dos && despues == antes - commander
                    && trasUna == bolsa - servicio.getPrice()
                    && run.getCredits() == trasUna) {
                ok("doble: la tienda de Commander quita " + commander + " cartas (" + antes
                        + " -> " + despues + ") y cobra UNA vez (" + servicio.getPrice() + ")");
            } else {
                fail("doble: quitadas " + una + "/" + dos + ", mazo " + antes + " -> " + despues
                        + ", creditos " + bolsa + " -> " + trasUna + " -> " + run.getCredits());
            }
            // Y ya no queda nada que quitar: el servicio esta servido.
            if (servicio.isSold() && !AscentShop.removeCard(run, servicio,
                    AscentDecks.sortedByCost(AscentDecks.load(run)).get(0))) {
                ok("doble: agotadas las dos, el servicio no quita una tercera gratis");
            } else {
                fail("doble: el servicio de quitar sigue quitando despues de sus " + commander);
            }
        } finally {
            run.discard();
        }
    }

    /**
     * Que a la IA <b>no</b> le toquen reliquias que le llenan la mano.
     *
     * <h2>Por que, y por que no se ve jugando</h2>
     *
     * <p>Una reliquia que hace robar es un premio estupendo para ti y un
     * problema en el asiento de la IA — no por potencia, por <b>tiempo</b>:
     * Forge evalua cada carta jugable en cada prioridad, asi que tres cartas de
     * mas en su mano son muchas mas ramas cada turno.
     *
     * <p><b>Medido</b> el 05-09-2026 con {@code -Dneo.ai.relics} sobre partidas
     * de 70 segundos: 17-18 turnos sin reliquias, <b>12-13</b> con
     * <i>Hourglass of Kings</i>. La mitad de ritmo, que jugando es la espera
     * larga en el turno del rival que se reporto como <i>"la pelea contra el
     * boss se lagueaba"</i>.
     *
     * <p>Y no se ve: la partida <b>funciona</b>, solo va lenta, y quien juega
     * lo achaca a la interfaz. (No lo era: la mesa llena va a 63 fps y en 95
     * segundos de partida solo hay 7 frames por encima de 50 ms.)
     */
    private static void reliquiasQueLaIaPuedeLlevar() {
        final List<AscentRelic> roban = new ArrayList<>();
        for (final AscentRelic r : AscentRelics.all()) {
            if (AscentRelics.growsHand(r)) {
                roban.add(r);
            }
        }
        if (roban.isEmpty()) {
            fail("ia: ninguna reliquia del catalogo hace robar, asi que growsHand() no"
                    + " esta reconociendo nada — o ha cambiado el texto de los scripts");
            return;
        }
        ok("ia: " + roban.size() + " reliquias del catalogo llenan la mano y no van al rival "
                + roban);

        // Y que de verdad no salgan en el asiento de la IA, en muchos nodos.
        final java.util.Set<String> prohibidas = new HashSet<>();
        for (final AscentRelic r : roban) {
            final PaperCard c = AscentRelics.cardOf(r);
            if (c != null) {
                prohibidas.add(c.getName());
            }
        }
        // Y las MALDITAS (05-11-2026): un trato que eliges tu, no un premio
        // para el rival. Glass Wings es incolora y no roba, o sea que sin su
        // marca SI pasaria el filtro: es la que hace que esto mire algo.
        final List<String> malditas = new ArrayList<>();
        for (final AscentRelic r : AscentRelics.all()) {
            if (r.isCursed()) {
                malditas.add(r.getId());
                final PaperCard c = AscentRelics.cardOf(r);
                if (c != null) {
                    prohibidas.add(c.getName());
                }
            }
        }
        if (malditas.isEmpty()) {
            fail("ia: ninguna reliquia del catalogo esta marcada como maldita — o se ha perdido"
                    + " la marca (AscentRelics.addCursed)");
        } else {
            ok("ia: " + malditas.size() + " reliquias malditas, que tampoco van al rival "
                    + malditas);
        }
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("ia: no se ha podido montar la run de prueba");
            return;
        }
        try {
            int miradas = 0;
            final List<String> coladas = new ArrayList<>();
            for (int act = 1; act <= AscentRun.ACTS; act++) {
                for (final AscentNode n : todosLosNodos(run)) {
                    if (!AscentBattle.isBattle(n.getKind())) {
                        continue;
                    }
                    for (final PaperCard c : AscentBattle.plan(run, n).opponentRelics) {
                        miradas++;
                        if (prohibidas.contains(c.getName())) {
                            coladas.add(c.getName());
                        }
                    }
                }
                if (act < AscentRun.ACTS) {
                    run.nextAct();
                }
            }
            if (miradas == 0) {
                fail("ia: ningun nodo de tres actos ha dado reliquia al rival — o las elites"
                        + " y los jefes se han quedado sin ellas");
            } else if (coladas.isEmpty()) {
                ok("ia: en " + miradas + " reliquias repartidas al rival por tres actos no se"
                        + " ha colado ninguna de las que llenan la mano ni de las malditas");
            } else {
                fail("ia: se han colado " + coladas.size() + " reliquias de robar o malditas en"
                        + " el asiento del rival: " + coladas);
            }
            // Y que quede pozo de sobra: filtrar no puede dejar al jefe sin nada.
            if (AscentRelics.all().size() - roban.size() >= 20) {
                ok("ia: quedan " + (AscentRelics.all().size() - roban.size())
                        + " reliquias para el rival, de sobra para elites y jefes");
            } else {
                fail("ia: filtrar deja solo " + (AscentRelics.all().size() - roban.size())
                        + " reliquias para el rival; el jefe empezaria a repetir");
            }
        } finally {
            run.discard();
        }
    }

    /** Todos los nodos del mapa actual. */
    private static List<AscentNode> todosLosNodos(final AscentRun run) {
        final List<AscentNode> out = new ArrayList<>();
        for (int r = 0; r < AscentMap.ROWS; r++) {
            out.addAll(run.map().row(r));
        }
        return out;
    }

    /**
     * Que el premio <b>mejore de verdad</b> segun subes.
     *
     * <h2>Por que hace falta</h2>
     *
     * <p>Reportado jugando (05-09-2026): <i>"siento que practicamente en el
     * piso 1 hasta el boss no he mejorado apenas... en Isaac existe la chance de
     * que en la sala 1 te den un super item, aqui estamos dando cartas de
     * mierda"</i>. Y es lo mas dificil de ver desde dentro: un premio flojo
     * <b>funciona</b>. No revienta, no da error, solo hace que la run no se
     * sienta subir — y para notarlo hay que jugar varias.
     *
     * <p>Se mide sobre 300 cartas por altura, que es lo que hace falta para que
     * un 5% se distinga del ruido.
     */
    // ------------------------------------------------------------------
    //  El mazo va de algo, y los premios tambien
    // ------------------------------------------------------------------

    /**
     * Que la <b>sinergia</b> con el comandante se note, medida.
     *
     * <p>Lo de "ahora el mazo pega con el comandante" es una frase. Debajo hay
     * un booleano ({@code isCardGen}) y una matriz que puede no estar: si el
     * {@code .dat} faltara del paquete, o Forge le cambiara el nombre al
     * formato, <b>todo seguiria funcionando</b> y los mazos volverian a ser 99
     * cartas del color sin que saltara ni un error. Eso es justo lo que esta
     * sonda existe para cazar.
     *
     * <p>Se mide contra un <b>control</b>: el mismo comandante con el generador
     * de antes. Sin control, "el 40% de las cartas pegan" no dice nada — podria
     * ser lo que sale por casualidad al coger cartas de su color.
     */
    private static void sinergia() {
        // 1. La matriz esta y conoce gente.
        PaperCard conocido = null;
        int cuantos = 0;
        int mejor = 0;
        for (final PaperCard c : AscentSeedDeck.commanderPool()) {
            final int size = AscentSynergy.poolOf(c).size();
            if (size > 0) {
                cuantos++;
                if (size > mejor) {
                    mejor = size;
                    conocido = c;
                }
            }
        }
        if (conocido == null) {
            fail("sinergia: la matriz de Forge no conoce NI UN comandante — falta"
                    + " res/deckgendecks/Commander.dat o no ha cargado; los mazos y los"
                    + " premios han vuelto a ser cartas sueltas del color");
            return;
        }
        ok("sinergia: la matriz conoce " + cuantos + " comandantes (el mas documentado es "
                + conocido.getName() + ", con " + mejor + " cartas)");

        // 2. El mazo de salida sale de ese pozo mucho mas que por casualidad.
        final java.util.Set<String> pozo = AscentSynergy.namesFor(List.of(conocido));
        // Con pareja de mando el mazo es de LOS DOS: contando solo lo del primero,
        // Akiri bailaba entre el 39% y el 69% segun con quien le tocara.
        final Deck suMazo = AscentSeedDeck.generate(
                AscentRun.Mode.COMMANDER, conocido, "prueba-sinergia");
        final double mio = cuota(suMazo.getMain(), AscentSynergy.namesFor(suMazo.getCommanders()));
        double control = 0;
        try {
            control = cuota(forge.deck.DeckgenUtil.generateRandomCommanderDeck(
                    conocido, forge.deck.DeckFormat.Commander, false, false, 2).getMain(), pozo);
        } catch (final RuntimeException e) {
            fail("sinergia: no se ha podido montar el mazo de control: " + e);
            return;
        }
        if (mio > control + 0.15) {
            ok(String.format(Locale.ROOT, "sinergia: el mazo de salida es %.0f%% cartas de su"
                    + " comandante, contra %.0f%% del generador de antes", 100 * mio, 100 * control));
        } else {
            fail(String.format(Locale.ROOT, "sinergia: el mazo de salida (%.0f%%) no se separa"
                    + " del generador por color (%.0f%%) — isCardGen no esta haciendo nada",
                    100 * mio, 100 * control));
        }

        // 3. Y el recorte no se ha comido los remates. Cinco comandantes DISTINTOS,
        //    los mejor documentados que de verdad tienen cartas caras que conservar.
        //    Antes eran cinco mazos del mismo, el mas documentado, y con los datos
        //    de Forge del 19-12-2026 (#13407) ese paso a ser Akiri, que casi no las
        //    tiene: salia rojo sin que el recorte hubiera cambiado.
        final List<PaperCard> conocidos = new ArrayList<>(AscentSeedDeck.commanderPool());
        conocidos.sort(java.util.Comparator.comparingInt(
                (PaperCard c) -> -AscentSynergy.poolOf(c).size()).thenComparing(PaperCard::getName));
        int mirados = 0;
        int conRemate = 0;
        final StringBuilder detalle = new StringBuilder();
        for (final PaperCard c : conocidos) {
            if (mirados == 5) {
                break;
            }
            // Solo las que le caben por color: Clara Oswald es incolora y su pozo no.
            final java.util.function.Predicate<PaperCard> cabe =
                    forge.deck.DeckFormat.Commander.isLegalCardForCommanderPredicate(List.of(c));
            final long caras = AscentSynergy.poolOf(c).stream().map(Map.Entry::getKey).filter(cabe)
                    .filter(k -> k.getRules().getManaCost().getCMC() >= 4).count();
            if (caras * 4 < AscentSynergy.poolOf(c).size()) {
                continue; // menos de una de cada cuatro: curva baja de verdad
            }
            mirados++;
            final java.util.Set<String> suyo = AscentSynergy.namesFor(List.of(c));
            final Deck d = AscentSeedDeck.generate(
                    AscentRun.Mode.COMMANDER, c, "prueba-remate-" + mirados);
            int quedan = 0;
            for (final Map.Entry<PaperCard, Integer> e : d.getMain()) {
                if (suyo.contains(e.getKey().getName())
                        && e.getKey().getRules().getManaCost().getCMC() >= 4) {
                    quedan += e.getValue();
                }
            }
            if (quedan > 0) {
                conRemate++;
            }
            detalle.append(detalle.length() == 0 ? "" : " · ").append(c.getName())
                    .append(' ').append(quedan);
        }
        if (mirados == 5 && conRemate >= 4) {
            ok("sinergia: " + conRemate + " de 5 comandantes conservan en el mazo de salida"
                    + " cartas suyas de coste 4 o mas — el recorte no se las come (" + detalle + ")");
        } else {
            fail("sinergia: solo " + conRemate + " de " + mirados + " comandantes conservan una"
                    + " carta suya cara; el recorte se esta llevando justo lo que hacia el mazo"
                    + " suyo (" + detalle + ")");
        }

        // 4. Los premios: mas tematicos cuanto mas arriba.
        final AscentRun run;
        try {
            run = AscentRun.begin(AscentRun.Mode.COMMANDER, 0, 40, conocido);
        } catch (final RuntimeException e) {
            fail("sinergia: no se ha podido montar la run de prueba: " + e);
            return;
        }
        final double[] alturas = {0.0, 1.0};
        final double[] parte = new double[alturas.length];
        try {
            for (int a = 0; a < alturas.length; a++) {
                final Random rnd = new Random(4242L + a);
                int dentro = 0;
                int total = 0;
                for (int i = 0; i < 60; i++) {
                    for (final PaperCard c : AscentRewards.offer(run, alturas[a], rnd, 3)) {
                        total++;
                        if (pozo.contains(c.getName())) {
                            dentro++;
                        }
                    }
                }
                parte[a] = total == 0 ? 0 : (double) dentro / total;
            }

            // 5. Siempre una carta libre (Discord, 08-10-2026: "that should be
            // my choice as the player"): arriba del todo, ni un premio con las
            // tres de tu comandante.
            final Random rndLibre = new Random(777L);
            int todasTematicas = 0;
            for (int i = 0; i < 60; i++) {
                int tematicas = 0;
                final List<PaperCard> premio = AscentRewards.offer(run, 1.0, rndLibre, 3);
                for (final PaperCard c : premio) {
                    if (pozo.contains(c.getName())) {
                        tematicas++;
                    }
                }
                if (premio.size() == 3 && tematicas == 3) {
                    todasTematicas++;
                }
            }
            if (todasTematicas == 0) {
                ok("premios: arriba del todo, ninguno de 60 sale con las tres cartas de tu comandante"
                        + " (siempre hay una libre)");
            } else {
                fail("premios: " + todasTematicas + " de 60 salen con las tres de tu comandante");
            }

            // 6. Lo que quitas no vuelve (Discord, 08-10-2026: "Cut cards don't
            // appear again"), y se guarda con la run.
            final PaperCard quitada = AscentRewards.offer(run, 1.0, new Random(31L), 3).get(0);
            run.noteCut(quitada.getName());
            final Random rndCut = new Random(32L);
            boolean vuelve = false;
            for (int i = 0; i < 80 && !vuelve; i++) {
                for (final PaperCard c : AscentRewards.offer(run, 1.0, rndCut, 3)) {
                    vuelve |= c.getName().equals(quitada.getName());
                }
            }
            final AscentRun releida = AscentRun.current();
            final boolean guardada = releida != null && releida.getCut().contains(quitada.getName());
            if (!vuelve && guardada) {
                ok("premios: " + quitada.getName() + ", quitada, no sale en 80 premios y sigue apuntada"
                        + " al releer la run");
            } else {
                fail("premios: la quitada " + quitada.getName() + (vuelve ? " vuelve a salir" : "")
                        + (guardada ? "" : " no se guarda con la run"));
            }

            // 6b. Tu comandante tampoco sale (Discord, 09-10-2026: "Giada, my
            // commander, appeared in the rewards pool"). Vive en la zona de
            // mando, no en el principal, y era lo unico que se miraba.
            final List<String> mando = new ArrayList<>();
            for (final PaperCard cmd : AscentDecks.load(run).getCommanders()) {
                if (AscentRewards.offerable(run, cmd.getName())) {
                    mando.add(cmd.getName());
                }
            }
            if (mando.isEmpty()) {
                ok("premios: " + conocido.getName() + ", tu comandante, no esta en el pozo de premios");
            } else {
                fail("premios: tu comandante sale como premio: " + mando);
            }

            // 6c. El mazo por tipo (Discord, 09-10-2026: "add the ability to
            // sort by type ... see how many lands I have"). Los grupos salen
            // seguidos y en el orden del editor, dentro de cada uno de cara a
            // barata, y la cuenta por tipo suma el mazo entero. La preferencia
            // la repone AscentCheckGuard (es una clave ascent.*).
            final boolean antesPorTipo = AscentDecks.byType();
            try {
                AscentDecks.setByType(true);
                final List<PaperCard> porTipo = AscentDecks.sorted(AscentDecks.load(run));
                final List<String> orden = java.util.Arrays.asList(forge.neo.deck.DeckEditor.GROUPS);
                boolean seguidos = true;
                for (int i = 1; i < porTipo.size(); i++) {
                    final PaperCard a = porTipo.get(i - 1);
                    final PaperCard b = porTipo.get(i);
                    final int ga = orden.indexOf(AscentDecks.groupOf(a));
                    final int gb = orden.indexOf(AscentDecks.groupOf(b));
                    seguidos &= ga < gb || (ga == gb && a.getRules().getManaCost().getCMC()
                            >= b.getRules().getManaCost().getCMC());
                }
                int suma = 0;
                final java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d+)(?=\\s*(·|$))")
                        .matcher(AscentDecks.typeLine(porTipo));
                while (m.find()) {
                    suma += Integer.parseInt(m.group(1));
                }
                AscentDecks.setByType(false);
                final List<PaperCard> porCoste = AscentDecks.sorted(AscentDecks.load(run));
                final boolean deCoste = porCoste.equals(AscentDecks.sortedByCost(AscentDecks.load(run)));
                if (seguidos && suma == porTipo.size() && deCoste) {
                    ok("mazo por tipo: " + AscentDecks.typeLine(porTipo) + " — grupos seguidos, de cara a"
                            + " barata dentro de cada uno, y por coste sigue como antes");
                } else {
                    fail("mazo por tipo: " + (seguidos ? "" : "grupos desordenados; ")
                            + (suma == porTipo.size() ? "" : "la cuenta suma " + suma + " de " + porTipo.size() + "; ")
                            + (deCoste ? "" : "por coste ya no es el orden de siempre"));
                }
            } finally {
                AscentDecks.setByType(antesPorTipo);
            }

            // 7. Devolver lo cogido (Discord, 08-10-2026: "Add the ability to
            // deselect a choice"): coger y devolver una carta y la tierra extra
            // deja el mazo exactamente como estaba.
            final java.util.Map<String, Integer> antes = mainCounts(AscentDecks.load(run));
            final PaperCard cogida = AscentRewards.offer(run, 1.0, new Random(41L), 3).get(0);
            final PaperCard llano = forge.model.FModel.getMagicDb().getCommonCards().getCard("Plains");
            final int copiasLlano = AscentRewards.copiesOf(run, llano);
            AscentRewards.take(run, cogida);
            AscentRewards.takeLands(run, llano);
            final boolean entraron = !mainCounts(AscentDecks.load(run)).equals(antes);
            AscentRewards.untake(run, cogida);
            AscentRewards.untakeLands(run, llano, copiasLlano);
            final boolean comoAntes = mainCounts(AscentDecks.load(run)).equals(antes);
            if (entraron && comoAntes && !run.getCut().contains(cogida.getName())) {
                ok("premios: coger y devolver " + cogida.getName() + " y la tierra deja el mazo como estaba"
                        + " (y no cuenta como quitada)");
            } else {
                fail("premios: devolver lo cogido" + (entraron ? "" : " (ni siquiera entro)")
                        + (comoAntes ? "" : " no deja el mazo como estaba"));
            }
        } finally {
            // Sin esto, un mazo con Malcolm en decks/ascenso por cada pasada:
            // 106 el 02-10-2026 (ver AscentCheckGuard).
            run.discard();
        }
        final String sobra = forge.neo.NeoSettings.get("ascent.cut", null);
        if (sobra == null) {
            ok("premios: al acabar la run, lo quitado se va con ella");
        } else {
            fail("premios: lo quitado sobrevive a la run: " + sobra);
        }
        if (parte[1] > parte[0] && parte[0] > 0.15) {
            ok(String.format(Locale.ROOT, "sinergia: los premios van del %.0f%% al %.0f%% de"
                    + " cartas de tu comandante segun subes — abajo quieres cartas, arriba"
                    + " quieres TUS cartas", 100 * parte[0], 100 * parte[1]));
        } else {
            fail(String.format(Locale.ROOT, "sinergia: los premios ofrecen %.0f%% abajo y"
                    + " %.0f%% arriba; se esperaba que subiera y que abajo ya fuera 1 de 3",
                    100 * parte[0], 100 * parte[1]));
        }
    }

    /** Que parte de los hechizos de un mazo estan en ese pozo. */
    private static double cuota(final forge.deck.CardPool pool, final java.util.Set<String> names) {
        int dentro = 0;
        int total = 0;
        for (final Map.Entry<PaperCard, Integer> e : pool) {
            if (e.getKey().getRules().getType().isLand()) {
                continue;
            }
            total += e.getValue();
            if (names.contains(e.getKey().getName())) {
                dentro += e.getValue();
            }
        }
        return total == 0 ? 0 : (double) dentro / total;
    }

    private static void calidadDelPremio() {
        final AscentRun run = demoRun(AscentRun.Mode.COMMANDER);
        if (run == null) {
            fail("calidad: no se ha podido montar la run");
            return;
        }
        try {
            final java.util.Set<String> changers = new HashSet<>();
            for (final String line : forge.util.FileUtil.readFile(
                    forge.localinstance.properties.ForgeConstants
                            .COMMANDER_BRACKET_GAMECHANGERS_FILE)) {
                final int hash = line.indexOf('#');
                final String name = (hash < 0 ? line : line.substring(0, hash)).trim();
                if (!name.isEmpty()) {
                    changers.add(name);
                }
            }

            final double[] alturas = {0.0, 0.5, 1.0};
            final int[] comunes = new int[alturas.length];
            final int[] miticas = new int[alturas.length];
            final int[] gordas = new int[alturas.length];
            final int[] total = new int[alturas.length];
            for (int a = 0; a < alturas.length; a++) {
                final Random rnd = new Random(31337L + a);
                for (int i = 0; i < 60; i++) {
                    for (final PaperCard c : AscentRewards.offer(run, alturas[a], rnd, 5)) {
                        total[a]++;
                        // La de la run, no la del dibujo: ver AscentPool.rarity.
                        final forge.card.CardRarity rareza = run.getPool().rarity(c);
                        // Un gamechanger va a su cubo sea cual sea su rareza:
                        // Rhystic Study es comun y sale con razon.
                        if (rareza == forge.card.CardRarity.Common && !changers.contains(c.getName())) {
                            comunes[a]++;
                        }
                        if (rareza == forge.card.CardRarity.MythicRare) {
                            miticas[a]++;
                        }
                        if (changers.contains(c.getName())) {
                            gordas[a]++;
                        }
                    }
                }
            }

            // 1. El suelo: ni una comun, a ninguna altura.
            if (comunes[0] + comunes[1] + comunes[2] == 0) {
                ok("calidad: ni una comun en " + (total[0] + total[1] + total[2])
                        + " cartas ofrecidas — el suelo es infrecuente");
            } else {
                fail("calidad: han salido " + (comunes[0] + comunes[1] + comunes[2])
                        + " comunes; el suelo tenia que ser infrecuente");
            }

            // 2. La tirada de Isaac: en el PRIMER nodo ya puede salir una mitica.
            if (miticas[0] > 0) {
                ok(String.format(Locale.ROOT, "calidad: ya en el primer nodo sale mitica el"
                        + " %.1f%% de las veces — es la tirada de Isaac, sin ella los primeros"
                        + " premios no tienen nada en juego", 100.0 * miticas[0] / total[0]));
            } else {
                fail("calidad: en " + total[0] + " cartas del primer nodo no ha salido ni una"
                        + " mitica; abrir el premio al empezar no tiene nada en juego");
            }

            // 3. Y sube de verdad, no solo un poco.
            if (miticas[2] > miticas[0] && miticas[1] > miticas[0]) {
                ok(String.format(Locale.ROOT, "calidad: las miticas van del %.0f%% al %.0f%%"
                        + " al %.0f%% segun subes", 100.0 * miticas[0] / total[0],
                        100.0 * miticas[1] / total[1], 100.0 * miticas[2] / total[2]));
            } else {
                fail("calidad: las miticas no suben con la altura (" + miticas[0] + " / "
                        + miticas[1] + " / " + miticas[2] + " de " + total[0] + ")");
            }

            // 4. Los gamechangers: nada abajo, y de verdad arriba.
            if (gordas[0] == 0 && gordas[2] > 0) {
                ok(String.format(Locale.ROOT, "calidad: los gamechangers de Forge no salen abajo"
                        + " y son el %.0f%% arriba — el acto 3 no es el 1 con numeros mas"
                        + " grandes", 100.0 * gordas[2] / total[2]));
            } else {
                fail("calidad: gamechangers " + gordas[0] + " abajo y " + gordas[2]
                        + " arriba; se esperaba ninguno abajo y varios arriba");
            }

            // 5. Y la lista es la del MOTOR, no una nuestra.
            if (changers.size() > 20) {
                ok("calidad: la lista de gamechangers es la de Forge (" + changers.size()
                        + " cartas de res/lists/gamechangers.txt), asi que las que anyadan"
                        + " manyana entran solas");
            } else {
                fail("calidad: la lista de gamechangers de Forge ha venido con "
                        + changers.size() + " cartas; o ha cambiado de sitio o de formato");
            }
        } finally {
            run.discard();
        }
    }

    /**
     * Que en Commander <b>no se ofrezca lo que ya llevas</b>.
     *
     * <h2>Por que es grave y por que no se ve</h2>
     *
     * <p>Commander es de <b>una copia</b>. El premio no pregunta: mete la carta
     * y guarda. Asi que ofrecer dos veces la misma carta es saltarse el formato
     * sin que el jugador lo haya pedido (para eso esta la casilla de copias,
     * {@link #copiasConLaCasilla}). El motor no lo rechazaria al jugar: lo
     * comprobo {@code run.cmd ascenttable --copies} el 17-11-2026.
     *
     * <p>El agujero estaba desde el principio; doblar el premio a 2 de 6 (§24.6)
     * solo multiplica por dos las ocasiones de tropezar con el. Se tapa en el
     * pozo ({@code poolFor} descarta lo que ya tienes) y aqui se mide.
     */
    private static void singletonEnCommander() {
        final AscentRun run = demoRun(AscentRun.Mode.COMMANDER);
        if (run == null) {
            fail("singleton: no se ha podido montar la run de Commander");
            return;
        }
        try {
            final Deck deck = AscentDecks.load(run);
            if (deck == null) {
                fail("singleton: la run no tiene mazo");
                return;
            }
            final Set<String> dentro = new HashSet<>();
            for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
                dentro.add(e.getKey().getName());
            }
            // Una muestra grande de los tres actos: el pozo es de miles de
            // cartas y con tres tiradas no se demuestra nada.
            int repetidas = 0;
            int miradas = 0;
            for (int act = 1; act <= AscentRun.ACTS; act++) {
                final List<PaperCard> muestra =
                        AscentRewards.offer(run, act, new Random(act * 77L), 120);
                for (final PaperCard c : muestra) {
                    miradas++;
                    if (dentro.contains(c.getName())) {
                        repetidas++;
                    }
                }
            }
            if (repetidas == 0) {
                ok("singleton: en " + miradas + " cartas ofrecidas no sale ni una de las que"
                        + " ya llevas — sin la casilla, una copia de cada");
            } else {
                fail("singleton: " + repetidas + " de " + miradas + " cartas ofrecidas ya estan"
                        + " en el mazo, y sin la casilla de copias el formato es de una");
            }

            // Y lo mismo con las tierras no basicas, que es donde mas duele:
            // una dual repetida es exactamente la carta que apetece coger.
            final List<PaperCard> lands = AscentRewards.landsFor(run, 3, new Random(9L));
            int mal = 0;
            for (final PaperCard l : lands) {
                if (!l.getRules().getType().isBasicLand()
                        && AscentRewards.copiesOf(run, l) != 1) {
                    mal++;
                }
            }
            if (mal == 0) {
                ok("singleton: y una tierra no basica entra de UNA en UNA (lo dice"
                        + " DeckFormat, no nosotros)");
            } else {
                fail("singleton: " + mal + " tierras no basicas entrarian con un numero de"
                        + " copias que Commander no permite");
            }
        } finally {
            run.discard();
        }
    }

    /**
     * <b>Las cartas de "any number of cards named..." siguen saliendo</b> aunque
     * ya lleves una (Discord, 17-11-2026: <i>"does can have any number of them
     * in the deck exist in ascent? Kinda picked a commander that had that for
     * fun"</i>). El premio descartaba todo lo que ya llevabas, por nombre, sin
     * preguntar al motor cuantas caben. Y una carta normal, en cambio, NO
     * vuelve a salir: el singleton de siempre.
     */
    private static void cualquierNumeroDeCopias() {
        // Una run cuyos colores dejen alguna de esas cartas en el premio: casi
        // todas son negras o blancas, y un mazo verde no puede llevarlas.
        AscentRun run = null;
        PaperCard rata = null;
        for (int i = 0; i < 12 && rata == null; i++) {
            if (run != null) {
                run.discard();
            }
            run = demoRun(AscentRun.Mode.COMMANDER);
            if (run == null) {
                fail("cualquier numero: no se ha podido montar la run de Commander");
                return;
            }
            rata = anyNumberOffered(run);
        }
        try {
            if (rata == null) {
                fail("cualquier numero: en 12 runs ninguna ofrecia una carta de \"any number\"");
                return;
            }
            final Deck deck = AscentDecks.load(run);
            deck.getMain().add(rata, 2);
            AscentDecks.save(deck);
            if (AscentRewards.offerable(run, rata.getName())) {
                ok("cualquier numero: con dos " + rata.getName() + " en el mazo, sigue saliendo en el"
                        + " premio (el motor dice que caben las que quieras)");
            } else {
                fail("cualquier numero: con dos " + rata.getName() + " en el mazo ya no sale en el"
                        + " premio, y la carta dice que caben las que quieras");
            }
            // Y una normal: una vez en el mazo, fuera.
            final List<PaperCard> muestra = AscentRewards.offer(run, 2, new Random(5L), 40);
            PaperCard normal = null;
            for (final PaperCard c : muestra) {
                if (forge.deck.DeckFormat.Commander.getMaxCardCopies(c) == 1) {
                    normal = c;
                    break;
                }
            }
            if (normal == null) {
                fail("cualquier numero: el premio no trae ninguna carta normal para comparar");
                return;
            }
            final Deck conNormal = AscentDecks.load(run);
            conNormal.getMain().add(normal, 1);
            AscentDecks.save(conNormal);
            if (!AscentRewards.offerable(run, normal.getName())) {
                ok("cualquier numero: y " + normal.getName() + ", que es de una copia, ya no sale");
            } else {
                fail("cualquier numero: " + normal.getName() + " es de una copia, ya esta en el mazo"
                        + " y sigue saliendo en el premio");
            }
        } finally {
            if (run != null) {
                run.discard();
            }
        }
    }

    /**
     * <b>La casilla de copias</b> (Discord, 17-11-2026: <i>"Is there any chance
     * to allow for duplicates in commander mode... its a roguelike so why
     * not?"</i>): con ella, una carta que ya llevas puede volver a salir hasta
     * {@link AscentRewards#COPIES} copias, y no mas; una tierra no basica que
     * ya llevas, tambien. El codigo la lleva ({@code 2C}), solo en Commander,
     * y los retos no. Que la partida se juega con dos copias lo prueba
     * {@code run.cmd ascenttable --copies}, que tarda una partida entera.
     */
    private static void copiasConLaCasilla() {
        // 1. El codigo.
        final AscentSeed.Recipe cmd = AscentSeed.fresh(AscentRun.Mode.COMMANDER, 0, AscentSeedDeck.NO_COLOURS,
                null, null, AscentPool.ALL, true).withCopies(true);
        final AscentSeed.Parsed leido = AscentSeed.parse(cmd.code());
        final AscentSeed.Recipe std = AscentSeed.fresh(AscentRun.Mode.STANDARD, 0, AscentSeedDeck.NO_COLOURS,
                null, null, AscentPool.ALL, false).withCopies(true);
        final AscentSeed.Parsed viejo = AscentSeed.parse(cmd.withCopies(false).code());
        final java.time.LocalDate dia = java.time.LocalDate.of(2026, 11, 17);
        if (cmd.copies && cmd.code().contains("-2C-") && leido.ok() && leido.recipe.copies && leido.recipe.melee
                && leido.recipe.seed == cmd.seed
                && leido.recipe.withDeck(AscentSeedDeck.NO_COLOURS, null).copies
                && leido.recipe.withMelee(false).copies
                && !std.copies && !std.code().contains("2C")
                && viejo.ok() && !viejo.recipe.copies
                && !AscentSeed.daily(dia).copies && !AscentSeed.daily(dia.plusDays(1)).copies
                && !AscentSeed.weekly(dia).copies) {
            ok("copias: el codigo lleva 2C (" + cmd.code() + "), se lee igual, sin la marca es de una copia,"
                    + " y ni Estandar ni los retos la llevan");
        } else {
            fail("copias: el codigo no guarda la casilla (" + cmd.code() + " / " + std.code() + ")");
        }

        // 2. El premio.
        final AscentRun run;
        try {
            run = AscentRun.begin(AscentRun.Mode.COMMANDER, 0, 40, null, null, AscentSeedDeck.NO_COLOURS,
                    AscentPool.ALL, false, true);
        } catch (final RuntimeException e) {
            fail("copias: no se ha podido empezar la run: " + e);
            return;
        }
        try {
            if (!run.allowsCopies() || !AscentRun.current().allowsCopies()) {
                fail("copias: la run no se queda con la casilla al guardarla y leerla");
                return;
            }
            PaperCard normal = null;
            for (final PaperCard c : AscentRewards.offer(run, 2, new Random(5L), 40)) {
                if (forge.deck.DeckFormat.Commander.getMaxCardCopies(c) == 1) {
                    normal = c;
                    break;
                }
            }
            if (normal == null) {
                fail("copias: el premio no trae ninguna carta normal");
                return;
            }
            final Deck una = AscentDecks.load(run);
            una.getMain().add(normal, 1);
            AscentDecks.save(una);
            final boolean conUna = AscentRewards.offerable(run, normal.getName());
            final Deck dos = AscentDecks.load(run);
            dos.getMain().add(normal, 1);
            AscentDecks.save(dos);
            final boolean conDos = AscentRewards.offerable(run, normal.getName());
            if (conUna && !conDos) {
                ok("copias: con una " + normal.getName() + " vuelve a salir; con " + AscentRewards.COPIES
                        + ", ya no");
            } else {
                fail("copias: " + normal.getName() + " con una copia sale=" + conUna + ", con dos sale=" + conDos
                        + " (deberia: si y no)");
            }
            // Una tierra no basica que ya llevas sigue cabiendo (la segunda
            // copia), y con dos, ya no.
            PaperCard dual = null;
            for (final PaperCard l : AscentRewards.fancyLandsFor(run, 3)) {
                dual = l;
                break;
            }
            if (dual == null) {
                fail("copias: el monton no trae ninguna tierra no basica");
                return;
            }
            final Deck conTierra = AscentDecks.load(run);
            conTierra.getMain().add(dual, 1);
            AscentDecks.save(conTierra);
            final int segunda = AscentRewards.copiesOf(run, dual);
            final boolean otraVez = AscentRewards.fancyLandsFor(run, 3).contains(dual);
            final Deck conDosTierras = AscentDecks.load(run);
            conDosTierras.getMain().add(dual, 1);
            AscentDecks.save(conDosTierras);
            final int tercera = AscentRewards.copiesOf(run, dual);
            if (segunda == AscentRewards.LANDS_INSTEAD && otraVez && tercera == 0) {
                ok("copias: con una " + dual.getName() + " la tierra vuelve a salir y cabe otra; con dos, no");
            } else {
                fail("copias: " + dual.getName() + " con una copia cabe " + segunda + " (sale=" + otraVez
                        + "), con dos cabe " + tercera);
            }
        } finally {
            run.discard();
        }
    }

    /**
     * <b>Ni una rebalanceada de Arena en el premio</b> ({@code A-algo}). Con
     * "todas las expansiones" se colaban: una {@code A-Dungeon Descent} salio
     * en el monton de tierras el 17-11-2026. Se mira en los dos modos, en las
     * tierras de los tres actos y en una muestra grande de hechizos.
     */
    private static void sinRebalanceadas() {
        for (final AscentRun.Mode mode : AscentRun.Mode.values()) {
            final AscentRun run = demoRun(mode);
            if (run == null) {
                fail("rebalanceadas (" + mode + "): no se ha podido montar la run");
                continue;
            }
            try {
                int miradas = 0;
                final List<String> malas = new ArrayList<>();
                for (int act = 1; act <= AscentRun.ACTS; act++) {
                    final List<PaperCard> todas = new ArrayList<>(AscentRewards.fancyLandsFor(run, act));
                    todas.addAll(AscentRewards.offer(run, act, new Random(act * 31L), 300));
                    for (final PaperCard c : todas) {
                        miradas++;
                        if (c.getName().startsWith("A-") || c.isRebalanced()) {
                            malas.add(c.getName());
                        }
                    }
                }
                if (malas.isEmpty()) {
                    ok("rebalanceadas (" + mode + "): ninguna A- en " + miradas + " cartas de premio y tierras");
                } else {
                    fail("rebalanceadas (" + mode + "): " + malas.size() + " de " + miradas + " son de Arena: "
                            + malas.subList(0, Math.min(5, malas.size())));
                }
            } finally {
                run.discard();
            }
        }
    }

    /**
     * <b>El comandante no sale tambien en el principal.</b> El tema de tribu
     * ({@link AscentTheme}) solo miraba el principal para no repetir, y un
     * comandante de su propia tribu se colaba: Seven of Nine (Scientist,
     * infrecuente) salia dos veces, y cambiarle el arte cambiaba la del
     * principal y no la del mando. Cazado el 17-11-2026 con este codigo; con
     * otras cartas o versiones puede que ya no lleve tema, pero si lo lleva,
     * el comandante tiene que estar solo en el mando.
     */
    private static void comandanteSoloEnElMando() {
        final AscentSeed.Parsed p = AscentSeed.parse("CMD-A0-V1.0.59-44VY-4PXM");
        AscentRun run = null;
        try {
            run = AscentRun.begin(p.recipe);
            final Deck deck = AscentDecks.load(run);
            final List<String> repetidos = new ArrayList<>();
            for (final PaperCard cmd : deck.getCommanders()) {
                if (deck.getMain().countByName(cmd.getName()) > 0) {
                    repetidos.add(cmd.getName());
                }
            }
            if (repetidos.isEmpty()) {
                ok("comandante solo en el mando: " + deck.getCommanders() + " no esta tambien en el principal");
            } else {
                fail("comandante solo en el mando: " + repetidos + " esta tambien en el principal");
            }
        } catch (final RuntimeException e) {
            fail("comandante solo en el mando: no se ha podido montar la run del codigo: " + e);
        } finally {
            if (run != null) {
                run.discard();
            }
        }
    }

    /** Una carta de "any number" que el premio de esta run puede ofrecer, o null. */
    private static PaperCard anyNumberOffered(final AscentRun run) {
        for (final PaperCard c : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
            if (c.getRules() == null || c.getRules().getType().isLand()
                    || forge.deck.DeckFormat.Commander.getMaxCardCopies(c) != Integer.MAX_VALUE) {
                continue;
            }
            if (AscentRewards.offerable(run, c.getName())) {
                return c;
            }
        }
        return null;
    }

    /**
     * Que el selector de comandante ensenye <b>uno por nombre</b>, y que "que
     * elija el juego" saque de esa misma lista.
     *
     * <h2>El fallo</h2>
     *
     * <p>Reportado jugando el 22-09-2026: <i>"can it display only one commander
     * per card name? the duplicates fill too much room and made it hard to
     * choose"</i>. {@code FModel.getCommanderPool()} se construye con
     * {@code getAllCards()}, o sea <b>una entrada por impresion</b>: el mismo
     * legendario salia cuatro u ocho veces seguidas. 11.054 entradas para unos
     * 10.800 comandantes.
     *
     * <p>El mismo reporte traia un segundo sintoma que parecia otro fallo —
     * <i>"muestra todo el rato el mismo arte"</i> — y era este: sin la impresion
     * exacta en la cache, {@code CardImages} cae en {@code OfflineArt}, que
     * resuelve por NOMBRE, asi que las ocho impresiones pintaban la misma
     * ilustracion. A quien las tiene bajadas no le pasa.
     *
     * <p>Y un tercero que no habia visto nadie: {@link
     * AscentSeedDeck#randomCommander} tiraba del pozo <b>en crudo</b>, asi que
     * un comandante con ocho ediciones salia ocho veces mas que uno con una, y
     * ademas podian tocarte las cartas rebalanceadas de Arena que el selector
     * si esconde. Un sesgo asi no se nota jugando: hacen falta muchas tiradas
     * para sospechar, y para entonces ya has decidido que el modo repite.
     */
    private static void comandantesSinDuplicados() {
        final List<PaperCard> pool = AscentSeedDeck.commanderPool();
        if (pool.size() < 1000) {
            fail("comandantes: el pozo trae solo " + pool.size() + ", algo lo esta vaciando");
            return;
        }

        // ⚠️ Y que no se haya perdido NADIE por el camino. Deduplicar es quitar
        // filas, y una dedup mal hecha se lleva comandantes por delante sin que
        // nada falle: la pantalla sigue llena y nadie echa de menos una carta
        // entre miles. Asi que se cuentan los nombres distintos del pozo EN
        // CRUDO y tienen que salir los mismos.
        final Set<String> enCrudo = new HashSet<>();
        for (final Map.Entry<PaperCard, Integer> e : forge.model.FModel.getCommanderPool()) {
            final PaperCard c = e.getKey();
            if (!c.isRebalanced() && !c.getName().startsWith("A-")) {
                enCrudo.add(c.getName());
            }
        }
        if (pool.size() != enCrudo.size()) {
            fail("comandantes: el pozo en crudo tiene " + enCrudo.size() + " nombres distintos"
                    + " y el selector ensenya " + pool.size() + "; deduplicar ha perdido "
                    + (enCrudo.size() - pool.size()));
        } else {
            ok("comandantes: los " + enCrudo.size() + " nombres del pozo siguen estando"
                    + " (de " + forge.model.FModel.getCommanderPool().countAll()
                    + " entradas por impresion)");
        }

        final Map<String, Integer> veces = new LinkedHashMap<>();
        final List<String> rebalanceadas = new ArrayList<>();
        for (final PaperCard c : pool) {
            veces.merge(c.getName(), 1, Integer::sum);
            if (c.isRebalanced() || c.getName().startsWith("A-")) {
                rebalanceadas.add(c.getName());
            }
        }
        final List<String> repes = new ArrayList<>();
        for (final Map.Entry<String, Integer> e : veces.entrySet()) {
            if (e.getValue() > 1) {
                repes.add(e.getKey() + " x" + e.getValue());
            }
        }
        if (!repes.isEmpty()) {
            fail("comandantes: " + repes.size() + " nombre(s) salen mas de una vez en el"
                    + " selector: " + String.join(", ", repes.subList(0, Math.min(5, repes.size()))));
        } else {
            ok("comandantes: " + pool.size() + " en el selector y ni un nombre repetido");
        }
        if (!rebalanceadas.isEmpty()) {
            fail("comandantes: " + rebalanceadas.size() + " rebalanceadas de Arena en el selector");
        }

        // Y el sorteo, que tiene que salir de la MISMA lista. Con muestra
        // grande: un sesgo por impresiones no se ve en diez tiradas.
        final Set<String> nombres = new HashSet<>();
        for (final PaperCard c : pool) {
            nombres.add(c.getName());
        }
        int fuera = 0;
        int rebal = 0;
        for (int i = 0; i < 400; i++) {
            final PaperCard c = AscentSeedDeck.randomCommander();
            if (c == null) {
                fail("comandantes: el sorteo ha devuelto null");
                return;
            }
            if (!nombres.contains(c.getName())) {
                fuera++;
            }
            if (c.isRebalanced() || c.getName().startsWith("A-")) {
                rebal++;
            }
        }
        if (fuera > 0 || rebal > 0) {
            fail("comandantes: de 400 sorteos, " + fuera + " no estaban en el selector y "
                    + rebal + " eran rebalanceadas de Arena; el sorteo y la lista no"
                    + " ofrecen lo mismo");
        } else {
            ok("comandantes: 400 sorteos de \"que elija el juego\", todos dentro del selector"
                    + " y ninguno rebalanceado");
        }
    }

    /**
     * Que el mazo de Estandar salga de <b>los colores que pidio el jugador</b>.
     *
     * <h2>Que se comprueba</h2>
     *
     * <p>Pedido por Ana (22-09-2026): en Estandar los colores eran un sorteo,
     * o sea que la decision mas grande de la run —con que vas a jugar cuarenta
     * minutos— se tomaba sola. Ahora se marcan en la pantalla de montaje.
     *
     * <p>Tres cosas, y las tres callan si fallan:
     *
     * <ol>
     *   <li><b>Que se respeten.</b> Si el generador ignorara la peticion, el
     *       mazo saldria perfectamente jugable — de otro color. Nadie lo
     *       llamaria fallo, solo mala suerte.</li>
     *   <li><b>Que se usen los dos.</b> Pedir dos y recibir un mono-color es el
     *       fallo silencioso de verdad: el mazo funciona, pero la mitad de lo
     *       que elegiste no esta.</li>
     *   <li><b>Que sin pedir nada siga saliendo un mazo.</b> Es el camino de
     *       siempre y el que juega quien no toca la fila.</li>
     * </ol>
     *
     * <p>Y que el <b>tope de dos</b> se aplique donde se construye el mazo y no
     * solo donde se pulsa: un limite que solo vive en la interfaz no es un
     * limite. Se pide con tres colores a proposito.
     */
    private static void coloresDelMazoDeEstandar() {
        final byte wb = (byte) (forge.card.MagicColor.WHITE | forge.card.MagicColor.BLACK);
        unMazoDeColores("blanco-negro", wb, 2);

        final byte soloRojo = forge.card.MagicColor.RED;
        unMazoDeColores("mono-rojo", soloRojo, 1);

        // Tres pedidos: el generador tiene que quedarse en dos.
        final byte tres = (byte) (forge.card.MagicColor.WHITE
                | forge.card.MagicColor.BLUE | forge.card.MagicColor.GREEN);
        final Deck recortado = AscentSeedDeck.generate(AscentRun.Mode.STANDARD, null,
                "check-tope", 0, tres);
        final forge.card.ColorSet usados = coloresDe(recortado);
        if (usados.countColors() > AscentSeedDeck.MAX_COLOURS) {
            fail("colores: pidiendo TRES colores el mazo ha salido de " + usados.countColors()
                    + " (" + usados + "); el tope tiene que aplicarse al construir, no solo"
                    + " en la pantalla");
        } else {
            ok("colores: pidiendo tres, el mazo se queda en " + usados.countColors()
                    + " (" + usados + ") — el tope vive donde se construye el mazo");
        }

        // Y sin pedir nada, el camino de siempre.
        final Deck azar = AscentSeedDeck.generate(AscentRun.Mode.STANDARD, null,
                "check-azar", 0, AscentSeedDeck.NO_COLOURS);
        if (azar == null || azar.getMain().countAll() < AscentSeedDeck.STANDARD_SIZE) {
            fail("colores: sin pedir ninguno no sale un mazo de "
                    + AscentSeedDeck.STANDARD_SIZE + " cartas");
        } else {
            ok("colores: sin pedir ninguno sigue saliendo un mazo de "
                    + azar.getMain().countAll() + " cartas (" + coloresDe(azar) + ")");
        }
    }

    /** Un mazo de Estandar con esos colores pedidos: ni uno de mas, ni uno de menos. */
    private static void unMazoDeColores(final String nombre, final byte pedidos,
                                        final int cuantos) {
        final Deck deck = AscentSeedDeck.generate(AscentRun.Mode.STANDARD, null,
                "check-" + nombre, 0, pedidos);
        if (deck == null) {
            fail("colores: pidiendo " + nombre + " no ha salido mazo");
            return;
        }
        final forge.card.ColorSet usados = coloresDe(deck);
        if (!usados.hasNoColorsExcept(forge.card.ColorSet.fromMask(pedidos))) {
            fail("colores: pidiendo " + nombre + " el mazo trae " + usados
                    + ", que se sale de lo pedido");
            return;
        }
        if (usados.countColors() < cuantos) {
            fail("colores: pidiendo " + nombre + " (" + cuantos + " colores) el mazo solo usa "
                    + usados + "; la mitad de lo elegido no estaria");
            return;
        }
        ok("colores: pidiendo " + nombre + " el mazo sale de " + usados + " y de nada mas ("
                + deck.getMain().countAll() + " cartas)");
    }

    /** Los colores que de verdad juega un mazo: por el COSTE de sus hechizos. */
    private static forge.card.ColorSet coloresDe(final Deck deck) {
        byte mask = 0;
        for (final Map.Entry<PaperCard, Integer> e : deck.getMain()) {
            final PaperCard c = e.getKey();
            if (c.getRules() == null || c.getRules().getType().isLand()) {
                continue;
            }
            mask |= c.getRules().getManaCost().getColorProfile();
        }
        return forge.card.ColorSet.fromMask(mask);
    }

    /**
     * Que no haya <b>dos reliquias con la misma silueta y la misma rareza</b>.
     *
     * <h2>Por que importa</h2>
     *
     * <p>En la barra del mapa una reliquia es una pastilla: su emblema y su
     * color de rareza, y nada mas. Dos que coincidan en las dos cosas son
     * <b>literalmente indistinguibles</b> — no es que se parezcan, es que no
     * hay forma de saber cual llevas. Ya paso dos veces con las 35 primeras
     * (<i>Font of Souls</i> / <i>Chalice of Ages</i> y <i>Banner of Legions</i>
     * / <i>Warlord's Standard</i>, las dos parejas en oro) y se caz&oacute; mirando
     * {@code run.cmd ui --mock-relics} con los ojos.
     *
     * <p>Con 54 reliquias y 31 siluetas, reusar es obligatorio: lo que no se
     * puede es reusar <b>dentro de la misma rareza</b>. Esto lo comprueba solo,
     * que es lo que hace barato anyadir la numero 55.
     */
    private static void siluetasDistinguibles() {
        AscentRelics.install();
        final Map<String, String> vistas = new LinkedHashMap<>();
        final List<String> choques = new ArrayList<>();
        for (final AscentRelic r : AscentRelics.all()) {
            final String clave = forge.neo.card.RelicEmblem.motifOf(r.getId())
                    + "/" + r.getRarity();
            final String antes = vistas.put(clave, r.getId());
            if (antes != null) {
                choques.add(antes + " y " + r.getId() + " (" + clave + ")");
            }
        }
        if (choques.isEmpty()) {
            ok("siluetas: las " + AscentRelics.all().size() + " reliquias se distinguen en la"
                    + " barra del mapa — ninguna pareja comparte emblema Y rareza");
        } else {
            fail("siluetas: " + choques.size() + " pareja(s) indistinguibles en la barra del"
                    + " mapa: " + String.join("; ", choques));
        }
    }

    /**
     * Que las reliquias <b>de color</b> solo se le ofrezcan a quien juega ese
     * color — y que las de siempre se le sigan ofreciendo a todo el mundo.
     *
     * <h2>Que se comprueba y por que no basta con leer el codigo</h2>
     *
     * <p>Pedido por Ana (22-09-2026): <i>"que te salgan reliquias tambien en
     * base al color que juegues"</i>. El filtro es una linea en
     * {@code AscentRewards.pickRelic}, pero equivocarse ahi no da ningun error:
     * o se cuelan las negras en un mazo blanco (un premio vacio, porque
     * {@code add {B}{B}{B}} no hace nada sin pantanos) o se caen <b>todas</b>
     * las de color y el sistema entero no existe sin que nada falle. Las dos
     * cosas son invisibles jugando hasta llevar muchas runs.
     *
     * <p>Asi que se mira lo que SALE, con dos comandantes monocolor y una
     * muestra grande, y se exige lo de <b>los dos lados</b>: que no salga
     * ninguna del color ajeno, y que si salga alguna del propio. Solo lo
     * primero pasaria en verde con el sistema apagado del todo.
     */
    private static void reliquiasPorColor() {
        AscentRelics.install();
        // Los CINCO colores desde el 23-09-2026, cuando entraron las azules,
        // rojas y verdes. Y el "otro color" ya no es uno concreto sino los
        // CUATRO restantes: un mazo mono-verde no puede ver ni una roja, ni
        // una azul, ni ninguna de las de antes.
        final String[] nombres = {"blanco", "azul", "negro", "rojo", "verde"};
        final byte[] colores = {forge.card.MagicColor.WHITE, forge.card.MagicColor.BLUE,
            forge.card.MagicColor.BLACK, forge.card.MagicColor.RED, forge.card.MagicColor.GREEN};
        for (int i = 0; i < colores.length; i++) {
            PaperCard mono = null;
            for (final PaperCard c : AscentSeedDeck.commanderPool()) {
                if (c.getRules() != null
                        && c.getRules().getColorIdentity().countColors() == 1
                        && c.getRules().getColorIdentity().hasAnyColor(colores[i])) {
                    mono = c;
                    break;
                }
            }
            if (mono == null) {
                fail("color: no hay ningun comandante mono-" + nombres[i] + " en el pozo");
                continue;
            }
            final byte otros = (byte) (forge.card.MagicColor.ALL_COLORS & ~colores[i]);
            unColor(nombres[i], mono, colores[i], otros);
        }
    }

    /** Un mazo de ese color: ve las suyas, no ve las del otro. */
    private static void unColor(final String nombre, final PaperCard cmd,
                                final byte propio, final byte ajeno) {
        final AscentRun run = AscentRun.begin(AscentRun.Mode.COMMANDER, 0, 40, cmd);
        try {
            int mias = 0;
            int ajenas = 0;
            int sinColor = 0;
            final AscentRelic.Rarity[] rarezas = {
                AscentRelic.Rarity.COMMON, AscentRelic.Rarity.RARE, AscentRelic.Rarity.BOSS};
            for (int i = 0; i < 600; i++) {
                final AscentRelic r = AscentRewards.relic(
                        run, rarezas[i % rarezas.length], new Random(i * 7919L + 13));
                if (r == null) {
                    continue;
                }
                if (r.getColors() == AscentRelics.COLOURLESS) {
                    sinColor++;
                } else if ((r.getColors() & ajeno) != 0) {
                    ajenas++;
                } else if ((r.getColors() & propio) != 0) {
                    mias++;
                }
            }
            if (ajenas > 0) {
                fail("color: a un mazo " + nombre + " le han salido " + ajenas
                        + " reliquia(s) del otro color — serian premios vacios");
            } else if (mias == 0) {
                fail("color: a un mazo " + nombre + " no le ha salido ni UNA reliquia de su"
                        + " color en 600 tiradas; el sistema de color no estaria haciendo nada");
            } else {
                ok("color: un mazo " + nombre + " ve " + mias + " reliquia(s) suyas y "
                        + sinColor + " sin color, y CERO del otro color");
            }
        } finally {
            run.discard();
        }
    }

    /**
     * Que el premio no ofrezca nunca una carta que <b>no se pueda lanzar</b>.
     *
     * <h2>El fallo</h2>
     *
     * <p>Reportado jugando (22-09-2026): <i>"sometimes player artifacts are
     * added as playing card and they are only discard fodder since they cant be
     * used"</i>. Eran las cartas de <b>Suspender sin coste de mana</b>: seis en
     * el pozo, y las dos que mas duelen son artefactos que parecen un premiazo
     * — <i>Lotus Bloom</i> y <i>Mox Tantalite</i>. Ver
     * {@code AscentRewards.castable}.
     *
     * <h2>Por que se mide en vez de confiar en el filtro</h2>
     *
     * <p>Porque el filtro vive en {@code pools()} y el pozo lo consumen
     * <b>tres</b> sitios — premio, tienda y evento. Todos pasan hoy por
     * {@code offer()}, pero el dia que alguien anyada un cuarto camino que lea
     * {@code getUniqueCards()} por su cuenta, esto se pone en rojo. Un
     * comprobador sobre lo que SALE, no sobre lo que el codigo dice que hace.
     *
     * <p>La muestra es grande y por los tres actos a proposito: son seis cartas
     * entre miles, asi que con tres tiradas no saldrian ni estando el fallo.
     */
    private static void premioSoloCartasJugables() {
        PaperCard cmd = null;
        for (final PaperCard c : AscentSeedDeck.commanderPool()) {
            cmd = c;
            break;
        }
        if (cmd == null) {
            fail("jugables: no hay comandantes en el pozo");
            return;
        }
        final AscentRun run = AscentRun.begin(AscentRun.Mode.COMMANDER, 0, 40, cmd);
        try {
            final Set<String> muertas = new java.util.LinkedHashSet<>();
            int vistas = 0;
            for (int acto = 1; acto <= 3; acto++) {
                for (int semilla = 0; semilla < 12; semilla++) {
                    final List<PaperCard> m = AscentRewards.offer(
                            run, acto, new Random(semilla * 31L + acto), 300);
                    vistas += m.size();
                    for (final PaperCard c : m) {
                        if (c.getRules() != null && c.getRules().getManaCost() != null
                                && c.getRules().getManaCost().isNoCost()) {
                            muertas.add(c.getName());
                        }
                    }
                }
            }
            if (muertas.isEmpty()) {
                ok("jugables: en " + vistas + " cartas ofrecidas por los tres actos no sale"
                        + " ni una sin coste de mana (las de Suspender no se pueden lanzar)");
            } else {
                fail("jugables: " + muertas.size() + " carta(s) ofrecidas no se pueden lanzar,"
                        + " solo suspender: " + String.join(", ", muertas));
            }
        } finally {
            run.discard();
        }
    }

    /**
     * Que con un comandante <b>multicolor</b> se ofrezcan cartas multicolor, no
     * solo monocolor dentro de su identidad.
     *
     * <h2>Por que se comprueba y no se supone</h2>
     *
     * <p>Preguntado por Ana (05-09-2026): <i>"si el comandante es multicolor,
     * ¿mete al pool las cartas que compartan color, o solo salen monocolor
     * dentro de la identidad?"</i>. Leyendo el codigo la respuesta es que si —
     * el filtro es {@code identidad.hasNoColorsExcept(permitidos)}, o sea
     * <b>subconjunto</b>, el mismo criterio con el que el motor decide si una
     * carta es legal en un mazo de Commander— pero eso es leerlo, no medirlo. Y
     * el fallo contrario no daria ningun error: un pozo lleno de monocolores es
     * un pozo <b>que funciona</b>, solo que aburrido, y nadie lo notaria hasta
     * llevar varias runs.
     *
     * <p>Se prueba con un comandante de <b>tres colores</b> a proposito: con dos
     * bastaria una carta hibrida para pasar por casualidad.
     */
    /**
     * Un comandante que admite companero (Wyll: "Choose a Background") sin
     * companero elegido: el generador de Forge le busca uno y monta el mazo
     * con la identidad de los dos. Ese companero tiene que llegar a la zona de
     * mando, o el mazo lleva colores que su comandante no tiene (Discord,
     * 24-10-2026: Wyll con cartas azules).
     */
    private static void companeroDelGenerador() {
        PaperCard wyll = null;
        for (final PaperCard c : AscentSeedDeck.commanderPool()) {
            if (c.getName().equals("Wyll, Blade of Frontiers")) {
                wyll = c;
                break;
            }
        }
        if (wyll == null) {
            fail("companero del generador: Wyll, Blade of Frontiers no esta en el pozo de comandantes");
            return;
        }
        int conCompanero = 0;
        final int muestra = 6;
        for (int i = 0; i < muestra; i++) {
            final Deck d = AscentSeedDeck.generate(AscentRun.Mode.COMMANDER, wyll, null,
                    "sonda-companero-" + i, 0, (byte) 0, null);
            byte id = 0;
            final forge.deck.CardPool mando = d.get(forge.deck.DeckSection.Commander);
            for (final java.util.Map.Entry<PaperCard, Integer> e : mando) {
                id |= e.getKey().getRules().getColorIdentity().getColor();
            }
            if (mando.countAll() > 1) {
                conCompanero++;
            }
            for (final java.util.Map.Entry<PaperCard, Integer> e : d.getMain()) {
                final byte c = e.getKey().getRules().getColorIdentity().getColor();
                if ((c & ~id) != 0) {
                    fail("companero del generador: el mazo de Wyll lleva " + e.getKey().getName()
                            + " y su zona de mando es " + mando.toFlatList().stream().map(PaperCard::getName).collect(java.util.stream.Collectors.joining(" + "))
                            + " (colores que no son de su identidad)");
                    return;
                }
            }
        }
        ok("companero del generador: " + muestra + " mazos de Wyll, ninguna carta fuera de su identidad ("
                + conCompanero + " con Background en la zona de mando)");
    }

    private static void comandanteMulticolor() {
        // Un comandante de tres colores del pozo de verdad.
        PaperCard tricolor = null;
        for (final PaperCard c : AscentSeedDeck.commanderPool()) {
            if (c.getRules() != null
                    && c.getRules().getColorIdentity().countColors() >= 3) {
                tricolor = c;
                break;
            }
        }
        if (tricolor == null) {
            fail("multicolor: no hay ni un comandante de tres colores en el pozo");
            return;
        }
        AscentRun run = null;
        try {
            run = AscentRun.begin(AscentRun.Mode.COMMANDER, 0, 40, tricolor);
        } catch (final RuntimeException e) {
            fail("multicolor: no se ha podido montar la run con " + tricolor.getName() + ": " + e);
            return;
        }
        try {
            final forge.card.ColorSet id = AscentRewards.colorsOf(run);
            if (id.countColors() < 3) {
                fail("multicolor: el comandante " + tricolor.getName() + " es de "
                        + tricolor.getRules().getColorIdentity() + " pero el pozo se calcula sobre "
                        + id + "; se estarian perdiendo colores de su identidad");
                return;
            }
            // Una muestra grande: las multicolor son minoria en cualquier acto,
            // asi que con tres cartas podria no salir ninguna por azar y la
            // comprobacion fallaria sola de vez en cuando.
            int multi = 0;
            int fuera = 0;
            final List<PaperCard> muestra =
                    AscentRewards.offer(run, 1, new Random(4242L), 60);
            for (final PaperCard c : muestra) {
                final forge.card.ColorSet suya = c.getRules().getColorIdentity();
                if (!suya.hasNoColorsExcept(id)) {
                    fuera++;
                }
                if (suya.countColors() >= 2) {
                    multi++;
                }
            }
            if (fuera > 0) {
                fail("multicolor: " + fuera + " de " + muestra.size() + " cartas ofrecidas se"
                        + " salen de la identidad " + id + "; el mazo seria ilegal");
            } else if (multi > 0) {
                ok("multicolor: con un comandante " + id + " (" + tricolor.getName() + "), "
                        + multi + " de " + muestra.size() + " cartas ofrecidas son multicolor"
                        + " — no solo monocolores de su identidad");
            } else {
                fail("multicolor: con un comandante " + id + " no ha salido ni una carta"
                        + " multicolor en " + muestra.size() + "; el pozo estaria dando solo"
                        + " monocolores y las runs de tres colores se parecerian todas");
            }
        } finally {
            run.discard();
        }
    }

    // ------------------------------------------------------------------
    //  4. Guardar, recargar y arrastrar la vida
    // ------------------------------------------------------------------

    /**
     * Que una run recargada sea <b>la misma</b>: mismo mapa, mismo sitio, misma
     * vida, mismas reliquias y mismo mazo.
     *
     * <p>El mapa no se guarda: se guardan la semilla y los nodos resueltos, y
     * se reconstruye. O sea que si el generador dejara de ser determinista, al
     * recargar saldria <b>otro mapa</b> con los nodos resueltos apuntando a
     * sitios que ya no son esos. No revienta: deja la run sin sentido.
     */
    private static void guardarYRecargar() {
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("guardado: no se ha podido montar la run");
            return;
        }
        // Avanzar unos cuantos nodos, perder vida y coger una reliquia.
        final Random rnd = new Random(1234L);
        for (int i = 0; i < 4 && !run.available().isEmpty(); i++) {
            final List<AscentNode> opciones = run.available();
            run.clear(opciones.get(rnd.nextInt(opciones.size())));
        }
        run.recordLife(run.getLife() - 7);
        run.addCredits(120);
        final List<AscentRelic> relics = AscentRelics.all();
        if (!relics.isEmpty()) {
            run.addRelic(relics.get(0));
        }

        final String mapaAntes = run.map().render();
        final int vidaAntes = run.getLife();
        final int nodosAntes = run.getCleared();
        final int cartasAntes = AscentDecks.load(run).getMain().countAll();
        final List<String> disponiblesAntes = keys(run.available());

        final AscentRun recargada = AscentRun.current();
        if (recargada == null) {
            fail("guardado: la run no se ha recuperado de neo.properties");
            run.discard();
            return;
        }
        final boolean mismoMapa = mapaAntes.equals(recargada.map().render());
        final boolean mismaVida = vidaAntes == recargada.getLife();
        final boolean mismosNodos = nodosAntes == recargada.getCleared();
        final boolean mismoSitio = disponiblesAntes.equals(keys(recargada.available()));
        final Deck mazo = AscentDecks.load(recargada);
        final boolean mismoMazo = mazo != null && mazo.getMain().countAll() == cartasAntes;
        final boolean mismasReliquias = run.relics().size() == recargada.relics().size();

        if (mismoMapa && mismaVida && mismosNodos && mismoSitio && mismoMazo && mismasReliquias) {
            ok("guardado: la run recargada es la misma (acto " + recargada.getAct()
                    + ", " + nodosAntes + " nodos, " + vidaAntes + " vidas, "
                    + cartasAntes + " cartas, " + recargada.relics().size() + " reliquias)");
        } else {
            fail("guardado: la run recargada NO coincide"
                    + (mismoMapa ? "" : " [otro mapa]")
                    + (mismaVida ? "" : " [otra vida]")
                    + (mismosNodos ? "" : " [otros nodos resueltos]")
                    + (mismoSitio ? "" : " [otro sitio en el mapa]")
                    + (mismoMazo ? "" : " [otro mazo]")
                    + (mismasReliquias ? "" : " [otras reliquias]"));
        }

        // Al pasar de acto la vida se cura ENTERA (decidido el 19-09-2026; hasta
        // entonces se arrastraba y esta misma linea exigia lo contrario). Se
        // pasa por advance(), que es lo que llama el juego, y se relee de
        // neo.properties: una cura que solo viviera en memoria se perderia al
        // cerrar el juego justo despues del jefe.
        final int antesDelActo = recargada.getLife();
        while (!recargada.actCleared() && !recargada.available().isEmpty()) {
            recargada.clear(recargada.available().get(0));
        }
        final AscentRun.Step paso = recargada.advance();
        final AscentRun releida = AscentRun.current();
        final int maxima = recargada.getMaxLife();
        if (antesDelActo >= maxima) {
            fail("guardado: la prueba de la cura entre actos no prueba nada — se llega al jefe"
                    + " con la vida llena (" + antesDelActo + ")");
        } else if (paso == AscentRun.Step.NEXT_ACT && recargada.getAct() == 2
                && recargada.getLife() == maxima
                && releida != null && releida.getLife() == maxima) {
            ok("guardado: al pasar de acto la vida se cura entera (" + antesDelActo + " -> "
                    + maxima + "), se guarda y el mapa se renueva");
        } else {
            fail("guardado: al pasar de acto la vida no se ha curado entera: " + antesDelActo
                    + " -> " + recargada.getLife() + " de " + maxima
                    + (releida == null ? " [no se relee]" : " [releida: " + releida.getLife() + "]"));
        }
        recargada.discard();
    }

    // ------------------------------------------------------------------
    //  5. Perder y abandonar
    // ------------------------------------------------------------------

    /**
     * Que perder se acabe de verdad y no deje rastro.
     *
     * <p>Una run perdida que se quedara guardada saldria en el menu como
     * "continuar", y continuar una partida que ya perdiste es justo lo que un
     * roguelike no puede permitir. Y su {@code .dck} tiene que irse con ella:
     * si no, en un mes la carpeta de Ascenso son cuarenta mazos muertos.
     */
    private static void perderYAbandonar() {
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("derrota: no se ha podido montar la run");
            return;
        }
        final String deckName = run.getDeckName();
        final boolean viva = run.recordLife(0);
        if (viva) {
            fail("derrota: con 0 vidas la run se da por viva");
        } else {
            ok("derrota: a 0 vidas la run se da por perdida");
        }
        run.discard();
        if (AscentRun.current() == null) {
            ok("derrota: no queda run guardada que continuar");
        } else {
            fail("derrota: la run perdida sigue guardada y saldria como 'continuar'");
        }
        if (AscentDecks.load(deckName) == null) {
            ok("derrota: el mazo de la run se borra con ella");
        } else {
            fail("derrota: el mazo '" + deckName + "' se queda en la carpeta de Ascenso");
        }

        // Y que una run nueva no herede nada de la anterior.
        final AscentRun otra = demoRun(AscentRun.Mode.STANDARD);
        if (otra == null) {
            fail("derrota: no se ha podido empezar una run despues de perder");
            return;
        }
        try {
            if (otra.getCleared() == 0 && otra.getAct() == 1 && otra.relics().isEmpty()
                    && otra.getCredits() == 0 && otra.getLife() == otra.getMaxLife()) {
                ok("derrota: la run siguiente empieza limpia (acto 1, vida llena, sin reliquias)");
            } else {
                fail("derrota: la run nueva ha heredado algo: " + otra);
            }
        } finally {
            otra.discard();
        }
    }

    // ------------------------------------------------------------------
    //  Fontaneria
    // ------------------------------------------------------------------

    /** Una run de prueba, con su mazo generado y guardado. */
    // ------------------------------------------------------------------
    //  La tienda
    // ------------------------------------------------------------------

    /**
     * Que se pueda comprar, que cobre lo que dice y que <b>no se pueda rerodar</b>.
     *
     * <p>Lo ultimo es lo que no se ve jugando y por eso se comprueba aqui: si
     * el escaparate se sorteara suelto en vez de con la clave del nodo, salir
     * del juego y volver daria otro — o sea tirar los dados hasta que salga la
     * carta que quieres, que es exactamente la trampa que el modo no puede
     * permitirse.
     */
    private static void tienda() {
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("tienda: no se ha podido montar la run de prueba");
            return;
        }
        try {
            AscentNode node = firstOfKind(run, AscentNode.Kind.SHOP);
            if (node == null) {
                node = run.map().boss();
            }
            final List<AscentShop.Item> stock = AscentShop.stock(run, node);

            // Hay mostrador, y trae de las tres cosas.
            int cartas = 0;
            int reliquias = 0;
            int borrados = 0;
            int copias = 0;
            for (final AscentShop.Item i : stock) {
                if (i.getKind() == AscentShop.Kind.CARD) {
                    cartas++;
                } else if (i.getKind() == AscentShop.Kind.RELIC) {
                    // El escudo va APARTE de la reliquia de la tienda (a veces).
                    if (!AscentRelics.isShield(i.getRelic())) {
                        reliquias++;
                    }
                } else if (i.getKind() == AscentShop.Kind.DUPLICATE) {
                    copias++;
                } else {
                    borrados++;
                }
            }
            if (cartas == AscentShop.CARDS && reliquias == 1 && borrados == 1 && copias == 1) {
                ok("tienda: el mostrador trae " + cartas + " cartas, " + reliquias
                        + " reliquia, el servicio de quitar carta y el de duplicar");
            } else {
                fail("tienda: mostrador raro — " + cartas + " cartas, " + reliquias
                        + " reliquias, " + borrados + " borrados, " + copias + " de duplicar");
            }

            boolean precios = !stock.isEmpty();
            for (final AscentShop.Item i : stock) {
                if (i.getPrice() <= 0) {
                    precios = false;
                }
            }
            if (precios) {
                ok("tienda: todo tiene precio (" + stock.get(0).getPrice() + " el primero)");
            } else {
                fail("tienda: hay articulos a precio cero o negativo");
            }

            // ⚠️ El mismo nodo, otra vez: tiene que dar EXACTAMENTE lo mismo.
            final List<AscentShop.Item> otra = AscentShop.stock(run, node);
            boolean igual = otra.size() == stock.size();
            for (int i = 0; igual && i < stock.size(); i++) {
                igual = otra.get(i).getPrice() == stock.get(i).getPrice()
                        && String.valueOf(otra.get(i).getCard())
                                .equals(String.valueOf(stock.get(i).getCard()))
                        && String.valueOf(otra.get(i).getRelic())
                                .equals(String.valueOf(stock.get(i).getRelic()));
            }
            if (igual) {
                ok("tienda: el escaparate NO se puede rerodar — mismo nodo, mismo mostrador");
            } else {
                fail("tienda: el mismo nodo ha dado dos mostradores distintos");
            }

            // Y otro nodo tiene que dar otra cosa (si no, todas las tiendas de
            // la run serian la misma y elegir ruta daria igual).
            final AscentNode otroNodo = run.map().boss();
            if (!otroNodo.key().equals(node.key())) {
                final List<AscentShop.Item> tercera = AscentShop.stock(run, otroNodo);
                boolean distinto = false;
                for (int i = 0; i < Math.min(tercera.size(), stock.size()); i++) {
                    if (tercera.get(i).getPrice() != stock.get(i).getPrice()
                            || !String.valueOf(tercera.get(i).getCard())
                                    .equals(String.valueOf(stock.get(i).getCard()))) {
                        distinto = true;
                    }
                }
                if (distinto) {
                    ok("tienda: otro nodo da otro mostrador");
                } else {
                    fail("tienda: dos nodos distintos dan el MISMO mostrador");
                }
            }

            // Sin dinero no se compra, y no se toca nada.
            final AscentShop.Item carta = stock.stream()
                    .filter(i -> i.getKind() == AscentShop.Kind.CARD).findFirst().orElse(null);
            if (carta == null) {
                fail("tienda: no hay ninguna carta en el mostrador");
                return;
            }
            final int antes = size(AscentDecks.load(run));
            if (!AscentShop.buy(run, carta) && run.getCredits() == 0
                    && size(AscentDecks.load(run)) == antes) {
                ok("tienda: sin creditos no se compra, y el mazo se queda como estaba");
            } else {
                fail("tienda: ha dejado comprar sin creditos (o ha tocado el mazo)");
            }

            // Con dinero: cobra lo que dice y la carta entra.
            run.addCredits(carta.getPrice() + 25);
            final int bolsa = run.getCredits();
            final boolean comprada = AscentShop.buy(run, carta);
            final int ahora = size(AscentDecks.load(run));
            if (comprada && run.getCredits() == bolsa - carta.getPrice() && ahora == antes + 1) {
                ok("tienda: comprar cobra " + carta.getPrice() + " y mete la carta ("
                        + antes + " -> " + ahora + ")");
            } else {
                fail("tienda: comprada=" + comprada + ", creditos " + bolsa + " -> "
                        + run.getCredits() + ", mazo " + antes + " -> " + ahora);
            }

            // Y no se compra dos veces.
            final int bolsa2 = run.getCredits();
            if (!AscentShop.buy(run, carta) && run.getCredits() == bolsa2) {
                ok("tienda: lo vendido no se vuelve a vender");
            } else {
                fail("tienda: se ha podido comprar dos veces el mismo articulo");
            }

            // Quitar carta: cobra y el mazo baja en una.
            final AscentShop.Item borrado = stock.stream()
                    .filter(i -> i.getKind() == AscentShop.Kind.REMOVE).findFirst().orElse(null);
            final Deck deck = AscentDecks.load(run);
            if (borrado != null && deck != null && !deck.getMain().isEmpty()) {
                run.addCredits(borrado.getPrice());
                final int bolsa3 = run.getCredits();
                final int cartas3 = size(deck);
                final PaperCard victima = AscentDecks.sortedByCost(deck).get(0);
                final boolean quitada = AscentShop.removeCard(run, borrado, victima);
                final int despues = size(AscentDecks.load(run));
                if (quitada && despues == cartas3 - 1
                        && run.getCredits() == bolsa3 - borrado.getPrice()) {
                    ok("tienda: quitar carta cobra " + borrado.getPrice() + " y el mazo baja ("
                            + cartas3 + " -> " + despues + ")");
                } else {
                    fail("tienda: quitada=" + quitada + ", mazo " + cartas3 + " -> " + despues
                            + ", creditos " + bolsa3 + " -> " + run.getCredits());
                }
            }

            // ⚠️ El suelo del mazo. Un mazo vacio no arranca partida, o sea que
            // dejar quitar sin freno seria perder la run por una compra.
            final Deck flaco = AscentDecks.load(run);
            if (flaco != null) {
                while (flaco.getMain().countAll() > AscentShop.MIN_DECK) {
                    flaco.getMain().remove(AscentDecks.sortedByCost(flaco).get(0));
                }
                AscentDecks.save(flaco);
                final List<AscentShop.Item> otroStock = AscentShop.stock(run, node);
                final AscentShop.Item servicio = otroStock.stream()
                        .filter(i -> i.getKind() == AscentShop.Kind.REMOVE).findFirst()
                        .orElse(null);
                run.addCredits(1000);
                final PaperCard victima = AscentDecks.sortedByCost(flaco).get(0);
                if (!AscentShop.canRemove(run)
                        && !AscentShop.removeCard(run, servicio, victima)) {
                    ok("tienda: con el mazo en el suelo (" + AscentShop.MIN_DECK
                            + ") ya no deja quitar mas");
                } else {
                    fail("tienda: ha dejado quitar carta por debajo del suelo de "
                            + AscentShop.MIN_DECK);
                }
            }
        } finally {
            run.discard();
        }
    }

    /**
     * <b>Duplicar una carta</b>, en la tienda y en el espejo (Discord,
     * 16-12-2026): que el precio suba con cada uso y lo compartan los dos, que
     * no se pase del tope de copias y que si no se puede no se toque nada.
     */
    private static void duplicar() {
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("duplicar: no se ha podido montar la run de prueba");
            return;
        }
        try {
            final AscentNode node = firstOfKind(run, AscentNode.Kind.SHOP) == null
                    ? run.map().boss() : firstOfKind(run, AscentNode.Kind.SHOP);
            final AscentShop.Item item = duplicateItem(run, node);
            final List<PaperCard> options = AscentShop.duplicable(run);
            if (item == null || options.isEmpty()) {
                fail("duplicar: la tienda de Estandar no lo ofrece");
                return;
            }
            boolean basics = false;
            for (final PaperCard c : options) {
                basics |= c.getRules().getType().isBasicLand();
            }
            if (basics) {
                fail("duplicar: ofrece una tierra basica");
            }
            // La que menos copias lleve: el mazo es al azar, y con una que ya
            // traia tres el tope de cuatro (bien puesto) paraba la segunda.
            PaperCard card = options.get(0);
            for (final PaperCard c : options) {
                card = copiesOf(run, c) < copiesOf(run, card) ? c : card;
            }
            final int cards = size(AscentDecks.load(run));

            // Sin dinero, nada.
            if (AscentShop.duplicateCard(run, item, card) || AscentShop.buy(run, item)
                    || size(AscentDecks.load(run)) != cards || run.getDuplicated() != 0) {
                fail("duplicar: sin creditos ha tocado algo");
            } else {
                ok("duplicar: sin creditos no se duplica, y el mazo se queda como estaba");
            }

            run.addCredits(5000);
            final int purse = run.getCredits();
            final int copies = copiesOf(run, card);
            final boolean done = AscentShop.duplicateCard(run, item, card);
            if (done && copiesOf(run, card) == copies + 1 && size(AscentDecks.load(run)) == cards + 1
                    && run.getCredits() == purse - item.getPrice() && item.isSold()
                    && !AscentShop.duplicateCard(run, item, card)) {
                ok("duplicar: cobra " + item.getPrice() + ", mete la copia y no se puede repetir en la misma tienda");
            } else {
                fail("duplicar: hecho=" + done + ", copias " + copies + " -> " + copiesOf(run, card));
            }

            // El precio sube, y lo recuerda la run guardada.
            final AscentShop.Item next = duplicateItem(run, node);
            final AscentRun read = AscentRun.current();
            if (next != null && next.getPrice() > item.getPrice() && read != null && read.getDuplicated() == 1) {
                ok("duplicar: la siguiente cuesta mas (" + item.getPrice() + " -> " + next.getPrice()
                        + "), tambien al volver a abrir el juego");
            } else {
                fail("duplicar: el precio no sube o no se guarda (" + (next == null ? "-" : next.getPrice()) + ")");
            }

            // El espejo: mismo contador, en vida y en creditos, y nunca mata.
            run.recordLife(run.getMaxLife());
            final AscentEvent mirror = AscentEvent.byId("mirror");
            final AscentEvent.Choice forLife = mirror.getChoices().get(0);
            final int asked = (Integer) forLife.getLabelArgs(run)[0];
            final int life = run.getLife();
            final AscentEvent.Outcome out = forLife.apply(run, new Random(1));
            if (run.getLife() != life) {
                fail("duplicar: el espejo cobra antes de elegir la carta");
            }
            final boolean mirrored = AscentEvent.duplicate(run, out.getExtra(), card);
            final int askedNext = (Integer) forLife.getLabelArgs(run)[0];
            if (mirrored && run.getLife() == life - asked && askedNext > asked
                    && run.getDuplicated() == 2) {
                ok("duplicar: el espejo cobra " + asked + " vidas al elegir, y la siguiente pide " + askedNext);
            } else {
                fail("duplicar: el espejo ha dejado la vida en " + run.getLife() + " desde " + life
                        + " (pedia " + asked + ")");
            }
            run.recordLife(askedNext);
            if (!forLife.isAvailable(run)
                    && !AscentEvent.duplicate(run, AscentEvent.Extra.DUPLICATE_FOR_LIFE, card)
                    && run.getLife() == askedNext) {
                ok("duplicar: el espejo no deja pagar con la vida justa");
            } else {
                fail("duplicar: el espejo ha dejado pagar con la vida justa");
            }

            // El tope: con cuatro ya no se ofrece ni se puede.
            while (copiesOf(run, card) < 4) {
                if (!AscentEvent.duplicate(run, AscentEvent.Extra.DUPLICATE_FOR_CREDITS, card)) {
                    break;
                }
            }
            boolean offered = false;
            for (final PaperCard c : AscentShop.duplicable(run)) {
                offered |= c.getName().equals(card.getName());
            }
            if (copiesOf(run, card) == 4 && !offered
                    && !AscentEvent.duplicate(run, AscentEvent.Extra.DUPLICATE_FOR_CREDITS, card)) {
                ok("duplicar: con 4 copias ya no se ofrece ni se puede");
            } else {
                fail("duplicar: " + copiesOf(run, card) + " copias, ofrecida=" + offered);
            }
        } finally {
            run.discard();
        }

        // Una run nueva empieza de cero.
        final AscentRun fresh = demoRun(AscentRun.Mode.COMMANDER);
        if (fresh == null) {
            return;
        }
        try {
            boolean mirror = false;
            for (int r = 0; r < AscentMap.ROWS; r++) {
                for (final AscentNode n : fresh.map().row(r)) {
                    mirror |= "mirror".equals(AscentEvent.of(fresh, n).getId());
                }
            }
            if (fresh.getDuplicated() == 0 && !mirror) {
                ok("duplicar: la run siguiente empieza de cero, y en Commander a una copia no sale el espejo");
            } else {
                fail("duplicar: la run siguiente arrastra " + fresh.getDuplicated() + ", espejo=" + mirror);
            }
            fresh.setCopiesForTest(true);
            if (duplicateItem(fresh, fresh.map().boss()) != null) {
                ok("duplicar: en Commander con copias, la tienda lo ofrece");
            } else {
                fail("duplicar: en Commander con copias, la tienda no lo ofrece");
            }
        } finally {
            fresh.discard();
        }
    }

    private static AscentShop.Item duplicateItem(final AscentRun run, final AscentNode node) {
        return AscentShop.stock(run, node).stream()
                .filter(i -> i.getKind() == AscentShop.Kind.DUPLICATE).findFirst().orElse(null);
    }

    private static int copiesOf(final AscentRun run, final PaperCard card) {
        int n = 0;
        for (final java.util.Map.Entry<PaperCard, Integer> e : AscentDecks.load(run).getMain()) {
            if (e.getKey().getName().equals(card.getName())) {
                n += e.getValue();
            }
        }
        return n;
    }

    // ------------------------------------------------------------------
    //  Los eventos
    // ------------------------------------------------------------------

    /**
     * Que ninguno pueda dejar la run atascada, muerta ni rota.
     *
     * <p>Un evento es una lista de botones sobre una run que no se puede
     * rebobinar, asi que lo que se comprueba no es que "funcione" sino las
     * cuatro cosas que lo convertirian en un fallo sin arreglo: que siempre se
     * pueda salir, que no pueda matar, que el texto exista de verdad y que no
     * se pueda volver a tirar saliendo del juego.
     */
    private static void eventos() {
        final List<AscentEvent> todos = AscentEvent.all();
        if (todos.isEmpty()) {
            fail("eventos: no hay ni uno");
            return;
        }
        ok("eventos: hay " + todos.size() + " en el catalogo");

        // 1. TODOS tienen salida sin coste, y esa salida nunca se bloquea. Sin
        //    esto, un evento con todas las opciones sin fondos seria un nodo
        //    del que no se puede salir: la run se queda atascada para siempre.
        final AscentRun pobre = demoRun(AscentRun.Mode.STANDARD);
        if (pobre == null) {
            fail("eventos: no se ha podido montar la run de prueba");
            return;
        }
        try {
            pobre.recordLife(1);
            boolean todosSalen = true;
            boolean textos = true;
            for (final AscentEvent ev : todos) {
                boolean alguna = false;
                for (final AscentEvent.Choice c : ev.getChoices()) {
                    if (c.isAvailable(pobre)) {
                        alguna = true;
                    }
                }
                if (!alguna) {
                    fail("eventos: " + ev.getId() + " no deja NINGUNA opcion con 1 de vida"
                            + " y 0 creditos");
                    todosSalen = false;
                }
                // 2. Y que los textos existan. Si falta una clave se ve la
                //    clave en pantalla, que es peor que un error.
                if (!hasText(ev.getTitleKey()) || !hasText(ev.getTextKey())) {
                    fail("eventos: a " + ev.getId() + " le falta titulo o texto");
                    textos = false;
                }
                for (final AscentEvent.Choice c : ev.getChoices()) {
                    if (!hasText(c.getLabelKey())) {
                        fail("eventos: falta el texto de una opcion de " + ev.getId()
                                + " (" + c.getLabelKey() + ")");
                        textos = false;
                    }
                    if (c.getBlockedKey() != null && !hasText(c.getBlockedKey())) {
                        fail("eventos: falta el motivo de bloqueo " + c.getBlockedKey());
                        textos = false;
                    }
                }
            }
            if (todosSalen) {
                ok("eventos: los " + todos.size() + " dejan salir con 1 de vida y sin creditos"
                        + " (ninguno atasca la run)");
            }
            if (textos) {
                ok("eventos: todos tienen titulo, texto y opciones con su clave");
            }

            // 3. Ninguno puede MATAR. Acabar una run de cuarenta minutos en un
            //    menu, sin jugar una carta, es el peor final posible.
            boolean matan = false;
            final Random rnd = new Random(11);
            for (final AscentEvent ev : todos) {
                for (final AscentEvent.Choice c : ev.getChoices()) {
                    final AscentRun r = demoRun(AscentRun.Mode.STANDARD);
                    if (r == null) {
                        continue;
                    }
                    try {
                        r.recordLife(1);
                        r.addCredits(500);
                        if (c.isAvailable(r)) {
                            c.apply(r, rnd);
                        }
                        if (r.getLife() <= 0) {
                            fail("eventos: " + ev.getId() + " puede MATAR (" + c.getLabelKey()
                                    + ")");
                            matan = true;
                        }
                    } finally {
                        r.discard();
                    }
                }
            }
            if (!matan) {
                ok("eventos: ninguna opcion de ninguno puede matar (hurt deja en 1)");
            }
        } finally {
            pobre.discard();
        }

        // 4. El evento de un nodo no se puede volver a tirar.
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            return;
        }
        try {
            AscentNode node = firstOfKind(run, AscentNode.Kind.EVENT);
            if (node == null) {
                node = run.map().boss();
            }
            final AscentEvent a = AscentEvent.of(run, node);
            final AscentEvent b = AscentEvent.of(run, node);
            if (a == b) {
                ok("eventos: el mismo nodo da SIEMPRE el mismo evento (" + a.getId() + ")");
            } else {
                fail("eventos: el mismo nodo ha dado " + a.getId() + " y luego " + b.getId());
            }
            // Y que no salga siempre el mismo en toda la run, que seria lo
            // contrario: el mapa lleno de copias del mismo encuentro.
            final Set<String> vistos = new HashSet<>();
            for (int r = 0; r < AscentMap.ROWS; r++) {
                for (final AscentNode n : run.map().row(r)) {
                    vistos.add(AscentEvent.of(run, n).getId());
                }
            }
            if (vistos.size() > 1) {
                ok("eventos: por el mapa salen " + vistos.size() + " distintos");
            } else {
                fail("eventos: el mapa entero da el mismo evento");
            }

            // 5. Los efectos hacen lo que dicen. Se comprueba el mas peligroso
            //    de los dos sentidos: que cobrar cobre y que pagar pague.
            run.recordLife(run.getMaxLife());
            run.addCredits(1000);
            final int vidaAntes = run.getLife();
            final int bolsaAntes = run.getCredits();
            final AscentEvent cofre = AscentEvent.byId("chest");
            if (cofre != null) {
                final AscentEvent.Choice forzar = cofre.getChoices().get(0);
                forzar.apply(run, new Random(3));
                if (run.getCredits() > bolsaAntes && run.getLife() < vidaAntes) {
                    ok("eventos: el cofre da creditos Y quita vida, como dice ("
                            + bolsaAntes + " -> " + run.getCredits() + " creditos, "
                            + vidaAntes + " -> " + run.getLife() + " vidas)");
                } else {
                    fail("eventos: el cofre no ha hecho lo que dice — creditos " + bolsaAntes
                            + " -> " + run.getCredits() + ", vida " + vidaAntes + " -> "
                            + run.getLife());
                }
            }

            // 6. La fuente sube el TECHO, que es el unico premio que no se
            //    gasta. Y curar de mas no puede pasarse del nuevo techo.
            final AscentEvent fuente = AscentEvent.byId("fountain");
            if (fuente != null) {
                run.addCredits(1000);
                final int techoAntes = run.getMaxLife();
                fuente.getChoices().get(0).apply(run, new Random(5));
                if (run.getMaxLife() > techoAntes && run.getLife() <= run.getMaxLife()) {
                    ok("eventos: la fuente sube el techo de vida (" + techoAntes + " -> "
                            + run.getMaxLife() + ") y la vida no se pasa de el");
                } else {
                    fail("eventos: la fuente ha dejado el techo en " + run.getMaxLife()
                            + " y la vida en " + run.getLife());
                }
            }

            // 6b. El maestro cobra vida de AHORA por techo: −5 y +3, sin la cura
            //     de subir el techo (Discord, 12-10-2026: 15/23 dejaba 13/26).
            final AscentEvent maestro = AscentEvent.byId("teacher");
            if (maestro != null && run.getLife() > 5) {
                final int vidaMaestro = run.getLife();
                final int techoMaestro = run.getMaxLife();
                maestro.getChoices().get(0).apply(run, new Random(7));
                if (run.getLife() == vidaMaestro - 5 && run.getMaxLife() == techoMaestro + 3) {
                    ok("eventos: el maestro cobra 5 vidas de ahora y sube 3 el techo ("
                            + vidaMaestro + "/" + techoMaestro + " -> " + run.getLife() + "/" + run.getMaxLife() + ")");
                } else {
                    fail("eventos: el maestro ha dejado " + run.getLife() + "/" + run.getMaxLife()
                            + " desde " + vidaMaestro + "/" + techoMaestro + " (tenia que ser −5 y +3)");
                }
            }

            // 7. La apuesta sale a las dos: si sale siempre igual, no es una
            //    apuesta. Se tira muchas veces con semillas distintas.
            final AscentEvent tahur = AscentEvent.byId("gambler");
            if (tahur != null) {
                int gana = 0;
                for (int i = 0; i < 60; i++) {
                    final AscentRun r = demoRun(AscentRun.Mode.STANDARD);
                    if (r == null) {
                        continue;
                    }
                    try {
                        r.addCredits(500);
                        final int antes = r.getCredits();
                        tahur.getChoices().get(0).apply(r, new Random(i));
                        if (r.getCredits() > antes) {
                            gana++;
                        }
                    } finally {
                        r.discard();
                    }
                }
                if (gana > 5 && gana < 55) {
                    ok("eventos: la apuesta del tahur sale a las dos (" + gana + " de 60)");
                } else {
                    fail("eventos: la apuesta ha salido " + gana + " de 60 — no es mitad y mitad");
                }
            }
        } finally {
            run.discard();
        }
    }

    // ------------------------------------------------------------------
    //  El plano de cada acto
    // ------------------------------------------------------------------

    /**
     * Que cada acto tenga su sitio, que sea SIEMPRE el mismo y que los tres no
     * se repitan.
     *
     * <p>Lo tercero es lo unico que aporta: si el acto 2 saliera en el mismo
     * plano que el 1, avanzar no se notaria — que es justo lo que el nombre
     * del plano viene a arreglar.
     */
    private static void planos() {
        final List<PaperCard> pool = AscentPlanes.all();
        if (pool.size() > 50) {
            ok("planos: " + pool.size() + " sitios en el catalogo (sin fenomenos)");
        } else {
            fail("planos: solo " + pool.size() + " en el catalogo");
        }
        boolean soloPlanos = true;
        for (final PaperCard c : pool) {
            if (c.getRules() == null || !c.getRules().getType().isPlane()) {
                soloPlanos = false;
            }
        }
        if (soloPlanos) {
            ok("planos: todos son planos de verdad (un fenomeno no es un lugar)");
        } else {
            fail("planos: se ha colado algo que no es un plano");
        }

        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("planos: no se ha podido montar la run de prueba");
            return;
        }
        try {
            final PaperCard a = AscentPlanes.of(run, 1);
            final PaperCard b = AscentPlanes.of(run, 1);
            if (a != null && a == b) {
                ok("planos: el acto de una run da SIEMPRE el mismo sitio (" + a.getName() + ")");
            } else {
                fail("planos: el mismo acto ha dado dos sitios distintos");
            }
            final List<PaperCard> tres = AscentPlanes.forRun(run);
            final Set<String> nombres = new HashSet<>();
            for (final PaperCard c : tres) {
                if (c != null) {
                    nombres.add(c.getName());
                }
            }
            if (tres.size() == AscentRun.ACTS && nombres.size() == AscentRun.ACTS) {
                ok("planos: los " + AscentRun.ACTS + " actos dan " + nombres.size()
                        + " sitios distintos " + nombres);
            } else {
                fail("planos: " + tres.size() + " actos y solo " + nombres.size()
                        + " sitios distintos");
            }
            // Y dos runs distintas no viajan al mismo sitio (si no, "tu run"
            // seria siempre el mismo viaje con otro mapa).
            final AscentRun otra = demoRun(AscentRun.Mode.STANDARD);
            if (otra != null) {
                try {
                    final PaperCard c = AscentPlanes.of(otra, 1);
                    if (c != null && a != null && !c.getName().equals(a.getName())) {
                        ok("planos: otra run empieza en otro sitio (" + c.getName() + ")");
                    } else {
                        // No es un fallo: con 100+ planos coincidir es raro pero
                        // posible, y fallar por eso seria una prueba que se cae sola.
                        ok("planos: las dos runs han coincidido de sitio (pasa, hay "
                                + pool.size() + " y se sortean)");
                    }
                } finally {
                    otra.discard();
                }
            }
        } finally {
            run.discard();
        }
    }

    /**
     * Si esa clave de texto existe de verdad.
     *
     * <p>{@code NeoText.get} devuelve <b>la clave</b> cuando falta — a
     * proposito, para que un hueco se VEA en pantalla en vez de salir vacio —
     * y eso es justo lo que permite comprobarlo desde fuera sin ampliar
     * NeoText por una prueba.
     */
    private static boolean hasText(final String key) {
        return key != null && !NeoText.get(key).equals(key);
    }

    // ------------------------------------------------------------------
    //  El resumen del final
    // ------------------------------------------------------------------

    /**
     * Que la foto se pueda hacer, y que <b>sobreviva a borrar la run</b>.
     *
     * <p>Es todo el motivo de que {@link AscentSummary} exista: la run se borra
     * en cuanto termina —tiene que borrarse ahi— y {@code discard()} se lleva
     * el {@code .dck} entero. Si el resumen leyera de la run en vez de de la
     * foto, la pantalla del final saldria vacia <b>y sin dar ningun error</b>:
     * el fallo mas silencioso posible, justo en la pantalla que decide si hay
     * otra partida.
     */
    private static void resumen() {
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("resumen: no se ha podido montar la run de prueba");
            return;
        }
        run.recordLife(7);
        run.addCredits(120);
        final AscentNode primero = run.available().isEmpty() ? null : run.available().get(0);
        if (primero != null) {
            run.clear(primero);
        }
        final AscentRelic relic = AscentRelics.all().isEmpty() ? null : AscentRelics.all().get(0);
        if (relic != null) {
            run.addRelic(relic);
        }
        final int cartas = size(AscentDecks.load(run));

        final AscentSummary foto = AscentSummary.of(run, false, false);
        if (foto.getDeck().size() == cartas && cartas > 0) {
            ok("resumen: la foto trae el mazo entero (" + cartas + " cartas)");
        } else {
            fail("resumen: la foto trae " + foto.getDeck().size() + " cartas y el mazo tenia "
                    + cartas);
        }
        if (foto.getLife() == 7 && foto.getCredits() == run.getCredits()
                && foto.getCleared() == run.getCleared()
                && foto.getRelics().size() == run.relics().size()) {
            ok("resumen: y los numeros de la run (vida, creditos, nodos y reliquias)");
        } else {
            fail("resumen: los numeros no cuadran — " + foto);
        }

        // El mazo, ordenado de mas caro a mas barato: es el orden de TODAS las
        // vistas del mazo, y si aqui saliera otro, la carta que el jugador ya
        // sabe donde esta cambiaria de sitio.
        boolean ordenado = true;
        for (int i = 1; i < foto.getDeck().size(); i++) {
            final PaperCard a = foto.getDeck().get(i - 1);
            final PaperCard b = foto.getDeck().get(i);
            if (a.getRules() != null && b.getRules() != null
                    && a.getRules().getManaCost().getCMC() < b.getRules().getManaCost().getCMC()) {
                ordenado = false;
            }
        }
        if (ordenado) {
            ok("resumen: el mazo viene de mas caro a mas barato");
        } else {
            fail("resumen: el mazo no viene ordenado por coste");
        }

        // Y AHORA se borra la run: la foto tiene que seguir entera.
        run.discard();
        if (foto.getDeck().size() == cartas && foto.getLife() == 7
                && foto.getRelics().size() == (relic == null ? 0 : 1)) {
            ok("resumen: la foto SOBREVIVE a borrar la run (que es para lo que existe)");
        } else {
            fail("resumen: al borrar la run la foto se ha quedado en " + foto);
        }
        if (AscentRun.current() == null) {
            ok("resumen: y la run se ha borrado de verdad, no queda nada que continuar");
        } else {
            fail("resumen: la run sigue guardada despues de discard()");
        }
    }

    /** Cuantas cartas tiene el principal de ese mazo. */
    private static int size(final Deck deck) {
        return deck == null ? 0 : deck.getMain().countAll();
    }

    /**
     * <b>El escudo</b> ({@link AscentRelics#SHIELD}, Discord 10-11-2026): una
     * derrota que no acaba la run. Lo que no se ve jugando es justo lo que
     * importa: que no salve de un jefe ni de rendirse, que no salga en premios
     * ni al rival, y que al romperse se vaya del todo.
     */
    private static void escudo() {
        final AscentRelic shield = AscentRelics.byId(AscentRelics.SHIELD);
        if (shield == null) {
            fail("escudo: no esta en el catalogo");
            return;
        }
        ok("escudo: registrado (" + shield.getCardName() + ", " + shield.getRarity() + ")");
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("escudo: no se ha podido montar la run de prueba");
            return;
        }
        try {
            // Fuera del sorteo de premios: cien premios raros, ninguno es el escudo.
            boolean enPremios = false;
            boolean enEventos = false;
            for (int i = 0; i < 300; i++) {
                if (AscentRelics.isShield(AscentRewards.relic(run, AscentRelic.Rarity.RARE, new Random(i)))) {
                    enPremios = true;
                }
                for (final AscentRelic r : AscentRewards.relics(run, AscentRelic.Rarity.BOSS, 3, new Random(i))) {
                    if (AscentRelics.isShield(r)) {
                        enPremios = true;
                    }
                }
                if (AscentRelics.isShield(AscentRewards.relic(run, AscentRelic.Rarity.RARE, new Random(i), true))) {
                    enEventos = true;
                }
            }
            check(!enPremios, "escudo: no sale en los premios de nodo (300 sorteos)");
            check(enEventos, "escudo: si puede salir en los eventos que dan una rara");

            // Las tiendas lo ofrecen a veces, y solo con la tienda de siempre.
            int tiendas = 0;
            int conEscudo = 0;
            for (int fila = 0; fila < AscentMap.ROWS; fila++) {
                for (final AscentNode nodo : run.map().row(fila)) {
                    tiendas++;
                    for (final AscentShop.Item it : AscentShop.stock(run, nodo)) {
                        if (it.getKind() == AscentShop.Kind.RELIC && AscentRelics.isShield(it.getRelic())) {
                            conEscudo++;
                        }
                    }
                }
            }
            check(conEscudo > 0 && conEscudo < tiendas,
                    "escudo: sale en algunas tiendas y no en todas (" + conEscudo + " de " + tiendas + " nodos)");

            AscentNode normal = firstOfKind(run, AscentNode.Kind.COMBAT);
            if (normal == null) {
                normal = firstOfKind(run, AscentNode.Kind.ELITE);
            }
            final AscentNode jefe = run.map().boss();
            check(!AscentBattle.shieldSaves(run, normal, true, false), "escudo: sin llevarlo, no salva");

            run.addRelic(shield);
            check(AscentBattle.shieldSaves(run, normal, true, false), "escudo: lo llevas y pierdes un duelo: salva");
            check(!AscentBattle.shieldSaves(run, jefe, true, false), "escudo: contra el JEFE del piso no salva");
            check(!AscentBattle.shieldSaves(run, normal, true, true), "escudo: si te rindes (o sales) no salva");
            check(!AscentBattle.shieldSaves(run, normal, false, false), "escudo: una partida colgada no salva");
            check(!AscentRewards.shieldAvailable(run), "escudo: llevandolo, no se vuelve a ofrecer");

            run.recordLife(0);
            final int life = AscentBattle.breakShield(run);
            boolean lleva = false;
            for (final AscentRelic r : run.relics()) {
                lleva |= AscentRelics.isShield(r);
            }
            check(!lleva, "escudo: al romperse sale de tus reliquias");
            check(life == (int) Math.ceil(run.getMaxLife() / 2.0) && run.getLife() == life,
                    "escudo: sigues con la mitad de tu vida maxima (" + life + " de " + run.getMaxLife() + ")");
            check(run.getShieldsBroken() == 1, "escudo: queda apuntado que se rompio");
            check(!AscentRewards.shieldAvailable(run), "escudo: roto, no se vuelve a ofrecer en la run");
            check(!AscentBattle.shieldSaves(run, normal, true, false), "escudo: roto, la siguiente derrota ya acaba la run");
        } finally {
            run.discard();
        }
    }

    /**
     * <b>La casilla de escudos</b> ({@link AscentRun#hasWards}, Discord
     * 23-11-2026): un escudo al empezar y otro al empezar los actos 2 y 3 si
     * el anterior se rompio. Que va en el codigo, que no se apila, que sigue
     * sin salvar contra un jefe y que sobrevive a guardar y recargar.
     */
    private static void escudosDeSalida() {
        final java.time.LocalDate dia = java.time.LocalDate.of(2026, 11, 23);
        final AscentSeed.Recipe con = AscentSeed.fresh(AscentRun.Mode.STANDARD, 0, AscentSeedDeck.NO_COLOURS,
                null, AscentPool.ALL).withWards(true);
        final AscentSeed.Parsed leido = AscentSeed.parse(con.code());
        final AscentSeed.Parsed sin = AscentSeed.parse(con.withWards(false).code());
        check(con.code().contains("-WD-") && leido.ok() && leido.recipe.wards && leido.recipe.seed == con.seed
                        && leido.recipe.withDraft(true).wards && leido.recipe.withCopies(true).wards
                        && sin.ok() && !sin.recipe.wards && !sin.recipe.code().contains("-WD-")
                        && !AscentSeed.daily(dia).wards && !AscentSeed.weekly(dia).wards,
                "escudos: el codigo lleva WD (" + con.code() + "), se lee igual y los retos no la llevan");

        final AscentRun run;
        try {
            run = AscentRun.begin(AscentRun.Mode.STANDARD, 0, 20, null, null, AscentSeedDeck.NO_COLOURS,
                    AscentPool.ALL, false, false, true);
        } catch (final RuntimeException e) {
            fail("escudos: no se ha podido empezar la run: " + e);
            return;
        }
        try {
            check(run.hasWards() && run.getCode().contains("-WD-"), "escudos: la run va con escudos y su codigo lo dice");
            check(countShields(run) == 1 && run.getShieldsBroken() == 0, "escudos: empiezas con uno");
            final AscentNode normal = firstOfKind(run, AscentNode.Kind.COMBAT);
            check(AscentBattle.shieldSaves(run, normal, true, false)
                            && !AscentBattle.shieldSaves(run, run.map().boss(), true, false),
                    "escudos: salva de un duelo, no del jefe");
            check(AscentRun.current() != null && AscentRun.current().hasWards()
                    && countShields(AscentRun.current()) == 1, "escudos: guardar y recargar los conserva");

            run.recordLife(0);
            AscentBattle.breakShield(run);
            check(countShields(run) == 0, "escudos: roto en el acto 1, ya no lo llevas");
            run.nextAct();
            check(run.getAct() == 2 && countShields(run) == 1, "escudos: al empezar el acto 2 te dan otro");
            run.nextAct();
            check(run.getAct() == 3 && countShields(run) == 1, "escudos: sin romperlo, en el acto 3 sigue uno (no se apilan)");
            run.recordLife(0);
            AscentBattle.breakShield(run);
            check(run.getShieldsBroken() == 2 && countShields(run) == 0, "escudos: roto en el acto 3, se apunta el segundo");
            check(!run.nextAct() && countShields(run) == 0,
                    "escudos: despues del acto 3 no hay acto nuevo ni escudo nuevo");
        } finally {
            run.discard();
        }

        final AscentRun plain = demoRun(AscentRun.Mode.STANDARD);
        if (plain != null) {
            try {
                check(!plain.hasWards() && countShields(plain) == 0 && !plain.getCode().contains("-WD-"),
                        "escudos: sin la casilla, no empiezas con ninguno");
                plain.nextAct();
                check(countShields(plain) == 0, "escudos: sin la casilla, el acto 2 tampoco da uno");
            } finally {
                plain.discard();
            }
        }
    }

    /**
     * <b>Empezar con un preconstruido</b> (Ana, 28-11-2026,
     * {@link AscentPrecons}): la lista, el codigo que lo lleva y se lee igual,
     * y la run que empieza con sus cien cartas, su zona de mando y la carta
     * maldita desde la Ascension 3. Tambien uno de dos comandantes.
     */
    private static void preconDeSalida() {
        final java.util.List<forge.deck.Deck> all = AscentPrecons.all();
        final java.util.Set<String> hashes = new java.util.HashSet<>();
        for (final forge.deck.Deck d : all) {
            hashes.add(AscentSeed.commanderHash(d.getName()));
        }
        check(all.size() > 100 && hashes.size() == all.size(),
                "precon: " + all.size() + " preconstruidos con comandante, cada uno con su huella");
        if (all.isEmpty()) {
            return;
        }
        forge.deck.Deck pair = null;
        for (final forge.deck.Deck d : all) {
            if (d.getCommanders().size() > 1) {
                pair = d;
                break;
            }
        }
        final forge.deck.Deck one = all.get(all.size() / 2);
        final AscentSeed.Recipe r = AscentSeed.fresh(AscentRun.Mode.COMMANDER, 3, AscentSeedDeck.NO_COLOURS,
                null, null, AscentPool.ALL, true).withCopies(true).withWards(true).withPrecon(one.getName());
        final AscentSeed.Parsed leido = AscentSeed.parse(r.code());
        check(r.code().contains("-P.") && leido.ok() && leido.recipe.hasPrecon()
                        && AscentPrecons.find(leido.recipe) != null
                        && AscentPrecons.find(leido.recipe).getName().equals(one.getName())
                        && leido.recipe.melee && leido.recipe.copies && leido.recipe.wards
                        && !leido.recipe.hasCommander() && leido.recipe.code().equals(r.code())
                        && leido.recipe.withWards(false).hasPrecon() && leido.recipe.withMelee(false).hasPrecon(),
                "precon: el codigo lo lleva (" + r.code() + ") y se lee con el mismo mazo");
        check(!r.withDeck(AscentSeedDeck.NO_COLOURS, null).hasPrecon()
                        && !AscentSeed.fresh(AscentRun.Mode.STANDARD, 0, AscentSeedDeck.NO_COLOURS, null, AscentPool.ALL)
                        .withPrecon(one.getName()).hasPrecon(),
                "precon: elegir el mio lo quita, y en Estandar no hay");

        for (final forge.deck.Deck d : pair == null ? java.util.List.of(one) : java.util.List.of(one, pair)) {
            final AscentRun run;
            try {
                run = AscentRun.beginPrecon(r.withPrecon(d.getName()));
            } catch (final RuntimeException e) {
                fail("precon: no se ha podido empezar la run con " + d.getName() + ": " + e);
                continue;
            }
            try {
                final forge.deck.Deck mine = AscentDecks.load(run);
                final int expected = d.getMain().countAll();
                boolean sameCommanders = mine != null && mine.getCommanders().size() == d.getCommanders().size();
                if (sameCommanders) {
                    for (final forge.item.PaperCard c : d.getCommanders()) {
                        boolean found = false;
                        for (final forge.item.PaperCard m : mine.getCommanders()) {
                            found |= m.getName().equals(c.getName());
                        }
                        sameCommanders &= found;
                    }
                }
                check(run.getMode() == AscentRun.Mode.COMMANDER && !run.isFromCode() && run.isMelee()
                                && run.allowsCopies() && run.hasWards() && run.getCode().contains("-P."),
                        "precon: " + d.getName() + ": run de Commander nueva (sube la Ascension) con sus casillas");
                check(mine != null && sameCommanders && mine.getMain().countAll() == expected
                                && mine.getMain().contains(
                                        forge.model.FModel.getMagicDb().getCommonCards().getCard("Millstone")),
                        "precon: " + d.getName() + ": " + d.getCommanders().size() + " comandante(s), "
                                + (mine == null ? "sin mazo" : mine.getMain().countAll()) + " de " + expected
                                + " cartas, con la maldita de la Ascension 3");
            } finally {
                run.discard();
            }
        }
    }

    private static int countShields(final AscentRun run) {
        int n = 0;
        for (final AscentRelic r : run.relics()) {
            if (AscentRelics.isShield(r)) {
                n++;
            }
        }
        return n;
    }

    private static void check(final boolean good, final String msg) {
        if (good) {
            ok(msg);
        } else {
            fail(msg);
        }
    }

    /**
     * Patient Shell abarata a tu comandante: en Estandar seria un premio vacio,
     * asi que no puede salir. El filtro en si lo prueba {@link PatientShellCheck};
     * esto mira que el SORTEO lo use.
     */
    private static void conchaSoloEnCommander() {
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("concha: no se ha podido montar la run de prueba");
            return;
        }
        try {
            boolean sale = false;
            for (int i = 0; i < 300; i++) {
                final AscentRelic r = AscentRewards.relic(run, AscentRelic.Rarity.RARE, new Random(i));
                sale |= r != null && AscentRelics.PATIENT_SHELL.equals(r.getId());
            }
            check(!sale, "concha: la que abarata al comandante no sale en Estandar (300 sorteos)");
        } finally {
            run.discard();
        }
    }

    private static AscentRun demoRun(final AscentRun.Mode mode) {
        try {
            return AscentRun.begin(mode, 0, mode == AscentRun.Mode.COMMANDER ? 40 : 20, null);
        } catch (final RuntimeException e) {
            System.out.println("  [MAL]  no se ha podido empezar una run: " + e);
            return null;
        }
    }

    /** El primer nodo de ese tipo del mapa actual, o {@code null}. */
    /**
     * Ningun mazo de fichas en una mesa de cuatro (forge.neo.match.TokenDecks,
     * Discord 28-10-2026: un rival de fichas hundio una partida del Coliseo).
     * Que el detector marque algunos preconstruidos —ni ninguno (no detecta
     * nada) ni la mitad (quitaria medio pozo)— y que las mesas de varias runs
     * no sienten ninguno.
     */
    private static void mesasSinFichas() {
        final List<forge.deck.Deck> pozo = AscentBattle.pool(AscentRun.Mode.COMMANDER);
        final List<String> marcados = new ArrayList<>();
        for (final forge.deck.Deck d : pozo) {
            if (forge.neo.match.TokenDecks.isHeavy(d)) {
                marcados.add(AscentBattle.name(d));
            }
        }
        if (marcados.isEmpty() || marcados.size() * 4 > pozo.size()) {
            fail("fichas: el detector marca " + marcados.size() + " de " + pozo.size() + " preconstruidos");
            return;
        }
        int mesas = 0;
        for (int i = 0; i < 8; i++) {
            final AscentRun run;
            try {
                run = AscentRun.begin(AscentRun.Mode.COMMANDER, 0, 40, null, null, AscentSeedDeck.NO_COLOURS,
                        AscentPool.ALL, true);
            } catch (final RuntimeException e) {
                fail("fichas: no se ha podido empezar la run: " + e);
                return;
            }
            try {
                for (int r = 0; r < AscentMap.ROWS; r++) {
                    for (final AscentNode n : run.map().row(r)) {
                        if (n.getKind() != AscentNode.Kind.MELEE) {
                            continue;
                        }
                        mesas++;
                        for (final AscentBattle.Rival rival : AscentBattle.plan(run, n).rivals) {
                            if (forge.neo.match.TokenDecks.isHeavy(rival.deck)) {
                                fail("fichas: una mesa sienta " + AscentBattle.name(rival.deck) + " ("
                                        + forge.neo.match.TokenDecks.tokenMakers(rival.deck) + " cartas de fichas)");
                                return;
                            }
                        }
                    }
                }
            } finally {
                run.discard();
            }
        }
        ok("fichas: " + marcados.size() + " de " + pozo.size() + " preconstruidos son de fichas (p. ej. "
                + String.join(", ", marcados.subList(0, Math.min(3, marcados.size())))
                + ") y ninguna de " + mesas + " mesas sienta uno");
        // Los comandantes que el Coliseo y el torneo de la Quest pueden sortear.
        int conocidos = 0;
        int caben = 0;
        for (final forge.item.PaperCard c : AscentSeedDeck.commanderPool()) {
            if (AscentSynergy.knows(c)) {
                conocidos++;
                if (forge.neo.quest.NeoCommanderDuels.fitsTable(c)) {
                    caben++;
                }
            }
        }
        if (caben * 2 < conocidos) {
            fail("fichas: solo " + caben + " de " + conocidos + " comandantes caben en una mesa de cuatro");
        } else {
            ok("fichas: " + caben + " de " + conocidos + " comandantes caben en el Coliseo y el torneo"
                    + " (los demas crean fichas ellos mismos)");
        }
    }

    /**
     * El tema de tribu de un comandante que la matriz no conoce (31-10-2026,
     * {@link AscentTheme}): Munda sale con Allies, el mazo sigue entero y en su
     * bracket, y uno que la matriz SI conoce (Edgar Markov) no se toca.
     */
    private static void temaDeTribu() {
        final forge.item.PaperCard munda = forge.model.FModel.getMagicDb().getCommonCards()
                .getCard("Munda, Ambush Leader");
        if (munda == null || AscentSynergy.knows(munda)) {
            ok("tema: Munda no esta o ya la conoce la matriz; nada que comprobar");
            return;
        }
        final java.util.Set<String> theme = AscentTheme.themeOf(munda, null);
        if (!theme.contains("Ally")) {
            fail("tema: el de Munda deberia llevar Ally y es " + theme);
            return;
        }
        final forge.deck.Deck d = AscentSeedDeck.generate(AscentRun.Mode.COMMANDER, munda, "tema");
        int allies = 0;
        int lands = 0;
        for (final java.util.Map.Entry<forge.item.PaperCard, Integer> e : d.getMain()) {
            if (e.getKey().getRules().getType().isLand()) {
                lands += e.getValue();
            } else if (e.getKey().getRules().getType().getCreatureTypes().contains("Ally")) {
                allies += e.getValue();
            }
        }
        final forge.deck.Deck whole = new forge.deck.Deck("tema");
        whole.getMain().addAll(d.getMain());
        whole.getOrCreate(forge.deck.DeckSection.Commander).addAll(d.get(forge.deck.DeckSection.Commander));
        final int bracket = forge.deck.CommanderBracketCalculator.calculate(whole).bracket();
        if (d.getMain().countAll() != AscentSeedDeck.COMMANDER_SIZE || allies < 5 || bracket > 2
                || lands < 20) {
            fail("tema: Munda con " + allies + " Allies, " + d.getMain().countAll() + " cartas, " + lands
                    + " tierras y bracket " + bracket);
        } else {
            ok("tema: Munda sale con " + allies + " Allies, " + lands + " tierras y bracket " + bracket);
        }
        temaDePreparar();
    }

    /**
     * La curva y las tierras del mazo de salida de Commander tras el recorte a 60
     * (Ana, 03-11-2026: "que con ese recorte se quede buena curva de mana y n de
     * tierras"). Con comandantes que la matriz conoce y que no.
     */
    /**
     * Ni una rara ni mitica en el mazo de salida de Estandar, en MUCHOS mazos
     * (la sonda de rejugabilidad mira 40). Se juzga la CARTA, no la impresion:
     * desde el 30-10-2026 tu arte favorito entra en tu mazo sea de la rareza
     * que sea ({@code AscentArt.forDeck}), y con un favorito de Secret Lair
     * esto se ponia en rojo de tarde en tarde y solo en el ordenador que lo
     * tenia (ver {@link AscentBattle#rareCard}).
     */
    private static void salidaSinRaras() {
        final int runs = Integer.getInteger("neo.ascent.check.rareRuns", 200);
        final List<String> raras = new ArrayList<>();
        for (int i = 0; i < runs; i++) {
            final forge.deck.Deck d = AscentSeedDeck.generate(AscentRun.Mode.STANDARD, null, "raras-" + i);
            for (final java.util.Map.Entry<PaperCard, Integer> e : d.getMain()) {
                if (AscentBattle.rareCard(e.getKey())) {
                    raras.add(e.getKey().getName() + " (" + e.getKey().getEdition() + ", "
                            + e.getKey().getRarity() + ")");
                }
            }
        }
        if (raras.isEmpty()) {
            ok("salida de Estandar: " + runs + " mazos y ni una carta rara ni mitica");
        } else {
            fail("salida de Estandar: " + raras.size() + " raras/miticas en " + runs + " mazos: "
                    + String.join(" · ", raras.subList(0, Math.min(8, raras.size()))));
        }

        // Y tu arte favorito no endurece al rival: el mismo mazo con la
        // Reassembling Skeleton de Secret Lair (rara) que con la de M19.
        PaperCard sld = null;
        for (final PaperCard p : forge.model.FModel.getMagicDb().getCommonCards()
                .getAllCards("Reassembling Skeleton")) {
            if ("SLD".equals(p.getEdition()) && p.getRarity() == forge.card.CardRarity.Rare) {
                sld = p;
            }
        }
        if (sld == null) {
            ok("favorito raro: no hay Reassembling Skeleton rara de SLD con la que probarlo");
            return;
        }
        final forge.deck.Deck fav = new forge.deck.Deck("favorito");
        fav.getMain().add(sld, 4);
        final boolean tuyo = AscentBattle.power(fav, true) == 0;
        // Y en los rivales tampoco cuenta el dibujo (17-12-2026): sus mazos sin
        // expansion escrita toman la de los Ajustes. Ver StablePrint.
        final boolean rival = AscentBattle.power(fav) == 0;
        if (tuyo && rival) {
            ok("favorito raro: cuenta como la carta (infrecuente), en tu mazo y al ordenar a los rivales");
        } else {
            fail("favorito raro: tu mazo " + AscentBattle.power(fav, true) + ", rival " + AscentBattle.power(fav));
        }
    }

    private static void curvaDeSalida() {
        final String[] names = {"Krenko, Mob Boss", "Meren of Clan Nel Toth", "Atraxa, Praetors' Voice",
                "Codie, Ravenous Codex", "Tam, the Possibility", "Munda, Ambush Leader"};
        for (final String n : names) {
            final forge.item.PaperCard cmd = forge.model.FModel.getMagicDb().getCommonCards().getCard(n);
            if (cmd == null) {
                continue;
            }
            final forge.deck.Deck d = AscentSeedDeck.generate(AscentRun.Mode.COMMANDER, cmd, "curva");
            int lands = 0;
            int spells = 0;
            int cmcSum = 0;
            final int[] curve = new int[7];
            for (final java.util.Map.Entry<forge.item.PaperCard, Integer> e : d.getMain()) {
                if (e.getKey().getRules().getType().isLand()) {
                    lands += e.getValue();
                    continue;
                }
                final int cmc = e.getKey().getRules().getManaCost().getCMC();
                curve[Math.min(6, cmc)] += e.getValue();
                spells += e.getValue();
                cmcSum += cmc * e.getValue();
            }
            final double avg = spells == 0 ? 0 : (double) cmcSum / spells;
            final String what = n + ": " + lands + " tierras, curva 0-6+ " + java.util.Arrays.toString(curve)
                    + String.format(java.util.Locale.ROOT, ", media %.2f", avg);
            // Las caras dependen del mazo real de origen (al azar): con Meren
            // salieron 2 de coste 4+ en una vuelta y 14 en otra, asi que eso no
            // se exige. Lo que se vigila es que el recorte no se quede solo con
            // lo barato, como antes: media 1,6-2,0. Eso lo dice la media.
            if (lands < 22 || lands > 26 || avg < 2.0 || avg > 3.6) {
                fail("curva: " + what);
            } else {
                ok("curva: " + what);
            }
        }
    }

    /**
     * Y un tema que no es tribu (02-11-2026, {@link CommanderTheme}): Codie,
     * Ravenous Codex copia los hechizos preparados, y su mazo de salida tiene
     * que llevar criaturas con preparar.
     */
    private static void temaDePreparar() {
        final forge.item.PaperCard codie = forge.model.FModel.getMagicDb().getCommonCards()
                .getCard("Codie, Ravenous Codex");
        if (codie == null || AscentSynergy.knows(codie)) {
            ok("tema: Codie no esta o ya la conoce la matriz; nada que comprobar");
            return;
        }
        final forge.deck.Deck d = AscentSeedDeck.generate(AscentRun.Mode.COMMANDER, codie, "tema");
        int prepare = 0;
        for (final java.util.Map.Entry<forge.item.PaperCard, Integer> e : d.getMain()) {
            if (e.getKey().getRules().getSplitType() == forge.card.CardSplitType.Prepare) {
                prepare += e.getValue();
            }
        }
        if (d.getMain().countAll() != AscentSeedDeck.COMMANDER_SIZE || prepare < 5) {
            fail("tema: Codie con " + prepare + " cartas de preparar y " + d.getMain().countAll() + " cartas");
        } else {
            ok("tema: Codie sale con " + prepare + " cartas de preparar");
        }
        // Y lo que no es criatura (03-11-2026): Tam, the Possibility y sus planeswalkers.
        final forge.item.PaperCard tam = forge.model.FModel.getMagicDb().getCommonCards()
                .getCard("Tam, the Possibility");
        if (tam == null || AscentSynergy.knows(tam)) {
            ok("tema: Tam no esta o ya la conoce la matriz; nada que comprobar");
            return;
        }
        final forge.deck.Deck dt = AscentSeedDeck.generate(AscentRun.Mode.COMMANDER, tam, "tema");
        int walkers = 0;
        for (final java.util.Map.Entry<forge.item.PaperCard, Integer> e : dt.getMain()) {
            if (e.getKey().getRules().getType().isPlaneswalker()) {
                walkers += e.getValue();
            }
        }
        if (dt.getMain().countAll() != AscentSeedDeck.COMMANDER_SIZE || walkers < 2) {
            fail("tema: Tam con " + walkers + " planeswalkers y " + dt.getMain().countAll() + " cartas");
        } else {
            ok("tema: Tam sale con " + walkers + " planeswalkers");
        }
    }

    /**
     * Cerrar el juego a mitad de una partida (Ana, 28-10-2026): la marca se
     * guarda en disco antes de jugar, sobrevive a recargar la run, se borra al
     * acabar y con la run.
     */
    private static void cerrarAMedias() {
        final AscentRun run;
        try {
            run = AscentRun.begin(AscentRun.Mode.STANDARD, 0, 20, null);
        } catch (final RuntimeException e) {
            fail("a medias: no se ha podido empezar la run: " + e);
            return;
        }
        final AscentNode nodo = run.available().get(0);
        final boolean antes = run.wasInterrupted();
        run.markFighting(nodo);
        final AscentRun leida = AscentRun.current();
        final boolean guardada = leida != null && leida.wasInterrupted();
        leida.clearFighting();
        final boolean borrada = !AscentRun.current().wasInterrupted();
        leida.markFighting(nodo);
        leida.discard();
        run.discard();
        final boolean sinRastro = forge.neo.NeoSettings.get("ascent.fighting", null) == null;
        if (!antes && guardada && borrada && sinRastro) {
            ok("a medias: la partida en curso se apunta en disco, se lee al volver, se borra al acabar y con la run");
        } else {
            fail("a medias: antes " + antes + ", guardada " + guardada + ", borrada " + borrada
                    + ", sin rastro " + sinRastro);
        }
    }

    /**
     * Los rivales con mazo generado (AscentGenerated, Ana 28-10-2026): el acto
     * 1 sigue con preconstruidos; el acto 3 los lleva generados, legales y sin
     * fichas; el jefe a bracket 4 con Ascension 5; y la misma semilla da el
     * mismo mazo (es lo que deja que el reto del dia sea igual para todos).
     */
    /**
     * La pareja de mando ELEGIDA esta en el mazo de salida (Discord, 28-10-2026:
     * Jenny Flint sin Madame Vastra). Con Jenny el mazo de los dos sale vacio
     * (la matriz de mazos reales no conoce a ninguna) y la pareja se perdia en
     * el recorte. Tambien un Background (Burakos) y un "Partner with" que si
     * conoce (Alisaie).
     */
    private static void parejaDeMando() {
        if (AscentDeckgenProbe.partners()) {
            ok("pareja: Jenny con Madame Vastra, Burakos con su Background y Alisaie con Alphinaud, en la zona de mando");
        } else {
            fail("pareja: alguna run empieza sin la pareja elegida en la zona de mando (ver [pareja] arriba)");
        }
    }

    /**
     * Aetherflux Reservoir, fuera de los rivales desde el acto 2 (Discord,
     * 12-12-2026) y SIN tocar el mazo que llega: puede ser un preconstruido de
     * Forge, y quitarsela ahi se la quitaria tambien a quien lo juegue.
     */
    private static void cartaVetadaAlRival() {
        final String vetada = "Aetherflux Reservoir";
        final forge.item.PaperCard carta = forge.model.FModel.getMagicDb().getCommonCards().getCard(vetada);
        forge.deck.Deck base = null;
        for (final forge.deck.Deck d : AscentBattle.pool(AscentRun.Mode.COMMANDER)) {
            if (d.getMain().countByName(vetada) == 0
                    && forge.deck.DeckFormat.Commander.getDeckConformanceProblem(d) == null) {
                base = d;
                break;
            }
        }
        if (carta == null || base == null) {
            fail("vetada: falta la carta o un preconstruido con que probarla");
            return;
        }
        final forge.deck.Deck con = new forge.deck.Deck(base, base.getName());
        for (final java.util.Map.Entry<forge.item.PaperCard, Integer> e : base.getMain()) {
            if (!e.getKey().getRules().getType().isLand()) {
                con.getMain().remove(e.getKey(), 1);
                con.getMain().add(carta, 1);
                break;
            }
        }
        final AscentRun.Mode modo = AscentRun.Mode.COMMANDER;
        final forge.deck.Deck limpio = AscentBattle.withoutBanned(con, modo, 2, false);
        final boolean fuera = limpio.getMain().countByName(vetada) == 0
                && AscentBattle.withoutBanned(con, modo, 3, false).getMain().countByName(vetada) == 0
                && AscentBattle.withoutBanned(con, modo, 1, true).getMain().countByName(vetada) == 0;
        final boolean entero = limpio.getMain().countAll() == con.getMain().countAll()
                && limpio.getName().equals(con.getName())
                && limpio.has(forge.deck.DeckSection.Commander)
                && forge.deck.DeckFormat.Commander.getDeckConformanceProblem(limpio) == null;
        final boolean intacto = con.getMain().countByName(vetada) == 1
                && AscentBattle.withoutBanned(con, modo, 1, false) == con
                && AscentBattle.withoutBanned(base, modo, 3, false) == base;
        if (fuera && entero && intacto) {
            ok("vetada: " + vetada + " no la lleva ningun rival desde el acto 2 (ni en el infinito), con una "
                    + "basica en su sitio y sin tocar el mazo de origen");
        } else {
            fail("vetada: fuera " + fuera + ", entero y legal " + entero + ", origen intacto " + intacto);
        }
    }

    private static void mazosGenerados() {
        final AscentRun run;
        try {
            run = AscentRun.begin(AscentRun.Mode.COMMANDER, AscentGenerated.BOSS_BRACKET_FROM, 40, null, null,
                    AscentSeedDeck.NO_COLOURS, AscentPool.ALL, false);
        } catch (final RuntimeException e) {
            fail("generados: no se ha podido empezar la run: " + e);
            return;
        }
        try {
            final AscentBattle.Plan uno = AscentBattle.plan(run, firstOfKind(run, AscentNode.Kind.COMBAT));
            final boolean actoUnoPrecon = !esGenerado(uno.rivals.get(0).deck);
            final Random rnd = new Random(20261028L);
            for (int act = 1; act < AscentRun.ACTS; act++) {
                if (!walkToBoss(run, rnd) || run.advance() != AscentRun.Step.NEXT_ACT) {
                    fail("generados: no se ha llegado al acto " + (act + 1));
                    return;
                }
            }
            final AscentNode combate = firstOfKind(run, AscentNode.Kind.COMBAT);
            final long t0 = System.currentTimeMillis();
            final forge.deck.Deck rival = AscentBattle.plan(run, combate).rivals.get(0).deck;
            final long ms = System.currentTimeMillis() - t0;
            final forge.deck.Deck otraVez = AscentBattle.plan(run, combate).rivals.get(0).deck;
            final forge.deck.Deck jefe = AscentBattle.plan(run, run.map().boss()).rivals.get(0).deck;
            final boolean bien = esGenerado(rival) && esGenerado(jefe)
                    && forge.deck.DeckFormat.Commander.getDeckConformanceProblem(rival) == null
                    && !forge.neo.match.TokenDecks.isHeavy(rival)
                    && AscentDeckgenProbe.print(rival).equals(AscentDeckgenProbe.print(otraVez));
            // La misma semilla, generada de nuevo sin cache: el mismo mazo.
            final forge.item.PaperCard cmd = rival.get(forge.deck.DeckSection.Commander).get(0);
            final boolean igual = AscentDeckgenProbe.print(AscentGenerated.generate(cmd, 4242L, 4))
                    .equals(AscentDeckgenProbe.print(AscentGenerated.generate(cmd, 4242L, 4)));
            if (actoUnoPrecon && bien && igual) {
                ok("generados: acto 1 con preconstruido (" + AscentBattle.name(uno.rivals.get(0).deck)
                        + "); acto 3 con generado (" + AscentBattle.name(rival) + ", " + ms + " ms), jefe "
                        + AscentBattle.name(jefe) + "; la misma semilla da el mismo mazo");
            } else {
                fail("generados: acto 1 precon " + actoUnoPrecon + ", acto 3 " + AscentBattle.name(rival)
                        + " / jefe " + AscentBattle.name(jefe) + " bien " + bien + ", misma semilla " + igual);
            }
        } finally {
            run.discard();
        }
    }

    /** Un rival generado se llama como su comandante; un preconstruido, no. */
    private static boolean esGenerado(final forge.deck.Deck d) {
        return d != null && d.has(forge.deck.DeckSection.Commander)
                && d.get(forge.deck.DeckSection.Commander).toFlatList().stream()
                        .anyMatch(c -> c.getName().equals(d.getName()));
    }

    private static AscentNode firstOfKind(final AscentRun run, final AscentNode.Kind kind) {
        final AscentMap map = run.map();
        for (int r = 0; r < AscentMap.ROWS; r++) {
            for (final AscentNode n : map.row(r)) {
                if (n.getKind() == kind) {
                    return n;
                }
            }
        }
        return null;
    }

    /** Un nodo del mapa que NO este entre los accesibles, para probar que no deja entrar. */
    private static AscentNode farFrom(final AscentRun run, final List<AscentNode> allowed) {
        final Set<String> ok = new HashSet<>(keys(allowed));
        final AscentMap map = run.map();
        for (int r = AscentMap.ROWS - 1; r >= 0; r--) {
            for (final AscentNode n : map.row(r)) {
                if (!ok.contains(n.key()) && !n.isCleared()) {
                    return n;
                }
            }
        }
        return null;
    }

    private static List<String> keys(final List<AscentNode> nodes) {
        final List<String> out = new ArrayList<>();
        for (final AscentNode n : nodes) {
            out.add(n.key());
        }
        return out;
    }

    private static boolean sameCards(final List<PaperCard> a, final List<PaperCard> b) {
        if (a.size() != b.size()) {
            return false;
        }
        for (int i = 0; i < a.size(); i++) {
            if (!a.get(i).getName().equals(b.get(i).getName())) {
                return false;
            }
        }
        return true;
    }

    /**
     * La potencia media del escalon {@code tier} del pozo.
     *
     * <p>Los limites los da {@link AscentBattle#tierRange}, no se recalculan
     * aqui: medir con un reparto distinto del que usa el juego seria medir otra
     * cosa — y daria por buena una curva que en la partida no existe.
     */
    private static double averagePower(final List<Deck> pool, final int tier) {
        final int[] range = AscentBattle.tierRange(pool.size(), tier);
        double sum = 0;
        for (int i = range[0]; i < range[1]; i++) {
            sum += AscentBattle.power(pool.get(i));
        }
        return sum / (range[1] - range[0]);
    }

    // ------------------------------------------------------------------
    //  Los hitos (el plan de Ascenso)
    // ------------------------------------------------------------------

    /**
     * Que los desbloqueos por hitos hagan lo que dicen.
     *
     * <p>Aqui hay <b>tres</b> fallos posibles y ninguno da error ni se ve
     * jugando, que es exactamente por lo que esto existe:
     *
     * <ol>
     *   <li>Que algo bloqueado <b>salga igual</b>. El jugador no puede notarlo:
     *       no sabe que no deberia estar viendolo.</li>
     *   <li>Que un hito no salte nunca — o que salte siempre. Lo primero deja
     *       contenido enterrado para siempre; lo segundo lo regala.</li>
     *   <li>Que los hitos se vayan con la derrota. Es el mismo fallo del que
     *       nacio {@link AscentUnlocks}: sin error, sin aviso, y el modo deja
     *       de progresar.</li>
     * </ol>
     */
    private static void hitos() {
        // 1. Sin ningun hito, nada bloqueado puede aparecer. Y se mira por el
        //    camino de verdad (AscentEvent.of sobre el mapa entero), no
        //    llamando a pool() y dandolo por bueno: el fallo que esto caza es
        //    justo que un sorteo lea el catalogo entero por su cuenta.
        AscentUnlocks.grantForTest();
        final List<AscentEvent> sinHitos = AscentEvent.pool();
        final List<AscentEvent> todos = AscentEvent.all();
        final int bloqueados = todos.size() - sinHitos.size();
        if (bloqueados <= 0) {
            fail("hitos: no hay ni un evento detras de un hito — el sistema no abre nada");
        } else {
            ok("hitos: de " + todos.size() + " eventos, " + bloqueados
                    + " estan detras de un hito y no salen sin el");
        }

        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("hitos: no se ha podido montar la run de prueba");
            return;
        }
        boolean colado = false;
        for (int r = 0; r < AscentMap.ROWS; r++) {
            for (final AscentNode n : run.map().row(r)) {
                if (AscentEvent.of(run, n).getGate() != null) {
                    colado = true;
                }
            }
        }
        if (colado) {
            fail("hitos: por el mapa sale un evento que todavia no esta desbloqueado");
        } else {
            ok("hitos: sin ningun hito, el mapa entero no saca ni un evento bloqueado");
        }

        // 2. Con todos los hitos, el pozo es el catalogo entero. Lo contrario
        //    seria contenido inalcanzable: un hito que promete algo que nunca
        //    llega.
        AscentUnlocks.grantForTest(AscentFeat.values());
        if (AscentEvent.pool().size() == todos.size()) {
            ok("hitos: con todos conseguidos salen los " + todos.size() + " eventos");
        } else {
            fail("hitos: con todos conseguidos siguen faltando "
                    + (todos.size() - AscentEvent.pool().size()) + " eventos");
        }

        // 3. Ningun hito puede quedarse sin abrir nada: seria una promesa
        //    vacia, y el resumen la anunciaria igual.
        final Set<AscentFeat> abren = new HashSet<>();
        for (final AscentEvent e : todos) {
            if (e.getGate() != null) {
                abren.add(e.getGate());
            }
        }
        final List<String> vacios = new ArrayList<>();
        for (final AscentFeat f : AscentFeat.values()) {
            if (!abren.contains(f)) {
                vacios.add(f.getId());
            }
        }
        if (vacios.isEmpty()) {
            ok("hitos: los " + AscentFeat.values().length + " abren algo de verdad");
        } else {
            fail("hitos: no abren nada: " + String.join(", ", vacios));
        }

        // 4. Sus textos existen en los dos sitios donde se ven.
        boolean textos = true;
        for (final AscentFeat f : AscentFeat.values()) {
            if (!hasText(f.getNameKey()) || !hasText(f.getOpensKey())) {
                fail("hitos: a " + f.getId() + " le falta el nombre o el 'que abre'");
                textos = false;
            }
        }
        if (textos) {
            ok("hitos: todos tienen nombre y dicen que abren");
        }

        // 5. Cada hito salta con su condicion, y NO con una run vacia. Las dos
        //    mitades hacen falta: un hito que no salta nunca entierra su
        //    contenido, y uno que salta siempre lo regala en la primera run.
        AscentUnlocks.grantForTest();
        final AscentSummary nada = AscentSummary.of(run, false, false);
        final List<String> saltanSolos = new ArrayList<>();
        for (final AscentFeat f : AscentFeat.values()) {
            if (f.earnedBy(nada)) {
                saltanSolos.add(f.getId());
            }
        }
        if (saltanSolos.isEmpty()) {
            ok("hitos: ninguno se consigue con una run recien empezada y perdida");
        } else {
            fail("hitos: se regalan sin hacer nada: " + String.join(", ", saltanSolos));
        }

        run.nextAct();
        if (AscentFeat.REACH_ACT_2.earnedBy(AscentSummary.of(run, false, false))) {
            ok("hitos: el primer escalon salta al llegar al acto 2, aunque se pierda");
        } else {
            fail("hitos: el primer escalon no salta en el acto 2");
        }
        if (AscentFeat.FIRST_WIN.earnedBy(AscentSummary.of(run, true, false))
                && !AscentFeat.FIRST_WIN.earnedBy(AscentSummary.of(run, false, false))) {
            ok("hitos: 'ascenso completado' pide ganar, y solo ganar");
        } else {
            fail("hitos: 'ascenso completado' no distingue ganar de perder");
        }

        int puestas = 0;
        for (final AscentRelic relic : AscentRelics.all()) {
            if (puestas < 6 && run.addRelic(relic)) {
                puestas++;
            }
        }
        if (AscentFeat.HOARDER.earnedBy(AscentSummary.of(run, false, false))) {
            ok("hitos: el coleccionista salta con " + puestas + " reliquias");
        } else {
            fail("hitos: el coleccionista no salta con " + puestas + " reliquias");
        }

        // 6. record() apunta solo los NUEVOS, y a la segunda vez no repite: un
        //    cartel de "¡hito conseguido!" por algo que ya tenias deja de
        //    significar nada.
        AscentUnlocks.grantForTest();
        final AscentSummary buena = AscentSummary.of(run, true, false);
        final int primera = AscentUnlocks.record(buena).size();
        final int segunda = AscentUnlocks.record(buena).size();
        if (primera > 0 && segunda == 0) {
            ok("hitos: la primera vez se anuncian " + primera + ", la segunda ninguno");
        } else {
            fail("hitos: se han anunciado " + primera + " y luego " + segunda);
        }

        // 7. Y lo que de verdad importa: la derrota NO se los lleva. Es el
        //    mismo fallo por el que AscentUnlocks vive fuera del prefijo
        //    "ascent." — si estuviera dentro, discard() lo borraria y nadie se
        //    enteraria nunca.
        final Set<AscentFeat> antes = AscentUnlocks.feats();
        run.discard();
        if (AscentUnlocks.feats().equals(antes) && !antes.isEmpty()) {
            ok("hitos: perder la run NO se lleva los hitos (" + antes.size() + " siguen ahi)");
        } else {
            fail("hitos: la derrota se ha llevado hitos: " + antes.size()
                    + " -> " + AscentUnlocks.feats().size());
        }
    }

    // ------------------------------------------------------------------
    //  Solo unas expansiones (AscentPool)
    // ------------------------------------------------------------------

    /**
     * Una run "de Alpha a Fourth Edition" no puede traer UNA sola carta
     * moderna: ni en el mazo de salida, ni en los rivales convertidos, ni en
     * los premios. Pedido en Discord el 02-10-2026; lo que se rompe en silencio
     * es eso, una carta de 2025 colada por un sitio que nadie mira.
     */
    private static void expansiones() {
        combinacionesGuardadas();
        final AscentPool old = AscentPool.range("LEA", "4ED");
        final java.util.Set<String> codes = old.codes();
        final forge.card.CardDb db = FModel.getMagicDb().getCommonCards();

        // Las promos no cuentan: Media Inserts lleva fecha de 1995 y trae a Aang.
        final PaperCard aang = db.getCard("Aang, Air Nomad");
        final PaperCard solRing = db.getCard("Sol Ring");
        final PaperCard attorney = db.getCard("Demonic Attorney");
        if ((aang == null || !old.allows(aang)) && solRing != null && old.allows(solRing)
                && (attorney == null || !old.allows(attorney))
                && codes.contains("LEG") && !codes.contains("ICE")) {
            ok("pozo LEA-4ED: entran Sol Ring y Legends, no Aang (una promo con fecha vieja), ni Ice Age, ni las de apuesta");
        } else {
            fail("pozo LEA-4ED mal delimitado: codigos " + codes);
        }

        final List<PaperCard> cmds = AscentSeedDeck.commanderPool(old);
        int badCmd = 0;
        for (final PaperCard c : cmds) {
            if (!old.allows(c) || !codes.contains(c.getEdition())) {
                badCmd++;
            }
        }
        System.out.println("         (" + cmds.size() + " comandantes, " + old.spellCount()
                + " cartas; problema: " + old.problem(AscentRun.Mode.COMMANDER) + ")");
        if (!cmds.isEmpty() && badCmd == 0 && old.problem(AscentRun.Mode.COMMANDER) == null) {
            ok("pozo LEA-4ED: " + cmds.size() + " comandantes, todos de esas expansiones y con su impresion");
        } else {
            fail("pozo LEA-4ED: " + badCmd + " comandantes de fuera de " + cmds.size());
        }

        // El mazo de salida, en los dos modos y varias veces (el generador es azar).
        for (final AscentRun.Mode mode : AscentRun.Mode.values()) {
            int bad = 0;
            int wrongSize = 0;
            int noLands = 0;
            String example = null;
            for (int i = 0; i < 4; i++) {
                final Deck d = AscentSeedDeck.generate(mode, null, "prueba", 0,
                        AscentSeedDeck.NO_COLOURS, old);
                final int want = mode == AscentRun.Mode.COMMANDER ? 60 : 30;
                if (d.getMain().countAll() != want) {
                    wrongSize++;
                }
                int lands = 0;
                for (final Map.Entry<PaperCard, Integer> e : d.getMain()) {
                    if (e.getKey().getRules().getType().isLand()) {
                        lands += e.getValue();
                    }
                    if (!old.allows(e.getKey())) {
                        bad++;
                        example = e.getKey().getName();
                    }
                }
                for (final PaperCard c : d.getCommanders()) {
                    if (!old.allows(c)) {
                        bad++;
                        example = c.getName();
                    }
                }
                if (lands == 0) {
                    noLands++;
                }
            }
            if (bad == 0 && wrongSize == 0 && noLands == 0) {
                ok("pozo LEA-4ED: 4 mazos de salida de " + mode + " sin una carta de fuera, con su tamanyo y tierras");
            } else {
                fail("pozo LEA-4ED, mazo de salida " + mode + ": " + bad + " cartas de fuera (p. ej. "
                        + example + "), " + wrongSize + " de tamanyo raro, " + noLands + " sin tierras");
            }
        }

        // Los rivales: preconstruidos modernos, convertidos.
        for (final AscentRun.Mode mode : AscentRun.Mode.values()) {
            final List<Deck> rivals = AscentBattle.pool(mode);
            int bad = 0;
            int shrunk = 0;
            int offIdentity = 0;
            int looked = 0;
            String example = null;
            for (int i = 0; i < rivals.size(); i += Math.max(1, rivals.size() / 8)) {
                final Deck src = rivals.get(i);
                final Deck r = old.restrict(src, mode, new java.util.Random(i));
                looked++;
                if (r.getMain().countAll() != src.getMain().countAll()) {
                    shrunk++;
                }
                final forge.card.ColorSet id = mode == AscentRun.Mode.COMMANDER && !r.getCommanders().isEmpty()
                        ? r.getCommanders().get(0).getRules().getColorIdentity() : null;
                for (final PaperCard c : r.getCommanders()) {
                    if (!old.allows(c)) {
                        bad++;
                        example = c.getName();
                    }
                }
                for (final Map.Entry<PaperCard, Integer> e : r.getMain()) {
                    if (!old.allows(e.getKey())) {
                        bad++;
                        example = e.getKey().getName();
                    }
                    if (id != null && !e.getKey().getRules().getColorIdentity().hasNoColorsExcept(id)) {
                        offIdentity++;
                    }
                }
            }
            if (bad == 0 && shrunk == 0 && offIdentity == 0 && looked > 0) {
                ok("pozo LEA-4ED: " + looked + " rivales de " + mode
                        + " convertidos, sin una carta de fuera ni de otra identidad, y del mismo tamanyo");
            } else {
                fail("pozo LEA-4ED, rivales " + mode + ": " + bad + " de fuera (p. ej. " + example + "), "
                        + shrunk + " cambian de tamanyo, " + offIdentity + " fuera de identidad");
            }
        }

        // Los premios, y que el pozo se guarda con la run.
        final AscentRun run = AscentRun.begin(AscentRun.Mode.STANDARD, 0, 20, null,
                AscentSeedDeck.NO_COLOURS, old);
        try {
            final java.util.Random rnd = new java.util.Random(7);
            int bad = 0;
            int offered = 0;
            for (int i = 0; i < 10; i++) {
                for (final PaperCard c : AscentRewards.offer(run, i / 10.0, rnd, 3)) {
                    offered++;
                    if (!old.allows(c) || !codes.contains(c.getEdition())) {
                        bad++;
                    }
                }
            }
            if (offered > 0 && bad == 0) {
                ok("pozo LEA-4ED: " + offered + " cartas de premio, todas de esas expansiones y con su impresion");
            } else {
                fail("pozo LEA-4ED, premios: " + bad + " de fuera de " + offered);
            }
            final AscentRun again = AscentRun.current();
            if (again != null && old.equals(again.getPool())) {
                ok("pozo LEA-4ED: se guarda con la run y vuelve al recargarla");
            } else {
                fail("el pozo no sobrevive a recargar la run: " + (again == null ? null : again.getPool()));
            }
        } finally {
            discard(run);
        }

        // Una sola expansion pequenya no deja jugar, y "todas" no toca nada.
        final AscentPool tiny = AscentPool.set("DRK");
        final Deck any = AscentBattle.pool(AscentRun.Mode.STANDARD).get(0);
        if (tiny.problem(AscentRun.Mode.STANDARD) != null
                && AscentPool.set("LEG").problem(AscentRun.Mode.COMMANDER) == null
                && AscentPool.ALL.restrict(any, AscentRun.Mode.STANDARD, new java.util.Random(1)) == any
                && AscentPool.parse("").isAll() && AscentPool.parse(old.serialize()).equals(old)) {
            ok("pozo: The Dark sola no llega al minimo, Legends sola si; 'todas' no toca el mazo; se guarda y se lee igual");
        } else {
            fail("pozo: minimos o lectura mal (The Dark " + tiny.spellCount() + " cartas, problema "
                    + tiny.problem(AscentRun.Mode.STANDARD) + ")");
        }

        // Un bloque a medida (Discord, 03-10-2026: "manually choose the sets ...
        // an all-Marvel block, Zendikar, Eldrazi"). Elegidas en cualquier orden
        // son el mismo pozo; entra lo de las tres y nada mas; la carta se ve
        // con SU impresion del bloque; y la run vieja de "una sola" se lee igual.
        final AscentPool zen = AscentPool.sets(java.util.Arrays.asList("ROE", "ZEN", "WWK"));
        final AscentPool zenAgain = AscentPool.parse(zen.serialize());
        final PaperCard jace = FModel.getMagicDb().getCommonCards().getCard("Jace, the Mind Sculptor");
        final PaperCard emrakul = FModel.getMagicDb().getCommonCards().getCard("Emrakul, the Aeons Torn");
        final PaperCard cobra = FModel.getMagicDb().getCommonCards().getCard("Lotus Cobra");
        final PaperCard serra = FModel.getMagicDb().getCommonCards().getCard("Serra Angel");
        final boolean order = "set:ZEN,WWK,ROE".equals(zen.serialize()) && zen.equals(zenAgain)
                && zen.codes().size() == 3;
        final boolean inside = zen.allows(jace) && zen.allows(emrakul) && zen.allows(cobra) && !zen.allows(serra)
                && "WWK".equals(zen.printing(jace).getEdition()) && "ROE".equals(zen.printing(emrakul).getEdition());
        final boolean bigger = zen.spellCount() > AscentPool.set("ZEN").spellCount()
                && zen.problem(AscentRun.Mode.COMMANDER) == null;
        final boolean legacy = AscentPool.parse("set:LEG").equals(AscentPool.set("LEG"))
                && AscentPool.parse("set:LEG").sets.equals(java.util.Collections.singletonList("LEG"));
        final AscentPool none = AscentPool.parse("set:");
        final boolean empty = !none.isAll() && "ascent.pool.problem.none".equals(none.problem(AscentRun.Mode.STANDARD));
        final AscentPool marvel = AscentPool.sets(java.util.Arrays.asList("SPM", "SPE", "MAR", "MSH", "MSC"));
        final boolean marvelOk = marvel.problem(AscentRun.Mode.COMMANDER) == null;
        if (order && inside && bigger && legacy && empty && marvelOk) {
            ok("pozo a medida: Zendikar+Worldwake+Eldrazi en cualquier orden es el mismo (" + zen.spellCount()
                    + " cartas), Jace con su arte de WWK y Serra Angel fuera; 'set:LEG' de antes se lee igual;"
                    + " 'set:' vacio pide elegir; el bloque Marvel se puede jugar (" + marvel.spellCount() + " cartas, "
                    + marvel.commanderCount() + " comandantes)");
        } else {
            fail("pozo a medida: orden " + order + ", dentro " + inside + ", mayor " + bigger + ", antiguo " + legacy
                    + ", vacio " + empty + ", Marvel " + marvelOk + " (" + zen.serialize() + ")");
        }

        // Las Un-sets (Discord, 27-11-2026): se eligen una a una, el desde/hasta
        // no las mete salvo que se pida, solo Un-sets avisa sin impedir, y las
        // pegatinas, Attractions y Contraptions no entran en el pozo.
        final boolean pickable = AscentPool.pickableEditions().stream().anyMatch(e -> "UGL".equals(e.getCode()))
                && AscentPool.editions().stream().noneMatch(e -> "UGL".equals(e.getCode()));
        final AscentPool plainRange = AscentPool.range("MIR", "USG");
        final AscentPool unRange = AscentPool.range("MIR", "USG", true);
        final boolean rangeUn = !plainRange.codes().contains("UGL") && unRange.codes().contains("UGL")
                && AscentPool.parse(unRange.serialize()).equals(unRange) && unRange.serialize().endsWith(":un")
                && !AscentPool.parse(plainRange.serialize()).withUn;
        final boolean warn = AscentPool.sets(java.util.Arrays.asList("UST")).warning() != null
                && AscentPool.sets(java.util.Arrays.asList("FDN", "UST")).warning() == null
                && plainRange.warning() == null;
        final AscentPool unf = AscentPool.sets(java.util.Arrays.asList("FDN", "UNF"));
        PaperCard piece = null;
        PaperCard plainUn = null;
        for (final PaperCard p : FModel.getMagicDb().getCommonCards().getAllCards()) {
            if (!"UNF".equals(p.getEdition())) {
                continue;
            }
            if (piece == null && AscentPool.needsUnPieces(p)) {
                piece = p;
            } else if (plainUn == null && !AscentPool.needsUnPieces(p) && p.getRules() != null
                    && !p.getRules().getType().isLand()) {
                plainUn = p;
            }
        }
        final boolean pieces = piece != null && !unf.allows(piece) && plainUn != null && unf.allows(plainUn);
        final boolean unPlayable = unf.problem(AscentRun.Mode.COMMANDER) == null
                && unf.problem(AscentRun.Mode.STANDARD) == null;
        if (pickable && rangeUn && warn && pieces && unPlayable) {
            ok("Un-sets: se eligen una a una y no en el desde/hasta salvo con la casilla (Mirage-Urza's Saga + Un"
                    + " mete Unglued); solo Un-sets avisa; " + piece.getName() + " fuera del pozo y "
                    + plainUn.getName() + " dentro; Foundations + Unfinity se juega (" + unf.spellCount() + " cartas)");
        } else {
            fail("Un-sets: elegibles " + pickable + ", rango " + rangeUn + ", aviso " + warn + ", piezas " + pieces
                    + " (" + piece + " / " + plainUn + "), jugable " + unPlayable);
        }

        // Una expansion al azar (Discord, 08-10-2026): siempre una que de para
        // una run en los dos modos, y otro toque da otra.
        final java.util.Random dice = new java.util.Random(8);
        final List<String> drawn = new ArrayList<>();
        boolean playable = true;
        String previous = null;
        for (int i = 0; i < 4; i++) {
            final AscentRun.Mode m = i % 2 == 0 ? AscentRun.Mode.STANDARD : AscentRun.Mode.COMMANDER;
            final String code = AscentPool.randomSet(m, dice, previous);
            playable &= code != null && !code.equals(previous) && AscentPool.set(code).problem(m) == null;
            drawn.add(code + (m == AscentRun.Mode.COMMANDER ? "(C)" : ""));
            previous = code;
        }
        if (playable) {
            ok("expansion al azar: cuatro tiradas, todas jugables y cada una distinta de la anterior " + drawn);
        } else {
            fail("expansion al azar: alguna no vale o repite " + drawn);
        }

        // Los artes favoritos (Discord, 08-10-2026): con un favorito de mentira
        // (sin tocar las preferencias de nadie), la carta sale con el, tambien
        // foil; un pozo que no deja esa expansion se queda con la suya; y el
        // mazo entero cambia de dibujo sin cambiar de carta ni de cuenta.
        final List<PaperCard> bolts = AscentDecks.printingsOf(
                FModel.getMagicDb().getCommonCards().getCard("Lightning Bolt"));
        PaperCard plain = null;
        PaperCard fav = null;
        for (final PaperCard p : bolts) {
            if (plain == null) {
                plain = p;
            } else if (!p.getEdition().equals(plain.getEdition()) && AscentArt.sameRarity(p, plain)) {
                // De la misma rareza: uno de otra no entra (ver abajo).
                fav = p;
                break;
            }
        }
        if (plain == null || fav == null) {
            fail("artes favoritos: no hay dos ediciones de Lightning Bolt para probar");
            return;
        }
        final PaperCard favourite = fav;
        final java.util.function.Function<String, PaperCard> prefs =
                n -> "Lightning Bolt".equals(n) ? favourite : null;
        final boolean takes = AscentArt.favourite(plain, AscentPool.ALL, prefs) == favourite
                && AscentArt.favourite(plain.getFoiled(), AscentPool.ALL, prefs).equals(favourite.getFoiled());
        final boolean poolWins = AscentArt.favourite(plain, AscentPool.set(plain.getEdition()), prefs) == plain
                && AscentArt.favourite(plain, AscentPool.sets(java.util.Arrays.asList(
                        plain.getEdition(), favourite.getEdition())), prefs) == favourite;
        // serra: la Serra Angel de arriba (la del bloque a medida).
        final boolean untouched = AscentArt.favourite(serra, AscentPool.ALL, prefs) == serra;
        final Deck runDeck = new Deck("favoritos");
        runDeck.getMain().add(plain, 3);
        runDeck.getMain().add(serra, 2);
        AscentArt.withFavourites(runDeck, AscentPool.ALL, prefs);
        final boolean deckOk = runDeck.getMain().count(favourite) == 3 && runDeck.getMain().count(plain) == 0
                && runDeck.getMain().count(serra) == 2 && runDeck.getMain().countAll() == 5;
        if (takes && poolWins && untouched && deckOk) {
            ok("artes favoritos: Lightning Bolt de " + plain.getEdition() + " sale con el de "
                    + favourite.getEdition() + " (tambien foil); un pozo sin esa expansion se queda el suyo;"
                    + " el mazo cambia el dibujo y no las cartas");
        } else {
            fail("artes favoritos: toma " + takes + ", pozo " + poolWins + ", intacta " + untouched
                    + ", mazo " + deckOk);
        }

        // ⚠️ Y un favorito de OTRA rareza no entra (12-10-2026). Secret Lair
        // imprime como rara lo que en su expansion es infrecuente, y con la de
        // SLD de favorito el mazo de salida de Estandar salia con una rara: "se
        // han colado 1 cartas raras/miticas: Pitiless Plunderer (SLD, R)", de
        // tarde en tarde y solo en el ordenador que tenia ese favorito puesto.
        // Aqui, el mismo caso sin depender de las preferencias de nadie.
        PaperCard rix = null;
        PaperCard sld = null;
        PaperCard spg = null;
        for (final PaperCard p : AscentDecks.printingsOf(
                FModel.getMagicDb().getCommonCards().getCard("Pitiless Plunderer"))) {
            if (rix == null && "RIX".equals(p.getEdition())) {
                rix = p;
            } else if (sld == null && "SLD".equals(p.getEdition())) {
                sld = p;
            } else if (spg == null && "SPG".equals(p.getEdition())) {
                spg = p;
            }
        }
        if (rix == null || sld == null || spg == null
                || AscentArt.sameRarity(rix, sld) || !AscentArt.sameRarity(rix, spg)) {
            fail("favorito de otra rareza: Pitiless Plunderer ya no tiene RIX y SPG infrecuentes y SLD"
                    + " rara para probarlo (RIX " + rix + ", SLD " + sld + ", SPG " + spg + ")");
            return;
        }
        final PaperCard sldFav = sld;
        final PaperCard spgFav = spg;
        final boolean rareStays = AscentArt.favourite(rix, AscentPool.ALL, n -> sldFav) == rix;
        final boolean sameTakes = AscentArt.favourite(rix, AscentPool.ALL, n -> spgFav) == spgFav;

        // Y con el mazo de salida de verdad: favoritos de mentira que apuntan,
        // para CADA carta, a una impresion rara o mitica si la tiene (las
        // basicas de SLD tambien son raras). Es el ultimo paso de generate().
        final java.util.function.Function<String, PaperCard> rarest = n -> {
            for (final PaperCard p : FModel.getMagicDb().getCommonCards().getAllCards(n)) {
                if (p.getRarity() == forge.card.CardRarity.Rare
                        || p.getRarity() == forge.card.CardRarity.MythicRare) {
                    return p;
                }
            }
            return null;
        };
        // Desde el 30-10-2026 el MAZO si se queda con el de otra rareza (solo el
        // dibujo: Ronin's Arsenal, Arcane Signet), y lo que se ofrece no: el
        // pozo sigue con la misma rareza (rareStays, arriba). En el mazo se
        // comprueba que cambia el dibujo y no las cartas ni las copias.
        int tempted = 0;
        int swapped = 0;
        final List<String> changed = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            final Deck d = AscentSeedDeck.generate(AscentRun.Mode.STANDARD, "favorito-raro-" + i);
            final Map<String, Integer> before = new java.util.TreeMap<>();
            for (final Map.Entry<PaperCard, Integer> e : d.getMain()) {
                before.merge(e.getKey().getName(), e.getValue(), Integer::sum);
                if (rarest.apply(e.getKey().getName()) != null) {
                    tempted++;
                }
            }
            AscentArt.withFavourites(d, AscentPool.ALL, rarest);
            final Map<String, Integer> after = new java.util.TreeMap<>();
            for (final Map.Entry<PaperCard, Integer> e : d.getMain()) {
                after.merge(e.getKey().getName(), e.getValue(), Integer::sum);
                final PaperCard rare = rarest.apply(e.getKey().getName());
                if (rare != null && rare.getEdition().equals(e.getKey().getEdition())) {
                    swapped++;
                }
            }
            if (!before.equals(after)) {
                changed.add("mazo " + i);
            }
        }
        if (rareStays && sameTakes && tempted > 0 && swapped > 0 && changed.isEmpty()) {
            ok("favorito de otra rareza: en el pozo Pitiless Plunderer de RIX se queda con la suya si el"
                    + " favorito es el de SLD (rara) y coge el de SPG (infrecuente); en 6 mazos de salida, "
                    + swapped + " de " + tempted + " cartas con el favorito raro puesto y las mismas cartas");
        } else {
            fail("favorito de otra rareza: SLD rechazado en el pozo " + rareStays + ", SPG cogido " + sameTakes
                    + ", tentadas " + tempted + ", puestas " + swapped + ", mazos cambiados " + changed);
        }
    }

    /**
     * El arte del mazo de una run se puede cambiar a mitad (Discord, 06-10-2026)
     * y es SOLO el dibujo: misma carta, mismas copias, se guarda y la run sigue
     * siendo la misma.
     */
    private static void elArteSeCambia() {
        final AscentRun run = begin(AscentRun.Mode.COMMANDER, 0);
        if (run == null) {
            return;
        }
        try {
            final Deck before = AscentDecks.load(run);
            PaperCard from = null;
            for (final Map.Entry<PaperCard, Integer> e : before.getMain()) {
                if (AscentDecks.printingsOf(e.getKey()).size() > 1 && !e.getKey().getRules().getType().isBasicLand()) {
                    from = e.getKey();
                    break;
                }
            }
            final PaperCard cmd = before.getCommanders().isEmpty() ? null : before.getCommanders().get(0);
            if (from == null) {
                fail("arte a mitad de run: ninguna carta del mazo tiene otro arte");
                return;
            }
            PaperCard to = null;
            for (final PaperCard p : AscentDecks.printingsOf(from)) {
                if (!p.equals(from)) {
                    to = p;
                    break;
                }
            }
            final int size = before.getMain().countAll();
            final long seed = run.getSeed();
            final int changed = AscentDecks.switchPrinting(run, from, to, 99);
            final Deck after = AscentDecks.load(run);
            final boolean moved = changed >= 1 && after.getMain().count(from) == 0 && after.getMain().count(to) == changed;
            final boolean same = after.getMain().countAll() == size && run.getSeed() == seed;
            boolean cmdOk = true;
            if (cmd != null) {
                PaperCard other = null;
                for (final PaperCard p : AscentDecks.printingsOf(cmd)) {
                    if (!p.equals(cmd)) {
                        other = p;
                        break;
                    }
                }
                if (other != null) {
                    cmdOk = AscentDecks.switchPrinting(run, cmd, other, 1) == 1
                            && AscentDecks.load(run).getCommanders().get(0).equals(other);
                }
            }
            // Cambiar una carta por OTRA (otro nombre) no es cambiar el arte: no cuela.
            final boolean refused = cmd == null || AscentDecks.switchPrinting(run, to, cmd, 1) == 0;
            if (moved && same && cmdOk && refused) {
                ok("arte a mitad de run: " + from.getName() + " " + from.getEdition() + " -> " + to.getEdition()
                        + " (" + changed + "), el comandante tambien, mismo mazo y misma semilla; otra carta no cuela");
            } else {
                fail("arte a mitad de run: cambiada " + moved + ", mismo mazo " + same + ", comandante " + cmdOk
                        + ", rechaza otra carta " + refused);
            }
        } finally {
            discard(run);
        }
    }

    /** Los favoritos salen primeros, se filtran y se guardan; y se deja todo como estaba. */
    private static void comandantesFavoritos() {
        final String saved = forge.neo.NeoSettings.get(AscentFavorites.KEY, null);
        try {
            forge.neo.NeoSettings.set(AscentFavorites.KEY, null);
            final List<PaperCard> pool = AscentSeedDeck.commanderPool();
            final PaperCard a = pool.get(pool.size() - 1);
            final PaperCard b = pool.get(pool.size() / 2);
            final boolean on = AscentFavorites.toggle(a.getName()) && AscentFavorites.toggle(b.getName());
            final List<PaperCard> sorted = AscentFavorites.favoritesFirst(pool);
            final boolean first = sorted.size() == pool.size()
                    && sorted.get(0).getName().equals(b.getName()) && sorted.get(1).getName().equals(a.getName());
            final boolean only = AscentFavorites.only(pool).size() == 2;
            final boolean off = !AscentFavorites.toggle(a.getName()) && AscentFavorites.only(pool).size() == 1
                    && !AscentFavorites.isFavorite(a.getName()) && AscentFavorites.isFavorite(b.getName());
            if (on && first && only && off) {
                ok("comandantes favoritos: salen los primeros (en el orden del pozo), el filtro deja solo esos"
                        + " y la estrella se quita");
            } else {
                fail("comandantes favoritos: marcar " + on + ", primeros " + first + ", filtro " + only + ", quitar " + off);
            }
        } finally {
            forge.neo.NeoSettings.set(AscentFavorites.KEY, saved);
            forge.neo.NeoSettings.save();
        }
    }

    /**
     * Buscar comandante por algo mas que el nombre (Discord, 08-10-2026): por
     * habilidad, por tipo, por expansion, varias palabras a la vez y sin tildes.
     * Ver {@link CommanderSearch}.
     */
    static void commanderSearch() {
        final PaperCard atraxa = forge.model.FModel.getMagicDb().getCommonCards().getCard("Atraxa, Praetors' Voice");
        final PaperCard krenko = forge.model.FModel.getMagicDb().getCommonCards().getCard("Krenko, Mob Boss");
        if (atraxa == null || krenko == null) {
            fail("buscar comandante: faltan Atraxa o Krenko en la base de cartas");
            return;
        }
        final boolean porNombre = CommanderSearch.matches(atraxa, "atraxa");
        final boolean porHabilidades = CommanderSearch.matches(atraxa, "Lifelink DEATHTOUCH");
        final boolean noTrample = !CommanderSearch.matches(atraxa, "trample");
        final boolean porTipo = CommanderSearch.matches(krenko, "goblin warrior")
                && !CommanderSearch.matches(atraxa, "goblin");
        final boolean porExpansion = CommanderSearch.matches(atraxa, "c16")
                && CommanderSearch.matches(atraxa, "commander 2016");
        final boolean juntas = CommanderSearch.matches(krenko, "goblin m13")
                && !CommanderSearch.matches(krenko, "goblin c16");
        final boolean sinTildes = CommanderSearch.fold("Relámpago").equals("relampago");
        final boolean vacio = CommanderSearch.matches(krenko, "  ");
        if (porNombre && porHabilidades && noTrample && porTipo && porExpansion && juntas && sinTildes && vacio) {
            ok("buscar comandante: por nombre, por habilidad (lifelink deathtouch), por tipo (goblin warrior),"
                    + " por expansion (c16 / Commander 2016), varias a la vez y sin tildes");
        } else {
            fail("buscar comandante: nombre=" + porNombre + " habilidades=" + porHabilidades + " sinTrample=" + noTrample
                    + " tipo=" + porTipo + " expansion=" + porExpansion + " juntas=" + juntas
                    + " tildes=" + sinTildes + " vacio=" + vacio);
        }
    }

    /** Cuantas copias de cada carta hay en el mazo principal, por nombre. */
    private static java.util.Map<String, Integer> mainCounts(final Deck deck) {
        final java.util.Map<String, Integer> out = new java.util.TreeMap<>();
        if (deck != null) {
            for (final java.util.Map.Entry<PaperCard, Integer> e : deck.getMain()) {
                out.merge(e.getKey().getName() + "|" + e.getKey().getEdition(), e.getValue(), Integer::sum);
            }
        }
        return out;
    }

    /**
     * Las combinaciones guardadas (Discord, 21-10-2026: "save multiple set
     * combinations"). Con los ajustes del jugador apartados y devueltos.
     */
    private static void combinacionesGuardadas() {
        final String before = forge.neo.NeoSettings.get(AscentPoolPresets.KEY, null);
        try {
            forge.neo.NeoSettings.set(AscentPoolPresets.KEY, null);
            final AscentPool gothic = AscentPool.sets(java.util.Arrays.asList("SOI", "EMN", "ISD"));
            final AscentPool old = AscentPool.range("LEA", "4ED");
            final boolean saved = AscentPoolPresets.save(gothic) && AscentPoolPresets.save(old);
            final boolean twice = AscentPoolPresets.save(AscentPool.sets(java.util.Arrays.asList("ISD", "SOI", "EMN")));
            final boolean all = AscentPoolPresets.save(AscentPool.ALL);
            final java.util.List<AscentPool> list = AscentPoolPresets.all();
            AscentPoolPresets.remove(old);
            final java.util.List<AscentPool> after = AscentPoolPresets.all();
            // Una de muchas expansiones no puede ser una pastilla kilometrica
            // (GitHub, 09-12-2026): se salia de la pantalla con su x.
            final java.util.List<String> many = new java.util.ArrayList<>();
            for (int k = 0; k < 40; k++) {
                many.add("S" + k);
            }
            final String longLabel = AscentPoolPresets.label(AscentPool.sets(many));
            if (!longLabel.endsWith("+35") || longLabel.length() > 40) {
                fail("combinaciones guardadas: la pastilla de 40 expansiones no se resume: " + longLabel);
            }
            if (saved && !twice && !all && list.size() == 2 && list.get(0).equals(old)
                    && list.get(1).equals(gothic) && after.size() == 1 && after.get(0).equals(gothic)) {
                ok("combinaciones guardadas: la ultima delante, sin repetir (en otro orden es la misma), sin \"todas\", y se olvidan: "
                        + AscentPoolPresets.label(gothic));
            } else {
                fail("combinaciones guardadas: " + list + " -> " + after + " (saved=" + saved + " twice=" + twice + " all=" + all + ")");
            }
        } finally {
            forge.neo.NeoSettings.set(AscentPoolPresets.KEY, before);
        }
    }

    // ------------------------------------------------------------------
    //  Las mesas de cuatro
    // ------------------------------------------------------------------

    /**
     * <b>Las mesas de cuatro</b> (Ana, 27-10-2026): nodos a cuatro, todos
     * contra todos, y la mesa del final con tres jefes.
     *
     * <p>Lo que mas importa no se ve jugando: que <b>sin las mesas el mapa salga
     * exactamente igual</b> que antes de que existieran (los codigos y los
     * retos 1 contra 1 dicen lo mismo), y que con ellas lo unico que cambie
     * sean combates convertidos en mesa. Se mira casilla a casilla.
     */
    private static void mesasDeCuatro() {
        // 1. El mapa: con y sin mesas, sobre muchas semillas.
        int mapas = 0;
        int conTodas = 0;
        for (int i = 0; i < 300; i++) {
            for (int act = 1; act <= AscentRun.ACTS; act++) {
                for (final int asc : new int[]{0, 7}) {
                    final long seed = 70270L + i * 7919L;
                    final AscentMap solo = new AscentMap(seed, act, asc);
                    final AscentMap igual = new AscentMap(seed, act, asc, false);
                    final AscentMap mesas = new AscentMap(seed, act, asc, true);
                    mapas++;
                    if (!solo.render().equals(igual.render()) || countKindAt(solo, AscentNode.Kind.MELEE, -1) > 0) {
                        fail("mesas: sin ellas el mapa cambia (semilla " + seed + ", acto " + act + ")");
                        return;
                    }
                    final String a = solo.render();
                    final String b = mesas.render();
                    int puestas = 0;
                    for (int k = 0; k < a.length(); k++) {
                        if (a.charAt(k) == b.charAt(k)) {
                            continue;
                        }
                        if (a.charAt(k) != 'x' || b.charAt(k) != '4') {
                            fail("mesas: cambian algo que no es un combate (semilla " + seed + ", acto " + act
                                    + "):" + System.lineSeparator() + a + System.lineSeparator() + b);
                            return;
                        }
                        puestas++;
                    }
                    if (puestas > AscentMap.meleePerAct(act)) {
                        fail("mesas: " + puestas + " en el acto " + act + " (tope " + AscentMap.meleePerAct(act) + ")");
                        return;
                    }
                    if (puestas == AscentMap.meleePerAct(act)) {
                        conTodas++;
                    }
                    for (int r = 0; r < AscentMap.MELEE_FROM_ROW; r++) {
                        if (countKindAt(mesas, AscentNode.Kind.MELEE, r) > 0) {
                            fail("mesas: una en la fila " + r + " (no antes de la " + AscentMap.MELEE_FROM_ROW + ")");
                            return;
                        }
                    }
                    // Solo las seguidas DE MESA: el mapa de siempre ya trae a veces dos
                    // elites seguidas (el sorteo reintenta ocho veces y se rinde).
                    final List<String> seguidas = new ArrayList<>();
                    for (final String v : mesas.consecutiveViolations()) {
                        if (v.endsWith("(MELEE)")) {
                            seguidas.add(v);
                        }
                    }
                    if (!seguidas.isEmpty() || !mesas.unreachable().isEmpty()) {
                        fail("mesas: " + seguidas + " / islas " + mesas.unreachable().size());
                        return;
                    }
                }
            }
        }
        if (conTodas * 100 < mapas * 95) {
            fail("mesas: solo " + conTodas + " de " + mapas + " mapas llevan todas las que tocan");
        } else {
            ok("mesas: en " + mapas + " mapas, sin ellas el mapa no cambia ni una casilla; con ellas solo"
                    + " combates pasan a mesa, sin dos seguidas ni antes de la fila " + AscentMap.MELEE_FROM_ROW
                    + " (" + conTodas + " con todas las que tocan)");
        }

        // 2. El codigo: la marca 4P, solo en Commander, y los de antes sin ella.
        final AscentSeed.Recipe cmd = AscentSeed.fresh(AscentRun.Mode.COMMANDER, 0, AscentSeedDeck.NO_COLOURS,
                null, null, AscentPool.ALL, true);
        final AscentSeed.Parsed leido = AscentSeed.parse(cmd.code());
        final AscentSeed.Recipe std = AscentSeed.fresh(AscentRun.Mode.STANDARD, 0, AscentSeedDeck.NO_COLOURS,
                null, null, AscentPool.ALL, true);
        final AscentSeed.Parsed viejo = AscentSeed.parse(cmd.withMelee(false).code());
        if (cmd.melee && cmd.code().contains("-4P-") && leido.ok() && leido.recipe.melee
                && leido.recipe.seed == cmd.seed && leido.recipe.withDeck(AscentSeedDeck.NO_COLOURS, null).melee
                && !std.melee && !std.code().contains("-4P-")
                && viejo.ok() && !viejo.recipe.melee && !cmd.withMelee(false).code().contains("-4P-")) {
            ok("mesas: el codigo lleva 4P (" + cmd.code() + "), se lee igual, y sin la marca es 1 contra 1");
        } else {
            fail("mesas: el codigo no guarda las mesas (" + cmd.code() + " / " + std.code() + ")");
        }

        // 3. Los retos: el del dia de Commander con mesas; el de Estandar y el semanal, no.
        java.time.LocalDate dia = java.time.LocalDate.of(2026, 10, 27);
        AscentSeed.Recipe diaCmd = null;
        AscentSeed.Recipe diaStd = null;
        for (int i = 0; i < 4; i++) {
            final AscentSeed.Recipe r = AscentSeed.daily(dia.plusDays(i));
            if (r.mode == AscentRun.Mode.COMMANDER) {
                diaCmd = r;
            } else {
                diaStd = r;
            }
        }
        final AscentSeed.Recipe semana = AscentSeed.weekly(dia);
        if (diaCmd != null && diaCmd.melee && diaStd != null && !diaStd.melee && !semana.melee) {
            ok("mesas: el reto del dia de Commander las lleva (" + diaCmd.code() + "); el de Estandar"
                    + " y el de la semana, no");
        } else {
            fail("mesas: los retos no salen como deben (dia Commander " + diaCmd + ", Estandar " + diaStd
                    + ", semana " + semana + ")");
        }

        // 4. Una run de Commander con mesas.
        final AscentRun run;
        try {
            run = AscentRun.begin(AscentRun.Mode.COMMANDER, 0, 40, null, null, AscentSeedDeck.NO_COLOURS,
                    AscentPool.ALL, true);
        } catch (final RuntimeException e) {
            fail("mesas: no se ha podido empezar la run: " + e);
            return;
        }
        try {
            final AscentRun recargada = AscentRun.current();
            if (!run.isMelee() || recargada == null || !recargada.isMelee()) {
                fail("mesas: la run no se guarda con las mesas");
                return;
            }
            final AscentNode mesa = firstOfKind(run, AscentNode.Kind.MELEE);
            if (mesa == null) {
                fail("mesas: el mapa de la run no trae ninguna");
                return;
            }
            final AscentBattle.Plan plan = AscentBattle.plan(run, mesa);
            final int duelo = AscentBattle.lifeAt(run.getMaxLife(),
                    AscentBattle.progress(run.getAct(), mesa.getRow()), AscentBattle.playerEdge(run));
            final Set<String> mazos = new HashSet<>();
            boolean vidas = true;
            boolean sinReliquias = true;
            for (final AscentBattle.Rival r : plan.rivals) {
                mazos.add(AscentBattle.name(r.deck));
                vidas &= r.life == AscentBattle.tableLifeAt(duelo);
                sinReliquias &= r.relics.isEmpty();
            }
            if (plan.isTable() && plan.rivals.size() == AscentBattle.TABLE_RIVALS
                    && mazos.size() == AscentBattle.TABLE_RIVALS && vidas && sinReliquias) {
                ok("mesas: " + plan);
            } else {
                fail("mesas: el plan de la mesa no cuadra (" + plan + "; mazos distintos " + mazos.size()
                        + ", vidas " + vidas + " contra " + AscentBattle.tableLifeAt(duelo)
                        + ", sin reliquias " + sinReliquias + ")");
            }
            final AscentRewards.Reward premio = AscentRewards.of(run, mesa);
            if (!premio.cards.isEmpty() && premio.relics.isEmpty() && premio.credits > 0) {
                ok("mesas: el premio es " + premio);
            } else {
                fail("mesas: el premio no cuadra (" + premio + ")");
            }
            // Ganarla cura un cuarto del maximo; un combate, nada.
            run.recordLife(20);
            final int curado = run.healAfterWin(mesa);
            final int nada = run.healAfterWin(firstOfKind(run, AscentNode.Kind.COMBAT));
            if (curado == run.tableHeal() && curado > 0 && run.getLife() == 20 + curado && nada == 0) {
                ok("mesas: ganarla cura " + curado + " vidas (de 20 a " + run.getLife() + "); un combate, nada");
            } else {
                fail("mesas: la cura no cuadra (curado " + curado + " de " + run.tableHeal() + ", vida "
                        + run.getLife() + ", combate " + nada + ")");
            }
            run.recordLife(run.getMaxLife());

            // 5. La mesa del final: tres jefes, cada uno con sus reliquias, sin repetir.
            final Random rnd = new Random(20261027L);
            for (int act = 1; act < AscentRun.ACTS; act++) {
                if (!walkToBoss(run, rnd) || run.advance() != AscentRun.Step.NEXT_ACT) {
                    fail("mesas: no se ha llegado al acto " + (act + 1));
                    return;
                }
            }
            final AscentNode jefe = run.map().boss();
            final AscentBattle.Plan finalPlan = AscentBattle.plan(run, jefe);
            final Set<String> reliquias = new HashSet<>();
            int cuantas = 0;
            final Set<String> mazosJefes = new HashSet<>();
            boolean dosCada = true;
            for (final AscentBattle.Rival r : finalPlan.rivals) {
                mazosJefes.add(AscentBattle.name(r.deck));
                dosCada &= r.relics.size() >= 2;
                for (final PaperCard c : r.relics) {
                    reliquias.add(c.getName());
                    cuantas++;
                }
            }
            run.setMeleeForTest(false);
            final AscentBattle.Plan solo = AscentBattle.plan(run, jefe);
            run.setMeleeForTest(true);
            if (run.isFinalTable(jefe) && finalPlan.rivals.size() == AscentBattle.TABLE_RIVALS && dosCada
                    && reliquias.size() == cuantas && mazosJefes.size() == AscentBattle.TABLE_RIVALS
                    && !solo.isTable()
                    && AscentBattle.name(solo.opponentDeck).equals(AscentBattle.name(finalPlan.opponentDeck))
                    && solo.opponentRelics.equals(finalPlan.opponentRelics)) {
                ok("mesas: la del final son tres jefes con " + cuantas + " reliquias distintas, y el primero es"
                        + " el jefe de siempre (" + finalPlan + ")");
            } else {
                fail("mesas: la mesa del final no cuadra (" + finalPlan + " | a 1 contra 1: " + solo + ")");
            }

            // 6. En infinito, los jefes vuelven a ser 1 contra 1.
            if (!walkToBoss(run, rnd) || run.advance() != AscentRun.Step.RUN_COMPLETED || !run.enterEndless()) {
                fail("mesas: no se ha podido entrar en el modo infinito");
                return;
            }
            final AscentNode jefeInfinito = run.map().boss();
            if (!run.isFinalTable(jefeInfinito) && !AscentBattle.plan(run, jefeInfinito).isTable()) {
                ok("mesas: en el modo infinito el jefe vuelve a ser 1 contra 1");
            } else {
                fail("mesas: en el modo infinito el jefe sigue siendo una mesa");
            }
        } finally {
            run.discard();
        }

        // 7. La Ascension 10: el segundo aliento solo en el primero, y sin nacer por debajo.
        final AscentRun diez;
        try {
            diez = AscentRun.begin(AscentRun.Mode.COMMANDER, 10, 40, null, null, AscentSeedDeck.NO_COLOURS,
                    AscentPool.ALL, true);
        } catch (final RuntimeException e) {
            fail("mesas: no se ha podido empezar la run de Ascension 10: " + e);
            return;
        }
        try {
            final Random rnd = new Random(10L);
            for (int act = 1; act < AscentRun.ACTS; act++) {
                if (!walkToBoss(diez, rnd) || diez.advance() != AscentRun.Step.NEXT_ACT) {
                    fail("mesas: Ascension 10, no se ha llegado al acto " + (act + 1));
                    return;
                }
            }
            final AscentBattle.Plan p10 = AscentBattle.plan(diez, diez.map().boss());
            final PaperCard aliento = AscentRelics.bossPhaseCard(AscentRun.Mode.COMMANDER);
            int conAliento = 0;
            for (final AscentBattle.Rival r : p10.rivals) {
                if (r.relics.contains(aliento)) {
                    conAliento++;
                }
            }
            if (aliento != null && conAliento == 1 && p10.rivals.get(0).relics.contains(aliento)
                    && p10.rivals.get(0).life >= AscentBattle.FINAL_TABLE_PHASE_FLOOR) {
                ok("mesas: Ascension 10, el segundo aliento solo en el primer jefe, que sale con "
                        + p10.rivals.get(0).life + " vidas (salta con 36)");
            } else {
                fail("mesas: Ascension 10 no cuadra (" + p10 + ", con aliento " + conAliento + ")");
            }
        } finally {
            diez.discard();
        }

        // 8. En Estandar no hay mesas, se pidan o no.
        final AscentRun estandar = demoRun(AscentRun.Mode.STANDARD);
        if (estandar != null) {
            try {
                estandar.setMeleeForTest(true);
                if (!estandar.isMelee() && firstOfKind(estandar, AscentNode.Kind.MELEE) == null) {
                    ok("mesas: en Estandar no salen aunque se pidan");
                } else {
                    fail("mesas: una run de Estandar con mesas");
                }
            } finally {
                estandar.discard();
            }
        }
    }

    /**
     * <b>Vender reliquias en la tienda</b> (Ana, 27-10-2026): cada rareza a su
     * precio, por debajo de lo que cuesta comprarla (comprar para vender
     * pierde), y la vendida no vuelve a salir en la run.
     */
    private static void venderReliquias() {
        final AscentRun run = demoRun(AscentRun.Mode.STANDARD);
        if (run == null) {
            fail("vender reliquias: no se ha podido montar la run");
            return;
        }
        try {
            AscentRelic comun = null;
            AscentRelic rara = null;
            for (final AscentRelic r : AscentRelics.all()) {
                if (comun == null && r.getRarity() == AscentRelic.Rarity.COMMON) {
                    comun = r;
                } else if (rara == null && r.getRarity() == AscentRelic.Rarity.RARE) {
                    rara = r;
                }
            }
            if (comun == null || rara == null) {
                fail("vender reliquias: el catalogo no trae comun y rara");
                return;
            }
            final int pc = AscentShop.sellPrice(run, comun);
            final int pr = AscentShop.sellPrice(run, rara);
            if (pc > 0 && pr > pc && pc < 90 && pr < 160) {
                ok("vender reliquias: una comun da " + pc + " y una rara " + pr
                        + " — menos de lo que cuestan en la tienda (90 y 160)");
            } else {
                fail("vender reliquias: precios raros (comun " + pc + ", rara " + pr + ")");
            }

            run.addRelic(comun);
            final String id = comun.getId();
            final int antes = run.getCredits();
            final int cobrado = AscentShop.sellRelic(run, comun);
            final AscentRun recargada = AscentRun.current();
            if (cobrado == pc && run.getCredits() == antes + pc && run.relics().stream().noneMatch(r -> r.getId().equals(id))
                    && recargada != null && recargada.getRelicsGone().contains(comun.getId())
                    && AscentShop.sellRelic(run, comun) == 0) {
                ok("vender reliquias: se quita, se cobra " + cobrado + ", se guarda como vendida y no se"
                        + " vende dos veces");
            } else {
                fail("vender reliquias: la venta no cuadra (cobrado " + cobrado + ", creditos " + antes + " -> "
                        + run.getCredits() + ")");
            }

            // La vendida no vuelve: ni en premios, ni en la tienda, ni en eventos (todo pasa por relic()).
            boolean vuelve = false;
            for (int i = 0; i < 400 && !vuelve; i++) {
                final AscentRelic r = AscentRewards.relic(run, AscentRelic.Rarity.COMMON, new Random(i));
                vuelve = r != null && r.getId().equals(comun.getId());
            }
            if (!vuelve) {
                ok("vender reliquias: en 400 sorteos no vuelve a salir");
            } else {
                fail("vender reliquias: la vendida vuelve a ofrecerse");
            }
        } finally {
            run.discard();
        }
    }

    private static void ok(final String msg) {
        passed++;
        System.out.println("  [ok]   " + msg);
    }

    private static void fail(final String msg) {
        failed++;
        System.out.println("  [MAL]  " + msg);
    }
}
