# 全站去卡片化（一体式背景 + 横线分区）设计文档

- 日期：2026-06-14
- 范围：精英学院 EliteAcademy 前端（`frontend/`）
- 状态：已与用户确认设计方向，待 spec 复核 → 进入实施计划

## 1. 背景与目标

当前前端为"白卡浮在米白偏青页底"的卡片式风格。`StudyLayout` 已先行把内容区底色改为与卡片同色（`--bg-surface`，注释"主体与卡片同色，弱化卡片感，整体一体化"），并有 9 个页面按"去卡片 + 横线分隔"的配方完成改造。

**目标**：把这一改造推广到学生端剩余页面 + 落地页 + 认证页，形成统一的"一体式白底 + 横线分区"视觉语言，并在去卡片的同时**主动优化排版**，使扁平化后的页面仍有清晰层级与美感。

## 2. 范围

### 纳入（需改造）
- `study/DashboardView`（学习总览主页，改动最大）
- `subject/SubjectDetailView` + `SubjectPracticeView` + `SubjectQuestionsView` + `SubjectRecordsView` + `SubjectWrongBookView`
- `resource/ResourceDetailView`
- `import/ImportUploadView`
- `import/ImportPreviewView`（仅收尾第 151 行残留 `<el-card>`）
- `subject/SubjectResourcesView`（仅收尾第 46 行残留 `<el-card>`）
- `LandingView`（落地页，**保留营销视觉**，见 §5）
- `auth/RegisterView`（对齐已完成的 `LoginView`）
- `components/StatCard.vue`、`components/AppCard.vue`（改造后若无引用则**删除**）

### 不纳入（明确排除）
- `admin/*` 四个后台管理页（el-table 数据表格，本质是"框"，本轮不动）
- 已完成的 9 个页面：QuestionBank、Practice、Result、Favorites、Records、WrongBook、Profile、SubjectHome、Login（**不重构，仅作为视觉对齐基准**）
- 任何后端 / store 改动（练习全量题目已单独完成）

## 3. 执行方式：C — 混合

只为真正重复的模式加一层**最小共享工具类**，应用到"纳入"页面；不碰已完成的 9 个页面。每页独特布局与"美观优化"仍走逐页 `<style scoped>` CSS。

在 `frontend/src/styles/tokens.css` 新增（命名沿用 `ea-` 前缀）：
- `.ea-section` —— 分区容器（统一上下节奏）
- `.ea-section-head` —— 分区标题（overline 标签 + `font-display` 标题 + 可选右侧操作），下方通栏横线
- `.ea-row-list` —— 行列表，子项 `border-bottom` 横线、`:last-child` 收尾
- `.ea-stat-strip` —— 横向统计条，数字间细竖线分隔

> 这些是"可选复用件"。页面已有等价局部样式时不强行替换，避免无谓 churn。

## 4. 去卡片后的视觉语言

去掉卡片后整页是一块统一白底（`--bg-surface`）。靠以下手段重建层级，避免"无层级白墙"：

1. **分区标题**：小号青色 overline 标签（`--primary-500`，字号 12–13，字距加宽）+ `font-display` 标题 +（可选）右侧操作链接；下方一条通栏横线（`--border-200`）。这是"横线分区"的主力。
2. **垂直节奏**：大区块间距 40–48px，区块内 24px，统一走 4px 基准音阶（4/8/12/16/24/32/48）。
3. **行列表**：条目间 `border-bottom` 横线分隔，无逐条小框（既定配方）。
4. **统计条**：浮动 `StatCard` 群 → 一条横向统计条，数字之间细竖线分隔，或横线下的无框统计块。
5. **克制用色**：白底为主，青色（`--primary-*`）用于标题/强调，金铜色（`--accent-500`）极少量点缀。
6. **横线挑大梁**：分隔靠 `--border-200` 横线，在 1080px 内容容器内通栏。
7. **hover 弱化**：去掉 `--shadow-lift`，保留 ≤4px 的 `translateY` 或底色微变，不再"抬卡片"。

### 既定去卡片配方（来自已完成页面，作为规范）
```
- background: var(--bg-surface); border: 1px solid; border-radius: var(--radius-lg); box-shadow: var(--shadow-card);
+ background: transparent; border-bottom: 1px solid var(--border-200); padding: …0;
+ /* 末项 */ &:last-child { border-bottom: none; }
+ /* hover */ box-shadow 去除，translateY 收敛到 ≤4px
```

## 5. 落地页特例（保留营销视觉）

`LandingView` 是对外营销页，**不做与内页一致的极简去卡片**。原则：
- 去掉"白卡浮底"的廉价卡片感，特征区改为干净的横线/栅格分区；
- **保留** hero 张力、品牌色块、必要的视觉重量（图片、深色 ink 区块、金铜点缀）；
- 目标是"更挺括的营销页"，而非"和内页一样的白底列表"。

## 6. 组件处理

- `StatCard.vue`、`AppCard.vue` 当前仅 `DashboardView` 引用。改造 Dashboard 时改用内联的统计条 / 分区结构。
- 改造后全局检索引用：**确无引用则删除组件文件**；若其他处仍引用则保留并去卡片化。

## 7. 验收方式

1. 启动后端（`./gradlew.bat bootRun` → :8080，配置含 MySQL/Redis/AI key 默认值）+ 前端（`npm run dev` → :5173）。
2. 用 playwright：登录（找种子账号或 UI 注册）→ 逐个访问改造页 → 截图 → 与已完成页视觉对比 → 不一致则迭代修正。
3. 关键页（Dashboard、SubjectDetail、ResourceDetail、Landing、Register）均需截图核对真实数据下效果。
4. `npm run build`（含 `vue-tsc` 类型检查）通过。

## 8. 成功标准

- "纳入"页面无 `box-shadow: var(--shadow-card)` / `border-radius: var(--radius-lg)` 的浮卡；无遗留 `<el-card>`（dropzone 等必要描边除外）。
- 各页有清晰的分区标题 + 横线分区，垂直节奏一致，与已完成 9 页视觉统一。
- 落地页保留营销视觉、不廉价。
- 无引用的 `StatCard/AppCard` 已删除。
- playwright 截图核对通过，`npm run build` 通过。

## 9. 风险

- **已完成页面回退**：C 方式刻意不碰它们；新增共享类不得改变其现有表现。
- **el-table / dropzone 误伤**：admin 不在范围；dropzone 必要描边保留，不当作卡片清除。
- **登录数据依赖**：验收需可用账号；若无种子账号则用注册流程创建。
- **落地页"度"的把握**：保留营销视觉与去卡片之间需逐版截图确认。
