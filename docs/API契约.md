# API 契约 — 学习做题练习平台

> **本文档是前后端对齐的唯一事实来源（Single Source of Truth）。**
> 后端 Controller 与前端 `src/api/*.ts` 必须与本文逐字段一致。任何变更必须先改本文档。

## 0. 全局约定

- Base URL：`/api`（前端开发期由 Vite 代理到 `http://localhost:8080`）
- 编码：UTF-8 JSON；时间格式统一 `yyyy-MM-dd HH:mm:ss`（字符串）；日期 `yyyy-MM-dd`
- 认证头：`Authorization: Bearer <accessToken>`（除标注 🔓 公开 的接口外都需要）
- 管理接口（`/api/admin/**`）需要角色 `ROLE_ADMIN`

### 0.1 统一返回体

```json
{ "code": 200, "message": "ok", "data": <任意> }
```

成功固定 `code=200`。HTTP 状态码与业务码同步（401/403/404 等）。

### 0.2 错误码

| code | 含义 | 前端处理 |
|------|------|---------|
| 40000 | 参数校验失败（message 为具体原因） | 表单内联提示 |
| 40100 | 未登录 / token 缺失无效 | 跳登录页 |
| 40101 | accessToken 过期 | 静默调 refresh 后重放原请求 |
| 40102 | refreshToken 过期/已注销 | 清空登录态，跳登录页 |
| 40300 | 无权限 | Toast 提示 |
| 40400 | 资源不存在 | Toast / 404 页 |
| 40900 | 冲突（用户名已存在等） | 表单内联提示 |
| 40901 | 导入任务已归档（`IMPORT_TASK_ARCHIVED`） | 刷新列表并禁止解析、编辑、发布或删除 |
| 42900 | 安全限流已超限 | 按提示稍后重试，不自动重放 |
| 50000 | 服务器内部错误 | Toast「服务繁忙」 |
| 50301 | 安全限流基础设施不可用 | 显示暂不可用；不得伪装为密码错误或 429 |
| 50302 | 短信认证未配置或云服务暂不可用 | 保留表单，按提示使用邮箱注册或稍后重试 |

### 0.3 分页

请求：`?page=1&size=10`（page 从 1 起）。响应 `data`：

```json
{ "records": [], "total": 0, "page": 1, "size": 10 }
```

### 0.4 枚举

- `QuestionType`：`SINGLE` 单选 | `MULTIPLE` 多选 | `JUDGE` 判断 | `ESSAY` 大题
- 判断题答案：`"T"` / `"F"`；多选答案：升序字母逗号连接，如 `"A,C"`；单选：`"A"`
- 角色 `role`：`ROLE_USER` | `ROLE_REVIEWER` | `ROLE_ADMIN`；用户状态 `status`：`1` 正常 | `0` 封禁
- 难度 `difficulty`：1~5

### 0.5 公共对象

```ts
UserVO       = { id, username, nickname, email, avatar, role, createdAt }
OptionVO     = { label: "A", content: string }
QuestionBriefVO = { id, categoryId, categoryName, type, content /*纯文本截断80字*/,
                    difficulty, answerCount /*已答人次*/, createdAt }
QuestionDetailVO = { id, categoryId, categoryName, type, content, options: OptionVO[] /*非选择题为[]*/,
                     difficulty, favorite: boolean,
                     answer: string|null, referenceAnswer: string|null, analysis: string|null
                     /* practice 模式下 answer/referenceAnswer/analysis 一律为 null */ }
CategoryVO   = { id, name, parentId: number|null, sort, questionCount, children: CategoryVO[] }
```

---

## 1. 认证 `/api/auth`

