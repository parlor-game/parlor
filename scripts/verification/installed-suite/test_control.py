import asyncio
import json
from contextlib import suppress
import hashlib
from pathlib import Path
import tempfile
import unittest
from unittest.mock import AsyncMock, Mock, patch

from control import Broker, LIMIT, RemoteUI, encode, read, request_parts


class ProtocolTest(unittest.IsolatedAsyncioTestCase):
    async def test_length_and_termination_are_required(self):
        for payload in (b'{"valid": true}', b""):
            reader = asyncio.StreamReader()
            reader.feed_data(payload)
            reader.feed_eof()
            with self.assertRaises(ConnectionError):
                await read(reader, 1)
        with self.assertRaises(ValueError):
            encode({"data": "x" * LIMIT})

    async def test_round_trip_preserves_nested_ui_data(self):
        message = {"result": {"label": "اسم اللاعب", "nodes": [{"label": "Play"}]}}
        reader = asyncio.StreamReader()
        reader.feed_data(encode(message))
        self.assertEqual(message, await read(reader, 1))

    async def test_worker_auth_rejects_unknown_duplicate_and_host_certs(self):
        guest = hashlib.sha256(b"guest").digest()
        host = hashlib.sha256(b"host").digest()
        broker = Broker({guest: 2, host: 1})
        broker.guests[2] = object()
        for certificate in (b"unknown", b"host", b"guest"):
            writer = Mock()
            writer.get_extra_info.return_value.getpeercert.return_value = certificate
            await broker.attach(None, writer)
            writer.close.assert_called_once()

    async def test_malformed_or_unsupported_operation_is_rejected(self):
        for request in ({}, {"operation": "app.wait_ready", "args": []},
                        {"operation": "shell", "args": {"cmd": "echo"}}):
            with self.subTest(request=request), self.assertRaises(ValueError):
                request_parts(request)

    async def test_host_guest_exchange_routes_a_request_and_finishes(self):
        guest_cert = b"synthetic guest certificate"
        broker = Broker({hashlib.sha256(guest_cert).digest(): 2})
        reader = asyncio.StreamReader()
        writer = Mock(drain=AsyncMock())
        writer.get_extra_info.return_value.getpeercert.return_value = guest_cert
        writer.write.side_effect = lambda payload: reader.feed_data(
            encode({"result": {"received": request_parts(json.loads(payload))[0]}})
        )
        task = asyncio.create_task(broker.attach(reader, writer))
        with tempfile.TemporaryDirectory() as directory:
            path = str(Path(directory) / "control.sock")
            server = await asyncio.start_unix_server(broker.call, path, limit=LIMIT)
            try:
                seat = RemoteUI(path, 2)
                result = await asyncio.to_thread(seat.call, "app.status", {"id": "my.app"})
                self.assertEqual({"received": "app.status"}, result)
                result = await asyncio.to_thread(seat.call, "finish", {"passed": True})
                self.assertEqual({"received": "finish"}, result)
                await asyncio.wait_for(task, 1)
                self.assertFalse(broker.guests)
                with self.assertRaises(ConnectionError):
                    await asyncio.to_thread(seat.call, "app.status", wait=0)
            finally:
                server.close()
                await server.wait_closed()
                task.cancel()
                with suppress(asyncio.CancelledError):
                    await task

    async def test_host_rejects_concurrent_action_without_replaying_it(self):
        broker = Broker({})
        broker.busy.add(2)
        reader = asyncio.StreamReader()
        reader.feed_data(encode({"seat": 2, "request": {"operation": "app.status", "args": {}}}))
        writer = Mock(drain=AsyncMock())
        await broker.call(reader, writer)
        writer.write.assert_called_once_with(encode({"failed": True}))

    async def test_timeout_retires_guest_without_retrying_mutation(self):
        broker = Broker({})
        departed = asyncio.Event()
        guest = Mock(drain=AsyncMock())
        broker.guests[2] = asyncio.StreamReader(), guest, departed
        reader = asyncio.StreamReader()
        action = {"operation": "app.restart", "args": {"id": "my.app"}}
        reader.feed_data(encode({"seat": 2, "request": action}))
        reply = Mock(drain=AsyncMock())
        with patch("control.CALL_TIMEOUT", 0.02):
            await broker.call(reader, reply)
        self.assertTrue(departed.is_set())
        guest.write.assert_called_once_with(encode(action))
        reply.write.assert_called_once_with(encode({"failed": True}))

    async def test_idle_eof_retires_guest_slot_so_authenticated_seat_can_reconnect(self):
        guest_cert = b"synthetic idle guest"
        broker = Broker({hashlib.sha256(guest_cert).digest(): 5})
        first_reader = asyncio.StreamReader()
        first_writer = Mock(drain=AsyncMock())
        first_writer.get_extra_info.return_value.getpeercert.return_value = guest_cert
        first_task = asyncio.create_task(broker.attach(first_reader, first_writer))
        await asyncio.sleep(0)
        self.assertIn(5, broker.guests)
        first_reader.feed_eof()
        await asyncio.wait_for(first_task, 2)
        self.assertNotIn(5, broker.guests)
        first_writer.close.assert_called_once()
        second_reader = asyncio.StreamReader()
        second_writer = Mock(drain=AsyncMock())
        second_writer.get_extra_info.return_value.getpeercert.return_value = guest_cert
        second_task = asyncio.create_task(broker.attach(second_reader, second_writer))
        await asyncio.sleep(0)
        self.assertIn(5, broker.guests)
        second_reader.feed_eof()
        await asyncio.wait_for(second_task, 2)

    async def test_remote_ui_error_includes_seat_operation_and_closed_code(self):
        import sys
        from types import SimpleNamespace

        class FakeClientError(Exception):
            def __init__(self, message, status=None, payload=None):
                super().__init__(message)
                self.status = status
                self.payload = payload
                err = payload.get("error", {}) if isinstance(payload, dict) else {}
                self.code = err.get("code") if isinstance(err, dict) else None
                self.retryable = err.get("retryable") if isinstance(err, dict) else None

        guest_cert = b"synthetic error guest"
        broker = Broker({hashlib.sha256(guest_cert).digest(): 3})
        reader = asyncio.StreamReader()
        writer = Mock(drain=AsyncMock())
        writer.get_extra_info.return_value.getpeercert.return_value = guest_cert
        writer.write.side_effect = lambda _: reader.feed_data(
            encode({"error": {"code": "stale_snapshot", "retryable": True}})
        )
        task = asyncio.create_task(broker.attach(reader, writer))
        with tempfile.TemporaryDirectory() as directory:
            path = str(Path(directory) / "control.sock")
            server = await asyncio.start_unix_server(broker.call, path, limit=LIMIT)
            try:
                seat = RemoteUI(path, 3)
                with patch.dict(sys.modules, {"agent": SimpleNamespace(ClientError=FakeClientError)}):
                    with self.assertRaises(FakeClientError) as raised:
                        await asyncio.to_thread(seat.call, "element.click", {"ref": "n1"})
                self.assertEqual("Guest seat 3 element.click failed (stale_snapshot)", str(raised.exception))
                self.assertEqual("stale_snapshot", raised.exception.code)
                self.assertTrue(raised.exception.retryable)
            finally:
                server.close()
                await server.wait_closed()
                task.cancel()
                with suppress(asyncio.CancelledError):
                    await task

    async def test_remote_ui_retries_idempotent_read_but_not_mutation_after_carrier_drop(self):
        replies = iter([
            encode({"failed": True}),
            encode({"available": False}),
            encode({"available": True, "reply": {"result": {"nodes": []}}}),
            encode({"failed": True}),
        ])
        received = []

        async def handle(reader, writer):
            received.append(await read(reader, 1))
            writer.write(next(replies))
            await writer.drain()
            writer.close()

        with tempfile.TemporaryDirectory() as directory:
            path = str(Path(directory) / "control.sock")
            server = await asyncio.start_unix_server(handle, path, limit=LIMIT)
            try:
                seat = RemoteUI(path, 2)
                with patch("control.time.sleep"):
                    result = await asyncio.to_thread(seat.call, "tree.snapshot", {"format": "compact"}, wait=5)
                self.assertEqual({"nodes": []}, result)
                self.assertEqual(3, len(received))
                with patch("control.time.sleep"), self.assertRaises(ConnectionError):
                    await asyncio.to_thread(seat.call, "element.click", {"ref": "n1"}, wait=5)
                self.assertEqual(4, len(received))
            finally:
                server.close()
                await server.wait_closed()
