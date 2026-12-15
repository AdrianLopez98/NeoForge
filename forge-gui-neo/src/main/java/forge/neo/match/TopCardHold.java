package forge.neo.match;

/**
 * <b>La carta de arriba del mazo, sin parpadeo</b> (Android, video del
 * 02-12-2026; y el issue 1 de GitHub en el PC).
 *
 * <p>Con un efecto que deja mirar la de arriba (Future Sight, Bolas's
 * Citadel...), el motor la destapa con {@code Card.addMayLookAt} desde una
 * estatica, y en CADA repaso de las estaticas la quita y la vuelve a poner
 * ({@code StaticEffect.remove} → {@code removeMayLookAt}). La interfaz lee la
 * vista desde otro hilo, y si cae en medio, {@code mayView} dice que no: la
 * pila sale con el reverso un retrato y con la carta el siguiente. Con la pila
 * resolviendose eso son varios repasos por segundo.
 *
 * <p>Asi que esconderla espera: si la de arriba sigue siendo la misma carta y
 * se vio hace menos de {@link #GRACE_MS}, se sigue ensenyando. Si de verdad ha
 * dejado de verse (se fue la Citadel), se esconde en cuanto pasa ese rato, y
 * para eso quien llama vuelve a mirar cuando {@link #held()} lo pide: sin otro
 * repintado se quedaria puesta.
 *
 * <p>Lo usan las dos mesas (por el jar en Android): nada de API que Android 26
 * no tenga. Una instancia por mesa; los metodos van sincronizados porque en
 * Android los retratos se hacen en mas de un hilo.
 */
public final class TopCardHold {

    /** Lo que espera antes de esconderla: mas que un repaso, menos de lo que se nota. */
    public static final long GRACE_MS = 1500L;

    private int lastId = -1;
    private long lastSeen;
    private boolean held;

    /**
     * Si se ensenya la de arriba.
     *
     * @param topId   el id de la carta de arriba, o -1 si no hay
     * @param visible lo que dice {@code mayView} AHORA
     * @param now     el reloj, en ms
     */
    public synchronized boolean show(final int topId, final boolean visible, final long now) {
        held = false;
        if (topId < 0) {
            lastId = -1;
            return false;
        }
        if (visible) {
            lastId = topId;
            lastSeen = now;
            return true;
        }
        if (topId == lastId && now - lastSeen < GRACE_MS) {
            held = true;
            return true;
        }
        lastId = -1;
        return false;
    }

    /** Si la ultima respuesta la sostuvo sin verla: hay que volver a mirar pasado {@link #GRACE_MS}. */
    public synchronized boolean held() {
        return held;
    }
}
