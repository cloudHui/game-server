package com.gamer.data.file.config;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.gamer.data.file.utils.SysFiles;

/**
 * WindowsTools 与 MCP 共用的本机路径。
 * 取值来自 Desktop/work/tool/config/PathConfig.txt。
 * 界面追加目录或命令后立刻写回该文件。
 */
public final class PathConfig {

    private static final Logger LOGGER = Logger.getLogger(PathConfig.class.getName());

    /** 工作区根目录。 */
    public static String WORKSPACE_DIR;

    /** Server 工程根。 */
    public static String SERVER_DIR;

    /** 设计文档与配置表根。 */
    public static String DOCUMENT_DIR;

    /** 公共工具 Bin。 */
    public static String BIN_DIR;

    /** 公共工具 server 产物目录。 */
    public static String BIN_SERVER_DIR;

    /** servertool 工程目录。 */
    public static String SERVERTOOL_DIR;

    /** common 工程目录。 */
    public static String COMMON_DIR;

    /** common-proto 工程目录。 */
    public static String COMMON_PROTO_DIR;

    /** 配置 Excel 目录。 */
    public static String EXCEL_DIR;

    /** 服务器本地 GD 目录。 */
    public static String GD_DATA_DIR;

    /** 客户端 StreamingAssets 中的 gddata.zip。 */
    public static String CLIENT_GD_ZIP;

    /** 列长 limit 目录。 */
    public static String LIMIT_DIR;

    /**
     * 左侧目录树根节点路径。
     */
    public static final List<String> INITIAL_PATHS = new ArrayList<String>();

    /**
     * 「目录执行 cmd」下拉路径。
     */
    public static final List<String> CMD_PATHS = new ArrayList<String>();

    /**
     * 「目录执行 cmd」命令下拉候选。
     */
    public static final List<String> CMD_COMMANDS = new ArrayList<String>();

    /**
     * 仅快捷按钮使用的命令。
     */
    public static final List<String> QUICK_ONLY_CMD_COMMANDS = new ArrayList<String>();

    /** 路径排序：按 Windows 路径段忽略大小写比较。 */
    private static final Comparator<String> PATH_COMPARATOR = new Comparator<String>() {
        @Override
        public int compare(String path1, String path2) {
            String[] parts1 = path1.split("\\\\");
            String[] parts2 = path2.split("\\\\");
            int minLength = Math.min(parts1.length, parts2.length);
            for (int i = 0; i < minLength; i++) {
                int cmp = parts1[i].compareToIgnoreCase(parts2[i]);
                if (cmp != 0) {
                    return cmp;
                }
            }
            return Integer.compare(parts1.length, parts2.length);
        }
    };

    static {
        load();
    }

    private PathConfig() {}

    /**
     * MCP 按日日志：相对 Server 的 .mcp/log。
     *
     * @param serverDir Server 目录
     * @return 日志目录
     */
    public static File mcpLogDir(File serverDir) {
        return new File(serverDir, ".mcp" + File.separator + "log");
    }

    /**
     * 从 PathConfig.txt 装入。
     */
    public static void load() {
        String text;
        try {
            text = ConfigFiles.require("PathConfig.txt");
        } catch (IOException e) {
            throw new IllegalStateException(e.getMessage());
        }
        Map<String, List<String>> sections = ConfigFiles.sections(text);
        String workspace = ConfigFiles.value(sections, "WORKSPACE_DIR", "").trim();
        if (workspace.isEmpty()) {
            throw new IllegalStateException("PathConfig.txt 缺少 WORKSPACE_DIR");
        }
        applyWorkspace(workspace);
        CLIENT_GD_ZIP = ConfigFiles.value(sections, "CLIENT_GD_ZIP", "");
        fill(INITIAL_PATHS, sections, "tree");
        fill(CMD_PATHS, sections, "cmdpath");
        fillNormalized(QUICK_ONLY_CMD_COMMANDS, sections, "quick");
        fillCommands(sections);
    }

    /**
     * 把当前列表写回 PathConfig.txt。
     */
    public static void save() {
        StringBuilder sb = new StringBuilder();
        sb.append("# 路径与 CMD。改完在 WindowsTools 点「重载配置」。\n");
        sb.append("# WORKSPACE_DIR 变更后，Excel、GD、limit 和各工程目录跟着变。\n");
        sb.append("# 目录树、CMD 目录、CMD 命令按下面的列表，不随工作区自动重算。\n");
        sb.append("[value]\n");
        ConfigFiles.appendValue(sb, "WORKSPACE_DIR", WORKSPACE_DIR);
        ConfigFiles.appendValue(sb, "CLIENT_GD_ZIP", CLIENT_GD_ZIP);
        ConfigFiles.appendLines(sb, "tree", INITIAL_PATHS);
        ConfigFiles.appendLines(sb, "cmdpath", CMD_PATHS);
        ConfigFiles.appendLines(sb, "cmd", CMD_COMMANDS);
        ConfigFiles.appendLines(sb, "quick", QUICK_ONLY_CMD_COMMANDS);
        store("PathConfig.txt", sb.toString());
    }

