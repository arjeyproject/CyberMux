---
name: vpn-tunnel-engineering
description: Multi-protocol VPN tunnel architecture covering WireGuard/AmneziaWG userspace data planes, Cloudflare WARP enrollment, MASQUE via Aether Core, and hev-socks5-tunnel TUN bridging.
---
# VPN Tunnel Engineering (CyberMux)

## Purpose
Design and maintain CyberMux's real multi-engine tunneling layer, cleanly separating endpoint discovery, account enrollment, configuration synthesis, and live packet transport.

## Relevant Documentation
- WireGuard Protocol Whitepaper (Noise_IKpsk2): https://www.wireguard.com/papers/wireguard.pdf
- RFC 9298 (Proxying UDP in HTTP / MASQUE): https://datatracker.ietf.org/doc/html/rfc9298
- hev-socks5-tunnel: https://github.com/heiher/hev-socks5-tunnel
- Aether Core: https://github.com/CluvexStudio/Aether

## Engineering Rules
1. Strictly separate four concerns: (a) Public Endpoint Discovery, (b) WARP Account Enrollment, (c) Profile/Config Generation, and (d) Tunnel Data Plane.
2. Support four real transport engines behind a unified `VpnEngineAdapter` interface:
   - `WarpWireGuardEngine`: Pure-Kotlin Noise IKpsk2 WireGuard/AmneziaWG data plane (from MIT-licensed WarpScout core) + official `com.wireguard.android:tunnel` `GoBackend` for standard `.conf` tunnels.
   - `AetherEngine`: Official `CluvexStudio/Aether` v2.5.0 native binary (`libaether.so`) supporting MASQUE (HTTP/3 & HTTP/2), WireGuard WARP, Gool, and MiM, bridged to TUN via `hev-socks5-tunnel`.
   - `SingBoxEngine`: Official `SagerNet/sing-box` v1.14.11 binary (`libsingbox.so`) for VLESS/VMess/Trojan/SS/Hysteria2/TUIC/WS/gRPC/Reality profiles, bridged to TUN via `hev-socks5-tunnel`.
   - `TorEngine`: Official `info.guardianproject:tor-android` `TorService`, operating in local SOCKS5 or full-device TUN mode via `hev-socks5-tunnel`.
3. Every tunnel session must verify end-to-end health (handshake age / active socket / optional probe) and monitor stalls using tx/rx byte delta tracking.
4. Never fabricate WireGuard keys or synthetic endpoints; register real WARP accounts or load user-imported credentials.

## Implementation Procedures
1. For SOCKS5-based engines (Aether, sing-box, Tor):
   - Launch engine bound strictly to `127.0.0.1:<port>`.
   - Wait for TCP readiness on loopback port (with bounded timeout and stderr capture).
   - Write ephemeral `hev-socks5-tunnel` YAML config pointing to `127.0.0.1:<port>` with MTU `1280` and `udp: udp` (or `tcp` for Tor).
   - Call `TProxyService.TProxyStartService(configPath, tunFd.fd)` on the established TUN fd.
   - Poll `TProxyService.TProxyGetStats()` at 1 Hz for truthful upload/download byte counts and live rates.
2. On disconnect, call `TProxyService.TProxyStopService()`, terminate the child process (`destroy()` -> `destroyForcibly()`), delete ephemeral config files, and close `tunFd`.

## Testing Requirements
- Verify WireGuard Noise handshake crypto vectors (X25519, BLAKE2s, ChaCha20-Poly1305) in unit tests.
- Verify `hev-socks5-tunnel` YAML generation and config sanitization.
- Verify clean teardown when engine subprocess exits unexpectedly.

## Common Errors & Troubleshooting
- **Stalled tunnel after IP roam**: Enable keepalive (`25s`) and stall detection; if TX increases with 0 RX for >15s, rotate to next best Clean IP endpoint.
- **Port conflict on reconnect**: Dynamically allocate free loopback ports via `ServerSocket(0)` or kill stale subprocesses before restart.

## Security Considerations
- Bind all local SOCKS5/HTTP proxies exclusively to `127.0.0.1`, never `0.0.0.0`.
- Store WARP private keys and credentials only in Android Keystore-backed encrypted storage (`EncryptedSharedPreferences` / Tink AEAD).
- Verify SHA-256 checksums of all vendored native engine binaries during build/CI.
