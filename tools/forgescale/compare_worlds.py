"""Compare generated chunks between two copies of the same seed.

Usage: python3 tools/forgescale/compare_worlds.py <regionA> <regionB> [--block-tolerance FRACTION]
       [--ignore-late-bound]

Only chunks saved at minecraft:full in both folders are compared. Structure starts, structure
references and biomes must match exactly. Block states are decoded and reported as a fraction of
differing blocks; FEATURES can vary at chunk borders even in serial vanilla generation, so compare
against a serial-vs-serial baseline before setting a tolerance.

Each structure mismatch is listed as structure/piece.field. Some mod pieces only choose part of their
saved data while a chunk is being decorated, so it depends on decoration order even in serial
generation. --ignore-late-bound skips exactly the fields listed in LATE_BOUND; anything else still fails.
"""
import argparse
from collections import Counter
from pathlib import Path
import struct
import sys
import zlib
import gzip

END, BYTE, SHORT, INT, LONG, FLOAT, DOUBLE, BYTES, STRING, LIST, COMPOUND, INTS, LONGS = range(13)


class Reader:
    def __init__(self, data):
        self.data, self.pos = data, 0

    def take(self, size):
        value = self.data[self.pos:self.pos + size]
        self.pos += size
        return value

    def unpack(self, fmt):
        size = struct.calcsize(fmt)
        value = struct.unpack_from(fmt, self.data, self.pos)
        self.pos += size
        return value[0] if len(value) == 1 else value

    def string(self):
        return self.take(self.unpack(">H")).decode("utf-8", "surrogatepass")

    def payload(self, tag):
        if tag == BYTE: return self.unpack(">b")
        if tag == SHORT: return self.unpack(">h")
        if tag == INT: return self.unpack(">i")
        if tag == LONG: return self.unpack(">q")
        if tag == FLOAT: return self.unpack(">f")
        if tag == DOUBLE: return self.unpack(">d")
        if tag == BYTES: return bytes(self.take(self.unpack(">i")))
        if tag == STRING: return self.string()
        if tag == LIST:
            item, count = self.unpack(">b"), self.unpack(">i")
            return [self.payload(item) for _ in range(count)]
        if tag == COMPOUND:
            result = {}
            while (child := self.unpack(">b")) != END:
                name = self.string()
                result[name] = self.payload(child)
            return result
        if tag == INTS: return ("ints", bytes(self.take(4 * self.unpack(">i"))))
        if tag == LONGS: return ("longs", bytes(self.take(8 * self.unpack(">i"))))
        raise ValueError(f"Unknown NBT tag {tag}")


def read_nbt(data):
    reader = Reader(data)
    tag = reader.unpack(">b")
    reader.string()
    return reader.payload(tag)


def chunks(region):
    """Yield ((chunkX, chunkZ), nbt) for every chunk stored in a region file."""
    data = region.read_bytes()
    if len(data) < 8192:
        return
    for index in range(1024):
        offset = int.from_bytes(data[index * 4:index * 4 + 3], "big") * 4096
        if not offset:
            continue
        length, compression = struct.unpack_from(">ib", data, offset)
        body = data[offset + 5:offset + 4 + length]
        if compression == 2: body = zlib.decompress(body)
        elif compression == 1: body = gzip.decompress(body)
        elif compression != 3: raise ValueError(f"{region}: unsupported compression {compression}")
        nbt = read_nbt(body)
        yield (nbt["xPos"], nbt["zPos"]), nbt


def load(folder):
    result = {}
    for region in sorted(Path(folder).glob("r.*.*.mca")):
        for pos, nbt in chunks(region):
            if nbt.get("Status") in ("minecraft:full", "full"):
                result[pos] = nbt
    return result


def unpack(container, size):
    palette = container.get("palette", [])
    if len(palette) <= 1:
        return [0] * size, palette
    raw = container["data"][1]
    longs = struct.unpack(f">{len(raw) // 8}q", raw)
    bits = max(4 if size == 4096 else 1, (len(palette) - 1).bit_length())
    per_long, mask = 64 // bits, (1 << bits) - 1
    values = []
    for value in longs:
        value &= 0xFFFFFFFFFFFFFFFF
        for slot in range(per_long):
            values.append((value >> (slot * bits)) & mask)
            if len(values) == size:
                return values, palette
    return values, palette


def state(entry):
    if isinstance(entry, str):
        return entry
    properties = entry.get("Properties", {})
    return entry["Name"] + "".join(f"[{key}={properties[key]}]" for key in sorted(properties))


def differences(a, b, size):
    if a == b:
        return 0
    first, palette_a = unpack(a, size)
    second, palette_b = unpack(b, size)
    names_a = [state(entry) for entry in palette_a] or ["?"]
    names_b = [state(entry) for entry in palette_b] or ["?"]
    return sum(names_a[x] != names_b[y] for x, y in zip(first, second))


