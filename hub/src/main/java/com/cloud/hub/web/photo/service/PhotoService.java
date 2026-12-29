package com.cloud.hub.web.photo.service;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import com.cloud.hub.web.photo.config.PhotoProperties;
import com.cloud.hub.web.photo.model.PhotoException;
import com.cloud.hub.web.photo.model.PhotoRecord;
import com.cloud.hub.web.photo.repository.PhotoRepository;
import com.cloud.hub.web.photo.storage.PhotoArchiveStore;
import com.cloud.hub.web.photo.storage.PhotoCache;
import com.cloud.hub.web.photo.support.PhotoFileSupport;
import com.cloud.hub.web.service.UserService;

/**
 * 家庭相册业务核心服务（对外门面）。
 * <p>
 * 负责分页查询、可见性与管理权限校验、缩略图/原图访问、改名删除与后台统计；
 * 上传编排委托给 {@link PhotoUploadService}，图像处理与 EXIF 拆分在 {@code photo.image} 子包，
 * 文件工具复用 {@link PhotoFileSupport}。
 *
 * @author cloud
 */
@Service
public class PhotoService {

    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(PhotoService.class);

    /** 相册路径、限额与缓存配置 */
    private final PhotoProperties properties;
    /** 相册元数据 SQLite 仓储 */
    private final PhotoRepository repo;
    /** 历史 ZIP 原图解压 LRU 热缓存 */
    private final PhotoCache cache;
    /** 原图直存与历史 ZIP 解压存储器 */
    private final PhotoArchiveStore archiveStore;
    /** 图片上传全链路编排器 */
    private final PhotoUploadService uploadService;
    /** 按图片 ID 分段的解压互斥锁映射 <图片ID, 锁对象>，防止同图并发重复解压 */
    private final ConcurrentHashMap<Long, Object> extractLocks = new ConcurrentHashMap<>();
    /** 原图存储根目录 */
    private final Path archives;
    /** 缩略图存储根目录 */
    private final Path thumbs;

    /**
     * 构造家庭相册服务、校验目录隔离性并清理残留暂存文件。
     *
     * @param properties 相册配置属性
     * @param repo       相册元数据仓储
     * @param cache      历史 ZIP 原图热缓存
     * @throws IOException 目录不可写时抛出
     */
    public PhotoService(PhotoProperties properties, PhotoRepository repo, PhotoCache cache) throws IOException {
        this.properties = properties;
        this.repo = repo;
        this.cache = cache;
        this.archives = PhotoFileSupport.ensureWritableDir(properties.getArchiveDir());
        this.thumbs = PhotoFileSupport.ensureWritableDir(properties.getThumbnailDir());
        Path staging = PhotoFileSupport.ensureWritableDir(properties.getStagingDir());
        if (archives.equals(thumbs)
                || archives.equals(Paths.get(properties.getCacheDir()).toAbsolutePath().normalize())) {
            throw new IllegalStateException("图片库目录不能相同");
        }
        if (properties.getCacheMaxFiles() < 1 || properties.getMaxFilesPerRequest() < 1) {
            throw new IllegalStateException("图片库数量配置必须为正数");
        }
        this.archiveStore = new PhotoArchiveStore(archives, properties.getArchiveMaxBytes());
        this.uploadService = new PhotoUploadService(properties, repo, archiveStore, thumbs, staging);
        int orphans = PhotoFileSupport.cleanupStagingOrphans(staging);
        if (orphans > 0) {
            log.info("已清理相册暂存残留临时文件数: {}", orphans);
        }
    }

    /**
     * 上传单张图片（无客户端文件时间参数的兼容入口）。
     *
     * @param upload 上传文件对象
     * @param user   当前上传用户
     * @return 图片对外视图字典
     */
    public Map<String, Object> upload(MultipartFile upload, UserService.UserInfo user) {
        return uploadService.upload(upload, user, 0L);
    }

    /**
     * 上传单张图片（支持携带客户端文件修改时间以还原无 EXIF 照片时间线）。
     *
     * @param upload             上传文件对象
     * @param user               当前上传用户
     * @param clientLastModified 客户端本地文件修改时间（毫秒）
     * @return 图片对外视图字典
     */
    public Map<String, Object> upload(MultipartFile upload, UserService.UserInfo user, long clientLastModified) {
        return uploadService.upload(upload, user, clientLastModified);
    }