| # | 方法&路径 | 请求体 | 响应 data |
|---|----------|--------|-----------|
| 1.1 🔓 | `POST /api/auth/register`（别名 `/api/auth/register/email`） | `{ username(4–20位字母或数字), email(≤100), code(6位数字), password(12-128), nickname?(≤50), requestId(UUID) }` | `null`（用户名/邮箱冲突→40900；验证码错误/过期→40003） |
| 1.11 🔓 | `POST /api/auth/register/email-code` | `{ email(≤100) }` | `{ expiresIn: 300, retryAfter: 60 }`（单位秒） |
| 1.12 🔓 | `POST /api/auth/register/phone-code` | `{ phone(11位中国大陆手机号) }` | `{ verificationId(UUID), expiresIn: 300, retryAfter: 60 }` |
| 1.13 🔓 | `POST /api/auth/register/phone` | `{ username(4–20位字母或数字), phone, code(6位数字), password(12–128), nickname?(≤50), requestId(UUID), verificationId(UUID) }` | `null`；号码/用户名冲突→40900，验证码错误/过期→40003，短信未配置/云服务失败→50302 |
| 1.14 🔓 | `GET /api/auth/register/options` | - | `{ phoneRegistrationEnabled: boolean }`，仅返回公开开关 |
| 1.15 🔓 | `POST /api/auth/register/slider` | `{ requestId(UUID) }` | `{ challengeId, background(PNG data URL), piece(PNG data URL), width:320, height:144, pieceSize:48, y, expiresIn:120 }`，不返回横向答案 |
| 1.16 🔓 | `POST /api/auth/register/slider/verify` | `{ challengeId(UUID), requestId(UUID), offset(整数0–272) }` | `null`，成功后服务端记录通过状态；错误/过期→40003，Redis故障→50301 |
| 1.17 🔓 | `POST /api/auth/register/account` | `{ username(4–20位字母或数字), password(12–128), nickname?(≤50), requestId(UUID), challengeId(UUID), phone?(11位中国大陆手机号) }` | `null`，要求服务端滑块验证通过；冲突→40900，验证无效→40003 |
| 1.2 🔓 | `POST /api/auth/login` | `{ username: 用户名、已验证邮箱或已验证手机号, password }` | `{ accessToken, refreshToken, user: UserVO }`（密码错→40100，封禁→40300） |
| 1.3 🔓 | `POST /api/auth/refresh` | `{ refreshToken }` | `{ accessToken, refreshToken }`（双 token 轮换；失效→40102） |
| 1.4 | `POST /api/auth/logout` | 无 | `null`（注销 refresh + access 入黑名单） |
| 1.5 🔓 | `POST /api/auth/password-reset/request` | `{ email }` | 正常处理返回 `null`，不暴露账号是否存在；SMTP/Redis故障明确失败 |
| 1.6 🔓 | `POST /api/auth/password-reset/verify` | `{ email, code }` | `{ ticket }`（一次性验证码；过期、重放或超限失败） |
| 1.7 🔓 | `POST /api/auth/password-reset/confirm` | `{ ticket, newPassword(12-128), confirmPassword }` | `null`（ticket 一次性；成功后撤销全部会话） |
| 1.8 | `GET /api/auth/sessions` | - | 当前用户的会话列表 |
| 1.9 | `DELETE /api/auth/sessions/{sid}` | - | 仅撤销当前用户指定会话 |
| 1.10 | `DELETE /api/auth/sessions` | - | 撤销当前用户全部会话并递增 session version |

邮箱注册：邮箱统一去除首尾空格并转小写；验证码有效期300秒、重发间隔60秒、最多5次错误，新码替代旧码。验证码与绑定/找回密码隔离。旧的仅用户名注册请求（不含滑块凭证，仍发往旧路径）返回400；旧账号仍可用户名登录。`requestId` 对同一次提交及其重试保持一致，数据库同时提交用户、请求标识与验证码消费记录；回滚后可重试，成功请求重放返回相同结果。注册成功后的Redis清理故障可使用同一请求标识重试。新用户必须设置用户名，使用已有用户名唯一约束，并设置邮箱已验证；同一requestId重试时用户名也必须一致。手机号注册使用阿里云 PNVS 托管验证码，6位数字、300秒有效、60秒重发间隔、最多5次错误；注册挑战与邮箱/绑定/找回密码隔离。发送与核验使用同一独立方案名；只有云端 PASS 且流水号匹配时通过。用户和 phone_registration 消费记录同事务提交，request_id/verification_id 唯一约束保障幂等和单次消费，active_phone 唯一索引保障活动账号手机号唯一。未配置时发码显式返回50302。详见[PNVS接入说明](运维/手机号注册与阿里云PNVS接入.md)。手机号登录仅匹配已验证绑定；重复绑定或与另一账户的数字用户名冲突时拒绝登录，避免选择错误账户。

当前界面仅保留邮箱注册、手机号注册两个标签。手机号注册在完整有效号码下自动显示滑块，使用account接口并提交phone；号码保存为未验证资料，phoneVerified=false，新账号使用用户名登录。原无联系方式account请求继续兼容。挑战及通过后的状态分别120秒有效，绑定requestId与可信IP，允许4px误差，每挑战一次位置尝试；失败需换图。注册消费落库account_registration，request_id/challenge_id/user_id唯一，与用户同事务；并发和提交后重试幂等，回滚可重试。挑战每IP15分钟60次、全局15分钟2000次，位置核验每IP15分钟120次，注册沿用每IP15分钟30次。SMS_ENABLED=false时手机号书签使用滑块并拒绝实际短信发码，保留PNVS扩展及既有已验证手机号登录。[当前说明](运维/滑块注册与短信扩展.md)。

