package com.example.learning.support;

import io.github.cdimascio.dotenv.Dotenv;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;

import java.util.Locale;

/**
 * 集成测试所用 MySQL / Redis 的来源，以及防止误指向开发库的守卫。
 *
 * <p><b>两种模式。</b>{@code TEST_BACKEND_MODE=external} 使用本地 {@code docker compose} 起的长期容器，
 * {@code TEST_BACKEND_MODE=testcontainers} 强制使用一次性容器。未显式设置模式时，为兼容既有环境，
 * 仍以是否设置 {@code TEST_DB_HOST} 作为判断。CI 上没有 {@code .env}，因此自动走 Testcontainers，
 * 保持可复现——W0-C「CI 改用 Testcontainers」的决定未被推翻。</p>
 *
 * <p><b>凭据。</b>只从真实环境变量或 {@code .env} 读取，源码不含任何凭据。取值顺序与应用的
 * {@code DotenvEnvironmentPostProcessor} 一致：真实环境变量优先，{@code .env} 兜底。
 * 注意 dotenv 只填充 Spring {@code Environment}，不进 {@code System.getenv()}，
 * 所以这里必须自己读 {@code .env} 而不能只查环境变量。</p>
 *
 * <p><b>为什么需要守卫。</b>{@code FlywayMigrationIntegrationTest} 会对目标库执行
 * {@code Flyway.clean()}。指向一次性容器时无害，指向长期容器时若库名配错就是删除开发数据。
 * 因此库名校验是硬失败，且发生在建立任何连接之前。</p>
 */
public final class TestBackend {

    /** 主测试库名必须以此结尾。 */
    private static final String TEST_DATABASE_SUFFIX = "_test";

    /** 迁移测试会 clean() 目标库，库名必须以此结尾，且不得与主测试库相同。 */
    private static final String MIGRATION_DATABASE_SUFFIX = "_migration_test";

    private static final Dotenv DOTENV = Dotenv.configure().ignoreIfMissing().load();

    private TestBackend() {
    }

    /** 真实环境变量优先（CI 可覆盖），再落 .env；空白视同未设置。 */
    static String setting(String key) {
        String value = System.getenv(key);
        if (value == null || value.isBlank()) {
            value = DOTENV.get(key);
        }
        return value == null || value.isBlank() ? null : value;
    }

    private static String settingOrDefault(String key, String fallback) {
        String value = setting(key);
        return value == null ? fallback : value;
    }

    /** true 表示使用本地长期容器；false 表示使用 Testcontainers。 */
    public static boolean usesExternalContainers() {
        return resolveExternalContainers(setting("TEST_BACKEND_MODE"), setting("TEST_DB_HOST"));
    }

    static boolean resolveExternalContainers(String mode, String databaseHost) {
        if (mode == null || mode.isBlank()) {
            return databaseHost != null && !databaseHost.isBlank();
        }
        return switch (mode.strip().toLowerCase(Locale.ROOT)) {
            case "external" -> {
                if (databaseHost == null || databaseHost.isBlank()) {
                    throw new IllegalStateException(
                            "TEST_BACKEND_MODE=external 时必须显式设置 TEST_DB_HOST");
                }
                yield true;
            }
            case "testcontainers" -> false;
            default -> throw new IllegalStateException(
                    "TEST_BACKEND_MODE 仅允许 external 或 testcontainers，当前值无效");
        };
    }

    // ---------------------------------------------------------------- MySQL

    public static String jdbcUrl() {
        if (usesExternalContainers()) {
            return externalJdbcUrl(requireIsolatedDatabase(
                    settingOrDefault("TEST_DB_NAME", "learning_test"), TEST_DATABASE_SUFFIX));
        }
        return MySqlHolder.CONTAINER.getJdbcUrl();
    }

    /**
     * 迁移测试专用库。与主测试库分开，因为该测试会反复 {@code clean()} 目标库；
     * 若两者相同，迁移测试会清掉其他测试刚迁移好的 schema。
     *
     * <p>Testcontainers 模式下另起一个独立容器，而不是复用主容器的另一个库：
     * 主容器的应用账号只对自己的库有权限，无法 {@code createDatabaseIfNotExist}。</p>
     */
    public static String migrationJdbcUrl() {
        if (usesExternalContainers()) {
            String database = requireIsolatedDatabase(
                    settingOrDefault("TEST_MIGRATION_DB_NAME", "learning_migration_test"),
                    MIGRATION_DATABASE_SUFFIX);
            if (database.equalsIgnoreCase(settingOrDefault("TEST_DB_NAME", "learning_test"))) {
                throw new IllegalStateException(
                        "TEST_MIGRATION_DB_NAME 不得与 TEST_DB_NAME 相同（当前均为 '" + database
                                + "'）：迁移测试会 clean() 该库，会清掉主测试库的 schema。");
            }
            return externalJdbcUrl(database);
        }
        return MigrationMySqlHolder.CONTAINER.getJdbcUrl();
    }

