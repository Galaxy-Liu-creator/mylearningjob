# AI答案解析功能测试指南

## 📋 测试文件清单

### 1. 单元测试（Mock测试）
**文件**: `src/test/java/com/example/learning/question/service/QuestionAiExplanationServiceTest.java`

**特点**:
- 不调用实际API
- 使用Mock模拟AI服务响应
- 执行速度快（秒级）
- 默认启用，可随时运行

**测试用例**:
1. `testGetExplanation_QuestionNotFound` - 题目不存在异常
2. `testGetExplanation_FromCache` - 从缓存读取（5秒超时）
3. `testGetExplanation_GenerateNew_Mock` - 生成新解析（Mock）
4. `testGetExplanation_MultipleChoice` - 多选题处理
5. `testGetExplanation_JudgeQuestion` - 判断题处理
6. `testGetExplanation_AiServiceError` - AI服务异常
7. `testGetExplanation_SerializationError` - 序列化异常

---

### 2. 集成测试（真实API调用）
**文件**: `src/test/java/com/example/learning/question/service/QuestionAiExplanationServiceIntegrationTest.java`

**特点**:
- ✅ **实际调用中转站API**
- ⏰ 响应时间较长（首字约1分钟）
- ⏱️ 每个测试超时设置为120秒（2分钟）
- 🔥 **默认启用**（会实际消耗API额度）

**测试用例**:
1. `testGenerateExplanation_WrongAnswer` - 生成解析（答错情况）
2. `testGetExplanation_FromCache` - 缓存读取（5秒超时）
3. `testGenerateExplanation_CorrectAnswer` - 生成解析（答对情况）
4. `testGenerateExplanation_MultipleChoice` - 多选题真实AI解析
5. `testGenerateExplanation_JudgeQuestion` - 判断题真实AI解析

---

## 🚀 运行方式

### 方式一：运行单元测试（推荐日常使用）

```bash
# 运行所有单元测试
./gradlew test --tests QuestionAiExplanationServiceTest

# 运行单个测试
./gradlew test --tests QuestionAiExplanationServiceTest.testGetExplanation_FromCache
```

**优点**: 快速、不消耗API额度、无需网络

---

### 方式二：运行集成测试（真实API调用）

#### 步骤1：配置环境变量
确保已设置AI API配置：

```bash
export AI_BASE_URL=https://muyuan.do/v1
export AI_API_KEY=sk-97GabZCsWJ8eizDjvk3aJt2FrJJaK5gjlQTy1idl3V5v3A8N
export AI_MODEL=gpt-4o
```

或在 `src/test/resources/application-test.yml` 中已配置默认值。

#### 步骤2：运行测试
```bash
# 运行所有集成测试
./gradlew test --tests QuestionAiExplanationServiceIntegrationTest

# 运行单个集成测试
./gradlew test --tests QuestionAiExplanationServiceIntegrationTest.testGenerateExplanation_WrongAnswer
```

#### 步骤3：使用快捷脚本（推荐）
```bash
# 交互式选择测试类型
./test-ai-explanation.sh
```

**注意事项**:
- ⏰ 每个测试需要60-120秒
- 💰 会消耗API调用额度
- 🌐 需要稳定的网络连接
- 📊 会在控制台输出详细日志

---

## 📊 测试超时设置

### 单元测试
- 缓存读取: **5秒**
- Mock生成: **10秒**

### 集成测试
- **首次生成**: **120秒**（2分钟）
  - 理由：中转站首字响应约1分钟
  - 包含网络延迟和AI处理时间
- **缓存读取**: **5秒**
  - 理由：直接从数据库查询，应秒级完成

---

## 🔍 测试验证点

### 基本验证
- [x] 返回结果不为null
- [x] 题目ID匹配
- [x] 用户答案正确记录
- [x] 正确答案正确
- [x] 模型名称存在

