"""PNG RGBA mínimo en Python puro (sin Pillow), para los generadores de modelos de tools/modelos."""
import struct
import zlib


class Image:
    """Lienzo RGBA. Los píxeles son tuplas (r, g, b, a); (0, 0, 0, 0) es transparente."""

    def __init__(self, width: int, height: int):
        self.width = width
        self.height = height
        self.px = [[(0, 0, 0, 0)] * width for _ in range(height)]

    def set(self, x: int, y: int, color):
        if 0 <= x < self.width and 0 <= y < self.height:
            self.px[y][x] = color if len(color) == 4 else (*color, 255)

    def get(self, x: int, y: int):
        return self.px[y][x]

    def save(self, path: str):
        raw = b"".join(b"\x00" + bytes(c for p in row for c in p) for row in self.px)

        def chunk(kind: bytes, data: bytes) -> bytes:
            return struct.pack(">I", len(data)) + kind + data + struct.pack(">I", zlib.crc32(kind + data) & 0xFFFFFFFF)

        with open(path, "wb") as f:
            f.write(b"\x89PNG\r\n\x1a\n")
            f.write(chunk(b"IHDR", struct.pack(">IIBBBBB", self.width, self.height, 8, 6, 0, 0, 0)))
            f.write(chunk(b"IDAT", zlib.compress(raw, 9)))
            f.write(chunk(b"IEND", b""))
