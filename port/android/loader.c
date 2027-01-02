/* Loads the game: reserves the 4 GB window, loads libgame.so 0x20000000 into it (probe.c showed both work on a
   phone) and runs it. SDL's activity calls SDL_main here, on its own thread; everything the game prints goes to
   game.log. The game ends the process itself (exit), so the activity has a process of its own.
   HOST_TEST: under Linux (the library is then linked at its place). */
#define _GNU_SOURCE
#include <dirent.h>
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

/* ---- the processor, in game.log every 5 s -------------------------------------------------------------------- */

static int read_text(const char *path, char *out, int size) {
    int fd = open(path, O_RDONLY), n;
    if (fd < 0) {
        return 0;
    }
    n = (int)read(fd, out, size - 1);
    close(fd);
    out[n > 0 ? n : 0] = '\0';
    return n > 0;
}

static long file_number(const char *path) {
    char s[64];
    return read_text(path, s, sizeof(s)) ? atol(s) : -1;
}

/* the ticks a thread has run, its name and the core it was on last */
static int thread_stat(const char *tid, unsigned long long *ticks, char *name, int *core) {
    char path[64], s[512], *open_, *close_, *p, *save = NULL;
    unsigned long long u = 0, k = 0;
    int field = 3;
    snprintf(path, sizeof(path), "/proc/self/task/%s/stat", tid);
    if (!read_text(path, s, sizeof(s)) || (open_ = strchr(s, '(')) == NULL || (close_ = strrchr(s, ')')) == NULL) {
        return 0;
    }
    *close_ = '\0';
    snprintf(name, 20, "%s", open_ + 1);
    for (p = strtok_r(close_ + 2, " ", &save); p != NULL; p = strtok_r(NULL, " ", &save), field++) {
        if (field == 14) { u = strtoull(p, NULL, 10); }
        if (field == 15) { k = strtoull(p, NULL, 10); }
        if (field == 39) { *core = atoi(p); break; }
    }
    *ticks = u + k;
    return 1;
}

static void *cpu_monitor(void *unused) {
    struct { int tid; unsigned long long ticks; } old[256], cur[256];
    int nold = 0;
    double hz = (double)sysconf(_SC_CLK_TCK);
    (void)unused;
    for (;;) {
        DIR *dir;
        struct dirent *e;
        struct { char name[20]; int core; double pct; } top[5];
        int ncur = 0, ntop = 0, i, j;
        double total = 0;
        char line[1024], s[4096], *rss;
        size_t at;

        sleep(5);
        dir = opendir("/proc/self/task");
        if (dir == NULL) {
            continue;
        }
        while ((e = readdir(dir)) != NULL && ncur < 256) {
            char name[20];
            unsigned long long ticks;
            int core = -1, tid = atoi(e->d_name);
            double pct = 0;
            if (tid <= 0 || !thread_stat(e->d_name, &ticks, name, &core)) {
                continue;
            }
            cur[ncur].tid = tid;
            cur[ncur++].ticks = ticks;
            for (i = 0; i < nold; i++) {
                if (old[i].tid == tid) {
                    pct = (double)(ticks - old[i].ticks) / hz / 5.0 * 100.0;
                    break;
                }
            }
            total += pct;
            for (j = ntop; j > 0 && pct > top[j - 1].pct; j--) {
                if (j < 5) { top[j] = top[j - 1]; }
            }
            if (j < 5 && pct >= 3) {
                snprintf(top[j].name, sizeof(top[j].name), "%s", name);
                top[j].core = core;
                top[j].pct = pct;
                ntop += ntop < 5;
            }
        }
        closedir(dir);
        memcpy(old, cur, ncur * sizeof(cur[0]));
        nold = ncur;

        at = (size_t)snprintf(line, sizeof(line), "cpu: app %.0f%% (100%% = un nucleo); hilos:", total);
        for (i = 0; i < ntop && at < sizeof(line); i++) {
            at += (size_t)snprintf(line + at, sizeof(line) - at, " %s %.0f%% (nucleo %d)", top[i].name, top[i].pct, top[i].core);
        }
        if (at < sizeof(line)) {
            at += (size_t)snprintf(line + at, sizeof(line) - at, "; MHz:");
        }
        for (i = 0; i < 8 && at < sizeof(line); i++) {
            char path[96];
            snprintf(path, sizeof(path), "/sys/devices/system/cpu/cpu%d/cpufreq/scaling_cur_freq", i);
            at += (size_t)snprintf(line + at, sizeof(line) - at, " %ld", file_number(path) / 1000);
        }
        if (read_text("/proc/self/status", s, sizeof(s)) && (rss = strstr(s, "VmRSS:")) != NULL && at < sizeof(line)) {
            snprintf(line + at, sizeof(line) - at, "; RAM %ld MB", atol(rss + 6) / 1024);
        }
        printf("%s\n", line);
    }
    return NULL;
}

/* demo: the game's attract-demo fight instead of the game; picture: with a window */
static int run_game(const char *files, const char *library, int demo, int picture) {
    char path[1024];
    void *lib;
    int (*run)(int, char **);
    static char arg0[] = "bt3";
    static char *argv[] = { arg0, NULL };
    int log;

    if (chdir(files) != 0) {
        return 1;
    }
    log = open("game.log", O_WRONLY | O_CREAT | O_TRUNC | O_APPEND, 0644);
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
    snprintf(path, sizeof(path), "%s/bt3.mem", files); /* the game's variables (state.c), for online rooms */
    setenv("BT3_MEM", path, 1);
    mkdir("saves", 0755);
    setenv("BT3_SAVES", "saves", 1);
    setenv("BT3_NOMOVIE", "1", 1);
    if (demo) {
        setenv("BT3_DEMO", "1", 1);
    }
    if (picture) {
        setenv("BT3_GS", "gpu", 1);
        setenv("BT3_FULLSCREEN", "1", 1); /* (else SDL brings the status and navigation bars back) */
        /* every draw writes the alpha byte: on a tile GPU leaving it out saves next to nothing, and deciding where costs
           time on the processor and splits draws (DragonLR found the same) */
        setenv("BT3_AUX_ALL", "1", 1);
        setenv("BT3_VULKAN_FRAME_LOG", "1", 1); /* GPU time into game.log (patches/sdl-*.patch) */
    } else {
        setenv("BT3_GS", "none", 1);
        setenv("BT3_SETTINGS", "", 1);
        setenv("SDL_AUDIO_DRIVER", "dummy", 1);
        setenv("BT3_NOSOUND", "1", 1);
    }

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
    printf("loader: datos cargados, empieza %s\n", demo ? "la pelea de demostracion" : "el juego");
    clock_gettime(CLOCK_MONOTONIC, &sStart);
    atexit(report_time);
    {
        pthread_t monitor;
        if (pthread_create(&monitor, NULL, cpu_monitor, NULL) == 0) {
            pthread_detach(monitor);
        }
    }
    return run(1, argv);
}

#ifdef __ANDROID__
/* SDL's activity (GameActivity): argv[1] the app's files folder, argv[2] "jugar" or "demo" */
__attribute__((visibility("default"))) int SDL_main(int argc, char **argv) {
    if (argc < 3) {
        return 1;
    }
    exit(run_game(argv[1], "libgame.so", strcmp(argv[2], "demo") == 0, 1));
}
#else
int main(int argc, char **argv) {
    (void)argc;
    return run_game(argv[1], argv[2], 1, 0);
}
#endif
