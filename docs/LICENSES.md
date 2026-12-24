# 许可证设计（#277）

2026-12-09 设计，本文包含第 1 步 Worker 的接口契约。App、购买凭证邮件和官网仍按下文顺序推进。决定来自 2026-12-08、12-09 与所有者的讨论，取舍和决定人记在 [MONETIZATION.md](MONETIZATION.md) 的“2026-12-09 #277 设计决定”。2026-12-18 所有者决定简化用户能看到的流程：只保留“购买”和“恢复购买”两个操作，购买凭证邮件自动发到付款邮箱，Google 登录暂缓，取舍见 MONETIZATION.md 的“2026-12-18 购买流程简化”（含同日第二轮复查的调整）。旧版预签名码见 [ACTIVATION_CODES.md](ACTIVATION_CODES.md)。本文只适用于 GitHub 版；Play 版不接受激活码，也没有 Google 登录。

## 目标与边界

- 一次性买断，不订阅。播放、曲库和链路不需要账号，也不联网。
- 激活时联网一次，换来一张绑定这次安装的永久许可证，之后离线使用，不需要续期。服务器停机或请求失败，已激活的安装不受影响。
- 复制激活码或许可证文件，不能让另一次安装直接获得授权。
- 不使用 IMEI、Android ID 或硬件指纹。
- 一直离线的安装收不到新的作废信息。服务端能保证的是：退款、拒付或作废后不再签发新的许可证；已激活的安装在收到作废名单后停用。对外不能写成“退款后所有设备立即失效”。
- 源码开放，任何人都可以改掉检查。安装绑定只提高在原版应用里共享授权的门槛。

## 整体流程

0. 开发前先在 Stripe 测试环境确认：Managed Payments 下付款通知和 Checkout Session 是否带买家邮箱（`customer_details.email`）和付款页语言（`locale`），以及付款完成后的跳转是否带回 `session_id`。
1. 用户打开官网购买页（GitHub 版高级功能页的“购买”也打开这一页）。页面说明价格、买断和激活次数（重装也计一次），并提示付款后停留在页面上，直到显示付款完成页，购买凭证也会发到付款邮箱。按钮经 `GET /v1/buy` 跳到 Stripe 付款页（Payment Link，数量固定为 1），付款页要求填写邮箱。
2. 付款成功后 Stripe 通知 Worker。Worker 核对商品和环境，建一条购买记录，生成这笔购买的激活码，并把购买凭证邮件发到付款邮箱（见“购买凭证邮件”）。
3. 付款完成页始终显示醒目的“在 Vesqen 中解锁”按钮（激活链接，App Link）；页面不自动跳转：Android 只把用户自己点开的 App Link 交给 App，脚本跳转会留在浏览器里，反而把付款完成页换成激活页（2026-12-19 网站预览时发现）。电脑上显示二维码，用手机相机扫描后打开 Vesqen。页面按邮件的实际状态说明（已发送、正在发送、发送失败、未发送）；发送失败或未发送时，直接展开激活码和复制按钮，其他情况下激活码折叠在“无法打开应用？”后面。Vesqen 不做应用内扫码，因为那需要相机权限，隐私政策写明不申请。
4. Vesqen 显示“确认解锁高级功能”，用户点一下，App 用激活码联网兑换。服务端签发绑定这次安装的许可证，签发成功才算一次激活；退款政策里的“未激活”指这笔购买还没有签发过许可证。
5. 之后 App 只在本机核对许可证，不再为授权联网。
6. 换手机或重装时，点购买凭证邮件里的链接，或在高级功能页的“恢复购买”中输入激活码。每次签发都算一次激活。这台安装已经用同一笔购买解锁时，打开链接只显示“此设备已解锁”。
7. 付款后既没有解锁、也没有收到邮件的，发邮件到 vesqen@sumirenokai.com，由所有者在 Stripe 后台找到订单后重发激活码。

## 购买记录

Worker 以 Stripe 的每笔付款为准，在 D1 里记一条购买记录。激活码、Google 账号和激活次数都挂在这条记录上。