    /**
     * 分页查询当前用户可见范围内的相册列表。
     *
     * @param user  当前登录用户
     * @param page  页码（从 1 开始）
     * @param size  每页条数（1-100）
     * @param owner 管理员筛选的上传者用户名
     * @return 分页列表、总数与可见模式字典
     * @throws Exception 数据库查询失败时抛出
     */
    public Map<String, Object> list(UserService.UserInfo user, int page, int size, String owner) throws Exception {
        int safePage = Math.max(1, page);
        int safeSize = Math.max(1, Math.min(100, size));
        Long filter = visibleOwner(user);
        String filterName = user.isAdmin() ? owner : null;
        List<PhotoRecord> rows = repo.list(filter, safePage, safeSize, filterName);
        List<Map<String, Object>> items = new ArrayList<>();
        for (PhotoRecord record : rows) {
            items.add(record.publicView());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        out.put("page", safePage);
        out.put("pageSize", safeSize);
        out.put("total", repo.count(filter, filterName));
        out.put("visibilityMode", repo.visibility());
        return out;
    }

    /**
     * 校验并返回指定图片的可见元数据。
     *
     * @param id   图片 ID
     * @param user 当前请求用户
     * @return 可见的相册记录
     * @throws Exception 不存在或无权查看时抛出
     */
    public PhotoRecord requireVisible(long id, UserService.UserInfo user) throws Exception {
        PhotoRecord record = repo.find(id);
        if (record == null) {
            throw new PhotoException(404, "图片不存在");
        }
        if (!user.isAdmin() && "OWN".equals(repo.visibility()) && record.ownerUserId != user.getUserId()) {
            throw new PhotoException(403, "无权查看该图片");
        }
        return record;
    }

    /**
     * 读取指定图片的缩略图字节流（带权限校验）。
     *
     * @param id   图片 ID
     * @param user 当前请求用户
     * @return JPEG 缩略图字节数组
     * @throws Exception 鉴权或读取失败时抛出
     */
    public byte[] thumbnail(long id, UserService.UserInfo user) throws Exception {
        return readThumbnailBytes(requireVisible(id, user));
    }

    /**
     * 根据已鉴权的照片记录直接读取缩略图字节数组。
     *
     * @param record 已鉴权照片记录
     * @return JPEG 缩略图字节数组
     * @throws IOException 文件不存在或读取失败时抛出
     */
    public byte[] readThumbnailBytes(PhotoRecord record) throws IOException {
        Path file = PhotoArchiveStore.resolveUnder(thumbs, record.thumbnailPath);
        if (!Files.isRegularFile(file)) {
            throw new PhotoException(404, "缩略图不存在");
        }
        return Files.readAllBytes(file);
    }

    /**
     * 获取原图访问句柄（带权限校验）。
     *
     * @param id   图片 ID
     * @param user 当前请求用户
     * @return 原图下载句柄
     * @throws Exception 鉴权或打开失败时抛出
     */
    public Original original(long id, UserService.UserInfo user) throws Exception {
        return openOriginal(requireVisible(id, user));
    }

    /**
     * 根据已鉴权的照片记录打开原图访问句柄（直存原图零拷贝直出，历史 ZIP 走 LRU 缓存）。
     *
     * @param record 已鉴权照片记录
     * @return 原图访问句柄
     * @throws IOException 读取或解压失败时抛出
     */
    public Original openOriginal(PhotoRecord record) throws IOException {
        Path directFile = archiveStore.resolveDirectFile(record.archivePath, record.archiveEntry);
        if (directFile != null) {
            return new Original(directFile, Files.size(directFile), null, record.mediaType, record.originalName);
        }
        Object lock = extractLocks.computeIfAbsent(record.id, k -> new Object());
        try {
            synchronized (lock) {
                Path cached = cache.get(record.id);
                if (cached == null) {
                    extractToCache(record.id, record);
                }
                PhotoCache.Lease lease = cache.acquire(record.id);
                return new Original(lease.getPath(), lease.getSize(), lease, record.mediaType, record.originalName);
            }
        } finally {
            extractLocks.remove(record.id, lock);
        }
    }

    /**
     * 重命名照片显示名称（仅管理员或上传者可操作）。
     *
     * @param id   照片 ID
     * @param name 新名称
     * @param user 当前请求用户
     * @throws Exception 校验或落库失败时抛出
     */
    public void rename(long id, String name, UserService.UserInfo user) throws Exception {
        PhotoRecord record = repo.find(id);
        requireManage(record, user);
        repo.rename(id, PhotoFileSupport.cleanDisplayName(name));
    }

    /**
     * 逻辑删除照片并同步清理缩略图、热缓存与直存原图，回收磁盘空间。
     *
     * @param id   照片 ID
     * @param user 当前请求用户
     * @throws Exception 鉴权或删除失败时抛出
     */
    public void delete(long id, UserService.UserInfo user) throws Exception {
        PhotoRecord record = repo.find(id);
        requireManage(record, user);
        repo.delete(id);
        Files.deleteIfExists(PhotoArchiveStore.resolveUnder(thumbs, record.thumbnailPath));
        archiveStore.deleteDirectIfPresent(record.archivePath, record.archiveEntry);
        cache.remove(id);
        log.info("图片删除成功 photoId={}, by={}", id, user.getUsername());
    }

    /**
     * 汇总相册存储路径、数量与磁盘占用，供管理后台展示。
     *
     * @return 管理统计字典
     * @throws Exception 统计失败时抛出
     */
    public Map<String, Object> adminInfo() throws Exception {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("visibilityMode", repo.visibility());
        info.put("archiveDir", archives.toString());
        info.put("thumbnailDir", thumbs.toString());
        info.put("cacheDir", Paths.get(properties.getCacheDir()).toAbsolutePath().normalize().toString());
        info.put("cacheFiles", cache.size());
        info.put("cacheMaxFiles", properties.getCacheMaxFiles());
        info.put("photoCount", repo.count(null, null));
        info.put("archiveBytes", PhotoArchiveStore.treeSize(archives));
        info.put("thumbnailBytes", PhotoArchiveStore.treeSize(thumbs));
        return info;
    }

    /**
     * 修改全局相册可见性模式（ALL 全部可见 / OWN 仅看本人）。
     *
     * @param mode 可见性模式
     * @param by   操作人用户名
     * @throws Exception 模式非法或落库失败时抛出
     */
    public void visibility(String mode, String by) throws Exception {
        if (!"ALL".equals(mode) && !"OWN".equals(mode)) {
            throw new PhotoException(400, "查看范围只能是 ALL 或 OWN");
        }
        repo.visibility(mode, by);
        log.info("图片查看范围变更 mode={}, by={}", mode, by);
    }

    /**
     * 清空历史 ZIP 原图解压热缓存。
     *
     * @return 实际清理的文件数
     * @throws IOException 清理失败时抛出
     */
    public int clearCache() throws IOException {
        return cache.clear();
    }

    /**
     * 计算当前用户的归属过滤条件（非管理员且模式为 OWN 时仅查本人）。
     *
     * @param user 当前请求用户
     * @return 归属用户 ID 或 null
     * @throws Exception 查询配置失败时抛出
     */
    private Long visibleOwner(UserService.UserInfo user) throws Exception {
        return !user.isAdmin() && "OWN".equals(repo.visibility()) ? (long) user.getUserId() : null;
    }

    /**
     * 将历史 ZIP 中的原图解压并原子提交到 LRU 热缓存目录。
     *
     * @param id     照片 ID
     * @param record 照片记录
     * @throws IOException 解压或移动失败时抛出
     */
    private void extractToCache(long id, PhotoRecord record) throws IOException {
        Path target = cache.target(id, record.extension);
        Path tmp = Files.createTempFile(Paths.get(properties.getCacheDir()).toAbsolutePath().normalize(),
                id + "-", ".tmp");
        try {
            archiveStore.extract(record.archivePath, record.archiveEntry, tmp);
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            cache.commit(id, target);
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    /**
     * 校验当前用户是否具备管理（改名/删除）指定照片的权限。
     *
     * @param record 照片记录
     * @param user   当前请求用户
     */
    private void requireManage(PhotoRecord record, UserService.UserInfo user) {
        if (record == null) {
            throw new PhotoException(404, "图片不存在");
        }
        if (!user.isAdmin() && record.ownerUserId != user.getUserId()) {
            throw new PhotoException(403, "只能管理自己上传的图片");
        }
    }

    /**
     * 原图下载响应封装，统一兼容直存原图（零拷贝直读）与历史 ZIP 热缓存租约。
     */
    public static class Original implements AutoCloseable {
        /** 可直接流式读取的物理文件路径 */
        public final Path filePath;
        /** 文件总字节长度 */
        public final long size;
        /** 历史 ZIP 热缓存租约（直存原图为 null） */
        public final PhotoCache.Lease lease;
        /** 原图 HTTP MIME 类型 */
        public final String mediaType;
        /** 原图原始文件名 */
        public final String name;

        Original(Path filePath, long size, PhotoCache.Lease lease, String mediaType, String name) {
            this.filePath = filePath;
            this.size = size;
            this.lease = lease;
            this.mediaType = mediaType;
            this.name = name;
        }

        /**
         * 释放关联的热缓存租约（直存原图无需释放操作）。
         */
        @Override
        public void close() {
            if (lease != null) {
                lease.close();
            }
        }
    }
}
