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
1. 用户打开官网购买页（GitHub 版高级功能页的“购买”也打开这一页）。页面说明价格、买断和激活次数（重装也计一次），并提示“付款后请停留在页面上，直到显示付款完成页；购买凭证也会发到付款邮箱”。按钮经 `GET /v1/buy` 跳到 Stripe 付款页（Payment Link，数量固定为 1），付款页要求填写邮箱。
2. 付款成功后 Stripe 通知 Worker。Worker 核对商品和环境，建一条购买记录，生成这笔购买的激活码，并把购买凭证邮件发到付款邮箱（见“购买凭证邮件”）。
3. 付款完成页始终显示醒目的“在 Vesqen 中解锁”按钮（激活链接，App Link）；页面不自动跳转：Android 只把用户自己点开的 App Link 交给 App，脚本跳转会留在浏览器里，反而把付款完成页换成激活页（2026-12-19 网站预览时发现）。一些手机自带的浏览器会把 `https` 激活链接当作普通网页打开（2026-12-29 在华为和 vivo 的浏览器上发现），所以在 Android 浏览器中，这个按钮使用指明 Vesqen 包名的 `intent` 链接；没有安装 Vesqen 时仍打开原链接。其他应用的内嵌网页和其他系统使用原链接，二维码和邮件也不变。电脑上显示二维码，用手机相机扫描后打开 Vesqen。页面按邮件的实际状态说明（已发送、正在发送、发送失败、未发送）；发送失败或未发送时，直接展开激活码和复制按钮，其他情况下激活码折叠在“无法打开应用？”后面。Vesqen 不做应用内扫码，因为那需要相机权限，隐私政策写明不申请。
4. Vesqen 显示“确认解锁高级功能”，用户点一下，App 用激活码联网兑换。服务端签发绑定这次安装的许可证，签发成功才算一次激活；退款政策里的“未激活”指这笔购买还没有签发过许可证。
5. 之后 App 只在本机核对许可证，不再为授权联网。
6. 换手机或重装时，点购买凭证邮件里的链接，或在高级功能页的“恢复购买”中输入激活码。每次签发都算一次激活。这台安装已经用同一笔购买解锁时，打开链接只显示“此设备已解锁”。
7. 付款后既没有解锁、也没有收到邮件的，填写官网反馈页的“购买和激活”表单（`/feedback/#purchase`，GitHub 版也可从“高级功能 → 购买和激活帮助”打开）或发邮件到 vesqen@sumirenokai.com，由所有者在 Stripe 后台找到订单后重发激活码。激活码只发到订单里的付款邮箱，不发到申请人另外提供的地址。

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
- **暂时读不出时**：本机文件或 Keystore 出错时，保留原有许可证，不解锁，也不能兑换。高级功能页说明原因，不显示试用和购买。严格输出因此停止或改用系统输出时，提示同一原因，不说试用已结束。Vesqen 每次回到前台时重新读取。此时打开的激活链接会保留，读出后再由用户确认。
- **激活中断**：Android 9–11 先保存安装密钥，再保存证书。应用若在两步之间被结束，留下的密钥无法使用；没有已保存的许可证时，下一次激活会重新生成密钥。Android 12 起两者一并保存，证书缺失按读取失败处理，不重新生成。
- **恢复购买**：启动时找不到原密钥或发现密钥不匹配，用户确认恢复后，App 会先重新核对已保存的许可证。原许可证恢复有效时不联网兑换，改用另一笔购买需要再次确认。找到私钥但读不出证书时，保留密钥并停止兑换。Android 9–11 在 Keystore 连接失败时可能持续报告密钥和证书都不存在，App 无法将其与密钥确实丢失区分开，恢复时可能多用一次激活。
- **幂等**：同一笔购买、同一把安装密钥再次兑换，返回同一张许可证，不计次数。
- **替换（#194 B5）**：高级功能页随时可以输入另一个激活码。新许可证生效后替换旧的；兑换失败时保留旧的。
- App 在本机保存用户的激活码并在高级功能页显示，方便以后重装时使用。

## 激活次数

