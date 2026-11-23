# Core Engineering Topics — Non-Negotiable Requirements

> This document defines the engineering gates for every release of the global CarLocationTracker product. These requirements apply to both Android apps and every supported integration. A feature is not complete merely because it works on one developer phone.

## 1. Reliability and correctness

### Must have
- Explicit state machines for tracking, connectivity, pairing, command processing, and audio sessions.
- Durable local persistence before network transmission.
- Transaction-safe database writes and tested schema migrations.
- Idempotent event and command handling.
- Acknowledgement-based outbox deletion; never discard unsent events silently.
- Bounded retries with exponential backoff and jitter.
- Timeouts and cancellation for every network/adapter operation.
- Independent recovery of failed components; one failed feature must not crash tracking.
- Clear stale/offline/permission-denied/GPS-unavailable states.
- Process-death, reboot, app-update, storage-pressure, and network-loss recovery tests.
- No unbounded queues, memory growth, log growth, polling loops, or wake locks.
- Crash and ANR monitoring with privacy-safe diagnostics.
- Feature isolation and graceful degradation.

### Acceptance gates
- Simulate extended offline periods and confirm events survive restart.
- Kill the process during database writes, sync, and command handling; verify consistency.
- Reboot the phone and verify recovery within Android's allowed lifecycle constraints.
- Force duplicate and out-of-order messages; verify no duplicate trips or actions.
- Fill storage to the configured threshold; verify safe cleanup and visible warnings.
- Test repeated GPS loss/recovery and network flapping.

## 2. Availability and measurable SLOs

- Define availability separately for app process, GPS, local persistence, network path, telemetry delivery, commands, and optional audio.
- Proposed target: at least 99% successful delivery of eligible events within a documented time window when the car phone is powered, required permissions are granted, GPS data is available, and a supported network path exists.
- Treat 99% as a measurable target, never an unconditional guarantee.
- Report external outages and user-disabled permissions separately.
- Use real-device field testing across carriers, Android OEMs, regions, and power conditions.
- Maintain a release-blocking incident list and regression suite.
- Publish honest status: live, delayed, stale, offline, GPS unavailable, or unknown.

## 3. Data efficiency

### Must have
- Adaptive location frequency by parked/driving/security/low-power state.
- Distance and time thresholds to avoid redundant points.
- Batch and compress telemetry.
- Send deltas and event-driven changes instead of constant full-state uploads.
- Compact serialisation; avoid verbose payloads in production.
- No aggressive polling.
- Configurable Wi-Fi-only sync for large exports/log bundles.
- Backpressure and queue limits.
- Separate high-priority security events from routine telemetry.
- Network usage accounting by feature and time period.
- Audio bitrate adaptation and explicit user awareness that audio is data-intensive.

### Acceptance gates
- Measure MB/day for parked, driving, offline/reconnect, and security-event scenarios.
- Compare data usage against documented budgets on multiple carriers.
- Verify retries do not multiply data usage during outages.
- Ensure audio stops or degrades safely when bandwidth is inadequate.

## 4. Battery and thermal efficiency

### Must have
- Fused location and platform fallback; avoid continuous raw GPS polling.
- Motion-aware sampling and parked-state detection.
- Foreground service only when required for active ongoing location, following Android policy.
- WorkManager only for deferrable work.
- No indefinite wake locks.
- Avoid needless CPU, sensor, radio, and screen wakeups.
- Respect battery-saver and thermal status; degrade nonessential work.
- Monitor battery/charging/temperature when exposed by Android.
- Clear low-battery and overheating states.
- Safe behaviour if car power is disconnected.
- Document supported Android OEM battery-optimisation settings without instructing users to bypass security controls.

### Physical installation
- Recommend a properly rated automotive 12V-to-USB power adapter and safe cable routing.
- Do not rely on a phone battery as the only 24/7 power source.
- Test hot/cold cabin conditions within the phone manufacturer's operating limits.
- Never charge a phone in a way that risks overheating, swelling, or unsafe mounting.
- Software cannot guarantee operation if the phone loses power or is damaged.

### Acceptance gates
- Measure battery drain per hour in parked, driving, offline, and audio modes.
- Measure temperature during long-duration charging and summer-like thermal tests.
- Confirm screen-off operation and quantify wakeups.
- Test low-battery transitions and recovery after power returns.

## 5. Android lifecycle and platform compliance

