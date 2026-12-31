#!/usr/bin/env python3
"""First stage of the Android port: compile every game source to an aarch64 object (window memory model), nothing
else. Usage: python3 port/tools/android_check.py   (BT3_SYSROOT=<NDK sysroot> to use Android's headers)"""
import concurrent.futures, os, pathlib, sys
os.environ["BT3_CC"] = "android"
import portsrc, undefined as u
import macwin

def main():
    u.OBJ.mkdir(parents=True, exist_ok=True)
    fs = portsrc.sources()
    macwin.plugin()
    with concurrent.futures.ProcessPoolExecutor() as ex:
        res = list(ex.map(u.cc, fs))
    bad = [(f.name, next((l for l in e.splitlines() if "rror" in l), e[:200])) for o, f, e, _ in res if o is None]
    pending = [p for _, _, _, p in res if p]
    macwin.sigs([ll for ll, _, _ in pending])
    with concurrent.futures.ProcessPoolExecutor() as ex:
        for o, rc, err in ex.map(u.mac_finish, pending):
            if rc:
                bad.append((pathlib.Path(o).name, next((l for l in err.splitlines() if "rror" in l or "macwin" in l), err[:200])))
    for n, e in bad:
        print("FAILED", n, e[-220:])
    print(f"{len(fs) - len(bad)} of {len(fs)} game sources compiled to aarch64 objects")
    sys.exit(1 if bad else 0)

if __name__ == "__main__":
    main()
