package com.gamer.data.file.report;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.List;
import java.util.TreeMap;

import com.gamer.data.file.cmd.Logs;
import com.gamer.data.file.cmd.TaskLogView;

/**
 * 从已下载日志按小时汇总在线、任务和活跃。 在线仍取每分钟最后一次采样，小时在线是这些分钟的平均。
 */
final class ActivityStat {

    /** 顺序读日志的字符缓冲，减少大文件的系统调用。 */
    private static final int READ_CHARS = 1024 * 1024;
    /** 行首时间长度：yyyy-MM-dd HH:mm:ss。 */
    private static final int STAMP_LEN = 19;
    /** 在线采样标记，后接非负整数。 */
    private static final String ONLINE_MARK = "onlineCount:";
    /** 任务成功日志的公共前缀。 */
    private static final String TASK_PREFIX = "GameTaskManager.";
    /** 接取主线成功。 */
    private static final String ACCEPT = "acceptMain >>> roleId:";
    /** 完成任务成功。 */
    private static final String COMPLETE = "completeTask >>> roleId:";
    /** 领取日常成功。错误日志不含这段，不计入。 */
    private static final String CLAIM = "claimDaily >>> roleId:";
    /** 活跃事件标记。 */
    private static final String ACTIVE_MARK = "活跃";

    private ActivityStat() {}

    /**
     * 扫完本次下载结果后按小时输出。
     *
     * @param log
     *            任务日志
     * @param roots
     *            本次下载落盘的文件或目录
     */
    static void write(TaskLogView log, List<File> roots) {
        Scan scan = new Scan();
        for (File root : roots) {
            walk(log, root, scan);
        }
        if (scan.hours.isEmpty()) {
            Logs.appendLog(log, "活跃统计：没有带时间的日志行，已读 " + scan.lines + " 行");
            return;
        }
        // 总在线按分钟采样加权，避免只有一两分钟的小时和满小时权重相同。
        long onlineSum = 0;
        int onlineN = 0;
        long task = 0;
        long active = 0;
        for (Hour hour : scan.hours.values()) {
            onlineSum += hour.onlineSum;
            onlineN += hour.onlineN;
            task += hour.task;
            active += hour.active;
        }
        int hourN = scan.hours.size();
        Logs.appendLog(log, "汇总 " + hourN + " 小时，已读 " + scan.lines + " 行 在线均" + avg(onlineSum, onlineN) + " 任务" + task
            + "（均" + avg(task, hourN) + "/时） 活跃" + active + "（均" + avg(active, hourN) + "/时）");
        Logs.appendLog(log, "按小时：时间 在线均 任务 活跃");
        for (Hour hour : scan.hours.values()) {
            Logs.appendLog(log,
                hour.label + " 在线均" + avg(hour.onlineSum, hour.onlineN) + " 任务" + hour.task + " 活跃" + hour.active);
        }
    }

    /** 整数平均；没有样本时为 0。 */
    private static long avg(long sum, int count) {
        return count <= 0 ? 0 : sum / count;
    }

    private static void walk(TaskLogView log, File file, Scan scan) {
        if (file == null) {
            return;
        }
        if (file.isDirectory()) {
            File[] kids = file.listFiles();
            if (kids == null) {
                return;
            }
            for (File kid : kids) {
                walk(log, kid, scan);
            }
            return;
        }
        if (!file.isFile()) {
            return;
        }
        String name = file.getName();
        if (name.endsWith(".gz") || name.endsWith(".zip")) {
            return;
        }
        try (BufferedReader reader = new BufferedReader(
            new InputStreamReader(Files.newInputStream(file.toPath()), StandardCharsets.UTF_8), READ_CHARS)) {
            String line;
            while ((line = reader.readLine()) != null) {
                scan.lines++;
                accept(scan, line);
            }
        } catch (Exception e) {
            Logs.appendLog(log, "活跃统计跳过 " + file.getAbsolutePath() + "：" + e.getMessage());
        }
        // 关闭失败不影响已经计入的小时
    }

    /** 只处理行首带 yyyy-MM-dd HH:mm:ss 的日志。 */
    private static void accept(Scan scan, String line) {
        if (line.length() < STAMP_LEN) {
            return;
        }
        char head = line.charAt(0);
        if (head < '0' || head > '9') {
            return;
        }
        long packed = stamp(line);
        if (packed < 0L) {
            return;
        }
        Hour hour = scan.hour(packed / 100L, line);
        int online = onlineValue(line);
        if (online >= 0) {
            hour.setOnline((int)(packed % 100L), online);
        }
        if (taskEvent(line)) {
            hour.task++;
        }
        if (line.contains(ACTIVE_MARK)) {
            hour.active++;
        }
    }