    public static String migrationUsername() {
        return usesExternalContainers()
                ? settingOrDefault("DB_USERNAME", "root")
                : MigrationMySqlHolder.CONTAINER.getUsername();
    }

    public static String migrationPassword() {
        return usesExternalContainers()
                ? settingOrDefault("DB_PASSWORD", "")
                : MigrationMySqlHolder.CONTAINER.getPassword();
    }

    public static String username() {
        return usesExternalContainers()
                ? settingOrDefault("DB_USERNAME", "root")
                : MySqlHolder.CONTAINER.getUsername();
    }

    public static String password() {
        return usesExternalContainers()
                ? settingOrDefault("DB_PASSWORD", "")
                : MySqlHolder.CONTAINER.getPassword();
    }

    // ---------------------------------------------------------------- Redis

    public static String redisHost() {
        return usesExternalContainers()
                ? settingOrDefault("TEST_REDIS_HOST", "localhost")
                : RedisHolder.CONTAINER.getHost();
    }

    public static int redisPort() {
        return usesExternalContainers()
                ? Integer.parseInt(settingOrDefault("TEST_REDIS_PORT", "6380"))
                : RedisHolder.CONTAINER.getMappedPort(6379);
    }

    /** 长期 Redis 容器在 REDIS_PASSWORD 为空时不启用鉴权，返回空串即可。 */
    public static String redisPassword() {
        return usesExternalContainers() ? settingOrDefault("REDIS_PASSWORD", "") : "";
    }

    // ---------------------------------------------------------------- 守卫

    /**
     * 拒绝把测试指向开发库。两条规则同时生效，任一不满足即抛出，且在建立连接之前发生。
     *
     * <p>异常消息只包含主机、端口与库名，绝不包含口令。</p>
     */
    static String requireIsolatedDatabase(String database, String requiredSuffix) {
        String developmentDatabase = setting("DB_NAME");
        if (developmentDatabase != null && developmentDatabase.equalsIgnoreCase(database)) {
            throw new IllegalStateException(
                    "测试数据库不得指向开发库 '" + database + "'（与 .env 的 DB_NAME 相同）。"
                            + "迁移测试会对目标库执行 Flyway clean()，那会删除开发数据。"
                            + "请把 TEST_DB_NAME / TEST_MIGRATION_DB_NAME 改为独立的测试库。");
        }
        if (!database.toLowerCase(Locale.ROOT).endsWith(requiredSuffix)) {
            throw new IllegalStateException(
                    "测试数据库名必须以 '" + requiredSuffix + "' 结尾，当前为 '" + database
                            + "'。该后缀约定是误删开发数据的最后一道防线。");
        }
        return database;
    }

    private static String externalJdbcUrl(String database) {
        return "jdbc:mysql://" + settingOrDefault("TEST_DB_HOST", "localhost")
                + ":" + settingOrDefault("TEST_DB_PORT", "3307")
                + "/" + database
                + "?createDatabaseIfNotExist=true&useUnicode=true&characterEncoding=utf8"
                + "&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true&useSSL=false";
    }

    // ------------------------------------------------- Testcontainers 惰性持有
    //
    // 分成两个持有类，使只需要 Redis 的测试不会连带启动 MySQL；
    // 外部容器模式下两者都不会被触发（类初始化不发生）。
    // 容器故意不停止：Spring 上下文缓存跨测试类复用，停掉会指向已死容器，由 Ryuk 负责回收。

    private static final class MySqlHolder {
        static final MySQLContainer<?> CONTAINER = new MySQLContainer<>("mysql:8.0")
                // 仅测试容器启用：允许受限测试账号创建故障注入 trigger，并放宽连接上限承载多测试上下文，生产配置不受影响。
                .withCommand("--log-bin-trust-function-creators=1", "--max-connections=500")
                .withDatabaseName("learning_test")
                .withUsername("learning")
                .withPassword("learning");

        static {
            CONTAINER.start();
        }
    }

    private static final class RedisHolder {
        static final GenericContainer<?> CONTAINER = new GenericContainer<>("redis:7")
                .withExposedPorts(6379);

        static {
            CONTAINER.start();
        }
    }

    /** 迁移测试是破坏性的（反复 clean()），Testcontainers 模式下必须与主测试库物理隔离。 */
    private static final class MigrationMySqlHolder {
        static final MySQLContainer<?> CONTAINER = new MySQLContainer<>("mysql:8.0")
                .withDatabaseName("learning_migration_test")
                .withUsername("learning")
                .withPassword("learning");

        static {
            CONTAINER.start();
        }
    }
}
