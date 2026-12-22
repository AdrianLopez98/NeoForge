package forge.neo.match;

/**
 * <b>La forma de una flecha de la mesa</b> (ataque, bloqueo, objetivo de un
 * hechizo), en numeros y para las dos interfaces: una cinta que engorda hacia su
 * destino, con la punta tallada y un filo de luz.
 *
 * <p>Se calcula solo cuando se mueve algo ({@link #aim} dice si ha cambiado): con
 * las cartas quietas, que es casi siempre, no hay nada que volver a dibujar y lo
 * unico que se mueve es la luz que la recorre ({@link #point}).
 *
 * <p>Lo que se conserva de siempre: la curva con la panza hacia fuera, que separa
 * las que salen del mismo sitio; la punta en el BORDE de la carta, no en su
 * centro; y la del bloqueo (Ana y Discord, 25-11-2026), solida de punta a punta,
 * en S por el hueco entre las dos filas y con la punta en el centro del atacante.
 */
public final class ArrowShape {

    private static final int STEPS = 22;

    /** La silueta entera (la cinta y su punta): x,y seguidos. */
    public final double[] body = new double[2 * (2 * (STEPS + 1) + 3)];
    /** El filo de luz: una cinta fina por el lado que mira arriba a la izquierda. */
    public final double[] light = new double[2 * 2 * (STEPS + 1)];
    /** La media punta que queda en sombra: un triangulo. */
    public final double[] shade = new double[6];

    // La curva: una cubica.
    private double ax;
    private double ay;
    private double bx;
    private double by;
    private double cx;
    private double cy;
    private double dx;
    private double dy;

    private double width = -1;
    private double grown = -1;
    private boolean solid;
    private boolean empty = true;

    private final double[] p = new double[2];
    private final double[] q = new double[2];

    /** Lo que mide de grueso una flecha de bloqueo, en una mesa de 900 de alto. */
    public static final double BLOCK = 6;
    /** Y la del hechizo a su objetivo. */
    public static final double TARGET = 3.8;
    /** Y la del ataque que alguien para: se queda en un hilo, porque ya no llega. */
    public static final double STOPPED = 2.4;

    /**
     * Y la del ataque que si llega, segun cuantos lleguen a la vez: dos se leen
     * mejor gordas, y diez asi son un muro que tapa las cartas de en medio.
     */
    public static double attack(final int arriving) {
        return Math.max(2.8, 5 - 0.3 * Math.max(0, arriving - 2));
    }

    /** El grueso con el que se dibujo. */
    public double width() {
        return width;
    }

    /** Si no hay sitio para dibujarla (origen y destino pegados). */
    public boolean isEmpty() {
        return empty;
    }

    /**
     * Apunta de un rectangulo a otro.
     *
     * @param block la del bloqueo: solida, y en S si hay hueco entre las filas
     * @param rise  la de un ataque: sale del borde de la carta que da al rival y
     *              sube antes de torcer. En linea recta, con diez atacantes, cruzaba
     *              las cartas de al lado y no se sabia de cual salia cada una.
     * @param grow  hasta donde ha llegado al salir (1 = entera)
     * @return si ha cambiado algo desde la ultima vez
     */
    public boolean aim(final double fx, final double fy, final double fw, final double fh, final double tx, final double ty,
            final double tw, final double th, final boolean block, final boolean rise, final double thick, final double grow) {
        final double sx = fx + fw / 2;
        final double sy = fy + fh / 2;
        final double ex = tx + tw / 2;
        final double ey = ty + th / 2;
        final double[] n = new double[8];
        final double up = fy >= ty + th + 4 ? fy : fy + fh + 4 <= ty ? fy + fh : Double.NaN;
        if (block && !Double.isNaN(up)) {
            final double mid = (up + (fy >= ty + th + 4 ? ty + th : ty)) / 2;
            set(n, sx, up, sx, mid, ex, mid, ex, ey);
        } else if (rise && !Double.isNaN(up)) {
            final double drop = ey - up;
            // Llega desde donde viene, no en vertical: los que vienen de lejos no se amontonan. Y
            // subiendo: casi en horizontal pisaba el numero de vidas, que va al lado del retrato.
            final double vx = ex + (sx - ex) * 0.34;
            final double vy = ey - drop * 0.38;
            edge(tx, ty, tw, th, vx, vy, q);
            set(n, sx, up, sx, up + drop * 0.42, vx + q[0] - ex, vy + q[1] - ey, q[0], q[1]);
        } else {
            edge(fx, fy, fw, fh, ex, ey, p);
            if (block) {
                q[0] = ex;
                q[1] = ey;
            } else {
                edge(tx, ty, tw, th, sx, sy, q);
            }
            final double vx = q[0] - p[0];
            final double vy = q[1] - p[1];
            final double len = Math.hypot(vx, vy);
            final double bulge = Math.min(70 * Math.max(1, thick / 4.5), len * 0.22);
            final double mx = (p[0] + q[0]) / 2 - (len < 1 ? 0 : vy / len * bulge);
            final double my = (p[1] + q[1]) / 2 + (len < 1 ? 0 : vx / len * bulge);
            // Una cuadratica escrita como cubica.
            set(n, p[0], p[1], p[0] + (mx - p[0]) * 2 / 3, p[1] + (my - p[1]) * 2 / 3,
                    q[0] + (mx - q[0]) * 2 / 3, q[1] + (my - q[1]) * 2 / 3, q[0], q[1]);
        }
        final double moved = Math.abs(n[0] - ax) + Math.abs(n[1] - ay) + Math.abs(n[2] - bx) + Math.abs(n[3] - by)
                + Math.abs(n[4] - cx) + Math.abs(n[5] - cy) + Math.abs(n[6] - dx) + Math.abs(n[7] - dy);
        if (moved < 0.3 && thick == width && grow == grown && block == solid) {
            return false;
        }
        ax = n[0];
        ay = n[1];
        bx = n[2];
        by = n[3];
        cx = n[4];
        cy = n[5];
        dx = n[6];
        dy = n[7];
        width = thick;
        grown = grow;
        solid = block;
        build();
        return true;
    }