    /**
     * 由工作区推出工程、Excel、GD、limit 目录。
     *
     * @param workspace 工作区根
     */
    private static void applyWorkspace(String workspace) {
        WORKSPACE_DIR = workspace;
        SERVER_DIR = workspace + "\\Server";
        DOCUMENT_DIR = workspace + "\\Document";
        BIN_DIR = workspace + "\\Common\\Tools\\Bin";
        BIN_SERVER_DIR = BIN_DIR + "\\server";
        SERVERTOOL_DIR = SERVER_DIR + "\\servertool";
        COMMON_DIR = SERVER_DIR + "\\common";
        COMMON_PROTO_DIR = SERVER_DIR + "\\common-proto";
        EXCEL_DIR = DOCUMENT_DIR + "\\DevelopmentGD&ConfigurationExcel\\ConfigurationExcel";
        GD_DATA_DIR = DOCUMENT_DIR + "\\DevelopmentGD&ConfigurationExcel\\GD\\data";
        LIMIT_DIR = BIN_SERVER_DIR + "\\limit";
    }

    /**
     * 用文件里的一段填列表。没有这段就是空。
     *
     * @param target 运行时列表
     * @param sections 分段
     * @param name 段名
     */
    private static void fill(List<String> target, Map<String, List<String>> sections, String name) {
        target.clear();
        List<String> lines = ConfigFiles.lines(sections, name);
        for (int i = 0; i < lines.size(); i++) {
            target.add(lines.get(i));
        }
    }

    /**
     * 快捷命令去掉多余空白。
     *
     * @param target 运行时列表
     * @param sections 分段
     * @param name 段名
     */
    private static void fillNormalized(List<String> target, Map<String, List<String>> sections, String name) {
        target.clear();
        List<String> lines = ConfigFiles.lines(sections, name);
        for (int i = 0; i < lines.size(); i++) {
            String normalized = lines.get(i).trim().replaceAll("\\s+", " ");
            if (!normalized.isEmpty() && !target.contains(normalized)) {
                target.add(normalized);
            }
        }
    }

    /**
     * CMD 下拉命令。文件里的快捷专用命令会被丢掉。
     *
     * @param sections 分段
     */
    private static void fillCommands(Map<String, List<String>> sections) {
        CMD_COMMANDS.clear();
        List<String> lines = ConfigFiles.lines(sections, "cmd");
        for (int i = 0; i < lines.size(); i++) {
            addCommand(lines.get(i));
        }
    }

    /**
     * @param command 命令
     */
    private static void addCommand(String command) {
        if (command == null) {
            return;
        }
        String normalized = command.trim().replaceAll("\\s+", " ");
        if (normalized.isEmpty() || isQuickOnlyCmdCommand(normalized) || CMD_COMMANDS.contains(normalized)) {
            return;
        }
        CMD_COMMANDS.add(normalized);
    }

    /**
     * 是否为仅快捷按钮使用的命令。
     *
     * @param command 命令原文
     * @return true 表示快捷专用
     */
    public static boolean isQuickOnlyCmdCommand(String command) {
        if (command == null) {
            return false;
        }
        String normalized = command.trim().replaceAll("\\s+", " ");
        return QUICK_ONLY_CMD_COMMANDS.contains(normalized);
    }

    /**
     * 将路径加入 CMD 下拉列表并写回文件。
     *
     * @param path 工作目录
     */
    public static void ensureCmdPathListed(String path) {
        if (path == null || path.trim().isEmpty()) {
            return;
        }
        String absPath = new File(path).getAbsolutePath();
        if (!CMD_PATHS.contains(absPath)) {
            CMD_PATHS.add(absPath);
            CMD_PATHS.sort(PATH_COMPARATOR);
            save();
        }
    }

    /**
     * 将命令加入 CMD 命令下拉列表并写回文件。快捷专用命令忽略。
     *
     * @param command CMD 命令
     */
    public static void ensureCmdCommandListed(String command) {
        if (command == null || command.trim().isEmpty()) {
            return;
        }
        int before = CMD_COMMANDS.size();
        addCommand(command);
        if (CMD_COMMANDS.size() != before) {
            save();
        }
    }

    /**
     * @return 固定配置 Excel 目录
     */
    public static File excelDir() {
        return new File(EXCEL_DIR);
    }

    /**
     * @return 服务器本地 GD 目录
     */
    public static File gdDataDir() {
        return new File(GD_DATA_DIR);
    }

    /**
     * @return 客户端 gddata.zip
     */
    public static File clientGdZip() {
        return new File(CLIENT_GD_ZIP);
    }

    /**
     * @return gddata.zip 所在目录
     */
    public static File clientGdZipDir() {
        return clientGdZip().getParentFile();
    }

    /**
     * @return 列长 limit 目录
     */
    public static File limitDir() {
        return new File(LIMIT_DIR);
    }

    /**
     * 客户端运行缓存目录。用用户主目录拼路径，不写死本机用户名。
     *
     * @return LocalLow 下 KingdomWarships/data
     */
    public static File clientLocalLowDataDir() {
        return SysFiles.home("AppData/LocalLow/Fast/KingdomWarships/data");
    }

    /**
     * @param name 文件名
     * @param text 全文
     */
    private static void store(String name, String text) {
        try {
            ConfigFiles.write(ConfigFiles.file(name), text);
        } catch (IOException e) {
            LOGGER.log(Level.WARNING, "写入 " + name + " 失败", e);
        }
    }
}