- 只接受本部署配置的 Payment Link，并且 `livemode` 要与部署环境一致（#222）。按商品来源核对，不按金额核对，税费和折扣不影响结果。
- 一笔付款只建一条记录，重复或乱序的 Stripe 事件不会建第二条。
- 全额退款或拒付后，记录标为作废；退款通知先于付款通知到达时同样生效，沿用迁移 0004 的付款作废表。部分退款不作废。
- 保存：内部购买编号（随机）、Checkout Session 编号、PaymentIntent 编号、时间、状态、激活码指纹和代数，以及绑定的 Google 账号指纹（可选）。不保存邮箱、姓名、地址或 IP。

## 销售地区

所有者 2026-12-09 决定：2.0.0 首发不向欧盟、欧洲经济区和英国销售，原因见 MONETIZATION.md 的“2026-12-09 #277 设计决定”。Stripe Managed Payments 没有按国家限制购买的设置，所以在两处挡：

- **购买入口**：官网和 App 的购买按钮先经过 vesqen-api 的跳转地址。Worker 按 Cloudflare 判断的连接国家（`CF-IPCountry`）决定：名单内的转到官网“目前不在您所在的地区销售”的说明，其他的转到 Payment Link。国家信号没有、未知或是 Tor 时放行，交给下一步。Payment Link 的地址是公开的，这一步只挡正常访问。
- **付款通知兜底**：付款通知到达时，Worker 读取 Checkout Session 的账单国家和付款方式的发卡国，需要时向 Stripe 取回。任一在名单内，就全额退款并把这笔购买标为作废，不发激活码。判断结果不保存。
- **名单**：欧盟 27 国（AT BE BG CY CZ DE DK EE ES FI FR GR HR HU IE IT LT LU LV MT NL PL PT RO SE SI SK），有单独代码的欧盟地区（AX GF GP MQ RE YT MF），欧洲经济区的 IS LI NO，以及英国 GB。与 SkyLink 的名单一致，只在 Worker 里放一份，附单元测试。
- 只在购买时检查。已经激活的安装到这些地区使用不受影响，兑换和找回也不按国家拒绝。
- Stripe 受限密钥因此还需要读取 PaymentIntent 和付款方式、创建退款的权限。
- 待定：未开售地区（欧盟、英国，以及 Link 不支持的中国大陆等）的 GitHub 版用户试用结束后怎么处理；Vesqen 在其他地区收费后，欧盟境内的免费分发是否算《网络弹性法》所说的商业活动。

## 激活码

- 16 个字符，分 4 组，例如 `MPD7-YR0C-NMCS-WWM4`。字符集是 Crockford base32，不含 I、L、O、U。
- 前 14 个字符（70 位）由 Worker 用密钥 `CODE_KEY` 从内部购买编号和代数算出（HMAC-SHA256），这个密钥只保存在 Worker 里。后 2 个字符是校验位，取前 14 个字符的 SHA-256 的前 10 位，App 不联网就能发现大多数输错。
- 输入时可以直接粘贴，不分大小写，忽略空格和连字符，O 读作 0，I 和 L 读作 1。
- D1 只保存激活码的指纹（SHA-256），并设唯一约束。新算出的码与已有的码指纹相同时，代数加一重新生成，所以发出去的码不会重复。码在付款时生成，没有码池，不会用完。
- 成功页刷新、所有者帮买家找回时，Worker 按购买记录重新算出同一个码。
- 码泄露或买家要求换码时，所有者把代数加一，生成新码，旧码不能再激活新的安装。
- 一笔购买一个码。现有的 117 位预签名码没有正式公钥，也没有卖出过，直接停用，不做迁移；码池、离线签发账本和上传步骤一起删除。

安全余量：70 位约有 1.2×10^21 种组合。卖出 100 万个时，随便猜一次猜中的概率约 8×10^-16；每分钟猜 100 次、连续猜 10 年，猜中一个的概率约 5×10^-7。兑换接口另外限速。

## 安装密钥与许可证

