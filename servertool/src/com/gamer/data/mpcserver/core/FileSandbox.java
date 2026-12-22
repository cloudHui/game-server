package com.gamer.data.mpcserver.core;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.gamer.data.file.utils.SysFiles;

/**
 * 文件系统沙箱：所有文件/目录访问必须限制在 allowedRoots 内。
 *
 * <p>设计目标：</p>
 * <ul>
 *   <li>防止 ../ 路径穿越</li>
 *   <li>尽可能处理符号链接/junction 导致的路径逃逸</li>
 *   <li>允许对“尚不存在的目标文件”进行写入校验（通过父目录校验）</li>
 * </ul>
 */
public class FileSandbox {
    private final File workDir;
    private final List<File> allowedRootsCanonical;
    private final List<File> allowedRootsAbsolute;

    public FileSandbox(File workDir, List<File> allowedRoots) {
        if (workDir == null) {
            workDir = SysFiles.workDir();
        }
        this.workDir = workDir.getAbsoluteFile();
        if (allowedRoots == null || allowedRoots.isEmpty()) {
            allowedRoots = new ArrayList<>();
            allowedRoots.add(this.workDir);
        }
        this.allowedRootsCanonical = new ArrayList<>();
        this.allowedRootsAbsolute = new ArrayList<>();
        for (File r : allowedRoots) {
            if (r == null) {
                continue;
            }
            File abs = resolveAgainstWorkDir(r);
            if (abs == null) {
                continue;
            }
            allowedRootsAbsolute.add(abs);
            try {
                allowedRootsCanonical.add(abs.getCanonicalFile());
            } catch (Exception ignored) {
                allowedRootsCanonical.add(abs.getAbsoluteFile());
            }
        }
    }

    /**
     * 以“原始入参文本”形式返回 allowedRoots，便于 tools 输出。
     */
    public List<String> allowedRootPaths() {
        List<String> out = new ArrayList<>();
        for (File file : allowedRootsAbsolute) {
            out.add(file.getPath());
        }
        return Collections.unmodifiableList(out);
    }

    /**
     * 将入参 path 解析为受限路径（File）。对不存在的文件也可校验：
     * - 如果目标不存在：校验其父目录（必须存在且在 allowedRoots 内），并返回规范化的绝对路径。
     */
    public File requireAllowedPath(String inputPath) {
        if (inputPath == null || inputPath.trim().isEmpty()) {
            throw new IllegalArgumentException("params.path不能为空");
        }
        File f = resolveAgainstWorkDir(new File(inputPath.trim()));

        // 1) 如果存在，则用 canonical 校验（可解析符号链接/junction）。
        if (f.exists()) {
            File canon = toCanonicalOrNull(f);
            File checked = canon != null ? canon : f.getAbsoluteFile();
            ensureUnderAllowedRoots(checked);
            return checked;
        }

        // 2) 不存在：校验父目录（必须存在），避免写到沙箱外。
        File absNorm = f.getAbsoluteFile();
        File parent = absNorm.getParentFile();
        if (parent == null) {
            throw new IllegalArgumentException("非法路径（无父目录）: " + absNorm.getPath());
        }
        if (!parent.exists() || !parent.isDirectory()) {
            throw new IllegalArgumentException("父目录不存在: " + parent.getPath());
        }
        File parentCanon = toCanonicalOrNull(parent);
        ensureUnderAllowedRoots(parentCanon != null ? parentCanon : parent.getAbsoluteFile());
        return absNorm;
    }

    /**
     * 获取一个“必须是存在目录”的受限路径。
     */
    public File requireAllowedDirectory(String inputPath) {
        File f = requireAllowedPath(inputPath);
        if (!f.exists()) {
            throw new IllegalArgumentException("目录不存在: " + f.getPath());
        }
        if (!f.isDirectory()) {
            throw new IllegalArgumentException("不是目录: " + f.getPath());
        }
        return f;
    }

    /**
     * 获取一个“必须是存在文件”的受限路径。
     */
    public File requireAllowedFile(String inputPath) {
        File f = requireAllowedPath(inputPath);
        if (!f.exists()) {
            throw new IllegalArgumentException("文件不存在: " + f.getPath());
        }
        if (!f.isFile()) {
            throw new IllegalArgumentException("不是文件: " + f.getPath());
        }
        return f;
    }

