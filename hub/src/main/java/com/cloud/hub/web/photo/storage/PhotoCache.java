package com.cloud.hub.web.photo.storage;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.PostConstruct;

import org.springframework.stereotype.Component;

import com.cloud.hub.web.photo.config.PhotoProperties;

/**
 * 相册高清原图本地 LRU 磁盘缓存。
 * 专用于历史 ZIP 归档解压后的临时缓存复用，通过租约（Lease）计数避免文件正在传输时被并发淘汰或删除。
 */
@Component
public class PhotoCache {
    /** 相册路径与缓存容量配置 */
    private final PhotoProperties properties;
    /** 按访问顺序维护的 LRU 映射（照片 ID -> 缓存文件路径） */
    private final LinkedHashMap<Long, Path> lru = new LinkedHashMap<>(32, .75f, true);
    /** 当前被下载请求占用的照片租约计数 */
    private final Map<Long, Integer> leases = new HashMap<>();
    /** 租约释放后待补删的照片 ID 集合 */
    private final Set<Long> pendingDeletes = new HashSet<>();
    /** 缓存根目录绝对路径 */
    private Path root;

    public PhotoCache(PhotoProperties properties) {
        this.properties = properties;
    }

    /**
     * 启动时初始化缓存目录，清理中断残留的临时文件并按修改时间重建 LRU 队列。
     */
    @PostConstruct
    public synchronized void init() throws IOException {
        root = Paths.get(properties.getCacheDir()).toAbsolutePath().normalize();
        Files.createDirectories(root);
        List<Path> files = new ArrayList<>();
        try (DirectoryStream<Path> directory = Files.newDirectoryStream(root)) {
            for (Path file : directory) {
                String name = file.getFileName().toString();
                if (name.endsWith(".tmp")) {
                    Files.deleteIfExists(file);
                } else if (name.matches("[0-9]+\\.[a-z0-9]+")) {
                    files.add(file);
                } else {
                    Files.deleteIfExists(file);
                }
            }
        }
        files.sort(Comparator.comparing(this::modified));
        for (Path file : files) {
            lru.put(idOf(file), file);
        }
        trim();
    }

    /**
     * 查询指定照片的本地缓存文件，命中时刷新最后访问时间。
     *
     * @param id 照片 ID
     * @return 命中时的缓存路径，未命中返回 null
     */
    public synchronized Path get(long id) {
        Path file = lru.get(id);
        if (file == null || !Files.exists(file)) {
            lru.remove(id);
            return null;
        }
        try {
            Files.setLastModifiedTime(file, FileTime.fromMillis(System.currentTimeMillis()));
        } catch (IOException ignored) {
        }
        return file;
    }

    /**
     * 计算指定照片在缓存目录中的目标文件路径。
     */
    public synchronized Path target(long id, String extension) {
        return root.resolve(id + "." + extension);
    }

    /**
     * 提交新生成的缓存文件并按上限触发 LRU 淘汰。
     */
    public synchronized void commit(long id, Path file) throws IOException {
        lru.put(id, file);
        trim();
    }

    /**
     * 获取缓存文件的读取租约，防止流式输出期间被并发删除或淘汰。
     *
     * @param id 照片 ID
     * @return 需在 try-with-resources 中关闭的缓存租约
     */
    public synchronized Lease acquire(long id) throws IOException {
        Path file = get(id);
        if (file == null) {
            throw new NoSuchFileException("高清缓存不存在: " + id);
        }
        leases.put(id, leases.getOrDefault(id, 0) + 1);
        return new Lease(id, file, Files.size(file), this);
    }

    /**
     * 删除指定照片缓存；若正在被下载占用则记入延迟删除队列，待租约归零后删除。
     */
    public synchronized void remove(long id) throws IOException {
        if (leases.containsKey(id)) {
            pendingDeletes.add(id);
            return;
        }
        Path file = lru.remove(id);
        if (file != null) {
            Files.deleteIfExists(file);
        }
    }

    /**
     * 清理当前所有未被占用的缓存文件。
     *
     * @return 实际清理的文件数量
     */
    public synchronized int clear() throws IOException {
        int removed = 0;
        Iterator<Map.Entry<Long, Path>> iterator = lru.entrySet().iterator();
        while (iterator.hasNext()) {
            Map.Entry<Long, Path> entry = iterator.next();
            if (leases.containsKey(entry.getKey())) {
                continue;
            }
            Files.deleteIfExists(entry.getValue());
            iterator.remove();
            removed++;
        }
        return removed;
    }

    /**
     * 获取当前缓存中的文件数量。
     */
    public synchronized int size() {
        return lru.size();
    }

    /**
     * 释放一条缓存租约；若计数归零且存在延迟删除标记，立即删除文件。
     */
    private synchronized void release(long id) {
        Integer count = leases.get(id);
        if (count == null) {
            return;
        }
        if (count <= 1) {
            leases.remove(id);
        } else {
            leases.put(id, count - 1);
        }
        if (!leases.containsKey(id) && pendingDeletes.remove(id)) {
            Path file = lru.remove(id);
            if (file != null) {
                try {
                    Files.deleteIfExists(file);
                } catch (IOException ignored) {
                }
            }
        }
        try {
            trim();
        } catch (IOException ignored) {
        }
    }

    /**
     * 按配置上限从最久未访问的文件开始淘汰，跳过仍有租约占用的文件。
     */
    private void trim() throws IOException {
        while (lru.size() > properties.getCacheMaxFiles()) {
            boolean removed = false;
            Iterator<Map.Entry<Long, Path>> iterator = lru.entrySet().iterator();
            while (iterator.hasNext()) {
                Map.Entry<Long, Path> entry = iterator.next();
                if (leases.containsKey(entry.getKey())) {
                    continue;
                }
                Files.deleteIfExists(entry.getValue());
                iterator.remove();
                removed = true;
                break;
            }
            if (!removed) {
                throw new IOException("高清缓存正在使用，请稍后重试");
            }
        }
    }

    /**
     * 安全读取文件最后修改时间，读取失败时按时间戳 0 处理。
     */
    private FileTime modified(Path path) {
        try {
            return Files.getLastModifiedTime(path);
        } catch (IOException e) {
            return FileTime.fromMillis(0);
        }
    }

    /**
     * 从缓存文件名（如 `1001.jpg`）解析对应的照片 ID。
     */
    private long idOf(Path path) {
        String name = path.getFileName().toString();
        return Long.parseLong(name.substring(0, name.indexOf('.')));
    }

    /**
     * 高清缓存文件读取租约，关闭时自动归还引用计数。
     */
    public static final class Lease implements AutoCloseable {
        /** 照片 ID */
        private final long id;
        /** 缓存文件路径 */
        private final Path path;
        /** 缓存文件字节数 */
        private final long size;
        /** 所属缓存容器（关闭后置空以保证幂等释放） */
        private PhotoCache owner;

        private Lease(long id, Path path, long size, PhotoCache owner) {
            this.id = id;
            this.path = path;
            this.size = size;
            this.owner = owner;
        }

        public Path getPath() {
            return path;
        }

        public long getSize() {
            return size;
        }

        @Override
        public void close() {
            PhotoCache current = owner;
            owner = null;
            if (current != null) {
                current.release(id);
            }
        }
    }
}
