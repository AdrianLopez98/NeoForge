"""Mete los recursos del motor DENTRO del APK, en un solo zip.

Hermano de preparar-recursos.py, que hace lo mismo para empujarlos con
"adb push". La diferencia no es tecnica sino de para que sirve cada uno:

    preparar-recursos.py  ->  probar en ESTA maquina, con el cable puesto
    empaquetar-recursos.py -> el PRODUCTO: un APK que se instala y funciona

Es el paso 8 del plan y el requisito de la decision 10: que el juego funcione
entero sin PC y sin internet. Mientras los recursos vayan por "adb push", el
APK no es un producto: es media instalacion.

POR QUE UN SOLO ZIP Y NO LOS 55.034 FICHEROS SUELTOS EN assets/

  1. AssetManager.open() NO PUEDE leer un asset comprimido de mas de 1 MB.
     Con un zip suelto marcado noCompress se lee de un tiron; con los ficheros
     sueltos habria que ir uno a uno igualmente.
  2. Sacar 55.034 ficheros de assets/ de uno en uno tarda minutos en un movil.
     De un zip es un solo flujo.
  3. Y el zip de dentro (cardsfolder.zip) se queda tal cual: el motor lo lee
     comprimido, asi que no hay que tocarlo.

EL ZIP DE FUERA VA A DEFLATE 1 a proposito: la mitad de lo que lleva ya esta
comprimido (el cardsfolder y los PNG de Aventura), asi que apretar mas cuesta
minutos de compilacion y no baja nada. Lo que si baja son los 59 MB de texto
de languages/, y eso ya lo pilla el nivel 1.

PERFILES

    todo    (por defecto)  res/ entera MENOS lo que esta aplicacion no abre
                           nunca (ver FUERA).  La Aventura entra siempre -
                           decision 10 y el aviso a gritos de la seccion 9 del
                           las notas de diseño: AVENTURA NO SE QUEDA FUERA NUNCA.
    jugar                  lo que hace falta para una partida de Commander:
                           el minimo de arranque + quest/ (los 173 precons).
                           Es un APK de prueba, y lo dice el sello.
    ninguno                sin recursos.  Vuelve al  adb push  de siempre.
"""
import hashlib
import os
import sys
import zipfile

# Lo que el motor necesita para leer la base de cartas y ARRANCAR. La lista es
# la misma de preparar-recursos.py, y esta medida quitando cosas hasta que dejo
# de arrancar - no copiada de ningun sitio.
MINIMO = [
    "editions", "blockdata", "formats", "lists", "setlookup",
    "tokenscripts", "ai", "defaults", "effects",
]

# Los 173 preconstruidos de Commander viven en quest/commanderprecons, asi que
# sin quest/ no hay con que jugar aunque el motor arranque.
JUGAR = MINIMO + ["quest"]

# Un idioma basta; los diez son 59 MB.
IDIOMAS = ("en-US", "es-ES")

# ---------------------------------------------------------------------------
# LO QUE ESTA APLICACION NO ABRE NUNCA, en NINGUN perfil.
#
# ⚠️ Esto NO es el recorte del perfil "jugar", que deja fuera modos que SI
# existen y por eso avisa a gritos.  Esto es otra cosa: carpetas que ningun
# camino de este APK puede llegar a leer, comprobadas una a una el 12-09-2026
# (decision 79).  Son 229 MB extraidos en el movil y ~170 del propio APK: casi
# la mitad de lo que ocupaba.
#
# LA REGLA PARA TOCAR ESTA LISTA: se quita una carpeta de aqui en cuanto algo
# la lea.  Y no hace falta acordarse: el menu ya apaga la tarjeta de un modo al
# que le falten sus carpetas (decision 77), asi que el dia que alguien
# implemente Planar Conquest se enterara en la primera pantalla.
FUERA = {
    # ⚠️ "adventure" y "skins" ESTUVIERON AQUI HASTA EL 18-09-2026, y salieron
    # por la regla de arriba: algo empezo a leerlas.  Son el modo Aventura de
    # verdad (el Adventure de Forge, decision 94): sus mapas, sprites y mundos
    # (~150 MB) y el tema con el que pinta su interfaz (18 MB).  Sin ellas la
    # tarjeta del modo sale apagada diciendo cual falta.
    #
    # ⚠️ Y "music" SALIO EL 23-09-2026 por la misma regla: ya suena (ver
    # engine/Musica.kt).  17 MB, las ocho pistas de fabrica de menus y partida.
    # La de la Aventura no es esta: viaja dentro de adventure/common/music.
    #
    # Y "sound" detras, el mismo dia (decision 119): los efectos, 1 MB.  La
    # Aventura tambien los lee de aqui - no trae carpeta de sonido propia -,
    # asi que sin ella su mapa tambien era mudo.
    #
    # Y "conquest" SALIO EL 24-12-2026: Planar Conquest ya se juega aqui
    # (decision 870).  1.434 ficheros de texto, 1 MB escaso dentro del zip.
    #
    # Lo que sigue fuera no lo abre nadie.
    # 1 MB.  El tutorial se descarto el 12-09-2026 (enmienda a la decision 10):
    # no tiene destinatario.  Entra aqui por lo mismo que los demas - nada lo
    # abre - y no como excepcion suelta que haya que recordar.
    "tutorial",
}


