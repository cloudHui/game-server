package com.gamer.data.file.sync;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Consumer;

import com.gamer.data.file.ssh.ShCmds;
import com.gamer.data.file.ssh.Ssh;

/** 同步页的内容对比与单文件 scp。所有远端写操作只接收检查过的文件条目。 */
public final class SyncFiles {

    private SyncFiles() {}

    /** @param service 服务名 @return 是否有进程操作。 */
    public static boolean process(String service) {
        return !"GD".equals(service) && !"texts".equals(service);
    }

    /** @param service 服务名 @return 是否为独立网站。 */
    public static boolean website(String service) {
        return "login".equals(service) || "upload".equals(service) || "websrv".equals(service);
    }

    /** @param path 目录 @return 规范化绝对目录；拒绝根目录和上级跳转。 */
    public static String directory(String path) {
        path = path.trim().replaceAll("/+$", "");
        ShCmds.quote(path);
        if (!path.startsWith("/") || path.matches(".*(?:^|/)\\.\\.?(?:/|$).*")) {
            throw new IllegalArgumentException("目录待定或无效：" + path);
        }
        return path;
    }

    /** @param path 相对文件路径 @return 安全的相对路径。 */
    public static String relative(String path) {
        ShCmds.quote(path);
        if (path.isEmpty() || path.startsWith("/") || path.contains("\\")
            || path.matches(".*(?:^|/)\\.\\.?(?:/|$).*") || path.contains("//")) {
            throw new IllegalArgumentException("文件路径无效：" + path);
        }
        return path;
    }

    /**
     * 读取内容摘要。目标目录尚不存在视为空目录；已有目录读失败则整体失败，不生成删除清单。
     * @param ssh 连接
     * @param dir 目录
     * @param service 服务
     * @param missingOk 是否允许不存在
     * @return 相对文件名到 SHA-256 的有序映射。
     * @throws IOException 命令失败或清单不完整；由调用入口统一记录失败。
     */
    public static Map<String, String> inventory(Ssh ssh, String dir, String service, boolean missingOk) throws IOException {
        String root = directory(dir);
        String filter;
        if ("GD".equals(service) || "texts".equals(service)) {
            filter = "find . -type f";
        } else if (website(service)) {
            filter = "find . -maxdepth 1 -type f -name '*.war'";
        } else {
            filter = "find . -type f -name '*.jar' \\( -path './lib/*' -o -path './*.jar' ! -path './*/*' \\)";
        }
        String script = "set -eu\nexport LC_ALL=C\n";
        if (missingOk) {
            script += "if [ ! -e " + ShCmds.quote(root) + " ] && [ ! -L " + ShCmds.quote(root)
                + " ]; then printf 'SYNC_BEGIN\\nSYNC_END\\n'; exit 0; fi\n";
        }
        script += "cd -- " + ShCmds.quote(root) + "\nprintf 'SYNC_BEGIN\\n'\n"
            + filter + " -exec sha256sum -- {} +\nprintf 'SYNC_END\\n'\n";
        try {
            return parse(checked("对比 " + service, ssh.execute(script)));
        } catch (IllegalArgumentException e) {
            throw new IOException(e.getMessage(), e);
        }
    }

    /**
     * 读取双方摘要。先写当前目录，再等待 SSH，避免计算摘要时日志没有进度。
     * @param source 源连接
     * @param target 目标连接
     * @param service 服务配置行
     * @param log 进度日志
     * @return a、m、d、相同文件依次排列的结果
     * @throws IOException 任一侧读取失败，不产生可用清单。
     */
    public static List<Change> compare(Ssh source, Ssh target, String[] service, Consumer<String> log) throws IOException {
        log.accept("读取源 " + service[0] + " " + service[1] + "\n");
        Map<String, String> from = inventory(source, service[1], service[0], false);
        log.accept("读取目标 " + service[0] + " " + service[2] + "\n");
        return compare(from, inventory(target, service[2], service[0], true));
    }

