"""ROVYN public relay: opaque TLS byte forwarding only; no vehicle payload storage."""
from __future__ import annotations

import asyncio
import hashlib
import hmac
import json
import logging
import os
import secrets
import sqlite3
import time
import uuid
from collections import defaultdict, deque
from pathlib import Path
from typing import Any

from aiohttp import WSMsgType, web

MAX_JSON_BYTES = 4096
MAX_FRAME_BYTES = 64 * 1024
PAIR_RATE_WINDOW = 10 * 60
PAIR_RATE_LIMIT = 12
REGISTRATION_WINDOW = 60 * 60
REGISTRATION_LIMIT = 20

logging.basicConfig(level=os.getenv("ROVYN_LOG_LEVEL", "INFO"))
log = logging.getLogger("rovyn_relay")


class Relay:
    def __init__(self, database_path: str):
        self.db_path = database_path
        Path(database_path).parent.mkdir(parents=True, exist_ok=True)
        self.db = sqlite3.connect(database_path, check_same_thread=False)
        self.db.execute("PRAGMA journal_mode=WAL")
        self.db.execute("PRAGMA foreign_keys=ON")
        self.db.executescript("""
            CREATE TABLE IF NOT EXISTS devices (
              device_id TEXT PRIMARY KEY, token_hash TEXT NOT NULL, created_at INTEGER NOT NULL
            );
            CREATE TABLE IF NOT EXISTS owners (
              device_id TEXT NOT NULL, token_hash TEXT NOT NULL, created_at INTEGER NOT NULL,
              PRIMARY KEY(device_id, token_hash),
              FOREIGN KEY(device_id) REFERENCES devices(device_id) ON DELETE CASCADE
            );
            CREATE TABLE IF NOT EXISTS pair_codes (
              device_id TEXT PRIMARY KEY, code_hash TEXT NOT NULL, expires_at INTEGER NOT NULL,
              FOREIGN KEY(device_id) REFERENCES devices(device_id) ON DELETE CASCADE
            );
        """)
        self.db.commit()
        self.db_lock = asyncio.Lock()
        self.peers: dict[str, dict[str, web.WebSocketResponse | None]] = {}
        self.audio_peers: dict[str, dict[str, web.WebSocketResponse | None]] = {}
        self.registration_attempts: dict[str, deque[float]] = defaultdict(deque)
        self.pair_attempts: dict[str, deque[float]] = defaultdict(deque)
        self.app = web.Application(client_max_size=MAX_JSON_BYTES, middlewares=[self.errors])
        self.app.router.add_get("/health", self.health)
        self.app.router.add_post("/v1/devices/register", self.register)
        self.app.router.add_post("/v1/devices/{device_id}/owners", self.add_owner)
        self.app.router.add_delete("/v1/devices/{device_id}/owners/{owner_hash}", self.remove_owner)
        self.app.router.add_post("/v1/devices/{device_id}/pair-code", self.set_pair_code)
        self.app.router.add_get("/v1/devices/{device_id}/car", self.car_socket)
        self.app.router.add_get("/v1/devices/{device_id}/owner", self.owner_socket)
        self.app.router.add_get("/v1/devices/{device_id}/audio/car", self.audio_car_socket)
        self.app.router.add_get("/v1/devices/{device_id}/audio/owner", self.audio_owner_socket)
        self.app.on_cleanup.append(self.cleanup)

    @web.middleware
    async def errors(self, request: web.Request, handler):
        try:
            return await handler(request)
        except web.HTTPException:
            raise
        except Exception:
            # Never emit headers, request bodies, or exception text that could include credentials.
            log.exception("request failed method=%s path=%s", request.method, request.path)
            return web.json_response({"error": "internal server error"}, status=500)

    async def health(self, request: web.Request) -> web.Response:
        return web.json_response({"status": "ok", "version": 1})

    async def register(self, request: web.Request) -> web.Response:
        ip = self.client_ip(request)
        if not self.allowed(self.registration_attempts, ip, REGISTRATION_WINDOW, REGISTRATION_LIMIT):
            return web.json_response({"error": "registration rate limit exceeded"}, status=429)
        device_id = str(uuid.uuid4())
        token = secrets.token_urlsafe(32)
        async with self.db_lock:
            self.db.execute("INSERT INTO devices VALUES(?,?,?)", (device_id, self.hash(token), int(time.time() * 1000)))
            self.db.commit()
        return web.json_response({"version": 1, "deviceId": device_id, "deviceToken": token})

    async def add_owner(self, request: web.Request) -> web.Response:
        device_id = request.match_info["device_id"]
        if not await self.auth_device(device_id, self.bearer(request)):
            return web.json_response({"error": "device authentication failed"}, status=401)
        body = await self.json_body(request)
        if isinstance(body, web.Response):
            return body
        owner_hash = body.get("ownerTokenHash", "")
        if not isinstance(owner_hash, str) or len(owner_hash) != 64 or any(c not in "0123456789abcdef" for c in owner_hash):
            return web.json_response({"error": "invalid owner token hash"}, status=400)
        async with self.db_lock:
            self.db.execute("INSERT OR REPLACE INTO owners VALUES(?,?,?)", (device_id, owner_hash, int(time.time() * 1000)))
            self.db.commit()
        return web.json_response({"registered": True})

    async def remove_owner(self, request: web.Request) -> web.Response:
        device_id, owner_hash = request.match_info["device_id"], request.match_info["owner_hash"]
        if not await self.auth_device(device_id, self.bearer(request)):
            return web.json_response({"error": "device authentication failed"}, status=401)
        if len(owner_hash) != 64 or any(c not in "0123456789abcdef" for c in owner_hash):
            return web.json_response({"error": "invalid owner token hash"}, status=400)
        async with self.db_lock:
            self.db.execute("DELETE FROM owners WHERE device_id=? AND token_hash=?", (device_id, owner_hash))
            self.db.commit()
        return web.json_response({"revoked": True})

    async def set_pair_code(self, request: web.Request) -> web.Response:
        device_id = request.match_info["device_id"]
        if not await self.auth_device(device_id, self.bearer(request)):
            return web.json_response({"error": "device authentication failed"}, status=401)
        body = await self.json_body(request)
        if isinstance(body, web.Response):
            return body
        code, expires = body.get("code", ""), body.get("expiresAtMillis", 0)
        now_ms = int(time.time() * 1000)
        if not isinstance(code, str) or not isinstance(expires, int):
            return web.json_response({"error": "invalid pairing code"}, status=400)
        if code and (len(code) != 6 or not code.isdigit() or expires <= now_ms or expires > now_ms + 180_000):
            return web.json_response({"error": "invalid pairing code"}, status=400)
        async with self.db_lock:
            if code:
                self.db.execute("INSERT OR REPLACE INTO pair_codes VALUES(?,?,?)", (device_id, self.hash(code), expires))
            else:
                self.db.execute("DELETE FROM pair_codes WHERE device_id=?", (device_id,))
            self.db.commit()
        return web.json_response({"updated": True})

    async def car_socket(self, request: web.Request) -> web.StreamResponse:
        device_id = request.match_info["device_id"]
        if not await self.auth_device(device_id, self.bearer(request)):
            raise web.HTTPUnauthorized(text="untrusted device")
        ws = web.WebSocketResponse(max_msg_size=MAX_FRAME_BYTES, heartbeat=25, autoping=True)
        await ws.prepare(request)
        peer = self.peers.setdefault(device_id, {"car": None, "owner": None})
        old_car, owner = peer["car"], peer["owner"]
        peer["car"] = ws
        if old_car is not None and not old_car.closed:
            await old_car.close(code=1000, message=b"replaced")
        if owner is not None and not owner.closed:
            await owner.send_str('{"type":"connected"}')
        try:
            async for message in ws:
                if message.type == WSMsgType.BINARY:
                    target = peer.get("owner")
                    if target is not None and not target.closed:
                        await target.send_bytes(message.data)
                elif message.type in (WSMsgType.ERROR, WSMsgType.CLOSE, WSMsgType.CLOSED):
                    break
                # Text frames are intentionally ignored; only opaque inner-TLS bytes are forwarded.
        finally:
            if peer.get("car") is ws:
                peer["car"] = None
            owner = peer.get("owner")
            if owner is not None and not owner.closed:
                await owner.send_str('{"type":"car_disconnected"}')
            self.prune_peer(device_id, peer)
        return ws

    async def owner_socket(self, request: web.Request) -> web.StreamResponse:
        device_id = request.match_info["device_id"]
        token = self.bearer(request)
        pair_code = request.headers.get("X-Rovyn-Pair-Code", "")
        if not await self.auth_owner(device_id, token):
            ip = self.client_ip(request)
            key = f"{ip}:{device_id}"
            if not self.allowed(self.pair_attempts, key, PAIR_RATE_WINDOW, PAIR_RATE_LIMIT):
                raise web.HTTPTooManyRequests(text="pairing rate limit exceeded")
            if not await self.auth_pair_code(device_id, pair_code):
                raise web.HTTPUnauthorized(text="untrusted owner or invalid pairing code")
        ws = web.WebSocketResponse(max_msg_size=MAX_FRAME_BYTES, heartbeat=25, autoping=True)
        await ws.prepare(request)
        peer = self.peers.setdefault(device_id, {"car": None, "owner": None})
        car, old_owner = peer.get("car"), peer.get("owner")
        if car is None or car.closed:
            await ws.close(code=1013, message=b"car device is offline")
            self.prune_peer(device_id, peer)
            return ws
        peer["owner"] = ws
        if old_owner is not None and not old_owner.closed:
            await old_owner.close(code=1000, message=b"replaced")
        await car.send_str('{"type":"owner_connected"}')
        try:
            async for message in ws:
                if message.type == WSMsgType.BINARY:
                    current_car = peer.get("car")
                    if current_car is not None and not current_car.closed:
                        await current_car.send_bytes(message.data)
                elif message.type in (WSMsgType.ERROR, WSMsgType.CLOSE, WSMsgType.CLOSED):
                    break
        finally:
            if peer.get("owner") is ws:
                peer["owner"] = None
            car = peer.get("car")
            if car is not None and not car.closed:
                await car.send_str('{"type":"owner_disconnected"}')
            self.prune_peer(device_id, peer)
        return ws

    async def audio_car_socket(self, request: web.Request) -> web.StreamResponse:
        """Ephemeral encrypted audio frames; the relay never decodes or stores them."""
        device_id = request.match_info["device_id"]
        if not await self.auth_device(device_id, self.bearer(request)):
            raise web.HTTPUnauthorized(text="untrusted device")
        return await self._audio_socket(request, device_id, "audio_car", "audio_owner")

    async def audio_owner_socket(self, request: web.Request) -> web.StreamResponse:
        device_id = request.match_info["device_id"]
        if not await self.auth_owner(device_id, self.bearer(request)):
            raise web.HTTPUnauthorized(text="untrusted owner")
        return await self._audio_socket(request, device_id, "audio_owner", "audio_car")

    async def _audio_socket(self, request: web.Request, device_id: str, side: str, other: str) -> web.StreamResponse:
        peer = self.peers.get(device_id)
        if peer is None or peer.get("car") is None or peer["car"].closed:
            raise web.HTTPServiceUnavailable(text="car device is offline")
        ws = web.WebSocketResponse(max_msg_size=4096, heartbeat=20, autoping=True)
        await ws.prepare(request)
        peer = self.audio_peers.setdefault(device_id, {"audio_car": None, "audio_owner": None})
        previous = peer.get(side)
        peer[side] = ws
        if previous is not None and not previous.closed:
            await previous.close(code=1000, message=b"replaced")
        target = peer.get(other)
        if target is not None and not target.closed:
            await target.send_str("audio_peer_connected")
        if side == "audio_owner":
            car = peer.get("audio_car")
            if car is not None and not car.closed:
                await car.send_str("audio_peer_connected")
        try:
            async for message in ws:
                target = peer.get(other)
                if message.type == WSMsgType.BINARY and target is not None and not target.closed:
                    if len(message.data) <= 2048:
                        await target.send_bytes(message.data)
                elif message.type == WSMsgType.TEXT:
                    # Relay control is intentionally generic; do not route user data or audio payload here.
                    if side == "audio_car" and message.data.startswith("audio:") and len(message.data) <= 100:
                        if target is not None and not target.closed:
                            await target.send_str(message.data)
                elif message.type in (WSMsgType.ERROR, WSMsgType.CLOSE, WSMsgType.CLOSED):
                    break
        finally:
            if peer.get(side) is ws:
                peer[side] = None
            target = peer.get(other)
            if target is not None and not target.closed:
                await target.close(code=1000, message=b"audio session ended")
            if peer.get("audio_car") is None and peer.get("audio_owner") is None:
                self.audio_peers.pop(device_id, None)
        return ws

    async def json_body(self, request: web.Request) -> dict[str, Any] | web.Response:
        if request.content_length is not None and request.content_length > MAX_JSON_BYTES:
            return web.json_response({"error": "request too large"}, status=413)
        try:
            raw = await request.read()
            if len(raw) > MAX_JSON_BYTES:
                return web.json_response({"error": "request too large"}, status=413)
            body = json.loads(raw or b"{}")
            if not isinstance(body, dict):
                raise ValueError("object required")
            return body
        except (UnicodeDecodeError, json.JSONDecodeError, ValueError):
            return web.json_response({"error": "invalid JSON"}, status=400)

    async def auth_device(self, device_id: str, token: str) -> bool:
        if not token:
            return False
        async with self.db_lock:
            row = self.db.execute("SELECT token_hash FROM devices WHERE device_id=?", (device_id,)).fetchone()
        return row is not None and hmac.compare_digest(row[0], self.hash(token))

    async def auth_owner(self, device_id: str, token: str) -> bool:
        if not token:
            return False
        token_hash = self.hash(token)
        async with self.db_lock:
            row = self.db.execute("SELECT 1 FROM owners WHERE device_id=? AND token_hash=?", (device_id, token_hash)).fetchone()
        return row is not None

    async def auth_pair_code(self, device_id: str, code: str) -> bool:
        if len(code) != 6 or not code.isdigit():
            return False
        async with self.db_lock:
            row = self.db.execute("SELECT code_hash, expires_at FROM pair_codes WHERE device_id=?", (device_id,)).fetchone()
        return row is not None and row[1] > int(time.time() * 1000) and hmac.compare_digest(row[0], self.hash(code))

    @staticmethod
    def hash(value: str) -> str:
        return hashlib.sha256(value.encode("utf-8")).hexdigest()

    @staticmethod
    def bearer(request: web.Request) -> str:
        header = request.headers.get("Authorization", "")
        prefix = "Bearer "
        return header[len(prefix):].strip() if header.startswith(prefix) else ""

    @staticmethod
    def client_ip(request: web.Request) -> str:
        # Configure the reverse proxy to replace X-Forwarded-For with its observed peer IP.
        forwarded = request.headers.get("X-Forwarded-For", "").split(",", 1)[0].strip()
        return forwarded or request.remote or "unknown"

    @staticmethod
    def allowed(counters: dict[str, deque[float]], key: str, window: int, limit: int) -> bool:
        now = time.monotonic()
        attempts = counters[key]
        while attempts and now - attempts[0] > window:
            attempts.popleft()
        if len(attempts) >= limit:
            return False
        attempts.append(now)
        return True

    def prune_peer(self, device_id: str, peer: dict[str, web.WebSocketResponse | None]) -> None:
        if peer.get("car") is None and peer.get("owner") is None:
            self.peers.pop(device_id, None)

    async def cleanup(self, app: web.Application) -> None:
        for peer in list(self.peers.values()):
            for ws in peer.values():
                if ws is not None and not ws.closed:
                    await ws.close(code=1001, message=b"server shutdown")
        async with self.db_lock:
            self.db.close()


def create_app() -> web.Application:
    database = os.getenv("ROVYN_RELAY_DB", "/var/lib/rovyn-relay/relay.sqlite3")
    relay = Relay(database)
    return relay.app


if __name__ == "__main__":
    app = create_app()
    host = os.getenv("ROVYN_RELAY_HOST", "127.0.0.1")
    port = int(os.getenv("ROVYN_RELAY_PORT", "8088"))
    web.run_app(app, host=host, port=port, access_log=None, shutdown_timeout=10)