- **安装密钥**：第一次兑换时，App 在 Android Keystore 里生成一把 EC P-256 密钥，私钥不能导出。卸载、清除数据或换手机后，这把密钥就不存在了。
- **兑换请求**：包含激活码或 Google 登录票据、安装公钥、请求时间，以及用安装私钥对这些内容的签名。服务端验证签名，确认请求方持有私钥。
- **许可证内容**：格式版本、签名密钥编号、产品（Pro 功能，含以后加入的）、购买编号、许可证编号（随机）、安装公钥的指纹、签发日期，以及 ECDSA P-256 签名。没有到期日。
- **App 的核对**：每次启动时核对签名和产品，核对许可证里的公钥指纹与本机 Keystore 中的密钥是否一致，再查购买编号和许可证编号是否在作废名单里。把许可证复制到另一次安装，指纹对不上，不会生效。
- **幂等**：同一笔购买、同一把安装密钥再次兑换，返回同一张许可证，不计次数。
- **替换（#194 B5）**：高级功能页随时可以输入另一个激活码。新许可证生效后替换旧的；兑换失败时保留旧的。
- App 在本机保存用户的激活码并在高级功能页显示，方便以后重装时使用。

## 激活次数

- 每笔购买在任意 365 天内最多激活 5 次。2026-12-18 曾改为 3 次，同日第二轮复查后所有者改回 5 次：重装、清除数据、刷机和换手机都要算一次（Vesqen 不读硬件标识，认不出同一台手机），3 次太容易用完。已激活的安装再次兑换不算，已经激活的安装也不受次数影响。
- 只有签发成功的许可证计数。还没签发的预留只在短时间内（例如 15 分钟）占用名额，防止并发请求超额；超时后不再计数，同一安装再试时重新检查名额。签名服务出错不会永久消耗次数。单张许可证作废后释放名额，同一安装密钥不能再次兑换这笔购买。
- 购买前在购买页和条款里说明这个限制。平时不显示剩余次数：激活成功时先说明已经解锁，剩余 1 次或 0 次时再补一句提示。次数用完时说明不需要重新购买，发邮件到 vesqen@sumirenokai.com 即可免费恢复，由所有者用管理脚本重置。管理脚本也要能按购买列出激活记录，退款前据此确认是否已经签发过许可证。
- 不提供“移除设备”。旧安装上的许可证离线后仍然有效，移除也收不回次数。

## Google 账号（暂缓）

2026-12-18 所有者决定 2.0.0 不上线 Google 登录。一次买断加上邮件里的激活码，已经能覆盖换手机和重装；Google 登录带来的绑定、解绑、多笔购买选择和 Google Cloud 设置，对 US$9.99 的买断来说负担过重，中国大陆和部分手机也用不了 Google。#506、#507 保留为草稿。下面是 2026-12-13 确认的设计，重新启用时先核对。

- 只在 App 里绑定。激活时可以选“同时绑定 Google 账号”，已激活的人也可以在高级功能页补绑。官网不加 Google 登录。
- 在浏览器标签页里登录，不引入 Google Play 服务的库，没有 Google 服务的手机也能用。Worker 直接对接 Google（网页类型的 OAuth 客户端），不用 Supabase。
- 只申请 `openid`。Worker 拿到的只有 Google 账号编号，用密钥 `SUBJECT_KEY` 算出指纹后保存，原始编号不保存。邮箱、姓名和头像既不申请也不保存。
- 登录结果以一次性票据交回 App（App 专用的回跳地址）。兑换票据时要带 App 发起登录时生成的 PKCE 校验值，别的应用截到票据也用不了。票据几分钟后失效，只能用一次。
- App 不保持登录状态，只在激活、恢复或查看购买时登录。
- 一笔购买只能绑一个 Google 账号，一个账号下可以有多笔购买。换绑要先解绑。
- 高级功能页可以解绑，解绑后服务端删除这条指纹，购买和激活码不受影响。用户也可以发邮件要求删除。

## 购买凭证邮件

2026-12-18 取代原来的“邮箱找回”页面：不再按邮箱向 Stripe 查询购买，不做找回页面，也不需要 Turnstile。

- 履约时（付款通知或成功页查询，以先到者为准）Worker 从 Checkout Session 读取买家邮箱（`customer_details.email`），用 Resend 发一封购买凭证邮件。每笔购买只自动发一次。邮箱只在发信时使用，不保存。
- 发送状态记在购买记录上：`sending`、`sent`、`failed`、`skipped`（读不到邮箱或到了额度上限），附时间和尝试次数。`sent` 只表示 Resend 已经接受，不代表已经送达，页面和文案都不能说“已收到”。
- 防止丢信和重复：
  - 用购买编号生成 Resend 的幂等键，网络超时后重试不会重复发信。
  - 停在 `sending` 超过一定时间（例如 10 分钟）的视为中断，可以重新处理。
  - 临时故障在每小时的定时任务里有限次重试（例如最多 3 次）。之后保持 `failed`，由所有者人工补发。
