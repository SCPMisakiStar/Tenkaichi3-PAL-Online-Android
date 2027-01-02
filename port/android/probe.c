/* Android port, stage 1: the loader. Reserves a 4 GB window on a 4 GB boundary, loads the game module INSIDE it
   (0x20000000 from its start, so that the module's globals are game addresses), maps the PS2's memory regions and
   runs the checks. Writes a text report. HOST_TEST: the same under Linux, to test the code without a phone. */
#define _GNU_SOURCE
#include <dlfcn.h>
#include <errno.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/utsname.h>
#include <unistd.h>
#ifdef __ANDROID__
#include <android/dlext.h>
#include <jni.h>
#include <sys/system_properties.h>
#include <vulkan/vulkan.h>
#endif

#define WINDOW_SIZE 0x100000000ull
#define PROGRAM_OFFSET 0x20000000u
#define PROGRAM_ROOM 0x10000000u /* address space kept for the game module */

static char sReport[4096];
static size_t sLen;

static void say(const char *fmt, ...) {
    va_list ap;
    va_start(ap, fmt);
    if (sLen < sizeof(sReport)) {
        sLen += vsnprintf(sReport + sLen, sizeof(sReport) - sLen, fmt, ap);
    }
    va_end(ap);
}

static const struct { uint32_t addr, size; const char *name; } kRegions[] = {
    { 0x003BE000u, 0x02000000u - 0x003BE000u, "heap" },
    { 0x02000000u, 0x01000000u, "pila" },
    { 0x10000000u, 0x00010000u, "registros" },
    { 0x12000000u, 0x00010000u, "registros GS" },
    { 0x13000000u, 0x0C000000u, "arena" },
    { 0x70000000u, 0x00004000u, "scratchpad" },
};

static void probe(void) {
    struct utsname u;
    uintptr_t page = (uintptr_t)sysconf(_SC_PAGESIZE);
    uint8_t *raw, *w;
    void *lib;
    void **windowVar;
    int (*run)(volatile int *);
    int failed, zero = 0;
    size_t i;

    uname(&u);
    say("Kernel %s %s, pagina %lu\n", u.release, u.machine, (unsigned long)page);

    raw = mmap(NULL, 2 * WINDOW_SIZE, PROT_NONE, MAP_PRIVATE | MAP_ANONYMOUS | MAP_NORESERVE, -1, 0);
    if (raw == MAP_FAILED) {
        say("FALLO: no se pudo reservar la ventana: %s\n", strerror(errno));
        return;
    }
    w = (uint8_t *)(((uintptr_t)raw + WINDOW_SIZE - 1) & ~(uintptr_t)(WINDOW_SIZE - 1));
    if (w != raw) {
        munmap(raw, w - raw);
    }
    munmap(w + WINDOW_SIZE, raw + 2 * WINDOW_SIZE - (w + WINDOW_SIZE));
    say("Ventana de 4 GB en %p: OK\n", (void *)w);

#ifdef __ANDROID__
    {
        android_dlextinfo info;
        memset(&info, 0, sizeof(info));
        info.flags = ANDROID_DLEXT_RESERVED_ADDRESS;
        info.reserved_addr = w + PROGRAM_OFFSET;
        info.reserved_size = PROGRAM_ROOM;
        lib = android_dlopen_ext("libgame.so", RTLD_NOW | RTLD_LOCAL, &info);
    }
#else
    lib = dlopen("./libgame.so", RTLD_NOW | RTLD_LOCAL);
#endif
    if (lib == NULL) {
        say("FALLO: no se pudo cargar el modulo del juego: %s\n", dlerror());
        return;
    }
    windowVar = (void **)dlsym(lib, "Port_Window");
    run = (int (*)(volatile int *))dlsym(lib, "Probe_GameRun");
    if (windowVar == NULL || run == NULL) {
        say("FALLO: faltan simbolos en el modulo\n");
        return;
    }
    {
        Dl_info di;
        dladdr((void *)run, &di);
#ifdef HOST_TEST
        /* no android_dlopen_ext here: the window is wherever the module happens to put it */
        w = (uint8_t *)di.dli_fbase - PROGRAM_OFFSET;
#endif
        say("Modulo en ventana + 0x%llx\n", (unsigned long long)((uint8_t *)di.dli_fbase - w));
        if ((uint8_t *)di.dli_fbase != w + PROGRAM_OFFSET) {
            say("FALLO: el modulo no quedo en su sitio\n");
            return;
        }
    }
    *windowVar = w;

    for (i = 0; i < sizeof(kRegions) / sizeof(kRegions[0]); i++) {
        uintptr_t at = ((uintptr_t)w + kRegions[i].addr) & ~(page - 1);
        size_t n = ((uintptr_t)w + kRegions[i].addr + kRegions[i].size - at + page - 1) & ~(page - 1);
        /* MAP_FIXED over our own reservation (the host test has none under it) */
        if (mmap((void *)at, n, PROT_READ | PROT_WRITE, MAP_PRIVATE | MAP_ANONYMOUS | MAP_FIXED, -1, 0) != (void *)at) {
            say("FALLO: region %s: %s\n", kRegions[i].name, strerror(errno));
            return;
        }
    }
    say("Memoria de PS2 mapeada: OK\n");

    failed = run(&zero);
    if (failed) {
        say("FALLO en las comprobaciones: 0x%x\n", failed);
    } else {
        say("Punteros de 4 bytes: OK\n");
    }
}

#ifdef __ANDROID__
static void vulkan_info(void) {
    VkApplicationInfo app = { VK_STRUCTURE_TYPE_APPLICATION_INFO };
    VkInstanceCreateInfo ci = { VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO };
    VkInstance inst;
    VkPhysicalDevice dev[4];
    uint32_t n = 4;

    app.apiVersion = VK_API_VERSION_1_0;
    ci.pApplicationInfo = &app;
    if (vkCreateInstance(&ci, NULL, &inst) != VK_SUCCESS) {
        say("Vulkan: no disponible\n");
        return;
    }
    if (vkEnumeratePhysicalDevices(inst, &n, dev) >= 0 && n > 0) {
        VkPhysicalDeviceProperties p;
        VkPhysicalDeviceFeatures f;
        vkGetPhysicalDeviceProperties(dev[0], &p);
        vkGetPhysicalDeviceFeatures(dev[0], &f);
        say("Vulkan %u.%u.%u en %s\n", VK_VERSION_MAJOR(p.apiVersion), VK_VERSION_MINOR(p.apiVersion),
            VK_VERSION_PATCH(p.apiVersion), p.deviceName);
        say("indirectFirstInstance %u, independentBlend %u, sampleRateShading %u\n",
            f.drawIndirectFirstInstance, f.independentBlend, f.sampleRateShading);
    }
    vkDestroyInstance(inst, NULL);
}

JNIEXPORT jstring JNICALL Java_org_bt3_probe_MainActivity_run(JNIEnv *env, jclass cls) {
    (void)cls;
    if (sLen == 0) {
        char model[PROP_VALUE_MAX] = "", release[PROP_VALUE_MAX] = "";
        __system_property_get("ro.product.model", model);
        __system_property_get("ro.build.version.release", release);
        say("BT3 Android, prueba 1\n%s, Android %s\n", model, release);
        probe();
        vulkan_info();
    }
    return (*env)->NewStringUTF(env, sReport);
}
#else
int main(void) {
    probe();
    fputs(sReport, stdout);
    return strstr(sReport, "FALLO") != NULL || strstr(sReport, "4 bytes: OK") == NULL;
}
#endif
