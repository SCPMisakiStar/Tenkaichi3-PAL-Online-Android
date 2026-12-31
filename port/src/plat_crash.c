/*
 * Crash report for the PC build: on a fatal signal, writes the signal and a backtrace (function names; the build
 * is linked without PIE and with its symbols) to the terminal and to bt3_crash.txt in the current directory, then
 * lets the default action happen. So a crash someone else hits can be diagnosed from one file.
 */
#ifdef _WIN32
/* Windows: the exception code, the faulting address and the return addresses on the stack. The program is linked
   at a fixed address (0x20000000), so the numbers can be looked up in bt3.exe.map of the same build. */
#include <windows.h>
#include <io.h>
#include <wchar.h>
#include <stdint.h>
#include <stdio.h>
extern const char *Port_DataSummary(void); /* plat_verify.c */

extern const char *volatile gPortStage; /* plat_mem.c: how far the start got */

/* The report is written with the system's own file calls and no C library (the crash may be inside it), from a
   VECTORED handler: those are called first, before the system checks the stack, so a crash on a stack the system
   does not like (the game runs on its own stack below 4 GB) is still reported. The handler only reports; what
   happens to the exception afterwards is unchanged. */
static HANDLE sCrashOut[2];

static void crash_put(const char *s) {
    DWORD n = 0, done, k;
    while (s[n] != '\0') {
        n++;
    }
    for (k = 0; k < 2; k++) {
        if (sCrashOut[k] != NULL && sCrashOut[k] != INVALID_HANDLE_VALUE) {
            WriteFile(sCrashOut[k], s, n, &done, NULL);
        }
    }
}

static void crash_hex(unsigned long long v) {
    char b[20];
    int i;
    b[0] = '0'; b[1] = 'x';
    for (i = 0; i < 16; i++) {
        b[2 + i] = "0123456789ABCDEF"[(v >> (60 - i * 4)) & 15];
    }
    b[18] = '\0';
    crash_put(b);
}

/* " (in <module file> + offset)" for an address */
static void crash_where(void *addr) {
    HMODULE m = NULL;
    char name[MAX_PATH];
    if (GetModuleHandleExA(GET_MODULE_HANDLE_EX_FLAG_FROM_ADDRESS | GET_MODULE_HANDLE_EX_FLAG_UNCHANGED_REFCOUNT, (LPCSTR)addr, &m) && m != NULL &&
        GetModuleFileNameA(m, name, sizeof(name)) != 0) {
        crash_put(" (");
        crash_put(name);
        crash_put(" + ");
        crash_hex((unsigned long long)((char *)addr - (char *)m));
        crash_put(")");
    }
}

