#!/usr/bin/env python3
"""把手机端 btsnoop_hci.log 变成可读的耳机连接时序。

用法:
  python parse_btlog.py captures/btsnoop_hci.log              # 时序 + 设备摘要
  python parse_btlog.py cap.log --explore                     # 按 type/opcode/len 聚类，啃未知机型
  python parse_btlog.py cap.log --json > cap.jsonl            # 结构化输出
  python parse_btlog.py cap.log --opcode 0x50                 # 只看某个 opcode
  python parse_btlog.py cap.log --labels labels.json          # 覆盖 opcode 名字表
"""

from __future__ import annotations

import argparse
import json
import sys
from datetime import datetime, timezone
from pathlib import Path

from btsnoop import OPCODES, MESSAGE_TYPES, Analyzer, PSM_NAMES, read_btsnoop


def ts_str(ts: float, base: float) -> str:
    if ts <= 0:
        return "       -"
    return f"{ts - base:8.3f}s"


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="btsnoop -> 小米耳机连接时序")
    ap.add_argument("capture", help="btsnoop_hci.log 路径")
    ap.add_argument("--explore", action="store_true", help="按 (type, opcode, 长度) 聚类，用于未知机型")
    ap.add_argument("--json", action="store_true", help="JSON Lines 输出")
    ap.add_argument("--opcode", type=lambda s: int(s, 0), help="只显示该 opcode（支持 0x50）")
    ap.add_argument("--cid", type=lambda s: int(s, 0), help="只显示该 L2CAP cid（支持 0x40）")
    ap.add_argument("--labels", help="JSON: {\"opcodes\": {\"0x50\": \"名字\"}, \"types\": {...}}")
    ap.add_argument("--head", type=int, default=0, help="只打印前 N 条消息（0=全部）")
    ap.add_argument("--count", action="store_true", help="只输出控制帧条数（给脚本判空用）")
    ap.add_argument("--clock", action="store_true", help="用 HH:MM:SS 显示绝对时间（对账人工操作时间线用）")
    ap.add_argument("--from", dest="t_from", help="只看该时刻之后，格式 HH:MM:SS")
    ap.add_argument("--to", dest="t_to", help="只看该时刻之前，格式 HH:MM:SS")
    ap.add_argument("--bare", action="store_true", help="只打印帧行，不要摘要/通道/事件")
    args = ap.parse_args(argv)

    if args.labels:
        data = json.loads(Path(args.labels).read_text(encoding="utf-8"))
        for k, v in data.get("opcodes", {}).items():
            OPCODES[int(k, 0)] = v
        for k, v in data.get("types", {}).items():
            MESSAGE_TYPES[int(k, 0)] = v

    cap = read_btsnoop(args.capture)
    an = Analyzer(cap)
    msgs = an.messages()
    if args.opcode is not None:
        msgs = [m for m in msgs if m.opcode == args.opcode]
    if args.cid is not None:
        msgs = [m for m in msgs if m.cid == args.cid]
    if args.head:
        msgs = msgs[: args.head]
    base = cap.packets[0].ts if cap.packets else 0.0

    # 挂钟时间过滤：用抓包起始日期 + HH:MM:SS 拼成绝对时间
    day = datetime.fromtimestamp(base, timezone.utc).astimezone().date() if base else None

    def to_epoch(hms: str) -> float:
        h, m, s = (int(x) for x in hms.strip().split(":"))
        naive = datetime.combine(day, datetime.min.time()).replace(hour=h, minute=m, second=s)
        return naive.astimezone().timestamp()

    if args.t_from and day:
        t0 = to_epoch(args.t_from)
        msgs = [m for m in msgs if m.ts >= t0]
    if args.t_to and day:
        t1 = to_epoch(args.t_to)
        msgs = [m for m in msgs if m.ts <= t1]

    def show(ts: float) -> str:
        if args.clock and ts:
            return datetime.fromtimestamp(ts).strftime("%H:%M:%S.%f")[:-3]
        return ts_str(ts, base)

    if args.count:
        print(len(msgs))
        return 0

    if args.json:
        for m in msgs:
            print(
                json.dumps(
                    {
                        "ts": m.ts,
                        "dir": m.direction,
                        "handle": m.handle,
                        "cid": m.cid,
                        "psm": m.psm,
                        "type": m.type_name,
                        "opcode": m.opcode_name,
                        "seq": m.seq,
                        "payload": m.payload.hex(" "),
                    },
                    ensure_ascii=False,
                )
            )
        return 0

    if args.bare:
        for m in msgs:
            print(f"{show(m.ts)} {m}")
        return 0

    print(f"# capture : {cap.path}")
    print(f"# datalink: {cap.datalink}  version: {cap.version}  HCI 包: {len(cap.packets)}")
    if cap.abs_time:
        when = datetime.fromtimestamp(base, timezone.utc).astimezone()
        print(f"# 起始时间: {when:%Y-%m-%d %H:%M:%S} (本机时区)   跨度: {cap.span:.2f}s")
    else:
        print(f"# 起始时间: 抓包内未记录绝对时间   跨度: {cap.span:.2f}s")

    if an.devices:
        print("\n# 设备")
        for addr, d in an.devices.items():
            links = ",".join(f"{k}:{v}" for k, v in d["links"].items()) or "-"
            print(f"  {addr}  {d.get('name') or '<未取名>':<22} links={links}")

    if an.cid_psm:
        print("\n# L2CAP 通道")
        for (handle, cid), psm in sorted(an.cid_psm.items()):
            if cid <= 0x000F:
                continue
            print(f"  handle=0x{handle:04X} cid=0x{cid:04X} psm=0x{psm:04X} ({PSM_NAMES.get(psm, '?')})")

    notes = [(ts, t) for ts, t in an.notes if not t.startswith("L2CAP 建链应答")]
    if notes:
        print("\n# 事件")
        for ts, t in notes[:40]:
            print(f"  {ts_str(ts, base)}  {t}")

    if args.explore:
        print("\n# 聚类（type / opcode / payload 长度 -> 次数, 首帧, 样本）")
        for (mtype, opcode, ln), items in an.unknown_clusters().items():
            tn = MESSAGE_TYPES.get(mtype, f"0x{mtype:02X}")
            on = OPCODES.get(opcode, f"0x{opcode:02X}")
            first = items[0]
            sample = first.payload[:24].hex(" ")
            print(f"  {tn:<15} {on:<20} len={ln:<4} x{len(items):<4} 首帧 {ts_str(first.ts, base)}  {sample}")

    print(f"\n# 控制帧 {len(msgs)} 条")
    for m in msgs:
        print(f"  {show(m.ts)} {m}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
