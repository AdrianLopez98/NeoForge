package forge.neo.pad;

import java.util.ArrayList;
import java.util.List;

/**
 * El mando sin mando: lecturas inventadas contra {@link PadPointer}. No mueve el
 * raton de nadie. {@code run.cmd padcheck}; con {@code -Dneo.pad.real=true} ademas
 * abre la libreria de verdad y dice que mandos ve (solo leer).
 */
public final class PadCheck {

    private static int passed;
    private static int failed;

    private PadCheck() {
    }

    private static final class Log implements PadPointer.Output {
        double x;
        double y;
        int wheel;
        final List<String> said = new ArrayList<>();

        @Override
        public void move(final double dx, final double dy) {
            x += dx;
            y += dy;
        }

        @Override
        public void press(final boolean down) {
            said.add(down ? "down" : "up");
        }

        @Override
        public void scroll(final int notches) {
            wheel += notches;
        }

        @Override
        public void action(final PadAction action) {
            said.add(action.id());
        }

        @Override
        public void hold(final boolean down) {
            said.add(down ? "hold" : "free");
        }
    }

    private static final double DT = 0.008;

    public static void run() {
        passed = 0;
        failed = 0;
        final Log log = new Log();
        final PadPointer p = new PadPointer(log);
        final PadState s = new PadState();

        step(p, s, 1);
        s.leftX = 0.12f;
        s.leftY = -0.1f;
        step(p, s, 100);
        check(log.x == 0 && log.y == 0, "la palanca que baila sola no mueve el puntero");

        s.leftX = 1;
        s.leftY = 0;
        step(p, s, 125);
        check(Math.abs(log.x - 1000 * PadPointer.SPEED) < 15 && log.y == 0,
                "a fondo un segundo recorre " + Math.round(log.x) + " de 1000 de alto");
        final double full = log.x;
        log.x = 0;
        s.r2 = 1;
        step(p, s, 125);
        check(log.x > full * 1.8, "R2 lo acelera");
        log.x = 0;
        s.r2 = 0;
        s.l2 = 1;
        step(p, s, 125);
        check(log.x < full * 0.5 && log.x > 0, "L2 lo frena");
        s.clear();

        log.x = 0;
        s.leftX = 1;
        p.update(s, 5, 1000, 1);
        check(log.x <= 1000 * PadPointer.SPEED * PadPointer.MAX_DT + 0.01, "un tiron de 5 s no da un salto");
        s.clear();

        s.leftY = 1;
        log.y = 0;
        step(p, s, 10);
        check(log.y > 0, "palanca abajo, puntero abajo");
        s.clear();

        s.rightY = 1;
        step(p, s, 125);
        check(log.wheel >= 12 && log.wheel <= 15, "la palanca derecha gira la rueda (" + log.wheel + " muescas)");
        s.clear();

        s.set(PadState.SOUTH, true);
        step(p, s, 60);
        check(said(log).equals("[down]"), "mantener el boton es UN apretado: arrastra, no repite");
        s.set(PadState.NORTH, true);
        step(p, s, 3);
        check(said(log).equals("[]"), "con algo cogido no se pasa la prioridad");
        s.clear();
        step(p, s, 3);
        check(said(log).equals("[up]"), "al soltarlo se suelta");

        for (final PadAction a : PadAction.values()) {
            s.set(a.button(), true);
            step(p, s, 80);
            s.clear();
            step(p, s, 2);
            check(said(log).equals("[" + a.id() + "]"), a + " salta una vez aunque se mantenga");
        }

        // El de pararse cuenta mientras dura, tambien con otro boton por medio
        // ("pasa y manten"), y no se puede quedar puesto.
        s.set(PadPointer.HOLD, true);
        step(p, s, 80);
        check(said(log).equals("[hold]"), "mantener View/Share avisa una vez");
        s.set(PadState.NORTH, true);
        step(p, s, 3);
        s.set(PadState.NORTH, false);
        step(p, s, 3);
        check(said(log).equals("[pass]"), "y pasar con el mantenido no lo suelta");
        s.clear();
        step(p, s, 2);
        check(said(log).equals("[free]"), "al soltarlo se suelta");
        s.set(PadPointer.HOLD, true);
        step(p, s, 2);
        said(log);
        p.reset();
        check(said(log).equals("[free]"), "al perder la ventana tambien");
        s.clear();
        step(p, s, 1);

        // Perder la ventana con el boton apretado.
        s.set(PadState.SOUTH, true);
        step(p, s, 2);
        said(log);
        p.reset();
        check(said(log).equals("[up]"), "al perder la ventana se suelta el clic");
        step(p, s, 20);
        check(said(log).equals("[]"), "volver con el boton apretado no hace clic");
        s.clear();
        step(p, s, 1);
        s.set(PadState.SOUTH, true);
        step(p, s, 1);
        check(said(log).equals("[down]"), "y el siguiente si");

        int seen = PadState.SOUTH | PadPointer.HOLD;
        boolean clash = false;
        for (final PadAction a : PadAction.values()) {
            clash |= (seen & a.button()) != 0;
            seen |= a.button();
        }
        check(!clash, "ningun boton hace dos cosas");

        // --- los menus de la Aventura: manda lo ultimo que se movio ---
        PadGate g = new PadGate();
        check(!g.clicks(true), "menu recien abierto: la A es de Forge (lo marcado)");
        check(g.stick(true, 0.9, 0) && g.clicks(true), "se mueve la palanca: la A es un clic");
        g.stick(true, 0, 0);
        check(g.clicks(true), "y lo sigue siendo al soltarla");
        g.dpad();
        check(!g.clicks(true), "se toca la cruceta: la A vuelve a ser de Forge");
        g = new PadGate();
        check(!g.stick(false, 0.9, 0) && !g.clicks(false), "en el mapa la palanca anda, no hay puntero");
        check(!g.stick(true, 0.9, 0) && !g.clicks(true), "dialogo andando: la palanca inclinada no se queda la A");
        g.stick(true, 0, 0);
        check(g.stick(true, 0.9, 0) && g.clicks(true), "suelta y vuelta a mover, si");
        check(!g.clicks(false), "de vuelta al mapa, la A es de Forge");
        g = new PadGate();
        g.stick(false, 0, 0);
        check(g.stick(true, 0.9, 0), "parado al abrirse el dialogo: el primer golpe de palanca ya cuenta");

        // Sin mando tambien: que la opcion de Windows se deja poner aqui.
        check(JamepadReader.prepare(), "Windows atiende los avisos del mando en su propio hilo");

        if (Boolean.getBoolean("neo.pad.real")) {
            real();
        }
        System.out.println();
        System.out.println(failed == 0 ? "TODO BIEN: " + passed : "HAY " + failed + " MAL de " + (passed + failed));
        if (failed > 0) {
            System.exit(1);
        }
    }

