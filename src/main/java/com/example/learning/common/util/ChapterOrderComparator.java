package com.example.learning.common.util;

import java.text.Collator;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 讲义/套题等学习资料的章节自然排序比较器（按章节号从小到大排列）。
 *
 * <p>识别规则优先级：
 * <ol>
 *   <li>显式中文卷/章/讲/单元/篇/节/课/部分/模块/专题标记（如「第一章」「第十二章」「第1章 第2节」「操作系统_第3讲」）；</li>
 *   <li>显式英文标记（如 {@code Chapter 1}、{@code Ch.02}、{@code Unit 3.2}、{@code Part II}）；</li>
 *   <li>标题开头带分隔符或括号的结构化序号（如「01 概述」「1.2 进程」「一、概述」「（二）同步」），
 *       避免把「二进制原理」「一致性协议」「408真题」误判为章节号。</li>
 * </ol>
 * 带章节号的资源排在无章节号资源之前；章节号相同时按自然数字顺序比较标题，再按创建时间升序、ID 升序稳定兜底。</p>
 */
public final class ChapterOrderComparator {

    private static final Pattern CN_CHAPTER_MARKER = Pattern.compile(
            "第\\s*([零〇一二两三四五六七八九十百千0-9]+(?:\\.[0-9]+)*)\\s*(?:章|讲|单元|篇|节|课|部分|模块|专题|周|回|卷)");

    private static final Pattern EN_CHAPTER_MARKER = Pattern.compile(
            "(?i)(?<![A-Za-z])(?:chapter|chap\\.?|ch\\.?|unit|lecture|lec\\.?|lesson|section|sec\\.?|part|module|week)"
                    + "\\s*[-_.:：]?\\s*([0-9]+(?:\\.[0-9]+)*|[IVXLCDM]+)(?![A-Za-z0-9])");

    private static final Pattern CHAIN_SEPARATOR = Pattern.compile("^[\\s·•\\-_—:：/、（）()【】\\[\\]]*$");

    private static final Pattern LEADING_DOTTED_ARABIC = Pattern.compile(
            "^[【\\[\\(（]?\\s*([0-9]+(?:\\.[0-9]+)+)");

    private static final Pattern LEADING_PLAIN_ARABIC = Pattern.compile(
            "^[【\\[\\(（]?\\s*([0-9]+)(?:\\s*[】\\]\\)）]|[.\\s、\\-_—:：/])");

    private static final Pattern LEADING_BRACKETED_CN = Pattern.compile(
            "^[（\\(【\\[]\\s*([零〇一二两三四五六七八九十百千]+)\\s*[）\\)】\\]]");

    private static final Pattern LEADING_DELIMITED_CN = Pattern.compile(
            "^([零〇一二两三四五六七八九十百千]+)\\s*[、.]");

    private static final Pattern NATURAL_TOKEN = Pattern.compile("([0-9]+|[^0-9]+)");

    private ChapterOrderComparator() {
    }

    public static <T> Comparator<T> comparing(Function<T, String> titleExtractor,
                                              Function<T, LocalDateTime> createdAtExtractor,
                                              Function<T, Long> idExtractor) {
        return (a, b) -> {
            int byTitle = compareTitles(titleExtractor.apply(a), titleExtractor.apply(b));
            if (byTitle != 0) {
                return byTitle;
            }
            if (createdAtExtractor != null) {
                LocalDateTime timeA = createdAtExtractor.apply(a);
                LocalDateTime timeB = createdAtExtractor.apply(b);
                int byTime = compareNullsLast(timeA, timeB);
                if (byTime != 0) {
                    return byTime;
                }
            }
            if (idExtractor != null) {
                return compareNullsLast(idExtractor.apply(a), idExtractor.apply(b));
            }
            return 0;
        };
    }

    public static int compareTitles(String rawA, String rawB) {
        String normA = normalize(rawA);
        String normB = normalize(rawB);

        List<Integer> chapterA = extractChapterNumbers(normA);
        List<Integer> chapterB = extractChapterNumbers(normB);

        boolean hasA = !chapterA.isEmpty();
        boolean hasB = !chapterB.isEmpty();
        if (hasA != hasB) {
            return hasA ? -1 : 1;
        }
        if (hasA) {
            int bySegments = compareSegments(chapterA, chapterB);
            if (bySegments != 0) {
                return bySegments;
            }
        }
        return compareNaturalText(normA, normB);
    }