    /** @param output 摘要命令输出 @return 已验证的文件映射；不完整清单拒绝使用。 */
    public static Map<String, String> parse(String output) {
        Map<String, String> files = new TreeMap<>();
        boolean inside = false;
        // 忽略 SSH 登录提示，只接受两个标记之间的完整摘要，防止用残缺清单生成删除项。
        for (String line : output.split("\\r?\\n")) {
            if ("SYNC_BEGIN".equals(line)) {
                inside = true;
            } else if (inside && "SYNC_END".equals(line)) {
                return files;
            } else if (inside) {
                if (!line.matches("[0-9a-f]{64} {2}\\./.+")) {
                    throw new IllegalArgumentException("文件摘要输出不完整或文件名含不支持的控制字符");
                }
                // SHA-256 为 64 位十六进制，后面是两个空格与 ./，共 68 个前缀字符。
                String path = relative(line.substring(68));
                if (files.put(path, line.substring(0, 64)) != null) {
                    throw new IllegalArgumentException("重复文件：" + path);
                }
            }
        }
        throw new IllegalArgumentException("文件摘要输出不完整");
    }

    /** @param source 源摘要 @param target 目标摘要 @return 全部文件。相同也列出，差异标 a、m、d。 */
    public static List<Change> compare(Map<String, String> source, Map<String, String> target) {
        TreeSet<String> paths = new TreeSet<>(source.keySet());
        paths.addAll(target.keySet());
        List<Change> changes = new ArrayList<>();
        for (String path : paths) {
            changes.add(new Change(path, source.get(path), target.get(path)));
        }
        // 对比时排一次，界面展开或收起相同文件时直接使用结果。
        changes.sort(Comparator.comparingInt((Change file) -> "amd=".indexOf(file.kind)).thenComparing(file -> file.path));
        return changes;
    }

    /** @param dir 目标目录 @param action 操作 @param service 服务配置行 @return 检查和执行共用的脚本。 */
    public static String control(String dir, String action, String[] service) {
        String start = service[3].trim();
        String stop = service[4].trim();
        String command = "start".equals(action) ? start : "stop".equals(action) ? stop
            : "restart".equals(action) ? required(stop) + "\n" + required(start) : service[5].trim();
        return "set -eu\ncd -- " + ShCmds.quote(directory(dir)) + "\n" + required(command) + "\n";
    }

    private static String required(String command) {
        if (command.isEmpty()) {
            throw new IllegalArgumentException("命令待定，请先填写该服务的命令");
        }
        return command;
    }

    /**
     * 删除仅处理明确勾中的 d；其余条目经本机暂存，用两次 scp 完成不同认证之间的复制。
     * @param source 源连接，仅删除时可为空
     * @param target 目标连接
     * @param service 服务配置行
     * @param file 明确勾选的条目，携带对比时的内容摘要
     * @param log 结果输出
     * @throws IOException 命令或内容校验失败。
     */
    public static void copy(Ssh source, Ssh target, String[] service, Change file, Consumer<String> log)
        throws IOException {
        String rel = relative(file.path);
        String dest = directory(service[2]) + "/" + rel;
        String guard = guard(service[2], file);
        String verb = file.operation();
        log.accept(file.describe(service));
        if (file.kind == 'd') {
            checked(verb + " " + rel, target.execute(guard + "rm -f -- " + ShCmds.quote(dest)));
            log.accept("[成功] 删除 " + rel + "\n");
            return;
        }
        File temp = Files.createTempFile("server-sync-", ".bin").toFile();
        try {
            checked("下载 " + rel, source.transfer(directory(service[1]) + "/" + rel, temp, false));
            if (!file.source.equals(digest(temp))) {
                throw new IOException("源文件在检查后已变化，请重新检查：" + rel);
            }
            String parent = dest.substring(0, dest.lastIndexOf('/'));
            checked("准备 " + rel, target.execute(guard + "mkdir -p -- " + ShCmds.quote(parent)));
            checked("上传 " + rel, target.transfer(dest, temp, true));
            log.accept("[成功] " + verb + " " + rel + "\n");
        } finally {
            Files.deleteIfExists(temp.toPath());
        }
    }

