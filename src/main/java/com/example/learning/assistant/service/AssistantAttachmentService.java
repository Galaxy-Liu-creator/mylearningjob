package com.example.learning.assistant.service;

import com.example.learning.ai.dto.AnthropicMessageRequest;
import com.example.learning.assistant.dto.AskRequest;
import com.example.learning.assistant.dto.AttachmentUploadVO;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.service.DocumentParserService;
import com.example.learning.file.service.FileStorage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * AI 助教附件：上传校验/存储 + 提问时构建 AI 上下文。
 * 文本/文档类（代码、md、pdf、word、excel 等）用 Tika 抽取文本拼入提示词；
 * 图片（png/jpg/jpeg/gif/webp，Anthropic 支持的四种媒体类型）转 base64 作为视觉输入。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AssistantAttachmentService {

    private static final String URL_PREFIX = "/upload/";
    private static final long MAX_DOC_SIZE = 10L * 1024 * 1024;
    private static final long MAX_IMAGE_SIZE = 5L * 1024 * 1024;
    /** 单附件抽取文本上限（字符），避免提示词失控 */
    private static final int MAX_TEXT_PER_FILE = 20_000;

    private static final Map<String, String> IMAGE_MEDIA_TYPES = Map.of(
            "png", "image/png",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "gif", "image/gif",
            "webp", "image/webp");

    private static final Set<String> DOCUMENT_EXTENSIONS = Set.of(
            "md", "markdown", "txt", "log", "rtf",
            "pdf", "doc", "docx", "ppt", "pptx", "xls", "xlsx", "csv",
            "c", "h", "cpp", "hpp", "cc", "java", "go", "py", "js", "ts", "jsx", "tsx", "vue",
            "json", "xml", "yml", "yaml", "sql", "sh", "bat", "html", "css",
            "kt", "rs", "rb", "php", "cs");

    private final FileStorage fileStorage;
    private final DocumentParserService documentParserService;

    /** 上传附件：按扩展名区分图片/文档并校验大小，按用户分目录存储后返回 /upload/... 地址 */
    public AttachmentUploadVO upload(Long userId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择上传文件");
        }
        String extension = extensionOf(file.getOriginalFilename());
        boolean isImage = IMAGE_MEDIA_TYPES.containsKey(extension);
        if (!isImage && !DOCUMENT_EXTENSIONS.contains(extension)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "不支持的附件类型: " + extension);
        }
        long maxSize = isImage ? MAX_IMAGE_SIZE : MAX_DOC_SIZE;
        if (file.getSize() > maxSize) {
            throw new BusinessException(ErrorCode.PARAM_ERROR,
                    isImage ? "图片不能超过5MB" : "文件不能超过10MB");
        }
        String relativePath = fileStorage.store(file, userDir(userId));
        return new AttachmentUploadVO(URL_PREFIX + relativePath, file.getOriginalFilename(),
                isImage ? "image" : "document", file.getSize());
    }

    /** 附件构建出的 AI 上下文：text 拼入用户提示词，imageBlocks 作为多模态 content block */
    public record AttachmentContext(String text, List<Object> imageBlocks) {
        public boolean isEmpty() {
            return text.isEmpty() && imageBlocks.isEmpty();
        }
    }

    /**
     * 把提问携带的附件解析为 AI 上下文。
     * 单个附件解析失败不阻断提问，以占位说明降级。
     */
    public AttachmentContext buildContext(Long userId, List<AskRequest.AttachmentRef> attachments) {
        if (attachments == null || attachments.isEmpty()) {
            return new AttachmentContext("", List.of());
        }
        StringBuilder text = new StringBuilder();
        List<Object> imageBlocks = new ArrayList<>();
        for (int i = 0; i < attachments.size(); i++) {
            AskRequest.AttachmentRef ref = attachments.get(i);
            String name = ref.name() == null ? "未命名" : ref.name();
            try {
                Resource resource = loadResource(userId, ref.url());
                String extension = extensionOf(ref.url());
                String mediaType = IMAGE_MEDIA_TYPES.get(extension);
                if (mediaType != null) {
                    imageBlocks.add(toImageBlock(resource, mediaType));
                    text.append("附件[").append(i + 1).append("]（文件名：").append(name)
                            .append("）为图片，已作为图像输入提供。\n\n");
                } else {
                    text.append("附件[").append(i + 1).append("]（文件名：").append(name).append("）内容：\n")
                            .append(extractText(resource)).append("\n\n");
                }
            } catch (Exception e) {
                log.warn("附件解析失败, url={}, name={}: {}", ref.url(), name, e.getMessage());
                text.append("附件[").append(i + 1).append("]（文件名：").append(name)
                        .append("）读取失败，无法提供内容。\n\n");
            }
        }
        return new AttachmentContext(text.toString(), imageBlocks);
    }

    /**
     * 校验并加载附件：仅允许当前用户 assistant/{userId}/ 目录下的文件，
     * 防止把上传根目录里他人的文件（含导入的教学文档）喂给模型造成越权读取。
     * FileStorage.load 另有目录穿越与存在性检查。
     */
    private Resource loadResource(Long userId, String url) {
        String ownedPrefix = URL_PREFIX + userDir(userId) + "/";
        if (url == null || !url.startsWith(ownedPrefix)) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "非法的附件地址");
        }
        return fileStorage.load(url.substring(URL_PREFIX.length()));
    }

    private String userDir(Long userId) {
        return "assistant/" + userId;
    }

    private Object toImageBlock(Resource resource, String mediaType) throws Exception {
        byte[] bytes;
        try (InputStream in = resource.getInputStream()) {
            bytes = in.readAllBytes();
        }
        if (bytes.length > MAX_IMAGE_SIZE) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "图片过大");
        }
        return AnthropicMessageRequest.ImageBlock.base64(mediaType, Base64.getEncoder().encodeToString(bytes));
    }

    private String extractText(Resource resource) throws Exception {
        String content = documentParserService.parseDocument(resource.getFile().getAbsolutePath());
        if (content.length() > MAX_TEXT_PER_FILE) {
            return content.substring(0, MAX_TEXT_PER_FILE) + "\n…（内容过长，已截断）";
        }
        return content;
    }

    private String extensionOf(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).toLowerCase();
    }
}
