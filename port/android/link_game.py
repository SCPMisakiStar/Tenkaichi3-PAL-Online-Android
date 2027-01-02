#!/usr/bin/env python3
"""Stage 2: compiles the game, its (blank) data tables and the port's portable C for Android and links them into
libgame.so, with a stub for everything nobody provides yet (port/build/android-game/stubs.txt). The library is not
runnable: the stubs are what is left to port.

    ANDROID_NDK_HOME=... python3 port/android/link_game.py        # NDK
    python3 port/android/link_game.py --host                      # no NDK: aarch64-linux-gnu"""
import concurrent.futures, os, pathlib, re, shutil, subprocess, sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
HOST = "--host" in sys.argv
NDK = None if HOST else pathlib.Path(os.environ["ANDROID_NDK_HOME"]) / "toolchains/llvm/prebuilt/linux-x86_64"
os.environ["BT3_CC"] = "android"
if NDK:
    os.environ["BT3_SYSROOT"] = str(NDK / "sysroot")
sys.path.insert(0, str(ROOT / "port/tools"))
sys.path.insert(0, str(ROOT / "port/android"))
import dat
import state_list
import buildkey, elfdata, macwin, portsrc, undefined as u

SRC, OUT = ROOT / "port/android", ROOT / "port/build/android-game"
# SDL3: its source tree (headers) and the folder with libSDL3.so built for this target
SDL_SRC = pathlib.Path(os.environ["BT3_SDL3"]).resolve()
SDL_LIB = pathlib.Path(os.environ["BT3_SDL3_LIB"]).resolve()
IMGUI = ROOT / "port/third_party/imgui"
HOST_BASE = 0x7020000000

def port_file(f):
    """A port C file, with undefined.py's flags."""
    o = u.OBJ / ("pc_" + f.stem + ".o")
    vu0 = f.parent == ROOT / "src/port"
    names = ["-include", "vu0_names.h", "-DREF_VU0_EXTERN_ARITH"] if vu0 else []
    soft = [] if f.name in ("plat_libm.c", "plat_fastvec.c") else ["-msoft-float", "-DSF_FAST_CALLS", "-include", "math.h",
                                                                  "-include", "stdlib.h", "-include", "port_libm.h"]
    cmd = ["gcc", "-std=gnu99", "-c", "-O2", "-g", "-fno-strict-aliasing", "-ffp-contract=off", "-fno-builtin", "-w",
           "-Iinclude", "-Iport/include", "-Iport/src", "-DBT3_WINDOW"] + soft + names
    if f.name == "plat_crash.c":  # dladdr (before the forced includes, which fix the C library's features)
        cmd.append("-D_GNU_SOURCE")
    if soft and not names:
        r = u.compile_ee(cmd, f, o)
    else:
        r = u.run(cmd + [str(f), "-o", str(o)], cwd=ROOT, capture_output=True, text=True)
    return f, o, r.returncode, r.stderr, getattr(r, "pending", None)

def host_file(job):
    """The renderer (C) and the windows (C++): ordinary arm64 code, hardware float, 64-bit pointers."""
    f, gen, key = job
    cpp = f.suffix == ".cpp"
    o = u.OBJ / (("cxx_" if cpp else "gs_") + f.stem + ".o")
    cmd = [u.llvm("clang++" if cpp else "clang")] + u.CLANG_TARGET + ["-c", "-O2", "-g", "-fno-strict-aliasing", "-w",
           "-DBT3_WINDOW", f"-I{SDL_SRC / 'include'}", f"-I{gen}", f"-I{ROOT / 'port/src/gs'}", f"-I{IMGUI}"]
    cmd += ["-std=c++17", "-fno-exceptions", "-fno-rtti", "-DIMGUI_ENABLE_TEST_ENGINE"] if cpp else ["-std=gnu99"]
    r = subprocess.run(cmd + (key if f.name == "net_sign.c" else []) + [str(f), "-o", str(o)], cwd=ROOT, capture_output=True, text=True)
    return f, o, r.returncode, r.stderr, None

def libm_file(f):
    o = u.OBJ / ("nl_" + f.stem + ".o")
    r = u.compile_ee(["gcc", "-std=gnu89", "-c", "-O2", "-g", "-msoft-float", "-fno-strict-aliasing", "-ffp-contract=off",
                      "-fno-builtin", "-w", "-Iport/include", f"-I{f.parent}", "-include", "newlib_shim.h"], f, o)
    return f, o, r.returncode, r.stderr, getattr(r, "pending", None)