    private static void real() {
        final PadReader r = new JamepadReader();
        try {
            final PadState s = new PadState();
            String last = "";
            final long end = System.currentTimeMillis() + Long.getLong("neo.pad.ms", 3000);
            System.out.println("mando: " + (r.read(s) ? r.name() : "NINGUNO"));
            // Lo de JamepadReader.ownMessageThread: sin ello, 250 por segundo.
            Thread.sleep(1000);
            final int before = JamepadReader.userObjects();
            while (System.currentTimeMillis() < end) {
                final boolean there = r.read(s);
                final String now = there ? String.format(java.util.Locale.ROOT,
                        "izq %.1f,%.1f der %.1f,%.1f gatillos %.1f,%.1f botones %s", s.leftX, s.leftY,
                        s.rightX, s.rightY, s.l2, s.r2, Integer.toBinaryString(s.buttons)) : "sin mando";
                if (!now.equals(last)) {
                    System.out.println("  " + now);
                    last = now;
                }
                Thread.sleep(16);
            }
            final int after = JamepadReader.userObjects();
            check(after - before < 50, "leer el mando no gasta objetos de Windows (" + before + " -> " + after + ")");
        } catch (final InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            r.close();
        }
    }

    private static void step(final PadPointer p, final PadState s, final int times) {
        for (int i = 0; i < times; i++) {
            p.update(s, DT, 1000, 1);
        }
    }

    private static String said(final Log log) {
        final String all = log.said.toString();
        log.said.clear();
        return all;
    }

    private static void check(final boolean ok, final String what) {
        System.out.println((ok ? "  [OK]  " : "  [MAL] ") + what);
        if (ok) {
            passed++;
        } else {
            failed++;
        }
    }
}
