# 挂机卡密生成与授权

## 后台操作

1. 在商品管理中添加或编辑商品，在表单顶部选择「挂机卡密」，然后选择卡密类型。商品名称由类型自动填写，默认月卡。普通商品的名称仍可手动编辑。
2. 点击商品行的钥匙图标，在导入弹窗右上方点击「生成」，系统会立即生成并入库 1 张，默认可激活 1 次。多规格商品先选择库存规格。旧商品按卡名识别类型，例如「日卡」识别为天卡。无法识别时在当前弹窗选择一次类型，首次生成成功后将类型保存到商品。
3. 需要批量或自定义时，展开同一弹窗内的「生成设置」。体验卡可修改有效分钟数，也可调整生成数量、最大激活次数或勾选不限次数。生成结果支持单条复制、复制全部和导出 TXT。清空生成结果只清除当前弹窗的显示。
4. 订单发货后，验证方可调用激活和验证接口。手动导入的旧卡密仍由原发行方管理，生成服务不会替旧卡推断类型或添加授权。

| 类型 | 编码 | 从首次成功激活起计算的有效期 |
| --- | --- | --- |
| 体验卡 | T01 | 默认 60 分钟，可自定义整数分钟 |
| 天卡 | D01 | 24 小时 |
| 周卡 | W07 | 7 天 |
| 月卡 | M30 | 30 天 |
| 季卡 | Q90 | 90 天 |
| 年卡 | Y365 | 365 天 |
| 永久卡 | PER | 无到期时间 |
| 次数卡 | CNT | 无到期时间 |

生成的卡密以服务端保存的授权配置为准。未售生成库存清空后可更换商品卡密类型，已售历史卡密继续使用原配置。

## 接口

后台管理接口使用已有管理员 JWT。

| 方法与路径 | 请求 |
| --- | --- |
| `POST /api/admin/products`、`PUT /api/admin/products/{id}` | 增加可选字段 `card_license_type`。管理端商品查询也返回该字段。 |
| `POST /api/admin/card-keys/generate` | `product_id`、可选 `spec_id`、可选 `card_type`、可选 `trial_minutes`、可选 `max_activations`、`unlimited_activations`、可选 `quantity`。数量默认 1，每批最多 500。次数默认 1。返回本批卡密及生成时的授权状态。 |

集成方的后端通过 HTTPS 请求以下接口，凭据放在 `X-Card-License-Key` 请求头中。请求体使用 JSON。接入方为每次新的业务激活生成并持久保存一个 UUID，重试和后续验证都沿用该 UUID。它是请求编号，不包含用户、设备或机器信息。

| 方法与路径 | 请求与作用 |
| --- | --- |
| `POST /api/card-licenses/activate` | 发送 `card_key` 和 `activation_id`。成功时 `valid` 为 `true`。同一张卡、同一请求编号的重试不会新增激活。 |
| `POST /api/card-licenses/validate` | 发送 `card_key` 和原 `activation_id`，检查已生效授权是否仍有效。省略编号时可用 `can_activate` 查看能否开始一次新激活。查询不消耗次数。 |

两项接口使用统一的 `code`、`message`、`data` 响应。客户端依据 `data.valid` 判断已激活授权，并可读取 `status`、`can_activate`、`card_type`、`duration_minutes`、`max_activations`、`activation_count`、`first_activated_at`、`expires_at`。无值的字段可能省略。时间字段为 UTC ISO 8601，当前时间达到到期时间即失效。

| 状态 | 含义 |
| --- | --- |
| `NOT_FOUND` | 系统中没有此自发卡密 |
| `IN_STOCK` | 仍在库存，等待订单发出 |
| `INVALID` | 已作废 |
| `ACTIVATABLE` | 可开始一次新激活 |
| `ACTIVE` | 请求编号对应的授权仍有效 |
| `EXPIRED` | 已到期 |
| `LIMIT_REACHED` | 已达到上限，不能新增激活。已生效且未到期的原请求编号仍可通过验证。 |