    /**
     * 上传和删除前检查目标内容。先验证父目录仍在目标根下，再拒绝符号链接和已变更的文件。
     * 新增文件要求目标仍不存在，防止覆盖检查后才产生的文件。
     */
    static String guard(String dir, Change file) {
        String root = directory(dir);
        String path = root + "/" + relative(file.path);
        String parent = path.substring(0, path.lastIndexOf('/'));
        String script = "set -eu\nbase=$(readlink -m -- " + ShCmds.quote(root) + ")\n"
            + "parent=$(readlink -m -- " + ShCmds.quote(parent) + ")\n"
            + "case \"$parent/\" in \"$base/\"*) ;; *) echo '文件超出目标目录'; exit 1;; esac\n"
            + "test ! -L " + ShCmds.quote(path) + "\n";
        if (file.target == null) {
            script += "test ! -e " + ShCmds.quote(path) + "\n";
        } else {
            script += "test -f " + ShCmds.quote(path) + "\nactual=$(sha256sum -- " + ShCmds.quote(path)
                + ")\ntest \"${actual%% *}\" = " + ShCmds.quote(file.target) + "\n";
        }
        return script;
    }

    /** @return 摘要的十六进制文本；流式读取，避免把整个 jar 载入内存。 */
    private static String digest(File file) throws IOException {
        try (InputStream input = Files.newInputStream(file.toPath())) {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] buffer = new byte[65536];
            int count;
            while ((count = input.read(buffer)) >= 0) {
                digest.update(buffer, 0, count);
            }
            StringBuilder hex = new StringBuilder();
            for (byte value : digest.digest()) {
                hex.append(String.format("%02x", value & 255));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IOException(e);
        }
    }

    /**
     * 只记录成功，失败统一抛给操作入口，避免底层和界面重复写日志。
     * @param label 操作名
     * @param result 命令结果
     * @param log 成功日志消费者
     * @throws IOException 命令失败，异常包含操作名、退出码和远端输出。
     */
    public static void record(String label, Ssh.Result result, Consumer<String> log) throws IOException {
        checked(label, result);
        log.accept("[成功] " + label + "\n");
    }

    /** 远端命令和本机进程失败共用一个异常出口，原始输出只附在异常中。 */
    private static String checked(String label, Ssh.Result result) throws IOException {
        if (result.code != 0) {
            String detail = result.output == null ? "" : result.output.trim();
            throw new IOException(label + "失败，退出码：" + result.code + (detail.isEmpty() ? "" : "\n" + detail));
        }
        return result.output;
    }

    /** 一条不可变的文件差异；摘要也用于识别检查后的变更。 */
    public static final class Change {
        /** 相对路径。 */
        public final String path;
        /** 源内容摘要；null 表示仅目标有。 */
        public final String source;
        /** 目标内容摘要；null 表示新增。 */
        public final String target;
        /** a 新增、m 覆盖、d 删除、= 内容相同。 */
        public final char kind;

        private Change(String path, String source, String target) {
            this.path = relative(path);
            this.source = source;
            this.target = target;
            this.kind = source == null ? 'd' : target == null ? 'a' : source.equals(target) ? '=' : 'm';
        }

        /** @return 文件行只列标记和路径，含义由界面统一说明。 */
        public String label() {
            return kind == '=' ? path : kind + "  " + path;
        }

        /** @return 本条文件执行的操作；相同文件被明确勾选时也按覆盖处理。 */
        public String operation() {
            return kind == 'd' ? "删除" : kind == 'a' ? "新增" : "覆盖";
        }

        /** @param service 服务配置行 @return 确认与执行共用的动作、源和目标说明。 */
        public String describe(String[] service) {
            return operation() + " " + service[0] + " " + path
                + (kind == 'd' ? "" : "\n源 " + service[1] + "/" + path)
                + "\n目标 " + service[2] + "/" + path + "\n";
        }

        /** @return 带摘要的选择键，不将旧内容的选择套到新内容。 */
        public String key() {
            return path + "|" + source + "|" + target;
        }
    }
}
