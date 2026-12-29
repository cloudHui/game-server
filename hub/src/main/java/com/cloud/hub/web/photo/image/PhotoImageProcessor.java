package com.cloud.hub.web.photo.image;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Iterator;
import java.util.Locale;

import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import com.cloud.hub.web.photo.model.PhotoException;

/**
 * 相册图像格式校验、子采样解码、朝向校正与缩略图渲染器。
 * <p>
 * 针对超高像素原图采用 {@link ImageReadParam#setSourceSubsampling} 降采样解码，
 * 峰值堆内存占用降低 ~99% 且不改动原图字节。EXIF 解析已拆分至 {@link PhotoExifReader}。
 *
 * @author cloud
 */
public final class PhotoImageProcessor {

    /** 子采样解码时保留的缩略图边长倍率（2 倍源图再双三次缩放，兼顾清晰度与低内存） */
    private static final int SUBSAMPLE_QUALITY_FACTOR = 2;

    /**
     * 校验上传图片格式及原图像素上限，并按缩略图目标尺寸做安全子采样解码。
     *
     * @param file            暂存图片路径
     * @param maxPixels       允许的原图最大像素总数
     * @param targetMaxWidth  缩略图目标最大宽度（像素）
     * @param targetMaxHeight 缩略图目标最大高度（像素）
     * @return 原图真实尺寸、格式元数据与用于生成缩略图的解码图像
     * @throws IOException 读取或解码失败时抛出
     */
    public ImageData readForThumbnail(Path file, long maxPixels, int targetMaxWidth, int targetMaxHeight)
            throws IOException {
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
                int origWidth = reader.getWidth(0);
                int origHeight = reader.getHeight(0);
                if (origWidth <= 0 || origHeight <= 0) {
                    throw new PhotoException(400, "图片尺寸无效");
                }
                if ((long) origWidth * origHeight > maxPixels) {
                    throw new PhotoException(400, "图片像素超过限制");
                }
                BufferedImage sampled = decodeWithSubsampling(reader, origWidth, origHeight,
                        targetMaxWidth, targetMaxHeight);
                return new ImageData(sampled, origWidth, origHeight,
                        jpeg ? "jpg" : png ? "png" : "webp",
                        jpeg ? "image/jpeg" : png ? "image/png" : "image/webp");
            } finally {
                reader.dispose();
            }
        }
    }

    /**
     * 根据 EXIF 朝向编号旋转/镜像缩略源图，并返回旋转校正后的原图逻辑宽高。
     *
     * @param imageData   解码图像与原图尺寸
     * @param orientation EXIF 朝向编号（1~8）
     * @param maxPixels   允许的最大像素总数
     * @return 朝向校正后的缩略源图与逻辑宽高
     */
    public OrientedImage orientAndValidate(ImageData imageData, int orientation, long maxPixels) {
        boolean swapAxes = orientation >= 5 && orientation <= 8;
        int displayWidth = swapAxes ? imageData.origHeight : imageData.origWidth;
        int displayHeight = swapAxes ? imageData.origWidth : imageData.origHeight;
        if ((long) displayWidth * displayHeight > maxPixels) {
            throw new PhotoException(400, "图片像素超过限制");
        }
        return new OrientedImage(orient(imageData.image, orientation), displayWidth, displayHeight);
    }

    /**
     * 按等比缩放生成白底 JPEG 缩略图（PNG/WebP 透明通道自动铺白底防发黑）。
     *
     * @param src       朝向已摆正的缩略源图
     * @param target    缩略图输出文件路径
     * @param maxWidth  最大宽度（像素）
     * @param maxHeight 最大高度（像素）
     * @throws IOException 写入缩略图失败时抛出
     */
    public void writeThumbnail(BufferedImage src, Path target, int maxWidth, int maxHeight) throws IOException {
        double scale = Math.min(1d, Math.min((double) maxWidth / src.getWidth(),
                (double) maxHeight / src.getHeight()));
        int width = Math.max(1, (int) Math.round(src.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(src.getHeight() * scale));
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, width, height);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
        g.drawImage(src, 0, 0, width, height, null);
        g.dispose();
        if (!ImageIO.write(out, "jpg", target.toFile())) {
            throw new IOException("无法生成缩略图");
        }
    }

    /**
     * 计算子采样步长并解码图像；底层插件不支持子采样时自动回退整图读取。
     *
     * @param reader          图像解码器
     * @param origWidth       原图宽度
     * @param origHeight      原图高度
     * @param targetMaxWidth  目标最大宽
     * @param targetMaxHeight 目标最大高
     * @return 解码后的图像
     * @throws IOException 解码失败时抛出
     */
    private BufferedImage decodeWithSubsampling(ImageReader reader, int origWidth, int origHeight,
                                                int targetMaxWidth, int targetMaxHeight) throws IOException {
        int desiredW = Math.max(1, targetMaxWidth * SUBSAMPLE_QUALITY_FACTOR);
        int desiredH = Math.max(1, targetMaxHeight * SUBSAMPLE_QUALITY_FACTOR);
        int step = Math.max(1, Math.min(Math.max(1, origWidth / desiredW), Math.max(1, origHeight / desiredH)));
        if (step <= 1) {
            return reader.read(0);
        }
        try {
            ImageReadParam param = reader.getDefaultReadParam();
            param.setSourceSubsampling(step, step, 0, 0);
            BufferedImage sampled = reader.read(0, param);
            if (sampled != null) {
                return sampled;
            }
        } catch (UnsupportedOperationException | IllegalArgumentException ignored) {
            // 某些第三方 ImageIO 插件不支持子采样时，安全回退为标准整图读取
        }
        return reader.read(0);
    }

    /**
     * 按 EXIF 朝向编号对图像执行旋转或镜像变换。
     *
     * @param src         原始图像
     * @param orientation EXIF 朝向编号（1~8）
     * @return 校正方向后的图像
     */
    private BufferedImage orient(BufferedImage src, int orientation) {
        if (orientation < 2 || orientation > 8) {
            return src;
        }
        int width = src.getWidth();
        int height = src.getHeight();
        boolean swapAxes = orientation >= 5 && orientation <= 8;
        BufferedImage out = new BufferedImage(swapAxes ? height : width, swapAxes ? width : height,
                BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        g.drawImage(src, buildTransform(orientation, width, height), null);
        g.dispose();
        return out;
    }

    /**
     * 根据 EXIF 朝向编号构造 2D 仿射变换矩阵。
     *
     * @param orientation EXIF 朝向编号（2~8）
     * @param width       原图宽度
     * @param height      原图高度
     * @return 仿射变换矩阵
     */
    private AffineTransform buildTransform(int orientation, int width, int height) {
        AffineTransform t = new AffineTransform();
        switch (orientation) {
            case 2: t.translate(width, 0); t.scale(-1, 1); break;
            case 3: t.translate(width, height); t.rotate(Math.PI); break;
            case 4: t.translate(0, height); t.scale(1, -1); break;
            case 5: t.rotate(Math.PI / 2); t.scale(1, -1); break;
            case 6: t.translate(height, 0); t.rotate(Math.PI / 2); break;
            case 7: t.translate(height, width); t.rotate(Math.PI / 2); t.scale(-1, 1); break;
            case 8: t.translate(0, width); t.rotate(-Math.PI / 2); break;
            default: break;
        }
        return t;
    }

    /**
     * 解码后的缩略源图像、原图真实尺寸及格式元数据。
     */
    public static final class ImageData {
        /** 用于生成缩略图的内存图像 */
        public final BufferedImage image;
        /** 原图未旋转前的真实像素宽度 */
        public final int origWidth;
        /** 原图未旋转前的真实像素高度 */
        public final int origHeight;
        /** 规范扩展名（jpg / png / webp） */
        public final String extension;
        /** HTTP MIME 类型 */
        public final String mediaType;

        ImageData(BufferedImage image, int origWidth, int origHeight, String extension, String mediaType) {
            this.image = image;
            this.origWidth = origWidth;
            this.origHeight = origHeight;
            this.extension = extension;
            this.mediaType = mediaType;
        }
    }

    /**
     * 朝向校正后的缩略源图与原图逻辑显示宽高。
     */
    public static final class OrientedImage {
        /** 朝向已摆正的缩略源图 */
        public final BufferedImage image;
        /** 校正方向后的原图逻辑宽度 */
        public final int width;
        /** 校正方向后的原图逻辑高度 */
        public final int height;

        OrientedImage(BufferedImage image, int width, int height) {
            this.image = image;
            this.width = width;
            this.height = height;
        }
    }
}
