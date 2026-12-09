# APED JVM 调优报告

> 基线：PR #1 之后的状态（MySQL 持久化 + Redis 黑名单，分支 `feature/mysql-redis-persistence`，commit `a4a0051`）。
> 任务来源：2026-12-08 邮件（JVM 调优跟进）。本 PR 叠在 PR #1 上面，目标分支 `feature/mysql-redis-persistence`。
> 结论先行：**GC 参数调优的效果无法从本轮实测中分离出来**——三轮 300 秒对比都在冷启动 JVM 上跑，
> 轮间差异主要来自 JIT 预热状态和共享沙箱的 CPU 噪声，而非 GC 参数（见 §2.3）。
> 预热后的 600 秒浸泡显示调优配置表现最好（试算 270.7 req/s、P99 189ms，下单 23.4 req/s、P99 1494ms），
> 因此**不能说调优有害，也不能说它有效**；唯一有隔离证据的收益是 **去掉下单全局锁**（jstack 实测的热点），
> 并行下单 30/50 并发零重号（见 §4）。内存上没有发现泄漏或无界增长（见 §3）。

## 0. 环境与方法（先读这节，否则数字对不上）

- 机器：本沙箱，8 GB 内存、1.5 个共享 CPU；MySQL 8.0 + Redis 7.0 本机服务；Java 21（Temurin）、JMeter 5.6.3。
- **只起被测链路上的 10 个 JVM**（`APED_ONLY`，见 `start-all.sh`）：eureka + gateway + auth/order/customer/rate/billing/dispatch/task/notify。
  原因是 14 个 JVM 全起 + MySQL + JMeter 会触发 OOM killer——实测压测中杀过 gateway-service（8080）和 order-service（8101），
  导致一次 300 秒压测只跑了 193 秒、出现 4/0.4% 错误和 85 秒的毛刺延迟（见 `perf/run-A` 被覆盖前的记录）。
  三轮对比（run-A/B/C）都在**同一子集**下跑，轮间可比；但绝对吞吐不能直接等同于 14 JVM 全起时的表现。
- 压测：`perf/run-bench.sh <轮次> <秒> <试算线程> <下单线程>`，JMeter 计划 `perf/jvm-tuning.jmx`
  （试算 20 线程 POST /api/orders/quote，下单 10 线程 POST /api/orders，均为 admin 登录后循环调用），
  随后 `perf/dispatch-bench.mjs`（建单 10 单批量派单 + 4 路×5 单并发派单）。
- 种子数据只有 2 名快递员（各容量 20，总运力 40），上一轮的揽收任务不清空会占满运力导致派单报“无可用运力”；
  `run-bench.sh` 在派单前 `TRUNCATE aped_task.pickup_tasks`，派单量改为批量 10 + 并发 20（合计 30 < 40）。
- GC 日志：`start-all.sh` 默认开 `-Xlog:gc*`（`logs/gc/<服务>-gc.log`，轮转 10×20m），
  由 `APED_XMX` / `APED_GC_OPTS` / `APED_GC_LOG` 三个环境变量控制；解析用 `perf/parse_gc.py`、`perf/analyze_jtl.py`。
- 原始数据：`perf/run-A/`、`perf/run-B/`、`perf/run-C/`、`perf/soak/`（JTL、GC 汇总、jstack、jmap、派单结果）。

## 1. 三轮配置

| 轮次 | 堆与 GC 参数 | 代码 | 说明 |
|---|---|---|---|
| run-A（基线） | `-Xmx256m`，G1 默认 | PR #1 原样 | 当前默认配置 |
| run-B（调优） | `-Xmx512m -XX:MaxGCPauseMillis=100 -XX:G1NewSizePercent=30` | PR #1 原样 | 堆翻倍 + 停顿目标 100ms + 新生代占比 30% |
| run-C（调优+修锁） | 同 run-B | 去掉 `OrderController.create` 的全局 `synchronized (lock)`（§4） | 与 run-B 对比可分离“修锁”的效果 |
| soak | 同 run-C | 同 run-C | 600 秒持续压测 + 堆复查（§3） |

