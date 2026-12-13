# 许可证设计（#277）

2026-12-09 设计，本文包含第 1 步 Worker 的接口契约。App、Google 登录、邮箱找回和官网仍按下文顺序推进。决定来自 2026-12-08、12-09 与所有者的讨论，取舍和决定人记在 [MONETIZATION.md](MONETIZATION.md) 的“2026-12-09 #277 设计决定”。旧版预签名码见 [ACTIVATION_CODES.md](ACTIVATION_CODES.md)。本文只适用于 GitHub 版；Play 版不接受激活码，也没有 Google 登录。

## 目标与边界

- 一次性买断，不订阅。播放、曲库和链路不需要账号，也不联网。
- 激活时联网一次，换来一张绑定这次安装的永久许可证，之后离线使用，不需要续期。服务器停机或请求失败，已激活的安装不受影响。
- 复制激活码或许可证文件，不能让另一次安装直接获得授权。
- 不使用 IMEI、Android ID 或硬件指纹。
- 一直离线的安装收不到新的作废信息。服务端能保证的是：退款、拒付或作废后不再签发新的许可证；已激活的安装在收到作废名单后停用。对外不能写成“退款后所有设备立即失效”。
- 源码开放，任何人都可以改掉检查。安装绑定只提高在原版应用里共享授权的门槛。

## 整体流程

1. 用户在官网购买页点购买，跳到 Stripe 付款页（Payment Link，数量固定为 1）。
2. 付款成功后 Stripe 通知 Worker。Worker 核对商品和环境，建一条购买记录，生成这笔购买的激活码。
3. 成功页显示激活码、“在 Vesqen 中激活”按钮和二维码，并尝试直接打开 App。
4. App 用激活码联网兑换，可以同时绑定 Google 账号。服务端签发绑定这次安装的许可证。
5. 之后 App 只在本机核对许可证，不再为授权联网。
6. 换手机或重装时，可以输入激活码、登录绑定过的 Google 账号，或在官网用付款邮箱找回激活码。每次都算一次激活。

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

- 每笔购买在任意 365 天内最多激活 5 次。重装、换手机、在新手机上用 Google 恢复都算一次；已激活的安装再次兑换不算。单张许可证作废后释放名额，同一安装密钥不能再次兑换这笔购买。
- 激活成功后，App 显示“近一年还能激活 N 次”。次数用完时，提示发邮件到 vesqen@sumirenokai.com，由所有者用管理脚本重置。管理脚本也要能按购买列出激活记录：退款政策允许 14 天内、还没有激活过的购买无理由退款，退款前要先确认。
- 不提供“移除设备”。旧安装上的许可证离线后仍然有效，移除也收不回次数。

## Google 账号（可选）

- 只在 App 里绑定。激活时可以选“同时绑定 Google 账号”，已激活的人也可以在高级功能页补绑。官网不加 Google 登录。
- 在浏览器标签页里登录，不引入 Google Play 服务的库，没有 Google 服务的手机也能用。Worker 直接对接 Google（网页类型的 OAuth 客户端），不用 Supabase。
- 只申请 `openid`。Worker 拿到的只有 Google 账号编号，用密钥 `SUBJECT_KEY` 算出指纹后保存，原始编号不保存。邮箱、姓名和头像既不申请也不保存。
- 登录结果以一次性票据交回 App（App 专用的回跳地址）。兑换票据时要带 App 发起登录时生成的 PKCE 校验值，别的应用截到票据也用不了。票据几分钟后失效，只能用一次。
- App 不保持登录状态，只在激活、恢复或查看购买时登录。
- 一笔购买只能绑一个 Google 账号，一个账号下可以有多笔购买。换绑要先解绑。
- 高级功能页可以解绑，解绑后服务端删除这条指纹，购买和激活码不受影响。用户也可以发邮件要求删除。

## 邮箱找回

官网的“找回激活码”页面（四种语言）：

1. 用户输入付款时的邮箱。格式不对时当场提示；格式正确时弹窗确认“确认把激活码发到 a@example.com？”。
2. 确认后先做 Cloudflare Turnstile 人机验证，再提交给 Worker。
3. Worker 向 Stripe 查这个邮箱的 Checkout Session（`customer_details[email]`），只认本部署的 Payment Link、已付款且没有作废的购买。
4. 找到时，用 Resend 把激活码和激活链接发到这个邮箱，页面显示“已把激活码发到 a@example.com”。找不到时，页面直接显示没有找到购买记录，提示换付款时可能用过的其他邮箱再试，或发邮件到 vesqen@sumirenokai.com。
5. 同一个邮箱 24 小时内最多发一封；Vesqen 每天最多 50 封、每月最多 1,500 封。Resend 免费版每天 100 封、每月 3,000 封，与 SkyLink 共用。到上限时，页面说明原因并给出客服邮箱。

