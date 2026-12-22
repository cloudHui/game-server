package com.cloud.hub.web.arpu;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 北京移动活动资格半月轮询与邮件汇总服务。
 * <p>
 * 默认仅在每月 1 日与 15 日 09:00 执行检测，并将所有监控号码的成功/失败结果汇总为一封邮件发送；
 * 其余时间不发邮件。
 *
 * @author cloud
 */
@Service
public class ArpuEligibilityPollService {

    private static final Logger log = LoggerFactory.getLogger(ArpuEligibilityPollService.class);
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final ZoneId SHANGHAI = ZoneId.of("Asia/Shanghai");

    private final ArpuLookupService lookup;
    private final ObjectMapper mapper;
    private final JavaMailSender mailSender;
    private final boolean enabled;
    private final String defaultRecipient;
    private final String sender;
    private final Path dataFile;

    public ArpuEligibilityPollService(ArpuLookupService lookup,
                                      ObjectMapper mapper,
                                      ObjectProvider<JavaMailSender> mailSender,
                                      @Value("${arpu.poll.enabled:true}") boolean enabled,
                                      @Value("${arpu.poll.recipient:${REPORT_RECIPIENT:}}") String defaultRecipient,
                                      @Value("${spring.mail.username:}") String sender,
                                      @Value("${arpu.poll.data-file:data/arpu-poll.json}") String dataFilePath,
                                      @Value("${arpu.poll.default-phones:}") String defaultPhones) {
        this.lookup = lookup;
        this.mapper = mapper;
        this.mailSender = mailSender.getIfAvailable();
        this.enabled = enabled;
        this.defaultRecipient = trim(defaultRecipient);
        this.sender = trim(sender);
        this.dataFile = Paths.get(dataFilePath);
        seedDefaults(defaultPhones);
    }

    /** 每月 1 日、15 日 09:00 执行检测并发送汇总邮件 */
    @Scheduled(cron = "${arpu.poll.cron:0 0 9 1,15 * *}", zone = "${arpu.poll.zone:Asia/Shanghai}")
    public void scheduledPoll() {
        if (enabled) {
            runNow(true);
        }
    }

    public synchronized List<PollTask> list() {
        return loadTasks();
    }

    public synchronized PollTask upsert(String phoneNo, String bizKey, String email) {
        String key = trim(bizKey).isEmpty() ? "double_flow" : trim(bizKey);
        if (!lookup.supportsBiz(key)) {
            throw new IllegalArgumentException("不支持的活动类型: " + key);
        }
        List<PollTask> tasks = loadTasks();
        PollTask existing = null;
        for (PollTask t : tasks) {
            if (phoneNo.equals(t.getPhoneNo()) && key.equals(t.getBizKey())) {
                existing = t;
                break;
            }
        }
        if (existing == null) {
            existing = new PollTask();
            existing.setPhoneNo(phoneNo);
            existing.setBizKey(key);
            existing.setBizName(lookup.bizName(key));
            existing.setCreatedAt(nowText());
            tasks.add(existing);
        }
        existing.setEmail(trim(email));
        existing.setActive(true);
        saveTasks(tasks);
        return existing;
    }

    public synchronized boolean remove(String phoneNo, String bizKey) {
        String key = trim(bizKey).isEmpty() ? "double_flow" : trim(bizKey);
        List<PollTask> tasks = loadTasks();
        boolean removed = tasks.removeIf(t -> phoneNo.equals(t.getPhoneNo()) && key.equals(t.getBizKey()));
        if (removed) {
            saveTasks(tasks);
        }
        return removed;
    }

    /** 手动立即检测（默认不发邮件，避免非月初/月中打扰） */
    public synchronized Map<String, Object> runNow() {
        return runNow(false);
    }

    /**
     * 执行一次全量检测；当 {@code sendSummaryMail} 为 true 时按收件人分组发送半月汇总邮件（成功失败均包含）。
     */
    synchronized Map<String, Object> runNow(boolean sendSummaryMail) {
        List<PollTask> tasks = loadTasks();
        int checked = 0;
        int matched = 0;
        Map<String, List<String>> mailLines = new LinkedHashMap<>();

        for (PollTask task : tasks) {
            if (!task.isActive()) {
                continue;
            }
            checked++;
            task.setLastCheckedAt(nowText());
            String applyUrl = null;
            try {
                Map<String, Object> res = lookup.checkEligibility(task.getPhoneNo(), task.getBizKey());
                boolean eligible = Boolean.TRUE.equals(res.get("eligible"));
                task.setLastEligible(eligible);
                task.setLastReason(String.valueOf(res.getOrDefault("reason", "")));
                if (eligible) {
                    matched++;
                    applyUrl = res.get("applyUrl") == null ? null : String.valueOf(res.get("applyUrl"));
                }
            } catch (Exception e) {
                task.setLastEligible(false);
                task.setLastReason("检测异常：" + e.getMessage());
                log.warn("ARPU 轮询检测失败 phone={} biz={}: {}", task.getPhoneNo(), task.getBizKey(), e.getMessage());
            }

            if (sendSummaryMail) {
                String to = !trim(task.getEmail()).isEmpty() ? trim(task.getEmail()) : defaultRecipient;
                if (!to.isEmpty()) {
                    String line = String.format("- %s | %s | %s | %s%s",
                            task.getPhoneNo(),
                            task.getBizName(),
                            Boolean.TRUE.equals(task.getLastEligible()) ? "符合条件" : "暂不符合",
                            task.getLastReason(),
                            applyUrl == null ? "" : ("\n  办理链接：" + applyUrl));
                    mailLines.computeIfAbsent(to, k -> new ArrayList<>()).add(line);
                }
            }
        }

        int notified = 0;
        if (sendSummaryMail && mailSender != null && !sender.isEmpty()) {
            String time = nowText();
            for (Map.Entry<String, List<String>> entry : mailLines.entrySet()) {
                if (sendSummary(entry.getKey(), time, entry.getValue())) {
                    notified++;
                }
            }
        }
        saveTasks(tasks);

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("checked", checked);
        summary.put("matched", matched);
        summary.put("notified", notified);
        summary.put("mailConfigured", isMailConfigured(""));
        summary.put("tasks", tasks);
        return summary;
    }

