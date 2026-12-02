# System Architecture

> **Product scope:** A global, vehicle-agnostic product made of two Android applications: **Car App** (installed on a phone kept in a vehicle) and **Owner App** (installed on the owner's phone). The architecture must support multiple vehicles, multiple authorised owners, optional vehicle hardware, different countries, and unreliable mobile networks.

## 1. Architecture goals

1. Reliable location and security monitoring under Android background-execution constraints.
2. Local-first data capture: loss of internet must not erase trips or events.
3. Low mobile-data and battery consumption through adaptive sampling, batching, compression, and bounded background work.
4. Secure remote access without trusting the mobile network.
5. Vehicle-agnostic core; OEM/OBD features are isolated adapters.
6. Clear privacy boundaries, especially for microphone and other sensitive sensors.
7. Testable modules with explicit interfaces and observable health.
8. Avoid a vendor-operated application backend as a default product dependency, while being honest about the signalling/relay infrastructure required for reliable remote connectivity.

## 2. Recommended technology stack

### Android applications

| Layer | Technology | Reason |
|---|---|---|
| Language | Kotlin | First-class Android support, coroutines, type safety |
| UI | Jetpack Compose + Material 3 | Native, accessible, maintainable UI |
| Architecture | Clean Architecture + MVVM/UDF | Separation of UI, domain, and platform code |
| Async work | Kotlin Coroutines + Flow | Structured concurrency and observable streams |
| Dependency injection | Hilt (or Koin if project simplicity requires it) | Explicit dependencies and testability |
| Local database | Room over SQLite | Transactions, migrations, offline persistence |
| Preferences | DataStore | Typed settings and configuration |
| Location | Google Play services Fused Location Provider with Android LocationManager fallback | Efficient location when services are available |
| Motion | Android SensorManager / Activity Recognition where supported | Movement classification and adaptive sampling |
| Background work | Foreground services for ongoing location; WorkManager for deferrable sync/maintenance | Android-compliant lifecycle handling |
| Networking | OkHttp; Ktor client/server only where a clear need exists | Efficient HTTP/WebSocket transport |
| Serialization | Kotlinx Serialization | Typed protocol models |
| Security | Android Keystore, TLS, AEAD encryption, Android BiometricPrompt for owner-side unlock | Key protection and secure transport |
| Audio | WebRTC native Android SDK + Opus | Low-latency adaptive audio, encrypted media transport |
| Testing | JUnit, MockK, Turbine, Robolectric where suitable, Android instrumentation, Macrobenchmark | Unit, integration, lifecycle, and performance testing |
| Build | Gradle Kotlin DSL, version catalog, convention plugins | Reproducible builds and dependency governance |

Use the same Kotlin protocol/domain model modules where practical, but keep Car App and Owner App independently deployable Android applications. Do not force a shared UI module if it complicates release or dependency management.

### Optional companion tools
- Small self-hostable signalling service: Kotlin/Ktor or another lightweight, well-maintained server stack.
- STUN/TURN: coturn or a maintained equivalent.
- No central business database is required for a self-hosted deployment. If a hosted service is later offered, it must be optional and privacy-minimising.
- CI: GitHub Actions for lint, unit tests, dependency checks, build, and release automation.

## 3. Two-application model

### 3.1 Car App (vehicle-side phone)

Responsibilities:
- Obtain location with explicit Android permissions.
- Detect parked/driving/movement states.
- Persist location points, trips, alerts, and pending sync events locally.
- Apply user-configured tracking and power policies.
- Maintain device identity and accept authenticated commands.
- Expose accurate health status to the Owner App.
- Integrate optional OBD/BLE hardware through isolated adapters.
- Run a consent-gated cabin-audio session only after an occupant explicitly accepts/activates it.
- Recover safely after process death, reboot, app update, storage pressure, or network loss.

Key modules:
1. **app-shell** — application startup, navigation, dependency graph.
2. **tracking-domain** — tracking state machine, location policy, trip rules.
3. **location-platform** — Fused Location Provider and platform fallback.
4. **motion-engine** — sensor sampling, parked/driving classification.
5. **security-engine** — geofence evaluation, movement events, alert rules.
6. **local-data** — Room entities, DAOs, migrations, retention and encryption policy.
7. **sync-engine** — durable outbox, batching, retry, acknowledgements, conflict handling.
8. **device-identity** — pairing, key storage, owner/device trust.
9. **command-engine** — authenticated commands, expiry, idempotency, audit trail.
10. **health-monitor** — component heartbeats, GPS/network/storage/power status.
11. **power-policy** — adaptive sampling, charging state, thermal and low-battery policy.
12. **vehicle-adapters** — OBD-II, BLE sensors, external GNSS, accessory abstractions.
13. **audio-session** — consent state machine, microphone capture, WebRTC, stop/expiry handling.
14. **diagnostics** — bounded logs, redaction, export.

Car App operating modes:
- **Parked:** low-rate location and motion sampling; avoid constant network chatter.
- **Driving:** higher-rate location and trip recording, adapted to speed and accuracy.
- **Security event:** temporarily increase sampling and prioritise event delivery.
- **Offline:** persist all essential events locally; retry with backoff.
- **Low power / thermal pressure:** reduce nonessential sensors and sampling while preserving critical state reporting where possible.
- **Audio session:** isolated, time-bounded, consent-gated foreground service; never required for tracking.

Android constraints:
- Ongoing location requires the appropriate runtime permissions and foreground-service declarations/notification according to the Android version and policy.
- Do not promise an invisible or kill-proof service. Android OEM battery managers may still restrict background work.
- The app must not attempt to suppress required system disclosures or microphone indicators.
- App-generated sounds and vibration are disabled for routine operation, but required system UI/notifications remain visible.
- Boot recovery must respect Android background-start restrictions and user-granted permissions.

### 3.2 Owner App (owner-side phone)

Responsibilities:
- Pair and manage one or more Car App devices.
- Present live/last-known location and truthful connectivity state.
- Show trips, security events, and health information.
- Send authenticated, expiring commands.
- Manage geofences, tracking profiles, trusted owners, privacy, and retention.
- Request optional diagnostics and vehicle data.
- Start a consent request for a cabin-audio session; display audio only after the in-car occupant has accepted/activated it.
- Provide data export and account/device recovery paths.

Key modules:
1. **owner-ui** — dashboard, maps, vehicle details, trips, alerts, settings.
2. **vehicle-registry** — multiple vehicle/device records and ownership.
3. **pairing-client** — QR/local pairing, identity verification, key exchange.
4. **connection-manager** — LAN, direct P2P, optional relay, state and quality reporting.
5. **command-client** — signed commands, expiry, idempotency, acknowledgement.
6. **trip-viewer** — route history, filters, exports.
7. **alert-center** — event timeline, quiet hours, escalation.
8. **audio-controller** — consent request status, session lifecycle, playback and stop.
9. **privacy-center** — access, retention, export, deletion, trusted devices.
10. **diagnostics-viewer** — component health and support bundle.

## 4. Communication architecture and the no-backend trade-off

### 4.1 The important constraint

A phone on a mobile carrier is commonly behind carrier-grade NAT and/or restrictive firewalls. The Owner App usually cannot open an arbitrary inbound connection directly to the Car App. A direct peer-to-peer path may work in some network combinations, but it cannot be guaranteed globally.

Remote real-time audio and reliable remote commands need:
- a way for the two phones to discover each other and exchange connection metadata (signalling); and
- a relay path when direct NAT traversal fails (TURN or another relay).

Therefore, **“no hosted backend” and “reliable remote access from anywhere” are competing requirements**. Do not claim both are guaranteed simultaneously.

### 4.2 Supported deployment modes

**Mode A — Local-only**
- Owner and Car phones communicate on the same Wi-Fi/hotspot/LAN.
- No internet service is needed for local commands or local data access.
- Not suitable for remote tracking when the owner is elsewhere.

**Mode B — Direct peer-to-peer**
- Phones exchange signalling through an agreed bootstrap method and attempt ICE/STUN traversal.
- WebRTC DataChannels carry commands/telemetry; WebRTC media carries consent-based audio.
- No TURN relay is used if a direct path succeeds.
- Some carrier/network combinations will fail. Report this honestly and fall back without losing local data.

**Mode C — User-operated self-hosted connectivity (recommended for dependable remote access)**
- User deploys a minimal signalling endpoint and TURN relay, for example on a VPS or home server with public reachability.
- Service handles connection setup and relays packets only when direct P2P fails.
- It should not need to store trip history or act as the product's central database.
- Secrets, TLS, firewall rules, rate limits, monitoring, updates, and bandwidth costs remain the operator's responsibility.
- A managed relay may be offered later as an explicit optional service, with clear privacy and cost disclosure.

### 4.3 Network protocol responsibilities

- **Signalling:** HTTPS/WebSocket; exchange short-lived SDP/ICE/session metadata only.
- **Direct telemetry/commands:** WebRTC DataChannel or an authenticated direct transport once peers connect.
- **Audio:** WebRTC media with DTLS-SRTP and Opus; adaptive bitrate and packet-loss handling.
- **Local setup:** QR code + short-lived local pairing session; verify both device identities.
- **Fallback:** Store-and-forward for non-urgent telemetry; SMS can be an optional small-message fallback only if the user enables it and local carrier rules/costs are understood.
- **No unauthenticated open embedded HTTP server on the public internet.** A local Ktor server, if added, is LAN-only by default and must authenticate every request.

## 5. Pairing, identity, and trust

1. Car App creates a random device identity and asymmetric key pair.
2. Private key is generated/stored using Android Keystore where supported.
3. Owner initiates pairing by scanning a short-lived QR code displayed on the Car App, or by a verified local pairing flow.
4. Both sides display a short authentication code/fingerprint for user confirmation.
5. Exchange public keys and issue a device-specific credential.
6. Owner can revoke a lost phone or trusted owner immediately when connectivity returns.
7. Every command includes a unique ID, timestamp/expiry, nonce, and authenticated signature/MAC.
8. Reject expired, duplicated, malformed, or unauthorised commands.
9. Support key rotation and recovery without silently trusting a replacement device.

For multiple owners, use explicit roles (owner, trusted viewer, driver/temporary access) and least privilege.

## 6. Data architecture

### 6.1 Car App local database

Room/SQLite tables (initial conceptual model):
- VehicleProfile
- DeviceIdentity
- TrustedOwner
- LocationPoint
- Trip
- TripSegment
- SecurityEvent
- Geofence
- TrackingPolicy
- CommandInbox
- CommandResult
- SyncOutbox
- ComponentHealth
- AdapterDevice
- DiagnosticSnapshot
- AudioSessionMetadata (session metadata only; no audio payload by default)

### 6.2 Owner App local database
- Vehicle
- PairedDevice
- TrustedOwner
- CachedLocation
- TripSummary
- SecurityEvent
- Geofence
- UserPreferences
- CommandHistory
- SyncCursor
- PrivacySettings

### 6.3 Persistence rules
- Use transactions for related writes.
- Use schema migrations; never wipe user data as a migration strategy.
- Use bounded queues and configurable retention.
- Persist an event before attempting network transmission.
- Delete or mark outbox events only after an authenticated acknowledgement.
- Use idempotency keys so retries cannot create duplicate trips/events.
- Keep UTC timestamps internally; localise only in UI.
- Protect sensitive local data with platform-backed encryption where practical; document key-loss implications.
- Backups must not silently copy sensitive location history to an unapproved cloud account.

## 7. Location and power strategy

- Use Fused Location Provider when Google Play services are present; provide a tested Android LocationManager fallback for devices/regions without it.
- Request location at adaptive intervals and distance thresholds.
- Batch points when parked or offline.
- Use motion classification to avoid high-rate GPS while stationary.
- Increase sampling during trips or security events.
- Track location quality and age; do not display stale data as live.
- Use WorkManager for deferrable sync, cleanup, and maintenance—not for precise continuous tracking.
- Use a foreground service only for user-visible, ongoing location tracking as required by Android.
- Avoid indefinite wake locks and unnecessary polling.
- Provide configurable data profiles and measured data-consumption reporting.
- Monitor phone battery, charging, and thermal state where available.
- Recommend a quality automotive-rated power adapter and safe installation; software cannot protect a phone from extreme cabin heat or poor electrical supply.

## 8. Reliability and service-level objectives

Targets are engineering goals, not guarantees. Define measurement windows and exclude only explicitly documented external dependencies.

Initial proposed SLOs for a supported, powered device with permissions granted:
- At least 99% of locally generated location/security events are persisted successfully.
- At least 99% of eligible telemetry batches are delivered within the configured delivery window when a supported network path is available.
- No acknowledged event is silently lost.
- Automatic retry and recovery after transient network failure.
- Clear stale/offline state when the remote side cannot be reached.
- No unbounded retry loops, database growth, logs, or battery drain.

Measure separately:
- Car App process/service health.
- GPS fix availability and accuracy.
- Local persistence success.
- Network reachability.
- Telemetry delivery latency/success.
- Command acknowledgement success.
- Audio session setup success and duration (consent-based only).
- Crash-free sessions, ANRs, battery use, and mobile-data use.

Do not report a single 99% figure that hides GPS outages, carrier outages, permission revocation, or phone power loss.

## 9. Security and privacy architecture

- TLS for all signalling/control endpoints.
- WebRTC DTLS-SRTP for media and protected DataChannels.
- Device-bound credentials, key rotation, revocation, and replay protection.
- Rate limits and abuse detection on signalling/relay services.
- Least-privilege Android permissions; request each permission only when the user enables the related feature.
- Clear permission status and recovery instructions.
- Microphone activation only after occupant acceptance/activation, with a persistent in-car indicator and local stop control.
- No hidden recording; recording disabled by default.
- Data minimisation, configurable retention, export, and deletion.
- Redact tokens, keys, phone numbers, VINs, and precise coordinates from routine logs.
- Threat model lost/stolen owner phone, stolen car phone, malicious pairing, replay, relay compromise, local-network attacker, and compromised adapter.
- Privacy and legal review before launch in each jurisdiction.

## 10. Vehicle adapter architecture

Define interfaces independent of any vehicle make:
- VehicleDataAdapter
- ObdTransport
- ObdProtocol
- BleSensorAdapter
- ExternalGnssAdapter
- PowerSensorAdapter

Start with standard generic OBD-II/EOBD PIDs and DTCs. Put OEM-specific support in separate, tested adapters. Expose capability discovery so the UI only shows data the connected vehicle actually supports. Never send undocumented write commands or safety-critical controls as part of the initial product.

## 11. Internationalisation and configuration

- All user-visible strings externalised for translation.
- UTC timestamps in storage; local time-zone display.
- Metric/imperial unit preference.
- Locale-aware dates, numbers, distances, and speed.
- Configurable map/geocoding providers and API keys.
- Regional OBD/protocol support and compatibility notes.
- Country-specific privacy/consent copy and retention defaults.
- Avoid hard-coded phone numbers, emergency numbers, currencies, or regulatory assumptions.

## 12. Repository and module layout (proposed)

This is a proposed future shared-module layout, not the current repository structure. The current repository contains separate `car app` and `owner app` Android projects; keep them independently buildable and add shared modules only where they reduce duplication without coupling releases. A possible future layout:

```text
CarLocationTracker/
├── apps/
│   ├── car-app/
│   └── owner-app/
├── core/
│   ├── common/
│   ├── model/
│   ├── database/
│   ├── security/
│   ├── networking/
│   ├── location/
│   ├── sync/
│   ├── testing/
│   └── design-system/
├── features/
│   ├── tracking/
│   ├── trips/
│   ├── geofences/
│   ├── security/
│   ├── vehicle-diagnostics/
│   ├── accessories/
│   └── cabin-audio/
├── adapters/
│   ├── obd2/
│   ├── ble/
│   └── external-gnss/
├── services/
│   ├── signalling/       # optional self-hosted service
│   └── turn/             # deployment/configuration for coturn
├── docs/
├── gradle/
├── build.gradle.kts
├── settings.gradle.kts
└── README.md
```

This is a proposed structure, not a claim that these modules already exist. Keep the first implementation smaller if splitting every feature immediately adds overhead.

## 13. Development sequence

1. Repository standards, Gradle baseline, CI, app shells, and shared models.
2. Pairing, device identity, Room persistence, and secure local communication.
3. Location collection, parked/driving state, offline event queue, and Owner App map.
4. Trip recording, sync, health reporting, and recovery.
5. Geofences, alerts, multi-vehicle support, and data/power tuning.
6. P2P signalling and optional self-hosted TURN relay; test real carrier combinations.
7. Generic OBD-II and BLE adapters.
8. Consent-based audio sessions after the core system is stable.
9. Global localisation, accessibility, privacy review, compatibility testing, and staged releases.
