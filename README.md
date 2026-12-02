# 工位小狗

馒头是一只陪你上班的小狗。它会守着工位，准点惦记饭碗，也会趁空打个盹。

## 安装与领养

打开 dist 中对应的安装包。Windows x64 安装后从开始菜单打开 Desk Pup。macOS Apple Silicon 打开磁盘映像，把 Desk Pup 拖进 Applications。Ubuntu/Debian x86-64 可运行 `sudo apt install ./dist/DeskPup-Linux-amd64.deb`，然后从应用菜单打开工位小狗。Windows 和 macOS 包为未签名开发版。Linux 桌面需要 X11 或 XWayland。

首次启动选中馒头，填写名字，再点击「领养这位伙伴」。每个系统用户有一个领养位。存档在 ~/.desk-pup/life.properties，每分钟及右键下班时保存。程序退出期间状态暂停。饱食、精力、心情、亲密度和累计上班时间会保留。

| 鼠标操作 | 小狗的反应 |
|---|---|
| 靠近、左右移动 | 歪头，视线跟随光标 |
| 点一下，或来回抚摸 | 眯眼、摇尾巴，积累亲密度 |
| 双击 | 追球，消耗精力 |
| 滚动滚轮 | 蹦跶 |
| 按住拖动 | 搬到新的工位 |
| 右键 | 投喂说明、天气、抛球、午休、听心里话、串门、调试或下班 |

拖入单个普通文件会将原文件移入系统回收站。成功后按文件大小对数增加饱食度，上限 120；高于 90 会逐渐影响心情。按本地日期统计成功投喂。当日喂过就不会翻找；累计运行满 24 小时未喂才可能翻找，每日最多一次。当天 3～5 次会主动追球、蹦跳，第 8 次起文件仍进回收站，狗狗会拒吃。该动画不读取回收站。每只狗的 UUID 随存档持久保存，旧档首次启动自动补齐。

启动问候依据系统本地时间。右键可开启 IP 城市定位（ipwho.is）和天气（Open-Meteo），开关随存档保存，每 20 分钟刷新，数据缺失或过期时跳过天气反应。

## 人格和扩展

默认离线运行。饥饿会让它守着碗，精力低时会午休，熟悉主人后摸头台词也会变化。小窗显示台词。可选模型通过环境变量接入，设置后重新启动应用。PUP_AI_URL 是完整的 chat completions 地址，PUP_AI_MODEL 是模型名，需要鉴权时设置 PUP_AI_KEY。程序每 90 秒或点「听听心里话」时发送宠物状态和性格，模型选择合法动作并写一句话。失败时继续本地行为。

开发者可复制 assets/dog.properties 到 ~/.desk-pup/packs/ 下，修改 id、名字、简介、性格、配色及台词。换行编码为 UTF-8，同组台词用 | 隔开。新的 id 会出现在首次领养选择器中。这一版共用狗的身体，新增骨架或鼠标动作可修改 src/Dog.java 和 src/Pup.java。开发时可用 `java -Ddesk.home=/tmp/desk-pup-demo -jar build/desk-pup.jar` 使用独立领养位。

## 串门和调试

两台设备分别右键开启局域网串门，允许 UDP 42734 组播。宠物每 20 秒向 239.192.72.34 问候，收到问候后摇尾回应。网络须支持组播。关闭串门即释放套接字。

右键「打开调试网页」会临时监听 127.0.0.1 的空闲端口并打开浏览器。网页展示状态、当前动作、台词、最近来访地址和模型状态。/state 提供 JSON。右键「关闭调试服务」或下班退出可释放端口。默认关闭。

## 构建

需要 Bash、JDK 17+、curl。运行 `scripts/build.sh` 编译，然后用 `java -jar build/desk-pup.jar` 启动。脚本将 Gson 及其元数据打入 jar。各安装包内含运行时。

- Linux x64 主机安装 JDK、dpkg，运行 `scripts/package.sh linux`。
- Linux 安装 NSIS、unzip 和 shasum，运行 `scripts/package.sh windows`，打包 Windows x64 Temurin JRE。
- macOS 上运行 `scripts/package.sh mac`，使用 hdiutil 生成 arm64 DMG。在 Linux 交叉构建时需 genisoimage 和 libdmg-hfsplus 的 dmg 命令。可用 GENISOIMAGE 和 DMG 指定工具路径。

运行时归档首次打包时下载并验证 SHA-256。安装产物位于 dist/。

饱食和精力足够时，伙伴会自行散步。鼠标静止且未与宠物互动约一分钟后，会巡视桌面目录，根据可见条目的增减发表感想；GNOME 上还会尝试检查系统输入空闲时间及图标位置。取不到坐标时在桌面边缘巡视。散步按当前显示器工作区约束，保留任务栏空间。

忙闲判断每五秒采样一次输入空闲时长和光标位移。Windows 使用 GetLastInputInfo，macOS 使用 CoreGraphics，Linux 优先使用 GNOME IdleMonitor，X11 可使用 xprintidle。系统信号不可用时退回光标活动。持续输入约十五秒后小狗会安静休息；约三十秒没有输入时，更愿意散步、跑步、玩球、健身、模拟游泳或摆弄迷你电脑。输入监测不记录键值或打开的应用。调试网页的 ownerActivity 字段显示当前判断。