    static List<Integer> extractChapterNumbers(String normalizedTitle) {
        if (normalizedTitle == null || normalizedTitle.isEmpty()) {
            return List.of();
        }

        // 1. 显式中文「第X章/讲/单元/节…」标记（支持连续多层如「第一章 第二节」）
        List<Integer> cnSegments = extractChainedMatches(CN_CHAPTER_MARKER, normalizedTitle, false);
        if (!cnSegments.isEmpty()) {
            return cnSegments;
        }

        // 2. 显式英文 Chapter / Ch / Unit / Lecture / Part 等标记
        List<Integer> enSegments = extractChainedMatches(EN_CHAPTER_MARKER, normalizedTitle, true);
        if (!enSegments.isEmpty()) {
            return enSegments;
        }

        // 3. 开头多级数字序号（如 1.2 进程状态 / 1.2.3）
        Matcher dotted = LEADING_DOTTED_ARABIC.matcher(normalizedTitle);
        if (dotted.find()) {
            return parseNumericToken(dotted.group(1), false);
        }

        // 4. 开头带分隔符或括号的阿拉伯序号（如 01 概述 / 1、概述 / (2) 进程）
        Matcher plainArabic = LEADING_PLAIN_ARABIC.matcher(normalizedTitle);
        if (plainArabic.find()) {
            return parseNumericToken(plainArabic.group(1), false);
        }

        // 5. 开头带括号或顿号/句点的中文序号（如 （一）概述 / 一、概述）
        Matcher bracketedCn = LEADING_BRACKETED_CN.matcher(normalizedTitle);
        if (bracketedCn.find()) {
            return parseNumericToken(bracketedCn.group(1), false);
        }
        Matcher delimitedCn = LEADING_DELIMITED_CN.matcher(normalizedTitle);
        if (delimitedCn.find()) {
            return parseNumericToken(delimitedCn.group(1), false);
        }

        return List.of();
    }

    private static List<Integer> extractChainedMatches(Pattern pattern, String input, boolean allowRoman) {
        Matcher matcher = pattern.matcher(input);
        if (!matcher.find()) {
            return List.of();
        }
        List<Integer> result = new ArrayList<>();
        int lastEnd = -1;
        do {
            if (lastEnd >= 0) {
                String between = input.substring(lastEnd, matcher.start());
                if (!CHAIN_SEPARATOR.matcher(between).matches()) {
                    break;
                }
            }
            List<Integer> parsed = parseNumericToken(matcher.group(1), allowRoman);
            if (parsed.isEmpty()) {
                if (result.isEmpty()) {
                    return List.of();
                }
                break;
            }
            result.addAll(parsed);
            lastEnd = matcher.end();
        } while (matcher.find());
        return result;
    }

    private static List<Integer> parseNumericToken(String token, boolean allowRoman) {
        if (token == null || token.isBlank()) {
            return List.of();
        }
        String trimmed = token.trim();
        if (trimmed.contains(".")) {
            String[] parts = trimmed.split("\\.");
            List<Integer> nums = new ArrayList<>(parts.length);
            for (String part : parts) {
                Integer val = parseSingleNumber(part, false);
                if (val == null) {
                    return List.of();
                }
                nums.add(val);
            }
            return nums;
        }
        Integer single = parseSingleNumber(trimmed, allowRoman);
        return single == null ? List.of() : List.of(single);
    }

    private static Integer parseSingleNumber(String token, boolean allowRoman) {
        if (token == null || token.isEmpty()) {
            return null;
        }
        if (isAllAsciiDigits(token)) {
            try {
                return Integer.parseInt(token);
            } catch (NumberFormatException ignored) {
                return Integer.MAX_VALUE;
            }
        }
        if (allowRoman && token.matches("(?i)[IVXLCDM]+")) {
            return parseRoman(token.toUpperCase(Locale.ROOT));
        }
        return parseChineseNumber(token);
    }

