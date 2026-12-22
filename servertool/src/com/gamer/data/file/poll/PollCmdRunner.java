package com.gamer.data.file.poll;

import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import com.gamer.data.file.cmd.SvnUpdate;
import com.gamer.data.file.job.Pipe;
import com.gamer.data.process.ProcessOptions;
import com.gamer.data.process.ProcessRunner;

/** 执行一轮；命中或手动停止时结束当前进程树。 */
final class PollCmdRunner {
    private PollCmdRunner() {}

    /** @return 本轮是否命中关键字 */
    static boolean runOnce(PollCmdTask task) throws Exception {
        String needle = task.keyword.toLowerCase(Locale.ROOT);
        AtomicBoolean hit = new AtomicBoolean();
        AtomicBoolean conflictStop = new AtomicBoolean();
        String command = SvnUpdate.executable(task.command);
        ProcessOptions options = new ProcessOptions().workDirectory(task.workDir).nullInput(true)
            .charset(Pipe.cmdCs()).stopWhen(() -> task.cancelled.get() || hit.get() || conflictStop.get());
        int exit = ProcessRunner.run(Arrays.asList("cmd", "/c", command), options, line -> {
            if (SvnUpdate.classify(line) == SvnUpdate.PROMPT) {
                if (conflictStop.compareAndSet(false, true)) {
                    PollCmdUi.append(task, line);
                    PollCmdUi.append(task, "更新停在冲突选择上，本轮结束");
                }
                return;
            }
            PollCmdUi.append(task, line);
            if (line.toLowerCase(Locale.ROOT).contains(needle)) {
                hit.set(true);
            }
        });
        PollCmdUi.append(task, "[exit=" + exit + (hit.get() ? ", HIT" : "") + "]");
        return hit.get();
    }
}
