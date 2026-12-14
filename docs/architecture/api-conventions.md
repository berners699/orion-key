# API 契约

## 路由与请求

API 的外部前缀是 `/api`，由 Spring Servlet context path 提供，Controller 注解使用相对路径。浏览器优先复用 [services/api.ts](../../apps/web/services/api.ts)，服务端公开接口使用 [api-server.ts](../../apps/web/services/api-server.ts)。前端契约在 [types/index.ts](../../apps/web/types/index.ts)，后端以 Controller、DTO、Map 键及 Jackson 配置为准。

| 域 | 路由族 |
| --- | --- |
| 登录和用户 | `/auth/*`、`/user/*` |
| 公开商品和配置 | `/products`、`/products/{id}`、`/categories`、`/site/config`、`/currencies`、`/payment-channels` |
| 购物车与订单 | `/cart`、`/cart/items`、`/orders` 及其查询、支付状态、补单和交付子路由 |
| 外部回调、上传 | `/payments/webhook/epay`、`/payments/webhook/usdt`、`/upload/image`、`/uploads/**` |
| 管理 | `/admin/*`，部分运营写入带 `@LogOperation` |
| 挂机卡密 | `/card-key-configurations`、[`/admin/card-keys/generate`、`/card-licenses/activate`、`/card-licenses/validate`](card-licenses.md) |
| 扶摇安装包 | 见下方「扶摇安装包」。安装包文件放在上传目录的 `packages` 子目录，表结构见 [部署 SQL](../../deploy/migrations/20261206_client_packages.sql) |

## 扶摇安装包

页面字段对应 `client_packages`。`platform` 取 `WINDOWS`、`ANDROID`、`MACOS`、`IOS`。`status` 取 `PUBLISHED`（已发布，下载页可见）、`TESTING`（测试中，仅管理列表可见）、`OFFLINE`（已下线，停止下载）。`version_name` 是页面上的版本号，`version_code` 是版本 Code。时间字段沿用全站的 `yyyy-MM-dd HH:mm:ss`。

| 页面 | 方法与路径 | 说明 |
| --- | --- | --- |
| 管理端上传 | `POST /api/admin/add-packegs` | 需要管理员 JWT。multipart 必填 `name`、`platform`、`file`、`version_name`、`version_code`、`status`，选填 `changelog`、`force_update`、`min_os`、`internal_note`。兼容旧路径 `POST /api/admin/client-packages`。 |
| 管理端编辑 | `POST /api/admin/client-packages/{id}` | 同上传字段，省略 `file` 可保留原文件，省略 `internal_note` 可保留原备注，传空字符串可清除备注。需要管理员 JWT。 |
| 测试包下载 | `GET /api/admin/client-packages/{id}/file` | 需要管理员 JWT，后台测试版使用此路径。 |
| 管理端列表 | `GET /api/admin/client-packages?platform=IOS&q=120&page=1&page_size=10` | 需要管理员 JWT。按平台筛选，按名称、版本号或版本 Code 搜索。返回 `list`、`pagination` 和各平台 `counts`。列表项含 `id`、`name`、`platform`、`version_name`、`version_code`、`file_size`、`changelog`、`status`、`updated_at`、`download_path`。 |
| 已发布版本历史 | `GET /api/client-packages/releases?page=1&page_size=50` | 保留给已有客户端，只返回已发布版本。 |
| 下载页 | `GET /api/client-packages/latest` | 访客可访问。固定返回四个平台，每项含 `available`、`version_name`、`file_size`、`changelog`、`download_path`。没有已发布版本时 `available` 为 `false`。 |

脚本管理的「复制链接」分享 `/download/{id}`。页面使用 `GET /api/client-packages/{id}` 读取已发布版本的公开信息，用户点击「下载文件」后才访问文件下载接口。未发布、已下线或不存在的版本会显示不可下载提示。

已发布安装包的文件下载地址是 `GET /api/client-packages/{id}/download`。测试中和已下线返回 404。匿名用户只能通过业务接口下载已发布文件。后台上传允许单文件最大 200 MiB。 上传新版本和替换安装包的 POST 由 Next.js 路由逐块转发 multipart 请求给 API。文件大小限制由 Spring 校验，保存接口继续校验管理员身份。

脚本管理的文件选择框可直接选择四个平台的安装包：Windows `.exe` / `.zip`、Android `.apk`、macOS `.dmg` / `.zip`、iOS `.ipa` / `.mobileconfig`。描述文件使用 `application/x-apple-aspen-config` 下载。能唯一识别平台的后缀会自动切换平台；`.zip` 需确认是 Windows 还是 macOS。服务端仍按提交的平台校验文件后缀，不区分大小写。

`client_packages` 使用自增 `bigint` 主键。脚本信息保存在 `name`、`platform`、`version_name`、`version_code`、`changelog` 和 `status`，文件信息保存在 `original_filename`、`stored_filename` 和 `file_size`（字节）。高级设置为 `force_update`、`min_os`、`internal_note`，创建和更新时间为 `created_at`、`updated_at`。最新版按平台筛选已发布记录，再按版本 Code 降序选取。

