package com.example.learning.config;

import com.example.learning.ai.config.AiProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.ThreadPoolExecutor;

/**
 * 线程池与定时任务配置：
 * <ul>
 *   <li>streamConsumerExecutor —— 供 Redis Stream 监听容器轮询/分发消息使用；</li>
 *   <li>statsExecutor —— 供统计类接口（如管理端 overview）并行执行多个独立查询。</li>
 *   <li>aiExecutor —— 供文档 AI 抽取等长任务后台执行（HTTP 立即返回，前端轮询状态）。</li>
 *   <li>aiChunkExecutor —— 供分块抽取并行调 AI，线程数即对服务商的并发上限。</li>
 *   <li>@EnableScheduling —— 启用 @Scheduled 定时任务（如 Stream pending 恢复）。</li>
 * </ul>
 * 拒绝策略统一 CallerRuns（高峰期降级为调用线程执行，不丢任务；aiChunkExecutor 例外，
 * 靠排队而非 CallerRuns 保证并发上限）；
 * 优雅关闭等待存量任务完成，避免停机时丢消息/半截统计。
 */
@Configuration
@EnableAsync
@EnableScheduling
public class AsyncConfig {

    public static final String STREAM_CONSUMER_EXECUTOR = "streamConsumerExecutor";
    public static final String STATS_EXECUTOR = "statsExecutor";
    public static final String AI_EXECUTOR = "aiExecutor";
    public static final String AI_CHUNK_EXECUTOR = "aiChunkExecutor";

    @Bean(STREAM_CONSUMER_EXECUTOR)
    public ThreadPoolTaskExecutor streamConsumerExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(200);
        executor.setThreadNamePrefix("stream-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        return executor;
    }

    @Bean(STATS_EXECUTOR)
    public ThreadPoolTaskExecutor statsExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(8);
        executor.setQueueCapacity(100);
        executor.setThreadNamePrefix("stats-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        return executor;
    }

    /** AI 长任务线程池：单次抽取最长 5 分钟，并发收紧避免打爆中转站限流 */
    @Bean(AI_EXECUTOR)
    public ThreadPoolTaskExecutor aiExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(20);
        executor.setThreadNamePrefix("ai-extract-");
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        return executor;
    }

    /**
     * 分块抽取并发池：单个文档的多块并行调 AI，线程数即并发上限
     * （app.ai.extract-concurrency，跨任务全局生效，防触发服务商并发限流）。
     * 队列给足容量让超额的块排队等待，而不是 CallerRuns 突破并发上限。
     */
    @Bean(AI_CHUNK_EXECUTOR)
    public ThreadPoolTaskExecutor aiChunkExecutor(AiProperties aiProperties) {
        int concurrency = Math.max(1, aiProperties.getExtractConcurrency());
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(concurrency);
        executor.setMaxPoolSize(concurrency);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("ai-chunk-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        return executor;
    }
}
