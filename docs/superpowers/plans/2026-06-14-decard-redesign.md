# 全站去卡片化（一体式背景 + 横线分区）Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 把学生端剩余页面 + 落地页 + 认证页改为"一体式背景 + 横线分区"，去掉浮卡，并主动优化排版与品牌一致性。

**Architecture:** C 方案（混合）——在 `tokens.css` 新增最小共享层（分区标题 / 行列表横线 / 统计条），只应用到未改造页；不碰已完成的 9 个页面。多个 off-brand 页面（Subject 系列、ResourceDetail）顺带回收到 EliteAcademy 青金色 token 体系。

**Tech Stack:** Vue 3 + `<script setup>` + scoped CSS、Element Plus（`:deep()` 覆盖）、lucide 图标、CSS 变量设计 token。后端 Spring Boot(:8080) 已起，前端 Vite(:5173)，playwright 验收。

---

## 设计规范（所有任务通用）

### 去卡片配方（垂直列表 / 区块）
```
- background: var(--bg-surface); border: 1px solid …; border-radius: var(--radius-lg); box-shadow: var(--shadow-card);
+ background: transparent; border: none; box-shadow: none;
+ /* 列表项 */ border-bottom: 1px solid var(--border-200);  + :last-child { border-bottom: none; }
+ /* hover */ 去 shadow-lift；translateY ≤ 4px
```

### 去卡片配方（栅格 tile，如 ImportPreview block-card）
栅格项无法用 border-bottom 分隔 → 扁平为"仅 1px 描边、无阴影、无强填充"的瓦片：
```
+ border: 1px solid var(--border-200); border-radius: var(--radius-md); box-shadow: none; background: transparent;
```

### off-brand → token 颜色映射表（Subject 系列 / ResourceDetail 复用）
| 原值 | 替换为 |
|---|---|
| `#1f2937` `#111827` 标题 | `var(--text-900)` |
| `#374151` | `var(--text-700)` |
| `#4b5563` 正文 | `var(--text-700)` |
| `#6b7280` 次要 | `var(--text-500)` |
| `#9ca3af` 更弱 | `var(--text-500)` |
| `#e5e7eb` 边框 | `var(--border-200)` |
| `#f9fafb` 页底 | `var(--bg-page)` |
| `#f3f4f6` `#FAFAFA` 浅灰块 | `var(--primary-50)` |
| `#4F46E5` `#2563eb` `#3B82F6` 蓝/靛强调 | `var(--primary-600)` |
| `#eff6ff` `#BFDBFE` 蓝色淡底 | `var(--primary-100)` |
| `#667eea→#764ba2` 紫色渐变 | `linear-gradient(135deg, var(--primary-500), var(--ink-800))` |
| `#10B981` 绿点 | `var(--primary-500)` |
| `#F59E0B` `#FEF3C7` `#92400E` 琥珀示例框 | `var(--accent-500)` / `var(--accent-100)` / `#7A5618` |

### 验收命令（多数任务复用）
- 类型/构建：`cd frontend && npm run build`（含 `vue-tsc --noEmit`）→ 期望无错误退出。
- 视觉：playwright 连 `http://localhost:5173`，登录后访问目标页截图，与已完成页（如 `/bank`、`/study/favorites`）对比横线/间距/配色一致。

---

## Task 1: 共享分区原语（tokens.css 基础层）

**Files:**
- Modify: `frontend/src/styles/tokens.css`（在文件末尾"通用工具类"区后追加）

- [ ] **Step 1: 追加共享类**

在 `frontend/src/styles/tokens.css` 末尾（`@media (prefers-reduced-motion…)` 之前的工具类区附近）追加：