    static Integer parseChineseNumber(String s) {
        if (s == null || s.isEmpty()) {
            return null;
        }
        boolean hasUnit = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '十' || c == '百' || c == '千') {
                hasUnit = true;
            } else if (chineseDigitValue(c) < 0) {
                return null;
            }
        }
        // 纯数字逐位写法（如「一〇」-> 10、「一二」-> 12）
        if (!hasUnit) {
            int value = 0;
            for (int i = 0; i < s.length(); i++) {
                int digit = chineseDigitValue(s.charAt(i));
                if (digit < 0) {
                    return null;
                }
                value = value * 10 + digit;
            }
            return value;
        }

        int total = 0;
        int currentDigit = -1;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int digit = chineseDigitValue(c);
            if (digit >= 0) {
                currentDigit = digit;
            } else {
                int unit = switch (c) {
                    case '十' -> 10;
                    case '百' -> 100;
                    case '千' -> 1000;
                    default -> -1;
                };
                if (unit < 0) {
                    return null;
                }
                if (currentDigit < 0) {
                    // 如「十」=10，「十五」=15
                    currentDigit = 1;
                }
                total += currentDigit * unit;
                currentDigit = -1;
            }
        }
        if (currentDigit >= 0) {
            total += currentDigit;
        }
        return total;
    }

    private static int chineseDigitValue(char c) {
        return switch (c) {
            case '零', '〇' -> 0;
            case '一' -> 1;
            case '二', '两' -> 2;
            case '三' -> 3;
            case '四' -> 4;
            case '五' -> 5;
            case '六' -> 6;
            case '七' -> 7;
            case '八' -> 8;
            case '九' -> 9;
            default -> -1;
        };
    }

    private static Integer parseRoman(String roman) {
        int total = 0;
        int prev = 0;
        for (int i = roman.length() - 1; i >= 0; i--) {
            int val = switch (roman.charAt(i)) {
                case 'I' -> 1;
                case 'V' -> 5;
                case 'X' -> 10;
                case 'L' -> 50;
                case 'C' -> 100;
                case 'D' -> 500;
                case 'M' -> 1000;
                default -> -1;
            };
            if (val < 0) {
                return null;
            }
            if (val < prev) {
                total -= val;
            } else {
                total += val;
            }
            prev = val;
        }
        return total > 0 ? total : null;
    }

    private static int compareSegments(List<Integer> a, List<Integer> b) {
        int min = Math.min(a.size(), b.size());
        for (int i = 0; i < min; i++) {
            int cmp = Integer.compare(a.get(i), b.get(i));
            if (cmp != 0) {
                return cmp;
            }
        }
        return Integer.compare(a.size(), b.size());
    }

    private static int compareNaturalText(String a, String b) {
        List<String> tokensA = tokenizeNatural(a);
        List<String> tokensB = tokenizeNatural(b);
        Collator collator = Collator.getInstance(Locale.SIMPLIFIED_CHINESE);
        collator.setStrength(Collator.SECONDARY);

        int min = Math.min(tokensA.size(), tokensB.size());
        for (int i = 0; i < min; i++) {
            String ta = tokensA.get(i);
            String tb = tokensB.get(i);
            boolean numA = isAllAsciiDigits(ta);
            boolean numB = isAllAsciiDigits(tb);
            int cmp;
            if (numA && numB) {
                cmp = compareUnsignedNumericStrings(ta, tb);
            } else {
                cmp = collator.compare(ta, tb);
                if (cmp == 0) {
                    cmp = ta.compareToIgnoreCase(tb);
                }
            }
            if (cmp != 0) {
                return cmp;
            }
        }
        int lenCmp = Integer.compare(tokensA.size(), tokensB.size());
        return lenCmp != 0 ? lenCmp : a.compareTo(b);
    }

    private static List<String> tokenizeNatural(String text) {
        List<String> tokens = new ArrayList<>();
        Matcher m = NATURAL_TOKEN.matcher(text);
        while (m.find()) {
            tokens.add(m.group(1));
        }
        return tokens;
    }

    private static int compareUnsignedNumericStrings(String a, String b) {
        String strippedA = stripLeadingZeros(a);
        String strippedB = stripLeadingZeros(b);
        if (strippedA.length() != strippedB.length()) {
            return Integer.compare(strippedA.length(), strippedB.length());
        }
        int cmp = strippedA.compareTo(strippedB);
        return cmp != 0 ? cmp : Integer.compare(a.length(), b.length());
    }

    private static String stripLeadingZeros(String digits) {
        int idx = 0;
        while (idx < digits.length() - 1 && digits.charAt(idx) == '0') {
            idx++;
        }
        return digits.substring(idx);
    }

    private static boolean isAllAsciiDigits(String s) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    private static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        String trimmed = raw.trim();
        StringBuilder sb = new StringBuilder(trimmed.length());
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c >= '０' && c <= '９') {
                sb.append((char) ('0' + (c - '０')));
            } else if (c == '．') {
                sb.append('.');
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    private static <T extends Comparable<? super T>> int compareNullsLast(T a, T b) {
        if (a == null && b == null) {
            return 0;
        }
        if (a == null) {
            return 1;
        }
        if (b == null) {
            return -1;
        }
        return a.compareTo(b);
    }
}
