# 新员工入门：角色、权限、页面与代码

核对日期：2026-11-15。本文基于当前本地源码的静态分析，帮助业务、运营和开发人员理解系统；不代表对所有功能完成运行测试。服务器访问方式见 [部署与访问手册](../deployment-guide.md)。

## 1. 先用五分钟理解系统

这是一个销售数字商品、通过订单交付卡密的单站点系统。管理员维护分类、商品、库存与支付配置，顾客从商店下单付款并查询卡密。

当前不能把它理解成“平台管理员管理多个入驻商家”的系统：代码只有 `USER` 和 `ADMIN`，没有商家、店铺租户、客服或财务角色。“平台”指整个网站，不是第三种账号角色。BEpusdt 是独立支付网关，有自己的管理凭据；服务器面板、GitHub 与数据库账户也不属于网站角色。

最重要的业务链路：

```text
管理员创建分类和商品 → 导入可售卡密 → 配置支付渠道
顾客浏览商品 → 下单（PENDING）→ 付款回调（PAID）
→ 查询订单时请求发货 → 分配卡密（DELIVERED）→ 展示或下载卡密
```

## 2. 角色与权限矩阵

“游客”表示未登录的访问状态，没有对应的 UserRole 枚举值。

| 能力 | 游客 | 普通用户 USER | 管理员 ADMIN |
| --- | --- | --- | --- |
| 浏览商品、分类和公开站点配置 | 可以 | 可以 | 可以 |
| 购物车、创建订单 | 支持游客流程 | 支持登录流程 | 同样可以 |
| 公开订单查询、查看状态、领取已付款卡密 | 当前公开流程允许，见数据边界说明 | 同左 | 同左 |
| 个人资料、修改自身密码、我的订单、积分接口 | 不可以 | 可以，使用当前登录身份 | 可以，仍是该管理员自身账户 |
| 商品、分类、库存、全站订单和用户管理 | 不可以 | 不可以 | 可以 |
| 支付配置、风控、人工支付审核、站点配置、操作日志 | 不可以 | 不可以 | 可以 |
| 以网站身份管理 BEpusdt / 服务器面板 | 不可以 | 不可以 | 不自动获得，使用独立账户 |

管理员能使用前台，是因为公开接口允许所有人、个人接口要求已登录；并不是代码配置了 ADMIN 继承 USER 的角色层级。个人订单接口仍按当前用户 ID 查询；查看全站订单应使用后台接口。

**当前没有按管理员岗位进一步分权。** 给新员工 ADMIN 就意味着给出当前全部管理接口权限，不能靠隐藏某个菜单限制员工操作。

代码入口：[角色枚举](../../apps/api/src/main/java/com/orionkey/constant/UserRole.java)、[用户实体](../../apps/api/src/main/java/com/orionkey/entity/User.java)、[后端权限规则](../../apps/api/src/main/java/com/orionkey/config/SecurityConfig.java)。

## 3. 登录和授权究竟在哪里执行

### 3.1 从登录到请求后端

1. 注册、登录页面调用 `services/api.ts` 中的认证 API。普通注册创建 USER；不是提交一个角色名就能注册管理员。
2. `AuthController` 调用 `AuthServiceImpl`，校验验证码、账号状态和密码等，成功后生成 JWT。
3. `JwtUtils` 在 JWT 中放入用户 ID、用户名、角色和有效期。
4. 前端将令牌保存在 localStorage 的 `auth_token`，请求时携带 `Authorization: Bearer ...`；浏览器登录状态由 `lib/context.tsx` 管理。
5. `JwtAuthenticationFilter` 解析令牌、生成 Spring Security 身份，并通过 `RequestContext` 供业务代码取得用户 ID。
6. `SecurityConfig` 决定接口是否公开、是否需要登录或 ADMIN。

[认证服务](../../apps/api/src/main/java/com/orionkey/service/impl/AuthServiceImpl.java) · [JWT 工具](../../apps/api/src/main/java/com/orionkey/utils/JwtUtils.java) · [JWT 过滤器](../../apps/api/src/main/java/com/orionkey/config/JwtAuthenticationFilter.java) · [请求上下文](../../apps/api/src/main/java/com/orionkey/context/RequestContext.java)

### 3.2 页面限制和接口限制是两回事