```css
/* =========================================================
   去卡片化：分区与列表原语（C 方案共享层）
   ========================================================= */
.ea-section { margin-bottom: 44px; }
.ea-section:last-child { margin-bottom: 0; }

/* 分区标题：青色 overline + 标题(+副标题) + 可选操作，底部通栏横线 */
.ea-section-head {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  padding-bottom: 16px;
  margin-bottom: 24px;
  border-bottom: 1px solid var(--border-200);
}
.ea-section-head__titles { min-width: 0; }
.ea-section-head__label {
  display: block;
  margin-bottom: 6px;
  font-size: 12px;
  font-weight: 600;
  letter-spacing: 0.14em;
  text-transform: uppercase;
  color: var(--primary-500);
}
.ea-section-head__title {
  font-family: var(--font-display);
  font-size: 22px;
  line-height: 30px;
  font-weight: 700;
  color: var(--text-900);
}
.ea-section-head__sub { margin-top: 6px; font-size: 14px; color: var(--text-500); }
.ea-section-head__action { flex-shrink: 0; }

/* 行列表：子项以横线分隔，末项收尾 */
.ea-row-list > * { border-bottom: 1px solid var(--border-200); }
.ea-row-list > *:last-child { border-bottom: none; }

/* 统计条：横向排布，项间细竖线分隔 */
.ea-stat-strip {
  display: flex;
  flex-wrap: wrap;
  border-top: 1px solid var(--border-200);
  border-bottom: 1px solid var(--border-200);
}
.ea-stat-strip__item {
  flex: 1 1 0;
  min-width: 140px;
  padding: 20px 24px;
  border-left: 1px solid var(--border-200);
}
.ea-stat-strip__item:first-child { border-left: none; padding-left: 0; }
.ea-stat-strip__label { font-size: 13px; color: var(--text-500); margin-bottom: 6px; }
.ea-stat-strip__value {
  font-family: var(--font-display);
  font-size: 30px; line-height: 36px; font-weight: 700; color: var(--text-900);
}
.ea-stat-strip__sub { margin-top: 4px; font-size: 13px; color: var(--text-500); }
@media (max-width: 640px) {
  .ea-stat-strip__item {
    flex-basis: 100%; border-left: none; padding-left: 0;
    border-top: 1px solid var(--border-200);
  }
  .ea-stat-strip__item:first-child { border-top: none; }
}
```

- [ ] **Step 2: 构建校验**

Run: `cd frontend && npm run build`
Expected: 退出码 0，无 TS/构建错误（纯 CSS 追加，不应报错）。

- [ ] **Step 3: 提交**

```bash
git add frontend/src/styles/tokens.css
git commit -m "feat(ui): 新增去卡片化分区原语(section/row-list/stat-strip)"
```

---

## Task 2: DashboardView 去卡片（学习总览主页）

**Files:**
- Modify: `frontend/src/views/study/DashboardView.vue`

**改造点：** ① 三连 `StatCard` → `.ea-stat-strip` 内联；② 白卡 `.dash-card`（认证路径/近30天/最近动态）→ 透明 + `.ea-section-head` + 横线；③ 深色 `.recommend-card`/`.cta-card` 保留作视觉锚点；④ 移除 `StatCard` import 与用法。

- [ ] **Step 1: 模板——统计条替换三连卡**

将 `<div class="stat-row"> … 3×<StatCard> … </div>`（约 140-159 行）替换为：
```html
<div class="ea-stat-strip dash-stats">
  <div class="ea-stat-strip__item">
    <p class="ea-stat-strip__label">今日已答</p>
    <p class="ea-stat-strip__value">{{ stats?.todayAnswered ?? 0 }}</p>
    <p class="ea-stat-strip__sub">保持节奏，稳步推进</p>
  </div>
  <div class="ea-stat-strip__item">
    <p class="ea-stat-strip__label">总正确率</p>
    <p class="ea-stat-strip__value">{{ stats?.accuracy ?? 0 }}%</p>
    <p class="ea-stat-strip__sub">累计作答 {{ stats?.totalAnswered ?? 0 }} 题</p>
  </div>
  <div class="ea-stat-strip__item">
    <p class="ea-stat-strip__label">连续打卡</p>
    <p class="ea-stat-strip__value">{{ stats?.streakDays ?? 0 }} 天</p>
    <p class="ea-stat-strip__sub">坚持是最朴素的天赋</p>
  </div>
</div>
```

