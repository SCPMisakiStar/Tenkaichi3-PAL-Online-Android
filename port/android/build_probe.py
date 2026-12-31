#!/usr/bin/env python3
"""Builds the Android test app (stage 1 of the port): port/build/android/bt3-probe.apk.

    ANDROID_NDK_HOME=... ANDROID_HOME=... python3 port/android/build_probe.py
    python3 port/android/build_probe.py --host-test      # no SDK: aarch64 Linux + qemu-user

Needs LLVM 20 (clang-20 llvm-20-dev), pip libclang 18.1.1 (ptr32.py), and for the APK a JDK, the NDK and the SDK."""
import os, pathlib, shutil, subprocess, sys, zipfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
HOST = "--host-test" in sys.argv
NDK = None if HOST else pathlib.Path(os.environ["ANDROID_NDK_HOME"]) / "toolchains/llvm/prebuilt/linux-x86_64"
os.environ["BT3_CC"] = "android"
if NDK:
    os.environ["BT3_SYSROOT"] = str(NDK / "sysroot")
sys.path.insert(0, str(ROOT / "port/tools"))
import macwin, undefined as u

SRC, OUT = ROOT / "port/android", ROOT / "port/build/android"

def sh(*cmd, **kw):
    subprocess.run([str(c) for c in cmd], check=True, **kw)

def game_object():
    """probe_game.c through the same steps as a game source."""
    o = OUT / "probe_game.o"
    # ptr32.py rewrites only the game's own files: compile a copy from where the game's prepared sources are
    src = ROOT / "port/build/gen/src/android/probe_game.c"
    src.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy(SRC / "probe_game.c", src)
    r = u.compile_ee(u.CC, src, o)
    if r.returncode:
        sys.exit(r.stderr)
    ll, obj, port = r.pending
    macwin.sigs([ll])
    _, rc, err = u.mac_finish(r.pending)
    if rc:
        sys.exit(err)
    return o

def main():
    shutil.rmtree(OUT, ignore_errors=True)
    lib = OUT / "lib/arm64-v8a"
    lib.mkdir(parents=True)
    game = game_object()
    base = "-Wl,--defsym=_mh_execute_header=__ehdr_start"
    if HOST:
        cc = ["aarch64-linux-gnu-gcc", "-O2", "-Wall", "-fPIC"]
        sh(u.llvm("clang"), "--target=aarch64-linux-gnu", "-fuse-ld=lld", "-shared", game, SRC / "window_var.c", "-fPIC", base, "-o", OUT / "libgame.so")
        sh(*cc, "-DHOST_TEST", SRC / "probe.c", "-o", OUT / "probe", "-ldl")
        sh("qemu-aarch64", "-L", "/usr/aarch64-linux-gnu", "./probe", cwd=OUT)
        return
    cc = NDK / "bin/aarch64-linux-android29-clang"
    sh(cc, "-shared", "-fPIC", game, SRC / "window_var.c", base, "-o", lib / "libgame.so")
    sh(cc, "-shared", "-fPIC", "-O2", "-Wall", SRC / "probe.c", "-o", lib / "libprobe.so", "-ldl", "-lvulkan")

    sdk = pathlib.Path(os.environ["ANDROID_HOME"])
    newest = lambda d: sorted(d.iterdir(), key=lambda p: [int(x) if x.isdigit() else 0 for x in p.name.replace("-", ".").split(".")])[-1]
    tools, jar = newest(sdk / "build-tools"), newest(sdk / "platforms") / "android.jar"
    (OUT / "classes").mkdir()
    (OUT / "dex").mkdir()
    sh("javac", "--release", "8", "-cp", jar, "-d", OUT / "classes", *SRC.glob("java/**/*.java"))
    sh(tools / "d8", "--min-api", "29", "--lib", jar, "--output", OUT / "dex", *(OUT / "classes").rglob("*.class"))
    sh(tools / "aapt2", "link", "-o", OUT / "unaligned.apk", "--manifest", SRC / "AndroidManifest.xml", "-I", jar)
    with zipfile.ZipFile(OUT / "unaligned.apk", "a", zipfile.ZIP_DEFLATED) as z:
        z.write(OUT / "dex/classes.dex", "classes.dex")
        for so in lib.glob("*.so"):
            z.write(so, f"lib/arm64-v8a/{so.name}")
    sh(tools / "zipalign", "-f", "-p", "4", OUT / "unaligned.apk", OUT / "aligned.apk")
    key = OUT / "debug.keystore"  # a throwaway key: uninstall the previous test app before installing a new build
    sh("keytool", "-genkeypair", "-keystore", key, "-storepass", "android", "-keypass", "android", "-alias", "debug",
       "-keyalg", "RSA", "-validity", "10000", "-dname", "CN=Android Debug")
    sh(tools / "apksigner", "sign", "--ks", key, "--ks-pass", "pass:android", "--out", OUT / "bt3-probe.apk", OUT / "aligned.apk")
    print("built", OUT / "bt3-probe.apk")

if __name__ == "__main__":
    main()
