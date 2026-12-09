"""
Genera los dos arqueros para GeckoLib, con el esqueleto de los soldados (`soldado.py`) y el arco en la mano izquierda:

- invader_archer: arquero saqueador con capucha y capa, el rostro tapado con un paño, arco corto recurvo de madera
  oscura y carcaj a la espalda.
- ally_archer: arquero del reino con gambesón azul acolchado, gorro de cuero con pluma, arco largo de madera clara y
  carcaj a la espalda.

Animaciones: las de base del soldado (reposo, andar, trepar), tensar el arco (`attack.draw`, mientras el juego dice que
usa el arco, como la pose de arco del esqueleto) y el golpe con el arco (`attack.swing`, el arquero invasor pelea
cuerpo a cuerpo dentro del castillo).

Uso: python tools/modelos/arquero.py   (sin dependencias)
     python tools/modelos/arquero.py preview <animación>
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import soldado as S  # noqa: E402
from soldado import P, cube, vary, tint, noise, SKINS, HAIR, SIDES  # noqa: E402

INVADER = [
    {"cloth": (70, 24, 26), "cloth_dark": (40, 12, 14), "skin": SKINS[0], "hair": HAIR[0], "beard": False},
    {"cloth": (44, 38, 34), "cloth_dark": (24, 20, 18), "skin": SKINS[1], "hair": HAIR[2], "beard": False},
    {"cloth": (78, 58, 34), "cloth_dark": (46, 32, 18), "skin": SKINS[2], "hair": HAIR[1], "beard": False},
    {"cloth": (56, 62, 40), "cloth_dark": (30, 34, 20), "skin": SKINS[3], "hair": HAIR[4], "beard": False},
]
ALLY = [
    {"cloth": (44, 78, 150), "cloth_dark": (26, 46, 96), "skin": SKINS[0], "hair": HAIR[1], "beard": False},
    {"cloth": (36, 66, 132), "cloth_dark": (20, 38, 82), "skin": SKINS[3], "hair": HAIR[3], "beard": False},
    {"cloth": (50, 86, 160), "cloth_dark": (30, 52, 104), "skin": SKINS[1], "hair": HAIR[0], "beard": True},
    {"cloth": (40, 72, 142), "cloth_dark": (22, 42, 90), "skin": SKINS[2], "hair": HAIR[2], "beard": False},
]

LEATHER = S.LEATHER
LEATHER_DARK = S.LEATHER_DARK
BOW_DARK = (70, 44, 26)
BOW_LIGHT = (178, 136, 82)
STRING = (222, 216, 196)
FLETCH_WHITE = (232, 230, 222)
FLETCH_RED = (168, 36, 32)
ARROW_HEAD = S.STEEL


# --- Pintores -----------------------------------------------------------------------------------------------------------

def jerkin(cube, face, x, y, w, h):
    """El jubón de cuero del saqueador, con costuras."""
    c = LEATHER if (y // 3) % 2 == 0 else tint(LEATHER, 0.92)
    if face in ("north", "south") and x == w // 2:
        return LEATHER_DARK, None  # los cordones
    return vary(c, (cube, face, x, y), 0.08), None


def gambeson(cube, face, x, y, w, h):
    """El gambesón acolchado del reino: franjas cosidas cada dos filas."""
    if y % 3 == 2:
        return P["cloth_dark"], None
    if face in ("north", "south") and x in (0, w - 1):
        return tint(P["cloth"], 0.85), None
    return vary(P["cloth"], (cube, face, x, y), 0.05), None


def skirt(cube, face, x, y, w, h):
    if P["side"] == "invader":
        if face in SIDES and y == h - 1 and noise(cube, face, x) > 0.2:
            return None, None
        return vary(P["cloth"], (cube, face, x, y), 0.08), None
    return gambeson(cube, face, x, y, w, h)


def hood(cube, face, x, y, w, h):
    c = vary(P["cloth"], (cube, face, x, y), 0.08)
    if face in SIDES and y == h - 1:
        return P["cloth_dark"], None
    if face == "up" and (x + y) % 4 == 0:
        return tint(c, 0.9), None
    return c, None


def cloak(cube, face, x, y, w, h):
    # Raída por abajo, como la del soldado.
    if face in SIDES and y >= h - 2 and noise(cube, face, x) > (0.0 if y == h - 1 else 0.6):
        return None, None
    c = vary(P["cloth"], (cube, face, x, y), 0.08)
    if face == "south" and x in (0, w - 1):
        return P["cloth_dark"], None
    return c, None


def scarf(cube, face, x, y, w, h):
    return vary(P["cloth_dark"], (cube, face, x, y), 0.1), None


def cap(cube, face, x, y, w, h):
    if face in SIDES and y == h - 1:
        return LEATHER_DARK, None
    return vary(LEATHER, (cube, face, x, y), 0.08), None


def feather(cube, face, x, y, w, h):
    return (FLETCH_RED if y < h - 2 else tint(FLETCH_RED, 0.75)), None


def bow(cube, face, x, y, w, h):
    base = BOW_DARK if P["side"] == "invader" else BOW_LIGHT
    if cube == "grip":
        return (LEATHER_DARK if y % 2 else LEATHER), None
    return vary(base, (cube, face, x, y), 0.06), None


def string(cube, face, x, y, w, h):
    return STRING, None


def quiver(cube, face, x, y, w, h):
    if face in SIDES and y in (0, h - 1):
        return LEATHER_DARK, None
    return vary(LEATHER if P["side"] == "invader" else (112, 72, 40), (cube, face, x, y), 0.08), None


def fletching(cube, face, x, y, w, h):
    if face == "up":
        return S.WOOD_DARK, None
    return (FLETCH_RED if (x + y) % 3 == 0 else FLETCH_WHITE), None


def shaft(cube, face, x, y, w, h):
    if cube == "arrow_head":
        return ARROW_HEAD, None
    if cube == "arrow_fletch":
        return FLETCH_WHITE if (x + y) % 2 else FLETCH_RED, None
    return vary(S.WOOD, (cube, face, x, y), 0.05), None


# --- Geometría ---------------------------------------------------------------------------------------------------------

def skeleton(side):
    invader = side == "invader"
    body = [
        cube("torso", [-4, 12, -2], [8, 12, 4], jerkin if invader else gambeson),
        cube("belt", [-4.5, 11, -2.5], [9, 2, 5], S.belt),
    ]
    if invader:
        body += [
            cube("mantle", [-5, 21, -3], [10, 3, 6], hood),
            cube("cloak", [-4.5, 6, 2.1], [9, 16, 0.6], cloak),
        ]
    # El carcaj, cruzado a la espalda, con las plumas asomando por encima del hombro derecho.
    qx = -1.5
    body += [
        cube("quiver", [qx, 12, 2.8], [3, 11, 3], quiver, rotation=[0, 0, -20], pivot=[0, 17, 4]),
        cube("quiver_arrows", [qx + 0.5, 23, 3.3], [2, 3, 2], fletching, rotation=[0, 0, -20], pivot=[0, 17, 4]),
    ]
    head = [cube("head", [-4, 24, -4], [8, 8, 8], S.face_invader if invader else S.face_ally)]
    if invader:
        head += [
            # Sin cara delantera ni de abajo: la abertura de la capucha (como la del mago).
            cube("hood", [-4.5, 23.5, -4.5], [9, 9, 9], hood, skip=("north", "down")),
            cube("hood_tip", [-2, 31.5, 1], [4, 2, 4], hood, rotation=[-25, 0, 0], pivot=[0, 32, 3]),
            cube("scarf", [-4.2, 24, -4.4], [8.4, 3.5, 0.6], scarf),
        ]
    else:
        head += [
            cube("cap", [-4.5, 29, -4.5], [9, 3, 9], cap),
            cube("cap_top", [-3.5, 32, -3.5], [7, 1, 7], cap),
            cube("feather", [3.8, 30, 0], [0.5, 6, 2], feather, rotation=[-20, 0, 0], pivot=[4, 30, 1]),
        ]
    long_bow = not invader
    # El arco, por delante del puño izquierdo (Y = 12): las palas se curvan hacia el blanco (-Z) desde la empuñadura y la
    # cuerda va del lado del arquero. El largo, más alto que el corto del saqueador.
    reach = 10 if long_bow else 7
    gz = -3.5
    bow_cubes = [
        cube("grip", [5.5, 10.5, gz], [1, 3, 1], bow),
        cube("limb_up", [5.5, 13.5, gz + 0.5], [1, reach - 2, 1], bow),
        cube("tip_up", [5.5, 11.5 + reach, gz + 1.5], [1, 2, 1], bow),
        cube("limb_down", [5.5, 10.5 - (reach - 2), gz + 0.5], [1, reach - 2, 1], bow),
        cube("tip_down", [5.5, 10.5 - reach, gz + 1.5], [1, 2, 1], bow),
        cube("string", [5.75, 11.5 - reach, gz + 2.6], [0.5, 2 * reach - 1, 0.3], string),
    ]
    if invader:
        # Las puntas del recurvo, vueltas hacia delante.
        bow_cubes += [
            cube("recurve_up", [5.5, 12.5 + reach, gz + 0.5], [1, 1, 1], bow),
            cube("recurve_down", [5.5, 9.5 - reach, gz + 0.5], [1, 1, 1], bow),
        ]
    bones = [
        {"name": "root", "pivot": [0, 0, 0]},
        {"name": "body", "parent": "root", "pivot": [0, 12, 0], "cubes": body},
        {"name": "tabard", "parent": "body", "pivot": [0, 12, 0], "cubes": [
            cube("skirt", [-4.2, 7, -2.3], [8.4, 5, 4.6], skirt),
        ]},
        {"name": "head", "parent": "body", "pivot": [0, 24, 0], "cubes": head},
        {"name": "right_arm", "parent": "body", "pivot": [-5, 22, 0], "cubes": [
            cube("right_upper", [-8, 17, -2], [4, 7, 4], hood if invader else gambeson),
            cube("right_lower", [-8, 12, -2], [4, 5, 4], S.bracer if invader else S.skin),
        ]},
        {"name": "left_arm", "parent": "body", "pivot": [5, 22, 0], "cubes": [
            cube("left_upper", [4, 17, -2], [4, 7, 4], hood if invader else gambeson),
            # El brazal del arquero, en el brazo del arco.
            cube("left_lower", [4, 12, -2], [4, 5, 4], S.bracer, inflate=0.2),
        ]},
        {"name": "bow", "parent": "left_arm", "pivot": [6, 12, gz + 0.5], "cubes": bow_cubes},
        # La flecha puesta en la cuerda, solo al tensar: de la cuerda tensada (+Z) al blanco (-Z).
        {"name": "arrow", "parent": "bow", "pivot": [6, 12, gz + 0.5], "cubes": [
            cube("arrow_shaft", [5.75, 11.75, gz - 6], [0.5, 0.5, 13], shaft),
            cube("arrow_head", [5.5, 11.5, gz - 7.5], [1, 1, 1.5], shaft),
            cube("arrow_fletch", [5.9, 11, gz + 5], [0.2, 2, 2.5], shaft),
        ]},
        {"name": "right_leg", "parent": "root", "pivot": [-2, 12, 0], "cubes": [
            cube("right_leg", [-4, 3, -2], [4, 9, 4], S.trousers),
            cube("right_boot", [-4.2, 0, -2.4], [4.4, 4, 4.8], S.boot),
        ]},
        {"name": "left_leg", "parent": "root", "pivot": [2, 12, 0], "cubes": [
            cube("left_leg", [0, 3, -2], [4, 9, 4], S.trousers),
            cube("left_boot", [-0.2, 0, -2.4], [4.4, 4, 4.8], S.boot),
        ]},
    ]
    return bones


# --- Animaciones --------------------------------------------------------------------------------------------------------

HIDE_ARROW = {"arrow": {"scale": S.HIDDEN}}

ANIMATIONS = {
    "misc.idle": {**S.ANIMATIONS["misc.idle"], "bones": {**S.ANIMATIONS["misc.idle"]["bones"], **HIDE_ARROW}},
    "move.walk": {**S.ANIMATIONS["move.walk"], "bones": {**S.ANIMATIONS["move.walk"]["bones"], **HIDE_ARROW}},
    "move.climb": {**S.ANIMATIONS["move.climb"], "bones": {**S.ANIMATIONS["move.climb"]["bones"], **HIDE_ARROW}},
    # Tensar: los dos brazos al frente como la pose de arco del juego (`HumanoidModel`, BOW_AND_ARROW: el izquierdo
    # girado 0,5 rad hacia dentro) y el arco enderezado en la mano, con la flecha puesta.
    "attack.draw": {"length": 0.4, "loop": False, "bones": {
        "left_arm": {"rotation": {0.0: [-20, 0, -3], 0.25: [-90, 28, 0], 0.4: [-90, 28, 0]}},
        # El giro hacia dentro del brazo se deshace en Z: GeckoLib aplica X, luego Y, luego Z (comprobado en Blockbench).
        "bow": {"rotation": {0.0: [0, 0, 0], 0.25: [90, 0, -28], 0.4: [90, 0, -28]}},
        "right_arm": {"rotation": {0.0: [-10, 0, 0], 0.25: [-90, -6, 0], 0.4: [-90, -6, 0]}},
        "arrow": {"scale": {0.0: [0, 0, 0], 0.15: [1, 1, 1]}},
    }},
    # El golpe cuerpo a cuerpo: un culatazo con el arco.
    "attack.swing": {"length": 0.45, "loop": False, "bones": {
        "left_arm": {"rotation": {0.0: [0, 0, -3], 0.15: [-110, -20, -10], 0.3: [-50, 10, 0], 0.45: [0, 0, -3]}},
        "body": {"rotation": {0.0: [0, 0, 0], 0.15: [0, 14, 0], 0.3: [6, -10, 0], 0.45: [0, 0, 0]}},
        "arrow": {"scale": S.HIDDEN},
    }},
}


if __name__ == "__main__":
    if len(sys.argv) > 2 and sys.argv[1] == "preview":
        print(S.preview(ANIMATIONS, sys.argv[2]))
    else:
        S.write_unit("invader_archer", skeleton("invader"), ANIMATIONS, INVADER, "invader")
        S.write_unit("ally_archer", skeleton("ally"), ANIMATIONS, ALLY, "ally")