请求按路由使用 JSON、查询参数或 multipart。浏览器客户端按上下文发送 JWT、`X-Session-Token`、`X-Device-Id`、`X-Turnstile-Token`。购物车会话可能通过响应头返回。下单幂等键使用 JSON 字段 `idempotency_key`。新增或改动接口时检查服务端身份、访客会话和资源授权，维持现有方法和键名。

例如，[`GET /api/products`](../../apps/api/src/main/java/com/orionkey/controller/ProductController.java) 接收可选的 `category_id` 和 `keyword`，默认 `page=1`、`page_size=20`。`POST /api/auth/login` 校验登录 DTO，返回包含 `token` 和 `user` 的 `data`。浏览器和服务端客户端各自实现公开商品查询，修改请求参数时应核对两处。

公开的 `GET /api/card-key-configurations` 按可选的 `keyword` 搜索「挂机卡密」分类中的配置名称，接收 `page` 和 `page_size`，返回 `id`、`title`、`description`、`card_license_type` 及分页信息。访客卡密管理使用该路由族下的专用接口，服务端校验「挂机卡密」分类及配置与卡密的关联。原 `/api/admin/card-keys/*` 继续要求管理员 JWT。

## 免支付发卡测试

设置 `LOCAL_TEST_AUTO_DELIVERY=true` 开启管理员免支付测试。额外设置 `LOCAL_TEST_GUEST_AUTO_DELIVERY=true` 后，未登录访客也可以免支付测试。自动发货商品显示测试说明及 0 元合计。点击「立即购买」从当前环境的对应商品库存分配卡密，再跳转订单查询页。两个开关均默认关闭。

`GET /api/site/config` 分别公布已开启的 `local_test_delivery_enabled` 和 `local_test_guest_delivery_enabled`。页面通过 `POST /api/orders` 提交 `payment_method: "local_test"`。管理员请求按账户校验。访客请求携带 `X-Session-Token`，同会话的相同幂等键返回原订单。后端在同一事务创建订单和分配卡密。成功返回状态为 `DELIVERED` 的 `data.order`，支付信息省略。库存不足时整单回滚。测试订单省略付款时间、购物积分和邮件通知。

只恢复访客付款时关闭 `LOCAL_TEST_GUEST_AUTO_DELIVERY`。同时恢复管理员和访客付款时关闭 `LOCAL_TEST_AUTO_DELIVERY`。本地 `orion-key-local-api` 容器的对应配置项为 `/app/config/local-checkout/application.properties` 中的 `checkout.local-test-guest-delivery` 和 `checkout.local-test-delivery`，修改后重启容器。云站从 `/opt/orion-cloud/.env` 读取环境变量，修改后通过 Compose 重建 API 服务并刷新页面。已登录的普通用户、购物车和常规支付请求继续使用原支付渠道校验。使用现有订单与卡密表，无需迁移。

## 响应和异常

- [ApiResponse](../../apps/api/src/main/java/com/orionkey/common/ApiResponse.java) 的 JSON 包含 `code`、`message`、可选 `data` 和 `params`，`code: 0` 表示成功。当前配置使用 snake_case 和非空序列化。手工 Map 的键需逐项核对，不能依赖命名策略。
- [PageResult](../../apps/api/src/main/java/com/orionkey/common/PageResult.java) 为 `{ list, pagination: { page, page_size, total } }`，API 页码从 1 开始。部分列表和聚合使用各自形状。 `LocalDateTime` 格式是 `yyyy-MM-dd HH:mm:ss`，不带时区偏移，应用配置 Jackson 时区为 `Asia/Shanghai`。
- [ErrorCode](../../apps/api/src/main/java/com/orionkey/constant/ErrorCode.java) 按域分组。通用 100xx、认证 200xx、商品 300xx、订单 400xx、支付 500xx、风控 600xx、管理 700xx。
- [GlobalExceptionHandler](../../apps/api/src/main/java/com/orionkey/exception/GlobalExceptionHandler.java) 把业务异常映射为指定 HTTP 状态，默认 400。参数验证返回 400，认证和授权失败分别返回 401、403，未匹配的接口返回 404，通用异常返回 500。安全过滤链也通过自己的处理器生成响应。Web 客户端分别处理 HTTP 失败和业务码，401 会触发客户端身份清理逻辑，界面错误翻译复用 `getApiErrorMessage`。
- Webhook 使用渠道要求的纯文本应答，卡密导出使用文本附件，上传使用 multipart。修改这些路由时保持既有协议。

新增结构化接口优先显式 DTO、Bean Validation 和稳定错误码。同步前端类型、错误翻译及分页行为。对成功、非法输入、权限与资源归属、重复请求和外部失败补充与变更相称的验证。旧契约或错误码变更需说明兼容方案。
