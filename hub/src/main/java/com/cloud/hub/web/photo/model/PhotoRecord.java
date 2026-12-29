package com.cloud.hub.web.photo.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 家庭相册单张照片元数据实体。
 * <p>
 * 对应 {@code photos.sqlite} 中的 {@code photo} 表记录，并提供对外安全视图映射（不暴露服务器物理路径）。
 *
 * @author cloud
 */
public class PhotoRecord {

    /** 照片自增主键 ID */
    public long id;
    /** 上传者用户 ID */
    public long ownerUserId;
    /** 拍摄时间戳（毫秒） */
    public long capturedAt;
    /** 上传入库时间戳（毫秒） */
    public long uploadedAt;
    /** 原始文件字节大小 */
    public long originalSize;
    /** 朝向校正后的原图逻辑宽度（像素） */
    public int width;
    /** 朝向校正后的原图逻辑高度（像素） */
    public int height;
    /** 面向用户展示的照片名称 */
    public String displayName;
    /** 清洗后的原始上传文件名 */
    public String originalName;
    /** 上传者用户名 */
    public String ownerUsername;
    /** 拍摄时间来源枚举（EXIF_ORIGINAL / FILE_TIME / UPLOAD_TIME 等） */
    public String capturedAtSource;
    /** 原始 EXIF 时间文本（无 EXIF 时为空） */
    public String capturedAtRaw;
    /** HTTP MIME 类型（image/jpeg / image/png / image/webp） */
    public String mediaType;
    /** 规范文件扩展名（jpg / png / webp） */
    public String extension;
    /** 文件内容小写 SHA-256 摘要（用于去重与 ETag 缓存） */
    public String checksum;
    /** 相对归档根目录的原图路径或历史 ZIP 路径 */
    public String archivePath;
    /** 历史 ZIP 内部条目路径（直存原图时为空字符串） */
    public String archiveEntry;
    /** 相对缩略图根目录的 JPEG 缩略图路径 */
    public String thumbnailPath;
    /** 记录状态（ACTIVE 有效 / DELETED 已删除） */
    public String status;

    /**
     * 构造返回给前端展示的安全视图字典（屏蔽底层磁盘归档路径与哈希细节）。
     *
     * @return 前端可直接消费的照片视图字典
     */
    public Map<String, Object> publicView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("id", id);
        view.put("displayName", displayName);
        view.put("originalName", originalName);
        view.put("ownerUsername", ownerUsername);
        view.put("capturedAt", capturedAt);
        view.put("capturedAtSource", capturedAtSource);
        view.put("uploadedAt", uploadedAt);
        view.put("mediaType", mediaType);
        view.put("width", width);
        view.put("height", height);
        view.put("originalSize", originalSize);
        view.put("thumbnailUrl", "/api/photos/" + id + "/thumbnail");
        view.put("originalUrl", "/api/photos/" + id + "/original");
        return view;
    }
}