- [ ] **Step 2: 模板——白卡区块改分区标题**

把三处 `<section class="dash-card">` 的 `<h2 class="card-heading">X</h2>` 升级为分区标题结构（以"认证路径"为例，其余同构）：
```html
<section class="dash-block" aria-label="高级认证路径">
  <header class="ea-section-head">
    <div class="ea-section-head__titles">
      <span class="ea-section-head__label">PATH</span>
      <h2 class="ea-section-head__title">高级认证路径</h2>
    </div>
  </header>
  <PathStepper :steps="steps" />
</section>
```
- "近 30 天答题趋势" label 用 `TREND`；右侧栏"最近动态" label 用 `ACTIVITY`，其 `<section class="dash-card">`→`<section class="dash-block">`。
- "推荐练习" 区已是 `.section-heading`，统一改成 `.ea-section-head`（label `PRACTICE`）。

- [ ] **Step 3: 脚本——移除 StatCard**

删除 `import StatCard from '@/components/StatCard.vue'`（第 13 行）。

- [ ] **Step 4: 样式——去卡片**

`<style scoped>` 中：
- 删除 `.dash-card { … }` 整块（259-265 行）与 `.card-heading`（267-271）、`.section-heading`（273-277），新增：
```css
.dash-block { /* 去卡片：透明区块 */ }
.dash-stats { margin-bottom: 8px; }
```
- `.recommend-card` / `.cta-card` / `.theme-a/b` 保留不动（深色视觉锚点）。
- 右侧 `.dash-side` 内原 `.dash-card` 间距由 `.dash-block` + section-head 自身 margin 控制；如出现双重间距，移除 `.dash-side` 的 `gap` 调整为 `gap: 36px`。

- [ ] **Step 5: 构建 + 视觉校验**

Run: `cd frontend && npm run build` → Expected: 退出码 0。
playwright：登录后访问 `/study/dashboard`，截图确认：统计条横线分隔、各区块青色 overline 标题 + 通栏横线、无白色浮卡、深色推荐/CTA 仍在。

- [ ] **Step 6: 提交**

```bash
git add frontend/src/views/study/DashboardView.vue
git commit -m "feat(ui): 学习总览去卡片，统计条+分区标题"
```

---

## Task 3: 删除无引用组件 StatCard / AppCard

**Files:**
- Delete: `frontend/src/components/StatCard.vue`
- Delete: `frontend/src/components/AppCard.vue`

- [ ] **Step 1: 确认无引用**

Run: `cd frontend && grep -rn "StatCard\|AppCard" src/`
Expected: 无任何 import/用法（Task 2 已移除 StatCard；AppCard 本就 0 引用）。若仍有命中，先消除再继续。

- [ ] **Step 2: 删除文件**

```bash
git rm frontend/src/components/StatCard.vue frontend/src/components/AppCard.vue
```

- [ ] **Step 3: 构建校验**

Run: `cd frontend && npm run build` → Expected: 退出码 0（无"找不到模块"错误）。

- [ ] **Step 4: 提交**

```bash
git commit -m "chore(ui): 删除去卡片化后无引用的 StatCard/AppCard 组件"
```

---

## Task 4: Subject 4 个占位子页去卡片

**Files (同构，逐个改):**
- `frontend/src/views/subject/SubjectPracticeView.vue`
- `frontend/src/views/subject/SubjectQuestionsView.vue`
- `frontend/src/views/subject/SubjectWrongBookView.vue`
- `frontend/src/views/subject/SubjectRecordsView.vue`

四者结构完全一致：外层 `.subject-*-view { background:white; border-radius:12px; padding:32px; min-height:400px }` + `.view-header`(`.view-title`/`.view-desc`) + `<el-empty>`。

- [ ] **Step 1: 每个文件改样式**

