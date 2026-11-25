package com.example.learning.document.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.cos.COSName;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.PDXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.hslf.usermodel.HSLFGroupShape;
import org.apache.poi.hslf.usermodel.HSLFPictureData;
import org.apache.poi.hslf.usermodel.HSLFPictureShape;
import org.apache.poi.hslf.usermodel.HSLFShape;
import org.apache.poi.hslf.usermodel.HSLFSlide;
import org.apache.poi.hslf.usermodel.HSLFSlideShow;
import org.apache.poi.hslf.usermodel.HSLFTable;
import org.apache.poi.hslf.usermodel.HSLFTableCell;
import org.apache.poi.hslf.usermodel.HSLFTextShape;
import org.apache.poi.sl.usermodel.PictureData;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFGroupShape;
import org.apache.poi.xslf.usermodel.XSLFNotes;
import org.apache.poi.xslf.usermodel.XSLFPictureData;
import org.apache.poi.xslf.usermodel.XSLFPictureShape;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFSlide;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTableCell;
import org.apache.poi.xslf.usermodel.XSLFTableRow;
import org.apache.poi.xslf.usermodel.XSLFTextShape;
import org.apache.poi.xwpf.usermodel.IBodyElement;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFPicture;
import org.apache.poi.xwpf.usermodel.XWPFPictureData;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.apache.tika.Tika;
import org.apache.tika.exception.TikaException;
import org.springframework.stereotype.Service;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.Iterator;
import java.util.regex.Pattern;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 文档解析服务：
 * - parseDocument：保持历史纯文本解析契约（Apache Tika）。
 * - parseRichDocument：按页提取结构化文本并抽取去噪后的重要插图（支持 PPTX / PPT / PDF / DOCX）。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentParserService {

    private static final String MIME_PPTX =
            "application/vnd.openxmlformats-officedocument.presentationml.presentation";
    private static final String MIME_PPT = "application/vnd.ms-powerpoint";
    private static final String MIME_DOCX =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";
    private static final String MIME_PDF = "application/pdf";
    private static final String MIME_MARKDOWN = MarkdownResourceParser.MIME_MARKDOWN;
    private static final String MIME_MARKDOWN_ALT = MarkdownResourceParser.MIME_MARKDOWN_ALT;

    private static final int MIN_IMAGE_WIDTH = 160;
    private static final int MIN_IMAGE_HEIGHT = 100;
    private static final int MIN_IMAGE_BYTES = 4096;
    private static final int MAX_IMAGE_BYTES = 5 * 1024 * 1024;
    private static final int MAX_IMAGE_DIMENSION = 4096;
    private static final double MAX_ASPECT_RATIO = 10.0;
    private static final int MAX_IMAGES_PER_DOCUMENT = 40;
    private static final int REPEATED_WATERMARK_PAGES = 3;
    private static final int REPEATED_WATERMARK_MIN_DOC_PAGES = 5;
    private static final int EMOJI_MAX_DIMENSION = 560;
    private static final double EMOJI_MAX_ASPECT_RATIO = 1.45;
    private static final Pattern DECORATIVE_NAME_PATTERN = Pattern.compile(
            "(?i)(emoji|sticker|meme|biaoqing|giphy|tenor|emoticon|smiley|doge|表情|笑脸|滑稽|点赞|点赞图标|卡通表情)");

    private final Tika tika = new Tika();

    /**
     * 解析文档，提取纯文本内容（保留兼容入口）。
     */
    public String parseDocument(String filePath) {
        File file = requireFile(filePath);
        log.info("开始解析文档: {}", filePath);
        try (InputStream inputStream = new FileInputStream(file)) {
            String text = tika.parseToString(inputStream);
            log.info("文档解析完成, 提取文本长度: {}", text.length());
            return text;
        } catch (IOException e) {
            log.error("读取文件失败: {}", filePath, e);
            throw new RuntimeException("读取文件失败: " + e.getMessage(), e);
        } catch (TikaException e) {
            log.error("解析文档失败: {}", filePath, e);
            throw new RuntimeException("解析文档失败: " + e.getMessage(), e);
        }
    }

    /**
     * 富文档解析：按页提取文本并抽取经过滤的有效配图，供学习资源 AI 深度整理与前端渲染。
     */
    public ParsedDocument parseRichDocument(String filePath, String mediaType) {
        File file = requireFile(filePath);
        String resolvedType = (mediaType == null || mediaType.isBlank()) ? detectFileType(filePath) : mediaType;
        log.info("开始富文档解析: {}, type={}", filePath, resolvedType);
        try {
            ParsedDocument result = switch (resolvedType) {
                case MIME_PPTX -> parsePptx(file);
                case MIME_PPT -> parsePpt(file);
                case MIME_PDF -> parsePdf(file);
                case MIME_DOCX -> parseDocx(file);
                case MIME_MARKDOWN, MIME_MARKDOWN_ALT -> new ParsedDocument(readMarkdownText(file), List.of());
                default -> new ParsedDocument(parseDocument(filePath), List.of());
            };
            log.info("富文档解析完成: {}, 文本长度={}, 有效图片数={}",
                    filePath, result.structuredText().length(), result.images().size());
            return result;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            log.error("富文档解析失败: {}", filePath, e);
            throw new RuntimeException("解析文档失败: " + e.getMessage(), e);
        }
    }

    /**
     * 原样读取 Markdown 文本（优先严格按 UTF-8 解码，遇到 Windows 中文编码回退 GB18030，
     * 去除 UTF-8 BOM 并统一换行符，不经 Tika 改写任何 Markdown 语法）。
     */
    public String readMarkdownText(File file) {
        File verified = requireFile(file.getPath());
        try {
            byte[] bytes = java.nio.file.Files.readAllBytes(verified.toPath());
            String text = decodeMarkdownBytes(bytes);
            if (!text.isEmpty() && text.charAt(0) == '\uFEFF') {
                text = text.substring(1);
            }
            return text.replace("\r\n", "\n").replace('\r', '\n');
        } catch (IOException e) {
            log.error("读取 Markdown 文件失败: {}", file.getPath(), e);
            throw new RuntimeException("读取 Markdown 文件失败: " + e.getMessage(), e);
        }
    }

    private static String decodeMarkdownBytes(byte[] bytes) throws IOException {
        java.nio.charset.CharsetDecoder utf8 = java.nio.charset.StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT);
        try {
            return utf8.decode(java.nio.ByteBuffer.wrap(bytes)).toString();
        } catch (java.nio.charset.CharacterCodingException ignored) {
            java.nio.charset.CharsetDecoder gb18030 = java.nio.charset.Charset.forName("GB18030").newDecoder()
                    .onMalformedInput(java.nio.charset.CodingErrorAction.REPORT)
                    .onUnmappableCharacter(java.nio.charset.CodingErrorAction.REPORT);
            try {
                return gb18030.decode(java.nio.ByteBuffer.wrap(bytes)).toString();
            } catch (java.nio.charset.CharacterCodingException ex) {
                throw new IOException("Markdown 文件编码不受支持，请保存为 UTF-8 编码后重新上传", ex);
            }
        }
    }

    /**
     * 检测文档类型
     */
    public String detectFileType(String filePath) {
        File file = new File(filePath);
        try (InputStream inputStream = new FileInputStream(file)) {
            return tika.detect(inputStream);
        } catch (IOException e) {
            log.error("检测文件类型失败: {}", filePath, e);
            return "application/octet-stream";
        }
    }

    private File requireFile(String filePath) {
        File file = new File(filePath);
        if (!file.exists()) {
            throw new RuntimeException("文件不存在: " + filePath);
        }
        return file;
    }

    // ==================== PPTX ====================

    private ParsedDocument parsePptx(File file) throws IOException {
        List<PageSegment> pages = new ArrayList<>();
        try (InputStream in = new FileInputStream(file);
             XMLSlideShow ppt = new XMLSlideShow(in)) {
            List<XSLFSlide> slides = ppt.getSlides();
            for (int i = 0; i < slides.size(); i++) {
                int pageNo = i + 1;
                XSLFSlide slide = slides.get(i);
                StringBuilder text = new StringBuilder();
                List<RawCandidateImage> pageImages = new ArrayList<>();
                collectXslfShapes(slide.getShapes(), pageNo, text, pageImages);

                XSLFNotes notes = slide.getNotes();
                if (notes != null) {
                    StringBuilder notesText = new StringBuilder();
                    for (XSLFShape shape : notes.getShapes()) {
                        if (shape instanceof XSLFTextShape textShape) {
                            String t = safeTrim(textShape.getText());
                            if (!t.isEmpty() && !t.equals(String.valueOf(pageNo))) {
                                notesText.append(t).append('\n');
                            }
                        }
                    }
                    if (!notesText.isEmpty()) {
                        text.append("\n[讲稿备注] ").append(notesText.toString().strip()).append('\n');
                    }
                }
                pages.add(new PageSegment(pageNo, text.toString().strip(), pageImages));
            }
        }
        return finalizeDocument(pages, true);
    }

    private void collectXslfShapes(List<XSLFShape> shapes, int pageNo,
                                   StringBuilder text, List<RawCandidateImage> pageImages) {
        for (XSLFShape shape : shapes) {
            if (shape instanceof XSLFTextShape textShape) {
                String t = safeTrim(textShape.getText());
                if (!t.isEmpty()) {
                    text.append(t).append('\n');
                }
            } else if (shape instanceof XSLFTable table) {
                appendXslfTable(table, text);
            } else if (shape instanceof XSLFPictureShape pic) {
                if (isDecorativeHintName(pic.getShapeName())) {
                    log.debug("跳过疑似表情包/装饰图元, page={}, name={}", pageNo, pic.getShapeName());
                    continue;
                }
                XSLFPictureData data = pic.getPictureData();
                if (data != null) {
                    RawCandidateImage candidate = normalizePicture(
                            pageNo, data.getData(), data.getContentType(), data.getType());
                    if (candidate != null) {
                        pageImages.add(candidate);
                    }
                }
            } else if (shape instanceof XSLFGroupShape group) {
                collectXslfShapes(group.getShapes(), pageNo, text, pageImages);
            }
        }
    }

    private void appendXslfTable(XSLFTable table, StringBuilder text) {
        for (XSLFTableRow row : table.getRows()) {
            List<String> cells = row.getCells().stream()
                    .map(XSLFTableCell::getText)
                    .map(s -> safeTrim(s).replace('\n', ' '))
                    .toList();
            if (cells.stream().anyMatch(c -> !c.isEmpty())) {
                text.append("| ").append(String.join(" | ", cells)).append(" |\n");
            }
        }
    }

    // ==================== PPT (legacy binary) ====================

    private ParsedDocument parsePpt(File file) throws IOException {
        List<PageSegment> pages = new ArrayList<>();
        try (InputStream in = new FileInputStream(file);
             HSLFSlideShow ppt = new HSLFSlideShow(in)) {
            List<HSLFSlide> slides = ppt.getSlides();
            for (int i = 0; i < slides.size(); i++) {
                int pageNo = i + 1;
                HSLFSlide slide = slides.get(i);
                StringBuilder text = new StringBuilder();
                List<RawCandidateImage> pageImages = new ArrayList<>();
                collectHslfShapes(slide.getShapes(), pageNo, text, pageImages);
                pages.add(new PageSegment(pageNo, text.toString().strip(), pageImages));
            }
        }
        return finalizeDocument(pages, true);
    }

    private void collectHslfShapes(List<HSLFShape> shapes, int pageNo,
                                   StringBuilder text, List<RawCandidateImage> pageImages) {
        for (HSLFShape shape : shapes) {
            if (shape instanceof HSLFTextShape textShape) {
                String t = safeTrim(textShape.getText());
                if (!t.isEmpty()) {
                    text.append(t).append('\n');
                }
            } else if (shape instanceof HSLFTable table) {
                for (int r = 0; r < table.getNumberOfRows(); r++) {
                    List<String> cells = new ArrayList<>();
                    for (int c = 0; c < table.getNumberOfColumns(); c++) {
                        HSLFTableCell cell = table.getCell(r, c);
                        cells.add(cell == null ? "" : safeTrim(cell.getText()).replace('\n', ' '));
                    }
                    if (cells.stream().anyMatch(s -> !s.isEmpty())) {
                        text.append("| ").append(String.join(" | ", cells)).append(" |\n");
                    }
                }
            } else if (shape instanceof HSLFPictureShape pic) {
                HSLFPictureData data = pic.getPictureData();
                if (data != null) {
                    RawCandidateImage candidate = normalizePicture(
                            pageNo, data.getData(), data.getContentType(), data.getType());
                    if (candidate != null) {
                        pageImages.add(candidate);
                    }
                }
            } else if (shape instanceof HSLFGroupShape group) {
                collectHslfShapes(group.getShapes(), pageNo, text, pageImages);
            }
        }
    }

    // ==================== PDF ====================

    private ParsedDocument parsePdf(File file) throws IOException {
        List<PageSegment> pages = new ArrayList<>();
        try (PDDocument document = Loader.loadPDF(file)) {
            int total = document.getNumberOfPages();
            PDFTextStripper stripper = new PDFTextStripper();
            for (int pageNo = 1; pageNo <= total; pageNo++) {
                stripper.setStartPage(pageNo);
                stripper.setEndPage(pageNo);
                String text = safeTrim(stripper.getText(document));
                List<RawCandidateImage> pageImages = new ArrayList<>();
                PDPage page = document.getPage(pageNo - 1);
                if (page.getResources() != null) {
                    collectPdfResources(page.getResources(), pageNo, pageImages, new HashSet<>(), 0);
                }
                pages.add(new PageSegment(pageNo, text, pageImages));
            }
        }
        return finalizeDocument(pages, true);
    }

    private void collectPdfResources(PDResources resources, int pageNo,
                                     List<RawCandidateImage> pageImages,
                                     Set<Object> visited, int depth) {
        if (resources == null || depth > 4) {
            return;
        }
        for (COSName name : resources.getXObjectNames()) {
            try {
                PDXObject xObject = resources.getXObject(name);
                if (xObject == null || !visited.add(xObject.getCOSObject())) {
                    continue;
                }
                if (xObject instanceof PDImageXObject imageXObject) {
                    int w = imageXObject.getWidth();
                    int h = imageXObject.getHeight();
                    if (w < MIN_IMAGE_WIDTH || h < MIN_IMAGE_HEIGHT
                            || w > MAX_IMAGE_DIMENSION || h > MAX_IMAGE_DIMENSION) {
                        continue;
                    }
                    double ratio = Math.max((double) w / h, (double) h / w);
                    if (ratio > MAX_ASPECT_RATIO) {
                        continue;
                    }
                    BufferedImage buffered = imageXObject.getImage();
                    if (buffered == null) {
                        continue;
                    }
                    ImageVisualProfile profile = analyzeVisualProfile(buffered);
                    if (isLikelyEmojiOrSticker(w, h, ratio, profile)) {
                        log.debug("跳过 PDF 中疑似表情包/暖黄贴纸图, page={}, {}x{}", pageNo, w, h);
                        continue;
                    }
                    String visualHint = computeVisualHint(w, h, ratio, profile);
                    ByteArrayOutputStream baos = new ByteArrayOutputStream();
                    if (!ImageIO.write(buffered, "png", baos)) {
                        continue;
                    }
                    byte[] pngBytes = baos.toByteArray();
                    if (pngBytes.length >= MIN_IMAGE_BYTES && pngBytes.length <= MAX_IMAGE_BYTES) {
                        pageImages.add(new RawCandidateImage(
                                pageNo, "image/png", "png", pngBytes, w, h, sha256(pngBytes), visualHint));
                    }
                } else if (xObject instanceof PDFormXObject form && form.getResources() != null) {
                    collectPdfResources(form.getResources(), pageNo, pageImages, visited, depth + 1);
                }
            } catch (Exception ex) {
                log.debug("跳过无法解码的 PDF 图片对象, page={}: {}", pageNo, ex.getMessage());
            }
        }
    }

    // ==================== DOCX ====================

    private ParsedDocument parseDocx(File file) throws IOException {
        List<PageSegment> segments = new ArrayList<>();
        try (InputStream in = new FileInputStream(file);
             XWPFDocument doc = new XWPFDocument(in)) {
            int segIndex = 0;
            StringBuilder currentText = new StringBuilder();
            List<RawCandidateImage> currentImages = new ArrayList<>();

            for (IBodyElement element : doc.getBodyElements()) {
                if (element instanceof XWPFParagraph paragraph) {
                    String t = safeTrim(paragraph.getText());
                    if (!t.isEmpty()) {
                        currentText.append(t).append('\n');
                    }
                    for (XWPFRun run : paragraph.getRuns()) {
                        for (XWPFPicture pic : run.getEmbeddedPictures()) {
                            XWPFPictureData data = pic.getPictureData();
                            if (data != null) {
                                RawCandidateImage candidate = normalizeDocxPicture(data);
                                if (candidate != null) {
                                    currentImages.add(candidate);
                                }
                            }
                        }
                    }
                    // 每出现图片后切分一个逻辑段，保证图片标记紧跟对应段落文本
                    if (!currentImages.isEmpty()) {
                        segments.add(new PageSegment(++segIndex, currentText.toString().strip(), currentImages));
                        currentText = new StringBuilder();
                        currentImages = new ArrayList<>();
                    }
                } else if (element instanceof XWPFTable table) {
                    for (XWPFTableRow row : table.getRows()) {
                        List<String> cells = row.getTableCells().stream()
                                .map(XWPFTableCell::getText)
                                .map(s -> safeTrim(s).replace('\n', ' '))
                                .toList();
                        if (cells.stream().anyMatch(c -> !c.isEmpty())) {
                            currentText.append("| ").append(String.join(" | ", cells)).append(" |\n");
                        }
                    }
                }
            }
            if (!currentText.isEmpty() || !currentImages.isEmpty()) {
                segments.add(new PageSegment(++segIndex, currentText.toString().strip(), currentImages));
            }
        }
        return finalizeDocument(segments, false);
    }

    private RawCandidateImage normalizeDocxPicture(XWPFPictureData data) {
        String ext = data.suggestFileExtension();
        String mime = switch (ext == null ? "" : ext.toLowerCase()) {
            case "png" -> "image/png";
            case "jpg", "jpeg" -> "image/jpeg";
            case "gif" -> "image/gif";
            case "bmp" -> "image/bmp";
            case "tif", "tiff" -> "image/tiff";
            default -> null;
        };
        if (mime == null) {
            return null;
        }
        return normalizeRawImage(1, data.getData(), mime);
    }

    // ==================== Image Filtering & Document Assembly ====================

    private RawCandidateImage normalizePicture(int pageNo, byte[] rawBytes, String contentType,
                                               PictureData.PictureType type) {
        if (rawBytes == null || rawBytes.length < MIN_IMAGE_BYTES || rawBytes.length > MAX_IMAGE_BYTES) {
            return null;
        }
        if (type == PictureData.PictureType.EMF || type == PictureData.PictureType.WMF
                || type == PictureData.PictureType.PICT || type == PictureData.PictureType.EPS
                || type == PictureData.PictureType.SVG) {
            return null;
        }
        String mime = contentType;
        if (mime == null || mime.isBlank()) {
            mime = switch (type) {
                case PNG -> "image/png";
                case JPEG -> "image/jpeg";
                case GIF -> "image/gif";
                case BMP -> "image/bmp";
                case TIFF -> "image/tiff";
                default -> null;
            };
        }
        return normalizeRawImage(pageNo, rawBytes, mime);
    }

    private RawCandidateImage normalizeRawImage(int pageNo, byte[] rawBytes, String mime) {
        if (mime == null || rawBytes == null || rawBytes.length < MIN_IMAGE_BYTES || rawBytes.length > MAX_IMAGE_BYTES) {
            return null;
        }
        try {
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(rawBytes));
            if (img == null) {
                return null;
            }
            int w = img.getWidth();
            int h = img.getHeight();
            if (w < MIN_IMAGE_WIDTH || h < MIN_IMAGE_HEIGHT
                    || w > MAX_IMAGE_DIMENSION || h > MAX_IMAGE_DIMENSION) {
                return null;
            }
            double ratio = Math.max((double) w / h, (double) h / w);
            if (ratio > MAX_ASPECT_RATIO) {
                return null;
            }
            if ("image/gif".equals(mime) && isAnimatedGif(rawBytes)) {
                log.debug("跳过动态 GIF 表情包/动画图, page={}, {}x{}", pageNo, w, h);
                return null;
            }
            ImageVisualProfile profile = analyzeVisualProfile(img);
            if (isLikelyEmojiOrSticker(w, h, ratio, profile)) {
                log.debug("跳过疑似表情包/暖黄贴纸图, page={}, {}x{}, borderBg={}, warmSat={}",
                        pageNo, w, h, profile.borderBgRatio(), profile.warmSatRatio());
                return null;
            }
            String visualHint = computeVisualHint(w, h, ratio, profile);
            String finalMime;
            String ext;
            byte[] finalBytes;
            if ("image/png".equals(mime) || "image/jpeg".equals(mime) || "image/gif".equals(mime)) {
                finalMime = mime;
                ext = "image/jpeg".equals(mime) ? "jpg" : ("image/gif".equals(mime) ? "gif" : "png");
                finalBytes = rawBytes;
            } else {
                // BMP / TIFF 转码为标准 PNG
                ByteArrayOutputStream baos = new ByteArrayOutputStream();
                if (!ImageIO.write(img, "png", baos)) {
                    return null;
                }
                finalBytes = baos.toByteArray();
                if (finalBytes.length < MIN_IMAGE_BYTES || finalBytes.length > MAX_IMAGE_BYTES) {
                    return null;
                }
                finalMime = "image/png";
                ext = "png";
            }
            return new RawCandidateImage(pageNo, finalMime, ext, finalBytes, w, h, sha256(finalBytes), visualHint);
        } catch (Exception ex) {
            log.debug("跳过无法解码的文档图片, page={}: {}", pageNo, ex.getMessage());
            return null;
        }
    }

    private ParsedDocument finalizeDocument(List<PageSegment> segments, boolean emitPageHeaders) {
        // 1. 统计每个哈希出现在多少个不同页，剔除反复出现的页眉/页脚/校徽水印
        Map<String, Set<Integer>> pagesByHash = new HashMap<>();
        for (PageSegment seg : segments) {
            for (RawCandidateImage img : seg.images()) {
                pagesByHash.computeIfAbsent(img.sha256(), k -> new HashSet<>()).add(seg.pageNo());
            }
        }
        Set<String> watermarks = new HashSet<>();
        if (emitPageHeaders && segments.size() >= REPEATED_WATERMARK_MIN_DOC_PAGES) {
            for (Map.Entry<String, Set<Integer>> entry : pagesByHash.entrySet()) {
                if (entry.getValue().size() >= REPEATED_WATERMARK_PAGES) {
                    watermarks.add(entry.getKey());
                }
            }
        }

        // 2. 去重并保留首次出现位置
        List<IndexedCandidate> unique = new ArrayList<>();
        Set<String> seenHashes = new HashSet<>();
        for (int segIdx = 0; segIdx < segments.size(); segIdx++) {
            PageSegment seg = segments.get(segIdx);
            for (RawCandidateImage img : seg.images()) {
                if (watermarks.contains(img.sha256()) || !seenHashes.add(img.sha256())) {
                    continue;
                }
                unique.add(new IndexedCandidate(segIdx, unique.size(), img));
            }
        }

        // 3. 若超出单文档上限，按像素面积择优保留最重要的 40 张，再还原阅读顺序
        Set<Integer> keptIndices;
        if (unique.size() > MAX_IMAGES_PER_DOCUMENT) {
            keptIndices = unique.stream()
                    .sorted(Comparator.comparingLong((IndexedCandidate c) -> (long) c.img().width() * c.img().height()).reversed())
                    .limit(MAX_IMAGES_PER_DOCUMENT)
                    .map(IndexedCandidate::order)
                    .collect(Collectors.toSet());
        } else {
            keptIndices = unique.stream().map(IndexedCandidate::order).collect(Collectors.toSet());
        }

        Map<Integer, List<ParsedDocument.ExtractedImage>> imagesBySegment = new LinkedHashMap<>();
        Map<String, String> hintByKey = new HashMap<>();
        List<ParsedDocument.ExtractedImage> finalImages = new ArrayList<>();
        int seq = 0;
        for (IndexedCandidate candidate : unique) {
            if (!keptIndices.contains(candidate.order())) {
                continue;
            }
            seq++;
            RawCandidateImage raw = candidate.img();
            String key = "IMG_" + seq;
            String fileName = String.format("page-%d-fig-%d.%s", raw.pageNo(), seq, raw.ext());
            ParsedDocument.ExtractedImage extracted = new ParsedDocument.ExtractedImage(
                    key, raw.pageNo(), fileName, raw.mime(), raw.bytes(), raw.width(), raw.height());
            finalImages.add(extracted);
            if (raw.visualHint() != null && !raw.visualHint().isBlank()) {
                hintByKey.put(key, raw.visualHint());
            }
            imagesBySegment.computeIfAbsent(candidate.segmentIndex(), k -> new ArrayList<>()).add(extracted);
        }

        // 4. 组装带真实页码与图片占位符的结构化文本
        StringBuilder out = new StringBuilder();
        for (int segIdx = 0; segIdx < segments.size(); segIdx++) {
            PageSegment seg = segments.get(segIdx);
            List<ParsedDocument.ExtractedImage> segImgs = imagesBySegment.getOrDefault(segIdx, List.of());
            if (seg.text().isEmpty() && segImgs.isEmpty()) {
                continue;
            }
            if (out.length() > 0) {
                out.append("\n\n");
            }
            if (emitPageHeaders) {
                out.append("=== 第 ").append(seg.pageNo()).append(" 页 ===\n");
            }
            if (!seg.text().isEmpty()) {
                out.append(seg.text());
            }
            for (ParsedDocument.ExtractedImage img : segImgs) {
                if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') {
                    out.append('\n');
                }
                String hint = hintByKey.get(img.assetKey());
                String hintSuffix = hint == null ? "" : " | " + hint;
                if (emitPageHeaders) {
                    out.append(String.format("[文档图片 %s | 第%d页 | %dx%d%s]",
                            img.assetKey(), img.pageNo(), img.width(), img.height(), hintSuffix));
                } else {
                    out.append(String.format("[文档图片 %s | %dx%d%s]",
                            img.assetKey(), img.width(), img.height(), hintSuffix));
                }
            }
        }
        return new ParsedDocument(out.toString().strip(), finalImages);
    }

    static boolean isDecorativeHintName(String name) {
        return name != null && !name.isBlank() && DECORATIVE_NAME_PATTERN.matcher(name).find();
    }

    static boolean isAnimatedGif(byte[] rawBytes) {
        try (ImageInputStream iis = ImageIO.createImageInputStream(new ByteArrayInputStream(rawBytes))) {
            if (iis == null) {
                return false;
            }
            Iterator<ImageReader> readers = ImageIO.getImageReadersByFormatName("gif");
            if (!readers.hasNext()) {
                return false;
            }
            ImageReader reader = readers.next();
            try {
                reader.setInput(iis, false, false);
                return reader.getNumImages(true) > 1;
            } finally {
                reader.dispose();
            }
        } catch (Exception ignored) {
            return false;
        }
    }

    static ImageVisualProfile analyzeVisualProfile(BufferedImage img) {
        int w = img.getWidth();
        int h = img.getHeight();
        int grid = 48;
        int borderTotal = 0;
        int borderBg = 0;
        int fgCount = 0;
        int highSatCount = 0;
        int warmSatCount = 0;
        float[] hsb = new float[3];

        for (int gy = 0; gy < grid; gy++) {
            int y = Math.min(h - 1, (int) ((gy + 0.5) * h / grid));
            for (int gx = 0; gx < grid; gx++) {
                int x = Math.min(w - 1, (int) ((gx + 0.5) * w / grid));
                int argb = img.getRGB(x, y);
                int a = (argb >>> 24) & 0xFF;
                int r = (argb >>> 16) & 0xFF;
                int g = (argb >>> 8) & 0xFF;
                int b = argb & 0xFF;
                boolean isBg = a < 20 || (r > 235 && g > 235 && b > 235);
                if (gx < 2 || gx >= grid - 2 || gy < 2 || gy >= grid - 2) {
                    borderTotal++;
                    if (isBg) {
                        borderBg++;
                    }
                }
                if (a >= 20 && !(r > 238 && g > 238 && b > 238)) {
                    fgCount++;
                    Color.RGBtoHSB(r, g, b, hsb);
                    float deg = hsb[0] * 360f;
                    if (hsb[1] > 0.45f && hsb[2] > 0.50f) {
                        highSatCount++;
                        if (deg >= 22f && deg <= 68f) {
                            warmSatCount++;
                        }
                    }
                }
            }
        }

        double borderBgRatio = borderTotal == 0 ? 0.0 : (double) borderBg / borderTotal;
        double highSatRatio = fgCount == 0 ? 0.0 : (double) highSatCount / fgCount;
        double warmSatRatio = fgCount == 0 ? 0.0 : (double) warmSatCount / fgCount;
        return new ImageVisualProfile(borderBgRatio, highSatRatio, warmSatRatio);
    }

    /**
     * 过滤经典高饱和暖黄 Emoji/表情包贴纸（如常见圆形黄色笑脸/思考/点赞表情）：
     * 仅在尺寸紧凑、接近正方形、四周为纯白或透明背景且前景大面积为高饱和暖黄/橙色时命中，
     * 避免误杀宽幅图表、深色截图或人物肖像。
     */
    static boolean isLikelyEmojiOrSticker(int w, int h, double aspectRatio, ImageVisualProfile profile) {
        return Math.max(w, h) <= EMOJI_MAX_DIMENSION
                && aspectRatio <= EMOJI_MAX_ASPECT_RATIO
                && profile.borderBgRatio() >= 0.65
                && profile.warmSatRatio() >= 0.50;
    }

    static String computeVisualHint(int w, int h, double aspectRatio, ImageVisualProfile profile) {
        if (Math.max(w, h) <= 520
                && aspectRatio <= 1.40
                && profile.borderBgRatio() >= 0.55
                && profile.highSatRatio() >= 0.50) {
            return "疑似装饰/卡通图，若非教学图示请跳过";
        }
        return null;
    }

    private static String safeTrim(String text) {
        return text == null ? "" : text.replace("\r\n", "\n").replace('\r', '\n').strip();
    }

    private static String sha256(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    record ImageVisualProfile(double borderBgRatio, double highSatRatio, double warmSatRatio) {
    }

    private record PageSegment(int pageNo, String text, List<RawCandidateImage> images) {
    }

    private record RawCandidateImage(
            int pageNo, String mime, String ext, byte[] bytes, int width, int height, String sha256, String visualHint
    ) {
    }

    private record IndexedCandidate(int segmentIndex, int order, RawCandidateImage img) {
    }
}
