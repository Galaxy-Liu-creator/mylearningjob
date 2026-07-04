-- RAG 学科知识库问答：中文 ngram 全文索引 + 问答日志表。
-- 中转站不支持 /v1/embeddings（已实测），检索层采用 MySQL ngram FULLTEXT，
-- Retriever 接口保留向量实现扩展位。

ALTER TABLE `learning_resource_block`
  ADD FULLTEXT INDEX `ft_block_text` (`title`, `summary`) WITH PARSER ngram;

ALTER TABLE `document_chunk`
  ADD FULLTEXT INDEX `ft_chunk_content` (`content`) WITH PARSER ngram;

CREATE TABLE `rag_qa_log` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `subject_id` bigint NOT NULL,
  `question` text NOT NULL,
  `rewritten_query` varchar(500) DEFAULT NULL,
  `hit_snippets_json` mediumtext,
  `answer` mediumtext,
  `created_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_qalog_user` (`user_id`,`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
