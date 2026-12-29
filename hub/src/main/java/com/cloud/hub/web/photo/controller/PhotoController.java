package com.cloud.hub.web.photo.controller;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import javax.servlet.http.HttpServletRequest;

import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import com.cloud.hub.web.identity.SessionResolver;
import com.cloud.hub.web.photo.config.PhotoProperties;
import com.cloud.hub.web.photo.model.PhotoException;
import com.cloud.hub.web.photo.model.PhotoRecord;
import com.cloud.hub.web.photo.service.PhotoService;
import com.cloud.hub.web.photo.service.PhotoUploadTaskService;
import com.cloud.hub.web.service.UserService;

/**
 * 家庭相册 REST 接口控制器。
 * <p>
 * 提供多图上传（支持客户端上报 {@code lastModified} 还原无 EXIF 照片时间）、
 * 任务进度查询、时间线分页、缩略图/原图按 {@code ETag} 私有缓存加速、改名与删除接口。
 *
 * @author cloud
 */
@RestController
@RequestMapping("/api/photos")
public class PhotoController {

    /** 缩略图与原图的浏览器私有缓存策略（7 天，不可变内容配合 ETag 校验兼顾隐私与秒开） */
    private static final CacheControl PHOTO_CACHE_CONTROL = CacheControl.maxAge(7, TimeUnit.DAYS).cachePrivate();

    /** 相册核心业务服务 */
    private final PhotoService photos;
    /** 异步上传任务追踪服务 */
    private final PhotoUploadTaskService uploadTasks;
    /** 家庭账号会话服务 */
    private final UserService users;
    /** 请求会话令牌解析器 */
    private final SessionResolver sessions;
    /** 相册限额与路径配置 */
    private final PhotoProperties properties;

    /**
     * 构造家庭相册接口控制器。
     *
     * @param photos      相册业务服务
     * @param uploadTasks 上传任务追踪服务
     * @param users       账号会话服务
     * @param sessions    请求令牌解析器
     * @param properties  相册配置属性
     */
    public PhotoController(PhotoService photos, PhotoUploadTaskService uploadTasks, UserService users,
            SessionResolver sessions, PhotoProperties properties) {
        this.photos = photos;
        this.uploadTasks = uploadTasks;
        this.users = users;
        this.sessions = sessions;
        this.properties = properties;
    }

    /**
     * 校验并返回当前已登录用户信息，未登录时抛出 401 异常。
     *
     * @param req HTTP 请求对象
     * @return 当前登录用户信息
     */
    private UserService.UserInfo requireUser(HttpServletRequest req) {
        UserService.UserInfo user = users.getSession(sessions.resolve(req));
        if (user == null) {
            throw new PhotoException(401, "请先登录");
        }
        return user;
    }

    /**
     * 判断请求携带的 {@code If-None-Match} 请求头是否命中当前资源的 ETag。
     *
     * @param req  HTTP 请求
     * @param etag 当前资源规范化 ETag（带双引号）
     * @return true 表示客户端本地缓存仍有效，可直接返回 304
     */
    private boolean matchesEtag(HttpServletRequest req, String etag) {
        String clientTag = req.getHeader(HttpHeaders.IF_NONE_MATCH);
        return clientTag != null && (clientTag.equals(etag) || clientTag.equals("W/" + etag));
    }

    /**
     * 批量上传照片接口（支持可选 {@code lastModified} 毫秒时间数组与幂等任务 ID）。
     *
     * @param files        上传的文件数组
     * @param lastModified 可选的客户端本地文件修改时间数组（与 files 一一对应）
     * @param taskId       可选的前端上传任务编号（单图提交时用于前后端状态同步）
     * @param req          HTTP 请求
     * @return 每张图片的上传结果与成功张数汇总
     */
    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> upload(@RequestPart("files") MultipartFile[] files,
            @RequestParam(value = "lastModified", required = false) Long[] lastModified,
            @RequestHeader(value = "X-Upload-Task-ID", required = false) String taskId,
            HttpServletRequest req) {
        UserService.UserInfo user = requireUser(req);
        if (files == null || files.length == 0) {
            throw new PhotoException(400, "请选择图片");
        }
        if (files.length > properties.getMaxFilesPerRequest()) {
            throw new PhotoException(400, "单次最多上传 " + properties.getMaxFilesPerRequest() + " 张");
        }
        List<Map<String, Object>> results = new ArrayList<>();
        for (int i = 0; i < files.length; i++) {
            MultipartFile file = files[i];
            long fileTime = (lastModified != null && i < lastModified.length && lastModified[i] != null)
                    ? lastModified[i] : 0L;
            // 多文件合并提交时仅首张复用请求头 taskId，避免后续文件触发任务编号冲突
            String perFileTaskId = files.length == 1 ? taskId : null;
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("filename", file.getOriginalFilename());
            try {
                item.put("success", true);
                item.put("photo", uploadTasks.execute(perFileTaskId, file.getOriginalFilename(), user,
                        () -> photos.upload(file, user, fileTime)));
            } catch (PhotoException e) {
                item.put("success", false);
                item.put("error", e.getMessage());
            }
            results.add(item);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("results", results);
        out.put("successCount", results.stream().filter(x -> Boolean.TRUE.equals(x.get("success"))).count());
        return out;
    }

    /**
     * 查询当前用户近期的服务端上传任务状态列表。
     *
     * @param req HTTP 请求
     * @return 按创建时间倒序排列的任务视图集合
     */
    @GetMapping("/upload/tasks")
    public List<Map<String, Object>> uploadTasks(HttpServletRequest req) {
        return uploadTasks.list(requireUser(req));
    }

    /**
     * 按拍摄时间倒序分页获取当前用户可见的相册列表。
     *
     * @param page     页码（默认 1）
     * @param pageSize 每页条数（默认 24）
     * @param owner    管理员按上传者用户名模糊筛选
     * @param req      HTTP 请求
     * @return 分页结果字典
     * @throws Exception 查询异常时抛出
     */
    @GetMapping
    public Map<String, Object> list(@RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "24") int pageSize,
            @RequestParam(required = false) String owner,
            HttpServletRequest req) throws Exception {
        return photos.list(requireUser(req), page, pageSize, owner);
    }

