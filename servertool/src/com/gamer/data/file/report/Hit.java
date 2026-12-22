package com.gamer.data.file.report;

import com.gamer.data.util.IoUtils;


/**
 * 一次列出的远端文件。勾选后按 {@link #rel} 放进压缩包。
 */
public final class Hit {

    /** 包内相对路径。 */
    public final String rel;
    /** 远端绝对路径。 */
    public final String remote;
    /** 将下载的字节数。有关键字时是筛完后的大小。 */
    public final long size;

    /**
     * @param rel
     *            包内路径
     * @param remote
     *            远端路径
     * @param size
     *            字节
     */
    public Hit(String rel, String remote, long size) {
        this.rel = rel;
        this.remote = remote;
        this.size = size;
    }

    /**
     * @return 包内路径与可读大小
     */
    public String label() {
        return rel + "  " + IoUtils.formatFileSize(size);
    }

    /**
     * 解析一行 {@code COPYLOG_HIT}。不是这种行时返回空。
     *
     * @param line
     *            远端输出
     * @return 文件
     */
    public static Hit parse(String line) {
        if (line == null || !line.startsWith("COPYLOG_HIT\t")) {
            return null;
        }
        String[] part = line.split("\t", 4);
        if (part.length < 4) {
            return null;
        }
        try {
            return new Hit(part[2], part[3], Long.parseLong(part[1]));
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
