package com.example.learning.admin.dto;

import java.util.List;

/**
 * 契约 5.1.6：{ successCount, failCount, errors: [{ row, message }] }
 */
public record ImportResultVO(int successCount, int failCount, List<RowError> errors) {

    public record RowError(int row, String message) {
    }
}
