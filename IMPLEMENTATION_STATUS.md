# Current implementation status

## Working paths

- If location or Android 13+ notification permission is missing, the Car App asks on first launch. Permission grant does not silently start tracking; the user still starts the visible location foreground service. It records timestamped location, accuracy and speed samples to Room, uses fused location with an Android `LocationManager` fallback, and persists detected trips locally.
- Car App trip history, last location, freshness, battery, charging, GPS availability, storage and exposed battery temperature use device/database state. Location and trip history are retained for up to 30 days. Tracking profile changes the sampling interval.
- While the tracking service is running on Wi-Fi, the Car App serves a TLS-only local API. It has a device-bound Android Keystore certificate and a short-lived six-digit pairing code. Pairing requires the owner to enter the private HTTPS address, code and certificate fingerprint shown in Car App settings.
- The Owner App pins the entered certificate fingerprint, exchanges an owner HMAC key over TLS, stores the key encrypted with Android Keystore, and polls authenticated vehicle snapshots. The snapshot includes newest location, trip summaries and supported device health values.
- Both apps now display real OpenStreetMap tiles centered on an actual recorded vehicle fix, with visible attribution. The Owner home and map screens use the system sans-serif type and focus on connection, location freshness, available battery and recent trips. Demo trip/security/health fixtures were removed from Owner data models.
- Owner App now keeps the last authenticated vehicle snapshot encrypted with an Android Keystore-backed key and restores it on restart as offline data. Disconnect clears pairing credentials and that local snapshot. This is a durable encrypted preferences cache; it is not a queryable Room history.
- Authenticated route retrieval is available at `GET /v1/trips/{start}/route`; Owner trip detail fetches persisted trip points and lets the user scrub through the route on an OSM-backed playback map. Up to ten recently viewed routes are cached encrypted, sampled to a bounded 1,500 points each.
- The Car database has non-destructive v1→v2 and v2→v3 migrations for geofences, security events, and command results. GPS fixes detect geofence entry/exit transitions and store them with stable IDs; the UI and API label these as inferred from GPS. Owner can create a 150 m geofence around the latest real fix and toggle saved geofences.
- Authenticated, expiring Owner commands now support fresh location requests, tracking-profile changes, automatic trip detection, and geofence upsert/toggle. The Car App validates requests, stores command results in Room for idempotent retry, and returns an acknowledgement or failure. Owner shows success only after receiving the response. Owner can request revocation of its own trusted device; local credentials are cleared after the Car App confirms.
- Both apps' primary screens now avoid demo records, invented map positions and fake service diagnostics. Unsupported Car App settings and export controls were removed; security status explicitly reports unavailable capabilities instead of claiming protection.

## Still unavailable

- Pairing, snapshots, route transfer, commands and revocation work only when both phones are reachable on the same private Wi-Fi network. There is no QR scanner, internet relay, remote P2P, event outbox, or background reconnection worker. Owner retries with backoff while the app is open. Mobile carrier NAT commonly blocks direct inbound access.
- The Car Connectivity settings tile now reports actual validated internet availability and transport (Wi-Fi/mobile data) separately from local pairing. It explicitly states that public-network Owner access is not configured; cellular data alone does not provide an inbound path through carrier NAT.
- Owner commands are request/response over the local connection; there is no durable command outbox or event acknowledgement cursor yet. There is no UI to list/revoke other trusted devices.
- Map tiles require internet access and send the viewed area to OpenStreetMap. The public tile service is best-effort and has usage limits; it is suitable for development and modest interactive use, not a production availability guarantee. The map provider should be configurable or replaced by a contracted/self-hosted provider before broad deployment.
- Actual trip routes and GPS geofence transitions are implemented. Reverse-geocoded addresses, motion/tow detection, vehicle hardware telemetry, trip export and remote camera/sentry features are not implemented. UI actions for unsupported vehicle controls do not simulate success.

## Highest-priority remaining work from the product documents

1. Add structured Owner-side Room history and an acknowledged sync cursor/outbox for offline delivery of Car events; current encrypted preferences cache stores the latest snapshot plus bounded route cache.
2. Add administration to list/revoke other trusted devices and pairing recovery/key rotation.
3. Configure and deploy a remote connectivity service (signalling plus relay or a user-operated tunnel) and validate it across carrier networks. No universal direct connection works through carrier-grade NAT without an reachable intermediary.
4. Add API, command, pairing, cache, and migration integration tests; run device-level permission, process-death, network-change, battery/thermal, and GPS field testing. Gradle builds alone do not establish release readiness.

Location collection depends on Android permissions, GPS/provider availability, device power, Wi-Fi and foreground-service policies. Android can stop or restrict background work, and continuous operation is not guaranteed on every device.
