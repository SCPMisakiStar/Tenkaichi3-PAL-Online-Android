"""Runs port/tools/pal/install_pal.py on the phone, unchanged, reading the disc image through the file descriptor
Android's file picker gives (the image is not copied). Same steps as install_pal.main()."""
import builtins, os, pathlib, sys, time

ISO = "fd:iso"


def run(fd, repo, files, app):
    repo = pathlib.Path(repo)
    sys.path[:0] = [str(repo / "port/tools/pal"), str(repo / "port/tools")]
    import extract_eu, install_pal, iso9660

    def opener(path, mode="r", *args, **kw):
        if str(path) != ISO:
            return builtins.open(path, mode, *args, **kw)
        f = builtins.open(os.dup(fd), mode)
        f.seek(0)
        return f

    # the two modules that open the image get an open() of their own that knows the descriptor
    iso9660.open = extract_eu.open = opener
    say = lambda text: app.line(str(text))
    install_pal.say = say

    data = pathlib.Path(files) / "gamedata"
    (data / ".installed").unlink(missing_ok=True)
    report = [f"install_pal.py (Android), {time.strftime('%Y-%m-%d %H:%M:%S')}"]
    try:
        with iso9660.Iso(ISO) as iso:
            if iso.find("SLES_549.45") is None:
                raise ValueError("esta ISO no es la europea (no tiene SLES_549.45)")
            say("Leyendo el programa del juego...")
            install_pal.step_program(iso, data, pathlib.Path(files) / "work", report)
            say("Copiando los archivos del juego...")
            install_pal.step_archives(iso, data, report)
            install_pal.step_loose(iso, data, report)
        say("Copiando los idiomas...")
        n = extract_eu.extract(ISO, data, say=lambda s: None)
    except SystemExit as e:  # (the installer ends with a message; here it must not end the app)
        raise RuntimeError(str(e))
    report.append(f"European language entries (extract_eu.py): {n}")
    (data / "disc" / "PAL.txt").write_text("region PAL SLES-54945\n" + "\n".join(report) + "\n")
    (data / ".installed").write_text("PAL\n")
