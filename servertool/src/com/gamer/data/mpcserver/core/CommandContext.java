package com.gamer.data.mpcserver.core;

import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.gamer.data.log.Log;

/** 所有工具共用的运行上下文。 */
public class CommandContext {
    private final ObjectMapper mapper;
    private final Log log;
    private final Map<String, DbDefaults> databases;
    private final FileSandbox files;
    private final RedisDefaults redis;
    private final GitDefaults git;

    /**
     * @param mapper JSON 解析器
     * @param log 日志
     * @param databases local/test 连接
     * @param files 文件沙箱
     * @param redis Redis 连接
     * @param git Git 默认目录
     */
    public CommandContext(ObjectMapper mapper, Log log, Map<String, DbDefaults> databases, FileSandbox files,
        RedisDefaults redis, GitDefaults git) {
        this.mapper = mapper;
        this.log = log;
        this.databases = databases;
        this.files = files;
        this.redis = redis;
        this.git = git;
    }

    public ObjectMapper mapper() {
        return mapper;
    }

    public Log log() {
        return log;
    }


    public DbDefaults dbDefaults(String target) {
        return databases == null ? null : databases.get(target);
    }

    public FileSandbox fileSandbox() {
        return files;
    }

    public RedisDefaults redisDefaults() {
        return redis;
    }

    public GitDefaults gitDefaults() {
        return git;
    }
}
