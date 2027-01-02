"""The game's data tables (port/data: GNU assembly) for the Android build. ELF has no relocation for "symbol - image
base", so a pointer in a table is left zero and listed in the section bt3_fixups as (slot, target); a constructor
(port/android/fixups.c) writes the game addresses when the library loads. Read-only sections become .data."""
import re
from macwin import ABS  # symbols at fixed game addresses

POINTER = re.compile(r"^(\s*)\.long\s+([A-Za-z_][\w.$]*)\s*(?:([+-])\s*(\w+))?\s*$")
SECTION = re.compile(r"^\s*\.section\s+\.(rodata|lit4|sdata|data)\b.*$")
BSS = re.compile(r"^\s*\.section\s+\.(sbss|bss)\b.*$")

def asm(text):
    out, n = [], 0
    for line in text.split("\n"):
        m = POINTER.match(line)
        if SECTION.match(line):
            line = ".data"
        elif BSS.match(line):
            line = ".bss"
        elif m:
            ind, sym, sign, k = m.groups()
            add = f" {sign} {k}" if sign else ""
            if sym in ABS:
                line = f"{ind}.long {ABS[sym]:#x}{add}"
            else:
                label = f".Lfix{n}"
                n += 1
                line = (f'{label}:\n{ind}.long 0\n{ind}.pushsection bt3_fixups,"aw"\n'
                        f"{ind}.xword {label}, {sym}{add}\n{ind}.popsection")
        out.append(line)
    return "\n".join(out)
