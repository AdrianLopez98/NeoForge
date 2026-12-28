#!/usr/bin/env bash
# Prueba el NeoForge.app YA empaquetado, con su propio Java y sus cartas: no el
# arbol compilado. Lo que se quiere saber es si la aplicacion que se descarga
# arranca en un Mac, y eso solo lo dice la aplicacion que se descarga.
#
#   1. deckcheck: el motor carga las 33.000 cartas desde el zip del paquete y
#      las reglas de construccion se aplican. Sin ventana. Si falla, rojo.
#   2. la pantalla de inicio, capturada: que JavaFX abre ventana en un Mac.
#   3. una partida de verdad contra la IA, capturada a mitad.
#   4. la Aventura, abierta desde el menu y con un duelo jugado solo.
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
# 27-12-2026: la primera vez que se probo en un Mac (un MacBook Pro M2 Pro) la
# Aventura funciono: Forge ya arranca libGDX con useGlfwAsync, y JavaFX y
# libGDX se reparten bien los hilos. Aqui se prueba lo que alli no: el .app,
# que no trae bin/java y se relanza a si mismo con "adventure" (ver
# AdventureLauncher.command y el mismo paso de linux/probar.sh), y sin perfil.
# JAVA_TOOL_OPTIONS llega al padre y al hijo: neo.adventure.mac ensenya la
# casilla (ver AdventureLauncher.availableHere), autoLaunch la abre sola,
# selftest monta un duelo y auto lo juega hasta el final. Al volver al mapa el
# hijo escribe "VUELTA AL ADVENTURE".
#
# Primero, sin ventanas, las cuentas de la Aventura en Mac.
con_limite 120 "$BIN" adventuremaccheck > "$OUT/adventuremaccheck.log" 2>&1
tail -4 "$OUT/adventuremaccheck.log"
if ! grep -q '^OK - ' "$OUT/adventuremaccheck.log"; then
    echo "::error::adventuremaccheck no ha pasado con el paquete de Mac"
    fallos=$((fallos + 1))
fi
DATOS="$HOME/Library/Application Support/Forge"
rm -f "$DATOS/neo/adventure.log"
env JAVA_TOOL_OPTIONS="-Dneo.adventure.mac=true -Dneo.adventure.autoLaunch=true -Dneo.adventure.selftest=duel -Dneo.adventure.auto=true" \
    "$BIN" ui > "$OUT/aventura.log" 2>&1 &
aventura=$!
# El juego no se cierra solo al acabar el duelo (vuelve al mapa): se vigila el
# registro y se cierra en cuanto vuelve o el hijo revienta. Tope, 8 minutos.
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
wait "$aventura" 2>/dev/null
cp "$DATOS/neo/adventure.log" "$OUT/" 2>/dev/null || true
tail -15 "$OUT/adventure.log" 2>/dev/null || tail -15 "$OUT/aventura.log"
# Sin OpenGL no hay ventana del mapa: aviso, no error. CI de macOS x64,
# 28-12-2026: las maquinas Intel de GitHub son virtuales y sin tarjeta grafica.
# JavaFX dibuja por software (prism.sw), pero libGDX necesita OpenGL y GLFW se
# para con "NSGL: Failed to find a suitable pixel format". Hasta ahi todo lo
# del paquete ya ha funcionado (relanzarse con "adventure", JavaFX, el motor);
# un Mac de verdad, Intel o no, trae OpenGL. Que no encuentre la clase
# principal sigue siendo error: eso si es del paquete.
SIN_OPENGL=(-e "GLFW_FORMAT_UNAVAILABLE" -e "Couldn't create window")
if grep -qs "Could not find or load main class" "$OUT/adventure.log" "$OUT/aventura.log"; then
    echo "::error::la Aventura no arranca desde el paquete de Mac (ver adventure.log)"
    fallos=$((fallos + 1))
elif grep -qs "${SIN_OPENGL[@]}" "$OUT/adventure.log" "$OUT/aventura.log"; then
    echo "::warning::esta maquina no tiene OpenGL: la Aventura arranca pero no puede abrir su ventana (ver adventure.log)"
elif grep -qs "se ha cerrado por un error" "$OUT/adventure.log" "$OUT/aventura.log"; then
    echo "::error::la Aventura no arranca desde el paquete de Mac (ver adventure.log)"
    fallos=$((fallos + 1))
elif ! grep -qs "VUELTA AL ADVENTURE" "$OUT/adventure.log"; then
    echo "::warning::la Aventura no ha llegado a terminar el duelo de prueba (ver adventure.log)"
fi

# El registro propio del juego, por si hay que mirar mas.
cp "$HOME/Library/Application Support/Forge/neo/neo.log" "$OUT/" 2>/dev/null || true

exit $fallos
