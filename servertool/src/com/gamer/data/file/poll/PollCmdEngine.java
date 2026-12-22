package com.gamer.data.file.poll;

/** 每次会话独立执行，上一轮结束后再计间隔，不占用公共调度线程。 */
final class PollCmdEngine {
    private PollCmdEngine() {}

    /** 启动轮询；进程清理和日志完成后才通知界面恢复开始按钮。 */
    static void start(PollCmdTask task, Runnable finished) {
        Thread worker = new Thread(() -> run(task, finished), "poll-cmd");
        worker.setDaemon(true);
        worker.start();
    }

    private static void run(PollCmdTask task, Runnable finished) {
        try {
            while (!task.cancelled.get()) {
                PollCmdUi.setStatus(task, "执行中");
                PollCmdUi.append(task, "---- " + task.command + " ----");
                task.logView.runCount++;
                if (PollCmdRunner.runOnce(task)) {
                    if (!task.cancelled.get()) {
                        PollCmdUi.setStatus(task, "已完成（命中关键字）");
                        PollCmdUi.notifyHit(task);
                        return;
                    }
                    break;
                }
                if (!task.cancelled.get()) {
                    PollCmdUi.setStatus(task, "等待 " + task.intervalSec + "s");
                    task.awaitNext();
                }
            }
            PollCmdUi.setStatus(task, "已停止");
        } catch (Exception e) {
            PollCmdUi.append(task, "[error] " + e.getMessage());
            PollCmdUi.setStatus(task, "失败：" + e.getMessage());
        } finally {
            finished.run();
        }
    }
}
