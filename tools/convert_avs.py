#!/usr/bin/env python3
"""Converte presets .avs do Winamp para o formato lido por assets/avs/avs.js.

Uso: convert_avs.py PASTA_COM_AVS > app/src/main/assets/avs/presets.js
Segue os load_config do código-fonte do AVS (Nullsoft, licença BSD).
"""
import glob
import json
import os
import re
import struct
import sys

HEADER = 25  # "Nullsoft AVS Preset 0.x\x1a" + modo da raiz
PLUGINS = {"Winamp Starfield v1": 27, "Winamp Mosaic v1": 30, "FunkyFX FyrewurX v1": "fyrewurx"}
COMMENT = 21


class Reader:
    def __init__(self, data):
        self.data, self.pos = data, 0

    def left(self):
        return len(self.data) - self.pos

    def int(self):
        value, = struct.unpack_from("<i", self.data, self.pos)
        self.pos += 4
        return value

    def ints(self, limit=99):
        out = []
        while self.left() >= 4 and len(out) < limit:
            out.append(self.int())
        return out

    def text(self, size):
        raw = self.data[self.pos:self.pos + size]
        self.pos += size
        return raw.split(b"\0")[0].decode("latin1")

    def strings(self, count, size=256):
        """Código em campos de tamanho fixo (versões antigas) ou com o tamanho à frente."""
        if self.data[self.pos] == 1:
            self.pos += 1
            return [self.text(self.int()) for _ in range(count)]
        return [self.text(size) for _ in range(count)]


def as_float(value):
    return round(struct.unpack("<f", struct.pack("<i", value))[0], 6)


def effect(index, data):
    r = Reader(data)
    if index == 15:  # Movement
        kind, code, rect = r.int(), None, 0
        if kind == 32767:
            size = 256
            if data[r.pos:r.pos + 6] == b"!rect ":
                r.pos += 6
                rect, size = 1, 250
            code = r.strings(1, size)[0]
        nums = r.ints(5)
        nums += [0] * (5 - len(nums))
        if not kind and r.left() >= 4:
            kind = r.int()
        nums[2] = nums[2] or rect
        return [index, [kind] + nums, [code] if code is not None else []]
    if index in (35, 36):  # Dynamic Distance Modifier, SuperScope
        code = r.strings(4)
        return [index, r.ints(), code]
    if index == 42:  # Dynamic Shift
        code = r.strings(3)
        return [index, r.ints(), code]
    if index == 29:  # Bump
        nums = r.ints(7)
        code = [r.text(r.int()) for _ in range(3)]
        return [index, nums + r.ints(), code]
    nums = r.ints()
    for position in {27: (4, 7), 41: (13,)}.get(index, ()):
        nums[position] = as_float(nums[position])
    return [index, nums, []]


def effects(r):
    out = []
    while r.left() >= 8:
        index = r.int()
        if index >= 16384:
            name = r.text(32)
            index = PLUGINS[name]
        size = r.int()
        body = r.data[r.pos:r.pos + size]
        r.pos += size
        if index == -2:
            out.append(["list", [], effect_list(body)])
        elif index != COMMENT:
            out.append(effect(index, body))
    return out


def effect_list(data):
    r = Reader(data)
    mode = data[0]
    r.pos = 1
    if mode & 0x80:
        mode = (mode & 0x7F) | r.int()
        # Tal como no original, só são lidos os campos que cabem no cabeçalho:
        # seis inteiros, mais dois se houver espaço.
        end = 5 + ((mode >> 24) & 255)
        for field in range(8):
            if r.pos < (end if field < 6 else end - 4):
                r.int()
    # O motor só implementa entrada "ignorar" e saída "substituir".
    if mode & 0x00FFFFFF:
        raise ValueError(f"modo de lista não suportado: {mode:#x}")
    return effects(r)


def main():
    files = sorted(glob.glob(os.path.join(sys.argv[1], "*.avs")), key=str.lower)
    presets = []
    for path in files:
        with open(path, "rb") as f:
            data = f.read()
        r = Reader(data)
        r.pos = HEADER
        name = re.sub(r"\s+", " ", os.path.basename(path)[:-4])
        presets.append({"name": name, "clear": data[HEADER - 1] & 1, "effects": effects(r)})
    print("// Gerado por tools/convert_avs.py a partir dos presets do AVS (ver LICENSE-avs.txt).")
    print("var AVS_PRESETS = [")
    for p in presets:
        print("  " + json.dumps(p, ensure_ascii=True) + ",")
    print("];")


if __name__ == "__main__":
    main()
