# Cloudflare Worker Licensing & Compliance Analysis (v2.5.0 — MuxVpn)

**Scope:** the `PERSONAL_BPB_FULL` Personal Edge Worker template (`core/network/src/main/kotlin/com/cybermux/core/network/BpbWorkerTemplates.kt` and its deploy/integration wiring), in relation to **BPB-Worker-Panel**, **Z-E-U-S**, and **NovaWorker**.

---

## 1. Summary

| Question | Answer |
| :--- | :--- |
| Was BPB-Worker-Panel, Z-E-U-S, or NovaWorker source code copied? | **No.** Zero lines of third-party panel source code were copied or translated. |
| What was used from BPB? | **Architecture-level study only**: which features a production worker panel exposes (VLESS + Trojan over WebSocket, multi proxyIP fallback, NAT64 prefix dialing, authenticated subscription endpoint, health/diagnostics endpoints, ad-block routing, 24h Cloudflare usage visibility). |
| Are the implemented wire formats proprietary? | **No.** VLESS v0 and Trojan are public, openly documented wire protocols implemented independently by XTLS/Xray-core, trojan-gfw/trojan-go, SagerNet/sing-box and others. Wire formats are facts of interoperation, not copyrightable expression. |
| Is the generated Worker code original? | **Yes.** The ES Module in `BpbWorkerTemplates.kt` was written from scratch for MuxVpn, including its own SHA-224 (FIPS 180-4) implementation, parsers, fallback chain, and endpoints. |
| Under which license is the generated Worker distributed? | Under MuxVpn's project license — **GNU Affero General Public License v3.0 (AGPL-3.0)** — which satisfies GPL-3.0 copyleft obligations. |

---

## 2. Reference Project License Audit (Verified December 2026)

| Reference Project | Repository | Verified License | Compatible with AGPL-3.0? | Action Taken in MuxVpn v2.5.0 |
| :--- | :--- | :--- | :---: | :--- |
| **BPB-Worker-Panel** | `bia-pain-bache/BPB-Worker-Panel` | **GPL-3.0** (`LICENSE` verified) | **Yes** (`GPL-3.0 → AGPL-3.0`) | Clean-room architecture inspiration only; zero lines copied; attribution recorded here & in `THIRD_PARTY_NOTICES.md`. |
| **Z-E-U-S** | `panel-zeus/Z-E-U-S` | **NOASSERTION / Unlicensed** | **No** (proprietary by default under copyright law) | **Strictly excluded.** Zero source code, templates, or assets copied. |
| **NovaWorker** | `IRNova/NovaWorker` | **GPL-2.0-only** | **No** (GPL-2.0-only is incompatible with GPL-3.0 / AGPL-3.0) | **Strictly excluded.** Zero source code, templates, or assets copied. |

---

## 3. License-Compatibility Analysis

1. **No copying ⇒ no derivative copyright obligations triggered.** Studying public architecture and implementing open wire protocols (VLESS v0, Trojan) cleanly from scratch avoids mixing incompatible licenses (`NOASSERTION` / `GPL-2.0-only`).
2. **Conservative AGPL-3.0 compliance:** MuxVpn is licensed as a whole under **GNU AGPL-3.0**. The FSF permits combining GPL-3.0 material into an AGPL-3.0 work (`GPL-3.0 → AGPL-3.0`). Complete corresponding source for all generated Worker templates lives in this public repository (`https://github.com/arjeyproject/CyberMux`).
3. **Byte-level verification:** Our clean-room VLESS v0 and Trojan-over-WS parsers and FIPS 180-4 SHA-224 implementation are verified by independent automated Node.js tests (`backend/cloudflare-workers/test/bpb-inspired-worker.test.mjs` and `test/personal-worker.test.mjs`).

---

## 4. Honest Cloudflare Workers Platform Boundaries

- The generated Worker relays **TCP** via Cloudflare's official `cloudflare:sockets` API and **port-53 DNS** via **DNS-over-HTTPS (DoH)**.
- **Raw arbitrary UDP datagrams** remain unsupported by the Cloudflare Workers platform; `/health`, `/diagnostics`, and the MuxVpn UI disclose this explicitly.
- Free-tier Cloudflare accounts are subject to Cloudflare's **100,000 requests/day** limit; MuxVpn v2.5.0 displays 24-hour Worker usage via Cloudflare's GraphQL Analytics API (`workersInvocationsAdaptive`) when the user's scoped token includes `Account Analytics:Read`.

