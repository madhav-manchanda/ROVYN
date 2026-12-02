from rovyn_relay.server import create_app
from aiohttp import web
import os

if __name__ == "__main__":
    web.run_app(
        create_app(),
        host=os.getenv("ROVYN_RELAY_HOST", "127.0.0.1"),
        port=int(os.getenv("ROVYN_RELAY_PORT", "8088")),
        access_log=None,
        shutdown_timeout=10,
    )
