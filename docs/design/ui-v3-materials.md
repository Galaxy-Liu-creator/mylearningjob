# V3 卡片对齐与玻璃高光补正

2026-10-31。用户要求修正个人资料卡片高度，并补齐设计稿中的高亮与毛玻璃。前端 `b9d0439f604be1694f797228cadbc814c0897ff1` 已同步 [线上版本](https://150.158.179.219/settings/profile)。

## ① 用户体验

- “基本资料”与右侧两张卡片共用网格行并自动拉伸；原差值约 50.9px。表单跟随高度分配简介区域，按钮留在卡片底部；展开账号信息、调整简介框后继续对齐。较窄的桌面布局自然堆叠。
- 公共顶栏与侧栏加入半透明玻璃、亮边和玉色环境光；资料、学习统计、学科卡片、资源概览、随机练习配置复用玻璃表面。题目、正文、输入框与表格保留实色阅读区。
- 选中菜单与标签突出玉色高亮；主按钮在悬停时扫过一次光泽。玻璃卡片随鼠标出现局部柔光及细亮边，键盘聚焦保留静态高亮。
- 修正资料页原有夜间遮罩的 Vue scoped 选择器，山景遮罩和身份文字现作用于指定元素。

## ② 开发体验

新增 [workspace-materials.css](../../frontend/src/styles/workspace-materials.css) 与 [useSurfaceLight.ts](../../frontend/src/composables/useSurfaceLight.ts)，由共享工作区加载。共 8 个前端文件，无新增依赖、接口或后端变更。

一个工作区复用一组指针监听，只更新当前卡片，按动画帧合并；边界缓存随滚动和尺寸变化失效，坐标按缩放校准。没有持续动画循环，离开、切到后台、偏好变化与卸载均清理状态。减少动态效果时关闭指针追踪与按钮扫光；减少透明偏好、不支持 backdrop-filter 或强制颜色环境使用相应静态表面。

已查阅 [Inspira UI GitHub](https://github.com/unovue/inspira-ui) 及 MIT 许可，并参考 [Card Spotlight](https://v1.inspira-ui.com/components/cards/card-spotlight)、[Glare Card](https://v1.inspira-ui.com/components/cards/glare-card)、[Glow Border](https://v1.inspira-ui.com/components/special-effects/glow-border) 的光照处理思路，使用项目现有 Vue/CSS 实现。Page Flows 访问返回 403，未作为已查看的设计证据。

## ③ AI Agent 使用体验与验证

[验收目录](../../.impeccable/review/v3-materials/) 保存改动前基线、范围、原始检查、截图及 [汇总](../../.impeccable/review/v3-materials/verification.json)。`glass-surface` 明确材质边界，`data-light-active` 仅描述当前交互状态，原表单标签、测试标识和业务流程保留。

| 检查 | 结果 |
| --- | --- |
| 单元测试、类型与构建 | 16 文件 112 项测试通过；本机及云端 `vue-tsc --noEmit && vite build` 通过 |
| 页面与主题 | 32 状态双主题，320 项窗口布局检查、64 组 axe 完成；1024×768、1440×900、1920×1080、1024×600、720×450 有效布局 |
| 定向复核 | 46 项通过，包含资料等高、展开、简介框调整、取消／保存、125% 缩放、高光、键盘、减少动态效果及卸载；两组 axe 零违规 |
| 指针更新 | Chrome 实测连续 90 次移动为 0 次布局，原始性能指标保存在检查 JSON |
| 设计与增量质量 | 一次 Impeccable 检测零发现；差异空白检查通过。未配置 lint、独立 typecheck 及可映射局部测试的自动项记录为跳过，完整类型／测试已显式运行 |
| 上线 | 187/187 项公网检查通过，含 146 个产物摘要、新材质与高光代码、HTTPS、入口及匿名权限边界；五服务 healthy |

首轮两项指针断言发生在测试切换减少动态效果尚未稳定时；复核等待媒体偏好生效后通过。夜间遮罩由截图复核发现并修正，原始记录保留。构建仍有现有依赖 PURE 注释与大分包提示。

仅替换前端，后端、数据服务与全部挂载保持一致；运行配置只更新发布标签。保留 `7b48d3c11a86c0645d04b80b8fa3ab534888c6c0` 前端供回滚，具体镜像、源码摘要及运行前后对照见 [部署回执](../../.impeccable/review/v3-materials/deploy/deployment-receipt.json)。
