"""Private, bounded UI coordination. The host drives guests via certificate-bound streams."""

import asyncio
from contextlib import suppress
import hashlib
import json
import socket
import time

LIMIT = 2 * 1024 * 1024
CALL_TIMEOUT = 75
OPERATIONS = {
    "app.status", "app.wait_ready", "app.launch", "app.restart", "app.terminate",
    "device.info", "element.click", "element.scroll", "keyboard.dismiss", "pointer.click",
    "pointer.long_press", "pointer.swipe", "text.insert", "text.replace", "tree.snapshot",
    "audit_screenshot", "prepare", "finish",
}
IDEMPOTENT_OPERATIONS = frozenset({"app.status", "app.wait_ready", "device.info", "tree.snapshot"})


def encode(message):
    data = json.dumps(message, separators=(",", ":")).encode() + b"\n"
    if len(data) > LIMIT:
        raise ValueError("Control message exceeds size budget")
    return data


async def read(reader, timeout):
    data = await asyncio.wait_for(reader.readline(), timeout)
    if not data or len(data) > LIMIT or not data.endswith(b"\n"):
        raise ConnectionError("Incomplete control message")
    return json.loads(data)


async def write(writer, data):
    writer.write(encode(data))
    await asyncio.wait_for(writer.drain(), 5)


def request_parts(request):
    if not isinstance(request, dict) or set(request) != {"operation", "args"}:
        raise ValueError("Malformed control operation")
    name, args = request["operation"], request["args"]
    if name not in OPERATIONS or not isinstance(args, dict):
        raise ValueError("Unsupported control operation")
    return name, args


class Broker:
    def __init__(self, pinned):
        self.pinned = pinned
        self.guests = {}
        self.busy = set()

    async def attach(self, reader, writer):
        certificate = writer.get_extra_info("ssl_object").getpeercert(binary_form=True)
        seat = self.pinned.get(hashlib.sha256(certificate).digest())
        if seat not in (None, 1) and seat not in self.guests:
            departed = asyncio.Event()
            self.guests[seat] = reader, writer, departed
            try:
                # Only the host initiates calls. Guest input is read by the
                # request handler for that seat, one operation at a time.
                # Retire an idle slot if the carrier drops so the seat can reattach.
                deadline = asyncio.get_running_loop().time() + 99 * 60
                while not departed.is_set() and asyncio.get_running_loop().time() < deadline:
                    if seat not in self.busy and reader.at_eof():
                        break
                    with suppress(TimeoutError):
                        await asyncio.wait_for(departed.wait(), 1.0)
            finally:
                if self.guests.get(seat) == (reader, writer, departed):
                    self.guests.pop(seat, None)
        writer.close()

    async def call(self, reader, writer):
        try:
            message = await read(reader, 5)
            if type(message["seat"]) is not int:
                raise ValueError("Invalid seat")
            seat, request = message["seat"], message["request"]
            request_parts(request)
            if seat in self.busy:
                raise ValueError("Concurrent operation on one seat")
            if seat not in self.guests:
                await write(writer, {"available": False})
                return
            self.busy.add(seat)
            remote_reader, remote_writer, departed = self.guests[seat]
            try:
                await write(remote_writer, request)
                reply = await read(remote_reader, CALL_TIMEOUT)
            except (OSError, ValueError, TimeoutError):
                departed.set()
                raise
            finally:
                self.busy.remove(seat)
            if request["operation"] == "finish":
                departed.set()
            await write(writer, {"available": True, "reply": reply})
        except (OSError, KeyError, TypeError, ValueError, TimeoutError):
            with suppress(OSError):
                await write(writer, {"failed": True})
        finally:
            writer.close()


class RemoteUI:
    def __init__(self, path, seat):
        self.path = str(path)
        self.seat = seat

    def call(self, operation, args=None, *, wait=45):
        data = encode({"seat": self.seat, "request": {"operation": operation, "args": args or {}}})
        deadline = time.monotonic() + wait
        while True:
            with socket.socket(socket.AF_UNIX) as conn:
                conn.settimeout(CALL_TIMEOUT + 10)
                conn.connect(self.path)
                conn.sendall(data)
                with conn.makefile("rb") as stream:
                    raw = stream.readline(LIMIT + 1)
            if not raw.endswith(b"\n") or len(raw) > LIMIT:
                raise ConnectionError("Incomplete guest response")
            reply = json.loads(raw)
            if reply.get("available") is False and time.monotonic() < deadline:
                time.sleep(1)
                continue
            if (reply.get("failed") is True and operation in IDEMPOTENT_OPERATIONS
                    and time.monotonic() < deadline):
                time.sleep(1)
                continue
            if reply.get("available") is not True:
                raise ConnectionError("Guest controller unavailable")
            response = reply["reply"]
            if "error" in response:
                # The guest never transmits exception strings, HTTP headers,
                # controller URLs, or exception details.
                from agent import ClientError

                error = response["error"]
                code = error.get("code") if isinstance(error, dict) else None
                detail = (f"Guest seat {self.seat} {operation} failed ({code})"
                          if code else f"Guest seat {self.seat} {operation} failed")
                raise ClientError(detail, payload={"error": error})
            return response["result"]

    def action(self, name, params):
        return self.call(name, params)

    def wait_ready(self, app_id, *, timeout_ms, require_tree):
        return self.action("app.wait_ready", {
            "id": app_id, "timeout_ms": timeout_ms, "require_tree": require_tree,
        })


async def worker(args, origin, local_ui):
    # Use the same Cloudflare WebSocket carrier, with a distinct TLS endpoint
    # and attested seat certificate. Nothing listens on a public TCP port.
    from distributed_lan import LOOPBACK, WS_OPTIONS, connect, endpoint, tls, websocket_proxy

    async def forward(reader, writer):
        try:
            async with connect(endpoint(origin).removesuffix("/lan") + "/control", **WS_OPTIONS) as ws:
                await websocket_proxy(ws, reader, writer)
        except OSError:
            pass
        finally:
            writer.close()

    async with await asyncio.start_server(forward, LOOPBACK, 0) as relay:
        port = relay.sockets[0].getsockname()[1]
        from agent import ClientError

        for attempt in range(30):
            writer = None
            try:
                reader, writer = await asyncio.open_connection(
                    LOOPBACK, port, ssl=tls(args, server=False), server_hostname="ui-mobile-lan",
                    ssl_handshake_timeout=20, limit=LIMIT,
                )
                while True:
                    try:
                        raw_request = await read(reader, 95 * 60)
                    except (ConnectionError, OSError):
                        # Reconnect cleanly only when idle between host commands.
                        break
                    operation, params = request_parts(raw_request)
                    try:
                        result = await asyncio.to_thread(local_ui, operation, params)
                        response = {"result": result}
                    except ClientError as error:
                        response = {"error": {"code": error.code, "retryable": error.retryable}}
                    except Exception:
                        response = {"error": {"code": "guest_operation_failed"}}
                    await write(writer, response)
                    if operation == "finish":
                        return params["passed"] is True and "error" not in response
            except (ConnectionError, OSError, TimeoutError):
                if attempt == 29:
                    raise
            finally:
                if writer is not None:
                    writer.close()
                    with suppress(OSError, TimeoutError):
                        await asyncio.wait_for(writer.wait_closed(), 3)
            await asyncio.sleep(2)
        raise ConnectionError("Control worker exceeded bounded idle reconnect attempts")