static LONG WINAPI on_crash(EXCEPTION_POINTERS *e) {
    static LONG once;
    DWORD code = e->ExceptionRecord->ExceptionCode;
    NT_TIB *tib = (NT_TIB *)NtCurrentTeb();
    void *frames[32];
    USHORT n, i;

    if (code != EXCEPTION_ACCESS_VIOLATION && code != EXCEPTION_ILLEGAL_INSTRUCTION && code != EXCEPTION_STACK_OVERFLOW &&
        code != EXCEPTION_INT_DIVIDE_BY_ZERO && code != EXCEPTION_PRIV_INSTRUCTION && code != EXCEPTION_IN_PAGE_ERROR) {
        return EXCEPTION_CONTINUE_SEARCH;
    }
    if (InterlockedExchange(&once, 1) != 0) {
        return EXCEPTION_CONTINUE_SEARCH;
    }
    sCrashOut[0] = GetStdHandle(STD_ERROR_HANDLE);
    sCrashOut[1] = CreateFileA("bt3_crash.txt", GENERIC_WRITE, FILE_SHARE_READ, NULL, CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, NULL);
    crash_put("bt3: crashed: exception ");
    crash_hex(code);
    crash_put(" at ");
    crash_hex((unsigned long long)(uintptr_t)e->ExceptionRecord->ExceptionAddress);
    crash_where(e->ExceptionRecord->ExceptionAddress);
    if (code == EXCEPTION_ACCESS_VIOLATION && e->ExceptionRecord->NumberParameters >= 2) {
        crash_put(e->ExceptionRecord->ExceptionInformation[0] == 1 ? "\r\nwriting address " : e->ExceptionRecord->ExceptionInformation[0] == 8 ? "\r\nexecuting address " : "\r\nreading address ");
        crash_hex(e->ExceptionRecord->ExceptionInformation[1]);
    }
    crash_put("\r\nlast step reached: ");
    crash_put(gPortStage);
#ifdef __x86_64__
    crash_put("\r\nrsp "); crash_hex(e->ContextRecord->Rsp);
    crash_put(" rbp "); crash_hex(e->ContextRecord->Rbp);
    crash_put("\r\nrax "); crash_hex(e->ContextRecord->Rax);
    crash_put(" rbx "); crash_hex(e->ContextRecord->Rbx);
    crash_put(" rcx "); crash_hex(e->ContextRecord->Rcx);
    crash_put(" rdx "); crash_hex(e->ContextRecord->Rdx);
    crash_put("\r\nrsi "); crash_hex(e->ContextRecord->Rsi);
    crash_put(" rdi "); crash_hex(e->ContextRecord->Rdi);
    crash_put(" r8 "); crash_hex(e->ContextRecord->R8);
    crash_put(" r9 "); crash_hex(e->ContextRecord->R9);
#endif
    crash_put("\r\nthread stack as the system knows it: ");
    crash_hex((unsigned long long)(uintptr_t)tib->StackLimit);
    crash_put(" to ");
    crash_hex((unsigned long long)(uintptr_t)tib->StackBase);
    if (Port_DataSummary()[0] != '\0') { /* (plat_verify.c: not the original disc's data) */
        crash_put("\r\n");
        crash_put(Port_DataSummary());
    }
    crash_put("\r\nbacktrace (innermost first; addresses in Tenkaichi3Decomp.exe are looked up in the build's map file):\r\n");
    n = RtlCaptureStackBackTrace(0, 32, frames, NULL);
    for (i = 0; i < n; i++) {
        crash_hex((unsigned long long)(uintptr_t)frames[i]);
        crash_where(frames[i]);
        crash_put("\r\n");
    }
    crash_put("bt3: the same report is in bt3_crash.txt\r\n");
    if (sCrashOut[1] != INVALID_HANDLE_VALUE) {
        CloseHandle(sCrashOut[1]);
    }
    return EXCEPTION_CONTINUE_SEARCH;
}

/* (priority 101: before the other start-up code of the port, which reads the game data and reserves memory) */
__attribute__((constructor(101))) static void crash_init(void) {
    /* The program is a window program (no console window of its own). Started from a terminal, its messages go
       to that terminal; started by the setup with a pipe, the pipe is kept. */
    if (GetStdHandle(STD_OUTPUT_HANDLE) == NULL && AttachConsole(ATTACH_PARENT_PROCESS)) {
        freopen("CONOUT$", "w", stdout);
        freopen("CONOUT$", "w", stderr);
    } else if (GetStdHandle(STD_ERROR_HANDLE) == NULL) {
        /* Started from the Explorer or a shortcut: no terminal and no pipe, and what the program says would be lost.
           It goes to bt3_log.txt next to the program instead (the run before kept as bt3_log_prev.txt), so that a
           report can carry it. Nothing when that folder cannot be written. */
        wchar_t path[MAX_PATH + 32], prev[MAX_PATH + 32];
        DWORD n = GetModuleFileNameW(NULL, path, MAX_PATH);
        while (n > 0 && path[n - 1] != L'\\' && path[n - 1] != L'/') {
            n--;
        }
        if (n > 0) {
            wcscpy(path + n, L"bt3_log.txt");
            wcscpy(prev, path);
            wcscpy(prev + n, L"bt3_log_prev.txt");
            MoveFileExW(path, prev, MOVEFILE_REPLACE_EXISTING);
            if (_wfreopen(path, L"w", stderr) != NULL) {
                _dup2(_fileno(stderr), _fileno(stdout));
            }
        }
    }
    /* nothing held back in a buffer: what was printed before a crash is in the log */
    setvbuf(stdout, NULL, _IONBF, 0);
    setvbuf(stderr, NULL, _IONBF, 0);
    AddVectoredExceptionHandler(1, on_crash);
}
#else
#ifdef __ANDROID__ /* bionic has execinfo only from Android 13: the report goes without the backtrace for now */
#define backtrace(frames, n) 0
#define backtrace_symbols_fd(frames, n, fd) ((void)0)
#else
#include <execinfo.h>
#endif
#include <fcntl.h>
#include <signal.h>
#include <string.h>
#include <unistd.h>

