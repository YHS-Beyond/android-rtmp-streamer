"""Minimal RTMP ingest server used to verify the app end-to-end.

Not part of the app: it only performs the handshake, answers the publish
handshake (connect / createStream / publish) and counts the audio/video
messages the app sends, so a failed push is distinguishable from a broken UI.

Usage: python rtmp_test_server.py [port]
"""

from __future__ import annotations

import struct
import sys
import threading
import time

HANDSHAKE = 1536


# --------------------------------------------------------------- AMF0 codec

def amf0(value) -> bytes:
    if isinstance(value, str):
        raw = value.encode()
        return b"\x02" + len(raw).to_bytes(2, "big") + raw
    if isinstance(value, bool):
        return b"\x01" + (b"\x01" if value else b"\x00")
    if isinstance(value, (int, float)):
        return b"\x00" + struct.pack(">d", float(value))
    if value is None:
        return b"\x05"
    if isinstance(value, dict):
        out = b"\x03"
        for key, val in value.items():
            raw = key.encode()
            out += len(raw).to_bytes(2, "big") + raw + amf0(val)
        return out + b"\x00\x00\x09"
    raise TypeError(type(value))


def amf0_decode(buf: bytes):
    pos = 0

    def read():
        nonlocal pos
        tag = buf[pos]
        pos += 1
        if tag == 0x00:
            val = struct.unpack(">d", buf[pos:pos + 8])[0]
            pos += 8
            return val
        if tag == 0x01:
            val = buf[pos] != 0
            pos += 1
            return val
        if tag == 0x02:
            n = int.from_bytes(buf[pos:pos + 2], "big")
            pos += 2
            val = buf[pos:pos + n].decode("utf-8", "replace")
            pos += n
            return val
        if tag in (0x03, 0x08):
            if tag == 0x08:
                pos += 4
            obj = {}
            while not (buf[pos] == 0 and buf[pos + 1] == 0 and buf[pos + 2] == 9):
                n = int.from_bytes(buf[pos:pos + 2], "big")
                pos += 2
                key = buf[pos:pos + n].decode("utf-8", "replace")
                pos += n
                obj[key] = read()
            pos += 3
            return obj
        if tag == 0x0A:
            n = int.from_bytes(buf[pos:pos + 4], "big")
            pos += 4
            return [read() for _ in range(n)]
        if tag == 0x0B:
            pos += 10
            return None
        if tag in (0x05, 0x06, 0x07):
            return None
        raise ValueError(f"unsupported AMF0 type {tag}")

    values = []
    while pos < len(buf):
        values.append(read())
    return values


# --------------------------------------------------------------- RTMP writer

def send_message(sock, csid: int, type_id: int, stream_id: int, payload: bytes,
                 chunk_size: int = 128) -> None:
    header = (
        bytes([csid])
        + (0).to_bytes(3, "big")
        + len(payload).to_bytes(3, "big")
        + bytes([type_id])
        + stream_id.to_bytes(4, "little")
    )
    out = bytearray(header)
    pos = 0
    out += payload[pos:pos + chunk_size]
    pos += chunk_size
    while pos < len(payload):
        out += bytes([0xC0 | csid])
        out += payload[pos:pos + chunk_size]
        pos += chunk_size
    sock.sendall(bytes(out))


class ChunkReader:
    """Reads RTMP chunks and yields complete messages."""

    def __init__(self, sock):
        self.sock = sock
        self.chunk_size = 128
        self.partial: dict[int, bytearray] = {}
        self.state: dict[int, dict] = {}

    def _recv(self, n: int) -> bytes:
        data = b""
        while len(data) < n:
            chunk = self.sock.recv(n - len(data))
            if not chunk:
                raise ConnectionError("closed")
            data += chunk
        return data

    def next_message(self):
        while True:
            first = self._recv(1)[0]
            fmt = first >> 6
            csid = first & 0x3F
            if csid == 0:
                csid = self._recv(1)[0] + 64
            elif csid == 1:
                csid = int.from_bytes(self._recv(2), "little") + 64

            st = self.state.setdefault(
                csid, {"ts": 0, "len": 0, "type": 0, "sid": 0, "delta": 0, "ext": False},
            )
            remaining = st.get("remaining", 0)

            if fmt == 0:
                hdr = self._recv(11)
                ts = int.from_bytes(hdr[0:3], "big")
                st["len"] = int.from_bytes(hdr[3:6], "big")
                st["type"] = hdr[6]
                st["sid"] = int.from_bytes(hdr[7:11], "little")
                st["delta"] = ts
                if ts == 0xFFFFFF:
                    ts = int.from_bytes(self._recv(4), "big")
                    st["ext"] = True
                else:
                    st["ext"] = False
                st["ts"] = ts
            elif fmt == 1:
                hdr = self._recv(7)
                delta = int.from_bytes(hdr[0:3], "big")
                st["len"] = int.from_bytes(hdr[3:6], "big")
                st["type"] = hdr[6]
                if delta == 0xFFFFFF:
                    delta = int.from_bytes(self._recv(4), "big")
                    st["ext"] = True
                else:
                    st["ext"] = False
                st["delta"] = delta
                st["ts"] = (st["ts"] + delta) & 0xFFFFFFFF
            elif fmt == 2:
                delta = int.from_bytes(self._recv(3), "big")
                if delta == 0xFFFFFF:
                    delta = int.from_bytes(self._recv(4), "big")
                    st["ext"] = True
                else:
                    st["ext"] = False
                st["delta"] = delta
                st["ts"] = (st["ts"] + delta) & 0xFFFFFFFF
            elif fmt == 3:
                if st.get("ext"):
                    self._recv(4)
                if remaining == 0:
                    # A new message header repeated (fmt 3 with consumed payload).
                    st["ts"] = (st["ts"] + st["delta"]) & 0xFFFFFFFF

            if remaining == 0:
                st["remaining"] = st["len"]
                self.partial[csid] = bytearray()

            to_read = min(self.chunk_size, st["remaining"])
            self.partial[csid] += self._recv(to_read)
            st["remaining"] -= to_read

            if st["remaining"] == 0:
                payload = bytes(self.partial[csid])
                self.partial[csid] = bytearray()
                return st["type"], st["sid"], payload


