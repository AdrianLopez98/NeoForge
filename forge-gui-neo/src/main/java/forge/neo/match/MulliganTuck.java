package forge.neo.match;

import forge.gamemodes.match.input.InputLondonMulligan;
import forge.interfaces.IGameController;
import forge.neo.EnginePhrase;
import forge.player.PlayerControllerHuman;
import forge.util.Localizer;

/**
 * <b>El paso de devolver cartas en un mulligan de London</b> (Discord,
 * 19-12-2026): el motor ({@code InputLondonMulligan}) pide elegir N cartas para
 * el fondo de la biblioteca con dos botones, OK y <b>"Auto"</b>, y "Auto" manda
 * al fondo las <i>primeras</i> de la mano, sin criterio y sin vuelta atras. El
 * que lo pidio no lo usa y teme darle sin querer, asi que ese boton no se
 * ensenya ni se puede pulsar (PC y Android); las cartas se eligen clicandolas.
 *
 * <p>Se reconoce por los botones y no por {@code GameView.isMulligan()}, que
 * tambien vale durante "quedarsela / mulligan": solo este paso pone "Auto" en el
 * <b>segundo</b> boton (el pago de mana lo pone en el primero). Asi vale ademas
 * para el invitado de una partida en red, que no tiene la pregunta del motor en
 * este lado y recibe los textos en el idioma del anfitrion.
 *
 * <p>Sin JavaFX: lo usa tambien Android.
 */
public final class MulliganTuck {

    private MulliganTuck() {
    }

    /** Si estos dos botones son los de "elige las cartas que van al fondo". */
    public static boolean isStep(final String okLabel, final String cancelLabel) {
        return says(cancelLabel, "lblAuto") && says(okLabel, "lblOK");
    }

    /**
     * Si lo que espera el motor <b>ahora</b> es ese paso. Se mira justo al mandar
     * un Cancelar: un segundo clic rapido en "Mulligan" sale de un boton que aun
     * decia "Mulligan", pero podria llegar cuando el motor ya pide las cartas, y
     * ahi Cancelar es "Auto" — con cero por devolver (el mulligan gratis), se
     * llevaria la mano entera. El invitado en red no tiene la pregunta aqui:
     * siempre false.
     */
    public static boolean isPending(final IGameController controller) {
        return controller instanceof PlayerControllerHuman human
                && human.getInputQueue().getInput() instanceof InputLondonMulligan;
    }

    /** En cualquiera de los idiomas de Forge, o en el que esta puesto (el arabe es nuestro). */
    private static boolean says(final String label, final String key) {
        if (label == null || label.isBlank()) {
            return false;
        }
        return EnginePhrase.equalsAny(label, key)
                || label.trim().equals(Localizer.getInstance().getMessage(key).trim());
    }
}