将外层容器与标题样式替换为（以 SubjectPracticeView 为例，其余把选择器名对应改）：
```css
.subject-practice-view {
  background: transparent;
  padding: 8px 0 0;
  min-height: 400px;
}
.view-header {
  padding-bottom: 16px;
  margin-bottom: 28px;
  border-bottom: 1px solid var(--border-200);
}
.view-title {
  font-family: var(--font-display);
  font-size: 24px;
  font-weight: 700;
  color: var(--text-900);
  margin: 0 0 6px 0;
}
.view-desc { font-size: 14px; color: var(--text-500); margin: 0; }
```
（即：去白卡，标题用 token + display 字体，`.view-header` 加通栏横线。）

- [ ] **Step 2: 构建校验**

Run: `cd frontend && npm run build` → Expected: 退出码 0。

- [ ] **Step 3: 提交**

```bash
git add frontend/src/views/subject/SubjectPracticeView.vue frontend/src/views/subject/SubjectQuestionsView.vue frontend/src/views/subject/SubjectWrongBookView.vue frontend/src/views/subject/SubjectRecordsView.vue
git commit -m "feat(ui): 学科四个占位子页去卡片+分区标题"
```

---

## Task 5: SubjectResourcesView 收尾（去外层白卡 + 回收品牌色）

**Files:**
- Modify: `frontend/src/views/subject/SubjectResourcesView.vue`

列表行已去卡片；本任务处理①外层白卡 ②off-brand 配色 ③标题分区化。

- [ ] **Step 1: 外层容器 + 标题**

```css
.subject-resources-view { background: transparent; padding: 8px 0 0; min-height: 400px; }
.view-header {
  display: flex; justify-content: space-between; align-items: flex-end;
  padding-bottom: 16px; margin-bottom: 28px;
  border-bottom: 1px solid var(--border-200);
}
.view-title {
  font-family: var(--font-display); font-size: 24px; font-weight: 700;
  color: var(--text-900); margin: 0 0 6px 0;
}
.view-desc { font-size: 14px; color: var(--text-500); margin: 0; }
```

- [ ] **Step 2: 列表配色回收（按映射表）**

- `.card-icon { background: linear-gradient(135deg, #667eea 0%, #764ba2 100%) }` → `background: linear-gradient(135deg, var(--primary-500), var(--ink-800));`
- `.card-title { color:#1f2937 }`→`var(--text-900)`；`.card-summary{color:#6b7280}`→`var(--text-500)`；`.meta-item{color:#9ca3af}`→`var(--text-500)`；`.empty-text{color:#6b7280}`→`var(--text-500)`。
- 模板第 57 行 `<el-icon :size="32" color="#4F46E5">` → `color="var(--primary-600)"`（或删 color，由 `.card-icon .el-icon{color:white}` 兜底——已存在白色规则，直接删除该 `color` 属性最稳）。

- [ ] **Step 3: 构建 + 视觉校验**

Run: `cd frontend && npm run build` → Expected: 退出码 0。
playwright：访问任一学科 `/subjects/<id>/resources`，确认无外层白卡、图标为青→墨绿渐变、文字为 token 灰、行间横线、末行无线。

- [ ] **Step 4: 提交**

```bash
git add frontend/src/views/subject/SubjectResourcesView.vue
git commit -m "feat(ui): 学科资源页去外层白卡+回收品牌色"
```

---

## Task 6: SubjectDetailView 外壳去卡片 + 品牌化

**Files:**
- Modify: `frontend/src/views/subject/SubjectDetailView.vue`

外壳 = 横幅 + 左侧 el-aside 菜单 + el-main 内容区。问题：随机亮色渐变横幅、`#f9fafb` 内容底、蓝色 el-menu 选中态。

- [ ] **Step 1: 横幅渐变回收为品牌青/墨绿**