注意：`G1NewSizePercent` 是实验性参数，必须加 `-XX:+UnlockExperimentalVMOptions` 且放在它前面，
否则 JVM 直接拒绝启动（`Error: VM option 'G1NewSizePercent' is experimental...`，第一次调优启动即因此失败，见 §5）。

## 2. GC 与压测对比（300 秒，0 错误，除注明外）

### 2.1 吞吐与延迟

| 指标 | run-A 基线 | run-B 调优 | run-C 调优+修锁 | soak（600 秒，预热后） |
|---|---|---|---|---|
| 试算 POST /api/orders/quote 吞吐 | **209.7 req/s** | 143.5 req/s（−32%） | 118.0 req/s（−44%） | **270.7 req/s** |
| 试算 平均 / P50 / P90 / P99 | 93.1 / 84 / 195 / **418 ms** | 134.8 / 100 / 280 / 593 ms | 165.6 / 114 / 305 / 592 ms | **73.0 / 86 / 105 / 189 ms** |
| 下单 POST /api/orders 吞吐 | **10.2 req/s** | 5.8 req/s（−43%） | 10.0 req/s（−2%） | **23.4 req/s** |
| 下单 平均 / P50 / P90 / P99 | 961.8 / 809 / 1878 / **2822 ms** | 1675.3 / 1598 / 2900 / 3887 ms | 975.2 / 796 / 1810 / 3327 ms | **423.2 / 315 / 795 / 1494 ms** |
| 派单 批量 10 单 | 4593 ms | 5388 ms | 4235 ms | **753 ms** |
| 派单 并发 4 路×5 单 | 1589 ms | 1254 ms | 1665 ms | 1710 ms |
| 错误率 | 0%（63262 试算 + 3073 下单） | 0%（43714 + 1764） | 0%（35563 + 3030） | 0%（162810 + 14068） |

> soak 为 600 秒、其余为 300 秒；soak 的 JVM 已预热（自启动起累计跑了约 35 分钟压测），三轮 300 秒的 JVM 都是重启后约 5 分钟即开测（冷启动）。
> 因此 soak 与三轮之间**不能直接比配置**，只能比“预热状态”。见 §2.3。

### 2.2 GC 停顿（压测窗口内，`--min-uptime` 已排除启动期 GC）

| 服务 | run-A 次数 / 平均 / 最大 / P99 / 总停顿 | run-B | run-C |
|---|---|---|---|
| order-service | 227 / 30.5 / 169.7 / 113.6 / 6915 ms | 94 / 65.1 / 306.4 / 306.4 / 6115 ms | 130 / 49.6 / 187.5 / 181.9 / 6446 ms |
| gateway-service | 225 / 37.8 / 181.2 / 168.0 / 8495 ms | 89 / 58.8 / 292.4 / 292.4 / 5234 ms | 69 / 78.0 / 300.9 / 300.9 / 5385 ms |
| rate-service | 177 / 39.8 / 263.4 / 200.0 / 7043 ms | 60 / 69.1 / 304.9 / 304.9 / 4144 ms | 64 / 74.1 / 317.9 / 317.9 / 4742 ms |
| billing/customer | 0 次停顿 | 0 次 | 0 次 |
| task-service | 5 / 28.9 / 103.2 / — / 145 ms | 3 / 96.6 / 272.2 / — / 290 ms | 3 / 44.1 / 111.5 / — / 132 ms |

### 2.3 结论：GC 调优的效果被预热和噪声淹没，无法定论（诚实结论）

- 三轮 300 秒对比有个方法论缺陷：**每轮开始前都重启了服务栈，JVM 都是冷启动**（重启后约 5 分钟即开测，
  JIT 还没充分预热、MySQL 缓冲池也没热透）。三轮的差异因此混杂了预热状态，不能干净地归因到 GC 参数。
