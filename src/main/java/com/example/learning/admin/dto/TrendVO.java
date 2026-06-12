package com.example.learning.admin.dto;

import java.io.Serializable;
import java.util.List;

/**
 * 契约 5.3.2：{ dates, registrations, answers }（等长，缺日补0；JDK 序列化需 Serializable）
 */
public record TrendVO(List<String> dates, List<Long> registrations, List<Long> answers) implements Serializable {
}
