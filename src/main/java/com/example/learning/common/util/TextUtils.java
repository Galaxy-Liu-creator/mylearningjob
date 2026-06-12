package com.example.learning.common.util;

/**
 * 文本工具：富文本转纯文本、截断（题目列表 brief 用）。
 */
public final class TextUtils {

    private TextUtils() {
    }

    /** 去掉 HTML 标签得到纯文本 */
    public static String plainText(String html) {
        if (html == null) {
            return "";
        }
        return html.replaceAll("<[^>]+>", "").replaceAll("\\s+", " ").trim();
    }

    /** 截断到 maxLength 个字符 */
    public static String truncate(String text, int maxLength) {
        if (text == null) {
            return "";
        }
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }

    /** 纯文本 + 截断（默认 80 字） */
    public static String brief(String html) {
        return truncate(plainText(html), 80);
    }
}
