# Product Features

> **Product scope:** A global, vehicle-agnostic vehicle companion and security platform. It is not specific to one make, model, country, or vehicle. The product consists of a **Car App** installed on an Android phone kept in the vehicle and an **Owner App** installed on the owner's phone. Optional vehicle hardware expands capabilities but is not required for core phone-based tracking.

## 1. Product principles

- Work with as many cars and vehicle types as practical; never assume a particular OEM, diagnostic protocol, trim, or model year.
- Core GPS tracking must work without an OBD adapter. Vehicle-specific data is an optional integration.
- Local-first: the Car App records essential data locally and must tolerate temporary or prolonged internet outages.
- Minimise mobile-data use, battery drain, CPU wakeups, storage growth, and background work.
- Make reliability measurable. Do not advertise guaranteed 99% availability where mobile networks, Android, hardware, or third-party services are dependencies.
- Protect location and vehicle data with strong authentication, encryption, access controls, and clear retention controls.
- The Car App must not make app-generated sounds or vibrate for routine operation. Android may still require a visible foreground-service notification for active location use; the app must not attempt to hide system-required disclosures.
- Microphone features are occupant-aware and consent-based. No covert remote microphone activation or secret recording.
- Features must degrade gracefully when permissions, GPS, mobile data, sensors, or optional hardware are unavailable.

## 2. Core tracking and location

### 2.1 Live location
- Current vehicle location on a map.
- Last-known location with timestamp and accuracy.
- Clear states: live, delayed, stale, offline, GPS unavailable, permission missing, and device unreachable.
- Location accuracy radius and source metadata.
- Heading, speed, altitude, and GPS accuracy when available.
- Configurable update profiles: parked, driving, security event, low-power, and user-requested refresh.
- Adaptive location sampling based on movement, speed, battery/power state, GPS quality, and network availability.
- Manual refresh request from Owner App.
- Map provider abstraction so providers can be changed by region, cost, or licensing requirements.
- Coordinate and address display with selectable units and formats.

### 2.2 Trip and journey history
- Automatic trip detection and trip start/end.
- Route history and map replay.
- Trip distance, duration, average/max speed, and stop timeline.
- Start/end location labels, where reverse geocoding is available.
- Export trips in common formats such as GPX and CSV.
- Configurable retention and deletion.
- Offline trip recording with later synchronisation.
- Filtering by vehicle, date, trip, and event type.

### 2.3 Parking
- Save the last parking location.
- Parking duration and reminder.
- Navigate back to the parked vehicle using the Owner App's chosen map app.
- Parking confidence and location accuracy indicator.
- Optional parking photos or notes added by the owner.

## 3. Security and anti-theft

- Configurable geofences: home, work, parking area, and custom zones.
- Entry, exit, unexpected movement, and prolonged movement alerts.
- Tow detection and movement while parked, using fused GPS and motion signals where available.
- Unexpected journey / route deviation alerts.
- Speed threshold alerts.
- Device power-loss and charging-state alerts where the phone/hardware exposes reliable signals.
- Car App heartbeat and last-contact status.
- SIM removal, network loss, device reboot, and app-health events when detectable; clearly distinguish detected facts from inference.
- Tamper and device-removal alerts using optional hardware or sensors; do not claim phone-only detection can prove removal.
- Security mode profiles: normal, parked monitoring, travel, and owner-defined schedules.
- Alert severity, quiet hours, escalation, and duplicate suppression.
- Security event timeline with timestamp, location, source, and confidence.
- Owner-controlled trusted users and temporary access.
- Recovery workflow showing last known location and evidence history.
- Optional external BLE movement/power sensors.

## 4. Owner App

- Secure sign-in / local device identity and account recovery strategy.
- Pair one or more Car App devices.
- Manage multiple vehicles and multiple authorised owners/drivers.
- Vehicle dashboard with live/last-known location and connection health.
- Vehicle list, vehicle profiles, nicknames, photos, and metadata.
- Start/stop tracking profiles and request a location refresh.
- View journeys, parking history, security timeline, and diagnostics.
- Configure geofences, alerts, retention, units, map preferences, and privacy controls.
- Device status: battery, charging, temperature where available, GPS, network, storage, app version, and last sync.
- Remote configuration changes with acknowledgement and audit history.
- Export and delete user data.
- Permission and integration status explanations.
- Multi-language UI, accessible controls, and regional date/time/number formatting.

## 5. Car App

- Runs on a supported Android phone installed in the vehicle.
- Location collection using Android location APIs with permission-compliant foreground operation.
- Local encrypted/persisted event and trip queue.
- Adaptive tracking and power profiles.
- Movement detection using fused location and motion sensors.
- Offline-first operation and later synchronisation.
- Secure command handling from paired Owner App devices.
- Health monitor for location, database, storage, network, battery, temperature, and services.
- Controlled recovery after process death, reboot, network loss, or service failure.
- Configurable data retention and storage limits.
- No routine app-generated sound or vibration. System-required foreground-service disclosure remains visible.
- Clear in-app status for permissions and active sensitive capabilities.

## 6. Vehicle intelligence (optional integrations)

Core tracking must not depend on vehicle diagnostics. These features require compatible adapters, sensors, vehicle support, and user permission.

### 6.1 OBD-II / EOBD
- Adapter discovery and pairing (Bluetooth Classic, BLE, or Wi-Fi where supported).
- Read generic emissions-related diagnostic trouble codes (DTCs).
- Read supported live PIDs such as engine RPM, vehicle speed, coolant temperature, intake temperature, throttle position, and calculated load.
- Clear DTCs only after an explicit confirmation and with a clear warning.
- Freeze-frame data where supported.
- Readiness monitor status where supported.
- Trip metrics from supported PIDs.
- Adapter compatibility matrix and connection diagnostics.
- OEM-specific enhanced diagnostics only through documented, lawful, vehicle-compatible interfaces.
- Never assume every PID or module is available on every vehicle.

