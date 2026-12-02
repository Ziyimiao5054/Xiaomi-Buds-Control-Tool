"""
btsnoop 解析 + HCI/L2CAP/RFCOMM 重组 + 小米耳机 FE DC BA 帧解码。

只用标准库。被 parse_btlog.py 调用，也可当库用：

    from btsnoop import read_btsnoop, Analyzer
    cap = read_btsnoop(r"D:\\小米耳机\\captures\\btsnoop_hci.log")
    an = Analyzer(cap)
    for m in an.messages():
        print(m)
"""

from __future__ import annotations

import bisect
import struct
from dataclasses import dataclass, field
from typing import Iterator

MAGIC = b"btsnoop\0"
EPOCH_DELTA_US = 0x00DCDDB30F2F8000

# H4 packet types
HCI_COMMAND = 0x01
HCI_ACL = 0x02
HCI_SCO = 0x03
HCI_EVENT = 0x04
HCI_ISO = 0x05

# 小米耳机控制帧
MSG_HEADER = b"\xfe\xdc\xba"
MSG_TRAILER = 0xEF

MESSAGE_TYPES = {
    0xC4: "PHONE_REQUEST",
    0x04: "RESPONSE",
    0xC0: "EARBUDS_REQUEST",
    0xC7: "EARBUDS_NOTIFY",
}

# refs/gadgetbridge .../redmibuds5pro/protocol/Opcode.java
OPCODES = {
    0x02: "GET_DEVICE_INFO",
    0x08: "ANC",
    0x09: "GET_DEVICE_RUN_INFO",
    0x0E: "REPORT_STATUS",
    0x50: "AUTH_CHALLENGE",
    0x51: "AUTH_CONFIRM",
    0xF2: "SET_CONFIG",
    0xF3: "GET_CONFIG",
    0xF4: "NOTIFY_CONFIG",
}

PSM_NAMES = {0x0001: "SDP", 0x0003: "RFCOMM", 0x0005: "TCS-BIN", 0x0007: "ATT", 0x0011: "HID_CTRL"}


def bdaddr(b: bytes) -> str:
    """HCI 里 BD_ADDR 是小端存放的。"""
    return ":".join(f"{x:02X}" for x in b[::-1])


@dataclass
class HciPacket:
    index: int
    ts: float           # 微秒精度浮点秒；<=0 表示抓包里没有绝对时间
    direction: str      # H2C / C2H
    ptype: int
    raw: bytes          # 含 H4 类型字节之后的 HCI 数据（不含 ptype）


@dataclass
class Capture:
    path: str
    datalink: int
    version: int
    abs_time: bool = False
    packets: list[HciPacket] = field(default_factory=list)

    @property
    def span(self) -> float:
        if not self.packets:
            return 0.0
        return self.packets[-1].ts - self.packets[0].ts


def read_btsnoop(path: str) -> Capture:
    with open(path, "rb") as f:
        blob = f.read()
    if blob[:8] != MAGIC:
        raise ValueError(f"{path}: 不是 btsnoop 文件（magic={blob[:8]!r}）")
    version, datalink = struct.unpack_from(">II", blob, 8)
    # 1001 = HCI unencapsulated（无 H4 类型字节），1002 = HCI UART/H4（有）
    has_h4_type = datalink != 1001
    cap = Capture(path=path, datalink=datalink, version=version)
    off = 16
    idx = 0
    while off + 24 <= len(blob):
        orig_len, incl_len, flags, drops, ts = struct.unpack_from(">IIIIQ", blob, off)
        off += 24
        data = blob[off : off + incl_len]
        off += incl_len
        if len(data) < incl_len:
            break
        # flags bit0: 0=host→controller, 1=controller→host
        direction = "C2H" if (flags & 0x01) else "H2C"
        usec = ts - EPOCH_DELTA_US
        ts_sec = usec / 1e6          # 真实抓包约 1.7e9 秒；合成/相对时间抓包接近 0
        if has_h4_type and data:
            ptype, body = data[0], data[1:]
        else:
            ptype, body = 0x00, data
            if body and body[0] in (0x01, 0x02, 0x03, 0x04, 0x05):
                ptype, body = body[0], body[1:]
        cap.packets.append(HciPacket(idx, ts_sec, direction, ptype, body))
        idx += 1
    cap.abs_time = bool(cap.packets) and cap.packets[0].ts > 1_000_000_000
    return cap


