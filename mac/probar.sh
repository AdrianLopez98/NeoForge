#!/usr/bin/env bash
# Prueba el NeoForge.app YA empaquetado, con su propio Java y sus cartas: no el
# arbol compilado. Lo que se quiere saber es si la aplicacion que se descarga
# arranca en un Mac, y eso solo lo dice la aplicacion que se descarga.
#
#   1. deckcheck: el motor carga las 33.000 cartas desde el zip del paquete y
#      las reglas de construccion se aplican. Sin ventana. Si falla, rojo.
#   2. la pantalla de inicio, capturada: que JavaFX abre ventana en un Mac.
#   3. una partida de verdad contra la IA, capturada a mitad.
#   4. la Aventura, abierta desde el menu, con un duelo que se juega solo.
#   5. solo en CI: la Aventura, con su ventana redimensionada (selftest=resize).
#
# Las capturas y los registros quedan en $OUT para mirarlos.
set -uo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WORK="${WORK:-$ROOT/_mac}"
OUT="${OUT:-$ROOT/_mac/out}"
APP="$WORK/dist/NeoForge.app"
BIN="$APP/Contents/MacOS/NeoForge"
mkdir -p "$OUT"

# macOS no trae `timeout`.
con_limite() {
    local segundos=$1
    shift
    "$@" &
    local pid=$!
    ( sleep "$segundos"; kill -9 "$pid" 2>/dev/null ) &
    local vigia=$!
    wait "$pid"
    local rc=$?
    kill "$vigia" 2>/dev/null
    return $rc
}

fallos=0

echo "== 1. deckcheck con el paquete"
# En espanyol: varias comprobaciones miran que el motivo de un mazo ilegal
# salga TRADUCIDO ("identidad de color"), y sin idioma guardado el juego coge
# el del sistema, que en las maquinas de GitHub es ingles. JAVA_TOOL_OPTIONS lo
# lee la propia maquina virtual, asi que llega a traves del lanzador del .app.
con_limite 900 env JAVA_TOOL_OPTIONS="-Duser.language=es -Duser.country=ES" \
    "$BIN" deckcheck > "$OUT/deckcheck.log" 2>&1
tail -15 "$OUT/deckcheck.log"
# La del tiempo del buscador mide una maquina, no el programa: la primera
# busqueda va en frio, y en las maquinas virtuales de GitHub tarda 250-370 ms
# (en un PC normal, menos de 100). Las demas tardan lo mismo que en casa. Se
# avisa, pero no tumba el paquete.
# Lo mismo con traer las ediciones de una carta (limite 50 ms): en la maquina
# Intel de GitHub salio 72 ms el 14-10-2026 y tumbo el .dmg de x64.
TIEMPO='El buscador responde en menos de'
TIEMPO2='Las ediciones de UNA carta se traen al instante'
if grep -q "\[MAL\] $TIEMPO" "$OUT/deckcheck.log"; then
    echo "::warning::el buscador tarda mas de 150 ms en frio en esta maquina (ver deckcheck.log)"
fi
if grep -q "\[MAL\] $TIEMPO2" "$OUT/deckcheck.log"; then
    echo "::warning::traer las ediciones de una carta tarda mas de 50 ms en esta maquina (ver deckcheck.log)"
fi
if grep -E '\bFALLO\b|\[MAL\]' "$OUT/deckcheck.log" | grep -v "$TIEMPO" | grep -vq "$TIEMPO2" \
        || ! grep -Eq 'comprobaciones OK|TODO BIEN|OK - ' "$OUT/deckcheck.log"; then
    echo "::error::deckcheck no ha pasado con el paquete de Mac"
    fallos=$((fallos + 1))
fi

echo "== 2. La pantalla de inicio"
con_limite 600 "$BIN" ui --snapshot="$OUT/inicio.png" --wait=20 > "$OUT/inicio.log" 2>&1
tail -15 "$OUT/inicio.log"
if [ ! -s "$OUT/inicio.png" ]; then
    echo "::error::la ventana no ha llegado a pintarse"
    fallos=$((fallos + 1))
fi

echo "== 2b. Rogue Commander: una run sin ventana (roguecheck)"
# Desde la 1.0.67 el modo tambien sale en Mac (antes solo Windows y Android):
# una run de verdad, con un duelo ganado y otro perdido.
# roguecheck borra las runs guardadas y solo corre con los datos de la bateria;
# aqui la maquina es de usar y tirar (y el paquete ya esta hecho): se le deja.
con_limite 900 env JAVA_TOOL_OPTIONS="-Dneo.rogue.realData=true" "$BIN" roguecheck > "$OUT/roguecheck.log" 2>&1
tail -8 "$OUT/roguecheck.log"
if ! grep -Eq ' 0 mal' "$OUT/roguecheck.log"; then
    echo "::error::roguecheck no ha pasado con el paquete de Mac"
    fallos=$((fallos + 1))