- Support declared minimum and target Android versions with a maintained compatibility matrix.
- Request only permissions needed for enabled features.
- Explain background location and notification requirements clearly.
- Use foreground-service types and notifications correctly for the Android version.
- Do not hide system-required foreground-service notifications or microphone privacy indicators.
- Handle permission revocation at runtime.
- Handle OEM background restrictions and process termination honestly.
- Test Doze, App Standby, battery saver, reboot, force-stop, app update, and restricted background modes.
- Never claim Android guarantees an app process will remain alive forever.
- Provide user-facing recovery steps when Android settings prevent operation.

## 6. Security

### Identity and authentication
- Unique cryptographic identity for every Car App device.
- Secure pairing with short-lived codes/QR and out-of-band confirmation.
- Device-bound credentials protected by Android Keystore where supported.
- Explicit owner roles and least-privilege access.
- Device/owner revocation and key rotation.
- No hard-coded secrets, shared default passwords, or credentials in logs.

### Transport and protocol
- TLS for signalling/control endpoints.
- DTLS-SRTP for WebRTC audio.
- Authenticated and encrypted data channels.
- Signed/MAC-protected commands with nonce, timestamp, expiry, and unique ID.
- Replay protection, rate limiting, input validation, and safe parsing.
- No unauthenticated public embedded server.
- Secure certificate validation; never disable TLS validation in production.

### Local data
- Protect sensitive data at rest where practical.
- Minimise stored location history and define retention.
- Keep keys separate from ordinary preferences/database records.
- Redact tokens, precise coordinates, VINs, and personal identifiers from logs.
- Secure backup/export and deletion behaviour.

### Threat model
Must consider:
- Lost or stolen Owner phone.
- Stolen or physically accessed Car phone.
- Malicious or unauthorised pairing attempts.
- Compromised local Wi-Fi.
- Replay, spoofing, command injection, and denial of service.
- Compromised signalling/TURN relay.
- Malicious or faulty OBD/BLE adapter.
- SIM swap/removal and account/device recovery abuse.

## 7. Privacy, consent, and sensitive sensors

- Collect only data required for enabled features.
- Provide clear purpose, retention, export, and deletion controls.
- Obtain appropriate owner/driver/occupant permissions and comply with applicable local laws.
- Do not covertly activate a microphone or camera.
- Cabin audio is disabled by default and starts only after explicit occupant acceptance/activation.
- Maintain an obvious in-car active-session indicator and immediate local stop control.
- No audio recording by default; separate consent and legal review required if recording is ever introduced.
- Stop audio when consent is withdrawn, the session expires, or permissions are lost.
- Do not bypass Android microphone indicators or permission prompts.
- Do not sell or repurpose precise location data without explicit, informed authorisation.
- Privacy controls must work offline where possible and synchronise safely later.

## 8. GPS and location quality

- Store timestamp, latitude, longitude, accuracy, provider/source, and relevant quality metadata.
- Distinguish current, last-known, stale, estimated, and unavailable location.
- Never show stale coordinates as live.
- Filter implausible jumps without erasing raw evidence needed for debugging.
- Handle tunnels, garages, urban canyons, poor sky view, mock locations, and GPS spoofing signals where detectable.
- Use monotonic elapsed time for local interval calculations and UTC wall-clock timestamps for event records.
- Detect clock changes and time-zone changes.
- Provide accuracy radius and last-fix age in the UI.
- Location frequency must adapt to vehicle state and user profile.

## 9. Network resilience and connectivity truthfulness

- Treat mobile data as intermittent and potentially NAT-restricted.
- Test IPv4, IPv6, CGNAT, symmetric NAT, carrier firewalls, roaming, captive portals, Wi-Fi switching, and weak-signal conditions.
- Direct P2P must be treated as best-effort, not universal.
- Remote setup requires signalling; TURN/relay may be necessary for connectivity.
- Clearly explain the trade-off between no hosted infrastructure and reliable global reachability.
- Queue non-urgent telemetry locally.
- Commands must expire; never execute stale actions after a long offline period.
- Separate delivery acknowledgement from command execution acknowledgement.
- Prevent reconnect storms and excessive battery/data use.
- SMS fallback, if offered, must be opt-in, authenticated as far as the channel permits, rate-limited, and country/carrier-aware.
- Never imply SMS supports live audio or continuous real-time telemetry.

## 10. Database and data integrity

- Room/SQLite migrations tested from every supported released schema.
- Transactions for multi-row operations.
- Foreign keys and appropriate indexes.
- Stable event IDs and idempotency keys.
- Durable outbox/inbox pattern.
- Bounded storage and configurable retention.
- Corruption detection and documented recovery/export path.
- No silent destructive reset on migration failure.
- Backups must respect user privacy and encryption.
- Test low-storage and interrupted-write scenarios.

