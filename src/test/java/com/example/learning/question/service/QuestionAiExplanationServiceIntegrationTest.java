package com.example.learning.question.service;

import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionOption;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.QuestionAiExplanationRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.codec.ServerSentEvent;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * AI答案解析（流式）集成测试：实际调用中转站API。
 * 需要 .env 提供 AI_API_KEY，网络可用；首字可达1分钟，超时 180 秒。
 * 默认禁用，需要测试时手动移除 @Disabled 注解。
 *
 * <p>必须继承 {@link AbstractMySqlRedisIntegrationTest}：本类会写入 question / question_option，
 * 若不继承，数据源会静默回落到 {@code application.yml} 的 {@code ${DB_HOST:localhost}} 默认值，
 * 也就是开发者本机的真实开发库。移除 {@code @Disabled} 时这一点尤其致命。</p>
 */
@SpringBootTest
@Disabled("集成测试会实际调用API，默认禁用。需要测试时移除此注解")
class QuestionAiExplanationServiceIntegrationTest extends AbstractMySqlRedisIntegrationTest {

    @Autowired
    private QuestionAiExplanationService explanationService;

    @Autowired
    private QuestionRepository questionRepository;

    @Autowired
    private QuestionOptionRepository optionRepository;

    @Autowired
    private QuestionAiExplanationRepository explanationRepository;

    private Question testQuestion;

    @BeforeEach
    void setUp() {
        testQuestion = new Question();
        testQuestion.setType(QuestionType.SINGLE);
        testQuestion.setContent("在Java中，以下哪个关键字用于定义接口？");
        testQuestion.setAnswer("B");
        testQuestion.setAnalysis("interface关键字用于定义接口");
        testQuestion = questionRepository.save(testQuestion);

        String[][] options = {{"A", "class"}, {"B", "interface"}, {"C", "extends"}, {"D", "implements"}};
        for (String[] o : options) {
            QuestionOption option = new QuestionOption();
            option.setQuestionId(testQuestion.getId());
            option.setLabel(o[0]);
            option.setContent(o[1]);
            optionRepository.save(option);
        }
    }

    @AfterEach
    void tearDown() {
        explanationRepository.findByQuestionIdAndUserAnswer(testQuestion.getId(), "A")
                .ifPresent(explanationRepository::delete);
        optionRepository.findByQuestionIdOrderByLabelAsc(testQuestion.getId())
                .forEach(optionRepository::delete);
        questionRepository.delete(testQuestion);
    }

    @Test
    @Timeout(value = 180, unit = TimeUnit.SECONDS)
    void streamExplanation_wrongAnswer_producesMarkdownAndCaches() {
        List<ServerSentEvent<String>> events = explanationService
                .streamExplanation(testQuestion.getId(), "A")
                .collectList()
                .block();

        assertNotNull(events);
        assertEquals("done", events.get(events.size() - 1).event());

        String full = events.stream()
                .filter(e -> "delta".equals(e.event()) || "cached".equals(e.event()))
                .map(ServerSentEvent::data)
                .reduce("", String::concat);
        assertFalse(full.isBlank(), "应生成非空解析");
        assertTrue(full.contains("##"), "应为分节 Markdown");

        // 二次调用应命中缓存（cached 事件）
        List<ServerSentEvent<String>> second = explanationService
                .streamExplanation(testQuestion.getId(), "A")
                .collectList()
                .block();
        assertNotNull(second);
        assertEquals("cached", second.get(0).event());
    }
}
