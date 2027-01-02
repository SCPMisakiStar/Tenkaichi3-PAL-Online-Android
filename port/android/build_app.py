#!/usr/bin/env python3
"""Puts the test app together after link_game.py: port/build/android-app is a Gradle project ready to build.

    ANDROID_NDK_HOME=... BT3_SDL3=... BT3_SDL3_LIB=... python3 port/android/build_app.py
    gradle -p port/build/android-app assembleDebug"""
import os, pathlib, shutil, subprocess, zipfile

ROOT = pathlib.Path(__file__).resolve().parents[2]
GAME, OUT = ROOT / "port/build/android-game", ROOT / "port/build/android-app"
# what the installer reads of the repository (install_pal.py, map_exe.py, skeleton.py, extract_eu.py)
INSTALLER = ["port/tools/*.py", "port/tools/pal/*.py", "port/tools/pal/*.json", "port/data/*",
             "port/src/plat_verify_tab.h", "config/**/*.txt", "config/*.yaml", "src/**/*.c"]

def main():
    ndk = pathlib.Path(os.environ["ANDROID_NDK_HOME"]) / "toolchains/llvm/prebuilt/linux-x86_64"
    shutil.rmtree(OUT, ignore_errors=True)
    shutil.copytree(ROOT / "port/android/game", OUT)
    # SDL's Java side, from the same release as the library
    shutil.copytree(pathlib.Path(os.environ["BT3_SDL3"]) / "android-project/app/src/main/java/org/libsdl/app",
                    OUT / "app/src/main/java/org/libsdl/app", dirs_exist_ok=True)
    lib = OUT / "app/src/main/jniLibs/arm64-v8a"
    assets = OUT / "app/src/main/assets"
    lib.mkdir(parents=True)
    assets.mkdir(parents=True, exist_ok=True)
    shutil.copy(GAME / "libgame.so", lib)
    shutil.copy(pathlib.Path(os.environ["BT3_SDL3_LIB"]) / "libSDL3.so", lib)
    subprocess.run([str(ndk / "bin/aarch64-linux-android29-clang"), "-shared", "-fPIC", "-O2", "-Wall",
                    str(ROOT / "port/android/loader.c"), "-o", str(lib / "libbt3loader.so"), "-ldl"], check=True)
    shutil.copy(GAME / "bt3.dat", assets)
    shutil.copy(GAME / "bt3.mem", assets)
    # names for the offsets of a crash report: "address name" of every function, in order
    nm = subprocess.run([str(ndk / "bin/llvm-nm"), "-n", "--defined-only", str(GAME / "libgame.so")],
                        capture_output=True, text=True, check=True).stdout
    (assets / "libgame.sym").write_text("".join(f"{p[0]} {p[2]}\n" for p in (l.split() for l in nm.splitlines())
                                                if len(p) == 3 and p[1] in "tTwW" and not p[2].startswith("$")))
    with zipfile.ZipFile(assets / "repo.zip", "w", zipfile.ZIP_DEFLATED) as z:
        for pattern in INSTALLER:
            for f in sorted(ROOT.glob(pattern)):
                if f.is_file():
                    z.write(f, f.relative_to(ROOT))
    # what a PC release carries next to the program (port/tools/package.py): the fonts the port writes its text with,
    # the menu translations and the online screens' pictures and sounds. LauncherActivity unpacks it into the files folder.
    with zipfile.ZipFile(assets / "res.zip", "w", zipfile.ZIP_STORED) as z:
        for folder, pattern, to in (("port/third_party/fonts", "**/*", "fonts"), ("port/translations", "**/*", "translations"),
                                    ("port/tbo/ui", "*.png", "tbo/ui"), ("port/tbo/sfx", "*.wav", "tbo/sfx")):
            for f in sorted((ROOT / folder).glob(pattern)):
                if f.is_file():
                    z.write(f, f"{to}/{f.relative_to(ROOT / folder)}")
    print("app project in", OUT)

if __name__ == "__main__":
    main()
