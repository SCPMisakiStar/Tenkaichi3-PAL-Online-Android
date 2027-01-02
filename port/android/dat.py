"""bt3.dat for libgame.so: where every value of the blank data tables comes from on the user's disc (the same list
as port/tools/make_dat.py makes for the PC programs), with the places read from lld's map."""
import pathlib, re, struct

ROOT = pathlib.Path(__file__).resolve().parents[2]
LINE = re.compile(r"^\s*([0-9a-f]+)\s+[0-9a-f]+\s+([0-9a-f]+)\s+\d+\s+\S*/(\S+)\.data\.o:\(\.data\)\s*$")

def write(mapfile, out, image_base=0):
    where, checksum = {}, None
    for l in (ROOT / "port/data/index.txt").read_text().splitlines():
        p = l.split()
        if len(p) == 3 and not l.startswith("#"):
            where[p[0]] = (int(p[1]), int(p[2], 16))
        elif len(p) == 2 and p[0] == "checksum":
            checksum = int(p[1], 16)
    placed = {}
    for l in pathlib.Path(mapfile).read_text().splitlines():
        m = LINE.match(l)
        if m and int(m.group(2), 16):
            # the library starts 0x20000000 into the window: its addresses as game addresses
            placed[m.group(3)] = (int(m.group(1), 16) - image_base + 0x20000000, int(m.group(2), 16))
    records = []
    for name in sorted(where):
        if name not in placed:
            raise SystemExit(f"{name}: not in {mapfile}")
        which, so = where[name]
        start, size = placed[name]
        off = 0
        for l in (ROOT / "port/data" / (name + ".s")).read_text().splitlines():
            p = l.split()
            if not p or p[0].startswith("#"):
                continue
            if p[0] == ".space":
                records.append((start + off, which, so + off, int(p[1])))
                off += int(p[1])
            elif p[0] == ".zero":
                off += int(p[1])
            elif p[0] == ".long":
                off += 4
        if not off <= size < off + 16:
            raise SystemExit(f"{name}: {off} bytes in port/data, {size} in the library")
    pathlib.Path(out).write_bytes(struct.pack("<4sIQ", b"BT3D", len(records), checksum) +
                                  b"".join(struct.pack("<IIII", *r) for r in records))
    return f"{len(placed)} tables, {len(records)} runs"
