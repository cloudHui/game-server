package com.gamer.data.file.ssh;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.gamer.data.file.cmd.Logs;
import com.gamer.data.file.cmd.TaskLogView;
import com.gamer.data.file.config.SshConfig;
import com.gamer.data.file.job.Pipe;
import com.gamer.data.process.ProcessOptions;
import com.gamer.data.process.ProcessRunner;

/**
 * OpenSSH：密钥用 -i；密码用 SSH_ASKPASS，不把密码写进命令行。
 */
public final class Ssh implements AutoCloseable {

    /** 本次连接。 */
    private final SshConfig.Conn conn;
    /** 密码登录时的临时 askpass 目录；密钥登录为 null。 */
    private final File askDir;

    /**
     * 按连接参数准备认证。
     *
     * @param conn
     *            连接
     * @throws IOException
     *             写 askpass 失败
     */
    public Ssh(SshConfig.Conn conn) throws IOException {
        this.conn = conn;
        if (conn.useKey()) {
            askDir = null;
            return;
        }
        if (conn.pass.isEmpty()) {
            throw new IOException("SSH 密码和密钥都为空");
        }
        askDir = Files.createTempDirectory("ssh-ask").toFile();
        File passFile = new File(askDir, "p.txt");
        File askCmd = new File(askDir, "ask.cmd");
        // 密码单独落文件，避免 bat echo 转义。
        Files.write(passFile.toPath(), (conn.pass + "\n").getBytes(StandardCharsets.UTF_8));
        Files.write(askCmd.toPath(), "@echo off\r\ntype \"%~dp0p.txt\"\r\n".getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 执行远端脚本。页签先打本机实际启动的 ssh，再打从标准输入送进去的脚本。
     *
     * @param remoteCmd
     *            POSIX 脚本
     * @param view
     *            页签
     * @param step
     *            这一步的名字
     * @return 输出行
     * @throws IOException
     *             失败
     */
    public List<String> script(String remoteCmd, TaskLogView view, String step) throws IOException {
        File stdin = lfTemp(remoteCmd);
        try {
            List<String> cmd = sshPrefix();
            cmd.add("sh -s");
            logCommand(view, step, cmd, remoteCmd);
            List<String> lines = new ArrayList<>();
            int code = Pipe.runLines(cmd, null, environment(), false, stdin, StandardCharsets.UTF_8, line -> {
                lines.add(line);
                String shown = ShCmds.show(line);
                if (shown != null) {
                    Logs.appendLog(view, shown);
                }
            });
            if (code != 0) {
                throw new IOException("退出码 " + code);
            }
            return lines;
        } finally {
            if (!stdin.delete()) {
                stdin.deleteOnExit();
            }
        }
    }

    /**
     * 下载一个远端结果（目录或压缩包）到本机暂存目录。
     *
     * @param remoteDir
     *            远端目录
     * @param localDir
     *            本机目录
     * @param view
     *            页签
     * @throws IOException
     *             失败
     */
    public void fetchPath(String remoteDir, File localDir, TaskLogView view) throws IOException {
        if (!localDir.exists() && !localDir.mkdirs()) {
            throw new IOException("无法创建目录: " + localDir.getAbsolutePath());
        }
        List<String> cmd = scpBase();
        // 下载单个本次产物（目录或压缩包），不再拉取远端整个历史 log 目录。
        cmd.add(target() + ":" + remoteDir);
        cmd.add(slash(localDir));
        logCommand(view, "下载", cmd, null);
        run(cmd, view);
    }

    /** @param script 远端脚本 @return 命令、退出码与完整输出，供同步页逐项记结果。 */
    public Result execute(String script) throws IOException {
        List<String> cmd = sshPrefix();
        cmd.add("sh -s");
        File input = lfTemp(script);
        try {
            return capture(cmd, input, "\n" + script);
        } finally {
            Files.deleteIfExists(input.toPath());
        }
    }

    /** @param remote 远端完整路径 @param local 本地文件 @param upload true 为上传 @return scp 结果。 */
    public Result transfer(String remote, File local, boolean upload) {
        List<String> cmd = scpBase();
        // 使用传统 scp 协议，兼容测服；路径经远端 shell 引用，不展开空格或通配符。
        cmd.add("-O");
        String path = target() + ":" + ShCmds.quote(remote);
        cmd.add(upload ? slash(local) : path);
        cmd.add(upload ? path : slash(local));
        return capture(cmd, null, "");
    }

    private Result capture(List<String> cmd, File input, String script) {
        StringBuilder output = new StringBuilder();
        int code = -1;
        try {
            code = ProcessRunner.run(cmd, new ProcessOptions().environment(environment())
                .nullInput(input == null).inputFile(input).timeoutMillis(300000),
                line -> output.append(line).append('\n'));
        } catch (IOException e) {
            output.append(e.getMessage());
        }
        // 参数逐个引用用于展示，真实执行仍交给 ProcessBuilder，不再经过本机 shell。
        List<String> display = new ArrayList<>();
        for (String arg : cmd) {
            display.add("\"" + arg.replace("\"", "\\\"") + "\"");
        }
        return new Result(code, String.join(" ", display) + script, output.toString());
    }

    /** SSH 与 scp 共用密码认证环境，密码不出现在命令或结果区。 */
    private Map<String, String> environment() {
        Map<String, String> env = new HashMap<>();
        if (askDir != null) {
            env.put("SSH_ASKPASS", new File(askDir, "ask.cmd").getAbsolutePath());
            env.put("SSH_ASKPASS_REQUIRE", "force");
            env.put("DISPLAY", "dummy");
        }
        return env;
    }

    /** 一条外部命令的完整结果。 */
    public static final class Result {
        /** 退出码；-1 表示启动失败或超时。 */
        public final int code;
        /** 完整命令；SSH 同时包含经 stdin 发送的脚本。 */
        public final String command;
        /** 合并的 stdout 与 stderr。 */
        public final String output;

        /** @param code 退出码 @param command 命令 @param output 输出。 */
        public Result(int code, String command, String output) {
            this.code = code;
            this.command = command;
            this.output = output;
        }
    }

    /**
     * 删临时 askpass。
     */
    @Override
    public void close() {
        deleteTree(askDir);
    }

    /**
     * ssh 公共前缀，不含远端命令。
     *
     * @return 参数
     */
    private List<String> sshPrefix() {
        List<String> cmd = new ArrayList<>();
        cmd.add("ssh");
        cmd.add("-p");
        cmd.add(String.valueOf(conn.port));
        addAuth(cmd);
        cmd.add(target());
        return cmd;
    }

    /**
     * scp -r 公共参数。
     *
     * @return 参数
     */
    private List<String> scpBase() {
        List<String> cmd = new ArrayList<>();
        cmd.add("scp");
        cmd.add("-r");
        cmd.add("-P");
        cmd.add(String.valueOf(conn.port));
        addAuth(cmd);
        return cmd;
    }

    /**
     * 密钥或密码选项。
     *
     * @param cmd
     *            参数
     */
    private void addAuth(List<String> cmd) {
        o(cmd, "StrictHostKeyChecking=accept-new");
        // 老 sshd 只提供 ssh-rsa，新 OpenSSH 默认禁用，不放开会握手 255。
        o(cmd, "HostKeyAlgorithms=+ssh-rsa");
        o(cmd, "ConnectTimeout=15");
        o(cmd, "ServerAliveInterval=15");
        o(cmd, "ServerAliveCountMax=2");
        if (conn.useKey()) {
            cmd.add("-i");
            cmd.add(conn.key.trim());
            o(cmd, "IdentitiesOnly=yes");
            o(cmd, "BatchMode=yes");
            return;
        }
        o(cmd, "PreferredAuthentications=password");
        o(cmd, "NumberOfPasswordPrompts=1");
        o(cmd, "PubkeyAuthentication=no");
    }

    /**
     * 追加 -o 选项。
     *
     * @param cmd
     *            参数
     * @param opt
     *            选项
     */
    private static void o(List<String> cmd, String opt) {
        cmd.add("-o");
        cmd.add(opt);
    }

    /**
     * 跑 ssh/scp，输出批量进页签。
     *
     * @param cmd  命令
     * @param view 页签
     * @throws IOException 非 0 或启动失败
     */
    private void run(List<String> cmd, TaskLogView view) throws IOException {
        int code = Pipe.runLines(cmd, null, environment(), true, null, StandardCharsets.UTF_8,
            line -> Logs.appendLog(view, line));
        if (code != 0) {
            throw new IOException("退出码 " + code);
        }
    }

    /**
     * 组命令写成 LF 临时文件，避免 Windows CRLF 让远端 sh 失败。
     *
     * @param text
     *            脚本
     * @return 临时文件
     * @throws IOException
     *             写失败
     */
    private static File lfTemp(String text) throws IOException {
        String lf = text.replace("\r\n", "\n").replace('\r', '\n');
        File copy = Files.createTempFile("ssh-sh-", ".sh").toFile();
        Files.write(copy.toPath(), lf.getBytes(StandardCharsets.UTF_8));
        return copy;
    }

    /**
     * 把这一步真正启动的命令写到页签。ssh 的脚本在标准输入里，和命令分行打出。
     *
     * @param view
     *            页签
     * @param step
     *            步骤名
     * @param cmd
     *            进程参数，不含本机 shell
     * @param stdin
     *            送给进程的脚本；没有则空
     */
    private static void logCommand(TaskLogView view, String step, List<String> cmd, String stdin) {
        Logs.appendLog(view, "[" + step + "] 执行 " + formatCommand(cmd));
        if (stdin == null || stdin.isEmpty()) {
            return;
        }
        Logs.appendLog(view, "[" + step + "] 标准输入");
        Logs.appendLog(view, stdin);
    }

    /**
     * 参数按进程实际收到的顺序拼成一行。含空格的参数加引号，避免和说明文字混在一起。
     *
     * @param cmd
     *            进程参数
     * @return 一行命令
     */
    private static String formatCommand(List<String> cmd) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < cmd.size(); i++) {
            if (i > 0) {
                text.append(' ');
            }
            text.append(quoteArg(cmd.get(i)));
        }
        return text.toString();
    }

