#!/usr/bin/env bash
# start-all.sh — 一键启动 aped-cloud 全部 14 个 JVM（Eureka + 网关 + 12 个微服务）
# 用法：bash start-all.sh    停止：bash stop-all.sh
# 说明：本机坑（见 README）——JVM 必须带 IPv6 优先参数；堆上限 256m 是本机 14 个 JVM 同跑的实测值。
set -u
cd "$(dirname "$0")"
source ~/workspace/tools/env.sh
# JVM 调优（见 docs/jvm-tuning.md）：堆大小与 GC 参数由环境变量控制，便于压测对比。
#   APED_XMX       堆上限，默认 256m（本机 14 个 JVM 同跑的实测值）
#   APED_GC_OPTS   追加的 GC 参数，如 "-XX:MaxGCPauseMillis=100 -XX:G1NewSizePercent=30"
#   APED_GC_LOG    GC 日志开关，默认 1（-Xlog:gc*，写 logs/gc/<服务>-gc.log，轮转 10×20m）；设 0 关闭
#   APED_ONLY      只启动指定服务（空格分隔，eureka 恒启动）。本机 8GB 内存跑满 14 个 JVM + MySQL + JMeter
#                  会触发 OOM killer（实测压测中杀过 gateway/order-service），压测时只起被测链路上的服务，例如：
#                  APED_ONLY="auth-service order-service customer-service rate-service billing-service dispatch-service task-service notify-service gateway-service"
export JAVA_TOOL_OPTIONS="-Djava.net.preferIPv6Addresses=true -Xmx${APED_XMX:-256m}"
mkdir -p logs

# 本地默认值只在未设置时启用，并打印警告；生产必须显式注入，不会从 application.yml 悄悄回退。
if [ -z "${MYSQL_PASSWORD:-}" ]; then
  export MYSQL_PASSWORD=123456
  echo "警告：未设置 MYSQL_PASSWORD，使用本地默认值" >&2
fi
if [ -z "${APED_JWT_SECRET:-}" ]; then
  export APED_JWT_SECRET=aped-local-dev-jwt-secret-change-me-32b
  echo "警告：未设置 APED_JWT_SECRET，使用本地默认值" >&2
fi
if [ -z "${APED_INTERNAL_TOKEN:-}" ]; then
  export APED_INTERNAL_TOKEN=aped-local-internal-token
  echo "警告：未设置 APED_INTERNAL_TOKEN，使用本地默认值" >&2
fi
export RABBITMQ_USER="${RABBITMQ_USER:-aped}"
export RABBITMQ_PASSWORD="${RABBITMQ_PASSWORD:-aped123}"

# 0) MySQL / RabbitMQ 预检：库与轨迹通知投递都依赖它们。
if ! (exec 3<>/dev/tcp/127.0.0.1/3306) 2>/dev/null; then
  echo "MySQL 未启动（localhost:3306 连不上）。先拉起中间件：docker compose up -d mysql redis rabbitmq" >&2
  exit 1
fi
if ! (exec 3<>/dev/tcp/127.0.0.1/5672) 2>/dev/null; then
  echo "RabbitMQ 未启动（localhost:5672 连不上）。先拉起中间件：docker compose up -d mysql redis rabbitmq" >&2
  exit 1
fi

start() {
  local mod="$1"
  local gc=""
  if [ "${APED_GC_LOG:-1}" = "1" ]; then
    mkdir -p logs/gc
    gc="-Xlog:gc*:file=logs/gc/$mod-gc.log:time,uptime,level,tags:filecount=10,filesize=20m"
  fi
  # shellcheck disable=SC2086
  (setsid nohup java $gc ${APED_GC_OPTS:-} -jar "$mod/target/$mod-1.0.0.jar" > "logs/$mod.log" 2>&1 &)
  echo "started $mod"
}

# 1) 注册中心先行
start eureka-server
for i in $(seq 1 60); do
  sleep 3
  if curl -s -m 2 http://localhost:8761/actuator/health | grep -q UP; then
    echo "eureka UP after $((i * 3))s"
    break
  fi
  if [ "$i" = 60 ]; then echo "eureka 启动超时，看 logs/eureka-server.log"; exit 1; fi
done

# 2) 其余服务并行拉起（默认 13 个；APED_ONLY 指定子集时只起这些）
ALL_SERVICES="auth-service order-service customer-service rate-service billing-service \
         dispatch-service task-service exception-service claim-service \
         track-service report-service notify-service gateway-service"
# shellcheck disable=SC2086
for m in ${APED_ONLY:-$ALL_SERVICES}; do
  start "$m"
done
EXPECTED=$(echo ${APED_ONLY:-$ALL_SERVICES} | wc -w)

# 3) 等全部注册到 Eureka（应用数 = EXPECTED），并用 /api/health 预热网关负载均衡缓存
# 注意：本机 CPU 弱，服务逐个启动要 8-10 分钟；本循环最多等 15 分钟，超时也别直接判死刑——
# 服务仍在后台继续注册，稍后再查 /api/health（2026-12-08 两次实测都出现“等待注册超时”后 1-2 分钟内补齐）。
for i in $(seq 1 300); do
  sleep 3
  n=$(curl -s -m 3 http://localhost:8761/eureka/apps | grep "<name>" | grep -vc MyOwn)
  h=$(curl -s -m 3 http://localhost:8080/api/health | grep -o '"services"' | wc -l)
  if [ "$n" -ge "$EXPECTED" ] && [ "$h" -ge 1 ]; then
    echo "all registered ($n apps) after $((i * 3))s"
    break
  fi
  if [ "$i" = 300 ]; then echo "等待注册超时（当前 $n/$EXPECTED 个应用），看 logs/ 下各服务日志"; exit 1; fi
done

echo "OK: 网关入口 http://localhost:8080/api （健康检查 /api/health，登录 /api/auth/login）"
