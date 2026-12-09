"""
Genera el pirómano aliado para GeckoLib: túnica roja y ocre, mandil y guantes de cuero chamuscados, capucha de cuero
y una vara de latón con un brasero en la punta. Al cargar (`BoltCharge`, 1 s) alza la vara y una llama le crece en la
mano izquierda; al soltar la lanza hacia delante. La llama y la brasa brillan en la oscuridad (`_glowmask`).

Uso: python tools/modelos/piromano.py   (sin dependencias)
     python tools/modelos/piromano.py preview <animación>
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
import soldado as S  # noqa: E402
from soldado import P, cube, vary, tint, noise, SKINS, HAIR, SIDES  # noqa: E402

VARIANTS = [
    {"cloth": (156, 46, 26), "cloth_dark": (96, 26, 14), "trim": (204, 140, 48), "skin": SKINS[0], "hair": HAIR[1], "beard": True},
    {"cloth": (140, 36, 30), "cloth_dark": (84, 20, 16), "trim": (190, 128, 40), "skin": SKINS[3], "hair": HAIR[3], "beard": False},
    {"cloth": (170, 62, 22), "cloth_dark": (110, 36, 12), "trim": (214, 160, 60), "skin": SKINS[2], "hair": HAIR[2], "beard": True},
    {"cloth": (124, 30, 36), "cloth_dark": (72, 16, 20), "trim": (196, 136, 52), "skin": SKINS[1], "hair": HAIR[0], "beard": False},
]

SOOT = (40, 34, 30)
APRON = (84, 56, 36)
FLAME = [(255, 236, 140), (255, 180, 60), (240, 110, 30), (200, 60, 20)]
BRASS = (196, 150, 70)
BRASS_DARK = (130, 94, 40)


def tunic(cube, face, x, y, w, h):
    if face in SIDES and y == h - 1:
        return P["trim"], None
    c = vary(P["cloth"], (cube, face, x, y), 0.06)
    # Hollín en los bajos.
    if face in SIDES and y >= h - 3 and noise(cube, face, x, y) > 0.3:
        return tint(c, 0.6), None
    return c, None


def apron(cube, face, x, y, w, h):
    c = vary(APRON, (cube, face, x, y), 0.1)
    if noise(cube, face, x, y, 7) > 0.55:
        return SOOT, None  # quemaduras
    if face == "north" and x in (0, w - 1):
        return tint(APRON, 0.7), None
    return c, None


def coif(cube, face, x, y, w, h):
    c = vary(S.LEATHER, (cube, face, x, y), 0.08)
    if face in SIDES and y == h - 1:
        return S.LEATHER_DARK, None
    if face == "south" and y % 3 == 1:
        return tint(c, 0.85), None
    return c, None


def glove(cube, face, x, y, w, h):
    if face in SIDES and y == 0:
        return P["trim"], None
    c = vary(S.LEATHER_DARK, (cube, face, x, y), 0.1)
    if face in SIDES and y >= h - 2 and noise(cube, face, x, y) > 0.0:
        return SOOT, None
    return c, None


def sleeve(cube, face, x, y, w, h):
    return vary(P["cloth_dark"], (cube, face, x, y), 0.06), None


def brass(cube, face, x, y, w, h):
    if face == "up" or y == 0:
        return tint(BRASS, 1.12), None
    return vary(BRASS if (x + y) % 3 else BRASS_DARK, (cube, face, x, y), 0.05), None


def rod(cube, face, x, y, w, h):
    c = S.WOOD_DARK if (y + x) % 4 else S.LEATHER_DARK
    if face in SIDES and y % 6 == 2:
        return BRASS, None
    return vary(c, (cube, face, x, y), 0.05), None


def ember(cube, face, x, y, w, h):
    c = FLAME[int((noise(cube, face, x, y) + 1) * 1.5) % 3 + 1]
    return c, c


def flame(cube, face, x, y, w, h):
    # Más clara en el centro y arriba.
    k = min(3, max(0, int(y * 3 / max(1, h - 1)) if face in SIDES else 0))
    if face == "up":
        k = 0
    c = FLAME[k] if face in SIDES else FLAME[1]
    return c, c


def skeleton():
    return [
        {"name": "root", "pivot": [0, 0, 0]},
        {"name": "body", "parent": "root", "pivot": [0, 12, 0], "cubes": [
            cube("torso", [-4, 12, -2], [8, 12, 4], tunic),
            cube("apron", [-3.5, 8, -2.6], [7, 13, 0.5], apron),
            cube("belt", [-4.5, 11, -2.5], [9, 2, 5], S.belt),
            cube("pouch", [2.5, 9, -3.2], [2, 3, 1], brass),
        ]},
        {"name": "tabard", "parent": "body", "pivot": [0, 12, 0], "cubes": [
            cube("skirt", [-4.3, 5, -2.3], [8.6, 7, 4.6], tunic),
        ]},
        {"name": "head", "parent": "body", "pivot": [0, 24, 0], "cubes": [
            cube("head", [-4, 24, -4], [8, 8, 8], S.face_ally),
            # La capucha de cuero, abierta por delante, y su esclavina sobre los hombros.
            cube("coif", [-4.5, 23.5, -4.5], [9, 9, 9], coif, skip=("north", "down")),
            cube("coif_cape", [-5, 21, -3], [10, 3, 6], coif),
        ]},
        {"name": "right_arm", "parent": "body", "pivot": [-5, 22, 0], "cubes": [
            cube("right_sleeve", [-8, 16, -2], [4, 8, 4], sleeve),
            cube("right_glove", [-8, 12, -2], [4, 4, 4], glove, inflate=0.2),
        ]},
        {"name": "left_arm", "parent": "body", "pivot": [5, 22, 0], "cubes": [
            cube("left_sleeve", [4, 16, -2], [4, 8, 4], sleeve),
            cube("left_glove", [4, 12, -2], [4, 4, 4], glove, inflate=0.2),
        ]},
        # La llama que crece en la mano izquierda al cargar (oculta el resto del tiempo).
        {"name": "flame", "parent": "left_arm", "pivot": [6, 10, 0], "cubes": [
            cube("flame", [5, 8, -1], [2, 3, 2], flame),
            cube("flame_core", [5.5, 10.5, -0.5], [1, 1.5, 1], flame),
        ]},
        # La vara de latón con su brasero, como el bastón del mago: por delante del puño (Z = -3).
        {"name": "staff", "parent": "right_arm", "pivot": [-6, 13, -3], "cubes": [
            cube("rod", [-6.5, 3, -3.5], [1, 22, 1], rod),
            cube("cage", [-7.5, 25, -4.5], [3, 3, 3], brass),
            cube("ember", [-7, 25.5, -4], [2, 2, 2], ember, inflate=0.1),
            cube("cap", [-7, 28, -4], [2, 1, 2], brass),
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


HIDE_FLAME = {"flame": {"scale": S.HIDDEN}}


def base(name, extra=None):
    a = S.ANIMATIONS[name]
    bones = {k: v for k, v in a["bones"].items() if k != "weapon"}
    return {**a, "bones": {**bones, **HIDE_FLAME, **(extra or {})}}


ANIMATIONS = {
    "misc.idle": base("misc.idle", {"staff": {"rotation": {0.0: [10, 0, 0], 1.5: [12, 0, 0], 3.0: [10, 0, 0]}}}),
    "move.walk": base("move.walk", {"staff": {"rotation": S.walk_swing(6, base=(12, 0, 0))}}),
    "move.climb": base("move.climb", {"staff": {"scale": S.HIDDEN}}),
    # Cargar (los 20 ticks de `BoltCharge`): alza la vara y la mano izquierda, donde la llama crece.
    "attack.charge": {"length": 1.0, "loop": False, "bones": {
        "right_arm": {"rotation": {0.0: [-10, 0, 0], 0.35: [-110, 0, 12], 1.0: [-115, 0, 12]}},
        "staff": {"rotation": {0.0: [10, 0, 0], 0.35: [110, 0, -12], 1.0: [115, 0, -12]}},
        "left_arm": {"rotation": {0.0: [0, 0, -3], 0.35: [-70, 15, -10], 1.0: [-75, 15, -10]}},
        "flame": {"scale": {0.0: [0.2, 0.2, 0.2], 0.6: [1.2, 1.2, 1.2], 1.0: [1.6, 1.6, 1.6]}},
        "body": {"rotation": {0.0: [0, 0, 0], 0.35: [4, 0, 0], 1.0: [5, 0, 0]}},
    }},
    # Soltar (el golpe del juego al lanzar, `BoltShot`): empuja la llama hacia delante, que se va con la bola.
    "attack.swing": {"length": 0.6, "loop": False, "bones": {
        "left_arm": {"rotation": {0.0: [-75, 15, -10], 0.12: [-95, 0, 0], 0.6: [0, 0, -3]}},
        "flame": {"scale": {0.0: [1.6, 1.6, 1.6], 0.1: [0, 0, 0]}},
        "right_arm": {"rotation": {0.0: [-115, 0, 12], 0.15: [-60, 0, 0], 0.6: [-10, 0, 0]}},
        "staff": {"rotation": {0.0: [115, 0, -12], 0.15: [50, 0, 0], 0.6: [10, 0, 0]}},
        "body": {"rotation": {0.0: [5, 0, 0], 0.12: [-6, 0, 0], 0.6: [0, 0, 0]}},
    }},
}


if __name__ == "__main__":
    if len(sys.argv) > 2 and sys.argv[1] == "preview":
        print(S.preview(ANIMATIONS, sys.argv[2]))
    else:
        S.write_unit("ally_pyromancer", skeleton(), ANIMATIONS, VARIANTS, "ally", glow=True)