| 层次 | 文件 | 当前行为 |
| --- | --- | --- |
| 后台外壳 | `apps/web/app/admin/layout.tsx` | 调用 useRequireAdmin，不满足时不渲染后台子页面 |
| 页面权限 Hook | `apps/web/lib/hooks.ts` | 未登录进入后台，跳转登录页并携带 redirect；已登录但非 ADMIN，返回首页 |
| 后台菜单 | `apps/web/components/layout/admin-sidebar.tsx` | 定义当前 11 个后台菜单；没有逐菜单权限过滤 |
| 后端接口 | `SecurityConfig.java` | `/admin/**` 和 `/upload/**` 要求 ADMIN；`/user/**` 要求认证 |
| 数据范围 | Controller / Service / Repository | 还需按业务核对订单所属用户、购物车身份等，角色认证不自动提供所有权校验 |

外部接口前缀为 `/api`，例如浏览器请求 `/api/admin/orders`；Controller 注解写的是 `/admin/orders`。未认证请求受保护接口通常返回 401，已认证但角色不足返回 403；业务校验错误另外遵循项目响应约定。

## 4. 商店页面：员工应该知道的功能与代码入口

前台路由根目录为 `apps/web/app/(store)/`，括号目录用于分组，不出现在网址中。

| 页面路径 | 功能与数据流 | 页面源码（相对上述根目录） / 后端入口 |
| --- | --- | --- |
| `/` | 首页商品、分类、站点信息；服务端获取数据再交给 HomeContent 展示 | `page.tsx`、`home-content.tsx`；ProductController、CategoryController、SiteConfigController |
| `/product/[id]` | 商品详情、规格、数量、加入购物车和直接购买；不是访问 `/product` | `product/[id]/page.tsx`、`product-actions.tsx`；ProductController、CartController、OrderController |
| `/cart` | 当前用户或游客会话的购物车 | `cart/page.tsx`；CartController → CartServiceImpl |
| `/checkout` | 从购物车结算、选择支付渠道、创建订单 | `checkout/page.tsx`；OrderController → OrderServiceImpl |
| `/pay/[orderId]` | 倒计时、付款信息与支付状态轮询；成功后进入订单查询 | `pay/[orderId]/page.tsx`；OrderController 的 status 等接口 |
| `/order/query` | 按订单号或邮箱查询，已付款时请求发货，展示和下载卡密；包含 TXID 补单操作 | `order/query/page.tsx`；OrderController → DeliverServiceImpl / TxidVerifyServiceImpl |
| `/login`、`/register` | 登录注册及验证码等认证交互 | `login/page.tsx`、`register/page.tsx`；AuthController → AuthServiceImpl |
| `/profile` | 登录后的个人信息、密码等账户功能 | `profile/page.tsx`；UserController → UserServiceImpl |
| `/my/orders` | 当前登录账户的订单列表 | `my/orders/page.tsx`；UserController → UserServiceImpl |

注意：购物车的游客识别使用 `X-Session-Token` 等现有流程；它不等于 USER 角色。完整身份与所有权逻辑应继续阅读 CartServiceImpl，不能因为 `/cart/**` 公开就认为所有购物车共用数据。

## 5. 管理后台：菜单、动作与后端对应关系

以下后台页面均要求 ADMIN，页面文件统一为 `apps/web/app` 加路径再加 `/page.tsx`。接口列已包含公网 `/api` 前缀。

