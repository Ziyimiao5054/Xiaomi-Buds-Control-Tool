#!/usr/bin/env python3
"""拿抓到的一条 0x50/0x51 握手上机验证：8 Pro 是不是还在用同一套 SAFER+ 变体。

  python verify_auth.py captures/xxx/btsnoop_hci.log
  python verify_auth.py --challenge 00112233445566778899aabbccddeeff --response <16B>

输出会告诉你：response 是否等于 f(challenge)，以及到底哪个字节序/切法对得上。
对得上 -> 认证逻辑可以直接照 refs 里的实现搬；对不上 -> 算法或密钥换了，往下看差异再决定怎么啃。
"""

from __future__ import annotations

import argparse
import sys
from pathlib import Path

from auth import challenge_response
from btsnoop import Analyzer, read_btsnoop


def try_variants(challenge_payload: bytes, response: bytes) -> list[tuple[str, bytes]]:
    """把可能的切法都算一遍，返回 (说明, 候选 response)。"""
    out: list[tuple[str, bytes]] = []
    if len(challenge_payload) >= 17 and challenge_payload[0] == 0x01:
        ch = challenge_payload[1:17]
        out.append(("payload[1:17]（refs 的切法）", challenge_response(ch)))
        out.append(("payload[1:17] 反序", challenge_response(ch[::-1])))
    if len(challenge_payload) >= 16:
        ch = challenge_payload[0:16]
        out.append(("payload[0:16]", challenge_response(ch)))
        out.append(("payload[0:16] 反序", challenge_response(ch[::-1])))
    return out


def compare(name: str, cand: bytes, actual: bytes) -> bool:
    for label, a in (("正序", actual), ("反序", actual[::-1])):
        if cand == a:
            print(f"  [MATCH] {name} / 响应{label}")
            print(f"          challenge 变换结果 = {cand.hex()}")
            return True
    return False


def main(argv: list[str] | None = None) -> int:
    ap = argparse.ArgumentParser(description="验证小米耳机 0x50/0x51 认证握手")
    ap.add_argument("capture", nargs="?", help="btsnoop 日志；不给就用 --challenge/--response")
    ap.add_argument("--challenge", help="17 或 16 字节 challenge 的十六进制")
    ap.add_argument("--response", help="16 字节 response 的十六进制")
    args = ap.parse_args(argv)

    if args.challenge and args.response:
        ch_payload = bytes.fromhex(args.challenge.replace(" ", ""))
        resp = bytes.fromhex(args.response.replace(" ", ""))
        print(f"challenge payload : {ch_payload.hex(' ')}")
        print(f"response          : {resp.hex(' ')}")
        variants = try_variants(ch_payload, resp)
        hit = [v for v in variants if v[1] == resp or v[1] == resp[::-1]]
        for name, cand in variants:
            if compare(name, cand, resp):
                return 0
        print("  [MISMATCH] 所有切法都对不上：算法或预共享密钥变了。")
        for name, cand in variants:
            print(f"     {name:<28} 期望 {cand.hex()}  实际 {resp.hex()}")
        return 1

    if not args.capture:
        ap.error("要么给 capture，要么给 --challenge 和 --response")

    cap = read_btsnoop(args.capture)
    an = Analyzer(cap)
    msgs = an.messages()

    # 8 Pro 是「双向各一轮」：0x50 的应答是反方向的另一条 0x50（payload 01+16B），之后才是 0x51 确认。
    # 所以用「挂起挑战」状态机：只有当某条 0x50 的内容 == 挂起挑战的复算值时，才认作本轮应答，
    # 避免把「应答」再当成新挑战去配一次（那样会得到一个假的 MISMATCH）。
    pairs: list[tuple] = []
    pending: dict[str, object] = {}
    for m in msgs:
        if m.opcode != 0x50 or len(m.payload) < 17 or m.payload[0] != 0x01:
            continue
        other = "C2H" if m.direction == "H2C" else "H2C"
        held = pending.get(other)
        if held is not None:
            if challenge_response(held.payload[1:17]) == m.payload[1:17]:
                pairs.append((held, m))
                pending.pop(other, None)
                continue
            pending.pop(other, None)
        pending[m.direction] = m

    if not pairs:
        print(f"{args.capture}: 没找到 0x50 挑战-应答对。")
        print("可能性：1) 这次连接复用了上次的认证结果（冷启动重连才会重新握手）")
        print("        2) 8 Pro 换了 opcode —— 用 parse_btlog.py --explore 看聚类")
        return 2

    print(f"# 握手取自 {Path(args.capture).name}：找到 {len(pairs)} 轮挑战-应答")
    ok = 0
    for m, n in pairs:
        challenge, reply = m.payload[1:17], n.payload[1:17]
        expect = challenge_response(challenge)
        hit = expect == reply
        ok += hit
        print(f"\n  {m.direction} 挑战 {challenge.hex()}")
        print(f"  {n.direction} 应答 {reply.hex()}")
        print(f"  本地复算     {expect.hex()}   {'[MATCH]' if hit else '[MISMATCH]'}")

    print()
    if ok == len(pairs):
        print(f"  结论：{ok}/{len(pairs)} 轮全部命中 SAFER+ 变体，refs 里的 Authentication 可直接复用。")
        return 0
    print(f"  结论：{ok}/{len(pairs)} 命中。未命中的那轮说明算法/初值变了，按 auth.py 里的 SEQ/PATTERN 逐项试。")
    return 1


if __name__ == "__main__":
    sys.exit(main())
