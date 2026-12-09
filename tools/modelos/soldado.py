"""
Genera los dos soldados para GeckoLib, con el mismo esqueleto y las mismas animaciones:

- invader_soldier: saqueador con casco de nasal, cota de malla, pieles en los hombros, sobreveste rojo y negro roto,
  hacha propia y, a la espalda, el haz de escaleras si las lleva.
- ally_soldier: soldado del reino con capacete de ala ancha, sobreveste azul con emblema, espada y escudo.

Escribe `geckolib/models/entity/<id>.geo.json`, `geckolib/animations/entity/<id>.animation.json` y una textura por
variante, `textures/entity/<id>_<n>.png` (sustituyen a las skins de Bedrock: arte propio, sin licencias de terceros).

Uso: python tools/modelos/soldado.py   (sin dependencias)
     python tools/modelos/soldado.py preview <animación>   (fotogramas para Blockbench)

Coordenadas como en mago.py: 16 unidades por bloque, los pies en Y=0, la cara mira a -Z y la derecha está en -X.
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from mago import ASSETS, animation_file, build, noise, tint, vary, walk_swing  # noqa: E402

TEX = 128

# --- Paletas por variante -----------------------------------------------------------------------------------------------
SKINS = [(198, 150, 116), (168, 118, 86), (124, 84, 58), (214, 172, 140)]
HAIR = [(52, 36, 26), (92, 60, 34), (30, 26, 24), (130, 92, 54), (70, 70, 72)]

INVADER = [
    {"cloth": (128, 28, 30), "cloth_dark": (70, 14, 18), "skin": SKINS[0], "hair": HAIR[0], "beard": True},
    {"cloth": (96, 40, 24), "cloth_dark": (52, 22, 14), "skin": SKINS[1], "hair": HAIR[1], "beard": True},
    {"cloth": (40, 34, 36), "cloth_dark": (20, 16, 18), "skin": SKINS[0], "hair": HAIR[2], "beard": False},
    {"cloth": (112, 20, 44), "cloth_dark": (58, 10, 24), "skin": SKINS[2], "hair": HAIR[2], "beard": True},
    {"cloth": (138, 54, 22), "cloth_dark": (74, 28, 12), "skin": SKINS[3], "hair": HAIR[4], "beard": True},
]
ALLY = [
    {"cloth": (38, 70, 150), "cloth_dark": (22, 40, 92), "skin": SKINS[0], "hair": HAIR[1], "beard": False},
    {"cloth": (30, 58, 128), "cloth_dark": (16, 32, 76), "skin": SKINS[1], "hair": HAIR[0], "beard": True},
    {"cloth": (46, 82, 160), "cloth_dark": (26, 48, 100), "skin": SKINS[3], "hair": HAIR[3], "beard": False},
    {"cloth": (34, 64, 140), "cloth_dark": (18, 36, 84), "skin": SKINS[2], "hair": HAIR[2], "beard": True},
]

P = dict(INVADER[0], side="invader")  # la variante que se está pintando

MAIL = (122, 124, 130)
MAIL_DARK = (78, 80, 88)
IRON = (92, 94, 100)
IRON_DARK = (56, 58, 64)
STEEL = (176, 182, 190)
STEEL_LIGHT = (220, 226, 232)
STEEL_DARK = (120, 126, 136)
GOLD = (212, 170, 64)
GOLD_DARK = (150, 112, 38)
WHITE = (226, 222, 210)
FUR = (96, 74, 52)
FUR_DARK = (62, 46, 32)
LEATHER = (92, 58, 34)
LEATHER_DARK = (60, 38, 22)
TROUSERS = (58, 50, 44)
BOOT = (44, 30, 22)
WOOD = (110, 74, 42)
WOOD_DARK = (78, 52, 30)
LADDER = (150, 112, 64)
LADDER_DARK = (104, 76, 42)
EYE_WHITE = (232, 228, 220)
EYE = (40, 34, 30)
SIDES = ("north", "south", "east", "west")


# --- Pintores (como en mago.py: cubo, cara, x, y, ancho, alto -> color, brillo) --------------------------------------------

def solid(color, amount=0.07):
    def paint(cube, face, x, y, w, h):
        return vary(color, (cube, face, x, y, P["cloth"]), amount), None
    return paint


def skin(cube, face, x, y, w, h):
    return vary(P["skin"], (cube, face, x, y), 0.05), None


def face_invader(cube, face, x, y, w, h):
    if face != "north":
        if face == "up" or y < 3 or (face == "south" and y < 7):
            return vary(P["hair"], (cube, face, x, y), 0.1), None
        return skin(cube, face, x, y, w, h)
    # Ojos (fila 3), cejas (fila 2), nariz, barba de las filas 5 a 7.
    if y == 2 and x in (1, 2, 5, 6):
        return tint(P["hair"], 0.8), None
    if y == 3 and x in (1, 6):
        return EYE_WHITE, None
    if y == 3 and x in (2, 5):
        return EYE, None
    if y == 4 and x in (3, 4):
        return tint(P["skin"], 0.85), None
    if P["beard"] and y >= 5 and not (y == 5 and x in (3, 4)):
        return vary(P["hair"], (cube, x, y), 0.12), None
    if y == 6 and x in (2, 3, 4, 5):
        return tint(P["skin"], 0.7), None  # la boca
    if y < 2:
        return vary(P["hair"], (cube, face, x, y), 0.1), None
    return skin(cube, face, x, y, w, h)


def face_ally(cube, face, x, y, w, h):
    if face != "north":
        if face == "up" or y < 3 or (face == "south" and y < 6):
            return vary(P["hair"], (cube, face, x, y), 0.1), None
        return skin(cube, face, x, y, w, h)
    if y == 3 and x in (1, 6):
        return EYE_WHITE, None
    if y == 3 and x in (2, 5):
        return (52, 72, 110), None
    if y == 2 and x in (1, 2, 5, 6):
        return tint(P["hair"], 0.8), None
    if y == 4 and x in (3, 4):
        return tint(P["skin"], 0.85), None
    if P["beard"] and y == 5 and x in (1, 2, 5, 6):
        return vary(P["hair"], (cube, x, y), 0.1), None  # bigote
    if P["beard"] and y >= 6:
        return vary(P["hair"], (cube, x, y), 0.12), None
    if y == 6 and x in (3, 4):
        return tint(P["skin"], 0.72), None
    if y < 2:
        return vary(P["hair"], (cube, face, x, y), 0.1), None
    return skin(cube, face, x, y, w, h)


def mail(cube, face, x, y, w, h):
    # Anillas: un damero de claro y oscuro, desplazado en cada fila.
    c = MAIL if (x + y) % 2 == 0 else MAIL_DARK
    return vary(c, (cube, face, x, y), 0.06), None


def helm_invader(cube, face, x, y, w, h):
    c = vary(IRON, (cube, face, x, y), 0.08)
    if face in SIDES and y == h - 1:
        return IRON_DARK, None  # el borde de abajo
    if face in SIDES and x % 3 == 0:
        c = tint(c, 0.85)  # las placas remachadas
    if face in SIDES and y == 1 and x % 3 == 1:
        return STEEL, None  # remaches
    return c, None


def helm_ally(cube, face, x, y, w, h):
    c = vary(STEEL, (cube, face, x, y), 0.05)
    if face == "up" and (x + y) % 5 == 0:
        c = STEEL_LIGHT
    if face in SIDES and y == h - 1:
        return STEEL_DARK, None
    return c, None


def brim(cube, face, x, y, w, h):
    if face == "down":
        return STEEL_DARK, None
    if face == "up" and (x in (0, w - 1) or y in (0, h - 1)):
        return STEEL_LIGHT, None
    return vary(STEEL, (cube, face, x, y), 0.05), None


def tabard_invader(cube, face, x, y, w, h):
    # Roto por abajo: dientes irregulares.
    if face in SIDES and y >= h - 2 and noise(cube, face, x) > (0.1 if y == h - 1 else 0.6):
        return None, None
    c = vary(P["cloth"], (cube, face, x, y), 0.08)
    if face in ("north", "south") and x in (0, w - 1):
        return P["cloth_dark"], None
    # Una garra negra pintada en el pecho.
    if cube == "tabard" and face == "north" and 3 <= y <= 7 and x in (1, 3, 5) and (y - 3) >= abs(x - 3) // 2:
        return (18, 14, 14), None
    return c, None


def tabard_ally(cube, face, x, y, w, h):
    c = vary(P["cloth"], (cube, face, x, y), 0.05)
    if face in SIDES and y == h - 1:
        return GOLD_DARK, None
    if face in ("north", "south") and x in (0, w - 1):
        return WHITE, None
    # El emblema: una cruz dorada en el pecho.
    cx = w // 2
    if cube == "tabard" and face == "north" and ((x in (cx - 1, cx) and 2 <= y <= 9) or (y in (4, 5) and cx - 3 <= x <= cx + 2)):
        return (GOLD if (x + y) % 3 else GOLD_DARK), None
    return c, None


def fur(cube, face, x, y, w, h):
    c = FUR if noise(cube, face, x, y) > -0.2 else FUR_DARK
    if face == "down" or (face in SIDES and y == h - 1 and noise(cube, x) > 0.3):
        c = FUR_DARK
    return vary(c, (cube, face, x, y), 0.1), None


def belt(cube, face, x, y, w, h):
    if face == "north" and abs(x - (w - 1) / 2) <= 1:
        return (STEEL if P["side"] == "invader" else GOLD), None
    return vary(LEATHER, (cube, face, x, y), 0.08), None


def bracer(cube, face, x, y, w, h):
    if face in SIDES and y in (0, h - 1):
        return LEATHER_DARK, None
    return vary(LEATHER, (cube, face, x, y), 0.08), None


def gauntlet(cube, face, x, y, w, h):
    if face in SIDES and y == 0:
        return STEEL_LIGHT, None
    return vary(STEEL, (cube, face, x, y), 0.06), None


def sleeve(cube, face, x, y, w, h):
    return vary(P["cloth_dark"], (cube, face, x, y), 0.08), None


def trousers(cube, face, x, y, w, h):
    return vary(TROUSERS if P["side"] == "invader" else (64, 58, 52), (cube, face, x, y), 0.07), None


def boot(cube, face, x, y, w, h):
    if face in SIDES and y == 0:
        return tint(BOOT, 1.3), None
    return vary(BOOT, (cube, face, x, y), 0.1), None


def haft(cube, face, x, y, w, h):
    c = WOOD if (y + x) % 4 else WOOD_DARK
    if face in SIDES and y % 7 == 3:
        c = LEATHER_DARK  # tiras de cuero
    return vary(c, (cube, face, x, y), 0.05), None


def axe_head(cube, face, x, y, w, h):
    # El filo, más claro, en el lado de delante.
    if face in ("east", "west") and x == 0:
        return STEEL_LIGHT, None
    if face in ("east", "west") and x == 1:
        return STEEL, None
    return vary(IRON, (cube, face, x, y), 0.08), None


def blade(cube, face, x, y, w, h):
    if face in ("east", "west") and y in (0, h - 1):
        return STEEL_LIGHT, None
    if face in ("east", "west") and (x + y) % 9 == 0:
        return STEEL_LIGHT, None
    return vary(STEEL, (cube, face, x, y), 0.04), None


def gold(cube, face, x, y, w, h):
    if face == "up" or y == 0:
        return tint(GOLD, 1.12), None
    return vary(GOLD, (cube, face, x, y), 0.06), None


def grip(cube, face, x, y, w, h):
    return (LEATHER if y % 2 else LEATHER_DARK), None


def shield(cube, face, x, y, w, h):
    # La cara de fuera (en el UV de caja, «west» es la del lado izquierdo del soldado, +X): azul con borde de acero
    # y la cruz dorada.
    if face != "west":
        return vary(WOOD_DARK, (cube, face, x, y), 0.08), None
    if x in (0, w - 1) or y in (0, h - 1):
        return STEEL_DARK if (x + y) % 2 else STEEL, None
    cx = (w - 1) / 2
    if abs(x - cx) <= 0.5 or y in (4, 5):
        return (GOLD if (x + y) % 3 else GOLD_DARK), None
    return vary(P["cloth"], (cube, face, x, y), 0.06), None


def plank(cube, face, x, y, w, h):
    """Los tablones del haz para reparar el muro: abeto con las vetas a lo largo."""
    c = (112, 80, 48) if (x + (2 if face in ("up", "down") else 0)) % 5 else (92, 64, 38)
    if face in ("north", "south"):
        c = (128, 94, 58)  # la testa
    return vary(c, (cube, face, x, y), 0.06), None


def hammer_head(cube, face, x, y, w, h):
    if face in ("north", "south"):
        return STEEL_LIGHT, None
    return vary(IRON, (cube, face, x, y), 0.08), None


def rail(cube, face, x, y, w, h):
    return vary(LADDER if (y // 3) % 2 else LADDER_DARK, (cube, face, x, y), 0.06), None


def rung(cube, face, x, y, w, h):
    return vary(LADDER, (cube, face, x, y), 0.08), None


def cord(cube, face, x, y, w, h):
    return vary(LEATHER_DARK, (cube, face, x, y), 0.05), None


# --- Geometría ---------------------------------------------------------------------------------------------------------

def cube(name, origin, size, painter, **opts):
    return {"name": name, "origin": origin, "size": size, "painter": painter, **opts}


def ladder(prefix, x0, y0, z0, height, rungs_every=3):
    """Un tramo de escalera de mano: dos largueros y peldaños, de pie en (x0, y0, z0), 6 de ancho."""
    cubes = [cube(f"{prefix}_rail_l", [x0, y0, z0], [1, height, 1], rail), cube(f"{prefix}_rail_r", [x0 + 5, y0, z0], [1, height, 1], rail)]
    for i, y in enumerate(range(2, height - 1, rungs_every)):
        cubes.append(cube(f"{prefix}_rung_{i}", [x0 + 1, y0 + y, z0 + 0.25], [4, 1, 0.5], rung))
    return cubes


def skeleton(side):
    invader = side == "invader"
    bones = [
        {"name": "root", "pivot": [0, 0, 0]},
        {"name": "body", "parent": "root", "pivot": [0, 12, 0], "cubes": [
            cube("torso", [-4, 12, -2], [8, 12, 4], mail),
            cube("belt", [-4.5, 11, -2.5], [9, 2, 5], belt),
        ] + ([
            cube("furs", [-5.5, 21, -3], [11, 3.5, 6], fur),
            cube("tabard", [-3.5, 12.5, -2.6], [7, 9, 0.5], tabard_invader),
            cube("tabard_back", [-3.5, 12.5, 2.1], [7, 9, 0.5], tabard_invader),
        ] if invader else [
            cube("tabard", [-4.25, 12.5, -2.3], [8.5, 11, 4.6], tabard_ally),
        ])},
        # La falda del sobreveste, que se mece al andar.
        {"name": "tabard", "parent": "body", "pivot": [0, 12, 0], "cubes": [
            cube("skirt", [-3.5, 5, -2.6], [7, 7, 0.5], tabard_invader if invader else tabard_ally),
            cube("skirt_back", [-3.5, 5, 2.1], [7, 7, 0.5], tabard_invader if invader else tabard_ally),
        ]},
        {"name": "head", "parent": "body", "pivot": [0, 24, 0], "cubes": [
            cube("head", [-4, 24, -4], [8, 8, 8], face_invader if invader else face_ally),
        ] + ([
            cube("helm", [-4.5, 28.5, -4.5], [9, 4, 9], helm_invader),
            cube("helm_top", [-3, 32.5, -3], [6, 1, 6], helm_invader),
            cube("nasal", [-0.5, 25, -4.9], [1, 4, 0.6], helm_invader),
        ] if invader else [
            cube("helm", [-4.5, 28.5, -4.5], [9, 4, 9], helm_ally),
            cube("helm_top", [-3.5, 32.5, -3.5], [7, 1, 7], helm_ally),
            cube("brim", [-6.5, 28, -6.5], [13, 1, 13], brim),
        ])},
        {"name": "right_arm", "parent": "body", "pivot": [-5, 22, 0], "cubes": [
            cube("right_upper", [-8, 17, -2], [4, 7, 4], mail),
            cube("right_lower", [-8, 12, -2], [4, 5, 4], bracer if invader else gauntlet, inflate=0.2),
        ] + ([cube("right_fur", [-8.5, 21.5, -2.5], [5, 3, 5], fur)] if invader else [
            cube("right_pauldron", [-8.5, 21.5, -2.5], [5, 3, 5], helm_ally)])},
        {"name": "left_arm", "parent": "body", "pivot": [5, 22, 0], "cubes": [
            cube("left_upper", [4, 17, -2], [4, 7, 4], mail),
            cube("left_lower", [4, 12, -2], [4, 5, 4], bracer if invader else gauntlet, inflate=0.2),
        ] + ([cube("left_fur", [3.5, 21.5, -2.5], [5, 3, 5], fur)] if invader else [
            cube("left_pauldron", [3.5, 21.5, -2.5], [5, 3, 5], helm_ally)])},
        {"name": "right_leg", "parent": "root", "pivot": [-2, 12, 0], "cubes": [
            cube("right_leg", [-4, 3, -2], [4, 9, 4], trousers),
            cube("right_boot", [-4.2, 0, -2.4], [4.4, 4, 4.8], boot),
        ]},
        {"name": "left_leg", "parent": "root", "pivot": [2, 12, 0], "cubes": [
            cube("left_leg", [0, 3, -2], [4, 9, 4], trousers),
            cube("left_boot", [-0.2, 0, -2.4], [4.4, 4, 4.8], boot),
        ]},
    ]
    # El arma, en el puño derecho (Y = 13), apuntando hacia delante como un objeto en la mano.
    if invader:
        bones.append({"name": "weapon", "parent": "right_arm", "pivot": [-6, 13, -1], "cubes": [
            cube("haft", [-6.5, 12.5, -14], [1, 1, 17], haft),
            cube("axe_head", [-7, 13.5, -14], [2, 5, 4], axe_head),
            cube("axe_beard", [-7, 11.5, -13], [2, 2, 2], axe_head),
        ]})
        # El haz de escaleras a la espalda (visible solo si lleva) y la que sujeta al ponerla.
        bones.append({"name": "ladder_pack", "parent": "body", "pivot": [0, 16, 3], "cubes":
            # Por detrás de la cabeza (que llega a Z = 4), para que los largueros no la atraviesen.
            ladder("pack_a", -3, 5, 4.2, 22) + ladder("pack_b", -3, 7, 5.2, 22) + [
                cube("pack_cord", [-3.5, 17, 2.3], [7, 1, 3.9], cord),
            ]})
        bones.append({"name": "ladder_held", "parent": "right_arm", "pivot": [-6, 13, -1], "cubes": ladder("held", -9, 2, -6, 22)})
    else:
        bones.append({"name": "weapon", "parent": "right_arm", "pivot": [-6, 13, -1], "cubes": [
            cube("grip", [-6.5, 12.5, 0], [1, 1, 3], grip),
            cube("pommel", [-7, 12, 3], [2, 2, 1.5], gold),
            cube("guard", [-8.5, 12.5, -1], [5, 1, 1], gold),
            cube("blade", [-6.5, 12.25, -14], [1, 1.5, 13], blade),
        ]})
        bones.append({"name": "shield", "parent": "left_arm", "pivot": [8.5, 15, 0], "cubes": [
            cube("shield", [8.2, 8, -4.5], [1, 13, 9], shield),
        ]})
        # Para reparar el muro (docs/planes/reparar-muro.md): el martillo en la mano del arma y el haz de tablones bajo el
        # brazo izquierdo. Solo se ven mientras repara (`misc.repair`).
        bones.append({"name": "hammer", "parent": "right_arm", "pivot": [-6, 13, -1], "cubes": [
            cube("hammer_handle", [-6.5, 12.5, -8], [1, 1, 10], haft),
            cube("hammer_head", [-7.5, 11, -9.5], [3, 4, 2], hammer_head),
        ]})
        bones.append({"name": "planks", "parent": "left_arm", "pivot": [9, 13, 0], "cubes": [
            cube("plank_a", [8.2, 11, -6], [3, 1, 12], plank),
            cube("plank_b", [8.2, 12, -5.5], [3, 1, 12], plank),
            cube("plank_c", [8.2, 13, -6.5], [3, 1, 12], plank),
        ]})
    return bones


# --- Animaciones (convención de mago.py: X negativa = el brazo sube hacia delante) -----------------------------------------

HIDDEN = {0.0: [0, 0, 0]}
# El arma en guardia: inclinada hacia arriba por delante, no apuntando al frente.
GUARD = {0.0: [-50, 0, 0]}
SHOWN = {0.0: [1, 1, 1]}
# Lo que solo se ve a ratos: oculto en las animaciones de base, mostrado por el controlador de equipo.
HIDE = {"ladder_pack": {"scale": HIDDEN}, "ladder_held": {"scale": HIDDEN}, "hammer": {"scale": HIDDEN}, "planks": {"scale": HIDDEN}}

ANIMATIONS = {
    "misc.idle": {"length": 3.0, "loop": True, "bones": {
        "body": {"position": {0.0: [0, 0, 0], 1.5: [0, -0.25, 0], 3.0: [0, 0, 0]}},
        "head": {"rotation": {0.0: [0, 0, 0], 1.5: [2, 0, 0], 3.0: [0, 0, 0]}},
        "right_arm": {"rotation": {0.0: [-8, 0, 0], 1.5: [-10, 0, 2], 3.0: [-8, 0, 0]}},
        "left_arm": {"rotation": {0.0: [0, 0, -3], 1.5: [2, 0, -5], 3.0: [0, 0, -3]}},
        "weapon": {"rotation": GUARD},
        **HIDE,
    }},
    "move.walk": {"length": 1.0, "loop": True, "bones": {
        "right_leg": {"rotation": walk_swing(30)},
        "left_leg": {"rotation": walk_swing(30, phase=0.5)},
        "right_arm": {"rotation": walk_swing(14, phase=0.5, base=(-10, 0, 0))},
        "left_arm": {"rotation": walk_swing(24, base=(0, 0, -3))},
        "tabard": {"rotation": walk_swing(6)},
        "weapon": {"rotation": GUARD},
        "body": {"position": {0.0: [0, 0, 0], 0.25: [0, 0.5, 0], 0.5: [0, 0, 0], 0.75: [0, 0.5, 0], 1.0: [0, 0, 0]}},
        **HIDE,
    }},
    # Trepar: brazos y piernas alternos, como quien sube peldaño a peldaño.
    "move.climb": {"length": 0.8, "loop": True, "bones": {
        "right_arm": {"rotation": {0.0: [-165, 0, 0], 0.4: [-120, 0, 0], 0.8: [-165, 0, 0]}},
        "left_arm": {"rotation": {0.0: [-120, 0, 0], 0.4: [-165, 0, 0], 0.8: [-120, 0, 0]}},
        "right_leg": {"rotation": {0.0: [-35, 0, 0], 0.4: [0, 0, 0], 0.8: [-35, 0, 0]}},
        "left_leg": {"rotation": {0.0: [0, 0, 0], 0.4: [-35, 0, 0], 0.8: [0, 0, 0]}},
        "weapon": {"scale": HIDDEN},
        **HIDE,
    }},
    # El golpe: alza el arma por encima del hombro y la baja de un tajo. Vale para pelear y para picar.
    "attack.swing": {"length": 0.5, "loop": False, "bones": {
        "right_arm": {"rotation": {0.0: [-10, 0, 0], 0.18: [-170, 0, 12], 0.32: [-35, 0, -4], 0.5: [-10, 0, 0]}},
        "weapon": {"rotation": {0.0: [-50, 0, 0], 0.18: [-40, 0, 0], 0.32: [25, 0, 0], 0.5: [-50, 0, 0]}},
        "body": {"rotation": {0.0: [0, 0, 0], 0.18: [-6, -14, 0], 0.32: [10, 12, 0], 0.5: [0, 0, 0]}},
        "left_arm": {"rotation": {0.0: [0, 0, -3], 0.18: [-30, 0, -15], 0.32: [10, 0, -5], 0.5: [0, 0, -3]}},
    }},
    # Sujeta la escalera que va a poner, con el hacha guardada.
    "misc.ladder_hold": {"length": 1.0, "loop": True, "bones": {
        "right_arm": {"rotation": {0.0: [-38, 0, 0]}},
        "left_arm": {"rotation": {0.0: [-38, 0, 0]}},
        "weapon": {"scale": HIDDEN},
        "ladder_held": {"scale": SHOWN},
        "ladder_pack": {"scale": SHOWN},
    }},
    # Repara el muro: el martillo en vez de la espada y el haz de tablones bajo el brazo, sin el escudo.
    "misc.repair": {"length": 1.0, "loop": True, "bones": {
        "weapon": {"scale": HIDDEN},
        "shield": {"scale": HIDDEN},
        "hammer": {"scale": SHOWN, "rotation": {0.0: [-30, 0, 0]}},
        "planks": {"scale": SHOWN},
        "left_arm": {"rotation": {0.0: [-15, 0, -8]}},
    }},
    # Lleva el haz de escaleras a la espalda.
    "misc.ladder_pack": {"length": 1.0, "loop": True, "bones": {
        "ladder_pack": {"scale": SHOWN},
    }},
}


def write_unit(name, bones, animations, variants, side, glow=False):
    """Escribe el modelo, las animaciones (solo con los huesos que tiene) y una textura por variante; con `glow`,
    también su `<id>_<n>_glowmask.png` (lo que brilla en la oscuridad, como el cristal del mago)."""
    models = os.path.join(ASSETS, "geckolib", "models", "entity")
    anims = os.path.join(ASSETS, "geckolib", "animations", "entity")
    textures = os.path.join(ASSETS, "textures", "entity")
    for d in (models, anims, textures):
        os.makedirs(d, exist_ok=True)
    names = {b["name"] for b in bones}
    animations = {k: {**a, "bones": {b: ch for b, ch in a["bones"].items() if b in names}} for k, a in animations.items()}
    geo = None
    for i, v in enumerate(variants):
        P.clear()
        P.update(v, side=side)
        geo, color, lights = build(bones, name, TEX, TEX)
        color.save(os.path.join(textures, f"{name}_{i}.png"))
        if glow:
            lights.save(os.path.join(textures, f"{name}_{i}_glowmask.png"))
    geo["minecraft:geometry"][0]["description"]["visible_bounds_height"] = 3
    with open(os.path.join(models, f"{name}.geo.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(geo, f, indent="\t")
        f.write("\n")
    with open(os.path.join(anims, f"{name}.animation.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(animation_file(animations), f, indent="\t")
        f.write("\n")
    print(f"{name}: {sum(len(b.get('cubes', [])) for b in bones)} cubos, {len(variants)} variantes")


def write_soldier(name, side, variants):
    write_unit(name, skeleton(side), ANIMATIONS, variants, side)


def preview(animations, name):
    """Los fotogramas de una animación para la herramienta `create_animation` de Blockbench (ver mago.py)."""
    import mago
    mago.ANIMATIONS = animations
    return json.dumps(mago.blockbench_preview(name))


if __name__ == "__main__":
    if len(sys.argv) > 2 and sys.argv[1] == "preview":
        print(preview(ANIMATIONS, sys.argv[2]))
    else:
        write_soldier("invader_soldier", "invader", INVADER)
        write_soldier("ally_soldier", "ally", ALLY)
