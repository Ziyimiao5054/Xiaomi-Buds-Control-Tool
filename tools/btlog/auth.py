"""
小米耳机 0x50/0x51 认证握手的算法实现（SAFER+ 8 轮变体）。

来源：refs/gadgetbridge/.../redmibuds5pro/protocol/Authentication.java 的逐行移植。
注意它的特殊之处：**没有预共享密钥**——challenge 本身就是 key schedule 的输入，
所以 response 是对 challenge 的一个固定变换，可以被离线复算 / 离线伪造。

参考向量（toolchain/verify/VectorMain.java 跑出来的 ground truth）：
    000102030405060708090a0b0c0d0e0f -> 8713913c41434e091cad794a1b5d95c4
    ffffffffffffffffffffffffffffffff -> f26249f9a7bc42731feb945fd9e8d06f
    11a1b2c3d4e5f60718293a4b5c6d7e8f -> 8909cd5ba83754455bba4d034a2bee5b
    deadbeefcafebabe0123456789abcdef -> 73df5267d07f701f90f4eae06810046e
"""

from __future__ import annotations

MOD = 257
GEN = 45
PATTERN = 0x9999
PATTERN_BITS = tuple(i for i in range(16) if (1 << i) & PATTERN)

SEQ = bytes(
    [0x11, 0x22, 0x33, 0x33, 0x22, 0x11, 0x11, 0x22, 0x33, 0x33, 0x22, 0x11, 0x11, 0x22, 0x33, 0x33]
)

COEFFICIENTS = (
    (2, 1, 1, 1, 4, 2, 1, 1, 2, 2, 4, 2, 4, 4, 16, 8),
    (2, 1, 1, 1, 4, 2, 1, 1, 1, 1, 2, 1, 2, 2, 8, 4),
    (1, 1, 4, 2, 2, 2, 4, 2, 16, 8, 4, 4, 2, 1, 1, 1),
    (1, 1, 4, 2, 1, 1, 2, 1, 8, 4, 2, 2, 2, 1, 1, 1),
    (16, 8, 2, 2, 4, 2, 4, 4, 1, 1, 4, 2, 1, 1, 2, 1),
    (8, 4, 1, 1, 2, 1, 2, 2, 1, 1, 4, 2, 1, 1, 2, 1),
    (2, 2, 4, 2, 4, 4, 16, 8, 2, 1, 1, 1, 4, 2, 1, 1),
    (1, 1, 2, 1, 2, 2, 8, 4, 2, 1, 1, 1, 4, 2, 1, 1),
    (4, 2, 4, 4, 16, 8, 2, 2, 1, 1, 2, 1, 1, 1, 4, 2),
    (2, 1, 2, 2, 8, 4, 1, 1, 1, 1, 2, 1, 1, 1, 4, 2),
    (4, 4, 16, 8, 1, 1, 2, 1, 4, 2, 1, 1, 4, 2, 2, 2),
    (2, 2, 8, 4, 1, 1, 2, 1, 4, 2, 1, 1, 2, 1, 1, 1),
    (1, 1, 2, 1, 1, 1, 4, 2, 4, 4, 16, 8, 2, 2, 4, 2),
    (1, 1, 2, 1, 1, 1, 4, 2, 2, 2, 8, 4, 1, 1, 2, 1),
    (4, 2, 1, 1, 2, 1, 1, 1, 4, 2, 2, 2, 16, 8, 4, 4),
    (4, 2, 1, 1, 2, 1, 1, 1, 2, 1, 1, 1, 8, 4, 2, 2),
)


def _build_tables():
    bias = [[0] * 16 for _ in range(16)]
    for i in range(16):
        for j in range(16):
            e = 17 * (i + 2) + (j + 1)
            v = pow(GEN, pow(GEN, e, MOD), MOD)
            bias[i][j] = 0 if v == 256 else v

    exp_tab = [0] * 256
    for i in range(256):
        v = pow(GEN, i, MOD)
        exp_tab[i] = 0 if i == 128 else (0 if v == 256 else v)

    log_tab = [0] * 256
    log_tab[0] = 128
    for i in range(1, 256):
        v = pow(GEN, i, MOD)
        if v != 256:
            log_tab[v] = i
    return bias, exp_tab, log_tab


