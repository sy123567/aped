# aped-cloud — AEPDS 微服务版（Spring Boot + Spring Cloud）

AEPDS《航空快递揽收与派送管理系统》从 Node/Express 模块化单体**全量迁移**到 Spring Boot + Spring Cloud 的 Java 工程，与原项目（`~/workspace/aped_midterm/src/`）并列存放，原版不改动、作对照与回退。

## 技术版本

- JDK 21.0.13（`~/workspace/tools/`，运行前 `source ~/workspace/tools/env.sh`）
- Maven 3.9.9
- Spring Boot 3.5.7 / Spring Cloud 2025.0.0

## 模块（14 个）

| 模块 | 端口 | 说明 |
|---|---|---|
| eureka-server | 8761 | 注册中心 |
| gateway-service | 8080 | Spring Cloud Gateway 统一入口 |
| auth-service | 8100 | 登录鉴权 / JWT |
| order-service | 8101 | 订单 |
| customer-service | 8102 | 客户 |
| rate-service | 8103 | 计费/运价 |
| billing-service | 8104 | 账单 |
| dispatch-service | 8105 | 派单引擎 |
| task-service | 8106 | 揽派任务/中转 |
| exception-service | 8107 | 异常定责 |
| claim-service | 8108 | 理赔 |
| track-service | 8109 | 轨迹 |
| report-service | 8110 | 绩效/报表 |
| notify-service | 8111 | 通知 |

## 状态

**全量迁移已完成（批次 0–7 全部验收通过，2026-11-19）。** 总验收：原 `e2e.js` 44 条断言改指向网关、在 Node 完全停机时一次全过（`e2e-final-run.log`）；原前端 14 页指向网关逐页联调通过。分批记录见 `PROGRESS.md`，最终已知口径清单在 PROGRESS 批次 7 节。

## 构建与运行

```bash
source ~/workspace/tools/env.sh
# 1) Maven 依赖中转（构建前必须先跑，见下方“本机坑”）
setsid nohup python3 tools/maven-relay.py > /tmp/maven-relay.log 2>&1 &
# 2) 编译/打包
mvn -B package -DskipTests
# 3) 一键启动全部 14 个 JVM（Eureka 先行、等注册齐、预热；日志在 logs/）
bash start-all.sh
# 停止全部并释放端口
bash stop-all.sh
```

入口与约定：

- 正式入口：`http://localhost:8080/api/**`（与原版 server.js 的 `/api` 挂载一一对应，如登录 `POST /api/auth/login`、健康检查 `GET /api/health`）；前端沿用 `/api` 前缀零改动即可接入（dev 时把 vite proxy 的 target 指向 8080）。
- `/gw/<服务>/**` 调试路由已移除，避免绕过 `/api` 角色门直达服务。
- 账号与原版一致（admin/dispatch/courier/claims/finance/ops + 客户 zhangsan/lisi/wangwu，初始密码 123456）。
- 冷启动慢：14 个 JVM 并发启动单个最长约 150–250 秒，start-all.sh 已含注册等待；启动后先看 `/api/health` 返回 5 个业务域再使用。
- 数据存 MySQL（2026-12-08 起，不再是内存）：12 个业务服务各连一个库（aped_auth / aped_customer / aped_order / aped_rate / aped_billing / aped_dispatch / aped_task / aped_exception / aped_claim / aped_track / aped_report / aped_notify），重启不丢。本地跑之前先保证 MySQL 在 3306 上（见下方 Docker 一节只起 mysql+redis，或自己装 MySQL 后建库）；token 黑名单与 pwdv 放 Redis（6379）。

## Docker 一键部署（2026-12-08）

不用本地装 JDK/Maven/MySQL/Redis，一条命令拉起全部 17 个容器：MySQL 8.0（12 个业务库，首次启动自动建库建账号，见 `docker/mysql/init.sql`）+ Redis 7（token 黑名单 / pwdv）+ RabbitMQ 3.13（管理台 http://localhost:15672，账号 aped/aped123；轨迹与通知经各服务本地 Outbox 投递，带 publisher confirm、消费幂等、重试与死信队列）+ Eureka + 网关 + 12 个微服务。

```bash
cd aped-cloud
docker compose up --build -d     # 首次构建镜像并启动全部 17 个容器
docker compose ps                # 各容器都要 healthy / running
# 等网关健康检查返回 5 个业务域（约 2–4 分钟，JVM 冷启动慢）：
curl -s http://localhost:8080/api/health
# 全流程断言（44 条，须在干净库上跑；先 docker compose down -v 清数据卷再 up）：
node e2e-gateway.js
docker compose logs -f gateway-service   # 看某个服务的日志
docker compose down              # 停掉并删容器（数据卷保留，下次 up 数据还在）
docker compose down -v           # 连数据卷一起删（恢复全新状态，慎用）
```