def cartas_a_zip(z, cardsfolder):
    """Las 33.692 cartas van comprimidas DENTRO de la carpeta, no al lado.

    CardStorageReader hace  new File(cardsfolder, "cardsfolder.zip")  y ademas
    exige que  cardsfolder  exista Y sea un directorio, asi que hace falta la
    carpeta aunque solo lleve el zip dentro.
    """
    import io
    buf = io.BytesIO()
    n = 0
    with zipfile.ZipFile(buf, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as inner:
        for dp, _, fns in os.walk(cardsfolder):
            for fn in fns:
                if not fn.endswith(".txt"):
                    continue
                full = os.path.join(dp, fn)
                inner.write(full, os.path.relpath(full, cardsfolder).replace("\\", "/"))
                n += 1
    datos = buf.getvalue()
    # ZIP_STORED para este: ya esta comprimido, deflatearlo otra vez es tiempo
    # de compilacion regalado a cambio de cero bytes.
    z.writestr(
        zipfile.ZipInfo("cardsfolder/cardsfolder.zip"), datos,
        compress_type=zipfile.ZIP_STORED,
    )
    print("  cardsfolder.zip: %d cartas, %.1f MB" % (n, len(datos) / 1048576))
    return 1


def quiere(nombre, perfil):
    # FUERA manda sobre el perfil: no es un recorte de alcance, es que no se
    # lee.  Ponerlo solo en "todo" dejaria que "jugar" arrastrara 229 MB que
    # tampoco usa.
    if nombre in FUERA:
        return False
    if perfil == "todo":
        return True
    return nombre in JUGAR or nombre == "languages"


def main():
    if len(sys.argv) < 4:
        print("uso: empaquetar-recursos.py <res/> <salida.zip> <perfil>")
        return 2
    origen, salida, perfil = sys.argv[1], sys.argv[2], sys.argv[3]

    cardsfolder = os.path.join(origen, "cardsfolder")
    if not os.path.isdir(cardsfolder):
        print("*** No encuentro los recursos en: " + os.path.abspath(origen))
        return 1

    os.makedirs(os.path.dirname(salida), exist_ok=True)
    ficheros = 0
    huella = hashlib.sha1()
    huella.update(perfil.encode("utf-8"))

    with zipfile.ZipFile(salida, "w", zipfile.ZIP_DEFLATED, compresslevel=1) as z:
        ficheros += cartas_a_zip(z, cardsfolder)

        for nombre in sorted(os.listdir(origen)):
            if nombre == "cardsfolder" or not quiere(nombre, perfil):
                continue
            ruta = os.path.join(origen, nombre)
            if not os.path.isdir(ruta):
                z.write(ruta, nombre)
                ficheros += 1
                huella.update(nombre.encode("utf-8"))
                continue
            for dp, _, fns in os.walk(ruta):
                for fn in sorted(fns):
                    full = os.path.join(dp, fn)
                    rel = os.path.relpath(full, origen).replace("\\", "/")
                    # De languages/ solo dos ficheros salvo en el perfil entero:
                    # los diez idiomas son 59 MB de los 290.
                    if perfil != "todo" and rel.startswith("languages/"):
                        if not any(i in fn for i in IDIOMAS):
                            continue
                    z.write(full, rel)
                    ficheros += 1
                    huella.update(rel.encode("utf-8"))

    tam = os.path.getsize(salida)
    # EL SELLO: lo que la aplicacion compara para saber si tiene que volver a
    # extraer. Sin el, un APK nuevo con mas recursos dejaria los viejos puestos
    # y el modo que acabas de anyadir saldria vacio - sin un solo error, que es
    # justo el fallo que la seccion 9 del las notas de diseño manda no repetir.
    sello = "perfil=%s\nficheros=%d\nbytes=%d\nhuella=%s\n" % (
        perfil, ficheros, tam, huella.hexdigest()[:16])
    with open(os.path.splitext(salida)[0] + ".sello", "w", encoding="ascii") as f:
        f.write(sello)

    print("  %s: %d ficheros, %.1f MB  (perfil %s)"
          % (os.path.basename(salida), ficheros, tam / 1048576, perfil))
    if perfil != "todo":
        print("")
        print("  *** PERFIL '%s': este APK NO lleva res/ entera. ***" % perfil)
        print("      Se quedan fuera, entre otros:  adventure/ (sin modo Aventura),")
        print("      puzzle/, draft/, sealed/, cube/, skins/, music/ (sin musica).")
        print("      Ninguno da error: la pantalla sale vacia.")
        print("      Para el APK de verdad, compila sin  -Pneo.res.")
        print("")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
