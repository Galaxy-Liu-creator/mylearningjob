# AI模型配置更新说明

**更新时间**: 2026-06-12 20:00  
**更新内容**: 默认AI模型从 `gpt-4o` 更新为 `gpt-5.5`

---

## 📝 更新文件清单

已更新以下文件中的AI模型配置：

### 1. 主配置文件
- ✅ `src/main/resources/application.yml`
  - 默认模型: `gpt-4o` → `gpt-5.5`

### 2. 测试配置文件
- ✅ `src/test/resources/application-test.yml`
  - 默认模型: `gpt-4o` → `gpt-5.5`

### 3. Java代码
- ✅ `QuestionAiExplanationService.java`
  - 模型名称: `gpt-4o` → `gpt-5.5`
  
- ✅ `QuestionAiExplanationServiceTest.java`
  - 测试数据模型名: `gpt-4o` → `gpt-5.5`
  
- ✅ `QuestionAiExplanationServiceIntegrationTest.java`
  - 注释中的环境变量示例: `gpt-4o` → `gpt-5.5`

### 4. 脚本文件
- ✅ `start.sh`
  - 默认模型提示: `gpt-4o` → `gpt-5.5`
  
- ✅ `test-ai-explanation.sh`
  - 默认模型提示: `gpt-4o` → `gpt-5.5`

---

## 🔧 配置说明

### 默认配置（无需设置环境变量）
```yaml
app:
  ai:
    base-url: https://muyuan.do/v1
    api-key: sk-97GabZCsWJ8eizDjvk3aJt2FrJJaK5gjlQTy1idl3V5v3A8N
    model: gpt-5.5  # ← 新默认值
    timeout: 60000
```

### 环境变量覆盖（可选）
```bash
export AI_BASE_URL=https://muyuan.do/v1
export AI_API_KEY=sk-97GabZCsWJ8eizDjvk3aJt2FrJJaK5gjlQTy1idl3V5v3A8N
export AI_MODEL=gpt-5.5
```

---

## ✅ 验证方式

### 1. 检查配置
```bash
# 查看主配置
grep "model:" src/main/resources/application.yml

# 查看测试配置
grep "model:" src/test/resources/application-test.yml
```

预期输出：
```yaml
model: ${AI_MODEL:gpt-5.5}
```

### 2. 运行测试
```bash
./test-ai-explanation.sh
```

测试日志中会显示使用的模型名称为 `gpt-5.5`。

---

## 📊 模型对比

| 项目 | 旧值 | 新值 |
|------|------|------|
| 默认模型 | gpt-4o | gpt-5.5 |
| 中转站URL | https://muyuan.do/v1 | 不变 |
| API密钥 | sk-97Gab... | 不变 |
| 超时时间 | 60秒 | 不变 |

---

## 🚀 生效方式

### 立即生效
配置更新后，只需重启应用即可生效：

```bash
# 停止当前应用（Ctrl+C）
# 重新启动
./start.sh
```

或使用Gradle：
```bash
./gradlew bootRun
```

### 无需修改代码
所有引用模型配置的代码都使用配置文件值，无需修改任何业务逻辑代码。

---

## 📝 注意事项

1. ✅ **向后兼容**: 仍可通过环境变量 `AI_MODEL` 覆盖默认值
2. ✅ **测试覆盖**: 单元测试和集成测试均已更新
3. ✅ **文档同步**: 所有相关文档和脚本均已更新
4. ✅ **无需迁移**: 现有数据库中的历史记录保持不变

---

**更新状态**: ✅ 已完成  
**影响范围**: 配置文件、测试文件、启动脚本  
**需要操作**: 重启应用生效