    public boolean isMailConfigured(String customEmail) {
        String to = !trim(customEmail).isEmpty() ? trim(customEmail) : defaultRecipient;
        return mailSender != null && !sender.isEmpty() && !to.isEmpty();
    }

    private boolean sendSummary(String to, String time, List<String> lines) {
        try {
            SimpleMailMessage message = new SimpleMailMessage();
            message.setFrom(sender);
            message.setTo(to);
            message.setSubject("[Hub] 北京移动活动资格半月汇总（" + time.substring(0, 10) + "）");
            message.setText("检测时间：" + time + "\n共检测 " + lines.size() + " 项（月初/月中定期汇总，其余时间不发）：\n\n"
                    + String.join("\n", lines) + "\n");
            mailSender.send(message);
            return true;
        } catch (Exception e) {
            log.warn("ARPU 半月汇总邮件发送失败 to={}: {}", to, e.getMessage());
            return false;
        }
    }

    private void seedDefaults(String defaultPhones) {
        if (trim(defaultPhones).isEmpty() || Files.exists(dataFile)) {
            return;
        }
        List<PollTask> tasks = new ArrayList<>();
        for (String raw : defaultPhones.split("[,;\\s]+")) {
            String phone = trim(raw);
            if (!phone.matches("1[3-9]\\d{9}")) {
                continue;
            }
            PollTask task = new PollTask();
            task.setPhoneNo(phone);
            task.setBizKey("double_flow");
            task.setBizName(lookup.bizName("double_flow"));
            task.setActive(true);
            task.setCreatedAt(nowText());
            tasks.add(task);
        }
        if (!tasks.isEmpty()) {
            saveTasks(tasks);
        }
    }

    private List<PollTask> loadTasks() {
        if (!Files.exists(dataFile)) {
            return new ArrayList<>();
        }
        try {
            return mapper.readValue(dataFile.toFile(), new TypeReference<List<PollTask>>() {});
        } catch (IOException e) {
            log.warn("读取轮询配置失败 {}: {}", dataFile, e.getMessage());
            return new ArrayList<>();
        }
    }

    private void saveTasks(List<PollTask> tasks) {
        try {
            Path parent = dataFile.getParent();
            if (parent != null) {
                Files.createDirectories(parent);
            }
            mapper.writerWithDefaultPrettyPrinter().writeValue(dataFile.toFile(), tasks);
        } catch (IOException e) {
            log.warn("保存轮询配置失败 {}: {}", dataFile, e.getMessage());
        }
    }

    private String nowText() {
        return LocalDateTime.now(SHANGHAI).format(TIME_FMT);
    }

    private String trim(String s) {
        return s == null ? "" : s.trim();
    }

    public static class PollTask {
        private String phoneNo;
        private String bizKey;
        private String bizName;
        private String email;
        private boolean active;
        private String createdAt;
        private String lastCheckedAt;
        private Boolean lastEligible;
        private String lastReason;

        public String getPhoneNo() { return phoneNo; }
        public void setPhoneNo(String phoneNo) { this.phoneNo = phoneNo; }
        public String getBizKey() { return bizKey; }
        public void setBizKey(String bizKey) { this.bizKey = bizKey; }
        public String getBizName() { return bizName; }
        public void setBizName(String bizName) { this.bizName = bizName; }
        public String getEmail() { return email; }
        public void setEmail(String email) { this.email = email; }
        public boolean isActive() { return active; }
        public void setActive(boolean active) { this.active = active; }
        public String getCreatedAt() { return createdAt; }
        public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }
        public String getLastCheckedAt() { return lastCheckedAt; }
        public void setLastCheckedAt(String lastCheckedAt) { this.lastCheckedAt = lastCheckedAt; }
        public Boolean getLastEligible() { return lastEligible; }
        public void setLastEligible(Boolean lastEligible) { this.lastEligible = lastEligible; }
        public String getLastReason() { return lastReason; }
        public void setLastReason(String lastReason) { this.lastReason = lastReason; }
    }
}