- 邮箱只用于这一次查询和发信，不保存。限速计数只记邮箱指纹（用密钥算出）和日期，一天后删除。
- 页面直接告诉用户有没有找到购买，所以任何人都能查出一个邮箱有没有买过 Vesqen。这是所有者 2026-12-09 的选择，隐私政策要写明。
- 发件人暂定 `no-reply@vesqen.sumirenokai.com`，回复地址是 vesqen@sumirenokai.com。
- 待确认：在 Managed Payments 下，Worker 能否从 Checkout Session 读到买家邮箱，Stripe 文档没有写明，在测试环境第一个验证。买家向 Stripe 申请删除数据后，按邮箱查不到。

## 作废

- **新激活**：购买作废后，兑换、Google 恢复和邮箱找回一律拒绝。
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
| Google 登录 | 浏览器与 Google、Worker 之间的登录流程 | 绑定时保存 Google 账号编号的指纹 |
| 邮箱找回（官网） | 邮箱、人机验证结果 | 邮箱指纹和日期，一天后删除 |
| 下载作废名单 | 不发送安装信息，随检查更新进行 | 无 |

- 服务端不保存 IP、机型、邮箱或姓名。
- 需要同步更新：PRD 的联网清单；四种语言的隐私政策（购买、Google 登录、邮箱找回、Resend、Turnstile）；官网“无需账号”的说法，改为“无需账号，购买后可以选择绑定 Google 账号”；购买条款。

## 测试环境

单独部署测试用的 Worker、D1 和签名 Worker，接 Stripe 测试环境的密钥和 Payment Link，不和正式库混用。在测试环境里走完：购买、兑换、离线使用、退款先到和后到、拒付、作废、激活次数用完，以及用激活码、Google 和邮箱三种方式换手机恢复。本设计不授权部署、修改正式凭据或打开销售。

## 服务端接口

`ACTIVATION_INGEST=open` 时开放购买、付款通知、成功页查询和兑换。仓库内的配置默认关闭。作废名单和 App Link 独立于销售开关。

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

GitHub 版用 Gradle 属性 `vesqen.licenseApiBaseUrl` 设置 HTTPS 源站（不含路径）。地址留空时隐藏激活入口。调试和仪器测试构建可通过本地 `vesqen.licenseTestKey` 指定 `密钥编号:Base64 SPKI`。其他构建只信任 `app/license-production-keys.txt` 中列出的正式公钥，每行一个 `密钥编号:Base64 SPKI`，构建时逐行校验必须是 P-256 公钥，编号不能重复。调试和仪器测试以外的 GitHub 构建打开 `vesqen.premiumEnforced` 时，这个列表为空就无法构建，避免服务器扣掉激活次数而 App 无法验证许可证。兑换和作废名单请求的 `User-Agent` 为空，不发送机型和系统构建信息。收费开关仍默认关闭。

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
4. 邮箱找回（Worker 和官网页面）。
5. 官网 PR #7：成功页、激活页和找回页改用新码。
6. 文档、隐私政策和条款；测试环境端到端验收。

## 所有者要做的设置

- Stripe 测试环境：Payment Link（数量固定为 1，价格设成含税）、指向测试 Worker 的 webhook、受限密钥（读取 Checkout Session、PaymentIntent 和付款方式，创建退款）。
- `wrangler login` 后部署测试用的 Worker、D1 和签名 Worker。每次部署前先确认。
- 生成许可证签名密钥（测试和正式）以及 `CODE_KEY`、`SUBJECT_KEY`，并备份。
- Google Cloud：新建 Vesqen 项目、网页类型的 OAuth 客户端和同意屏幕。
- Resend：添加发信域名，在 Cloudflare DNS 加三条记录，建一把只能发信的 key。现有账号能否再加域名，开通时确认。
- Turnstile：在 Cloudflare 后台建一个站点。
- Managed Payments 的退款设置选“Email me for approval”（2026-12-10）。
- vesqen@sumirenokai.com 要在 48 小时内有人回复。

## 待定

- 购买条款、退款政策和隐私政策的修改：中文稿 2026-12-10 已批准（[PURCHASE_TERMS.zh-CN.md](PURCHASE_TERMS.zh-CN.md)），英文、繁体中文和日文待翻译，发布前核对其中列出的几项。
- 中国大陆的购买渠道。
