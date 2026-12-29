package com.cloud.hub.storage.backup;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.cloud.hub.storage.DataPathResolver;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Hub 全站 SQLite 在线自动备份服务。
 * <p>
 * 自动扫描 {@code data/} 下所有 {@code .db} / {@code .sqlite} 数据库（排除备份目录本身），
 * 优先使用 SQLite 原生 {@code VACUUM INTO} 在线快照（WAL 模式下零停机、一致性强），
 * 汇总打包为时间戳 ZIP 归档并按配置滚动清理旧份，供管理后台一键备份与下载恢复。
 *
 * @author cloud
 */
@Service
public class SqliteBackupService {

    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(SqliteBackupService.class);
    /** 备份压缩包命名时间戳格式 */
    private static final DateTimeFormatter FILE_TIME_FMT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    /** 统计与命名使用的默认时区 */
    private static final ZoneId DEFAULT_ZONE = ZoneId.of("Asia/Shanghai");
    /** 合法备份文件名白名单正则，防御路径穿越 */
    private static final String SAFE_NAME_PATTERN = "hub-backup-[0-9]{8}-[0-9]{6}(-[0-9]+)?\\.zip";

    /** 备份配置属性 */
    private final BackupProperties properties;
    /** 统一数据根路径解析器 */
    private final DataPathResolver pathResolver;
    /** 共用 JSON 序列化器（写入归档 manifest.json） */
    private final ObjectMapper mapper;
    /** 串行化并发备份触发的互斥锁 */
    private final Object backupLock = new Object();

    /**
     * 构造 SQLite 在线备份服务。
     *
     * @param properties   备份配置项
     * @param pathResolver 统一路径解析器
     * @param mapper       JSON 序列化器
     */
    public SqliteBackupService(BackupProperties properties, DataPathResolver pathResolver, ObjectMapper mapper) {
        this.properties = properties;
        this.pathResolver = pathResolver;
        this.mapper = mapper;
    }

    /**
     * 每日凌晨定时执行全站 SQLite 自动快照备份（可通过 {@code hub.backup.enabled=false} 关闭）。
     */
    @Scheduled(cron = "${hub.backup.cron:0 30 3 * * *}", zone = "Asia/Shanghai")
    public void scheduledBackup() {
        if (!properties.isEnabled()) {
            return;
        }
        try {
            Map<String, Object> result = runBackupNow("scheduled");
            log.info("全站定时备份完成: file={}, dbCount={}, size={}B",
                    result.get("name"), result.get("dbCount"), result.get("size"));
        } catch (Exception e) {
            log.error("全站定时备份失败: {}", e.getMessage(), e);
        }
    }

    /**
     * 立即执行一次全站 SQLite 在线快照备份并触发过期清理。
     *
     * @param trigger 触发来源标签（manual / scheduled）
     * @return 本次生成的备份摘要信息
     * @throws IOException 目录读写或压缩失败时抛出
     */
    public Map<String, Object> runBackupNow(String trigger) throws IOException {
        synchronized (backupLock) {
            Path dataRoot = pathResolver.resolve("data").toAbsolutePath().normalize();
            Path backupDir = backupRootDir();
            Files.createDirectories(backupDir);

            List<Path> dbFiles = discoverSqliteFiles(dataRoot, backupDir);
            Path tempWork = Files.createTempDirectory(backupDir, ".snap-");
            Path tempZip = Files.createTempFile(backupDir, ".pack-", ".zip.tmp");
            try {
                List<Map<String, Object>> included = new ArrayList<>();
                try (ZipOutputStream zout = new ZipOutputStream(Files.newOutputStream(tempZip), StandardCharsets.UTF_8)) {
                    for (Path dbFile : dbFiles) {
                        String relPath = dataRoot.relativize(dbFile).toString().replace('\\', '/');
                        Path snapFile = tempWork.resolve(relPath.replace('/', '_'));
                        String mode = snapshotSingleDatabase(dbFile, snapFile);
                        if (!Files.isRegularFile(snapFile)) {
                            continue;
                        }
                        zout.putNextEntry(new ZipEntry("db/" + relPath));
                        Files.copy(snapFile, zout);
                        zout.closeEntry();

                        Map<String, Object> entry = new LinkedHashMap<>();
                        entry.put("path", relPath);
                        entry.put("size", Files.size(snapFile));
                        entry.put("mode", mode);
                        included.add(entry);
                    }
                    writeManifestEntry(zout, trigger, included);
                }

                Path finalZip = allocateUniqueBackupFile(backupDir);
                Files.move(tempZip, finalZip, StandardCopyOption.REPLACE_EXISTING);
                int pruned = pruneOldBackups(backupDir);

                Map<String, Object> info = describeBackupFile(finalZip);
                info.put("dbCount", included.size());
                info.put("databases", included);
                info.put("pruned", pruned);
                info.put("trigger", trigger);
                return info;
            } finally {
                deleteQuietly(tempZip);
                deleteTreeQuietly(tempWork);
            }
        }
    }