BIAS_MATRIX, EXP_TAB, LOG_TAB = _build_tables()


def key_schedule(key_init: bytes) -> list[list[int]]:
    k = bytearray(key_init)
    if len(k) != 16:
        raise ValueError('challenge 必须是 16 字节')
    k[15] ^= 6

    keys: list[list[int]] = [list(k)]
    register = list(k)
    x = 0
    for b in k:
        x ^= b
    register.append(x)

    for key_idx in range(1, 17):
        for i in range(17):
            b = register[i]
            register[i] = ((b >> 5) | ((b << 3) & 0xFF)) & 0xFF
        key_i = [
            (register[(key_idx + i) % 17] + BIAS_MATRIX[key_idx - 1][i]) & 0xFF for i in range(16)
        ]
        keys.append(key_i)
    return keys


def encrypt(plaintext: bytes, keys: list[list[int]]) -> bytes:
    if len(plaintext) != 16:
        raise ValueError('明文必须是 16 字节')
    c = list(plaintext)

    for rnd in range(8):
        if rnd == 2:
            for i in PATTERN_BITS:
                c[i] = (c[i] ^ plaintext[i]) & 0xFF
            for i in range(16):
                if i not in PATTERN_BITS:
                    c[i] = (c[i] + plaintext[i]) & 0xFF
        for i in PATTERN_BITS:
            c[i] = (c[i] ^ keys[rnd * 2][i]) & 0xFF
        for i in range(16):
            if i not in PATTERN_BITS:
                c[i] = (c[i] + keys[rnd * 2][i]) & 0xFF
        for i in PATTERN_BITS:
            c[i] = EXP_TAB[c[i] & 0xFF]
        for i in range(16):
            if i not in PATTERN_BITS:
                c[i] = LOG_TAB[c[i] & 0xFF]
        for i in PATTERN_BITS:
            c[i] = (keys[rnd * 2 + 1][i] + c[i]) & 0xFF
        for i in range(16):
            if i not in PATTERN_BITS:
                c[i] = (keys[rnd * 2 + 1][i] ^ c[i]) & 0xFF
        snapshot = list(c)
        for i in range(16):
            s = 0
            for j in range(16):
                s += COEFFICIENTS[i][j] * snapshot[j]
            c[i] = s & 0xFF

    for i in PATTERN_BITS:
        c[i] = (keys[16][i] ^ c[i]) & 0xFF
    for i in range(16):
        if i not in PATTERN_BITS:
            c[i] = (keys[16][i] + c[i]) & 0xFF
    return bytes(c)


def challenge_response(challenge: bytes) -> bytes:
    """refs 里 Authentication.computeChallengeResponse 的等价实现。"""
    return encrypt(SEQ, key_schedule(challenge))


VECTORS = [
    ("000102030405060708090a0b0c0d0e0f", "8713913c41434e091cad794a1b5d95c4"),
    ("ffffffffffffffffffffffffffffffff", "f26249f9a7bc42731feb945fd9e8d06f"),
    ("11a1b2c3d4e5f60718293a4b5c6d7e8f", "8909cd5ba83754455bba4d034a2bee5b"),
    ("deadbeefcafebabe0123456789abcdef", "73df5267d07f701f90f4eae06810046e"),
]


def self_test() -> bool:
    ok = True
    for ch_hex, expect in VECTORS:
        got = challenge_response(bytes.fromhex(ch_hex)).hex()
        flag = "OK " if got == expect else "BAD"
        if got != expect:
            ok = False
        print(f"  [{flag}] {ch_hex} -> {got}  (期望 {expect})")
    return ok


if __name__ == "__main__":
    print("SAFER+ 移植自测（对照 Java ground truth）:")
    raise SystemExit(0 if self_test() else 1)
