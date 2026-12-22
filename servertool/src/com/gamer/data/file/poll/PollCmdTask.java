package com.gamer.data.file.poll;

import java.io.File;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import com.gamer.data.file.cmd.TaskLogView;

/** 一次轮询会话，参数启动时快照，日志复用常驻页签。 */
final class PollCmdTask {
    /** 工作目录。 */
    final File workDir;
    /** CMD 命令。 */
    final String command;
    /** 每轮结束后的等待秒数。 */
    final int intervalSec;
    /** 期望关键字。 */
    final String keyword;
    /** 所属的常驻日志。 */
    final TaskLogView logView;
    /** 停止标记，同时用于唤醒间隔等待。 */
    final AtomicBoolean cancelled = new AtomicBoolean();

    PollCmdTask(File workDir, String command, int intervalSec, String keyword, TaskLogView logView) {
        this.workDir = workDir;
        this.command = command;
        this.intervalSec = intervalSec;
        this.keyword = keyword;
        this.logView = logView;
    }

    /** 停止后续执行，并立即唤醒间隔等待；当前进程由执行器清理。 */
    synchronized void cancel() {
        cancelled.set(true);
        notifyAll();
    }

    /** 等待下一轮；使用截止时间避免虚假唤醒提前执行。 */
    synchronized void awaitNext() throws InterruptedException {
        long deadline = System.nanoTime() + intervalSec * 1_000_000_000L;
        long remaining;
        while (!cancelled.get() && (remaining = deadline - System.nanoTime()) > 0) {
            TimeUnit.NANOSECONDS.timedWait(this, remaining);
        }
    }
}
