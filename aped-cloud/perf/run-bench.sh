#!/usr/bin/env bash
# run-bench.sh — 跑一轮压测并汇总结果
# 用法：bash perf/run-bench.sh <轮次名> [时长秒] [试算线程] [下单线程]
#   例：bash perf/run-bench.sh run-A 300 20 10
# 产物：perf/<轮次名>/results.jtl、gc-<服务>.txt（只含本轮 uptime 内的暂停）、jtl-summary.txt、dispatch.txt
# 前置：后端已用 start-all.sh 启动且 GC 日志开启；JMeter 在 ~/workspace/tools/apache-jmeter-5.6.3。
set -u
cd "$(dirname "$0")/.."
RUN="${1:?轮次名}"; DUR="${2:-300}"; QT="${3:-20}"; OT="${4:-10}"
OUT="perf/$RUN"; mkdir -p "$OUT"
source ~/workspace/tools/env.sh
# 沙箱坑：Java 走 IPv4 回环会被 reset（与 start-all.sh 里 -Djava.net.preferIPv6Addresses=true 同一原因），
# JMeter 也必须带这个参数，否则全部请求报 java.net.SocketException: Connection reset。
# 内存坑：JMeter 默认堆 -Xms1g -Xmx1g，14 个服务 JVM 已占 4.6GB RSS，本机 8GB 会 OOM 杀掉 JMeter；
# 故把 JMeter 堆压到 512m（30 线程小响应够用）。
export JVM_ARGS="-Djava.net.preferIPv6Addresses=true"
export HEAP="-Xms256m -Xmx512m -XX:MaxMetaspaceSize=128m"
JM=~/workspace/tools/apache-jmeter-5.6.3/bin/jmeter

# 1) 记下各服务当前 GC 日志的最后 uptime（本轮起点）
: > "$OUT/uptime-start.txt"
for f in logs/gc/*-gc.log; do
  svc=$(basename "$f" -gc.log)
  last=$(grep -o '\[[0-9.]*s\]' "$f" | tail -1 | tr -d '[]s')
  echo "$svc ${last:-0}" >> "$OUT/uptime-start.txt"
done
echo "起点 uptime 已记：$OUT/uptime-start.txt"

# 2) JMeter 压测（试算 + 下单）
"$JM" -n -t perf/jvm-tuning.jmx -J DURATION="$DUR" -J QUOTE_THREADS="$QT" -J ORDER_THREADS="$OT" \
  -l "$OUT/results.jtl" -j "$OUT/jmeter.log" 2>&1 | tail -5
python3 perf/analyze_jtl.py "$OUT/results.jtl" | tee "$OUT/jtl-summary.txt"

# 3) 派单压测（建单 + 批量派单 + 并发派单）
# 先清掉上一轮的揽收任务：种子数据只有 2 名快递员（各容量 20），未完成的测试任务会占满运力，
# 导致派单报“无可用运力（全部满载）”。本库是压测专用 scratch 库，清任务不影响业务数据。
mysql -u root -p123456 -e "TRUNCATE TABLE aped_task.pickup_tasks;" 2>/dev/null
node perf/dispatch-bench.mjs 2>&1 | tee "$OUT/dispatch.txt"

# 4) 本轮 GC 汇总（只统计起点 uptime 之后的暂停）
: > "$OUT/gc-summary.txt"
while read -r svc start; do
  python3 perf/parse_gc.py --min-uptime "$start" "logs/gc/$svc-gc.log" >> "$OUT/gc-summary.txt"
done < "$OUT/uptime-start.txt"
cat "$OUT/gc-summary.txt"
echo "== 产物在 $OUT =="
