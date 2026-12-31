# Android (arm64): estado

No hay juego jugable todavía. Etapa 1: el modelo de memoria.

Hecho (comprobado en Linux, sin móvil):
- Variante `BT3_CC=android` (LLVM 20): los 277 archivos del juego compilan a objetos aarch64
  (`python3 port/tools/android_check.py`, con las cabeceras de aarch64-linux-gnu; no enlazados).
- `macwin.cpp` en ELF: los punteros de las variables inicializadas se escriben al cargar la biblioteca.
- `port/android/build_probe.py --host-test` (qemu): ventana de 4 GB, memoria PS2 y punteros de 4 bytes.

Comprobado en un Infinix X692 (Helio G80, Android 10, páginas de 4 KB): la app de prueba carga el módulo con
`android_dlopen_ext` en la ventana, mapea la memoria de PS2 y pasa las comprobaciones. Vulkan 1.1.108, Mali-G52.

Etapa 2: `port/android/link_game.py` enlaza el juego, las tablas de `port/data` (`port/tools/elfdata.py`) y el C
portable del port en `libgame.so`. No se puede ejecutar: lo que falta son stubs (`stubs.txt`). `a11y_game.c` aún
no compila.

App de prueba: en GitHub, Actions > Android probe > Run workflow; descarga `bt3-probe`, instala el APK
y envía una captura. Desinstala la anterior antes de instalar una nueva (la clave de firma cambia).

Falta: plat_mem para Android, SDL3 y Vulkan (`port/src/gs`), rellenar las tablas desde el disco (`make_dat.py`),
sonido, extracción de la ISO en el móvil, controles táctiles, red y rendimiento.
