#!/usr/bin/env python3
"""把一份 btsnoop 的控制帧读成「功能表」：谁发了什么、配置 id 是什么、取过哪些值。

  python analyze.py captures\\A-pair\\btsnoop_hci.log
  python analyze.py capture.log --seq 30        # 再附前 30 条的紧凑时序

TLV 结构（本机实测，Redmi Buds 8 Pro）：
    长度(1B) | 类别(1B) | 内容
      类别 0x00 -> 内容 = 配置 id(1B) + 值
      类别 0x01 -> 内容 = 设备信息各字段（字符串/版本）
      类别 0x04 -> 内容 = ANC 模式（00 关 / 01 透传 / 02 降噪）
一条消息的 payload 里可以串联多个 TLV。
"""

from __future__ import annotations

import argparse
import collections
import struct
import sys

from btsnoop import Analyzer, MSG_HEADER, read_btsnoop

TYPE_NAME = {0xC4: "PHONE", 0x04: "RESP", 0xC0: "EARBUD", 0xC7: "NOTIFY"}

OPCODE_NAME = {
    0x02: "GET_DEVICE_INFO",
    0x07: "OP_07(8Pro 新增)",
    0x08: "ANC",
    0x09: "GET_DEVICE_RUN_INFO",
    0x0E: "REPORT_STATUS",
    0x50: "AUTH_CHALLENGE",
    0x51: "AUTH_CONFIRM",
    0xF2: "SET_CONFIG",
    0xF3: "GET_CONFIG",
    0xF4: "NOTIFY_CONFIG",
}

# 5 Pro 的名字表（refs/gadgetbridge/.../prefs/Configuration.java）
CONFIG_NAME = {
    0x02: "GESTURES 手势",
    0x03: "AUTO_ANSWER 自动接听",
    0x04: "DOUBLE_CONNECTION 双设备连接",
    0x06: "EAR_DETECTION 入耳检测",
    0x07: "EQ_PRESET EQ 预设",
    0x0A: "LONG_GESTURES 长按手势",
    0x0B: "EFFECT_STRENGTH 强度(ANC/透传)",
    0x25: "ADAPTIVE_ANC 自适应降噪",
    0x29: "ADAPTIVE_SOUND 自适应音效",
    0x37: "EQ_CURVE EQ 曲线",
    0x3B: "CUSTOMIZED_ANC 自定义降噪",
}
# 8 Pro 上出现、5 Pro 表里没有的 id —— 名字待 A/B 实验确认
NEW_ID_HINT = {
    0x0C: "8Pro 新增",
    0x28: "8Pro 新增",
    0x5D: "8Pro 新增",
    0x64: "电池/电量?",
    0x66: "8Pro 新增",
    0x67: "8Pro 新增",
    0x76: "8Pro 新增",
}


def tlvs(payload: bytes):
    """切 [len][cat][body]。返回 (cat, id, value) 列表，id 只在 cat==0 时有效。"""
    out = []
    i = 0
    while i + 2 <= len(payload):
        ln = payload[i]
        if ln == 0 or i + 1 + ln > len(payload):
            break
        body = payload[i + 1 : i + 1 + ln]
        cat = body[0]
        ident = body[1] if (cat == 0x00 and len(body) >= 2) else None
        value = body[2:] if ident is not None else body[1:]
        out.append((cat, ident, value))
        i += 1 + ln
    return out


def main(argv=None) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("capture")
    ap.add_argument("--seq", type=int, default=0, help="再打印前 N 条的紧凑时序")
    ap.add_argument("--raw", type=int, default=0, help="打印前 N 个含控制帧的 ACL 包原始头部（排查 cid 用）")
    args = ap.parse_args(argv)

    an = Analyzer(read_btsnoop(args.capture))
    msgs = an.messages()
    if not msgs:
        print("没有控制帧。先确认耳机连上了。")
        return 1
    base = msgs[0].ts

    print(f"# {args.capture}")
    print(f"# 控制帧 {len(msgs)} 条，跨度 {msgs[-1].ts - base:.1f}s")

    print("\n## 方向 / L2CAP 通道")
    for (d, cid), n in collections.Counter((m.direction, m.cid) for m in msgs).most_common():
        print(f"   {d}  cid=0x{cid:04X}  {n} 条")

    print("\n## 谁发什么")
    for (d, t, op), n in sorted(
        collections.Counter((m.direction, m.mtype, m.opcode) for m in msgs).items(),
        key=lambda kv: (kv[0][1], kv[0][2], kv[0][0]),
    ):
        print(f"   {TYPE_NAME.get(t, hex(t)):<7} {OPCODE_NAME.get(op, f'0x{op:02X}'):<22} {n:>3} 条")

    print("\n## 配置 id 清单（类别 0x00）")
    table: dict[int, collections.Counter] = collections.defaultdict(collections.Counter)
    for m in msgs:
        for cat, ident, value in tlvs(m.payload):
            if cat == 0x00 and ident is not None:
                table[ident][value.hex()] += 1
    for ident in sorted(table):
        name = CONFIG_NAME.get(ident) or NEW_ID_HINT.get(ident, "未知")
        vals = ", ".join(f"{v}×{n}" if v else f"<空>×{n}" for v, n in table[ident].most_common(6))
        print(f"   0x{ident:02X}  {name:<26} 值: {vals}")

    strings = set()
    for m in msgs:
        for cat, ident, value in tlvs(m.payload):
            body = (bytes([ident]) if ident is not None else b"") + value
            if cat == 0x00 and len(body) >= 4 and all(32 <= b < 127 for b in body):
                strings.add(body.decode())
    if strings:
        print("\n## 内嵌字符串（类别 0x00 的文本字段）")
        for s in sorted(strings):
            print(f"   {s!r}")

    print("\n## ANC / 状态（类别 0x04）")
    anc = collections.Counter()
    for m in msgs:
        for cat, _ident, value in tlvs(m.payload):
            if cat == 0x04:
                anc[value.hex()] += 1
    mode_name = {"00": "关闭", "01": "通透", "02": "降噪"}
    for v, n in anc.most_common():
        print(f"   模式 {v} ({mode_name.get(v, '?')})  ×{n}")

    if args.raw:
        print(f"\n## 原始 ACL（前 {args.raw} 个带 FE DC BA 的包）")
        shown = 0
        for p in an.cap.packets:
            if p.ptype != 0x02 or MSG_HEADER not in p.raw:
                continue
            hdr, dlen = struct.unpack_from("<HH", p.raw, 0)
            data = p.raw[4 : 4 + dlen]
            l2len, cid = struct.unpack_from("<HH", data, 0) if len(data) >= 4 else (None, None)
            print(f"   {p.direction} handle=0x{hdr & 0x0FFF:04X} pb={(hdr >> 12) & 3} dlen={dlen} "
                  f"l2cap_len={l2len} cid=0x{cid:04X}  head={data[:12].hex(' ')}")
            shown += 1
            if shown >= args.raw:
                break

    if args.seq:
        print(f"\n## 前 {args.seq} 条")
        for m in msgs[: args.seq]:
            print(f"   {m.ts - base:7.3f}s  {m.direction}  {TYPE_NAME.get(m.mtype, hex(m.mtype)):<6} "
                  f"{OPCODE_NAME.get(m.opcode, hex(m.opcode)):<22} seq={m.seq:<3} {m.payload[:16].hex(' ')}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
