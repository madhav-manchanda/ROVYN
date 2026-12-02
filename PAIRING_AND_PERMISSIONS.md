# Local pairing and permissions

## Pair the apps on private Wi-Fi

1. Keep the Car App open and start tracking so Android runs its visible location foreground service and the Car API can listen. For nearby pairing, put both phones on the same trusted Wi-Fi. For remote pairing, register the Car App with the public relay in **Settings → Connectivity**.
2. In Car App **Settings → Connectivity**, show the temporary ROVYN QR code. It contains the six-digit code, current Car certificate fingerprint, and available local or relay route. The code expires after three minutes; generate a fresh code if it expires.
3. In Owner App **Settings → Connectivity**, tap **Scan Car App pairing QR** and scan the code on the Car phone. The Owner App fills the connection fields; review them and tap **Pair with Car App** to explicitly trust the Car. The TLS certificate is still pinned automatically to the fingerprint from the QR, and the Car accepts the one-time code once.
4. The Owner App polls the authenticated snapshot while paired. The Car App remains the source of truth. If Wi-Fi changes, use the address currently shown in Car App settings and pair again if needed.

The QR is generated locally by the Car App and is valid only while its embedded three-minute pairing code is valid. QR data includes no Owner credential or private key. The Owner uses Google Play services Code Scanner, which scans on-device and does not require a ROVYN camera permission prompt; scanner availability requires Google Play services. The code is additionally protected by the Car's failed-attempt lockout and relay rate limits. The Car API uses TLS. Authenticated snapshot requests use timestamped HMAC signatures and replay-resistant nonces. Owner credentials are encrypted with Android Keystore on both devices.

## Permission prompts

### Car App

- **Location (approximate or precise):** if missing, Android asks on first Car App launch. Precise location is preferred for useful vehicle location and trip measurements; Android still permits approximate-only grants. Granting the permission does not start tracking; the user must tap Start Tracking. Denial leaves tracking stopped and the UI reports the permission state.
- **Notifications (Android 13+):** if missing, Android asks on first Car App launch. The service retains its required foreground notification; ROVYN does not hide it. Tracking still requires the user to tap Start Tracking after the permission result.
- **Internet and network state:** declared as normal Android permissions for the local HTTPS API. Android grants these at install time, so there is no runtime permission dialog.

### Owner App

- **Internet and network state:** normal install-time permissions for HTTPS pairing and snapshot refresh. No runtime dialog is needed. The Owner App does not request location, camera, microphone or contacts for the currently implemented features.
- **Camera, location, microphone and contacts:** ROVYN does not declare or request direct camera permission. The optional QR scan is delegated to Google Play services Code Scanner, which handles camera access and returns only the scanned text. Owner location, microphone and contacts are not needed.

Permissions are not requested at app launch. Location access is requested in context when tracking starts. The Owner App only displays the vehicle phone's location and does not need the owner's location for the current feature set.

## API and limitations

- `POST /v1/pair` accepts the one-time code, Owner identity and a random Owner HMAC key over the certificate-pinned TLS connection.
- `GET /v1/snapshot` returns latest location, recent trip summaries and supported Car phone health values; every snapshot request must carry a trusted key ID, current timestamp, unique nonce and valid HMAC.
- `GET /v1/trips/{start}/route` transfers persisted GPS route points over the same authenticated channel.
- `POST /v1/commands` accepts short-lived, signed location-refresh, tracking-profile, automatic-trip-detection, and geofence configuration commands; responses contain the persisted Room command result.
- `POST /v1/trusted/revoke-self` revokes the requesting trusted Owner identity after an authenticated request.
- Snapshot responses include active geofences and recent GPS-inferred entry/exit events.
- The endpoint exists only on the local network while the Car tracking foreground service is active. No cloud business database or relay is used.
- Owner caches its last snapshot and up to ten recently viewed routes encrypted with its Android Keystore key. Cache is cleared on local disconnect. This is not a complete event history or acknowledged offline sync queue.
- Six-digit pairing is supported; QR scanning, trusted-device administration for other owners, automatic discovery, and remote access over carrier networks are not. Direct remote access cannot be assumed to work through carrier-grade NAT; it requires a reachable relay/signalling service or user-operated tunnel.

## Maps and location privacy

Both apps render interactive map tiles from OpenStreetMap and display attribution. The map loads only around an actual recorded fix; without a fix, it shows a waiting state rather than a fabricated marker. Loading the map sends requests for the viewed area to the public map service, so that service can infer the approximate area being viewed. The public tile server is best-effort and has usage limits; broad deployment should use a contracted or self-hosted tile provider selected for the product's privacy, traffic and availability needs. See the [OpenStreetMap tile usage policy](https://operations.osmfoundation.org/policies/tiles/).

Build the modules independently from `car app` and `owner app` using their Gradle wrappers (`:app:assembleDebug`).
