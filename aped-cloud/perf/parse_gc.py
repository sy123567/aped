#!/usr/bin/env python3
"""解析 -Xlog:gc* 日志：统计 GC 暂停次数、平均/最大/P99 停顿、总停顿时长、堆占用趋势。

用法：python3 parse_gc.py logs/gc/order-service-gc.log [logs/gc/gateway-service-gc.log ...]
只统计 uptime >= --min-uptime 的暂停（用于排除启动期的 GC，跑压测前先记下各服务当前 uptime）。
输出每份日志一行汇总；另写 <日志>.pauses.csv（每行一个暂停事件：uptime 秒，暂停毫秒）。
只认带 'Pause ' 的行（年轻代/混合/Full GC 的停顿行），行尾 'NNN.NNNms' 即停顿。
堆占用取 'Pause ... 12M->8M(256M)' 里的箭头后数值（GC 后堆占用）做趋势。
"""
import argparse
import re
import statistics
import sys
from pathlib import Path

PAUSE_RE = re.compile(
    r"\[(\d+\.\d+)s\].*?Pause .*? (\d+)M->(\d+)M\((\d+)M\)\s+(\d+\.\d+)ms"
)
PAUSE_NOSIZE_RE = re.compile(r"\[(\d+\.\d+)s\].*?Pause .*?\s(\d+\.\d+)ms")


def parse(path: Path, min_uptime: float):
    pauses = []  # (uptime_s, pause_ms)
    heap_after = []  # (uptime_s, heap_after_MB)
    gc_events = 0
    for line in path.read_text(errors="replace").splitlines():
        m_up = re.search(r"\[(\d+\.\d+)s\]", line)
        uptime = float(m_up.group(1)) if m_up else 0.0
        if "GC(" in line and uptime >= min_uptime:
            gc_events += 1
        m = PAUSE_RE.search(line)
        if m and float(m.group(1)) >= min_uptime:
            pauses.append((float(m.group(1)), float(m.group(5))))
            heap_after.append((float(m.group(1)), int(m.group(3))))
            continue
        m2 = PAUSE_NOSIZE_RE.search(line)
        if m2 and float(m2.group(1)) >= min_uptime:
            pauses.append((float(m2.group(1)), float(m2.group(2))))
    return pauses, heap_after, gc_events


def pctl(sorted_vals, q):
    if not sorted_vals:
        return 0.0
    i = min(len(sorted_vals) - 1, max(0, int(q * len(sorted_vals))))
    return sorted_vals[i]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("logs", nargs="+")
    ap.add_argument("--min-uptime", type=float, default=0.0,
                    help="只统计 uptime >= 该值的暂停（秒）")
    args = ap.parse_args()
    for arg in args.logs:
        path = Path(arg)
        pauses, heap_after, gc_events = parse(path, args.min_uptime)
        ms = sorted(p for _, p in pauses)
        n = len(ms)
        avg = statistics.mean(ms) if ms else 0.0
        mx = max(ms) if ms else 0.0
        total = sum(ms)
        heap_first = heap_after[0][1] if heap_after else None
        heap_last = heap_after[-1][1] if heap_after else None
        print(f"== {path.name} ==")
        print(f"  GC 事件行数: {gc_events}  暂停次数: {n}")
        print(f"  暂停 ms: 平均 {avg:.2f}  最大 {mx:.2f}  P50 {pctl(ms, .5):.2f}  "
              f"P90 {pctl(ms, .9):.2f}  P99 {pctl(ms, .99):.2f}  总停顿 {total:.0f} ms")
        if heap_first is not None:
            print(f"  GC 后堆占用: 首 {heap_first} MB  末 {heap_last} MB  变化 {heap_last - heap_first:+d} MB")
        out = path.with_suffix(".log.pauses.csv")
        with out.open("w") as f:
            f.write("uptime_s,pause_ms\n")
            for t, p in pauses:
                f.write(f"{t:.3f},{p:.3f}\n")
        print(f"  暂停明细: {out}")


if __name__ == "__main__":
    main()
