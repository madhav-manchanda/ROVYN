# Internet Connectivity Experiments

> **Purpose:** Evaluate ways to reach the Ktor server embedded inside the Car App from the Owner App over the internet.
>
> **Core rule:** The Car App remains the application backend. Its Room/SQLite database, vehicle data, tracking engine, command handling and business logic stay on the car-side Android device. External components, if used, provide only connectivity, discovery, signalling or encrypted packet forwarding—not a replacement application backend.

## 1. The problem

A Ktor server running on an Android phone is locally reachable, but that does not make it reachable from the public internet. Mobile networks commonly use carrier-grade NAT (CGNAT), which blocks unsolicited inbound connections. The car phone may also change IP addresses, switch networks, lose coverage or be restricted by Android background-execution rules.

We should test connectivity separately from GPS tracking and other product features.

## 2. Methods to experiment with

### Method 1 — Local Wi-Fi / same-network access

**How it works**
- Start the embedded Ktor server in the Car App.
- Bind it to the appropriate local interface.
- Find the car phone's private LAN address.
- Connect from the Owner App while both phones are on the same Wi-Fi network.

**External infrastructure:** None.

**Advantages:** Simplest baseline; no relay or account required; ideal for testing API, authentication and data transfer.

**Limitations:** Only works when both phones can reach each other on the same LAN. Guest Wi-Fi client isolation may block phone-to-phone traffic. Does not solve remote access.

**Experiment:** Test on a home router, a phone hotspot and a network with client isolation enabled.

### Method 2 — Public IPv4 + router port forwarding

**How it works**
- The car-side network receives a genuinely public IPv4 address.
- Configure the router to forward a port to the Car App phone.
- Use a secure hostname or dynamic DNS if the address changes.

**External infrastructure:** Public-IP-capable internet connection; optionally dynamic DNS.

**Advantages:** Direct connection to the embedded server; no application-data relay required.

**Limitations:** Usually unavailable on ordinary mobile data because of CGNAT. Requires router control. Exposing an Android phone's API directly increases attack surface. Public IPs can change and inbound traffic may be filtered.

**Experiment:** Try with home broadband that provides a public IPv4 address. Never expose an unauthenticated Ktor endpoint.

### Method 3 — Public IPv6 connectivity

**How it works**
- Check whether the car and owner networks provide globally routable IPv6.
- Use authenticated IPv6 connections to the Car App.
- Verify inbound firewall policy and address changes.

**External infrastructure:** No application relay if both networks support compatible IPv6 connectivity.

**Advantages:** Can avoid IPv4 CGNAT and may permit direct end-to-end transport.

**Limitations:** IPv6 availability varies by carrier, country, APN and Wi-Fi network. A global IPv6 address does not mean inbound traffic is allowed. Privacy addresses and prefix changes complicate stable addressing. Both networks need compatible IPv6 support.

**Experiment:** Test across multiple mobile operators and Wi-Fi providers, recording IPv4/IPv6 availability and inbound reachability.

### Method 4 — Carrier-provided public IP / special APN

**How it works**
- Ask a mobile operator whether it offers a public or static IP, or an APN with inbound connectivity.
- Configure the SIM/APN if supported.
- Connect to the car phone using the assigned address and firewall rules.

**External infrastructure:** Carrier service; possibly a paid business/IoT plan.

**Advantages:** Potentially direct connectivity over cellular.

**Limitations:** Availability, price and eligibility vary by carrier and region. May require a business or IoT contract. Static public IPv4 may not be offered.

**Experiment:** Ask selected operators for public-IP/static-IP APN availability, inbound firewall policy, pricing and roaming restrictions.

### Method 5 — VPN overlay network

**How it works**
- Join the Car App device and Owner App device to a private overlay network.
- Address each device using a private VPN address or stable device identity.
- Connect to the embedded Ktor server through the overlay.

**Technologies to evaluate:** Tailscale, ZeroTier, WireGuard with a reachable coordination endpoint, and Headscale as a self-hostable Tailscale control-plane alternative.

**External infrastructure:** Depends on the solution. Coordination infrastructure may be provider-hosted or self-hosted. Some VPNs can establish direct paths; others fall back to relays.

**Advantages:** Makes devices appear to share a private network; avoids exposing the Ktor API as a public endpoint; useful for prototypes and diagnostics.

**Limitations:** Both devices must join and maintain the overlay. Android VPN permission and lifecycle behaviour need careful handling. Provider coordination or relay dependencies may remain. Embedding VPN functionality in a consumer Android app adds complexity.

**Experiment:** First test with normal VPN clients on both phones. Then investigate supported Android SDK/API integration and background reliability.

### Method 6 — Reverse tunnel from Car App

**How it works**
- The Car App opens an outbound, authenticated and encrypted connection to a publicly reachable tunnel endpoint.
- The Owner App connects to that endpoint.
- The endpoint forwards authorised traffic through the established outbound connection to the Car App.

**Possible transports:** Persistent WebSocket tunnel, HTTP/2 or gRPC bidirectional stream, or a purpose-built reverse TCP tunnel.

