package com.example.learning.document.service;

import com.example.learning.ai.dto.LearningResourceExtractionResult;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Markdown 讲义直通解析器：
 * 不调用 AI 模型，按原文本的标题层级确定性拆分为知识板块，
 * 既完整保留用户的 Markdown 原文，又为阅读台右侧目录导航与全文检索提供结构化大纲。
 */
public final class MarkdownResourceParser {

    public static final String MIME_MARKDOWN = "text/markdown";
    public static final String MIME_MARKDOWN_ALT = "text/x-web-markdown";

    private static final int MAX_TITLE_LENGTH = 200;
    private static final int MAX_HEADING_TITLE_LENGTH = 180;
    private static final int MAX_FRONTMATTER_LINES = 40;

    private static final Pattern ATX_HEADING = Pattern.compile("^ {0,3}(#{1,6})(?:[ \\t]+(.*?))?[ \\t]*#*[ \\t]*$");
    private static final Pattern FENCE_OPEN = Pattern.compile("^ {0,3}(`{3,}|~{3,})(.*)$");
    private static final Pattern FRONTMATTER_LINE = Pattern.compile(
            "^\\s*(?:#.*|[A-Za-z0-9_.-]+\\s*:.*|-\\s+.*|\\s+.*)$");
    private static final Pattern FRONTMATTER_TITLE = Pattern.compile("^title\\s*:\\s*(.+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern MD_IMAGE = Pattern.compile("!\\[([^\\]]*)\\]\\([^)]*\\)");
    private static final Pattern MD_LINK = Pattern.compile("\\[([^\\]]+)\\]\\([^)]*\\)");

    private MarkdownResourceParser() {
    }

    public static boolean isMarkdownExtension(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return false;
        }
        String lower = fileName.trim().toLowerCase(Locale.ROOT);
        return lower.endsWith(".md") || lower.endsWith(".markdown");
    }

    public static boolean isMarkdownFile(String mediaType, String fileName) {
        if (mediaType != null) {
            String normalized = mediaType.trim().toLowerCase(Locale.ROOT);
            if (MIME_MARKDOWN.equals(normalized) || MIME_MARKDOWN_ALT.equals(normalized)) {
                return true;
            }
        }
        return isMarkdownExtension(fileName);
    }

    /**
     * 将原始 Markdown 文本解析为可直接预览与发布的讲义结构（零 AI 改写）。
     */
    public static LearningResourceExtractionResult parse(String rawMarkdown, String fileName, String subjectName) {
        String normalized = normalizeLineEndings(rawMarkdown);
        if (normalized.isBlank()) {
            throw new BusinessException(ErrorCode.PARSE_FAILED, "Markdown 文件内容为空");
        }

        List<String> lines = splitLines(normalized);
        FrontmatterResult fm = stripFrontmatterIfPresent(lines);
        List<String> bodyLines = fm.bodyLines();

        String fallbackTitle = stripExtension(fileName);
        if (fallbackTitle.length() > MAX_TITLE_LENGTH) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "Markdown 文件标题超过 200 个字符，请精简文件名后重试");
        }

        List<HeadingLine> headings = scanHeadings(bodyLines);

        // 情形 1：无任何 Markdown 标题 —— 整体作为单节正文，右侧目录展示该文档章节
        if (headings.isEmpty()) {
            String docTitle = resolveDocTitle(fm.title(), null, fallbackTitle);
            String body = joinTrimmed(bodyLines, 0, bodyLines.size());
            if (body.isEmpty()) {
                throw new BusinessException(ErrorCode.PARSE_FAILED, "Markdown 文件内容为空");
            }
            LearningResourceExtractionResult.Block single = rawBlock("正文", body);
            return new LearningResourceExtractionResult(subjectName, docTitle, List.of(single));
        }

        // 统计一级标题数量，决定是「单 # 文档标题 + 内部最浅标题拆节」还是「按最浅标题直接拆节」
        List<HeadingLine> h1s = headings.stream().filter(h -> h.level() == 1).toList();
        HeadingLine leadingDocH1 = null;
        int contentStartLine = 0;

        if (h1s.size() == 1 && isOnlyBlankLinesBefore(bodyLines, h1s.get(0).lineIndex())) {
            leadingDocH1 = h1s.get(0);
            contentStartLine = leadingDocH1.lineIndex() + 1;
        }

        final int effectiveStart = contentStartLine;
        List<HeadingLine> sectionCandidates = headings.stream()
                .filter(h -> h.lineIndex() >= effectiveStart)
                .toList();

        String docTitle = resolveDocTitle(fm.title(), leadingDocH1 != null ? leadingDocH1.title() : null, fallbackTitle);

        // 情形 2：仅有顶部单个 # 标题、正文内部无子标题 —— 整体保留在「正文」板块，避免重复渲染相同标题
        if (sectionCandidates.isEmpty()) {
            String body = joinTrimmed(bodyLines, effectiveStart, bodyLines.size());
            LearningResourceExtractionResult.Block single = rawBlock("正文", body);
            return new LearningResourceExtractionResult(subjectName, docTitle, List.of(single));
        }

        int splitLevel = sectionCandidates.stream().mapToInt(HeadingLine::level).min().orElse(2);
        List<HeadingLine> splitHeadings = sectionCandidates.stream()
                .filter(h -> h.level() == splitLevel)
                .toList();

        List<LearningResourceExtractionResult.Block> blocks = new ArrayList<>();

        // 若首个拆节标题之前存在非空前言内容（如导读、引用块等），保留为首节「概述」
        String preamble = joinTrimmed(bodyLines, effectiveStart, splitHeadings.get(0).lineIndex());
        if (!preamble.isEmpty()) {
            blocks.add(rawBlock("概述", preamble));
        }

        for (int i = 0; i < splitHeadings.size(); i++) {
            HeadingLine current = splitHeadings.get(i);
            int nextLine = (i + 1 < splitHeadings.size()) ? splitHeadings.get(i + 1).lineIndex() : bodyLines.size();
            String sectionMarkdown = joinTrimmed(bodyLines, current.lineIndex() + 1, nextLine);
            blocks.add(rawBlock(current.title(), sectionMarkdown));
        }

        return new LearningResourceExtractionResult(subjectName, docTitle, blocks);
    }

    private static LearningResourceExtractionResult.Block rawBlock(String title, String contentMarkdown) {
        return new LearningResourceExtractionResult.Block(
                title,
                null,
                contentMarkdown,
                List.of(),
                List.of(),
                List.of(),
                List.of(),
                null
        );
    }

    private static String normalizeLineEndings(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw;
        if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
            text = text.substring(1);
        }
        return text.replace("\r\n", "\n").replace('\r', '\n');
    }

    private static List<String> splitLines(String text) {
        String[] arr = text.split("\n", -1);
        List<String> list = new ArrayList<>(arr.length);
        for (String s : arr) {
            list.add(s);
        }
        return list;
    }

    private static FrontmatterResult stripFrontmatterIfPresent(List<String> lines) {
        if (lines.size() < 3 || !lines.get(0).trim().equals("---")) {
            return new FrontmatterResult(null, lines);
        }
        int limit = Math.min(lines.size(), MAX_FRONTMATTER_LINES + 2);
        int closingIdx = -1;
        for (int i = 1; i < limit; i++) {
            String trimmed = lines.get(i).trim();
            if (trimmed.equals("---") || trimmed.equals("...")) {
                closingIdx = i;
                break;
            }
            if (!trimmed.isEmpty() && !FRONTMATTER_LINE.matcher(lines.get(i)).matches()) {
                return new FrontmatterResult(null, lines);
            }
        }
        if (closingIdx <= 1) {
            return new FrontmatterResult(null, lines);
        }
        String extractedTitle = null;
        boolean hasKeyValue = false;
        for (int i = 1; i < closingIdx; i++) {
            String line = lines.get(i).trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            if (line.contains(":")) {
                hasKeyValue = true;
            }
            Matcher titleMatcher = FRONTMATTER_TITLE.matcher(line);
            if (titleMatcher.matches() && extractedTitle == null) {
                extractedTitle = unquote(titleMatcher.group(1).trim());
            }
        }
        if (!hasKeyValue) {
            return new FrontmatterResult(null, lines);
        }
        return new FrontmatterResult(extractedTitle, new ArrayList<>(lines.subList(closingIdx + 1, lines.size())));
    }

    private static String unquote(String value) {
        if (value == null || value.length() < 2) {
            return value;
        }
        char first = value.charAt(0);
        char last = value.charAt(value.length() - 1);
        if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
            return value.substring(1, value.length() - 1).trim();
        }
        return value;
    }

    /**
     * 扫描围栏代码块之外的 ATX 标题行；超长异常标题行保留为正文而非静默截断。
     */
    private static List<HeadingLine> scanHeadings(List<String> lines) {
        List<HeadingLine> headings = new ArrayList<>();
        char fenceChar = 0;
        int fenceLen = 0;

        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i);
            if (fenceChar != 0) {
                if (isClosingFence(line, fenceChar, fenceLen)) {
                    fenceChar = 0;
                    fenceLen = 0;
                }
                continue;
            }

            Matcher fenceMatcher = FENCE_OPEN.matcher(line);
            if (fenceMatcher.matches()) {
                String marker = fenceMatcher.group(1);
                String info = fenceMatcher.group(2);
                char candidate = marker.charAt(0);
                // CommonMark: 反引号围栏的 info string 不能包含反引号
                if (candidate == '~' || !info.contains("`")) {
                    fenceChar = candidate;
                    fenceLen = marker.length();
                    continue;
                }
            }

            Matcher headingMatcher = ATX_HEADING.matcher(line);
            if (headingMatcher.matches()) {
                int level = headingMatcher.group(1).length();
                String rawTitle = headingMatcher.group(2);
                String cleaned = cleanHeadingTitle(rawTitle);
                if (!cleaned.isEmpty() && cleaned.length() <= MAX_HEADING_TITLE_LENGTH) {
                    headings.add(new HeadingLine(i, level, cleaned));
                }
            }
        }
        return headings;
    }

    private static boolean isClosingFence(String line, char fenceChar, int fenceLen) {
        int spaces = 0;
        while (spaces < line.length() && spaces < 3 && line.charAt(spaces) == ' ') {
            spaces++;
        }
        int count = 0;
        int idx = spaces;
        while (idx < line.length() && line.charAt(idx) == fenceChar) {
            count++;
            idx++;
        }
        if (count < fenceLen) {
            return false;
        }
        while (idx < line.length()) {
            char c = line.charAt(idx++);
            if (c != ' ' && c != '\t') {
                return false;
            }
        }
        return true;
    }

    private static String cleanHeadingTitle(String raw) {
        if (raw == null) {
            return "";
        }
        String text = raw.trim();
        text = MD_IMAGE.matcher(text).replaceAll("$1");
        text = MD_LINK.matcher(text).replaceAll("$1");
        text = text.replace("`", "")
                .replace("**", "")
                .replace("__", "")
                .replace("~~", "");
        text = text.replaceAll("\\s+", " ").trim();
        return text;
    }

    private static boolean isOnlyBlankLinesBefore(List<String> lines, int index) {
        for (int i = 0; i < index; i++) {
            if (!lines.get(i).isBlank()) {
                return false;
            }
        }
        return true;
    }

    private static String joinTrimmed(List<String> lines, int startInclusive, int endExclusive) {
        int start = Math.max(0, startInclusive);
        int end = Math.min(lines.size(), endExclusive);
        while (start < end && lines.get(start).isBlank()) {
            start++;
        }
        while (end > start && lines.get(end - 1).isBlank()) {
            end--;
        }
        if (start >= end) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        for (int i = start; i < end; i++) {
            if (i > start) {
                sb.append('\n');
            }
            sb.append(lines.get(i));
        }
        return sb.toString();
    }

    private static String resolveDocTitle(String frontmatterTitle, String leadingH1Title, String fallbackTitle) {
        String candidate = leadingH1Title != null && !leadingH1Title.isBlank()
                ? leadingH1Title
                : (frontmatterTitle != null && !frontmatterTitle.isBlank() ? frontmatterTitle : fallbackTitle);
        String resolved = (candidate == null || candidate.isBlank()) ? "Markdown 讲义" : candidate.trim();
        if (resolved.length() > MAX_TITLE_LENGTH) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "Markdown 讲义标题超过 200 个字符，请精简标题后重试");
        }
        return resolved;
    }

    private static String stripExtension(String fileName) {
        if (fileName == null || fileName.isBlank()) {
            return "Markdown 讲义";
        }
        String trimmed = fileName.trim();
        int slash = Math.max(trimmed.lastIndexOf('/'), trimmed.lastIndexOf('\\'));
        String base = slash >= 0 ? trimmed.substring(slash + 1) : trimmed;
        String lower = base.toLowerCase(Locale.ROOT);
        if (lower.endsWith(".markdown")) {
            base = base.substring(0, base.length() - ".markdown".length());
        } else if (lower.endsWith(".md")) {
            base = base.substring(0, base.length() - ".md".length());
        }
        return base.isBlank() ? "Markdown 讲义" : base.trim();
    }

    private record HeadingLine(int lineIndex, int level, String title) {
    }

    private record FrontmatterResult(String title, List<String> bodyLines) {
    }
}