- `GET /v1/activation` 同时返回 `emailStatus`，付款完成页按它显示。
- 邮件语言按付款页的语言（Checkout Session 的 `locale`，或 `/v1/buy` 带上的页面语言），取不到时用英文。
- 内容层级：主题是“Vesqen 高级功能购买凭证”。正文先放“在 Vesqen 中解锁”按钮，再请用户保留这封邮件、说明换手机时用同一个按钮恢复；之后是“备用激活码”和手动输入的位置、每 365 天 5 次的说明、请勿分享，最后是“如需帮助，请直接回复此邮件”。
- 发件人显示为 Vesqen（`no-reply@vesqen.sumirenokai.com`），回复地址 vesqen@sumirenokai.com。不开打开追踪和链接点击追踪，激活链接不经任何改写或跳转。
- Resend 免费额度每天 100 封、每月 3,000 封，与 SkyLink 共用；Vesqen 每天最多 50 封、每月最多 1,500 封。到上限时记为 `skipped`，履约不受影响，付款完成页直接展开激活码。
- 如果测试环境里 Managed Payments 不给买家邮箱，退路是：官网购买页先请用户填邮箱，Worker 临时保存并生成随机编号，作为 `client_reference_id` 带到 Payment Link，同时用 `prefilled_email` 预填付款页；付款通知按编号找到邮箱发信，发完即删，最晚 24 小时后删除。走这条退路要另改隐私政策，确认需要之前不开发。

## 作废

- **新激活**：购买作废后，兑换一律拒绝（包括邮件里的激活链接），也不再发购买凭证邮件。
- **已激活的安装**：
  - App 的每个版本带一份作废名单。
  - Worker 发布一份签名的作废名单，列出至少签发过一张许可证的作废购买编号，以及单独作废的已签发许可证编号。这些编号都是随机的。GitHub 版仅在本机存有许可证时随自动或手动检查更新下载整份名单，不发送安装信息。App 先用受信任的许可证签名公钥验签，再解析名单。只有生成时间更新的名单才会替换本机缓存。
  - 关闭自动检查更新后，手动检查更新仍可下载名单。一直离线的安装要等装上带有新名单的版本才会停用。
- **单个安装**：码泄露后，所有者可以只作废泄露出去的几张许可证，买家自己的安装不受影响。

## 签名

- 许可证签名密钥是 ECDSA P-256，由所有者离线生成。正式私钥和发布签名密钥一起备份（[RELEASE_SIGNING.md](RELEASE_SIGNING.md)）。
- 私钥只放在单独的签名 Worker 里。签名 Worker 没有公开地址，只能由 vesqen-api 通过 service binding 调用，只签固定格式的许可证和作废名单。vesqen-api 处理所有外部请求，但不持有私钥。
- 许可证带签名密钥编号。换密钥时 App 同时信任新旧密钥，已签发的许可证继续有效。
- 测试环境用单独的测试密钥，只有调试构建信任它。
- 其他密钥（`CODE_KEY`、`SUBJECT_KEY`、Stripe、Resend、Turnstile、Google 客户端密钥）都由所有者用 `wrangler secret put` 填入，不进仓库、日志或聊天记录。`CODE_KEY` 和 `SUBJECT_KEY` 丢失后，就无法重新算出激活码和账号指纹，要和签名密钥一起备份。首次生成激活码后，每次部署都必须沿用同一份 `CODE_KEY`。更换密钥会导致已售激活码无法在成功页或找回流程中重新生成。

## 联网与隐私

新增的联网都在用户操作时发生：

| 操作 | 发送 | 服务端保存 |
| --- | --- | --- |
| 兑换激活码 | 激活码、安装公钥、时间、签名、App 版本 | 激活记录：许可证编号、公钥指纹、时间 |
| 付款（Stripe 通知 Worker，不经过 App） | 无 | 购买记录和购买凭证邮件的发送状态；买家邮箱只在发信时读取，不保存 |
| 下载作废名单 | 不发送安装信息，随检查更新进行 | 无 |