**External infrastructure:** A reachable tunnel endpoint. It can be a small self-hosted service; it does not need to store vehicle history or run application business logic.

**Advantages:** Outbound connections usually work through CGNAT. Preserves a request/response API model. Reconnection can be managed by the Car App.

**Limitations:** The endpoint becomes a traffic forwarder and availability dependency. It can observe connection metadata and traffic volume. A single endpoint can become a bottleneck or single point of failure. Arbitrary unauthorised traffic must never be forwarded.

**Experiment:** Build a minimal authenticated WebSocket tunnel and forward one harmless test API request. Measure reconnect time and data overhead.

### Method 7 — WebRTC direct P2P using ICE + STUN

**How it works**
- A signalling channel exchanges SDP offers/answers and ICE candidates.
- ICE checks possible network paths.
- STUN helps each device discover its public-facing network address and port.
- If NAT conditions permit, the phones establish a direct peer-to-peer connection.
- Use a WebRTC DataChannel for commands, status and location messages.

**External infrastructure:** A signalling mechanism and usually a STUN server. STUN assists discovery; it does not relay application traffic.

**Advantages:** Direct traffic can avoid a data relay. WebRTC includes NAT traversal and connection-management mechanisms. DataChannels provide encrypted peer communication.

**Limitations:** Direct P2P is not guaranteed through symmetric NAT, restrictive firewalls or some carrier networks. Signalling is still required. Reconnection and ICE restarts must be handled. Android lifecycle and network changes need testing.

**Experiment:** Test DataChannels between two phones on same Wi-Fi, different Wi-Fi networks, Wi-Fi-to-mobile-data, different mobile operators, and two mobile CGNAT connections.

### Method 8 — WebRTC with TURN fallback

**How it works**
- Attempt a direct WebRTC connection first.
- If ICE cannot establish a usable direct path, allocate a TURN relay.
- Both peers send encrypted WebRTC traffic through the relay.
- TURN forwards packets; it does not need to store trip history or application records.

**External infrastructure:** TURN server such as self-hosted Coturn or a managed provider. Signalling is also required.

**Advantages:** Supports network combinations where direct P2P fails. One architecture supports direct and relayed sessions. TURN can support DataChannels and, with explicit consent, WebRTC audio.

**Limitations:** Relay bandwidth and hosting costs. Relay availability matters when direct P2P fails. TURN sees connection metadata and relays traffic, although WebRTC payloads are encrypted between peers. UDP may be blocked; TURN over TCP/TLS may be needed, with performance trade-offs.

**Experiment:** Configure a Coturn test instance. Force relay-only mode to verify fallback, then compare direct and relayed latency, bandwidth and reconnection behaviour.

### Method 9 — Persistent outbound message channel / broker

**How it works**
- The Car App maintains an outbound MQTT-over-TLS or WebSocket connection to a reachable broker/gateway.
- The Owner App sends a command to the paired device's topic or channel.
- The Car App receives it, validates it locally and executes it.
- Results travel back over the channel.

**External infrastructure:** A broker or gateway. It routes messages but does not need to become the vehicle database or business backend.

**Advantages:** Outbound connections work in many CGNAT environments. Efficient for small commands, status updates and alerts. MQTT supports QoS and persistent-session patterns.

**Limitations:** Broker is a dependency for remote communication. This is not a direct connection to the embedded Ktor server. Requires strict topic ACLs, per-device credentials, replay protection and command expiry. Not suitable for high-bandwidth live audio without a separate media transport.

**Experiment:** Prototype a small command/status channel. Keep command validation and execution inside the Car App. Compare MQTT and WebSocket overhead.

### Method 10 — SMS fallback for small messages

**How it works**
- Use SMS for a narrowly defined set of small fallback commands or status requests, where Android permissions, carrier support and applicable policies allow it.
- The Car App validates sender identity and message authenticity before acting.
- Do not put secrets or sensitive trip history in plain SMS.

**External infrastructure:** Mobile carrier SMS service; potentially paid.

**Advantages:** May work when mobile data is unavailable but cellular SMS is available. Does not require an inbound IP connection.

**Limitations:** Delivery can be delayed, duplicated or fail. Costs and international roaming vary. Android SMS permissions and distribution policies are restrictive. Not suitable for live location streaming, large data or audio.

**Experiment:** Treat SMS as an optional emergency fallback only after reviewing Android policy and carrier constraints. Use signed, expiring, replay-resistant messages.

### Method 11 — Push notification as a wake-up hint

**How it works**
- A push service sends a small notification to prompt the Car App to reconnect or refresh its session.
- The actual command/data exchange still happens through the authenticated connection to the Car App.

**External infrastructure:** A push delivery provider.

**Advantages:** Can help signal that work is waiting and may reduce frequent polling.

**Limitations:** Push delivery is not guaranteed or instantaneous. Android background restrictions still apply. Requires an external provider and device tokens. It is not a replacement for a persistent connection or relay.

**Experiment:** Keep this optional. Compare push-triggered reconnection with periodic, battery-aware reconnect attempts. Do not make correctness depend on push delivery.

