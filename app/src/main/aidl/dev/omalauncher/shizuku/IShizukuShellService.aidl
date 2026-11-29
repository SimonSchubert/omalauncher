package dev.omalauncher.shizuku;

interface IShizukuShellService {
    void destroy() = 16777114;
    int run(in String[] cmd) = 1;
}