def main():
    shutil.rmtree(u.OBJ, ignore_errors=True)
    shutil.rmtree(OUT, ignore_errors=True)
    u.OBJ.mkdir(parents=True)
    OUT.mkdir(parents=True)
    macwin.plugin()
    objs, pending, skipped = [], [], []
    port = [ROOT / "src/port/vu0_a.c", ROOT / "src/port/vu0_b.c"] + sorted((ROOT / "port/src").glob("*.c"))
    with concurrent.futures.ProcessPoolExecutor() as ex:
        for o, f, err, p in ex.map(u.cc, portsrc.sources()):
            if o is None:
                sys.exit(f"FAILED {f.name}\n{err[:600]}")
            objs.append(o)
            pending.append(p)
        libm = sorted((ROOT / "port/third_party/newlib_libm").glob("*.c"))
        gen, key = u.gen_headers(), buildkey.flags()
        host = [(f, gen, key) for f in sorted(IMGUI.glob("*.cpp")) + sorted((ROOT / "port/src/gs").glob("*.c*"))]
        for job, files in ((libm_file, libm), (port_file, port), (host_file, host)):
            for f, o, rc, err, p in ex.map(job, files):
                if rc:
                    skipped.append((f.name, next((l for l in err.splitlines() if "rror" in l), err[:200])))
                    continue
                objs.append(o)
                if p:
                    pending.append(p)
    macwin.sigs([ll for ll, _, _ in pending])
    with concurrent.futures.ProcessPoolExecutor() as ex:
        for o, rc, err in ex.map(u.mac_finish, pending):
            if rc:
                skipped.append((pathlib.Path(o).name, next((l for l in err.splitlines() if "rror" in l), err[:200])))
                objs.remove(pathlib.Path(o))
    for f in sorted((ROOT / "port/data").glob("*.s")):
        s, o = OUT / f.name, OUT / (f.name[:-2] + ".data.o")
        s.write_text(elfdata.asm(f.read_text()))
        subprocess.run([u.llvm("clang")] + u.CLANG_TARGET + ["-c", str(s), "-o", str(o)], check=True)
        objs.append(o)
    for n, e in skipped:
        print("FAILED", n, "--", e[-200:])
    if skipped:  # (a file left out would be silently replaced by stubs)
        sys.exit(1)

    if HOST:
        cc = [u.llvm("clang++"), "--target=aarch64-linux-gnu", "-fuse-ld=lld"]
    else:
        # (-lGLESv3: Dear ImGui's OpenGL back end calls GLES directly on Android)
        cc = [str(NDK / "bin/aarch64-linux-android29-clang++"), "-static-libstdc++", "-lGLESv3"]
    args = OUT / "objects.rsp"
    args.write_text("\n".join(str(o) for o in objs))
    link = cc + ["-shared", "-fPIC", f"@{args}", "-x", "c", str(SRC / "fixups.c"), "-x", "none", "-lm", f"-L{SDL_LIB}", "-lSDL3",
                 "-Wl,--defsym=_mh_execute_header=__ehdr_start", "-Wl,--defsym=D_3BE71C=0x3BE71C", "-Wl,-z,defs",
                 "-Wl,--error-limit=0",
                 # -Bsymbolic: the game's own names (main among them) stay its own inside the app's process
                 "-Wl,-Bsymbolic", "-Wl,--strip-debug", f"-Wl,-Map={OUT / 'libgame.map'}",
                 # host test only: a place on a 4 GB boundary + 0x20000000 (Android: the loader chooses)
                 *([f"-Wl,--image-base={HOST_BASE:#x}"] if HOST else []), "-o", str(OUT / "libgame.so")]
    r = subprocess.run(link, capture_output=True, text=True)
    need = sorted(set(re.findall(r"undefined symbol: (\S+)", r.stderr)))
    (OUT / "stubs.txt").write_text("\n".join(need) + "\n")
    if need:
        stubs = OUT / "stubs.c"
        stubs.write_text("#include <stdio.h>\n#include <stdlib.h>\n"
                         'static void missing(const char *n) { fprintf(stderr, "bt3: not ported yet: %s\\n", n); abort(); }\n'
                         + "".join(f'void stub_{i}(void) __asm__("{s}"); void stub_{i}(void) {{ missing("{s}"); }}\n'
                                   for i, s in enumerate(need)))
        r = subprocess.run(link + ["-x", "c", str(stubs)], capture_output=True, text=True)
    if r.returncode:
        sys.exit("LINK FAILED\n" + "\n".join(r.stderr.splitlines()[:30]))
    print("bt3.dat:", dat.write(OUT / "libgame.map", OUT / "bt3.dat", HOST_BASE if HOST else 0))
    print("bt3.mem:", state_list.write(OUT / "libgame.map", OUT / "bt3.mem", u.OBJ, OUT, HOST_BASE if HOST else 0))
    print(f"libgame.so linked: {len(objs)} objects, {len(need)} symbols still stubs, "
          f"{(OUT / 'libgame.so').stat().st_size >> 20} MB")
    print("stubs outside the PS2 libraries:", " ".join(n for n in need if not n.startswith("func_")) or "none")

if __name__ == "__main__":
    main()
