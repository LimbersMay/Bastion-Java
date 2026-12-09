"""
Genera la textura de la puerta reforzada (`bastion:reinforced_gate`, docs/planes/puerta-reforzada.md): cuatro tablas
verticales de abeto, los tonos de la puerta del castillo de Stonehill, cruzadas por un fleje de hierro con un clavo en
cada tabla. Repetida bloque a bloque, se lee como un portón con flejes cada metro.

Uso: python tools/modelos/puerta_reforzada.py
"""
import os
import random
import sys

sys.path.insert(0, os.path.dirname(__file__))
from png import Image  # noqa: E402

OUT = os.path.join(os.path.dirname(__file__), "..", "..", "src", "main", "resources", "assets", "bastion", "textures", "block", "reinforced_gate.png")

# Madera de abeto: tonos de la tabla (de claro a oscuro), veta y junta entre tablas.
WOOD = [(0x86, 0x64, 0x3A), (0x7C, 0x5B, 0x35), (0x72, 0x53, 0x2F), (0x69, 0x4D, 0x2B)]
GRAIN = (0x5E, 0x45, 0x27)
SEAM = (0x45, 0x30, 0x19)

# El fleje de hierro, oscuro y algo gastado: brillo arriba, sombra abajo.
IRON_LIGHT = (0x8A, 0x8A, 0x90)
IRON = (0x5C, 0x5C, 0x63)
IRON_DARK = (0x3E, 0x3E, 0x44)
IRON_SHADOW = (0x2B, 0x21, 0x16)  # la sombra del fleje sobre la madera
RIVET = (0xB4, 0xB4, 0xBA)
RIVET_DARK = (0x33, 0x33, 0x38)

BOARD = 4  # ancho de cada tabla
BAND_TOP = 6  # primera fila del fleje (3 filas: 6, 7 y 8)


def build() -> Image:
    rnd = random.Random(7)
    img = Image(16, 16)
    for board in range(16 // BOARD):
        tone = WOOD[rnd.randrange(len(WOOD))]
        x0 = board * BOARD
        for y in range(16):
            for dx in range(BOARD):
                x = x0 + dx
                if dx == BOARD - 1:
                    img.set(x, y, SEAM)  # la junta, a la derecha de cada tabla
                    continue
                # La veta: hilos verticales que se cortan a trozos, y algo de ruido en el tono.
                color = tone
                if rnd.random() < 0.16:
                    color = GRAIN
                elif rnd.random() < 0.25:
                    color = WOOD[min(len(WOOD) - 1, WOOD.index(tone) + 1)]
                img.set(x, y, color)

    for x in range(16):
        img.set(x, BAND_TOP, IRON_LIGHT)
        img.set(x, BAND_TOP + 1, IRON)
        img.set(x, BAND_TOP + 2, IRON_DARK)
        img.set(x, BAND_TOP + 3, IRON_SHADOW)
    # Un clavo por tabla, en medio del fleje, con su sombra.
    for board in range(16 // BOARD):
        cx = board * BOARD + 1
        img.set(cx, BAND_TOP + 1, RIVET)
        img.set(cx + 1, BAND_TOP + 1, RIVET_DARK)
        img.set(cx, BAND_TOP + 2, RIVET_DARK)
    return img


if __name__ == "__main__":
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    build().save(OUT)
    print("Escrito", os.path.normpath(OUT))
