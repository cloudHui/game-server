package com.gamer.data.file.ssh;

import java.util.ArrayList;
import java.util.List;

import com.gamer.data.file.report.Hit;
import com.gamer.data.file.report.LogQuery;

/**
 * 远端列日志、复制压缩。先按文件名时间，再按关键字。不落脚本文件。
 */
public final class ShCmds {

    /** 从文件名取出 yyyy-MM-dd。先认带横线的，再认 8 位数字。 */
    private static final String DAY =
        "day=$(printf '%s\\n' \"$shown\" | awk '{n=$0\n"
            + " if (match(n,/[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]/)) { print substr(n,RSTART,RLENGTH); exit }\n"
            + " if (match(n,/[0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9]/)) {\n"
            + "  raw=substr(n,RSTART,8); mm=substr(raw,5,2)+0; dd=substr(raw,7,2)+0\n"
            + "  if (mm>=1 && mm<=12 && dd>=1 && dd<=31) print substr(raw,1,4) \"-\" substr(raw,5,2) \"-\" substr(raw,7,2)\n"
            + " } exit}')\n";

    /** 按模式决定文件名是否进入时间范围。.gz 先剥掉再认。 */
    private static final String FIT = "fit(){\n"
        + " base=${2##*/}; shown=$base; case $shown in *.gz|*.GZ) shown=${shown%.*};; esac\n"
        + " if [ \"$1\" = out ]; then return 0; fi\n"
        + " case $shown in *.out) return 0;; esac\n"
        + DAY
        + " if [ -n \"$day\" ]; then\n"
        + "  if [ \"$day\" \\< \"$from\" ] || [ \"$day\" \\> \"$to\" ]; then return 1; fi\n"
        + "  return 0\n"
        + " fi\n"
        + " if [ \"$1\" = resin ]; then return 0; fi\n"
        + " case $shown in *.log) return 0;; esac\n"
        + " return 1\n"
        + "}\n";

    /** 无关键字复制原文件；有关键字逐轮筛选，每轮用独立文件，避免重定向清空输入。.gz 筛完再压回去。 */
    private static final String FILL = "fill(){\n"
        + " src=$1; dest=$2\n"
        + " if [ ! -f \"$src\" ] || [ -L \"$src\" ] || [ ! -s \"$src\" ]; then [ -n \"$dest\" ] || echo 0; return 0; fi\n"
        + " if [ \"$nkey\" -eq 0 ]; then\n"
        + "  if [ -n \"$dest\" ]; then mkdir -p -- \"$(dirname -- \"$dest\")\"; cp -- \"$src\" \"$dest\"; else stat -c %s -- \"$src\"; fi\n"
        + "  return 0\n"
        + " fi\n"
        + " case $src in *.gz|*.GZ) gzip -cd -- \"$src\" > \"$work/raw\" || { [ -n \"$dest\" ] || echo 0; return 0; } ;;"
        + " *) cp -- \"$src\" \"$work/raw\";; esac\n"
        + " current=$work/raw; i=0\n"
        + " while [ \"$i\" -lt \"$nkey\" ]; do eval \"kw=\\$key_$i\"; status=0\n"
        + "  match_one \"$kw\" \"$current\" > \"$work/and_$i\" || status=$?\n"
        + "  [ \"$status\" -le 1 ] || exit 1; current=$work/and_$i; i=$((i+1)); done\n"
        + " if [ ! -s \"$current\" ]; then [ -n \"$dest\" ] || echo 0; return 0; fi\n"
        + " if [ -n \"$dest\" ]; then mkdir -p -- \"$(dirname -- \"$dest\")\"; fi\n"
        + " case $src in *.gz|*.GZ)\n"
        + "  if [ -n \"$dest\" ]; then gzip -n -c -- \"$current\" > \"$dest\"; else gzip -n -c -- \"$current\" | wc -c | tr -d '[:space:]'; fi;;\n"
        + " *) if [ -n \"$dest\" ]; then cp -- \"$current\" \"$dest\"; else wc -c < \"$current\" | tr -d '[:space:]'; fi;; esac\n"
        + "}\n";

    /** 扫一个目录。out 只找 nohup*，其余找普通文件。 */
    private static final String SCAN = "scan(){\n"
        + " root=$1; name=$2; mode=$3; nest=$4\n"
        + " if [ ! -d \"$root\" ]; then printf '跳过不存在: %s\\n' \"$root\"; return 0; fi\n"
        + " if [ \"$mode\" = out ]; then find \"$root\" -type f -name 'nohup*' -print > \"$work/cand\"\n"
        + " else find \"$root\" -type f ! -name '$DocumentStore_*' -print > \"$work/cand\"; fi\n"
        + " while IFS= read -r path; do [ -n \"$path\" ] || continue; fit \"$mode\" \"$path\" || continue\n"
        + "  rel=${path#\"$root\"/}; case $rel in *..*|/*) echo \"拒绝 $rel\" >&2; exit 1;; esac\n"
        + "  if [ -n \"$nest\" ]; then arc=\"$name/$nest/$rel\"; else arc=\"$name/$rel\"; fi\n"
        + "  size=$(fill \"$path\" \"\"); [ \"${size:-0}\" -gt 0 ] || continue\n"
        + "  printf 'COPYLOG_HIT\\t%s\\t%s\\t%s\\n' \"$size\" \"$arc\" \"$path\"\n"
        + " done < \"$work/cand\"\n"
        + "}\n";

