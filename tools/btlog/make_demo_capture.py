#!/usr/bin/env python3
"""造一份「假 btsnoop」，用来在没有耳机到手/没抓到日志前自测解析链路。

它按真机上的实际层次构造：
  HCI ACL -> L2CAP(PSM 0x0003) -> RFCOMM(UIH) -> FE DC BA ... EF 小米控制帧

跑法:
  python make_demo_capture.py demo_btsnoop_hci.log
  python parse_btlog.py demo_btsnoop_hci.log
"""

from __future__ import annotations

import struct
import sys

EPOCH_DELTA_US = 0x00DCDDB30F2F8000
BD = bytes.fromhex("FFEEDDCCBBAA")  # HCI 里是小端：AA:BB:CC:DD:EE:FF


def hci_event(code: int, params: bytes) -> bytes:
    return bytes([0x04, code, len(params)]) + params


def hci_acl(handle: int, pb: int, data: bytes) -> bytes:
    return bytes([0x02]) + struct.pack("<HH", handle | (pb << 12), len(data)) + data


def l2cap(cid: int, payload: bytes) -> bytes:
    return struct.pack("<HH", len(payload), cid) + payload


def rfcomm_uih(info: bytes, dlci: int = 0) -> bytes:
    addr = 0x03 | (dlci << 2)  # EA=1, C/R=1
    if len(info) < 0x80:
        length = bytes([(len(info) << 1) | 0x01])            # 短长度：EA 在最低位
    else:
        length = bytes([(len(info) & 0x7F) << 1, ((len(info) >> 7) << 1) | 0x01])  # 长长度
    return bytes([addr, 0xEF]) + length + info


def msg(mtype: int, opcode: int, seq: int, payload: bytes) -> bytes:
    is_req = bool(mtype & 0x40)
    declared = len(payload) + (1 if is_req else 2)
    body = bytes([mtype, opcode]) + struct.pack(">H", declared)
    body += b"" if is_req else b"\x00"
    body += bytes([seq]) + payload + b"\xef"
    return b"\xfe\xdc\xba" + body


def sig(code: int, ident: int, body: bytes) -> bytes:
    """L2CAP 信令包（cid 0x0001）。"""
    return struct.pack("<HH", len(body) + 4, 0x0001) + bytes([code, ident]) + struct.pack("<H", len(body)) + body


class Writer:
    def __init__(self) -> None:
        self.recs: list[tuple[float, int, bytes]] = []
        self.t = 0.0

    def add(self, dt: float, direction: int, data: bytes) -> None:
        """direction: 0=host->controller, 1=controller->host"""
        self.t += dt
        self.recs.append((self.t, direction, data))

    def save(self, path: str, datalink: int = 1002) -> None:
        out = bytearray(b"btsnoop\0" + struct.pack(">II", 1, datalink))
        for ts, direction, data in self.recs:
            usec = EPOCH_DELTA_US + int(ts * 1_000_000)
            out += struct.pack(">IIIIQ", len(data), len(data), direction, 0, usec)
            out += data
        with open(path, "wb") as f:
            f.write(out)


def build() -> Writer:
    w = Writer()

    # 1) 链路建立：Connection Complete + Remote Name Request Complete
    params = bytes([0x00]) + struct.pack("<H", 0x000B) + BD + bytes([0x00, 0x00])
    w.add(0.0, 1, hci_event(0x03, params))
    name = b"Redmi Buds 8 Pro".ljust(248, b"\0")
    w.add(0.002, 1, hci_event(0x07, b"\x00" + BD + name))

    # 2) L2CAP 建 PSM 0x0003 (RFCOMM)
    h2c = 0x0040
    w.add(0.010, 0, hci_acl(0x000B, 0b10, sig(0x02, 0x01, struct.pack("<HH", 0x0003, h2c))))
    w.add(0.012, 1, hci_acl(0x000B, 0b10, sig(0x03, 0x01, struct.pack("<HHHH", h2c, 0x0041, 0x0000, 0x0000))))

    # 3) RFCOMM 链路：SABM / UA
    w.add(0.020, 0, hci_acl(0x000B, 0b10, l2cap(h2c, bytes([0x03, 0x3F, 0x01, 0x1C]))))
    w.add(0.024, 1, hci_acl(0x000B, 0b10, l2cap(h2c, bytes([0x01, 0x73, 0x01, 0x1C]))))

    # 4) 认证握手：按实测结构——挑战 0x50 -> 对端用同 opcode 回 f(challenge) -> 双方 0x51 确认
    from auth import challenge_response

    challenge = bytes(range(0x10, 0x20))
    w.add(0.05, 0, hci_acl(0x000B, 0b10, l2cap(h2c, rfcomm_uih(msg(0xC4, 0x50, 0, b"\x01" + challenge)))))
    w.add(
        0.062,
        1,
        hci_acl(0x000B, 0b10, l2cap(h2c, rfcomm_uih(msg(0x04, 0x50, 0, b"\x01" + challenge_response(challenge))))),
    )
    w.add(0.070, 0, hci_acl(0x000B, 0b10, l2cap(h2c, rfcomm_uih(msg(0xC4, 0x51, 1, b"\x01\x00")))))
    w.add(0.080, 1, hci_acl(0x000B, 0b10, l2cap(h2c, rfcomm_uih(msg(0x04, 0x51, 1, b"\x01")))))

    # 5) 设备信息
    w.add(0.070, 0, hci_acl(0x000B, 0b10, l2cap(h2c, rfcomm_uih(msg(0xC4, 0x02, 1, b"\x00")))))
    w.add(0.080, 1, hci_acl(0x000B, 0b10, l2cap(h2c, rfcomm_uih(msg(0x04, 0x02, 1, b"\x00" + b"8PRO" + b"\x01\x02\x03")))))

    # 6) 耳机主动上报配置（NOTIFY_CONFIG）
    w.add(0.090, 1, hci_acl(0x000B, 0b10, l2cap(h2c, rfcomm_uih(msg(0xC7, 0xF4, 2, bytes(range(0x30, 0x58)))))))

    # 7) 一条 300 字节的大配置，跨两个 ACL 分片，验证重组
    big = msg(0xC4, 0xF2, 3, bytes((i * 7) & 0xFF for i in range(300)))
    pdu = l2cap(h2c, rfcomm_uih(big))
    w.add(0.100, 0, hci_acl(0x000B, 0b10, pdu[:200]))
    w.add(0.101, 0, hci_acl(0x000B, 0b01, pdu[200:]))

    # 8) 夹一条 BLE ATT 噪声，确认解析器会跳过 GATT
    w.add(0.110, 1, hci_acl(0x0040 | 0x0000, 0b10, l2cap(0x0004, bytes([0x1B, 0x05, 0x01, 0x00]))))

    return w


if __name__ == "__main__":
    out = sys.argv[1] if len(sys.argv) > 1 else "demo_btsnoop_hci.log"
    build().save(out)
    print(f"wrote {out}")
