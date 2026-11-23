package com.example.learning.assistant.service;

import com.example.learning.ai.client.AiClient;
import com.example.learning.ai.dto.ChatCompletionRequest;
import com.example.learning.assistant.dto.AskRequest;
import com.example.learning.assistant.dto.AttachmentUploadVO;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.service.DocumentParserService;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.service.FileStorage;
import com.example.learning.file.service.StoredFileService;
import com.example.learning.subject.repository.SubjectRepository;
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
 * 图片（png/jpg/jpeg/gif/webp，使用 OpenAI image_url 内容块）转 base64 作为视觉输入。
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AssistantAttachmentService {

    // 文档大小闸门在 StoredFileService.uploadAssistantAttachment（app.upload.max-attachment-bytes）。
    // 此处原有一个同名常量 MAX_DOC_SIZE 从未被引用，删除以免与真实上限不一致。
    private static final long MAX_IMAGE_SIZE = 5L * 1024 * 1024;
    /** 单附件抽取文本上限（字符），避免提示词失控 */
    private static final int MAX_TEXT_PER_FILE = 20_000;

    private static final Map<String, String> IMAGE_MEDIA_TYPES = Map.of(
            "png", "image/png",
            "jpg", "image/jpeg",
            "jpeg", "image/jpeg",
            "gif", "image/gif",
            "webp", "image/webp");

    private final FileStorage fileStorage;
    private final StoredFileService storedFileService;
    private final DocumentParserService documentParserService;
    private final SubjectRepository subjectRepository;

    /** 兼容旧调用：不绑定学科上传附件。 */
    public AttachmentUploadVO upload(Long userId, MultipartFile file) {
        return upload(userId, null, file);
    }

    /** 上传附件：校验文件并按需绑定启用中的学科，防止跨学科复用临时附件。 */
    public AttachmentUploadVO upload(Long userId, Long subjectId, MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "请选择上传文件");
        }
        if (subjectId != null) {
            boolean enabled = subjectRepository.findById(subjectId)
                    .filter(s -> Integer.valueOf(1).equals(s.getStatus()))
                    .isPresent();
            if (!enabled) {
                throw new BusinessException(ErrorCode.SUBJECT_NOT_FOUND, "学科不存在或已禁用");
            }
        }
        StoredFile stored = storedFileService.uploadAssistantAttachment(userId, subjectId, file);
        boolean isImage = stored.getDetectedMediaType().startsWith("image/");
        String url = "/api/files/" + stored.getId() + "/download";
        return new AttachmentUploadVO(stored.getId(), url, stored.getOriginalName(),
                isImage ? "image" : "document", stored.getSizeBytes());
    }

    /** 附件构建出的 AI 上下文：text 拼入用户提示词，imageBlocks 与 neutral images 兼容多协议视觉输入 */
    public record AttachmentContext(String text, List<Object> imageBlocks, List<AiClient.ImageInput> images) {
        public AttachmentContext(String text, List<Object> imageBlocks) {
            this(text, imageBlocks, extractImageInputs(imageBlocks));
        }

        public boolean isEmpty() {
            return text.isEmpty() && imageBlocks.isEmpty() && images.isEmpty();
        }
    }

    /** 兼容旧调用：无学科上下文构建附件内容。 */
    public AttachmentContext buildContext(Long userId, List<AskRequest.AttachmentRef> attachments) {
        return buildContext(userId, null, attachments);
    }

    /**
     * 把提问携带的附件解析为 AI 上下文。
     * 权限、学科归属、非法引用与超限错误显式失败；仅文件解析/IO 故障在上下文中告知模型无法读取。
     */
    public AttachmentContext buildContext(Long userId, Long subjectId, List<AskRequest.AttachmentRef> attachments) {
        if (attachments == null || attachments.isEmpty()) {
            return new AttachmentContext("", List.of(), List.of());
        }
        StringBuilder text = new StringBuilder();
        List<Object> imageBlocks = new ArrayList<>();
        List<AiClient.ImageInput> images = new ArrayList<>();
        for (int i = 0; i < attachments.size(); i++) {
            AskRequest.AttachmentRef ref = attachments.get(i);
            String name = ref.name() == null ? "未命名" : ref.name();
            StoredFile stored = storedFileService.requireSafe(resolveId(ref), userId,
                    StoredFile.Purpose.ASSISTANT_ATTACHMENT, false);
            if (stored.getSubjectId() != null && subjectId != null && !stored.getSubjectId().equals(subjectId)) {
                throw new BusinessException(ErrorCode.FORBIDDEN, "附件不属于当前学科");
            }
            try {
                Resource resource = fileStorage.load(stored.getStorageKey());
                String mediaType = stored.getDetectedMediaType().startsWith("image/")
                        ? stored.getDetectedMediaType() : null;
                if (mediaType != null) {
                    String b64 = readImageBase64(resource);
                    imageBlocks.add(ChatCompletionRequest.ImageBlock.base64(mediaType, b64));
                    images.add(new AiClient.ImageInput(mediaType, b64));
                    text.append("附件[").append(i + 1).append("]（文件名：").append(name)
                            .append("）为图片，已作为图像输入提供。\n\n");
                } else {
                    text.append("附件[").append(i + 1).append("]（文件名：").append(name).append("）内容：\n")
                            .append(extractText(resource)).append("\n\n");
                }
            } catch (BusinessException e) {
                throw e;
            } catch (Exception e) {
                log.warn("附件解析失败, fileId={}, name={}: {}", stored.getId(), name, e.getMessage());
                text.append("附件[").append(i + 1).append("]（文件名：").append(name)
                        .append("）读取失败，无法提供内容。\n\n");
            }
        }
        return new AttachmentContext(text.toString(), imageBlocks, images);
    }

    /**
     * 校验并加载附件：仅允许当前用户 assistant/{userId}/ 目录下的文件，
     * 防止把上传根目录里他人的文件（含导入的教学文档）喂给模型造成越权读取。
     * FileStorage.load 另有目录穿越与存在性检查。
     */
    private Long resolveId(AskRequest.AttachmentRef ref) {
        if (ref.id() != null) return ref.id();
        if (ref.url() != null && ref.url().matches("/api/files/\\d+/download")) {
            String value = ref.url().substring("/api/files/".length(), ref.url().lastIndexOf('/'));
            return Long.valueOf(value);
        }
        throw new BusinessException(ErrorCode.PARAM_ERROR, "非法的附件引用");
    }

    private String readImageBase64(Resource resource) throws Exception {
        byte[] bytes;
        try (InputStream in = resource.getInputStream()) {
            bytes = in.readAllBytes();
        }
        if (bytes.length > MAX_IMAGE_SIZE) {
            throw new BusinessException(ErrorCode.PARAM_ERROR, "图片过大");
        }
        return Base64.getEncoder().encodeToString(bytes);
    }

    private static List<AiClient.ImageInput> extractImageInputs(List<Object> imageBlocks) {
        if (imageBlocks == null || imageBlocks.isEmpty()) {
            return List.of();
        }
        List<AiClient.ImageInput> extracted = new ArrayList<>();
        for (Object block : imageBlocks) {
            if (block instanceof ChatCompletionRequest.ImageBlock ib && ib.imageUrl() != null && ib.imageUrl().url() != null) {
                String dataUrl = ib.imageUrl().url();
                if (dataUrl.startsWith("data:")) {
                    int semi = dataUrl.indexOf(";base64,");
                    if (semi > 5) {
                        extracted.add(new AiClient.ImageInput(dataUrl.substring(5, semi), dataUrl.substring(semi + 8)));
                    }
                }
            }
        }
        return extracted;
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