# --------------------------------------------------------------- server

def handshake(sock) -> None:
    c0 = sock.recv(1)
    if c0 != b"\x03":
        raise ConnectionError(f"unexpected C0 {c0!r}")
    c1 = sock.recv(HANDSHAKE)
    s1 = b"\x00\x00\x00\x00" + b"\x00\x00\x00\x00" + b"\x00" * 1528
    sock.sendall(b"\x03" + s1 + c1)
    sock.recv(HANDSHAKE)


def command_payload(*values) -> bytes:
    return b"".join(amf0(v) for v in values)


def handle(sock, addr) -> None:
    print(f"[server] connection from {addr}", flush=True)
    handshake(sock)
    print("[server] handshake ok", flush=True)
    reader = ChunkReader(sock)
    audio = video = audio_bytes = video_bytes = 0
    published = False
    last_report = time.time()

    while True:
        type_id, stream_id, payload = reader.next_message()
        if type_id == 1:
            reader.chunk_size = int.from_bytes(payload[:4], "big")
            print(f"[server] set chunk size {reader.chunk_size}", flush=True)
        elif type_id == 20:
            values = amf0_decode(payload)
            name = values[0] if values else "?"
            txn = values[1] if len(values) > 1 else 0
            print(f"[server] command {name} txn={txn}", flush=True)
            if name == "connect":
                sock.sendall(bytes([0x02]) + (0).to_bytes(3, "big") + (4).to_bytes(3, "big")
                             + bytes([5]) + (0).to_bytes(4, "little") + (2500000).to_bytes(4, "big"))
                sock.sendall(bytes([0x02]) + (0).to_bytes(3, "big") + (5).to_bytes(3, "big")
                             + bytes([6]) + (0).to_bytes(4, "little")
                             + (2500000).to_bytes(4, "big") + b"\x02")
                send_message(sock, 2, 20, 0, command_payload(
                    "_result", txn,
                    {"fmsVer": "FMS/3,0,1,123", "capabilities": 31.0},
                    {"level": "status", "code": "NetConnection.Connect.Success",
                     "description": "Connection succeeded.", "objectEncoding": 0.0},
                ))
            elif name in ("releaseStream", "FCPublish"):
                send_message(sock, 3, 20, 0, command_payload("_result", txn, None, None))
            elif name == "createStream":
                send_message(sock, 3, 20, 0, command_payload("_result", txn, None, 1.0))
            elif name == "publish":
                published = True
                send_message(sock, 5, 20, 1, command_payload(
                    "onStatus", 0.0, None,
                    {"level": "status", "code": "NetStream.Publish.Start",
                     "description": "Start publishing."},
                ))
                print("[server] PUBLISH STARTED", flush=True)
        elif type_id == 8:
            audio += 1
            audio_bytes += len(payload)
        elif type_id == 9:
            video += 1
            video_bytes += len(payload)

        now = time.time()
        if now - last_report >= 2:
            last_report = now
            print(f"[server] audio={audio} ({audio_bytes}B) video={video} ({video_bytes}B) "
                  f"published={published}", flush=True)


def main() -> None:
    port = int(sys.argv[1]) if len(sys.argv) > 1 else 1935
    import socket
    server = socket.socket(socket.AF_INET, socket.SOCK_STREAM)
    server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
    server.bind(("0.0.0.0", port))
    server.listen(4)
    print(f"[server] listening on {port}", flush=True)
    while True:
        conn, addr = server.accept()
        threading.Thread(target=handle, args=(conn, addr), daemon=True).start()


if __name__ == "__main__":
    main()
