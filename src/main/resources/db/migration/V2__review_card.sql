CREATE TABLE `review_card` (
  `id` bigint NOT NULL AUTO_INCREMENT,
  `user_id` bigint NOT NULL,
  `question_id` bigint NOT NULL,
  `ease_factor` decimal(4,2) NOT NULL DEFAULT 2.50,
  `interval_days` int NOT NULL DEFAULT 0,
  `repetition` int NOT NULL DEFAULT 0,
  `due_date` date NOT NULL,
  `last_reviewed_at` datetime(6) DEFAULT NULL,
  `created_at` datetime(6) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_review_user_question` (`user_id`,`question_id`),
  KEY `idx_review_user_due` (`user_id`,`due_date`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
