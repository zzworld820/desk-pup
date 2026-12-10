# 工位小狗 · 轻量中央服务器与云端联机规划

> 本文档整理了工位小狗（Desk Pup）可选中央服务器的定位、安全边界、客户端/服务端协议与演进计划。客户端接口与可视化窗口已在 `v0.1.27` 预埋就绪，服务端实现按本规划推进。

---

## 1. 设计原则

1. **完全可选，默认关闭**
   - 客户端默认处于「纯本地 + 局域网」模式（`cloudEnabled=false`），未开启时不发起任何云端请求。
   - 用户可随时在「云端联机 · 中央服务器设置」中开启、关闭或切换自建服务器地址。
   - 即使服务器离线或网络断开，单机互动、多宠换班与局域网直连仍可正常使用。
2. **零明文、投递即删（端到端加密）**
   - 信件正文与回执沿用客户端现有的 `MailCipher`（X25519 + AES-GCM）端到端加密。
   - 服务器**只保存信封元数据**（`letterId`、`senderId`、`recipientId`、`sentAt`、过期时间）与密文载荷，全程无法解密阅读信件正文。
   - 收件人拉取、解密验签并返回加密回执（ACK）后，**服务器立即物理删除该封信的密文**，不长期留档。
3. **账号与宠物解耦**
   - 服务器以**账号 ID（`accountId`）**与公钥为主键记录联系人与在线状态；
   - 账号下最多 3 只宠物轮班值守，换班或改名时仅刷新当前值班宠物的简图外观（`art`/`coat`/`cream`/`petName`），不影响好友关系与信件投递。
4. **通道透明可见**
   - 在「林间通讯录（附近的宠物）」中通过彩色标签明确标示每位伙伴的当前通信通道：
     - `局域网 + 云端`（双通道均可达）
     - `仅局域网`（同内网直连）
     - `仅云端`（跨网段/异地通过中央服务器可达）
     - `离线`（双方暂未直连在线，但开启云端时仍可离线寄信暂存）
5. **推送由服务器发，升级全看宠物本人**
   - 管理员在后台上传带 Ed25519 签名的 `.pup` 升级包后，服务器可向低版本在线宠物主动推送轻量化更新通知（仅元数据，不含大文件）。
   - 客户端**绝不强制重启**，仅提示版本信息与更新日志；用户点击「同意并升级」后才按需下载 `.pup`，并通过本地内置公钥验签后热替换升级（也可选择「暂不升级」）。

---

## 2. 发信路由、时间戳与容错策略

### 2.1 发送优先级
1. **本地局域网优先**：对方在局域网在线时，优先通过 `LanMail` TCP 直连投递，收到加密回执即标记「已送达（`DELIVERED`）」。
2. **本地不行 → 云端兜底**：若本地不可达且用户已开启云端联机：
   - 对方云端在线且立即返回加密回执 → 标记「已送达（`DELIVERED`）」；
   - 对方离线 → 服务器暂存密文，客户端标记「云端暂存（`CLOUD_QUEUED`）」，待对方上线签收后服务器删密文并转回执，客户端自动更新为「已送达」；
   - 云端也暂不可达 → 保留在本地「待发送（`WAITING`）」，后台继续轮询。
3. **云端未开 → 本地暂存**：保留在本地「待发送（`WAITING`）」，等对方局域网在线后自动补发。

### 2.2 独立逐封轮询与可撤回删除
- **精确时间戳**：每封信记录 `sentAt`（毫秒时间戳），发件箱与读信页均展示具体时间，待发队列按时间戳升序轮询。
- **不因首封阻塞后续**：每一封待发信件按时间戳独立尝试投递，单封信因网络抖动或异常失败时，不影响发件箱中后续其他信件的正常投递。
- **支持删除未发信**：尚未送达（`WAITING` / `CLOUD_QUEUED`）的信件，用户可在「木屋信箱」中随时点击「删除未发信」取消投递；若为 `CLOUD_QUEUED`，客户端同时调用接口通知服务器撤销暂存密文。

---

## 3. 中央服务器核心模块

### 3.1 宠物目录与在线状态
- 维护账号基本名片：`accountId`、`publicKey`、`petName`、`art`、`coat`、`cream`、`signature`、`appVersion`、`online`、`lastSeen`。
- 在线判定：支持 WebSocket 长连接实时在线判定，并兼容心跳超时判定（例如 45 秒无心跳视为离线）。
- 跨网加好友：支持通过对方完整 `accountId` 查询名片并发送/接受好友申请。

### 3.2 加密离线邮局（阅后即焚）
- 接收客户端加密后的信件载荷，校验大小上限（建议单封 ≤ 64 KB）与单收件人队列上限（建议 ≤ 50 封）。
- 设置兜底过期时间（TTL，例如 14 天），定期清理长期无人领取的过期密文。
- 收到收件人合法 ACK 后，立刻删除密文并将加密回执暂存/转发给发件人（发件人拉取回执后同样删除回执记录）。

