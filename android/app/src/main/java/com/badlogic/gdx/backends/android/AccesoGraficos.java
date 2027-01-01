package com.badlogic.gdx.backends.android;

/**
 * PARA PODER CERRAR LA AVENTURA CUANDO SU HILO DE RENDER YA HA MUERTO.
 *
 * <p>Cerrar una {@code AndroidApplication} no es solo cerrarla: su
 * {@code onPause} hace dos "apretones de manos" con el hilo de render.
 * {@code AndroidGraphics.pause()} marca una pausa y <b>espera 4 segundos</b> a
 * que el hilo la recoja - y si no, <b>mata el proceso</b> ("assuming deadlock
 * and killing"). Y {@code destroy()} hace lo mismo <b>sin limite de tiempo</b>:
 * con el hilo muerto, el hilo principal se queda esperando para siempre.
 *
 * <p>O sea que con el hilo de render muerto, cerrar la Aventura era, en el mejor
 * caso, reiniciar la aplicacion entera (medido el 18-09-2026: el proceso volvia
 * a arrancar a los 6 s), y en el peor, un ANR.
 *
 * <p>Esto contesta a esos dos apretones <b>en nombre del hilo muerto</b>, y solo
 * cuando ya ha muerto: asi la Aventura se cierra y se vuelve al menu con el motor
 * cargado. No hace el trabajo que el hilo habria hecho (liberar la memoria de
 * OpenGL de ese contexto): el contexto ya no existe, y el sistema recoge lo suyo
 * al cerrar la superficie.
 *
 * <p>Esta en este paquete porque {@code running}, {@code pause}, {@code destroy}
 * y {@code synch} son <b>de paquete</b>. No copia ni cambia nada de libGDX; si
 * libGDX los renombra, <b>esto no compila</b>, que es como hay que enterarse.
 */
public final class AccesoGraficos {

    private AccesoGraficos() {
    }

    /**
     * Contesta por el hilo de render muerto durante unos segundos.
     *
     * @param g los graficos de la {@code AndroidApplication} que se va a cerrar
     */
    public static void relevarHiloMuerto(final AndroidGraphics g) {
        // Sin "running", pause() vuelve al momento en vez de esperar 4 s y
        // matar el proceso.
        synchronized (g.synch) {
            g.running = false;
        }
        // Y destroy(), que no tiene ese atajo, se contesta desde aqui.
        final Thread relevo = new Thread(() -> {
            final long hasta = System.currentTimeMillis() + 10_000L;
            while (System.currentTimeMillis() < hasta) {
                synchronized (g.synch) {
                    if (g.pause || g.destroy) {
                        g.pause = false;
                        g.destroy = false;
                        g.synch.notifyAll();
                    }
                }
                try {
                    Thread.sleep(20);
                } catch (final InterruptedException e) {
                    return;
                }
            }
        }, "neo-relevo-render");
        relevo.setDaemon(true);
        relevo.start();
    }
}
