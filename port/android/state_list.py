"""bt3.mem for libgame.so: where the game's own variables lie, the list port/src/gs/state.c reads (what
port/tools/make_state.py makes next to the PC programs), with the places read from lld's map. Online rooms and
rollback need it."""
import bisect, itertools, pathlib, re

import make_state  # (port/tools is on the path: link_game.py)

# an output section, and an input section inside it (lld: "VMA LMA Size Align Out In Symbol")
OUTPUT = re.compile(r"^\s*[0-9a-f]+\s+[0-9a-f]+\s+[0-9a-f]+\s+\d+ (\.\S+)$")
INPUT = re.compile(r"^\s*([0-9a-f]+)\s+[0-9a-f]+\s+([0-9a-f]+)\s+\d+ {9}(\S.*):\(([^()]*)\)$")

def write(mapfile, out, objdir, datadir, image_base=0):
    text = pathlib.Path(mapfile).read_text(errors="replace")
    ranges, others, section = [], [], None
    for line in text.splitlines():
        m = OUTPUT.match(line)
        if m:
            section = m.group(1)
            continue
        m = INPUT.match(line)
        # only what stays writable: .data.rel.ro is read-only once the library is loaded, .tbss is no address
        if not m or section not in (".data", ".bss"):
            continue
        a, size = int(m.group(1), 16), int(m.group(2), 16)
        if not size:
            continue
        # the library starts 0x20000000 into the window: its addresses as game addresses
        a += 0x20000000 - image_base
        obj = pathlib.Path(m.group(3))
        game = (obj.parent == datadir and obj.name.endswith(".data.o")) or (obj.parent == objdir and make_state.is_game(str(obj)))
        (ranges if game else others).append((a, a + size))
    merged = make_state.merge(ranges, others)
    marks = []
    for k, name in enumerate(("gPortResim", "gPortVBlanks")):
        m = re.search(r"^\s*([0-9a-f]+)\s.*\s" + name + r"$", text, re.M)
        if m is None:
            raise SystemExit(f"state list: {name} is not in the map")
        marks.append(f"{k:x} {int(m.group(1), 16) + 0x20000000 - image_base:x}\n")
    pathlib.Path(out).write_text("".join(marks) + "".join(f"{a:x} {b - a:x}\n" for a, b in merged))
    return f"{len(merged)} ranges of game variables, {sum(b - a for a, b in merged):,} bytes"