- 每笔购买在任意 365 天内最多激活 3 次（所有者 2026-12-26 从 5 次收紧，取舍见 MONETIZATION.md 的“2026-12-26 激活上限改为 3 次”）。重装、清除数据、刷机和换手机都要算一次，因为 Vesqen 不读硬件标识，认不出同一台手机。已激活的安装再次兑换不算，已经激活的安装也不受次数影响。
- 只有签发成功的许可证计数。未签发的预留占用名额 15 分钟，防止并发超额。同一安装在有效期内重试沿用原编号和预留日期。满 15 分钟后，下一次兑换在一个 D1 事务中清除这笔购买的过期预留，再用一条条件插入语句复查名额并分配新编号。迟到的签名只能写回原编号。每小时也清理一次，避免无人重试的记录积累。保留已签发和已作废的记录，供退款核对和阻止已作废的安装再次兑换。单张许可证作废后释放名额。
- 购买前在购买页和条款里说明这个限制。平时不显示剩余次数：激活成功时先说明已经解锁，剩余 1 次或 0 次时再补一句提示。次数用完时说明不需要重新购买，填写官网表单或发邮件到 vesqen@sumirenokai.com 即可免费恢复，由所有者用管理脚本重置。管理脚本也要能按购买列出激活记录，退款前据此确认是否已经签发过许可证。
- 不提供“移除设备”。旧安装上的许可证离线后仍然有效，移除也收不回次数。

## Google 账号（暂缓）

2026-12-18 所有者决定 2.0.0 不上线 Google 登录。一次买断加上邮件里的激活码，已经能覆盖换手机和重装；Google 登录带来的绑定、解绑、多笔购买选择和 Google Cloud 设置，对 US$9.99 的买断来说负担过重，中国大陆和部分手机也用不了 Google。#506、#507 保留为草稿。下面是 2026-12-13 确认的设计，重新启用时先核对。