| 页面 | 管理功能（当前代码） | 主要接口 | 后端入口 |
| --- | --- | --- | --- |
| `/admin/dashboard` | 统计概览、销售趋势 | GET `/api/admin/dashboard`、`/sales-trend`（后者接在 dashboard 后） | AdminDashboardController → DashboardServiceImpl |
| `/admin/categories` | 分类列表、新增、编辑、删除 | `/api/admin/categories` | AdminCategoryController → CategoryServiceImpl |
| `/admin/products` | 商品列表、新增编辑、上下架、删除、规格和批发规则、图片上传、导入库存 | `/api/admin/products`、`/{id}/specs`、`/{id}/wholesale-rules`；POST `/api/upload/image` | AdminProductController → ProductServiceImpl；UploadController |
| `/admin/card-keys` | 库存概览、卡密列表与导入、导入批次、单个和批量作废 | `/api/admin/card-keys/stock`、`/list`、`/import`、`/import-batches`、`/{id}/invalidate`、`/batch-invalidate` | AdminCardKeyController → AdminCardKeyServiceImpl |
| `/admin/orders` | 全站订单筛选和详情、查看已分配卡密、手动标记付款 | `/api/admin/orders`、`/{id}`、POST `/{id}/mark-paid`；GET `/api/admin/card-keys/by-order/{orderId}` | AdminOrderController → AdminOrderServiceImpl |
| `/admin/users` | 用户名或邮箱关键词搜索、分页、查看角色和积分、启用/禁用 | GET `/api/admin/users`；POST `/{id}/toggle`，正文 is_deleted | AdminUserController → AdminUserServiceImpl |
| `/admin/payment-channels` | 新增编辑删除渠道、启用停用、网关参数 | `/api/admin/payment-channels` | AdminPaymentChannelController → AdminPaymentChannelServiceImpl |
| `/admin/site-config` | 网站配置、维护模式、相关图片 | `/api/admin/site-config`；POST `/maintenance` | AdminSiteConfigController → SiteConfigServiceImpl |
| `/admin/risk` | 风控配置、风险订单列表 | `/api/admin/risk-config`、`/api/admin/risk/flagged-orders` | AdminRiskController → RiskConfigServiceImpl |
| `/admin/txid-reviews` | TXID 审核列表、通过和拒绝 | `/api/admin/txid-reviews`；POST `/{id}/approve`、`/{id}/reject` | AdminTxidReviewController（当前部分逻辑直接操作 Repository） |
| `/admin/operation-logs` | 按人员、动作、对象和日期等筛选操作记录 | GET `/api/admin/operation-logs` | AdminOperationLogController → OperationLogServiceImpl |

表中简写子路径接在同一行对应接口根路径后，除非另写完整路径。页面功能以源码为依据，未逐项执行生产操作验收。

新员工不要把历史“需求示例”当成已实现功能：当前用户实体没有手机号字段，用户列表搜索实际为用户名/邮箱；没有已实现的通用角色编辑或员工权限分配界面。

## 6. 读懂一笔订单：付款与发货分开看

### 6.1 创建与付款

`product-actions.tsx` 或结算页面 → `services/api.ts` → `OrderController` → `OrderServiceImpl`：校验商品、规格、数量、库存和渠道，建立订单与订单项，再由 `PaymentServiceImpl` 调用具体网关。价格由后端业务逻辑处理，不以页面传入金额作为唯一可信来源。

`BepusdtServiceImpl` 对接 USDT 网关；`EpayServiceImpl` 对接易支付。网关把支付结果通知 `PaymentWebhookController`，由 `WebhookServiceImpl` 等代码验证并更新订单。回调入口公开是为了接收网关请求，不表示可以跳过签名及金额等业务校验。

### 6.2 为什么支付成功后会看到“已发货”

当前订单枚举为 `PENDING`、`PAID`、`DELIVERED`、`EXPIRED`。

- `PENDING`：等待付款，超时检查可改为 EXPIRED。
- `PAID`：已确认付款，尚未完成卡密分配。
- `DELIVERED`：已分配卡密，可重复查询已有结果。
- `EXPIRED`：过期；部分补单与人工确认流程可重新确认付款，不能一概等同于永远不可处理。

订单查询页面先请求 query，再对 PAID / DELIVERED 订单请求 deliver。`DeliverServiceImpl` 在 PAID 分支分配卡密、标记售出并更新为 DELIVERED；在 DELIVERED 分支返回已有卡密。因此，本次实付验收中看到的“自动发货”包含查询页面触发的发货操作，不能理解为回调处理器必然立即完成所有库存分配。

并发保护入口：`OrderRepository.findByIdForUpdate` 的订单锁、`CardKeyRepository.findAndLockAvailable` 的 `FOR UPDATE SKIP LOCKED`、发货事务。改动时保留这些数据一致性约束。

人工标记付款或 TXID 审核通过涉及资金状态，当前审核通过代码主要标记 PAID，并不等同于已经成功发货。员工须先核实资金事实，不因用户截图或页面跳转直接放行。

## 7. 数据模型：知道哪类数据归谁管理

| 实体 / 表 | 主要职责 |
| --- | --- |
| User / users | 同一张表保存普通用户和管理员；role 区分身份，isDeleted 当前用于禁用 |
| Category、Product、ProductSpec | 分类、商品和规格；决定展示及销售内容 |
| CardKey / card_keys | 真实交付库存；与产品、规格、订单及订单项关联 |
| Order / orders、OrderItem / order_items | 订单主信息、付款状态及购买明细；游客订单可没有 userId |
| CartItem | 登录用户或游客会话的购物车项 |
| PaymentChannel | 网站侧支付提供商、启用状态及接入配置 |
| WebhookEvent | 支付通知处理记录及幂等相关信息 |
| UnmatchedTransaction | TXID 验证/人工审核相关记录 |
| SiteConfig、PointsLog、OperationLog | 站点配置、积分流水及管理操作记录 |

