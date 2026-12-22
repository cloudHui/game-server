package com.gamer.data.file.utils;

/**
 * 文件扩展名解析。
 */
public class Utils {

    /**
     * 获取文件扩展名
     * 
     * @param filename
     *            文件名
     * @return 文件扩展名
     */
    public static String getFileExtension(String filename) {
        return filename.substring(filename.lastIndexOf(".") + 1);
    }

}
