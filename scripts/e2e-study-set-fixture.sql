-- W0/W0.5 Playwright fixture. Only run against a database whose name ends with _test.
CREATE TEMPORARY TABLE e2e_fixture_guard (ok TINYINT NOT NULL CHECK (ok = 1));
INSERT INTO e2e_fixture_guard VALUES (IF(DATABASE() LIKE '%\\_test', 1, 0));

SET @student_id = (SELECT id FROM `user` WHERE username = 'student');
SET @admin_id = (SELECT id FROM `user` WHERE username = 'admin');

INSERT INTO e2e_fixture_guard VALUES (IF(@student_id IS NOT NULL AND @admin_id IS NOT NULL, 1, 0));
DROP TEMPORARY TABLE e2e_fixture_guard;

INSERT INTO subject (id, name, description, sort, status, created_at, updated_at)
VALUES (2200000001, 'W0 稳定套题验收', 'Playwright real API/database fixture', 1, 1, NOW(6), NOW(6));

INSERT INTO category (id, name, parent_id, sort)
VALUES (2200000011, 'W0 E2E 分类', NULL, 1);

INSERT INTO stored_file
  (id, owner_user_id, purpose, original_name, storage_key, detected_media_type,
   size_bytes, sha256, status, visibility, created_at, updated_at)
VALUES
  (2200000021, @student_id, 'IMPORT_DOCUMENT', 'keeper-a.pdf', 'e2e/keeper-a.pdf',
   'application/pdf', 1, REPEAT('a', 64), 'SAFE', 'PRIVATE', NOW(6), NOW(6)),
  (2200000022, @student_id, 'IMPORT_DOCUMENT', 'keeper-b.pdf', 'e2e/keeper-b.pdf',
   'application/pdf', 1, REPEAT('b', 64), 'SAFE', 'PRIVATE', NOW(6), NOW(6));

INSERT INTO document_import_task
  (id, owner_user_id, stored_file_id, file_url, version, file_name, import_type,
   status, subject_id, category_id, created_at, updated_at, published_at)
VALUES
  (2200000101, @student_id, 2200000021, NULL, 0, 'W0 Keeper 套题 A', 'QUESTION_BANK',
   'PUBLISHED', 2200000001, 2200000011, NOW(6), NOW(6), NOW(6)),
  (2200000102, @student_id, 2200000022, NULL, 0, 'W0 Keeper 套题 B', 'QUESTION_BANK',
   'PUBLISHED', 2200000001, 2200000011, NOW(6), NOW(6), NOW(6));

INSERT INTO question
  (id, category_id, content, answer, analysis, created_at, updated_at, difficulty,
   status, type, source_file_url, source_stored_file_id)
VALUES
  (2200000201, 2200000011, 'Keeper A：1 + 1 等于？', 'B', '基础加法', NOW(6), NOW(6), 1, 1, 'SINGLE', 'stored-file:2200000021', 2200000021),
  (2200000202, 2200000011, 'Keeper A：2 + 2 等于？', 'B', '基础加法', NOW(6), NOW(6), 1, 1, 'SINGLE', 'stored-file:2200000021', 2200000021),
  (2200000203, 2200000011, 'Keeper B：3 + 3 等于？', 'B', '基础加法', NOW(6), NOW(6), 1, 1, 'SINGLE', 'stored-file:2200000022', 2200000022),
  (2200000204, 2200000011, 'Keeper B：4 + 4 等于？', 'B', '基础加法', NOW(6), NOW(6), 1, 1, 'SINGLE', 'stored-file:2200000022', 2200000022);

INSERT INTO question_option (id, question_id, label, content) VALUES
  (2200000301, 2200000201, 'A', '1'), (2200000302, 2200000201, 'B', '2'),
  (2200000303, 2200000202, 'A', '3'), (2200000304, 2200000202, 'B', '4'),
  (2200000305, 2200000203, 'A', '5'), (2200000306, 2200000203, 'B', '6'),
  (2200000307, 2200000204, 'A', '7'), (2200000308, 2200000204, 'B', '8');

INSERT INTO answer_record (id, is_correct, created_at, question_id, user_answer, user_id)
VALUES (2200000401, b'1', NOW(6), 2200000201, 'B', @student_id);

INSERT INTO wrong_question (id, last_wrong_at, question_id, resolved, user_id, wrong_count)
VALUES (2200000501, NOW(6), 2200000203, 0, @student_id, 1);