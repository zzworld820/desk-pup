# 工位小狗 · 轻量中央服务器（Desk Pup Relay Server）

本目录实现了 [docs/cloud-relay-plan.md](../docs/cloud-relay-plan.md) 规划的可选中央服务器，面向 `v0.1.27+` 客户端开箱即用，同时内置安全加固与内嵌 Web 管理台。

## 核心能力

1. **完全兼容 `/api/v1/*` 客户端协议**：健康检查、心跳名片上报、目录搜索、跨网好友申请/通过、E2E 加密离线寄信、撤回未签收信件、签收焚毁、同步拉取、签名 `.pup` 更新包按需下载。
2. **零明文、投递即删（SQLite WAL）**：仅存信封元数据与密文载荷；收件人提交加密回执后在单个事务内物理删除密文；默认 14 天 TTL 自动清理。
3. **TOFU 公钥锁定**：每个 `account_id` 首次上报绑定 `public_key`，拒绝任何静默公钥覆盖（返回 `HTTP 409`）。
4. **X25519 Challenge-Response 身份鉴权**：支持 `compat`（默认兼容已发版的 `v0.1.27`，带 Token 时强制校验）与 `strict`（强制 Bearer Token）双模式。
5. **抗丢包回执投递**：支持 `ackReceipts` 显式确认删除，兼容旧客户端时保留 1 次重试容错窗口。
6. **防滥用与隐私控制**：IP + 账号双层频控、单封密文 64 KB 上限、单收件人队列 50 封上限、支持目录隐身（`discoverable`）与仅好友来信（`friendsOnlyMail`）。
7. **签名 `.pup` 推送分发**：上传时服务端直接用 `assets/release-key.der` 校验 Ed25519 签名、解析 `APP` 版本号、检查 JAR `Main-Class: Pup` 并计算 SHA-256。
8. **内嵌 `/admin` 管理台**：单文件内嵌无外部 CDN 依赖，提供宠物在线总览、无密文邮局监控、版本验签上传推送与安全审计日志。

## 构建与部署

```bash
# 1. 编译打包
server/build.sh

# 2. 运行端到端测试（使用真实客户端 HttpCloudClient + MailCipher）
server/test.sh

# 3. 安装并启动 systemd 用户常驻服务（默认监听 0.0.0.0:42735）
server/deploy.sh
```

## 常用运维命令

```bash
# 查看运行状态与日志
systemctl --user status desk-pup-server.service
journalctl --user -u desk-pup-server.service -f

# 查看自动生成的管理员口令（首次启动生成于数据目录）
cat ~/.local/share/desk-pup-server/admin-token

# 常用环境变量
# DESK_PUP_HOST=0.0.0.0
# DESK_PUP_PORT=42735
# DESK_PUP_DATA_DIR=~/.local/share/desk-pup-server
# DESK_PUP_AUTH_MODE=compat|strict
# DESK_PUP_ADMIN_TOKEN=<自定义口令>
# DESK_PUP_ONLINE_WINDOW_SEC=45
# DESK_PUP_MAIL_TTL_DAYS=14
```