    /** 复制一个已列出的文件。路径必须落在允许的根下。 */
    private static final String PUT = "put(){\n"
        + " rel=$1; path=$2; case $rel in *..*|/*) echo \"拒绝 $rel\" >&2; exit 1;; esac\n"
        + " allow \"$path\" || { echo \"拒绝 $path\" >&2; exit 1; }\n"
        + " fill \"$path\" \"$stage/$rel\" >/dev/null\n"
        + "}\n";

    /** 关键字是纯数字时加边界，避免当成更长数字的一段。 */
    private static final String MATCH = "match_one(){ cond=$1;file=$2;case $cond in ''|*[!0-9]*)\n"
        + " if [ \"$search\" = rg ]; then rg --no-config --color never --no-heading --no-line-number --encoding none -aF -e \"$cond\" -- \"$file\";"
        + " else grep -aUF -e \"$cond\" -- \"$file\"; fi;;\n"
        + " *) pat=\"(^|[^0-9])$cond([^0-9]|$)\";"
        + " if [ \"$search\" = rg ]; then rg --no-config --color never --no-heading --no-line-number --encoding none -a -e \"$pat\" -- \"$file\";"
        + " else grep -aUE -e \"$pat\" -- \"$file\"; fi;;esac;}\n";

    private ShCmds() {}

    /**
     * 把协议行换成页签上的一行。空行不显示。
     *
     * @param line
     *            远端输出
     * @return 要显示的文字；不显示则空
     */
    public static String show(String line) {
        if (line == null || line.isEmpty()) {
            return null;
        }
        if (line.startsWith("COPYLOG_HIT\t")) {
            Hit hit = Hit.parse(line);
            return hit == null ? line : "文件 " + hit.label();
        }
        if (line.startsWith("COPYLOG_RESULT=")) {
            return "[压缩包] " + line.substring("COPYLOG_RESULT=".length());
        }
        return line;
    }

    /**
     * 列出前写到页签的扫描说明。
     *
     * @param query
     *            查询
     * @return 每条扫描说明
     */
    public static List<String> listNotes(LogQuery query) {
        List<String> notes = new ArrayList<>();
        notes.add("[列出] 文件名日期 " + query.from + " ~ " + query.to);
        if (!query.keywords.isEmpty()) {
            notes.add("[列出] 关键字 " + String.join(" ", query.keywords));
        }
        for (int i = 0; i < query.roots.size(); i++) {
            addNotes(notes, query.roots.get(i));
        }
        return notes;
    }

    /**
     * 单引号引用，拒绝控制字符。
     *
     * @param value
     *            原文
     * @return 引用后
     */
    public static String quote(String value) {
        if (value.indexOf('\0') >= 0 || value.indexOf('\n') >= 0 || value.indexOf('\r') >= 0) {
            throw new IllegalArgumentException("参数不能包含换行或空字符");
        }
        return "'" + value.replace("'", "'\"'\"'") + "'";
    }

    /**
     * 去掉末尾斜杠。
     *
     * @param path
     *            路径
     * @return 无尾斜杠
     */
    public static String trimSlash(String path) {
        if (path == null || path.isEmpty()) {
            throw new IllegalArgumentException("目录为空");
        }
        return path.endsWith("/") ? path.substring(0, path.length() - 1) : path;
    }

    /**
     * 只列出大小，不写入结果目录。
     *
     * @param query
     *            查询
     * @return 远端脚本
     */
    public static String list(LogQuery query) {
        StringBuilder sh = new StringBuilder();
        open(sh, query);
        for (int i = 0; i < query.roots.size(); i++) {
            addScan(sh, query.roots.get(i));
        }
        return sh.toString();
    }