重新启用前先处理 #508 的迁移顺序。主线的 `0006_region_refunds.sql` 和 `0007_purchase_email.sql` 已占用这两个编号，#506 草稿的 `0006_google_login.sql` 不能原样合入。先逐个核对本地、测试和正式库的已应用记录。未应用的草稿可改用主线下一个空号，已经应用的迁移须保留历史并设计向前兼容的升级。先验证空库和已有购买、激活、作废、地区退款及邮件记录的库，再让 #507 跟进已验证的 Worker 版本。继续保留无账号的激活码恢复流程。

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
- 付款通知和完成页共用履约流程。写入购买和占用发信名额在同一条 SQL 中完成，只有插入成功的一方通过 `ctx.waitUntil()` 发送。已有记录的查询只读当前状态。发信前重新检查购买、激活码代数和指纹，遇到作废或换码就停止。
- 先应用迁移 `0007_purchase_email.sql`。`purchases` 记录 `email_status`、`email_attempts`、`email_last_attempt_at`、`email_next_at`，时间为 Unix 毫秒。`email_generation` 固定初次认领的激活码代数。邮件语言不保存，重试时与邮箱一起从 Stripe 重新读取。没有收件邮箱、配置不全或额度用尽时记为 `skipped`。作废订单和迁移前的旧订单不自动补发。
- 发送中的记录在 10 分钟后仍未完成，按中断处理。网络错误、超时、5xx、请求限速和幂等请求冲突在 10 分钟后到期，由下一次整点任务重试。其他客户端错误停止重试，共用账号达到日或月配额时跳过。`email_next_at` 为空表示没有后续任务。
- 每小时最多逐封处理 20 条到期记录，重试时从 Stripe 重新读取邮箱并核对订单，重新检查额度。每笔购买从首次履约起只在 23 小时内尝试，含第一次最多 3 次。`ACTIVATION_INGEST` 关闭时暂停。幂等键为 `purchase-email/<购买编号>/<代数>`，保留期内不要更换发件配置或模板。见 [Resend 幂等规则](https://resend.com/docs/dashboard/emails/idempotency-keys)。
- Checkout Session 的 `locale` 为 `zh-TW`、`zh-HK` 时用繁体中文，其他 `zh` 前缀用简体中文，`ja` 前缀用日语，其余用英语。HTML 与纯文本使用同一激活链接。
- 内容层级：主题是“Vesqen 高级功能购买凭证”。正文先放“在 Vesqen 中解锁”按钮，再请用户保留这封邮件、说明换手机时用同一个按钮恢复；之后是“备用激活码”和手动输入的位置、每 365 天 3 次的说明、请勿分享，最后是“如需帮助，请直接回复此邮件”。
- 发件人显示为 Vesqen（`support@vesqen.sumirenokai.com`），回复地址 vesqen@sumirenokai.com。不用 `no-reply` 作发件地址：正文请用户直接回复，而且 Resend 提示这类地址会影响投递。`support@` 目前没有收件服务，直接写信到这个地址不会送达。不开打开追踪和链接点击追踪，激活链接不经任何改写或跳转。
- Resend 免费额度每天 100 封、每月 3,000 封，与 SkyLink 共用；Vesqen 每天最多 50 封、每月最多 1,500 封。按 UTC 统计当期正在发送和已接受的购买，失败时释放名额。到上限时记为 `skipped`，履约不受影响，付款完成页直接展开激活码。
- 如果测试环境里 Managed Payments 不给买家邮箱，退路是：官网购买页先请用户填邮箱，Worker 临时保存并生成随机编号，作为 `client_reference_id` 带到 Payment Link，同时用 `prefilled_email` 预填付款页；付款通知按编号找到邮箱发信，发完即删，最晚 24 小时后删除。走这条退路要另改隐私政策，确认需要之前不开发。

## 作废

- **新激活**：购买作废后，兑换一律拒绝（包括邮件里的激活链接），也不再发购买凭证邮件。
- **已激活的安装**：
  - App 的每个版本带一份作废名单。
  - Worker 发布一份签名的作废名单，列出至少签发过一张许可证的作废购买编号，以及单独作废的已签发许可证编号。这些编号都是随机的。GitHub 版仅在本机存有许可证时随自动或手动检查更新下载整份名单，不发送安装信息。App 先用受信任的许可证签名公钥验签，再解析名单。只有生成时间更新的名单才会替换本机缓存。
  - 停用后，高级功能页在试用状态和购买按钮之前说明购买或许可证已作废。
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

`SALES_OPEN` 只控制新购买。`ACTIVATION_INGEST` 控制付款通知、成功页查询和兑换。两个开关默认均为 `closed`。先开启履约，再将 `SALES_OPEN` 设为 `open`。任一开关关闭时，购买入口跳转到官网的暂停销售说明页。停售时只关销售开关，并在 Stripe 停用 Payment Link，已有买家仍可恢复购买。作废名单和 App Link 独立于这两个开关。

| 接口 | 请求与响应 |
| --- | --- |
| `GET /v1/buy?lang=<lang>` | `302`。任一开关关闭均按停售处理，再按 `CF-IPCountry` 判断地区限制。两者分别跳到 `ACTIVATION_ORIGIN` 下对应语言的 `/pro/?sales=closed` 和 `/pro/?region=unavailable`。其余情况跳到 `STRIPE_PAYMENT_LINK_URL` 并设置 `locale`。 |
| `POST /v1/stripe/webhook` | 校验 `Stripe-Signature`。接受已付款的 `checkout.session.completed`、`checkout.session.async_payment_succeeded`，以及 `charge.refunded`（全额）、`charge.dispute.created`、`refund.updated` 和 `refund.failed`。处理成功或忽略不适用事件时返回 `200 {"received":true}`。地区退款请求不带金额，使用按 PaymentIntent 固定的幂等键。 |
| `GET /v1/activation?session=<id>` | 返回 `200 {"code":"XXXX-XXXX-XXXX-XXXX","emailStatus":"skipped"}`。没有记录时从 Stripe 核实订单，走与 Webhook 相同的履约路径。禁止缓存，仅允许 `ACTIVATION_ORIGIN` 跨域读取。 |
| `POST /v1/licenses/redeem` | 请求为 JSON，包含 `code`、`publicKey`、`requestedAt`、`appVersion` 和 `signature`。成功返回 `200 {"license":"…","remaining":2}`。成功时 `remaining` 按已签发且仍计数的许可证计算。同一安装再次兑换返回原许可证。 |
| `GET /v1/licenses/revocations` | 返回 `200 {"payload":"…","signature":"…","keyId":1}`，每个 Cloudflare 数据中心缓存已签好的响应，最长一小时。 |

购买页语言 `en`、`zh`、`zh-hant` 和 `ja` 的路径前缀依次为空、`/zh`、`/zh-hant` 和 `/ja`，付款页 [locale](https://support.stripe.com/questions/supported-languages-for-stripe-checkout) 依次为 `en`、`zh`、`zh-TW` 和 `ja`。缺失或未知语言使用英语。浏览器打开 `/activate` 时按 `Accept-Language` 选择官网对应语言的 `/activate/`，由浏览器保留原片段。

`emailStatus` 的约定为 `sent`（服务商已接受，送达情况未知）、`sending`（发送中）、`failed`（失败）或 `skipped`（未发送）。旧记录按 `skipped` 返回。官网收到 `sending` 后 6 秒再查一次，失败或跳过时直接展示备用激活码。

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
| 429 | `RATE_LIMITED` 路由限速，或 `ACTIVATION_LIMIT` 过去 365 天已签发的有效许可证达到 3 张，附 `remaining:0`。 |
| 503 | `SERVICE_PAUSED` 或 `SERVICE_UNAVAILABLE`。名额因未签发的预留暂时占满时返回 `SERVICE_UNAVAILABLE`。签名失败后可在原预留的 15 分钟有效期内重试，过期后重新检查名额。 |

### Worker 配置

- 购买凭证邮件使用 `CODE_MAIL_FROM`、`CODE_MAIL_REPLY_TO` 和密钥 `RESEND_API_KEY`。在两个环境分别设置。任一缺失时，履约照常，邮件记为 `skipped`。

- API 变量为 `SALES_OPEN`、`ACTIVATION_INGEST`、`ACTIVATION_ORIGIN`（官网 HTTPS 源，不含路径或尾斜线）、`STRIPE_MODE`（`live` / `test`）、`STRIPE_PAYMENT_LINK`（Payment Link ID）、`STRIPE_PAYMENT_LINK_URL`（HTTPS）。Stripe Payment Link 固定数量为 1。API 绑定 `DB`、`ACTIVATION_LIMITER`、`REDEEM_LIMITER`、`REVOCATIONS_LIMITER` 和 `SIGNER`。兑换和作废名单各用固定路由键，在每个 Cloudflare 数据中心分别限制约每分钟 100 次和 120 次。WAF 规则也要覆盖作废名单路径，限制进入 Worker 的流量。
- API 密钥为 `CODE_KEY`（32 个随机字节，标准 Base64）、`STRIPE_WEBHOOK_SECRET` 和 `STRIPE_SECRET_KEY`（读取 Checkout Session、PaymentIntent 和付款方式，读取和创建退款）。密钥按环境分开。
- 签名 Worker 只通过 service binding 访问。变量 `LICENSE_KEY_ID` 是十进制密钥编号，密钥 `LICENSE_SIGNING_KEY` 是 P-256 PKCS#8 PEM 私钥。API Worker 只持有绑定。正式和测试环境都先部署各自的签名 Worker，再部署 API。签名密钥可以后设，设置完成前签名接口返回 503。
- Managed Payments 在成功读取 PaymentIntent 但取不到发卡国时使用账单国家。Stripe 请求失败时履约重试。地区退款在调用 Stripe 前已作废该购买。退款提交和最终到账是两个状态，仍需在 Stripe 测试环境核对字段可见性和退款行为。
- `server/usage` 和 `server/signer` 各有独立的测试配置模板。现有线上和测试配置需由所有者另行设置。

### App 构建参数

GitHub 版用 Gradle 属性 `vesqen.licenseApiBaseUrl` 设置 HTTPS 源站（不含路径）。地址留空时隐藏激活入口。调试和仪器测试构建可通过本地 `vesqen.licenseTestKey` 指定 `密钥编号:Base64 SPKI`。其他构建只信任 `app/license-production-keys.txt` 中列出的正式公钥，每行一个 `密钥编号:Base64 SPKI`，构建时逐行校验必须是 P-256 公钥，编号不能重复。调试和仪器测试以外的 GitHub 构建打开 `vesqen.premiumEnforced` 时，这个列表为空，或 `vesqen.licenseApiBaseUrl` 不是正式接口 `https://vesqen-api.sumirenokai.com`，就无法构建，避免用户付款后无法解锁（#533）。兑换和作废名单请求的 `User-Agent` 为空，不发送机型和系统构建信息。收费开关仍默认关闭。

### 所有者命令

在 `server/usage` 运行 `node scripts/licenses.js <命令>`。`keygen --out <文件>` 只在屏幕输出验签公钥，`secret --out <文件>` 写入随机 Base64 密钥。两者都创建 0600 文件，拒绝覆盖。

`show` 接受 `--payment-intent <pi_…>`、`--session <id>`、`--purchase <id>` 或 `--code-file <文件>`。它列出邮件状态、尝试次数、最近尝试时间、购买状态、作废原因、预留时间 `reserved_at` 和签发状态 `license_issued`。未签发时 `activated_at` 为空，签发成功后沿用预留时间。核对 14 天内未激活的退款资格时，以 Stripe 付款时间和这里的签发状态为准。`show` 默认查本地 D1，远端读取必须明确给出 `--remote --config <路径> --database <名称>`。

`show` 还列出最近 365 天已用和剩余的激活次数，计入未过期的预留，排除作废、过期和重置前的记录。

每日用 `pending-emails` 查看有效购买中跳过、停止重试和发送超过 24 小时的记录。先在 Stripe 和邮件服务中核实付款、收件人及是否已发出。用 `code --purchase <id> --code-key-file <文件>` 或将购买编号换为 `--session <id>`，在本机按当前代数重新计算并核对指纹。只有核对通过才显示激活码，不发信。不要将输出写入日志。

`reset-activations --purchase <id>`、`revoke --purchase <id>` 和 `revoke-license --license <id>` 只打印 SQL。`rotate-code --purchase <id> --code-key-file <文件>` 只查询当前代数与冲突，再打印带有并发条件的 SQL 和新码。执行更新后，确认 `RETURNING` 返回了预期购买的新代数，再把码发给买家。重置后保留原有激活记录。

开卖后每日运行 `pending-region-refunds`。它列出因地区作废、退款状态尚未确认是 `succeeded` 的全部购买，包括旧记录和收到全额退款通知的记录。按退款编号在 Stripe 核对状态及拒付情况。失败或取消后不自动重试，由所有者按 [操作说明](../server/usage/README.md#regional-refund-review) 跟进。

## 实现顺序

1. Worker：购买记录、激活码、#222 商品绑定、兑换接口、签名 Worker、作废名单，迁移 0005 和 0006。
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

- 测试和正式环境分别先应用 `server/usage/migrations` 中的全部 D1 迁移（目前到 0007），再部署新 Worker。保留原有 Webhook 事件，新增订阅 `refund.updated` 和 `refund.failed`。
- Stripe 测试环境：Payment Link（数量固定为 1，价格设成含税）、指向测试 Worker 的 webhook、受限密钥（读取 Checkout Session、PaymentIntent 和付款方式，读取和创建退款）。
- 按 [Stripe 付款后跳转设置](https://docs.stripe.com/payment-links/post-payment)配置正式链接 `https://vesqen.sumirenokai.com/buy/return/?session_id={CHECKOUT_SESSION_ID}`，测试链接换成测试官网源。保留花括号，完成页的语言由官网处理。
- 生成许可证签名密钥（测试和正式）以及 `CODE_KEY`，并备份。`SUBJECT_KEY` 和 Google Cloud 设置等 Google 登录重新启用时再做。
- Resend：添加发信域名，在 Cloudflare DNS 加三条记录，建一把仅能从该域名发信的密钥，按环境写入 `RESEND_API_KEY`。保持关闭域名的[打开和点击追踪](https://resend.com/docs/dashboard/domains/tracking)。现有账号能否再加域名，开通时确认。
- Managed Payments 的退款设置选“Email me for approval”（2026-12-10）。
- vesqen@sumirenokai.com 要在 48 小时内有人回复。

### 测试环境准备（所有者操作，尚未部署）

- 从两个 `wrangler.test.example.jsonc` 分别复制出不入库的测试配置。新建独立 D1，填入测试库 UUID，应用全部迁移。给各限流器分配未占用、与正式环境分开的命名空间，模板为 1101 至 1105。
- 用独立的测试签名密钥和编号设置无公网路由的 `vesqen-license-signer-test`，将测试公钥配给调试版。先部署签名服务，再通过 `SIGNER` 绑定给测试 API。设置独立的 `CODE_KEY`、Stripe 测试受限密钥、Webhook 密钥、测试 Payment Link 的 ID 和 URL，保持 `STRIPE_MODE=test`。
- 在 Cloudflare 区域中为测试 API 绑定[自定义域名](https://developers.cloudflare.com/workers/configuration/routing/custom-domains/) `vesqen-api-test.sumirenokai.com`。确认 DNS 和 TLS 生效，将测试 Webhook 指向该源的 `/v1/stripe/webhook`。官网测试构建的 `VESQEN_API_ORIGIN` 和调试版的 API 源都指向 `https://vesqen-api-test.sumirenokai.com`。确认环境隔离后依次开启履约和销售。
- 建议使用独立 HTTPS 测试官网作为 `ACTIVATION_ORIGIN` 和付款完成跳转的源。测试 Payment Link 的回跳路径为 `/buy/return/?session_id={CHECKOUT_SESSION_ID}`，覆盖地区限制、停售、支付回跳和跨域查询。激活链接和浏览器回落页仍指向正式域名，测试订单用测试版手动输入备用码，单独验证 App Link。
- 本机替代方案为官网 `npm run preview`，将测试 API 的 `ACTIVATION_ORIGIN` 精确设为 `http://localhost:8787`，仅在同一台电脑验证跨域查询。Stripe 公开说明未确认测试 Payment Link 能否保存 HTTP 本机回跳地址，需在后台验证。手机上的 localhost 指向手机自身。Worker 的停售和地区跳转仍要求 HTTPS，本机 HTTP 源会返回 503，不放宽校验。
- 用测试订单核对付款通知和查询返回的 `customer_details.email`、`locale`（含繁体中文）、`session_id` 替换及退款行为。只记录字段是否可用和测试结论，勿粘贴订单、邮箱或激活码。

### 收费候选验收记录（#277）

每轮用同一份候选记录 App、API、签名服务和官网的提交、APK 校验值、四语政策与条款的来源，以及下列结果。测试签名公钥只能配给 debug 和 deviceTest 构建，因此付款、兑换和作废用同一提交的测试构建验收，签名身份、App Link 和两个渠道的最终清单用正式候选验收，两个 APK 的校验值分别记录。记录通过、失败或未验收，避免保存支付凭证与用户信息。

- 对照两个渠道的最终清单。GitHub 版核对正式签名身份和 App Link 的站点关联，分别测试已安装和未安装时的跳转、浏览器回落、二维码、手动输入及解锁确认。Play 版不能出现外部激活和自更新入口。
- 核对测试环境的 API 路由、签名服务隔离、绑定和日志留存范围。分别跑付款通知先到、页面先到、邮件延迟和重试。邮件服务接受和实际收到分开填写。
- 在付款后关闭新销售，确认已有订单仍能查码和恢复购买。测试同安装重试、额度用尽、离线使用、全额退款和争议后的作废。复查失败的地区退款仍能进入人工处理，迟到的邮件结果不能使已作废的订单重新有效。
- 部署前核对无草稿开关的官网构建及回退版本。停售演练保留已有订单的恢复与退款路径。验收记录本身不改变销售开关。

## 待定

- 购买条款、退款政策和隐私政策的修改：中文稿 2026-12-10 已批准（[PURCHASE_TERMS.zh-CN.md](PURCHASE_TERMS.zh-CN.md)）。2026-12-18 的简化要先改中文稿（激活以签发许可证为准、购买凭证邮件，去掉 Google 和找回页面），所有者批准后再译成英文、繁体中文和日文，发布前核对其中列出的几项。
- 中国大陆的购买渠道。
