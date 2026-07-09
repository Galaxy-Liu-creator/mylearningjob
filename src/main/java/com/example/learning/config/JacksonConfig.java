package com.example.learning.config;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.module.SimpleModule;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Jackson 配置：LocalDateTime 统一契约格式 yyyy-MM-dd HH:mm:ss。
 *
 * yml 的 spring.jackson.date-format 只作用于 java.util.Date，java.time 类型需显式注册序列化器。
 * HTTP JSON 走 Boot 4 自动装配的 Jackson 3 JsonMapper，用 customizer 叠加格式
 * （不替换 mapper，保留 spring.jackson.* 等自动配置）；Jackson 2 的 ObjectMapper
 * Boot 4 已不再自动装配，此处的 bean 供代码显式注入（命中片段 JSON、AI 报文解析），
 * 日期格式与 HTTP 层保持一致。
 */
@Configuration
public class JacksonConfig {

    /** 契约日期时间格式 */
    public static final DateTimeFormatter DATE_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** HTTP 层（Jackson 3）：LocalDateTime 按契约格式收发 */
    @Bean
    public JsonMapperBuilderCustomizer localDateTimeFormatCustomizer() {
        SimpleModule module = new SimpleModule("contractLocalDateTime");
        module.addSerializer(LocalDateTime.class,
                new tools.jackson.databind.ext.javatime.ser.LocalDateTimeSerializer(DATE_TIME_FORMAT));
        module.addDeserializer(LocalDateTime.class,
                new tools.jackson.databind.ext.javatime.deser.LocalDateTimeDeserializer(DATE_TIME_FORMAT));
        return builder -> builder.addModule(module);
    }

    @Bean
    public ObjectMapper objectMapper() {
        ObjectMapper mapper = new ObjectMapper();

        // 注册Java 8时间模块（LocalDateTime 与 HTTP 层同格式）
        JavaTimeModule javaTimeModule = new JavaTimeModule();
        javaTimeModule.addSerializer(LocalDateTime.class,
                new com.fasterxml.jackson.datatype.jsr310.ser.LocalDateTimeSerializer(DATE_TIME_FORMAT));
        javaTimeModule.addDeserializer(LocalDateTime.class,
                new com.fasterxml.jackson.datatype.jsr310.deser.LocalDateTimeDeserializer(DATE_TIME_FORMAT));
        mapper.registerModule(javaTimeModule);

        // 序列化配置
        mapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);
        mapper.disable(SerializationFeature.FAIL_ON_EMPTY_BEANS);

        // 反序列化配置
        mapper.disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

        return mapper;
    }
}