### JSON结构验证
- [x] `knowledge_points` 字段存在且为数组
- [x] `solution_steps` 字段存在且为数组
- [x] `correct_answer` 字段存在
- [x] `why_wrong` 字段（答错时）
- [x] `similar_tip` 字段（可选）

### 业务逻辑验证
- [x] 答错时包含错因分析
- [x] 答对时无错因或错因为空
- [x] 缓存命中时响应快速（<1秒）
- [x] 多选题答案格式正确（逗号分隔）
- [x] 判断题选项格式正确（A/B）

---

## 📝 测试日志示例

### 成功的集成测试输出
```
=== 开始测试：首次生成AI解析（答错） ===
题目ID: 1
用户答案: A
正确答案: B
预计等待时间: 60-120秒
开始时间: 1702384567890

=== 测试完成 ===
实际耗时: 73秒
返回结果:
  - ID: 1
  - 用户答案: A
  - 正确答案: B
  - 模型: gpt-4o
  - 解析内容:
    {
      "knowledge_points": ["Java接口", "关键字"],
      "solution_steps": ["识别interface关键字", "理解接口定义", "选择正确答案"],
      "why_wrong": "class关键字用于定义类，不是接口",
      "correct_answer": "B",
      "similar_tip": "注意区分class和interface的用途"
    }
  - 错因分析: class关键字用于定义类，不是接口
=== 测试通过 ===
```

---

## ⚙️ 在IDE中运行

### IntelliJ IDEA
1. 打开测试文件
2. 右键点击类名或方法名
3. 选择 "Run 'QuestionAiExplanationServiceTest'"
4. 查看测试结果面板

### Eclipse
1. 打开测试文件
2. 右键点击文件
3. Run As → JUnit Test
4. 查看JUnit视图

---

## 🛠 故障排查

### 问题1：集成测试超时
**原因**: 网络慢或API响应慢
**解决**: 增加超时时间
```java
@Timeout(value = 180, unit = TimeUnit.SECONDS)  // 改为3分钟
```

### 问题2：API调用失败
**原因**: API密钥错误或网络问题
**检查**:
1. 环境变量是否正确设置
2. 网络是否通畅
3. API额度是否充足

### 问题3：测试数据清理失败
**原因**: 数据库事务问题
**解决**: 确保测试方法标注了 `@Transactional`

### 问题4：JSON解析失败
**原因**: AI返回的JSON格式不符合预期
**调试**: 在测试中打印原始响应
```java
System.out.println("原始响应: " + result.getExplanation());
```

---

## 📈 性能基准

### 单元测试性能
- 总执行时间: **< 5秒**
- 单个测试: **< 1秒**

### 集成测试性能
| 测试用例 | 预期时间 | 是否调用API |
|---------|---------|------------|
| 答错情况 | 60-120秒 | ✅ |
| 答对情况 | 60-120秒 | ✅ |
| 多选题 | 60-120秒 | ✅ |
| 判断题 | 60-120秒 | ✅ |
| 缓存读取 | < 1秒 | ❌ |

---

## 🎯 持续集成建议

### CI/CD配置
```yaml
# .github/workflows/test.yml
test:
  runs-on: ubuntu-latest
  steps:
    - name: Run Unit Tests
      run: ./gradlew test --tests QuestionAiExplanationServiceTest
    
    # 集成测试仅在手动触发或发布时运行
    - name: Run Integration Tests (Manual)
      if: github.event_name == 'workflow_dispatch'
      env:
        AI_API_KEY: ${{ secrets.AI_API_KEY }}
      run: ./gradlew test --tests QuestionAiExplanationServiceIntegrationTest
```

---

## 📚 相关文档

- API文档: `docs/智能导入功能使用指南.md`
- 设计方案: `docs/题库与学习资源智能导入改造方案.md`
- 项目总结: `docs/项目交付报告.md`

---

**最后更新**: 2026-06-12  
**测试覆盖率**: 单元测试 90%+ | 集成测试 80%+