- 服务端不保存 IP、机型、邮箱或姓名。
- 需要同步更新：PRD 的联网清单；四种语言的隐私政策（购买、购买凭证邮件、Resend）；购买条款。官网“无需账号”的说法不变。

## 测试环境

单独部署测试用的 Worker、D1 和签名 Worker，接 Stripe 测试环境的密钥和 Payment Link，不和正式库混用。在测试环境里走完：购买、兑换、离线使用、退款先到和后到、拒付、作废、激活次数用完，购买凭证邮件的各种状态（含中断后重试和额度上限）、付款后直接关闭页面、签名服务出错后重装、电脑上扫码，以及用邮件链接和激活码换手机恢复。从 Chrome、常用邮件客户端和系统相机扫码三个入口打开激活链接，都要在 vivo 和荣耀真机上确认能打开 Vesqen。本设计不授权部署、修改正式凭据或打开销售。

## 服务端接口

`ACTIVATION_INGEST=open` 时开放购买、付款通知、成功页查询和兑换。仓库内的配置默认关闭。作废名单和 App Link 独立于销售开关。2026-12-18 决定把新购买和已有购买分开：新增的销售开关只控制 `GET /v1/buy`；付款通知、成功页查询和兑换由 `ACTIVATION_INGEST` 控制，开卖后保持打开。停售时关销售开关并在 Stripe 停用 Payment Link，已有买家照常换手机和恢复。

| 接口 | 请求与响应 |
| --- | --- |
| `GET /v1/buy` | 读取本次请求的 `CF-IPCountry`，返回 `302`。停售地区跳到 `SALES_UNAVAILABLE_URL`，其他情况跳到 `STRIPE_PAYMENT_LINK_URL`。 |
| `POST /v1/stripe/webhook` | 校验 `Stripe-Signature`。接受已付款的 `checkout.session.completed`、`checkout.session.async_payment_succeeded`，以及全额退款和拒付事件。处理成功或忽略不适用事件时返回 `200 {"received":true}`。地区退款请求不带金额，使用按 PaymentIntent 固定的幂等键。 |
| `GET /v1/activation?session=<id>` | 返回 `200 {"code":"XXXX-XXXX-XXXX-XXXX"}`。没有记录时从 Stripe 核实订单，走与 Webhook 相同的履约路径。响应禁止缓存，并允许设置的官网来源读取。 |
| `POST /v1/licenses/redeem` | 请求为 JSON，包含 `code`、`publicKey`、`requestedAt`、`appVersion` 和 `signature`。成功返回 `200 {"license":"…","remaining":4}`。同一安装可重试，签名服务故障后的重试会补签。 |
| `GET /v1/licenses/revocations` | 返回 `200 {"payload":"…","signature":"…","keyId":1}`，每个 Cloudflare 数据中心缓存已签好的响应，最长一小时。 |

兑换请求用标准带填充的 Base64 发送未压缩的 P-256 SPKI DER 公钥和 64 字节的 ECDSA 签名 `r ‖ s`。客户端用安装私钥和 SHA-256 签 UTF-8 文本 `"vesqen.redeem.v1\n" + 规范化激活码 + "\n" + publicKey + "\n" + requestedAt`。时间为 Unix 毫秒，允许前后各 10 分钟。服务端从 SPKI DER 计算 SHA-256 指纹。`appVersion` 最多 80 个 ASCII 字符，允许字母、数字、点、加号和连字符。共享激活码测试向量在 [purchase-codes-v1.json](../contracts/licenses/purchase-codes-v1.json)。

返回的许可证是 125 字节二进制，接口用无填充 Base64url 编码：

| 字节 | 内容 |
| --- | --- |
| 0 | 格式版本 `1` |
| 1 | 签名密钥编号 `1`–`255` |
| 2 | 产品 `1`，含后续加入的高级功能 |
| 3–14 | 12 字节购买编号 |
| 15–26 | 12 字节许可证编号 |
| 27–58 | 32 字节安装公钥 SHA-256 指纹 |
| 59–60 | 签发日，自 2026-01-01 UTC 起的天数，无符号 16 位大端。使用初次预留激活记录的日期，使补签保持同一签发日。 |
| 61–124 | ECDSA P-256 原始签名 `r ‖ s`，使用 SHA-256，对 UTF-8 前缀 `"vesqen.license.v1\n"` 与字节 0–60 的拼接签名。 |

