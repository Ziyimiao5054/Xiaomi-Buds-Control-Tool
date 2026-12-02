#!/usr/bin/env python3
"""交叉验证 0x0C 位掩码 与 0x0E 电量充电位 是否自洽。

用法: python wear_check.py captures\\wear\\btsnoop_hci.log

0x0C 位定义（实测）：
    bit0 右耳在盒 / bit1 左耳在盒 / bit2 右耳佩戴 / bit3 左耳佩戴 / bit4 盒盖关闭
电量 payload: 04 00 L R case，每字节百分比，置 0x80 = 该耳在充电（=在盒内），0xFF = 未知
"""

from __future__ import annotations

import sys

from btsnoop import Analyzer, read_btsnoop


def bits(v: int) -> str:
    return "{} {} {} {} {}".format(
        "R盒" if v & 0x01 else "--",
        "L盒" if v & 0x02 else "--",
        "R戴" if v & 0x04 else "--",
        "L戴" if v & 0x08 else "--",
        "盖闭" if v & 0x10 else "--",
    )


def main(path: str) -> int:
    an = Analyzer(read_btsnoop(path))
    msgs = an.messages()
    base = msgs[0].ts if msgs else 0.0
    bat = None
    ok_cnt = bad_cnt = 0

    print(f"{'时间':>9}  {'0x0C':>4}  {'位分解':<26} {'最近电量(L,R,盒)':<16} 校验")
    for m in msgs:
        p = m.payload
        # 电量：0x0E，payload = 04 00 L R case
        if m.opcode == 0x0E and len(p) == 5 and p[0] == 0x04 and p[1] == 0x00:
            bat = (p[2], p[3], p[4])
            continue
        # 0x0C：03 00 0c XX（可能是单 TLV，也可能长 payload 里的一段）
        for i in range(len(p) - 3):
            if p[i] == 0x03 and p[i + 1] == 0x00 and p[i + 2] == 0x0C:
                v = p[i + 3]
                verdict, batstr = "", "(  -,  -,  -)"
                if bat:
                    l_chg, r_chg = bool(bat[0] & 0x80), bool(bat[1] & 0x80)
                    l_in, r_in = bool(v & 0x02), bool(v & 0x01)
                    verdict = "OK" if (l_chg == l_in and r_chg == r_in) else \
                              f"冲突 L充{int(l_chg)}/L盒{int(l_in)} R充{int(r_chg)}/R盒{int(r_in)}"
                    ok_cnt += verdict == "OK"
                    bad_cnt += verdict != "OK"
                    batstr = f"({bat[0] & 0x7F:>3},{bat[1] & 0x7F:>3},{bat[2]:>3})"
                print(f"{m.ts - base:8.3f}s  0x{v:02X}  {bits(v):<26} {batstr:<16} {verdict}")
                break
    print(f"\n自洽 {ok_cnt} 条，冲突 {bad_cnt} 条")
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1]))