    /**
     * 列出当前保留的全部备份归档（按最新时间倒序）。
     *
     * @return 备份元数据列表
     * @throws IOException 读取目录失败时抛出
     */
    public List<Map<String, Object>> listBackups() throws IOException {
        Path backupDir = backupRootDir();
        List<Path> files = collectBackupZips(backupDir);
        List<Map<String, Object>> list = new ArrayList<>();
        for (Path file : files) {
            list.add(describeBackupFile(file));
        }
        return list;
    }

    /**
     * 获取备份目录配置与当前保留概览。
     *
     * @return 配置与备份列表字典
     * @throws IOException 读取目录失败时抛出
     */
    public Map<String, Object> overview() throws IOException {
        List<Map<String, Object>> items = listBackups();
        long totalBytes = 0;
        for (Map<String, Object> item : items) {
            Object sz = item.get("size");
            if (sz instanceof Number) {
                totalBytes += ((Number) sz).longValue();
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", properties.isEnabled());
        out.put("dir", backupRootDir().toString());
        out.put("retainCount", properties.getRetainCount());
        out.put("cron", properties.getCron());
        out.put("totalBytes", totalBytes);
        out.put("items", items);
        return out;
    }

    /**
     * 按白名单校验并返回可下载的备份文件物理路径。
     *
     * @param name 备份压缩包文件名
     * @return 合法且存在的备份文件路径，否则返回 {@code null}
     */
    public Path resolveBackupFile(String name) {
        if (name == null || !name.matches(SAFE_NAME_PATTERN)) {
            return null;
        }
        Path root = backupRootDir();
        Path target = root.resolve(name).normalize();
        if (!target.startsWith(root) || !Files.isRegularFile(target)) {
            return null;
        }
        return target;
    }

    /**
     * 删除指定名称的备份压缩包。
     *
     * @param name 备份文件名
     * @return true 表示删除成功，false 表示文件不存在或名称非法
     * @throws IOException 删除失败时抛出
     */
    public boolean deleteBackup(String name) throws IOException {
        Path target = resolveBackupFile(name);
        return target != null && Files.deleteIfExists(target);
    }

    /**
     * 解析备份存放根目录绝对路径。
     */
    private Path backupRootDir() {
        return pathResolver.resolve(properties.getDir()).toAbsolutePath().normalize();
    }

    /**
     * 扫描 data 目录下全部 .db / .sqlite 数据库文件（自动跳过备份目录自身）。
     */
    private List<Path> discoverSqliteFiles(Path dataRoot, Path backupDir) throws IOException {
        List<Path> found = new ArrayList<>();
        if (!Files.isDirectory(dataRoot)) {
            return found;
        }
        try (Stream<Path> walk = Files.walk(dataRoot)) {
            walk.filter(Files::isRegularFile)
                    .filter(p -> !p.toAbsolutePath().normalize().startsWith(backupDir))
                    .filter(this::isSqliteFilename)
                    .sorted()
                    .forEach(found::add);
        }
        return found;
    }

    /**
     * 判断文件扩展名是否为 SQLite 数据库。
     */
    private boolean isSqliteFilename(Path file) {
        String name = file.getFileName().toString().toLowerCase(Locale.ROOT);
        return name.endsWith(".db") || name.endsWith(".sqlite");
    }

    /**
     * 对单个 SQLite 数据库执行在线一致快照（优先 VACUUM INTO，空库或异常时降级文件拷贝）。
     */
    private String snapshotSingleDatabase(Path sourceDb, Path targetSnap) throws IOException {
        if (Files.size(sourceDb) == 0L) {
            Files.copy(sourceDb, targetSnap, StandardCopyOption.REPLACE_EXISTING);
            return "copy-empty";
        }
        String jdbcUrl = "jdbc:sqlite:" + sourceDb.toAbsolutePath().toString().replace('\\', '/');
        String escapedTarget = targetSnap.toAbsolutePath().toString().replace('\\', '/').replace("'", "''");
        try (Connection conn = DriverManager.getConnection(jdbcUrl); Statement stmt = conn.createStatement()) {
            stmt.execute("PRAGMA busy_timeout=5000");
            stmt.execute("VACUUM INTO '" + escapedTarget + "'");
            return "vacuum-into";
        } catch (SQLException ex) {
            log.warn("SQLite VACUUM INTO 降级为直接复制: db={}, reason={}", sourceDb.getFileName(), ex.getMessage());
            deleteQuietly(targetSnap);
            Files.copy(sourceDb, targetSnap, StandardCopyOption.REPLACE_EXISTING);
            return "copy-fallback";
        }
    }

    /**
     * 向备份压缩包写入 manifest.json 元信息清单。
     */
    private void writeManifestEntry(ZipOutputStream zout, String trigger, List<Map<String, Object>> included)
            throws IOException {
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put("createdAt", System.currentTimeMillis());
        manifest.put("trigger", trigger);
        manifest.put("dbCount", included.size());
        manifest.put("databases", included);
        zout.putNextEntry(new ZipEntry("manifest.json"));
        zout.write(mapper.writerWithDefaultPrettyPrinter().writeValueAsBytes(manifest));
        zout.closeEntry();
    }

    /**
     * 分配不重名的备份压缩包目标路径（同一秒内多次手动触发自动追加序号）。
     */
    private Path allocateUniqueBackupFile(Path backupDir) {
        String stamp = LocalDateTime.now(DEFAULT_ZONE).format(FILE_TIME_FMT);
        Path candidate = backupDir.resolve("hub-backup-" + stamp + ".zip");
        int seq = 1;
        while (Files.exists(candidate)) {
            candidate = backupDir.resolve("hub-backup-" + stamp + "-" + seq + ".zip");
            seq++;
        }
        return candidate;
    }

    /**
     * 按配置保留份数淘汰最旧的历史备份压缩包。
     */
    private int pruneOldBackups(Path backupDir) throws IOException {
        List<Path> files = collectBackupZips(backupDir);
        int limit = properties.getRetainCount();
        int pruned = 0;
        for (int i = limit; i < files.size(); i++) {
            if (Files.deleteIfExists(files.get(i))) {
                pruned++;
            }
        }
        return pruned;
    }

    /**
     * 收集目录下所有符合命名规则的备份压缩包并按修改时间倒序排列。
     */
    private List<Path> collectBackupZips(Path backupDir) throws IOException {
        List<Path> files = new ArrayList<>();
        if (!Files.isDirectory(backupDir)) {
            return files;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(backupDir)) {
            for (Path p : stream) {
                if (Files.isRegularFile(p) && p.getFileName().toString().matches(SAFE_NAME_PATTERN)) {
                    files.add(p);
                }
            }
        }
        files.sort(Comparator.comparingLong(this::safeModifiedMillis).reversed()
                .thenComparing(p -> p.getFileName().toString(), Comparator.reverseOrder()));
        return files;
    }

    /**
     * 构建单个备份文件的对外摘要字典。
     */
    private Map<String, Object> describeBackupFile(Path file) throws IOException {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("name", file.getFileName().toString());
        info.put("size", Files.size(file));
        info.put("modifiedAt", safeModifiedMillis(file));
        return info;
    }

    /**
     * 安全读取文件最后修改时间戳（毫秒）。
     */
    private long safeModifiedMillis(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException ignored) {
            return 0L;
        }
    }

    /**
     * 静默删除单个临时文件。
     */
    private void deleteQuietly(Path file) {
        if (file == null) {
            return;
        }
        try {
            Files.deleteIfExists(file);
        } catch (IOException ignored) {
        }
    }

    /**
     * 静默递归删除临时快照工作目录。
     */
    private void deleteTreeQuietly(Path dir) {
        if (dir == null || !Files.exists(dir)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            walk.sorted(Comparator.reverseOrder()).forEach(this::deleteQuietly);
        } catch (IOException ignored) {
        }
    }
}
