---
name: network-programming
description: Resilient Android networking with OkHttp, DNS resolution diagnostics, IPv4/IPv6 dual-stack handling, timeouts, and real connectivity verification for CyberMux.
---
# Network Programming (CyberMux)

## Purpose
Ensure all HTTP, TCP, UDP, and DNS operations in CyberMux—including public IP/ISP lookup, AI service diagnostics, WARP enrollment, and Cloudflare API calls—are fast, resilient, dual-stack aware, and never hang.

## Relevant Documentation
- OkHttp Documentation: https://square.github.io/okhttp/
- Android ConnectivityManager & NetworkCapabilities: https://developer.android.com/training/basics/network-ops/reading-network-state

## Engineering Rules
1. Enforce explicit timeouts on every client (`connectTimeout = 8s`, `readTimeout = 12s`, `writeTimeout = 10s`, `callTimeout = 20s`).
2. Never rely on a single external IP-lookup provider; implement ordered multi-source fallback (`https://cloudflare.com/cdn-cgi/trace`, `https://ipwho.is/`, `https://ipinfo.io/json`, `https://api.ipify.org?format=json`) and parse gracefully.
3. Distinguish DNS failure (`UnknownHostException`), TCP timeout (`SocketTimeoutException`), TLS failure (`SSLHandshakeException`), HTTP block (`403`/`451`), and success (`2xx`/`3xx`) in diagnostics.
4. Validate IPv4 and IPv6 literals strictly (handle bracketed `[2606:4700::1]:2408` formatting).
5. Support executing diagnostic probes either directly or via an active local SOCKS5 proxy (`Proxy(Proxy.Type.SOCKS, ...)`).

## Implementation Procedures
1. Share a single `OkHttpClient` connection pool via DI and derive specialized clients with `.newBuilder()` (e.g., short-timeout prober client, SOCKS5-proxied client).
2. Measure DNS resolution latency (`InetAddress.getAllByName`), TCP/TLS handshake timing (OkHttp `EventListener`), and total TTFB separately for AI Connectivity tests.
3. Track active physical network type (`Wi-Fi`, `Cellular`, `Ethernet`) and operator/ASN fingerprint to invalidate stale endpoint caches automatically.

## Testing Requirements
- Test multi-source IP/ISP parser against real and malformed JSON/trace fixtures using MockWebServer or unit test doubles.
- Test IPv4/IPv6 host:port parsing edge cases.

## Common Errors & Troubleshooting
- **IPv6 unreachable on IPv4-only cellular networks**: Detect active IPv6 routes via `ConnectivityManager.getLinkProperties()` before probing IPv6 endpoints.
- **DNS poisoning on restricted ISPs**: Offer DNS-over-HTTPS (DoH) options (`1.1.1.1`, `8.8.8.8`, `9.9.9.9`) in Settings and surface DNS vs HTTPS failures separately.

## Security Considerations
- Never disable TLS certificate validation (`TrustAllCerts`) or hostname verification in production code.
- Never log `Authorization` headers, API tokens, or query secrets in HTTP interceptors.
