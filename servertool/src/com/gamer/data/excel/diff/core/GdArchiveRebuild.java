package com.gamer.data.excel.diff.core;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;

import com.gamer.data.gdg.generate.XlsxGdParallelProcessor;
import com.gamer.data.gdg.progress.GdProgressContext;
import com.gamer.data.gdg.util.GdPathUtil;
import com.gamer.data.read.GdData;
import com.gamer.data.read.GdFileReader;
import com.gamer.data.read.GdHeader;

/**
 * 从上层原表重建列名与类型数量不一致的归档 GD。
 */
public final class GdArchiveRebuild {
    private GdArchiveRebuild() {}

    /**
     * 仅将已存在且表头列名与类型数量不一致的归档列为候选。
     */
    public static boolean needsRebuild(File archiveDir, String sheetName) throws IOException {
        return hasColumnCountMismatch(resolveArchive(archiveDir, sheetName));
    }

    private static boolean hasColumnCountMismatch(Path archive) throws IOException {
        if (!Files.isRegularFile(archive, LinkOption.NOFOLLOW_LINKS)) {
            return false;
        }
        GdHeader header = GdFileReader.readHeaderForDiff(archive.toFile());
        return header.columnNames.size() != header.columnTypes.size();
    }

    /**
     * 在归档所在文件系统中生成并验证单个页签，再原子替换旧归档。
     */
    public static void rebuild(File sourceExcel, File archiveDir, String sheetName, GdProgressContext progress)
        throws IOException {
        Path archive = resolveArchive(archiveDir, sheetName);
        Path staging = Files.createTempDirectory(archive.getParent(), ".gd-rebuild-");
        Path generated = GdPathUtil.currGdFile(staging.toFile(), sheetName).toPath();
        try {
            if (!XlsxGdParallelProcessor.process(sourceExcel, Collections.singletonList(sheetName), progress,
                new AtomicBoolean(false), null, staging.toFile()).isSuccess()) {
                throw new IOException("上层原表生成失败，旧归档未替换");
            }
            GdData data = GdFileReader.readGdFile(generated.toFile());
            if (data.getRowCount() != data.header.rows) {
                throw new IOException("新 GD 的实际行数与表头不一致，旧归档未替换");
            }
            if (!hasColumnCountMismatch(archive)) {
                throw new IOException("归档已变化，请重新检查：" + archive);
            }
            Files.move(generated, archive, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            try {
                Files.deleteIfExists(generated);
                Files.deleteIfExists(GdPathUtil.currGdTempFile(staging.toFile(), sheetName).toPath());
                Files.deleteIfExists(staging);
            } catch (IOException cleanupError) {
                progress.logError("无法清理重建临时目录 " + staging + "：" + cleanupError.getMessage());
            }
        }
    }

    private static Path resolveArchive(File archiveDir, String sheetName) throws IOException {
        Path root = archiveDir.toPath().toRealPath();
        Path archive = GdPathUtil.archiveGdFile(root.toFile(), sheetName).toPath().normalize();
        if (!root.equals(archive.getParent()) || !archive.getFileName().toString().equals(sheetName + ".gd")) {
            throw new IOException("页签无法映射到归档文件：" + sheetName);
        }
        return archive;
    }
}