## 3. Comparison matrix

| Method | Works behind CGNAT? | External dependency | Best use |
|---|---|---|---|
| Same Wi-Fi | Not applicable | None | Local baseline |
| Public IPv4 + port forwarding | Usually no | Public IP/router | Controlled broadband test |
| Public IPv6 | Sometimes | IPv6 support | Direct connection |
| Carrier public IP/APN | If provided | Mobile operator | Special cellular deployments |
| VPN overlay | Often, with relay fallback | VPN coordination/relay | Private remote access |
| Reverse tunnel | Yes, outbound tunnel | Tunnel endpoint | Remote API forwarding |
| WebRTC + STUN | Sometimes | Signalling/STUN | Direct P2P |
| WebRTC + TURN | Yes, if relay reachable | Signalling/TURN | P2P with fallback |
| MQTT/WebSocket broker | Yes, outbound connection | Broker/gateway | Small commands and status |
| SMS | IP not required | Carrier | Limited emergency fallback |
| Push wake-up | Not a data path | Push provider | Reconnection hint |

## 4. Recommended experiment order

1. **Local Ktor baseline:** Verify Owner App authentication and API calls over the same Wi-Fi.
2. **Network capability survey:** Record IPv4, IPv6, carrier, NAT behaviour and inbound reachability.
3. **WebRTC P2P prototype:** Establish a DataChannel with minimal signalling and STUN.
4. **TURN fallback:** Add Coturn and test relay-only sessions on networks where direct P2P fails.
5. **Reverse tunnel prototype:** Compare with WebRTC for API simplicity, reliability and data use.
6. **VPN overlay:** Evaluate integration and distribution practicality for a consumer Android product.
7. **MQTT/WebSocket command channel:** Benchmark small commands and status updates.
8. **Optional fallbacks:** Evaluate push wake-up and SMS only if they solve a measured reliability gap.

## 5. Test matrix and measurements

Run each viable method across these network combinations:
- Both phones on the same Wi-Fi.
- Both phones on different Wi-Fi networks.
- Car App on mobile data, Owner App on Wi-Fi.
- Car App on Wi-Fi, Owner App on mobile data.
- Both phones on mobile data with the same operator.
- Both phones on mobile data with different operators.
- IPv4-only, IPv6-capable and dual-stack networks where available.
- Network transition while connected (Wi-Fi to mobile data and back).
- Car App process restart, phone reboot and temporary loss of coverage.

Record the following:

| Metric | What to measure |
|---|---|
| Connection success rate | Successful sessions / attempts |
| Time to connect | Request to authenticated session |
| Reconnection time | Time after network returns |
| Direct-connect ratio | Sessions that avoid a relay |
| Relay usage | Percentage requiring TURN/tunnel |
| Latency | Round-trip time for small messages |
| Data overhead | Bytes per hour while idle and active |
| Battery impact | Incremental battery use against a controlled baseline |
| Reliability | Disconnects, failed commands and duplicate commands |
| Cost | Relay bandwidth, hosting, carrier and provider charges |

Do not claim 99% availability from a small test. Collect enough sessions across operators, locations and time periods, and report confidence intervals and failure causes.

## 6. Security requirements for every internet-access method

- Never expose an unauthenticated Ktor API to the public internet.
- Pair devices using a high-entropy identity and authenticated key exchange.
- Use TLS for signalling, tunnels and broker connections.
- Use end-to-end authenticated encryption for Owner App ↔ Car App commands and sensitive payloads.
- Keep private keys in Android Keystore where supported.
- Give each paired Owner App its own revocable credentials.
- Apply command expiry, unique IDs, replay protection and idempotency.
- Authorise every command on the Car App; network reachability is not authorisation.
- Rate-limit connection attempts and authentication failures.
- Keep secrets out of URLs, logs and analytics.
- Do not store trip history, GPS history or vehicle data on connectivity infrastructure.
- For TURN, use short-lived credentials and restrict allocations.
- For cabin audio, require explicit occupant acceptance, a visible active-session indicator and a local stop control. Do not enable covert listening or recording.

## 7. Initial recommendation

Start with **WebRTC P2P + STUN + TURN fallback** as the leading candidate, while building a small **reverse WebSocket tunnel** as a comparison prototype.

This supports direct connections when network conditions permit, provides TURN fallback when direct connectivity fails, can support DataChannels and consent-based audio, and keeps the Car App as the owner of its backend, database and business logic.

Keep the reverse tunnel as a serious alternative if the WebRTC prototype proves too complex or has poor Android reliability.

## 8. Decision log

Do not select a production connectivity architecture until experiments establish:
- Which mobile operators and network types are supported.
- Direct P2P success rate.
- TURN/tunnel fallback rate and cost.
- Background reconnection behaviour on real Android devices.
- Idle and active data/battery consumption.
- Operational complexity and privacy implications.

**Non-negotiable:** A local Ktor server alone cannot guarantee global reachability. Reliable remote access requires at least one viable network path—direct public routing, a working P2P path, a VPN path, or a reachable relay/tunnel.
