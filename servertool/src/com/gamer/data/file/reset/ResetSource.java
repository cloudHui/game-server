package com.gamer.data.file.reset;

/** 支持监测的重置公告来源。 */
enum ResetSource {
    /** Google Antigravity（接口标识 gemini）。 */
    ANTIGRAVITY("gemini", "Antigravity"),
    /** OpenAI Codex（接口标识 codex）。 */
    CODEX("codex", "Codex");

    /** WhenReset 接口的 provider 字段值。 */
    final String key;
    /** 界面、日志和弹窗展示名。 */
    final String name;

    ResetSource(String key, String name) {
        this.key = key;
        this.name = name;
    }
}