### 6.2 External sensors and accessories
- BLE battery-voltage sensor.
- External GNSS receiver.
- Door, vibration, motion, or enclosure sensors.
- Power-disconnect sensor.
- Optional dashcam / camera integrations through supported interfaces.
- Accessory health and battery status.

### 6.3 Maintenance and vehicle profile
- Vehicle make, model, year, trim, market, fuel/energy type, and optional VIN.
- Odometer entry and history (manual or supported adapter source).
- Service reminders based on date, mileage, or owner-defined rules.
- Insurance, registration, inspection, and document reminders by country/region.
- Maintenance log, costs, receipts, and notes.
- Clear source labels for manually entered, adapter-derived, and estimated values.

## 7. Driving insights

- Driving timeline and trip summaries.
- Speed and distance trends.
- Optional harsh braking, acceleration, and cornering events using calibrated sensors and confidence thresholds.
- Idling estimates where data supports them.
- Driver-defined speed limits and trip alerts.
- Eco-driving indicators only when the available data supports a defensible calculation.
- Per-vehicle and per-driver profiles where appropriate.
- No punitive driver scoring by default; explain metrics and allow disabling.

## 8. Cabin audio — consent-based

This is an optional, sensitive feature and must be disabled by default.

- Owner can request an audio session from the Owner App.
- The in-car occupant must be clearly informed and must explicitly accept or activate the session before microphone transmission begins.
- Show a persistent, unmistakable in-car active-session indicator while the microphone is in use.
- Provide an immediate local stop control and remote stop control.
- Use encrypted real-time audio transport and adaptive bitrate.
- No recording or storage by default.
- If recording is ever added, require a separate explicit consent flow, visible indication, retention controls, and jurisdiction-specific legal review.
- No hidden microphone activation, covert listening, stealth recording, or bypassing Android microphone indicators/permissions.
- Audio must stop when consent is withdrawn, the session expires, or required permissions/connectivity are lost.
- Do not make audio a dependency for tracking or security features.

## 9. Connectivity and communications

- Local-network communication for setup and nearby operation.
- Direct peer-to-peer connection where network conditions permit.
- Secure signalling for remote connection setup.
- Optional self-hosted signalling/STUN/TURN relay for users who want reliable connectivity without a vendor-operated data backend.
- Clearly disclose that carrier-grade NAT, firewalls, IPv6 availability, and mobile-network policy can prevent direct connections.
- Store-and-forward for telemetry and commands that are safe to delay.
- Commands have expiry, unique IDs, acknowledgements, and replay protection.
- SMS fallback may be offered for small, user-authorised status/location requests where lawful and supported; it is not a substitute for real-time audio or high-volume data.
- Network usage controls, data budget estimates, and Wi-Fi-only options for large transfers.

## 10. Automation and alerts

- Parked/driving mode transitions.
- Geofence entry/exit rules.
- Scheduled security profiles.
- Low phone battery, overheating, storage pressure, power disconnect, and stale-location alerts.
- Connectivity restored / prolonged offline alerts.
- Maintenance and document reminders.
- Custom rules with rate limits, quiet hours, and duplicate suppression.
- Alert delivery status and retry policy.

## 11. Global product requirements

- Multi-language and localisation support.
- Metric/imperial units and local number/date/time formats.
- Time-zone-safe event storage (UTC internally, local display).
- Country/region-specific map and geocoding provider configuration.
- Country-specific emergency numbers and legal copy must be configured, not hard-coded globally.
- Privacy notices, consent flows, data export/deletion, and retention policies suitable for each launch region.
- Support for different vehicle types and regional OBD standards, including clear compatibility disclosures.
- Accessibility, low-bandwidth operation, and older supported Android devices.
- Regional network/SIM constraints and roaming behaviour.
- No assumption that a feature legal or technically available in one country is available everywhere.

## 12. Administration, support, and diagnostics

- In-app diagnostics bundle with user approval and sensitive-data redaction.
- App version, device model, Android version, permission state, and component health.
- Exportable logs with bounded retention.
- Crash and ANR reporting with privacy controls.
- Feature flags and staged rollout support if a service backend is used.
- Compatibility test matrix for Android versions, OEM battery managers, phones, adapters, and network types.
- Support guide and recovery instructions.

## 13. Delivery phases

### Phase 1 — dependable foundation
- Car App + Owner App skeletons.
- Secure pairing and device identity.
- Local database and offline event queue.
- Basic GPS, last-known location, live status, and trip recording.
- Battery/data-aware tracking profiles.
- Health monitoring, logs, and recovery.

### Phase 2 — security
- Geofences, movement detection, alerts, power/network status, and security timeline.
- Multiple vehicles and trusted owners.
- Store-and-forward and robust remote command handling.

### Phase 3 — global connectivity
- Local setup and direct peer-to-peer path.
- Optional self-hosted signalling and relay.
- Network diagnostics and realistic connection-state reporting.

### Phase 4 — vehicle integrations
- OBD-II generic diagnostics.
- BLE sensors and accessory framework.
- Maintenance records and reminders.

### Phase 5 — advanced features
- Driving insights and automation.
- Consent-based cabin audio.
- Additional integrations based on validated demand.

## 14. Explicit non-goals / safety boundaries

- No remote engine shutdown, immobiliser bypass, lock manipulation, or safety-critical vehicle control in the initial product.
- No covert microphone or camera activation.
- No promise of guaranteed location when the phone is powered off, shielded, damaged, without GPS reception, or disconnected from all networks.
- No claim that a generic OBD adapter can access every OEM module.
- No hidden collection or sale of precise location data.
