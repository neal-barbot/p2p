package com.babata.chip.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;

import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

@Configuration
@EnableAsync
public class AsyncConfig {

    /**
     * SSE 流式任务专用线程池，避免占用 ForkJoinPool 公共池。
     * 队列满时回退调用方线程执行（SSE 场景下可接受，避免任务丢失）。
     */
    @Bean(name = "sseTaskExecutor", destroyMethod = "shutdown")
    public Executor sseTaskExecutor() {
        AtomicInteger seq = new AtomicInteger();
        return new ThreadPoolExecutor(
                4, 16,
                60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(100),
                r -> {
                    Thread t = new Thread(r, "sse-worker-" + seq.incrementAndGet());
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.CallerRunsPolicy());
    }

    /**
     * PDF 解析预热专用线程池（pdfplumber + PDFBox 纯文本）。
     * pdfplumber 会为每份 PDF 建立布局对象，内存峰值随页数增长。生产服务器只有 2 核 / 1.8 GB，
     * 因此限制为单并发，避免多份大 datasheet 同时解析导致 JVM 与 Python 进程争抢内存。
     */
    @Bean(name = "pdfWarmupExecutor", destroyMethod = "shutdown")
    public Executor pdfWarmupExecutor() {
        AtomicInteger seq = new AtomicInteger();
        return new ThreadPoolExecutor(
                1, 1,
                60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(20),
                r -> {
                    Thread t = new Thread(r, "pdf-warmup-" + seq.incrementAndGet());
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.CallerRunsPolicy());
    }

    /**
     * compare 预热任务专用线程池：单任务可能阻塞数分钟（pi 调用），
     * 必须隔离，避免拖垮 ForkJoinPool 公共池。池满时任务由调用方线程同步执行，
     * 配合 submitTask 的 PENDING 状态不会丢失。
     */
    @Bean(name = "chipComparePreheatExecutor", destroyMethod = "shutdown")
    public Executor chipComparePreheatExecutor() {
        AtomicInteger seq = new AtomicInteger();
        return new ThreadPoolExecutor(
                2, 2,
                60L, TimeUnit.SECONDS,
                new LinkedBlockingQueue<>(50),
                r -> {
                    Thread t = new Thread(r, "chip-preheat-" + seq.incrementAndGet());
                    t.setDaemon(true);
                    return t;
                },
                new ThreadPoolExecutor.CallerRunsPolicy());
    }
}