## 11. Audio quality and session safety (optional module)

- WebRTC with DTLS-SRTP and Opus or an equivalently reviewed encrypted media stack.
- Adaptive bitrate, packet-loss concealment, jitter buffering, and echo/noise handling as appropriate.
- Consent state machine: requested → awaiting occupant acceptance → active → stopping/stopped/expired/failed.
- Local indicator and local stop are mandatory.
- Owner-side stop must be honoured promptly when connected; session timeout provides a bounded fallback.
- Microphone permission is requested only when the user enables the feature.
- No recording or background microphone use outside an accepted session.
- Audio failure must never affect GPS tracking, security events, or database integrity.
- Test poor signal, handover, Bluetooth routing, audio focus, interruption, permission revocation, and app process death.

## 12. Vehicle and accessory safety

- Core tracking works without OBD or vehicle modification.
- Generic OBD-II/EOBD support is capability-discovered and read-only by default.
- Do not assume every PID, DTC, module, or protocol is available.
- Do not send undocumented writes, ECU coding, immobiliser, lock, or engine-control commands.
- Adapter timeouts and disconnects must not block the app.
- Validate BLE sensor identity and input ranges.
- Clearly label manual, estimated, and hardware-derived values.
- Optional hardware must not compromise vehicle electrical safety or warranty without informed owner decision.

## 13. Testing strategy

### Unit tests
- State machines, location policies, trip segmentation, geofence logic, retry/backoff, command expiry, idempotency, data retention, and unit conversions.

### Integration tests
- Room transactions/migrations, sync outbox, pairing/key rotation, WebRTC signalling, adapter protocol parsing, and permission changes.

### Android lifecycle tests
- Doze, app standby, force-stop, process kill, reboot, app update, foreground-service restrictions, permission revocation, and OEM battery managers.

### Network tests
- Airplane mode, no SIM, no data, high latency, packet loss, NAT variants, network handover, roaming, captive portal, and relay failure.

### Hardware/field tests
- Multiple phone vendors and Android versions.
- GPS quality in open sky, urban areas, parking structures, and tunnels.
- Automotive charging, power interruption, thermal stress, and long-duration runs.
- OBD adapters and BLE accessories from a maintained compatibility list.

### Release gates
- All critical tests pass.
- No unresolved critical/high security issue.
- No data-loss regression.
- Battery/data budgets measured and reviewed.
- Crash/ANR thresholds met.
- Migration and rollback plan validated.
- Privacy/permission flows reviewed.
- Release notes and known limitations published.

## 14. Observability and supportability

- Structured, bounded logs with redaction.
- Component health and last-success timestamps.
- Crash/ANR reporting with opt-in or clearly disclosed privacy controls.
- Diagnostic export reviewed for sensitive data.
- Metrics for GPS fix, queue depth, sync latency, battery, temperature, data usage, and recovery events.
- Distinguish local failure from network/relay/provider failure.
- Avoid logging audio payloads or raw microphone data.
- Provide a support bundle that users can inspect before sharing.

## 15. Maintainability and release engineering

- Kotlin style and module boundaries documented.
- Static analysis, lint, dependency vulnerability scanning, and reproducible CI builds.
- Pin and regularly update dependencies.
- Automated unit/integration tests on pull requests.
- Versioned protocol and database schemas.
- Backward compatibility for supported app versions.
- Feature flags for risky optional modules.
- Staged rollout and rollback plan.
- Signed release artifacts and protected signing keys.
- Documented support policy and minimum Android version.
- No feature is enabled globally until compatibility and safety gates pass.

## 16. Global readiness

- Localisation-ready strings and plural rules.
- UTC storage and time-zone-safe display.
- Metric/imperial settings.
- Regional map/geocoding provider configuration.
- Country-specific privacy notices, consent requirements, and retention defaults.
- Regional network, SIM, roaming, and connectivity testing.
- Accessibility and low-bandwidth support.
- Clear hardware/vehicle compatibility matrix.
- No country-specific assumptions hard-coded into core logic.

## 17. Definition of done

A feature is complete only when:
1. Its requirements and failure modes are documented.
2. Permissions and privacy implications are reviewed.
3. It works offline or explains why it cannot.
4. It persists essential state safely.
5. It has bounded resource use and measured data/battery impact.
6. It recovers from process death and transient failures.
7. It is tested on real supported Android devices.
8. It exposes truthful health/status information.
9. It has no unresolved critical/high security defects.
10. It has a documented rollback/disable path.

**Non-negotiable release rule:** Reliability, security, privacy, data integrity, and safety take precedence over adding more features.
