package com.cloud.hub.storage.backup;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.cloud.hub.common.annotation.Log;
import com.cloud.hub.common.annotation.RequiresAdmin;
import com.cloud.hub.common.enums.BusinessType;

/**
 * Hub 全站 SQLite 数据备份管理后台控制器。
 * <p>
 * 统一通过 {@link RequiresAdmin} 实施管理员鉴权，提供备份列表查看、一键在线快照、
 * ZIP 附件下载与历史归档清理接口。
 *
 * @author cloud
 */
@RestController
@RequestMapping("/api/admin/backups")
@RequiresAdmin
public class BackupAdminController {

    /** SQLite 在线备份服务 */
    private final SqliteBackupService backupService;

    /**
     * 构造数据备份管理控制器。
     *
     * @param backupService SQLite 备份服务
     */
    public BackupAdminController(SqliteBackupService backupService) {
        this.backupService = backupService;
    }

    /**
     * 查询备份目录配置、总占用与历史归档列表。
     *
     * @return 备份概览字典
     * @throws Exception 读取目录失败时抛出
     */
    @GetMapping
    public Map<String, Object> list() throws Exception {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("code", 0);
        out.put("data", backupService.overview());
        return out;
    }

    /**
     * 立即触发一次全站 SQLite 在线快照打包。
     *
     * @return 本次新生成的备份归档详情
     * @throws Exception 备份失败时抛出
     */
    @PostMapping("/run")
    @Log(title = "数据备份", businessType = BusinessType.EXPORT)
    public Map<String, Object> runNow() throws Exception {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("code", 0);
        out.put("msg", "全站数据快照备份完成");
        out.put("backup", backupService.runBackupNow("manual"));
        return out;
    }

    /**
     * 下载指定历史备份 ZIP 文件（使用 FileSystemResource 直接输出，避免额外异步线程开销）。
     *
     * @param name 备份文件名
     * @return ZIP 附件资源响应或 404
     * @throws Exception 读取失败时抛出
     */
    @GetMapping("/{name}/download")
    @Log(title = "数据备份", businessType = BusinessType.EXPORT)
    public ResponseEntity<Resource> download(@PathVariable String name) throws Exception {
        Path file = backupService.resolveBackupFile(name);
        if (file == null) {
            return ResponseEntity.notFound().build();
        }
        ContentDisposition disposition = ContentDisposition.attachment()
                .filename(file.getFileName().toString(), StandardCharsets.UTF_8)
                .build();
        return ResponseEntity.ok()
                .contentType(MediaType.APPLICATION_OCTET_STREAM)
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentLength(Files.size(file))
                .body(new FileSystemResource(file));
    }

    /**
     * 删除指定的历史备份文件。
     *
     * @param name 备份文件名
     * @return 操作结果
     * @throws Exception 删除失败时抛出
     */
    @DeleteMapping("/{name}")
    @Log(title = "数据备份", businessType = BusinessType.DELETE)
    public Map<String, Object> delete(@PathVariable String name) throws Exception {
        boolean removed = backupService.deleteBackup(name);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("code", removed ? 0 : 404);
        out.put("msg", removed ? "备份文件已删除" : "备份文件不存在");
        return out;
    }
}
