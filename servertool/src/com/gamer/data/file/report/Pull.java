package com.gamer.data.file.report;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import com.gamer.data.file.cmd.Logs;
import com.gamer.data.file.cmd.TaskLogView;
import com.gamer.data.file.config.SshConfig;
import com.gamer.data.file.job.Run;
import com.gamer.data.file.ssh.ShCmds;
import com.gamer.data.file.ssh.Ssh;
import com.gamer.data.file.zip.ZipArchiveModule;

/**
 * 列出远端日志大小，同意后复制、压缩、下载，再删远端暂存。
 */
public final class Pull {

    /** 页签键，按钮和日志共用。 */
    public static final String LOG_KEY = "TEST_LOG_DL";
    /** 页签标题。 */
    public static final String TAB_TITLE = "测服下载";
    /** 列出和下载互斥。 */
    private static final Run RUN = new Run();

    private Pull() {}

    /**
     * 页签「执行」：列出大小。
     */
    public static void run() {
        TaskLogView logView = view();
        RUN.start("跳过：仍在执行", "test-log-pull", logView, () -> {
            RemoteJobs.queryPanel().execute();
            return 0;
        });
    }

    /**
     * 连接服务器列出命中文件，不复制。
     *
     * @param query
     *            查询
     * @return 文件
     * @throws Exception
     *             失败
     */
    public static List<Hit> listNow(LogQuery query) throws Exception {
        TaskLogView logView = view();
        Logs.appendLog(logView, "---- 列出大小 ----");
        SshConfig.Conn conn = query.conn;
        Logs.appendLog(logView, "连接 " + conn.brief());
        for (String note : ShCmds.listNotes(query)) {
            Logs.appendLog(logView, note);
        }
        try (Ssh ssh = new Ssh(conn)) {
            return hits(ssh.script(ShCmds.list(query), logView, "列出"));
        }
    }

    /**
     * 后台复制勾选文件、下载并删除远端暂存。
     *
     * @param query
     *            列出时的查询
     * @param hits
     *            勾选
     */
    public static void fetch(final LogQuery query, final List<Hit> hits) {
        RUN.start("跳过：仍在执行", "test-log-pull", view(), () -> {
            fetchNow(query, hits);
            return 0;
        });
    }

    /**
     * 复制、打包、下载、解压、删除远端暂存。
     *
     * @param query
     *            查询
     * @param picked
     *            勾选
     * @throws Exception
     *             失败
     */
    private static void fetchNow(LogQuery query, List<Hit> picked) throws Exception {
        TaskLogView logView = view();
        String stamp = stamp();
        String stage = query.stage + "/pull-" + stamp;
        String tar = "logs_" + stamp + ".tar.gz";
        Logs.appendLog(logView, "---- 下载勾选 ----");
        SshConfig.Conn conn = query.conn;
        Logs.appendLog(logView, "连接 " + conn.brief());
        Logs.appendLog(logView, "[复制] " + picked.size() + " 个文件到 " + stage);
        try (Ssh ssh = new Ssh(conn)) {
            String remote = result(ssh.script(ShCmds.save(query, picked, stage, tar), logView, "复制压缩"));
            List<File> saved = fetchOne(ssh, remote, stage, query.stage, query.localDir, logView);
            if (query.stats) {
                ActivityStat.write(logView, saved);
            }
        }
        Logs.appendLog(logView, "结束");
    }

    /**
     * 下载成功后删暂存。删不掉只警告，本机文件保留。
     *
     * @param ssh
     *            连接
     * @param stage
     *            暂存
     * @param parent
     *            父目录
     * @param logView
     *            页签
     */
    private static void drop(Ssh ssh, String stage, String parent, TaskLogView logView) {
        try {
            ssh.script(ShCmds.drop(stage, parent), logView, "删除远端");
            Logs.appendLog(logView, "已删除 " + stage);
        } catch (IOException e) {
            Logs.appendLog(logView, "[警告] 远端暂存未删除: " + stage);
        }
    }

    /**
     * @param lines
     *            远端输出
     * @return 压缩包路径
     * @throws IOException
     *             没有结果行
     */
    private static String result(List<String> lines) throws IOException {
        for (String line : lines) {
            if (line.startsWith("COPYLOG_RESULT=")) {
                return line.substring("COPYLOG_RESULT=".length());
            }
        }
        throw new IOException("远端未返回压缩包路径");
    }

    /**
     * @param lines
     *            远端输出
     * @return 命中文件
     */
    private static List<Hit> hits(List<String> lines) {
        List<Hit> found = new ArrayList<>();
        for (String line : lines) {
            Hit hit = Hit.parse(line);
            if (hit != null) {
                found.add(hit);
            }
        }
        return found;
    }

