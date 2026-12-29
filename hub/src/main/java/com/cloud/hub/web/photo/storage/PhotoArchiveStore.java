package com.cloud.hub.web.photo.storage;

import java.io.IOException;
import java.net.URI;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.stream.Stream;

import com.cloud.hub.web.photo.model.PhotoException;

/**
 * 相册原图存储器（默认按年月目录直存落盘，并向后兼容历史分卷 ZIP 归档只读解压）。
 * <p>
 * JPEG/PNG/WebP 本身已是高压缩比格式，继续追加写入分卷 ZIP 既无明显压缩收益，
 * 还会触发 {@code ZipFileSystem} 每次关闭重写整卷（严重写放大与全局锁阻塞）。
 * 新上传原图默认使用 {@link #storeDirect(Path, String, String)} 毫秒级原子落盘；
 * 数据库中 {@code archiveEntry} 非空的历史记录继续走 {@link #extract(String, String, Path)} 无缝读取。
 *
 * @author cloud
 */
public class PhotoArchiveStore {

    /** 归档根目录绝对路径 */
    private final Path archiveRoot;
    /** 历史 ZIP 分卷单包最大字节上限（兼容保留） */
    private final long archiveMaxBytes;
    /** 串行化历史 ZIP 追加写入的互斥锁，防止并发修改同一归档包损坏中央目录 */
    private final Object archiveLock = new Object();

    /**
     * 构造相册原图存储器。
     *
     * @param archiveRoot     归档根目录
     * @param archiveMaxBytes 单卷 ZIP 最大字节上限（仅历史归档模式使用）
     */
    public PhotoArchiveStore(Path archiveRoot, long archiveMaxBytes) {
        this.archiveRoot = archiveRoot;
        this.archiveMaxBytes = archiveMaxBytes;
    }