    /**
     * 复制勾选文件并打成 tar.gz。
     *
     * @param query
     *            查询，关键字与列出时相同
     * @param hits
     *            勾选
     * @param stage
     *            本次暂存目录
     * @param tar
     *            压缩包文件名
     * @return 远端脚本
     */
    public static String save(LogQuery query, List<Hit> hits, String stage, String tar) {
        StringBuilder sh = new StringBuilder();
        open(sh, query);
        sh.append("stage=").append(quote(stage)).append('\n');
        sh.append("mkdir -p -- \"$stage\"\n");
        allow(sh, query);
        for (Hit hit : hits) {
            sh.append("put ").append(quote(hit.rel)).append(' ').append(quote(hit.remote)).append('\n');
        }
        sh.append("tar -C \"$stage\" -czf \"$work/out.tar.gz\" .\n");
        sh.append("mv -f -- \"$work/out.tar.gz\" ").append(quote(stage + "/" + tar)).append('\n');
        sh.append("printf 'COPYLOG_RESULT=%s\\n' ").append(quote(stage + "/" + tar)).append('\n');
        return sh.toString();
    }

    /**
     * 删除本次暂存目录。只允许父目录下 pull-14 位时间。
     *
     * @param stage
     *            暂存目录
     * @param parent
     *            父目录
     * @return 远端脚本
     */
    public static String drop(String stage, String parent) {
        return "set -eu\nstage=" + quote(stage) + "\nparent=" + quote(parent) + "\n"
            + "case $stage in \"$parent\"/pull-[0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9][0-9])"
            + " rm -rf -- \"$stage\";; *) echo '路径不是本次暂存目录，未删除' >&2; exit 1;; esac\n";
    }

    /**
     * 公共开头：日期、关键字、临时目录和函数。
     *
     * @param sh
     *            脚本
     * @param query
     *            查询
     */
    private static void open(StringBuilder sh, LogQuery query) {
        sh.append("set -eu\n");
        sh.append("from=").append(quote(query.from)).append('\n');
        sh.append("to=").append(quote(query.to)).append('\n');
        keys(sh, query.keywords);
        sh.append("work=$(mktemp -d)\ntrap 'rm -rf -- \"$work\"' 0\n");
        sh.append("if command -v rg >/dev/null 2>&1; then search=rg;");
        sh.append(" elif command -v grep >/dev/null 2>&1; then search=grep;");
        sh.append(" else echo '未找到 rg 或 grep' >&2; exit 1; fi\n");
        sh.append(MATCH).append(FIT).append(FILL).append(SCAN).append(PUT);
    }

    /**
     * 写入 key_0、key_1…
     *
     * @param sh
     *            脚本
     * @param words
     *            关键字
     */
    private static void keys(StringBuilder sh, List<String> words) {
        sh.append("nkey=").append(words.size()).append('\n');
        for (int i = 0; i < words.size(); i++) {
            sh.append("key_").append(i).append('=').append(quote(words.get(i))).append('\n');
        }
    }

    /**
     * @param notes
     *            输出
     * @param root
     *            服务
     */
    private static void addNotes(List<String> notes, LogQuery.Root root) {
        if (!root.logDir.isEmpty()) {
            notes.add("[列出] 扫描 " + root.logDir);
        }
        if (!root.extra.isEmpty()) {
            notes.add("[列出] 扫描 nohup " + root.extra);
        }
    }

    /**
     * 扫该服务的日志目录和 nohup 目录。
     *
     * @param sh
     *            脚本
     * @param root
     *            服务
     */
    private static void addScan(StringBuilder sh, LogQuery.Root root) {
        if (!root.logDir.isEmpty()) {
            call(sh, root.logDir, root.out, root.resin ? "resin" : "log", "");
        }
        if (!root.extra.isEmpty()) {
            call(sh, root.extra, root.out, "out", "nohup");
        }
    }

    /**
     * 调用 scan。
     *
     * @param sh
     *            脚本
     * @param dir
     *            远端目录
     * @param out
     *            包内目录
     * @param mode
     *            log、resin 或 out
     * @param nest
     *            额外一层，可空
     */
    private static void call(StringBuilder sh, String dir, String out, String mode, String nest) {
        sh.append("scan ").append(quote(dir)).append(' ').append(quote(out)).append(' ').append(quote(mode))
            .append(' ').append(quote(nest)).append('\n');
    }

    /**
     * 允许的根，复制时拒绝跑到这些目录外面。
     *
     * @param sh
     *            脚本
     * @param query
     *            查询
     */
    private static void allow(StringBuilder sh, LogQuery query) {
        sh.append("allow(){ p=$1; while IFS= read -r r; do [ -z \"$r\" ] && continue\n");
        sh.append(" [ \"$p\" = \"$r\" ] && return 0; case $p in \"$r\"/*) return 0;; esac\n");
        sh.append("done <<'END'\n");
        for (int i = 0; i < query.roots.size(); i++) {
            LogQuery.Root root = query.roots.get(i);
            if (!root.logDir.isEmpty()) {
                sh.append(root.logDir).append('\n');
            }
            if (!root.extra.isEmpty()) {
                sh.append(root.extra).append('\n');
            }
        }
        sh.append("END\nreturn 1;}\n");
    }
}
