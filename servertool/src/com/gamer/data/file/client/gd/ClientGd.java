package com.gamer.data.file.client.gd;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.Locale;
import java.util.function.Consumer;

import com.gamer.data.file.config.PathConfig;
import com.gamer.data.file.zip.ZipArchiveModule;

/**
 * 客户端 GD 同步：将本地 GD/data 整包覆盖到客户端 gddata.zip，并清理 LocalLow 旧 .gd。
 */
public final class ClientGd {

    private ClientGd() {}

    /**
     * 同步本地 GD 到客户端。
     *
     * @param progress 进度回调，可为 null
     * @return 同步结果摘要
     * @throws IOException 目录缺失、文件被占用或压缩失败
     */
    public static Result sync(Consumer<String> progress) throws IOException {
        File src = PathConfig.gdDataDir();
        File zip = PathConfig.clientGdZip();
        if (!src.isDirectory()) {
            throw new IOException("本地 GD 目录不存在：" + src.getAbsolutePath());
        }
        File zipDir = zip.getParentFile();
        if (zipDir != null && !zipDir.isDirectory()) {
            throw new IOException("客户端 zip 目录不存在：" + zipDir.getAbsolutePath());
        }
        if (zip.isFile()) {
            ensureWritable(zip, "客户端 zip");
        }

        report(progress, "正在打包本地 GD 到客户端 zip...");
        int packed = ZipArchiveModule.compressDirectory(src, zip, ZipArchiveModule.ZIP_CHARSET, null);

        report(progress, "正在清理 LocalLow 旧 GD...");
        int deleted = cleanLocalLow();
        return new Result(packed, deleted, zip);
    }

    /** 清理客户端 LocalLow 目录下旧的 .gd 缓存文件。 */
    private static int cleanLocalLow() throws IOException {
        File dir = PathConfig.clientLocalLowDataDir();
        if (!dir.isDirectory()) {
            return 0;
        }
        File[] files = dir.listFiles((d, name) -> name.toLowerCase(Locale.ROOT).endsWith(".gd"));
        if (files == null || files.length == 0) {
            return 0;
        }
        for (File f : files) {
            ensureWritable(f, "LocalLow/" + f.getName());
        }
        int deleted = 0;
        for (File f : files) {
            if (!f.delete()) {
                throw new IOException("无法删除 " + f.getName() + "，请关闭客户端后重试");
            }
            deleted++;
        }
        return deleted;
    }

    /** 预检文件是否被客户端占用。 */
    private static void ensureWritable(File file, String label) throws IOException {
        try (RandomAccessFile ignored = new RandomAccessFile(file, "rw")) {
            // 可读写，未被锁定
        } catch (IOException e) {
            throw new IOException(label + " 正在被占用，请关闭客户端后重试", e);
        }
    }

    /** 发送进度文案。 */
    private static void report(Consumer<String> progress, String msg) {
        if (progress != null) {
            progress.accept(msg);
        }
    }

    /** 同步结果。 */
    public static final class Result {
        /** 打包写入 zip 的文件数。 */
        public final int packed;
        /** 清理的 LocalLow 旧 .gd 文件数。 */
        public final int deleted;
        /** 目标 zip 文件。 */
        public final File zip;

        Result(int packed, int deleted, File zip) {
            this.packed = packed;
            this.deleted = deleted;
            this.zip = zip;
        }
    }
}