    private static void set(final double[] n, final double... v) {
        System.arraycopy(v, 0, n, 0, 8);
    }

    /** Donde la recta hacia (tx,ty) sale del rectangulo: que nazca en el borde de la carta y no le tape el arte. */
    private static void edge(final double x, final double y, final double w, final double h, final double tx, final double ty,
            final double[] out) {
        final double mx = x + w / 2;
        final double my = y + h / 2;
        final double vx = tx - mx;
        final double vy = ty - my;
        final double kx = vx == 0 ? Double.MAX_VALUE : w / 2 * 0.92 / Math.abs(vx);
        final double ky = vy == 0 ? Double.MAX_VALUE : h / 2 * 0.92 / Math.abs(vy);
        final double k = vx == 0 && vy == 0 ? 0 : Math.min(kx, ky);
        out[0] = mx + vx * k;
        out[1] = my + vy * k;
    }

    /** Un punto de la flecha: 0 donde nace, 1 en la punta. */
    public void point(final double t, final double[] xy) {
        final double u = 1 - t;
        final double k0 = u * u * u;
        final double k1 = 3 * u * u * t;
        final double k2 = 3 * u * t * t;
        final double k3 = t * t * t;
        xy[0] = k0 * ax + k1 * bx + k2 * cx + k3 * dx;
        xy[1] = k0 * ay + k1 * by + k2 * cy + k3 * dy;
    }

    /** Hacia donde va en ese punto, en grados (0 arriba, en el sentido del reloj). */
    public double heading(final double t) {
        point(Math.max(0, t - 0.02), p);
        point(Math.min(1, t + 0.02), q);
        return Math.toDegrees(Math.atan2(q[0] - p[0], -(q[1] - p[1])));
    }

    private void build() {
        // Cuanto mide y donde empieza la punta.
        double length = 0;
        point(0, p);
        for (int i = 1; i <= STEPS; i++) {
            point(grown * i / STEPS, q);
            length += Math.hypot(q[0] - p[0], q[1] - p[1]);
            p[0] = q[0];
            p[1] = q[1];
        }
        empty = length < 4;
        if (empty) {
            return;
        }
        final double head = Math.min(width * 3.6, length * 0.62);
        final double neck = head * 0.78;
        double from = grown;
        double back = 0;
        point(grown, p);
        for (int i = 1; i <= 40 && back < neck; i++) {
            from = grown * (1 - i / 40.0);
            point(from, q);
            back += Math.hypot(q[0] - p[0], q[1] - p[1]);
            p[0] = q[0];
            p[1] = q[1];
        }
        for (int i = 0; i <= STEPS; i++) {
            final double s = (double) i / STEPS;
            final double t = from * s;
            point(Math.max(0, t - 0.01), p);
            point(Math.min(1, t + 0.01), q);
            final double l = Math.max(1e-6, Math.hypot(q[0] - p[0], q[1] - p[1]));
            // Hacia la izquierda de la marcha.
            final double nx = (q[1] - p[1]) / l;
            final double ny = -(q[0] - p[0]) / l;
            point(t, p);
            final double half = width / 2 * (solid ? 0.86 + 0.14 * s : 0.34 + 0.66 * Math.pow(s, 0.8));
            put(body, i, p[0] + nx * half, p[1] + ny * half);
            put(body, body.length / 2 - 1 - i, p[0] - nx * half, p[1] - ny * half);
            // La luz viene de arriba a la izquierda: el filo se arrima a ese lado.
            final double lit = Math.max(-1, Math.min(1, 1.5 * (nx * -0.46 + ny * -0.70))) * half * 0.42;
            final double thin = half * 0.30 * Math.sin(Math.PI * Math.min(1, 0.12 + 0.88 * s));
            put(light, i, p[0] + nx * (lit + thin), p[1] + ny * (lit + thin));
            put(light, light.length / 2 - 1 - i, p[0] + nx * (lit - thin), p[1] + ny * (lit - thin));
        }
        // La punta: mira a donde va la curva al llegar.
        point(from, p);
        point(grown, q);
        final double l = Math.max(1e-6, Math.hypot(q[0] - p[0], q[1] - p[1]));
        final double ux = (q[0] - p[0]) / l;
        final double uy = (q[1] - p[1]) / l;
        final double wing = head * 0.52;
        final double lx = q[0] - ux * head + uy * wing;
        final double ly = q[1] - uy * head - ux * wing;
        final double rx = q[0] - ux * head - uy * wing;
        final double ry = q[1] - uy * head + ux * wing;
        put(body, STEPS + 1, lx, ly);
        put(body, STEPS + 2, q[0], q[1]);
        put(body, STEPS + 3, rx, ry);
        final boolean leftLit = uy * -0.46 - ux * -0.70 > 0;
        put(shade, 0, q[0], q[1]);
        put(shade, 1, leftLit ? rx : lx, leftLit ? ry : ly);
        put(shade, 2, q[0] - ux * neck, q[1] - uy * neck);
    }

    private static void put(final double[] out, final int i, final double x, final double y) {
        out[2 * i] = x;
        out[2 * i + 1] = y;
    }
}