    /**
     * 下载到本机后解压。压缩包覆盖同名文件。
     *
     * @param ssh
     *            连接
     * @param remote
     *            远端压缩包
     * @param remoteOut
     *            远端暂存目录
     * @param parent
     *            暂存父目录，下载成功后删除 remoteOut
     * @param localDir
     *            本机目录
     * @param logView
     *            页签
     * @return 落地文件
     * @throws IOException
     *             失败
     */
    private static List<File> fetchOne(Ssh ssh, String remote, String remoteOut, String parent, String localDir,
        TaskLogView logView) throws IOException {
        String name = SshConfig.exportName(remote, remoteOut);
        Path root = new File(localDir).getAbsoluteFile().toPath().normalize();
        Files.createDirectories(root);
        Path stage = Files.createTempDirectory(root, ".download-");
        Path target = moveDown(ssh, remote, stage, root.resolve(name).normalize(), root, logView);
        drop(ssh, remoteOut, parent, logView);
        List<File> published = unpackLocal(target, root, logView);
        if (published.isEmpty()) {
            published.add(target.toFile());
        }
        return published;
    }

    /**
     * 把远端文件落到本机根下，拒绝写出该目录。
     *
     * @param ssh
     *            连接
     * @param remote
     *            远端文件
     * @param stage
     *            本机暂存
     * @param target
     *            最终路径
     * @param root
     *            本机根
     * @param logView
     *            页签
     * @return 最终路径
     * @throws IOException
     *             失败
     */
    private static Path moveDown(Ssh ssh, String remote, Path stage, Path target, Path root, TaskLogView logView)
        throws IOException {
        if (!target.startsWith(root) || target.equals(root)) {
            throw new IOException("拒绝写到下载根目录: " + target);
        }
        try {
            ssh.fetchPath(remote, stage.toFile(), logView);
            Files.move(stage.resolve(target.getFileName()), target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            Logs.appendLog(logView, "下载失败，暂存保留在 " + stage);
            throw e;
        }
        Logs.appendLog(logView, "已保存 " + target);
        deleteEmpty(stage, logView);
        return target;
    }

    /**
     * 解压并只覆盖同名文件。解压或发布失败时保留压缩包，供重试。
     *
     * @param archive
     *            压缩包
     * @param root
     *            本机根
     * @param logView
     *            页签
     * @return 落地文件
     * @throws IOException
     *             失败
     */
    private static List<File> unpackLocal(Path archive, Path root, TaskLogView logView) throws IOException {
        String name = archive.getFileName().toString();
        if (!name.endsWith(".tar.gz") && !name.endsWith(".zip")) {
            return new ArrayList<>();
        }
        Path tmp = Files.createTempDirectory(root, ".unpack-");
        ZipArchiveModule.Listener listener = Logs.zipListener(logView);
        try {
            Logs.appendLog(logView, "解压 " + name);
            ZipArchiveModule.unpack(archive.toFile(), tmp.toFile(), listener);
            List<File> published = new ArrayList<>();
            merge(tmp.toFile(), tmp, root, published);
            Files.delete(archive);
            Logs.appendLog(logView, "已解压到 " + root + "，已删除 " + name);
            return published;
        } finally {
            ZipArchiveModule.deleteRecursively(tmp.toFile(), listener);
        }
    }

    /**
     * 按相对路径覆盖同名文件，不删除旁边的旧文件。
     *
     * @param dir
     *            当前目录
     * @param base
     *            解压根
     * @param root
     *            本机根
     * @param out
     *            已落地文件
     * @throws IOException
     *             失败
     */
    private static void merge(File dir, Path base, Path root, List<File> out) throws IOException {
        File[] kids = dir.listFiles();
        if (kids == null) {
            return;
        }
        for (File kid : kids) {
            if (kid.getName().startsWith(".")) {
                continue;
            }
            if (kid.isDirectory()) {
                merge(kid, base, root, out);
                continue;
            }
            moveFile(base.relativize(kid.toPath()), kid, root, out);
        }
    }

    /**
     * 移动一个文件到下载根的相同相对路径。
     *
     * @param rel
     *            相对路径
     * @param kid
     *            临时文件
     * @param root
     *            本机根
     * @param out
     *            已落地文件
     * @throws IOException
     *             失败
     */
    private static void moveFile(Path rel, File kid, Path root, List<File> out) throws IOException {
        Path dest = root.resolve(rel).normalize();
        if (!dest.startsWith(root) || dest.equals(root)) {
            throw new IOException("拒绝解压到: " + dest);
        }
        if (Files.isDirectory(dest)) {
            throw new IOException("目标是目录: " + dest);
        }
        Files.createDirectories(dest.getParent());
        Files.move(kid.toPath(), dest, StandardCopyOption.REPLACE_EXISTING);
        out.add(dest.toFile());
    }

    /**
     * 删掉空的下载暂存目录。
     *
     * @param stage
     *            暂存
     * @param logView
     *            页签
     */
    private static void deleteEmpty(Path stage, TaskLogView logView) {
        try {
            Files.delete(stage);
        } catch (IOException e) {
            Logs.appendLog(logView, "[警告] 空暂存目录未清理: " + stage);
        }
    }

    /**
     * @return 14 位时间，用作暂存目录和压缩包名
     */
    private static String stamp() {
        return LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss"));
    }

    /**
     * @return 测服下载页签
     */
    private static TaskLogView view() {
        return Logs.bindLogView(LOG_KEY, TAB_TITLE, false);
    }
}