作废名单解码后的 UTF-8 JSON 字段为 `version`（`1`）、`generatedAt`（Unix 毫秒）、`purchases` 和 `licenses`（各自按字典序排列的 24 位十六进制编号）。`payload` 和 `signature` 用标准带填充的 Base64。验签时用 UTF-8 前缀 `"vesqen.revocations.v1\n"` 拼接解码后的原始字节。列表达到 Workers 签名输入上限（8 MiB）时返回服务错误，避免发布不完整的作废名单。

| 状态 | 错误码 |
| --- | --- |
| 400 | `INVALID_REQUEST` 格式无效。兑换时间超出窗口时返回 `CLOCK_SKEW` 和 Unix 毫秒 `serverTime`，App 用服务器时间重试一次。Webhook 签名无效为 `INVALID_SIGNATURE`，兑换持有证明无效也是 `INVALID_SIGNATURE`。 |
| 404 | `NOT_FOUND` 找不到符合商品和环境的订单，或 `INVALID_CODE` 激活码无效。 |
| 405 / 408 / 413 / 415 | `METHOD_NOT_ALLOWED`，或因请求流超时、超出大小或媒体类型而返回 `INVALID_REQUEST`。 |
| 409 | `NOT_PAID`。 |
| 410 | `REVOKED` 购买或许可证已作废，成功页对地区作废返回 `REGION_UNAVAILABLE`。 |
| 429 | `RATE_LIMITED` 路由限速，或 `ACTIVATION_LIMIT` 此购买的激活次数已用完，附 `remaining:0`。 |
| 503 | `SERVICE_PAUSED` 或 `SERVICE_UNAVAILABLE`。签名失败时保留已预留的激活记录，重试同一安装即可。 |

### Google 登录接口（第 3 步）

以下路由均以 `/v1/auth/google/` 开头，受 `ACTIVATION_INGEST` 和 `REDEEM_LIMITER` 固定路由键控制。未开放时返回 503 `SERVICE_PAUSED`。先应用迁移 0006。每小时清理过期登录和票据，接口独立检查有效期。

- `GET start?challenge=…` 接收 App 的 S256 挑战值（32 字节随机校验值的无填充 Base64url 文本经 SHA-256，再以无填充 Base64url 编码）。设置十分钟的 Secure、HttpOnly、SameSite=Lax 状态 Cookie，302 到 Google，另用独立的 PKCE、state 和 nonce。绑定、恢复和解绑均指定 `prompt=select_account`。浏览器仅登录一个账号时，Google 可能直接完成登录。每次要求选择账号可减少误绑。
- `GET callback` 核对浏览器 Cookie，原子取出并删除十分钟内的 state，使用网页客户端密钥和 PKCE 换取令牌。用 Google 公钥校验 RS256 签名、签发方、受众、时间、nonce 和账号编号。仅保存 `HMAC-SHA256(SUBJECT_KEY, "vesqen.google.v1\n" + sub)` 的十六进制指纹。取消或失败的结果为 `cancelled` 或 `failed`。登录失效、state 重复或 Cookie 不匹配时返回 400 说明页，不回跳。说明页和中转页按 `Accept-Language` 选择简体中文、繁体中文、日文或英文，默认英文。
- 回调 302 到 `GET return`。地址片段为 `挑战值.随机值`（整个字符串是票据）或 `挑战值.错误码`。中转页尝试打开 `vesqen://google/return` 并保留手动返回按钮。需要浏览器支持 Cookie 和 JavaScript。片段不发送给中转页服务器。D1 仅存票据的 SHA-256 指纹、账号指纹、挑战值和时间。
- 以下 POST JSON 均含 `ticket` 和 `verifier`。票据五分钟有效。票据失效、重放或挑战值不符返回 401 `INVALID_TICKET`。修改与消费在同一批次内执行。签名失败后重新登录可补签。
- `purchases` 返回 `purchases` 数组，各项为 `purchaseId`、`createdAt`（毫秒）、`revoked`、`used`、`remaining`，查询不消耗票据。
- `bind` 另传 `code`。同账号重复绑定成功，其他账号已绑定返回 409 `ALREADY_BOUND`。`unbind` 另传 `purchaseId`，仅解除本账号绑定。成功返回 `{"ok":true}`。
- `redeem` 另传 `purchaseId`、`publicKey`、`requestedAt`、`appVersion` 和 `signature`。安装密钥签名消息为 `"vesqen.redeem.google.v1\n" + ticket + "\n" + purchaseId + "\n" + publicKey + "\n" + requestedAt`。其余格式、激活次数、同安装重试及返回值沿用激活码兑换。购买不存在或不属于本账号为 404 `NOT_FOUND`。其余错误码见上表。

