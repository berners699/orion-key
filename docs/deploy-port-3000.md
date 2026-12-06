# 将网站部署到 177.2.18.123:3000

记录时间：2026-12-05。部署方式为 Docker Compose，项目目录 `/opt/orion-cloud`，项目名 `orion-cloud`。本文不记录密码、JWT、数据库口令或卡密密钥。

## 结论

2026-12-06 已用 Docker Compose 把当前代码部署到 `http://177.2.18.123:3000`。公网首页返回 200，经网站转发的商品接口 `code` 为 0。80 端口仍跳转到 `https://yangguo.trade/`，原有 jingfaka 容器保持运行。同日稍后已用本地业务库替换最初的初始化数据，见下文「同步本地数据」。

服务器上原先没有 `/opt/orion-cloud`，也没有本项目的数据库卷，因此最初是一次空库新部署，没有覆盖其他项目的数据。

| 地址 | 部署后结果 |
| --- | --- |
| `http://177.2.18.123:3000/` | HTTP 200 |
| `http://177.2.18.123:3000/api/products?page=1&page_size=1` | HTTP 200，JSON `code` 为 0 |
| `http://177.2.18.123/` | 仍是 HTTP 301，跳到 `https://yangguo.trade/` |
| `http://127.0.0.1:18081/` | jingfaka 仍返回 200 |

## 端口

| 服务 | 宿主机 | 说明 |
| --- | --- | --- |
| web | `3000`，对公网开放 | 浏览器访问 `http://177.2.18.123:3000`。页面里的 `/api/*` 由 Next.js 转发到容器内的 API。 |
| api | `127.0.0.1:8083` | 不开放公网。 |
| postgres | 仅 Docker 网络 | 不映射宿主机端口。 |
| bepusdt | `127.0.0.1:8881` | 不因本次改动开放新端口。原 8080 网关入口保持不动。 |

对应配置在 [deploy/compose.yaml](../deploy/compose.yaml)：网站端口为 `${WEB_PORT:-3000}:3000`。API、数据库和支付网关仍只监听本机或容器网络。

## 以后更新

库里已是 2026-12-06 从本机同步的业务数据。不要执行 `docker compose down -v`，不要用本地 `.env` 覆盖 `/opt/orion-cloud/.env`，不要重新运行 `restore-data.sh`。

1. 在本机、仓库根目录构建 linux/amd64 镜像。2 GiB 内存的服务器不适合在线上编译。

```bash
docker buildx build --platform linux/amd64 \
  -f deploy/Dockerfile.api -t orion-key-api:cloud --load apps/api
docker buildx build --platform linux/amd64 \
  -f Dockerfile.web -t orion-key-web:cloud --load .
```

2. 只导出这两个应用镜像，传到服务器后载入。不要把含数据库备份和 `.env` 的首次安装包再次解压到 `/opt/orion-cloud`。

```bash
docker image save --platform linux/amd64 orion-key-api:cloud orion-key-web:cloud | gzip -1 > orion-app-images.tar.gz
# 上传到服务器 /opt 后：
docker load -i /opt/orion-app-images.tar.gz
```

3. 在服务器 `/opt/orion-cloud/compose.yaml` 中，把 web 的端口改成与仓库一致的 `"${WEB_PORT:-3000}:3000"`。只改这一处端口，保留原有镜像标签、卷和内存限制。

4. 在同一目录的 `.env` 中只改站点地址，保留原有数据库密码和 JWT：

```bash
SITE_URL=http://177.2.18.123:3000
```

若启用挂机卡密，另外确认 `.env` 已有各自独立的 `CARD_LICENSE_ENCRYPTION_KEY` 和 `CARD_LICENSE_API_KEY`。不要把这两项写进文档或聊天。

5. 应用卡密表结构。脚本可重复执行。用应用账号 `orion`，不要用超级用户连接业务库。

```bash
cd /opt/orion-cloud
docker compose exec -T postgres psql -U orion -d orionkey -v ON_ERROR_STOP=1 \
  < migrations/20261205_card_licenses.sql
```

迁移文件来自 [deploy/migrations/20261205_card_licenses.sql](../deploy/migrations/20261205_card_licenses.sql)。服务器上的副本放在 `/opt/orion-cloud/migrations/`。执行前先备份数据库卷。

6. 放行 TCP 3000。宿主机执行 `ufw allow 3000/tcp` 只解决本机防火墙；华纳云安全组也要放行 TCP 3000，否则外网仍会超时。不要为了本次访问开放 5432 或 8083。

7. 内存不足时不要并行拉起四个服务。先确认 postgres 健康，再更新 API，最后只重建 web：

```bash
cd /opt/orion-cloud
docker compose up -d --no-deps --force-recreate --wait --wait-timeout 180 api
docker compose up -d --no-deps --force-recreate --wait --wait-timeout 180 web
```

8. 验收：

```bash
curl --fail --silent --show-error --max-time 20 -o /dev/null -w '本机首页 %{http_code}\n' http://127.0.0.1:3000/
curl --fail --silent --show-error --max-time 20 -o /dev/null -w '公网首页 %{http_code}\n' http://177.2.18.123:3000/
curl --fail --silent --show-error --max-time 15 http://127.0.0.1:8083/api/products?page=1&page_size=1
docker compose ps
```

公网首页应返回 200。商品接口 JSON 的 `code` 应为 0。

## 支付尚未接通