extern const char *Port_DataSummary(void); /* plat_verify.c */

static void put(int fd, const char *s) {
    if (write(fd, s, strlen(s)) < 0) {
    }
}

#ifdef __APPLE__
/* macOS: the address that was reached, and the same as a game address (port_addr.h): a game address used without
   its conversion shows here as an address below 4 GB, which macOS never maps. */
#include "port_addr.h"
#include <sys/ucontext.h>
static void *sFault;
static ucontext_t *sCtx;
static void put_hex(int fd, unsigned long long v) {
    char b[19];
    int i;
    b[0] = '0';
    b[1] = 'x';
    for (i = 0; i < 16; i++) {
        b[2 + i] = "0123456789abcdef"[(v >> (60 - 4 * i)) & 15];
    }
    b[18] = '\0';
    put(fd, b);
}
#endif

#ifdef BT3_WINDOW
/* Android: where it happened, without the C library's backtrace (bionic has it only from Android 13). Addresses in
   the game's library are written as "@+0x..." (offsets): the app names them with its list of the library's symbols.
   The calls are followed through the frame pointers. */
#include "port_addr.h"
#include <dlfcn.h>
#include <sys/prctl.h>
#include <ucontext.h>
static void *sFault;
static ucontext_t *sCtx;
static void put_hex(int fd, unsigned long long v) {
    char b[19];
    int i, n = 2;
    b[0] = '0';
    b[1] = 'x';
    for (i = 60; i >= 0; i -= 4) {
        if (n > 2 || ((v >> i) & 15) != 0 || i == 0) {
            b[n++] = "0123456789abcdef"[(v >> i) & 15];
        }
    }
    b[n] = '\0';
    put(fd, b);
}

static void put_code(int fd, const char *label, uintptr_t at) {
    Dl_info di, self;
    put(fd, label);
    if (dladdr((void *)at, &di) != 0 && di.dli_fname != NULL && dladdr((void *)put_code, &self) != 0) {
        if (di.dli_fbase == self.dli_fbase) {
            put(fd, "@+");
        } else {
            const char *slash = strrchr(di.dli_fname, '/');
            put(fd, slash != NULL ? slash + 1 : di.dli_fname);
            put(fd, "+");
        }
        put_hex(fd, at - (uintptr_t)di.dli_fbase);
    } else {
        put_hex(fd, at);
    }
    put(fd, "\n");
}

static void put_where(int fd) {
    char thread[17] = {0};
    uintptr_t fp, window = PORT_WINDOW;
    int i;

    prctl(PR_GET_NAME, thread, 0, 0, 0);
    put(fd, "\nthread ");
    put(fd, thread);
    put(fd, "\naddress ");
    put_hex(fd, (uintptr_t)sFault);
    if ((uintptr_t)sFault - window < 0x100000000ull) {
        put(fd, " (game address ");
        put_hex(fd, (uintptr_t)sFault - window);
        put(fd, ")");
    }
    put(fd, "\nwindow ");
    put_hex(fd, window);
    put(fd, "\n");
    if (sCtx == NULL) {
        return;
    }
    put_code(fd, "pc ", (uintptr_t)sCtx->uc_mcontext.pc);
    put_code(fd, "lr ", (uintptr_t)sCtx->uc_mcontext.regs[30]);
    for (i = 0; i < 9; i++) {
        put(fd, "x");
        put(fd, (const char[]){(char)('0' + i), ' ', 0});
        put_hex(fd, sCtx->uc_mcontext.regs[i]);
        put(fd, i % 3 == 2 ? "\n" : "  ");
    }
    put(fd, "calls:\n");
    fp = (uintptr_t)sCtx->uc_mcontext.regs[29];
    for (i = 0; i < 24 && fp != 0 && (fp & 7) == 0; i++) {
        const uintptr_t *f = (const uintptr_t *)fp;
        put_code(fd, "  ", f[1]);
        if (f[0] <= fp || f[0] - fp > 0x1000000) {
            break;
        }
        fp = f[0];
    }
}
#endif

