package com.cloud.hub.web.photo.support;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import com.cloud.hub.web.photo.model.PhotoException;

/**
 * 相册文件 I/O、哈希计算、目录检查与文件名清洗公共工具。
 * <p>
 * 集中收敛原本分散在 {@code PhotoService} 与 {@code PhotoImageProcessor} 中的基础文件操作，
 * 避免重复实现流式限额拷贝、SHA-256 计算、暂存清理与名称安全校验。
 *
 * @author cloud
 */
public final class PhotoFileSupport {

    /** 流式拷贝与 SHA-256 摘要计算的缓冲区大小（16 KB） */
    private static final int IO_BUFFER_BYTES = 16384;
    /** 允许的原始文件名最大长度 */
    private static final int MAX_ORIGINAL_NAME_LEN = 255;
    /** 允许的展示名称最大长度 */
    private static final int MAX_DISPLAY_NAME_LEN = 100;

    /** 工具类禁止实例化 */
    private PhotoFileSupport() {
    }

    /**
     * 确保目标目录存在且当前进程具备写入权限。
     *
     * @param dirPath 目录配置路径
     * @return 规范化后的绝对目录路径
     * @throws IOException 创建目录失败或目录不可写时抛出
     */
    public static Path ensureWritableDir(String dirPath) throws IOException {
        Path dir = Paths.get(dirPath).toAbsolutePath().normalize();
        Files.createDirectories(dir);
        if (!Files.isWritable(dir)) {
            throw new IOException("目录不可写: " + dir);
        }
        return dir;
    }

    /**
     * 单遍流式拷贝上传数据并同步计算小写 SHA-256 摘要（带最大字节数熔断保护）。
     *
     * @param in       输入流
     * @param out      输出流
     * @param maxBytes 允许写入的最大字节数
     * @return 写入字节总数与 SHA-256 摘要
     * @throws IOException 读写失败或超过字节上限时抛出
     */
    public static CopyHashResult copyLimitedAndHash(InputStream in, OutputStream out, long maxBytes)
            throws IOException {
        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("当前运行环境缺少 SHA-256 算法", e);
        }
        byte[] buffer = new byte[IO_BUFFER_BYTES];
        long totalBytes = 0;
        for (int read; (read = in.read(buffer)) >= 0;) {
            totalBytes += read;
            if (totalBytes > maxBytes) {
                throw new PhotoException(413, "文件超过大小限制");
            }
            out.write(buffer, 0, read);
            digest.update(buffer, 0, read);
        }
        return new CopyHashResult(totalBytes, toHex(digest.digest()));
    }

    /**
     * 清理暂存目录中上次异常退出遗留的 {@code upload-*.tmp} 孤儿临时文件。
     *
     * @param stagingDir 暂存目录路径
     * @return 本次实际清理掉的残留文件数量
     */
    public static int cleanupStagingOrphans(Path stagingDir) {
        int cleaned = 0;
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(stagingDir, "upload-*.tmp")) {
            for (Path orphan : stream) {
                if (Files.deleteIfExists(orphan)) {
                    cleaned++;
                }
            }
        } catch (IOException ignored) {
        }
        return cleaned;
    }

    /**
     * 静默删除单个文件（忽略空路径、文件不存在或瞬时删除异常）。
     *
     * @param path 待删除文件路径
     */
    public static void deleteQuietly(Path path) {
        if (path == null) {
            return;
        }
        try {
            Files.deleteIfExists(path);
        } catch (IOException ignored) {
        }
    }

    /**
     * 清洗上传原始文件名：剥离目录路径并截断至 255 字符以内。
     *
     * @param rawName 原始文件名
     * @return 安全的纯文件名
     */
    public static String safeOriginalName(String rawName) {
        String name = rawName == null ? "photo" : rawName.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1).trim();
        if (name.isEmpty()) {
            return "photo";
        }
        return name.length() > MAX_ORIGINAL_NAME_LEN
                ? name.substring(name.length() - MAX_ORIGINAL_NAME_LEN) : name;
    }

    /**
     * 从清洗后的原始文件名推导去除扩展名后的默认展示名称。
     *
     * @param originalName 原始文件名
     * @return 合法展示名称
     */
    public static String defaultDisplayName(String originalName) {
        int dot = originalName.lastIndexOf('.');
        return cleanDisplayName(dot > 0 ? originalName.substring(0, dot) : originalName);
    }

    /**
     * 清洗并校验照片显示名称（剔除不可见控制字符，长度必须为 1~100）。
     *
     * @param rawName 待校验名称
     * @return 清洗后的合法名称
     */
    public static String cleanDisplayName(String rawName) {
        if (rawName == null) {
            throw new PhotoException(400, "名称不能为空");
        }
        String value = rawName.replaceAll("[\\p{Cntrl}]", "").trim();
        if (value.isEmpty() || value.length() > MAX_DISPLAY_NAME_LEN) {
            throw new PhotoException(400, "名称长度需为 1-100 个字符");
        }
        return value;
    }

    /**
     * 将字节摘要转换为小写十六进制字符串。
     *
     * @param bytes 原始摘要字节数组
     * @return 小写十六进制文本
     */
    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            sb.append(String.format("%02x", b));
        }
        return sb.toString();
    }

    /**
     * 单遍流式拷贝与 SHA-256 哈希计算结果。
     */
    public static final class CopyHashResult {
        /** 实际写入字节大小 */
        public final long size;
        /** 文件内容小写 SHA-256 哈希值 */
        public final String sha256;

        /**
         * 构造拷贝与哈希结果。
         *
         * @param size   字节数
         * @param sha256 小写 SHA-256 摘要
         */
        public CopyHashResult(long size, String sha256) {
            this.size = size;
            this.sha256 = sha256;
        }
    }
}
