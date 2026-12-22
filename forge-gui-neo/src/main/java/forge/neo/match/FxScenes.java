package forge.neo.match;

import java.util.ArrayList;
import java.util.List;

/**
 * <b>Todas las coreografias que hay</b>: las entradas con y sin firma, los
 * hechizos famosos y los destellos, cada una puesta en una mesa de ese tamanyo.
 * La usan el comprobador ({@code fxcheck}) y el que saca los dibujos para Android
 * ({@code fxexport}), para que ninguno de los dos lleve una lista a mano que se
 * quede corta el dia que se anyada una.
 */
public final class FxScenes {

    private FxScenes() {
    }

    /** Sus piezas en el instante {@code t}. */
    public interface Moment {
        void at(double t, double[] out);
    }

    public static final class Scene {
        public final String name;
        public final SignatureMotion motion;
        public final Moment moment;
        public final double seconds;
        /** Piezas como mucho: lo que aguanta un movil modesto. */
        public final int cap;

        Scene(final String name, final SignatureMotion motion, final Moment moment, final double seconds, final int cap) {
            this.name = name;
            this.motion = motion;
            this.moment = moment;
            this.seconds = seconds;
            this.cap = cap;
        }
    }

    /** Los topes: la firma, la puesta en escena y el hechizo, que ocupan la mesa; el destello, que puede haber doce. */
    private static final int CAP_SIGNATURE = 80;
    private static final int CAP_STAGE = 45;
    private static final int CAP_SPELL = 60;

    public static List<Scene> all(final double w, final double h) {
        final List<Scene> out = new ArrayList<>();
        for (final CommanderSignature c : CommanderSignature.values()) {
            final SignatureMotion m = c.motion(w, h);
            if (m != null) {
                out.add(signature(c, m, w, h));
            }
        }
        for (final Element e : Element.values()) {
            out.add(stage("entrada " + e, List.of(e), CommanderSignature.NONE, w, h));
        }
        final List<Element> five = Element.of(true, true, true, true, true);
        out.add(stage("entrada de cinco colores", five, CommanderSignature.NONE, w, h));
        out.add(stage("entrada con firma", five, CommanderSignature.values()[1], w, h));
        for (final SpellSignature s : SpellSignature.values()) {
            final SignatureMotion m = s.motion(w, h);
            if (m != null) {
                out.add(new Scene("hechizo " + s, m, (t, o) -> SpellSignature.frame(m, t, w, h, w * 0.4, h * 0.3,
                        s.atTarget ? h * 0.16 : 0, o), SpellSignature.DURATION, CAP_SPELL));
            }
        }
        for (final Element e : Element.values()) {
            out.add(impact("golpe " + e, ImpactMotion.hit(List.of(e), true, 11), true, w, h));
            out.add(impact("entra " + e, ImpactMotion.arrive(List.of(e), 12), false, w, h));
        }
        out.add(impact("golpe de dos colores", ImpactMotion.hit(List.of(Element.WATER, Element.FIRE), true, 13), true, w, h));
        out.add(impact("golpe de cinco colores", ImpactMotion.hit(five, true, 14), true, w, h));
        out.add(impact("entra de cinco colores", ImpactMotion.arrive(five, 15), false, w, h));
        for (int i = 0; i < 8; i++) {
            out.add(impact("dano " + i, ImpactMotion.blow((i & 1) != 0, (i & 2) != 0, (i & 4) != 0, 16 + i), false, w, h));
        }
        for (final ImpactMotion.Exit x : ImpactMotion.Exit.values()) {
            out.add(impact("se va " + x, ImpactMotion.leave(x, 30), false, w, h));
        }
        return out;
    }

    private static Scene signature(final CommanderSignature c, final SignatureMotion m, final double w, final double h) {
        final EntranceStage stage = new EntranceStage(w, h, List.of(Element.GOLD), c);
        final double seconds = EntranceStage.seconds(c);
        final double sh = h * 0.18;
        return new Scene("firma " + c, m, (t, o) -> {
            stage.pose(t, w * 0.4, h * 0.7, sh * 5 / 7, sh);
            stage.signature(m, t, seconds, w * 0.4, h * 0.7, sh, o);
        }, seconds, CAP_SIGNATURE);
    }

    private static Scene stage(final String name, final List<Element> es, final CommanderSignature c, final double w, final double h) {
        final EntranceStage stage = new EntranceStage(w, h, es, c);
        final double sh = h * 0.18;
        return new Scene(name, stage, (t, o) -> {
            stage.pose(t, w * 0.4, h * 0.7, sh * 5 / 7, sh);
            stage.frame(t, EntranceStage.DURATION, 0, 0, 0, 0, EntranceStage.LAND_AT, w * 0.4, h * 0.7, sh, o);
        }, EntranceStage.DURATION, CAP_STAGE);
    }

    private static Scene impact(final String name, final ImpactMotion m, final boolean flies, final double w, final double h) {
        final double sh = h * 0.18;
        final double travel = flies ? ImpactMotion.travel(Math.hypot(w * 0.3, h * 0.5), h) : 0;
        return new Scene(name, m, (t, o) -> m.frame(t, travel + m.seconds(), w * 0.4, h * 0.3, sh * 5 / 7, sh, travel,
                flies ? w * 0.1 : Double.NaN, h * 0.8, sh, o), travel + m.seconds(), ImpactMotion.MAX);
    }
}
