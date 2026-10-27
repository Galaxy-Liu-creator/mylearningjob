package com.example.learning.ai.dto;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.List;
import java.util.Map;

/** River OpenAI Chat Completions 请求体；文本、图片和 JSON 抽取共用。 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record ChatCompletionRequest(
        String model,
        List<Message> messages,
        @JsonProperty("max_tokens") int maxTokens,
        double temperature,
        boolean stream,
        @JsonProperty("reasoning_effort") String reasoningEffort,
        @JsonProperty("response_format") Map<String, String> responseFormat) {

    public record Message(String role, Object content) {}

    public record TextBlock(String type, String text) {
        public static TextBlock of(String text) {
            return new TextBlock("text", text);
        }
    }

    public record ImageBlock(String type, @JsonProperty("image_url") ImageUrl imageUrl) {
        public record ImageUrl(String url) {}

        public static ImageBlock base64(String mediaType, String data) {
            return new ImageBlock("image_url", new ImageUrl("data:" + mediaType + ";base64," + data));
        }
    }
}
