package com.example.learning.study.service;

import com.example.learning.question.event.AnswerEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.PendingMessage;
import org.springframework.data.redis.connection.stream.PendingMessagesSummary;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.List;

/**
 * Redis Stream pending 消息恢复定时任务：
 * 每 2 分钟扫描一次 pending 列表，将超时（5 分钟未 ACK）的消息 XCLAIM 给当前消费者重新处理。
 *
 * <p>防止消费者宕机导致消息永久停滞在 PENDING 列表。配合 {@link WrongBookStreamConsumer} 使用。
 */
@Component
public class StreamPendingRecovery {

    private static final Logger log = LoggerFactory.getLogger(StreamPendingRecovery.class);
    private static final Duration IDLE_THRESHOLD = Duration.ofMinutes(5);
    private static final int MAX_BATCH = 10;

    private final StringRedisTemplate redisTemplate;
    private final WrongBookStreamConsumer consumer;

    public StreamPendingRecovery(StringRedisTemplate redisTemplate,
                                 WrongBookStreamConsumer consumer) {
        this.redisTemplate = redisTemplate;
        this.consumer = consumer;
    }

    @Scheduled(fixedRate = 120_000, initialDelay = 60_000) // 每 2 分钟，首次延迟 1 分钟
    public void recoverPending() {
        try {
            PendingMessagesSummary summary = redisTemplate.opsForStream()
                    .pending(AnswerEventPublisher.STREAM_KEY, WrongBookStreamConsumer.GROUP);

            if (summary == null || summary.getTotalPendingMessages() == 0) {
                return;
            }

            // 查询组内所有消费者的 pending 消息（前 MAX_BATCH 条）
            var pendingMessages = redisTemplate.opsForStream()
                    .pending(AnswerEventPublisher.STREAM_KEY,
                            Consumer.from(WrongBookStreamConsumer.GROUP, consumer.consumerName()),
                            Range.unbounded(),
                            MAX_BATCH);

            if (pendingMessages == null || pendingMessages.isEmpty()) {
                return;
            }

            long idleMs = IDLE_THRESHOLD.toMillis();
            List<PendingMessage> stale = pendingMessages.stream()
                    .filter(m -> m.getElapsedTimeSinceLastDelivery().toMillis() > idleMs)
                    .toList();

            if (stale.isEmpty()) {
                return;
            }

            log.info("Found {} pending messages idle > {}ms, claiming to {}",
                    stale.size(), idleMs, consumer.consumerName());

            for (PendingMessage msg : stale) {
                try {
                    redisTemplate.opsForStream().claim(
                            AnswerEventPublisher.STREAM_KEY,
                            WrongBookStreamConsumer.GROUP,
                            consumer.consumerName(),
                            Duration.ofSeconds(30),
                            RecordId.of(msg.getIdAsString())
                    );
                } catch (Exception e) {
                    log.warn("Failed to claim message {}: {}", msg.getIdAsString(), e.getMessage());
                }
            }
        } catch (Exception e) {
            log.error("Pending recovery failed", e);
        }
    }
}