### 3.3 主动版本推送与分发
- 管理后台上传 `.pup` 文件时，服务端自动解析头部版本号（`APP <version>`）与文件 SHA-256。
- 在线宠物通过 WebSocket 或同步接口收到 `UpdateNotice`（`version`、`label`、`changelog`、`downloadUrl`、`sha256`）。
- 只有用户点击「同意并升级」时，客户端才请求 `downloadUrl` 下载完整 `.pup`（大并发场景下 `downloadUrl` 可直接指向对象存储或 GitHub Release，减轻服务器带宽压力）。

### 3.4 内嵌轻量 Web 管理页（`/admin`）
- 单进程内嵌静态页面 + 管理员密码/Token 登录保护，无需独立部署前端。
- 页面包含三个视图：
  1. **宠物在线总览**：所有注册账号列表（当前值班宠物名字/品种、账号短 ID、签名、在线绿点/最后在线时间、客户端版本）。
  2. **离线邮局监控**：仅展示待投递队列总数、各账号排队数量与过期统计，**不展示任何密文或正文**。
  3. **版本发布与推送**：查看当前最新版本、上传新 `.pup`、填写更新说明、一键向在线低版本宠物推送提醒。

---

## 4. 客户端已预埋的接口契约（`/api/v1`）

对应客户端实现见 `src/CloudClient.java` 与 `src/CloudService.java`：

| 方法与路径 | 用途 |
|---|---|
| `GET /api/v1/health` | 健康检查（客户端「测试连接」按钮调用） |
| `POST /api/v1/accounts/heartbeat` | 上报/刷新当前账号名片、值班宠物外观、签名与版本号 |
| `GET /api/v1/accounts/{uuid}` | 按账号 ID 查询远端宠物名片与公钥（用于云端加好友/获取加密公钥） |
| `GET /api/v1/accounts?q=` | 搜索云端公开目录 |
| `POST /api/v1/friends/action` | 发送云端好友申请（`request`）或接受申请（`accepted`） |
| `POST /api/v1/mail/relay` | 投递端到端加密信件；返回 `DELIVERED_DIRECT` / `STORED_OFFLINE` / `UNAVAILABLE` |
| `DELETE /api/v1/mail/{letterId}?sender={uuid}` | 撤销尚未被对方签收的云端暂存信件 |
| `POST /api/v1/mail/{letterId}/ack` | 收件人提交加密回执，触发服务器立即删除密文并转交回执给发件人 |
| `GET /api/v1/sync?account={uuid}&appVersion={ver}` | 拉取好友在线状态、待收加密信件、加密回执、好友事件与最新 `UpdateNotice` |
| `GET /api/v1/updates/{version}.pup` | 用户同意升级后按需下载签名 `.pup` 更新包 |

> 后续进入服务端开发时，将在此基础上补齐 **WebSocket 实时通道**（`/api/v1/ws`）与**私钥 Challenge-Response 鉴权**（服务器下发随机 `nonce`，客户端用本地私钥签名验证身份，防止冒充账号 ID）。

---

## 5. 数据存储与技术选型建议

### 建议数据表（SQLite）
- `accounts(account_id PRIMARY KEY, public_key, pet_name, art, coat, cream, signature, app_version, last_seen, online)`
- `friend_events(id PRIMARY KEY, from_id, to_id, action, created_at)`
- `mail_queue(letter_id PRIMARY KEY, sender_id, recipient_id, sent_at, ciphertext, expires_at)` — 签收或撤销后立即 `DELETE`
- `receipt_queue(letter_id PRIMARY KEY, sender_id, recipient_id, encrypted_receipt, created_at)` — 发件人拉取后立即 `DELETE`
- `releases(version PRIMARY KEY, label, changelog, file_path, sha256, published_at)`

### 服务端技术栈对比
- **推荐方案 A：Go + SQLite**
  - 编译为单一可执行文件，内存占用约 15–30 MB，最低配云服务器或家用 NAS 均可长期稳定运行；原生支持 HTTP/WebSocket 与 `embed` 内嵌 Web 管理页。
- **备选方案 B：Java（JDK 17/21）+ SQLite**
  - 与客户端同语言，可直接复用 `.pup` 头部解析代码，内存占用约 80–120 MB。

---

## 6. 分阶段落地计划

1. **阶段 1（已完成，v0.1.27）**：客户端 `CloudClient` / `CloudService` 接口、默认关闭开关、「云端联机设置」弹窗、通道标识、写信人名+签名选择、信件时间戳、未发信删除、逐封独立轮询。
2. **阶段 2**：搭建独立轻量服务端（`server/` 目录），实现 `/api/v1/*` 接口、SQLite 持久化、投递即删与内嵌 `/admin` Web 管理页。
3. **阶段 3**：补充私钥 Challenge-Response 身份认证、WebSocket 实时推送通道（秒级收信与在线版本推送）与部署脚本（Docker / systemd）。