Token 规格：accessToken 30 分钟、refreshToken 7 天，均为 HS256，claims 包含 `{ sub, uid, role, jti, type, sv, sid }`。服务端以数据库 `auth_session` 保存 refresh-token 哈希和会话状态，Redis 只缓存 session version/黑名单等快速判定；refresh token 每次使用后轮换，重放旧 token 会撤销整条会话。用户封禁、降权、改密、删除、session version 变化或会话撤销后，旧 token 在下一次请求返回 401。`mustChangePassword=true` 时只允许改密、登出和 OPTIONS。

## 2. 用户 `/api/users`

| # | 方法&路径 | 请求 | 响应 data |
|---|----------|------|-----------|
| 2.1 | `GET /api/users/me` | - | `UserVO` |
| 2.2 | `PUT /api/users/me` | `{ nickname?, email? }` | `UserVO`（更新后） |
| 2.3 | `PUT /api/users/me/password` | `{ oldPassword, newPassword(12-128) }` | `null`（旧密码错→40000；管理员/审核员走特权密码策略） |
| 2.4 | `POST /api/users/me/avatar` | multipart `file`（jpg/png/webp/gif ≤5MB） | `{ url }` 并更新为鉴权下载地址 |

## 3. 题库 `/api/categories` `/api/questions` `/api/practice`

| # | 方法&路径 | 请求 | 响应 data |
|---|----------|------|-----------|
| 3.1 🔓 | `GET /api/categories` | - | `CategoryVO[]`（两级树，含每类题数） |
| 3.2 | `GET /api/questions` | query：`categoryId?`（含其子类）、`type?`、`difficulty?`、`keyword?`、`sort?=latest\|hot`、`page`、`size` | 分页 `QuestionBriefVO` |
| 3.3 | `GET /api/questions/{id}` | query：`mode=practice\|view`（默认 practice） | `QuestionDetailVO`（view 模式返回答案解析，供收藏/错题回看） |
| 3.4 | `POST /api/questions/{id}/submit` | `{ userAnswer: string, timeSpent?: number/*秒*/ }` | `SubmitResultVO`（见下） |
| 3.5 | `POST /api/records/{recordId}/self-grade` | `{ correct: boolean }` | `null`（仅大题；回写记录并联动错题本） |
| 3.6 | `GET /api/practice/random` | query：`categoryId?`、`types?`（逗号分隔）、`count=10(≤50)` | `QuestionDetailVO[]`（practice 模式，随机不重复） |
| 3.7 | `GET /api/question-sets/{taskId}/question-type-counts` | - | `QuestionTypeCountVO[]`（已发布套题的四种题型可练习数量，零数量也返回） |
| 3.8 | `GET /api/question-sets/{taskId}/random` | query：`types`（逗号分隔，至少一种）、`count`（1~50） | `QuestionDetailVO[]`（仅从当前已发布套题随机抽取；不返回答案/解析） |

```ts
SubmitResultVO = { recordId, correct: boolean|null /*null=大题待自评*/,
                   answer: string|null, referenceAnswer: string|null,
                   analysis: string|null, userAnswer: string }
QuestionTypeCountVO = { type: QuestionType, count: number }
```

判分规则（后端实现）：SINGLE/JUDGE 精确比较；MULTIPLE 双方按字母排序后比较；ESSAY 不判分（correct=null），保存后由 3.5 自评。判错（或自评错误）→ 错题本 upsert（wrongCount+1）；错题重做答对 → `resolved=1`。

套题随机练习：`types` 可多选。服务端先从每种已选且有可用题的题型中各随机取一题，再从所选题型余量中随机补足，最终题量严格等于 `count`；若题量小于已选题型数、任一所选题型没有题或可用题不足，返回 40000。题库“查看答案”仍使用 `/api/question-sets/{taskId}/questions?mode=view`，前端只在答案查看模式展示参考答案，绝不提交答题记录。

## 4. 学习 `/api/study`

