/* Loads the game: reserves the 4 GB window, loads libgame.so 0x20000000 into it (probe.c showed both work on a
   phone), and runs the attract demo fight without picture or sound, to completion, timed. Everything the game
   prints goes to demo.log. The game ends the process itself (exit), so this runs in a process of its own.
   HOST_TEST: under Linux (the library is then linked at its place). */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <pthread.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/stat.h>
#include <time.h>
#include <unistd.h>
#ifdef __ANDROID__
#include <android/dlext.h>
#include <jni.h>
#endif

#define WINDOW_SIZE 0x100000000ull
#define PROGRAM_OFFSET 0x20000000u
#define PROGRAM_ROOM 0x10000000u

static struct timespec sStart;

static void report_time(void) {
    struct timespec now;
    clock_gettime(CLOCK_MONOTONIC, &now);
    printf("loader: tiempo total %.1f s\n", (now.tv_sec - sStart.tv_sec) + (now.tv_nsec - sStart.tv_nsec) / 1e9);
    fflush(stdout);
}

static int run_demo(const char *files, const char *library) {
    char path[1024];
    void *lib;
    int (*run)(int, char **);
    static char arg0[] = "bt3";
    static char *argv[] = { arg0, NULL };
    int log;

    if (chdir(files) != 0) {
        return 1;
    }
    log = open("demo.log", O_WRONLY | O_CREAT | O_TRUNC, 0644);
    dup2(log, 1);
    dup2(log, 2);
    setvbuf(stdout, NULL, _IOLBF, 0);
    setvbuf(stderr, NULL, _IONBF, 0);

    snprintf(path, sizeof(path), "%s/gamedata", files);
    setenv("BT3_DATA", path, 1);
    snprintf(path, sizeof(path), "%s/bt3.dat", files);
    setenv("BT3_DAT", path, 1);
    if (access(path, R_OK) != 0) {
        printf("loader: falta bt3.dat\n");
        return 1;
    }
    mkdir("saves", 0755);
    setenv("BT3_SAVES", "saves", 1);
    setenv("BT3_SETTINGS", "", 1);
    setenv("BT3_DEMO", "1", 1);
    setenv("BT3_GS", "none", 1);
    setenv("BT3_NOSOUND", "1", 1); /* this test has no picture and no sound */
    setenv("SDL_AUDIO_DRIVER", "dummy", 1); /* (no SDL Java classes in this test app) */

#ifdef __ANDROID__
    {
        android_dlextinfo info;
        uint8_t *raw, *w;
        raw = mmap(NULL, 2 * WINDOW_SIZE, PROT_NONE, MAP_PRIVATE | MAP_ANONYMOUS | MAP_NORESERVE, -1, 0);
        if (raw == MAP_FAILED) {
            printf("loader: no se pudo reservar la ventana: %s\n", strerror(errno));
            return 1;
        }
        w = (uint8_t *)(((uintptr_t)raw + WINDOW_SIZE - 1) & ~(uintptr_t)(WINDOW_SIZE - 1));
        if (w != raw) {
            munmap(raw, w - raw);
        }
        munmap(w + WINDOW_SIZE, raw + 2 * WINDOW_SIZE - (w + WINDOW_SIZE));
        memset(&info, 0, sizeof(info));
        info.flags = ANDROID_DLEXT_RESERVED_ADDRESS;
        info.reserved_addr = w + PROGRAM_OFFSET;
        info.reserved_size = PROGRAM_ROOM;
        printf("loader: cargando el juego en %p\n", (void *)w);
        lib = android_dlopen_ext(library, RTLD_NOW | RTLD_LOCAL, &info);
    }
#else
    lib = dlopen(library, RTLD_NOW | RTLD_LOCAL);
#endif
    if (lib == NULL) {
        printf("loader: no se pudo cargar: %s\n", dlerror());
        return 1;
    }
    run = (int (*)(int, char **))dlsym(lib, "Port_AndroidRun");
    if (run == NULL) {
        printf("loader: falta Port_AndroidRun\n");
        return 1;
    }
    printf("loader: datos cargados, empieza la pelea de demostracion\n");
    clock_gettime(CLOCK_MONOTONIC, &sStart);
    atexit(report_time);
    return run(1, argv);
}

#ifdef __ANDROID__
/* on a thread the Java machine does not know: the game moves its stack pointer */
static void *demo_thread(void *files) {
    exit(run_demo((const char *)files, "libgame.so"));
}

JNIEXPORT void JNICALL Java_org_bt3_android_GameService_runDemo(JNIEnv *env, jclass cls, jstring jfiles) {
    static char files[900];
    const char *s = (*env)->GetStringUTFChars(env, jfiles, NULL);
    pthread_t th;
    (void)cls;
    snprintf(files, sizeof(files), "%s", s);
    (*env)->ReleaseStringUTFChars(env, jfiles, s);
    pthread_create(&th, NULL, demo_thread, files);
}
#else
int main(int argc, char **argv) {
    (void)argc;
    return run_demo(argv[1], argv[2]);
}
#endif