@dataclass
class Message:
    ts: float
    direction: str
    handle: int
    cid: int
    psm: int | None
    mtype: int
    opcode: int
    seq: int
    payload: bytes
    offset: int

    @property
    def type_name(self) -> str:
        return MESSAGE_TYPES.get(self.mtype, f"TYPE_0x{self.mtype:02X}")

    @property
    def opcode_name(self) -> str:
        return OPCODES.get(self.opcode, f"OP_0x{self.opcode:02X}")

    @property
    def is_request(self) -> bool:
        return bool(self.mtype & 0x40)

    def __str__(self) -> str:
        body = self.payload
        dump = body[:48].hex(" ") + (f" …(+{len(body) - 48}B)" if len(body) > 48 else "")
        return (
            f"{self.direction} cid=0x{self.cid:04X} "
            f"{self.type_name:<15} {self.opcode_name:<20} seq={self.seq:3d} "
            f"len={len(body):<4} {dump}"
        )


class Analyzer:
    """把 HCI 流重组到 L2CAP，再在每条 L2CAP 通道上扫 FE DC BA 帧。"""

    def __init__(self, cap: Capture):
        self.cap = cap
        self.devices: dict[str, dict] = {}
        self.cid_psm: dict[tuple[int, int], int] = {}   # (handle, cid) -> psm
        self.streams: dict[tuple[int, int, str], bytearray] = {}
        self.chunk_ts: dict[tuple[int, int, str], list[tuple[int, float]]] = {}
        self.notes: list[tuple[float, str]] = []
        self._l2cap_buf: dict[tuple[int, str], bytearray] = {}
        self._run()

    # ---------- pass 1: HCI → L2CAP ----------
    def _run(self) -> None:
        for p in self.cap.packets:
            if p.ptype == HCI_EVENT:
                self._event(p)
            elif p.ptype == HCI_ACL:
                self._acl(p)
            elif p.ptype == HCI_COMMAND:
                self._command(p)

    def _event(self, p: HciPacket) -> None:
        b = p.raw
        if len(b) < 3:
            return
        code, plen = b[0], b[1]
        params = b[2 : 2 + plen]
        if code == 0x03 and len(params) >= 11:
            status = params[0]
            handle = struct.unpack_from("<H", params, 1)[0] & 0x0FFF
            addr = params[3:9]
            link_type = params[9]
            d = self.devices.setdefault(bdaddr(addr), {"name": "", "links": {}})
            d["links"][f"0x{handle:04X}"] = "BR/EDR" if link_type == 0 else "SCO"
            d["status"] = status
        elif code == 0x07 and len(params) >= 255:
            addr = params[1:7]
            name = params[7:255].split(b"\0")[0].decode("utf-8", "replace")
            self.devices.setdefault(bdaddr(addr), {"name": "", "links": {}})["name"] = name
        elif code == 0x3E and len(params) >= 11 and params[0] == 0x01:  # LE Connection Complete
            addr = params[6:12]
            self.devices.setdefault(bdaddr(addr), {"name": "", "links": {}})["links"]["LE"] = "LE"
            self.devices[bdaddr(addr)]["le"] = True
        elif code == 0x05 and len(params) >= 3:  # Disconnection Complete
            handle = struct.unpack_from("<H", params, 1)[0] & 0x0FFF
            reason = params[4] if len(params) > 4 else -1
            self.notes.append((p.ts, f"断开 handle=0x{handle:04X} reason=0x{reason:02X}"))

    def _command(self, p: HciPacket) -> None:
        b = p.raw
        if len(b) < 3:
            return
        opcode = struct.unpack_from("<H", b, 0)[0]
        if opcode == 0x0C03:  # HCI_Reset
            self.notes.append((p.ts, "HCI_Reset（蓝牙开关/协议栈重启，日志起点）"))

    def _acl(self, p: HciPacket) -> None:
        b = p.raw
        if len(b) < 4:
            return
        hdr, dlen = struct.unpack_from("<HH", b, 0)
        handle = hdr & 0x0FFF
        pb = (hdr >> 12) & 0x3
        data = b[4 : 4 + dlen]
        key = (handle, p.direction)
        buf = self._l2cap_buf.get(key)
        if pb != 0b01:
            # 新 L2CAP PDU 的起点（BR/EDR 的 0b00/0b10 都是首片）。
            # 丢掉上一段残留：A2DP 大包被截断时不会永久错位，下一个首片自动重新对齐。
            buf = bytearray()
            self._l2cap_buf[key] = buf
        buf.extend(data)
        while len(buf) >= 4:
            l2len, cid = struct.unpack_from("<HH", buf, 0)
            if len(buf) < 4 + l2len:
                break
            payload = bytes(buf[4 : 4 + l2len])
            del buf[: 4 + l2len]
            self._l2cap(handle, cid, payload, p.ts, p.direction)

    def _l2cap(self, handle: int, cid: int, payload: bytes, ts: float, direction: str) -> None:
        if cid == 0x0001 and len(payload) >= 8:
            self._signalling(handle, payload)
            return
        if cid == 0x0004 or self.cid_psm.get((handle, cid)) == 0x0007:
            return  # BLE ATT，不是我们要的控制面
        key = (handle, cid, direction)
        s = self.streams.setdefault(key, bytearray())
        chunks = self.chunk_ts.setdefault(key, [])
        chunks.append((len(s), ts))
        s.extend(payload)

    def _signalling(self, handle: int, payload: bytes) -> None:
        code, ident, length = payload[0], payload[1], struct.unpack_from("<H", payload, 2)[0]
        body = payload[4 : 4 + length]
        if code == 0x02 and len(body) >= 4:          # Connection Request
            psm = struct.unpack_from("<H", body, 0)[0]
            scid = struct.unpack_from("<H", body, 2)[0]
            self.cid_psm[(handle, scid)] = psm
            self.notes.append(
                (0.0, f"L2CAP 建链请求 handle=0x{handle:04X} psm=0x{psm:04X}({PSM_NAMES.get(psm, '?')}) scid=0x{scid:04X}")
            )
        elif code == 0x03 and len(body) >= 4:        # Connection Response
            dcid = struct.unpack_from("<H", body, 0)[0]
            self.cid_psm.setdefault((handle, dcid), self.cid_psm.get((handle, dcid), 0))
            self.notes.append((0.0, f"L2CAP 建链应答 handle=0x{handle:04X} dcid=0x{dcid:04X}"))

    # ---------- pass 2: 每路 L2CAP 流上扫帧 ----------
    def messages(self) -> list[Message]:
        out: list[Message] = []
        for (handle, cid, direction), buf in self.streams.items():
            s = bytes(buf)
            chunks = self.chunk_ts[(handle, cid, direction)]
            offsets = [c[0] for c in chunks]
            psm = self.cid_psm.get((handle, cid))
            i = 0
            while True:
                i = s.find(MSG_HEADER, i)
                if i < 0:
                    break
                if i + 8 > len(s):
                    break
                mtype, opcode = s[i + 3], s[i + 4]
                ln = struct.unpack_from(">H", s, i + 5)[0]
                total = 8 + ln
                if ln < 1 or i + total > len(s) or s[i + total - 1] != MSG_TRAILER:
                    i += 3
                    continue
                is_req = bool(mtype & 0x40)
                seq_off = i + (7 if is_req else 8)
                seq = s[seq_off]
                payload = s[seq_off + 1 : i + total - 1]
                ts = chunks[bisect.bisect_right(offsets, i) - 1][1]
                out.append(Message(ts, direction, handle, cid, psm, mtype, opcode, seq, payload, i))
                i += total
        out.sort(key=lambda m: (m.ts if m.ts > 0 else 0.0, m.offset))
        return out

    def unknown_clusters(self) -> dict[tuple[int, int, int], list[Message]]:
        """按 (type, opcode, payload 长度) 聚类，用来啃未知机型。"""
        cluster: dict[tuple[int, int, int], list[Message]] = {}
        for m in self.messages():
            cluster.setdefault((m.mtype, m.opcode, len(m.payload)), []).append(m)
        return dict(sorted(cluster.items(), key=lambda kv: (kv[0][0], kv[0][1], kv[0][2])))