| # | 方法&路径 | 请求 | 响应 data |
|---|----------|------|-----------|
| 4.1 | `POST /api/study/favorites/{questionId}` | - | `null`（幂等） |
| 4.2 | `DELETE /api/study/favorites/{questionId}` | - | `null` |
| 4.3 | `GET /api/study/favorites` | `page,size` | 分页 `{ id, questionId, type, content/*截断*/, categoryName, difficulty, createdAt }` |
| 4.4 | `GET /api/study/wrong-questions` | `page,size, sort?=recent\|most`、`resolved?=0\|1` | 分页 `{ id, questionId, type, content, categoryName, wrongCount, lastWrongAt, resolved }` |
| 4.5 | `DELETE /api/study/wrong-questions/{questionId}` | - | `null`（移出错题本） |
| 4.6 | `GET /api/study/records` | `page,size` | 分页 `{ id, questionId, type, content, correct: boolean\|null, userAnswer, timeSpent, createdAt }` |
| 4.7 | `GET /api/study/stats` | `days?=30`（整数1–366） | 见下 `StudyStatsVO` |

```ts
StudyStatsVO = { totalAnswered, totalCorrect, accuracy /*0-100一位小数*/,
                 todayAnswered, streakDays /*连续打卡天数*/,
                 favoriteCount, wrongCount /*未解决错题数*/,
                 daily: [{ date: "2026-06-11", count, correct }] /*近days天（默认30），按日期升序，缺日补0*/ }
```

学习统计仅返回当前已认证账号的数据。`days` 越界返回400/40000，匿名返回401；默认30天保持原响应及缓存行为。年度视图请求366天的有界每日序列，每日序列实时聚合，沿用原总览缓存与答题失效机制。返回字段、记录查询和写入接口保持兼容。

## 5. 管理后台 `/api/admin`（全部需 ADMIN）

### 5.1 题目 & 分类

| # | 方法&路径 | 请求 | 响应 data |
|---|----------|------|-----------|
| 5.1.1 | `GET /api/admin/questions` | `categoryId?,type?,keyword?,status?,page,size` | 分页 `AdminQuestionVO` |
| 5.1.2 | `GET /api/admin/questions/{id}` | - | `AdminQuestionVO` |
| 5.1.3 | `POST /api/admin/questions` | `QuestionUpsertDTO`（见下） | `{ id }` |
| 5.1.4 | `PUT /api/admin/questions/{id}` | `QuestionUpsertDTO` | `null` |
| 5.1.5 | `DELETE /api/admin/questions/{id}` | - | `null`（软删：status=0 并隐藏；有答题记录也安全） |
| 5.1.6 | `POST /api/admin/questions/import` | multipart `file`（.xlsx） | `{ successCount, failCount, errors: [{ row, message }] }` |
| 5.1.7 | `GET /api/admin/questions/export` | `categoryId?` | 二进制 .xlsx（`Content-Disposition: attachment`） |
| 5.1.8 | `POST /api/admin/categories` | `{ name, parentId?, sort? }` | `{ id }` |
| 5.1.9 | `PUT /api/admin/categories/{id}` | `{ name?, sort? }` | `null` |
| 5.1.10 | `DELETE /api/admin/categories/{id}` | - | `null`（有题目或子类→40900） |

```ts
AdminQuestionVO  = QuestionDetailVO去掉favorite + { status, createdAt, updatedAt }（answer等始终返回）
QuestionUpsertDTO = { categoryId, type, content, options: OptionVO[] /*选择题2-6项*/,
                      answer /*客观题必填*/, referenceAnswer? /*大题*/, analysis?,
                      difficulty(1-5), status(0|1) }
```

Excel 模板列（导入导出一致）：`分类 | 题型(单选/多选/判断/大题) | 题干 | 选项A~F | 答案 | 参考答案 | 解析 | 难度`。管理端导出固定为 `.xlsx`，所有不可信字符串在首个非空白字符为 `= + - @` 时会作为文本写出；不支持公式语义。用户侧学习记录导出固定为 CSV，并使用同一规则。

### 5.2 用户

| # | 方法&路径 | 请求 | 响应 data |
|---|----------|------|-----------|
| 5.2.1 | `GET /api/admin/users` | `keyword?,status?,page,size` | 分页 `{ id, username, nickname, email, role, status, answeredCount, createdAt }` |
| 5.2.2 | `PUT /api/admin/users/{id}/status` | `{ status: 0\|1 }` | `null`（封禁同时踢下线：删 refresh） |
| 5.2.3 | `PUT /api/admin/users/{id}/role` | `{ role }` | `null` |
| 5.2.4 | `PUT /api/admin/users/{id}/password-reset` | - | `{ newPassword }`（随机16位、特权策略，仅此次返回；置 `mustChangePassword` 并撤销全部会话） |

