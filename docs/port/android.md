# Android (arm64): estado

No hay juego jugable todavía. Etapa 1: el modelo de memoria.

Hecho (comprobado en Linux, sin móvil):
- Variante `BT3_CC=android` (LLVM 20): los 277 archivos del juego compilan a objetos aarch64
  (`python3 port/tools/android_check.py`, con las cabeceras de aarch64-linux-gnu; no enlazados).
- `macwin.cpp` en ELF: los punteros de las variables inicializadas se escriben al cargar la biblioteca.
- `port/android/build_probe.py --host-test` (qemu): ventana de 4 GB, memoria PS2 y punteros de 4 bytes.

Comprobado en un Infinix X692 (Helio G80, Android 10, páginas de 4 KB): la app de prueba carga el módulo con
`android_dlopen_ext` en la ventana, mapea la memoria de PS2 y pasa las comprobaciones. Vulkan 1.1.108, Mali-G52.

Etapas 2 y 3: `port/android/link_game.py` enlaza en `libgame.so` el juego, las tablas de `port/data`
(`port/tools/elfdata.py`), el C del port, el renderizador y las ventanas (`port/src/gs`, ImGui) con SDL3 3.4.12
(`BT3_SDL3` = fuentes, `BT3_SDL3_LIB` = carpeta con `libSDL3.so` compilada para el destino). `plat_mem.c` tiene la
rama Android de la ventana y `Port_AndroidRun`. Lo que queda como stubs (`stubs.txt`) son rutinas de las
bibliotecas de PS2. Enlaza, pero nunca se ha ejecutado.

App de prueba: en GitHub, Actions > Android probe > Run workflow; descarga `bt3-probe`, instala el APK
y envía una captura. Desinstala la anterior antes de instalar una nueva (la clave de firma cambia).

Etapa 4: app `BT3 Android` (`port/android/game`, `build_app.py`). Instala los datos desde la ISO del jugador con el
mismo `install_pal.py` (Chaquopy) y ejecuta la pelea de demostración sin imagen ni sonido (`loader.c`), con el
tiempo total. Comprobado en qemu con un disco de ceros: carga, lee los datos, mapea la memoria y ejecuta el juego.
La instalación con un disco real y la pelea no se han probado.

Falta: imagen y sonido (actividad de SDL), lista de variables del estado (`make_state.py`), reinicio de la app al
cambiar de idioma o entrar en línea (hoy usa `execv`), controles táctiles, red y rendimiento.

## Stage 5: picture and touch controls

The app's "Jugar" and "Pelea de demostracion" start `GameActivity` (SDL's activity, in the `:game` process), which
loads `libbt3loader.so` and calls its `SDL_main`. The game runs on its own thread whose stack is in the window
(`Port_AndroidRun`), drawn with SDL_GPU (Vulkan), without the render thread, sound or videos for now.
`TouchControls.java` draws a PS2 pad over the picture and gives it to SDL as one more controller. `game.log` has the
speed every 5 seconds.

## Stage 6: launcher, DragonLR's touch controls, sound

`LauncherActivity` (after DragonLR's launcher, with its artwork and font) replaces the test screen; the touch controls
are DragonLR's `TouchControls` and `TouchSkins`, fed to SDL through `PadBridge`. Every screen is landscape and
immersive. On Android miniaudio has no device of its own: its mix goes into the SDL device (`gs/snd_ma.c`).
Not brought over from DragonLR: the controls editor and hybrid style, ISO library with several games, mods, profiles.
