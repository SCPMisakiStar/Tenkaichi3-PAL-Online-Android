/* Writes the game addresses of the pointers in the data tables (port/tools/elfdata.py). Runs when the module loads. */
#include <stdint.h>

extern const char __ehdr_start[] __attribute__((visibility("hidden")));
extern const struct { uint32_t *slot; const char *target; } __start_bt3_fixups[], __stop_bt3_fixups[]
    __attribute__((visibility("hidden")));

__attribute__((constructor(101))) static void bt3_fix_tables(void) {
    const char *window = __ehdr_start - 0x20000000;
    for (unsigned long i = 0; &__start_bt3_fixups[i] < __stop_bt3_fixups; i++) {
        *__start_bt3_fixups[i].slot = (uint32_t)(__start_bt3_fixups[i].target - window);
    }
}
