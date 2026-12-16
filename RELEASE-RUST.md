# OMS Android 发布包

## 正式安装包 0.3.2

默认构建为 OMS 正式包，versionCode 13，包名 `dev.ddgrcf.sidekick`。实验版必须显式传入 `-PomsOfficial=false`。使用 JDK 21、Android SDK 37 和一个 Gradle worker。正式版与 0.3.1 证书相同。

工具详情按用户操作展开，执行中、完成或新调用到来都不自动打开。会话详情可展示套餐、剩余额度和上下文。窗口未知时显示 token 数。仅凭模型名无法判断上下文是否到达，恢复时按原有上限补查。跨设备更新需要同步更新 Rust Bridge。

## 正式安装包 0.3.1

正式版 versionCode 12，沿用旧签名。覆盖升级保留原登录。指定 OMS_HANDOFF_SHA256 时只匹配已配对工作站和本地 Codex 会话组成的摘要，首次启动尝试恢复一次。未匹配时从历史进入。服务端全量替换，0.3.0 也走 Rust，入口不按标记分流。
## 正式安装包 0.3.0

使用 JDK 21、Android SDK 37 和单工作线程，显式添加 Gradle 参数 `-PomsOfficial=true` 构建 `:app:assembleRelease`。正式版使用原 OMS 包名 `dev.ddgrcf.sidekick`、原签名、回调协议 `sidekick` 和 versionCode 11。凭据由构建机私有配置提供，缺失时停止。0.3.0 默认构建为 Lab。两种构建共用输出目录，分发前必须对照已发布 APK，核对签名证书、实际包名、版本号和应用名。

从 Go 0.2.2 的 Room 4 升级到 Room 5 时，原地增加 messages.messageId，已有行使用空字符串。运行 `:core:store:testDebugUnitTest --tests '*DatabaseTest'` 覆盖迁移。缺少迁移路径时禁止自动删表。

**发包与切换分开进行。** 安装正式版会替换原 OMS 客户端。当前登录仍指向 Rust 试运行入口，已有登录状态保留原地址。数据库升级不负责切换 Relay、授权新设备或接管活跃 Codex 线程。接管完成前只下载，保留原客户端和服务。禁止向旧协议服务发送 V3 作为探测手段。

## OMS Rust Lab 发布包

从 0.2.3-rust-v3 起，OMS Rust Lab 的发布包固定使用 dev.ddgrcf.sidekick.rustlab，调试包附加 .debug。最低 Android 8.0，支持 arm64-v8a。沿用 0.2.2 的 OMS Rust Release 签名。原版和两个旧实验包均可保留。新安装的 Lab 独立保存数据，需使用新连接码登录。

发布密钥文件 oms-rust-release.keystore 和 signing.properties 保存在当前 Android 工作树根目录，权限为 0600，均由 Git 忽略。密钥别名为 oms-rust，PKCS12 的密码来自 storePassword。删除工作树前将两者安全备份到私有密钥存储。后续升级沿用同一密钥，递增 versionCode。禁止把密钥及口令文件放入仓库、附件或安装包。

使用 JDK 21 和 Android SDK 37，在受限内存环境串行执行构建。验收时用 apksigner verify --verbose --print-certs 检查证书指纹及 v2、v3 签名，用 aapt2 dump badging 核对包名、版本、架构和不可调试状态。安装包位于 app/build/outputs/apk/release/。

实验 Relay 使用限定地址的 TLS 证书。服务器更换证书时同步更新 res/raw/oms_lab.crt 并重新打包。登录页的离线预览可以独立使用。连接工作区需要在实验主机获取一次性连接码。

## 公网实验版 0.2.4

此版可覆盖 0.2.3，登录默认使用专用公网入口，应用仅在该 IP 下信任 oms_public.crt。手机可用流量登录。旧局域网码不能在这里使用。证书到期日为 2027-03-16，轮换时服务端和 App 须同步更新。直接连接公网不依赖 Android 17 局域网权限。

公网服务器单独运行 oms-lab-relay 和 oms-lab-tls，独立 Docker 网络 oms-lab-net，仅发布 18443/TCP。独立 Caddy 容器关闭管理接口。私有登记与开发接口走受限的 Unix 套接字，未向互联网发布。主机上 /var/lib/oms-rust-lab 保存实验服务配置和状态，禁止复制数据库、证书私钥和身份文件到仓库。

工作站上 oms-lab-tunnel 用户服务通过 SSH 连接两个私有套接字，oms-lab-link-v2 负责本地转发，oms-lab-bridge 运行 Rust 和 Pi。oms-lab-login 发放一次性连接码。首次使用在工作站执行 `docker exec oms-lab-login cat /run/oms/code`。码只可用于一台设备，最长有效 24 小时。成功登记后容器退出，必要时只启动该登录容器。旧版 oms-rust-* 环境独立保留。

此环境为临时联调。工作站必须在线，隧道以临时用户服务运行，目录位于 /tmp，重启后不可依赖。Bridge 令牌有效期 7 天，未实现自动续期。公网 Relay 使用独立数据，未导入旧版聊天。后续部署前须补足凭据刷新和持久化。

## 公网实验版 0.2.5

基线 7c5c9d5 加已有 V3 实验改动。沿用 dev.ddgrcf.sidekick.rustlab 和实验签名，versionCode 7。进入会话时先登记实时订阅，并行校验历史。首次接收的正序号建立基线，后续断档仍拉取记录。正文或思考首段立即更新，其余增量只等待 40 毫秒窗口的剩余时间。

预览期间点击打开会复用同一下载。每个媒体任务在主线程按身份处理进度，过期任务不能清除重试状态。对单个文件限制进度更新频率，保留最终进度。文档卡片自动获取不与正在保存的任务重复启动，下载按钮显示进度，点按可预览的小文档后就绪自动打开。

在正式安装前，检查同签名覆盖安装、冷进入和热进入的首屏耗时，分别验证重连后首段回复、连续发送、附件取消后立即重试、下载时打开 SVG 和切换会话。手机真机和公网端到端耗时待测。

## 公网实验版 0.2.6

打开历史、工作站续接及从 Neovim 返回时，先请求 attach_existing。仅在该请求返回 ERROR_CODE_NOT_FOUND 时以 native 携带相同的工作站、工具、工作目录和非空会话 ID 恢复。超时、权限问题、多实例冲突均不触发新启动。相同会话的操作串行执行，后续请求重新检查活跃实例。显式切换运行模式和新建终端保持各自的协议语义。

## 公网实验版 0.2.7

修复视频窗口首次创建和缓存路径变化时提前停止播放器。播放器按媒体、实际地址和重试次数管理，退出窗口时释放。将下载进度、播放器准备和失败分开显示，准备超过 15 秒提供重试。沿用 0.2.6 签名，versionCode 9。验收覆盖本地视频、远端缓存、下载失败重试、损坏视频、关闭后重新打开和断点续播。

## 实验版 0.2.8

versionCode 10。历史确实恢复后提示“会话已恢复”，直接挂接在线实例保持安静。新会话先显示已连接，历史仍在后台同步。Codex 回答按问题编号显示在原始提问位置，历史卡片不会把选项重发成普通消息。Pi 终端回切使用来源终端标识和 Bridge 实际状态，需支持 pi_terminal_return_v1 的新版 Bridge。既有终端需要由新版 Bridge 启动才能报告状态。
