#!/usr/bin/env python3
"""分析 JMeter JTL（CSV）：按 label 输出样本数、错误率、吞吐、平均/P50/P90/P99/最大延迟。

用法：python3 analyze_jtl.py perf/run-A/results.jtl
JTL 须是 CSV 格式（含 timeStamp,elapsed,label,responseCode,success 字段）。
"""
import csv
import statistics
import sys
from collections import defaultdict


def pctl(sorted_vals, q):
    if not sorted_vals:
        return 0
    i = min(len(sorted_vals) - 1, max(0, int(q * len(sorted_vals))))
    return sorted_vals[i]


def main():
    if len(sys.argv) < 2:
        print("用法: analyze_jtl.py <results.jtl>", file=sys.stderr)
        sys.exit(2)
    rows = defaultdict(list)
    errors = defaultdict(int)
    stamps = []
    with open(sys.argv[1], newline="") as f:
        r = csv.DictReader(f)
        for row in r:
            label = row["label"]
            rows[label].append(int(row["elapsed"]))
            stamps.append(int(row["timeStamp"]))
            if row["success"].lower() != "true":
                errors[label] += 1
    if not stamps:
        print("JTL 为空")
        return
    duration_s = (max(stamps) - min(stamps)) / 1000.0 or 1.0
    print(f"总时长约 {duration_s:.0f} 秒")
    for label in sorted(rows):
        vals = sorted(rows[label])
        n = len(vals)
        err = errors[label]
        print(f"== {label} ==")
        print(f"  样本 {n}  错误 {err} ({err / n * 100:.2f}%)  吞吐 {n / duration_s:.1f} req/s")
        print(f"  延迟 ms: 平均 {statistics.mean(vals):.1f}  P50 {pctl(vals, .5)}  "
              f"P90 {pctl(vals, .9)}  P99 {pctl(vals, .99)}  最大 {vals[-1]}")


if __name__ == "__main__":
    main()
