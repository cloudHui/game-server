package com.cloud.hub.web.photo.service;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Supplier;

import javax.annotation.PreDestroy;

import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import com.cloud.hub.web.photo.model.PhotoException;
import com.cloud.hub.web.service.UserService;

import utils.concurrent.AsyncPipeline;

/**
 * 相册上传任务并发限流与进度追踪服务。
 * <p>
 * 使用固定 4 线程的 {@link AsyncPipeline} 控制图片解码并发度，
 * 并通过任务过期时间（1 小时）与已完成条数上限（200 条）双重保护防止内存堆积。
 *
 * @author cloud
 */
@Service
public class PhotoUploadTaskService {

    /** 同时处于排队/处理中的最大活跃上传任务数 */
    private static final int MAX_ACTIVE_TASKS = 30;
    /** 内存中最多保留的历史已完成/失败任务条数（超出时淘汰最旧记录） */
    private static final int MAX_RETAINED_HISTORY = 200;
    /** 已完成任务在内存中的最长保留时长（1 小时） */
    private static final long RETAIN_MILLIS = 60 * 60 * 1000L;
    /** 单张图片后台处理等待超时（秒） */
    private static final long PROCESS_TIMEOUT_SECONDS = 60L;

    /** 异步图片处理流水线（4 工作线程，队列上限 30） */
    private final AsyncPipeline<Supplier<Map<String, Object>>, Map<String, Object>> pipeline =
            new AsyncPipeline<>("photo-upload", 4, MAX_ACTIVE_TASKS, Supplier::get);
    /** 近期上传任务状态表 <任务ID, 任务详情> */
    private final ConcurrentHashMap<String, UploadTask> tasks = new ConcurrentHashMap<>();

    /**
     * 注册并执行单张图片上传处理任务，实时更新任务状态供前端轮询恢复。
     *
     * @param requestedId 前端传入的幂等任务 ID（为空或格式不合法时自动生成 UUID）
     * @param filename    原始文件名
     * @param user        当前上传用户
     * @param work        实际执行图片落盘、缩略图与入库的任务逻辑
     * @return 上传完成后的照片对外视图字典
     */
    public Map<String, Object> execute(String requestedId, String filename, UserService.UserInfo user,
                                       Supplier<Map<String, Object>> work) {
        cleanupExpired();
        String taskId = isValidTaskId(requestedId) ? requestedId : UUID.randomUUID().toString();
        UploadTask task = new UploadTask(taskId, filename, user.getUserId());
        synchronized (tasks) {
            if (countActiveTasks() >= MAX_ACTIVE_TASKS) {
                throw new PhotoException(429, "上传任务已满，请稍后重试");
            }
            if (tasks.putIfAbsent(taskId, task) != null) {
                throw new PhotoException(409, "上传任务编号重复");
            }
        }
        try {
            task.status = "PROCESSING";
            task.updatedAt = System.currentTimeMillis();
            Map<String, Object> photo = pipeline.submit(work).get(PROCESS_TIMEOUT_SECONDS, TimeUnit.SECONDS);
            task.status = Boolean.TRUE.equals(photo.get("duplicate")) ? "DUPLICATE" : "SUCCESS";
            task.photo = photo;
            return photo;
        } catch (TimeoutException e) {
            task.status = "FAILED";
            task.error = "处理超时";
            throw new PhotoException(504, task.error, e);
        } catch (ExecutionException e) {
            task.status = "FAILED";
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            task.error = cause.getMessage() == null ? "图片处理失败" : cause.getMessage();
            if (cause instanceof RuntimeException) {
                throw (RuntimeException) cause;
            }
            throw new PhotoException(500, task.error, cause);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            task.status = "FAILED";
            task.error = "任务已中断";
            throw new PhotoException(503, task.error, e);
        } finally {
            task.updatedAt = System.currentTimeMillis();
        }
    }

    /**
     * 容器关闭时优雅停止异步图片处理线程池。
     */
    @PreDestroy
    public void shutdown() {
        pipeline.shutdown();
    }