    /**
     * 按日志格式的固定位置读时间，避免每行编译匹配器。
     *
     * @return 小时键 yyyyMMddHH 乘 100 再加分钟；格式不符为 -1
     */
    private static long stamp(String line) {
        if (line.charAt(4) != '-' || line.charAt(7) != '-' || line.charAt(10) != ' ' || line.charAt(13) != ':'
            || line.charAt(16) != ':') {
            return -1L;
        }
        int year = digits(line, 0, 4);
        int month = digits(line, 5, 2);
        int day = digits(line, 8, 2);
        int hour = digits(line, 11, 2);
        int minute = digits(line, 14, 2);
        int second = digits(line, 17, 2);
        if (year < 0 || month < 1 || month > 12 || day < 1 || day > 31 || hour < 0 || hour > 23 || minute < 0
            || minute > 59 || second < 0 || second > 59) {
            return -1L;
        }
        long hourKey = ((long)year * 100 + month) * 100 + day;
        hourKey = hourKey * 100 + hour;
        return hourKey * 100 + minute;
    }

    /** 从固定位置读十进制；含非数字时返回 -1。 */
    private static int digits(String line, int from, int len) {
        int value = 0;
        int end = from + len;
        for (int i = from; i < end; i++) {
            char c = line.charAt(i);
            if (c < '0' || c > '9') {
                return -1;
            }
            value = value * 10 + (c - '0');
        }
        return value;
    }

    /** 读取 onlineCount 后的整数；没有或溢出时返回 -1。 */
    private static int onlineValue(String line) {
        int at = line.indexOf(ONLINE_MARK);
        if (at < 0) {
            return -1;
        }
        return readInt(line, at + ONLINE_MARK.length());
    }

    private static int readInt(String line, int from) {
        int n = line.length();
        if (from >= n) {
            return -1;
        }
        int value = 0;
        boolean any = false;
        while (from < n) {
            char c = line.charAt(from);
            if (c < '0' || c > '9') {
                break;
            }
            any = true;
            if (value > Integer.MAX_VALUE / 10 || (value == Integer.MAX_VALUE / 10 && c > '7')) {
                return -1;
            }
            value = value * 10 + (c - '0');
            from++;
        }
        return any ? value : -1;
    }

    /** 接取、完成、日常领奖的成功日志计一次。 */
    private static boolean taskEvent(String line) {
        int at = line.indexOf(TASK_PREFIX);
        if (at < 0) {
            return false;
        }
        int from = at + TASK_PREFIX.length();
        return line.regionMatches(from, ACCEPT, 0, ACCEPT.length())
            || line.regionMatches(from, COMPLETE, 0, COMPLETE.length())
            || line.regionMatches(from, CLAIM, 0, CLAIM.length());
    }

    /** 一次扫描的小时桶。相邻行通常同一小时，命中缓存就不再查表。 */
    private static final class Scan {
        private final TreeMap<Long, Hour> hours = new TreeMap<>();
        private long lines;
        private boolean hasLast;
        private long lastKey;
        private Hour last;

        private Hour hour(long key, String line) {
            if (hasLast && key == lastKey) {
                return last;
            }
            Hour hour = hours.get(key);
            if (hour == null) {
                hour = new Hour(line.substring(0, 13));
                hours.put(key, hour);
            }
            hasLast = true;
            lastKey = key;
            last = hour;
            return hour;
        }
    }

    /** 一小时。在线是分钟采样的平均，任务和活跃是合计。 */
    private static final class Hour {
        private final String label;
        /** 下标是分钟，-1 表示该分钟没有在线采样。 */
        private final int[] online = new int[60];
        private long onlineSum;
        private int onlineN;
        private long task;
        private long active;

        private Hour(String label) {
            this.label = label;
            Arrays.fill(online, -1);
        }

        /** 同一分钟后来的采样覆盖先前的，总和只保留最后一次。 */
        private void setOnline(int minute, int value) {
            int prev = online[minute];
            if (prev < 0) {
                onlineN++;
                onlineSum += value;
            } else {
                onlineSum += (long)value - prev;
            }
            online[minute] = value;
        }
    }
}