详细表关系和实现限制见 [数据库说明](database.md)。网站 PostgreSQL 不等于 BEpusdt 的 SQLite；更新网站镜像也不等于修改网关钱包。

## 8. 当前权限与实现边界：入职时必须明确

这些是静态代码发现，不是在生产环境发起攻击或越权测试的结果；本次只写说明，没有更改业务或权限规则。

1. **禁用不保证所有现有 JWT 立即失效。** AdminUserServiceImpl 修改 isDeleted；登录时拒绝禁用账号，但 JwtAuthenticationFilter 仅对携带 ADMIN 角色且路径以 `/api/admin` 开头的请求额外查询数据库状态。普通用户已签发令牌、管理员访问其他路径的状态撤销不能笼统承诺立即生效。改密码或 logout 当前也没有通用 JWT 撤销机制。
2. **公开订单查询不是“仅本人订单”授权。** SecurityConfig 放行 query、deliver、export 等；DeliverServiceImpl 可按订单 ID 或邮箱检索，当前所读实现没有同一用户所有权校验或邮箱验证码挑战。订单号/邮箱不应当作可随意公开的普通数据，尤其结果可能关联卡密。正式上线前需负责人明确游客查单与凭据规则，再补充授权与验证。
3. **所有 ADMIN 共用管理权限。** 后台没有岗位分权；用户禁用服务也未见禁止自我禁用、保护最后管理员的通用检查。发放 ADMIN 账户前应明确授权范围与管理流程。
4. **Mock 回退可能让界面看起来正常。** services/api.ts 的 withMockFallback 对 ApiError 继续抛出，但对网络或其他异常可能返回演示数据；很多页面调用它。仅看到列表或成功提示不能证明后端已保存，联调应核对 Network 响应和数据库/后台记录。
5. **支付状态“刷新”不等于主动查链。** OrderServiceImpl.refreshOrderStatus 当前返回本地 getOrderStatus；不要因刷新按钮存在就承诺它直接查询网关到账。实际付款确认和补单要看回调、网关及 TXID 验证链路。

以上待完善点不是让员工自行在生产绕过规则的操作指南。需要调整授权、游客查单或资金处理策略时，先由负责人确认业务边界。

## 9. 新开发员工推荐阅读顺序

1. 先看本文第 1–5 节，分别用测试环境的游客、USER 和 ADMIN 观察页面；不要为培训修改生产订单或真实支付。
2. 看 `apps/web/app` 的路由与页面，沿 `services/api.ts` 找接口；首页等服务端请求另看 `services/api-server.ts`。
3. 看 `SecurityConfig`、`JwtAuthenticationFilter` 和 `lib/hooks.ts`，区分角色、登录状态与资源所有权。
4. 沿一条商品查询或个人订单请求阅读 Controller → Service → Repository → Entity，理解前后端类型和响应结构。
5. 阅读 OrderServiceImpl → PaymentServiceImpl → WebhookServiceImpl → DeliverServiceImpl，理解支付及发货事务。
6. 阅读 [开发说明](development.md)、[API 约定](api-conventions.md)、[认证说明](authentication.md) 和根 AGENTS.md，再开始需求实现。

改动定位示例：新增后台商品字段，应同时检查商品页面、前端类型/API、AdminProductController、ProductServiceImpl、Product Entity、数据库兼容和测试；不能只改表单。新增员工角色则必须评估完整权限模型，不能只给侧边栏增加一个条件。

## 10. 文档验证与后续维护

本次核对角色枚举、SecurityConfig、JWT 过滤器、登录/用户服务、全部后台菜单及相关 Controller、前台路由、订单查询发货和支付入口。验证文档路径及页面/控制器引用存在，不执行生产付款、删除、禁用等写操作。实际权限安全验收仍需隔离环境中的角色与数据范围测试。

角色、菜单、公开接口、订单领取方式或业务状态变更时同步更新本文；运行状态与云端故障跟踪分别维护在部署手册和任务记录，不与架构分析混为一谈。
