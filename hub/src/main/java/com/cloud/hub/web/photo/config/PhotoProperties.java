package com.cloud.hub.web.photo.config;

import javax.annotation.PostConstruct;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import com.cloud.hub.storage.DataPathResolver;

/**
 * 家庭相册存储目录、缩略图规格与上传限额配置类（绑定 {@code photo-library.*}）。
 *
 * @author cloud
 */
@Component
@ConfigurationProperties(prefix = "photo-library")
public class PhotoProperties {

    /** 统一数据根路径解析器 */
    private final DataPathResolver paths;

    /** 相册元数据 SQLite 所在目录 */
    private String dataDir = "data/photos";
    /** 原图直存与历史归档根目录 */
    private String archiveDir = "data/photos/archives";
    /** 缩略图存储根目录 */
    private String thumbnailDir = "data/photos/thumbnails";
    /** 历史 ZIP 原图解压热缓存目录 */
    private String cacheDir = "data/photos/cache";
    /** 上传流式暂存目录 */
    private String stagingDir = "data/photos/staging";
    /** 解析无时区 EXIF 时间使用的默认时区 */
    private String defaultZone = "Asia/Shanghai";
    /** 热缓存最多保留的原图文件数 */
    private int cacheMaxFiles = 20;
    /** 缩略图最大宽度（像素） */
    private int thumbnailMaxWidth = 320;
    /** 缩略图最大高度（像素） */
    private int thumbnailMaxHeight = 320;
    /** 单次 HTTP 上传请求允许的最大文件数 */
    private int maxFilesPerRequest = 20;
    /** 历史分卷 ZIP 单包最大字节上限（默认 4 GB） */
    private long archiveMaxBytes = 4294967296L;
    /** 单张上传原图最大字节上限（默认 50 MB） */
    private long maxFileBytes = 52428800L;
    /** 单张原图允许的最大像素总数（默认 1 亿像素） */
    private long maxPixels = 100000000L;

    /**
     * 构造相册配置属性对象。
     *
     * @param paths 统一路径解析器
     */
    public PhotoProperties(DataPathResolver paths) {
        this.paths = paths;
    }

    /** @return 相册元数据目录路径 */
    public String getDataDir() { return dataDir; }
    /** @param value 相册元数据目录路径 */
    public void setDataDir(String value) { dataDir = value; }

    /** @return 原图归档目录路径 */
    public String getArchiveDir() { return archiveDir; }
    /** @param value 原图归档目录路径 */
    public void setArchiveDir(String value) { archiveDir = value; }

    /** @return 缩略图目录路径 */
    public String getThumbnailDir() { return thumbnailDir; }
    /** @param value 缩略图目录路径 */
    public void setThumbnailDir(String value) { thumbnailDir = value; }

    /** @return 热缓存目录路径 */
    public String getCacheDir() { return cacheDir; }
    /** @param value 热缓存目录路径 */
    public void setCacheDir(String value) { cacheDir = value; }

    /** @return 上传暂存目录路径 */
    public String getStagingDir() { return stagingDir; }
    /** @param value 上传暂存目录路径 */
    public void setStagingDir(String value) { stagingDir = value; }

    /** @return 默认时区标识 */
    public String getDefaultZone() { return defaultZone; }
    /** @param value 默认时区标识 */
    public void setDefaultZone(String value) { defaultZone = value; }

    /** @return 热缓存最多保留文件数 */
    public int getCacheMaxFiles() { return cacheMaxFiles; }
    /** @param value 热缓存最多保留文件数 */
    public void setCacheMaxFiles(int value) { cacheMaxFiles = value; }

    /** @return 缩略图最大宽度（像素） */
    public int getThumbnailMaxWidth() { return thumbnailMaxWidth; }
    /** @param value 缩略图最大宽度（像素） */
    public void setThumbnailMaxWidth(int value) { thumbnailMaxWidth = value; }

    /** @return 缩略图最大高度（像素） */
    public int getThumbnailMaxHeight() { return thumbnailMaxHeight; }
    /** @param value 缩略图最大高度（像素） */
    public void setThumbnailMaxHeight(int value) { thumbnailMaxHeight = value; }

    /** @return 单请求最大上传文件数 */
    public int getMaxFilesPerRequest() { return maxFilesPerRequest; }
    /** @param value 单请求最大上传文件数 */
    public void setMaxFilesPerRequest(int value) { maxFilesPerRequest = value; }

    /** @return 历史 ZIP 单包字节上限 */
    public long getArchiveMaxBytes() { return archiveMaxBytes; }
    /** @param value 历史 ZIP 单包字节上限 */
    public void setArchiveMaxBytes(long value) { archiveMaxBytes = value; }

    /** @return 单张上传原图最大字节上限 */
    public long getMaxFileBytes() { return maxFileBytes; }
    /** @param value 单张上传原图最大字节上限 */
    public void setMaxFileBytes(long value) { maxFileBytes = value; }

    /** @return 单张原图最大像素总数 */
    public long getMaxPixels() { return maxPixels; }
    /** @param value 单张原图最大像素总数 */
    public void setMaxPixels(long value) { maxPixels = value; }

    /**
     * 容器初始化后将所有相对目录路径统一解析为基于仓库根的绝对路径。
     */
    @PostConstruct
    public void normalizePaths() {
        dataDir = paths.resolve(dataDir).toString();
        archiveDir = paths.resolve(archiveDir).toString();
        thumbnailDir = paths.resolve(thumbnailDir).toString();
        cacheDir = paths.resolve(cacheDir).toString();
        stagingDir = paths.resolve(stagingDir).toString();
    }
}
