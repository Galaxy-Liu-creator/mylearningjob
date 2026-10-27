# 题库与学习资源智能导入系统 - 启动指南

![CI](https://github.com/Galaxy-Liu-creator/mylearningjob/actions/workflows/ci.yml/badge.svg?branch=feat/question-sets)

## 📋 系统要求

- **JDK**: 21+
- **Node.js**: 18+
- **MySQL**: 8.0+
- **Redis**: 7.0+（必需）
- **Docker Desktop + Docker Compose**：使用一键全栈启动时只需这一项

---

## 🚀 快速启动

### Docker 一键启动（推荐）

首次运行先复制环境变量模板为 `.env`，填写 `DB_PASSWORD` 和至少 32 字节的
`JWT_SECRET`，然后执行：

```bash
bash scripts/docker-up.sh
```

该命令会构建并启动前端、后端、MySQL、Redis 和 ClamAV。启动完成后访问：

- 前端：http://localhost:8080
- 后端健康检查：http://localhost:18080/actuator/health/readiness

脚本会等待全部服务健康，并在终端输出前端、后端、Swagger 和健康检查的实际访问地址。
需要直接调用 Compose 时可使用 `docker compose --profile app up -d --build --wait`。

查看状态和日志：

```bash
docker compose --profile app ps
docker compose --profile app logs -f backend frontend
```

停止服务但保留数据库、Redis、病毒库和上传文件：

```bash
docker compose --profile app down
```

不要执行 `docker compose down -v`，它会删除上述持久化数据。完整说明见
[Docker 一键启动](docs/Docker一键启动.md)。

### Windows PowerShell 启动

#### 方式一：使用启动脚本（推荐）
```powershell
# 进入项目目录
cd D:\MyLearningProgram\Learning

# 运行启动脚本（使用bash）
bash start.sh
```

#### 方式二：手动启动

**1. 启动后端**
```powershell
# 设置环境变量
$env:AI_BASE_URL="https://api.river.ai/v1"
$env:AI_API_KEY="your-river-api-key"
$env:AI_MODEL="deepseek-ai/DeepSeek-V4.1-Flash-1017"

# 启动后端
.\gradlew.bat bootRun
```

**2. 启动前端（新开PowerShell窗口）**
```powershell
# 进入前端目录
cd D:\MyLearningProgram\Learning\frontend

# 安装依赖（首次运行）
npm install

# 启动开发服务器
npm run dev
```

---

### Linux/Mac 启动

#### 方式一：使用启动脚本（推荐）
```bash
./start.sh
```

#### 方式二：手动启动

**1. 启动后端**
```bash
export AI_BASE_URL=https://api.river.ai/v1
export AI_API_KEY=your-river-api-key
export AI_MODEL=deepseek-ai/DeepSeek-V4.1-Flash-1017

./gradlew bootRun
```

**2. 启动前端**
```bash
cd frontend
npm install
npm run dev
```

---

## 🌐 访问地址

启动成功后访问：

- **前端应用**: http://localhost:5173
- **后端API**: http://localhost:8080
- **API文档**: http://localhost:8080/swagger-ui.html

---

## 🧪 运行测试

### Windows PowerShell
```powershell
# 单元测试（快速）
.\gradlew.bat test --tests QuestionAiExplanationServiceTest

# 集成测试（真实API，2分钟超时）
.\gradlew.bat test --tests QuestionAiExplanationServiceIntegrationTest

# 或使用测试脚本
bash test-ai-explanation.sh
```

### Linux/Mac
```bash
# 单元测试
./gradlew test --tests QuestionAiExplanationServiceTest

# 集成测试
./gradlew test --tests QuestionAiExplanationServiceIntegrationTest

# 或使用测试脚本
./test-ai-explanation.sh
```

---

## ⚙️ 配置说明

### 数据库配置

默认配置（`application.yml`）：
```yaml
spring:
  datasource:
    url: jdbc:mysql://localhost:3306/learning_platform?createDatabaseIfNotExist=true
    username: root
    password:  # 由 .env 的 DB_PASSWORD 提供（值含 # 等特殊字符时记得加双引号）
```

### AI服务配置

默认配置（`application.yml`）：
```yaml
app:
  ai:
    base-url: https://api.river.ai/v1
    api-key: "" # 由本地 .env 的 AI_API_KEY 提供
    model: deepseek-ai/DeepSeek-V4.1-Flash-1017
    timeout: 300000
```

> base-url **包含 `/v1`**，后端只追加 `/chat/completions`，使用 `Authorization: Bearer` 鉴权。AI 助手、题目解析与资料 JSON 抽取共用此配置。

可通过环境变量覆盖：
- `AI_BASE_URL`
- `AI_API_KEY`
- `AI_MODEL`

在本地 `.env` 的 `AI_API_KEY=` 后填入 River 新 Key，再重启后端。环境变量优先于 `.env`；切换供应商时请同步移除旧环境变量。
可运行 `python3 scripts/check-ai-connection.py` 发送最小合成提示词检查接口。未填 Key 时仅检查无认证 HTTP 响应；填 Key 后验证真实流式生成。脚本不输出 Key 或响应正文。

模型与接口说明见 [River 模型文档](https://docs.river.ai/guides/inference-models/) 和 [Chat 接入文档](https://docs.river.ai/guides/inference/)。

---

## 📚 文档导航

项目文档位于 `docs/` 目录：

| 文档 | 说明 |
|------|------|
| **功能实现与技术方案.md** | 全功能实现方式与技术方案（首选阅读） |
| **API契约.md** | REST API接口文档 |
| **UI设计规范.md** | 前端设计规范 |

---

## 🛠️ 常见问题

### 1. PowerShell 无法运行 start.sh？

**解决方案**：
```powershell
# 安装 Git Bash（如果还没有）
# 使用 bash 运行脚本
bash start.sh
```

或者使用手动启动方式。

### 2. 后端启动失败 - 数据库连接错误？

**检查**：
- MySQL 是否已启动
- 数据库名称、用户名、密码是否正确
- 端口是否为 3306

**修改配置**：
编辑 `src/main/resources/application.yml`

### 3. 前端启动失败 - npm install 报错？

**解决方案**：
```powershell
# 清理缓存
npm cache clean --force

# 删除 node_modules
Remove-Item -Recurse -Force node_modules

# 重新安装
npm install
```

### 4. AI API 调用失败？

**检查**：
- 网络连接是否正常
- API密钥是否正确
- 中转站服务是否可用

### 5. 编译错误？

**解决方案**：
```powershell
# 清理并重新编译
.\gradlew.bat clean compileJava
```

---

## 📞 技术支持

如遇到问题，请查看：
1. 项目文档（`docs/` 目录）
2. 日志输出（控制台）
3. API文档（Swagger UI）

---

## 🎯 核心功能

- ✅ PDF/Word/PPT 智能导入（后台异步 + 长文档分块抽取）
- ✅ AI 自动识别题目和知识点
- ✅ 学科管理和资源组织
- ✅ AI 答案解析（SSE 流式打字机 + DB 级缓存）
- ✅ 学科 AI 助教（RAG 全文检索问答，回答带引用溯源）
- ✅ SM-2 间隔重复复习（错题按遗忘曲线排期，每日复习队列）
- ✅ 完整的练习和错题系统

---

**祝您使用愉快！** 🎉
