package com.cloud.hub.web.photo.service;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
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
import com.cloud.hub.web.service.UserService;
import com.drew.metadata.Metadata;

/**
 * 家庭相册业务核心服务。
 * <p>
 * 负责上传编排、权限与可见性校验、原图热缓存调度及管理统计；
 * 图像编解码/EXIF 校正与分卷 ZIP 归档分别委托给 {@link PhotoImageProcessor} 与 {@link PhotoArchiveStore}。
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
    /** 原图解压结果 LRU 缓存 */
    private final PhotoCache cache;
    /** 图像编解码、EXIF 提取与缩略图渲染器 */
    private final PhotoImageProcessor imageProcessor;
    /** 原图分卷 ZIP 归档与解压存储器 */
    private final PhotoArchiveStore archiveStore;
    /** 按图片 ID 分段的解压互斥锁映射 <图片ID, 锁对象>，避免同图并发重复解压 */
    private final ConcurrentHashMap<Long, Object> extractLocks = new ConcurrentHashMap<>();
    /** 归档目录绝对路径 */
    private final Path archives;
    /** 缩略图目录绝对路径 */
    private final Path thumbs;
    /** 上传暂存目录绝对路径 */
    private final Path staging;

    /**
     * 构造家庭相册业务服务并校验存储目录隔离性。
     *
     * @param properties 相册配置属性
     * @param repo       相册元数据仓储
     * @param cache      原图热缓存管理器
     * @throws IOException 目录创建失败或不可写时抛出
     */
    public PhotoService(PhotoProperties properties, PhotoRepository repo, PhotoCache cache) throws IOException {
        this.properties = properties;
        this.repo = repo;
        this.cache = cache;
        this.imageProcessor = new PhotoImageProcessor();
        this.archives = ensureWritableDir(properties.getArchiveDir());
        this.thumbs = ensureWritableDir(properties.getThumbnailDir());
        this.staging = ensureWritableDir(properties.getStagingDir());
        if (archives.equals(thumbs)
                || archives.equals(Paths.get(properties.getCacheDir()).toAbsolutePath().normalize())) {
            throw new IllegalStateException("图片库目录不能相同");
        }
        if (properties.getCacheMaxFiles() < 1 || properties.getMaxFilesPerRequest() < 1) {
            throw new IllegalStateException("图片库数量配置必须为正数");
        }
        this.archiveStore = new PhotoArchiveStore(archives, properties.getArchiveMaxBytes());
    }

    /**
     * 上传单张图片并完成 EXIF 校正、缩略图生成、分卷归档与入库。
     *
     * @param upload 上传的文件对象
     * @param user   当前上传用户
     * @return 图片对外视图字典
     */
    public Map<String, Object> upload(MultipartFile upload, UserService.UserInfo user) {
        Path temp = null;
        Path thumb = null;
        try {
            validateUploadFile(upload);
            String original = safeOriginal(upload.getOriginalFilename());
            temp = saveToStaging(upload);
            PhotoImageProcessor.ImageData image = imageProcessor.readImage(temp, properties.getMaxPixels());
            // 仅解析一次 EXIF 元数据并复用于方向校正与拍摄时间提取，避免重复读取磁盘文件
            Metadata metadata = imageProcessor.readMetadata(temp);
            BufferedImage oriented = imageProcessor.orientAndValidate(image.image, metadata, properties.getMaxPixels());
            PhotoImageProcessor.Capture capture = imageProcessor.extractCapture(
                    metadata, safeLastModified(upload), properties.getDefaultZone());

            String token = UUID.randomUUID().toString().replace("-", "");
            String thumbRelative = capture.path() + "/" + token + ".jpg";
            thumb = PhotoArchiveStore.resolveUnder(thumbs, thumbRelative);
            Files.createDirectories(thumb.getParent());
            imageProcessor.writeThumbnail(
                    oriented, thumb, properties.getThumbnailMaxWidth(), properties.getThumbnailMaxHeight());

            PhotoArchiveStore.ArchiveRef ar = archiveStore.archive(temp, capture.path(), token + "." + image.extension);
            PhotoRecord record = buildAndSaveRecord(temp, user, original, image, oriented, capture, ar, thumbRelative);
            log.info("图片上传成功 photoId={}, user={}, size={}", record.id, user.getUsername(), record.originalSize);
            return record.publicView();
        } catch (PhotoException e) {
            cleanup(thumb);
            throw e;
        } catch (Exception e) {
            cleanup(thumb);
            log.warn("图片上传处理失败: {}", e.getMessage());
            throw new PhotoException(500, "图片处理失败", e);
        } finally {
            cleanup(temp);
        }
    }

    /**
     * 分页查询当前用户可见范围内的相册列表。
     *
     * @param user  当前登录用户
     * @param page  页码（从 1 开始）
     * @param size  每页条数（1-100）
     * @param owner 管理员筛选的上传者用户名（非管理员自动忽略）
     * @return 包含分页明细、总数与可见模式的响应字典
     * @throws Exception 数据库查询异常时抛出
     */
    public Map<String, Object> list(UserService.UserInfo user, int page, int size, String owner) throws Exception {
        page = Math.max(1, page);
        size = Math.max(1, Math.min(100, size));
        Long filter = visibleOwner(user);
        String name = user.isAdmin() ? owner : null;
        List<PhotoRecord> rows = repo.list(filter, page, size, name);
        List<Map<String, Object>> items = new ArrayList<>();
        for (PhotoRecord r : rows) {
            items.add(r.publicView());
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("items", items);
        out.put("page", page);
        out.put("pageSize", size);
        out.put("total", repo.count(filter, name));
        out.put("visibilityMode", repo.visibility());
        return out;
    }

    /**
     * 校验并返回指定图片的可见元数据。
     *
     * @param id   图片 ID
     * @param user 当前请求用户
     * @return 可见的相册记录
     * @throws Exception 记录不存在、无权查看或查询失败时抛出
     */
    public PhotoRecord requireVisible(long id, UserService.UserInfo user) throws Exception {
        PhotoRecord r = repo.find(id);
        if (r == null) {
            throw new PhotoException(404, "图片不存在");
        }
        if (!user.isAdmin() && "OWN".equals(repo.visibility()) && r.ownerUserId != user.getUserId()) {
            throw new PhotoException(403, "无权查看该图片");
        }
        return r;
    }

    /**
     * 读取指定图片的缩略图字节流。
     *
     * @param id   图片 ID
     * @param user 当前请求用户
     * @return JPEG 缩略图字节数组
     * @throws Exception 权限校验或文件读取失败时抛出
     */
    public byte[] thumbnail(long id, UserService.UserInfo user) throws Exception {
        PhotoRecord r = requireVisible(id, user);
        Path f = PhotoArchiveStore.resolveUnder(thumbs, r.thumbnailPath);
        if (!Files.isRegularFile(f)) {
            throw new PhotoException(404, "缩略图不存在");
        }
        return Files.readAllBytes(f);
    }

    /**
     * 获取原图访问租约；若热缓存未命中则按图片 ID 串行解压至缓存目录。
     *
     * @param id   图片 ID
     * @param user 当前请求用户
     * @return 原图租约与响应元信息
     * @throws Exception 权限校验或解压失败时抛出
     */
    public Original original(long id, UserService.UserInfo user) throws Exception {
        PhotoRecord r = requireVisible(id, user);
        Object lock = extractLocks.computeIfAbsent(id, k -> new Object());
        try {
            synchronized (lock) {
                Path cached = cache.get(id);
                if (cached == null) {
                    extractToCache(id, r);
                }
                return new Original(cache.acquire(id), r.mediaType, r.originalName);
            }
        } finally {
            extractLocks.remove(id, lock);
        }
    }

    /**
     * 重命名图片显示名称（仅管理员或图片上传者可操作）。
     *
     * @param id   图片 ID
     * @param name 新显示名称
     * @param user 当前请求用户
     * @throws Exception 校验失败或数据库异常时抛出
     */
    public void rename(long id, String name, UserService.UserInfo user) throws Exception {
        PhotoRecord r = repo.find(id);
        requireManage(r, user);
        repo.rename(id, cleanName(name));
    }

    /**
     * 逻辑删除图片并清理对应的缩略图与原图热缓存。
     *
     * @param id   图片 ID
     * @param user 当前请求用户
     * @throws Exception 权限校验或删除失败时抛出
     */
    public void delete(long id, UserService.UserInfo user) throws Exception {
        PhotoRecord r = repo.find(id);
        requireManage(r, user);
        repo.delete(id);
        Files.deleteIfExists(PhotoArchiveStore.resolveUnder(thumbs, r.thumbnailPath));
        cache.remove(id);
        log.info("图片逻辑删除 photoId={}, by={}", id, user.getUsername());
    }

    /**
     * 汇总相册存储路径、数量与磁盘占用，供管理后台展示。
     *
     * @return 管理统计字典
     * @throws Exception 查询或扫描目录失败时抛出
     */
    public Map<String, Object> adminInfo() throws Exception {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("visibilityMode", repo.visibility());
        m.put("archiveDir", archives.toString());
        m.put("thumbnailDir", thumbs.toString());
        m.put("cacheDir", Paths.get(properties.getCacheDir()).toAbsolutePath().normalize().toString());
        m.put("cacheFiles", cache.size());
        m.put("cacheMaxFiles", properties.getCacheMaxFiles());
        m.put("photoCount", repo.count(null, null));
        m.put("archiveBytes", PhotoArchiveStore.treeSize(archives));
        m.put("thumbnailBytes", PhotoArchiveStore.treeSize(thumbs));
        return m;
    }

    /**
     * 修改全局相册可见性模式（ALL 全部可见 / OWN 仅看本人）。
     *
     * @param mode 可见模式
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
     * 清空原图解压热缓存。
     *
     * @return 实际清理的缓存文件数
     * @throws IOException 清理文件失败时抛出
     */
    public int clearCache() throws IOException {
        return cache.clear();
    }

    private Path ensureWritableDir(String value) throws IOException {
        Path d = Paths.get(value).toAbsolutePath().normalize();
        Files.createDirectories(d);
        if (!Files.isWritable(d)) {
            throw new IOException("目录不可写: " + d);
        }
        return d;
    }

    private void validateUploadFile(MultipartFile upload) {
        if (upload == null || upload.isEmpty()) {
            throw new PhotoException(400, "空文件");
        }
        if (upload.getSize() > properties.getMaxFileBytes()) {
            throw new PhotoException(413, "文件超过大小限制");
        }
    }

    private Path saveToStaging(MultipartFile upload) throws IOException {
        Path temp = Files.createTempFile(staging, "upload-", ".tmp");
        try (InputStream in = upload.getInputStream(); OutputStream out = Files.newOutputStream(temp)) {
            imageProcessor.copyLimited(in, out, properties.getMaxFileBytes());
        }
        return temp;
    }

    private PhotoRecord buildAndSaveRecord(Path temp, UserService.UserInfo user, String original,
                                           PhotoImageProcessor.ImageData image, BufferedImage oriented,
                                           PhotoImageProcessor.Capture capture, PhotoArchiveStore.ArchiveRef ar,
                                           String thumbRelative) throws Exception {
        PhotoRecord r = new PhotoRecord();
        r.displayName = displayName(original);
        r.originalName = original;
        r.ownerUserId = user.getUserId();
        r.ownerUsername = user.getUsername();
        r.capturedAt = capture.time;
        r.capturedAtSource = capture.source;
        r.capturedAtRaw = capture.raw;
        r.uploadedAt = System.currentTimeMillis();
        r.mediaType = image.mediaType;
        r.extension = image.extension;
        r.width = oriented.getWidth();
        r.height = oriented.getHeight();
        r.originalSize = Files.size(temp);
        r.checksum = imageProcessor.sha256(temp);
        r.archivePath = ar.path;
        r.archiveEntry = ar.entry;
        r.thumbnailPath = thumbRelative;
        r.id = repo.insert(r);
        return r;
    }

    private Long visibleOwner(UserService.UserInfo user) throws Exception {
        return !user.isAdmin() && "OWN".equals(repo.visibility()) ? (long) user.getUserId() : null;
    }

    private Path extractToCache(long id, PhotoRecord r) throws IOException {
        Path target = cache.target(id, r.extension);
        Path tmp = Files.createTempFile(Paths.get(properties.getCacheDir()).toAbsolutePath().normalize(),
                id + "-", ".tmp");
        try {
            archiveStore.extract(r.archivePath, r.archiveEntry, tmp);
            try {
                Files.move(tmp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(tmp, target, StandardCopyOption.REPLACE_EXISTING);
            }
            cache.commit(id, target);
            return target;
        } finally {
            Files.deleteIfExists(tmp);
        }
    }

    private void requireManage(PhotoRecord r, UserService.UserInfo user) {
        if (r == null) {
            throw new PhotoException(404, "图片不存在");
        }
        if (!user.isAdmin() && r.ownerUserId != user.getUserId()) {
            throw new PhotoException(403, "只能管理自己上传的图片");
        }
    }

    private long safeLastModified(MultipartFile upload) {
        try {
            return upload.getResource().lastModified();
        } catch (Exception ignored) {
            return 0;
        }
    }

    private String safeOriginal(String name) {
        name = name == null ? "photo" : name.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        return name.isEmpty() ? "photo" : name.length() > 255 ? name.substring(name.length() - 255) : name;
    }

    private String displayName(String name) {
        int dot = name.lastIndexOf('.');
        return cleanName(dot > 0 ? name.substring(0, dot) : name);
    }

    private String cleanName(String name) {
        if (name == null) {
            throw new PhotoException(400, "名称不能为空");
        }
        String value = name.replaceAll("[\\p{Cntrl}]", "").trim();
        if (value.isEmpty() || value.length() > 100) {
            throw new PhotoException(400, "名称长度需为 1-100 个字符");
        }
        return value;
    }

    private void cleanup(Path path) {
        if (path != null) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException ignored) {
            }
        }
    }

    /**
     * 原图下载响应封装，包含缓存文件租约、MIME 类型与原始文件名。
     */
    public static class Original {
        /** 原图缓存租约，使用完毕后调用方需关闭释放引用计数 */
        public final PhotoCache.Lease lease;
        /** 原图 HTTP MIME 类型 */
        public final String mediaType;
        /** 原图原始文件名 */
        public final String name;

        Original(PhotoCache.Lease lease, String mediaType, String name) {
            this.lease = lease;
            this.mediaType = mediaType;
            this.name = name;
        }
    }
}
