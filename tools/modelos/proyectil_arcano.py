"""
Genera el proyectil del mago invasor (`arcane_bolt`) para GeckoLib: un orbe que brilla con cuatro esquirlas que giran a
su alrededor. Mismos archivos y convenciones que mago.py.

Uso: python tools/modelos/proyectil_arcano.py
"""
import os
import sys

sys.path.insert(0, os.path.dirname(__file__))
from mago import build, crystal, cube, write  # noqa: E402

NAME = "arcane_bolt"

# El orbe, centrado a 4 unidades del suelo: la caja del proyectil mide 0,5 bloques y GeckoLib dibuja desde sus pies.
BONES = [
    {"name": "root", "pivot": [0, 0, 0]},
    {"name": "core", "parent": "root", "pivot": [0, 4, 0], "cubes": [
        cube("core", [-2, 2, -2], [4, 4, 4], crystal),
        cube("core_x", [-1.5, 2.5, -1.5], [3, 3, 3], crystal, rotation=[45, 45, 0], pivot=[0, 4, 0]),
    ]},
    {"name": "shards", "parent": "root", "pivot": [0, 4, 0], "cubes": [
        cube("shard_n", [-0.5, 3, -5.5], [1, 2, 1], crystal),
        cube("shard_s", [-0.5, 3, 4.5], [1, 2, 1], crystal),
        cube("shard_e", [4.5, 3, -0.5], [1, 2, 1], crystal),
        cube("shard_w", [-5.5, 3, -0.5], [1, 2, 1], crystal),
    ]},
]

ANIMATIONS = {
    "misc.idle": {"length": 1.0, "loop": True, "bones": {
        "core": {"rotation": {0.0: [0, 0, 0], 1.0: [360, 0, 360]}},
        "shards": {"rotation": {0.0: [0, 0, 0], 0.5: [0, 180, 0], 1.0: [0, 360, 0]}},
    }},
}

if __name__ == "__main__":
    write(NAME, *build(BONES, NAME, 32, 32), ANIMATIONS)