- 只起中间件、服务本地跑也行：`docker compose up -d mysql redis rabbitmq`，再 `bash start-all.sh`（会预检 3306 / 5672）。`MYSQL_PASSWORD`、`APED_JWT_SECRET`、`APED_INTERNAL_TOKEN` 必须事先设置，未设置则启动失败。
- 端口：默认只把网关 8080 作为业务入口暴露到宿主机。业务服务 8100–8111 只在 compose 内网互通，避免绕过网关直连伪造身份。MySQL 3306（宿主机端口可用 `MYSQL_PORT` 改）、Redis 6379、RabbitMQ 5672/15672 仍暴露，便于本机工具连接；生产部署应再收紧。Eureka 8761 默认不暴露，需要看板时在 compose 里自行打开。
- 密钥：`application.yml`、`docker-compose.yml`、`start-all.sh` 都不提供 JWT / 内部令牌默认值。启动前必须设置 `APED_JWT_SECRET` 与 `APED_INTERNAL_TOKEN`，例如 `APED_JWT_SECRET=... APED_INTERNAL_TOKEN=... docker compose up --build -d`。
- 账号：admin / 123456（其余角色账号与原版一致）。
- 镜像构建：`Dockerfile` 多阶段构建（Maven 打包 + JRE 运行），用 BuildKit 缓存挂载共享 Maven 本地库；各服务用同一个 Dockerfile，只换 `--build-arg MODULE=<服务名>`。构建上下文必须用 `COPY . .`（父 pom 的 `<modules>` 列了全部 14 个模块，只拷父 pom + 当前模块会报子模块不存在、构建失败，2026-12-09 Windows 实测）；不需要的东西由 `.dockerignore` 排除（target/、logs/、perf/ 原始压测数据等）。
- 鉴权与对账测试（不连 MySQL/Redis，Mockito 替身，见 `auth-service/src/test/.../AuthPasswordTest.java` 与 `claim-service/src/test/.../ClaimReconcilerScheduleTest.java`）：改密码后旧 token 立即失效（pwdv 校验）、新密码登录成功、旧密码登录失败、原密码错误/新密码过短被拒、退出登录后旧 token 进黑名单；定时对账 `scheduled()` 每轮跑完更新上轮汇总、`/internal/reconcile/run` 与 `/last` 两个内部接口返回一致。跑法：`mvn -pl auth-service,claim-service -am test -Dtest='AuthPasswordTest,ClaimReconcilerTest,ClaimReconcilerScheduleTest' -DfailIfNoTests=false`（既有 `ClaimReconcilerTest` 19 个用例覆盖对账决策全分支）。
- 容器之间用服务名互相访问（mysql / redis / eureka），Eureka 注册地址与实例主机名由 compose 的环境变量覆盖，application.yml 里的 localhost 默认值只用于本地跑。

## 本机坑（实测，勿删）

1. **Maven 拉不动 Central**：Java wagon 经本机出口代理做 HTTPS CONNECT 会被重置。解法：`tools/maven-relay.py` 在 127.0.0.1:18099 做本地中转（curl 拉取 + 缓存到 `~/workspace/m2cache`），`~/.m2/settings.xml` 已配 mirror `localcache` 指向它。构建前先确认它在跑。
2. **Java 走 IPv4 回环会卡死**：本沙箱 IPv4 loopback 连接能建立但数据被丢弃，Eureka 客户端会卡在 “Getting all instance registry info”。解法：所有 JVM 带 `-Djava.net.preferIPv6Addresses=true`，且各服务 `application.yml` 里 Eureka 地址用 `http://localhost:8761/eureka/`（不要写 127.0.0.1），实例 hostname 用 localhost。
3. 服务启动慢（本机 CPU 弱，单个约 30–45 秒），验收脚本要留足等待。

## 下单容量改造

第 0 步契约（容量口径、8 位订单号、可选 `Idempotency-Key`、同步接口兼容）见 `docs/order-capacity-step0.md`。幂等作用域为 JWT `uid` + 接口范围 + 键，不信任客户端 `X-User-Id`。落单与幂等完成同事务，超时接管后旧请求凭 `owner_token` 作废。

第 1 步：订单号改为 `order_no_seq` 号段表发号（`Asia/Shanghai` 日切，`SO + yyMMdd + 8 位流水`），不再 `COUNT + 1` 撞号重试。

## 进度

见 `PROGRESS.md`（分批验收记录）。总计划：`~/workspace/your_files/aped_SpringCloud全量迁移_实施计划.md`。