    /**
     * 获取单张照片的元数据详情。
     *
     * @param id  照片 ID
     * @param req HTTP 请求
     * @return 照片公开视图
     * @throws Exception 不存在或无权查看时抛出
     */
    @GetMapping("/{id}")
    public Map<String, Object> one(@PathVariable long id, HttpServletRequest req) throws Exception {
        return photos.requireVisible(id, requireUser(req)).publicView();
    }

    /**
     * 获取照片缩略图（支持 ETag / 304 协商缓存与浏览器 7 天私有缓存）。
     *
     * @param id  照片 ID
     * @param req HTTP 请求
     * @return JPEG 缩略图响应或 304 空体
     * @throws Exception 鉴权或读取失败时抛出
     */
    @GetMapping("/{id}/thumbnail")
    public ResponseEntity<byte[]> thumbnail(@PathVariable long id, HttpServletRequest req) throws Exception {
        PhotoRecord record = photos.requireVisible(id, requireUser(req));
        String etag = "\"" + record.checksum + "-thumb\"";
        if (matchesEtag(req, etag)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                    .cacheControl(PHOTO_CACHE_CONTROL)
                    .eTag(etag)
                    .build();
        }
        return ResponseEntity.ok()
                .cacheControl(PHOTO_CACHE_CONTROL)
                .eTag(etag)
                .contentType(MediaType.IMAGE_JPEG)
                .body(photos.readThumbnailBytes(record));
    }

    /**
     * 流式获取高清原图（支持 ETag / 304 协商缓存，直存原图零拷贝输出）。
     *
     * @param id  照片 ID
     * @param req HTTP 请求
     * @return 原图流式响应或 304 空体
     * @throws Exception 鉴权或读取失败时抛出
     */
    @GetMapping("/{id}/original")
    public ResponseEntity<StreamingResponseBody> original(@PathVariable long id, HttpServletRequest req)
            throws Exception {
        PhotoRecord record = photos.requireVisible(id, requireUser(req));
        String etag = "\"" + record.checksum + "\"";
        if (matchesEtag(req, etag)) {
            return ResponseEntity.status(HttpStatus.NOT_MODIFIED)
                    .cacheControl(PHOTO_CACHE_CONTROL)
                    .eTag(etag)
                    .build();
        }
        PhotoService.Original original = photos.openOriginal(record);
        ContentDisposition disposition = ContentDisposition.inline()
                .filename(original.name, StandardCharsets.UTF_8)
                .build();
        StreamingResponseBody body = output -> {
            try (PhotoService.Original closable = original) {
                Files.copy(closable.filePath, output);
            }
        };
        return ResponseEntity.ok()
                .cacheControl(PHOTO_CACHE_CONTROL)
                .eTag(etag)
                .contentType(MediaType.parseMediaType(original.mediaType))
                .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                .contentLength(original.size)
                .body(body);
    }

    /**
     * 修改照片显示名称。
     *
     * @param id   照片 ID
     * @param body 请求体，包含 {@code displayName}
     * @param req  HTTP 请求
     * @return 操作成功响应
     * @throws Exception 校验或落库失败时抛出
     */
    @PatchMapping("/{id}")
    public Map<String, Object> rename(@PathVariable long id, @RequestBody Map<String, String> body,
            HttpServletRequest req) throws Exception {
        photos.rename(id, body.get("displayName"), requireUser(req));
        return ok("名称已更新");
    }

    /**
     * 删除指定照片并回收关联缩略图与直存原图。
     *
     * @param id  照片 ID
     * @param req HTTP 请求
     * @return 操作成功响应
     * @throws Exception 鉴权或删除失败时抛出
     */
    @DeleteMapping("/{id}")
    public Map<String, Object> delete(@PathVariable long id, HttpServletRequest req) throws Exception {
        photos.delete(id, requireUser(req));
        return ok("图片已删除");
    }

    /**
     * 构造统一的简易成功响应字典。
     *
     * @param msg 提示消息
     * @return 包含 {@code success=true} 与 {@code msg} 的响应字典
     */
    public static Map<String, Object> ok(String msg) {
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("success", true);
        response.put("msg", msg);
        return response;
    }
}
