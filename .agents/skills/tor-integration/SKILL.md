---
name: tor-integration
description: Integrating Guardian Project tor-android (0.4.9.18.2) on Android for real Tor bootstrap progress, circuit monitoring, SOCKS5 proxy, and VpnService tunneling with honest privacy disclosures.
---
# Tor Integration (CyberMux)

## Purpose
Provide a genuine, maintained Android Tor integration inside CyberMux using `info.guardianproject:tor-android:0.4.9.18.2` (BSD-3-Clause) with truthful bootstrap progress, circuit inspection, local SOCKS5 proxy, and full-device VPN bridging.

## Relevant Documentation
- Guardian Project `tor-android`: https://github.com/guardianproject/tor-android
- Tor Control Protocol Specification: https://spec.torproject.org/control-spec/

## Engineering Rules
1. Depend on `info.guardianproject:tor-android:0.4.9.18.2` from Maven Central (which ships `libtor.so`, `TorService`, `jtorctl`, and `geoip`/`geoip6`).
2. Never simulate bootstrap percentages; stream real `NOTICE BOOTSTRAP PROGRESS=<n> TAG=<tag> SUMMARY="<msg>"` events from `TorService` / control port (`jtorctl`).
3. Bind Tor's `SOCKSPort` (`127.0.0.1:9050` or dynamically allocated loopback port) and `DNSPort` (`127.0.0.1:5400`) exclusively to localhost.
4. Clearly communicate Tor's real limitations in both English and Persian:
   - Higher latency and lower throughput than direct WARP/WireGuard.
   - Exit IP addresses rotate dynamically (no fixed/dedicated exit IP).
   - Some AI services (including Google Gemini or Cloudflare-fronted sites) may challenge or reject Tor exit nodes.
   - Full-device VPN mode over Tor carries TCP + DNS; raw UDP applications are not carried by Tor circuits.
5. Support automatic retry with exponential backoff when bootstrap stalls on censored networks.

## Implementation Procedures
1. Register `org.torproject.jni.TorService` in `AndroidManifest.xml` (or manage `libtor.so` directly with isolated `DataDirectory` in `context.noBackupFilesDir/tor/`).
2. Read Tor's `control_auth_cookie` and authenticate via `TorControlConnection` to query `GETINFO status/bootstrap-phase`, `GETINFO circuit-status`, and `SIGNAL NEWNYM` (for new identity/exit circuit).
3. Query the active Tor exit IP through `Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", socksPort))` against `https://check.torproject.org/api/ip` (fallback `https://cloudflare.com/cdn-cgi/trace`).
4. When user selects full-device Tor VPN mode, bridge `VpnService` TUN fd to Tor's SOCKS5 port via `hev-socks5-tunnel` (`udp: tcp` or DNS-only forwarding to Tor's `DNSPort`).

## Testing Requirements
- Unit-test Tor bootstrap notice parser (`PROGRESS=`, `TAG=`, `SUMMARY=`), circuit status parser, and `check.torproject.org/api/ip` JSON parser.
- Unit-test Tor retry/backoff state transitions and `NEWNYM` throttling.

## Common Errors & Troubleshooting
- **Bootstrap stalls at 5%–10% (`conn_dir`)**: Carrier is blocking public Tor directory authorities; surface clear guidance explaining Tor bridge limitations and offer Aether MASQUE/H2 fallback.
- **Control port auth failure**: Ensure `CookieAuthentication 1` and readable `CookieAuthFile` inside `noBackupFilesDir/tor`.

## Security Considerations
- Never log visited `.onion` or clearnet destinations, DNS queries, or user traffic flowing through Tor.
- Clean up stale Tor `lock` files only after confirming no `libtor.so` process is alive.