替换 `gradients` 数组（约 105-111 行）为 EliteAcademy 系深色变体（保留每学科差异，但统一调性）：
```js
const gradients = [
  'linear-gradient(135deg, #19685F 0%, #0B2422 100%)',
  'linear-gradient(135deg, #2A8074 0%, #103834 100%)',
  'linear-gradient(135deg, #14554E 0%, #0B2422 100%)',
  'linear-gradient(135deg, #1F6F5C 0%, #0E2F2B 100%)',
  'linear-gradient(135deg, #2A8074 0%, #123F39 100%)',
]
```

- [ ] **Step 2: 内容区/页底一体化 + 侧栏品牌化（样式）**

- `.subject-detail-view { background: #f9fafb }` → `background: var(--bg-page);`
- `.content-area { background: #f9fafb }` → `background: transparent;`
- `.sidebar { background: white; border-right: 1px solid #e5e7eb }` → `background: transparent; border-right: 1px solid var(--border-200);`
- el-menu 选中态：`.sidebar-menu .el-menu-item.is-active { background:#eff6ff; color:#2563eb }` → `background: var(--primary-100); color: var(--primary-700);`；`:hover{background:#f3f4f6}`→`var(--primary-50)`。
- 横幅内 `.stat-card`（毛玻璃）保留，仅确保在深青底上对比 OK（无需改）。

- [ ] **Step 3: 构建 + 视觉校验**

Run: `cd frontend && npm run build` → Expected: 退出码 0。
playwright：访问 `/subjects/<id>`，确认横幅为品牌深青、侧栏透明带右侧横线、选中项青色、内容区与页面一体。

- [ ] **Step 4: 提交**

```bash
git add frontend/src/views/subject/SubjectDetailView.vue
git commit -m "feat(ui): 学科详情外壳去卡片+品牌化(横幅/侧栏/内容区)"
```

---

## Task 7: ResourceDetailView 去卡片 + 全量品牌回收（单页最大）

**Files:**
- Modify: `frontend/src/views/resource/ResourceDetailView.vue`

2× `<el-card shadow="hover">` + 整页 off-brand（靛蓝/绿/琥珀/灰）。

- [ ] **Step 1: el-card 去卡片（:deep 覆盖）**

在 `<style scoped>` 顶部新增（参照 ImportUploadView 既有写法）：
```css
.resource-detail :deep(.el-card) {
  border: none; box-shadow: none; background: transparent; border-radius: 0;
}
.resource-detail :deep(.el-card__header) {
  padding: 0 0 16px; border-bottom: 1px solid var(--border-200);
}
.resource-detail :deep(.el-card__body) { padding: 24px 0 0; }
.header-card, .blocks-card { margin-bottom: 44px; }
```
并把 `.header-card :deep(.el-card__body){padding:32px}`（235 行）改为 `padding: 24px 0 0;`（覆盖默认）。页底 `.resource-detail { background:#F9FAFB }`→`background: var(--bg-page)`。

- [ ] **Step 2: 配色回收（按映射表逐项替换）**

- `.title{color:#1F2937}`→`var(--text-900)`，并加 `font-family: var(--font-display);`
- `.summary-box{background:#F3F4F6; border-left:4px solid #4F46E5}` → `background: var(--primary-50); border-left:4px solid var(--primary-600);`
- `.summary-title{color:#4F46E5}`→`var(--primary-700)`；`.summary-content{color:#4B5563}`→`var(--text-700)`。
- `.block-item{border:1px solid #E5E7EB}`→`var(--border-200)`；header `background:#FAFAFA`→`var(--primary-50)`；content `background:#FFFFFF`→`transparent`。
- `.block-title{color:#1F2937}`→`var(--text-900)`；`.page-tag{background:#EFF6FF!important;color:#3B82F6!important;border:1px solid #BFDBFE}`→`background:var(--primary-100)!important;color:var(--primary-700)!important;border-color:var(--primary-100)`。
- `.block-summary{background:#F9FAFB}`→`var(--primary-50)`；`.section-label{color:#374151}`→`var(--text-700)`；`.summary-text{color:#6B7280}`→`var(--text-500)`。
- `.key-point-dot{background:#10B981}`→`var(--primary-500)`；`.key-point-text{color:#1F2937}`→`var(--text-900)`。
- 示例框：`.example-item{background:#FEF3C7;border-left:3px solid #F59E0B}`→`background:var(--accent-100);border-left:3px solid var(--accent-500);`；`.example-arrow{color:#F59E0B}`→`var(--accent-500)`；`.example-text{color:#92400E}`→`#7A5618`。