fi

echo "== 3. Una partida contra la IA"
con_limite 900 "$BIN" ui --live --auto --snapshot="$OUT/partida.png" --wait=90 > "$OUT/partida.log" 2>&1
tail -15 "$OUT/partida.log"
if [ ! -s "$OUT/partida.png" ]; then
    echo "::warning::no ha salido la captura de la partida"
fi

echo "== 4. La Aventura, abierta desde el menu (como la abre el jugador)"
# Primero, sin ventanas: las reglas de la Aventura en Mac.
con_limite 120 "$BIN" adventuremaccheck > "$OUT/adventuremaccheck.log" 2>&1
tail -4 "$OUT/adventuremaccheck.log"
if ! grep -q '^OK - ' "$OUT/adventuremaccheck.log"; then
    echo "::error::adventuremaccheck no ha pasado con el paquete de Mac"
    fallos=$((fallos + 1))
fi
# El mismo paso que linux/probar.sh (sh4ka, GitHub #23): NeoForge se relanza a si
# mismo con "adventure". JAVA_TOOL_OPTIONS llega al padre y al hijo: autoLaunch la
# abre sola desde el menu, selftest monta un duelo, auto lo juega y al volver al
# mapa el hijo escribe "VUELTA AL ADVENTURE". El juego no se cierra solo: se
# vigila el registro y se cierra al volver o si el hijo revienta. Tope, 8 minutos.
DATOS="$HOME/Library/Application Support/Forge"
sin_opengl=0
rm -f "$DATOS/neo/adventure.log"
env JAVA_TOOL_OPTIONS="-Dneo.adventure.autoLaunch=true -Dneo.adventure.selftest=duel -Dneo.adventure.auto=true" \
    "$BIN" ui > "$OUT/aventura.log" 2>&1 &
aventura=$!
for _ in $(seq 1 96); do
    sleep 5
    kill -0 "$aventura" 2>/dev/null || break
    if grep -qs -e "VUELTA AL ADVENTURE" -e "Could not find or load main class" -e "se ha cerrado por un error" \
            "$OUT/aventura.log" "$DATOS/neo/adventure.log"; then
        sleep 5
        break
    fi
done
kill "$aventura" 2>/dev/null
pkill -f "$APP/" 2>/dev/null || true
# Uno que se haya quedado con el hilo principal atascado no atiende al kill
# normal, y el wait esperaria hasta el tope del trabajo entero (y sin .dmg).
sleep 10
pkill -9 -f "$APP/" 2>/dev/null || true
wait "$aventura" 2>/dev/null
cp "$DATOS/neo/adventure.log" "$OUT/" 2>/dev/null || true
tail -15 "$OUT/adventure.log" 2>/dev/null || tail -15 "$OUT/aventura.log"
# Rojo, solo lo que es del paquete: que no encuentre su clase o sus mapas. Lo
# demas depende de la maquina: las Intel de GitHub son virtuales y sin OpenGL, y
# libGDX no puede abrir ventana ("NSGL: Failed to find a suitable pixel format").
if grep -qs -e "Could not find or load main class" -e '"plane" is null' "$OUT/adventure.log" "$OUT/aventura.log"; then
    echo "::error::la Aventura no arranca desde el paquete de Mac (ver adventure.log)"
    fallos=$((fallos + 1))
elif grep -qs -e "GLFW_FORMAT_UNAVAILABLE" -e "suitable pixel format" "$OUT/adventure.log" "$OUT/aventura.log"; then
    echo "::warning::esta maquina no tiene OpenGL: la Aventura arranca pero no puede abrir su ventana (ver adventure.log)"
    sin_opengl=1
elif ! grep -qs "VUELTA AL ADVENTURE" "$OUT/adventure.log"; then
    echo "::warning::la Aventura no ha llegado a terminar el duelo de prueba (ver adventure.log)"
fi

echo "== 5. La Aventura sigue a su ventana (selftest=resize)"
# Que tras redimensionar la ventana el dialogo del mapa se vea y se pulse (la
# cueva del 28-12-2026, ver forge.neo.adventure.WindowFollow). Solo en CI:
# empieza una partida nueva y la autoguarda, y en un Mac de verdad pisaria la
# del jugador. Igual que el paso 4: se vigila el registro hasta "FIN", con el
# mismo tope, 8 minutos (generar el mundo nuevo va lento en GitHub).
# Si el paso 4 ya vio que no hay OpenGL, aqui tampoco habra ventana.
if [ "${CI:-}" = "true" ] && [ "$sin_opengl" = 1 ]; then
    echo "::notice::sin OpenGL (ver el paso 4): no se prueba la ventana de la Aventura"