### 5.3 统计

| # | 方法&路径 | 请求 | 响应 data |
|---|----------|------|-----------|
| 5.3.1 | `GET /api/admin/stats/overview` | - | `{ userCount, questionCount, todayActiveUsers, todayAnswerCount, totalAnswerCount, accuracy }` |
| 5.3.2 | `GET /api/admin/stats/trend` | `days=30(≤90)` | `{ dates: string[], registrations: number[], answers: number[] }`（等长，缺日补0） |
| 5.3.3 | `GET /api/admin/stats/top-wrong` | `limit=10(≤50)` | `[{ questionId, content/*截断*/, type, categoryName, wrongCount, wrongRate /*0-100*/ }]` |


### 5.4 课程分类与管理工作区

`GET /api/admin/workspace`（仅 `ROLE_ADMIN`，匿名 401、普通账号 403）返回 `{ courses, unassignedCategories, pendingImportCount, recentImports }`，只读，无请求参数。已有分类 CRUD、统计接口与返回字段保持兼容。

- `courses`: 实际学科列表，按 `sort,id` 排序；每项 `{ id, name, description, sort, status, questionCount, chapters: CategoryVO[] }`。根节点是课程，章节通过已发布 `QUESTION_BANK` 的 `subject_id`、`stored_file_id = question.source_stored_file_id` 关联启用题目；共享分类按各课程分别计数，改名不改变归属。空课程保留。只在其他课程出现的非空子分类不混入本课程。
- `unassignedCategories`: 尚未通过已发布题库确定课程归属的原分类树，供原分类管理流程继续维护；本接口不写入或推断名称关联。课程根节点使用独立的前端键，不传给分类修改/删除接口。
- `pendingImportCount`: 待处理任务（UPLOADED/PARSING/AI_EXTRACTING/REVIEWING），加尚未关联任务的活跃上传；一个工作流只计一次。
- `recentImports`: 按创建时间、ID 倒序最多 5 项 `{ taskId, fileName, subjectId, status, importType, questionCount }`；仅已发布题库返回启用题量，其余 `questionCount=null`。不返回原文、AI 提取内容或存储凭据。

看板保留整组上次成功数据；任一统计/工作区请求失败时显示错误并在下一分钟重试。接口无数据库迁移，回滚应用即可恢复旧展示。

## 6. 文件 `/api/files` 与受控公开图片

| # | 方法&路径 | 请求 | 响应 data |
|---|----------|------|-----------|
| 6.1 | `POST /api/files/upload` | multipart `file` + `scene=question\|avatar\|subject-cover`（图片≤5MB；封面仅管理员） | `{ id, url: "/api/files/{id}/download", filename }` |
| 6.2 | `GET /api/files/{id}/download` | Bearer Token，`inline?` | 私有下载：仅文件 owner、管理员或业务 ACL 明确授权者可读取 |
| 6.3 🔓 | `GET /api/public/files/{id}` | - | 仅 `SAFE + IMAGE + PUBLISHED_PUBLIC` 图片；其余一律 404，内联且 `no-store` |
| 6.4 | `PUT /api/admin/stored-files/{id}/publication` | `{ published, referenceType, referenceId, reason }` | 管理员发布/撤销安全图片，写发布审计 |
| 6.5 | `GET/PUT /api/admin/file-cleanup/control` | `PUT { enabled, reason }` | 管理员查询或暂停/恢复后续清理批次；不能切换 dry-run |

## 7. CORS 与开发环境

- 后端允许来源：`http://localhost:5173`（dev），允许头 `Authorization, Content-Type`，方法 GET/POST/PUT/DELETE/OPTIONS。
- 前端 Vite 代理：`/api` → `http://localhost:8080`；不再代理或公开映射上传目录。
- 开发种子数据只在 `dev + DEMO_DATA_ENABLED=true` 且本地显式提供 `DEMO_ADMIN_PASSWORD`、`DEMO_STUDENT_PASSWORD` 时注入。仓库不提供任何可用演示凭据或 JWT 默认值。


## 8. 上传记录与后台入库 `/api/import-uploads`

全部需要登录，仅当前用户可读写自己的记录；包括管理员在内，访问他人记录返回 404。预览与发布继续使用原 `/api/import-tasks` 的权限和能力字段。