- [ ] **Step 3: 构建 + 视觉校验**

Run: `cd frontend && npm run build` → Expected: 退出码 0。
playwright：访问某资源详情 `/subjects/<id>/resources/<rid>`，确认无浮卡（顶部信息/知识板块以横线分区）、全页青金配色、折叠面板正常。

- [ ] **Step 4: 提交**

```bash
git add frontend/src/views/resource/ResourceDetailView.vue
git commit -m "feat(ui): 资源详情去卡片+全量品牌色回收"
```

---

## Task 8: LandingView 去卡片（保留营销视觉）

**Files:**
- Modify: `frontend/src/views/LandingView.vue`

保留 hero、`.featured-card`（深色大图卡）、`.bottom-cta`、`.chain` 视觉；只处理廉价白卡 `.advantage-item` 与过重的 `.chain-circle` 阴影。

- [ ] **Step 1: 优势区白卡 → 横线分区开放布局**

`.advantage-item`（474-480 行）：
```css
.advantage-item {
  padding: 28px 28px 28px 0;
  background: transparent;
  border: none;
  border-radius: 0;
  box-shadow: none;
  border-top: 2px solid var(--primary-600);
}
```
（以顶部 2px 主色短线替代卡片描边，三栏并排形成"横线起笔"的栏目感；保留 `.advantage-icon` 圆形青底。）

- [ ] **Step 2: chain-circle 阴影减弱**

`.chain-circle { box-shadow: var(--shadow-card) }` → `box-shadow: none;` 保留 `border:1px solid var(--border-200)`；`.chain-node:hover .chain-circle{box-shadow:var(--shadow-lift)}` → 改为 `border-color: var(--primary-600);`（去抬升阴影）。

- [ ] **Step 3: 构建 + 视觉校验**

Run: `cd frontend && npm run build` → Expected: 退出码 0。
playwright：访问 `/`，确认 hero/精选大图/底部 CTA 视觉张力保留，优势区不再是白色浮卡而是顶部主色线栏目，整体不廉价。

- [ ] **Step 4: 提交**

```bash
git add frontend/src/views/LandingView.vue
git commit -m "feat(ui): 落地页优势区去卡片(保留营销视觉)"
```

---

## Task 9: ImportPreviewView 收尾（block-card 栅格扁平化）

**Files:**
- Modify: `frontend/src/views/import/ImportPreviewView.vue`

仅剩 `block-card`（学习资源板块预览栅格，第 151 行）。栅格用"瓦片扁平化"配方。

- [ ] **Step 1: 定位并改 .block-card 样式**

先 `grep -n "\.block-card" frontend/src/views/import/ImportPreviewView.vue` 找到其样式块，替换为：
```css
.block-card {
  border: 1px solid var(--border-200) !important;
  border-radius: var(--radius-md) !important;
  box-shadow: none !important;
  background: transparent;
}
.block-card :deep(.el-card__header) { border-bottom: 1px solid var(--border-200); }
```
（去阴影、去强填充，仅留 1px 描边瓦片；其余 block-card-* 文字若有 off-brand 灰，按映射表顺手回收。）

- [ ] **Step 2: 构建 + 视觉校验**

Run: `cd frontend && npm run build` → Expected: 退出码 0。
playwright：若有可预览的导入任务则访问 `/import/<taskId>/preview` 截图；否则确认构建通过 + 代码无残留 `shadow="hover"` 视觉（该属性可保留，样式已覆盖阴影）。

- [ ] **Step 3: 提交**

