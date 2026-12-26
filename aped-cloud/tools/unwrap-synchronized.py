#!/usr/bin/env python3
"""去掉 synchronized (store.lock) / ClaimStore.lock 包裹，保留内部语句。"""
from pathlib import Path
import re

ROOT = Path("/workspace/aped-cloud")
PAT = re.compile(r"^([ \t]*)synchronized \((?:store\.lock|ClaimStore\.lock)\) \{\s*$")


def unwrap(text: str) -> str:
    lines = text.splitlines(keepends=True)
    out = []
    i = 0
    while i < len(lines):
        m = PAT.match(lines[i].rstrip("\n"))
        if not m:
            out.append(lines[i])
            i += 1
            continue
        indent = m.group(1)
        i += 1
        depth = 1
        block = []
        while i < len(lines) and depth:
            line = lines[i]
            depth += line.count("{") - line.count("}")
            if depth == 0:
                # 丢掉与 synchronized 配对的闭合行
                stripped = line.strip()
                if stripped != "}":
                    # 闭合与其它代码同行，极少见：保留去掉首个 }
                    block.append(line.replace("}", "", 1))
                i += 1
                break
            # 去掉一层缩进（4 空格）若存在
            if line.startswith(indent + "    "):
                block.append(indent + line[len(indent) + 4 :])
            else:
                block.append(line)
            i += 1
        out.extend(block)
    return "".join(out)


def main() -> None:
    for p in ROOT.rglob("*.java"):
        raw = p.read_text()
        if "synchronized (store.lock)" not in raw and "synchronized (ClaimStore.lock)" not in raw:
            continue
        new = unwrap(raw)
        if new != raw:
            p.write_text(new)
            print("unwrapped", p.relative_to(ROOT))


if __name__ == "__main__":
    main()
