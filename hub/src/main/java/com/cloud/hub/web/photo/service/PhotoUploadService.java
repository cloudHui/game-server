package com.cloud.hub.web.photo.service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.UUID;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.multipart.MultipartFile;

import com.cloud.hub.web.photo.config.PhotoProperties;
import com.cloud.hub.web.photo.image.PhotoExifReader;
import com.cloud.hub.web.photo.image.PhotoImageProcessor;
import com.cloud.hub.web.photo.model.PhotoException;
import com.cloud.hub.web.photo.model.PhotoRecord;
import com.cloud.hub.web.photo.repository.PhotoRepository;
import com.cloud.hub.web.photo.storage.PhotoArchiveStore;
import com.cloud.hub.web.photo.support.PhotoFileSupport;
import com.cloud.hub.web.service.UserService;
import com.drew.metadata.Metadata;

/**
 * 家庭相册图片上传编排器。
 * <p>
 * 专注上传单链路：文件校验 → 暂存落盘并单遍算 SHA-256 → 同用户秒传查重 →
 * EXIF 与子采样缩略图生成 → 原图按年月直落盘 → 入库与失败自动回滚。
 *
 * @author cloud
 */
final class PhotoUploadService {

    /** 日志记录器 */
    private static final Logger log = LoggerFactory.getLogger(PhotoUploadService.class);

    /** 相册限额与缩略图尺寸配置 */
    private final PhotoProperties properties;
    /** 相册 SQLite 仓储 */
    private final PhotoRepository repo;
    /** 原图存储器 */
    private final PhotoArchiveStore archiveStore;
    /** 图像子采样解码与缩略图渲染器 */
    private final PhotoImageProcessor imageProcessor;
    /** EXIF 元数据与拍摄时间提取器 */
    private final PhotoExifReader exifReader;
    /** 缩略图存储根目录 */
    private final Path thumbsDir;
    /** 上传暂存根目录 */
    private final Path stagingDir;

    /**
     * 构造图片上传编排器。
     *
     * @param properties   相册配置属性
     * @param repo         相册元数据仓储
     * @param archiveStore 原图存储器
     * @param thumbsDir    缩略图目录
     * @param stagingDir   上传暂存目录
     */
    PhotoUploadService(PhotoProperties properties, PhotoRepository repo, PhotoArchiveStore archiveStore,
                       Path thumbsDir, Path stagingDir) {
        this.properties = properties;
        this.repo = repo;
        this.archiveStore = archiveStore;
        this.imageProcessor = new PhotoImageProcessor();
        this.exifReader = new PhotoExifReader();
        this.thumbsDir = thumbsDir;
        this.stagingDir = stagingDir;
    }

    /**
     * 执行单张照片上传全流程（命中同用户重复 SHA-256 时直接秒传返回）。
     *
     * @param upload             上传文件对象
     * @param user               当前上传用户
     * @param clientLastModified 客户端本地文件修改时间（毫秒，<=0 时回退服务端提取）
     * @return 照片公开视图字典（秒传去重时额外带 {@code duplicate=true}）
     */
    Map<String, Object> upload(MultipartFile upload, UserService.UserInfo user, long clientLastModified) {
        Path tempFile = null;
        Path thumbFile = null;
        PhotoArchiveStore.ArchiveRef storedRef = null;
        try {
            validateFile(upload);
            String originalName = PhotoFileSupport.safeOriginalName(upload.getOriginalFilename());
            tempFile = Files.createTempFile(stagingDir, "upload-", ".tmp");
            PhotoFileSupport.CopyHashResult copyRes = streamToStaging(upload, tempFile);

            // 同用户上传完全相同内容时直接秒传，跳过解码、缩略图与写盘开销
            PhotoRecord existing = repo.findByOwnerAndChecksum(user.getUserId(), copyRes.sha256);
            if (existing != null) {
                Map<String, Object> dupView = existing.publicView();
                dupView.put("duplicate", true);
                log.info("图片秒传去重命中 photoId={}, user={}", existing.id, user.getUsername());
                return dupView;
            }

            PhotoImageProcessor.ImageData imageData = imageProcessor.readForThumbnail(
                    tempFile, properties.getMaxPixels(),
                    properties.getThumbnailMaxWidth(), properties.getThumbnailMaxHeight());
            Metadata metadata = exifReader.readMetadata(tempFile);
            int orientation = exifReader.extractOrientation(metadata);
            PhotoImageProcessor.OrientedImage oriented = imageProcessor.orientAndValidate(
                    imageData, orientation, properties.getMaxPixels());
            long fallbackTime = clientLastModified > 0 ? clientLastModified : safeLastModified(upload);
            PhotoExifReader.Capture capture = exifReader.extractCapture(
                    metadata, fallbackTime, properties.getDefaultZone());

            String token = UUID.randomUUID().toString().replace("-", "");
            String thumbRelative = capture.monthPath() + "/" + token + ".jpg";
            thumbFile = PhotoArchiveStore.resolveUnder(thumbsDir, thumbRelative);
            Files.createDirectories(thumbFile.getParent());
            imageProcessor.writeThumbnail(
                    oriented.image, thumbFile, properties.getThumbnailMaxWidth(), properties.getThumbnailMaxHeight());

            storedRef = archiveStore.storeDirect(tempFile, capture.monthPath(), token + "." + imageData.extension);
            PhotoRecord record = saveRecord(
                    copyRes, user, originalName, imageData, oriented, capture, storedRef, thumbRelative);
            log.info("图片上传成功 photoId={}, user={}, size={}", record.id, user.getUsername(), record.originalSize);
            return record.publicView();
        } catch (PhotoException e) {
            rollbackFiles(thumbFile, storedRef);
            throw e;
        } catch (Exception e) {
            rollbackFiles(thumbFile, storedRef);
            log.warn("图片上传处理失败: {}", e.getMessage());
            throw new PhotoException(500, "图片处理失败", e);
        } finally {
            PhotoFileSupport.deleteQuietly(tempFile);
        }
    }