    /**
     * 展示用引用。密码不在参数里，不从这里漏出。
     *
     * @param arg
     *            一个参数
     * @return 可放进日志的一段
     */
    private static String quoteArg(String arg) {
        if (arg == null || arg.isEmpty()) {
            return "\"\"";
        }
        if (arg.indexOf(' ') >= 0 || arg.indexOf('"') >= 0) {
            return "\"" + arg.replace("\"", "\\\"") + "\"";
        }
        return arg;
    }

    /**
     * user@host。
     *
     * @return 目标
     */
    private String target() {
        return conn.user + "@" + conn.host;
    }

    /**
     * scp 用正斜杠。
     *
     * @param file
     *            目录
     * @return 路径
     */
    private static String slash(File file) {
        return file.getAbsolutePath().replace('\\', '/');
    }

    /**
     * 递归删临时目录。
     *
     * @param dir
     *            可空
     */
    private static void deleteTree(File dir) {
        if (dir == null || !dir.exists()) {
            return;
        }
        File[] kids = dir.listFiles();
        if (kids != null) {
            for (File kid : kids) {
                if (kid.isDirectory()) {
                    deleteTree(kid);
                } else if (!kid.delete()) {
                    kid.deleteOnExit();
                }
            }
        }
        if (!dir.delete()) {
            dir.deleteOnExit();
        }
    }
}
