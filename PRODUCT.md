# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

面向备考学生与专业领域自学者，以及维护学科资料与题库的教师或管理员。核心使用场景为桌面浏览器下的系统学习、题库练习、错题复盘与长期记忆巩固。

## Product Purpose

精英学院（EliteAcademy）是一个面向桌面端的结构化学习与题库训练平台，将学科讲义沉淀、智能题库出题、套题模考练习、错题归集与 SM-2 间隔复习串联为可持续积累的知识闭环。

## Positioning

区别于纯聊天问答或单一题库工具，平台围绕「学科」组织学习资源、AI 资料入库拆解（PDF/Word/TXT 抽取为知识板块或四类题型套题并经人工预览发布）、套题模考与随机练习、错题本与 SM-2 今日复习队列、带来源引用的 AI 学科助教，以及 366 天横向学习热力图与离线 HTML 学情评估报告。

## Operating Context

仅面向桌面端网页交付（重点适配 1024×768、1440×900、1920×1080 及较矮窗口和浏览器缩放，不做平板或手机端专项适配）。支持日间与夜间双主题，站内业务工作区统一使用 `PublicHeader`、`LearningWorkspace` 与 `AppSidebar`。

## Capabilities and Constraints

- 首页（`/`）定位为简洁克制的产品介绍入口：只展示最核心的产品要点、公开学科概览与清晰的注册/进入路径，不堆砌过多内容或繁杂后台组件。
- 首页公开数据仅依赖免登录的 `GET /api/subjects` 接口（读取启用学科的名称、简介、封面、`questionSetCount`、`questionCount`、`resourceCount`），严禁虚构用户规模或宣传性假数据。
- 支持用户名 / 已验证邮箱 / 已验证手机号登录，以及邮箱验证码和手机号滑块双方式注册。
- 题库覆盖单选、多选、判断、简答四类题型，支持整套练习、题型配比随机抽题、答题卡标记复查与断线暂存。
- 资料入库经 ClamAV 查杀、后台异步解析与版本化预览校对后发布入库。

## Brand Commitments

- 保留「精英学院 EliteAcademy」品牌名称、翡翠墨绿与玉石青为主色调（`#0B2422` / `#19685F` / `#3BAE9C`）、香槟金点缀（`#C99845`）、`Noto Serif SC` 衬线标题与 `Noto Sans SC` 正文字体。
- 按用户最新确认：首页不再强求保留原水彩画框插画（`learning-journey.png`），亦彻底取消左侧巨型标语大字与 AI 模板眉题；改为借鉴 Mintlify / Claude / Linear / Vercel / SuperDesign 的现代产品展示结构，以产品实景窗口、克制排版与真实学科封面体现高端学院与工具质感。

## Evidence on Hand

- 学科内置 SVG 封面：`frontend/public/subject-covers/computer-network.svg`、`mathematics.svg`、`computer-science.svg`、`english.svg`、`general-study.svg`。
- 公开实时字段：`SubjectVO` 中的学科数、套题数（`questionSetCount`）、题目数（`questionCount`）与学习资源数（`resourceCount`）。禁止捏造用户量、评分或未实现的功能。

## Product Principles

1. 首页克制精炼：作为产品介绍页只讲清核心要点与真实产品形态，保留呼吸感与阅读秩序，拒绝信息堆砌。
2. 以产品本身为主角：用清晰克制的居中叙事配合真实产品界面切片与建筑感网格，取代空洞宣传大字与静态水彩画框。
3. 视觉与结构统一：全页遵循同一水平内容基线与间距韵律，自然衔接站内 V3 玉石质感与学科封面。
4. 真实可信与桌面可读性：所有指标和能力对应真实实现，日夜主题对比度与各桌面视口对齐均无妥协。
