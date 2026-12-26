package io.inkrealm.app;

// 运行在 Shizuku（shell 用户）进程里的服务
interface IShellService {
    void destroy() = 16777114;
    String[] list(String path) = 1;
    ParcelFileDescriptor open(String path) = 2;
    String run(in String[] command) = 3;
}
