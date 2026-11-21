package com.example.learning.support;

import com.example.learning.ai.client.AiClient;
import com.example.learning.ai.config.AiProperties;
import com.example.learning.ai.dto.AiCallTarget;
import com.example.learning.file.service.MalwareScanner;
import com.example.learning.user.dto.BindingChannel;
import com.example.learning.user.service.sender.CodeSender;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Flux;

import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

/**
 * 需要 Spring 上下文而不应访问 AI、SMTP 或 clamd 的测试显式 {@code @Import} 本配置。
 * 它绝不自动扫描或进入生产配置；真实外部服务测试仍由独立 Gradle 任务执行。
 */
@TestConfiguration(proxyBeanMethods = false)
public class ControlledExternalServicesTestConfiguration {

    @Bean
    @Primary
    public ControllableAiClient controllableAiClient() {
        return new ControllableAiClient();
    }

    @Bean
    @Primary
    public RecordingCodeSender recordingCodeSender() {
        return new RecordingCodeSender();
    }

    @Bean
    @Primary
    public ControllableMalwareScanner controllableMalwareScanner() {
        return new ControllableMalwareScanner();
    }

    public static final class ControllableAiClient extends AiClient {

        private final AtomicReference<Function<AiCall, String>> responder =
                new AtomicReference<>(call -> "test-ai-response");
        private final List<AiCall> calls = new CopyOnWriteArrayList<>();

        ControllableAiClient() {
            super(WebClient.builder().baseUrl("http://test.invalid").build(), testProperties(), new ObjectMapper());
        }

        public void respondWith(Function<AiCall, String> response) {
            responder.set(response);
        }

        public List<AiCall> calls() {
            return List.copyOf(calls);
        }

        public void reset() {
            calls.clear();
            responder.set(call -> "test-ai-response");
        }

        @Override
        public String chatCompletion(String systemPrompt, String userPrompt, boolean jsonMode) {
            AiCall call = new AiCall(systemPrompt, userPrompt, jsonMode);
            calls.add(call);
            return responder.get().apply(call);
        }

        @Override
        public Flux<String> chatCompletionStream(String systemPrompt, String userPrompt) {
            return Flux.just(chatCompletion(systemPrompt, userPrompt, false));
        }

        @Override
        public Flux<String> chatCompletionStream(String systemPrompt, Object userContent) {
            AiCall call = new AiCall(systemPrompt, userContent, false);
            calls.add(call);
            return Flux.just(responder.get().apply(call));
        }

        @Override
        public String chatCompletion(AiCallTarget target, String systemPrompt, String userPrompt) {
            return chatCompletion(systemPrompt, userPrompt, false);
        }

        @Override
        public Flux<String> chatCompletionStream(AiCallTarget target, String systemPrompt, String userPrompt) {
            return chatCompletionStream(systemPrompt, userPrompt);
        }

        @Override
        public Flux<String> chatCompletionStream(AiCallTarget target, String systemPrompt, List<ImageInput> images, String userPrompt) {
            return chatCompletionStream(systemPrompt, images == null || images.isEmpty() ? userPrompt : images);
        }

        @Override
        public long testConnection(AiCallTarget target) {
            chatCompletion(target, "probe", "Reply OK");
            return 12L;
        }

        private static AiProperties testProperties() {
            AiProperties properties = new AiProperties();
            properties.setModel("test-model");
            return properties;
        }
    }

    public record AiCall(String systemPrompt, Object userContent, boolean jsonMode) {
    }

    public static final class RecordingCodeSender implements CodeSender {

        private final List<SentCode> sentCodes = new CopyOnWriteArrayList<>();

        @Override
        public void send(BindingChannel channel, String target, String code) {
            sentCodes.add(new SentCode(channel, target, code));
        }

        public List<SentCode> sentCodes() {
            return List.copyOf(sentCodes);
        }

        public void clear() {
            sentCodes.clear();
        }
    }

    public record SentCode(BindingChannel channel, String target, String code) {
    }

    public static final class ControllableMalwareScanner implements MalwareScanner {

        private final AtomicReference<Result> result = new AtomicReference<>(Result.CLEAN);
        private final List<Path> scannedPaths = new CopyOnWriteArrayList<>();

        @Override
        public Result scan(Path path) {
            scannedPaths.add(path);
            return result.get();
        }

        public void returnResult(Result nextResult) {
            result.set(nextResult);
        }

        public List<Path> scannedPaths() {
            return List.copyOf(scannedPaths);
        }

        public void reset() {
            result.set(Result.CLEAN);
            scannedPaths.clear();
        }
    }
}