static void on_crash(int sig) {
    void *frames[48];
    int n = backtrace(frames, 48), fd = open("bt3_crash.txt", O_WRONLY | O_CREAT | O_TRUNC, 0644), k;
    const char *name = sig == SIGSEGV ? "SIGSEGV (bad memory access)" : sig == SIGFPE ? "SIGFPE (arithmetic)" :
                       sig == SIGILL ? "SIGILL (bad instruction)" : sig == SIGBUS ? "SIGBUS" : "SIGABRT";

#ifdef BT3_WINDOW
    {   /* one report: a fault while writing it, or the abort that follows, must not start over */
        static const int all[] = {SIGSEGV, SIGFPE, SIGILL, SIGBUS, SIGABRT};
        for (k = 0; k < 5; k++) {
            signal(all[k], SIG_DFL);
        }
    }
#endif
    for (k = 0; k < 2; k++) {
        int out = k == 0 ? 2 : fd;
        if (out < 0) {
            continue;
        }
        put(out, "bt3: crashed: ");
        put(out, name);
        if (Port_DataSummary()[0] != '\0') { /* (plat_verify.c: not the original disc's data) */
            put(out, "\n");
            put(out, Port_DataSummary());
        }
#ifdef __APPLE__
        put(out, "\naddress ");
        put_hex(out, (unsigned long long)(uintptr_t)sFault);
        put(out, " (game address ");
        put_hex(out, (unsigned long long)(uint32_t)((uintptr_t)sFault - PORT_WINDOW));
        put(out, ")");
        if (sCtx != NULL) { /* the registers when it happened: pc is the instruction (the backtrace starts above it) */
            int r;
            put(out, "\npc ");
            put_hex(out, sCtx->uc_mcontext->__ss.__pc);
            put(out, " lr ");
            put_hex(out, sCtx->uc_mcontext->__ss.__lr);
            put(out, " sp ");
            put_hex(out, sCtx->uc_mcontext->__ss.__sp);
            for (r = 0; r < 29; r++) {
                put(out, r % 4 == 0 ? "\n" : " ");
                put(out, "x");
                put(out, (const char[]){(char)('0' + r / 10), (char)('0' + r % 10), 0});
                put(out, " ");
                put_hex(out, sCtx->uc_mcontext->__ss.__x[r]);
            }
        }
#endif
#ifdef BT3_WINDOW
        put_where(out);
#endif
        put(out, "\nbacktrace (innermost first):\n");
        backtrace_symbols_fd(frames, n, out);
    }
    if (fd >= 0) {
        close(fd);
        put(2, "bt3: the same report is in bt3_crash.txt\n");
    }
    signal(sig, SIG_DFL);
    raise(sig);
}

#if defined(__APPLE__) || defined(BT3_WINDOW)
static void on_crash_info(int sig, siginfo_t *si, void *ctx) {
    sCtx = (ucontext_t *)ctx;
    sFault = si->si_addr;
    on_crash(sig);
}
#endif

__attribute__((constructor)) static void crash_init(void) {
    static const int sigs[] = {SIGSEGV, SIGFPE, SIGILL, SIGBUS, SIGABRT};
    unsigned i;

    for (i = 0; i < sizeof(sigs) / sizeof(sigs[0]); i++) {
#if defined(__APPLE__) || defined(BT3_WINDOW)
        struct sigaction sa;
        memset(&sa, 0, sizeof(sa));
        sa.sa_sigaction = on_crash_info;
        sa.sa_flags = SA_SIGINFO;
        sigaction(sigs[i], &sa, NULL);
#else
        signal(sigs[i], on_crash);
#endif
    }
}
#endif