凭据缺失或错误时返回 HTTP 401，请求字段错误时返回 HTTP 400。业务状态通过 HTTP 200 响应中的 `data` 返回。第三方验证方应存储原激活编号，避免把日常授权检查当成新的激活。

## 数据库和部署

- 「挂机卡密」为基础分类。应用启动、开发初始化脚本和生产迁移均会补齐该分类，保留已有同名分类的 ID 和商品关联。生产初始化可以只保留基础数据段。
- [迁移 SQL](../../deploy/migrations/20261205_card_licenses.sql) 为 `products` 增加商品卡密类型，为 `card_keys` 增加摘要及授权字段，为摘要建立全局唯一索引。新表 `card_license_activations` 使用卡密 ID 和请求编号作为主键，引用 `card_keys`。旧记录无需回填。
- PostgreSQL 事务锁保护生成和可能碰撞的手动导入。每张卡的行锁及激活记录的唯一主键保证新激活原子完成。同一事务同时提交次数、日期和请求记录。
- 新卡密使用 Java `SecureRandom` 生成。查询使用 SHA-256 摘要，交付时所需原值使用 AES-GCM 加密保存在原内容字段。旧卡内容格式保留。运行环境应关闭请求体和响应体的日志记录。
- 生产部署使用 Hibernate `validate` 时，在替换后端镜像前由部署人员备份数据库并以应用表所属角色通过 `psql -v ON_ERROR_STOP=1 -f deploy/migrations/20261205_card_licenses.sql` 执行已审核迁移。脚本可重复执行。配置 `CARD_LICENSE_PREFIX`（缺省 `XY`）、`CARD_LICENSE_ENCRYPTION_KEY` 和 `CARD_LICENSE_API_KEY`。两份密钥单独生成并保存在服务端。调整前缀只影响新卡。更换加密密钥前需要迁移已有密文。
- 回滚时保留新增列、索引、表以及密钥。如果尚未生成卡密，可以直接恢复旧版本。若已生成卡密，应保留能读取密文的后端版本用于历史订单和现有授权。旧后端不会解密，直接切回会导致生成卡密无法正常交付。数据库快照恢复需要单独审核期间新增订单和授权，避免覆盖线上交易。

## 验证

`mvn verify` 运行常规测试。PostgreSQL 集成用例使用 `ORION_LICENSE_PG_TEST=true` 和 `SPRING_DATASOURCE_*` 指定专用的空测试库，测试会创建并清理表结构。覆盖批量生成、唯一索引、碰撞重试、订单交付、有效期、永久卡、次数卡、请求重试和并发激活。

## 文件清单

- 前端页面和组件为 `apps/web/app/admin/products/page.tsx`、`apps/web/components/admin/card-license-generator.tsx`，请求与响应类型在 `apps/web/services/api.ts`、`apps/web/types/index.ts`。
- 后端入口为 `AdminCardKeyController`、`CardLicenseController` 和 `SecurityConfig`。授权相关实现位于 `apps/api/src/main/java/com/orionkey/license/`，包含 `CardLicenseType`、`CardLicenseSecret`、`CardLicenseStockLock`、`CardLicenseGenerator`、`CardLicenseAuthorization`、`CardLicenseActivation` 和 `CardLicenseActivationRepository`。
- 既有后端改动涉及 `Product`、`CardKey`、`CardKeyRepository`、`ProductServiceImpl`、`AdminCardKeyServiceImpl`、`DeliverServiceImpl` 和 `EmailServiceImpl`。集成测试为 `apps/api/src/test/java/com/orionkey/CardLicenseIntegrationTests.java`。
- 环境配置涉及 `apps/api/src/main/resources/application.yml`、`.env.example`、`deploy/cloud.env.example`、`deploy/compose.yaml`。部署相关文档和工具为 `deploy/migrations/20261205_card_licenses.sql`、`deploy/package-upload.sh`、`deploy/UPLOAD-GUIDE.md`。架构索引更新于 `docs/architecture/api-conventions.md` 和 `docs/architecture/database.md`。
