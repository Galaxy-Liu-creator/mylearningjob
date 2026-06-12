package com.example.learning.common.result;

import java.util.List;

/**
 * 分页响应体 { records, total, page, size }，page 从 1 起。
 */
public record PageResult<T>(List<T> records, long total, int page, int size) {

    public static <T> PageResult<T> of(List<T> records, long total, int page, int size) {
        return new PageResult<>(records, total, page, size);
    }
}
