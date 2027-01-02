/* Android port, stage 1: a small "game" module built exactly as the game's sources are (4-byte pointers, the window
   pass, no FPU), to check the memory model on a real phone. Returns a bit for each check that failed. */
static int sA = 11, sB = 22;
static int *sTable[3] = { &sA, &sB, 0 };                      /* pointers in data: set by the window constructor */
static struct { char tag; int *p; } sPair = { 7, &sB };
static int twice(int v) { return v * 2; }
static int (*sCalls[1])(int) = { twice };
static struct { unsigned char a, b, c, d; } sBytes[2];

__attribute__((noinline)) static void store_byte(unsigned char *p, int v) { *p = v; }
__attribute__((noinline)) static int read_at(int **p) { return **p; }

int Probe_GameRun(volatile int *which) {
    int failed = 0, i = *which; /* (read at run time, so that nothing is decided by the compiler) */
    volatile int *ps2;

    if (sizeof(sTable) != 12) failed |= 1;
    if (read_at(&sTable[i]) != 11 || read_at(&sTable[i + 1]) != 22 || sTable[i + 2] != 0) failed |= 2;
    if (sPair.tag != 7 || read_at(&sPair.p) != 22) failed |= 4;
    if (sCalls[i](21) != 42) failed |= 8;
    if ((unsigned int)sTable[i] < 0x20000000u || (unsigned int)sTable[i] >= 0x30000000u) failed |= 16;
    ps2 = (volatile int *)(0x01000000u + i * 4); /* a PS2 address in the game heap */
    *ps2 = 1234;
    if (*ps2 != 1234) failed |= 32;
    *(volatile int *)(0x70000000u + i * 4) = 99; /* scratchpad */
    store_byte(&sBytes[i].b, 0x5A);
    if (sBytes[i].a != 0 || sBytes[i].b != 0x5A || sBytes[i].c != 0 || sBytes[i].d != 0) failed |= 64;
    return failed;
}
