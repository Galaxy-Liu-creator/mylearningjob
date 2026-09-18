# Docker 一键启动

本编排用于本地开发、演示和联调，不等同于生产发布清单。生产发布仍须完成密钥、
可信代理、备份恢复、监控告警和外部门禁。

## 1. 前置条件

只需要安装并启动 Docker Desktop，确保以下命令可用：

```bash
docker version
docker compose version
```

Docker 模式不要求宿主机安装 JDK、Gradle、Node.js、MySQL、Redis、Nginx 或 ClamAV。

## 2. 准备配置

首次运行时把 `.env.example` 复制为 `.env`，至少填写：

```dotenv
DB_PASSWORD="请替换为本地数据库密码"
JWT_SECRET=请替换为至少32字节的随机密钥
```

需要 AI 或邮件功能时，再填写 `AI_*`、`MAIL_*`。不要提交 `.env`。

## 3. 一键启动

在仓库根目录执行：

```bash
bash scripts/docker-up.sh
```

脚本内部执行 Compose 构建、启动和健康等待。所有服务健康后，它会在终端输出当前实际端口
对应的前端、后端、Swagger 和 readiness 地址；端口由 `.env` 覆盖时输出也会自动更新。

需要绕过脚本直接操作 Compose 时，可以执行：

```bash
docker compose --profile app up -d --build --wait --wait-timeout 900
```

该命令会启动：

| 服务 | 容器 | 用途 |
|---|---|---|
| `frontend` | `learningplant-frontend` | Nginx 托管 Vue，并代理 `/api` |
| `backend` | `learningplant-backend` | Spring Boot、Flyway 和业务 API |
| `mysql` | `learningplant-mysql` | MySQL 8 数据库 |
| `redis` | `learningplant-redis` | 缓存、会话、限流和 Redis Stream |
| `clamav` | `learningplant-clamav` | 上传文件病毒扫描 |

首次拉取 ClamAV 病毒库和构建 Gradle/npm 依赖会比较慢；后续构建会复用 Docker 缓存。
只有 MySQL、Redis、ClamAV 健康后后端才会启动，只有后端健康后前端才会启动。

## 4. 访问地址

- 前端：http://localhost:8080
- 后端直连：http://localhost:18080
- 后端 readiness：http://localhost:18080/actuator/health/readiness
- Swagger（`dev` profile）：http://localhost:18080/swagger-ui.html
- MySQL：`127.0.0.1:3307`
- Redis：`127.0.0.1:6380`

浏览器请求统一使用前端的同源 `/api` 入口。Nginx 已处理 Vue History 路由、30MB
请求上限和 SSE 长连接。

端口冲突时可在 `.env` 中增加：

```dotenv
WEB_PORT=8081
APP_PORT=18081
TEST_DB_PORT=3309
TEST_REDIS_PORT=6381
```

## 5. 查看状态和排错

```bash
docker compose --profile app ps
docker compose --profile app logs -f backend frontend mysql redis clamav
```

只重建应用、不删除数据：

```bash
docker compose --profile app up -d --build backend frontend
```

若 ClamAV 长时间未健康，优先检查 Docker Desktop 可用内存和 `clamav` 日志；病毒库
加载需要较多内存，资源不足时 `clamd` 可能被系统终止。

## 6. 停止与数据安全

停止并删除容器、保留数据：

```bash
docker compose --profile app down
```

以下命名卷会保留：

- `learningplant-mysql-data-v2`
- `learningplant-redis-data`
- `learningplant-upload-data`
- `learningplant-clamav-data`

不要执行 `docker compose down -v`，除非已经确认要永久删除数据库、缓存、上传文件和
ClamAV 病毒库。

历史测试编排可能留下 `learningplant-mysql-data` 卷；一键全栈使用新的
`learningplant-mysql-data-v2`，不会删除或改写旧卷。新卷使用专用 `learning_app` 账号，
MySQL 健康检查会真实连接应用数据库并执行 `SELECT 1`。

## 7. 仅启动测试依赖

原有测试工作流保持不变：

```bash
docker compose up -d
./gradlew test
```

不指定 `app` profile 时只启动 MySQL 和 Redis，不会构建前后端或启动 ClamAV。

## 8. ClamAV 是什么

ClamAV 是开源恶意软件扫描引擎。本项目接收 PDF、Word、PPT、图片和附件，不能只相信
浏览器提供的文件名或 MIME 类型。后端把上传内容通过 ClamAV 的 `INSTREAM` 协议发送给
`clamd`：扫描结果为安全时文件才能进入后续解析或下载流程；发现病毒或扫描服务不可用时，
当前 Docker 全栈配置会 fail-closed，拒绝文件继续流转。

ClamAV 不是权限控制、文件类型校验或沙箱的替代品；它与 Tika/文件签名校验、私有文件 ACL、
路径校验和下载响应头共同组成上传安全链路。生产环境还需要持续更新病毒库并验证 EICAR
测试文件和服务不可用场景。
