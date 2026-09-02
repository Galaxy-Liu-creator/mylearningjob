# 2026-08-29（二）：`/error` ERROR dispatch 放行与 `DATA-002` 历史数据兼容

> 创建时间：2026-08-29 20:51（首次提交 2026-08-31 10:52，`7cff811`）
> 工作项：W0（`SEC-007`）与 W0.5（`DATA-002`）
> 实施状态：`IN_PROGRESS`；两处缺陷已修复并补测试，**但本机 Docker 仍不可用，容器类测试未执行**。
> 审查基线：[`2026-08-26 第一阶段安全基线复查`](../../../../代码审查/2026-08-26-第一阶段安全基线复查/2026-08-26-第一阶段安全基线复查.md) 与 [`2026-08-29 文档与代码一致性复查`](../../../../代码审查/2026-08-29-文档与代码一致性复查/2026-08-29-文档与代码一致性复查.md)。
> 前序 update：[2026-08-29 W0/W0.5 测试、观测与套题关联修复](2026-08-29-W0-W0.5-测试观测与套题关联修复.md)。
> 对应清单：[W0 / W0.5 任务清单](../任务清单.md)。
> 关联提交/PR：未提交（工作区变更）。
> 数据库迁移：不适用；两处修复均未创建迁移。

## 1. 修改目的

本次修复前序 update 引入的两个问题，二者都属于"改对了主路径、漏掉了另一条路径"：

1. `SEC-007` 把授权链改为 `denyAll()` 收尾后，未放行容器级 ERROR 转发，会把基础设施故障伪装成鉴权失败。
2. `DATA-002` 把套题关联换成 `stored_file_id` 后，未覆盖 V11 之前的数据形态，会让历史套题从"分组正确"退化为"散题"。

## 2. 问题一：ERROR dispatch 被 `denyAll()` 拦截

### 根因

Spring Boot 默认让 `springSecurityFilterChain` 作用于 `REQUEST`/`ASYNC`/`ERROR` 三种 dispatcher。容器把异常转发到 `/error` 时会重新进入过滤链，命中 `.anyRequest().denyAll()`，真实的 500 被改写为 401/403。

触发路径已确认唯一：`JwtAuthenticationFilter.doFilterInternal` 的 `try` 只捕获 `ExpiredJwtException` 与 `JwtException | IllegalArgumentException`，而块内调用了 `tokenBlacklist.contains()`（Redis）、`userRepository.findById()`（DB）、`authSessionService.isActive()`（DB）。Redis/MySQL 故障抛出的 `RedisConnectionFailureException` / `DataAccessException` 不在捕获范围，会穿出过滤链。

其余可能路径已排查排除：`src/main/java` 无任何 `sendError` 调用；`RestAuthenticationEntryPoint` / `RestAccessDeniedHandler` 经 `SecurityResponseWriter` 直接写响应；Controller 异常由 `GlobalExceptionHandler` 兜底。

### 修改

- `SecurityConfig`：在授权链最前加 `.dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()`，并说明理由。选择 dispatcher 类型匹配而非 `requestMatchers("/error")`，是因为前者只放行容器转发，直接请求 `/error` 仍被 `denyAll()` 拒绝。
- 新增 `ErrorDispatchSecurityIntegrationTest`：`webEnvironment = RANDOM_PORT` 起真实 Servlet 容器，用 `@TestConfiguration` 注册一个仅在 REQUEST 阶段抛出的过滤器模拟 Redis/DB 故障，断言响应为 500 而非 401。同类用例另断言普通请求的默认拒绝未被放宽。

**为什么必须用真实容器：**MockMvc 不执行容器的 ERROR 转发。现有 `ActuatorSecurityIntegrationTest` 与 `SecurityHttpContractTest` 均基于 MockMvc，结构上无法覆盖该路径——这也是前序 update 漏掉它的原因。

### 影响

不改变任何已声明端点的授权结果；只让容器转发的错误页面可达。`BasicErrorController` 在默认 `server.error.include-*` 配置下只返回 status/timestamp/path，不引入信息泄露。

## 3. 问题二：`DATA-002` 让 V11 之前的套题退化为散题

### 根因

前序修复把四处 join 换成 `t.stored_file_id = q.source_stored_file_id`。但三条迁移史事实说明旧 join 对历史数据是**有效**的：

- `V1__baseline.sql:44`：`document_import_task.file_url` 为 `NOT NULL`，`V11:25` 才 `MODIFY COLUMN ... NULL`。
- `V11:28-36`：新增 `stored_file_id` 列，唯一的 `UPDATE` 只回填 `owner_user_id`。
- `V13:82-85` 回填了 `learning_resource.stored_file_id`；`question.source_stored_file_id` 只在 `V13:79-80` 加索引，**从未回填**。

因此 V11 之前的任务与其题目两侧 `stored_file_id` 均为 NULL、两侧 URL 均有值，旧 join 匹配成功、分组正确。只换关联键会让这批数据全部落入散题。

前序 update 把它描述为"URL-only 历史题目暂归散题"，低估了范围：这不是边缘情况，而是 V11 部署前的全部套题。

### 前序测试为何没发现

`StudySetMapperIntegrationTest` 原来的 `insertTask()` 的 INSERT 语句**不包含 `file_url` 列**，所有夹具任务的 `file_url` 都是 NULL。其中的"历史题目"因此没有任何任务能匹配——它在旧查询下**也是散题**。测试断言的是"本来就没分组的题目继续没分组"，真正会退化的形态零覆盖。

### 修改

