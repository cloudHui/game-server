package com.gamer.data.file.utils;

import java.io.File;
import java.net.URISyntaxException;

/**
 * 系统目录与平台。用户目录、工作目录、JDK 目录、临时目录和是否 Windows 只在这里取。
 */
public final class SysFiles {

    private SysFiles() {}

    /**
     * @return 用户主目录 user.home
     */
    public static File home() {
        return new File(prop("user.home"));
    }

    /**
     * 用户主目录下的相对路径。分隔符用 {@code /} 即可。
     *
     * @param child
     *            相对路径，如 {@code .ssh}、{@code Desktop/log}
     * @return 拼好的文件
     */
    public static File home(String child) {
        return new File(home(), child);
    }

    /**
     * @return 当前工作目录 user.dir
     */
    public static File workDir() {
        return new File(prop("user.dir"));
    }

    /**
     * @return JDK 目录 java.home
     */
    public static File javaHome() {
        return new File(prop("java.home"));
    }

    /**
     * @return {@code java.home/bin/java.exe}
     */
    public static File javaExe() {
        return new File(javaHome(), "bin/java.exe");
    }

    /**
     * @param name
     *            临时目录下的文件名
     * @return java.io.tmpdir 下的文件
     */
    public static File temp(String name) {
        return new File(prop("java.io.tmpdir"), name);
    }

    /**
     * @return 当前进程的 jar；从 IDE 或 classes 目录启动时返回 null
     */
    public static File runningJar() {
        try {
            File file = new File(SysFiles.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            return file.isFile() ? file : null;
        } catch (URISyntaxException e) {
            return null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * @return 当前操作系统是 Windows
     */
    public static boolean windows() {
        return prop("os.name").toUpperCase().startsWith("WINDOWS");
    }

    /**
     * @param key
     *            系统属性名
     * @return 属性值；没有则空串
     */
    private static String prop(String key) {
        return System.getProperty(key, "");
    }
}