- 证据：同一套调优配置，冷启动的 run-C 试算只有 118.0 req/s、P99 592ms，
  而预热后的 soak（600 秒，JVM 自启动起累计已跑约 35 分钟压测）试算 **270.7 req/s、P99 189ms**，
  下单 **23.4 req/s、P99 1494ms**，派单批量 10 单 **753ms**——全部是四轮里最好的数字，甚至好于冷启动的基线 run-A。
  GC 停顿在 soak 里也是最好的：order-service 平均 23.4ms、P99 118.9ms、总停顿 6658ms/600 秒，
  gateway 平均 35.3ms、P99 99.2ms；堆占用 flat（order-service GC 后堆 48 → 48MB，见 §3.3）。
- 所以**不能说“调优让吞吐掉了 30%”**（那是冷启动噪声），也**不能说“调优有效”**（soak 的好成绩可能是预热，
  不是 GC 参数；没有“预热后的基线配置”作对照）。严谨的 A/B 需要：先预热 10 分钟以上，再在同一预热状态下换配置对比。
  本轮没做到这一点——这是本 PR 方法论上最大的缺口，留待后续（见 §6）。
- 能确定的有两点：① `MaxGCPauseMillis=100` 在冷启动轮次里没守住（最大停顿 306ms），在预热后的 soak 里
  gateway P99 99.2ms 刚好压线、order-service P99 118.9ms 仍超——在这台 1.5 核机器上 100ms 目标偏紧；
  ② 各服务活堆只有约 40–60MB（§3），256m 堆本来就绰绰有余，GC 从来不是瓶颈，
  瓶颈在 CPU（1.5 核跑 10 个 JVM + MySQL）和 Feign/DB 往返。
- **建议**：生产/演示环境保持 `-Xmx256m` 默认即可；`start-all.sh` 的 `APED_XMX` / `APED_GC_OPTS` 已保留为调参入口，
  以后要在目标机器上、充分预热后重测再定参数。

## 3. 内存排查：没有发现泄漏或无界增长

### 3.1 代码核查（PR #1 之后还剩什么）

- 邮件里点的 `AuthController` token 黑名单：PR #1 已改到 Redis。现代码 `TokenRevocation.java` 里
  `REVOKED` ConcurrentHashMap 只是 **Redis 不可用时的本地兜底**，正常路径（Redis 正常）不往里写，
  且读时做懒过期清理。残留缺口：Redis 宕机期间写入、且之后再也没被查过的 token 会一直留在 map 里——
  需要一次周期清理才能彻底封口，见 §6（未修，影响极小：只发生在 Redis 宕机窗口）。
- `synchronized (store.lock)` **仍然存在**：billing-service（`BillingController`、`InternalDataController`、`WaybillController`）
  和 claim-service（`ClaimController`）。store 现在是 JPA，后台是 DB，锁护的是“读-改-写再 save”的序列。
  但 jstack 显示 billing 在压测下 **0 个 BLOCKED 线程**（§4），不是热点，故未动；claim-service 不在被测链路上，未压测。
- 其余 `*Store.java` 里没有常驻内存 Map（只有方法内临时 ArrayList/LinkedHashMap）；静态集合全是不可变 `Map.of`/`List.of`。
  **结论：除上述 Redis 兜底残留外，没有无界内存结构。**

### 3.2 压测前后堆对比（run-C，调优+修锁配置）

| 服务 | 压测前 jmap -histo | 压测后 jmap -histo | 压测后 jmap -histo:live（强制 Full GC 后） |
|---|---|---|---|
| order-service | 1,253,793 对象 / 71.7 MB | 2,535,908 对象 / 124.5 MB | **1,010,214 对象 / 51.4 MB** |
| gateway-service | 1,097,341 对象 / 59.9 MB | 832,017 对象 / 39.4 MB | — |

- 非 live 直方图在压测后变大（order-service 71.7 → 124.5MB）是**未回收的垃圾**：
  新生代放大到 30% 后，大量短命对象（JSON 解析、Feign 响应、MySQL `ResultSetImpl` 曾达 1041 个实例）堆在年轻代等回收。
  强制 Full GC 后活堆只有 **51.4MB**，且直方图前列是 `[B` / `String` / `ConcurrentHashMap$Node` 等常规 churn，
  没有哪个业务类异常膨胀。**没有泄漏证据。**
