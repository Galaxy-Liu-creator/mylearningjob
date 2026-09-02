package com.example.learning.document.service;

import com.example.learning.document.entity.DocumentImportTask;
import com.example.learning.document.entity.ImportType;
import com.example.learning.document.entity.TaskStatus;
import com.example.learning.document.repository.DocumentImportTaskRepository;
import com.example.learning.file.entity.StoredFile;
import com.example.learning.file.repository.StoredFileRepository;
import com.example.learning.file.service.FileStorage;
import com.example.learning.support.AbstractMySqlRedisIntegrationTest;
import com.example.learning.support.TestDataNames;
import com.example.learning.support.TestPrincipals;
import com.example.learning.user.entity.User;
import com.example.learning.user.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 回归：解析必须能走完 UPLOADED -> PARSING -> AI_EXTRACTING 并落库。
 *
 * 缺陷背景（2026-09-01 实测）：parseAtPath 刻意不带 @Transactional（为了让失败状态也能落库），
 * 传入的实体因此是游离态；每次 save 都是独立事务、走 merge —— 返回的才是带新 version 的受管实例。
 * 原实现丢弃返回值继续用旧引用：
 *   第 1 次 save（UPLOADED -> PARSING）成功，DB version 0 -> 1；
 *   第 2 次 save（写 extractedText 与 AI_EXTRACTING）仍以 version=0 提交，抛 StaleObjectStateException。
 * 于是任务永远停在 PARSING、error_message 为 NULL，整个导入功能自 V10 加上 version 列后即不可用。
 * 线上实测证据：真实导入任务 17/18 曾停在 status=PARSING、version=1、error_message=NULL。
 *
 * 本用例用一份真实落盘的小文件走通解析，锁定「第二次 save 不能版本过期」这一契约。
 */
@SpringBootTest(properties = {
        "app.jwt.secret=test-only-jwt-secret-at-least-32-bytes-long-for-unit-contexts",
        "app.security.password.pwned-check-enabled=false"
})
class DocumentImportParseAdvancesTaskIntegrationTest extends AbstractMySqlRedisIntegrationTest {

    @Autowired
    private DocumentImportService importService;
    @Autowired
    private DocumentImportTaskRepository taskRepository;
    @Autowired
    private StoredFileRepository storedFileRepository;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private FileStorage fileStorage;

    @Test
    void parseAdvancesTaskToAiExtractingInsteadOfFailingOnStaleVersion() {
        User owner = userRepository.saveAndFlush(
                TestPrincipals.persistedUser(TestDataNames.username("parseowner"), "ROLE_ADMIN"));

        String storageKey = "import_document/regression/" + UUID.randomUUID() + ".txt";
        byte[] content = "第1题 下列关于分组交换的说法正确的是（ ）。\nA. 甲\nB. 乙\n答案：A\n"
                .getBytes(StandardCharsets.UTF_8);
        fileStorage.storeAs(new MockMultipartFile("file", "sample.txt", "text/plain", content), storageKey);

        try {
            StoredFile stored = new StoredFile();
            stored.setOwnerUserId(owner.getId());
            stored.setPurpose(StoredFile.Purpose.IMPORT_DOCUMENT);
            stored.setOriginalName("sample.txt");
            stored.setStorageKey(storageKey);
            stored.setDetectedMediaType("text/plain");
            stored.setSizeBytes((long) content.length);
            stored.setSha256("0".repeat(64));
            stored.setStatus(StoredFile.Status.SAFE);
            stored.setVisibility(StoredFile.Visibility.PRIVATE);
            stored = storedFileRepository.saveAndFlush(stored);

            DocumentImportTask task = new DocumentImportTask();
            task.setOwnerUserId(owner.getId());
            task.setStoredFileId(stored.getId());
            task.setFileName("sample.txt");
            task.setImportType(ImportType.QUESTION_BANK);
            task.setStatus(TaskStatus.UPLOADED);
            DocumentImportTask saved = taskRepository.saveAndFlush(task);

            importService.parseDocument(saved.getId(), owner.getId(), true);

            DocumentImportTask reloaded = taskRepository.findById(saved.getId()).orElseThrow();
            assertEquals(TaskStatus.AI_EXTRACTING, reloaded.getStatus(),
                    "解析后应推进到 AI_EXTRACTING；停在 PARSING 说明第二次 save 又版本过期了");
            assertNotNull(reloaded.getExtractedText(), "解析文本必须落库");
            assertTrue(reloaded.getExtractedText().contains("分组交换"), "落库的应当是真实解析结果");
        } finally {
            fileStorage.delete(storageKey);
        }
    }
}