def structures(nbt):
    # References are saved from a hash set, so the same positions can be written in any order.
    value = nbt.get("structures", {})
    references = {}
    for name, packed in value.get("References", {}).items():
        raw = packed[1] if isinstance(packed, tuple) else b""
        references[name] = sorted(struct.unpack(f">{len(raw) // 8}q", raw))
    return value.get("starts", {}), references


# piece id -> fields written during decoration (postProcess), read from the mod bytecode.
# BB is handled separately: only its Y bounds are skipped, and only where listed.
LATE_BOUND = {
    # Alex's Caves 2.0.2: picks its cave height when the first overlapping chunk is decorated.
    "alexscaves:underground_cabin": {"TPY", "PlacedInCave", "BB.y"},
    # YUNG's Better Mineshafts 4.0.4: aims the surface tunnel from the terrain present at decoration.
    "bettermineshafts:bmsverticalentrance": {"yAxisLen", "tunnelLen", "floorAltitude", "tunnelDir", "hasTunnel"},
}


def without_late_bound(piece):
    skip = LATE_BOUND.get(piece.get("id"), ())
    result = {key: value for key, value in piece.items() if key not in skip}
    box = result.get("BB")
    if "BB.y" in skip and isinstance(box, tuple):
        values = struct.unpack(">6i", box[1])
        result["BB"] = tuple(values[i] for i in (0, 2, 3, 5))
    return result


def structure_differences(a, b, ignore_late_bound=False):
    """Describe how two chunks' structure data differ; an empty list means they match."""
    starts_a, references_a = structures(a)
    starts_b, references_b = structures(b)
    found = [f"{name} references" for name in sorted(references_a.keys() | references_b.keys())
             if references_a.get(name) != references_b.get(name)]
    for name in sorted(starts_a.keys() | starts_b.keys()):
        left, right = starts_a.get(name), starts_b.get(name)
        if left is None or right is None:
            found.append(f"{name} start only in {'B' if left is None else 'A'}")
            continue
        found += [f"{name}.{key}" for key in sorted(left.keys() | right.keys())
                  if key != "Children" and left.get(key) != right.get(key)]
        pieces_a, pieces_b = left.get("Children", []), right.get("Children", [])
        if len(pieces_a) != len(pieces_b):
            found.append(f"{name} piece count {len(pieces_a)} != {len(pieces_b)}")
            continue
        for one, two in zip(pieces_a, pieces_b):
            if ignore_late_bound:
                one, two = without_late_bound(one), without_late_bound(two)
            found += [f"{name}/{one.get('id', '?')}.{key}" for key in sorted(one.keys() | two.keys())
                      if one.get(key) != two.get(key)]
    return found


def sections(nbt):
    return {section["Y"]: section for section in nbt.get("sections", [])}


def compare(first, second, ignore_late_bound=False):
    shared = sorted(first.keys() & second.keys())
    report = {"chunks": len(shared), "only_a": len(first.keys() - second.keys()),
              "only_b": len(second.keys() - first.keys()), "structure_chunks": [], "biome_chunks": [],
              "block_chunks": 0, "blocks": 0, "different_blocks": 0, "structure_diffs": Counter()}
    for pos in shared:
        a, b = first[pos], second[pos]
        changed = structure_differences(a, b, ignore_late_bound)
        if changed:
            report["structure_chunks"].append(pos)
            report["structure_diffs"].update(changed)
        biomes = blocks = 0
        sa, sb = sections(a), sections(b)
        for y in sorted(sa.keys() | sb.keys()):
            left, right = sa.get(y, {}), sb.get(y, {})
            biomes += differences(left.get("biomes", {}), right.get("biomes", {}), 64)
            blocks += differences(left.get("block_states", {}), right.get("block_states", {}), 4096)
            report["blocks"] += 4096
        if biomes:
            report["biome_chunks"].append(pos)
        if blocks:
            report["block_chunks"] += 1
            report["different_blocks"] += blocks
    return report


def main(argv=None):
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("first")
    parser.add_argument("second")
    parser.add_argument("--block-tolerance", type=float, default=0.0,
                        help="maximum fraction of differing blocks among shared chunks")
    parser.add_argument("--ignore-late-bound", action="store_true",
                        help="skip piece fields that depend on decoration order (see LATE_BOUND)")
    args = parser.parse_args(argv)
    report = compare(load(args.first), load(args.second), args.ignore_late_bound)
    fraction = report["different_blocks"] / report["blocks"] if report["blocks"] else 0.0
    print(f"shared full chunks={report['chunks']} onlyA={report['only_a']} onlyB={report['only_b']}")
    print(f"structure mismatches={len(report['structure_chunks'])} {report['structure_chunks'][:10]}")
    for difference, count in report["structure_diffs"].most_common(20):
        print(f"  {count}x {difference}")
    print(f"biome mismatches={len(report['biome_chunks'])} {report['biome_chunks'][:10]}")
    print(f"block chunks differing={report['block_chunks']} blocks differing={report['different_blocks']} "
          f"fraction={fraction:.8f}")
    failed = not report["chunks"] or report["structure_chunks"] or report["biome_chunks"] \
        or fraction > args.block_tolerance
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
