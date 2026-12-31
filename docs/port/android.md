# Android (arm64): estado

No hay juego jugable todavía. Etapa 1: el modelo de memoria.

Hecho (comprobado en Linux, sin móvil):
- Variante `BT3_CC=android` (LLVM 20): los 277 archivos del juego compilan a objetos aarch64
  (`python3 port/tools/android_check.py`, con las cabeceras de aarch64-linux-gnu; no enlazados).
- `macwin.cpp` en ELF: los punteros de las variables inicializadas se escriben al cargar la biblioteca.
- `port/android/build_probe.py --host-test` (qemu): ventana de 4 GB, memoria PS2 y punteros de 4 bytes.

Sin comprobar: la compilación con el NDK, el APK y la carga con `android_dlopen_ext` en un teléfono.

App de prueba: en GitHub, Actions > Android probe > Run workflow; descarga `bt3-probe`, instala el APK
y envía una captura. Desinstala la anterior antes de instalar una nueva (la clave de firma cambia).

Falta: tablas de datos de `port/data` en ELF, enlace del juego, plat_mem para Android, SDL3 y Vulkan,
sonido, extracción de la ISO en el móvil, controles táctiles, red y rendimiento.