    /**
     * 判断给定路径是否位于允许根目录内（完整版，含 canonical 解析）。
     *
     * <p>与 requireAllowedPath 的区别：</p>
     * <ul>
     *   <li>本方法返回 boolean，不抛业务异常，便于遍历时快速过滤</li>
     *   <li>会优先使用 canonical 路径，尽量避免符号链接/junction 越界</li>
     * </ul>
     */
    public boolean isPathAllowed(File inputPath) {
        if (inputPath == null) {
            return false;
        }
        try {
            File abs = resolveAgainstWorkDir(inputPath);
            if (abs == null) {
                return false;
            }
            ensureUnderAllowedRoots(abs);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * 仅用绝对路径前缀判断，不做 canonical。用于遍历普通文件；目录请用 {@link #isPathAllowed(File)}。
     */
    public boolean isPathAllowedFast(File inputPath) {
        if (inputPath == null) {
            return false;
        }
        File abs = resolveAgainstWorkDir(inputPath);
        return abs != null && underAny(abs.getAbsoluteFile(), allowedRootsAbsolute);
    }

    private File resolveAgainstWorkDir(File f) {
        if (f == null) {
            return null;
        }
        if (f.isAbsolute()) {
            return f.getAbsoluteFile();
        }
        return new File(workDir, f.getPath()).getAbsoluteFile();
    }

    /**
     * 解析 canonical；失败返回 null，不回退成 absolute，避免 junction 逃逸被误放行。
     *
     * @param f
     *            待解析路径
     * @return canonical 文件，失败为 null
     */
    private File toCanonicalOrNull(File f) {
        if (f == null) {
            return null;
        }
        try {
            return f.getCanonicalFile();
        } catch (IOException e) {
            return null;
        }
    }

    /**
     * 校验路径必须落在允许根内。canonical 成功时只认 canonical；仅当 canonical 获取失败才用 absolute 兜底。
     *
     * @param target
     *            待校验路径
     */
    private void ensureUnderAllowedRoots(File target) {
        if (target == null) {
            throw new IllegalArgumentException("非法路径: null");
        }
        File targetCanon = toCanonicalOrNull(target);
        if (targetCanon != null) {
            if (underAny(targetCanon, allowedRootsCanonical)) {
                return;
            }
            throw new IllegalArgumentException("路径不在允许范围内: " + target.getPath());
        }
        if (underAny(target.getAbsoluteFile(), allowedRootsAbsolute)) {
            return;
        }
        throw new IllegalArgumentException("路径不在允许范围内: " + target.getPath());
    }

    private boolean underAny(File target, List<File> roots) {
        for (File root : roots) {
            if (isUnderRoot(target, root)) {
                return true;
            }
        }
        return false;
    }

    private boolean isUnderRoot(File target, File root) {
        if (target == null || root == null) {
            return false;
        }
        String t = normalizeForPrefix(target);
        String r = normalizeForPrefix(root);
        if (t.equals(r)) {
            return true;
        }
        // 必须以 root + separator 开头，避免 /a/b2 误匹配 /a/b
        if (!r.endsWith("/")) {
            r = r + "/";
        }
        return t.startsWith(r);
    }

    private String normalizeForPrefix(File f) {
        String p = f.getAbsolutePath();
        // Windows/跨平台：统一 separator，便于 startsWith 校验
        p = p.replace('\\', '/');
        // 简单去掉尾部 /
        while (p.length() > 1 && p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        return p;
    }

    /**
     * @param root 展示根目录
     * @param child 待展示文件
     * @return 相对路径，根目录外的文件返回绝对路径；统一使用正斜杠
     */
    public static String relativize(File root, File child) {
        String r = root.getAbsolutePath().replace('\\', '/');
        String c = child.getAbsolutePath().replace('\\', '/');
        if (c.startsWith(r)) {
            String s = c.substring(r.length());
            if (s.startsWith("/")) {
                s = s.substring(1);
            }
            return s;
        }
        return c;
    }

    /**
     * @param f 用于遍历去重的文件，可为空
     * @return 规范路径，无法解析时返回绝对路径，空文件返回空串
     */
    public static String safeCanonical(File f) {
        if (f == null) {
            return "";
        }
        try {
            return f.getCanonicalPath();
        } catch (Exception e) {
            return f.getAbsolutePath();
        }
    }

    /**
     * 匹配 * 和 ?，统一路径分隔符；* 可跨目录。
     *
     * @param pattern 通配规则，空值不匹配
     * @param text 待匹配路径，空值按空串处理
     * @return 是否匹配
     */
    public static boolean wildcardMatch(String pattern, String text) {
        if (pattern == null) {
            return false;
        }
        if (text == null) {
            text = "";
        }
        // 统一分隔符
        text = text.replace('\\', '/');
        pattern = pattern.replace('\\', '/');

        int p = 0;
        int t = 0;
        int star = -1;
        int mark = -1;

        while (t < text.length()) {
            if (p < pattern.length() && (pattern.charAt(p) == '?' || pattern.charAt(p) == text.charAt(t))) {
                p++;
                t++;
                continue;
            }
            if (p < pattern.length() && pattern.charAt(p) == '*') {
                star = p;
                p++;
                mark = t;
                continue;
            }
            if (star != -1) {
                // 上一次星号多消费一个字符后，重试其后的规则。
                p = star + 1;
                mark++;
                t = mark;
                continue;
            }
            return false;
        }

        while (p < pattern.length() && pattern.charAt(p) == '*') {
            p++;
        }
        return p == pattern.length();
    }

    /**
     * @param rel 相对路径
     * @param patterns 排除规则，可为空
     * @return 是否命中任一非空规则
     */
    public static boolean matchesAny(String rel, List<String> patterns) {
        if (patterns == null || patterns.isEmpty()) {
            return false;
        }
        String text = rel == null ? "" : rel;
        for (String p : patterns) {
            if (p == null || p.trim().isEmpty()) {
                continue;
            }
            if (wildcardMatch(p, text)) {
                return true;
            }
        }
        return false;
    }

    /**
     * @param excludePatterns 逗号分隔的排除规则
     * @return 去掉首尾空白与空项后的规则
     */
    public static List<String> parseExcludePatterns(String excludePatterns) {
        List<String> out = new ArrayList<>();
        if (excludePatterns == null || excludePatterns.trim().isEmpty()) {
            return out;
        }
        String[] arr = excludePatterns.split(",");
        for (String s : arr) {
            String p = s == null ? null : s.trim();
            if (p == null || p.isEmpty()) {
                continue;
            }
            out.add(p);
        }
        return out;
    }
}

