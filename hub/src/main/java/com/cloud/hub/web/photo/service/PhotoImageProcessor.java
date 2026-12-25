package com.cloud.hub.web.photo.service;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.Iterator;
import java.util.Locale;
import java.util.TimeZone;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import com.cloud.hub.web.photo.model.PhotoException;
import com.drew.imaging.ImageMetadataReader;
import com.drew.metadata.Metadata;
import com.drew.metadata.exif.ExifIFD0Directory;
import com.drew.metadata.exif.ExifSubIFDDirectory;

/**
 * 相册图片解码、EXIF 解析、方向校正、缩略图渲染与校验和处理器。
 * <p>
 * 负责无状态的图像与元数据变换，使 {@link PhotoService} 聚焦业务鉴权与持久化编排。
 *
 * @author cloud
 */
final class PhotoImageProcessor {

    /** 流式拷贝与摘要计算缓冲区字节大小 */
    private static final int IO_BUFFER_BYTES = 8192;
    /** 归档目录按年月分组的格式器 */
    private static final DateTimeFormatter ARCHIVE_MONTH_FORMAT = DateTimeFormatter.ofPattern("yyyy/MM");

    /**
     * 解码并校验上传图片格式及像素上限（支持 JPEG / PNG / WebP）。
     *
     * @param file      暂存图片路径
     * @param maxPixels 允许的最大像素总数
     * @return 解码后的图像对象及格式信息
     * @throws IOException 读取文件失败时抛出
     */
    ImageData readImage(Path file, long maxPixels) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(file.toFile())) {
            Iterator<ImageReader> it = ImageIO.getImageReaders(in);
            if (!it.hasNext()) {
                throw new PhotoException(400, "不是支持的图片格式");
            }
            ImageReader reader = it.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                boolean jpeg = "jpeg".equals(format) || "jpg".equals(format);
                boolean png = "png".equals(format);
                boolean webp = "webp".equals(format);
                if (!jpeg && !png && !webp) {
                    throw new PhotoException(400, "当前仅支持 JPEG、PNG、WebP");
                }
                reader.setInput(in, true, true);
                int width = reader.getWidth(0);
                int height = reader.getHeight(0);
                if ((long) width * height > maxPixels) {
                    throw new PhotoException(400, "图片像素超过限制");
                }
                BufferedImage image = reader.read(0);
                return new ImageData(image, jpeg ? "jpg" : png ? "png" : "webp",
                        jpeg ? "image/jpeg" : png ? "image/png" : "image/webp");
            } finally {
                reader.dispose();
            }
        }
    }

    /**
     * 安全读取图片 EXIF 元数据；若损坏或无 EXIF 则回退为空元数据。
     *
     * @param file 图片文件路径
     * @return 解析后的元数据对象
     */
    Metadata readMetadata(Path file) {
        try {
            return ImageMetadataReader.readMetadata(file.toFile());
        } catch (Exception e) {
            return new Metadata();
        }
    }

    /**
     * 根据 EXIF 朝向标签旋转/镜像图片，并复核校正后的像素上限。
     *
     * @param image     原始解码图像
     * @param metadata  图片元数据
     * @param maxPixels 允许的最大像素总数
     * @return 朝向校正后的图像
     */
    BufferedImage orientAndValidate(BufferedImage image, Metadata metadata, long maxPixels) {
        int orientation = extractOrientation(metadata);
        BufferedImage oriented = orient(image, orientation);
        long pixels = (long) oriented.getWidth() * oriented.getHeight();
        if (pixels > maxPixels) {
            throw new PhotoException(400, "图片像素超过限制");
        }
        return oriented;
    }

    /**
     * 提取图片拍摄时间（依次回退：EXIF 原始时间 -> EXIF 数字化时间 -> EXIF 修改时间 -> 文件时间 -> 上传时间）。
     *
     * @param metadata    图片元数据
     * @param fileTime    文件最后修改时间（毫秒，<=0 表示无效）
     * @param defaultZone 默认时区标识（如 Asia/Shanghai）
     * @return 拍摄时间信息
     */
    Capture extractCapture(Metadata metadata, long fileTime, String defaultZone) {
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
        if (date == null && fileTime > 0) {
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
     * 按等比缩放生成白底 JPEG 缩略图。
     *
     * @param src       朝向已校正的原图
     * @param target    缩略图目标路径
     * @param maxWidth  最大宽度（像素）
     * @param maxHeight 最大高度（像素）
     * @throws IOException 写入缩略图失败时抛出
     */
    void writeThumbnail(BufferedImage src, Path target, int maxWidth, int maxHeight) throws IOException {
        double scale = Math.min(1d, Math.min((double) maxWidth / src.getWidth(),
                (double) maxHeight / src.getHeight()));
        int w = Math.max(1, (int) Math.round(src.getWidth() * scale));
        int h = Math.max(1, (int) Math.round(src.getHeight() * scale));
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        // PNG/WebP 透明通道转 JPEG 前需填充白底，防止出现黑底失真
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, w, h);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        if (!ImageIO.write(out, "jpg", target.toFile())) {
            throw new IOException("无法生成缩略图");
        }
    }

    /**
     * 带上限保护的流式拷贝，防止恶意超大流撑爆磁盘。
     *
     * @param in       输入流
     * @param out      输出流
     * @param maxBytes 允许写入的最大字节数
     * @throws IOException 读写失败或超限时抛出
     */
    void copyLimited(InputStream in, OutputStream out, long maxBytes) throws IOException {
        byte[] buffer = new byte[IO_BUFFER_BYTES];
        long total = 0;
        for (int read; (read = in.read(buffer)) >= 0;) {
            total += read;
            if (total > maxBytes) {
                throw new PhotoException(413, "文件超过大小限制");
            }
            out.write(buffer, 0, read);
        }
    }

    /**
     * 计算文件内容的 SHA-256 十六进制摘要。
     *
     * @param file 目标文件路径
     * @return 小写 64 位十六进制哈希值
     * @throws Exception 读取文件或获取摘要算法失败时抛出
     */
    String sha256(Path file) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[IO_BUFFER_BYTES];
            for (int read; (read = in.read(buffer)) >= 0;) {
                digest.update(buffer, 0, read);
            }
        }
        StringBuilder sb = new StringBuilder();
        for (byte b : digest.digest()) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    private int extractOrientation(Metadata metadata) {
        ExifIFD0Directory dir = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
        if (dir == null) {
            return 1;
        }
        Integer value = dir.getInteger(ExifIFD0Directory.TAG_ORIENTATION);
        return value == null ? 1 : value;
    }

    private BufferedImage orient(BufferedImage src, int orientation) {
        if (orientation < 2 || orientation > 8) {
            return src;
        }
        int w = src.getWidth();
        int h = src.getHeight();
        boolean swap = orientation >= 5 && orientation <= 8;
        BufferedImage out = new BufferedImage(swap ? h : w, swap ? w : h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(src, buildTransform(orientation, w, h), null);
        g.dispose();
        return out;
    }

    private AffineTransform buildTransform(int orientation, int w, int h) {
        AffineTransform t = new AffineTransform();
        switch (orientation) {
            case 2:
                t.translate(w, 0);
                t.scale(-1, 1);
                break;
            case 3:
                t.translate(w, h);
                t.rotate(Math.PI);
                break;
            case 4:
                t.translate(0, h);
                t.scale(1, -1);
                break;
            case 5:
                t.rotate(Math.PI / 2);
                t.scale(1, -1);
                break;
            case 6:
                t.translate(h, 0);
                t.rotate(Math.PI / 2);
                break;
            case 7:
                t.translate(h, w);
                t.rotate(Math.PI / 2);
                t.scale(-1, 1);
                break;
            case 8:
                t.translate(0, w);
                t.rotate(-Math.PI / 2);
                break;
            default:
                break;
        }
        return t;
    }

    /**
     * 解码后的图像数据与格式元数据。
     */
    static final class ImageData {
        /** 内存图像对象 */
        final BufferedImage image;
        /** 规范扩展名（jpg / png / webp） */
        final String extension;
        /** HTTP MIME 类型 */
        final String mediaType;

        ImageData(BufferedImage image, String extension, String mediaType) {
            this.image = image;
            this.extension = extension;
            this.mediaType = mediaType;
        }
    }

    /**
     * 图片拍摄时间及来源追踪信息。
     */
    static final class Capture {
        /** 拍摄时间戳（毫秒） */
        final long time;
        /** 时间来源枚举标识（EXIF_ORIGINAL / FILE_TIME / UPLOAD_TIME 等） */
        final String source;
        /** 原始 EXIF 时间文本（可能为空） */
        final String raw;
        /** 用于归档年月路径划分的时区标识 */
        private final String defaultZone;

        Capture(long time, String source, String raw, String defaultZone) {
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
        String path() {
            return ARCHIVE_MONTH_FORMAT.format(Instant.ofEpochMilli(time).atZone(ZoneId.of(defaultZone)));
        }
    }
}
