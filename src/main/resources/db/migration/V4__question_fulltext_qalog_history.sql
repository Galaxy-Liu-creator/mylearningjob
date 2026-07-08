-- 题库纳入 RAG 检索语料：question(content, analysis) 中文 ngram 全文索引，
-- AI 助教检索从「学习资料」扩展为「学习资料 + 题库题目」。
-- 同时为问答日志「按用户+学科回溯历史对话」的游标分页查询补组合索引。

ALTER TABLE `question`
  ADD FULLTEXT INDEX `ft_question_text` (`content`, `analysis`) WITH PARSER ngram;

ALTER TABLE `rag_qa_log`
  ADD INDEX `idx_qalog_user_subject` (`user_id`, `subject_id`, `id`);
