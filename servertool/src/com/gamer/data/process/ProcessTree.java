package com.gamer.data.process;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/** Java 8 的 Windows CMD 进程树清理，不依赖反射或额外本地库。 */
final class ProcessTree {
    /** 每次启动唯一标记，只匹配本执行器创建的 CMD。 */
    private final String marker = UUID.randomUUID().toString();
    /** 带标记的实际启动命令。 */
    final List<String> command;

    ProcessTree(List<String> source) {
        if (source.size() != 3 || !source.get(0).matches("(?i)cmd(\\.exe)?")
            || !source.get(1).equalsIgnoreCase("/c")) {
            throw new IllegalArgumentException("可停止执行仅支持 cmd /c 命令");
        }
        command = Arrays.asList(source.get(0), "/d", "/c",
            "set \"SERVERTOOL_PROCESS=" + marker + "\" & " + source.get(2));
    }

    /** 按唯一标记查实际 PID，再由 taskkill 结束整棵树；只能在后台线程调用。 */
    void stop(Process process) throws IOException, InterruptedException {
        // Java 8 没有 Process.pid()；不按命令名称批量终止，避免误伤其他页签。
        String script = "$ErrorActionPreference='Stop'; "
            + "Get-CimInstance Win32_Process -Filter \"Name = 'cmd.exe'\" | "
            + "Where-Object { $_.CommandLine -like '*" + marker + "*' } | "
            + "ForEach-Object { & taskkill.exe /PID $_.ProcessId /T /F; "
            + "if ($LASTEXITCODE -ne 0) { exit 1 } }";
        String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        Process killer = new ProcessBuilder("powershell.exe", "-NoProfile", "-NonInteractive",
            "-WindowStyle", "Hidden", "-EncodedCommand", encoded)
                .redirectErrorStream(true).redirectOutput(new File("NUL")).start();
        try {
            if (!killer.waitFor(10, TimeUnit.SECONDS)) {
                throw new IOException("停止进程树超时");
            }
            if (!process.waitFor(3, TimeUnit.SECONDS)) {
                throw new IOException("停止进程树失败，taskkill 退出码 " + killer.exitValue());
            }
        } finally {
            if (killer.isAlive()) {
                killer.destroyForcibly();
            }
        }
    }
}
