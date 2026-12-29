package com.cloud.hub.storage.backup;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Hub 全站 SQLite 自动备份配置属性（绑定 {@code hub.backup.*}）。
 *
 * @author cloud
 */
@Component
@ConfigurationProperties(prefix = "hub.backup")
public class BackupProperties {

    /** 是否开启每日定时自动备份 */
    private boolean enabled = true;
    /** 备份归档存放目录（相对 Hub 数据根） */
    private String dir = "data/backups";
    /** 滚动保留的最大备份压缩包份数 */
    private int retainCount = 7;
    /** 定时备份 Cron 表达式（默认每天凌晨 03:30） */
    private String cron = "0 30 3 * * *";

    /** @return 是否开启定时自动备份 */
    public boolean isEnabled() {
        return enabled;
    }

    /** @param enabled 是否开启定时自动备份 */
    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** @return 备份存放目录 */
    public String getDir() {
        return dir;
    }

    /** @param dir 备份存放目录 */
    public void setDir(String dir) {
        this.dir = dir;
    }

    /** @return 滚动保留份数 */
    public int getRetainCount() {
        return retainCount;
    }

    /** @param retainCount 滚动保留份数 */
    public void setRetainCount(int retainCount) {
        this.retainCount = Math.max(1, retainCount);
    }

    /** @return 定时备份 Cron 表达式 */
    public String getCron() {
        return cron;
    }

    /** @param cron 定时备份 Cron 表达式 */
    public void setCron(String cron) {
        this.cron = cron;
    }
}
