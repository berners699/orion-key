# 挂机卡密生成与授权

## 后台操作

1. 在「卡密管理」选择「添加卡密」。分类固定为「挂机卡密」。表单提供卡密类型、可编辑的卡密名称和商品简介，默认月卡。
2. 点击列表行的「生成卡密」，再点击「生成」。默认直接发放 1 张卡密。旧配置有多规格时可以选择规格。旧名称「日卡」按天卡识别，无法识别时可在当前弹窗指定类型。
3. 「生成设置」默认展开。体验卡可修改有效分钟数。仅次数卡必填最大激活次数，其他类型不设次数上限。打开弹窗时加载历史列表，生成后刷新第一页，新卡密显示在列表顶部。列表支持单条复制、分页及按页复制和导出 TXT。
4. 新发放的卡密可以立即在扶摇客户端激活。旧接口生成的库存卡密仍按其原发放状态处理。手动导入的旧卡密由原发行方管理。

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

管理列表显示「已发放」「已作废」「已失效」。到期或次数耗尽时显示「已失效」，旧库存及锁定卡也归为当前不可用的「已失效」，仍沿用原订单库存逻辑。公开卡密管理页面可作废已发放卡密。永久删除同时删除激活记录，历史订单无法再查看或导出该卡密。

## 接口

原 `/api/admin/**` 管理接口使用已有管理员 JWT。公开卡密管理使用以下专用路由，仅作用于「挂机卡密」分类。

| 方法与路径 | 作用 |
| --- | --- |
| `GET /api/card-key-configurations`、`POST /api/card-key-configurations` | 搜索或添加配置。添加时可传入自定义 `title`。 |
| `PUT /api/card-key-configurations/{id}`、`GET /api/card-key-configurations/{id}/specs` | 修改配置（含卡密名称）或获取可选规格。 |
| `GET /api/card-key-configurations/{id}/keys`、`POST /api/card-key-configurations/{id}/keys` | 查询完整卡密或生成并直接发放。 |
| `POST /api/card-key-configurations/{id}/keys/{cardId}/invalidate`、`DELETE /api/card-key-configurations/{id}/keys/{cardId}` | 作废或永久删除指定配置下的卡密。 |

| 方法与路径 | 请求 |
| --- | --- |
| `POST /api/admin/products`、`PUT /api/admin/products/{id}` | 增加可选字段 `card_license_type`。管理端商品查询也返回该字段。 |
| `DELETE /api/admin/card-keys/{id}` | 永久删除卡密及激活记录，需管理员权限。 |
| `POST /api/admin/card-keys/generate` | `product_id`、可选 `spec_id`、可选 `card_type`、可选 `trial_minutes`、可选 `max_activations`、`unlimited_activations`、可选 `quantity`、可选 `issue_immediately`。数量默认 1，每批最多 500。次数默认 1。后台页面传 `issue_immediately: true` 直接发放，省略时保持生成库存卡密。 |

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
| `LIMIT_REACHED` | 已达到上限。最后一次激活本身成功，之后验卡返回该状态。原激活请求重试沿用原请求编号，不会重复扣减次数。 |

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

公开卡密配置仅在没有任何卡密记录时允许删除。生成时可提供最多 255 个字符的公开使用人标签，留空则不保存。部署前执行 [新增字段迁移](../../deploy/migrations/20261214_card_assigned_user.sql)。字段可空，回滚时切回旧应用镜像并保留该列，避免丢失已录入的标签。
