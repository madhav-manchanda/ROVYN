<!--
  ROVYN — README
  A local-first vehicle companion built around two Android apps.
-->

<div align="center">

<pre>
██████╗  ██████╗ ██╗   ██╗██╗   ██╗███╗   ██╗
██╔══██╗██╔═══██╗██║   ██║╚██╗ ██╔╝████╗  ██║
██████╔╝██║   ██║╚██╗ ██╔╝  █████╔╝██╔██╗ ██║
██╔══██╗██║   ██║ ╚████╔╝   ╚██╔╝  ██║╚██╗██║
██║  ██║╚██████╔╝  ╚██╔╝     ██║   ██║ ╚████║
╚═╝  ╚═╝ ╚═════╝    ╚═╝      ╚═╝   ╚═╝  ╚═══╝
</pre>

# ROVYN

### YOUR VEHICLE. YOUR DATA. YOUR SIGNAL.

**A local-first vehicle companion and security platform.**

[Features](features.md) · [Architecture](architecture.md) · [Connectivity Experiments](experiment.md) · [Engineering Principles](coreEngineeringTopics.md)

[Releases and signing](RELEASES.md)

<br/>

![Platform](https://img.shields.io/badge/platform-Android-3DDC84?style=flat-square&logo=android&logoColor=white)
![Language](https://img.shields.io/badge/language-Kotlin-7F52FF?style=flat-square&logo=kotlin&logoColor=white)
![Architecture](https://img.shields.io/badge/architecture-Local--first-20242C?style=flat-square)
![Status](https://img.shields.io/badge/status-Early%20development-orange?style=flat-square)

</div>

---

> [!IMPORTANT]
> **ROVYN is early engineering work.** The Car App records phone location and trips locally. The Owner App can pair over the same private Wi-Fi using a short-lived six-digit code and the Car App's TLS certificate fingerprint, then fetch authenticated snapshots. Remote internet access, remote commands, security event sync, and a durable Owner-side cache are not yet implemented. See [implementation status](IMPLEMENTATION_STATUS.md) and [pairing and permissions](PAIRING_AND_PERMISSIONS.md) for working paths and limitations.

## ◈ The idea

What if a spare Android phone could become the intelligence and security system inside almost any car?

ROVYN is being designed around two Android applications:

- **Car App** — a phone kept in the vehicle. It runs the tracking engine, local database, security logic and an embedded server.
- **Owner App** — the owner's phone. It provides the dashboard, maps, alerts, trip history and remote controls.

The important part: **the Car App owns the backend.** Vehicle data and application logic live on the in-car device, not in a mandatory cloud database or a separate Python server.

The goal is a vehicle-agnostic system that starts with a phone and can grow through optional OBD-II adapters and external sensors.

## ◈ The architecture

```mermaid
flowchart TB
    subgraph CAR["CAR APP · IN-VEHICLE ANDROID"]
        UI1["Car App UI"]
        API["Embedded Ktor Server"]
        CORE["Tracking · Security · Command Engine"]
        DB[("Room / SQLite")]
        GPS["GPS · Motion · Device Health"]
        UI1 --> CORE
        API --> CORE
        CORE <--> DB
        GPS --> CORE
    end

    subgraph NET["CONNECTIVITY LAYER · WHEN REQUIRED"]
        SIGNAL["Signalling"]
        P2P["Direct P2P · WebRTC"]
        RELAY["TURN / Reverse Tunnel Fallback"]
        SIGNAL --> P2P
        SIGNAL --> RELAY
    end

    subgraph OWNER["OWNER APP · PERSONAL ANDROID"]
        DASH["Dashboard · Map · Trips"]
        CONTROL["Secure Commands · Alerts"]
        DASH <--> CONTROL
    end

    API <--> P2P
    API <--> RELAY
    OWNER <--> SIGNAL
```

**Design principle:** external connectivity components may help two devices find each other or forward encrypted traffic. They are not intended to become the vehicle's business backend or permanent home for trip history.

Remote access over mobile networks is a networking problem as much as an app problem. CGNAT can prevent inbound connections, so ROVYN is evaluating direct P2P, TURN fallback, reverse tunnels, VPN overlays and other approaches. See [experiment.md](experiment.md).

## ◈ What ROVYN is being designed to do

| Area | Planned capabilities |
|---|---|
| Live tracking | Live and last-known location, accuracy, heading and status |
| Trips | Automatic trip detection, route history, replay and exports |
| Parking | Saved parking location, duration and return navigation |
| Security | Geofences, unexpected movement, tow signals and alerts |
| Vehicle health | Phone health, GPS, network, battery and storage diagnostics |
| Vehicle data | Optional OBD-II / EOBD and BLE sensor integrations |
| Remote control | Authenticated, expiring commands and configuration |
| Privacy | Local-first storage, owner-controlled access and retention |
| Connectivity | Local network, direct P2P and optional relay fallback |
| Global readiness | Multiple vehicles, regional units, time zones and localisation |

Core tracking is intended to work without a vehicle-specific diagnostic adapter. OBD-II and other hardware are optional extensions—not prerequisites.

## ◈ Two apps. One vehicle identity.

<div align="center">

| 🚘 CAR APP | 📱 OWNER APP |
|:--|:--|
| Lives in the vehicle | Lives with the owner |
| Collects GPS and motion data | Displays vehicle location |
| Detects trips and security events | Shows trips and alerts |
| Stores records locally | Manages vehicles and trusted users |
| Hosts the embedded API | Sends authenticated commands |
| Works offline and queues events | Shows honest connection status |

</div>

## ◈ Engineering direction

The current proposed stack:

- **Kotlin** — Android application and shared protocol/domain code where appropriate.
- **Jetpack Compose + Material 3** — native user interfaces.
- **Room / SQLite** — local persistence.
- **Ktor Server** — embedded API hosted inside the Car App.
- **Coroutines + Flow** — asynchronous work and state.
- **Android Keystore + TLS** — device identity and secure communication.
- **WebRTC** — candidate transport for P2P DataChannels and consent-based audio.
- **Coturn** — candidate self-hosted TURN relay for connectivity fallback.

These are proposed technologies and remain subject to experiments and implementation testing.

## ◈ Privacy is part of the architecture

Vehicle location is sensitive. ROVYN is being designed around these boundaries:

- Keep essential vehicle records on the Car App by default.
- Encrypt communications and protect device keys.
- Pair devices deliberately and allow access to be revoked.
- Validate every remote command on the Car App.
- Use expiry, replay protection and idempotency for commands.
- Avoid storing trip history on signalling or relay infrastructure.
- Make connectivity state and data freshness visible instead of pretending a stale location is live.
- Treat microphone access as a separate, consent-based feature: an occupant must explicitly accept or activate a session, an in-car active indicator must be visible, and a local stop control must be available. No covert listening or secret recording.

Android may require visible foreground-service notifications and system privacy indicators. ROVYN will not attempt to hide required disclosures.

## ◈ Reliability without fiction

A phone-based system depends on GPS reception, power, mobile coverage, Android lifecycle rules, OEM battery management and optional network infrastructure.

That means no honest design can promise uninterrupted global access in every condition.

ROVYN will measure:
- Connection success and time to connect.
- Reconnection after network changes.
- Direct-connection versus relay usage.
- Idle and active data consumption.
- Battery and thermal impact.
- Failed, delayed and duplicate commands.

The target is measurable resilience—not a marketing percentage unsupported by real-world testing.

## ◈ Project roadmap

- [ ] Finalise connectivity experiments and select a remote-access strategy.
- [ ] Establish Android project structure and shared protocol models.
- [x] Build the embedded Ktor server and local Room persistence.
- [x] Implement six-digit pairing and TLS device identity for local Wi-Fi.
- [x] Connect Owner App to Car App over local Wi-Fi for authenticated snapshots.
- [ ] Prototype remote P2P and relay fallback.
- [ ] Implement reliable location capture and trip recording.
- [ ] Add security events, alerts and diagnostics.
- [ ] Evaluate optional OBD-II and BLE integrations.
- [ ] Run battery, network, lifecycle and security testing.

Progress will be reflected here as implementation and verification happen.

## ◈ Repository guide

| Document | What it covers |
|---|---|
| [features.md](features.md) | Product features and scope |
| [architecture.md](architecture.md) | Application architecture and proposed stack |
| [experiment.md](experiment.md) | Internet connectivity methods and test plan |
| [coreEngineeringTopics.md](coreEngineeringTopics.md) | Non-negotiable engineering requirements |

## ◈ Contributing

ROVYN is being shaped as a global, vehicle-agnostic project. Contributions, technical reviews and practical testing ideas are welcome as implementation begins.

Before proposing a major architectural change, please review the product principles and engineering requirements in the documents above. Security, privacy, low-power operation and honest connectivity status are core requirements—not optional polish.

## ◈ Name and identity

**ROVYN** is a coined project name chosen to evoke motion, range and independence. It is intended as a working product identity; trademark, domain and package-name availability have not yet been verified.

---

<div align="center">

**ROVYN**

*Stay connected to what moves you.*

<sub>Built around the idea that your vehicle's data should remain yours.</sub>

</div>
