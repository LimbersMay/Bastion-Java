"""
Genera el guerrero aliado para GeckoLib: el tanque que aguanta la puerta. Armadura de placas, yelmo cerrado con
cimera azul, sobreveste corto del reino y un hacha grande. Esqueleto y animaciones de los soldados (`soldado.py`),
con un tajo a dos manos.

Uso: python tools/modelos/guerrero.py   (sin dependencias)
     python tools/modelos/guerrero.py preview <animación>
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import soldado as S  # noqa: E402
from soldado import P, cube, vary, tint, SKINS, HAIR, SIDES  # noqa: E402

VARIANTS = [
    {"cloth": (38, 70, 150), "cloth_dark": (22, 40, 92), "skin": SKINS[0], "hair": HAIR[0], "beard": True, "plume": (38, 70, 150)},
    {"cloth": (30, 58, 128), "cloth_dark": (16, 32, 76), "skin": SKINS[1], "hair": HAIR[1], "beard": True, "plume": (226, 222, 210)},
    {"cloth": (46, 82, 160), "cloth_dark": (26, 48, 100), "skin": SKINS[2], "hair": HAIR[2], "beard": True, "plume": (212, 170, 64)},
    {"cloth": (34, 64, 140), "cloth_dark": (18, 36, 84), "skin": SKINS[3], "hair": HAIR[4], "beard": True, "plume": (150, 30, 32)},
]

PLATE = (150, 156, 166)
PLATE_LIGHT = (200, 206, 214)
PLATE_DARK = (92, 96, 106)


def plate(cube, face, x, y, w, h):
    """Placas de acero: una franja clara arriba de cada lámina y remaches en los bordes."""
    if face in SIDES and y % 4 == 0:
        return PLATE_LIGHT, None
    if face in SIDES and y % 4 == 3:
        return PLATE_DARK, None
    if face in SIDES and x in (0, w - 1) and y % 4 == 2:
        return S.GOLD_DARK, None
    return vary(PLATE, (cube, face, x, y), 0.04), None


def greathelm(cube, face, x, y, w, h):
    c = vary(PLATE, (cube, face, x, y), 0.04)
    if face == "north":
        if y in (3, 4) and x not in (0, w // 2, w - 1):
            return (18, 18, 22), None  # la mirilla
        if y >= 6 and x not in (w // 2,) and (x + y) % 2 == 0 and 1 <= x <= w - 2:
            return (30, 30, 36), None  # los respiraderos
        if x == w // 2:
            return S.GOLD, None  # la cruz de refuerzo
        if y == 5:
            return S.GOLD, None
    if face in SIDES and y == h - 1:
        return PLATE_DARK, None
    if face == "up":
        return tint(c, 1.08), None
    return c, None


def plume(cube, face, x, y, w, h):
    return vary(P["plume"], (cube, face, x, y), 0.1), None


def surcoat(cube, face, x, y, w, h):
    if face in SIDES and y == h - 1:
        return S.GOLD_DARK, None
    c = vary(P["cloth"], (cube, face, x, y), 0.05)
    cx = w // 2
    if cube == "surcoat" and face == "north" and ((x in (cx - 1, cx) and 1 <= y <= 7) or (y in (3, 4) and cx - 3 <= x <= cx + 2)):
        return (S.GOLD if (x + y) % 3 else S.GOLD_DARK), None
    return c, None


def axe_head(cube, face, x, y, w, h):
    if face in ("east", "west") and x == 0:
        return S.STEEL_LIGHT, None
    if face in ("east", "west") and x == 1:
        return S.STEEL, None
    if face in ("east", "west") and (x + y) % 5 == 0:
        return S.GOLD_DARK, None  # el grabado
    return vary(PLATE_DARK, (cube, face, x, y), 0.06), None


def skeleton():
    return [
        {"name": "root", "pivot": [0, 0, 0]},
        {"name": "body", "parent": "root", "pivot": [0, 12, 0], "cubes": [
            cube("torso", [-4, 12, -2], [8, 12, 4], plate, inflate=0.3),
            cube("surcoat", [-4.25, 13, -2.6], [8.5, 9, 5.2], surcoat),
            cube("belt", [-4.5, 11, -2.7], [9, 2, 5.4], S.belt),
            cube("gorget", [-4.5, 22.5, -2.8], [9, 2, 5.6], plate),
        ]},
        {"name": "tabard", "parent": "body", "pivot": [0, 12, 0], "cubes": [
            cube("skirt", [-4.25, 6, -2.6], [8.5, 5, 5.2], surcoat),
        ]},
        {"name": "head", "parent": "body", "pivot": [0, 24, 0], "cubes": [
            cube("head", [-4, 24, -4], [8, 8, 8], S.face_ally),
            cube("helm", [-4.5, 23.5, -4.5], [9, 9.5, 9], greathelm),
            cube("crest", [-0.5, 33, -3.5], [1, 3, 7], plume),
        ]},
        {"name": "right_arm", "parent": "body", "pivot": [-5, 22, 0], "cubes": [
            cube("right_upper", [-8, 17, -2], [4, 7, 4], plate),
            cube("right_lower", [-8, 12, -2], [4, 5, 4], S.gauntlet, inflate=0.3),
            cube("right_pauldron", [-9.5, 20.5, -3], [6, 4, 6], plate),
        ]},
        {"name": "left_arm", "parent": "body", "pivot": [5, 22, 0], "cubes": [
            cube("left_upper", [4, 17, -2], [4, 7, 4], plate),
            cube("left_lower", [4, 12, -2], [4, 5, 4], S.gauntlet, inflate=0.3),
            cube("left_pauldron", [3.5, 20.5, -3], [6, 4, 6], plate),
        ]},
        {"name": "right_leg", "parent": "root", "pivot": [-2, 12, 0], "cubes": [
            cube("right_leg", [-4, 3, -2], [4, 9, 4], plate, inflate=0.2),
            cube("right_boot", [-4.2, 0, -2.6], [4.4, 3.5, 5], plate),
        ]},
        {"name": "left_leg", "parent": "root", "pivot": [2, 12, 0], "cubes": [
            cube("left_leg", [0, 3, -2], [4, 9, 4], plate, inflate=0.2),
            cube("left_boot", [-0.2, 0, -2.6], [4.4, 3.5, 5], plate),
        ]},
        # El hacha grande, en el puño derecho como la del soldado, más larga y con doble hoja.
        {"name": "weapon", "parent": "right_arm", "pivot": [-6, 13, -1], "cubes": [
            cube("haft", [-6.5, 12.5, -19], [1, 1, 23], S.haft),
            cube("axe_head", [-7.5, 13.5, -19], [3, 7, 5], axe_head),
            cube("axe_beard", [-7.5, 10.5, -18], [3, 3, 3], axe_head),
            cube("axe_back", [-7, 12, -20], [2, 3, 1.5], axe_head),
            cube("pommel", [-7, 12, 4], [2, 2, 1], S.gold),
        ]},
    ]


ANIMATIONS = {
    "misc.idle": S.ANIMATIONS["misc.idle"],
    "move.walk": S.ANIMATIONS["move.walk"],
    "move.climb": S.ANIMATIONS["move.climb"],
    # El tajo, a dos manos: las dos alzan el hacha y la bajan juntas.
    "attack.swing": {"length": 0.6, "loop": False, "bones": {
        "right_arm": {"rotation": {0.0: [-10, 0, 0], 0.22: [-165, 0, 15], 0.38: [-30, 0, 0], 0.6: [-10, 0, 0]}},
        "left_arm": {"rotation": {0.0: [0, 0, -3], 0.22: [-160, 0, -25], 0.38: [-35, -20, -10], 0.6: [0, 0, -3]}},
        "weapon": {"rotation": {0.0: [-50, 0, 0], 0.22: [-35, 0, 0], 0.38: [20, 0, 0], 0.6: [-50, 0, 0]}},
        "body": {"rotation": {0.0: [0, 0, 0], 0.22: [-8, 0, 0], 0.38: [14, 0, 0], 0.6: [0, 0, 0]}},
    }},
}


if __name__ == "__main__":
    if len(sys.argv) > 2 and sys.argv[1] == "preview":
        print(S.preview(ANIMATIONS, sys.argv[2]))
    else:
        S.write_unit("ally_warrior", skeleton(), ANIMATIONS, VARIANTS, "ally")
