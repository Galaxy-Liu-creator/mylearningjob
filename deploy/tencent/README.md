# 腾讯云单机部署

适用于当前 4 GB 内存服务器，通过 `ssh tencent` 管理。部署使用提交快照，运行配置保存在服务器 `/home/ubuntu/learning-deploy/.env`，文件权限 `0600`。凭据不进入 Git、镜像或构建上下文。

## 首次部署

1. 保留服务器现有 Docker 镜像源；用实际 `docker pull` 验证可用性。
2. 将提交快照解压到 `/home/ubuntu/learning-deploy/releases/COMMIT_SHA`。
3. 为公网 IP 签发 Certbot `shortlived` 证书，名称 `learning-ip`。证书目录为 `/home/ubuntu/learning-deploy/certificates`，HTTP 验证目录为 `acme-webroot`。
4. 如需沿用已有 AI 配置，通过 SSH 将仅含 `AI_BASE_URL`、`AI_MODEL`、`AI_API_KEY` 的 JSON 安全送入服务器 `.ai-config.json`，权限 `0600`；初始化后该临时文件会删除。不要复制本地数据库凭据。
5. 在快照内执行 `bash deploy/tencent/deploy.sh COMMIT_SHA PUBLIC_IP`。脚本依次构建、初始化持久化服务、创建一次性管理员、关闭引导开关并启动证书续期计时器。

后端构建包含 38 项 AI 协议及相关单元回归。前端继续使用既有类型检查与生产构建。Gradle、Maven、npm 和运行镜像 apt 下载使用镜像站；Docker 沿用服务器现有配置。

## 运行方式

- 前端公开 80/443，HTTP 自动跳转 HTTPS；IP 证书由 `learning-certificate.timer` 每日检查两次并自动重载 Nginx。
- 腾讯云安全组/防火墙需放行入站 TCP 80/443。脚本末尾通过本机回环地址校验 HTTPS 服务及公网 IP 证书，外部访问需再从公网验收。
- 后端使用 `prod`；MySQL、Redis、ClamAV 和后端没有宿主机公网映射。只有 Nginx 的固定内部 IP 被信任为代理。
- 数据库、Redis、上传文件和病毒库各使用独立持久化卷，容器配置重启策略和日志轮转。
- 文件扫描保持必需，文件清理保持 dry-run；无历史数据清理或新迁移脚本。
- 邮件暂未接入；保留正式 SMTP 发送器，未配置凭据时发码会明确失败。补接时填写服务器 `.env` 的 `MAIL_USERNAME` 和 `MAIL_AUTH_CODE` 后重建后端。
- 一次性管理员信息在服务器 `initial-admin.txt`，权限 `0600`；首次登录强制改密。部署完成后 `.env` 不再保留引导密码。

## 查看状态与更新

```bash
cd /home/ubuntu/learning-deploy
docker compose --env-file .env -f current/deploy/tencent/compose.yml ps
docker compose --env-file .env -f current/deploy/tencent/compose.yml logs --tail=100 backend
systemctl status learning-certificate.timer
```

更新时使用新的提交目录运行同一部署脚本，保留 `.env`、证书和数据卷。回滚时先核对 schema 兼容性，再从前一提交目录运行脚本；不删除数据卷，不执行 `down -v`。

当前环境是新服务器的首次部署。历史审查中的生产数据清理、V15 与其他外部门禁继续以原审查记录为准；本次部署不关闭这些工作项。

技术依据：[腾讯云镜像加速](https://cloud.tencent.com/document/product/213/8623)、[Let's Encrypt IP 证书与 Certbot](https://letsencrypt.org/2026/03/11/shorter-certs-certbot)。
