package com.example.learning.document.service;

import com.example.learning.ai.dto.LearningResourceExtractionResult;
import com.example.learning.ai.dto.QuestionBankExtractionResult;
import com.example.learning.ai.service.AiExtractionService;
import com.example.learning.common.exception.BusinessException;
import com.example.learning.common.result.ErrorCode;
import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.File;
import java.util.List;

/**
 * 文档导入任务服务
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class DocumentImportService {

    private final DocumentImportTaskRepository taskRepository;
    private final DocumentParserService parserService;
    private final AiExtractionService aiExtractionService;
    private final ObjectMapper objectMapper;

    /**
     * 创建导入任务
     */
    @Transactional
    public DocumentImportTask createTask(String fileName, String fileUrl, ImportType importType,
                                          Long subjectId, Long categoryId) {
        DocumentImportTask task = new DocumentImportTask();
        task.setFileName(fileName);
        task.setFileUrl(fileUrl);
        task.setImportType(importType);
        task.setSubjectId(subjectId);
        task.setCategoryId(categoryId);
        task.setStatus(TaskStatus.UPLOADED);

        return taskRepository.save(task);
    }

    /**
     * 解析文档。
     * 注意：不加 @Transactional —— 失败时需要把 FAILED 状态落库，
     * 若整个方法在一个事务里，抛异常会连同状态更新一起回滚。
     */
    public void parseDocument(Long taskId, String uploadDir) {
        DocumentImportTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TASK_NOT_FOUND));

        try {
            // 更新状态为解析中
            task.setStatus(TaskStatus.PARSING);
            taskRepository.save(task);

            // 构建完整文件路径
            String filePath = uploadDir + File.separator + task.getFileUrl().replace("/upload/", "");

            // 使用Tika解析文档
            String extractedText = parserService.parseDocument(filePath);

            // 保存提取的文本
            task.setExtractedText(extractedText);
            task.setStatus(TaskStatus.AI_EXTRACTING);
            taskRepository.save(task);

            log.info("文档解析完成, taskId={}, 文本长度={}", taskId, extractedText.length());
        } catch (Exception e) {
            log.error("文档解析失败, taskId={}", taskId, e);
            task.setStatus(TaskStatus.FAILED);
            task.setErrorMessage(e.getMessage());
            taskRepository.save(task);
            throw new BusinessException(ErrorCode.PARSE_FAILED, e.getMessage());
        }
    }

    /**
     * AI抽取。
     * 注意：不加 @Transactional，原因同 parseDocument —— 保证失败状态能落库。
     */
    public void aiExtract(Long taskId, String subjectName) {
        DocumentImportTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TASK_NOT_FOUND));

        if (task.getExtractedText() == null || task.getExtractedText().isEmpty()) {
            throw new BusinessException(ErrorCode.DATA_NOT_READY, "文档尚未解析");
        }

        try {
            String aiResultJson;

            if (task.getImportType() == ImportType.QUESTION_BANK) {
                // 抽取题目
                QuestionBankExtractionResult result = aiExtractionService.extractQuestions(
                        task.getExtractedText(), subjectName);
                aiResultJson = objectMapper.writeValueAsString(result);
            } else {
                // 提炼学习资源
                LearningResourceExtractionResult result = aiExtractionService.extractLearningResource(
                        task.getExtractedText(), subjectName);
                aiResultJson = objectMapper.writeValueAsString(result);
            }

            // 保存AI抽取结果
            task.setAiResult(aiResultJson);
            task.setStatus(TaskStatus.REVIEWING);
            taskRepository.save(task);

            log.info("AI抽取完成, taskId={}", taskId);
        } catch (JsonProcessingException e) {
            log.error("序列化AI结果失败, taskId={}", taskId, e);
            task.setStatus(TaskStatus.FAILED);
            task.setErrorMessage("序列化AI结果失败");
            taskRepository.save(task);
            throw new BusinessException(ErrorCode.INTERNAL_ERROR, "序列化AI结果失败");
        } catch (Exception e) {
            log.error("AI抽取失败, taskId={}", taskId, e);
            task.setStatus(TaskStatus.FAILED);
            task.setErrorMessage(e.getMessage());
            taskRepository.save(task);
            throw new BusinessException(ErrorCode.AI_EXTRACT_FAILED, e.getMessage());
        }
    }

    /**
     * 查询任务
     */
    public DocumentImportTask getTask(Long taskId) {
        return taskRepository.findById(taskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TASK_NOT_FOUND));
    }

    /**
     * 查询学科下的所有任务
     */
    public List<DocumentImportTask> getTasksBySubject(Long subjectId) {
        return taskRepository.findBySubjectIdOrderByCreatedAtDesc(subjectId);
    }

    /**
     * 标记任务为已发布
     */
    @Transactional
    public void markAsPublished(Long taskId) {
        DocumentImportTask task = taskRepository.findById(taskId)
                .orElseThrow(() -> new BusinessException(ErrorCode.TASK_NOT_FOUND));

        task.setStatus(TaskStatus.PUBLISHED);
        taskRepository.save(task);
    }
}
