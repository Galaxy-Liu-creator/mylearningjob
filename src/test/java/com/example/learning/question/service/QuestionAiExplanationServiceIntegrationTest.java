package com.example.learning.question.service;

import com.example.learning.ai.config.AiProperties;
import com.example.learning.ai.dto.SaveAiProviderRequest;
import com.example.learning.ai.service.UserAiConfigService;
import com.example.learning.question.entity.Question;
import com.example.learning.question.entity.QuestionOption;
import com.example.learning.question.entity.QuestionType;
import com.example.learning.question.repository.QuestionAiExplanationRepository;
import com.example.learning.question.repository.QuestionOptionRepository;
import com.example.learning.question.repository.QuestionRepository;
import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * AI答案解析（流式）集成测试：实际调用中转站API。
 * 需要 .env 提供 AI_API_KEY，网络可用；首字可达1分钟，超时 180 秒。
 * 默认不进入普通 test；只有 {@code AI_INTEGRATION=true ./gradlew aiIntegrationTest} 才运行。
 *
 * <p>必须继承 {@link AbstractMySqlRedisIntegrationTest}：本类会写入 question / question_option，
 * 若不继承，数据源会静默回落到 {@code application.yml} 的 {@code ${DB_HOST:localhost}} 默认值，
 * 也就是开发者本机的真实开发库。启用 live 任务时这一点尤其致命。</p>
 */
@SpringBootTest
@Transactional
@Tag("ai-integration")
@EnabledIfEnvironmentVariable(named = "AI_INTEGRATION", matches = "true")
class QuestionAiExplanationServiceIntegrationTest extends AbstractMySqlRedisIntegrationTest {

    @Autowired
    private QuestionAiExplanationService explanationService;

    @Autowired
    private QuestionRepository questionRepository;

    @Autowired
    private QuestionOptionRepository optionRepository;

    @Autowired
    private QuestionAiExplanationRepository explanationRepository;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private UserAiConfigService userAiConfigService;

    @Autowired
    private AiProperties aiProperties;

    private Question testQuestion;
    private Long testUserId;

    @BeforeEach
    void setUp() {
        User u = new User();
        u.setUsername("aiint" + System.nanoTime());
        u.setPassword("unused-hash");
        u.setRole("ROLE_USER");
        u.setStatus(1);
        testUserId = userRepository.save(u).getId();

        userAiConfigService.createProvider(testUserId, new SaveAiProviderRequest(
                "Integration Provider",
                "openai",
                aiProperties.getBaseUrl(),
                aiProperties.getApiKey(),
                List.of(aiProperties.getModel()),
                true));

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

    @Test
    @Timeout(value = 180, unit = TimeUnit.SECONDS)
    void streamExplanation_wrongAnswer_producesMarkdownAndCaches() {
        List<ServerSentEvent<String>> events = explanationService
                .streamExplanation(testUserId, testQuestion.getId(), "A")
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
                .streamExplanation(testUserId, testQuestion.getId(), "A")
                .collectList()
                .block();
        assertNotNull(second);
        assertEquals("cached", second.get(0).event());
    }
}
