package com.mohistmc.academy.benchmark;

import com.mojang.logging.LogUtils;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.management.ManagementFactory;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Locale;

/**
 * 测量必须在游戏里运行的代码的耗时和内存分配。各次运行的耗时可能相差一倍，只应在同一台
 * 机器上对比；内存分配的数字基本可以复现。
 */
public final class Bench {
    private static final com.sun.management.ThreadMXBean THREADS =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final Path RESULTS = Path.of("benchmark-results.txt");
    private static final int ROUNDS = 7;

    private Bench() {}

    public record Sample(double micros, long bytes) {}

    /** 先空跑 {@code warmup} 次，再取多轮（每轮 {@code iterations} 次）的中位数。 */
    public static Sample measure(int warmup, int iterations, Runnable body) {
        for (int i = 0; i < warmup; i++) body.run();
        double[] micros = new double[ROUNDS];
        long bytes = 0;
        for (int round = 0; round < ROUNDS; round++) {
            Sample sample = time(iterations, body);
            micros[round] = sample.micros;
            bytes = sample.bytes;
        }
        return new Sample(median(micros, ROUNDS), bytes);
    }

    /** 跑一轮，返回单次调用的平均值，不做预热。 */
    public static Sample time(int iterations, Runnable body) {
        long thread = Thread.currentThread().threadId();
        long bytes = THREADS.getThreadAllocatedBytes(thread), start = System.nanoTime();
        for (int i = 0; i < iterations; i++) body.run();
        long nanos = System.nanoTime() - start;
        return new Sample(nanos / 1000.0 / iterations,
                (THREADS.getThreadAllocatedBytes(thread) - bytes) / iterations);
    }

    public static double median(double[] values, int count) {
        double[] sorted = Arrays.copyOf(values, count);
        Arrays.sort(sorted);
        return count == 0 ? 0 : sorted[count / 2];
    }

    public static void report(String name, Sample sample) {
        line(String.format(Locale.ROOT, "%-52s %10.2f us %10d B", name, sample.micros, sample.bytes));
    }

    public static void line(String text) {
        LogUtils.getLogger().info("BENCH {}", text);
        try {
            Files.writeString(RESULTS, text + System.lineSeparator(), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }
}
