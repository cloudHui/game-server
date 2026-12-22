package com.gamer.data.util;

import java.util.Locale;

/** 各工具共用的资源释放与文件大小展示。 */
public final class IoUtils {

    private IoUtils() {}

    /**
     * 按传入顺序释放资源。某个资源关闭失败时继续关闭其余资源。
     *
     * @param resources 可为空元素的资源列表
     */
    public static void closeQuietly(AutoCloseable... resources) {
        for (AutoCloseable resource : resources) {
            try {
                if (resource != null) {
                    resource.close();
                }
            } catch (Exception ignored) {
                // 清理失败不能遮住原始异常，也不能阻止后续资源释放。
            }
        }
    }

    /**
     * 使用 B、KB、MB、GB 展示大小，KB 以上保留一位小数。
     *
     * @param bytes 字节数
     * @return 不随系统语言变化的大小文案
     */
    public static String formatFileSize(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        }
        double size = bytes / 1024.0;
        String unit = "KB";
        if (size >= 1024) {
            size /= 1024;
            unit = "MB";
        }
        if (size >= 1024) {
            size /= 1024;
            unit = "GB";
        }
        return String.format(Locale.ROOT, "%.1f %s", size, unit);
    }
}
