package com.cloud.hub.web.photo.image;

import java.nio.file.Path;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.TimeZone;

import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.drew.metadata.exif.ExifSubIFDDirectory;

/**
 * 相册图片 EXIF 元数据读取与拍摄时间提取器。
 * <p>
 * 独立负责 EXIF 朝向编号、拍摄时间优先级回退与年月归档路径格式化，
 * 与像素解码/缩放渲染职责清晰解耦。
 *
 * @author cloud
 */
public final class PhotoExifReader {

    /** 归档目录按年月划分的格式器（如 {@code 2026/12}） */
    private static final DateTimeFormatter ARCHIVE_MONTH_FORMAT = DateTimeFormatter.ofPattern("yyyy/MM");
    /** 客户端上报文件时间的合理下界（1990-01-01T00:00:00Z） */
    private static final long MIN_REASONABLE_TIME_MS = 631152000000L;
    /** 允许超出当前服务器时钟的最大容忍偏移（1 天，兼容跨时区设备） */
    private static final long MAX_FUTURE_DRIFT_MS = 86400000L;

    /**
     * 安全读取图片 EXIF 元数据；若文件无 EXIF 或数据块损坏则回退为空元数据。
     *
     * @param file 图片文件路径
     * @return 解析后的元数据对象
     */
    public Metadata readMetadata(Path file) {
        try {
            return ImageMetadataReader.readMetadata(file.toFile());
        } catch (Exception e) {
            return new Metadata();
        }
    }

    /**
     * 从 EXIF IFD0 目录提取朝向枚举值（1~8，缺失默认返回 1 表示正常朝向）。
     *
     * @param metadata 图片元数据
     * @return EXIF Orientation 编号
     */
    public int extractOrientation(Metadata metadata) {
        ExifIFD0Directory dir = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
        if (dir == null) {
            return 1;
        }
        Integer value = dir.getInteger(ExifIFD0Directory.TAG_ORIENTATION);
        return value == null ? 1 : value;
    }

    /**
     * 提取图片拍摄时间（依次回退：EXIF 原始时间 -> EXIF 数字化时间 -> EXIF 修改时间 -> 客户端/文件时间 -> 上传时间）。
     *
     * @param metadata    图片元数据
     * @param fileTime    客户端或文件最后修改时间（毫秒，<=0 表示无效）
     * @param defaultZone 默认时区标识（如 {@code Asia/Shanghai}）
     * @return 拍摄时间追踪信息
     */
    public Capture extractCapture(Metadata metadata, long fileTime, String defaultZone) {
        TimeZone timeZone = TimeZone.getTimeZone(defaultZone);
        ExifSubIFDDirectory subIfd = metadata.getFirstDirectoryOfType(ExifSubIFDDirectory.class);
        Date date = null;
        String source = null;
        String raw = null;
        if (subIfd != null) {
            date = subIfd.getDateOriginal(timeZone);
            if (date != null) {
                source = "EXIF_ORIGINAL";
                raw = subIfd.getString(ExifSubIFDDirectory.TAG_DATETIME_ORIGINAL);
            } else {
                date = subIfd.getDateDigitized(timeZone);
                if (date != null) {
                    source = "EXIF_DIGITIZED";
                    raw = subIfd.getString(ExifSubIFDDirectory.TAG_DATETIME_DIGITIZED);
                }
            }
        }
        if (date == null) {
            ExifIFD0Directory ifd0 = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
            if (ifd0 != null) {
                date = ifd0.getDate(ExifIFD0Directory.TAG_DATETIME, timeZone);
                if (date != null) {
                    source = "EXIF_MODIFIED";
                    raw = ifd0.getString(ExifIFD0Directory.TAG_DATETIME);
                }
            }
        }
        if (date == null && isReasonableTimestamp(fileTime)) {
            date = new Date(fileTime);
            source = "FILE_TIME";
        }
        if (date == null) {
            date = new Date();
            source = "UPLOAD_TIME";
        }
        return new Capture(date.getTime(), source, raw, defaultZone);
    }

    /**
     * 校验时间戳是否处于合理年份区间，防止脏时间戳破坏时间线顺序。
     *
     * @param timestampMs 毫秒时间戳
     * @return true 表示时间戳可信
     */
    private boolean isReasonableTimestamp(long timestampMs) {
        long maxTime = System.currentTimeMillis() + MAX_FUTURE_DRIFT_MS;
        return timestampMs >= MIN_REASONABLE_TIME_MS && timestampMs <= maxTime;
    }

    /**
     * 图片拍摄时间及来源追踪值对象。
     */
    public static final class Capture {
        /** 拍摄时间戳（毫秒） */
        public final long time;
        /** 时间来源枚举（EXIF_ORIGINAL / FILE_TIME / UPLOAD_TIME 等） */
        public final String source;
        /** 原始 EXIF 时间文本（可能为空） */
        public final String raw;
        /** 归档年月目录划分使用的时区标识 */
        private final String defaultZone;

        /**
         * 构造拍摄时间追踪信息。
         *
         * @param time        拍摄时间戳（毫秒）
         * @param source      时间来源标识
         * @param raw         原始 EXIF 时间文本
         * @param defaultZone 时区标识
         */
        public Capture(long time, String source, String raw, String defaultZone) {
            this.time = time;
            this.source = source;
            this.raw = raw;
            this.defaultZone = defaultZone;
        }

        /**
         * 生成按年月划分的相对目录路径（形如 {@code 2026/12}）。
         *
         * @return 年月相对路径
         */
        public String monthPath() {
            return ARCHIVE_MONTH_FORMAT.format(Instant.ofEpochMilli(time).atZone(ZoneId.of(defaultZone)));
        }
    }
}