- GC 日志里 order-service“GC 后堆占用”在 run-C 窗口内 58 → 99MB（+41MB），与上述结论一致：
  那是 GC 后存活集（含 Survivor 区暂留对象）的爬升，Full GC 后回落到 51MB，不是单调泄漏。
- soak（600 秒持续压测，见 §3.3）后复查：order-service `jmap -histo:live` 活堆 **42.2MB**（run-C 后为 51.4MB），
  不升反降；GC 后堆占用在 600 秒窗口内 flat（48 → 48MB）。**长时间压测后堆没有增长，无泄漏。**

### 3.3 600 秒浸泡

- 配置：调优 + 修锁（同 run-C），JVM 自启动起累计已跑约 35 分钟压测（预热充分）；JMeter 20 试算线程 + 10 下单线程，600 秒。
- 结果：试算 162,810 样本、0 错误、**270.7 req/s**、平均 73.0ms、P99 **189ms**；下单 14,068 样本、0 错误、**23.4 req/s**、
  平均 423.2ms、P99 **1494ms**；派单批量 10 单 753ms、并发 4 路×5 单 1710ms（全部派单成功）。
  四轮里最好的成绩——但这是预热后的成绩，不能直接说成“调优配置优于基线”，见 §2.3。
- GC：order-service 285 次停顿、平均 23.4ms、最大 181.6ms、P99 118.9ms，总停顿 6658ms；GC 后堆 **48 → 48MB（+0MB）**；
  gateway 231 次、平均 35.3ms、P99 99.2ms，堆 32 → 35MB；rate-service 320 次、平均 37.1ms、P99 175.6ms，堆 36 → 36MB。
- 堆复查：浸泡后 `jmap -histo:live` order-service 活堆 **42.2MB**（浸泡前 51.4MB），600 秒持续压测后堆没有增长；
  全库订单号重复分组仍为 **0**（累计 24,000+ 个订单，含浸泡新增的 14,068 单）。

## 4. 线程与锁：下单全局锁是真热点，已修复

### 4.1 jstack 实测（run-B 压测中，3 次快照、间隔 30 秒）

- order-service：每次快照 **7–8 个线程 BLOCKED**，全部卡在同一个 monitor（`0x00000000e3600000`）上，
  栈顶均为 `OrderController.create(OrderController.java:220)`，即：
  ```java
  synchronized (lock) {           // OrderController 第 43 行的全局锁
      String orderNo = store.nextOrderNo();  // COUNT(*) 当日订单数 + 1（一次 DB 往返）
      ...建 Order 实体...
      order = OrderStore.toMap(store.save(entity));  // INSERT（又一次 DB 往返）
  }
  ```
  10 个下单线程里 7 个在排队等这把锁。锁内含两次 DB 往返，持有时间长，是串行化瓶颈。
- billing-service：3 次快照 **0 个 BLOCKED 线程**——它的 `synchronized (store.lock)` 在本负载下不是热点，未动。

### 4.2 修复：唯一约束 + 重试，取代全局锁

`order_no` 列有唯一约束（实体 `@Column(unique = true)`，MySQL `UNIQUE KEY` 已验证），
`OrderStore.save()` 带 `@Transactional`，撞约束时异常在 save 内抛出。改法：

```java
for (int attempt = 0; attempt < 20 && order == null; attempt++) {
    String orderNo = store.nextOrderNo();
    Order entity = new Order(); /* 同前填字段 */;
    try {
        order = OrderStore.toMap(store.save(entity));
    } catch (DataIntegrityViolationException e) {
        // 撞号：另一线程已先入库同一订单号；随机退避 5–50ms 后重新计数再试
        Thread.sleep(ThreadLocalRandom.current().nextInt(5, 50));
    }
}
if (order == null) return fail("下单繁忙，请稍后重试", HttpStatus.SERVICE_UNAVAILABLE);
```

