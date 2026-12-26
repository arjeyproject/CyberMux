---
name: sing-box-integration
description: Integrating SagerNet sing-box on Android for VLESS, VMess, Trojan, Shadowsocks, Hysteria2, TUIC, and WireGuard profiles with config validation and hev-socks5-tunnel bridging.
---
# sing-box Integration (CyberMux)

## Purpose
Integrate the official `SagerNet/sing-box` universal proxy engine (v1.14.11, GPLv3) cleanly into CyberMux for standards-compliant proxy protocols and user-imported URIs (`vless://`, `vmess://`, `trojan://`, `ss://`, `hysteria2://`, `tuic://`).

## Relevant Documentation
- sing-box Configuration Reference: https://sing-box.sagernet.org/configuration/
- sing-box GitHub Releases: https://github.com/SagerNet/sing-box/releases

## Engineering Rules
1. Bundle verified official Android binaries as `jniLibs/<abi>/libsingbox.so` (`arm64-v8a`, `armeabi-v7a`, `x86_64`) and verify SHA-256 digests in build scripts.
2. Validate every generated JSON configuration (`sing-box check -c <path>`) and enforce schema validation in Kotlin before launching the process.
3. Bind sing-box inbound strictly to `127.0.0.1:<port>` (`mixed` or `socks` inbound) and bridge device traffic through `VpnService` + `hev-socks5-tunnel`.
4. Never use sing-box branding or imply official SagerNet endorsement; preserve GPLv3 notices and source links in `THIRD_PARTY_NOTICES.md`.
5. Only generate Cloudflare Worker WebSocket/HTTPUpgrade transport profiles when the user supplies a verified compatible proxy backend—never misrepresent a plain HTTP Worker as a raw UDP VPN.

## Implementation Procedures
1. Parse user share links (`vless://`, `vmess://`, `trojan://`, `ss://`, `hy2://`, `tuic://`) or raw JSON via `SingBoxConfigParser`, rejecting malformed hosts, invalid ports (`<= 0` or `> 65535`), or missing UUID/password fields.
2. Synthesize a minimal, hardened sing-box JSON document with:
   - `log`: `{ "level": "warn", "timestamp": false }`
   - `dns`: DoH/DoT resolvers (`https://1.1.1.1/dns-query`, fallback `8.8.8.8`)
   - `inbounds`: `[ { "type": "socks", "tag": "socks-in", "listen": "127.0.0.1", "listen_port": <port> } ]`
   - `outbounds`: validated user outbound + `direct` + `block`
3. Start `ProcessBuilder(nativeLibDir + "/libsingbox.so", "run", "-c", configFile.absolutePath)` with `redirectErrorStream(true)` and redact secrets from captured stderr lines.

## Testing Requirements
- Unit-test URI parsing for VLESS (Reality, WS, gRPC), VMess (base64 JSON), Trojan, Shadowsocks (SIP002 & legacy), Hysteria2, and malformed/injection inputs.
- Unit-test JSON config generation against sing-box 1.14 schema constraints.

## Common Errors & Troubleshooting
- **Deprecated fields in sing-box 1.12+**: Avoid deprecated `dns.servers[].address` / legacy inbound sniffing fields when targeting 1.14+; verify with `sing-box check`.
- **Process exits immediately**: Inspect redacted stderr buffer; most common causes are invalid TLS SNI, duplicate tags, or port already in use.

## Security Considerations
- Restrict config files written to `context.noBackupFilesDir` to mode `0600` and delete them immediately on tunnel stop.
- Reject `file://` or arbitrary filesystem paths inside imported JSON configs to prevent local file exfiltration.
