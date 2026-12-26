---
name: clean-endpoint-scanning
description: ISP-aware Clean IP and Cloudflare WARP/MASQUE endpoint discovery using real WireGuard Noise handshake probing, packet-loss measurement, and transparent quality scoring.
---
# Clean Endpoint Scanning (CyberMux)

## Purpose
Implement CyberMux's real, ISP-aware Clean IP & Endpoint Scanner powered internally by MIT-licensed WireGuard/AmneziaWG handshake probing logic (derived from `warp-scout-src`, without exposing the internal upstream name in the CyberMux UI).

## Relevant Documentation
- Cloudflare WARP Client Endpoints & Ports: https://developers.cloudflare.com/cloudflare-one/connections/connect-devices/warp/deployment/firewall/
- WireGuard Handshake Initiation (Type 1) & Response (Type 2): https://www.wireguard.com/papers/wireguard.pdf

## Engineering Rules
1. **No fake ping-only scanning**: Verify WARP UDP endpoints using genuine Noise IKpsk2 Handshake Initiation packets (148 bytes) validated against cryptographic Handshake Response (92 bytes, verified receiver index, MAC1, AEAD tag) or Cookie Reply (64 bytes), distinguishing silence from ICMP Port Unreachable.
2. **ISP-aware partitioning**: Tag every scan result and cached best endpoint with the active network's `ispFingerprint` (`ASN + ISP name + network transport type`), so endpoints verified on ISP A are never assumed clean on ISP B.
3. **Stratified sampling**: Sample candidate endpoints across multiple Cloudflare WARP CIDR blocks (`162.159.192.0/24`, `162.159.195.0/24`, `188.114.96.0/22`, `8.6.112.0/24`, etc.) and official WARP ports (`2408`, `500`, `1701`, `4500`, `854`, `859`, `864`, `878`, `880`, `890`, `891`, `894`, `903`, `908`, etc.) so a scan never concentrates on a single blocked prefix.
4. **Honest status states**: Clearly label endpoints as `VERIFIED`, `DEGRADED`, `UNAVAILABLE`, or `UNTESTED`. Never fabricate results or pre-fill synthetic latency numbers.
5. **UI branding rule**: Never display "WarpScout" anywhere in user-facing UI strings; attribute WarpScout properly in `THIRD_PARTY_NOTICES.md` and Settings -> Open-Source Licenses.

## Implementation Procedures
1. Detect user's current network ISP/ASN before scanning.
2. Build candidate pool (quick scan: 40–80 endpoints; deep scan: 160–400 endpoints; custom range supported) with bounded socket concurrency (32–48 parallel coroutines).
3. For each candidate, transmit up to 3–4 handshake probes spaced by 350–450ms to measure:
   - Reachability (handshake verified vs ICMP error vs timeout)
   - Minimum / median / p95 latency (ms)
   - Packet loss ratio (`1.0 - replies / sent`)
   - Jitter (ms)
4. Compute configurable weighted quality score (`0..100`) combining: Availability (30%), Latency (25%), Packet Loss (20%), Reliability/Stability (10%), ISP Compatibility History (10%), Reputation/Colo Signal (5%).
5. Persist results, favorites, and scan history in Room (`EndpointEntity`, `ScanSessionEntity`) so Recommended for Your ISP, Favorites, Recent Results, and Scan History stay instant and persistent.

## Testing Requirements
- Unit-test stratified endpoint pool generation, scoring formula monotonicity & edge cases, ISP partitioning, and handshake packet serialization/verification.

## Common Errors & Troubleshooting
- **0 endpoints found on strict UDP-blocked ISP**: Detect total UDP handshake failure and immediately advise switching to Aether MASQUE over HTTP/2 (`--masque --h2`) or Tor, instead of hanging indefinitely.
- **Socket exhaustion (`EMFILE`)**: Always close `DatagramSocket` in `use {}` blocks and cap concurrency via `Semaphore`.

## Security Considerations
- Rate-limit probes to avoid triggering carrier flood protection or battery drain.
- Never embed private keys inside exported endpoint scan reports.
