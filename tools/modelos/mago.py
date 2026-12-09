"""
Genera el modelo del mago invasor para GeckoLib (docs/planes/identidad-mago.md):

- assets/bastion/geckolib/models/entity/invader_wizard.geo.json  (geometría Bedrock 1.12, que GeckoLib lee)
- assets/bastion/textures/entity/invader_wizard.png               (textura, pintada aquí píxel a píxel)
- assets/bastion/textures/entity/invader_wizard_glowmask.png      (lo que brilla: cristal, ojos, runas)

Uso: python tools/modelos/mago.py   (sin dependencias; Python 3.9+)

Coordenadas de la geometría Bedrock: 16 unidades por bloque, Y hacia arriba, los pies en Y=0, la cara mira a -Z
(norte) y la derecha del mago está en -X, como `geometry.humanoid`.
"""
import json
import math
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from png import Image  # noqa: E402

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "bastion")
NAME = "invader_wizard"
TEX_W, TEX_H = 128, 128

# --- Paleta -----------------------------------------------------------------------------------------------------------
ROBE = (62, 32, 98)
ROBE_DARK = (38, 19, 60)
HOOD = (50, 25, 82)
MANTLE = (34, 20, 48)
GOLD = (204, 166, 60)
GOLD_LIGHT = (240, 206, 96)
GOLD_DARK = (148, 112, 38)
LEATHER = (76, 47, 27)
BOOT = (40, 27, 19)
WOOD = (94, 61, 35)
WOOD_DARK = (66, 42, 24)
SHADOW = (30, 23, 36)
SKIN = (122, 112, 108)
BEARD = (158, 156, 160)
BEARD_DARK = (118, 116, 122)
RUNE = (196, 96, 255)
EYE = (226, 140, 255)
CRYSTAL_CORE = (255, 220, 255)
CRYSTAL_EDGE = (168, 64, 255)


def noise(*key) -> float:
    """Ruido determinista en [-1, 1] (el mismo modelo cada vez que se genera)."""
    h = 2166136261
    for part in key:
        for ch in str(part):
            h = ((h ^ ord(ch)) * 16777619) & 0xFFFFFFFF
    h ^= h >> 13
    h = (h * 0x5BD1E995) & 0xFFFFFFFF
    h ^= h >> 15
    return (h / 0xFFFFFFFF) * 2 - 1


def tint(c, k: float):
    return tuple(max(0, min(255, int(round(v * k)))) for v in c[:3])


def vary(c, key, amount=0.07):
    return tint(c, 1 + noise(*key) * amount)


# --- Pintores: (cubo, cara, x, y, ancho, alto) -> (color o None si transparente, brillo o None) ------------------------

def robe(cube, face, x, y, w, h, trim=False, runes=False):
    side = face in ("north", "south", "east", "west")
    c = vary(ROBE, (cube, face, x, y))
    if side and x % 3 == 2:  # pliegues
        c = tint(c, 0.86)
    if side and trim:
        if y == h - 1:
            return GOLD_DARK, None
        if y == h - 2:
            return vary(GOLD, (cube, face, x, y), 0.05), None
        if runes and y == h - 4 and x % 4 == 1:
            return RUNE, RUNE
        if y == h - 3:
            return ROBE_DARK, None
    return c, None


def skirt_low(cube, face, x, y, w, h):
    if face == "up":
        return ROBE_DARK, None
    if face == "down":
        return SHADOW, None
    return robe(cube, face, x, y, w, h, trim=True, runes=True)


def skirt_up(cube, face, x, y, w, h):
    return robe(cube, face, x, y, w, h)


