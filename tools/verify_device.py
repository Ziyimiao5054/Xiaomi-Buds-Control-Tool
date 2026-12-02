"""Use an already running local adb server when adb.exe cannot resolve its user directory.

No server startup, keys, root, or pairing changes. Uses the standard adb smart-socket protocol.
"""
import argparse
import socket
import struct
from pathlib import Path


def receive(sock, size):
    data = bytearray()
    while len(data) < size:
        chunk = sock.recv(size - len(data))
        if not chunk:
            raise EOFError("adb connection closed")
        data.extend(chunk)
    return bytes(data)


def command(sock, service):
    payload = service.encode()
    sock.sendall(f"{len(payload):04x}".encode() + payload)
    status = receive(sock, 4)
    if status != b"OKAY":
        raise RuntimeError(receive(sock, int(receive(sock, 4), 16)).decode())


def connect(serial=None):
    sock = socket.create_connection(("127.0.0.1", 5037), timeout=30)
    if serial:
        command(sock, f"host:transport:{serial}")
    return sock


def shell(serial, text):
    with connect(serial) as sock:
        command(sock, "shell:" + text)
        result = bytearray()
        while chunk := sock.recv(65536):
            result.extend(chunk)
        return bytes(result)


def push(serial, source, destination):
    with connect(serial) as sock:
        command(sock, "sync:")
        target = (destination + ",33206").encode()
        sock.sendall(b"SEND" + struct.pack("<I", len(target)) + target)
        with Path(source).open("rb") as stream:
            while chunk := stream.read(65536):
                sock.sendall(b"DATA" + struct.pack("<I", len(chunk)) + chunk)
        sock.sendall(b"DONE" + struct.pack("<I", int(Path(source).stat().st_mtime)))
        status, length = struct.unpack("<4sI", receive(sock, 8))
        if status != b"OKAY":
            raise RuntimeError(receive(sock, length).decode())


if __name__ == "__main__":
    parser = argparse.ArgumentParser()
    parser.add_argument("action", choices=["devices", "shell", "push"])
    parser.add_argument("args", nargs="*")
    parser.add_argument("--serial", default="1dae3dce")
    options = parser.parse_args()
    if options.action == "devices":
        with connect() as sock:
            command(sock, "host:devices-l")
            print(receive(sock, int(receive(sock, 4), 16)).decode())
    elif options.action == "shell":
        print(shell(options.serial, " ".join(options.args)).decode("utf-8", errors="replace"))
    else:
        push(options.serial, *options.args)
