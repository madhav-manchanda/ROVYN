# ROVYN public relay server (Python)

This is a standalone service for an Ubuntu VPS. It is not embedded in either Android app. Both apps connect outbound to the public HTTPS/WebSocket endpoint; the relay forwards an opaque inner Car HTTPS stream and stores no location, trips, vehicle profile, security events, or commands.

## Requirements and run locally

Use Python 3.10+ and pip. From this directory:

```bash
python3 -m venv .venv
. .venv/bin/activate
pip install -r requirements.txt
sudo install -d -o "$USER" -g "$USER" -m 700 /var/lib/rovyn-relay
ROVYN_RELAY_DB=/var/lib/rovyn-relay/relay.sqlite3 python run.py
```

The service listens on `127.0.0.1:8088` by default. `ROVYN_RELAY_HOST` and `ROVYN_RELAY_PORT` can override the bind address and port. Keep it private behind a TLS reverse proxy. `GET /health` returns a basic health status.

## Public VPS setup

1. Point a DNS name (for example `relay.example.com`) at the VPS and obtain a trusted TLS certificate.
2. Install Python 3.10+ and run the commands above as a dedicated unprivileged service user. Keep `/var/lib/rovyn-relay` persistent and readable only by that user. Run it under systemd or another supervisor with restart-on-failure.
3. Allow inbound TCP 443 in the VPS firewall. Do not expose the Python port publicly.
4. Configure Nginx or Caddy for HTTPS and WebSocket upgrades. Preserve `Authorization` and `X-Rovyn-Pair-Code`, overwrite `X-Forwarded-For` with the actual peer IP, disable proxy buffering, and set a long WebSocket read timeout. Example Nginx location:

```nginx
location / {
    proxy_pass http://127.0.0.1:8088;
    proxy_http_version 1.1;
    proxy_set_header Host $host;
    proxy_set_header Upgrade $http_upgrade;
    proxy_set_header Connection "upgrade";
    proxy_set_header Authorization $http_authorization;
    proxy_set_header X-Rovyn-Pair-Code $http_x_rovyn_pair_code;
    proxy_set_header X-Forwarded-For $remote_addr;
    proxy_buffering off;
    proxy_read_timeout 1h;
}
```

5. In Car App → Settings → Connectivity, enter `https://relay.example.com` and register the phone. Copy its relay device ID to Owner App pairing. Pair using the current code and the certificate fingerprint shown by the Car App. Leave the local Car address empty for relay pairing.

The repository includes `deploy/rovyn-relay.service` as a systemd example. Install the project at `/opt/rovyn-relay`, create its `.venv` there, copy the unit to `/etc/systemd/system/rovyn-relay.service`, then run `sudo systemctl daemon-reload && sudo systemctl enable --now rovyn-relay`. The unit uses systemd's dynamic service user and private state directory; the app files should be root-owned and readable by that user.

## Routes and protocol

- `POST /v1/devices/register`: public registration; returns version 1, device ID, and one-time device token.
- `POST /v1/devices/{id}/owners`: device-authenticated registration of a SHA-256 owner-token hash.
- `DELETE /v1/devices/{id}/owners/{hash}`: device-authenticated trusted-owner revocation.
- `POST /v1/devices/{id}/pair-code`: set/clear a hashed six-digit code with an expiry no more than three minutes away.
- `GET /v1/devices/{id}/car`: authenticated WebSocket from Car App.
- `GET /v1/devices/{id}/owner`: authenticated Owner WebSocket, or short-lived pairing-code authentication through `X-Rovyn-Pair-Code`.
- `GET /health`: readiness check.

The regular Car/Owner tunnel forwards binary frames up to 64 KiB. Temporary live-audio connections use `/v1/devices/{id}/audio/car` and `/v1/devices/{id}/audio/owner`; each side must authenticate using its registered device or Owner credential. Audio frames are encrypted end-to-end by the apps before they reach the relay, are limited to 2 KiB, and are forwarded only while both audio sockets are connected. The relay does not write audio to disk, but it can observe IPs, session timing, device IDs, and traffic volume. Audio control text contains a short session identifier and generic connection signals only. Registration is limited to 20 requests per observed IP per hour in process memory; pairing-code attempts are limited to 12 per IP/device per 10 minutes. Use a reverse proxy that replaces (never appends untrusted client data to) `X-Forwarded-For`.

## Storage, privacy, and limits

SQLite stores random device IDs, hashes of device and owner credentials, and short-lived pairing-code hashes. It does not store forwarded payloads or a durable message queue. The VPS can observe IPs, connection timing, device IDs, and traffic volume. Protect the database with filesystem permissions and encrypted backups; schedule backups if device registrations should survive disk loss. Public registration has no account verification, billing, admin console, or device cleanup interface yet. Registration limits are in-memory and reset when the process restarts, so add edge rate limiting and abuse controls before broad public launch.

Worldwide access works only after this service is deployed on a reachable domain with working HTTPS/WSS and entered in the Car App. If either phone loses data service or the VPS is unavailable, the Car App continues local recording and Owner requests report offline until reconnection. Android force-stop, permission revocation, power restrictions, or loss of mobile data can stop the Car service. OSM map tile traffic is separate: the map provider sees the viewed tile coordinates; its public tile servers are best-effort and have usage limits.