def torso(cube, face, x, y, w, h):
    if face == "north" and x in (w // 2 - 1, w // 2):
        if y % 3 == 1:
            return GOLD, None
        return ROBE_DARK, None
    return robe(cube, face, x, y, w, h)


def mantle(cube, face, x, y, w, h):
    c = vary(MANTLE, (cube, face, x, y))
    if face in ("north", "south", "east", "west") and y == h - 1:
        return GOLD_DARK, None
    if face == "north" and y == 1 and x in (w // 2 - 1, w // 2):
        return GOLD_LIGHT, None
    return c, None


def belt(cube, face, x, y, w, h):
    c = vary(LEATHER, (cube, face, x, y))
    if face == "north" and abs(x - (w - 1) / 2) <= 1.5:
        return (GOLD_LIGHT if y == 0 else GOLD), None
    return c, None


def pouch(cube, face, x, y, w, h):
    if face == "north" and y == 0:
        return GOLD_DARK, None
    return vary(LEATHER, (cube, face, x, y)), None


def head(cube, face, x, y, w, h):
    if face != "north":
        return vary(SHADOW, (cube, face, x, y), 0.1), None
    # La cara, en la sombra de la capucha: solo se ven los ojos.
    if y == 3 and x in (1, 2, 5, 6):
        return EYE, EYE
    if y == 4 and x in (1, 2, 5, 6):
        return (58, 36, 70), None
    if x in (3, 4) and y in (4, 5):
        return (46, 36, 50), None
    return vary(SHADOW, (cube, face, x, y), 0.12), None


def hood(cube, face, x, y, w, h):
    c = vary(HOOD, (cube, face, x, y))
    if face in ("east", "west", "south") and y == h - 1:
        return GOLD_DARK, None
    # Borde de la abertura: la columna de cada lado más cercana a la cara.
    if face in ("east", "west") and (x == 0 or x == w - 1) and noise(cube, face, x) > -2:
        edge_front = x == (0 if face == "west" else w - 1)
        if edge_front:
            return GOLD, None
    if face == "up" and (y == 0):
        return GOLD, None
    if face in ("east", "west", "south") and x % 3 == 1:
        c = tint(c, 0.88)
    return c, None


def hood_tip(cube, face, x, y, w, h):
    return vary(HOOD, (cube, face, x, y)), None


def beard(cube, face, x, y, w, h):
    # Más larga por el centro, con mechones sueltos: nada de rayas regulares.
    if y == h - 1 and x not in (w // 2 - 1, w // 2):
        return None, None
    if y == h - 2 and x in (0, w - 1):
        return None, None
    c = BEARD
    if noise(cube, face, x, y) > 0.35:
        c = BEARD_DARK
    if x in (w // 2 - 1, w // 2) and y < h - 2 and noise(cube, "c", y) > 0.2:
        c = tint(BEARD, 1.08)
    return vary(c, (cube, face, x, y), 0.05), None


def sleeve(cube, face, x, y, w, h):
    return robe(cube, face, x, y, w, h)


def cuff(cube, face, x, y, w, h):
    if face == "down":
        return SHADOW, None
    return robe(cube, face, x, y, w, h, trim=True)


def hand(cube, face, x, y, w, h):
    return vary(SKIN, (cube, face, x, y), 0.08), None


def leg(cube, face, x, y, w, h):
    return vary(ROBE_DARK, (cube, face, x, y)), None


def boot(cube, face, x, y, w, h):
    return vary(BOOT, (cube, face, x, y), 0.1), None


def shaft(cube, face, x, y, w, h):
    c = WOOD if (x + (y // 5)) % 2 == 0 else WOOD_DARK
    if y % 9 == 4 and x == 0:
        c = tint(WOOD_DARK, 0.8)  # nudos
    if face in ("up", "down"):
        c = WOOD_DARK
    return vary(c, (cube, face, x, y), 0.05), None


def gold(cube, face, x, y, w, h):
    if face == "up" or y == 0:
        return GOLD_LIGHT, None
    if y == h - 1:
        return GOLD_DARK, None
    return vary(GOLD, (cube, face, x, y), 0.06), None


def crystal(cube, face, x, y, w, h):
    # Degradado del centro al borde de cada cara: todo brilla.
    cx, cy = (w - 1) / 2, (h - 1) / 2
    d = math.hypot((x - cx) / max(1, w / 2), (y - cy) / max(1, h / 2))
    k = max(0.0, min(1.0, d))
    c = tuple(int(CRYSTAL_CORE[i] * (1 - k) + CRYSTAL_EDGE[i] * k) for i in range(3))
    return c, c


# --- Geometría ---------------------------------------------------------------------------------------------------------
# Cada cubo: nombre, hueso, origen, tamaño, pintor y opciones (inflate, rotation, pivot, caras sin dibujar).

def cube(name, origin, size, painter, **opts):
    return {"name": name, "origin": origin, "size": size, "painter": painter, **opts}


BONES = [
    {"name": "root", "pivot": [0, 0, 0]},
    {"name": "body", "parent": "root", "pivot": [0, 12, 0], "cubes": [
        cube("torso", [-4, 12, -2], [8, 12, 4], torso),
        cube("mantle", [-5, 20, -3], [10, 4, 6], mantle),
        cube("belt", [-4.5, 11.5, -2.5], [9, 2, 5], belt),
        cube("pouch", [2, 9, -3.5], [2, 3, 1], pouch),
    ]},
    {"name": "robe", "parent": "body", "pivot": [0, 12, 0], "cubes": [
        cube("skirt_up", [-4.5, 6, -2.5], [9, 6, 5], skirt_up),
        cube("skirt_low", [-5, 0.5, -3], [10, 6, 6], skirt_low),
    ]},
    {"name": "head", "parent": "body", "pivot": [0, 24, 0], "cubes": [
        cube("head", [-4, 24, -4], [8, 8, 8], head),
        cube("beard", [-3, 21, -4.5], [6, 6, 1], beard),
    ]},
    {"name": "hood", "parent": "head", "pivot": [0, 24, 0], "cubes": [
        # Sin cara delantera ni de abajo: la abertura de la capucha.
        cube("hood", [-5, 23, -5], [10, 10, 10], hood, skip=("north", "down")),
        cube("hood_tip", [-2.5, 31, 0], [5, 3, 5], hood_tip, rotation=[-22, 0, 0], pivot=[0, 31, 2.5]),
        cube("hood_point", [-1.5, 32, 3], [3, 3, 3], hood_tip, rotation=[-45, 0, 0], pivot=[0, 32, 4.5]),
    ]},
    {"name": "right_arm", "parent": "body", "pivot": [-5, 22, 0], "cubes": [
        cube("right_sleeve", [-8, 13, -2], [4, 11, 4], sleeve),
        cube("right_cuff", [-8.5, 10, -2.5], [5, 4, 5], cuff),
        cube("right_hand", [-7.5, 9, -5], [3, 3, 4], hand),
    ]},
    # El bastón, agarrado por delante de la manga (Z = -3,5): si fuera por el centro del brazo, la manga lo taparía.
    {"name": "staff", "parent": "right_arm", "pivot": [-6, 10.5, -3.5], "cubes": [
        cube("shaft", [-6.75, 1, -4.25], [1.5, 31, 1.5], shaft),
        cube("staff_ring", [-7.5, 31, -5], [3, 2, 3], gold),
        cube("prong_a", [-7.5, 33, -5], [1, 3, 1], gold),
        cube("prong_b", [-5.5, 33, -5], [1, 3, 1], gold),
        cube("prong_c", [-7.5, 33, -3], [1, 3, 1], gold),
        cube("prong_d", [-5.5, 33, -3], [1, 3, 1], gold),
    ]},
    {"name": "crystal", "parent": "staff", "pivot": [-6, 35, -3.5], "cubes": [
        cube("crystal", [-7, 33, -4.5], [2, 4, 2], crystal, rotation=[0, 45, 0], pivot=[-6, 35, -3.5]),
        cube("crystal_tip", [-6.5, 37, -4], [1, 1.5, 1], crystal, rotation=[0, 45, 0], pivot=[-6, 35, -3.5]),
    ]},
    {"name": "left_arm", "parent": "body", "pivot": [5, 22, 0], "cubes": [
        cube("left_sleeve", [4, 13, -2], [4, 11, 4], sleeve),
        cube("left_cuff", [3.5, 10, -2.5], [5, 4, 5], cuff),
        cube("left_hand", [4.5, 9, -1.5], [3, 2, 3], hand),
    ]},
    {"name": "right_leg", "parent": "root", "pivot": [-2, 12, 0], "cubes": [
        cube("right_leg", [-4, 2, -2], [4, 10, 4], leg),
        cube("right_boot", [-3.9, 0, -4], [3.8, 2, 5], boot),
    ]},
    {"name": "left_leg", "parent": "root", "pivot": [2, 12, 0], "cubes": [
        cube("left_leg", [0, 2, -2], [4, 10, 4], leg),
        cube("left_boot", [0.1, 0, -4], [3.8, 2, 5], boot),
    ]},
]


# --- Animaciones (formato de animación Bedrock 1.8, que GeckoLib lee tal cual) -------------------------------------------
# Convención Bedrock: rotación X negativa = el brazo sube hacia delante (`animation.humanoid.bow_and_arrow`: -90).
# Cada animación: duración, bucle y, por hueso, canales {tiempo: [x, y, z]}.

def walk_swing(amplitude, phase=0.0, base=(0, 0, 0), axis=0):
    """Balanceo de un paso de 1 s: base + amplitud en 0, -amplitud en 0,5 (o al revés con phase=0,5)."""
    sign = -1 if phase else 1
    def at(k):
        v = list(base)
        v[axis] += k * amplitude * sign
        return v
    return {0.0: at(1), 0.25: at(0), 0.5: at(-1), 0.75: at(0), 1.0: at(1)}


ANIMATIONS = {
    # Reposo: respira y sujeta el bastón algo adelantado.
    "misc.idle": {"length": 3.0, "loop": True, "bones": {
        "body": {"position": {0.0: [0, 0, 0], 1.5: [0, -0.3, 0], 3.0: [0, 0, 0]}},
        "head": {"rotation": {0.0: [0, 0, 0], 1.5: [3, 0, 0], 3.0: [0, 0, 0]}},
        "right_arm": {"rotation": {0.0: [-10, 0, 0], 1.5: [-12, 0, 0], 3.0: [-10, 0, 0]}},
        "staff": {"rotation": {0.0: [10, 0, 0], 1.5: [12, 0, 0], 3.0: [10, 0, 0]}},
        "left_arm": {"rotation": {0.0: [0, 0, -3], 1.5: [2, 0, -5], 3.0: [0, 0, -3]}},
    }},
    # Andar: pasos bajo la túnica, la túnica se mece, el bastón acompaña.
    "move.walk": {"length": 1.0, "loop": True, "bones": {
        "right_leg": {"rotation": walk_swing(25)},
        "left_leg": {"rotation": walk_swing(25, phase=0.5)},
        "robe": {"rotation": walk_swing(4)},
        "left_arm": {"rotation": walk_swing(18, base=(0, 0, -3))},
        "right_arm": {"rotation": walk_swing(6, phase=0.5, base=(-12, 0, 0))},
        "staff": {"rotation": walk_swing(6, base=(12, 0, 0))},
        "body": {"position": {0.0: [0, 0, 0], 0.25: [0, 0.4, 0], 0.5: [0, 0, 0], 0.75: [0, 0.4, 0], 1.0: [0, 0, 0]}},
    }},
    # Cargar (los 20 ticks de `BoltCharge`): alza el bastón por delante, la otra mano abierta, el cristal crece.
    "attack.charge": {"length": 1.0, "loop": False, "bones": {
        "right_arm": {"rotation": {0.0: [-10, 0, 0], 0.35: [-125, 0, 10], 1.0: [-130, 0, 10]}},
        "staff": {"rotation": {0.0: [10, 0, 0], 0.35: [125, 0, -10], 1.0: [130, 0, -10]}},
        "left_arm": {"rotation": {0.0: [0, 0, -3], 0.35: [-55, 20, -25], 1.0: [-60, 20, -28]}},
        "body": {"rotation": {0.0: [0, 0, 0], 0.35: [4, 0, 0], 1.0: [5, 0, 0]}},
        "head": {"rotation": {0.0: [0, 0, 0], 0.35: [-6, 0, 0], 1.0: [-8, 0, 0]}},
        "crystal": {"scale": {0.0: [1, 1, 1], 0.6: [1.4, 1.4, 1.4], 1.0: [1.6, 1.6, 1.6]}},
    }},
    # Soltar: golpe del bastón hacia delante y vuelta al reposo.
    "attack.cast": {"length": 0.6, "loop": False, "bones": {
        "right_arm": {"rotation": {0.0: [-130, 0, 10], 0.1: [-75, 0, 0], 0.6: [-10, 0, 0]}},
        "staff": {"rotation": {0.0: [130, 0, -10], 0.1: [30, 0, 0], 0.6: [10, 0, 0]}},
        "left_arm": {"rotation": {0.0: [-60, 20, -28], 0.15: [-20, 0, -10], 0.6: [0, 0, -3]}},
        "body": {"rotation": {0.0: [5, 0, 0], 0.1: [-6, 0, 0], 0.6: [0, 0, 0]}},
        "crystal": {"scale": {0.0: [1.6, 1.6, 1.6], 0.1: [0.8, 0.8, 0.8], 0.6: [1, 1, 1]}},
    }},
    # El cristal flota y gira siempre (controlador propio).
    "misc.crystal": {"length": 2.0, "loop": True, "bones": {
        "crystal": {
            "rotation": {0.0: [0, 0, 0], 2.0: [0, 360, 0]},
            "position": {0.0: [0, 0, 0], 1.0: [0, 0.6, 0], 2.0: [0, 0, 0]},
        },
    }},
}


def animation_file(animations):
    out = {}
    for name, a in animations.items():
        bones = {}
        for bone, channels in a["bones"].items():
            bones[bone] = {ch: {f"{t:g}" if t % 1 else f"{t:.1f}": v for t, v in sorted(keys.items())} for ch, keys in channels.items()}
        entry = {"animation_length": a["length"], "bones": bones}
        if a["loop"]:
            entry["loop"] = True
        out[name] = entry
    return {"format_version": "1.8.0", "animations": out}


def blockbench_preview(name):
    """Los fotogramas de una animación en coordenadas del editor de Blockbench (X e Y de la rotación y X de la
    posición, con el signo cambiado), para verla con la herramienta `create_animation` del MCP."""
    a = ANIMATIONS[name]
    bones = {}
    for bone, channels in a["bones"].items():
        frames = {}
        for ch, keys in channels.items():
            for t, v in keys.items():
                if ch == "rotation":
                    v = [-v[0], -v[1], v[2]]
                elif ch == "position":
                    v = [-v[0], v[1], v[2]]
                frames.setdefault(t, {"time": t})[ch] = v
        bones[bone] = [frames[t] for t in sorted(frames)]
    return {"name": name, "animation_length": a["length"], "loop": a["loop"], "bones": bones}


def face_sizes(size):
    w, h, d = (max(1, math.ceil(v)) for v in size)
    return w, h, d, {
        "up": (w, d), "down": (w, d),
        "east": (d, h), "north": (w, h), "west": (d, h), "south": (w, h),
    }


def face_offsets(w, h, d):
    """Posición de cada cara dentro del bloque del cubo, como el UV de caja de Bedrock."""
    return {
        "up": (d, 0), "down": (d + w, 0),
        "east": (0, d), "north": (d, d), "west": (d + w, d), "south": (2 * d + w, d),
    }


def pack(cubes, tex_w, tex_h):
    """Coloca el bloque de caras de cada cubo en la textura (estanterías, de más alto a más bajo)."""
    blocks = []
    for c in cubes:
        w, h, d, _ = face_sizes(c["size"])
        blocks.append((c, 2 * d + 2 * w, d + h))
    blocks.sort(key=lambda b: -b[2])
    x = y = shelf = 0
    for c, bw, bh in blocks:
        if x + bw > tex_w:
            x, y, shelf = 0, y + shelf, 0
        if y + bh > tex_h:
            raise SystemExit(f"No cabe en {tex_w}x{tex_h}: {c['name']}")
        c["uv"] = (x, y)
        x += bw
        shelf = max(shelf, bh)


def build(bones, name, tex_w, tex_h):
    cubes = [c for b in bones for c in b.get("cubes", [])]
    pack(cubes, tex_w, tex_h)
    color = Image(tex_w, tex_h)
    glow = Image(tex_w, tex_h)
    geo_bones = []
    for b in bones:
        gb = {k: v for k, v in b.items() if k != "cubes"}
        if "cubes" in b:
            gb["cubes"] = []
            for c in b["cubes"]:
                w, h, d, sizes = face_sizes(c["size"])
                offs = face_offsets(w, h, d)
                u0, v0 = c["uv"]
                uv = {}
                for face, (fw, fh) in sizes.items():
                    if face in c.get("skip", ()):
                        continue
                    fu, fv = u0 + offs[face][0], v0 + offs[face][1]
                    uv[face] = {"uv": [fu, fv], "uv_size": [fw, fh]}
                    for py in range(fh):
                        for px in range(fw):
                            col, gl = c["painter"](c["name"], face, px, py, fw, fh)
                            if col is not None:
                                color.set(fu + px, fv + py, col)
                            if gl is not None:
                                glow.set(fu + px, fv + py, gl)
                gc = {"origin": c["origin"], "size": c["size"], "uv": uv}
                for k in ("inflate", "rotation", "pivot"):
                    if k in c:
                        gc[k] = c[k]
                gb["cubes"].append(gc)
        geo_bones.append(gb)
    geo = {
        "format_version": "1.12.0",
        "minecraft:geometry": [{
            "description": {
                "identifier": f"geometry.{name}",
                "texture_width": tex_w,
                "texture_height": tex_h,
                "visible_bounds_width": 3,
                "visible_bounds_height": 3.5,
                "visible_bounds_offset": [0, 1.25, 0],
            },
            "bones": geo_bones,
        }],
    }
    return geo, color, glow


def write(name, geo, color, glow, animations):
    models = os.path.join(ASSETS, "geckolib", "models", "entity")
    textures = os.path.join(ASSETS, "textures", "entity")
    os.makedirs(models, exist_ok=True)
    os.makedirs(textures, exist_ok=True)
    with open(os.path.join(models, f"{name}.geo.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(geo, f, indent="\t")
        f.write("\n")
    color.save(os.path.join(textures, f"{name}.png"))
    anim_dir = os.path.join(ASSETS, "geckolib", "animations", "entity")
    os.makedirs(anim_dir, exist_ok=True)
    with open(os.path.join(anim_dir, f"{name}.animation.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(animation_file(animations), f, indent="\t")
        f.write("\n")
    glow.save(os.path.join(textures, f"{name}_glowmask.png"))
    print(f"{name}: {sum(len(b.get('cubes', [])) for b in geo['minecraft:geometry'][0]['bones'])} cubos")


if __name__ == "__main__":
    if len(sys.argv) > 2 and sys.argv[1] == "preview":
        print(json.dumps(blockbench_preview(sys.argv[2])))
    else:
        write(NAME, *build(BONES, NAME, TEX_W, TEX_H), ANIMATIONS)
