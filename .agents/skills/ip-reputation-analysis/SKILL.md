---
name: ip-reputation-analysis
description: Honest IP metadata enrichment (ASN, ISP, country/region, colo, IP type) and multi-signal IP reputation assessment without fabricated scores or misleading claims.
---
# IP Reputation Analysis (CyberMux)

## Purpose
Provide truthful, multi-signal IP intelligence (ASN, ISP, country, region, IP classification, Cloudflare edge colo, and reputation risk signals) for CyberMux's home status card, Clean IP Scanner, and AI Connectivity diagnostics.

## Relevant Documentation
- Cloudflare Trace Endpoint: https://cloudflare.com/cdn-cgi/trace
- RDAP Bootstrap Registries (IANA): https://data.iana.org/rdap/ipv4.json
- RIPEstat Data API: https://stat.ripe.net/docs/02.data-api/

## Engineering Rules
1. Never fabricate ASN, ISP, location, or reputation values; if external lookup fails or is rate-limited, mark fields explicitly as `Unknown / Unavailable`.
2. Never claim an IP is "clean" solely because ICMP/TCP ping responded or because its ASN is Cloudflare.
3. Combine legitimate, publicly accessible data sources with strict timeout & local caching:
   - Current public IP + colo + warp status: `https://cloudflare.com/cdn-cgi/trace`
   - ASN / ISP / Country / Region / IP type: `https://ipwho.is/<ip>` with fallback to `https://ipapi.co/<ip>/json/` and `https://stat.ripe.net/data/network-info/data.json?resource=<ip>`
   - IP classification: Anycast CDN (Cloudflare AS13335), Datacenter/Hosting, Mobile/Cellular, Residential/ISP, Tor Exit Node.
4. Distinguish clearly between:
   - **Reachability** (responds to real protocol handshake from user's ISP)
   - **Performance** (RTT, jitter, packet loss)
   - **Reputation / Service Compatibility** (whether major HTTPS/AI services return HTTP 200 vs 403/CAPTCHA/block)

## Implementation Procedures
1. Normalize all IP metadata into `IpIntelligence(ip, asn, isp, org, countryCode, countryName, region, city, colo, ipType, reputationGrade, signals, verifiedAtEpochMs)`.
2. Cache ASN/geo lookups per IP prefix (`/24` for IPv4, `/48` for IPv6) in Room with a 24-hour TTL to stay well within free public API rate limits.
3. Surface a transparent breakdown of reputation signals in the UI rather than an opaque magic number.

## Testing Requirements
- Unit-test JSON/trace parsers for Cloudflare trace, `ipwho.is`, `ipapi.co`, and RIPEstat payloads including partial/rate-limited responses.
- Unit-test IP type classification and reputation grading boundaries.

## Common Errors & Troubleshooting
- **Rate limit (HTTP 429) during bulk scans**: Enrich ASN/geo on the user's local ISP + shortlisted/top endpoints rather than firing 500 concurrent geo API calls.

## Security Considerations
- Never send user personal identifiers, device IDs, or private tunnel keys to third-party IP intelligence endpoints.
- Use HTTPS exclusively for all reputation and geo lookups.
