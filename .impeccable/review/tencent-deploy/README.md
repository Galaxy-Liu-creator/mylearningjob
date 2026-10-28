# 腾讯云部署验收

日期：2026-10-28（Asia/Taipei）。网址：https://150.158.179.219。

运行提交 `c7c76f42961baa04a77b972d37e629ec7a3cc54e`；已推送 `origin/codex/w0-w05-docker-test-baseline`。本目录只保存脱敏报告和公开页面截图。

| 材料 | 验证内容与结果 |
| --- | --- |
| `deployment-receipt.json` | 服务器实际提交、源码快照摘要、前后端镜像标签、五个容器 healthy、证书计时器启用及服务执行成功 |
| `public-checks.json` | 本机通过公网访问，默认校验证书；HTTPS 页面、四个生产静态资源、真实 API、匿名访问保护、HTTP 跳转、IP 证书共 14/14 通过 |
| `runtime-checks.json` | 服务器回环访问并校验公网 IP 证书；管理员登录、强制改密、退出、生产配置、端口隔离、ClamAV 合成 EICAR 流等 28/28 通过 |
| `backend-tests-summary.json` | 从云端 Docker 构建阶段提取的 Gradle JUnit XML 汇总；38 项通过，失败/错误/跳过均为 0 |
| `certificate-renewal-check.txt` | Certbot `renew --dry-run` 完整输出；测试续期成功，未替换正式证书 |
| `homepage-public.jpg` | 实际公网首页；页面显示新库初始化的 4 个学科、0 题目、0 资源 |
| `login-public.jpg` | 实际公网登录页；浏览器控制台警告及错误列表为空 |

部署脚本最终执行成功，前端类型检查与生产构建通过；后端回归所在构建层在后续仅调整部署脚本的版本中复用。部署配置的 5 项标准库回归、Shell 语法与本次 diff 检查通过。

AI 验证实际执行服务器 `scripts/check-ai-connection.py --env-file /home/ubuntu/learning-deploy/.env`，返回：`成功：Bearer 认证、Chat 流式生成和 [DONE] 结束帧均通过。` 本次验证产生一次最小 AI 调用，后续部署沿用配置，未重复调用。

管理员初始化密码保存在仓库外的受控凭据文件，首次登录由用户修改。邮件尚未配置；部署使用新数据库，未导入本地业务数据。