- 第一版只重试 5 次、无退避：30 并发下单只成功 17 单、13 单报 503——
  30 个线程同时读到同一 COUNT、同时算出同一号，每轮只放行 1 个，5 轮不够。
  加随机退避 + 20 次重试后通过（见 §4.3）。教训：计数生成号在高并发下必然撞号，重试必须带退避打散。
- `lock` 字段已删除。billing/claim 的 `synchronized (store.lock)` 未动（无 contention 证据）。

### 4.3 验证

- 回归测试 `perf/concurrent-order-test.mjs`（30 并发、50 并发各一次，Node 直调网关）：
  **30/30 成功、50/50 成功，重复订单号 0**；DB 全量检查：10,177 个订单中重复 `order_no` 的分组为 0。
- 全量 e2e `e2e-gateway.js` 在 14 JVM 全栈上 **44/44 通过**（下单→试算→派单→接单→揽收→中转→派件→签收→账单→异常→理赔→绩效→报表），
  证明修锁没有破坏业务流（修锁后的 order-service jar 参与了本次 e2e；跑之前全栈重启约 5 分钟完成注册）。
- 300 秒压测对比（run-B → run-C，同一 GC 配置，只差修锁）：
  下单吞吐 5.8 → **10.0 req/s**，平均 1675.3 → **975.2 ms**，P50 1598 → **796 ms**。
  但注意：run-A（基线、有锁）下单吞吐是 10.2 req/s、平均 961.8 ms——
  **修锁没有让下单比基线更快**，只是把 run-B 的下滑拉回基线水平；且两轮都是冷启动，轮间噪声大，
  吞吐恢复不能全部归因于修锁。修锁最硬的证据是 jstack 热点本身（§4.1）和并发测试（§4.3 上一条），
  不是吞吐数字。run-C 下单 P99 为 3327 ms（基线 2822 ms），仍有毛刺，瓶颈在别处（CPU + DB），不在锁上。
- 试算吞吐在 run-C 继续下滑（118.0 req/s）与修锁无关（试算不走下单锁），见 §2.3 的冷启动/噪声说明；
  预热后的 soak 试算 270.7 req/s 说明这一下滑不是配置回归。

## 5. 失败与未达预期的尝试（没有隐瞒）

1. **14 JVM 全起压测跑不起来**：OOM killer 在压测中杀掉 gateway 和 order-service，
   一次 run-A 只跑了 193 秒、错误率 0.4%、最大延迟 85 秒。改走 10 JVM 子集（`APED_ONLY`）后三轮全部 0 错误跑满 300 秒。
   教训：8GB 沙箱跑 14 个 JVM + MySQL + JMeter 已到内存上限，压测前必须先算内存账。
2. **JMeter 沙箱 IPv4 回环 bug**：JMeter 不带 `-Djava.net.preferIPv6Addresses=true` 时走 127.0.0.1 会 `Connection reset`，
   第一轮 run-A 5939 个样本 100% 失败；`run-bench.sh` 已强制 `JVM_ARGS` 带该参数（与 PR #1 修 MySQL `bind-address` 是同一根因）。
3. **JMeter 默认堆 1GB 被 OOM killer 杀掉**：`run-bench.sh` 已把 JMeter 堆压到 `-Xms256m -Xmx512m -XX:MaxMetaspaceSize=128m`。
4. **调优启动失败一次**：`G1NewSizePercent` 需 `-XX:+UnlockExperimentalVMOptions` 且在前，否则 JVM 拒绝启动。
5. **GC 调优无定论**（§2.3）：三轮冷启动对比不能分离 GC 参数的效果；预热后的 soak 成绩最好，
   但缺少“预热后的基线配置”作对照。方法论缺口已记入 §6。