```bash
git add frontend/src/views/import/ImportPreviewView.vue
git commit -m "feat(ui): 导入预览板块栅格扁平化去卡片"
```

---

## Task 10: ImportUploadView / RegisterView 核对（预计 0 改动）

**Files:**
- Verify: `frontend/src/views/import/ImportUploadView.vue`（已 `:deep(.el-card)` 去卡片）
- Verify: `frontend/src/views/auth/RegisterView.vue`（分栏认证页，无卡片）

- [ ] **Step 1: 视觉核对**

playwright：访问 `/import/upload` 与 `/register`。
- ImportUpload：确认表单无卡片边框、header 下有横线。若 `.task-info{background:#f5f7fa}` 灰块突兀，改 `background: var(--primary-50); border-radius: var(--radius-sm)`；`.type-hint{color:#909399}`→`var(--text-500)`。
- Register：与 `/login` 并排对照，确认左深色品牌面板 + 右表单一致；无需去卡片。

- [ ] **Step 2: 仅在有改动时提交**

```bash
git add -A frontend/src/views/import/ImportUploadView.vue frontend/src/views/auth/RegisterView.vue
git commit -m "polish(ui): 导入上传页灰块回收品牌色" || echo "无改动，跳过"
```

---

## Task 11: 全站验收 + 收尾

- [ ] **Step 1: 构建终检**

Run: `cd frontend && npm run build`
Expected: 退出码 0；`vue-tsc` 无类型错误；无 chunk 体积致命告警。

- [ ] **Step 2: playwright 全量横扫**

登录后依次截图：`/`、`/study/dashboard`、`/subjects`、`/subjects/<id>`、`/subjects/<id>/resources`、`/subjects/<id>/resources/<rid>`、`/subjects/<id>/questions`、`/import/upload`、`/register`。逐页核对：无浮白卡、横线分区、青金配色统一、与已完成页（`/bank`、`/study/favorites`）观感一致。发现不一致回到对应 Task 修正。

- [ ] **Step 3: 残留扫描**

Run: `cd frontend && grep -rn "shadow-card\|radius-lg.*surface\|#4F46E5\|#667eea\|#2563eb\|background: white" src/views/{subject,resource,study/DashboardView.vue,LandingView.vue,import}`（admin 与已完成页除外）
Expected: 纳入范围内无遗留卡片阴影 / off-brand 强调色 / `background: white` 白卡。

- [ ] **Step 4: 收尾**

确认全部提交；如需合并见 `superpowers:finishing-a-development-branch`。

---

## Self-Review（plan vs spec）

- **Spec §2 纳入清单覆盖：** Dashboard→T2/T3；Subject 4 占位→T4；SubjectResources→T5；SubjectDetail→T6；ResourceDetail→T7；Landing→T8；ImportPreview→T9；ImportUpload/Register→T10；StatCard/AppCard→T3。✅ 全覆盖。
- **Spec §3 共享层：** T1 落地 `.ea-section/.ea-section-head/.ea-row-list/.ea-stat-strip`。✅
- **Spec §4 视觉语言：** 分区标题(overline+display 标题+横线)、统计条、行列表横线、hover 弱化均在 T1 + 各任务体现。✅
- **Spec §5 落地页保留营销：** T8 明确保留 hero/featured/cta，仅去廉价白卡。✅
- **Spec §6 组件删除：** T3 删 StatCard/AppCard（已确认 0 引用）。✅
- **Spec §7 验收：** 后端已起、前端 dev、playwright 逐页 + `npm run build`，贯穿各任务 + T11。✅
- **占位符扫描：** 无 TODO/TBD；所有改动给出具体选择器与 before→after 或映射表。✅
- **命名一致性：** `.ea-section-head__label/__title/__sub/__action`、`.ea-stat-strip__item/__label/__value/__sub`、`.dash-block` 在引用处一致。✅
- **超范围保护：** admin/* 与已完成 9 页未列入任何任务。✅