    /**
     * 校验上传文件非空且未超单文件字节上限。
     *
     * @param upload 上传文件
     */
    private void validateFile(MultipartFile upload) {
        if (upload == null || upload.isEmpty()) {
            throw new PhotoException(400, "空文件");
        }
        if (upload.getSize() > properties.getMaxFileBytes()) {
            throw new PhotoException(413, "文件超过大小限制");
        }
    }

    /**
     * 单遍流式写入暂存文件并计算字节数与 SHA-256 哈希。
     *
     * @param upload   上传文件
     * @param tempFile 目标暂存文件路径
     * @return 字节大小与哈希结果
     * @throws IOException 读写失败或超限时抛出
     */
    private PhotoFileSupport.CopyHashResult streamToStaging(MultipartFile upload, Path tempFile) throws IOException {
        try (InputStream in = upload.getInputStream(); OutputStream out = Files.newOutputStream(tempFile)) {
            return PhotoFileSupport.copyLimitedAndHash(in, out, properties.getMaxFileBytes());
        }
    }

    /**
     * 组装照片元数据记录并落库。
     *
     * @param copyRes       单遍拷贝得到的大小与 SHA-256
     * @param user          上传用户
     * @param originalName  清洗后的原始文件名
     * @param imageData     格式元数据
     * @param oriented      朝向校正后的逻辑宽高
     * @param capture       拍摄时间信息
     * @param storedRef     原图存储定位引用
     * @param thumbRelative 缩略图相对路径
     * @return 落库后的照片记录
     * @throws Exception 数据库写入失败时抛出
     */
    private PhotoRecord saveRecord(PhotoFileSupport.CopyHashResult copyRes, UserService.UserInfo user,
                                   String originalName, PhotoImageProcessor.ImageData imageData,
                                   PhotoImageProcessor.OrientedImage oriented, PhotoExifReader.Capture capture,
                                   PhotoArchiveStore.ArchiveRef storedRef, String thumbRelative) throws Exception {
        PhotoRecord record = new PhotoRecord();
        record.displayName = PhotoFileSupport.defaultDisplayName(originalName);
        record.originalName = originalName;
        record.ownerUserId = user.getUserId();
        record.ownerUsername = user.getUsername();
        record.capturedAt = capture.time;
        record.capturedAtSource = capture.source;
        record.capturedAtRaw = capture.raw;
        record.uploadedAt = System.currentTimeMillis();
        record.mediaType = imageData.mediaType;
        record.extension = imageData.extension;
        record.width = oriented.width;
        record.height = oriented.height;
        record.originalSize = copyRes.size;
        record.checksum = copyRes.sha256;
        record.archivePath = storedRef.path;
        record.archiveEntry = storedRef.entry;
        record.thumbnailPath = thumbRelative;
        record.id = repo.insert(record);
        return record;
    }

    /**
     * 上传中途失败时回滚已生成的缩略图与直存原图，杜绝磁盘孤儿文件。
     *
     * @param thumbFile 缩略图路径
     * @param storedRef 原图存储引用
     */
    private void rollbackFiles(Path thumbFile, PhotoArchiveStore.ArchiveRef storedRef) {
        PhotoFileSupport.deleteQuietly(thumbFile);
        if (storedRef != null) {
            archiveStore.deleteDirectIfPresent(storedRef.path, storedRef.entry);
        }
    }

    /**
     * 安全尝试获取上传资源自带的最后修改时间（不支持时返回 0）。
     *
     * @param upload 上传文件
     * @return 毫秒时间戳或 0
     */
    private long safeLastModified(MultipartFile upload) {
        try {
            return upload.getResource().lastModified();
        } catch (Exception ignored) {
            return 0;
        }
    }
}