6. **修锁第一版重试不足**：5 次无退避重试在 30 并发下 13/30 失败（§4.2），改 20 次 + 随机退避后通过。
8. **Docker 修复（2026-12-09，宋研 Windows 实测后补）**：`Dockerfile` 原先只拷父 pom + 当前模块，父 pom 的 `<modules>` 列了全部 14 个模块，构建报子模块不存在；改成 `COPY . .`（`.dockerignore` 排除 target/、logs/、perf/ 等），宋研本地验证 17 个容器全 healthy、e2e 44/44、登出旧 token 401、down/up 后数据仍在。容器数统一为 17（README 与 compose 注释原先写 18 是错的）；宿主机 MySQL 端口改成 `${MYSQL_PORT:-3306}:3306` 可配置。沙箱内核仍拦容器启动，`docker compose up -d --build` 在本机仍跑不起来，须在真机或 CI 上再跑一次。

## 6. 未修的已知缺口

- `TokenRevocation` 本地兜底 map 在 Redis 宕机窗口内写入、且永不复查的 token 会残留——需一次周期清理（小改动，建议跟 PR #1 的 Redis 收尾一起做）。
- billing/claim-service 的 `synchronized (store.lock)` 仍在：本负载下无 contention 证据，未动；高并发下建议同样改为唯一约束 + 重试。
- **GC 对比方法论缺口**：三轮 300 秒对比都在冷启动 JVM 上跑，GC 参数的效果没分离出来。
  后续应在目标机器上、每轮先预热 10 分钟以上，再在同一预热状态下对比 `-Xmx256m` 默认 vs 调优配置，各跑 2–3 次取中位数。

## 7. 复现步骤

```bash
# 1) 准备中间件（本机 MySQL/Redis 已起；库按 docker/mysql/init.sql 建，root/123456）
# 2) 构建
source ~/workspace/tools/env.sh
mvn clean package -DskipTests -Dmaven.repo.local=/home/hatch/.m2/repository -s /home/hatch/.m2/settings.xml
# 3) 启动（基线）
APED_XMX=256m APED_ONLY="auth-service order-service customer-service rate-service billing-service dispatch-service task-service notify-service gateway-service" bash start-all.sh
#    调优配置：
APED_XMX=512m APED_GC_OPTS="-XX:+UnlockExperimentalVMOptions -XX:MaxGCPauseMillis=100 -XX:G1NewSizePercent=30" APED_ONLY="..." bash start-all.sh
# 4) 压测一轮（300 秒）
bash perf/run-bench.sh run-X 300 20 10
#    只看 JMeter：JVM_ARGS="-Djava.net.preferIPv6Addresses=true" HEAP="-Xms256m -Xmx512m -XX:MaxMetaspaceSize=128m" \
#      ~/workspace/tools/apache-jmeter-5.6.3/bin/jmeter -n -t perf/jvm-tuning.jmx -J DURATION=300 -J QUOTE_THREADS=20 -J ORDER_THREADS=10 -l perf/run-X/results.jtl
# 5) 并发下单回归测试
node perf/concurrent-order-test.mjs 30
# 6) 堆快照
jmap -histo <pid>            # 全部对象（含垃圾）
jmap -histo:live <pid>       # 强制 Full GC 后只看存活对象
jstack <pid>                 # 线程快照，查 BLOCKED
```

## 8. 改动清单

- `order-service/.../OrderController.java`：去掉下单全局 `synchronized (lock)`，改唯一约束 + 20 次随机退避重试；删 `lock` 字段。
- `start-all.sh`：`APED_XMX` / `APED_GC_OPTS` / `APED_GC_LOG`（GC 日志与调参入口）+ `APED_ONLY`（子集启动，压测必需）+ 注册等待放宽到 15 分钟。
- `perf/` 新增：`jvm-tuning.jmx`（JMeter 压测计划）、`run-bench.sh`（一键跑一轮：JMeter + 派单 + GC 解析）、
  `dispatch-bench.mjs`（派单压测）、`concurrent-order-test.mjs`（并发下单回归）、`parse_gc.py`、`analyze_jtl.py`。
- `docs/jvm-tuning.md`：本文档。
- 原始数据：`perf/run-A/`、`perf/run-B/`、`perf/run-C/`、`perf/soak/`。
