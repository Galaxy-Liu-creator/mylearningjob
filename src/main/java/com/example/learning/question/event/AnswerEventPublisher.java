package com.example.learning.question.event;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

import java.util.Map;

/**
 * 判分事件生产者：监听 question 模块内部的 {@link AnswerGradedEvent}，
 * 在判分事务【提交后】把消息 XADD 到 Redis Stream，由 study 模块的消费组异步消费维护错题本。
 *
 * <p>依赖方向保持单向：question 只负责往队列里投递，不感知任何下游（不 import study）。
 * AFTER_COMMIT 保证消费者读到消息时 answer_record 一定已落库。
 */
@Component
public class AnswerEventPublisher {

    /** 判分结果 Stream key */
    public static final String STREAM_KEY = "learning:stream:answer-graded";

    public static final String FIELD_USER_ID = "userId";
    public static final String FIELD_QUESTION_ID = "questionId";
    public static final String FIELD_RECORD_ID = "recordId";
    public static final String FIELD_CORRECT = "correct";

    private static final Logger log = LoggerFactory.getLogger(AnswerEventPublisher.class);

    private final StringRedisTemplate redisTemplate;

    public AnswerEventPublisher(StringRedisTemplate redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onAnswerGraded(AnswerGradedEvent event) {
        if (event.correct() == null) {
            return;
        }
        Map<String, String> body = Map.of(
                FIELD_USER_ID, String.valueOf(event.userId()),
                FIELD_QUESTION_ID, String.valueOf(event.questionId()),
                FIELD_RECORD_ID, String.valueOf(event.recordId()),
                FIELD_CORRECT, String.valueOf(event.correct()));
        try {
            redisTemplate.opsForStream()
                    .add(StreamRecords.mapBacked(body).withStreamKey(STREAM_KEY));
        } catch (Exception e) {
            // 事务已提交，投递失败不影响主流程（答题结果已返回），仅记录告警
            log.error("XADD {} failed, event={}", STREAM_KEY, event, e);
        }
    }
}