| 方法 | 路径 | 请求 | 返回 data / 行为 |
| --- | --- | --- | --- |
| POST | `/` | `{ requestId, fileName, sizeBytes, importType, subjectId, categoryId? }` | `ImportUploadRecord`；先创建持久化上传记录，再发送文件 |
| POST | `/{id}/file` | multipart `file` | `ImportUploadRecord`；安全检查、存储和任务关联成功后进入后台队列 |
| POST | `/{id}/interrupted` | 无 | `ImportUploadRecord`；只将尚未被服务端接收的 `UPLOADING` 标为失败，已经接收的工作继续 |
| GET | `/{id}` | 无 | `ImportUploadRecord` |
| GET | `/` | `page=1&size=10&keyword=&subjectId=&group=ALL` | `Page<ImportUploadRecord>`；按创建时间、ID 倒序 |

- `requestId` 为客户端 UUID；同用户、同 UUID、同元数据返回原记录，元数据变化返回 409。数据库唯一约束提供最终保障。文件关联成功后重复提交返回同一任务。
- `fileName` 1–255 字符；`sizeBytes` 为正数、当前上限 20 MB；允许 PDF/DOC/DOCX/PPT/PPTX。`subjectId` 必须为启用的学科，`categoryId` 若提供必须存在。文件实际类型、扫描与授权沿用安全文件服务。
- `page` 1–1000；`size` 1–50；`keyword` 最长 200 字符，按文件名字面匹配；`group` 为 `ALL` / `ACTIVE` / `DONE` / `FAILED`。非法筛选返回 400。

```ts
ImportUploadRecord = {
  id: number, requestId: string, fileName: string, sizeBytes: number,
  importType: 'QUESTION_BANK' | 'LEARNING_RESOURCE',
  subjectId: number | null, subjectName: string, categoryId: number | null,
  status: string, phase: string, taskId: number | null, canPreview: boolean,
  errorMessage: string | null, failureStage: string | null,
  createdAt: string, updatedAt: string
}
```

`phase` 为持久化上传阶段：`UPLOADING` → `VERIFYING` → `QUEUED` → `RUNNING` → `DONE`，失败为 `FAILED`；迁移回填的旧记录为 `LEGACY`。`status` 在处理、完成或旧记录中跟随原导入任务，可返回 `UPLOADED/PARSING/AI_EXTRACTING/REVIEWING/PUBLISHED/ARCHIVED/FAILED`。只有 `canPreview=true` 时显示预览入口。`failureStage` 为 `UPLOAD/PARSE/AI_EXTRACT/PROCESS` 或 null，错误原因随历史保留。

服务端每 5 秒从数据库领取新任务并续租；记录和队列跨路由、浏览器刷新持久化。前端传输保存在 Pinia 中，切换站内页面继续，处理中历史每 4 秒原位更新。新文件重传创建新记录，原失败记录保留。文件尚未送达时关闭浏览器会终止当前传输，10 分钟后记为中断；已送达的任务由服务端继续解析和 AI 整理。更多实现、迁移与回滚见 [上传历史方案](design/upload-history.md)。


## 9. 学科统计 `/api/subjects`

`GET /api/subjects` 与 `GET /api/subjects/{id}` 返回的 `SubjectVO.questionCount` 按学科 ID 关联已发布的 `QUESTION_BANK` 导入任务，再通过 `stored_file_id = question.source_stored_file_id` 统计 `status=1` 的题目，与学科内套题列表口径一致。自选分类、共享分类或学科改名均不改变归属；未发布、归档任务与软删题目不计入。

每次查询读取当前数据，发布和题目软删除后的下一次读取即反映变化。`resourceCount` 继续统计该学科 `PUBLISHED` 学习资源。前端“有练习题库 / 有学习资源”的学科数量根据这些计数判断。删除学科同时检查已发布的稳定来源题目及原分类关联，避免自选分类使关联题目漏检。


### 9.1 套题数量

`SubjectVO` 新增 `questionSetCount: number`。按当前学科 `PUBLISHED` 的 `QUESTION_BANK` 任务计数，且每套至少含一条 `status=1` 的题目；与学科套题列表过滤规则相同。未发布、归档、已删除及零题套题不计入。`questionCount` 继续返回全部这些套题内的启用题目总量。学科中心显示“1 套 · 共 38 道”，有练习题库的筛选按 `questionSetCount > 0` 判断。新增字段向后兼容，不新增数据库迁移。