    /**
     * 查询当前用户的所有近期上传任务（按创建时间倒序）。
     *
     * @param user 当前请求用户
     * @return 任务状态字典列表
     */
    public List<Map<String, Object>> list(UserService.UserInfo user) {
        cleanupExpired();
        List<UploadTask> ownTasks = new ArrayList<>();
        for (UploadTask task : tasks.values()) {
            if (task.userId == user.getUserId()) {
                ownTasks.add(task);
            }
        }
        ownTasks.sort(Comparator.comparingLong((UploadTask t) -> t.createdAt).reversed());
        List<Map<String, Object>> result = new ArrayList<>();
        for (UploadTask task : ownTasks) {
            result.add(task.toView());
        }
        return result;
    }

    /**
     * 定时清理超期（超过 1 小时）及超出上限（200 条）的已完成任务，避免内存长期堆积。
     */
    @Scheduled(fixedDelay = 300000)
    public void cleanupExpired() {
        long cutoff = System.currentTimeMillis() - RETAIN_MILLIS;
        tasks.entrySet().removeIf(entry -> !entry.getValue().isActive() && entry.getValue().updatedAt < cutoff);
        if (tasks.size() <= MAX_RETAINED_HISTORY) {
            return;
        }
        List<UploadTask> finished = new ArrayList<>();
        for (UploadTask task : tasks.values()) {
            if (!task.isActive()) {
                finished.add(task);
            }
        }
        if (finished.size() <= MAX_RETAINED_HISTORY) {
            return;
        }
        // 按更新时间升序淘汰最旧的历史记录
        finished.sort(Comparator.comparingLong(t -> t.updatedAt));
        int toRemove = finished.size() - MAX_RETAINED_HISTORY;
        for (int i = 0; i < toRemove; i++) {
            tasks.remove(finished.get(i).id);
        }
    }

    /**
     * 统计当前处于排队或处理中的活跃任务数。
     *
     * @return 活跃任务数量
     */
    private int countActiveTasks() {
        int count = 0;
        for (UploadTask task : tasks.values()) {
            if (task.isActive()) {
                count++;
            }
        }
        return count;
    }

    /**
     * 校验客户端传入的任务 ID 格式是否安全（8~64 位字母数字与短横线）。
     *
     * @param taskId 待校验任务 ID
     * @return true 表示合法
     */
    private boolean isValidTaskId(String taskId) {
        return taskId != null && taskId.matches("[A-Za-z0-9-]{8,64}");
    }

    /**
     * 单条上传任务运行时状态快照。
     */
    private static final class UploadTask {
        /** 任务唯一编号 */
        final String id;
        /** 原始文件名 */
        final String filename;
        /** 上传者用户 ID */
        final int userId;
        /** 任务创建时间戳（毫秒） */
        final long createdAt = System.currentTimeMillis();
        /** 最近状态更新时间戳（毫秒） */
        volatile long updatedAt = createdAt;
        /** 当前状态：WAITING / PROCESSING / SUCCESS / DUPLICATE / FAILED */
        volatile String status = "WAITING";
        /** 失败原因说明（成功时为 null） */
        volatile String error;
        /** 上传成功或秒传命中时返回的照片元数据视图 */
        volatile Map<String, Object> photo;

        UploadTask(String id, String filename, int userId) {
            this.id = id;
            this.filename = filename;
            this.userId = userId;
        }

        /**
         * 判断任务是否仍在进行中。
         *
         * @return true 表示排队或处理中
         */
        boolean isActive() {
            return "WAITING".equals(status) || "PROCESSING".equals(status);
        }

        /**
         * 转为前端展示所需的字段字典。
         *
         * @return 任务状态字典
         */
        Map<String, Object> toView() {
            Map<String, Object> view = new LinkedHashMap<>();
            view.put("id", id);
            view.put("filename", filename);
            view.put("status", status);
            view.put("error", error);
            view.put("createdAt", createdAt);
            view.put("updatedAt", updatedAt);
            if (photo != null) {
                view.put("photo", photo);
            }
            return view;
        }
    }
}
