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
 * 相册原图分卷 ZIP 归档存储与按需解压器。
 * <p>
 * 按年月分目录与单包字节上限滚动写入 ZIP 文件，提供防目录穿越校验与原子串行写入保护。
 *
 * @author cloud
 */
public class PhotoArchiveStore {

    /** 归档根目录绝对路径 */
    private final Path archiveRoot;
    /** 单个 ZIP 归档包允许的最大字节数 */
    private final long archiveMaxBytes;
    /** 串行化 ZIP 追加写入的互斥锁，防止并发修改同一归档包损坏中央目录 */
    private final Object archiveLock = new Object();

    /**
     * 构造相册归档存储管理器。
     *
     * @param archiveRoot     归档根目录
     * @param archiveMaxBytes 单包最大字节上限
     */
    public PhotoArchiveStore(Path archiveRoot, long archiveMaxBytes) {
        this.archiveRoot = archiveRoot;
        this.archiveMaxBytes = archiveMaxBytes;
    }

    /**
     * 将原始图片写入对应年月的分卷 ZIP 归档包中。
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
     * 从指定 ZIP 归档包提取单个原图条目到目标临时文件。
     *
     * @param archivePath  归档包相对路径
     * @param archiveEntry 归档包内部条目路径
     * @param target       解压输出目标路径
     * @throws IOException 解压失败时抛出
     */
    public void extract(String archivePath, String archiveEntry, Path target) throws IOException {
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
     * ZIP 归档定位引用。
     */
    public static final class ArchiveRef {
        /** 相对归档根目录的 ZIP 文件路径 */
        public final String path;
        /** ZIP 包内条目路径（形如 {@code images/xxx.jpg}） */
        public final String entry;

        /**
         * 构造归档定位引用。
         *
         * @param path  ZIP 文件相对路径
         * @param entry ZIP 内部条目路径
         */
        public ArchiveRef(String path, String entry) {
            this.path = path;
            this.entry = entry;
        }
    }
}
