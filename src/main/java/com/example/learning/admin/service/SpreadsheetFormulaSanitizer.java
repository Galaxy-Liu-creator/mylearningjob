package com.example.learning.admin.service;

/**
 * 将不可信文本作为电子表格的纯文本导出，避免 Excel/LibreOffice 把内容解释为公式。
 * CSV 和 XLSX 都采用同一规则：首个非空白字符为公式前缀时加单引号。
 */
public final class SpreadsheetFormulaSanitizer {

    private SpreadsheetFormulaSanitizer() {
    }

    public static String sanitize(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        for (int index = 0; index < value.length(); ) {
            int codePoint = value.codePointAt(index);
            if (!Character.isWhitespace(codePoint)) {
                return isFormulaPrefix(codePoint) ? "'" + value : value;
            }
            index += Character.charCount(codePoint);
        }
        return value;
    }

    private static boolean isFormulaPrefix(int codePoint) {
        return codePoint == '=' || codePoint == '+' || codePoint == '-' || codePoint == '@';
    }
}
