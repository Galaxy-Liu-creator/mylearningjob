package com.example.learning.study.service;

import com.example.learning.config.AsyncConfig;
import com.example.learning.question.event.AnswerEventPublisher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.SmartLifecycle;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.stream.StreamMessageListenerContainer;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;

/**
 * 错题本 Stream 消费者：以消费组 {@code wrong-book-group} 订阅
 * {@code learning:stream:answer-graded}，异步 upsert 错题本。
 *
 * <ul>
 *   <li>手动 ACK：处理成功才 XACK；处理异常不 ACK，消息留在 PENDING 列表等待重试/认领；</li>
 *   <li>启动时自动创建消费组（捕获 BUSYGROUP 幂等）；</li>
 *   <li>消费线程跑在 {@code streamConsumerExecutor} 线程池（stream- 前缀）。</li>
 * </ul>
 */
@Component
public class WrongBookStreamConsumer implements SmartLifecycle {

    public static final String GROUP = "wrong-book-group";

    private static final Logger log = LoggerFactory.getLogger(WrongBookStreamConsumer.class);

    private final RedisConnectionFactory connectionFactory;
    private final StringRedisTemplate redisTemplate;
    private final WrongBookService wrongBookService;
    private final ThreadPoolTaskExecutor streamConsumerExecutor;

    private StreamMessageListenerContainer<String, MapRecord<String, String, String>> container;
    private volatile boolean running;
    private volatile boolean stopping;

    public WrongBookStreamConsumer(RedisConnectionFactory connectionFactory,
                                   StringRedisTemplate redisTemplate,
                                   WrongBookService wrongBookService,
                                   @Qualifier(AsyncConfig.STREAM_CONSUMER_EXECUTOR)
                                   ThreadPoolTaskExecutor streamConsumerExecutor) {
        this.connectionFactory = connectionFactory;
        this.redisTemplate = redisTemplate;
        this.wrongBookService = wrongBookService;
        this.streamConsumerExecutor = streamConsumerExecutor;
    }

    @Override
    public void start() {
        stopping = false;
        createGroupIfAbsent();

        StreamMessageListenerContainer.StreamMessageListenerContainerOptions<String, MapRecord<String, String, String>> options =
                StreamMessageListenerContainer.StreamMessageListenerContainerOptions.builder()
                        .executor(streamConsumerExecutor)
                        .pollTimeout(Duration.ofSeconds(2))
                        .build();
        container = StreamMessageListenerContainer.create(connectionFactory, options);

        StreamMessageListenerContainer.ConsumerStreamReadRequest<String> readRequest =
                StreamMessageListenerContainer.StreamReadRequest
                        .builder(StreamOffset.create(AnswerEventPublisher.STREAM_KEY, ReadOffset.lastConsumed()))
                        .consumer(Consumer.from(GROUP, consumerName()))
                        .autoAcknowledge(false)
                        .cancelOnError(t -> false)
                        .errorHandler(t -> {
                            if (stopping) {
                                log.debug("answer-graded stream poll closed during shutdown: {}",
                                        t.getClass().getSimpleName());
                            } else {
                                log.error("answer-graded stream poll error", t);
                            }
                        })
                        .build();
        container.register(readRequest, this::onMessage);
        container.start();
        running = true;
        log.info("WrongBookStreamConsumer started: stream={}, group={}, consumer={}",
                AnswerEventPublisher.STREAM_KEY, GROUP, consumerName());
    }

    /** 处理成功 → ACK；异常不 ACK（留在 PENDING，等待重试 / XCLAIM） */
    private void onMessage(MapRecord<String, String, String> record) {
        try {
            Map<String, String> value = record.getValue();
            Long userId = Long.valueOf(value.get(AnswerEventPublisher.FIELD_USER_ID));
            Long questionId = Long.valueOf(value.get(AnswerEventPublisher.FIELD_QUESTION_ID));
            boolean correct = Boolean.parseBoolean(value.get(AnswerEventPublisher.FIELD_CORRECT));

            wrongBookService.applyGradedAnswer(userId, questionId, correct);

            redisTemplate.opsForStream()
                    .acknowledge(AnswerEventPublisher.STREAM_KEY, GROUP, record.getId());
        } catch (Exception e) {
            log.error("consume answer-graded message failed (no ACK, left pending): id={}, value={}",
                    record.getId(), record.getValue(), e);
        }
    }

    /** 应用首启 / 流不存在时自动建组（MKSTREAM）；组已存在的 BUSYGROUP 幂等忽略 */
    private void createGroupIfAbsent() {
        try {
            redisTemplate.opsForStream()
                    .createGroup(AnswerEventPublisher.STREAM_KEY, ReadOffset.from("0"), GROUP);
            log.info("created consumer group {} on {}", GROUP, AnswerEventPublisher.STREAM_KEY);
        } catch (RedisSystemException e) {
            if (isBusyGroup(e)) {
                log.debug("consumer group {} already exists", GROUP);
            } else {
                throw e;
            }
        }
    }

    private boolean isBusyGroup(Throwable t) {
        for (Throwable cur = t; cur != null; cur = cur.getCause()) {
            if (cur.getMessage() != null && cur.getMessage().contains("BUSYGROUP")) {
                return true;
            }
        }
        return false;
    }

    public String consumerName() {
        try {
            return InetAddress.getLocalHost().getHostName();
        } catch (Exception e) {
            return "consumer-" + UUID.randomUUID();
        }
    }

    @Override
    public void stop() {
        stopping = true;
        running = false;
        if (container != null) {
            container.stop();
        }
    }

    @Override
    public boolean isRunning() {
        return running;
    }
}
