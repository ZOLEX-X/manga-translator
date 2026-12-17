/*
 * Rawi.exe: starts Rawi with the Java runtime shipped next to it.
 * Layout: Rawi.exe, runtime\bin\javaw.exe, app\*.jar, ocr\ (Tesseract). Any arguments are passed on to Rawi.
 */
#define WIN32_LEAN_AND_MEAN
#include <windows.h>
#include <wchar.h>

#define MAIN_CLASS L"io.github.zolexx.rawi.MainKt"

int WINAPI wWinMain(HINSTANCE inst, HINSTANCE prev, LPWSTR args, int show) {
    (void)inst; (void)prev; (void)show;
    wchar_t dir[MAX_PATH];
    DWORD n = GetModuleFileNameW(NULL, dir, MAX_PATH);
    if (n == 0 || n >= MAX_PATH) return 1;
    wchar_t *slash = wcsrchr(dir, L'\\');
    if (slash) *slash = 0;

    wchar_t java[MAX_PATH + 32];
    _snwprintf(java, MAX_PATH + 32, L"%ls\\runtime\\bin\\javaw.exe", dir);
    java[MAX_PATH + 31] = 0;

    size_t size = wcslen(dir) * 3 + wcslen(args) + 512;
    wchar_t *cmd = HeapAlloc(GetProcessHeap(), 0, size * sizeof(wchar_t));
    if (!cmd) return 1;
    _snwprintf(cmd, size,
        L"\"%ls\" -Dfile.encoding=UTF-8 -Dsun.java2d.dpiaware=true \"-Drawi.home=%ls\" -cp \"%ls\\app\\*\" " MAIN_CLASS L" %ls",
        java, dir, dir, args);
    cmd[size - 1] = 0;

    STARTUPINFOW si = { sizeof(si) };
    PROCESS_INFORMATION pi;
    if (!CreateProcessW(java, cmd, NULL, NULL, FALSE, 0, NULL, dir, &si, &pi)) {
        wchar_t msg[MAX_PATH + 128];
        _snwprintf(msg, MAX_PATH + 128, L"Rawi couldn't start Java (error %lu).\nLooked for:\n%ls\n\nUnzip the whole folder and try again.",
            GetLastError(), java);
        msg[MAX_PATH + 127] = 0;
        MessageBoxW(NULL, msg, L"Rawi", MB_ICONERROR);
        return 1;
    }
    CloseHandle(pi.hThread);
    CloseHandle(pi.hProcess);
    return 0;
}
