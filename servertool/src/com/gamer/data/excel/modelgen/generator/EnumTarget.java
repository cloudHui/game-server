package com.gamer.data.excel.modelgen.generator;

import java.io.File;

/**
 * GameConfig、Message 的枚举输出位置。
 */
public final class EnumTarget {

    /** 枚举类名 */
    public final String className;

    /** 源码包路径，斜杠分隔 */
    public final String packagePath;

    /** 底部按钮文案 */
    public final String button;

    private EnumTarget(String className, String packagePath, String button) {
        this.className = className;
        this.packagePath = packagePath;
        this.button = button;
    }

    /**
     * @param excelName
     *            文件名，含扩展名
     * @return 不是这两种表时返回 null
     */
    public static EnumTarget of(String excelName) {
        String base = baseName(excelName);
        if ("GameConfig".equalsIgnoreCase(base)) {
            return new EnumTarget("GameConfigEnum", "com/gow/common/config/constant", "生成 GameEnum");
        }
        if ("Message".equalsIgnoreCase(base)) {
            return new EnumTarget("ActionResult", "com/gow/common/net/action", "生成 ActionResult");
        }
        return null;
    }

    /**
     * @param serverPath
     *            Server 工程根
     * @return 枚举 Java 文件
     */
    public File javaFile(String serverPath) {
        return new File(serverPath + "/common/src/" + packagePath, className + ".java");
    }

    private static String baseName(String excelName) {
        if (excelName == null) {
            return "";
        }
        int dot = excelName.lastIndexOf('.');
        return dot > 0 ? excelName.substring(0, dot) : excelName;
    }
}