elif [ "${CI:-}" = "true" ]; then
    rm -f "$DATOS/neo/adventure.log"
    # Los hs_err de un cierre nativo de Java van a la carpeta del hijo (los
    # recursos, dentro del .app) o a la temporal: los de despues de esta marca.
    marca="$OUT/.resize-marca"
    touch "$marca"
    # El hijo es el proceso de la Aventura: el java con AdventureNeoMain, o el
    # propio lanzador con "adventure" (ver AdventureLauncher.command).
    hijo='AdventureNeoMain|MacOS/NeoForge adventure'
    hijo_visto=0
    hijo_muerto=0
    env JAVA_TOOL_OPTIONS="-Dneo.adventure.autoLaunch=true -Dneo.adventure.selftest=resize" \
        "$BIN" ui > "$OUT/aventura-resize.log" 2>&1 &
    aventura=$!
    for _ in $(seq 1 96); do
        sleep 5
        if ! kill -0 "$aventura" 2>/dev/null; then
            hijo_muerto=1
            break
        fi
        if grep -qs -e "autoprueba resize: FIN" -e "Could not find or load main class" -e "se ha cerrado por un error" \
                -e "GLFW_FORMAT_UNAVAILABLE" -e "suitable pixel format" -e "A fatal error has been detected" \
                "$OUT/aventura-resize.log" "$DATOS/neo/adventure.log"; then
            sleep 2
            break
        fi
        # La Aventura (o NeoForge entero, arriba) se ha ido sin decir nada,
        # sin FIN: no hay a quien esperar.
        if pgrep -f "$hijo" > /dev/null 2>&1; then
            hijo_visto=1
        elif [ "$hijo_visto" = 1 ]; then
            hijo_muerto=1
            break
        fi
    done
    # Si se ha cerrado, se mira ANTES de cerrarla nosotros: lo que pase al
    # matarla no es de la prueba.
    cerrada=0
    hs_err="$( { grep -hos '/[^ ]*hs_err_pid[0-9]*\.log' "$OUT/aventura-resize.log" "$DATOS/neo/adventure.log"
        find "$APP" "${TMPDIR:-/tmp}" /tmp -name 'hs_err_pid*.log' -newer "$marca" 2>/dev/null; } | sort -u)"
    if [ -n "$hs_err" ] || grep -qs -e "se ha cerrado por un error" -e "A fatal error has been detected" \
            "$OUT/aventura-resize.log" "$DATOS/neo/adventure.log"; then
        cerrada=1
    elif [ "$hijo_muerto" = 1 ] && ! grep -qs "autoprueba resize: FIN" \
            "$OUT/aventura-resize.log" "$DATOS/neo/adventure.log"; then
        cerrada=1
    fi
    kill "$aventura" 2>/dev/null
    pkill -f "$APP/" 2>/dev/null || true
    sleep 10
    pkill -9 -f "$APP/" 2>/dev/null || true
    wait "$aventura" 2>/dev/null
    cp "$DATOS/neo/adventure.log" "$OUT/adventure-resize.log" 2>/dev/null || true
    grep -hs "autoprueba resize" "$OUT/adventure-resize.log" "$OUT/aventura-resize.log" | tail -20
    if [ -n "$hs_err" ]; then
        printf '%s\n' "$hs_err" | while IFS= read -r f; do
            cp "$f" "$OUT/" 2>/dev/null || true
        done
    fi
    # Sin OpenGL (las Intel de GitHub) no hay ventana que redimensionar: aviso, como en el paso 4.
    if grep -qs -e "GLFW_FORMAT_UNAVAILABLE" -e "suitable pixel format" \
            "$OUT/adventure-resize.log" "$OUT/aventura-resize.log"; then
        echo "::warning::esta maquina no tiene OpenGL: no se ha podido probar la ventana de la Aventura (ver adventure-resize.log)"
    elif [ "$cerrada" = 1 ]; then
        echo "::error::la Aventura se ha cerrado sola en la prueba de su ventana (ver adventure-resize.log${hs_err:+ y hs_err_pid*.log})"
        fallos=$((fallos + 1))
    elif grep -Eqs "autoprueba resize: [0-9]+ bien, [1-9][0-9]* mal" \
            "$OUT/adventure-resize.log" "$OUT/aventura-resize.log"; then
        echo "::error::la Aventura no sigue a su ventana: dialogo que no se ve o no se pulsa (ver adventure-resize.log)"
        fallos=$((fallos + 1))
    elif ! grep -qs "autoprueba resize: FIN" "$OUT/adventure-resize.log" "$OUT/aventura-resize.log"; then
        echo "::warning::la prueba de la ventana de la Aventura no ha llegado al final (ver adventure-resize.log)"
    fi
    rm -f "$marca"
else
    echo "(solo en CI: crea una partida y pisaria la del jugador)"
fi

# El registro propio del juego, por si hay que mirar mas.
cp "$HOME/Library/Application Support/Forge/neo/neo.log" "$OUT/" 2>/dev/null || true

exit $fallos