所有者在 Google Cloud 创建网页类型 OAuth 客户端，同意屏幕只请求 `openid`，精确登记 `https://<API 主机>/v1/auth/google/callback` 为 `GOOGLE_REDIRECT_URI`。设置 `GOOGLE_CLIENT_ID`，保留 `GOOGLE_APP_RETURN=vesqen://google/return`。单独配置密钥 `GOOGLE_CLIENT_SECRET` 和 `SUBJECT_KEY`（32 个随机字节的标准 Base64，持久备份）。测试与正式环境分开。禁用请求日志及含查询串的追踪。部署和开放销售需另行批准。

### Worker 配置

- API 变量为 `ACTIVATION_INGEST`、`ACTIVATION_ORIGIN`、`STRIPE_MODE`（`live` / `test`）、`STRIPE_PAYMENT_LINK`（Payment Link ID）、`STRIPE_PAYMENT_LINK_URL` 和 `SALES_UNAVAILABLE_URL`（均为 HTTPS）。Stripe Payment Link 固定数量为 1。API 绑定 `DB`、`ACTIVATION_LIMITER`、`REDEEM_LIMITER`、`REVOCATIONS_LIMITER` 和 `SIGNER`。兑换和作废名单各用固定路由键，在每个 Cloudflare 数据中心分别限制约每分钟 100 次和 120 次。WAF 规则也要覆盖作废名单路径，限制进入 Worker 的流量。
- API 密钥为 `CODE_KEY`（32 个随机字节，标准 Base64）、`STRIPE_WEBHOOK_SECRET` 和 `STRIPE_SECRET_KEY`（读取 Checkout Session、PaymentIntent 和付款方式，创建退款）。密钥按环境分开。
- 签名 Worker 只通过 service binding 访问。变量 `LICENSE_KEY_ID` 是十进制密钥编号，密钥 `LICENSE_SIGNING_KEY` 是 P-256 PKCS#8 PEM 私钥。API Worker 只持有绑定。正式和测试环境都先部署各自的签名 Worker，再部署 API。签名密钥可以后设，设置完成前签名接口返回 503。
- Managed Payments 在成功读取 PaymentIntent 但取不到发卡国时使用账单国家。Stripe 请求失败时履约重试。地区退款在调用 Stripe 前已作废该购买。退款提交和最终到账是两个状态，仍需在 Stripe 测试环境核对字段可见性和退款行为。
- `server/usage` 和 `server/signer` 各有独立的测试配置模板。现有线上和测试配置需由所有者另行设置。

### App 构建参数

GitHub 版用 Gradle 属性 `vesqen.licenseApiBaseUrl` 设置 HTTPS 源站（不含路径）。地址留空时隐藏激活入口。调试和仪器测试构建可通过本地 `vesqen.licenseTestKey` 指定 `密钥编号:Base64 SPKI`。其他构建只信任 `app/license-production-keys.txt` 中列出的正式公钥，每行一个 `密钥编号:Base64 SPKI`，构建时逐行校验必须是 P-256 公钥，编号不能重复。调试和仪器测试以外的 GitHub 构建打开 `vesqen.premiumEnforced` 时，这个列表为空，或 `vesqen.licenseApiBaseUrl` 不是正式接口 `https://vesqen-api.sumirenokai.com`，就无法构建，避免用户付款后无法解锁（#533）。兑换和作废名单请求的 `User-Agent` 为空，不发送机型和系统构建信息。收费开关仍默认关闭。

### 所有者命令

在 `server/usage` 运行 `node scripts/licenses.js <命令>`。`keygen --out <文件>` 只在屏幕输出验签公钥，`secret --out <文件>` 写入随机 Base64 密钥。两者都创建 0600 文件，拒绝覆盖。