- `StudySetMapper.xml`：`uniquePublishedQuestionBankTaskJoin` 改为 UNION ALL 的统一来源键派生表。主分支 `concat('sid:', stored_file_id)` 覆盖 V11 之后的任务，兼容分支 `concat('url:', file_url)` 只覆盖 `stored_file_id IS NULL` 的历史任务；题目侧用 `CASE` 优先取 `sid:`，有 `source_stored_file_id` 时绝不回退到 URL 猜测。两分支互斥，不会重复计数；`having count(*) = 1` 仍把一源多任务的情形归为散题。
- `StudySetMapper.java`：同步注释，说明两条关联分支及其边界。
- `StudySetMapperIntegrationTest`：夹具改为同时构造两种任务形态，新增三种情形——V11 前唯一匹配（必须分组）、V11 前同 URL 多任务（散题）、URL 孤儿（散题）。新增专门的回归用例 `keepsPreV11LegacyTasksGroupedThroughTheFileUrlCompatibilityBranch`。
- `scripts/sql/report-import-task-source-anomalies.sql`：重写分类，区分 `LEGACY_URL_MATCHED`（兼容分支正在承载、V15 门禁要归零）、`LEGACY_URL_ORPHAN`（改造前后都是散题、非退化项）、`LEGACY_URL_AMBIGUOUS`、`NO_PUBLISHED_TASK`、`MULTIPLE_PUBLISHED_TASKS`、`NO_SOURCE`，并单列一条 V15 门禁判定查询。

### 兼容分支的停用条件

`report-import-task-source-anomalies.sql` 第 2 段的 `legacy_url_matched_questions` 归零后（历史题目完成人工映射或冻结），删除 XML 中的 `union all` 段落即可。**该值非零表示 `document_import_task.file_url` 仍被 `StudySetMapper` 实际读取**，2026-08-26 复查要求的"运行调用统计为零"不成立，V15 不得执行。

这与前序 update 的判断不同：当时认为移除四个 join 后 `file_url` 只剩实体兼容读取。实际上为了不退化历史数据，Mapper 层仍需读取该字段，V15 的前置条件因此更严格。

### 性能

派生表带 `UNION ALL` 与 `concat()`，MySQL 需物化后再连接，无法走 `idx_import_task_stored_file` 或 `idx_import_task_file`。`document_import_task` 是管理员导入产生的小表，可接受；已在 XML 注释中标注，若该表显著增长需重新评估执行计划。真实数据上的 `EXPLAIN ANALYZE` 属未完成验证项。

## 4. 已执行验证

| 命令/检查 | 结果 |
| --- | --- |
| `xmllint --noout src/main/resources/mapper/StudySetMapper.xml` | 通过。 |
| `./gradlew testClasses` | 通过，退出码 0。 |
| `./gradlew test --tests com.example.learning.security.http.SecurityHttpContractTest` | 通过；`dispatcherTypeMatchers` 未影响既有安全契约。 |
| `docker info` | **不可用**；本机无 Docker daemon。 |
| `ErrorDispatchSecurityIntegrationTest` | **未执行**，依赖 Testcontainers。 |
| `StudySetMapperIntegrationTest` | **未执行**，依赖 Testcontainers。 |
| 完整 `./gradlew test` | **未执行**，同上。 |

## 5. 未完成验证与外部证据

- Docker 可用后运行 `ErrorDispatchSecurityIntegrationTest`、`StudySetMapperIntegrationTest`、`FlywayMigrationIntegrationTest`、`ActuatorSecurityIntegrationTest` 及完整 `./gradlew test`。
- 在 GitHub Actions 验证 backend job 的 Testcontainers 稳定性。
- 在数据副本执行重写后的异常报表，取得 `LEGACY_URL_MATCHED` 等各项计数，据此决定人工映射/冻结方案。
- 对照改造前后的套题题数、答题记录数与错题数，确认新旧两种形态都无漏算或重复计数。
- 在真实数据上对新派生表做 `EXPLAIN ANALYZE`，确认物化成本可接受。

## 6. 残余风险与下一阻塞项

兼容分支目前只有测试夹具证据，未经真实数据验证；`LEGACY_URL_MATCHED` 的实际规模仍未知。在数据副本报表完成前，无法判断人工映射的工作量，也无法为 V15 给出时间点。**Docker 环境可用仍是自动化验证的首个阻塞项。**

`DATA-002` 的 V15 影响已由本次修改变严格：兼容分支存在期间 `file_url` 是活跃读取方，V15 的第二项证据不成立。任务清单与 [2026-08-29 复查快照](../../../../代码审查/2026-08-29-文档与代码一致性复查/2026-08-29-文档与代码一致性复查.md) 已同步该结论。

## 7. 同步更新的方案文档

本次一并补齐了前序对话中已判定需要、但当时未实际写入的文档修改：

- `docs/代码审查/2026-08-29-文档与代码一致性复查/`：在 `DATA-002` 与 `SEC-007` 下各加一段标注为"补充（同日，实施阶段发现）"的事实记录，分别是迁移史与 ERROR dispatch。原有结论未被改写。
- `docs/代码整改方案/统一整改实施方案与维护机制.md` W0.5：加入必须保留 V11 前兼容关联、夹具必须覆盖两种形态、兼容分支承载量归零前 V15 不得执行。
- `docs/代码整改方案/第二阶段/导入与数据一致性.md` §8：同上，并补充旧 join 对历史数据有效这一事实。
- `docs/代码整改方案/第五阶段/测试与工程运维.md` §10：`SEC-007` 要求中加入 ERROR dispatch 放行与真实容器验证。

## 8. 复查边界

本文件是实施 update，不是正式复查快照；它不改变 2026-08-26 / 2026-08-29 的 No-Go、`SB-*` 或 `DATA-002` 权威状态。待 Docker 验证、数据副本报表与对账齐备后，另行新建 `docs/代码审查/YYYY-MM-DD-…/` 复查目录并更新审查档案索引。
