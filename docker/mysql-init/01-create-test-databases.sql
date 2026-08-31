-- 测试用数据库。仅在 MySQL 数据卷首次初始化时执行。
-- 不含任何凭据：账号口令由 compose 从 .env 注入 MYSQL_ROOT_PASSWORD。
--
-- learning_test           —— 集成测试的主库（Flyway 迁移到最新版本，Hibernate 仅校验）
-- learning_migration_test —— 迁移测试专用；FlywayMigrationIntegrationTest 会对它执行
--                            clean() 并反复重建，因此必须与主测试库、开发库彻底分开。
CREATE DATABASE IF NOT EXISTS learning_test
    DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

CREATE DATABASE IF NOT EXISTS learning_migration_test
    DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