`show` 接受 `--session <id>`、`--purchase <id>` 或 `--code-file <文件>`。它仅用 `google_bound`（yes 或 no）表示绑定状态，不显示账号指纹。它列出购买状态、作废原因、所有预留激活的时间和各自的签发状态。核对 14 天内未激活的退款资格时，以 Stripe 付款时间和这里的签发状态为准。`show` 默认查本地 D1，远端读取必须明确给出 `--remote --config <路径> --database <名称>`。

用户发邮件要求删除 Google 绑定时，所有者核实购买后运行 `node scripts/licenses.js unbind-google <purchaseId>`（也接受 `--purchase <id>`）。此命令仅打印 SQL。核对目标库和购买编号后单独执行，检查 `RETURNING id`。解绑保留购买、激活码和许可证。

`reset-activations --purchase <id>`、`revoke --purchase <id>` 和 `revoke-license --license <id>` 只打印 SQL。`rotate-code --purchase <id> --code-key-file <文件>` 只查询当前代数与冲突，再打印带有并发条件的 SQL 和新码。执行更新后，确认 `RETURNING` 返回了预期购买的新代数，再把码发给买家。重置后保留原有激活记录。

开卖后每日运行 `pending-region-refunds`。它列出因地区作废、既没有本地退款提交记录也没有收到全额退款通知的购买。对照 Stripe 确认状态后再处理，已提交但未到账的退款在 Stripe 跟进。

## 实现顺序

1. Worker：购买记录、激活码、#222 商品绑定、兑换接口、签名 Worker、作废名单，迁移 0005。
2. App：安装密钥、许可证核对、兑换和替换（#194 B5）、作废名单下载；删除预签名码的验证。
3. Google 登录（Worker 和 App）。
0. Stripe 测试环境验证：Managed Payments 下的买家邮箱、付款页语言和付款完成跳转（所有者操作，开发前完成）。
4. Worker：购买凭证邮件（状态、重试、幂等），未签发的预留超时释放，`/v1/activation` 返回邮件状态，销售开关和兑换开关分开（2026-12-18 起取代“邮箱找回”）。
5. App：高级功能页只留“购买”和“恢复购买”，激活链接改为一键确认解锁；能购买时在“恢复购买”上方列出从付款到解锁的三步（2026-12-19 所有者要求）。与第 6 步并行。
6. 官网：购买页、付款完成页（兼作激活页）和条款页，取代 PR #7。购买页在付款按钮之前写明从付款到解锁的步骤（手机和电脑两种情况，以及没有显示完成页时用购买凭证邮件解锁），完成页再列一次当前要做的步骤，用户付款前就知道怎样激活（2026-12-19 所有者要求）。
7. 条款中文稿按新流程修改，所有者批准后翻译成三种语言，并写入隐私政策的购买一节。
8. 测试环境端到端验收和真机验收。

第 3 步 Google 登录（#506、#507）2026-12-18 起暂缓，不进 2.0.0。

## 所有者要做的设置

- Stripe 测试环境：Payment Link（数量固定为 1，价格设成含税）、指向测试 Worker 的 webhook、受限密钥（读取 Checkout Session、PaymentIntent 和付款方式，创建退款）。
- `wrangler login` 后部署测试用的 Worker、D1 和签名 Worker。每次部署前先确认。
- 生成许可证签名密钥（测试和正式）以及 `CODE_KEY`，并备份。`SUBJECT_KEY` 和 Google Cloud 设置等 Google 登录重新启用时再做。
- Resend：添加发信域名，在 Cloudflare DNS 加三条记录，建一把只能发信的 key。现有账号能否再加域名，开通时确认。
- Managed Payments 的退款设置选“Email me for approval”（2026-12-10）。
- vesqen@sumirenokai.com 要在 48 小时内有人回复。

## 待定

- 购买条款、退款政策和隐私政策的修改：中文稿 2026-12-10 已批准（[PURCHASE_TERMS.zh-CN.md](PURCHASE_TERMS.zh-CN.md)）。2026-12-18 的简化要先改中文稿（激活以签发许可证为准、购买凭证邮件，去掉 Google 和找回页面），所有者批准后再译成英文、繁体中文和日文，发布前核对其中列出的几项。
- 中国大陆的购买渠道。