这次是空库，数据库里没有 11 月那套收款地址和渠道令牌。BEpusdt 已在 `127.0.0.1:8881` 启动，但没有改 Nginx，也没有把公网 8080 指到它。80 端口仍属于 `yangguo.trade`。要启用 USDT 收款，需由负责人确认钱包后再配置渠道，回调和支付完成地址应使用 `http://177.2.18.123:3000` 下的路径。

## 2026-12-06 实际执行

1. 本机用 `docker buildx build --platform linux/amd64` 构建 `orion-key-api:cloud` 和 `orion-key-web:cloud`，再经 SSH 传入服务器并 `docker load`。
2. 在服务器拉取 `postgres:18.6` 和 `v03413/bepusdt:latest`，后者标记为 `orion-key-bepusdt:cloud`。
3. 新增 1 GiB 交换文件 `/swapfile`，并写入 `/etc/fstab`。当时可用内存约 1 GiB，同机还跑着 jingfaka。
4. 在 `/opt/orion-cloud` 写入权限 600 的 `.env`。数据库口令、JWT 和两份卡密密钥都在服务器上新生成，没有写进仓库。`SITE_URL` 为 `http://177.2.18.123:3000`。
5. 复制仓库中的 `deploy/compose.yaml`。首次启动 API 时临时使用 `ddl-auto: update`，让 Hibernate 在空库建表；表就绪后改回 `validate` 并重建 API，健康检查通过。
6. 执行 `deploy/migrations/20261205_card_licenses.sql`，再执行 `apps/api/src/main/resources/data.sql` 初始化基础数据。执行后已从服务器删除 `data.sql`。管理员密码已改为 BCrypt，不记录在本文。
7. 按 postgres、api、web、bepusdt 的顺序启动。网站发布在 `0.0.0.0:3000`。API 只在 `127.0.0.1:8083`，数据库不映射端口，BEpusdt 只在 `127.0.0.1:8881`。
8. 没有修改 Nginx，没有改动 jingfaka，没有执行 `docker compose down -v`。

部署后采样：可用内存约 662 MiB，交换区几乎未用。web 106 MiB / 256 MiB，api 315 MiB / 512 MiB，postgres 80 MiB / 256 MiB。

## 2026-12-06 同步本地数据

当天晚些时候，用本机 `orion-key-local-db` 的数据替换了服务器上的初始化空库，并重新构建、上传了 `orion-key-api:cloud` 与 `orion-key-web:cloud`。替换前的服务器库保存在 `/opt/orion-cloud/backups/pre-sync-20261206.dump`，原收款网关库保存在同目录的 `bepusdt-pre-sync.sqlite` 与对应 WAL。没有执行 `docker compose down -v`，没有覆盖 `/opt/orion-cloud/.env`。

同步后公开商品 14 个，另有 4 个已删除商品未在商店展示。用户 1、订单 10、卡密 47、支付渠道 2、扶摇安装包 4。上传目录 7 个文件已写入 `uploads` 卷，站点 Logo 可访问。USDT 渠道的回调改为容器内 `http://api:8083/api/payments/webhook/usdt`，支付完成页改为 `http://177.2.18.123:3000/order/query`。收款网关的 SQLite 与本地钱包、对接令牌一起替换，网关仍只监听 `127.0.0.1:8881`。

`http://yangguo.trade:3000` 是 HTTP，浏览器不提供剪贴板接口。卡密复制在安全上下文失败时改用页面选区复制。同步当时，服务器 `.env` 的 `LOCAL_TEST_AUTO_DELIVERY=true` 让已登录管理员可以购买自动发货商品并直接领取库存卡密。

之后更新代码时仍按上文「以后更新」只替换应用镜像。不要再次用本地备份覆盖这套已经同步过的库，除非负责人明确要求重新迁移。

## 2026-12-06 访客免支付发卡发布

发布 `20261206T050637Z-guest-delivery` 更新了 API 和 Web，并在云站开启 `LOCAL_TEST_GUEST_AUTO_DELIVERY=true`。访客可以从自动发货商品页以 0 元下单并领取库存卡密。现有数据库和 BEpusdt 容器继续运行。镜像和配置回滚依据保存在服务器的 `backups/20261206T050637Z-guest-delivery` 及带同名发布标识的 `rollback-` 镜像标签。

要恢复访客付款，将 `/opt/orion-cloud/.env` 的 `LOCAL_TEST_GUEST_AUTO_DELIVERY` 设为 `false`，然后在该目录执行 `docker compose up -d --no-deps --force-recreate api`。管理员仍由 `LOCAL_TEST_AUTO_DELIVERY` 控制。

## 登录注册的 CORS

`http://yangguo.trade:3000` 和 `http://177.2.18.123:3000` 上的登录、注册是同源 POST，浏览器仍会带上 `Origin`。API 只放行 localhost 时，Spring 返回 `403 Invalid CORS request`，页面提示 Forbidden。

`deploy/compose.yaml` 的 `CORS_ALLOWED_ORIGINS` 已包含上述两个地址。服务器上只重建 API，不改数据库和 `.env` 密钥：

```bash
cd /opt/orion-cloud
docker compose up -d --no-deps --force-recreate api
```

## 回滚网站端口

只撤回 3000 公网发布时，在服务器把 web 端口改回 `127.0.0.1:3000:3000`，再执行：

```bash
cd /opt/orion-cloud
docker compose up -d --no-deps --force-recreate web
```

这不恢复数据库，也不影响 80 端口上的其他站点。