    /**
     * 将原始图片按年月目录直接落盘保存（O(1) 单文件原子写入，零全局锁竞争，删图可直接回收磁盘）。
     *
     * @param source   暂存原图路径
     * @param folder   年月相对目录（如 {@code 2026/12}）
     * @param filename 原图文件名（如 {@code uuid.jpg}）
     * @return 直存引用（{@code path} 为相对原图路径，{@code entry} 为空字符串表示非 ZIP 直存）
     * @throws IOException 创建目录或写入文件失败时抛出
     */
    public ArchiveRef storeDirect(Path source, String folder, String filename) throws IOException {
        String relativePath = folder + "/" + filename;
        Path target = resolveUnder(archiveRoot, relativePath);
        Files.createDirectories(target.getParent());
        // 同分区优先原子移动实现零拷贝落盘，跨挂载盘或不支持原子移动时自动降级为复制
        try {
            Files.move(source, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException moveErr) {
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        }
        return new ArchiveRef(relativePath, "");
    }

    /**
     * 判断记录是否为直存原图，若是则返回对应的物理文件路径（支持零拷贝直接流式下载）。
     *
     * @param archivePath  数据库记录的归档相对路径
     * @param archiveEntry 数据库记录的 ZIP 内部条目路径（空串表示直存原图）
     * @return 直存原图绝对路径；若属于历史 ZIP 归档则返回 {@code null}
     */
    public Path resolveDirectFile(String archivePath, String archiveEntry) {
        if (archiveEntry != null && !archiveEntry.isEmpty()) {
            return null;
        }
        Path direct = resolveUnder(archiveRoot, archivePath);
        if (!Files.isRegularFile(direct)) {
            throw new PhotoException(404, "原图文件不存在");
        }
        return direct;
    }

    /**
     * 删除直存原图物理文件（仅对直存记录生效，历史 ZIP 归档不做整包重写以保证稳定性）。
     *
     * @param archivePath  数据库记录的归档相对路径
     * @param archiveEntry 数据库记录的 ZIP 内部条目路径
     */
    public void deleteDirectIfPresent(String archivePath, String archiveEntry) {
        if (archivePath == null || archivePath.isEmpty() || (archiveEntry != null && !archiveEntry.isEmpty())) {
            return;
        }
        try {
            Files.deleteIfExists(resolveUnder(archiveRoot, archivePath));
        } catch (IOException ignored) {
            // 若原图正被并发读取占用（如 Windows 句柄锁定），允许静默跳过，避免影响删除主流程
        }
    }

    /**
     * 将原始图片写入对应年月的分卷 ZIP 归档包中（兼容保留，供旧归档回归验证或特殊场景使用）。
     *
     * @param source 暂存原图路径
     * @param folder 年月相对目录（如 {@code 2026/12}）
     * @param entry  归档包内文件名（如 {@code uuid.jpg}）
     * @return 归档包相对路径与内部条目路径
     * @throws IOException 创建或写入 ZIP 归档失败时抛出
     */
    public ArchiveRef archive(Path source, String folder, String entry) throws IOException {
        synchronized (archiveLock) {
            Path dir = resolveUnder(archiveRoot, folder);
            Files.createDirectories(dir);
            int index = 1;
            Path zip;
            while (true) {
                zip = dir.resolve(String.format("photos-%s-%03d.zip", folder.replace("/", ""), index));
                if (!Files.exists(zip) || Files.size(zip) + Files.size(source) <= archiveMaxBytes) {
                    break;
                }
                index++;
            }
            Map<String, String> env = new HashMap<>();
            if (!Files.exists(zip)) {
                env.put("create", "true");
            }
            try (FileSystem fs = FileSystems.newFileSystem(URI.create("jar:" + zip.toUri()), env)) {
                Path target = fs.getPath("/images/" + entry).normalize();
                if (!target.startsWith("/images/")) {
                    throw new IOException("非法 ZIP 条目");
                }
                Files.createDirectories(target.getParent());
                Files.copy(source, target);
            }
            return new ArchiveRef(folder + "/" + zip.getFileName(), "images/" + entry);
        }
    }

    /**
     * 从历史 ZIP 归档包或直存原图提取单个原图到目标临时文件。
     *
     * @param archivePath  归档包或原图相对路径
     * @param archiveEntry 归档包内部条目路径（空串时直接拷贝直存原图）
     * @param target       解压输出目标路径
     * @throws IOException 提取失败时抛出
     */
    public void extract(String archivePath, String archiveEntry, Path target) throws IOException {
        Path direct = resolveDirectFile(archivePath, archiveEntry);
        if (direct != null) {
            Files.copy(direct, target, StandardCopyOption.REPLACE_EXISTING);
            return;
        }
        Path zip = resolveUnder(archiveRoot, archivePath);
        if (!Files.isRegularFile(zip)) {
            throw new PhotoException(404, "原图归档不存在");
        }
        Map<String, String> env = Collections.emptyMap();
        try (FileSystem fs = FileSystems.newFileSystem(URI.create("jar:" + zip.toUri()), env)) {
            Path entry = fs.getPath("/" + archiveEntry).normalize();
            if (!entry.startsWith("/images/") || !Files.isRegularFile(entry)) {
                throw new PhotoException(404, "原图条目不存在");
            }
            Files.copy(entry, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /**
     * 安全解析受根目录约束的相对路径，防御 {@code ..} 路径穿越攻击。
     *
     * @param root     合法根目录
     * @param relative 待解析的相对路径
     * @return 规范化后的安全子路径
     */
    public static Path resolveUnder(Path root, String relative) {
        Path resolved = root.resolve(relative).normalize();
        if (!resolved.startsWith(root)) {
            throw new PhotoException(400, "非法存储路径");
        }
        return resolved;
    }

    /**
     * 统计指定目录下所有普通文件的累计字节占用。
     *
     * @param root 待统计目录
     * @return 总字节数
     * @throws IOException 遍历目录失败时抛出
     */
    public static long treeSize(Path root) throws IOException {
        long total = 0;
        try (Stream<Path> stream = Files.walk(root)) {
            Iterator<Path> it = stream.filter(Files::isRegularFile).iterator();
            while (it.hasNext()) {
                total += Files.size(it.next());
            }
        }
        return total;
    }

    /**
     * 原图存储定位引用（同时兼容直存原图与历史 ZIP 归档条目）。
     */
    public static final class ArchiveRef {
        /** 相对归档根目录的原图或 ZIP 文件路径 */
        public final String path;
        /** ZIP 包内条目路径（形如 {@code images/xxx.jpg}；直存原图时为空字符串） */
        public final String entry;

        /**
         * 构造原图定位引用。
         *
         * @param path  相对文件路径
         * @param entry ZIP 内部条目路径（直存为空串）
         */
        public ArchiveRef(String path, String entry) {
            this.path = path;
            this.entry = entry;
        }
    }
}
