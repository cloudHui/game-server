package com.gamer.data.file.config;

import java.io.IOException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * WindowsTools 节假日配置（客户端下载调度用）。
 * 有对应年且日期在 off_days / work_days 中则按表判定；否则周一到五。
 * 正文在 HolidayConfig.txt，按 JSON 文本直接改。
 */
public final class HolidayConfig {

    private static final Logger LOGGER = Logger.getLogger(HolidayConfig.class.getName());

    /**
     * 节假日 JSON 全文。
     */
    public static String DEFAULT_JSON = "";

    static {
        load();
    }

    private HolidayConfig() {}

    /**
     * 从 HolidayConfig.txt 装入。
     */
    public static void load() {
        try {
            DEFAULT_JSON = ConfigFiles.require("HolidayConfig.txt");
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage());
        }
    }

    /**
     * 写回 HolidayConfig.txt。
     */
    public static void save() {
        try {
            ConfigFiles.write(ConfigFiles.file("HolidayConfig.txt"), DEFAULT_JSON);
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "写入 HolidayConfig.txt 失败", e);
        }
    }
}
